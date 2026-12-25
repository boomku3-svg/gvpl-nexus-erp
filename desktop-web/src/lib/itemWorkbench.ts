import type { BomDefinitionRecord, ConfigMasterRecord, ItemRecord } from '../types/erp';
import { parseBomLines, serializeBomLines, type BomLine } from './phase3Engines';
import type { QcParameterRow } from './qualityHelpers';

export interface WorkbenchProcessRow {
  seq: number;
  processNo: string;
  processName: string;
}

export interface WorkbenchProcessDetailRow {
  processNo: string;
  processName: string;
  cycleTimeSec: number;
  finishWeightKg: number;
  processCost: number;
  costPerUnit: number;
  outputQty: number;
  wpsNo: string;
  drawingAttachment: string;
}

export interface WorkbenchMaterialRow {
  partCode: string;
  componentName: string;
  requiredQty: number;
  uom: string;
  unitCost: number;
  requiredInProcess: string;
  alternativeOf: string;
  remark: string;
}

export interface WorkbenchPackingRow {
  packingType: string;
  qtyPerBox: number;
  boxDimensions: string;
  netWeightKg: number;
  grossWeightKg: number;
  remark: string;
}

export interface WorkbenchRevisionRow {
  revNo: string;
  revDate: string;
  changeRemark: string;
  customerDrgFile: string;
  companyDrgFile: string;
}

export interface WorkbenchInspectionParamRow {
  paramName: string;
  specification: string;
  tolerance: string;
  checkMethod: string;
  sampleFreq: string;
  stageName: string;
  remark: string;
}

export interface ItemWorkbenchData {
  processes: WorkbenchProcessRow[];
  processDetails: WorkbenchProcessDetailRow[];
  bomMaterials: WorkbenchMaterialRow[];
  packingStandards: WorkbenchPackingRow[];
  revisions: WorkbenchRevisionRow[];
  inspectionParams: WorkbenchInspectionParamRow[];
}

function todayDmy(): string {
  const d = new Date();
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const yyyy = d.getFullYear();
  return `${dd}-${mm}-${yyyy}`;
}

export function buildDefaultWorkbench(
  item: ItemRecord | null,
  bom: BomDefinitionRecord | null,
  allItems: ItemRecord[] = [],
  processStages: string[] = []
): ItemWorkbenchData {
  const existingLines = parseBomLines(bom?.bomLinesJson);
  const directLines = item?.bomSummary
    ? item.bomSummary
        .split(/\r?\n|;/)
        .map((l) => l.trim())
        .filter((l) => l && !l.startsWith('META|') && !l.startsWith('@ENG_META::'))
        .map((line) => {
          const [rawName, rawQty] = line.includes('::') ? line.split('::') : line.split('|');
          const name = (rawName || '').trim();
          const matched = allItems.find((i) => i.itemName.trim().toLowerCase() === name.toLowerCase());
          return {
            partCode: matched?.itemCode || 'PRT',
            componentName: name,
            requiredQty: Math.max(0.001, Number(rawQty) || 1),
            uom: matched?.uom || 'NOS',
            unitCost: Number(matched?.price || 0),
            requiredInProcess: 'Assembly',
            alternativeOf: '',
            remark: '',
          };
        })
        .filter((r) => r.componentName)
    : [];

  const defaultStageNames =
    processStages.length > 0
      ? processStages.slice(0, 6)
      : ['Cutting', 'Forging', 'CNC Machining', 'Drilling & Tapping', 'Assembly', 'Hydro Testing'];

  const processes: WorkbenchProcessRow[] = defaultStageNames.map((name, i) => ({
    seq: i + 1,
    processNo: `P${String(i + 1).padStart(2, '0')}`,
    processName: name,
  }));

  const processDetails: WorkbenchProcessDetailRow[] = processes.map((p) => ({
    processNo: p.processNo,
    processName: p.processName,
    cycleTimeSec: 60,
    finishWeightKg: Number(item?.weightKg || 0),
    processCost: 0,
    costPerUnit: 0,
    outputQty: 1,
    wpsNo: '',
    drawingAttachment: '',
  }));

  const bomMaterials: WorkbenchMaterialRow[] =
    existingLines.length > 0
      ? existingLines.map((l) => ({
          partCode: l.partCode,
          componentName: l.partName,
          requiredQty: l.qtyPerValve,
          uom: l.uom,
          unitCost: l.unitCost,
          requiredInProcess: l.stageUsed || processes[0]?.processName || 'Cutting',
          alternativeOf: '',
          remark: l.remark,
        }))
      : directLines;

  const packingStandards: WorkbenchPackingRow[] = [
    {
      packingType: item?.packingType && item.packingType !== 'No' ? item.packingType : 'Corrugated Box',
      qtyPerBox: 10,
      boxDimensions: '18 x 11 x 12 inch',
      netWeightKg: Number(((item?.weightKg || 1) * 10).toFixed(2)),
      grossWeightKg: Number(((item?.weightKg || 1) * 10 + 1.2).toFixed(2)),
      remark: 'VCI poly bag + bubble protection',
    },
  ];

  const revisions: WorkbenchRevisionRow[] = [
    {
      revNo: bom?.drawingRev || 'Rev 00',
      revDate: bom?.revisionDate || todayDmy(),
      changeRemark: bom?.remark || 'Initial production standard release',
      customerDrgFile: '',
      companyDrgFile: '',
    },
  ];

  const inspectionParams: WorkbenchInspectionParamRow[] = [
    {
      paramName: 'Hydrostatic Shell Test Pressure',
      specification: '207 Bar (API 598)',
      tolerance: 'Zero Visible Leakage',
      checkMethod: 'Hydro Test Bench',
      sampleFreq: '100%',
      stageName: 'Hydro Testing',
      remark: '',
    },
    {
      paramName: 'Thread / End Connection Go-NoGo',
      specification: 'ASME B1.20.1 / B16.11',
      tolerance: 'Gauge Fit',
      checkMethod: 'Thread Plug & Ring Gauge',
      sampleFreq: '5 Pcs / Lot',
      stageName: 'CNC Machining',
      remark: '',
    },
  ];

  return {
    processes,
    processDetails,
    bomMaterials,
    packingStandards,
    revisions,
    inspectionParams,
  };
}

