import React, { useState } from 'react';
import { Edit2, Printer, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import {
  openOfficialDispatchPrint,
  openOfficialOutsourceChallanPrint,
  openOfficialPrcPrint,
  openOfficialQcCertPrint,
} from '../lib/gvplPrintBrand';
import {
  ERP_CONSTANTS,
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type OutsourceChallanRecord,
  type PrcRecord,
  type QcRecord,
} from '../types/erp';

// ---------------- PRODUCTION (PRC) ----------------
export const ProductionView: React.FC = () => {
  const { prcOrders, processLogs, companyInfo, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [tab, setTab] = useState<'PRC' | 'LOGS'>('PRC');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<PrcRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const [prcNo, setPrcNo] = useState('');
  const [prcDate, setPrcDate] = useState(todayIsoDate());
  const [customerName, setCustomerName] = useState('SELF');
  const [productName, setProductName] = useState('');
  const [valveCategory, setValveCategory] = useState('FORGED');
  const [batchNo, setBatchNo] = useState('');
  const [heatNo, setHeatNo] = useState('');
  const [qty, setQty] = useState('10');
  const [completedQty, setCompletedQty] = useState('0');
  const [currentStage, setCurrentStage] = useState<string>(ERP_CONSTANTS.PROCESS_STAGES[1]);
  const [status, setStatus] = useState<PrcRecord['status']>('IN_PROGRESS');

  const openModal = (p: PrcRecord | null) => {
    setEditing(p);
    setPrcNo(p?.prcNo || `PRC/26-27/${String(prcOrders.length + 1).padStart(3, '0')}`);
    setPrcDate(p?.prcDate || todayIsoDate());
    setCustomerName(p?.customerName || 'SELF');
    setProductName(p?.productName || '');
    setValveCategory(p?.valveCategory || 'FORGED');
    setBatchNo(p?.batchNo || '');
    setHeatNo(p?.heatNo || '');
    setQty(String(p?.qty ?? 10));
    setCompletedQty(String(p?.completedQty ?? 0));
    setCurrentStage(p?.currentStage || 'Cutting');
    setStatus(p?.status || 'IN_PROGRESS');
    setFormError(null);
    setOpen(true);
  };

  const prcCols: ColumnDef<PrcRecord>[] = [
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
    { key: 'prcDate', label: 'Date', mono: true, accessor: (r) => r.prcDate },
    { key: 'customerName', label: 'Customer', accessor: (r) => r.customerName },
    { key: 'productName', label: 'Valve / Product', accessor: (r) => r.productName },
    { key: 'heatNo', label: 'Heat / Batch', mono: true, accessor: (r) => [r.heatNo, r.batchNo].filter(Boolean).join(' / ') || '-' },
    { key: 'currentStage', label: 'Stage', accessor: (r) => r.currentStage },
    { key: 'qty', label: 'Progress', align: 'right', accessor: (r) => `${r.completedQty} / ${r.qty}` },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  return (
    <div className="space-y-4">
      <div className="flex gap-2">
        <button
          type="button"
          onClick={() => setTab('PRC')}
          className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
            tab === 'PRC'
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Production Route Cards ({prcOrders.length})
        </button>
        <button
          type="button"
          onClick={() => setTab('LOGS')}
          className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border ${
            tab === 'LOGS'
              ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
              : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
          }`}
        >
          Stage Process Logs ({processLogs.length})
        </button>
      </div>

      {tab === 'PRC' ? (
        <DataGrid
          rows={prcOrders}
          columns={prcCols}
          addLabel={canWrite ? 'New PRC' : undefined}
          onAdd={canWrite ? () => openModal(null) : undefined}
          onExport={(f) => exportToCsv('GVPL_Production_PRC.csv', prcCols.map((c) => c.label), f.map((r) => prcCols.map((c) => c.accessor(r))))}
          renderActions={(row) => (
            <div className="flex gap-1">
              <button
                type="button"
                title={`Print ${row.prcNo}`}
                onClick={() => openOfficialPrcPrint(row, companyInfo)}
                className="p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25"
              >
                <Printer className="w-3.5 h-3.5" />
              </button>
              {canWrite && (
                <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                  <Edit2 className="w-3.5 h-3.5" />
                </button>
              )}
              {isAdmin && (
                <button type="button" onClick={() => window.confirm(`Delete ${row.prcNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.PRCS, row.id, 'Production', row.prcNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          )}
        />
      ) : (
        <DataGrid
          rows={processLogs}
          columns={[
            { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
            { key: 'logDate', label: 'Date', mono: true, accessor: (r) => r.logDate },
            { key: 'stageName', label: 'Stage', accessor: (r) => r.stageName },
            { key: 'operatorName', label: 'Operator', accessor: (r) => r.operatorName || '-' },
            { key: 'machineName', label: 'Machine', accessor: (r) => r.machineName || '-' },
            { key: 'acceptedQty', label: 'Accepted', align: 'right', accessor: (r) => r.acceptedQty },
            { key: 'rejectedQty', label: 'Rejected', align: 'right', accessor: (r) => r.rejectedQty },
          ]}
        />
      )}

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Create'} Production Route Card`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label="Save PRC"
              onClick={async () => {
                if (saving) return;
                if (!prcNo.trim() || !productName.trim()) {
                  const msg = 'PRC No and Product Name are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const safeDate = prcDate.trim() || todayIsoDate();
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.PRCS,
                    editing?.id || null,
                    {
                      prcNo: prcNo.trim(),
                      prcDate: safeDate,
                      targetDate: editing?.targetDate || safeDate,
                      customerName: customerName.trim() || 'SELF',
                      soNo: editing?.soNo || '',
                      custPoNo: editing?.custPoNo || '',
                      productName: productName.trim(),
                      valveCategory,
                      mfgRoute: editing?.mfgRoute || 'REGULAR',
                      batchNo: batchNo.trim(),
                      heatNo: heatNo.trim(),
                      qty: Number(qty) || 0,
                      completedQty: Number(completedQty) || 0,
                      rejectedQty: editing?.rejectedQty || 0,
                      currentStage,
                      pendingQcQty: editing?.pendingQcQty || 0,
                      stageStockQty: editing?.stageStockQty || 0,
                      status,
                      revisionNo: editing?.revisionNo || 'R0',
                      instruction: editing?.instruction || '',
                      orderValue: editing?.orderValue || 0,
                    },
                    'Production',
                    prcNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save PRC.');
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
          <Field label="PRC No. *" value={prcNo} onChange={setPrcNo} mono />
          <Field label="PRC Date *" value={prcDate} onChange={setPrcDate} type="date" />
          <Field label="Customer" value={customerName} onChange={setCustomerName} />
          <Field label="Valve / Product Name *" value={productName} onChange={setProductName} />
          <SelectField label="Valve Category" value={valveCategory} options={['FORGED', 'CAST']} onChange={setValveCategory} />
          <SelectField label="Current Stage" value={currentStage} options={[...ERP_CONSTANTS.PROCESS_STAGES]} onChange={setCurrentStage} />
          <Field label="Batch No." value={batchNo} onChange={setBatchNo} mono />
          <Field label="Heat No." value={heatNo} onChange={setHeatNo} mono />
          <Field label="Order Qty" value={qty} onChange={setQty} type="number" />
          <Field label="Completed Qty" value={completedQty} onChange={setCompletedQty} type="number" />
          <SelectField label="Status" value={status} options={['PLANNING', 'IN_PROGRESS', 'ON_HOLD', 'COMPLETED', 'SHORT_CLOSED']} onChange={(v) => setStatus(v as PrcRecord['status'])} />
        </div>
      </Modal>
    </div>
  );
};

// ---------------- OUTSOURCE CHALLANS ----------------
export const OutsourceView: React.FC = () => {
  const { outsourceChallans, parties, companyInfo, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<OutsourceChallanRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [challanNo, setChallanNo] = useState('');
  const [challanDate, setChallanDate] = useState(todayIsoDate());
  const [vendorName, setVendorName] = useState('');
  const [prcNo, setPrcNo] = useState('');
  const [productName, setProductName] = useState('');
  const [processName, setProcessName] = useState<string>(ERP_CONSTANTS.PROCESS_STAGES[7]);
  const [challanQty, setChallanQty] = useState('10');
  const [okQty, setOkQty] = useState('0');
  const [status, setStatus] = useState<OutsourceChallanRecord['status']>('PENDING');

  const openModal = (c: OutsourceChallanRecord | null) => {
    setEditing(c);
    setChallanNo(c?.challanNo || `VC/26-27/${String(outsourceChallans.length + 1).padStart(3, '0')}`);
    setChallanDate(c?.challanDate || todayIsoDate());
    setVendorName(c?.vendorName || parties.find((p) => p.partyType === 'VENDOR')?.companyName || '');
    setPrcNo(c?.prcNo || '');
    setProductName(c?.productName || '');
    setProcessName(c?.processName || 'Ruff Machining');
    setChallanQty(String(c?.challanQty ?? 10));
    setOkQty(String(c?.okQty ?? 0));
    setStatus(c?.status || 'PENDING');
    setFormError(null);
    setOpen(true);
  };

  const cols: ColumnDef<OutsourceChallanRecord>[] = [
    { key: 'challanNo', label: 'Challan No.', mono: true, accessor: (r) => r.challanNo },
    { key: 'challanDate', label: 'Date', mono: true, accessor: (r) => r.challanDate },
    { key: 'vendorName', label: 'Vendor', accessor: (r) => r.vendorName },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
    { key: 'processName', label: 'Process', accessor: (r) => r.processName },
    { key: 'qty', label: 'OK / Sent', align: 'right', accessor: (r) => `${r.okQty} / ${r.challanQty}` },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  return (
    <div className="space-y-4">
      <DataGrid
        rows={outsourceChallans}
        columns={cols}
        addLabel={canWrite ? 'New Vendor Challan' : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv('GVPL_Outsource_Challans.csv', cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <div className="flex gap-1">
            <button
              type="button"
              title={`Print ${row.challanNo}`}
              onClick={() => openOfficialOutsourceChallanPrint(row, companyInfo)}
              className="p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25"
            >
              <Printer className="w-3.5 h-3.5" />
            </button>
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button type="button" onClick={() => window.confirm(`Delete ${row.challanNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, row.id, 'Outsource', row.challanNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Create'} Outsource Vendor Challan`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label="Save Challan"
              onClick={async () => {
                if (saving) return;
                if (!challanNo.trim() || !vendorName.trim() || !prcNo.trim()) {
                  const msg = 'Challan No, Vendor Name, and PRC No are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const safeDate = challanDate.trim() || todayIsoDate();
                const sent = Number(challanQty) || 0;
                const ok = Number(okQty) || 0;
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
                    editing?.id || null,
                    {
                      challanNo: challanNo.trim(),
                      challanDate: safeDate,
                      deliveryDate: editing?.deliveryDate || safeDate,
                      vendorName: vendorName.trim(),
                      prcNo: prcNo.trim(),
                      productName: productName.trim() || 'Valve Component',
                      processName,
                      batchNo: editing?.batchNo || '',
                      challanQty: sent,
                      okQty: ok,
                      rejQty: editing?.rejQty || 0,
                      wpReturnQty: editing?.wpReturnQty || 0,
                      pendingQty: Math.max(0, sent - ok),
                      rate: editing?.rate || 0,
                      materialWeight: editing?.materialWeight || 0,
                      materialPrice: editing?.materialPrice || 0,
                      preProcessCost: editing?.preProcessCost || 0,
                      materialValue: editing?.materialValue || 0,
                      transportName: editing?.transportName || '',
                      vehicleNo: editing?.vehicleNo || '',
                      status,
                      remark: editing?.remark || '',
                    },
                    'Outsource',
                    challanNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save outsource challan.');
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
          <Field label="Challan No. *" value={challanNo} onChange={setChallanNo} mono />
          <Field label="Challan Date *" value={challanDate} onChange={setChallanDate} type="date" />
          <Field label="Vendor Name *" value={vendorName} onChange={setVendorName} />
          <Field label="PRC No. *" value={prcNo} onChange={setPrcNo} mono />
          <Field label="Product / Component" value={productName} onChange={setProductName} />
          <SelectField label="Process" value={processName} options={[...ERP_CONSTANTS.PROCESS_STAGES]} onChange={setProcessName} />
          <Field label="Sent Qty" value={challanQty} onChange={setChallanQty} type="number" />
          <Field label="Received OK Qty" value={okQty} onChange={setOkQty} type="number" />
          <SelectField label="Status" value={status === 'COMPLETED' ? 'COMPLETED' : 'PENDING'} options={['PENDING', 'COMPLETED']} onChange={(v) => setStatus(v as OutsourceChallanRecord['status'])} />
        </div>
      </Modal>
    </div>
  );
};

// ---------------- QUALITY & NDT ----------------
export const QualityNdtView: React.FC = () => {
  const { qcRecords, companyInfo, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<QcRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [reportNo, setReportNo] = useState('');
  const [inspectionDate, setInspectionDate] = useState(todayIsoDate());
  const [prcNo, setPrcNo] = useState('');
  const [productName, setProductName] = useState('');
  const [testCategory, setTestCategory] = useState('HYDRO_PNEUMATIC');
  const [shellPressureBar, setShellPressureBar] = useState('207');
  const [seatPressureBar, setSeatPressureBar] = useState('152');
  const [inspectedQty, setInspectedQty] = useState('10');
  const [acceptedQty, setAcceptedQty] = useState('10');
  const [result, setResult] = useState<QcRecord['result']>('PASS');
  const [remarks, setRemarks] = useState('');

  const openModal = (q: QcRecord | null) => {
    setEditing(q);
    setReportNo(q?.reportNo || `QC/26-27/${String(qcRecords.length + 1).padStart(3, '0')}`);
    setInspectionDate(q?.inspectionDate || todayIsoDate());
    setPrcNo(q?.prcNo || '');
    setProductName(q?.productName || '');
    setTestCategory(q?.testCategory || 'HYDRO_PNEUMATIC');
    setShellPressureBar(String(q?.shellPressureBar ?? 207));
    setSeatPressureBar(String(q?.seatPressureBar ?? 152));
    setInspectedQty(String(q?.inspectedQty ?? 10));
    setAcceptedQty(String(q?.acceptedQty ?? 10));
    setResult(q?.result || 'PASS');
    setRemarks(q?.remarks || '');
    setFormError(null);
    setOpen(true);
  };

  const cols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'Report No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
    { key: 'productName', label: 'Valve / Product', accessor: (r) => r.productName },
    { key: 'testCategory', label: 'Test Type', accessor: (r) => r.testCategory.replace('_', ' ') },
    { key: 'pressures', label: 'Shell / Seat (Bar)', align: 'right', accessor: (r) => `${r.shellPressureBar} / ${r.seatPressureBar}` },
    { key: 'qty', label: 'Acc / Insp', align: 'right', accessor: (r) => `${r.acceptedQty} / ${r.inspectedQty}` },
    { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
  ];

  return (
    <div className="space-y-4">
      <DataGrid
        rows={qcRecords}
        columns={cols}
        addLabel={canWrite ? 'Log QC / NDT Test' : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv('GVPL_QC_NDT_Reports.csv', cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <div className="flex gap-1">
            <button
              type="button"
              title={`Print ${row.reportNo}`}
              onClick={() => openOfficialQcCertPrint(row, companyInfo)}
              className="p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25"
            >
              <Printer className="w-3.5 h-3.5" />
            </button>
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button type="button" onClick={() => window.confirm(`Delete ${row.reportNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, row.id, 'Quality & NDT', row.reportNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Log'} API 598 / NDT Inspection Report`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label="Save QC Report"
              onClick={async () => {
                if (saving) return;
                if (!reportNo.trim() || !prcNo.trim() || !productName.trim()) {
                  const msg = 'Report No, PRC No, and Product Name are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const insp = Number(inspectedQty) || 0;
                const acc = Number(acceptedQty) || 0;
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.QC_RECORDS,
                    editing?.id || null,
                    {
                      reportNo: reportNo.trim(),
                      inspectionDate: inspectionDate.trim() || todayIsoDate(),
                      prcNo: prcNo.trim(),
                      batchNo: editing?.batchNo || '',
                      heatNo: editing?.heatNo || '',
                      productName: productName.trim(),
                      customerName: editing?.customerName || '',
                      testCategory,
                      testMethod: editing?.testMethod || 'HYDROSTATIC_SHELL',
                      standardSpec: editing?.standardSpec || 'API 598 / ASME B16.34',
                      shellPressureBar: Number(shellPressureBar) || 0,
                      seatPressureBar: Number(seatPressureBar) || 0,
                      pneumaticPressureBar: 6,
                      holdTimeSec: 60,
                      inspectedQty: insp,
                      acceptedQty: acc,
                      rejectedQty: Math.max(0, insp - acc),
                      inspectorName: editing?.inspectorName || 'GVPL QC Engineer',
                      result,
                      remarks: remarks.trim(),
                    },
                    'Quality & NDT',
                    reportNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save QC report.');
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
          <Field label="Report No. *" value={reportNo} onChange={setReportNo} mono />
          <Field label="Inspection Date *" value={inspectionDate} onChange={setInspectionDate} type="date" />
          <Field label="PRC No. *" value={prcNo} onChange={setPrcNo} mono />
          <Field label="Valve / Product *" value={productName} onChange={setProductName} />
          <SelectField label="Test Category" value={testCategory} options={['HYDRO_PNEUMATIC', 'NDT', 'LINE_INSPECTION', 'FINAL_INSPECTION']} onChange={setTestCategory} />
          <SelectField label="Result" value={result} options={['PASS', 'PENDING', 'HOLD', 'FAIL']} onChange={(v) => setResult(v as QcRecord['result'])} />
          <Field label="Shell Pressure (Bar)" value={shellPressureBar} onChange={setShellPressureBar} type="number" />
          <Field label="Seat Pressure (Bar)" value={seatPressureBar} onChange={setSeatPressureBar} type="number" />
          <Field label="Inspected Qty" value={inspectedQty} onChange={setInspectedQty} type="number" />
          <Field label="Accepted Qty" value={acceptedQty} onChange={setAcceptedQty} type="number" />
        </div>
        <TextAreaField label="Inspection Remarks" value={remarks} onChange={setRemarks} rows={2} />
      </Modal>
    </div>
  );
};

// ---------------- PACKING & DISPATCH ----------------
export const DispatchView: React.FC = () => {
  const { dispatchRecords, companyInfo, isAdmin, canWrite, saveRecord, deleteRecord, notify } = useErp();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<DispatchRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [dispatchNo, setDispatchNo] = useState('');
  const [dispatchDate, setDispatchDate] = useState(todayIsoDate());
  const [customerName, setCustomerName] = useState('');
  const [invoiceNo, setInvoiceNo] = useState('');
  const [boxCount, setBoxCount] = useState('1');
  const [totalQty, setTotalQty] = useState('10');
  const [grossWeightKg, setGrossWeightKg] = useState('50');
  const [transportName, setTransportName] = useState('CHAUDHARY PARCEL');
  const [lrNo, setLrNo] = useState('');
  const [status, setStatus] = useState<DispatchRecord['status']>('PACKING');

  const openModal = (d: DispatchRecord | null) => {
    setEditing(d);
    setDispatchNo(d?.dispatchNo || `DSP/26-27/${String(dispatchRecords.length + 1).padStart(3, '0')}`);
    setDispatchDate(d?.dispatchDate || todayIsoDate());
    setCustomerName(d?.customerName || '');
    setInvoiceNo(d?.invoiceNo || '');
    setBoxCount(String(d?.boxCount ?? 1));
    setTotalQty(String(d?.totalQty ?? 10));
    setGrossWeightKg(String(d?.grossWeightKg ?? 50));
    setTransportName(d?.transportName || 'CHAUDHARY PARCEL');
    setLrNo(d?.lrNo || '');
    setStatus(d?.status || 'PACKING');
    setFormError(null);
    setOpen(true);
  };

  const cols: ColumnDef<DispatchRecord>[] = [
    { key: 'dispatchNo', label: 'Dispatch No.', mono: true, accessor: (r) => r.dispatchNo },
    { key: 'dispatchDate', label: 'Date', mono: true, accessor: (r) => r.dispatchDate },
    { key: 'customerName', label: 'Customer', accessor: (r) => r.customerName },
    { key: 'invoiceNo', label: 'Invoice No.', mono: true, accessor: (r) => r.invoiceNo || '-' },
    { key: 'transportName', label: 'Transport', accessor: (r) => r.transportName },
    { key: 'lrNo', label: 'LR / Vehicle', mono: true, accessor: (r) => r.lrNo || r.vehicleNo || '-' },
    { key: 'boxes', label: 'Boxes / Qty', align: 'right', accessor: (r) => `${r.boxCount} / ${r.totalQty}` },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  return (
    <div className="space-y-4">
      <DataGrid
        rows={dispatchRecords}
        columns={cols}
        addLabel={canWrite ? 'New Packing / Dispatch' : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv('GVPL_Dispatch.csv', cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <div className="flex gap-1">
            <button
              type="button"
              title={`Print ${row.dispatchNo}`}
              onClick={() => openOfficialDispatchPrint(row, companyInfo)}
              className="p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25"
            >
              <Printer className="w-3.5 h-3.5" />
            </button>
            {canWrite && (
              <button type="button" onClick={() => openModal(row)} className="p-1.5 rounded-full bg-amber-500/15 text-amber-600">
                <Edit2 className="w-3.5 h-3.5" />
              </button>
            )}
            {isAdmin && (
              <button type="button" onClick={() => window.confirm(`Delete ${row.dispatchNo}?`) && void deleteRecord(FIRESTORE_COLLECTIONS.DISPATCHES, row.id, 'Dispatch', row.dispatchNo)} className="p-1.5 rounded-full bg-rose-500/15 text-rose-600">
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        )}
      />

      <Modal
        open={open}
        onClose={() => !saving && setOpen(false)}
        title={`${editing ? 'Update' : 'Create'} Packing & Dispatch`}
        footer={
          <>
            <button type="button" disabled={saving} onClick={() => setOpen(false)} className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50">Cancel</button>
            <SaveActionButton
              saving={saving}
              label="Save Dispatch"
              onClick={async () => {
                if (saving) return;
                if (!dispatchNo.trim() || !customerName.trim()) {
                  const msg = 'Dispatch No and Customer Name are required.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const safeDate = dispatchDate.trim() || todayIsoDate();
                const gross = Number(grossWeightKg) || 0;
                setFormError(null);
                setSaving(true);
                try {
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.DISPATCHES,
                    editing?.id || null,
                    {
                      dispatchNo: dispatchNo.trim(),
                      dispatchDate: safeDate,
                      targetDate: editing?.targetDate || safeDate,
                      prcNo: editing?.prcNo || '',
                      customerName: customerName.trim(),
                      soNo: editing?.soNo || '',
                      invoiceNo: invoiceNo.trim(),
                      packingMaterial: editing?.packingMaterial || '18*11*12 inch Box',
                      boxCount: Math.max(1, parseInt(boxCount, 10) || 1),
                      totalQty: Number(totalQty) || 0,
                      netWeightKg: Math.max(0, gross - 4),
                      grossWeightKg: gross,
                      transportName: transportName.trim(),
                      vehicleNo: editing?.vehicleNo || '',
                      lrNo: lrNo.trim(),
                      boxDetailsText: editing?.boxDetailsText || '',
                      status,
                      remark: editing?.remark || '',
                    },
                    'Dispatch',
                    dispatchNo.trim()
                  );
                  setOpen(false);
                } catch (err) {
                  setFormError(err instanceof Error ? err.message : 'Failed to save dispatch.');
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
          <Field label="Dispatch No. *" value={dispatchNo} onChange={setDispatchNo} mono />
          <Field label="Dispatch Date *" value={dispatchDate} onChange={setDispatchDate} type="date" />
          <Field label="Customer Name *" value={customerName} onChange={setCustomerName} />
          <Field label="Invoice No." value={invoiceNo} onChange={setInvoiceNo} mono />
          <Field label="Boxes" value={boxCount} onChange={setBoxCount} type="number" />
          <Field label="Total Qty" value={totalQty} onChange={setTotalQty} type="number" />
          <Field label="Gross Weight (Kg)" value={grossWeightKg} onChange={setGrossWeightKg} type="number" />
          <Field label="Transport Name" value={transportName} onChange={setTransportName} />
          <Field label="LR / Docket No." value={lrNo} onChange={setLrNo} mono />
          <SelectField label="Status" value={status} options={['PACKING', 'READY', 'DISPATCHED', 'DELAYED']} onChange={(v) => setStatus(v as DispatchRecord['status'])} />
        </div>
      </Modal>
    </div>
  );
};
