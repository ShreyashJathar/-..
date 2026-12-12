const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_01";
const BOB_UID = "bob_user_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

const pastTime = (offsetMs = 5000) => new Date(Date.now() - offsetMs);
const futureTime = () => new Date(Date.now() + 60000);

// --- 1. UNAUTHENTICATED ACCESS DENIAL ---
test("Unauthenticated user cannot read or write any user profile or subcollection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("routines").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("reminders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("commands").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("smart_devices").get());
});

// --- 2. USER PROFILE CRUD & SECURITY BOUNDS ---
test("UserProfile: owner create, partial update, shadow field & future timestamp rejection, cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(10000);

  // Valid Kotlin-mirrored create payload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      assistantName: "Sam",
      wakePhrase: "Hey Sam",
      wakePhrases: ["Hey Sam", "Okay Sam", "Wake up Sam"],
      wakeGreeting: "Yes, Sam is listening.",
      wakeUpAction: "listen",
      preferredLanguage: "auto",
      voiceSpeed: 1.0,
      voicePitch: 1.0,
      continuousMode: false,
      darkThemeMode: "dark",
      homeCity: "Pune",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      assistantName: "Sam Pro",
      wakePhrases: ["Hey Sam", "Wake up Sam", "हे सॅम"],
      wakeUpAction: "morning_briefing",
      preferredLanguage: "mr",
      voiceSpeed: 1.15,
      updatedAt: pastTime(1000),
    })
  );

  // Reject invalid wakeUpAction enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      wakeUpAction: "invalid_mode",
      updatedAt: pastTime(500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Reject ghost/shadow field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      assistantName: "Tampered",
      updatedAt: futureTime(),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      assistantName: "Hijacked",
      updatedAt: pastTime(1000),
    })
  );
  // Cannot list /users collection
  await assertFails(aliceDb.collection("users").get());
});

// --- 3. CONVERSATION MESSAGES ---
test("ConversationMessage: owner create, list, delete; immutable updates; cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "user",
      text: "Set an alarm for 7 AM",
      language: "en",
      mode: "online",
      createdAt: pastTime(5000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_2").set({
      userId: ALICE_UID,
      role: "assistant",
      text: "I have opened the alarm setup for 7:00 AM.",
      language: "en",
      mode: "online",
      actionSummary: "Alarm 07:00",
      createdAt: pastTime(4000),
    })
  );

  // Mirror Kotlin query: orderBy("createdAt")
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").orderBy("createdAt", "asc").get()
  );

  // Reject unexpected @DocumentId 'id' field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_bad").set({
      id: "msg_bad",
      userId: ALICE_UID,
      role: "user",
      text: "Should fail",
      language: "en",
      mode: "online",
      createdAt: pastTime(3000),
    })
  );

  // Reject message updates (immutable history)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").update({
      text: "Edited",
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").get());

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").delete()
  );
});

// --- 4. AUTOMATION ROUTINES ---
test("AutomationRoutine: owner create, toggle enabled, update, bounds & cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(8000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").doc("morning_1").set({
      userId: ALICE_UID,
      name: "Good Morning",
      triggerPhrase: "good morning",
      description: "Time, weather, calendar, and reminders.",
      iconKey: "wb_sunny",
      steps: ["SPEAK_TIME", "WEATHER_BRIEFING", "OPEN_CALENDAR", "SHOW_REMINDERS"],
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial toggle update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").doc("morning_1").update({
      enabled: false,
      updatedAt: pastTime(1000),
    })
  );

  // Reject empty steps list
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").doc("bad_routine").set({
      userId: ALICE_UID,
      name: "Empty",
      triggerPhrase: "empty",
      description: "",
      iconKey: "bolt",
      steps: [],
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("routines").get()
  );
});

// --- 5. SMART REMINDERS ---
test("SmartReminder: owner create, toggle completed, delete, invalid priority rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(8000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").set({
      userId: ALICE_UID,
      title: "Study Python algorithms",
      notes: "Focus on dynamic programming",
      dueLabel: "Tomorrow 6:00 PM",
      completed: false,
      priority: "high",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").update({
      completed: true,
      updatedAt: pastTime(1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_bad").set({
      userId: ALICE_UID,
      title: "Bad priority",
      notes: "",
      dueLabel: "",
      completed: false,
      priority: "urgent_invalid",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("reminders").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").get());
});

// --- 6. CUSTOM COMMANDS, MEMORIES & SMART DEVICES ---
test("CustomCommands, Memories, and SmartDevices: full CRUD and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(8000);

  // Custom Command
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("commands").doc("cmd_1").set({
      userId: ALICE_UID,
      triggerPhrase: "open coding music",
      actionType: "open_app",
      actionTarget: "YouTube",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("commands").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("commands").get());

  // Memory Fact
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      category: "preference",
      fact: "User prefers concise explanations in Marathi and English.",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      fact: "User prefers concise explanations in Hindi, Marathi, and English.",
      updatedAt: pastTime(1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").get());

  // Smart Device
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("smart_devices").doc("dev_1").set({
      userId: ALICE_UID,
      name: "Desk Lamp",
      room: "Study",
      deviceType: "light",
      powerState: "off",
      targetValue: 80,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("smart_devices").doc("dev_1").update({
      powerState: "on",
      updatedAt: pastTime(1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("smart_devices").doc("dev_1").update({
      targetValue: 500, // out of 0..100 bounds
      updatedAt: pastTime(500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("smart_devices").get());
});
