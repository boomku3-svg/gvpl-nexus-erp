import React, { useMemo, useState } from 'react';
import { CheckCircle2, ClipboardCheck, Plus, Printer, Recycle, ShieldCheck, Trash2, XCircle } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { buildGatePassHtml, fmtInr, openPrintHtmlWindow, todayDisplayDate } from '../lib/phase4Engines';
import { FIRESTORE_COLLECTIONS, type GateAndAuditRecord } from '../types/erp';

export const StorePhase4Tab: React.FC<{
  mode: 'GATE_CONTROL' | 'PHYSICAL_AUDIT' | 'SCRAP_REGISTER';
}> = ({ mode }) => {
  const {
    gateAndAuditRecords,
    items,
    parties,
    companyInfo,
    financialYear,
    isAdmin,
    canWrite,
    canDeleteModule,
    saveRecord,
    approveStockAudit,
    deleteRecord,
  } = useErp();

  const canDelete = canDeleteModule('Store');
  const [search, setSearch] = useState('');
  const [gateFilter, setGateFilter] = useState('ALL');
  const [modalOpen, setModalOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const [recordType, setRecordType] = useState<GateAndAuditRecord['recordType']>(
    mode === 'PHYSICAL_AUDIT' ? 'STOCK_AUDIT' : mode === 'SCRAP_REGISTER' ? 'SCRAP_REGISTER' : 'RGP'
  );
  const [partyName, setPartyName] = useState('');
  const [vehicleNo, setVehicleNo] = useState('');
  const [driverName, setDriverName] = useState('');
  const [driverPhone, setDriverPhone] = useState('');
  const [refDocNo, setRefDocNo] = useState('');
  const [itemName, setItemName] = useState('');
  const [alloyGrade, setAlloyGrade] = useState('SS 304');
  const [qty, setQty] = useState('1');
  const [uom, setUom] = useState('NOS');
  const [expectedReturnDate, setExpectedReturnDate] = useState('');
  const [systemQty, setSystemQty] = useState('0');
  const [physicalQty, setPhysicalQty] = useState('0');
  const [grossWt, setGrossWt] = useState('0');
  const [tareWt, setTareWt] = useState('0');
  const [ratePerUnit, setRatePerUnit] = useState('0');
  const [remark, setRemark] = useState('');

  const openCreate = () => {
    setErr(null);
    setRecordType(mode === 'PHYSICAL_AUDIT' ? 'STOCK_AUDIT' : mode === 'SCRAP_REGISTER' ? 'SCRAP_REGISTER' : 'RGP');
    setPartyName('');
    setVehicleNo('');
    setDriverName('');
    setDriverPhone('');
    setRefDocNo('');
    setItemName('');
    setAlloyGrade('SS 304');
    setQty('1');
    setUom('NOS');
    setExpectedReturnDate('');
    setSystemQty('0');
    setPhysicalQty('0');
    setGrossWt('0');
    setTareWt('0');
    setRatePerUnit('0');
    setRemark('');
    setModalOpen(true);
  };

  const q = search.trim().toLowerCase();

  const filtered = useMemo(() => {
    return gateAndAuditRecords.filter((r) => {
      if (mode === 'PHYSICAL_AUDIT' && r.recordType !== 'STOCK_AUDIT') return false;
      if (mode === 'SCRAP_REGISTER' && r.recordType !== 'SCRAP_REGISTER') return false;
      if (mode === 'GATE_CONTROL') {
        if (!['GATE_INWARD', 'GATE_OUTWARD', 'VISITOR', 'RGP', 'NRGP'].includes(r.recordType)) return false;
        if (gateFilter !== 'ALL' && r.recordType !== gateFilter) return false;
      }
      if (!q) return true;
      return `${r.docNo} ${r.partyName} ${r.itemName} ${r.vehicleNo} ${r.alloyGrade} ${r.approvalStatus}`
        .toLowerCase()
        .includes(q);
    });
  }, [gateAndAuditRecords, mode, gateFilter, q]);

  const handleSave = async () => {
    if (saving) return;
    if ((mode === 'PHYSICAL_AUDIT' || mode === 'SCRAP_REGISTER') && !itemName.trim()) {
      setErr('Item / Scrap description is required.');
      return;
    }
    if (mode === 'GATE_CONTROL' && !partyName.trim() && !driverName.trim()) {
      setErr('Party / Visitor / Driver name is required.');
      return;
    }
    setErr(null);
    setSaving(true);
    try {
      const pref =
        recordType === 'GATE_INWARD'
          ? 'GIN'
          : recordType === 'GATE_OUTWARD'
            ? 'GOUT'
            : recordType === 'VISITOR'
              ? 'VIS'
              : recordType === 'NRGP'
                ? 'NRGP'
                : recordType === 'STOCK_AUDIT'
                  ? 'AUD'
                  : recordType === 'SCRAP_REGISTER'
                    ? 'SCR'
                    : 'RGP';
      const prefixTag = `${pref}/${financialYear}/`;
      const maxSeq = gateAndAuditRecords.reduce((max, r) => {
        if (!r.docNo?.startsWith(prefixTag)) return max;
        const m = r.docNo.match(/(\d+)$/);
        return Math.max(max, m ? Number(m[1]) : 0);
      }, 0);
      const docNo = `${prefixTag}${String(maxSeq + 1).padStart(3, '0')}`;
      const g = Number(grossWt) || 0;
      const tr = Number(tareWt) || 0;
      const net = Math.max(0, g - tr);
      const rate = Number(ratePerUnit) || 0;
      const sysQ = Number(systemQty) || 0;
      const phyQ = Number(physicalQty) || 0;
      const now = new Date();
      const timeNow = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;

      await saveRecord(
        FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
        null,
        {
          recordType,
          docNo,
          entryDate: todayDisplayDate(),
          entryTime: timeNow,
          partyName: partyName.trim(),
          vehicleNo: vehicleNo.trim().toUpperCase(),
          driverName: driverName.trim(),
          driverPhone: driverPhone.trim(),
          lrNo: '',
          refDocNo: refDocNo.trim(),
          itemName: itemName.trim(),
          alloyGrade: alloyGrade.trim(),
          qty: Number(qty) || 0,
          uom: uom.trim() || 'NOS',
          grossWeightKg: g,
          tareWeightKg: tr,
          netWeightKg: net,
          ratePerUnit: rate,
          totalValue: recordType === 'SCRAP_REGISTER' ? net * rate : 0,
          expectedReturnDate: expectedReturnDate.trim(),
          actualReturnDate: '',
          systemQty: sysQ,
          physicalQty: phyQ,
          varianceQty: phyQ - sysQ,
          approvalStatus: recordType === 'STOCK_AUDIT' ? 'PENDING' : 'NA',
          approvedBy: '',
          status: 'OPEN',
          remark: remark.trim(),
        },
        'Store & Gate',
        docNo
      );
      setModalOpen(false);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Save failed.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        <div className="flex flex-wrap items-center gap-2">
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search doc no, party, vehicle, item..."
            className="px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] w-64"
          />
          {mode === 'GATE_CONTROL' && (
            <div className="flex flex-wrap gap-1">
              {[
                ['ALL', 'All'],
                ['RGP', 'RGP'],
                ['NRGP', 'NRGP'],
                ['GATE_INWARD', 'Gate In'],
                ['GATE_OUTWARD', 'Gate Out'],
                ['VISITOR', 'Visitors'],
              ].map(([id, lbl]) => (
                <button
                  key={id}
                  type="button"
                  onClick={() => setGateFilter(id)}
                  className={`px-2.5 py-1 rounded text-[11px] font-semibold border ${
                    gateFilter === id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-bg)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>
          )}
        </div>
        {canWrite && (
          <button
            type="button"
            onClick={openCreate}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
          >
            <Plus className="w-3.5 h-3.5" />
            {mode === 'PHYSICAL_AUDIT' ? 'Submit Stock Audit' : mode === 'SCRAP_REGISTER' ? 'Log Metal Scrap' : 'New Gate / RGP Entry'}
          </button>
        )}
      </div>

      {mode === 'PHYSICAL_AUDIT' && (
        <div className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3.5 py-2 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2">
          <ShieldCheck className="w-4 h-4 shrink-0" />
          <span>
            <strong>Zero-Trust Inventory Control:</strong> Store staff submit physical counts as <b>PENDING</b>. Only GVPL Admin can Approve &amp; post Stock Adjustments.
          </span>
        </div>
      )}

      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
              {mode === 'PHYSICAL_AUDIT' ? (
                <tr>
                  <th className="px-3 py-2 text-left">Audit No / Date</th>
                  <th className="px-3 py-2 text-left">Store Item</th>
                  <th className="px-3 py-2 text-right">System</th>
                  <th className="px-3 py-2 text-right">Physical</th>
                  <th className="px-3 py-2 text-right">Variance</th>
                  <th className="px-3 py-2 text-center">Admin Approval</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              ) : mode === 'SCRAP_REGISTER' ? (
                <tr>
                  <th className="px-3 py-2 text-left">Scrap No / Date</th>
                  <th className="px-3 py-2 text-left">Alloy &amp; Description</th>
                  <th className="px-3 py-2 text-left">Buyer / Vehicle</th>
                  <th className="px-3 py-2 text-right">Gross / Tare</th>
                  <th className="px-3 py-2 text-right">Net Wt (Kg)</th>
                  <th className="px-3 py-2 text-right">Total Value</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              ) : (
                <tr>
                  <th className="px-3 py-2 text-left">Pass / Type</th>
                  <th className="px-3 py-2 text-left">Party / Visitor &amp; Vehicle</th>
                  <th className="px-3 py-2 text-left">Material / Qty</th>
                  <th className="px-3 py-2 text-left">Return Due</th>
                  <th className="px-3 py-2 text-center">Status</th>
                  <th className="px-3 py-2 text-right">Actions</th>
                </tr>
              )}
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                    No records found in this section.
                  </td>
                </tr>
              ) : mode === 'PHYSICAL_AUDIT' ? (
                filtered.map((r) => (
                  <tr key={r.id}>
                    <td className="px-3 py-2 font-mono">{r.docNo} • {r.entryDate}</td>
                    <td className="px-3 py-2 font-semibold">{r.itemName}</td>
                    <td className="px-3 py-2 text-right font-mono">{r.systemQty} {r.uom}</td>
                    <td className="px-3 py-2 text-right font-mono font-bold">{r.physicalQty} {r.uom}</td>
                    <td className={`px-3 py-2 text-right font-mono font-bold ${r.varianceQty >= 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
                      {r.varianceQty >= 0 ? `+${r.varianceQty}` : r.varianceQty} {r.uom}
                    </td>
                    <td className="px-3 py-2 text-center">
                      <StatusBadge label={r.approvalStatus} />
                      {r.approvedBy && <div className="text-[10px] text-[var(--gvpl-text-meta)]">{r.approvedBy}</div>}
                    </td>
                    <td className="px-3 py-2 text-right">
                      {isAdmin && r.approvalStatus === 'PENDING' && (
                        <div className="inline-flex gap-1">
                          <button
                            type="button"
                            onClick={() => void approveStockAudit(r, true)}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold"
                          >
                            <CheckCircle2 className="w-3 h-3" /> Approve
                          </button>
                          <button
                            type="button"
                            onClick={() => void approveStockAudit(r, false)}
                            className="inline-flex items-center gap-1 px-2 py-1 rounded border border-rose-400 text-rose-600 text-[11px] font-semibold"
                          >
                            <XCircle className="w-3 h-3" /> Reject
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))
              ) : mode === 'SCRAP_REGISTER' ? (
                filtered.map((r) => (
                  <tr key={r.id}>
                    <td className="px-3 py-2 font-mono">{r.docNo} • {r.entryDate}</td>
                    <td className="px-3 py-2">
                      <div className="font-semibold flex items-center gap-1.5">
                        <Recycle className="w-3.5 h-3.5 text-emerald-600" /> {r.itemName}
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">{r.alloyGrade}</div>
                    </td>
                    <td className="px-3 py-2">{r.partyName || '-'} • {r.vehicleNo || '-'}</td>
                    <td className="px-3 py-2 text-right font-mono">{r.grossWeightKg} / {r.tareWeightKg}</td>
                    <td className="px-3 py-2 text-right font-mono font-bold">{r.netWeightKg} Kg</td>
                    <td className="px-3 py-2 text-right font-mono font-bold text-emerald-600">INR {fmtInr(r.totalValue)}</td>
                    <td className="px-3 py-2 text-right">
                      {canDelete && (
                        <button type="button" onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS, r.id, 'Scrap Register', r.docNo)} className="p-1 text-rose-600">
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </td>
                  </tr>
                ))
              ) : (
                filtered.map((r) => (
                  <tr key={r.id}>
                    <td className="px-3 py-2 font-mono">
                      <div className="font-bold text-[var(--gvpl-accent)]">{r.docNo}</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">{r.recordType} • {r.entryDate} {r.entryTime}</div>
                    </td>
                    <td className="px-3 py-2">
                      <div className="font-semibold">{r.partyName || r.driverName || '-'}</div>
                      <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{r.vehicleNo} {r.driverPhone ? `• ${r.driverPhone}` : ''}</div>
                    </td>
                    <td className="px-3 py-2">{r.itemName || '-'} ({r.qty} {r.uom})</td>
                    <td className="px-3 py-2 font-mono">{r.expectedReturnDate || '-'}</td>
                    <td className="px-3 py-2 text-center"><StatusBadge label={r.status} /></td>
                    <td className="px-3 py-2 text-right">
                      <div className="inline-flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() => openPrintHtmlWindow(buildGatePassHtml(companyInfo, r))}
                          className="inline-flex items-center gap-1 px-2 py-1 rounded border border-[var(--gvpl-border)] text-[11px] font-semibold"
                        >
                          <Printer className="w-3 h-3" /> PDF
                        </button>
                        {canWrite && r.recordType === 'RGP' && !['RETURNED', 'CLOSED'].includes(r.status) && (
                          <button
                            type="button"
                            onClick={() =>
                              void saveRecord(
                                FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
                                r.id,
                                { ...r, status: 'RETURNED', actualReturnDate: todayDisplayDate() },
                                'Gate Control',
                                r.docNo
                              )
                            }
                            className="px-2 py-1 rounded bg-emerald-600 text-white text-[11px] font-semibold"
                          >
                            Returned
                          </button>
                        )}
                        {canDelete && (
                          <button type="button" onClick={() => void deleteRecord(FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS, r.id, 'Gate Control', r.docNo)} className="p-1 text-rose-600">
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Modal
        open={modalOpen}
        onClose={() => !saving && setModalOpen(false)}
        title={mode === 'PHYSICAL_AUDIT' ? 'Submit Physical Stock Audit' : mode === 'SCRAP_REGISTER' ? 'Log Metal Scrap Entry' : 'Security Gate / RGP / NRGP Entry'}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setModalOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]">Cancel</button>
            <SaveActionButton saving={saving} label="Save Entry" onClick={handleSave} />
          </>
        }
      >
        <div className="space-y-3">
          <InlineFormError message={err} />
          {mode === 'GATE_CONTROL' && (
            <>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <SelectField label="Entry Type" value={recordType} options={['RGP', 'NRGP', 'GATE_INWARD', 'GATE_OUTWARD', 'VISITOR']} onChange={(v) => setRecordType(v as GateAndAuditRecord['recordType'])} />
                <SearchableSelect label="Party / Vendor / Visitor *" value={partyName} options={parties.map((p) => ({ value: p.companyName, label: p.companyName }))} onChange={setPartyName} allowCustom />
              </div>
              <div className="grid grid-cols-3 gap-3">
                <Field label="Vehicle No" value={vehicleNo} onChange={setVehicleNo} mono />
                <Field label="Driver / Visitor" value={driverName} onChange={setDriverName} />
                <Field label="Phone" value={driverPhone} onChange={setDriverPhone} />
              </div>
              <div className="grid grid-cols-3 gap-3">
                <div className="col-span-2">
                  <SearchableSelect label="Material / Tool / Asset" value={itemName} options={items.map((i) => ({ value: i.itemName, label: i.itemName }))} onChange={setItemName} allowCustom />
                </div>
                <Field label="Qty" value={qty} onChange={setQty} type="number" />
              </div>
              <div className="grid grid-cols-3 gap-3">
                <Field label="UOM" value={uom} onChange={setUom} />
                <Field label="Ref Doc / Challan" value={refDocNo} onChange={setRefDocNo} mono />
                {recordType === 'RGP' && <Field label="Due Return Date" value={expectedReturnDate} onChange={setExpectedReturnDate} placeholder="dd-MM-yyyy" />}
              </div>
            </>
          )}
          {mode === 'PHYSICAL_AUDIT' && (
            <>
              <SearchableSelect
                label="Store Item *"
                value={itemName}
                options={items.map((i) => ({ value: i.itemName, label: `${i.itemName} (Sys: ${i.stockQty} ${i.uom})` }))}
                onChange={(v) => {
                  setItemName(v);
                  const found = items.find((i) => i.itemName === v);
                  if (found) {
                    setSystemQty(String(found.stockQty || 0));
                    setUom(found.uom || 'NOS');
                  }
                }}
                allowCustom
              />
              <div className="grid grid-cols-3 gap-3">
                <Field label="System Qty" value={systemQty} onChange={setSystemQty} type="number" />
                <Field label="Physical Count *" value={physicalQty} onChange={setPhysicalQty} type="number" />
                <Field label="UOM" value={uom} onChange={setUom} />
              </div>
            </>
          )}
          {mode === 'SCRAP_REGISTER' && (
            <>
              <div className="grid grid-cols-2 gap-3">
                <SelectField label="Alloy Grade" value={alloyGrade} options={['SS 304', 'SS 316', 'A105 / Carbon Steel', 'WCB / Casting', 'Brass / Bronze', 'Mixed Scrap']} onChange={setAlloyGrade} />
                <Field label="Scrap Description *" value={itemName} onChange={setItemName} />
              </div>
              <div className="grid grid-cols-3 gap-3">
                <Field label="Gross Wt (Kg)" value={grossWt} onChange={setGrossWt} type="number" />
                <Field label="Tare Wt (Kg)" value={tareWt} onChange={setTareWt} type="number" />
                <Field label="Rate / Kg (INR)" value={ratePerUnit} onChange={setRatePerUnit} type="number" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <SearchableSelect label="Scrap Buyer" value={partyName} options={parties.map((p) => ({ value: p.companyName, label: p.companyName }))} onChange={setPartyName} allowCustom />
                <Field label="Vehicle No" value={vehicleNo} onChange={setVehicleNo} mono />
              </div>
            </>
          )}
          <Field label="Remark / Audit Reason" value={remark} onChange={setRemark} />
        </div>
      </Modal>
    </div>
  );
};
