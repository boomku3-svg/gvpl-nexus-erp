import React, { useEffect, useMemo, useState } from 'react';
import { AlertTriangle, CheckCircle2, ClipboardCheck, Layers, Printer, ShieldCheck } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  Field,
  InlineFormError,
  Modal,
  SaveActionButton,
  SelectField,
  StatusBadge,
  TextAreaField,
} from './UiPrimitives';
import { todayIsoDate } from '../lib/csv';
import { serializeStoreLineItems } from '../data/storeCatalog';
import {
  buildNextMrOrMivDocNo,
  DEFAULT_OUTSOURCE_SCO_META,
  DEFAULT_STORE_WH_META,
  inferSf7FromSerial,
  mergeOutsourceScoMeta,
  mergeSf7Meta,
  mergeStoreWarehouseMeta,
  parseOutsourceScoMeta,
  resolveTransactionApproval,
  stripOutsourceScoMeta,
} from '../lib/enterpriseUpgradeEngine';
import {
  buildPerSerialQcRecordPayload,
  completedStagesFromSfCode,
  evaluateGrnScOffset,
  evaluateSerialStageGate,
  SF7_STAGE_DEFS,
  sfCodeFromCompletedCount,
} from '../lib/serialSf7AndTraceEngine';
import { printApi598AndHeatCorrelation, printSf7JobCardDossier } from '../lib/enterprisePrintDossiers';
import { BLASTING_STANDARDS } from '../lib/valveLifecycleEngine';
import {
  FIRESTORE_COLLECTIONS,
  type OutsourceChallanRecord,
  type PrcRecord,
  type ValveSerialRecord,
} from '../types/erp';

// ---------------------------------------------------------------------------
// 1. GRN-SC 4-BUCKET SUBCONTRACT CONVERSION OFFSET MODAL
// ---------------------------------------------------------------------------

interface GrnScOffsetModalProps {
  challan: OutsourceChallanRecord | null;
  onClose: () => void;
}

