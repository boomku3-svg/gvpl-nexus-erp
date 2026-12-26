import React, { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, Check } from 'lucide-react';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField } from './UiPrimitives';
import { SearchableSelect } from './SearchableSelect';
import {
  ADD_DEDUCT_OPTIONS,
  ENTRY_TYPES,
  EXPENSE_CALC_ON_OPTIONS,
  EXPENSE_CALC_TYPES,
  EXPENSE_POSITIONS,
  GROUP_EFFECT_INS,
  GROUP_NATURES,
  GST_PERCENT_OPTIONS,
  TAX_CALC_TYPES,
  TAX_CLASS_CODES,
  TERMS_TYPES,
  canonicalHsnRates,
  canonicalTransportId,
  validateAndNormalizeConfigMaster,
} from '../lib/configurationValidation';
import type { ConfigMasterRecord } from '../types/erp';
import { VALVE_FAMILIES, VALVE_LIFECYCLE_CATALOG } from '../lib/valveLifecycleEngine';

export interface ConfigMasterFormModalProps {
  open: boolean;
  tab: string;
  tabLabel: string;
  isPlantSection: boolean;
  editing: ConfigMasterRecord | null;
  allMasters: ConfigMasterRecord[];
  saving: boolean;
  onClose: () => void;
  onSave: (
    normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>,
    defaultIdsToClear: string[]
  ) => Promise<void>;
}

