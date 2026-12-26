/**
 * Kedi Mama — ücretsiz push göndericisi (Cloudflare Worker)
 *
 * Cloud Functions'a alternatif: Firestore tetikleyicisi yerine, uygulama işlem
 * başarılı olduktan sonra bu Worker'a POST eder. Worker:
 *   1. Çağıranın Firebase ID token'ını doğrular (jose + Google JWKS).
 *   2. Çağıranın o ailenin üyesi olduğunu Firestore'dan doğrular.
 *   3. `notifications/{opId}` defterinden idempotency claim'i yapar.
 *   4. Aile üyelerinin FCM token'larına data mesajı gönderir.
 *   5. Geçersiz token'ları üye belgelerinden temizler.
 *
 * Gereken sır (wrangler secret): SERVICE_ACCOUNT_JSON
 * Gereken değişken: FIREBASE_PROJECT_ID
 *
 * Uç noktalar: `/health`, `/notify`, `/member-removed`.
 * `/member-removed` iki modda çalışır:
 *   - `{ familyId, targetUid }` → yalnızca `users/{uid}.familyId` bağını temizler
 *     (ayrılma / üye çıkarma).
 *   - `{ familyId, targetUid, deleteAccount: true }` → **sahip** başka bir üyenin
 *     HESABINI kalıcı siler: Firebase Authentication hesabı + üyelik + `users/{uid}`.
 *     Yetki: `deleteMemberPolicy.ts` (saf fonksiyon, birim testlidir).
 */

import { createRemoteJWKSet, jwtVerify, SignJWT, importPKCS8, type KeyLike } from "jose";

import { decideDeleteAccount } from "./deleteMemberPolicy";

interface Env {
  FIREBASE_PROJECT_ID: string;
  SERVICE_ACCOUNT_JSON: string;
}

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

const SCOPE = [
  "https://www.googleapis.com/auth/datastore",
  "https://www.googleapis.com/auth/firebase.messaging",
  // Sahip → üye HESAP silme: Firebase Authentication hesabını kaldırmak için gerekli.
  "https://www.googleapis.com/auth/identitytoolkit",
].join(" ");

const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

// ---- data mesajı anahtarları (FcmService.kt ile birebir sözleşme) ----
const K_TYPE = "type";
const K_FAMILY_ID = "familyId";
const K_MEAL_ID = "mealId";
const K_ACTOR_UID = "actorUid";
const K_ACTOR_NAME = "actorName";
const K_CAT_NAME = "catName";
const K_PLANNED_TIME = "plannedTimeText";

// MEAL_*: öğün olayları. TEST: sahip tarafından gönderilen deneme bildirimi
// (yalnızca sahip gönderebilir; gönderen dahil tüm üyelere iletilir).
const VALID_TYPES = new Set(["MEAL_FED", "MEAL_UNDONE", "MEAL_ACK", "TEST"]);

