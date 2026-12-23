import React, { useMemo, useState } from 'react';
import {
  ArrowRight,
  Calculator,
  Copy,
  Download,
  FilePlus2,
  Gauge,
  Printer,
  Scale,
  Table2,
  Waves,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, SelectField, StatusBadge } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { fmtInr, openPrintHtmlWindow } from '../lib/phase4Engines';
import { serializeSalesLines, type SalesLineItem } from '../lib/salesHelpers';
import {
  buildBrandedEngHtml,
  calculateApi598,
  calculateValveCosting,
  calculateWeight,
  convertFromBar,
  ENGINEERING_PRESSURE_CLASSES,
  MATERIAL_GROUPS,
  pressureUnitLabel,
  VALVE_ALLOYS,
  VALVE_NPS_SPECS,
  WEIGHT_SHAPES,
  type PressureUnit,
  type PricingMode,
  type SeatType,
  type TaxSplitMode,
  type ValveTestCategory,
  type WeightShape,
} from '../lib/valveEngineeringEngine';
import {
  EngValidationBanner,
  ErpItemBomPickerModal,
  FlangeAndCatalogTab,
  FlowSizingTab,
  UnitAndGstTab,
} from './EngineeringToolsSecondaryTabs';
import type { SalesDocRecord } from '../types/erp';

type EngTabKey = 'WEIGHT' | 'PRESSURE' | 'COSTING' | 'FLOW' | 'STANDARDS' | 'CONVERTER';

const TABS: Array<{ key: EngTabKey; label: string; icon: React.ReactNode }> = [
  { key: 'WEIGHT', label: 'Alloy Weight & Cost', icon: <Scale className="w-3.5 h-3.5" /> },
  { key: 'PRESSURE', label: 'API 598 / B16.34', icon: <Gauge className="w-3.5 h-3.5" /> },
  { key: 'COSTING', label: 'Costing & Quote', icon: <Calculator className="w-3.5 h-3.5" /> },
  { key: 'FLOW', label: 'Cv / Kv Sizing', icon: <Waves className="w-3.5 h-3.5" /> },
  { key: 'STANDARDS', label: 'Flanges & Catalog', icon: <Table2 className="w-3.5 h-3.5" /> },
  { key: 'CONVERTER', label: 'Unit & GST', icon: <Wrench className="w-3.5 h-3.5" /> },
];

