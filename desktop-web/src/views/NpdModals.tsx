import React, { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, CheckCircle2, Factory, Plus, RotateCcw, ShoppingCart, XCircle } from 'lucide-react';
import {
  Field,
  Modal,
  SaveActionButton,
  StatusBadge,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import {
  findEnquiryLinkedDocs,
  findMatchingNewEnquiryItems,
  formatNpdQty,
  isClosedLockedEnquiry,
  nextNfReasonCode,
  normNpdKey,
  validateNfReasonSave,
  validateNpdApproveDecision,
  validateNpdIndentHandoff,
  validateNpdRejectDecision,
  validateNpdReopenDecision,
  validateNpdSamplePrcHandoff,
  type NpdRbacCapabilities,
} from '../lib/npdValidation';
import { parseSalesLines, type SalesLineItem } from '../lib/salesHelpers';
import {
  type ConfigMasterRecord,
  type ItemRecord,
  type PrcRecord,
  type PurchaseDocRecord,
  type SalesDocRecord,
} from '../types/erp';

const LINE_STATUS_OPTS: Array<'PENDING' | 'FEASIBLE' | 'NOT_FEASIBLE'> = [
  'PENDING',
  'FEASIBLE',
  'NOT_FEASIBLE',
];

function toIsoDateInput(raw?: string): string {
  const s = String(raw || '').trim();
  if (!s) return '';
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s;
  const m = s.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
  if (m) return `${m[3]}-${m[2]}-${m[1]}`;
  return '';
}

export const NpdApproveModal: React.FC<{
  enquiry: SalesDocRecord | null;
  items: ItemRecord[];
  rbac: NpdRbacCapabilities;
  onClose: () => void;
  onConfirm: (payload: {
    note: string;
    promoteItems: boolean;
    lines: SalesLineItem[];
    targetDate: string;
    estLeadTimeDays: number;
    overrideReason: string;
  }) => Promise<boolean>;
}> = ({ enquiry, items, rbac, onClose, onConfirm }) => {
  const [lines, setLines] = useState<SalesLineItem[]>([]);
  const [note, setNote] = useState('');
  const [targetDate, setTargetDate] = useState('');
  const [overallLeadDays, setOverallLeadDays] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [promoteItems, setPromoteItems] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!enquiry) return;
    const parsed = parseSalesLines(enquiry.itemsJson).map((ln) => ({
      ...ln,
      feasibilityStatus: ln.feasibilityStatus || 'PENDING',
      estLeadTimeDays: Number(ln.estLeadTimeDays ?? 0),
      feasibilityNote: ln.feasibilityNote || '',
    }));
    setLines(parsed);
    setNote('');
    setTargetDate(toIsoDateInput(enquiry.deliveryDate));
    const maxLineLead = parsed.reduce((mx, l) => Math.max(mx, Number(l.estLeadTimeDays || 0)), 0);
    setOverallLeadDays(maxLineLead > 0 ? String(maxLineLead) : '');
    setOverrideReason('');
    setPromoteItems(true);
    setError('');
  }, [enquiry]);

  const matchingNewItems = useMemo(
    () => (enquiry ? findMatchingNewEnquiryItems(lines, items) : []),
    [enquiry, lines, items]
  );

  const isLocked = enquiry ? isClosedLockedEnquiry(enquiry) : false;

  const updateLine = (idx: number, patch: Partial<SalesLineItem>) => {
    setLines((prev) => prev.map((ln, i) => (i === idx ? { ...ln, ...patch } : ln)));
    setError('');
  };

  const validation = useMemo(() => {
    if (!enquiry) return { valid: false, errors: [], warnings: [] };
    return validateNpdApproveDecision({
      enquiry,
      lines,
      targetDate,
      estLeadTimeDays: Number(overallLeadDays || 0),
      overrideReason,
      rbac,
    });
  }, [enquiry, lines, targetDate, overallLeadDays, overrideReason, rbac]);

  const handleSubmit = async () => {
    if (!enquiry || submitting) return;
    if (!validation.valid) {
      setError(validation.errors[0] || 'Please fix validation errors before approving.');
      return;
    }
    setSubmitting(true);
    try {
      const ok = await onConfirm({
        note,
        promoteItems,
        lines,
        targetDate,
        estLeadTimeDays: Number(overallLeadDays || 0),
        overrideReason,
      });
      if (ok) onClose();
    } finally {
      setSubmitting(false);
    }
  };

  if (!enquiry) return null;

  return (
    <Modal
      open={Boolean(enquiry)}
      title={`NPD Feasibility Review — ${enquiry.docNo}`}
      subtitle={`Customer: ${enquiry.customerName} • Review per-line status, tooling cost, drawing receipt & lead time`}
      onClose={onClose}
      maxWidthClass="max-w-4xl"
    >
      <div className="space-y-4">
        {isLocked && (
          <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 p-3 text-xs text-amber-200 flex items-start gap-2">
            <AlertTriangle size={15} className="mt-0.5 shrink-0" />
            <div>
              This enquiry is <strong>{enquiry.status}</strong> (locked).{' '}
              {rbac.canReopenOrOverride
                ? 'As Admin, enter an override reason below to update feasibility.'
                : 'Only Admin can override a closed enquiry.'}
            </div>
          </div>
        )}

        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          <Field
            label="Target Completion Date"
            type="date"
            value={targetDate}
            onChange={(v) => {
              setTargetDate(v);
              setError('');
            }}
          />
          <Field
            label="Overall Est. Lead Time (Days)"
            type="number"
            value={overallLeadDays}
            onChange={(v) => {
              setOverallLeadDays(v);
              setError('');
            }}
            placeholder="e.g. 28"
          />
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <div className="text-xs font-bold uppercase tracking-wide text-[var(--gvpl-muted)]">
              Per-Line Feasibility &amp; Costing ({lines.length} line{lines.length === 1 ? '' : 's'})
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                className="text-[11px] font-semibold text-emerald-400 hover:underline"
                onClick={() => setLines((prev) => prev.map((l) => ({ ...l, feasibilityStatus: 'FEASIBLE' })))}
              >
                Mark All Feasible
              </button>
            </div>
          </div>

          <div className="max-h-72 overflow-y-auto space-y-2 pr-1">
            {lines.length === 0 ? (
              <div className="text-xs text-[var(--gvpl-muted)] rounded-xl border border-[var(--gvpl-border)] p-3">
                No line items found on this enquiry.
              </div>
            ) : (
              lines.map((ln, idx) => (
                <div
                  key={`${ln.itemId || ln.itemName}-${idx}`}
                  className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-surface-2)] p-3 space-y-2"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="text-xs font-bold text-[var(--gvpl-text)]">
                        {idx + 1}. {ln.itemName}
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-muted)]">
                        Qty: {formatNpdQty(ln.qty)} {ln.uom || 'NOS'}
                        {ln.materialGrade ? ` • ${ln.materialGrade}` : ''}
                        {ln.partDrgNo ? ` • Drg: ${ln.partDrgNo}` : ''}
                      </div>
                    </div>
                    <div className="flex items-center gap-1">
                      {LINE_STATUS_OPTS.map((st) => {
                        const active = (ln.feasibilityStatus || 'PENDING') === st;
                        return (
                          <button
                            key={st}
                            type="button"
                            onClick={() => updateLine(idx, { feasibilityStatus: st })}
                            className={`px-2 py-1 rounded-lg text-[10px] font-bold border transition ${
                              active
                                ? st === 'FEASIBLE'
                                  ? 'bg-emerald-600 text-white border-emerald-500'
                                  : st === 'NOT_FEASIBLE'
                                  ? 'bg-rose-600 text-white border-rose-500'
                                  : 'bg-amber-600 text-white border-amber-500'
                                : 'bg-transparent text-[var(--gvpl-muted)] border-[var(--gvpl-border)]'
                            }`}
                          >
                            {st === 'NOT_FEASIBLE' ? 'NOT FEAS.' : st}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                  <div className="grid grid-cols-2 md:grid-cols-5 gap-2">
                    <Field
                      label="Tooling Cost (₹)"
                      type="number"
                      value={String(ln.toolCost ?? 0)}
                      onChange={(v) => updateLine(idx, { toolCost: Number(v) })}
                    />
                    <Field
                      label="Lead Time (d)"
                      type="number"
                      value={String(ln.estLeadTimeDays ?? 0)}
                      onChange={(v) => updateLine(idx, { estLeadTimeDays: Number(v) })}
                    />
                    <label className="block space-y-1">
                      <span className="text-[11px] font-semibold text-[var(--gvpl-muted)]">Drawing Recd?</span>
                      <select
                        value={ln.drawingReceipt || 'NO'}
                        onChange={(e) =>
                          updateLine(idx, { drawingReceipt: e.target.value === 'YES' ? 'YES' : 'NO' })
                        }
                        className="gvpl-input h-9 text-xs"
                      >
                        <option value="YES">YES</option>
                        <option value="NO">NO</option>
                      </select>
                    </label>
                    <Field
                      label="Rev No"
                      value={ln.revisionNo || ''}
                      onChange={(v) => updateLine(idx, { revisionNo: v })}
                      placeholder="R0"
                    />
                    <Field
                      label="Line Note"
                      value={ln.feasibilityNote || ''}
                      onChange={(v) => updateLine(idx, { feasibilityNote: v })}
                      placeholder="Process / tooling note"
                    />
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        <TextAreaField
          label="Engineering / Overall Feasibility Note"
          value={note}
          onChange={setNote}
          placeholder="Manufacturing route, die/fixture plan, testing notes, special tolerances..."
          rows={2}
        />

        {isLocked && rbac.canReopenOrOverride && (
          <Field
            label="Admin Override Reason *"
            value={overrideReason}
            onChange={(v) => {
              setOverrideReason(v);
              setError('');
            }}
            placeholder="Why are you overriding this closed enquiry?"
          />
        )}

        {matchingNewItems.length > 0 && (
          <label className="flex items-start gap-2.5 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 cursor-pointer">
            <input
              type="checkbox"
              checked={promoteItems}
              onChange={(e) => setPromoteItems(e.target.checked)}
              className="mt-0.5"
            />
            <div className="text-xs">
              <div className="font-bold text-amber-200">
                Promote {matchingNewItems.length} New Enquiry Item(s) to Existing Item Master
              </div>
              <div className="text-[var(--gvpl-muted)] mt-0.5">
                {matchingNewItems.map((it) => it.itemName).join(', ')}
              </div>
            </div>
          </label>
        )}

        {validation.warnings.length > 0 && (
          <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs text-amber-200">
            {validation.warnings[0]}
          </div>
        )}
        {error && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-300 font-semibold">
            {error}
          </div>
        )}

        <div className="flex justify-end gap-2 pt-2">
          <button type="button" className="gvpl-btn gvpl-btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <SaveActionButton
            saving={submitting}
            onClick={() => {
              if (!rbac.canDecideNpd) {
                setError('Access denied: NPD Approve or Modify permission required.');
                return;
              }
              handleSubmit();
            }}
            label="Approve & Mark Feasible"
            savingLabel="Approving..."
          />
        </div>
      </div>
    </Modal>
  );
};

export const NpdRejectModal: React.FC<{
  enquiry: SalesDocRecord | null;
  nfReasonOptions: SearchableOption[];
  configMasters: ConfigMasterRecord[];
  salesDocs: SalesDocRecord[];
  prcs: PrcRecord[];
  rbac: NpdRbacCapabilities;
  onAddNfReason: (code: string, name: string) => Promise<boolean>;
  onClose: () => void;
  onConfirm: (payload: { reason: string; details: string; overrideReason: string }) => Promise<boolean>;
}> = ({
  enquiry,
  nfReasonOptions,
  configMasters,
  salesDocs,
  prcs,
  rbac,
  onAddNfReason,
  onClose,
  onConfirm,
}) => {
  const [reason, setReason] = useState('');
  const [details, setDetails] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [addOpen, setAddOpen] = useState(false);
  const [newCode, setNewCode] = useState('');
  const [newName, setNewName] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!enquiry) return;
    setReason(nfReasonOptions[0]?.value || '');
    setDetails('');
    setOverrideReason('');
    setAddOpen(false);
    setNewCode(nextNfReasonCode(configMasters));
    setNewName('');
    setError('');
  }, [enquiry]);

  const links = useMemo(
    () => (enquiry ? findEnquiryLinkedDocs({ enquiry, salesDocs, prcs, purchaseDocs: [] }) : null),
    [enquiry, salesDocs, prcs]
  );

  const needsOverride = Boolean(
    enquiry &&
      (isClosedLockedEnquiry(enquiry) ||
        Boolean(links?.activeQuotation) ||
        (links?.activeSamplePrcs.length || 0) > 0)
  );

  const handleSaveReason = async () => {
    const check = validateNfReasonSave({
      code: newCode,
      name: newName,
      configMasters,
      rbac,
    });
    if (!check.valid) {
      setError(check.errors[0] || 'Invalid NF reason.');
      return;
    }
    const cleanCode = newCode.trim() || nextNfReasonCode(configMasters);
    const cleanName = newName.trim();
    const ok = await onAddNfReason(cleanCode, cleanName);
    if (ok) {
      setReason(`${cleanCode} — ${cleanName}`);
      setNewName('');
      setNewCode(nextNfReasonCode(configMasters));
      setAddOpen(false);
      setError('');
    }
  };

  const handleSubmit = async () => {
    if (!enquiry || submitting) return;
    const check = validateNpdRejectDecision({
      enquiry,
      reason,
      salesDocs,
      prcs,
      overrideReason,
      rbac,
    });
    if (!check.valid) {
      setError(check.errors[0] || 'Rejection blocked by validation.');
      return;
    }
    setSubmitting(true);
    try {
      const ok = await onConfirm({ reason, details, overrideReason });
      if (ok) onClose();
    } finally {
      setSubmitting(false);
    }
  };

  if (!enquiry) return null;

  return (
    <Modal
      open={Boolean(enquiry)}
      title={`Reject / Non-Feasible — ${enquiry.docNo}`}
      subtitle={`Customer: ${enquiry.customerName} • Record Non-Feasibility Reason (NF)`}
      onClose={onClose}
      maxWidthClass="max-w-lg"
    >
      <div className="space-y-4">
        {needsOverride && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-500/10 p-3 text-xs text-rose-200 flex items-start gap-2">
            <AlertTriangle size={15} className="mt-0.5 shrink-0" />
            <div>
              {links?.activeQuotation && <div>Active Quotation: <strong>{links.activeQuotation.docNo}</strong></div>}
              {(links?.activeSamplePrcs.length || 0) > 0 && (
                <div>
                  Active Sample PRC: <strong>{links?.activeSamplePrcs.map((p) => p.prcNo).join(', ')}</strong>
                </div>
              )}
              {isClosedLockedEnquiry(enquiry) && <div>Status is locked: <strong>{enquiry.status}</strong></div>}
              <div className="mt-1">
                {rbac.canReopenOrOverride
                  ? 'Admin override reason is required to reject this enquiry.'
                  : 'Only Admin can reject an enquiry with locked or active downstream records.'}
              </div>
            </div>
          </div>
        )}

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-[var(--gvpl-muted)]">Non-Feasibility Reason *</span>
            {rbac.canManageNfReasons && (
              <button
                type="button"
                className="text-xs font-semibold text-[var(--gvpl-primary)] inline-flex items-center gap-1"
                onClick={() => {
                  setAddOpen((v) => !v);
                  if (!addOpen) setNewCode(nextNfReasonCode(configMasters));
                }}
              >
                <Plus size={12} /> Add Reason
              </button>
            )}
          </div>
          <SearchableSelect
            value={reason}
            options={nfReasonOptions}
            onChange={(val) => {
              setReason(val);
              setError('');
            }}
            placeholder="Select Non-Feasibility Reason..."
          />
          {addOpen && (
            <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-surface-2)] p-3 space-y-2">
              <div className="grid grid-cols-3 gap-2">
                <Field label="Code" value={newCode} onChange={setNewCode} placeholder="NF - 005" />
                <div className="col-span-2">
                  <Field
                    label="Reason Description *"
                    value={newName}
                    onChange={setNewName}
                    placeholder="e.g. Forging die unavailable"
                  />
                </div>
              </div>
              <div className="flex justify-end">
                <button type="button" className="gvpl-btn gvpl-btn-primary text-xs" onClick={handleSaveReason}>
                  Save NF Reason
                </button>
              </div>
            </div>
          )}
        </div>

        <TextAreaField
          label="Engineering Remarks / Justification"
          value={details}
          onChange={setDetails}
          placeholder="Optional tolerance, material, or machine constraint details..."
          rows={3}
        />

        {needsOverride && rbac.canReopenOrOverride && (
          <Field
            label="Admin Override Reason *"
            value={overrideReason}
            onChange={(v) => {
              setOverrideReason(v);
              setError('');
            }}
            placeholder="Mandatory reason to override downstream lock"
          />
        )}

        {error && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-300 font-semibold">
            {error}
          </div>
        )}

        <div className="flex justify-end gap-2 pt-2">
          <button type="button" className="gvpl-btn gvpl-btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button
            type="button"
            disabled={submitting || !rbac.canDecideNpd}
            onClick={handleSubmit}
            className="gvpl-btn bg-rose-600 hover:bg-rose-500 text-white disabled:opacity-50"
          >
            <XCircle size={15} /> {submitting ? 'Rejecting...' : 'Confirm Not Feasible'}
          </button>
        </div>
      </div>
    </Modal>
  );
};

