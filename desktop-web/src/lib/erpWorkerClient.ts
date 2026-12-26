import { buildCsvAsync, filterProjectedRows } from './hyperScaleEngine';
import { scanErpHealth, type DiagnosticsInput } from './erpDiagnostics';
import {
  generateReport,
  type GeneratedReportResult,
  type ReportDataset,
  type ReportFilterState,
} from './reportEngine';
import { sharedWebObservability } from './observability';
import type { DiagnosticIssue } from '../types/erp';
import type { WorkerOutboundMessage } from '../workers/erpSearchWorker';

let sharedWorker: Worker | null = null;
let workerDisabled = false;
let nextReqId = 1;
const pending = new Map<
  number,
  { resolve: (val: unknown) => void; reject: (err: Error) => void }
>();

function getWorker(): Worker | null {
  if (workerDisabled || typeof Worker === 'undefined') return null;
  if (sharedWorker) return sharedWorker;
  try {
    sharedWorker = new Worker(new URL('../workers/erpSearchWorker.ts', import.meta.url), {
      type: 'module',
    });
    sharedWorker.onmessage = (event: MessageEvent<WorkerOutboundMessage>) => {
      const msg = event.data;
      const entry = pending.get(msg.reqId);
      if (!entry) return;
      pending.delete(msg.reqId);
      if (msg.type === 'FILTER_RESULT') {
        entry.resolve(msg.matchedIndices);
      } else if (msg.type === 'CSV_RESULT') {
        entry.resolve(msg.csv);
      } else if (msg.type === 'HEALTH_RESULT') {
        entry.resolve(msg.issues);
      } else if (msg.type === 'REPORT_RESULT') {
        entry.resolve(msg.result);
      } else {
        entry.reject(new Error(msg.message));
      }
    };
    sharedWorker.onerror = () => {
      workerDisabled = true;
      for (const [, p] of pending.entries()) {
        p.reject(new Error('Worker unavailable'));
      }
      pending.clear();
      sharedWorker?.terminate();
      sharedWorker = null;
    };
    return sharedWorker;
  } catch {
    workerDisabled = true;
    return null;
  }
}

export async function filterProjectedRowsInWorker(
  projectedRows: Array<{ id: string; searchBlob: string; colValues: Record<string, string> }>,
  globalQuery: string,
  colFilters: Record<string, string>
): Promise<number[]> {
  const startedAt = Date.now();
  if (projectedRows.length < 180) {
    const out = filterProjectedRows(projectedRows, globalQuery, colFilters);
    sharedWebObservability.recordOperation('worker:filter_rows', Date.now() - startedAt, true);
    return out;
  }
  const w = getWorker();
  if (!w) {
    await new Promise((r) => setTimeout(r, 0));
    const out = filterProjectedRows(projectedRows, globalQuery, colFilters);
    sharedWebObservability.recordOperation('worker:filter_rows', Date.now() - startedAt, true);
    return out;
  }
  const reqId = nextReqId++;
  return new Promise<number[]>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => {
        sharedWebObservability.recordOperation('worker:filter_rows', Date.now() - startedAt, true);
        resolve(val as number[]);
      },
      reject: () => {
        const out = filterProjectedRows(projectedRows, globalQuery, colFilters);
        sharedWebObservability.recordOperation('worker:filter_rows', Date.now() - startedAt, false, 'worker fallback');
        resolve(out);
      },
    });
    try {
      w.postMessage({
        type: 'FILTER_ROWS',
        reqId,
        projectedRows,
        globalQuery,
        colFilters,
      });
    } catch {
      pending.delete(reqId);
      const out = filterProjectedRows(projectedRows, globalQuery, colFilters);
      sharedWebObservability.recordOperation('worker:filter_rows', Date.now() - startedAt, false, 'postMessage fallback');
      resolve(out);
    }
  });
}

