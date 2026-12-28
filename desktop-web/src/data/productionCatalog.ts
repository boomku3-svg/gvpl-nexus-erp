import type {
  BomDefinitionRecord,
  ConfigMasterRecord,
  DispatchRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PrcRecord,
  ProcessLogRecord,
  PurchaseDocRecord,
  QcRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../types/erp';
import { computeIndianFy, nextFyScopedDocNo } from '../lib/financialYear';
import { parseBomLines, parseGroupNames } from '../lib/imageThumb';
import { findWorkbenchBomForItem, parseItemWorkbench } from '../lib/itemWorkbench';
import { effectiveDispatchType, parseChallanBatches, parsePackingBatches, parseSalesLines } from '../lib/salesHelpers';
import { parsePurchaseLineItems } from './purchaseCatalog';
import { effectiveQcModule } from '../lib/qualityHelpers';

export const GVPL_STAGE_ORDER: string[] = [
  'Final Inspection',
  'Cutting',
  'Forging',
  'Shot Blasting',
  'Heat Treatment',
  'Electro Polishing',
  'Ruff Machining',
  'Finish Machining',
  'Drilling',
  'VMC Machining',
  'Welding',
  'Phosphating',
  'Radiography',
  'MPI',
  'UT',
  'DP',
  'PMI',
  'Assembly',
  'Testing',
];

export interface ProductionProcessSeed {
  id: string;
  code: string;
  name: string;
  category: 'Machining' | 'Forging' | 'Other';
  lineInspection: boolean;
  remark: string;
}

export const GVPL_DEFAULT_PROCESSES: ProductionProcessSeed[] = [
  { id: 'proc_cutting', code: 'PRC-01', name: 'Cutting', category: 'Other', lineInspection: false, remark: 'Raw bar cutting' },
  { id: 'proc_forging', code: 'PRC-02', name: 'Forging', category: 'Forging', lineInspection: true, remark: 'Closed die forging' },
  { id: 'proc_shot_blasting', code: 'PRC-03', name: 'Shot Blasting', category: 'Other', lineInspection: false, remark: 'Surface descaling' },
  { id: 'proc_heat_treatment', code: 'PRC-04', name: 'Heat Treatment', category: 'Other', lineInspection: true, remark: 'Normalizing / solution annealing' },
  { id: 'proc_electro_polishing', code: 'PRC-05', name: 'Electro Polishing', category: 'Other', lineInspection: false, remark: 'Surface finishing' },
  { id: 'proc_ruff_machining', code: 'PRC-06', name: 'Ruff Machining', category: 'Machining', lineInspection: true, remark: 'CNC rough turning' },
  { id: 'proc_finish_machining', code: 'PRC-07', name: 'Finish Machining', category: 'Machining', lineInspection: true, remark: 'CNC precision finish' },
  { id: 'proc_drilling', code: 'PRC-08', name: 'Drilling', category: 'Machining', lineInspection: true, remark: 'Flange / bonnet hole drilling' },
  { id: 'proc_vmc_machining', code: 'PRC-09', name: 'VMC Machining', category: 'Machining', lineInspection: true, remark: 'Multi-axis VMC profiling' },
  { id: 'proc_welding', code: 'PRC-10', name: 'Welding', category: 'Other', lineInspection: true, remark: 'Stellite / hardfacing / BW weld' },
  { id: 'proc_phosphating', code: 'PRC-11', name: 'Phosphating', category: 'Other', lineInspection: false, remark: 'Anti-rust coating' },
  { id: 'proc_radiography', code: 'PRC-12', name: 'Radiography', category: 'Other', lineInspection: true, remark: 'NDT RT examination' },
  { id: 'proc_mpi', code: 'PRC-13', name: 'MPI', category: 'Other', lineInspection: true, remark: 'Magnetic particle NDT' },
  { id: 'proc_ut', code: 'PRC-14', name: 'UT', category: 'Other', lineInspection: true, remark: 'Ultrasonic NDT' },
  { id: 'proc_dp', code: 'PRC-15', name: 'DP', category: 'Other', lineInspection: true, remark: 'Dye penetrant NDT' },
  { id: 'proc_pmi', code: 'PRC-16', name: 'PMI', category: 'Other', lineInspection: true, remark: 'Positive material identification' },
  { id: 'proc_assembly', code: 'PRC-17', name: 'Assembly', category: 'Other', lineInspection: true, remark: 'Valve sub-assembly & torque' },
  { id: 'proc_testing', code: 'PRC-18', name: 'Testing', category: 'Other', lineInspection: true, remark: 'API 598 hydro & pneumatic test' },
];

export interface ProductionReasonSeed {
  id: string;
  masterType: 'REJECTION_REASON' | 'IDLE_REASON' | 'REWORK_REASON' | 'NON_FEASIBILITY_REASON';
  code: string;
  name: string;
}

export const GVPL_DEFAULT_REASONS: ProductionReasonSeed[] = [
  { id: 'rsn_rj_001', masterType: 'REJECTION_REASON', code: 'RJ - 001', name: 'U/S' },
  { id: 'rsn_rj_002', masterType: 'REJECTION_REASON', code: 'RJ - 002', name: 'O/S' },
  { id: 'rsn_rj_003', masterType: 'REJECTION_REASON', code: 'RJ - 003', name: 'Dent' },
  { id: 'rsn_rj_004', masterType: 'REJECTION_REASON', code: 'RJ - 004', name: 'Scratch' },
  { id: 'rsn_rj_005', masterType: 'REJECTION_REASON', code: 'RJ - 005', name: 'Crack' },
  { id: 'rsn_rj_006', masterType: 'REJECTION_REASON', code: 'RJ - 006', name: 'Dented' },
  { id: 'rsn_rj_007', masterType: 'REJECTION_REASON', code: 'RJ - 007', name: 'Material' },
  { id: 'rsn_rj_008', masterType: 'REJECTION_REASON', code: 'RJ - 008', name: 'Scaling' },
  { id: 'rsn_rj_009', masterType: 'REJECTION_REASON', code: 'RJ - 009', name: 'Flat/Thinness' },
  { id: 'rsn_rj_010', masterType: 'REJECTION_REASON', code: 'RJ - 010', name: 'Bending' },
  { id: 'rsn_rj_011', masterType: 'REJECTION_REASON', code: 'RJ - 011', name: 'Out Round' },
  { id: 'rsn_rj_012', masterType: 'REJECTION_REASON', code: 'RJ - 012', name: 'Cutting Damage' },
  { id: 'rsn_rj_013', masterType: 'REJECTION_REASON', code: 'RJ - 013', name: 'Shrinkage - Forging' },
  { id: 'rsn_rj_014', masterType: 'REJECTION_REASON', code: 'RJ - 014', name: 'Finish N/G' },
  { id: 'rsn_rj_015', masterType: 'REJECTION_REASON', code: 'RJ - 015', name: 'Weight U/S' },
  { id: 'rsn_rj_016', masterType: 'REJECTION_REASON', code: 'RJ - 016', name: 'Thread N/G' },
  { id: 'rsn_rj_017', masterType: 'REJECTION_REASON', code: 'RJ - 017', name: 'Porosity / Blow Hole' },
  { id: 'rsn_idl_001', masterType: 'IDLE_REASON', code: 'ID - 001', name: 'Power Failure' },
  { id: 'rsn_idl_002', masterType: 'IDLE_REASON', code: 'ID - 002', name: 'Tool Change / Setting' },
  { id: 'rsn_idl_003', masterType: 'IDLE_REASON', code: 'ID - 003', name: 'Material Waiting' },
  { id: 'rsn_idl_004', masterType: 'IDLE_REASON', code: 'ID - 004', name: 'Machine Breakdown' },
  { id: 'rsn_rwk_001', masterType: 'REWORK_REASON', code: 'RW - 001', name: 'Seat Lapping Rework' },
  { id: 'rsn_rwk_002', masterType: 'REWORK_REASON', code: 'RW - 002', name: 'Thread Chasing' },
  { id: 'rsn_rwk_003', masterType: 'REWORK_REASON', code: 'RW - 003', name: 'Hydro Leak Re-Assembly' },
  { id: 'rsn_nf_001', masterType: 'NON_FEASIBILITY_REASON', code: 'NF - 001', name: 'Manufacturing facility not available.' },
  { id: 'rsn_nf_002', masterType: 'NON_FEASIBILITY_REASON', code: 'NF - 002', name: 'Critical Parts' },
  { id: 'rsn_nf_003', masterType: 'NON_FEASIBILITY_REASON', code: 'NF - 003', name: "Customer's stringent requirement" },
  { id: 'rsn_nf_004', masterType: 'NON_FEASIBILITY_REASON', code: 'NF - 004', name: 'Not suitable for our machines.' },
];

export function authenticGvplSamplePrcs(): Array<Omit<PrcRecord, 'memberUids' | 'createdBy'>> {
  return [
    {
      id: 'prc_gvpl_16',
      prcNo: 'PRC/26-27/16',
      prcDate: '11-12-2026',
      targetDate: '25-12-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '25MM GLOBE BONNET A-105',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE005',
      heatNo: 'HT-A105-16',
      qty: 500,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: 'Cutting',
      pendingQcQty: 0,
      stageStockQty: 500,
      status: 'PLANNING',
      revisionNo: 'R0',
      instruction: 'Standard A-105 forging route',
      remark: '',
      orderValue: 85000,
    },
    {
      id: 'prc_gvpl_15',
      prcNo: 'PRC/26-27/15',
      prcDate: '11-12-2026',
      targetDate: '25-12-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '25MM GLOBE BODY 800# A-105 SOCKET WELD',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE004',
      heatNo: 'HT-A105-15',
      qty: 500,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: 'Cutting',
      pendingQcQty: 0,
      stageStockQty: 500,
      status: 'PLANNING',
      revisionNo: 'R0',
      instruction: 'SW Ends ASME B16.11',
      remark: '',
      orderValue: 120000,
    },
    {
      id: 'prc_gvpl_14',
      prcNo: 'PRC/26-27/14',
      prcDate: '11-12-2026',
      targetDate: '25-12-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '25MM RB GLOBE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CG002',
      heatNo: 'HT-A105-14',
      qty: 500,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: 'Assembly',
      pendingQcQty: 0,
      stageStockQty: 500,
      status: 'PLANNING',
      revisionNo: 'R0',
      instruction: 'API 602 / API 598 testing mandatory',
      remark: '',
      orderValue: 425000,
    },
    {
      id: 'prc_gvpl_11',
      prcNo: 'PRC/26-27/11',
      prcDate: '22-07-2026',
      targetDate: '22-07-2026',
      customerName: 'JAIN ENTERPRISE',
      soNo: 'SO/26-27/11',
      soDate: '18-07-2026',
      custPoNo: 'JE-2026-88',
      productName: '15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CG002',
      heatNo: 'HT-A105-11',
      qty: 480,
      completedQty: 190,
      rejectedQty: 0,
      currentStage: 'Assembly',
      pendingQcQty: 190,
      stageStockQty: 290,
      status: 'IN_PROGRESS',
      revisionNo: 'R0',
      instruction: 'PACKING LOOSE',
      remark: 'PACKING LOOSE',
      orderValue: 384000,
    },
    {
      id: 'prc_gvpl_9',
      prcNo: 'PRC/26-27/9',
      prcDate: '24-06-2026',
      targetDate: '24-06-2026',
      customerName: 'HAWA ENGINEERS LTD.',
      soNo: 'SO/26-27/09',
      soDate: '20-06-2026',
      custPoNo: 'HEL/26/401',
      productName: '15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE002',
      heatNo: 'HT-A105-09',
      qty: 102,
      completedQty: 0,
      rejectedQty: 0,
      currentStage: 'Cutting',
      pendingQcQty: 0,
      stageStockQty: 102,
      status: 'PLANNING',
      revisionNo: 'R0',
      instruction: 'IBR Witness required',
      remark: '',
      orderValue: 96000,
    },
    {
      id: 'prc_gvpl_6',
      prcNo: 'PRC/26-27/6',
      prcDate: '23-06-2026',
      targetDate: '23-06-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '15MM BODY 800# A-105',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE002',
      heatNo: 'HT-A105-06',
      qty: 600,
      completedQty: 418,
      rejectedQty: 0,
      currentStage: 'Cutting',
      pendingQcQty: 0,
      stageStockQty: 182,
      status: 'IN_PROGRESS',
      revisionNo: 'R0',
      instruction: 'Cutting -> Forging -> Shot Blasting',
      remark: '',
      orderValue: 92000,
    },
    {
      id: 'prc_gvpl_5',
      prcNo: 'PRC/26-27/5',
      prcDate: '23-06-2026',
      targetDate: '23-06-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '25MM BONNET 800# A-105',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE001',
      heatNo: 'HT-A105-05',
      qty: 600,
      completedQty: 600,
      rejectedQty: 0,
      currentStage: 'Shot Blasting',
      pendingQcQty: 0,
      stageStockQty: 600,
      status: 'IN_PROGRESS',
      revisionNo: 'R0',
      instruction: 'Drop forging at Siddheshwar Technoforge',
      remark: '',
      orderValue: 47625,
    },
    {
      id: 'prc_gvpl_2',
      prcNo: 'PRC/26-27/2',
      prcDate: '19-05-2026',
      targetDate: '19-05-2026',
      customerName: 'SELF',
      soNo: '',
      soDate: '',
      custPoNo: '',
      productName: '25MM BONNET 800# A-105',
      valveCategory: 'FORGED',
      mfgRoute: 'REGULAR',
      prcType: 'REGULAR',
      batchNo: 'CE001',
      heatNo: 'HT-A105-02',
      qty: 100,
      completedQty: 100,
      rejectedQty: 0,
      currentStage: 'Final Inspection',
      pendingQcQty: 0,
      stageStockQty: 100,
      status: 'COMPLETED',
      revisionNo: 'R0',
      instruction: 'Completed stock batch',
      remark: '',
      orderValue: 18000,
    },
  ];
}

export function authenticGvplSampleChallans(): Array<Omit<OutsourceChallanRecord, 'memberUids' | 'createdBy'>> {
  return [
    {
      id: 'vc_gvpl_5',
      challanNo: 'VC/26-27/5',
      challanDate: '23-07-2026',
      deliveryDate: '28-07-2026',
      vendorName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
      prcNo: 'PRC/26-27/6',
      productName: '15MM BODY 800# A-105',
      processName: 'Forging',
      batchNo: 'CE002',
      hsnCode: '73261990',
      materialGrade: 'ASTM A 105',
      descriptionOfGoods: 'Forged Artical',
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
      nextProcess: 'Shot Blasting',
      nextProcessQty: 600,
      netWeightBefore: 0,
      scrapWeight: 0,
      processLost: 0,
      netWeightAfter: 0,
      transportName: 'CHAUDHARY PARCEL',
      vehicleNo: '',
      status: 'COMPLETED',
      remark: '',
    },
    {
      id: 'vc_gvpl_4',
      challanNo: 'VC/26-27/4',
      challanDate: '23-07-2026',
      deliveryDate: '28-07-2026',
      vendorName: 'SIDDHESHWAR TECHNOFORGE PVT. LTD.',
      prcNo: 'PRC/26-27/5',
      productName: '25MM BONNET 800# A-105',
      processName: 'Forging',
      batchNo: 'CE001',
      hsnCode: '73261990',
      materialGrade: 'ASTM A 105',
      descriptionOfGoods: 'Forged Artical',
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
      nextProcess: 'Shot Blasting',
      nextProcessQty: 600,
      netWeightBefore: 0,
      scrapWeight: 0,
      processLost: 0,
      netWeightAfter: 0,
      transportName: 'CHAUDHARY PARCEL',
      vehicleNo: '',
      status: 'COMPLETED',
      remark: '',
    },
    {
      id: 'vc_gvpl_3',
      challanNo: 'VC/26-27/3',
      challanDate: '23-06-2026',
      deliveryDate: '28-06-2026',
      vendorName: 'RADHARAMAN INDUTRIES',
      prcNo: 'PRC/26-27/6',
      productName: '15MM BODY 800# A-105',
      processName: 'Cutting',
      batchNo: 'CE002',
      hsnCode: '73261990',
      materialGrade: 'ASTM A 105',
      descriptionOfGoods: 'Forged Artical',
      challanQty: 600,
      okQty: 600,
      rejQty: 0,
      wpReturnQty: 0,
      pendingQty: 0,
      rate: 2.25,
      approxRate: 1350,
      materialWeight: 0.996,
      materialPrice: 77,
      preProcessCost: 1350,
      materialValue: 50003.8,
      nextProcess: 'Forging',
      nextProcessQty: 600,
      netWeightBefore: 597.6,
      scrapWeight: 0,
      processLost: 0,
      netWeightAfter: 597.6,
      transportName: 'CHAUDHARY PARCEL',
      vehicleNo: '',
      status: 'COMPLETED',
      remark: '',
    },
  ];
}

export interface OrderDemandRow {
  id: string;
  itemName: string;
  itemCode: string;
  itemType: string;
  totalDemand: number;
  mrpQty: number;
  prodFinish: number;
  rtdQty: number;
  shortageQty: number;
}

export interface MrpDemandBreakdownEntry {
  sourceType: 'DIRECT_SO' | 'MIN_STOCK' | 'BOM_EXPLOSION';
  refDoc: string;
  label: string;
  qty: number;
}

export interface MrpForecastRow {
  id: string;
  itemName: string;
  itemCode: string;
  itemType: string;
  uom: string;
  materialGrade: string;
  hsnCode: string;
  price: number;
  directDemand: number;
  bomDemand: number;
  demand: number;
  availableStock: number;
  wipStock: number;
  prGenerated: number;
  pendingPo: number;
  netBalance: number;
  netShortage: number;
  demandBreakdown: MrpDemandBreakdownEntry[];
}

export interface PrcRequiredMaterialLine {
  itemName: string;
  itemCode: string;
  itemType: string;
  uom: string;
  qtyPerPc: number;
  requiredQty: number;
  issuedQty: number;
  heatBatchNo: string;
  requiredInProcess: string;
  remark: string;
  rackBin?: string;
  pickedBy?: string;
  pickedAt?: string;
}

export interface PrcProcessStep {
  seq: number;
  processName: string;
  isInitial: boolean;
  isOutsource: boolean;
  completedQty: number;
  enabled?: boolean;
  preferredVendor?: string;
  slaDays?: number;
}

export interface StageBoardCard {
  stageName: string;
  inQty: number;
  okQty: number;
  pendingQc: number;
  pending: number;
  stock: number;
  activePrcCount: number;
}

function computeLiveOpenDemandDetails(
  salesDocs: SalesDocRecord[],
  dispatches: DispatchRecord[] = []
): {
  totals: Map<string, number>;
  entriesByItem: Map<string, MrpDemandBreakdownEntry[]>;
} {
  const dispatchedBySoItem = new Map<string, number>();
  dispatches.forEach((dc) => {
    if (effectiveDispatchType(dc) !== 'DELIVERY_CHALLAN') return;
    if (!dc.soNo || String(dc.status || '').toUpperCase() === 'CANCELLED') return;
    const soKey = dc.soNo.trim().toLowerCase();
    const lines = parseSalesLines(dc.itemsJson);
    if (lines.length > 0) {
      lines.forEach((ln) => {
        const k = `${soKey}::${ln.itemName.trim().toLowerCase()}`;
        dispatchedBySoItem.set(k, (dispatchedBySoItem.get(k) || 0) + Math.max(0, Number(ln.qty) || 0));
      });
    } else if (dc.productName && (Number(dc.totalQty) || 0) > 0) {
      const k = `${soKey}::${dc.productName.trim().toLowerCase()}`;
      dispatchedBySoItem.set(k, (dispatchedBySoItem.get(k) || 0) + Math.max(0, Number(dc.totalQty) || 0));
    }
  });

  const totals = new Map<string, number>();
  const entriesByItem = new Map<string, MrpDemandBreakdownEntry[]>();
  salesDocs.forEach((so) => {
    if (String(so.docType || '').toUpperCase() !== 'SALES_ORDER') return;
    const st = String(so.status || '').toUpperCase();
    if (st !== 'PENDING' && st !== 'APPROVED' && st !== 'OPEN') return;
    const soKey = so.docNo.trim().toLowerCase();
    const orderedByItem = new Map<string, number>();
    parseSalesLines(so.itemsJson).forEach((ln) => {
      const iKey = ln.itemName.trim().toLowerCase();
      if (!iKey) return;
      orderedByItem.set(iKey, (orderedByItem.get(iKey) || 0) + Math.max(0, Number(ln.qty) || 0));
    });
    orderedByItem.forEach((orderedQty, iKey) => {
      const dispatchedQty = dispatchedBySoItem.get(`${soKey}::${iKey}`) || 0;
      const openQty = Math.max(0, orderedQty - dispatchedQty);
      if (openQty > 0.001) {
        totals.set(iKey, (totals.get(iKey) || 0) + openQty);
        const list = entriesByItem.get(iKey) || [];
        list.push({
          sourceType: 'DIRECT_SO',
          refDoc: so.docNo,
          label: `Direct Sales Order ${so.docNo}`,
          qty: openQty,
        });
        entriesByItem.set(iKey, list);
      }
    });
  });
  return { totals, entriesByItem };
}

export function computeLiveOpenDemandByItem(
  salesDocs: SalesDocRecord[],
  dispatches: DispatchRecord[] = []
): Map<string, number> {
  return computeLiveOpenDemandDetails(salesDocs, dispatches).totals;
}

function buildPackedAndDispatchedBatchMaps(dispatches: DispatchRecord[]) {
  const packedByBatch = new Map<string, number>();
  const dispatchedByBatch = new Map<string, number>();
  dispatches.forEach((d) => {
    if (String(d.status || '').toUpperCase() === 'CANCELLED') return;
    const type = effectiveDispatchType(d);
    if (type === 'PACKING') {
      const rows = parsePackingBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.packingQty) || 0) > 0) {
            packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(r.packingQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    } else if (type === 'DELIVERY_CHALLAN') {
      const rows = parseChallanBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.boxQty) || 0) > 0) {
            dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(r.boxQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    }
  });
  return { packedByBatch, dispatchedByBatch };
}