export const NpdReopenModal: React.FC<{
  enquiry: SalesDocRecord | null;
  rbac: NpdRbacCapabilities;
  onClose: () => void;
  onConfirm: (reason: string) => Promise<boolean>;
}> = ({ enquiry, rbac, onClose, onConfirm }) => {
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setReason('');
    setError('');
  }, [enquiry]);

  if (!enquiry) return null;

  const handleSubmit = async () => {
    if (submitting) return;
    const check = validateNpdReopenDecision({ enquiry, reopenReason: reason, rbac });
    if (!check.valid) {
      setError(check.errors[0] || 'Cannot reopen enquiry.');
      return;
    }
    setSubmitting(true);
    try {
      const ok = await onConfirm(reason.trim());
      if (ok) onClose();
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      open={Boolean(enquiry)}
      title={`Reopen NPD Enquiry — ${enquiry.docNo}`}
      subtitle="Admin Action • Resets enquiry and line statuses back to PENDING for fresh review"
      onClose={onClose}
      maxWidthClass="max-w-md"
    >
      <div className="space-y-4">
        <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-200 flex items-start gap-2">
          <RotateCcw size={14} className="mt-0.5 shrink-0" />
          <div>
            Current status: <strong>{enquiry.feasibleStatus}</strong> / <strong>{enquiry.status}</strong>. All
            lines will reset to <strong>PENDING</strong> and this reopen reason will be logged in audit history.
          </div>
        </div>
        <TextAreaField
          label="Reopen Reason * (min 3 chars)"
          value={reason}
          onChange={(v) => {
            setReason(v);
            setError('');
          }}
          placeholder="e.g. Customer revised drawing Rev R2; re-evaluate feasibility."
          rows={3}
        />
        {error && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-300 font-semibold">
            {error}
          </div>
        )}
        <div className="flex justify-end gap-2">
          <button type="button" className="gvpl-btn gvpl-btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button
            type="button"
            disabled={submitting || !rbac.canReopenOrOverride}
            onClick={handleSubmit}
            className="gvpl-btn gvpl-btn-primary disabled:opacity-50"
          >
            <RotateCcw size={14} /> {submitting ? 'Reopening...' : 'Reopen to Pending'}
          </button>
        </div>
      </div>
    </Modal>
  );
};

