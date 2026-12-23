import React, { useMemo, useState } from 'react';
import { Copy, Download, Printer, Search } from 'lucide-react';
import { Field, Modal, SelectField, StatusBadge } from '../components/UiPrimitives';
import { exportToCsv } from '../lib/csv';
import { fmtInr, openPrintHtmlWindow } from '../lib/phase4Engines';
import {
  ASME_B16_5_FLANGES,
  buildBrandedEngHtml,
  buildFlangeTableHtml,
  calculateGst,
  calculateLiquidFlowSizing,
  computeBomRollup,
  convertUnitCategory,
  cvToKv,
  GVPL_VALVE_TYPES,
  kvToCv,
  VALVE_NPS_SPECS,
  type BomCostRollup,
  type FlowUnit,
  type TaxSplitMode,
} from '../lib/valveEngineeringEngine';
import type { BomDefinitionRecord, CompanyInfo, ItemRecord } from '../types/erp';

export const EngValidationBanner: React.FC<{ errors: string[]; warnings: string[] }> = ({ errors, warnings }) => {
  if (errors.length > 0) {
    return (
      <div className="rounded-lg border border-rose-300 dark:border-rose-800 bg-rose-50 dark:bg-rose-950/40 p-3 text-xs text-rose-800 dark:text-rose-200 space-y-1">
        <div className="font-bold uppercase tracking-wide">Fix Input Error</div>
        {errors.map((e, i) => (
          <div key={i}>{e}</div>
        ))}
      </div>
    );
  }
  if (warnings.length > 0) {
    return (
      <div className="rounded-lg border border-amber-300 dark:border-amber-800 bg-amber-50 dark:bg-amber-950/40 p-3 text-xs text-amber-900 dark:text-amber-200 space-y-1">
        <div className="font-bold uppercase tracking-wide">Engineering Notice</div>
        {warnings.map((w, i) => (
          <div key={i}>{w}</div>
        ))}
      </div>
    );
  }
  return null;
};