export function parseItemWorkbench(
  rawJson: string | undefined,
  item: ItemRecord | null,
  bom: BomDefinitionRecord | null,
  allItems: ItemRecord[] = [],
  processStages: string[] = []
): ItemWorkbenchData {
  const fallback = buildDefaultWorkbench(item, bom, allItems, processStages);
  if (!rawJson || !rawJson.trim()) return fallback;
  try {
    const parsed = JSON.parse(rawJson) as Partial<ItemWorkbenchData>;
    return {
      processes: Array.isArray(parsed.processes) && parsed.processes.length > 0 ? parsed.processes : fallback.processes,
      processDetails: Array.isArray(parsed.processDetails) ? parsed.processDetails : fallback.processDetails,
      bomMaterials: Array.isArray(parsed.bomMaterials) ? parsed.bomMaterials : fallback.bomMaterials,
      packingStandards: Array.isArray(parsed.packingStandards) ? parsed.packingStandards : fallback.packingStandards,
      revisions: Array.isArray(parsed.revisions) ? parsed.revisions : fallback.revisions,
      inspectionParams: Array.isArray(parsed.inspectionParams) ? parsed.inspectionParams : fallback.inspectionParams,
    };
  } catch {
    return fallback;
  }
}

export function serializeItemWorkbench(data: ItemWorkbenchData): string {
  return JSON.stringify(data);
}

export function workbenchMaterialsToBomLines(materials: WorkbenchMaterialRow[], allItems: ItemRecord[]): string {
  const lines: BomLine[] = materials
    .filter((m) => m.componentName.trim())
    .map((m, idx) => {
      const matched = allItems.find((i) => i.itemName.trim().toLowerCase() === m.componentName.trim().toLowerCase());
      const cType =
        matched?.itemType === 'SEMI_FINISH' ||
        matched?.itemType === 'CONSUMABLE' ||
        matched?.itemType === 'PACKING_MATERIAL'
          ? matched.itemType
          : 'RAW_MATERIAL';
      return {
        partCode: (m.partCode || matched?.itemCode || `PRT-${idx + 1}`).trim(),
        partName: m.componentName.trim(),
        componentType: cType,
        materialGrade: matched?.materialGrade || '',
        qtyPerValve: Math.max(0.001, Number(m.requiredQty) || 1),
        uom: (m.uom || matched?.uom || 'NOS').trim(),
        unitCost: Math.max(0, Number(m.unitCost ?? matched?.price) || 0),
        stageUsed: (m.requiredInProcess || 'Assembly').trim(),
        remark: [m.alternativeOf ? `Alt: ${m.alternativeOf}` : '', m.remark].filter(Boolean).join(' | '),
      };
    });
  return serializeBomLines(lines);
}

