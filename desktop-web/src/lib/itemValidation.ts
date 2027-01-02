import type { BomDefinitionRecord, ConfigMasterRecord, ItemRecord, PrcRecord, StoreTxnRecord } from '../types/erp';
import { parsePrcRequiredMaterials } from '../data/productionCatalog';
import { parseBomLines as parseKitBomLines } from './imageThumb';
import { explodeBomForPrc, parseBomLines as parseValveBomLines, type BomExplosionRow, type BomLine } from './phase3Engines';

export interface ItemValidationResult {
  normalized: Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface ItemConfigValidationResult {
  normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface ValveBomValidationResult {
  normalized: {
    parentItemCode: string;
    parentItemName: string;
    drawingNo: string;
    drawingRev: string;
    totalEstCost: number;
    status: 'ACTIVE' | 'DRAFT' | 'OBSOLETE';
    remark: string;
  };
  hardErrors: string[];
  softWarnings: string[];
  isValid: boolean;
}

export interface BomIssueEvaluation {
  canIssue: boolean;
  hardError: string | null;
  warnings: string[];
  alreadyIssuedCount: number;
  shortageLineCount: number;
  exploded: BomExplosionRow[];
}

const HSN_REGEX = /^[0-9]{4,8}$/;

export function isDiscontinuedItem(mfgStatus: string | undefined | null): boolean {
  return String(mfgStatus || '').trim().toLowerCase() === 'discontinued';
}

export function isLowOrShortageItem(item: ItemRecord): boolean {
  if (item.itemType === 'PRODUCT_GROUP' || isDiscontinuedItem(item.mfgStatus)) return false;
  const demandGap = (item.demandQty || 0) - ((item.stockQty || 0) + (item.wipQty || 0) + (item.poQty || 0));
  if (demandGap > 0.001) return true;
  return (item.minStockQty || 0) > 0 && (item.stockQty || 0) < (item.minStockQty || 0);
}

export function isMissingHsn(item: ItemRecord): boolean {
  return item.itemType !== 'PRODUCT_GROUP' && !String(item.hsnCode || '').trim();
}

export function nextSequentialCode(prefix: string, existingCodes: string[], startAt = 101): string {
  const cleanPrefix = prefix.trim().toUpperCase();
  const escaped = cleanPrefix.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pattern = new RegExp(`^${escaped}-(\\d+)$`, 'i');
  let maxNum = startAt - 1;
  for (const code of existingCodes) {
    const match = pattern.exec(String(code || '').trim());
    if (!match) continue;
    const parsed = Number.parseInt(match[1], 10);
    if (Number.isFinite(parsed) && parsed > maxNum) maxNum = parsed;
  }
  return `${cleanPrefix}-${maxNum + 1}`;
}

export function deterministicItemDefaultId(masterType: string, code: string): string {
  const normType = String(masterType || '').trim().toUpperCase();
  const cleanCode = String(code || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '');
  const prefix =
    normType === 'ITEM_CATEGORY'
      ? 'itm_cat'
      : normType === 'MATERIAL_GRADE'
        ? 'itm_grd'
        : normType === 'SCRAP_GROUP'
          ? 'itm_scr'
          : 'itm_cfg';
  const suffix =
    normType === 'SCRAP_GROUP' && cleanCode.startsWith('scr_') ? cleanCode.slice(4) : cleanCode;
  return `${prefix}_${suffix}`;
}

function parseNonNegativeNumber(
  label: string,
  text: string | undefined,
  fallback: number,
  errors: string[],
  maxVal?: number
): number {
  if (text !== undefined) {
    const trimmed = text.trim();
    if (trimmed === '') return 0;
    const parsed = Number(trimmed);
    if (!Number.isFinite(parsed) || parsed < 0) {
      errors.push(`${label} must be a valid non-negative number.`);
      return 0;
    }
    if (maxVal !== undefined && parsed > maxVal) {
      errors.push(`${label} cannot exceed ${maxVal === 100 ? '100%' : String(maxVal)}.`);
      return maxVal;
    }
    return parsed;
  }
  if (!Number.isFinite(fallback) || fallback < 0) {
    errors.push(`${label} must be a valid non-negative number.`);
    return 0;
  }
  if (maxVal !== undefined && fallback > maxVal) {
    errors.push(`${label} cannot exceed ${maxVal === 100 ? '100%' : String(maxVal)}.`);
    return maxVal;
  }
  return fallback;
}

export function validateAndNormalizeItem(params: {
  raw: Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'>;
  editingId?: string | null;
  existingItems: ItemRecord[];
  gstPercentText?: string;
  priceText?: string;
  weightKgText?: string;
  minStockQtyText?: string;
  stockQtyText?: string;
  lockStockOnEdit?: boolean;
}): ItemValidationResult {
  const {
    raw,
    editingId,
    existingItems,
    gstPercentText,
    priceText,
    weightKgText,
    minStockQtyText,
    stockQtyText,
    lockStockOnEdit = true,
  } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const isNew = !editingId;
  const existingSelf = editingId ? existingItems.find((i) => i.id === editingId) : undefined;
  const itemType = (existingSelf?.itemType || raw.itemType || 'FINISH_GOODS').toUpperCase() as ItemRecord['itemType'];
  const isGroup = itemType === 'PRODUCT_GROUP';
  const cleanName = String(raw.itemName || '').trim();
  const cleanCode = String(raw.itemCode || '').trim().toUpperCase();
  const cleanCategory = isGroup ? 'Product Group' : String(raw.category || '').trim();
  const cleanHsn = String(raw.hsnCode || '').trim().replace(/\s+/g, '');
  const cleanGrade = String(raw.materialGrade || '').trim();
  const cleanMake = String(raw.makeBrand || '').trim();
  const cleanUom =
    String(raw.uom || '').trim().toUpperCase() ||
    (itemType === 'RAW_MATERIAL' ? 'KGS' : itemType === 'PRODUCT_GROUP' ? 'SET' : 'NOS');
  const cleanPacking = String(raw.packingType || '').trim() || 'No';
  const cleanEnquiry = itemType === 'FINISH_GOODS' ? (raw.enquiryStatus || 'EXISTING') : 'EXISTING';

  if (cleanName.length < 2) {
    hardErrors.push(
      isGroup
        ? 'Group Name is required (at least 2 characters).'
        : 'Item Name is required (at least 2 characters).'
    );
  }
  if (!isGroup && !cleanCategory) {
    hardErrors.push('Category is required. Select one or click + Add next to Category.');
  }

  const selfId = editingId || '';
  if (cleanName) {
    const dupName = existingItems.find(
      (i) => i.id !== selfId && i.itemName.trim().toLowerCase() === cleanName.toLowerCase()
    );
    if (dupName) {
      hardErrors.push(
        `Duplicate item name: "${dupName.itemName}" already exists (${dupName.itemType.replace('_', ' ')}).`
      );
    }
  }
  if (cleanCode) {
    const dupCode = existingItems.find(
      (i) => i.id !== selfId && String(i.itemCode || '').trim().toUpperCase() === cleanCode
    );
    if (dupCode) {
      hardErrors.push(`Duplicate Item Code "${cleanCode}" is already used by "${dupCode.itemName}".`);
    }
  }

  if (!isGroup && cleanHsn && !HSN_REGEX.test(cleanHsn)) {
    hardErrors.push('HSN Code must be 4 to 8 digits.');
  }

  const gstPercent = isGroup
    ? 0
    : parseNonNegativeNumber('GST (%)', gstPercentText, raw.gstPercent ?? 0, hardErrors, 100);
  const price = isGroup
    ? 0
    : parseNonNegativeNumber('Rate / Price', priceText, raw.price ?? 0, hardErrors);
  const weightKg =
    isGroup || itemType === 'CONSUMABLE'
      ? 0
      : parseNonNegativeNumber('Weight (kg)', weightKgText, raw.weightKg ?? 0, hardErrors);
  const minStockQty = isGroup
    ? 0
    : parseNonNegativeNumber('Min Stock Qty', minStockQtyText, raw.minStockQty ?? 0, hardErrors);

  const stockQty = isGroup
    ? 0
    : !isNew && lockStockOnEdit && existingSelf
      ? existingSelf.stockQty
      : parseNonNegativeNumber('Opening Stock Qty', stockQtyText, raw.stockQty ?? 0, hardErrors);

  if (!isGroup) {
    if (!cleanCode) softWarnings.push('Item Code is blank.');
    if (!cleanHsn) softWarnings.push('HSN Code is blank.');
    if (
      (itemType === 'RAW_MATERIAL' || itemType === 'FINISH_GOODS' || itemType === 'SEMI_FINISH') &&
      !cleanGrade
    ) {
      softWarnings.push('Material Grade is blank.');
    }
    if ((itemType === 'CONSUMABLE' || itemType === 'PACKING_MATERIAL') && !cleanMake) {
      softWarnings.push('Make / Brand is blank.');
    }
    if (price === 0 && !isDiscontinuedItem(raw.mfgStatus)) softWarnings.push('Unit Price is 0.');
    if (minStockQty === 0 && !isDiscontinuedItem(raw.mfgStatus)) {
      softWarnings.push('Min Stock Qty is 0 (no low-stock alert will fire).');
    }
    if (
      itemType === 'FINISH_GOODS' &&
      !String(raw.groupName || '').trim() &&
      parseKitBomLines(raw.bomSummary || '').length === 0
    ) {
      softWarnings.push('No Product Group or direct BOM parts linked yet.');
    }
  } else if (parseKitBomLines(raw.bomSummary || '').length === 0) {
    softWarnings.push('Product Group has no BOM parts added yet.');
  }

  return {
    normalized: {
      ...raw,
      itemType,
      itemCode: cleanCode,
      itemName: cleanName,
      category: cleanCategory,
      groupName: itemType === 'FINISH_GOODS' ? raw.groupName || '' : '',
      customerName: String(raw.customerName || '').trim(),
      enquiryStatus: cleanEnquiry,
      materialGrade: cleanGrade,
      uom: cleanUom,
      hsnCode: cleanHsn,
      gstPercent,
      price,
      weightKg,
      minStockQty,
      stockQty,
      mfgStatus: String(raw.mfgStatus || '').trim(),
      makeBrand: cleanMake,
      packingType: cleanPacking,
      remark: String(raw.remark || '').trim(),
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}

export function validateItemConfigMaster(params: {
  raw: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>;
  editingId?: string | null;
  existingConfigs: ConfigMasterRecord[];
  gstText?: string;
}): ItemConfigValidationResult {
  const { raw, editingId, existingConfigs, gstText } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const masterType = String(raw.masterType || '').trim().toUpperCase();
  const cleanName = String(raw.name || '').trim();
  const cleanCode = String(raw.code || '').trim().toUpperCase();
  const cleanHsn = String(raw.ledgerName || '').trim().replace(/\s+/g, '');
  const selfId = editingId || '';
  const sameType = existingConfigs.filter((c) => c.masterType.toUpperCase() === masterType);

  if (!cleanName) hardErrors.push('Name is required.');
  if (masterType === 'ITEM_CATEGORY' && !cleanCode) {
    hardErrors.push('Category Code is required.');
  }

  if (cleanName) {
    const dupName = sameType.find(
      (c) => c.id !== selfId && c.name.trim().toLowerCase() === cleanName.toLowerCase()
    );
    if (dupName) hardErrors.push(`Duplicate entry: "${dupName.name}" already exists.`);
  }
  if (cleanCode) {
    const dupCode = sameType.find(
      (c) => c.id !== selfId && String(c.code || '').trim().toUpperCase() === cleanCode
    );
    if (dupCode) hardErrors.push(`Duplicate code "${cleanCode}" is already used by "${dupCode.name}".`);
  }

  if (masterType === 'ITEM_CATEGORY') {
    const parent = String(raw.parentGroup || '').trim();
    if (parent && parent.toLowerCase() !== 'na' && parent.toLowerCase() === cleanName.toLowerCase()) {
      hardErrors.push('Category cannot be its own parent.');
    }
  }

  let numericA = raw.numericA ?? 0;
  if (masterType === 'MACHINE' || masterType === 'GAUGE') {
    if (cleanHsn && !HSN_REGEX.test(cleanHsn)) {
      hardErrors.push('HSN Code must be 4 to 8 digits.');
    }
    numericA = parseNonNegativeNumber('GST (%)', gstText, raw.numericA ?? 0, hardErrors, 100);
  }

  if (masterType === 'MACHINE') {
    if (!cleanCode) softWarnings.push('Machine Code is blank.');
    if (!String(raw.refCode || '').trim()) softWarnings.push('Serial No. is blank.');
    if (!String(raw.entryType || '').trim()) softWarnings.push('Installed On date is blank.');
  }
  if (masterType === 'GAUGE' && !cleanHsn) {
    softWarnings.push('HSN Code is blank.');
  }

  return {
    normalized: {
      ...raw,
      masterType: masterType as ConfigMasterRecord['masterType'],
      code: cleanCode,
      name: cleanName,
      parentGroup: String(raw.parentGroup || '').trim() || (masterType === 'ITEM_CATEGORY' ? 'NA' : ''),
      category: String(raw.category || '').trim(),
      subtitle: String(raw.subtitle || '').trim(),
      refCode: String(raw.refCode || '').trim(),
      entryType: String(raw.entryType || '').trim(),
      symbol: String(raw.symbol || '').trim() || (masterType === 'SCRAP_GROUP' ? 'KGS' : 'NOS'),
      ledgerName: cleanHsn,
      numericA,
      effectIn: String(raw.effectIn || '').trim(),
      colorCode: String(raw.colorCode || '').trim(),
      details: String(raw.details || '').trim(),
      status: raw.status || 'ACTIVE',
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}

export function validateValveBom(params: {
  parentItemName: string;
  parentItemCode: string;
  drawingNo: string;
  drawingRev: string;
  status: 'ACTIVE' | 'DRAFT' | 'OBSOLETE';
  remark: string;
  lines: BomLine[];
  editingId?: string | null;
  existingBoms: BomDefinitionRecord[];
}): ValveBomValidationResult {
  const {
    parentItemName,
    parentItemCode,
    drawingNo,
    drawingRev,
    status,
    remark,
    lines,
    editingId,
    existingBoms,
  } = params;
  const hardErrors: string[] = [];
  const softWarnings: string[] = [];

  const cleanName = parentItemName.trim();
  const cleanCode = parentItemCode.trim().toUpperCase();
  const cleanDwg = drawingNo.trim().toUpperCase();
  const cleanRev = drawingRev.trim() || 'Rev 00';
  const cleanStatus = (status || 'ACTIVE') as 'ACTIVE' | 'DRAFT' | 'OBSOLETE';

  if (!cleanName) hardErrors.push('Finish Good Valve Name is required.');
  if (!cleanDwg) hardErrors.push('Drawing No is required.');
  if (lines.length === 0) hardErrors.push('Add at least one BOM component line.');

  const selfId = editingId || '';
  if (cleanDwg && cleanRev.toUpperCase() !== 'MRP_RUN') {
    const dupDwg = existingBoms.find(
      (b) =>
        b.id !== selfId &&
        b.drawingRev.trim().toUpperCase() !== 'MRP_RUN' &&
        b.drawingNo.trim().toUpperCase() === cleanDwg &&
        b.drawingRev.trim().toLowerCase() === cleanRev.toLowerCase()
    );
    if (dupDwg) {
      hardErrors.push(
        `Duplicate Drawing "${cleanDwg}" (${cleanRev}) already exists for ${dupDwg.parentItemName}.`
      );
    }
  }

  const seenParts = new Set<string>();
  lines.forEach((ln, idx) => {
    const partKey = String(ln.partName || '').trim().toLowerCase();
    if (!partKey) {
      hardErrors.push(`BOM line ${idx + 1} is missing a Part Name.`);
    } else if (seenParts.has(partKey)) {
      hardErrors.push(`Duplicate BOM component: "${ln.partName}".`);
    } else {
      seenParts.add(partKey);
    }
    if (!Number.isFinite(ln.qtyPerValve) || ln.qtyPerValve <= 0) {
      hardErrors.push(`Line "${ln.partName || `#${idx + 1}`}": Qty per Valve must be greater than 0.`);
    }
    if (!Number.isFinite(ln.unitCost) || ln.unitCost < 0) {
      hardErrors.push(`Line "${ln.partName || `#${idx + 1}`}": Unit Cost cannot be negative.`);
    }
    const scrap = ln.scrapAllowancePct ?? 0;
    if (!Number.isFinite(scrap) || scrap < 0 || scrap > 100) {
      hardErrors.push(`Line "${ln.partName || `#${idx + 1}`}": Scrap Allowance (%) must be between 0 and 100.`);
    }
    const wt = ln.unitWeightKg ?? 0;
    if (!Number.isFinite(wt) || wt < 0) {
      hardErrors.push(`Line "${ln.partName || `#${idx + 1}`}": Unit Weight cannot be negative.`);
    }
  });

  if (!cleanCode) softWarnings.push('Valve Item Code is blank.');
  const zeroCostCount = lines.filter((l) => l.unitCost === 0).length;
  if (zeroCostCount > 0) softWarnings.push(`${zeroCostCount} component line(s) have 0 unit cost.`);
  if (cleanStatus === 'DRAFT') softWarnings.push('BOM is marked DRAFT — verify before releasing to production.');
  if (cleanStatus === 'OBSOLETE') softWarnings.push('BOM is OBSOLETE — Store RM auto-issue will be blocked.');

  const totalEstCost = lines.reduce((sum, l) => {
    const q = Math.max(0, Number(l.qtyPerValve) || 0);
    const c = Math.max(0, Number(l.unitCost) || 0);
    const s = Math.min(100, Math.max(0, Number(l.scrapAllowancePct) || 0));
    return sum + q * (1 + s / 100) * c;
  }, 0);

  return {
    normalized: {
      parentItemCode: cleanCode,
      parentItemName: cleanName,
      drawingNo: cleanDwg,
      drawingRev: cleanRev,
      totalEstCost,
      status: cleanStatus,
      remark: remark.trim(),
    },
    hardErrors,
    softWarnings,
    isValid: hardErrors.length === 0,
  };
}

export function evaluateBomPrcIssue(params: {
  bom: BomDefinitionRecord;
  prc: PrcRecord | null;
  items: ItemRecord[];
  storeTxns: StoreTxnRecord[];
  hasStoreWrite: boolean;
}): BomIssueEvaluation {
  const { bom, prc, items, storeTxns, hasStoreWrite } = params;
  if (!hasStoreWrite) {
    return {
      canIssue: false,
      hardError: 'Store write permission is required to issue BOM materials.',
      warnings: [],
      alreadyIssuedCount: 0,
      shortageLineCount: 0,
      exploded: [],
    };
  }
  if (!prc) {
    return {
      canIssue: false,
      hardError: 'Select an active PRC batch first.',
      warnings: [],
      alreadyIssuedCount: 0,
      shortageLineCount: 0,
      exploded: [],
    };
  }
  const fullExploded = explodeBomForPrc(bom, prc.qty, items);
  if (bom.status === 'OBSOLETE') {
    return {
      canIssue: false,
      hardError: `Cannot auto-issue from an OBSOLETE BOM (${bom.drawingNo} ${bom.drawingRev}).`,
      warnings: [],
      alreadyIssuedCount: 0,
      shortageLineCount: fullExploded.filter((r) => r.shortageQty > 0).length,
      exploded: fullExploded,
    };
  }
  if (fullExploded.length === 0) {
    return {
      canIssue: false,
      hardError: `No BOM components found for ${bom.drawingNo}.`,
      warnings: [],
      alreadyIssuedCount: 0,
      shortageLineCount: 0,
      exploded: [],
    };
  }

  const prcNoLower = prc.prcNo.trim().toLowerCase();
  const prcMatIssuedMap = new Map<string, number>();
  for (const m of parsePrcRequiredMaterials(prc.requiredMaterialsJson)) {
    const k = m.itemName.trim().toLowerCase();
    if (k) {
      prcMatIssuedMap.set(k, (prcMatIssuedMap.get(k) || 0) + Math.max(0, Number(m.issuedQty || 0)));
    }
  }
  const txnIssuedMap = new Map<string, number>();
  for (const t of storeTxns) {
    if (
      String(t.txnType || '').toUpperCase() === 'RM_ISSUE' &&
      String(t.prcNo || '').trim().toLowerCase() === prcNoLower
    ) {
      const k = String(t.itemName || '').trim().toLowerCase();
      if (k) {
        const netIssued = Math.max(0, Number(t.qty || 0) - Number(t.returnQty || 0));
        txnIssuedMap.set(k, (txnIssuedMap.get(k) || 0) + netIssued);
      }
    }
  }

  const exploded = fullExploded.map((row) => {
    const k = row.line.partName.trim().toLowerCase();
    const alreadyIssued = Math.max(prcMatIssuedMap.get(k) || 0, txnIssuedMap.get(k) || 0);
    const remainingReq = Math.round(Math.max(0, row.requiredQty - alreadyIssued) * 1000) / 1000;
    const shortageQty = Math.round(Math.max(0, remainingReq - row.availableStock) * 1000) / 1000;
    return {
      ...row,
      requiredQty: remainingReq,
      shortageQty,
    };
  });

  const warnings: string[] = [];
  const alreadyIssuedCount = storeTxns.filter(
    (t) =>
      String(t.txnType || '').toUpperCase() === 'RM_ISSUE' &&
      String(t.prcNo || '').trim().toLowerCase() === prcNoLower &&
      String(t.remark || '').toLowerCase().includes(bom.drawingNo.trim().toLowerCase())
  ).length;
  if (alreadyIssuedCount > 0 || Array.from(prcMatIssuedMap.values()).some((v) => v > 0.001)) {
    warnings.push(`Previous RM_ISSUE qty for ${prc.prcNo} was subtracted; showing remaining balance only.`);
  }
  if (bom.status === 'DRAFT') {
    warnings.push('This BOM is still marked DRAFT — confirm before issuing material.');
  }
  if (parseValveBomLines(bom.bomLinesJson).some((l) => l.qtyPerValve <= 0)) {
    warnings.push('One or more BOM lines have invalid qty.');
  }

  const totalRemaining = exploded.reduce((s, r) => s + r.requiredQty, 0);
  if (totalRemaining <= 0.001) {
    return {
      canIssue: false,
      hardError: `All BOM components are already fully issued for ${prc.prcNo}.`,
      warnings,
      alreadyIssuedCount: Math.max(alreadyIssuedCount, 1),
      shortageLineCount: 0,
      exploded,
    };
  }

  const shortRows = exploded.filter((r) => r.requiredQty > 0.001 && r.shortageQty > 0.001);
  if (shortRows.length > 0) {
    const preview = shortRows
      .slice(0, 3)
      .map((r) => `${r.line.partName} (short ${r.shortageQty} ${r.line.uom})`)
      .join(', ');
    return {
      canIssue: false,
      hardError: `Insufficient Store stock for ${preview}. Add GRN or Opening Stock before BOM issue.`,
      warnings,
      alreadyIssuedCount,
      shortageLineCount: shortRows.length,
      exploded,
    };
  }

  return {
    canIssue: true,
    hardError: null,
    warnings,
    alreadyIssuedCount,
    shortageLineCount: 0,
    exploded,
  };
}