export function computeOrderDemandRows(
  items: ItemRecord[],
  prcs: PrcRecord[],
  options?: {
    salesDocs?: SalesDocRecord[];
    dispatches?: DispatchRecord[];
  }
): OrderDemandRow[] {
  const liveSalesDocs = options?.salesDocs;
  const liveDispatches = options?.dispatches || [];
  const liveOpenDemandByItem = liveSalesDocs ? computeLiveOpenDemandByItem(liveSalesDocs, liveDispatches) : null;
  const { packedByBatch, dispatchedByBatch } = buildPackedAndDispatchedBatchMaps(liveDispatches);

  const openPrcRemaining = (p: PrcRecord): number => {
    if (p.status !== 'PLANNING' && p.status !== 'IN_PROGRESS' && p.status !== 'ON_HOLD') return 0;
    const prcKey = String(p.prcNo || '').trim().toLowerCase();
    const batchKey = String(p.batchNo || '').trim().toLowerCase();
    const packed = Math.max(packedByBatch.get(prcKey) || 0, batchKey ? packedByBatch.get(batchKey) || 0 : 0);
    const dispatched = Math.max(
      dispatchedByBatch.get(prcKey) || 0,
      batchKey ? dispatchedByBatch.get(batchKey) || 0 : 0
    );
    const fulfilled = Math.max(Number(p.completedQty || 0), packed, dispatched);
    return Math.max(0, Number(p.qty || 0) - fulfilled);
  };

  const fgItems = items.filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH');
  return fgItems.map((it) => {
    const key = it.itemName.trim().toLowerCase();
    const matchingPrcs = prcs.filter((p) => p.productName.trim().toLowerCase() === key);
    const activeWip = matchingPrcs.reduce((acc, p) => acc + openPrcRemaining(p), 0);
    const prodFinish = matchingPrcs.reduce((acc, p) => acc + Number(p.completedQty || 0), 0);
    const rtdQty = Number(it.stockQty || 0);
    const openSoDemand = liveOpenDemandByItem ? liveOpenDemandByItem.get(key) || 0 : Number(it.demandQty || 0);
    const totalDemand = Math.max(openSoDemand, Number(it.minStockQty || 0));
    const mrpQty = activeWip;
    const shortageQty = Math.max(0, totalDemand - (rtdQty + mrpQty));
    return {
      id: it.id,
      itemName: it.itemName,
      itemCode: it.itemCode,
      itemType: it.itemType,
      totalDemand,
      mrpQty,
      prodFinish,
      rtdQty,
      shortageQty,
    };
  });
}

