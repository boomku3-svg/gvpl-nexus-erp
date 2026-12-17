import React, { useMemo, useState } from 'react';
import { ArrowUpRight, Camera, QrCode, Search } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { resolveUniversalQr } from '../lib/phase3Engines';
import { Modal, StatusBadge } from './UiPrimitives';
import { WebQrCameraScannerModal } from './WebQrCameraScannerModal';

interface UniversalQrLookupModalProps {
  open: boolean;
  onClose: () => void;
}

export const UniversalQrLookupModal: React.FC<UniversalQrLookupModalProps> = ({ open, onClose }) => {
  const {
    allStoreTxns,
    prcOrders,
    valveSerials,
    dispatchRecords,
    items,
    financeVouchers,
    setDestination,
  } = useErp();

  const [code, setCode] = useState('');
  const [camOpen, setCamOpen] = useState(false);

  const result = useMemo(
    () =>
      resolveUniversalQr(
        code,
        allStoreTxns,
        prcOrders,
        valveSerials,
        dispatchRecords,
        items,
        financeVouchers
      ),
    [code, allStoreTxns, prcOrders, valveSerials, dispatchRecords, items, financeVouchers]
  );

  const quickHints = useMemo(() => {
    const out: string[] = [];
    if (valveSerials[0]?.serialNo) out.push(valveSerials[0].serialNo);
    if (prcOrders[0]?.prcNo) out.push(prcOrders[0].prcNo);
    const firstGrn = allStoreTxns.find((t) => t.docNo);
    if (firstGrn?.docNo) out.push(firstGrn.docNo);
    if (dispatchRecords[0]?.dispatchNo) out.push(dispatchRecords[0].dispatchNo);
    if (financeVouchers[0]?.voucherNo) out.push(financeVouchers[0].voucherNo);
    if (items[0]?.itemCode) out.push(items[0].itemCode);
    return Array.from(new Set(out)).slice(0, 6);
  }, [valveSerials, prcOrders, allStoreTxns, dispatchRecords, financeVouchers, items]);

  return (
    <>
      <Modal open={open} onClose={onClose} title="Universal Thermal QR / Barcode Lookup" maxWidthClass="max-w-xl">
        <div className="space-y-4">
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Scan with live Camera, upload a QR tag image, use a USB/Bluetooth barcode scanner, or enter any Valve Serial,
            EN 10204 3.1 MTC No, PRC Batch, GRN Heat Tag, Rack Bin (e.g. BIN:A-01), Packing DC, Invoice/E-Way Bill, or Item Code.
          </p>

          <div className="flex gap-2">
            <div className="relative flex-1">
              <QrCode className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-[var(--gvpl-accent)]" />
              <input
                type="text"
                autoFocus
                value={code}
                onChange={(e) => setCode(e.target.value)}
                placeholder="Scan or type code (e.g. GVPL/26-27/0001, PRC-001, GRN-001)..."
                className="w-full pl-9 pr-3 py-2 text-sm font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
              />
            </div>
            <button
              type="button"
              onClick={() => setCamOpen(true)}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 shrink-0"
            >
              <Camera className="w-3.5 h-3.5" />
              Camera Scan
            </button>
          </div>

          {quickHints.length > 0 && (
            <div className="space-y-1.5">
              <div className="text-[11px] font-semibold text-[var(--gvpl-text-meta)]">Quick Sample Live Codes:</div>
              <div className="flex flex-wrap gap-1.5">
                {quickHints.map((hint) => (
                  <button
                    key={hint}
                    type="button"
                    onClick={() => setCode(hint)}
                    className="px-2.5 py-1 rounded-md text-[11px] font-mono font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                  >
                    {hint}
                  </button>
                ))}
              </div>
            </div>
          )}

          {result ? (
            <div className="rounded-lg border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-header)]/60 p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <StatusBadge label={result.entityType} className="bg-blue-500/15 text-blue-700 dark:text-blue-300" />
                <StatusBadge label={result.status} className="bg-emerald-500/15 text-emerald-700 dark:text-emerald-300" />
              </div>
              <div>
                <div className="text-sm font-bold text-[var(--gvpl-text)] font-mono">{result.title}</div>
                {result.subtitle && (
                  <div className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">{result.subtitle}</div>
                )}
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-2 border-t border-[var(--gvpl-border)]">
                {result.details.map((d) => (
                  <div key={d.label} className="text-xs">
                    <div className="text-[10px] uppercase text-[var(--gvpl-text-meta)]">{d.label}</div>
                    <div className="font-semibold text-[var(--gvpl-text)] break-words">{d.value}</div>
                  </div>
                ))}
              </div>
              <div className="flex justify-end pt-2 border-t border-[var(--gvpl-border)]">
                <button
                  type="button"
                  onClick={() => {
                    setDestination(result.targetDestination);
                    onClose();
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
                >
                  Open {result.targetDestination.replace(/_/g, ' ')}
                  <ArrowUpRight className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ) : code.trim() ? (
            <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 p-3 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2">
              <Search className="w-4 h-4 shrink-0" />
              <span>
                No matching Valve Serial, PRC, GRN, Rack Bin, Dispatch, Invoice, or Item found for{' '}
                <strong className="font-mono">{code}</strong>.
              </span>
            </div>
          ) : null}
        </div>
      </Modal>
      <WebQrCameraScannerModal
        open={camOpen}
        onClose={() => setCamOpen(false)}
        onDecoded={(decoded) => setCode(decoded)}
        title="Scan Universal Thermal QR / Barcode"
      />
    </>
  );
};
