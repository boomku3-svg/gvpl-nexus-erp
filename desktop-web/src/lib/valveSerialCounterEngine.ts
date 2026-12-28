import type { SystemCounterRecord, ValveSerialRecord } from '../types/erp';

export type ValveSerialMode = 'AUTO' | 'CUSTOM' | 'NONE';

export const DEFAULT_VALVE_SERIAL_PREFIX = 'G26';
export const DEFAULT_VALVE_SERIAL_PAD_LENGTH = 4;
export const VALVE_SERIAL_COUNTER_DOC_ID = 'valve_serial';

export interface ValveSerialCounterConfig {
  prefix: string;
  padLength: number;
  lastSeq: number;
  updatedAt?: string;
  updatedByName?: string;
  overrideAuditReason?: string;
  lastReservedRange?: string;
}

export interface ValveSerialReservationPlan {
  serialMode: ValveSerialMode;
  serials: string[];
  startSeq: number;
  endSeq: number;
  summary: string;
  consumesCounter: boolean;
}

export function normalizeSerialMode(raw?: string | null): ValveSerialMode {
  const mode = String(raw || '').trim().toUpperCase();
  if (mode === 'AUTO' || mode === 'CUSTOM' || mode === 'NONE') return mode;
  return 'NONE';
}

export function sanitizeSerialPrefix(prefix?: string | null): string {
  const cleaned = String(prefix || '')
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9\-_/]/g, '')
    .slice(0, 24);
  return cleaned || DEFAULT_VALVE_SERIAL_PREFIX;
}

export function clampPadLength(padLength?: number | null): number {
  const n = Math.floor(Number(padLength));
  if (!Number.isFinite(n)) return DEFAULT_VALVE_SERIAL_PAD_LENGTH;
  return Math.max(2, Math.min(8, n));
}

export function counterRecordToConfig(rec?: Partial<SystemCounterRecord> | null): ValveSerialCounterConfig {
  return {
    prefix: sanitizeSerialPrefix(rec?.prefix || DEFAULT_VALVE_SERIAL_PREFIX),
    padLength: clampPadLength(rec?.padLength ?? DEFAULT_VALVE_SERIAL_PAD_LENGTH),
    lastSeq: Math.max(0, Math.floor(Number(rec?.lastSeq) || 0)),
    updatedByName: rec?.updatedByName || '',
    overrideAuditReason: rec?.overrideAuditReason || '',
    lastReservedRange: rec?.lastReservedRange || '',
  };
}

export function formatValveSerial(
  prefix: string,
  seq: number,
  padLength: number = DEFAULT_VALVE_SERIAL_PAD_LENGTH
): string {
  const safePrefix = sanitizeSerialPrefix(prefix);
  const safePad = clampPadLength(padLength);
  const safeSeq = Math.max(1, Math.floor(Number(seq) || 1));
  return `${safePrefix}${String(safeSeq).padStart(safePad, '0')}`;
}

export function parseValveSerialFormat(serial: string): { prefix: string; seq: number; padLength: number } | null {
  const trimmed = String(serial || '').trim().toUpperCase();
  const match = trimmed.match(/^(.*?)(\d+)$/);
  if (!match) return null;
  const prefix = match[1] || '';
  const digits = match[2];
  const seq = Number.parseInt(digits, 10);
  if (!Number.isFinite(seq) || seq < 0) return null;
  return {
    prefix: sanitizeSerialPrefix(prefix || DEFAULT_VALVE_SERIAL_PREFIX),
    seq,
    padLength: clampPadLength(digits.length),
  };
}

export function generateSequentialSerials(
  prefix: string,
  startSeq: number,
  count: number,
  padLength: number = DEFAULT_VALVE_SERIAL_PAD_LENGTH
): string[] {
  const qty = Math.max(0, Math.floor(Number(count) || 0));
  if (qty <= 0) return [];
  const start = Math.max(1, Math.floor(Number(startSeq) || 1));
  const out: string[] = [];
  for (let i = 0; i < qty; i += 1) {
    out.push(formatValveSerial(prefix, start + i, padLength));
  }
  return out;
}

