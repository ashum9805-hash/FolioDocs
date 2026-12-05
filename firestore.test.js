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

  // Reject mismatched or unsupported extension
  await assertFails(
    docsCol.doc("doc_bad_ext").set(validCreatePayload(ALICE_UID, { extension: "exe" }))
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

test("Invalid document states and boundary violations are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  // Invalid document ID characters
  await assertFails(
    docsCol.doc("bad$doc!id").set(validCreatePayload(ALICE_UID))
  );

  // Missing required field (summary omitted)
  const missingSummary = validCreatePayload(ALICE_UID);
  delete missingSummary.summary;
  await assertFails(docsCol.doc("doc_missing_summary").set(missingSummary));

  // Blank title and blank folderName
  await assertFails(
    docsCol.doc("doc_blank_title").set(validCreatePayload(ALICE_UID, { title: "" }))
  );
  await assertFails(
    docsCol.doc("doc_blank_folder").set(validCreatePayload(ALICE_UID, { folderName: "" }))
  );

  // Oversized title (>160), folderName (>40), summary (>400), sourceUriString (>1000)
  await assertFails(
    docsCol.doc("doc_long_title").set(validCreatePayload(ALICE_UID, { title: "A".repeat(161) }))
  );
  await assertFails(
    docsCol.doc("doc_long_folder").set(validCreatePayload(ALICE_UID, { folderName: "F".repeat(41) }))
  );
  await assertFails(
    docsCol.doc("doc_long_summary").set(validCreatePayload(ALICE_UID, { summary: "S".repeat(401) }))
  );
  await assertFails(
    docsCol
      .doc("doc_long_uri")
      .set(validCreatePayload(ALICE_UID, { sourceUriString: "content://" + "x".repeat(995) }))
  );

  // Negative or oversized sizeBytes and out-of-range pageCount
  await assertFails(
    docsCol.doc("doc_neg_size").set(validCreatePayload(ALICE_UID, { sizeBytes: -1 }))
  );
  await assertFails(
    docsCol.doc("doc_huge_size").set(validCreatePayload(ALICE_UID, { sizeBytes: 50000001 }))
  );
  await assertFails(
    docsCol.doc("doc_zero_pages").set(validCreatePayload(ALICE_UID, { pageCount: 0 }))
  );
  await assertFails(
    docsCol.doc("doc_too_many_pages").set(validCreatePayload(ALICE_UID, { pageCount: 501 }))
  );

  // Wrong types for booleans
  await assertFails(
    docsCol.doc("doc_bad_bool").set(validCreatePayload(ALICE_UID, { pinned: "true" }))
  );
});

test("Long text and multi-script Unicode payloads succeed within limits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  const unicodeTitle = "日本語会議メモ • التقرير الربع سنوي 🚀".repeat(3).slice(0, 160);
  const unicodeFolder = "📁 Projekte • 2026".slice(0, 40);
  const unicodeSummary = "Résumé: €100, £50, α+β=γ — ".repeat(14).slice(0, 400);
  const longContent = JSON.stringify({
    text: "Unicode line 🌍 日本語 العربية — ".repeat(1500),
  });

  await assertSucceeds(
    docsCol.doc("doc_unicode_long").set(
      validCreatePayload(ALICE_UID, {
        title: unicodeTitle,
        folderName: unicodeFolder,
        fileType: "TXT",
        extension: "txt",
        summary: unicodeSummary,
        contentJson: longContent,
        sizeBytes: 65536,
        pageCount: 12,
      })
    )
  );
});

