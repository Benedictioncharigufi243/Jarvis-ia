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

function verifiedUser(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
  });
}

function unverifiedUser(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: false,
  });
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

test("Unauthenticated user cannot read or write profiles, conversations, or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Unverified email user cannot write profile or conversations", async () => {
  const unverifiedDb = unverifiedUser(ALICE_UID, "alice@example.com").firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    unverifiedDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create profile, update memoryNote, and cannot inject shadow fields", async () => {
  const aliceDb = verifiedUser(ALICE_UID, "alice@example.com").firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      memoryNote: "Tutoie-moi et réponds en français.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Batch conversation + messages creation, list, rename, replace, and delete work for owner", async () => {
  const aliceDb = verifiedUser(ALICE_UID, "alice@example.com").firestore();
  const ts = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const convId = "conv-123e4567";
  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc(convId);
  const userMsgRef = convRef.collection("messages").doc("msg_user_1");
  const aiMsgRef = convRef.collection("messages").doc("msg_ai_1");

  const batch = aliceDb.batch();
  batch.set(convRef, {
    ownerId: ALICE_UID,
    title: "Planifier mon projet",
    lastMode: "fast",
    messageCount: 2,
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(userMsgRef, {
    ownerId: ALICE_UID,
    conversationId: convId,
    role: "user",
    content: "Aide-moi à planifier un projet.",
    createdAt: ts,
  });
  batch.set(aiMsgRef, {
    ownerId: ALICE_UID,
    conversationId: convId,
    role: "assistant",
    content: "Voici un plan structuré en 3 phases.",
    mode: "fast",
    modelUsed: "gemini-3.5-flash-lite",
    createdAt: ts,
  });
  await assertSucceeds(batch.commit());

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .where("ownerId", "==", ALICE_UID)
      .get()
  );

  await assertSucceeds(
    convRef.collection("messages").where("ownerId", "==", ALICE_UID).get()
  );

  await assertSucceeds(
    convRef.update({
      title: "Plan projet Android",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Message updates are forbidden (regenerate uses delete + create)
  await assertFails(aiMsgRef.update({ content: "Edited" }));

  // Cross-user access is denied
  const bobDb = verifiedUser(BOB_UID, "bob@example.com").firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc(convId)
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .where("ownerId", "==", ALICE_UID)
      .get()
  );

  // Future timestamps are rejected
  await assertFails(
    convRef.update({
      title: "Future spoof",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Owner can delete messages and conversation
  await assertSucceeds(userMsgRef.delete());
  await assertSucceeds(aiMsgRef.delete());
  await assertSucceeds(convRef.delete());
});