export async function buildCsvInWorker(
  headers: string[],
  rows: Array<Array<string | number>>
): Promise<string> {
  const startedAt = Date.now();
  if (rows.length < 250) {
    const csv = await buildCsvAsync(headers, rows);
    sharedWebObservability.recordOperation('worker:build_csv', Date.now() - startedAt, true);
    return csv;
  }
  const w = getWorker();
  if (!w) {
    const csv = await buildCsvAsync(headers, rows);
    sharedWebObservability.recordOperation('worker:build_csv', Date.now() - startedAt, true);
    return csv;
  }
  const reqId = nextReqId++;
  return new Promise<string>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => {
        sharedWebObservability.recordOperation('worker:build_csv', Date.now() - startedAt, true);
        resolve(val as string);
      },
      reject: () => {
        void buildCsvAsync(headers, rows).then((csv) => {
          sharedWebObservability.recordOperation('worker:build_csv', Date.now() - startedAt, false, 'worker fallback');
          resolve(csv);
        });
      },
    });
    try {
      w.postMessage({
        type: 'BUILD_CSV',
        reqId,
        headers,
        rows,
      });
    } catch {
      pending.delete(reqId);
      void buildCsvAsync(headers, rows).then((csv) => {
        sharedWebObservability.recordOperation('worker:build_csv', Date.now() - startedAt, false, 'postMessage fallback');
        resolve(csv);
      });
    }
  });
}

export async function scanErpHealthInWorker(input: DiagnosticsInput): Promise<DiagnosticIssue[]> {
  const startedAt = Date.now();
  const totalDocs =
    input.items.length +
    input.purchaseDocs.length +
    input.storeTxns.length +
    input.prcOrders.length +
    (input.salesDocs?.length || 0);
  if (totalDocs < 200) {
    const issues = scanErpHealth(input);
    sharedWebObservability.recordOperation('worker:scan_health', Date.now() - startedAt, true);
    return issues;
  }
  const w = getWorker();
  if (!w) {
    const issues = scanErpHealth(input);
    sharedWebObservability.recordOperation('worker:scan_health', Date.now() - startedAt, true);
    return issues;
  }
  const reqId = nextReqId++;
  return new Promise<DiagnosticIssue[]>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => {
        sharedWebObservability.recordOperation('worker:scan_health', Date.now() - startedAt, true);
        resolve(val as DiagnosticIssue[]);
      },
      reject: () => {
        const issues = scanErpHealth(input);
        sharedWebObservability.recordOperation('worker:scan_health', Date.now() - startedAt, false, 'worker fallback');
        resolve(issues);
      },
    });
    try {
      w.postMessage({ type: 'SCAN_HEALTH', reqId, input });
    } catch {
      pending.delete(reqId);
      const issues = scanErpHealth(input);
      sharedWebObservability.recordOperation('worker:scan_health', Date.now() - startedAt, false, 'postMessage fallback');
      resolve(issues);
    }
  });
}

export async function generateReportInWorker(
  reportKey: string,
  dataset: ReportDataset,
  filters: ReportFilterState
): Promise<GeneratedReportResult> {
  const startedAt = Date.now();
  const totalDocs =
    dataset.items.length +
    dataset.purchaseDocs.length +
    dataset.storeTxns.length +
    dataset.prcs.length +
    dataset.salesDocs.length +
    dataset.dispatches.length +
    (dataset.financeVouchers?.length || 0);
  if (totalDocs < 250) {
    const res = generateReport(reportKey, dataset, filters);
    sharedWebObservability.recordOperation('worker:generate_report', Date.now() - startedAt, true);
    return res;
  }
  const w = getWorker();
  if (!w) {
    const res = generateReport(reportKey, dataset, filters);
    sharedWebObservability.recordOperation('worker:generate_report', Date.now() - startedAt, true);
    return res;
  }
  const reqId = nextReqId++;
  return new Promise<GeneratedReportResult>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => {
        sharedWebObservability.recordOperation('worker:generate_report', Date.now() - startedAt, true);
        resolve(val as GeneratedReportResult);
      },
      reject: () => {
        const res = generateReport(reportKey, dataset, filters);
        sharedWebObservability.recordOperation('worker:generate_report', Date.now() - startedAt, false, 'worker fallback');
        resolve(res);
      },
    });
    try {
      w.postMessage({ type: 'GENERATE_REPORT', reqId, reportKey, dataset, filters });
    } catch {
      pending.delete(reqId);
      const res = generateReport(reportKey, dataset, filters);
      sharedWebObservability.recordOperation('worker:generate_report', Date.now() - startedAt, false, 'postMessage fallback');
      resolve(res);
    }
  });
}

export function disposeSearchWorker(): void {
  for (const [, p] of pending.entries()) {
    p.reject(new Error('Worker disposed'));
  }
  pending.clear();
  if (sharedWorker) {
    sharedWorker.terminate();
    sharedWorker = null;
  }
}
