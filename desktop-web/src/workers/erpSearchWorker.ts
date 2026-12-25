import { buildCsvAsync, filterProjectedRows } from '../lib/hyperScaleEngine';

export type WorkerInboundMessage =
  | {
      type: 'FILTER_ROWS';
      reqId: number;
      projectedRows: Array<{ id: string; searchBlob: string; colValues: Record<string, string> }>;
      globalQuery: string;
      colFilters: Record<string, string>;
    }
  | {
      type: 'BUILD_CSV';
      reqId: number;
      headers: string[];
      rows: Array<Array<string | number>>;
    };

export type WorkerOutboundMessage =
  | { type: 'FILTER_RESULT'; reqId: number; matchedIndices: number[] }
  | { type: 'CSV_RESULT'; reqId: number; csv: string }
  | { type: 'ERROR'; reqId: number; message: string };

self.onmessage = async (event: MessageEvent<WorkerInboundMessage>) => {
  const msg = event.data;
  try {
    if (msg.type === 'FILTER_ROWS') {
      const matchedIndices = filterProjectedRows(msg.projectedRows, msg.globalQuery, msg.colFilters);
      (self as unknown as { postMessage: (m: WorkerOutboundMessage) => void }).postMessage({
        type: 'FILTER_RESULT',
        reqId: msg.reqId,
        matchedIndices,
      });
      return;
    }
    if (msg.type === 'BUILD_CSV') {
      const csv = await buildCsvAsync(msg.headers, msg.rows);
      (self as unknown as { postMessage: (m: WorkerOutboundMessage) => void }).postMessage({
        type: 'CSV_RESULT',
        reqId: msg.reqId,
        csv,
      });
    }
  } catch (err) {
    (self as unknown as { postMessage: (m: WorkerOutboundMessage) => void }).postMessage({
      type: 'ERROR',
      reqId: msg.reqId,
      message: err instanceof Error ? err.message : 'Worker processing failed',
    });
  }
};
