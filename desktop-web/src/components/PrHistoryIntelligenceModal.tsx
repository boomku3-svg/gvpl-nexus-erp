import React, { useMemo } from 'react';
import { History } from 'lucide-react';
import { Modal } from './UiPrimitives';
import type { PurchaseDocRecord, StoreTxnRecord } from '../types/erp';
import { buildPrHistoryIntelligence } from '../lib/mrpAndBomTreeEngine';

const fmt2 = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export const PrHistoryIntelligenceModal: React.FC<{
  open: boolean;
  onClose: () => void;
  itemName: string;
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
}> = ({ open, onClose, itemName, purchaseDocs, storeTxns }) => {
  const intel = useMemo(
    () =>
      open && itemName
        ? buildPrHistoryIntelligence({
            itemName,
            purchaseDocs,
            storeTxns,
          })
        : null,
    [open, itemName, purchaseDocs, storeTxns]
  );

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={`PO & GRN History Intelligence — ${itemName || 'Item'}`}
      maxWidthClass="max-w-3xl"
      footer={
        <button
          type="button"
          onClick={onClose}
          className="px-4 py-1.5 rounded border border-[var(--gvpl-border)] text-xs font-semibold"
        >
          Close
        </button>
      }
    >
      {intel && (
        <div className="space-y-3 text-xs">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <div className="text-[10px] uppercase font-bold text-[var(--gvpl-text-meta)]">Last PO & Rate</div>
              <div className="font-mono font-bold text-sm">{intel.lastPoNo}</div>
              <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">{intel.lastSupplier}</div>
              <div className="font-mono text-[11px] text-emerald-700 dark:text-emerald-300">
                INR {fmt2(intel.lastUnitRate)} ({intel.lastPoDate})
              </div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <div className="text-[10px] uppercase font-bold text-[var(--gvpl-text-meta)]">Last GRN & Heat</div>
              <div className="font-mono font-bold text-sm">{intel.lastGrnNo}</div>
              <div className="text-[11px] font-mono">Acc: {intel.lastGrnAcceptedQty} ({intel.lastGrnDate})</div>
              <div className="text-[11px] font-mono text-sky-700 dark:text-sky-300 truncate">Heat: {intel.lastHeatNos}</div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <div className="text-[10px] uppercase font-bold text-[var(--gvpl-text-meta)]">Open Indents (PR)</div>
              <div className="font-mono font-bold text-base text-amber-600">{intel.openPrQty}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">Pending PR Qty</div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <div className="text-[10px] uppercase font-bold text-[var(--gvpl-text-meta)]">Open PO Pipeline</div>
              <div className="font-mono font-bold text-base text-sky-600">{intel.openPoQty}</div>
              <div className="text-[11px] text-[var(--gvpl-text-meta)]">Awaiting GRN</div>
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="font-bold flex items-center gap-1.5">
              <History className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> Recent Purchase Orders ({intel.recentPos.length})
            </div>
            <div className="rounded-lg border border-[var(--gvpl-border)] overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead className="bg-[var(--gvpl-bg)] text-[10px] uppercase text-[var(--gvpl-text-meta)]">
                  <tr>
                    <th className="p-2">PO No.</th>
                    <th className="p-2">Date</th>
                    <th className="p-2">Supplier</th>
                    <th className="p-2 text-right">Qty</th>
                    <th className="p-2 text-right">Rate (INR)</th>
                    <th className="p-2 text-right">Pending</th>
                    <th className="p-2">SO Ref</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {intel.recentPos.map((po, idx) => (
                    <tr key={`${po.docNo}_${idx}`}>
                      <td className="p-2 font-mono font-bold">{po.docNo}</td>
                      <td className="p-2 font-mono">{po.docDate}</td>
                      <td className="p-2">{po.partyName || '-'}</td>
                      <td className="p-2 text-right font-mono">{po.qty}</td>
                      <td className="p-2 text-right font-mono">{fmt2(po.rate)}</td>
                      <td className="p-2 text-right font-mono font-bold text-amber-600">{po.pendingQty}</td>
                      <td className="p-2 font-mono">{po.soRef || '-'}</td>
                    </tr>
                  ))}
                  {intel.recentPos.length === 0 && (
                    <tr>
                      <td colSpan={7} className="p-4 text-center text-[var(--gvpl-text-meta)]">
                        No historical Purchase Orders found for this item.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="font-bold">Recent Store GRN & Heat Batches ({intel.recentGrns.length})</div>
            <div className="rounded-lg border border-[var(--gvpl-border)] overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead className="bg-[var(--gvpl-bg)] text-[10px] uppercase text-[var(--gvpl-text-meta)]">
                  <tr>
                    <th className="p-2">GRN No.</th>
                    <th className="p-2">Date</th>
                    <th className="p-2">Supplier</th>
                    <th className="p-2 text-right">Recv Qty</th>
                    <th className="p-2 text-right">Accepted</th>
                    <th className="p-2">Heat / Lot No.</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {intel.recentGrns.map((g, idx) => (
                    <tr key={`${g.docNo}_${idx}`}>
                      <td className="p-2 font-mono font-bold">{g.docNo}</td>
                      <td className="p-2 font-mono">{g.txnDate}</td>
                      <td className="p-2">{g.partyName || '-'}</td>
                      <td className="p-2 text-right font-mono">{g.qty}</td>
                      <td className="p-2 text-right font-mono font-bold text-emerald-600">{g.acceptedQty}</td>
                      <td className="p-2 font-mono">{g.heatNo}</td>
                    </tr>
                  ))}
                  {intel.recentGrns.length === 0 && (
                    <tr>
                      <td colSpan={6} className="p-4 text-center text-[var(--gvpl-text-meta)]">
                        No historical GRN receipts recorded for this item.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </Modal>
  );
};
