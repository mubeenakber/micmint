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
const CHARLIE_UID = "charlie_uid_789";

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

test("Unauthenticated users cannot read or write any MicMint data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get());
  await assertFails(
    unauthDb.collection("sharedWallets").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").set({
      userId: ALICE_UID,
      amountMinor: 50000,
      currency: "PKR",
      fxRateToBase: 1.0,
      amountBaseMinor: 50000,
      merchant: "Chai Stop",
      category: "Dining",
      source: "VOICE",
      occurredAtMillis: Date.now(),
      needsReview: false,
      recurring: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User profile & personal expenses: owner CRUD works, cross-user & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Create user profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      defaultCurrency: "PKR",
      language: "EN",
      numberGrouping: "SOUTH_ASIAN",
      whisperMode: false,
      quoteNotificationsEnabled: true,
      budgetAlertsEnabled: true,
      streakDays: 1,
      completedGoals: ["first_log"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user profile read fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Create personal expense (mirrors Kotlin map without @DocumentId `id`)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").set({
      userId: ALICE_UID,
      amountMinor: 140000,
      currency: "PKR",
      fxRateToBase: 1.0,
      amountBaseMinor: 140000,
      merchant: "McDonald's",
      category: "Dining",
      note: "Burger and soda",
      source: "VOICE",
      rawText: "Spent 1400 at McDonald's",
      occurredAtMillis: Date.now(),
      needsReview: false,
      recurring: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").update({
      category: "Fast Food",
      needsReview: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_ghost").set({
      id: "exp_ghost",
      userId: ALICE_UID,
      amountMinor: 10000,
      currency: "PKR",
      fxRateToBase: 1.0,
      amountBaseMinor: 10000,
      merchant: "Careem",
      category: "Transport",
      source: "TEXT",
      occurredAtMillis: Date.now(),
      needsReview: false,
      recurring: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_future").set({
      userId: ALICE_UID,
      amountMinor: 10000,
      currency: "PKR",
      fxRateToBase: 1.0,
      amountBaseMinor: 10000,
      merchant: "Careem",
      category: "Transport",
      source: "TEXT",
      occurredAtMillis: Date.now(),
      needsReview: false,
      recurring: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user expense read/list fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("expenses").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").get());
});

test("Budgets and merchant rules enforce owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("b_dining").set({
      userId: ALICE_UID,
      category: "Dining",
      limitBaseMinor: 2000000,
      currency: "PKR",
      rollover: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("merchantRules").doc("r_mcd").set({
      userId: ALICE_UID,
      aliasNormalized: "mcd",
      canonicalMerchant: "McDonald's",
      category: "Dining",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("budgets").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("merchantRules").get());
});

test("Shared wallets, invites, member join, and shared expenses enforce member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice creates shared wallet + invite
  await assertSucceeds(
    aliceDb.collection("sharedWallets").doc("wallet_home").set({
      ownerId: ALICE_UID,
      name: "Home Household",
      inviteCode: "MINT42",
      currency: "PKR",
      monthlyBudgetMinor: 8000000,
      memberUids: [ALICE_UID],
      memberLabels: ["Alice"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("walletInvites").doc("MINT42").set({
      walletId: "wallet_home",
      walletName: "Home Household",
      ownerId: ALICE_UID,
      createdAt: now,
    })
  );

  // Invite list query is forbidden (cannot scrape invite codes)
  await assertFails(bobDb.collection("walletInvites").get());

  // Bob looks up invite by exact code
  await assertSucceeds(bobDb.collection("walletInvites").doc("MINT42").get());

  // Bob joins wallet atomically
  await assertSucceeds(
    bobDb.collection("sharedWallets").doc("wallet_home").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberLabels: ["Alice", "Bob"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Filtered member query succeeds for Bob; unfiltered fails
  await assertSucceeds(
    bobDb.collection("sharedWallets").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("sharedWallets").get());

  // Charlie (non-member) cannot read wallet
  await assertFails(charlieDb.collection("sharedWallets").doc("wallet_home").get());

  // Bob logs a shared expense
  await assertSucceeds(
    bobDb.collection("sharedWallets").doc("wallet_home").collection("expenses").doc("sexp_1").set({
      walletId: "wallet_home",
      memberUids: [ALICE_UID, BOB_UID],
      paidByUid: BOB_UID,
      paidByLabel: "Bob",
      amountMinor: 450000,
      currency: "PKR",
      merchant: "Dinner",
      category: "Dining",
      note: "Split dinner",
      splitType: "EQUAL",
      settled: false,
      occurredAtMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can mark shared expense settled; Charlie cannot read it
  await assertSucceeds(
    aliceDb.collection("sharedWallets").doc("wallet_home").collection("expenses").doc("sexp_1").update({
      settled: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    charlieDb.collection("sharedWallets").doc("wallet_home").collection("expenses").doc("sexp_1").get()
  );
});
