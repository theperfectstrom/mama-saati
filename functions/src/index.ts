/**
 * Kedi Mama — Cloud Functions
 *
 * İki tetikleyici vardır:
 *
 * 1. `onMealNotification`
 *    - Tetiklenme: `families/{familyId}/notifications/{notificationId}` belgesi **oluşturulurken**.
 *    - Görev: "MAMA VERİLDİ" / "geri alındı" olayını diğer üyelere FCM data mesajı olarak iletir.
 *    - Idempotency: transaction ile belge `sent=false` iken `sent=true` yapılır (claim).
 *      İlk gönderim kazanır; aynı belge için ikinci kez gönderim yapılmaz.
 *    - Kendi işlemini yapan üyeye mesaj gönderilmez (actorUid hariç tutulur).
 *
 * 2. `onMemberDeleted`
 *    - Tetiklenme: `families/{familyId}/members/{uid}` silinirken.
 *    - Görev: kullanıcının `users/{uid}.familyId` bağını temizler; böylece eski üye
 *      güvenlik kurallarındaki "üyelik" kontrolünden geçemez.
 *
 * 3. `deleteMemberAccount` (callable)
 *    - Çağrı: aile sahibi, başka bir üyenin hesabını kalıcı olarak siler.
 *    - Yetki: `deleteMemberPolicy.ts` (saf fonksiyon, birim testlidir).
 *    - Silinenler: üyelik belgesi, `users/{uid}` profili ve Firebase Auth hesabı.
 *
 * Data mesaj anahtarları `app/.../notify/FcmService.kt` ile paylaşılan sözleşmedir:
 * type, familyId, mealId, actorUid, actorName, catName, plannedTimeText.
 */

import * as admin from "firebase-admin";
import { onDocumentCreated, onDocumentDeleted } from "firebase-functions/v2/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";

import { decideDeleteMember } from "./deleteMemberPolicy";

admin.initializeApp();

const db = admin.firestore();

// ---- FCM data mesajı sözleşmesi (FcmService.kt ile birebir) ----
const TYPE = "type";
const TYPE_MEAL_FED = "MEAL_FED";
const TYPE_MEAL_UNDONE = "MEAL_UNDONE";
const FAMILY_ID = "familyId";
const MEAL_ID = "mealId";
const ACTOR_UID = "actorUid";
const ACTOR_NAME = "actorName";
const CAT_NAME = "catName";
const PLANNED_TIME_TEXT = "plannedTimeText";

const path = {
  family: (familyId: string) => `families/${familyId}`,
  members: (familyId: string) => `families/${familyId}/members`,
  user: (uid: string) => `users/${uid}`,
};

interface MemberDoc {
  uid: string;
  displayName?: string;
  role?: string;
  notificationsEnabled?: boolean;
  fcmTokens?: string[];
}

/**
 * Bildirim defteri belgesi oluştuğunda üyelerin token'larına data mesajı gönderir.
 * `sent=true` claim'i transaction içinde yapılır; çift gönderim engellenir.
 */
export const onMealNotification = onDocumentCreated(
  "families/{familyId}/notifications/{notificationId}",
  async (event) => {
    const familyId = event.params.familyId as string;
    const notificationId = event.params.notificationId as string;
    const snapshot = event.data;
    if (!snapshot) return;

    const data = snapshot.data();
    const type = data.type;
    if (type !== TYPE_MEAL_FED && type !== TYPE_MEAL_UNDONE) {
      // Beklenmeyen tip: sessizce geç (yine de işlenmiş sayılır).
      return;
    }

    // Idempotency claim: yalnızca sent == false iken devam et.
    const claimRef = snapshot.ref;
    const claimed = await db.runTransaction(async (tx) => {
      const snap = await tx.get(claimRef);
      if (!snap.exists) return false;
      if (snap.data()?.sent === true) return false; // daha önce gönderildi
      tx.update(claimRef, {
        sent: true,
        sentAt: admin.firestore.FieldValue.serverTimestamp(),
      });
      return true;
    });
    if (!claimed) {
      console.log(`notifications/${notificationId}: zaten gönderildi, atlanıyor.`);
      return;
    }

    try {
      await deliverNotification(familyId, data, notificationId);
    } catch (err) {
      console.error(`Bildirim gönderilemedi (${notificationId}):`, err);
    }
  },
);