export const GrnScOffsetModal: React.FC<GrnScOffsetModalProps> = ({ challan, onClose }) => {
  const {
    allStoreTxns,
    items,
    financialYear,
    currentMember,
    user,
    webAppSettings,
    saveRecord,
    notify,
  } = useErp();

  const [inwardDate, setInwardDate] = useState(todayIsoDate());
  const [grnScNo, setGrnScNo] = useState('');
  const [dcNo, setDcNo] = useState('');
  const [lotHeatNo, setLotHeatNo] = useState('');
  const [processedQty, setProcessedQty] = useState('0');
  const [unprocessedQty, setUnprocessedQty] = useState('0');
  const [declaredScrapQty, setDeclaredScrapQty] = useState('0');
  const [cutSampleQty, setCutSampleQty] = useState('0');
  const [unprocessedStdQty, setUnprocessedStdQty] = useState('0');
  const [holdInQuarantine, setHoldInQuarantine] = useState(true);
  const [remark, setRemark] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  useEffect(() => {
    if (!challan) return;
    const sco = parseOutsourceScoMeta(challan);
    const already = Number(challan.okQty || 0) + Number(challan.rejQty || 0) + Number(challan.wpReturnQty || 0);
    const openBal = Math.max(0, Number(challan.challanQty || 0) - already);
    setInwardDate(todayIsoDate());
    setGrnScNo(
      buildNextMrOrMivDocNo(
        'GRNSC',
        financialYear,
        allStoreTxns.map((t) => t.docNo)
      )
    );
    setDcNo(sco.dcNo || challan.challanNo);
    setLotHeatNo(sco.lotHeatNo || challan.batchNo || '');
    setProcessedQty(openBal > 0 ? String(openBal) : '0');
    setUnprocessedQty('0');
    setDeclaredScrapQty('0');
    setCutSampleQty('0');
    setUnprocessedStdQty('0');
    setHoldInQuarantine(true);
    setRemark('');
    setErr(null);
  }, [challan, financialYear, allStoreTxns]);

  if (!challan) return null;

  const scoMeta = parseOutsourceScoMeta(challan);
  const alreadyReceived = Number(challan.okQty || 0) + Number(challan.rejQty || 0) + Number(challan.wpReturnQty || 0);
  const pQty = Math.max(0, Number(processedQty) || 0);
  const uQty = Math.max(0, Number(unprocessedQty) || 0);
  const dQty = Math.max(0, Number(declaredScrapQty) || 0);
  const cQty = Math.max(0, Number(cutSampleQty) || 0);
  const stdQty = Math.max(0, Number(unprocessedStdQty) || 0);
  const jobWorkAssessable = Math.round(pQty * Number(challan.rate || 0) * 100) / 100;
  const jobWorkGstPct = Number(scoMeta.gstPercent || 18);
  const jobWorkTotalWithGst = Math.round(jobWorkAssessable * (1 + jobWorkGstPct / 100) * 100) / 100;

  const evalRes = evaluateGrnScOffset({
    sentQty: Number(challan.challanQty || 0),
    alreadyReceivedQty: alreadyReceived,
    processedQty: pQty,
    unprocessedQty: uQty,
    declaredScrapQty: dQty,
    cutSampleQty: cQty,
    unprocessedStdQty: stdQty,
  });

  const handleSave = async () => {
    if (saving) return;
    if (!grnScNo.trim()) {
      setErr('GRN-SC Doc No. is required.');
      return;
    }
    if (!evalRes.ok) {
      setErr(evalRes.errorMessage);
      return;
    }
    setErr(null);
    setSaving(true);
    try {
      const actor = currentMember?.displayName || user?.displayName || 'GVPL Store';
      const appr = resolveTransactionApproval({
        strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
        operatorMode: webAppSettings.activeOperatorMode,
        actorName: actor,
        nowStamp: new Date().toISOString().slice(0, 16),
      });

      const matchedItem = items.find(
        (it) => it.itemName.trim().toLowerCase() === challan.productName.trim().toLowerCase()
      );
      const effectiveBucket = holdInQuarantine ? 'QUARANTINE' : 'SFG';
      const whMeta = {
        ...DEFAULT_STORE_WH_META,
        warehouseBucket: effectiveBucket as 'QUARANTINE' | 'SFG',
        receiverType: 'SUBCONTRACTOR' as const,
        salesOrderRef: scoMeta.salesOrderRef,
        mrpRef: scoMeta.mrpRef,
        scoNo: scoMeta.scoNo || challan.challanNo,
        dcNo: dcNo.trim() || challan.challanNo,
        grnScNo: grnScNo.trim(),
        approvalState: appr.approvalState,
        approvedBy: appr.approvedBy,
        approvedAt: appr.approvedAt,
        processedQty: pQty,
        unprocessedQty: uQty,
        declaredScrapQty: dQty,
        cutSampleQty: cQty,
        unprocessedStdQty: stdQty,
      };
      const baseLineText = serializeStoreLineItems([
        {
          id: 'grnsc_1',
          poNo: whMeta.scoNo,
          itemCategory: matchedItem?.itemType || 'SEMI_FINISH',
          itemName: challan.productName,
          uom: matchedItem?.uom || 'NOS',
          qty: evalRes.totalAccountedQty,
          price: Number(challan.materialPrice || matchedItem?.price || 0),
          location: holdInQuarantine ? 'IQC Hold Bay' : 'SFG Store',
          rack: 'GRN-SC',
          heatBatchNo: lotHeatNo.trim() || challan.batchNo,
          remark: `SCO ${whMeta.scoNo} | Proc:${pQty} Unproc:${uQty} Scrap:${dQty} Sample:${cQty} Std:${stdQty}`,
        },
      ]);
      const lineItemsWithWh = mergeStoreWarehouseMeta(baseLineText, whMeta);

      await saveRecord(
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        null,
        {
          txnType: 'GRN',
          docNo: grnScNo.trim(),
          txnDate: inwardDate.trim() || todayIsoDate(),
          grnType: 'Subcontract Return',
          partyName: challan.vendorName,
          poNo: whMeta.scoNo,
          prcNo: challan.prcNo,
          challanInvNo: dcNo.trim() || challan.challanNo,
          challanInvDate: challan.challanDate || todayIsoDate(),
          itemName: challan.productName,
          itemCategory: matchedItem?.category || 'Semi-Finished',
          uom: matchedItem?.uom || 'NOS',
          location: holdInQuarantine ? 'IQC Hold Bay' : 'SFG Store',
          rack: 'GRN-SC',
          heatBatchNo: lotHeatNo.trim() || challan.batchNo,
          qty: evalRes.totalAccountedQty,
          returnQty: uQty + stdQty,
          acceptedQty: holdInQuarantine ? 0 : pQty,
          rejectedQty: dQty + cQty,
          missedQty: 0,
          scrapQty: dQty,
          returnedDate: inwardDate.trim() || todayIsoDate(),
          stockBefore: Number(matchedItem?.stockQty || 0),
          price: Number(challan.materialPrice || matchedItem?.price || 0),
          returnable: false,
          finalStore: !holdInQuarantine,
          issuedTo: challan.prcNo,
          lineItemsText: lineItemsWithWh,
          status: holdInQuarantine ? 'PENDING' : 'COMPLETED',
          remark: (
            remark.trim() ||
            `GRN-SC 5-Bucket Offset for ${whMeta.scoNo} (Proc:${pQty}, Unproc:${uQty}, Scrap:${dQty}, Sample:${cQty}, Std:${stdQty})`
          ).slice(0, 480),
        },
        'Store GRN-SC',
        grnScNo.trim()
      );

      const nextOk = Number(challan.okQty || 0) + pQty;
      const nextWpRet = Number(challan.wpReturnQty || 0) + uQty + stdQty;
      const nextRej = Number(challan.rejQty || 0) + dQty + cQty;
      const nextPending = Math.max(0, Number((Number(challan.challanQty || 0) - nextOk - nextWpRet - nextRej).toFixed(3)));
      const nextScoRemark = mergeOutsourceScoMeta(stripOutsourceScoMeta(challan.remark), {
        ...DEFAULT_OUTSOURCE_SCO_META,
        ...scoMeta,
        dcNo: dcNo.trim() || scoMeta.dcNo || challan.challanNo,
        grnScNo: grnScNo.trim(),
        processedQty: scoMeta.processedQty + pQty,
        unprocessedQty: scoMeta.unprocessedQty + uQty,
        declaredScrapQty: scoMeta.declaredScrapQty + dQty,
        cutSampleQty: scoMeta.cutSampleQty + cQty,
        unprocessedStdQty: (scoMeta.unprocessedStdQty || 0) + stdQty,
        lotHeatNo: lotHeatNo.trim() || scoMeta.lotHeatNo,
        approvalState: nextPending <= 0 ? 'COMPLETED' : appr.approvalState,
      });

      await saveRecord(
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        challan.id,
        {
          ...challan,
          okQty: nextOk,
          wpReturnQty: nextWpRet,
          rejQty: nextRej,
          pendingQty: nextPending,
          status: nextPending <= 0 ? 'COMPLETED' : 'PENDING',
          remark: nextScoRemark,
        },
        'Outsource GRN-SC',
        challan.challanNo
      );

      let iqcSuffix = '';
      if (holdInQuarantine && pQty > 0) {
        try {
          const repNo = buildNextMrOrMivDocNo('IQC', financialYear, []);
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            null,
            {
              reportNo: repNo,
              inspectionDate: inwardDate.trim() || todayIsoDate(),
              prcNo: challan.prcNo,
              batchNo: challan.batchNo || '',
              heatNo: lotHeatNo.trim() || challan.batchNo || '',
              productName: challan.productName,
              customerName: 'SELF',
              partyName: challan.vendorName,
              refDocNo: grnScNo.trim(),
              processName: challan.processName,
              testCategory: 'INWARD_QC',
              testMethod: 'GRN-SC QUARANTINE IQC',
              standardSpec: 'SUBCONTRACT DIMENSIONAL & HEAT CHECK',
              shellPressureBar: 0,
              seatPressureBar: 0,
              pneumaticPressureBar: 0,
              holdTimeSec: 0,
              inspectedQty: pQty,
              acceptedQty: 0,
              rejectedQty: 0,
              samplingQty: 0,
              inspectorName: actor,
              result: 'PENDING',
              qcModule: 'INWARD_QC',
              subStatus: 'INPROGRESS',
              remarks: `Quarantine Hold from ${grnScNo.trim()} (SCO ${whMeta.scoNo})`,
            },
            'Inward QC Quarantine',
            repNo
          );
          iqcSuffix = ` + IQC ${repNo} queued`;
        } catch {
          // Non-fatal if caller has Production-only role without QC write access
        }
      }

      notify(
        `GRN-SC ${grnScNo.trim()} posted (${evalRes.totalAccountedQty} NOS across 5 buckets; Remaining DC Bal: ${evalRes.remainingDcAfterOffset})${iqcSuffix}.`,
        'success'
      );
      onClose();
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Failed to post GRN-SC 5-bucket offset.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={Boolean(challan)}
      onClose={() => !saving && onClose()}
      title={`GRN-SC 4-Bucket Offset — ${challan.challanNo}`}
      subtitle={`Vendor: ${challan.vendorName} | Process: ${challan.processName} | Item: ${challan.productName}`}
      maxWidthClass="max-w-2xl"
      footer={
        <>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
          >
            Cancel
          </button>
          <SaveActionButton
            saving={saving}
            label="Post GRN-SC Offset"
            onClick={() => void handleSave()}
          />
        </>
      }
    >
      <InlineFormError message={err} />

      <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-xs">
        <div>
          <span className="text-[10px] uppercase text-[var(--gvpl-text-meta)] block">Sent Qty</span>
          <span className="font-mono font-bold">{challan.challanQty} NOS</span>
        </div>
        <div>
          <span className="text-[10px] uppercase text-[var(--gvpl-text-meta)] block">Already Offset</span>
          <span className="font-mono font-bold">{alreadyReceived} NOS</span>
        </div>
        <div>
          <span className="text-[10px] uppercase text-[var(--gvpl-text-meta)] block">Open DC Balance</span>
          <span className="font-mono font-bold text-amber-600">{evalRes.openDcBalance} NOS</span>
        </div>
        <div>
          <span className="text-[10px] uppercase text-[var(--gvpl-text-meta)] block">Remaining After</span>
          <span className={`font-mono font-bold ${evalRes.ok ? 'text-emerald-600' : 'text-rose-600'}`}>
            {evalRes.remainingDcAfterOffset} NOS
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-2.5">
        <Field label="GRN-SC Doc No. *" value={grnScNo} onChange={setGrnScNo} mono />
        <Field label="Returnable DC Ref" value={dcNo} onChange={setDcNo} mono />
        <Field label="Heat / Lot No." value={lotHeatNo} onChange={setLotHeatNo} mono />
        <Field label="Receipt Date *" value={inwardDate} onChange={setInwardDate} type="date" />
      </div>

      <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-2">
        <div className="text-xs font-bold text-[var(--gvpl-text)] flex items-center justify-between">
          <span>5-Bucket Subcontract Conversion Accounting</span>
          <span className="font-mono text-[11px] text-[var(--gvpl-accent)]">
            Accounted: {evalRes.totalAccountedQty} / {evalRes.openDcBalance} NOS
          </span>
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5">
          <Field
            label="Processed OK (SFG/IQC)"
            value={processedQty}
            onChange={setProcessedQty}
            type="number"
            mono
          />
          <Field
            label="Unprocessed Return (RAW)"
            value={unprocessedQty}
            onChange={setUnprocessedQty}
            type="number"
            mono
          />
          <Field
            label="Declared Scrap (REJ)"
            value={declaredScrapQty}
            onChange={setDeclaredScrapQty}
            type="number"
            mono
          />
          <Field
            label="Cut Sample / Destructive"
            value={cutSampleQty}
            onChange={setCutSampleQty}
            type="number"
            mono
          />
          <Field
            label="Unproc. Std Material"
            value={unprocessedStdQty}
            onChange={setUnprocessedStdQty}
            type="number"
            mono
          />
        </div>
        <div className="flex flex-wrap items-center justify-between gap-2 pt-1.5 border-t border-[var(--gvpl-border)] text-[11px] font-mono">
          <span>SAC: <strong>{scoMeta.sacCode || '998821'}</strong> • Job Rate: <strong>INR {Number(challan.rate || 0).toFixed(2)}</strong></span>
          <span>Assessable: <strong>INR {jobWorkAssessable.toLocaleString('en-IN')}</strong> • GST {jobWorkGstPct}% Total: <strong>INR {jobWorkTotalWithGst.toLocaleString('en-IN')}</strong></span>
        </div>
      </div>

      <label className="flex items-center gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold text-[var(--gvpl-text)] cursor-pointer">
        <input
          type="checkbox"
          checked={holdInQuarantine}
          onChange={(e) => setHoldInQuarantine(e.target.checked)}
        />
        <span>
          Route Processed OK qty into <strong>QUARANTINE (IQC Hold)</strong> instead of direct <strong>SFG</strong> stock
        </span>
      </label>

      <TextAreaField
        label="GRN-SC Remarks"
        value={remark}
        onChange={setRemark}
        rows={2}
        placeholder="Dimension check, heat traceability, or vendor rejection notes..."
      />
    </Modal>
  );
};

