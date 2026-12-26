import type { CompanyInfo, QaComplianceRecord, ValveSerialRecord } from '../types/erp';
import {
  TPI_HOLD_POINT_LABELS,
  parseSerialAssemblyMeta,
  parseTpiWitnessMeta,
} from './valveLifecycleEngine';

const esc = (s?: string | number | null) =>
  String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

function openLifecyclePopup(title: string, html: string) {
  const win = window.open('', '_blank', 'width=960,height=720');
  if (!win) {
    alert('Popup blocked by browser. Please allow popups to print.');
    return;
  }
  win.document.open();
  win.document.write(html);
  win.document.title = title;
  win.document.close();
  setTimeout(() => {
    win.focus();
    win.print();
  }, 350);
}

export function printInspectionCallLetterWeb(
  company: CompanyInfo | null,
  tpi: QaComplianceRecord
): void {
  const meta = parseTpiWitnessMeta(tpi.remark);
  const compName = company?.companyName || 'Ghanshyam Valves Pvt. Ltd.';
  const rows = TPI_HOLD_POINT_LABELS.map(
    (label, idx) =>
      `<tr><td style="padding:8px;border:1px solid #cbd5e1;font-weight:600;">${esc(label)}</td><td style="padding:8px;border:1px solid #cbd5e1;font-family:monospace;">${esc(meta.holdPoints[idx] || 'PENDING')}</td></tr>`
  ).join('');

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 14mm; }
    body { font-family: Arial, sans-serif; color: #0f172a; font-size: 10.5pt; line-height: 1.45; }
    .hdr { border-bottom: 2px solid #0f172a; padding-bottom: 10px; margin-bottom: 16px; display: flex; justify-content: space-between; align-items: flex-end; }
    .brand { font-size: 16pt; font-weight: 800; }
    .tag { font-size: 9pt; letter-spacing: 0.08em; text-transform: uppercase; color: #334155; font-weight: 700; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 18px; margin-bottom: 16px; background: #f8fafc; border: 1px solid #e2e8f0; padding: 12px; border-radius: 6px; }
    table { width: 100%; border-collapse: collapse; margin: 12px 0 18px; }
    th { background: #0f172a; color: #fff; text-align: left; padding: 8px; font-size: 9.5pt; }
    .foot { margin-top: 32px; display: flex; justify-content: space-between; font-size: 9.5pt; }
    .sig { border-top: 1px solid #475569; padding-top: 6px; min-width: 200px; text-align: center; }
  </style></head><body>
    <div class="hdr">
      <div><div class="brand">${esc(compName)}</div><div style="font-size:9pt;color:#475569;">${esc(company?.address || 'Rajkot, Gujarat, India')} | GSTIN: ${esc(company?.gstin || '')}</div></div>
      <div class="tag">INSPECTION CALL LETTER</div>
    </div>
    <div class="grid">
      <div><strong>Call Letter No.:</strong> ${esc(meta.callLetterNo || tpi.docNo)}</div>
      <div><strong>Call Date:</strong> ${esc(meta.callDate || tpi.lastDate || '-')}</div>
      <div><strong>Inspection Agency:</strong> ${esc(tpi.agencyName || '-')}</div>
      <div><strong>Customer:</strong> ${esc(tpi.customerName || '-')}</div>
      <div><strong>SO No.:</strong> ${esc(tpi.soNo || '-')}</div>
      <div><strong>PRC No.:</strong> ${esc(tpi.prcNo || '-')}</div>
      <div><strong>Scope / Title:</strong> ${esc(tpi.title)}</div>
      <div><strong>Valve Serials:</strong> ${esc(tpi.valveSerialNo || 'As per PRC lot')}</div>
      <div><strong>IBR Form III-C Signed:</strong> ${meta.ibrForm3cSigned ? 'YES' : 'PENDING'}</div>
      <div><strong>IBR Hard-Punch Verified:</strong> ${meta.ibrHardPunchVerified ? 'YES' : 'PENDING'}</div>
    </div>
    <h3 style="margin:0 0 6px;font-size:11pt;">Witness Hold Points</h3>
    <table><thead><tr><th>Hold Point</th><th>Status</th></tr></thead><tbody>${rows}</tbody></table>
    <div style="font-size:9.5pt;margin-bottom:12px;"><strong>Inspection Release Note (IRN) No.:</strong> ${esc(tpi.releaseNoteNo || 'Pending')} &nbsp;|&nbsp; <strong>Overall Status:</strong> ${esc(tpi.status)}</div>
    <div class="foot">
      <div class="sig">QA / QC Head — ${esc(compName)}</div>
      <div class="sig">TPI / IBR Inspecting Authority</div>
    </div>
  </body></html>`;

  openLifecyclePopup(`Inspection Call Letter ${meta.callLetterNo || tpi.docNo}`, html);
}

export function printSsNameplateWeb(
  company: CompanyInfo | null,
  serials: ValveSerialRecord[],
  monograms: string[] = ['API', 'CE', 'IBR']
): void {
  if (!serials.length) return;
  const compName = (company?.companyName || 'GHANSHYAM VALVES PVT. LTD.').toUpperCase();
  const monoBadges = monograms
    .filter(Boolean)
    .map((m) => `<span class="mono">${esc(m)}</span>`)
    .join('');

  const plates = serials
    .map((s) => {
      const asm = parseSerialAssemblyMeta(s.remark);
      return `<div class="plate">
        <div class="plate-hdr">
          <span>${esc(compName)}</span>
          <span class="monos">${monoBadges}</span>
        </div>
        <div class="grid">
          <div><label>VALVE TYPE</label><span>${esc(s.valveType || s.productName)}</span></div>
          <div><label>SIZE / CLASS</label><span>${esc(s.sizeRating || '-')}</span></div>
          <div><label>BODY MAT / HEAT</label><span>${esc(s.materialGrade || '-')} / ${esc(s.bodyHeatNo || '-')}</span></div>
          <div><label>TRIM / STEM HEAT</label><span>${esc(s.trimHeatNo || '-')} / ${esc(asm.stemHeatNo || '-')}</span></div>
          <div><label>SHELL / SEAT / AIR</label><span>${esc(s.shellTestBar)} / ${esc(s.seatTestBar)} / ${esc(s.airTestBar)} bar</span></div>
          <div><label>SERIAL NO.</label><span class="ser">${esc(s.serialNo)}</span></div>
        </div>
        <div class="plate-ftr">
          <span>MTC: ${esc(s.mtcNo || 'PENDING')}</span>
          <span class="flow">FLOW
            <svg width="64" height="12" viewBox="0 0 64 12" xmlns="http://www.w3.org/2000/svg">
              <line x1="2" y1="6" x2="54" y2="6" stroke="#000" stroke-width="2.2" />
              <polygon points="52,1 62,6 52,11" fill="#000" />
            </svg>
          </span>
        </div>
      </div>`;
    })
    .join('\n');

  const html = `<!DOCTYPE html><html><head><meta charset="UTF-8"/><style>
    @page { size: A4; margin: 10mm; }
    body { font-family: Arial, sans-serif; color: #000; background: #fff; }
    .wrap { display: grid; grid-template-columns: 1fr 1fr; gap: 10mm; }
    .plate { border: 2px solid #000; border-radius: 3mm; padding: 3mm 4mm; page-break-inside: avoid; background: #fff; }
    .plate-hdr { display: flex; justify-content: space-between; align-items: center; border-bottom: 1.5px solid #000; padding-bottom: 1.5mm; margin-bottom: 2mm; font-size: 9pt; font-weight: 800; letter-spacing: 0.04em; }
    .monos { display: flex; gap: 2px; }
    .mono { border: 1px solid #000; padding: 0.5mm 1.5mm; font-size: 6.5pt; font-weight: 800; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 1.8mm 3mm; font-size: 7.5pt; }
    .grid label { display: block; font-size: 5.5pt; font-weight: 700; color: #334155; letter-spacing: 0.05em; }
    .grid span { font-weight: 800; font-family: monospace; font-size: 7.8pt; }
    .grid span.ser { font-size: 9pt; }
    .plate-ftr { margin-top: 2mm; padding-top: 1.5mm; border-top: 1px solid #000; display: flex; justify-content: space-between; align-items: center; font-size: 7pt; font-weight: 700; }
    .flow { display: inline-flex; align-items: center; gap: 4px; font-weight: 800; letter-spacing: 0.08em; }
  </style></head><body><div class="wrap">${plates}</div></body></html>`;

  openLifecyclePopup('GVPL SS Nameplates', html);
}
