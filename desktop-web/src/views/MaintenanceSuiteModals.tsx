import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Lock, Plus, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  StatusBadge,
  TextAreaField,
} from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { todayIsoDate } from '../lib/csv';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import {
  BREAKDOWN_CATEGORIES,
  DEFAULT_IDLE_REASONS,
  MAINTENANCE_FREQUENCIES,
  computeDowntimeMinutes,
  computeNextDueDate,
  computeSignedDowntimeMinutes,
  computeSparesTotalCost,
  nowDisplayDateTime,
  parseActivityFrequencies,
  parseFlexibleDate,
  parseMaintenanceSpares,
  serializeMaintenanceSpares,
  todayDmy,
  type ComputedDuePmRow,
  type MaintenanceSpareItem,
} from '../lib/maintenanceHelpers';
import {
  MAINT_EPS,
  normMaintKey,
  validateBreakdownSave,
  validateHandoverComplete,
  validateMaintenanceSparesBatch,
  validateManualPmPlan,
  validatePreventiveActivity,
  validateResolveBreakdown,
  validateSchedulePmRows,
} from '../lib/maintenanceValidation';
import {
  FIRESTORE_COLLECTIONS,
  type ConfigMasterRecord,
  type MachineDowntimeRecord,
} from '../types/erp';

