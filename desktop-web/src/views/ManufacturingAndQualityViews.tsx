import React, { useMemo, useState } from 'react';
import { Edit2, Printer, RotateCcw, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DriveAttachmentControl, DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import { AdaptiveRowActions, DataGrid, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge, TextAreaField, type ColumnDef } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { nextFyScopedDocNo } from '../lib/financialYear';
import {
  openOfficialDispatchPrint,
  openOfficialQcCertPrint,
} from '../lib/gvplPrintBrand';
import {
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type QcRecord,
} from '../types/erp';
import { effectiveQcModule, parseQualityDetails, serializeQualityDetails, type QualityDetails } from '../lib/qualityHelpers';
import { HydroNdtLifecyclePanel } from '../components/ValveLifecyclePanels';
import { buildQualityRbacCapabilities, validateHydroNdtRecord } from '../lib/qualityValidation';
import { QualitySuiteView } from './QualitySuiteView';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';

// ---------------- QUALITY SUITE (9 MODULES + HYDRO / NDT) ----------------
export const QualityNdtView: React.FC = () => (
  <QualitySuiteView hydroNdtTab={<HydroNdtSubView />} />
);

const HydroNdtSubView: React.FC = () => {
  const {
    qcRecords,
    allQcRecords,
    prcOrders,
    items,
    employees,
    financialYear,
    companyInfo,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    navigateToMasterCreator,
    notify,
  } = useErp();
  const rbac = useMemo(
    () =>
      buildQualityRbacCapabilities({
        isAdmin,
        canWrite: canWriteModule('Quality & NDT'),
        canModify: canModifyModule('Quality & NDT'),
        canDelete: canDeleteModule('Quality & NDT'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );

  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<QcRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [reportNo, setReportNo] = useState('');
  const [inspectionDate, setInspectionDate] = useState(todayIsoDate());
  const [prcNo, setPrcNo] = useState('');
  const [productName, setProductName] = useState('');
  const [batchNo, setBatchNo] = useState('');
  const [heatNo, setHeatNo] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [testCategory, setTestCategory] = useState('HYDRO_PNEUMATIC');
  const [testMethod, setTestMethod] = useState('HYDROSTATIC_SHELL');
  const [standardSpec, setStandardSpec] = useState('API 598 / ASME B16.34');
  const [shellPressureBar, setShellPressureBar] = useState('207');
  const [seatPressureBar, setSeatPressureBar] = useState('152');
  const [pneumaticPressureBar, setPneumaticPressureBar] = useState('6');
  const [holdTimeSec, setHoldTimeSec] = useState('60');
  const [inspectedQty, setInspectedQty] = useState('10');
  const [acceptedQty, setAcceptedQty] = useState('10');
  const [rejectedQty, setRejectedQty] = useState('0');
  const [inspectorName, setInspectorName] = useState('GVPL QC Engineer');
  const [result, setResult] = useState<QcRecord['result']>('PASS');
  const [remarks, setRemarks] = useState('');
  const [photoProofDataUrl, setPhotoProofDataUrl] = useState('');
  const [lifecycleDetails, setLifecycleDetails] = useState<QualityDetails>({});

  const prcOptions = useMemo(
    () =>
      prcOrders.map((p) => ({
        value: p.prcNo,
        label: p.prcNo,
        sublabel: `${p.productName} • ${p.customerName || 'SELF'}`,
        badge: p.status,
        keywords: `${p.productName} ${p.batchNo} ${p.heatNo} ${p.customerName}`,
      })),
    [prcOrders]
  );

  const productOptions = useMemo(
    () =>
      items
        .filter(
          (i) =>
            i.itemType === 'FINISH_GOODS' ||
            i.itemType === 'SEMI_FINISH' ||
            i.itemType === 'CONSUMABLE'
        )
        .map((i) => ({
          value: i.itemName,
          label: i.itemName,
          sublabel: [i.itemCode, i.materialGrade, i.category || i.itemType].filter(Boolean).join(' • '),
          badge: `${i.stockQty || 0} ${i.uom || 'NOS'}`,
          keywords: `${i.itemCode} ${i.materialGrade} ${i.itemType}`,
        })),
    [items]
  );

  const openModal = (q: QcRecord | null) => {
    setEditing(q);
    setReportNo(
      q?.reportNo ||
        nextFyScopedDocNo('QC', financialYear, allQcRecords.map((r) => r.reportNo), 3)
    );
    setInspectionDate(q?.inspectionDate || todayIsoDate());
    setPrcNo(q?.prcNo || '');
    setProductName(q?.productName || '');
    setBatchNo(q?.batchNo || '');
    setHeatNo(q?.heatNo || '');
    setCustomerName(q?.customerName || '');
    setTestCategory(q?.testCategory || 'HYDRO_PNEUMATIC');
    setTestMethod(q?.testMethod || 'HYDROSTATIC_SHELL');
    setStandardSpec(q?.standardSpec || 'API 598 / ASME B16.34');
    setShellPressureBar(String(q?.shellPressureBar ?? 207));
    setSeatPressureBar(String(q?.seatPressureBar ?? 152));
    setPneumaticPressureBar(String(q?.pneumaticPressureBar ?? 6));
    setHoldTimeSec(String(q?.holdTimeSec ?? 60));
    setInspectedQty(String(q?.inspectedQty ?? 10));
    setAcceptedQty(String(q?.acceptedQty ?? 10));
    setRejectedQty(String(q?.rejectedQty ?? Math.max(0, (q?.inspectedQty ?? 10) - (q?.acceptedQty ?? 10))));
    setInspectorName(q?.inspectorName || 'GVPL QC Engineer');
    setResult(q?.result || 'PASS');
    setRemarks(q?.remarks || '');
    setPhotoProofDataUrl(q?.photoProofDataUrl || '');
    setLifecycleDetails(q?.detailsJson ? parseQualityDetails(q.detailsJson) : {});
    setFormError(null);
    setOpen(true);
  };

  const employeeOptions = useMemo(
    () =>
      employees.map((e) => ({
        value: e.name,
        label: e.name,
        sublabel: e.department || 'Quality',
      })),
    [employees]
  );

  const selectedPrc = useMemo(
    () =>
      prcNo.trim()
        ? prcOrders.find((p) => p.prcNo.toLowerCase() === prcNo.trim().toLowerCase()) || null
        : null,
    [prcNo, prcOrders]
  );

  const alreadyAcceptedForCat = useMemo(() => {
    if (!selectedPrc) return 0;
    return allQcRecords
      .filter(
        (q) =>
          q.id !== (editing?.id || '') &&
          q.prcNo.trim().toLowerCase() === selectedPrc.prcNo.trim().toLowerCase() &&
          q.testCategory === testCategory
      )
      .reduce((sum, q) => sum + Math.max(0, Number(q.acceptedQty) || 0), 0);
  }, [selectedPrc, allQcRecords, editing?.id, testCategory]);

  const handlePrcPick = (selectedPrcNo: string) => {
    setPrcNo(selectedPrcNo);
    setFormError(null);
    const matched = prcOrders.find((p) => p.prcNo.toLowerCase() === selectedPrcNo.trim().toLowerCase());
    if (matched) {
      setProductName(matched.productName);
      setBatchNo(matched.batchNo || '');
      setHeatNo(matched.heatNo || '');
      setCustomerName(matched.customerName || '');
      if (!editing && (matched.pendingQcQty > 0 || matched.qty > 0)) {
        const passedBefore = allQcRecords
          .filter(
            (q) =>
              q.prcNo.trim().toLowerCase() === matched.prcNo.trim().toLowerCase() &&
              q.testCategory === testCategory
          )
          .reduce((sum, q) => sum + Math.max(0, Number(q.acceptedQty) || 0), 0);
        const remForCat = Math.max(0, Number(((matched.qty || 0) - passedBefore).toFixed(3)));
        const defaultQty =
          remForCat > 0
            ? remForCat
            : matched.pendingQcQty > 0 && matched.pendingQcQty <= (matched.qty || matched.pendingQcQty)
              ? matched.pendingQcQty
              : matched.qty;
        setInspectedQty(String(defaultQty));
        setAcceptedQty(String(defaultQty));
        setRejectedQty('0');
      }
    }
  };

  const cols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'Report No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
    { key: 'productName', label: 'Valve / Product', accessor: (r) => r.productName },
    { key: 'testCategory', label: 'Test Type', accessor: (r) => r.testCategory.replace('_', ' ') },
    { key: 'pressures', label: 'Shell / Seat (Bar)', align: 'right', accessor: (r) => `${r.shellPressureBar} / ${r.seatPressureBar}` },
    { key: 'qty', label: 'Acc / Insp', align: 'right', accessor: (r) => `${r.acceptedQty} / ${r.inspectedQty}` },
    {
      key: 'result',
      label: 'Result',
      accessor: (r) => r.result,
      render: (r) => (
        <div className="flex items-center gap-1.5">
          <StatusBadge label={r.result} />
          <DriveRowAttachmentChip value={r.photoProofDataUrl} />
        </div>
      ),
    },
  ];

  const hydroNdtRows = useMemo(
    () => qcRecords.filter((q) => effectiveQcModule(q) === 'HYDRO_NDT'),
    [qcRecords]
  );

  return (
    <div className="space-y-4">
      <DataGrid
        rows={hydroNdtRows}
        columns={cols}
        addLabel={rbac.canWriteQuality ? 'Log QC / NDT Test' : undefined}
        onAdd={rbac.canWriteQuality ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv('GVPL_QC_NDT_Reports.csv', cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <AdaptiveRowActions
            actions={[
              {
                id: 'print-hydro',
                label: `Print ${row.reportNo}`,
                icon: <Printer className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
                onClick: () => openOfficialQcCertPrint(row, companyInfo),
              },
              {
                id: 'edit-hydro',
                label: `Edit ${row.reportNo}`,
                icon: <Edit2 className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600',
                hidden: !rbac.canModifyQuality,
                onClick: () => openModal(row),
              },
              {
                id: 'reverse-hydro',
                label: `Reverse Stage (${row.reportNo})`,
                icon: <RotateCcw className="w-3.5 h-3.5" />,
                group: 'reverse',
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                hidden: !(rbac.canModifyQuality && row.result !== 'PENDING'),
                onClick: () =>
                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, row.id, 'Quality & NDT', row.reportNo),
              },
              {
                id: 'delete-hydro',
                label: `Delete ${row.reportNo}`,
                icon: <Trash2 className="w-3.5 h-3.5" />,
                group: 'delete',
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600',
                hidden: !rbac.canDeleteQuality,
                onClick: () =>
                  void deleteRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, row.id, 'Quality & NDT', row.reportNo, {
                    onCommit: async () => {
                      if (row.testCategory === 'FINAL_INSPECTION' && row.result === 'PASS' && Number(row.acceptedQty || 0) > 0) {
                        const qty = Number(row.acceptedQty || 0);
                        const matchedPrc = prcOrders.find(
                          (p) => p.prcNo.toLowerCase() === (row.prcNo || '').trim().toLowerCase()
                        );
                        if (matchedPrc) {
                          await saveRecord(
                            FIRESTORE_COLLECTIONS.PRCS,
                            matchedPrc.id,
                            {
                              ...matchedPrc,
                              pendingQcQty: Math.max(0, Number(matchedPrc.pendingQcQty || 0) + qty),
                              status: matchedPrc.status === 'COMPLETED' ? 'IN_PROGRESS' : matchedPrc.status,
                            },
                            'Production',
                            matchedPrc.prcNo
                          );
                        }
                      }
                    },
                  }),
              },
            ]}
          />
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
                if (!prcNo.trim()) {
                  const msg = 'PRC No. is required for Hydro / NDT QC reports.';
                  setFormError(msg);
                  notify(msg, 'error');
                  return;
                }
                const shell = Math.max(0, Math.min(2000, Number(shellPressureBar) || 0));
                const seat = Math.max(0, Math.min(2000, Number(seatPressureBar) || 0));
                const pneu = Math.max(0, Math.min(500, Number(pneumaticPressureBar) || 0));
                const hold = Math.max(0, Math.min(86400, Math.round(Number(holdTimeSec) || 0)));
                const insp = Number(inspectedQty) || 0;
                const acc = Number(acceptedQty) || 0;
                const rej = Number(rejectedQty) || 0;
                const canonicalModule =
                  testCategory === 'FINAL_INSPECTION'
                    ? 'FINAL_INSPECTION'
                    : testCategory === 'HYDRO_PNEUMATIC' || testCategory === 'NDT'
                      ? 'HYDRO_NDT'
                      : 'LINE_QC';
                const check = validateHydroNdtRecord({
                  reportNo: reportNo.trim(),
                  inspectionDate: inspectionDate.trim(),
                  productName: productName.trim(),
                  testCategory,
                  shellPressureBar: shell,
                  seatPressureBar: seat,
                  pneumaticPressureBar: pneu,
                  holdTimeSec: hold,
                  inspectedQty: insp,
                  acceptedQty: acc,
                  rejectedQty: rej,
                  existingQcRecords: allQcRecords,
                  editingId: editing?.id,
                  prcQty: selectedPrc ? Number(selectedPrc.qty) : null,
                  alreadyAcceptedQty: alreadyAcceptedForCat,
                });
                if (!check.valid) {
                  setFormError(check.errors[0]);
                  notify(check.errors[0], 'error');
                  return;
                }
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
                      batchNo: batchNo.trim(),
                      heatNo: heatNo.trim(),
                      productName: productName.trim(),
                      customerName: customerName.trim(),
                      testCategory,
                      qcModule: canonicalModule,
                      subStatus:
                        testCategory === 'FINAL_INSPECTION'
                          ? result === 'PASS' || result === 'FAIL'
                            ? 'COMPLETED'
                            : 'INPROGRESS'
                          : editing?.subStatus || '',
                      testMethod: testMethod.trim() || 'HYDROSTATIC_SHELL',
                      standardSpec: standardSpec.trim() || 'API 598 / ASME B16.34',
                      shellPressureBar: shell,
                      seatPressureBar: seat,
                      pneumaticPressureBar: pneu,
                      holdTimeSec: hold,
                      inspectedQty: insp,
                      acceptedQty: acc,
                      rejectedQty: rej,
                      inspectorName: inspectorName.trim() || 'GVPL QC Engineer',
                      result,
                      remarks: remarks.trim().slice(0, 500),
                      photoProofDataUrl,
                      detailsJson: serializeQualityDetails(lifecycleDetails),
                    },
                    'Quality & NDT',
                    reportNo.trim()
                  );

                  // Sync Final Inspection Accepted Qty into PRC pendingQcQty (FG stock is reconciled authoritatively by saveRecord)
                  const prevPassAcc =
                    editing && editing.testCategory === 'FINAL_INSPECTION' && editing.result === 'PASS'
                      ? Number(editing.acceptedQty || 0)
                      : 0;
                  const nextPassAcc = testCategory === 'FINAL_INSPECTION' && result === 'PASS' ? acc : 0;
                  const deltaAcc = nextPassAcc - prevPassAcc;
                  if (deltaAcc !== 0) {
                    const matchedPrc = prcOrders.find(
                      (p) => p.prcNo.toLowerCase() === prcNo.trim().toLowerCase()
                    );
                    if (matchedPrc) {
                      const nextPendingQc = Math.max(0, Number(matchedPrc.pendingQcQty || 0) - deltaAcc);
                      await saveRecord(
                        FIRESTORE_COLLECTIONS.PRCS,
                        matchedPrc.id,
                        {
                          ...matchedPrc,
                          pendingQcQty: nextPendingQc,
                          status:
                            matchedPrc.completedQty >= matchedPrc.qty && nextPendingQc <= 0
                              ? 'COMPLETED'
                              : matchedPrc.status,
                        },
                        'Production',
                        matchedPrc.prcNo
                      );
                    }
                  }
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
          <SearchableSelect
            label="PRC No. *"
            value={prcNo}
            options={prcOptions}
            onChange={handlePrcPick}
            placeholder="Search & select PRC..."
            searchPlaceholder="Search PRC no, product, batch..."
            allowCustom
            addNewLabel="+ Add PRC Order"
            onAddNew={() => {
              setOpen(false);
              navigateToMasterCreator('Quality & NDT Form', 'PRODUCTION', 'PRCS');
            }}
          />
          <SearchableSelect
            label="Valve / Product *"
            value={productName}
            options={productOptions}
            onChange={setProductName}
            placeholder="Search & select Valve / Product..."
            searchPlaceholder="Search finish goods or semi-finish..."
            allowCustom
            addNewLabel="+ Add Finish Good"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'FINISH_GOODS' })
            }
          />
          <SelectField label="Test Category" value={testCategory} options={['HYDRO_PNEUMATIC', 'NDT', 'LINE_INSPECTION', 'FINAL_INSPECTION']} onChange={setTestCategory} />
          <SelectField label="Result" value={result} options={['PASS', 'PENDING', 'HOLD', 'FAIL']} onChange={(v) => setResult(v as QcRecord['result'])} />
          <Field label="Test Method" value={testMethod} onChange={setTestMethod} />
          <Field label="Standard / Spec" value={standardSpec} onChange={setStandardSpec} />
          <Field label="Shell Pressure (Bar)" value={shellPressureBar} onChange={setShellPressureBar} type="number" />
          <Field label="Seat Pressure (Bar)" value={seatPressureBar} onChange={setSeatPressureBar} type="number" />
          <Field label="Pneumatic Air (Bar)" value={pneumaticPressureBar} onChange={setPneumaticPressureBar} type="number" />
          <Field label="Hold Time (Sec) *" value={holdTimeSec} onChange={setHoldTimeSec} type="number" />
          {selectedPrc && Number(selectedPrc.qty) > 0 && (
            <div className="sm:col-span-2 rounded-lg border border-sky-500/35 bg-sky-500/10 px-3 py-2 text-xs font-medium text-sky-800 dark:text-sky-200 flex flex-wrap gap-x-4 gap-y-1">
              <span>PRC <strong>{selectedPrc.prcNo}</strong> Qty: <strong className="font-mono">{selectedPrc.qty}</strong></span>
              <span>Already Passed ({testCategory.replace(/_/g, ' ')}): <strong className="font-mono">{Number(alreadyAcceptedForCat.toFixed(3))}</strong></span>
              <span>Remaining: <strong className="font-mono">{Math.max(0, Number((Number(selectedPrc.qty) - alreadyAcceptedForCat).toFixed(3)))}</strong></span>
            </div>
          )}
          <Field label="Inspected Qty *" value={inspectedQty} onChange={(v) => { setInspectedQty(v); setFormError(null); }} type="number" />
          <Field label="Accepted Qty *" value={acceptedQty} onChange={(v) => { setAcceptedQty(v); setFormError(null); }} type="number" />
          <Field label="Rejected Qty" value={rejectedQty} onChange={(v) => { setRejectedQty(v); setFormError(null); }} type="number" />
          <SearchableSelect
            label="Inspector Name"
            value={inspectorName}
            options={employeeOptions}
            onChange={setInspectorName}
            placeholder="Select QC Inspector..."
            allowCustom
          />
        </div>
        <HydroNdtLifecyclePanel
          details={lifecycleDetails}
          itemName={productName}
          onChange={(patch) => setLifecycleDetails((prev) => ({ ...prev, ...patch }))}
          onApplyPressures={(sh, st, air, hold) => {
            setShellPressureBar(String(sh));
            setSeatPressureBar(String(st));
            setPneumaticPressureBar(String(air));
            setHoldTimeSec(String(hold));
          }}
        />
        <TextAreaField label="Inspection Remarks" value={remarks} onChange={setRemarks} rows={2} />
        <div className="mt-2">
          <DriveAttachmentControl
            value={photoProofDataUrl}
            onChange={setPhotoProofDataUrl}
            categoryPrefix="QC_HYDRO_NDT"
            refNo={reportNo}
            label="Attach Hydro / NDT Report PDF or Gauge Photo (5 TB Drive)"
          />
        </div>
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue) => {
          setProductName(createdValue);
          setQuickAddTarget(null);
        }}
      />
    </div>
  );
};

