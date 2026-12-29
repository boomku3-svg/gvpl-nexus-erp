import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AlertTriangle, Edit2, Lock, Save, Sparkles, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  AdaptiveRowActions,
  DataGrid,
  Field,
  InlineFormError,
  StatusBadge,
  TextAreaField,
  type ColumnDef,
} from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { ConfigMasterFormModal } from '../components/ConfigMasterFormModal';
import { CurrencyMasterPanel } from '../components/CurrencyMasterPanel';
import { ValveSerialConfigPanel } from '../components/ValveSerialConfigPanel';
import { COUNTRIES, DEFAULT_COMPANY_INFO, INDIAN_STATES } from '../data/gvplCatalogs';
import {
  canonicalHsnRates,
  canonicalTransportId,
  validateCompanyInfo,
} from '../lib/configurationValidation';
import { exportToCsv } from '../lib/csv';
import { buildGvplDigitalSealSvg, compressImageFileToDataUrl } from '../lib/phase3Engines';
import { FIRESTORE_COLLECTIONS, type ConfigMasterRecord } from '../types/erp';

type ConfigTab =
  | 'COMPANY_INFO'
  | 'TERMS'
  | 'TRANSPORT'
  | 'HSN'
  | 'TAX'
  | 'TAX_CLASS'
  | 'EXPENSE'
  | 'GROUP'
  | 'TEST_TYPE'
  | 'CURRENCY'
  | 'VALVE_SERIAL'
  | 'ITEM_CATEGORY'
  | 'MATERIAL_GRADE'
  | 'SCRAP_GROUP'
  | 'MACHINE'
  | 'GAUGE'
  | 'USER_CATEGORY'
  | 'DEPARTMENT'
  | 'DESIGNATION'
  | 'SHIFT'
  | 'PROCESS_STAGE';

const CONFIG_TABS: Array<{ id: ConfigTab; label: string }> = [
  { id: 'COMPANY_INFO', label: 'Company Info' },
  { id: 'TERMS', label: 'Terms' },
  { id: 'TRANSPORT', label: 'Transport' },
  { id: 'HSN', label: 'HSN Master' },
  { id: 'TAX', label: 'Tax Master' },
  { id: 'TAX_CLASS', label: 'Tax Class' },
  { id: 'EXPENSE', label: 'Expense Master' },
  { id: 'GROUP', label: 'Group Master' },
  { id: 'TEST_TYPE', label: 'Test Type' },
  { id: 'CURRENCY', label: 'Currency Master' },
  { id: 'VALVE_SERIAL', label: 'Valve Serial Numbers' },
];

const PLANT_MASTER_TABS: Array<{ id: ConfigTab; label: string }> = [
  { id: 'ITEM_CATEGORY', label: 'Item Category' },
  { id: 'MATERIAL_GRADE', label: 'Material Grade' },
  { id: 'SCRAP_GROUP', label: 'Scrap Group' },
  { id: 'MACHINE', label: 'Machines' },
  { id: 'GAUGE', label: 'Gauges & Instruments' },
  { id: 'USER_CATEGORY', label: 'User Category' },
  { id: 'DEPARTMENT', label: 'Department' },
  { id: 'DESIGNATION', label: 'Designation' },
  { id: 'SHIFT', label: 'Shift Master' },
  { id: 'PROCESS_STAGE', label: 'Process Stage' },
];

const ALL_TABS = [...CONFIG_TABS, ...PLANT_MASTER_TABS];

