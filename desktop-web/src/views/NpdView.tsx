import React, { useMemo, useState } from 'react';
import {
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Factory,
  FileSpreadsheet,
  Printer,
  ShoppingCart,
  Sparkles,
  XCircle,
  Plus,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  DataGrid,
  Field,
  KpiCard,
  Modal,
  SaveActionButton,
  StatusBadge,
  TextAreaField,
  type ColumnDef,
} from '../components/UiPrimitives';
import { SearchableSelect, type SearchableOption } from '../components/SearchableSelect';
import { exportToCsv } from '../lib/csv';
import { openBrandedPrintPopup, gvplLetterheadHtml, gvplWatermarkHtml, GVPL_BRAND_PRINT_CSS } from '../lib/gvplPrintBrand';
import { parseSalesLines } from '../lib/salesHelpers';
import { FIRESTORE_COLLECTIONS, type SalesDocRecord } from '../types/erp';

type NpdQueueTab = 'PENDING' | 'ACCEPTED' | 'REJECTED';

const DEFAULT_NF_REASONS = [
  'NF - 001 — Manufacturing facility not available.',
  'NF - 002 — Critical Parts',
  "NF - 003 — Customer's stringent requirement",
  'NF - 004 — Not suitable for our machines.',
];

export const NpdView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    salesDocs,
    items,
    configMasters,
    saveRecord,
    canAccess,
    isAdmin,
    approveNpdEnquiry,
    rejectNpdEnquiry,
    requestSalesQuotationFromEnquiry,
    requestSamplePrcFromEnquiry,
    requestPurchaseIndent,
    notify,
  } = useErp();

  const canModifyNpd =
    isAdmin || canAccess('gen:npd:sales_enquiry', 'M') || canAccess('gen:sales:sales_enquiry', 'M');
  const canHandoff =
    isAdmin || canAccess('gen:sales:sales_quotation', 'W') || canAccess('gen:production:sop_desk', 'W');

  const [tab, setTab] = useState<NpdQueueTab>('PENDING');
  const [search, setSearch] = useState('');

  // Approve modal state
  const [approveDoc, setApproveDoc] = useState<SalesDocRecord | null>(null);
  const [approveNote, setApproveNote] = useState('');
  const [promoteItems, setPromoteItems] = useState(true);
  const [submitting, setSubmitting] = useState(false);

  // Reject modal state
  const [rejectDoc, setRejectDoc] = useState<SalesDocRecord | null>(null);
  const [rejectReason, setRejectReason] = useState('');
  const [rejectDetails, setRejectDetails] = useState('');
  const [addReasonOpen, setAddReasonOpen] = useState(false);
  const [newReasonCode, setNewReasonCode] = useState('');
  const [newReasonName, setNewReasonName] = useState('');

  const enquiries = useMemo(
    () => salesDocs.filter((d) => String(d.docType || '').toUpperCase() === 'ENQUIRY'),
    [salesDocs]
  );

  const pendingList = useMemo(
    () =>
      enquiries.filter(
        (e) =>
          String(e.feasibleStatus || 'PENDING').toUpperCase() === 'PENDING' &&
          String(e.status || '').toUpperCase() !== 'REGRETTED'
      ),
    [enquiries]
  );

  const acceptedList = useMemo(
    () => enquiries.filter((e) => String(e.feasibleStatus || '').toUpperCase() === 'FEASIBLE'),
    [enquiries]
  );

  const rejectedList = useMemo(
    () =>
      enquiries.filter(
        (e) =>
          String(e.feasibleStatus || '').toUpperCase() === 'NOT_FEASIBLE' ||
          String(e.status || '').toUpperCase() === 'REGRETTED'
      ),
    [enquiries]
  );

  const newEnquiryItemsCount = useMemo(
    () => items.filter((it) => String(it.enquiryStatus || '').toUpperCase() === 'NEW_ENQUIRY').length,
    [items]
  );

  const activeList = useMemo(() => {
    const base = tab === 'PENDING' ? pendingList : tab === 'ACCEPTED' ? acceptedList : rejectedList;
    const q = search.trim().toLowerCase();
    if (!q) return base;
    return base.filter((e) =>
      [e.docNo, e.docDate, e.customerName, e.itemsJson, e.remark, e.refNo]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [tab, pendingList, acceptedList, rejectedList, search]);

  const nfReasonOptions = useMemo<SearchableOption[]>(() => {
    const cfg = configMasters
      .filter((c) => c.masterType === 'NON_FEASIBILITY_REASON' && c.status !== 'INACTIVE')
      .map((c) => {
        const lbl = [c.code, c.name].filter(Boolean).join(' — ');
        return { value: lbl, label: lbl, badge: c.code || 'NF' };
      });
    return cfg.length
      ? cfg
      : DEFAULT_NF_REASONS.map((r) => ({ value: r, label: r, badge: 'NF' }));
  }, [configMasters]);

  const openApproveModal = (doc: SalesDocRecord) => {
    setApproveDoc(doc);
    setApproveNote('');
    setPromoteItems(true);
  };

  const openRejectModal = (doc: SalesDocRecord) => {
    setRejectDoc(doc);
    setRejectReason(nfReasonOptions[0]?.value || DEFAULT_NF_REASONS[0]);
    setRejectDetails('');
    setAddReasonOpen(false);
  };

  const handleConfirmApprove = async () => {
    if (!approveDoc || submitting) return;
    setSubmitting(true);
    try {
      await approveNpdEnquiry(approveDoc, approveNote, promoteItems);
      setApproveDoc(null);
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmReject = async () => {
    if (!rejectDoc || submitting) return;
    setSubmitting(true);
    try {
      await rejectNpdEnquiry(rejectDoc, rejectReason, rejectDetails);
      setRejectDoc(null);
    } finally {
      setSubmitting(false);
    }
  };

  const handleSaveNewReason = async () => {
    const name = newReasonName.trim();
    if (!name) return;
    const code = newReasonCode.trim() || `NF - ${String(nfReasonOptions.length + 1).padStart(3, '0')}`;
    await saveRecord(
      FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
      null,
      {
        masterType: 'NON_FEASIBILITY_REASON',
        code,
        name,
        category: 'NON_FEASIBILITY_REASON',
        status: 'ACTIVE',
      },
      'Non Feasibility Reason',
      code
    );
    setRejectReason(`${code} — ${name}`);
    setAddReasonOpen(false);
    setNewReasonCode('');
    setNewReasonName('');
  };

  const handleExportCsv = () => {
    const headers = ['Enq. No.', 'Enq. Date', 'Customer Name', 'Items', 'Total Qty', 'Drawing Receipt', 'Feasibility Status', 'Status', 'Remarks'];
    const rows = activeList.map((e) => {
      const lines = parseSalesLines(e.itemsJson);
      return [
        e.docNo,
        e.docDate,
        e.customerName,
        lines.map((l) => `${l.itemName} (${l.qty} ${l.uom})`).join('; '),
        lines.reduce((s, l) => s + l.qty, 0),
        lines.map((l) => l.drawingReceipt).join(', '),
        e.feasibleStatus,
        e.status,
        e.remark || '',
      ];
    });
    exportToCsv(`GVPL_NPD_${tab}_${financialYear}`, headers, rows);
    notify(`Exported ${rows.length} NPD enquiry records.`, 'success');
  };

  const handlePrintRegister = () => {
    const rowsHtml = activeList.length
      ? activeList
          .map((e, idx) => {
            const lines = parseSalesLines(e.itemsJson);
            const itemsSummary = lines
              .map((l) => `${l.itemName} (${l.qty} ${l.uom}, Drg: ${l.drawingReceipt})`)
              .join('<br/>');
            const totalQty = lines.reduce((s, l) => s + l.qty, 0);
            return `<tr>
              <td>${idx + 1}</td>
              <td><strong>${e.docNo}</strong><br/><span style="color:#64748b">${e.docDate}</span></td>
              <td>${e.customerName}</td>
              <td>${itemsSummary || '-'}</td>
              <td style="text-align:right;font-weight:bold">${totalQty}</td>
              <td><strong>${e.feasibleStatus}</strong><br/>${e.status}</td>
              <td>${e.remark || '-'}</td>
            </tr>`;
          })
          .join('')
      : `<tr><td colspan="7" style="text-align:center;color:#64748b;padding:16px">No records in ${tab} queue.</td></tr>`;

    const html = `<!DOCTYPE html><html><head><meta charset="utf-8"/><title>GVPL NPD Feasibility Register</title>
      <style>
        @page { size: A4 landscape; margin: 10mm; }
        body { font-family: Arial, sans-serif; color: #0f172a; font-size: 11px; margin: 0; }
        .sheet { position: relative; border: 1.5px solid #1e293b; background: #fff; }
        .head-bar { display: flex; justify-content: space-between; align-items: center; padding: 7px 10px; background: #f1f5f9; border-bottom: 1.5px solid #1e293b; font-weight: bold; }
        table { width: 100%; border-collapse: collapse; margin-top: 8px; }
        th, td { border: 1px solid #475569; padding: 5px 7px; text-align: left; vertical-align: top; }
        th { background: #e2e8f0; font-size: 10.5px; }
        ${GVPL_BRAND_PRINT_CSS}
      </style></head><body>
      <div class="sheet">
        ${gvplLetterheadHtml()}
        <div class="head-bar">
          <span>NPD ENGINEERING FEASIBILITY REGISTER — ${tab}</span>
          <span>FY ${financialYear} | ${companyInfo?.companyName || 'Ghanshyam Valves Pvt. Ltd.'}</span>
        </div>
        <div style="position:relative;padding:10px;min-height:140mm;">
          ${gvplWatermarkHtml()}
          <div class="gvpl-content-above">
            <table>
              <thead>
                <tr><th>#</th><th>Enq. No. & Date</th><th>Customer Name</th><th>Item & Drawing</th><th style="text-align:right">Qty</th><th>Feasibility / Status</th><th>Remarks</th></tr>
              </thead>
              <tbody>${rowsHtml}</tbody>
            </table>
          </div>
        </div>
      </div></body></html>`;
    openBrandedPrintPopup(html, `GVPL NPD ${tab}`);
  };

  const columns: ColumnDef<SalesDocRecord>[] = [
    {
      key: 'docNo',
      label: 'Enq. No.',
      mono: true,
      accessor: (r) => r.docNo,
      render: (r) => <span className="font-mono font-bold text-[var(--gvpl-accent)]">{r.docNo}</span>,
    },
    {
      key: 'docDate',
      label: 'Enq. Date',
      mono: true,
      accessor: (r) => r.docDate,
      render: (r) => <span className="font-mono text-xs">{r.docDate}</span>,
    },
    {
      key: 'customerName',
      label: 'Customer Name',
      accessor: (r) => r.customerName,
      render: (r) => <div className="font-semibold text-[var(--gvpl-text)]">{r.customerName}</div>,
    },
    {
      key: 'items',
      label: 'Item Name & Engineering Specs',
      accessor: (r) => `${r.itemsJson || ''} ${r.remark || ''}`,
      render: (r) => {
        const lines = parseSalesLines(r.itemsJson);
        return (
          <div className="space-y-1 max-w-md">
            {lines.map((ln, i) => {
              const matched = items.find(
                (it) =>
                  (ln.itemId && it.id === ln.itemId) ||
                  it.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase()
              );
              return (
                <div key={i} className="text-xs flex flex-wrap items-center gap-1.5">
                  <span className="font-semibold text-[var(--gvpl-text)]">{ln.itemName}</span>
                  <span className="px-1.5 py-0.5 rounded bg-[var(--gvpl-header)] font-mono text-[10px]">
                    Drg: {ln.drawingReceipt}
                  </span>
                  {ln.materialGrade && (
                    <span className="px-1.5 py-0.5 rounded bg-[var(--gvpl-header)] text-[10px]">
                      {ln.materialGrade}
                    </span>
                  )}
                  {matched?.enquiryStatus === 'NEW_ENQUIRY' && (
                    <StatusBadge label="NEW ENQUIRY ITEM" />
                  )}
                </div>
              );
            })}
            {r.remark && (
              <div className="text-[11px] text-[var(--gvpl-text-meta)] truncate">{r.remark}</div>
            )}
          </div>
        );
      },
    },
    {
      key: 'qty',
      label: 'Qty',
      align: 'right',
      mono: true,
      accessor: (r) => parseSalesLines(r.itemsJson).reduce((s, l) => s + l.qty, 0),
      render: (r) => {
        const lines = parseSalesLines(r.itemsJson);
        const total = lines.reduce((s, l) => s + l.qty, 0);
        return (
          <span className="font-mono font-bold">
            {total} {lines[0]?.uom || 'NOS'}
          </span>
        );
      },
    },
    {
      key: 'feasibleStatus',
      label: 'Feasibility',
      accessor: (r) => r.feasibleStatus || 'PENDING',
      render: (r) => <StatusBadge label={r.feasibleStatus || 'PENDING'} />,
    },
  ];

  const matchingNewItems = useMemo(() => {
    if (!approveDoc) return [];
    const lines = parseSalesLines(approveDoc.itemsJson);
    return lines
      .map((ln) =>
        items.find(
          (it) =>
            ((ln.itemId && it.id === ln.itemId) ||
              it.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase()) &&
            String(it.enquiryStatus || '').toUpperCase() === 'NEW_ENQUIRY'
        )
      )
      .filter((x): x is NonNullable<typeof x> => Boolean(x));
  }, [approveDoc, items]);

  return (
    <div className="space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-[var(--gvpl-text)]">NPD — Sales Enquiry Engineering</h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Live feasibility review synced with Sales Enquiries, Item Master (New Enquiry promotion), Sample PRC &amp; Purchase Indent
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleExportCsv}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold hover:border-[var(--gvpl-accent)]"
          >
            <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-600" /> Excel / CSV
          </button>
          <button
            type="button"
            onClick={handlePrintRegister}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold hover:border-[var(--gvpl-accent)]"
          >
            <Printer className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" /> Print / PDF
          </button>
        </div>
      </div>

      {/* KPI Row */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <KpiCard title="Pending Review" value={pendingList.length} subtitle="Awaiting engineering sign-off" icon={<Clock className="w-4 h-4" />} />
        <KpiCard title="Accepted (Feasible)" value={acceptedList.length} subtitle="Ready for Quotation / Sample PRC" icon={<CheckCircle2 className="w-4 h-4" />} />
        <KpiCard title="Rejected (Not Feasible)" value={rejectedList.length} subtitle="Closed with NF Reason" icon={<XCircle className="w-4 h-4" />} />
        <KpiCard title="New Enquiry Items" value={newEnquiryItemsCount} subtitle="In Item Master pending promotion" icon={<Sparkles className="w-4 h-4" />} />
      </div>

      {/* Tabs + Search */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-1.5">
          {(
            [
              { id: 'PENDING', label: `Pending (${pendingList.length})` },
              { id: 'ACCEPTED', label: `Accepted (${acceptedList.length})` },
              { id: 'REJECTED', label: `Rejected (${rejectedList.length})` },
            ] as const
          ).map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => setTab(t.id)}
              className={`px-3.5 py-1.5 rounded-md text-xs font-semibold transition ${
                tab === t.id
                  ? 'bg-[var(--gvpl-accent)] text-white shadow-sm'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border border-[var(--gvpl-border)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search Enq. No., Customer, Item Name, Grade..."
          className="w-full sm:w-80 px-3 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
        />
      </div>

      {/* DataGrid */}
      <DataGrid
        rows={activeList}
        columns={columns}
        emptyTitle={`No ${tab.toLowerCase()} enquiries found.`}
        emptyHint="Enquiries created in Sales automatically appear here for engineering feasibility review."
        renderActions={(row) => {
          const lines = parseSalesLines(row.itemsJson);
          const firstLine = lines[0];
          const isFeasible = String(row.feasibleStatus || '').toUpperCase() === 'FEASIBLE';
          const isNotFeasible = String(row.feasibleStatus || '').toUpperCase() === 'NOT_FEASIBLE';
          return (
            <div className="inline-flex flex-wrap items-center justify-end gap-1">
              {canModifyNpd && !isFeasible && (
                <button
                  type="button"
                  onClick={() => openApproveModal(row)}
                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-950/60 dark:text-emerald-300"
                  title="Approve Engineering Feasibility"
                >
                  <CheckCircle2 className="w-3 h-3" /> Accept
                </button>
              )}
              {canModifyNpd && !isNotFeasible && (
                <button
                  type="button"
                  onClick={() => openRejectModal(row)}
                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-rose-50 text-rose-700 hover:bg-rose-100 dark:bg-rose-950/60 dark:text-rose-300"
                  title="Mark Not Feasible with Reason"
                >
                  <XCircle className="w-3 h-3" /> Reject
                </button>
              )}
              {isFeasible && canHandoff && (
                <>
                  <button
                    type="button"
                    onClick={() => requestSalesQuotationFromEnquiry(row)}
                    className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-blue-50 text-blue-700 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-300"
                    title="Convert to Sales Quotation"
                  >
                    <ClipboardCheck className="w-3 h-3" /> Quote
                  </button>
                  {firstLine && (
                    <>
                      <button
                        type="button"
                        onClick={() => requestSamplePrcFromEnquiry(row, firstLine.itemName, firstLine.qty)}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:text-indigo-300"
                        title="Create Sample PRC (NPD Route)"
                      >
                        <Factory className="w-3 h-3" /> Sample PRC
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          requestPurchaseIndent({
                            itemName: firstLine.itemName,
                            itemType: 'Raw Material',
                            uom: firstLine.uom || 'NOS',
                            qty: firstLine.qty || 1,
                            remark: `NPD Tooling / RM for ${row.docNo} (${row.customerName})`,
                            sourceLabel: 'NPD Feasibility',
                          })
                        }
                        className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-amber-50 text-amber-800 hover:bg-amber-100 dark:bg-amber-950/60 dark:text-amber-300"
                        title="Raise Purchase Indent for Sample Material / Tooling"
                      >
                        <ShoppingCart className="w-3 h-3" /> Indent
                      </button>
                    </>
                  )}
                </>
              )}
            </div>
          );
        }}
      />

      {/* Approve Modal */}
      <Modal
        open={approveDoc !== null}
        onClose={() => !submitting && setApproveDoc(null)}
        title={`Approve NPD Feasibility — ${approveDoc?.docNo || ''}`}
        maxWidthClass="max-w-xl"
        footer={
          <>
            <button
              type="button"
              disabled={submitting}
              onClick={() => setApproveDoc(null)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={submitting} label="Mark Feasible" onClick={handleConfirmApprove} />
          </>
        }
      >
        {approveDoc && (
          <div className="space-y-3">
            <div className="text-xs font-semibold text-[var(--gvpl-text)]">
              Customer: <span className="text-[var(--gvpl-accent)]">{approveDoc.customerName}</span> ({approveDoc.docDate})
            </div>
            <div className="space-y-1.5">
              {parseSalesLines(approveDoc.itemsJson).map((ln, idx) => {
                const matched = items.find((it) => it.itemName.toLowerCase() === ln.itemName.toLowerCase());
                return (
                  <div
                    key={idx}
                    className="p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-xs flex items-center justify-between gap-2"
                  >
                    <div>
                      <div className="font-semibold text-[var(--gvpl-text)]">
                        {ln.itemName} ({ln.qty} {ln.uom})
                      </div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)]">
                        BOM: {matched?.bomSummary || 'Standard valve routing'} | Stock: {matched?.stockQty ?? 0} | Tool Cost: {ln.toolCost || 0}
                      </div>
                    </div>
                    <StatusBadge label={`Drg: ${ln.drawingReceipt}`} />
                  </div>
                );
              })}
            </div>
            {matchingNewItems.length > 0 && (
              <label className="flex items-start gap-2.5 p-2.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-accent-soft)] cursor-pointer text-xs">
                <input
                  type="checkbox"
                  checked={promoteItems}
                  onChange={(e) => setPromoteItems(e.target.checked)}
                  className="mt-0.5"
                />
                <div>
                  <div className="font-bold text-[var(--gvpl-text)]">
                    Promote {matchingNewItems.length} NEW_ENQUIRY item(s) to EXISTING in Item Master
                  </div>
                  <div className="text-[11px] text-[var(--gvpl-text-sec)]">
                    {matchingNewItems.map((m) => m.itemName).join(', ')}
                  </div>
                </div>
              </label>
            )}
            <TextAreaField
              label="Engineering Feasibility Notes / Tooling Remarks"
              value={approveNote}
              onChange={setApproveNote}
              rows={3}
            />
          </div>
        )}
      </Modal>

      {/* Reject Modal */}
      <Modal
        open={rejectDoc !== null}
        onClose={() => !submitting && setRejectDoc(null)}
        title={`Reject Enquiry (Not Feasible) — ${rejectDoc?.docNo || ''}`}
        maxWidthClass="max-w-lg"
        footer={
          <>
            <button
              type="button"
              disabled={submitting}
              onClick={() => setRejectDoc(null)}
              className="px-4 py-2 text-xs rounded border border-[var(--gvpl-border)]"
            >
              Cancel
            </button>
            <SaveActionButton saving={submitting} label="Confirm Non-Feasible" onClick={handleConfirmReject} />
          </>
        }
      >
        <div className="space-y-3">
          <SearchableSelect
            label="Non-Feasibility Reason *"
            value={rejectReason}
            options={nfReasonOptions}
            onChange={setRejectReason}
            placeholder="Search Non-Feasibility Reason..."
            allowCustom
            addNewLabel="+ Add Reason to Master"
            onAddNew={(q) => {
              setNewReasonName(q);
              setAddReasonOpen(true);
            }}
          />
          {addReasonOpen && (
            <div className="p-3 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] space-y-2">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">Add Non-Feasibility Reason</div>
              <div className="grid grid-cols-3 gap-2">
                <Field label="Code" value={newReasonCode} onChange={setNewReasonCode} placeholder="NF - 005" />
                <div className="col-span-2">
                  <Field label="Description" value={newReasonName} onChange={setNewReasonName} placeholder="Reason name..." />
                </div>
              </div>
              <button
                type="button"
                onClick={handleSaveNewReason}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded bg-[var(--gvpl-accent)] text-white text-xs font-semibold"
              >
                <Plus className="w-3.5 h-3.5" /> Save Reason
              </button>
            </div>
          )}
          <TextAreaField
            label="Technical Details / Customer Feedback"
            value={rejectDetails}
            onChange={setRejectDetails}
            rows={3}
          />
        </div>
      </Modal>
    </div>
  );
};
