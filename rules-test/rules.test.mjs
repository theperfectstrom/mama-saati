// Firestore güvenlik kuralları testleri (emülatör). Çalıştırma: rules-test klasöründe `npm test`.
// Uygulamanın gerçek toplu yazımları (FamilyRemote.createFamily / joinFamily) taklit edilir.
import { after, before, beforeEach, test } from "node:test";
import { readFileSync } from "node:fs";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, serverTimestamp, setDoc, writeBatch } from "firebase/firestore";

const FAMILY = "aile1";
const CODE = "ABC123";
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-mama-rules",
    firestore: { rules: readFileSync(process.env.RULES_FILE ?? new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});

after(async () => {
  await env.cleanup();
});

beforeEach(async () => {
  await env.clearFirestore();
});

function db(uid) {
  return env.authenticatedContext(uid).firestore();
}

function familyData(ownerUid, inviteCode = CODE) {
  return {
    name: "Aile",
    catName: "Kedi",
    catPhotoUrl: null,
    species: "CAT",
    timezone: "Europe/Istanbul",
    ownerUid,
    inviteCode,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function memberData(role) {
  return {
    displayName: "Ad",
    role,
    joinedAt: serverTimestamp(),
    notificationsEnabled: true,
    fcmTokens: [],
  };
}

function createFamilyBatch(store, uid, { ownerUid = uid, code = CODE, familyCode = code } = {}) {
  const batch = writeBatch(store);
  batch.set(doc(store, `families/${FAMILY}`), familyData(ownerUid, familyCode));
  batch.set(doc(store, `inviteCodes/${code}`), { familyId: FAMILY, createdAt: serverTimestamp() });
  batch.set(doc(store, `families/${FAMILY}/members/${uid}`), memberData("OWNER"));
  batch.set(
    doc(store, `users/${uid}`),
    { familyId: FAMILY, displayName: "Ad", updatedAt: serverTimestamp() },
    { merge: true },
  );
  return batch;
}

function joinBatch(store, uid, role = "MEMBER") {
  const batch = writeBatch(store);
  batch.set(doc(store, `families/${FAMILY}/members/${uid}`), memberData(role), { merge: true });
  batch.set(
    doc(store, `users/${uid}`),
    { familyId: FAMILY, displayName: "Ad", updatedAt: serverTimestamp() },
    { merge: true },
  );
  return batch;
}

async function givenFamilyOf(ownerUid) {
  await assertSucceeds(createFamilyBatch(db(ownerUid), ownerUid).commit());
}

test("aile kuran kişi sahip olur (uygulamanın akışı)", async () => {
  await givenFamilyOf("sahip");
  const snap = await getDoc(doc(db("sahip"), `families/${FAMILY}/members/sahip`));
  if (snap.data().role !== "OWNER") throw new Error("sahip rolü yazılmadı");
});

test("davet koduyla katılan MEMBER olur ve aileyi okur (uygulamanın akışı)", async () => {
  await givenFamilyOf("sahip");
  const code = await getDoc(doc(db("uye"), `inviteCodes/${CODE}`));
  if (code.data().familyId !== FAMILY) throw new Error("davet kodu aileyi göstermiyor");
  await assertSucceeds(joinBatch(db("uye"), "uye").commit());
  await assertSucceeds(getDoc(doc(db("uye"), `families/${FAMILY}`)));
});

test("katılan kişi kendini OWNER yapamaz", async () => {
  await givenFamilyOf("sahip");
  await assertFails(joinBatch(db("saldirgan"), "saldirgan", "OWNER").commit());
});

test("var olan aileye sonradan OWNER üyelik yazılamaz", async () => {
  await givenFamilyOf("sahip");
  await assertSucceeds(joinBatch(db("uye"), "uye").commit());
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`families/${FAMILY}/members/uye`).delete();
  });
  const store = db("uye");
  await assertFails(setDoc(doc(store, `families/${FAMILY}/members/uye`), memberData("OWNER")));
});

test("aile başkası adına kurulamaz", async () => {
  const store = db("saldirgan");
  await assertFails(setDoc(doc(store, `families/${FAMILY}`), familyData("kurban")));
});

test("davet kodu başka bir aileye ya da yanlış koda bağlanamaz", async () => {
  await givenFamilyOf("sahip");
  const store = db("saldirgan");
  await assertFails(
    setDoc(doc(store, "inviteCodes/ZZZ999"), { familyId: FAMILY, createdAt: serverTimestamp() }),
  );
  await env.clearFirestore();
  await assertFails(createFamilyBatch(db("sahip"), "sahip", { code: "ZZZ999", familyCode: CODE }).commit());
});

test("sahip olmayan üye başkasını aileden çıkaramaz", async () => {
  await givenFamilyOf("sahip");
  await assertSucceeds(joinBatch(db("uye1"), "uye1").commit());
  await assertSucceeds(joinBatch(db("uye2"), "uye2").commit());
  await assertFails(deleteDoc(doc(db("uye1"), `families/${FAMILY}/members/uye2`)));
  await assertSucceeds(deleteDoc(doc(db("sahip"), `families/${FAMILY}/members/uye2`)));
});
