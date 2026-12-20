import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Plus, Trash2, Upload } from 'lucide-react';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import { useErp } from '../context/ErpContext';
import { todayIsoDate } from '../lib/csv';
import { roundQty, validateBreakdownWithinLimit, validateSingleQtyWithinCap } from '../lib/erpValidation';
import { resolveWorkbenchForProduct, workbenchParamsToQcRows } from '../lib/itemWorkbench';
import {
  computeNextDueDate,
  emptyQcParameterRow,
  parseQualityDetails,
  QC_CHALLAN_TYPES,
  REJECTION_BELONGS_TO,
  REJECTION_DECISIONS,
  serializeQualityDetails,
  TP_TEST_TYPES,
  type QcParameterRow,
  type QualityDetails,
} from '../lib/qualityHelpers';
import type {
  BomDefinitionRecord,
  ConfigMasterRecord,
  EmployeeRecord,
  ItemRecord,
  OutsourceChallanRecord,
  PartyRecord,
  PrcRecord,
  QcRecord,
  StoreTxnRecord,
} from '../types/erp';

// Helper to compress an uploaded inspection report image under 85KB for Firestore rules
async function compressImageFileToDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('Failed to read image file'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Invalid image file'));
      img.onload = () => {
        const maxDim = 900;
        let { width, height } = img;
        if (width > maxDim || height > maxDim) {
          const ratio = Math.min(maxDim / width, maxDim / height);
          width = Math.round(width * ratio);
          height = Math.round(height * ratio);
        }
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) return reject(new Error('Canvas unavailable'));
        ctx.drawImage(img, 0, 0, width, height);
        let quality = 0.72;
        let out = canvas.toDataURL('image/jpeg', quality);
        while (out.length > 85000 && quality > 0.25) {
          quality -= 0.12;
          out = canvas.toDataURL('image/jpeg', quality);
        }
        resolve(out.length <= 88000 ? out : out.slice(0, 88000));
      };
      img.src = String(reader.result || '');
    };
    reader.readAsDataURL(file);
  });
}