export const EngineeringToolsView: React.FC = () => {
  const { items, bomDefinitions, companyInfo, setPendingSalesPrefill, setDestination, setSalesSubSection, notify } = useErp();

  const [activeTab, setActiveTab] = useState<EngTabKey>('WEIGHT');

  // Shared Weight -> Costing handoff state
  const [rmCostText, setRmCostText] = useState('1450');
  const [rmSource, setRmSource] = useState('');
  const [bodyMaterial, setBodyMaterial] = useState('ASTM A105 / WCB');

  const copyText = (text: string, label: string) => {
    if (navigator.clipboard?.writeText) {
      navigator.clipboard.writeText(text).then(
        () => notify(`${label} copied to clipboard.`, 'success'),
        () => notify(`Unable to copy ${label}.`, 'error')
      );
    } else {
      notify(`${label} ready.`, 'info');
    }
  };

  // ---------------- TAB 1: WEIGHT STATE ----------------
  const [shape, setShape] = useState<WeightShape>('ROUND_BAR');
  const [alloyKey, setAlloyKey] = useState(VALVE_ALLOYS[0].key);
  const [dimA, setDimA] = useState('75');
  const [dimB, setDimB] = useState('35');
  const [lengthMm, setLengthMm] = useState('1000');
  const [weightQty, setWeightQty] = useState('10');
  const [ratePerKg, setRatePerKg] = useState('115');
  const [wastagePct, setWastagePct] = useState('5');
  const [rateSource, setRateSource] = useState('');
  const [weightPickerOpen, setWeightPickerOpen] = useState(false);

  const alloy = VALVE_ALLOYS.find((a) => a.key === alloyKey) || VALVE_ALLOYS[0];
  const needsDimB = shape === 'HOLLOW_PIPE' || shape === 'FLANGE_RING' || shape === 'PLATE_FLAT';
  const weightRes = useMemo(
    () =>
      calculateWeight(
        shape,
        alloy.densityGcm3,
        dimA === '' ? NaN : Number(dimA),
        needsDimB ? (dimB === '' ? NaN : Number(dimB)) : 0,
        lengthMm === '' ? NaN : Number(lengthMm),
        weightQty === '' ? NaN : Number(weightQty),
        ratePerKg === '' ? NaN : Number(ratePerKg),
        wastagePct === '' ? NaN : Number(wastagePct)
      ),
    [shape, alloy, dimA, dimB, needsDimB, lengthMm, weightQty, ratePerKg, wastagePct]
  );

  const dimSummary =
    shape === 'ROUND_BAR'
      ? `OD ${dimA}mm x L ${lengthMm}mm`
      : shape === 'SQUARE_BAR'
        ? `Side ${dimA}mm x L ${lengthMm}mm`
        : shape === 'HEX_BAR'
          ? `AF ${dimA}mm x L ${lengthMm}mm`
          : shape === 'PLATE_FLAT'
            ? `W ${dimA}mm x T ${dimB}mm x L ${lengthMm}mm`
            : `OD ${dimA}mm / ID ${dimB}mm x L/T ${lengthMm}mm`;

  // ---------------- TAB 2: API 598 STATE ----------------
  const [pClass, setPClass] = useState('800#');
  const [matGroupKey, setMatGroupKey] = useState(MATERIAL_GROUPS[0].key);
  const [nps, setNps] = useState('2"');
  const [valveCat, setValveCat] = useState<ValveTestCategory>('NON_CHECK');
  const [seatType, setSeatType] = useState<SeatType>('METAL');
  const [pUnit, setPUnit] = useState<PressureUnit>('BAR');

  const apiRes = useMemo(
    () => calculateApi598(pClass, matGroupKey, nps, valveCat, seatType),
    [pClass, matGroupKey, nps, valveCat, seatType]
  );
  const uLabel = pressureUnitLabel(pUnit);

  // ---------------- TAB 3: COSTING STATE ----------------
  const [valveType, setValveType] = useState('Forged Gate Valve');
  const [valveSize, setValveSize] = useState('2"');
  const [costClass, setCostClass] = useState('800#');
  const [batchQty, setBatchQty] = useState('25');
  const [machCost, setMachCost] = useState('620');
  const [trimTestCost, setTrimTestCost] = useState('380');
  const [overheadPct, setOverheadPct] = useState('12');
  const [pricingPct, setPricingPct] = useState('18');
  const [pricingMode, setPricingMode] = useState<PricingMode>('MARGIN');
  const [gstPct, setGstPct] = useState('18');
  const [taxSplit, setTaxSplit] = useState<TaxSplitMode>('LOCAL');
  const [costPickerOpen, setCostPickerOpen] = useState(false);

  const costRes = useMemo(
    () =>
      calculateValveCosting({
        rmCostPerUnit: rmCostText === '' ? NaN : Number(rmCostText),
        machiningCostPerUnit: machCost === '' ? NaN : Number(machCost),
        trimTestingCostPerUnit: trimTestCost === '' ? NaN : Number(trimTestCost),
        overheadPct: overheadPct === '' ? NaN : Number(overheadPct),
        pricingPct: pricingPct === '' ? NaN : Number(pricingPct),
        pricingMode,
        qty: batchQty === '' ? NaN : Number(batchQty),
        gstPct: gstPct === '' ? NaN : Number(gstPct),
        taxSplitMode: taxSplit,
      }),
    [rmCostText, machCost, trimTestCost, overheadPct, pricingPct, pricingMode, batchQty, gstPct, taxSplit]
  );

  const handleCreateQuotationDraft = () => {
    if (!costRes.valid) return;
    const qtyNum = Number(batchQty) || 1;
    const gstNum = taxSplit === 'WITHOUT_GST' ? 0 : Number(gstPct) || 0;
    const line: SalesLineItem = {
      itemId: '',
      itemCode: '',
      itemName: `${valveType} ${valveSize} ${costClass} (${bodyMaterial})`,
      partDrgNo: '',
      materialGrade: bodyMaterial,
      hsnCode: '84818030',
      uom: 'NOS',
      fgWeightKg: 0,
      annualVol: 0,
      moqQty: 1,
      qty: qtyNum,
      price: Number(costRes.sellUnitPrice.toFixed(2)),
      toolCost: 0,
      discPercent: 0,
      gstPercent: gstNum,
      revisionNo: '',
      drawingReceipt: 'NO',
      deliveryDate: '',
      remark: `From Valve Engineering Tools (${pricingMode === 'MARGIN' ? 'Margin' : 'Markup'} ${pricingPct}%)`,
      feasibilityStatus: 'PENDING',
      estLeadTimeDays: 0,
      feasibilityNote: '',
    };
    const draft: SalesDocRecord = {
      id: '',
      docType: 'QUOTATION',
      docNo: '',
      docDate: todayIsoDate(),
      revNo: '00',
      customerName: '',
      customerGstin: '',
      currency: 'INR',
      gstType: taxSplit,
      refNo: '',
      refDate: '',
      deliveryDate: '',
      sourceDocId: '',
      sourceDocNo: '',
      feasibleStatus: 'PENDING',
      status: 'PENDING',
      itemsJson: serializeSalesLines([line]),
      subTotal: costRes.batchSubTotal,
      freightAmount: 0,
      packingAmount: 0,
      cgstAmount: costRes.cgstAmount,
      sgstAmount: costRes.sgstAmount,
      igstAmount: costRes.igstAmount,
      roundOffAmount: 0,
      netAmount: costRes.batchGrandTotal,
      termsAndConditions: '',
      approvedBy: '',
      approvedDate: '',
      createdByName: '',
      updatedByName: '',
      remark: `Engineered Quote: ${valveType} | Size ${valveSize} | Class ${costClass} | ${bodyMaterial} | Eff. Margin ${costRes.effectiveMarginPct.toFixed(1)}%`,
      memberUids: [],
      createdBy: '',
    };
    setPendingSalesPrefill({ mode: 'QUOTATION', sourceEnquiry: draft });
    setSalesSubSection('QUOTATION');
    setDestination('SALES');
    notify('Draft quotation opened in Sales Quotations.', 'success');
  };

  return (
    <div className="space-y-4">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-bold text-[var(--gvpl-text)]">Valve Engineering Tools</h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Alloy weight &amp; wastage, exact ASME B16.34 / API 598 Table 4 &amp; 6, Costing &amp; Quotes, Cv/Kv flow sizing, Flanges &amp; converters
          </p>
        </div>
        <StatusBadge label="ASME B16.34 / API 598" />
      </div>

      <div className="flex flex-wrap gap-2">
        {TABS.map((tb) => (
          <button
            key={tb.key}
            type="button"
            onClick={() => setActiveTab(tb.key)}
            className={`inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-md border transition ${
              activeTab === tb.key
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            {tb.icon} {tb.label}
          </button>
        ))}
      </div>

      {activeTab === 'WEIGHT' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Raw Material Weight &amp; Wastage</h3>
              <button
                type="button"
                onClick={() => setWeightPickerOpen(true)}
                className="px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                Pull ERP Rate
              </button>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <SelectField
                label="Section / Forging Shape"
                value={WEIGHT_SHAPES.find((s) => s.key === shape)?.label || ''}
                options={WEIGHT_SHAPES.map((s) => s.label)}
                onChange={(lbl) => {
                  const found = WEIGHT_SHAPES.find((s) => s.label === lbl);
                  if (found) setShape(found.key);
                }}
              />
              <SelectField
                label="Valve Material Grade"
                value={alloy.label}
                options={VALVE_ALLOYS.map((a) => a.label)}
                onChange={(lbl) => {
                  const found = VALVE_ALLOYS.find((a) => a.label === lbl);
                  if (found) {
                    setAlloyKey(found.key);
                    if (!rateSource) setRatePerKg(String(found.defaultRatePerKg));
                  }
                }}
              />
              <Field
                label={shape === 'ROUND_BAR' ? 'Diameter OD (mm)' : shape === 'SQUARE_BAR' ? 'Side Width (mm)' : shape === 'HEX_BAR' ? 'Across Flats AF (mm)' : shape === 'PLATE_FLAT' ? 'Width (mm)' : 'Outer Dia OD (mm)'}
                value={dimA}
                onChange={setDimA}
                type="number"
              />
              {needsDimB && (
                <Field label={shape === 'PLATE_FLAT' ? 'Thickness (mm)' : 'Inner Bore ID (mm)'} value={dimB} onChange={setDimB} type="number" />
              )}
              <Field label={shape === 'FLANGE_RING' ? 'Thickness (mm)' : 'Length (mm)'} value={lengthMm} onChange={setLengthMm} type="number" />
              <Field label="Quantity (Nos)" value={weightQty} onChange={setWeightQty} type="number" />
              <Field label="Rate / kg (INR)" value={ratePerKg} onChange={(v) => { setRatePerKg(v); setRateSource(''); }} type="number" />
              <Field label="Saw Kerf / Wastage %" value={wastagePct} onChange={setWastagePct} type="number" />
            </div>
            {rateSource && <StatusBadge label={`Live ERP: ${rateSource}`} />}
            <EngValidationBanner errors={weightRes.errors} warnings={weightRes.warnings} />
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Weight &amp; RM Cost Summary</h3>
            {weightRes.valid ? (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Net Unit Weight</div>
                    <div className="text-xl font-bold font-mono tabular-nums">{weightRes.unitNetKg.toFixed(3)} kg</div>
                  </div>
                  <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Gross Unit Wt (+{wastagePct}%)</div>
                    <div className="text-xl font-bold font-mono tabular-nums text-[var(--gvpl-accent)]">{weightRes.unitGrossKg.toFixed(3)} kg</div>
                  </div>
                  <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Total Gross Wt</div>
                    <div className="text-lg font-bold font-mono tabular-nums">{weightRes.totalGrossKg.toFixed(3)} kg ({weightRes.totalMetricTons.toFixed(3)} MT)</div>
                  </div>
                  <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
                    <div className="text-[11px] text-emerald-700 dark:text-emerald-300">Total RM Cost</div>
                    <div className="text-lg font-bold font-mono tabular-nums text-emerald-700 dark:text-emerald-200">{fmtInr(weightRes.totalMaterialCost)}</div>
                  </div>
                </div>
                <div className="divide-y divide-[var(--gvpl-border)] text-xs">
                  <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Density</span><span className="font-mono">{alloy.densityGcm3} g/cm3 ({alloy.specNote})</span></div>
                  <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Total Cutting Allowance</span><span className="font-mono">{weightRes.wastageKg.toFixed(3)} kg</span></div>
                  <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Unit RM Cost</span><span className="font-mono font-semibold">{fmtInr(weightRes.unitMaterialCost)}</span></div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    setRmCostText(weightRes.unitMaterialCost.toFixed(2));
                    const shortGrade = alloy.label.split(' (')[0];
                    setRmSource(`From Weight Calculator (${shortGrade})`);
                    setBodyMaterial(shortGrade);
                    setActiveTab('COSTING');
                    notify(`Sent ${fmtInr(weightRes.unitMaterialCost)}/pc to Costing & Quote.`, 'success');
                  }}
                  className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                >
                  Send Unit RM Cost to Costing <ArrowRight className="w-3.5 h-3.5" />
                </button>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() =>
                      copyText(
                        `${companyInfo?.companyName || 'GVPL'} — RM Weight\nShape: ${shape} | Grade: ${alloy.label}\nDims: ${dimSummary} | Qty: ${weightQty} | Wastage: ${wastagePct}%\nNet Unit: ${weightRes.unitNetKg.toFixed(3)} kg | Gross Unit: ${weightRes.unitGrossKg.toFixed(3)} kg\nTotal Gross: ${weightRes.totalGrossKg.toFixed(3)} kg (${weightRes.totalMetricTons.toFixed(3)} MT)\nTotal Cost: ${fmtInr(weightRes.totalMaterialCost)}`,
                        'Weight estimate'
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Copy className="w-3.5 h-3.5" /> Copy
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      openPrintHtmlWindow(
                        buildBrandedEngHtml(companyInfo, 'Raw Material Weight & Cost Estimate', `${shape} — ${alloy.label}`, [
                          ['Dimensions', dimSummary],
                          ['Density', `${alloy.densityGcm3} g/cm3`],
                          ['Quantity', `${weightQty} Nos`],
                          ['Wastage %', `${wastagePct}%`],
                          ['Net Unit Weight', `${weightRes.unitNetKg.toFixed(3)} kg`],
                          ['Gross Unit Weight', `${weightRes.unitGrossKg.toFixed(3)} kg`],
                          ['Total Gross Weight', `${weightRes.totalGrossKg.toFixed(3)} kg (${weightRes.totalMetricTons.toFixed(3)} MT)`],
                          ['Unit RM Cost', fmtInr(weightRes.unitMaterialCost)],
                          ['Total RM Cost', fmtInr(weightRes.totalMaterialCost)],
                        ])
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Printer className="w-3.5 h-3.5" /> Branded PDF
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      exportToCsv(
                        'GVPL_RM_Weight.csv',
                        ['Shape', 'Grade', 'Dimensions', 'Qty', 'Wastage %', 'Net Unit kg', 'Gross Unit kg', 'Total Gross kg', 'Rate/kg', 'Total Cost'],
                        [[shape, alloy.label, dimSummary, weightQty, wastagePct, weightRes.unitNetKg.toFixed(3), weightRes.unitGrossKg.toFixed(3), weightRes.totalGrossKg.toFixed(3), ratePerKg, weightRes.totalMaterialCost.toFixed(2)]]
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Download className="w-3.5 h-3.5" /> CSV
                  </button>
                </div>
              </>
            ) : (
              <div className="text-xs text-[var(--gvpl-text-sec)] py-8 text-center">Fix input errors on the left to view calculated weights and cost.</div>
            )}
          </div>
          <ErpItemBomPickerModal
            open={weightPickerOpen}
            title="Pull RM Rate from Item Master"
            items={items}
            boms={[]}
            includeBoms={false}
            onPickItem={(it) => {
              if (it.price > 0) {
                setRatePerKg(it.price.toFixed(2));
                setRateSource(`Item: ${it.itemCode || it.itemName}`);
              }
              setWeightPickerOpen(false);
              notify(`Pulled rate ${fmtInr(it.price)} from ${it.itemName}.`, 'success');
            }}
            onPickBom={() => setWeightPickerOpen(false)}
            onClose={() => setWeightPickerOpen(false)}
          />
        </div>
      )}

      {activeTab === 'PRESSURE' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">ASME B16.34 / API 598 Parameters</h3>
              <StatusBadge label={apiRes.isPnSeries ? 'EN PN' : apiRes.materialGroup.asmeTable} />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <SelectField label="Class / PN" value={pClass} options={ENGINEERING_PRESSURE_CLASSES} onChange={setPClass} />
              <SelectField
                label="Nominal Size (NPS)"
                value={`${nps} (DN${apiRes.npsSpec.dn})`}
                options={VALVE_NPS_SPECS.map((s) => `${s.nps} (DN${s.dn})`)}
                onChange={(lbl) => setNps(lbl.split(' ')[0])}
              />
            </div>
            <SelectField
              label="Body Material Group (ASME B16.34)"
              value={apiRes.materialGroup.label}
              options={MATERIAL_GROUPS.map((g) => g.label)}
              onChange={(lbl) => {
                const g = MATERIAL_GROUPS.find((x) => x.label === lbl);
                if (g) setMatGroupKey(g.key);
              }}
            />
            <div className="grid grid-cols-2 gap-3">
              <SelectField
                label="Valve Type"
                value={valveCat === 'NON_CHECK' ? 'Gate / Globe / Ball / Butterfly' : 'Check / NRV Valve'}
                options={['Gate / Globe / Ball / Butterfly', 'Check / NRV Valve']}
                onChange={(lbl) => setValveCat(lbl.startsWith('Check') ? 'CHECK' : 'NON_CHECK')}
              />
              <SelectField
                label="Seat Type"
                value={seatType === 'RESILIENT' ? 'Resilient / Soft Seated' : 'Metal Seated'}
                options={['Metal Seated', 'Resilient / Soft Seated']}
                onChange={(lbl) => setSeatType(lbl.startsWith('Resilient') ? 'RESILIENT' : 'METAL')}
              />
            </div>
            <div className="flex flex-wrap gap-2">
              {(['BAR', 'PSI', 'KGCM2', 'MPA'] as PressureUnit[]).map((u) => (
                <button
                  key={u}
                  type="button"
                  onClick={() => setPUnit(u)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${pUnit === u ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
                >
                  {pressureUnitLabel(u)}
                </button>
              ))}
            </div>
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div className="p-4 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Hydrostatic Shell Test (1.5x CWP)</div>
              <div className="text-2xl font-bold font-mono tabular-nums text-[var(--gvpl-accent)]">
                {convertFromBar(apiRes.shellHydroBar, pUnit).toFixed(1)} {uLabel} <span className="text-sm font-normal text-[var(--gvpl-text-sec)]">| Min Hold: {apiRes.shellDurationSec} s</span>
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
                <div className="text-[11px] text-emerald-700 dark:text-emerald-300">Hydro Seat (1.1x)</div>
                <div className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-200">{convertFromBar(apiRes.seatHydroBar, pUnit).toFixed(1)} {uLabel}</div>
              </div>
              <div className="p-3 rounded-lg bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800">
                <div className="text-[11px] text-amber-800 dark:text-amber-300">Air Seat (Low P)</div>
                <div className="text-lg font-bold font-mono text-amber-900 dark:text-amber-200">
                  {convertFromBar(apiRes.pneumaticLowBarMin, pUnit).toFixed(1)}-{convertFromBar(apiRes.pneumaticLowBarMax, pUnit).toFixed(1)} {uLabel}
                </div>
              </div>
            </div>
            <div className="divide-y divide-[var(--gvpl-border)] text-xs">
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Baseline CWP (-29 C to 38 C)</span><span className="font-mono font-semibold">{convertFromBar(apiRes.cwpBar, pUnit).toFixed(1)} {uLabel}</span></div>
              {apiRes.backseatHydroBar !== null && (
                <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Hydro Backseat (1.1x)</span><span className="font-mono">{convertFromBar(apiRes.backseatHydroBar, pUnit).toFixed(1)} {uLabel} | {apiRes.backseatDurationSec} s</span></div>
              )}
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">API 598 Table 4 Shell Hold</span><span className="font-mono">{apiRes.shellDurationSec} sec minimum</span></div>
              <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">API 598 Table 4 Closure Hold</span><span className="font-mono">{apiRes.closureDurationSec} sec minimum</span></div>
              <div className="py-1.5 flex justify-between gap-2"><span className="text-[var(--gvpl-text-sec)]">Shell Leakage</span><span className="font-semibold text-right">{apiRes.shellLeakageRule}</span></div>
              <div className="py-1.5 flex justify-between gap-2"><span className="text-[var(--gvpl-text-sec)]">Table 6 Closure Limit</span><span className="font-mono text-right">{apiRes.closureLeakageSummary}</span></div>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() =>
                  copyText(
                    `${apiRes.standardLabel}\nClass: ${apiRes.pressureClass} | NPS ${apiRes.npsSpec.nps} (DN${apiRes.npsSpec.dn}) | ${apiRes.materialGroup.shortLabel}\nCWP: ${convertFromBar(apiRes.cwpBar, pUnit).toFixed(1)} ${uLabel}\nShell (1.5x): ${convertFromBar(apiRes.shellHydroBar, pUnit).toFixed(1)} ${uLabel} (${apiRes.shellDurationSec} s)\nSeat (1.1x): ${convertFromBar(apiRes.seatHydroBar, pUnit).toFixed(1)} ${uLabel} (${apiRes.closureDurationSec} s)\nTable 6: ${apiRes.closureLeakageSummary}`,
                    'API 598 test sheet'
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                <Copy className="w-3.5 h-3.5" /> Copy
              </button>
              <button
                type="button"
                onClick={() => {
                  const rows: Array<[string, string]> = [
                    ['Standard', apiRes.standardLabel],
                    ['Material Group', apiRes.materialGroup.label],
                    ['Pressure Class', apiRes.pressureClass],
                    ['Nominal Size', `NPS ${apiRes.npsSpec.nps} (DN${apiRes.npsSpec.dn})`],
                    ['CWP Rating', `${convertFromBar(apiRes.cwpBar, pUnit).toFixed(1)} ${uLabel}`],
                    ['Hydro Shell (1.5x)', `${convertFromBar(apiRes.shellHydroBar, pUnit).toFixed(1)} ${uLabel} | ${apiRes.shellDurationSec} s min`],
                  ];
                  if (apiRes.backseatHydroBar !== null) {
                    rows.push(['Hydro Backseat (1.1x)', `${convertFromBar(apiRes.backseatHydroBar, pUnit).toFixed(1)} ${uLabel} | ${apiRes.backseatDurationSec} s min`]);
                  }
                  rows.push(['Hydro Closure Seat (1.1x)', `${convertFromBar(apiRes.seatHydroBar, pUnit).toFixed(1)} ${uLabel} | ${apiRes.closureDurationSec} s min`]);
                  rows.push(['Pneumatic Air Seat', `${convertFromBar(apiRes.pneumaticLowBarMin, pUnit).toFixed(1)} - ${convertFromBar(apiRes.pneumaticLowBarMax, pUnit).toFixed(1)} ${uLabel}`]);
                  rows.push(['Shell Leakage', apiRes.shellLeakageRule]);
                  rows.push(['Table 6 Closure Limit', apiRes.closureLeakageSummary]);
                  openPrintHtmlWindow(buildBrandedEngHtml(companyInfo, 'API 598 Hydrostatic & Pneumatic Test Sheet', `${apiRes.pressureClass} | NPS ${apiRes.npsSpec.nps} | ${apiRes.materialGroup.shortLabel}`, rows));
                }}
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
              >
                <Printer className="w-3.5 h-3.5" /> Branded PDF
              </button>
              <button
                type="button"
                onClick={() =>
                  exportToCsv(
                    `GVPL_API598_${apiRes.pressureClass.replace('#', '')}.csv`,
                    ['Standard', 'Class', 'Group', 'NPS', 'DN', 'CWP bar', 'Shell bar', 'Seat bar', 'Backseat bar', 'Shell s', 'Closure s', 'Table 6 Limit'],
                    [[apiRes.standardLabel, apiRes.pressureClass, apiRes.materialGroup.shortLabel, apiRes.npsSpec.nps, `DN${apiRes.npsSpec.dn}`, apiRes.cwpBar.toFixed(1), apiRes.shellHydroBar.toFixed(1), apiRes.seatHydroBar.toFixed(1), apiRes.backseatHydroBar !== null ? apiRes.backseatHydroBar.toFixed(1) : 'N/A', apiRes.shellDurationSec, apiRes.closureDurationSec, apiRes.closureLeakageSummary]]
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                <Download className="w-3.5 h-3.5" /> CSV
              </button>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'COSTING' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Valve Manufacturing Cost Inputs</h3>
              <button
                type="button"
                onClick={() => setCostPickerOpen(true)}
                className="px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
              >
                Pull Item / BOM
              </button>
            </div>
            {rmSource && (
              <div className="flex items-center justify-between gap-2">
                <StatusBadge label={rmSource} />
                <button type="button" onClick={() => setRmSource('')} className="text-[11px] font-semibold text-[var(--gvpl-text-sec)] hover:underline">Clear</button>
              </div>
            )}
            <Field label="Valve Description" value={valveType} onChange={setValveType} />
            <div className="grid grid-cols-3 gap-3">
              <SelectField label="Size (NPS)" value={valveSize} options={VALVE_NPS_SPECS.map((s) => s.nps)} onChange={setValveSize} />
              <SelectField label="Class / PN" value={costClass} options={ENGINEERING_PRESSURE_CLASSES} onChange={setCostClass} />
              <Field label="Body Material" value={bodyMaterial} onChange={setBodyMaterial} />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <Field label="RM / Forging Cost" value={rmCostText} onChange={(v) => { setRmCostText(v); setRmSource(''); }} type="number" />
              <Field label="CNC / VMC Cost" value={machCost} onChange={setMachCost} type="number" />
              <Field label="Trim + Hydro + Pack" value={trimTestCost} onChange={setTrimTestCost} type="number" />
              <Field label="Order Qty (Nos)" value={batchQty} onChange={setBatchQty} type="number" />
            </div>
            <div className="flex flex-wrap gap-2">
              {(['MARGIN', 'MARKUP'] as PricingMode[]).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setPricingMode(m)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${pricingMode === m ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
                >
                  {m === 'MARGIN' ? 'Gross Margin %' : 'Markup %'}
                </button>
              ))}
            </div>
            <div className="grid grid-cols-3 gap-3">
              <Field label="Overhead %" value={overheadPct} onChange={setOverheadPct} type="number" />
              <Field label={pricingMode === 'MARGIN' ? 'Gross Margin %' : 'Markup %'} value={pricingPct} onChange={setPricingPct} type="number" />
              <Field label="GST %" value={gstPct} onChange={setGstPct} type="number" />
            </div>
            <div className="flex flex-wrap gap-2">
              {(['LOCAL', 'INTERSTATE', 'WITHOUT_GST'] as TaxSplitMode[]).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setTaxSplit(m)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${taxSplit === m ? 'bg-slate-800 text-white border-slate-800 dark:bg-slate-200 dark:text-slate-900' : 'border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]'}`}
                >
                  {m === 'LOCAL' ? 'Intra-State (CGST+SGST)' : m === 'INTERSTATE' ? 'Inter-State (IGST)' : 'Without GST / Export'}
                </button>
              ))}
            </div>
            <EngValidationBanner errors={costRes.errors} warnings={costRes.warnings} />
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Quotation &amp; Margin Breakdown</h3>
            {costRes.valid ? (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Unit Mfg Cost</div>
                    <div className="text-lg font-bold font-mono">{fmtInr(costRes.mfgUnitCost)}</div>
                  </div>
                  <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Quoted Unit Price</div>
                    <div className="text-xl font-bold font-mono text-[var(--gvpl-accent)]">{fmtInr(costRes.sellUnitPrice)}</div>
                  </div>
                  <div className="p-3 rounded-lg bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800">
                    <div className="text-[11px] text-emerald-700 dark:text-emerald-300">Unit Profit</div>
                    <div className="text-lg font-bold font-mono text-emerald-700 dark:text-emerald-200">{fmtInr(costRes.unitProfit)}</div>
                  </div>
                  <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                    <div className="text-[11px] text-[var(--gvpl-text-sec)]">Batch Total (+GST)</div>
                    <div className="text-lg font-bold font-mono">{fmtInr(costRes.batchGrandTotal)}</div>
                  </div>
                </div>
                <div className="divide-y divide-[var(--gvpl-border)] text-xs">
                  <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Effective Margin / Markup</span><span className="font-mono">{costRes.effectiveMarginPct.toFixed(1)}% margin | {costRes.effectiveMarkupPct.toFixed(1)}% markup</span></div>
                  <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">Taxable Subtotal ({batchQty} Nos)</span><span className="font-mono">{fmtInr(costRes.batchSubTotal)}</span></div>
                  {taxSplit === 'LOCAL' && <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">CGST + SGST</span><span className="font-mono">{fmtInr(costRes.cgstAmount)} + {fmtInr(costRes.sgstAmount)}</span></div>}
                  {taxSplit === 'INTERSTATE' && <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">IGST ({gstPct}%)</span><span className="font-mono">{fmtInr(costRes.igstAmount)}</span></div>}
                  {taxSplit === 'WITHOUT_GST' && <div className="py-1.5 flex justify-between"><span className="text-[var(--gvpl-text-sec)]">GST</span><span className="font-mono">INR 0.00</span></div>}
                </div>
                <button
                  type="button"
                  onClick={handleCreateQuotationDraft}
                  className="w-full inline-flex items-center justify-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                >
                  <FilePlus2 className="w-4 h-4" /> Create Sales Quotation Draft
                </button>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() =>
                      copyText(
                        `${companyInfo?.companyName || 'GVPL'} — Valve Quote Estimate\nItem: ${valveType} | Size: ${valveSize} | Class: ${costClass} | ${bodyMaterial}\nQty: ${batchQty} Nos | Unit Rate: ${fmtInr(costRes.sellUnitPrice)}\nTaxable: ${fmtInr(costRes.batchSubTotal)} | GST: ${fmtInr(costRes.totalGstAmount)}\nGrand Total: ${fmtInr(costRes.batchGrandTotal)}`,
                        'Quote estimate'
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Copy className="w-3.5 h-3.5" /> Copy
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      openPrintHtmlWindow(
                        buildBrandedEngHtml(companyInfo, 'Valve Cost & Quotation Estimate', `${valveType} | Size ${valveSize} | Class ${costClass} | ${bodyMaterial}`, [
                          ['Direct Unit Cost', fmtInr(costRes.directUnitCost)],
                          [`Overhead (${overheadPct}%)`, fmtInr(costRes.overheadUnitAmount)],
                          ['Total Mfg Cost / Unit', fmtInr(costRes.mfgUnitCost)],
                          ['Pricing Basis', `${pricingMode === 'MARGIN' ? 'Gross Margin' : 'Markup'} ${pricingPct}% (Eff. Margin ${costRes.effectiveMarginPct.toFixed(1)}% / Markup ${costRes.effectiveMarkupPct.toFixed(1)}%)`],
                          ['Quoted Unit Price', fmtInr(costRes.sellUnitPrice)],
                          ['Order Quantity', `${batchQty} Nos`],
                          ['Taxable Subtotal', fmtInr(costRes.batchSubTotal)],
                          ['Total GST', fmtInr(costRes.totalGstAmount)],
                          ['Grand Total', fmtInr(costRes.batchGrandTotal)],
                        ])
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Printer className="w-3.5 h-3.5" /> Branded PDF
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      exportToCsv(
                        'GVPL_Valve_Cost_Estimate.csv',
                        ['Item', 'Size', 'Class', 'Material', 'Qty', 'Mfg Unit Cost', 'Pricing Mode', 'Margin %', 'Markup %', 'Unit Sell Price', 'Taxable Total', 'GST', 'Grand Total'],
                        [[valveType, valveSize, costClass, bodyMaterial, batchQty, costRes.mfgUnitCost.toFixed(2), pricingMode, costRes.effectiveMarginPct.toFixed(1), costRes.effectiveMarkupPct.toFixed(1), costRes.sellUnitPrice.toFixed(2), costRes.batchSubTotal.toFixed(2), costRes.totalGstAmount.toFixed(2), costRes.batchGrandTotal.toFixed(2)]]
                      )
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-2 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]"
                  >
                    <Download className="w-3.5 h-3.5" /> CSV
                  </button>
                </div>
              </>
            ) : (
              <div className="text-xs text-[var(--gvpl-text-sec)] py-8 text-center">Fix input errors on the left to calculate pricing.</div>
            )}
          </div>
          <ErpItemBomPickerModal
            open={costPickerOpen}
            title="Pull Cost from Item Master / Valve BOM"
            items={items}
            boms={bomDefinitions}
            includeBoms
            onPickItem={(it) => {
              if (it.price > 0) setRmCostText(it.price.toFixed(2));
              setValveType(it.itemName);
              if (it.materialGrade) setBodyMaterial(it.materialGrade);
              if (Number.isFinite(it.gstPercent)) setGstPct(String(it.gstPercent));
              setRmSource(`Item: ${it.itemCode || it.itemName}`);
              setCostPickerOpen(false);
              notify(`Loaded ${it.itemName} from Item Master.`, 'success');
            }}
            onPickBom={(bom, rollup) => {
              setRmCostText(rollup.totalRmCost.toFixed(2));
              const nonRm = Math.max(0, rollup.totalCost - rollup.totalRmCost);
              if (nonRm > 0) setTrimTestCost(nonRm.toFixed(2));
              setValveType(bom.parentItemName || bom.parentItemCode);
              setRmSource(`BOM: ${bom.parentItemCode || bom.parentItemName} (${rollup.componentCount} parts)`);
              setCostPickerOpen(false);
              notify(`Loaded BOM rollup for ${bom.parentItemName}.`, 'success');
            }}
            onClose={() => setCostPickerOpen(false)}
          />
        </div>
      )}

      {activeTab === 'FLOW' && <FlowSizingTab company={companyInfo} onCopy={copyText} />}
      {activeTab === 'STANDARDS' && <FlangeAndCatalogTab company={companyInfo} />}
      {activeTab === 'CONVERTER' && <UnitAndGstTab onCopy={copyText} />}
    </div>
  );
};
