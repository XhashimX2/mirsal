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

test("Unauthenticated user cannot read or write chats, messages, calls, or devices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cloud_chats").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cloud_messages").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cloud_calls").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").set({
      userId: ALICE_UID,
      chatId: "general",
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "Hello",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Authenticated owner can manage cloud_chats, messages with replies, and ring-only cloud_calls", async () => {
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

  // Create & update CloudChat
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_chats").doc("work_notes").set({
      userId: ALICE_UID,
      title: "Work Notes",
      subtitle: "Cross-device cloud chat",
      pinned: true,
      muted: false,
      archived: false,
      lastMessagePreview: "",
      lastMessageType: "TEXT",
      lastSenderDevice: "Pixel 9",
      unreadCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_chats").doc("work_notes").update({
      muted: true,
      lastMessagePreview: "Synced attachment",
      unreadCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Create text & reply message + ordered query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").set({
      userId: ALICE_UID,
      chatId: "work_notes",
      senderDevice: "Pixel 9",
      senderDeviceId: "dev_pixel_9",
      msgType: "TEXT",
      textContent: "Hello from abroad " + "x".repeat(6000),
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner can edit message content regardless of which device originally sent it
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_1").update({
      textContent: "Edited message text",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_2").set({
      userId: ALICE_UID,
      chatId: "work_notes",
      senderDevice: "Tablet",
      senderDeviceId: "dev_tablet",
      msgType: "IMAGE",
      textContent: "Photo reply",
      fileName: "photo.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: 12000,
      payloadBase64: "AAAA",
      replyToId: "msg_1",
      replyToText: "Hello from abroad",
      replyToDevice: "Pixel 9",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages")
      .orderBy("createdAt", "asc")
      .get()
  );

  // Ring-only call lifecycle: RINGING -> ACKNOWLEDGED (then terminal locked)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_calls").doc("call_1").set({
      userId: ALICE_UID,
      chatId: "work_notes",
      chatTitle: "Work Notes",
      callerDevice: "Pixel 9",
      callerDeviceId: "dev_pixel_9",
      status: "RINGING",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_calls").doc("call_1").update({
      status: "ACKNOWLEDGED",
      responderDevice: "Tablet",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Cannot mutate terminal call state after ACKNOWLEDGED
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_calls").doc("call_1").update({
      status: "RINGING",
      updatedAt: new Date(Date.now() - 300),
    })
  );
});

test("Cross-user access, ghost fields, invalid chatId, and non-RINGING call creation are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("cloud_chats").doc("bob_chat").set({
      userId: BOB_UID,
      title: "Private",
      subtitle: "",
      pinned: false,
      muted: false,
      archived: false,
      lastMessagePreview: "",
      lastMessageType: "TEXT",
      lastSenderDevice: "Bob Phone",
      unreadCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("cloud_chats").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("cloud_calls").get());

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_ghost").set({
      id: "msg_ghost",
      userId: ALICE_UID,
      chatId: "general",
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "bad",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invalid chatId characters rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_messages").doc("msg_bad_chat").set({
      userId: ALICE_UID,
      chatId: "bad/chat id!",
      senderDevice: "Pixel",
      msgType: "TEXT",
      textContent: "bad",
      fileSizeBytes: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Creating call directly with ACKNOWLEDGED status rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cloud_calls").doc("call_bad").set({
      userId: ALICE_UID,
      chatId: "general",
      chatTitle: "General",
      callerDevice: "Pixel",
      callerDeviceId: "dev_1",
      status: "ACKNOWLEDGED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});
