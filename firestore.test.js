const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_partner_1";
const BOB_UID = "bob_partner_2";
const CHARLIE_UID = "charlie_outsider_3";
const COUPLE_ID = "couple_abc123";
const INVITE_CODE = "482917";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

async function seedConnectedCouple() {
  const created = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("couples").doc(COUPLE_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      creatorUid: ALICE_UID,
      inviteCode: INVITE_CODE,
      partnerNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      status: "CONNECTED",
      anniversaryDateMillis: 0,
      wallpaperTheme: "SoftCream",
      lastMessagePreview: "",
      lastMessageSenderUid: "",
      createdAt: created,
      updatedAt: created,
    });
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("invites").doc(INVITE_CODE).get());
  await assertFails(unauth.collection("couples").doc(COUPLE_ID).get());
  await assertFails(
    unauth.collection("couples").doc(COUPLE_ID).collection("messages").get()
  );
});

test("User profile: owner can create/update own profile; others are denied; ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      displayName: "Alice",
      bio: "Coffee & sunsets",
      coupleId: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice R.",
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Ghost field rejected (Shadow Update test)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isVerified: true,
      updatedAt: pastDate(500),
    })
  );

  // Tampered future timestamp rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      displayName: "Bob",
      coupleId: "",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Pairing flow: Alice creates space + 6-digit invite atomically, Bob joins, Charlie is blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = pastDate(15000);

  // Atomic batch: couple + invite
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("couples").doc(COUPLE_ID), {
    memberUids: [ALICE_UID],
    creatorUid: ALICE_UID,
    inviteCode: INVITE_CODE,
    partnerNames: { [ALICE_UID]: "Alice" },
    status: "PENDING",
    anniversaryDateMillis: 0,
    wallpaperTheme: "SoftCream",
    lastMessagePreview: "",
    lastMessageSenderUid: "",
    createdAt: created,
    updatedAt: created,
  });
  batch.set(aliceDb.collection("invites").doc(INVITE_CODE), {
    coupleId: COUPLE_ID,
    creatorUid: ALICE_UID,
    creatorName: "Alice",
    used: false,
    createdAt: created,
  });
  await assertSucceeds(batch.commit());

  // Listing invites is strictly forbidden
  await assertFails(bobDb.collection("invites").get());

  // Bob looks up the exact 6-digit invite code
  await assertSucceeds(bobDb.collection("invites").doc(INVITE_CODE).get());

  // Alice cannot message before Bob joins (status is still PENDING)
  await assertFails(
    aliceDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("m_early").set({
      memberUids: [ALICE_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      type: "TEXT",
      content: "Too early",
      reactions: "",
      readByPartner: false,
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Bob joins via batch update on couple + invite
  const joinBatch = bobDb.batch();
  joinBatch.update(bobDb.collection("couples").doc(COUPLE_ID), {
    memberUids: [ALICE_UID, BOB_UID],
    partnerNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
    status: "CONNECTED",
    updatedAt: pastDate(2000),
  });
  joinBatch.update(bobDb.collection("invites").doc(INVITE_CODE), {
    used: true,
    usedByUid: BOB_UID,
  });
  await assertSucceeds(joinBatch.commit());

  // Third person (Charlie) cannot read or join the connected couple
  await assertFails(charlieDb.collection("couples").doc(COUPLE_ID).get());
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).update({
      memberUids: [ALICE_UID, BOB_UID, CHARLIE_UID],
      status: "CONNECTED",
      updatedAt: pastDate(1000),
    })
  );
  // Invite is terminally locked once used
  await assertFails(
    charlieDb.collection("invites").doc(INVITE_CODE).update({
      used: true,
      usedByUid: CHARLIE_UID,
    })
  );
});

test("Couple messages (Text + GPS Location Pin): only connected pair can read/write; filtered query passes", async () => {
  await seedConnectedCouple();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastDate(3000);

  // Alice sends GPS Location Pin message
  await assertSucceeds(
    aliceDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_loc_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      type: "LOCATION",
      content: "Waiting by the rose garden",
      latitude: 37.7749,
      longitude: -122.4194,
      locationLabel: "San Francisco, CA",
      reactions: "",
      readByPartner: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob queries messages using exact Kotlin repository filter
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Unfiltered list query is rejected
  await assertFails(
    bobDb.collection("couples").doc(COUPLE_ID).collection("messages").get()
  );

  // Bob adds reaction & marks read
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_loc_1").update({
      reactions: "❤️",
      readByPartner: true,
      updatedAt: pastDate(1000),
    })
  );

  // Bob cannot edit Alice's message content or delete Alice's message
  await assertFails(
    bobDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_loc_1").update({
      content: "Tampered text",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_loc_1").delete()
  );

  // Charlie cannot read or inject messages
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_loc_1").get()
  );
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_hack").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: CHARLIE_UID,
      senderName: "Charlie",
      type: "TEXT",
      content: "Spam",
      reactions: "",
      readByPartner: false,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});

