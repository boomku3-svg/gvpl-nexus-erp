import type {
  BomDefinitionRecord,
  ItemRecord,
  PurchaseDocRecord,
  SalesDocRecord,
  StoreTxnRecord,
} from '../types/erp';
import { parsePurchaseLineItems } from '../data/purchaseCatalog';
import { parseSalesLines } from './salesHelpers';
import { parseItemWorkbench } from './itemWorkbench';
import { parseBomLines, type BomLine } from './phase3Engines';
import {
  computeSevenWarehouseLedger,
  parseItemPolicyMeta,
  parsePurchaseGovernanceMeta,
  parseSalesGovernanceMeta,
  type ApprovalState,
} from './enterpriseUpgradeEngine';

// ---------------------------------------------------------------------------
// 1. MULTI-LEVEL SUB-ASSEMBLY BOM TREE & PROCESS ROUTING ENGINE
// ---------------------------------------------------------------------------

export interface MultiLevelBomHeaderMeta {
  bomNumber: string;
  bomType: 'MAIN_VALVE' | 'SUB_ASSEMBLY' | 'MACHINING';
  effectiveFromDate: string;
  effectiveToDate: string;
  gadRef: string;
  qapRef: string;
  leadTimeDays: number;
}

export interface MultiLevelBomStep {
  seq: number;
  processNo: string;
  processName: string;
  workCenter: string;
  executionType: 'INSIDE' | 'SUBCONTRACT';
  requiresQcInspection: boolean;
  leadTimeDays: number;
  processCost: number;
}

export interface BomTreeNode {
  nodeId: string;
  level: number;
  itemName: string;
  partCode: string;
  componentType: string;
  procurementType: 'MANUFACTURE' | 'PURCHASE';
  qtyPerParent: number;
  cumulativeQty: number;
  uom: string;
  unitCost: number;
  stageUsed: string;
  executionType: 'INSIDE' | 'SUBCONTRACT' | 'PURCHASE';
  childBomId: string;
  childBomNo: string;
  leadTimeDays: number;
  isCycle: boolean;
  children: BomTreeNode[];
}

export function isMrpRunBomDoc(bom: Pick<BomDefinitionRecord, 'drawingRev'>): boolean {
  return String(bom.drawingRev || '').trim().toUpperCase() === 'MRP_RUN';
}

export function extractEngineeringBoms(boms: BomDefinitionRecord[]): BomDefinitionRecord[] {
  return boms.filter((b) => !isMrpRunBomDoc(b));
}

export function parseMultiLevelHeaderMeta(bom: BomDefinitionRecord | null): MultiLevelBomHeaderMeta {
  const defaults: MultiLevelBomHeaderMeta = {
    bomNumber: bom ? `BOM-${bom.drawingNo || bom.parentItemCode || '001'}` : 'BOM-NEW',
    bomType: 'MAIN_VALVE',
    effectiveFromDate: bom?.revisionDate || '',
    effectiveToDate: '',
    gadRef: bom?.drawingNo || '',
    qapRef: '',
    leadTimeDays: 7,
  };
  if (!bom?.workbenchJson) return defaults;
  try {
    const parsed = JSON.parse(bom.workbenchJson) as Record<string, unknown>;
    const hdr = (parsed.multiLevelHeader || {}) as Record<string, unknown>;
    return {
      bomNumber: String(hdr.bomNumber || defaults.bomNumber),
      bomType: (hdr.bomType as MultiLevelBomHeaderMeta['bomType']) || 'MAIN_VALVE',
      effectiveFromDate: String(hdr.effectiveFromDate || defaults.effectiveFromDate),
      effectiveToDate: String(hdr.effectiveToDate || ''),
      gadRef: String(hdr.gadRef || defaults.gadRef),
      qapRef: String(hdr.qapRef || ''),
      leadTimeDays: Math.max(1, Number(hdr.leadTimeDays ?? 7) || 7),
    };
  } catch {
    return defaults;
  }
}

