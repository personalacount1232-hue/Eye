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
const ADMIN_UID = "admin_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("reports").where("hiddenByModeration", "==", false).get()
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("reports").doc("rep_1").set({
      authorId: ALICE_UID,
      authorDisplayName: "Alice",
      anonymousPost: false,
      headline: "Broken streetlight",
      description: "Dark corner",
      category: "lighting",
      severity: "medium",
      status: "open",
      latitude: 37.7749,
      longitude: -122.4194,
      locationFuzzed: false,
      locationLabel: "Market St",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("User profile creation, PII split isolation, and shadow-field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Civic",
      impactScore: 0,
      reportsCount: 0,
      resolvedCount: 0,
      verifiedCount: 0,
      phoneVerified: false,
      badges: ["First Responder"],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Private PII doc
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("private")
      .doc("contact")
      .set({
        userId: ALICE_UID,
        email: "alice@example.com",
        phoneNumber: "+15550101",
        preferredCity: "San Francisco",
        updatedAt: ts,
      })
  );

  // Bob can read Alice's public profile but NEVER private contact PII
  await assertSucceeds(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("private")
      .doc("contact")
      .get()
  );

  // Shadow update / extra field rejection on user profile
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(),
    })
  );

  // Cross-user profile write blocked
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      impactScore: 999,
      updatedAt: pastDate(),
    })
  );
});

test("Report creation enforces crime fuzzing, valid schema, and filtered list queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  // Crime report WITHOUT locationFuzzed = true must FAIL
  await assertFails(
    aliceDb.collection("reports").doc("crime_unfuzzed").set({
      authorId: ALICE_UID,
      authorDisplayName: "Anonymous Neighbor",
      anonymousPost: true,
      headline: "Suspicious break-in attempt",
      description: "Near 4th Ave",
      category: "crime",
      severity: "high",
      status: "open",
      latitude: 37.7749,
      longitude: -122.4194,
      locationFuzzed: false,
      locationLabel: "4th Ave Area",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Crime report WITH locationFuzzed = true succeeds
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_crime_1").set({
      authorId: ALICE_UID,
      authorDisplayName: "Anonymous Neighbor",
      anonymousPost: true,
      headline: "Vandalism reported near transit stop",
      description: "Broken shelter glass",
      category: "crime",
      severity: "high",
      status: "open",
      latitude: 37.775,
      longitude: -122.419,
      locationFuzzed: true,
      locationLabel: "Civic Center Block (~150m)",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject @DocumentId 'id' injected into payload
  await assertFails(
    aliceDb.collection("reports").doc("rep_bad_id").set({
      id: "rep_bad_id",
      authorId: ALICE_UID,
      authorDisplayName: "Alice",
      anonymousPost: false,
      headline: "Pothole on Elm",
      description: "",
      category: "infrastructure",
      severity: "low",
      status: "open",
      latitude: 37.77,
      longitude: -122.41,
      locationFuzzed: false,
      locationLabel: "Elm St",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered query matching Kotlin repository succeeds; unfiltered fails for non-admin
  await assertSucceeds(
    bobDb.collection("reports").where("hiddenByModeration", "==", false).get()
  );
  await assertFails(bobDb.collection("reports").get());
});

test("Atomic upvote batch, threaded comments, status resolution, and terminal lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(8000);

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_pothole").set({
      authorId: ALICE_UID,
      authorDisplayName: "Alice",
      anonymousPost: false,
      headline: "Deep pothole on 5th",
      description: "Hazard for cyclists",
      category: "infrastructure",
      severity: "high",
      status: "open",
      latitude: 37.78,
      longitude: -122.41,
      locationFuzzed: false,
      locationLabel: "5th & Mission",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Atomic batch upvote by Bob
  const batch = bobDb.batch();
  batch.set(
    bobDb.collection("reports").doc("rep_pothole").collection("upvotes").doc(BOB_UID),
    { userId: BOB_UID, createdAt: pastDate(3000) }
  );
  batch.update(bobDb.collection("reports").doc("rep_pothole"), {
    upvoteCount: 1,
    updatedAt: pastDate(3000),
  });
  await assertSucceeds(batch.commit());

  // Non-atomic upvote count inflation without upvote doc fails
  await assertFails(
    bobDb.collection("reports").doc("rep_pothole").update({
      upvoteCount: 100,
      updatedAt: pastDate(2000),
    })
  );

  // Threaded comment create + count sync
  const commentBatch = bobDb.batch();
  commentBatch.set(
    bobDb.collection("reports").doc("rep_pothole").collection("comments").doc("c_1"),
    {
      reportId: "rep_pothole",
      authorId: BOB_UID,
      authorName: "Bob",
      body: "Saw this today too!",
      createdAt: pastDate(2000),
    }
  );
  commentBatch.update(bobDb.collection("reports").doc("rep_pothole"), {
    commentCount: 1,
    updatedAt: pastDate(2000),
  });
  await assertSucceeds(commentBatch.commit());

  // Community marks report as resolved
  await assertSucceeds(
    bobDb.collection("reports").doc("rep_pothole").update({
      status: "resolved",
      updatedAt: pastDate(1000),
    })
  );

  // Once resolved, non-admin cannot edit headline or reopen
  await assertFails(
    aliceDb.collection("reports").doc("rep_pothole").update({
      status: "open",
      updatedAt: pastDate(500),
    })
  );
});

test("Moderation flags, admin review, and email spoofing test", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const spoofedAdminDb = testEnv
    .authenticatedContext("spoof_1", {
      email: "personalacount1232@gmail.com",
      email_verified: false,
    })
    .firestore();
  const realAdminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "personalacount1232@gmail.com",
      email_verified: true,
    })
    .firestore();

  const ts = pastDate(5000);
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_flag").set({
      authorId: ALICE_UID,
      authorDisplayName: "Alice",
      anonymousPost: false,
      headline: "Dumping near creek",
      description: "Construction debris",
      category: "sanitation",
      severity: "medium",
      status: "open",
      latitude: 37.76,
      longitude: -122.42,
      locationFuzzed: false,
      locationLabel: "Creek Trail",
      upvoteCount: 0,
      commentCount: 0,
      flagCount: 0,
      hiddenByModeration: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("flags").doc("flag_1").set({
      reportId: "rep_flag",
      reporterId: BOB_UID,
      reason: "spam",
      details: "Duplicate post",
      status: "pending",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unverified email claim cannot act as admin
  await assertFails(
    spoofedAdminDb.collection("flags").doc("flag_1").update({
      status: "reviewed_removed",
      updatedAt: pastDate(1000),
    })
  );

  // Verified admin can review flag and hide report
  await assertSucceeds(
    realAdminDb.collection("flags").doc("flag_1").update({
      status: "reviewed_removed",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    realAdminDb.collection("reports").doc("rep_flag").update({
      hiddenByModeration: true,
      updatedAt: pastDate(1000),
    })
  );
});
