import React, { useMemo, useState } from 'react';
import { Edit2, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { FIRESTORE_COLLECTIONS, type StoreTxnRecord } from '../types/erp';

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
