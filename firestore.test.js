const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const WORKSPACE_ID = "gvpl-main";
const ADMIN_UID = "admin_uid_001";
const STAFF_UID = "staff_uid_002";
const VIEWER_UID = "viewer_uid_003";
const OUTSIDER_UID = "outsider_uid_999";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: "boomku3@gmail.com",
    email_verified: true,
  });
}

function spoofedAdminContext() {
  return testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "boomku3@gmail.com",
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

async function seedMembers() {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).set({
      name: "Ghanshyam Valves Private Limited",
      companyCode: "GVPL",
      financialYear: "26-27",
      ownerUid: ADMIN_UID,
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      seeded: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).set({
      uid: STAFF_UID,
      empCode: "GVPL1012",
      displayName: "Jaydip QC",
      email: "jaydip@gevalves.in",
      role: "qc",
      department: "Quality",
      designation: "Sr. QC Engineer",
      active: true,
      permissions: { production: "RW", quality: "RWMDA" },
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(VIEWER_UID).set({
      uid: VIEWER_UID,
      empCode: "GVPL1099",
      displayName: "Audit Viewer",
      email: "audit@gevalves.in",
      role: "viewer",
      department: "Administration",
      designation: "Auditor",
      active: true,
      permissions: { dashboard: "R" },
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated user cannot read or write workspace collections", async () => {
  await seedMembers();
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("workspaces").doc(WORKSPACE_ID).get());
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs")
      .where("memberUids", "array-contains", ADMIN_UID).get()
  );
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_1").set({
      prcNo: "PRC/26-27/1",
      prcDate: "12-12-2026",
      targetDate: "20-12-2026",
      customerName: "SELF",
      productName: "25MM GATE VALVE",
      valveCategory: "FORGED",
      currentStage: "Cutting",
      status: "PLANNING",
      memberUids: [ADMIN_UID],
      createdBy: ADMIN_UID,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing with email_verified=false is denied admin access", async () => {
  const db = spoofedAdminContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).set({
      name: "Spoofed",
      companyCode: "GVPL",
      financialYear: "26-27",
      ownerUid: OUTSIDER_UID,
      memberUids: [OUTSIDER_UID],
      seeded: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Self-registration only allows pending inactive member role; rejects role escalation", async () => {
  await seedMembers();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Allowed: pending + inactive self-request
  await assertSucceeds(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(OUTSIDER_UID).set({
      uid: OUTSIDER_UID,
      displayName: "New Staff",
      email: "newstaff@gevalves.in",
      role: "pending",
      active: false,
      memberUids: [OUTSIDER_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Denied: self-assigning admin or active staff
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc("fake_self").set({
      uid: "fake_self",
      displayName: "Hacker",
      email: "hack@example.com",
      role: "admin",
      active: true,
      memberUids: [OUTSIDER_UID],
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Bootstrapped admin can create workspace, PRC, QC, Dispatch and query via memberUids", async () => {
  const db = adminContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).set({
      name: "Ghanshyam Valves Private Limited",
      companyCode: "GVPL",
      financialYear: "26-27",
      ownerUid: ADMIN_UID,
      memberUids: [ADMIN_UID],
      seeded: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create PRC matching Kotlin write map (no 'id' field)
  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_16").set({
      prcNo: "PRC/26-27/16",
      prcDate: "11-12-2026",
      targetDate: "25-12-2026",
      customerName: "HAWA ENGINEERS LTD.",
      productName: "15MM RB GATE VALVE 800# A-105 SOCKET WELD",
      valveCategory: "FORGED",
      mfgRoute: "FORGED_VALVE",
      batchNo: "C9002",
      qty: 102,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: "Cutting",
      pendingQcQty: 0,
      stageStockQty: 10,
      status: "IN_PROGRESS",
      orderValue: 185000,
      memberUids: [ADMIN_UID],
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_16").update({
      currentStage: "Forging",
      completedQty: 50,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Active admin can list workspace PRCs directly
  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").get()
  );

  // Outsider still cannot list workspace PRCs
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").get()
  );
});

test("Shadow/ghost field, @DocumentId 'id' key, and future timestamps are rejected", async () => {
  await seedMembers();
  const db = adminContext().firestore();
  const now = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 60000);

  // Ghost field rejected
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_ghost").set({
      itemType: "FINISH_GOODS",
      itemName: "25MM GLOBE VALVE",
      uom: "NOS",
      ghostField: true,
      memberUids: [ADMIN_UID],
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Explicit 'id' field rejected
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_id").set({
      id: "item_id",
      itemType: "FINISH_GOODS",
      itemName: "25MM GLOBE VALVE",
      uom: "NOS",
      memberUids: [ADMIN_UID],
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp rejected
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_future").set({
      itemType: "FINISH_GOODS",
      itemName: "25MM GLOBE VALVE",
      uom: "NOS",
      memberUids: [ADMIN_UID],
      createdBy: ADMIN_UID,
      createdAt: future,
      updatedAt: future,
    })
  );
});

test("Role enforcement: QC staff can log QC tests; Viewer can read but cannot write; Outsider is denied", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("qc_1").set({
      reportNo: "QC/26-27/101",
      inspectionDate: "12-12-2026",
      prcNo: "PRC/26-27/6",
      batchNo: "C9002",
      heatNo: "HT-A105-99",
      productName: "15MM RB GATE VALVE 800# A-105",
      customerName: "HAWA ENGINEERS LTD.",
      testCategory: "HYDRO_PNEUMATIC",
      testMethod: "HYDROSTATIC_SHELL",
      standardSpec: "API 598",
      shellPressureBar: 207,
      seatPressureBar: 152,
      pneumaticPressureBar: 6,
      holdTimeSec: 60,
      inspectedQty: 102,
      acceptedQty: 100,
      rejectedQty: 2,
      inspectorName: "Jaydip",
      result: "PASS",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read shared QC record
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records")
      .where("memberUids", "array-contains", VIEWER_UID).get()
  );

  // Viewer cannot create QC record
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("qc_viewer").set({
      reportNo: "QC/26-27/102",
      inspectionDate: "12-12-2026",
      prcNo: "PRC/26-27/6",
      productName: "15MM RB GATE VALVE",
      testCategory: "NDT",
      testMethod: "MPI",
      result: "PASS",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Outsider cannot read or write QC record
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("qc_1").get()
  );

  // Staff cannot delete (admin-only delete)
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("qc_1").delete()
  );
});

test("Admin lists all pending approval requests; active members update presence & chat; pending users blocked from chat", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const pendingDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Pending user submits access request (only their own UID in memberUids)
  await assertSucceeds(
    pendingDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(OUTSIDER_UID).set({
      uid: OUTSIDER_UID,
      displayName: "Rathod Darsan",
      email: "darsanrathod330@gmail.com",
      role: "pending",
      active: false,
      online: true,
      lastSeenText: "19:30",
      memberUids: [OUTSIDER_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin can immediately list ALL members including the pending user!
  const allMembersSnap = await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").get()
  );
  if (allMembersSnap.size < 3) {
    throw new Error(`Expected admin to see pending member, got ${allMembersSnap.size}`);
  }

  // Staff can update ONLY their own online presence, never escalate role
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      online: true,
      lastSeenText: "19:31",
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      role: "admin",
      updatedAt: now,
    })
  );

  // Active staff can send and read team messages
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_messages").doc("msg_1").set({
      senderUid: STAFF_UID,
      senderName: "Jaydip QC",
      senderEmail: "jaydip@gevalves.in",
      senderRole: "qc",
      recipientUid: "ALL",
      recipientName: "All Staff",
      channel: "GENERAL",
      messageText: "Hydro test passed for PRC/26-27/16",
      sentTimeText: "19:31",
      priority: "NORMAL",
      memberUids: [ADMIN_UID, STAFF_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_messages").get()
  );

  // Pending user cannot read or send team messages until approved
  await assertFails(
    pendingDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_messages").get()
  );
  await assertFails(
    pendingDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_messages").doc("msg_bad").set({
      senderUid: OUTSIDER_UID,
      senderName: "Rathod Darsan",
      senderEmail: "darsanrathod330@gmail.com",
      recipientUid: "ALL",
      channel: "GENERAL",
      messageText: "Hello",
      sentTimeText: "19:32",
      priority: "NORMAL",
      memberUids: [OUTSIDER_UID],
      createdBy: OUTSIDER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Configuration module: Admin saves extended CompanyInfo delivery fields; Staff updates structured Tax Class & Currency; Viewer denied write", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1500);

  // Admin creates CompanyInfo with new delivery location fields and optional phone/gstin/panNo
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("company_info").doc("main").set({
      companyName: "Ghanshyam Valves Private Limited",
      slogan: "GVPL",
      contactPerson: "Mr. Hiren Korat",
      email: "sales@gevalves.in",
      phone: "",
      country: "India",
      state: "Gujarat",
      city: "Padavala - Rajkot",
      pincode: "360024",
      address: "Survey No. 707, Plot No. 1, Opp Captain Tractors, Padavala, Shapar",
      deliveryCountry: "India",
      deliveryState: "Gujarat",
      deliveryCity: "Padavala - Rajkot",
      deliveryPincode: "360024",
      deliveryAddress: "Survey No. 707, Plot No. 1, Veraval Main Road",
      gstin: "",
      panNo: "",
      financialYear: "26-27",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff creates structured Tax Class record with new fields
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("cfg_tcls_test").set({
      masterType: "TAX_CLASS",
      code: "PUR_LOCAL_GST",
      name: "GST Local Purchase",
      status: "ACTIVE",
      flagA: true,
      entryType: "Purchase",
      ledgerName: "Purchase Account GST",
      taxNames: "CGST, SGST, TDS",
      expenseNames: "ROUNDED OFF",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff batch-updates Currency Master rate with symbol field
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("cfg_cur_usd").set({
      masterType: "CURRENCY",
      code: "USD",
      name: "United States Dollar",
      symbol: "$",
      status: "ACTIVE",
      numericA: 84.5,
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read config masters but cannot write
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").get()
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("cfg_viewer_bad").set({
      masterType: "HSN",
      code: "84818030",
      name: "Valves",
      status: "ACTIVE",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Account Master: Staff creates Customer/Lead/Vendor with Sales Executive, GST Details, Extra Contacts & Vendor Processes; Lead converts to Customer; Viewer denied write", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1500);

  // Create New Lead with Sales Executive and extra contact
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").doc("party_lead_1").set({
      partyType: "LEAD",
      partyCode: "LEAD-01",
      companyName: "APEX INDUSTRIAL VALVES",
      salesExecutive: "Kishan Bhai",
      contactPerson: "Mr. Rohan Patel",
      designation: "Purchase Head",
      mobile: "9898011223",
      whatsapp: "9898011223",
      email: "rohan@apexvalves.in",
      gstin: "24AAACA1234F1Z5",
      pan: "AAACA1234F",
      creditDays: 30,
      registrationType: "Registered",
      currency: "INR",
      distanceKm: 42.5,
      country: "India",
      state: "Gujarat",
      city: "Rajkot",
      pincode: "360024",
      address: "Shapar Veraval GIDC, Rajkot",
      extraContacts: "Meera Shah|Accounts|9898011224|accounts@apexvalves.in",
      gstDetails: "24AAACA1234F2Z4|Gujarat|Ahmedabad|382445|Vatva GIDC Unit 2",
      vendorProcesses: "",
      active: true,
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Convert Lead -> Customer
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").doc("party_lead_1").update({
      partyType: "CUSTOMER",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Create Vendor with jobwork processes
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").doc("party_vnd_1").set({
      partyType: "VENDOR",
      partyCode: "VND-01",
      companyName: "RADHARAMAN INDUTRIES",
      salesExecutive: "Mr. Hiren Korat",
      contactPerson: "NARENDRABHAI",
      mobile: "9722260041",
      currency: "INR",
      registrationType: "Registered",
      country: "India",
      state: "Gujarat",
      city: "Rajkot",
      pincode: "360024",
      address: "SURVEY NO.- 59/1, PLOT NO.- 6, VERAVAL - SHAPAR-360024",
      vendorProcesses: "Forging|42.0\nCutting|18.0",
      active: true,
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read parties, cannot write or delete
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").get()
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").doc("party_bad").set({
      partyType: "SUPPLIER",
      companyName: "Unauthorized Supplier",
      currency: "INR",
      active: true,
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("parties").doc("party_vnd_1").delete()
  );
});


