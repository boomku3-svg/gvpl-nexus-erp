import React, { useMemo, useState } from 'react';
import { Printer, X } from 'lucide-react';
import {
  buildBarcodeSvg,
  buildQrMatrixSvg,
  printThermalLabelsWeb,
  type ThermalLabelPayload,
  type ThermalLabelSize,
} from '../lib/thermalLabelsAndMtcPrint';

interface ThermalLabelModalProps {
  open: boolean;
  labels: ThermalLabelPayload[];
  defaultSize?: ThermalLabelSize;
  onClose: () => void;
}

export const ThermalLabelModal: React.FC<ThermalLabelModalProps> = ({
  open,
  labels,
  defaultSize = '50x25',
  onClose,
}) => {
  const [size, setSize] = useState<ThermalLabelSize>(defaultSize);

  const preview = labels[0];
  const qrSvg = useMemo(() => {
    if (!preview) return '';
    return buildQrMatrixSvg(`${preview.code}|${preview.heatOrBatch || ''}|${preview.title}`, size === '100x50' ? 88 : 58);
  }, [preview, size]);

  const barcodeSvg = useMemo(() => {
    if (!preview) return '';
    return buildBarcodeSvg(preview.code, size === '100x50' ? 240 : 160, size === '100x50' ? 28 : 20);
  }, [preview, size]);

  if (!open || !preview) return null;

  return (
    <div className="fixed inset-0 z-50 bg-black/55 flex items-center justify-center p-4">
      <div className="w-full max-w-lg rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
        <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] flex items-center justify-between">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Thermal QR &amp; Barcode Label Studio</h3>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              {labels.length} thermal sticker{labels.length === 1 ? '' : 's'} queued for direct print
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg hover:bg-[var(--gvpl-surface-soft)] text-[var(--gvpl-text-sec)]"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          <div className="grid grid-cols-2 gap-2.5">
            {(
              [
                ['100x50', '100 x 50 mm', 'Packing Box / Valve Plate'],
                ['50x25', '50 x 25 mm', 'GRN Heat Tag / Rack Bin'],
              ] as const
            ).map(([k, title, sub]) => (
              <button
                key={k}
                type="button"
                onClick={() => setSize(k)}
                className={`p-3 rounded-xl border text-left transition ${
                  size === k
                    ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)]/50'
                }`}
              >
                <div className="text-xs font-extrabold font-mono text-[var(--gvpl-text)]">{title}</div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)] mt-0.5">{sub}</div>
              </button>
            ))}
          </div>

          <div className="space-y-1.5">
            <div className="text-[11px] font-semibold uppercase tracking-wide text-[var(--gvpl-text-sec)]">
              Live Sticker Preview ({size} mm)
            </div>
            <div className="p-4 rounded-xl bg-white text-black border-2 border-slate-900 shadow-inner">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0 flex-1 space-y-0.5">
                  <div className="text-[10px] font-bold tracking-wider uppercase text-slate-700">
                    {preview.footerNote || 'GVPL NEXUS ERP'}
                  </div>
                  <div className="text-base font-black font-mono leading-tight break-all">{preview.code}</div>
                  <div className="text-xs font-bold leading-snug">{preview.title}</div>
                  {preview.subtitle && <div className="text-[11px] text-slate-700">{preview.subtitle}</div>}
                  {preview.heatOrBatch && (
                    <div className="text-[11px]">
                      <span className="font-bold">Heat/Batch:</span> {preview.heatOrBatch}
                    </div>
                  )}
                  {preview.qtyOrSpec && (
                    <div className="text-[11px]">
                      <span className="font-bold">Spec/Qty:</span> {preview.qtyOrSpec}{' '}
                      {preview.dateText ? `| ${preview.dateText}` : ''}
                    </div>
                  )}
                </div>
                <div className="shrink-0" dangerouslySetInnerHTML={{ __html: qrSvg }} />
              </div>
              <div className="mt-2.5 flex justify-center overflow-hidden" dangerouslySetInnerHTML={{ __html: barcodeSvg }} />
            </div>
          </div>
        </div>

        <div className="px-5 py-3 border-t border-[var(--gvpl-border)] flex items-center justify-end gap-2 bg-[var(--gvpl-bg)]">
          <button
            type="button"
            onClick={onClose}
            className="px-3.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)] text-[var(--gvpl-text)]"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => {
              printThermalLabelsWeb(labels, size);
              onClose();
            }}
            className="inline-flex items-center gap-1.5 px-4 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
          >
            <Printer className="w-3.5 h-3.5" />
            Print {labels.length} Sticker{labels.length === 1 ? '' : 's'} ({size}mm)
          </button>
        </div>
      </div>
    </div>
  );
};