export function computeMrpRows(
  items: ItemRecord[],
  prcs: PrcRecord[],
  purchaseDocs: PurchaseDocRecord[],
  storeTxns: StoreTxnRecord[],
  options?: {
    legacySubstringMatch?: boolean;
    salesDocs?: SalesDocRecord[];
    dispatches?: DispatchRecord[];
    bomDefinitions?: BomDefinitionRecord[];
  }
): MrpForecastRow[] {
  const legacySubstring = Boolean(options?.legacySubstringMatch);
  const liveSalesDocs = options?.salesDocs;
  const liveDispatches = options?.dispatches || [];
  const bomDefinitions = options?.bomDefinitions || [];

  // Live open Sales Order demand (strictly 0 for COMPLETED / SHORT_CLOSED / CANCELLED SOs)
  const liveDemandDetails = liveSalesDocs
    ? computeLiveOpenDemandDetails(liveSalesDocs, liveDispatches)
    : { totals: new Map<string, number>(), entriesByItem: new Map<string, MrpDemandBreakdownEntry[]>() };
  const liveOpenDemandByItem = liveDemandDetails.totals;

  // Packed / dispatched quantities keyed by PRC / batchNo so fulfilled PRCs drop out of WIP demand
  const packedByBatch = new Map<string, number>();
  const dispatchedByBatch = new Map<string, number>();
  liveDispatches.forEach((d) => {
    if (String(d.status || '').toUpperCase() === 'CANCELLED') return;
    const type = effectiveDispatchType(d);
    if (type === 'PACKING') {
      const rows = parsePackingBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.packingQty) || 0) > 0) {
            packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(r.packingQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        packedByBatch.set(bk, (packedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    } else if (type === 'DELIVERY_CHALLAN') {
      const rows = parseChallanBatches(d.batchDetailsJson);
      if (rows.length > 0) {
        rows.forEach((r) => {
          const bk = String(r.batchNo || '').trim().toLowerCase();
          if (bk && (Number(r.boxQty) || 0) > 0) {
            dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(r.boxQty));
          }
        });
      } else if (d.prcNo && (Number(d.totalQty) || 0) > 0) {
        const bk = d.prcNo.trim().toLowerCase();
        dispatchedByBatch.set(bk, (dispatchedByBatch.get(bk) || 0) + Number(d.totalQty));
      }
    }
  });

  const openPrcRemaining = (p: PrcRecord): number => {
    if (p.status !== 'PLANNING' && p.status !== 'IN_PROGRESS' && p.status !== 'ON_HOLD') return 0;
    const prcKey = String(p.prcNo || '').trim().toLowerCase();
    const batchKey = String(p.batchNo || '').trim().toLowerCase();
    const packed = Math.max(packedByBatch.get(prcKey) || 0, batchKey ? packedByBatch.get(batchKey) || 0 : 0);
    const dispatched = Math.max(
      dispatchedByBatch.get(prcKey) || 0,
      batchKey ? dispatchedByBatch.get(batchKey) || 0 : 0
    );
    const fulfilled = Math.max(Number(p.completedQty || 0), packed, dispatched);
    return Math.max(0, Number(p.qty || 0) - fulfilled);
  };

  // Explode PRODUCT_GROUP BOM & Item Workbench BOM from Finish Goods / Semi-Finish demand or open PRCs into component demand
  const bomByGroup = new Map<string, ReturnType<typeof parseBomLines>>();
  items
    .filter((i) => i.itemType === 'PRODUCT_GROUP' && i.bomSummary)
    .forEach((grp) => {
      bomByGroup.set(grp.itemName.trim().toLowerCase(), parseBomLines(grp.bomSummary));
    });

  const bomComponentDemand = new Map<string, number>();
  const bomBreakdownByComp = new Map<string, MrpDemandBreakdownEntry[]>();
  items
    .filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH')
    .forEach((fg) => {
      const attachedGroups = parseGroupNames(fg.groupName);
      const groupLines = attachedGroups.flatMap((g) => bomByGroup.get(g.toLowerCase()) || []);
      const directLines = parseBomLines(fg.bomSummary);
      const wbBom = bomDefinitions.length > 0 ? findWorkbenchBomForItem(fg, bomDefinitions) : null;
      const wbLines = wbBom
        ? parseItemWorkbench(wbBom.workbenchJson, fg, wbBom, items, [])
            .bomMaterials.map((m) => ({ itemName: m.componentName.trim(), qty: Number(m.requiredQty ?? 0) }))
            .filter((m) => Boolean(m.itemName))
        : [];
      const seenComponents = new Set<string>();
      const combinedLines: Array<{ itemName: string; qty: number }> = [];
      (wbLines.length > 0 ? wbLines : directLines).forEach((ln) => {
        const k = ln.itemName.trim().toLowerCase();
        if (k && !seenComponents.has(k)) {
          seenComponents.add(k);
          combinedLines.push({ itemName: ln.itemName, qty: Number(ln.qty) || 0 });
        }
      });
      groupLines.forEach((ln) => {
        const k = ln.itemName.trim().toLowerCase();
        if (k && !seenComponents.has(k)) {
          seenComponents.add(k);
          combinedLines.push({ itemName: ln.itemName, qty: Number(ln.qty) || 0 });
        }
      });
      if (combinedLines.length === 0) return;

      const fgKey = fg.itemName.trim().toLowerCase();
      const fgWip = prcs
        .filter((p) => p.productName.trim().toLowerCase() === fgKey)
        .reduce((acc, p) => acc + openPrcRemaining(p), 0);
      const fgOpenSoDemand = liveSalesDocs ? liveOpenDemandByItem.get(fgKey) || 0 : Number(fg.demandQty || 0);
      const baseDemand = Math.max(fgOpenSoDemand, Number(fg.minStockQty || 0));
      const parentNetNeed = Math.max(fgWip, Math.max(0, baseDemand - Number(fg.stockQty || 0)));
      if (parentNetNeed <= 0) return;

      combinedLines.forEach((ln) => {
        const compKey = ln.itemName.trim().toLowerCase();
        const rawQty = Number(ln.qty);
        const perUnit = Number.isFinite(rawQty) ? Math.max(0, rawQty) : 0;
        if (!compKey || perUnit <= 0) return;
        const explodedQty = parentNetNeed * perUnit;
        bomComponentDemand.set(compKey, (bomComponentDemand.get(compKey) || 0) + explodedQty);
        const list = bomBreakdownByComp.get(compKey) || [];
        list.push({
          sourceType: 'BOM_EXPLOSION',
          refDoc: fg.itemCode || fg.itemName,
          label: `BOM for ${fg.itemName} (${parentNetNeed} x ${perUnit})`,
          qty: explodedQty,
        });
        bomBreakdownByComp.set(compKey, list);
      });
    });

  const planningItems = items.filter((i) => i.itemType !== 'PRODUCT_GROUP');
  return planningItems.map((it) => {
    const key = it.itemName.trim().toLowerCase();
    const wipStock = prcs
      .filter((p) => p.productName.trim().toLowerCase() === key)
      .reduce((acc, p) => acc + openPrcRemaining(p), 0);

    let prGenerated = 0;
    let pendingPo = 0;
    purchaseDocs.forEach((d) => {
      if (d.docType === 'INDENT' && d.status === 'PENDING') {
        if (legacySubstring) {
          if (d.itemName.trim().toLowerCase().includes(key)) {
            prGenerated += Number(d.orderQty || 0);
          }
        } else {
          const lines = parsePurchaseLineItems(d);
          lines.forEach((ln) => {
            if (ln.itemName.trim().toLowerCase() === key) {
              prGenerated += Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0));
            }
          });
        }
      } else if (d.docType === 'PO' && (d.status === 'PENDING' || d.status === 'APPROVED')) {
        if (legacySubstring) {
          if (d.itemName.trim().toLowerCase().includes(key)) {
            pendingPo += Math.max(0, Number(d.pendingQty || d.orderQty - d.receiveQty || 0));
          }
        } else {
          const lines = parsePurchaseLineItems(d);
          lines.forEach((ln) => {
            if (ln.itemName.trim().toLowerCase() === key && !ln.shortClosed) {
              pendingPo += Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0));
            }
          });
        }
      }
    });

    // Live stock uses authoritative Item Master stockQty synced across all Store transactions
    const availableStock = Math.max(0, Number(it.stockQty || 0));
    const itemOpenSoDemand = liveSalesDocs ? liveOpenDemandByItem.get(key) || 0 : Number(it.demandQty || 0);
    const minStock = Math.max(0, Number(it.minStockQty || 0));
    const directDemand = Math.max(itemOpenSoDemand, minStock);
    const bomDemand = bomComponentDemand.get(key) || 0;
    const demand = directDemand + bomDemand;
    const totalSupply = availableStock + wipStock + prGenerated + pendingPo;
    const netBalance = totalSupply - demand;
    const netShortage = Math.max(0, -netBalance);

    const demandBreakdown: MrpDemandBreakdownEntry[] = [];
    if (liveSalesDocs && itemOpenSoDemand >= minStock) {
      const soEntries = liveDemandDetails.entriesByItem.get(key) || [];
      demandBreakdown.push(...soEntries);
    } else if (!liveSalesDocs && itemOpenSoDemand > 0 && itemOpenSoDemand >= minStock) {
      demandBreakdown.push({
        sourceType: 'DIRECT_SO',
        refDoc: it.itemCode || it.itemName,
        label: 'Direct Item Demand',
        qty: itemOpenSoDemand,
      });
    } else if (minStock > 0) {
      demandBreakdown.push({
        sourceType: 'MIN_STOCK',
        refDoc: it.itemCode || 'MIN',
        label: 'Minimum Safety Stock Level',
        qty: minStock,
      });
    }
    const bomEntries = bomBreakdownByComp.get(key) || [];
    demandBreakdown.push(...bomEntries);

    return {
      id: it.id,
      itemName: it.itemName,
      itemCode: it.itemCode,
      itemType: it.itemType,
      uom: it.uom || 'NOS',
      materialGrade: it.materialGrade || '',
      hsnCode: it.hsnCode || '',
      price: Number(it.price || 0),
      directDemand,
      bomDemand,
      demand,
      availableStock,
      wipStock,
      prGenerated,
      pendingPo,
      netBalance,
      netShortage,
      demandBreakdown,
    };
  });
}