export function extractRoutingStepsFromBom(bom: BomDefinitionRecord | null, item: ItemRecord | null): MultiLevelBomStep[] {
  if (!bom?.workbenchJson) return [];
  try {
    const wb = parseItemWorkbench(bom.workbenchJson, item, bom);
    const raw = JSON.parse(bom.workbenchJson) as Record<string, unknown>;
    const rawSteps = Array.isArray(raw.routingSteps) ? (raw.routingSteps as Array<Record<string, unknown>>) : [];
    if (rawSteps.length > 0) {
      return rawSteps.map((s, idx) => ({
        seq: Number(s.seq || idx + 1),
        processNo: String(s.processNo || `OP-${String(idx + 1).padStart(2, '0')}`),
        processName: String(s.processName || ''),
        workCenter: String(s.workCenter || 'Machine Shop'),
        executionType: s.executionType === 'SUBCONTRACT' ? 'SUBCONTRACT' : 'INSIDE',
        requiresQcInspection: Boolean(s.requiresQcInspection),
        leadTimeDays: Math.max(1, Number(s.leadTimeDays || 1)),
        processCost: Math.max(0, Number(s.processCost || 0)),
      }));
    }
    return wb.processes.map((p, idx) => {
      const det = wb.processDetails.find((d) => d.processName === p.processName);
      const isSub = /forging|heat|electropolish|phosphating|radiography|shot/i.test(p.processName);
      return {
        seq: p.seq || idx + 1,
        processNo: p.processNo || `OP-${String(idx + 1).padStart(2, '0')}`,
        processName: p.processName,
        workCenter: isSub ? 'Approved Subcontractor' : 'In-House Machine Shop',
        executionType: isSub ? 'SUBCONTRACT' : 'INSIDE',
        requiresQcInspection: /inspection|testing|mpi|ut|dp|pmi|radiography/i.test(p.processName),
        leadTimeDays: 2,
        processCost: Number(det?.processCost || 0),
      };
    });
  } catch {
    return [];
  }
}

export function findBomForTarget(
  targetName: string,
  targetCode: string,
  items: ItemRecord[],
  boms: BomDefinitionRecord[],
  preferredChildBomId = ''
): BomDefinitionRecord | null {
  const engBoms = extractEngineeringBoms(boms).filter((b) => b.status !== 'OBSOLETE');
  if (preferredChildBomId) {
    const exact = engBoms.find((b) => b.id === preferredChildBomId);
    if (exact) return exact;
  }
  const nLow = targetName.trim().toLowerCase();
  const cLow = targetCode.trim().toLowerCase();
  const matchedItem = items.find(
    (i) => i.itemName.trim().toLowerCase() === nLow || (cLow && i.itemCode.trim().toLowerCase() === cLow)
  );
  if (matchedItem) {
    const byId = engBoms.find((b) => b.parentItemId === matchedItem.id);
    if (byId) return byId;
  }
  return (
    engBoms.find((b) => b.parentItemName.trim().toLowerCase() === nLow) ||
    (cLow ? engBoms.find((b) => b.parentItemCode.trim().toLowerCase() === cLow) : null) ||
    null
  );
}

