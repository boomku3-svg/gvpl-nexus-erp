import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRightLeft,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Database,
  Edit2,
  Factory,
  FileSpreadsheet,
  Flame,
  History,
  Layers,
  Package,
  PauseCircle,
  PlayCircle,
  Plus,
  Printer,
  QrCode,
  RotateCcw,
  Search,
  ShoppingCart,
  Trash2,
  Truck,
  XCircle,
} from 'lucide-react';
import { EnterpriseMrpRunPanel } from '../components/EnterpriseMrpRunPanel';
import { SopDeskSplitWorkbench } from '../components/EnterpriseSopAndWarehouse';
import { GrnScOffsetModal } from '../components/EnterpriseSubcontractAndSf7';
import { PrHistoryIntelligenceModal } from '../components/PrHistoryIntelligenceModal';
import { mergeProcessLogMeta, parseOutsourceScoMeta, parseProcessLogMeta, stripProcessLogMeta } from '../lib/enterpriseUpgradeEngine';
import { printReturnableSubcontractDc } from '../lib/enterprisePrintDossiers';
import { useErp } from '../context/ErpContext';
import {
  AdaptiveRowActions,
  DataGrid,
  Field,
  Modal,
  SaveActionButton,
  StatusBadge,
  type ColumnDef,
  type RowActionItem,
} from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import { ThermalLabelModal } from '../components/ThermalLabelModal';
import type { ThermalLabelPayload } from '../lib/thermalLabelsAndMtcPrint';
import { exportToCsv, todayIsoDate } from '../lib/csv';
import { safeLower } from '../lib/cloudSanitizer';
import { nextFyScopedDocNo } from '../lib/financialYear';
import { nextPurchaseDocNo, serializePurchaseLineItems } from '../data/purchaseCatalog';
import {
  buildProductionRbacCapabilities,
  computeNextPrcCountersAfterStageLog,
  computeOpenPrcRemaining,
  computeQrLogDeletionReversal,
  validateJobWorkBillEligibility,
  validateMrpCreatePrcEligibility,
  validateMrpRaisePrEligibility,
  validatePrcRecord,
  validateQrStageLog,
} from '../lib/productionValidation';
import { openOfficialOutsourceChallanPrint, openOfficialPrcPrint } from '../lib/gvplPrintBrand';
import { isPrcIbr, matchIbrForOrderLine } from '../lib/ibrEngine';
import { daysOverdueForChallan } from '../lib/v2vTransferEngine';
import {
  computeMrpRows,
  computeOrderDemandRows,
  computeStageBoardCards,
  GVPL_STAGE_ORDER,
  type MrpForecastRow,
  type OrderDemandRow,
} from '../data/productionCatalog';
import {
  OutsourceChallanModal,
  PrcEditorModal,
  ProcessMasterModal,
  ReasonMasterModal,
  ReceiveJobworkModal,
  type PrcModalPrefill,
  type ReasonCategoryKey,
} from './ProductionModals';
import {
  PrcRequiredMaterialModal,
  PrcSetProcessesModal,
  PrcStartGateModal,
} from './PrcGateModals';
import { VendorRateContractsModal } from './VendorRatesAndAvlComponents';
import { ProductionScheduleTab, ProductionToolingAndDiesTab } from './ProductionPhase4Tabs';
import {
  FIRESTORE_COLLECTIONS,
  PRODUCTION_SECTIONS,
  type ConfigMasterRecord,
  type OutsourceChallanRecord,
  type PrcRecord,
  type ProcessLogRecord,
} from '../types/erp';

type SopStatusTab = 'PLANNING' | 'IN_PROGRESS' | 'COMPLETED' | 'ON_HOLD' | 'SHORT_CLOSED';
type QrWorkbenchTab = 'ACCEPT' | 'ADD_LOG' | 'CHALLAN_REQUEST' | 'MOVEMENT';

