import type { BomDefinitionRecord, ItemRecord } from '../types/erp';
import { FixedDecimal } from './fixedDecimal';
import { parseItemPolicyMeta } from './enterpriseUpgradeEngine';
import { parseItemWorkbench } from './itemWorkbench';
import { parseBomLines, type BomLine } from './phase3Engines';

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

export interface BomRollupNode {
  nodeId: string;
  level: number;
  itemName: string;
  partCode: string;
  componentType: string;
  procurementType: 'MANUFACTURE' | 'PURCHASE';
  executionType: 'INSIDE' | 'SUBCONTRACT' | 'PURCHASE';
  uom: string;
  stageUsed: string;
  childBomId: string;
  childBomNo: string;
  leadTimeDays: number;
  qtyPerParent: number;
  scrapAllowancePct: number;
  effectiveQtyPerParent: number;
  cumulativeNetQty: number;
  cumulativeEffectiveQty: number;
  unitCost: number;
  unitWeightKg: number;
  materialCost: number;
  routingInsideCost: number;
  routingSubcontractCost: number;
  rolledUpTotalCost: number;
  rolledUpNetWeightKg: number;
  rolledUpGrossWeightKg: number;
  isCycle: boolean;
  cyclePath: string[];
  isDepthTruncated: boolean;
  children: BomRollupNode[];
}

export interface BomFlattenedMaterialRow {
  itemName: string;
  partCode: string;
  uom: string;
  componentType: string;
  procurementType: 'MANUFACTURE' | 'PURCHASE';
  totalNetQty: number;
  totalEffectiveQty: number;
  unitCost: number;
  totalMaterialCost: number;
  unitWeightKg: number;
  totalNetWeightKg: number;
  totalGrossWeightKg: number;
  occurrenceCount: number;
}

export interface BomRoutingGroupRollup {
  bomId: string;
  bomNo: string;
  itemName: string;
  level: number;
  cumulativeEffectiveQty: number;
  insideCost: number;
  subcontractCost: number;
  totalProcessCost: number;
  steps: MultiLevelBomStep[];
}

export interface BomRollupWarning {
  code: 'BOM_CYCLE' | 'DEPTH_CAP_REACHED' | 'MISSING_COST' | 'MISSING_WEIGHT' | 'UNKNOWN_WEIGHT_UOM';
  severity: 'ERROR' | 'WARNING';
  itemName: string;
  message: string;
  path: string[];
}

export interface BomRollupReport {
  rootItemName: string;
  rootQty: number;
  maxDepth: number;
  root: BomRollupNode;
  flatNodes: BomRollupNode[];
  flattenedMaterials: BomFlattenedMaterialRow[];
  routingGroups: BomRoutingGroupRollup[];
  materialCost: number;
  insideProcessCost: number;
  subcontractProcessCost: number;
  totalProcessCost: number;
  totalCost: number;
  unitCost: number;
  netWeightKg: number;
  grossWeightKg: number;
  unitNetWeightKg: number;
  unitGrossWeightKg: number;
  hasCycle: boolean;
  cyclePaths: string[][];
  isDepthTruncated: boolean;
  warnings: BomRollupWarning[];
}

export const DEFAULT_BOM_MAX_DEPTH = 6;
const INTERNAL_SCALE = 12;
const QTY_SCALE = 4;
const WEIGHT_SCALE = 3;
const COST_SCALE = 2;
const PCT_SCALE = 2;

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

function resolveMassToKgFactor(rawUom: string | undefined): { factor: FixedDecimal; known: boolean } {
  const u = String(rawUom || 'KG').trim().toUpperCase();
  switch (u) {
    case '':
    case 'KG':
    case 'KGS':
    case 'KILOGRAM':
    case 'KILOGRAMS':
      return { factor: FixedDecimal.ONE, known: true };
    case 'G':
    case 'GM':
    case 'GMS':
    case 'GRAM':
    case 'GRAMS':
      return { factor: FixedDecimal.fromString('0.001'), known: true };
    case 'MT':
    case 'TON':
    case 'TONNE':
    case 'TONNES':
      return { factor: FixedDecimal.fromString('1000'), known: true };
    case 'LB':
    case 'LBS':
    case 'POUND':
    case 'POUNDS':
      return { factor: FixedDecimal.fromString('0.45359237'), known: true };
    default:
      return { factor: FixedDecimal.ONE, known: false };
  }
}