export function parseSerialListText(raw?: string | null): string[] {
  if (!raw) return [];
  const seen = new Set<string>();
  const out: string[] = [];
  String(raw)
    .split(/[\s,;\n\r|]+/)
    .map((s) => s.trim().toUpperCase())
    .filter(Boolean)
    .forEach((s) => {
      if (!seen.has(s)) {
        seen.add(s);
        out.push(s);
      }
    });
  return out;
}

export function formatSerialRangeSummary(serials: string[]): string {
  const clean = parseSerialListText(serials.join(','));
  if (clean.length === 0) return '';
  if (clean.length === 1) return clean[0];
  return `${clean[0]} - ${clean[clean.length - 1]} (${clean.length})`;
}

export function makeSoLineKey(soNo: string, lineIndex: number): string {
  const cleanSo = String(soNo || '').trim().toUpperCase().replace(/[^A-Z0-9\-_/]/g, '');
  const idx = Math.max(0, Math.floor(Number(lineIndex) || 0));
  if (!cleanSo) return `LINE-${idx + 1}`;
  return `${cleanSo}#L${idx + 1}`.slice(0, 80);
}

export function planLineSerialReservation(params: {
  serialMode: ValveSerialMode;
  qty: number;
  customSerialsText?: string;
  config: ValveSerialCounterConfig;
}): ValveSerialReservationPlan {
  const mode = normalizeSerialMode(params.serialMode);
  const count = Math.max(0, Math.ceil(Number(params.qty) || 0));
  if (mode === 'NONE' || count <= 0) {
    return {
      serialMode: 'NONE',
      serials: [],
      startSeq: params.config.lastSeq,
      endSeq: params.config.lastSeq,
      summary: 'Unserialized (Stock / None)',
      consumesCounter: false,
    };
  }
  if (mode === 'CUSTOM') {
    const customList = parseSerialListText(params.customSerialsText);
    return {
      serialMode: 'CUSTOM',
      serials: customList,
      startSeq: params.config.lastSeq,
      endSeq: params.config.lastSeq,
      summary: customList.length > 0 ? formatSerialRangeSummary(customList) : 'Custom Serials Pending',
      consumesCounter: false,
    };
  }
  const startSeq = Math.max(0, Math.floor(params.config.lastSeq)) + 1;
  const endSeq = startSeq + count - 1;
  const serials = generateSequentialSerials(params.config.prefix, startSeq, count, params.config.padLength);
  return {
    serialMode: 'AUTO',
    serials,
    startSeq,
    endSeq,
    summary: formatSerialRangeSummary(serials),
    consumesCounter: true,
  };
}

export function buildReservedValveSerialDoc(params: {
  serialNo: string;
  soNo: string;
  soLineKey: string;
  serialMode: ValveSerialMode;
  customerName: string;
  productName: string;
  valveType?: string;
  sizeRating?: string;
  materialGrade?: string;
  prcNo?: string;
  remark?: string;
  memberUids: string[];
  createdBy: string;
}): Omit<ValveSerialRecord, 'id'> {
  // Firestore rule requires valve_serials.prcNo to be non-empty (min 1 char).
  const safePrcNo = String(params.prcNo || '').trim() || String(params.soNo || '').trim() || 'PENDING_PRC';
  return {
    serialNo: String(params.serialNo || '').trim().toUpperCase().slice(0, 80),
    prcNo: safePrcNo.slice(0, 60),
    soNo: String(params.soNo || '').trim().slice(0, 60),
    customerName: String(params.customerName || '').trim().slice(0, 180),
    productName: String(params.productName || '').trim().slice(0, 220),
    valveType: String(params.valveType || '').trim().slice(0, 80),
    sizeRating: String(params.sizeRating || '').trim().slice(0, 80),
    materialGrade: String(params.materialGrade || '').trim().slice(0, 120),
    bodyHeatNo: '',
    bonnetHeatNo: '',
    trimHeatNo: '',
    chemicalSpec: '',
    mechanicalSpec: '',
    shellTestBar: 0,
    seatTestBar: 0,
    airTestBar: 0,
    holdTimeSec: 60,
    hydroResult: 'PENDING',
    ndtStatus: 'PENDING',
    finalResult: 'PENDING',
    mtcNo: '',
    mtcDate: '',
    packingNo: '',
    dcNo: '',
    invoiceNo: '',
    inspectorName: '',
    serialMode: normalizeSerialMode(params.serialMode),
    soLineKey: String(params.soLineKey || '').trim().slice(0, 80),
    remark: String(params.remark || `Reserved on ${params.soNo}`).trim().slice(0, 500),
    memberUids: params.memberUids.length ? params.memberUids : [params.createdBy],
    createdBy: params.createdBy,
  };
}