export function buildMultiLevelBomTree(params: {
  rootItemName: string;
  rootQty?: number;
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
}): BomTreeNode {
  const rootQty = Math.max(1, Number(params.rootQty || 1));
  const engBoms = extractEngineeringBoms(params.bomDefinitions);
  const visited = new Set<string>();

  const buildNode = (
    name: string,
    code: string,
    level: number,
    qtyPerParent: number,
    cumQty: number,
    stageUsed: string,
    preferredBomId: string,
    ancestorPath: Set<string>
  ): BomTreeNode => {
    const normKey = name.trim().toLowerCase();
    const item = params.items.find(
      (i) => i.itemName.trim().toLowerCase() === normKey || (code && i.itemCode.trim().toLowerCase() === code.trim().toLowerCase())
    );
    const policy = item ? parseItemPolicyMeta(item) : null;
    const bom = findBomForTarget(name, code, params.items, engBoms, preferredBomId);
    const hdr = parseMultiLevelHeaderMeta(bom);
    const steps = extractRoutingStepsFromBom(bom, item || null);
    const hasSub = steps.some((s) => s.executionType === 'SUBCONTRACT');
    const isCycle = ancestorPath.has(normKey);
    const nextPath = new Set(ancestorPath);
    nextPath.add(normKey);

    let children: BomTreeNode[] = [];
    if (bom && !isCycle && level < 6) {
      const lines = parseBomLines(bom.bomLinesJson);
      let rawExtended: Array<Record<string, unknown>> = [];
      try {
        const parsed = JSON.parse(bom.bomLinesJson || '[]');
        if (Array.isArray(parsed)) rawExtended = parsed;
      } catch {
        // ignore
      }
      children = lines.map((ln: BomLine, idx: number) => {
        const ext = rawExtended[idx] || {};
        const childBomId = String(ext.childBomId || '');
        const cCum = cumQty * ln.qtyPerValve;
        return buildNode(ln.partName, ln.partCode, level + 1, ln.qtyPerValve, cCum, ln.stageUsed, childBomId, nextPath);
      });
    } else if (item && item.bomSummary && !isCycle && level < 6 && !visited.has(`${level}:${normKey}`)) {
      visited.add(`${level}:${normKey}`);
    }

    const procurementType =
      children.length > 0 ? 'MANUFACTURE' : policy?.procurementType || (item?.itemType === 'RAW_MATERIAL' ? 'PURCHASE' : 'MANUFACTURE');
    const execType: BomTreeNode['executionType'] =
      procurementType === 'PURCHASE' ? 'PURCHASE' : hasSub ? 'SUBCONTRACT' : 'INSIDE';

    return {
      nodeId: `${level}_${normKey}_${preferredBomId || hdr.bomNumber || stageUsed}`,
      level,
      itemName: item?.itemName || name,
      partCode: item?.itemCode || code || '-',
      componentType: item?.itemType || (level === 0 ? 'FINISH_GOODS' : 'RAW_MATERIAL'),
      procurementType,
      qtyPerParent,
      cumulativeQty: cumQty,
      uom: item?.uom || 'NOS',
      unitCost: Number(item?.price || 0),
      stageUsed,
      executionType: execType,
      childBomId: bom?.id || '',
      childBomNo: bom ? hdr.bomNumber : '',
      leadTimeDays: policy?.leadTimeDays || hdr.leadTimeDays || 7,
      isCycle,
      children,
    };
  };

  return buildNode(params.rootItemName, '', 0, 1, rootQty, 'Final Assembly', '', new Set());
}

// ---------------------------------------------------------------------------
// 2. BACKWARD-SCHEDULED ORDER-WISE MRP ENGINE
// ---------------------------------------------------------------------------

export interface MrpDemandLine {
  soId: string;
  soNo: string;
  soDate: string;
  customerName: string;
  deliveryDate: string;
  isIbrOrder: boolean;
  itemName: string;
  qty: number;
  selected: boolean;
}

export interface MrpExceptionItem {
  severity: 'ERROR' | 'WARNING';
  soNo: string;
  itemName: string;
  code: string;
  message: string;
}

export interface MrpPlannedLine {
  id: string;
  demandCategory: 'INDEPENDENT' | 'DEPENDENT';
  segregation: 'PO' | 'MFG';
  executionType: 'PURCHASE' | 'INSIDE' | 'SUBCONTRACT';
  salesOrderRef: string;
  customerName: string;
  itemName: string;
  itemCode: string;
  uom: string;
  grossReqQty: number;
  freeStockQty: number;
  openPoQty: number;
  netShortageQty: number;
  leadTimeDays: number;
  requiredDate: string;
  plannedStartDate: string;
  unitCost: number;
  estTotalCost: number;
  childBomNo: string;
  releasedDocNo: string;
}