export const ConfigMasterFormModal: React.FC<ConfigMasterFormModalProps> = ({
  open,
  tab,
  tabLabel,
  isPlantSection,
  editing,
  allMasters,
  saving,
  onClose,
  onSave,
}) => {
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [subtitle, setSubtitle] = useState('');
  const [category, setCategory] = useState('');
  const [status, setStatus] = useState<'ACTIVE' | 'INACTIVE'>('ACTIVE');
  const [numericA, setNumericA] = useState('0');
  const [numericB, setNumericB] = useState('0');
  const [numericC, setNumericC] = useState('0');
  const [flagA, setFlagA] = useState(false);
  const [refCode, setRefCode] = useState('');
  const [colorCode, setColorCode] = useState('');
  const [details, setDetails] = useState('');
  const [entryType, setEntryType] = useState('Purchase');
  const [calcType, setCalcType] = useState('Basic Amount');
  const [calcOn, setCalcOn] = useState('Basic Amount');
  const [amountEffect, setAmountEffect] = useState('Add');
  const [position, setPosition] = useState('Before Tax');
  const [ledgerName, setLedgerName] = useState('');
  const [parentGroup, setParentGroup] = useState('Primary (Top Level)');
  const [nature, setNature] = useState('Liabilities');
  const [effectIn, setEffectIn] = useState('Balance Sheet');
  const [selectedTaxes, setSelectedTaxes] = useState<string[]>([]);
  const [selectedExpenses, setSelectedExpenses] = useState<string[]>([]);
  const [symbol, setSymbol] = useState('');
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setFormError(null);
    if (tab === 'HSN') {
      const hsn = editing ? canonicalHsnRates(editing) : { igst: 18, cgst: 9, sgst: 9 };
      setCode(editing?.code || editing?.name || '');
      setName(editing?.name || '');
      setCategory(editing?.category || 'Products');
      setNumericA(String(hsn.igst));
      setNumericB(String(hsn.cgst));
      setNumericC(String(hsn.sgst));
      setDetails(editing?.details || '');
    } else if (tab === 'TRANSPORT') {
      const tid = editing ? canonicalTransportId(editing) : '';
      setCode(tid);
      setRefCode(tid);
      setName(editing?.name || '');
      setDetails(editing?.details || '');
    } else if (tab === 'TERMS') {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      setCategory(editing?.category || TERMS_TYPES[0]);
      setFlagA(Boolean(editing?.flagA));
      setDetails(editing?.details || '');
    } else if (tab === 'TAX') {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      const et = editing?.entryType || editing?.category || 'Purchase';
      setEntryType(et);
      setCategory(et);
      setCalcType(editing?.calcType || editing?.subtitle || 'Basic Amount');
      setLedgerName(editing?.ledgerName || editing?.refCode || '');
      setAmountEffect(editing?.amountEffect || (editing ? (editing.flagB ? 'Add' : 'Deduct') : 'Add'));
      setNumericA(String(editing?.numericA ?? 0));
    } else if (tab === 'TAX_CLASS') {
      setCode(editing?.code || TAX_CLASS_CODES[0]);
      setName(editing?.name || '');
      const et = editing?.entryType || editing?.category || 'Purchase';
      setEntryType(et);
      setCategory(et);
      setLedgerName(editing?.ledgerName || editing?.refCode || '');
      setFlagA(Boolean(editing?.flagA));
      setSelectedTaxes(
        (editing?.taxNames || '')
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean)
      );
      setSelectedExpenses(
        (editing?.expenseNames || '')
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean)
      );
    } else if (tab === 'EXPENSE') {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      const et = editing?.entryType || editing?.category || 'Sales';
      setEntryType(et);
      setCategory(et);
      setLedgerName(editing?.ledgerName || editing?.refCode || '');
      setCalcType(editing?.calcType || editing?.subtitle || 'Fixed');
      setCalcOn(editing?.calcOn || 'Basic Amount');
      setAmountEffect(editing?.amountEffect || (editing ? (editing.flagB ? 'Add' : 'Deduct') : 'Add'));
      setPosition(editing?.position || 'Before Tax');
      setNumericA(String(editing?.numericA ?? 1));
      setNumericB(String(editing?.numericB ?? 0));
    } else if (tab === 'GROUP') {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      setParentGroup(editing?.parentGroup || 'Primary (Top Level)');
      setNature(editing?.nature || editing?.category || 'Liabilities');
      setEffectIn(editing?.effectIn || editing?.refCode || 'Balance Sheet');
      setNumericA(String(editing?.numericA ?? 1));
    } else if (tab === 'TEST_TYPE') {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      setDetails(editing?.details || '');
      setNumericA(String(editing?.numericA ?? 0));
      setNumericB(String(editing?.numericB ?? 0));
      setNumericC(String(editing?.numericC ?? 0));
    } else {
      setCode(editing?.code || '');
      setName(editing?.name || '');
      setSubtitle(editing?.subtitle || '');
      setCategory(editing?.category || '');
      setColorCode(editing?.colorCode || '');
      setRefCode(editing?.refCode || '');
      setDetails(editing?.details || '');
      setSymbol(editing?.symbol || '');
      setNumericA(String(editing?.numericA ?? 0));
      setNumericB(String(editing?.numericB ?? 0));
      setNumericC(String(editing?.numericC ?? 0));
    }
    setStatus(editing?.status === 'INACTIVE' ? 'INACTIVE' : 'ACTIVE');
  }, [open, tab, editing]);

  const availableTaxes = useMemo(() => {
    const matches = allMasters
      .filter(
        (m) =>
          m.masterType === 'TAX' &&
          (!(m.entryType || m.category) || (m.entryType || m.category).toLowerCase() === entryType.toLowerCase())
      )
      .map((m) => m.name);
    return Array.from(new Set(matches.length > 0 ? matches : ['CGST', 'SGST', 'IGST', 'TCS', 'TDS']));
  }, [allMasters, entryType]);

  const availableExpenses = useMemo(() => {
    const matches = allMasters
      .filter(
        (m) =>
          m.masterType === 'EXPENSE' &&
          (!(m.entryType || m.category) || (m.entryType || m.category).toLowerCase() === entryType.toLowerCase())
      )
      .map((m) => m.name);
    return Array.from(new Set(matches.length > 0 ? matches : ['ROUNDED OFF', 'Freight', 'Packing & Forwarding']));
  }, [allMasters, entryType]);

  const groupPeers = useMemo(
    () => allMasters.filter((m) => m.masterType === 'GROUP' && m.id !== editing?.id),
    [allMasters, editing]
  );

  const buildPayload = (): Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'> => ({
    masterType: tab,
    code: tab === 'TERMS' ? code || `TRM-${Math.floor(100 + Math.random() * 899)}` : code,
    name: tab === 'HSN' ? (name.trim() || code.trim()) : name,
    subtitle: tab === 'TAX' || tab === 'EXPENSE' ? calcType : subtitle,
    category: tab === 'TAX' || tab === 'TAX_CLASS' || tab === 'EXPENSE' ? entryType : tab === 'GROUP' ? nature : category,
    status,
    numericA: Number(numericA) || 0,
    numericB: Number(numericB) || 0,
    numericC: Number(numericC) || 0,
    flagA: tab === 'TERMS' || tab === 'TAX_CLASS' ? flagA : editing?.flagA ?? false,
    flagB: tab === 'TAX' || tab === 'EXPENSE' ? amountEffect === 'Add' : editing?.flagB ?? false,
    colorCode: colorCode.trim().toUpperCase(),
    refCode:
      tab === 'TRANSPORT'
        ? code.trim().toUpperCase()
        : tab === 'TAX' || tab === 'TAX_CLASS' || tab === 'EXPENSE'
          ? ledgerName.trim()
          : tab === 'GROUP'
            ? effectIn
            : refCode.trim(),
    details,
    entryType,
    calcType,
    calcOn,
    amountEffect,
    position,
    ledgerName,
    parentGroup: parentGroup === 'Primary (Top Level)' ? '' : parentGroup,
    nature,
    effectIn,
    taxNames: selectedTaxes.join(', '),
    expenseNames: selectedExpenses.join(', '),
    symbol,
  });

  const liveCheck = open
    ? validateAndNormalizeConfigMaster(buildPayload(), editing?.id || null, allMasters)
    : null;

  const handleConfirm = async () => {
    if (saving) return;
    const check = validateAndNormalizeConfigMaster(buildPayload(), editing?.id || null, allMasters);
    if (!check.isValid) {
      setFormError(check.hardErrors[0]);
      return;
    }
    setFormError(null);
    await onSave(check.normalized, check.defaultIdsToClear);
  };

  const igstNum = Number(numericA) || 0;
  const cgstPreview = Math.round((igstNum / 2) * 100) / 100;
  const sgstPreview = Math.round((igstNum / 2) * 100) / 100;

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`${editing ? 'Update' : 'Add'} ${tabLabel}`}
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="rounded-md border border-[var(--gvpl-border)] px-4 py-2 text-xs font-medium disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton saving={saving} onClick={() => void handleConfirm()} />
        </>
      }
    >
      <div className="space-y-3">
        <InlineFormError message={formError} />
        {liveCheck && liveCheck.softWarnings.length > 0 && !formError && (
          <div className="flex items-start gap-2 rounded-md border border-amber-300 bg-amber-50 px-3 py-2 text-[11px] text-amber-800 dark:border-amber-800 dark:bg-amber-950/30 dark:text-amber-200">
            <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
            <div>{liveCheck.softWarnings.join(' · ')}</div>
          </div>
        )}

        {tab === 'TERMS' && (
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <Field label="Title *" value={name} onChange={setName} placeholder="Standard Purchase Terms" />
              <SelectField label="Document Type *" value={category} options={[...TERMS_TYPES]} onChange={setCategory} />
            </div>
            <label className="flex cursor-pointer items-center gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs font-semibold text-[var(--gvpl-text)]">
              <input type="checkbox" checked={flagA} onChange={(e) => setFlagA(e.target.checked)} />
              <span>Is Default for {category}? (Clears previous default automatically)</span>
            </label>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => {
                  const next = details.split('\n').filter((l) => l.trim()).length + 1;
                  setDetails((d) => (!d.trim() ? `${next}. ` : `${d}\n${next}. `));
                }}
                className="rounded border border-[var(--gvpl-border)] px-2.5 py-1 text-[11px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-bg)]"
              >
                + Numbered Line
              </button>
              <button
                type="button"
                onClick={() => setDetails((d) => (!d.trim() ? '- ' : `${d}\n- `))}
                className="rounded border border-[var(--gvpl-border)] px-2.5 py-1 text-[11px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-bg)]"
              >
                + Bullet
              </button>
            </div>
            <TextAreaField label="Conditions *" value={details} onChange={setDetails} rows={5} />
          </>
        )}

        {tab === 'TRANSPORT' && (
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <Field label="Transport Name *" value={name} onChange={setName} placeholder="CHAUDHARY PARCEL" />
              <Field
                label="Transport ID (15-char GSTIN)"
                value={code}
                onChange={(v) => setCode(v.toUpperCase().slice(0, 15))}
                placeholder="24AJUPC6391H2ZV"
                mono
              />
            </div>
            <TextAreaField label="Address / Hub Route" value={details} onChange={setDetails} rows={3} />
          </>
        )}

        {tab === 'HSN' && (
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <Field
                label="HSN Code *"
                value={code}
                onChange={(v) => setCode(v.replace(/[^0-9.]/g, '').slice(0, 12))}
                placeholder="84818030"
                mono
              />
              <SelectField
                label="Category"
                value={category}
                options={['Products', 'Raw Material', 'Services', 'Consumable']}
                onChange={setCategory}
              />
              <SelectField
                label="GST Preset (%)"
                value={String(GST_PERCENT_OPTIONS.includes(igstNum as (typeof GST_PERCENT_OPTIONS)[number]) ? igstNum : igstNum)}
                options={Array.from(new Set([...GST_PERCENT_OPTIONS.map(String), String(igstNum)]))}
                onChange={(v) => {
                  const igst = Number(v) || 0;
                  const half = Math.round((igst / 2) * 100) / 100;
                  setNumericA(String(igst));
                  setNumericB(String(half));
                  setNumericC(String(half));
                }}
              />
            </div>
            <div className="grid grid-cols-3 gap-2.5">
              <Field
                label="IGST % (Custom)"
                value={numericA}
                type="number"
                onChange={(v) => {
                  const igst = Math.max(0, Number(v) || 0);
                  const half = Math.round((igst / 2) * 100) / 100;
                  setNumericA(v);
                  setNumericB(String(half));
                  setNumericC(String(half));
                }}
              />
              <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">CGST % (Auto)</div>
                <div className="font-mono text-sm font-bold text-[var(--gvpl-accent)]">{cgstPreview}%</div>
              </div>
              <div className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">SGST % (Auto)</div>
                <div className="font-mono text-sm font-bold text-[var(--gvpl-accent)]">{sgstPreview}%</div>
              </div>
            </div>
            <TextAreaField label="Description" value={details} onChange={setDetails} rows={3} />
          </>
        )}

        {tab === 'TAX' && (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <Field label="Tax Name *" value={name} onChange={setName} placeholder="CGST / SGST / IGST / TCS" />
            <Field label="Ledger Name *" value={ledgerName} onChange={setLedgerName} placeholder="CGST (I/P)" />
            <SelectField label="Tax Type *" value={entryType} options={[...ENTRY_TYPES]} onChange={setEntryType} />
            <SelectField label="Calcu. Type *" value={calcType} options={[...TAX_CALC_TYPES]} onChange={setCalcType} />
            <SelectField label="Add / Deduct *" value={amountEffect} options={[...ADD_DEDUCT_OPTIONS]} onChange={setAmountEffect} />
            <SelectField label="Status" value={status} options={['ACTIVE', 'INACTIVE']} onChange={(v) => setStatus(v as 'ACTIVE' | 'INACTIVE')} />
          </div>
        )}

        {tab === 'TAX_CLASS' && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <SelectField label="Entry Type *" value={entryType} options={[...ENTRY_TYPES]} onChange={setEntryType} />
              <SelectField
                label="Class Code *"
                value={code}
                options={Array.from(new Set([...TAX_CLASS_CODES, code].filter(Boolean)))}
                onChange={setCode}
              />
              <Field label="Class Name *" value={name} onChange={setName} placeholder="GST Local Purchase" />
              <Field label="Ledger Name *" value={ledgerName} onChange={setLedgerName} placeholder="Purchase Account GST" />
            </div>

            <div className="space-y-1.5">
              <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
                Linked Taxes ({entryType})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {availableTaxes.map((tax) => {
                  const active = selectedTaxes.includes(tax);
                  return (
                    <button
                      key={tax}
                      type="button"
                      onClick={() =>
                        setSelectedTaxes((prev) =>
                          active ? prev.filter((x) => x !== tax) : [...prev, tax]
                        )
                      }
                      className={`inline-flex items-center gap-1 rounded-md border px-2.5 py-1 text-xs font-semibold transition ${
                        active
                          ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      {active && <Check className="h-3 w-3" />}
                      {tax}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="space-y-1.5">
              <div className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]">
                Linked Expenses ({entryType})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {availableExpenses.map((exp) => {
                  const active = selectedExpenses.includes(exp);
                  return (
                    <button
                      key={exp}
                      type="button"
                      onClick={() =>
                        setSelectedExpenses((prev) =>
                          active ? prev.filter((x) => x !== exp) : [...prev, exp]
                        )
                      }
                      className={`inline-flex items-center gap-1 rounded-md border px-2.5 py-1 text-xs font-semibold transition ${
                        active
                          ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                          : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                      }`}
                    >
                      {active && <Check className="h-3 w-3" />}
                      {exp}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 items-center">
              <label className="flex cursor-pointer items-center gap-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs font-semibold text-[var(--gvpl-text)]">
                <input type="checkbox" checked={flagA} onChange={(e) => setFlagA(e.target.checked)} />
                <span>Is Default for {entryType}?</span>
              </label>
              <SelectField label="Status" value={status} options={['ACTIVE', 'INACTIVE']} onChange={(v) => setStatus(v as 'ACTIVE' | 'INACTIVE')} />
            </div>
          </div>
        )}

        {tab === 'EXPENSE' && (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <Field label="Expense Name *" value={name} onChange={setName} placeholder="Freight / Packing" />
            <Field label="Ledger Name *" value={ledgerName} onChange={setLedgerName} placeholder="FREIGHT CHARGES" />
            <SelectField label="Entry Type *" value={entryType} options={[...ENTRY_TYPES]} onChange={setEntryType} />
            <Field label="Sequence" value={numericA} type="number" onChange={setNumericA} />
            <SelectField label="Calcu. Type *" value={calcType} options={[...EXPENSE_CALC_TYPES]} onChange={setCalcType} />
            <Field label="Default Per (%)" value={numericB} type="number" onChange={setNumericB} />
            <SelectField label="Calculate On *" value={calcOn} options={[...EXPENSE_CALC_ON_OPTIONS]} onChange={setCalcOn} />
            <SelectField label="Position *" value={position} options={[...EXPENSE_POSITIONS]} onChange={setPosition} />
            <SelectField label="Amount Effect *" value={amountEffect} options={[...ADD_DEDUCT_OPTIONS]} onChange={setAmountEffect} />
            <SelectField label="Status" value={status} options={['ACTIVE', 'INACTIVE']} onChange={(v) => setStatus(v as 'ACTIVE' | 'INACTIVE')} />
          </div>
        )}

        {tab === 'GROUP' && (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <Field label="Group Code" value={code} onChange={(v) => setCode(v.toUpperCase())} mono />
            <Field label="Sequence" value={numericA} type="number" onChange={setNumericA} />
            <div className="sm:col-span-2">
              <Field label="Group Name *" value={name} onChange={setName} placeholder="Sundry Creditors" />
            </div>
            <div className="sm:col-span-2">
              <SearchableSelect
                label="Parent Group"
                value={parentGroup}
                options={[
                  { value: 'Primary (Top Level)', label: 'Primary (Top Level)' },
                  ...groupPeers.map((g) => ({
                    value: g.name,
                    label: g.name,
                    sublabel: g.nature || undefined,
                  })),
                ]}
                onChange={(picked) => {
                  setParentGroup(picked);
                  const matched = groupPeers.find((g) => g.name === picked);
                  if (matched) {
                    if (matched.nature || matched.category) setNature(matched.nature || matched.category);
                    if (matched.effectIn || matched.refCode) setEffectIn(matched.effectIn || matched.refCode);
                  }
                }}
              />
            </div>
            <SelectField label="Nature *" value={nature} options={[...GROUP_NATURES]} onChange={setNature} />
            <SelectField label="Effect In *" value={effectIn} options={[...GROUP_EFFECT_INS]} onChange={setEffectIn} />
          </div>
        )}

        {tab === 'TEST_TYPE' && (
          <div className="space-y-3">
            <Field label="Test Name *" value={name} onChange={setName} placeholder="Hydrostatic Shell & Seat Test (API 598)" />
            <TextAreaField label="Test Remark / Standard Spec" value={details} onChange={setDetails} rows={2} />
            <div className="border-t border-[var(--gvpl-border)] pt-2">
              <div className="mb-2 text-xs font-bold text-[var(--gvpl-accent)]">Sample Detail (Tonnage Sampling Matrix)</div>
              <div className="grid grid-cols-3 gap-2.5">
                <Field label="0 to 10t (Pcs)" value={numericA} type="number" onChange={setNumericA} />
                <Field label="10–25t (Pcs)" value={numericB} type="number" onChange={setNumericB} />
                <Field label="25+t (Pcs)" value={numericC} type="number" onChange={setNumericC} />
              </div>
            </div>
          </div>
        )}

        {isPlantSection && (
          <div className="space-y-3">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <Field label="Code" value={code} onChange={(v) => setCode(v.toUpperCase())} mono />
              <SelectField label="Status" value={status} options={['ACTIVE', 'INACTIVE']} onChange={(v) => setStatus(v as 'ACTIVE' | 'INACTIVE')} />
              <div className="sm:col-span-2">
                <Field label="Name *" value={name} onChange={setName} />
              </div>
              <div className="sm:col-span-2">
                <Field label="Specification / Timing / Make" value={subtitle} onChange={setSubtitle} />
              </div>
              <Field label="Colour Code" value={colorCode} onChange={(v) => setColorCode(v.toUpperCase())} mono />
              <Field label="Reference / Link" value={refCode} onChange={setRefCode} />
              {tab === 'PROCESS_STAGE' && (
                <>
                  <SelectField
                    label="Valve Family / Scope"
                    value={category}
                    options={[
                      '',
                      ...VALVE_FAMILIES,
                      ...VALVE_LIFECYCLE_CATALOG.map((spec) => spec.name),
                    ]}
                    onChange={setCategory}
                  />
                  <Field
                    label="Step Sequence Order"
                    value={numericA}
                    type="number"
                    onChange={setNumericA}
                    placeholder="10"
                  />
                </>
              )}
            </div>
            <TextAreaField label="Details / Remarks" value={details} onChange={setDetails} rows={2} />
          </div>
        )}
      </div>
    </Modal>
  );
};