let cachedKey: { key: KeyLike; email: string } | null = null;
let cachedToken: { value: string; exp: number } | null = null;

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true });
    }
    if (request.method === "POST" && url.pathname === "/member-removed") {
      return handleMemberRemoved(request, env);
    }
    if (request.method !== "POST" || url.pathname !== "/notify") {
      return json({ error: "not_found" }, 404);
    }

    let body: Record<string, unknown>;
    try {
      body = (await request.json()) as Record<string, unknown>;
    } catch {
      return json({ error: "bad_request" }, 400);
    }

    const familyId = String(body.familyId ?? "");
    const type = String(body.type ?? "");
    const mealId = String(body.mealId ?? "");
    const actorUid = String(body.actorUid ?? "");
    const actorName = String(body.actorName ?? "Bir aile üyesi");
    const plannedAtMillis = Number(body.plannedAtMillis ?? 0);
    const opId = String(body.opId ?? "");

    const isTest = type === "TEST";
    if (!familyId || !actorUid || !VALID_TYPES.has(type)) {
      return json({ error: "bad_request" }, 400);
    }
    // TEST bir öğüne bağlı değildir; mealId yalnızca öğün olaylarında zorunludur.
    if (!isTest && !mealId) {
      return json({ error: "bad_request" }, 400);
    }

    // 1) ID token doğrulama
    const callerUid = await authenticate(request, env);
    if (!callerUid) {
      return json({ error: "unauthorized" }, 401);
    }

    // Kimliği doğrulanan kişi yalnızca kendi adına işlem yapabilir.
    if (actorUid !== callerUid) {
      return json({ error: "forbidden" }, 403);
    }

    const sa = parseServiceAccount(env.SERVICE_ACCOUNT_JSON);
    const projectId = env.FIREBASE_PROJECT_ID || sa.project_id;
    const accessToken = await getAccessToken(sa);

    // 2) Üyelik doğrulama: users/{uid}.familyId == familyId
    const userDoc = await fsGet(projectId, accessToken, `users/${callerUid}`);
    const userFamily = str(userDoc?.fields?.familyId);
    if (userFamily !== familyId) {
      return json({ error: "forbidden" }, 403);
    }

    // TEST bildirimini yalnızca ailenin SAHİBİ gönderebilir.
    if (isTest) {
      const callerMember = await fsGet(
        projectId,
        accessToken,
        `families/${familyId}/members/${callerUid}`,
      );
      if (str(callerMember?.fields?.role) !== "OWNER") {
        return json({ error: "forbidden" }, 403);
      }
    }

    // 3) İdempotency: notifications/{opId}
    const notifPath = `families/${familyId}/notifications/${opId}`;
    if (opId) {
      const notif = await fsGet(projectId, accessToken, notifPath);
      if (notif && bool(notif.fields?.sent) === true) {
        return json({ skipped: true, reason: "already_sent" });
      }
    }

    // Aile bilgisi (kedi adı + saat dilimi)
    const familyDoc = await fsGet(projectId, accessToken, `families/${familyId}`);
    const catName = str(familyDoc?.fields?.catName) ?? "Kedi";
    const timezone = str(familyDoc?.fields?.timezone) ?? "Europe/Istanbul";
    const plannedTimeText = formatPlannedTime(plannedAtMillis, timezone);

    // 4) Hedef token'lar
    const membersRes = await fsList(projectId, accessToken, `families/${familyId}/members`);
    const targets: { uid: string; token: string }[] = [];
    for (const doc of membersRes) {
      const uid = doc.name.split("/").pop() ?? "";
      // Kendi işleminin yankısını gönderme; ancak TEST'te sahip de almalı.
      if (uid === actorUid && !isTest) continue;
      if (bool(doc.fields?.notificationsEnabled) === false) continue;
      for (const tok of arr(doc.fields?.fcmTokens)) {
        const t = String(tok.stringValue ?? "");
        if (t) targets.push({ uid, token: t });
      }
    }

    if (targets.length === 0) {
      if (opId) await markSent(projectId, accessToken, notifPath);
      return json({ sent: 0, reason: "no_targets" });
    }

    const data: Record<string, string> = {
      [K_TYPE]: type,
      [K_FAMILY_ID]: familyId,
      [K_MEAL_ID]: mealId,
      [K_ACTOR_UID]: actorUid,
      [K_ACTOR_NAME]: actorName,
      [K_CAT_NAME]: catName,
      [K_PLANNED_TIME]: plannedTimeText,
    };

    // 5) Gönderim + geçersiz token temizliği
    const invalidByUid = new Map<string, string[]>();
    let ok = 0;
    let fail = 0;
    for (const t of targets) {
      const res = await sendFcm(projectId, accessToken, t.token, data);
      if (res.ok) {
        ok++;
      } else {
        fail++;
        if (isInvalidToken(res.body)) {
          invalidByUid.set(t.uid, [...(invalidByUid.get(t.uid) ?? []), t.token]);
        }
      }
    }

    for (const [uid, tokens] of invalidByUid) {
      await fsRemoveTokens(projectId, accessToken, `families/${familyId}/members/${uid}`, tokens);
    }

    if (opId) await markSent(projectId, accessToken, notifPath);

    return json({ sent: ok, failed: fail });
  },
} satisfies ExportedHandler<Env>;

// ---------------- Ortak: Firebase ID token doğrulama ----------------

async function authenticate(request: Request, env: Env): Promise<string | null> {
  const auth = request.headers.get("Authorization") ?? "";
  const idToken = auth.startsWith("Bearer ") ? auth.slice(7) : "";
  if (!idToken) return null;
  try {
    const { payload } = await jwtVerify(idToken, JWKS, {
      issuer: `https://securetoken.google.com/${env.FIREBASE_PROJECT_ID}`,
      audience: env.FIREBASE_PROJECT_ID,
    });
    const uid = String(payload.sub ?? "");
    return uid || null;
  } catch {
    return null;
  }
}

// ---------------- onMemberDeleted eşdeğeri ----------------

/**
 * Üye aileden çıkarıldığında `users/{targetUid}.familyId` alanını temizler
 * (Cloud Function `onMemberDeleted` eşdeğeri).
 *
 * Body: { familyId, targetUid }
 * Yetki: çağıran ya hedefin kendisi (ayrılma) ya da ailenin SAHİBİ olmalı.
 * Sahip, başka bir kullanıcının `users/{uid}` belgesini güvenlik kuralları
 * gereği doğrudan yazamadığı için bu işlem yalnızca servis hesabıyla yapılır.
 */