export function parsePrcRequiredMaterials(rawJson?: string): PrcRequiredMaterialLine[] {
  if (!rawJson || !rawJson.trim()) return [];
  try {
    const parsed = JSON.parse(rawJson);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .map((r: Record<string, unknown>) => ({
        itemName: String(r?.itemName || '').trim(),
        itemCode: String(r?.itemCode || '').trim(),
        itemType: String(r?.itemType || 'RAW_MATERIAL').trim() || 'RAW_MATERIAL',
        uom: String(r?.uom || 'NOS').trim() || 'NOS',
        qtyPerPc: Math.max(0, Number(r?.qtyPerPc ?? 1) || 0),
        requiredQty: Math.max(0, Number(r?.requiredQty ?? 0) || 0),
        issuedQty: Math.max(0, Number(r?.issuedQty ?? 0) || 0),
        heatBatchNo: String(r?.heatBatchNo || '').trim(),
        requiredInProcess: String(r?.requiredInProcess || 'Cutting').trim() || 'Cutting',
        remark: String(r?.remark || '').trim(),
        ...(String(r?.rackBin || '').trim() ? { rackBin: String(r?.rackBin || '').trim() } : {}),
        ...(String(r?.pickedBy || '').trim() ? { pickedBy: String(r?.pickedBy || '').trim() } : {}),
        ...(String(r?.pickedAt || '').trim() ? { pickedAt: String(r?.pickedAt || '').trim() } : {}),
      }))
      .filter((r) => Boolean(r.itemName));
  } catch {
    return [];
  }
}