export const FlowSizingTab: React.FC<{
  company: CompanyInfo | null;
  onCopy: (text: string, label: string) => void;
}> = ({ company, onCopy }) => {
  const [cvInput, setCvInput] = useState('45');
  const [flowText, setFlowText] = useState('25');
  const [flowUnit, setFlowUnit] = useState<FlowUnit>('M3H');
  const [sgText, setSgText] = useState('1.0');
  const [dpText, setDpText] = useState('1.0');
  const [dpUnit, setDpUnit] = useState<'bar' | 'psi'>('bar');
  const [nps, setNps] = useState('2"');
  const [inletBarText, setInletBarText] = useState('6.0');

  const cvNum = Number(cvInput) || 0;
  const result = useMemo(
    () =>
      calculateLiquidFlowSizing(
        flowText === '' ? NaN : Number(flowText),
        flowUnit,
        sgText === '' ? NaN : Number(sgText),
        dpText === '' ? NaN : Number(dpText),
        dpUnit === 'bar',
        nps,
        Number(inletBarText) || 0
      ),
    [flowText, flowUnit, sgText, dpText, dpUnit, nps, inletBarText]
  );

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex items-center justify-between gap-2">
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Liquid &amp; Gas Quick Flow Sizing</h3>
          {result.valid && <StatusBadge label={result.sizingStatus} />}
        </div>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Flow Rate" value={flowText} onChange={setFlowText} type="number" />
          <SelectField
            label="Flow Unit"
            value={flowUnit}
            options={['M3H', 'GPM', 'LPM']}
            onChange={(v) => setFlowUnit(v as FlowUnit)}
          />
          <Field label="Pressure Drop dP" value={dpText} onChange={setDpText} type="number" />
          <SelectField
            label="dP Unit"
            value={dpUnit}
            options={['bar', 'psi']}
            onChange={(v) => setDpUnit(v as 'bar' | 'psi')}
          />
          <Field label="Specific Gravity (SG)" value={sgText} onChange={setSgText} type="number" />
          <SelectField label="Valve NPS" value={nps} options={VALVE_NPS_SPECS.map((s) => s.nps)} onChange={setNps} />
          <Field label="Inlet Pressure P1 (bar g)" value={inletBarText} onChange={setInletBarText} type="number" />
        </div>
        <EngValidationBanner errors={result.errors} warnings={result.warnings} />
      </div>

      <div className="space-y-4">
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-3">
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Bidirectional Cv / Kv Converter</h3>
          <Field label="Enter Cv or Kv" value={cvInput} onChange={setCvInput} type="number" />
          <div className="grid grid-cols-2 gap-3">
            <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">{cvInput || 0} Cv to Kv</div>
              <div className="text-xl font-bold font-mono tabular-nums text-[var(--gvpl-accent)]">{cvToKv(cvNum).toFixed(2)} Kv</div>
            </div>
            <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
              <div className="text-[11px] text-emerald-700 dark:text-emerald-300">{cvInput || 0} Kv to Cv</div>
              <div className="text-xl font-bold font-mono tabular-nums text-emerald-700 dark:text-emerald-200">{kvToCv(cvNum).toFixed(2)} Cv</div>
            </div>
          </div>
        </div>

        {result.valid && (
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)]">
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">Required Liquid Cv</div>
                <div className="text-2xl font-bold font-mono tabular-nums text-[var(--gvpl-accent)]">{result.requiredCv.toFixed(2)}</div>
              </div>
              <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
                <div className="text-[11px] text-emerald-700 dark:text-emerald-300">Required Liquid Kv</div>
                <div className="text-2xl font-bold font-mono tabular-nums text-emerald-700 dark:text-emerald-200">{result.requiredKv.toFixed(2)}</div>
              </div>
            </div>
            <div className="divide-y divide-[var(--gvpl-border)] text-xs">
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Flow Equivalent</span><span className="font-mono">{result.flowM3h.toFixed(2)} m3/h | {result.flowGpm.toFixed(2)} GPM</span></div>
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Pressure Drop (dP)</span><span className="font-mono">{result.dpBar.toFixed(2)} bar | {result.dpPsi.toFixed(2)} psi</span></div>
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Est. Bore Velocity (NPS {nps})</span><span className="font-mono">{result.estimatedVelocityMs.toFixed(2)} m/s</span></div>
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Gas / Steam Quick Index</span><span className="font-mono">{result.gasQuickCv.toFixed(2)} ({result.gasChokedRisk ? 'Choked risk' : 'Subcritical'})</span></div>
            </div>
            <div className="flex flex-wrap gap-2 pt-2">
              <button
                type="button"
                onClick={() =>
                  onCopy(
                    `Flow Sizing (NPS ${nps}): Flow ${result.flowM3h.toFixed(2)} m3/h (${result.flowGpm.toFixed(2)} GPM), dP ${result.dpBar.toFixed(2)} bar, SG ${sgText} -> Cv ${result.requiredCv.toFixed(2)} / Kv ${result.requiredKv.toFixed(2)}, Velocity ${result.estimatedVelocityMs.toFixed(2)} m/s`,
                    'Flow sizing'
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                <Copy className="w-3.5 h-3.5" /> Copy Summary
              </button>
              <button
                type="button"
                onClick={() =>
                  openPrintHtmlWindow(
                    buildBrandedEngHtml(
                      company,
                      'Valve Cv / Kv Flow Sizing Sheet',
                      `Liquid sizing quick check — Valve NPS ${nps}`,
                      [
                        ['Flow Rate', `${result.flowM3h.toFixed(2)} m3/h (${result.flowGpm.toFixed(2)} US GPM)`],
                        ['Specific Gravity (SG)', sgText],
                        ['Pressure Drop (dP)', `${result.dpBar.toFixed(2)} bar (${result.dpPsi.toFixed(2)} psi)`],
                        ['Inlet Pressure (P1)', `${inletBarText} bar gauge`],
                        ['Required Cv (US)', result.requiredCv.toFixed(2)],
                        ['Required Kv (Metric)', result.requiredKv.toFixed(2)],
                        ['Estimated Bore Velocity', `${result.estimatedVelocityMs.toFixed(2)} m/s`],
                        ['Gas / Steam Quick Index', `${result.gasQuickCv.toFixed(2)} (${result.gasChokedRisk ? 'Choked risk' : 'Subcritical'})`],
                        ['Status', result.sizingStatus.replace(/_/g, ' ')],
                      ]
                    )
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
              >
                <Printer className="w-3.5 h-3.5" /> Branded PDF
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export const FlangeAndCatalogTab: React.FC<{ company: CompanyInfo | null }> = ({ company }) => {
  const [subMode, setSubMode] = useState<'FLANGES' | 'CATALOG'>('FLANGES');
  const [classFilter, setClassFilter] = useState('150#');
  const [query, setQuery] = useState('');

  const filteredFlanges = useMemo(() => {
    const q = query.trim().toLowerCase();
    return ASME_B16_5_FLANGES.filter(
      (f) =>
        (classFilter === 'ALL' || f.pressureClass === classFilter) &&
        (!q || f.nps.toLowerCase().includes(q) || `dn${f.dn}`.includes(q) || f.pressureClass.toLowerCase().includes(q))
    );
  }, [classFilter, query]);

  const filteredCatalog = useMemo(() => {
    const q = query.trim().toLowerCase();
    return GVPL_VALVE_TYPES.filter(
      (v) =>
        !q ||
        v.code.toLowerCase().includes(q) ||
        v.label.toLowerCase().includes(q) ||
        v.family.toLowerCase().includes(q) ||
        v.categoryName.toLowerCase().includes(q)
    );
  }, [query]);

  return (
    <div className="space-y-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-end justify-between gap-3">
        <div className="flex flex-wrap items-end gap-3">
          <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden">
            <button
              type="button"
              onClick={() => setSubMode('FLANGES')}
              className={`px-3 py-2 text-xs font-semibold ${subMode === 'FLANGES' ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'}`}
            >
              ASME B16.5 Flanges
            </button>
            <button
              type="button"
              onClick={() => setSubMode('CATALOG')}
              className={`px-3 py-2 text-xs font-semibold ${subMode === 'CATALOG' ? 'bg-[var(--gvpl-accent)] text-white' : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'}`}
            >
              34-Type Valve Catalog
            </button>
          </div>
          {subMode === 'FLANGES' && (
            <div className="w-36">
              <SelectField label="Class" value={classFilter} options={['ALL', '150#', '300#', '600#']} onChange={setClassFilter} />
            </div>
          )}
          <div className="relative w-64">
            <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={subMode === 'FLANGES' ? 'Search NPS / DN...' : 'Search code / family...'}
              className="w-full pl-8 pr-3 py-2 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
            />
          </div>
        </div>
        <div className="flex items-center gap-2">
          {subMode === 'FLANGES' ? (
            <>
              <button
                type="button"
                onClick={() =>
                  exportToCsv(
                    `ASME_B16_5_Flanges_${classFilter.replace('#', '')}.csv`,
                    ['NPS', 'DN', 'Class', 'OD (mm)', 'PCD (mm)', 'Bolts', 'Hole Dia (mm)', 'Bolt Size (in)', 'RF Height (mm)'],
                    filteredFlanges.map((f) => [f.nps, `DN${f.dn}`, f.pressureClass, f.odMm, f.pcdMm, f.boltCount, f.holeDiaMm, f.boltSizeIn, f.rfHeightMm])
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                <Download className="w-3.5 h-3.5" /> CSV
              </button>
              <button
                type="button"
                onClick={() => openPrintHtmlWindow(buildFlangeTableHtml(company, filteredFlanges, classFilter))}
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
              >
                <Printer className="w-3.5 h-3.5" /> PDF Table
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={() =>
                exportToCsv(
                  'GVPL_34_Valve_Catalog.csv',
                  ['Code', 'Label', 'Family', 'Category', 'Base 15mm Wt (kg)', 'Lead Days', 'Trim Components', 'Routing'],
                  filteredCatalog.map((v) => [
                    v.code,
                    v.label,
                    v.family,
                    v.categoryName,
                    v.baseWeightKg15mm,
                    v.defaultRouting.reduce((a, s) => a + s.days, 0),
                    v.trimComponents.join('; '),
                    v.defaultRouting.map((s) => s.stage).join(' -> '),
                  ])
                )
              }
              className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
            >
              <Download className="w-3.5 h-3.5" /> Export Catalog CSV
            </button>
          )}
        </div>
      </div>

      {subMode === 'FLANGES' ? (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs text-left">
            <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] uppercase tracking-wide border-b border-[var(--gvpl-border)]">
              <tr>
                <th className="px-3 py-2.5">NPS</th>
                <th className="px-3 py-2.5">DN</th>
                <th className="px-3 py-2.5">Class</th>
                <th className="px-3 py-2.5 text-right">OD (mm)</th>
                <th className="px-3 py-2.5 text-right">PCD (mm)</th>
                <th className="px-3 py-2.5 text-right">Bolts</th>
                <th className="px-3 py-2.5 text-right">Hole (mm)</th>
                <th className="px-3 py-2.5">Bolt Dia</th>
                <th className="px-3 py-2.5 text-right">RF (mm)</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)] font-mono tabular-nums">
              {filteredFlanges.map((f) => (
                <tr key={`${f.pressureClass}-${f.nps}`} className="hover:bg-[var(--gvpl-header)]/50">
                  <td className="px-3 py-2 font-bold">{f.nps}</td>
                  <td className="px-3 py-2">DN{f.dn}</td>
                  <td className="px-3 py-2"><StatusBadge label={f.pressureClass} /></td>
                  <td className="px-3 py-2 text-right">{f.odMm.toFixed(1)}</td>
                  <td className="px-3 py-2 text-right">{f.pcdMm.toFixed(1)}</td>
                  <td className="px-3 py-2 text-right">{f.boltCount}</td>
                  <td className="px-3 py-2 text-right">{f.holeDiaMm.toFixed(1)}</td>
                  <td className="px-3 py-2">{f.boltSizeIn}</td>
                  <td className="px-3 py-2 text-right">{f.rfHeightMm.toFixed(1)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {filteredCatalog.map((v) => {
            const totalDays = v.defaultRouting.reduce((a, s) => a + s.days, 0);
            return (
              <div key={v.code} className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <div className="text-sm font-bold text-[var(--gvpl-text)]">{v.code} — {v.label}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">{v.family} • {v.categoryName}</div>
                  </div>
                  <StatusBadge label={`${totalDays.toFixed(1)}d lead`} />
                </div>
                <div className="text-xs text-[var(--gvpl-text-sec)]">
                  <span className="font-semibold">Base 15mm Wt:</span> <span className="font-mono">{v.baseWeightKg15mm.toFixed(1)} kg</span> • <span className="font-semibold">Trim:</span> {v.trimComponents.join(', ')}
                </div>
                <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)] leading-relaxed">
                  {v.defaultRouting.map((s) => s.stage).join(' -> ')}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export const UnitAndGstTab: React.FC<{ onCopy: (text: string, label: string) => void }> = ({ onCopy }) => {
  const [category, setCategory] = useState('Pressure');
  const [inputVal, setInputVal] = useState('100');
  const lines = useMemo(() => convertUnitCategory(category, Number(inputVal) || 0), [category, inputVal]);

  const [amountText, setAmountText] = useState('100000');
  const [gstPctText, setGstPctText] = useState('18');
  const [exclusive, setExclusive] = useState(true);
  const [taxSplit, setTaxSplit] = useState<TaxSplitMode>('LOCAL');

  const gstResult = useMemo(
    () =>
      calculateGst(
        amountText === '' ? NaN : Number(amountText),
        gstPctText === '' ? NaN : Number(gstPctText),
        exclusive,
        taxSplit
      ),
    [amountText, gstPctText, exclusive, taxSplit]
  );

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <div className="flex items-center justify-between gap-2">
          <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Industrial Unit Converter</h3>
          <button
            type="button"
            onClick={() => onCopy(lines.map((l) => `${l.label}: ${l.value}`).join('\n'), 'Conversions')}
            className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
          >
            <Copy className="w-3.5 h-3.5" /> Copy All
          </button>
        </div>
        <div className="grid grid-cols-2 gap-3">
          <SelectField
            label="Quantity"
            value={category}
            options={['Pressure', 'Length / Bore', 'Weight', 'Temperature', 'Torque', 'Flow / Cv-Kv']}
            onChange={setCategory}
          />
          <Field label="Input Value" value={inputVal} onChange={setInputVal} type="number" />
        </div>
        <div className="divide-y divide-[var(--gvpl-border)] text-xs">
          {lines.map((ln) => (
            <div key={ln.label} className="py-2 flex justify-between gap-2">
              <span className="text-[var(--gvpl-text-sec)]">{ln.label}</span>
              <span className="font-mono font-semibold tabular-nums text-[var(--gvpl-text)]">{ln.value}</span>
            </div>
          ))}
        </div>
      </div>

      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
        <h3 className="text-sm font-bold text-[var(--gvpl-text)]">GST Commercial Invoice Calculator</h3>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Amount (INR)" value={amountText} onChange={setAmountText} type="number" />
          <SelectField label="GST Slab" value={`${gstPctText}%`} options={['0%', '5%', '12%', '18%', '28%']} onChange={(v) => setGstPctText(v.replace('%', ''))} />
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => setExclusive(true)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${exclusive ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
          >
            Exclusive (+GST)
          </button>
          <button
            type="button"
            onClick={() => setExclusive(false)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${!exclusive ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
          >
            Inclusive (Extract)
          </button>
          {(['LOCAL', 'INTERSTATE', 'WITHOUT_GST'] as TaxSplitMode[]).map((m) => (
            <button
              key={m}
              type="button"
              onClick={() => setTaxSplit(m)}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${taxSplit === m ? 'bg-slate-800 text-white border-slate-800 dark:bg-slate-200 dark:text-slate-900' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
            >
              {m === 'LOCAL' ? 'CGST+SGST' : m === 'INTERSTATE' ? 'IGST' : 'No GST'}
            </button>
          ))}
        </div>
        <EngValidationBanner errors={gstResult.errors} warnings={[]} />
        {gstResult.valid && (
          <div className="divide-y divide-[var(--gvpl-border)] text-xs">
            <div className="py-2 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Taxable Value</span><span className="font-mono font-semibold">{fmtInr(gstResult.taxableValue)}</span></div>
            {taxSplit === 'LOCAL' && (
              <div className="py-2 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">CGST + SGST</span><span className="font-mono">{fmtInr(gstResult.cgstAmount)} + {fmtInr(gstResult.sgstAmount)}</span></div>
            )}
            {taxSplit === 'INTERSTATE' && (
              <div className="py-2 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">IGST ({gstPctText}%)</span><span className="font-mono">{fmtInr(gstResult.igstAmount)}</span></div>
            )}
            {taxSplit === 'WITHOUT_GST' && (
              <div className="py-2 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">GST</span><span className="font-mono">INR 0.00 (Without GST / Export)</span></div>
            )}
            <div className="py-2.5 flex justify-between text-sm font-bold"><span>Invoice Grand Total</span><span className="font-mono text-[var(--gvpl-accent)]">{fmtInr(gstResult.grandTotal)}</span></div>
          </div>
        )}
      </div>
    </div>
  );
};

export const ErpItemBomPickerModal: React.FC<{
  open: boolean;
  title: string;
  items: ItemRecord[];
  boms: BomDefinitionRecord[];
  includeBoms: boolean;
  onPickItem: (item: ItemRecord) => void;
  onPickBom: (bom: BomDefinitionRecord, rollup: BomCostRollup) => void;
  onClose: () => void;
}> = ({ open, title, items, boms, includeBoms, onPickItem, onPickBom, onClose }) => {
  const [search, setSearch] = useState('');
  const [tab, setTab] = useState<'ITEMS' | 'BOM'>(includeBoms && boms.length > 0 ? 'BOM' : 'ITEMS');

  const filteredItems = useMemo(() => {
    const q = search.trim().toLowerCase();
    return items
      .filter((it) => !q || it.itemName.toLowerCase().includes(q) || it.itemCode.toLowerCase().includes(q) || (it.materialGrade || '').toLowerCase().includes(q))
      .slice(0, 60);
  }, [items, search]);

  const filteredBoms = useMemo(() => {
    const q = search.trim().toLowerCase();
    return boms
      .filter((b) => !q || b.parentItemName.toLowerCase().includes(q) || b.parentItemCode.toLowerCase().includes(q))
      .slice(0, 50)
      .map((b) => ({ bom: b, rollup: computeBomRollup(b, items) }));
  }, [boms, items, search]);

  return (
    <Modal open={open} title={title} onClose={onClose} maxWidthClass="max-w-xl">
      <div className="space-y-3">
        {includeBoms && (
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => setTab('ITEMS')}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${tab === 'ITEMS' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)]'}`}
            >
              Item Master ({items.length})
            </button>
            <button
              type="button"
              onClick={() => setTab('BOM')}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${tab === 'BOM' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)]'}`}
            >
              Valve BOMs ({boms.length})
            </button>
          </div>
        )}
        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search name, code, or grade..."
          className="w-full px-3 py-2 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
        />
        <div className="max-h-80 overflow-y-auto space-y-2">
          {tab === 'BOM' && includeBoms ? (
            filteredBoms.map(({ bom, rollup }) => (
              <button
                key={bom.id || bom.parentItemName}
                type="button"
                onClick={() => onPickBom(bom, rollup)}
                className="w-full text-left p-3 rounded-lg border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] flex items-center justify-between gap-2"
              >
                <div className="min-w-0">
                  <div className="text-xs font-bold text-[var(--gvpl-text)] truncate">{bom.parentItemName || bom.parentItemCode}</div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">{rollup.componentCount} parts • RM: {fmtInr(rollup.totalRmCost)}</div>
                </div>
                <StatusBadge label={fmtInr(rollup.totalCost)} />
              </button>
            ))
          ) : (
            filteredItems.map((it) => (
              <button
                key={it.id || it.itemCode + it.itemName}
                type="button"
                onClick={() => onPickItem(it)}
                className="w-full text-left p-3 rounded-lg border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] flex items-center justify-between gap-2"
              >
                <div className="min-w-0">
                  <div className="text-xs font-bold text-[var(--gvpl-text)] truncate">{it.itemName}</div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">{it.itemCode || 'No code'} • {it.materialGrade || it.itemType} • {it.uom}</div>
                </div>
                <StatusBadge label={fmtInr(it.price)} />
              </button>
            ))
          )}
        </div>
      </div>
    </Modal>
  );
};
