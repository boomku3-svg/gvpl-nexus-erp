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

  // 4. Store Inspection (Pending -> Completed with OK/Rejected qty)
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
      rejectedQty: 20,
      status: "COMPLETED",
      remark: "20 pcs surface porosity",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5. Multi-item Out Challan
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
      status: "ISSUED",
      remark: "Returnable jobwork challan",
      memberUids: members,
      createdBy: STAFF_UID,
      createdAt: now,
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

  // Active staff can read ai_config/main to use shared workspace AI
  await assertSucceeds(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").get()
  );

  // Non-admin staff cannot overwrite ai_config/main
  await assertFails(
    staffDb.collection("workspaces").doc(WORKSPACE_ID).collection("ai_config").doc("main").update({
      sharedApiKey: "AIzaSyTamperedKey",
      updatedAt: new Date(Date.now() - 500),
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










