const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_01";
const BOB = "bob_uid_02";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function validTask(uid, ts) {
  return {
    userId: uid,
    title: "Drink a glass of water",
    description: "Hydrate after screen session",
    status: "PENDING",
    origin: "AI_USAGE",
    gestureType: "SHAKE",
    usageTriggerApp: "com.facebook.katana",
    usageTriggerLabel: "After 15m social",
    sourceAppName: "PulseFlow AI",
    linkedMessageSnippet: "",
    xpValue: 35,
    completedBy: "NONE",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated requests are denied across collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(db.collection(`users/${ALICE}/tasks`).get());
  await assertFails(db.collection(`users/${ALICE}/tasks`).doc("t1").set(validTask(ALICE, ts)));
  await assertFails(db.collection(`users/${ALICE}/settings`).doc("prefs").get());
  await assertFails(db.collection(`users/${ALICE}/conversations`).get());
  await assertFails(db.collection(`users/${ALICE}/appLinks`).get());
});

test("Owner can CRUD tasks with valid Kotlin payloads and partial updates", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  const ts = new Date(Date.now() - 5000);
  const later = new Date(Date.now() - 1000);

  await assertSucceeds(db.collection(`users/${ALICE}/tasks`).doc("task_1").set(validTask(ALICE, ts)));
  await assertSucceeds(db.collection(`users/${ALICE}/tasks`).get());
  await assertSucceeds(
    db.collection(`users/${ALICE}/tasks`).doc("task_1").update({
      status: "COMPLETED",
      completedBy: "GESTURE",
      updatedAt: later,
    })
  );
  await assertSucceeds(
    db.collection(`users/${ALICE}/tasks`).doc("task_1").update({
      title: "Hydrate & stretch",
      gestureType: "DOUBLE_TAP",
      updatedAt: later,
    })
  );
  // Shadow/extra field rejected
  await assertFails(
    db.collection(`users/${ALICE}/tasks`).doc("task_2").set({
      ...validTask(ALICE, ts),
      id: "task_2",
    })
  );
  // Tampered future timestamp rejected
  await assertFails(
    db.collection(`users/${ALICE}/tasks`).doc("task_3").set(validTask(ALICE, new Date(Date.now() + 60000)))
  );
  // Immutable createdAt change rejected
  await assertFails(
    db.collection(`users/${ALICE}/tasks`).doc("task_1").update({
      createdAt: later,
      updatedAt: later,
    })
  );
  await assertSucceeds(db.collection(`users/${ALICE}/tasks`).doc("task_1").delete());
});

test("Cross-user access is strictly blocked", async () => {
  const ts = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection(`users/${BOB}/tasks`).doc("bob_t1").set(validTask(BOB, ts));
  });
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  await assertFails(aliceDb.collection(`users/${BOB}/tasks`).get());
  await assertFails(aliceDb.collection(`users/${BOB}/tasks`).doc("bob_t1").get());
  await assertFails(aliceDb.collection(`users/${BOB}/tasks`).doc("bob_t1").update({
    status: "COMPLETED",
    completedBy: "TAP",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(aliceDb.collection(`users/${ALICE}/tasks`).doc("spoof_t1").set(validTask(BOB, ts)));
});

test("AppLinks, conversations, settings, and usageSnapshots enforce schemas", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    db.collection(`users/${ALICE}/appLinks`).doc("facebook").set({
      userId: ALICE,
      appName: "Facebook",
      packageName: "com.facebook.katana",
      category: "SOCIAL",
      autoSuggestTasks: true,
      readSharedMessages: true,
      usageTrackingEnabled: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    db.collection(`users/${ALICE}/appLinks`).doc("facebook").update({
      autoSuggestTasks: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    db.collection(`users/${ALICE}/conversations`).doc("c1").set({
      userId: ALICE,
      role: "PROACTIVE",
      text: "Hey! Ready for a quick water break?",
      suggestedTaskTitle: "Drink water",
      sourceApp: "PulseFlow AI",
      spoken: false,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    db.collection(`users/${ALICE}/conversations`).doc("c1").update({ spoken: true })
  );

  await assertSucceeds(
    db.collection(`users/${ALICE}/settings`).doc("prefs").set({
      userId: ALICE,
      proactiveVoiceEnabled: true,
      handsFreeListenEnabled: true,
      proactiveIntervalSec: 75,
      autoUsageAnalysisEnabled: true,
      voicePersona: "WARM",
      speechRate: 1.0,
      gestureSensitivity: 1.1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    db.collection(`users/${ALICE}/usageSnapshots`).doc("s1").set({
      userId: ALICE,
      totalMinutesToday: 42,
      topAppsSummary: "Messages 18m, YouTube 24m",
      source: "USAGE_STATS",
      createdAt: ts,
    })
  );
  await assertFails(
    db.collection(`users/${ALICE}/usageSnapshots`).doc("s1").update({ totalMinutesToday: 1 })
  );
});