export function inferHighestSeqForPrefix(
  serials: Pick<ValveSerialRecord, 'serialNo'>[],
  prefix: string
): number {
  const safePrefix = sanitizeSerialPrefix(prefix);
  let maxSeq = 0;
  for (const s of serials) {
    const parsed = parseValveSerialFormat(s.serialNo);
    if (parsed && parsed.prefix === safePrefix && parsed.seq > maxSeq) {
      maxSeq = parsed.seq;
    }
  }
  return maxSeq;
}

export function isValveSerialVoided(
  serial: Partial<Pick<ValveSerialRecord, 'remark' | 'ndtStatus'>>
): boolean {
  const ndt = String(serial?.ndtStatus || '').trim().toUpperCase();
  if (ndt === 'VOID' || ndt === 'CANCELLED') return true;
  const rem = String(serial?.remark || '').toUpperCase();
  return rem.includes('[VOID') || rem.includes('[CANCELLED');
}

export function markValveSerialVoidRemark(
  existingRemark: string | undefined | null,
  reason: string,
  statusTag: 'VOID' | 'CANCELLED' = 'VOID'
): string {
  const cleanReason = String(reason || 'SO updated').trim().slice(0, 120);
  const tag = `[${statusTag}: ${cleanReason}]`;
  const base = String(existingRemark || '').trim();
  if (!base) return tag.slice(0, 500);
  if (base.toUpperCase().includes(`[${statusTag}:`)) return base.slice(0, 500);
  const combined = `${base} ${tag}`;
  return combined.length <= 500 ? combined : `${base.slice(0, Math.max(0, 499 - tag.length))} ${tag}`;
}

export function isValveSerialLinkedDownstream(
  serial: Partial<
    Pick<
      ValveSerialRecord,
      | 'serialNo'
      | 'soNo'
      | 'prcNo'
      | 'packingNo'
      | 'dcNo'
      | 'invoiceNo'
      | 'mtcNo'
      | 'hydroResult'
      | 'ndtStatus'
      | 'finalResult'
    >
  >,
  soNo: string,
  activePrcRemarks: string[] = []
): string | null {
  const norm = (v?: string | null) => String(v || '').trim().toUpperCase();
  const serialNo = norm(serial?.serialNo);
  const cleanSo = norm(soNo || serial?.soNo);
  if (norm(serial?.invoiceNo)) return `Linked to Invoice ${serial.invoiceNo}`;
  if (norm(serial?.dcNo)) return `Linked to Delivery Challan ${serial.dcNo}`;
  if (norm(serial?.packingNo)) return `Linked to Packing ${serial.packingNo}`;
  if (norm(serial?.mtcNo)) return `Linked to MTC ${serial.mtcNo}`;
  const hydro = norm(serial?.hydroResult);
  if (hydro && hydro !== 'PENDING') return `Hydro test already recorded (${hydro})`;
  const finalRes = norm(serial?.finalResult);
  if (finalRes && finalRes !== 'PENDING') return `Final QC already recorded (${finalRes})`;
  const ndt = norm(serial?.ndtStatus);
  if (ndt && ndt !== 'PENDING' && ndt !== 'VOID' && ndt !== 'CANCELLED') {
    return `NDT status already recorded (${ndt})`;
  }
  const prcNo = norm(serial?.prcNo);
  if (prcNo && prcNo !== cleanSo && prcNo !== 'PENDING_PRC') {
    return `Linked to PRC ${serial.prcNo}`;
  }
  if (serialNo && activePrcRemarks.some((r) => norm(r).includes(serialNo))) {
    return `Referenced in active PRC`;
  }
  return null;
}

export interface SoSerialDeltaLineInput {
  itemName: string;
  materialGrade?: string;
  qty: number;
  serialMode?: string;
  customSerials?: string;
}

