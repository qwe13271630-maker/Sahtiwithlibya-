const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_1";
const OWNER_EMAIL = "qwe13271630@gmail.com";
const USER_UID = "user_uid_2";
const OTHER_UID = "user_uid_3";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function ownerDb() {
  return testEnv.authenticatedContext(OWNER_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  }).firestore();
}

function spoofedOwnerDb() {
  return testEnv.authenticatedContext("attacker_uid", {
    email: OWNER_EMAIL,
    email_verified: false,
  }).firestore();
}

function userDb(uid = USER_UID) {
  return testEnv.authenticatedContext(uid, {
    email: `${uid}@example.com`,
    email_verified: true,
  }).firestore();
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("owner_notes").where("published", "==", true).get());
  await assertFails(unauth.collection("owner_notes").doc("note_1").set({
    authorId: OWNER_UID,
    title: "Test",
    body: "Body",
    category: "note",
    priority: "normal",
    pinned: false,
    published: true,
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(unauth.collection("users").doc(USER_UID).collection("saved_consultations").get());
});

test("Verified owner can create, update, pin, publish, and delete notes", async () => {
  const db = ownerDb();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    db.collection("owner_notes").doc("note_1").set({
      authorId: OWNER_UID,
      title: "مرحبا بكم في صحتي بالليبي",
      body: "هذه أول ملاحظة من صاحب التطبيق لجميع المستخدمين.",
      category: "announcement",
      priority: "important",
      pinned: true,
      published: true,
      attachmentUrl: "https://example.org/guide.pdf",
      attachmentLabel: "دليل السلامة",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt and authorId
  await assertSucceeds(
    db.collection("owner_notes").doc("note_1").update({
      title: "إعلان محدّث",
      pinned: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject changing authorId or createdAt
  await assertFails(
    db.collection("owner_notes").doc("note_1").update({
      authorId: USER_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    db.collection("owner_notes").doc("note_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field & future timestamp & non-https attachment
  await assertFails(
    db.collection("owner_notes").doc("note_bad_1").set({
      authorId: OWNER_UID,
      title: "Ghost",
      body: "Body",
      category: "note",
      priority: "normal",
      pinned: false,
      published: true,
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection("owner_notes").doc("note_bad_2").set({
      authorId: OWNER_UID,
      title: "HTTP link",
      body: "Body",
      category: "note",
      priority: "normal",
      pinned: false,
      published: true,
      attachmentUrl: "http://insecure.example/file.pdf",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection("owner_notes").doc("note_bad_3").set({
      authorId: OWNER_UID,
      title: "Future",
      body: "Body",
      category: "note",
      priority: "normal",
      pinned: false,
      published: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject extra `id` field matching @DocumentId rule
  await assertFails(
    db.collection("owner_notes").doc("note_bad_id").set({
      id: "note_bad_id",
      authorId: OWNER_UID,
      title: "Has id",
      body: "Body",
      category: "note",
      priority: "normal",
      pinned: false,
      published: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(db.collection("owner_notes").doc("note_1").delete());
});

test("Email spoofing and regular users cannot publish, edit, or delete owner notes", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("owner_notes").doc("pub_note").set({
      authorId: OWNER_UID,
      title: "Published note",
      body: "Visible to all signed-in users",
      category: "note",
      priority: "normal",
      pinned: false,
      published: true,
      createdAt: created,
      updatedAt: created,
    });
    await ctx.firestore().collection("owner_notes").doc("draft_note").set({
      authorId: OWNER_UID,
      title: "Draft note",
      body: "Owner only",
      category: "research",
      priority: "normal",
      pinned: false,
      published: false,
      createdAt: created,
      updatedAt: created,
    });
  });

  // Unverified owner email rejected
  await assertFails(
    spoofedOwnerDb().collection("owner_notes").doc("spoof_1").set({
      authorId: "attacker_uid",
      title: "Spoof",
      body: "Attack",
      category: "alert",
      priority: "urgent",
      pinned: true,
      published: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(spoofedOwnerDb().collection("owner_notes").doc("draft_note").get());

  // Regular user can list published notes with matching filter
  const user = userDb();
  await assertSucceeds(user.collection("owner_notes").where("published", "==", true).get());
  // Regular user CANNOT list unfiltered notes or read drafts
  await assertFails(user.collection("owner_notes").get());
  await assertFails(user.collection("owner_notes").doc("draft_note").get());
  // Regular user CANNOT write/update/delete owner notes
  await assertFails(
    user.collection("owner_notes").doc("pub_note").update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(user.collection("owner_notes").doc("pub_note").delete());

  // Owner CAN list all their own notes (including drafts)
  await assertSucceeds(ownerDb().collection("owner_notes").where("authorId", "==", OWNER_UID).get());
});

test("Saved consultations are strictly isolated per user", async () => {
  const created = new Date(Date.now() - 5000);
  const alice = userDb(USER_UID);
  const bob = userDb(OTHER_UID);

  await assertSucceeds(
    alice.collection("users").doc(USER_UID).collection("saved_consultations").doc("c_1").set({
      userId: USER_UID,
      title: "شرح الهيموغلوبين",
      kind: "lab",
      query: "Hemoglobin 10.2 g/dL",
      answer: "القيمة أقل من المعدل الطبيعي غالباً...",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(alice.collection("users").doc(USER_UID).collection("saved_consultations").get());
  await assertFails(bob.collection("users").doc(USER_UID).collection("saved_consultations").get());
  await assertFails(bob.collection("users").doc(USER_UID).collection("saved_consultations").doc("c_1").get());
  await assertFails(bob.collection("users").doc(USER_UID).collection("saved_consultations").doc("c_1").delete());

  await assertSucceeds(
    alice.collection("users").doc(USER_UID).collection("saved_consultations").doc("c_1").update({
      title: "نتيجة فقر الدم",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(alice.collection("users").doc(USER_UID).collection("saved_consultations").doc("c_1").delete());
});