export const ProductionView: React.FC = () => {
  const {
    productionSubSection,
    setProductionSubSection,
    setDestination,
    setPurchaseSubSection,
    setStoreSubSection,
    items,
    parties,
    employees,
    configMasters,
    purchaseDocs,
    allPurchaseDocs,
    storeTxns,
    allStoreTxns,
    prcOrders,
    processLogs,
    allProcessLogs,
    outsourceChallans,
    allOutsourceChallans,
    vendorRates,
    allFinanceVouchers,
    qcRecords,
    allQcRecords,
    allPrcOrders,
    bomDefinitions,
    companyInfo,
    financialYear,
    legacyFlags,
    agentDraftAction,
    setAgentDraftAction,
    pendingPrcPrefill,
    setPendingPrcPrefill,
    navigateToMasterCreator,
    currentMember,
    user,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    createBulkPurchaseFromMrp,
    syncItemOperationalCounters,
    seedProductionDefaults,
    showSampleAndDefaultLoaders,
    ibrMtcs,
    ibrLogs,
    allSalesDocs,
    allDispatchRecords,
    navigateToIbr,
    confirmAction,
    notify,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
  } = useErp();

  const prodRbac = useMemo(
    () =>
      buildProductionRbacCapabilities({
        isAdmin,
        canWrite: canWriteModule('Production'),
        canModify: canModifyModule('Production'),
        canDelete: canDeleteModule('Production'),
      }),
    [isAdmin, canWriteModule, canModifyModule, canDeleteModule]
  );

  const [seeding, setSeeding] = useState(false);

  // Modal states
  const [prcModalOpen, setPrcModalOpen] = useState(false);
  const [editingPrc, setEditingPrc] = useState<PrcRecord | null>(null);
  const [prcPrefill, setPrcPrefill] = useState<PrcModalPrefill | null>(null);

  const [challanModalOpen, setChallanModalOpen] = useState(false);
  const [editingChallan, setEditingChallan] = useState<OutsourceChallanRecord | null>(null);
  const [challanPrefillPrc, setChallanPrefillPrc] = useState<PrcRecord | null>(null);
  const [receiveChallan, setReceiveChallan] = useState<OutsourceChallanRecord | null>(null);
  const [grnScChallan, setGrnScChallan] = useState<OutsourceChallanRecord | null>(null);

  const [processModalOpen, setProcessModalOpen] = useState(false);
  const [editingProcess, setEditingProcess] = useState<ConfigMasterRecord | null>(null);

  const [reasonModalOpen, setReasonModalOpen] = useState(false);
  const [editingReason, setEditingReason] = useState<ConfigMasterRecord | null>(null);
  const [reasonTab, setReasonTab] = useState<ReasonCategoryKey>('REJECTION_REASON');
  const [thermalLabels, setThermalLabels] = useState<ThermalLabelPayload[] | null>(null);
  const [vendorRatesOpen, setVendorRatesOpen] = useState(false);
  const [reqMaterialPrc, setReqMaterialPrc] = useState<PrcRecord | null>(null);
  const [routePrc, setRoutePrc] = useState<PrcRecord | null>(null);
  const [startGatePrc, setStartGatePrc] = useState<PrcRecord | null>(null);
  const [mrpBreakdownRow, setMrpBreakdownRow] = useState<MrpForecastRow | null>(null);
  const [selectedMrpItems, setSelectedMrpItems] = useState<string[]>([]);
  const [bulkPoModalOpen, setBulkPoModalOpen] = useState(false);
  const [bulkPoSupplier, setBulkPoSupplier] = useState('');
  const [bulkPurchaseBusy, setBulkPurchaseBusy] = useState(false);
  const [historyItemName, setHistoryItemName] = useState<string | null>(null);

  // SOP Desk filters
  const [sopTab, setSopTab] = useState<SopStatusTab>('PLANNING');
  const [sopRouteFilter, setSopRouteFilter] = useState<'ALL' | 'REGULAR' | 'REWORK'>('ALL');
  const [sopSplitPrc, setSopSplitPrc] = useState<PrcRecord | null>(null);

  // Outsource tab
  const [outsourceTab, setOutsourceTab] = useState<'PENDING' | 'COMPLETED'>('PENDING');

  // Production Log Stage filter & QR Workbench state
  const [selectedStageFilter, setSelectedStageFilter] = useState<string>('ALL');
  const [qrTab, setQrTab] = useState<QrWorkbenchTab>('ADD_LOG');
  const [qrPrcQuery, setQrPrcQuery] = useState('');
  const [selectedPrcId, setSelectedPrcId] = useState<string>('');
  const [qrLogDate, setQrLogDate] = useState(todayIsoDate());
  const [qrStage, setQrStage] = useState('Cutting');
  const [qrNextStage, setQrNextStage] = useState('Forging');
  const [qrAcceptedQty, setQrAcceptedQty] = useState('10');
  const [qrRejectedQty, setQrRejectedQty] = useState('0');
  const [qrOperator, setQrOperator] = useState('');
  const [qrMachine, setQrMachine] = useState('');
  const [qrShift, setQrShift] = useState('DAY SHIFT');
  const [qrStartTime, setQrStartTime] = useState('');
  const [qrEndTime, setQrEndTime] = useState('');
  const [qrWipHeatLot, setQrWipHeatLot] = useState('');
  const [qrReason, setQrReason] = useState('');
  const [qrRemark, setQrRemark] = useState('');
  const [qrSaving, setQrSaving] = useState(false);

  // Wall-Kiosk Operator Clock-In & Live PRC Timer
  const [kioskExpanded, setKioskExpanded] = useState(false);
  const [kioskOperator, setKioskOperator] = useState('');
  const [kioskSessionQty, setKioskSessionQty] = useState('1');
  const [kioskRunning, setKioskRunning] = useState(false);
  const [kioskStartMs, setKioskStartMs] = useState<number>(0);
  const [kioskElapsedSec, setKioskElapsedSec] = useState<number>(0);
  const [kioskStartClock, setKioskStartClock] = useState('');

  useEffect(() => {
    if (!kioskRunning || kioskStartMs <= 0) return;
    const id = window.setInterval(() => {
      setKioskElapsedSec(Math.max(0, Math.floor((Date.now() - kioskStartMs) / 1000)));
    }, 1000);
    return () => window.clearInterval(id);
  }, [kioskRunning, kioskStartMs]);

  useEffect(() => {
    if (!pendingPrcPrefill) return;
    setProductionSubSection('SOP_DESK');
    setEditingPrc(null);
    setPrcPrefill({
      productName: pendingPrcPrefill.productName,
      qty: pendingPrcPrefill.qty,
      customerName: pendingPrcPrefill.customerName,
      soNo: pendingPrcPrefill.soNo,
      mfgRoute: pendingPrcPrefill.mfgRoute,
      remark: pendingPrcPrefill.remark,
    });
    setPrcModalOpen(true);
    setPendingPrcPrefill(null);
  }, [pendingPrcPrefill, setPendingPrcPrefill, setProductionSubSection]);

  useEffect(() => {
    if (!agentDraftAction) return;
    if (agentDraftAction.type === 'OPEN_PRC') {
      const p = agentDraftAction.payload || {};
      setEditingPrc(null);
      setPrcPrefill({
        productName: typeof p.productName === 'string' ? p.productName : undefined,
        qty: Number(p.qty) > 0 ? Number(p.qty) : undefined,
        customerName: typeof p.customerName === 'string' ? p.customerName : undefined,
      });
      setPrcModalOpen(true);
      setAgentDraftAction(null);
    } else if (agentDraftAction.type === 'OPEN_OUTSOURCE') {
      const p = agentDraftAction.payload || {};
      const matchedPrc =
        typeof p.prcNo === 'string'
          ? allPrcOrders.find((o) => safeLower(o.prcNo) === safeLower(p.prcNo)) || null
          : null;
      setEditingChallan(null);
      setChallanPrefillPrc(matchedPrc);
      setChallanModalOpen(true);
      setAgentDraftAction(null);
    }
  }, [agentDraftAction, allPrcOrders, setAgentDraftAction]);

  // Derived data across modules (cross-FY authoritative datasets)
  const orderDemandRows = useMemo(
    () =>
      computeOrderDemandRows(items, allPrcOrders, {
        salesDocs: allSalesDocs,
        dispatches: allDispatchRecords,
      }),
    [items, allPrcOrders, allSalesDocs, allDispatchRecords]
  );
  const mrpRows = useMemo(
    () =>
      computeMrpRows(items, allPrcOrders, allPurchaseDocs, allStoreTxns, {
        legacySubstringMatch: legacyFlags.legacySubstringMrpMatch,
        salesDocs: allSalesDocs,
        dispatches: allDispatchRecords,
        bomDefinitions,
      }),
    [items, allPrcOrders, allPurchaseDocs, allStoreTxns, legacyFlags.legacySubstringMrpMatch, allSalesDocs, allDispatchRecords, bomDefinitions]
  );
  const stageCards = useMemo(
    () => computeStageBoardCards(configMasters, allPrcOrders, allQcRecords, allProcessLogs),
    [configMasters, allPrcOrders, allQcRecords, allProcessLogs]
  );

  const processList = useMemo(() => {
    const rows = configMasters.filter((c) => c.masterType === 'PROCESS_STAGE');
    return rows.sort((a, b) => a.code.localeCompare(b.code));
  }, [configMasters]);

  const stageNames = useMemo(() => {
    const custom = processList.filter((p) => p.status === 'ACTIVE').map((p) => p.name);
    return Array.from(new Set([...GVPL_STAGE_ORDER, ...custom]));
  }, [processList]);

  const reasonRows = useMemo(
    () => configMasters.filter((c) => c.masterType === reasonTab).sort((a, b) => a.code.localeCompare(b.code)),
    [configMasters, reasonTab]
  );

  const rejectionReasonOptions = useMemo<SearchableOption[]>(() => {
    return configMasters
      .filter((c) => c.masterType === 'REJECTION_REASON' && c.status === 'ACTIVE')
      .map((c) => ({ value: `${c.code} - ${c.name}`, label: `${c.code} — ${c.name}`, badge: c.code }));
  }, [configMasters]);

  const operatorOptions = useMemo<SearchableOption[]>(() => {
    return employees
      .filter((e) => e.active)
      .map((e) => ({ value: e.name, label: e.name, sublabel: `${e.department} • ${e.designation}`, badge: e.empCode }));
  }, [employees]);

  const machineOptions = useMemo<SearchableOption[]>(() => {
    const fromMaster: SearchableOption[] = configMasters
      .filter((c) => c.masterType === 'MACHINE' && c.status === 'ACTIVE')
      .map((c) => ({ value: c.name, label: c.name, sublabel: c.category || 'Machine Master', badge: c.code }));
    const fromItems: SearchableOption[] = items
      .filter((i) => safeLower(i.category).includes('machin'))
      .map((m) => ({ value: m.itemName, label: m.itemName, sublabel: m.category || m.makeBrand, badge: m.itemCode }));
    const seen = new Set<string>();
    return [...fromMaster, ...fromItems].filter((opt) => {
      const k = safeLower(opt.value);
      if (seen.has(k)) return false;
      seen.add(k);
      return true;
    });
  }, [configMasters, items]);

  const shiftOptions = useMemo(() => {
    const s = configMasters.filter((c) => c.masterType === 'SHIFT' && c.status === 'ACTIVE').map((c) => c.name);
    return s.length ? s : ['DAY SHIFT', 'NIGHT SHIFT', 'GENERAL SHIFT'];
  }, [configMasters]);

  const filteredSopPrcs = useMemo(() => {
    return prcOrders.filter((p) => {
      if (p.status !== sopTab) return false;
      if (sopRouteFilter === 'REWORK') return (p.prcType || 'REGULAR') === 'REWORK';
      if (sopRouteFilter === 'REGULAR') return (p.prcType || 'REGULAR') !== 'REWORK';
      return true;
    });
  }, [prcOrders, sopTab, sopRouteFilter]);

  const filteredOutsource = useMemo(() => {
    return outsourceChallans.filter((c) => (outsourceTab === 'COMPLETED' ? c.status === 'COMPLETED' : c.status !== 'COMPLETED'));
  }, [outsourceChallans, outsourceTab]);

  // Active PRC for QR Workbench
  const qrCandidatePrcs = useMemo(() => {
    const q = safeLower(qrPrcQuery);
    return allPrcOrders.filter((p) => {
      if (p.status === 'SHORT_CLOSED') return false;
      if (selectedStageFilter !== 'ALL' && safeLower(p.currentStage) !== safeLower(selectedStageFilter)) {
        return false;
      }
      if (!q) return true;
      return (
        safeLower(p.prcNo).includes(q) ||
        safeLower(p.productName).includes(q) ||
        safeLower(p.batchNo).includes(q) ||
        safeLower(p.customerName).includes(q)
      );
    });
  }, [allPrcOrders, qrPrcQuery, selectedStageFilter]);

  const activeQrPrc = useMemo(() => {
    return (
      allPrcOrders.find((p) => p.id === selectedPrcId) ||
      qrCandidatePrcs[0] ||
      null
    );
  }, [allPrcOrders, selectedPrcId, qrCandidatePrcs]);

  const activePrcLogs = useMemo(() => {
    if (!activeQrPrc) return allProcessLogs.slice(0, 20);
    return allProcessLogs.filter(
      (l) => l.prcId === activeQrPrc.id || safeLower(l.prcNo) === safeLower(activeQrPrc.prcNo)
    );
  }, [allProcessLogs, activeQrPrc]);

  // Helpers: 1-click Create PRC & 1-click Raise PR (Purchase Indent)
  const openCreatePrc = (prefill?: PrcModalPrefill) => {
    setEditingPrc(null);
    setPrcPrefill(prefill || null);
    setPrcModalOpen(true);
  };

  const handleRaisePurchaseIndent = async (row: MrpForecastRow) => {
    if (!prodRbac.canWriteProduction) {
      notify('Write access required to raise a Purchase Indent.', 'error');
      return;
    }
    const eligErr = validateMrpRaisePrEligibility({ row, existingPurchaseDocs: allPurchaseDocs });
    if (eligErr) {
      notify(eligErr, 'info');
      return;
    }
    const indentNo = nextPurchaseDocNo(allPurchaseDocs, 'INDENT', financialYear);
    const matchedItem = items.find((i) => safeLower(i.itemName) === safeLower(row.itemName));
    const orderQty = Number(row.netShortage.toFixed(3));
    const rate = row.price || 0;
    const gstPct = matchedItem?.gstPercent ?? 18;
    const subTotal = Number((orderQty * rate).toFixed(2));
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        null,
        {
          docType: 'INDENT',
          docNo: indentNo,
          docDate: todayIsoDate(),
          deliveryDate: todayIsoDate(),
          partyName: 'MRP AUTO INDENT',
          gstin: '',
          refNo: row.itemCode || 'MRP',
          refDate: todayIsoDate(),
          indentRefNo: indentNo,
          deliveryAddress: companyInfo?.deliveryAddress || companyInfo?.address || '',
          deliveryPincode: companyInfo?.deliveryPincode || companyInfo?.pincode || '',
          itemName: row.itemName,
          uom: row.uom || 'NOS',
          orderQty,
          receiveQty: 0,
          pendingQty: orderQty,
          rate,
          discount: 0,
          cgstPercent: Number((gstPct / 2).toFixed(2)),
          sgstPercent: Number((gstPct / 2).toFixed(2)),
          igstPercent: 0,
          tcsPercent: 0,
          tcsAmount: 0,
          tdsPercent: 0,
          tdsAmount: 0,
          roundOff: 0,
          subTotal,
          netAmount: Number((subTotal * (1 + gstPct / 100)).toFixed(2)),
          leadTimeDays: 7,
          moq: 1,
          quotNo: '',
          quotDate: '',
          feasible: 'YES',
          quotRemark: '',
          termsText: 'Raised automatically from Production MRP shortage.',
          status: 'PENDING',
          lineItemsText: serializePurchaseLineItems([
            {
              id: 'ln_1',
              itemType: matchedItem?.itemType || 'RAW_MATERIAL',
              itemName: row.itemName,
              hsnCode: matchedItem?.hsnCode || '',
              materialGrade: matchedItem?.materialGrade || '',
              uom: row.uom || 'NOS',
              qty: orderQty,
              receiveQty: 0,
              rate,
              discountPercent: 0,
              gstPercent: gstPct,
              deliveryDate: todayIsoDate(),
              remark: 'MRP Shortage',
            },
          ]),
          remark: `MRP Shortage Indent (Avail: ${row.availableStock}, Demand: ${row.demand})`,
          createdByName: currentMember?.displayName || user?.displayName || 'GVPL',
          updatedByName: currentMember?.displayName || user?.displayName || 'GVPL',
        },
        'Purchase Indent',
        indentNo
      );
      notify(`Raised Purchase Indent ${indentNo} for ${row.itemName} (${orderQty} ${row.uom}).`, 'success');
    } catch {
      // handled by saveRecord
    }
  };

  const handlePrcLifecycle = async (prc: PrcRecord, nextStatus: PrcRecord['status']) => {
    if (!prodRbac.canModifyProduction) {
      notify('Modify permission in Production is required to change PRC status.', 'error');
      return;
    }
    const nextCompleted =
      nextStatus === 'COMPLETED'
        ? Math.max(prc.completedQty, Math.max(0, Number(prc.qty || 0) - Number(prc.rejectedQty || 0)))
        : prc.completedQty;
    if (nextStatus === 'COMPLETED') {
      const check = validatePrcRecord({
        prcNo: prc.prcNo,
        prcDate: prc.prcDate,
        targetDate: prc.targetDate,
        soDate: prc.soDate,
        productName: prc.productName,
        qty: prc.qty,
        completedQty: nextCompleted,
        orderValue: prc.orderValue,
        status: 'COMPLETED',
        existingPrcs: allPrcOrders,
        editingId: prc.id,
        qcRecords: allQcRecords,
        outsourceChallans: allOutsourceChallans,
      });
      if (check.warnings.length > 0) {
        const proceed = await confirmAction({
          title: `Complete ${prc.prcNo} with Open Items?`,
          message: `${check.warnings.join(' ')} Mark ${prc.prcNo} COMPLETED anyway?`,
          confirmLabel: 'Yes, Mark Completed',
          cancelLabel: 'Review',
          tone: 'danger',
        });
        if (!proceed) return;
      }
    }
    try {
      const updatedFields: Omit<PrcRecord, 'id'> = {
        ...prc,
        status: nextStatus,
        completedQty: nextCompleted,
        stageStockQty: nextStatus === 'COMPLETED' ? 0 : prc.stageStockQty,
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        prc.id,
        updatedFields,
        'Production SOP',
        `${prc.prcNo} -> ${nextStatus}`
      );
      await syncItemOperationalCounters({
        prcOrders: allPrcOrders.map((p) => (p.id === prc.id ? { ...p, ...updatedFields } : p)),
      });
    } catch {
      // handled by saveRecord
    }
  };

  const handleSelectQrPrc = (prc: PrcRecord) => {
    setSelectedPrcId(prc.id);
    setQrStage(prc.currentStage || 'Cutting');
    const idx = stageNames.findIndex((s) => s.toLowerCase() === (prc.currentStage || '').toLowerCase());
    setQrNextStage(idx >= 0 && idx < stageNames.length - 1 ? stageNames[idx + 1] : 'Final Inspection');
    const rem = computeOpenPrcRemaining(prc);
    setQrAcceptedQty(String(rem > 0 ? rem : 0));
    setQrRejectedQty('0');
  };

  const handleSubmitQrAction = async () => {
    if (!activeQrPrc || !prodRbac.canWriteProduction || qrSaving) return;
    const acc = Number(qrAcceptedQty) || 0;
    const rej = qrTab === 'CHALLAN_REQUEST' ? 0 : Number(qrRejectedQty) || 0;
    const check = validateQrStageLog({
      prc: activeQrPrc,
      actionType: qrTab,
      stageName: qrStage,
      nextStage: qrNextStage,
      acceptedQty: acc,
      rejectedQty: rej,
      logDate: qrLogDate,
    });
    if (!check.valid) {
      notify(check.error || 'Invalid quantity.', 'error');
      return;
    }
    if (check.warning) {
      notify(check.warning, 'info');
    }

    if (qrTab === 'CHALLAN_REQUEST') {
      // Log challan request & open Outsource Add Challan prefilled!
      setQrSaving(true);
      try {
        await saveRecord(
          FIRESTORE_COLLECTIONS.PROCESS_LOGS,
          null,
          {
            prcId: activeQrPrc.id,
            prcNo: activeQrPrc.prcNo,
            productName: activeQrPrc.productName,
            batchNo: activeQrPrc.batchNo || '',
            stageName: qrStage,
            processFrom: activeQrPrc.currentStage,
            nextStage: qrNextStage,
            actionType: 'CHALLAN_REQUEST',
            logDate: qrLogDate || todayIsoDate(),
            acceptedQty: acc,
            rejectedQty: 0,
            pendingQty: computeOpenPrcRemaining(activeQrPrc),
            operatorName: qrOperator || currentMember?.displayName || 'Operator',
            machineName: qrMachine || 'Outsource Request',
            shiftName: qrShift,
            reasonCode: '',
            reasonText: '',
            remark: qrRemark.trim() || `Challan request for ${qrStage}`,
          },
          'Production QR Log',
          `${activeQrPrc.prcNo} Challan Req`
        );
        setChallanPrefillPrc(activeQrPrc);
        setEditingChallan(null);
        setChallanModalOpen(true);
      } finally {
        setQrSaving(false);
      }
      return;
    }

    setQrSaving(true);
    try {
      const reasonParts = qrReason.split(' - ');
      const rCode = reasonParts.length > 1 ? reasonParts[0].trim() : '';
      const rText = reasonParts.length > 1 ? reasonParts.slice(1).join(' - ').trim() : qrReason.trim();

      const counters = computeNextPrcCountersAfterStageLog({
        prc: activeQrPrc,
        actionType: qrTab,
        acceptedQty: acc,
        rejectedQty: rej,
        nextStage: qrNextStage,
      });
      const nextStageValue = counters.currentStage;
      const movedTargetStage = qrTab === 'MOVEMENT' && qrNextStage.trim() ? qrNextStage.trim() : nextStageValue;
      const isMovingToFir = qrTab === 'MOVEMENT' && safeLower(movedTargetStage) === 'final inspection' && acc > 0;

      const encodedLogRemark =
        qrStartTime.trim() || qrEndTime.trim() || qrWipHeatLot.trim()
          ? mergeProcessLogMeta(qrRemark.trim(), {
              startTime: qrStartTime.trim(),
              endTime: qrEndTime.trim(),
              wipHeatLot: qrWipHeatLot.trim(),
              consumedMatCost: 0,
              unitCostRollup: 0,
              selectedSerials: '',
              mrNo: '',
              mivNo: '',
              qcDocNo: '',
            })
          : qrRemark.trim();

      await saveRecord(
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        null,
        {
          prcId: activeQrPrc.id,
          prcNo: activeQrPrc.prcNo,
          productName: activeQrPrc.productName,
          batchNo: activeQrPrc.batchNo || '',
          stageName: qrStage,
          processFrom: activeQrPrc.currentStage,
          nextStage: movedTargetStage,
          actionType: qrTab,
          logDate: qrLogDate || todayIsoDate(),
          acceptedQty: acc,
          rejectedQty: rej,
          pendingQty: counters.pendingAfter,
          operatorName: qrOperator || currentMember?.displayName || 'Operator',
          machineName: qrMachine || '',
          shiftName: qrShift,
          reasonCode: rCode,
          reasonText: rText,
          remark: encodedLogRemark,
        },
        'Production QR Log',
        `${activeQrPrc.prcNo} (${qrTab})`
      );

      const updatedPrcPayload: Omit<PrcRecord, 'id'> = {
        ...activeQrPrc,
        currentStage: counters.currentStage,
        completedQty: counters.completedQty,
        rejectedQty: counters.rejectedQty,
        pendingQcQty: counters.pendingQcQty,
        stageStockQty: counters.stageStockQty,
        status: activeQrPrc.status === 'PLANNING' ? 'IN_PROGRESS' : activeQrPrc.status,
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.PRCS,
        activeQrPrc.id,
        updatedPrcPayload,
        'Production',
        activeQrPrc.prcNo
      );

      let nextAllQcs = allQcRecords;
      // If moved to Final Inspection, auto-create an INPROGRESS Final Inspection QC lot only if none is open (deduplicated)
      if (isMovingToFir) {
        const existingOpenFir = allQcRecords.find(
          (q) =>
            (q.testCategory === 'FINAL_INSPECTION' || q.qcModule === 'FINAL_INSPECTION') &&
            q.prcNo.toLowerCase() === activeQrPrc.prcNo.toLowerCase() &&
            q.result === 'PENDING' &&
            q.subStatus !== 'COMPLETED'
        );
        if (existingOpenFir) {
          const nextInsp = Number(((existingOpenFir.inspectedQty || 0) + acc).toFixed(3));
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            existingOpenFir.id,
            { ...existingOpenFir, inspectedQty: nextInsp },
            'Quality & NDT',
            existingOpenFir.reportNo
          );
          nextAllQcs = allQcRecords.map((q) =>
            q.id === existingOpenFir.id ? { ...q, inspectedQty: nextInsp } : q
          );
        } else {
          const repNo = nextFyScopedDocNo('QC', financialYear, allQcRecords.map((r) => r.reportNo), 3);
          const firPayload = {
            reportNo: repNo,
            inspectionDate: qrLogDate || todayIsoDate(),
            prcNo: activeQrPrc.prcNo,
            batchNo: activeQrPrc.batchNo || '',
            heatNo: activeQrPrc.heatNo || '',
            productName: activeQrPrc.productName,
            customerName: activeQrPrc.customerName || 'SELF',
            qcModule: 'FINAL_INSPECTION',
            subStatus: 'INPROGRESS',
            refDocNo: `LOT-${activeQrPrc.prcNo.split('/').pop() || '1'}`,
            processName: qrStage,
            machineName: qrMachine || '',
            operatorName: qrOperator || currentMember?.displayName || 'Operator',
            testCategory: 'FINAL_INSPECTION',
            testMethod: 'API 598 FINAL',
            standardSpec: 'API 598 / ASME B16.34',
            shellPressureBar: 207,
            seatPressureBar: 152,
            pneumaticPressureBar: 6,
            holdTimeSec: 60,
            inspectedQty: acc,
            acceptedQty: 0,
            rejectedQty: 0,
            inspectorName: currentMember?.displayName || 'GVPL QC',
            result: 'PENDING' as const,
            remarks: `Auto-queued from Production Movement (${activeQrPrc.prcNo})`,
          };
          await saveRecord(
            FIRESTORE_COLLECTIONS.QC_RECORDS,
            null,
            firPayload,
            'Quality & NDT',
            repNo
          );
          nextAllQcs = [{ id: `tmp_${repNo}`, ...firPayload } as unknown as (typeof allQcRecords)[number], ...allQcRecords];
        }
      }

      const nextAllPrcs = allPrcOrders.map((p) =>
        p.id === activeQrPrc.id ? { ...p, ...updatedPrcPayload } : p
      );
      await syncItemOperationalCounters({ prcOrders: nextAllPrcs, qcRecords: nextAllQcs });

      setQrRemark('');
      setQrReason('');
      notify(`Recorded ${qrTab.replace('_', ' ')} for ${activeQrPrc.prcNo}.`, 'success');
    } finally {
      setQrSaving(false);
    }
  };

  // ---------------- COLUMN DEFINITIONS ----------------
  const demandCols: ColumnDef<OrderDemandRow>[] = [
    { key: 'itemName', label: 'Product / Valve', accessor: (r) => r.itemName },
    { key: 'itemCode', label: 'Code', mono: true, accessor: (r) => r.itemCode || '-' },
    { key: 'totalDemand', label: 'Total Demand', align: 'right', accessor: (r) => r.totalDemand },
    { key: 'mrpQty', label: 'MRP / Active PRC', align: 'right', accessor: (r) => r.mrpQty },
    { key: 'prodFinish', label: 'Prod. Finish', align: 'right', accessor: (r) => r.prodFinish },
    { key: 'rtdQty', label: 'RTD Stock', align: 'right', accessor: (r) => r.rtdQty },
    {
      key: 'shortageQty',
      label: 'Shortage Qty',
      align: 'right',
      accessor: (r) => r.shortageQty,
      render: (r) => (
        <span className={`font-mono font-bold ${r.shortageQty > 0 ? 'text-rose-600' : 'text-emerald-600'}`}>
          {r.shortageQty}
        </span>
      ),
    },
  ];

  const mrpCols: ColumnDef<MrpForecastRow>[] = [
    {
      key: 'select',
      label: 'SEL',
      accessor: () => '',
      render: (r) =>
        r.netShortage > 0 && r.itemType !== 'FINISH_GOODS' ? (
          <input
            type="checkbox"
            aria-label={`Select ${r.itemName} for bulk purchase`}
            checked={selectedMrpItems.includes(r.itemName)}
            onChange={(e) => {
              setSelectedMrpItems((prev) =>
                e.target.checked ? [...prev, r.itemName] : prev.filter((n) => n !== r.itemName)
              );
            }}
            className="w-4 h-4 accent-[var(--gvpl-accent)] cursor-pointer"
          />
        ) : (
          <span className="text-[10px] text-slate-400">-</span>
        ),
    },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.itemName },
    { key: 'itemType', label: 'Type', accessor: (r) => r.itemType.replace('_', ' ') },
    { key: 'demand', label: 'Demand', align: 'right', accessor: (r) => r.demand },
    { key: 'availableStock', label: 'Available Stock', align: 'right', accessor: (r) => r.availableStock },
    { key: 'wipStock', label: 'WIP Stock', align: 'right', accessor: (r) => r.wipStock },
    { key: 'prGenerated', label: 'PR Generated', align: 'right', accessor: (r) => r.prGenerated },
    { key: 'pendingPo', label: 'Pending PO', align: 'right', accessor: (r) => r.pendingPo },
    {
      key: 'netShortage',
      label: 'Net Shortage',
      align: 'right',
      accessor: (r) => r.netBalance,
      render: (r) => (
        <button
          type="button"
          onClick={() => setMrpBreakdownRow(r)}
          title="Click to view Direct SO & BOM Demand Breakdown"
          className={`font-mono font-bold underline decoration-dotted underline-offset-2 hover:opacity-80 ${
            r.netBalance < 0 ? 'text-rose-600' : 'text-emerald-600'
          }`}
        >
          {r.netBalance > 0 ? `+${r.netBalance}` : r.netBalance} {r.uom}
        </button>
      ),
    },
  ];

  const sopCols: ColumnDef<PrcRecord>[] = [
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
    { key: 'prcDate', label: 'PRC Date', mono: true, accessor: (r) => r.prcDate },
    { key: 'customerName', label: 'Customer', accessor: (r) => r.customerName || 'SELF' },
    { key: 'soNo', label: 'SO No. / Date', mono: true, accessor: (r) => [r.soNo, r.soDate].filter(Boolean).join(' ') || '-' },
    { key: 'productName', label: 'Item / Valve Name', accessor: (r) => r.productName },
    {
      key: 'batchNo',
      label: 'Batch / Heat / IBR',
      mono: true,
      accessor: (r) => [r.batchNo, r.heatNo].filter(Boolean).join(' / ') || '-',
      render: (r) => {
        const linkedLog = ibrLogs.find(
          (l) =>
            (l.prcNo && safeLower(l.prcNo) === safeLower(r.prcNo)) ||
            (r.soNo && safeLower(l.orderNo) === safeLower(r.soNo))
        );
        const prcIsIbr = !linkedLog && isPrcIbr(r, items, allSalesDocs, ibrLogs);
        const match = prcIsIbr
          ? matchIbrForOrderLine(r.productName, r.customerName || '', r.qty, ibrMtcs)
          : null;
        return (
          <div>
            <div className="font-mono">{[r.batchNo, r.heatNo].filter(Boolean).join(' / ') || '-'}</div>
            {linkedLog ? (
              <div className="text-[10px] font-sans text-emerald-700 dark:text-emerald-300">
                IBR Consumed: {linkedLog.mtcNo} ({linkedLog.status})
              </div>
            ) : match && match.spec.nominalSizeMm > 0 && match.totalAvailable > 0 ? (
              <div className="text-[10px] font-sans text-indigo-700 dark:text-indigo-300">
                IBR {match.spec.calculatedForgingMm}mm: {match.primaryMtcNo} ({match.totalAvailable} Avail • {match.primaryOwnerLabel} • {match.primaryCustodyLabel})
              </div>
            ) : null}
          </div>
        );
      },
    },
    { key: 'currentStage', label: 'Current Stage', accessor: (r) => r.currentStage },
    { key: 'qty', label: 'Progress', align: 'right', accessor: (r) => `${r.completedQty} / ${r.qty}` },
    { key: 'remark', label: 'Remark', accessor: (r) => r.remark || r.instruction || '-' },
  ];

  const outsourceCols: ColumnDef<OutsourceChallanRecord>[] = [
    {
      key: 'challanNo',
      label: 'Challan / SCO / DC',
      mono: true,
      accessor: (r) => r.challanNo,
      render: (r) => {
        const sco = parseOutsourceScoMeta(r);
        const overdueDays = daysOverdueForChallan(r, todayIsoDate());
        return (
          <div>
            <div className="flex items-center gap-1.5 flex-wrap">
              <span className="font-mono font-bold text-[var(--gvpl-text)]">{r.challanNo}</span>
              {r.transferType === 'V2V_TRANSFER' && (
                <span className="px-1.5 py-0.5 rounded bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 text-[9px] font-bold">
                  V2V
                </span>
              )}
              {overdueDays > 0 && (
                <span className="px-1.5 py-0.5 rounded bg-rose-500/15 text-rose-700 dark:text-rose-300 text-[9px] font-bold">
                  SLA +{overdueDays}d
                </span>
              )}
            </div>
            {(sco.dcNo || sco.grnScNo) && (
              <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">
                {sco.dcNo ? `DC:${sco.dcNo}` : ''} {sco.grnScNo ? `GRN-SC:${sco.grnScNo}` : ''}
              </div>
            )}
            {(r.sourceChallanNo || r.nextChallanNo) && (
              <div className="text-[10px] font-mono text-indigo-600 dark:text-indigo-300">
                {r.sourceChallanNo ? `From ${r.sourceChallanNo}` : ''}
                {r.sourceChallanNo && r.nextChallanNo ? ' -> ' : ''}
                {r.nextChallanNo ? `To ${r.nextChallanNo}` : ''}
              </div>
            )}
          </div>
        );
      },
    },
    { key: 'challanDate', label: 'Challan Date', mono: true, accessor: (r) => r.challanDate },
    { key: 'vendorName', label: 'Vendor Name', accessor: (r) => r.vendorName },
    { key: 'prcNo', label: 'PRC No.', mono: true, accessor: (r) => r.prcNo },
    { key: 'productName', label: 'Item / Product', accessor: (r) => r.productName },
    { key: 'processName', label: 'Process', accessor: (r) => r.processName },
    { key: 'challanQty', label: 'Challan Qty', align: 'right', accessor: (r) => r.challanQty },
    { key: 'okQty', label: 'OK / Rej / Pend', align: 'right', accessor: (r) => `${r.okQty} / ${r.rejQty} / ${r.pendingQty}` },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  const processCols: ColumnDef<ConfigMasterRecord>[] = [
    { key: 'code', label: 'Code', mono: true, accessor: (r) => r.code || '-' },
    { key: 'name', label: 'Process Name', accessor: (r) => r.name },
    { key: 'flagA', label: 'Line Inspection', accessor: (r) => (r.flagA ? 'Yes' : 'No'), render: (r) => <StatusBadge label={r.flagA ? 'YES' : 'NO'} /> },
    { key: 'category', label: 'Process Type', accessor: (r) => r.category || 'Other' },
    { key: 'subtitle', label: 'Remark', accessor: (r) => r.subtitle || r.details || '-' },
  ];

  const reasonCols: ColumnDef<ConfigMasterRecord>[] = [
    { key: 'code', label: 'Reason Code', mono: true, accessor: (r) => r.code || '-' },
    { key: 'name', label: 'Reason Description', accessor: (r) => r.name },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  const sopStatusCounts = useMemo(() => {
    const counts: Record<SopStatusTab, number> = {
      PLANNING: 0,
      IN_PROGRESS: 0,
      COMPLETED: 0,
      ON_HOLD: 0,
      SHORT_CLOSED: 0,
    };
    prcOrders.forEach((p) => {
      if (p.status in counts) counts[p.status as SopStatusTab]++;
    });
    return counts;
  }, [prcOrders]);

  return (
    <div className="space-y-4">
      {/* Top 8-Module Navigation Ribbon + Optional Defaults Loader */}
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-[var(--gvpl-border)]">
        <div className="flex flex-wrap items-center gap-1.5">
          {PRODUCTION_SECTIONS.map((sec) => {
            const active = productionSubSection === sec.id;
            return (
              <button
                key={sec.id}
                type="button"
                onClick={() => setProductionSubSection(sec.id)}
                className={`px-3 py-1.5 rounded-md text-xs font-semibold border transition ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]/60'
                }`}
              >
                {sec.label}
              </button>
            );
          })}
        </div>

        {prodRbac.canLoadProductionDefaults && showSampleAndDefaultLoaders && (
          <button
            type="button"
            disabled={seeding}
            onClick={async () => {
              setSeeding(true);
              try {
                await seedProductionDefaults();
              } finally {
                setSeeding(false);
              }
            }}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition disabled:opacity-50"
          >
            <Database className="w-3.5 h-3.5" />
            {seeding ? 'Loading Defaults...' : 'Load GVPL Production Defaults'}
          </button>
        )}
      </div>

      {/* 1. ORDER DEMAND */}
      {productionSubSection === 'ORDER_DEMAND' && (
        <div className="space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-bold text-[var(--gvpl-text)]">Order Demand Planning</h2>
              <p className="text-xs text-[var(--gvpl-text-meta)]">
                Live Finish Goods &amp; Semi-Finish demand synced with Item Master stock and active PRCs.
              </p>
            </div>
          </div>
          <DataGrid
            rows={orderDemandRows}
            columns={demandCols}
            addLabel={prodRbac.canWriteProduction ? 'New PRC' : undefined}
            onAdd={prodRbac.canWriteProduction ? () => openCreatePrc() : undefined}
            onExport={(f) =>
              exportToCsv(
                'GVPL_Order_Demand.csv',
                demandCols.map((c) => c.label),
                f.map((r) => demandCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) =>
              prodRbac.canWriteProduction ? (
                <button
                  type="button"
                  onClick={() => {
                    const eligErr = validateMrpCreatePrcEligibility({
                      itemName: row.itemName,
                      shortageQty: row.shortageQty,
                      existingPrcs: allPrcOrders,
                    });
                    if (eligErr) {
                      notify(eligErr, 'info');
                      return;
                    }
                    openCreatePrc({ productName: row.itemName, qty: row.shortageQty });
                  }}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded text-[11px] font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-90"
                >
                  <Plus className="w-3 h-3" /> Create PRC
                </button>
              ) : null
            }
          />
        </div>
      )}

      {/* 2. MRP (MATERIAL REQUIREMENTS PLANNING) */}
      {productionSubSection === 'MRP' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-bold text-[var(--gvpl-text)]">MRP — Material Requirements Planning</h2>
              <p className="text-xs text-[var(--gvpl-text-meta)]">
                Auto-connected across Item Master, Store Stock, Production WIP, Purchase Indents &amp; Pending POs.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              {prodRbac.canWriteProduction && selectedMrpItems.length > 0 && (
                <>
                  <button
                    type="button"
                    disabled={bulkPurchaseBusy}
                    onClick={() => {
                      void (async () => {
                        setBulkPurchaseBusy(true);
                        try {
                          const chosen = mrpRows.filter((r) => selectedMrpItems.includes(r.itemName));
                          const docNo = await createBulkPurchaseFromMrp('PR', chosen);
                          if (docNo) setSelectedMrpItems([]);
                        } finally {
                          setBulkPurchaseBusy(false);
                        }
                      })();
                    }}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50"
                  >
                    <ShoppingCart className="w-3.5 h-3.5" /> Bulk PR ({selectedMrpItems.length})
                  </button>
                  <button
                    type="button"
                    disabled={bulkPurchaseBusy}
                    onClick={() => {
                      setBulkPoSupplier(
                        parties.find((p) => ['SUPPLIER', 'VENDOR', 'BOTH'].includes(p.partyType))?.companyName || ''
                      );
                      setBulkPoModalOpen(true);
                    }}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-50"
                  >
                    <FileSpreadsheet className="w-3.5 h-3.5" /> Bulk PO ({selectedMrpItems.length})
                  </button>
                </>
              )}
              <button
                type="button"
                onClick={() => {
                  setDestination('PURCHASE');
                  setPurchaseSubSection('PURCHASE_INDENT');
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:border-[var(--gvpl-accent)]"
              >
                <ShoppingCart className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> View Purchase Indents
              </button>
            </div>
          </div>
          <DataGrid
            rows={mrpRows}
            columns={mrpCols}
            onExport={(f) =>
              exportToCsv(
                'GVPL_MRP_Forecast.csv',
                mrpCols.filter((c) => c.key !== 'select').map((c) => c.label),
                f.map((r) => mrpCols.filter((c) => c.key !== 'select').map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  title="PO / GRN History Intelligence"
                  onClick={() => setHistoryItemName(row.itemName)}
                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-violet-500/15 text-violet-700 dark:text-violet-300 hover:bg-violet-500/25"
                >
                  <History className="w-3 h-3" /> History
                </button>
                {prodRbac.canWriteProduction && (
                  <>
                    <button
                      type="button"
                      title="Create PRC in Production"
                      onClick={() => {
                        const eligErr = validateMrpCreatePrcEligibility({
                          itemName: row.itemName,
                          shortageQty: row.netShortage,
                          existingPrcs: allPrcOrders,
                        });
                        if (eligErr) {
                          notify(eligErr, 'info');
                          return;
                        }
                        openCreatePrc({ productName: row.itemName, qty: row.netShortage });
                      }}
                      className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-sky-600 text-white hover:bg-sky-700"
                    >
                      <Factory className="w-3 h-3" /> +PRC
                    </button>
                    <button
                      type="button"
                      title="Raise Purchase Indent (PR)"
                      onClick={() => void handleRaisePurchaseIndent(row)}
                      className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700"
                    >
                      <ShoppingCart className="w-3 h-3" /> +PR
                    </button>
                  </>
                )}
              </div>
            )}
          />
          <EnterpriseMrpRunPanel />
        </div>
      )}

      {/* 3. SOP DESK */}
      {productionSubSection === 'SOP_DESK' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  { id: 'PLANNING', label: 'Planning Jobs' },
                  { id: 'IN_PROGRESS', label: 'In Progress' },
                  { id: 'COMPLETED', label: 'Completed' },
                  { id: 'ON_HOLD', label: 'On Hold' },
                  { id: 'SHORT_CLOSED', label: 'Short Closed' },
                ] as Array<{ id: SopStatusTab; label: string }>
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setSopTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold border transition ${
                    sopTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {t.label} ({sopStatusCounts[t.id]})
                </button>
              ))}
            </div>

            <div className="flex items-center gap-2">
              <select
                value={sopRouteFilter}
                onChange={(e) => setSopRouteFilter(e.target.value as 'ALL' | 'REGULAR' | 'REWORK')}
                aria-label="Route Type Filter"
                className="px-2.5 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              >
                <option value="ALL">All Routes</option>
                <option value="REGULAR">Regular PRC</option>
                <option value="REWORK">Rework PRC</option>
              </select>
            </div>
          </div>

          {sopSplitPrc && (
            <SopDeskSplitWorkbench
              prc={allPrcOrders.find((p) => p.id === sopSplitPrc.id) || sopSplitPrc}
              onClose={() => setSopSplitPrc(null)}
              onJumpToMivIssue={(targetPrc, itemName, qty) => {
                setAgentDraftAction({
                  type: 'OPEN_STORE_ISSUE',
                  payload: { prcNo: targetPrc.prcNo, itemName, qty },
                });
                setStoreSubSection('RM_ISSUE');
                setDestination('STORE');
              }}
            />
          )}

          <DataGrid
            rows={filteredSopPrcs}
            columns={sopCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.PRCS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.PRCS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.PRCS, q)}
            addLabel={prodRbac.canWriteProduction ? 'New PRC' : undefined}
            onAdd={prodRbac.canWriteProduction ? () => openCreatePrc() : undefined}
            onExport={(f) =>
              exportToCsv(
                `GVPL_SOP_${sopTab}.csv`,
                sopCols.map((c) => c.label),
                f.map((r) => sopCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => {
              const actions: RowActionItem[] = [
                {
                  id: 'sop-split',
                  label: `SOP Split (${row.prcNo})`,
                  shortLabel: 'SOP Split',
                  icon: <Layers className="w-3 h-3" />,
                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-sky-600 text-white hover:bg-sky-700',
                  onClick: () => setSopSplitPrc((cur) => (cur?.id === row.id ? null : row)),
                },
                {
                  id: 'req-mat',
                  label: `Required Materials (${row.prcNo})`,
                  icon: <Package className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-violet-500/15 text-violet-600 hover:bg-violet-500/25',
                  hidden: !(prodRbac.canWriteProduction && (row.status === 'PLANNING' || row.status === 'IN_PROGRESS' || row.status === 'ON_HOLD')),
                  onClick: () => setReqMaterialPrc(row),
                },
                {
                  id: 'set-route',
                  label: `Set Process Route (${row.prcNo})`,
                  icon: <Layers className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25',
                  hidden: !(prodRbac.canWriteProduction && (row.status === 'PLANNING' || row.status === 'IN_PROGRESS' || row.status === 'ON_HOLD')),
                  onClick: () => setRoutePrc(row),
                },
                {
                  id: 'start-gate',
                  label: 'Start PRC Gate (Verify BOM & Initial Stage)',
                  icon: <PlayCircle className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25',
                  hidden: !(prodRbac.canWriteProduction && row.status === 'PLANNING'),
                  onClick: () => setStartGatePrc(row),
                },
                {
                  id: 'qr-workbench',
                  label: 'Open in QR Log Workbench',
                  icon: <QrCode className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25',
                  hidden: !(prodRbac.canWriteProduction && row.status === 'IN_PROGRESS'),
                  onClick: () => {
                    handleSelectQrPrc(row);
                    setProductionSubSection('PRODUCTION_LOG_QR');
                  },
                },
                {
                  id: 'hold-prc',
                  label: 'Put On Hold',
                  icon: <PauseCircle className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                  hidden: !(prodRbac.canModifyProduction && row.status === 'IN_PROGRESS'),
                  onClick: () => void handlePrcLifecycle(row, 'ON_HOLD'),
                },
                {
                  id: 'complete-prc',
                  label: 'Mark Completed',
                  icon: <CheckCircle2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25',
                  hidden: !(prodRbac.canModifyProduction && row.status === 'IN_PROGRESS'),
                  onClick: () => void handlePrcLifecycle(row, 'COMPLETED'),
                },
                {
                  id: 'resume-prc',
                  label: 'Resume PRC',
                  icon: <PlayCircle className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25',
                  hidden: !(prodRbac.canModifyProduction && row.status === 'ON_HOLD'),
                  onClick: () => void handlePrcLifecycle(row, 'IN_PROGRESS'),
                },
                {
                  id: 'short-close-prc',
                  label: 'Short Close PRC',
                  icon: <XCircle className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-slate-500/15 text-slate-600 hover:bg-slate-500/25',
                  hidden: !(prodRbac.canModifyProduction && row.status !== 'SHORT_CLOSED' && row.status !== 'COMPLETED'),
                  onClick: () => {
                    void (async () => {
                      const ok = await confirmAction({
                        title: 'Short Close PRC?',
                        message: `Are you sure you want to short close ${row.prcNo}?`,
                        confirmLabel: 'Yes, Short Close',
                        cancelLabel: 'No, Cancel',
                        tone: 'danger',
                      });
                      if (ok) void handlePrcLifecycle(row, 'SHORT_CLOSED');
                    })();
                  },
                },
                {
                  id: 'thermal-tag',
                  label: `Print PRC Thermal Traveler Sticker (${row.prcNo})`,
                  icon: <QrCode className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25',
                  onClick: () =>
                    setThermalLabels([
                      {
                        title: row.productName,
                        code: row.prcNo,
                        subtitle: `Cust: ${row.customerName || 'SELF'} | Stage: ${row.currentStage}`,
                        heatOrBatch: `Batch: ${row.batchNo || '-'} | Heat: ${row.heatNo || '-'}`,
                        qtyOrSpec: `Qty: ${row.qty} | Done: ${row.completedQty}`,
                        dateText: row.prcDate,
                        footerNote: 'GVPL PRC SHOP-FLOOR TRAVELER',
                      },
                    ]),
                },
                {
                  id: 'ibr-consume',
                  label: `Consume IBR Forging Stock for ${row.prcNo}`,
                  icon: <Flame className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25',
                  hidden: !isPrcIbr(row, items, allSalesDocs, ibrLogs),
                  onClick: () =>
                    navigateToIbr({
                      targetTab: 'STOCK_LEDGER',
                      clientName: row.customerName || 'GHANSHYAM VALVES',
                      orderNo: row.soNo || row.prcNo,
                      poNo: row.custPoNo || '',
                      prcNo: row.prcNo,
                      description: row.productName,
                      qty: Math.max(1, Number(row.qty || 0) - Number(row.completedQty || 0)),
                      sourceModule: 'PRODUCTION_PRC',
                    }),
                },
                {
                  id: 'print-prc',
                  label: `Print Branded PRC Sheet (${row.prcNo})`,
                  icon: <Printer className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
                  onClick: () => openOfficialPrcPrint(row, companyInfo),
                },
                {
                  id: 'edit-prc',
                  label: `Edit ${row.prcNo}`,
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                  hidden: !prodRbac.canModifyProduction,
                  onClick: () => {
                    setEditingPrc(row);
                    setPrcPrefill(null);
                    setPrcModalOpen(true);
                  },
                },
                {
                  id: 'reverse-prc',
                  label: `Reverse Stage (${row.prcNo})`,
                  icon: <RotateCcw className="w-3.5 h-3.5" />,
                  group: 'reverse',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                  hidden: !(prodRbac.canModifyProduction && row.status !== 'PLANNING'),
                  onClick: () =>
                    void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.PRCS, row.id, 'Production', row.prcNo),
                },
                {
                  id: 'delete-prc',
                  label: `Delete ${row.prcNo}`,
                  icon: <Trash2 className="w-3.5 h-3.5" />,
                  group: 'delete',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                  hidden: !prodRbac.canDeleteProduction,
                  onClick: () =>
                    void deleteRecord(FIRESTORE_COLLECTIONS.PRCS, row.id, 'Production', row.prcNo),
                },
              ];
              return <AdaptiveRowActions actions={actions} />;
            }}
          />
        </div>
      )}

      {/* 4. PRODUCTION LOG — 18+ STAGE BOARD */}
      {productionSubSection === 'PRODUCTION_LOG' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-bold text-[var(--gvpl-text)]">Production Process Stage Board</h2>
              <p className="text-xs text-[var(--gvpl-text-meta)]">
                Click any process stage card to open its active PRCs directly in the QR Workbench.
              </p>
            </div>
            <button
              type="button"
              onClick={() => {
                setSelectedStageFilter('ALL');
                setProductionSubSection('PRODUCTION_LOG_QR');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white"
            >
              <QrCode className="w-3.5 h-3.5" /> Open Full QR Workbench
            </button>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-3.5">
            {stageCards.map((card) => (
              <button
                key={card.stageName}
                type="button"
                onClick={() => {
                  setSelectedStageFilter(card.stageName);
                  setQrStage(card.stageName);
                  setProductionSubSection('PRODUCTION_LOG_QR');
                }}
                className="text-left rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-sm hover:border-[var(--gvpl-accent)] hover:shadow-md transition overflow-hidden flex flex-col"
              >
                <div className="p-3.5 flex-1 space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-sm font-bold text-[var(--gvpl-text)] truncate">{card.stageName}</span>
                    {card.activePrcCount > 0 && (
                      <span className="px-2 py-0.5 text-[10px] font-bold rounded-full bg-sky-500/15 text-sky-600">
                        {card.activePrcCount} PRC
                      </span>
                    )}
                  </div>
                  <div className="grid grid-cols-4 gap-1.5 pt-1">
                    <div>
                      <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">IN</div>
                      <div className="text-sm font-mono font-bold text-sky-600">{card.inQty}</div>
                    </div>
                    <div>
                      <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">OK</div>
                      <div className="text-sm font-mono font-bold text-emerald-600">{card.okQty}</div>
                    </div>
                    <div>
                      <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">PEND QC</div>
                      <div className={`text-sm font-mono font-bold ${card.pendingQc > 0 ? 'text-amber-600' : 'text-[var(--gvpl-text)]'}`}>
                        {card.pendingQc}
                      </div>
                    </div>
                    <div>
                      <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">STOCK</div>
                      <div className="text-sm font-mono font-bold text-[var(--gvpl-text)]">{card.stock}</div>
                    </div>
                  </div>
                </div>
                <div className="px-3.5 py-1.5 bg-[#0284c7] text-white text-[11px] font-semibold flex items-center justify-between">
                  <span>Manufacturing</span>
                  <span>View Queue &rarr;</span>
                </div>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* 5. PRODUCTION LOG (QR) — SPLIT-PANE OPERATOR WORKBENCH */}
      {productionSubSection === 'PRODUCTION_LOG_QR' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          {/* LEFT PANE: PRODUCTION PROCESS DETAIL */}
          <div className="lg:col-span-8 space-y-4">
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
              <div className="px-4 py-2.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <QrCode className="w-4 h-4 text-[var(--gvpl-accent)]" />
                  <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                    PRODUCTION PROCESS DETAIL
                  </span>
                </div>
                <div className="flex flex-wrap gap-1">
                  {(
                    [
                      { id: 'ACCEPT', label: 'Accept' },
                      { id: 'ADD_LOG', label: 'Add Log' },
                      { id: 'CHALLAN_REQUEST', label: 'Challan Request' },
                      { id: 'MOVEMENT', label: 'Movement' },
                    ] as Array<{ id: QrWorkbenchTab; label: string }>
                  ).map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => setQrTab(t.id)}
                      className={`px-2.5 py-1 rounded text-xs font-semibold transition ${
                        qrTab === t.id
                          ? 'bg-[var(--gvpl-accent)] text-white'
                          : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border border-[var(--gvpl-border)]'
                      }`}
                    >
                      {t.label}
                    </button>
                  ))}
                </div>
              </div>

              <div className="p-4 space-y-3.5">
                {/* Collapsible Wall-Kiosk Operator Clock-In & Live PRC Timer */}
                <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] overflow-hidden">
                  <button
                    type="button"
                    onClick={() => setKioskExpanded((v) => !v)}
                    className="w-full px-3 py-2 flex items-center justify-between gap-2 hover:bg-[var(--gvpl-header)] transition text-left"
                  >
                    <div className="flex items-center gap-2">
                      <Clock className={`w-4 h-4 ${kioskRunning ? 'text-emerald-600' : 'text-[var(--gvpl-accent)]'}`} />
                      <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                        Wall-Kiosk Operator Clock-In & Live Timer
                      </span>
                    </div>
                    <div className="flex items-center gap-2">
                      <span className={`font-mono text-xs font-bold ${kioskRunning ? 'text-emerald-600' : 'text-[var(--gvpl-text-sec)]'}`}>
                        {`${String(Math.floor(kioskElapsedSec / 60)).padStart(2, '0')}:${String(kioskElapsedSec % 60).padStart(2, '0')}`}
                      </span>
                      <StatusBadge label={kioskRunning ? 'RUNNING' : kioskExpanded ? 'HIDE' : 'OPEN'} />
                    </div>
                  </button>
                  {kioskExpanded && (
                    <div className="p-3 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-card)] space-y-3">
                      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
                        <SearchableSelect
                          label="Kiosk Operator (Badge / Name)"
                          value={kioskOperator}
                          options={operatorOptions}
                          onChange={(val) => {
                            setKioskOperator(val);
                            if (!qrOperator) setQrOperator(val);
                          }}
                          placeholder="Scan badge or select operator..."
                          allowCustom
                        />
                        <Field
                          label="Session OK Qty"
                          value={kioskSessionQty}
                          onChange={setKioskSessionQty}
                          type="number"
                        />
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            disabled={kioskRunning || !prodRbac.canWriteProduction || !activeQrPrc}
                            onClick={() => {
                              const now = new Date();
                              const hhmm = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
                              setKioskStartMs(Date.now());
                              setKioskElapsedSec(0);
                              setKioskStartClock(hhmm);
                              setQrStartTime(hhmm);
                              if (kioskOperator) setQrOperator(kioskOperator);
                              setKioskRunning(true);
                            }}
                            className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md text-xs font-semibold bg-emerald-600 text-white disabled:opacity-40"
                          >
                            <PlayCircle className="w-3.5 h-3.5" /> Start Clock
                          </button>
                          <button
                            type="button"
                            disabled={!kioskRunning || !prodRbac.canWriteProduction || !activeQrPrc || qrSaving}
                            onClick={async () => {
                              if (!activeQrPrc) return;
                              const now = new Date();
                              const endStr = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
                              const startStr = kioskStartClock || qrStartTime || endStr;
                              const elapsedMins = Math.max(1, Math.ceil(kioskElapsedSec / 60));
                              setKioskRunning(false);
                              setQrStartTime(startStr);
                              setQrEndTime(endStr);
                              if (kioskOperator) setQrOperator(kioskOperator);

                              const sessQty = Number(kioskSessionQty) > 0 ? Number(kioskSessionQty) : 1;
                              const stageUse = qrStage || activeQrPrc.currentStage || 'Cutting';
                              const check = validateQrStageLog({
                                prc: activeQrPrc,
                                actionType: 'ADD_LOG',
                                stageName: stageUse,
                                nextStage: activeQrPrc.currentStage,
                                acceptedQty: sessQty,
                                rejectedQty: 0,
                                logDate: qrLogDate,
                              });
                              if (!check.valid) {
                                notify(check.error || 'Cannot log kiosk session on this PRC.', 'error');
                                return;
                              }
                              setQrSaving(true);
                              try {
                                const counters = computeNextPrcCountersAfterStageLog({
                                  prc: activeQrPrc,
                                  actionType: 'ADD_LOG',
                                  acceptedQty: sessQty,
                                  rejectedQty: 0,
                                  nextStage: activeQrPrc.currentStage,
                                });
                                const remarkEnc = mergeProcessLogMeta(`Kiosk Session (${elapsedMins}m)`, {
                                  startTime: startStr,
                                  endTime: endStr,
                                  wipHeatLot: qrWipHeatLot.trim(),
                                  consumedMatCost: 0,
                                  unitCostRollup: 0,
                                  selectedSerials: '',
                                  mrNo: '',
                                  mivNo: '',
                                  qcDocNo: '',
                                }).slice(0, 390);
                                await saveRecord(
                                  FIRESTORE_COLLECTIONS.PROCESS_LOGS,
                                  null,
                                  {
                                    prcId: activeQrPrc.id,
                                    prcNo: activeQrPrc.prcNo,
                                    productName: activeQrPrc.productName,
                                    batchNo: activeQrPrc.batchNo || '',
                                    stageName: stageUse,
                                    processFrom: activeQrPrc.currentStage,
                                    nextStage: activeQrPrc.currentStage,
                                    actionType: 'ADD_LOG',
                                    logDate: qrLogDate || todayIsoDate(),
                                    acceptedQty: sessQty,
                                    rejectedQty: 0,
                                    pendingQty: counters.pendingAfter,
                                    operatorName: kioskOperator || qrOperator || currentMember?.displayName || 'Operator',
                                    machineName: qrMachine || '',
                                    shiftName: qrShift,
                                    reasonCode: '',
                                    reasonText: '',
                                    remark: remarkEnc,
                                  },
                                  'Production Kiosk',
                                  `${activeQrPrc.prcNo} (${elapsedMins}m)`
                                );
                                await saveRecord(
                                  FIRESTORE_COLLECTIONS.PRCS,
                                  activeQrPrc.id,
                                  {
                                    ...activeQrPrc,
                                    completedQty: counters.completedQty,
                                    rejectedQty: counters.rejectedQty,
                                    pendingQcQty: counters.pendingQcQty,
                                    stageStockQty: counters.stageStockQty,
                                    status: activeQrPrc.status === 'PLANNING' ? 'IN_PROGRESS' : activeQrPrc.status,
                                  },
                                  'Production',
                                  activeQrPrc.prcNo
                                );
                                setKioskElapsedSec(0);
                                setKioskStartMs(0);
                                notify(`Logged Kiosk Session (${elapsedMins}m, Qty ${sessQty}) for ${activeQrPrc.prcNo}.`, 'success');
                              } finally {
                                setQrSaving(false);
                              }
                            }}
                            className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white disabled:opacity-40"
                          >
                            <PauseCircle className="w-3.5 h-3.5" /> Stop &amp; Log
                          </button>
                        </div>
                      </div>
                    </div>
                  )}
                </div>

                {activeQrPrc ? (
                  <div className="p-3 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent)]/25 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="text-sm font-bold text-[var(--gvpl-text)]">
                        {activeQrPrc.prcNo} — {activeQrPrc.productName}
                      </div>
                      <div className="text-xs text-[var(--gvpl-text-sec)]">
                        Customer: <strong>{activeQrPrc.customerName}</strong> • Batch:{' '}
                        <span className="font-mono">{activeQrPrc.batchNo || '-'}</span> • Current Stage:{' '}
                        <strong>{activeQrPrc.currentStage}</strong>
                      </div>
                    </div>
                    <div className="text-right">
                      <StatusBadge label={activeQrPrc.status} />
                      <div className="text-xs font-mono font-bold mt-1 text-[var(--gvpl-accent)]">
                        Done {activeQrPrc.completedQty} / {activeQrPrc.qty} (Rej: {activeQrPrc.rejectedQty})
                      </div>
                    </div>
                  </div>
                ) : (
                  <div className="p-4 text-center text-xs text-[var(--gvpl-text-meta)] border border-dashed border-[var(--gvpl-border)] rounded-lg">
                    Select a PRC from the right pane or create a new PRC to log shop-floor production.
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <Field label="Log Date" value={qrLogDate} onChange={setQrLogDate} type="date" />
                  <SearchableSelect
                    label="Process Stage"
                    value={qrStage}
                    options={stageNames.map((s) => ({ value: s, label: s }))}
                    onChange={setQrStage}
                    placeholder="Search stage..."
                    allowCustom
                    addNewLabel="+ Add Process Stage"
                    onAddNew={() => navigateToMasterCreator('QR Workbench', 'PRODUCTION', 'PROCESS_MASTER')}
                  />
                  {qrTab === 'MOVEMENT' ? (
                    <SearchableSelect
                      label="Move To Next Stage"
                      value={qrNextStage}
                      options={stageNames.map((s) => ({ value: s, label: s }))}
                      onChange={setQrNextStage}
                      placeholder="Search next stage..."
                      allowCustom
                      addNewLabel="+ Add Process Stage"
                      onAddNew={() => navigateToMasterCreator('QR Workbench', 'PRODUCTION', 'PROCESS_MASTER')}
                    />
                  ) : (
                    <SearchableSelect
                      label="Shift"
                      value={qrShift}
                      options={shiftOptions.map((s) => ({ value: s, label: s }))}
                      onChange={setQrShift}
                      placeholder="Search shift..."
                      allowCustom
                      addNewLabel="+ Add Shift in User Master"
                      onAddNew={() => navigateToMasterCreator('QR Workbench', 'USER_MASTER', 'SHIFT')}
                    />
                  )}
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
                  <Field
                    label={qrTab === 'CHALLAN_REQUEST' ? 'Challan Qty *' : 'OK / Accepted Qty *'}
                    value={qrAcceptedQty}
                    onChange={setQrAcceptedQty}
                    type="number"
                  />
                  {qrTab !== 'CHALLAN_REQUEST' && (
                    <Field label="Rejected Qty" value={qrRejectedQty} onChange={setQrRejectedQty} type="number" />
                  )}
                  <SearchableSelect
                    label="Operator"
                    value={qrOperator}
                    options={operatorOptions}
                    onChange={setQrOperator}
                    placeholder="Select Operator..."
                    allowCustom
                    addNewLabel="+ Add Employee in User Master"
                    onAddNew={() => navigateToMasterCreator('QR Workbench', 'USER_MASTER', 'USER_MASTER')}
                  />
                  <SearchableSelect
                    label="Machine"
                    value={qrMachine}
                    options={machineOptions}
                    onChange={setQrMachine}
                    placeholder="Select Machine..."
                    allowCustom
                    addNewLabel="+ Add Machine in Item Master"
                    onAddNew={() => navigateToMasterCreator('QR Workbench', 'ITEM_MASTER', 'MACHINE')}
                  />
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <Field label="Start Time" value={qrStartTime} onChange={setQrStartTime} placeholder="08:30" />
                  <Field label="End Time" value={qrEndTime} onChange={setQrEndTime} placeholder="17:00" />
                  <Field label="WIP Heat / Lot Tag" value={qrWipHeatLot} onChange={setQrWipHeatLot} placeholder="Auto or custom HT-..." />
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <SearchableSelect
                    label="Rejection / Idle Reason (from Reason Master)"
                    value={qrReason}
                    options={rejectionReasonOptions}
                    onChange={setQrReason}
                    placeholder="Optional reason..."
                    allowCustom
                    addNewLabel="+ Add Reason in Reason Master"
                    onAddNew={() => navigateToMasterCreator('QR Workbench', 'PRODUCTION', 'REASON_MASTER')}
                  />
                  <Field label="Shop-Floor Remark" value={qrRemark} onChange={setQrRemark} placeholder="Notes, heat no., inspection observation..." />
                </div>

                <div className="flex items-center justify-end gap-2 pt-2 border-t border-[var(--gvpl-border)]">
                  {activeQrPrc && (
                    <button
                      type="button"
                      onClick={() => openOfficialPrcPrint(activeQrPrc, companyInfo)}
                      className="inline-flex items-center gap-1.5 px-3 py-2 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]"
                    >
                      <Printer className="w-3.5 h-3.5" /> Print PRC
                    </button>
                  )}
                  {prodRbac.canWriteProduction && (
                    <SaveActionButton
                      saving={qrSaving}
                      label={
                        qrTab === 'ACCEPT'
                          ? 'Accept Batch'
                          : qrTab === 'ADD_LOG'
                          ? 'Save Production Log'
                          : qrTab === 'CHALLAN_REQUEST'
                          ? 'Request & Create Outsource Challan'
                          : 'Record Stage Movement'
                      }
                      onClick={handleSubmitQrAction}
                    />
                  )}
                </div>
              </div>
            </div>

            {/* Process Transaction History */}
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
              <div className="px-4 py-2.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] flex items-center justify-between">
                <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                  Process Transaction History ({activePrcLogs.length})
                </span>
                <ArrowRightLeft className="w-4 h-4 text-[var(--gvpl-text-meta)]" />
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead className="bg-[var(--gvpl-bg)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                    <tr>
                      <th className="text-left px-3 py-2">Date</th>
                      <th className="text-left px-3 py-2">PRC No.</th>
                      <th className="text-left px-3 py-2">Action</th>
                      <th className="text-left px-3 py-2">Stage &rarr; Next</th>
                      <th className="text-right px-3 py-2">OK / Rej</th>
                      <th className="text-left px-3 py-2">Operator / Machine</th>
                      <th className="text-left px-3 py-2">Reason / Remark</th>
                      {prodRbac.canDeleteProduction && <th className="text-right px-3 py-2">Action</th>}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[var(--gvpl-border)]">
                    {activePrcLogs.length === 0 ? (
                      <tr>
                        <td colSpan={prodRbac.canDeleteProduction ? 8 : 7} className="px-3 py-6 text-center text-[var(--gvpl-text-meta)]">
                          No process transactions logged for this PRC yet.
                        </td>
                      </tr>
                    ) : (
                      activePrcLogs.map((log: ProcessLogRecord) => (
                        <tr key={log.id} className="hover:bg-[var(--gvpl-header)]/50">
                          <td className="px-3 py-2 font-mono">{log.logDate}</td>
                          <td className="px-3 py-2 font-mono font-semibold">{log.prcNo}</td>
                          <td className="px-3 py-2">
                            <StatusBadge label={log.actionType} />
                          </td>
                          <td className="px-3 py-2">
                            {log.stageName}
                            {log.nextStage && log.nextStage !== log.stageName ? ` → ${log.nextStage}` : ''}
                          </td>
                          <td className="px-3 py-2 text-right font-mono">
                            <span className="text-emerald-600 font-bold">{log.acceptedQty}</span> /{' '}
                            <span className="text-rose-600">{log.rejectedQty}</span>
                          </td>
                          <td className="px-3 py-2">{[log.operatorName, log.machineName].filter(Boolean).join(' • ') || '-'}</td>
                          <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">
                            {(() => {
                              const pMeta = parseProcessLogMeta(log.remark);
                              const cleanRem = stripProcessLogMeta(log.remark);
                              const extra = [
                                pMeta.startTime || pMeta.endTime ? `${pMeta.startTime || '-'}-${pMeta.endTime || '-'}` : '',
                                pMeta.wipHeatLot ? `WIP: ${pMeta.wipHeatLot}` : '',
                                pMeta.unitCostRollup > 0 ? `Unit Rs.${pMeta.unitCostRollup}` : '',
                              ]
                                .filter(Boolean)
                                .join(' | ');
                              return [log.reasonCode, log.reasonText, cleanRem, extra].filter(Boolean).join(' — ') || '-';
                            })()}
                          </td>
                          {prodRbac.canDeleteProduction && (
                            <td className="px-3 py-2 text-right">
                              <AdaptiveRowActions
                                align="right"
                                actions={[
                                  {
                                    id: 'delete-log',
                                    label: 'Delete Process Log',
                                    icon: <Trash2 className="w-3.5 h-3.5" />,
                                    group: 'delete',
                                    iconOnlyInline: true,
                                    inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-500/10',
                                    onClick: () =>
                                      void deleteRecord(
                                        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
                                        log.id,
                                        'Process Log',
                                        `${log.prcNo} (${log.stageName})`,
                                        {
                                          onCommit: async () => {
                                            const linkedPrc = allPrcOrders.find(
                                              (p) => p.id === log.prcId || safeLower(p.prcNo) === safeLower(log.prcNo)
                                            );
                                            if (!linkedPrc) return;
                                            const reversal = computeQrLogDeletionReversal(linkedPrc, log);
                                            const patchedPrc: Omit<PrcRecord, 'id'> = {
                                              ...linkedPrc,
                                              ...reversal,
                                            };
                                            await saveRecord(
                                              FIRESTORE_COLLECTIONS.PRCS,
                                              linkedPrc.id,
                                              patchedPrc,
                                              'Production',
                                              linkedPrc.prcNo
                                            );
                                            await syncItemOperationalCounters({
                                              prcOrders: allPrcOrders.map((p) =>
                                                p.id === linkedPrc.id ? { ...p, ...patchedPrc } : p
                                              ),
                                            });
                                          },
                                        }
                                      ),
                                  },
                                ]}
                              />
                            </td>
                          )}
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </div>

          {/* RIGHT PANE: PRC DETAIL LIST */}
          <div className="lg:col-span-4 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col max-h-[680px]">
            <div className="px-3.5 py-2.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text)]">
                  PRC DETAIL ({qrCandidatePrcs.length})
                </span>
                {selectedStageFilter !== 'ALL' && (
                  <button
                    type="button"
                    onClick={() => setSelectedStageFilter('ALL')}
                    className="text-[11px] font-semibold text-[var(--gvpl-accent)] hover:underline"
                  >
                    Clear Stage: {selectedStageFilter}
                  </button>
                )}
              </div>
              <div className="relative">
                <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
                <input
                  value={qrPrcQuery}
                  onChange={(e) => setQrPrcQuery(e.target.value)}
                  placeholder="Scan QR or search PRC / Product..."
                  className="w-full pl-8 pr-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                />
              </div>
            </div>

            <div className="flex-1 overflow-y-auto divide-y divide-[var(--gvpl-border)]">
              {qrCandidatePrcs.length === 0 ? (
                <div className="p-6 text-center text-xs text-[var(--gvpl-text-meta)]">No matching active PRCs.</div>
              ) : (
                qrCandidatePrcs.map((prc) => {
                  const selected = activeQrPrc?.id === prc.id;
                  return (
                    <button
                      key={prc.id}
                      type="button"
                      onClick={() => handleSelectQrPrc(prc)}
                      className={`w-full text-left p-3 transition ${
                        selected
                          ? 'bg-[var(--gvpl-accent-soft)] border-l-4 border-l-[var(--gvpl-accent)]'
                          : 'hover:bg-[var(--gvpl-header)]'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-mono font-bold text-[var(--gvpl-accent)]">{prc.prcNo}</span>
                        <StatusBadge label={prc.status} />
                      </div>
                      <div className="text-xs font-semibold text-[var(--gvpl-text)] mt-1 line-clamp-2">{prc.productName}</div>
                      <div className="flex items-center justify-between text-[11px] text-[var(--gvpl-text-meta)] mt-1.5">
                        <span>Stage: {prc.currentStage}</span>
                        <span className="font-mono font-semibold">
                          {prc.completedQty}/{prc.qty}
                        </span>
                      </div>
                    </button>
                  );
                })
              )}
            </div>
          </div>
        </div>
      )}

      {/* 6. OUTSOURCE (JOB WORK CHALLANS — GST SEC 143) */}
      {productionSubSection === 'OUTSOURCE' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setOutsourceTab('PENDING')}
                className={`px-3.5 py-1.5 rounded-md text-xs font-semibold border ${
                  outsourceTab === 'PENDING'
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                }`}
              >
                Pending ({outsourceChallans.filter((c) => c.status !== 'COMPLETED').length})
              </button>
              <button
                type="button"
                onClick={() => setOutsourceTab('COMPLETED')}
                className={`px-3.5 py-1.5 rounded-md text-xs font-semibold border ${
                  outsourceTab === 'COMPLETED'
                    ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                    : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                }`}
              >
                Completed ({outsourceChallans.filter((c) => c.status === 'COMPLETED').length})
              </button>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => setVendorRatesOpen(true)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-accent)] hover:text-white transition"
              >
                <FileSpreadsheet className="w-3.5 h-3.5" /> Vendor Rate Contracts ({vendorRates.length})
              </button>
              <div className="text-xs text-[var(--gvpl-text-meta)] flex items-center gap-1.5">
                <Truck className="w-3.5 h-3.5" /> 2-Page GST Sec 143 Challan PDF
              </div>
            </div>
          </div>

          <DataGrid
            rows={filteredOutsource}
            columns={outsourceCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, q)}
            addLabel={prodRbac.canWriteProduction ? 'Add Challan' : undefined}
            onAdd={
              prodRbac.canWriteProduction
                ? () => {
                    setEditingChallan(null);
                    setChallanPrefillPrc(null);
                    setChallanModalOpen(true);
                  }
                : undefined
            }
            onExport={(f) =>
              exportToCsv(
                `GVPL_Outsource_${outsourceTab}.csv`,
                outsourceCols.map((c) => c.label),
                f.map((r) => outsourceCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <AdaptiveRowActions
                actions={[
                  {
                    id: 'inward-oc',
                    label: `Receive / Inward ${row.challanNo}`,
                    shortLabel: 'Inward',
                    icon: <ClipboardCheck className="w-3 h-3" />,
                    inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                    hidden: !(prodRbac.canWriteProduction && row.status !== 'COMPLETED'),
                    onClick: () => setReceiveChallan(row),
                  },
                  {
                    id: 'grn-sc',
                    label: `Post 4-Bucket GRN-SC Offset for ${row.challanNo}`,
                    shortLabel: 'GRN-SC',
                    icon: <Layers className="w-3 h-3" />,
                    inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white hover:bg-amber-700',
                    hidden: !(prodRbac.canWriteProduction && row.status !== 'COMPLETED'),
                    onClick: () => setGrnScChallan(row),
                  },
                  {
                    id: 'bill-oc',
                    label: `Generate Job-Work Purchase Bill for ${row.challanNo}`,
                    shortLabel: 'Bill',
                    icon: <FileSpreadsheet className="w-3 h-3" />,
                    inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-600 text-white hover:bg-indigo-700',
                    hidden: !prodRbac.canWriteProduction,
                    onClick: async () => {
                      const billCheck = validateJobWorkBillEligibility({
                        challan: row,
                        existingVouchers: allFinanceVouchers,
                        vendorRates,
                      });
                      if (!billCheck.valid) {
                        notify(billCheck.error || 'Cannot generate Job-Work Bill.', 'error');
                        return;
                      }
                      const { billQty: qty, unitRate: rate, matchedRate } = billCheck;
                      const taxable = Number((qty * rate).toFixed(2));
                      const gstAmt = Number((taxable * 0.12).toFixed(2));
                      const total = Number((taxable + gstAmt).toFixed(2));
                      const party = parties.find((p) => safeLower(p.companyName) === safeLower(row.vendorName));
                      const billNo = nextFyScopedDocNo('JWB', financialYear, allFinanceVouchers.map((v) => v.voucherNo), 3);
                      const isIgst =
                        Boolean(party?.state && companyInfo?.state) &&
                        safeLower(party?.state) !== safeLower(companyInfo?.state);
                      await saveRecord(
                        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
                        null,
                        {
                          voucherType: 'PURCHASE_BILL',
                          voucherNo: billNo,
                          voucherDate: todayIsoDate(),
                          dueDate: todayIsoDate(),
                          partyName: row.vendorName,
                          partyGstin: party?.gstin || '',
                          partyType: party?.partyType || 'VENDOR',
                          gstType: isIgst ? 'IGST' : 'CGST+SGST',
                          refDocNo: row.challanNo,
                          soOrPoNo: row.prcNo || '',
                          ewayBillNo: '',
                          vehicleNo: row.vehicleNo || '',
                          transportName: row.transportName || '',
                          subTotal: taxable,
                          freightAmount: 0,
                          packingAmount: 0,
                          cgstAmount: isIgst ? 0 : Number((gstAmt / 2).toFixed(2)),
                          sgstAmount: isIgst ? 0 : Number((gstAmt / 2).toFixed(2)),
                          igstAmount: isIgst ? gstAmt : 0,
                          tdsAmount: 0,
                          tcsAmount: 0,
                          roundOffAmount: 0,
                          netAmount: total,
                          paidAmount: 0,
                          balanceAmount: total,
                          paymentMode: 'BANK_NEFT',
                          paymentRef: '',
                          isExport: false,
                          currency: 'INR',
                          exchangeRate: 1,
                          incoterms: '',
                          portOfLoading: '',
                          portOfDischarge: '',
                          shippingBillNo: '',
                          lutOrIgstType: '',
                          packingCratesJson: '',
                          irnNo: '',
                          ackNo: '',
                          ackDate: '',
                          signedQrText: '',
                          status: 'UNPAID',
                          itemsJson: JSON.stringify([
                            {
                              itemName: `Job-Work: ${row.processName} (${row.productName})`,
                              hsnCode: '998898',
                              qty,
                              uom: matchedRate?.uom || 'NOS',
                              rate,
                              gstPercent: 12,
                              amount: taxable,
                            },
                          ]),
                          remark: `Auto-generated from Outsource Challan ${row.challanNo}${matchedRate ? ` @ Contract INR ${rate}` : ''}`.slice(0, 580),
                        },
                        'Job-Work Bill',
                        billNo
                      );
                      notify(`Job-Work Bill ${billNo} created in Accounts (INR ${total.toFixed(2)})`, 'success');
                    },
                  },
                  {
                    id: 'print-dc',
                    label: `Print Returnable Subcontract DC (${row.challanNo})`,
                    shortLabel: 'DC',
                    icon: <Printer className="w-3 h-3" />,
                    inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]',
                    onClick: () => printReturnableSubcontractDc(row, companyInfo),
                  },
                  {
                    id: 'print-sec143',
                    label: `Print 2-Page GST Sec 143 Challan (${row.challanNo})`,
                    icon: <Printer className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25',
                    onClick: () => {
                      const matchedVendor = parties.find(
                        (p) => safeLower(p.companyName) === safeLower(row.vendorName)
                      );
                      const matchedItem = items.find(
                        (i) => safeLower(i.itemName) === safeLower(row.productName)
                      );
                      openOfficialOutsourceChallanPrint(row, companyInfo, matchedVendor, matchedItem);
                    },
                  },
                  {
                    id: 'edit-oc',
                    label: `Edit ${row.challanNo}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    hidden: !prodRbac.canModifyProduction,
                    onClick: () => {
                      setEditingChallan(row);
                      setChallanPrefillPrc(null);
                      setChallanModalOpen(true);
                    },
                  },
                  {
                    id: 'reverse-oc',
                    label: `Reverse Stage (${row.challanNo})`,
                    icon: <RotateCcw className="w-3.5 h-3.5" />,
                    group: 'reverse',
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600 hover:bg-amber-500/25',
                    hidden: !(prodRbac.canModifyProduction && row.status === 'COMPLETED'),
                    onClick: () =>
                      void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, row.id, 'Outsource', row.challanNo),
                  },
                  {
                    id: 'delete-oc',
                    label: `Delete ${row.challanNo}`,
                    icon: <Trash2 className="w-3.5 h-3.5" />,
                    group: 'delete',
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25',
                    hidden: !prodRbac.canDeleteProduction,
                    onClick: () =>
                      void deleteRecord(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, row.id, 'Outsource', row.challanNo),
                  },
                ]}
              />
            )}
          />
        </div>
      )}

      {/* 7. PROCESS MASTER */}
      {productionSubSection === 'PROCESS_MASTER' && (
        <DataGrid
          rows={processList}
          columns={processCols}
          addLabel={prodRbac.canWriteProduction ? 'Add Process' : undefined}
          onAdd={
            prodRbac.canWriteProduction
              ? () => {
                  setEditingProcess(null);
                  setProcessModalOpen(true);
                }
              : undefined
          }
          onExport={(f) =>
            exportToCsv(
              'GVPL_Process_Master.csv',
              processCols.map((c) => c.label),
              f.map((r) => processCols.map((c) => c.accessor(r)))
            )
          }
          renderActions={(row) => (
            <AdaptiveRowActions
              actions={[
                {
                  id: 'edit-process',
                  label: `Edit ${row.name}`,
                  icon: <Edit2 className="w-3.5 h-3.5" />,
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600',
                  hidden: !prodRbac.canModifyProduction,
                  onClick: () => {
                    setEditingProcess(row);
                    setProcessModalOpen(true);
                  },
                },
                {
                  id: 'delete-process',
                  label: `Delete ${row.name}`,
                  icon: <Trash2 className="w-3.5 h-3.5" />,
                  group: 'delete',
                  iconOnlyInline: true,
                  inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600',
                  hidden: !prodRbac.canDeleteProduction,
                  onClick: () =>
                    void deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, row.id, 'Process Master', row.name),
                },
              ]}
            />
          )}
        />
      )}

      {/* 8. REASON MASTER (4 TABS) */}
      {productionSubSection === 'REASON_MASTER' && (
        <div className="space-y-3">
          <div className="flex flex-wrap gap-1.5">
            {(
              [
                { id: 'REJECTION_REASON', label: 'Rejection Reason' },
                { id: 'IDLE_REASON', label: 'Idle Reason' },
                { id: 'REWORK_REASON', label: 'Rework Reason' },
                { id: 'NON_FEASIBILITY_REASON', label: 'Non Feasibility Reason' },
              ] as Array<{ id: ReasonCategoryKey; label: string }>
            ).map((t) => {
              const count = configMasters.filter((c) => c.masterType === t.id).length;
              return (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setReasonTab(t.id)}
                  className={`px-3 py-1.5 rounded-md text-xs font-semibold border ${
                    reasonTab === t.id
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {t.label} ({count})
                </button>
              );
            })}
          </div>

          <DataGrid
            rows={reasonRows}
            columns={reasonCols}
            addLabel={prodRbac.canWriteProduction ? 'Add Reason' : undefined}
            onAdd={
              prodRbac.canWriteProduction
                ? () => {
                    setEditingReason(null);
                    setReasonModalOpen(true);
                  }
                : undefined
            }
            onExport={(f) =>
              exportToCsv(
                `GVPL_${reasonTab}.csv`,
                reasonCols.map((c) => c.label),
                f.map((r) => reasonCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <AdaptiveRowActions
                actions={[
                  {
                    id: 'edit-reason',
                    label: `Edit ${row.name}`,
                    icon: <Edit2 className="w-3.5 h-3.5" />,
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-amber-500/15 text-amber-600',
                    hidden: !prodRbac.canModifyProduction,
                    onClick: () => {
                      setEditingReason(row);
                      setReasonModalOpen(true);
                    },
                  },
                  {
                    id: 'delete-reason',
                    label: `Delete ${row.name}`,
                    icon: <Trash2 className="w-3.5 h-3.5" />,
                    group: 'delete',
                    iconOnlyInline: true,
                    inlineClassName: 'p-1.5 rounded-full bg-rose-500/15 text-rose-600',
                    hidden: !prodRbac.canDeleteProduction,
                    onClick: () =>
                      void deleteRecord(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, row.id, 'Reason Master', row.name),
                  },
                ]}
              />
            )}
          />
        </div>
      )}

      {/* 9. PATTERNS, FORGING DIES & TOOL ROOM INSERTS */}
      {productionSubSection === 'TOOLING_DIES' && <ProductionToolingAndDiesTab />}

      {/* 10. PRODUCTION PLANNING & MACHINE SCHEDULE */}
      {productionSubSection === 'PROD_SCHEDULE' && <ProductionScheduleTab />}

      {/* Modals */}
      <PrcEditorModal
        open={prcModalOpen}
        editing={editingPrc}
        prefill={prcPrefill}
        onClose={() => setPrcModalOpen(false)}
      />
      <OutsourceChallanModal
        open={challanModalOpen}
        editing={editingChallan}
        prefillPrc={challanPrefillPrc}
        onClose={() => setChallanModalOpen(false)}
      />
      <ReceiveJobworkModal challan={receiveChallan} onClose={() => setReceiveChallan(null)} />
      <GrnScOffsetModal challan={grnScChallan} onClose={() => setGrnScChallan(null)} />
      <ProcessMasterModal
        open={processModalOpen}
        editing={editingProcess}
        onClose={() => setProcessModalOpen(false)}
      />
      <ReasonMasterModal
        open={reasonModalOpen}
        editing={editingReason}
        defaultCategory={reasonTab}
        onClose={() => setReasonModalOpen(false)}
      />
      <ThermalLabelModal
        open={thermalLabels !== null}
        labels={thermalLabels || []}
        defaultSize="50x25"
        onClose={() => setThermalLabels(null)}
      />
      <VendorRateContractsModal open={vendorRatesOpen} onClose={() => setVendorRatesOpen(false)} />
      <PrcRequiredMaterialModal prc={reqMaterialPrc} onClose={() => setReqMaterialPrc(null)} />
      <PrcSetProcessesModal prc={routePrc} onClose={() => setRoutePrc(null)} />
      <PrcStartGateModal
        prc={startGatePrc}
        onOpenMaterials={(p) => setReqMaterialPrc(p)}
        onOpenRoute={(p) => setRoutePrc(p)}
        onClose={() => setStartGatePrc(null)}
      />
      <Modal
        open={mrpBreakdownRow !== null}
        onClose={() => setMrpBreakdownRow(null)}
        title={mrpBreakdownRow ? `MRP Demand Breakdown — ${mrpBreakdownRow.itemName}` : 'MRP Demand Breakdown'}
        subtitle="Cumulative Direct Open SO / Min Stock demand plus exploded BOM child requirements"
        maxWidthClass="max-w-2xl"
        footer={
          <button
            type="button"
            onClick={() => setMrpBreakdownRow(null)}
            className="px-4 py-2 text-xs rounded-md border border-[var(--gvpl-border)]"
          >
            Close
          </button>
        }
      >
        {mrpBreakdownRow && (
          <div className="space-y-3 text-xs">
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-2.5">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Direct Demand</div>
                <div className="font-mono font-bold text-sm">{mrpBreakdownRow.directDemand} {mrpBreakdownRow.uom}</div>
              </div>
              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-2.5">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">BOM Demand</div>
                <div className="font-mono font-bold text-sm">{mrpBreakdownRow.bomDemand} {mrpBreakdownRow.uom}</div>
              </div>
              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-2.5">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Total Supply</div>
                <div className="font-mono font-bold text-sm">
                  {mrpBreakdownRow.availableStock + mrpBreakdownRow.wipStock + mrpBreakdownRow.prGenerated + mrpBreakdownRow.pendingPo} {mrpBreakdownRow.uom}
                </div>
              </div>
              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-2.5">
                <div className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">Net Balance</div>
                <div className={`font-mono font-bold text-sm ${mrpBreakdownRow.netBalance < 0 ? 'text-rose-600' : 'text-emerald-600'}`}>
                  {mrpBreakdownRow.netBalance > 0 ? `+${mrpBreakdownRow.netBalance}` : mrpBreakdownRow.netBalance} {mrpBreakdownRow.uom}
                </div>
              </div>
            </div>

            <div className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
              <table className="w-full text-xs">
                <thead className="bg-slate-800 text-white">
                  <tr>
                    <th className="px-3 py-2 text-left">Source</th>
                    <th className="px-3 py-2 text-left">Ref</th>
                    <th className="px-3 py-2 text-left">Contributing Line</th>
                    <th className="px-3 py-2 text-right">Qty</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {mrpBreakdownRow.demandBreakdown.length === 0 ? (
                    <tr>
                      <td colSpan={4} className="px-3 py-4 text-center text-[var(--gvpl-text-meta)]">
                        No active SO, Min Stock, or BOM demand lines for this item.
                      </td>
                    </tr>
                  ) : (
                    mrpBreakdownRow.demandBreakdown.map((entry, idx) => (
                      <tr key={`${entry.sourceType}-${entry.refDoc}-${idx}`} className="bg-[var(--gvpl-card)]">
                        <td className="px-3 py-2 font-semibold">{entry.sourceType.replace('_', ' ')}</td>
                        <td className="px-3 py-2 font-mono">{entry.refDoc}</td>
                        <td className="px-3 py-2">{entry.label}</td>
                        <td className="px-3 py-2 text-right font-mono font-bold">{entry.qty} {mrpBreakdownRow.uom}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </Modal>
      <Modal
        open={bulkPoModalOpen}
        onClose={() => !bulkPurchaseBusy && setBulkPoModalOpen(false)}
        title={`Create Consolidated Bulk PO (${selectedMrpItems.length} Items)`}
        maxWidthClass="max-w-md"
        footer={
          <>
            <button
              type="button"
              disabled={bulkPurchaseBusy}
              onClick={() => setBulkPoModalOpen(false)}
              className="px-3 py-1.5 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton
              saving={bulkPurchaseBusy}
              label="Confirm Bulk PO"
              onClick={() => {
                void (async () => {
                  if (!bulkPoSupplier.trim()) {
                    notify('Select or enter a Supplier name for Bulk PO.', 'error');
                    return;
                  }
                  setBulkPurchaseBusy(true);
                  try {
                    const chosen = mrpRows.filter((r) => selectedMrpItems.includes(r.itemName));
                    const docNo = await createBulkPurchaseFromMrp('PO', chosen, bulkPoSupplier.trim());
                    if (docNo) {
                      setSelectedMrpItems([]);
                      setBulkPoModalOpen(false);
                    }
                  } finally {
                    setBulkPurchaseBusy(false);
                  }
                })();
              }}
            />
          </>
        }
      >
        <div className="space-y-2 text-xs">
          <SearchableSelect
            label="Select Approved Supplier *"
            value={bulkPoSupplier}
            options={parties
              .filter((p) => ['SUPPLIER', 'VENDOR', 'BOTH'].includes(p.partyType))
              .map((p) => ({
                value: p.companyName,
                label: p.companyName,
                sublabel: p.gstin || p.city || 'Supplier',
              }))}
            onChange={setBulkPoSupplier}
            allowCustom
            placeholder="Pick vendor..."
          />
          <div className="p-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            Selected items: <strong>{selectedMrpItems.join(', ')}</strong>
          </div>
        </div>
      </Modal>
      <PrHistoryIntelligenceModal
        open={historyItemName !== null}
        onClose={() => setHistoryItemName(null)}
        itemName={historyItemName || ''}
        purchaseDocs={allPurchaseDocs}
        storeTxns={allStoreTxns}
      />
    </div>
  );
};
