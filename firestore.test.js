const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_parent_123";
const BOB_UID = "bob_parent_456";
const DR_UID = "doctor_viewer_789";

const SAMPLE_HASH_1 = "a".repeat(64);
const SAMPLE_HASH_2 = "b".repeat(64);
const SAMPLE_OTP_HASH = "c".repeat(64);
const SAMPLE_LOOKUP_HASH = "d".repeat(64);

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUserPayload(uid, role = "PARENT", displayName = "Alice Rivera") {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    displayName,
    role,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validChildPayload(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    fullName: "Maya Rivera",
    dateOfBirth: "2021-04-15",
    bloodGroup: "O+",
    allergies: "Peanuts",
    emergencyContactName: "Carlos Rivera",
    emergencyContactPhone: "+1 555-0192",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validQrSharePayload(uid, overrides = {}) {
  const now = Date.now();
  return {
    ownerUserId: uid,
    childId: "child_01",
    mode: "QR",
    selectedCategories: ["PROFILE", "ALLERGIES"],
    scopedSnapshot: {
      patientLabel: "Maya Rivera",
      dateOfBirth: "2021-04-15",
      allergies: "Peanuts",
    },
    durationMinutes: 60,
    qrTokenHash: SAMPLE_HASH_1,
    qrRotatedAt: new Date(now - 2000),
    failedAttempts: 0,
    maxAttempts: 5,
    revoked: false,
    expiresAt: new Date(now + 60 * 60 * 1000),
    createdAt: new Date(now - 2000),
    updatedAt: new Date(now - 2000),
    ...overrides,
  };
}

function validOtpSharePayload(uid, overrides = {}) {
  const now = Date.now();
  return {
    ownerUserId: uid,
    childId: "child_01",
    mode: "OTP",
    selectedCategories: ["BLOOD_GROUP", "ALLERGIES"],
    scopedSnapshot: {
      patientLabel: "Shared Patient",
      bloodGroup: "O+",
      allergies: "Peanuts",
    },
    durationMinutes: 15,
    otpHash: SAMPLE_OTP_HASH,
    failedAttempts: 0,
    maxAttempts: 5,
    revoked: false,
    expiresAt: new Date(now + 15 * 60 * 1000),
    createdAt: new Date(now - 2000),
    updatedAt: new Date(now - 2000),
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write user profiles, children, or share sessions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("children").get());
  await assertFails(unauthDb.collection("share_sessions").doc("s1").set(validQrSharePayload(ALICE_UID)));
  await assertFails(unauthDb.collection("otp_lookups").doc(SAMPLE_LOOKUP_HASH).get());
});

test("User profile create, partial update, immutable role, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, "PARENT", "Alice Rivera"))
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Dr. Alice Rivera",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "VIEWER",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("Parent can CRUD own child profiles; cross-user access strictly denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const childRef = aliceDb.collection("users").doc(ALICE_UID).collection("children").doc("child_01");

  await assertSucceeds(childRef.set(validChildPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("children").get());
  await assertSucceeds(
    childRef.update({
      allergies: "Peanuts, Tree Nuts",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("children").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("children").doc("child_01").get());
});

test("QR Share Session: create, rotate token, doctor read-only get, no list enumeration, revoke blocks doctor", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const drDb = testEnv.authenticatedContext(DR_UID).firestore();
  const sessionRef = aliceDb.collection("share_sessions").doc("qr_session_01");

  // Parent creates QR session (no otpHash allowed in QR mode)
  await assertSucceeds(sessionRef.set(validQrSharePayload(ALICE_UID)));

  // Reject QR session exceeding 65m ceiling
  await assertFails(
    aliceDb.collection("share_sessions").doc("qr_too_long").set(
      validQrSharePayload(ALICE_UID, { expiresAt: new Date(Date.now() + 90 * 60 * 1000) })
    )
  );

  // Reject QR session mixing in otpHash
  await assertFails(
    aliceDb.collection("share_sessions").doc("qr_mixed").set(
      validQrSharePayload(ALICE_UID, { otpHash: SAMPLE_OTP_HASH })
    )
  );

  // Doctor can GET active unrevoked QR session, but CANNOT list all sessions
  await assertSucceeds(drDb.collection("share_sessions").doc("qr_session_01").get());
  await assertFails(drDb.collection("share_sessions").get());
  // Owner can list only own sessions
  await assertSucceeds(aliceDb.collection("share_sessions").where("ownerUserId", "==", ALICE_UID).get());

  // Doctor CANNOT mutate scopedSnapshot or rotate token or revoke
  await assertFails(
    drDb.collection("share_sessions").doc("qr_session_01").update({
      qrTokenHash: SAMPLE_HASH_2,
      qrRotatedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    drDb.collection("share_sessions").doc("qr_session_01").update({
      revoked: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Parent rotates QR token cleanly
  await assertSucceeds(
    sessionRef.update({
      qrTokenHash: SAMPLE_HASH_2,
      qrRotatedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Parent revokes session
  await assertSucceeds(
    sessionRef.update({
      revoked: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Doctor is immediately blocked from reading revoked session
  await assertFails(drDb.collection("share_sessions").doc("qr_session_01").get());
  // Owner can still read own revoked session for status UI
  await assertSucceeds(sessionRef.get());
});

test("OTP Share Session & Non-Enumerable Lookup: create, doctor increment failedAttempts only, lockout, revoke", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const drDb = testEnv.authenticatedContext(DR_UID).firestore();
  const now = Date.now();
  const expiresAt = new Date(now + 15 * 60 * 1000);

  const sessionRef = aliceDb.collection("share_sessions").doc("otp_session_01");
  const lookupRef = aliceDb.collection("otp_lookups").doc(SAMPLE_LOOKUP_HASH);

  await assertSucceeds(sessionRef.set(validOtpSharePayload(ALICE_UID, { expiresAt })));
  await assertSucceeds(
    lookupRef.set({
      ownerUserId: ALICE_UID,
      sessionId: "otp_session_01",
      revoked: false,
      expiresAt,
      createdAt: new Date(now - 2000),
      updatedAt: new Date(now - 2000),
    })
  );

  // Enumeration of otp_lookups is strictly forbidden
  await assertFails(drDb.collection("otp_lookups").get());
  await assertFails(aliceDb.collection("otp_lookups").get());

  // Point lookup by valid SHA-256 hash succeeds for signed-in doctor
  await assertSucceeds(drDb.collection("otp_lookups").doc(SAMPLE_LOOKUP_HASH).get());

  // Doctor can increment failedAttempts by exactly +1
  await assertSucceeds(
    drDb.collection("share_sessions").doc("otp_session_01").update({
      failedAttempts: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Doctor CANNOT jump failedAttempts by +2 or tamper with scopedSnapshot
  await assertFails(
    drDb.collection("share_sessions").doc("otp_session_01").update({
      failedAttempts: 3,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    drDb.collection("share_sessions").doc("otp_session_01").update({
      scopedSnapshot: { patientLabel: "Hacked" },
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Doctor CANNOT revoke lookup pointer
  await assertFails(
    drDb.collection("otp_lookups").doc(SAMPLE_LOOKUP_HASH).update({
      revoked: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Parent revokes both lookup and session
  await assertSucceeds(
    lookupRef.update({
      revoked: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(
    sessionRef.update({
      revoked: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(drDb.collection("share_sessions").doc("otp_session_01").get());
});
