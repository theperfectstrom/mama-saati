/**
 * `deleteMemberAccount` yetki kararı — saf (yan etkisiz) fonksiyon.
 *
 * Firestore/Auth çağrılarından ayrı tutulur; böylece canlı projeye veya
 * yönetici kimlik bilgisine ihtiyaç duymadan birim testleriyle doğrulanabilir
 * (bkz. `deleteMemberPolicy.test.ts`).
 *
 * Güvenlik notu: Yetki yalnızca burada (sunucuda) verilir. İstemcide silme
 * düğmesini gizlemek yeterli değildir; aynı çağrı doğrudan yapılsa bile
 * sahip olmayan çağıran reddedilir.
 */

export interface FamilyLike {
  ownerUid?: string | null;
}

export interface MemberLike {
  role?: string | null;
}

export interface DeleteMemberRequest {
  /** Çağıranın kimliği (request.auth.uid); giriş yoksa null. */
  callerUid: string | null | undefined;
  familyId: string;
  targetUid: string;
  /** `families/{familyId}` anlık görüntüsü; yoksa null. */
  family: FamilyLike | null;
  /** `families/{familyId}/members/{callerUid}` anlık görüntüsü; yoksa null. */
  callerMember: MemberLike | null;
  /** `families/{familyId}/members/{targetUid}` anlık görüntüsü; yoksa null. */
  targetMember: MemberLike | null;
}

/** Reddetme nedeni → callable `HttpsError` kodu. */
export type DeleteDenialCode =
  | "unauthenticated"
  | "invalid-argument"
  | "not-found"
  | "permission-denied"
  | "failed-precondition";

export type DeleteDecision =
  | { allowed: true }
  | { allowed: false; code: DeleteDenialCode; message: string };

function hasOwnerRole(member: MemberLike | null): boolean {
  return String(member?.role ?? "").trim().toUpperCase() === "OWNER";
}

/**
 * Silme isteğine izin verilip verilmeyeceğine karar verir. Yan etkisi yoktur.
 *
 * Kurallar:
 *  1. Çağıran giriş yapmış olmalı.
 *  2. familyId ve targetUid dolu olmalı.
 *  3. Çağıran hedefin kendisi olmamalı (sahip kendini bu yolla silemez).
 *  4. Aile var olmalı ve çağıran hem `ownerUid` hem de rol olarak sahip olmalı.
 *  5. Hedef var olan bir üye olmalı ve rolü OWNER olmamalı.
 */
export function decideDeleteMember(req: DeleteMemberRequest): DeleteDecision {
  if (!req.callerUid) {
    return {
      allowed: false,
      code: "unauthenticated",
      message: "Bu işlem için giriş yapmanız gerekiyor.",
    };
  }
  if (!req.familyId || !req.targetUid) {
    return {
      allowed: false,
      code: "invalid-argument",
      message: "familyId ve targetUid zorunludur.",
    };
  }
  if (req.targetUid === req.callerUid) {
    return {
      allowed: false,
      code: "failed-precondition",
      message: "Sahip kendi hesabını bu yolla silemez.",
    };
  }
  if (!req.family) {
    return { allowed: false, code: "not-found", message: "Aile bulunamadı." };
  }
  const callerIsOwner =
    req.family.ownerUid === req.callerUid && hasOwnerRole(req.callerMember);
  if (!callerIsOwner) {
    return {
      allowed: false,
      code: "permission-denied",
      message: "Bu işlemi yalnızca aile sahibi yapabilir.",
    };
  }
  if (!req.targetMember) {
    return { allowed: false, code: "not-found", message: "Üye bulunamadı." };
  }
  if (hasOwnerRole(req.targetMember)) {
    return {
      allowed: false,
      code: "failed-precondition",
      message: "Aile sahibi silinemez.",
    };
  }
  return { allowed: true };
}
