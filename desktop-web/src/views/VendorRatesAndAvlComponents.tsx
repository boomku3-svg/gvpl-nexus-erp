import React, { useMemo, useState } from 'react';
import { Award, Plus, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Modal, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { computeVendorScorecards, type VendorScorecard } from '../lib/phase3Engines';
import { FIRESTORE_COLLECTIONS } from '../types/erp';

const fmt = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const VendorRateContractsModal: React.FC<{ open: boolean; onClose: () => void }> = ({ open, onClose }) => {
  const { vendorRates, parties, canWrite, isAdmin, saveRecord, deleteRecord, notify } = useErp();
  const [vendorName, setVendorName] = useState('');
  const [processName, setProcessName] = useState('CNC Turning');
  const [itemName, setItemName] = useState('');
  const [uom, setUom] = useState('NOS');
  const [contractRate, setContractRate] = useState('85');
  const [scrapAllowancePct, setScrapAllowancePct] = useState('2');
  const [validFrom, setValidFrom] = useState(todayIsoDate());
  const [validTo, setValidTo] = useState('2027-03-31');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);

  const vendorNames = useMemo(
    () => parties.filter((p) => ['VENDOR', 'SUPPLIER', 'BOTH'].includes(p.partyType)).map((p) => p.companyName),
    [parties]
  );

  const handleAdd = async () => {
    if (!vendorName.trim() || !processName.trim()) {
      notify('Vendor Name and Process Name are required.', 'error');
      return;
    }
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.VENDOR_RATES,
        null,
        {
          vendorName: vendorName.trim(),
          processName: processName.trim(),
          itemName: itemName.trim(),
          uom: uom.trim() || 'NOS',
          contractRate: Number(contractRate) || 0,
          scrapAllowancePct: Number(scrapAllowancePct) || 0,
          validFrom: validFrom.trim() || todayIsoDate(),
          validTo: validTo.trim(),
          status: 'ACTIVE',
          remark: remark.trim(),
        },
        'Vendor Rate Contract',
        `${vendorName.trim()} - ${processName.trim()}`
      );
      setItemName('');
      setRemark('');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal open={open} onClose={onClose} title={`Vendor Rate Contracts (${vendorRates.length})`} maxWidthClass="max-w-3xl">
      <div className="space-y-4">
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          Define approved job-work contract rates per Vendor &amp; Process. Clicking <strong>Job-Work Bill</strong> on any Outsource Challan auto-applies the active contract rate (HSN 998898, 12% GST).
        </p>

        {canWrite && (
          <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
            <div className="text-xs font-bold text-[var(--gvpl-text)]">Add Vendor Rate Contract</div>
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
            <div className="flex items-center gap-2">
              <input
                value={remark}
                onChange={(e) => setRemark(e.target.value)}
                placeholder="Remarks / payment terms"
                className="flex-1 px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
              <button
                type="button"
                disabled={saving}
                onClick={() => void handleAdd()}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white text-xs font-semibold disabled:opacity-50"
              >
                <Plus className="w-3.5 h-3.5" /> Save Contract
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
                <div className="flex items-center gap-2 shrink-0">
                  <StatusBadge label={r.status} />
                  {isAdmin && (
                    <button
                      type="button"
                      onClick={() =>
                        window.confirm(`Delete rate contract for ${r.vendorName}?`) &&
                        void deleteRecord(FIRESTORE_COLLECTIONS.VENDOR_RATES, r.id, 'Vendor Rate', r.vendorName)
                      }
                      className="p-1.5 rounded-full bg-rose-500/15 text-rose-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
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
  const { parties, allPurchaseDocs, allQcRecords, outsourceChallans } = useErp();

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
    { key: 'vendorName', label: 'Supplier / Job-Worker', accessor: (r) => r.vendorName },
    { key: 'partyType', label: 'Type', accessor: (r) => r.partyType },
    { key: 'gstin', label: 'GSTIN', mono: true, accessor: (r) => r.gstin || '-' },
    { key: 'orders', label: 'Completed / Total', align: 'right', mono: true, accessor: (r) => `${r.completedOrders} / ${r.totalOrders}` },
    { key: 'onTime', label: 'On-Time (40%)', align: 'right', mono: true, accessor: (r) => `${r.onTimePct.toFixed(1)}%` },
    { key: 'qcPass', label: 'QC Pass (60%)', align: 'right', mono: true, accessor: (r) => `${r.qcAcceptPct.toFixed(1)}%` },
    { key: 'composite', label: 'Composite Score', align: 'right', mono: true, accessor: (r) => `${r.compositeScore.toFixed(1)}%` },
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
            <div className="text-sm font-bold text-[var(--gvpl-text)]">Approved Vendor List (AVL) &amp; ISO Quality Scorecard</div>
            <div className="text-xs text-[var(--gvpl-text-sec)]">
              Auto-scored from PO completions, Outsource Challans &amp; Inward/Vendor QC acceptance (40% On-Time + 60% Quality).
            </div>
          </div>
        </div>
        <div className="flex gap-2">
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
    </div>
  );
};
