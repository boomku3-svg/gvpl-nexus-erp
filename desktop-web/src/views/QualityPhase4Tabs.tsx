import React, { useMemo, useState } from 'react';
import { Award, CheckCircle2, Edit2, FileCheck2, Plus, Printer, ShieldCheck, Trash2 } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { DriveAttachmentControl, DriveRowAttachmentChip } from '../components/DriveAttachmentControl';
import { AdaptiveRowActions, Field, InlineFormError, Modal, SaveActionButton, SelectField, StatusBadge } from '../components/UiPrimitives';
import { SearchableSelect } from '../components/SearchableSelect';
import { TpiWitnessHoldPointsPanel } from '../components/ValveLifecyclePanels';
import { exportToCsv } from '../lib/csv';
import { daysUntilDate, todayDisplayDate } from '../lib/phase4Engines';
import { buildQualityRbacCapabilities, validateQaComplianceRecord } from '../lib/qualityValidation';
import {
  EMPTY_TPI_META,
  mergeTpiWitnessMeta,
  parseTpiWitnessMeta,
  stripTpiWitnessMeta,
  type TpiWitnessMeta,
} from '../lib/valveLifecycleEngine';
import { printInspectionCallLetterWeb } from '../lib/valveLifecyclePrint';
import { FIRESTORE_COLLECTIONS, type QaComplianceRecord } from '../types/erp';

type QaMode = 'CALIBRATION' | 'TPI_INSPECTION' | 'DOC_VAULT';

function computeCalBadge(rec: QaComplianceRecord): QaComplianceRecord['status'] {
  const days = daysUntilDate(rec.dueDate);
  if (days === null) return rec.status || 'VALID';
  if (days < 0) return 'OVERDUE';
  if (days <= 30) return 'DUE_SOON';
  return 'VALID';
}