async function handleMemberRemoved(request: Request, env: Env): Promise<Response> {
  let body: Record<string, unknown>;
  try {
    body = (await request.json()) as Record<string, unknown>;
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  const familyId = String(body.familyId ?? "");
  const targetUid = String(body.targetUid ?? "");
  // `deleteAccount: true` → yalnızca aile bağını temizlemekle kalma; HESABI sil.
  const deleteAccount = body.deleteAccount === true;
  if (!familyId || !targetUid) {
    return json({ error: "bad_request" }, 400);
  }

  const callerUid = await authenticate(request, env);
  if (!callerUid) {
    return json({ error: "unauthorized" }, 401);
  }

  const sa = parseServiceAccount(env.SERVICE_ACCOUNT_JSON);
  const projectId = env.FIREBASE_PROJECT_ID || sa.project_id;
  const accessToken = await getAccessToken(sa);

  // Çağıranın bu ailedeki rolü (üye değilse null).
  const callerMember = await fsGet(
    projectId,
    accessToken,
    `families/${familyId}/members/${callerUid}`,
  );
  const callerRole = str(callerMember?.fields?.role);

  // ---------- (A) Sahip → başka bir üyenin HESABINI kalıcı sil ----------
  if (deleteAccount) {
    const targetMember = await fsGet(
      projectId,
      accessToken,
      `families/${familyId}/members/${targetUid}`,
    );

    const decision = decideDeleteAccount({
      callerUid,
      familyId,
      targetUid,
      callerRole,
      targetIsMember: targetMember != null,
      targetRole: str(targetMember?.fields?.role),
    });
    if (!decision.allowed) {
      return json({ error: decision.code }, decision.status);
    }

    // 1) Firebase Authentication hesabı ÖNCE silinir. Zaten yoksa hata verilmez
    //    (idempotent → bir hata sonrası tekrar deneme güvenlidir).
    const del = await deleteAuthUser(projectId, accessToken, targetUid);
    if (!del.ok && !del.body.includes("USER_NOT_FOUND")) {
      // SESSİZCE "yalnızca üyelik kaldırıldı" durumuna DÜŞME; açık hata döndür.
      console.error(`hesap silinemedi (${targetUid}): http ${del.status}`);
      return json({ error: "auth_delete_failed" }, 500);
    }

    // 2) Aile üyeliği, 3) kullanıcı profili — yetim kayıt bırakma.
    await fsDelete(projectId, accessToken, `families/${familyId}/members/${targetUid}`);
    await fsDelete(projectId, accessToken, `users/${targetUid}`);

    return json({ deleted: true, uid: targetUid });
  }

  // ---------- (B) Yalnızca aile bağını temizle (ayrılma / çıkarma) ----------
  if (callerUid !== targetUid) {
    // Başka bir üyeyi çıkarmak için çağıran ailenin SAHİBİ olmalı.
    if (callerRole !== "OWNER") {
      return json({ error: "forbidden" }, 403);
    }
  }

  // Hedefin aile bağlantısı hâlâ bu aileyse temizle.
  const userDoc = await fsGet(projectId, accessToken, `users/${targetUid}`);
  if (str(userDoc?.fields?.familyId) !== familyId) {
    return json({ skipped: true, reason: "not_in_family" });
  }

  await patchFields(projectId, accessToken, `users/${targetUid}`, {
    familyId: { nullValue: null },
    updatedAt: { timestampValue: new Date().toISOString() },
  });

  return json({ cleared: true });
}

// ---------------- Firebase ID token doğrulama yardımcıları ----------------

function parseServiceAccount(raw: string): ServiceAccount {
  const sa = JSON.parse(raw) as ServiceAccount;
  if (!sa.client_email || !sa.private_key) {
    throw new Error("SERVICE_ACCOUNT_JSON geçersiz");
  }
  if (cachedKey?.email !== sa.client_email) {
    cachedKey = null;
    cachedToken = null;
  }
  return sa;
}

async function getAccessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (cachedToken && cachedToken.exp - 60 > now) return cachedToken.value;

  if (!cachedKey || cachedKey.email !== sa.client_email) {
    const key = await importPKCS8(sa.private_key, "RS256");
    cachedKey = { key, email: sa.client_email };
  }

  const assertion = await new SignJWT({ scope: SCOPE })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(sa.client_email)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(cachedKey.key);

  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!res.ok) {
    throw new Error(`oauth2 ${res.status}: ${await res.text()}`);
  }
  const data = (await res.json()) as { access_token: string; expires_in?: number };
  cachedToken = { value: data.access_token, exp: now + (data.expires_in ?? 3600) };
  return cachedToken.value;
}

// ---------------- Firestore REST yardımcıları ----------------

const FS_BASE = "https://firestore.googleapis.com/v1";