export function serializePrcRequiredMaterials(lines: PrcRequiredMaterialLine[]): string {
  return JSON.stringify(
    lines
      .filter((l) => l.itemName.trim().length > 0)
      .map((l) => ({
        itemName: l.itemName.trim(),
        itemCode: (l.itemCode || '').trim(),
        itemType: l.itemType || 'RAW_MATERIAL',
        uom: l.uom || 'NOS',
        qtyPerPc: Math.round((Number(l.qtyPerPc) || 0) * 1000) / 1000,
        requiredQty: Math.round((Number(l.requiredQty) || 0) * 1000) / 1000,
        issuedQty: Math.round((Number(l.issuedQty) || 0) * 1000) / 1000,
        heatBatchNo: (l.heatBatchNo || '').trim(),
        requiredInProcess: (l.requiredInProcess || 'Cutting').trim(),
        remark: (l.remark || '').trim(),
        ...(l.rackBin?.trim() ? { rackBin: l.rackBin.trim() } : {}),
        ...(l.pickedBy?.trim() ? { pickedBy: l.pickedBy.trim() } : {}),
        ...(l.pickedAt?.trim() ? { pickedAt: l.pickedAt.trim() } : {}),
      }))
  );
}

export function parsePrcProcessRoute(rawJson?: string): PrcProcessStep[] {
  if (!rawJson || !rawJson.trim()) return [];
  try {
    const parsed = JSON.parse(rawJson);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .map((r: Record<string, unknown>, idx: number) => ({
        seq: Number(r?.seq || idx + 1) || idx + 1,
        processName: String(r?.processName || '').trim(),
        isInitial: Boolean(r?.isInitial),
        isOutsource: Boolean(r?.isOutsource),
        completedQty: Math.max(0, Number(r?.completedQty || 0) || 0),
        enabled: r?.enabled === undefined ? true : Boolean(r?.enabled),
        preferredVendor: String(r?.preferredVendor || '').trim(),
        slaDays: Math.max(0, Math.floor(Number(r?.slaDays || 0) || 0)),
      }))
      .filter((s) => Boolean(s.processName))
      .sort((a, b) => a.seq - b.seq);
  } catch {
    return [];
  }
}

