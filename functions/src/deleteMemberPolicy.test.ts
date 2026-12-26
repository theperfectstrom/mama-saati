/**
 * `decideDeleteMember` birim testleri.
 *
 * Amaç: "Sahip başka bir kullanıcıyı silebilir" özelliğinde yetkinin YALNIZCA
 * aile sahibinde olduğunu ve sahip olmayan/anonim çağıranların — çağrıyı
 * doğrudan (arayüzü atlayarak) yapsalar bile — reddedildiğini kanıtlamak.
 *
 * Çalıştırma: `npm test` (functions dizini) ya da
 *   node --test src/deleteMemberPolicy.test.ts
 *
 * Not: Bu test yalnızca yetki kararını (saf fonksiyon) doğrular; gerçek
 * Firestore/Auth üzerindeki uçtan uca silme davranışı yayınlanmış backend
 * gerektirir (bkz. docs/DELETE_USER_FEATURE.md).
 */

import { test } from "node:test";
import assert from "node:assert/strict";
import {
  decideDeleteMember,
  type DeleteMemberRequest,
} from "./deleteMemberPolicy.ts";

const OWNER = { role: "OWNER" };
const MEMBER = { role: "MEMBER" };

function request(overrides: Partial<DeleteMemberRequest> = {}): DeleteMemberRequest {
  return {
    callerUid: "owner-1",
    familyId: "family-1",
    targetUid: "member-2",
    family: { ownerUid: "owner-1" },
    callerMember: OWNER,
    targetMember: MEMBER,
    ...overrides,
  };
}

test("sahip başka bir üyeyi silebilir", () => {
  assert.deepEqual(decideDeleteMember(request()), { allowed: true });
});

test("giriş yapmamış çağıran reddedilir", () => {
  const decision = decideDeleteMember(request({ callerUid: null }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "unauthenticated");
});

test("normal üye BAŞKA bir üyeyi silemez (yetki yok)", () => {
  // Çağıran hem aile belgesindeki ownerUid değil hem de rolü MEMBER.
  const decision = decideDeleteMember(
    request({ callerUid: "member-2", callerMember: MEMBER, targetUid: "member-3", targetMember: MEMBER }),
  );
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "permission-denied");
});

test("rolü OWNER görünse bile aile ownerUid'i farklıysa reddedilir", () => {
  const decision = decideDeleteMember(
    request({ callerUid: "impostor", callerMember: OWNER }),
  );
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "permission-denied");
});

test("aile ownerUid'i eşleşse bile üyelik rolü OWNER değilse reddedilir", () => {
  const decision = decideDeleteMember(request({ callerMember: MEMBER }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "permission-denied");
});

test("sahip kendi hesabını silemez", () => {
  const decision = decideDeleteMember(request({ targetUid: "owner-1" }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "failed-precondition");
});

test("olmayan bir aile için silme reddedilir", () => {
  const decision = decideDeleteMember(request({ family: null }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "not-found");
});

test("aile üyesi olmayan hedef silinemez", () => {
  const decision = decideDeleteMember(request({ targetMember: null }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "not-found");
});

test("sahip rolündeki bir hedef silinemez", () => {
  const decision = decideDeleteMember(
    request({ targetUid: "co-owner", targetMember: OWNER }),
  );
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "failed-precondition");
});

test("eksik parametreler reddedilir", () => {
  const decision = decideDeleteMember(request({ familyId: "" }));
  assert.equal(decision.allowed, false);
  assert.equal(decision.allowed === false && decision.code, "invalid-argument");
});
