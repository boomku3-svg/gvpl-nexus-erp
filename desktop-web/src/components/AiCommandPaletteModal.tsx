import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRight,
  Calculator,
  Command,
  Compass,
  FileCheck2,
  Flame,
  Gauge,
  GraduationCap,
  Link2,
  Search,
  Sparkles,
  Tag,
  Truck,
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
import {
  buildDeepLinkQuery,
  formatInrAmount,
  scoreTraceabilityMatch,
  type ErpDeepLinkTarget,
} from '../lib/localeAndDeepLink';
import { useDebouncedValue } from '../lib/useDebouncedValue';

type PaletteTab =
  | 'ALL'
  | 'TRACEABILITY'
  | 'MODULES'
  | 'COMMANDS'
  | 'RECORDS'
  | 'CALCULATORS';

type TraceFilter = 'ALL' | 'serial' | 'heat' | 'dc' | 'mtc';

interface PaletteRecordHit {
  id: string;
  title: string;
  subtitle: string;
  badge: string;
  status?: string;
  dest: ErpDestination;
  kind?: ErpDeepLinkTarget['recordKind'];
  code?: string;
  score: number;
}

export interface AiCommandPaletteModalProps {
  open: boolean;
  onClose: () => void;
  onOpenTrainAi: () => void;
}

