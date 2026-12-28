import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  CheckCircle2,
  Copy,
  Download,
  Edit2,
  FileCheck2,
  GitBranch,
  Lock,
  MapPin,
  PackageCheck,
  Pin,
  PinOff,
  Plus,
  Printer,
  QrCode,
  RotateCcw,
  Send,
  ShieldCheck,
  Trash2,
  TrendingDown,
  Truck,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  FIRESTORE_COLLECTIONS,
  type IbrLogRecord,
  type IbrMoveRecord,
  type IbrMtcRecord,
  type IbrSubTabKey,
} from '../types/erp';
import { AdaptiveRowActions, KpiCard, Modal, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { ItemQuickAddModal, type QuickAddTarget } from './ItemQuickAddModal';
import { safeLower } from '../lib/cloudSanitizer';
import { DriveAttachmentControl, DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import {
  availableMtcQty,
  buildIbrConsumptionSlipHtml,
  buildIbrGatePassHtml,
  buildIbrTraceabilityReportHtml,
  buildUnifiedIbrOrders,
  canDeleteIbrMtc,
  canEditIbrMtc,
  computeIbrDashboardAnalytics,
  daysSinceDate,
  IBR_MATERIAL_SPECS,
  matchIbrForOrderLine,
  parseIbrDocs,
  parseIbrRemarks,
  serializeIbrDocs,
  serializeIbrRemarks,
  todayIsoDate,
  validateIbrRelease,
  type UnifiedIbrOrderRow,
} from '../lib/ibrEngine';
import { openBrandedPrintPopup } from '../lib/gvplPrintBrand';
import { generateQrSvg } from '../lib/qrSvg';
import { exportToCsv, slugId } from '../lib/csv';

const SUB_TABS: Array<{ key: IbrSubTabKey; label: string }> = [
  { key: 'DASHBOARD', label: '1. IBR Dashboard' },
  { key: 'INTAKE', label: '2. Forge / MTC Intake' },
  { key: 'STOCK_LEDGER', label: '3. Central Stock Ledger' },
  { key: 'ORDERS', label: '4. Sales Orders & Matching' },
  { key: 'DISPATCH', label: '5. Logistics & MTC Custody' },
  { key: 'LOGS', label: '6. Consumption & QC Logs' },
  { key: 'TRACEABILITY', label: '7. Traceability & Reports' },
];

export const IbrSuiteTab: React.FC = () => {
  const {
    ibrMtcs,
    ibrLogs,
    ibrMoves,
    ibrOrders,
    salesDocs,
    items,
    parties,
    companyInfo,
    user,
    currentMember,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    pendingIbrPrefill,
    setPendingIbrPrefill,
    saveRecord,
    logAdminAudit,
    deleteRecord,
    confirmAction,
    notify,
  } = useErp();

  const canWrite = canWriteModule('Quality & NDT') || canWriteModule('Store') || canWriteModule('Production');
  const canModify = canModifyModule('Quality & NDT') || canModifyModule('Store') || canModifyModule('Production');
  const canDelete = canDeleteModule('Quality & NDT');
  const isAdminOrMgr = isAdmin || currentMember?.role === 'manager';
  const actorName = currentMember?.displayName || user?.displayName || 'QA Engineer';

  const customerNames = useMemo(
    () =>
      parties
        .filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'BOTH')
        .map((p) => p.companyName)
        .sort(),
    [parties]
  );

  const [subTab, setSubTab] = useState<IbrSubTabKey>('DASHBOARD');
  const [lowStockThreshold, setLowStockThreshold] = useState(5);
  const [pendingSendModalOpen, setPendingSendModalOpen] = useState(false);

  // Intake form state
  const [inNo, setInNo] = useState('');
  const [inDate, setInDate] = useState(todayIsoDate());
  const [inHeat, setInHeat] = useState('');
  const [inMat, setInMat] = useState('ASTM A105');
  const [inInv, setInInv] = useState('');
  const [inQty, setInQty] = useState('25');
  const [inDesc, setInDesc] = useState('');
  const [inLock, setInLock] = useState('');
  const [inPinned, setInPinned] = useState(false);
  const [inRemark, setInRemark] = useState('');
  const [inDocs, setInDocs] = useState<string[]>([]);
  const [inDraftDoc, setInDraftDoc] = useState('');

  // Ledger state
  const [ledgerSearch, setLedgerSearch] = useState('');
  const [ledgerMatFilter, setLedgerMatFilter] = useState('ALL');
  const [ledgerLocFilter, setLedgerLocFilter] = useState<'ALL' | 'OFFICE' | 'EXTERNAL'>('ALL');
  const [ledgerLowOnly, setLedgerLowOnly] = useState(false);
  const [ledgerSort, setLedgerSort] = useState<'NO' | 'MAT' | 'AVAIL' | 'LOC'>('NO');
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [editingMtc, setEditingMtc] = useState<IbrMtcRecord | null>(null);
  const [editOverrideUnlocked, setEditOverrideUnlocked] = useState(false);
  const [editNo, setEditNo] = useState('');
  const [editDate, setEditDate] = useState('');
  const [editHeat, setEditHeat] = useState('');
  const [editMat, setEditMat] = useState('ASTM A105');
  const [editInv, setEditInv] = useState('');
  const [editQty, setEditQty] = useState('');
  const [editDesc, setEditDesc] = useState('');
  const [editLock, setEditLock] = useState('');
  const [editPinned, setEditPinned] = useState(false);

  // Release Stock Modal
  const [releaseMtc, setReleaseMtc] = useState<IbrMtcRecord | null>(null);
  const [relClient, setRelClient] = useState('');
  const [relOrder, setRelOrder] = useState('');
  const [relSr, setRelSr] = useState('');
  const [relQty, setRelQty] = useState('1');
  const [relDate, setRelDate] = useState(todayIsoDate());
  const [relPrcNo, setRelPrcNo] = useState('');

  // Orders & Auto-Matching state
  const [orderSourceFilter, setOrderSourceFilter] = useState<'ALL' | 'LIVE_ERP_SO' | 'MANUAL_IBR'>('ALL');
  const [orderOpenOnly, setOrderOpenOnly] = useState(true);
  const [orderSearch, setOrderSearch] = useState('');
  const [showOrderModal, setShowOrderModal] = useState(false);
  const [ordNo, setOrdNo] = useState('');
  const [ordSr, setOrdSr] = useState('');
  const [ordDate, setOrdDate] = useState(todayIsoDate());
  const [ordPo, setOrdPo] = useState('');
  const [ordPoDate, setOrdPoDate] = useState('');
  const [ordClient, setOrdClient] = useState('');
  const [ordItemPick, setOrdItemPick] = useState('');
  const [ordDesc, setOrdDesc] = useState('');
  const [ordQty, setOrdQty] = useState('10');
  const [ordSpecific, setOrdSpecific] = useState('');
  const [quickAddOrderTarget, setQuickAddOrderTarget] = useState<QuickAddTarget | null>(null);

  // Allocate from Order modal
  const [allocatingOrder, setAllocatingOrder] = useState<UnifiedIbrOrderRow | null>(null);
  const [allocMtcId, setAllocMtcId] = useState('');
  const [allocQty, setAllocQty] = useState('1');
  const [allocDate, setAllocDate] = useState(todayIsoDate());

  // Logistics Dispatch state
  const [dispMtcId, setDispMtcId] = useState('');
  const [dispRecNo, setDispRecNo] = useState('');
  const [dispInvNo, setDispInvNo] = useState('');
  const [dispClient, setDispClient] = useState('');
  const [dispPo, setDispPo] = useState('');
  const [dispPoDate, setDispPoDate] = useState('');
  const [dispDate, setDispDate] = useState(todayIsoDate());
  const [returningMove, setReturningMove] = useState<IbrMoveRecord | null>(null);
  const [retDateInput, setRetDateInput] = useState(todayIsoDate());

  // Logs & QC Inspection state
  const [logStatusFilter, setLogStatusFilter] = useState('ALL');
  const [logSearch, setLogSearch] = useState('');
  const [inspectingLog, setInspectingLog] = useState<IbrLogRecord | null>(null);
  const [insDateInput, setInsDateInput] = useState(todayIsoDate());
  const [insNoInput, setInsNoInput] = useState('');

  // Traceability & Reports state
  const [traceMtcId, setTraceMtcId] = useState('');
  const [remarkDraft, setRemarkDraft] = useState('');

  // Consume cross-module navigation prefills (from Sales Orders, Store GRN, Production PRCs, Delivery Challan)
  useEffect(() => {
    if (!pendingIbrPrefill) return;
    const p = pendingIbrPrefill;
    setPendingIbrPrefill(null);
    setSubTab(p.targetTab);
    if (p.targetTab === 'INTAKE') {
      if (p.no) setInNo(p.no);
      if (p.certDate) setInDate(p.certDate);
      if (p.heatNo) setInHeat(p.heatNo);
      if (p.material) setInMat(p.material);
      if (p.invoiceNo) setInInv(p.invoiceNo);
      if (p.qty) setInQty(String(p.qty));
      if (p.description) setInDesc(p.description);
      if (p.clientName) setInLock(p.clientName);
      if (p.docUrl) setInDocs([p.docUrl]);
    } else if (p.targetTab === 'ORDERS') {
      if (p.orderNo) setOrderSearch(p.orderNo);
    } else if (p.targetTab === 'DISPATCH') {
      if (p.mtcId) setDispMtcId(p.mtcId);
      if (p.clientName) setDispClient(p.clientName);
      if (p.poNo) setDispPo(p.poNo);
      if (p.poDate) setDispPoDate(p.poDate);
      if (p.invoiceNo) setDispInvNo(p.invoiceNo);
    } else if (p.targetTab === 'STOCK_LEDGER') {
      const matched = p.description
        ? matchIbrForOrderLine(p.description, p.clientName || '', p.qty || 1, ibrMtcs)
        : null;
      const topCandidate = matched?.candidates[0]?.mtc || null;
      if (topCandidate) {
        setReleaseMtc(topCandidate);
        setRelClient(p.clientName || topCandidate.clientLock || '');
        setRelOrder(p.orderNo || '');
        setRelPrcNo(p.prcNo || '');
        setRelQty(String(p.qty || 1));
        setRelDate(todayIsoDate());
      } else {
        if (matched && matched.spec.calculatedForgingMm > 0) {
          setLedgerSearch(`${matched.spec.calculatedForgingMm}mm`);
        } else if (p.description) {
          setLedgerSearch(p.description);
        }
        if (p.prcNo) setRelPrcNo(p.prcNo);
        if (p.orderNo) setRelOrder(p.orderNo);
        if (p.clientName) setRelClient(p.clientName);
        if (p.qty) setRelQty(String(p.qty));
      }
    } else if (p.targetTab === 'TRACEABILITY' && p.mtcId) {
      setTraceMtcId(p.mtcId);
    }
  }, [pendingIbrPrefill, setPendingIbrPrefill, ibrMtcs]);

  const analytics = useMemo(
    () => computeIbrDashboardAnalytics(ibrMtcs, ibrLogs, ibrMoves, lowStockThreshold),
    [ibrMtcs, ibrLogs, ibrMoves, lowStockThreshold]
  );

  const unifiedOrders = useMemo(
    () => buildUnifiedIbrOrders(ibrOrders, salesDocs, ibrLogs, items),
    [ibrOrders, salesDocs, ibrLogs, items]
  );

  const uniqueMaterials = useMemo(() => {
    const s = new Set<string>();
    ibrMtcs.forEach((m) => m.material && s.add(m.material.trim()));
    return Array.from(s).sort();
  }, [ibrMtcs]);

  const filteredMtcs = useMemo(() => {
    const q = ledgerSearch.trim().toLowerCase();
    return ibrMtcs
      .filter((m) => {
        if (ledgerMatFilter !== 'ALL' && m.material.trim() !== ledgerMatFilter) return false;
        const isOffice = (m.custodyLocation || 'OFFICE').trim().toUpperCase() === 'OFFICE';
        if (ledgerLocFilter === 'OFFICE' && !isOffice) return false;
        if (ledgerLocFilter === 'EXTERNAL' && isOffice) return false;
        if (ledgerLowOnly && availableMtcQty(m) >= lowStockThreshold) return false;
        if (q) {
          const hay = `${m.no} ${m.heatNo} ${m.material} ${m.description} ${m.custodyLocation} ${m.clientLock} ${m.invoiceNo}`.toLowerCase();
          if (!hay.includes(q)) return false;
        }
        return true;
      })
      .sort((a, b) => {
        if (ledgerSort === 'MAT') return a.material.localeCompare(b.material);
        if (ledgerSort === 'AVAIL') return availableMtcQty(b) - availableMtcQty(a);
        if (ledgerSort === 'LOC') return a.custodyLocation.localeCompare(b.custodyLocation);
        return a.no.localeCompare(b.no);
      });
  }, [ibrMtcs, ledgerSearch, ledgerMatFilter, ledgerLocFilter, ledgerLowOnly, ledgerSort, lowStockThreshold]);

  const officeMtcs = useMemo(
    () => ibrMtcs.filter((m) => (m.custodyLocation || 'OFFICE').trim().toUpperCase() === 'OFFICE'),
    [ibrMtcs]
  );

  const filteredOrders = useMemo(() => {
    const q = orderSearch.trim().toLowerCase();
    return unifiedOrders.filter((o) => {
      if (orderSourceFilter !== 'ALL' && o.source !== orderSourceFilter) return false;
      if (orderOpenOnly && o.status !== 'Open') return false;
      if (q) {
        const hay = `${o.orderNo} ${o.poNo} ${o.clientName} ${o.description} ${o.srNo}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [unifiedOrders, orderSourceFilter, orderOpenOnly, orderSearch]);

  const filteredLogs = useMemo(() => {
    const q = logSearch.trim().toLowerCase();
    return ibrLogs
      .filter((l) => {
        if (logStatusFilter !== 'ALL' && l.status !== logStatusFilter) return false;
        if (q) {
          const hay = `${l.mtcNo} ${l.clientName} ${l.orderNo} ${l.srNo} ${l.insNo} ${l.prcNo || ''}`.toLowerCase();
          if (!hay.includes(q)) return false;
        }
        return true;
      })
      .sort((a, b) => (b.logDate || '').localeCompare(a.logDate || ''));
  }, [ibrLogs, logStatusFilter, logSearch]);

  const activeTraceMtc = useMemo(
    () => ibrMtcs.find((m) => m.id === traceMtcId) || ibrMtcs[0] || null,
    [ibrMtcs, traceMtcId]
  );

  // Handlers
  const handleIntakeSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const qtyNum = Number(inQty);
    if (!inNo.trim() || !inMat.trim() || !inDesc.trim() || !(qtyNum > 0)) {
      notify('MTC No., Material Spec, Description, and positive Qty are required.', 'error');
      return;
    }
    const certDt = inDate || todayIsoDate();
    if (certDt > todayIsoDate()) {
      notify('Certification Date cannot be in the future.', 'error');
      return;
    }
    const remarks = inRemark.trim()
      ? [{ text: inRemark.trim(), by: actorName, date: todayIsoDate() }]
      : [];
    const docs = inDraftDoc ? Array.from(new Set([...inDocs, inDraftDoc])) : inDocs;

    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      null,
      {
        no: inNo.trim(),
        certDate: inDate || todayIsoDate(),
        heatNo: inHeat.trim(),
        material: inMat.trim(),
        invoiceNo: inInv.trim(),
        qty: qtyNum,
        used: 0,
        description: inDesc.trim(),
        custodyLocation: 'OFFICE',
        clientLock: inLock.trim(),
        pinned: inPinned,
        remarksJson: serializeIbrRemarks(remarks),
        docsJson: serializeIbrDocs(docs),
      },
      'Quality → IBR',
      inNo.trim()
    );
    setInNo('');
    setInHeat('');
    setInInv('');
    setInQty('25');
    setInDesc('');
    setInLock('');
    setInPinned(false);
    setInRemark('');
    setInDocs([]);
    setInDraftDoc('');
    setSubTab('STOCK_LEDGER');
  };

  const handleTogglePin = async (mtc: IbrMtcRecord) => {
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      mtc.id,
      { ...mtc, pinned: !mtc.pinned },
      'Quality → IBR',
      mtc.no
    );
  };

  const handleDuplicateMtc = async (mtc: IbrMtcRecord) => {
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      null,
      {
        no: `${mtc.no}-COPY`,
        certDate: todayIsoDate(),
        heatNo: mtc.heatNo,
        material: mtc.material,
        invoiceNo: mtc.invoiceNo,
        qty: mtc.qty,
        used: 0,
        description: mtc.description,
        custodyLocation: 'OFFICE',
        clientLock: mtc.clientLock,
        pinned: false,
        remarksJson: serializeIbrRemarks([]),
        docsJson: mtc.docsJson,
      },
      'Quality → IBR',
      `${mtc.no}-COPY`
    );
  };

  const handleOpenEditMtc = async (mtc: IbrMtcRecord) => {
    const check = canEditIbrMtc(mtc, ibrLogs, isAdminOrMgr);
    let overrideUnlocked = false;
    if (!check.allowed) {
      if (isAdmin) {
        const confirmed = await confirmAction({
          title: 'Admin Override — Unlock MTC?',
          message: `${check.reason || 'MTC is locked.'}\n\nAdmin Override: Unlock ${mtc.no} for editing? Consumed floor (${mtc.used} sets) remains enforced and ADMIN_OVERRIDE will be logged.`,
          confirmLabel: 'Yes, Unlock MTC',
          cancelLabel: 'No, Cancel',
          tone: 'warning',
        });
        if (!confirmed) return;
        overrideUnlocked = true;
      } else {
        notify(check.reason || 'Edit blocked.', 'error');
        return;
      }
    }
    setEditOverrideUnlocked(overrideUnlocked);
    setEditingMtc(mtc);
    setEditNo(mtc.no);
    setEditDate(mtc.certDate || todayIsoDate());
    setEditHeat(mtc.heatNo);
    setEditMat(mtc.material || 'ASTM A105');
    setEditInv(mtc.invoiceNo);
    setEditQty(String(mtc.qty));
    setEditDesc(mtc.description);
    setEditLock(mtc.clientLock || '');
    setEditPinned(Boolean(mtc.pinned));
  };

  const handleSaveEditMtc = async () => {
    if (!editingMtc) return;
    const newQty = Number(editQty);
    if (!editNo.trim() || !editDesc.trim() || !(newQty >= editingMtc.used) || !(newQty > 0)) {
      notify(`MTC No., Description, and Qty >= consumed sets (${editingMtc.used}) are required.`, 'error');
      return;
    }
    const cleanDate = editDate || todayIsoDate();
    if (cleanDate > todayIsoDate()) {
      notify('Certification Date cannot be in the future.', 'error');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      editingMtc.id,
      {
        ...editingMtc,
        no: editNo.trim(),
        certDate: cleanDate,
        heatNo: editHeat.trim(),
        material: editMat.trim() || 'ASTM A105',
        invoiceNo: editInv.trim(),
        qty: newQty,
        description: editDesc.trim(),
        clientLock: editLock.trim(),
        pinned: editPinned,
      },
      'Quality → IBR',
      editNo.trim()
    );
    if (editOverrideUnlocked) {
      await logAdminAudit(
        'Quality -> IBR',
        'ADMIN_OVERRIDE',
        editNo.trim(),
        `Admin unlocked & updated locked IBR MTC ${editNo.trim()} (Used: ${editingMtc.used}, Qty: ${editingMtc.qty} -> ${newQty})`
      );
    }
    setEditingMtc(null);
    setEditOverrideUnlocked(false);
  };

  const handleDeleteMtc = (mtc: IbrMtcRecord) => {
    const check = canDeleteIbrMtc(mtc, ibrLogs, ibrMoves);
    if (!check.allowed) {
      notify(check.reason || 'Cannot delete used MTC.', 'error');
      return;
    }
    void deleteRecord(FIRESTORE_COLLECTIONS.IBR_MTCS, mtc.id, 'Quality → IBR', mtc.no);
  };

  const handleReleaseSubmit = async () => {
    if (!releaseMtc) return;
    const q = Number(relQty);
    const v = validateIbrRelease(releaseMtc, relClient, q);
    if (!v.ok || !v.assignedStatus) {
      notify(v.error || 'Invalid release request.', 'error');
      return;
    }
    const logId = slugId('ibrlog');
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_LOGS,
      null,
      {
        mtcId: releaseMtc.id,
        mtcNo: releaseMtc.no,
        logDate: relDate || todayIsoDate(),
        clientName: relClient.trim(),
        orderNo: relOrder.trim(),
        srNo: relSr.trim(),
        qty: q,
        status: v.assignedStatus,
        sentDate: v.assignedStatus === 'MTC ALREADY THERE' ? relDate || todayIsoDate() : '',
        insDate: '',
        insNo: '',
        sourceModule: relPrcNo.trim() ? 'PRC' : 'IBR',
        prcNo: relPrcNo.trim(),
      },
      'Quality → IBR',
      `${releaseMtc.no} (${logId.slice(-4)})`
    );
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      releaseMtc.id,
      { ...releaseMtc, used: Number(releaseMtc.used || 0) + q },
      'Quality → IBR',
      releaseMtc.no
    );
    setReleaseMtc(null);
    setRelPrcNo('');
  };

  const handleBulkTransfer = async (targetLoc: string) => {
    const cleanTarget = targetLoc.trim();
    if (!cleanTarget || selectedIds.length === 0) return;
    const isReturnToOffice = cleanTarget.toUpperCase() === 'OFFICE';
    const today = todayIsoDate();
    for (const id of selectedIds) {
      const m = ibrMtcs.find((x) => x.id === id);
      if (m) {
        if (isReturnToOffice) {
          const activeMoves = ibrMoves.filter((mv) => mv.mtcId === m.id && !mv.returned);
          for (const mv of activeMoves) {
            await saveRecord(
              FIRESTORE_COLLECTIONS.IBR_MOVES,
              mv.id,
              { ...mv, returned: true, returnDate: today },
              'Quality → IBR',
              mv.mtcNo
            );
            const sentLogs = ibrLogs.filter(
              (l) =>
                l.mtcId === mv.mtcId &&
                l.status === 'MTC SENT' &&
                safeLower(l.clientName) === safeLower(mv.clientName)
            );
            for (const sl of sentLogs) {
              await saveRecord(
                FIRESTORE_COLLECTIONS.IBR_LOGS,
                sl.id,
                { ...sl, status: 'OK' },
                'Quality → IBR',
                sl.mtcNo
              );
            }
          }
        }
        await saveRecord(
          FIRESTORE_COLLECTIONS.IBR_MTCS,
          m.id,
          { ...m, custodyLocation: isReturnToOffice ? 'OFFICE' : cleanTarget },
          'Quality → IBR',
          m.no
        );
      }
    }
    setSelectedIds([]);
  };

  const handleBulkDelete = () => {
    const blocked = selectedIds.filter((id) => {
      const m = ibrMtcs.find((x) => x.id === id);
      return m ? !canDeleteIbrMtc(m, ibrLogs, ibrMoves).allowed : false;
    });
    if (blocked.length > 0) {
      notify(`${blocked.length} selected MTC(s) have active logs or external custody and cannot be deleted.`, 'error');
      return;
    }
    selectedIds.forEach((id) => {
      const m = ibrMtcs.find((x) => x.id === id);
      if (m) void deleteRecord(FIRESTORE_COLLECTIONS.IBR_MTCS, m.id, 'Quality → IBR', m.no);
    });
    setSelectedIds([]);
  };

  const handleCreateManualOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    const q = Number(ordQty);
    if (!ordNo.trim() || !ordClient.trim() || !ordDesc.trim() || !(q > 0)) {
      notify('Order No., Client Name, Valve Description, and Qty > 0 are required.', 'error');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_ORDERS,
      null,
      {
        orderNo: ordNo.trim(),
        srNo: ordSr.trim(),
        orderDate: ordDate || todayIsoDate(),
        poNo: ordPo.trim(),
        poDate: ordPoDate.trim(),
        clientName: ordClient.trim(),
        description: ordDesc.trim(),
        qty: q,
        pending: q,
        specificClient: ordSpecific.trim(),
        status: 'Open',
      },
      'Quality → IBR',
      ordNo.trim()
    );
    setShowOrderModal(false);
    setOrdNo('');
    setOrdSr('');
    setOrdPo('');
    setOrdPoDate('');
    setOrdClient('');
    setOrdItemPick('');
    setOrdDesc('');
    setOrdQty('10');
    setOrdSpecific('');
  };

  const handleAllocateFromOrder = async () => {
    if (!allocatingOrder) return;
    const mtc = ibrMtcs.find((m) => m.id === allocMtcId);
    if (!mtc) {
      notify('Select a matching IBR MTC first.', 'error');
      return;
    }
    const q = Number(allocQty);
    const v = validateIbrRelease(mtc, allocatingOrder.clientName, q);
    if (!v.ok || !v.assignedStatus) {
      notify(v.error || 'Allocation validation failed.', 'error');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_LOGS,
      null,
      {
        mtcId: mtc.id,
        mtcNo: mtc.no,
        logDate: allocDate || todayIsoDate(),
        clientName: allocatingOrder.clientName,
        orderNo: allocatingOrder.orderNo,
        srNo: allocatingOrder.srNo,
        qty: q,
        status: v.assignedStatus,
        sentDate: v.assignedStatus === 'MTC ALREADY THERE' ? allocDate || todayIsoDate() : '',
        insDate: '',
        insNo: '',
        sourceModule: allocatingOrder.source === 'LIVE_ERP_SO' ? 'SALES_ORDER' : 'IBR',
        prcNo: '',
      },
      'Quality → IBR',
      `${mtc.no} -> ${allocatingOrder.orderNo}`
    );
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      mtc.id,
      { ...mtc, used: Number(mtc.used || 0) + q },
      'Quality → IBR',
      mtc.no
    );
    if (allocatingOrder.manualRecord) {
      const nextPending = Math.max(0, Number(allocatingOrder.manualRecord.pending || 0) - q);
      await saveRecord(
        FIRESTORE_COLLECTIONS.IBR_ORDERS,
        allocatingOrder.manualRecord.id,
        {
          ...allocatingOrder.manualRecord,
          pending: nextPending,
          status: nextPending <= 0 ? 'Fulfilled' : 'Open',
        },
        'Quality → IBR',
        allocatingOrder.orderNo
      );
    }
    setAllocatingOrder(null);
  };

  const handleDispatchCustody = async (e: React.FormEvent) => {
    e.preventDefault();
    const mtc = officeMtcs.find((m) => m.id === dispMtcId);
    if (!mtc || !dispClient.trim()) {
      notify('Select an in-office MTC and Client Name.', 'error');
      return;
    }
    const dDate = dispDate || todayIsoDate();
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MOVES,
      null,
      {
        mtcId: mtc.id,
        mtcNo: mtc.no,
        recNo: dispRecNo.trim(),
        invoiceNo: dispInvNo.trim(),
        clientName: dispClient.trim(),
        poNo: dispPo.trim(),
        poDate: dispPoDate.trim(),
        dispatchDate: dDate,
        returned: false,
        returnDate: '',
      },
      'Quality → IBR',
      `${mtc.no} -> ${dispClient.trim()}`
    );
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      mtc.id,
      { ...mtc, custodyLocation: dispClient.trim() },
      'Quality → IBR',
      mtc.no
    );
    // Auto-update matching pending logs to MTC SENT
    const matchingLogs = ibrLogs.filter(
      (l) =>
        l.mtcId === mtc.id &&
        safeLower(l.clientName) === safeLower(dispClient) &&
        l.status === 'MTC SEND PENDING'
    );
    for (const l of matchingLogs) {
      await saveRecord(
        FIRESTORE_COLLECTIONS.IBR_LOGS,
        l.id,
        { ...l, status: 'MTC SENT', sentDate: dDate },
        'Quality → IBR',
        l.mtcNo
      );
    }
    setDispRecNo('');
    setDispInvNo('');
    setDispPo('');
    setDispPoDate('');
  };

  const handleConfirmReturnMove = async () => {
    if (!returningMove) return;
    const rDate = retDateInput || todayIsoDate();
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MOVES,
      returningMove.id,
      { ...returningMove, returned: true, returnDate: rDate },
      'Quality → IBR',
      returningMove.mtcNo
    );
    const mtc = ibrMtcs.find((m) => m.id === returningMove.mtcId);
    if (mtc) {
      await saveRecord(
        FIRESTORE_COLLECTIONS.IBR_MTCS,
        mtc.id,
        { ...mtc, custodyLocation: 'OFFICE' },
        'Quality → IBR',
        mtc.no
      );
    }
    const matchingLogs = ibrLogs.filter(
      (l) =>
        l.mtcId === returningMove.mtcId &&
        safeLower(l.clientName) === safeLower(returningMove.clientName) &&
        (l.status === 'MTC SENT' || l.status === 'MTC SEND PENDING')
    );
    for (const l of matchingLogs) {
      await saveRecord(
        FIRESTORE_COLLECTIONS.IBR_LOGS,
        l.id,
        { ...l, status: 'OK' },
        'Quality → IBR',
        l.mtcNo
      );
    }
    setReturningMove(null);
  };

  const handleConfirmInspection = async () => {
    if (!inspectingLog || !insNoInput.trim()) {
      notify('Enter Internal QC Inspection Report No.', 'error');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_LOGS,
      inspectingLog.id,
      {
        ...inspectingLog,
        status: 'INSPECTION OK',
        insDate: insDateInput || todayIsoDate(),
        insNo: insNoInput.trim(),
      },
      'Quality → IBR',
      inspectingLog.mtcNo
    );
    setInspectingLog(null);
    setInsNoInput('');
  };

  const handleDeleteLogWithReversal = (log: IbrLogRecord) => {
    void deleteRecord(FIRESTORE_COLLECTIONS.IBR_LOGS, log.id, 'Quality → IBR', `${log.mtcNo} (-${log.qty})`, {
      onCommit: async () => {
        const mtc = ibrMtcs.find((m) => m.id === log.mtcId);
        if (mtc) {
          const nextUsed = Math.max(0, Number(mtc.used || 0) - Number(log.qty || 0));
          await saveRecord(
            FIRESTORE_COLLECTIONS.IBR_MTCS,
            mtc.id,
            { ...mtc, used: nextUsed },
            'Quality → IBR',
            mtc.no
          );
        }
        if (log.orderNo) {
          const ord = ibrOrders.find(
            (o) =>
              safeLower(o.orderNo) === safeLower(log.orderNo) &&
              safeLower(o.clientName) === safeLower(log.clientName)
          );
          if (ord) {
            const restoredPending = Math.min(Number(ord.qty || 0), Number(ord.pending || 0) + Number(log.qty || 0));
            await saveRecord(
              FIRESTORE_COLLECTIONS.IBR_ORDERS,
              ord.id,
              {
                ...ord,
                pending: restoredPending,
                status: restoredPending > 0 ? 'Open' : 'Fulfilled',
              },
              'Quality → IBR Order',
              ord.orderNo
            );
          }
        }
      },
    });
  };

  const handleAddTraceRemark = async () => {
    if (!activeTraceMtc || !remarkDraft.trim()) return;
    const prev = parseIbrRemarks(activeTraceMtc.remarksJson);
    const next = [...prev, { text: remarkDraft.trim(), by: actorName, date: todayIsoDate() }];
    await saveRecord(
      FIRESTORE_COLLECTIONS.IBR_MTCS,
      activeTraceMtc.id,
      { ...activeTraceMtc, remarksJson: serializeIbrRemarks(next) },
      'Quality → IBR',
      activeTraceMtc.no
    );
    setRemarkDraft('');
  };

  const handleExportWorkbookCsv = () => {
    exportToCsv(
      'gvpl_ibr_stock_ledger.csv',
      ['MTC No', 'Cert Date', 'Heat No', 'Material', 'Invoice', 'Description', 'Total Sets', 'Consumed Sets', 'Available Sets', 'Custody Location', 'Client Lock'],
      ibrMtcs.map((m) => [
        m.no,
        m.certDate,
        m.heatNo,
        m.material,
        m.invoiceNo,
        m.description,
        m.qty,
        m.used,
        availableMtcQty(m),
        m.custodyLocation,
        m.clientLock || 'Open',
      ])
    );
    exportToCsv(
      'gvpl_ibr_consumption_logs.csv',
      ['Date', 'MTC No', 'Client', 'Order No', 'SR No', 'Qty Sets', 'Status', 'Sent Date', 'QC Report No', 'QC Date'],
      ibrLogs.map((l) => [
        l.logDate,
        l.mtcNo,
        l.clientName,
        l.orderNo,
        l.srNo,
        l.qty,
        l.status,
        l.sentDate,
        l.insNo,
        l.insDate,
      ])
    );
    notify('Exported IBR Stock Ledger & Consumption CSV reports.', 'success');
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3.5">
        <div>
          <h2 className="text-sm font-bold text-[var(--gvpl-text)]">IBR Forging & MTC Custody Suite</h2>
          <p className="text-xs text-[var(--gvpl-text-meta)]">
            End-to-end IBR certificate stock vault, oversize body matching, custody dispatch, and QC logs
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={handleExportWorkbookCsv}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] hover:bg-[var(--gvpl-header)]"
          >
            <Download className="w-3.5 h-3.5" /> Export CSV Reports
          </button>
          {canWrite && (
            <button
              type="button"
              onClick={() => setSubTab('INTAKE')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
            >
              <Plus className="w-3.5 h-3.5" /> New IBR MTC
            </button>
          )}
        </div>
      </div>

      {/* 7-Tab Sub-Navigation Strip */}
      <div className="flex flex-wrap gap-1.5 pb-1 border-b border-[var(--gvpl-border)]">
        {SUB_TABS.map((t) => (
          <button
            key={t.key}
            type="button"
            onClick={() => setSubTab(t.key)}
            className={`px-3 py-1.5 rounded-md text-xs font-semibold border transition ${
              subTab === t.key
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:bg-[var(--gvpl-header)]'
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* TAB 1: IBR DASHBOARD */}
      {subTab === 'DASHBOARD' && (
        <div className="space-y-4">
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
            <KpiCard
              title="In-Stock Balance"
              value={`${analytics.inStockBalance} Sets`}
              subtitle={`Across ${analytics.totalVaultCount} IBR certificates`}
              icon={<PackageCheck className="w-4 h-4" />}
            />
            <KpiCard
              title="Total Consumption"
              value={`${analytics.totalConsumption} Sets`}
              subtitle={`${analytics.inspectionPendingCount} QC inspection pending`}
              icon={<ShieldCheck className="w-4 h-4" />}
            />
            <KpiCard
              title="MTC Pending Send"
              value={analytics.mtcPendingSendCount}
              subtitle="Click to view in-transit / dispatch queue"
              icon={<Send className="w-4 h-4" />}
              onClick={() => setPendingSendModalOpen(true)}
            />
            <KpiCard
              title="Est. Restock Window"
              value={analytics.estRestockDays !== null ? `${analytics.estRestockDays} Days` : 'Stable'}
              subtitle={`Burn rate: ${analytics.dailyBurnRate.toFixed(2)} sets/day (${analytics.stockVelocity})`}
              icon={<TrendingDown className="w-4 h-4" />}
            />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
            {/* Predictive Burn Rate Card */}
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold flex items-center gap-1.5">
                  <TrendingDown className="w-4 h-4 text-[var(--gvpl-accent)]" /> 30-Day Burn Rate & Health
                </h3>
                <label className="text-[11px] flex items-center gap-1 text-[var(--gvpl-text-sec)]">
                  Low &lt;
                  <input
                    type="number"
                    min={1}
                    max={100}
                    value={lowStockThreshold}
                    onChange={(e) => setLowStockThreshold(Math.max(1, Number(e.target.value) || 5))}
                    className="w-12 px-1.5 py-0.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono text-xs"
                  />
                </label>
              </div>
              <div className="grid grid-cols-2 gap-2 text-xs">
                <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                  <div className="text-[var(--gvpl-text-meta)]">7-Day Projection</div>
                  <div className="text-base font-bold font-mono">{analytics.weeklyProjection.toFixed(1)} Sets</div>
                </div>
                <div className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                  <div className="text-[var(--gvpl-text-meta)]">Oldest Record Age</div>
                  <div className="text-base font-bold font-mono">{analytics.oldestRecordDays} Days</div>
                </div>
              </div>
              <div className="flex items-center justify-between text-xs pt-1">
                <span>Stock Health ({analytics.criticalLowStockMtcs.length} Low-Stock MTCs)</span>
                <StatusBadge
                  label={analytics.criticalLowStockMtcs.length > 0 ? 'Low Stock Alert' : 'OK'}
                />
              </div>
              {analytics.criticalLowStockMtcs.slice(0, 4).map((m) => (
                <div key={m.id} className="flex items-center justify-between text-xs py-1 border-t border-[var(--gvpl-border)]">
                  <span className="font-mono font-semibold">{m.no}</span>
                  <span className="text-amber-600 font-bold">{availableMtcQty(m)} sets left</span>
                </div>
              ))}
            </div>

            {/* Material Breakdown */}
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-2.5">
              <h3 className="text-sm font-bold">In-Stock Material Spec Breakdown</h3>
              {analytics.materialBreakdown.length === 0 ? (
                <div className="text-xs text-[var(--gvpl-text-meta)] py-6 text-center">No active IBR material stock.</div>
              ) : (
                analytics.materialBreakdown.map((row) => {
                  const pct = Math.min(100, Math.round((row.balance / Math.max(1, analytics.inStockBalance)) * 100));
                  return (
                    <div key={row.material} className="space-y-1 text-xs">
                      <div className="flex justify-between">
                        <span className="font-semibold">{row.material}</span>
                        <span className="font-mono">{row.balance} sets ({pct}%)</span>
                      </div>
                      <div className="h-2 rounded-full bg-[var(--gvpl-header)] overflow-hidden">
                        <div className="h-full bg-[var(--gvpl-accent)]" style={{ width: `${pct}%` }} />
                      </div>
                    </div>
                  );
                })
              )}
            </div>

            {/* Top 5 Clients + Active Dispatches */}
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
              <h3 className="text-sm font-bold">Top Clients & Pinned MTCs</h3>
              {analytics.topClients.length === 0 ? (
                <div className="text-xs text-[var(--gvpl-text-meta)]">No consumption logs recorded yet.</div>
              ) : (
                <div className="space-y-1.5">
                  {analytics.topClients.map((c) => (
                    <div key={c.client} className="flex justify-between text-xs border-b border-[var(--gvpl-border)] pb-1">
                      <span className="truncate max-w-[200px] font-medium">{c.client}</span>
                      <span className="font-mono font-bold text-[var(--gvpl-accent)]">{c.qty} Sets</span>
                    </div>
                  ))}
                </div>
              )}
              <div className="pt-2 border-t border-[var(--gvpl-border)]">
                <div className="text-xs font-bold mb-1.5 flex items-center gap-1">
                  <Pin className="w-3.5 h-3.5 text-amber-500" /> Pinned Certificates ({analytics.pinnedMtcs.length})
                </div>
                {analytics.pinnedMtcs.slice(0, 3).map((m) => (
                  <div key={m.id} className="flex items-center justify-between text-xs py-1">
                    <span className="font-mono">{m.no} ({m.material})</span>
                    <span className="font-mono font-semibold">{availableMtcQty(m)} bal</span>
                  </div>
                ))}
                {analytics.activeDispatches.length > 0 && (
                  <div className="mt-2 pt-2 border-t border-[var(--gvpl-border)] text-xs text-amber-700 dark:text-amber-300 flex items-center justify-between">
                    <span>{analytics.activeDispatches.length} Physical MTC(s) out with clients</span>
                    <button
                      type="button"
                      onClick={() => setSubTab('DISPATCH')}
                      className="font-semibold underline"
                    >
                      Track
                    </button>
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* TAB 2: FORGE / MTC INTAKE */}
      {subTab === 'INTAKE' && (
        <form
          onSubmit={(e) => void handleIntakeSubmit(e)}
          className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-5 space-y-4"
        >
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold">New IBR Certificate Intake (MTC Vault)</h3>
            <span className="text-xs text-[var(--gvpl-text-meta)]">Default Document Custody: OFFICE</span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 text-xs">
            <label className="space-y-1">
              <span className="font-semibold">MTC Serial No. *</span>
              <input
                value={inNo}
                onChange={(e) => setInNo(e.target.value)}
                placeholder="e.g. GVPL/IBR/26/001"
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                required
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold">Certification Date *</span>
              <input
                type="date"
                max={todayIsoDate()}
                value={inDate}
                onChange={(e) => setInDate(e.target.value)}
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                required
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold">Heat / Melt Number</span>
              <input
                value={inHeat}
                onChange={(e) => setInHeat(e.target.value)}
                placeholder="e.g. HT-A105-77"
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold">Material Specification *</span>
              <input
                list="ibr_material_specs"
                value={inMat}
                onChange={(e) => setInMat(e.target.value)}
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                required
              />
              <datalist id="ibr_material_specs">
                {IBR_MATERIAL_SPECS.map((sp) => (
                  <option key={sp} value={sp} />
                ))}
              </datalist>
            </label>
            <label className="space-y-1">
              <span className="font-semibold">Purchase Invoice / GRN No.</span>
              <input
                value={inInv}
                onChange={(e) => setInInv(e.target.value)}
                placeholder="e.g. INV-8842 / GI-12"
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold">Inward Quantity (Sets) *</span>
              <input
                type="number"
                min={1}
                step="1"
                value={inQty}
                onChange={(e) => setInQty(e.target.value)}
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                required
              />
            </label>
            <label className="space-y-1 sm:col-span-2">
              <span className="font-semibold">Detailed Forging / Item Description *</span>
              <input
                value={inDesc}
                onChange={(e) => setInDesc(e.target.value)}
                placeholder="e.g. 20mm x 800# Forged Body & Bonnet"
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                required
              />
            </label>
            <label className="space-y-1">
              <span className="font-semibold flex items-center gap-1">
                <Lock className="w-3 h-3 text-amber-500" /> Client-Specific Lock (Optional)
              </span>
              <input
                list="ibr_client_list"
                value={inLock}
                onChange={(e) => setInLock(e.target.value)}
                placeholder="Leave blank for Open Stock"
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              />
              <datalist id="ibr_client_list">
                {customerNames.map((cn) => (
                  <option key={cn} value={cn} />
                ))}
              </datalist>
            </label>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-2 border-t border-[var(--gvpl-border)]">
            <div className="space-y-2 text-xs">
              <label className="block space-y-1">
                <span className="font-semibold">Initial Note / Remark</span>
                <input
                  value={inRemark}
                  onChange={(e) => setInRemark(e.target.value)}
                  placeholder="Optional forge / IBR witness note"
                  className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                />
              </label>
              <label className="inline-flex items-center gap-2 pt-2 cursor-pointer">
                <input type="checkbox" checked={inPinned} onChange={(e) => setInPinned(e.target.checked)} />
                <span className="font-semibold">Pin certificate to IBR Dashboard</span>
              </label>
            </div>
            <div className="space-y-2">
              <DriveAttachmentControl
                value={inDraftDoc}
                onChange={(val) => {
                  setInDraftDoc(val);
                  if (val) setInDocs((prev) => Array.from(new Set([...prev, val])));
                }}
                categoryPrefix="IBR_MTC"
                refNo={inNo.trim() || 'IBR_MTC'}
                label="Attach Scanned IBR MTC PDF / Photo (5 TB Google Drive + Inline Fallback)"
              />
              {inDocs.length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  {inDocs.map((d, i) => (
                    <span key={i} className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[var(--gvpl-header)] text-[11px]">
                      <DriveRowAttachmentChip value={d} />
                      <button
                        type="button"
                        onClick={() => setInDocs((prev) => prev.filter((_, idx) => idx !== i))}
                        className="text-rose-500 font-bold ml-1"
                      >
                        ×
                      </button>
                    </span>
                  ))}
                </div>
              )}
            </div>
          </div>

          <div className="flex justify-end gap-2">
            <button
              type="submit"
              disabled={!canWrite}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95 disabled:opacity-50"
            >
              <FileCheck2 className="w-4 h-4" /> Save IBR Certificate to Vault
            </button>
          </div>
        </form>
      )}

      {/* TAB 3: CENTRAL STOCK LEDGER */}
      {subTab === 'STOCK_LEDGER' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 text-xs">
            <input
              value={ledgerSearch}
              onChange={(e) => setLedgerSearch(e.target.value)}
              placeholder="Search MTC No, Heat, Material, Desc, Client..."
              className="flex-1 min-w-[200px] px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            />
            <select
              value={ledgerMatFilter}
              onChange={(e) => setLedgerMatFilter(e.target.value)}
              className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            >
              <option value="ALL">All Materials</option>
              {uniqueMaterials.map((m) => (
                <option key={m} value={m}>{m}</option>
              ))}
            </select>
            <select
              value={ledgerLocFilter}
              onChange={(e) => setLedgerLocFilter(e.target.value as 'ALL' | 'OFFICE' | 'EXTERNAL')}
              className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            >
              <option value="ALL">All Custody Locations</option>
              <option value="OFFICE">In-House (OFFICE)</option>
              <option value="EXTERNAL">External Clients</option>
            </select>
            <select
              value={ledgerSort}
              onChange={(e) => setLedgerSort(e.target.value as 'NO' | 'MAT' | 'AVAIL' | 'LOC')}
              className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            >
              <option value="NO">Sort: MTC No</option>
              <option value="AVAIL">Sort: High Balance</option>
              <option value="MAT">Sort: Material</option>
              <option value="LOC">Sort: Custody</option>
            </select>
            <label className="inline-flex items-center gap-1.5 px-2 py-1 rounded border border-[var(--gvpl-border)] cursor-pointer">
              <input type="checkbox" checked={ledgerLowOnly} onChange={(e) => setLedgerLowOnly(e.target.checked)} />
              <span>Low Stock (&lt;{lowStockThreshold})</span>
            </label>
          </div>

          {selectedIds.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-blue-400/50 bg-blue-500/10 px-3 py-2 text-xs">
              <span className="font-bold">{selectedIds.length} MTC(s) selected</span>
              <div className="flex flex-wrap gap-2">
                {canModify && (
                  <button
                    type="button"
                    onClick={() => void handleBulkTransfer('OFFICE')}
                    className="px-2.5 py-1 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] font-semibold"
                  >
                    Return Custody to OFFICE
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    const rows = ibrMtcs.filter((m) => selectedIds.includes(m.id));
                    exportToCsv(
                      'ibr_selected_mtcs.csv',
                      ['MTC No', 'Cert Date', 'Heat No', 'Material', 'Description', 'Qty', 'Used', 'Balance', 'Custody', 'Lock'],
                      rows.map((m) => [
                        m.no,
                        m.certDate,
                        m.heatNo,
                        m.material,
                        m.description,
                        m.qty,
                        m.used,
                        availableMtcQty(m),
                        m.custodyLocation,
                        m.clientLock || 'Open',
                      ])
                    );
                  }}
                  className="px-2.5 py-1 rounded bg-[var(--gvpl-card)] border border-[var(--gvpl-border)] font-semibold"
                >
                  Export Selected CSV
                </button>
                {canDelete && (
                  <button
                    type="button"
                    onClick={handleBulkDelete}
                    className="px-2.5 py-1 rounded bg-rose-600 text-white font-semibold"
                  >
                    Bulk Delete
                  </button>
                )}
              </div>
            </div>
          )}

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-2 py-2.5 text-center">
                    <input
                      type="checkbox"
                      checked={filteredMtcs.length > 0 && selectedIds.length === filteredMtcs.length}
                      onChange={(e) =>
                        setSelectedIds(e.target.checked ? filteredMtcs.map((m) => m.id) : [])
                      }
                    />
                  </th>
                  <th className="px-3 py-2.5 text-left">MTC No. & Date</th>
                  <th className="px-3 py-2.5 text-left">Heat & Material</th>
                  <th className="px-3 py-2.5 text-left">Forging Description</th>
                  <th className="px-3 py-2.5 text-right">Total / Used / Bal</th>
                  <th className="px-3 py-2.5 text-left">Custody & Client Lock</th>
                  <th className="px-3 py-2.5 text-center">Docs</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredMtcs.length === 0 ? (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No matching IBR MTC certificates found.
                    </td>
                  </tr>
                ) : (
                  filteredMtcs.map((m) => {
                    const avail = availableMtcQty(m);
                    const isLow = avail < lowStockThreshold;
                    const docs = parseIbrDocs(m.docsJson);
                    return (
                      <tr key={m.id} className={isLow ? 'bg-amber-500/5 hover:bg-amber-500/10' : 'hover:bg-[var(--gvpl-header)]/50'}>
                        <td className="px-2 py-2 text-center">
                          <input
                            type="checkbox"
                            checked={selectedIds.includes(m.id)}
                            onChange={(e) =>
                              setSelectedIds((prev) =>
                                e.target.checked ? [...prev, m.id] : prev.filter((x) => x !== m.id)
                              )
                            }
                          />
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)] flex items-center gap-1">
                            {m.pinned && <Pin className="w-3 h-3 text-amber-500" />}
                            {m.no}
                          </div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{m.certDate}</div>
                        </td>
                        <td className="px-3 py-2">
                          <div className="font-mono font-semibold">{m.heatNo || '-'}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-sec)]">{m.material}</div>
                        </td>
                        <td className="px-3 py-2 max-w-[240px]">
                          <div className="font-medium truncate">{m.description}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">Inv: {m.invoiceNo || '-'}</div>
                        </td>
                        <td className="px-3 py-2 text-right font-mono">
                          <div>{m.qty} / {m.used}</div>
                          <div className={`font-bold ${avail === 0 ? 'text-rose-600' : isLow ? 'text-amber-600' : 'text-emerald-600'}`}>
                            {avail} Sets Bal
                          </div>
                        </td>
                        <td className="px-3 py-2">
                          <div className="flex flex-col gap-1 items-start">
                            <StatusBadge
                              label={m.custodyLocation === 'OFFICE' ? 'At OFFICE' : `With ${m.custodyLocation}`}
                            />
                            {m.clientLock ? (
                              <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-amber-700 dark:text-amber-300">
                                <Lock className="w-3 h-3" /> Lock: {m.clientLock}
                              </span>
                            ) : (
                              <span className="text-[10px] text-[var(--gvpl-text-meta)]">Open (Any Client)</span>
                            )}
                          </div>
                        </td>
                        <td className="px-3 py-2 text-center">
                          {docs.length > 0 ? <DriveRowAttachmentChip value={docs[0]} /> : <span className="text-[var(--gvpl-text-meta)]">-</span>}
                        </td>
                        <td className="px-3 py-2 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ibr-release',
                                label: 'Release Stock',
                                shortLabel: 'Release',
                                tone: 'success',
                                inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                                hidden: !(canModify && avail > 0),
                                onClick: () => {
                                  setReleaseMtc(m);
                                  setRelClient(m.clientLock || '');
                                  setRelQty('1');
                                  setRelDate(todayIsoDate());
                                },
                              },
                              {
                                id: 'ibr-pin',
                                label: m.pinned ? 'Unpin MTC' : 'Pin MTC',
                                icon: m.pinned ? <PinOff className="w-3.5 h-3.5 text-amber-500" /> : <Pin className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)]',
                                onClick: () => void handleTogglePin(m),
                              },
                              {
                                id: 'ibr-trace',
                                label: 'View Traceability',
                                icon: <GitBranch className="w-3.5 h-3.5" />,
                                tone: 'indigo',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-indigo-600 hover:bg-indigo-50 dark:hover:bg-indigo-950/40',
                                onClick: () => {
                                  setTraceMtcId(m.id);
                                  setSubTab('TRACEABILITY');
                                },
                              },
                              {
                                id: 'ibr-dup',
                                label: 'Duplicate MTC',
                                icon: <Copy className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded hover:bg-[var(--gvpl-header)]',
                                hidden: !canModify,
                                onClick: () => void handleDuplicateMtc(m),
                              },
                              {
                                id: 'ibr-edit',
                                label: 'Edit (Locked if used or dispatched)',
                                icon: <Edit2 className="w-3.5 h-3.5" />,
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-amber-600 hover:bg-amber-50 dark:hover:bg-amber-950/40',
                                hidden: !canModify,
                                onClick: () => void handleOpenEditMtc(m),
                              },
                              {
                                id: 'ibr-del',
                                label: 'Delete MTC',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !canDelete,
                                onClick: () => handleDeleteMtc(m),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 4: SALES ORDERS & AUTO-SIZE MATCHING */}
      {subTab === 'ORDERS' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 text-xs">
            <div className="flex flex-wrap items-center gap-2">
              <input
                value={orderSearch}
                onChange={(e) => setOrderSearch(e.target.value)}
                placeholder="Search SO No, PO, Client, Valve Spec..."
                className="w-64 px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              />
              <select
                value={orderSourceFilter}
                onChange={(e) => setOrderSourceFilter(e.target.value as 'ALL' | 'LIVE_ERP_SO' | 'MANUAL_IBR')}
                className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              >
                <option value="ALL">All Orders (Live ERP SO + IBR Manual)</option>
                <option value="LIVE_ERP_SO">Live ERP Sales Orders Only</option>
                <option value="MANUAL_IBR">Manual IBR Orders Only</option>
              </select>
              <label className="inline-flex items-center gap-1.5 cursor-pointer">
                <input type="checkbox" checked={orderOpenOnly} onChange={(e) => setOrderOpenOnly(e.target.checked)} />
                <span>Open Pending Only</span>
              </label>
            </div>
            {canWrite && (
              <button
                type="button"
                onClick={() => setShowOrderModal(true)}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
              >
                <Plus className="w-3.5 h-3.5" /> Add Manual IBR Order
              </button>
            )}
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">Order / Source</th>
                  <th className="px-3 py-2.5 text-left">Client & PO</th>
                  <th className="px-3 py-2.5 text-left">Valve Order Spec & Auto Forging Size</th>
                  <th className="px-3 py-2.5 text-right">Order / Pend</th>
                  <th className="px-3 py-2.5 text-left">Live MTC Match, Lock & Custody Holder</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredOrders.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No matching Sales Orders or manual IBR orders found.
                    </td>
                  </tr>
                ) : (
                  filteredOrders.map((o) => {
                    const match = matchIbrForOrderLine(
                      o.description,
                      o.clientName,
                      o.pending,
                      ibrMtcs,
                      o.specificClient
                    );
                    return (
                      <tr key={o.rowKey} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{o.orderNo}</div>
                          <div className="flex items-center gap-1 mt-0.5">
                            <StatusBadge
                              label={o.source === 'LIVE_ERP_SO' ? 'ERP SO' : 'IBR Manual'}
                            />
                            <span className="text-[10px] font-mono text-[var(--gvpl-text-meta)]">{o.orderDate}</span>
                          </div>
                        </td>
                        <td className="px-3 py-2.5">
                          <div className="font-semibold">{o.clientName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">PO: {o.poNo} • {o.srNo}</div>
                        </td>
                        <td className="px-3 py-2.5 max-w-[260px]">
                          <div className="font-medium truncate">{o.description}</div>
                          <div className="text-[11px] font-mono text-indigo-600 dark:text-indigo-400">
                            Need Forging: {match.spec.calculatedForgingMm > 0 ? `${match.spec.calculatedForgingMm}mm` : '?'} {match.spec.materialKey || ''} {match.spec.isFullBore ? '(FB +1)' : ''}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono">
                          <div>{o.qty} Sets</div>
                          <div className={`font-bold ${o.pending > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>
                            {o.pending} Pend
                          </div>
                        </td>
                        <td className="px-3 py-2.5">
                          <div className="space-y-1">
                            <div className="flex items-center gap-1.5">
                              <StatusBadge label={`${match.statusLabel} (${match.totalAvailable})`} />
                            </div>
                            {match.candidates.slice(0, 2).map((c) => (
                              <div key={c.mtc.id} className="text-[11px] flex flex-wrap items-center gap-1 text-[var(--gvpl-text-sec)]">
                                <span className="font-mono font-bold">{c.mtc.no}</span>
                                <span>({c.available} sets)</span>
                                <span className="px-1.5 py-0.2 rounded bg-[var(--gvpl-header)]">{c.ownershipLabel}</span>
                                <span className="px-1.5 py-0.2 rounded bg-[var(--gvpl-header)]">{c.custodyLabel}</span>
                              </div>
                            ))}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ibr-alloc',
                                label: 'Allocate & Consume',
                                tone: 'success',
                                inlineClassName: 'px-2.5 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white hover:bg-emerald-700',
                                hidden: !(canModify && o.pending > 0 && match.candidates.length > 0),
                                onClick: () => {
                                  setAllocatingOrder(o);
                                  setAllocMtcId(match.candidates[0].mtc.id);
                                  setAllocQty(String(Math.min(o.pending, match.candidates[0].available)));
                                  setAllocDate(todayIsoDate());
                                },
                              },
                              {
                                id: 'ibr-ord-del',
                                label: 'Delete Manual IBR Order',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !(canDelete && o.manualRecord),
                                onClick: () =>
                                  void deleteRecord(
                                    FIRESTORE_COLLECTIONS.IBR_ORDERS,
                                    o.manualRecord!.id,
                                    'Quality → IBR Order',
                                    o.orderNo
                                  ),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 5: LOGISTICS & MTC CUSTODY DISPATCH */}
      {subTab === 'DISPATCH' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <form
            onSubmit={(e) => void handleDispatchCustody(e)}
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3 text-xs h-fit"
          >
            <h3 className="text-sm font-bold flex items-center gap-1.5">
              <Send className="w-4 h-4 text-[var(--gvpl-accent)]" /> Dispatch Original MTC (OFFICE Only)
            </h3>
            <label className="block space-y-1">
              <span className="font-semibold">In-Office MTC *</span>
              <select
                value={dispMtcId}
                onChange={(e) => setDispMtcId(e.target.value)}
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                required
              >
                <option value="">-- Select MTC at OFFICE ({officeMtcs.length}) --</option>
                {officeMtcs.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.no} | {m.material} | {availableMtcQty(m)} bal {m.clientLock ? `[Lock: ${m.clientLock}]` : ''}
                  </option>
                ))}
              </select>
            </label>
            <label className="block space-y-1">
              <span className="font-semibold">Client / Custodian *</span>
              <input
                list="ibr_client_list_disp"
                value={dispClient}
                onChange={(e) => setDispClient(e.target.value)}
                placeholder="Customer or Project Entity"
                className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                required
              />
              <datalist id="ibr_client_list_disp">
                {customerNames.map((cn) => (
                  <option key={cn} value={cn} />
                ))}
              </datalist>
            </label>
            <div className="grid grid-cols-2 gap-2">
              <label className="space-y-1">
                <span className="font-semibold">Courier / Rec No.</span>
                <input
                  value={dispRecNo}
                  onChange={(e) => setDispRecNo(e.target.value)}
                  className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Invoice No.</span>
                <input
                  value={dispInvNo}
                  onChange={(e) => setDispInvNo(e.target.value)}
                  className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Customer PO</span>
                <input
                  value={dispPo}
                  onChange={(e) => setDispPo(e.target.value)}
                  className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Dispatch Date *</span>
                <input
                  type="date"
                  value={dispDate}
                  onChange={(e) => setDispDate(e.target.value)}
                  className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                  required
                />
              </label>
            </div>
            <button
              type="submit"
              disabled={!canWrite}
              className="w-full py-2 rounded-md font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95 disabled:opacity-50"
            >
              Confirm Custody Dispatch
            </button>
          </form>

          <div className="lg:col-span-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">MTC & Rec No.</th>
                  <th className="px-3 py-2.5 text-left">Client / Invoice / PO</th>
                  <th className="px-3 py-2.5 text-left">Dispatch / Aging</th>
                  <th className="px-3 py-2.5 text-left">Status</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {ibrMoves.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No physical MTC dispatches logged yet.
                    </td>
                  </tr>
                ) : (
                  ibrMoves.map((mv) => {
                    const age = daysSinceDate(mv.dispatchDate);
                    const mtc = ibrMtcs.find((m) => m.id === mv.mtcId);
                    return (
                      <tr key={mv.id} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{mv.mtcNo}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">Rec: {mv.recNo || '-'}</div>
                        </td>
                        <td className="px-3 py-2.5">
                          <div className="font-semibold">{mv.clientName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                            Inv: {mv.invoiceNo || '-'} | PO: {mv.poNo || '-'}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 font-mono">
                          <div>{mv.dispatchDate}</div>
                          <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                            {mv.returned ? `Returned ${mv.returnDate}` : `${age} days out`}
                          </div>
                        </td>
                        <td className="px-3 py-2.5">
                          <StatusBadge label={mv.returned ? 'RETURNED' : 'WITH CLIENT'} />
                        </td>
                        <td className="px-3 py-2.5 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ibr-gatepass',
                                label: 'Print Returnable Gate Pass',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                tone: 'primary',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-sky-600 hover:bg-sky-50 dark:hover:bg-sky-950/40',
                                onClick: () => openBrandedPrintPopup(buildIbrGatePassHtml(companyInfo, mv, mtc), `GatePass_${mv.mtcNo}`),
                              },
                              {
                                id: 'ibr-return-office',
                                label: 'Return to OFFICE',
                                tone: 'success',
                                inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                                hidden: !(canModify && !mv.returned),
                                onClick: () => {
                                  setReturningMove(mv);
                                  setRetDateInput(todayIsoDate());
                                },
                              },
                              {
                                id: 'ibr-mv-del',
                                label: 'Delete Custody Dispatch',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !canDelete,
                                onClick: () =>
                                  void deleteRecord(FIRESTORE_COLLECTIONS.IBR_MOVES, mv.id, 'Quality → IBR', mv.mtcNo, {
                                    onCommit: async () => {
                                      if (!mv.returned && mtc) {
                                        const otherActive = ibrMoves.some(
                                          (other) => other.id !== mv.id && other.mtcId === mv.mtcId && !other.returned
                                        );
                                        if (!otherActive) {
                                          await saveRecord(
                                            FIRESTORE_COLLECTIONS.IBR_MTCS,
                                            mtc.id,
                                            { ...mtc, custodyLocation: 'OFFICE' },
                                            'Quality → IBR',
                                            mtc.no
                                          );
                                        }
                                      }
                                    },
                                  }),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 6: CONSUMPTION & QC INSPECTION LOGS */}
      {subTab === 'LOGS' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 text-xs">
            <input
              value={logSearch}
              onChange={(e) => setLogSearch(e.target.value)}
              placeholder="Search MTC, Client, Order, SR, QC Report No, PRC..."
              className="flex-1 min-w-[220px] px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            />
            <select
              value={logStatusFilter}
              onChange={(e) => setLogStatusFilter(e.target.value)}
              className="px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            >
              <option value="ALL">All Statuses</option>
              <option value="MTC SEND PENDING">MTC SEND PENDING</option>
              <option value="MTC SENT">MTC SENT</option>
              <option value="MTC ALREADY THERE">MTC ALREADY THERE</option>
              <option value="INSPECTION PENDING">INSPECTION PENDING (Ghanshyam Valves)</option>
              <option value="INSPECTION OK">INSPECTION OK</option>
              <option value="OK">OK</option>
            </select>
          </div>

          <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
            <table className="w-full text-xs">
              <thead className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] text-[var(--gvpl-text-sec)]">
                <tr>
                  <th className="px-3 py-2.5 text-left">Date & MTC No.</th>
                  <th className="px-3 py-2.5 text-left">Client / Order / SR</th>
                  <th className="px-3 py-2.5 text-right">Qty</th>
                  <th className="px-3 py-2.5 text-left">Workflow & QC Status</th>
                  <th className="px-3 py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--gvpl-border)]">
                {filteredLogs.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="px-4 py-8 text-center text-[var(--gvpl-text-meta)]">
                      No consumption logs found.
                    </td>
                  </tr>
                ) : (
                  filteredLogs.map((l) => {
                    const mtc = ibrMtcs.find((m) => m.id === l.mtcId);
                    const tone =
                      l.status === 'INSPECTION OK' || l.status === 'OK' || l.status === 'MTC ALREADY THERE'
                        ? 'SUCCESS'
                        : l.status === 'MTC SENT'
                          ? 'INFO'
                          : 'WARNING';
                    return (
                      <tr key={l.id} className="hover:bg-[var(--gvpl-header)]/50">
                        <td className="px-3 py-2.5">
                          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{l.mtcNo}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">{l.logDate}</div>
                        </td>
                        <td className="px-3 py-2.5">
                          <div className="font-semibold">{l.clientName}</div>
                          <div className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">
                            Order: {l.orderNo || '-'} • SR: {l.srNo || '-'} {l.prcNo ? `• PRC: ${l.prcNo}` : ''}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-right font-mono font-bold">{l.qty} Sets</td>
                        <td className="px-3 py-2.5">
                          <div className="flex flex-col gap-1 items-start">
                            <StatusBadge label={l.status} className={tone === 'SUCCESS' ? 'border-emerald-500/40' : ''} />
                            {l.insNo && (
                              <span className="text-[11px] font-mono text-emerald-700 dark:text-emerald-300">
                                QC: {l.insNo} ({l.insDate})
                              </span>
                            )}
                            {l.sentDate && <span className="text-[11px] font-mono text-[var(--gvpl-text-meta)]">Sent: {l.sentDate}</span>}
                          </div>
                        </td>
                        <td className="px-3 py-2.5 text-right">
                          <AdaptiveRowActions
                            align="right"
                            actions={[
                              {
                                id: 'ibr-verify-qc',
                                label: 'Verify QC',
                                tone: 'warning',
                                inlineClassName: 'px-2 py-1 rounded text-[11px] font-semibold bg-amber-600 text-white',
                                hidden: !(canModify && l.status === 'INSPECTION PENDING'),
                                onClick: () => {
                                  setInspectingLog(l);
                                  setInsDateInput(todayIsoDate());
                                  setInsNoInput('');
                                },
                              },
                              {
                                id: 'ibr-slip',
                                label: 'Print Consumption Slip',
                                icon: <Printer className="w-3.5 h-3.5" />,
                                tone: 'primary',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-sky-600 hover:bg-sky-50 dark:hover:bg-sky-950/40',
                                onClick: () => openBrandedPrintPopup(buildIbrConsumptionSlipHtml(companyInfo, l, mtc), `Slip_${l.mtcNo}`),
                              },
                              {
                                id: 'ibr-log-del',
                                label: 'Delete & Reverse Stock Balance',
                                icon: <Trash2 className="w-3.5 h-3.5" />,
                                group: 'delete',
                                iconOnlyInline: true,
                                inlineClassName: 'p-1.5 rounded text-rose-600 hover:bg-rose-50 dark:hover:bg-rose-950/40',
                                hidden: !canDelete,
                                onClick: () => handleDeleteLogWithReversal(l),
                              },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* TAB 7: TRACEABILITY & REPORTS */}
      {subTab === 'TRACEABILITY' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 text-xs">
            <select
              value={activeTraceMtc?.id || ''}
              onChange={(e) => setTraceMtcId(e.target.value)}
              className="min-w-[280px] px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
            >
              {ibrMtcs.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.no} | {m.heatNo || '-'} | {m.material} ({availableMtcQty(m)} bal)
                </option>
              ))}
            </select>
            {activeTraceMtc && (
              <button
                type="button"
                onClick={() =>
                  openBrandedPrintPopup(
                    buildIbrTraceabilityReportHtml(companyInfo, activeTraceMtc, ibrLogs, ibrMoves),
                    `Trace_${activeTraceMtc.no}`
                  )
                }
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
              >
                <Printer className="w-3.5 h-3.5" /> Print Full Traceability Report
              </button>
            )}
          </div>

          {!activeTraceMtc ? (
            <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-8 text-center text-xs text-[var(--gvpl-text-meta)]">
              Add an IBR MTC certificate first to inspect lifecycle traceability and QR tags.
            </div>
          ) : (
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
              {/* Metadata + QR Tag + Docs */}
              <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3 text-xs">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <div className="font-mono text-sm font-bold text-[var(--gvpl-accent)]">{activeTraceMtc.no}</div>
                    <div className="font-semibold">{activeTraceMtc.description}</div>
                    <div className="text-[var(--gvpl-text-meta)]">
                      Heat: <b>{activeTraceMtc.heatNo || '-'}</b> • {activeTraceMtc.material}
                    </div>
                    <div className="mt-1 flex flex-wrap gap-1">
                      <StatusBadge label={`Custody: ${activeTraceMtc.custodyLocation}`} />
                      {activeTraceMtc.clientLock && <StatusBadge label={`Lock: ${activeTraceMtc.clientLock}`} />}
                    </div>
                  </div>
                  <div
                    className="p-1.5 bg-white rounded border border-[var(--gvpl-border)]"
                    dangerouslySetInnerHTML={{
                      __html: generateQrSvg(
                        `GVPL ERP | MTC: ${activeTraceMtc.no} | HEAT: ${activeTraceMtc.heatNo} | AUTH: IBR`,
                        92
                      ),
                    }}
                  />
                </div>
                <div className="grid grid-cols-3 gap-2 pt-2 border-t border-[var(--gvpl-border)] text-center">
                  <div className="p-2 rounded bg-[var(--gvpl-bg)]">
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">Inward</div>
                    <div className="font-mono font-bold">{activeTraceMtc.qty}</div>
                  </div>
                  <div className="p-2 rounded bg-[var(--gvpl-bg)]">
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">Used</div>
                    <div className="font-mono font-bold text-amber-600">{activeTraceMtc.used}</div>
                  </div>
                  <div className="p-2 rounded bg-[var(--gvpl-bg)]">
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">Balance</div>
                    <div className="font-mono font-bold text-emerald-600">{availableMtcQty(activeTraceMtc)}</div>
                  </div>
                </div>
                <div className="pt-2 border-t border-[var(--gvpl-border)] space-y-1.5">
                  <div className="font-bold">Scanned Documents & Remarks</div>
                  <div className="flex flex-wrap gap-1.5">
                    {parseIbrDocs(activeTraceMtc.docsJson).map((d, idx) => (
                      <DriveRowAttachmentChip key={idx} value={d} />
                    ))}
                  </div>
                  <div className="space-y-1 max-h-32 overflow-y-auto">
                    {parseIbrRemarks(activeTraceMtc.remarksJson).map((rm, idx) => (
                      <div key={idx} className="p-1.5 rounded bg-[var(--gvpl-bg)] text-[11px]">
                        <span className="font-semibold">{rm.by}</span> ({rm.date}): {rm.text}
                      </div>
                    ))}
                  </div>
                  {canModify && (
                    <div className="flex gap-1.5 pt-1">
                      <input
                        value={remarkDraft}
                        onChange={(e) => setRemarkDraft(e.target.value)}
                        placeholder="Append traceability note..."
                        className="flex-1 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                      />
                      <button
                        type="button"
                        onClick={() => void handleAddTraceRemark()}
                        className="px-2.5 py-1 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
                      >
                        Add
                      </button>
                    </div>
                  )}
                </div>
              </div>

              {/* Lifecycle Tree + Running Ledger */}
              <div className="lg:col-span-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3 text-xs">
                <h3 className="text-sm font-bold flex items-center gap-1.5">
                  <GitBranch className="w-4 h-4 text-[var(--gvpl-accent)]" /> Lifecycle Tree & Running Ledger
                </h3>
                <div className="space-y-2 border-l-2 border-[var(--gvpl-accent)] pl-3">
                  <div>
                    <div className="font-bold">1. MTC ENTRY ({activeTraceMtc.certDate})</div>
                    <div className="text-[var(--gvpl-text-sec)]">
                      Inwarded {activeTraceMtc.qty} sets ({activeTraceMtc.material}) • Inv: {activeTraceMtc.invoiceNo || '-'} • Initial Custody: OFFICE
                    </div>
                  </div>
                  {ibrLogs
                    .filter((l) => l.mtcId === activeTraceMtc.id)
                    .map((l) => (
                      <div key={l.id} className="pt-1 border-t border-[var(--gvpl-border)]">
                        <div className="font-semibold">
                          2. CONSUMPTION ({l.logDate}) — {l.clientName} (−{l.qty} Sets)
                        </div>
                        <div className="text-[var(--gvpl-text-sec)]">
                          Order: {l.orderNo || '-'} • SR: {l.srNo || '-'} • Status: <b>{l.status}</b> {l.insNo ? `(${l.insNo})` : ''}
                        </div>
                      </div>
                    ))}
                  {ibrMoves
                    .filter((mv) => mv.mtcId === activeTraceMtc.id)
                    .map((mv) => (
                      <div key={mv.id} className="pt-1 border-t border-[var(--gvpl-border)]">
                        <div className="font-semibold">
                          3. PHYSICAL CUSTODY ({mv.dispatchDate}) — Dispatched to {mv.clientName}
                        </div>
                        <div className="text-[var(--gvpl-text-sec)]">
                          Rec: {mv.recNo || '-'} • Inv: {mv.invoiceNo || '-'} • {mv.returned ? `Returned to OFFICE on ${mv.returnDate}` : 'Currently Held by Client'}
                        </div>
                      </div>
                    ))}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Pending MTC Status Manager Modal */}
      {pendingSendModalOpen && (
        <Modal
          open={pendingSendModalOpen}
          title={`Pending Physical MTC Dispatch Queue (${analytics.pendingSendLogs.length})`}
          onClose={() => setPendingSendModalOpen(false)}
          maxWidthClass="max-w-3xl"
        >
          <div className="space-y-2 text-xs">
            {analytics.pendingSendLogs.length === 0 ? (
              <div className="py-6 text-center text-[var(--gvpl-text-meta)]">All physical IBR MTCs are synced!</div>
            ) : (
              analytics.pendingSendLogs.map((l) => (
                <div key={l.id} className="flex items-center justify-between gap-2 p-2.5 rounded border border-[var(--gvpl-border)]">
                  <div>
                    <div className="font-mono font-bold text-[var(--gvpl-accent)]">{l.mtcNo} • {l.clientName}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                      Order: {l.orderNo || '-'} • {l.qty} Sets • Consumed: {l.logDate} ({daysSinceDate(l.logDate)}d ago)
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <StatusBadge label={l.status} />
                    {l.status === 'MTC SEND PENDING' && (
                      <button
                        type="button"
                        onClick={() => {
                          setDispMtcId(l.mtcId);
                          setDispClient(l.clientName);
                          setPendingSendModalOpen(false);
                          setSubTab('DISPATCH');
                        }}
                        className="px-2.5 py-1 rounded bg-[var(--gvpl-accent)] text-white font-semibold"
                      >
                        Proceed to Dispatch
                      </button>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>
        </Modal>
      )}

      {/* Release Stock Modal */}
      {releaseMtc && (
        <Modal open={Boolean(releaseMtc)} title={`Release IBR Stock — ${releaseMtc.no}`} onClose={() => setReleaseMtc(null)}>
          <div className="space-y-3 text-xs">
            <div className="p-2.5 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
              <div>Desc: <b>{releaseMtc.description}</b> • Spec: <b>{releaseMtc.material}</b></div>
              <div>Available Balance: <b className="text-emerald-600">{availableMtcQty(releaseMtc)} Sets</b> • Custody: <b>{releaseMtc.custodyLocation}</b></div>
              {releaseMtc.clientLock && <div className="text-amber-600 font-bold">Client Lock: {releaseMtc.clientLock}</div>}
            </div>
            <label className="block space-y-1">
              <span className="font-semibold">Client / Project Entity *</span>
              <input
                list="ibr_rel_clients"
                value={relClient}
                onChange={(e) => setRelClient(e.target.value)}
                className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
              />
              <datalist id="ibr_rel_clients">
                <option value="Ghanshyam Valves Pvt Ltd" />
                {customerNames.map((c) => <option key={c} value={c} />)}
              </datalist>
            </label>
            <div className="grid grid-cols-2 gap-2">
              <label className="space-y-1">
                <span className="font-semibold">Order / PO No.</span>
                <input value={relOrder} onChange={(e) => setRelOrder(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">SR No.</span>
                <input value={relSr} onChange={(e) => setRelSr(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Release Qty (Sets) *</span>
                <input type="number" min={1} max={availableMtcQty(releaseMtc)} value={relQty} onChange={(e) => setRelQty(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Release Date *</span>
                <input type="date" value={relDate} onChange={(e) => setRelDate(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setReleaseMtc(null)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
              <button type="button" onClick={() => void handleReleaseSubmit()} className="px-3 py-1.5 rounded bg-emerald-600 text-white font-semibold">Confirm Release</button>
            </div>
          </div>
        </Modal>
      )}

      {/* Edit Guarded MTC Modal */}
      {editingMtc && (
        <Modal open={Boolean(editingMtc)} title={`Edit MTC — ${editingMtc.no}`} onClose={() => setEditingMtc(null)}>
          <div className="space-y-3 text-xs">
            <div className="grid grid-cols-2 gap-2">
              <label className="space-y-1">
                <span className="font-semibold">MTC Serial No. *</span>
                <input value={editNo} onChange={(e) => setEditNo(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Cert Date *</span>
                <input type="date" max={todayIsoDate()} value={editDate} onChange={(e) => setEditDate(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <label className="space-y-1">
                <span className="font-semibold">Heat / Melt No.</span>
                <input value={editHeat} onChange={(e) => setEditHeat(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Material Spec</span>
                <select value={editMat} onChange={(e) => setEditMat(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                  {IBR_MATERIAL_SPECS.map((m) => (
                    <option key={m} value={m}>{m}</option>
                  ))}
                  {!(IBR_MATERIAL_SPECS as readonly string[]).includes(editMat) && <option value={editMat}>{editMat}</option>}
                </select>
              </label>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <label className="space-y-1">
                <span className="font-semibold">Purchase Invoice No.</span>
                <input value={editInv} onChange={(e) => setEditInv(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
              <label className="space-y-1">
                <span className="font-semibold">Total Inward Qty (Min {editingMtc.used})</span>
                <input type="number" min={Math.max(1, editingMtc.used)} value={editQty} onChange={(e) => setEditQty(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
              </label>
            </div>
            <label className="block space-y-1">
              <span className="font-semibold">Item / Forging Description *</span>
              <input value={editDesc} onChange={(e) => setEditDesc(e.target.value)} className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
            </label>
            <label className="block space-y-1">
              <span className="font-semibold">Client Lock (Optional)</span>
              <input list="ibr_ord_clients" value={editLock} onChange={(e) => setEditLock(e.target.value)} placeholder="Blank = Open (Any Client)" className="w-full px-3 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
            </label>
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={editPinned} onChange={(e) => setEditPinned(e.target.checked)} />
              <span>Pin to IBR Dashboard</span>
            </label>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setEditingMtc(null)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
              <button type="button" onClick={() => void handleSaveEditMtc()} className="px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold">Save Changes</button>
            </div>
          </div>
        </Modal>
      )}

      {/* Manual IBR Order Modal */}
      {showOrderModal && (
        <>
          <Modal open={showOrderModal} title="Add Manual IBR Order" maxWidthClass="max-w-2xl" onClose={() => setShowOrderModal(false)}>
            <form onSubmit={(e) => void handleCreateManualOrder(e)} className="space-y-3 text-xs">
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                <label className="space-y-1">
                  <span className="font-semibold">Order No. *</span>
                  <input value={ordNo} onChange={(e) => setOrdNo(e.target.value)} placeholder="e.g. SO/26-27/014" className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" required />
                </label>
                <label className="space-y-1">
                  <span className="font-semibold">SR No.</span>
                  <input value={ordSr} onChange={(e) => setOrdSr(e.target.value)} placeholder="e.g. 1" className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
                </label>
                <label className="space-y-1">
                  <span className="font-semibold">Order Date *</span>
                  <input type="date" value={ordDate} onChange={(e) => setOrdDate(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" required />
                </label>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                <label className="space-y-1">
                  <span className="font-semibold">Customer PO No.</span>
                  <input value={ordPo} onChange={(e) => setOrdPo(e.target.value)} placeholder="e.g. PO-9981" className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
                </label>
                <label className="space-y-1">
                  <span className="font-semibold">PO Date</span>
                  <input type="date" value={ordPoDate} onChange={(e) => setOrdPoDate(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
                </label>
              </div>
              <SearchableSelect
                label="Client Name *"
                value={ordClient}
                options={parties
                  .filter((p) => p.partyType === 'CUSTOMER' || p.partyType === 'BOTH' || p.partyType === 'LEAD')
                  .sort((a, b) => a.companyName.localeCompare(b.companyName))
                  .map((p) => ({
                    value: p.companyName,
                    label: p.companyName,
                    sublabel: [p.city, p.gstin].filter(Boolean).join(' • '),
                    badge: p.partyType,
                  }))}
                onChange={setOrdClient}
                placeholder="Search customer..."
                searchPlaceholder="Type client name, city, or GSTIN..."
                allowCustom
                addNewLabel="+ Add Customer"
                onAddNew={(query) =>
                  setQuickAddOrderTarget({ type: 'CUSTOMER', initialQuery: query, defaultPartyType: 'CUSTOMER' })
                }
              />
              <SearchableSelect
                label="Select Valve Item / Product Group *"
                value={ordItemPick}
                options={items
                  .filter((it) => it.itemType === 'FINISH_GOODS' || it.itemType === 'PRODUCT_GROUP')
                  .sort((a, b) => a.itemName.localeCompare(b.itemName))
                  .map((it) => ({
                    value: it.itemName,
                    label: it.itemName,
                    sublabel: [it.itemCode, it.category, it.materialGrade].filter(Boolean).join(' • '),
                    badge: it.itemType === 'PRODUCT_GROUP' ? 'GROUP' : `${it.stockQty || 0} ${it.uom || 'NOS'}`,
                    keywords: `${it.itemCode} ${it.materialGrade} ${it.category}`,
                  }))}
                onChange={(val) => {
                  setOrdItemPick(val);
                  if (val.trim()) setOrdDesc(val);
                }}
                placeholder="Search Finish Goods or Product Group..."
                searchPlaceholder="Type valve size, rating, grade, or code..."
                allowCustom
                addNewLabel="+ Add Finish Good Item"
                onAddNew={(query) =>
                  setQuickAddOrderTarget({ type: 'SUB_ITEM', initialQuery: query, defaultItemType: 'FINISH_GOODS' })
                }
              />
              <label className="block space-y-1">
                <span className="font-semibold">Valve Description (Editable for Auto-Forging Match) *</span>
                <input
                  value={ordDesc}
                  onChange={(e) => setOrdDesc(e.target.value)}
                  placeholder="e.g. 15mm Gate Valve 800# A105 FB IBR"
                  className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  required
                />
              </label>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                <label className="space-y-1">
                  <span className="font-semibold">Total Qty (Sets) *</span>
                  <input type="number" min={1} value={ordQty} onChange={(e) => setOrdQty(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" required />
                </label>
                <label className="space-y-1">
                  <span className="font-semibold">Specific MTC Lock Filter</span>
                  <select
                    value={ordSpecific}
                    onChange={(e) => setOrdSpecific(e.target.value)}
                    className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  >
                    <option value="">Open / Any Customer Lock</option>
                    {customerNames.map((c) => (
                      <option key={c} value={c}>{c}</option>
                    ))}
                  </select>
                </label>
              </div>
              {ordDesc.trim() && (() => {
                const preview = matchIbrForOrderLine(ordDesc, ordClient, Number(ordQty) || 0, ibrMtcs, ordSpecific);
                const top = preview.candidates[0];
                return (
                  <div className={`p-2.5 rounded-md border text-[11px] space-y-1 ${preview.candidates.length > 0 ? 'border-emerald-500/40 bg-emerald-500/10' : 'border-amber-500/40 bg-amber-500/10'}`}>
                    <div className="flex flex-wrap items-center justify-between gap-2 font-semibold">
                      <span>
                        Live Auto-Match Preview: {preview.spec.calculatedForgingMm > 0 ? `Forging ${preview.spec.calculatedForgingMm}mm` : 'Spec Scan'} {preview.spec.materialKey || ''}
                      </span>
                      <span className="font-mono">
                        {preview.candidates.length} MTC(s) • Avail {preview.totalAvailable} sets
                      </span>
                    </div>
                    {top ? (
                      <div className="font-mono text-[10.5px]">
                        Top Match: {top.mtc.no} ({top.mtc.material} • Avail {top.available} sets • {top.mtc.custodyLocation || 'OFFICE'})
                      </div>
                    ) : (
                      <div>No free IBR MTC currently matches this forging size/material. Order will wait as deficit until intake.</div>
                    )}
                  </div>
                );
              })()}
              <div className="flex justify-end gap-2 pt-1">
                <button type="button" onClick={() => setShowOrderModal(false)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
                <button type="submit" className="px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white font-semibold">Save Order</button>
              </div>
            </form>
          </Modal>
          <ItemQuickAddModal
            target={quickAddOrderTarget}
            onClose={() => setQuickAddOrderTarget(null)}
            onCreated={(createdValue, meta) => {
              if (meta?.targetType === 'CUSTOMER') {
                setOrdClient(createdValue);
              } else if (meta?.targetType === 'SUB_ITEM') {
                setOrdItemPick(createdValue);
                setOrdDesc(createdValue);
              }
              setQuickAddOrderTarget(null);
            }}
          />
        </>
      )}

      {/* Allocate & Consume from Order Modal */}
      {allocatingOrder && (
        <Modal
          open={Boolean(allocatingOrder)}
          title={`Allocate IBR MTC for ${allocatingOrder.orderNo}`}
          onClose={() => setAllocatingOrder(null)}
        >
          {(() => {
            const match = matchIbrForOrderLine(
              allocatingOrder.description,
              allocatingOrder.clientName,
              allocatingOrder.pending,
              ibrMtcs,
              allocatingOrder.specificClient
            );
            return (
              <div className="space-y-3 text-xs">
                <div className="p-2.5 rounded bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)]">
                  <div>Client: <b>{allocatingOrder.clientName}</b> • Pending: <b>{allocatingOrder.pending} Sets</b></div>
                  <div>Spec: {allocatingOrder.description} → Forging Size: <b>{match.spec.calculatedForgingMm}mm</b></div>
                </div>
                <label className="block space-y-1">
                  <span className="font-semibold">Select Matching IBR MTC *</span>
                  <select
                    value={allocMtcId}
                    onChange={(e) => setAllocMtcId(e.target.value)}
                    className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono"
                  >
                    {match.candidates.map((c) => (
                      <option key={c.mtc.id} value={c.mtc.id}>
                        {c.mtc.no} ({c.available} sets) | {c.ownershipLabel} | {c.custodyLabel}
                      </option>
                    ))}
                  </select>
                </label>
                <div className="grid grid-cols-2 gap-2">
                  <label className="space-y-1">
                    <span className="font-semibold">Consume Qty *</span>
                    <input type="number" min={1} value={allocQty} onChange={(e) => setAllocQty(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
                  </label>
                  <label className="space-y-1">
                    <span className="font-semibold">Date *</span>
                    <input type="date" value={allocDate} onChange={(e) => setAllocDate(e.target.value)} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
                  </label>
                </div>
                <div className="flex justify-end gap-2">
                  <button type="button" onClick={() => setAllocatingOrder(null)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
                  <button type="button" onClick={() => void handleAllocateFromOrder()} className="px-3 py-1.5 rounded bg-emerald-600 text-white font-semibold">Confirm Allocation</button>
                </div>
              </div>
            );
          })()}
        </Modal>
      )}

      {/* Return Physical MTC Modal */}
      {returningMove && (
        <Modal open={Boolean(returningMove)} title={`Return MTC to OFFICE — ${returningMove.mtcNo}`} onClose={() => setReturningMove(null)}>
          <div className="space-y-3 text-xs">
            <div>Confirm physical certificate return from <b>{returningMove.clientName}</b> back to <b>OFFICE</b>.</div>
            <label className="block space-y-1">
              <span className="font-semibold">Return Date *</span>
              <input type="date" value={retDateInput} onChange={(e) => setRetDateInput(e.target.value)} className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
            </label>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setReturningMove(null)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
              <button type="button" onClick={() => void handleConfirmReturnMove()} className="px-3 py-1.5 rounded bg-emerald-600 text-white font-semibold">Mark Returned</button>
            </div>
          </div>
        </Modal>
      )}

      {/* Internal QC Verification Modal (Ghanshyam Valves) */}
      {inspectingLog && (
        <Modal open={Boolean(inspectingLog)} title={`Verify Internal QC — ${inspectingLog.mtcNo}`} onClose={() => setInspectingLog(null)}>
          <div className="space-y-3 text-xs">
            <div>Client: <b>{inspectingLog.clientName}</b> • Qty: <b>{inspectingLog.qty} Sets</b></div>
            <label className="block space-y-1">
              <span className="font-semibold">Inspection Date *</span>
              <input type="date" value={insDateInput} onChange={(e) => setInsDateInput(e.target.value)} className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
            </label>
            <label className="block space-y-1">
              <span className="font-semibold">Internal QC Inspection Report No. *</span>
              <input value={insNoInput} onChange={(e) => setInsNoInput(e.target.value)} placeholder="e.g. GVPL/QC/IBR/104" className="w-full px-2.5 py-2 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] font-mono" />
            </label>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setInspectingLog(null)} className="px-3 py-1.5 rounded border border-[var(--gvpl-border)]">Cancel</button>
              <button type="button" onClick={() => void handleConfirmInspection()} className="px-3 py-1.5 rounded bg-emerald-600 text-white font-semibold">Mark INSPECTION OK</button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
};
