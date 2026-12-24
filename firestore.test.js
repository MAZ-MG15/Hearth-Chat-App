const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_12345";
const BOB_UID = "bob_67890";
const EVE_UID = "eve_intruder";
const CONV_ID = `${ALICE_UID}_${BOB_UID}`;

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

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("publicProfiles").where("searchable", "==", true).get());
  await assertFails(unauth.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(
    unauth.collection("presenceRooms").doc("rainy_window").collection("members").where("active", "==", true).get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      friendCode: "HRTH-0001",
      darkTheme: true,
      defaultScene: "rain",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Private user settings enforce owner isolation and reject extra keys", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      friendCode: "HRTH-A1B2",
      darkTheme: true,
      defaultScene: "rain",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read or mutate Alice's settings
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Alice can partially update mutable prefs
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "Alice W",
      darkTheme: false,
      defaultScene: "hearth",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / immutable friendCode mutation / future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      friendCode: "HRTH-XXXX",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Public E2EE key directory supports filtered friendCode lookup without exposing writes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const validProfile = {
    userId: ALICE_UID,
    displayName: "Alice",
    friendCode: "HRTH-A1B2",
    publicKeyB64: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE1234567890abcdefghij",
    keyFingerprint: "4A91 8C02 19F3 7B21",
    statusText: "Reading quietly",
    feelingMood: "peaceful",
    avatarB64: "dGhpcy1pcy1hLXRlc3QtYXZhdGFy",
    searchable: true,
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(alice.collection("publicProfiles").doc(ALICE_UID).set(validProfile));
  await assertSucceeds(
    alice.collection("publicProfiles").doc(ALICE_UID).update({
      feelingMood: "cozy",
      statusText: "Warm tea and rain",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    alice.collection("publicProfiles").doc(ALICE_UID).update({
      feelingMood: "invalid_mood",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bob.collection("publicProfiles").doc(ALICE_UID).update({ publicKeyB64: "evilkey12345678901234567890" }));

  // Filtered lookup succeeds; unfiltered list fails
  await assertSucceeds(
    bob.collection("publicProfiles").where("searchable", "==", true).where("friendCode", "==", "HRTH-A1B2").get()
  );
  await assertFails(bob.collection("publicProfiles").get());
  await assertSucceeds(bob.collection("publicProfiles").doc(ALICE_UID).get());
});

test("Conversations and encrypted messages strictly enforce memberUids membership", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("conversations").doc(CONV_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      createdBy: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Eve cannot read or list Alice & Bob's conversation
  await assertFails(eve.collection("conversations").doc(CONV_ID).get());
  await assertFails(eve.collection("conversations").get());
  await assertSucceeds(alice.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
  await assertSucceeds(bob.collection("conversations").where("memberUids", "array-contains", BOB_UID).get());

  // Valid E2EE message payload (zero plaintext, no @DocumentId `id`)
  const msgRef = alice.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      ciphertextB64: "q8s9df098a098sfd098a==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      cipherVersion: 1,
      messageType: "text",
      createdAt: now,
    })
  );

  // Bob can read messages via memberUids-filtered query; Eve cannot
  await assertSucceeds(
    bob.collection("conversations").doc(CONV_ID).collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eve.collection("conversations").doc(CONV_ID).collection("messages")
      .where("memberUids", "array-contains", EVE_UID).get()
  );
  await assertFails(
    bob.collection("conversations").doc(CONV_ID).collection("messages").get()
  );

  // Messages are immutable; Eve cannot spoof senderUid; Alice cannot inject plaintext or `id`
  await assertFails(msgRef.update({ ciphertextB64: "tampered==" }));
  await assertFails(
    eve.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_spoof").set({
      memberUids: [ALICE_UID, BOB_UID, EVE_UID],
      senderUid: ALICE_UID,
      ciphertextB64: "spoof==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      cipherVersion: 1,
      messageType: "text",
      createdAt: now,
    })
  );
  await assertFails(
    alice.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_bad").set({
      id: "msg_bad",
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      ciphertextB64: "valid==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      cipherVersion: 1,
      messageType: "text",
      createdAt: now,
    })
  );

  // Conversation preview update allows ciphertext metadata only
  await assertSucceeds(
    alice.collection("conversations").doc(CONV_ID).update({
      lastCiphertextB64: "q8s9df098a098sfd098a==",
      lastIvB64: "MTIzNDU2Nzg5MDEy",
      lastSenderUid: ALICE_UID,
      lastMessageType: "text",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid E2EE anime sticker message
  await assertSucceeds(
    alice.collection("conversations").doc(CONV_ID).collection("messages").doc("msg_sticker_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      ciphertextB64: "S".repeat(24000),
      ivB64: "MTIzNDU2Nzg5MDEy",
      cipherVersion: 1,
      messageType: "sticker",
      createdAt: new Date(Date.now() - 500),
    })
  );
});

test("Presence rooms allow owner updates and +1 warmth pulse from peers only", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const aliceSeat = alice.collection("presenceRooms").doc("rainy_window").collection("members").doc(ALICE_UID);
  await assertSucceeds(
    aliceSeat.set({
      userId: ALICE_UID,
      roomId: "rainy_window",
      displayName: "Alice",
      activity: "reading",
      intention: "Cozy chapter before sleep",
      soundScene: "rain",
      warmthCount: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered active query succeeds; unfiltered fails
  await assertSucceeds(
    bob.collection("presenceRooms").doc("rainy_window").collection("members").where("active", "==", true).get()
  );
  await assertFails(
    bob.collection("presenceRooms").doc("rainy_window").collection("members").get()
  );

  // Bob can send exactly +1 warmth pulse
  const bobSeatRef = bob.collection("presenceRooms").doc("rainy_window").collection("members").doc(ALICE_UID);
  await assertSucceeds(
    bobSeatRef.update({
      warmthCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot jump warmth by +5 or edit Alice's activity/intention
  await assertFails(bobSeatRef.update({ warmthCount: 6, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(bobSeatRef.update({ intention: "Tampered", updatedAt: new Date(Date.now() - 500) }));

  // Alice can leave/update her own seat
  await assertSucceeds(
    aliceSeat.update({
      activity: "tea",
      intention: "Steeping chamomile",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(aliceSeat.delete());
});

test("Phone index enforces get-only hashed lookup, no list scraping, and owner delete", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const hash = "a".repeat(64);
  const now = new Date(Date.now() - 5000);

  // Alice links her hashed phone number
  await assertSucceeds(
    alice.collection("phoneIndex").doc(hash).set({
      userId: ALICE_UID,
      phoneHash: hash,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can look up the exact hash (get), but cannot list/scrape, overwrite, or delete Alice's entry
  await assertSucceeds(bob.collection("phoneIndex").doc(hash).get());
  await assertFails(bob.collection("phoneIndex").get());
  await assertFails(unauth.collection("phoneIndex").doc(hash).get());
  await assertFails(
    bob.collection("phoneIndex").doc(hash).update({ userId: BOB_UID })
  );
  await assertFails(bob.collection("phoneIndex").doc(hash).delete());

  // Alice can unlink her own phone number
  await assertSucceeds(alice.collection("phoneIndex").doc(hash).delete());
});