export interface SoSerialAutoLineDelta {
  lineIndex: number;
  soLineKey: string;
  itemName: string;
  materialGrade: string;
  existingActiveCount: number;
  deltaQty: number;
}

export interface SoSerialCustomCreate {
  lineIndex: number;
  soLineKey: string;
  itemName: string;
  materialGrade: string;
  serialNo: string;
}

export interface SoSerialVoidAction {
  id: string;
  serialNo: string;
  soLineKey: string;
  nextRemark: string;
  statusTag: 'VOID' | 'CANCELLED';
}

export interface SoSerialDeltaPlan {
  additionalAutoQty: number;
  autoLineDeltas: SoSerialAutoLineDelta[];
  customToCreate: SoSerialCustomCreate[];
  serialsToVoid: SoSerialVoidAction[];
  blockedSerials: Array<{ serialNo: string; reason: string }>;
  keptActiveSerials: string[];
  primaryMode: ValveSerialMode;
}

function compareSerialOrderDesc(a: ValveSerialRecord, b: ValveSerialRecord): number {
  const pa = parseValveSerialFormat(a.serialNo);
  const pb = parseValveSerialFormat(b.serialNo);
  if (pa && pb && pa.prefix === pb.prefix) return pb.seq - pa.seq;
  return String(b.serialNo || '').localeCompare(String(a.serialNo || ''));
}

