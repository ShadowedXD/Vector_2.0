const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validPreferencesPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    blockYouTubeShorts: true,
    blockYouTubeVideos: true,
    blockInstagramReels: true,
    blockFacebookReels: true,
    keywordFilterEnabled: true,
    blockAllShortsWhenFilterOff: false,
    blockedTopics: ["GAMING", "PRANKS_MEMES", "DRAMA_GOSSIP"],
    customBlockKeywords: ["reaction"],
    customAllowKeywords: ["tutorial", "lecture", "course", "study"],
    strictShieldEnabled: true,
    whitelistedPackages: ["notion.id"],
    whitelistedDomains: ["docs.google.com", "notion.so"],
    blockedDomains: ["reddit.com", "twitch.tv"],
    pomodoroFocusMinutes: 25,
    pomodoroShortBreakMinutes: 5,
    pomodoroLongBreakMinutes: 15,
    selectedSubjectTag: "Deep Work",
    shortsBlockedCount: 3,
    darkThemeEnabled: true,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validSessionPayload(uid, timestamp = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    dateMillis: Date.now() - 60000,
    durationMinutes: 25,
    modeType: "POMODORO",
    subjectTag: "Coding",
    completed: true,
    platform: "ANDROID",
    createdAt: timestamp,
    updatedAt: timestamp,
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

test("Unauthenticated users cannot read or write preferences or sessions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").set(
      validPreferencesPayload(ALICE_UID)
    )
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get()
  );
});

test("Owner can create, update, and read preferences while ghost fields and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const prefRef = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences");
  await assertSucceeds(prefRef.set(validPreferencesPayload(ALICE_UID)));

  // Partial update preserving createdAt
  await assertSucceeds(
    prefRef.update({
      blockedDomains: ["reddit.com", "twitch.tv", "tiktok.com"],
      shortsBlockedCount: 4,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject modifying immutable createdAt
  await assertFails(
    prefRef.update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject ghost field
  await assertFails(
    prefRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject cross-user read or write
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("preferences").update({
      selectedSubjectTag: "Hijacked",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Owner can create, list, and delete study sessions; invalid payloads and @DocumentId keys fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const sessionsCol = aliceDb.collection("users").doc(ALICE_UID).collection("sessions");
  await assertSucceeds(sessionsCol.doc("android_1700000_25").set(validSessionPayload(ALICE_UID)));

  // Scoped list query matches Kotlin repository
  await assertSucceeds(sessionsCol.orderBy("dateMillis", "desc").get());

  // Reject @DocumentId 'id' inside document body
  await assertFails(
    sessionsCol.doc("bad_doc").set({
      id: "bad_doc",
      ...validSessionPayload(ALICE_UID),
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    sessionsCol.doc("future_doc").set(
      validSessionPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Reject cross-user list or delete
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sessions").doc("android_1700000_25").delete()
  );

  // Owner delete succeeds
  await assertSucceeds(sessionsCol.doc("android_1700000_25").delete());
});

test("Owner can sync activeTimer runtime state while cross-user and invalid enum writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  const timerRef = aliceDb.collection("users").doc(ALICE_UID).collection("runtime").doc("activeTimer");
  await assertSucceeds(
    timerRef.set({
      userId: ALICE_UID,
      mode: "POMODORO",
      phase: "FOCUS",
      runState: "RUNNING",
      remainingSeconds: 1500,
      elapsedSeconds: 0,
      subjectTag: "Deep Work",
      strictShieldEnabled: true,
      platform: "ANDROID",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    timerRef.update({
      runState: "PAUSED",
      remainingSeconds: 1200,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  await assertFails(
    timerRef.update({
      mode: "INVALID_MODE",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("runtime").doc("activeTimer").get()
  );
});