interface InternalRollupResult {
  node: BomRollupNode;
  materialDec: FixedDecimal;
  insideDec: FixedDecimal;
  subcontractDec: FixedDecimal;
  netWeightDec: FixedDecimal;
  grossWeightDec: FixedDecimal;
}

interface InternalLeafAcc {
  itemName: string;
  partCode: string;
  uom: string;
  componentType: string;
  procurementType: 'MANUFACTURE' | 'PURCHASE';
  netQty: FixedDecimal;
  effQty: FixedDecimal;
  matCost: FixedDecimal;
  netWeight: FixedDecimal;
  grossWeight: FixedDecimal;
  unitCost: FixedDecimal;
  unitWeightKg: FixedDecimal;
  occurrenceCount: number;
}

interface InternalRoutingAcc {
  bomId: string;
  bomNo: string;
  itemName: string;
  level: number;
  cumEffQty: FixedDecimal;
  insideCost: FixedDecimal;
  subcontractCost: FixedDecimal;
  steps: MultiLevelBomStep[];
}

export function evaluateMultiLevelBomRollup(params: {
  rootItemName: string;
  rootQty?: number;
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
  maxDepth?: number;
}): BomRollupReport {
  const maxDepth = Math.max(1, Math.floor(Number(params.maxDepth ?? DEFAULT_BOM_MAX_DEPTH) || DEFAULT_BOM_MAX_DEPTH));
  const rawRootQty = Number(params.rootQty ?? 1);
  const rootQtyDec =
    Number.isFinite(rawRootQty) && rawRootQty > 0 ? FixedDecimal.from(rawRootQty) : FixedDecimal.ONE;
  const engBoms = extractEngineeringBoms(params.bomDefinitions);

  const flatNodes: BomRollupNode[] = [];
  const leafMap = new Map<string, InternalLeafAcc>();
  const routingMap = new Map<string, InternalRoutingAcc>();
  const cyclePaths: string[][] = [];
  const warnings: BomRollupWarning[] = [];
  const seenWarningKeys = new Set<string>();
  let anyDepthTruncated = false;

  const pushWarning = (w: BomRollupWarning) => {
    const key = `${w.code}|${w.itemName}|${w.path.join('>')}`;
    if (!seenWarningKeys.has(key)) {
      seenWarningKeys.add(key);
      warnings.push(w);
    }
  };

  const buildNode = (args: {
    name: string;
    code: string;
    level: number;
    pathId: string;
    qtyPerParentDec: FixedDecimal;
    scrapPctDec: FixedDecimal;
    lineUnitCostDec: FixedDecimal;
    lineWeightDec: FixedDecimal;
    lineWeightUom: string;
    cumNetDec: FixedDecimal;
    cumEffDec: FixedDecimal;
    stageUsed: string;
    preferredBomId: string;
    ancestorKeys: Set<string>;
    ancestorNames: string[];
  }): InternalRollupResult => {
    const normKey = args.name.trim().toLowerCase();
    const normCode = args.code.trim().toLowerCase();
    const item = params.items.find(
      (i) => i.itemName.trim().toLowerCase() === normKey || (normCode && i.itemCode.trim().toLowerCase() === normCode)
    );
    const displayName = item?.itemName || args.name;
    const displayCode = item?.itemCode || args.code || '-';
    const policy = item ? parseItemPolicyMeta(item) : null;
    const bom = findBomForTarget(args.name, args.code, params.items, engBoms, args.preferredBomId);
    const hdr = parseMultiLevelHeaderMeta(bom);
    const steps = extractRoutingStepsFromBom(bom, item || null);
    const hasSub = steps.some((s) => s.executionType === 'SUBCONTRACT');

    const isCycle = args.ancestorKeys.has(normKey);
    const cyclePath = isCycle ? [...args.ancestorNames, displayName] : [];
    const nextAncestorKeys = new Set(args.ancestorKeys);
    nextAncestorKeys.add(normKey);
    const nextAncestorNames = [...args.ancestorNames, displayName];

    const scrapFactor = FixedDecimal.ONE.add(args.scrapPctDec.div(FixedDecimal.HUNDRED, INTERNAL_SCALE));
    const effectiveQtyPerParentDec = args.qtyPerParentDec.mul(scrapFactor).round(INTERNAL_SCALE);

    const itemPriceDec = FixedDecimal.from(Math.max(0, Number(item?.price || 0)));
    const resolvedUnitCostDec = args.lineUnitCostDec.isPositive() ? args.lineUnitCostDec : itemPriceDec;

    let resolvedUnitWeightDec = FixedDecimal.ZERO;
    if (args.lineWeightDec.isPositive()) {
      const conv = resolveMassToKgFactor(args.lineWeightUom);
      if (!conv.known) {
        pushWarning({
          code: 'UNKNOWN_WEIGHT_UOM',
          severity: 'WARNING',
          itemName: displayName,
          message: `Unknown weight UOM "${args.lineWeightUom}" on "${displayName}" — treated as KG.`,
          path: nextAncestorNames,
        });
      }
      resolvedUnitWeightDec = args.lineWeightDec.mul(conv.factor).round(INTERNAL_SCALE);
    } else if (Number(item?.weightKg || 0) > 0) {
      resolvedUnitWeightDec = FixedDecimal.from(Number(item?.weightKg || 0));
    }

    if (isCycle) {
      cyclePaths.push(cyclePath);
      pushWarning({
        code: 'BOM_CYCLE',
        severity: 'ERROR',
        itemName: displayName,
        message: `Circular BOM dependency detected: ${cyclePath.join(' -> ')}`,
        path: cyclePath,
      });
    }

    const parsedLines: BomLine[] = bom ? parseBomLines(bom.bomLinesJson) : [];
    const hasExpandableChildren = Boolean(bom && parsedLines.length > 0 && !isCycle);
    const isDepthTruncated = Boolean(hasExpandableChildren && args.level >= maxDepth);
    if (isDepthTruncated) {
      anyDepthTruncated = true;
      pushWarning({
        code: 'DEPTH_CAP_REACHED',
        severity: 'WARNING',
        itemName: displayName,
        message: `BOM depth cap (${maxDepth}) reached at "${displayName}" (${hdr.bomNumber}). Sub-components not expanded further.`,
        path: nextAncestorNames,
      });
    }

    const childResults: InternalRollupResult[] = [];
    if (hasExpandableChildren && !isDepthTruncated) {
      parsedLines.forEach((ln, idx) => {
        const lineQty = FixedDecimal.from(Math.max(0, Number(ln.qtyPerValve) || 0));
        const rawScrap = Math.min(100, Math.max(0, Number(ln.scrapAllowancePct) || 0));
        const lineScrap = FixedDecimal.from(rawScrap);
        const lineScrapFactor = FixedDecimal.ONE.add(lineScrap.div(FixedDecimal.HUNDRED, INTERNAL_SCALE));
        const childEffPerParent = lineQty.mul(lineScrapFactor).round(INTERNAL_SCALE);
        const childCumNet = args.cumNetDec.mul(lineQty).round(INTERNAL_SCALE);
        const childCumEff = args.cumEffDec.mul(childEffPerParent).round(INTERNAL_SCALE);
        const childUnitCost = FixedDecimal.from(Math.max(0, Number(ln.unitCost) || 0));
        const childUnitWeight = FixedDecimal.from(Math.max(0, Number(ln.unitWeightKg) || 0));

        childResults.push(
          buildNode({
            name: ln.partName,
            code: ln.partCode,
            level: args.level + 1,
            pathId: `${args.pathId}.${idx}`,
            qtyPerParentDec: lineQty,
            scrapPctDec: lineScrap,
            lineUnitCostDec: childUnitCost,
            lineWeightDec: childUnitWeight,
            lineWeightUom: ln.weightUom || 'KG',
            cumNetDec: childCumNet,
            cumEffDec: childCumEff,
            stageUsed: ln.stageUsed,
            preferredBomId: ln.childBomId || '',
            ancestorKeys: nextAncestorKeys,
            ancestorNames: nextAncestorNames,
          })
        );
      });
    }

    const children = childResults.map((r) => r.node);
    const procurementType: 'MANUFACTURE' | 'PURCHASE' =
      children.length > 0
        ? 'MANUFACTURE'
        : policy?.procurementType || (item?.itemType === 'RAW_MATERIAL' ? 'PURCHASE' : 'MANUFACTURE');
    const execType: BomRollupNode['executionType'] =
      procurementType === 'PURCHASE' ? 'PURCHASE' : hasSub ? 'SUBCONTRACT' : 'INSIDE';

    let materialDec = FixedDecimal.ZERO;
    let insideDec = FixedDecimal.ZERO;
    let subcontractDec = FixedDecimal.ZERO;
    let netWeightDec = FixedDecimal.ZERO;
    let grossWeightDec = FixedDecimal.ZERO;

    if (!isCycle) {
      let ownInsidePerUnit = FixedDecimal.ZERO;
      let ownSubPerUnit = FixedDecimal.ZERO;
      if (bom && steps.length > 0) {
        steps.forEach((st) => {
          const stCost = FixedDecimal.from(Math.max(0, Number(st.processCost) || 0));
          if (st.executionType === 'SUBCONTRACT') {
            ownSubPerUnit = ownSubPerUnit.add(stCost);
          } else {
            ownInsidePerUnit = ownInsidePerUnit.add(stCost);
          }
        });
        const ownInsideScaled = args.cumEffDec.mul(ownInsidePerUnit).round(INTERNAL_SCALE);
        const ownSubScaled = args.cumEffDec.mul(ownSubPerUnit).round(INTERNAL_SCALE);
        insideDec = insideDec.add(ownInsideScaled);
        subcontractDec = subcontractDec.add(ownSubScaled);

        const rKey = bom.id || `${args.level}_${hdr.bomNumber || displayName}`;
        const existingRouting = routingMap.get(rKey);
        if (existingRouting) {
          existingRouting.cumEffQty = existingRouting.cumEffQty.add(args.cumEffDec);
          existingRouting.insideCost = existingRouting.insideCost.add(ownInsideScaled);
          existingRouting.subcontractCost = existingRouting.subcontractCost.add(ownSubScaled);
        } else {
          routingMap.set(rKey, {
            bomId: bom.id || '',
            bomNo: hdr.bomNumber || bom.drawingNo || displayCode,
            itemName: displayName,
            level: args.level,
            cumEffQty: args.cumEffDec,
            insideCost: ownInsideScaled,
            subcontractCost: ownSubScaled,
            steps,
          });
        }
      }

      if (childResults.length > 0) {
        let childNetWt = FixedDecimal.ZERO;
        let childGrossWt = FixedDecimal.ZERO;
        childResults.forEach((cr) => {
          materialDec = materialDec.add(cr.materialDec);
          insideDec = insideDec.add(cr.insideDec);
          subcontractDec = subcontractDec.add(cr.subcontractDec);
          childNetWt = childNetWt.add(cr.netWeightDec);
          childGrossWt = childGrossWt.add(cr.grossWeightDec);
        });
        if (childGrossWt.isPositive() || childNetWt.isPositive()) {
          netWeightDec = childNetWt;
          grossWeightDec = childGrossWt;
        } else if (resolvedUnitWeightDec.isPositive()) {
          netWeightDec = args.cumNetDec.mul(resolvedUnitWeightDec).round(INTERNAL_SCALE);
          grossWeightDec = args.cumEffDec.mul(resolvedUnitWeightDec).round(INTERNAL_SCALE);
        }
      } else {
        materialDec = args.cumEffDec.mul(resolvedUnitCostDec).round(INTERNAL_SCALE);
        netWeightDec = args.cumNetDec.mul(resolvedUnitWeightDec).round(INTERNAL_SCALE);
        grossWeightDec = args.cumEffDec.mul(resolvedUnitWeightDec).round(INTERNAL_SCALE);

        if (resolvedUnitCostDec.isZero()) {
          pushWarning({
            code: 'MISSING_COST',
            severity: 'WARNING',
            itemName: displayName,
            message: `Zero unit cost on leaf component "${displayName}".`,
            path: nextAncestorNames,
          });
        }
        if (resolvedUnitWeightDec.isZero()) {
          pushWarning({
            code: 'MISSING_WEIGHT',
            severity: 'WARNING',
            itemName: displayName,
            message: `Zero unit weight on leaf component "${displayName}".`,
            path: nextAncestorNames,
          });
        }

        const leafKey = `${normKey}|${displayCode.trim().toLowerCase()}|${(item?.uom || 'NOS').trim().toLowerCase()}`;
        const existingLeaf = leafMap.get(leafKey);
        if (existingLeaf) {
          existingLeaf.netQty = existingLeaf.netQty.add(args.cumNetDec);
          existingLeaf.effQty = existingLeaf.effQty.add(args.cumEffDec);
          existingLeaf.matCost = existingLeaf.matCost.add(materialDec);
          existingLeaf.netWeight = existingLeaf.netWeight.add(netWeightDec);
          existingLeaf.grossWeight = existingLeaf.grossWeight.add(grossWeightDec);
          existingLeaf.occurrenceCount += 1;
        } else {
          leafMap.set(leafKey, {
            itemName: displayName,
            partCode: displayCode,
            uom: item?.uom || 'NOS',
            componentType: item?.itemType || (args.level === 0 ? 'FINISH_GOODS' : 'RAW_MATERIAL'),
            procurementType,
            netQty: args.cumNetDec,
            effQty: args.cumEffDec,
            matCost: materialDec,
            netWeight: netWeightDec,
            grossWeight: grossWeightDec,
            unitCost: resolvedUnitCostDec,
            unitWeightKg: resolvedUnitWeightDec,
            occurrenceCount: 1,
          });
        }
      }
    }

    const totalNodeCostDec = materialDec.add(insideDec).add(subcontractDec);

    const node: BomRollupNode = {
      nodeId: `L${args.level}_${args.pathId}`,
      level: args.level,
      itemName: displayName,
      partCode: displayCode,
      componentType: item?.itemType || (args.level === 0 ? 'FINISH_GOODS' : 'RAW_MATERIAL'),
      procurementType,
      executionType: execType,
      uom: item?.uom || 'NOS',
      stageUsed: args.stageUsed,
      childBomId: bom?.id || '',
      childBomNo: bom ? hdr.bomNumber : '',
      leadTimeDays: policy?.leadTimeDays || hdr.leadTimeDays || 7,
      qtyPerParent: args.qtyPerParentDec.toNumber(QTY_SCALE),
      scrapAllowancePct: args.scrapPctDec.toNumber(PCT_SCALE),
      effectiveQtyPerParent: effectiveQtyPerParentDec.toNumber(QTY_SCALE),
      cumulativeNetQty: args.cumNetDec.toNumber(QTY_SCALE),
      cumulativeEffectiveQty: args.cumEffDec.toNumber(QTY_SCALE),
      unitCost: resolvedUnitCostDec.toNumber(COST_SCALE),
      unitWeightKg: resolvedUnitWeightDec.toNumber(WEIGHT_SCALE),
      materialCost: materialDec.toNumber(COST_SCALE),
      routingInsideCost: insideDec.toNumber(COST_SCALE),
      routingSubcontractCost: subcontractDec.toNumber(COST_SCALE),
      rolledUpTotalCost: totalNodeCostDec.toNumber(COST_SCALE),
      rolledUpNetWeightKg: netWeightDec.toNumber(WEIGHT_SCALE),
      rolledUpGrossWeightKg: grossWeightDec.toNumber(WEIGHT_SCALE),
      isCycle,
      cyclePath,
      isDepthTruncated,
      children,
    };

    return {
      node,
      materialDec,
      insideDec,
      subcontractDec,
      netWeightDec,
      grossWeightDec,
    };
  };

  const rootRes = buildNode({
    name: params.rootItemName,
    code: '',
    level: 0,
    pathId: '0',
    qtyPerParentDec: FixedDecimal.ONE,
    scrapPctDec: FixedDecimal.ZERO,
    lineUnitCostDec: FixedDecimal.ZERO,
    lineWeightDec: FixedDecimal.ZERO,
    lineWeightUom: 'KG',
    cumNetDec: rootQtyDec,
    cumEffDec: rootQtyDec,
    stageUsed: 'Final Assembly',
    preferredBomId: '',
    ancestorKeys: new Set<string>(),
    ancestorNames: [],
  });

  const walkFlat = (n: BomRollupNode) => {
    flatNodes.push(n);
    n.children.forEach(walkFlat);
  };
  walkFlat(rootRes.node);

  const flattenedMaterials: BomFlattenedMaterialRow[] = Array.from(leafMap.values()).map((l) => ({
    itemName: l.itemName,
    partCode: l.partCode,
    uom: l.uom,
    componentType: l.componentType,
    procurementType: l.procurementType,
    totalNetQty: l.netQty.toNumber(QTY_SCALE),
    totalEffectiveQty: l.effQty.toNumber(QTY_SCALE),
    unitCost: l.unitCost.toNumber(COST_SCALE),
    totalMaterialCost: l.matCost.toNumber(COST_SCALE),
    unitWeightKg: l.unitWeightKg.toNumber(WEIGHT_SCALE),
    totalNetWeightKg: l.netWeight.toNumber(WEIGHT_SCALE),
    totalGrossWeightKg: l.grossWeight.toNumber(WEIGHT_SCALE),
    occurrenceCount: l.occurrenceCount,
  }));

  const routingGroups: BomRoutingGroupRollup[] = Array.from(routingMap.values()).map((g) => ({
    bomId: g.bomId,
    bomNo: g.bomNo,
    itemName: g.itemName,
    level: g.level,
    cumulativeEffectiveQty: g.cumEffQty.toNumber(QTY_SCALE),
    insideCost: g.insideCost.toNumber(COST_SCALE),
    subcontractCost: g.subcontractCost.toNumber(COST_SCALE),
    totalProcessCost: g.insideCost.add(g.subcontractCost).toNumber(COST_SCALE),
    steps: g.steps,
  }));

  const totalProcessDec = rootRes.insideDec.add(rootRes.subcontractDec);
  const grandTotalDec = rootRes.materialDec.add(totalProcessDec);

  return {
    rootItemName: rootRes.node.itemName,
    rootQty: rootQtyDec.toNumber(QTY_SCALE),
    maxDepth,
    root: rootRes.node,
    flatNodes,
    flattenedMaterials,
    routingGroups,
    materialCost: rootRes.materialDec.toNumber(COST_SCALE),
    insideProcessCost: rootRes.insideDec.toNumber(COST_SCALE),
    subcontractProcessCost: rootRes.subcontractDec.toNumber(COST_SCALE),
    totalProcessCost: totalProcessDec.toNumber(COST_SCALE),
    totalCost: grandTotalDec.toNumber(COST_SCALE),
    unitCost: grandTotalDec.div(rootQtyDec, INTERNAL_SCALE).toNumber(COST_SCALE),
    netWeightKg: rootRes.netWeightDec.toNumber(WEIGHT_SCALE),
    grossWeightKg: rootRes.grossWeightDec.toNumber(WEIGHT_SCALE),
    unitNetWeightKg: rootRes.netWeightDec.div(rootQtyDec, INTERNAL_SCALE).toNumber(WEIGHT_SCALE),
    unitGrossWeightKg: rootRes.grossWeightDec.div(rootQtyDec, INTERNAL_SCALE).toNumber(WEIGHT_SCALE),
    hasCycle: cyclePaths.length > 0,
    cyclePaths,
    isDepthTruncated: anyDepthTruncated,
    warnings,
  };
}