test("Shared Couple Events: both partners can create, toggle checklist & RSVP; outsider denied", async () => {
  await seedConnectedCouple();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastDate(4000);

  await assertSucceeds(
    aliceDb.collection("couples").doc(COUPLE_ID).collection("events").doc("evt_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      createdByUid: ALICE_UID,
      title: "Sunset Rooftop Dinner",
      category: "DINNER",
      eventTimeMillis: Date.now() + 86400000,
      venueName: "La Roseraie Bistro",
      latitude: 37.78,
      longitude: -122.41,
      notes: "Dress warm for the terrace",
      checklist: ["0|Confirm reservation", "0|Bring film camera"],
      confirmedUids: [ALICE_UID],
      completed: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob queries events with exact Kotlin repository filter
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("events")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Bob updates RSVP & checks off an item
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("events").doc("evt_1").update({
      checklist: ["1|Confirm reservation", "0|Bring film camera"],
      confirmedUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(1000),
    })
  );

  // Outsider Charlie cannot read or modify events
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("events").doc("evt_1").get()
  );
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("events").doc("evt_1").delete()
  );
});

test("Real-time Couple Calls & Call Summary Messages: ringing, accept, reactions, end, history, and outsider denial", async () => {
  await seedConnectedCouple();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = pastDate(8000);

  // Alice places a VIDEO call to Bob
  const callRefAlice = aliceDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_1");
  await assertSucceeds(
    callRefAlice.set({
      memberUids: [ALICE_UID, BOB_UID],
      callerUid: ALICE_UID,
      callerName: "Alice",
      calleeUid: BOB_UID,
      calleeName: "Bob",
      callType: "VIDEO",
      status: "RINGING",
      callerMuted: false,
      calleeMuted: false,
      callerVideoEnabled: true,
      calleeVideoEnabled: true,
      lastReaction: "",
      lastReactionSenderUid: "",
      lastReactionNonce: 0,
      durationSeconds: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob observes calls with exact Kotlin repository filter
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("calls")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Unfiltered list query is denied
  await assertFails(
    bobDb.collection("couples").doc(COUPLE_ID).collection("calls").get()
  );

  // Alice (caller) cannot accept her own ringing call
  await assertFails(
    callRefAlice.update({
      status: "CONNECTED",
      connectedAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Bob (callee) accepts the call
  const callRefBob = bobDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_1");
  await assertSucceeds(
    callRefBob.update({
      status: "CONNECTED",
      connectedAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Both partners can toggle mute/video and send floating heart reactions while connected
  await assertSucceeds(
    aliceDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_1").update({
      callerMuted: true,
      lastReaction: "❤️",
      lastReactionSenderUid: ALICE_UID,
      lastReactionNonce: 1,
      updatedAt: pastDate(2000),
    })
  );

  // Active call cannot be deleted mid-call
  await assertFails(callRefAlice.delete());

  // Outsider Charlie cannot read or tamper with the call
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_1").get()
  );
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_1").update({
      status: "ENDED",
      updatedAt: pastDate(1000),
    })
  );

  // Alice ends the call and posts a CALL summary message to chat
  const endBatch = aliceDb.batch();
  endBatch.update(callRefAlice, {
    status: "ENDED",
    durationSeconds: 125,
    endedAt: pastDate(1000),
    updatedAt: pastDate(1000),
  });
  endBatch.set(
    aliceDb.collection("couples").doc(COUPLE_ID).collection("messages").doc("msg_call_1"),
    {
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      type: "CALL",
      content: "Video call • 02:05",
      callId: "call_1",
      callType: "VIDEO",
      callStatus: "ENDED",
      callDurationSeconds: 125,
      reactions: "",
      readByPartner: false,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    }
  );
  await assertSucceeds(endBatch.commit());

  // Terminal ENDED call cannot be reopened
  await assertFails(
    callRefBob.update({
      status: "CONNECTED",
      updatedAt: pastDate(500),
    })
  );

  // Ended call can be removed from Call History by either partner
  await assertSucceeds(callRefBob.delete());
});

test("WebRTC SDP Offer/Answer & ICE Candidates: role-enforced signaling, filtered queries, outsider denied", async () => {
  await seedConnectedCouple();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const created = pastDate(9000);

  const callRefAlice = aliceDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1");
  const callRefBob = bobDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1");

  // Alice starts a video call
  await assertSucceeds(
    callRefAlice.set({
      memberUids: [ALICE_UID, BOB_UID],
      callerUid: ALICE_UID,
      callerName: "Alice",
      calleeUid: BOB_UID,
      calleeName: "Bob",
      callType: "VIDEO",
      status: "RINGING",
      callerMuted: false,
      calleeMuted: false,
      callerVideoEnabled: true,
      calleeVideoEnabled: true,
      lastReaction: "",
      lastReactionSenderUid: "",
      lastReactionNonce: 0,
      durationSeconds: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice publishes WebRTC SDP Offer
  await assertSucceeds(
    callRefAlice.update({
      offerSdp: "v=0\r\no=- 12345 2 IN IP4 127.0.0.1\r\ns=-\r\n",
      offerType: "OFFER",
      updatedAt: pastDate(7000),
    })
  );

  // Bob (callee) CANNOT overwrite caller's offerSdp
  await assertFails(
    callRefBob.update({
      offerSdp: "v=0\r\ntampered",
      offerType: "OFFER",
      updatedAt: pastDate(6500),
    })
  );

  // Alice (caller) CANNOT forge callee's answerSdp
  await assertFails(
    callRefAlice.update({
      answerSdp: "v=0\r\nforged",
      answerType: "ANSWER",
      updatedAt: pastDate(6400),
    })
  );

  // Bob accepts and publishes WebRTC SDP Answer
  await assertSucceeds(
    callRefBob.update({
      status: "CONNECTED",
      connectedAt: pastDate(6000),
      updatedAt: pastDate(6000),
    })
  );
  await assertSucceeds(
    callRefBob.update({
      answerSdp: "v=0\r\no=- 67890 2 IN IP4 127.0.0.1\r\ns=-\r\n",
      answerType: "ANSWER",
      updatedAt: pastDate(5500),
    })
  );

  // Both Alice and Bob publish ICE candidates
  await assertSucceeds(
    callRefAlice.collection("candidates").doc("cand_a1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:1 1 udp 2122260223 192.168.1.5 54321 typ host",
      createdAt: pastDate(5000),
    })
  );
  await assertSucceeds(
    callRefBob.collection("candidates").doc("cand_b1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: BOB_UID,
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:2 1 udp 2122260223 192.168.1.9 54322 typ host",
      createdAt: pastDate(4500),
    })
  );

  // Filtered candidate query succeeds; unfiltered query fails
  await assertSucceeds(
    bobDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1")
      .collection("candidates")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(
    bobDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1")
      .collection("candidates")
      .get()
  );

  // ICE candidates are immutable (update denied)
  await assertFails(
    callRefAlice.collection("candidates").doc("cand_a1").update({
      candidate: "modified",
    })
  );

  // Outsider Charlie cannot read or inject ICE candidates
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1")
      .collection("candidates").doc("cand_a1").get()
  );
  await assertFails(
    charlieDb.collection("couples").doc(COUPLE_ID).collection("calls").doc("call_rtc_1")
      .collection("candidates").doc("cand_hack").set({
        memberUids: [ALICE_UID, BOB_UID],
        senderUid: CHARLIE_UID,
        sdpMid: "0",
        sdpMLineIndex: 0,
        candidate: "candidate:99 1 udp 1 1.2.3.4 9999 typ host",
        createdAt: pastDate(4000),
      })
  );

  // End call -> further ICE candidates are rejected
  await assertSucceeds(
    callRefAlice.update({
      status: "ENDED",
      durationSeconds: 30,
      endedAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    callRefBob.collection("candidates").doc("cand_late").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: BOB_UID,
      sdpMid: "0",
      sdpMLineIndex: 0,
      candidate: "candidate:3 1 udp 1 192.168.1.9 54323 typ host",
      createdAt: pastDate(1000),
    })
  );
});