export function planExistingSoSerialDelta(params: {
  soNo: string;
  lines: SoSerialDeltaLineInput[];
  existingSerials: ValveSerialRecord[];
  isCancellingOrReversing?: boolean;
  statusTag?: 'VOID' | 'CANCELLED';
  reason?: string;
  activePrcRemarks?: string[];
}): SoSerialDeltaPlan {
  const cleanSo = String(params.soNo || '').trim().toUpperCase();
  const statusTag: 'VOID' | 'CANCELLED' = params.statusTag || 'VOID';
  const reason = String(
    params.reason || (params.isCancellingOrReversing ? `SO ${cleanSo} ${statusTag}` : `SO ${cleanSo} qty reduced`)
  ).trim();
  const prcRemarks = params.activePrcRemarks || [];

  const forThisSoActive = params.existingSerials.filter(
    (s) => String(s.soNo || '').trim().toUpperCase() === cleanSo && !isValveSerialVoided(s)
  );

  if (params.isCancellingOrReversing) {
    const serialsToVoid: SoSerialVoidAction[] = [];
    const blockedSerials: Array<{ serialNo: string; reason: string }> = [];
    const keptActiveSerials: string[] = [];
    for (const s of forThisSoActive) {
      const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
      if (linkReason) {
        blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
        keptActiveSerials.push(s.serialNo);
      } else {
        serialsToVoid.push({
          id: s.id,
          serialNo: s.serialNo,
          soLineKey: s.soLineKey || '',
          nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
          statusTag,
        });
      }
    }
    return {
      additionalAutoQty: 0,
      autoLineDeltas: [],
      customToCreate: [],
      serialsToVoid,
      blockedSerials,
      keptActiveSerials,
      primaryMode: 'NONE',
    };
  }

  const autoLineDeltas: SoSerialAutoLineDelta[] = [];
  const customToCreate: SoSerialCustomCreate[] = [];
  const serialsToVoid: SoSerialVoidAction[] = [];
  const blockedSerials: Array<{ serialNo: string; reason: string }> = [];
  const keptActiveSerials: string[] = [];
  const usedActiveIds = new Set<string>();
  let additionalAutoQty = 0;
  let primaryMode: ValveSerialMode = 'NONE';

  params.lines.forEach((ln, idx) => {
    const mode = normalizeSerialMode(ln.serialMode);
    const lineQty = Math.ceil(Math.max(0, Number(ln.qty) || 0));
    const soLineKey = makeSoLineKey(params.soNo, idx);
    const lineActive = forThisSoActive.filter(
      (s) =>
        !usedActiveIds.has(s.id) &&
        String(s.soLineKey || '').trim().toUpperCase() === soLineKey.toUpperCase()
    );
    lineActive.forEach((s) => usedActiveIds.add(s.id));

    if (mode === 'AUTO') {
      if (lineQty > 0 || lineActive.length > 0) primaryMode = 'AUTO';
      const autoActive = lineActive.filter((s) => normalizeSerialMode(s.serialMode) === 'AUTO' || !s.serialMode);
      const nonAutoActive = lineActive.filter((s) => !autoActive.includes(s));
      nonAutoActive.forEach((s) => {
        const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
        if (linkReason) {
          blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
          keptActiveSerials.push(s.serialNo);
        } else {
          serialsToVoid.push({
            id: s.id,
            serialNo: s.serialNo,
            soLineKey,
            nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
            statusTag,
          });
        }
      });

      if (lineQty > autoActive.length) {
        const deltaQty = lineQty - autoActive.length;
        additionalAutoQty += deltaQty;
        autoLineDeltas.push({
          lineIndex: idx,
          soLineKey,
          itemName: ln.itemName,
          materialGrade: ln.materialGrade || '',
          existingActiveCount: autoActive.length,
          deltaQty,
        });
        autoActive.forEach((s) => keptActiveSerials.push(s.serialNo));
      } else if (lineQty < autoActive.length) {
        const dropCount = autoActive.length - lineQty;
        const sortedDesc = [...autoActive].sort(compareSerialOrderDesc);
        let dropped = 0;
        for (const s of sortedDesc) {
          if (dropped < dropCount) {
            const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
            if (linkReason) {
              blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
              keptActiveSerials.push(s.serialNo);
            } else {
              serialsToVoid.push({
                id: s.id,
                serialNo: s.serialNo,
                soLineKey,
                nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
                statusTag,
              });
              dropped += 1;
            }
          } else {
            keptActiveSerials.push(s.serialNo);
          }
        }
      } else {
        autoActive.forEach((s) => keptActiveSerials.push(s.serialNo));
      }
    } else if (mode === 'CUSTOM') {
      if (primaryMode === 'NONE') primaryMode = 'CUSTOM';
      const desired = parseSerialListText(ln.customSerials);
      const desiredSet = new Set(desired);
      const activeBySn = new Map(
        lineActive.map((s) => [String(s.serialNo || '').trim().toUpperCase(), s])
      );
      desired.forEach((sn) => {
        if (activeBySn.has(sn)) {
          keptActiveSerials.push(sn);
        } else {
          customToCreate.push({
            lineIndex: idx,
            soLineKey,
            itemName: ln.itemName,
            materialGrade: ln.materialGrade || '',
            serialNo: sn,
          });
        }
      });
      lineActive.forEach((s) => {
        const sn = String(s.serialNo || '').trim().toUpperCase();
        if (!desiredSet.has(sn)) {
          const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
          if (linkReason) {
            blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
            keptActiveSerials.push(s.serialNo);
          } else {
            serialsToVoid.push({
              id: s.id,
              serialNo: s.serialNo,
              soLineKey,
              nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
              statusTag,
            });
          }
        }
      });
    } else {
      lineActive.forEach((s) => {
        const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
        if (linkReason) {
          blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
          keptActiveSerials.push(s.serialNo);
        } else {
          serialsToVoid.push({
            id: s.id,
            serialNo: s.serialNo,
            soLineKey,
            nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
            statusTag,
          });
        }
      });
    }
  });

  // Any active serials belonging to removed SO lines (lineIndex beyond params.lines.length)
  forThisSoActive
    .filter((s) => !usedActiveIds.has(s.id))
    .forEach((s) => {
      const linkReason = isValveSerialLinkedDownstream(s, cleanSo, prcRemarks);
      if (linkReason) {
        blockedSerials.push({ serialNo: s.serialNo, reason: linkReason });
        keptActiveSerials.push(s.serialNo);
      } else {
        serialsToVoid.push({
          id: s.id,
          serialNo: s.serialNo,
          soLineKey: s.soLineKey || '',
          nextRemark: markValveSerialVoidRemark(s.remark, reason, statusTag),
          statusTag,
        });
      }
    });

  return {
    additionalAutoQty,
    autoLineDeltas,
    customToCreate,
    serialsToVoid,
    blockedSerials,
    keptActiveSerials,
    primaryMode,
  };
}