export interface MrpRunSnapshot {
  mrpNo: string;
  unitName: string;
  runDate: string;
  cutOffDate: string;
  soRefsSummary: string;
  exceptionsChecked: boolean;
  exceptionCount: number;
  approvalState: ApprovalState;
  approvedBy: string;
  approvedAt: string;
  released: boolean;
  releasedPrNos: string[];
  releasedPrcNos: string[];
  adminOverrideReason?: string;
  plannedLines: MrpPlannedLine[];
}

export function parseDmyToEpoch(dateStr?: string): number {
  const s = String(dateStr || '').trim();
  const dmy = /^(\d{1,2})[-/](\d{1,2})[-/](\d{2,4})$/.exec(s);
  if (dmy) {
    const y = dmy[3].length === 2 ? 2000 + Number(dmy[3]) : Number(dmy[3]);
    return new Date(y, Number(dmy[2]) - 1, Number(dmy[1])).getTime();
  }
  const ymd = /^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$/.exec(s);
  if (ymd) {
    return new Date(Number(ymd[1]), Number(ymd[2]) - 1, Number(ymd[3])).getTime();
  }
  return 0;
}

export function shiftDateDmy(dateStr: string, deltaDays: number): string {
  const epoch = parseDmyToEpoch(dateStr) || Date.now();
  const target = new Date(epoch + deltaDays * 86400000);
  const dd = String(target.getDate()).padStart(2, '0');
  const mm = String(target.getMonth() + 1).padStart(2, '0');
  return `${dd}-${mm}-${target.getFullYear()}`;
}

export function loadMrpDemandLines(salesDocs: SalesDocRecord[], cutOffDateDmy: string): MrpDemandLine[] {
  const cutOffMs = parseDmyToEpoch(cutOffDateDmy);
  const lines: MrpDemandLine[] = [];
  salesDocs
    .filter((d) => d.docType === 'SALES_ORDER' && (d.status === 'APPROVED' || d.status === 'PENDING'))
    .forEach((so) => {
      const gov = parseSalesGovernanceMeta(so);
      if (gov.approvalState === 'REJECTED') return;
      const delivMs = parseDmyToEpoch(so.deliveryDate);
      if (cutOffMs > 0 && delivMs > 0 && delivMs > cutOffMs) return;
      const soLines = parseSalesLines(so.itemsJson);
      soLines.forEach((ln) => {
        if (!ln.itemName.trim() || Number(ln.qty || 0) <= 0) return;
        lines.push({
          soId: so.id,
          soNo: so.docNo,
          soDate: so.docDate,
          customerName: so.customerName,
          deliveryDate: so.deliveryDate || cutOffDateDmy,
          isIbrOrder: gov.isIbrOrder,
          itemName: ln.itemName.trim(),
          qty: Number(ln.qty || 0),
          selected: true,
        });
      });
    });
  return lines;
}

