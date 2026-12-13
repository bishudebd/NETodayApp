const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_netoday_123";
const BOB_UID = "bob_netoday_456";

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

// --- USER PROFILE TESTS ---

test("Unauthenticated user: cannot read, list, or write user profiles", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Unauthorized User",
      darkMode: false,
      notificationsEnabled: true,
      preferredCategories: ["tripura-jobs"],
      notificationTopics: ["tripura_jobs"],
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner: valid Kotlin UserProfile create and partial update succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Create matches FirestoreUserRepository.ensureUserProfile()
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Bishu Deb",
      email: "bishudeb@netoday.in",
      darkMode: false,
      notificationsEnabled: true,
      preferredCategories: ["tripura-jobs", "central-govt-jobs"],
      notificationTopics: ["new_govt_jobs", "tripura_jobs"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Read own profile succeeds; listing /users is denied (PII isolation)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  // Partial update of theme & notification preferences succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      darkMode: true,
      notificationTopics: ["new_govt_jobs", "tripura_jobs", "admit_cards"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow ghost field (Red Team check)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      darkMode: false,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user isolation: Alice cannot read or modify Bob's profile or bookmarks", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob Aspirant",
      email: "bob@example.com",
      darkMode: false,
      notificationsEnabled: true,
      preferredCategories: ["ssc"],
      notificationTopics: ["new_govt_jobs"],
      createdAt: created,
      updatedAt: created,
    });
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .doc("article_1001")
      .set({
        userId: BOB_UID,
        articleId: 1001,
        title: "TPSC Combined Recruitment 2026",
        excerpt: "Tripura Public Service Commission notification",
        link: "https://netoday.in/tpsc-2026/",
        publishedDate: "2026-11-20T10:00:00",
        categoryName: "Tripura Government Jobs",
        categorySlug: "tripura-govt-jobs",
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({
      darkMode: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("bookmarks").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .doc("article_1001")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .doc("article_1001")
      .delete()
  );
});

// --- SYNCED BOOKMARKS TESTS ---

test("Authenticated owner: valid SyncedBookmark create, list, update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Empty subcollection list must succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );

  // Create bookmark mirroring FirestoreBookmarkRepository.upsertBookmark() (NO @DocumentId `id` key)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("article_5520")
      .set({
        userId: ALICE_UID,
        articleId: 5520,
        title: "Tripura Police Constable Recruitment 2026",
        excerpt: "Apply online for Tripura Police vacancies.",
        link: "https://netoday.in/tripura-police-2026/",
        featuredImageUrl: "https://netoday.in/wp-content/uploads/2026/police.jpg",
        publishedDate: "2026-11-21T08:00:00",
        categoryName: "Police & Defence",
        categorySlug: "police-defence",
        createdAt: created,
        updatedAt: created,
      })
  );

  // List bookmarks succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get()
  );

  // Update mutable fields succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("article_5520")
      .update({
        title: "Tripura Police Constable Recruitment 2026 (Updated)",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject extra @DocumentId 'id' key on fresh create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("article_5521")
      .set({
        id: "article_5521",
        userId: ALICE_UID,
        articleId: 5521,
        title: "Invalid with id key",
        excerpt: "Should be rejected",
        link: "https://netoday.in/test/",
        publishedDate: "2026-11-21T08:00:00",
        categoryName: "Jobs",
        categorySlug: "jobs",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject spoofed userId
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("article_5522")
      .set({
        userId: BOB_UID,
        articleId: 5522,
        title: "Spoofed owner",
        excerpt: "Should fail",
        link: "https://netoday.in/test/",
        publishedDate: "2026-11-21T08:00:00",
        categoryName: "Jobs",
        categorySlug: "jobs",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Delete own bookmark succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("article_5520")
      .delete()
  );
});

// --- DEVICE TOKEN REGISTRATION & REFRESH TESTS ---

test("Unauthenticated & cross-user: cannot access or hijack device tokens", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("devices")
      .doc("dev_bob_01")
      .set({
        userId: BOB_UID,
        deviceId: "dev_bob_01",
        fcmToken: "fcm_token_bob_valid_1234567890",
        platform: "android",
        appVersion: "1.0",
        notificationsEnabled: true,
        notificationTopics: ["new_govt_jobs", "tripura_jobs"],
        createdAt: created,
        updatedAt: created,
      });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(BOB_UID).collection("devices").doc("dev_bob_01").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(BOB_UID).collection("devices").get()
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("devices").doc("dev_bob_01").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("devices").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("devices")
      .doc("dev_bob_01")
      .update({
        fcmToken: "hijacked_token_1234567890",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Authenticated owner: valid UserDevice register, token refresh update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const deviceRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("devices")
    .doc("dev_alice_pixel");

  // Register device token matching FirestoreUserRepository.registerOrRefreshDeviceToken()
  await assertSucceeds(
    deviceRef.set({
      userId: ALICE_UID,
      deviceId: "dev_alice_pixel",
      fcmToken: "fcm_token_initial_abcdef123456",
      platform: "android",
      appVersion: "1.0",
      notificationsEnabled: true,
      notificationTopics: ["new_govt_jobs", "tripura_jobs"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // List own devices succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );

  // Partial token refresh update succeeds
  await assertSucceeds(
    deviceRef.update({
      fcmToken: "fcm_token_refreshed_xyz987654321",
      notificationTopics: ["new_govt_jobs", "tripura_jobs", "admit_cards"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable deviceId or platform
  await assertFails(
    deviceRef.update({
      platform: "ios",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mismatched deviceId in payload vs document ID
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc("dev_mismatch")
      .set({
        userId: ALICE_UID,
        deviceId: "dev_other",
        fcmToken: "fcm_token_mismatch_123456",
        platform: "android",
        appVersion: "1.0",
        notificationsEnabled: true,
        notificationTopics: [],
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject ghost admin field & future timestamp
  await assertFails(
    deviceRef.update({
      isAdminDevice: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    deviceRef.update({
      fcmToken: "fcm_token_future_1234567890",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Delete own device registration succeeds
  await assertSucceeds(deviceRef.delete());
});