export function serializePrcProcessRoute(steps: PrcProcessStep[]): string {
  return JSON.stringify(
    steps
      .filter((s) => s.processName.trim().length > 0)
      .map((s, idx) => ({
        seq: s.seq > 0 ? s.seq : idx + 1,
        processName: s.processName.trim(),
        isInitial: Boolean(s.isInitial),
        isOutsource: Boolean(s.isOutsource),
        completedQty: Math.round((Number(s.completedQty) || 0) * 1000) / 1000,
        enabled: s.enabled !== false,
        preferredVendor: String(s.preferredVendor || '').trim(),
        slaDays: Math.max(0, Math.floor(Number(s.slaDays) || 0)),
      }))
  );
}

export function buildDefaultPrcMaterials(
  prc: PrcRecord,
  items: ItemRecord[],
  bomDefinitions: BomDefinitionRecord[]
): PrcRequiredMaterialLine[] {
  const existing = parsePrcRequiredMaterials(prc.requiredMaterialsJson);
  if (existing.length > 0) return existing;
  const fgItem = items.find((i) => i.itemName.trim().toLowerCase() === prc.productName.trim().toLowerCase()) || null;
  const bom = fgItem ? findWorkbenchBomForItem(fgItem, bomDefinitions) : null;
  const qty = Math.max(1, Number(prc.qty || 1));
  if (bom) {
    const wb = parseItemWorkbench(bom.workbenchJson, fgItem, bom, items, []);
    if (wb.bomMaterials.length > 0) {
      return wb.bomMaterials
        .filter((m) => m.componentName.trim().length > 0)
        .map((m) => {
          const comp = items.find((i) => i.itemName.trim().toLowerCase() === m.componentName.trim().toLowerCase());
          const perPc = Math.max(0.001, Number(m.requiredQty || 1));
          return {
            itemName: m.componentName.trim(),
            itemCode: m.partCode || comp?.itemCode || '',
            itemType: comp?.itemType || 'RAW_MATERIAL',
            uom: m.uom || comp?.uom || 'NOS',
            qtyPerPc: perPc,
            requiredQty: Math.round(perPc * qty * 1000) / 1000,
            issuedQty: 0,
            heatBatchNo: '',
            requiredInProcess: m.requiredInProcess || 'Cutting',
            remark: m.remark || '',
          };
        });
    }
  }
  const direct = fgItem?.bomSummary ? parseBomLines(fgItem.bomSummary) : [];
  const groupLines = fgItem?.groupName
    ? parseGroupNames(fgItem.groupName).flatMap((grpName) => {
        const grp = items.find(
          (i) => i.itemType === 'PRODUCT_GROUP' && i.itemName.trim().toLowerCase() === grpName.trim().toLowerCase()
        );
        return grp?.bomSummary ? parseBomLines(grp.bomSummary) : [];
      })
    : [];
  const seen = new Set<string>();
  const combined = [...direct, ...groupLines].filter((ln) => {
    const k = ln.itemName.trim().toLowerCase();
    if (!k || seen.has(k)) return false;
    seen.add(k);
    return true;
  });
  return combined.map((ln) => {
    const comp = items.find((i) => i.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase());
    const perPc = Math.max(0.001, Number(ln.qty || 1));
    return {
      itemName: ln.itemName.trim(),
      itemCode: comp?.itemCode || '',
      itemType: comp?.itemType || 'RAW_MATERIAL',
      uom: comp?.uom || 'NOS',
      qtyPerPc: perPc,
      requiredQty: Math.round(perPc * qty * 1000) / 1000,
      issuedQty: 0,
      heatBatchNo: '',
      requiredInProcess: prc.currentStage || 'Cutting',
      remark: '',
    };
  });
}

