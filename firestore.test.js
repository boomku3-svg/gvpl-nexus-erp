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
      driveRelayUrl: "https://script.google.com/macros/s/AKfycbTestRelay123/exec",
      driveRelaySecret: "gvpl-secret-token-01",
      driveRelayOwnerEmail: "boomku3@gmail.com",
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin cannot save an arbitrary untrusted HTTP/non-Apps-Script Drive Relay URL
  await assertFails(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("company_info").doc("main").update({
      driveRelayUrl: "https://evil.example.com/relay",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Staff cannot overwrite CompanyInfo or its Drive Relay secret
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("company_info").doc("main").update({
      driveRelaySecret: "tampered",
      updatedAt: new Date(Date.now() - 900),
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

test("Item Master 11-module writes (Finish Goods Enquiry + imageThumb, Product Group BOM, Category, Machine, Gauge, Material Grade, Scrap Group)", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Finish Goods (New Enquiry) with customerName and compressed imageThumb
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("fg_enq_1").set({
      itemType: "FINISH_GOODS",
      itemCode: "GV-15-SW",
      itemName: '1/2" x 800# Gate Valve A182 Gr. F304 / SS304 Trim Part SW Ends',
      category: "GATE VALVE",
      groupName: "15MM RB GATE VALVE 800# A-105 SOCKET WELD",
      materialGrade: "ASTM A 182 Gr. F-304/L",
      customerName: "HAWA ENGINEERS LTD.",
      enquiryStatus: "NEW_ENQUIRY",
      uom: "NOS",
      hsnCode: "84818030",
      gstPercent: 18,
      price: 1250,
      weightKg: 2.4,
      minStockQty: 10,
      stockQty: 25,
      wipQty: 0,
      demandQty: 0,
      poQty: 0,
      pendingQcQty: 0,
      mfgStatus: "Regular",
      makeBrand: "",
      packingType: "Box",
      imageThumb: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAA==",
      bomSummary: "",
      remark: "IBR certified",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update enquiryStatus to EXISTING and update imageThumb
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("fg_enq_1").update({
      enquiryStatus: "EXISTING",
      imageThumb: "",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Oversize imageThumb (>85,000 chars) must be rejected
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("fg_oversize").set({
      itemType: "FINISH_GOODS",
      itemName: "Oversize Thumbnail Valve",
      uom: "NOS",
      imageThumb: "a".repeat(86000),
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Product Group BOM kit
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("pg_bom_1").set({
      itemType: "PRODUCT_GROUP",
      itemName: "15MM RB GATE VALVE 800# A-105 SOCKET WELD",
      uom: "SET",
      bomSummary: "15MM BODY 800# A-105 :: 1\n15/20MM BONNET 800# A-105 :: 1\n15/20MM GGC HEX BOLT :: 4",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Item Category, Machine, Gauge, Material Grade, Scrap Group in config_masters
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("cat_fg").set({
      masterType: "ITEM_CATEGORY",
      code: "FG",
      name: "Finish Goods",
      parentGroup: "NA",
      flagA: false,
      flagB: false,
      effectIn: "No",
      details: "Root finished valve category",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("mach_cnc1").set({
      masterType: "MACHINE",
      code: "CNC1",
      name: "CNC1",
      subtitle: "Jyoti CNC",
      refCode: "SN-9012",
      entryType: "2024-04-01",
      category: "Machineries",
      symbol: "NOS",
      ledgerName: "84581100",
      numericA: 18,
      numericB: 1850000,
      flagA: true,
      expenseNames: "Ruff Machining, Finish Machining",
      details: "2-axis CNC turning center",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer cannot create items
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("viewer_item").set({
      itemType: "RAW_MATERIAL",
      itemName: "Unauthorized Bar",
      uom: "KGS",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User Master 6 sub-modules: Employees, 97-key General+Report Permissions sync to Members, HR Config Masters & Admin-only enforcement", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // Build realistic 97-key granular General + Report permission map
  const granularPerms = {
    "Configuration": "RWMD",
    "Account Master": "RWMD",
    "Item Master": "RWMD",
    "User Master": "R",
    "Purchase": "RWMD",
    "Store": "RWM",
    "Production": "RWMD",
    "Quality & NDT": "RWMD",
    "Packing & Dispatch": "RWM",
    "gen:configuration:company_info": "R",
    "gen:item_master:products": "RWMD",
    "gen:maintenance:machine_breakdown": "RWMDA",
    "gen:sales:sales_quotation": "RWMDA",
    "gen:npd:sales_enquiry": "RWMDA",
    "rpt:purchase:enquiry_register": "R",
    "rpt:production:oee_register": "R",
    "rpt:quality:cost_of_poor_quality": "R",
    "rpt:sales:order_monitoring": "R",
  };
  for (let i = 1; i <= 80; i++) {
    granularPerms[`gen:mod:page_${i}`] = "RWMD";
  }

  // 1. Admin creates Employee with full GVPL onboarding fields + 97+ permission keys
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("employees").doc("emp_gvpl1012").set({
      empCode: "GVPL1012",
      name: "Jaydip",
      category: "Office Staff",
      department: "Administration",
      designation: "Sr. QC Engineer",
      shift: "Day Shift",
      phone: "7359306677",
      emergencyContact: "9327907910",
      email: "jaydip@gevalves.in",
      joiningDate: "2026-12-13",
      gender: "Male",
      address: "Padavala, Rajkot, Gujarat",
      active: true,
      linkedUid: STAFF_UID,
      role: "qc",
      permissions: granularPerms,
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Admin syncs exact 97-key permissions to linked Google Sign-In Workspace Member
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      empCode: "GVPL1012",
      department: "Administration",
      designation: "Sr. QC Engineer",
      permissions: granularPerms,
      updatedAt: now,
    })
  );

  // 3. Admin toggles Employee Inactive -> Active
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("employees").doc("emp_gvpl1012").update({
      active: false,
      updatedAt: now,
    })
  );

  // 4. HR Config Masters: USER_CATEGORY, DEPARTMENT, DESIGNATION, SHIFT
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("usr_cat_worker").set({
      masterType: "USER_CATEGORY",
      code: "UC-02",
      name: "Worker",
      flagA: true,
      status: "ACTIVE",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("usr_dept_admin").set({
      masterType: "DEPARTMENT",
      code: "DEPT-01",
      name: "Administration",
      details: "Core plant administration",
      status: "ACTIVE",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("usr_desig_qc").set({
      masterType: "DESIGNATION",
      code: "DES-12",
      name: "Sr. QC Engineer",
      details: "API 598 / NDT Level II",
      status: "ACTIVE",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("usr_shift_day").set({
      masterType: "SHIFT",
      code: "SHF-01",
      name: "Day Shift",
      entryType: "08:00",
      calcType: "20:00",
      calcOn: "13:00",
      amountEffect: "14:00",
      numericA: 720,
      numericB: 60,
      numericC: 660,
      subtitle: "12:00",
      ledgerName: "01:00",
      refCode: "11:00",
      status: "ACTIVE",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Non-admin Staff CANNOT create/modify Employees or edit permissions
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("employees").doc("emp_unauth").set({
      empCode: "GVPL9999",
      name: "Rogue Employee",
      department: "Administration",
      designation: "Operator",
      active: true,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      permissions: { "User Master": "RWMDA", "gen:user_master:user_permission": "RWMDA" },
      updatedAt: now,
    })
  );
});

test("Purchase 3-stage workflow: Indent (PENDING->CLOSED/COMPLETED), RFQ Quotation Desk, and multi-item PO with TCS/TDS/Terms", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Purchase Indent creation and closing
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("ind_1").set({
      docType: "INDENT",
      docNo: "IND/26-27/1",
      docDate: "13-12-2026",
      deliveryDate: "20-12-2026",
      itemName: "25MM GLOBE PLUG 800# CA-15",
      uom: "NOS",
      orderQty: 50,
      receiveQty: 0,
      pendingQty: 50,
      status: "PENDING",
      remark: "Urgent assembly batch",
      createdByName: "Jaydip QC",
      updatedByName: "Jaydip QC",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("ind_1").update({
      status: "CLOSED",
      updatedByName: "Jaydip QC",
      updatedAt: now,
    })
  );

  // 2. Purchase RFQ (Purchase Desk) with Quotation fields
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("rfq_1").set({
      docType: "RFQ",
      docNo: "ENQ/26-27/1",
      docDate: "13-12-2026",
      deliveryDate: "22-12-2026",
      partyName: "NEON TECHNOCAST PVT.LTD.",
      gstin: "24AAHCN5185D1ZI",
      indentRefNo: "IND/26-27/1",
      itemName: "25MM GLOBE PLUG 800# CA-15",
      uom: "NOS",
      orderQty: 50,
      rate: 20,
      moq: 50,
      leadTimeDays: 10,
      quotNo: "Q-NEON-442",
      quotDate: "13-12-2026",
      feasible: "YES",
      quotRemark: "Ex-works Shapar",
      termsText: "Delivery within 10 days. MTC required.",
      status: "QUOTATION_RECEIVED",
      lineItemsText: JSON.stringify([{ itemType: "RAW_MATERIAL", itemName: "25MM GLOBE PLUG 800# CA-15", uom: "NOS", qty: 50, rate: 20, gstPercent: 18 }]),
      remark: "ge198",
      createdByName: "Jaydip QC",
      updatedByName: "Jaydip QC",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Multi-item Purchase Order (PO/26-27/5) with Delivery Address, TCS/TDS & Terms
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("po_5").set({
      docType: "PO",
      docNo: "PO/26-27/5",
      docDate: "11-12-2026",
      deliveryDate: "20-12-2026",
      partyName: "NEON TECHNOCAST PVT.LTD.",
      gstin: "24AAHCN5185D1ZI",
      refNo: "REF-198",
      refDate: "11-12-2026",
      indentRefNo: "ENQ/26-27/1",
      deliveryAddress: "Survey No. 707, Plot No.1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat.-360024",
      deliveryPincode: "360024",
      itemName: "25MM GLOBE PLUG 800# CA-15 (+1 more)",
      uom: "NOS",
      orderQty: 300,
      receiveQty: 0,
      pendingQty: 300,
      rate: 20,
      discount: 0,
      cgstPercent: 9,
      sgstPercent: 9,
      igstPercent: 0,
      tcsPercent: 0,
      tcsAmount: 0,
      tdsPercent: 0,
      tdsAmount: 0,
      roundOff: 0,
      subTotal: 7250,
      netAmount: 8555,
      termsText: "1. Supply with chemical & mechanical MTC.\n2. Subject to Rajkot jurisdiction.",
      status: "PENDING",
      lineItemsText: JSON.stringify([
        { itemName: "25MM GLOBE PLUG 800# CA-15", hsnCode: "73259910", materialGrade: "ASTM A 217 GR. CA-15", uom: "NOS", qty: 50, receiveQty: 0, rate: 20, discountPercent: 0, gstPercent: 18, remark: "ge198" },
        { itemName: "25MM GLOBE PLUG 800# CF8", hsnCode: "73259910", materialGrade: "ASTM A 351 GR. CF8", uom: "NOS", qty: 250, receiveQty: 0, rate: 25, discountPercent: 0, gstPercent: 18, remark: "ge198" },
      ]),
      remark: "ge198",
      createdByName: "GVPL",
      updatedByName: "GVPL",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Viewer cannot write Purchase Orders
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("po_bad").set({
      docType: "PO",
      docNo: "PO/26-27/99",
      docDate: "13-12-2026",
      itemName: "Unauthorized Valve",
      status: "PENDING",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Store 11-module workflow: GRN with chInvDate/UOM, RM/Tool Issue returnQty, Inspection OK/Rej, Multi-item Out Challan, and viewer denial", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Store Location
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("loc_rm_a1").set({
      txnType: "STORE_LOCATION",
      docNo: "LOC/RM-A1",
      txnDate: "13-12-2026",
      itemName: "Raw Material",
      location: "Raw Material Area",
      rack: "RM A-1",
      finalStore: false,
      status: "ACTIVE",
      remark: "Heat-traceable bar & casting rack",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Enriched GRN linked to PO
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("grn_8").set({
      txnType: "GRN",
      docNo: "GI/26-27/8",
      txnDate: "11-12-2026",
      grnType: "Purchase",
      partyName: "NEON TECHNOCAST PVT.LTD.",
      poNo: "PO/26-27/7",
      challanInvNo: "313",
      challanInvDate: "11-12-2026",
      itemName: "25MM GLOBE PLUG 800# CF8M",
      itemCategory: "RAW_MATERIAL",
      uom: "NOS",
      location: "Raw Material Area",
      rack: "RM A-1",
      heatBatchNo: "CL002",
      qty: 500,
      price: 25,
      status: "COMPLETED",
      lineItemsText: JSON.stringify([{ itemName: "25MM GLOBE PLUG 800# CF8M", poNo: "PO/26-27/7", qty: 500, price: 25, heatBatchNo: "CL002", location: "RM A-1" }]),
      remark: "MTC verified",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. RM Issue + return update
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("isu_79").set({
      txnType: "RM_ISSUE",
      docNo: "ISU/00079",
      txnDate: "13-12-2026",
      prcNo: "PRC/26-27/16",
      itemName: "25MM GLOBE PLUG 800# CF8M",
      uom: "NOS",
      location: "Raw Material Area",
      rack: "RM A-1",
      heatBatchNo: "CL002",
      qty: 120,
      returnQty: 0,
      returnable: true,
      issuedTo: "Kishan Bhai",
      status: "PENDING_RETURN",
      remark: "Batch issue for PRC/26-27/16",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("isu_79").update({
      returnQty: 20,
      status: "COMPLETED",
      updatedAt: now,
    })
  );

  // 4. Store Inspection (Pending -> Completed with OK/Rejected/Missed/Scrap qty)
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("insp_72").set({
      txnType: "INSPECTION",
      docNo: "ISU/00072",
      txnDate: "13-12-2026",
      itemName: "25MM GLOBE PLUG 800# CF8M",
      heatBatchNo: "CE002",
      location: "Raw Material Area",
      rack: "RM A-1",
      qty: 1560,
      acceptedQty: 1540,
      rejectedQty: 10,
      missedQty: 5,
      scrapQty: 5,
      status: "COMPLETED",
      remark: "20 pcs surface porosity / scrap / missed",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Multi-item Out Challan + Return settlement date
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("och_1").set({
      txnType: "OUT_CHALLAN",
      docNo: "OCH/26-27/1",
      txnDate: "13-12-2026",
      partyName: "RADHARAMAN INDUSTRIES",
      itemName: "15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)",
      uom: "NOS",
      qty: 200,
      returnable: true,
      lineItemsText: JSON.stringify([{ itemName: "15/20/25MM GLOBE YOKE BUSH 800# EN1A (25 X 18MM)", qty: 200, returnable: true, remark: "Jobwork turning" }]),
      status: "PENDING_RETURN",
      remark: "Returnable jobwork challan",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("och_1").update({
      returnQty: 200,
      returnedDate: "15-12-2026",
      status: "COMPLETED",
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("och_1").update({
      missedQty: -2,
      updatedAt: now,
    })
  );

  // 6. Viewer cannot write store_transactions
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("grn_unauth").set({
      txnType: "GRN",
      docNo: "GI/26-27/999",
      txnDate: "13-12-2026",
      itemName: "Unauthorized Item",
      status: "PENDING",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Production 8-module workflow: Reason Master, Process Master, SOP Desk PRC, QR Log with Rejection Reason, and GST Sec 143 Outsource Challan", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Reason Master (Rejection & Non-Feasibility) + Process Master in config_masters
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("rsn_rj_001").set({
      masterType: "REJECTION_REASON",
      code: "RJ - 001",
      name: "U/S",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("rsn_nf_001").set({
      masterType: "NON_FEASIBILITY_REASON",
      code: "NF-001",
      name: "Manufacturing facility not available.",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("proc_forging").set({
      masterType: "PROCESS_STAGE",
      code: "PRC-02",
      name: "Forging",
      category: "Forging",
      flagA: true,
      subtitle: "Drop forging process",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. SOP Desk PRC with soDate, prcType, remark
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_5").set({
      prcNo: "PRC/26-27/5",
      prcDate: "23-06-2026",
      targetDate: "23-06-2026",
      customerName: "SELF",
      soNo: "",
      soDate: "",
      custPoNo: "",
      productName: "25MM BONNET 800# A-105",
      valveCategory: "FORGED",
      mfgRoute: "REGULAR",
      prcType: "REGULAR",
      batchNo: "CE001",
      heatNo: "HT-A105-05",
      qty: 600,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: "Forging",
      pendingQcQty: 0,
      stageStockQty: 600,
      status: "IN_PROGRESS",
      revisionNo: "R0",
      instruction: "Standard forging tolerance",
      remark: "For assembly batch",
      orderValue: 47625,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Process Log (QR Workbench) with rejection reasonCode, reasonText, shiftName
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("process_logs").doc("log_qr_1").set({
      prcId: "prc_5",
      prcNo: "PRC/26-27/5",
      productName: "25MM BONNET 800# A-105",
      batchNo: "CE001",
      stageName: "Forging",
      processFrom: "Cutting",
      nextStage: "Shot Blasting",
      actionType: "LOG",
      logDate: "23-07-2026",
      acceptedQty: 595,
      rejectedQty: 5,
      pendingQty: 0,
      operatorName: "Kishan Bhai",
      machineName: "CNC1",
      shiftName: "Day Shift",
      reasonCode: "RJ - 005",
      reasonText: "Crack",
      remark: "5 pcs cracked during forging",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. GST Sec 143 Outsource Job Work Challan (VC/26-27/4) with HSN, Grade, Next Process & Scrap Wt
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("outsource_challans").doc("vc_4").set({
      challanNo: "VC/26-27/4",
      challanDate: "23-07-2026",
      deliveryDate: "28-07-2026",
      vendorName: "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
      prcNo: "PRC/26-27/5",
      productName: "25MM BONNET 800# A-105",
      processName: "Forging",
      batchNo: "CE001",
      hsnCode: "73261990",
      materialGrade: "ASTM A 105",
      descriptionOfGoods: "Forged Artical",
      challanQty: 600,
      okQty: 600,
      rejQty: 0,
      wpReturnQty: 0,
      pendingQty: 0,
      rate: 0,
      approxRate: 0,
      materialWeight: 0.996,
      materialPrice: 0,
      preProcessCost: 0,
      materialValue: 47625,
      nextProcess: "Shot Blasting",
      nextProcessQty: 600,
      netWeightBefore: 597.6,
      scrapWeight: 0,
      processLost: 0,
      netWeightAfter: 597.6,
      transportName: "CHAUDHARY PARCEL",
      vehicleNo: "GJ03AB1234",
      status: "COMPLETED",
      remark: "Jobwork completed",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Viewer cannot write outsource_challans or process_logs
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("outsource_challans").doc("vc_bad").set({
      challanNo: "VC/26-27/999",
      challanDate: "13-12-2026",
      vendorName: "Unauthorized Vendor",
      prcNo: "PRC/26-27/5",
      productName: "25MM BONNET",
      processName: "Forging",
      status: "PENDING",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("AI Config: Admin can write shared workspace key & legacy flags; Active member can read; Staff & Outsider denied writes", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").set({
      sharedApiKey: "AIzaSyExampleWorkspaceSharedKeyValue001",
      defaultModel: "gemini-2.5-flash",
      workspaceKeyEnabled: true,
      aiAgentEnabled: true,
      legacyFeatureFlags: {
        legacyAllYearsUnfiltered: false,
        legacySubstringMrpMatch: false,
        legacyAdminDeleteBypass: false,
        legacyStaticAiMode: false,
      },
      updatedByName: "System Admin",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin can update existing ai_config/main (e.g., changing key/model)
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").update({
      sharedApiKey: "AIzaSyUpdatedWorkspaceKey002",
      defaultModel: "gemini-3.1-flash-lite",
      workspaceKeyEnabled: false,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Admin can repair a legacy ai_config/main document that lacked createdBy/createdAt
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").set({
      sharedApiKey: "",
      defaultModel: "gemini-2.5-flash",
      workspaceKeyEnabled: false,
      aiAgentEnabled: true,
      memberUids: members,
    });
  });
  // Admin writes secret key to admin_key vault and public defaults to ai_config/main
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("admin_key").set({
      sharedApiKey: "AIzaSyRepairedWorkspaceKey003",
      updatedByName: "System Admin",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").set({
      sharedApiKey: "",
      defaultModel: "gemini-3.1-flash-lite",
      workspaceKeyEnabled: true,
      aiAgentEnabled: true,
      legacyFeatureFlags: {
        legacyAllYearsUnfiltered: false,
        legacySubstringMrpMatch: false,
        legacyAdminDeleteBypass: false,
        legacyStaticAiMode: false,
      },
      updatedByName: "System Admin",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Active staff can read ai_config/main (without raw key) but cannot read admin_key vault
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").get()
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("admin_key").get()
  );

  // Non-admin staff cannot overwrite ai_config/main
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").update({
      sharedApiKey: "AIzaSyTamperedKey",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Outsider cannot read ai_config/main
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").get()
  );
});

test("Item Master Quick-Add Cloud Masters (UOM, MFG_STATUS, PACKING_TYPE) and Multi-Group + Direct BOM Finish Goods", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // Dynamic cloud quick-add config masters
  for (const [id, masterType, name] of [
    ["cfg_uom_inch", "UOM", "INCH"],
    ["cfg_mfg_export", "MFG_STATUS", "Export Priority"],
    ["cfg_pkg_seaworthy", "PACKING_TYPE", "Seaworthy Crate"],
  ]) {
    await assertSucceeds(
      staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc(id).set({
        masterType,
        code: name.toUpperCase().slice(0, 16),
        name,
        status: "ACTIVE",
        memberUids: members,
        createdBy: STAFF_UID,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Multi-group Finish Good (>160 chars groupName) + direct valve BOM lines
  const multiGroups = [
    "15/20MM GGC B7M",
    "15MM RB GATE VALVE 800# A-105 SOCKET WELD",
    "15MM RB GATE TRIM-SS316+",
    "15/20MM GATE H/W",
    "15MM SOCKET WELD EXPORT PACKING KIT",
  ].join(" | ");
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("fg_multi_grp").set({
      itemType: "FINISH_GOODS",
      itemCode: "GV-15-MULTI",
      itemName: "15MM RB GATE VALVE 800# A-105 SOCKET WELD COMPLETE ASSEMBLY",
      category: "GATE VALVE",
      groupName: multiGroups,
      materialGrade: "ASTM A 105",
      uom: "INCH",
      mfgStatus: "Export Priority",
      packingType: "Seaworthy Crate",
      bomSummary: "15MM BODY 800# A-105 :: 1\n15/20MM BONNET 800# A-105 :: 1\n15/20MM GATE GLAND BUSH :: 1",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("cfg_uom_bad").set({
      masterType: "UOM",
      code: "BAD",
      name: "BAD",
      status: "ACTIVE",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Granular User Master RBAC: Staff set to Read-Only (_mode=READ_ONLY) or module R-only is strictly denied create/update/delete server-side", async () => {
  await seedMembers();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const adminDb = adminContext().firestore();

  // Seed one existing item as admin
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_ro_check").set({
      itemType: "FINISH_GOODS",
      itemName: "25MM GATE VALVE",
      uom: "NOS",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin sets STAFF_UID to Read-Only via User Master (keeps role='qc', sets _granular='1', _mode='READ_ONLY')
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      permissions: {
        _granular: "1",
        _mode: "READ_ONLY",
        "Item Master": "R",
        "Purchase": "R",
        "Production": "R",
      },
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Read-Only staff CAN read items
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").get()
  );

  // Read-Only staff MUST BE DENIED creating, updating, or deleting items
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_ro_create").set({
      itemType: "FINISH_GOODS",
      itemName: "Blocked Write Valve",
      uom: "NOS",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_ro_check").update({
      itemName: "Tampered Valve Name",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_ro_check").delete()
  );

  // Admin grants STAFF_UID Write+Modify on Item Master only (Purchase remains Read-Only 'R')
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      permissions: {
        _granular: "1",
        _mode: "CUSTOM",
        "Item Master": "RWM",
        "Purchase": "R",
      },
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Staff CAN create & update Item Master now, CANNOT delete (no 'D'), and CANNOT create Purchase Orders
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_rwm_ok").set({
      itemType: "FINISH_GOODS",
      itemName: "Authorized Item",
      uom: "NOS",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_rwm_ok").update({
      itemName: "Authorized Item Updated",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("item_rwm_ok").delete()
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("po_blocked_ro").set({
      docType: "PO",
      docNo: "PO/26-27/888",
      docDate: "14-12-2026",
      itemName: "Blocked PO",
      status: "PENDING",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Quality Suite 8-Module Writes (Inward QC, Rejection Review, SAR/IPR, Vendor QC, PDI, Final Inspection, Gauges Stock, QC Challan) & Viewer Denial", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID, { email: "staff@gvpl.in" }).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, { email: "viewer@gvpl.in" }).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Inward QC (no PRC No required)
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("iqc_1").set({
      reportNo: "IQC/26-27/001",
      inspectionDate: "14-12-2026",
      prcNo: "",
      batchNo: "C2401",
      heatNo: "H-998",
      productName: "15MM GLOBE PLUG 800# CF8M",
      customerName: "NEON TECHNOCAST PVT.LTD.",
      testCategory: "INWARD_QC",
      testMethod: "INWARD_RECEIVING_QC",
      inspectedQty: 500,
      acceptedQty: 495,
      rejectedQty: 5,
      inspectorName: "Jaydip QC",
      result: "HOLD",
      remarks: "5 pcs surface porosity",
      qcModule: "INWARD_QC",
      subStatus: "DONE",
      refDocNo: "GRN/26-27/1",
      partyName: "NEON TECHNOCAST PVT.LTD.",
      detailsJson: JSON.stringify({ grnType: "Purchase", poNo: "PO/26-27/5", location: "RM A-1", uom: "NOS", price: 78, shortQty: 0 }),
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. SAR/IPR Line Inspection with dimensional parameters
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("ipr_1").set({
      reportNo: "IPR/26-27/001",
      inspectionDate: "14-12-2026",
      prcNo: "PRC/26-27/1",
      batchNo: "DE002",
      productName: "15MM BODY 800# A-105",
      testCategory: "IPR",
      testMethod: "LINE_INSPECTION",
      inspectedQty: 5,
      acceptedQty: 5,
      rejectedQty: 0,
      inspectorName: "Jaydip QC",
      result: "PASS",
      qcModule: "IPR",
      subStatus: "COMPLETED",
      processName: "Cutting",
      machineName: "CNC1",
      operatorName: "Kishan Bhai",
      inspectionTime: "18:50",
      samplingQty: 5,
      detailsJson: JSON.stringify({ parameters: [{ parameter: "OD", specification: "42.0mm", tolMin: "-0.1", tolMax: "+0.1", instrument: "Vernier 300mm", reading: "42.02", result: "OK" }] }),
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Gauges & Instruments Stock + QC Challan
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("gauge_1").set({
      reportNo: "G-001",
      inspectionDate: "14-12-2026",
      productName: "Digital Vernier Caliper 300mm",
      testCategory: "GAUGE_STOCK",
      testMethod: "CALIBRATION",
      result: "PASS",
      qcModule: "GAUGE_STOCK",
      subStatus: "IN_STOCK",
      refDocNo: "G-001",
      detailsJson: JSON.stringify({ gaugeCode: "G-001", make: "Mitutoyo", leastCount: "0.01mm", frequencyMonths: 12, calDate: "2026-12-14", dueDate: "2027-12-14" }),
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Viewer is denied write to Quality Suite
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("iqc_bad").set({
      reportNo: "IQC/26-27/999",
      inspectionDate: "14-12-2026",
      productName: "Blocked QC",
      testCategory: "INWARD_QC",
      testMethod: "INWARD_RECEIVING_QC",
      result: "PASS",
      qcModule: "INWARD_QC",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Maintenance Suite 4-Module Writes (Machine Breakdown + PRC/Spares, Preventive Activities, Maintenance Plan, Production Request) & Viewer Denial", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID, { email: "jaydip@gevalves.in" }).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, { email: "audit@gevalves.in" }).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Admin/Maintenance creates Preventive Activity in config_masters
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("act_spindle").set({
      masterType: "MAINTENANCE_ACTIVITY",
      code: "ACT-01",
      name: "Machine Spindle",
      subtitle: "Quarterly",
      category: "Quarterly",
      status: "ACTIVE",
      details: "Check spindle runout, bearing noise, and chuck pressure.",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Staff logs Machine Breakdown linked to PRC, Idle Reason, and Spares JSON
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("bd_1").set({
      logNo: "BD/26-27/001",
      logDate: "14-12-2026",
      machineName: "CNC1",
      department: "Machining",
      category: "MECHANICAL",
      startTime: "14-12-2026 07:06:22 PM",
      endTime: "",
      downtimeMinutes: 0,
      reportedBy: "Jaydip QC",
      rootCause: "",
      actionTaken: "",
      status: "OPEN",
      recordType: "BREAKDOWN",
      prcNo: "PRC/26-27/1",
      idleReason: "Spindle Bearing Seized",
      assignedTo: "Ramesh Tech",
      sparesJson: JSON.stringify([{ itemName: "6205 Deep Groove Bearing", qty: 2, uom: "NOS", source: "STORE_ISSUE" }]),
      remark: "Urgent CNC1 breakdown during shaft turning",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Maintenance Plan & Production Request handover cycle
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("pm_1").set({
      logNo: "PM/26-27/001",
      logDate: "14-12-2026",
      machineName: "CNC1",
      department: "Maintenance",
      category: "PREVENTIVE",
      startTime: "",
      endTime: "",
      downtimeMinutes: 0,
      reportedBy: "Jaydip QC",
      rootCause: "",
      actionTaken: "",
      status: "OPEN",
      recordType: "PM_PLAN",
      activityName: "Machine Spindle",
      frequency: "Quarterly",
      lastMaintenanceDate: "04-08-2026",
      dueDate: "05-11-2026",
      scheduleDate: "15-12-2026",
      workflowStage: "PLAN_REQUEST",
      assignedTo: "Ramesh Tech",
      remark: "Scheduled via Bulk Schedule",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Advance Production Request from PLAN_REQUEST -> HANDOVER -> ACCEPTANCE -> COMPLETED
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("pm_1").update({
      workflowStage: "COMPLETED",
      status: "RESOLVED",
      lastMaintenanceDate: "14-12-2026",
      dueDate: "14-03-2027",
      actionTaken: "Spindle runout checked & lubricated; accepted by Production.",
      updatedAt: now,
    })
  );

  // 5. Viewer is denied writes to Maintenance records and Preventive Activities
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("bd_blocked").set({
      logNo: "BD/26-27/999",
      logDate: "14-12-2026",
      machineName: "CNC1",
      category: "MECHANICAL",
      status: "OPEN",
      recordType: "BREAKDOWN",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("act_blocked").set({
      masterType: "MAINTENANCE_ACTIVITY",
      name: "Blocked Activity",
      status: "ACTIVE",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Sales Suite 5-Module Writes (Sales Enquiry, Quotation + Revision, Sales Order, Packing Batch, Delivery Challan) & Viewer Denial", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Sales Enquiry
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("se_1").set({
      docType: "ENQUIRY",
      docNo: "SE/26-27/1",
      docDate: "2026-12-14",
      revNo: "00",
      customerName: "CN Industries",
      customerGstin: "24AAACC1234F1Z2",
      currency: "INR",
      gstType: "LOCAL",
      refNo: "Email Enquiry",
      refDate: "2026-12-14",
      deliveryDate: "2027-01-15",
      sourceDocId: "",
      sourceDocNo: "",
      feasibleStatus: "FEASIBLE",
      status: "PENDING",
      itemsJson: JSON.stringify([{ itemName: "25MM GATE VALVE 800# A-105 SW", partDrgNo: "GV-25", annualVol: 200, moqQty: 50, qty: 50, materialGrade: "ASTM A-105", drawingReceipt: "YES" }]),
      subTotal: 0,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: 0,
      sgstAmount: 0,
      igstAmount: 0,
      roundOffAmount: 0,
      netAmount: 0,
      termsAndConditions: "",
      approvedBy: "",
      approvedDate: "",
      createdByName: "Jaydip Sales",
      updatedByName: "Jaydip Sales",
      remark: "Urgent quotation requested",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Sales Quotation with Revision & Approval
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("sq_1").set({
      docType: "QUOTATION",
      docNo: "SQ/26-27/1",
      docDate: "2026-12-14",
      revNo: "00",
      customerName: "CN Industries",
      customerGstin: "24AAACC1234F1Z2",
      currency: "INR",
      gstType: "LOCAL",
      refNo: "SE/26-27/1",
      refDate: "2026-12-14",
      deliveryDate: "2027-01-15",
      sourceDocId: "se_1",
      sourceDocNo: "SE/26-27/1",
      feasibleStatus: "FEASIBLE",
      status: "PENDING",
      itemsJson: JSON.stringify([{ itemName: "25MM GATE VALVE 800# A-105 SW", qty: 50, price: 650, toolCost: 0, discPercent: 0, gstPercent: 18 }]),
      subTotal: 32500,
      freightAmount: 0,
      packingAmount: 650,
      cgstAmount: 2983.5,
      sgstAmount: 2983.5,
      igstAmount: 0,
      roundOffAmount: 0,
      netAmount: 39117,
      termsAndConditions: "1. Packing & Forwarding @ 2% Extra",
      approvedBy: "",
      approvedDate: "",
      createdByName: "Jaydip Sales",
      updatedByName: "Jaydip Sales",
      remark: "",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("sq_1").update({
      revNo: "01",
      status: "APPROVED",
      approvedBy: "GVPL Admin",
      approvedDate: "2026-12-14",
      updatedAt: now,
    })
  );

  // 3. Sales Order
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("so_1").set({
      docType: "SALES_ORDER",
      docNo: "SO/26-27/1",
      docDate: "2026-12-14",
      revNo: "00",
      customerName: "CN Industries",
      customerGstin: "24AAACC1234F1Z2",
      currency: "INR",
      gstType: "LOCAL",
      refNo: "PO/CN/26-27/102",
      refDate: "2026-12-14",
      deliveryDate: "2027-01-20",
      sourceDocId: "sq_1",
      sourceDocNo: "SQ/26-27/1",
      feasibleStatus: "FEASIBLE",
      status: "APPROVED",
      itemsJson: JSON.stringify([{ itemName: "25MM GATE VALVE 800# A-105 SW", qty: 100, price: 650, gstPercent: 18, deliveryDate: "2027-01-20" }]),
      subTotal: 65000,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: 5850,
      sgstAmount: 5850,
      igstAmount: 0,
      roundOffAmount: 0,
      netAmount: 76700,
      termsAndConditions: "Standard GVPL Terms",
      approvedBy: "GVPL Admin",
      approvedDate: "2026-12-14",
      createdByName: "Jaydip Sales",
      updatedByName: "Jaydip Sales",
      remark: "",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Packing & Delivery Challan (extended dispatches)
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("dispatches").doc("pp_1").set({
      dispatchNo: "PP/26-27/1",
      dispatchDate: "2026-12-14",
      customerName: "CN Industries",
      soNo: "SO/26-27/1",
      packingMaterial: "18*11*12 inch Box",
      boxCount: 5,
      totalQty: 100,
      qtyPerBox: 20,
      productName: "25MM GATE VALVE 800# A-105 SW",
      packingStandard: "Export Corrugated Box",
      recordType: "PACKING",
      batchDetailsJson: JSON.stringify([{ batchNo: "PRC/26-27/1", currentStock: 120, packingQty: 100 }]),
      status: "PACKED",
      remark: "Packed for CN Industries",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("dispatches").doc("dc_1").set({
      dispatchNo: "DC/26-27/1",
      dispatchDate: "2026-12-14",
      customerName: "CN Industries",
      customerGstin: "24AAACC1234F1Z2",
      soNo: "SO/26-27/1",
      poNo: "PO/CN/26-27/102",
      poDate: "2026-12-14",
      transportName: "CHAUDHARY PARCEL",
      shipTo: "Veraval Shapar GIDC, Rajkot",
      boxCount: 5,
      totalQty: 100,
      recordType: "DELIVERY_CHALLAN",
      itemsJson: JSON.stringify([{ itemName: "25MM GATE VALVE 800# A-105 SW", hsnCode: "84818030", qty: 100, uom: "NOS", price: 650 }]),
      batchDetailsJson: JSON.stringify([{ location: "FG Store", batchNo: "PRC/26-27/1", stock: 100, boxQty: 5 }]),
      status: "DISPATCHED",
      remark: "Dispatched against SO/26-27/1",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Viewer denied creating sales docs
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("so_blocked").set({
      docType: "SALES_ORDER",
      docNo: "SO/26-27/999",
      docDate: "2026-12-14",
      customerName: "Unauthorized",
      status: "PENDING",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("NPD Engineering Feasibility: NON_FEASIBILITY_REASON master, Enquiry Feasibility Accept/Reject & NEW_ENQUIRY Item Promotion", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID, { email: "npd@gvpl.in" }).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, { email: "viewer@gvpl.in" }).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // Grant Staff NPD-only granular permissions
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      permissions: {
        _granular: "1",
        _mode: "CUSTOM",
        "gen:npd:sales_enquiry": "RWM",
        "NPD": "R,W,M",
      },
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Seed a NEW_ENQUIRY item & a Sales Enquiry via admin
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("new_enq_item_1").set({
      itemType: "FINISH_GOODS",
      itemCode: "FG-NEW-01",
      itemName: "50MM CUSTOM GLOBE VALVE",
      uom: "NOS",
      enquiryStatus: "NEW_ENQUIRY",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("se_npd_1").set({
      docType: "ENQUIRY",
      docNo: "SE/26-27/99",
      docDate: "2026-12-14",
      revNo: "00",
      customerName: "Apex Valves Buyer",
      feasibleStatus: "PENDING",
      status: "PENDING",
      itemsJson: JSON.stringify([{ itemId: "new_enq_item_1", itemName: "50MM CUSTOM GLOBE VALVE", qty: 25, uom: "NOS" }]),
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 1. NPD user can add a Non-Feasibility Reason master
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("nf_custom_1").set({
      masterType: "NON_FEASIBILITY_REASON",
      code: "NF-005",
      name: "Bore Tolerance Beyond VMC Capacity",
      category: "NON_FEASIBILITY_REASON",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. NPD user can mark ENQUIRY feasible & promote NEW_ENQUIRY item to EXISTING
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("se_npd_1").update({
      feasibleStatus: "FEASIBLE",
      approvedBy: "NPD Engineer",
      approvedDate: "14-12-2026",
      remark: "NPD Feasible (NPD Engineer): Tooling verified",
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("items").doc("new_enq_item_1").update({
      enquiryStatus: "EXISTING",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // 3. NPD user can mark ENQUIRY not feasible (regretted)
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("se_npd_1").update({
      feasibleStatus: "NOT_FEASIBLE",
      status: "REGRETTED",
      remark: "Non-Feasible (NF-005): Bore Tolerance Beyond VMC Capacity",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // 4. Viewer is denied updating enquiry feasibility or creating NON_FEASIBILITY_REASON
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("sales_docs").doc("se_npd_1").update({
      feasibleStatus: "FEASIBLE",
      updatedAt: now,
    })
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("config_masters").doc("nf_blocked").set({
      masterType: "NON_FEASIBILITY_REASON",
      code: "NF-999",
      name: "Blocked",
      status: "ACTIVE",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Process Log ADD_LOG action, expanded Audit Log actions (REJECT/SCHEDULE/TRANSFER/RESTORE), and Final Inspection FIR QC flow", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID, { email: "jaydip@gevalves.in" }).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. QR Production ADD_LOG process log succeeds
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("process_logs").doc("log_add_1").set({
      prcId: "prc_5",
      prcNo: "PRC/26-27/5",
      productName: "25MM BONNET 800# A-105",
      batchNo: "CE001",
      stageName: "Finish Machining",
      processFrom: "Finish Machining",
      nextStage: "Final Inspection",
      actionType: "ADD_LOG",
      logDate: "14-12-2026",
      acceptedQty: 40,
      rejectedQty: 2,
      pendingQty: 0,
      operatorName: "Kishan Bhai",
      machineName: "CNC1",
      shiftName: "Day Shift",
      remark: "Moved to Final Inspection queue",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Final Inspection FIR lot starts INPROGRESS and completes cleanly
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("fir_1").set({
      reportNo: "FIR/26-27/1",
      inspectionDate: "14-12-2026",
      prcNo: "PRC/26-27/5",
      batchNo: "CE001",
      productName: "25MM BONNET 800# A-105",
      testCategory: "FINAL_INSPECTION",
      testMethod: "VISUAL_AND_DIMENSIONAL",
      inspectedQty: 40,
      acceptedQty: 0,
      rejectedQty: 0,
      inspectorName: "Jaydip QC",
      result: "HOLD",
      qcModule: "FINAL_INSPECTION",
      subStatus: "INPROGRESS",
      remarks: "Awaiting Final Inspection",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("fir_1").update({
      acceptedQty: 38,
      rejectedQty: 2,
      result: "PASS",
      subStatus: "COMPLETED",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // 3. Expanded Audit Log actions succeed for REJECT, SCHEDULE, TRANSFER, RESTORE
  for (const action of ["REJECT", "SCHEDULE", "TRANSFER", "RESTORE"]) {
    await assertSucceeds(
      adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("audit_logs").doc(`audit_${action.toLowerCase()}`).set({
        logTime: "2026-12-14 10:00:00",
        actorEmail: "boomku3@gmail.com",
        actorName: "Admin",
        module: "Quality & Maintenance",
        action,
        docRef: "DOC-001",
        summary: `Verified audit action ${action}`,
        memberUids: members,
        createdBy: ADMIN_UID,
        createdAt: now,
        updatedAt: now,
      })
    );
  }
});

test("Enterprise Phase 2: finance_vouchers (GST Billing/3-Way Match) and valve_serials (EN 10204 3.1 MTC) enforce RBAC and schema validation", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Staff creates Sales Tax Invoice voucher
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("inv_26_001").set({
      voucherType: "SALES_INVOICE",
      voucherNo: "INV/26-27/001",
      voucherDate: "15-12-2026",
      dueDate: "14-01-2027",
      partyName: "HAWA ENGINEERS LTD.",
      partyGstin: "24AAACH1234F1Z5",
      partyType: "CUSTOMER",
      gstType: "CGST_SGST",
      refDocNo: "DC/26-27/001",
      soOrPoNo: "SO/26-27/001",
      ewayBillNo: "341009988776",
      vehicleNo: "GJ03BW4521",
      transportName: "CHAUDHARY PARCEL",
      itemsJson: JSON.stringify([{ itemName: "15MM RB GATE VALVE 800# A-105", hsnCode: "84818030", qty: 50, rate: 1250, gstPercent: 18 }]),
      subTotal: 62500,
      freightAmount: 500,
      packingAmount: 0,
      cgstAmount: 5670,
      sgstAmount: 5670,
      igstAmount: 0,
      tcsAmount: 0,
      tdsAmount: 0,
      roundOffAmount: 0,
      netAmount: 74340,
      paidAmount: 0,
      balanceAmount: 74340,
      paymentMode: "",
      paymentRef: "",
      status: "UNPAID",
      remark: "Against DC/26-27/001",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff updates payment status to PARTIAL
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("inv_26_001").update({
      paidAmount: 30000,
      balanceAmount: 44340,
      status: "PARTIAL",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Invalid voucherType rejected
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("inv_bad").set({
      voucherType: "BOGUS_TYPE",
      voucherNo: "INV/26-27/999",
      voucherDate: "15-12-2026",
      partyName: "TEST",
      status: "UNPAID",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read finance_vouchers, cannot write; Outsider denied read
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").get()
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("inv_viewer").set({
      voucherType: "RECEIPT",
      voucherNo: "RCP/26-27/1",
      voucherDate: "15-12-2026",
      partyName: "HAWA ENGINEERS LTD.",
      status: "PAID",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").get()
  );

  // 2. Staff creates Valve Serial & 3.1 MTC record
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").doc("vs_001").set({
      serialNo: "GVPL/26-27/PRC16-001",
      prcNo: "PRC/26-27/16",
      soNo: "SO/26-27/001",
      customerName: "HAWA ENGINEERS LTD.",
      productName: "15MM RB GATE VALVE 800# A-105 SOCKET WELD",
      valveType: "GATE VALVE",
      sizeRating: "15MM 800#",
      materialGrade: "ASTM A105",
      bodyHeatNo: "HT-A105-882",
      bonnetHeatNo: "HT-A105-883",
      trimHeatNo: "HT-F6A-441",
      chemicalSpec: "C:0.21% Mn:1.05% Si:0.24% P:0.018% S:0.015%",
      mechanicalSpec: "UTS:530 MPa YS:295 MPa Elong:28% Hardness:162 HBW",
      shellTestBar: 207,
      seatTestBar: 152,
      airTestBar: 6,
      holdTimeSec: 60,
      hydroResult: "PASS",
      ndtStatus: "MPI/LPT PASS",
      finalResult: "PASS",
      mtcNo: "MTC/26-27/001",
      mtcDate: "15-12-2026",
      packingNo: "PKG/26-27/001",
      dcNo: "DC/26-27/001",
      invoiceNo: "INV/26-27/001",
      inspectorName: "Jaydip QC",
      remark: "API 598 compliant",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff updates valve serial hydro/MTC status
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").doc("vs_001").update({
      invoiceNo: "INV/26-27/002",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Invalid hydroResult rejected
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").doc("vs_bad").set({
      serialNo: "GVPL/BAD",
      prcNo: "PRC/26-27/16",
      productName: "VALVE",
      hydroResult: "UNKNOWN",
      finalResult: "PENDING",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer cannot write valve_serials; Outsider denied read; Admin can delete
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").doc("vs_viewer").set({
      serialNo: "GVPL/VIEWER",
      prcNo: "PRC/26-27/16",
      productName: "VALVE",
      hydroResult: "PENDING",
      finalResult: "PENDING",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").get()
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("valve_serials").doc("vs_001").delete()
  );
});

test("Phase 3: BOM definitions, CAPA 8D, Vendor Rates, Factory Expenses, Export Invoice & Company Signature/Seal enforce RBAC and validation", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. BOM definition + 6-tab Item Workbench payload
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("bom_definitions").doc("bom_1").set({
      parentItemId: "item_1",
      parentItemCode: "GV-15-800",
      parentItemName: "15MM RB GATE VALVE 800# A-105",
      drawingNo: "DRG-GV-15-800",
      drawingRev: "Rev B",
      revisionDate: "15-12-2026",
      bomLinesJson: "[]",
      workbenchJson: JSON.stringify({ processes: [{ seq: 1, processName: "Forging" }], inspectionParams: [{ paramName: "Hydro Shell", nominalSpec: "207 Bar" }] }),
      totalEstCost: 1450,
      status: "ACTIVE",
      remark: "API 602 standard",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("bom_definitions").doc("bom_1").update({
      workbenchJson: JSON.stringify({ processes: [{ seq: 1, processName: "Forging" }, { seq: 2, processName: "CNC" }] }),
      updatedAt: now,
    })
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("bom_definitions").doc("bom_viewer").set({
      parentItemName: "VALVE",
      drawingNo: "D1",
      drawingRev: "Rev A",
      status: "ACTIVE",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. CAPA 8D record
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("capa_records").doc("capa_1").set({
      capaNo: "CAPA/26-27/001",
      recordType: "COMPLAINT",
      complaintDate: "15-12-2026",
      customerName: "HAWA ENGINEERS LTD.",
      valveSerialNo: "GVPL/26-27/PRC16-001",
      prcNo: "PRC/26-27/16",
      heatNo: "HT-A105-882",
      productName: "15MM RB GATE VALVE",
      returnQty: 2,
      defectCategory: "SEAT_LEAKAGE",
      severity: "MAJOR",
      containmentAction: "Quarantined lot and re-lapped seats",
      rootCause5Why: "Lapping compound grain size variance",
      correctiveAction: "Updated lapping SOP",
      preventiveAction: "100% air seat check",
      ownerName: "Jaydip QC",
      targetDate: "25-12-2026",
      status: "OPEN",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("capa_records").get()
  );

  // 3. Vendor Rate Contract
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("vendor_rates").doc("vr_1").set({
      vendorName: "SHREEJI CNC JOBWORK",
      processName: "VMC Machining",
      itemName: "15MM RB GATE VALVE BODY",
      uom: "NOS",
      contractRate: 85.5,
      scrapAllowancePct: 2.5,
      validFrom: "01-04-2026",
      validTo: "31-03-2027",
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Factory Expense Voucher
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("factory_expenses").doc("exp_1").set({
      expenseNo: "EXP/26-27/001",
      expenseDate: "15-12-2026",
      category: "ELECTRICITY",
      ledgerName: "PGVCL Factory Power",
      vendorName: "PGVCL Rajkot",
      taxableAmount: 42500,
      gstPercent: 0,
      gstAmount: 0,
      totalAmount: 42500,
      paymentMode: "NEFT",
      refNo: "UTR998877",
      itcEligible: false,
      status: "PAID",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Export Commercial Invoice in finance_vouchers
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("exp_inv_1").set({
      voucherType: "EXPORT_INVOICE",
      voucherNo: "EXP-INV/26-27/001",
      voucherDate: "15-12-2026",
      partyName: "GULF VALVES TRADING LLC",
      partyType: "CUSTOMER",
      isExport: true,
      currency: "USD",
      exchangeRate: 84.5,
      incoterms: "FOB Mundra",
      portOfLoading: "Mundra Port, Gujarat",
      portOfDischarge: "Jebel Ali, UAE",
      lutOrIgstType: "LUT_ZERO_RATED",
      netAmount: 18500,
      balanceAmount: 18500,
      status: "UNPAID",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 6. Company Info with signature/seal/LUT
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("company_info").doc("main").set({
      companyName: "Ghanshyam Valves Private Limited",
      contactPerson: "Managing Director",
      email: "info@gevalves.in",
      city: "Rajkot",
      pincode: "360024",
      address: "Plot 12, Shapar Veraval",
      authorizedSignatoryName: "R. Patel",
      authorizedSignatoryTitle: "Managing Director",
      useBuiltInDigitalSeal: true,
      exportLutNo: "AD240426001234X",
      defaultPortOfLoading: "Mundra Port, India",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read all 4 new collections; Admin can clean up
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("bom_definitions").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("capa_records").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("vendor_rates").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("factory_expenses").get());
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("bom_definitions").doc("bom_1").delete());
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("capa_records").doc("capa_1").delete());
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("vendor_rates").doc("vr_1").delete());
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("factory_expenses").doc("exp_1").delete());
});

test("Phase 4 collections: Payroll, Gate/RGP/Admin-only Stock Audit, Tooling, QA Compliance, CRM/Warranty, Banking/TDS & e-Invoice", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // 1. Payroll slip
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("payroll_records").doc("pay_1").set({
      recordType: "PAYROLL_SLIP",
      docNo: "SAL/26-27/001",
      monthKey: "2026-12",
      recordDate: "15-12-2026",
      empCode: "EMP001",
      employeeName: "Mahesh Patel",
      department: "Machining",
      presentDays: 26,
      otHours: 14,
      basicSalary: 18000,
      otAmount: 1960,
      grossSalary: 19960,
      pfAmount: 2160,
      esicAmount: 150,
      ptAmount: 200,
      netPayable: 17450,
      status: "APPROVED",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Physical Stock Audit: Staff can submit PENDING, CANNOT approve; Admin CAN approve!
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("gate_and_audit_records").doc("audit_1").set({
      recordType: "STOCK_AUDIT",
      docNo: "AUD/26-27/001",
      entryDate: "15-12-2026",
      itemName: "Forged A105 Valve Body",
      systemQty: 120,
      physicalQty: 118,
      varianceQty: -2,
      approvalStatus: "PENDING",
      status: "PENDING",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("gate_and_audit_records").doc("audit_1").update({
      approvalStatus: "APPROVED",
      status: "APPROVED",
      approvedBy: "Staff",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("gate_and_audit_records").doc("audit_1").update({
      approvalStatus: "APPROVED",
      status: "APPROVED",
      approvedBy: "GVPL Admin",
      updatedAt: now,
    })
  );

  // 3. Foundry Pattern / Forging Die
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("tooling_assets").doc("die_1").set({
      assetType: "FORGING_DIE",
      assetCode: "DIE-A105-2IN",
      assetName: "2 inch 800# Gate Body Forging Die",
      locationType: "VENDOR_FOUNDRY",
      custodianVendor: "Shreeji Forge Rajkot",
      currentShots: 4200,
      maxLifeShots: 5000,
      status: "ACTIVE",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. QA Compliance (NABL Calibration)
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("qa_compliance_records").doc("cal_1").set({
      recordType: "CALIBRATION",
      docNo: "CAL/26-27/001",
      title: "Digital Pressure Gauge 0-400 Bar",
      gaugeCode: "PG-HYDRO-01",
      nablCertNo: "NABL-2026-9912",
      agencyName: "Gujarat Metrology Lab",
      lastDate: "01-06-2026",
      dueDate: "01-06-2027",
      status: "VALID",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. CRM Follow-Up
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("crm_and_service_records").doc("crm_1").set({
      recordType: "CRM_FOLLOWUP",
      docNo: "CRM/26-27/001",
      customerName: "HAWA ENGINEERS LTD.",
      quotationNo: "QTN/26-27/012",
      stage: "NEGOTIATION",
      expectedValue: 485000,
      followUpDate: "20-12-2026",
      status: "OPEN",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 6. Banking Compliance (PDC & TDS) + e-Invoice IRN on finance_vouchers
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("banking_compliance_records").doc("pdc_1").set({
      recordType: "PDC_CHEQUE",
      docNo: "PDC/26-27/001",
      entryDate: "15-12-2026",
      chequeDate: "30-12-2026",
      chequeNo: "450192",
      bankName: "HDFC Bank Rajkot",
      partyName: "HAWA ENGINEERS LTD.",
      direction: "RECEIVED",
      amount: 125000,
      status: "PDC",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("finance_vouchers").doc("einv_1").set({
      voucherType: "SALES_INVOICE",
      voucherNo: "INV/26-27/099",
      voucherDate: "15-12-2026",
      partyName: "HAWA ENGINEERS LTD.",
      irnNo: "a1b2c3d4e5f6789012345678901234567890123456789012345678901234abcd",
      ackNo: "112612345678901",
      ackDate: "15-12-2026 14:20",
      signedQrText: "GVPL|24AAKCG2599R1ZP|INV/26-27/099|15-12-2026",
      netAmount: 118000,
      balanceAmount: 118000,
      status: "UNPAID",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Payroll is scoped: Admin lists all, creator lists own, non-HR viewer denied unfiltered scan
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("payroll_records").get());
  await assertSucceeds(staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("payroll_records").where("createdBy", "==", STAFF_UID).get());
  await assertFails(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("payroll_records").get());
  // Viewer can read non-payroll Phase 4 collections, cannot write
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("gate_and_audit_records").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("tooling_assets").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("qa_compliance_records").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("crm_and_service_records").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("banking_compliance_records").get());
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("payroll_records").doc("pay_v").set({
      recordType: "HOLIDAY",
      docNo: "HOL/1",
      recordDate: "26-01-2027",
      employeeName: "Republic Day",
      status: "APPROVED",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("IBR Quality collections: MTC vault, consumption logs, custody moves, and IBR orders RBAC & validation", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  // QC staff can write Quality & NDT IBR MTC, log, move, order
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_mtcs").doc("MTC1001").set({
      no: "GVPL/IBR/26/001",
      certDate: "2026-12-10",
      heatNo: "HT-A105-77",
      material: "ASTM A105",
      invoiceNo: "INV-882",
      qty: 50,
      used: 0,
      description: "20mmx800# Body & Bonnet",
      custodyLocation: "OFFICE",
      clientLock: "",
      pinned: true,
      remarksJson: "[]",
      docsJson: "[]",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_logs").doc("LOG1001").set({
      mtcId: "MTC1001",
      mtcNo: "GVPL/IBR/26/001",
      logDate: "2026-12-12",
      clientName: "Ghanshyam Valves Pvt Ltd",
      orderNo: "SO/26-27/12",
      srNo: "SR-001/10",
      qty: 10,
      status: "INSPECTION PENDING",
      sourceModule: "SALES_ORDER",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_moves").doc("MOV1001").set({
      mtcId: "MTC1001",
      mtcNo: "GVPL/IBR/26/001",
      recNo: "DOC-009",
      invoiceNo: "INV/26-27/45",
      clientName: "HAWA ENGINEERS LTD.",
      poNo: "PO-778",
      poDate: "2026-12-01",
      dispatchDate: "2026-12-14",
      returned: false,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_orders").doc("ORD1001").set({
      orderNo: "IBR-SO-01",
      srNo: "SR-01",
      orderDate: "2026-12-12",
      poNo: "PO-778",
      poDate: "2026-12-01",
      clientName: "HAWA ENGINEERS LTD.",
      description: "15mm Gate Valve 800# A105 FB",
      qty: 15,
      pending: 15,
      specificClient: "",
      status: "Open",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Viewer can read IBR collections but cannot write
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_mtcs").get());
  await assertSucceeds(viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_logs").get());
  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_mtcs").doc("MTC_BAD").set({
      no: "BAD",
      certDate: "2026-12-12",
      material: "ASTM A105",
      description: "Bad item",
      custodyLocation: "OFFICE",
      memberUids: members,
      createdBy: VIEWER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Outsider denied read
  await assertFails(outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_mtcs").get());

  // Admin can delete (staff cannot unless granted D on Quality & NDT — note STAFF_UID has RWMDA on quality, let's verify staff Permission key is 'Quality & NDT'!)
  await assertSucceeds(adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ibr_mtcs").doc("MTC1001").delete());
});

test("PRC accepts requiredMaterialsJson, processRouteJson, and issuedQty updates and rejects oversized fields", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("PRC_BOM_01").set({
      prcNo: "PRC/26-27/101",
      prcDate: "2026-12-18",
      targetDate: "2026-12-25",
      customerName: "SELF",
      productName: "15MM RB GATE VALVE 800# A-105",
      valveCategory: "FORGED",
      mfgRoute: "REGULAR",
      prcType: "REGULAR",
      batchNo: "B-101",
      heatNo: "H-101",
      qty: 50,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: "Cutting",
      pendingQcQty: 0,
      stageStockQty: 50,
      status: "PLANNING",
      revisionNo: "R0",
      instruction: "",
      remark: "",
      orderValue: 0,
      requiredMaterialsJson: JSON.stringify([{ itemName: "A105 ROUND BAR 50MM", qtyPerPc: 1.2, requiredQty: 60, issuedQty: 0 }]),
      processRouteJson: JSON.stringify([{ seq: 1, stageName: "Cutting", enabled: true }, { seq: 2, stageName: "Finish Machining", enabled: true }]),
      issuedQty: 0,
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("PRC_BOM_01").update({
      status: "IN_PROGRESS",
      issuedQty: 60,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("PRC_BOM_01").update({
      issuedQty: 10,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("PRC_BOM_01").update({
      requiredMaterialsJson: "x".repeat(25000),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("AI Learning Memory (Train My AI) allows active members to add/update/delete own rules and blocks outsiders", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_learning_memory").doc("RULE_IBR_01").set({
      recordType: "RULE",
      category: "SOP_RULE",
      title: "Always verify IBR Heat No before Machining",
      instruction: "Check Heat No against IBR MTC Vault before Finish Machining on A105 gate valves.",
      moduleScope: "PRODUCTION",
      languageHint: "ENGLISH",
      enabled: true,
      helpfulCount: 1,
      unhelpfulCount: 0,
      createdByName: "Staff User",
      updatedByName: "Staff User",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_learning_memory").doc("RULE_IBR_01").get()
  );

  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_learning_memory").doc("RULE_IBR_01").update({
      helpfulCount: 2,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_learning_memory").doc("RULE_IBR_01").get()
  );

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_learning_memory").doc("RULE_IBR_01").delete()
  );
});

test("Any Admin can promote other members to Admin and exercise full power, while Primary Owner cannot be demoted or deleted", async () => {
  await seedMembers();
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      empCode: "GVPL-ADMIN",
      displayName: "Primary Owner",
      email: "boomku3@gmail.com",
      role: "admin",
      department: "Administration",
      designation: "Managing Director",
      active: true,
      permissions: { _granular: "1", _mode: "CUSTOM" },
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID],
      createdAt: now,
      updatedAt: now,
    });
  });

  const ownerDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID, { email: "jaydip@gevalves.in", email_verified: true }).firestore();

  // Primary owner promotes STAFF_UID to admin
  await assertSucceeds(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      role: "admin",
      active: true,
      permissions: { _granular: "1", _mode: "CUSTOM" },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Promoted co-admin can now promote VIEWER_UID to admin as well
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(VIEWER_UID).update({
      role: "admin",
      active: true,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Promoted co-admin CANNOT demote, suspend, or delete Primary Owner
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(ADMIN_UID).update({
      role: "viewer",
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(ADMIN_UID).update({
      active: false,
      updatedAt: new Date(Date.now() - 700),
    })
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(ADMIN_UID).delete()
  );

  // Promoted co-admin CANNOT remove ownerUid from workspace memberUids
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).update({
      memberUids: [STAFF_UID, VIEWER_UID],
      updatedAt: new Date(Date.now() - 600),
    })
  );
});

test("Universal Multi-Storage (storage_config): Primary Owner, Bootstrapped Admin, and Co-Admin can save main & admin_secrets; Staff reads main only; Outsider denied", async () => {
  await seedMembers();
  const ownerOnlyUid = "workspace_owner_non_email_uid";
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).set({
      name: "Ghanshyam Valves Private Limited",
      companyCode: "GVPL",
      financialYear: "26-27",
      ownerUid: ownerOnlyUid,
      memberUids: [ownerOnlyUid, ADMIN_UID, STAFF_UID, VIEWER_UID],
      seeded: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const ownerDb = testEnv.authenticatedContext(ownerOnlyUid, { email: "owner@gevalves.in", email_verified: true }).firestore();
  const bootstrappedAdminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const members = [ownerOnlyUid, ADMIN_UID, STAFF_UID, VIEWER_UID];

  const mkProfile = (id, category, label, protocol, hostUrl = "") => ({
    id,
    category,
    label,
    protocol,
    otherCloudProtocol: "SUPABASE_REST",
    hostUrl,
    port: "8787",
    rootPath: "GVPL_ERP",
    usernameOrClientId: "gvpl_admin",
    bucketOrContainer: "gvpl-erp",
    region: "us-east-1",
    useTls: false,
    allowLanHttp: true,
    syncMode: "STANDBY",
  });

  const secretsPayload = {
    privateDatabaseSecrets: { passwordOrToken: "tok_123", secretAccessKey: "", customHeadersJson: "{}" },
    privateFilesSecrets: { passwordOrToken: "tok_456", secretAccessKey: "", customHeadersJson: "{}" },
    otherCloudDatabaseSecrets: { passwordOrToken: "", secretAccessKey: "", customHeadersJson: "{}" },
    otherCloudFilesSecrets: { passwordOrToken: "", secretAccessKey: "", customHeadersJson: "{}" },
    updatedByName: "Primary Owner",
    memberUids: members,
    createdBy: ownerOnlyUid,
    createdAt: now,
    updatedAt: now,
  };

  const mainPayload = {
    activeDatabaseProvider: "FIREBASE_PRIMARY",
    activeFileProvider: "GOOGLE_DRIVE",
    databaseSyncMode: "ACTIVE_PRIMARY",
    fileSyncMode: "ACTIVE_PRIMARY",
    liveMirrorTarget: "NONE",
    allowLanHttp: true,
    lanAllowlistHosts: ["127.0.0.1", "localhost"],
    privateDatabaseProfile: mkProfile("private_db", "DATABASE", "Private Server Database", "REST_API", "http://127.0.0.1"),
    privateFilesProfile: mkProfile("private_files", "FILES", "Private Server Files", "WEBDAV", ""),
    otherCloudDatabaseProfile: mkProfile("other_cloud_db", "DATABASE", "Other Cloud Database", "REST_API", ""),
    otherCloudFilesProfile: mkProfile("other_cloud_files", "FILES", "Other Cloud Files", "REST_API", ""),
    updatedByName: "Primary Owner",
    memberUids: members,
    createdBy: ownerOnlyUid,
    createdAt: now,
    updatedAt: now,
  };

  // Primary Workspace Owner (even without a members/{uid} doc) can create & update admin_secrets and main
  await assertSucceeds(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("admin_secrets").set(secretsPayload)
  );
  await assertSucceeds(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").set(mainPayload)
  );

  // Bootstrapped Admin can update main while preserving original createdBy & createdAt
  await assertSucceeds(
    bootstrappedAdminDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").update({
      activeDatabaseProvider: "PRIVATE_SERVER",
      updatedByName: "Bootstrapped Admin",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Active staff can read main config, but is denied reading admin_secrets or writing main
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").get()
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("admin_secrets").get()
  );
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").update({
      allowLanHttp: false,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Outsider is denied reading main
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").get()
  );

  // Promoted co-admin gains write access to storage_config
  await assertSucceeds(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(STAFF_UID).update({
      role: "admin",
      active: true,
      updatedAt: new Date(Date.now() - 350),
    })
  );
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").update({
      allowLanHttp: true,
      updatedByName: "Promoted Co-Admin",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Blank profile label is rejected by schema rules
  await assertFails(
    ownerDb.collection("workspaces").doc(WORKSPACE_ID).collection("storage_config").doc("main").update({
      privateDatabaseProfile: mkProfile("private_db", "DATABASE", "", "REST_API", "http://127.0.0.1"),
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Cross-module rules: Production RM_ISSUE & SCRAP_REGISTER, Store PRC RM reversal, Quality <-> Maintenance Gauge PM sync, Tooling float shots & Audit actions", async () => {
  await seedMembers();
  const prodUid = "prod_uid_010";
  const maintUid = "maint_uid_011";
  const storeUid = "store_uid_012";
  const qualUid = "qual_uid_013";
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID, prodUid, maintUid, storeUid, qualUid];
  const now = new Date(Date.now() - 2000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const mkMember = (uid, name, role, perms) => ({
      uid,
      displayName: name,
      email: `${uid}@gevalves.in`,
      role,
      active: true,
      permissions: perms,
      memberUids: members,
      createdAt: now,
      updatedAt: now,
    });
    const mCol = db.collection("workspaces").doc(WORKSPACE_ID).collection("members");
    await mCol.doc(prodUid).set(mkMember(prodUid, "Prod User", "staff", { _granular: "1", _mode: "CUSTOM", Production: "RWM" }));
    await mCol.doc(maintUid).set(mkMember(maintUid, "Maint User", "staff", { _granular: "1", _mode: "CUSTOM", Maintenance: "RWM" }));
    await mCol.doc(storeUid).set(mkMember(storeUid, "Store User", "staff", { _granular: "1", _mode: "CUSTOM", Store: "RWMD" }));
    await mCol.doc(qualUid).set(mkMember(qualUid, "Qual User", "qc", { _granular: "1", _mode: "CUSTOM", "Quality & NDT": "RWM" }));

    await db.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_sync_1").set({
      prcNo: "PRC/26-27/100",
      prcDate: "2026-12-20",
      targetDate: "2026-12-30",
      customerName: "SELF",
      productName: "25MM GATE VALVE",
      valveCategory: "FORGED",
      currentStage: "Cutting",
      status: "IN_PROGRESS",
      issuedQty: 10,
      requiredMaterialsJson: "[]",
      memberUids: members,
      createdBy: prodUid,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("gauge_1").set({
      reportNo: "GAU/26-27/001",
      inspectionDate: "2026-01-01",
      productName: "Thread Plug Gauge M16",
      testCategory: "GAUGE_STOCK",
      testMethod: "CALIBRATION",
      qcModule: "GAUGE_STOCK",
      subStatus: "IN_STOCK",
      refDocNo: "GAU-001",
      result: "PASS",
      detailsJson: JSON.stringify({ gaugeCode: "GAU-001", frequencyMonths: 12, calDate: "2026-01-01", dueDate: "2027-01-01" }),
      memberUids: members,
      createdBy: qualUid,
      createdAt: now,
      updatedAt: now,
    });
  });

  const prodDb = testEnv.authenticatedContext(prodUid).firestore();
  const maintDb = testEnv.authenticatedContext(maintUid).firestore();
  const storeDb = testEnv.authenticatedContext(storeUid).firestore();
  const qualDb = testEnv.authenticatedContext(qualUid).firestore();

  // 1. Production user can create RM_ISSUE & SCRAP_REGISTER, but NOT GRN
  await assertSucceeds(
    prodDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("rm_isu_1").set({
      txnType: "RM_ISSUE",
      docNo: "RM/26-27/001",
      txnDate: "2026-12-24",
      prcNo: "PRC/26-27/100",
      itemName: "SS316 BAR",
      qty: 5,
      status: "ISSUED",
      memberUids: members,
      createdBy: prodUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    prodDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("grn_bad").set({
      txnType: "GRN",
      docNo: "GI/26-27/001",
      txnDate: "2026-12-24",
      itemName: "SS316 BAR",
      qty: 5,
      status: "PENDING",
      memberUids: members,
      createdBy: prodUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    prodDb.collection("workspaces").doc(WORKSPACE_ID).collection("gate_and_audit_records").doc("scr_prod_1").set({
      recordType: "SCRAP_REGISTER",
      docNo: "SCR/26-27/001",
      entryDate: "2026-12-24",
      refDocNo: "PRC/26-27/100",
      itemName: "SS316 BAR",
      qty: 1.5,
      uom: "KGS",
      status: "OPEN",
      memberUids: members,
      createdBy: prodUid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Store user with Delete permission can reverse PRC issuedQty/requiredMaterialsJson
  await assertSucceeds(
    storeDb.collection("workspaces").doc(WORKSPACE_ID).collection("prcs").doc("prc_sync_1").update({
      issuedQty: 0,
      requiredMaterialsJson: "[]",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 3. Quality user can sync GAUGE PM_PLAN in machine_downtime (denied for non-gauge BREAKDOWN)
  await assertSucceeds(
    qualDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("pm_gau_1").set({
      logNo: "PM/26-27/001",
      logDate: "2026-12-24",
      machineName: "GAU-001 - Thread Plug Gauge M16",
      category: "PREVENTIVE",
      status: "OPEN",
      recordType: "PM_PLAN",
      workflowStage: "PLANNED",
      linkedGaugeCode: "GAU-001",
      dueDate: "2027-01-01",
      memberUids: members,
      createdBy: qualUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    qualDb.collection("workspaces").doc(WORKSPACE_ID).collection("machine_downtime").doc("bd_bad").set({
      logNo: "BD/26-27/001",
      logDate: "2026-12-24",
      machineName: "CNC-01",
      category: "MECHANICAL",
      status: "OPEN",
      recordType: "BREAKDOWN",
      memberUids: members,
      createdBy: qualUid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Maintenance user can update GAUGE_STOCK calDate/dueDate on PM completion
  await assertSucceeds(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("qc_records").doc("gauge_1").update({
      inspectionDate: "2026-12-24",
      detailsJson: JSON.stringify({ gaugeCode: "GAU-001", frequencyMonths: 12, calDate: "2026-12-24", dueDate: "2027-12-24" }),
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // 5. ToolingAsset accepts fractional numbers (optNumber) for currentShots & maxLifeShots
  await assertSucceeds(
    prodDb.collection("workspaces").doc(WORKSPACE_ID).collection("tooling_assets").doc("tool_1").set({
      assetType: "FORGING_DIE",
      assetCode: "DIE-01",
      assetName: "25MM Body Forging Die",
      currentShots: 125.5,
      maxLifeShots: 5000.0,
      status: "ACTIVE",
      memberUids: members,
      createdBy: prodUid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 6. Audit logs accept expanded operational actions
  for (const act of ["CANCEL", "REOPEN", "SETTLE", "PROMOTE_ITEM", "SPARE_ISSUE"]) {
    await assertSucceeds(
      prodDb.collection("workspaces").doc(WORKSPACE_ID).collection("audit_logs").doc(`aud_${act}`).set({
        logTime: "2026-12-24 10:00:00",
        actorEmail: "prod_uid_010@gevalves.in",
        module: "Production",
        action: act,
        docRef: "DOC-1",
        summary: `Audit ${act}`,
        memberUids: members,
        createdBy: prodUid,
        createdAt: now,
        updatedAt: now,
      })
    );
  }
});

test("Hyper-scale erp_rollups counters allow active writers, block viewers/outsiders, and protect immutable keys", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  const rollupRef = (db) => db.collection("workspaces").doc(WORKSPACE_ID).collection("erp_rollups").doc("global_counters");

  // Staff creates rollup document
  await assertSucceeds(
    rollupRef(staffDb).set({
      rollupScope: "GLOBAL",
      counts: { audit_logs: 1, store_transactions: 1 },
      sums: { inventoryValue: 12500.5 },
      lastBackfillAt: "2026-12-25 10:00:00",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Another active writer updates counter map incrementally
  await assertSucceeds(
    rollupRef(adminDb).update({
      "counts.audit_logs": 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Viewer can read but cannot write/modify rollups
  await assertSucceeds(rollupRef(viewerDb).get());
  await assertFails(
    rollupRef(viewerDb).update({
      "counts.audit_logs": 999,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Outsider cannot read or write rollups
  await assertFails(rollupRef(outsiderDb).get());
  await assertFails(
    rollupRef(outsiderDb).set({
      rollupScope: "GLOBAL",
      memberUids: members,
      createdBy: OUTSIDER_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff cannot tamper immutable createdBy or delete rollup (Admin-only delete)
  await assertFails(
    rollupRef(staffDb).update({
      createdBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(rollupRef(staffDb).delete());
  await assertSucceeds(rollupRef(adminDb).delete());
});

test("presence_sessions enforces session ownership, platform enum, int heartbeat, and member isolation", async () => {
  await seedMembers();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const adminDb = adminContext().firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID];

  const staffSessionRef = (db) =>
    db.collection("workspaces").doc(WORKSPACE_ID).collection("presence_sessions").doc(`${STAFF_UID}_dev1_sess1`);

  // Staff creates own web session
  await assertSucceeds(
    staffSessionRef(staffDb).set({
      uid: STAFF_UID,
      deviceId: "dev1",
      sessionId: "sess1",
      platform: "web",
      status: "online",
      displayName: "Jaydip QC",
      role: "qc",
      appVersion: "3.0.96",
      lastSeen: now,
      clientHeartbeatMs: 1735300000000,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Staff updates heartbeat and then marks offline
  await assertSucceeds(
    staffSessionRef(staffDb).update({
      status: "offline",
      lastSeen: new Date(Date.now() - 500),
      clientHeartbeatMs: 1735300020000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Viewer (active member) can read presence sessions
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(WORKSPACE_ID).collection("presence_sessions").get()
  );

  // Viewer cannot hijack/update staff's presence session
  await assertFails(
    staffSessionRef(viewerDb).update({
      status: "offline",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Staff cannot spoof another user's uid
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("presence_sessions").doc("spoof_sess").set({
      uid: ADMIN_UID,
      deviceId: "dev1",
      sessionId: "sess_spoof",
      platform: "android",
      status: "online",
      displayName: "Fake Admin",
      role: "admin",
      lastSeen: now,
      clientHeartbeatMs: 1735300000000,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Invalid platform or negative clientHeartbeatMs is rejected
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("presence_sessions").doc("bad_plat").set({
      uid: STAFF_UID,
      deviceId: "dev1",
      sessionId: "sess_bad",
      platform: "ios",
      status: "online",
      displayName: "Jaydip QC",
      role: "qc",
      lastSeen: now,
      clientHeartbeatMs: 1735300000000,
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    staffSessionRef(staffDb).update({
      clientHeartbeatMs: -10,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Outsider denied read/write
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("presence_sessions").get()
  );

  // Admin can clean up stale session
  await assertSucceeds(staffSessionRef(adminDb).delete());
});

test("system_counters enforces atomic valve serial monotonic allocation and admin-only format overrides", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const prodUid = "prod_counter_uid";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(prodUid).set({
      uid: prodUid,
      empCode: "GVPL2001",
      displayName: "Prod Engineer",
      email: "prod_counter@gevalves.in",
      role: "staff",
      department: "Production",
      designation: "Engineer",
      active: true,
      permissions: { _granular: "1", _mode: "CUSTOM", "Production": "RWM" },
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID, prodUid],
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });
  const prodDb = testEnv.authenticatedContext(prodUid).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID, prodUid];

  const counterRef = (db) =>
    db.collection("workspaces").doc(WORKSPACE_ID).collection("system_counters").doc("valve_serial");

  // Admin creates initial counter with custom prefix G26 and padLength 4
  await assertSucceeds(
    counterRef(adminDb).set({
      counterType: "VALVE_SERIAL",
      prefix: "G26",
      padLength: 4,
      lastSeq: 10,
      updatedByName: "Admin",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Production writer can atomically increment lastSeq while keeping prefix/padLength identical
  await assertSucceeds(
    counterRef(prodDb).update({
      lastSeq: 15,
      lastReservedRange: "G260011..G260015",
      updatedByName: "Prod Engineer",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Non-admin Production writer cannot decrement lastSeq or change prefix
  await assertFails(
    counterRef(prodDb).update({
      lastSeq: 12,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    counterRef(prodDb).update({
      prefix: "H99",
      lastSeq: 16,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Admin can update prefix/padLength and override lastSeq with audit reason
  await assertSucceeds(
    counterRef(adminDb).update({
      prefix: "G27",
      padLength: 5,
      lastSeq: 0,
      overrideAuditReason: "New fiscal year serial series",
      updatedByName: "Admin",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Viewer & outsider cannot write system_counters
  await assertFails(
    counterRef(viewerDb).update({
      lastSeq: 99,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(counterRef(outsiderDb).get());
});

test("360 tracking, V2V outsource transfer, valve serial allocation, and COMPLETED PO reverse updates succeed", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const purchUid = "purch_rev_uid";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(purchUid).set({
      uid: purchUid,
      empCode: "GVPL3001",
      displayName: "Purchase Lead",
      email: "purch_rev@gevalves.in",
      role: "manager",
      department: "Purchase",
      designation: "Manager",
      active: true,
      permissions: { _granular: "1", _mode: "CUSTOM", "Purchase": "RWM" },
      memberUids: [ADMIN_UID, STAFF_UID, VIEWER_UID, purchUid],
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 5000),
    });
  });
  const purchDb = testEnv.authenticatedContext(purchUid).firestore();
  const now = new Date(Date.now() - 1500);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID, purchUid];
  const ws = (db) => db.collection("workspaces").doc(WORKSPACE_ID);

  // Sales Order with serialMode & serialSummary
  await assertSucceeds(
    ws(adminDb).collection("sales_docs").doc("so_360_1").set({
      docType: "SALES_ORDER",
      docNo: "SO/26-27/101",
      docDate: "2026-12-28",
      customerName: "Reliance Industries",
      status: "APPROVED",
      serialMode: "AUTO",
      serialSummary: "G260001..G260005",
      itemsJson: JSON.stringify([{ itemName: "25MM GATE VALVE", qty: 5, serialMode: "AUTO", serials: ["G260001", "G260002", "G260003", "G260004", "G260005"] }]),
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // PRC with allocationTarget, soLineKey & allocatedSerials
  await assertSucceeds(
    ws(adminDb).collection("prcs").doc("prc_360_1").set({
      prcNo: "PRC/26-27/101",
      prcDate: "2026-12-28",
      targetDate: "2027-01-05",
      customerName: "Reliance Industries",
      soNo: "SO/26-27/101",
      productName: "25MM GATE VALVE",
      valveCategory: "FORGED",
      currentStage: "Machining",
      status: "IN_PROGRESS",
      allocationTarget: "SALES_ORDER",
      soLineKey: "SO/26-27/101#0",
      allocatedSerials: "G260001, G260002, G260003",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Store RM Issue allocated to SO & serials
  await assertSucceeds(
    ws(adminDb).collection("store_transactions").doc("rm_360_1").set({
      txnType: "RM_ISSUE",
      docNo: "RMI/26-27/101",
      txnDate: "2026-12-28",
      itemName: "SS316 BAR",
      prcNo: "PRC/26-27/101",
      qty: 12,
      allocationTarget: "SALES_ORDER",
      soNo: "SO/26-27/101",
      soLineKey: "SO/26-27/101#0",
      allocatedSerials: "G260001, G260002, G260003",
      status: "ISSUED",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Outsource Challan with V2V_TRANSFER tracking & SLA expectedReturnDate
  await assertSucceeds(
    ws(adminDb).collection("outsource_challans").doc("oc_v2v_2").set({
      challanNo: "VC/26-27/902",
      challanDate: "2026-12-28",
      expectedReturnDate: "2027-01-03",
      vendorName: "Precision Heat Treaters",
      prcNo: "PRC/26-27/101",
      productName: "25MM GATE VALVE",
      processName: "Heat Treatment",
      challanQty: 3,
      pendingQty: 3,
      status: "PENDING",
      allocationTarget: "SALES_ORDER",
      soNo: "SO/26-27/101",
      soLineKey: "SO/26-27/101#0",
      allocatedSerials: "G260001, G260002, G260003",
      transferType: "V2V_TRANSFER",
      sourceChallanId: "oc_v2v_1",
      sourceChallanNo: "VC/26-27/901",
      fromVendorName: "Shree Turning Works",
      carriedMaterialValue: 18500,
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valve serial record with serialMode and soLineKey
  await assertSucceeds(
    ws(adminDb).collection("valve_serials").doc("vs_g260001").set({
      serialNo: "G260001",
      prcNo: "PRC/26-27/101",
      soNo: "SO/26-27/101",
      customerName: "Reliance Industries",
      productName: "25MM GATE VALVE",
      bodyHeatNo: "HT-8812",
      bonnetHeatNo: "HT-8813",
      trimHeatNo: "HT-8814",
      hydroResult: "PASS",
      finalResult: "PASS",
      serialMode: "AUTO",
      soLineKey: "SO/26-27/101#0",
      memberUids: members,
      createdBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Purchase Manager (M without D) can Reverse a COMPLETED Indent back to APPROVED with remark
  await assertSucceeds(
    ws(purchDb).collection("purchase_orders").doc("ind_comp_1").set({
      docType: "INDENT",
      docNo: "IND/26-27/501",
      docDate: "2026-12-28",
      itemName: "SS316 BAR",
      status: "COMPLETED",
      memberUids: members,
      createdBy: purchUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ws(purchDb).collection("purchase_orders").doc("ind_comp_1").update({
      status: "APPROVED",
      remark: "Reversed stage to Approved",
      updatedByName: "Purchase Lead",
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("Maintenance writer can create/update Maintenance Dept INDENT and store STOCK_VERIFICATION enforces PENDING/VERIFIED enums", async () => {
  await seedMembers();
  const adminDb = adminContext().firestore();
  const maintUid = "maint_uid_001";
  const now = new Date(Date.now() - 2000);
  const members = [ADMIN_UID, STAFF_UID, VIEWER_UID, maintUid];
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(maintUid).set({
      uid: maintUid,
      empCode: "GVPL2009",
      email: "maint@gevalves.in",
      displayName: "Maint Engineer",
      role: "staff",
      department: "Maintenance",
      designation: "Engineer",
      active: true,
      permissions: {
        _mode: "CUSTOM",
        _granular: "1",
        Maintenance: "RW",
        Store: "RW",
      },
      memberUids: members,
      createdAt: now,
      updatedAt: now,
    });
  });
  const maintDb = testEnv.authenticatedContext(maintUid).firestore();

  // Maintenance user CAN raise and update Maintenance Dept spare INDENT even without Purchase write
  await assertSucceeds(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("m_ind_1").set({
      docType: "INDENT",
      docNo: "IND/MNT/26-27/1",
      docDate: "25-12-2026",
      partyName: "Maintenance Dept",
      refNo: "BD/26-27/1",
      itemName: "SKF 6205 Bearing",
      uom: "NOS",
      orderQty: 4,
      receiveQty: 0,
      pendingQty: 4,
      status: "PENDING",
      memberUids: members,
      createdBy: maintUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("m_ind_1").update({
      remark: "Updated spindle bearing qty spec",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Maintenance user CANNOT raise regular Purchase Order or supplier INDENT without Purchase write
  await assertFails(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("purchase_orders").doc("m_po_bad").set({
      docType: "PO",
      docNo: "PO/26-27/999",
      docDate: "25-12-2026",
      partyName: "ABC Bearings",
      itemName: "SKF 6205 Bearing",
      status: "PENDING",
      memberUids: members,
      createdBy: maintUid,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Store STOCK_VERIFICATION succeeds with PENDING and VERIFIED (admin) and fails with invalid PENDING_APPROVAL/APPROVED
  await assertSucceeds(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("sv_ok").set({
      txnType: "STOCK_VERIFICATION",
      docNo: "SV/26-27/10",
      txnDate: "25-12-2026",
      itemName: "SKF 6205 Bearing",
      uom: "NOS",
      qty: 12,
      stockBefore: 10,
      status: "PENDING",
      memberUids: members,
      createdBy: maintUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("sv_ok").update({
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    maintDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("sv_bad_pending").set({
      txnType: "STOCK_VERIFICATION",
      docNo: "SV/26-27/11",
      txnDate: "25-12-2026",
      itemName: "SKF 6205 Bearing",
      status: "PENDING_APPROVAL",
      memberUids: members,
      createdBy: maintUid,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("store_transactions").doc("sv_ok").update({
      status: "APPROVED",
      updatedAt: new Date(Date.now() - 300),
    })
  );
});












