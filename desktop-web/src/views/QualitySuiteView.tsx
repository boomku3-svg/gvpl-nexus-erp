import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ClipboardCheck,
  Edit2,
  FileText,
  Flame,
  Gauge,
  Plus,
  Printer,
  RotateCcw,
  Send,
  ShieldCheck,
  Trash2,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { ErrorBoundary } from '../components/ErrorBoundary';
import { AdaptiveRowActions, DataGrid, StatusBadge, type ColumnDef, type RowActionItem } from '../components/UiPrimitives';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { openOfficialQualitySuitePrint } from '../lib/gvplPrintBrand';
import { openOfficialGvplGrnPrint } from '../lib/storePrint';
import { isStoreOrQcIbr } from '../lib/ibrEngine';
import { syncGaugeMaintenancePlan } from '../lib/gaugeMaintenanceSync';
import { mergeCmmCheckMeta, type CmmDimensionalCheckMeta } from '../lib/enterpriseUpgradeEngine';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  nextPrcNumber,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import { nextStoreDocNo, serializeStoreLineItems } from '../data/storeCatalog';
import {
  effectiveQcModule,
  formatQty3,
  GAUGE_TABS,
  isGaugeDueForCalibration,
  parseQualityDetails,
  serializeQualityDetails,
  type QualitySectionKey,
} from '../lib/qualityHelpers';
import {
  buildQualityRbacCapabilities,
  computeReviewedQtyForSource,
  evaluateFinalQcGaugeGate,
  roundQualQty,
  validateCompleteQcChallan,
  validateExactQtyBreakdown,
} from '../lib/qualityValidation';
import {
  FIRESTORE_COLLECTIONS,
  type OutsourceChallanRecord,
  type PrcRecord,
  type QcRecord,
  type StoreTxnRecord,
} from '../types/erp';
import {
  CompleteQcChallanModal,
  FinalInspectionCompleteModal,
  FinalInspectionLotModal,
  GaugeSendChallanModal,
  GaugeStockFormModal,
  InwardQcInspectModal,
  PdiInspectionModal,
  RejectionReviewModal,
  SarIprInspectionModal,
  TpQcCreateModal,
  VendorInspectionModal,
} from './QualitySuiteModals';
import { ValveSerialMtcTab } from '../components/ValveSerialMtcTab';
import { Capa8DTab } from './Capa8DTab';
import { QualityCompliancePhase4Tab } from './QualityPhase4Tabs';
import { IbrSuiteTab } from './IbrSuiteTab';

interface QualitySuiteViewProps {
  hydroNdtTab: React.ReactNode;
}

