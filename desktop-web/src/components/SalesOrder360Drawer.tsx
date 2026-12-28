import React from 'react';
import { CheckCircle2, ClipboardList, Factory, Package, Printer, ShieldCheck, Truck, Wallet, X } from 'lucide-react';
import type { SalesOrder360Dossier } from '../lib/orderTracking360Engine';
import { fmtInr } from '../lib/phase4Engines';
import { StatusBadge } from './UiPrimitives';

const toneClass = (tone: 'danger' | 'warn' | 'info' | 'success') => {
  switch (tone) {
    case 'danger':
      return 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-300 dark:border-rose-700/60';
    case 'warn':
      return 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-300 dark:border-amber-700/60';
    case 'success':
      return 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-300 dark:border-emerald-700/60';
    default:
      return 'bg-blue-500/15 text-blue-700 dark:text-blue-300 border-blue-300 dark:border-blue-700/60';
  }
};

export const WeightedOrderProgressBar: React.FC<{
  pct: number;
  bottleneckLabel: string;
  bottleneckTone: 'danger' | 'warn' | 'info' | 'success';
  compact?: boolean;
}> = ({ pct, bottleneckLabel, bottleneckTone, compact = false }) => {
  const safePct = Math.max(0, Math.min(100, Math.round(pct)));
  const barColor =
    bottleneckTone === 'success'
      ? 'bg-emerald-600'
      : bottleneckTone === 'danger'
        ? 'bg-rose-600'
        : bottleneckTone === 'warn'
          ? 'bg-amber-500'
          : 'bg-blue-600';
  return (
    <div className={compact ? 'min-w-[140px] space-y-1' : 'space-y-1.5'}>
      <div className="flex items-center justify-between gap-2 text-[11px]">
        <span className="font-mono font-bold text-[var(--gvpl-text)]">{safePct}%</span>
        <span className={`px-1.5 py-0.5 rounded border font-semibold truncate max-w-[170px] ${toneClass(bottleneckTone)}`}>
          {bottleneckLabel}
        </span>
      </div>
      <div className="w-full h-1.5 rounded-full bg-slate-200 dark:bg-slate-700 overflow-hidden">
        <div className={`h-full rounded-full transition-all ${barColor}`} style={{ width: `${safePct}%` }} />
      </div>
    </div>
  );
};