export function findWorkbenchBomForItem(
  item: ItemRecord,
  bomDefinitions: BomDefinitionRecord[]
): BomDefinitionRecord | null {
  const nameLower = item.itemName.trim().toLowerCase();
  return (
    bomDefinitions.find((b) => b.parentItemId && b.parentItemId === item.id) ||
    bomDefinitions.find((b) => b.parentItemName.trim().toLowerCase() === nameLower) ||
    null
  );
}

export function extractProcessStagesFromConfig(configMasters: ConfigMasterRecord[]): string[] {
  const custom = configMasters
    .filter((c) => c.masterType === 'PROCESS_STAGE' || c.masterType === 'OPERATION')
    .map((c) => c.name.trim())
    .filter(Boolean);
  const defaults = [
    'Cutting',
    'Forging',
    'Heat Treatment',
    'Ruff Machining',
    'CNC Machining',
    'Drilling & Tapping',
    'Lapping',
    'Assembly',
    'Hydro Testing',
    'NDT Inspection',
    'Painting & Marking',
    'Final QC & Packing',
  ];
  return Array.from(new Set([...custom, ...defaults]));
}

export function resolveWorkbenchForProduct(
  productName: string,
  allItems: ItemRecord[],
  bomDefinitions: BomDefinitionRecord[],
  configMasters: ConfigMasterRecord[] = []
): ItemWorkbenchData | null {
  const target = (productName || '').trim().toLowerCase();
  if (!target) return null;
  const item =
    allItems.find((i) => i.itemName.trim().toLowerCase() === target) ||
    allItems.find((i) => i.itemCode.trim().toLowerCase() === target) ||
    null;
  const bom =
    (item ? findWorkbenchBomForItem(item, bomDefinitions) : null) ||
    bomDefinitions.find((b) => b.parentItemName.trim().toLowerCase() === target) ||
    null;
  if (!item && !bom) return null;
  return parseItemWorkbench(
    bom?.workbenchJson,
    item,
    bom,
    allItems,
    extractProcessStagesFromConfig(configMasters)
  );
}

export function workbenchParamsToQcRows(
  params: WorkbenchInspectionParamRow[],
  stageFilter = ''
): QcParameterRow[] {
  if (!params || params.length === 0) return [];
  const sk = stageFilter.trim().toLowerCase();
  const stageMatched = sk
    ? params.filter((p) => {
        const st = (p.stageName || '').trim().toLowerCase();
        return st && (st === sk || st.includes(sk) || sk.includes(st));
      })
    : params;
  const source = stageMatched.length > 0 ? stageMatched : params;
  return source.map((ip) => {
    const tolRaw = (ip.tolerance || '').trim();
    let tolMin = '';
    let tolMax = tolRaw;
    if (tolRaw.startsWith('±') || tolRaw.startsWith('+/-')) {
      const mag = tolRaw.replace(/^±|^\+\/-/g, '').trim();
      tolMin = `-${mag}`;
      tolMax = `+${mag}`;
    } else if (tolRaw.includes('/')) {
      const [a, b] = tolRaw.split('/', 2);
      tolMin = (a || '').trim();
      tolMax = (b || '').trim();
    }
    return {
      parameter: ip.paramName || '',
      specification: ip.specification || '',
      tolMin,
      tolMax,
      usl: '',
      lsl: '',
      instrument: ip.checkMethod || '',
      size: '',
      frequency: ip.sampleFreq || '100%',
      reading: '',
      s1: '',
      s2: '',
      s3: '',
      s4: '',
      s5: '',
      result: 'OK',
      remark: ip.remark || '',
    };
  });
}