export function checkMrpExceptions(
  demandLines: MrpDemandLine[],
  items: ItemRecord[],
  bomDefinitions: BomDefinitionRecord[]
): MrpExceptionItem[] {
  const out: MrpExceptionItem[] = [];
  const engBoms = extractEngineeringBoms(bomDefinitions);
  const todayMs = new Date().setHours(0, 0, 0, 0);
  demandLines
    .filter((d) => d.selected)
    .forEach((dl) => {
      const item = items.find((i) => i.itemName.trim().toLowerCase() === dl.itemName.trim().toLowerCase());
      if (!item) {
        out.push({
          severity: 'ERROR',
          soNo: dl.soNo,
          itemName: dl.itemName,
          code: 'ITEM_UNMAPPED',
          message: `Item "${dl.itemName}" not found in Item Master.`,
        });
        return;
      }
      const bom = findBomForTarget(item.itemName, item.itemCode, items, engBoms);
      if (!bom && item.itemType !== 'RAW_MATERIAL') {
        out.push({
          severity: 'ERROR',
          soNo: dl.soNo,
          itemName: dl.itemName,
          code: 'BOM_MISSING',
          message: `No Active Engineering BOM defined for "${dl.itemName}". Create/activate BOM or use Admin Override.`,
        });
        return;
      }
      if (bom) {
        const hdr = parseMultiLevelHeaderMeta(bom);
        const effToMs = hdr.effectiveToDate ? parseDmyToEpoch(hdr.effectiveToDate) : 0;
        if (effToMs > 0 && effToMs < todayMs) {
          out.push({
            severity: 'ERROR',
            soNo: dl.soNo,
            itemName: dl.itemName,
            code: 'BOM_EXPIRED',
            message: `BOM "${hdr.bomNumber}" expired on ${hdr.effectiveToDate}. Extend validity date before running MRP.`,
          });
        }
        const steps = extractRoutingStepsFromBom(bom, item);
        if (steps.length === 0 && item.itemType !== 'RAW_MATERIAL') {
          out.push({
            severity: 'ERROR',
            soNo: dl.soNo,
            itemName: dl.itemName,
            code: 'NO_ROUTING',
            message: `No Manufacturing Routing / Work Center stages found on "${dl.itemName}". Define routing in BOM.`,
          });
        }
      }
      if (!item.hsnCode || Number(item.price || 0) <= 0) {
        out.push({
          severity: 'WARNING',
          soNo: dl.soNo,
          itemName: dl.itemName,
          code: 'COST_HSN_INCOMPLETE',
          message: `Item "${dl.itemName}" is missing HSN code or base rate (pricing rollout will use fallback).`,
        });
      }
      const tree = buildMultiLevelBomTree({ rootItemName: dl.itemName, rootQty: dl.qty, items, bomDefinitions: engBoms });
      const scanTree = (node: BomTreeNode) => {
        if (node.isCycle) {
          out.push({
            severity: 'ERROR',
            soNo: dl.soNo,
            itemName: node.itemName,
            code: 'BOM_CYCLE',
            message: `Circular BOM dependency detected on "${node.itemName}". Break loop before MRP release.`,
          });
        }
        node.children.forEach(scanTree);
      };
      scanTree(tree);
    });
  return out;
}