export const ConfigurationView: React.FC = () => {
  const {
    companyInfo,
    configMasters,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveCompanyInfo,
    saveCurrencyRatesBatch,
    saveRecord,
    deleteRecord,
    seedConfigDefaults,
    showSampleAndDefaultLoaders,
    notify,
  } = useErp();

  const canAddConfig = isAdmin || canWriteModule('Configuration');
  const canEditConfig = isAdmin || canModifyModule('Configuration');
  const canDeleteConfig = isAdmin || canDeleteModule('Configuration');
  const canEditCurrency = isAdmin || canWriteModule('Configuration') || canModifyModule('Configuration');

  const [section, setSection] = useState<'CONFIG' | 'PLANT'>('CONFIG');
  const [tab, setTab] = useState<ConfigTab>('COMPANY_INFO');
  const [editing, setEditing] = useState<ConfigMasterRecord | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [savingCompany, setSavingCompany] = useState(false);
  const [companyError, setCompanyError] = useState<string | null>(null);
  const [companyDirty, setCompanyDirty] = useState(false);
  const [savingConfig, setSavingConfig] = useState(false);

  // Company Info form state — avoid clobbering unsaved edits on background cloud refreshes
  const [ci, setCi] = useState(DEFAULT_COMPANY_INFO);
  const lastLoadedCompanyIdRef = useRef<string | null>(null);
  useEffect(() => {
    if (!companyInfo) return;
    const incomingId = (companyInfo as unknown as { id?: string }).id || 'primary';
    if (companyDirty && lastLoadedCompanyIdRef.current === incomingId) return;
    const cleaned: Record<string, unknown> = { ...(companyInfo as unknown as Record<string, unknown>) };
    delete cleaned.id;
    delete cleaned.memberUids;
    delete cleaned.createdBy;
    delete cleaned.createdAt;
    delete cleaned.updatedAt;
    setCi({ ...DEFAULT_COMPANY_INFO, ...(cleaned as unknown as typeof DEFAULT_COMPANY_INFO) });
    lastLoadedCompanyIdRef.current = incomingId;
    setCompanyDirty(false);
  }, [companyInfo, companyDirty]);

  const updateCi = (patch: Partial<typeof DEFAULT_COMPANY_INFO>) => {
    setCi((prev) => ({ ...prev, ...patch }));
    setCompanyDirty(true);
    setCompanyError(null);
  };

  const companyValidation = useMemo(() => validateCompanyInfo(ci), [ci]);

  const handleSaveCompany = async () => {
    if (!isAdmin || savingCompany) return;
    const cleaned = {
      ...ci,
      companyName: ci.companyName.trim(),
      contactPerson: ci.contactPerson.trim(),
      email: ci.email.trim(),
      city: ci.city.trim(),
      pincode: ci.pincode.trim(),
      address: ci.address.trim(),
      gstin: ci.gstin.trim().toUpperCase(),
      panNo: ci.panNo.trim().toUpperCase(),
      ifscCode: ci.ifscCode.trim().toUpperCase(),
      swiftCode: ci.swiftCode.trim().toUpperCase(),
      udyamRegNo: ci.udyamRegNo.trim().toUpperCase(),
      cinNo: ci.cinNo.trim().toUpperCase(),
      msmeRegNo: ci.msmeRegNo.trim().toUpperCase(),
      iecNo: ci.iecNo.trim().toUpperCase(),
      exportLutNo: (ci.exportLutNo || '').trim().toUpperCase(),
    };
    const result = validateCompanyInfo(cleaned);
    if (!result.isValid) {
      const msg = result.hardErrors[0] || 'Please fix Company Info validation errors.';
      setCompanyError(msg);
      notify(msg, 'error');
      return;
    }
    setCompanyError(null);
    setSavingCompany(true);
    try {
      await saveCompanyInfo(cleaned);
      setCi(cleaned);
      setCompanyDirty(false);
    } catch (err) {
      setCompanyError(err instanceof Error ? err.message : 'Failed to save Company Info.');
    } finally {
      setSavingCompany(false);
    }
  };

  const handleResetCompany = () => {
    if (!companyInfo) {
      setCi(DEFAULT_COMPANY_INFO);
    } else {
      const cleaned: Record<string, unknown> = { ...(companyInfo as unknown as Record<string, unknown>) };
      delete cleaned.id;
      delete cleaned.memberUids;
      delete cleaned.createdBy;
      delete cleaned.createdAt;
      delete cleaned.updatedAt;
      setCi({ ...DEFAULT_COMPANY_INFO, ...(cleaned as unknown as typeof DEFAULT_COMPANY_INFO) });
    }
    setCompanyDirty(false);
    setCompanyError(null);
  };

  const openModal = (rec: ConfigMasterRecord | null) => {
    setEditing(rec);
    setModalOpen(true);
  };

  const handleSaveMaster = async (
    normalized: Omit<ConfigMasterRecord, 'id' | 'memberUids' | 'createdBy'>,
    defaultIdsToClear: string[]
  ) => {
    if (savingConfig) return;
    setSavingConfig(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        editing?.id || null,
        normalized as unknown as Record<string, unknown>,
        'Configuration',
        `${tab}: ${normalized.name}`
      );
      for (const oldId of defaultIdsToClear) {
        const oldRec = configMasters.find((c) => c.id === oldId);
        if (!oldRec || !oldRec.flagA) continue;
        const { id: _id, memberUids: _m, createdBy: _cb, ...rest } = oldRec;
        await saveRecord(
          FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
          oldId,
          { ...rest, flagA: false } as unknown as Record<string, unknown>,
          'Configuration',
          `${tab}: Unset default ${oldRec.name}`
        );
      }
      setModalOpen(false);
    } finally {
      setSavingConfig(false);
    }
  };

  const tabRows = useMemo(() => configMasters.filter((c) => c.masterType === tab), [configMasters, tab]);
  const currencyCloudRows = useMemo(() => configMasters.filter((c) => c.masterType === 'CURRENCY'), [configMasters]);

  const columns = useMemo<ColumnDef<ConfigMasterRecord>[]>(() => {
    switch (tab) {
      case 'TERMS':
        return [
          {
            key: 'name',
            label: 'Title',
            accessor: (r) => r.name,
            render: (r) => (
              <div className="flex items-center gap-2">
                <span className="font-medium text-[var(--gvpl-text)]">{r.name}</span>
                {r.flagA && <StatusBadge label="DEFAULT" />}
              </div>
            ),
          },
          { key: 'category', label: 'Doc Type', accessor: (r) => r.category || '-' },
          { key: 'details', label: 'Conditions', accessor: (r) => r.details || '-' },
          { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
        ];
      case 'TRANSPORT':
        return [
          { key: 'name', label: 'Transport Name', accessor: (r) => r.name },
          { key: 'refCode', label: 'Transport ID / GSTIN', mono: true, accessor: (r) => canonicalTransportId(r) || '-' },
          { key: 'details', label: 'Address / Route', accessor: (r) => r.details || '-' },
          { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
        ];
      case 'HSN':
        return [
          { key: 'code', label: 'HSN Code', mono: true, accessor: (r) => r.code || '-' },
          { key: 'category', label: 'Type', accessor: (r) => r.category || 'Products' },
          { key: 'numericA', label: 'IGST %', align: 'right', accessor: (r) => `${canonicalHsnRates(r).igst}%` },
          { key: 'numericB', label: 'CGST %', align: 'right', accessor: (r) => `${canonicalHsnRates(r).cgst}%` },
          { key: 'numericC', label: 'SGST %', align: 'right', accessor: (r) => `${canonicalHsnRates(r).sgst}%` },
          { key: 'name', label: 'Description', accessor: (r) => r.name },
        ];
      case 'TAX':
        return [
          { key: 'name', label: 'Tax Name', accessor: (r) => r.name },
          { key: 'entryType', label: 'Entry Type', accessor: (r) => r.entryType || '-' },
          { key: 'calcType', label: 'Calcu. Type', accessor: (r) => r.calcType || '-' },
          { key: 'amountEffect', label: 'Effect', accessor: (r) => r.amountEffect || (r.flagB ? 'Add' : 'Deduct') },
          { key: 'ledgerName', label: 'Ledger Name', accessor: (r) => r.ledgerName || r.refCode || '-' },
          { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
        ];
      case 'TAX_CLASS':
        return [
          { key: 'code', label: 'Code', mono: true, accessor: (r) => r.code || '-' },
          {
            key: 'name',
            label: 'Tax Class Name',
            accessor: (r) => r.name,
            render: (r) => (
              <div className="flex items-center gap-2">
                <span className="font-medium text-[var(--gvpl-text)]">{r.name}</span>
                {r.flagA && <StatusBadge label="DEFAULT" />}
              </div>
            ),
          },
          { key: 'entryType', label: 'Entry Type', accessor: (r) => r.entryType || '-' },
          { key: 'ledgerName', label: 'Ledger', accessor: (r) => r.ledgerName || '-' },
          { key: 'taxNames', label: 'Taxes', accessor: (r) => r.taxNames || '-' },
          { key: 'expenseNames', label: 'Expenses', accessor: (r) => r.expenseNames || '-' },
        ];
      case 'EXPENSE':
        return [
          { key: 'numericA', label: 'Seq', align: 'right', accessor: (r) => Number(r.numericA) || 0 },
          { key: 'name', label: 'Expense Name', accessor: (r) => r.name },
          { key: 'entryType', label: 'Entry Type', accessor: (r) => r.entryType || '-' },
          { key: 'calcType', label: 'Calcu. Type', accessor: (r) => r.calcType || '-' },
          { key: 'numericB', label: 'Default %', align: 'right', accessor: (r) => `${Number(r.numericB) || 0}%` },
          { key: 'calcOn', label: 'Calcu. On', accessor: (r) => r.calcOn || '-' },
          { key: 'position', label: 'Position', accessor: (r) => r.position || '-' },
        ];
      case 'GROUP':
        return [
          { key: 'code', label: 'Group Code', mono: true, accessor: (r) => r.code || '-' },
          { key: 'name', label: 'Group Name', accessor: (r) => r.name },
          { key: 'parentGroup', label: 'Parent Group', accessor: (r) => r.parentGroup || '-' },
          { key: 'nature', label: 'Nature', accessor: (r) => r.nature || '-' },
          { key: 'effectIn', label: 'Effect In', accessor: (r) => r.effectIn || '-' },
        ];
      case 'TEST_TYPE':
        return [
          { key: 'code', label: 'Test Code', mono: true, accessor: (r) => r.code || '-' },
          { key: 'name', label: 'Test Name', accessor: (r) => r.name },
          { key: 'category', label: 'Category', accessor: (r) => r.category || '-' },
          {
            key: 'numericA',
            label: 'Rates (<=10 / <=25 / >25T)',
            align: 'right',
            accessor: (r) => `${r.numericA || 0} / ${r.numericB || 0} / ${r.numericC || 0}`,
          },
          { key: 'subtitle', label: 'Standard Spec', accessor: (r) => r.subtitle || '-' },
        ];
      case 'COMPANY_INFO':
      case 'CURRENCY':
        return [];
      default:
        return [
          { key: 'code', label: 'Code', mono: true, accessor: (r) => r.code || '-' },
          { key: 'name', label: 'Name / Title', accessor: (r) => r.name },
          { key: 'category', label: 'Category / Dept', accessor: (r) => r.category || '-' },
          { key: 'subtitle', label: 'Specification / Timing', accessor: (r) => r.subtitle || r.details || '-' },
          { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
        ];
    }
  }, [tab]);

  const activeTabs = section === 'CONFIG' ? CONFIG_TABS : PLANT_MASTER_TABS;
  const activeTabLabel = ALL_TABS.find((t) => t.id === tab)?.label || tab;

  return (
    <div className="space-y-4">
      {/* Section Switcher matching Android: Configuration (10) | Plant Masters (10) */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden bg-[var(--gvpl-card)]">
          <button
            type="button"
            onClick={() => {
              setSection('CONFIG');
              if (!CONFIG_TABS.some((t) => t.id === tab)) setTab('COMPANY_INFO');
            }}
            className={`px-4 py-1.5 text-xs font-bold transition ${
              section === 'CONFIG'
                ? 'bg-[var(--gvpl-accent)] text-white'
                : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            Configuration (10)
          </button>
          <button
            type="button"
            onClick={() => {
              setSection('PLANT');
              if (!PLANT_MASTER_TABS.some((t) => t.id === tab)) setTab('ITEM_CATEGORY');
            }}
            className={`px-4 py-1.5 text-xs font-bold border-l border-[var(--gvpl-border)] transition ${
              section === 'PLANT'
                ? 'bg-[var(--gvpl-accent)] text-white'
                : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            Plant Masters (10)
          </button>
        </div>

        {isAdmin && showSampleAndDefaultLoaders && (
          <button
            type="button"
            onClick={() => void seedConfigDefaults()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] hover:opacity-90"
          >
            <Sparkles className="w-3.5 h-3.5" />
            Load GVPL Defaults
          </button>
        )}
      </div>

      {/* Sub-navigation bar */}
      <div className="flex flex-wrap gap-1.5">
        {activeTabs.map((t) => {
          const count =
            t.id === 'COMPANY_INFO'
              ? null
              : t.id === 'CURRENCY'
                ? Math.max(currencyCloudRows.length, 109)
                : configMasters.filter((c) => c.masterType === t.id).length;
          const active = tab === t.id;
          return (
            <button
              key={t.id}
              type="button"
              onClick={() => setTab(t.id)}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md border transition ${
                active
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              {t.label}
              {count !== null && <span className="ml-1.5 opacity-80">({count})</span>}
            </button>
          );
        })}
      </div>

      {tab === 'COMPANY_INFO' ? (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] pb-3">
            <div>
              <h2 className="text-base font-bold text-[var(--gvpl-text)]">Company Information — GVPL Master Profile</h2>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Synced with Android Configuration • Used on Purchase Orders, Challans, Packing Lists &amp; MTCs
              </p>
            </div>
            {isAdmin && (
              <div className="flex items-center gap-2">
                {companyDirty && (
                  <button
                    type="button"
                    disabled={savingCompany}
                    onClick={handleResetCompany}
                    className="px-3 py-2 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)] disabled:opacity-60"
                  >
                    Discard
                  </button>
                )}
                <button
                  type="button"
                  disabled={savingCompany || !companyValidation.isValid}
                  onClick={() => void handleSaveCompany()}
                  className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50"
                >
                  <Save className="w-3.5 h-3.5" />
                  {savingCompany ? 'Saving...' : 'Save Company Info'}
                </button>
              </div>
            )}
          </div>

          {!isAdmin && (
            <div className="flex items-center gap-2 px-3.5 py-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-xs text-[var(--gvpl-text-sec)]">
              <Lock className="w-4 h-4 shrink-0 text-[var(--gvpl-accent)]" />
              <span>Read-only: Only Admins can edit Company Information.</span>
            </div>
          )}

          <InlineFormError message={companyError || (isAdmin && !companyValidation.isValid ? companyValidation.hardErrors[0] : null)} />

          {isAdmin && companyValidation.hardErrors.length > 1 && (
            <div className="px-3 py-2 rounded-md border border-rose-500/30 bg-rose-500/10 text-xs text-rose-700 dark:text-rose-300 space-y-0.5">
              {companyValidation.hardErrors.map((err, i) => (
                <div key={i}>• {err}</div>
              ))}
            </div>
          )}

          {isAdmin && companyValidation.softWarnings.length > 0 && (
            <div className="flex items-start gap-2 px-3 py-2.5 rounded-md border border-amber-500/30 bg-amber-500/10 text-xs text-amber-800 dark:text-amber-200">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-600 dark:text-amber-400" />
              <div className="space-y-0.5">
                <div className="font-semibold">Optional field reminders (won&apos;t block saving):</div>
                <div>{companyValidation.softWarnings.join(' • ')}</div>
              </div>
            </div>
          )}

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
            <Field label="Company Name *" value={ci.companyName} disabled={!isAdmin} onChange={(v) => updateCi({ companyName: v })} />
            <Field label="Company Slogan / Short Name" value={ci.slogan} disabled={!isAdmin} onChange={(v) => updateCi({ slogan: v })} />
            <Field label="Contact Person *" value={ci.contactPerson} disabled={!isAdmin} onChange={(v) => updateCi({ contactPerson: v })} />
            <Field label="Company Email *" value={ci.email} disabled={!isAdmin} onChange={(v) => updateCi({ email: v })} />
            <Field label="Company Phone" value={ci.phone} disabled={!isAdmin} onChange={(v) => updateCi({ phone: v })} />
            <Field label="Financial Year" value={ci.financialYear} disabled={!isAdmin} onChange={(v) => updateCi({ financialYear: v })} mono />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 pt-2 border-t border-[var(--gvpl-border)]">
            <div className="space-y-3 p-4 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">Registered / Billing Address</h3>
              <div className="grid grid-cols-2 gap-2.5">
                <SearchableSelect
                  label="Country"
                  value={ci.country}
                  disabled={!isAdmin}
                  options={COUNTRIES.map((c) => ({ value: c, label: c }))}
                  onChange={(v) => updateCi({ country: v })}
                  allowCustom
                />
                <SearchableSelect
                  label="State"
                  value={ci.state}
                  disabled={!isAdmin}
                  options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
                  onChange={(v) => updateCi({ state: v })}
                  allowCustom
                />
                <Field label="City *" value={ci.city} disabled={!isAdmin} onChange={(v) => updateCi({ city: v })} />
                <Field label="Pincode *" value={ci.pincode} disabled={!isAdmin} onChange={(v) => updateCi({ pincode: v })} mono />
              </div>
              <TextAreaField label="Company Address *" value={ci.address} disabled={!isAdmin} onChange={(v) => updateCi({ address: v })} rows={2} />
            </div>

            <div className="space-y-3 p-4 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="flex items-center justify-between">
                <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">Plant / Delivery Address</h3>
                {isAdmin && (
                  <button
                    type="button"
                    onClick={() =>
                      updateCi({
                        deliveryCountry: ci.country,
                        deliveryState: ci.state,
                        deliveryCity: ci.city,
                        deliveryPincode: ci.pincode,
                        deliveryAddress: ci.address,
                      })
                    }
                    className="text-[11px] font-medium text-[var(--gvpl-accent)] hover:underline"
                  >
                    Copy from Billing
                  </button>
                )}
              </div>
              <div className="grid grid-cols-2 gap-2.5">
                <SearchableSelect
                  label="Delivery Country"
                  value={ci.deliveryCountry}
                  disabled={!isAdmin}
                  options={COUNTRIES.map((c) => ({ value: c, label: c }))}
                  onChange={(v) => updateCi({ deliveryCountry: v })}
                  allowCustom
                />
                <SearchableSelect
                  label="Delivery State"
                  value={ci.deliveryState}
                  disabled={!isAdmin}
                  options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
                  onChange={(v) => updateCi({ deliveryState: v })}
                  allowCustom
                />
                <Field label="Delivery City" value={ci.deliveryCity} disabled={!isAdmin} onChange={(v) => updateCi({ deliveryCity: v })} />
                <Field label="Delivery Pincode" value={ci.deliveryPincode} disabled={!isAdmin} onChange={(v) => updateCi({ deliveryPincode: v })} mono />
              </div>
              <TextAreaField label="Delivery Address" value={ci.deliveryAddress} disabled={!isAdmin} onChange={(v) => updateCi({ deliveryAddress: v })} rows={2} />
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5 pt-2 border-t border-[var(--gvpl-border)]">
            <Field label="GSTIN (15-char)" value={ci.gstin} disabled={!isAdmin} onChange={(v) => updateCi({ gstin: v.toUpperCase() })} mono />
            <Field label="PAN No. (10-char)" value={ci.panNo} disabled={!isAdmin} onChange={(v) => updateCi({ panNo: v.toUpperCase() })} mono />
            <Field label="UDYAM Reg. No." value={ci.udyamRegNo} disabled={!isAdmin} onChange={(v) => updateCi({ udyamRegNo: v.toUpperCase() })} mono />
            <Field label="CIN No." value={ci.cinNo} disabled={!isAdmin} onChange={(v) => updateCi({ cinNo: v.toUpperCase() })} mono />
            <Field label="MSME Reg. No." value={ci.msmeRegNo} disabled={!isAdmin} onChange={(v) => updateCi({ msmeRegNo: v.toUpperCase() })} mono />
            <Field label="IEC No." value={ci.iecNo} disabled={!isAdmin} onChange={(v) => updateCi({ iecNo: v.toUpperCase() })} mono />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5 pt-2 border-t border-[var(--gvpl-border)]">
            <Field label="Bank Name" value={ci.bankName} disabled={!isAdmin} onChange={(v) => updateCi({ bankName: v })} />
            <Field label="Bank Branch" value={ci.bankBranch} disabled={!isAdmin} onChange={(v) => updateCi({ bankBranch: v })} />
            <Field label="Account Name" value={ci.accountName} disabled={!isAdmin} onChange={(v) => updateCi({ accountName: v })} />
            <Field label="Account No." value={ci.accountNo} disabled={!isAdmin} onChange={(v) => updateCi({ accountNo: v })} mono />
            <Field label="IFSC Code (11-char)" value={ci.ifscCode} disabled={!isAdmin} onChange={(v) => updateCi({ ifscCode: v.toUpperCase() })} mono />
            <Field label="SWIFT Code" value={ci.swiftCode} disabled={!isAdmin} onChange={(v) => updateCi({ swiftCode: v.toUpperCase() })} mono />
          </div>

          <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-3">
            <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">
              Authorized Digital Signature, Built-in GVPL Round Seal &amp; Export LUT
            </h3>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3.5">
              <Field
                label="Authorized Signatory Name"
                value={ci.authorizedSignatoryName || ''}
                disabled={!isAdmin}
                onChange={(v) => updateCi({ authorizedSignatoryName: v })}
              />
              <Field
                label="Signatory Designation"
                value={ci.authorizedSignatoryTitle || ''}
                disabled={!isAdmin}
                onChange={(v) => updateCi({ authorizedSignatoryTitle: v })}
              />
              <Field
                label="Export LUT ARN No."
                value={ci.exportLutNo || ''}
                disabled={!isAdmin}
                onChange={(v) => updateCi({ exportLutNo: v.toUpperCase() })}
                mono
              />
              <Field
                label="Default Port of Loading"
                value={ci.defaultPortOfLoading || ''}
                disabled={!isAdmin}
                onChange={(v) => updateCi({ defaultPortOfLoading: v })}
              />
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-4 items-center p-3.5 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="space-y-1.5">
                <div className="text-xs font-semibold text-[var(--gvpl-text)]">Authorized Signature Image (JPG/PNG)</div>
                <input
                  type="file"
                  accept="image/*"
                  disabled={!isAdmin}
                  onChange={async (e) => {
                    const f = e.target.files?.[0];
                    if (!f) return;
                    try {
                      const dataUrl = await compressImageFileToDataUrl(f, 460, 0.72);
                      updateCi({ signatureImageDataUrl: dataUrl });
                      notify('Signature image loaded. Click Save Company Info to sync.', 'success');
                    } catch (err) {
                      notify(err instanceof Error ? err.message : 'Failed to load signature.', 'error');
                    }
                  }}
                  className="text-xs block w-full disabled:opacity-60"
                />
                {ci.signatureImageDataUrl && (
                  <div className="flex items-center gap-2 pt-1">
                    <img src={ci.signatureImageDataUrl} alt="Authorized Signature" width={140} height={48} loading="lazy" decoding="async" className="h-12 max-w-[140px] object-contain border rounded bg-white p-1" />
                    {isAdmin && (
                      <button
                        type="button"
                        onClick={() => updateCi({ signatureImageDataUrl: '' })}
                        className="text-[11px] font-semibold text-rose-600 hover:underline"
                      >
                        Clear
                      </button>
                    )}
                  </div>
                )}
              </div>

              <div className="space-y-1.5">
                <div className="text-xs font-semibold text-[var(--gvpl-text)]">Custom Company Stamp Image (Optional)</div>
                <input
                  type="file"
                  accept="image/*"
                  disabled={!isAdmin}
                  onChange={async (e) => {
                    const f = e.target.files?.[0];
                    if (!f) return;
                    try {
                      const dataUrl = await compressImageFileToDataUrl(f, 420, 0.72);
                      updateCi({ stampImageDataUrl: dataUrl });
                      notify('Company stamp image loaded. Click Save Company Info to sync.', 'success');
                    } catch (err) {
                      notify(err instanceof Error ? err.message : 'Failed to load stamp.', 'error');
                    }
                  }}
                  className="text-xs block w-full disabled:opacity-60"
                />
                {ci.stampImageDataUrl && (
                  <div className="flex items-center gap-2 pt-1">
                    <img src={ci.stampImageDataUrl} alt="Company Stamp" width={56} height={56} loading="lazy" decoding="async" className="h-14 w-14 object-contain border rounded bg-white p-1" />
                    {isAdmin && (
                      <button
                        type="button"
                        onClick={() => updateCi({ stampImageDataUrl: '' })}
                        className="text-[11px] font-semibold text-rose-600 hover:underline"
                      >
                        Clear
                      </button>
                    )}
                  </div>
                )}
              </div>

              <div className="flex items-center gap-3">
                <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
                  <input
                    type="checkbox"
                    disabled={!isAdmin}
                    checked={ci.useBuiltInDigitalSeal !== false}
                    onChange={(e) => updateCi({ useBuiltInDigitalSeal: e.target.checked })}
                  />
                  Use Built-in GVPL Round Seal
                </label>
                {ci.useBuiltInDigitalSeal !== false && !ci.stampImageDataUrl && (
                  <div
                    className="shrink-0 bg-white rounded-md p-1 border border-slate-200"
                    dangerouslySetInnerHTML={{ __html: buildGvplDigitalSealSvg(ci.companyName, ci.city) }}
                  />
                )}
              </div>
            </div>
          </div>
        </div>
      ) : tab === 'CURRENCY' ? (
        <CurrencyMasterPanel
          cloudCurrencies={currencyCloudRows}
          canEdit={canEditCurrency}
          onSaveBatch={saveCurrencyRatesBatch}
          onRefresh={() => notify('Currency list refreshed from GVPL Cloud.', 'success')}
        />
      ) : tab === 'VALVE_SERIAL' ? (
        <ValveSerialConfigPanel />
      ) : (
        <DataGrid
          rows={tabRows}
          columns={columns}
          addLabel={canAddConfig ? `Add ${activeTabLabel}` : undefined}
          onAdd={canAddConfig ? () => openModal(null) : undefined}
          onExport={(filtered) =>
            exportToCsv(
              `GVPL_${tab}.csv`,
              columns.map((c) => c.label),
              filtered.map((r) => columns.map((c) => c.accessor(r)))
            )
          }
          renderActions={(row) => (
            <AdaptiveRowActions
              align="right"
              actions={[
                {
                  id: 'cfg-edit',
                  label: 'Edit',
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 dark:text-amber-300 hover:bg-amber-500/25',
                  hidden: !canEditConfig,
                  onClick: () => openModal(row),
                },
                {
                  id: 'cfg-del',
                  label: 'Delete',
                  icon: <Trash2 className="w-3.5 h-3.5" />,
                  group: 'delete',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300 hover:bg-rose-500/25',
                  hidden: !canDeleteConfig,
                  onClick: () => {
                    void deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, row.id, 'Configuration', row.name);
                  },
                },
              ]}
            />
          )}
        />
      )}

      {tab !== 'COMPANY_INFO' && tab !== 'CURRENCY' && tab !== 'VALVE_SERIAL' && (
        <ConfigMasterFormModal
          open={modalOpen}
          tab={tab}
          tabLabel={activeTabLabel}
          isPlantSection={section === 'PLANT'}
          editing={editing}
          allMasters={configMasters}
          saving={savingConfig}
          onClose={() => !savingConfig && setModalOpen(false)}
          onSave={handleSaveMaster}
        />
      )}
    </div>
  );
};
