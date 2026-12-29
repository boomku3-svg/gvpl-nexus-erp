import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRight,
  BarChart3,
  Box,
  CheckCircle2,
  ClipboardList,
  Copy,
  Download,
  Edit2,
  Factory,
  FileText,
  Flame,
  Lock,
  Mail,
  MessageCircle,
  Plus,
  Printer,
  QrCode,
  ReceiptText,
  RotateCcw,
  Search,
  ShoppingCart,
  Trash2,
  Truck,
  XCircle,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { AdaptiveRowActions, KpiCard, Modal, StatusBadge, type RowActionItem } from '../components/UiPrimitives';
import { useDebouncedValue } from '../lib/useDebouncedValue';
import { ErrorBoundary } from '../components/ErrorBoundary';
import { ThermalLabelModal } from '../components/ThermalLabelModal';
import { DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import { addDaysDmy, openEmailShare, openWhatsAppShare } from '../lib/enterpriseEngines';
import { mergeSalesGovernanceMeta, parseSalesGovernanceMeta } from '../lib/enterpriseUpgradeEngine';
import {
  SalesOrder360Drawer,
  WeightedOrderProgressBar,
} from '../components/SalesOrder360Drawer';
import {
  buildSalesOrder360Dossier,
  type SalesOrder360Dossier,
} from '../lib/orderTracking360Engine';
import {
  buildReservedValveSerialDoc,
  formatSerialRangeSummary,
  makeSoLineKey,
  normalizeSerialMode,
  parseSerialListText,
  planExistingSoSerialDelta,
} from '../lib/valveSerialCounterEngine';
import { matchDispatchIbrStatus, safeLower } from '../lib/cloudSanitizer';
import type { ThermalLabelPayload } from '../lib/thermalLabelsAndMtcPrint';
import {
  SalesDocumentModal,
  SalesPackingModal,
  DeliveryChallanModal,
} from './SalesSuiteModals';
import {
  buildOrderMonitorLines,
  computeSalesDocTotals,
  effectiveDispatchType,
  nextDispatchDocNo,
  nextRevisionNo,
  nextSalesDocNo,
  parseSalesLines,
  serializeChallanBatches,
  serializeSalesLines,
  todayIsoDate,
  type OrderMonitorLine,
} from '../lib/salesHelpers';
import {
  buildChallanPrefillFromPacking,
  computePackingSlipConsumption,
  findLinkedInvoiceForChallan,
  parseLogisticsMeta,
  serializeBoxDetailsWithLogistics,
  stripLogisticsMeta,
  validateDispatchLogisticsMeta,
  type PodStatus,
} from '../lib/packingDispatchEngine';
import {
  evaluateSalesOrderLineIbr,
  isDispatchChallanIbr,
  matchIbrForOrderLine,
  parseIbrOrderSpec,
} from '../lib/ibrEngine';
import { resolvePartyTaxDefaults } from '../lib/erpValidation';
import {
  buildInvoiceFromDispatchPlan,
  computeVoucherTotals,
  normalizeIsoDate,
  round2,
} from '../lib/accountsGstValidation';
import { evaluateSalesOrderCompletionUpdates } from '../lib/itemCountersSync';
import {
  buildSalesRbacCapabilities,
  computeSalesDueStatus,
  isClosedDispatchStatus,
  isClosedSalesDocStatus,
  normSalesKey,
  validateConversionEligibility,
  validateDispatchDelete,
  validateDispatchSave,
  validateSalesDocDelete,
  validateSalesDocSave,
} from '../lib/salesValidation';
import {
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  computeMrpRows,
  nextPrcNumber,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
} from '../data/productionCatalog';
import { nextPurchaseDocNo, parsePurchaseLineItems, serializePurchaseLineItems, type PurchaseLineItem } from '../data/purchaseCatalog';
import {
  openOfficialDeliveryChallanPrint,
  openOfficialOrderMonitoringPrint,
  openOfficialPackingListPrint,
  openOfficialSalesOrderPrint,
  openOfficialSalesQuotationPrint,
} from '../lib/gvplPrintBrand';
import { SalesCrmAndWarrantyTab } from './SalesPhase4Tabs';
import {
  FIRESTORE_COLLECTIONS,
  type DispatchRecord,
  type PrcRecord,
  type SalesDocRecord,
} from '../types/erp';

type SalesTab = 'ENQUIRY' | 'QUOTATION' | 'ORDER' | 'PACKING' | 'CHALLAN' | 'MONITOR' | 'CRM_FOLLOWUP' | 'WARRANTY_SERVICE';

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

export const SalesSuiteView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    salesSubSection,
    setSalesSubSection,
    salesDocs,
    allSalesDocs,
    dispatchRecords: dispatches,
    allDispatchRecords,
    crmServiceRecords,
    items,
    parties,
    configMasters,
    bomDefinitions,
    storeTxns,
    allStoreTxns,
    prcOrders: prcs,
    allPrcOrders,
    allOutsourceChallans,
    allValveSerials,
    allPurchaseDocs,
    qcRecords,
    allQcRecords,
    allFinanceVouchers,
    saveRecord,
    deleteRecord,
    reverseWorkflowRecord,
    reserveValveSerialSequence,
    syncItemOperationalCounters,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    isAdmin,
    currentMember,
    members: workspaceMembers,
    user,
    pendingSalesPrefill,
    setPendingSalesPrefill,
    ibrMtcs,
    ibrLogs,
    navigateToIbr,
    setDestination,
    confirmAction,
    notify,
  } = useErp();

  const [crmAddTrigger, setCrmAddTrigger] = useState(0);
  const [cockpitDossier, setCockpitDossier] = useState<SalesOrder360Dossier | null>(null);

  const canWrite = canWriteModule('Packing & Dispatch');
  const canModify = canModifyModule('Packing & Dispatch');
  const canDelete = canDeleteModule('Packing & Dispatch');
  const canModifyNpd = canModifyModule('NPD');
  const canWritePurchase = canWriteModule('Purchase');
  const canWriteProduction = canWriteModule('Production');
  const canWriteAccounts = canWriteModule('Account Master');
  const salesRbac = useMemo(
    () =>
      buildSalesRbacCapabilities({
        isAdmin,
        canWriteSales: canWrite,
        canModifySales: canModify,
        canDeleteSales: canDelete,
        canModifyNpd,
        canWritePurchase,
        canWriteProduction,
      }),
    [isAdmin, canWrite, canModify, canDelete, canModifyNpd, canWritePurchase, canWriteProduction]
  );

  const activeTab: SalesTab = salesSubSection;
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [search, setSearch] = useState('');
  const [overdueOnly, setOverdueOnly] = useState(false);

  const [docModalMode, setDocModalMode] = useState<'ENQUIRY' | 'QUOTATION' | 'SALES_ORDER' | null>(null);
  const [editingDoc, setEditingDoc] = useState<SalesDocRecord | null>(null);
  const [pendingQuoteForSo, setPendingQuoteForSo] = useState<SalesDocRecord | null>(null);
  const [approvingQuote, setApprovingQuote] = useState(false);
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

  const fyShort = useMemo(() => {
    const clean = (financialYear || '25-26').replace(/^20/, '').replace(/-20/, '-');
    return clean || '25-26';
  }, [financialYear]);

  useEffect(() => {
    if (!pendingSalesPrefill) return;
    const src = pendingSalesPrefill.sourceEnquiry;
    setSalesSubSection('QUOTATION');
    const nextNo = nextSalesDocNo('SQ', fyShort, allSalesDocs);
    setEditingDoc({
      ...src,
      id: '',
      docType: 'QUOTATION',
      docNo: nextNo,
      docDate: todayIsoDate(),
      sourceDocId: src.id,
      sourceDocNo: src.docNo,
      revNo: '00',
      status: 'PENDING',
    });
    setDocModalMode(pendingSalesPrefill.mode);
    setPendingSalesPrefill(null);
  }, [pendingSalesPrefill, setPendingSalesPrefill, setSalesSubSection, fyShort, allSalesDocs]);

  const enquiries = useMemo(() => salesDocs.filter((d) => d.docType === 'ENQUIRY'), [salesDocs]);
  const quotations = useMemo(() => salesDocs.filter((d) => d.docType === 'QUOTATION'), [salesDocs]);
  const orders = useMemo(() => salesDocs.filter((d) => d.docType === 'SALES_ORDER'), [salesDocs]);
  const packings = useMemo(
    () => dispatches.filter((d) => effectiveDispatchType(d) === 'PACKING'),
    [dispatches]
  );
  const challans = useMemo(
    () => dispatches.filter((d) => effectiveDispatchType(d) === 'DELIVERY_CHALLAN'),
    [dispatches]
  );

  const monitorLines = useMemo(
    () =>
      buildOrderMonitorLines(
        orders,
        items,
        allPrcOrders.length > 0 ? allPrcOrders : prcs,
        allDispatchRecords.length > 0 ? allDispatchRecords : dispatches
      ),
    [orders, items, allPrcOrders, prcs, allDispatchRecords, dispatches]
  );

  const debouncedSearch = useDebouncedValue(search, 300);
  const qLower = debouncedSearch.trim().toLowerCase();

  const filteredEnquiries = useMemo(
    () =>
      enquiries.filter(
        (e) =>
          (statusFilter === 'ALL' || e.status === statusFilter) &&
          (!qLower ||
            safeLower(e.docNo).includes(qLower) ||
            safeLower(e.customerName).includes(qLower) ||
            safeLower(e.itemsJson).includes(qLower))
      ),
    [enquiries, statusFilter, qLower]
  );

  const filteredQuotations = useMemo(
    () =>
      quotations.filter(
        (q) =>
          (statusFilter === 'ALL' || q.status === statusFilter) &&
          (!qLower ||
            safeLower(q.docNo).includes(qLower) ||
            safeLower(q.customerName).includes(qLower) ||
            safeLower(q.sourceDocNo).includes(qLower) ||
            safeLower(q.itemsJson).includes(qLower))
      ),
    [quotations, statusFilter, qLower]
  );

  const filteredOrders = useMemo(
    () =>
      orders.filter(
        (o) =>
          (statusFilter === 'ALL' || o.status === statusFilter) &&
          (!qLower ||
            safeLower(o.docNo).includes(qLower) ||
            safeLower(o.customerName).includes(qLower) ||
            safeLower(o.refNo).includes(qLower) ||
            safeLower(o.itemsJson).includes(qLower))
      ),
    [orders, statusFilter, qLower]
  );

  const filteredPackings = useMemo(
    () =>
      packings.filter(
        (p) =>
          (statusFilter === 'ALL' || p.status === statusFilter) &&
          (!qLower ||
            safeLower(p.dispatchNo).includes(qLower) ||
            safeLower(p.productName).includes(qLower) ||
            safeLower(p.customerName).includes(qLower) ||
            safeLower(p.soNo).includes(qLower))
      ),
    [packings, statusFilter, qLower]
  );

  const filteredChallans = useMemo(
    () =>
      challans.filter(
        (c) =>
          (statusFilter === 'ALL' || c.status === statusFilter) &&
          (!qLower ||
            safeLower(c.dispatchNo).includes(qLower) ||
            safeLower(c.customerName).includes(qLower) ||
            safeLower(c.soNo).includes(qLower) ||
            safeLower(c.poNo).includes(qLower) ||
            safeLower(c.transportName).includes(qLower))
      ),
    [challans, statusFilter, qLower]
  );

  const filteredMonitor = useMemo(
    () =>
      monitorLines.filter((m) => {
        if (overdueOnly && !(m.dueDays !== null && m.dueDays < 0 && m.pendingQty > 0)) return false;
        if (!qLower) return true;
        return (
          safeLower(m.order.docNo).includes(qLower) ||
          safeLower(m.order.customerName).includes(qLower) ||
          safeLower(m.order.refNo).includes(qLower) ||
          safeLower(m.line.itemName).includes(qLower)
        );
      }),
    [monitorLines, overdueOnly, qLower]
  );

  const openOrderValue = useMemo(
    () =>
      orders
        .filter((o) => o.status !== 'COMPLETED' && o.status !== 'SHORT_CLOSED')
        .reduce((s, o) => s + computeSalesDocTotals(o).netAmount, 0),
    [orders]
  );
  const overdueCount = useMemo(
    () => monitorLines.filter((m) => m.dueDays !== null && m.dueDays < 0 && m.pendingQty > 0).length,
    [monitorLines]
  );

  const switchTab = (tab: SalesTab) => {
    setSalesSubSection(tab);
    setStatusFilter('ALL');
  };

  const handleSaveSalesDoc = async (
    payload: Omit<SalesDocRecord, 'id' | 'memberUids' | 'createdBy' | 'createdAtMillis' | 'updatedAtMillis'>,
    existingId: string | null
  ) => {
    const prevDoc = existingId ? allSalesDocs.find((d) => d.id === existingId) || null : null;
    const validation = validateSalesDocSave({
      doc: { id: existingId || '', ...payload },
      lines: parseSalesLines(payload.itemsJson),
      existingDocs: allSalesDocs,
      previousDoc: prevDoc,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      const msg = validation.errors.join(' ');
      notify(msg, 'error');
      throw new Error(msg);
    }
    let finalPayload = payload;
    const serialDocsToCreate: ReturnType<typeof buildReservedValveSerialDoc>[] = [];
    const serialsToVoid: Array<{ id: string; serialNo: string; nextRemark: string; statusTag: 'VOID' | 'CANCELLED' }> = [];
    if (!existingId && payload.docType === 'SALES_ORDER') {
      const parsedSoLines = parseSalesLines(payload.itemsJson);
      const existingSerialSet = new Set(
        allValveSerials.map((s) => String(s.serialNo || '').trim().toUpperCase()).filter(Boolean)
      );
      const seenCustomInOrder = new Set<string>();
      let totalAutoQty = 0;
      const customByLine: string[][] = [];
      for (let idx = 0; idx < parsedSoLines.length; idx += 1) {
        const ln = parsedSoLines[idx];
        const sMode = normalizeSerialMode(ln.serialMode);
        const lineQty = Math.ceil(Math.max(0, Number(ln.qty) || 0));
        if (sMode === 'AUTO' && lineQty > 0) {
          totalAutoQty += lineQty;
          customByLine.push([]);
        } else if (sMode === 'CUSTOM') {
          const customList = parseSerialListText(ln.customSerials);
          const dup = customList.find((sn) => existingSerialSet.has(sn) || seenCustomInOrder.has(sn));
          if (dup) {
            const msg = `Duplicate custom valve serial number "${dup}". Please provide unique serial numbers.`;
            notify(msg, 'error');
            throw new Error(msg);
          }
          customList.forEach((sn) => seenCustomInOrder.add(sn));
          customByLine.push(customList);
        } else {
          customByLine.push([]);
        }
      }
      if (totalAutoQty > 0 && typeof navigator !== 'undefined' && navigator.onLine === false) {
        const msg = 'Cannot reserve AUTO valve serial numbers while offline. Reconnect to cloud or switch line mode to CUSTOM / NONE.';
        notify(msg, 'error');
        throw new Error(msg);
      }
      const autoBlock = totalAutoQty > 0 ? await reserveValveSerialSequence(totalAutoQty) : [];
      let autoCursor = 0;
      const allReserved: string[] = [];
      let primaryMode: 'AUTO' | 'CUSTOM' | 'NONE' = 'NONE';
      const uid = user?.uid || currentMember?.uid || '';
      const activeUids = workspaceMembers.filter((m) => m.active).map((m) => m.uid);
      const members = activeUids.length ? activeUids : uid ? [uid] : [];
      for (let idx = 0; idx < parsedSoLines.length; idx += 1) {
        const ln = parsedSoLines[idx];
        const sMode = normalizeSerialMode(ln.serialMode);
        const lineQty = Math.ceil(Math.max(0, Number(ln.qty) || 0));
        const soLineKey = makeSoLineKey(payload.docNo, idx);
        if (sMode === 'AUTO' && lineQty > 0) {
          const seqSerials = autoBlock.slice(autoCursor, autoCursor + lineQty);
          autoCursor += lineQty;
          if (seqSerials.length > 0) {
            primaryMode = 'AUTO';
            allReserved.push(...seqSerials);
            seqSerials.forEach((sn) => {
              serialDocsToCreate.push(
                buildReservedValveSerialDoc({
                  serialNo: sn,
                  soNo: payload.docNo,
                  soLineKey,
                  serialMode: 'AUTO',
                  customerName: payload.customerName,
                  productName: ln.itemName,
                  materialGrade: ln.materialGrade,
                  prcNo: payload.docNo,
                  memberUids: members,
                  createdBy: uid,
                })
              );
            });
          }
        } else if (sMode === 'CUSTOM') {
          const customList = customByLine[idx] || [];
          if (customList.length > 0) {
            if (primaryMode === 'NONE') primaryMode = 'CUSTOM';
            allReserved.push(...customList);
            customList.forEach((sn) => {
              serialDocsToCreate.push(
                buildReservedValveSerialDoc({
                  serialNo: sn,
                  soNo: payload.docNo,
                  soLineKey,
                  serialMode: 'CUSTOM',
                  customerName: payload.customerName,
                  productName: ln.itemName,
                  materialGrade: ln.materialGrade,
                  prcNo: payload.docNo,
                  memberUids: members,
                  createdBy: uid,
                })
              );
            });
          }
        }
      }
      finalPayload = {
        ...payload,
        serialMode: primaryMode,
        serialSummary: formatSerialRangeSummary(allReserved).slice(0, 120),
      };
    } else if (existingId && payload.docType === 'SALES_ORDER') {
      const parsedSoLines = parseSalesLines(payload.itemsJson);
      const isCancelling = String(payload.status || '').toUpperCase() === 'CANCELLED';
      const activePrcRemarks = allPrcOrders
        .filter((p) => String(p.status || '').toUpperCase() !== 'CANCELLED')
        .map((p) => `${p.soNo || ''} ${p.prcNo || ''} ${p.remark || ''}`);
      const deltaPlan = planExistingSoSerialDelta({
        soNo: payload.docNo,
        lines: parsedSoLines,
        existingSerials: allValveSerials,
        isCancellingOrReversing: isCancelling,
        statusTag: isCancelling ? 'CANCELLED' : 'VOID',
        reason: isCancelling ? `SO ${payload.docNo} cancelled` : `SO ${payload.docNo} edited`,
        activePrcRemarks,
      });
      if (deltaPlan.blockedSerials.length > 0) {
        const preview = deltaPlan.blockedSerials
          .slice(0, 3)
          .map((b) => `${b.serialNo} (${b.reason})`)
          .join(', ');
        const msg = `Cannot void/remove in-process or shipped serial(s): ${preview}. Reverse linked downstream entries first.`;
        notify(msg, 'error');
        throw new Error(msg);
      }
      const existingSerialSet = new Set(
        allValveSerials.map((s) => String(s.serialNo || '').trim().toUpperCase()).filter(Boolean)
      );
      const seenNewCustom = new Set<string>();
      for (const c of deltaPlan.customToCreate) {
        const key = String(c.serialNo || '').trim().toUpperCase();
        if (existingSerialSet.has(key) || seenNewCustom.has(key)) {
          const msg = `Duplicate custom valve serial number "${c.serialNo}". Already-assigned or voided serials cannot be reused.`;
          notify(msg, 'error');
          throw new Error(msg);
        }
        seenNewCustom.add(key);
      }
      if (deltaPlan.additionalAutoQty > 0 && typeof navigator !== 'undefined' && navigator.onLine === false) {
        const msg = 'Cannot reserve additional AUTO valve serials while offline. Reconnect to cloud before increasing quantity.';
        notify(msg, 'error');
        throw new Error(msg);
      }
      const autoBlock = deltaPlan.additionalAutoQty > 0
        ? await reserveValveSerialSequence(deltaPlan.additionalAutoQty)
        : [];
      let autoCursor = 0;
      const uid = user?.uid || currentMember?.uid || '';
      const activeUids = workspaceMembers.filter((m) => m.active).map((m) => m.uid);
      const members = activeUids.length ? activeUids : uid ? [uid] : [];
      const newlyCreatedSerials: string[] = [];
      for (const d of deltaPlan.autoLineDeltas) {
        const seqSerials = autoBlock.slice(autoCursor, autoCursor + d.deltaQty);
        autoCursor += d.deltaQty;
        seqSerials.forEach((sn) => {
          newlyCreatedSerials.push(sn);
          serialDocsToCreate.push(
            buildReservedValveSerialDoc({
              serialNo: sn,
              soNo: payload.docNo,
              soLineKey: d.soLineKey,
              serialMode: 'AUTO',
              customerName: payload.customerName,
              productName: d.itemName,
              materialGrade: d.materialGrade,
              prcNo: payload.docNo,
              remark: `Delta reserved on ${payload.docNo} edit`,
              memberUids: members,
              createdBy: uid,
            })
          );
        });
      }
      for (const c of deltaPlan.customToCreate) {
        newlyCreatedSerials.push(c.serialNo);
        serialDocsToCreate.push(
          buildReservedValveSerialDoc({
            serialNo: c.serialNo,
            soNo: payload.docNo,
            soLineKey: c.soLineKey,
            serialMode: 'CUSTOM',
            customerName: payload.customerName,
            productName: c.itemName,
            materialGrade: c.materialGrade,
            prcNo: payload.docNo,
            remark: `Added on ${payload.docNo} edit`,
            memberUids: members,
            createdBy: uid,
          })
        );
      }
      deltaPlan.serialsToVoid.forEach((v) => {
        serialsToVoid.push({
          id: v.id,
          serialNo: v.serialNo,
          nextRemark: v.nextRemark,
          statusTag: v.statusTag,
        });
      });
      const finalActiveSerials = [...deltaPlan.keptActiveSerials, ...newlyCreatedSerials];
      if (isCancelling) {
        finalPayload = {
          ...payload,
          serialSummary: prevDoc?.serialSummary || formatSerialRangeSummary(finalActiveSerials).slice(0, 120),
        };
      } else if (finalActiveSerials.length > 0 || deltaPlan.serialsToVoid.length > 0) {
        finalPayload = {
          ...payload,
          serialMode: deltaPlan.primaryMode,
          serialSummary: formatSerialRangeSummary(finalActiveSerials).slice(0, 120),
        };
      }
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      existingId,
      finalPayload,
      `Sales ${finalPayload.docType}`,
      finalPayload.docNo
    );
    if (serialDocsToCreate.length > 0) {
      for (const vs of serialDocsToCreate) {
        const { memberUids: _m, createdBy: _cb, ...rest } = vs;
        await saveRecord(
          FIRESTORE_COLLECTIONS.VALVE_SERIALS,
          null,
          rest as unknown as Record<string, unknown>,
          'Valve Serials',
          vs.serialNo
        ).catch(() => {});
      }
    }
    if (serialsToVoid.length > 0) {
      for (const v of serialsToVoid) {
        const existingRec = allValveSerials.find((s) => s.id === v.id);
        if (!existingRec) continue;
        const {
          id: _id,
          memberUids: _m,
          createdBy: _cb,
          ...rest
        } = existingRec;
        await saveRecord(
          FIRESTORE_COLLECTIONS.VALVE_SERIALS,
          v.id,
          { ...rest, remark: v.nextRemark } as unknown as Record<string, unknown>,
          `Valve Serial ${v.statusTag}`,
          v.serialNo
        ).catch(() => {});
      }
    }
    if (serialDocsToCreate.length > 0 || serialsToVoid.length > 0) {
      const parts: string[] = [];
      if (serialDocsToCreate.length > 0) parts.push(`${serialDocsToCreate.length} reserved`);
      if (serialsToVoid.length > 0) parts.push(`${serialsToVoid.length} marked VOID/CANCELLED`);
      notify(`Valve serials updated for ${finalPayload.docNo}: ${parts.join(', ')}.`, 'success');
    }
    if (!existingId && payload.sourceDocId) {
      const parentDoc = allSalesDocs.find(
        (d) =>
          d.id === payload.sourceDocId &&
          ((payload.docType === 'QUOTATION' && d.docType === 'ENQUIRY') ||
            (payload.docType === 'SALES_ORDER' && d.docType === 'QUOTATION'))
      );
      if (parentDoc && parentDoc.status !== 'COMPLETED') {
        const {
          id: parentId,
          memberUids: _pm,
          createdBy: _pc,
          createdAtMillis: _pca,
          updatedAtMillis: _pua,
          ...parentRest
        } = parentDoc;
        await saveRecord(
          FIRESTORE_COLLECTIONS.SALES_DOCS,
          parentId,
          { ...parentRest, status: 'COMPLETED' },
          `Complete ${parentDoc.docType}`,
          parentDoc.docNo
        ).catch(() => {});
      }
    }
    if (!existingId && payload.docType === 'QUOTATION' && normSalesKey(payload.docNo)) {
      const targetDocKey = normSalesKey(payload.docNo);
      const targetRev = normSalesKey(payload.revNo || '00');
      const revNote = `Superseded by Rev ${payload.revNo || '01'}`;
      const olderRevs = allSalesDocs.filter(
        (d) =>
          d.docType === 'QUOTATION' &&
          normSalesKey(d.docNo) === targetDocKey &&
          normSalesKey(d.revNo || '00') !== targetRev &&
          !['CANCELLED', 'REGRETTED', 'COMPLETED'].includes(String(d.status || '').toUpperCase())
      );
      for (const oldRev of olderRevs) {
        const {
          id: oldId,
          memberUids: _om,
          createdBy: _oc,
          createdAtMillis: _oca,
          updatedAtMillis: _oua,
          ...oldRest
        } = oldRev;
        const nextRemark = oldRev.remark
          ? oldRev.remark.includes(revNote)
            ? oldRev.remark
            : `${oldRev.remark} | ${revNote}`
          : revNote;
        await saveRecord(
          FIRESTORE_COLLECTIONS.SALES_DOCS,
          oldId,
          { ...oldRest, status: 'CANCELLED', remark: nextRemark },
          'Close Older Quotation Revision',
          `${oldRev.docNo} Rev ${oldRev.revNo || '00'}`
        ).catch(() => {});
      }
    }
  };

  const handleDeleteSalesDoc = async (doc: SalesDocRecord, label: string) => {
    const validation = validateSalesDocDelete({
      doc,
      existingDocs: allSalesDocs,
      dispatches: allDispatchRecords,
      prcs: allPrcOrders,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    await deleteRecord(FIRESTORE_COLLECTIONS.SALES_DOCS, doc.id, label, doc.docNo);
  };

  const handleQuickStatusUpdate = async (doc: SalesDocRecord, nextStatus: SalesDocRecord['status'], label: string) => {
    const nextPayload = { ...doc, status: nextStatus };
    const validation = validateSalesDocSave({
      doc: nextPayload,
      lines: parseSalesLines(doc.itemsJson),
      existingDocs: allSalesDocs,
      previousDoc: doc,
      rbac: salesRbac,
    });
    if (!validation.valid) {
      notify(validation.errors.join(' '), 'error');
      return;
    }
    if (nextStatus === 'SHORT_CLOSED' || nextStatus === 'CANCELLED') {
      const verb = nextStatus === 'SHORT_CLOSED' ? 'Short Close' : 'Cancel';
      const ok = await confirmAction({
        title: `${verb} ${doc.docType === 'QUOTATION' ? 'Quotation' : 'Order'}?`,
        message: `Are you sure you want to ${verb.toLowerCase()} ${doc.docNo}?`,
        confirmLabel: `Yes, ${verb}`,
        cancelLabel: 'No, Cancel',
        tone: 'danger',
      });
      if (!ok) return;
    }
    const { id, ...rest } = doc;
    const prevGov = parseSalesGovernanceMeta(doc);
    const nextGov = {
      ...prevGov,
      salesOrderRef: doc.docNo,
      approvalState:
        nextStatus === 'APPROVED'
          ? ('APPROVED' as const)
          : nextStatus === 'CANCELLED' || nextStatus === 'REGRETTED'
            ? ('REJECTED' as const)
            : nextStatus === 'SHORT_CLOSED' || nextStatus === 'COMPLETED'
              ? ('COMPLETED' as const)
              : ('PENDING_APPROVAL' as const),
      approvedBy:
        nextStatus === 'APPROVED' ? currentMember?.displayName || 'GVPL Approver' : prevGov.approvedBy,
      approvedAt: nextStatus === 'APPROVED' ? todayIsoDate() : prevGov.approvedAt,
    };
    const nextTerms =
      doc.docType === 'SALES_ORDER'
        ? mergeSalesGovernanceMeta(doc.termsAndConditions || '', nextGov)
        : doc.termsAndConditions;
    const approvalMeta =
      nextStatus === 'APPROVED'
        ? {
            approvedBy: currentMember?.displayName || 'GVPL Approver',
            approvedDate: todayIsoDate(),
          }
        : {};
    let cancelVoidList: Array<{ id: string; serialNo: string; nextRemark: string }> = [];
    if (doc.docType === 'SALES_ORDER' && nextStatus === 'CANCELLED') {
      const activePrcRemarks = allPrcOrders
        .filter((p) => String(p.status || '').toUpperCase() !== 'CANCELLED')
        .map((p) => `${p.soNo || ''} ${p.prcNo || ''} ${p.remark || ''}`);
      const cancelPlan = planExistingSoSerialDelta({
        soNo: doc.docNo,
        lines: parseSalesLines(doc.itemsJson),
        existingSerials: allValveSerials,
        isCancellingOrReversing: true,
        statusTag: 'CANCELLED',
        reason: `SO ${doc.docNo} cancelled`,
        activePrcRemarks,
      });
      if (cancelPlan.blockedSerials.length > 0) {
        const preview = cancelPlan.blockedSerials
          .slice(0, 3)
          .map((b) => `${b.serialNo} (${b.reason})`)
          .join(', ');
        notify(
          `Cannot cancel ${doc.docNo}: serial(s) already linked downstream (${preview}). Reverse linked entries first.`,
          'error'
        );
        return;
      }
      cancelVoidList = cancelPlan.serialsToVoid.map((v) => ({
        id: v.id,
        serialNo: v.serialNo,
        nextRemark: v.nextRemark,
      }));
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      id,
      { ...rest, ...approvalMeta, termsAndConditions: nextTerms, status: nextStatus },
      label,
      doc.docNo
    );
    if (cancelVoidList.length > 0) {
      for (const v of cancelVoidList) {
        const existingRec = allValveSerials.find((s) => s.id === v.id);
        if (!existingRec) continue;
        const {
          id: _sid,
          memberUids: _m,
          createdBy: _cb,
          ...sRest
        } = existingRec;
        await saveRecord(
          FIRESTORE_COLLECTIONS.VALVE_SERIALS,
          v.id,
          { ...sRest, remark: v.nextRemark } as unknown as Record<string, unknown>,
          'Valve Serial CANCELLED',
          v.serialNo
        ).catch(() => {});
      }
    }
    const serialNote = cancelVoidList.length > 0 ? ` (${cancelVoidList.length} serial(s) marked CANCELLED)` : '';
    notify(`${doc.docNo} marked ${nextStatus.replace(/_/g, ' ')}${serialNote}`, 'success');
  };

  const handleReviseQuotation = (q: SalesDocRecord) => {
    setEditingDoc({
      ...q,
      id: '',
      revNo: nextRevisionNo(q.revNo),
      docDate: todayIsoDate(),
      status: 'PENDING',
      approvedBy: '',
      approvedDate: '',
    });
    setDocModalMode('QUOTATION');
  };

  const handleConvertEnquiryToQuotation = async (enq: SalesDocRecord) => {
    const check = validateConversionEligibility(enq, 'QUOTATION', allSalesDocs);
    if (!check.valid) {
      notify(check.errors.join(' '), 'error');
      return;
    }
    const nextNo = nextSalesDocNo('SQ', fyShort, allSalesDocs);
    setEditingDoc({
      ...enq,
      id: '',
      docType: 'QUOTATION',
      docNo: nextNo,
      docDate: todayIsoDate(),
      sourceDocId: enq.id,
      sourceDocNo: enq.docNo,
      revNo: '00',
      status: 'PENDING',
    });
    setDocModalMode('QUOTATION');
  };

  const openOrderModalFromQuotation = (q: SalesDocRecord) => {
    const nextNo = nextSalesDocNo('SO', fyShort, allSalesDocs);
    setEditingDoc({
      ...q,
      id: '',
      docType: 'SALES_ORDER',
      docNo: nextNo,
      docDate: todayIsoDate(),
      sourceDocId: q.id,
      sourceDocNo: q.docNo,
      status: 'PENDING',
    });
    setDocModalMode('SALES_ORDER');
  };

  const handleConvertQuotationToOrder = (q: SalesDocRecord) => {
    const check = validateConversionEligibility(q, 'SALES_ORDER', allSalesDocs);
    if (!check.valid) {
      notify(check.errors.join(' '), 'error');
      return;
    }
    if (q.status !== 'APPROVED') {
      setPendingQuoteForSo(q);
      return;
    }
    openOrderModalFromQuotation(q);
  };

  const handleApproveAndConvertQuote = async () => {
    if (!pendingQuoteForSo || approvingQuote) return;
    setApprovingQuote(true);
    try {
      const { id, ...rest } = pendingQuoteForSo;
      const approvedPayload: Omit<SalesDocRecord, 'id' | 'memberUids' | 'createdBy' | 'createdAtMillis' | 'updatedAtMillis'> = {
        ...rest,
        status: 'APPROVED',
        approvedBy: currentMember?.displayName || 'GVPL Approver',
        approvedDate: todayIsoDate(),
      };
      await saveRecord(
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        id,
        approvedPayload,
        'Approve Quotation',
        pendingQuoteForSo.docNo
      );
      const updatedQuote: SalesDocRecord = {
        ...pendingQuoteForSo,
        ...approvedPayload,
      };
      notify(`${pendingQuoteForSo.docNo} approved and ready for Sales Order`, 'success');
      setPendingQuoteForSo(null);
      openOrderModalFromQuotation(updatedQuote);
    } finally {
      setApprovingQuote(false);
    }
  };

  const handlePlanPrcFromMonitor = async (m: OrderMonitorLine) => {
    if (!salesRbac.canWriteProduction) {
      notify('Access denied: Production Write permission required to plan a PRC.', 'error');
      return;
    }
    const netShortage = Number(Math.max(0, m.pendingQty - m.stockQty - m.wipQty).toFixed(3));
    if (netShortage <= 0) {
      notify(
        `No net shortage for ${m.line.itemName} on ${m.order.docNo} (Pending ${m.pendingQty.toFixed(1)} covered by Stock ${m.stockQty.toFixed(1)} + WIP ${m.wipQty.toFixed(1)}).`,
        'info'
      );
      return;
    }
    const existingSoPrc = allPrcOrders.find(
      (p) =>
        safeLower(p.soNo) === safeLower(m.order.docNo) &&
        safeLower(p.productName) === safeLower(m.line.itemName) &&
        (p.status === 'PLANNING' || p.status === 'IN_PROGRESS' || p.status === 'ON_HOLD')
    );
    if (existingSoPrc) {
      notify(
        `Open PRC ${existingSoPrc.prcNo} already exists for ${m.line.itemName} on ${m.order.docNo}.`,
        'info'
      );
      return;
    }
    const prcNo = nextPrcNumber(allPrcOrders, financialYear);
    const matchedItem = items.find((i) => safeLower(i.itemName) === safeLower(m.line.itemName));
    const draftPrc: PrcRecord = {
      id: '',
      prcNo,
      prcDate: todayIsoDate(),
      targetDate: m.effectiveDeliveryDate || todayIsoDate(),
      customerName: m.order.customerName,
      soNo: m.order.docNo,
      soDate: m.order.docDate || todayIsoDate(),
      custPoNo: m.order.refNo || '',
      productName: m.line.itemName,
      valveCategory: safeLower(matchedItem?.category).includes('cast') ? 'CAST' : 'FORGED',
      prcType: 'REGULAR',
      mfgRoute: 'REGULAR',
      revisionNo: 'R0',
      qty: netShortage,
      completedQty: 0,
      rejectedQty: 0,
      pendingQcQty: 0,
      stageStockQty: netShortage,
      currentStage: 'Cutting',
      batchNo: `B-${prcNo.split('/').pop()}`,
      heatNo: '',
      orderValue: netShortage * (m.line.price || matchedItem?.price || 0),
      status: 'PLANNING',
      instruction: `Planned directly from Sales Order ${m.order.docNo}`,
      remark: '',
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
      'Plan PRC from Sales Order',
      prcNo
    );
    notify(`Created Production PRC ${prcNo} for ${m.line.itemName} (Qty ${netShortage})`, 'success');
  };

  const handleRaisePurchaseIndent = async (m: OrderMonitorLine) => {
    if (!salesRbac.canWritePurchase) {
      notify('Access denied: Purchase Write permission required to raise a Purchase Indent.', 'error');
      return;
    }
    const shortQty = Number(Math.max(0, m.pendingQty - m.stockQty - m.wipQty).toFixed(3));
    if (shortQty <= 0) {
      notify(
        `No net shortage to indent for ${m.line.itemName} on ${m.order.docNo} (covered by Stock + WIP).`,
        'info'
      );
      return;
    }
    const matchedItem = items.find((i) => safeLower(i.itemName) === safeLower(m.line.itemName));
    const isManufacturedParent =
      !matchedItem || matchedItem.itemType === 'FINISH_GOODS' || matchedItem.itemType === 'SEMI_FINISH';

    const pendingIndentsForSo = allPurchaseDocs.filter(
      (d) =>
        d.docType === 'INDENT' &&
        d.status === 'PENDING' &&
        safeLower(d.refNo) === safeLower(m.order.docNo)
    );
    const hasPendingIndentForComponent = (compName: string) =>
      pendingIndentsForSo.some(
        (d) =>
          safeLower(d.itemName) === safeLower(compName) ||
          parsePurchaseLineItems(d).some((ln) => safeLower(ln.itemName) === safeLower(compName))
      );

    const mrpRows = computeMrpRows(items, allPrcOrders, allPurchaseDocs, allStoreTxns, {
      salesDocs: allSalesDocs,
      dispatches: allDispatchRecords,
      bomDefinitions,
    });
    const mrpByName = new Map(mrpRows.map((r) => [safeLower(r.itemName), r]));

    let indentLines: PurchaseLineItem[] = [];
    let indentTitle = m.line.itemName;

    if (isManufacturedParent) {
      const seedPrc = { productName: m.line.itemName, qty: shortQty, currentStage: 'Cutting' } as PrcRecord;
      const bomMats = buildDefaultPrcMaterials(seedPrc, items, bomDefinitions);
      if (bomMats.length === 0) {
        notify(
          `No BOM defined for "${m.line.itemName}". Add Material BOM components in Item Detail Workbench before raising an RM Purchase Indent.`,
          'error'
        );
        return;
      }
      bomMats.forEach((mat, idx) => {
        if (hasPendingIndentForComponent(mat.itemName)) return;
        const compItem = items.find((i) => safeLower(i.itemName) === safeLower(mat.itemName));
        if (compItem?.itemType === 'FINISH_GOODS') return;
        const compMrp = mrpByName.get(safeLower(mat.itemName));
        const freeCoverage = compMrp
          ? compMrp.availableStock + compMrp.wipStock + compMrp.prGenerated + compMrp.pendingPo
          : Number(compItem?.stockQty || 0);
        const needForSo = Number((mat.qtyPerPc * shortQty).toFixed(3));
        const netCompNeed = compMrp
          ? Number(Math.max(compMrp.netShortage, Math.max(0, needForSo - freeCoverage)).toFixed(3))
          : Number(Math.max(0, needForSo - freeCoverage).toFixed(3));
        if (netCompNeed <= 0) return;
        const gst = compItem?.gstPercent ?? 18;
        const rate = compItem?.price || 0;
        indentLines.push({
          id: `so_${Date.now()}_${idx}`,
          itemCode: mat.itemCode || compItem?.itemCode || '',
          itemName: mat.itemName,
          itemType: compItem?.itemType || mat.itemType || 'RAW_MATERIAL',
          materialGrade: compItem?.materialGrade || '',
          hsnCode: compItem?.hsnCode || '',
          uom: mat.uom || compItem?.uom || 'NOS',
          qty: netCompNeed,
          receiveQty: 0,
          rate,
          discountPercent: 0,
          gstPercent: gst,
          deliveryDate: m.effectiveDeliveryDate || todayIsoDate(),
          shortClosed: false,
          remark: `BOM for ${m.line.itemName} (SO ${m.order.docNo})`,
        });
      });
      if (indentLines.length === 0) {
        notify(
          `All BOM materials for ${m.line.itemName} (${shortQty} qty) on ${m.order.docNo} are already covered by stock, WIP, or open Indents/POs.`,
          'info'
        );
        return;
      }
      indentTitle =
        indentLines.length === 1 ? indentLines[0].itemName : `${m.line.itemName} (BOM RM)`;
    } else {
      if (hasPendingIndentForComponent(m.line.itemName)) {
        notify(
          `Open Purchase Indent already exists for ${m.line.itemName} on ${m.order.docNo}.`,
          'info'
        );
        return;
      }
      const gst = m.line.gstPercent || matchedItem?.gstPercent || 18;
      const rate = matchedItem?.price || 0;
      const uom = m.line.uom || matchedItem?.uom || 'NOS';
      indentLines = [
        {
          id: `so_${Date.now()}`,
          itemCode: matchedItem?.itemCode || m.line.itemCode || '',
          itemName: m.line.itemName,
          itemType: matchedItem?.itemType || 'RAW_MATERIAL',
          materialGrade: m.line.materialGrade || matchedItem?.materialGrade || '',
          hsnCode: matchedItem?.hsnCode || m.line.hsnCode || '',
          uom,
          qty: shortQty,
          receiveQty: 0,
          rate,
          discountPercent: 0,
          gstPercent: gst,
          deliveryDate: m.effectiveDeliveryDate || todayIsoDate(),
          shortClosed: false,
          remark: `From Sales Order ${m.order.docNo}`,
        },
      ];
    }

    const docNo = nextPurchaseDocNo(allPurchaseDocs, 'INDENT', financialYear);
    const totalOrderQty = Number(indentLines.reduce((s, l) => s + l.qty, 0).toFixed(3));
    const subTotal = Number(indentLines.reduce((s, l) => s + l.qty * l.rate, 0).toFixed(2));
    const taxTotal = Number(
      indentLines.reduce((s, l) => s + l.qty * l.rate * (l.gstPercent / 100), 0).toFixed(2)
    );
    const avgRate = totalOrderQty > 0 ? Number((subTotal / totalOrderQty).toFixed(2)) : 0;

    await saveRecord(
      FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
      null,
      {
        docType: 'INDENT',
        docNo,
        docDate: todayIsoDate(),
        deliveryDate: m.effectiveDeliveryDate || todayIsoDate(),
        partyName: m.order.customerName,
        itemName: indentTitle,
        uom: indentLines[0].uom || 'NOS',
        orderQty: totalOrderQty,
        receiveQty: 0,
        pendingQty: totalOrderQty,
        rate: avgRate,
        discount: 0,
        cgstPercent: 9,
        sgstPercent: 9,
        igstPercent: 0,
        subTotal,
        netAmount: Number((subTotal + taxTotal).toFixed(2)),
        status: 'PENDING',
        refNo: m.order.docNo,
        lineItemsText: serializePurchaseLineItems(indentLines),
        remark: `BOM/Material shortage from Sales Order ${m.order.docNo} (${m.line.itemName})`.slice(0, 480),
      },
      'Raise Purchase Indent from Sales',
      docNo
    );
    notify(
      `Raised Purchase Indent ${docNo} for ${indentLines.length} BOM/RM item(s) (Qty ${totalOrderQty})`,
      'success'
    );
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
      qcRecords,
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
    await deleteRecord(FIRESTORE_COLLECTIONS.DISPATCHES, p.id, 'Sales Packing', p.dispatchNo);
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
      qcRecords,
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
      'Delivery Challan',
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
    const { id: dcId, memberUids: _m, createdBy: _c, ...dcRest } = podModalDc;
    const validation = validateDispatchSave({
      dsp: { ...podModalDc, boxDetailsText: nextBoxText, status: nextStatus },
      existingDispatches: allDispatchRecords,
      allSalesDocs,
      items,
      prcs: allPrcOrders,
      qcRecords,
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
    if (savedId && dc.id && (isAdmin || canModify)) {
      const { id: _id, memberUids: _m, createdBy: _c, ...dcRest } = dc;
      await saveRecord(
        FIRESTORE_COLLECTIONS.DISPATCHES,
        dc.id,
        { ...dcRest, invoiceNo: finalVoucher.voucherNo },
        'Packing & Dispatch',
        dc.dispatchNo
      ).catch(() => {});
    }
  };

  const handleExportCurrentTab = () => {
    if (activeTab === 'ENQUIRY') {
      exportRowsToCsv(
        'GVPL_Sales_Enquiries',
        ['Enq No', 'Date', 'Customer', 'Items', 'Feasibility', 'Status'],
        filteredEnquiries.map((e) => [
          e.docNo,
          e.docDate,
          e.customerName,
          parseSalesLines(e.itemsJson).map((l) => `${l.itemName} (${l.qty})`).join('; '),
          e.feasibleStatus,
          e.status,
        ])
      );
    } else if (activeTab === 'QUOTATION') {
      exportRowsToCsv(
        'GVPL_Sales_Quotations',
        ['Quo No', 'Rev', 'Date', 'Customer', 'GSTIN', 'Currency', 'Net Amount', 'Status'],
        filteredQuotations.map((q) => [q.docNo, q.revNo, q.docDate, q.customerName, q.customerGstin, q.currency, q.netAmount, q.status])
      );
    } else if (activeTab === 'ORDER') {
      exportRowsToCsv(
        'GVPL_Sales_Orders',
        ['SO No', 'Date', 'Customer', 'Cust PO', 'Delivery Date', 'GST Type', 'Net Amount', 'Status'],
        filteredOrders.map((o) => [o.docNo, o.docDate, o.customerName, o.refNo, o.deliveryDate, o.gstType, o.netAmount, o.status])
      );
    } else if (activeTab === 'PACKING') {
      exportRowsToCsv(
        'GVPL_Sales_Packing',
        ['Packing No', 'Date', 'SO No', 'Product', 'Standard', 'Qty/Box', 'Boxes', 'Total Qty', 'Status'],
        filteredPackings.map((p) => [p.dispatchNo, p.dispatchDate, p.soNo, p.productName || '', p.packingStandard || '', p.qtyPerBox || 0, p.boxCount, p.totalQty, p.status])
      );
    } else if (activeTab === 'CHALLAN') {
      exportRowsToCsv(
        'GVPL_Delivery_Challans',
        ['DC No', 'Date', 'SO No', 'Customer', 'PO No', 'Transport', 'Vehicle', 'Total Qty', 'Status'],
        filteredChallans.map((c) => [c.dispatchNo, c.dispatchDate, c.soNo, c.customerName, c.poNo || '', c.transportName, c.vehicleNo, c.totalQty, c.status])
      );
    } else {
      exportRowsToCsv(
        'GVPL_Order_Monitoring',
        ['SO No', 'Date', 'Customer', 'Cust PO', 'Finish Goods', 'Stock', 'Order Qty', 'WIP Qty', 'Dispatched', 'Pending', 'Delivery Date', 'Due Days'],
        filteredMonitor.map((m) => [
          m.order.docNo,
          m.order.docDate,
          m.order.customerName,
          m.order.refNo,
          m.line.itemName,
          m.stockQty,
          m.orderQty,
          m.wipQty,
          m.dispatchQty,
          m.pendingQty,
          m.effectiveDeliveryDate,
          m.dueDays ?? '',
        ])
      );
    }
    notify('Exported CSV register', 'success');
  };

  const primaryAddAction = () => {
    if (activeTab === 'ENQUIRY') {
      setEditingDoc(null);
      setDocModalMode('ENQUIRY');
    } else if (activeTab === 'QUOTATION') {
      setEditingDoc(null);
      setDocModalMode('QUOTATION');
    } else if (activeTab === 'ORDER' || activeTab === 'MONITOR') {
      setEditingDoc(null);
      setDocModalMode('SALES_ORDER');
    } else if (activeTab === 'PACKING') {
      setEditingPacking(null);
      setPackingModalOpen(true);
    } else if (activeTab === 'CHALLAN') {
      setEditingChallan(null);
      setChallanModalOpen(true);
    } else if (activeTab === 'CRM_FOLLOWUP' || activeTab === 'WARRANTY_SERVICE') {
      setCrmAddTrigger((c) => c + 1);
    }
  };

  const tabs: { key: SalesTab; label: string; count: number; icon: React.ReactNode }[] = [
    { key: 'ENQUIRY', label: 'Sales Enquiry', count: enquiries.length, icon: <ClipboardList className="w-3.5 h-3.5" /> },
    { key: 'QUOTATION', label: 'Sales Quotation', count: quotations.length, icon: <FileText className="w-3.5 h-3.5" /> },
    { key: 'ORDER', label: 'Sales Order', count: orders.length, icon: <ShoppingCart className="w-3.5 h-3.5" /> },
    { key: 'PACKING', label: 'Packing', count: packings.length, icon: <Box className="w-3.5 h-3.5" /> },
    { key: 'CHALLAN', label: 'Delivery Challan', count: challans.length, icon: <Truck className="w-3.5 h-3.5" /> },
    { key: 'MONITOR', label: 'Order Monitoring', count: monitorLines.length, icon: <BarChart3 className="w-3.5 h-3.5" /> },
    { key: 'CRM_FOLLOWUP', label: 'CRM Pipeline', count: crmServiceRecords.filter((r) => r.recordType === 'CRM_FOLLOWUP').length, icon: <ClipboardList className="w-3.5 h-3.5" /> },
    { key: 'WARRANTY_SERVICE', label: 'Warranty & AMC', count: crmServiceRecords.filter((r) => r.recordType === 'WARRANTY_SERVICE').length, icon: <CheckCircle2 className="w-3.5 h-3.5" /> },
  ];

  const subStatuses: { value: string; label: string }[] =
    activeTab === 'ENQUIRY'
      ? [
          { value: 'ALL', label: 'All' },
          { value: 'PENDING', label: 'Pending' },
          { value: 'COMPLETED', label: 'Completed' },
          { value: 'REGRETTED', label: 'Regretted' },
        ]
      : activeTab === 'QUOTATION'
        ? [
            { value: 'ALL', label: 'All' },
            { value: 'PENDING', label: 'Pending' },
            { value: 'APPROVED', label: 'Approved' },
            { value: 'COMPLETED', label: 'Completed' },
            { value: 'CANCELLED', label: 'Cancelled' },
          ]
        : activeTab === 'ORDER'
          ? [
              { value: 'ALL', label: 'All' },
              { value: 'PENDING', label: 'Pending' },
              { value: 'APPROVED', label: 'Approved' },
              { value: 'COMPLETED', label: 'Completed' },
              { value: 'SHORT_CLOSED', label: 'Short Closed' },
            ]
          : activeTab === 'PACKING'
            ? [
                { value: 'ALL', label: 'All' },
                { value: 'PACKED', label: 'Packed' },
                { value: 'COMPLETED', label: 'Completed' },
              ]
            : activeTab === 'CHALLAN'
              ? [
                  { value: 'ALL', label: 'All' },
                  { value: 'DISPATCHED', label: 'Dispatched' },
                  { value: 'READY', label: 'Ready' },
                  { value: 'COMPLETED', label: 'Completed' },
                ]
              : [];

  return (
    <div className="space-y-4">
      {/* KPI Overview */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <KpiCard
          title="Open Enquiries & Quotations"
          value={`${enquiries.filter((e) => e.status === 'PENDING').length} / ${quotations.filter((q) => q.status === 'PENDING').length}`}
          subtitle="Pending feasibility & customer approval"
          icon={<FileText className="w-4 h-4" />}
          onClick={() => switchTab('QUOTATION')}
        />
        <KpiCard
          title="Active Sales Order Book"
          value={`INR ${(openOrderValue / 100000).toFixed(2)}L`}
          subtitle={`${orders.filter((o) => o.status !== 'COMPLETED' && o.status !== 'SHORT_CLOSED').length} open orders in FY ${fyShort}`}
          icon={<ShoppingCart className="w-4 h-4" />}
          onClick={() => switchTab('ORDER')}
        />
        <KpiCard
          title="Overdue Order Lines"
          value={overdueCount}
          subtitle="Past target delivery with pending qty"
          icon={<BarChart3 className="w-4 h-4" />}
          onClick={() => {
            switchTab('MONITOR');
            setOverdueOnly(true);
          }}
        />
        <KpiCard
          title="Packings & Delivery Challans"
          value={`${packings.length} / ${challans.length}`}
          subtitle="Live FG stock & order fulfillment synced"
          icon={<Truck className="w-4 h-4" />}
          onClick={() => switchTab('CHALLAN')}
        />
      </div>

      {/* Main Module Navigation Tabs */}
      <div className="flex flex-wrap items-center gap-1.5 border-b border-[var(--gvpl-border)] pb-2.5">
        {tabs.map((t) => {
          const active = activeTab === t.key;
          return (
            <button
              key={t.key}
              type="button"
              onClick={() => switchTab(t.key)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold transition border ${
                active
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              {t.icon}
              <span>{t.label}</span>
              <span
                className={`px-1.5 py-0.5 rounded text-[10px] font-mono ${
                  active ? 'bg-white/20 text-white' : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-meta)]'
                }`}
              >
                {t.count}
              </span>
            </button>
          );
        })}
      </div>

      {/* Toolbar: Status Sub-Tabs + Search + Actions */}
      <div className="flex flex-wrap items-center justify-between gap-2.5">
        <div className="flex flex-wrap items-center gap-1.5">
          {subStatuses.map((s) => (
            <button
              key={s.value}
              type="button"
              onClick={() => setStatusFilter(s.value)}
              className={`px-2.5 py-1 rounded-md text-xs font-semibold border transition ${
                statusFilter === s.value
                  ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {s.label}
            </button>
          ))}
          {activeTab === 'MONITOR' && (
            <button
              type="button"
              onClick={() => setOverdueOnly((v) => !v)}
              className={`px-2.5 py-1 rounded-md text-xs font-semibold border transition ${
                overdueOnly
                  ? 'bg-rose-600 text-white border-rose-600'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {overdueOnly ? 'Showing Overdue Only' : 'Filter Overdue Only'}
            </button>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)]" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search doc no, customer, item..."
              className="pl-8 pr-3 py-1.5 w-56 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs text-[var(--gvpl-text)]"
            />
          </div>
          <button
            type="button"
            onClick={handleExportCurrentTab}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
          >
            <Download className="w-3.5 h-3.5" /> CSV
          </button>
          {activeTab === 'MONITOR' && (
            <button
              type="button"
              onClick={() => {
                if (!openOfficialOrderMonitoringPrint(filteredMonitor, fyShort, companyInfo)) {
                  notify('Print popup was blocked by browser. Allow popups to print PDF.', 'error');
                }
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
            >
              <Printer className="w-3.5 h-3.5" /> Print Register
            </button>
          )}
          {canWrite && (
            <button
              type="button"
              onClick={primaryAddAction}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
            >
              <Plus className="w-3.5 h-3.5" />
              {activeTab === 'ENQUIRY'
                ? 'New Enquiry'
                : activeTab === 'QUOTATION'
                  ? 'New Quotation'
                  : activeTab === 'PACKING'
                    ? 'New Packing'
                    : activeTab === 'CHALLAN'
                      ? 'New Delivery Challan'
                      : activeTab === 'CRM_FOLLOWUP'
                        ? 'New Lead'
                        : activeTab === 'WARRANTY_SERVICE'
                          ? 'New Warranty'
                          : 'New Sales Order'}
            </button>
          )}
        </div>
      </div>

      <ErrorBoundary
        compact
        resetKey={activeTab}
        moduleName={`Sales: ${activeTab}`}
        onResetSubTab={() => switchTab('ORDER')}
        resetSubTabLabel="Switch to Sales Orders"
        onResetToDashboard={() => setDestination('DASHBOARD')}
      >
      {/* TAB 1: SALES ENQUIRY */}
      {activeTab === 'ENQUIRY' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-3 py-2.5 text-left">Enquiry No.</th>
                <th className="px-3 py-2.5 text-left">Date</th>
                <th className="px-3 py-2.5 text-left">Customer</th>
                <th className="px-3 py-2.5 text-left">Finish Goods &amp; MOQ</th>
                <th className="px-3 py-2.5 text-center">Feasibility</th>
                <th className="px-3 py-2.5 text-center">Status</th>
                <th className="px-3 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredEnquiries.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Sales Enquiries found. Click "+ New Enquiry" to log a customer RFQ.
                  </td>
                </tr>
              ) : (
                filteredEnquiries.map((e) => {
                  const lines = parseSalesLines(e.itemsJson);
                  return (
                    <tr key={e.id} className="hover:bg-[var(--gvpl-header)]/50">
                      <td className="px-3 py-2.5 font-mono font-bold text-[var(--gvpl-accent)]">{e.docNo}</td>
                      <td className="px-3 py-2.5 font-mono">{e.docDate}</td>
                      <td className="px-3 py-2.5 font-semibold">{e.customerName}</td>
                      <td className="px-3 py-2.5">
                        {lines.slice(0, 2).map((l, i) => (
                          <div key={i} className="truncate max-w-xs">
                            {l.itemName} <span className="font-mono text-[var(--gvpl-text-meta)]">({l.qty} {l.uom})</span>
                          </div>
                        ))}
                        {lines.length > 2 && <span className="text-[11px] text-[var(--gvpl-accent)]">+{lines.length - 2} more</span>}
                      </td>
                      <td className="px-3 py-2.5 text-center"><StatusBadge label={e.feasibleStatus} /></td>
                      <td className="px-3 py-2.5 text-center">
                        <div className="inline-flex flex-wrap items-center justify-center gap-1">
                          <StatusBadge label={e.status} />
                          {isClosedSalesDocStatus(e.status) && (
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
                                id: 'quote-enq',
                                label: 'Convert Enquiry to Sales Quotation',
                                shortLabel: 'Quote',
                                icon: <ArrowRight className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-blue-50 text-blue-700 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-300',
                                hidden: !(canWrite && !isClosedSalesDocStatus(e.status)),
                                onClick: () => handleConvertEnquiryToQuotation(e),
                              },
                              {
                                id: 'edit-enq',
                                label: isClosedSalesDocStatus(e.status) ? 'Admin Override Edit' : 'Edit Enquiry',
                                icon: <Edit2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !((canModify || canModifyNpd) && (!isClosedSalesDocStatus(e.status) || isAdmin)),
                                onClick: () => {
                                  setEditingDoc(e);
                                  setDocModalMode('ENQUIRY');
                                },
                              },
                              {
                                id: 'reverse-enq',
                                label: 'Reverse Stage',
                                shortLabel: 'Reverse',
                                title: `Reverse ${e.docNo} stage back to PENDING`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                tone: 'warning',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !((canModify || canModifyNpd) && e.status !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.SALES_DOCS, e.id, 'Sales Enquiry', e.docNo),
                              },
                              {
                                id: 'delete-enq',
                                label: isClosedSalesDocStatus(e.status) ? 'Admin Override Delete' : 'Delete Enquiry',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                tone: 'danger',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !(canDelete && (!isClosedSalesDocStatus(e.status) || isAdmin)),
                                onClick: () => void handleDeleteSalesDoc(e, 'Sales Enquiry'),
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

      {/* TAB 2: SALES QUOTATION */}
      {activeTab === 'QUOTATION' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-3 py-2.5 text-left">Quotation No.</th>
                <th className="px-3 py-2.5 text-center">Rev.</th>
                <th className="px-3 py-2.5 text-left">Date</th>
                <th className="px-3 py-2.5 text-left">Customer</th>
                <th className="px-3 py-2.5 text-left">Items</th>
                <th className="px-3 py-2.5 text-right">Net Amount</th>
                <th className="px-3 py-2.5 text-center">Status</th>
                <th className="px-3 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredQuotations.length === 0 ? (
                <tr>
                  <td colSpan={8} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Sales Quotations found. Create a new quotation or convert an enquiry.
                  </td>
                </tr>
              ) : (
                filteredQuotations.map((q) => {
                  const lines = parseSalesLines(q.itemsJson);
                  const customer = parties.find((p) => safeLower(p.companyName) === safeLower(q.customerName)) || null;
                  return (
                    <tr key={q.id} className="hover:bg-[var(--gvpl-header)]/50">
                      <td className="px-3 py-2.5 font-mono font-bold text-[var(--gvpl-accent)]">{q.docNo}</td>
                      <td className="px-3 py-2.5 text-center font-mono">{q.revNo || '00'}</td>
                      <td className="px-3 py-2.5 font-mono">{q.docDate}</td>
                      <td className="px-3 py-2.5">
                        <div className="font-semibold">{q.customerName}</div>
                        {q.customerGstin && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{q.customerGstin}</div>}
                      </td>
                      <td className="px-3 py-2.5">
                        {lines[0]?.itemName || '-'} {lines.length > 1 ? `(+${lines.length - 1})` : ''}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono font-bold">
                        {q.currency} {Number(q.netAmount || 0).toFixed(2)}
                      </td>
                      <td className="px-3 py-2.5 text-center">
                        <div className="inline-flex flex-wrap items-center justify-center gap-1">
                          <StatusBadge label={q.status} />
                          {isClosedSalesDocStatus(q.status) && (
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
                                id: 'approve-sq',
                                label: 'Approve Quotation',
                                icon: <CheckCircle2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                hidden: !(canModify && q.status === 'PENDING'),
                                onClick: () => handleQuickStatusUpdate(q, 'APPROVED', 'Approve Quotation'),
                              },
                              {
                                id: 'revise-sq',
                                label: 'Create Next Revision',
                                icon: <Copy className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-indigo-600 hover:bg-indigo-50 dark:hover:bg-indigo-950/40',
                                hidden: !canWrite,
                                onClick: () => handleReviseQuotation(q),
                              },
                              {
                                id: 'so-sq',
                                label: 'Convert to Sales Order',
                                shortLabel: 'SO',
                                icon: <ArrowRight className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-950/60 dark:text-emerald-300',
                                hidden: !(canWrite && q.status !== 'CANCELLED'),
                                onClick: () => handleConvertQuotationToOrder(q),
                              },
                              {
                                id: 'print-sq',
                                label: 'Print Official GVPL Quotation PDF',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]',
                                onClick: () => {
                                  if (!openOfficialSalesQuotationPrint(q, companyInfo, customer)) {
                                    notify('Print popup was blocked by browser. Allow popups to print PDF.', 'error');
                                  }
                                },
                              },
                              {
                                id: 'wa-sq',
                                label: 'Share Quotation on WhatsApp',
                                icon: <MessageCircle className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                onClick: () =>
                                  openWhatsAppShare(
                                    customer?.mobile,
                                    `GHANSHYAM VALVES PVT LTD - QUOTATION\nQuotation No: ${q.docNo} (Rev ${q.revNo || '00'}) | Date: ${q.docDate}\nCustomer: ${q.customerName}\nTotal: ${q.currency} ${Number(q.netAmount || 0).toFixed(2)}\nStatus: ${q.status}`
                                  ),
                              },
                              {
                                id: 'mail-sq',
                                label: 'Email Quotation',
                                icon: <Mail className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-sky-600 hover:bg-sky-50 dark:hover:bg-sky-950/40',
                                onClick: () =>
                                  openEmailShare(
                                    customer?.email,
                                    `Sales Quotation ${q.docNo} - GVPL`,
                                    `Dear ${q.customerName},\n\nPlease find Sales Quotation ${q.docNo} (Rev ${q.revNo || '00'}) dated ${q.docDate}.\nTotal Value: ${q.currency} ${Number(q.netAmount || 0).toFixed(2)}\n\nRegards,\nGhanshyam Valves Private Limited`
                                  ),
                              },
                              {
                                id: 'edit-sq',
                                label: isClosedSalesDocStatus(q.status) ? 'Admin Override Edit' : 'Edit Quotation',
                                icon: <Edit2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !(canModify && (!isClosedSalesDocStatus(q.status) || isAdmin)),
                                onClick: () => {
                                  setEditingDoc(q);
                                  setDocModalMode('QUOTATION');
                                },
                              },
                              {
                                id: 'reverse-sq',
                                label: 'Reverse Stage',
                                shortLabel: 'Reverse',
                                title: `Reverse ${q.docNo} stage back to PENDING`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                tone: 'warning',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !(canModify && q.status !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.SALES_DOCS, q.id, 'Sales Quotation', q.docNo),
                              },
                              {
                                id: 'delete-sq',
                                label: isClosedSalesDocStatus(q.status) ? 'Admin Override Delete' : 'Delete Quotation',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                tone: 'danger',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !(canDelete && (!isClosedSalesDocStatus(q.status) || isAdmin)),
                                onClick: () => void handleDeleteSalesDoc(q, 'Sales Quotation'),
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

      {/* TAB 3: SALES ORDER */}
      {activeTab === 'ORDER' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-3 py-2.5 text-left">SO No.</th>
                <th className="px-3 py-2.5 text-left">Date</th>
                <th className="px-3 py-2.5 text-left">Customer &amp; PO</th>
                <th className="px-3 py-2.5 text-left">Items</th>
                <th className="px-3 py-2.5 text-left">360° Progress</th>
                <th className="px-3 py-2.5 text-center">Delivery</th>
                <th className="px-3 py-2.5 text-right">Net Value</th>
                <th className="px-3 py-2.5 text-center">Status</th>
                <th className="px-3 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredOrders.length === 0 ? (
                <tr>
                  <td colSpan={9} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Sales Orders found. Click "+ New Sales Order" or import an approved Quotation.
                  </td>
                </tr>
              ) : (
                filteredOrders.map((o) => {
                  const lines = parseSalesLines(o.itemsJson);
                  const customer = parties.find((p) => safeLower(p.companyName) === safeLower(o.customerName)) || null;
                  const ibrLine = lines.find((ln) => evaluateSalesOrderLineIbr(o, ln, lines, items));
                  return (
                    <tr key={o.id} className="hover:bg-[var(--gvpl-header)]/50">
                      <td className="px-3 py-2.5 font-mono font-bold text-[var(--gvpl-accent)]">{o.docNo}</td>
                      <td className="px-3 py-2.5 font-mono">{o.docDate}</td>
                      <td className="px-3 py-2.5">
                        <div className="font-semibold">{o.customerName}</div>
                        <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                          PO: {o.refNo || '-'} {o.refDate ? `(${o.refDate})` : ''}
                        </div>
                      </td>
                      <td className="px-3 py-2.5">
                        <div>{lines[0]?.itemName || '-'} {lines.length > 1 ? `(+${lines.length - 1})` : ''}</div>
                        {(() => {
                          if (!ibrLine) return null;
                          const match = matchIbrForOrderLine(ibrLine.itemName, o.customerName, Number(ibrLine.qty || 0), ibrMtcs);
                          const toneCls =
                            match.statusTone === 'SUCCESS'
                              ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                              : match.statusTone === 'WARNING'
                              ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/30'
                              : 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/30';
                          return (
                            <div className="mt-1 flex flex-wrap items-center gap-1">
                              <span className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded border text-[10px] font-semibold ${toneCls}`}>
                                <Flame className="w-2.5 h-2.5" />
                                IBR Forging {match.spec.calculatedForgingMm}mm • Avail: {match.totalAvailable} ({match.primaryMtcNo})
                              </span>
                              <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                                {match.primaryOwnerLabel} • {match.primaryCustodyLabel}
                              </span>
                            </div>
                          );
                        })()}
                      </td>
                      <td className="px-3 py-2.5">
                        {(() => {
                          const d360 = buildSalesOrder360Dossier({
                            order: o,
                            storeTxns: allStoreTxns,
                            prcs: allPrcOrders,
                            outsourceChallans: allOutsourceChallans,
                            qcRecords: allQcRecords,
                            valveSerials: allValveSerials,
                            dispatches: allDispatchRecords,
                            financeVouchers: allFinanceVouchers,
                          });
                          return (
                            <button
                              type="button"
                              data-testid={`so_360_btn_${o.docNo}`}
                              onClick={() => setCockpitDossier(d360)}
                              className="w-full text-left hover:opacity-85"
                            >
                              <WeightedOrderProgressBar
                                pct={d360.breakdown.weightedPct}
                                bottleneckLabel={d360.bottleneckLabel}
                                bottleneckTone={d360.bottleneckTone}
                                compact
                              />
                              {o.serialSummary && (
                                <div className="text-[10px] font-mono text-[var(--gvpl-muted)] mt-0.5 truncate max-w-[170px]">
                                  SN: {o.serialSummary}
                                </div>
                              )}
                            </button>
                          );
                        })()}
                      </td>
                      <td className="px-3 py-2.5 text-center font-mono">{o.deliveryDate || '-'}</td>
                      <td className="px-3 py-2.5 text-right font-mono font-bold">
                        {o.currency} {computeSalesDocTotals(o).netAmount.toFixed(2)}
                      </td>
                      <td className="px-3 py-2.5 text-center">
                        <div className="inline-flex flex-wrap items-center justify-center gap-1">
                          <StatusBadge label={o.status} />
                          {isClosedSalesDocStatus(o.status) && (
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
                                id: 'cockpit-360',
                                label: 'Open 360° Order Cockpit',
                                shortLabel: '360°',
                                icon: <BarChart3 className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-blue-50 text-blue-700 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-300',
                                onClick: () =>
                                  setCockpitDossier(
                                    buildSalesOrder360Dossier({
                                      order: o,
                                      storeTxns: allStoreTxns,
                                      prcs: allPrcOrders,
                                      outsourceChallans: allOutsourceChallans,
                                      qcRecords: allQcRecords,
                                      valveSerials: allValveSerials,
                                      dispatches: allDispatchRecords,
                                      financeVouchers: allFinanceVouchers,
                                    })
                                  ),
                              },
                              {
                                id: 'ibr-so',
                                label: 'Check IBR Forging Stock & Allocate MTC',
                                shortLabel: 'IBR',
                                icon: <Flame className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:text-indigo-300',
                                hidden: !ibrLine,
                                onClick: () => {
                                  if (!ibrLine) return;
                                  navigateToIbr({
                                    targetTab: 'ORDERS',
                                    clientName: o.customerName,
                                    orderNo: o.docNo,
                                    poNo: o.refNo || '',
                                    poDate: o.refDate || o.docDate,
                                    description: ibrLine.itemName || '',
                                    qty: Number(ibrLine.qty || 0),
                                    sourceModule: 'SALES_ORDER',
                                  });
                                },
                              },
                              {
                                id: 'approve-so',
                                label: 'Approve Sales Order',
                                icon: <CheckCircle2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                hidden: !(canModify && o.status === 'PENDING'),
                                onClick: () => handleQuickStatusUpdate(o, 'APPROVED', 'Approve Sales Order'),
                              },
                              {
                                id: 'short-close-so',
                                label: 'Short Close Order',
                                icon: <XCircle className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !(canModify && o.status !== 'COMPLETED' && o.status !== 'SHORT_CLOSED'),
                                onClick: () => handleQuickStatusUpdate(o, 'SHORT_CLOSED', 'Short Close Order'),
                              },
                              {
                                id: 'print-so',
                                label: 'Print Official GVPL Sales Order PDF',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]',
                                onClick: () => {
                                  if (!openOfficialSalesOrderPrint(o, companyInfo, customer)) {
                                    notify('Print popup was blocked by browser. Allow popups to print PDF.', 'error');
                                  }
                                },
                              },
                              {
                                id: 'wa-so',
                                label: 'Share Sales Order via WhatsApp',
                                icon: <MessageCircle className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-emerald-600 hover:bg-emerald-50 dark:hover:bg-emerald-950/40',
                                onClick: () => {
                                  const msg = `GHANSHYAM VALVES PVT LTD - SALES ORDER\nSO No: ${o.docNo} | Date: ${o.docDate}\nCustomer: ${o.customerName}\nPO Ref: ${o.refNo || '-'}\nDelivery: ${o.deliveryDate || '-'}\nTotal: ${o.currency} ${Number(o.netAmount || 0).toFixed(2)}\nStatus: ${o.status}`;
                                  openWhatsAppShare(customer?.mobile, msg);
                                },
                              },
                              {
                                id: 'mail-so',
                                label: 'Share Sales Order via Email',
                                icon: <Mail className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-sky-600 hover:bg-sky-50 dark:hover:bg-sky-950/40',
                                onClick: () => {
                                  const body = `Dear ${o.customerName},\n\nThank you for your order. Please find Sales Order confirmation details:\nSO No: ${o.docNo} (${o.docDate})\nCustomer PO: ${o.refNo || '-'}\nDelivery Date: ${o.deliveryDate || '-'}\nNet Amount: ${o.currency} ${Number(o.netAmount || 0).toFixed(2)}\n\nRegards,\nGhanshyam Valves Private Limited`;
                                  openEmailShare(customer?.email, `Sales Order Confirmation ${o.docNo}`, body);
                                },
                              },
                              {
                                id: 'edit-so',
                                label: isClosedSalesDocStatus(o.status) ? 'Admin Override Edit' : 'Edit Sales Order',
                                icon: <Edit2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !(canModify && (!isClosedSalesDocStatus(o.status) || isAdmin)),
                                onClick: () => {
                                  setEditingDoc(o);
                                  setDocModalMode('SALES_ORDER');
                                },
                              },
                              {
                                id: 'reverse-so',
                                label: 'Reverse Stage',
                                shortLabel: 'Reverse',
                                title: `Reverse ${o.docNo} stage to previous status`,
                                icon: <RotateCcw className="w-3.5 h-3.5" />,
                                group: 'reverse',
                                tone: 'warning',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !(canModify && o.status !== 'PENDING'),
                                onClick: () =>
                                  void reverseWorkflowRecord(FIRESTORE_COLLECTIONS.SALES_DOCS, o.id, 'Sales Order', o.docNo),
                              },
                              {
                                id: 'delete-so',
                                label: isClosedSalesDocStatus(o.status) ? 'Admin Override Delete' : 'Delete Sales Order',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                tone: 'danger',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !(canDelete && (!isClosedSalesDocStatus(o.status) || isAdmin)),
                                onClick: () => void handleDeleteSalesDoc(o, 'Sales Order'),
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

      {/* TAB 4: PACKING */}
      {activeTab === 'PACKING' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-3 py-2.5 text-left">Packing No.</th>
                <th className="px-3 py-2.5 text-left">Date</th>
                <th className="px-3 py-2.5 text-left">SO / Customer</th>
                <th className="px-3 py-2.5 text-left">Finish Goods</th>
                <th className="px-3 py-2.5 text-left">Standard</th>
                <th className="px-3 py-2.5 text-right">Qty/Box × Boxes</th>
                <th className="px-3 py-2.5 text-right">Total Qty</th>
                <th className="px-3 py-2.5 text-center">Status</th>
                <th className="px-3 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredPackings.length === 0 ? (
                <tr>
                  <td colSpan={9} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Packing entries yet. Click "+ New Packing" to pack Finish Goods from live batch stock.
                  </td>
                </tr>
              ) : (
                filteredPackings.map((p) => {
                  const customer = parties.find((pt) => safeLower(pt.companyName) === safeLower(p.customerName)) || null;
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
                        {p.soNo && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{p.soNo}</div>}
                      </td>
                      <td className="px-3 py-2.5 font-medium">{p.productName || p.packingMaterial || '-'}</td>
                      <td className="px-3 py-2.5">{p.packingStandard || '-'}</td>
                      <td className="px-3 py-2.5 text-right font-mono">
                        {p.qtyPerBox || '-'} × {p.boxCount}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono">
                        <div className="font-bold">{cons.packedQty.toFixed(2)}</div>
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
                                id: 'create-dc-from-pk',
                                label: fullyDispatched ? 'Dispatched' : 'Create Delivery Challan from remaining Packing qty',
                                shortLabel: fullyDispatched ? 'Dispatched' : 'Create DC',
                                icon: <Truck className="w-3 h-3" />,
                                disabled: fullyDispatched,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 disabled:opacity-40 dark:bg-emerald-950/60 dark:text-emerald-300',
                                hidden: !(canWrite && p.status !== 'CANCELLED'),
                                onClick: () => {
                                  const dispAll = allDispatchRecords.length > 0 ? allDispatchRecords : dispatches;
                                  const prcAll = allPrcOrders.length > 0 ? allPrcOrders : prcs;
                                  const { prefill, consumption } = buildChallanPrefillFromPacking({
                                    packing: p,
                                    allDispatches: dispAll,
                                    allSalesDocs,
                                    items,
                                    prcs: prcAll,
                                  });
                                  if (consumption.remainingQty <= 0) {
                                    notify(`Packing Slip ${p.dispatchNo} is already fully dispatched.`, 'error');
                                    return;
                                  }
                                  const cleanCustomer =
                                    p.customerName === 'SELF STOCK' || p.customerName === 'FG Store Stock'
                                      ? prefill.customerName || ''
                                      : p.customerName;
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
                                    prcNo: prefill.prcNo || p.prcNo || '',
                                    customerName: cleanCustomer === 'SELF STOCK' || cleanCustomer === 'FG Store Stock' ? '' : cleanCustomer,
                                    customerGstin: matchedCust?.gstin || prefill.customerGstin || '',
                                    poNo: prefill.poNo || '',
                                    poDate: prefill.poDate || '',
                                    shipTo: matchedCust ? [matchedCust.address, matchedCust.city].filter(Boolean).join(', ') : prefill.shipTo || '',
                                    invoiceNo: '',
                                    productName: prefill.productName || p.productName || '',
                                    packingMaterial: prefill.packingMaterial || p.packingMaterial || '',
                                    packingStandard: prefill.packingStandard || p.packingStandard || '',
                                    qtyPerBox: prefill.qtyPerBox || p.qtyPerBox || 0,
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
                                    remark: prefill.remark || `From Packing ${p.dispatchNo}`,
                                  });
                                  setChallanModalOpen(true);
                                },
                              },
                              {
                                id: 'print-pk',
                                label: 'Print Official Packing List PDF',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]',
                                onClick: () => {
                                  if (!openOfficialPackingListPrint(p, companyInfo, customer)) {
                                    notify('Print popup was blocked by browser. Allow popups to print Official Packing List PDF.', 'error');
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

      {/* TAB 5: DELIVERY CHALLAN */}
      {activeTab === 'CHALLAN' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-3 py-2.5 text-left">DC No.</th>
                <th className="px-3 py-2.5 text-left">Date</th>
                <th className="px-3 py-2.5 text-left">Customer &amp; SO</th>
                <th className="px-3 py-2.5 text-left">PO No.</th>
                <th className="px-3 py-2.5 text-left">Transport / Vehicle</th>
                <th className="px-3 py-2.5 text-right">Dispatched Qty</th>
                <th className="px-3 py-2.5 text-center">Status &amp; POD</th>
                <th className="px-3 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredChallans.length === 0 ? (
                <tr>
                  <td colSpan={8} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Delivery Challans found. Click "+ New Delivery Challan" and import a Sales Order.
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
                        {meta.packingNo && (
                          <div className="text-[10px] font-mono text-indigo-600 dark:text-indigo-300">PK: {meta.packingNo}</div>
                        )}
                      </td>
                      <td className="px-3 py-2.5 font-mono">{c.dispatchDate}</td>
                      <td className="px-3 py-2.5">
                        <div className="font-semibold">{c.customerName}</div>
                        {c.soNo && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">SO: {c.soNo}</div>}
                        {c.photoProofDataUrl && (
                          <div className="mt-1">
                            <DriveRowAttachmentChip value={c.photoProofDataUrl} />
                          </div>
                        )}
                      </td>
                      <td className="px-3 py-2.5 font-mono">{c.poNo || '-'}</td>
                      <td className="px-3 py-2.5">
                        <div>{c.transportName || '-'}</div>
                        {c.vehicleNo && <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{c.vehicleNo}</div>}
                        {meta.ewayBillNo && (
                          <div className="text-[10px] font-mono text-emerald-700 dark:text-emerald-300">EWB: {meta.ewayBillNo}</div>
                        )}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono font-bold">{Number(c.totalQty || 0).toFixed(2)}</td>
                      <td className="px-3 py-2.5 text-center">
                        <div className="inline-flex flex-wrap items-center justify-center gap-1">
                          <StatusBadge label={c.status} />
                          {meta.podStatus !== 'PENDING' && (
                            <span className="px-1.5 py-0.5 rounded text-[10px] font-bold bg-sky-500/15 text-sky-700 dark:text-sky-300 border border-sky-500/30">
                              POD: {meta.podStatus}
                            </span>
                          )}
                          {invNo && (
                            <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-indigo-500/15 text-indigo-700 dark:text-indigo-300 border border-indigo-500/30">
                              Inv: {invNo}
                            </span>
                          )}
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
                                shortLabel: 'Invoice',
                                icon: <ReceiptText className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:text-indigo-300',
                                hidden: !(!invNo && c.status !== 'CANCELLED' && (canWriteAccounts || isAdmin)),
                                onClick: () => void handleCreateInvoiceFromDc(c),
                              },
                              {
                                id: 'mtc-dc',
                                label: 'Dispatch Physical IBR MTC Custody with Challan',
                                shortLabel: 'MTC Dispatch',
                                icon: <Flame className="w-3 h-3" />,
                                inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:text-indigo-300',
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
                                    notify('Print popup was blocked by browser. Allow popups to print Delivery Challan PDF.', 'error');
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
                                    `GHANSHYAM VALVES PVT LTD - DISPATCH ADVICE\nDC No: ${c.dispatchNo} | Date: ${c.dispatchDate}\nCustomer: ${c.customerName}\nSO: ${c.soNo || '-'} | Qty: ${Number(c.totalQty || 0).toFixed(2)} (${c.boxCount} Box)\nTransport: ${c.transportName || '-'} | Vehicle: ${c.vehicleNo || '-'}`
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
                                    `Dear ${c.customerName},\n\nYour shipment under Delivery Challan ${c.dispatchNo} dated ${c.dispatchDate} has been dispatched.\nSO: ${c.soNo || '-'}\nQty: ${Number(c.totalQty || 0).toFixed(2)} (${c.boxCount} Box)\nTransport / Vehicle: ${c.transportName || '-'} / ${c.vehicleNo || '-'}\n\nRegards,\nGhanshyam Valves Private Limited`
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

      {/* TAB 6: ORDER MONITORING REPORT */}
      {activeTab === 'MONITOR' && (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
              <tr>
                <th className="px-2.5 py-2.5 text-left">SO No.</th>
                <th className="px-2.5 py-2.5 text-left">Customer</th>
                <th className="px-2.5 py-2.5 text-left">Finish Goods</th>
                <th className="px-2.5 py-2.5 text-right">Stock</th>
                <th className="px-2.5 py-2.5 text-right">Order</th>
                <th className="px-2.5 py-2.5 text-right">WIP</th>
                <th className="px-2.5 py-2.5 text-right">Dispatch</th>
                <th className="px-2.5 py-2.5 text-right">Pending</th>
                <th className="px-2.5 py-2.5 text-center">Due</th>
                <th className="px-2.5 py-2.5 text-right">Quick Sync Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--gvpl-border)]">
              {filteredMonitor.length === 0 ? (
                <tr>
                  <td colSpan={10} className="px-4 py-10 text-center text-[var(--gvpl-text-meta)]">
                    No Sales Order lines match this filter.
                  </td>
                </tr>
              ) : (
                filteredMonitor.map((m) => {
                  const isShort = m.pendingQty > m.stockQty + m.wipQty;
                  const isMonLineIbr = evaluateSalesOrderLineIbr(
                    m.order,
                    m.line,
                    parseSalesLines(m.order.itemsJson),
                    items
                  );
                  const sp = isMonLineIbr ? parseIbrOrderSpec(m.line.itemName || '') : null;
                  const ibrMatch = isMonLineIbr
                    ? matchIbrForOrderLine(m.line.itemName, m.order.customerName, m.pendingQty, ibrMtcs)
                    : null;
                  return (
                    <tr key={`${m.order.id}-${m.lineIndex}`} className="hover:bg-[var(--gvpl-header)]/50">
                      <td className="px-2.5 py-2.5 font-mono font-bold text-[var(--gvpl-accent)]">{m.order.docNo}</td>
                      <td className="px-2.5 py-2.5">
                        <div className="font-semibold">{m.order.customerName}</div>
                        <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{m.order.refNo || '-'}</div>
                      </td>
                      <td className="px-2.5 py-2.5 font-medium">
                        <div>{m.line.itemName}</div>
                        {isMonLineIbr && ibrMatch && sp && (
                          <div className="text-[10px] font-mono text-indigo-700 dark:text-indigo-300 mt-0.5">
                            {sp.nominalSizeMm > 0 ? `IBR ${sp.calculatedForgingMm}mm` : 'IBR'} • {ibrMatch.totalAvailable} Avail • {ibrMatch.primaryOwnerLabel} • {ibrMatch.primaryCustodyLabel}
                          </div>
                        )}
                      </td>
                      <td className="px-2.5 py-2.5 text-right font-mono">{m.stockQty.toFixed(1)}</td>
                      <td className="px-2.5 py-2.5 text-right font-mono font-bold">{m.orderQty.toFixed(1)}</td>
                      <td className="px-2.5 py-2.5 text-right font-mono text-blue-600">{m.wipQty.toFixed(1)}</td>
                      <td className="px-2.5 py-2.5 text-right font-mono text-emerald-600">{m.dispatchQty.toFixed(1)}</td>
                      <td className={`px-2.5 py-2.5 text-right font-mono font-bold ${m.pendingQty > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>
                        {m.pendingQty.toFixed(1)}
                      </td>
                      <td className="px-2.5 py-2.5 text-center">
                        {(() => {
                          const dueStatus = computeSalesDueStatus(m.dueDays, m.pendingQty);
                          const badgeCls =
                            dueStatus === 'OVERDUE'
                              ? 'bg-rose-100 text-rose-700 dark:bg-rose-950 dark:text-rose-300'
                              : dueStatus === 'DUE_TODAY'
                                ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                                : dueStatus === 'UPCOMING'
                                  ? 'bg-sky-50 text-sky-700 dark:bg-sky-950/60 dark:text-sky-300'
                                  : 'bg-[var(--gvpl-header)] text-[var(--gvpl-text-sec)]';
                          const badgeText =
                            dueStatus === 'OVERDUE'
                              ? `OVERDUE ${Math.abs(m.dueDays ?? 0)}d`
                              : dueStatus === 'DUE_TODAY'
                                ? 'DUE TODAY'
                                : dueStatus === 'UPCOMING'
                                  ? `Due ${m.dueDays}d`
                                  : '-';
                          return (
                            <span className={`inline-block px-2 py-0.5 rounded font-mono text-[11px] font-bold ${badgeCls}`}>
                              {badgeText}
                            </span>
                          );
                        })()}
                      </td>
                      <td className="px-2.5 py-2.5 text-right">
                        {m.pendingQty > 0 && (isMonLineIbr || salesRbac.canWriteProduction || (isShort && salesRbac.canWritePurchase)) && (
                          <div className="inline-flex items-center gap-1">
                            {isMonLineIbr && (
                              <button
                                type="button"
                                onClick={() =>
                                  navigateToIbr({
                                    targetTab: 'ORDERS',
                                    clientName: m.order.customerName,
                                    orderNo: m.order.docNo,
                                    poNo: m.order.refNo || '',
                                    poDate: m.order.refDate || m.order.docDate,
                                    description: m.line.itemName,
                                    qty: m.pendingQty,
                                    sourceModule: 'ORDER_MONITORING',
                                  })
                                }
                                className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:text-indigo-300"
                                title="Open in Quality -> IBR Stock & Auto-Match"
                              >
                                <Flame className="w-3 h-3" /> IBR
                              </button>
                            )}
                            {salesRbac.canWriteProduction && (
                              <button
                                type="button"
                                onClick={() => handlePlanPrcFromMonitor(m)}
                                className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-blue-50 text-blue-700 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-300"
                                title="Create Production PRC for pending qty"
                              >
                                <Factory className="w-3 h-3" /> Plan PRC
                              </button>
                            )}
                            {isShort && salesRbac.canWritePurchase && (
                              <button
                                type="button"
                                onClick={() => handleRaisePurchaseIndent(m)}
                                className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-amber-50 text-amber-800 hover:bg-amber-100 dark:bg-amber-950/60 dark:text-amber-300"
                                title="Raise Purchase Indent for shortage"
                              >
                                Indent
                              </button>
                            )}
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      )}

      {/* TAB 7 & 8: CRM LEAD PIPELINE & VALVE WARRANTY / AMC */}
      {(activeTab === 'CRM_FOLLOWUP' || activeTab === 'WARRANTY_SERVICE') && (
        <SalesCrmAndWarrantyTab
          mode={activeTab}
          search={search}
          addTrigger={crmAddTrigger}
        />
      )}

      {/* MODALS */}
      <SalesDocumentModal
        open={docModalMode !== null}
        mode={docModalMode || 'ENQUIRY'}
        initial={editingDoc}
        defaultDocNo={
          docModalMode === 'QUOTATION'
            ? nextSalesDocNo('SQ', fyShort, allSalesDocs)
            : docModalMode === 'SALES_ORDER'
              ? nextSalesDocNo('SO', fyShort, allSalesDocs)
              : nextSalesDocNo('SE', fyShort, allSalesDocs)
        }
        approvedQuotations={allSalesDocs.filter((q) => q.docType === 'QUOTATION' && (q.status === 'APPROVED' || q.status === 'PENDING'))}
        onClose={() => {
          setDocModalMode(null);
          setEditingDoc(null);
        }}
        onSave={handleSaveSalesDoc}
      />

      <SalesPackingModal
        open={packingModalOpen}
        initial={editingPacking}
        defaultNo={nextDispatchDocNo('PP', fyShort, allDispatchRecords)}
        salesOrders={allSalesDocs.filter((o) => o.docType === 'SALES_ORDER' && o.status !== 'SHORT_CLOSED' && o.status !== 'CANCELLED')}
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
        salesOrders={allSalesDocs.filter((o) => o.docType === 'SALES_ORDER' && o.status !== 'COMPLETED' && o.status !== 'SHORT_CLOSED' && o.status !== 'CANCELLED')}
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
        open={Boolean(pendingQuoteForSo)}
        onClose={() => !approvingQuote && setPendingQuoteForSo(null)}
        title="Quotation Approval Required"
        maxWidthClass="max-w-md"
        footer={
          <>
            <button
              type="button"
              disabled={approvingQuote}
              onClick={() => setPendingQuoteForSo(null)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)] disabled:opacity-50"
            >
              Cancel
            </button>
            {canModify && (
              <button
                type="button"
                disabled={approvingQuote}
                onClick={() => void handleApproveAndConvertQuote()}
                className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                {approvingQuote ? 'Approving...' : 'Approve & Convert to SO'}
              </button>
            )}
          </>
        }
      >
        {pendingQuoteForSo && (
          <div className="space-y-2 text-xs text-[var(--gvpl-text-sec)]">
            <p>
              Quotation <strong className="font-mono text-[var(--gvpl-text)]">{pendingQuoteForSo.docNo}</strong> (Rev{' '}
              {pendingQuoteForSo.revNo || '00'}) for <strong>{pendingQuoteForSo.customerName}</strong> is currently{' '}
              <span className="font-semibold text-amber-600">{pendingQuoteForSo.status}</span>.
            </p>
            <p>
              {canModify
                ? 'Approve this quotation now to unlock Sales Order conversion.'
                : 'Please ask an authorized Sales approver (Modify permission) to approve this quotation before creating a Sales Order.'}
            </p>
          </div>
        )}
      </Modal>
      <SalesOrder360Drawer
        dossier={cockpitDossier}
        onClose={() => setCockpitDossier(null)}
      />
      </ErrorBoundary>
    </div>
  );
};
