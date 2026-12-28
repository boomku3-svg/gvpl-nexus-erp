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
