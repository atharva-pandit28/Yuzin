const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const DEVICE_A = "device_alpha_01";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated user cannot read or write any user account or subcollection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("notes").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_1")
      .set({
        userId: ALICE_UID,
        title: "Unauthorized",
        content: "Blocked",
        noteCreatedAt: Date.now(),
        clientUpdatedAt: Date.now(),
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: pastDate(),
        updatedAt: pastDate(),
      })
  );
});

test("Root /users/{userId}: owner create/update succeeds; cross-user read/write & /users list denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      authProvider: "google.com",
      activeNotificationDeviceId: DEVICE_A,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update of displayName + activeNotificationDeviceId succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice P.",
      updatedAt: pastDate(1000),
    })
  );

  // Blanket list on /users denied even for signed-in users
  await assertFails(aliceDb.collection("users").get());

  // Cross-user get, update, delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());

  // Spoofed UID create denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      authProvider: "google.com",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Preferences, personality & proactive settings: valid payloads succeed; invalid settingId & shadow fields denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .set({
        userId: ALICE_UID,
        userName: "Alice",
        aiNickname: "Yuzin",
        primaryLanguage: "English",
        secondaryLanguages: "Hindi",
        voiceGender: "Neutral",
        speakingSpeed: 1.0,
        speakingPitch: 1.0,
        autoSpeakResponse: false,
        spokenResponseEnabled: true,
        voiceConversationEnabled: false,
        interruptWhileSpeaking: true,
        onboardingCompleted: true,
        currentPresetName: "Playful & Witty",
        interests: "AI, Space",
        wakeWordPhrase: "Hey Yuzin",
        memoryEnabled: true,
        ttsEngineMode: "NEURAL_CLOUD",
        adaptivePacing: "Balanced",
        conversationTone: "Playful & Witty",
        codeSwitchingStyle: "Natural",
        researchMode: "AUTO",
        conversationGear: "ADAPTIVE",
        clientUpdatedAt: Date.now() - 1000,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("personality")
      .set({
        userId: ALICE_UID,
        humor: 0.7,
        sarcasm: 0.5,
        darkHumor: 0.3,
        directness: 0.7,
        debate: 0.6,
        emotionalSupport: 0.7,
        verbosity: 0.45,
        formality: 0.1,
        curiosity: 0.8,
        clientUpdatedAt: Date.now() - 1000,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("proactive")
      .set({
        userId: ALICE_UID,
        proactiveEnabled: true,
        checkInsEnabled: false,
        checkInFrequency: "LOW",
        checkInTimeHour: 14,
        checkInTimeMinute: 0,
        dailySummaryEnabled: false,
        morningSummaryHour: 8,
        morningSummaryMinute: 0,
        eveningSummaryHour: 20,
        eveningSummaryMinute: 0,
        dailySummaryPreference: "MORNING",
        quietHoursEnabled: true,
        quietHoursStartHour: 22,
        quietHoursStartMinute: 0,
        quietHoursEndHour: 7,
        quietHoursEndMinute: 0,
        allowUrgentDuringQuietHours: false,
        clientUpdatedAt: Date.now() - 1000,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Valid update on preferences succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .update({
        userName: "Alice K.",
        clientUpdatedAt: Date.now() - 500,
        updatedByDeviceId: DEVICE_A,
        updatedAt: pastDate(500),
      })
  );

  // Reject ghost field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .update({
        isAdmin: true,
        updatedAt: pastDate(500),
      })
  );

  // Cross-user read/write denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );

  // Reject arbitrary setting doc ID
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("other_doc")
      .set({
        userId: ALICE_UID,
        userName: "Alice",
        aiNickname: "Yuzin",
        primaryLanguage: "English",
        clientUpdatedAt: Date.now(),
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("Sessions, messages, memories, notes, tasks, reminders, follow_ups & devices: owner CRUD succeeds; cross-user & tampering fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);
  const nowMs = Date.now() - 10000;

  // Session
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("sessions")
      .doc("sess_01")
      .set({
        userId: ALICE_UID,
        title: "First Chat",
        summary: "",
        lastUpdated: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Message
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_01")
      .set({
        userId: ALICE_UID,
        sessionId: "sess_01",
        sender: "user",
        text: "Remind me to call Mom",
        timestamp: nowMs,
        memoryExtracted: "",
        researched: false,
        researchSourcesJson: "",
        researchStatus: "NOT_ATTEMPTED",
        liveGemini: true,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Memory
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_01")
      .set({
        userId: ALICE_UID,
        category: "Project",
        content: "Building Yuzin Phase 13",
        confidence: "Confirmed",
        layer: "PROJECT",
        timestamp: nowMs,
        sourceContext: "Chat",
        lastAccessedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Note
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_01")
      .set({
        userId: ALICE_UID,
        title: "Architecture",
        content: "Offline-first Room + Firestore",
        noteCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Task (optional dueTimeEpochMillis omitted)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tasks")
      .doc("task_01")
      .set({
        userId: ALICE_UID,
        title: "Verify rules",
        completed: false,
        taskCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Reminder
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reminders")
      .doc("rem_01")
      .set({
        userId: ALICE_UID,
        title: "Call Mom",
        description: "",
        dueTimeEpochMillis: nowMs + 3600000,
        completed: false,
        snoozed: false,
        snoozeCount: 0,
        recurrenceRule: "NONE",
        category: "GENERAL",
        reminderCreatedAt: nowMs,
        status: "SCHEDULED",
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Approved Follow-Up
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("follow_ups")
      .doc("fu_01")
      .set({
        userId: ALICE_UID,
        title: "Check interview feedback",
        normalizedKey: "check_interview_feedback",
        contextSnippet: "Had interview today",
        category: "INTERVIEW",
        sourceSessionId: "sess_01",
        sourceTurnTimestamp: nowMs,
        status: "APPROVED",
        userApproved: true,
        followUpAttempts: 0,
        followUpCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Device registration
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc(DEVICE_A)
      .set({
        userId: ALICE_UID,
        deviceName: "Pixel 9",
        platform: "android",
        appVersion: "1.0",
        notificationsActive: true,
        lastSeenAt: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Owner list queries succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notes").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").get()
  );

  // Partial update on note succeeds; createdAt tamper fails
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_01")
      .update({
        content: "Updated content",
        clientUpdatedAt: Date.now() - 1000,
        updatedByDeviceId: DEVICE_A,
        updatedAt: pastDate(500),
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_01")
      .update({
        createdAt: pastDate(100),
        updatedAt: pastDate(100),
      })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_future")
      .set({
        userId: ALICE_UID,
        title: "Future",
        content: "Bad clock",
        noteCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: new Date(Date.now() + 120000),
        updatedAt: new Date(Date.now() + 120000),
      })
  );

  // Cross-user list, get, update, delete ALL fail
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notes").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_01")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tasks")
      .doc("task_01")
      .update({ completed: true, updatedAt: pastDate(200) })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("reminders")
      .doc("rem_01")
      .delete()
  );

  // ID poisoning / invalid chars rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("bad id with spaces!")
      .set({
        userId: ALICE_UID,
        title: "Bad ID",
        content: "Rejected",
        noteCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );
});

test("Phase 14 adversarial security: type confusion, range/length limits, immutable fields & extra-key injection blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);
  const nowMs = Date.now() - 10000;

  // Seed valid documents for Alice
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("personality")
      .set({
        userId: ALICE_UID,
        humor: 0.7,
        sarcasm: 0.5,
        darkHumor: 0.3,
        directness: 0.7,
        debate: 0.6,
        emotionalSupport: 0.7,
        verbosity: 0.45,
        formality: 0.1,
        curiosity: 0.8,
        clientUpdatedAt: nowMs,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_imm")
      .set({
        userId: ALICE_UID,
        sessionId: "sess_01",
        sender: "user",
        text: "Hello",
        timestamp: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc(DEVICE_A)
      .set({
        userId: ALICE_UID,
        deviceName: "Pixel",
        platform: "android",
        appVersion: "1.0",
        notificationsActive: true,
        lastSeenAt: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // 1. Out-of-range personality slider (> 1.0) & speakingSpeed (> 3.0) rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("personality")
      .update({
        humor: 1.5,
        updatedAt: pastDate(500),
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .set({
        userId: ALICE_UID,
        userName: "Alice",
        aiNickname: "Yuzin",
        primaryLanguage: "English",
        speakingSpeed: 9.9,
        clientUpdatedAt: nowMs,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // 2. Proactive out-of-range hour (hour = 25) rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("proactive")
      .set({
        userId: ALICE_UID,
        proactiveEnabled: true,
        checkInsEnabled: false,
        dailySummaryEnabled: false,
        quietHoursEnabled: true,
        quietHoursStartHour: 25,
        clientUpdatedAt: nowMs,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // 3. Invalid message sender ("system") & immutable sender change rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_bad_sender")
      .set({
        userId: ALICE_UID,
        sessionId: "sess_01",
        sender: "system",
        text: "Injected",
        timestamp: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_imm")
      .update({
        sender: "yuzin",
        updatedAt: pastDate(500),
      })
  );

  // 4. Attempting to mutate userId on update rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_imm")
      .update({
        userId: BOB_UID,
        updatedAt: pastDate(500),
      })
  );

  // 5. Type confusion (boolean where string expected) & oversized note (> 20000 chars) rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_type_err")
      .set({
        userId: ALICE_UID,
        title: 12345,
        content: "Bad type",
        noteCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notes")
      .doc("note_huge")
      .set({
        userId: ALICE_UID,
        title: "Too large",
        content: "A".repeat(20005),
        noteCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // 6. Extra key injection on update rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc(DEVICE_A)
      .update({
        notificationsActive: false,
        privilegeLevel: "admin",
        updatedAt: pastDate(500),
      })
  );

  // 7. Follow-up bounds check (followUpAttempts > 100) rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("follow_ups")
      .doc("fu_bad_count")
      .set({
        userId: ALICE_UID,
        title: "Check",
        normalizedKey: "check",
        category: "GENERAL",
        status: "APPROVED",
        userApproved: true,
        followUpAttempts: 101,
        followUpCreatedAt: nowMs,
        clientUpdatedAt: nowMs,
        deleted: false,
        updatedByDeviceId: DEVICE_A,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // 8. Cross-user access & deletion across devices, messages & settings rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_imm").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("devices").doc(DEVICE_A).delete()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("personality").delete()
  );
});

test("Training Lab: Owner-isolated dataset/model/job/policy & immutable audit logs", async () => {
  const aliceDb = env.authenticatedContext(ALICE_UID).firestore();
  const bobDb = env.authenticatedContext(BOB_UID).firestore();
  const nowMs = Date.now();
  const ts = serverTimestamp();

  // Owner can register valid non-PII dataset metadata
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_datasets")
      .doc("ds_math_1_0_0")
      .set({
        userId: ALICE_UID,
        datasetId: "ds_math",
        name: "Physics Formulas",
        description: "Curated non-PII physics concepts",
        subject: "Physics",
        domain: "Science & Physics",
        datasetType: "CURATED_KNOWLEDGE",
        language: "English",
        source: "OpenStax Physics",
        provenance: "CC-BY-4.0",
        license: "CC-BY-4.0",
        fileFormat: "JSONL",
        storageReference: "gcs://bucket/ds_math/v1.0.0/physics.jsonl",
        fileSizeBytes: 2048,
        recordCount: 150,
        version: "1.0.0",
        checksumSha256: "a1b2c3d4e5f60718",
        privacyClassification: "PUBLIC_OPEN",
        validationStatus: "VALIDATED",
        lifecycleStatus: "VALIDATED",
        privateConversationOptInConfirmed: false,
        clientUpdatedAt: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Reject oversized dataset (> 50 MB) and unconfirmed private conversation dataset
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_datasets")
      .doc("ds_too_big")
      .set({
        userId: ALICE_UID,
        datasetId: "ds_too_big",
        name: "Huge File",
        description: "Too large",
        subject: "General",
        domain: "Science & Physics",
        datasetType: "CURATED_KNOWLEDGE",
        language: "English",
        source: "Local",
        provenance: "Local",
        license: "MIT",
        fileFormat: "JSONL",
        storageReference: "gcs://bucket/huge.jsonl",
        fileSizeBytes: 99999999,
        recordCount: 10,
        version: "1.0.0",
        checksumSha256: "abcdef0123456789",
        privacyClassification: "PUBLIC_OPEN",
        validationStatus: "IMPORTED",
        lifecycleStatus: "IMPORTED",
        privateConversationOptInConfirmed: false,
        clientUpdatedAt: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_datasets")
      .doc("ds_priv_no_optin")
      .set({
        userId: ALICE_UID,
        datasetId: "ds_priv",
        name: "Chat Export",
        description: "Private chats without consent",
        subject: "Chat",
        domain: "General",
        datasetType: "CONVERSATION_OPTIN",
        language: "English",
        source: "Device",
        provenance: "Device",
        license: "Private",
        fileFormat: "JSONL",
        storageReference: "gcs://bucket/chat.jsonl",
        fileSizeBytes: 512,
        recordCount: 5,
        version: "1.0.0",
        checksumSha256: "abcdef0123456789",
        privacyClassification: "PRIVATE_OPT_IN_CONVERSATION",
        validationStatus: "IMPORTED",
        lifecycleStatus: "IMPORTED",
        privateConversationOptInConfirmed: false,
        clientUpdatedAt: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Audit logs: append-only create succeeds, update & delete rejected, cross-user denied
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_audit_logs")
      .doc("audit_01")
      .set({
        userId: ALICE_UID,
        eventId: "audit_01",
        actorRole: "LAB_ADMIN",
        action: "REGISTER_DATASET",
        targetType: "dataset",
        targetId: "ds_math",
        outcome: "ALLOWED",
        reason: "Registered dataset",
        timestampMillis: nowMs,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_audit_logs")
      .doc("audit_01")
      .update({ outcome: "DENIED", updatedAt: pastDate(500) })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_audit_logs")
      .doc("audit_01")
      .delete()
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("training_datasets")
      .doc("ds_math_1_0_0")
      .get()
  );
});
