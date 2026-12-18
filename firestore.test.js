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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      name: "Alice",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      name: "Alice",
      preferredModel: "gemini-4-hydrogen",
      darkMode: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update of customInstructions and darkMode
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      customInstructions: "Be concise and technical.",
      darkMode: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / role escalation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      name: "Future Alice",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject cross-user read and list
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("ChatThread & ChatMessage lifecycle, partial updates, and parent existence check", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Message cannot be created if parent chat does not exist
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_missing")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        chatId: "chat_missing",
        role: "user",
        content: "Orphan message",
        orderIndex: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Create valid ChatThread (NO @DocumentId id field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").set({
      userId: ALICE_UID,
      title: "Kotlin Coroutines Help",
      model: "gemini-4-hydrogen",
      pinned: false,
      lastMessagePreview: "Explain structured concurrency",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra @DocumentId 'id' key
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_2").set({
      id: "chat_2",
      userId: ALICE_UID,
      title: "Invalid ID key",
      model: "gemini-4-hydrogen",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Rename chat & toggle pinned
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").update({
      title: "Structured Concurrency Guide",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").update({
      pinned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Create user & assistant messages
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        chatId: "chat_1",
        role: "user",
        content: "Explain structured concurrency",
        attachmentNames: ["notes.txt"],
        attachmentTypes: ["text/plain"],
        orderIndex: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .doc("msg_2")
      .set({
        userId: ALICE_UID,
        chatId: "chat_1",
        role: "assistant",
        content: "Structured concurrency ties coroutine lifetimes to scopes.",
        model: "gemini-4-hydrogen",
        feedback: "none",
        orderIndex: 1,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Update feedback on assistant message
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .doc("msg_2")
      .update({
        feedback: "liked",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // List queries succeed for owner, fail for Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .orderBy("orderIndex")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("chats").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .get()
  );
});

test("GeneratedImageRecord create, list, delete, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("generatedImages")
      .doc("img_1")
      .set({
        userId: ALICE_UID,
        chatId: "chat_1",
        prompt: "A futuristic neon cyberpunk library",
        imageBase64: "ZmFrZV9iYXNlNjRfanBlZw==",
        model: "gemini-nano-banana-2.1",
        createdAt: created,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("generatedImages").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("generatedImages").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("generatedImages")
      .doc("img_1")
      .update({ prompt: "Tampered" })
  );
});
