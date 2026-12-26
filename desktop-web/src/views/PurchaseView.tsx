import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowRightCircle,
  CheckCircle2,
  ClipboardCheck,
  Database,
  Edit2,
  FileSpreadsheet,
  History,
  Mail,
  MessageCircle,
  PackageCheck,
  Plus,
  Printer,
  RotateCcw,
  Trash2,
  XCircle,
} from 'lucide-react';
import { PrHistoryIntelligenceModal } from '../components/PrHistoryIntelligenceModal';
import { useErp } from '../context/ErpContext';
import { DataGrid, StatusBadge, type ColumnDef } from '../components/UiPrimitives';
import { exportToCsv } from '../lib/csv';
import { openOfficialGvplPoPrint } from '../lib/purchasePrint';
import { openEmailShare, openWhatsAppShare, requiresManagementApproval } from '../lib/enterpriseEngines';
import {
  formatAuditTimestamp,
  formatDateDmy,
  parsePurchaseLineItems,
  serializePurchaseLineItems,
  type PurchaseLineItem,
} from '../data/purchaseCatalog';
import { poLineBucketMatches } from '../lib/purchaseValidation';
import {
  FIRESTORE_COLLECTIONS,
  PURCHASE_SECTIONS,
  type PurchaseDocRecord,
  type PurchaseSection,
} from '../types/erp';
import { PurchaseOrderFormModal, type PoPrefillDraft } from './PurchaseOrderFormModal';
import {
  PoReceiveQtyModal,
  PurchaseIndentModal,
  PurchaseRfqFormModal,
  RfqQuotationModal,
  type IndentPrefillDraft,
  type RfqPrefillDraft,
} from './PurchaseRfqIndentModals';
import { VendorScorecardTab } from './VendorRatesAndAvlComponents';

interface PoExpandedRow {
  id: string;
  doc: PurchaseDocRecord;
  line: PurchaseLineItem;
  lineIndex: number;
  orderQty: number;
  receiveQty: number;
  pendingQty: number;
}