export function buildDefaultPrcRoute(
  prc: PrcRecord,
  items: ItemRecord[],
  bomDefinitions: BomDefinitionRecord[],
  configMasters: ConfigMasterRecord[]
): PrcProcessStep[] {
  const existing = parsePrcProcessRoute(prc.processRouteJson);
  if (existing.length > 0) return existing;
  const fgItem = items.find((i) => i.itemName.trim().toLowerCase() === prc.productName.trim().toLowerCase()) || null;
  const bom = fgItem ? findWorkbenchBomForItem(fgItem, bomDefinitions) : null;
  const fromBom =
    bom && bom.workbenchJson
      ? parseItemWorkbench(bom.workbenchJson, fgItem, bom, items, [])
          .processes.map((p) => p.processName.trim())
          .filter(Boolean)
      : [];
  const stageList =
    fromBom.length > 0
      ? fromBom
      : ['Cutting', 'Forging', 'Ruff Machining', 'Finish Machining', 'Assembly', 'Testing', 'Final Inspection'];
  const preferredInitial = (prc.currentStage || '').trim().toLowerCase();
  const hasPreferred = stageList.some((s) => s.toLowerCase() === preferredInitial);
  const configByName = new Map(
    configMasters.filter((c) => c.masterType === 'PROCESS_STAGE').map((c) => [c.name.trim().toLowerCase(), c])
  );
  return stageList.map((sName, idx) => {
    const cfg = configByName.get(sName.toLowerCase());
    return {
      seq: idx + 1,
      processName: sName,
      isInitial: hasPreferred ? sName.toLowerCase() === preferredInitial : idx === 0,
      isOutsource:
        cfg?.category?.toLowerCase() === 'forging' ||
        sName.toLowerCase().includes('heat') ||
        sName.toLowerCase().includes('shot'),
      completedQty: 0,
      enabled: true,
      preferredVendor: '',
      slaDays: 0,
    };
  });
}

