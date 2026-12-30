import { buildCsvInWorker } from './erpWorkerClient';

export function escapeCsvCell(val: string | number | boolean | null | undefined): string {
  const raw = val === null || val === undefined ? '' : String(val);
  const isNumeric = typeof val === 'number' || /^-?\d+(\.\d+)?$/.test(raw.trim());
  const str = !isNumeric && /^[=+\-@\t\r]/.test(raw) ? `'${raw}` : raw;
  if (/[",\n\r]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function exportToCsv(filename: string, headers: string[], rows: Array<Array<string | number | boolean | null | undefined>>): void {
  if (rows.length > 400) {
    void exportToCsvAsync(filename, headers, rows);
    return;
  }
  const lines = [headers.map(escapeCsvCell).join(','), ...rows.map((r) => r.map(escapeCsvCell).join(','))];
  triggerCsvDownload(filename, lines.join('\r\n'));
}

export async function exportToCsvAsync(
  filename: string,
  headers: string[],
  rows: Array<Array<string | number | boolean | null | undefined>>
): Promise<void> {
  const safeRows: Array<Array<string | number>> = rows.map((row) =>
    row.map((cell) => {
      if (cell === null || cell === undefined) return '';
      if (typeof cell === 'number') return cell;
      if (typeof cell === 'boolean') return cell ? 'YES' : 'NO';
      return String(cell);
    })
  );
  const csvBody = await buildCsvInWorker(headers, safeRows);
  triggerCsvDownload(filename, csvBody);
}

function triggerCsvDownload(filename: string, csvBody: string): void {
  const blob = new Blob(['\uFEFF' + csvBody], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename.endsWith('.csv') ? filename : `${filename}.csv`;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}

export function todayIsoDate(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function nowDisplayTime(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(d.getDate())}-${pad(d.getMonth() + 1)}-${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function slugId(prefix: string): string {
  const rand = Math.random().toString(36).slice(2, 8);
  return `${prefix}_${Date.now().toString(36)}_${rand}`.replace(/[^a-zA-Z0-9_-]/g, '');
}
