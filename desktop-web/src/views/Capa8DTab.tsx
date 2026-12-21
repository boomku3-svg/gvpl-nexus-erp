import React, { useMemo, useState } from 'react';
import { AlertTriangle, Edit2, Plus, Printer, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DriveAttachmentControl, DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import { FIRESTORE_COLLECTIONS, type CapaRecord } from '../types/erp';
import { formatDmy } from '../lib/enterpriseEngines';
import { printCapa8DWeb } from '../lib/thermalLabelsAndMtcPrint';
import { buildQualityRbacCapabilities, validateCapaRecord } from '../lib/qualityValidation';
import { InlineFormError, Modal } from '../components/UiPrimitives';

export const Capa8DTab: React.FC = () => {
  const { capaRecords, allCapaRecords, companyInfo, financialYear, canWriteModule, canModifyModule, canDeleteModule, isAdmin, saveRecord, deleteRecord, notify } = useErp();
  const rbac = useMemo(
    () =>
      buildQualityRbacCapabilities({
        isAdmin,
        canWrite: canWriteModule('Quality & NDT'),
        canModify: canModifyModule('Quality & NDT'),
        canDelete: canDeleteModule('Quality & NDT'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );
  const [search, setSearch] = useState('');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<CapaRecord | null>(null);
  const [formErr, setFormErr] = useState<string | null>(null);

  const [recordType, setRecordType] = useState<CapaRecord['recordType']>('COMPLAINT');
  const [customerName, setCustomerName] = useState('');
  const [productName, setProductName] = useState('');
  const [valveSerialNo, setValveSerialNo] = useState('');
  const [prcNo, setPrcNo] = useState('');
  const [heatNo, setHeatNo] = useState('');
  const [returnQty, setReturnQty] = useState('1');
  const [defectCategory, setDefectCategory] = useState('Seat Leakage');
  const [severity, setSeverity] = useState<CapaRecord['severity']>('MAJOR');
  const [status, setStatus] = useState<CapaRecord['status']>('OPEN');
  const [containmentAction, setContainmentAction] = useState('');
  const [rootCause5Why, setRootCause5Why] = useState('');
  const [correctiveAction, setCorrectiveAction] = useState('');
  const [preventiveAction, setPreventiveAction] = useState('');
  const [ownerName, setOwnerName] = useState('QA Head');
  const [targetDate, setTargetDate] = useState(formatDmy(new Date()));
  const [photoProofDataUrl, setPhotoProofDataUrl] = useState('');

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      capaRecords.filter(
        (c) =>
          !q ||
          c.capaNo.toLowerCase().includes(q) ||
          c.customerName.toLowerCase().includes(q) ||
          c.valveSerialNo.toLowerCase().includes(q) ||
          c.prcNo.toLowerCase().includes(q) ||
          c.defectCategory.toLowerCase().includes(q)
      ),
    [capaRecords, q]
  );

  const openModal = (rec: CapaRecord | null) => {
    setFormErr(null);
    setEditing(rec);
    setRecordType(rec?.recordType || 'COMPLAINT');
    setCustomerName(rec?.customerName || '');
    setProductName(rec?.productName || '');
    setValveSerialNo(rec?.valveSerialNo || '');
    setPrcNo(rec?.prcNo || '');
    setHeatNo(rec?.heatNo || '');
    setReturnQty(String(rec?.returnQty ?? 1));
    setDefectCategory(rec?.defectCategory || 'Seat Leakage');
    setSeverity(rec?.severity || 'MAJOR');
    setStatus(rec?.status || 'OPEN');
    setContainmentAction(rec?.containmentAction || '');
    setRootCause5Why(rec?.rootCause5Why || '');
    setCorrectiveAction(rec?.correctiveAction || '');
    setPreventiveAction(rec?.preventiveAction || '');
    setOwnerName(rec?.ownerName || 'QA Head');
    setTargetDate(rec?.targetDate || formatDmy(new Date()));
    setPhotoProofDataUrl(rec?.photoProofDataUrl || '');
    setOpen(true);
  };

  const handleSave = async () => {
    if (editing && !rbac.canModifyQuality) {
      setFormErr('Permission denied: Quality & NDT Modify permission required.');
      return;
    }
    if (!editing && !rbac.canWriteQuality) {
      setFormErr('Permission denied: Quality & NDT Write permission required.');
      return;
    }
    const today = formatDmy(new Date());
    const capaNo = editing?.capaNo || `CAPA/${financialYear}/${String(allCapaRecords.length + 1).padStart(3, '0')}`;
    const qtyNum = Number(returnQty);
    const check = validateCapaRecord({
      capaNo,
      customerName,
      productName,
      complaintDate: editing?.complaintDate || today,
      returnQty: Number.isFinite(qtyNum) ? qtyNum : -1,
      status,
      rootCause5Why,
      correctiveAction,
      existingCapas: allCapaRecords,
      editingId: editing?.id,
    });
    if (!check.valid) {
      setFormErr(check.errors[0]);
      notify(check.errors[0], 'error');
      return;
    }
    setFormErr(null);
    await saveRecord(
      FIRESTORE_COLLECTIONS.CAPA_RECORDS,
      editing?.id || null,
      {
        capaNo,
        recordType,
        complaintDate: editing?.complaintDate || today,
        customerName: customerName.trim(),
        valveSerialNo: valveSerialNo.trim().toUpperCase(),
        prcNo: prcNo.trim().toUpperCase(),
        heatNo: heatNo.trim().toUpperCase(),
        productName: productName.trim(),
        returnQty: Math.max(0, Number(returnQty) || 0),
        defectCategory: defectCategory.trim(),
        severity,
        containmentAction: containmentAction.trim(),
        rootCause5Why: rootCause5Why.trim(),
        correctiveAction: correctiveAction.trim(),
        preventiveAction: preventiveAction.trim(),
        ownerName: ownerName.trim(),
        targetDate: targetDate.trim(),
        closedDate: status === 'CLOSED' ? editing?.closedDate || today : '',
        status,
        photoProofDataUrl,
        remark: '',
      },
      'Quality & NDT',
      capaNo
    );
    setOpen(false);
    notify(`Saved CAPA 8D ${capaNo} (${status}).`, 'success');
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl border border-rose-200 bg-rose-50/50 dark:bg-rose-950/20 dark:border-rose-800">
        <div>
          <h2 className="text-sm font-bold text-rose-900 dark:text-rose-200 flex items-center gap-1.5">
            <AlertTriangle className="w-4 h-4" /> Customer Complaints, Sales Returns (RMA) & ISO/API 8D CAPA
          </h2>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Open: <b>{capaRecords.filter((c) => c.status !== 'CLOSED').length}</b> | Closed: <b>{capaRecords.filter((c) => c.status === 'CLOSED').length}</b> — Traceable by Valve Serial, PRC & Heat No.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search CAPA no, customer, serial..."
            className="px-3 py-1.5 text-xs rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 w-56"
          />
          {rbac.canWriteQuality && (
            <button
              type="button"
              onClick={() => openModal(null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-rose-600 text-white text-xs font-semibold hover:bg-rose-700"
            >
              <Plus className="w-3.5 h-3.5" /> New 8D CAPA
            </button>
          )}
        </div>
      </div>

      <div className="overflow-x-auto bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800">
        <table className="w-full text-xs">
          <thead className="bg-slate-50 dark:bg-slate-800/60">
            <tr>
              <th className="p-2.5 text-left">CAPA No / Type</th>
              <th className="p-2.5 text-left">Customer & Product</th>
              <th className="p-2.5 text-left">Serial / PRC / Heat</th>
              <th className="p-2.5 text-left">Defect & Severity</th>
              <th className="p-2.5 text-left">5-Why / Proof</th>
              <th className="p-2.5 text-center">Status</th>
              <th className="p-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
            {filtered.map((c) => (
              <tr key={c.id}>
                <td className="p-2.5 font-bold">
                  {c.capaNo}
                  <div className="text-[10px] text-slate-500">{c.recordType} | {c.complaintDate}</div>
                </td>
                <td className="p-2.5">
                  <b>{c.customerName}</b>
                  <div className="text-[11px] text-slate-500">{c.productName} (Qty {c.returnQty})</div>
                </td>
                <td className="p-2.5 font-mono text-[11px]">
                  {c.valveSerialNo || '-'}<div className="text-[10px] text-slate-500">PRC: {c.prcNo || '-'} | Heat: {c.heatNo || '-'}</div>
                </td>
                <td className="p-2.5">
                  {c.defectCategory}
                  <div>
                    <span className={`px-1.5 py-0.5 rounded text-[10px] font-bold ${c.severity === 'CRITICAL' ? 'bg-rose-100 text-rose-700' : 'bg-amber-100 text-amber-700'}`}>
                      {c.severity}
                    </span>
                  </div>
                </td>
                <td className="p-2.5 max-w-[220px]">
                  <div className="truncate">{c.rootCause5Why || '-'}</div>
                  <div className="mt-0.5">
                    <DriveRowAttachmentChip value={c.photoProofDataUrl} />
                  </div>
                </td>
                <td className="p-2.5 text-center">
                  <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${c.status === 'CLOSED' ? 'bg-emerald-100 text-emerald-700' : 'bg-blue-100 text-blue-700'}`}>
                    {c.status}
                  </span>
                </td>
                <td className="p-2.5 text-right whitespace-nowrap space-x-1">
                  <button type="button" onClick={() => printCapa8DWeb(companyInfo, c)} title="Print Official 8D CAPA PDF" className="px-2 py-1 rounded bg-slate-100 text-slate-700 font-semibold hover:bg-slate-200">
                    <Printer className="w-3.5 h-3.5 inline mr-1" />8D PDF
                  </button>
                  {rbac.canModifyQuality && (
                    <button type="button" onClick={() => openModal(c)} className="p-1.5 rounded bg-amber-50 text-amber-700"><Edit2 className="w-3.5 h-3.5 inline" /></button>
                  )}
                  {rbac.canDeleteQuality && (
                    <button type="button" onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.CAPA_RECORDS, c.id, 'Quality & NDT', c.capaNo)} className="p-1.5 rounded bg-rose-50 text-rose-600"><Trash2 className="w-3.5 h-3.5 inline" /></button>
                  )}
                </td>
              </tr>
            ))}
            {filtered.length === 0 && (
              <tr><td colSpan={7} className="p-8 text-center text-slate-400">No Complaints, RMAs, or 8D CAPA records logged yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>

      <Modal open={open} onClose={() => setOpen(false)} title={editing ? `Update ${editing.capaNo}` : 'Log Complaint / RMA / 8D CAPA'} maxWidthClass="max-w-2xl">
        <div className="space-y-3 text-xs">
          <InlineFormError message={formErr} />
          <div className="grid grid-cols-3 gap-2">
            <div>
              <label className="font-semibold">Record Type</label>
              <select value={recordType} onChange={(e) => setRecordType(e.target.value as CapaRecord['recordType'])} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="COMPLAINT">COMPLAINT</option>
                <option value="RMA_RETURN">RMA RETURN</option>
                <option value="INTERNAL_NCR">INTERNAL NCR</option>
              </select>
            </div>
            <div>
              <label className="font-semibold">Severity</label>
              <select value={severity} onChange={(e) => setSeverity(e.target.value as CapaRecord['severity'])} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="CRITICAL">CRITICAL</option>
                <option value="MAJOR">MAJOR</option>
                <option value="MINOR">MINOR</option>
              </select>
            </div>
            <div>
              <label className="font-semibold">Status</label>
              <select value={status} onChange={(e) => setStatus(e.target.value as CapaRecord['status'])} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900">
                <option value="OPEN">OPEN</option>
                <option value="INVESTIGATING">INVESTIGATING</option>
                <option value="VERIFIED">VERIFIED</option>
                <option value="CLOSED">CLOSED</option>
              </select>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">Customer Name *</label><input value={customerName} onChange={(e) => setCustomerName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Valve / Product Name *</label><input value={productName} onChange={(e) => setProductName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-4 gap-2">
            <div><label className="font-semibold">Valve Serial No</label><input value={valveSerialNo} onChange={(e) => setValveSerialNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">PRC No</label><input value={prcNo} onChange={(e) => setPrcNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Heat No</label><input value={heatNo} onChange={(e) => setHeatNo(e.target.value.toUpperCase())} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Return Qty</label><input type="number" value={returnQty} onChange={(e) => setReturnQty(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div><label className="font-semibold">Defect Category</label><input value={defectCategory} onChange={(e) => setDefectCategory(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Owner</label><input value={ownerName} onChange={(e) => setOwnerName(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">Target Date</label><input value={targetDate} onChange={(e) => setTargetDate(e.target.value)} className="w-full mt-1 px-2 py-1.5 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="font-semibold">D3: Containment Action</label><textarea rows={2} value={containmentAction} onChange={(e) => setContainmentAction(e.target.value)} className="w-full mt-1 p-2 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">D4: 5-Why Root Cause</label><textarea rows={2} value={rootCause5Why} onChange={(e) => setRootCause5Why(e.target.value)} className="w-full mt-1 p-2 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">D5/D6: Corrective Action</label><textarea rows={2} value={correctiveAction} onChange={(e) => setCorrectiveAction(e.target.value)} className="w-full mt-1 p-2 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
            <div><label className="font-semibold">D7: Preventive Action</label><textarea rows={2} value={preventiveAction} onChange={(e) => setPreventiveAction(e.target.value)} className="w-full mt-1 p-2 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900" /></div>
          </div>
          <DriveAttachmentControl
            value={photoProofDataUrl}
            onChange={setPhotoProofDataUrl}
            categoryPrefix="CAPA_8D"
            refNo={editing?.capaNo || ''}
            label="Defect / 8D Report / Gauge Proof PDF or Photo (5 TB Drive)"
          />
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setOpen(false)} className="px-3 py-1.5 rounded border border-slate-300">Cancel</button>
            <button type="button" onClick={() => void handleSave()} className="px-4 py-1.5 rounded bg-rose-600 text-white font-semibold">Save CAPA 8D</button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
