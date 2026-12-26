import { buildCsvAsync, filterProjectedRows } from '../lib/hyperScaleEngine';
import { scanErpHealth, type DiagnosticsInput } from '../lib/erpDiagnostics';
import {
  generateReport,
  type GeneratedReportResult,
  type ReportDataset,
  type ReportFilterState,
} from '../lib/reportEngine';
import type { DiagnosticIssue } from '../types/erp';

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
    }
  | {
      type: 'SCAN_HEALTH';
      reqId: number;
      input: DiagnosticsInput;
    }
  | {
      type: 'GENERATE_REPORT';
      reqId: number;
      reportKey: string;
      dataset: ReportDataset;
      filters: ReportFilterState;
    };

export type WorkerOutboundMessage =
  | { type: 'FILTER_RESULT'; reqId: number; matchedIndices: number[] }
  | { type: 'CSV_RESULT'; reqId: number; csv: string }
  | { type: 'HEALTH_RESULT'; reqId: number; issues: DiagnosticIssue[] }
  | { type: 'REPORT_RESULT'; reqId: number; result: GeneratedReportResult }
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
      return;
    }
    if (msg.type === 'SCAN_HEALTH') {
      const issues = scanErpHealth(msg.input);
      (self as unknown as { postMessage: (m: WorkerOutboundMessage) => void }).postMessage({
        type: 'HEALTH_RESULT',
        reqId: msg.reqId,
        issues,
      });
      return;
    }
    if (msg.type === 'GENERATE_REPORT') {
      const result = generateReport(msg.reportKey, msg.dataset, msg.filters);
      (self as unknown as { postMessage: (m: WorkerOutboundMessage) => void }).postMessage({
        type: 'REPORT_RESULT',
        reqId: msg.reqId,
        result,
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