export const QualityCompliancePhase4Tab: React.FC<{ mode: QaMode }> = ({ mode }) => {
  const {
    companyInfo,
    qaComplianceRecords,
    prcOrders,
    salesDocs,
    parties,
    valveSerials,
    isAdmin,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    saveRecord,
    deleteRecord,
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
  const canDelete = rbac.canDeleteQuality;
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<QaComplianceRecord | null>(null);
  const [saving, setSaving] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const [docNo, setDocNo] = useState('');
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState('Pressure Gauge');
  const [gaugeCode, setGaugeCode] = useState('');
  const [nablCertNo, setNablCertNo] = useState('');
  const [agencyName, setAgencyName] = useState('');
  const [lastDate, setLastDate] = useState(todayDisplayDate());
  const [dueDate, setDueDate] = useState('');
  const [prcNo, setPrcNo] = useState('');
  const [soNo, setSoNo] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [valveSerialNo, setValveSerialNo] = useState('');
  const [qapStage, setQapStage] = useState('Hydrostatic Witness (API 598)');
  const [releaseNoteNo, setReleaseNoteNo] = useState('');
  const [drawingRev, setDrawingRev] = useState('R0');
  const [docCategory, setDocCategory] = useState('GA_DRAWING');
  const [effectiveDate, setEffectiveDate] = useState(todayDisplayDate());
  const [ownerName, setOwnerName] = useState('QA Head');
  const [photoProofDataUrl, setPhotoProofDataUrl] = useState('');
  const [status, setStatus] = useState<QaComplianceRecord['status']>('VALID');
  const [remark, setRemark] = useState('');
  const [tpiMeta, setTpiMeta] = useState<TpiWitnessMeta>({
    ...EMPTY_TPI_META,
    holdPoints: ['PENDING', 'PENDING', 'PENDING', 'PENDING'],
  });

  const modeRecords = useMemo(
    () => qaComplianceRecords.filter((r) => r.recordType === mode),
    [qaComplianceRecords, mode]
  );

  const openModal = (rec?: QaComplianceRecord) => {
    setErr(null);
    setEditing(rec || null);
    setDocNo(rec?.docNo || '');
    setTitle(rec?.title || '');
    setCategory(rec?.category || (mode === 'CALIBRATION' ? 'Pressure Gauge' : ''));
    setGaugeCode(rec?.gaugeCode || '');
    setNablCertNo(rec?.nablCertNo || '');
    setAgencyName(rec?.agencyName || (mode === 'TPI_INSPECTION' ? 'TUV India / IBR' : ''));
    setLastDate(rec?.lastDate || todayDisplayDate());
    setDueDate(rec?.dueDate || '');
    setPrcNo(rec?.prcNo || '');
    setSoNo(rec?.soNo || '');
    setCustomerName(rec?.customerName || '');
    setValveSerialNo(rec?.valveSerialNo || '');
    setQapStage(rec?.qapStage || 'Hydrostatic Witness (API 598)');
    setReleaseNoteNo(rec?.releaseNoteNo || '');
    setDrawingRev(rec?.drawingRev || 'R0');
    setDocCategory(rec?.docCategory || 'GA_DRAWING');
    setEffectiveDate(rec?.effectiveDate || todayDisplayDate());
    setOwnerName(rec?.ownerName || 'QA Head');
    setPhotoProofDataUrl(rec?.photoProofDataUrl || '');
    setStatus(
      rec?.status ||
        (mode === 'CALIBRATION' ? 'VALID' : mode === 'TPI_INSPECTION' ? 'SCHEDULED' : 'ACTIVE')
    );
    setRemark(mode === 'TPI_INSPECTION' ? stripTpiWitnessMeta(rec?.remark) : rec?.remark || '');
    setTpiMeta(
      mode === 'TPI_INSPECTION'
        ? parseTpiWitnessMeta(rec?.remark)
        : { ...EMPTY_TPI_META, holdPoints: ['PENDING', 'PENDING', 'PENDING', 'PENDING'] }
    );
    setModalOpen(true);
  };

  const q = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      modeRecords.filter((r) => {
        const effStatus = mode === 'CALIBRATION' ? computeCalBadge(r) : r.status;
        if (statusFilter !== 'ALL' && effStatus !== statusFilter) return false;
        if (!q) return true;
        return `${r.docNo} ${r.title} ${r.gaugeCode} ${r.nablCertNo} ${r.agencyName} ${r.prcNo} ${r.soNo} ${r.customerName} ${r.releaseNoteNo}`
          .toLowerCase()
          .includes(q);
      }),
    [modeRecords, mode, statusFilter, q]
  );

  const handleSave = async () => {
    const pref = mode === 'CALIBRATION' ? 'CAL' : mode === 'TPI_INSPECTION' ? 'TPI' : 'DOC';
    const autoNo = docNo.trim() || `${pref}/${String(modeRecords.length + 1).padStart(3, '0')}`;
    const resolvedTitle = (title.trim() || (mode === 'CALIBRATION' ? gaugeCode.trim() : '')).trim();
    const check = validateQaComplianceRecord({
      recordType: mode,
      docNo: autoNo,
      title: resolvedTitle,
      gaugeCode,
      nablCertNo,
      lastDate,
      dueDate,
      agencyName,
      releaseNoteNo,
      drawingRev,
      effectiveDate,
      status,
      existingRecords: qaComplianceRecords,
      editingId: editing?.id,
    });
    if (!check.valid) {
      setErr(check.errors[0]);
      return;
    }
    setSaving(true);
    try {
      await saveRecord(
        FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS,
        editing?.id || null,
        {
          recordType: mode,
          docNo: autoNo,
          title: resolvedTitle,
          category: category.trim(),
          gaugeCode: gaugeCode.trim(),
          nablCertNo: nablCertNo.trim(),
          agencyName: agencyName.trim(),
          lastDate: lastDate.trim() || todayDisplayDate(),
          dueDate: dueDate.trim(),
          prcNo: prcNo.trim(),
          soNo: soNo.trim(),
          customerName: customerName.trim(),
          valveSerialNo: valveSerialNo.trim(),
          qapStage: qapStage.trim(),
          releaseNoteNo: releaseNoteNo.trim(),
          drawingRev: drawingRev.trim() || 'R0',
          docCategory: docCategory.trim(),
          effectiveDate: effectiveDate.trim(),
          ownerName: ownerName.trim(),
          photoProofDataUrl,
          status,
          remark:
            mode === 'TPI_INSPECTION'
              ? mergeTpiWitnessMeta(remark.trim(), tpiMeta)
              : remark.trim(),
        },
        mode === 'CALIBRATION' ? 'NABL Calibration' : mode === 'TPI_INSPECTION' ? 'TPI Witness' : 'Controlled Doc',
        autoNo
      );
      setModalOpen(false);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Save failed');
    } finally {
      setSaving(false);
    }
  };

  const handleMarkTpiReleased = async (rec: QaComplianceRecord) => {
    if (!rbac.canModifyQuality) {
      notify('Permission denied: Quality & NDT Modify permission required.', 'error');
      return;
    }
    if (!String(rec.releaseNoteNo || '').trim()) {
      openModal({ ...rec, status: 'RELEASED' });
      setErr('Enter Release Note / IRN No. before marking TPI Witness as RELEASED.');
      return;
    }
    await saveRecord(
      FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS,
      rec.id,
      { ...rec, status: 'RELEASED' } as unknown as Record<string, unknown>,
      'TPI Release',
      rec.docNo
    );
  };

  const headerTitle =
    mode === 'CALIBRATION'
      ? 'NABL Gauge & Instrument Calibration Register'
      : mode === 'TPI_INSPECTION'
        ? 'Third-Party Inspection (TPI) & QAP Witness Log'
        : 'Controlled Engineering Document Vault (Drawings / WPS / QAP / SOP)';

  const filterChips =
    mode === 'CALIBRATION'
      ? ['ALL', 'VALID', 'DUE_SOON', 'OVERDUE']
      : mode === 'TPI_INSPECTION'
        ? ['ALL', 'SCHEDULED', 'WITNESSED', 'RELEASED', 'HOLD']
        : ['ALL', 'ACTIVE', 'OBSOLETE'];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-extrabold text-[var(--gvpl-text)]">{headerTitle}</h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            {mode === 'CALIBRATION'
              ? 'Linked automatically to 1-Click Quality Dossier NABL traceability table with expiry countdown alerts.'
              : mode === 'TPI_INSPECTION'
                ? 'IBR / EIL / TUV / BV / Lloyds QAP witness & release notes included automatically in Valve Serial Dossiers.'
                : 'Revision-controlled GA Drawings, WPS/PQR weld procedures, QAPs, and ISO 9001:2015 SOPs.'}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search doc no, agency, PRC, gauge..."
            className="px-3 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs w-64"
          />
          <button
            type="button"
            onClick={() =>
              exportToCsv(
                `GVPL_${mode}.csv`,
                ['Doc No', 'Title', 'Gauge/Agency/Category', 'Cert/Release/Rev', 'PRC/SO', 'Last/Effective Date', 'Due Date', 'Status'],
                filtered.map((r) => [
                  r.docNo,
                  r.title,
                  r.gaugeCode || r.agencyName || r.docCategory,
                  r.nablCertNo || r.releaseNoteNo || r.drawingRev,
                  `${r.prcNo} ${r.soNo}`.trim(),
                  r.lastDate || r.effectiveDate,
                  r.dueDate,
                  mode === 'CALIBRATION' ? computeCalBadge(r) : r.status,
                ])
              )
            }
            className="px-3 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs font-semibold"
          >
            Export CSV
          </button>
          {rbac.canWriteQuality && (
            <button
              type="button"
              onClick={() => openModal()}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white"
            >
              <Plus className="w-3.5 h-3.5" />
              {mode === 'CALIBRATION' ? 'Add Calibration' : mode === 'TPI_INSPECTION' ? 'Schedule TPI' : 'Add Document'}
            </button>
          )}
        </div>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        {mode === 'CALIBRATION' ? (
          <>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><Award className="w-3.5 h-3.5 text-sky-600" /> Total NABL Gauges</div>
              <div className="text-xl font-extrabold font-mono">{modeRecords.length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Valid Certificates</div>
              <div className="text-xl font-extrabold font-mono text-emerald-600">{modeRecords.filter((r) => computeCalBadge(r) === 'VALID').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Due Within 30 Days</div>
              <div className="text-xl font-extrabold font-mono text-amber-600">{modeRecords.filter((r) => computeCalBadge(r) === 'DUE_SOON').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Overdue</div>
              <div className="text-xl font-extrabold font-mono text-rose-600">{modeRecords.filter((r) => computeCalBadge(r) === 'OVERDUE').length}</div>
            </div>
          </>
        ) : mode === 'TPI_INSPECTION' ? (
          <>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><ShieldCheck className="w-3.5 h-3.5 text-sky-600" /> Total TPI Calls</div>
              <div className="text-xl font-extrabold font-mono">{modeRecords.length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">IRN Released</div>
              <div className="text-xl font-extrabold font-mono text-emerald-600">{modeRecords.filter((r) => r.status === 'RELEASED').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Witnessed / Scheduled</div>
              <div className="text-xl font-extrabold font-mono text-amber-600">{modeRecords.filter((r) => r.status === 'SCHEDULED' || r.status === 'WITNESSED').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">On Hold</div>
              <div className="text-xl font-extrabold font-mono text-rose-600">{modeRecords.filter((r) => r.status === 'HOLD').length}</div>
            </div>
          </>
        ) : (
          <>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)] flex items-center gap-1"><FileCheck2 className="w-3.5 h-3.5 text-sky-600" /> Total Controlled Docs</div>
              <div className="text-xl font-extrabold font-mono">{modeRecords.length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Active Revisions</div>
              <div className="text-xl font-extrabold font-mono text-emerald-600">{modeRecords.filter((r) => r.status === 'ACTIVE').length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">GA Drawings &amp; WPS</div>
              <div className="text-xl font-extrabold font-mono text-sky-600">{modeRecords.filter((r) => ['GA_DRAWING', 'WPS_PQR'].includes(r.docCategory)).length}</div>
            </div>
            <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[11px] text-[var(--gvpl-text-sec)]">Obsolete / Superseded</div>
              <div className="text-xl font-extrabold font-mono text-[var(--gvpl-text-sec)]">{modeRecords.filter((r) => r.status === 'OBSOLETE').length}</div>
            </div>
          </>
        )}
      </div>

      {/* Filter Pills */}
      <div className="flex flex-wrap gap-1.5">
        {filterChips.map((st) => (
          <button
            key={st}
            type="button"
            onClick={() => setStatusFilter(st)}
            className={`px-3 py-1 rounded-full text-xs font-semibold border ${
              statusFilter === st
                ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
            }`}
          >
            {st.replace('_', ' ')}
          </button>
        ))}
      </div>

      {/* Data Table */}
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-x-auto">
        <table className="w-full text-xs">
          <thead>
            <tr className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-left text-[11px] text-[var(--gvpl-text-sec)]">
              <th className="px-3 py-2.5">Doc No</th>
              <th className="px-3 py-2.5">Title / Description</th>
              <th className="px-3 py-2.5">{mode === 'CALIBRATION' ? 'Gauge & Lab' : mode === 'TPI_INSPECTION' ? 'Agency & Customer' : 'Category & Rev'}</th>
              <th className="px-3 py-2.5">{mode === 'CALIBRATION' ? 'NABL Cert / Validity' : mode === 'TPI_INSPECTION' ? 'PRC / SO / QAP Stage' : 'Effective & Owner'}</th>
              <th className="px-3 py-2.5">Status</th>
              <th className="px-3 py-2.5 text-right">Actions</th>
            </tr>
          </thead>
          <tbody>
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={6} className="px-4 py-10 text-center text-[var(--gvpl-text-sec)]">
                  No records match this filter.
                </td>
              </tr>
            ) : (
              filtered.map((rec) => {
                const effStatus = mode === 'CALIBRATION' ? computeCalBadge(rec) : rec.status;
                const daysLeft = mode === 'CALIBRATION' ? daysUntilDate(rec.dueDate) : null;
                return (
                  <tr key={rec.id} className="border-b border-[var(--gvpl-border)]/60 hover:bg-[var(--gvpl-bg)]/50">
                    <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-accent)]">{rec.docNo}</td>
                    <td className="px-3 py-2">
                      <div className="font-semibold text-[var(--gvpl-text)]">{rec.title || rec.gaugeCode}</div>
                      {(() => {
                        const displayRem = mode === 'TPI_INSPECTION' ? stripTpiWitnessMeta(rec.remark) : rec.remark;
                        return displayRem ? (
                          <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate max-w-xs">{displayRem}</div>
                        ) : null;
                      })()}
                    </td>
                    <td className="px-3 py-2 text-[var(--gvpl-text-sec)]">
                      {mode === 'CALIBRATION'
                        ? `${rec.gaugeCode || '-'} (${rec.category || '-'}) • ${rec.agencyName || '-'}`
                        : mode === 'TPI_INSPECTION'
                          ? `${rec.agencyName || '-'} • ${rec.customerName || '-'}`
                          : `${rec.docCategory || '-'} • Rev ${rec.drawingRev || 'R0'}`}
                    </td>
                    <td className="px-3 py-2 font-mono text-[var(--gvpl-text-sec)]">
                      {mode === 'CALIBRATION' ? (
                        <div>
                          <div>Cert: {rec.nablCertNo || '-'}</div>
                          <div>
                            Due: {rec.dueDate || '-'}{' '}
                            {daysLeft !== null && (
                              <span className={daysLeft < 0 ? 'text-rose-600 font-bold' : daysLeft <= 30 ? 'text-amber-600 font-bold' : 'text-emerald-600'}>
                                ({daysLeft < 0 ? `${-daysLeft}d overdue` : `${daysLeft}d left`})
                              </span>
                            )}
                          </div>
                        </div>
                      ) : mode === 'TPI_INSPECTION' ? (
                        <div>
                          <div>{rec.prcNo || '-'} / {rec.soNo || '-'} {rec.valveSerialNo ? `• ${rec.valveSerialNo}` : ''}</div>
                          <div>Stage: {rec.qapStage || '-'} {rec.releaseNoteNo ? `• IRN ${rec.releaseNoteNo}` : ''}</div>
                        </div>
                      ) : (
                        <div>
                          <div>Eff: {rec.effectiveDate || '-'} • Owner: {rec.ownerName || '-'}</div>
                          {rec.prcNo && <div>PRC: {rec.prcNo}</div>}
                        </div>
                      )}
                    </td>
                    <td className="px-3 py-2">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <StatusBadge label={effStatus.replace('_', ' ')} />
                        <DriveRowAttachmentChip value={rec.photoProofDataUrl} />
                      </div>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <AdaptiveRowActions
                        align="right"
                        actions={[
                          {
                            id: 'call-letter',
                            label: 'Print Inspection Call Letter',
                            shortLabel: 'Call Letter',
                            icon: <Printer className="w-3 h-3" />,
                            inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent-soft)]',
                            hidden: mode !== 'TPI_INSPECTION',
                            onClick: () => printInspectionCallLetterWeb(companyInfo, rec),
                          },
                          {
                            id: 'tpi-release',
                            label: 'Mark TPI Released',
                            shortLabel: 'Release',
                            icon: <CheckCircle2 className="w-3 h-3" />,
                            tone: 'success',
                            inlineClassName: 'inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white',
                            hidden: !(rbac.canModifyQuality && mode === 'TPI_INSPECTION' && rec.status !== 'RELEASED'),
                            onClick: () => void handleMarkTpiReleased(rec),
                          },
                          {
                            id: 'edit-qa',
                            label: 'Edit Record',
                            icon: <Edit2 className="w-3.5 h-3.5" />,
                            iconOnlyInline: true,
                            inlineClassName: 'p-1.5 rounded bg-[var(--gvpl-header)] text-[var(--gvpl-text)]',
                            hidden: !rbac.canModifyQuality,
                            onClick: () => openModal(rec),
                          },
                          {
                            id: 'del-qa',
                            label: 'Delete Record',
                            icon: <Trash2 className="w-3.5 h-3.5" />,
                            group: 'delete',
                            iconOnlyInline: true,
                            inlineClassName: 'p-1.5 rounded bg-rose-500/15 text-rose-600',
                            hidden: !canDelete,
                            onClick: () =>
                              void deleteRecord(FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS, rec.id, 'QA Compliance', rec.docNo),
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

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={
          mode === 'CALIBRATION'
            ? editing ? `Edit ${editing.docNo}` : 'Add NABL Calibration Certificate'
            : mode === 'TPI_INSPECTION'
              ? editing ? `Edit ${editing.docNo}` : 'Schedule Third-Party Inspection (TPI)'
              : editing ? `Edit ${editing.docNo}` : 'Add Controlled Document'
        }
        maxWidthClass={mode === 'TPI_INSPECTION' ? 'max-w-2xl' : 'max-w-xl'}
      >
        <div className="space-y-3 text-xs">
          {err && <InlineFormError message={err} />}
          <div className="grid grid-cols-3 gap-2">
            <Field label="Doc / Ref No" value={docNo} onChange={setDocNo} placeholder="Auto if blank" />
            <div className="col-span-2">
              <Field
                label={mode === 'CALIBRATION' ? 'Instrument / Gauge Name *' : mode === 'TPI_INSPECTION' ? 'Valve / Lot Title *' : 'Document Title *'}
                value={title}
                onChange={setTitle}
              />
            </div>
          </div>

          {mode === 'CALIBRATION' && (
            <>
              <div className="grid grid-cols-2 gap-2">
                <Field label="Gauge Code *" value={gaugeCode} onChange={setGaugeCode} placeholder="e.g. PG-014" />
                <Field label="Instrument Category" value={category} onChange={setCategory} />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <Field label="NABL Certificate No" value={nablCertNo} onChange={setNablCertNo} />
                <Field label="Calibration Agency / Lab" value={agencyName} onChange={setAgencyName} />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <Field label="Last Cal Date" value={lastDate} onChange={setLastDate} placeholder="dd-MM-yyyy" />
                <Field label="Next Due Date *" value={dueDate} onChange={setDueDate} placeholder="dd-MM-yyyy" />
                <SelectField
                  label="Status"
                  value={status}
                  options={['VALID', 'DUE_SOON', 'OVERDUE']}
                  onChange={(v) => setStatus(v as QaComplianceRecord['status'])}
                />
              </div>
            </>
          )}

          {mode === 'TPI_INSPECTION' && (
            <>
              <div className="grid grid-cols-2 gap-2">
                <Field label="TPI Agency (IBR/EIL/TUV/BV)" value={agencyName} onChange={setAgencyName} />
                <SearchableSelect
                  label="Customer"
                  value={customerName}
                  onChange={setCustomerName}
                  options={parties.filter((p) => p.partyType !== 'SUPPLIER').map((p) => ({ value: p.companyName, label: p.companyName, sublabel: p.city }))}
                  placeholder="Select Customer..."
                  allowCustom
                />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <SearchableSelect
                  label="PRC No"
                  value={prcNo}
                  onChange={setPrcNo}
                  options={prcOrders.map((p) => ({ value: p.prcNo, label: p.prcNo, sublabel: p.productName }))}
                  placeholder="PRC..."
                  allowCustom
                />
                <SearchableSelect
                  label="Sales Order No"
                  value={soNo}
                  onChange={setSoNo}
                  options={salesDocs.filter((s) => s.docType === 'SALES_ORDER').map((s) => ({ value: s.docNo, label: s.docNo, sublabel: s.customerName }))}
                  placeholder="SO..."
                  allowCustom
                />
                <SearchableSelect
                  label="Valve Serial No"
                  value={valveSerialNo}
                  onChange={setValveSerialNo}
                  options={valveSerials.map((s) => ({ value: s.serialNo, label: s.serialNo, sublabel: s.prcNo }))}
                  placeholder="Serial..."
                  allowCustom
                />
              </div>
              <div className="grid grid-cols-3 gap-2">
                <Field label="QAP Witness Stage" value={qapStage} onChange={setQapStage} />
                <Field label="Release Note / IRN No" value={releaseNoteNo} onChange={setReleaseNoteNo} />
                <SelectField
                  label="Status"
                  value={status}
                  options={['SCHEDULED', 'WITNESSED', 'RELEASED', 'HOLD']}
                  onChange={(v) => setStatus(v as QaComplianceRecord['status'])}
                />
              </div>
              <TpiWitnessHoldPointsPanel meta={tpiMeta} onChange={setTpiMeta} />
            </>
          )}

          {mode === 'DOC_VAULT' && (
            <>
              <div className="grid grid-cols-3 gap-2">
                <SelectField
                  label="Document Category"
                  value={docCategory}
                  options={['GA_DRAWING', 'WPS_PQR', 'QAP_PLAN', 'ISO_SOP']}
                  onChange={setDocCategory}
                />
                <Field label="Revision" value={drawingRev} onChange={setDrawingRev} />
                <SelectField
                  label="Status"
                  value={status}
                  options={['ACTIVE', 'OBSOLETE']}
                  onChange={(v) => setStatus(v as QaComplianceRecord['status'])}
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <Field label="Effective Date" value={effectiveDate} onChange={setEffectiveDate} />
                <Field label="Document Owner / Approver" value={ownerName} onChange={setOwnerName} />
              </div>
            </>
          )}

          <Field label="Remarks" value={remark} onChange={setRemark} />

          <DriveAttachmentControl
            value={photoProofDataUrl}
            onChange={setPhotoProofDataUrl}
            categoryPrefix={mode}
            refNo={docNo}
            label="Attach Certificate / GA Drawing / TPI PDF (5 TB Google Drive)"
          />

          <div className="flex justify-end gap-2 pt-2 border-t border-[var(--gvpl-border)]">
            <button type="button" onClick={() => setModalOpen(false)} className="px-3.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] font-semibold">
              Cancel
            </button>
            <SaveActionButton saving={saving} onClick={() => void handleSave()} label="Save Record" />
          </div>
        </div>
      </Modal>
    </div>
  );
};
