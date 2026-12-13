import React, { useMemo, useState } from 'react';
import { Edit2, Shield, Trash2, UserCheck, UserX } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { FIRESTORE_COLLECTIONS, type EmployeeRecord, type ItemRecord, type PurchaseDocRecord, type StoreTxnRecord, type WorkspaceMember } from '../types/erp';

// ---------------- ITEM MASTER & BOMs ----------------
export const ItemMasterView: React.FC = () => {
  const { items, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [tab, setTab] = useState<ItemRecord['itemType']>('FINISH_GOODS');
  const [editing, setEditing] = useState<ItemRecord | null>(null);
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [itemCode, setItemCode] = useState('');
  const [itemName, setItemName] = useState('');
  const [category, setCategory] = useState('');
  const [materialGrade, setMaterialGrade] = useState('A105');
  const [uom, setUom] = useState('NOS');
  const [hsnCode, setHsnCode] = useState('84818030');
  const [gstPercent, setGstPercent] = useState('18');
  const [price, setPrice] = useState('0');
  const [weightKg, setWeightKg] = useState('0');
  const [minStockQty, setMinStockQty] = useState('0');
  const [stockQty, setStockQty] = useState('0');
  const [bomSummary, setBomSummary] = useState('');

  const openModal = (it: ItemRecord | null) => {
    setEditing(it);
    setItemCode(it?.itemCode || '');
    setItemName(it?.itemName || '');
    setCategory(it?.category || '');
    setMaterialGrade(it?.materialGrade || 'A105');
    setUom(it?.uom || 'NOS');
    setHsnCode(it?.hsnCode || '84818030');
    setGstPercent(String(it?.gstPercent ?? 18));
    setPrice(String(it?.price ?? 0));
    setWeightKg(String(it?.weightKg ?? 0));
    setMinStockQty(String(it?.minStockQty ?? 0));
    setStockQty(String(it?.stockQty ?? 0));
    setBomSummary(it?.bomSummary || '');
    setFormError(null);
    setOpen(true);
  };

  const rows = useMemo(() => items.filter((i) => i.itemType === tab), [items, tab]);
  const cols: ColumnDef<ItemRecord>[] = [
    { key: 'itemCode', label: 'Item Code', mono: true, accessor: (r) => r.itemCode || '-' },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.itemName },
    { key: 'materialGrade', label: 'Grade', accessor: (r) => r.materialGrade || '-' },
    { key: 'hsnCode', label: 'HSN', mono: true, accessor: (r) => r.hsnCode || '-' },
    { key: 'uom', label: 'UOM', accessor: (r) => r.uom },
    { key: 'stockQty', label: 'Stock', align: 'right', accessor: (r) => r.stockQty },
    { key: 'minStockQty', label: 'Min Stock', align: 'right', accessor: (r) => r.minStockQty },
    { key: 'price', label: 'Rate (INR)', align: 'right', accessor: (r) => r.price.toFixed(2) },
  ];

  const types: Array<[ItemRecord['itemType'], string]> = [
    ['FINISH_GOODS', 'Finish Goods'],
    ['RAW_MATERIAL', 'Raw Material'],
    ['SEMI_FINISH', 'Semi Finish'],
    ['CONSUMABLE', 'Consumable'],
    ['PACKING_MATERIAL', 'Packing Material'],
    ['PRODUCT_GROUP', 'Product Group'],
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-1.5">
        {types.map(([id, label]) => (
          <button
            key={id}
            type="button"
            onClick={() => setTab(id)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${
              tab === id
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            {label} ({items.filter((i) => i.itemType === id).length})
          </button>
        ))}
      </div>

      <DataGrid
        rows={rows}
        columns={cols}
        addLabel={canWrite ? 'Add Item' : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) =>
          exportToCsv(
            `GVPL_Items_${tab}.csv`,
            cols.map((c) => c.label),
            f.map((r) => cols.map((c) => c.accessor(r)))
          )
        }
        renderActions={(row) => (
          <div className="flex gap-1">
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600 dark:text-amber-300">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button
                type="button"
                onClick={() => {
                  if (window.confirm(`Delete item "${row.itemName}"?`)) {
                    void deleteRecord(FIRESTORE_COLLECTIONS.ITEMS, row.id, 'Item Master', row.itemName);
                  }
                }}
                className="p-1.5 rounded-full bg-rose-500/15 text-rose-600 dark:text-rose-300"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Add'} Item (${tab.replace('_', ' ')})`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Cancel
            </button>
            <SaveActionButton
              saving={saving}
              label="Save Item"
              onClick={async () => {
                if (saving) return;
                if (!itemName.trim()) {
                  const msg = 'Item Name is required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.ITEMS,
                    editing?.id || null,
                    {
                      itemType: editing?.itemType || tab,
                      itemCode: itemCode.trim().toUpperCase(),
                      itemName: itemName.trim(),
                      category: category.trim(),
                      groupName: editing?.groupName || '',
                      materialGrade: materialGrade.trim(),
                      uom: uom.trim() || 'NOS',
                      hsnCode: hsnCode.trim(),
                      gstPercent: Number(gstPercent) || 18,
                      price: Number(price) || 0,
                      weightKg: Number(weightKg) || 0,
                      minStockQty: Number(minStockQty) || 0,
                      stockQty: Number(stockQty) || 0,
                      wipQty: editing?.wipQty || 0,
                      demandQty: editing?.demandQty || 0,
                      poQty: editing?.poQty || 0,
                      pendingQcQty: editing?.pendingQcQty || 0,
                      mfgStatus: editing?.mfgStatus || 'Regular',
                      makeBrand: editing?.makeBrand || '',
                      packingType: editing?.packingType || 'Box',
                      bomSummary: bomSummary.trim(),
                      remark: editing?.remark || '',
                    },
                    'Item Master',
                    itemName.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save item.');
                } finally {
                  setSaving(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={formError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Item Code" value={itemCode} onChange={setItemCode} mono />
          <Field label="Item Name *" value={itemName} onChange={setItemName} />
          <Field label="Category" value={category} onChange={setCategory} />
          <Field label="Material Grade" value={materialGrade} onChange={setMaterialGrade} />
          <Field label="UOM *" value={uom} onChange={setUom} />
          <Field label="HSN Code" value={hsnCode} onChange={setHsnCode} mono />
          <Field label="GST %" value={gstPercent} onChange={setGstPercent} type="number" />
          <Field label="Unit Price (INR)" value={price} onChange={setPrice} type="number" />
          <Field label="Weight (Kg)" value={weightKg} onChange={setWeightKg} type="number" />
          <Field label="Current Stock Qty" value={stockQty} onChange={setStockQty} type="number" />
          <Field label="Min Stock Alert Qty" value={minStockQty} onChange={setMinStockQty} type="number" />
        </div>
        <TextAreaField label="BOM Summary / Specifications" value={bomSummary} onChange={setBomSummary} rows={2} />
      </Modal>
    </div>
  );
};

// ---------------- USER MASTER & RBAC ----------------
export const UserMasterView: React.FC = () => {
  const { employees, members, isAdmin, saveRecord, deleteRecord, approveOrUpdateMember, notify } = useErp();
  const [tab, setTab] = useState<'RBAC' | 'EMPLOYEES'>('RBAC');
  const [empOpen, setEmpOpen] = useState(false);
  const [editingEmp, setEditingEmp] = useState<EmployeeRecord | null>(null);
  const [savingEmp, setSavingEmp] = useState(false);
  const [empError, setEmpError] = useState<string | null>(null);
  const [empCode, setEmpCode] = useState('');
  const [empName, setEmpName] = useState('');
  const [department, setDepartment] = useState('Production');
  const [designation, setDesignation] = useState('Engineer');
  const [shift, setShift] = useState('Day Shift');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');

  const openEmp = (e: EmployeeRecord | null) => {
    setEditingEmp(e);
    setEmpCode(e?.empCode || `EMP-${String(employees.length + 1).padStart(3, '0')}`);
    setEmpName(e?.name || '');
    setDepartment(e?.department || 'Production');
    setDesignation(e?.designation || 'Engineer');
    setShift(e?.shift || 'Day Shift');
    setPhone(e?.phone || '');
    setEmail(e?.email || '');
    setEmpError(null);
    setEmpOpen(true);
  };

  const empCols: ColumnDef<EmployeeRecord>[] = [
    { key: 'empCode', label: 'Emp Code', mono: true, accessor: (r) => r.empCode },
    { key: 'name', label: 'Employee Name', accessor: (r) => r.name },
    { key: 'department', label: 'Department', accessor: (r) => r.department },
    { key: 'designation', label: 'Designation', accessor: (r) => r.designation },
    { key: 'shift', label: 'Shift', accessor: (r) => r.shift },
    { key: 'phone', label: 'Phone', mono: true, accessor: (r) => r.phone || '-' },
    { key: 'active', label: 'Status', accessor: (r) => (r.active ? 'ACTIVE' : 'INACTIVE'), render: (r) => <StatusBadge label={r.active ? 'ACTIVE' : 'INACTIVE'} /> },
  ];

  const sortedMembers = useMemo(
    () => [...members].sort((a, b) => Number(a.active) - Number(b.active)),
    [members]
  );

  return (
    <div className="space-y-4">
      <div className="flex gap-2">
        <button
          type="button"
          onClick={() => setTab('RBAC')}
          className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
            tab === 'RBAC'
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Cloud Access &amp; Approvals ({members.length})
        </button>
        <button
          type="button"
          onClick={() => setTab('EMPLOYEES')}
          className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
            tab === 'EMPLOYEES'
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Employee Master ({employees.length})
        </button>
      </div>

      {tab === 'RBAC' ? (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
          {sortedMembers.map((m) => (
            <div key={m.id} className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
              <div className="flex items-start justify-between gap-2">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <span className={`w-2.5 h-2.5 rounded-full ${m.online ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                    <span className="font-bold text-sm text-[var(--gvpl-text)] truncate">{m.displayName}</span>
                  </div>
                  <div className="font-mono text-xs text-[var(--gvpl-text-sec)] truncate">{m.email}</div>
                  <div className="text-[11px] text-[var(--gvpl-text-meta)] mt-0.5">Last seen: {m.lastSeenText || '-'}</div>
                </div>
                <div className="flex flex-col items-end gap-1">
                  <StatusBadge label={m.active ? 'ACTIVE' : 'PENDING'} />
                  <StatusBadge label={m.role} />
                </div>
              </div>

              {isAdmin && m.email.toLowerCase() !== 'boomku3@gmail.com' && (
                <div className="pt-2 border-t border-[var(--gvpl-border)] flex flex-wrap items-center gap-2">
                  <select
                    value={m.role}
                    onChange={(e) => void approveOrUpdateMember(m, e.target.value as WorkspaceMember['role'], e.target.value !== 'pending')}
                    className="px-2.5 py-1.5 text-xs rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
                  >
                    {['pending', 'viewer', 'operator', 'qc', 'staff', 'manager', 'admin'].map((r) => (
                      <option key={r} value={r}>
                        Role: {r.toUpperCase()}
                      </option>
                    ))}
                  </select>
                  {!m.active ? (
                    <button
                      type="button"
                      onClick={() => void approveOrUpdateMember(m, m.role === 'pending' ? 'staff' : m.role, true)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-emerald-600 text-white text-xs font-semibold hover:bg-emerald-700"
                    >
                      <UserCheck className="w-3.5 h-3.5" /> Approve Staff
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={() => void approveOrUpdateMember(m, 'pending', false)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded border border-rose-300 text-rose-600 dark:text-rose-300 text-xs font-semibold"
                    >
                      <UserX className="w-3.5 h-3.5" /> Suspend
                    </button>
                  )}
                </div>
              )}
              {m.email.toLowerCase() === 'boomku3@gmail.com' && (
                <div className="pt-2 border-t border-[var(--gvpl-border)] text-[11px] text-[var(--gvpl-accent)] font-medium flex items-center gap-1.5">
                  <Shield className="w-3.5 h-3.5" /> Primary Bootstrapped Workspace Administrator
                </div>
              )}
            </div>
          ))}
        </div>
      ) : (
        <DataGrid
          rows={employees}
          columns={empCols}
          addLabel={isAdmin ? 'Add Employee' : undefined}
          onAdd={isAdmin ? () => openEmp(null) : undefined}
          onExport={(f) =>
            exportToCsv(
              'GVPL_Employees.csv',
              empCols.map((c) => c.label),
              f.map((r) => empCols.map((c) => c.accessor(r)))
            )
          }
          renderActions={
            isAdmin
              ? (row) => (
                  <div className="flex gap-1">
                    <button type="button" onClick={() => openEmp(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                      <Edit2 className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        if (window.confirm(`Delete employee "${row.name}"?`)) {
                          void deleteRecord(FIRESTORE_COLLECTIONS.EMPLOYEES, row.id, 'User Master', row.name);
                        }
                      }}
                      className="p-1.5 rounded-full bg-rose-500/15 text-rose-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                )
              : undefined
          }
        />
      )}

      <Modal
        open={empOpen}
        onClose={() => !savingEmp && setEmpOpen(false)}
        title={`${editingEmp ? 'Update' : 'Add'} Employee`}
        footer={
          <>
            <button type="button" disabled={savingEmp} onClick={() => setEmpOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">
              Cancel
            </button>
            <SaveActionButton
              saving={savingEmp}
              label="Save Employee"
              onClick={async () => {
                if (savingEmp) return;
                if (!empName.trim() || !empCode.trim()) {
                  const msg = 'Employee Code and Full Name are required.';
                  setEmpError(msg);
                  notify(msg, 'error');
                  return;
                }
                if (!department.trim() || !designation.trim()) {
                  const msg = 'Department and Designation are required.';
                  setEmpError(msg);
                  notify(msg, 'error');
                  return;
                }
                setEmpError(null);
                setSavingEmp(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.EMPLOYEES,
                    editingEmp?.id || null,
                    {
                      empCode: empCode.trim(),
                      name: empName.trim(),
                      category: editingEmp?.category || 'Office Staff',
                      department: department.trim(),
                      designation: designation.trim(),
                      shift,
                      phone: phone.trim(),
                      emergencyContact: editingEmp?.emergencyContact || '',
                      email: email.trim(),
                      joiningDate: editingEmp?.joiningDate || todayIsoDate(),
                      gender: editingEmp?.gender || 'Male',
                      address: editingEmp?.address || '',
                      active: editingEmp?.active ?? true,
                      linkedUid: editingEmp?.linkedUid || '',
                      role: editingEmp?.role || 'staff',
                      permissions: editingEmp?.permissions || {},
                    },
                    'User Master',
                    empName.trim()
                  );
                  setEmpOpen(false);
                } catch (err) {
                  setEmpError(err instanceof Error ? err.message : 'Failed to save employee.');
                } finally {
                  setSavingEmp(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={empError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Employee Code *" value={empCode} onChange={setEmpCode} mono />
          <Field label="Full Name *" value={empName} onChange={setEmpName} />
          <Field label="Department *" value={department} onChange={setDepartment} />
          <Field label="Designation *" value={designation} onChange={setDesignation} />
          <SelectField label="Shift" value={shift} options={['Day Shift', 'Night Shift', 'General']} onChange={setShift} />
          <Field label="Phone" value={phone} onChange={setPhone} mono />
          <Field label="Email" value={email} onChange={setEmail} type="email" />
        </div>
      </Modal>
    </div>
  );
};

// ---------------- PURCHASE (INDENT / RFQ / PO) ----------------
export const PurchaseView: React.FC = () => {
  const { purchaseDocs, parties, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [tab, setTab] = useState<PurchaseDocRecord['docType']>('PO');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<PurchaseDocRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [docNo, setDocNo] = useState('');
  const [docDate, setDocDate] = useState(todayIsoDate());
  const [partyName, setPartyName] = useState('');
  const [itemName, setItemName] = useState('');
  const [orderQty, setOrderQty] = useState('10');
  const [rate, setRate] = useState('0');
  const [status, setStatus] = useState<PurchaseDocRecord['status']>('PENDING');
  const [remark, setRemark] = useState('');

  const openModal = (p: PurchaseDocRecord | null) => {
    setEditing(p);
    setDocNo(p?.docNo || `${tab}/26-27/${String(purchaseDocs.length + 1).padStart(3, '0')}`);
    setDocDate(p?.docDate || todayIsoDate());
    setPartyName(p?.partyName || parties.find((x) => x.partyType === 'SUPPLIER')?.companyName || '');
    setItemName(p?.itemName || '');
    setOrderQty(String(p?.orderQty ?? 10));
    setRate(String(p?.rate ?? 0));
    setStatus(p?.status || 'PENDING');
    setRemark(p?.remark || '');
    setFormError(null);
    setOpen(true);
  };

  const rows = useMemo(() => purchaseDocs.filter((p) => p.docType === tab), [purchaseDocs, tab]);
  const cols: ColumnDef<PurchaseDocRecord>[] = [
    { key: 'docNo', label: 'Doc No.', mono: true, accessor: (r) => r.docNo },
    { key: 'docDate', label: 'Date', mono: true, accessor: (r) => r.docDate },
    { key: 'partyName', label: 'Supplier', accessor: (r) => r.partyName || '-' },
    { key: 'itemName', label: 'Item', accessor: (r) => r.itemName },
    { key: 'orderQty', label: 'Qty', align: 'right', accessor: (r) => r.orderQty },
    { key: 'netAmount', label: 'Net Amt (INR)', align: 'right', accessor: (r) => r.netAmount.toFixed(2) },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  return (
    <div className="space-y-4">
      <div className="flex gap-1.5">
        {(['INDENT', 'RFQ', 'PO'] as const).map((t) => (
          <button
            key={t}
            type="button"
            onClick={() => setTab(t)}
            className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
              tab === t
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            {t} ({purchaseDocs.filter((p) => p.docType === t).length})
          </button>
        ))}
      </div>

      <DataGrid
        rows={rows}
        columns={cols}
        addLabel={canWrite ? `New ${tab}` : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv(`GVPL_${tab}.csv`, cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <div className="flex gap-1">
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button type="button" onClick={() => window.confirm(`Delete ${row.docNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, row.id, 'Purchase', row.docNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Create'} Purchase ${tab}`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label={`Save ${tab}`}
              onClick={async () => {
                if (saving) return;
                if (!docNo.trim() || !itemName.trim()) {
                  const msg = 'Document No and Item Name are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const safeDate = docDate.trim() || todayIsoDate();
                const qty = Number(orderQty) || 0;
                const rt = Number(rate) || 0;
                const sub = qty * rt;
                const net = sub * 1.18;
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
                    editing?.id || null,
                    {
                      docType: editing?.docType || tab,
                      docNo: docNo.trim(),
                      docDate: safeDate,
                      deliveryDate: editing?.deliveryDate || safeDate,
                      partyName: partyName.trim(),
                      gstin: editing?.gstin || '',
                      refNo: editing?.refNo || '',
                      itemName: itemName.trim(),
                      uom: editing?.uom || 'NOS',
                      orderQty: qty,
                      receiveQty: editing?.receiveQty || 0,
                      pendingQty: Math.max(0, qty - (editing?.receiveQty || 0)),
                      rate: rt,
                      discount: 0,
                      cgstPercent: 9,
                      sgstPercent: 9,
                      igstPercent: 0,
                      tcsAmount: 0,
                      tdsAmount: 0,
                      roundOff: 0,
                      subTotal: sub,
                      netAmount: net,
                      leadTimeDays: 7,
                      moq: 1,
                      status,
                      lineItemsText: editing?.lineItemsText || '',
                      remark: remark.trim(),
                    },
                    'Purchase',
                    docNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : `Failed to save ${tab}.`);
                } finally {
                  setSaving(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={formError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Document No. *" value={docNo} onChange={setDocNo} mono />
          <Field label="Date *" value={docDate} onChange={setDocDate} type="date" />
          <Field label="Supplier Name" value={partyName} onChange={setPartyName} />
          <Field label="Item Description *" value={itemName} onChange={setItemName} />
          <Field label="Order Qty" value={orderQty} onChange={setOrderQty} type="number" />
          <Field label="Rate (INR)" value={rate} onChange={setRate} type="number" />
          <SelectField label="Status" value={status} options={['PENDING', 'QUOTATION_RECEIVED', 'APPROVED', 'COMPLETED', 'SHORT_CLOSE', 'REJECTED']} onChange={(v) => setStatus(v as PurchaseDocRecord['status'])} />
        </div>
        <TextAreaField label="Remark" value={remark} onChange={setRemark} rows={2} />
      </Modal>
    </div>
  );
};

// ---------------- STORE & INVENTORY ----------------
export const StoreView: React.FC = () => {
  const { storeTxns, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [tab, setTab] = useState<StoreTxnRecord['txnType']>('GRN');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<StoreTxnRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [docNo, setDocNo] = useState('');
  const [txnDate, setTxnDate] = useState(todayIsoDate());
  const [partyName, setPartyName] = useState('');
  const [itemName, setItemName] = useState('');
  const [location, setLocation] = useState('Main Store');
  const [rack, setRack] = useState('RM A-1');
  const [heatBatchNo, setHeatBatchNo] = useState('');
  const [qty, setQty] = useState('1');

  const openModal = (s: StoreTxnRecord | null) => {
    setEditing(s);
    setDocNo(s?.docNo || `${tab}/${String(storeTxns.length + 1).padStart(4, '0')}`);
    setTxnDate(s?.txnDate || todayIsoDate());
    setPartyName(s?.partyName || '');
    setItemName(s?.itemName || '');
    setLocation(s?.location || 'Main Store');
    setRack(s?.rack || 'RM A-1');
    setHeatBatchNo(s?.heatBatchNo || '');
    setQty(String(s?.qty ?? 1));
    setFormError(null);
    setOpen(true);
  };

  const rows = useMemo(() => storeTxns.filter((t) => t.txnType === tab), [storeTxns, tab]);
  const cols: ColumnDef<StoreTxnRecord>[] = [
    { key: 'docNo', label: 'Doc No.', mono: true, accessor: (r) => r.docNo },
    { key: 'txnDate', label: 'Date', mono: true, accessor: (r) => r.txnDate },
    { key: 'itemName', label: 'Item', accessor: (r) => r.itemName },
    { key: 'partyName', label: 'Party / Dept', accessor: (r) => r.partyName || r.issuedTo || '-' },
    { key: 'heatBatchNo', label: 'Heat / Batch', mono: true, accessor: (r) => r.heatBatchNo || '-' },
    { key: 'location', label: 'Location / Rack', accessor: (r) => `${r.location} (${r.rack})` },
    { key: 'qty', label: 'Qty', align: 'right', accessor: (r) => r.qty },
  ];

  const tabs: Array<[StoreTxnRecord['txnType'], string]> = [
    ['GRN', 'GRN Inward'],
    ['RM_ISSUE', 'RM Issue'],
    ['TOOL_ISSUE', 'Tool Issue'],
    ['OUT_CHALLAN', 'Out Challan'],
    ['MANUAL_REJECTION', 'Manual Rejection'],
    ['OPENING_STOCK', 'Opening Stock'],
    ['STOCK_VERIFICATION', 'Stock Verification'],
    ['STORE_LOCATION', 'Locations'],
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-1.5">
        {tabs.map(([id, label]) => (
          <button
            key={id}
            type="button"
            onClick={() => setTab(id)}
            className={`px-3 py-1.5 text-xs font-semibold rounded-md border ${
              tab === id
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            {label} ({storeTxns.filter((t) => t.txnType === id).length})
          </button>
        ))}
      </div>

      <DataGrid
        rows={rows}
        columns={cols}
        addLabel={canWrite ? `New ${tab.replace('_', ' ')}` : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv(`GVPL_Store_${tab}.csv`, cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <div className="flex gap-1">
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button type="button" onClick={() => window.confirm(`Delete ${row.docNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, row.id, 'Store', row.docNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Log'} Store Transaction (${tab.replace('_', ' ')})`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label="Save Transaction"
              onClick={async () => {
                if (saving) return;
                if (!docNo.trim() || !itemName.trim()) {
                  const msg = 'Doc No and Item Name are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
                    editing?.id || null,
                    {
                      txnType: editing?.txnType || tab,
                      docNo: docNo.trim(),
                      txnDate: txnDate.trim() || todayIsoDate(),
                      partyName: partyName.trim(),
                      poNo: editing?.poNo || '',
                      prcNo: editing?.prcNo || '',
                      challanInvNo: editing?.challanInvNo || '',
                      itemName: itemName.trim(),
                      itemCategory: editing?.itemCategory || '',
                      location: location.trim(),
                      rack: rack.trim(),
                      heatBatchNo: heatBatchNo.trim(),
                      qty: Number(qty) || 0,
                      stockBefore: editing?.stockBefore || 0,
                      price: editing?.price || 0,
                      returnable: editing?.returnable || false,
                      finalStore: editing?.finalStore || false,
                      issuedTo: editing?.issuedTo || '',
                      status: editing?.status || 'COMPLETED',
                      remark: editing?.remark || '',
                    },
                    'Store',
                    docNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save store transaction.');
                } finally {
                  setSaving(false);
                }
              }}
            />
          </>
        }
      >
        <InlineFormError message={formError} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Field label="Doc No. *" value={docNo} onChange={setDocNo} mono />
          <Field label="Date *" value={txnDate} onChange={setTxnDate} type="date" />
          <Field label="Item Name *" value={itemName} onChange={setItemName} />
          <Field label="Party / Issued To" value={partyName} onChange={setPartyName} />
          <Field label="Heat / Batch No." value={heatBatchNo} onChange={setHeatBatchNo} mono />
          <Field label="Quantity" value={qty} onChange={setQty} type="number" />
          <Field label="Store Location" value={location} onChange={setLocation} />
          <Field label="Rack / Bin" value={rack} onChange={setRack} />
        </div>
      </Modal>
    </div>
  );
};