export const SalesOrder360DossierBody: React.FC<{ dossier: SalesOrder360Dossier }> = ({ dossier }) => {
  const { order, breakdown, profitability } = dossier;
  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <div className="text-xs text-[var(--gvpl-muted)] font-semibold">Weighted Lifecycle Progress (RM 15% + Shop 45% + QC 20% + Dispatch 20%)</div>
            <div className="text-2xl font-mono font-bold text-[var(--gvpl-text)]">{breakdown.weightedPct}%</div>
          </div>
          <span className={`px-2.5 py-1 rounded-md border text-xs font-bold ${toneClass(dossier.bottleneckTone)}`}>
            {dossier.bottleneckLabel}
          </span>
        </div>
        <div className="grid grid-cols-2 md:grid-cols-4 gap-2 text-xs">
          {[
            { label: 'RM Issue (15%)', pct: breakdown.rmPct, qty: `${dossier.totalRmIssuedQty} / ${dossier.totalOrderQty}` },
            { label: 'Shop / Outsource (45%)', pct: breakdown.shopPct, qty: `${dossier.totalWipQty} WIP • ${dossier.totalAtVendorQty} Vendor` },
            { label: 'QC / Hydro (20%)', pct: breakdown.qcPct, qty: `${dossier.totalQcPassedQty} passed` },
            { label: 'Packing / Disp (20%)', pct: breakdown.dispatchPct, qty: `${dossier.totalPackedQty} pkg • ${dossier.totalDispatchedQty} disp` },
          ].map((st) => (
            <div key={st.label} className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-2.5">
              <div className="text-[11px] text-[var(--gvpl-muted)] font-semibold">{st.label}</div>
              <div className="text-sm font-mono font-bold text-[var(--gvpl-text)] mt-0.5">{st.pct}%</div>
              <div className="text-[11px] text-[var(--gvpl-muted)]">{st.qty}</div>
            </div>
          ))}
        </div>
      </div>

      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 space-y-2">
        <div className="flex items-center gap-2 text-xs font-bold text-[var(--gvpl-text)]">
          <Wallet className="w-4 h-4 text-emerald-600" /> Order Profitability Breakdown
        </div>
        <div className="grid grid-cols-2 md:grid-cols-5 gap-2 text-xs">
          <div className="p-2 rounded bg-[var(--gvpl-surface)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] text-[var(--gvpl-muted)]">SO Value</div>
            <div className="font-mono font-bold">{fmtInr(profitability.soValue)}</div>
          </div>
          <div className="p-2 rounded bg-[var(--gvpl-surface)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] text-[var(--gvpl-muted)]">RM Cost</div>
            <div className="font-mono font-bold">{fmtInr(profitability.rmCost)}</div>
          </div>
          <div className="p-2 rounded bg-[var(--gvpl-surface)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] text-[var(--gvpl-muted)]">Outsource Cost</div>
            <div className="font-mono font-bold">{fmtInr(profitability.outsourceCost)}</div>
          </div>
          <div className="p-2 rounded bg-[var(--gvpl-surface)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] text-[var(--gvpl-muted)]">Est. Total Cost</div>
            <div className="font-mono font-bold">{fmtInr(profitability.totalEstimatedCost)}</div>
          </div>
          <div className="p-2 rounded bg-[var(--gvpl-surface)] border border-[var(--gvpl-border)]">
            <div className="text-[10px] text-[var(--gvpl-muted)]">Gross Margin</div>
            <div className={`font-mono font-bold ${profitability.grossMargin >= 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
              {fmtInr(profitability.grossMargin)} ({profitability.marginPct}%)
            </div>
          </div>
        </div>
      </div>

      <div className="space-y-2">
        <div className="text-xs font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
          <ClipboardList className="w-4 h-4 text-blue-600" /> Order Lines &amp; Serial Trace ({dossier.lines.length})
        </div>
        {dossier.lines.map((ln) => (
          <div key={ln.soLineKey} className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-3 space-y-2">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <div className="text-xs font-bold text-[var(--gvpl-text)]">{ln.line.itemName}</div>
                <div className="text-[11px] text-[var(--gvpl-muted)]">
                  Line: {ln.soLineKey} • Qty: {ln.orderQty} {ln.line.uom} • Grade: {ln.line.materialGrade || '-'} • Serial Mode: {ln.line.serialMode || 'NONE'}
                </div>
              </div>
              <WeightedOrderProgressBar
                pct={ln.breakdown.weightedPct}
                bottleneckLabel={ln.bottleneckLabel}
                bottleneckTone={ln.bottleneckTone}
                compact
              />
            </div>
            {ln.serials.length > 0 && (
              <div className="text-[11px] font-mono text-[var(--gvpl-muted)] break-all">
                Serials ({ln.serials.length}): {ln.serials.join(', ')}
              </div>
            )}
          </div>
        ))}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-xs">
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-3 space-y-1.5">
          <div className="font-bold flex items-center gap-1.5"><Factory className="w-3.5 h-3.5 text-indigo-600" /> PRCs ({dossier.linkedPrcs.length}) &amp; Challans ({dossier.linkedChallans.length})</div>
          {dossier.linkedPrcs.length === 0 && dossier.linkedChallans.length === 0 && (
            <div className="text-[var(--gvpl-muted)]">No linked PRC or Outsource Challans yet.</div>
          )}
          {dossier.linkedPrcs.map((p) => (
            <div key={p.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{p.prcNo} ({p.currentStage})</span>
              <StatusBadge label={p.status} />
            </div>
          ))}
          {dossier.linkedChallans.map((c) => (
            <div key={c.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono truncate max-w-[200px]">
                {c.challanNo} • {c.vendorName}{c.transferType === 'V2V_TRANSFER' ? ' [V2V]' : ''}
              </span>
              <StatusBadge label={c.status} />
            </div>
          ))}
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-3 space-y-1.5">
          <div className="font-bold flex items-center gap-1.5"><ShieldCheck className="w-3.5 h-3.5 text-emerald-600" /> QC ({dossier.linkedQcs.length}) &amp; Valve Serials ({dossier.linkedSerials.length})</div>
          {dossier.linkedQcs.length === 0 && dossier.linkedSerials.length === 0 && (
            <div className="text-[var(--gvpl-muted)]">No QC reports or valve serial docs linked yet.</div>
          )}
          {dossier.linkedQcs.map((q) => (
            <div key={q.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{q.reportNo} • {q.testMethod}</span>
              <StatusBadge label={q.result} />
            </div>
          ))}
          {dossier.linkedSerials.slice(0, 8).map((s) => (
            <div key={s.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{s.serialNo} {s.bodyHeatNo ? `• Ht:${s.bodyHeatNo}` : ''}</span>
              <StatusBadge label={`H:${s.hydroResult}`} />
            </div>
          ))}
          {dossier.linkedSerials.length > 8 && (
            <div className="text-[11px] text-[var(--gvpl-muted)] pt-1">+{dossier.linkedSerials.length - 8} more valve serial(s)</div>
          )}
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-3 space-y-1.5">
          <div className="font-bold flex items-center gap-1.5"><Package className="w-3.5 h-3.5 text-amber-600" /> RM Issues ({dossier.linkedRmIssues.length})</div>
          {dossier.linkedRmIssues.length === 0 && <div className="text-[var(--gvpl-muted)]">No RM issues linked yet.</div>}
          {dossier.linkedRmIssues.map((t) => (
            <div key={t.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="truncate max-w-[200px]">{t.docNo} • {t.itemName}</span>
              <span className="font-mono font-semibold">{t.qty} {t.uom || 'NOS'}</span>
            </div>
          ))}
        </div>

        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-surface)] p-3 space-y-1.5">
          <div className="font-bold flex items-center gap-1.5"><Truck className="w-3.5 h-3.5 text-blue-600" /> Packing, Dispatch ({dossier.linkedDispatches.length}) &amp; Invoices ({dossier.linkedInvoices.length})</div>
          {dossier.linkedPacking.length === 0 && dossier.linkedDispatches.length === 0 && dossier.linkedInvoices.length === 0 && (
            <div className="text-[var(--gvpl-muted)]">No packing slips, dispatches, or invoices yet.</div>
          )}
          {dossier.linkedPacking.map((p) => (
            <div key={p.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{p.dispatchNo} (PKG)</span>
              <span className="font-mono">{p.totalQty}</span>
            </div>
          ))}
          {dossier.linkedDispatches.map((d) => (
            <div key={d.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{d.dispatchNo} (DC)</span>
              <StatusBadge label={d.status} />
            </div>
          ))}
          {dossier.linkedInvoices.map((v) => (
            <div key={v.id} className="flex items-center justify-between border-t border-[var(--gvpl-border)] pt-1">
              <span className="font-mono">{v.voucherNo}</span>
              <span className="font-mono font-semibold">{fmtInr(v.netAmount)}</span>
            </div>
          ))}
        </div>
      </div>

      {order.serialSummary && (
        <div className="text-xs rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 flex items-center gap-2">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
          <span className="text-[var(--gvpl-muted)]">Reserved Serial Summary:</span>
          <span className="font-mono font-semibold text-[var(--gvpl-text)]">{order.serialSummary}</span>
        </div>
      )}
    </div>
  );
};

export const SalesOrder360Drawer: React.FC<{
  dossier: SalesOrder360Dossier | null;
  onClose: () => void;
  onPrintDossier?: (dossier: SalesOrder360Dossier) => void;
}> = ({ dossier, onClose, onPrintDossier }) => {
  if (!dossier) return null;
  const { order } = dossier;
  return (
    <div className="fixed inset-0 z-[70] flex justify-end bg-slate-950/55">
      <div
        data-testid="so_360_drawer"
        className="w-full max-w-3xl h-full bg-[var(--gvpl-surface)] border-l border-[var(--gvpl-border)] shadow-2xl flex flex-col"
      >
        <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex items-center justify-between gap-3">
          <div>
            <div className="text-sm font-bold text-[var(--gvpl-text)]">
              360° Order Cockpit — {order.docNo}
            </div>
            <div className="text-xs text-[var(--gvpl-muted)]">
              {order.customerName} • Date: {order.docDate} • Delivery: {order.deliveryDate || '-'}
            </div>
          </div>
          <div className="flex items-center gap-2">
            {onPrintDossier && (
              <button
                type="button"
                data-testid="so_360_print_btn"
                onClick={() => onPrintDossier(dossier)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-blue-600 text-white hover:bg-blue-700"
              >
                <Printer className="w-3.5 h-3.5" /> Print Dossier
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              aria-label="Close 360 Order Cockpit"
              className="p-2 rounded-lg text-[var(--gvpl-text)] hover:bg-slate-200 dark:hover:bg-slate-700"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
        <div className="flex-1 overflow-y-auto p-5">
          <SalesOrder360DossierBody dossier={dossier} />
        </div>
      </div>
    </div>
  );
};
