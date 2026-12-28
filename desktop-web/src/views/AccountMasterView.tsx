import React, { useCallback, useMemo, useRef, useState } from 'react';
import {
  ArrowRightLeft,
  Ban,
  Building2,
  CheckCircle2,
  Cog,
  Edit2,
  Mail,
  Phone,
  Plus,
  Receipt,
  Settings,
  Sparkles,
  Trash2,
  Users,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import {
  authenticGvplParties,
  COUNTRIES,
  INDIAN_STATES,
  parseExtraContacts,
  parseGstBranches,
  parseVendorProcesses,
  REGISTRATION_TYPES,
  serializeExtraContacts,
  serializeGstBranches,
  serializeVendorProcesses,
  verifyIndianGstin,
  type GstinVerifyResult,
  type PartyContactItem,
  type PartyGstBranchItem,
  type VendorProcessRateItem,
} from '../data/gvplCatalogs';
import { ERP_CONSTANTS, FIRESTORE_COLLECTIONS, type PartyRecord } from '../types/erp';
import { exportToCsv } from '../lib/csv';
import {
  getSavedGstApiKey,
  lookupGstinOnline,
  saveGstApiKey,
  type GstOnlineLookupResult,
} from '../lib/gstLookup';
import {
  clearLocalDraft,
  DraftRestoredBanner,
  loadLocalDraft,
  useDraftAutoSave,
} from '../lib/formDrafts';
import { defaultLedgerGroupForPartyType, resolvePartyTaxDefaults } from '../lib/erpValidation';
import {
  isGstinRequired,
  normalizeRegistrationType,
  validateAndNormalizeParty,
  validateContactToAdd,
  validateGstBranchToAdd,
  validateLeadConversion,
  validatePartySettings,
  validateVendorProcessToAdd,
} from '../lib/accountValidation';

type PrimaryTab = 'CUSTOMER' | 'SUPPLIER' | 'VENDOR';
type CustomerSubTab = 'CUSTOMER' | 'LEAD';
type StatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';

export const AccountMasterView: React.FC = () => {
  const {
    parties,
    employees,
    members,
    configMasters,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    seedAccountDefaults,
    showSampleAndDefaultLoaders,
    navigateToMasterCreator,
    notify,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
  } = useErp();

  const canAddAccount = canWriteModule('Account Master');
  const canEditAccount = canModifyModule('Account Master');
  const canDeleteAccount = canDeleteModule('Account Master');

  const [primaryTab, setPrimaryTab] = useState<PrimaryTab>('CUSTOMER');
  const [customerSubTab, setCustomerSubTab] = useState<CustomerSubTab>('CUSTOMER');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ACTIVE');

  // Form modal state
  const [editing, setEditing] = useState<PartyRecord | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [companyName, setCompanyName] = useState('');
  const [partyCode, setPartyCode] = useState('');
  const [salesExecutive, setSalesExecutive] = useState('None');
  const [contactPerson, setContactPerson] = useState('');
  const [designation, setDesignation] = useState('');
  const [mobile, setMobile] = useState('');
  const [whatsapp, setWhatsapp] = useState('');
  const [email, setEmail] = useState('');
  const [creditDays, setCreditDays] = useState('0');
  const [registrationType, setRegistrationType] = useState('Registered');
  const [gstin, setGstin] = useState('');
  const [pan, setPan] = useState('');
  const [distanceKm, setDistanceKm] = useState('0');
  const [currency, setCurrency] = useState('INR');
  const [country, setCountry] = useState('India');
  const [state, setState] = useState('Gujarat');
  const [city, setCity] = useState('');
  const [pincode, setPincode] = useState('');
  const [address, setAddress] = useState('');
  const [active, setActive] = useState(true);
  const [verifyRes, setVerifyRes] = useState<GstinVerifyResult | null>(null);
  const [gstOnlineRes, setGstOnlineRes] = useState<GstOnlineLookupResult | null>(null);
  const [gstFetching, setGstFetching] = useState(false);
  const [showGstKeyBox, setShowGstKeyBox] = useState(false);
  const [gstApiKeyDraft, setGstApiKeyDraft] = useState(() => getSavedGstApiKey());
  const [savingParty, setSavingParty] = useState(false);
  const [partyError, setPartyError] = useState<string | null>(null);
  const [savingSub, setSavingSub] = useState(false);
  const [subError, setSubError] = useState<string | null>(null);
  const [subWarning, setSubWarning] = useState<string | null>(null);
  const [confirmLead, setConfirmLead] = useState<PartyRecord | null>(null);
  const [draftRestoredAt, setDraftRestoredAt] = useState<number | null>(null);
  const partyBaselineRef = useRef<string | null>(null);

  const runOnlineGstLookup = async (rawCode: string) => {
    const clean = rawCode.trim().toUpperCase().replace(/\s+/g, '');
    if (clean.length !== 15) {
      const local = verifyIndianGstin(clean);
      setVerifyRes(local);
      setGstOnlineRes(null);
      return;
    }
    setGstFetching(true);
    setVerifyRes(null);
    try {
      const res = await lookupGstinOnline(clean);
      setGstOnlineRes(res);
      if (res.valid) {
        setGstin(res.normalizedGstin);
        if (res.pan) setPan(res.pan);
        if (res.state) {
          const matchedState = INDIAN_STATES.find((s) => s.toLowerCase() === res.state.toLowerCase()) || res.state;
          setState(matchedState);
          setCountry('India');
        }
        if (res.onlineMatched) {
          const bestName = res.tradeName || res.legalName;
          if (bestName) setCompanyName(bestName);
          if (res.city) setCity(res.city);
          if (res.pincode) setPincode(res.pincode);
          if (res.address) setAddress(res.address);
          notify(`GST Details auto-filled for ${bestName}`, 'success');
        }
      }
    } finally {
      setGstFetching(false);
    }
  };

  // Action popups (Contacts, GST Branches, Vendor Processes)
  const [contactsParty, setContactsParty] = useState<PartyRecord | null>(null);
  const [contactItems, setContactItems] = useState<PartyContactItem[]>([]);
  const [newContact, setNewContact] = useState<PartyContactItem>({ name: '', designation: '', mobile: '', email: '' });

  const [gstParty, setGstParty] = useState<PartyRecord | null>(null);
  const [gstBranches, setGstBranches] = useState<PartyGstBranchItem[]>([]);
  const [newBranch, setNewBranch] = useState<PartyGstBranchItem>({ gstin: '', state: 'Gujarat', city: '', pincode: '', deliveryAddress: '' });

  const [procParty, setProcParty] = useState<PartyRecord | null>(null);
  const [procItems, setProcItems] = useState<VendorProcessRateItem[]>([]);
  const [newProc, setNewProc] = useState<VendorProcessRateItem>({
    processName: ERP_CONSTANTS.PROCESS_STAGES[0],
    ratePerUnit: '',
    unit: 'NOS',
    remark: '',
  });

  // Party Settings modal state (Ledger Group, TDS, TCS)
  const [settingsParty, setSettingsParty] = useState<PartyRecord | null>(null);
  const [psLedgerGroup, setPsLedgerGroup] = useState('Sundry Debtors');
  const [psTdsApplicable, setPsTdsApplicable] = useState(false);
  const [psTdsPercent, setPsTdsPercent] = useState('0');
  const [psTcsApplicable, setPsTcsApplicable] = useState(false);
  const [psTcsPercent, setPsTcsPercent] = useState('0');

  const ledgerGroupOptions = useMemo(() => {
    const fromConfig = configMasters
      .filter((c) => c.masterType === 'GROUP' && c.name.trim())
      .map((c) => c.name.trim());
    return Array.from(new Set(['Sundry Debtors', 'Sundry Creditors', ...fromConfig]));
  }, [configMasters]);

  const activePartyType: PartyRecord['partyType'] = primaryTab === 'CUSTOMER' ? customerSubTab : primaryTab;
  const isCustomerOrLead = activePartyType === 'CUSTOMER' || activePartyType === 'LEAD';

  const currencyOptions = useMemo(() => {
    const list = configMasters.filter((c) => c.masterType === 'CURRENCY').map((c) => c.code || 'INR');
    return Array.from(new Set(['INR', 'USD', 'EUR', 'AED', ...list]));
  }, [configMasters]);

  const salesExecOptions = useMemo(() => {
    const names = [
      ...employees.filter((e) => e.active !== false).map((e) => e.name),
      ...members.filter((m) => m.active).map((m) => m.displayName),
    ].filter(Boolean);
    return ['None', ...Array.from(new Set(names))];
  }, [employees, members]);

  const processStageOptions = useMemo(() => {
    const custom = configMasters
      .filter((c) => c.masterType === 'PROCESS_STAGE' && c.status === 'ACTIVE')
      .map((c) => c.name.trim())
      .filter(Boolean);
    return Array.from(new Set([...ERP_CONSTANTS.PROCESS_STAGES, ...custom]));
  }, [configMasters]);

  const typeRows = useMemo(
    () => parties.filter((p) => p.partyType === activePartyType),
    [parties, activePartyType]
  );

  const statusCounts = useMemo(
    () => ({
      all: typeRows.length,
      active: typeRows.filter((p) => p.active !== false).length,
      inactive: typeRows.filter((p) => p.active === false).length,
    }),
    [typeRows]
  );

  const filteredRows = useMemo(() => {
    if (statusFilter === 'ACTIVE') return typeRows.filter((p) => p.active !== false);
    if (statusFilter === 'INACTIVE') return typeRows.filter((p) => p.active === false);
    return typeRows;
  }, [typeRows, statusFilter]);

  const missingDefaultAccounts = useMemo(() => {
    const existingKeys = new Set(
      parties.map((p) => `${p.partyType.toUpperCase()}::${p.companyName.trim().toLowerCase()}`)
    );
    return authenticGvplParties().filter(
      (p) => !existingKeys.has(`${p.partyType.toUpperCase()}::${p.companyName.trim().toLowerCase()}`)
    ).length;
  }, [parties]);

  const partyDraftKey = formOpen ? `party_form:${editing?.id || activePartyType}` : '';

  const buildCleanPartySnapshot = useCallback((p: PartyRecord | null) => ({
    companyName: p?.companyName || '',
    partyCode: p?.partyCode || '',
    salesExecutive: p?.salesExecutive || 'None',
    contactPerson: p?.contactPerson || '',
    designation: p?.designation || '',
    mobile: p?.mobile || '',
    whatsapp: p?.whatsapp || '',
    email: p?.email || '',
    creditDays: String(p?.creditDays ?? 0),
    registrationType: normalizeRegistrationType(p?.registrationType || 'Registered'),
    gstin: p?.gstin || '',
    pan: p?.pan || '',
    distanceKm: String(p?.distanceKm ?? 0),
    currency: p?.currency || 'INR',
    country: p?.country || 'India',
    state: p?.state || 'Gujarat',
    city: p?.city || '',
    pincode: p?.pincode || '',
    address: p?.address || '',
    active: p?.active ?? true,
  }), []);

  const applyPartySnapshot = useCallback((v: ReturnType<typeof buildCleanPartySnapshot>) => {
    setCompanyName(v.companyName);
    setPartyCode(v.partyCode);
    setSalesExecutive(v.salesExecutive);
    setContactPerson(v.contactPerson);
    setDesignation(v.designation);
    setMobile(v.mobile);
    setWhatsapp(v.whatsapp);
    setEmail(v.email);
    setCreditDays(v.creditDays);
    setRegistrationType(normalizeRegistrationType(v.registrationType));
    setGstin(v.gstin);
    setPan(v.pan);
    setDistanceKm(v.distanceKm);
    setCurrency(v.currency);
    setCountry(v.country);
    setState(v.state);
    setCity(v.city);
    setPincode(v.pincode);
    setAddress(v.address);
    setActive(v.active ?? true);
  }, []);

  const partyDraftSnapshot = useMemo(
    () => ({
      companyName,
      partyCode,
      salesExecutive,
      contactPerson,
      designation,
      mobile,
      whatsapp,
      email,
      creditDays,
      registrationType,
      gstin,
      pan,
      distanceKm,
      currency,
      country,
      state,
      city,
      pincode,
      address,
      active,
    }),
    [
      companyName,
      partyCode,
      salesExecutive,
      contactPerson,
      designation,
      mobile,
      whatsapp,
      email,
      creditDays,
      registrationType,
      gstin,
      pan,
      distanceKm,
      currency,
      country,
      state,
      city,
      pincode,
      address,
      active,
    ]
  );

  const gstRequired = isGstinRequired(registrationType);
  const livePartyValidation = useMemo(() => {
    if (!formOpen) return null;
    return validateAndNormalizeParty({
      raw: {
        partyType: editing?.partyType || activePartyType,
        partyCode,
        companyName,
        salesExecutive: salesExecutive === 'None' ? '' : salesExecutive,
        contactPerson,
        designation: isCustomerOrLead ? designation : '',
        mobile,
        whatsapp,
        email,
        gstin,
        pan,
        creditDays: Number(creditDays) || 0,
        registrationType,
        currency: (currency || 'INR').trim() || 'INR',
        distanceKm: isCustomerOrLead ? Number(distanceKm) || 0 : 0,
        country,
        state,
        city,
        pincode,
        address,
        extraContacts: editing?.extraContacts || '',
        gstDetails: editing?.gstDetails || '',
        vendorProcesses: editing?.vendorProcesses || '',
        ledgerGroup: editing?.ledgerGroup || defaultLedgerGroupForPartyType(editing?.partyType || activePartyType),
        tdsApplicable: editing?.tdsApplicable ?? false,
        tdsPercent: editing?.tdsPercent ?? 0,
        tcsApplicable: editing?.tcsApplicable ?? false,
        tcsPercent: editing?.tcsPercent ?? 0,
        active,
      },
      editingId: editing?.id || null,
      existingParties: parties,
      creditDaysText: creditDays,
      distanceKmText: distanceKm,
    });
  }, [
    formOpen,
    editing,
    activePartyType,
    partyCode,
    companyName,
    salesExecutive,
    contactPerson,
    isCustomerOrLead,
    designation,
    mobile,
    whatsapp,
    email,
    gstin,
    pan,
    creditDays,
    registrationType,
    currency,
    distanceKm,
    country,
    state,
    city,
    pincode,
    address,
    active,
    parties,
  ]);

  useDraftAutoSave({
    open: formOpen,
    draftKey: partyDraftKey,
    sessionKey: partyDraftKey,
    snapshot: partyDraftSnapshot,
    baselineRef: partyBaselineRef,
  });

  const openPartyForm = (p: PartyRecord | null) => {
    setEditing(p);
    const clean = buildCleanPartySnapshot(p);
    const key = `party_form:${p?.id || activePartyType}`;
    partyBaselineRef.current = JSON.stringify(clean);
    const saved = loadLocalDraft<typeof clean>(key);
    if (saved) {
      applyPartySnapshot({ ...clean, ...saved.data });
      setDraftRestoredAt(saved.updatedAt);
    } else {
      applyPartySnapshot(clean);
      setDraftRestoredAt(null);
    }
    setVerifyRes(null);
    setGstOnlineRes(null);
    setPartyError(null);
    setFormOpen(true);
  };

  const handleSaveParty = async () => {
    if (savingParty) return;
    if (editing ? !canEditAccount : !canAddAccount) {
      notify('You do not have Account Master permission for this action.', 'error');
      return;
    }
    const validation = livePartyValidation ?? validateAndNormalizeParty({
      raw: {
        partyType: editing?.partyType || activePartyType,
        partyCode,
        companyName,
        salesExecutive: salesExecutive === 'None' ? '' : salesExecutive,
        contactPerson,
        designation: isCustomerOrLead ? designation : '',
        mobile,
        whatsapp,
        email,
        gstin,
        pan,
        creditDays: Number(creditDays) || 0,
        registrationType,
        currency: (currency || 'INR').trim() || 'INR',
        distanceKm: isCustomerOrLead ? Number(distanceKm) || 0 : 0,
        country,
        state,
        city,
        pincode,
        address,
        extraContacts: editing?.extraContacts || '',
        gstDetails: editing?.gstDetails || '',
        vendorProcesses: editing?.vendorProcesses || '',
        ledgerGroup: editing?.ledgerGroup || defaultLedgerGroupForPartyType(editing?.partyType || activePartyType),
        tdsApplicable: editing?.tdsApplicable ?? false,
        tdsPercent: editing?.tdsPercent ?? 0,
        tcsApplicable: editing?.tcsApplicable ?? false,
        tcsPercent: editing?.tcsPercent ?? 0,
        active,
      },
      editingId: editing?.id || null,
      existingParties: parties,
      creditDaysText: creditDays,
      distanceKmText: distanceKm,
    });
    if (!validation.isValid) {
      const msg = validation.hardErrors.join(' ');
      setPartyError(msg);
      notify(validation.hardErrors[0], 'error');
      return;
    }
    setPartyError(null);
    setSavingParty(true);
    try {
      const payload = validation.normalized;
      await saveRecord(FIRESTORE_COLLECTIONS.PARTIES, editing?.id || null, payload, 'Account Master', `${payload.partyType}: ${payload.companyName}`);
      clearLocalDraft(partyDraftKey);
      setDraftRestoredAt(null);
      setFormOpen(false);
    } catch (err) {
      setPartyError(err instanceof Error ? err.message : 'Failed to save account.');
    } finally {
      setSavingParty(false);
    }
  };

  const handleTogglePartyActive = async (row: PartyRecord) => {
    if (!canEditAccount) {
      notify('Account Master modify permission required.', 'error');
      return;
    }
    const { id, memberUids: _m, createdBy: _c, ...rest } = row;
    const nextActive = row.active === false;
    await saveRecord(
      FIRESTORE_COLLECTIONS.PARTIES,
      id,
      { ...rest, active: nextActive },
      'Account Master',
      `Marked ${row.companyName} ${nextActive ? 'Active' : 'Inactive'}`
    );
  };

  const convertLead = async (lead: PartyRecord) => {
    if (!canEditAccount) {
      notify('Account Master modify permission required.', 'error');
      return;
    }
    const check = validateLeadConversion(lead, parties);
    if (!check.isValid) {
      notify(check.hardErrors[0], 'error');
      setConfirmLead(null);
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.PARTIES,
      lead.id,
      check.normalized,
      'Account Master',
      `Converted Lead -> Customer: ${lead.companyName}`
    );
    setConfirmLead(null);
    setCustomerSubTab('CUSTOMER');
  };

  const formatPartyBadgeName = (r: PartyRecord) => {
    const flags: string[] = [];
    if (r.active === false) flags.push('INACTIVE');
    if (r.tdsApplicable) flags.push('TDS');
    if (r.tcsApplicable) flags.push('TCS');
    const cCount = parseExtraContacts(r.extraContacts).length;
    const bCount = parseGstBranches(r.gstDetails).length;
    if (cCount > 0) flags.push(`+${cCount}c`);
    if (bCount > 0) flags.push(`+${bCount}b`);
    return flags.length ? `${r.companyName} [${flags.join(' · ')}]` : r.companyName;
  };

  const columns = useMemo<ColumnDef<PartyRecord>[]>(() => {
    if (activePartyType === 'CUSTOMER' || activePartyType === 'LEAD') {
      return [
        { key: 'companyName', label: 'Company Name', accessor: formatPartyBadgeName },
        { key: 'contactPerson', label: 'Contact Person', accessor: (r) => r.contactPerson || '-' },
        { key: 'mobile', label: 'Contact No.', mono: true, accessor: (r) => r.mobile || '-' },
        { key: 'gstin', label: 'GSTIN', mono: true, accessor: (r) => r.gstin || '-' },
        { key: 'partyCode', label: 'Party Code', mono: true, accessor: (r) => r.partyCode || '-' },
        { key: 'currency', label: 'Currency', mono: true, accessor: (r) => r.currency || 'INR' },
      ];
    }
    if (activePartyType === 'SUPPLIER') {
      return [
        { key: 'companyName', label: 'Company Name', accessor: formatPartyBadgeName },
        { key: 'contactPerson', label: 'Contact Person', accessor: (r) => r.contactPerson || '-' },
        { key: 'mobile', label: 'Contact No.', mono: true, accessor: (r) => r.mobile || '-' },
        { key: 'gstin', label: 'GSTIN', mono: true, accessor: (r) => r.gstin || '-' },
        { key: 'partyCode', label: 'Party Code', mono: true, accessor: (r) => r.partyCode || '-' },
      ];
    }
    return [
      { key: 'companyName', label: 'Company Name', accessor: formatPartyBadgeName },
      { key: 'contactPerson', label: 'Contact Person', accessor: (r) => r.contactPerson || '-' },
      { key: 'mobile', label: 'Contact No.', mono: true, accessor: (r) => r.mobile || '-' },
      { key: 'gstin', label: 'GSTIN', mono: true, accessor: (r) => r.gstin || '-' },
      { key: 'address', label: 'Party Address', accessor: (r) => r.address || [r.city, r.state].filter(Boolean).join(', ') || '-' },
      { key: 'partyCode', label: 'Party Code', mono: true, accessor: (r) => r.partyCode || '-' },
    ];
  }, [activePartyType]);

  const counts = {
    CUSTOMER: parties.filter((p) => p.partyType === 'CUSTOMER').length,
    LEAD: parties.filter((p) => p.partyType === 'LEAD').length,
    SUPPLIER: parties.filter((p) => p.partyType === 'SUPPLIER').length,
    VENDOR: parties.filter((p) => p.partyType === 'VENDOR').length,
  };

  return (
    <div className="space-y-4">
      {/* Primary Tabs + GVPL 26-Account Catalog Loader */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-1.5">
          {(
            [
              ['CUSTOMER', `Customer (${counts.CUSTOMER + counts.LEAD})`],
              ['SUPPLIER', `Supplier (${counts.SUPPLIER})`],
              ['VENDOR', `Vendor (${counts.VENDOR})`],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => setPrimaryTab(id)}
              className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border transition ${
                primaryTab === id
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {isAdmin && showSampleAndDefaultLoaders && missingDefaultAccounts > 0 && activePartyType !== 'LEAD' && (
          <button
            type="button"
            onClick={() => void seedAccountDefaults()}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] hover:opacity-90"
          >
            <Sparkles className="w-3.5 h-3.5" />
            Load {missingDefaultAccounts} Missing GVPL Accounts
          </button>
        )}
      </div>

      {/* Customer | New Lead Sub-Tabs + Status Filter Pills */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        {primaryTab === 'CUSTOMER' ? (
          <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden bg-[var(--gvpl-card)]">
            <button
              type="button"
              onClick={() => setCustomerSubTab('CUSTOMER')}
              className={`px-4 py-1.5 text-xs font-semibold ${
                customerSubTab === 'CUSTOMER' ? 'bg-cyan-600 text-white' : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
              }`}
            >
              Customer ({counts.CUSTOMER})
            </button>
            <button
              type="button"
              onClick={() => setCustomerSubTab('LEAD')}
              className={`px-4 py-1.5 text-xs font-semibold border-l border-[var(--gvpl-border)] ${
                customerSubTab === 'LEAD' ? 'bg-cyan-600 text-white' : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
              }`}
            >
              New Lead ({counts.LEAD})
            </button>
          </div>
        ) : (
          <div />
        )}

        <div className="inline-flex rounded-md border border-[var(--gvpl-border)] overflow-hidden bg-[var(--gvpl-card)]">
          {(
            [
              ['ALL', `All (${statusCounts.all})`],
              ['ACTIVE', `Active (${statusCounts.active})`],
              ['INACTIVE', `Inactive (${statusCounts.inactive})`],
            ] as const
          ).map(([key, label], idx) => (
            <button
              key={key}
              type="button"
              onClick={() => setStatusFilter(key)}
              className={`px-3 py-1.5 text-xs font-semibold ${idx > 0 ? 'border-l border-[var(--gvpl-border)]' : ''} ${
                statusFilter === key
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <DataGrid
        rows={filteredRows}
        columns={columns}
        windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.PARTIES]}
        onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.PARTIES)}
        onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.PARTIES, q)}
        addLabel={
          canAddAccount
            ? activePartyType === 'LEAD'
              ? 'Add Lead'
              : activePartyType === 'CUSTOMER'
              ? 'Add Customer'
              : activePartyType === 'SUPPLIER'
              ? 'Add Supplier'
              : 'Add Vendor'
            : undefined
        }
        onAdd={canAddAccount ? () => openPartyForm(null) : undefined}
        onExport={(rows) =>
          exportToCsv(
            `GVPL_${activePartyType}.csv`,
            ['Status', 'Company Name', 'Party Code', 'Contact Person', 'Mobile', 'Email', 'GSTIN', 'PAN', 'Registration', 'Credit Days', 'Ledger Group', 'TDS %', 'TCS %', 'City', 'State', 'Currency'],
            rows.map((r) => [
              r.active === false ? 'Inactive' : 'Active',
              r.companyName,
              r.partyCode,
              r.contactPerson,
              r.mobile,
              r.email,
              r.gstin,
              r.pan,
              normalizeRegistrationType(r.registrationType),
              String(r.creditDays ?? 0),
              r.ledgerGroup || defaultLedgerGroupForPartyType(r.partyType),
              r.tdsApplicable ? String(r.tdsPercent ?? 0) : '0',
              r.tcsApplicable ? String(r.tcsPercent ?? 0) : '0',
              r.city,
              r.state,
              r.currency,
            ])
          )
        }
        renderActions={(row) => (
          <AdaptiveRowActions
            actions={[
              {
                id: 'contacts',
                label: 'Contact Details',
                icon: <Users className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 dark:text-cyan-300 hover:bg-cyan-500/25',
                onClick: () => {
                  setSubError(null);
                  setSubWarning(null);
                  setContactsParty(row);
                  setContactItems(parseExtraContacts(row.extraContacts));
                },
              },
              {
                id: 'gst-details',
                label: 'GST & Delivery Details',
                icon: <Receipt className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-slate-500/15 text-slate-700 dark:text-slate-300 hover:bg-slate-500/25',
                onClick: () => {
                  setSubError(null);
                  setSubWarning(null);
                  setGstParty(row);
                  setGstBranches(parseGstBranches(row.gstDetails));
                },
              },
              {
                id: 'party-settings',
                label: 'Party Settings (Unit Ledger Group, TDS & TCS)',
                icon: <Settings className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 dark:text-indigo-300 hover:bg-indigo-500/25',
                onClick: () => {
                  setSubError(null);
                  setSubWarning(null);
                  const resolved = resolvePartyTaxDefaults(row);
                  setPsLedgerGroup(resolved.ledgerGroup);
                  setPsTdsApplicable(resolved.tdsApplicable);
                  setPsTdsPercent(String(resolved.tdsPercent));
                  setPsTcsApplicable(resolved.tcsApplicable);
                  setPsTcsPercent(String(resolved.tcsPercent));
                  setSettingsParty(row);
                },
              },
              {
                id: 'vendor-processes',
                label: 'Vendor Jobwork Processes',
                icon: <Cog className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-300 hover:bg-emerald-500/25',
                hidden: row.partyType !== 'VENDOR',
                onClick: () => {
                  setSubError(null);
                  setSubWarning(null);
                  setProcParty(row);
                  setProcItems(parseVendorProcesses(row.vendorProcesses));
                },
              },
              {
                id: 'convert-lead',
                label: 'Convert Lead to Customer',
                icon: <ArrowRightLeft className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-300 hover:bg-emerald-500/25',
                hidden: !(row.partyType === 'LEAD' && canEditAccount),
                onClick: () => setConfirmLead(row),
              },
              {
                id: 'toggle-active',
                label: row.active === false ? 'Reactivate Account' : 'Mark Account Inactive',
                icon: row.active === false ? <CheckCircle2 className="w-3.5 h-3.5" /> : <Ban className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: `p-1.5 rounded-full ${
                  row.active === false
                    ? 'bg-emerald-500/15 text-emerald-600 dark:text-emerald-300 hover:bg-emerald-500/25'
                    : 'bg-slate-500/15 text-slate-600 dark:text-slate-300 hover:bg-slate-500/25'
                }`,
                hidden: !canEditAccount,
                onClick: () => void handleTogglePartyActive(row),
              },
              {
                id: 'edit-party',
                label: 'Edit Account',
                icon: <Edit2 className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 dark:text-amber-300 hover:bg-amber-500/25',
                hidden: !canEditAccount,
                onClick: () => openPartyForm(row),
              },
              {
                id: 'del-party',
                label: 'Delete Account',
                icon: <Trash2 className="w-3.5 h-3.5" />,
                group: 'delete',
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300 hover:bg-rose-500/25',
                hidden: !canDeleteAccount,
                onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.PARTIES, row.id, 'Account Master', row.companyName),
              },
            ]}
          />
        )}
      />

      {/* Tailored Add / Update Party Modal */}
      <Modal
        open={formOpen}
        onClose={() => !savingParty && setFormOpen(false)}
        title={`${editing ? 'Update' : 'Add'} ${
          activePartyType === 'LEAD'
            ? 'Lead'
            : activePartyType === 'CUSTOMER'
            ? 'Customer'
            : activePartyType === 'SUPPLIER'
            ? 'Supplier'
            : 'Vendor'
        }`}
        maxWidthClass="max-w-3xl"
        footer={
          <>
            <button type="button" disabled={savingParty} onClick={() => setFormOpen(false)} className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)] disabled:opacity-50">
              Cancel
            </button>
            <SaveActionButton saving={savingParty} onClick={() => void handleSaveParty()} />
          </>
        }
      >
        <InlineFormError message={partyError} />
        {!partyError && livePartyValidation && livePartyValidation.softWarnings.length > 0 && (
          <div className="px-3 py-2 rounded-md border border-amber-300 bg-amber-50 text-amber-800 dark:bg-amber-950/50 dark:border-amber-800 dark:text-amber-200 text-xs">
            <span className="font-semibold">Recommended fields / checks ({livePartyValidation.softWarnings.length}): </span>
            {livePartyValidation.softWarnings.join(' • ')}
          </div>
        )}
        <DraftRestoredBanner
          restoredAt={draftRestoredAt}
          onDiscard={() => {
            clearLocalDraft(partyDraftKey);
            const clean = buildCleanPartySnapshot(editing);
            partyBaselineRef.current = JSON.stringify(clean);
            applyPartySnapshot(clean);
            setDraftRestoredAt(null);
          }}
        />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div className="sm:col-span-2">
            <Field label="Company Name *" value={companyName} onChange={setCompanyName} placeholder="Company Name" />
          </div>
          <Field label="Party Code" value={partyCode} onChange={(v) => setPartyCode(v.toUpperCase())} placeholder="e.g. NBTL" mono />
          <SearchableSelect
            label="Sales Executive"
            value={salesExecutive}
            options={salesExecOptions.map((s) => ({ value: s, label: s }))}
            onChange={setSalesExecutive}
            placeholder="Select executive..."
            allowCustom
            addNewLabel="+ Add Employee in User Master"
            onAddNew={() => {
              setFormOpen(false);
              navigateToMasterCreator('Account Master', 'USER_MASTER', 'USER_MASTER');
            }}
          />
          <Field label="Contact Person" value={contactPerson} onChange={setContactPerson} />
          {isCustomerOrLead && <Field label="Designation" value={designation} onChange={setDesignation} />}
          <Field label="Mobile No." value={mobile} onChange={setMobile} mono />
          <Field label="Whatsapp No." value={whatsapp} onChange={setWhatsapp} mono />
          <Field label="Party Email" value={email} onChange={setEmail} type="email" />
          <Field label="Credit Days" value={creditDays} onChange={setCreditDays} type="number" />
          <SelectField label="Registration Type" value={registrationType} options={REGISTRATION_TYPES} onChange={setRegistrationType} />
          <SearchableSelect
            label="Currency"
            value={currency}
            options={currencyOptions.map((c) => ({ value: c, label: c }))}
            onChange={setCurrency}
            placeholder="Select currency..."
            allowCustom
            addNewLabel="+ Add Currency in Configuration"
            onAddNew={() => {
              setFormOpen(false);
              navigateToMasterCreator('Account Master', 'CONFIGURATION');
            }}
          />
        </div>

        {/* Party GSTIN + Auto Online Fetch Row */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end pt-2 border-t border-[var(--gvpl-border)]">
          <div className="sm:col-span-2 flex gap-2 items-end">
            <div className="flex-1">
              <Field
                label={gstRequired ? 'Party GSTIN * (Auto-Fetch on 15 chars)' : 'Party GSTIN (Optional / Auto-Fetch)'}
                value={gstin}
                onChange={(v) => {
                  const next = v.toUpperCase().replace(/\s+/g, '').slice(0, 15);
                  setGstin(next);
                  setVerifyRes(null);
                  if (next.length < 15) setGstOnlineRes(null);
                  if (next.length === 15 && !gstFetching) {
                    void runOnlineGstLookup(next);
                  }
                }}
                placeholder="24AAKCG2599R1ZP"
                mono
              />
            </div>
            <button
              type="button"
              disabled={gstFetching}
              onClick={() => void runOnlineGstLookup(gstin)}
              className="px-4 py-2 text-xs font-bold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent-soft)] disabled:opacity-50 whitespace-nowrap"
            >
              {gstFetching ? 'Fetching...' : 'Fetch GST Details'}
            </button>
          </div>
          <Field label="Party PAN" value={pan} onChange={(v) => setPan(v.toUpperCase().slice(0, 10))} mono />
          {isCustomerOrLead && <Field label="Distance (Km)" value={distanceKm} onChange={setDistanceKm} type="number" />}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-[var(--gvpl-text-sec)]">
          <span>Auto-fills Legal/Trade Name, Address, City, Pin Code, State, PAN &amp; Tax Regime (CGST+SGST vs IGST).</span>
          <button
            type="button"
            onClick={() => setShowGstKeyBox((v) => !v)}
            className="text-[var(--gvpl-accent)] font-semibold hover:underline"
          >
            {showGstKeyBox ? 'Hide GST API Key' : 'Configure Optional GST API Key'}
          </button>
        </div>

        {showGstKeyBox && (
          <div className="flex flex-wrap items-end gap-2 p-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="flex-1 min-w-[200px]">
              <Field
                label="GSTINCheck API Key (Optional)"
                value={gstApiKeyDraft}
                onChange={setGstApiKeyDraft}
                placeholder="Paste your GST API key for guaranteed live address auto-fill"
                mono
              />
            </div>
            <button
              type="button"
              onClick={() => {
                saveGstApiKey(gstApiKeyDraft);
                setShowGstKeyBox(false);
                notify('GST Lookup API key saved locally.', 'success');
                if (gstin.length === 15) void runOnlineGstLookup(gstin);
              }}
              className="px-3.5 py-2 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white"
            >
              Save Key
            </button>
          </div>
        )}

        {(gstOnlineRes || verifyRes) && (
          <div
            className={`px-3 py-2 rounded-md border text-xs space-y-1 ${
              (gstOnlineRes ? gstOnlineRes.valid : verifyRes?.valid)
                ? 'bg-emerald-50 border-emerald-200 text-emerald-700 dark:bg-emerald-950/60 dark:border-emerald-800 dark:text-emerald-300'
                : 'bg-rose-50 border-rose-200 text-rose-700 dark:bg-rose-950/60 dark:border-rose-800 dark:text-rose-300'
            }`}
          >
            <div className="font-medium">{gstOnlineRes ? gstOnlineRes.message : verifyRes?.message}</div>
            {gstOnlineRes?.valid && (gstOnlineRes.entityType || gstOnlineRes.taxRegime) && (
              <div className="text-[11px] opacity-90">
                {[gstOnlineRes.entityType, gstOnlineRes.taxRegime, gstOnlineRes.gstStatus ? `Status: ${gstOnlineRes.gstStatus}` : '']
                  .filter(Boolean)
                  .join(' | ')}
              </div>
            )}
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-4 gap-3 pt-2 border-t border-[var(--gvpl-border)]">
          <SearchableSelect
            label="Country *"
            value={country}
            options={COUNTRIES.map((c) => ({ value: c, label: c }))}
            onChange={setCountry}
            placeholder="Search country..."
            allowCustom
          />
          <SearchableSelect
            label="State *"
            value={state}
            options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
            onChange={setState}
            placeholder="Search state..."
            allowCustom
          />
          <Field label="City" value={city} onChange={setCity} />
          <Field label="Pincode" value={pincode} onChange={setPincode} mono />
        </div>
        <TextAreaField label="Address" value={address} onChange={setAddress} rows={2} />
        <div className="flex items-center justify-between gap-3 pt-2 border-t border-[var(--gvpl-border)]">
          <div>
            <div className="text-xs font-semibold text-[var(--gvpl-text)]">Account Status</div>
            <div className="text-[11px] text-[var(--gvpl-text-sec)]">
              Inactive accounts are hidden from new entries while preserving transaction history.
            </div>
          </div>
          <button
            type="button"
            onClick={() => setActive((v) => !v)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${
              active
                ? 'border-emerald-300 bg-emerald-50 text-emerald-700 dark:bg-emerald-950/60 dark:border-emerald-800 dark:text-emerald-300'
                : 'border-amber-300 bg-amber-50 text-amber-700 dark:bg-amber-950/60 dark:border-amber-800 dark:text-amber-300'
            }`}
          >
            {active ? 'Active' : 'Inactive'}
          </button>
        </div>
      </Modal>

      {/* Contacts Modal */}
      <Modal
        open={Boolean(contactsParty)}
        onClose={() => !savingSub && setContactsParty(null)}
        title={`Contact Details — ${contactsParty?.companyName || ''}`}
        footer={
          <>
            <button type="button" disabled={savingSub} onClick={() => setContactsParty(null)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Close
            </button>
            {canEditAccount && contactsParty && (
              <SaveActionButton
                saving={savingSub}
                label="Save Contacts"
                onClick={async () => {
                  setSubError(null);
                  setSavingSub(true);
                  try {
                    const { id, memberUids: _m, createdBy: _c, ...rest } = contactsParty;
                    await saveRecord(FIRESTORE_COLLECTIONS.PARTIES, id, { ...rest, extraContacts: serializeExtraContacts(contactItems) }, 'Account Master', `Contacts: ${contactsParty.companyName}`);
                    setContactsParty(null);
                  } catch (err) {
                    setSubError(err instanceof Error ? err.message : 'Failed to save contacts.');
                  } finally {
                    setSavingSub(false);
                  }
                }}
              />
            )}
          </>
        }
      >
        <InlineFormError message={subError} />
        {contactsParty && (
          <div className="space-y-3 text-xs">
            <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
              <div>
                <div className="font-bold text-[var(--gvpl-text)]">{contactsParty.contactPerson || 'Primary Contact'}</div>
                <div className="text-[var(--gvpl-text-sec)] font-mono">
                  {contactsParty.mobile || '-'} {contactsParty.email ? `• ${contactsParty.email}` : ''}
                </div>
              </div>
              <div className="flex gap-2">
                {contactsParty.mobile && (
                  <a
                    href={`tel:${contactsParty.mobile}`}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                  >
                    <Phone className="w-3 h-3" /> Call
                  </a>
                )}
                {contactsParty.email && (
                  <a
                    href={`mailto:${contactsParty.email}`}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                  >
                    <Mail className="w-3 h-3" /> Email
                  </a>
                )}
              </div>
            </div>

            {contactItems.map((c, idx) => (
              <div key={idx} className="flex items-center justify-between p-2.5 rounded border border-[var(--gvpl-border)]">
                <div>
                  <div className="font-semibold text-[var(--gvpl-text)]">
                    {c.name} {c.designation ? `— ${c.designation}` : ''}
                  </div>
                  <div className="text-[var(--gvpl-text-sec)] font-mono">
                    {[c.mobile, c.email].filter(Boolean).join(' | ')}
                  </div>
                </div>
                {canEditAccount && (
                  <button type="button" onClick={() => setContactItems((prev) => prev.filter((_, i) => i !== idx))} className="text-rose-500 p-1">
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            ))}

            {canEditAccount && (
              <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-2">
                <div className="grid grid-cols-2 gap-2">
                  <Field label="Name *" value={newContact.name} onChange={(v) => { setNewContact({ ...newContact, name: v }); setSubError(null); }} />
                  <Field label="Designation" value={newContact.designation} onChange={(v) => setNewContact({ ...newContact, designation: v })} />
                  <Field label="Mobile" value={newContact.mobile} onChange={(v) => { setNewContact({ ...newContact, mobile: v }); setSubError(null); }} mono />
                  <Field label="Email" value={newContact.email} onChange={(v) => { setNewContact({ ...newContact, email: v }); setSubError(null); }} />
                </div>
                <button
                  type="button"
                  onClick={() => {
                    const candidate: PartyContactItem = {
                      name: newContact.name.trim(),
                      designation: newContact.designation.trim(),
                      mobile: newContact.mobile.trim(),
                      email: newContact.email.trim(),
                    };
                    const check = validateContactToAdd(candidate, contactItems);
                    if (!check.isValid) {
                      setSubError(check.hardErrors[0]);
                      return;
                    }
                    setSubError(null);
                    setContactItems((prev) => [...prev, candidate]);
                    setNewContact({ name: '', designation: '', mobile: '', email: '' });
                  }}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] font-semibold"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Contact Person
                </button>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* GST & Delivery Details Modal */}
      <Modal
        open={Boolean(gstParty)}
        onClose={() => !savingSub && setGstParty(null)}
        title={`GST & Delivery Details — ${gstParty?.companyName || ''}`}
        footer={
          <>
            <button type="button" disabled={savingSub} onClick={() => setGstParty(null)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Close
            </button>
            {canEditAccount && gstParty && (
              <SaveActionButton
                saving={savingSub}
                label="Save GST Details"
                onClick={async () => {
                  setSubError(null);
                  setSavingSub(true);
                  try {
                    const { id, memberUids: _m, createdBy: _c, ...rest } = gstParty;
                    await saveRecord(FIRESTORE_COLLECTIONS.PARTIES, id, { ...rest, gstDetails: serializeGstBranches(gstBranches) }, 'Account Master', `GST Branches: ${gstParty.companyName}`);
                    setGstParty(null);
                  } catch (err) {
                    setSubError(err instanceof Error ? err.message : 'Failed to save GST details.');
                  } finally {
                    setSavingSub(false);
                  }
                }}
              />
            )}
          </>
        }
      >
        <InlineFormError message={subError} />
        {!subError && subWarning && (
          <div className="px-3 py-2 rounded-md border border-amber-300 bg-amber-50 text-amber-800 dark:bg-amber-950/50 dark:border-amber-800 dark:text-amber-200 text-xs">
            {subWarning}
          </div>
        )}
        {gstParty && (
          <div className="space-y-3 text-xs">
            <div className="p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] grid grid-cols-2 gap-2">
              <div><span className="text-[var(--gvpl-text-meta)]">Primary GSTIN:</span> <span className="font-mono font-bold">{gstParty.gstin || '-'}</span></div>
              <div><span className="text-[var(--gvpl-text-meta)]">PAN:</span> <span className="font-mono font-bold">{gstParty.pan || '-'}</span></div>
              <div><span className="text-[var(--gvpl-text-meta)]">Registration:</span> {normalizeRegistrationType(gstParty.registrationType)}</div>
              <div><span className="text-[var(--gvpl-text-meta)]">Billing City:</span> {[gstParty.city, gstParty.state].filter(Boolean).join(', ')}</div>
            </div>

            {gstBranches.map((br, idx) => (
              <div key={idx} className="flex items-center justify-between p-2.5 rounded border border-[var(--gvpl-border)]">
                <div>
                  <div className="font-mono font-bold text-[var(--gvpl-accent)]">{br.gstin || `Branch #${idx + 1}`}</div>
                  <div className="text-[var(--gvpl-text-sec)]">{[br.city, br.state, br.pincode].filter(Boolean).join(', ')}</div>
                  {br.deliveryAddress && <div className="text-[var(--gvpl-text)]">{br.deliveryAddress}</div>}
                </div>
                {canEditAccount && (
                  <button type="button" onClick={() => setGstBranches((prev) => prev.filter((_, i) => i !== idx))} className="text-rose-500 p-1">
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            ))}

            {canEditAccount && (
              <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-2">
                <div className="grid grid-cols-2 gap-2">
                  <Field
                    label="Branch GSTIN"
                    value={newBranch.gstin}
                    onChange={(v) => { setNewBranch({ ...newBranch, gstin: v.toUpperCase().replace(/\s+/g, '').slice(0, 15) }); setSubError(null); setSubWarning(null); }}
                    mono
                  />
                  <SearchableSelect
                    label="State"
                    value={newBranch.state}
                    options={INDIAN_STATES.map((s) => ({ value: s, label: s }))}
                    onChange={(v) => setNewBranch({ ...newBranch, state: v })}
                    placeholder="Search state..."
                  />
                  <Field label="City" value={newBranch.city} onChange={(v) => setNewBranch({ ...newBranch, city: v })} />
                  <Field label="Pincode" value={newBranch.pincode} onChange={(v) => { setNewBranch({ ...newBranch, pincode: v }); setSubError(null); }} mono />
                </div>
                <Field label="Delivery Address" value={newBranch.deliveryAddress} onChange={(v) => { setNewBranch({ ...newBranch, deliveryAddress: v }); setSubError(null); }} />
                <button
                  type="button"
                  onClick={() => {
                    const candidate: PartyGstBranchItem = {
                      gstin: newBranch.gstin.trim().toUpperCase().replace(/\s+/g, ''),
                      state: newBranch.state,
                      city: newBranch.city.trim(),
                      pincode: newBranch.pincode.trim(),
                      deliveryAddress: newBranch.deliveryAddress.trim(),
                    };
                    const check = validateGstBranchToAdd(candidate, gstBranches, gstParty.gstin);
                    if (!check.isValid) {
                      setSubError(check.hardErrors[0]);
                      setSubWarning(null);
                      return;
                    }
                    setSubError(null);
                    setSubWarning(check.softWarnings[0] || null);
                    setGstBranches((prev) => [...prev, candidate]);
                    setNewBranch({ gstin: '', state: gstParty.state || 'Gujarat', city: '', pincode: '', deliveryAddress: '' });
                  }}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] font-semibold"
                >
                  <Plus className="w-3.5 h-3.5" /> Add Branch GSTIN
                </button>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Vendor Processes Modal */}
      <Modal
        open={Boolean(procParty)}
        onClose={() => !savingSub && setProcParty(null)}
        title={`Vendor Jobwork Processes — ${procParty?.companyName || ''}`}
        footer={
          <>
            <button type="button" disabled={savingSub} onClick={() => setProcParty(null)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Close
            </button>
            {canEditAccount && procParty && (
              <SaveActionButton
                saving={savingSub}
                label="Save Processes"
                onClick={async () => {
                  setSubError(null);
                  setSavingSub(true);
                  try {
                    const { id, memberUids: _m, createdBy: _c, ...rest } = procParty;
                    await saveRecord(FIRESTORE_COLLECTIONS.PARTIES, id, { ...rest, vendorProcesses: serializeVendorProcesses(procItems) }, 'Account Master', `Processes: ${procParty.companyName}`);
                    setProcParty(null);
                  } catch (err) {
                    setSubError(err instanceof Error ? err.message : 'Failed to save vendor processes.');
                  } finally {
                    setSavingSub(false);
                  }
                }}
              />
            )}
          </>
        }
      >
        <InlineFormError message={subError} />
        <div className="space-y-3 text-xs">
          {procItems.map((pr, idx) => (
            <div key={idx} className="flex items-center justify-between p-2.5 rounded border border-[var(--gvpl-border)]">
              <div>
                <div className="font-semibold text-[var(--gvpl-text)]">{pr.processName}</div>
                <div className="text-[var(--gvpl-text-sec)]">
                  {pr.ratePerUnit ? `INR ${pr.ratePerUnit} / ${pr.unit}` : pr.unit} {pr.remark ? `• ${pr.remark}` : ''}
                </div>
              </div>
              {canEditAccount && (
                <button type="button" onClick={() => setProcItems((prev) => prev.filter((_, i) => i !== idx))} className="text-rose-500 p-1">
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          ))}
          {canEditAccount && (
            <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-2">
              <div className="grid grid-cols-3 gap-2">
                <SearchableSelect
                  label="Process Stage"
                  value={newProc.processName}
                  options={processStageOptions.map((s) => ({ value: s, label: s }))}
                  onChange={(v) => { setNewProc({ ...newProc, processName: v }); setSubError(null); }}
                  placeholder="Search stage..."
                  allowCustom
                  addNewLabel="+ Add Process Stage"
                  onAddNew={() => {
                    setProcParty(null);
                    navigateToMasterCreator('Account Master Vendor Process', 'PRODUCTION', 'PROCESS_MASTER');
                  }}
                />
                <Field label="Rate (INR)" value={newProc.ratePerUnit} onChange={(v) => { setNewProc({ ...newProc, ratePerUnit: v }); setSubError(null); }} type="number" />
                <SelectField label="Unit" value={newProc.unit} options={['NOS', 'KG', 'SET', 'LOT', 'HR']} onChange={(v) => setNewProc({ ...newProc, unit: v })} />
              </div>
              <Field label="Remark / Specification" value={newProc.remark} onChange={(v) => setNewProc({ ...newProc, remark: v })} />
              <button
                type="button"
                onClick={() => {
                  const candidate: VendorProcessRateItem = {
                    processName: newProc.processName.trim(),
                    ratePerUnit: newProc.ratePerUnit.trim(),
                    unit: newProc.unit,
                    remark: newProc.remark.trim(),
                  };
                  const check = validateVendorProcessToAdd(candidate, procItems);
                  if (!check.isValid) {
                    setSubError(check.hardErrors[0]);
                    return;
                  }
                  setSubError(null);
                  setProcItems((prev) => [...prev, candidate]);
                  setNewProc({ ...newProc, ratePerUnit: '', remark: '' });
                }}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-emerald-600 text-emerald-700 dark:text-emerald-300 font-semibold"
              >
                <Building2 className="w-3.5 h-3.5" /> Assign Process
              </button>
            </div>
          )}
        </div>
      </Modal>

      {/* Party Settings Modal (Ledger Group, TDS, TCS) */}
      <Modal
        open={Boolean(settingsParty)}
        onClose={() => !savingSub && setSettingsParty(null)}
        title={`Party Settings — ${settingsParty?.companyName || ''}`}
        subtitle="Configure default Unit Ledger Group, TDS & TCS auto-applied in Purchase Orders and Finance Vouchers"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button type="button" disabled={savingSub} onClick={() => setSettingsParty(null)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Cancel
            </button>
            {canEditAccount && settingsParty && (
              <SaveActionButton
                saving={savingSub}
                label="Save Settings"
                onClick={async () => {
                  const check = validatePartySettings({
                    ledgerGroup: psLedgerGroup,
                    tdsApplicable: psTdsApplicable,
                    tdsPercentText: psTdsPercent,
                    tcsApplicable: psTcsApplicable,
                    tcsPercentText: psTcsPercent,
                  });
                  if (!check.isValid) {
                    setSubError(check.hardErrors[0]);
                    return;
                  }
                  setSubError(null);
                  setSavingSub(true);
                  try {
                    const { id, memberUids: _m, createdBy: _c, ...rest } = settingsParty;
                    await saveRecord(
                      FIRESTORE_COLLECTIONS.PARTIES,
                      id,
                      {
                        ...rest,
                        ledgerGroup: psLedgerGroup.trim() || defaultLedgerGroupForPartyType(settingsParty.partyType),
                        tdsApplicable: psTdsApplicable,
                        tdsPercent: check.tdsPercent,
                        tcsApplicable: psTcsApplicable,
                        tcsPercent: check.tcsPercent,
                      },
                      'Account Master',
                      `Party Settings: ${settingsParty.companyName}`
                    );
                    setSettingsParty(null);
                  } catch (err) {
                    setSubError(err instanceof Error ? err.message : 'Failed to save party settings.');
                  } finally {
                    setSavingSub(false);
                  }
                }}
              />
            )}
          </>
        }
      >
        <InlineFormError message={subError} />
        {settingsParty && (
          <div className="space-y-4 text-xs">
            {!canEditAccount ? (
              <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/50 space-y-2">
                <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                  Read-only view — Account Master modify permission required to edit these settings.
                </div>
                <div><span className="text-[var(--gvpl-text-meta)]">Ledger Group:</span> <span className="font-semibold">{psLedgerGroup}</span></div>
                <div><span className="text-[var(--gvpl-text-meta)]">TDS:</span> <span className="font-semibold">{psTdsApplicable ? `YES (${psTdsPercent}%)` : 'NO'}</span></div>
                <div><span className="text-[var(--gvpl-text-meta)]">TCS:</span> <span className="font-semibold">{psTcsApplicable ? `YES (${psTcsPercent}%)` : 'NO'}</span></div>
              </div>
            ) : (
              <>
                <SearchableSelect
                  label="Ledger Group *"
                  value={psLedgerGroup}
                  options={ledgerGroupOptions.map((g) => ({ value: g, label: g }))}
                  onChange={(v) => { setPsLedgerGroup(v); setSubError(null); }}
                  placeholder="Select Ledger Group..."
                  allowCustom
                />
                <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/50 space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <div>
                      <div className="font-bold text-[var(--gvpl-text)]">TDS Applicable</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">Auto-deducted in Purchase Orders &amp; Purchase Bills</div>
                    </div>
                    <SelectField
                      label="TDS"
                      value={psTdsApplicable ? 'YES' : 'NO'}
                      options={['NO', 'YES']}
                      onChange={(v) => {
                        const yes = v === 'YES';
                        setPsTdsApplicable(yes);
                        setSubError(null);
                        if (!yes) setPsTdsPercent('0');
                      }}
                    />
                  </div>
                  {psTdsApplicable && (
                    <Field
                      label="Default TDS %"
                      value={psTdsPercent}
                      onChange={(v) => { setPsTdsPercent(v); setSubError(null); }}
                      type="number"
                      placeholder="e.g. 0.1 or 1 or 2"
                    />
                  )}
                </div>
                <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/50 space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <div>
                      <div className="font-bold text-[var(--gvpl-text)]">TCS Applicable</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">Auto-added in Sales Invoices &amp; Purchase Orders</div>
                    </div>
                    <SelectField
                      label="TCS"
                      value={psTcsApplicable ? 'YES' : 'NO'}
                      options={['NO', 'YES']}
                      onChange={(v) => {
                        const yes = v === 'YES';
                        setPsTcsApplicable(yes);
                        setSubError(null);
                        if (!yes) setPsTcsPercent('0');
                      }}
                    />
                  </div>
                  {psTcsApplicable && (
                    <Field
                      label="Default TCS %"
                      value={psTcsPercent}
                      onChange={(v) => { setPsTcsPercent(v); setSubError(null); }}
                      type="number"
                      placeholder="e.g. 0.1 or 1"
                    />
                  )}
                </div>
              </>
            )}
          </div>
        )}
      </Modal>

      {/* Convert Lead Confirmation Modal */}
      <Modal
        open={Boolean(confirmLead)}
        onClose={() => setConfirmLead(null)}
        title="Convert Lead to Customer?"
        maxWidthClass="max-w-md"
        footer={
          <>
            <button type="button" onClick={() => setConfirmLead(null)} className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <button
              type="button"
              onClick={() => confirmLead && void convertLead(confirmLead)}
              className="px-4 py-2 text-xs font-semibold rounded-md bg-emerald-600 text-white hover:bg-emerald-700"
            >
              Convert to Customer
            </button>
          </>
        }
      >
        <p className="text-xs text-[var(--gvpl-text-sec)]">
          Convert <span className="font-semibold text-[var(--gvpl-text)]">{confirmLead?.companyName}</span> into an active Customer under <span className="font-semibold">Sundry Debtors</span>? Duplicate customer names are automatically blocked.
        </p>
      </Modal>
    </div>
  );
};
