import React, { useEffect, useMemo, useState } from 'react';
import { Edit2, Save, Sparkles, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { COUNTRIES, DEFAULT_COMPANY_INFO, INDIAN_STATES } from '../data/gvplCatalogs';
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
    canWrite,
    canModifyModule,
    canDeleteModule,
    saveCompanyInfo,
    saveRecord,
    deleteRecord,
    seedConfigDefaults,
    showSampleAndDefaultLoaders,
    notify,
  } = useErp();

  const [section, setSection] = useState<'CONFIG' | 'PLANT'>('CONFIG');
  const [tab, setTab] = useState<ConfigTab>('COMPANY_INFO');
  const [editing, setEditing] = useState<ConfigMasterRecord | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [savingCompany, setSavingCompany] = useState(false);
  const [companyError, setCompanyError] = useState<string | null>(null);
  const [savingConfig, setSavingConfig] = useState(false);
  const [configError, setConfigError] = useState<string | null>(null);

  // Company Info form state
  const [ci, setCi] = useState(DEFAULT_COMPANY_INFO);
  useEffect(() => {
    if (companyInfo) {
      const cleaned: Record<string, unknown> = { ...(companyInfo as unknown as Record<string, unknown>) };
      delete cleaned.id;
      delete cleaned.memberUids;
      delete cleaned.createdBy;
      delete cleaned.createdAt;
      delete cleaned.updatedAt;
      setCi({ ...DEFAULT_COMPANY_INFO, ...(cleaned as unknown as typeof DEFAULT_COMPANY_INFO) });
    }
  }, [companyInfo]);

  // Config record modal state
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [subtitle, setSubtitle] = useState('');
  const [category, setCategory] = useState('');
  const [status, setStatus] = useState('ACTIVE');
  const [numericA, setNumericA] = useState('0');
  const [numericB, setNumericB] = useState('0');
  const [numericC, setNumericC] = useState('0');
  const [refCode, setRefCode] = useState('');
  const [details, setDetails] = useState('');
  const [entryType, setEntryType] = useState('Both');
  const [calcType, setCalcType] = useState('Percentage');
  const [calcOn, setCalcOn] = useState('Net Amount');
  const [amountEffect, setAmountEffect] = useState('Add');
  const [position, setPosition] = useState('Before Tax');
  const [ledgerName, setLedgerName] = useState('');
  const [parentGroup, setParentGroup] = useState('');
  const [nature, setNature] = useState('Assets');
  const [effectIn, setEffectIn] = useState('Balance Sheet');
  const [taxNames, setTaxNames] = useState('');
  const [expenseNames, setExpenseNames] = useState('');
  const [symbol, setSymbol] = useState('');

  const openModal = (rec: ConfigMasterRecord | null) => {
    setEditing(rec);
    setCode(rec?.code || '');
    setName(rec?.name || '');
    setSubtitle(rec?.subtitle || '');
    setCategory(rec?.category || (tab === 'HSN' ? 'Products' : tab === 'TAX' ? 'CGST' : ''));
    setStatus(rec?.status || 'ACTIVE');
    const isLegacyHsnInv =
      tab === 'HSN' && rec != null && rec.numericC > rec.numericA && Math.abs(rec.numericA + rec.numericB - rec.numericC) < 0.01;
    setNumericA(String(rec ? (isLegacyHsnInv ? rec.numericC : rec.numericA) : tab === 'HSN' ? 18 : 0));
    setNumericB(String(rec ? (isLegacyHsnInv ? rec.numericA : rec.numericB) : tab === 'HSN' ? 9 : 0));
    setNumericC(String(rec ? (isLegacyHsnInv ? rec.numericB : rec.numericC) : tab === 'HSN' ? 9 : 0));
    setRefCode(rec?.refCode || '');
    setDetails(rec?.details || '');
    setEntryType(rec?.entryType || 'Both');
    setCalcType(rec?.calcType || 'Percentage');
    setCalcOn(rec?.calcOn || 'Net Amount');
    setAmountEffect(rec?.amountEffect || 'Add');
    setPosition(rec?.position || 'Before Tax');
    setLedgerName(rec?.ledgerName || '');
    setParentGroup(rec?.parentGroup || '');
    setNature(rec?.nature || 'Assets');
    setEffectIn(rec?.effectIn || 'Balance Sheet');
    setTaxNames(rec?.taxNames || '');
    setExpenseNames(rec?.expenseNames || '');
    setSymbol(rec?.symbol || '');
    setConfigError(null);
    setModalOpen(true);
  };

  const handleSaveConfig = async () => {
    if (savingConfig) return;
    const trimmedCode = code.trim();
    const trimmedName = name.trim();
    if (!trimmedName) {
      const msg = 'Name / Title is required.';
      setConfigError(msg);
      notify(msg, 'error');
      return;
    }
    const existingInTab = configMasters.filter((c) => c.masterType === tab && c.id !== editing?.id);
    if (trimmedCode && existingInTab.some((c) => c.code.trim().toLowerCase() === trimmedCode.toLowerCase())) {
      const msg = `Duplicate code "${trimmedCode}" already exists in ${activeTabLabel}.`;
      setConfigError(msg);
      notify(msg, 'error');
      return;
    }
    if (existingInTab.some((c) => c.name.trim().toLowerCase() === trimmedName.toLowerCase())) {
      const msg = `Duplicate entry "${trimmedName}" already exists in ${activeTabLabel}.`;
      setConfigError(msg);
      notify(msg, 'error');
      return;
    }
    setConfigError(null);
    setSavingConfig(true);
    try {
      const payload = {
        masterType: tab,
        code: trimmedCode,
        name: trimmedName,
        subtitle: subtitle.trim(),
        category: category.trim(),
        status,
        numericA: Number(numericA) || 0,
        numericB: Number(numericB) || 0,
        numericC: Number(numericC) || 0,
        flagA: editing?.flagA ?? false,
        flagB: editing?.flagB ?? false,
        colorCode: editing?.colorCode || '',
        refCode: refCode.trim(),
        details: details.trim(),
        entryType,
        calcType,
        calcOn,
        amountEffect,
        position,
        ledgerName: ledgerName.trim(),
        parentGroup: parentGroup.trim(),
        nature,
        effectIn,
        taxNames: taxNames.trim(),
        expenseNames: expenseNames.trim(),
        symbol: symbol.trim(),
      };
      await saveRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, editing?.id || null, payload, 'Configuration', `${tab}: ${payload.name}`);
      setModalOpen(false);
    } catch (err) {
      setConfigError(err instanceof Error ? err.message : 'Failed to save configuration entry.');
    } finally {
      setSavingConfig(false);
    }
  };

  const tabRows = useMemo(() => configMasters.filter((c) => c.masterType === tab), [configMasters, tab]);

  const columns = useMemo<ColumnDef<ConfigMasterRecord>[]>(() => {
    switch (tab) {
      case 'TERMS':
        return [
          { key: 'name', label: 'Title', accessor: (r) => r.name },
          { key: 'category', label: 'Type', accessor: (r) => r.category || '-' },
          { key: 'details', label: 'Conditions', accessor: (r) => r.details || '-' },
        ];
      case 'TRANSPORT':
        return [
          { key: 'name', label: 'Transport Name', accessor: (r) => r.name },
          { key: 'refCode', label: 'Transport ID / GSTIN', mono: true, accessor: (r) => r.refCode || '-' },
          { key: 'details', label: 'Address / Route', accessor: (r) => r.details || '-' },
        ];
      case 'HSN': {
        const isInv = (r: ConfigMasterRecord) =>
          r.numericC > r.numericA && Math.abs(r.numericA + r.numericB - r.numericC) < 0.01;
        return [
          { key: 'code', label: 'HSN Code', mono: true, accessor: (r) => r.code || '-' },
          { key: 'category', label: 'Type', accessor: (r) => r.category || 'Products' },
          { key: 'numericA', label: 'IGST %', align: 'right', accessor: (r) => `${isInv(r) ? r.numericC : r.numericA}%` },
          { key: 'numericB', label: 'CGST %', align: 'right', accessor: (r) => `${isInv(r) ? r.numericA : r.numericB}%` },
          { key: 'numericC', label: 'SGST %', align: 'right', accessor: (r) => `${isInv(r) ? r.numericB : r.numericC}%` },
          { key: 'name', label: 'Description', accessor: (r) => r.name },
        ];
      }
      case 'TAX':
        return [
          { key: 'name', label: 'Tax Name', accessor: (r) => r.name },
          { key: 'category', label: 'Tax Type', accessor: (r) => r.category || '-' },
          { key: 'calcType', label: 'Calcu. Type', accessor: (r) => r.calcType || '-' },
          { key: 'ledgerName', label: 'Ledger Name', accessor: (r) => r.ledgerName || '-' },
          { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
        ];
      case 'TAX_CLASS':
        return [
          { key: 'name', label: 'Tax Class Name', accessor: (r) => r.name },
          { key: 'entryType', label: 'Entry Type', accessor: (r) => r.entryType || '-' },
          { key: 'category', label: 'SP Type', accessor: (r) => r.category || '-' },
          { key: 'ledgerName', label: 'Ledger Name', accessor: (r) => r.ledgerName || '-' },
          { key: 'taxNames', label: 'Tax Names', accessor: (r) => r.taxNames || '-' },
        ];
      case 'EXPENSE':
        return [
          { key: 'name', label: 'Expense Name', accessor: (r) => r.name },
          { key: 'entryType', label: 'Entry Type', accessor: (r) => r.entryType || '-' },
          { key: 'calcType', label: 'Calcu. Type', accessor: (r) => r.calcType || '-' },
          { key: 'calcOn', label: 'Calcu. On', accessor: (r) => r.calcOn || '-' },
          { key: 'ledgerName', label: 'Ledger', accessor: (r) => r.ledgerName || '-' },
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
          { key: 'subtitle', label: 'Standard Spec', accessor: (r) => r.subtitle || '-' },
        ];
      case 'CURRENCY':
        return [
          { key: 'code', label: 'Currency', mono: true, accessor: (r) => r.code || '-' },
          { key: 'name', label: 'Currency Name', accessor: (r) => r.name },
          { key: 'symbol', label: 'Symbol', accessor: (r) => r.symbol || '-' },
          { key: 'numericA', label: 'INR Rate', align: 'right', accessor: (r) => r.numericA.toFixed(2) },
        ];
      case 'COMPANY_INFO':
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
          const count = t.id === 'COMPANY_INFO' ? null : configMasters.filter((c) => c.masterType === t.id).length;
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
          <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] pb-3">
            <div>
              <h2 className="text-base font-bold text-[var(--gvpl-text)]">Company Information — GVPL Master Profile</h2>
              <p className="text-xs text-[var(--gvpl-text-sec)]">
                Synced with Android Configuration • Used on Purchase Orders, Challans, Packing Lists &amp; MTCs
              </p>
            </div>
            {isAdmin && (
              <button
                type="button"
                disabled={savingCompany}
                onClick={async () => {
                  const trimmed = {
                    ...ci,
                    companyName: ci.companyName.trim(),
                    contactPerson: ci.contactPerson.trim(),
                    email: ci.email.trim(),
                    city: ci.city.trim(),
                    pincode: ci.pincode.trim(),
                    address: ci.address.trim(),
                  };
                  if (trimmed.companyName.length < 2) {
                    setCompanyError('Company Name must be at least 2 characters.');
                    return;
                  }
                  if (!trimmed.contactPerson) {
                    setCompanyError('Contact Person is required.');
                    return;
                  }
                  if (trimmed.email.length < 3) {
                    setCompanyError('Company Email is required.');
                    return;
                  }
                  if (!trimmed.city) {
                    setCompanyError('City is required.');
                    return;
                  }
                  if (trimmed.pincode.length < 4) {
                    setCompanyError('Pincode must be at least 4 characters.');
                    return;
                  }
                  if (trimmed.address.length < 4) {
                    setCompanyError('Company Address must be at least 4 characters.');
                    return;
                  }
                  setCompanyError(null);
                  setSavingCompany(true);
                  try {
                    await saveCompanyInfo(trimmed);
                  } catch (err) {
                    setCompanyError(err instanceof Error ? err.message : 'Failed to save Company Info.');
                  } finally {
                    setSavingCompany(false);
                  }
                }}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-60"
              >
                <Save className="w-3.5 h-3.5" />
                {savingCompany ? 'Saving...' : 'Save Company Info'}
              </button>
            )}
          </div>

          <InlineFormError message={companyError} />

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5">
            <Field label="Company Name *" value={ci.companyName} onChange={(v) => setCi({ ...ci, companyName: v })} />
            <Field label="Company Slogan / Short Name" value={ci.slogan} onChange={(v) => setCi({ ...ci, slogan: v })} />
            <Field label="Contact Person" value={ci.contactPerson} onChange={(v) => setCi({ ...ci, contactPerson: v })} />
            <Field label="Company Email" value={ci.email} onChange={(v) => setCi({ ...ci, email: v })} />
            <Field label="Company Phone" value={ci.phone} onChange={(v) => setCi({ ...ci, phone: v })} />
            <Field label="Financial Year" value={ci.financialYear} onChange={(v) => setCi({ ...ci, financialYear: v })} mono />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 pt-2 border-t border-[var(--gvpl-border)]">
            <div className="space-y-3 p-4 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">Registered / Billing Address</h3>
              <div className="grid grid-cols-2 gap-2.5">
                <SearchableSelect
                  label="Country"
                  value={ci.country}
                  options={COUNTRIES.map((c) => ({ value: c, label: c }))}
                  onChange={(v) => setCi({ ...ci, country: v })}
                  allowCustom
                />
                <SearchableSelect
                  label="State"
                  value={ci.state}
                  options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
                  onChange={(v) => setCi({ ...ci, state: v })}
                  allowCustom
                />
                <Field label="City" value={ci.city} onChange={(v) => setCi({ ...ci, city: v })} />
                <Field label="Pincode" value={ci.pincode} onChange={(v) => setCi({ ...ci, pincode: v })} mono />
              </div>
              <TextAreaField label="Company Address" value={ci.address} onChange={(v) => setCi({ ...ci, address: v })} rows={2} />
            </div>

            <div className="space-y-3 p-4 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div className="flex items-center justify-between">
                <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">Plant / Delivery Address</h3>
                <button
                  type="button"
                  onClick={() =>
                    setCi({
                      ...ci,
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
              </div>
              <div className="grid grid-cols-2 gap-2.5">
                <SearchableSelect
                  label="Delivery Country"
                  value={ci.deliveryCountry}
                  options={COUNTRIES.map((c) => ({ value: c, label: c }))}
                  onChange={(v) => setCi({ ...ci, deliveryCountry: v })}
                  allowCustom
                />
                <SearchableSelect
                  label="Delivery State"
                  value={ci.deliveryState}
                  options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
                  onChange={(v) => setCi({ ...ci, deliveryState: v })}
                  allowCustom
                />
                <Field label="Delivery City" value={ci.deliveryCity} onChange={(v) => setCi({ ...ci, deliveryCity: v })} />
                <Field label="Delivery Pincode" value={ci.deliveryPincode} onChange={(v) => setCi({ ...ci, deliveryPincode: v })} mono />
              </div>
              <TextAreaField label="Delivery Address" value={ci.deliveryAddress} onChange={(v) => setCi({ ...ci, deliveryAddress: v })} rows={2} />
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5 pt-2 border-t border-[var(--gvpl-border)]">
            <Field label="GSTIN" value={ci.gstin} onChange={(v) => setCi({ ...ci, gstin: v.toUpperCase() })} mono />
            <Field label="PAN No." value={ci.panNo} onChange={(v) => setCi({ ...ci, panNo: v.toUpperCase() })} mono />
            <Field label="UDYAM Reg. No." value={ci.udyamRegNo} onChange={(v) => setCi({ ...ci, udyamRegNo: v })} mono />
            <Field label="CIN No." value={ci.cinNo} onChange={(v) => setCi({ ...ci, cinNo: v })} mono />
            <Field label="MSME Reg. No." value={ci.msmeRegNo} onChange={(v) => setCi({ ...ci, msmeRegNo: v })} mono />
            <Field label="IEC No." value={ci.iecNo} onChange={(v) => setCi({ ...ci, iecNo: v })} mono />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5 pt-2 border-t border-[var(--gvpl-border)]">
            <Field label="Bank Name" value={ci.bankName} onChange={(v) => setCi({ ...ci, bankName: v })} />
            <Field label="Bank Branch" value={ci.bankBranch} onChange={(v) => setCi({ ...ci, bankBranch: v })} />
            <Field label="Account Name" value={ci.accountName} onChange={(v) => setCi({ ...ci, accountName: v })} />
            <Field label="Account No." value={ci.accountNo} onChange={(v) => setCi({ ...ci, accountNo: v })} mono />
            <Field label="IFSC Code" value={ci.ifscCode} onChange={(v) => setCi({ ...ci, ifscCode: v.toUpperCase() })} mono />
            <Field label="SWIFT Code" value={ci.swiftCode} onChange={(v) => setCi({ ...ci, swiftCode: v.toUpperCase() })} mono />
          </div>

          <div className="pt-3 border-t border-[var(--gvpl-border)] space-y-3">
            <h3 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-accent)]">
              Authorized Digital Signature, Built-in GVPL Round Seal & Export LUT
            </h3>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3.5">
              <Field
                label="Authorized Signatory Name"
                value={ci.authorizedSignatoryName || ''}
                onChange={(v) => setCi({ ...ci, authorizedSignatoryName: v })}
              />
              <Field
                label="Signatory Designation"
                value={ci.authorizedSignatoryTitle || ''}
                onChange={(v) => setCi({ ...ci, authorizedSignatoryTitle: v })}
              />
              <Field
                label="Export LUT ARN No."
                value={ci.exportLutNo || ''}
                onChange={(v) => setCi({ ...ci, exportLutNo: v.toUpperCase() })}
                mono
              />
              <Field
                label="Default Port of Loading"
                value={ci.defaultPortOfLoading || ''}
                onChange={(v) => setCi({ ...ci, defaultPortOfLoading: v })}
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
                      setCi((prev) => ({ ...prev, signatureImageDataUrl: dataUrl }));
                      notify('Signature image loaded. Click Save Company Info to sync.', 'success');
                    } catch (err) {
                      notify(err instanceof Error ? err.message : 'Failed to load signature.', 'error');
                    }
                  }}
                  className="text-xs block w-full"
                />
                {ci.signatureImageDataUrl && (
                  <div className="flex items-center gap-2 pt-1">
                    <img src={ci.signatureImageDataUrl} alt="Authorized Signature" className="h-12 max-w-[140px] object-contain border rounded bg-white p-1" />
                    <button
                      type="button"
                      onClick={() => setCi({ ...ci, signatureImageDataUrl: '' })}
                      className="text-[11px] font-semibold text-rose-600 hover:underline"
                    >
                      Clear
                    </button>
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
                      setCi((prev) => ({ ...prev, stampImageDataUrl: dataUrl }));
                      notify('Company stamp image loaded. Click Save Company Info to sync.', 'success');
                    } catch (err) {
                      notify(err instanceof Error ? err.message : 'Failed to load stamp.', 'error');
                    }
                  }}
                  className="text-xs block w-full"
                />
                {ci.stampImageDataUrl && (
                  <div className="flex items-center gap-2 pt-1">
                    <img src={ci.stampImageDataUrl} alt="Company Stamp" className="h-14 w-14 object-contain border rounded bg-white p-1" />
                    <button
                      type="button"
                      onClick={() => setCi({ ...ci, stampImageDataUrl: '' })}
                      className="text-[11px] font-semibold text-rose-600 hover:underline"
                    >
                      Clear
                    </button>
                  </div>
                )}
              </div>

              <div className="flex items-center gap-3">
                <label className="flex items-center gap-2 text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
                  <input
                    type="checkbox"
                    checked={ci.useBuiltInDigitalSeal !== false}
                    onChange={(e) => setCi({ ...ci, useBuiltInDigitalSeal: e.target.checked })}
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
      ) : (
        <DataGrid
          rows={tabRows}
          columns={columns}
          addLabel={canWrite ? `Add ${activeTabLabel}` : undefined}
          onAdd={canWrite ? () => openModal(null) : undefined}
          onExport={(filtered) =>
            exportToCsv(
              `GVPL_${tab}.csv`,
              columns.map((c) => c.label),
              filtered.map((r) => columns.map((c) => c.accessor(r)))
            )
          }
          renderActions={(row) => (
            <div className="flex items-center gap-1">
              {canModifyModule('Configuration') && (
                <button
                  type="button"
                  title="Edit"
                  onClick={() => openModal(row)}
                  className="p-1.5 rounded-full bg-amber-500/15 text-amber-600 dark:text-amber-300 hover:bg-amber-500/25"
                >
                  <Edit2 className="w-3.5 h-3.5" />
                </button>
              )}
              {(canDeleteModule('Configuration') || isAdmin) && (
                <button
                  type="button"
                  title="Delete"
                  onClick={() => {
                    void deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, row.id, 'Configuration', row.name);
                  }}
                  className="p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300 hover:bg-rose-500/25"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          )}
        />
      )}

      <Modal
        open={modalOpen}
        onClose={() => !savingConfig && setModalOpen(false)}
        title={`${editing ? 'Update' : 'Add'} ${activeTabLabel}`}
        footer={
          <>
            <button
              type="button"
              disabled={savingConfig}
              onClick={() => setModalOpen(false)}
              className="px-4 py-2 text-xs font-medium rounded-md border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Cancel
            </button>
            <SaveActionButton saving={savingConfig} onClick={() => void handleSaveConfig()} />
          </>
        }
      >
        <InlineFormError message={configError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label={tab === 'HSN' ? 'HSN Code *' : tab === 'CURRENCY' ? 'Currency Code *' : 'Code'} value={code} onChange={setCode} mono />
          <Field label="Name / Title *" value={name} onChange={setName} />
          <Field label="Category / Type" value={category} onChange={setCategory} />
          <SelectField label="Status" value={status} options={['ACTIVE', 'INACTIVE']} onChange={setStatus} />
          {(tab === 'HSN' || tab === 'CURRENCY' || tab === 'TAX' || tab === 'EXPENSE') && (
            <Field label={tab === 'CURRENCY' ? 'Exchange Rate (INR)' : 'Primary Rate / IGST %'} value={numericA} onChange={setNumericA} type="number" />
          )}
          {tab === 'HSN' && (
            <>
              <Field label="CGST %" value={numericB} onChange={setNumericB} type="number" />
              <Field label="SGST %" value={numericC} onChange={setNumericC} type="number" />
            </>
          )}
          {tab === 'CURRENCY' && <Field label="Currency Symbol" value={symbol} onChange={setSymbol} placeholder="₹ / $ / €" />}
          {tab === 'TRANSPORT' && <Field label="Transport ID / GSTIN" value={refCode} onChange={setRefCode} mono />}
          {(tab === 'TEST_TYPE' || section === 'PLANT') && (
            <Field
              label={tab === 'TEST_TYPE' ? 'Standard Specification' : 'Specification / Timing / Make'}
              value={subtitle}
              onChange={setSubtitle}
              placeholder={tab === 'TEST_TYPE' ? 'API 598 / ASME B16.34' : 'Optional specification or shift timing'}
            />
          )}
          {(tab === 'TAX' || tab === 'TAX_CLASS' || tab === 'EXPENSE') && (
            <>
              <SelectField label="Entry Type" value={entryType} options={['Sales', 'Purchase', 'Both']} onChange={setEntryType} />
              <Field label="Ledger Name" value={ledgerName} onChange={setLedgerName} />
            </>
          )}
          {(tab === 'TAX' || tab === 'EXPENSE') && (
            <>
              <SelectField label="Calculation Type" value={calcType} options={['Percentage', 'Amount', 'Quantity']} onChange={setCalcType} />
              <SelectField label="Calculate On" value={calcOn} options={['Net Amount', 'Basic Amount', 'Manual']} onChange={setCalcOn} />
              <SelectField label="Amount Effect" value={amountEffect} options={['Add', 'Deduct']} onChange={setAmountEffect} />
              <SelectField label="Position" value={position} options={['Before Tax', 'After Tax']} onChange={setPosition} />
            </>
          )}
          {tab === 'TAX_CLASS' && (
            <>
              <Field label="Tax Names" value={taxNames} onChange={setTaxNames} placeholder="CGST 9%, SGST 9%" />
              <Field label="Expense Names" value={expenseNames} onChange={setExpenseNames} placeholder="Packing, Freight" />
            </>
          )}
          {tab === 'GROUP' && (
            <>
              <SearchableSelect
                label="Parent Group"
                value={parentGroup}
                options={configMasters
                  .filter((c) => c.masterType === 'GROUP' && c.id !== editing?.id)
                  .map((g) => ({ value: g.name, label: g.name, sublabel: g.nature || undefined }))}
                onChange={setParentGroup}
                allowCustom
                placeholder="Search or enter parent group..."
              />
              <SelectField label="Nature" value={nature} options={['Assets', 'Liabilities', 'Income', 'Expenses']} onChange={setNature} />
              <SelectField label="Effect In" value={effectIn} options={['Balance Sheet', 'Trading Account', 'Profit & Loss']} onChange={setEffectIn} />
            </>
          )}
        </div>
        <TextAreaField label="Details / Conditions / Route" value={details} onChange={setDetails} rows={3} />
      </Modal>
    </div>
  );
};
