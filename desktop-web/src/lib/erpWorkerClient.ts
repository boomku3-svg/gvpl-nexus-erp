import { buildCsvAsync, filterProjectedRows } from './hyperScaleEngine';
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
  if (projectedRows.length < 180) {
    return filterProjectedRows(projectedRows, globalQuery, colFilters);
  }
  const w = getWorker();
  if (!w) {
    await new Promise((r) => setTimeout(r, 0));
    return filterProjectedRows(projectedRows, globalQuery, colFilters);
  }
  const reqId = nextReqId++;
  return new Promise<number[]>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => resolve(val as number[]),
      reject: () => resolve(filterProjectedRows(projectedRows, globalQuery, colFilters)),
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
      resolve(filterProjectedRows(projectedRows, globalQuery, colFilters));
    }
  });
}

export async function buildCsvInWorker(
  headers: string[],
  rows: Array<Array<string | number>>
): Promise<string> {
  if (rows.length < 250) {
    return buildCsvAsync(headers, rows);
  }
  const w = getWorker();
  if (!w) {
    return buildCsvAsync(headers, rows);
  }
  const reqId = nextReqId++;
  return new Promise<string>((resolve) => {
    pending.set(reqId, {
      resolve: (val) => resolve(val as string),
      reject: () => {
        void buildCsvAsync(headers, rows).then(resolve);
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
      void buildCsvAsync(headers, rows).then(resolve);
    }
  });
}
