const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_ultron_01";
const BOB_UID = "bob_ultron_02";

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

test("Unauthenticated user cannot read or write any Ultron collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/command_logs`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/command_logs`).doc("log_1").set({
      userId: ALICE_UID,
      role: "USER",
      mode: "NEURAL_CORE",
      content: "Test",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/cerebro_nodes`).get());
});

test("Owner can create, list, update, and delete command_logs; cross-user and ghost-field writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const logRef = aliceDb.collection(`users/${ALICE_UID}/command_logs`).doc("log_1");
  await assertSucceeds(
    logRef.set({
      userId: ALICE_UID,
      role: "USER",
      mode: "NEURAL_CORE",
      content: "Run perimeter diagnostics",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/command_logs`).get());

  await assertSucceeds(
    logRef.update({
      content: "Run full perimeter diagnostics",
      mode: "RECON_SCAN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field & @DocumentId 'id' injection
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/command_logs`).doc("log_2").set({
      id: "log_2",
      userId: ALICE_UID,
      role: "USER",
      mode: "NEURAL_CORE",
      content: "Ghost",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    logRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection(`users/${ALICE_UID}/command_logs`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/command_logs`).doc("log_1").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/command_logs`).doc("log_1").delete());

  await assertSucceeds(logRef.delete());
});

test("Owner can manage workspace_presets, cerebro_nodes, and drone_dossiers", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const presetRef = aliceDb.collection(`users/${ALICE_UID}/workspace_presets`).doc("preset_1");
  await assertSucceeds(
    presetRef.set({
      userId: ALICE_UID,
      name: "Night Ops",
      accentHex: "#FF1F43",
      sfxPreset: "CORE_PULSE",
      focusMinutes: 25,
      quickUrls: ["https://github.com"],
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    presetRef.update({
      active: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Out-of-bounds focusMinutes must fail
  await assertFails(
    presetRef.update({
      focusMinutes: 999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const nodeRef = aliceDb.collection(`users/${ALICE_UID}/cerebro_nodes`).doc("node_1");
  await assertSucceeds(
    nodeRef.set({
      userId: ALICE_UID,
      title: "Zero-Trust Architecture",
      content: "Enforce per-user Firestore rules.",
      tags: ["security", "cloud"],
      importance: 9,
      linkedNodeIds: [],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    nodeRef.update({
      linkedNodeIds: ["node_2"],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    nodeRef.update({
      importance: 15,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const dossierRef = aliceDb.collection(`users/${ALICE_UID}/drone_dossiers`).doc("dossier_1");
  await assertSucceeds(
    dossierRef.set({
      userId: ALICE_UID,
      targetQuery: "Edge AI Inference",
      reconSummary: "Low-latency local and cloud hybrid models.",
      economicSummary: "Reduces API overhead by 40%.",
      architectureSummary: "App Check + Gemini Flash Lite fallback.",
      executiveVerdict: "Proceed with phased rollout.",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot read Alice's presets, nodes, or dossiers
  await assertFails(bobDb.collection(`users/${ALICE_UID}/workspace_presets`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/cerebro_nodes`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/drone_dossiers`).get());
});