export const PurchaseView: React.FC = () => {
  const {
    purchaseDocs,
    allPurchaseDocs,
    allStoreTxns,
    parties,
    companyInfo,
    purchaseSubSection,
    setPurchaseSubSection,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    canApproveModule,
    currentMember,
    user,
    saveRecord,
    deleteRecord,
    approvePurchaseOrder,
    seedSamplePurchaseOrders,
    showSampleAndDefaultLoaders,
    agentDraftAction,
    setAgentDraftAction,
    pendingIndentPrefill,
    setPendingIndentPrefill,
    confirmAction,
    notify,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
  } = useErp();

  const canWritePurchase = isAdmin || canWriteModule('Purchase');
  const canModifyPurchase = isAdmin || canModifyModule('Purchase');
  const canDeletePurchase = isAdmin || canDeleteModule('Purchase');
  const canApprovePurchase = isAdmin || canApproveModule('Purchase');

  // Status tabs per sub-module
  const [indentStatus, setIndentStatus] = useState<'PENDING' | 'COMPLETED' | 'CLOSED'>('PENDING');
  const [rfqStatus, setRfqStatus] = useState<'PENDING' | 'QUOTATION_RECEIVED' | 'APPROVED' | 'COMPLETED' | 'REJECTED'>('PENDING');
  const [poStatus, setPoStatus] = useState<'PENDING' | 'APPROVED' | 'COMPLETED' | 'SHORT_CLOSE'>('PENDING');

  // Bulk Indent selection
  const [selectedIndentIds, setSelectedIndentIds] = useState<string[]>([]);
  const [seedingSamples, setSeedingSamples] = useState(false);

  // Modals state
  const [indentModalOpen, setIndentModalOpen] = useState(false);
  const [editingIndent, setEditingIndent] = useState<PurchaseDocRecord | null>(null);
  const [indentPrefill, setIndentPrefill] = useState<IndentPrefillDraft | null>(null);
  const [historyItemName, setHistoryItemName] = useState<string | null>(null);

  useEffect(() => {
    if (pendingIndentPrefill) {
      setPurchaseSubSection('PURCHASE_INDENT');
      setEditingIndent(null);
      setIndentPrefill(pendingIndentPrefill);
      setIndentModalOpen(true);
      setPendingIndentPrefill(null);
    }
  }, [pendingIndentPrefill, setPendingIndentPrefill, setPurchaseSubSection]);

  useEffect(() => {
    if (agentDraftAction?.type === 'OPEN_PR') {
      const p = agentDraftAction.payload || {};
      setPurchaseSubSection('PURCHASE_INDENT');
      setEditingIndent(null);
      setIndentPrefill({
        itemName: String(p.itemName || ''),
        qty: Number(p.qty) || 10,
        uom: p.uom ? String(p.uom) : undefined,
        remark: String(p.remark || 'Requested via GVPL AI Copilot'),
      });
      setIndentModalOpen(true);
      setAgentDraftAction(null);
    }
  }, [agentDraftAction, setAgentDraftAction, setPurchaseSubSection]);

  const [rfqModalOpen, setRfqModalOpen] = useState(false);
  const [editingRfq, setEditingRfq] = useState<PurchaseDocRecord | null>(null);
  const [rfqPrefill, setRfqPrefill] = useState<RfqPrefillDraft | null>(null);
  const [quoteTarget, setQuoteTarget] = useState<PurchaseDocRecord | null>(null);

  const [poModalOpen, setPoModalOpen] = useState(false);
  const [editingPo, setEditingPo] = useState<PurchaseDocRecord | null>(null);
  const [poPrefill, setPoPrefill] = useState<PoPrefillDraft | null>(null);
  const [receiveTarget, setReceiveTarget] = useState<PurchaseDocRecord | null>(null);

  const actorName = currentMember?.displayName || user?.displayName || 'GVPL';

  const indents = useMemo(() => purchaseDocs.filter((d) => d.docType === 'INDENT'), [purchaseDocs]);
  const rfqs = useMemo(() => purchaseDocs.filter((d) => d.docType === 'RFQ'), [purchaseDocs]);
  const pos = useMemo(() => purchaseDocs.filter((d) => d.docType === 'PO'), [purchaseDocs]);

  const filteredIndents = useMemo(
    () => indents.filter((d) => d.status === indentStatus),
    [indents, indentStatus]
  );

  const filteredRfqs = useMemo(
    () => rfqs.filter((d) => d.status === rfqStatus),
    [rfqs, rfqStatus]
  );

  // Line-item expanded Purchase Order rows matching authentic GVPL PO table behavior
  const allExpandedPoRows = useMemo<PoExpandedRow[]>(() => {
    const out: PoExpandedRow[] = [];
    pos.forEach((doc) => {
      const lines = parsePurchaseLineItems(doc);
      if (lines.length === 0) {
        out.push({
          id: `${doc.id}__0`,
          doc,
          line: {
            id: 'ln_0',
            itemType: 'Raw Material',
            itemName: doc.itemName,
            hsnCode: '',
            materialGrade: '',
            uom: doc.uom || 'NOS',
            qty: doc.orderQty,
            receiveQty: doc.receiveQty,
            rate: doc.rate,
            discountPercent: doc.discount,
            gstPercent: doc.cgstPercent + doc.sgstPercent + doc.igstPercent,
            deliveryDate: doc.deliveryDate,
            remark: doc.remark,
          },
          lineIndex: 0,
          orderQty: doc.orderQty,
          receiveQty: doc.receiveQty,
          pendingQty: doc.pendingQty,
        });
      } else {
        lines.forEach((line, idx) => {
          const pending = Math.max(0, line.qty - line.receiveQty);
          out.push({
            id: `${doc.id}__${idx}`,
            doc,
            line,
            lineIndex: idx,
            orderQty: line.qty,
            receiveQty: line.receiveQty,
            pendingQty: pending,
          });
        });
      }
    });
    return out;
  }, [pos]);

  const poBucketMatches = (row: PoExpandedRow, bucket: typeof poStatus): boolean =>
    poLineBucketMatches(row.doc.status, row.line, bucket);

  const filteredPoRows = useMemo(
    () => allExpandedPoRows.filter((r) => poBucketMatches(r, poStatus)),
    [allExpandedPoRows, poStatus]
  );

  const updateDocStatus = async (
    doc: PurchaseDocRecord,
    nextStatus: PurchaseDocRecord['status'],
    label: string,
    allowApproveAction = false
  ) => {
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        doc.id,
        { ...doc, status: nextStatus, updatedByName: actorName },
        label,
        doc.docNo,
        { allowApproveAction }
      );
    } catch {
      // handled by context toast
    }
  };

  const togglePoLineShortClose = async (row: PoExpandedRow) => {
    const existingLines = parsePurchaseLineItems(row.doc);
    if (existingLines.length === 0) {
      await updateDocStatus(
        row.doc,
        row.doc.status === 'SHORT_CLOSE' ? 'APPROVED' : 'SHORT_CLOSE',
        'Purchase Order'
      );
      return;
    }
    const targetShort = !row.line.shortClosed;
    const updatedLines = existingLines.map((ln, idx) =>
      idx === row.lineIndex ? { ...ln, shortClosed: targetShort } : ln
    );
    const allShortClosed = updatedLines.every((ln) => Boolean(ln.shortClosed));
    const allActiveReceived = updatedLines
      .filter((ln) => !ln.shortClosed)
      .every((ln) => ln.qty > 0 && ln.receiveQty >= ln.qty);
    const nextDocStatus: PurchaseDocRecord['status'] = allShortClosed
      ? 'SHORT_CLOSE'
      : allActiveReceived && updatedLines.some((ln) => !ln.shortClosed)
      ? 'COMPLETED'
      : 'APPROVED';
    const nextPending = updatedLines
      .filter((ln) => !ln.shortClosed)
      .reduce((sum, ln) => sum + Math.max(0, ln.qty - ln.receiveQty), 0);

    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        row.doc.id,
        {
          ...row.doc,
          status: nextDocStatus,
          pendingQty: Math.round(nextPending * 100) / 100,
          lineItemsText: serializePurchaseLineItems(updatedLines),
          updatedByName: actorName,
        },
        'Purchase Order Line',
        row.doc.docNo
      );
      notify(
        `${row.line.itemName} ${targetShort ? 'short-closed' : 'reopened'} on ${row.doc.docNo}.`,
        'success'
      );
    } catch {
      // handled by context toast
    }
  };

  const handlePrintPo = (doc: PurchaseDocRecord) => {
    const matchedParty = parties.find((p) => p.companyName.toLowerCase() === doc.partyName.toLowerCase()) || null;
    const ok = openOfficialGvplPoPrint(doc, companyInfo, matchedParty);
    if (!ok) {
      notify('Unable to open print window. Please allow popups for GVPL Nexus ERP.', 'error');
    }
  };

  const convertSelectedIndents = (target: 'RFQ' | 'PO') => {
    const chosen = filteredIndents.filter((d) => selectedIndentIds.includes(d.id));
    if (chosen.length === 0) {
      notify('Select at least one Pending Indent using the checkboxes.', 'info');
      return;
    }
    const mergedLines: PurchaseLineItem[] = chosen.flatMap((ind) => parsePurchaseLineItems(ind));
    const refNos = chosen.map((c) => c.docNo).join(', ');
    if (target === 'RFQ') {
      setEditingRfq(null);
      setRfqPrefill({ indentRefNo: refNos, lines: mergedLines, sourceIndentIds: chosen.map((c) => c.id) });
      setRfqModalOpen(true);
    } else {
      setEditingPo(null);
      setPoPrefill({
        indentRefNo: refNos,
        lines: mergedLines,
        sourceDocIds: chosen.map((c) => c.id),
        sourceDocType: 'INDENT',
      });
      setPoModalOpen(true);
    }
  };

  const convertRfqToPo = (rfq: PurchaseDocRecord) => {
    setEditingPo(null);
    setPoPrefill({
      partyName: rfq.partyName,
      gstin: rfq.gstin,
      indentRefNo: rfq.docNo,
      refNo: rfq.quotNo || rfq.docNo,
      termsText: rfq.termsText,
      remark: rfq.remark,
      lines: parsePurchaseLineItems(rfq),
      sourceDocIds: [rfq.id],
      sourceDocType: 'RFQ',
    });
    setPoModalOpen(true);
  };

  // ---------------- COLUMN DEFINITIONS ----------------
  const allPendingSelected =
    indentStatus === 'PENDING' &&
    filteredIndents.length > 0 &&
    filteredIndents.every((d) => selectedIndentIds.includes(d.id));

  const indentCols: ColumnDef<PurchaseDocRecord>[] = [
    ...(indentStatus === 'PENDING'
      ? [
          {
            key: 'select',
            label: 'ALL',
            accessor: () => '',
            render: (r: PurchaseDocRecord) => (
              <input
                type="checkbox"
                aria-label={`Select ${r.docNo}`}
                checked={selectedIndentIds.includes(r.id)}
                onChange={(e) => {
                  setSelectedIndentIds((prev) =>
                    e.target.checked ? [...prev, r.id] : prev.filter((id) => id !== r.id)
                  );
                }}
                className="w-4 h-4 accent-[var(--gvpl-accent)] cursor-pointer"
              />
            ),
          },
        ]
      : []),
    { key: 'docNo', label: 'Indent No', mono: true, accessor: (r) => r.docNo },
    { key: 'docDate', label: 'Indent Date', mono: true, accessor: (r) => formatDateDmy(r.docDate) },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.itemName },
    { key: 'orderQty', label: 'Req. Qty', align: 'right', mono: true, accessor: (r) => `${r.orderQty} ${r.uom}` },
    { key: 'deliveryDate', label: 'Delivery Date', mono: true, accessor: (r) => formatDateDmy(r.deliveryDate) || '-' },
    { key: 'remark', label: 'Remark', accessor: (r) => r.remark || '-' },
    { key: 'status', label: 'Status', accessor: (r) => r.status, render: (r) => <StatusBadge label={r.status} /> },
  ];

  const rfqCols: ColumnDef<PurchaseDocRecord>[] = [
    { key: 'docNo', label: 'Enquiry No.', mono: true, accessor: (r) => r.docNo },
    { key: 'docDate', label: 'Enquiry Date', mono: true, accessor: (r) => formatDateDmy(r.docDate) },
    { key: 'partyName', label: 'Supplier', accessor: (r) => r.partyName || '-' },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.itemName },
    { key: 'uom', label: 'Unit', accessor: (r) => r.uom || 'NOS' },
    { key: 'orderQty', label: 'Quantity', align: 'right', mono: true, accessor: (r) => r.orderQty },
    { key: 'moq', label: 'M.O.Q.', align: 'right', mono: true, accessor: (r) => r.moq || '-' },
    { key: 'rate', label: 'Price', align: 'right', mono: true, accessor: (r) => (r.rate ? r.rate.toFixed(2) : '-') },
    { key: 'leadTimeDays', label: 'Lead Time (Days)', align: 'right', mono: true, accessor: (r) => r.leadTimeDays || '-' },
    { key: 'quotNo', label: 'Quot. No.', mono: true, accessor: (r) => r.quotNo || '-' },
    { key: 'quotDate', label: 'Quot. Date', mono: true, accessor: (r) => formatDateDmy(r.quotDate) || '-' },
    { key: 'deliveryDate', label: 'Delivery Date', mono: true, accessor: (r) => formatDateDmy(r.deliveryDate) || '-' },
    { key: 'feasible', label: 'Feasible', accessor: (r) => r.feasible || '-' },
    { key: 'remark', label: 'Remark', accessor: (r) => r.remark || '-' },
    { key: 'quotRemark', label: 'Quot. Remark', accessor: (r) => r.quotRemark || '-' },
  ];

  const poCols: ColumnDef<PoExpandedRow>[] = [
    {
      key: 'docNo',
      label: 'PO. No.',
      mono: true,
      accessor: (r) => r.doc.docNo,
      render: (r) => (
        <div className="space-y-0.5">
          <div className="font-mono font-bold text-[var(--gvpl-accent)]">{r.doc.docNo}</div>
          {requiresManagementApproval(r.doc) && (
            <span className="inline-block px-1.5 py-0.5 rounded text-[9px] font-bold bg-rose-500/15 text-rose-600 border border-rose-500/30">
              MD APPROVAL &gt;50K
            </span>
          )}
          {r.line.shortClosed && (
            <span className="inline-block ml-1 px-1.5 py-0.5 rounded text-[9px] font-bold bg-blue-500/15 text-blue-600 border border-blue-500/30">
              LINE SHORT-CLOSED
            </span>
          )}
        </div>
      ),
    },
    { key: 'docDate', label: 'PO. Date', mono: true, accessor: (r) => formatDateDmy(r.doc.docDate) },
    { key: 'partyName', label: 'Party Name', accessor: (r) => r.doc.partyName },
    { key: 'itemName', label: 'Item Name', accessor: (r) => r.line.itemName },
    {
      key: 'deliveryDate',
      label: 'Exp. Delivery Date',
      mono: true,
      accessor: (r) => formatDateDmy(r.line.deliveryDate || r.doc.deliveryDate) || '',
    },
    { key: 'orderQty', label: 'Order Qty', align: 'right', mono: true, accessor: (r) => r.orderQty },
    { key: 'receiveQty', label: 'Receive Qty', align: 'right', mono: true, accessor: (r) => r.receiveQty },
    { key: 'pendingQty', label: 'Pending Qty', align: 'right', mono: true, accessor: (r) => r.pendingQty },
    { key: 'indentRefNo', label: 'Indent/Enq. No.', mono: true, accessor: (r) => r.doc.indentRefNo || '' },
    { key: 'remark', label: 'Remark', accessor: (r) => r.line.remark || r.doc.remark || '' },
    {
      key: 'createdByAt',
      label: 'Created By/At',
      accessor: (r) => `${r.doc.createdByName || 'GVPL'} ${formatAuditTimestamp(r.doc.createdAtMillis, r.doc.docDate)}`,
      render: (r) => (
        <div className="leading-tight text-[10px]">
          <div className="font-semibold text-[var(--gvpl-text)]">{r.doc.createdByName || 'GVPL'}</div>
          <div className="font-mono text-[var(--gvpl-text-meta)]">{formatAuditTimestamp(r.doc.createdAtMillis, r.doc.docDate)}</div>
        </div>
      ),
    },
    {
      key: 'updatedByAt',
      label: 'Updated By/At',
      accessor: (r) => `${r.doc.updatedByName || 'GVPL'} ${formatAuditTimestamp(r.doc.updatedAtMillis, r.doc.docDate)}`,
      render: (r) => (
        <div className="leading-tight text-[10px]">
          <div className="font-semibold text-[var(--gvpl-text)]">{r.doc.updatedByName || 'GVPL'}</div>
          <div className="font-mono text-[var(--gvpl-text-meta)]">{formatAuditTimestamp(r.doc.updatedAtMillis, r.doc.docDate)}</div>
        </div>
      ),
    },
  ];

  const sectionCounts: Record<PurchaseSection, number> = {
    PURCHASE_INDENT: indents.length,
    PURCHASE_RFQ: rfqs.length,
    PURCHASE_ORDER: pos.length,
    VENDOR_SCORECARD: parties.filter((p) => ['SUPPLIER', 'VENDOR', 'BOTH'].includes(p.partyType)).length,
  };

  return (
    <div className="space-y-4">
      {/* Sub-Module Quick Switcher + Optional Sample PO Loader */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1.5">
          {PURCHASE_SECTIONS.map((sec) => (
            <button
              key={sec.id}
              type="button"
              onClick={() => setPurchaseSubSection(sec.id)}
              className={`px-3.5 py-1.5 text-xs font-semibold rounded-md border transition ${
                purchaseSubSection === sec.id
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)] shadow-sm'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)]'
              }`}
            >
              {sec.shortLabel} ({sectionCounts[sec.id]})
            </button>
          ))}
        </div>

        {purchaseSubSection === 'PURCHASE_ORDER' && canWritePurchase && showSampleAndDefaultLoaders && (
          <button
            type="button"
            disabled={seedingSamples}
            onClick={async () => {
              setSeedingSamples(true);
              try {
                await seedSamplePurchaseOrders();
              } finally {
                setSeedingSamples(false);
              }
            }}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)] disabled:opacity-50"
          >
            <Database className="w-3.5 h-3.5" />
            {seedingSamples ? 'Loading Sample POs...' : 'Load GVPL Sample POs'}
          </button>
        )}
      </div>

      {/* ---------------- TAB 1: PURCHASE INDENT ---------------- */}
      {purchaseSubSection === 'PURCHASE_INDENT' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  ['PENDING', 'Pending', 'bg-rose-500 text-white border-rose-500', 'text-rose-600 border-rose-300'],
                  ['COMPLETED', 'Completed', 'bg-emerald-600 text-white border-emerald-600', 'text-emerald-700 border-emerald-300'],
                  ['CLOSED', 'Closed', 'bg-blue-600 text-white border-blue-600', 'text-blue-600 border-blue-300'],
                ] as const
              ).map(([st, label, activeCls, idleCls]) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => {
                    setIndentStatus(st);
                    setSelectedIndentIds([]);
                  }}
                  className={`px-3 py-1.5 text-xs font-semibold rounded border transition ${
                    indentStatus === st ? activeCls : `bg-[var(--gvpl-card)] ${idleCls}`
                  }`}
                >
                  {label} ({indents.filter((d) => d.status === st).length})
                </button>
              ))}
            </div>

            {indentStatus === 'PENDING' && canWritePurchase && (
              <div className="flex flex-wrap items-center gap-2">
                {filteredIndents.length > 0 && (
                  <button
                    type="button"
                    onClick={() =>
                      setSelectedIndentIds(allPendingSelected ? [] : filteredIndents.map((d) => d.id))
                    }
                    className="px-2.5 py-1.5 text-xs font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]"
                  >
                    {allPendingSelected ? 'Unselect All' : 'Select All'}
                  </button>
                )}
                {selectedIndentIds.length > 0 && (
                  <>
                    <button
                      type="button"
                      onClick={() => convertSelectedIndents('RFQ')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 text-xs font-semibold rounded bg-cyan-600 text-white hover:bg-cyan-700"
                    >
                      <ArrowRightCircle className="w-3.5 h-3.5" /> Create RFQ ({selectedIndentIds.length})
                    </button>
                    <button
                      type="button"
                      onClick={() => convertSelectedIndents('PO')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 text-xs font-semibold rounded bg-emerald-600 text-white hover:bg-emerald-700"
                    >
                      <FileSpreadsheet className="w-3.5 h-3.5" /> Create PO ({selectedIndentIds.length})
                    </button>
                  </>
                )}
              </div>
            )}
          </div>

          <DataGrid
            rows={filteredIndents}
            columns={indentCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, q)}
            addLabel={canWritePurchase ? 'Add Indent' : undefined}
            onAdd={
              canWritePurchase
                ? () => {
                    setEditingIndent(null);
                    setIndentModalOpen(true);
                  }
                : undefined
            }
            onExport={(f) =>
              exportToCsv(
                `GVPL_Purchase_Indent_${indentStatus}.csv`,
                indentCols.filter((c) => c.key !== 'select').map((c) => c.label),
                f.map((r) => indentCols.filter((c) => c.key !== 'select').map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <div className="flex items-center gap-1">
                {canWritePurchase && row.status === 'PENDING' && (
                  <button
                    type="button"
                    title="Convert to RFQ"
                    onClick={() => {
                      setEditingRfq(null);
                      setRfqPrefill({
                        indentRefNo: row.docNo,
                        lines: parsePurchaseLineItems(row),
                        sourceIndentIds: [row.id],
                      });
                      setRfqModalOpen(true);
                    }}
                    className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25"
                  >
                    <ArrowRightCircle className="w-3.5 h-3.5" />
                  </button>
                )}
                {canModifyPurchase && row.status === 'PENDING' && (
                  <>
                    <button
                      type="button"
                      title="Close Indent"
                      onClick={() => void updateDocStatus(row, 'CLOSED', 'Purchase Indent')}
                      className="p-1.5 rounded-full bg-blue-500/15 text-blue-600 hover:bg-blue-500/25"
                    >
                      <XCircle className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      title="Edit Indent"
                      onClick={() => {
                        setEditingIndent(row);
                        setIndentModalOpen(true);
                      }}
                      className="p-1.5 rounded-full bg-amber-500/15 text-amber-600"
                    >
                      <Edit2 className="w-3.5 h-3.5" />
                    </button>
                  </>
                )}
                {canModifyPurchase && row.status === 'CLOSED' && (
                  <button
                    type="button"
                    title="Reopen Indent"
                    onClick={() => void updateDocStatus(row, 'PENDING', 'Purchase Indent')}
                    className="p-1.5 rounded-full bg-amber-500/15 text-amber-600"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                  </button>
                )}
                <button
                  type="button"
                  title="PO / GRN Details History"
                  onClick={() => setHistoryItemName(row.itemName)}
                  className="p-1.5 rounded-full bg-violet-500/15 text-violet-600 hover:bg-violet-500/25"
                >
                  <History className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  title="Print Purchase Indent"
                  onClick={() => handlePrintPo(row)}
                  className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25"
                >
                  <Printer className="w-3.5 h-3.5" />
                </button>
                {canDeletePurchase && (
                  <button
                    type="button"
                    title="Delete Indent"
                    onClick={() =>
                      void deleteRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, row.id, 'Purchase Indent', row.docNo)
                    }
                    className="p-1.5 rounded-full bg-rose-500/15 text-rose-600"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            )}
          />
        </div>
      )}

      {/* ---------------- TAB 2: PURCHASE DESK (RFQ) ---------------- */}
      {purchaseSubSection === 'PURCHASE_RFQ' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  ['PENDING', 'Pending'],
                  ['QUOTATION_RECEIVED', 'Quotation Received'],
                  ['APPROVED', 'Approved'],
                  ['COMPLETED', 'Completed'],
                  ['REJECTED', 'Rejected/Not Feasible'],
                ] as const
              ).map(([st, label]) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setRfqStatus(st)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded border transition ${
                    rfqStatus === st
                      ? 'bg-cyan-600 text-white border-cyan-600'
                      : 'bg-[var(--gvpl-card)] text-cyan-700 dark:text-cyan-300 border-cyan-400/50'
                  }`}
                >
                  {label} ({rfqs.filter((d) => d.status === st).length})
                </button>
              ))}
            </div>

            {canWritePurchase && (
              <button
                type="button"
                onClick={() => {
                  setEditingRfq(null);
                  setRfqPrefill(null);
                  setRfqModalOpen(true);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-accent)] hover:text-white transition"
              >
                <Plus className="w-3.5 h-3.5" /> Add Enquiry
              </button>
            )}
          </div>

          <DataGrid
            rows={filteredRfqs}
            columns={rfqCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, q)}
            onExport={(f) =>
              exportToCsv(
                `GVPL_Purchase_Desk_${rfqStatus}.csv`,
                rfqCols.map((c) => c.label),
                f.map((r) => rfqCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => (
              <div className="flex items-center gap-1">
                {canModifyPurchase && (row.status === 'PENDING' || row.status === 'QUOTATION_RECEIVED') && (
                  <button
                    type="button"
                    title="Record / Update Quotation"
                    onClick={() => setQuoteTarget(row)}
                    className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25"
                  >
                    <ClipboardCheck className="w-3.5 h-3.5" />
                  </button>
                )}
                {canApprovePurchase && row.status === 'QUOTATION_RECEIVED' && (
                  <>
                    <button
                      type="button"
                      title="Approve Quotation"
                      onClick={() => void updateDocStatus(row, 'APPROVED', 'Purchase Desk (RFQ)', true)}
                      className="p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                    >
                      <CheckCircle2 className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      title="Mark Rejected / Not Feasible"
                      onClick={() => void updateDocStatus(row, 'REJECTED', 'Purchase Desk (RFQ)', true)}
                      className="p-1.5 rounded-full bg-rose-500/15 text-rose-600 hover:bg-rose-500/25"
                    >
                      <XCircle className="w-3.5 h-3.5" />
                    </button>
                  </>
                )}
                {canWritePurchase && row.status === 'APPROVED' && (
                  <button
                    type="button"
                    title="Convert to Purchase Order"
                    onClick={() => convertRfqToPo(row)}
                    className="p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                  >
                    <ArrowRightCircle className="w-3.5 h-3.5" />
                  </button>
                )}
                {canModifyPurchase && row.status !== 'COMPLETED' && (
                  <button
                    type="button"
                    title="Edit Enquiry"
                    onClick={() => {
                      setEditingRfq(row);
                      setRfqPrefill(null);
                      setRfqModalOpen(true);
                    }}
                    className="p-1.5 rounded-full bg-amber-500/15 text-amber-600"
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                )}
                <button
                  type="button"
                  title="Print Purchase Enquiry (RFQ)"
                  onClick={() => handlePrintPo(row)}
                  className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25"
                >
                  <Printer className="w-3.5 h-3.5" />
                </button>
                {canDeletePurchase && (
                  <button
                    type="button"
                    title="Delete Enquiry"
                    onClick={() =>
                      void deleteRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, row.id, 'Purchase Desk (RFQ)', row.docNo)
                    }
                    className="p-1.5 rounded-full bg-rose-500/15 text-rose-600"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            )}
          />
        </div>
      )}

      {/* ---------------- TAB 3: PURCHASE ORDER ---------------- */}
      {purchaseSubSection === 'PURCHASE_ORDER' && (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(
                [
                  ['PENDING', 'Pending', 'bg-rose-500 text-white border-rose-500', 'text-rose-600 border-rose-300'],
                  ['APPROVED', 'Approved', 'bg-amber-500 text-white border-amber-500', 'text-amber-600 border-amber-300'],
                  ['COMPLETED', 'Completed', 'bg-emerald-600 text-white border-emerald-600', 'text-emerald-700 border-emerald-300'],
                  ['SHORT_CLOSE', 'Short Close', 'bg-blue-600 text-white border-blue-600', 'text-blue-600 border-blue-300'],
                ] as const
              ).map(([st, label, activeCls, idleCls]) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setPoStatus(st)}
                  className={`px-3 py-1.5 text-xs font-semibold rounded border transition ${
                    poStatus === st ? activeCls : `bg-[var(--gvpl-card)] ${idleCls}`
                  }`}
                >
                  {label} ({allExpandedPoRows.filter((r) => poBucketMatches(r, st)).length})
                </button>
              ))}
            </div>

            {canWritePurchase && (
              <button
                type="button"
                onClick={() => {
                  setEditingPo(null);
                  setPoPrefill(null);
                  setPoModalOpen(true);
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-accent)] hover:text-white transition"
              >
                <Plus className="w-3.5 h-3.5" /> Add Order
              </button>
            )}
          </div>

          <DataGrid
            rows={filteredPoRows}
            columns={poCols}
            windowMeta={collectionWindowMeta[FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]}
            onLoadMoreFromCloud={() => loadMoreCollection(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS)}
            onSearchCloudHistory={(q) => searchCollectionHistory(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, q)}
            onExport={(f) =>
              exportToCsv(
                `GVPL_Purchase_Order_${poStatus}.csv`,
                poCols.map((c) => c.label),
                f.map((r) => poCols.map((c) => c.accessor(r)))
              )
            }
            renderActions={(row) => {
              const needsAdmin = requiresManagementApproval(row.doc);
              const canApproveThisPo = needsAdmin ? isAdmin : canApprovePurchase;
              const matchedParty = parties.find((p) => p.companyName.toLowerCase() === row.doc.partyName.toLowerCase());
              return (
              <div className="flex items-center gap-1">
                {poStatus === 'PENDING' && canApproveThisPo && (
                  <button
                    type="button"
                    title={needsAdmin ? 'MD Approve High-Value PO (>50,000 INR)' : 'Approve Purchase Order'}
                    onClick={() => void approvePurchaseOrder(row.doc)}
                    className={`p-1.5 rounded-full ${needsAdmin ? 'bg-rose-500/15 text-rose-600 hover:bg-rose-500/25' : 'bg-blue-500/15 text-blue-600 hover:bg-blue-500/25'}`}
                  >
                    <CheckCircle2 className="w-3.5 h-3.5" />
                  </button>
                )}
                {poStatus === 'APPROVED' && (
                  <>
                    <button
                      type="button"
                      title={isAdmin ? 'Store GRN & Admin Manual Receive Override' : 'View Store GRN Receipt Status'}
                      onClick={() => setReceiveTarget(row.doc)}
                      className="p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                    >
                      <PackageCheck className="w-3.5 h-3.5" />
                    </button>
                    {canModifyPurchase && (
                      <>
                        <button
                          type="button"
                          title={`Short Close Line (${row.line.itemName})`}
                          onClick={() => {
                            void (async () => {
                              const ok = await confirmAction({
                                title: 'Short Close This PO Line?',
                                message: `Short close line "${row.line.itemName}" on PO ${row.doc.docNo}?`,
                                confirmLabel: 'Short Close Line',
                                cancelLabel: 'Cancel',
                                tone: 'danger',
                              });
                              if (ok) void togglePoLineShortClose(row);
                            })();
                          }}
                          className="p-1.5 rounded-full bg-indigo-500/15 text-indigo-600 hover:bg-indigo-500/25"
                        >
                          <XCircle className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          title="Short Close Entire PO"
                          onClick={() => {
                            void (async () => {
                              const ok = await confirmAction({
                                title: 'Short Close Entire Purchase Order?',
                                message: `Are you sure you want to short close PO ${row.doc.docNo}?`,
                                confirmLabel: 'Yes, Short Close PO',
                                cancelLabel: 'No, Cancel',
                                tone: 'danger',
                              });
                              if (ok) void updateDocStatus(row.doc, 'SHORT_CLOSE', 'Purchase Order');
                            })();
                          }}
                          className="p-1.5 rounded-full bg-slate-500/15 text-slate-600 dark:text-slate-300 hover:bg-slate-500/25"
                        >
                          <XCircle className="w-3.5 h-3.5" />
                        </button>
                      </>
                    )}
                  </>
                )}
                {canModifyPurchase && poStatus === 'SHORT_CLOSE' && (
                  <button
                    type="button"
                    title={row.line.shortClosed && row.doc.status !== 'SHORT_CLOSE' ? 'Reopen PO Line' : 'Reopen PO to Approved'}
                    onClick={() => {
                      void (async () => {
                        const isLineOnly = Boolean(row.line.shortClosed) && row.doc.status !== 'SHORT_CLOSE';
                        const ok = await confirmAction({
                          title: isLineOnly ? 'Reopen PO Line?' : 'Reopen Purchase Order?',
                          message: isLineOnly
                            ? `Reopen line "${row.line.itemName}" on PO ${row.doc.docNo}?`
                            : `Do you want to reopen PO ${row.doc.docNo} as APPROVED?`,
                          confirmLabel: 'Yes, Reopen',
                          cancelLabel: 'No, Cancel',
                          tone: 'primary',
                        });
                        if (!ok) return;
                        if (isLineOnly) {
                          void togglePoLineShortClose(row);
                        } else {
                          void approvePurchaseOrder(row.doc);
                        }
                      })();
                    }}
                    className="p-1.5 rounded-full bg-amber-500/15 text-amber-600"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                  </button>
                )}
                <button
                  type="button"
                  title="Print Official GVPL Purchase Order PDF"
                  onClick={() => handlePrintPo(row.doc)}
                  className="p-1.5 rounded-full bg-cyan-500/15 text-cyan-600 hover:bg-cyan-500/25"
                >
                  <Printer className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  title="Share PO via WhatsApp"
                  onClick={() =>
                    openWhatsAppShare(
                      matchedParty?.mobile,
                      `GHANSHYAM VALVES PVT LTD - PURCHASE ORDER\nPO No: ${row.doc.docNo} | Date: ${row.doc.docDate}\nSupplier: ${row.doc.partyName}\nItem: ${row.doc.itemName}\nNet Payable: INR ${Number(row.doc.netAmount || 0).toFixed(2)}\nStatus: ${row.doc.status}`
                    )
                  }
                  className="p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                >
                  <MessageCircle className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  title="Email PO to Supplier"
                  onClick={() =>
                    openEmailShare(
                      matchedParty?.email,
                      `Purchase Order ${row.doc.docNo} - GVPL`,
                      `Dear ${row.doc.partyName},\n\nPlease find Purchase Order ${row.doc.docNo} dated ${row.doc.docDate}.\nItem: ${row.doc.itemName}\nNet Payable: INR ${Number(row.doc.netAmount || 0).toFixed(2)}\n\nRegards,\nGhanshyam Valves Private Limited`
                    )
                  }
                  className="p-1.5 rounded-full bg-sky-500/15 text-sky-600 hover:bg-sky-500/25"
                >
                  <Mail className="w-3.5 h-3.5" />
                </button>
                {canModifyPurchase && poStatus === 'PENDING' && (
                  <button
                    type="button"
                    title="Edit Purchase Order"
                    onClick={() => {
                      setEditingPo(row.doc);
                      setPoPrefill(null);
                      setPoModalOpen(true);
                    }}
                    className="p-1.5 rounded-full bg-emerald-500/15 text-emerald-600 hover:bg-emerald-500/25"
                  >
                    <Edit2 className="w-3.5 h-3.5" />
                  </button>
                )}
                {canDeletePurchase && poStatus === 'PENDING' && (
                  <button
                    type="button"
                    title="Delete Purchase Order"
                    onClick={() =>
                      void deleteRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, row.doc.id, 'Purchase Order', row.doc.docNo)
                    }
                    className="p-1.5 rounded-full bg-rose-500/15 text-rose-600"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
              );
            }}
          />
        </div>
      )}

      {/* ---------------- TAB 4: AVL VENDOR SCORECARD ---------------- */}
      {purchaseSubSection === 'VENDOR_SCORECARD' && <VendorScorecardTab />}

      {/* Modals */}
      <PurchaseIndentModal
        open={indentModalOpen}
        editing={editingIndent}
        prefill={indentPrefill}
        onClose={() => {
          setIndentModalOpen(false);
          setEditingIndent(null);
          setIndentPrefill(null);
        }}
      />
      <PurchaseRfqFormModal
        open={rfqModalOpen}
        editing={editingRfq}
        prefill={rfqPrefill}
        onClose={() => {
          setRfqModalOpen(false);
          setEditingRfq(null);
          setRfqPrefill(null);
        }}
        onSaved={() => {
          setSelectedIndentIds([]);
          setPurchaseSubSection('PURCHASE_RFQ');
        }}
      />
      <RfqQuotationModal
        open={quoteTarget !== null}
        doc={quoteTarget}
        onClose={() => setQuoteTarget(null)}
      />
      <PurchaseOrderFormModal
        open={poModalOpen}
        editing={editingPo}
        prefill={poPrefill}
        onClose={() => {
          setPoModalOpen(false);
          setEditingPo(null);
          setPoPrefill(null);
        }}
        onSaved={() => {
          setSelectedIndentIds([]);
          setPurchaseSubSection('PURCHASE_ORDER');
          setPoStatus('PENDING');
        }}
      />
      <PoReceiveQtyModal
        open={receiveTarget !== null}
        doc={receiveTarget}
        onClose={() => setReceiveTarget(null)}
      />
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
