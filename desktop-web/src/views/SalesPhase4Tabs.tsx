import React, { useEffect, useMemo, useState } from 'react';
import { CheckCircle2, Edit2, PhoneCall, ShieldCheck, Trash2, TrendingUp, Wrench, XCircle } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { exportToCsv } from '../lib/csv';
import { daysUntilDate, fmtInr, todayDisplayDate } from '../lib/phase4Engines';
import {
  buildSalesRbacCapabilities,
  isClosedCrmStatus,
  nextCrmDocNo,
  validateCrmServiceDelete,
  validateCrmServiceSave,
} from '../lib/salesValidation';
import { FIRESTORE_COLLECTIONS, type CrmServiceRecord } from '../types/erp';

interface Props {
  mode: 'CRM_FOLLOWUP' | 'WARRANTY_SERVICE';
  search: string;
  addTrigger: number;
}

export const SalesCrmAndWarrantyTab: React.FC<Props> = ({ mode, search, addTrigger }) => {
  const {
    crmServiceRecords,
    parties,
    salesDocs,
    valveSerials,
    employees,
    items,
    financialYear,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    notify,
  } = useErp();

  const canWrite = canWriteModule('Packing & Dispatch');
  const canModify = canModifyModule('Packing & Dispatch');
  const canDelete = canDeleteModule('Packing & Dispatch');
  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWrite,
        canModifySales: canModify,
        canDeleteSales: canDelete,
      }),
    [isAdmin, canWrite, canModify, canDelete]
  );
  const fyShort = useMemo(() => {
    const clean = (financialYear || '25-26').replace(/^20/, '').replace(/-20/, '-');
    return clean || '25-26';
  }, [financialYear]);
  const [stageFilter, setStageFilter] = useState('ALL');
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<CrmServiceRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [lostPromptRec, setLostPromptRec] = useState<CrmServiceRecord | null>(null);
  const [lostPromptReason, setLostPromptReason] = useState('');
  const [lostPromptErr, setLostPromptErr] = useState<string | null>(null);

  const [customerName, setCustomerName] = useState('');
  const [contactPerson, setContactPerson] = useState('');
  const [phone, setPhone] = useState('');
  const [quotationNo, setQuotationNo] = useState('');
  const [soNo, setSoNo] = useState('');
  const [valveSerialNo, setValveSerialNo] = useState('');
  const [productName, setProductName] = useState('');
  const [stage, setStage] = useState('LEAD');
  const [expectedValue, setExpectedValue] = useState('');
  const [followUpDate, setFollowUpDate] = useState(todayDisplayDate());
  const [lostReason, setLostReason] = useState('');
  const [warrantyStartDate, setWarrantyStartDate] = useState(todayDisplayDate());
  const [warrantyEndDate, setWarrantyEndDate] = useState('');
  const [serviceType, setServiceType] = useState('Warranty Inspection');
  const [assignedTo, setAssignedTo] = useState('');
  const [serviceCost, setServiceCost] = useState('0');
  const [status, setStatus] = useState<CrmServiceRecord['status']>('OPEN');
  const [remark, setRemark] = useState('');

  const openModal = (rec?: CrmServiceRecord) => {
    setErr(null);
    setEditing(rec || null);
    setCustomerName(rec?.customerName || '');
    setContactPerson(rec?.contactPerson || '');
    setPhone(rec?.phone || '');
    setQuotationNo(rec?.quotationNo || '');
    setSoNo(rec?.soNo || '');
    setValveSerialNo(rec?.valveSerialNo || '');
    setProductName(rec?.productName || '');
    setStage(rec?.stage || (mode === 'CRM_FOLLOWUP' ? 'LEAD' : 'UNDER_WARRANTY'));
    setExpectedValue(rec?.expectedValue ? String(rec.expectedValue) : '');
    setFollowUpDate(rec?.followUpDate || todayDisplayDate());
    setLostReason(rec?.lostReason || '');
    setWarrantyStartDate(rec?.warrantyStartDate || todayDisplayDate());
    setWarrantyEndDate(rec?.warrantyEndDate || '');
    setServiceType(rec?.serviceType || 'Warranty Inspection');
    setAssignedTo(rec?.assignedTo || '');
    setServiceCost(rec?.serviceCost ? String(rec.serviceCost) : '0');
    setStatus(rec?.status || (mode === 'CRM_FOLLOWUP' ? 'OPEN' : 'ACTIVE'));
    setRemark(rec?.remark || '');
    setModalOpen(true);
  };

  useEffect(() => {
    if (addTrigger > 0) openModal();
  }, [addTrigger]);

  const modeRecords = useMemo(
    () => crmServiceRecords.filter((r) => r.recordType === mode),
    [crmServiceRecords, mode]
  );

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      modeRecords.filter((r) => {
        if (stageFilter !== 'ALL' && r.stage !== stageFilter && r.status !== stageFilter) return false;
        if (!q) return true;
        return `${r.docNo} ${r.customerName} ${r.productName} ${r.quotationNo} ${r.soNo} ${r.valveSerialNo} ${r.assignedTo}`
          .toLowerCase()
          .includes(q);
      }),
    [modeRecords, stageFilter, q]
  );

  const handleSave = async () => {
    const parsedExpected = expectedValue.trim() === '' ? 0 : Number(expectedValue.trim());
    const parsedCost = serviceCost.trim() === '' ? 0 : Number(serviceCost.trim());
    const docNo = editing?.docNo || nextCrmDocNo(mode, fyShort, crmServiceRecords);
    const candidatePayload = {
      recordType: mode,
      docNo,
      customerName: customerName.trim(),
      contactPerson: contactPerson.trim(),
      phone: phone.trim(),
      quotationNo: quotationNo.trim(),
      soNo: soNo.trim(),
      valveSerialNo: valveSerialNo.trim(),
      productName: productName.trim(),
      stage,
      expectedValue: parsedExpected,
      followUpDate: followUpDate.trim(),
      lastContactDate: todayDisplayDate(),
      lostReason: lostReason.trim(),
      warrantyStartDate: warrantyStartDate.trim(),
      warrantyEndDate: warrantyEndDate.trim(),
      serviceType: serviceType.trim(),
      assignedTo: assignedTo.trim(),
      serviceCost: parsedCost,
      status,
      remark: remark.trim(),
    };
    const validation = validateCrmServiceSave({
      rec: { id: editing?.id || '', ...candidatePayload },
      existingRecords: crmServiceRecords,
      previousRecord: editing,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      setErr(validation.errors.join(' '));
      return;
    }
    setErr(null);
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS,
        editing?.id || null,
        candidatePayload,
        mode === 'CRM_FOLLOWUP' ? 'CRM Lead' : 'Warranty & AMC',
        docNo
      );
      setModalOpen(false);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Save failed');
    } finally {
      setSaving(false);
    }
  };

  const quickStatus = async (rec: CrmServiceRecord, nextStage: string, nextStatus: CrmServiceRecord['status'], lost?: string) => {
    const updated = {
      ...rec,
      stage: nextStage,
      status: nextStatus,
      ...(lost !== undefined ? { lostReason: lost.trim() } : {}),
    };
    const validation = validateCrmServiceSave({
      rec: updated,
      existingRecords: crmServiceRecords,
      previousRecord: rec,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS,
      rec.id,
      updated as unknown as Record<string, unknown>,
      mode === 'CRM_FOLLOWUP' ? 'CRM Lead' : 'Warranty & AMC',
      rec.docNo
    );
  };

  const handleDelete = async (rec: CrmServiceRecord) => {
    const validation = validateCrmServiceDelete({ rec, rbac: salesRbac });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    await deleteRecord(FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS, rec.id, 'CRM / Service', rec.docNo);
  };

  const pipelineVal = modeRecords.filter((r) => r.status === 'OPEN').reduce((s, r) => s + Number(r.expectedValue || 0), 0);
  const wonVal = modeRecords.filter((r) => r.status === 'WON').reduce((s, r) => s + Number(r.expectedValue || 0), 0);
  const serviceCostTotal = modeRecords.reduce((s, r) => s + Number(r.serviceCost || 0), 0);

  const stageChips =
    mode === 'CRM_FOLLOWUP'
      ? ['ALL', 'LEAD', 'QUOTED', 'NEGOTIATION', 'WON', 'LOST']
      : ['ALL', 'UNDER_WARRANTY', 'AMC_ACTIVE', 'SERVICE_OPEN', 'RESOLVED'];

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        {mode === 'CRM_FOLLOWUP' ? (
          <>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><TrendingUp className="w-3.5 h-3.5 text-sky-600" /> Open Pipeline</div>
              <div className="text-lg font-extrabold font-mono text-[var(--gvpl-accent)]">INR {fmtInr(pipelineVal)}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Active Leads</div>
              <div className="text-lg font-extrabold font-mono">{modeRecords.filter((r) => r.status === 'OPEN').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Deals Won</div>
              <div className="text-lg font-extrabold font-mono text-emerald-600">INR {fmtInr(wonVal)}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Lost / Regretted</div>
              <div className="text-lg font-extrabold font-mono text-rose-600">{modeRecords.filter((r) => r.status === 'LOST').length}</div>
            </div>
          </>
        ) : (
          <>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><ShieldCheck className="w-3.5 h-3.5 text-emerald-600" /> Active Warranty</div>
              <div className="text-lg font-extrabold font-mono text-emerald-600">{modeRecords.filter((r) => r.stage === 'UNDER_WARRANTY').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">AMC Contracts</div>
              <div className="text-lg font-extrabold font-mono text-sky-600">{modeRecords.filter((r) => r.stage === 'AMC_ACTIVE').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><Wrench className="w-3.5 h-3.5 text-amber-600" /> Open Service Calls</div>
              <div className="text-lg font-extrabold font-mono text-amber-600">{modeRecords.filter((r) => r.stage === 'SERVICE_OPEN').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Service Cost Logged</div>
              <div className="text-lg font-extrabold font-mono">INR {fmtInr(serviceCostTotal)}</div>
            </div>
          </>
        )}
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {stageChips.map((st) => (
            <button
              key={st}
              type="button"
              onClick={() => setStageFilter(st)}
              className={`px-3 py-1 rounded-full text-xs font-semibold border ${
                stageFilter === st
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {st.replace('_', ' ')}
            </button>
          ))}
        </div>
        <button
          type="button"
          onClick={() =>
            exportToCsv(
              `GVPL_${mode}.csv`,
              ['Doc No', 'Customer', 'Valve / Product', 'Quote / SO / Serial', 'Stage', 'Value / Cost', 'Date', 'Owner', 'Status'],
              filtered.map((r) => [
                r.docNo,
                r.customerName,
                r.productName,
                r.quotationNo || r.valveSerialNo || r.soNo,
                r.stage,
                mode === 'CRM_FOLLOWUP' ? r.expectedValue : r.serviceCost,
                mode === 'CRM_FOLLOWUP' ? r.followUpDate : r.warrantyEndDate,
                r.assignedTo,
                r.status,
              ])
            )
          }
          className="px-3 py-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold"
        >
          Export CSV
        </button>
      </div>

      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
        <table className="w-full text-xs">
          <thead>
            <tr className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-left text-[11px] text-[var(--gvpl-text-sec)]">
              <th className="px-3 py-2.5">Ref No</th>
              <th className="px-3 py-2.5">Customer &amp; Contact</th>
              <th className="px-3 py-2.5">{mode === 'CRM_FOLLOWUP' ? 'Quotation & Valve' : 'Valve Serial / SO'}</th>
              <th className="px-3 py-2.5">{mode === 'CRM_FOLLOWUP' ? 'Expected Value & Follow-Up' : 'Warranty Window & Engineer'}</th>
              <th className="px-3 py-2.5">Stage / Status</th>
              <th className="px-3 py-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-[var(--gvpl-text-sec)]">
                  No records found. Click <b>{mode === 'CRM_FOLLOWUP' ? 'New Lead' : 'New Warranty'}</b> above to add one.
                </td>
              </tr>
            ) : (
              filtered.map((rec) => {
                const followUpDue = mode === 'CRM_FOLLOWUP' && rec.status === 'OPEN' && (daysUntilDate(rec.followUpDate) ?? 1) < 0;
                return (
                  <tr key={rec.id} className="border-b border-[var(--gvpl-border)]/60 hover:bg-[var(--gvpl-bg)]/50">
                    <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{rec.docNo}</td>
                    <td className="px-3 py-2">
                      <div className="font-semibold text-[var(--gvpl-text)]">{rec.customerName}</div>
                      <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1">
                        <PhoneCall className="w-3 h-3" /> {rec.contactPerson || '-'} {rec.phone ? `(${rec.phone})` : ''}
                      </div>
                    </td>
                    <td className="px-3 py-2">
                      <div className="font-medium text-[var(--gvpl-text)]">{rec.productName || '-'}</div>
                      <div className="text-[11px] font-mono text-[var(--gvpl-text-sec)]">
                        {mode === 'CRM_FOLLOWUP' ? `Quote: ${rec.quotationNo || '-'}` : `Serial: ${rec.valveSerialNo || '-'} • SO: ${rec.soNo || '-'}`}
                      </div>
                    </td>
                    <td className="px-3 py-2 font-mono">
                      {mode === 'CRM_FOLLOWUP' ? (
                        <div>
                          <div className="font-bold">INR {fmtInr(rec.expectedValue)}</div>
                          <div className={followUpDue ? 'text-rose-600 font-bold text-[11px]' : 'text-[var(--gvpl-text-sec)] text-[11px]'}>
                            Follow-up: {rec.followUpDate || '-'} {followUpDue ? '(OVERDUE)' : ''} • {rec.assignedTo || '-'}
                          </div>
                        </div>
                      ) : (
                        <div>
                          <div>{rec.warrantyStartDate || '-'} → {rec.warrantyEndDate || '-'}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                            {rec.serviceType} • {rec.assignedTo || '-'} (INR {fmtInr(rec.serviceCost)})
                          </div>
                        </div>
                      )}
                    </td>
                    <td className="px-3 py-2">
                      <div className="flex flex-wrap items-center gap-1">
                        <StatusBadge label={rec.stage.replace('_', ' ')} />
                        {isClosedCrmStatus(rec.status) && (
                          <span
                            className={`px-1.5 py-0.5 rounded text-[10px] font-bold border ${
                              isAdmin
                                ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
                                : 'bg-slate-500/15 text-slate-600 dark:text-slate-300 border-slate-500/30'
                            }`}
                          >
                            {isAdmin ? 'ADMIN OVERRIDE' : 'LOCKED'}
                          </span>
                        )}
                        {rec.lostReason && <span className="text-[10px] text-rose-600">({rec.lostReason})</span>}
                      </div>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <AdaptiveRowActions
                        align="right"
                        actions={[
                          {
                            id: 'crm-won',
                            label: 'Mark Won',
                            shortLabel: 'Won',
                            icon: <CheckCircle2 className="w-3 h-3" />,
                            tone: 'success',
                            inlineClassName: 'inline-flex items-center gap-0.5 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                            hidden: !(canModify && mode === 'CRM_FOLLOWUP' && rec.status === 'OPEN'),
                            onClick: () => void quickStatus(rec, 'WON', 'WON'),
                          },
                          {
                            id: 'crm-lost',
                            label: 'Mark Lost',
                            shortLabel: 'Lost',
                            icon: <XCircle className="w-3 h-3" />,
                            tone: 'danger',
                            inlineClassName: 'inline-flex items-center gap-0.5 px-2 py-1 rounded text-[11px] font-semibold bg-rose-600 text-white',
                            hidden: !(canModify && mode === 'CRM_FOLLOWUP' && rec.status === 'OPEN'),
                            onClick: () => {
                              setLostPromptRec(rec);
                              setLostPromptReason(rec.lostReason || '');
                              setLostPromptErr(null);
                            },
                          },
                          {
                            id: 'crm-resolve',
                            label: 'Mark Resolved',
                            shortLabel: 'Resolve',
                            icon: <CheckCircle2 className="w-3 h-3" />,
                            tone: 'success',
                            inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                            hidden: !(canModify && mode === 'WARRANTY_SERVICE' && !isClosedCrmStatus(rec.status)),
                            onClick: () => void quickStatus(rec, 'RESOLVED', 'CLOSED'),
                          },
                          {
                            id: 'crm-edit',
                            label: isClosedCrmStatus(rec.status) ? 'Admin Override Edit' : 'Edit Entry',
                            icon: <Edit2 className="w-3.5 h-3.5" />,
                            iconOnlyInline: true,
                            inlineClassName: 'p-1.5 rounded bg-[var(--gvpl-header)] text-[var(--gvpl-text)]',
                            hidden: !(canModify && (!isClosedCrmStatus(rec.status) || isAdmin)),
                            onClick: () => openModal(rec),
                          },
                          {
                            id: 'crm-del',
                            label: isClosedCrmStatus(rec.status) ? 'Admin Override Delete' : 'Delete Entry',
                            icon: <Trash2 className="w-3.5 h-3.5" />,
                            group: 'delete',
                            iconOnlyInline: true,
                            inlineClassName: 'p-1.5 rounded bg-rose-500/15 text-rose-600',
                            hidden: !(canDelete && (!isClosedCrmStatus(rec.status) || isAdmin)),
                            onClick: () => void handleDelete(rec),
                          },
                        ]}
                      />
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={
          mode === 'CRM_FOLLOWUP'
            ? editing ? `Edit ${editing.docNo}` : 'New CRM Lead Follow-Up'
            : editing ? `Edit ${editing.docNo}` : 'New Valve Warranty / AMC Entry'
        }
        maxWidthClass="max-w-xl"
      >
        <div className="space-y-3 text-xs">
          {err && <InlineFormError message={err} />}
          <div className="grid grid-cols-2 gap-2">
            <SearchableSelect
              label="Customer *"
              value={customerName}
              onChange={(val) => {
                setCustomerName(val);
                const found = parties.find((p) => p.companyName.toLowerCase() === val.toLowerCase());
                if (found) {
                  if (!contactPerson) setContactPerson(found.contactPerson || '');
                  if (!phone) setPhone(found.mobile || '');
                }
              }}
              options={parties.filter((p) => p.partyType !== 'SUPPLIER').map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.mobile }))}
              placeholder="Select Customer..."
              allowCustom
            />
            <SearchableSelect
              label="Valve / Product"
              value={productName}
              onChange={setProductName}
              options={items.map((i) => ({ value: i.itemName, label: i.itemName, sublabel: i.itemCode }))}
              placeholder="Select Valve..."
              allowCustom
            />
          </div>

          {mode === 'CRM_FOLLOWUP' ? (
            <>
              <div className="grid grid-cols-2 gap-2">
                <Field label="Contact Person" value={contactPerson} onChange={setContactPerson} />
                <Field label="Phone / WhatsApp" value={phone} onChange={setPhone} />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <SearchableSelect
                  label="Linked Quotation"
                  value={quotationNo}
                  onChange={(qNo) => {
                    setQuotationNo(qNo);
                    const qDoc = salesDocs.find((d) => d.docNo.toLowerCase() === qNo.toLowerCase());
                    if (qDoc) {
                      if (!customerName) setCustomerName(qDoc.customerName);
                      if (!expectedValue) setExpectedValue(String(qDoc.netAmount || 0));
                    }
                  }}
                  options={salesDocs.filter((s) => s.docType === 'QUOTATION').map((s) => ({ value: s.docNo, label: s.docNo, sublabel: s.customerName }))}
                  placeholder="Quote..."
                  allowCustom
                />
                <SelectField
                  label="Pipeline Stage"
                  value={stage}
                  options={['LEAD', 'QUOTED', 'NEGOTIATION', 'WON', 'LOST']}
                  onChange={(s) => {
                    setStage(s);
                    setStatus(s === 'WON' ? 'WON' : s === 'LOST' ? 'LOST' : 'OPEN');
                  }}
                />
                <Field label="Expected Value (INR)" type="number" value={expectedValue} onChange={setExpectedValue} />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <Field label="Next Follow-Up Date" value={followUpDate} onChange={setFollowUpDate} />
                <SearchableSelect
                  label="Assigned Sales Rep"
                  value={assignedTo}
                  onChange={setAssignedTo}
                  options={employees.filter((e) => e.active).map((e) => ({ value: e.name, label: e.name, sublabel: e.department }))}
                  placeholder="Sales Rep..."
                  allowCustom
                />
              </div>
              {stage === 'LOST' && (
                <Field label="Lost Reason" value={lostReason} onChange={setLostReason} placeholder="Price / Lead Time / Spec" />
              )}
            </>
          ) : (
            <>
              <div className="grid grid-cols-2 gap-2">
                <SearchableSelect
                  label="Valve Serial No"
                  value={valveSerialNo}
                  onChange={(sNo) => {
                    setValveSerialNo(sNo);
                    const ser = valveSerials.find((v) => v.serialNo.toLowerCase() === sNo.toLowerCase());
                    if (ser) {
                      if (!customerName) setCustomerName(ser.customerName);
                      if (!productName) setProductName(ser.productName);
                      if (!soNo) setSoNo(ser.soNo);
                    }
                  }}
                  options={valveSerials.map((v) => ({ value: v.serialNo, label: v.serialNo, sublabel: v.productName }))}
                  placeholder="Serial No..."
                  allowCustom
                />
                <SearchableSelect
                  label="Sales Order No"
                  value={soNo}
                  onChange={setSoNo}
                  options={salesDocs.filter((s) => s.docType === 'SALES_ORDER').map((s) => ({ value: s.docNo, label: s.docNo, sublabel: s.customerName }))}
                  placeholder="SO No..."
                  allowCustom
                />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <Field label="Warranty Start" value={warrantyStartDate} onChange={setWarrantyStartDate} />
                <Field label="Warranty / AMC End" value={warrantyEndDate} onChange={setWarrantyEndDate} placeholder="dd-MM-yyyy" />
                <SelectField
                  label="Stage"
                  value={stage}
                  options={['UNDER_WARRANTY', 'AMC_ACTIVE', 'SERVICE_OPEN', 'RESOLVED']}
                  onChange={(s) => {
                    setStage(s);
                    setStatus(s === 'RESOLVED' ? 'CLOSED' : 'ACTIVE');
                  }}
                />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <Field label="Service / AMC Type" value={serviceType} onChange={setServiceType} />
                <SearchableSelect
                  label="Service Engineer"
                  value={assignedTo}
                  onChange={setAssignedTo}
                  options={employees.filter((e) => e.active).map((e) => ({ value: e.name, label: e.name, sublabel: e.department }))}
                  placeholder="Engineer..."
                  allowCustom
                />
                <Field label="Service Cost (INR)" type="number" value={serviceCost} onChange={setServiceCost} />
              </div>
            </>
          )}

          <Field label="Notes / Action Summary" value={remark} onChange={setRemark} />

          <div className="flex justify-end gap-2 pt-2 border-t border-[var(--gvpl-border)]">
            <button type="button" onClick={() => setModalOpen(false)} className="px-3.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] font-semibold">
              Cancel
            </button>
            <SaveActionButton saving={saving} onClick={() => void handleSave()} label="Save Record" />
          </div>
        </div>
      </Modal>

      <Modal
        open={Boolean(lostPromptRec)}
        onClose={() => setLostPromptRec(null)}
        title={`Mark ${lostPromptRec?.docNo || ''} as LOST`}
        maxWidthClass="max-w-md"
      >
        <div className="space-y-3 text-xs">
          {lostPromptErr && <InlineFormError message={lostPromptErr} />}
          <Field
            label="Lost Reason *"
            value={lostPromptReason}
            onChange={setLostPromptReason}
            placeholder="Price / Lead Time / Technical Spec / Competitor"
          />
          <div className="flex justify-end gap-2 pt-2 border-t border-[var(--gvpl-border)]">
            <button
              type="button"
              onClick={() => setLostPromptRec(null)}
              className="px-3.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] font-semibold"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={async () => {
                if (!lostPromptRec) return;
                if (!lostPromptReason.trim()) {
                  setLostPromptErr('Lost Reason is required when marking a CRM Lead as LOST.');
                  return;
                }
                const target = lostPromptRec;
                const reason = lostPromptReason.trim();
                setLostPromptRec(null);
                await quickStatus(target, 'LOST', 'LOST', reason);
              }}
              className="px-3.5 py-1.5 rounded-lg bg-rose-600 text-white font-semibold"
            >
              Confirm Mark Lost
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
