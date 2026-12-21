import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  buildNpdRbacCapabilities,
  classifyEnquiryQueue,
  escapeNpdHtml,
  findEnquiryLinkedDocs,
  findMatchingNewEnquiryItems,
  formatNpdQty,
  nextNfReasonCode,
  validateNfReasonSave,
  validateNpdApproveDecision,
  validateNpdIndentHandoff,
  validateNpdQuotationHandoff,
  validateNpdRejectDecision,
  validateNpdReopenDecision,
  validateNpdSamplePrcHandoff,
} from '../src/lib/npdValidation';
import type { SalesLineItem } from '../src/lib/salesHelpers';
import type { ConfigMasterRecord, ItemRecord, PrcRecord, PurchaseDocRecord, SalesDocRecord } from '../src/types/erp';

const adminRbac = buildNpdRbacCapabilities({
  isAdmin: true,
  canApproveNpd: false,
  canModifyNpd: false,
  canWriteSales: false,
  canWriteProduction: false,
  canWritePurchase: false,
});

const npdApproverRbac = buildNpdRbacCapabilities({
  isAdmin: false,
  canApproveNpd: true,
  canModifyNpd: false,
  canWriteSales: true,
  canWriteProduction: true,
  canWritePurchase: true,
});

const viewerRbac = buildNpdRbacCapabilities({
  isAdmin: false,
  canApproveNpd: false,
  canModifyNpd: false,
  canWriteSales: false,
  canWriteProduction: false,
  canWritePurchase: false,
});

function makeEnquiry(overrides: Partial<SalesDocRecord> = {}): SalesDocRecord {
  return {
    id: 'enq-1',
    docType: 'ENQUIRY',
    docNo: 'SE/26-27/001',
    docDate: '10-04-2026',
    revNo: '00',
    customerName: 'Apex Valves',
    customerGstin: '',
    currency: 'INR',
    gstType: 'LOCAL',
    refNo: 'RFQ-10',
    refDate: '',
    deliveryDate: '20-05-2026',
    sourceDocId: '',
    sourceDocNo: '',
    feasibleStatus: 'PENDING',
    status: 'PENDING',
    itemsJson: '[]',
    subTotal: 0,
    freightAmount: 0,
    packingAmount: 0,
    cgstAmount: 0,
    sgstAmount: 0,
    igstAmount: 0,
    roundOffAmount: 0,
    netAmount: 0,
    termsAndConditions: '',
    approvedBy: '',
    approvedDate: '',
    createdByName: '',
    updatedByName: '',
    remark: '',
    memberUids: [],
    createdBy: 'u1',
    ...overrides,
  };
}

function makeLine(overrides: Partial<SalesLineItem> = {}): SalesLineItem {
  return {
    itemId: 'item-1',
    itemCode: 'GV-01',
    itemName: 'Gate Valve 2"',
    partDrgNo: 'DRG-1',
    materialGrade: 'WCB',
    hsnCode: '84818030',
    uom: 'NOS',
    fgWeightKg: 5,
    annualVol: 100,
    moqQty: 1,
    qty: 2.5,
    price: 0,
    toolCost: 5000,
    discPercent: 0,
    gstPercent: 18,
    revisionNo: 'R0',
    drawingReceipt: 'YES',
    deliveryDate: '',
    remark: '',
    feasibilityStatus: 'PENDING',
    estLeadTimeDays: 14,
    feasibilityNote: '',
    ...overrides,
  };
}