async function deliverNotification(
  familyId: string,
  data: admin.firestore.DocumentData,
  notificationId: string,
): Promise<void> {
  const actorUid: string = data.actorUid ?? "";
  const mealId: string = data.mealId ?? "";
  const actorName: string = String(data.actorName ?? "Bir aile üyesi");

  const familySnap = await db.doc(path.family(familyId)).get();
  if (!familySnap.exists) {
    console.log(`Aile belgesi yok: ${familyId}`);
    return;
  }
  const family = familySnap.data()!;
  const catName: string = String(family.catName ?? "Kedi");
  const familyTimezone: string = String(family.timezone ?? "Europe/Istanbul");

  const plannedTimeText = formatPlannedTime(data.plannedAt, familyTimezone);

  const membersSnap = await db.collection(path.members(familyId)).get();
  const targetTokens: string[] = [];
  const invalidTokensByUid = new Map<string, string[]>();

  for (const memberSnap of membersSnap.docs) {
    const member = memberSnap.data() as MemberDoc;
    const uid = memberSnap.id;
    if (uid === actorUid) continue; // kendi işleminin yankısını gönderme
    if (member.notificationsEnabled === false) continue;
    const tokens = (member.fcmTokens ?? []).filter((t) => typeof t === "string" && t.length > 0);
    targetTokens.push(...tokens);
  }

  if (targetTokens.length === 0) {
    console.log(`Hedef token yok (${notificationId}) — bildirim atlandı.`);
    return;
  }

  const message: admin.messaging.MulticastMessage = {
    tokens: targetTokens,
    data: {
      [TYPE]: String(data.type),
      [FAMILY_ID]: familyId,
      [MEAL_ID]: mealId,
      [ACTOR_UID]: actorUid,
      [ACTOR_NAME]: actorName,
      [CAT_NAME]: catName,
      [PLANNED_TIME_TEXT]: plannedTimeText,
    },
  };

  const result = await admin.messaging().sendEachForMulticast(message);
  console.log(
    `[${notificationId}] ${result.successCount}/${result.failureCount} token'a gönderildi (${typeLabel(data.type)}).`,
  );

  // Geçersiz token'ları üye belgelerinden temizle.
  result.responses.forEach((resp, index) => {
    const token = targetTokens[index];
    if (!resp.success) {
      const reason = resp.error?.message ?? "unknown";
      console.warn(`Token başarısız (${token?.slice(0, 12)}…): ${reason}`);
      if (isInvalidTokenError(resp.error?.code)) {
        for (const memberSnap of membersSnap.docs) {
          const member = memberSnap.data() as MemberDoc;
          if (member.fcmTokens?.includes(token)) {
            invalidTokensByUid.set(memberSnap.id, [
              ...(invalidTokensByUid.get(memberSnap.id) ?? []),
              token,
            ]);
          }
        }
      }
    }
  });

  for (const [uid, tokens] of invalidTokensByUid) {
    await db
      .doc(`${path.members(familyId)}/${uid}`)
      .update({ fcmTokens: admin.firestore.FieldValue.arrayRemove(...tokens) })
      .catch((err) => console.warn(`Token temizlenemedi (${uid}):`, err));
  }
}

/** plannedAt (Firestore Timestamp) → ailenin saat diliminde "HH:mm". */
function formatPlannedTime(plannedAt: unknown, timezone: string): string {
  if (!(plannedAt instanceof admin.firestore.Timestamp)) return "";
  try {
    return new Intl.DateTimeFormat("tr-TR", {
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
      timeZone: timezone,
    }).format(plannedAt.toDate());
  } catch {
    return "";
  }
}

function typeLabel(type: string): string {
  return type === TYPE_MEAL_FED ? "mama verildi" : "geri alındı";
}