// ---------------- REUSABLE SPARES EDITOR (STORE ISSUE / PURCHASE INDENT SYNC) ----------------
const SparesEditorPanel: React.FC<{
  spares: MaintenanceSpareItem[];
  onChange: (next: MaintenanceSpareItem[]) => void;
  onQuickAddSpare: (q: string) => void;
}> = ({ spares, onChange, onQuickAddSpare }) => {
  const { items, canWriteModule, isAdmin } = useErp();
  const canWriteStore = isAdmin || canWriteModule('Store');
  const canWritePurchase = isAdmin || canWriteModule('Purchase');
  const canWriteMaintenanceIndent = canWritePurchase || canWriteModule('Maintenance');

  const [pickItem, setPickItem] = useState('');
  const [pickQty, setPickQty] = useState('1');
  const [pickSource, setPickSource] = useState<MaintenanceSpareItem['source']>(
    canWriteStore ? 'STORE_ISSUE' : canWriteMaintenanceIndent ? 'PURCHASE_INDENT' : 'EXISTING'
  );
  const [lineError, setLineError] = useState<string | null>(null);

  const itemOptions = useMemo(
    () =>
      items
        .filter((i) => i.itemType !== 'PRODUCT_GROUP')
        .sort((a, b) => a.itemName.localeCompare(b.itemName))
        .map((i) => ({
          value: i.itemName,
          label: i.itemName,
          sublabel: [i.itemCode, i.category, i.materialGrade].filter(Boolean).join(' • '),
          badge: `${Number(i.stockQty || 0)} ${i.uom || 'NOS'}`,
        })),
    [items]
  );

  const matched = useMemo(
    () => items.find((i) => i.itemName.toLowerCase() === pickItem.trim().toLowerCase()) || null,
    [items, pickItem]
  );
  const alreadyReservedInBatch = useMemo(() => {
    if (!matched) return 0;
    return spares
      .filter(
        (s) =>
          !s.synced &&
          !s.syncedDocNo &&
          s.source === 'STORE_ISSUE' &&
          normMaintKey(s.itemName) === normMaintKey(matched.itemName)
      )
      .reduce((sum, s) => sum + Number(s.qty || 0), 0);
  }, [matched, spares]);

  const remainingStock = matched ? Math.max(0, Number(matched.stockQty || 0) - alreadyReservedInBatch) : 0;
  const reqQty = Number(pickQty) || 0;
  const lowStock = Boolean(matched && reqQty > remainingStock + MAINT_EPS);
  const totalSpareCost = useMemo(() => computeSparesTotalCost(spares, items), [spares, items]);

  const addLine = () => {
    setLineError(null);
    const clean = pickItem.trim();
    const qtyNum = Number(pickQty);
    if (!clean) {
      setLineError('Select a spare or consumable item first.');
      return;
    }
    if (!Number.isFinite(qtyNum) || qtyNum <= 0) {
      setLineError('Spare quantity must be greater than 0.');
      return;
    }
    if (pickSource === 'STORE_ISSUE') {
      if (!canWriteStore) {
        setLineError('Store Write permission is required to issue spares from Store.');
        return;
      }
      if (!matched) {
        setLineError(`"${clean}" is not in Store Item Master. Create it first or choose Raise Purchase Indent.`);
        return;
      }
      if (qtyNum > remainingStock + MAINT_EPS) {
        setLineError(
          `Insufficient Store stock for "${matched.itemName}": available ${remainingStock} ${matched.uom || 'NOS'}.`
        );
        return;
      }
    } else if (pickSource === 'PURCHASE_INDENT' && !canWriteMaintenanceIndent) {
      setLineError('Maintenance or Purchase Write permission is required to raise a Spare Purchase Indent.');
      return;
    }

    onChange([
      ...spares,
      {
        itemName: matched ? matched.itemName : clean,
        itemCode: matched?.itemCode || '',
        qty: qtyNum,
        uom: matched?.uom || 'NOS',
        source: pickSource,
        unitCost: Number(matched?.price || 0),
        synced: false,
      },
    ]);
    setPickItem('');
    setPickQty('1');
  };

  return (
    <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/50 p-3 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-xs font-bold text-[var(--gvpl-text)]">
          Spare Parts Used (Auto-syncs Store Issue or Purchase Indent)
        </span>
        <div className="flex items-center gap-2">
          {matched && (
            <StatusBadge
              label={
                lowStock
                  ? `LOW STOCK (${remainingStock} ${matched.uom || 'NOS'})`
                  : `IN STOCK (${remainingStock} ${matched.uom || 'NOS'})`
              }
            />
          )}
          {totalSpareCost > 0 && (
            <StatusBadge label={`Total: INR ${totalSpareCost.toLocaleString('en-IN', { maximumFractionDigits: 2 })}`} />
          )}
        </div>
      </div>

      <InlineFormError message={lineError} />

      <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
        <div className="sm:col-span-6">
          <SearchableSelect
            label="Spare / Consumable Item"
            value={pickItem}
            options={itemOptions}
            onChange={(val) => {
              setLineError(null);
              setPickItem(val);
              const m = items.find((i) => i.itemName.toLowerCase() === val.trim().toLowerCase());
              if (m) {
                const want = Number(pickQty) || 1;
                if (canWriteStore && Number(m.stockQty || 0) >= want) {
                  setPickSource('STORE_ISSUE');
                } else if (canWritePurchase) {
                  setPickSource('PURCHASE_INDENT');
                } else {
                  setPickSource('EXISTING');
                }
              }
            }}
            placeholder="Search Item Master..."
            allowCustom
            addNewLabel="+ Create Spare Item"
            onAddNew={onQuickAddSpare}
          />
        </div>
        <div className="sm:col-span-2">
          <Field
            label="Qty"
            value={pickQty}
            onChange={(v) => {
              setLineError(null);
              setPickQty(v);
            }}
            type="number"
          />
        </div>
        <div className="sm:col-span-4">
          <SelectField
            label="Action on Save"
            value={pickSource}
            onChange={(v) => {
              setLineError(null);
              setPickSource(v as MaintenanceSpareItem['source']);
            }}
            options={[
              { value: 'STORE_ISSUE', label: 'Issue from Store' },
              { value: 'PURCHASE_INDENT', label: 'Raise Purchase Indent' },
              { value: 'EXISTING', label: 'Log Only' },
            ]}
          />
        </div>
      </div>
      <button
        type="button"
        onClick={addLine}
        disabled={!pickItem.trim()}
        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white disabled:opacity-40"
      >
        <Plus className="w-3.5 h-3.5" /> Add Spare Line
      </button>

      {spares.length > 0 && (
        <div className="rounded border border-[var(--gvpl-border)] overflow-hidden">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-2.5 py-1.5 text-left">#</th>
                <th className="px-2.5 py-1.5 text-left">Item</th>
                <th className="px-2.5 py-1.5 text-right">Qty</th>
                <th className="px-2.5 py-1.5 text-right">Cost</th>
                <th className="px-2.5 py-1.5 text-left">Sync Status</th>
                <th className="px-2.5 py-1.5 text-center w-10">Del</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              {spares.map((sp, idx) => {
                const rate =
                  Number(sp.unitCost || 0) > 0
                    ? Number(sp.unitCost || 0)
                    : Number(items.find((i) => normMaintKey(i.itemName) === normMaintKey(sp.itemName))?.price || 0);
                const lineCost = Math.round(rate * Number(sp.qty || 0) * 100) / 100;
                const isLocked = Boolean(sp.synced || sp.syncedDocNo);
                return (
                  <tr key={`${sp.itemName}-${idx}`}>
                    <td className="px-2.5 py-1.5 font-mono">{idx + 1}</td>
                    <td className="px-2.5 py-1.5 font-medium">{sp.itemName}</td>
                    <td className="px-2.5 py-1.5 text-right font-mono">
                      {sp.qty} {sp.uom}
                    </td>
                    <td className="px-2.5 py-1.5 text-right font-mono">
                      {lineCost > 0 ? `INR ${lineCost.toLocaleString('en-IN', { maximumFractionDigits: 2 })}` : '-'}
                    </td>
                    <td className="px-2.5 py-1.5">
                      {isLocked ? (
                        <StatusBadge label={sp.syncedDocNo ? `Synced • ${sp.syncedDocNo}` : 'Synced'} />
                      ) : sp.source === 'PURCHASE_INDENT' ? (
                        'Raise Purchase Indent'
                      ) : sp.source === 'EXISTING' ? (
                        'Log Only'
                      ) : (
                        'Issue from Store'
                      )}
                    </td>
                    <td className="px-2.5 py-1.5 text-center">
                      {isLocked ? (
                        <span title="Already synced to Store/Purchase ledger" className="inline-flex text-[var(--gvpl-text-meta)]">
                          <Lock className="w-3.5 h-3.5" />
                        </span>
                      ) : (
                        <button
                          type="button"
                          onClick={() => onChange(spares.filter((_, i) => i !== idx))}
                          className="p-1 rounded text-rose-600 hover:bg-rose-500/15"
                          title="Remove spare line"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};

// ---------------- 1. ADD / EDIT MACHINE BREAKDOWN MODAL ----------------
export const BreakdownFormModal: React.FC<{
  open: boolean;
  initial: MachineDowntimeRecord | null;
  onClose: () => void;
  onSaveRecord: (payload: Omit<MachineDowntimeRecord, 'id'>, existingId: string | null) => Promise<void>;
}> = ({ open, initial, onClose, onSaveRecord }) => {
  const { configMasters, prcOrders, employees, parties, machineDowntime, currentMember } = useErp();
  const [startTime, setStartTime] = useState('');
  const [prcNo, setPrcNo] = useState('');
  const [machineName, setMachineName] = useState('');
  const [department, setDepartment] = useState('Production');
  const [idleReason, setIdleReason] = useState('');
  const [category, setCategory] = useState<MachineDowntimeRecord['category']>('MECHANICAL');
  const [assignedTo, setAssignedTo] = useState('');
  const [vendorName, setVendorName] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const machines = useMemo(() => configMasters.filter((c) => c.masterType === 'MACHINE'), [configMasters]);
  const idleReasons = useMemo(() => configMasters.filter((c) => c.masterType === 'IDLE_REASON'), [configMasters]);
  const vendors = useMemo(
    () => parties.filter((p) => p.active && ['VENDOR', 'SUPPLIER', 'BOTH'].includes(p.partyType)),
    [parties]
  );

  const initSessionRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initSessionRef.current = null;
      return;
    }
    const sessionKey = initial?.id || 'new';
    if (initSessionRef.current === sessionKey) return;
    initSessionRef.current = sessionKey;
    setError(null);
    setSaving(false);
    setStartTime(initial?.startTime || nowDisplayDateTime());
    setPrcNo(initial?.prcNo || '');
    setMachineName(initial?.machineName || '');
    setDepartment(initial?.department || 'Production');
    setIdleReason(initial?.idleReason || '');
    setCategory(initial?.category || 'MECHANICAL');
    setAssignedTo(initial?.assignedTo || '');
    setVendorName(initial?.vendorName || '');
    setRemark(initial?.remark || '');
  }, [open, initial]);

  const reasonOptions = useMemo(() => {
    const seen = new Set<string>();
    const out: { value: string; label: string; sublabel?: string; badge?: string }[] = [];
    idleReasons.forEach((r) => {
      const k = r.name.trim().toLowerCase();
      if (!seen.has(k)) {
        seen.add(k);
        out.push({ value: r.name, label: r.name, sublabel: r.category || 'Reason Master', badge: r.code });
      }
    });
    DEFAULT_IDLE_REASONS.forEach((r) => {
      const k = r.toLowerCase();
      if (!seen.has(k)) {
        seen.add(k);
        out.push({ value: r, label: r, sublabel: 'Standard Breakdown Reason' });
      }
    });
    return out;
  }, [idleReasons]);

  const handleSave = async () => {
    const payload: Omit<MachineDowntimeRecord, 'id'> = {
      logNo: initial?.logNo || '',
      logDate: initial?.logDate || todayIsoDate(),
      machineName: machineName.trim(),
      department: department.trim() || 'Production',
      category,
      startTime: startTime.trim(),
      endTime: initial?.endTime || '',
      downtimeMinutes: initial?.downtimeMinutes || 0,
      reportedBy: initial?.reportedBy || currentMember?.displayName || 'Maintenance',
      rootCause: initial?.rootCause || idleReason.trim(),
      actionTaken: initial?.actionTaken || '',
      status: initial?.status || 'OPEN',
      recordType: 'BREAKDOWN',
      prcNo: prcNo.trim(),
      idleReason: idleReason.trim(),
      activityName: '',
      frequency: '',
      lastMaintenanceDate: '',
      dueDate: '',
      scheduleDate: '',
      workflowStage: '',
      assignedTo: assignedTo.trim(),
      vendorName: vendorName.trim(),
      sparesJson: initial?.sparesJson || '',
      spareCostTotal: initial?.spareCostTotal || 0,
      remark: remark.trim(),
      memberUids: initial?.memberUids || [],
      createdBy: initial?.createdBy || currentMember?.uid || '',
    };

    const check = validateBreakdownSave({
      record: { id: initial?.id || '', ...payload },
      existingRecords: machineDowntime,
      editingId: initial?.id || null,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }

    try {
      setSaving(true);
      await onSaveRecord(payload, initial?.id || null);
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to save breakdown.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title={initial ? `Edit Machine Breakdown (${initial.logNo})` : 'Add Machine Breakdown'}
        subtitle="Linked live to Item Master Machineries, Production PRCs, Reason Master & Account Vendors"
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label={initial ? 'Update Breakdown' : 'Save Breakdown'} onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={error} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field
            label="Breakdown Time *"
            value={startTime}
            onChange={(v) => {
              setError(null);
              setStartTime(v);
            }}
            mono
            placeholder="dd-mm-yyyy hh:mm:ss AM/PM"
          />
          <SearchableSelect
            label="PRC No."
            value={prcNo}
            options={prcOrders.map((p) => ({
              value: p.prcNo,
              label: p.prcNo,
              sublabel: [p.productName, p.customerName].filter(Boolean).join(' • '),
              badge: p.status,
            }))}
            onChange={setPrcNo}
            placeholder="Select running PRC (Optional)..."
            allowCustom
          />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SearchableSelect
            label="Machine *"
            value={machineName}
            options={machines.map((m) => ({
              value: m.name,
              label: m.code ? `${m.code} - ${m.name}` : m.name,
              sublabel: m.refCode || m.category,
              badge: m.flagA ? 'PM' : 'MC',
            }))}
            onChange={(val) => {
              setError(null);
              setMachineName(val);
              const m = machines.find((x) => x.name.toLowerCase() === val.toLowerCase());
              if (m?.refCode) setDepartment(m.refCode);
            }}
            placeholder="Select Machine..."
            allowCustom
            addNewLabel="+ Add Machine to Machineries"
            onAddNew={(q) => setQuickAdd({ type: 'MACHINE', initialQuery: q })}
          />
          <SearchableSelect
            label="Idle Reason"
            value={idleReason}
            options={reasonOptions}
            onChange={(v) => {
              setError(null);
              setIdleReason(v);
            }}
            placeholder="Select Idle Reason..."
            allowCustom
            addNewLabel="+ Add Idle Reason"
            onAddNew={(q) => setQuickAdd({ type: 'IDLE_REASON', initialQuery: q })}
          />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SelectField
            label="Breakdown Category"
            value={category}
            onChange={(v) => setCategory(v as MachineDowntimeRecord['category'])}
            options={BREAKDOWN_CATEGORIES.map((c) => ({ value: c, label: c }))}
          />
          <Field label="Process / Department" value={department} onChange={setDepartment} />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <SearchableSelect
            label="Assigned Technician"
            value={assignedTo}
            options={employees.filter((e) => e.active).map((e) => ({ value: e.name, label: e.name, sublabel: e.department, badge: e.empCode }))}
            onChange={setAssignedTo}
            placeholder="Select Employee..."
            allowCustom
          />
          <SearchableSelect
            label="External Agency / Vendor"
            value={vendorName}
            options={vendors.map((v) => ({ value: v.companyName, label: v.companyName, sublabel: v.city, badge: v.partyType }))}
            onChange={setVendorName}
            placeholder="Optional repair agency..."
            allowCustom
            addNewLabel="+ Add Maintenance Vendor"
            onAddNew={(q) => setQuickAdd({ type: 'CUSTOMER', defaultPartyType: 'VENDOR', initialQuery: q })}
          />
        </div>
        <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} placeholder="Enter symptoms / operator notes..." />
      </Modal>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(val, meta) => {
          if (meta?.targetType === 'MACHINE') setMachineName(val);
          else if (meta?.targetType === 'IDLE_REASON') setIdleReason(val);
          else if (meta?.targetType === 'CUSTOMER') setVendorName(val);
        }}
      />
    </>
  );
};

// ---------------- 2. RESOLVE BREAKDOWN + SPARES MODAL ----------------
export const ResolveBreakdownModal: React.FC<{
  record: MachineDowntimeRecord | null;
  onClose: () => void;
  onResolve: (updated: MachineDowntimeRecord, spares: MaintenanceSpareItem[]) => Promise<void>;
}> = ({ record, onClose, onResolve }) => {
  const { items, allStoreTxns, allPurchaseDocs, canWriteModule, isAdmin } = useErp();
  const canWriteStore = isAdmin || canWriteModule('Store');
  const canWritePurchase = isAdmin || canWriteModule('Purchase');

  const [endTime, setEndTime] = useState('');
  const [downtimeMins, setDowntimeMins] = useState('0');
  const [rootCause, setRootCause] = useState('');
  const [actionTaken, setActionTaken] = useState('');
  const [remark, setRemark] = useState('');
  const [spares, setSpares] = useState<MaintenanceSpareItem[]>([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const initResolveRef = useRef<string | null>(null);
  useEffect(() => {
    if (!record) {
      initResolveRef.current = null;
      return;
    }
    if (initResolveRef.current === record.id) return;
    initResolveRef.current = record.id;
    const defEnd = record.endTime || nowDisplayDateTime();
    setEndTime(defEnd);
    const calc = computeDowntimeMinutes(record.startTime, defEnd);
    setDowntimeMins(String(record.downtimeMinutes > 0 ? record.downtimeMinutes : calc));
    setRootCause(record.rootCause || record.idleReason || '');
    setActionTaken(record.actionTaken || '');
    setRemark(record.remark || '');
    setSpares(parseMaintenanceSpares(record.sparesJson));
    setError(null);
    setSaving(false);
  }, [record]);

  if (!record) return null;

  const handleConfirm = async () => {
    setError(null);
    const minsParsed = Number(downtimeMins);
    const mins = Number.isFinite(minsParsed) ? Math.round(minsParsed) : NaN;
    const check = validateResolveBreakdown({
      startTime: record.startTime,
      endTime: endTime.trim(),
      downtimeMinutes: mins,
      actionTaken: actionTaken.trim(),
      spares,
      items,
      canWriteStore,
      canWritePurchase,
      existingStoreTxns: allStoreTxns,
      existingPurchaseDocs: allPurchaseDocs,
      refDocNo: record.logNo,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }

    try {
      setSaving(true);
      const totalSpareCost = computeSparesTotalCost(spares, items);
      await onResolve(
        {
          ...record,
          endTime: endTime.trim(),
          downtimeMinutes: Math.round(mins),
          rootCause: rootCause.trim(),
          actionTaken: actionTaken.trim(),
          remark: remark.trim(),
          sparesJson: serializeMaintenanceSpares(spares),
          spareCostTotal: totalSpareCost,
          status: 'RESOLVED',
        },
        spares
      );
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to complete breakdown.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={Boolean(record)}
        onClose={() => !saving && onClose()}
        title={`Complete Breakdown: ${record.machineName}`}
        subtitle={`${record.logNo} • Started ${record.startTime || record.logDate}`}
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Mark Completed & Sync Spares" onClick={handleConfirm} />
          </>
        }
      >
        <InlineFormError message={error} />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div className="sm:col-span-2">
            <Field
              label="End Time *"
              value={endTime}
              onChange={(v) => {
                setError(null);
                setEndTime(v);
                const signed = computeSignedDowntimeMinutes(record.startTime, v);
                if (signed !== null && signed >= 0) {
                  setDowntimeMins(String(signed));
                }
              }}
              mono
            />
          </div>
          <Field
            label="Downtime (min) *"
            value={downtimeMins}
            onChange={(v) => {
              setError(null);
              setDowntimeMins(v);
            }}
            type="number"
          />
        </div>
        <Field label="Root Cause" value={rootCause} onChange={setRootCause} />
        <TextAreaField
          label="Corrective Action Taken *"
          value={actionTaken}
          onChange={(v) => {
            setError(null);
            setActionTaken(v);
          }}
          rows={2}
        />
        <Field label="Closing Remark" value={remark} onChange={setRemark} />
        <SparesEditorPanel
          spares={spares}
          onChange={(next) => {
            setError(null);
            setSpares(next);
          }}
          onQuickAddSpare={(q) => setQuickAdd({ type: 'SUB_ITEM', defaultItemType: 'CONSUMABLE', initialQuery: q })}
        />
      </Modal>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created) => {
          setSpares((prev) => [...prev, { itemName: created, qty: 1, uom: 'NOS', source: 'PURCHASE_INDENT', synced: false }]);
        }}
      />
    </>
  );
};

// ---------------- 3. PREVENTIVE ACTIVITY MODAL (MULTI-SELECT FREQUENCIES) ----------------
export const PreventiveActivityModal: React.FC<{
  open: boolean;
  initial: ConfigMasterRecord | null;
  onClose: () => void;
}> = ({ open, initial, onClose }) => {
  const { items, configMasters, saveRecord } = useErp();
  const [name, setName] = useState('');
  const [freqs, setFreqs] = useState<string[]>(['Monthly']);
  const [defaultSpare, setDefaultSpare] = useState('');
  const [details, setDetails] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const initActRef = useRef<string | null>(null);
  useEffect(() => {
    if (!open) {
      initActRef.current = null;
      return;
    }
    const sessionKey = initial?.id || 'new';
    if (initActRef.current === sessionKey) return;
    initActRef.current = sessionKey;
    setError(null);
    setSaving(false);
    setName(initial?.name || '');
    setFreqs(initial ? parseActivityFrequencies(initial) : ['Monthly']);
    setDefaultSpare(initial?.refCode || '');
    setDetails(initial?.details || '');
  }, [open, initial]);

  const toggleFreq = (f: string) => {
    setError(null);
    setFreqs((prev) => (prev.includes(f) ? prev.filter((x) => x !== f) : [...prev, f]));
  };

  const handleSave = async () => {
    const check = validatePreventiveActivity({
      name: name.trim(),
      frequencies: freqs,
      existingActivities: configMasters,
      editingId: initial?.id || null,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }
    try {
      setSaving(true);
      const joined = MAINTENANCE_FREQUENCIES.filter((f) => freqs.includes(f)).join(', ') || freqs.join(', ');
      const code = initial?.code || `ACT-${name.trim().replace(/[^A-Za-z0-9]/g, '').slice(0, 6).toUpperCase() || 'PM'}`;
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        initial?.id || null,
        {
          masterType: 'MAINTENANCE_ACTIVITY',
          code,
          name: name.trim(),
          subtitle: joined,
          category: joined,
          status: 'ACTIVE',
          numericA: 0,
          numericB: 0,
          numericC: 0,
          flagA: false,
          flagB: false,
          colorCode: '',
          refCode: defaultSpare.trim(),
          details: details.trim(),
          entryType: '',
          calcType: '',
          calcOn: '',
          amountEffect: '',
          position: '',
          ledgerName: '',
          parentGroup: '',
          nature: '',
          effectIn: '',
          taxNames: '',
          expenseNames: '',
          symbol: '',
        },
        'Preventive Activity',
        name.trim()
      );
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to save activity.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={initial ? 'Edit Machine Activity' : 'Add Activities'}
      subtitle="Configure recurring preventive maintenance checklists and frequencies"
      maxWidthClass="max-w-lg"
      footer={
        <>
          <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
            Cancel
          </button>
          <SaveActionButton saving={saving} label={initial ? 'Update Activity' : 'Save Activity'} onClick={handleSave} />
        </>
      }
    >
      <InlineFormError message={error} />
      <Field
        label="Activities *"
        value={name}
        onChange={(v) => {
          setError(null);
          setName(v);
        }}
        placeholder="e.g. Lubrication Oil, Machine Spindle"
      />
      <div className="space-y-1.5">
        <label className="block text-xs font-medium text-[var(--gvpl-text-sec)]">Frequency * (Multi-select)</label>
        <div className="flex flex-wrap gap-2">
          {MAINTENANCE_FREQUENCIES.map((f) => {
            const active = freqs.includes(f);
            return (
              <button
                key={f}
                type="button"
                onClick={() => toggleFreq(f)}
                className={`px-3 py-1.5 rounded-md text-xs font-semibold border transition ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
                }`}
              >
                {f}
              </button>
            );
          })}
        </div>
      </div>
      <SearchableSelect
        label="Default Spare / Consumable (Optional)"
        value={defaultSpare}
        options={items
          .filter((i) => i.itemType !== 'PRODUCT_GROUP')
          .map((i) => ({ value: i.itemName, label: i.itemName, sublabel: i.category, badge: i.uom || 'NOS' }))}
        onChange={setDefaultSpare}
        placeholder="Link spare item from Item Master..."
        allowCustom
      />
      <TextAreaField label="Checklist Details" value={details} onChange={setDetails} rows={2} placeholder="Inspection steps..." />
    </Modal>
  );
};

// ---------------- 4. SCHEDULE / BULK SCHEDULE PM MODAL ----------------
export const SchedulePmModal: React.FC<{
  rows: ComputedDuePmRow[] | null;
  onClose: () => void;
  onConfirmSchedule: (scheduleDate: string, assignedTo: string, vendorName: string, remark: string) => Promise<void>;
}> = ({ rows, onClose, onConfirmSchedule }) => {
  const { employees, parties, machineDowntime } = useErp();
  const [scheduleDate, setScheduleDate] = useState('');
  const [assignedTo, setAssignedTo] = useState('');
  const [vendorName, setVendorName] = useState('');
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const initSchedRef = useRef<string | null>(null);
  useEffect(() => {
    if (!rows?.length) {
      initSchedRef.current = null;
      return;
    }
    const sessionKey = rows.map((r) => r.id).sort().join(',');
    if (initSchedRef.current === sessionKey) return;
    initSchedRef.current = sessionKey;
    setScheduleDate(todayDmy());
    setAssignedTo(rows[0].assignedTo || '');
    setVendorName('');
    setRemark(rows[0].remark || '');
    setError(null);
    setSaving(false);
  }, [rows]);

  if (!rows || !rows.length) return null;

  const vendors = parties.filter((p) => p.active && ['VENDOR', 'SUPPLIER', 'BOTH'].includes(p.partyType));

  const handleSave = async () => {
    const check = validateSchedulePmRows({
      rows,
      scheduleDate: scheduleDate.trim(),
      existingRecords: machineDowntime,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }
    try {
      setSaving(true);
      await onConfirmSchedule(scheduleDate.trim(), assignedTo.trim(), vendorName.trim(), remark.trim());
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to schedule PM plan.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={Boolean(rows?.length)}
        onClose={() => !saving && onClose()}
        title={rows.length === 1 ? 'Schedule Preventive Maintenance' : `Bulk Schedule (${rows.length} Tasks)`}
        subtitle="Creates Production Request (Plan Request) for shop-floor machine handover"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Confirm & Send to Production" onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={error} />
        <div className="rounded-md border border-[var(--gvpl-accent)]/30 bg-[var(--gvpl-accent-soft)] p-3 space-y-1">
          {rows.slice(0, 6).map((r) => (
            <div key={r.id} className="text-xs font-medium text-[var(--gvpl-accent)]">
              {r.machineName} — {r.activityName} ({r.frequency}) • Due {r.dueDate}
            </div>
          ))}
          {rows.length > 6 && <div className="text-xs text-[var(--gvpl-text-sec)]">+ {rows.length - 6} more tasks</div>}
        </div>
        <Field
          label="Schedule Date (dd-mm-yyyy) *"
          value={scheduleDate}
          onChange={(v) => {
            setError(null);
            setScheduleDate(v);
          }}
          mono
        />
        <SearchableSelect
          label="Assigned Technician"
          value={assignedTo}
          options={employees.filter((e) => e.active).map((e) => ({ value: e.name, label: e.name, sublabel: e.department, badge: e.empCode }))}
          onChange={setAssignedTo}
          placeholder="Select Technician..."
          allowCustom
        />
        <SearchableSelect
          label="External Service Agency (Optional)"
          value={vendorName}
          options={vendors.map((v) => ({ value: v.companyName, label: v.companyName, sublabel: v.city }))}
          onChange={setVendorName}
          placeholder="Select Agency..."
          allowCustom
          addNewLabel="+ Add Service Agency"
          onAddNew={(q) => setQuickAdd({ type: 'CUSTOMER', defaultPartyType: 'VENDOR', initialQuery: q })}
        />
        <TextAreaField label="Schedule Notes" value={remark} onChange={setRemark} rows={2} />
      </Modal>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(val) => setVendorName(val)}
      />
    </>
  );
};

// ---------------- 5. ADD MANUAL PM PLAN MODAL ----------------
export const AddManualPmModal: React.FC<{
  open: boolean;
  onClose: () => void;
  onSavePlan: (payload: Omit<MachineDowntimeRecord, 'id'>) => Promise<void>;
}> = ({ open, onClose, onSavePlan }) => {
  const { configMasters, machineDowntime, currentMember } = useErp();
  const [machineName, setMachineName] = useState('');
  const [activityName, setActivityName] = useState('');
  const [frequency, setFrequency] = useState('Monthly');
  const [lastDate, setLastDate] = useState(todayDmy());
  const [dueDate, setDueDate] = useState(computeNextDueDate(todayDmy(), 'Monthly'));
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const machines = useMemo(() => configMasters.filter((c) => c.masterType === 'MACHINE'), [configMasters]);
  const activities = useMemo(() => configMasters.filter((c) => c.masterType === 'MAINTENANCE_ACTIVITY'), [configMasters]);

  const initManualRef = useRef(false);
  useEffect(() => {
    if (!open) {
      initManualRef.current = false;
      return;
    }
    if (initManualRef.current) return;
    initManualRef.current = true;
    const t = todayDmy();
    setMachineName('');
    setActivityName('');
    setFrequency('Monthly');
    setLastDate(t);
    setDueDate(computeNextDueDate(t, 'Monthly'));
    setRemark('');
    setError(null);
    setSaving(false);
  }, [open]);

  const handleSave = async () => {
    const check = validateManualPmPlan({
      machineName: machineName.trim(),
      activityName: activityName.trim(),
      frequency,
      lastMaintenanceDate: lastDate.trim(),
      dueDate: dueDate.trim(),
      existingRecords: machineDowntime,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }
    try {
      setSaving(true);
      const mc = machines.find((m) => m.name.toLowerCase() === machineName.trim().toLowerCase());
      await onSavePlan({
        logNo: '',
        logDate: todayIsoDate(),
        machineName: machineName.trim(),
        department: mc?.refCode || 'Production',
        category: 'PREVENTIVE',
        startTime: '',
        endTime: '',
        downtimeMinutes: 0,
        reportedBy: currentMember?.displayName || 'Maintenance',
        rootCause: '',
        actionTaken: '',
        status: 'OPEN',
        recordType: 'PM_PLAN',
        prcNo: '',
        idleReason: '',
        activityName: activityName.trim(),
        frequency,
        lastMaintenanceDate: lastDate.trim(),
        dueDate: dueDate.trim(),
        scheduleDate: '',
        workflowStage: 'DUE',
        assignedTo: '',
        vendorName: '',
        sparesJson: '',
        spareCostTotal: 0,
        remark: remark.trim(),
        memberUids: [],
        createdBy: currentMember?.uid || '',
      });
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to save PM plan.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={open}
        onClose={() => !saving && onClose()}
        title="Add Preventive Maintenance Plan"
        subtitle="Manually add a due preventive task for any machine"
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Add to Due List" onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={error} />
        <SearchableSelect
          label="Machine *"
          value={machineName}
          options={machines.map((m) => ({ value: m.name, label: m.code ? `${m.code} - ${m.name}` : m.name, sublabel: m.refCode }))}
          onChange={(v) => {
            setError(null);
            setMachineName(v);
          }}
          allowCustom
          addNewLabel="+ Add Machine"
          onAddNew={(q) => setQuickAdd({ type: 'MACHINE', initialQuery: q })}
        />
        <SearchableSelect
          label="Preventive Activity *"
          value={activityName}
          options={activities.map((a) => ({ value: a.name, label: a.name, sublabel: a.category || a.subtitle }))}
          onChange={(val) => {
            setError(null);
            setActivityName(val);
            const act = activities.find((a) => a.name.toLowerCase() === val.toLowerCase());
            if (act) {
              const f = parseActivityFrequencies(act)[0] || 'Monthly';
              setFrequency(f);
              if (parseFlexibleDate(lastDate)) {
                setDueDate(computeNextDueDate(lastDate, f));
              }
            }
          }}
          allowCustom
        />
        <SelectField
          label="Frequency *"
          value={frequency}
          onChange={(v) => {
            setError(null);
            setFrequency(v);
            if (parseFlexibleDate(lastDate)) {
              setDueDate(computeNextDueDate(lastDate, v));
            }
          }}
          options={MAINTENANCE_FREQUENCIES.map((f) => ({ value: f, label: f }))}
        />
        <div className="grid grid-cols-2 gap-3">
          <Field
            label="Last Maintenance Date"
            value={lastDate}
            onChange={(v) => {
              setError(null);
              setLastDate(v);
              if (parseFlexibleDate(v)) {
                setDueDate(computeNextDueDate(v, frequency));
              }
            }}
            mono
          />
          <Field
            label="Due Date *"
            value={dueDate}
            onChange={(v) => {
              setError(null);
              setDueDate(v);
            }}
            mono
          />
        </div>
        <Field label="Remark" value={remark} onChange={setRemark} />
      </Modal>

      <ItemQuickAddModal target={quickAdd} onClose={() => setQuickAdd(null)} onCreated={(v) => setMachineName(v)} />
    </>
  );
};

// ---------------- 6. HANDOVER WORK COMPLETE + SPARES MODAL ----------------
export const HandoverCompleteModal: React.FC<{
  record: MachineDowntimeRecord | null;
  onClose: () => void;
  onComplete: (updated: MachineDowntimeRecord, spares: MaintenanceSpareItem[]) => Promise<void>;
}> = ({ record, onClose, onComplete }) => {
  const { items, allStoreTxns, allPurchaseDocs, canWriteModule, isAdmin } = useErp();
  const canWriteStore = isAdmin || canWriteModule('Store');
  const canWritePurchase = isAdmin || canWriteModule('Purchase');

  const [actionTaken, setActionTaken] = useState('');
  const [durationMins, setDurationMins] = useState('30');
  const [remark, setRemark] = useState('');
  const [spares, setSpares] = useState<MaintenanceSpareItem[]>([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [quickAdd, setQuickAdd] = useState<QuickAddTarget | null>(null);

  const initHandoverRef = useRef<string | null>(null);
  useEffect(() => {
    if (!record) {
      initHandoverRef.current = null;
      return;
    }
    if (initHandoverRef.current === record.id) return;
    initHandoverRef.current = record.id;
    setActionTaken(record.actionTaken || 'Preventive checklist verified and machine tested OK.');
    setDurationMins(String(record.downtimeMinutes > 0 ? record.downtimeMinutes : 30));
    setRemark(record.remark || '');
    setSpares(parseMaintenanceSpares(record.sparesJson));
    setError(null);
    setSaving(false);
  }, [record]);

  if (!record) return null;

  const handleSave = async () => {
    setError(null);
    const parsedDur = durationMins.trim() === '' ? NaN : Number(durationMins);
    const durRounded = Number.isFinite(parsedDur) ? Math.round(parsedDur) : NaN;
    const check = validateHandoverComplete({
      record,
      actionTaken: actionTaken.trim(),
      durationMinutes: durRounded,
      spares,
      items,
      canWriteStore,
      canWritePurchase,
      existingStoreTxns: allStoreTxns,
      existingPurchaseDocs: allPurchaseDocs,
    });
    if (!check.valid) {
      setError(check.errors[0]);
      return;
    }

    try {
      setSaving(true);
      const totalSpareCost = computeSparesTotalCost(spares, items);
      await onComplete(
        {
          ...record,
          actionTaken: actionTaken.trim(),
          downtimeMinutes: Math.round(durRounded),
          remark: remark.trim(),
          sparesJson: serializeMaintenanceSpares(spares),
          spareCostTotal: totalSpareCost,
          workflowStage: 'ACCEPTANCE',
          status: 'IN_REPAIR',
          endTime: nowDisplayDateTime(),
        },
        spares
      );
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to submit handover completion.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <Modal
        open={Boolean(record)}
        onClose={() => !saving && onClose()}
        title={`Complete PM Work: ${record.machineName}`}
        subtitle={`${record.activityName} (${record.frequency}) • Scheduled ${record.scheduleDate}`}
        footer={
          <>
            <button type="button" onClick={onClose} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">
              Cancel
            </button>
            <SaveActionButton saving={saving} label="Submit for Production Acceptance" onClick={handleSave} />
          </>
        }
      >
        <InlineFormError message={error} />
        <TextAreaField
          label="Checklist & Work Completed *"
          value={actionTaken}
          onChange={(v) => {
            setError(null);
            setActionTaken(v);
          }}
          rows={2}
        />
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Field
            label="Duration (min) *"
            value={durationMins}
            onChange={(v) => {
              setError(null);
              setDurationMins(v);
            }}
            type="number"
          />
          <div className="sm:col-span-2">
            <Field label="Handover Remark" value={remark} onChange={setRemark} />
          </div>
        </div>
        <SparesEditorPanel
          spares={spares}
          onChange={(next) => {
            setError(null);
            setSpares(next);
          }}
          onQuickAddSpare={(q) => setQuickAdd({ type: 'SUB_ITEM', defaultItemType: 'CONSUMABLE', initialQuery: q })}
        />
      </Modal>

      <ItemQuickAddModal
        target={quickAdd}
        onClose={() => setQuickAdd(null)}
        onCreated={(created) => {
          setSpares((prev) => [...prev, { itemName: created, qty: 1, uom: 'NOS', source: 'PURCHASE_INDENT', synced: false }]);
        }}
      />
    </>
  );
};