export function executeBackwardMrpRun(params: {
  mrpNo: string;
  unitName: string;
  runDate: string;
  cutOffDate: string;
  demandLines: MrpDemandLine[];
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
}): MrpRunSnapshot {
  const ledger = computeSevenWarehouseLedger({
    items: params.items,
    storeTxns: params.storeTxns,
    prcOrders: [],
    outsourceChallans: [],
    valveSerials: [],
    financeVouchers: [],
  });

  const freeStockByItem = new Map<string, number>();
  ledger.rows.forEach((r) => {
    if (r.warehouse === 'RAW' || r.warehouse === 'SFG' || r.warehouse === 'FG') {
      const k = r.itemName.trim().toLowerCase();
      freeStockByItem.set(k, (freeStockByItem.get(k) || 0) + r.qty);
    }
  });

  const openPoByItem = new Map<string, number>();
  params.purchaseDocs
    .filter((p) => (p.docType === 'PO' || p.docType === 'INDENT') && (p.status === 'APPROVED' || p.status === 'PENDING'))
    .forEach((p) => {
      const lines = parsePurchaseLineItems(p);
      lines.forEach((ln) => {
        const k = ln.itemName.trim().toLowerCase();
        const pending = Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0));
        openPoByItem.set(k, (openPoByItem.get(k) || 0) + (pending > 0 ? pending : Number(ln.qty || 0)));
      });
    });

  const plannedLines: MrpPlannedLine[] = [];
  const engBoms = extractEngineeringBoms(params.bomDefinitions);
  const selected = params.demandLines.filter((d) => d.selected && d.qty > 0);
  let seq = 1;

  const consumeVirtualStock = (itemName: string, reqQty: number): { freeUsed: number; poUsed: number; netShort: number } => {
    const k = itemName.trim().toLowerCase();
    const avail = freeStockByItem.get(k) || 0;
    const freeUsed = Math.min(avail, reqQty);
    freeStockByItem.set(k, Math.max(0, avail - freeUsed));
    const remAfterFree = Math.max(0, reqQty - freeUsed);
    const openPo = openPoByItem.get(k) || 0;
    const poUsed = Math.min(openPo, remAfterFree);
    openPoByItem.set(k, Math.max(0, openPo - poUsed));
    return {
      freeUsed,
      poUsed,
      netShort: Math.max(0, Math.round((reqQty - freeUsed - poUsed) * 1000) / 1000),
    };
  };

  selected.forEach((dl) => {
    const tree = buildMultiLevelBomTree({
      rootItemName: dl.itemName,
      rootQty: dl.qty,
      items: params.items,
      bomDefinitions: engBoms,
    });

    const walk = (node: BomTreeNode, dueDate: string) => {
      const reqDate = dueDate;
      const startDate = shiftDateDmy(reqDate, -Math.max(1, node.leadTimeDays));
      const { freeUsed, poUsed, netShort } = consumeVirtualStock(node.itemName, node.cumulativeQty);
      const isPo = node.procurementType === 'PURCHASE';
      plannedLines.push({
        id: `mrp_ln_${seq++}`,
        demandCategory: node.level === 0 ? 'INDEPENDENT' : 'DEPENDENT',
        segregation: isPo ? 'PO' : 'MFG',
        executionType: node.executionType,
        salesOrderRef: dl.soNo,
        customerName: dl.customerName,
        itemName: node.itemName,
        itemCode: node.partCode,
        uom: node.uom,
        grossReqQty: node.cumulativeQty,
        freeStockQty: freeUsed,
        openPoQty: poUsed,
        netShortageQty: netShort,
        leadTimeDays: node.leadTimeDays,
        requiredDate: reqDate,
        plannedStartDate: startDate,
        unitCost: node.unitCost,
        estTotalCost: netShort * node.unitCost,
        childBomNo: node.childBomNo,
        releasedDocNo: '',
      });
      if (netShort > 0 && node.children.length > 0) {
        node.children.forEach((ch) => {
          const scaledChild: BomTreeNode = {
            ...ch,
            cumulativeQty: netShort * ch.qtyPerParent,
          };
          walk(scaledChild, startDate);
        });
      }
    };

    walk(tree, dl.deliveryDate || params.cutOffDate);
  });

  const soRefs = Array.from(new Set(selected.map((d) => d.soNo))).join(', ');
  const exceptions = checkMrpExceptions(selected, params.items, engBoms);

  return {
    mrpNo: params.mrpNo,
    unitName: params.unitName,
    runDate: params.runDate,
    cutOffDate: params.cutOffDate,
    soRefsSummary: soRefs,
    exceptionsChecked: true,
    exceptionCount: exceptions.length,
    approvalState: 'DRAFT',
    approvedBy: '',
    approvedAt: '',
    released: false,
    releasedPrNos: [],
    releasedPrcNos: [],
    plannedLines,
  };
}

