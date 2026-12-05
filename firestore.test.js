const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validCreatePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Q4 Architecture Brief",
    fileType: "DOCX",
    extension: "docx",
    folderName: "Work",
    summary: "System architecture overview and milestones.",
    contentJson: JSON.stringify({ blocks: [{ type: "HEADING_1", text: "Overview" }] }),
    sizeBytes: 12480,
    pageCount: 3,
    pinned: false,
    offlineAvailable: true,
    createdAt: past,
    updatedAt: past,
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

test("Unauthenticated user cannot list, get, or create documents", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("documents").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("documents")
      .doc("doc_1")
      .set(validCreatePayload(ALICE_UID))
  );
});

test("Default-deny blocks unknown top-level collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("documents").get());
  await assertFails(
    aliceDb.collection("documents").doc("doc_1").set(validCreatePayload(ALICE_UID))
  );
});

test("Owner can create, list, get, update, pin, and delete own documents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  // List empty subcollection must succeed (no existing() reference in allow list)
  await assertSucceeds(docsCol.get());

  // Create without optional sourceUriString
  await assertSucceeds(docsCol.doc("doc_alpha").set(validCreatePayload(ALICE_UID)));

  // Create with optional sourceUriString
  await assertSucceeds(
    docsCol.doc("doc_beta").set(
      validCreatePayload(ALICE_UID, {
        title: "Imported Deck",
        fileType: "PPTX",
        extension: "pptx",
        sourceUriString: "content://com.android.externalstorage/doc/123",
      })
    )
  );

  // Get & list
  await assertSucceeds(docsCol.doc("doc_alpha").get());
  await assertSucceeds(docsCol.orderBy("updatedAt", "desc").get());

  // Quick toggle update (pin + folder + offlineAvailable + updatedAt)
  await assertSucceeds(
    docsCol.doc("doc_alpha").update({
      pinned: true,
      folderName: "Important",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Full content edit update preserving createdAt
  await assertSucceeds(
    docsCol.doc("doc_alpha").update({
      title: "Q4 Architecture Brief v2",
      summary: "Updated architecture overview.",
      contentJson: JSON.stringify({ blocks: [{ type: "PARAGRAPH", text: "Revised" }] }),
      sizeBytes: 13200,
      pageCount: 4,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Delete
  await assertSucceeds(docsCol.doc("doc_beta").delete());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("documents")
      .doc("bob_doc")
      .set(validCreatePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDocs = aliceDb.collection("users").doc(BOB_UID).collection("documents");

  await assertFails(bobDocs.get());
  await assertFails(bobDocs.doc("bob_doc").get());
  await assertFails(
    bobDocs.doc("bob_doc").update({ pinned: true, updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(bobDocs.doc("bob_doc").delete());
  await assertFails(bobDocs.doc("alice_inject").set(validCreatePayload(ALICE_UID)));
});

test("Validation rejects @DocumentId key, ghost fields, invalid types, and immutable field tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  // Reject 'id' field in payload
  await assertFails(
    docsCol.doc("doc_with_id").set(validCreatePayload(ALICE_UID, { id: "doc_with_id" }))
  );

  // Reject ghost field
  await assertFails(
    docsCol.doc("doc_ghost").set(validCreatePayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject unsupported fileType
  await assertFails(
    docsCol.doc("doc_bad_type").set(validCreatePayload(ALICE_UID, { fileType: "EXE" }))
  );

  // Reject future timestamp
  await assertFails(
    docsCol
      .doc("doc_future")
      .set(validCreatePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject oversized title
  await assertFails(
    docsCol.doc("doc_long_title").set(validCreatePayload(ALICE_UID, { title: "A".repeat(161) }))
  );

  // Reject mismatched userId
  await assertFails(
    docsCol.doc("doc_spoof").set(validCreatePayload(ALICE_UID, { userId: BOB_UID }))
  );

  // Valid create, then reject immutable createdAt / userId tampering
  await assertSucceeds(docsCol.doc("doc_valid").set(validCreatePayload(ALICE_UID)));
  await assertFails(
    docsCol.doc("doc_valid").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    docsCol.doc("doc_valid").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});