// ---------------------------------------------------------------------------
// 2. 7-BIT BINARY SF-CODE HEATMAP & PER-SERIAL ADVANCEMENT MODAL
// ---------------------------------------------------------------------------

interface Sf7BatchHeatmapModalProps {
  open: boolean;
  prc: PrcRecord | null;
  serials: ValveSerialRecord[];
  onClose: () => void;
}

export const Sf7BatchHeatmapModal: React.FC<Sf7BatchHeatmapModalProps> = ({
  open,
  prc,
  serials,
  onClose,
}) => {
  const {
    allSalesDocs,
    allQcRecords,
    qaComplianceRecords,
    companyInfo,
    currentMember,
    user,
    isAdmin,
    webAppSettings,
    saveRecord,
    notify,
  } = useErp();

  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [targetBitIndex, setTargetBitIndex] = useState<number>(1);
  const [result, setResult] = useState<'PASS' | 'HOLD' | 'FAIL'>('PASS');
  const [gaugeId, setGaugeId] = useState('');
  const [gaugeValidTill, setGaugeValidTill] = useState('');
  const [blastingStd, setBlastingStd] = useState('Sa 2.5');
  const [paintDft, setPaintDft] = useState('150');
  const [tpiStampNo, setTpiStampNo] = useState('');
  const [defectReason, setDefectReason] = useState('');
  const [overrideReason, setOverrideReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const gaugeOptions = useMemo(() => {
    return allQcRecords
      .filter((q) => q.qcModule === 'GAUGE_STOCK' || q.testCategory === 'CALIBRATION')
      .map((q) => q.refDocNo || q.reportNo)
      .filter(Boolean);
  }, [allQcRecords]);

  useEffect(() => {
    if (!open) return;
    setSelectedIds(serials.filter((s) => s.finalResult !== 'PASS').map((s) => s.id));
    setTargetBitIndex(1);
    setResult('PASS');
    setDefectReason('');
    setOverrideReason('');
    setErr(null);
  }, [open, serials]);

  const selectedSerials = useMemo(
    () => serials.filter((s) => selectedIds.includes(s.id)),
    [serials, selectedIds]
  );

  const targetStage = SF7_STAGE_DEFS[targetBitIndex] || SF7_STAGE_DEFS[1];

  const gateSummary = useMemo(() => {
    const blockers: string[] = [];
    selectedSerials.forEach((s) => {
      const check = evaluateSerialStageGate({
        serial: s,
        targetStageBitIndex: targetBitIndex,
        salesDocs: allSalesDocs,
        qcRecords: allQcRecords,
        qaRecords: qaComplianceRecords,
      });
      if (!check.allowed) blockers.push(...check.blockers);
    });
    return { allowed: blockers.length === 0, blockers };
  }, [selectedSerials, targetBitIndex, allSalesDocs, allQcRecords, qaComplianceRecords]);

  const estimatedUnitCost = useMemo(() => {
    if (!prc || Number(prc.qty || 0) <= 0) return 0;
    return Math.round((Number(prc.orderValue || 0) / Math.max(1, Number(prc.qty || 1))) * 100) / 100;
  }, [prc]);

  if (!open || !prc) return null;

  const toggleAll = (mode: 'ALL' | 'PENDING' | 'SELF_CERTIFIED' | 'NONE') => {
    if (mode === 'NONE') setSelectedIds([]);
    else if (mode === 'ALL') setSelectedIds(serials.map((s) => s.id));
    else if (mode === 'SELF_CERTIFIED') {
      setSelectedIds(
        serials.filter((s) => s.finalResult === 'PASS' && inferSf7FromSerial(s).sfCode === '1111111').map((s) => s.id)
      );
    } else setSelectedIds(serials.filter((s) => s.finalResult !== 'PASS').map((s) => s.id));
  };

  const toggleId = (id: string) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const handleAdvance = async () => {
    if (saving) return;
    if (selectedSerials.length === 0) {
      setErr('Select at least one valve serial number to advance.');
      return;
    }
    if (result === 'PASS' && !gateSummary.allowed) {
      if (!isAdmin || !overrideReason.trim()) {
        setErr(
          isAdmin
            ? 'Stage gate blocked. Resolve blockers or enter an Admin Override reason.'
            : gateSummary.blockers[0]
        );
        return;
      }
    }
    setErr(null);
    setSaving(true);
    try {
      const actor = currentMember?.displayName || user?.displayName || 'QA Engineer';
      const today = todayIsoDate();
      const appr = resolveTransactionApproval({
        strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
        operatorMode: webAppSettings.activeOperatorMode,
        actorName: actor,
        nowStamp: new Date().toISOString().slice(0, 16),
      });
      const isPendingApproval = appr.approvalState === 'PENDING_APPROVAL';
      const existingReportSet = new Set(allQcRecords.map((q) => q.reportNo));
      let qcSeq = allQcRecords.length + 1;

      for (const s of selectedSerials) {
        const curSf7 = inferSf7FromSerial(s);
        const curCompleted = completedStagesFromSfCode(curSf7.sfCode);
        const nextCount = result === 'PASS' ? Math.max(curCompleted, targetBitIndex + 1) : curCompleted;
        const nextSfCode = sfCodeFromCompletedCount(nextCount);
        const nextWarehouse =
          result === 'FAIL'
            ? 'REJECTION'
            : result === 'PASS'
              ? targetStage.defaultWarehouseAfter
              : curSf7.warehouse;
        const nextHydro = targetBitIndex === 1 ? (result === 'HOLD' ? 'PENDING' : result) : s.hydroResult;
        const nextNdt =
          targetBitIndex === 2 && result === 'PASS' && (s.ndtStatus === 'PENDING' || !s.ndtStatus)
            ? 'PASS'
            : s.ndtStatus;
        const nextFinal =
          targetBitIndex >= 5 && (result === 'PASS' || result === 'FAIL')
            ? result
            : s.finalResult;
        const nextPacking =
          targetBitIndex === 6 && result === 'PASS'
            ? s.packingNo || `FG-${prc.prcNo}`
            : s.packingNo;
        const salesOrderRef = s.soNo || curSf7.salesOrderRef || prc.soNo;

        if (targetStage.requiresQcDocPerSerial || isPendingApproval) {
          let reportNo = `QC-SF7-${prc.prcNo.replace(/[^A-Z0-9]/gi, '').slice(-6)}-${String(qcSeq).padStart(3, '0')}`;
          while (existingReportSet.has(reportNo)) {
            qcSeq++;
            reportNo = `QC-SF7-${prc.prcNo.replace(/[^A-Z0-9]/gi, '').slice(-6)}-${String(qcSeq).padStart(3, '0')}`;
          }
          existingReportSet.add(reportNo);
          qcSeq++;

          const qcPayload = buildPerSerialQcRecordPayload({
            serial: s,
            stageDef: targetStage,
            inspectorName: actor,
            inspectionDate: today,
            reportNo,
            salesOrderRef,
            mrpRef: curSf7.mrpRef,
            result,
            paintDftMicrons: Number(paintDft) || 0,
            blastingStandard: blastingStd,
            calibrationGaugeId: gaugeId.trim(),
            calibrationValidTill: gaugeValidTill.trim(),
            tpiStampNo: tpiStampNo.trim(),
            defectReason: [defectReason.trim(), overrideReason.trim() ? `Override: ${overrideReason.trim()}` : '']
              .filter(Boolean)
              .join(' | '),
            approvalState: isPendingApproval ? 'PENDING_APPROVAL' : 'APPROVED',
            stagedTransition: isPendingApproval
              ? {
                  serialId: s.id,
                  priorSfCode: curSf7.sfCode,
                  pendingSfCode: nextSfCode,
                  priorWarehouse: curSf7.warehouse,
                  pendingWarehouse: nextWarehouse,
                  pendingHydroResult: nextHydro,
                  pendingNdtStatus: nextNdt,
                  pendingFinalResult: nextFinal,
                  pendingPackingNo: nextPacking,
                  priorHydroResult: s.hydroResult,
                  priorNdtStatus: s.ndtStatus,
                  priorFinalResult: s.finalResult,
                  priorPackingNo: s.packingNo,
                }
              : undefined,
          });
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            null,
            qcPayload as unknown as Record<string, unknown>,
            'SF7 Serial QC',
            reportNo
          );
        }

        if (!isPendingApproval) {
          // Preserve existing @ASM:: metadata when updating @SF7::
          const updatedRemark = mergeSf7Meta(s.remark || '', {
            sfCode: nextSfCode,
            warehouse: nextWarehouse,
            salesOrderRef,
            mrpRef: curSf7.mrpRef,
          });

          const nextSerial: ValveSerialRecord = {
            ...s,
            hydroResult: nextHydro,
            ndtStatus: nextNdt,
            finalResult: nextFinal,
            packingNo: nextPacking,
            inspectorName: actor,
            remark: updatedRemark,
          };

          await saveRecord(
            FIRESTORE_COLLECTIONS.VALVE_SERIALS,
            s.id,
            nextSerial as unknown as Record<string, unknown>,
            'SF7 Serial Stage',
            s.serialNo
          );
        }
      }

      notify(
        isPendingApproval
          ? `Submitted ${selectedSerials.length} valve serial(s) at ${targetStage.shortLabel} (${targetStage.sfCode}) to Approvals Inbox (Pending Checker Approval).`
          : `Updated ${selectedSerials.length} valve serial(s) at ${targetStage.shortLabel} (${targetStage.sfCode}) -> ${result}.`,
        isPendingApproval ? 'info' : 'success'
      );
      onClose();
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Failed to advance SF7 serial stages.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={() => !saving && onClose()}
      title={`7-Bit Binary SF-Code Serial Tracker — ${prc.prcNo}`}
      subtitle={`${prc.productName} | Customer: ${prc.customerName || 'SELF'} | Serials: ${serials.length}`}
      maxWidthClass="max-w-5xl"
      footer={
        <div className="flex flex-wrap items-center justify-between gap-2 w-full">
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => printSf7JobCardDossier(prc, serials, companyInfo)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
            >
              <Printer className="w-3.5 h-3.5" /> Print SF7 Job Card
            </button>
            <button
              type="button"
              onClick={() => printApi598AndHeatCorrelation(serials, allQcRecords, companyInfo, prc.prcNo)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
            >
              <Printer className="w-3.5 h-3.5" /> API 598 Chart
            </button>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={onClose}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Close
            </button>
            <SaveActionButton
              saving={saving}
              label={`Advance ${selectedSerials.length} Selected`}
              onClick={() => void handleAdvance()}
            />
          </div>
        </div>
      }
    >
      <InlineFormError message={err} />

      {/* 7-Stage Heatmap Matrix */}
      <div className="space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-1.5 text-xs font-bold text-[var(--gvpl-text)]">
            <Layers className="w-4 h-4 text-[var(--gvpl-accent)]" />
            <span>Serial Progression Heatmap ({selectedSerials.length}/{serials.length} selected)</span>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            {estimatedUnitCost > 0 && (
              <span className="px-2 py-1 rounded text-[11px] font-mono font-bold bg-[var(--gvpl-header)] border border-[var(--gvpl-border)]">
                Unit Cost Rollup: INR {estimatedUnitCost.toFixed(2)} / PC
              </span>
            )}
            <button type="button" onClick={() => toggleAll('ALL')} className="px-2.5 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)]">
              Select All
            </button>
            <button type="button" onClick={() => toggleAll('PENDING')} className="px-2.5 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)]">
              Select Pending
            </button>
            <button type="button" onClick={() => toggleAll('SELF_CERTIFIED')} className="px-2.5 py-1 rounded text-[11px] font-semibold border border-emerald-500/40 text-emerald-700 dark:text-emerald-300">
              Self-Certified
            </button>
            <button type="button" onClick={() => toggleAll('NONE')} className="px-2.5 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)]">
              Clear
            </button>
          </div>
        </div>

        <div className="overflow-x-auto max-h-60 rounded-lg border border-[var(--gvpl-border)]">
          <table className="w-full text-[11px]">
            <thead className="bg-[var(--gvpl-header)] sticky top-0 border-b border-[var(--gvpl-border)]">
              <tr>
                <th className="px-2 py-1.5 text-left">Pick</th>
                <th className="px-2 py-1.5 text-left">Serial No</th>
                <th className="px-2 py-1.5 text-left">SF-Code</th>
                <th className="px-2 py-1.5 text-left">WH</th>
                {SF7_STAGE_DEFS.map((st) => (
                  <th key={st.sfCode} className="px-1.5 py-1.5 text-center">
                    <div>{st.shortLabel}</div>
                    <div className="font-mono text-[9px] text-[var(--gvpl-text-meta)]">{st.sfCode}</div>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]/70">
              {serials.map((s) => {
                const sf7 = inferSf7FromSerial(s);
                const doneCount = completedStagesFromSfCode(sf7.sfCode);
                const checked = selectedIds.includes(s.id);
                return (
                  <tr key={s.id} className={checked ? 'bg-[var(--gvpl-accent-soft)]/40' : ''}>
                    <td className="px-2 py-1.5">
                      <input
                        type="checkbox"
                        checked={checked}
                        aria-label={`Select serial ${s.serialNo}`}
                        onChange={() => toggleId(s.id)}
                      />
                    </td>
                    <td className="px-2 py-1.5 font-mono font-bold">{s.serialNo}</td>
                    <td className="px-2 py-1.5 font-mono text-[var(--gvpl-accent)]">{sf7.sfCode}</td>
                    <td className="px-2 py-1.5">
                      <StatusBadge label={sf7.warehouse} />
                    </td>
                    {SF7_STAGE_DEFS.map((st, idx) => (
                      <td key={st.sfCode} className="px-1.5 py-1.5 text-center">
                        {idx < doneCount ? (
                          <span className="inline-flex items-center justify-center px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-bold">
                            OK
                          </span>
                        ) : (
                          <span className="text-[var(--gvpl-text-meta)]">-</span>
                        )}
                      </td>
                    ))}
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>

      {/* Advancement Controls & Stage QC Metadata */}
      <div className="p-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] space-y-3">
        <div className="flex items-center gap-1.5 text-xs font-bold text-[var(--gvpl-text)]">
          <ClipboardCheck className="w-4 h-4 text-[var(--gvpl-accent)]" />
          <span>Advance Selected Serials &amp; Log Per-Serial Stage QC</span>
        </div>

        <div className="flex flex-wrap gap-1.5">
          {SF7_STAGE_DEFS.slice(1).map((st) => (
            <button
              key={st.sfCode}
              type="button"
              onClick={() => setTargetBitIndex(st.bitIndex)}
              className={`px-2.5 py-1.5 rounded-md text-xs font-semibold border transition ${
                targetBitIndex === st.bitIndex
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {st.shortLabel} ({st.sfCode})
            </button>
          ))}
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
          <SelectField
            label="Inspection Result *"
            value={result}
            options={['PASS', 'HOLD', 'FAIL']}
            onChange={(v) => setResult(v as 'PASS' | 'HOLD' | 'FAIL')}
          />
          <Field
            label="Calibration Gauge ID"
            value={gaugeId}
            onChange={setGaugeId}
            mono
            placeholder={gaugeOptions[0] || 'PG-API-01'}
          />
          <Field
            label="Cal. Valid Till"
            value={gaugeValidTill}
            onChange={setGaugeValidTill}
            type="date"
          />
          <SelectField
            label="Blasting Std (Sa)"
            value={blastingStd}
            options={[...BLASTING_STANDARDS]}
            onChange={setBlastingStd}
          />
          <Field
            label="Paint DFT (microns)"
            value={paintDft}
            onChange={setPaintDft}
            type="number"
          />
          <Field
            label="TPI / IBR Stamp No."
            value={tpiStampNo}
            onChange={setTpiStampNo}
            mono
            placeholder="IBR/TPI stamp"
          />
          <div className="sm:col-span-2">
            <Field
              label="Defect / Observation Note"
              value={defectReason}
              onChange={setDefectReason}
              placeholder="Seat leak, DFT reading, coating RAL code, or pass observation..."
            />
          </div>
        </div>

        {!gateSummary.allowed && result === 'PASS' && (
          <div className="p-2.5 rounded-lg border border-rose-300 bg-rose-50 dark:border-rose-800 dark:bg-rose-950/40 space-y-2 text-xs">
            <div className="flex items-center gap-1.5 font-bold text-rose-700 dark:text-rose-200">
              <AlertTriangle className="w-4 h-4 shrink-0" />
              <span>Stage Compliance Gate Blocked ({gateSummary.blockers.length} issue(s))</span>
            </div>
            <ul className="list-disc pl-5 space-y-0.5 text-rose-700 dark:text-rose-200">
              {gateSummary.blockers.slice(0, 4).map((b, i) => (
                <li key={i}>{b}</li>
              ))}
            </ul>
            {isAdmin && (
              <Field
                label="Admin Override Reason (Logged to QC Report)"
                value={overrideReason}
                onChange={setOverrideReason}
                placeholder="Authorized customer deviation / emergency test waiver..."
              />
            )}
          </div>
        )}

        {gateSummary.allowed && selectedSerials.length > 0 && (
          <div className="flex items-center gap-1.5 text-xs font-semibold text-emerald-700 dark:text-emerald-300">
            <CheckCircle2 className="w-4 h-4" />
            <span>
              Ready to advance {selectedSerials.length} serial(s) to {targetStage.stageName}
              {targetStage.requiresQcDocPerSerial ? ' (auto-creates per-serial QC report).' : '.'}
            </span>
          </div>
        )}
      </div>
    </Modal>
  );
};
