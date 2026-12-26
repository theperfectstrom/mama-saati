/**
 * Üye **hesabı silme** yetki kararı — saf (yan etkisiz) fonksiyon.
 *
 * Cloudflare Worker'dan (ve canlı Firestore/Auth'tan) bağımsız tutulur; böylece
 * kimlik bilgisine veya ağa ihtiyaç duymadan birim testleriyle doğrulanabilir
 * (bkz. `deleteMemberPolicy.test.ts`).
 *
 * Güvenlik notu: Yetki yalnızca burada (sunucuda) verilir. İstemcide silme
 * düğmesini gizlemek yeterli değildir; sahip olmayan bir çağıran isteği
 * doğrudan (arayüzü atlayarak) gönderse bile reddedilir.
 */

export interface DeleteAccountRequest {
  /** Çağıranın kimliği (doğrulanmış ID token `sub`); yoksa null. */
  callerUid: string | null;
  familyId: string;
  targetUid: string;
  /** `families/{familyId}/members/{callerUid}` rolü; çağıran üye değilse null. */
  callerRole: string | null;
  /** Hedefin bu ailede üyelik belgesi var mı? */
  targetIsMember: boolean;
  /** `families/{familyId}/members/{targetUid}` rolü; belge yoksa null. */
  targetRole: string | null;
}

export type DeleteAccountDecision =
  | { allowed: true }
  | { allowed: false; status: number; code: string };

/**
 * Hesap silme isteğine izin verilip verilmeyeceğine karar verir. Yan etkisi yoktur.
 *
 * Kurallar:
 *  1. Çağıran giriş yapmış olmalı → 401.
 *  2. familyId ve targetUid dolu olmalı → 400.
 *  3. Çağıran hedefin kendisi olmamalı (sahip kendini bu yolla silemez) → 403.
 *  4. Çağıran ailenin SAHİBİ olmalı → 403.
 *  5. Hedef bu ailenin üyesi olmalı → 404.
 *  6. Hedef SAHİP rolünde olmamalı (korunan/son sahip hesabı) → 403.
 */
export function decideDeleteAccount(req: DeleteAccountRequest): DeleteAccountDecision {
  if (!req.callerUid) {
    return { allowed: false, status: 401, code: "unauthorized" };
  }
  if (!req.familyId || !req.targetUid) {
    return { allowed: false, status: 400, code: "bad_request" };
  }
  if (req.targetUid === req.callerUid) {
    return { allowed: false, status: 403, code: "self_delete_forbidden" };
  }
  if (req.callerRole !== "OWNER") {
    return { allowed: false, status: 403, code: "owner_required" };
  }
  if (!req.targetIsMember) {
    return { allowed: false, status: 404, code: "member_not_found" };
  }
  if (req.targetRole === "OWNER") {
    return { allowed: false, status: 403, code: "owner_protected" };
  }
  return { allowed: true };
}