// ---------------- PACKING & DISPATCH ----------------
export const DispatchView: React.FC = () => {
  const {
    dispatchRecords,
    allDispatchRecords,
    prcOrders,
    parties,
    items,
    configMasters,
    financialYear,
    companyInfo,
    isAdmin,
    canWrite,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    setDestination,
    notify,
  } = useErp();
  const canModifyDisp = canModifyModule('Packing & Dispatch');
  const canDeleteDisp = canDeleteModule('Packing & Dispatch');

  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<DispatchRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState<QuickAddTarget | null>(null);
  const [dispatchNo, setDispatchNo] = useState('');
  const [dispatchDate, setDispatchDate] = useState(todayIsoDate());
  const [prcNo, setPrcNo] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [invoiceNo, setInvoiceNo] = useState('');
  const [packingMaterial, setPackingMaterial] = useState('18*11*12 inch Box');
  const [boxCount, setBoxCount] = useState('1');
  const [totalQty, setTotalQty] = useState('10');
  const [grossWeightKg, setGrossWeightKg] = useState('50');
  const [transportName, setTransportName] = useState('CHAUDHARY PARCEL');
  const [lrNo, setLrNo] = useState('');
  const [status, setStatus] = useState<DispatchRecord['status']>('PACKING');
  const [photoProofDataUrl, setPhotoProofDataUrl] = useState('');

  const customerOptions = useMemo(
    () =>
      parties
        .filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'LEAD')
        .map((p) => ({
          value: p.companyName,
          label: p.companyName,
          sublabel: [p.city, p.state, p.gstin].filter(Boolean).join(' • '),
          badge: p.partyType,
        })),
    [parties]
  );

  const prcOptions = useMemo(
    () =>
      prcOrders.map((p) => ({
        value: p.prcNo,
        label: p.prcNo,
        sublabel: `${p.productName} • ${p.customerName || 'SELF'}`,
        badge: `${p.qty} NOS`,
      })),
    [prcOrders]
  );

  const packingOptions = useMemo(() => {
    const fromItems = items
      .filter((i) => i.itemType === 'PACKING_MATERIAL' || i.itemType === 'CONSUMABLE')
      .map((i) => ({
        value: i.itemName,
        label: i.itemName,
        sublabel: i.category,
        badge: `${i.stockQty || 0} ${i.uom}`,
      }));
    if (!fromItems.some((o) => o.value === '18*11*12 inch Box')) {
      fromItems.unshift({ value: '18*11*12 inch Box', label: '18*11*12 inch Box', sublabel: 'Standard Export Box', badge: 'DEFAULT' });
    }
    return fromItems;
  }, [items]);

  const transporterOptions = useMemo(() => {
    const cfg = configMasters
      .filter((c) => c.masterType === 'TRANSPORT' && c.status !== 'INACTIVE')
      .map((c) => ({ value: c.name, label: c.name, sublabel: c.subtitle || c.details || 'Transporter' }));
    if (!cfg.some((o) => o.value === 'CHAUDHARY PARCEL')) {
      cfg.unshift({ value: 'CHAUDHARY PARCEL', label: 'CHAUDHARY PARCEL', sublabel: 'Default Parcel Service' });
    }
    return cfg;
  }, [configMasters]);

  const openModal = (d: DispatchRecord | null) => {
    setEditing(d);
    setDispatchNo(
      d?.dispatchNo ||
        nextFyScopedDocNo('DSP', financialYear, allDispatchRecords.map((r) => r.dispatchNo), 3)
    );
    setDispatchDate(d?.dispatchDate || todayIsoDate());
    setPrcNo(d?.prcNo || '');
    setCustomerName(d?.customerName || '');
    setInvoiceNo(d?.invoiceNo || '');
    setPackingMaterial(d?.packingMaterial || '18*11*12 inch Box');
    setBoxCount(String(d?.boxCount ?? 1));
    setTotalQty(String(d?.totalQty ?? 10));
    setGrossWeightKg(String(d?.grossWeightKg ?? 50));
    setTransportName(d?.transportName || 'CHAUDHARY PARCEL');
    setLrNo(d?.lrNo || '');
    setStatus(d?.status || 'PACKING');
    setPhotoProofDataUrl(d?.photoProofDataUrl || '');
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
    {
      key: 'status',
      label: 'Status',
      accessor: (r) => r.status,
      render: (r) => (
        <div className="flex items-center gap-1.5">
          <StatusBadge label={r.status} />
          <DriveRowAttachmentChip value={r.photoProofDataUrl} />
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="rounded-lg border border-sky-500/30 bg-sky-500/10 px-4 py-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="text-xs font-bold text-[var(--gvpl-text)]">Full Sales Suite Available (Enquiry, Quotation, Sales Order, Packing, Delivery Challan & Order Monitoring)</div>
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">Manage complete end-to-end Sales workflows with live FG stock deduction, PRC planning, and official GVPL printouts.</div>
        </div>
        <button
          type="button"
          onClick={() => setDestination('SALES')}
          className="px-3.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-bold hover:opacity-95 shrink-0"
        >
          Open Sales Suite
        </button>
      </div>
      <DataGrid
        rows={dispatchRecords}
        columns={cols}
        addLabel={canWrite ? 'New Packing / Dispatch' : undefined}
        onAdd={canWrite ? () => openModal(null) : undefined}
        onExport={(f) => exportToCsv('GVPL_Dispatch.csv', cols.map((c) => c.label), f.map((r) => cols.map((c) => c.accessor(r))))}
        renderActions={(row) => (
          <AdaptiveRowActions
            actions={[
              {
                id: 'print-disp',
                label: `Print ${row.dispatchNo}`,
                icon: <Printer className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
                onClick: () => openOfficialDispatchPrint(row, companyInfo),
              },
              {
                id: 'edit-disp',
                label: `Edit ${row.dispatchNo}`,
                icon: <Edit2 className="w-3.5 h-3.5" />,
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600',
                hidden: !canModifyDisp,
                onClick: () => openModal(row),
              },
              {
                id: 'reverse-disp',
                label: `Reverse Stage (${row.dispatchNo})`,
                icon: <RotateCcw className="w-3.5 h-3.5" />,
                group: 'reverse',
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                hidden: !(canModifyDisp && row.status !== 'PACKING'),
                onClick: () =>
                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.DISPATCHES, row.id, 'Dispatch', row.dispatchNo),
              },
              {
                id: 'delete-disp',
                label: `Delete ${row.dispatchNo}`,
                icon: <Trash2 className="w-3.5 h-3.5" />,
                group: 'delete',
                iconOnlyInline: true,
                inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600',
                hidden: !(canDeleteDisp || isAdmin),
                onClick: () => void deleteRecord(FIRESTORE_COLLECTIONS.DISPATCHES, row.id, 'Dispatch', row.dispatchNo),
              },
            ]}
          />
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
                const safeTotalQty = Number(totalQty) || 0;
                setFormError(null);
                setSaving(true);
                try {
                  const matchedPrc = prcOrders.find(
                    (p) => p.prcNo.toLowerCase() === prcNo.trim().toLowerCase()
                  );
                  const resolvedProductName = (
                    matchedPrc?.productName ||
                    editing?.productName ||
                    editing?.boxDetailsText ||
                    ''
                  ).trim();
                  await saveRecord(
                    FIRESTORE_COLLECTIONS.DISPATCHES,
                    editing?.id || null,
                    {
                      recordType: status === 'DISPATCHED' ? 'DELIVERY_CHALLAN' : 'PACKING',
                      dispatchNo: dispatchNo.trim(),
                      dispatchDate: safeDate,
                      targetDate: editing?.targetDate || safeDate,
                      prcNo: prcNo.trim(),
                      customerName: customerName.trim(),
                      soNo: matchedPrc?.soNo || editing?.soNo || '',
                      invoiceNo: invoiceNo.trim(),
                      packingMaterial: packingMaterial.trim() || '18*11*12 inch Box',
                      boxCount: Math.max(1, parseInt(boxCount, 10) || 1),
                      totalQty: safeTotalQty,
                      netWeightKg: Math.max(0, gross - 4),
                      grossWeightKg: gross,
                      transportName: transportName.trim(),
                      vehicleNo: editing?.vehicleNo || '',
                      lrNo: lrNo.trim(),
                      productName: resolvedProductName,
                      boxDetailsText: editing?.boxDetailsText || resolvedProductName,
                      status,
                      remark: editing?.remark || '',
                      photoProofDataUrl,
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
          <SearchableSelect
            label="PRC No. (Optional link)"
            value={prcNo}
            options={prcOptions}
            onChange={(val) => {
              setPrcNo(val);
              const m = prcOrders.find((p) => p.prcNo.toLowerCase() === val.trim().toLowerCase());
              if (m) {
                if (!customerName && m.customerName && m.customerName !== 'SELF') {
                  setCustomerName(m.customerName);
                }
                if (!editing && m.qty > 0) setTotalQty(String(m.qty));
              }
            }}
            placeholder="Link PRC order..."
            searchPlaceholder="Search PRC no, product, customer..."
            allowCustom
          />
          <SearchableSelect
            label="Customer Name *"
            value={customerName}
            options={customerOptions}
            onChange={setCustomerName}
            placeholder="Search & select Customer..."
            searchPlaceholder="Search customer name, city, GSTIN..."
            allowCustom
            addNewLabel="+ Add Customer"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'CUSTOMER' })
            }
          />
          <Field label="Invoice No." value={invoiceNo} onChange={setInvoiceNo} mono />
          <SearchableSelect
            label="Packing Material"
            value={packingMaterial}
            options={packingOptions}
            onChange={setPackingMaterial}
            placeholder="Select packing material..."
            allowCustom
            addNewLabel="+ Add Packing Material"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'PACKING_MATERIAL' })
            }
          />
          <Field label="Boxes" value={boxCount} onChange={setBoxCount} type="number" />
          <Field label="Total Qty" value={totalQty} onChange={setTotalQty} type="number" />
          <Field label="Gross Weight (Kg)" value={grossWeightKg} onChange={setGrossWeightKg} type="number" />
          <SearchableSelect
            label="Transport Name"
            value={transportName}
            options={transporterOptions}
            onChange={setTransportName}
            placeholder="Search & select Transporter..."
            allowCustom
            addNewLabel="+ Add Transporter"
            onAddNew={(query) =>
              setQuickAddTarget({ type: 'TRANSPORT', initialQuery: query })
            }
          />
          <Field label="LR / Docket No." value={lrNo} onChange={setLrNo} mono />
          <SelectField label="Status" value={status} options={['PACKING', 'READY', 'DISPATCHED', 'DELAYED']} onChange={(v) => setStatus(v as DispatchRecord['status'])} />
        </div>
        <div className="mt-3">
          <DriveAttachmentControl
            value={photoProofDataUrl}
            onChange={setPhotoProofDataUrl}
            categoryPrefix="DISPATCH_LR"
            refNo={dispatchNo}
            label="Attach Crate / LR / Packing Slip PDF or Photo (5 TB Drive)"
          />
        </div>
      </Modal>
      <ItemQuickAddModal
        target={quickAddTarget}
        onClose={() => setQuickAddTarget(null)}
        onCreated={(createdValue, meta) => {
          if (meta?.targetType === 'CUSTOMER') {
            setCustomerName(createdValue);
          } else if (meta?.targetType === 'SUB_ITEM') {
            setPackingMaterial(createdValue);
          } else if (meta?.targetType === 'TRANSPORT') {
            setTransportName(createdValue);
          }
          setQuickAddTarget(null);
        }}
      />
    </div>
  );
};