function updateDeepLinkUrl(target: ErpDeepLinkTarget): void {
  try {
    const qs = buildDeepLinkQuery(target);
    if (qs && typeof window !== 'undefined' && window.history?.replaceState) {
      window.history.replaceState(null, '', `${window.location.pathname}${qs}${window.location.hash}`);
    }
  } catch {
    // ignore restricted history APIs
  }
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
    storeTxns,
    outsourceChallans,
    qcRecords,
    valveSerials,
    ibrMtcs,
    machineDowntime,
    canAccessModule,
  } = useErp();

  const [query, setQuery] = useState('');
  const debouncedQuery = useDebouncedValue(query, 200);
  const [tab, setTab] = useState<PaletteTab>('ALL');
  const [traceFilter, setTraceFilter] = useState<TraceFilter>('ALL');
  const [activeIndex, setActiveIndex] = useState(0);
  const [copiedId, setCopiedId] = useState<string | null>(null);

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

  useEffect(() => {
    setActiveIndex(0);
  }, [debouncedQuery, tab, traceFilter, open]);

  const navMatches = useMemo(() => {
    const q = debouncedQuery.trim().toLowerCase();
    return NAV_ITEMS.filter((n) => canAccessModule(n.id))
      .filter((n) => !q || n.title.toLowerCase().includes(q) || n.group.toLowerCase().includes(q))
      .slice(0, 8);
  }, [debouncedQuery, canAccessModule]);

  const commandMatches = useMemo(() => {
    const q = debouncedQuery.trim().toLowerCase();
    return AI_POWER_COMMANDS.filter(
      (c) =>
        !q ||
        c.title.toLowerCase().includes(q) ||
        c.slash.toLowerCase().includes(q) ||
        c.category.toLowerCase().includes(q) ||
        c.description.toLowerCase().includes(q)
    ).slice(0, 10);
  }, [debouncedQuery]);

  // Indexed Heat Numbers aggregated across live records (zero extra Firestore reads).
  const heatIndex = useMemo(() => {
    const map = new Map<
      string,
      { heat: string; material: string; prcCount: number; qcCount: number; storeCount: number; serialCount: number; mtcCount: number; sampleDest: ErpDestination }
    >();
    const touch = (rawHeat: string, material: string, dest: ErpDestination) => {
      const clean = rawHeat.trim();
      if (!clean) return null;
      const key = clean.toUpperCase();
      let entry = map.get(key);
      if (!entry) {
        entry = {
          heat: clean,
          material: material.trim(),
          prcCount: 0,
          qcCount: 0,
          storeCount: 0,
          serialCount: 0,
          mtcCount: 0,
          sampleDest: dest,
        };
        map.set(key, entry);
      } else if (!entry.material && material.trim()) {
        entry.material = material.trim();
      }
      return entry;
    };
    valveSerials.forEach((s) => {
      [s.bodyHeatNo, s.bonnetHeatNo, s.trimHeatNo].forEach((h) => {
        const e = touch(h || '', s.materialGrade || '', 'QUALITY_NDT');
        if (e) e.serialCount += 1;
      });
    });
    prcOrders.forEach((p) => {
      const e = touch(p.heatNo || '', p.productName || '', 'PRODUCTION');
      if (e) e.prcCount += 1;
    });
    qcRecords.forEach((r) => {
      const e = touch(r.heatNo || '', r.productName || '', 'QUALITY_NDT');
      if (e) e.qcCount += 1;
    });
    storeTxns.forEach((st) => {
      const e = touch(st.heatBatchNo || '', st.itemName || '', 'STORE');
      if (e) e.storeCount += 1;
    });
    ibrMtcs.forEach((m) => {
      const e = touch(m.heatNo || '', m.material || '', 'QUALITY_NDT');
      if (e) e.mtcCount += 1;
    });
    return Array.from(map.values());
  }, [valveSerials, prcOrders, qcRecords, storeTxns, ibrMtcs]);

  const traceabilityHits = useMemo<PaletteRecordHit[]>(() => {
    const q = debouncedQuery.trim().toLowerCase();
    const hits: PaletteRecordHit[] = [];

    const want = (k: Exclude<TraceFilter, 'ALL'>) =>
      traceFilter === 'ALL' || traceFilter === k;

    if (want('serial')) {
      valveSerials.forEach((s) => {
        const sc = q
          ? scoreTraceabilityMatch(q, [
              s.serialNo,
              s.mtcNo,
              s.bodyHeatNo,
              s.bonnetHeatNo,
              s.trimHeatNo,
              s.soNo,
              s.prcNo,
              s.customerName,
              s.productName,
            ])
          : tab === 'TRACEABILITY'
            ? 10
            : 0;
        if (sc > 0 && canAccessModule('QUALITY_NDT')) {
          hits.push({
            id: `serial_${s.id}`,
            title: `${s.serialNo} — ${s.productName || s.valveType || 'Valve'}`,
            subtitle: `Heat: ${s.bodyHeatNo || '-'} | SO: ${s.soNo || '-'} | PRC: ${s.prcNo || '-'} | MTC: ${s.mtcNo || '-'}`,
            badge: 'VALVE SERIAL',
            status: s.finalResult || s.hydroResult || 'PENDING',
            dest: 'QUALITY_NDT',
            kind: 'serial',
            code: s.serialNo,
            score: sc + 5,
          });
        }
      });
    }

    if (want('heat')) {
      heatIndex.forEach((h) => {
        const sc = q
          ? scoreTraceabilityMatch(q, [h.heat, h.material])
          : tab === 'TRACEABILITY'
            ? 8
            : 0;
        if (sc > 0 && canAccessModule(h.sampleDest)) {
          const parts: string[] = [];
          if (h.serialCount) parts.push(`${h.serialCount} serials`);
          if (h.prcCount) parts.push(`${h.prcCount} PRCs`);
          if (h.qcCount) parts.push(`${h.qcCount} QC`);
          if (h.storeCount) parts.push(`${h.storeCount} store`);
          if (h.mtcCount) parts.push(`${h.mtcCount} MTCs`);
          hits.push({
            id: `heat_${h.heat}`,
            title: `Heat No. ${h.heat}`,
            subtitle: `${h.material || 'Material Trace'} | ${parts.join(' / ') || 'Linked record'}`,
            badge: 'HEAT NO',
            status: h.mtcCount > 0 ? 'MTC LINKED' : 'TRACE',
            dest: h.sampleDest,
            kind: 'heat',
            code: h.heat,
            score: sc + 4,
          });
        }
      });
    }

    if (want('dc')) {
      outsourceChallans.forEach((dc) => {
        const sc = q
          ? scoreTraceabilityMatch(q, [
              dc.challanNo,
              dc.vendorName,
              dc.prcNo,
              dc.soNo || '',
              dc.processName,
              dc.materialGrade || '',
              dc.allocatedSerials || '',
            ])
          : tab === 'TRACEABILITY'
            ? 7
            : 0;
        if (sc > 0 && canAccessModule('OUTSOURCE')) {
          hits.push({
            id: `dc_${dc.id}`,
            title: `${dc.challanNo} — ${dc.vendorName}`,
            subtitle: `${dc.processName} | PRC: ${dc.prcNo || '-'} | Pending: ${dc.pendingQty} / ${dc.challanQty}`,
            badge: 'VENDOR DC',
            status: dc.status,
            dest: 'OUTSOURCE',
            kind: 'dc',
            code: dc.challanNo,
            score: sc + 3,
          });
        }
      });
    }

    if (want('mtc')) {
      ibrMtcs.forEach((m) => {
        const sc = q
          ? scoreTraceabilityMatch(q, [
              m.no,
              m.heatNo,
              m.material,
              m.invoiceNo,
              m.custodyLocation,
              m.clientLock,
            ])
          : tab === 'TRACEABILITY'
            ? 7
            : 0;
        if (sc > 0 && canAccessModule('QUALITY_NDT')) {
          hits.push({
            id: `mtc_${m.id}`,
            title: `${m.no} — Heat ${m.heatNo || '-'}`,
            subtitle: `${m.material || 'EN 10204 3.1 / IBR'} | Used ${m.used}/${m.qty} | ${m.custodyLocation || 'In Vault'}`,
            badge: 'MTC / IBR',
            status: m.used >= m.qty && m.qty > 0 ? 'EXHAUSTED' : 'AVAILABLE',
            dest: 'QUALITY_NDT',
            kind: 'mtc',
            code: m.no,
            score: sc + 3,
          });
        }
      });
    }

    return hits
      .sort((a, b) => b.score - a.score || a.title.localeCompare(b.title))
      .slice(0, tab === 'TRACEABILITY' ? 24 : 10);
  }, [
    debouncedQuery,
    tab,
    traceFilter,
    valveSerials,
    heatIndex,
    outsourceChallans,
    ibrMtcs,
    canAccessModule,
  ]);

  const recordMatches = useMemo<PaletteRecordHit[]>(() => {
    const q = debouncedQuery.trim().toLowerCase();
    if (!q) return [];
    const hits: PaletteRecordHit[] = [];
    items
      .filter((i) => i.itemName.toLowerCase().includes(q) || i.itemCode.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((i) =>
        hits.push({
          id: `item_${i.id}`,
          title: i.itemName,
          subtitle: `${i.itemType} | Stock: ${i.stockQty} ${i.uom}`,
          badge: 'ITEM',
          dest: 'ITEM_MASTER',
          kind: 'item',
          code: i.itemCode,
          score: 40,
        })
      );
    parties
      .filter((p) => p.companyName.toLowerCase().includes(q) || p.partyCode.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({
          id: `party_${p.id}`,
          title: p.companyName,
          subtitle: `${p.partyType} | ${p.city || p.state || 'India'}`,
          badge: 'PARTY',
          dest: 'ACCOUNT_MASTER',
          kind: 'party',
          code: p.partyCode,
          score: 38,
        })
      );
    prcOrders
      .filter((p) => p.prcNo.toLowerCase().includes(q) || p.productName.toLowerCase().includes(q) || (p.heatNo || '').toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({
          id: `prc_${p.id}`,
          title: `${p.prcNo} — ${p.productName}`,
          subtitle: `Stage: ${p.currentStage} | Qty ${p.qty} | Heat: ${p.heatNo || '-'}`,
          badge: 'PRC',
          status: p.status,
          dest: 'PRODUCTION',
          kind: 'prc',
          code: p.prcNo,
          score: 45,
        })
      );
    purchaseDocs
      .filter((p) => p.docNo.toLowerCase().includes(q) || p.partyName.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((p) =>
        hits.push({
          id: `po_${p.id}`,
          title: `${p.docNo} — ${p.partyName || p.itemName}`,
          subtitle: `${p.docType} | ${p.status}`,
          badge: p.docType,
          status: p.status,
          dest: 'PURCHASE',
          code: p.docNo,
          score: 35,
        })
      );
    salesDocs
      .filter((s) => s.docNo.toLowerCase().includes(q) || s.customerName.toLowerCase().includes(q))
      .slice(0, 4)
      .forEach((s) =>
        hits.push({
          id: `so_${s.id}`,
          title: `${s.docNo} — ${s.customerName}`,
          subtitle: `${s.docType} | ${formatInrAmount(s.netAmount || 0, false)} | ${s.status}`,
          badge: s.docType,
          status: s.status,
          dest: 'SALES',
          kind: 'order',
          code: s.docNo,
          score: 46,
        })
      );
    machineDowntime
      .filter((m) => m.machineName.toLowerCase().includes(q) || (m.logNo || '').toLowerCase().includes(q))
      .slice(0, 3)
      .forEach((m) =>
        hits.push({
          id: `mnt_${m.id}`,
          title: `${m.logNo || 'MNT'} — ${m.machineName}`,
          subtitle: `${m.status} | ${m.activityName || m.category}`,
          badge: 'MAINT',
          status: m.status,
          dest: 'MAINTENANCE',
          code: m.logNo,
          score: 30,
        })
      );
    return hits.slice(0, 12);
  }, [debouncedQuery, items, parties, prcOrders, purchaseDocs, salesDocs, machineDowntime]);

  const combinedInteractiveHits = useMemo(() => {
    if (tab === 'TRACEABILITY') return traceabilityHits;
    if (tab === 'RECORDS') return [...traceabilityHits, ...recordMatches].slice(0, 20);
    if (tab === 'ALL') return [...traceabilityHits, ...recordMatches].slice(0, 18);
    return [];
  }, [tab, traceabilityHits, recordMatches]);

  const openHit = (hit: PaletteRecordHit) => {
    updateDeepLinkUrl({
      module: hit.dest,
      recordCode: hit.code,
      recordKind: hit.kind,
    });
    setDestination(hit.dest);
    onClose();
  };

  const copyDeepLink = (e: React.MouseEvent, hit: PaletteRecordHit) => {
    e.stopPropagation();
    const qs = buildDeepLinkQuery({
      module: hit.dest,
      recordCode: hit.code,
      recordKind: hit.kind,
    });
    const fullUrl =
      typeof window !== 'undefined'
        ? `${window.location.origin}${window.location.pathname}${qs}`
        : qs;
    if (navigator.clipboard?.writeText) {
      navigator.clipboard.writeText(fullUrl).catch(() => {});
    }
    setCopiedId(hit.id);
    window.setTimeout(() => setCopiedId((prev) => (prev === hit.id ? null : prev)), 1600);
  };

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
      } else if (e.key === 'ArrowDown' && combinedInteractiveHits.length > 0) {
        e.preventDefault();
        setActiveIndex((prev) => (prev + 1) % combinedInteractiveHits.length);
      } else if (e.key === 'ArrowUp' && combinedInteractiveHits.length > 0) {
        e.preventDefault();
        setActiveIndex((prev) =>
          prev <= 0 ? combinedInteractiveHits.length - 1 : prev - 1
        );
      } else if (
        e.key === 'Enter' &&
        combinedInteractiveHits.length > 0 &&
        (tab === 'TRACEABILITY' || tab === 'RECORDS' || tab === 'ALL')
      ) {
        const active = combinedInteractiveHits[activeIndex];
        if (active) {
          e.preventDefault();
          openHit(active);
        }
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center bg-slate-950/60 p-4 pt-10"
      role="dialog"
      aria-modal="true"
      aria-label="Global ERP Command Palette"
      data-testid="command-palette-modal"
    >
      <div className="flex max-h-[85vh] w-full max-w-3xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        {/* Search Bar */}
        <div className="flex items-center gap-2.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-4 py-3">
          <Search className="h-4 w-4 text-[var(--gvpl-accent)] shrink-0" />
          <input
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search Valve Serial, Heat No., Vendor DC, MTC, PRC, SO, /commands..."
            data-testid="command-palette-input"
            className="flex-1 bg-transparent text-sm text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none"
          />
          <kbd className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-1.5 py-0.5 font-mono text-[10px] text-[var(--gvpl-text-meta)]">
            Ctrl+K
          </kbd>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Command Palette"
            title="Close (Esc)"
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
                { id: 'TRACEABILITY', label: `Traceability (${valveSerials.length + ibrMtcs.length})` },
                { id: 'RECORDS', label: 'Records' },
                { id: 'MODULES', label: 'Modules' },
                { id: 'COMMANDS', label: '108 AI Commands' },
                { id: 'CALCULATORS', label: 'Calculators' },
              ] as Array<{ id: PaletteTab; label: string }>
            ).map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id)}
                data-testid={`palette-tab-${t.id.toLowerCase()}`}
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
              <GraduationCap className="h-3 w-3" /> Train AI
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
              <Compass className="h-3 w-3" /> Guide
            </button>
          </div>
        </div>

        {/* Traceability Sub-Filters */}
        {(tab === 'TRACEABILITY' || (tab === 'ALL' && debouncedQuery.trim().length > 0)) && (
          <div className="flex flex-wrap items-center gap-1.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-4 py-1.5">
            {(
              [
                { id: 'ALL', label: 'All Trace', icon: Search },
                { id: 'serial', label: `Valve Serials (${valveSerials.length})`, icon: Tag },
                { id: 'heat', label: `Heat Nos (${heatIndex.length})`, icon: Flame },
                { id: 'dc', label: `Vendor DCs (${outsourceChallans.length})`, icon: Truck },
                { id: 'mtc', label: `MTC / IBR (${ibrMtcs.length})`, icon: FileCheck2 },
              ] as Array<{ id: TraceFilter; label: string; icon: React.ComponentType<{ className?: string }> }>
            ).map((chip) => {
              const Icon = chip.icon;
              return (
                <button
                  key={chip.id}
                  type="button"
                  onClick={() => setTraceFilter(chip.id)}
                  data-testid={`trace-chip-${chip.id}`}
                  className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[10px] font-bold transition-colors ${
                    traceFilter === chip.id
                      ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                      : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]/60'
                  }`}
                >
                  <Icon className="h-3 w-3" />
                  {chip.label}
                </button>
              );
            })}
          </div>
        )}

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-4 space-y-4">
          {/* Offline Calculators */}
          {(tab === 'CALCULATORS' || (tab === 'ALL' && /api|598|gst|bar|pipe|weight|calc|pressure/.test(debouncedQuery.toLowerCase()))) && (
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
                <div className="space-y-0.5 font-mono text-[11px] tabular-nums text-[var(--gvpl-text-sec)]">
                  <div>Shell Test: <strong className="text-[var(--gvpl-text)]">{api598.shellTestBar} bar</strong> ({api598.shellTestPsi} PSI)</div>
                  <div>Seat Hydro: <strong className="text-[var(--gvpl-text)]">{api598.seatHydroBar} bar</strong> ({api598.seatHydroPsi} PSI)</div>
                  <div>Pneumatic: <strong className="text-[var(--gvpl-text)]">{api598.seatPneumaticBar} bar</strong> | Hold {api598.recommendedHoldSec}s</div>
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
                <div className="space-y-0.5 font-mono text-[11px] tabular-nums text-[var(--gvpl-text-sec)]">
                  {gstInterstate ? (
                    <div>IGST: <strong className="text-[var(--gvpl-text)]">{formatInrAmount(gstSplit.igst)}</strong></div>
                  ) : (
                    <div>CGST+SGST: <strong className="text-[var(--gvpl-text)]">{gstSplit.cgst.toFixed(2)} + {gstSplit.sgst.toFixed(2)}</strong></div>
                  )}
                  <div>Net Total: <strong className="text-[var(--gvpl-text)]">{formatInrAmount(gstSplit.total)}</strong></div>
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
                <div className="font-mono text-[11px] tabular-nums text-[var(--gvpl-text-sec)]">
                  Estimated Wt: <strong className="text-[var(--gvpl-text)]">{steelWeightKg} kg</strong>
                </div>
              </div>
            </div>
          )}

          {/* Traceability & Live Records */}
          {(tab === 'TRACEABILITY' || tab === 'RECORDS' || tab === 'ALL') && combinedInteractiveHits.length > 0 && (
            <div className="space-y-1.5">
              <div className="flex items-center justify-between text-[10px] font-extrabold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
                <span>
                  {tab === 'TRACEABILITY'
                    ? 'Valve Serials, Heat Numbers, Vendor DCs & MTCs'
                    : 'Traceability & Workspace Records'}
                </span>
                <span className="font-mono font-normal">Up/Down + Enter to open</span>
              </div>
              {combinedInteractiveHits.map((r, idx) => {
                const isActive = idx === activeIndex;
                return (
                  <button
                    key={r.id}
                    type="button"
                    onMouseEnter={() => setActiveIndex(idx)}
                    onClick={() => openHit(r)}
                    className={`flex w-full items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-xs transition-colors ${
                      isActive
                        ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:border-[var(--gvpl-accent)]'
                    }`}
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="rounded bg-[var(--gvpl-card)] px-1.5 py-0.5 font-mono text-[9px] font-extrabold tracking-wide text-[var(--gvpl-accent)] border border-[var(--gvpl-border)]">
                          {r.badge}
                        </span>
                        {r.status && (
                          <span
                            className={`rounded px-1.5 py-0.5 font-mono text-[9px] font-bold ${
                              /FAIL|REJECT|VOID|HOLD|EXHAUSTED/i.test(r.status)
                                ? 'bg-rose-100 text-rose-800 dark:bg-rose-950/60 dark:text-rose-300'
                                : /PASS|COMPLET|AVAILABLE|LINKED/i.test(r.status)
                                  ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300'
                                  : 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300'
                            }`}
                          >
                            {r.status}
                          </span>
                        )}
                        <span className="truncate font-bold text-[var(--gvpl-text)]">{r.title}</span>
                      </div>
                      <div className="mt-0.5 truncate font-mono text-[10px] tabular-nums text-[var(--gvpl-text-sec)]">
                        {r.subtitle}
                      </div>
                    </div>
                    <div className="flex shrink-0 items-center gap-1.5">
                      {r.code && (
                        <span
                          role="button"
                          tabIndex={0}
                          onClick={(e) => copyDeepLink(e, r)}
                          onKeyDown={(e) => {
                            if (e.key === 'Enter' || e.key === ' ') {
                              e.preventDefault();
                              copyDeepLink(e as unknown as React.MouseEvent, r);
                            }
                          }}
                          title="Copy shareable link"
                          aria-label={`Copy shareable link for ${r.code}`}
                          className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-1 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] inline-flex items-center gap-1"
                        >
                          <Link2 className="h-3 w-3" />
                          {copiedId === r.id ? 'Copied' : 'Link'}
                        </span>
                      )}
                      <span className="inline-flex items-center gap-1 text-[10px] font-bold text-[var(--gvpl-accent)]">
                        {r.dest} <ArrowRight className="h-3 w-3" />
                      </span>
                    </div>
                  </button>
                );
              })}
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
                      updateDeepLinkUrl({ module: n.id });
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

          {debouncedQuery.trim() &&
            navMatches.length === 0 &&
            commandMatches.length === 0 &&
            combinedInteractiveHits.length === 0 && (
              <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] p-6 text-center space-y-2 text-xs text-[var(--gvpl-text-sec)]">
                <div>No exact Valve Serial, Heat No., DC, MTC, or module matched &ldquo;{debouncedQuery}&rdquo;.</div>
                <div className="flex flex-wrap items-center justify-center gap-2">
                  {traceFilter !== 'ALL' && (
                    <button
                      type="button"
                      onClick={() => setTraceFilter('ALL')}
                      className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                    >
                      Clear filter
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => {
                      const q = debouncedQuery;
                      onClose();
                      askDostOnScreen(q);
                    }}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 font-bold text-white"
                  >
                    <Sparkles className="h-3.5 w-3.5" /> Ask GVPL Dost
                  </button>
                </div>
              </div>
            )}
        </div>

        {/* Footer Hint */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-4 py-1.5 text-[10px] text-[var(--gvpl-text-meta)]">
          <span>Shortcut: Ctrl+K to open, Esc to close</span>
          <span>Live local index: {valveSerials.length} serials | {heatIndex.length} heats | {outsourceChallans.length} DCs | {ibrMtcs.length} MTCs</span>
        </div>
      </div>
    </div>
  );
};