test("Firestore timestamp rules enforce past/present bounds and ordering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  // Reject future createdAt or updatedAt
  await assertFails(
    docsCol
      .doc("doc_future_create")
      .set(validCreatePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );
  await assertFails(
    docsCol
      .doc("doc_future_update_on_create")
      .set(validCreatePayload(ALICE_UID, { updatedAt: new Date(Date.now() + 60000) }))
  );

  // Reject non-timestamp createdAt
  await assertFails(
    docsCol
      .doc("doc_string_ts")
      .set(validCreatePayload(ALICE_UID, { createdAt: "2026-01-01T00:00:00Z" }))
  );

  // Create two docs with distinct timestamps and verify descending order query
  const older = new Date(Date.now() - 20000);
  const newer = new Date(Date.now() - 5000);
  await assertSucceeds(
    docsCol.doc("doc_old").set(validCreatePayload(ALICE_UID, { createdAt: older, updatedAt: older }))
  );
  await assertSucceeds(
    docsCol.doc("doc_new").set(validCreatePayload(ALICE_UID, { createdAt: newer, updatedAt: newer }))
  );

  const ordered = await assertSucceeds(docsCol.orderBy("updatedAt", "desc").get());
  if (ordered.docs[0].id !== "doc_new" || ordered.docs[1].id !== "doc_old") {
    throw new Error("Expected doc_new before doc_old when ordering by updatedAt desc");
  }

  // Update rejects future updatedAt or omitted updatedAt
  await assertFails(
    docsCol.doc("doc_old").update({
      pinned: true,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  await assertFails(
    docsCol.doc("doc_old").update({
      pinned: true,
    })
  );
});

test("Permission-denied blocks unauthorized update shapes and cross-user writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDocs = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  await assertSucceeds(aliceDocs.doc("doc_perm").set(validCreatePayload(ALICE_UID)));

  // Reject partial update introducing disallowed field
  await assertFails(
    aliceDocs.doc("doc_perm").update({
      pinned: true,
      unexpectedFlag: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Bob receives PERMISSION_DENIED on Alice's doc for read, update, and delete
  const bobViewOfAlice = bobDb.collection("users").doc(ALICE_UID).collection("documents");
  await assertFails(bobViewOfAlice.doc("doc_perm").get());
  await assertFails(
    bobViewOfAlice.doc("doc_perm").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(bobViewOfAlice.doc("doc_perm").delete());
});

function validChunkPayload(uid, docId, overrides = {}) {
  return {
    userId: uid,
    docId: docId,
    kind: "payload",
    index: 0,
    totalChunks: 2,
    data: "H4sIAAAAAAAAA+3BMQEAAADCoPVP7WkJoAAAAAB4GQAAAAAAAA==",
    updatedAt: new Date(Date.now() - 1000),
    ...overrides,
  };
}

test("Owner can store chunk counts on parent doc and CRUD valid chunks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  await assertSucceeds(
    docsCol.doc("doc_large").set(
      validCreatePayload(ALICE_UID, {
        fileType: "PDF",
        extension: "pdf",
        contentJson: "",
        payloadChunkCount: 2,
        binaryChunkCount: 3,
      })
    )
  );

  await assertSucceeds(
    docsCol.doc("doc_large").update({
      payloadChunkCount: 1,
      binaryChunkCount: 4,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  const chunksCol = docsCol.doc("doc_large").collection("chunks");
  await assertSucceeds(chunksCol.doc("payload_0").set(validChunkPayload(ALICE_UID, "doc_large")));
  await assertSucceeds(
    chunksCol.doc("binary_0").set(
      validChunkPayload(ALICE_UID, "doc_large", {
        kind: "binary",
        index: 0,
        totalChunks: 1,
      })
    )
  );

  await assertSucceeds(chunksCol.where("kind", "==", "payload").get());
  await assertSucceeds(chunksCol.doc("payload_0").get());

  // Update existing chunk with newer timestamp
  await assertSucceeds(
    chunksCol.doc("payload_0").set(
      validChunkPayload(ALICE_UID, "doc_large", {
        data: "H4sIAAAAAAAAA0vOz00FAAAA",
        updatedAt: new Date(Date.now() - 100),
      })
    )
  );

  await assertSucceeds(chunksCol.doc("binary_0").delete());
});

test("Chunk rules reject invalid bounds, ghost fields, future timestamps, and cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceChunks = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("documents")
    .doc("doc_large")
    .collection("chunks");

  await assertSucceeds(
    aliceChunks.doc("payload_0").set(validChunkPayload(ALICE_UID, "doc_large"))
  );

  // Invalid chunk counts on parent doc
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("documents")
      .doc("doc_bad_chunks")
      .set(validCreatePayload(ALICE_UID, { payloadChunkCount: 51 }))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("documents")
      .doc("doc_neg_chunks")
      .set(validCreatePayload(ALICE_UID, { binaryChunkCount: -1 }))
  );

  // Reject invalid kind, out-of-range index, empty data, oversized data, mismatched docId, future updatedAt
  await assertFails(
    aliceChunks.doc("bad_kind").set(validChunkPayload(ALICE_UID, "doc_large", { kind: "raw" }))
  );
  await assertFails(
    aliceChunks
      .doc("bad_idx")
      .set(validChunkPayload(ALICE_UID, "doc_large", { index: 2, totalChunks: 2 }))
  );
  await assertFails(
    aliceChunks.doc("empty_data").set(validChunkPayload(ALICE_UID, "doc_large", { data: "" }))
  );
  await assertFails(
    aliceChunks
      .doc("huge_data")
      .set(validChunkPayload(ALICE_UID, "doc_large", { data: "A".repeat(650001) }))
  );
  await assertFails(
    aliceChunks.doc("wrong_doc").set(validChunkPayload(ALICE_UID, "other_doc"))
  );
  await assertFails(
    aliceChunks
      .doc("future_ts")
      .set(validChunkPayload(ALICE_UID, "doc_large", { updatedAt: new Date(Date.now() + 60000) }))
  );
  await assertFails(
    aliceChunks
      .doc("ghost_field")
      .set(validChunkPayload(ALICE_UID, "doc_large", { extra: true }))
  );

  // Cross-user access on chunks strictly denied
  const bobViewOfAliceChunks = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("documents")
    .doc("doc_large")
    .collection("chunks");
  await assertFails(bobViewOfAliceChunks.get());
  await assertFails(bobViewOfAliceChunks.doc("payload_0").get());
  await assertFails(
    bobViewOfAliceChunks.doc("binary_0").set(validChunkPayload(BOB_UID, "doc_large"))
  );
  await assertFails(bobViewOfAliceChunks.doc("payload_0").delete());
});

test("Owner can soft delete (move to Trash), restore, and permanently delete; invalid trashedAt is rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docsCol = aliceDb.collection("users").doc(ALICE_UID).collection("documents");

  await assertSucceeds(docsCol.doc("doc_trash").set(validCreatePayload(ALICE_UID)));

  // Move to Trash sets trashedAt, unpins, and bumps updatedAt
  await assertSucceeds(
    docsCol.doc("doc_trash").update({
      trashedAt: new Date(Date.now() - 500),
      pinned: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Restore clears trashedAt to null
  await assertSucceeds(
    docsCol.doc("doc_trash").update({
      trashedAt: null,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject future trashedAt or non-timestamp trashedAt
  await assertFails(
    docsCol.doc("doc_trash").update({
      trashedAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    docsCol.doc("doc_trash").update({
      trashedAt: "2026-12-05",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Permanent delete removes doc
  await assertSucceeds(docsCol.doc("doc_trash").delete());
});


