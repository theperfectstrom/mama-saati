/**
 * `decideDeleteAccount` birim testleri.
 *
 * Amaç: "Sahip başka bir kullanıcıyı silebilir" özelliğinde yetkinin YALNIZCA
 * aile sahibinde olduğunu ve sahip olmayan / anonim çağıranların — isteği
 * doğrudan (arayüzü atlayarak) gönderseler bile — reddedildiğini kanıtlamak.
 *
 * Çalıştırma (push-worker dizini):
 *   npm test        → node --test src/deleteMemberPolicy.test.ts
 */

import { test } from "node:test";
import assert from "node:assert/strict";
import { decideDeleteAccount, type DeleteAccountRequest } from "./deleteMemberPolicy.ts";

function request(overrides: Partial<DeleteAccountRequest> = {}): DeleteAccountRequest {
  return {
    callerUid: "owner-1",
    familyId: "family-1",
    targetUid: "member-2",
    callerRole: "OWNER",
    targetIsMember: true,
    targetRole: "MEMBER",
    ...overrides,
  };
}

test("sahip başka bir üyenin hesabını silebilir", () => {
  assert.deepEqual(decideDeleteAccount(request()), { allowed: true });
});

test("giriş yapmamış çağıran reddedilir (401)", () => {
  const d = decideDeleteAccount(request({ callerUid: null }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.status, 401);
  assert.equal(d.allowed === false && d.code, "unauthorized");
});

test("normal üye BAŞKA bir üyeyi silemez (403 owner_required)", () => {
  const d = decideDeleteAccount(request({ callerUid: "member-9", callerRole: "MEMBER" }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.status, 403);
  assert.equal(d.allowed === false && d.code, "owner_required");
});

test("hiç üye olmayan çağıran silemez (403 owner_required)", () => {
  const d = decideDeleteAccount(request({ callerUid: "stranger", callerRole: null }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.code, "owner_required");
});

test("sahip KENDİ hesabını bu yolla silemez (403 self_delete_forbidden)", () => {
  const d = decideDeleteAccount(request({ targetUid: "owner-1" }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.code, "self_delete_forbidden");
});

test("ailede olmayan hedef silinemez (404 member_not_found)", () => {
  const d = decideDeleteAccount(request({ targetIsMember: false, targetRole: null }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.status, 404);
  assert.equal(d.allowed === false && d.code, "member_not_found");
});

test("SAHİP rolündeki hedef korunur (403 owner_protected)", () => {
  const d = decideDeleteAccount(request({ targetRole: "OWNER" }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.code, "owner_protected");
});

test("eksik parametreler reddedilir (400)", () => {
  const d = decideDeleteAccount(request({ familyId: "" }));
  assert.equal(d.allowed, false);
  assert.equal(d.allowed === false && d.status, 400);
  assert.equal(d.allowed === false && d.code, "bad_request");
});