export function computeStageBoardCards(
  configMasters: ConfigMasterRecord[],
  prcs: PrcRecord[],
  qcRecords: QcRecord[],
  processLogs: ProcessLogRecord[] = []
): StageBoardCard[] {
  const customStages = configMasters
    .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
    .map((c) => c.name.trim())
    .filter(Boolean);

  const stageSet = new Set<string>(['Final Inspection', ...GVPL_STAGE_ORDER.slice(1), ...customStages]);
  const stages = Array.from(stageSet);
  const roundQty = (v: number) => Math.round((Number(v) || 0) * 1000) / 1000;

  const prcByKey = new Map<string, PrcRecord>();
  const activePrcs: PrcRecord[] = [];
  for (const p of prcs) {
    const idK = String(p.id || '').trim().toLowerCase();
    const noK = String(p.prcNo || '').trim().toLowerCase();
    if (idK) prcByKey.set(idK, p);
    if (noK) prcByKey.set(noK, p);
    if (p.status === 'IN_PROGRESS' || p.status === 'PLANNING') {
      activePrcs.push(p);
    }
  }
  const canonicalPrcKey = (p: PrcRecord): string =>
    (p.id || p.prcNo || '').trim().toLowerCase();

  return stages.map((stage) => {
    const stageLower = stage.trim().toLowerCase();

    let totalIn = 0;
    let totalOk = 0;
    const perPrcFlow = new Map<string, { entered: number; out: number; rej: number; matchedPrc?: PrcRecord }>();
    const ensureFlow = (key: string, matched?: PrcRecord) => {
      let cur = perPrcFlow.get(key);
      if (!cur) {
        cur = { entered: 0, out: 0, rej: 0, matchedPrc: matched };
        perPrcFlow.set(key, cur);
      } else if (!cur.matchedPrc && matched) {
        cur.matchedPrc = matched;
      }
      return cur;
    };

    for (const l of processLogs) {
      const action = String(l.actionType || '').trim().toUpperCase();
      const sName = String(l.stageName || '').trim().toLowerCase();
      const nStage = String(l.nextStage || '').trim().toLowerCase();
      const matched =
        (l.prcId ? prcByKey.get(l.prcId.trim().toLowerCase()) : undefined) ||
        (l.prcNo ? prcByKey.get(l.prcNo.trim().toLowerCase()) : undefined);
      const pKey = matched
        ? canonicalPrcKey(matched)
        : (l.prcId || l.prcNo || '__orphan__').trim().toLowerCase();
      const flow = ensureFlow(pKey, matched);

      // IN: cumulative qty entering this stage from start/LOG or MOVEMENT into this stage
      if ((action === 'MOVEMENT' && nStage === stageLower) || ((action === 'LOG' || action === 'ADD_LOG') && sName === stageLower)) {
        const q = Math.max(0, Number(l.acceptedQty || 0));
        totalIn += q;
        flow.entered += q;
      }

      // OK: cumulative ACCEPT logs ONLY (no double-counting with MOVEMENT)
      if (action === 'ACCEPT' && sName === stageLower) {
        totalOk += Math.max(0, Number(l.acceptedQty || 0));
      }

      // Moved OUT from this stage
      if (action === 'MOVEMENT' && sName === stageLower && nStage && nStage !== stageLower) {
        flow.out += Math.max(0, Number(l.acceptedQty || 0));
      }

      // Rejected AT this stage
      if (sName === stageLower && Number(l.rejectedQty || 0) > 0) {
        flow.rej += Math.max(0, Number(l.rejectedQty || 0));
      }
    }

    // Legacy fallback: active PRCs currently sitting at this stage with 0 incoming logs anywhere for that stage
    const stageCurrentPrcs = activePrcs.filter(
      (p) => p.currentStage.trim().toLowerCase() === stageLower
    );
    for (const p of stageCurrentPrcs) {
      const pKey = canonicalPrcKey(p);
      const flow = ensureFlow(pKey, p);
      if (flow.entered <= 0.0001 && Number(p.stageStockQty || 0) > 0) {
        const legacyIn = Math.max(0, Number(p.stageStockQty || 0));
        flow.entered += legacyIn;
        totalIn += legacyIn;
      }
    }

    let stock = 0;
    const activeAtStageSet = new Set<string>(stageCurrentPrcs.map(canonicalPrcKey));
    perPrcFlow.forEach((flow, pKey) => {
      const linked = flow.matchedPrc;
      const isClosed = linked && (linked.status === 'COMPLETED' || linked.status === 'SHORT_CLOSED');
      if (isClosed) return;
      const firDone = stageLower === 'final inspection' && linked ? Number(linked.completedQty || 0) : 0;
      const wip = Math.max(0, roundQty(flow.entered - flow.out - flow.rej - firDone));
      stock += wip;
      if (linked && wip > 0.001) {
        activeAtStageSet.add(pKey);
      }
    });

    const pending = stageCurrentPrcs.reduce((acc, p) => acc + Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0)), 0);
    let pendingQc = stageCurrentPrcs.reduce((acc, p) => acc + Number(p.pendingQcQty || 0), 0);
    if (stageLower === 'final inspection') {
      const qcPending = qcRecords
        .filter((q) => effectiveQcModule(q) === 'FINAL_INSPECTION' && String(q.subStatus || '').toUpperCase() !== 'COMPLETED')
        .reduce((acc, q) => acc + Math.max(0, Number(q.inspectedQty || 0) - Number(q.acceptedQty || 0)), 0);
      pendingQc = Math.max(pendingQc, qcPending);
    }

    return {
      stageName: stage,
      inQty: roundQty(totalIn),
      okQty: roundQty(totalOk),
      pendingQc: roundQty(pendingQc),
      pending: roundQty(pending),
      stock: roundQty(stock),
      activePrcCount: activeAtStageSet.size,
    };
  });
}

export function nextPrcNumber(prcs: PrcRecord[], fy = computeIndianFy()): string {
  return nextFyScopedDocNo('PRC', fy, prcs.map((p) => p.prcNo));
}

export function nextOutsourceChallanNumber(challans: OutsourceChallanRecord[], fy = computeIndianFy()): string {
  return nextFyScopedDocNo('VC', fy, challans.map((c) => c.challanNo));
}