// Reusable dimensional parameter table editor
const ParameterRowsEditor: React.FC<{
  rows: QcParameterRow[];
  onChange: (rows: QcParameterRow[]) => void;
  gaugeOptions: SearchableOption[];
  multiSample?: boolean;
}> = ({ rows, onChange, gaugeOptions, multiSample = false }) => {
  const updateRow = (idx: number, patch: Partial<QcParameterRow>) => {
    onChange(rows.map((r, i) => (i === idx ? { ...r, ...patch } : r)));
  };
  return (
    <div className="space-y-2 border border-[var(--gvpl-border)] rounded-lg p-3 bg-[var(--gvpl-header)]/50">
      <div className="flex items-center justify-between">
        <span className="text-xs font-bold text-[var(--gvpl-text)]">
          Dimensional &amp; Inspection Parameters ({rows.length})
        </span>
        <button
          type="button"
          onClick={() => onChange([...rows, emptyQcParameterRow()])}
          className="inline-flex items-center gap-1 px-2.5 py-1 text-xs font-semibold rounded bg-[var(--gvpl-accent)] text-white"
        >
          <Plus className="w-3.5 h-3.5" /> Add Parameter
        </button>
      </div>
      {rows.length === 0 ? (
        <div className="text-xs text-[var(--gvpl-text-meta)] py-2">
          Click &ldquo;Add Parameter&rdquo; to log bore, OD, length, thread gauge, or pressure checks.
        </div>
      ) : (
        <div className="space-y-2 max-h-64 overflow-y-auto pr-1">
          {rows.map((r, idx) => (
            <div key={idx} className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-2">
              <div className="flex items-center justify-between gap-2">
                <span className="text-[11px] font-bold text-[var(--gvpl-accent)]">Param #{idx + 1}</span>
                <button
                  type="button"
                  onClick={() => onChange(rows.filter((_, i) => i !== idx))}
                  className="p-1 rounded text-rose-600 hover:bg-rose-500/10"
                  title="Remove parameter"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                <Field label="Parameter" value={r.parameter} onChange={(v) => updateRow(idx, { parameter: v })} placeholder="e.g. Bore ID / Thread" />
                <Field label="Spec / Drawing" value={r.specification} onChange={(v) => updateRow(idx, { specification: v })} placeholder="e.g. 25.00 +/-0.05" />
                <SearchableSelect
                  label="Gauge / Instrument"
                  value={r.instrument}
                  options={gaugeOptions}
                  onChange={(v) => updateRow(idx, { instrument: v })}
                  placeholder="Select gauge..."
                  allowCustom
                />
              </div>
              {multiSample ? (
                <div className="grid grid-cols-2 sm:grid-cols-6 gap-2">
                  <Field label="Sample 1" value={r.s1} onChange={(v) => updateRow(idx, { s1: v })} mono />
                  <Field label="Sample 2" value={r.s2} onChange={(v) => updateRow(idx, { s2: v })} mono />
                  <Field label="Sample 3" value={r.s3} onChange={(v) => updateRow(idx, { s3: v })} mono />
                  <Field label="Sample 4" value={r.s4} onChange={(v) => updateRow(idx, { s4: v })} mono />
                  <Field label="Sample 5" value={r.s5} onChange={(v) => updateRow(idx, { s5: v })} mono />
                  <SelectField label="Result" value={r.result || 'OK'} options={['OK', 'NOT OK', 'DEV']} onChange={(v) => updateRow(idx, { result: v })} />
                </div>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                  <Field label="Min / LSL" value={r.tolMin} onChange={(v) => updateRow(idx, { tolMin: v })} mono />
                  <Field label="Max / USL" value={r.tolMax} onChange={(v) => updateRow(idx, { tolMax: v })} mono />
                  <Field label="Observed Reading" value={r.reading} onChange={(v) => updateRow(idx, { reading: v })} mono />
                  <SelectField label="Result" value={r.result || 'OK'} options={['OK', 'NOT OK', 'DEV']} onChange={(v) => updateRow(idx, { result: v })} />
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

// ---------------- 1. INWARD QC INSPECT MODAL ----------------
export const InwardQcInspectModal: React.FC<{
  grn: StoreTxnRecord | null;
  existingQc?: QcRecord | null;
  isAdmin?: boolean;
  reportNo: string;
  onClose: () => void;
  onSave: (payload: {
    grn: StoreTxnRecord;
    existingQcId?: string;
    adminOverride?: boolean;
    reportNo: string;
    okQty: number;
    rejQty: number;
    shortQty: number;
    location: string;
    remark: string;
    parameters: QcParameterRow[];
    reportImageThumb: string;
  }) => Promise<void>;
  gaugeOptions: SearchableOption[];
}> = ({ grn, existingQc = null, isAdmin = false, reportNo, onClose, onSave, gaugeOptions }) => {
  const { confirmAction } = useErp();
  const isOverride = Boolean(existingQc);
  const [okQty, setOkQty] = useState(String(existingQc?.acceptedQty ?? grn?.qty ?? 0));
  const [rejQty, setRejQty] = useState(String(existingQc?.rejectedQty ?? 0));
  const [shortQty, setShortQty] = useState('0');
  const [location, setLocation] = useState(grn?.rack || grn?.location || 'RM A-1');
  const [remark, setRemark] = useState(existingQc?.remarks || grn?.remark || '');
  const [params, setParams] = useState<QcParameterRow[]>([emptyQcParameterRow()]);
  const [thumb, setThumb] = useState(existingQc?.reportImageThumb || '');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!grn) {
      initSessionRef.current = null;
      return;
    }
    const sk = `${grn.id}:${existingQc?.id || 'new'}`;
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    const det = existingQc ? parseQualityDetails(existingQc.detailsJson) : null;
    setOkQty(String(existingQc ? existingQc.acceptedQty : grn.qty ?? 0));
    setRejQty(String(existingQc ? existingQc.rejectedQty : 0));
    setShortQty(String(det?.shortQty ?? 0));
    setLocation(det?.location || grn.rack || grn.location || 'RM A-1');
    setRemark(existingQc?.remarks ?? grn.remark ?? '');
    setParams(det?.parameters && det.parameters.length > 0 ? det.parameters : [emptyQcParameterRow()]);
    setThumb(existingQc?.reportImageThumb || '');
    setErr(null);
  }, [grn, existingQc]);

  if (!grn) return null;
  const activeReportNo = existingQc?.reportNo || reportNo;

  return (
    <Modal
      open={Boolean(grn)}
      onClose={() => !saving && onClose()}
      title={`${isOverride ? 'Admin Override Inward QC' : 'Inward QC Inspection'} — ${grn.docNo}`}
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label={isOverride ? 'Confirm Admin Override' : 'Complete Inward QC'}
            onClick={async () => {
              const ok = Number(okQty) || 0;
              const rej = Number(rejQty) || 0;
              const sh = Number(shortQty) || 0;
              const check = validateBreakdownWithinLimit(
                [
                  { label: 'OK Qty', value: ok },
                  { label: 'Rejected Qty', value: rej },
                  { label: 'Short Qty', value: sh },
                ],
                Number(grn.qty) || 0,
                'GRN Qty'
              );
              if (!check.valid) {
                setErr(check.error);
                return;
              }
              if (isOverride) {
                if (!isAdmin) {
                  setErr('Only an active Admin can override a completed Inward QC record.');
                  return;
                }
                const okOverride = await confirmAction({
                  title: 'Admin Override — Inward QC?',
                  message: `Confirm Admin Override for ${activeReportNo} (GRN ${grn.docNo})? Net stock difference (${existingQc?.acceptedQty ?? 0} -> ${ok}) will be adjusted and ADMIN_OVERRIDE logged.`,
                  confirmLabel: 'Yes, Override',
                  cancelLabel: 'No, Cancel',
                  tone: 'warning',
                });
                if (!okOverride) {
                  return;
                }
              }
              setErr(null);
              setSaving(true);
              try {
                await onSave({
                  grn,
                  existingQcId: existingQc?.id,
                  adminOverride: isOverride,
                  reportNo: activeReportNo,
                  okQty: roundQty(ok),
                  rejQty: roundQty(rej),
                  shortQty: roundQty(sh),
                  location: location.trim(),
                  remark: remark.trim(),
                  parameters: params.filter((p) => p.parameter.trim() || p.reading.trim()),
                  reportImageThumb: thumb,
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Failed to complete Inward QC');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      {isOverride && (
        <div className="p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/40 text-xs text-amber-700 dark:text-amber-300">
          <strong>Admin Override Mode ({activeReportNo}):</strong> Only the net difference from previously released OK qty ({existingQc?.acceptedQty ?? 0}) will be applied to Store stock.
        </div>
      )}
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs grid grid-cols-2 sm:grid-cols-4 gap-2">
        <div><span className="text-[var(--gvpl-text-meta)]">Item:</span> <strong className="block truncate">{grn.itemName}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Supplier:</span> <strong className="block truncate">{grn.partyName || '-'}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">PO / Batch:</span> <strong className="block font-mono">{grn.poNo || '-'} / {grn.heatBatchNo || '-'}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">GRN Qty:</span> <strong className="block font-mono text-[var(--gvpl-accent)]">{grn.qty} {grn.uom}</strong></div>
      </div>
      {(() => {
        const preview = validateBreakdownWithinLimit(
          [
            { label: 'OK Qty', value: Number(okQty) || 0 },
            { label: 'Rejected Qty', value: Number(rejQty) || 0 },
            { label: 'Short Qty', value: Number(shortQty) || 0 },
          ],
          Number(grn.qty) || 0,
          'GRN Qty'
        );
        const isOver = preview.remaining < -0.001;
        return (
          <div
            className={`px-3 py-2 rounded-lg border text-xs flex flex-wrap items-center justify-between gap-2 font-mono ${
              isOver
                ? 'border-rose-500/50 bg-rose-500/10 text-rose-700 dark:text-rose-300'
                : 'border-emerald-500/30 bg-emerald-500/5 text-emerald-700 dark:text-emerald-300'
            }`}
          >
            <span>Entered Total: <strong>{preview.sum}</strong> / {roundQty(Number(grn.qty) || 0)} {grn.uom}</span>
            <span>{isOver ? `Exceeds by ${roundQty(-preview.remaining)}` : `Balance Uninspected: ${Math.max(0, preview.remaining)}`}</span>
          </div>
        );
      })()}
      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <Field label="OK (Accepted) Qty *" value={okQty} onChange={setOkQty} type="number" mono />
        <Field label="Rejected Qty" value={rejQty} onChange={setRejQty} type="number" mono />
        <Field label="Short Qty" value={shortQty} onChange={setShortQty} type="number" mono />
        <Field label="Put-Away Rack / Bin" value={location} onChange={setLocation} />
      </div>
      <ParameterRowsEditor rows={params} onChange={setParams} gaugeOptions={gaugeOptions} />
      <div className="flex items-center gap-3">
        <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] cursor-pointer hover:border-[var(--gvpl-accent)]">
          <Upload className="w-3.5 h-3.5" />
          <span>{thumb ? 'Replace Lab/MTC Scan' : 'Attach MTC / Report Image'}</span>
          <input
            type="file"
            accept="image/*"
            className="hidden"
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (!f) return;
              try {
                setThumb(await compressImageFileToDataUrl(f));
              } catch (ex) {
                setErr(ex instanceof Error ? ex.message : 'Image upload failed');
              }
            }}
          />
        </label>
        {thumb && <span className="text-xs text-emerald-600 font-semibold">Attachment ready</span>}
      </div>
      <TextAreaField label="Inward QC Remarks" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

// ---------------- 2. THIRD-PARTY QC MODAL ----------------
export const TpQcCreateModal: React.FC<{
  open: boolean;
  reportNo: string;
  items: ItemRecord[];
  parties: PartyRecord[];
  onClose: () => void;
  onSave: (record: Partial<QcRecord>) => Promise<void>;
}> = ({ open, reportNo, items, parties, onClose, onSave }) => {
  const [date, setDate] = useState(todayIsoDate());
  const [itemName, setItemName] = useState('');
  const [agencyName, setAgencyName] = useState('');
  const [testType, setTestType] = useState(TP_TEST_TYPES[0]);
  const [batchNo, setBatchNo] = useState('');
  const [qty, setQty] = useState('1');
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === 'open') return;
    initSessionRef.current = 'open';
    setDate(todayIsoDate());
    setItemName('');
    setAgencyName('');
    setTestType(TP_TEST_TYPES[0]);
    setBatchNo('');
    setQty('1');
    setRemarks('');
    setErr(null);
  }, [open]);

  const itemOptions = useMemo(
    () => items.map((i) => ({ value: i.itemName, label: i.itemName, sublabel: `${i.itemCode} • ${i.materialGrade || i.itemType}`, badge: `${i.stockQty || 0} ${i.uom}` })),
    [items]
  );
  const agencyOptions = useMemo(
    () => parties.map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.city || p.partyType })),
    [parties]
  );

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title="Create Third-Party (T.P.) QC Request"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Save T.P. QC"
            onClick={async () => {
              if (!itemName.trim() || !agencyName.trim()) {
                setErr('Item and T.P. Agency / Lab are required.');
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                const details: QualityDetails = { agencyName: agencyName.trim(), testType };
                await onSave({
                  reportNo,
                  inspectionDate: date,
                  qcModule: 'TP_QC',
                  subStatus: 'PENDING_TP_QC',
                  testCategory: 'TP_QC',
                  testMethod: testType,
                  productName: itemName.trim(),
                  partyName: agencyName.trim(),
                  batchNo: batchNo.trim(),
                  inspectedQty: Number(qty) || 1,
                  acceptedQty: 0,
                  rejectedQty: 0,
                  result: 'PENDING',
                  detailsJson: serializeQualityDetails(details),
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="T.P. QC No." value={reportNo} onChange={() => {}} mono />
        <Field label="Date" value={date} onChange={setDate} type="date" />
        <SearchableSelect label="Item / Material *" value={itemName} options={itemOptions} onChange={setItemName} allowCustom placeholder="Search item..." />
        <SearchableSelect label="Testing Lab / T.P. Agency *" value={agencyName} options={agencyOptions} onChange={setAgencyName} allowCustom placeholder="e.g. TCR / Metallurgical Lab..." />
        <SelectField label="Test Type" value={testType} options={TP_TEST_TYPES} onChange={setTestType} />
        <Field label="Batch / Heat No." value={batchNo} onChange={setBatchNo} mono />
        <Field label="Sample Qty" value={qty} onChange={setQty} type="number" />
      </div>
      <TextAreaField label="Remarks / Spec Reference" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 3. REJECTION REVIEW DISPOSITION MODAL ----------------
export const RejectionReviewModal: React.FC<{
  open: boolean;
  source: {
    sourceType: 'MANUFACTURING' | 'GRN' | 'MANUAL';
    sourceDocId?: string;
    refDocNo: string;
    prcNo?: string;
    itemName: string;
    processName?: string;
    partyName?: string;
    qty: number;
    existingQc?: QcRecord | null;
  } | null;
  isAdmin?: boolean;
  reportNo: string;
  items: ItemRecord[];
  employees: EmployeeRecord[];
  configMasters: ConfigMasterRecord[];
  onClose: () => void;
  onSave: (record: Partial<QcRecord>, adminOverride?: boolean) => Promise<void>;
}> = ({ open, source, isAdmin = false, reportNo, items, employees, configMasters, onClose, onSave }) => {
  const { confirmAction } = useErp();
  const existingQc = source?.existingQc || null;
  const isOverride = Boolean(existingQc);
  const [date, setDate] = useState(existingQc?.inspectionDate || todayIsoDate());
  const [itemName, setItemName] = useState(existingQc?.productName || source?.itemName || '');
  const [refDocNo, setRefDocNo] = useState(existingQc?.refDocNo || source?.refDocNo || '');
  const [qty, setQty] = useState(String(existingQc?.inspectedQty ?? source?.qty ?? 1));
  const [decision, setDecision] = useState(existingQc?.decision || REJECTION_DECISIONS[0]);
  const [belongsTo, setBelongsTo] = useState(REJECTION_BELONGS_TO[0]);
  const [reason, setReason] = useState('');
  const [machineName, setMachineName] = useState(existingQc?.machineName || '');
  const [operatorName, setOperatorName] = useState(existingQc?.operatorName || '');
  const [remarks, setRemarks] = useState(existingQc?.remarks || '');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    const sk = `${source?.existingQc?.id || 'new'}:${source?.sourceType || 'MANUAL'}:${source?.sourceDocId || source?.refDocNo || 'new'}`;
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    const eq = source?.existingQc || null;
    const det = eq ? parseQualityDetails(eq.detailsJson) : null;
    setDate(eq?.inspectionDate || todayIsoDate());
    setItemName(eq?.productName || source?.itemName || '');
    setRefDocNo(eq?.refDocNo || source?.refDocNo || '');
    setQty(String(eq?.inspectedQty ?? source?.qty ?? 1));
    setDecision(eq?.decision || REJECTION_DECISIONS[0]);
    setBelongsTo(det?.rejBelongsTo || REJECTION_BELONGS_TO[0]);
    setReason(det?.rejFound || '');
    setMachineName(eq?.machineName || '');
    setOperatorName(eq?.operatorName || '');
    setRemarks(eq?.remarks || '');
    setErr(null);
  }, [open, source]);

  const itemOptions = useMemo(
    () => items.map((i) => ({ value: i.itemName, label: i.itemName, sublabel: i.itemCode })),
    [items]
  );
  const machineOptions = useMemo(
    () => configMasters.filter((c) => c.masterType === 'MACHINE').map((m) => ({ value: m.name, label: m.name, sublabel: m.code })),
    [configMasters]
  );
  const reasonOptions = useMemo(
    () => configMasters.filter((c) => c.masterType === 'REJECTION_REASON' || c.masterType === 'REWORK_REASON').map((r) => ({ value: r.name, label: r.name, sublabel: r.code })),
    [configMasters]
  );
  const empOptions = useMemo(
    () => employees.map((e) => ({ value: e.name, label: e.name, sublabel: e.department })),
    [employees]
  );

  const activeReportNo = existingQc?.reportNo || reportNo;

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${isOverride ? 'Admin Override Rejection Review' : 'Rejection Review'} — ${source?.sourceType || 'MANUAL'}`}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label={isOverride ? 'Confirm Admin Override' : 'Save Review Decision'}
            onClick={async () => {
              if (!itemName.trim() || (Number(qty) || 0) <= 0) {
                setErr('Item and Rejected Qty (> 0) are required.');
                return;
              }
              if (isOverride) {
                if (!isAdmin) {
                  setErr('Only an active Admin can override a reviewed Rejection decision.');
                  return;
                }
                const okOverride = await confirmAction({
                  title: 'Admin Override — Rejection Review?',
                  message: `Confirm Admin Override for Rejection Review ${activeReportNo}? Changes will update this record and log ADMIN_OVERRIDE.`,
                  confirmLabel: 'Yes, Override',
                  cancelLabel: 'No, Cancel',
                  tone: 'warning',
                });
                if (!okOverride) {
                  return;
                }
              }
              setErr(null);
              setSaving(true);
              try {
                const q = Number(qty) || 0;
                const existingDetails = existingQc ? parseQualityDetails(existingQc.detailsJson) : null;
                const details: QualityDetails = {
                  ...(existingDetails || {}),
                  sourceType: existingDetails?.sourceType || source?.sourceType || 'MANUAL',
                  sourceDocId: existingDetails?.sourceDocId || source?.sourceDocId,
                  rejFound: reason.trim() || 'Dimensional / Visual Defect',
                  rejBelongsTo: belongsTo,
                };
                await onSave(
                  {
                    ...(existingQc || {}),
                    id: existingQc?.id,
                    reportNo: activeReportNo,
                    inspectionDate: date,
                    qcModule: 'REJECTION_REVIEW',
                    subStatus: 'REVIEWED',
                    testCategory: 'REJECTION_REVIEW',
                    testMethod: decision,
                    refDocNo: refDocNo.trim(),
                    prcNo: existingQc?.prcNo || source?.prcNo || '',
                    productName: itemName.trim(),
                    partyName: existingQc?.partyName || source?.partyName || '',
                    processName: existingQc?.processName || source?.processName || '',
                    machineName: machineName.trim(),
                    operatorName: operatorName.trim(),
                    inspectedQty: q,
                    acceptedQty: decision.startsWith('Accept') ? q : 0,
                    rejectedQty: decision.startsWith('Accept') ? 0 : q,
                    decision,
                    result: decision.startsWith('Accept') ? 'PASS' : 'FAIL',
                    detailsJson: serializeQualityDetails(details),
                    remarks: remarks.trim(),
                  },
                  isOverride
                );
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Failed to save review');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      {isOverride && (
        <div className="p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/40 text-xs text-amber-700 dark:text-amber-300">
          <strong>Admin Override Mode ({activeReportNo}):</strong> Updating disposition details for an already-reviewed rejection. Idempotency checks guard against duplicate Rework/Scrap/Challan records.
        </div>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Review No." value={activeReportNo} onChange={() => {}} mono />
        <Field label="Review Date" value={date} onChange={setDate} type="date" />
        <SearchableSelect label="Item *" value={itemName} options={itemOptions} onChange={setItemName} allowCustom />
        <Field label="Source Ref (PRC / GRN)" value={refDocNo} onChange={setRefDocNo} mono />
        <Field label="Rejected Qty *" value={qty} onChange={setQty} type="number" mono />
        <SelectField label="Disposition Decision *" value={decision} options={REJECTION_DECISIONS} onChange={setDecision} />
        <SelectField label="Rejection Belongs To" value={belongsTo} options={REJECTION_BELONGS_TO} onChange={setBelongsTo} />
        <SearchableSelect label="Rejection Reason" value={reason} options={reasonOptions} onChange={setReason} allowCustom placeholder="Select or type defect..." />
        <SearchableSelect label="Machine" value={machineName} options={machineOptions} onChange={setMachineName} allowCustom placeholder="Select machine..." />
        <SearchableSelect label="Operator" value={operatorName} options={empOptions} onChange={setOperatorName} allowCustom placeholder="Select operator..." />
      </div>
      <TextAreaField label="CAPA / Disposition Notes" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 4. SAR / IPR INSPECTION MODAL ----------------
export const SarIprInspectionModal: React.FC<{
  open: boolean;
  mode: 'SAR' | 'IPR';
  prc: PrcRecord | null;
  reportNo: string;
  employees: EmployeeRecord[];
  configMasters: ConfigMasterRecord[];
  items?: ItemRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  gaugeOptions: SearchableOption[];
  onClose: () => void;
  onSave: (record: Partial<QcRecord>) => Promise<void>;
}> = ({
  open,
  mode,
  prc,
  reportNo,
  employees,
  configMasters,
  items = [],
  bomDefinitions = [],
  gaugeOptions,
  onClose,
  onSave,
}) => {
  const [date, setDate] = useState(todayIsoDate());
  const [timeStr, setTimeStr] = useState(() => new Date().toTimeString().slice(0, 5));
  const [processName, setProcessName] = useState(prc?.currentStage || 'CNC Turning');
  const [machineName, setMachineName] = useState('');
  const [operatorName, setOperatorName] = useState('');
  const [samplingQty, setSamplingQty] = useState(mode === 'SAR' ? '1' : '5');
  const [result, setResult] = useState<QcRecord['result']>('PASS');
  const [params, setParams] = useState<QcParameterRow[]>([emptyQcParameterRow()]);
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  const workbenchData = useMemo(
    () => (prc ? resolveWorkbenchForProduct(prc.productName, items, bomDefinitions, configMasters) : null),
    [prc, items, bomDefinitions, configMasters]
  );

  useEffect(() => {
    if (!open || !prc) {
      initSessionRef.current = null;
      return;
    }
    const sk = `${mode}:${prc.id}`;
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    const stage = prc.currentStage || 'CNC Turning';
    setDate(todayIsoDate());
    setTimeStr(new Date().toTimeString().slice(0, 5));
    setProcessName(stage);
    setMachineName('');
    setOperatorName('');
    setSamplingQty(mode === 'SAR' ? '1' : '5');
    setResult('PASS');
    const wbRows = workbenchData ? workbenchParamsToQcRows(workbenchData.inspectionParams, stage) : [];
    setParams(wbRows.length > 0 ? wbRows : [emptyQcParameterRow()]);
    setRemarks('');
    setErr(null);
  }, [open, mode, prc, workbenchData]);

  const machineOptions = useMemo(
    () => configMasters.filter((c) => c.masterType === 'MACHINE').map((m) => ({ value: m.name, label: m.name, sublabel: m.code })),
    [configMasters]
  );
  const empOptions = useMemo(
    () => employees.map((e) => ({ value: e.name, label: e.name, sublabel: e.department })),
    [employees]
  );

  if (!prc) return null;

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${mode === 'SAR' ? 'First Piece Inspection (SAR)' : 'Line Inspection (IPR)'} — ${prc.prcNo}`}
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label={`Save ${mode} Report`}
            onClick={async () => {
              setErr(null);
              setSaving(true);
              try {
                const sQty = Number(samplingQty) || 1;
                const details: QualityDetails = {
                  parameters: params.filter((p) => p.parameter.trim() || p.reading.trim()),
                };
                await onSave({
                  reportNo,
                  inspectionDate: date,
                  inspectionTime: timeStr,
                  qcModule: mode,
                  subStatus: mode,
                  testCategory: mode,
                  testMethod: mode === 'SAR' ? 'FIRST_PIECE_APPROVAL' : 'IN_PROCESS_LINE_CHECK',
                  prcNo: prc.prcNo,
                  refDocNo: prc.prcNo,
                  productName: prc.productName,
                  customerName: prc.customerName,
                  batchNo: prc.batchNo,
                  heatNo: prc.heatNo,
                  processName: processName.trim(),
                  machineName: machineName.trim(),
                  operatorName: operatorName.trim(),
                  samplingQty: sQty,
                  inspectedQty: sQty,
                  acceptedQty: result === 'PASS' ? sQty : 0,
                  rejectedQty: result === 'FAIL' ? sQty : 0,
                  result,
                  detailsJson: serializeQualityDetails(details),
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs grid grid-cols-3 gap-2">
        <div><span className="text-[var(--gvpl-text-meta)]">PRC:</span> <strong className="block font-mono">{prc.prcNo}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Item:</span> <strong className="block truncate">{prc.productName}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Batch / Qty:</span> <strong className="block font-mono">{prc.batchNo || '-'} / {prc.qty}</strong></div>
      </div>
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Report No." value={reportNo} onChange={() => {}} mono />
        <Field label="Date" value={date} onChange={setDate} type="date" />
        <Field label="Time" value={timeStr} onChange={setTimeStr} type="time" />
        <div className="flex items-end gap-1.5">
          <div className="flex-1">
            <Field label="Process" value={processName} onChange={setProcessName} />
          </div>
          {workbenchData && workbenchData.inspectionParams.length > 0 && (
            <button
              type="button"
              onClick={() => {
                const refreshed = workbenchParamsToQcRows(workbenchData.inspectionParams, processName);
                if (refreshed.length > 0) setParams(refreshed);
              }}
              className="px-2 py-2 text-[11px] font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] hover:border-[var(--gvpl-accent)]"
              title="Sync stage inspection specs from Item Workbench"
            >
              Sync Specs
            </button>
          )}
        </div>
        <SearchableSelect label="Machine" value={machineName} options={machineOptions} onChange={setMachineName} allowCustom placeholder="Select machine..." />
        <SearchableSelect label="Operator" value={operatorName} options={empOptions} onChange={setOperatorName} allowCustom placeholder="Select operator..." />
        <Field label="Sampling Qty" value={samplingQty} onChange={setSamplingQty} type="number" />
        <SelectField label="Inspection Result" value={result} options={['PASS', 'HOLD', 'FAIL']} onChange={(v) => setResult(v as QcRecord['result'])} />
      </div>
      <ParameterRowsEditor rows={params} onChange={setParams} gaugeOptions={gaugeOptions} />
      <TextAreaField label="Remarks" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 5. VENDOR INSPECTION MODAL ----------------
export const VendorInspectionModal: React.FC<{
  challan: OutsourceChallanRecord | null;
  reportNo: string;
  gaugeOptions: SearchableOption[];
  items?: ItemRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  onClose: () => void;
  onSave: (record: Partial<QcRecord>) => Promise<void>;
}> = ({ challan, reportNo, gaugeOptions, items = [], bomDefinitions = [], onClose, onSave }) => {
  const [date, setDate] = useState(todayIsoDate());
  const [samplingQty, setSamplingQty] = useState('5');
  const [acceptedQty, setAcceptedQty] = useState(String(challan?.challanQty ?? 0));
  const [rejectedQty, setRejectedQty] = useState('0');
  const [result, setResult] = useState<QcRecord['result']>('PASS');
  const [params, setParams] = useState<QcParameterRow[]>([emptyQcParameterRow()]);
  const [thumb, setThumb] = useState('');
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!challan) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === challan.id) return;
    initSessionRef.current = challan.id;
    setDate(todayIsoDate());
    setSamplingQty('5');
    setAcceptedQty(String(challan.challanQty ?? 0));
    setRejectedQty('0');
    setResult('PASS');
    const wb = resolveWorkbenchForProduct(challan.productName, items, bomDefinitions);
    const wbRows = wb ? workbenchParamsToQcRows(wb.inspectionParams, challan.processName) : [];
    setParams(wbRows.length > 0 ? wbRows : [emptyQcParameterRow()]);
    setThumb('');
    setRemarks('');
    setErr(null);
  }, [challan, items, bomDefinitions]);

  if (!challan) return null;

  return (
    <Modal
      open={Boolean(challan)}
      onClose={() => !saving && onClose()}
      title={`Vendor Inspection — ${challan.challanNo}`}
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Save Vendor Inspection"
            onClick={async () => {
              const acc = Number(acceptedQty) || 0;
              const rej = Number(rejectedQty) || 0;
              const samp = Number(samplingQty) || 0;
              const check = validateBreakdownWithinLimit(
                [
                  { label: 'Accepted Qty', value: acc },
                  { label: 'Rejected Qty', value: rej },
                ],
                Number(challan.challanQty) || 0,
                'Challan Qty'
              );
              if (!check.valid) {
                setErr(check.error);
                return;
              }
              if (samp < 0 || samp > (Number(challan.challanQty) || 0) + 0.001) {
                setErr(`Sampling Qty cannot be negative or exceed Challan Qty (${challan.challanQty}).`);
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                const details: QualityDetails = {
                  challanNo: challan.challanNo,
                  challanDate: challan.challanDate,
                  parameters: params.filter((p) => p.parameter.trim() || p.s1.trim()),
                };
                await onSave({
                  reportNo,
                  inspectionDate: date,
                  qcModule: 'VENDOR_INSPECTION',
                  subStatus: 'COMPLETED',
                  testCategory: 'VENDOR_INSPECTION',
                  testMethod: 'VENDOR_JOBWORK_DIMENSIONAL',
                  refDocNo: challan.challanNo,
                  prcNo: challan.prcNo,
                  productName: challan.productName,
                  partyName: challan.vendorName,
                  processName: challan.processName,
                  batchNo: challan.batchNo,
                  samplingQty: samp || 5,
                  inspectedQty: challan.challanQty,
                  acceptedQty: roundQty(acc),
                  rejectedQty: roundQty(rej),
                  result,
                  detailsJson: serializeQualityDetails(details),
                  reportImageThumb: thumb,
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs grid grid-cols-3 gap-2">
        <div><span className="text-[var(--gvpl-text-meta)]">Vendor:</span> <strong className="block truncate">{challan.vendorName}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Item / Process:</span> <strong className="block truncate">{challan.productName} ({challan.processName})</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Challan Qty:</span> <strong className="block font-mono">{challan.challanQty} NOS</strong></div>
      </div>
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        <Field label="Date" value={date} onChange={setDate} type="date" />
        <Field label="Sampling Qty" value={samplingQty} onChange={setSamplingQty} type="number" />
        <Field label="Accepted Qty" value={acceptedQty} onChange={setAcceptedQty} type="number" />
        <Field label="Rejected Qty" value={rejectedQty} onChange={setRejectedQty} type="number" />
      </div>
      <SelectField label="Result" value={result} options={['PASS', 'HOLD', 'FAIL']} onChange={(v) => setResult(v as QcRecord['result'])} />
      <ParameterRowsEditor rows={params} onChange={setParams} gaugeOptions={gaugeOptions} multiSample />
      <div className="flex items-center gap-3">
        <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] cursor-pointer">
          <Upload className="w-3.5 h-3.5" />
          <span>{thumb ? 'Replace Report Photo' : 'Attach Vendor Report Photo'}</span>
          <input
            type="file"
            accept="image/*"
            className="hidden"
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (!f) return;
              setThumb(await compressImageFileToDataUrl(f));
            }}
          />
        </label>
        {thumb && <span className="text-xs text-emerald-600 font-semibold">Attached</span>}
      </div>
      <TextAreaField label="Remarks" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 6. PDI INSPECTION MODAL ----------------
export const PdiInspectionModal: React.FC<{
  prc: PrcRecord | null;
  reportNo: string;
  gaugeOptions: SearchableOption[];
  items?: ItemRecord[];
  bomDefinitions?: BomDefinitionRecord[];
  onClose: () => void;
  onSave: (record: Partial<QcRecord>) => Promise<void>;
}> = ({ prc, reportNo, gaugeOptions, items = [], bomDefinitions = [], onClose, onSave }) => {
  const [date, setDate] = useState(todayIsoDate());
  const [revNo, setRevNo] = useState(prc?.revisionNo || 'R0');
  const [samplingQty, setSamplingQty] = useState('5');
  const [acceptedQty, setAcceptedQty] = useState(String(prc?.qty ?? 0));
  const [result, setResult] = useState<QcRecord['result']>('PASS');
  const [params, setParams] = useState<QcParameterRow[]>([emptyQcParameterRow()]);
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!prc) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === prc.id) return;
    initSessionRef.current = prc.id;
    setDate(todayIsoDate());
    setRevNo(prc.revisionNo || 'R0');
    setSamplingQty('5');
    setAcceptedQty(String(prc.qty ?? 0));
    setResult('PASS');
    const wb = resolveWorkbenchForProduct(prc.productName, items, bomDefinitions);
    const wbRows = wb ? workbenchParamsToQcRows(wb.inspectionParams) : [];
    setParams(wbRows.length > 0 ? wbRows : [emptyQcParameterRow()]);
    setRemarks('');
    setErr(null);
  }, [prc, items, bomDefinitions]);

  if (!prc) return null;

  return (
    <Modal
      open={Boolean(prc)}
      onClose={() => !saving && onClose()}
      title={`Pre-Dispatch Inspection (PDI) — ${prc.prcNo}`}
      maxWidthClass="max-w-3xl"
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Complete PDI"
            onClick={async () => {
              const cleared = Number(acceptedQty) || 0;
              const samp = Number(samplingQty) || 0;
              const errMsg = validateSingleQtyWithinCap(cleared, Number(prc.qty) || 0, 'Cleared Qty', 'PRC Qty');
              if (errMsg) {
                setErr(errMsg);
                return;
              }
              if (samp < 0 || samp > (Number(prc.qty) || 0) + 0.001) {
                setErr(`Sampling Qty cannot exceed PRC Qty (${prc.qty}).`);
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                const details: QualityDetails = {
                  soNo: prc.soNo,
                  soDate: prc.soDate,
                  revNo: revNo.trim(),
                  parameters: params.filter((p) => p.parameter.trim() || p.s1.trim()),
                };
                await onSave({
                  reportNo,
                  inspectionDate: date,
                  qcModule: 'PDI',
                  subStatus: 'PDI_DONE',
                  testCategory: 'PDI',
                  testMethod: 'PRE_DISPATCH_INSPECTION',
                  prcNo: prc.prcNo,
                  refDocNo: prc.soNo || prc.prcNo,
                  productName: prc.productName,
                  customerName: prc.customerName,
                  partyName: prc.customerName,
                  batchNo: prc.batchNo,
                  heatNo: prc.heatNo,
                  samplingQty: samp || 5,
                  inspectedQty: prc.qty,
                  acceptedQty: roundQty(cleared),
                  rejectedQty: Math.max(0, roundQty((Number(prc.qty) || 0) - cleared)),
                  result,
                  detailsJson: serializeQualityDetails(details),
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs grid grid-cols-3 gap-2">
        <div><span className="text-[var(--gvpl-text-meta)]">Customer:</span> <strong className="block truncate">{prc.customerName || 'SELF'}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">Product:</span> <strong className="block truncate">{prc.productName}</strong></div>
        <div><span className="text-[var(--gvpl-text-meta)]">SO / Batch:</span> <strong className="block font-mono">{prc.soNo || '-'} / {prc.batchNo || '-'}</strong></div>
      </div>
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        <Field label="PDI Date" value={date} onChange={setDate} type="date" />
        <Field label="Rev. No." value={revNo} onChange={setRevNo} mono />
        <Field label="Sampling Qty" value={samplingQty} onChange={setSamplingQty} type="number" />
        <Field label="Cleared Qty" value={acceptedQty} onChange={setAcceptedQty} type="number" />
      </div>
      <SelectField label="PDI Result" value={result} options={['PASS', 'HOLD', 'FAIL']} onChange={(v) => setResult(v as QcRecord['result'])} />
      <ParameterRowsEditor rows={params} onChange={setParams} gaugeOptions={gaugeOptions} multiSample />
      <TextAreaField label="PDI Notes / Packing Verification" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 7. FINAL INSPECTION (FIR) ADD LOT & COMPLETE MODALS ----------------
export const FinalInspectionLotModal: React.FC<{
  prc: PrcRecord | null;
  reportNo: string;
  onClose: () => void;
  onSave: (record: Partial<QcRecord>) => Promise<void>;
}> = ({ prc, reportNo, onClose, onSave }) => {
  const pendingQty = prc ? Math.max(0, prc.qty - prc.completedQty) : 0;
  const [lotNo, setLotNo] = useState(`LOT-${reportNo.slice(-3)}`);
  const [lotQty, setLotQty] = useState(String(pendingQty || prc?.qty || 1));
  const [remarks, setRemarks] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!prc) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === prc.id) return;
    initSessionRef.current = prc.id;
    const pend = Math.max(0, prc.qty - prc.completedQty);
    setLotNo(`LOT-${reportNo.slice(-3)}`);
    setLotQty(String(pend || prc.qty || 1));
    setRemarks('');
    setErr(null);
  }, [prc, reportNo]);

  if (!prc) return null;

  return (
    <Modal
      open={Boolean(prc)}
      onClose={() => !saving && onClose()}
      title={`Add Final Inspection Lot — ${prc.prcNo}`}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Start FIR Lot"
            onClick={async () => {
              const q = Number(lotQty) || 0;
              const capErr = validateSingleQtyWithinCap(q, Math.max(0, pendingQty), 'Lot Qty', 'PRC Pending Qty');
              if (capErr) {
                setErr(capErr);
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                const details: QualityDetails = { lotNo: lotNo.trim(), processFrom: prc.currentStage, movementQty: q };
                await onSave({
                  reportNo,
                  inspectionDate: todayIsoDate(),
                  qcModule: 'FINAL_INSPECTION',
                  subStatus: 'INPROGRESS',
                  testCategory: 'FINAL_INSPECTION',
                  testMethod: 'FINAL_INSPECTION_LOT',
                  prcNo: prc.prcNo,
                  refDocNo: lotNo.trim(),
                  productName: prc.productName,
                  customerName: prc.customerName,
                  batchNo: prc.batchNo,
                  heatNo: prc.heatNo,
                  processName: prc.currentStage,
                  inspectedQty: q,
                  acceptedQty: 0,
                  rejectedQty: 0,
                  result: 'PENDING',
                  detailsJson: serializeQualityDetails(details),
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs">
        <strong>{prc.productName}</strong> — Pending Qty: <span className="font-mono font-bold text-[var(--gvpl-accent)]">{pendingQty}</span>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label="Lot No. *" value={lotNo} onChange={setLotNo} mono />
        <Field label="Lot Qty *" value={lotQty} onChange={setLotQty} type="number" mono />
      </div>
      <TextAreaField label="Remarks" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

export const FinalInspectionCompleteModal: React.FC<{
  lot: QcRecord | null;
  isAdmin?: boolean;
  onClose: () => void;
  onComplete: (lot: QcRecord, okQty: number, rejQty: number, remarks: string, adminOverride?: boolean) => Promise<void>;
}> = ({ lot, isAdmin = false, onClose, onComplete }) => {
  const isCompleted = String(lot?.subStatus || '').toUpperCase() === 'COMPLETED';
  const [okQty, setOkQty] = useState(String(isCompleted ? lot?.acceptedQty ?? 0 : lot?.inspectedQty ?? 0));
  const [rejQty, setRejQty] = useState(String(isCompleted ? lot?.rejectedQty ?? 0 : 0));
  const [remarks, setRemarks] = useState(lot?.remarks || '');
  const { confirmAction } = useErp();
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!lot) {
      initSessionRef.current = null;
      return;
    }
    const sk = `${lot.id}:${lot.subStatus || ''}`;
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    const completed = String(lot.subStatus || '').toUpperCase() === 'COMPLETED';
    setOkQty(String(completed ? lot.acceptedQty ?? 0 : lot.inspectedQty ?? 0));
    setRejQty(String(completed ? lot.rejectedQty ?? 0 : 0));
    setRemarks(lot.remarks || '');
    setErr(null);
  }, [lot]);

  if (!lot) return null;

  return (
    <Modal
      open={Boolean(lot)}
      onClose={() => !saving && onClose()}
      title={`${isCompleted && isAdmin ? 'Admin Override Final Inspection' : 'Complete Final Inspection'} — ${lot.reportNo}`}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label={isCompleted && isAdmin ? 'Confirm Admin Override' : 'Complete & Credit FG Stock'}
            onClick={async () => {
              if (isCompleted && !isAdmin) {
                setErr(`Final Inspection ${lot.reportNo} is already completed and locked.`);
                return;
              }
              const ok = Number(okQty) || 0;
              const rej = Number(rejQty) || 0;
              const lotMax = Number(lot.inspectedQty) > 0 ? Number(lot.inspectedQty) : ok + rej;
              const check = validateBreakdownWithinLimit(
                [
                  { label: 'Accepted (OK) Qty', value: ok },
                  { label: 'Rejected Qty', value: rej },
                ],
                lotMax,
                'Lot Qty'
              );
              if (!check.valid) {
                setErr(check.error);
                return;
              }
              if (isCompleted && isAdmin) {
                const okOverride = await confirmAction({
                  title: 'Admin Override — Final Inspection?',
                  message: `Confirm Admin Override for ${lot.reportNo}? Net delta (OK: ${lot.acceptedQty} -> ${ok}, Rej: ${lot.rejectedQty} -> ${rej}) will adjust FG stock & PRC and log ADMIN_OVERRIDE.`,
                  confirmLabel: 'Yes, Override',
                  cancelLabel: 'No, Cancel',
                  tone: 'warning',
                });
                if (!okOverride) {
                  return;
                }
              }
              setErr(null);
              setSaving(true);
              try {
                await onComplete(lot, roundQty(ok), roundQty(rej), remarks.trim(), isCompleted && isAdmin);
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Failed to complete FIR');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      {isCompleted && isAdmin && (
        <div className="p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/40 text-xs text-amber-700 dark:text-amber-300">
          <strong>Admin Override Mode:</strong> Only the net difference from previously credited OK ({lot.acceptedQty}) and Rej ({lot.rejectedQty}) will be applied.
        </div>
      )}
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs">
        <strong>{lot.productName}</strong> (PRC {lot.prcNo}) • Lot Qty: <span className="font-mono font-bold">{lot.inspectedQty}</span>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <Field label="Accepted (OK) Qty *" value={okQty} onChange={setOkQty} type="number" mono />
        <Field label="Rejected Qty" value={rejQty} onChange={setRejQty} type="number" mono />
      </div>
      <TextAreaField label="Final Inspection Notes" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

// ---------------- 8. GAUGE STOCK & QC CHALLAN MODALS ----------------
export const GaugeStockFormModal: React.FC<{
  open: boolean;
  editing: QcRecord | null;
  reportNo: string;
  onClose: () => void;
  onSave: (id: string | null, payload: Partial<QcRecord>) => Promise<void>;
}> = ({ open, editing, reportNo, onClose, onSave }) => {
  const existing = useMemo(() => parseQualityDetails(editing?.detailsJson), [editing]);
  const [gaugeCode, setGaugeCode] = useState(existing.gaugeCode || editing?.refDocNo || reportNo);
  const [gaugeName, setGaugeName] = useState(editing?.productName || '');
  const [category, setCategory] = useState(existing.category || 'Thread Plug Gauge');
  const [make, setMake] = useState(existing.make || 'Mitutoyo');
  const [leastCount, setLeastCount] = useState(existing.leastCount || '0.01 mm');
  const [mfgSrNo, setMfgSrNo] = useState(existing.mfgSrNo || '');
  const [freqMonths, setFreqMonths] = useState(String(existing.frequencyMonths ?? 12));
  const [calDate, setCalDate] = useState(existing.calDate || todayIsoDate());
  const [dueDate, setDueDate] = useState(existing.dueDate || computeNextDueDate(todayIsoDate(), 12));
  const [certNo, setCertNo] = useState(existing.certNo || '');
  const [subStatus, setSubStatus] = useState(editing?.subStatus || 'IN_STOCK');
  const [remarks, setRemarks] = useState(editing?.remarks || '');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    const sk = editing?.id || 'new';
    if (initSessionRef.current === sk) return;
    initSessionRef.current = sk;
    const det = parseQualityDetails(editing?.detailsJson);
    const baseCal = det.calDate || todayIsoDate();
    const baseFreq = det.frequencyMonths ?? 12;
    setGaugeCode(det.gaugeCode || editing?.refDocNo || reportNo);
    setGaugeName(editing?.productName || '');
    setCategory(det.category || 'Thread Plug Gauge');
    setMake(det.make || 'Mitutoyo');
    setLeastCount(det.leastCount || '0.01 mm');
    setMfgSrNo(det.mfgSrNo || '');
    setFreqMonths(String(baseFreq));
    setCalDate(baseCal);
    setDueDate(det.dueDate || computeNextDueDate(baseCal, baseFreq));
    setCertNo(det.certNo || '');
    setSubStatus(editing?.subStatus || 'IN_STOCK');
    setRemarks(editing?.remarks || '');
    setErr(null);
  }, [open, editing, reportNo]);

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={editing ? `Edit Gauge — ${gaugeCode}` : 'Add Gauge / Measuring Instrument'}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Save Gauge"
            onClick={async () => {
              if (!gaugeName.trim() || !gaugeCode.trim()) {
                setErr('Gauge Code and Name are required.');
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                const fm = Math.max(1, Number(freqMonths) || 12);
                const details: QualityDetails = {
                  ...existing,
                  gaugeCode: gaugeCode.trim(),
                  category: category.trim(),
                  make: make.trim(),
                  leastCount: leastCount.trim(),
                  mfgSrNo: mfgSrNo.trim(),
                  frequencyMonths: fm,
                  calDate,
                  dueDate: dueDate || computeNextDueDate(calDate, fm),
                  certNo: certNo.trim(),
                };
                await onSave(editing?.id || null, {
                  reportNo: editing?.reportNo || reportNo,
                  inspectionDate: calDate || todayIsoDate(),
                  qcModule: 'GAUGE_STOCK',
                  subStatus,
                  testCategory: 'GAUGE_STOCK',
                  testMethod: category.trim(),
                  refDocNo: gaugeCode.trim(),
                  productName: gaugeName.trim(),
                  inspectedQty: 1,
                  acceptedQty: subStatus === 'REJECTED' ? 0 : 1,
                  rejectedQty: subStatus === 'REJECTED' ? 1 : 0,
                  result: subStatus === 'REJECTED' ? 'FAIL' : 'PASS',
                  detailsJson: serializeQualityDetails(details),
                  remarks: remarks.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Save failed');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="Gauge Code *" value={gaugeCode} onChange={setGaugeCode} mono />
        <Field label="Gauge / Instrument Name *" value={gaugeName} onChange={setGaugeName} placeholder="e.g. Digital Vernier 0-150mm" />
        <Field label="Category" value={category} onChange={setCategory} />
        <Field label="Make / Brand" value={make} onChange={setMake} />
        <Field label="Least Count" value={leastCount} onChange={setLeastCount} />
        <Field label="Mfg Sr. No." value={mfgSrNo} onChange={setMfgSrNo} mono />
        <Field
          label="Cal. Date"
          value={calDate}
          onChange={(v) => {
            setCalDate(v);
            setDueDate(computeNextDueDate(v, Number(freqMonths) || 12));
          }}
          type="date"
        />
        <Field label="Frequency (Months)" value={freqMonths} onChange={(v) => { setFreqMonths(v); setDueDate(computeNextDueDate(calDate, Number(v) || 12)); }} type="number" />
        <Field label="Calibration Due Date" value={dueDate} onChange={setDueDate} type="date" />
        <Field label="Certificate No." value={certNo} onChange={setCertNo} mono />
        <SelectField
          label="Lifecycle Status"
          value={subStatus}
          options={['IN_STOCK', 'NEW_INWARD', 'ISSUED', 'IN_CALIBRATION', 'REJECTED', 'NON_USE']}
          onChange={setSubStatus}
        />
      </div>
      <TextAreaField label="Remarks" value={remarks} onChange={setRemarks} rows={2} />
    </Modal>
  );
};

export const GaugeSendChallanModal: React.FC<{
  gauge: QcRecord | null;
  challanNo: string;
  parties: PartyRecord[];
  employees: EmployeeRecord[];
  onClose: () => void;
  onSend: (payload: {
    gauge: QcRecord;
    challanNo: string;
    challanType: string;
    partyName: string;
    handoverTo: string;
    remark: string;
  }) => Promise<void>;
}> = ({ gauge, challanNo, parties, employees, onClose, onSend }) => {
  const [challanType, setChallanType] = useState(QC_CHALLAN_TYPES[0]);
  const [partyName, setPartyName] = useState('');
  const [handoverTo, setHandoverTo] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!gauge) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === gauge.id) return;
    initSessionRef.current = gauge.id;
    setChallanType(QC_CHALLAN_TYPES[0]);
    setPartyName('');
    setHandoverTo('');
    setRemark('');
    setErr(null);
  }, [gauge]);

  const partyOptions = useMemo(
    () => parties.map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.city || p.partyType })),
    [parties]
  );
  const empOptions = useMemo(
    () => employees.map((e) => ({ value: e.name, label: e.name, sublabel: e.department })),
    [employees]
  );

  if (!gauge) return null;

  return (
    <Modal
      open={Boolean(gauge)}
      onClose={() => !saving && onClose()}
      title={`Issue / Send Gauge via QC Challan — ${gauge.refDocNo || gauge.reportNo}`}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Generate QC Challan"
            onClick={async () => {
              if (!partyName.trim() && !handoverTo.trim()) {
                setErr('Select Calibration Lab / Vendor or Employee Handover.');
                return;
              }
              setErr(null);
              setSaving(true);
              try {
                await onSend({
                  gauge,
                  challanNo,
                  challanType,
                  partyName: partyName.trim() || handoverTo.trim(),
                  handoverTo: handoverTo.trim(),
                  remark: remark.trim(),
                });
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Failed to create QC Challan');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs">
        <strong>{gauge.productName}</strong> ({gauge.refDocNo})
      </div>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Field label="QC Challan No." value={challanNo} onChange={() => {}} mono />
        <SelectField label="Challan Type" value={challanType} options={QC_CHALLAN_TYPES} onChange={setChallanType} />
        <SearchableSelect label="Calibration Lab / Party" value={partyName} options={partyOptions} onChange={setPartyName} allowCustom placeholder="Search lab or vendor..." />
        <SearchableSelect label="Handover / Issue To" value={handoverTo} options={empOptions} onChange={setHandoverTo} allowCustom placeholder="Select operator / courier..." />
      </div>
      <TextAreaField label="Remarks" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};

export const CompleteQcChallanModal: React.FC<{
  challan: QcRecord | null;
  onClose: () => void;
  onComplete: (challan: QcRecord, certNo: string, calDate: string, dueDate: string, remark: string) => Promise<void>;
}> = ({ challan, onClose, onComplete }) => {
  const [certNo, setCertNo] = useState('');
  const [calDate, setCalDate] = useState(todayIsoDate());
  const [dueDate, setDueDate] = useState(computeNextDueDate(todayIsoDate(), 12));
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const initSessionRef = useRef<string | null>(null);

  useEffect(() => {
    if (!challan) {
      initSessionRef.current = null;
      return;
    }
    if (initSessionRef.current === challan.id) return;
    initSessionRef.current = challan.id;
    const today = todayIsoDate();
    setCertNo('');
    setCalDate(today);
    setDueDate(computeNextDueDate(today, 12));
    setRemark('');
    setErr(null);
  }, [challan]);

  if (!challan) return null;

  return (
    <Modal
      open={Boolean(challan)}
      onClose={() => !saving && onClose()}
      title={`Receive & Complete QC Challan — ${challan.reportNo}`}
      footer={
        <>
          <button type="button" disabled={saving} onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
          <SaveActionButton
            saving={saving}
            label="Complete & Return to Stock"
            onClick={async () => {
              setErr(null);
              setSaving(true);
              try {
                await onComplete(challan, certNo.trim(), calDate, dueDate, remark.trim());
                onClose();
              } catch (e) {
                setErr(e instanceof Error ? e.message : 'Failed to complete challan');
              } finally {
                setSaving(false);
              }
            }}
          />
        </>
      }
    >
      <InlineFormError message={err} />
      <div className="p-2.5 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs">
        <strong>{challan.productName}</strong> • Party: {challan.partyName || '-'}
      </div>
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <Field label="Calibration Cert. No." value={certNo} onChange={setCertNo} mono />
        <Field label="Calibration Date" value={calDate} onChange={(v) => { setCalDate(v); setDueDate(computeNextDueDate(v, 12)); }} type="date" />
        <Field label="Next Due Date" value={dueDate} onChange={setDueDate} type="date" />
      </div>
      <TextAreaField label="Completion Remarks" value={remark} onChange={setRemark} rows={2} />
    </Modal>
  );
};