export const QualitySuiteView: React.FC<QualitySuiteViewProps> = ({ hydroNdtTab }) => {
  const {
    qcRecords,
    allQcRecords,
    valveSerials,
    capaRecords,
    qaComplianceRecords,
    ibrMtcs,
    qualitySubSection: section,
    setQualitySubSection: setSection,
    navigateToIbr,
    storeTxns,
    allStoreTxns,
    gateAndAuditRecords,
    prcOrders,
    allPrcOrders,
    processLogs,
    outsourceChallans,
    machineDowntime,
    allMachineDowntime,
    items,
    bomDefinitions,
    parties,
    employees,
    configMasters,
    companyInfo,
    financialYear,
    currentMember,
    user,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    agentDraftAction,
    setAgentDraftAction,
    saveRecord,
    logAdminAudit,
    deleteRecord,
    reverseWorkflowRecord,
    syncItemOperationalCounters,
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

  // Sub-tabs matching walkthrough video
  const [inwardTab, setInwardTab] = useState<'PENDING' | 'DONE' | 'TP_QC'>('PENDING');
  const [rejSource, setRejSource] = useState<'MANUFACTURING' | 'GRN' | 'MANUAL'>('MANUFACTURING');
  const [rejTab, setRejTab] = useState<'PENDING' | 'REVIEWED'>('PENDING');
  const [sarTab, setSarTab] = useState<'RUNNING' | 'FILLED'>('RUNNING');
  const [sarTypeFilter, setSarTypeFilter] = useState<'ALL' | 'IPR' | 'SAR'>('ALL');
  const [vendorTab, setVendorTab] = useState<'PENDING' | 'COMPLETED'>('PENDING');
  const [pdiTab, setPdiTab] = useState<'PENDING' | 'DONE'>('PENDING');
  const [firTab, setFirTab] = useState<'INWARD' | 'INPROGRESS' | 'COMPLETED'>('INWARD');
  const [gaugeTab, setGaugeTab] = useState<(typeof GAUGE_TABS)[number]['key']>('IN_STOCK');
  const [challanTab, setChallanTab] = useState<'PENDING' | 'COMPLETED'>('PENDING');

  // Modal targets
  const [inspectGrn, setInspectGrn] = useState<StoreTxnRecord | null>(null);
  const [overrideInwardQc, setOverrideInwardQc] = useState<QcRecord | null>(null);
  const [showTpModal, setShowTpModal] = useState(false);
  const [editingTpQc, setEditingTpQc] = useState<QcRecord | null>(null);
  const [rejModalSource, setRejModalSource] = useState<{
    sourceType: 'MANUFACTURING' | 'GRN' | 'MANUAL';
    sourceDocId?: string;
    refDocNo: string;
    prcNo?: string;
    itemName: string;
    processName?: string;
    partyName?: string;
    qty: number;
    maxAvailableQty?: number;
    existingQc?: QcRecord | null;
  } | null>(null);
  const [sarModalState, setSarModalState] = useState<{ mode: 'SAR' | 'IPR'; prc: PrcRecord | null; editing?: QcRecord | null } | null>(null);
  const [vendorInspectTarget, setVendorInspectTarget] = useState<OutsourceChallanRecord | null>(null);
  const [editingVendorQc, setEditingVendorQc] = useState<QcRecord | null>(null);
  const [pdiTarget, setPdiTarget] = useState<PrcRecord | null>(null);
  const [editingPdi, setEditingPdi] = useState<QcRecord | null>(null);
  const [firAddLotPrc, setFirAddLotPrc] = useState<PrcRecord | null>(null);
  const [firCompleteTarget, setFirCompleteTarget] = useState<QcRecord | null>(null);
  const [gaugeFormOpen, setGaugeFormOpen] = useState(false);
  const [editingGauge, setEditingGauge] = useState<QcRecord | null>(null);
  const [sendGaugeTarget, setSendGaugeTarget] = useState<QcRecord | null>(null);
  const [completeChallanTarget, setCompleteChallanTarget] = useState<QcRecord | null>(null);
  const rejConsequenceLockRef = useRef<Set<string>>(new Set());
  const inwardQcLockRef = useRef<Set<string>>(new Set());
  const firCompletionLockRef = useRef<Set<string>>(new Set());

  useEffect(() => {
    if (!agentDraftAction || agentDraftAction.type !== 'OPEN_QC') return;
    const mod = String(agentDraftAction.payload?.qcModule || '').toUpperCase();
    if (mod === 'FINAL_INSPECTION') {
      setSection('FINAL_INSPECTION');
    } else if (mod === 'INWARD_QC') {
      setSection('INWARD_QC');
    } else if (mod === 'HYDRO_NDT') {
      setSection('HYDRO_NDT');
    }
    setAgentDraftAction(null);
  }, [agentDraftAction, setAgentDraftAction]);

  const nextNo = (prefix: string) =>
    nextFyScopedDocNo(prefix, financialYear, allQcRecords.map((r) => r.reportNo), 3);

  // Partition qcRecords by module
  const byModule = useMemo(() => {
    const map: Record<string, QcRecord[]> = {};
    for (const q of qcRecords) {
      const m = effectiveQcModule(q);
      if (!map[m]) map[m] = [];
      map[m].push(q);
    }
    return map;
  }, [qcRecords]);

  const allGauges = useMemo(
    () => allQcRecords.filter((q) => effectiveQcModule(q) === 'GAUGE_STOCK'),
    [allQcRecords]
  );

  // Gauge options for dimensional parameter dropdowns
  const gaugeOptions = useMemo(() => {
    const fromStock = allGauges.map((g) => ({
      value: `${g.refDocNo || g.reportNo} - ${g.productName}`,
      label: `${g.refDocNo || g.reportNo} - ${g.productName}`,
      sublabel: parseQualityDetails(g.detailsJson).make || 'GVPL Gauge',
      badge: g.subStatus || 'IN_STOCK',
    }));
    const fromConfig = configMasters
      .filter((c) => c.masterType === 'GAUGE')
      .map((c) => ({
        value: `${c.code} - ${c.name}`,
        label: `${c.code} - ${c.name}`,
        sublabel: c.category || 'Gauge Master',
        badge: 'MASTER',
      }));
    return [...fromStock, ...fromConfig];
  }, [allGauges, configMasters]);

  // --- 1. INWARD QC DERIVED QUEUES ---
  const inwardDoneRecords = byModule['INWARD_QC'] || [];
  const tpQcRecords = byModule['TP_QC'] || [];
  const inspectedGrnDocNos = useMemo(
    () => new Set(inwardDoneRecords.map((r) => (r.refDocNo || '').trim().toLowerCase())),
    [inwardDoneRecords]
  );
  const pendingInwardGrns = useMemo(
    () =>
      storeTxns.filter(
        (t) =>
          t.txnType === 'GRN' &&
          !['VERIFIED', 'INSPECTED', 'COMPLETED'].includes(String(t.status || '').toUpperCase()) &&
          !inspectedGrnDocNos.has((t.docNo || '').trim().toLowerCase())
      ),
    [storeTxns, inspectedGrnDocNos]
  );

  // --- 2. REJECTION REVIEW DERIVED QUEUES (REMAINING-QTY ACCOUNTING) ---
  const reviewedRejections = byModule['REJECTION_REVIEW'] || [];
  interface PendingRejRow {
    id: string;
    sourceType: 'MANUFACTURING' | 'GRN' | 'MANUAL';
    refDocNo: string;
    prcNo: string;
    date: string;
    itemName: string;
    processName: string;
    partyName: string;
    qty: number;
    origQty: number;
    remark: string;
  }
  const pendingMfgRejections = useMemo<PendingRejRow[]>(
    () =>
      processLogs
        .filter((l) => Number(l.rejectedQty || 0) > 0)
        .map((l) => {
          const orig = Number(l.rejectedQty || 0);
          const reviewed = computeReviewedQtyForSource(l.id, 'MANUFACTURING', l.prcNo, reviewedRejections);
          const rem = roundQualQty(orig - reviewed);
          return {
            id: l.id,
            sourceType: 'MANUFACTURING' as const,
            refDocNo: l.prcNo,
            prcNo: l.prcNo,
            date: l.logDate,
            itemName: prcOrders.find((p) => p.prcNo === l.prcNo)?.productName || l.stageName,
            processName: l.stageName,
            partyName: l.operatorName || 'Inhouse',
            qty: rem,
            origQty: orig,
            remark: l.remark || '',
          };
        })
        .filter((r) => r.qty > 0.001),
    [processLogs, prcOrders, reviewedRejections]
  );
  const pendingGrnRejections = useMemo<PendingRejRow[]>(
    () =>
      storeTxns
        .filter((t) => t.txnType === 'GRN' && Number(t.rejectedQty || 0) > 0)
        .map((t) => {
          const orig = Number(t.rejectedQty || 0);
          const reviewed = computeReviewedQtyForSource(t.id, 'GRN', t.docNo, reviewedRejections);
          const rem = roundQualQty(orig - reviewed);
          return {
            id: t.id,
            sourceType: 'GRN' as const,
            refDocNo: t.docNo,
            prcNo: '',
            date: t.txnDate,
            itemName: t.itemName,
            processName: 'Inward QC',
            partyName: t.partyName || '-',
            qty: rem,
            origQty: orig,
            remark: t.remark || '',
          };
        })
        .filter((r) => r.qty > 0.001),
    [storeTxns, reviewedRejections]
  );
  const pendingManualRejections = useMemo<PendingRejRow[]>(
    () =>
      storeTxns
        .filter((t) => t.txnType === 'MANUAL_REJECTION')
        .map((t) => {
          const orig = Number(t.qty || t.rejectedQty || 0);
          const reviewed = computeReviewedQtyForSource(t.id, 'MANUAL', t.docNo, reviewedRejections);
          const rem = roundQualQty(orig - reviewed);
          return {
            id: t.id,
            sourceType: 'MANUAL' as const,
            refDocNo: t.docNo,
            prcNo: '',
            date: t.txnDate,
            itemName: t.itemName,
            processName: 'Store Manual Rejection',
            partyName: t.partyName || 'Main Store',
            qty: rem,
            origQty: orig,
            remark: t.remark || '',
          };
        })
        .filter((r) => r.qty > 0.001),
    [storeTxns, reviewedRejections]
  );

  // --- 3. SAR / IPR ---
  const runningJobsPrcs = useMemo(
    () => prcOrders.filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNING'),
    [prcOrders]
  );
  const sarIprReports = useMemo(() => {
    const all = [...(byModule['SAR'] || []), ...(byModule['IPR'] || [])];
    if (sarTypeFilter === 'ALL') return all;
    return all.filter((r) => effectiveQcModule(r) === sarTypeFilter);
  }, [byModule, sarTypeFilter]);

  // --- 4. VENDOR INSPECTION ---
  const vendorCompleted = byModule['VENDOR_INSPECTION'] || [];
  const inspectedChallanNos = useMemo(
    () => new Set(vendorCompleted.map((v) => (v.refDocNo || '').trim().toLowerCase())),
    [vendorCompleted]
  );
  const pendingVendorChallans = useMemo(
    () =>
      outsourceChallans.filter(
        (c) => !inspectedChallanNos.has((c.challanNo || '').trim().toLowerCase())
      ),
    [outsourceChallans, inspectedChallanNos]
  );

  // --- 5. PDI ---
  const pdiDoneRecords = byModule['PDI'] || [];
  const pdiDonePrcs = useMemo(
    () => new Set(pdiDoneRecords.map((p) => (p.prcNo || '').trim().toLowerCase())),
    [pdiDoneRecords]
  );
  const pendingPdiPrcs = useMemo(
    () =>
      prcOrders.filter(
        (p) =>
          p.status !== 'SHORT_CLOSED' &&
          !pdiDonePrcs.has((p.prcNo || '').trim().toLowerCase())
      ),
    [prcOrders, pdiDonePrcs]
  );

  // --- 6. FINAL INSPECTION (FIR) ---
  const firRecords = byModule['FINAL_INSPECTION'] || [];
  const firInprogress = useMemo(
    () =>
      firRecords.filter(
        (f) =>
          (f.subStatus || '').toUpperCase() === 'INPROGRESS' ||
          f.result === 'PENDING' ||
          (f.result === 'HOLD' && !f.subStatus)
      ),
    [firRecords]
  );
  const firCompleted = useMemo(
    () =>
      firRecords.filter(
        (f) =>
          (f.subStatus || '').toUpperCase() === 'COMPLETED' ||
          ((f.subStatus || '').toUpperCase() !== 'INPROGRESS' && f.result !== 'PENDING' && f.result !== 'HOLD')
      ),
    [firRecords]
  );
  const firOpenQtyByPrc = useMemo(() => {
    const map = new Map<string, number>();
    firInprogress.forEach((f) => {
      const k = (f.prcNo || '').trim().toLowerCase();
      if (!k) return;
      const qty = Math.max(0, Number(f.inspectedQty || 0) - Number(f.acceptedQty || 0) - Number(f.rejectedQty || 0));
      map.set(k, (map.get(k) || 0) + qty);
    });
    return map;
  }, [firInprogress]);
  const getFirRemainingPending = (p: PrcRecord): number => {
    const k = (p.prcNo || '').trim().toLowerCase();
    const baseOpen =
      Number(p.pendingQcQty || 0) > 0
        ? Number(p.pendingQcQty || 0)
        : Math.max(0, Number(p.qty || 0) - Number(p.completedQty || 0) - Number(p.rejectedQty || 0));
    const loggedOpen = firOpenQtyByPrc.get(k) || 0;
    return Math.max(0, Number((baseOpen - loggedOpen).toFixed(3)));
  };
  const firInwardPrcs = useMemo(
    () =>
      prcOrders.filter(
        (p) =>
          p.status !== 'COMPLETED' &&
          p.status !== 'SHORT_CLOSED' &&
          (Number(p.pendingQcQty || 0) > 0 || p.currentStage.trim().toLowerCase() === 'final inspection') &&
          getFirRemainingPending(p) > 0
      ),
    [prcOrders, firOpenQtyByPrc]
  );

  // --- 7. GAUGES STOCK & CALIBRATED GATE ---
  const gaugeGate = useMemo(
    () => evaluateFinalQcGaugeGate(allQcRecords, qaComplianceRecords),
    [allQcRecords, qaComplianceRecords]
  );
  const isGaugeEligibleForDueAlert = (g: QcRecord) => {
    const st = String(g.subStatus || 'IN_STOCK').trim().toUpperCase();
    return st !== 'REJECTED' && st !== 'NON_USE' && isGaugeDueForCalibration(parseQualityDetails(g.detailsJson).dueDate, 30);
  };
  const filteredGauges = useMemo(() => {
    if (gaugeTab === 'DUE_CALIBRATION') {
      return allGauges.filter(isGaugeEligibleForDueAlert);
    }
    return allGauges.filter((g) => (g.subStatus || 'IN_STOCK') === gaugeTab);
  }, [allGauges, gaugeTab]);

  // --- 8. QC CHALLAN ---
  const allQcChallans = byModule['QC_CHALLAN'] || [];
  const filteredQcChallans = useMemo(
    () =>
      allQcChallans.filter((c) =>
        challanTab === 'PENDING' ? c.subStatus !== 'COMPLETED' : c.subStatus === 'COMPLETED'
      ),
    [allQcChallans, challanTab]
  );

  // Cross-module save handlers
  const handleSaveQcDocWithId = async (id: string | null, payload: Partial<QcRecord>, label: string): Promise<string> => {
    const fullPayload = {
      reportNo: payload.reportNo || nextNo('QC'),
      inspectionDate: payload.inspectionDate || todayIsoDate(),
      prcNo: payload.prcNo || '',
      batchNo: payload.batchNo || '',
      heatNo: payload.heatNo || '',
      productName: payload.productName || '',
      customerName: payload.customerName || '',
      testCategory: payload.testCategory || payload.qcModule || 'INWARD_QC',
      testMethod: payload.testMethod || 'VISUAL_DIMENSIONAL',
      standardSpec: payload.standardSpec || 'GVPL QAP / ISO 9001',
      shellPressureBar: payload.shellPressureBar ?? 0,
      seatPressureBar: payload.seatPressureBar ?? 0,
      pneumaticPressureBar: payload.pneumaticPressureBar ?? 0,
      holdTimeSec: Math.max(0, Math.min(86400, Math.round(Number(payload.holdTimeSec ?? 0) || 0))),
      inspectedQty: payload.inspectedQty ?? 0,
      acceptedQty: payload.acceptedQty ?? 0,
      rejectedQty: payload.rejectedQty ?? 0,
      inspectorName: payload.inspectorName || 'GVPL QC Engineer',
      result: payload.result || 'PASS',
      remarks: String(payload.remarks || '').trim().slice(0, 500),
      qcModule: payload.qcModule || 'INWARD_QC',
      subStatus: payload.subStatus || 'COMPLETED',
      refDocNo: payload.refDocNo || '',
      partyName: payload.partyName || '',
      processName: payload.processName || '',
      machineName: payload.machineName || '',
      operatorName: payload.operatorName || '',
      inspectionTime: payload.inspectionTime || '',
      samplingQty: payload.samplingQty ?? 0,
      decision: payload.decision || '',
      detailsJson: payload.detailsJson || '',
      reportImageThumb: payload.reportImageThumb || '',
      consequenceApplied: Boolean(payload.consequenceApplied),
    };
    return await saveRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, id, fullPayload, label, fullPayload.reportNo);
  };

  const handleSaveQcDoc = async (id: string | null, payload: Partial<QcRecord>, label: string): Promise<void> => {
    await handleSaveQcDocWithId(id, payload, label);
  };

  const executeRejectionDownstream = async (
    rec: Partial<QcRecord>,
    sourceCtx?: {
      sourceType: 'MANUFACTURING' | 'GRN' | 'MANUAL';
      sourceDocId?: string;
      refDocNo: string;
      prcNo?: string;
      itemName: string;
      processName?: string;
      partyName?: string;
      qty: number;
    } | null
  ) => {
    const decision = (rec.decision || rec.testMethod || '').trim();
    const qty = Math.max(0, Number(rec.inspectedQty || sourceCtx?.qty || 0));
    const itemName = (rec.productName || sourceCtx?.itemName || '').trim();
    const prcNo = (rec.prcNo || sourceCtx?.prcNo || '').trim();
    const refNo = (rec.refDocNo || sourceCtx?.refDocNo || rec.reportNo || '').trim();
    const partyName = (rec.partyName || sourceCtx?.partyName || '').trim();
    const reportTag = (rec.reportNo || '').trim().toLowerCase();
    const matchedItem = items.find((i) => i.itemName.trim().toLowerCase() === itemName.toLowerCase());
    const matchedPrc = prcNo
      ? allPrcOrders.find((p) => p.prcNo.trim().toLowerCase() === prcNo.toLowerCase())
      : undefined;

    if (decision.startsWith('Accept') && qty > 0) {
      if (matchedPrc && !canWriteModule('Production')) {
        throw new Error(`Production write access required to restore ${matchedPrc.prcNo}.`);
      }
      if (matchedPrc && canWriteModule('Production')) {
        const alreadyAccepted = Boolean(
          reportTag &&
            processLogs.some(
              (l) =>
                l.prcNo.trim().toLowerCase() === matchedPrc.prcNo.trim().toLowerCase() &&
                l.actionType === 'ACCEPT' &&
                (l.remark || '').toLowerCase().includes(reportTag)
            )
        );
        if (!alreadyAccepted) {
          const nextStage = (rec.processName || sourceCtx?.processName || matchedPrc.currentStage || 'Final Inspection').trim();
          await saveRecord(
            FIRESTORE_COLLECTIONS.PROCESS_LOGS,
            null,
            {
              prcId: matchedPrc.id,
              prcNo: matchedPrc.prcNo,
              productName: matchedPrc.productName,
              batchNo: matchedPrc.batchNo,
              stageName: nextStage,
              processFrom: nextStage,
              nextStage,
              actionType: 'ACCEPT',
              logDate: todayIsoDate(),
              acceptedQty: qty,
              rejectedQty: 0,
              pendingQty: Math.max(0, Number(matchedPrc.qty || 0) - Number(matchedPrc.completedQty || 0)),
              operatorName: rec.operatorName || 'QC Deviation Approval',
              machineName: rec.machineName || '',
              remark: `Deviation accepted via ${rec.reportNo || 'REJ'}`,
            },
            'Deviation Accept Log',
            matchedPrc.prcNo
          );
          const restoredRej = Math.max(0, Number(((matchedPrc.rejectedQty || 0) - qty).toFixed(3)));
          const restoredStageStock = Number(((matchedPrc.stageStockQty || 0) + qty).toFixed(3));
          await saveRecord(
            FIRESTORE_COLLECTIONS.PRCS,
            matchedPrc.id,
            {
              rejectedQty: restoredRej,
              stageStockQty: restoredStageStock,
            },
            'Production',
            matchedPrc.prcNo
          );
          notify(`Deviation accepted for ${qty} ${matchedItem?.uom || 'NOS'} & restored to ${matchedPrc.prcNo}`, 'success');
        }
      }
    } else if (decision === 'Rework' && qty > 0) {
      const hasReworkPrc = Boolean(
        reportTag &&
          allPrcOrders.some(
            (p) => p.prcType === 'REWORK' && (p.instruction || '').toLowerCase().includes(reportTag)
          )
      );
      if (!canWriteModule('Production')) {
        throw new Error('Production write access required to spawn Rework PRC.');
      }
      if (itemName && !hasReworkPrc) {
        const reworkPrcNo = nextPrcNumber(allPrcOrders, financialYear);
        const valveCategory = (matchedItem?.category || matchedPrc?.valveCategory || '').toLowerCase().includes('cast')
          ? 'CAST'
          : 'FORGED';
        const draftPrc: PrcRecord = {
          id: '',
          prcNo: reworkPrcNo,
          prcDate: todayIsoDate(),
          targetDate: todayIsoDate(),
          customerName: matchedPrc?.customerName || 'SELF',
          soNo: matchedPrc?.soNo || '',
          soDate: matchedPrc?.soDate || '',
          custPoNo: matchedPrc?.custPoNo || '',
          productName: itemName,
          valveCategory,
          mfgRoute: 'REGULAR',
          prcType: 'REWORK',
          batchNo: matchedPrc?.batchNo || `RW-${reworkPrcNo.split('/').pop()}`,
          heatNo: matchedPrc?.heatNo || '',
          qty,
          completedQty: 0,
          rejectedQty: 0,
          currentStage: (rec.processName || sourceCtx?.processName || 'Finish Machining').trim(),
          pendingQcQty: 0,
          stageStockQty: qty,
          status: 'PLANNING',
          revisionNo: 'R0',
          instruction: `Rework from Rejection Review ${rec.reportNo || refNo}`,
          remark: rec.remarks || '',
          orderValue: qty * (matchedItem?.price || 0),
          memberUids: [],
          createdBy: '',
        };
        const reqMats = buildDefaultPrcMaterials(draftPrc, items, bomDefinitions);
        const routeSteps = buildDefaultPrcRoute(draftPrc, items, bomDefinitions, configMasters);
        await saveRecord(
          FIRESTORE_COLLECTIONS.PRCS,
          null,
          {
            ...draftPrc,
            requiredMaterialsJson: serializePrcRequiredMaterials(reqMats),
            processRouteJson: serializePrcProcessRoute(routeSteps),
            issuedQty: 0,
          },
          'Rework PRC',
          reworkPrcNo
        );
        notify(`Created Rework PRC ${reworkPrcNo} for ${itemName} (Qty ${qty})`, 'success');
      }
    } else if (decision === 'Scrap' && qty > 0) {
      const hasExistingScrap = Boolean(
        reportTag &&
          gateAndAuditRecords.some(
            (g) =>
              g.recordType === 'SCRAP_REGISTER' &&
              ((g.refDocNo || '').trim().toLowerCase() === reportTag ||
                (g.remark || '').toLowerCase().includes(reportTag))
          )
      );
      const canScrapWrite = canWriteModule('Store') || canWriteModule('Quality & NDT') || canWriteModule('Production');
      if (!canScrapWrite) {
        throw new Error('Store, Quality, or Production write access required to log Scrap Register.');
      }
      if (itemName && !hasExistingScrap) {
        const scrapDocNo = nextFyScopedDocNo(
          'SCR',
          financialYear,
          gateAndAuditRecords.filter((g) => g.recordType === 'SCRAP_REGISTER').map((g) => g.docNo),
          3
        );
        const unitWt = matchedItem?.weightKg || 0;
        await saveRecord(
          FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
          null,
          {
            recordType: 'SCRAP_REGISTER',
            docNo: scrapDocNo,
            entryDate: todayIsoDate(),
            entryTime: '',
            partyName: partyName || 'Inhouse Rejection',
            vehicleNo: '',
            driverName: '',
            driverPhone: '',
            lrNo: '',
            refDocNo: refNo,
            itemName,
            alloyGrade: matchedItem?.materialGrade || '',
            qty,
            uom: matchedItem?.uom || 'NOS',
            grossWeightKg: Number((qty * unitWt).toFixed(2)),
            tareWeightKg: 0,
            netWeightKg: Number((qty * unitWt).toFixed(2)),
            ratePerUnit: matchedItem?.price || 0,
            totalValue: Number((qty * (matchedItem?.price || 0)).toFixed(2)),
            expectedReturnDate: '',
            actualReturnDate: '',
            systemQty: qty,
            physicalQty: qty,
            varianceQty: 0,
            approvalStatus: 'NA',
            approvedBy: '',
            status: 'OPEN',
            remark: `Auto-logged from Rejection Review ${rec.reportNo || refNo}`,
          },
          'Scrap Register',
          scrapDocNo
        );
        notify(`Logged ${qty} ${matchedItem?.uom || 'NOS'} into Scrap Register (${scrapDocNo})`, 'success');
      }
    } else if (decision === 'Return to Vendor' && qty > 0) {
      const hasExistingChallan = Boolean(
        reportTag &&
          allStoreTxns.some(
            (t) => t.txnType === 'OUT_CHALLAN' && (t.remark || '').toLowerCase().includes(reportTag)
          )
      );
      const canRtvWrite = canWriteModule('Store') || canWriteModule('Quality & NDT');
      if (!canRtvWrite) {
        throw new Error('Store or Quality write access required to create Out Challan.');
      }
      if (itemName && !hasExistingChallan) {
        const challanDocNo = nextStoreDocNo(allStoreTxns, 'OUT_CHALLAN', financialYear);
        const uom = matchedItem?.uom || 'NOS';
        const rate = matchedItem?.price || 0;
        const lines = serializeStoreLineItems([
          {
            id: 'ret_1',
            poNo: '',
            itemName,
            itemCategory: matchedItem?.category || '',
            uom,
            qty,
            price: rate,
            heatBatchNo: '',
            location: 'Rejection Bay',
            rack: '',
            returnable: false,
            remark: `Vendor Return from ${rec.reportNo || refNo}`,
          },
        ]);
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          {
            txnType: 'OUT_CHALLAN',
            grnType: 'Rejection Return',
            docNo: challanDocNo,
            txnDate: todayIsoDate(),
            partyName: partyName || 'Vendor',
            poNo: '',
            challanInvNo: refNo,
            challanInvDate: todayIsoDate(),
            itemName,
            itemCategory: matchedItem?.category || '',
            uom,
            qty,
            acceptedQty: 0,
            rejectedQty: qty,
            price: rate,
            heatBatchNo: '',
            location: 'Rejection Bay',
            rack: '',
            prcNo,
            department: 'Quality',
            issuedTo: partyName || 'Vendor',
            returnable: false,
            status: 'PENDING',
            lineItemsText: lines,
            remark: `Auto Out-Challan for Rejection Return (${rec.reportNo || refNo})`,
          },
          'Store Out Challan',
          challanDocNo
        );
        notify(`Created Vendor Return Out Challan ${challanDocNo}`, 'success');
      }
    }
  };

  const handleRetryRejectionConsequence = async (row: QcRecord) => {
    if (row.consequenceApplied) {
      notify(`Downstream consequences are already applied and locked for ${row.reportNo}.`, 'info');
      return;
    }
    const lockKey = (row.id || row.reportNo || '').trim().toLowerCase();
    if (lockKey && rejConsequenceLockRef.current.has(lockKey)) return;
    if (lockKey) rejConsequenceLockRef.current.add(lockKey);
    try {
      await executeRejectionDownstream(row, undefined);
      await saveRecord(
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        row.id,
        { subStatus: 'REVIEWED', consequenceApplied: true },
        'Rejection Review',
        row.reportNo
      );
      notify(`Downstream action completed for ${row.reportNo}.`, 'success');
    } catch (err) {
      notify(
        err instanceof Error
          ? `Retry failed for ${row.reportNo}: ${err.message}`
          : `Retry failed for ${row.reportNo}.`,
        'error'
      );
    } finally {
      if (lockKey) rejConsequenceLockRef.current.delete(lockKey);
    }
  };

  const handleSaveRejectionReviewWithConsequence = async (rec: Partial<QcRecord>, adminOverride = false) => {
    const sourceCtx = rejModalSource;
    const parsedRecDetails = parseQualityDetails(rec.detailsJson);
    const sourceDocId = (sourceCtx?.sourceDocId || parsedRecDetails.sourceDocId || '').trim();
    const refNoCheck = (rec.refDocNo || sourceCtx?.refDocNo || rec.reportNo || '').trim();
    const existingRecord =
      (rec.id ? reviewedRejections.find((r) => r.id === rec.id) : undefined) ||
      (rec.reportNo
        ? reviewedRejections.find(
            (r) => r.reportNo.trim().toLowerCase() === rec.reportNo!.trim().toLowerCase()
          )
        : undefined);
    const lockKey = (rec.id || sourceDocId || rec.reportNo || refNoCheck || '').trim().toLowerCase();
    if (adminOverride && !rbac.canOverrideCompletedQc) {
      notify('Only an active Admin can override reviewed rejections.', 'error');
      return;
    }
    if (!adminOverride && !rbac.canWriteQuality) {
      notify('Permission denied: Quality & NDT Write permission required.', 'error');
      return;
    }
    const dupReport = !adminOverride && Boolean(
      rec.id ||
        reviewedRejections.some(
          (r) => rec.reportNo && r.reportNo.trim().toLowerCase() === rec.reportNo.trim().toLowerCase()
        )
    );
    if (dupReport) {
      notify(`Rejection Review ${rec.reportNo || refNoCheck} is already saved and locked against duplicates.`, 'info');
      return;
    }
    if (!adminOverride && sourceDocId && sourceCtx && sourceCtx.maxAvailableQty && Number(rec.inspectedQty || 0) > sourceCtx.maxAvailableQty + 0.001) {
      notify(`Review Qty (${rec.inspectedQty}) exceeds remaining pending rejection qty (${sourceCtx.maxAvailableQty}).`, 'error');
      return;
    }
    if (lockKey && rejConsequenceLockRef.current.has(lockKey)) return;
    if (lockKey) rejConsequenceLockRef.current.add(lockKey);

    try {
      const targetDocId = adminOverride ? rec.id || existingRecord?.id || null : null;
      const alreadyApplied = Boolean(existingRecord?.consequenceApplied);
      const savedId = await handleSaveQcDocWithId(
        targetDocId,
        { ...rec, consequenceApplied: alreadyApplied },
        'Rejection Review'
      );
      if (adminOverride) {
        await logAdminAudit(
          'Quality & NDT',
          'ADMIN_OVERRIDE',
          rec.reportNo || refNoCheck,
          `Admin overrode Rejection Review ${rec.reportNo || refNoCheck} (${rec.decision || rec.testMethod || 'Updated'})`
        );
      }
      if (alreadyApplied) {
        return;
      }

      try {
        await executeRejectionDownstream({ ...rec, id: savedId }, sourceCtx);
        await saveRecord(
          FIRESTORE_COLLECTIONS.QC_RECORDS,
          savedId,
          { subStatus: rec.subStatus || 'REVIEWED', consequenceApplied: true },
          'Rejection Review',
          rec.reportNo || refNoCheck
        );
      } catch (conseqErr) {
        try {
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            savedId,
            { subStatus: 'PARTIAL_PENDING', consequenceApplied: false },
            'Rejection Review',
            rec.reportNo || refNoCheck
          );
        } catch {
          // ignore secondary status flag error
        }
        notify(
          conseqErr instanceof Error
            ? `Review saved, but downstream action failed (${conseqErr.message}). Marked PARTIAL PENDING — click Retry Action.`
            : 'Review saved, but downstream action failed. Marked PARTIAL PENDING — click Retry Action.',
          'error'
        );
      }
    } finally {
      if (lockKey) rejConsequenceLockRef.current.delete(lockKey);
    }
  };

  const handleCompleteInwardQc = async (input: {
    grn: StoreTxnRecord;
    existingQcId?: string;
    adminOverride?: boolean;
    reportNo: string;
    okQty: number;
    rejQty: number;
    shortQty: number;
    location: string;
    remark: string;
    parameters: ReturnType<typeof parseQualityDetails>['parameters'];
    reportImageThumb: string;
    lifecycleDetails?: Partial<ReturnType<typeof parseQualityDetails>>;
    cmmMeta?: CmmDimensionalCheckMeta;
  }) => {
    const {
      grn,
      existingQcId,
      adminOverride = false,
      reportNo,
      okQty,
      rejQty,
      shortQty,
      location,
      remark,
      parameters,
      reportImageThumb,
      lifecycleDetails,
      cmmMeta,
    } = input;
    const liveGrn = storeTxns.find((s) => s.id === grn.id) || grn;
    const maxGrnQty = Number(liveGrn.qty || 0);
    const qtyCheck = validateExactQtyBreakdown({
      parts: [
        { label: 'OK Qty', value: Number(okQty) || 0 },
        { label: 'Rejected Qty', value: Number(rejQty) || 0 },
        { label: 'Short Qty', value: Number(shortQty) || 0 },
      ],
      expectedQty: maxGrnQty,
      expectedLabel: 'GRN Qty',
    });
    if (!qtyCheck.valid) {
      notify(qtyCheck.errors[0], 'error');
      return;
    }
    const existingQc = existingQcId ? allQcRecords.find((q) => q.id === existingQcId) : undefined;
    const alreadyDoneQc = allQcRecords.some(
      (q) =>
        effectiveQcModule(q) === 'INWARD_QC' &&
        (q.refDocNo || '').trim().toLowerCase() === (liveGrn.docNo || '').trim().toLowerCase()
    );
    if (
      !adminOverride &&
      (alreadyDoneQc ||
        String(liveGrn.status || '').toUpperCase() === 'VERIFIED' ||
        String(liveGrn.status || '').toUpperCase() === 'INSPECTED' ||
        String(liveGrn.status || '').toUpperCase() === 'COMPLETED')
    ) {
      notify(`Inward QC for GRN ${liveGrn.docNo} is already completed and locked.`, 'info');
      return;
    }
    if (adminOverride && !isAdmin) {
      notify('Only an active Admin can override completed Inward QC records.', 'error');
      return;
    }
    if (inwardQcLockRef.current.has(liveGrn.id)) return;
    inwardQcLockRef.current.add(liveGrn.id);
    try {
      const baseDetails = serializeQualityDetails({
        ...(existingQc ? parseQualityDetails(existingQc.detailsJson) : {}),
        ...(lifecycleDetails || {}),
        grnId: liveGrn.id,
        grnType: liveGrn.grnType,
        poNo: liveGrn.poNo,
        challanNo: liveGrn.challanInvNo,
        challanDate: liveGrn.challanInvDate,
        location,
        uom: liveGrn.uom,
        price: liveGrn.price,
        shortQty,
        parameters,
      });
      const details = cmmMeta ? mergeCmmCheckMeta(baseDetails, cmmMeta) : baseDetails;
      const computedResult: QcRecord['result'] =
        rejQty > 0 && okQty === 0
          ? 'FAIL'
          : cmmMeta && !cmmMeta.tolerancePass
          ? okQty > 0
            ? 'HOLD'
            : 'FAIL'
          : 'PASS';
      const qcPayload: Partial<QcRecord> = {
        ...(existingQc || {}),
        reportNo,
        inspectionDate: existingQc?.inspectionDate || todayIsoDate(),
        qcModule: 'INWARD_QC',
        subStatus: 'INWARD_DONE',
        testCategory: 'INWARD_QC',
        testMethod: 'INWARD_GATE_QC',
        refDocNo: liveGrn.docNo,
        productName: liveGrn.itemName || 'GRN Item',
        partyName: liveGrn.partyName || 'Vendor',
        batchNo: liveGrn.heatBatchNo,
        inspectedQty: liveGrn.qty,
        acceptedQty: okQty,
        rejectedQty: rejQty,
        result: computedResult,
        detailsJson: details,
        reportImageThumb,
        remarks: remark,
      };
      const savedQcId = await handleSaveQcDocWithId(
        adminOverride && existingQcId ? existingQcId : null,
        qcPayload,
        'Inward QC'
      );
      const prevOkQty = Number(existingQc?.acceptedQty ?? liveGrn.acceptedQty ?? 0);
      const wasQuarantined =
        !adminOverride &&
        (liveGrn.status || '').toUpperCase() === 'PENDING' &&
        Number(liveGrn.acceptedQty || 0) <= 0;
      const updatedGrn: StoreTxnRecord = {
        ...liveGrn,
        acceptedQty: okQty,
        rejectedQty: rejQty,
        missedQty: shortQty,
        rack: location || liveGrn.rack,
        status: 'VERIFIED',
        remark: remark || liveGrn.remark,
      };
      if (liveGrn.id) {
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          liveGrn.id,
          { ...updatedGrn },
          'Store GRN',
          liveGrn.docNo
        );
      }

      if (adminOverride) {
        await logAdminAudit(
          'Quality & NDT',
          'ADMIN_OVERRIDE',
          reportNo,
          `Admin overrode Inward QC ${reportNo} for GRN ${liveGrn.docNo} (OK: ${prevOkQty} -> ${okQty})`
        );
      }

      const linkedIirTxns = storeTxns.filter(
        (s) =>
          s.txnType === 'INSPECTION' &&
          ((s.challanInvNo || '').trim().toLowerCase() === (liveGrn.docNo || '').trim().toLowerCase() ||
            ((s.poNo || '').trim() &&
              (s.poNo || '').trim().toLowerCase() === (liveGrn.poNo || '').trim().toLowerCase() &&
              (s.itemName || '').trim().toLowerCase() === (liveGrn.itemName || '').trim().toLowerCase() &&
              (s.heatBatchNo || '').trim().toLowerCase() === (liveGrn.heatBatchNo || '').trim().toLowerCase()))
      );
      const updatedIirMap = new Map<string, StoreTxnRecord>();
      for (const iir of linkedIirTxns) {
        if (!iir.id) continue;
        const nextIir: StoreTxnRecord = {
          ...iir,
          acceptedQty: okQty,
          rejectedQty: rejQty,
          missedQty: shortQty,
          location: location || iir.location,
          status: 'COMPLETED',
          remark: remark || iir.remark,
        };
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          iir.id,
          { ...nextIir },
          'Store Inspection',
          iir.docNo
        );
        updatedIirMap.set(iir.id, nextIir);
      }

      const nextStoreTxns = storeTxns.map((s) =>
        s.id === liveGrn.id ? updatedGrn : updatedIirMap.get(s.id) || s
      );
      const optimisticQc = {
        ...(qcPayload as QcRecord),
        id: savedQcId || existingQc?.id || `iqc_${Date.now()}`,
      };
      const nextQcRecords =
        adminOverride && existingQcId
          ? allQcRecords.map((q) => (q.id === existingQcId ? { ...q, ...optimisticQc } : q))
          : [optimisticQc, ...allQcRecords];
      let parsedItemNames: string[] = [];
      if (liveGrn.lineItemsText && liveGrn.lineItemsText.trim().startsWith('[')) {
        try {
          const parsedLines = JSON.parse(liveGrn.lineItemsText) as Array<{ itemName?: string }>;
          if (Array.isArray(parsedLines)) {
            parsedItemNames = parsedLines.map((ln) => (ln.itemName || '').trim()).filter(Boolean);
          }
        } catch {
          parsedItemNames = [];
        }
      }
      const affectedItems = Array.from(
        new Set([...parsedItemNames, liveGrn.itemName?.trim() || ''].filter(Boolean))
      );
      await syncItemOperationalCounters({
        storeTxns: nextStoreTxns,
        qcRecords: nextQcRecords,
        reconcileStockItemNames: affectedItems,
      });
      notify(
        adminOverride
          ? `Admin Override saved for Inward QC ${reportNo} (Net Stock Delta: ${Number((okQty - prevOkQty).toFixed(3))}).`
          : wasQuarantined
          ? `Inward QC ${reportNo} passed: Released +${okQty} ${liveGrn.uom} from QC Quarantine to usable Store stock.`
          : `Inward QC ${reportNo} completed & synced with Store GRN ${liveGrn.docNo}`,
        'success'
      );
    } finally {
      inwardQcLockRef.current.delete(liveGrn.id);
    }
  };

  const handleCompleteFirLot = async (
    lot: QcRecord,
    okQty: number,
    rejQty: number,
    remarks: string,
    adminOverride = false,
    cmmMeta?: CmmDimensionalCheckMeta
  ) => {
    const liveLot = allQcRecords.find((q) => q.id === lot.id) || lot;
    const isAlreadyDone = String(liveLot.subStatus || '').toUpperCase() === 'COMPLETED';
    if (isAlreadyDone && !rbac.canOverrideCompletedQc) {
      notify(`Final Inspection ${liveLot.reportNo} is already completed and locked against duplicate stock credit.`, 'info');
      return;
    }
    if (!isAlreadyDone && !rbac.canModifyQuality) {
      notify('Permission denied: Quality & NDT Modify permission required to complete Final Inspection.', 'error');
      return;
    }
    if (!isAlreadyDone && !gaugeGate.allowed) {
      notify(gaugeGate.reason || 'Final QC blocked: no valid calibrated gauge available.', 'error');
      return;
    }
    const lotExpected = Number(liveLot.inspectedQty) > 0 ? Number(liveLot.inspectedQty) : okQty + rejQty;
    const qtyCheck = validateExactQtyBreakdown({
      parts: [
        { label: 'Accepted (OK) Qty', value: okQty },
        { label: 'Rejected Qty', value: rejQty },
      ],
      expectedQty: lotExpected,
      expectedLabel: 'Lot Qty',
    });
    if (!qtyCheck.valid) {
      notify(qtyCheck.errors[0], 'error');
      return;
    }
    if (liveLot.id && firCompletionLockRef.current.has(liveLot.id)) return;
    if (liveLot.id) firCompletionLockRef.current.add(liveLot.id);
    try {
      const prevOk = isAlreadyDone ? Number(liveLot.acceptedQty || 0) : 0;
      const prevRej = isAlreadyDone ? Number(liveLot.rejectedQty || 0) : 0;
      const deltaOk = Number((okQty - prevOk).toFixed(3));
      const deltaRej = Number((rejQty - prevRej).toFixed(3));
      const nextDetailsJson = cmmMeta
        ? mergeCmmCheckMeta(liveLot.detailsJson || '', cmmMeta)
        : liveLot.detailsJson || '';
      const computedFirResult: QcRecord['result'] =
        okQty <= 0
          ? 'FAIL'
          : cmmMeta && !cmmMeta.tolerancePass
          ? 'HOLD'
          : 'PASS';

      const completedLotPatch: Partial<QcRecord> = {
        ...liveLot,
        qcModule: 'FINAL_INSPECTION',
        testCategory: liveLot.testCategory || 'FINAL_INSPECTION',
        subStatus: 'COMPLETED',
        acceptedQty: okQty,
        rejectedQty: rejQty,
        result: computedFirResult,
        detailsJson: nextDetailsJson,
        remarks,
      };
      await handleSaveQcDoc(liveLot.id, completedLotPatch, 'Final Inspection');

      const nextQcs = allQcRecords.map((q) =>
        q.id === liveLot.id ? ({ ...q, ...completedLotPatch } as QcRecord) : q
      );
      let nextPrcs = allPrcOrders;

      const matchedPrc = allPrcOrders.find((p) => p.prcNo.toLowerCase() === (liveLot.prcNo || '').toLowerCase());
      if (matchedPrc) {
        const nextDone = Math.max(0, Math.min(matchedPrc.qty, Number(((matchedPrc.completedQty || 0) + deltaOk).toFixed(3))));
        const nextRej = Math.max(0, Number(((matchedPrc.rejectedQty || 0) + deltaRej).toFixed(3)));
        const nextPendingQc = Math.max(0, Number(((matchedPrc.pendingQcQty || 0) - deltaOk - deltaRej).toFixed(3)));
        const nextStatus: PrcRecord['status'] =
          nextDone + nextRej >= matchedPrc.qty && nextPendingQc <= 0
            ? 'COMPLETED'
            : matchedPrc.status === 'PLANNING' || isAlreadyDone
            ? 'IN_PROGRESS'
            : matchedPrc.status;
        await saveRecord(
          FIRESTORE_COLLECTIONS.PRCS,
          matchedPrc.id,
          {
            ...matchedPrc,
            completedQty: nextDone,
            rejectedQty: nextRej,
            pendingQcQty: nextPendingQc,
            status: nextStatus,
          },
          'Production',
          matchedPrc.prcNo
        );
        nextPrcs = allPrcOrders.map((p) =>
          p.id === matchedPrc.id
            ? {
                ...p,
                completedQty: nextDone,
                rejectedQty: nextRej,
                pendingQcQty: nextPendingQc,
                status: nextStatus,
              }
            : p
        );
      }
      if (isAlreadyDone && adminOverride) {
        await logAdminAudit(
          'Quality & NDT',
          'ADMIN_OVERRIDE',
          liveLot.reportNo,
          `Admin overrode Final Inspection ${liveLot.reportNo} (OK: ${prevOk} -> ${okQty}, Rej: ${prevRej} -> ${rejQty})`
        );
      }
      await syncItemOperationalCounters({
        qcRecords: nextQcs,
        prcOrders: nextPrcs,
        reconcileStockItemNames: liveLot.productName?.trim() ? [liveLot.productName.trim()] : undefined,
      });
      notify(
        isAlreadyDone && adminOverride
          ? `Admin Override saved for ${liveLot.reportNo}. Net FG stock delta: ${deltaOk >= 0 ? '+' : ''}${deltaOk}.`
          : okQty > 0
          ? `Final Inspection ${liveLot.reportNo} completed. Credited +${okQty} Finish Goods stock.`
          : `Final Inspection ${liveLot.reportNo} completed (${rejQty} rejected).`,
        'success'
      );
    } finally {
      if (liveLot.id) firCompletionLockRef.current.delete(liveLot.id);
    }
  };

  const handleSendGaugeWithChallan = async (payload: {
    gauge: QcRecord;
    challanNo: string;
    challanType: string;
    partyName: string;
    handoverTo: string;
    remark: string;
  }) => {
    const { gauge, challanNo, challanType, partyName, handoverTo, remark } = payload;
    const gDetails = parseQualityDetails(gauge.detailsJson);
    const nextGaugeStatus = challanType === 'Calibration' ? 'IN_CALIBRATION' : 'ISSUED';
    await handleSaveQcDoc(
      gauge.id,
      {
        ...gauge,
        subStatus: nextGaugeStatus,
        partyName,
        remarks: remark || gauge.remarks,
      },
      'Gauges Stock'
    );
    const chDetails = serializeQualityDetails({
      gaugeCode: gDetails.gaugeCode || gauge.refDocNo,
      challanType,
      handoverTo,
      issueTo: partyName,
      linkedGaugeRecordId: gauge.id,
    });
    await handleSaveQcDoc(
      null,
      {
        reportNo: challanNo,
        inspectionDate: todayIsoDate(),
        qcModule: 'QC_CHALLAN',
        subStatus: 'PENDING',
        testCategory: 'QC_CHALLAN',
        testMethod: challanType,
        refDocNo: gDetails.gaugeCode || gauge.refDocNo,
        productName: gauge.productName,
        partyName,
        operatorName: handoverTo,
        inspectedQty: 1,
        acceptedQty: 0,
        rejectedQty: 0,
        result: 'PENDING',
        detailsJson: chDetails,
        remarks: remark,
      },
      'QC Challan'
    );
    notify(`QC Challan ${challanNo} issued and Gauge moved to ${nextGaugeStatus.replace('_', ' ')}`, 'success');
  };

  const handleCompleteQcChallan = async (
    challan: QcRecord,
    certNo: string,
    calDate: string,
    dueDate: string,
    remark: string
  ) => {
    if (!rbac.canModifyQuality) {
      notify('Permission denied: Quality & NDT Modify permission required.', 'error');
      return;
    }
    const cDet = parseQualityDetails(challan.detailsJson);
    const challanType = cDet.challanType || challan.testMethod || '';
    const check = validateCompleteQcChallan({ challanType, certNo, calDate, dueDate });
    if (!check.valid) {
      notify(check.errors[0], 'error');
      return;
    }
    await handleSaveQcDoc(
      challan.id,
      {
        ...challan,
        subStatus: 'COMPLETED',
        acceptedQty: 1,
        result: 'PASS',
        detailsJson: serializeQualityDetails({ ...cDet, certNo, calDate, dueDate }),
        remarks: remark || challan.remarks,
      },
      'QC Challan'
    );
    if (cDet.linkedGaugeRecordId) {
      const linkedGauge = allGauges.find((g) => g.id === cDet.linkedGaugeRecordId);
      if (linkedGauge) {
        const gd = parseQualityDetails(linkedGauge.detailsJson);
        const updatedDetailsJson = serializeQualityDetails({
          ...gd,
          certNo: certNo || gd.certNo,
          calDate: calDate || gd.calDate,
          dueDate: dueDate || gd.dueDate,
        });
        const updatedGaugePayload = {
          ...linkedGauge,
          subStatus: 'IN_STOCK',
          detailsJson: updatedDetailsJson,
        };
        await handleSaveQcDoc(linkedGauge.id, updatedGaugePayload, 'Gauges Stock');
        await syncGaugeMaintenancePlan({
          source: 'GAUGE',
          gaugeRecord: updatedGaugePayload,
          allQcRecords,
          machineDowntime: allMachineDowntime.length > 0 ? allMachineDowntime : machineDowntime,
          financialYear,
          actorName: currentMember?.displayName || 'GVPL QC Engineer',
          saveRecord,
          notify,
        }).catch(() => {});
      }
    }
    notify(`QC Challan ${challan.reportNo} completed & Gauge returned to In Stock`, 'success');
  };

  const navTabs: Array<{ key: QualitySectionKey; label: string; badge?: number }> = [
    { key: 'INWARD_QC', label: 'Inward QC', badge: pendingInwardGrns.length },
    { key: 'REJECTION_REVIEW', label: 'Rejection Review', badge: pendingMfgRejections.length + pendingGrnRejections.length + pendingManualRejections.length },
    { key: 'SAR_IPR', label: 'SAR / IPR', badge: runningJobsPrcs.length },
    { key: 'VENDOR_INSPECTION', label: 'Vendor Inspection', badge: pendingVendorChallans.length },
    { key: 'PDI', label: 'PDI', badge: pendingPdiPrcs.length },
    { key: 'FINAL_INSPECTION', label: 'Final Inspection', badge: firInprogress.length },
    { key: 'GAUGES_STOCK', label: 'Gauges & Inst.', badge: allGauges.filter(isGaugeEligibleForDueAlert).length },
    { key: 'QC_CHALLAN', label: 'QC Challan', badge: allQcChallans.filter((c) => c.subStatus !== 'COMPLETED').length },
    { key: 'HYDRO_NDT', label: 'Hydro / NDT Tests' },
    { key: 'SERIALS_MTC', label: 'Serials & 3.1 MTC', badge: valveSerials.length },
    { key: 'CAPA_8D', label: 'Complaints & CAPA 8D', badge: capaRecords.filter((c) => c.status !== 'CLOSED').length },
    { key: 'CALIBRATION', label: 'NABL Calibration', badge: qaComplianceRecords.filter((r) => r.recordType === 'CALIBRATION').length },
    { key: 'TPI_INSPECTION', label: 'TPI Witness & QAP', badge: qaComplianceRecords.filter((r) => r.recordType === 'TPI_INSPECTION').length },
    { key: 'DOC_VAULT', label: 'Controlled Doc Vault', badge: qaComplianceRecords.filter((r) => r.recordType === 'DOC_VAULT').length },
    { key: 'IBR', label: 'IBR Forging & MTC', badge: ibrMtcs.filter((m) => m.qty - m.used > 0).length },
  ];

  // Shared print/reverse/delete actions for QcRecord grids
  const qcRowActions = (row: QcRecord, extraActions: RowActionItem[] = [], inlineLeading?: React.ReactNode) => {
    const mod = effectiveQcModule(row);
    const isReversibleStage =
      mod !== 'GAUGES_STOCK' &&
      !(String(row.result || 'PENDING').toUpperCase() === 'PENDING' && String(row.subStatus || '').toUpperCase() !== 'COMPLETED');
    return (
      <AdaptiveRowActions
        inlineLeading={inlineLeading}
        actions={[
          ...extraActions,
          {
            id: 'print-qc',
            label: `Print ${row.reportNo}`,
            icon: <Printer className="w-3.5 h-3.5" />,
            iconOnlyInline: true,
            inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
            onClick: () => openOfficialQualitySuitePrint(row, companyInfo),
          },
          {
            id: 'reverse-qc',
            label: `Reverse Stage (${row.reportNo})`,
            icon: <RotateCcw className="w-3.5 h-3.5" />,
            group: 'reverse',
            iconOnlyInline: true,
            inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
            hidden: !(rbac.canModifyQuality && isReversibleStage),
            onClick: () =>
              void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, row.id, 'Quality', row.reportNo),
          },
          {
            id: 'delete-qc',
            label: `Delete ${row.reportNo}`,
            icon: <Trash2 className="w-3.5 h-3.5" />,
            group: 'delete',
            iconOnlyInline: true,
            inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
            hidden: !rbac.canDeleteQuality,
            onClick: () =>
              void deleteRecord(FIRESTORE_COLLECTIONS.QC_RECORDS, row.id, 'Quality', row.reportNo),
          },
        ]}
      />
    );
  };

  // Column definitions
  const pendingInwardCols: ColumnDef<StoreTxnRecord>[] = [
    { key: 'docNo', label: 'GRN No.', mono: true, accessor: (r) => r.docNo },
    { key: 'txnDate', label: 'GRN Date', mono: true, accessor: (r) => r.txnDate },
    { key: 'partyName', label: 'Party / Supplier', accessor: (r) => r.partyName || '-' },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.itemName },
    { key: 'poNo', label: 'PO / Challan', mono: true, accessor: (r) => `${r.poNo || '-'} / ${r.challanInvNo || '-'}` },
    { key: 'heatBatchNo', label: 'Batch / Heat', mono: true, accessor: (r) => r.heatBatchNo || '-' },
    { key: 'qty', label: 'GRN Qty', align: 'right', mono: true, accessor: (r) => `${formatQty3(r.qty)} ${r.uom}` },
  ];

  const inwardDoneCols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'IIR No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'refDocNo', label: 'GRN No.', mono: true, accessor: (r) => r.refDocNo || '-' },
    { key: 'partyName', label: 'Supplier', accessor: (r) => r.partyName || '-' },
    { key: 'productName', label: 'Item', accessor: (r) => r.productName },
    { key: 'okRej', label: 'OK / Rej / Short', align: 'right', mono: true, accessor: (r) => `${r.acceptedQty} / ${r.rejectedQty} / ${parseQualityDetails(r.detailsJson).shortQty || 0}` },
    { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
  ];

  const tpQcCols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'T.P. QC No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'productName', label: 'Item', accessor: (r) => r.productName },
    { key: 'partyName', label: 'T.P. Agency / Lab', accessor: (r) => r.partyName || '-' },
    { key: 'testMethod', label: 'Test Type', accessor: (r) => r.testMethod },
    { key: 'batchNo', label: 'Batch', mono: true, accessor: (r) => r.batchNo || '-' },
    { key: 'result', label: 'Status', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
  ];

  const reviewedRejCols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'Review No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'refDocNo', label: 'Source Ref', mono: true, accessor: (r) => r.refDocNo || r.prcNo || '-' },
    { key: 'productName', label: 'Item', accessor: (r) => r.productName },
    { key: 'qty', label: 'Qty', align: 'right', mono: true, accessor: (r) => String(r.inspectedQty) },
    {
      key: 'decision',
      label: 'Decision',
      accessor: (r) => `${r.decision || '-'}${r.subStatus === 'PARTIAL_PENDING' ? ' (PARTIAL PENDING)' : ''}`,
      render: (r) => (
        <div className="flex flex-wrap items-center gap-1">
          <StatusBadge label={r.decision || r.result} />
          {r.subStatus === 'PARTIAL_PENDING' && <StatusBadge label="PARTIAL PENDING" />}
        </div>
      ),
    },
    { key: 'machine', label: 'Machine / Operator', accessor: (r) => [r.machineName, r.operatorName].filter(Boolean).join(' / ') || '-' },
  ];

  const sarFilledCols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'Report No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'mod', label: 'Type', accessor: (r) => effectiveQcModule(r), render: (r) => <StatusBadge label={effectiveQcModule(r)} /> },
    { key: 'date', label: 'Date & Time', mono: true, accessor: (r) => `${r.inspectionDate} ${r.inspectionTime || ''}` },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
    { key: 'productName', label: 'Product', accessor: (r) => r.productName },
    { key: 'process', label: 'Process / Machine', accessor: (r) => [r.processName, r.machineName].filter(Boolean).join(' • ') || '-' },
    { key: 'operator', label: 'Operator', accessor: (r) => r.operatorName || '-' },
    { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
  ];

  const gaugeCols: ColumnDef<QcRecord>[] = [
    { key: 'code', label: 'Gauge Code', mono: true, accessor: (r) => r.refDocNo || r.reportNo },
    { key: 'name', label: 'Gauge / Instrument Name', accessor: (r) => r.productName },
    { key: 'cat', label: 'Category', accessor: (r) => parseQualityDetails(r.detailsJson).category || r.testMethod },
    { key: 'make', label: 'Make / LC', accessor: (r) => { const d = parseQualityDetails(r.detailsJson); return [d.make, d.leastCount].filter(Boolean).join(' • ') || '-'; } },
    { key: 'cal', label: 'Cal. Date', mono: true, accessor: (r) => parseQualityDetails(r.detailsJson).calDate || '-' },
    { key: 'due', label: 'Due Date', mono: true, accessor: (r) => parseQualityDetails(r.detailsJson).dueDate || '-' },
    { key: 'status', label: 'Status', accessor: (r) => r.subStatus || 'IN_STOCK', render: (r) => <StatusBadge label={(r.subStatus || 'IN_STOCK').replace(/_/g, ' ')} /> },
  ];

  const qcChallanCols: ColumnDef<QcRecord>[] = [
    { key: 'reportNo', label: 'Challan No.', mono: true, accessor: (r) => r.reportNo },
    { key: 'date', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
    { key: 'type', label: 'Type', accessor: (r) => parseQualityDetails(r.detailsJson).challanType || r.testMethod },
    { key: 'ref', label: 'Gauge Code', mono: true, accessor: (r) => r.refDocNo || '-' },
    { key: 'item', label: 'Gauge / Item', accessor: (r) => r.productName },
    { key: 'party', label: 'Lab / Party / Handover', accessor: (r) => [r.partyName, r.operatorName].filter(Boolean).join(' • ') || '-' },
    { key: 'status', label: 'Status', accessor: (r) => r.subStatus || 'PENDING', render: (r) => <StatusBadge label={r.subStatus || 'PENDING'} /> },
  ];

  const currentPendingRejs =
    rejSource === 'MANUFACTURING'
      ? pendingMfgRejections
      : rejSource === 'GRN'
      ? pendingGrnRejections
      : pendingManualRejections;

  return (
    <div className="space-y-4">
      {/* Top 9-module Quality Suite navigation pills */}
      <div className="flex flex-wrap gap-1.5 p-2 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
        {navTabs.map((tab) => {
          const active = section === tab.key;
          return (
            <button
              key={tab.key}
              type="button"
              onClick={() => setSection(tab.key)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition ${
                active
                  ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                  : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)] border border-[var(--gvpl-border)]'
              }`}
            >
              <span>{tab.label}</span>
              {typeof tab.badge === 'number' && tab.badge > 0 && (
                <span
                  className={`px-1.5 py-0.2 rounded-full text-[10px] font-mono font-bold ${
                    active ? 'bg-white/25 text-white' : 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                  }`}
                >
                  {tab.badge}
                </span>
              )}
            </button>
          );
        })}
      </div>

      <ErrorBoundary
        compact
        resetKey={section}
        moduleName={`Quality & NDT (${section})`}
        onResetSubTab={section !== 'INWARD_QC' ? () => setSection('INWARD_QC') : undefined}
        resetSubTabLabel="Switch to Inward QC"
      >
        {/* 1. INWARD QC */}
        {section === 'INWARD_QC' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-1.5">
              {(
                [
                  ['PENDING', `Pending Inward (${pendingInwardGrns.length})`],
                  ['DONE', `Inward Done (${inwardDoneRecords.length})`],
                  ['TP_QC', `Pending T.P. QC (${tpQcRecords.length})`],
                ] as const
              ).map(([k, lbl]) => (
                <button
                  key={k}
                  type="button"
                  onClick={() => setInwardTab(k)}
                  className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                    inwardTab === k
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>
            {rbac.canWriteQuality && (
              <button
                type="button"
                onClick={() => {
                  setEditingTpQc(null);
                  setShowTpModal(true);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Add T.P. QC
              </button>
            )}
          </div>

          {inwardTab === 'PENDING' && (
            <DataGrid
              rows={pendingInwardGrns}
              columns={pendingInwardCols}
              onExport={(f) => exportToCsv('GVPL_Pending_Inward_QC.csv', pendingInwardCols.map((c) => c.label), f.map((r) => pendingInwardCols.map((c) => c.accessor(r))))}
              renderActions={(row) => (
                <AdaptiveRowActions
                  align="right"
                  actions={[
                    {
                      id: `print-grn-${row.id}`,
                      label: 'Print GRN',
                      icon: <Printer className="w-3.5 h-3.5" />,
                      onClick: () => openOfficialGvplGrnPrint(row, companyInfo, parties),
                      inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
                      iconOnlyInline: true,
                    },
                    {
                      id: `inspect-grn-${row.id}`,
                      label: 'Inspect',
                      icon: <ClipboardCheck className="w-3.5 h-3.5" />,
                      onClick: () => setInspectGrn(row),
                      hidden: !rbac.canWriteQuality,
                      inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                    },
                    {
                      id: `log-ibr-${row.id}`,
                      label: 'Log IBR',
                      icon: <Flame className="w-3.5 h-3.5" />,
                      onClick: () =>
                        navigateToIbr({
                          targetTab: 'INTAKE',
                          certDate: row.challanInvDate || row.txnDate,
                          heatNo: row.heatBatchNo || '',
                          invoiceNo: row.challanInvNo || row.docNo,
                          qty: Number(row.qty || 0),
                          description: row.itemName,
                          sourceModule: 'INWARD_QC',
                          docUrl: '',
                        }),
                      hidden: !(rbac.canWriteQuality && isStoreOrQcIbr(row.itemName, row.remark, items, row.poNo)),
                      inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded-md text-xs font-semibold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/25',
                    },
                  ]}
                />
              )}
            />
          )}

          {inwardTab === 'DONE' && (
            <DataGrid
              rows={inwardDoneRecords}
              columns={inwardDoneCols}
              onExport={(f) => exportToCsv('GVPL_Inward_QC_Done.csv', inwardDoneCols.map((c) => c.label), f.map((r) => inwardDoneCols.map((c) => c.accessor(r))))}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: `override-iqc-${row.id}`,
                    label: 'Admin Override Inward QC',
                    shortLabel: 'Override',
                    tone: 'warning',
                    hidden: !rbac.canOverrideCompletedQc,
                    inlineClassName:
                      'px-2 py-1 rounded text-[11px] font-semibold border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 hover:bg-amber-500/20',
                    onClick: () => {
                      const det = parseQualityDetails(row.detailsJson);
                      const matchedGrn =
                        allStoreTxns.find(
                          (s) =>
                            (det.grnId && s.id === det.grnId) ||
                            (row.refDocNo && s.docNo.trim().toLowerCase() === row.refDocNo.trim().toLowerCase())
                        ) ||
                        ({
                          id: det.grnId || '',
                          txnType: 'GRN',
                          grnType: det.grnType || 'Against PO',
                          docNo: row.refDocNo || row.reportNo,
                          txnDate: row.inspectionDate,
                          partyName: row.partyName || '',
                          poNo: det.poNo || '',
                          challanInvNo: det.challanNo || '',
                          challanInvDate: det.challanDate || '',
                          itemName: row.productName,
                          uom: det.uom || 'NOS',
                          qty: row.inspectedQty,
                          acceptedQty: row.acceptedQty,
                          rejectedQty: row.rejectedQty,
                          price: det.price || 0,
                          heatBatchNo: row.batchNo || '',
                          location: det.location || '',
                          rack: det.location || '',
                          status: 'VERIFIED',
                          remark: row.remarks || '',
                        } as StoreTxnRecord);
                      setOverrideInwardQc(row);
                      setInspectGrn(matchedGrn);
                    },
                  },
                  {
                    id: `log-ibr-done-${row.id}`,
                    label: 'Log inspected material into Quality -> IBR MTC Vault',
                    shortLabel: 'Log IBR',
                    icon: <Flame className="w-3 h-3" />,
                    tone: 'indigo',
                    hidden: !(rbac.canWriteQuality && isStoreOrQcIbr(row.productName, row.remarks, items, row.refDocNo)),
                    inlineClassName:
                      'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/25',
                    onClick: () =>
                      navigateToIbr({
                        targetTab: 'INTAKE',
                        certDate: row.inspectionDate,
                        heatNo: row.batchNo || row.heatNo || '',
                        invoiceNo: row.refDocNo || row.reportNo,
                        qty: Number(row.acceptedQty || row.inspectedQty || 0),
                        description: row.productName,
                        sourceModule: 'INWARD_QC',
                        docUrl: row.photoProofDataUrl || row.reportImageThumb || '',
                      }),
                  },
                ])
              }
            />
          )}

          {inwardTab === 'TP_QC' && (
            <DataGrid
              rows={tpQcRecords}
              columns={tpQcCols}
              addLabel={rbac.canWriteQuality ? 'Add T.P. QC' : undefined}
              onAdd={
                rbac.canWriteQuality
                  ? () => {
                      setEditingTpQc(null);
                      setShowTpModal(true);
                    }
                  : undefined
              }
              onExport={(f) => exportToCsv('GVPL_TP_QC.csv', tpQcCols.map((c) => c.label), f.map((r) => tpQcCols.map((c) => c.accessor(r))))}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: `tp-pass-${row.id}`,
                    label: 'Mark Pass',
                    tone: 'success',
                    hidden: !(rbac.canModifyQuality && row.result === 'PENDING'),
                    inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                    onClick: () =>
                      void handleSaveQcDoc(
                        row.id,
                        { ...row, subStatus: 'COMPLETED', result: 'PASS', acceptedQty: row.inspectedQty },
                        'T.P. QC'
                      ),
                  },
                  {
                    id: `tp-edit-${row.id}`,
                    label: `Edit ${row.reportNo}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    hidden: !rbac.canModifyQuality,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    onClick: () => {
                      setEditingTpQc(row);
                      setShowTpModal(true);
                    },
                  },
                ])
              }
            />
          )}
        </div>
      )}

      {/* 2. REJECTION REVIEW */}
      {section === 'REJECTION_REVIEW' && (
        <div className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {(
              [
                ['MANUFACTURING', 'Manufacturing Rejections', pendingMfgRejections.length],
                ['GRN', 'GRN / Inward Rejections', pendingGrnRejections.length],
                ['MANUAL', 'Manual Store Rejections', pendingManualRejections.length],
              ] as const
            ).map(([k, title, count]) => (
              <button
                key={k}
                type="button"
                onClick={() => setRejSource(k)}
                className={`p-3.5 rounded-xl border text-left transition ${
                  rejSource === k
                    ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]/50'
                }`}
              >
                <div className="text-xs font-semibold text-[var(--gvpl-text-sec)]">{title}</div>
                <div className="text-2xl font-extrabold font-mono text-[var(--gvpl-text)] mt-1">{count}</div>
                <div className="text-[11px] text-[var(--gvpl-text-meta)]">Pending disposition review</div>
              </button>
            ))}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-1.5">
              <button
                type="button"
                onClick={() => setRejTab('PENDING')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                  rejTab === 'PENDING' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
                }`}
              >
                Pending Review ({currentPendingRejs.length})
              </button>
              <button
                type="button"
                onClick={() => setRejTab('REVIEWED')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                  rejTab === 'REVIEWED' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
                }`}
              >
                Reviewed ({reviewedRejections.length})
              </button>
            </div>
            {rbac.canWriteQuality && (
              <button
                type="button"
                onClick={() =>
                  setRejModalSource({
                    sourceType: 'MANUAL',
                    refDocNo: nextNo('REJ'),
                    itemName: '',
                    qty: 1,
                  })
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Plus className="w-3.5 h-3.5" /> Log Manual Rejection Review
              </button>
            )}
          </div>

          {rejTab === 'PENDING' ? (
            <DataGrid
              rows={currentPendingRejs}
              columns={[
                { key: 'refDocNo', label: 'Ref / PRC / GRN', mono: true, accessor: (r) => r.refDocNo },
                { key: 'date', label: 'Date', mono: true, accessor: (r) => r.date },
                { key: 'itemName', label: 'Item', accessor: (r) => r.itemName },
                { key: 'processName', label: 'Stage / Source', accessor: (r) => r.processName },
                { key: 'partyName', label: 'Operator / Supplier', accessor: (r) => r.partyName },
                { key: 'qty', label: 'Pending Rej Qty', align: 'right', mono: true, accessor: (r) => r.origQty > r.qty ? `${r.qty} / ${r.origQty}` : String(r.qty) },
              ]}
              renderActions={(row) => (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'review-rej',
                      label: 'Review & Decide',
                      shortLabel: 'Review & Decide',
                      inlineClassName: 'px-2.5 py-1 rounded text-xs font-semibold bg-amber-600 text-white hover:bg-amber-700',
                      hidden: !rbac.canWriteQuality,
                      onClick: () =>
                        setRejModalSource({
                          sourceType: row.sourceType,
                          sourceDocId: row.id,
                          refDocNo: row.refDocNo,
                          prcNo: row.prcNo,
                          itemName: row.itemName,
                          processName: row.processName,
                          partyName: row.partyName,
                          qty: row.qty,
                          maxAvailableQty: row.qty,
                        }),
                    },
                  ]}
                />
              )}
            />
          ) : (
            <DataGrid
              rows={reviewedRejections}
              columns={reviewedRejCols}
              onExport={(f) => exportToCsv('GVPL_Rejection_Review.csv', reviewedRejCols.map((c) => c.label), f.map((r) => reviewedRejCols.map((c) => c.accessor(r))))}
              renderActions={(row) =>
                qcRowActions(
                  row,
                  [
                    {
                      id: 'retry-rej',
                      label: 'Retry pending downstream Rework/Scrap/Challan update',
                      shortLabel: 'Retry Action',
                      inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-rose-600 text-white hover:bg-rose-700',
                      hidden: !(
                        (rbac.canModifyQuality ||
                          (rbac.canWriteQuality && Boolean(user?.uid) && row.createdBy === user?.uid)) &&
                        !row.consequenceApplied &&
                        row.subStatus === 'PARTIAL_PENDING'
                      ),
                      onClick: () => void handleRetryRejectionConsequence(row),
                    },
                    {
                      id: 'override-rej',
                      label: 'Admin Override Rejection Review',
                      shortLabel: 'Override',
                      inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 hover:bg-amber-500/20',
                      hidden: !rbac.canOverrideCompletedQc,
                      onClick: () => {
                        const det = parseQualityDetails(row.detailsJson);
                        setRejModalSource({
                          sourceType: (det.sourceType as 'MANUFACTURING' | 'GRN' | 'MANUAL') || 'MANUAL',
                          sourceDocId: det.sourceDocId,
                          refDocNo: row.refDocNo || row.reportNo,
                          prcNo: row.prcNo,
                          itemName: row.productName,
                          processName: row.processName,
                          partyName: row.partyName,
                          qty: row.inspectedQty,
                          existingQc: row,
                        });
                      },
                    },
                  ],
                  row.consequenceApplied ? (
                    <StatusBadge
                      label="Locked"
                      className="bg-slate-500/15 text-slate-600 dark:text-slate-300"
                    />
                  ) : undefined
                )
              }
            />
          )}
        </div>
      )}

      {/* 3. SAR / IPR */}
      {section === 'SAR_IPR' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-1.5">
              <button
                type="button"
                onClick={() => setSarTab('RUNNING')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                  sarTab === 'RUNNING' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
                }`}
              >
                Running Jobs ({runningJobsPrcs.length})
              </button>
              <button
                type="button"
                onClick={() => setSarTab('FILLED')}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                  sarTab === 'FILLED' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
                }`}
              >
                Filled Reports ({(byModule['SAR']?.length || 0) + (byModule['IPR']?.length || 0)})
              </button>
            </div>
            {sarTab === 'FILLED' && (
              <div className="flex gap-1">
                {(['ALL', 'IPR', 'SAR'] as const).map((k) => (
                  <button
                    key={k}
                    type="button"
                    onClick={() => setSarTypeFilter(k)}
                    className={`px-2.5 py-1 rounded text-xs font-semibold border ${
                      sarTypeFilter === k ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] border-[var(--gvpl-accent)]' : 'border-[var(--gvpl-border)]'
                    }`}
                  >
                    {k}
                  </button>
                ))}
              </div>
            )}
          </div>

          {sarTab === 'RUNNING' ? (
            <DataGrid
              rows={runningJobsPrcs}
              columns={[
                { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
                { key: 'prcDate', label: 'Date', mono: true, accessor: (r) => r.prcDate },
                { key: 'productName', label: 'Product / Valve', accessor: (r) => r.productName },
                { key: 'currentStage', label: 'Current Process', accessor: (r) => r.currentStage },
                { key: 'batchNo', label: 'Batch No.', mono: true, accessor: (r) => r.batchNo || '-' },
                { key: 'qty', label: 'PRC Qty', align: 'right', mono: true, accessor: (r) => String(r.qty) },
              ]}
              renderActions={(row) => (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'sar-ipr',
                      label: `Line (IPR) - ${row.prcNo}`,
                      shortLabel: 'Line (IPR)',
                      inlineClassName: 'px-2 py-1 rounded text-xs font-semibold bg-sky-600 text-white hover:bg-sky-700',
                      hidden: !rbac.canWriteQuality,
                      onClick: () => setSarModalState({ mode: 'IPR', prc: row }),
                    },
                    {
                      id: 'sar-first',
                      label: `First Piece (SAR) - ${row.prcNo}`,
                      shortLabel: 'First Piece (SAR)',
                      inlineClassName: 'px-2 py-1 rounded text-xs font-semibold bg-indigo-600 text-white hover:bg-indigo-700',
                      hidden: !rbac.canWriteQuality,
                      onClick: () => setSarModalState({ mode: 'SAR', prc: row }),
                    },
                  ]}
                />
              )}
            />
          ) : (
            <DataGrid
              rows={sarIprReports}
              columns={sarFilledCols}
              onExport={(f) => exportToCsv('GVPL_SAR_IPR_Reports.csv', sarFilledCols.map((c) => c.label), f.map((r) => sarFilledCols.map((c) => c.accessor(r))))}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: 'edit-sar',
                    label: `Edit ${row.reportNo}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    hidden: !rbac.canModifyQuality,
                    onClick: () => {
                      const mod = effectiveQcModule(row) === 'SAR' ? 'SAR' : 'IPR';
                      const linkedPrc = prcOrders.find((p) => p.prcNo === row.prcNo) || null;
                      setSarModalState({ mode: mod, prc: linkedPrc, editing: row });
                    },
                  },
                ])
              }
            />
          )}
        </div>
      )}

      {/* 4. VENDOR INSPECTION */}
      {section === 'VENDOR_INSPECTION' && (
        <div className="space-y-3">
          <div className="flex gap-1.5">
            <button
              type="button"
              onClick={() => setVendorTab('PENDING')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                vendorTab === 'PENDING' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              Pending ({pendingVendorChallans.length})
            </button>
            <button
              type="button"
              onClick={() => setVendorTab('COMPLETED')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                vendorTab === 'COMPLETED' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              Completed ({vendorCompleted.length})
            </button>
          </div>

          {vendorTab === 'PENDING' ? (
            <DataGrid
              rows={pendingVendorChallans}
              columns={[
                { key: 'challanNo', label: 'Challan No.', mono: true, accessor: (r) => r.challanNo },
                { key: 'challanDate', label: 'Date', mono: true, accessor: (r) => r.challanDate },
                { key: 'vendorName', label: 'Jobwork Vendor', accessor: (r) => r.vendorName },
                { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
                { key: 'productName', label: 'Item', accessor: (r) => r.productName },
                { key: 'processName', label: 'Process', accessor: (r) => r.processName },
                { key: 'qty', label: 'Qty', align: 'right', mono: true, accessor: (r) => String(r.challanQty) },
              ]}
              renderActions={(row) => (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'inspect-vendor',
                      label: `Inspect Vendor Lot (${row.challanNo})`,
                      shortLabel: 'Inspect Vendor Lot',
                      inlineClassName: 'px-2.5 py-1 rounded text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                      hidden: !rbac.canWriteQuality,
                      onClick: () => {
                        setEditingVendorQc(null);
                        setVendorInspectTarget(row);
                      },
                    },
                  ]}
                />
              )}
            />
          ) : (
            <DataGrid
              rows={vendorCompleted}
              columns={[
                { key: 'reportNo', label: 'Report No.', mono: true, accessor: (r) => r.reportNo },
                { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
                { key: 'refDocNo', label: 'Challan No.', mono: true, accessor: (r) => r.refDocNo || '-' },
                { key: 'partyName', label: 'Vendor', accessor: (r) => r.partyName || '-' },
                { key: 'productName', label: 'Item', accessor: (r) => r.productName },
                { key: 'qty', label: 'Acc / Rej', align: 'right', mono: true, accessor: (r) => `${r.acceptedQty} / ${r.rejectedQty}` },
                { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
              ]}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: 'edit-vendor-qc',
                    label: `Edit ${row.reportNo}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    hidden: !rbac.canModifyQuality,
                    onClick: () => {
                      setVendorInspectTarget(null);
                      setEditingVendorQc(row);
                    },
                  },
                ])
              }
            />
          )}
        </div>
      )}

      {/* 5. PDI */}
      {section === 'PDI' && (
        <div className="space-y-3">
          <div className="flex gap-1.5">
            <button
              type="button"
              onClick={() => setPdiTab('PENDING')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                pdiTab === 'PENDING' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              Pending ({pendingPdiPrcs.length})
            </button>
            <button
              type="button"
              onClick={() => setPdiTab('DONE')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                pdiTab === 'DONE' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              PDI Done ({pdiDoneRecords.length})
            </button>
          </div>

          {pdiTab === 'PENDING' ? (
            <DataGrid
              rows={pendingPdiPrcs}
              columns={[
                { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
                { key: 'soNo', label: 'SO No.', mono: true, accessor: (r) => r.soNo || '-' },
                { key: 'customerName', label: 'Customer', accessor: (r) => r.customerName || 'SELF' },
                { key: 'productName', label: 'Product / Valve', accessor: (r) => r.productName },
                { key: 'batchNo', label: 'Batch No.', mono: true, accessor: (r) => r.batchNo || '-' },
                { key: 'qty', label: 'Qty', align: 'right', mono: true, accessor: (r) => String(r.qty) },
              ]}
              renderActions={(row) => (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'pdi-inspect',
                      label: `PDI Inspect (${row.prcNo})`,
                      shortLabel: 'PDI Inspect',
                      icon: <ShieldCheck className="w-3.5 h-3.5" />,
                      inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                      hidden: !rbac.canWriteQuality,
                      onClick: () => {
                        setEditingPdi(null);
                        setPdiTarget(row);
                      },
                    },
                  ]}
                />
              )}
            />
          ) : (
            <DataGrid
              rows={pdiDoneRecords}
              columns={[
                { key: 'reportNo', label: 'PDI No.', mono: true, accessor: (r) => r.reportNo },
                { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
                { key: 'prcNo', label: 'PRC / SO', mono: true, accessor: (r) => `${r.prcNo || '-'} / ${parseQualityDetails(r.detailsJson).soNo || '-'}` },
                { key: 'customerName', label: 'Customer', accessor: (r) => r.customerName || r.partyName || '-' },
                { key: 'productName', label: 'Product', accessor: (r) => r.productName },
                { key: 'qty', label: 'Cleared Qty', align: 'right', mono: true, accessor: (r) => `${r.acceptedQty} / ${r.inspectedQty}` },
                { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
              ]}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: 'edit-pdi',
                    label: `Edit ${row.reportNo}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    hidden: !rbac.canModifyQuality,
                    onClick: () => {
                      setPdiTarget(null);
                      setEditingPdi(row);
                    },
                  },
                ])
              }
            />
          )}
        </div>
      )}

      {/* 6. FINAL INSPECTION (FIR) */}
      {section === 'FINAL_INSPECTION' && (
        <div className="space-y-3">
          <div
            className={`p-3 rounded-xl border flex flex-wrap items-center justify-between gap-2 text-xs ${
              gaugeGate.allowed
                ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200'
                : 'border-rose-500/50 bg-rose-500/10 text-rose-800 dark:text-rose-200'
            }`}
          >
            <div className="flex items-center gap-2">
              {gaugeGate.allowed ? (
                <Gauge className="w-4 h-4 shrink-0 text-emerald-600" />
              ) : (
                <AlertTriangle className="w-4 h-4 shrink-0 text-rose-600" />
              )}
              <div>
                <strong>
                  {gaugeGate.allowed
                    ? `Calibrated Gauge Gate Ready (${gaugeGate.validGaugeCount} active calibrated gauge/cert${gaugeGate.overdueGaugeCount > 0 ? `, ${gaugeGate.overdueGaugeCount} overdue` : ''})`
                    : 'Calibrated Gauge Gate Blocked'}
                </strong>
                {!gaugeGate.allowed && <p className="mt-0.5 text-[11px]">{gaugeGate.reason}</p>}
              </div>
            </div>
            {!gaugeGate.allowed && (
              <div className="flex gap-1.5">
                <button
                  type="button"
                  onClick={() => setSection('GAUGES_STOCK')}
                  className="px-2.5 py-1 rounded text-[11px] font-semibold bg-rose-600 text-white hover:bg-rose-700"
                >
                  Open Gauges Stock
                </button>
                <button
                  type="button"
                  onClick={() => setSection('CALIBRATION')}
                  className="px-2.5 py-1 rounded text-[11px] font-semibold border border-rose-500/50 bg-white/70 dark:bg-black/20"
                >
                  NABL Calibration
                </button>
              </div>
            )}
          </div>

          <div className="flex gap-1.5">
            {(
              [
                ['INWARD', `Inward (${firInwardPrcs.length})`],
                ['INPROGRESS', `Inprogress (${firInprogress.length})`],
                ['COMPLETED', `Completed (${firCompleted.length})`],
              ] as const
            ).map(([k, lbl]) => (
              <button
                key={k}
                type="button"
                onClick={() => setFirTab(k)}
                className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                  firTab === k ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
                }`}
              >
                {lbl}
              </button>
            ))}
          </div>

          {firTab === 'INWARD' && (
            <DataGrid
              rows={firInwardPrcs}
              columns={[
                { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
                { key: 'productName', label: 'Valve / Product', accessor: (r) => r.productName },
                { key: 'currentStage', label: 'Process From', accessor: (r) => r.currentStage },
                { key: 'qty', label: 'PRC Qty', align: 'right', mono: true, accessor: (r) => String(r.qty) },
                { key: 'pending', label: 'Pending Qty', align: 'right', mono: true, accessor: (r) => String(getFirRemainingPending(r)) },
              ]}
              renderActions={(row) => (
                <AdaptiveRowActions
                  actions={[
                    {
                      id: 'add-fir-lot',
                      label: !gaugeGate.allowed ? gaugeGate.reason || 'Calibrate a gauge first' : 'Start Final Inspection Lot',
                      shortLabel: `+ Add Lot [Pending: ${getFirRemainingPending(row)}]`,
                      disabled: !gaugeGate.allowed,
                      hidden: !rbac.canWriteQuality,
                      inlineClassName: `px-2.5 py-1 rounded text-xs font-semibold ${
                        gaugeGate.allowed
                          ? 'bg-[var(--gvpl-accent)] text-white'
                          : 'bg-slate-400/40 text-slate-500 cursor-not-allowed'
                      }`,
                      onClick: () => {
                        if (!gaugeGate.allowed) {
                          notify(gaugeGate.reason || 'Calibrated gauge required before starting Final Inspection.', 'error');
                          return;
                        }
                        setFirAddLotPrc(row);
                      },
                    },
                  ]}
                />
              )}
            />
          )}

          {firTab === 'INPROGRESS' && (
            <DataGrid
              rows={firInprogress}
              columns={[
                { key: 'reportNo', label: 'FIR No.', mono: true, accessor: (r) => r.reportNo },
                { key: 'refDocNo', label: 'Lot No.', mono: true, accessor: (r) => r.refDocNo || '-' },
                { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo || '-' },
                { key: 'productName', label: 'Product', accessor: (r) => r.productName },
                { key: 'qty', label: 'Lot Qty', align: 'right', mono: true, accessor: (r) => String(r.inspectedQty) },
              ]}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: 'complete-fir',
                    label: !gaugeGate.allowed ? gaugeGate.reason || 'Calibrate a gauge first' : 'Complete Final Inspection Lot',
                    shortLabel: 'Complete Lot',
                    icon: <CheckCircle2 className="w-3.5 h-3.5" />,
                    disabled: !gaugeGate.allowed,
                    hidden: !rbac.canModifyQuality,
                    inlineClassName: `inline-flex items-center gap-1 px-2.5 py-1 rounded text-xs font-semibold ${
                      gaugeGate.allowed ? 'bg-emerald-600 text-white' : 'bg-slate-400/40 text-slate-500 cursor-not-allowed'
                    }`,
                    onClick: () => {
                      if (!gaugeGate.allowed) {
                        notify(gaugeGate.reason || 'Calibrated gauge required before completing Final Inspection.', 'error');
                        return;
                      }
                      setFirCompleteTarget(row);
                    },
                  },
                ])
              }
            />
          )}

          {firTab === 'COMPLETED' && (
            <DataGrid
              rows={firCompleted}
              columns={[
                { key: 'reportNo', label: 'FIR No.', mono: true, accessor: (r) => r.reportNo },
                { key: 'inspectionDate', label: 'Date', mono: true, accessor: (r) => r.inspectionDate },
                { key: 'prcNo', label: 'PRC / Lot', mono: true, accessor: (r) => `${r.prcNo || '-'} / ${r.refDocNo || '-'}` },
                { key: 'productName', label: 'Product', accessor: (r) => r.productName },
                { key: 'qty', label: 'OK / Rej', align: 'right', mono: true, accessor: (r) => `${r.acceptedQty} / ${r.rejectedQty}` },
                { key: 'result', label: 'Result', accessor: (r) => r.result, render: (r) => <StatusBadge label={r.result} /> },
              ]}
              renderActions={(row) =>
                qcRowActions(row, [
                  {
                    id: 'override-fir',
                    label: 'Admin Override Final Inspection Lot',
                    shortLabel: 'Override',
                    hidden: !rbac.canOverrideCompletedQc,
                    inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold border border-amber-500/50 bg-amber-500/10 text-amber-700 dark:text-amber-300 hover:bg-amber-500/20',
                    onClick: () => setFirCompleteTarget(row),
                  },
                ])
              }
            />
          )}
        </div>
      )}

      {/* 7. GAUGES & INST. STOCK (7 LIFECYCLE TABS) */}
      {section === 'GAUGES_STOCK' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1">
              {GAUGE_TABS.map((gt) => {
                const count =
                  gt.key === 'DUE_CALIBRATION'
                    ? allGauges.filter(isGaugeEligibleForDueAlert).length
                    : allGauges.filter((g) => (g.subStatus || 'IN_STOCK') === gt.key).length;
                return (
                  <button
                    key={gt.key}
                    type="button"
                    onClick={() => setGaugeTab(gt.key)}
                    className={`px-2.5 py-1.5 rounded-lg text-xs font-semibold border ${
                      gaugeTab === gt.key
                        ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                        : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                    }`}
                  >
                    {gt.label} ({count})
                  </button>
                );
              })}
            </div>
            {rbac.canWriteQuality && (
              <button
                type="button"
                onClick={() => {
                  setEditingGauge(null);
                  setGaugeFormOpen(true);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
              >
                <Gauge className="w-3.5 h-3.5" /> Add Gauge / Instrument
              </button>
            )}
          </div>

          <DataGrid
            rows={filteredGauges}
            columns={gaugeCols}
            onExport={(f) => exportToCsv('GVPL_Gauges_Stock.csv', gaugeCols.map((c) => c.label), f.map((r) => gaugeCols.map((c) => c.accessor(r))))}
            renderActions={(row) =>
              qcRowActions(row, [
                {
                  id: 'send-gauge',
                  label: 'Issue / Send for Calibration (QC Challan)',
                  icon: <Send className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25',
                  hidden: !rbac.canWriteQuality,
                  onClick: () => setSendGaugeTarget(row),
                },
                {
                  id: 'edit-gauge',
                  label: 'Edit Gauge',
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                  hidden: !rbac.canModifyQuality,
                  onClick: () => {
                    setEditingGauge(row);
                    setGaugeFormOpen(true);
                  },
                },
              ])
            }
          />
        </div>
      )}

      {/* 8. QC CHALLAN */}
      {section === 'QC_CHALLAN' && (
        <div className="space-y-3">
          <div className="flex gap-1.5">
            <button
              type="button"
              onClick={() => setChallanTab('PENDING')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                challanTab === 'PENDING' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              Pending ({allQcChallans.filter((c) => c.subStatus !== 'COMPLETED').length})
            </button>
            <button
              type="button"
              onClick={() => setChallanTab('COMPLETED')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold border ${
                challanTab === 'COMPLETED' ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]' : 'bg-[var(--gvpl-card)] border-[var(--gvpl-border)]'
              }`}
            >
              Completed ({allQcChallans.filter((c) => c.subStatus === 'COMPLETED').length})
            </button>
          </div>

          <DataGrid
            rows={filteredQcChallans}
            columns={qcChallanCols}
            onExport={(f) => exportToCsv('GVPL_QC_Challans.csv', qcChallanCols.map((c) => c.label), f.map((r) => qcChallanCols.map((c) => c.accessor(r))))}
            renderActions={(row) =>
              qcRowActions(row, [
                {
                  id: 'complete-qc-challan',
                  label: `Receive & Complete (${row.reportNo})`,
                  shortLabel: 'Receive & Complete',
                  icon: <FileText className="w-3.5 h-3.5" />,
                  inlineClassName: 'inline-flex items-center gap-1 px-2.5 py-1 rounded text-xs font-semibold bg-emerald-600 text-white',
                  hidden: !(rbac.canModifyQuality && row.subStatus !== 'COMPLETED'),
                  onClick: () => setCompleteChallanTarget(row),
                },
              ])
            }
          />
        </div>
      )}

      {/* 9. HYDRO / NDT TESTS (EXISTING API 598 / NDT SUITE) */}
      {section === 'HYDRO_NDT' && hydroNdtTab}

      {/* 10. VALVE SERIALS & EN 10204 3.1 MTC */}
      {section === 'SERIALS_MTC' && <ValveSerialMtcTab />}

      {/* 11. CUSTOMER COMPLAINTS, RMA & 8D CAPA */}
      {section === 'CAPA_8D' && <Capa8DTab />}

      {/* 12–14. NABL CALIBRATION, TPI WITNESS & QAP, CONTROLLED DOC VAULT */}
      {(section === 'CALIBRATION' || section === 'TPI_INSPECTION' || section === 'DOC_VAULT') && (
        <QualityCompliancePhase4Tab mode={section} />
      )}

        {/* 15. IBR FORGING & MTC TRACKING SUITE */}
        {section === 'IBR' && <IbrSuiteTab />}
      </ErrorBoundary>

      {/* MODALS */}
      <InwardQcInspectModal
        grn={inspectGrn}
        existingQc={overrideInwardQc}
        isAdmin={isAdmin}
        reportNo={nextNo('IIR')}
        gaugeOptions={gaugeOptions}
        onClose={() => {
          setInspectGrn(null);
          setOverrideInwardQc(null);
        }}
        onSave={handleCompleteInwardQc}
      />

      <TpQcCreateModal
        open={showTpModal}
        editing={editingTpQc}
        existingQcRecords={allQcRecords}
        reportNo={nextNo('TPQC')}
        items={items}
        parties={parties}
        onClose={() => {
          setShowTpModal(false);
          setEditingTpQc(null);
        }}
        onSave={(rec) => handleSaveQcDoc(editingTpQc?.id || null, rec, 'T.P. QC')}
      />

      {rejModalSource && (
        <RejectionReviewModal
          open={Boolean(rejModalSource)}
          source={rejModalSource}
          existingReviews={reviewedRejections}
          isAdmin={rbac.canOverrideCompletedQc}
          reportNo={nextNo('REJ')}
          items={items}
          employees={employees}
          configMasters={configMasters}
          onClose={() => setRejModalSource(null)}
          onSave={handleSaveRejectionReviewWithConsequence}
        />
      )}

      {sarModalState && (
        <SarIprInspectionModal
          open={Boolean(sarModalState)}
          mode={sarModalState.mode}
          prc={sarModalState.prc}
          editing={sarModalState.editing || null}
          existingQcRecords={allQcRecords}
          reportNo={nextNo(sarModalState.mode)}
          employees={employees}
          configMasters={configMasters}
          items={items}
          bomDefinitions={bomDefinitions}
          gaugeOptions={gaugeOptions}
          onClose={() => setSarModalState(null)}
          onSave={(rec, editId) => handleSaveQcDoc(editId || null, rec, sarModalState.mode)}
        />
      )}

      <VendorInspectionModal
        challan={vendorInspectTarget}
        editing={editingVendorQc}
        existingQcRecords={allQcRecords}
        reportNo={nextNo('VQC')}
        gaugeOptions={gaugeOptions}
        items={items}
        bomDefinitions={bomDefinitions}
        onClose={() => {
          setVendorInspectTarget(null);
          setEditingVendorQc(null);
        }}
        onSave={(rec, editId) => handleSaveQcDoc(editId || null, rec, 'Vendor Inspection')}
      />

      <PdiInspectionModal
        prc={pdiTarget}
        editing={editingPdi}
        existingQcRecords={allQcRecords}
        reportNo={nextNo('PDI')}
        gaugeOptions={gaugeOptions}
        items={items}
        bomDefinitions={bomDefinitions}
        onClose={() => {
          setPdiTarget(null);
          setEditingPdi(null);
        }}
        onSave={(rec, editId) => handleSaveQcDoc(editId || null, rec, 'PDI')}
      />

      <FinalInspectionLotModal
        prc={firAddLotPrc}
        reportNo={nextNo('FIR')}
        onClose={() => setFirAddLotPrc(null)}
        onSave={(rec) => handleSaveQcDoc(null, rec, 'Final Inspection')}
      />

      <FinalInspectionCompleteModal
        lot={firCompleteTarget}
        isAdmin={rbac.canOverrideCompletedQc}
        onClose={() => setFirCompleteTarget(null)}
        onComplete={handleCompleteFirLot}
      />

      {gaugeFormOpen && (
        <GaugeStockFormModal
          open={gaugeFormOpen}
          editing={editingGauge}
          existingGauges={allGauges}
          reportNo={nextNo('GAU')}
          onClose={() => {
            setGaugeFormOpen(false);
            setEditingGauge(null);
          }}
          onSave={async (id, payload) => {
            await handleSaveQcDoc(id, payload, 'Gauges Stock');
            try {
              await syncGaugeMaintenancePlan({
                source: 'GAUGE',
                gaugeRecord: payload,
                allQcRecords,
                machineDowntime,
                financialYear,
                actorName: payload.inspectorName || 'GVPL QC Engineer',
                saveRecord,
                notify,
              });
            } catch {
              // Keep primary gauge save successful if user lacks Maintenance write permission
            }
          }}
        />
      )}

      <GaugeSendChallanModal
        gauge={sendGaugeTarget}
        challanNo={nextNo('QCH')}
        parties={parties}
        employees={employees}
        onClose={() => setSendGaugeTarget(null)}
        onSend={handleSendGaugeWithChallan}
      />

      <CompleteQcChallanModal
        challan={completeChallanTarget}
        onClose={() => setCompleteChallanTarget(null)}
        onComplete={handleCompleteQcChallan}
      />
    </div>
  );
};
