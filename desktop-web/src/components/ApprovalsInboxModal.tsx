import React, { useMemo, useState } from 'react';
import { Check, ClipboardCheck, Filter, ShieldAlert, X } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  buildApprovalsInboxItems,
  type ApprovalInboxCategory,
  type ApprovalInboxItem,
} from '../lib/enterpriseUpgradeEngine';
import { Modal, StatusBadge } from './UiPrimitives';

const CATEGORY_TABS: ReadonlyArray<{ id: ApprovalInboxCategory; label: string }> = [
  { id: 'ALL', label: 'All' },
  { id: 'SALES_ORDER', label: 'Sales Orders' },
  { id: 'MRP_RUN', label: 'MRP Runs' },
  { id: 'PURCHASE', label: 'PR / PO' },
  { id: 'GRN_IQC', label: 'GRN / IQC' },
  { id: 'MR_MIV', label: 'MR / MIV' },
  { id: 'SUBCONTRACT', label: 'Subcontract' },
  { id: 'QC_SERIAL', label: 'QC Serials' },
  { id: 'SALES_INVOICE', label: 'Invoices' },
];

export const ApprovalsInboxModal: React.FC<{
  open: boolean;
  onClose: () => void;
}> = ({ open, onClose }) => {
  const {
    allSalesDocs,
    bomDefinitions,
    allPurchaseDocs,
    allStoreTxns,
    allOutsourceChallans,
    allQcRecords,
    allFinanceVouchers,
    webAppSettings,
    updateWebAppSettings,
    approveInboxItem,
    rejectInboxItem,
    isAdmin,
  } = useErp();

  const [category, setCategory] = useState<ApprovalInboxCategory>('ALL');
  const [search, setSearch] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [rejectTarget, setRejectTarget] = useState<ApprovalInboxItem | null>(null);
  const [rejectReason, setRejectReason] = useState('');
  const [rejectError, setRejectError] = useState('');

  const allItems = useMemo(
    () =>
      buildApprovalsInboxItems({
        salesDocs: allSalesDocs,
        bomDefinitions,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        financeVouchers: allFinanceVouchers,
      }),
    [
      allSalesDocs,
      bomDefinitions,
      allPurchaseDocs,
      allStoreTxns,
      allOutsourceChallans,
      allQcRecords,
      allFinanceVouchers,
    ]
  );

  const countsByCategory = useMemo(() => {
    const counts: Record<string, number> = { ALL: allItems.length };
    allItems.forEach((it) => {
      counts[it.category] = (counts[it.category] || 0) + 1;
    });
    return counts;
  }, [allItems]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return allItems.filter((it) => {
      if (category !== 'ALL' && it.category !== category) return false;
      if (!q) return true;
      return `${it.docNo} ${it.title} ${it.subtitle} ${it.salesOrderRef} ${it.mrpRef} ${it.requestedBy}`
        .toLowerCase()
        .includes(q);
    });
  }, [allItems, category, search]);

  const isApproverMode = webAppSettings.activeOperatorMode === 'APPROVER' || isAdmin;

  const handleApprove = async (item: ApprovalInboxItem) => {
    if (busyId) return;
    setBusyId(item.id);
    try {
      await approveInboxItem(item, 'Approved via Maker-Checker Inbox');
    } finally {
      setBusyId(null);
    }
  };

  const handleConfirmReject = async () => {
    if (!rejectTarget || busyId) return;
    const reason = rejectReason.trim();
    if (!reason) {
      setRejectError('A rejection reason is mandatory.');
      return;
    }
    setBusyId(rejectTarget.id);
    setRejectError('');
    try {
      await rejectInboxItem(rejectTarget, reason);
      setRejectTarget(null);
      setRejectReason('');
    } finally {
      setBusyId(null);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={onClose}
        title={`Approvals Inbox (${allItems.length} Pending)`}
        subtitle={`Operator Mode: ${webAppSettings.activeOperatorMode} | Strict Maker-Checker: ${
          webAppSettings.strictMakerCheckerEnabled ? 'ON (Checker sign-off required)' : 'Auto-Approve'
        }`}
        maxWidthClass="max-w-5xl"
      >
        <div className="space-y-3 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            <div className="flex items-center gap-2 flex-wrap">
              <span className="font-semibold text-[var(--gvpl-text-sec)] flex items-center gap-1">
                <Filter className="w-3.5 h-3.5" /> Role Mode:
              </span>
              {(['MAKER', 'APPROVER'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => updateWebAppSettings({ activeOperatorMode: m })}
                  className={`px-2.5 py-1 rounded text-[11px] font-bold border ${
                    webAppSettings.activeOperatorMode === m
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {m}
                </button>
              ))}
            </div>
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filter by Doc No, SO Ref, Party, Heat, Requester..."
              className="w-full sm:w-72 px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs"
            />
          </div>

          <div className="flex flex-wrap gap-1.5">
            {CATEGORY_TABS.map((t) => {
              const cnt = countsByCategory[t.id] || 0;
              const active = category === t.id;
              return (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setCategory(t.id)}
                  className={`px-2.5 py-1.5 rounded-md text-[11px] font-semibold border transition ${
                    active
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
                  }`}
                >
                  {t.label} ({cnt})
                </button>
              );
            })}
          </div>

          {!isApproverMode && (
            <div className="p-2.5 rounded-lg border border-amber-400/50 bg-amber-500/10 text-amber-800 dark:text-amber-200 flex items-center gap-2">
              <ShieldAlert className="w-4 h-4 shrink-0" />
              <span>
                You are currently in <b>MAKER</b> mode. Switch Operator Mode to <b>APPROVER</b> (or ask an Admin) to authorize or reject pending entries.
              </span>
            </div>
          )}

          <div className="max-h-[55vh] overflow-y-auto space-y-2 pr-1">
            {filtered.length === 0 ? (
              <div className="py-10 text-center text-[var(--gvpl-text-meta)] border border-dashed border-[var(--gvpl-border)] rounded-lg">
                <ClipboardCheck className="w-7 h-7 mx-auto mb-2 opacity-50" />
                No pending approvals in this category.
              </div>
            ) : (
              filtered.map((item) => (
                <div
                  key={`${item.collectionName}:${item.id}`}
                  className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="space-y-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="px-1.5 py-0.5 rounded bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] font-mono text-[10px] font-bold">
                        {item.category.replace('_', ' ')}
                      </span>
                      <span className="font-bold text-[var(--gvpl-text)] truncate">{item.title}</span>
                      <StatusBadge label={item.statusLabel} />
                    </div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">{item.subtitle}</div>
                    <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)] flex flex-wrap gap-3">
                      <span>Date: {item.docDate || '-'}</span>
                      <span>Val / Qty: {item.qtyOrAmountLabel}</span>
                      {item.salesOrderRef && <span>SO: {item.salesOrderRef}</span>}
                      {item.mrpRef && <span>MRP: {item.mrpRef}</span>}
                      <span>By: {item.requestedBy}</span>
                    </div>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      type="button"
                      disabled={!isApproverMode || busyId === item.id}
                      onClick={() => void handleApprove(item)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-emerald-600 hover:bg-emerald-700 text-white text-[11px] font-bold disabled:opacity-50"
                    >
                      <Check className="w-3.5 h-3.5" />
                      {busyId === item.id ? 'Working...' : 'Approve'}
                    </button>
                    <button
                      type="button"
                      disabled={!isApproverMode || busyId === item.id}
                      onClick={() => {
                        setRejectTarget(item);
                        setRejectReason('');
                        setRejectError('');
                      }}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md border border-rose-500/50 text-rose-600 dark:text-rose-300 hover:bg-rose-500/10 text-[11px] font-bold disabled:opacity-50"
                    >
                      <X className="w-3.5 h-3.5" />
                      Reject
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </Modal>

      <Modal
        open={rejectTarget !== null}
        onClose={() => !busyId && setRejectTarget(null)}
        title={`Reject ${rejectTarget?.docNo || ''}`}
        subtitle={rejectTarget?.title}
        maxWidthClass="max-w-md"
      >
        <div className="space-y-3 text-xs">
          {rejectError && (
            <div className="p-2 rounded border border-rose-400 bg-rose-50 text-rose-700 dark:bg-rose-950/40 dark:text-rose-200">
              {rejectError}
            </div>
          )}
          <div className="text-[var(--gvpl-text-sec)]">
            Provide a mandatory rejection reason. This will update the approval status and record an audit trail entry.
          </div>
          <textarea
            rows={3}
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
            placeholder="Enter rejection reason..."
            className="w-full px-2.5 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs"
          />
          <div className="flex justify-end gap-2">
            <button
              type="button"
              disabled={Boolean(busyId)}
              onClick={() => setRejectTarget(null)}
              className="px-3 py-1.5 rounded-md border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={Boolean(busyId)}
              onClick={() => void handleConfirmReject()}
              className="px-3.5 py-1.5 rounded-md bg-rose-600 hover:bg-rose-700 text-white font-bold disabled:opacity-50"
            >
              {busyId ? 'Rejecting...' : 'Confirm Reject'}
            </button>
          </div>
        </div>
      </Modal>
    </>
  );
};
