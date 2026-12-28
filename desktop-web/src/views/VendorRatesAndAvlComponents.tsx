import React, { useMemo, useState } from 'react';
import { Award, Edit2, Plus, Power, Trash2, X } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, DataGrid, Modal, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { computeVendorScorecards, type VendorScorecard } from '../lib/phase3Engines';
import { validateVendorRateContract } from '../lib/purchaseValidation';
import { FIRESTORE_COLLECTIONS, type VendorRateRecord } from '../types/erp';

const fmt = (n: number) =>
  Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const VendorRateContractsModal: React.FC<{ open: boolean; onClose: () => void }> = ({ open, onClose }) => {
  const {
    vendorRates,
    parties,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();

  const canWriteRate = isAdmin || canWriteModule('Purchase') || canWriteModule('Production');
  const canModifyRate = isAdmin || canModifyModule('Purchase') || canModifyModule('Production');
  const canDeleteRate = isAdmin || canDeleteModule('Purchase') || canDeleteModule('Production');

  const [editingRate, setEditingRate] = useState<VendorRateRecord | null>(null);
  const [vendorName, setVendorName] = useState('');
  const [processName, setProcessName] = useState('CNC Turning');
  const [itemName, setItemName] = useState('');
  const [uom, setUom] = useState('NOS');
  const [contractRate, setContractRate] = useState('85');
  const [scrapAllowancePct, setScrapAllowancePct] = useState('2');
  const [validFrom, setValidFrom] = useState(todayIsoDate());
  const [validTo, setValidTo] = useState('2027-03-31');
  const [status, setStatus] = useState<'ACTIVE' | 'INACTIVE'>('ACTIVE');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const vendorNames = useMemo(
    () => parties.filter((p) => ['VENDOR', 'SUPPLIER', 'BOTH'].includes(p.partyType)).map((p) => p.companyName),
    [parties]
  );

  const resetForm = () => {
    setEditingRate(null);
    setVendorName('');
    setProcessName('CNC Turning');
    setItemName('');
    setUom('NOS');
    setContractRate('85');
    setScrapAllowancePct('2');
    setValidFrom(todayIsoDate());
    setValidTo('2027-03-31');
    setStatus('ACTIVE');
    setRemark('');
    setError(null);
  };

  const loadForEdit = (r: VendorRateRecord) => {
    setEditingRate(r);
    setVendorName(r.vendorName);
    setProcessName(r.processName);
    setItemName(r.itemName);
    setUom(r.uom || 'NOS');
    setContractRate(String(r.contractRate));
    setScrapAllowancePct(String(r.scrapAllowancePct));
    setValidFrom(r.validFrom || todayIsoDate());
    setValidTo(r.validTo || '');
    setStatus(r.status === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE');
    setRemark(r.remark || '');
    setError(null);
  };

  const handleSave = async () => {
    setError(null);
    const check = validateVendorRateContract({
      raw: {
        vendorName,
        processName,
        itemName,
        uom,
        contractRate: Number(contractRate),
        scrapAllowancePct: Number(scrapAllowancePct),
        validFrom,
        validTo,
        status,
        remark,
      },
      contractRateText: contractRate,
      scrapPctText: scrapAllowancePct,
      editingId: editingRate?.id || null,
      existingRates: vendorRates,
    });
    if (!check.isValid) {
      setError(check.hardErrors.join(' '));
      notify(check.hardErrors[0], 'error');
      return;
    }
    if (check.softWarnings.length > 0) {
      notify(check.softWarnings[0], 'info');
    }
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.VENDOR_RATES,
        editingRate ? editingRate.id : null,
        check.normalized,
        'Vendor Rate Contract',
        `${check.normalized.vendorName} - ${check.normalized.processName}`
      );
      resetForm();
    } finally {
      setSaving(false);
    }
  };

  const toggleRateStatus = async (r: VendorRateRecord) => {
    const nextStatus = r.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.VENDOR_RATES,
        r.id,
        {
          vendorName: r.vendorName,
          processName: r.processName,
          itemName: r.itemName,
          uom: r.uom,
          contractRate: r.contractRate,
          scrapAllowancePct: r.scrapAllowancePct,
          validFrom: r.validFrom,
          validTo: r.validTo,
          status: nextStatus,
          remark: r.remark,
        },
        'Vendor Rate Contract',
        `${r.vendorName} (${nextStatus})`
      );
    } catch {
      // handled by context toast
    }
  };

  const canShowForm = editingRate ? canModifyRate : canWriteRate;

  return (
    <Modal
      open={open}
      onClose={() => {
        resetForm();
        onClose();
      }}
      title={`Vendor Rate Contracts (${vendorRates.length})`}
      maxWidthClass="max-w-3xl"
    >
      <div className="space-y-4">
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          Define approved job-work contract rates per Vendor &amp; Process. Clicking <strong>Job-Work Bill</strong> on any Outsource Challan auto-applies the active contract rate (HSN 998898, 12% GST).
        </p>

        {canShowForm && (
          <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
            <div className="flex items-center justify-between">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">
                {editingRate ? `Edit Rate Contract: ${editingRate.vendorName}` : 'Add Vendor Rate Contract'}
              </div>
              {editingRate && (
                <button
                  type="button"
                  onClick={resetForm}
                  className="inline-flex items-center gap-1 text-[11px] font-semibold text-rose-600 hover:underline"
                >
                  <X className="w-3 h-3" /> Cancel Edit
                </button>
              )}
            </div>
            {error && (
              <div className="px-2.5 py-1.5 rounded bg-rose-500/10 border border-rose-500/30 text-[11px] font-semibold text-rose-600">
                {error}
              </div>
            )}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
              <input
                list="gvpl_vendor_rate_parties"
                value={vendorName}
                onChange={(e) => setVendorName(e.target.value)}
                placeholder="Vendor / Job-Worker Name *"
                className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <datalist id="gvpl_vendor_rate_parties">
                {vendorNames.map((n) => (
                  <option key={n} value={n} />
                ))}
              </datalist>
              <input
                value={processName}
                onChange={(e) => setProcessName(e.target.value)}
                placeholder="Process (e.g. CNC Turning, Forging) *"
                className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <input
                value={itemName}
                onChange={(e) => setItemName(e.target.value)}
                placeholder="Valve / Component (optional)"
                className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <input
                type="number"
                value={contractRate}
                onChange={(e) => setContractRate(e.target.value)}
                placeholder="Contract Rate (INR)"
                className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <div className="flex gap-2">
                <input
                  value={uom}
                  onChange={(e) => setUom(e.target.value)}
                  placeholder="UOM"
                  className="w-1/2 px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
                <input
                  type="number"
                  value={scrapAllowancePct}
                  onChange={(e) => setScrapAllowancePct(e.target.value)}
                  placeholder="Scrap %"
                  className="w-1/2 px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
              <div className="flex gap-2">
                <input
                  type="date"
                  value={validFrom}
                  onChange={(e) => setValidFrom(e.target.value)}
                  className="w-1/2 px-2 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
                <input
                  type="date"
                  value={validTo}
                  onChange={(e) => setValidTo(e.target.value)}
                  className="w-1/2 px-2 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                />
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <select
                value={status}
                onChange={(e) => setStatus(e.target.value === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE')}
                className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              >
                <option value="ACTIVE">ACTIVE</option>
                <option value="INACTIVE">INACTIVE</option>
              </select>
              <input
                value={remark}
                onChange={(e) => setRemark(e.target.value)}
                placeholder="Remarks / payment terms"
                className="flex-1 min-w-[180px] px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <button
                type="button"
                disabled={saving}
                onClick={() => void handleSave()}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white text-xs font-semibold disabled:opacity-50"
              >
                <Plus className="w-3.5 h-3.5" /> {editingRate ? 'Update Contract' : 'Save Contract'}
              </button>
            </div>
          </div>
        )}

        <div className="max-h-72 overflow-y-auto divide-y divide-[var(--gvpl-border)] rounded-lg border border-[var(--gvpl-border)]">
          {vendorRates.length === 0 ? (
            <div className="p-6 text-center text-xs text-[var(--gvpl-text-meta)]">
              No vendor rate contracts defined yet.
            </div>
          ) : (
            vendorRates.map((r) => (
              <div key={r.id} className="p-2.5 flex items-center justify-between gap-2 text-xs">
                <div className="min-w-0">
                  <div className="font-bold text-[var(--gvpl-text)]">
                    {r.vendorName} — <span className="text-[var(--gvpl-accent)]">{r.processName}</span>
                    {r.itemName ? ` (${r.itemName})` : ''}
                  </div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                    Rate: INR {fmt(r.contractRate)} / {r.uom} | Scrap Allowance: {r.scrapAllowancePct}% | Valid: {r.validFrom || '-'} to {r.validTo || '-'}
                  </div>
                </div>
                <div className="flex items-center gap-1.5 shrink-0">
                  <StatusBadge label={r.status} />
                  <AdaptiveRowActions
                    align="right"
                    actions={[
                      {
                        id: 'rate-edit',
                        label: 'Edit Contract',
                        icon: <Edit2 className="w-3.5 h-3.5" />,
                        iconOnlyInline: true,
                        inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600',
                        hidden: !canModifyRate,
                        onClick: () => loadForEdit(r),
                      },
                      {
                        id: 'rate-toggle',
                        label: r.status === 'ACTIVE' ? 'Mark Inactive' : 'Mark Active',
                        icon: <Power className="w-3.5 h-3.5" />,
                        tone: 'primary',
                        iconOnlyInline: true,
                        inlineClassName: 'p-1.5 rounded-full bg-blue-500/15 text-blue-600',
                        hidden: !canModifyRate,
                        onClick: () => void toggleRateStatus(r),
                      },
                      {
                        id: 'rate-del',
                        label: 'Delete Contract',
                        icon: <Trash2 className="w-3.5 h-3.5" />,
                        group: 'delete',
                        iconOnlyInline: true,
                        inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600',
                        hidden: !canDeleteRate,
                        onClick: () =>
                          void deleteRecord(FIRESTORE_COLLECTIONS.VENDOR_RATES, r.id, 'Vendor Rate', r.vendorName),
                      },
                    ]}
                  />
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </Modal>
  );
};

export const VendorScorecardTab: React.FC = () => {
  const { parties, allPurchaseDocs, allQcRecords, outsourceChallans, vendorRates } = useErp();
  const [rateModalOpen, setRateModalOpen] = useState(false);

  const scorecards = useMemo(
    () => computeVendorScorecards(parties, allPurchaseDocs, allQcRecords, outsourceChallans),
    [parties, allPurchaseDocs, allQcRecords, outsourceChallans]
  );

  const counts = useMemo(
    () => ({
      A: scorecards.filter((s) => s.grade === 'A').length,
      B: scorecards.filter((s) => s.grade === 'B').length,
      C: scorecards.filter((s) => s.grade === 'C').length,
    }),
    [scorecards]
  );

  const cols: ColumnDef<VendorScorecard>[] = [
    {
      key: 'vendorName',
      label: 'Supplier / Job-Worker',
      accessor: (r) => r.vendorName,
      render: (r) => (
        <div className="flex items-center gap-1.5">
          <span className="font-semibold text-[var(--gvpl-text)]">{r.vendorName}</span>
          {!r.isActive && (
            <span className="px-1.5 py-0.5 rounded text-[9px] font-bold bg-rose-500/15 text-rose-600 border border-rose-500/30">
              INACTIVE
            </span>
          )}
        </div>
      ),
    },
    { key: 'partyType', label: 'Type', accessor: (r) => r.partyType },
    { key: 'gstin', label: 'GSTIN', mono: true, accessor: (r) => r.gstin || '-' },
    {
      key: 'orders',
      label: 'Completed / Total',
      align: 'right',
      mono: true,
      accessor: (r) => `${r.completedOrders} / ${r.totalOrders}`,
    },
    {
      key: 'onTime',
      label: 'On-Time (40%)',
      align: 'right',
      mono: true,
      accessor: (r) => `${r.onTimePct.toFixed(1)}%`,
    },
    {
      key: 'qcPass',
      label: 'QC Pass (60%)',
      align: 'right',
      mono: true,
      accessor: (r) => `${r.qcAcceptPct.toFixed(1)}%`,
    },
    {
      key: 'composite',
      label: 'Composite Score',
      align: 'right',
      mono: true,
      accessor: (r) => `${r.compositeScore.toFixed(1)}%`,
    },
    {
      key: 'grade',
      label: 'AVL Grade',
      accessor: (r) => `Grade ${r.grade}`,
      render: (r) => (
        <span
          className={`px-2 py-0.5 rounded text-xs font-bold ${
            r.grade === 'A'
              ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
              : r.grade === 'B'
              ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
              : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
          }`}
        >
          Grade {r.grade}
        </span>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="p-2 rounded-lg bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
            <Award className="w-5 h-5" />
          </div>
          <div>
            <div className="text-sm font-bold text-[var(--gvpl-text)]">
              Approved Vendor List (AVL) &amp; ISO Quality Scorecard
            </div>
            <div className="text-xs text-[var(--gvpl-text-sec)]">
              Auto-scored from PO completions, Outsource Challans &amp; Inward/Vendor QC acceptance (40% On-Time + 60% Quality).
            </div>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setRateModalOpen(true)}
            className="px-3 py-1.5 rounded-lg border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-xs font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition"
          >
            Rate Contracts ({vendorRates.length})
          </button>
          <div className="px-3 py-1.5 rounded-lg bg-emerald-500/10 border border-emerald-500/30 text-xs font-bold text-emerald-700 dark:text-emerald-300">
            Grade A: {counts.A}
          </div>
          <div className="px-3 py-1.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-xs font-bold text-amber-700 dark:text-amber-300">
            Grade B: {counts.B}
          </div>
          <div className="px-3 py-1.5 rounded-lg bg-rose-500/10 border border-rose-500/30 text-xs font-bold text-rose-700 dark:text-rose-300">
            Grade C: {counts.C}
          </div>
        </div>
      </div>

      <DataGrid
        rows={scorecards.map((s) => ({ ...s, id: s.vendorName }))}
        columns={cols}
        onExport={(f) =>
          exportToCsv(
            'GVPL_AVL_Vendor_Scorecard.csv',
            cols.map((c) => c.label),
            f.map((r) => cols.map((c) => c.accessor(r)))
          )
        }
      />

      <VendorRateContractsModal open={rateModalOpen} onClose={() => setRateModalOpen(false)} />
    </div>
  );
};
