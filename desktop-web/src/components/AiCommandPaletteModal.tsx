import React, { useMemo, useState } from 'react';
import {
  ArrowRight,
  Calculator,
  Command,
  Compass,
  Gauge,
  GraduationCap,
  Search,
  Sparkles,
  Wrench,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AI_POWER_COMMANDS } from '../data/aiKnowledgeCatalog';
import { NAV_ITEMS, type ErpDestination } from '../types/erp';
import {
  calculateApi598Pressure,
  calculateGstSplit,
  estimateSteelBarWeightKg,
} from '../lib/aiLearningMemory';

type PaletteTab = 'ALL' | 'MODULES' | 'COMMANDS' | 'RECORDS' | 'CALCULATORS';

export interface AiCommandPaletteModalProps {
  open: boolean;
  onClose: () => void;
  onOpenTrainAi: () => void;
}

export const AiCommandPaletteModal: React.FC<AiCommandPaletteModalProps> = ({
  open,
  onClose,
  onOpenTrainAi,
}) => {
  const {
    setDestination,
    setAutoFixOpen,
    setExplainGuideOpen,
    askDostOnScreen,
    items,
    parties,
    prcOrders,
    purchaseDocs,
    salesDocs,
    machineDowntime,
    canAccessModule,
  } = useErp();

  const [query, setQuery] = useState('');
  const [tab, setTab] = useState<PaletteTab>('ALL');

  // Offline Calculators state
  const [valveClass, setValveClass] = useState<150 | 300 | 600 | 800 | 1500>(150);
  const [valveSizeIn, setValveSizeIn] = useState('4');
  const [gstAmount, setGstAmount] = useState('10000');
  const [gstRate, setGstRate] = useState('18');
  const [gstInterstate, setGstInterstate] = useState(false);
  const [barShape, setBarShape] = useState<'ROUND_BAR' | 'HEX_BAR' | 'PIPE'>('ROUND_BAR');
  const [barOdMm, setBarOdMm] = useState('50');
  const [barLenMm, setBarLenMm] = useState('1000');
  const [barWallMm, setBarWallMm] = useState('5');

  const api598 = useMemo(
    () => calculateApi598Pressure(valveClass, Math.max(0.5, Number(valveSizeIn) || 2)),
    [valveClass, valveSizeIn]
  );
  const gstSplit = useMemo(
    () => calculateGstSplit(Number(gstAmount) || 0, Number(gstRate) || 18, gstInterstate, false),
    [gstAmount, gstRate, gstInterstate]
  );
  const steelWeightKg = useMemo(
    () =>
      estimateSteelBarWeightKg(
        barShape,
        Number(barOdMm) || 0,
        Number(barLenMm) || 0,
        Number(barWallMm) || 0
      ),
    [barShape, barOdMm, barLenMm, barWallMm]
  );

  const navMatches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return NAV_ITEMS.filter((n) => canAccessModule(n.id))
      .filter((n) => !q || n.title.toLowerCase().includes(q) || n.group.toLowerCase().includes(q))
      .slice(0, 8);
  }, [query, canAccessModule]);

  const commandMatches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return AI_POWER_COMMANDS.filter(
      (c) =>
        !q ||
        c.title.toLowerCase().includes(q) ||
        c.slash.toLowerCase().includes(q) ||
        c.category.toLowerCase().includes(q) ||
        c.description.toLowerCase().includes(q)
    ).slice(0, 10);
  }, [query]);

  const recordMatches = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return [];
    const hits: Array<{ title: string; subtitle: string; dest: ErpDestination }> = [];
    items
      .filter((i) => i.itemName.toLowerCase().includes(q) || i.itemCode.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((i) =>
        hits.push({ title: i.itemName, subtitle: `${i.itemType} • Stock: ${i.stockQty} ${i.uom}`, dest: 'ITEM_MASTER' })
      );
    parties
      .filter((p) => p.companyName.toLowerCase().includes(q) || p.partyCode.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({ title: p.companyName, subtitle: `${p.partyType} • ${p.city || p.state || 'India'}`, dest: 'ACCOUNT_MASTER' })
      );
    prcOrders
      .filter((p) => p.prcNo.toLowerCase().includes(q) || p.productName.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({ title: `${p.prcNo} — ${p.productName}`, subtitle: `Stage: ${p.currentStage} • Qty ${p.qty}`, dest: 'PRODUCTION' })
      );
    purchaseDocs
      .filter((p) => p.docNo.toLowerCase().includes(q) || p.partyName.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({ title: `${p.docNo} — ${p.partyName || p.itemName}`, subtitle: `${p.docType} • ${p.status}`, dest: 'PURCHASE' })
      );
    salesDocs
      .filter((s) => s.docNo.toLowerCase().includes(q) || s.customerName.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((s) =>
        hits.push({ title: `${s.docNo} — ${s.customerName}`, subtitle: `${s.docType} • ${s.status}`, dest: 'SALES' })
      );
    machineDowntime
      .filter((m) => m.machineName.toLowerCase().includes(q) || (m.logNo || '').toLowerCase().includes(q))
      .slice(0, 3)
      .forEach((m) =>
        hits.push({ title: `${m.logNo || 'MNT'} — ${m.machineName}`, subtitle: `${m.status} • ${m.activityName || m.category}`, dest: 'MAINTENANCE' })
      );
    return hits.slice(0, 12);
  }, [query, items, parties, prcOrders, purchaseDocs, salesDocs, machineDowntime]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center bg-slate-950/60 p-4 pt-12">
      <div className="flex max-h-[84vh] w-full max-w-3xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        {/* Search Bar */}
        <div className="flex items-center gap-2.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-4 py-3">
          <Search className="h-4 w-4 text-[var(--gvpl-accent)] shrink-0" />
          <input
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search ERP modules, PRCs, items, /commands, or open offline calculators..."
            className="flex-1 bg-transparent text-sm text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none"
          />
          <kbd className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-1.5 py-0.5 font-mono text-[10px] text-[var(--gvpl-text-meta)]">
            Ctrl+K
          </kbd>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Command Palette"
            className="rounded-lg p-1 text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Category Tabs + Quick Tools */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-4 py-2">
          <div className="flex flex-wrap gap-1">
            {(
              [
                { id: 'ALL', label: 'All' },
                { id: 'MODULES', label: 'Modules' },
                { id: 'COMMANDS', label: '108 AI Commands' },
                { id: 'RECORDS', label: 'Records' },
                { id: 'CALCULATORS', label: 'Valve & ERP Calculators' },
              ] as Array<{ id: PaletteTab; label: string }>
            ).map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id)}
                className={`rounded-md px-2.5 py-1 text-[11px] font-bold transition-colors ${
                  tab === t.id
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-card)]'
                }`}
              >
                {t.label}
              </button>
            ))}
          </div>

          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => {
                onClose();
                onOpenTrainAi();
              }}
              className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
            >
              <GraduationCap className="h-3 w-3" /> Train My AI
            </button>
            <button
              type="button"
              onClick={() => {
                onClose();
                setAutoFixOpen(true);
              }}
              className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <Wrench className="h-3 w-3" /> Auto-Fix
            </button>
            <button
              type="button"
              onClick={() => {
                onClose();
                setExplainGuideOpen(true);
              }}
              className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <Compass className="h-3 w-3" /> Guideline
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-4 space-y-4">
          {/* Offline Calculators */}
          {(tab === 'CALCULATORS' || (tab === 'ALL' && /api|598|gst|bar|pipe|weight|calc|pressure/.test(query.toLowerCase()))) && (
            <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
              {/* API 598 Pressure */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="flex items-center gap-1.5 text-xs font-extrabold text-[var(--gvpl-accent)]">
                  <Gauge className="h-3.5 w-3.5" /> API 598 Hydro &amp; Seat
                </div>
                <div className="grid grid-cols-2 gap-1.5 text-[11px]">
                  <select
                    value={valveClass}
                    onChange={(e) => setValveClass(Number(e.target.value) as 150 | 300 | 600 | 800 | 1500)}
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  >
                    {[150, 300, 600, 800, 1500].map((c) => (
                      <option key={c} value={c}>Class {c}#</option>
                    ))}
                  </select>
                  <input
                    value={valveSizeIn}
                    onChange={(e) => setValveSizeIn(e.target.value)}
                    placeholder="Size (in)"
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  />
                </div>
                <div className="space-y-0.5 font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                  <div>Shell Test: <strong className="text-[var(--gvpl-text)]">{api598.shellTestBar} bar</strong> ({api598.shellTestPsi} PSI)</div>
                  <div>Seat Hydro: <strong className="text-[var(--gvpl-text)]">{api598.seatHydroBar} bar</strong> ({api598.seatHydroPsi} PSI)</div>
                  <div>Pneumatic: <strong className="text-[var(--gvpl-text)]">{api598.seatPneumaticBar} bar</strong> • Hold {api598.recommendedHoldSec}s</div>
                </div>
              </div>

              {/* GST Split */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="flex items-center gap-1.5 text-xs font-extrabold text-[var(--gvpl-accent)]">
                  <Calculator className="h-3.5 w-3.5" /> GST Split Calculator
                </div>
                <div className="grid grid-cols-2 gap-1.5 text-[11px]">
                  <input
                    value={gstAmount}
                    onChange={(e) => setGstAmount(e.target.value)}
                    placeholder="Taxable INR"
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  />
                  <input
                    value={gstRate}
                    onChange={(e) => setGstRate(e.target.value)}
                    placeholder="GST %"
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  />
                </div>
                <label className="flex items-center gap-1.5 text-[11px] text-[var(--gvpl-text-sec)]">
                  <input
                    type="checkbox"
                    checked={gstInterstate}
                    onChange={(e) => setGstInterstate(e.target.checked)}
                  />
                  Interstate (IGST)
                </label>
                <div className="space-y-0.5 font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                  {gstInterstate ? (
                    <div>IGST: <strong className="text-[var(--gvpl-text)]">INR {gstSplit.igst.toFixed(2)}</strong></div>
                  ) : (
                    <div>CGST+SGST: <strong className="text-[var(--gvpl-text)]">{gstSplit.cgst.toFixed(2)} + {gstSplit.sgst.toFixed(2)}</strong></div>
                  )}
                  <div>Net Total: <strong className="text-[var(--gvpl-text)]">INR {gstSplit.total.toFixed(2)}</strong></div>
                </div>
              </div>

              {/* Steel Bar Weight */}
              <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-2">
                <div className="flex items-center gap-1.5 text-xs font-extrabold text-[var(--gvpl-accent)]">
                  <Calculator className="h-3.5 w-3.5" /> Bar / Pipe Weight (kg)
                </div>
                <div className="grid grid-cols-3 gap-1 text-[11px]">
                  <select
                    value={barShape}
                    onChange={(e) => setBarShape(e.target.value as 'ROUND_BAR' | 'HEX_BAR' | 'PIPE')}
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-1 text-[var(--gvpl-text)]"
                  >
                    <option value="ROUND_BAR">Round</option>
                    <option value="HEX_BAR">Hex</option>
                    <option value="PIPE">Pipe</option>
                  </select>
                  <input
                    value={barOdMm}
                    onChange={(e) => setBarOdMm(e.target.value)}
                    placeholder="OD mm"
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  />
                  <input
                    value={barLenMm}
                    onChange={(e) => setBarLenMm(e.target.value)}
                    placeholder="Len mm"
                    className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[var(--gvpl-text)]"
                  />
                </div>
                {barShape === 'PIPE' && (
                  <input
                    value={barWallMm}
                    onChange={(e) => setBarWallMm(e.target.value)}
                    placeholder="Wall thickness mm"
                    className="w-full rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[11px] text-[var(--gvpl-text)]"
                  />
                )}
                <div className="font-mono text-[11px] text-[var(--gvpl-text-sec)]">
                  Estimated Wt: <strong className="text-[var(--gvpl-text)]">{steelWeightKg} kg</strong>
                </div>
              </div>
            </div>
          )}

          {/* Records */}
          {(tab === 'ALL' || tab === 'RECORDS') && recordMatches.length > 0 && (
            <div className="space-y-1.5">
              <div className="text-[10px] font-extrabold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
                Live Workspace Records
              </div>
              {recordMatches.map((r, idx) => (
                <button
                  key={idx}
                  type="button"
                  onClick={() => {
                    setDestination(r.dest);
                    onClose();
                  }}
                  className="flex w-full items-center justify-between rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-left text-xs hover:border-[var(--gvpl-accent)]"
                >
                  <div>
                    <div className="font-bold text-[var(--gvpl-text)]">{r.title}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">{r.subtitle}</div>
                  </div>
                  <span className="inline-flex items-center gap-1 text-[10px] font-bold text-[var(--gvpl-accent)]">
                    {r.dest} <ArrowRight className="h-3 w-3" />
                  </span>
                </button>
              ))}
            </div>
          )}

          {/* 108 AI Commands */}
          {(tab === 'ALL' || tab === 'COMMANDS') && commandMatches.length > 0 && (
            <div className="space-y-1.5">
              <div className="flex items-center gap-1.5 text-[10px] font-extrabold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
                <Command className="h-3 w-3" /> AI Power Commands (Run Instantly in Dost 3.0)
              </div>
              <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-2">
                {commandMatches.map((cmd) => (
                  <button
                    key={cmd.id}
                    type="button"
                    onClick={() => {
                      onClose();
                      askDostOnScreen(cmd.prompt);
                    }}
                    className="flex items-start justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2.5 text-left text-xs hover:border-[var(--gvpl-accent)]"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-1.5">
                        <span className="font-mono text-[10px] font-bold text-[var(--gvpl-accent)]">{cmd.slash}</span>
                        <span className="truncate font-bold text-[var(--gvpl-text)]">{cmd.title}</span>
                      </div>
                      <p className="truncate text-[10px] text-[var(--gvpl-text-sec)]">{cmd.description}</p>
                    </div>
                    <Sparkles className="h-3.5 w-3.5 shrink-0 text-[var(--gvpl-accent)]" />
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Modules */}
          {(tab === 'ALL' || tab === 'MODULES') && navMatches.length > 0 && (
            <div className="space-y-1.5">
              <div className="text-[10px] font-extrabold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
                Navigate to Module
              </div>
              <div className="grid grid-cols-2 gap-1.5 sm:grid-cols-4">
                {navMatches.map((n) => (
                  <button
                    key={n.id}
                    type="button"
                    onClick={() => {
                      setDestination(n.id);
                      onClose();
                    }}
                    className="flex items-center justify-between rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-2 text-left text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <span className="truncate">{n.title}</span>
                    <ArrowRight className="h-3 w-3 shrink-0 text-[var(--gvpl-accent)]" />
                  </button>
                ))}
              </div>
            </div>
          )}

          {query.trim() && navMatches.length === 0 && commandMatches.length === 0 && recordMatches.length === 0 && (
            <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] p-6 text-center space-y-2 text-xs text-[var(--gvpl-text-sec)]">
              <div>No exact record or module matched &ldquo;{query}&rdquo;.</div>
              <button
                type="button"
                onClick={() => {
                  const q = query;
                  onClose();
                  askDostOnScreen(q);
                }}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 font-bold text-white"
              >
                <Sparkles className="h-3.5 w-3.5" /> Ask GVPL Dost: &ldquo;{query.slice(0, 32)}&rdquo;
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