describe('npdValidation', () => {
  it('escapes HTML safely and formats decimal quantities without truncation', () => {
    assert.equal(escapeNpdHtml('<script>"A&B"</script>'), '&lt;script&gt;&quot;A&amp;B&quot;&lt;/script&gt;');
    assert.equal(formatNpdQty(2.5), '2.5');
    assert.equal(formatNpdQty(10.0), '10');
    assert.equal(formatNpdQty(1.255), '1.255');
  });

  it('classifies queue buckets and excludes CANCELLED from active queues', () => {
    assert.equal(classifyEnquiryQueue(makeEnquiry()), 'PENDING');
    assert.equal(classifyEnquiryQueue(makeEnquiry({ feasibleStatus: 'FEASIBLE' })), 'ACCEPTED');
    assert.equal(classifyEnquiryQueue(makeEnquiry({ feasibleStatus: 'NOT_FEASIBLE' })), 'REJECTED');
    assert.equal(classifyEnquiryQueue(makeEnquiry({ status: 'REGRETTED' })), 'REJECTED');
    assert.equal(classifyEnquiryQueue(makeEnquiry({ status: 'CANCELLED', feasibleStatus: 'FEASIBLE' })), 'CANCELLED');
  });

  it('computes clean NF reason sequence and validates RBAC and uniqueness', () => {
    const masters: ConfigMasterRecord[] = [
      { id: 'c1', masterType: 'NON_FEASIBILITY_REASON', code: 'NF - 004', name: 'No machine', status: 'ACTIVE' } as ConfigMasterRecord,
    ];
    assert.equal(nextNfReasonCode(masters), 'NF - 005');
    assert.equal(validateNfReasonSave({ code: 'NF - 005', name: 'Die missing', configMasters: masters, rbac: viewerRbac }).valid, false);
    assert.equal(validateNfReasonSave({ code: 'NF - 004', name: 'Duplicate code', configMasters: masters, rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNfReasonSave({ code: 'NF - 005', name: 'no machine', configMasters: masters, rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNfReasonSave({ code: 'NF - 005', name: 'Die missing', configMasters: masters, rbac: npdApproverRbac }).valid, true);
  });

  it('matches NEW_ENQUIRY items by ID first and deduplicates repeated lines', () => {
    const items = [
      { id: 'item-1', itemName: 'Gate Valve 2"', enquiryStatus: 'NEW_ENQUIRY' },
      { id: 'item-2', itemName: 'Ball Valve 1"', enquiryStatus: 'EXISTING' },
    ] as ItemRecord[];
    const lines = [makeLine({ itemId: 'item-1' }), makeLine({ itemId: 'item-1' }), makeLine({ itemId: 'item-2', itemName: 'Ball Valve 1"' })];
    const matched = findMatchingNewEnquiryItems(lines, items);
    assert.equal(matched.length, 1);
    assert.equal(matched[0].id, 'item-1');
  });

  it('validates approve decisions including partial warning, negative costing, and all-not-feasible block', () => {
    const enq = makeEnquiry();
    assert.equal(validateNpdApproveDecision({ enquiry: enq, lines: [makeLine()], rbac: viewerRbac }).valid, false);
    assert.equal(validateNpdApproveDecision({ enquiry: enq, lines: [makeLine({ toolCost: -1 })], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdApproveDecision({ enquiry: enq, lines: [makeLine({ estLeadTimeDays: -5 })], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdApproveDecision({ enquiry: enq, lines: [makeLine({ feasibilityStatus: 'NOT_FEASIBLE' })], rbac: npdApproverRbac }).valid, false);
    const partial = validateNpdApproveDecision({
      enquiry: enq,
      lines: [makeLine({ feasibilityStatus: 'FEASIBLE' }), makeLine({ itemId: 'i2', itemName: 'Check Valve', feasibilityStatus: 'NOT_FEASIBLE' })],
      rbac: npdApproverRbac,
    });
    assert.equal(partial.valid, true);
    assert.equal(partial.warnings.length, 1);
  });

  it('blocks rejecting enquiries with blank reason or active downstream links unless Admin overrides', () => {
    const enq = makeEnquiry({ feasibleStatus: 'FEASIBLE' });
    const qt = makeEnquiry({ id: 'qt-1', docType: 'QUOTATION', docNo: 'QT/26-27/001', sourceDocId: 'enq-1', status: 'PENDING' });
    assert.equal(validateNpdRejectDecision({ enquiry: enq, reason: '  ', salesDocs: [], prcs: [], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdRejectDecision({ enquiry: enq, reason: 'NF-001', salesDocs: [qt], prcs: [], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdRejectDecision({ enquiry: enq, reason: 'NF-001', salesDocs: [qt], prcs: [], rbac: adminRbac }).valid, false);
    assert.equal(
      validateNpdRejectDecision({ enquiry: enq, reason: 'NF-001', salesDocs: [qt], prcs: [], overrideReason: 'Customer withdrew spec', rbac: adminRbac }).valid,
      true
    );
  });

  it('restricts reopen strictly to Admin with mandatory reason', () => {
    const rejected = makeEnquiry({ feasibleStatus: 'NOT_FEASIBLE', status: 'REGRETTED' });
    assert.equal(validateNpdReopenDecision({ enquiry: rejected, reopenReason: 'Revised drawing', rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdReopenDecision({ enquiry: rejected, reopenReason: 'no', rbac: adminRbac }).valid, false);
    assert.equal(validateNpdReopenDecision({ enquiry: rejected, reopenReason: 'Drawing R2 received', rbac: adminRbac }).valid, true);
  });

  it('blocks duplicate Quotation, Sample PRC, and Purchase Indent handoffs', () => {
    const enq = makeEnquiry({ feasibleStatus: 'FEASIBLE' });
    const qt = makeEnquiry({ id: 'qt-1', docType: 'QUOTATION', docNo: 'QT/26-27/001', sourceDocId: 'enq-1', status: 'PENDING' });
    const prc = { id: 'p1', prcNo: 'PRC/26-27/001', soNo: 'SE/26-27/001', productName: 'Gate Valve 2"', mfgRoute: 'NPD', status: 'PLANNING', remark: '' } as PrcRecord;
    const indent = {
      id: 'ind-1',
      docType: 'INDENT',
      docNo: 'IND/26-27/001',
      quotNo: '',
      itemName: 'Gate Valve 2"',
      lineItemsText: 'Gate Valve 2" x 2',
      status: 'PENDING',
      remark: 'NPD Sample material indent for SE/26-27/001',
    } as PurchaseDocRecord;

    const links = findEnquiryLinkedDocs({ enquiry: enq, salesDocs: [enq, qt], prcs: [prc], purchaseDocs: [indent] });
    assert.equal(links.activeQuotation?.docNo, 'QT/26-27/001');
    assert.equal(links.activeSamplePrcs.length, 1);
    assert.equal(links.activeIndents.length, 1);

    assert.equal(validateNpdQuotationHandoff({ enquiry: enq, salesDocs: [qt], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdSamplePrcHandoff({ enquiry: enq, itemName: 'Gate Valve 2"', qty: 2, prcs: [prc], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdIndentHandoff({ enquiry: enq, itemName: 'Gate Valve 2"', qty: 2, purchaseDocs: [indent], rbac: npdApproverRbac }).valid, false);
    assert.equal(validateNpdSamplePrcHandoff({ enquiry: enq, itemName: 'Globe Valve 3"', qty: 1, prcs: [prc], rbac: npdApproverRbac }).valid, true);
  });
});
