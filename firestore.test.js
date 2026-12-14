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

test("Unauthenticated user cannot read or write cloud_messages or devices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cloud_messages").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").set({
      userId: ALICE_UID,
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "Hello",
      fileSizeBytes: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
});

test("Authenticated owner can register device, send text & attachment, query ordered messages, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("android_dev_1").set({
      userId: ALICE_UID,
      deviceName: "Pixel 9",
      platform: "ANDROID",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").set({
      userId: ALICE_UID,
      senderDevice: "Pixel 9",
      msgType: "TEXT",
      textContent: "رسالة سحابية من بلد آخر",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_2").set({
      userId: ALICE_UID,
      senderDevice: "Pixel 9",
      msgType: "IMAGE",
      textContent: "",
      fileName: "photo.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: 12000,
      payloadBase64: "AAAA",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages")
      .orderBy("createdAt", "asc")
      .get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").update({
      textContent: "رسالة معدلة",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").delete()
  );
});

test("Cross-user access, extra ghost fields, @DocumentId 'id', future timestamps, and oversized payloads are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("cloud_messages").doc("bob_msg").set({
      userId: BOB_UID,
      senderDevice: "Bob Phone",
      msgType: "TEXT",
      textContent: "Secret",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user read & write denied
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("cloud_messages").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("cloud_messages").doc("bob_msg").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("cloud_messages").doc("bob_msg").delete());

  // Ghost field / @DocumentId 'id' rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_ghost").set({
      id: "msg_ghost",
      userId: ALICE_UID,
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "bad",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_future").set({
      userId: ALICE_UID,
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "future",
      fileSizeBytes: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );

  // Oversized fileSizeBytes rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_big").set({
      userId: ALICE_UID,
      senderDevice: "Pixel",
      msgType: "FILE",
      textContent: "",
      fileSizeBytes: 9999999,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});