export function serializeMrpRunToBomRecord(run: MrpRunSnapshot): Omit<BomDefinitionRecord, 'id' | 'memberUids' | 'createdBy'> {
  const status: BomDefinitionRecord['status'] =
    run.approvalState === 'REJECTED' ? 'OBSOLETE' : run.approvalState === 'APPROVED' || run.approvalState === 'RELEASED' ? 'ACTIVE' : 'DRAFT';
  return {
    parentItemId: run.unitName,
    parentItemCode: run.cutOffDate,
    parentItemName: `MRP RUN ${run.mrpNo} (${run.soRefsSummary || 'Demand'})`.slice(0, 180),
    drawingNo: run.mrpNo,
    drawingRev: 'MRP_RUN',
    revisionDate: run.runDate,
    bomLinesJson: JSON.stringify(run.plannedLines).slice(0, 63500),
    workbenchJson: JSON.stringify({
      mrpNo: run.mrpNo,
      unitName: run.unitName,
      runDate: run.runDate,
      cutOffDate: run.cutOffDate,
      soRefsSummary: run.soRefsSummary,
      exceptionsChecked: run.exceptionsChecked,
      exceptionCount: run.exceptionCount,
      approvalState: run.approvalState,
      approvedBy: run.approvedBy,
      approvedAt: run.approvedAt,
      released: run.released,
      releasedPrNos: run.releasedPrNos,
      releasedPrcNos: run.releasedPrcNos,
      adminOverrideReason: run.adminOverrideReason || '',
      plannedOrdersCount: run.plannedLines.filter((l) => l.netShortageQty > 0).length,
    }).slice(0, 63500),
    totalEstCost: run.plannedLines.reduce((s, l) => s + l.estTotalCost, 0),
    status,
    remark: `${run.soRefsSummary} | ${run.approvalState}`.slice(0, 400),
  };
}

export function parseMrpRunFromBomRecord(bom: BomDefinitionRecord): MrpRunSnapshot | null {
  if (!isMrpRunBomDoc(bom)) return null;
  try {
    const wb = JSON.parse(bom.workbenchJson || '{}') as Record<string, unknown>;
    const lines = JSON.parse(bom.bomLinesJson || '[]') as MrpPlannedLine[];
    return {
      mrpNo: String(wb.mrpNo || bom.drawingNo),
      unitName: String(wb.unitName || bom.parentItemId || 'Unit-1'),
      runDate: String(wb.runDate || bom.revisionDate),
      cutOffDate: String(wb.cutOffDate || bom.parentItemCode),
      soRefsSummary: String(wb.soRefsSummary || ''),
      exceptionsChecked: Boolean(wb.exceptionsChecked),
      exceptionCount: Number(wb.exceptionCount || 0),
      approvalState: (wb.approvalState as ApprovalState) || (bom.status === 'ACTIVE' ? 'APPROVED' : 'DRAFT'),
      approvedBy: String(wb.approvedBy || ''),
      approvedAt: String(wb.approvedAt || ''),
      released: Boolean(wb.released),
      releasedPrNos: Array.isArray(wb.releasedPrNos) ? wb.releasedPrNos.map(String) : [],
      releasedPrcNos: Array.isArray(wb.releasedPrcNos) ? wb.releasedPrcNos.map(String) : [],
      adminOverrideReason: String(wb.adminOverrideReason || ''),
      plannedLines: Array.isArray(lines) ? lines : [],
    };
  } catch {
    return null;
  }
}

// ---------------------------------------------------------------------------
// 3. PR PO / GRN HISTORY INTELLIGENCE
// ---------------------------------------------------------------------------

export interface PrHistoryIntelligence {
  itemName: string;
  lastPoNo: string;
  lastPoDate: string;
  lastSupplier: string;
  lastPoQty: number;
  lastUnitRate: number;
  lastGrnNo: string;
  lastGrnDate: string;
  lastGrnAcceptedQty: number;
  lastHeatNos: string;
  openPrQty: number;
  openPoQty: number;
  recentPos: Array<{ docNo: string; docDate: string; partyName: string; qty: number; rate: number; pendingQty: number; soRef: string }>;
  recentGrns: Array<{ docNo: string; txnDate: string; partyName: string; qty: number; acceptedQty: number; heatNo: string }>;
}

