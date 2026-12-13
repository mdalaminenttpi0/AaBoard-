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

test("Unauthenticated user: denied across dictionary, settings, and themes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/dictionary`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/dictionary`).doc("word_1").set({
      userId: ALICE_UID,
      word: "ভালোবাসা",
      language: "BN",
      frequency: 1,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").get()
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/themes`).get());
});

test("Owner: dictionary create, list, partial update, delete succeed; invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Valid Bangla dictionary entry without optional fields or @DocumentId 'id'
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_1").set({
      userId: ALICE_UID,
      word: "ধন্যবাদ",
      shortcut: "dhn",
      language: "BN",
      frequency: 3,
      emojiHint: "🙏",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid list on user-scoped subcollection (even when queried)
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/dictionary`).get());

  // Valid partial update preserving createdAt & userId
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_1").update({
      frequency: 4,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost 'id' field on create
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_2").set({
      id: "entry_2",
      userId: ALICE_UID,
      word: "Hello",
      language: "EN",
      frequency: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid language enum
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_3").set({
      userId: ALICE_UID,
      word: "Bonjour",
      language: "FR",
      frequency: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_4").set({
      userId: ALICE_UID,
      word: "Future",
      language: "EN",
      frequency: 1,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/dictionary`).doc("entry_1").delete()
  );
});

test("Cross-user isolation: Bob cannot read or write Alice's dictionary, settings, or themes", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection(`users/${ALICE_UID}/dictionary`).doc("a_word").set({
      userId: ALICE_UID,
      word: "বাংলা",
      language: "BN",
      frequency: 10,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").set({
      userId: ALICE_UID,
      themeId: "bengal_indigo",
      customPrimaryHex: "#2B59C3",
      customSurfaceHex: "#0F172A",
      customKeyBgHex: "#1E293B",
      customKeyTextHex: "#F8FAFC",
      banglaMode: "AVRO",
      autoCorrectEnabled: true,
      emojiSuggestionsEnabled: true,
      voiceTypingEnabled: true,
      hapticEnabled: true,
      keyCornerRadiusDp: 10,
      createdAt: now,
      updatedAt: now,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dictionary`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dictionary`).doc("a_word").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/dictionary`).doc("a_word").update({
      word: "Hacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").get()
  );
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/themes`).doc("t1").set({
      userId: BOB_UID,
      name: "Hijack",
      primaryHex: "#112233",
      surfaceHex: "#112233",
      keyBgHex: "#112233",
      keyTextHex: "#FFFFFF",
      accentHex: "#FF0000",
      keyStyle: "ROUNDED",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Settings & CustomTheme validation: valid writes succeed, bad hex or doc id fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").set({
      userId: ALICE_UID,
      themeId: "bengal_indigo",
      customPrimaryHex: "#2B59C3",
      customSurfaceHex: "#0F172A",
      customKeyBgHex: "#1E293B",
      customKeyTextHex: "#F8FAFC",
      banglaMode: "BIJOY",
      autoCorrectEnabled: true,
      emojiSuggestionsEnabled: false,
      voiceTypingEnabled: true,
      hapticEnabled: false,
      keyCornerRadiusDp: 12,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").update({
      banglaMode: "BIJOY_CLASSIC",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Only 'preferences' doc ID is allowed in settings
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/settings`).doc("other").set({
      userId: ALICE_UID,
      themeId: "bengal_indigo",
      customPrimaryHex: "#2B59C3",
      customSurfaceHex: "#0F172A",
      customKeyBgHex: "#1E293B",
      customKeyTextHex: "#F8FAFC",
      banglaMode: "AVRO",
      autoCorrectEnabled: true,
      emojiSuggestionsEnabled: true,
      voiceTypingEnabled: true,
      hapticEnabled: true,
      keyCornerRadiusDp: 10,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid custom theme
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/themes`).doc("theme_sunset").set({
      userId: ALICE_UID,
      name: "Padma Sunset",
      primaryHex: "#E11D48",
      surfaceHex: "#1C1917",
      keyBgHex: "#292524",
      keyTextHex: "#FAFAF9",
      accentHex: "#F59E0B",
      keyStyle: "PILL",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid hex color
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/themes`).doc("theme_bad").set({
      userId: ALICE_UID,
      name: "Broken",
      primaryHex: "not-a-hex",
      surfaceHex: "#1C1917",
      keyBgHex: "#292524",
      keyTextHex: "#FAFAF9",
      accentHex: "#F59E0B",
      keyStyle: "ROUNDED",
      createdAt: created,
      updatedAt: created,
    })
  );
});