async function fsGet(projectId: string, token: string, path: string): Promise<any | null> {
  const res = await fetch(`${FS_BASE}/projects/${projectId}/databases/(default)/documents/${path}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`firestore get ${res.status}: ${await res.text()}`);
  return await res.json();
}

async function fsList(projectId: string, token: string, path: string): Promise<any[]> {
  const res = await fetch(
    `${FS_BASE}/projects/${projectId}/databases/(default)/documents/${path}?pageSize=300`,
    { headers: { Authorization: `Bearer ${token}` } },
  );
  if (res.status === 404) return [];
  if (!res.ok) throw new Error(`firestore list ${res.status}: ${await res.text()}`);
  const data = (await res.json()) as { documents?: any[] };
  return data.documents ?? [];
}

async function fsDelete(projectId: string, token: string, path: string): Promise<void> {
  const res = await fetch(`${FS_BASE}/projects/${projectId}/databases/(default)/documents/${path}`, {
    method: "DELETE",
    headers: { Authorization: `Bearer ${token}` },
  });
  // Zaten yoksa (404) hata verme → idempotent.
  if (!res.ok && res.status !== 404) {
    throw new Error(`firestore delete ${res.status}: ${await res.text()}`);
  }
}

async function patchFields(
  projectId: string,
  token: string,
  path: string,
  fields: Record<string, unknown>,
): Promise<void> {
  const mask = Object.keys(fields)
    .map((f) => `updateMask.fieldPaths=${encodeURIComponent(f)}`)
    .join("&");
  await fetch(
    `${FS_BASE}/projects/${projectId}/databases/(default)/documents/${path}?${mask}`,
    {
      method: "PATCH",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ fields }),
    },
  );
}

async function markSent(projectId: string, token: string, path: string): Promise<void> {
  await patchFields(projectId, token, path, { sent: { booleanValue: true } });
}

async function fsRemoveTokens(
  projectId: string,
  token: string,
  path: string,
  tokens: string[],
): Promise<void> {
  const doc = await fsGet(projectId, token, path);
  if (!doc) return;
  const current = arr(doc.fields?.fcmTokens)
    .map((v: any) => String(v.stringValue ?? ""))
    .filter((t: string) => t && !tokens.includes(t));
  const values = current.map((t: string) => ({ stringValue: t }));
  await fetch(
    `${FS_BASE}/projects/${projectId}/databases/(default)/documents/${path}?updateMask.fieldPaths=fcmTokens`,
    {
      method: "PATCH",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ fields: { fcmTokens: { arrayValue: { values } } } }),
    },
  );
}

// ---------------- FCM ----------------

async function sendFcm(
  projectId: string,
  token: string,
  fcmToken: string,
  data: Record<string, string>,
): Promise<{ ok: boolean; status: number; body: string }> {
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      message: {
        token: fcmToken,
        data,
        android: { priority: "high" },
      },
    }),
  });
  return { ok: res.ok, status: res.status, body: res.ok ? "" : await res.text() };
}

function isInvalidToken(body: string): boolean {
  return body.includes("registration-token-not-registered") || body.includes("invalid-argument");
}

// ---------------- Firebase Authentication (Admin REST) ----------------

/**
 * `users/{uid}` kimlik hesabını kalıcı olarak siler (Firebase Authentication).
 *
 * Yönetici yetkisi yalnızca **sunucuda**, servis hesabıyla kullanılır; APK'da sır
 * yoktur. Kimlik doğrulama yetkisi `SCOPE` içindeki `identitytoolkit` ile alınır.
 * Hesap zaten yoksa `USER_NOT_FOUND` döner (çağıran bunu başarı sayar).
 */
async function deleteAuthUser(
  projectId: string,
  token: string,
  uid: string,
): Promise<{ ok: boolean; status: number; body: string }> {
  const res = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${projectId}/accounts:delete`,
    {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ localId: uid }),
    },
  );
  const body = res.ok ? "" : await res.text();
  return { ok: res.ok, status: res.status, body };
}

// ---------------- Firestore değer çözümleyiciler ----------------

function str(f: any): string | null {
  return typeof f?.stringValue === "string" ? f.stringValue : null;
}

function bool(f: any): boolean | null {
  return typeof f?.booleanValue === "boolean" ? f.booleanValue : null;
}

function arr(f: any): any[] {
  return Array.isArray(f?.arrayValue?.values) ? f.arrayValue.values : [];
}

function formatPlannedTime(millis: number, timezone: string): string {
  if (!millis || millis <= 0) return "";
  try {
    return new Intl.DateTimeFormat("tr-TR", {
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
      timeZone: timezone,
    }).format(new Date(millis));
  } catch {
    return "";
  }
}

function json(obj: unknown, status = 200): Response {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}
