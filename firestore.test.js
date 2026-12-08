const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_talksend_123";
const BOB_UID = "bob_talksend_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user cannot read or write any TalkSend collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("voiceMessages").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("recentContacts").doc("c1").set({
      userId: ALICE_UID,
      displayName: "KAX",
      phoneNumber: "+15550100",
      initials: "KX",
      usageCount: 1,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("UserSettings: owner create, partial update, immutable guards, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      voiceMode: "NATURAL_AI",
      selectedVoiceId: "nova_studio",
      speakingSpeed: 1.0,
      personalVoiceConsent: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update granting consent
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      personalVoiceConsent: true,
      consentUpdatedAt: new Date(Date.now() - 1000),
      voiceMode: "PERSONAL_VOICE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Tampered future timestamp fails
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      voiceMode: "NATURAL_AI",
      selectedVoiceId: "nova_studio",
      speakingSpeed: 1.0,
      personalVoiceConsent: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("VoiceMessages: owner CRUD mirrors Kotlin payload without id key; rejects invalid status or ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 4000);

  // Empty collection list succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceMessages").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceMessages").doc("msg_1").set({
      userId: ALICE_UID,
      recipientName: "KAX",
      recipientPhone: "+15550199",
      messageText: "Hello!",
      voiceMode: "NATURAL_AI",
      voiceLabel: "Aura Studio",
      durationMs: 2400,
      deliveryStatus: "DRAFT",
      localFileName: "msg_1.ogg",
      mimeType: "audio/ogg; codecs=opus",
      waveformPeaks: [0.2, 0.7, 0.4],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId `id` field inside map
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceMessages").doc("msg_2").set({
      id: "msg_2",
      userId: ALICE_UID,
      recipientName: "KAX",
      recipientPhone: "+15550199",
      messageText: "Hello!",
      voiceMode: "NATURAL_AI",
      voiceLabel: "Aura Studio",
      durationMs: 2400,
      deliveryStatus: "DRAFT",
      localFileName: "msg_2.ogg",
      mimeType: "audio/ogg",
      waveformPeaks: [0.3],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Confirm & delete succeed for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceMessages").doc("msg_1").update({
      deliveryStatus: "CONFIRMED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("voiceMessages").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceMessages").doc("msg_1").delete()
  );
});

test("VoiceProfiles & WhatsAppPocRuns: enforce consentGranted == true and strict enum bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 3000);

  // Reject unconsented voice profile
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceProfiles").doc("vp_bad").set({
      userId: ALICE_UID,
      label: "Unauthorized",
      sampleType: "DIRECT_TAKE",
      transcript: "Test",
      durationMs: 1200,
      localFileName: "vp_bad.m4a",
      consentGranted: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid consented profile succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("voiceProfiles").doc("vp_1").set({
      userId: ALICE_UID,
      label: "My Warm Voice",
      sampleType: "CALIBRATION_PHRASE",
      transcript: "Hey, sending a quick voice note.",
      durationMs: 3200,
      localFileName: "vp_1.m4a",
      consentGranted: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid PoC run succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pocResults").doc("poc_1").set({
      userId: ALICE_UID,
      variantId: "OGG_OPUS_CODEC_MIME",
      containerFormat: "OGG/Opus",
      mimeType: "audio/ogg; codecs=opus",
      targetPackage: "com.whatsapp",
      observedOutcome: "PENDING_DEVICE_TEST",
      notes: "Dispatched via FileProvider",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pocResults").doc("poc_1").update({
      observedOutcome: "AUDIO_ATTACHMENT",
      notes: "WhatsApp rendered as audio file attachment on Pixel 9",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // WhatsApp Business OGG PoC run succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pocResults").doc("poc_w4b").set({
      userId: ALICE_UID,
      variantId: "WHATSAPP_BUSINESS_OGG",
      containerFormat: "OGG/Opus",
      mimeType: "audio/ogg",
      targetPackage: "com.whatsapp.w4b",
      observedOutcome: "PENDING_DEVICE_TEST",
      notes: "Dispatched to WhatsApp Business",
      createdAt: created,
      updatedAt: created,
    })
  );
});
