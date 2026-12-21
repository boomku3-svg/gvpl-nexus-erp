import React, { useMemo, useState } from 'react';
import {
  ArrowUpRight,
  Ban,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Factory,
  FileSpreadsheet,
  Layers,
  PackagePlus,
  Printer,
  RotateCcw,
  ShoppingCart,
  Sparkles,
  XCircle,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  DataGrid,
  KpiCard,
  StatusBadge,
  type ColumnDef,
} from '../components/UiPrimitives';
import type { SearchableOption } from '../components/SearchableSelect';
import { exportToCsv } from '../lib/csv';
import {
  openBrandedPrintPopup,
  gvplLetterheadHtml,
  gvplWatermarkHtml,
  GVPL_BRAND_PRINT_CSS,
} from '../lib/gvplPrintBrand';
import {
  NPD_DEFAULT_NF_REASONS,
  buildNpdRbacCapabilities,
  classifyEnquiryQueue,
  escapeNpdHtml,
  extractEnquiryRefsForItem,
  findEnquiryLinkedDocs,
  formatNpdQty,
  isCancelledEnquiry,
  isClosedLockedEnquiry,
  type NpdQueueTab,
} from '../lib/npdValidation';
import { parseSalesLines, type SalesLineItem } from '../lib/salesHelpers';
import {
  FIRESTORE_COLLECTIONS,
  type ItemRecord,
  type PrcRecord,
  type SalesDocRecord,
} from '../types/erp';
import {
  NpdApproveModal,
  NpdHandoffLinePickerModal,
  NpdReadOnlyBanner,
  NpdRejectModal,
  NpdReopenModal,
} from './NpdModals';