export function buildPrHistoryIntelligence(
  itemName: string,
  purchaseDocs: PurchaseDocRecord[],
  storeTxns: StoreTxnRecord[]
): PrHistoryIntelligence {
  const key = itemName.trim().toLowerCase();
  const matchedPos = purchaseDocs
    .filter((p) => p.docType === 'PO')
    .filter((p) => parsePurchaseLineItems(p).some((ln) => ln.itemName.trim().toLowerCase() === key))
    .sort((a, b) => parseDmyToEpoch(b.docDate) - parseDmyToEpoch(a.docDate));

  const matchedIndents = purchaseDocs
    .filter((p) => p.docType === 'INDENT' && (p.status === 'PENDING' || p.status === 'APPROVED'))
    .filter((p) => parsePurchaseLineItems(p).some((ln) => ln.itemName.trim().toLowerCase() === key));

  const matchedGrns = storeTxns
    .filter((t) => t.txnType === 'GRN' && t.itemName.trim().toLowerCase() === key)
    .sort((a, b) => parseDmyToEpoch(b.txnDate) - parseDmyToEpoch(a.txnDate));

  const recentPos = matchedPos.slice(0, 6).map((p) => {
    const ln = parsePurchaseLineItems(p).find((l) => l.itemName.trim().toLowerCase() === key);
    const gov = parsePurchaseGovernanceMeta(p);
    const ordQty = Number(ln?.qty ?? p.orderQty ?? 0);
    const recQty = Number(ln?.receiveQty ?? p.receiveQty ?? 0);
    return {
      docNo: p.docNo,
      docDate: p.docDate,
      partyName: p.partyName,
      qty: ordQty,
      rate: Number(ln?.rate ?? p.rate ?? 0),
      pendingQty: Math.max(0, ordQty - recQty),
      soRef: gov.salesOrderRef,
    };
  });

  const recentGrns = matchedGrns.slice(0, 6).map((g) => ({
    docNo: g.docNo,
    txnDate: g.txnDate,
    partyName: g.partyName,
    qty: Number(g.qty || 0),
    acceptedQty: Number(g.acceptedQty || 0),
    heatNo: g.heatBatchNo || '-',
  }));

  const openPrQty = matchedIndents.reduce((s, p) => {
    const ln = parsePurchaseLineItems(p).find((l) => l.itemName.trim().toLowerCase() === key);
    const pend = ln ? Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0)) : Number(p.pendingQty ?? p.orderQty ?? 0);
    return s + (ln ? (pend > 0 ? pend : Number(ln.qty || 0)) : pend);
  }, 0);

  const openPoQty = matchedPos
    .filter((p) => p.status !== 'COMPLETED' && p.status !== 'CLOSED' && p.status !== 'REJECTED')
    .reduce((s, p) => {
      const ln = parsePurchaseLineItems(p).find((l) => l.itemName.trim().toLowerCase() === key);
      return s + (ln ? Math.max(0, Number(ln.qty || 0) - Number(ln.receiveQty || 0)) : Number(p.pendingQty ?? 0));
    }, 0);

  const topPo = recentPos[0];
  const topGrn = recentGrns[0];

  return {
    itemName,
    lastPoNo: topPo?.docNo || '-',
    lastPoDate: topPo?.docDate || '-',
    lastSupplier: topPo?.partyName || '-',
    lastPoQty: topPo?.qty || 0,
    lastUnitRate: topPo?.rate || 0,
    lastGrnNo: topGrn?.docNo || '-',
    lastGrnDate: topGrn?.txnDate || '-',
    lastGrnAcceptedQty: topGrn?.acceptedQty || 0,
    lastHeatNos: recentGrns.map((g) => g.heatNo).filter((h) => h && h !== '-').slice(0, 4).join(', ') || '-',
    openPrQty,
    openPoQty,
    recentPos,
    recentGrns,
  };
}
