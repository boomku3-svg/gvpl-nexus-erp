import React, { useState } from 'react';
import { Edit2, Printer, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import {
  openOfficialDispatchPrint,
  openOfficialQcCertPrint,
} from '../lib/gvplPrintBrand';
import {
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type QcRecord,
} from '../types/erp';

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