function isInvalidTokenError(code: string | undefined): boolean {
  return (
    code === "messaging/registration-token-not-registered" ||
    code === "messaging/invalid-registration-token"
  );
}

/**
 * Üye belgesi silindiğinde kullanıcının users/{uid}.familyId bağını temizler.
 * Güvenlik kuralları üyeliği users.{familyId} üzerinden doğruladığı için
 * ayrılan/çıkarılan üye veriye erişemez hale gelir.
 */
export const onMemberDeleted = onDocumentDeleted(
  "families/{familyId}/members/{uid}",
  async (event) => {
    const familyId = event.params.familyId as string;
    const uid = event.params.uid as string;
    try {
      const userSnap = await db.doc(path.user(uid)).get();
      if (userSnap.exists && userSnap.data()?.familyId === familyId) {
        await db.doc(path.user(uid)).update({
          familyId: null,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      }
    } catch (err) {
      console.warn(`users/${uid} bağı temizlenemedi:`, err);
    }
  },
);

/**
 * Aile sahibi, başka bir üyenin hesabını KALICI olarak siler.
 *
 * Çağrı verisi: `{ familyId: string, targetUid: string }`.
 *
 * Yetki zinciri (sunucu tarafında zorunlu — bkz. `decideDeleteMember`):
 *   1. Çağıran giriş yapmış olmalı.
 *   2. Çağıran, ailenin `ownerUid`'i VE üyelik rolü "OWNER" olmalı.
 *   3. Hedef, çağıranın kendisi olmamalı; hedef var olan bir üye ve rolü OWNER olmamalı.
 *
 * Silme sırası:
 *   1. Firebase Authentication hesabı (önce; böylece bir hata sonrası tekrar
 *      denendiğinde yöntem idempotent kalır — hesap yoksa hata verilmez).
 *   2. `families/{familyId}/members/{targetUid}` (tetikleyici users bağını temizler).
 *   3. `users/{targetUid}` profili.
 *
 * Yönetici kimlik bilgileri yalnızca sunucuda (Admin SDK) bulunur; APK içinde sır yoktur.
 */
export const deleteMemberAccount = onCall(async (request) => {
  const familyId = String(request.data?.familyId ?? "").trim();
  const targetUid = String(request.data?.targetUid ?? "").trim();
  const callerUid = request.auth?.uid ?? null;

  const [familySnap, callerMemberSnap, targetMemberSnap] = familyId
    ? await Promise.all([
        db.doc(path.family(familyId)).get(),
        callerUid ? db.doc(`${path.members(familyId)}/${callerUid}`).get() : Promise.resolve(null),
        targetUid ? db.doc(`${path.members(familyId)}/${targetUid}`).get() : Promise.resolve(null),
      ])
    : [null, null, null];

  const decision = decideDeleteMember({
    callerUid,
    familyId,
    targetUid,
    family: familySnap?.exists ? (familySnap.data() ?? null) : null,
    callerMember: callerMemberSnap?.exists ? (callerMemberSnap.data() ?? null) : null,
    targetMember: targetMemberSnap?.exists ? (targetMemberSnap.data() ?? null) : null,
  });

  if (!decision.allowed) {
    throw new HttpsError(decision.code, decision.message);
  }

  // 1) Kimlik hesabı — idempotent (hesap zaten yoksa hata verilmez).
  try {
    await admin.auth().deleteUser(targetUid);
  } catch (err: any) {
    if (err?.code !== "auth/user-not-found") {
      console.error(`Auth hesabı silinemedi (${targetUid}):`, err);
      throw new HttpsError("internal", "Hesap silinemedi. Lütfen tekrar deneyin.");
    }
  }

  // 2) Aile üyeliği.
  await db.doc(`${path.members(familyId)}/${targetUid}`).delete();

  // 3) Kullanıcı profili.
  await db.doc(path.user(targetUid)).delete().catch((err) => {
    console.warn(`users/${targetUid} silinemedi:`, err);
  });

  console.log(`Üye hesabı silindi: family=${familyId} target=${targetUid} by=${callerUid}`);
  return { ok: true, deletedUid: targetUid };
});