export const NpdView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    salesDocs,
    items,
    allPrcOrders: prcs,
    purchaseDocs,
    configMasters,
    saveRecord,
    canAccess,
    isAdmin,
    approveNpdEnquiry,
    rejectNpdEnquiry,
    reopenNpdEnquiry,
    promoteNewEnquiryItem,
    requestSalesQuotationFromEnquiry,
    requestSamplePrcFromEnquiry,
    requestPurchaseIndentFromEnquiry,
    setProductionSubSection,
    setDestination,
    notify,
  } = useErp();

  const rbac = useMemo(
    () =>
      buildNpdRbacCapabilities({
        isAdmin,
        canApproveNpd: canAccess('gen:npd:sales_enquiry', 'A'),
        canModifyNpd: canAccess('gen:npd:sales_enquiry', 'M'),
        canWriteSales: canAccess('gen:sales:sales_quotation', 'W'),
        canWriteProduction: canAccess('gen:production:sop_desk', 'W'),
        canWritePurchase: canAccess('gen:purchase:purchase_indent', 'W'),
      }),
    [isAdmin, canAccess]
  );

  const [tab, setTab] = useState<NpdQueueTab>('PENDING');
  const [search, setSearch] = useState('');

  const [approveDoc, setApproveDoc] = useState<SalesDocRecord | null>(null);
  const [rejectDoc, setRejectDoc] = useState<SalesDocRecord | null>(null);
  const [reopenDoc, setReopenDoc] = useState<SalesDocRecord | null>(null);
  const [handoffState, setHandoffState] = useState<{
    mode: 'SAMPLE_PRC' | 'INDENT';
    enquiry: SalesDocRecord;
  } | null>(null);
  const [promotingId, setPromotingId] = useState<string | null>(null);

  const enquiries = useMemo(
    () => salesDocs.filter((d) => String(d.docType || '').toUpperCase() === 'ENQUIRY'),
    [salesDocs]
  );

  const buckets = useMemo(() => {
    const pending: SalesDocRecord[] = [];
    const accepted: SalesDocRecord[] = [];
    const rejected: SalesDocRecord[] = [];
    enquiries.forEach((e) => {
      const b = classifyEnquiryQueue(e);
      if (b === 'PENDING') pending.push(e);
      else if (b === 'ACCEPTED') accepted.push(e);
      else if (b === 'REJECTED') rejected.push(e);
    });
    return { pending, accepted, rejected };
  }, [enquiries]);

  const newEnquiryItems = useMemo(
    () => items.filter((it) => String(it.enquiryStatus || '').toUpperCase() === 'NEW_ENQUIRY'),
    [items]
  );

  const samplePrcs = useMemo(
    () => prcs.filter((p) => String(p.mfgRoute || '').toUpperCase() === 'NPD'),
    [prcs]
  );

  const activeSamplePrcCount = useMemo(
    () =>
      samplePrcs.filter((p) => ['PLANNING', 'IN_PROGRESS', 'ON_HOLD'].includes(String(p.status || '').toUpperCase()))
        .length,
    [samplePrcs]
  );

  const nfReasonOptions = useMemo<SearchableOption[]>(() => {
    const cfg = configMasters
      .filter((c) => c.masterType === 'NON_FEASIBILITY_REASON' && String(c.status || '').toUpperCase() !== 'INACTIVE')
      .map((c) => {
        const lbl = [c.code, c.name].filter(Boolean).join(' — ');
        return { value: lbl, label: lbl, badge: c.code || 'NF' };
      });
    return cfg.length
      ? cfg
      : NPD_DEFAULT_NF_REASONS.map((r) => ({ value: r, label: r, badge: 'NF' }));
  }, [configMasters]);

  const filteredEnquiries = useMemo(() => {
    const base =
      tab === 'PENDING'
        ? buckets.pending
        : tab === 'ACCEPTED'
        ? buckets.accepted
        : tab === 'REJECTED'
        ? buckets.rejected
        : enquiries;
    const q = search.trim().toLowerCase();
    if (!q) return base;
    return base.filter((e) =>
      [e.docNo, e.docDate, e.customerName, e.itemsJson, e.remark, e.refNo, e.status, e.feasibleStatus]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [tab, buckets, enquiries, search]);

  const filteredNewItems = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return newEnquiryItems;
    return newEnquiryItems.filter((it) =>
      [it.itemCode, it.itemName, it.category, it.materialGrade, it.bomSummary, it.uom]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [newEnquiryItems, search]);

  const filteredSamplePrcs = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return samplePrcs;
    return samplePrcs.filter((p) =>
      [p.prcNo, p.soNo, p.customerName, p.productName, p.currentStage, p.status]
        .join(' ')
        .toLowerCase()
        .includes(q)
    );
  }, [samplePrcs, search]);

  const handleAddNfReason = async (code: string, name: string): Promise<boolean> => {
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        null,
        {
          masterType: 'NON_FEASIBILITY_REASON',
          code,
          name,
          status: 'ACTIVE',
          flagA: false,
          flagB: false,
          numericValue: 0,
          details: 'Added from NPD Feasibility Review',
        },
        'Non-Feasibility Reason',
        code
      );
      return true;
    } catch {
      return false;
    }
  };

  const handlePromoteItem = async (item: ItemRecord) => {
    if (promotingId) return;
    setPromotingId(item.id);
    try {
      await promoteNewEnquiryItem(item);
    } finally {
      setPromotingId(null);
    }
  };

  const handleExportCsv = () => {
    const filename = `gvpl_npd_${tab.toLowerCase()}_${financialYear.replace(/\s+/g, '_')}.csv`;
    if (tab === 'NEW_ITEMS') {
      const headers = ['Sr', 'Code', 'Item Name', 'Category', 'Grade', 'BOM Summary', 'Enquiries', 'Status'];
      const rows = filteredNewItems.map((it, idx) => [
        idx + 1,
        it.itemCode,
        it.itemName,
        it.category,
        it.materialGrade || '-',
        it.bomSummary || '-',
        extractEnquiryRefsForItem(it, enquiries).map((e) => e.docNo).join(', ') || '-',
        it.enquiryStatus || 'NEW_ENQUIRY',
      ]);
      exportToCsv(filename, headers, rows);
      notify(`Exported ${rows.length} row(s) from NPD ${tab}.`, 'success');
    } else if (tab === 'SAMPLE_PRCS') {
      const headers = ['Sr', 'PRC No', 'Enquiry No', 'Customer', 'Product', 'Qty', 'Stage', 'Status'];
      const rows = filteredSamplePrcs.map((p, idx) => [
        idx + 1,
        p.prcNo,
        p.soNo || '-',
        p.customerName,
        p.productName,
        formatNpdQty(p.qty),
        p.currentStage || '-',
        p.status,
      ]);
      exportToCsv(filename, headers, rows);
      notify(`Exported ${rows.length} row(s) from NPD ${tab}.`, 'success');
    } else {
      const headers = [
        'Sr',
        'Enquiry No',
        'Date',
        'Customer',
        'Ref No',
        'Items',
        'Tooling Total',
        'Feasibility',
        'Status',
        'Quotation',
        'Sample PRCs',
        'Indents',
        'Reviewed By',
        'Review Date',
        'Remark',
      ];
      const rows = filteredEnquiries.map((e, idx) => {
        const lines = parseSalesLines(e.itemsJson);
        const links = findEnquiryLinkedDocs({ enquiry: e, salesDocs, prcs, purchaseDocs });
        return [
          idx + 1,
          e.docNo,
          e.docDate,
          e.customerName,
          e.refNo || '-',
          lines.map((l) => `${l.itemName} (${formatNpdQty(l.qty)} ${l.uom}, ${l.feasibilityStatus || 'PENDING'})`).join('; '),
          lines.reduce((s, l) => s + Number(l.toolCost || 0), 0),
          e.feasibleStatus,
          e.status,
          links.activeQuotation?.docNo || '-',
          links.samplePrcs.map((p) => p.prcNo).join(', ') || '-',
          links.indents.map((i) => i.docNo).join(', ') || '-',
          e.approvedBy || '-',
          e.approvedDate || '-',
          e.remark || '-',
        ];
      });
      exportToCsv(filename, headers, rows);
      notify(`Exported ${rows.length} row(s) from NPD ${tab}.`, 'success');
    }
  };

  const handlePrintRegister = () => {
    const bodyRows = filteredEnquiries
      .map((e, i) => {
        const lines = parseSalesLines(e.itemsJson);
        const links = findEnquiryLinkedDocs({ enquiry: e, salesDocs, prcs, purchaseDocs });
        const lineHtml = lines.length
          ? lines
              .map(
                (l) =>
                  `${escapeNpdHtml(l.itemName)} (${escapeNpdHtml(formatNpdQty(l.qty))} ${escapeNpdHtml(l.uom || 'NOS')}, Drg:${escapeNpdHtml(l.drawingReceipt || 'NO')}, ${escapeNpdHtml(l.feasibilityStatus || 'PENDING')})`
              )
              .join('<br/>')
          : '-';
        const linkSummary = [
          links.activeQuotation ? `QT: ${escapeNpdHtml(links.activeQuotation.docNo)}` : '',
          links.samplePrcs.length ? `PRC: ${escapeNpdHtml(links.samplePrcs.map((p) => p.prcNo).join(', '))}` : '',
          links.indents.length ? `IND: ${escapeNpdHtml(links.indents.map((d) => d.docNo).join(', '))}` : '',
        ]
          .filter(Boolean)
          .join('<br/>');
        return `
          <tr>
            <td>${i + 1}</td>
            <td><strong>${escapeNpdHtml(e.docNo)}</strong><br/><span>${escapeNpdHtml(e.docDate)}</span></td>
            <td>${escapeNpdHtml(e.customerName)}<br/><span>${escapeNpdHtml(e.refNo || '-')}</span></td>
            <td>${lineHtml}</td>
            <td><strong>${escapeNpdHtml(e.feasibleStatus)}</strong><br/>${escapeNpdHtml(e.status)}</td>
            <td>${linkSummary || '-'}</td>
            <td>${escapeNpdHtml(e.approvedBy || '-')}</td>
            <td>${escapeNpdHtml(e.remark || '-')}</td>
          </tr>
        `;
      })
      .join('');

    const printHtml = `
      <!doctype html>
      <html>
        <head>
          <meta charset="utf-8" />
          <title>GVPL NPD Feasibility Register — ${escapeNpdHtml(tab)}</title>
          <style>
            ${GVPL_BRAND_PRINT_CSS}
            table { width: 100%; border-collapse: collapse; margin-top: 12px; font-size: 11px; }
            th, td { border: 1px solid #cbd5e1; padding: 6px 8px; vertical-align: top; text-align: left; }
            th { background: #1E4E79; color: #fff; font-weight: 700; }
            span { color: #64748b; font-size: 10px; }
            .reg-hdr { display:flex; justify-content:space-between; align-items:center; background:#f1f5f9; border:1px solid #cbd5e1; padding:8px 10px; margin-top:8px; font-size:11px; }
          </style>
        </head>
        <body>
          ${gvplWatermarkHtml()}
          <div class="doc-sheet">
            ${gvplLetterheadHtml()}
            <div class="reg-hdr">
              <strong>NPD FEASIBILITY REGISTER — ${escapeNpdHtml(tab)}</strong>
              <span>${escapeNpdHtml(companyInfo?.companyName || 'GVPL')} • FY ${escapeNpdHtml(financialYear)} • ${filteredEnquiries.length} Enquiries</span>
            </div>
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Enquiry No / Date</th>
                  <th>Customer / Ref</th>
                  <th>Line Items (Qty, Drg, Feasibility)</th>
                  <th>Status</th>
                  <th>Linked Docs</th>
                  <th>Reviewed By</th>
                  <th>Remarks / NF Reason</th>
                </tr>
              </thead>
              <tbody>${bodyRows || '<tr><td colspan="8">No records</td></tr>'}</tbody>
            </table>
          </div>
        </body>
      </html>
    `;
    const ok = openBrandedPrintPopup(printHtml, `GVPL NPD Feasibility Register — ${tab}`);
    if (!ok) notify('Popup blocked. Allow popups to print.', 'error');
  };

  const enquiryColumns: ColumnDef<SalesDocRecord>[] = [
    {
      key: 'docNo',
      label: 'Enquiry No',
      accessor: (r) => r.docNo,
      render: (r) => (
        <div>
          <div className="font-bold text-[var(--gvpl-primary)]">{r.docNo}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">
            {r.docDate}
            {r.refNo ? ` • Ref: ${r.refNo}` : ''}
          </div>
        </div>
      ),
    },
    {
      key: 'customerName',
      label: 'Customer',
      accessor: (r) => r.customerName,
      render: (r) => (
        <div>
          <div className="font-semibold text-[var(--gvpl-text)]">{r.customerName}</div>
          {r.deliveryDate && (
            <div className="text-[11px] text-[var(--gvpl-muted)]">Target: {r.deliveryDate}</div>
          )}
        </div>
      ),
    },
    {
      key: 'items',
      label: 'Items & Feasibility',
      accessor: (r) => r.itemsJson,
      render: (r) => {
        const lines = parseSalesLines(r.itemsJson);
        if (!lines.length) return <span className="text-[var(--gvpl-muted)]">—</span>;
        const toolSum = lines.reduce((s, l) => s + Number(l.toolCost || 0), 0);
        const feasibleCnt = lines.filter((l) => l.feasibilityStatus === 'FEASIBLE').length;
        const notFeasCnt = lines.filter((l) => l.feasibilityStatus === 'NOT_FEASIBLE').length;
        const drgYes = lines.filter((l) => l.drawingReceipt === 'YES').length;
        return (
          <div className="space-y-0.5 text-xs">
            <div className="font-semibold text-[var(--gvpl-text)]">
              {lines[0].itemName}
              {lines.length > 1 ? ` +${lines.length - 1} more` : ''}
            </div>
            <div className="text-[11px] text-[var(--gvpl-muted)]">
              Qty: {formatNpdQty(lines.reduce((s, l) => s + Number(l.qty || 0), 0))} • Drg: {drgYes}/{lines.length}
              {toolSum > 0 ? ` • Tool: ₹${toolSum.toLocaleString('en-IN')}` : ''}
            </div>
            {(feasibleCnt > 0 || notFeasCnt > 0) && (
              <div className="flex flex-wrap gap-1 pt-0.5">
                {feasibleCnt > 0 && (
                  <span className="px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-300 text-[10px] font-bold">
                    {feasibleCnt} Feasible
                  </span>
                )}
                {notFeasCnt > 0 && (
                  <span className="px-1.5 py-0.5 rounded bg-rose-500/15 text-rose-300 text-[10px] font-bold">
                    {notFeasCnt} Not Feas.
                  </span>
                )}
              </div>
            )}
          </div>
        );
      },
    },
    {
      key: 'links',
      label: 'Linked Docs',
      accessor: (r) => r.docNo,
      render: (r) => {
        const links = findEnquiryLinkedDocs({ enquiry: r, salesDocs, prcs, purchaseDocs });
        const hasAny =
          Boolean(links.activeQuotation) || links.samplePrcs.length > 0 || links.indents.length > 0;
        if (!hasAny) {
          return <span className="text-[11px] text-[var(--gvpl-muted)]">None yet</span>;
        }
        return (
          <div className="flex flex-col gap-1 text-[10px]">
            {links.activeQuotation && (
              <span className="inline-flex w-fit items-center gap-1 px-1.5 py-0.5 rounded bg-sky-500/15 text-sky-300 font-bold">
                QT: {links.activeQuotation.docNo}
              </span>
            )}
            {links.samplePrcs.length > 0 && (
              <span className="inline-flex w-fit items-center gap-1 px-1.5 py-0.5 rounded bg-indigo-500/15 text-indigo-300 font-bold">
                PRC: {links.samplePrcs.length} ({links.activeSamplePrcs.length} open)
              </span>
            )}
            {links.indents.length > 0 && (
              <span className="inline-flex w-fit items-center gap-1 px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-300 font-bold">
                IND: {links.indents.length} ({links.activeIndents.length} open)
              </span>
            )}
          </div>
        );
      },
    },
    {
      key: 'feasibleStatus',
      label: 'Feasibility',
      accessor: (r) => `${r.feasibleStatus} ${r.status}`,
      render: (r) => (
        <div className="flex flex-col gap-1">
          <StatusBadge label={isCancelledEnquiry(r) ? 'CANCELLED' : r.feasibleStatus || 'PENDING'} />
          {!isCancelledEnquiry(r) && r.status && r.status !== 'PENDING' && (
            <span className="text-[10px] font-semibold text-[var(--gvpl-muted)]">{r.status}</span>
          )}
        </div>
      ),
    },
    {
      key: 'approvedBy',
      label: 'Reviewed By',
      accessor: (r) => r.approvedBy || r.updatedByName || '-',
      render: (r) => (
        <div className="text-xs">
          <div className="font-semibold text-[var(--gvpl-text)]">{r.approvedBy || '—'}</div>
          {r.approvedDate && <div className="text-[11px] text-[var(--gvpl-muted)]">{r.approvedDate}</div>}
        </div>
      ),
    },
    {
      key: 'remark',
      label: 'Notes / NF Reason',
      accessor: (r) => r.remark || '',
      render: (r) => (
        <div className="text-xs text-[var(--gvpl-muted)] max-w-xs line-clamp-2" title={r.remark || ''}>
          {r.remark || '—'}
        </div>
      ),
    },
  ];

  const newItemColumns: ColumnDef<ItemRecord>[] = [
    {
      key: 'itemCode',
      label: 'Code',
      accessor: (it) => it.itemCode,
      render: (it) => <span className="font-bold text-[var(--gvpl-primary)]">{it.itemCode || '—'}</span>,
    },
    {
      key: 'itemName',
      label: 'New Enquiry Item',
      accessor: (it) => it.itemName,
      render: (it) => (
        <div>
          <div className="font-semibold text-[var(--gvpl-text)]">{it.itemName}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">
            {it.category || '—'}
            {it.materialGrade ? ` • ${it.materialGrade}` : ''}
          </div>
        </div>
      ),
    },
    {
      key: 'bomSummary',
      label: 'BOM / UOM',
      accessor: (it) => it.bomSummary || '',
      render: (it) => (
        <div className="text-xs">
          <div>{it.bomSummary || 'Standard Route'}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">{it.uom || 'NOS'}</div>
        </div>
      ),
    },
    {
      key: 'enqRefs',
      label: 'Linked Enquiries',
      accessor: (it) => extractEnquiryRefsForItem(it, enquiries).map((e) => e.docNo).join(', '),
      render: (it) => {
        const refs = extractEnquiryRefsForItem(it, enquiries);
        if (!refs.length) return <span className="text-[11px] text-[var(--gvpl-muted)]">Unlinked</span>;
        return (
          <div className="flex flex-wrap gap-1">
            {refs.map((e) => (
              <span
                key={e.id}
                className="px-1.5 py-0.5 rounded bg-sky-500/15 text-sky-300 text-[10px] font-bold"
              >
                {e.docNo} ({e.feasibleStatus})
              </span>
            ))}
          </div>
        );
      },
    },
    {
      key: 'status',
      label: 'Item Status',
      accessor: (it) => it.enquiryStatus || '',
      render: (it) => <StatusBadge label={it.enquiryStatus || 'NEW_ENQUIRY'} />,
    },
  ];

  const samplePrcColumns: ColumnDef<PrcRecord>[] = [
    {
      key: 'prcNo',
      label: 'Sample PRC No',
      accessor: (p) => p.prcNo,
      render: (p) => (
        <div>
          <div className="font-bold text-[var(--gvpl-primary)]">{p.prcNo}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">{p.prcDate}</div>
        </div>
      ),
    },
    {
      key: 'soNo',
      label: 'Enquiry Ref',
      accessor: (p) => p.soNo || '',
      render: (p) => (
        <div>
          <div className="font-semibold text-[var(--gvpl-text)]">{p.soNo || '—'}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">{p.customerName}</div>
        </div>
      ),
    },
    {
      key: 'productName',
      label: 'Product / Qty',
      accessor: (p) => p.productName,
      render: (p) => (
        <div>
          <div className="font-semibold text-[var(--gvpl-text)]">{p.productName}</div>
          <div className="text-[11px] text-[var(--gvpl-muted)]">
            Qty: {formatNpdQty(p.qty)} • Done: {formatNpdQty(p.completedQty || 0)}
          </div>
        </div>
      ),
    },
    {
      key: 'stage',
      label: 'Current Stage',
      accessor: (p) => p.currentStage || '',
      render: (p) => <span className="text-xs font-semibold">{p.currentStage || '—'}</span>,
    },
    {
      key: 'status',
      label: 'Status',
      accessor: (p) => p.status,
      render: (p) => <StatusBadge label={p.status || 'PLANNING'} />,
    },
  ];

  const tabs: Array<{ key: NpdQueueTab; label: string; count: number; icon: React.ReactNode }> = [
    { key: 'PENDING', label: 'Pending', count: buckets.pending.length, icon: <Clock size={14} /> },
    { key: 'ACCEPTED', label: 'Accepted', count: buckets.accepted.length, icon: <CheckCircle2 size={14} /> },
    { key: 'REJECTED', label: 'Rejected', count: buckets.rejected.length, icon: <XCircle size={14} /> },
    { key: 'NEW_ITEMS', label: 'New Items', count: newEnquiryItems.length, icon: <PackagePlus size={14} /> },
    { key: 'SAMPLE_PRCS', label: 'Sample PRCs', count: samplePrcs.length, icon: <Factory size={14} /> },
    { key: 'ALL', label: 'All Enquiries', count: enquiries.length, icon: <Layers size={14} /> },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-extrabold tracking-tight text-[var(--gvpl-text)] flex items-center gap-2">
            <Sparkles size={20} className="text-[var(--gvpl-primary)]" />
            NPD — Sales Enquiry Feasibility
          </h2>
          <p className="text-xs text-[var(--gvpl-muted)] mt-0.5">
            Per-line feasibility &amp; tooling review, New Enquiry item promotion, Sample PRCs &amp; Purchase Indents
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button type="button" className="gvpl-btn gvpl-btn-ghost" onClick={handleExportCsv}>
            <FileSpreadsheet size={15} /> Export CSV
          </button>
          {tab !== 'NEW_ITEMS' && tab !== 'SAMPLE_PRCS' && (
            <button type="button" className="gvpl-btn gvpl-btn-primary" onClick={handlePrintRegister}>
              <Printer size={15} /> Print Register
            </button>
          )}
        </div>
      </div>

      <NpdReadOnlyBanner visible={!rbac.canDecideNpd} />

      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3">
        <KpiCard
          title="Pending Review"
          value={String(buckets.pending.length)}
          subtitle="Active awaiting NPD"
          icon={<Clock size={18} />}
        />
        <KpiCard
          title="Feasible (Accepted)"
          value={String(buckets.accepted.length)}
          subtitle="Ready for QT / PRC"
          icon={<CheckCircle2 size={18} />}
        />
        <KpiCard
          title="Rejected / NF"
          value={String(buckets.rejected.length)}
          subtitle="Not Feasible / Regret"
          icon={<XCircle size={18} />}
        />
        <KpiCard
          title="New Enquiry Items"
          value={String(newEnquiryItems.length)}
          subtitle="Pending promotion"
          icon={<PackagePlus size={18} />}
        />
        <KpiCard
          title="Sample PRCs"
          value={String(samplePrcs.length)}
          subtitle={`${activeSamplePrcCount} active`}
          icon={<Factory size={18} />}
        />
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-1.5">
          {tabs.map((t) => {
            const active = tab === t.key;
            return (
              <button
                key={t.key}
                type="button"
                onClick={() => setTab(t.key)}
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-bold border transition ${
                  active
                    ? 'bg-[var(--gvpl-primary)] text-white border-[var(--gvpl-primary)]'
                    : 'bg-[var(--gvpl-surface)] text-[var(--gvpl-muted)] border-[var(--gvpl-border)] hover:text-[var(--gvpl-text)]'
                }`}
              >
                {t.icon}
                {t.label}
                <span
                  className={`px-1.5 py-0.5 rounded-full text-[10px] ${
                    active ? 'bg-white/20 text-white' : 'bg-[var(--gvpl-surface-2)]'
                  }`}
                >
                  {t.count}
                </span>
              </button>
            );
          })}
        </div>
        <input
          type="text"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search enquiry, customer, item, PRC..."
          className="gvpl-input max-w-xs h-9 text-xs"
        />
      </div>

      {tab === 'NEW_ITEMS' ? (
        <DataGrid
          rows={filteredNewItems}
          columns={newItemColumns}
          emptyTitle="No New Enquiry Items"
          emptyHint="Items flagged NEW_ENQUIRY in Item Master appear here until promoted to EXISTING."
          renderActions={(item: ItemRecord) =>
            rbac.canPromoteItems ? (
              <button
                type="button"
                disabled={promotingId === item.id}
                onClick={() => handlePromoteItem(item)}
                className="gvpl-btn gvpl-btn-primary text-xs py-1 px-2.5 disabled:opacity-50"
              >
                <CheckCircle2 size={13} /> {promotingId === item.id ? 'Promoting...' : 'Promote to Existing'}
              </button>
            ) : null
          }
        />
      ) : tab === 'SAMPLE_PRCS' ? (
        <DataGrid
          rows={filteredSamplePrcs}
          columns={samplePrcColumns}
          emptyTitle="No NPD Sample PRCs Yet"
          emptyHint="Raise a Sample PRC (NPD) from any Accepted enquiry to track prototype development here."
          renderActions={() => (
            <button
              type="button"
              onClick={() => {
                setProductionSubSection('SOP_DESK');
                setDestination('PRODUCTION');
              }}
              className="gvpl-btn gvpl-btn-ghost text-xs py-1 px-2.5"
            >
              <ArrowUpRight size={13} /> Open PRC Desk
            </button>
          )}
        />
      ) : (
        <DataGrid
          rows={filteredEnquiries}
          columns={enquiryColumns}
          emptyTitle={`No Enquiries in ${tab}`}
          emptyHint="Sales Enquiries automatically sync here for technical feasibility review and handoffs."
          renderActions={(row: SalesDocRecord) => {
            const isCancelled = isCancelledEnquiry(row);
            const isLocked = isClosedLockedEnquiry(row);
            const isFeasible = String(row.feasibleStatus || '').toUpperCase() === 'FEASIBLE';
            const isNotFeasible =
              String(row.feasibleStatus || '').toUpperCase() === 'NOT_FEASIBLE' ||
              String(row.status || '').toUpperCase() === 'REGRETTED';
            const links = findEnquiryLinkedDocs({ enquiry: row, salesDocs, prcs, purchaseDocs });
            const hasLines = parseSalesLines(row.itemsJson).length > 0;
            const canEditDecision = rbac.canDecideNpd && (!isLocked || rbac.canReopenOrOverride);
            return (
              <div className="flex flex-wrap items-center gap-1.5 justify-end">
                {canEditDecision && (!isFeasible || isLocked) && (
                  <button
                    type="button"
                    onClick={() => setApproveDoc(row)}
                    className="gvpl-btn bg-emerald-600 hover:bg-emerald-500 text-white text-[11px] py-1 px-2"
                    title="Review per-line feasibility & mark Feasible"
                  >
                    <CheckCircle2 size={12} /> {isFeasible ? 'Edit Review' : 'Feasible'}
                  </button>
                )}
                {canEditDecision && isFeasible && !isLocked && (
                  <button
                    type="button"
                    onClick={() => setApproveDoc(row)}
                    className="gvpl-btn gvpl-btn-ghost text-[11px] py-1 px-2"
                    title="Update per-line feasibility / costing"
                  >
                    <ClipboardCheck size={12} /> Review
                  </button>
                )}
                {canEditDecision && !isNotFeasible && !isCancelled && (
                  <button
                    type="button"
                    onClick={() => setRejectDoc(row)}
                    className="gvpl-btn bg-rose-600 hover:bg-rose-500 text-white text-[11px] py-1 px-2"
                    title="Reject / Mark Not Feasible"
                  >
                    <XCircle size={12} /> Reject
                  </button>
                )}
                {!isCancelled && !isNotFeasible && isFeasible && rbac.canWriteSales && !links.activeQuotation && (
                  <button
                    type="button"
                    onClick={() => requestSalesQuotationFromEnquiry(row)}
                    className="gvpl-btn gvpl-btn-primary text-[11px] py-1 px-2"
                    title="Create Sales Quotation from Enquiry"
                  >
                    <ArrowUpRight size={12} /> Quotation
                  </button>
                )}
                {!isCancelled && !isNotFeasible && isFeasible && hasLines && rbac.canWriteProduction && (
                  <button
                    type="button"
                    onClick={() => setHandoffState({ mode: 'SAMPLE_PRC', enquiry: row })}
                    className="gvpl-btn gvpl-btn-ghost text-[11px] py-1 px-2"
                    title="Pick line & raise Sample PRC"
                  >
                    <Factory size={12} /> Sample PRC
                  </button>
                )}
                {!isCancelled && !isNotFeasible && isFeasible && hasLines && rbac.canWritePurchase && (
                  <button
                    type="button"
                    onClick={() => setHandoffState({ mode: 'INDENT', enquiry: row })}
                    className="gvpl-btn gvpl-btn-ghost text-[11px] py-1 px-2"
                    title="Pick line & raise Purchase Indent"
                  >
                    <ShoppingCart size={12} /> Indent
                  </button>
                )}
                {rbac.canReopenOrOverride && (isFeasible || isNotFeasible || isLocked) && (
                  <button
                    type="button"
                    onClick={() => setReopenDoc(row)}
                    className="gvpl-btn gvpl-btn-ghost text-amber-300 text-[11px] py-1 px-2"
                    title="Admin: Reopen back to Pending"
                  >
                    <RotateCcw size={12} /> Reopen
                  </button>
                )}
                {isCancelled && !rbac.canReopenOrOverride && (
                  <span className="inline-flex items-center gap-1 text-[11px] text-[var(--gvpl-muted)] px-2">
                    <Ban size={12} /> Locked
                  </span>
                )}
              </div>
            );
          }}
        />
      )}

      <NpdApproveModal
        enquiry={approveDoc}
        items={items}
        rbac={rbac}
        onClose={() => setApproveDoc(null)}
        onConfirm={async ({ note, promoteItems, lines, targetDate, estLeadTimeDays, overrideReason }) => {
          if (!approveDoc) return false;
          return approveNpdEnquiry(
            approveDoc,
            note,
            promoteItems,
            lines,
            targetDate,
            estLeadTimeDays,
            overrideReason
          );
        }}
      />

      <NpdRejectModal
        enquiry={rejectDoc}
        nfReasonOptions={nfReasonOptions}
        configMasters={configMasters}
        salesDocs={salesDocs}
        prcs={prcs}
        rbac={rbac}
        onAddNfReason={handleAddNfReason}
        onClose={() => setRejectDoc(null)}
        onConfirm={async ({ reason, details, overrideReason }) => {
          if (!rejectDoc) return false;
          return rejectNpdEnquiry(rejectDoc, reason, details, overrideReason);
        }}
      />

      <NpdReopenModal
        enquiry={reopenDoc}
        rbac={rbac}
        onClose={() => setReopenDoc(null)}
        onConfirm={async (reason) => {
          if (!reopenDoc) return false;
          return reopenNpdEnquiry(reopenDoc, reason);
        }}
      />

      <NpdHandoffLinePickerModal
        mode={handoffState?.mode || 'SAMPLE_PRC'}
        enquiry={handoffState?.enquiry || null}
        prcs={prcs}
        purchaseDocs={purchaseDocs}
        rbac={rbac}
        onClose={() => setHandoffState(null)}
        onConfirm={(line: SalesLineItem, qty: number) => {
          if (!handoffState) return false;
          if (handoffState.mode === 'SAMPLE_PRC') {
            return requestSamplePrcFromEnquiry(handoffState.enquiry, line.itemName, qty, line.itemId);
          }
          return requestPurchaseIndentFromEnquiry(
            handoffState.enquiry,
            line.itemName,
            qty,
            line.uom || 'NOS',
            line.itemId
          );
        }}
      />
    </div>
  );
};