export const NpdHandoffLinePickerModal: React.FC<{
  mode: 'SAMPLE_PRC' | 'INDENT';
  enquiry: SalesDocRecord | null;
  prcs: PrcRecord[];
  purchaseDocs: PurchaseDocRecord[];
  rbac: NpdRbacCapabilities;
  onClose: () => void;
  onConfirm: (line: SalesLineItem, qty: number) => boolean;
}> = ({ mode, enquiry, prcs, purchaseDocs, rbac, onClose, onConfirm }) => {
  const lines = useMemo(() => (enquiry ? parseSalesLines(enquiry.itemsJson) : []), [enquiry]);
  const [selectedIdx, setSelectedIdx] = useState(0);
  const [qtyStr, setQtyStr] = useState('1');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!enquiry) return;
    const firstFeasibleIdx = lines.findIndex((l) => l.feasibilityStatus !== 'NOT_FEASIBLE');
    const initialIdx = firstFeasibleIdx >= 0 ? firstFeasibleIdx : 0;
    setSelectedIdx(initialIdx);
    const firstQty = lines[initialIdx]?.qty || 1;
    setQtyStr(String(firstQty > 0 ? firstQty : 1));
    setError('');
  }, [enquiry, lines]);

  if (!enquiry) return null;

  const selectedLine = lines[selectedIdx];
  const qty = Number(qtyStr);

  const checkLineBlocked = (line: SalesLineItem): string | null => {
    const res =
      mode === 'SAMPLE_PRC'
        ? validateNpdSamplePrcHandoff({ enquiry, itemName: line.itemName, qty: line.qty || 1, prcs, rbac })
        : validateNpdIndentHandoff({ enquiry, itemName: line.itemName, qty: line.qty || 1, purchaseDocs, rbac });
    return res.valid ? null : res.errors[0] || 'Blocked';
  };

  const handleSubmit = () => {
    if (!selectedLine) {
      setError('Select an enquiry line item.');
      return;
    }
    const res =
      mode === 'SAMPLE_PRC'
        ? validateNpdSamplePrcHandoff({ enquiry, itemName: selectedLine.itemName, qty, prcs, rbac })
        : validateNpdIndentHandoff({ enquiry, itemName: selectedLine.itemName, qty, purchaseDocs, rbac });
    if (!res.valid) {
      setError(res.errors[0] || 'Handoff blocked.');
      return;
    }
    const ok = onConfirm(selectedLine, qty);
    if (ok) onClose();
  };

  const isPrc = mode === 'SAMPLE_PRC';

  return (
    <Modal
      open={Boolean(enquiry)}
      title={isPrc ? `Raise Sample PRC (NPD) — ${enquiry.docNo}` : `Raise Purchase Indent — ${enquiry.docNo}`}
      subtitle={`Customer: ${enquiry.customerName} • Choose line item and quantity`}
      onClose={onClose}
      maxWidthClass="max-w-xl"
    >
      <div className="space-y-4">
        <div className="space-y-2 max-h-64 overflow-y-auto pr-1">
          {lines.length === 0 ? (
            <div className="text-xs text-[var(--gvpl-muted)] p-3 rounded-xl border border-[var(--gvpl-border)]">
              No enquiry lines available.
            </div>
          ) : (
            lines.map((ln, idx) => {
              const selected = idx === selectedIdx;
              const blockReason = checkLineBlocked(ln);
              return (
                <button
                  key={`${ln.itemId || normNpdKey(ln.itemName)}-${idx}`}
                  type="button"
                  onClick={() => {
                    setSelectedIdx(idx);
                    setQtyStr(String(ln.qty > 0 ? ln.qty : 1));
                    setError('');
                  }}
                  className={`w-full text-left rounded-xl border p-3 transition ${
                    selected
                      ? 'border-[var(--gvpl-primary)] bg-[var(--gvpl-primary)]/10'
                      : 'border-[var(--gvpl-border)] bg-[var(--gvpl-surface-2)] hover:border-[var(--gvpl-primary)]/50'
                  }`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="text-xs font-bold text-[var(--gvpl-text)]">
                        {idx + 1}. {ln.itemName}
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-muted)] mt-0.5">
                        Enquiry Qty: {formatNpdQty(ln.qty)} {ln.uom || 'NOS'} • Drg: {ln.drawingReceipt || 'NO'}
                        {Number(ln.toolCost || 0) > 0 ? ` • Tool: ₹${ln.toolCost}` : ''}
                      </div>
                    </div>
                    <StatusBadge label={ln.feasibilityStatus || 'PENDING'} />
                  </div>
                  {blockReason && (
                    <div className="mt-1.5 text-[11px] text-rose-400 font-semibold flex items-center gap-1">
                      <AlertTriangle size={12} /> {blockReason}
                    </div>
                  )}
                </button>
              );
            })
          )}
        </div>

        <Field
          label={isPrc ? 'Sample PRC Quantity *' : 'Purchase Indent Quantity *'}
          type="number"
          value={qtyStr}
          onChange={(v) => {
            setQtyStr(v);
            setError('');
          }}
          placeholder="e.g. 2"
        />

        {error && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-300 font-semibold">
            {error}
          </div>
        )}

        <div className="flex justify-end gap-2 pt-2">
          <button type="button" className="gvpl-btn gvpl-btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button
            type="button"
            onClick={handleSubmit}
            disabled={!selectedLine}
            className="gvpl-btn gvpl-btn-primary disabled:opacity-50"
          >
            {isPrc ? <Factory size={14} /> : <ShoppingCart size={14} />}
            {isPrc ? 'Open Sample PRC Draft' : 'Open Purchase Indent Draft'}
          </button>
        </div>
      </div>
    </Modal>
  );
};

export const NpdReadOnlyBanner: React.FC<{ visible: boolean }> = ({ visible }) => {
  if (!visible) return null;
  return (
    <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-200 flex items-center gap-2">
      <CheckCircle2 size={14} className="shrink-0" />
      <span>
        <strong>Read-Only View:</strong> You need NPD Approve or Modify permission to accept, reject, promote items, or
        add NF reasons. Admin permission is required to reopen closed enquiries.
      </span>
    </div>
  );
};
