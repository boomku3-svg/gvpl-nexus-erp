import React, { useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Box,
  CheckCircle2,
  ClipboardCheck,
  Download,
  Edit2,
  Flame,
  Lock,
  Mail,
  MessageCircle,
  Package,
  Plus,
  Printer,
  QrCode,
  ReceiptText,
  RotateCcw,
  Search,
  ShieldCheck,
  Trash2,
  Truck,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, KpiCard, Modal, StatusBadge } from '../components/UiPrimitives';
import { ErrorBoundary } from '../components/ErrorBoundary';
import { ThermalLabelModal } from '../components/ThermalLabelModal';
import { DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import { openEmailShare, openWhatsAppShare, addDaysDmy } from '../lib/enterpriseEngines';
import { safeLower } from '../lib/cloudSanitizer';
import type { ThermalLabelPayload } from '../lib/thermalLabelsAndMtcPrint';
import { matchDispatchIbrStatus } from '../lib/cloudSanitizer';
import { isDispatchChallanIbr } from '../lib/ibrEngine';
import { DeliveryChallanModal, SalesPackingModal } from './SalesSuiteModals';
import {
  effectiveDispatchType,
  nextDispatchDocNo,
  parseSalesLines,
  todayIsoDate,
} from '../lib/salesHelpers';
import {
  buildPackingPrefillFromQueueRow,
  buildChallanPrefillFromPacking,
  buildChallanPrefillFromSoRemaining,
  computeDispatchQueueRows,
  computePackingSlipConsumption,
  findLinkedInvoiceForChallan,
  parseLogisticsMeta,
  serializeBoxDetailsWithLogistics,
  stripLogisticsMeta,
  validateDispatchLogisticsMeta,
  type DispatchQueueRow,
  type PodStatus,
} from '../lib/packingDispatchEngine';
import {
  buildSalesRbacCapabilities,
  isClosedDispatchStatus,
  validateDispatchDelete,
  validateDispatchSave,
} from '../lib/salesValidation';
import {
  computeConsumedQtyByItem,
  computeFinalQcPassSummary,
  computeUnpackedPrcBatches,
  resolvePartyTaxDefaults,
} from '../lib/erpValidation';
import { evaluateSalesOrderCompletionUpdates } from '../lib/itemCountersSync';
import {
  openOfficialDeliveryChallanPrint,
  openOfficialPackingListPrint,
} from '../lib/gvplPrintBrand';
import {
  buildInvoiceFromDispatchPlan,
  computeVoucherTotals,
  normalizeIsoDate,
  round2,
} from '../lib/accountsGstValidation';
import {
  mergeSalesGovernanceMeta,
  parseSalesGovernanceMeta,
} from '../lib/enterpriseUpgradeEngine';
import { computePendingSoDispatchBuckets } from '../lib/serialSf7AndTraceEngine';
import {
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type PackingDispatchSection,
} from '../types/erp';

function exportRowsToCsv(filename: string, headers: string[], rows: (string | number)[][]) {
  const escCsv = (v: string | number) => {
    const s = String(v ?? '');
    return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const csv = [headers.map(escCsv).join(','), ...rows.map((r) => r.map(escCsv).join(','))].join('\n');
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${filename}_${todayIsoDate()}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export const PackingDispatchView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    packingDispatchSubSection,
    setPackingDispatchSubSection,
    salesDocs,
    allSalesDocs,
    dispatchRecords: dispatches,
    allDispatchRecords,
    items,
    parties,
    configMasters,
    bomDefinitions,
    prcOrders: prcs,
    allPrcOrders,
    qcRecords,
    allQcRecords,
    allFinanceVouchers,
    allValveSerials,
    qaComplianceRecords,
    ibrMtcs,
    ibrLogs,
    navigateToIbr,
    setDestination,
    setSalesSubSection,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    syncItemOperationalCounters,
    confirmAction,
    currentMember,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    isAdmin,
    notify,
  } = useErp();

  const canWrite = canWriteModule('Packing & Dispatch');
  const canModify = canModifyModule('Packing & Dispatch');
  const canDelete = canDeleteModule('Packing & Dispatch');
  const canWriteAccounts = canWriteModule('Account Master');
  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWrite,
        canModifySales: canModify,
        canDeleteSales: canDelete,
      }),
    [isAdmin, canWrite, canModify, canDelete]
  );

  const activeTab: PackingDispatchSection = packingDispatchSubSection;
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [overdueOnly, setOverdueOnly] = useState(false);

  const [packingModalOpen, setPackingModalOpen] = useState(false);
  const [editingPacking, setEditingPacking] = useState<DispatchRecord | null>(null);
  const [challanModalOpen, setChallanModalOpen] = useState(false);
  const [editingChallan, setEditingChallan] = useState<DispatchRecord | null>(null);
  const [thermalLabels, setThermalLabels] = useState<ThermalLabelPayload[]>([]);
  const [podModalDc, setPodModalDc] = useState<DispatchRecord | null>(null);
  const [podStatusInput, setPodStatusInput] = useState<PodStatus>('DELIVERED');
  const [podDateInput, setPodDateInput] = useState(todayIsoDate());
  const [podReceiverInput, setPodReceiverInput] = useState('');
  const [podSaving, setPodSaving] = useState(false);
  const [creatingInvoiceDcId, setCreatingInvoiceDcId] = useState<string | null>(null);
  const [confirmInvoiceDc, setConfirmInvoiceDc] = useState<DispatchRecord | null>(null);
  const creatingInvoiceLockRef = useRef<Set<string>>(new Set());

  const fyShort = useMemo(() => {
    const clean = (financialYear || '25-26').replace(/^20/, '').replace(/-20/, '-');
    return clean || '25-26';
  }, [financialYear]);

  const orders = useMemo(
    () => salesDocs.filter((d) => d.docType === 'SALES_ORDER'),
    [salesDocs]
  );
  const packings = useMemo(
    () => dispatches.filter((d) => effectiveDispatchType(d) === 'PACKING'),
    [dispatches]
  );
  const challans = useMemo(
    () => dispatches.filter((d) => effectiveDispatchType(d) === 'DELIVERY_CHALLAN'),
    [dispatches]
  );

  const qcPool = useMemo(
    () => (allQcRecords.length > 0 ? allQcRecords : qcRecords),
    [allQcRecords, qcRecords]
  );

  const queueRows = useMemo(
    () =>
      computeDispatchQueueRows({
        salesDocs,
        items,
        prcs: allPrcOrders.length > 0 ? allPrcOrders : prcs,
        qcRecords: qcPool,
        dispatches: allDispatchRecords.length > 0 ? allDispatchRecords : dispatches,
      }),
    [salesDocs, items, allPrcOrders, prcs, qcPool, allDispatchRecords, dispatches]
  );

  const packingMaterials = useMemo(
    () => items.filter((i) => i.itemType === 'PACKING_MATERIAL'),
    [items]
  );
  const fgReadinessRows = useMemo(() => {
    const fg = items.filter((i) => i.itemType === 'FINISH_GOODS' || i.itemType === 'SEMI_FINISH');
    return fg.map((it) => {
      const qc = computeFinalQcPassSummary(it.itemName, qcPool, items);
      const dispAll = allDispatchRecords.length > 0 ? allDispatchRecords : dispatches;
      const dispatchedQty = computeConsumedQtyByItem(it.itemName, dispAll, 'DELIVERY_CHALLAN');
      const qcRemaining = Math.max(0, qc.totalPassedQty - dispatchedQty);
      const unpackedBatches = computeUnpackedPrcBatches(
        it.itemName,
        items,
        allPrcOrders.length > 0 ? allPrcOrders : prcs,
        dispAll
      );
      const unpackedQty = unpackedBatches.reduce((s, b) => s + b.currentStock, 0);
      return {
        item: it,
        qcPassTotal: qc.totalPassedQty,
        qcReportsCount: qc.passedReports.length,
        dispatchedQty,
        qcRemaining,
        unpackedQty,
      };
    });
  }, [items, qcPool, allDispatchRecords, dispatches, allPrcOrders, prcs]);

  const qLower = search.trim().toLowerCase();

  const filteredQueue = useMemo(
    () =>
      queueRows.filter((r) => {
        if (overdueOnly && !((r.dueDays ?? 0) < 0 && r.remainingToDispatch > 0)) return false;
        if (!qLower) return true;
        return (
          safeLower(r.order.docNo).includes(qLower) ||
          safeLower(r.order.customerName).includes(qLower) ||
          safeLower(r.order.refNo).includes(qLower) ||
          safeLower(r.line.itemName).includes(qLower)
        );
      }),
    [queueRows, overdueOnly, qLower]
  );

  const filteredPackings = useMemo(
    () =>
      packings.filter((p) => {
        if (statusFilter !== 'ALL' && p.status !== statusFilter) return false;
        if (!qLower) return true;
        return (
          safeLower(p.dispatchNo).includes(qLower) ||
          safeLower(p.customerName).includes(qLower) ||
          safeLower(p.productName).includes(qLower) ||
          safeLower(p.soNo).includes(qLower)
        );
      }),
    [packings, statusFilter, qLower]
  );

  const filteredChallans = useMemo(
    () =>
      challans.filter((c) => {
        if (statusFilter !== 'ALL') {
          if (statusFilter === 'POD_PENDING') {
            const pod = parseLogisticsMeta(c.boxDetailsText).podStatus;
            if (pod === 'DELIVERED' || c.status === 'CANCELLED') return false;
          } else if (statusFilter === 'POD_DELIVERED') {
            const pod = parseLogisticsMeta(c.boxDetailsText).podStatus;
            if (pod !== 'DELIVERED') return false;
          } else if (c.status !== statusFilter) {
            return false;
          }
        }
        if (!qLower) return true;
        const meta = parseLogisticsMeta(c.boxDetailsText);
        return (
          safeLower(c.dispatchNo).includes(qLower) ||
          safeLower(c.customerName).includes(qLower) ||
          safeLower(c.soNo).includes(qLower) ||
          safeLower(c.poNo).includes(qLower) ||
          safeLower(c.lrNo).includes(qLower) ||
          safeLower(meta.ewayBillNo).includes(qLower) ||
          safeLower(meta.packingNo).includes(qLower)
        );
      }),
    [challans, statusFilter, qLower]
  );

  const filteredReadiness = useMemo(
    () =>
      fgReadinessRows.filter(
        (r) =>
          !qLower ||
          safeLower(r.item.itemName).includes(qLower) ||
          safeLower(r.item.itemCode).includes(qLower)
      ),
    [fgReadinessRows, qLower]
  );

  const kpis = useMemo(() => {
    const openQueueQty = queueRows.reduce((s, r) => s + r.remainingToDispatch, 0);
    const overdueLines = queueRows.filter((r) => (r.dueDays ?? 0) < 0 && r.remainingToDispatch > 0).length;
    const activePackLists = packings.filter((p) => p.status !== 'CANCELLED' && p.status !== 'COMPLETED');
    const pendingPodChallans = challans.filter(
      (c) => c.status !== 'CANCELLED' && parseLogisticsMeta(c.boxDetailsText).podStatus !== 'DELIVERED'
    ).length;
    const unbilledChallans = challans.filter(
      (c) => c.status !== 'CANCELLED' && !findLinkedInvoiceForChallan(c, allFinanceVouchers)
    ).length;
    const lowPackingMaterials = packingMaterials.filter((m) => m.stockQty <= m.minStockQty).length;
    return {
      openQueueQty,
      overdueLines,
      activePackLists: activePackLists.length,
      pendingPodChallans,
      unbilledChallans,
      lowPackingMaterials,
    };
  }, [queueRows, packings, challans, allFinanceVouchers, packingMaterials]);

  const soDispatchBuckets = useMemo(
    () =>
      computePendingSoDispatchBuckets({
        salesDocs: allSalesDocs,
        financeVouchers: allFinanceVouchers,
        prcOrders: allPrcOrders.length > 0 ? allPrcOrders : prcs,
        valveSerials: allValveSerials,
        qcRecords: qcPool,
        qaRecords: qaComplianceRecords,
        dispatchRecords: allDispatchRecords.length > 0 ? allDispatchRecords : dispatches,
      }).filter((b) => {
        if (!qLower) return true;
        return (
          safeLower(b.soNo).includes(qLower) ||
          safeLower(b.customerName).includes(qLower)
        );
      }),
    [allSalesDocs, allFinanceVouchers, allPrcOrders, prcs, allValveSerials, qcPool, qaComplianceRecords, allDispatchRecords, dispatches, qLower]
  );

  const handleShortCloseSo = async (soId: string, soNo: string, dueQty: number) => {
    const so = allSalesDocs.find((d) => d.id === soId);
    if (!so) return;
    const ok = await confirmAction({
      title: `Short-Close Sales Order ${soNo}?`,
      message: `Mark ${soNo} as SHORT CLOSED with Close-Short Qty = ${dueQty}? Remaining pending qty will be closed cleanly.`,
      confirmLabel: 'Yes, Short-Close SO',
      cancelLabel: 'Cancel',
      tone: 'danger',
    });
    if (!ok) return;
    const prevGov = parseSalesGovernanceMeta(so);
    const nextGov = {
      ...prevGov,
      closeShortQty: Math.max(0, dueQty),
      approvalState: 'COMPLETED' as const,
      approvedBy: prevGov.approvedBy || currentMember?.displayName || 'GVPL Approver',
      approvedAt: prevGov.approvedAt || todayIsoDate(),
    };
    const { id: _id, memberUids: _m, createdBy: _c, createdAtMillis: _ca, updatedAtMillis: _ua, ...soRest } = so;
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      so.id,
      {
        ...soRest,
        status: 'SHORT_CLOSED',
        termsAndConditions: mergeSalesGovernanceMeta(so.termsAndConditions || '', nextGov),
      },
      'Short-Close Sales Order',
      so.docNo
    );
    notify(`Sales Order ${so.docNo} marked SHORT CLOSED (Close-Short Qty: ${dueQty}).`, 'success');
  };

  const reconcileDispatchesAndSalesOrders = async (
    nextDispatches: DispatchRecord[],
    reconcileStockItemNames?: string[]
  ) => {
    const soUpdates = evaluateSalesOrderCompletionUpdates(allSalesDocs, nextDispatches);
    const nextSalesDocs = [...allSalesDocs];
    for (const { so, nextStatus } of soUpdates) {
      const { id: soId, ...restSo } = so;
      await saveRecord(
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        soId,
        { ...restSo, status: nextStatus },
        nextStatus === 'COMPLETED' ? 'Auto-Complete Sales Order' : 'Reopen Sales Order',
        so.docNo
      );
      const idx = nextSalesDocs.findIndex((s) => s.id === soId);
      if (idx >= 0) nextSalesDocs[idx] = { ...nextSalesDocs[idx], status: nextStatus };
    }
    await syncItemOperationalCounters({
      dispatchRecords: nextDispatches,
      salesDocs: nextSalesDocs,
      reconcileStockItemNames,
    });
  };

  const handleSavePacking = async (
    payload: Omit<DispatchRecord, 'id' | 'memberUids' | 'createdBy'>,
    existingId: string | null
  ) => {
    const prevPacking = existingId
      ? allDispatchRecords.find((d) => d.id === existingId) || dispatches.find((d) => d.id === existingId) || null
      : null;
    const validation = validateDispatchSave({
      dsp: { id: existingId || '', ...payload },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords: qcPool,
      financeVouchers: allFinanceVouchers,
      previousDispatch: prevPacking,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      const msg = validation.errors.join(' ');
      notify(msg, 'error');
      throw new Error(msg);
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.DISPATCHES,
      existingId,
      payload,
      'Packing & Dispatch',
      payload.dispatchNo
    );
    notify(`Saved Packing ${payload.dispatchNo}`, 'success');
  };

  const handleDeletePacking = async (p: DispatchRecord) => {
    const validation = validateDispatchDelete({
      dsp: p,
      existingDispatches: allDispatchRecords,
      financeVouchers: allFinanceVouchers,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    await deleteRecord(FIRESTORE_COLLECTIONS.DISPATCHES, p.id, 'Packing & Dispatch', p.dispatchNo);
  };

  const handleSaveChallan = async (
    payload: Omit<DispatchRecord, 'id' | 'memberUids' | 'createdBy'>,
    existingId: string | null,
    syncStockAndOrder: boolean
  ) => {
    const prevChallan = existingId
      ? allDispatchRecords.find((d) => d.id === existingId) || dispatches.find((d) => d.id === existingId) || null
      : null;

    const validation = validateDispatchSave({
      dsp: { id: existingId || '', ...payload },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords: qcPool,
      financeVouchers: allFinanceVouchers,
      previousDispatch: prevChallan,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      const msg = validation.errors.join(' ');
      notify(msg, 'error');
      throw new Error(msg);
    }

    const savedId = await saveRecord(
      FIRESTORE_COLLECTIONS.DISPATCHES,
      existingId,
      payload,
      'Packing & Dispatch',
      payload.dispatchNo
    );

    const nextDispatches = existingId
      ? allDispatchRecords.map((d) => (d.id === existingId ? { ...d, ...payload } : d))
      : [{ id: savedId || `tmp_${payload.dispatchNo}`, ...payload } as DispatchRecord, ...allDispatchRecords];

    if (syncStockAndOrder || Boolean(existingId) || String(payload.status || '').toUpperCase() === 'CANCELLED') {
      const affectedItems = Array.from(
        new Set(
          [
            ...(prevChallan ? parseSalesLines(prevChallan.itemsJson).map((l) => l.itemName) : []),
            prevChallan?.productName || '',
            ...parseSalesLines(payload.itemsJson).map((l) => l.itemName),
            payload.productName || '',
          ]
            .map((s) => s.trim())
            .filter(Boolean)
        )
      );
      await reconcileDispatchesAndSalesOrders(nextDispatches, affectedItems);
    }
    notify(`Saved Delivery Challan ${payload.dispatchNo}`, 'success');
  };

  const handleDeleteChallan = async (c: DispatchRecord) => {
    const validation = validateDispatchDelete({
      dsp: c,
      existingDispatches: allDispatchRecords,
      financeVouchers: allFinanceVouchers,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    await deleteRecord(
      FIRESTORE_COLLECTIONS.DISPATCHES,
      c.id,
      'Packing & Dispatch',
      c.dispatchNo,
      {
        onCommit: async () => {
          const affectedItems = Array.from(
            new Set(
              [...parseSalesLines(c.itemsJson).map((l) => l.itemName), c.productName || '']
                .map((s) => s.trim())
                .filter(Boolean)
            )
          );
          const nextDispatches = allDispatchRecords.filter((d) => d.id !== c.id);
          await reconcileDispatchesAndSalesOrders(nextDispatches, affectedItems);
          notify(`Deleted ${c.dispatchNo} and restored FG stock.`, 'success');
        },
      }
    );
  };

  const handleOpenPackFromQueue = (row: DispatchQueueRow) => {
    const prefill = buildPackingPrefillFromQueueRow(
      row,
      items,
      allPrcOrders.length > 0 ? allPrcOrders : prcs,
      allDispatchRecords.length > 0 ? allDispatchRecords : dispatches,
      bomDefinitions
    );
    setEditingPacking({
      id: '',
      memberUids: [],
      createdBy: '',
      recordType: 'PACKING',
      dispatchNo: nextDispatchDocNo('PP', fyShort, allDispatchRecords),
      dispatchDate: prefill.dispatchDate || todayIsoDate(),
      targetDate: prefill.targetDate || todayIsoDate(),
      soNo: prefill.soNo || row.order.docNo,
      prcNo: '',
      customerName: prefill.customerName || row.order.customerName,
      customerGstin: prefill.customerGstin || row.order.customerGstin || '',
      poNo: prefill.poNo || row.order.refNo || '',
      poDate: prefill.poDate || row.order.refDate || '',
      invoiceNo: '',
      productName: prefill.productName || row.line.itemName,
      packingStandard: prefill.packingStandard || 'Export Wooden Box',
      packingMaterial: prefill.packingMaterial || '18*11*12 inch Box',
      qtyPerBox: prefill.qtyPerBox || 10,
      boxCount: prefill.boxCount || 1,
      totalQty: prefill.totalQty || row.remainingToPack,
      netWeightKg: prefill.netWeightKg || 0,
      grossWeightKg: prefill.grossWeightKg || 0,
      transportName: '',
      vehicleNo: '',
      lrNo: '',
      boxDetailsText: '',
      batchDetailsJson: prefill.batchDetailsJson || '',
      status: 'PACKING',
      remark: prefill.remark || `Against SO ${row.order.docNo}`,
    });
    setPackingModalOpen(true);
  };

  const handleCreateChallanFromQueueRow = (row: DispatchQueueRow) => {
    const dispAll = allDispatchRecords.length > 0 ? allDispatchRecords : dispatches;
    const prcAll = allPrcOrders.length > 0 ? allPrcOrders : prcs;
    const soPlan = buildChallanPrefillFromSoRemaining({
      so: row.order,
      dispatches: dispAll,
      items,
      prcs: prcAll,
      bomDefinitions,
    });
    if (soPlan.lines.length === 0) {
      notify(`All items on ${row.order.docNo} are already dispatched.`, 'error');
      return;
    }
    const cust = parties.find((p) => safeLower(p.companyName) === safeLower(row.order.customerName));
    setEditingChallan({
      id: '',
      memberUids: [],
      createdBy: '',
      recordType: 'DELIVERY_CHALLAN',
      dispatchNo: nextDispatchDocNo('DC', fyShort, dispAll),
      dispatchDate: todayIsoDate(),
      targetDate: row.effectiveDeliveryDate || todayIsoDate(),
      soNo: row.order.docNo,
      prcNo: soPlan.batches[0]?.batchNo || '',
      customerName: row.order.customerName,
      customerGstin: cust?.gstin || row.order.customerGstin || '',
      poNo: row.order.refNo || '',
      poDate: row.order.refDate || '',
      shipTo: cust ? [cust.address, cust.city].filter(Boolean).join(', ') : '',
      invoiceNo: '',
      productName: soPlan.lines[0]?.itemName || row.line.itemName,
      packingStandard: soPlan.packingStandard,
      packingMaterial: soPlan.packingMaterial,
      qtyPerBox: soPlan.qtyPerBox,
      boxCount: soPlan.boxCount || 1,
      totalQty: soPlan.remainingTotalQty,
      netWeightKg: soPlan.netWeightKg || 0,
      grossWeightKg: soPlan.grossWeightKg || 0,
      transportName: '',
      vehicleNo: '',
      lrNo: '',
      boxDetailsText: '',
      itemsJson: JSON.stringify(soPlan.lines),
      batchDetailsJson: JSON.stringify(soPlan.batches),
      status: 'READY',
      remark: `Remaining dispatch from ${row.order.docNo}`,
    });
    setChallanModalOpen(true);
  };

  const handleCreateChallanFromPacking = (pk: DispatchRecord) => {
    const dispAll = allDispatchRecords.length > 0 ? allDispatchRecords : dispatches;
    const prcAll = allPrcOrders.length > 0 ? allPrcOrders : prcs;
    const { prefill, consumption } = buildChallanPrefillFromPacking({
      packing: pk,
      allDispatches: dispAll,
      allSalesDocs,
      items,
      prcs: prcAll,
    });
    if (consumption.remainingQty <= 0) {
      notify(
        `Packing Slip ${pk.dispatchNo} is already fully dispatched across ${consumption.linkedChallanNos.join(', ') || 'existing challans'}.`,
        'error'
      );
      return;
    }
    const cleanCustomer =
      pk.customerName === 'SELF STOCK' || pk.customerName === 'FG Store Stock'
        ? prefill.customerName || ''
        : pk.customerName;
    const matchedCust = parties.find((c) => safeLower(c.companyName) === safeLower(cleanCustomer));
    setEditingChallan({
      id: '',
      memberUids: [],
      createdBy: '',
      recordType: 'DELIVERY_CHALLAN',
      dispatchNo: nextDispatchDocNo('DC', fyShort, dispAll),
      dispatchDate: prefill.dispatchDate || todayIsoDate(),
      targetDate: prefill.targetDate || todayIsoDate(),
      soNo: prefill.soNo || '',
      prcNo: prefill.prcNo || pk.prcNo || '',
      customerName: cleanCustomer === 'SELF STOCK' || cleanCustomer === 'FG Store Stock' ? '' : cleanCustomer,
      customerGstin: matchedCust?.gstin || prefill.customerGstin || '',
      poNo: prefill.poNo || '',
      poDate: prefill.poDate || '',
      shipTo: matchedCust ? [matchedCust.address, matchedCust.city].filter(Boolean).join(', ') : prefill.shipTo || '',
      invoiceNo: '',
      productName: prefill.productName || pk.productName || '',
      packingMaterial: prefill.packingMaterial || pk.packingMaterial || '',
      packingStandard: prefill.packingStandard || pk.packingStandard || '',
      qtyPerBox: prefill.qtyPerBox || pk.qtyPerBox || 0,
      boxCount: prefill.boxCount || 1,
      totalQty: prefill.totalQty || consumption.remainingQty,
      netWeightKg: prefill.netWeightKg || 0,
      grossWeightKg: prefill.grossWeightKg || 0,
      transportName: '',
      vehicleNo: '',
      lrNo: '',
      boxDetailsText: prefill.boxDetailsText || '',
      itemsJson: prefill.itemsJson || '',
      batchDetailsJson: prefill.batchDetailsJson || '',
      status: 'READY',
      remark: prefill.remark || `From Packing ${pk.dispatchNo}`,
    });
    setChallanModalOpen(true);
  };

  const handleOpenPodModal = (dc: DispatchRecord) => {
    const meta = parseLogisticsMeta(dc.boxDetailsText);
    setPodModalDc(dc);
    setPodStatusInput(meta.podStatus === 'PENDING' ? 'DELIVERED' : meta.podStatus);
    setPodDateInput(meta.podDate || todayIsoDate());
    setPodReceiverInput(meta.receivedBy || '');
  };

  const handleSavePod = async () => {
    if (!podModalDc || podSaving) return;
    const prevMeta = parseLogisticsMeta(podModalDc.boxDetailsText);
    const nextMeta = {
      ...prevMeta,
      podStatus: podStatusInput,
      podDate: podDateInput.trim(),
      receivedBy: podReceiverInput.trim(),
    };
    const metaErrors = validateDispatchLogisticsMeta(nextMeta, podModalDc.dispatchDate);
    if (metaErrors.length > 0) {
      notify(metaErrors.join(' '), 'error');
      return;
    }
    const nextBoxText = serializeBoxDetailsWithLogistics(
      stripLogisticsMeta(podModalDc.boxDetailsText),
      nextMeta
    );
    const nextStatus: DispatchRecord['status'] =
      podStatusInput === 'DELIVERED' ? 'COMPLETED' : podModalDc.status;
    const {
      id: dcId,
      memberUids: _m,
      createdBy: _c,
      ...dcRest
    } = podModalDc;
    const validation = validateDispatchSave({
      dsp: { ...podModalDc, boxDetailsText: nextBoxText, status: nextStatus },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords: qcPool,
      financeVouchers: allFinanceVouchers,
      previousDispatch: podModalDc,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    setPodSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.DISPATCHES,
        dcId,
        { ...dcRest, boxDetailsText: nextBoxText, status: nextStatus },
        'Packing & Dispatch POD',
        podModalDc.dispatchNo
      );
      notify(`Updated POD (${podStatusInput}) for ${podModalDc.dispatchNo}`, 'success');
      setPodModalDc(null);
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to update POD.', 'error');
    } finally {
      setPodSaving(false);
    }
  };

  const handleCreateInvoiceFromDc = async (dc: DispatchRecord) => {
    if (!canWriteAccounts && !isAdmin) {
      notify('Permission denied: Accounts & Billing write access required to generate Tax Invoice.', 'error');
      return;
    }
    const lockKey = (dc.id || dc.dispatchNo || '').trim().toLowerCase();
    if (!lockKey || creatingInvoiceLockRef.current.has(lockKey) || creatingInvoiceDcId) {
      return;
    }
    if ((dc.invoiceNo || '').trim()) {
      notify(`Invoice ${dc.invoiceNo} is already linked to ${dc.dispatchNo}.`, 'info');
      return;
    }
    creatingInvoiceLockRef.current.add(lockKey);
    setCreatingInvoiceDcId(dc.id || dc.dispatchNo);
    try {
      const party = parties.find((p) => safeLower(p.companyName) === safeLower(dc.customerName));
      const compState = (companyInfo?.gstin || '24').slice(0, 2);
      const custGstin = dc.customerGstin || party?.gstin || '';
      const isInter = custGstin.length >= 2 && custGstin.slice(0, 2) !== compState;
      const itemRec = items.find((i) => safeLower(i.itemName) === safeLower(dc.productName || ''));
      const hsnCodeVal = itemRec?.hsnCode || '84818030';
      const hsnRec = configMasters.find(
        (c) => c.masterType === 'HSN' && c.code.toUpperCase() === hsnCodeVal.toUpperCase()
      );
      const hsnGst = hsnRec
        ? (() => {
            const a = Number(hsnRec.numericA || 0);
            const b = Number(hsnRec.numericB || 0);
            const c = Number(hsnRec.numericC || 0);
            const inv = c > a && Math.abs(a + b - c) < 0.01;
            return inv ? c : a;
          })()
        : 0;
      const effectiveGst =
        Number(itemRec?.gstPercent || 0) > 0 ? Number(itemRec!.gstPercent) : hsnGst > 0 ? hsnGst : 18;
      const today = todayIsoDate();
      const dueIso = normalizeIsoDate(addDaysDmy(today, Math.max(7, Number(party?.creditDays || 30))));
      const plan = buildInvoiceFromDispatchPlan({
        dc: { ...dc, customerGstin: custGstin },
        salesDocs: allSalesDocs,
        existingVouchers: allFinanceVouchers,
        todayIso: today,
        dueDateIso: dueIso,
        gstType: isInter ? 'IGST' : 'CGST_SGST',
        defaultGstPercent: effectiveGst,
      });
      if (!plan.isValid || !plan.voucher) {
        notify(plan.hardErrors[0] || `Cannot create invoice from ${dc.dispatchNo}.`, 'error');
        return;
      }
      const partyTax = resolvePartyTaxDefaults(party);
      const tdsAmt = partyTax.tdsApplicable ? round2((plan.voucher.subTotal * partyTax.tdsPercent) / 100) : 0;
      const totals = computeVoucherTotals({
        subTotal: plan.voucher.subTotal,
        freightAmount: plan.voucher.freightAmount,
        packingAmount: plan.voucher.packingAmount,
        gstType: plan.voucher.gstType,
        gstPercent: effectiveGst,
        tcsPercent: partyTax.tcsApplicable ? partyTax.tcsPercent : 0,
        tdsAmount: tdsAmt,
        applyRoundOff: true,
      });
      const finalVoucher = {
        ...plan.voucher,
        cgstAmount: totals.cgstAmount,
        sgstAmount: totals.sgstAmount,
        igstAmount: totals.igstAmount,
        tcsAmount: totals.tcsAmount,
        tdsAmount: totals.tdsAmount,
        roundOffAmount: totals.roundOffAmount,
        netAmount: totals.netAmount,
        balanceAmount: totals.netAmount,
      };
      const savedId = await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        null,
        finalVoucher,
        'Accounts & Billing',
        finalVoucher.voucherNo
      );
      if (savedId) {
        if (dc.id && (isAdmin || canModify)) {
          const { id: _id, memberUids: _m, createdBy: _c, ...dcRest } = dc;
          await saveRecord(
            FIRESTORE_COLLECTIONS.DISPATCHES,
            dc.id,
            { ...dcRest, invoiceNo: finalVoucher.voucherNo },
            'Packing & Dispatch',
            dc.dispatchNo
          ).catch(() => {});
        }
        notify(`Generated Tax Invoice ${finalVoucher.voucherNo} from ${dc.dispatchNo}.`, 'success');
      }
    } finally {
      creatingInvoiceLockRef.current.delete(lockKey);
      setCreatingInvoiceDcId(null);
      setConfirmInvoiceDc(null);
    }
  };

  const handleExportCsv = () => {
    if (activeTab === 'QUEUE') {
      exportRowsToCsv(
        'GVPL_Dispatch_Queue',
        ['SO No', 'Customer', 'Item', 'Ordered', 'FG Stock', 'QC Pass Rem', 'Packed', 'Dispatched', 'Rem Dispatch', 'Delivery Date', 'Due Days'],
        filteredQueue.map((r) => [
          r.order.docNo,
          r.order.customerName,
          r.line.itemName,
          r.orderedQty,
          r.fgStockQty,
          r.qcPassRemaining,
          r.packedQtyForSo,
          r.dispatchedQtyForSo,
          r.remainingToDispatch,
          r.effectiveDeliveryDate,
          r.dueDays ?? '',
        ])
      );
    } else if (activeTab === 'PACKING') {
      exportRowsToCsv(
        'GVPL_Packing_Lists',
        ['Packing No', 'Date', 'SO No', 'Customer', 'Product', 'Qty/Box', 'Boxes', 'Total Qty', 'Dispatched', 'Remaining', 'Status'],
        filteredPackings.map((p) => {
          const cons = computePackingSlipConsumption(p, allDispatchRecords);
          return [
            p.dispatchNo,
            p.dispatchDate,
            p.soNo,
            p.customerName,
            p.productName || '',
            p.qtyPerBox || 0,
            p.boxCount,
            p.totalQty,
            cons.dispatchedQty,
            cons.remainingQty,
            p.status,
          ];
        })
      );
    } else if (activeTab === 'CHALLAN') {
      exportRowsToCsv(
        'GVPL_Delivery_Challans_POD',
        ['DC No', 'Date', 'SO No', 'Customer', 'Transport', 'Vehicle', 'LR No', 'E-Way Bill', 'Qty', 'POD Status', 'POD Date', 'Receiver', 'Invoice Ref', 'Status'],
        filteredChallans.map((c) => {
          const meta = parseLogisticsMeta(c.boxDetailsText);
          const inv = findLinkedInvoiceForChallan(c, allFinanceVouchers);
          return [
            c.dispatchNo,
            c.dispatchDate,
            c.soNo,
            c.customerName,
            c.transportName,
            c.vehicleNo,
            c.lrNo,
            meta.ewayBillNo,
            c.totalQty,
            meta.podStatus,
            meta.podDate,
            meta.receivedBy,
            inv?.voucherNo || c.invoiceNo || '',
            c.status,
          ];
        })
      );
    } else {
      exportRowsToCsv(
        'GVPL_Dispatch_Readiness',
        ['Item Code', 'Item Name', 'FG Stock', 'Final QC Pass Total', 'QC Balance', 'Unpacked Batch Qty'],
        filteredReadiness.map((r) => [
          r.item.itemCode,
          r.item.itemName,
          r.item.stockQty,
          r.qcPassTotal,
          r.qcRemaining,
          r.unpackedQty,
        ])
      );
    }
    notify('Exported CSV register', 'success');
  };

  const tabs: { key: PackingDispatchSection; label: string; count: number; icon: React.ReactNode }[] = [
    { key: 'QUEUE', label: 'Dispatch Queue', count: queueRows.length, icon: <ClipboardCheck className="w-3.5 h-3.5" /> },
    { key: 'PACKING', label: 'Packing Lists', count: packings.length, icon: <Box className="w-3.5 h-3.5" /> },
    { key: 'CHALLAN', label: 'Delivery Challans & POD', count: challans.length, icon: <Truck className="w-3.5 h-3.5" /> },
    { key: 'READINESS', label: 'QC & Packing Stock', count: fgReadinessRows.length, icon: <ShieldCheck className="w-3.5 h-3.5" /> },
  ];

  return (
    <div className="space-y-4">
      <ErrorBoundary moduleName="Packing & Dispatch" onResetToDashboard={() => setPackingDispatchSubSection('QUEUE')} compact>
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Package className="w-5 h-5 text-[var(--gvpl-accent)]" />
              Packing &amp; Dispatch Control
            </h1>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              SO Dispatch Queue &rarr; Final QC &amp; FG Batch Packing &rarr; Delivery Challan, E-Way Bill &amp; POD &rarr; Sales Invoice
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => {
                setSalesSubSection('ORDER');
                setDestination('SALES');
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              Sales Orders
            </button>
            <button
              type="button"
              onClick={handleExportCsv}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <Download className="w-3.5 h-3.5" /> CSV
            </button>
            {canWrite && (
              <>
                <button
                  type="button"
                  onClick={() => {
                    setEditingPacking(null);
                    setPackingModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-emerald-600/40 bg-emerald-600/10 text-emerald-700 dark:text-emerald-300 hover:bg-emerald-600/20"
                >
                  <Plus className="w-3.5 h-3.5" /> New Packing
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setEditingChallan(null);
                    setChallanModalOpen(true);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
                >
                  <Plus className="w-3.5 h-3.5" /> New Delivery Challan
                </button>
              </>
            )}
          </div>
        </div>

        {/* KPI Strip */}
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2.5">
          <KpiCard title="Open Dispatch Qty" value={kpis.openQueueQty.toFixed(0)} subtitle="Pending SO valves" icon={<ClipboardCheck className="w-4 h-4" />} />
          <KpiCard title="Overdue Lines" value={String(kpis.overdueLines)} subtitle="Past delivery date" icon={<AlertTriangle className="w-4 h-4" />} />
          <KpiCard title="Active Packing Lists" value={String(kpis.activePackLists)} subtitle="Open / packed" icon={<Box className="w-4 h-4" />} />
          <KpiCard title="Pending POD" value={String(kpis.pendingPodChallans)} subtitle="Awaiting delivery ack" icon={<Truck className="w-4 h-4" />} />
          <KpiCard title="Unbilled Challans" value={String(kpis.unbilledChallans)} subtitle="Ready for Tax Inv" icon={<ReceiptText className="w-4 h-4" />} />
          <KpiCard title="Low Packing Stock" value={String(kpis.lowPackingMaterials)} subtitle="Boxes / crates alert" icon={<Package className="w-4 h-4" />} />
        </div>

        {/* Sub-Tabs */}
        <div className="flex flex-wrap gap-1.5 border-b border-[var(--gvpl-border)] pb-2">
          {tabs.map((t) => {
            const active = activeTab === t.key;
            return (
              <button
                key={t.key}
                type="button"
                onClick={() => {
                  setPackingDispatchSubSection(t.key);
                  setStatusFilter('ALL');
                }}
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                  active
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                {t.icon}
                <span>{t.label}</span>
                <span className={`px-1.5 py-0.2 rounded-full text-[10px] font-mono ${active ? 'bg-white/20 text-white' : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-meta)]'}`}>
                  {t.count}
                </span>
              </button>
            );
          })}
        </div>

        {/* Search & Filter Bar */}
        <div className="flex flex-wrap items-center justify-between gap-2.5">
          <div className="relative flex-1 min-w-[220px] max-w-md">
            <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search SO, DC, Packing No, LR, E-Way Bill, Customer, Product..."
              className="w-full h-9 pl-8 pr-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
            />
          </div>

          {activeTab === 'QUEUE' && (
            <label className="inline-flex items-center gap-2 px-3 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold cursor-pointer">
              <input
                type="checkbox"
                checked={overdueOnly}
                onChange={(e) => setOverdueOnly(e.target.checked)}
              />
              Overdue SO Lines Only
            </label>
          )}

          {activeTab === 'PACKING' && (
            <div className="flex flex-wrap gap-1.5">
              {['ALL', 'PACKING', 'PACKED', 'COMPLETED', 'CANCELLED'].map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setStatusFilter(st)}
                  className={`px-2.5 py-1 rounded-md text-[11px] font-semibold border ${
                    statusFilter === st
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {st}
                </button>
              ))}
            </div>
          )}

          {activeTab === 'CHALLAN' && (
            <div className="flex flex-wrap gap-1.5">
              {[
                { key: 'ALL', label: 'All' },
                { key: 'READY', label: 'Ready' },
                { key: 'DISPATCHED', label: 'Dispatched' },
                { key: 'POD_PENDING', label: 'POD Pending' },
                { key: 'POD_DELIVERED', label: 'POD Delivered' },
                { key: 'COMPLETED', label: 'Completed' },
                { key: 'CANCELLED', label: 'Cancelled' },
              ].map((st) => (
                <button
                  key={st.key}
                  type="button"
                  onClick={() => setStatusFilter(st.key)}
                  className={`px-2.5 py-1 rounded-md text-[11px] font-semibold border ${
                    statusFilter === st.key
                      ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                      : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
                  }`}
                >
                  {st.label}
                </button>
              ))}
            </div>
          )}
        </div>

        {/* TAB 1: DISPATCH QUEUE + 5-BUCKET PENDING SO DISPATCH DASHBOARD */}
        {activeTab === 'QUEUE' && (
          <div className="space-y-4">
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
              <div className="px-3.5 py-2.5 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="text-xs font-bold text-[var(--gvpl-text)]">
                    5-Bucket Pending SO Dispatch &amp; Dossier Readiness ({soDispatchBuckets.length} Orders)
                  </div>
                  <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                    Ordered | Invoiced | In-Process | Close-Short | Due = Ordered - Invoiced - Close-Short
                  </div>
                </div>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead className="bg-[var(--gvpl-bg)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                    <tr>
                      <th className="px-3 py-2 text-left">SO No. / Customer</th>
                      <th className="px-3 py-2 text-right">Ordered</th>
                      <th className="px-3 py-2 text-right">Invoiced</th>
                      <th className="px-3 py-2 text-right">In-Process</th>
                      <th className="px-3 py-2 text-right">Close-Short</th>
                      <th className="px-3 py-2 text-right">Due</th>
                      <th className="px-3 py-2 text-right">FG Serials</th>
                      <th className="px-3 py-2 text-left">Pre-Dispatch Dossier</th>
                      <th className="px-3 py-2 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[var(--gvpl-border)]">
                    {soDispatchBuckets.length === 0 ? (
                      <tr>
                        <td colSpan={9} className="px-4 py-6 text-center text-[var(--gvpl-text-meta)]">
                          No active Sales Orders match filter.
                        </td>
                      </tr>
                    ) : (
                      soDispatchBuckets.slice(0, 20).map((b) => (
                        <tr key={b.soId || b.soNo} className="hover:bg-[var(--gvpl-header)]/40">
                          <td className="px-3 py-2">
                            <div className="flex items-center gap-1.5">
                              <span className="font-mono font-bold text-[var(--gvpl-accent)]">{b.soNo}</span>
                              {b.isIbrOrder && (
                                <span className="px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-700 dark:text-amber-300 text-[10px] font-bold">
                                  IBR
                                </span>
                              )}
                            </div>
                            <div className="text-[11px] font-medium text-[var(--gvpl-text)]">{b.customerName}</div>
                            <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">Deliv: {b.deliveryDate || '-'}</div>
                          </td>
                          <td className="px-3 py-2 text-right font-mono font-bold">{b.orderQty}</td>
                          <td className="px-3 py-2 text-right font-mono text-emerald-600">{b.invoicedQty}</td>
                          <td className="px-3 py-2 text-right font-mono text-blue-600">{b.inProcessQty}</td>
                          <td className="px-3 py-2 text-right font-mono text-[var(--gvpl-text-meta)]">{b.closeShortQty}</td>
                          <td className="px-3 py-2 text-right font-mono font-bold text-amber-600">{b.dueQty}</td>
                          <td className="px-3 py-2 text-right font-mono font-bold">{b.fgAvailableSerialCount}</td>
                          <td className="px-3 py-2">
                            {b.dossierReady ? (
                              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 text-[10px] font-bold">
                                <CheckCircle2 className="w-3 h-3" /> Dossier Ready
                              </span>
                            ) : (
                              <div className="flex flex-wrap gap-1">
                                {b.dossierMissing.map((miss) => (
                                  <span
                                    key={miss}
                                    className="px-1.5 py-0.5 rounded bg-rose-500/15 text-rose-700 dark:text-rose-300 text-[10px] font-semibold"
                                  >
                                    Missing: {miss}
                                  </span>
                                ))}
                              </div>
                            )}
                          </td>
                          <td className="px-3 py-2 text-right">
                            {(canModify || isAdmin) && b.dueQty > 0 && b.closeShortQty === 0 && (
                              <button
                                type="button"
                                onClick={() => void handleShortCloseSo(b.soId, b.soNo, b.dueQty)}
                                className="px-2 py-1 rounded border border-rose-500/40 text-rose-600 dark:text-rose-300 text-[11px] font-semibold hover:bg-rose-500/10"
                              >
                                Short-Close SO
                              </button>
                            )}
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
              <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">SO No. &amp; Due</th>
                  <th className="px-3 py-2.5 text-left">Customer</th>
                  <th className="px-3 py-2.5 text-left">Finish Goods</th>
                  <th className="px-3 py-2.5 text-right">Ordered</th>
                  <th className="px-3 py-2.5 text-right">FG Stock</th>
                  <th className="px-3 py-2.5 text-right">QC Pass Rem</th>
                  <th className="px-3 py-2.5 text-right">Packed</th>
                  <th className="px-3 py-2.5 text-right">Dispatched</th>
                  <th className="px-3 py-2.5 text-right">Rem. Dispatch</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredQueue.length === 0 ? (
                  <tr>
                    <td colSpan={10} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                      No pending Sales Order dispatch lines found.
                    </td>
                  </tr>
                ) : (
                  filteredQueue.map((r) => (
                    <tr key={`${r.order.id}-${r.lineIndex}`} className="hover:bg-[var(--gvpl-header)]/50">
                      <td className="px-3 py-2.5">
                        <div className="font-mono font-bold text-[var(--gvpl-accent)]">{r.order.docNo}</div>
                        {r.dueStatus === 'OVERDUE' && (
                          <span className="inline-block mt-0.5 px-1.5 py-0.5 rounded text-[10px] font-bold bg-rose-500/15 text-rose-700 dark:text-rose-300">
                            OVERDUE {Math.abs(r.dueDays || 0)}d
                          </span>
                        )}
                        {r.dueStatus === 'DUE_TODAY' && (
                          <span className="inline-block mt-0.5 px-1.5 py-0.5 rounded text-[10px] font-bold bg-amber-500/15 text-amber-700 dark:text-amber-300">
                            DUE TODAY
                          </span>
                        )}
                        {r.dueStatus === 'UPCOMING' && r.dueDays !== null && (
                          <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">Due in {r.dueDays}d</div>
                        )}
                      </td>
                      <td className="px-3 py-2.5">
                        <div className="font-semibold">{r.order.customerName}</div>
                        {r.order.refNo && <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">PO: {r.order.refNo}</div>}
                      </td>
                      <td className="px-3 py-2.5 font-medium">
                        <div>{r.line.itemName}</div>
                        <div className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">
                          Unpacked Batch: {r.unpackedBatchStock.toFixed(1)} | Rem Pack: {r.remainingToPack.toFixed(1)}
                        </div>
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono font-bold">{r.orderedQty.toFixed(1)}</td>
                      <td className={`px-3 py-2.5 text-right font-mono ${r.fgStockQty > 0 ? 'text-emerald-600 font-semibold' : 'text-rose-600'}`}>
                        {r.fgStockQty.toFixed(1)}
                      </td>
                      <td className={`px-3 py-2.5 text-right font-mono ${r.qcPassRemaining > 0 ? 'text-emerald-600 font-semibold' : 'text-rose-600'}`}>
                        {r.qcPassRemaining.toFixed(1)}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono">{r.packedQtyForSo.toFixed(1)}</td>
                      <td className="px-3 py-2.5 text-right font-mono text-sky-600">{r.dispatchedQtyForSo.toFixed(1)}</td>
                      <td className="px-3 py-2.5 text-right font-mono font-bold text-amber-600">{r.remainingToDispatch.toFixed(1)}</td>
                      <td className="px-3 py-2.5 text-right">
                        {canWrite && (
                          <div className="inline-flex items-center gap-1">
                            <button
                              type="button"
                              disabled={!r.canPackNow}
                              onClick={() => handleOpenPackFromQueue(r)}
                              title={r.canPackNow ? 'Pack remaining SO qty' : 'Requires Final QC PASS & unpacked PRC/FG stock'}
                              className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-amber-50 text-amber-800 hover:bg-amber-100 disabled:opacity-45 dark:bg-amber-950/60 dark:text-amber-300"
                            >
                              <Box className="w-3 h-3" /> Pack Rem
                            </button>
                            <button
                              type="button"
                              disabled={!r.canDispatchNow}
                              onClick={() => handleCreateChallanFromQueueRow(r)}
                              title={r.canDispatchNow ? 'Create Delivery Challan for remaining SO qty' : 'Requires FG Stock & Final QC PASS'}
                              className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 disabled:opacity-45 dark:bg-emerald-950/60 dark:text-emerald-300"
                            >
                              <Truck className="w-3 h-3" /> Dispatch
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
            </div>
          </div>
        )}

        {/* TAB 2: PACKING LISTS */}
        {activeTab === 'PACKING' && (
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">Packing No.</th>
                  <th className="px-3 py-2.5 text-left">Date</th>
                  <th className="px-3 py-2.5 text-left">Customer &amp; SO</th>
                  <th className="px-3 py-2.5 text-left">Finish Goods</th>
                  <th className="px-3 py-2.5 text-right">Boxes × Qty/Box</th>
                  <th className="px-3 py-2.5 text-right">Packed / Dispatched / Rem</th>
                  <th className="px-3 py-2.5 text-center">Status</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredPackings.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                      No Packing Lists match this filter.
                    </td>
                  </tr>
                ) : (
                  filteredPackings.map((p) => {
                    const cust = parties.find((pt) => safeLower(pt.companyName) === safeLower(p.customerName)) || null;
                    const cons = computePackingSlipConsumption(
                      p,
                      allDispatchRecords.length > 0 ? allDispatchRecords : dispatches
                    );
                    const fullyDispatched = cons.remainingQty <= 0;
                    const pkClosed = isClosedDispatchStatus('PACKING', p.status);
                    return (
                      <tr key={p.id} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5 font-mono font-bold text-[var(--gvpl-accent)]">{p.dispatchNo}</td>
                        <td className="px-3 py-2.5 font-mono">{p.dispatchDate}</td>
                        <td className="px-3 py-2.5">
                          <div className="font-semibold">{p.customerName}</div>
                          {p.soNo && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">SO: {p.soNo}</div>}
                        </td>
                        <td className="px-3 py-2.5 font-medium">
                          <div>{p.productName || p.packingMaterial || '-'}</div>
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">{p.packingStandard || '-'}</div>
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono">
                          {p.boxCount} × {p.qtyPerBox || '-'}
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono">
                          <div className="font-bold">{cons.packedQty.toFixed(1)}</div>
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                            Disp: {cons.dispatchedQty.toFixed(1)} | Rem:{' '}
                            <span className={fullyDispatched ? 'text-emerald-600 font-bold' : 'text-amber-600 font-bold'}>
                              {cons.remainingQty.toFixed(1)}
                            </span>
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-center">
                          <div className="inline-flex flex-wrap items-center justify-center gap-1">
                            <StatusBadge label={p.status} />
                            {fullyDispatched && p.status !== 'CANCELLED' && (
                              <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30">
                                FULLY DISPATCHED
                              </span>
                            )}
                            {pkClosed && (
                              <span className={`px-1.5 py-0.5 rounded text-[10px] font-bold border ${isAdmin ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30' : 'bg-slate-500/15 text-slate-600 dark:text-slate-300 border-slate-500/30'}`}>
                                {isAdmin ? 'ADMIN OVERRIDE' : 'LOCKED'}
                              </span>
                            )}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-right">
                          <div className="inline-flex justify-end">
                            <AdaptiveRowActions
                              align="right"
                              actions={[
                                {
                                  id: 'create-dc',
                                  label: fullyDispatched ? 'Packing slip is fully dispatched' : 'Create Delivery Challan for remaining qty',
                                  shortLabel: fullyDispatched ? 'Dispatched' : 'Create DC',
                                  icon: <Truck className="w-3 h-3" />,
                                  disabled: fullyDispatched,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 disabled:opacity-40 dark:bg-emerald-950/60 dark:text-emerald-300',
                                  hidden: !(canWrite && p.status !== 'CANCELLED'),
                                  onClick: () => handleCreateChallanFromPacking(p),
                                },
                                {
                                  id: 'print-pk',
                                  label: 'Print Official Packing List PDF',
                                  icon: <Printer className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]',
                                  onClick: () => {
                                    if (!openOfficialPackingListPrint(p, companyInfo, cust)) {
                                      notify('Print popup blocked. Allow popups to print Official Packing List PDF.', 'error');
                                    }
                                  },
                                },
                                {
                                  id: 'label-pk',
                                  label: 'Print Thermal Packing Box Labels',
                                  icon: <QrCode className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-indigo-600 hover:bg-indigo-50 dark:hover:bg-indigo-950/40',
                                  onClick: () => {
                                    const count = Math.max(1, Math.min(30, Math.round(Number(p.boxCount || 1))));
                                    const labels: ThermalLabelPayload[] = Array.from({ length: count }, (_, idx) => ({
                                      title: p.productName || p.packingMaterial || 'PACKING BOX',
                                      code: `${p.dispatchNo}-B${String(idx + 1).padStart(2, '0')}`,
                                      subtitle: `Customer: ${p.customerName} | SO: ${p.soNo || '-'}`,
                                      heatOrBatch: `Box ${idx + 1} of ${count} | ${p.packingStandard || 'STD'}`,
                                      qtyOrSpec: `Qty/Box: ${p.qtyPerBox || p.totalQty} | Total: ${Number(p.totalQty || 0).toFixed(0)}`,
                                      dateText: p.dispatchDate,
                                      footerNote: 'GHANSHYAM VALVES PACKING LABEL',
                                    }));
                                    setThermalLabels(labels);
                                  },
                                },
                                {
                                  id: 'edit-pk',
                                  label: pkClosed ? 'Admin Override Edit' : 'Edit Packing',
                                  icon: <Edit2 className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                  hidden: !(canModify && (!pkClosed || isAdmin)),
                                  onClick: () => {
                                    setEditingPacking(p);
                                    setPackingModalOpen(true);
                                  },
                                },
                                {
                                  id: 'reverse-pk',
                                  label: 'Reverse Stage',
                                  shortLabel: 'Reverse',
                                  title: `Reverse ${p.dispatchNo} stage`,
                                  icon: <RotateCcw className="w-3.5 h-3.5" />,
                                  group: 'reverse',
                                  tone: 'warning',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                  hidden: !(canModify && p.status !== 'PACKING'),
                                  onClick: () =>
                                    void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.DISPATCHES, p.id, 'Packing', p.dispatchNo),
                                },
                                {
                                  id: 'delete-pk',
                                  label: pkClosed ? 'Admin Override Delete' : 'Delete Packing',
                                  icon: <Trash2 className="w-3.5 h-3.5" />,
                                  group: 'delete',
                                  tone: 'danger',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                  hidden: !(canDelete && (!pkClosed || isAdmin)),
                                  onClick: () => void handleDeletePacking(p),
                                },
                              ]}
                            />
                          </div>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        )}

        {/* TAB 3: DELIVERY CHALLANS & POD */}
        {activeTab === 'CHALLAN' && (
          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">DC No. &amp; Date</th>
                  <th className="px-3 py-2.5 text-left">Customer &amp; SO / PO</th>
                  <th className="px-3 py-2.5 text-left">Transport / LR / E-Way</th>
                  <th className="px-3 py-2.5 text-right">Qty &amp; Boxes</th>
                  <th className="px-3 py-2.5 text-center">POD &amp; Billing</th>
                  <th className="px-3 py-2.5 text-center">Status</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredChallans.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                      No Delivery Challans match this filter.
                    </td>
                  </tr>
                ) : (
                  filteredChallans.map((c) => {
                    const customer = parties.find((p) => safeLower(p.companyName) === safeLower(c.customerName)) || null;
                    const meta = parseLogisticsMeta(c.boxDetailsText);
                    const linkedInv = findLinkedInvoiceForChallan(c, allFinanceVouchers);
                    const invNo = linkedInv?.voucherNo || c.invoiceNo || '';
                    const { linkedLog, custodyMtc } = matchDispatchIbrStatus(c, ibrLogs, ibrMtcs);
                    const isIbrDc = Boolean(linkedLog) || isDispatchChallanIbr(c, items, allSalesDocs, ibrLogs);
                    const dcClosed =
                      isClosedDispatchStatus('DELIVERY_CHALLAN', c.status) ||
                      meta.podStatus === 'DELIVERED' ||
                      Boolean(invNo);
                    const dcLocked = dcClosed && !isAdmin;
                    return (
                      <tr key={c.id} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{c.dispatchNo}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{c.dispatchDate}</div>
                          {meta.packingNo && (
                            <div className="text-[10px] font-mono text-indigo-600 dark:text-indigo-300">
                              PK: {meta.packingNo}
                            </div>
                          )}
                        </td>
                        <td className="px-3 py-2.5">
                          <div className="font-semibold">{c.customerName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                            {c.soNo ? `SO: ${c.soNo}` : ''} {c.poNo ? `| PO: ${c.poNo}` : ''}
                          </div>
                          {c.photoProofDataUrl && (
                            <div className="mt-1">
                              <DriveRowAttachmentChip value={c.photoProofDataUrl} />
                            </div>
                          )}
                        </td>
                        <td className="px-3 py-2.5">
                          <div>{c.transportName || '-'} {c.vehicleNo ? `(${c.vehicleNo})` : ''}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                            {c.lrNo ? `LR: ${c.lrNo}` : 'LR: -'} {meta.lrDate ? `(${meta.lrDate})` : ''}
                          </div>
                          {meta.ewayBillNo && (
                            <div className="text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
                              EWB: {meta.ewayBillNo}
                            </div>
                          )}
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono">
                          <div className="font-bold">{Number(c.totalQty || 0).toFixed(2)}</div>
                          <div className="text-[10px] text-[var(--gvpl-text-meta)]">{c.boxCount} Box</div>
                        </td>
                        <td className="px-3 py-2.5 text-center">
                          <div className="inline-flex flex-col items-center gap-1">
                            <span
                              className={`px-2 py-0.5 rounded text-[10px] font-bold border ${
                                meta.podStatus === 'DELIVERED'
                                  ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                                  : meta.podStatus === 'IN_TRANSIT'
                                    ? 'bg-sky-500/15 text-sky-700 dark:text-sky-300 border-sky-500/30'
                                    : 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
                              }`}
                            >
                              POD: {meta.podStatus}
                            </span>
                            {(meta.podDate || meta.receivedBy) && (
                              <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                                {meta.podDate} {meta.receivedBy ? `• ${meta.receivedBy}` : ''}
                              </span>
                            )}
                            {invNo ? (
                              <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300">
                                Inv: {invNo}
                              </span>
                            ) : (
                              <span className="text-[10px] text-[var(--gvpl-text-meta)]">Unbilled</span>
                            )}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-center">
                          <div className="inline-flex flex-wrap items-center justify-center gap-1">
                            <StatusBadge label={c.status} />
                            {dcClosed && (
                              <span className={`inline-flex items-center gap-0.5 px-1.5 py-0.5 rounded text-[10px] font-bold border ${isAdmin ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30' : 'bg-slate-500/15 text-slate-600 dark:text-slate-300 border-slate-500/30'}`}>
                                <Lock className="w-2.5 h-2.5" />
                                {isAdmin ? 'ADMIN OVERRIDE' : 'LOCKED'}
                              </span>
                            )}
                          </div>
                          {linkedLog && (
                            <div className="mt-1 text-[10px] font-semibold text-indigo-700 dark:text-indigo-300">
                              IBR: {linkedLog.status || 'MTC LINKED'}
                            </div>
                          )}
                          {isIbrDc && custodyMtc && (
                            <div className="mt-0.5 text-[10px] font-mono text-sky-700 dark:text-sky-300">
                              Custody: {custodyMtc.no}
                            </div>
                          )}
                        </td>
                        <td className="px-3 py-2.5 text-right">
                          <div className="inline-flex justify-end">
                            <AdaptiveRowActions
                              align="right"
                              actions={[
                                {
                                  id: 'pod-dc',
                                  label: 'Mark POD Delivered / In-Transit',
                                  shortLabel: 'POD',
                                  icon: <CheckCircle2 className="w-3 h-3" />,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-sky-50 text-sky-700 hover:bg-sky-100 dark:bg-sky-950/60 dark:text-sky-300',
                                  hidden: !(canModify && c.status !== 'CANCELLED' && meta.podStatus !== 'DELIVERED'),
                                  onClick: () => handleOpenPodModal(c),
                                },
                                {
                                  id: 'inv-dc',
                                  label: 'Create GST Tax Invoice from Challan',
                                  shortLabel: creatingInvoiceDcId === (c.id || c.dispatchNo) ? 'Creating...' : 'Invoice',
                                  icon: <ReceiptText className="w-3 h-3" />,
                                  disabled: creatingInvoiceDcId !== null,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 disabled:opacity-50 dark:bg-indigo-950/60 dark:text-indigo-300',
                                  hidden: !(!invNo && c.status !== 'CANCELLED' && (canWriteAccounts || isAdmin)),
                                  onClick: () => setConfirmInvoiceDc(c),
                                },
                                {
                                  id: 'mtc-dc',
                                  label: 'Dispatch Physical IBR MTC Custody',
                                  shortLabel: 'MTC',
                                  icon: <Flame className="w-3 h-3" />,
                                  inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-purple-50 text-purple-700 hover:bg-purple-100 dark:bg-purple-950/60 dark:text-purple-300',
                                  hidden: !isIbrDc,
                                  onClick: () =>
                                    navigateToIbr({
                                      targetTab: 'DISPATCH',
                                      clientName: c.customerName,
                                      orderNo: c.soNo || '',
                                      invoiceNo: invNo || c.dispatchNo,
                                      poNo: c.poNo || '',
                                      poDate: c.poDate || c.dispatchDate,
                                      sourceModule: 'DELIVERY_CHALLAN',
                                    }),
                                },
                                {
                                  id: 'print-dc',
                                  label: 'Print Official Delivery Challan PDF',
                                  icon: <Printer className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]',
                                  onClick: () => {
                                    if (!openOfficialDeliveryChallanPrint(c, companyInfo, customer)) {
                                      notify('Print popup blocked. Allow popups to print Delivery Challan PDF.', 'error');
                                    }
                                  },
                                },
                                {
                                  id: 'label-dc',
                                  label: 'Print Dispatch Box Thermal Label',
                                  icon: <QrCode className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                  onClick: () =>
                                    setThermalLabels([
                                      {
                                        title: c.customerName,
                                        code: c.dispatchNo,
                                        subtitle: `SO: ${c.soNo || '-'} | PO: ${c.poNo || '-'}`,
                                        heatOrBatch: c.transportName || 'DISPATCH',
                                        qtyOrSpec: `${Number(c.totalQty || 0).toFixed(2)} NOS | ${c.boxCount} Box | Veh: ${c.vehicleNo || '-'}`,
                                        dateText: c.dispatchDate,
                                        footerNote: 'GVPL DISPATCH CHALLAN LABEL',
                                      },
                                    ]),
                                },
                                {
                                  id: 'wa-dc',
                                  label: 'Share Dispatch Advice on WhatsApp',
                                  icon: <MessageCircle className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                  onClick: () =>
                                    openWhatsAppShare(
                                      customer?.mobile,
                                      `GHANSHYAM VALVES PVT LTD - DISPATCH ADVICE\nDC No: ${c.dispatchNo} | Date: ${c.dispatchDate}\nCustomer: ${c.customerName}\nSO: ${c.soNo || '-'} | Qty: ${Number(c.totalQty || 0).toFixed(2)} (${c.boxCount} Box)\nTransport: ${c.transportName || '-'} | Vehicle: ${c.vehicleNo || '-'} | LR: ${c.lrNo || '-'}${meta.ewayBillNo ? ` | E-Way: ${meta.ewayBillNo}` : ''}`
                                    ),
                                },
                                {
                                  id: 'mail-dc',
                                  label: 'Email Dispatch Advice',
                                  icon: <Mail className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-sky-600 hover:bg-sky-50 dark:hover:bg-sky-950/40',
                                  onClick: () =>
                                    openEmailShare(
                                      customer?.email,
                                      `Dispatch Advice ${c.dispatchNo} - GVPL`,
                                      `Dear ${c.customerName},\n\nYour shipment under Delivery Challan ${c.dispatchNo} dated ${c.dispatchDate} has been dispatched.\nSO: ${c.soNo || '-'}\nQty: ${Number(c.totalQty || 0).toFixed(2)} (${c.boxCount} Box)\nTransport / Vehicle / LR: ${c.transportName || '-'} / ${c.vehicleNo || '-'} / ${c.lrNo || '-'}\nE-Way Bill: ${meta.ewayBillNo || '-'}\n\nRegards,\nGhanshyam Valves Private Limited`
                                    ),
                                },
                                {
                                  id: 'edit-dc',
                                  label: dcClosed ? 'Admin Override Edit' : 'Edit Challan',
                                  icon: <Edit2 className="w-3.5 h-3.5" />,
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                  hidden: !(canModify && !dcLocked),
                                  onClick: () => {
                                    setEditingChallan(c);
                                    setChallanModalOpen(true);
                                  },
                                },
                                {
                                  id: 'reverse-dc',
                                  label: 'Reverse Stage',
                                  shortLabel: 'Reverse',
                                  title: `Reverse ${c.dispatchNo} stage`,
                                  icon: <RotateCcw className="w-3.5 h-3.5" />,
                                  group: 'reverse',
                                  tone: 'warning',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                  hidden: !(canModify && c.status !== 'READY' && c.status !== 'PACKING'),
                                  onClick: () =>
                                    void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.DISPATCHES, c.id, 'Delivery Challan', c.dispatchNo),
                                },
                                {
                                  id: 'delete-dc',
                                  label: dcClosed ? 'Admin Override Delete' : 'Delete Challan',
                                  icon: <Trash2 className="w-3.5 h-3.5" />,
                                  group: 'delete',
                                  tone: 'danger',
                                  iconOnlyInline: true,
                                  inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                  hidden: !(canDelete && !dcLocked),
                                  onClick: () => void handleDeleteChallan(c),
                                },
                              ]}
                            />
                          </div>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        )}

        {/* TAB 4: QC & PACKING MATERIAL READINESS */}
        {activeTab === 'READINESS' && (
          <div className="space-y-4">
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
              <h2 className="text-xs font-bold uppercase tracking-wider text-[var(--gvpl-text-sec)] mb-2.5">
                Packing Material Inventory (Wooden Crates, Cartons, End Caps, Labels)
              </h2>
              {packingMaterials.length === 0 ? (
                <p className="text-xs text-[var(--gvpl-text-meta)]">No PACKING_MATERIAL items registered in Item Master.</p>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-6 gap-2.5">
                  {packingMaterials.map((m) => {
                    const low = m.stockQty <= m.minStockQty;
                    return (
                      <div
                        key={m.id}
                        className={`rounded-lg border p-2.5 text-xs ${
                          low
                            ? 'border-amber-500/40 bg-amber-500/10'
                            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/40'
                        }`}
                      >
                        <div className="font-semibold truncate" title={m.itemName}>{m.itemName}</div>
                        <div className="mt-1 flex items-center justify-between font-mono">
                          <span className={`font-bold ${low ? 'text-amber-700 dark:text-amber-300' : 'text-emerald-600'}`}>
                            {Number(m.stockQty).toFixed(0)} {m.uom}
                          </span>
                          <span className="text-[10px] text-[var(--gvpl-text-meta)]">Min {m.minStockQty}</span>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
              <table className="w-full text-xs">
                <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                  <tr>
                    <th className="px-3 py-2.5 text-left">Item Code</th>
                    <th className="px-3 py-2.5 text-left">Finish Goods Product</th>
                    <th className="px-3 py-2.5 text-right">Live FG Stock</th>
                    <th className="px-3 py-2.5 text-right">Final QC PASS Total</th>
                    <th className="px-3 py-2.5 text-right">QC Balance</th>
                    <th className="px-3 py-2.5 text-right">Unpacked Batch Stock</th>
                    <th className="px-3 py-2.5 text-center">Gate Readiness</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--gvpl-border)]">
                  {filteredReadiness.map((r) => {
                    const ready = r.item.stockQty > 0 && r.qcRemaining > 0;
                    return (
                      <tr key={r.item.id} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5 font-mono text-[var(--gvpl-accent)]">{r.item.itemCode || '-'}</td>
                        <td className="px-3 py-2.5 font-semibold">{r.item.itemName}</td>
                        <td className="px-3 py-2.5 text-right font-mono">{Number(r.item.stockQty || 0).toFixed(2)}</td>
                        <td className="px-3 py-2.5 text-right font-mono">{r.qcPassTotal.toFixed(2)} ({r.qcReportsCount})</td>
                        <td className={`px-3 py-2.5 text-right font-mono font-bold ${r.qcRemaining > 0 ? 'text-emerald-600' : 'text-rose-600'}`}>
                          {r.qcRemaining.toFixed(2)}
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono font-bold">{r.unpackedQty.toFixed(2)}</td>
                        <td className="px-3 py-2.5 text-center">
                          {ready ? (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/15 text-emerald-700 dark:text-emerald-300">
                              <CheckCircle2 className="w-3 h-3" /> READY TO DISPATCH
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-rose-500/15 text-rose-700 dark:text-rose-300">
                              <AlertTriangle className="w-3 h-3" /> QC / STOCK BLOCKED
                            </span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* MODALS */}
        <SalesPackingModal
          open={packingModalOpen}
          initial={editingPacking}
          defaultNo={nextDispatchDocNo('PP', fyShort, allDispatchRecords)}
          salesOrders={orders.filter((o) => o.status !== 'SHORT_CLOSED' && o.status !== 'CANCELLED')}
          onClose={() => {
            setPackingModalOpen(false);
            setEditingPacking(null);
          }}
          onSave={handleSavePacking}
        />

        <DeliveryChallanModal
          open={challanModalOpen}
          initial={editingChallan}
          defaultNo={nextDispatchDocNo('DC', fyShort, allDispatchRecords)}
          salesOrders={orders.filter((o) => o.status !== 'COMPLETED' && o.status !== 'SHORT_CLOSED' && o.status !== 'CANCELLED')}
          onClose={() => {
            setChallanModalOpen(false);
            setEditingChallan(null);
          }}
          onSave={handleSaveChallan}
        />

        <ThermalLabelModal
          open={thermalLabels.length > 0}
          labels={thermalLabels}
          defaultSize="100x50"
          onClose={() => setThermalLabels([])}
        />

        <Modal
          open={Boolean(podModalDc)}
          onClose={() => !podSaving && setPodModalDc(null)}
          title={`Update Delivery POD — ${podModalDc?.dispatchNo || ''}`}
          subtitle="Record customer acknowledgement / proof of delivery"
          maxWidthClass="max-w-md"
          footer={
            <>
              <button
                type="button"
                disabled={podSaving}
                onClick={() => setPodModalDc(null)}
                className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={podSaving}
                onClick={() => void handleSavePod()}
                className="px-4 py-2 text-xs font-semibold rounded bg-[var(--gvpl-accent)] text-white disabled:opacity-50"
              >
                {podSaving ? 'Saving...' : 'Save POD'}
              </button>
            </>
          }
        >
          <div className="space-y-3 text-xs">
            <div>
              <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">POD Status</label>
              <select
                value={podStatusInput}
                onChange={(e) => setPodStatusInput(e.target.value as PodStatus)}
                className="w-full h-9 px-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              >
                <option value="IN_TRANSIT">In Transit</option>
                <option value="DELIVERED">Delivered (POD Verified)</option>
                <option value="PENDING">Pending</option>
              </select>
            </div>
            <div>
              <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">Delivery / POD Date</label>
              <input
                type="date"
                value={podDateInput}
                onChange={(e) => setPodDateInput(e.target.value)}
                className="w-full h-9 px-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
            </div>
            <div>
              <label className="block text-[11px] font-semibold text-[var(--gvpl-text-sec)] mb-1">Receiver / Consignee Name</label>
              <input
                type="text"
                value={podReceiverInput}
                onChange={(e) => setPodReceiverInput(e.target.value)}
                placeholder="Name of person who received shipment"
                className="w-full h-9 px-2.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
              />
            </div>
          </div>
        </Modal>

        <Modal
          open={confirmInvoiceDc !== null}
          onClose={() => !creatingInvoiceDcId && setConfirmInvoiceDc(null)}
          title={confirmInvoiceDc ? `Confirm Tax Invoice — ${confirmInvoiceDc.dispatchNo}` : 'Confirm Tax Invoice'}
          maxWidthClass="max-w-md"
          footer={
            <>
              <button
                type="button"
                disabled={creatingInvoiceDcId !== null}
                onClick={() => setConfirmInvoiceDc(null)}
                className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={creatingInvoiceDcId !== null}
                onClick={() => confirmInvoiceDc && void handleCreateInvoiceFromDc(confirmInvoiceDc)}
                className="px-4 py-2 text-xs font-semibold rounded bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-50"
              >
                {creatingInvoiceDcId ? 'Creating Invoice...' : 'Confirm & Create Invoice'}
              </button>
            </>
          }
        >
          {confirmInvoiceDc && (
            <div className="space-y-2 text-xs text-[var(--gvpl-text)]">
              <p>
                Generate a GST Tax Invoice from Delivery Challan{' '}
                <strong className="font-mono">{confirmInvoiceDc.dispatchNo}</strong>?
              </p>
              <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] space-y-1 text-[11px] text-[var(--gvpl-text-sec)]">
                <div>Customer: <strong className="text-[var(--gvpl-text)]">{confirmInvoiceDc.customerName}</strong></div>
                <div>SO No.: <strong className="font-mono text-[var(--gvpl-text)]">{confirmInvoiceDc.soNo || '-'}</strong></div>
                <div>Qty: <strong className="font-mono text-[var(--gvpl-text)]">{confirmInvoiceDc.totalQty} NOS</strong></div>
              </div>
            </div>
          )}
        </Modal>
      </ErrorBoundary>
    </div>
  );
};
