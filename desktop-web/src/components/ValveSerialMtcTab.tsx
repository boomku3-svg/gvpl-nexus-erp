import React, { useMemo, useState } from 'react';
import {
  CheckCircle2,
  Edit2,
  Mail,
  MessageCircle,
  Plus,
  Printer,
  QrCode,
  Trash2,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { StatusBadge, InlineFormError } from './UiPrimitives';
import { ThermalLabelModal } from './ThermalLabelModal';
import {
  buildSequentialSerialsForPrc,
  materialGradeMtcPreset,
  openEmailShare,
  openWhatsAppShare,
} from '../lib/enterpriseEngines';
import { buildCompleteQualityDossierHtml, openPrintHtmlWindow } from '../lib/phase4Engines';
import { printEn10204MtcWeb, type ThermalLabelPayload } from '../lib/thermalLabelsAndMtcPrint';
import { printSsNameplateWeb } from '../lib/valveLifecyclePrint';
import { SerialAssemblyMetaPanel } from './ValveLifecyclePanels';
import {
  mergeSerialAssemblyMeta,
  parseSerialAssemblyMeta,
  stripSerialAssemblyMeta,
} from '../lib/valveLifecycleEngine';
import { buildQualityRbacCapabilities, validateValveSerialRecord } from '../lib/qualityValidation';
import { inferSf7FromSerial } from '../lib/enterpriseUpgradeEngine';
import { printApi598AndHeatCorrelation, printSf7JobCardDossier } from '../lib/enterprisePrintDossiers';
import { Sf7BatchHeatmapModal } from './EnterpriseSubcontractAndSf7';
import { FIRESTORE_COLLECTIONS, type PrcRecord, type ValveSerialRecord } from '../types/erp';

const MTC_GRADES = [
  'ASTM A105',
  'ASTM A182 F316',
  'ASTM A182 F304',
  'ASTM A182 F11',
  'ASTM A182 F22',
  'ASTM A182 F51 Duplex',
  'ASTM A216 WCB',
  'ASTM A351 CF8M',
  'ASTM A351 CF8',
];

export const ValveSerialMtcTab: React.FC = () => {
  const {
    valveSerials,
    allValveSerials,
    prcOrders,
    parties,
    qcRecords,
    qaComplianceRecords,
    dispatchRecords,
    companyInfo,
    financialYear,
    currentMember,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    isAdmin,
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

  const [search, setSearch] = useState('');
  const [prcFilter, setPrcFilter] = useState('ALL');
  const [genOpen, setGenOpen] = useState(false);
  const [editing, setEditing] = useState<ValveSerialRecord | null>(null);
  const [editErr, setEditErr] = useState<string | null>(null);
  const [labelPayloads, setLabelPayloads] = useState<ThermalLabelPayload[]>([]);
  const [sf7ModalData, setSf7ModalData] = useState<{ prc: PrcRecord; serials: ValveSerialRecord[] } | null>(null);

  // Generator form state
  const [selectedPrcId, setSelectedPrcId] = useState('');
  const [genCount, setGenCount] = useState(5);
  const [genGrade, setGenGrade] = useState('ASTM A105');
  const [genBodyHeat, setGenBodyHeat] = useState('');
  const [genBonnetHeat, setGenBonnetHeat] = useState('');
  const [genTrimHeat, setGenTrimHeat] = useState('F6A-STD');
  const [generating, setGenerating] = useState(false);

  const prcKeys = useMemo(
    () => ['ALL', ...Array.from(new Set(valveSerials.map((s) => s.prcNo).filter(Boolean))).sort().reverse()],
    [valveSerials]
  );

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return valveSerials.filter((s) => {
      if (prcFilter !== 'ALL' && s.prcNo !== prcFilter) return false;
      if (!q) return true;
      return (
        s.serialNo.toLowerCase().includes(q) ||
        s.prcNo.toLowerCase().includes(q) ||
        s.productName.toLowerCase().includes(q) ||
        s.customerName.toLowerCase().includes(q) ||
        s.bodyHeatNo.toLowerCase().includes(q) ||
        s.mtcNo.toLowerCase().includes(q)
      );
    });
  }, [valveSerials, search, prcFilter]);

  const grouped = useMemo(() => {
    const map = new Map<string, ValveSerialRecord[]>();
    filtered.forEach((s) => {
      const k = s.prcNo || 'UNLINKED';
      const arr = map.get(k) || [];
      arr.push(s);
      map.set(k, arr);
    });
    return Array.from(map.entries());
  }, [filtered]);

  const openGenerator = () => {
    const first = prcOrders[0];
    setSelectedPrcId(first?.id || '');
    setGenCount(Math.min(50, Math.max(1, Math.round(first?.qty || 5))));
    setGenBodyHeat(first?.heatNo || first?.batchNo || '');
    setGenBonnetHeat(first?.heatNo || first?.batchNo || '');
    setGenTrimHeat('F6A-STD');
    setGenGrade('ASTM A105');
    setGenOpen(true);
  };

  const handleGenerate = async () => {
    const prc = prcOrders.find((p) => p.id === selectedPrcId);
    if (!prc) return;
    setGenerating(true);
    try {
      const batch = buildSequentialSerialsForPrc(
        prc,
        allValveSerials,
        genCount,
        financialYear,
        genBodyHeat.trim(),
        genBonnetHeat.trim(),
        genTrimHeat.trim(),
        genGrade.trim(),
        currentMember?.displayName || 'QA Engineer'
      );
      for (const item of batch) {
        await saveRecord(FIRESTORE_COLLECTIONS.VALVE_SERIALS, null, item as unknown as Record<string, unknown>, 'Valve Serial', item.serialNo);
      }
      notify(`Generated ${batch.length} sequential valve serials for ${prc.prcNo}`, 'success');
      setGenOpen(false);
    } finally {
      setGenerating(false);
    }
  };

  const handleQuickPass = async (s: ValveSerialRecord) => {
    await saveRecord(
      FIRESTORE_COLLECTIONS.VALVE_SERIALS,
      s.id,
      { ...s, hydroResult: 'PASS', ndtStatus: 'PASS', finalResult: 'PASS' } as unknown as Record<string, unknown>,
      'Valve Serial',
      s.serialNo
    );
  };

  const passCount = valveSerials.filter((s) => s.finalResult === 'PASS').length;
  const pendingCount = valveSerials.filter((s) => s.finalResult === 'PENDING').length;
  const failCount = valveSerials.filter((s) => s.finalResult === 'FAIL').length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-extrabold text-[var(--gvpl-text)]">Valve Serial Numbers &amp; EN 10204 3.1 MTC</h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Sequential PRC serial generation, Body/Bonnet/Trim heat traceability, API 598 Hydro/NDT logs &amp; printable 3.1 MTC PDF
          </p>
        </div>
        <div className="flex items-center gap-2">
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search Serial, PRC, Heat No, MTC..."
            className="px-3 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-xs text-[var(--gvpl-text)] w-64"
          />
          {rbac.canWriteQuality && (
            <button
              type="button"
              onClick={openGenerator}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
            >
              <Plus className="w-3.5 h-3.5" /> Generate Batch Serials
            </button>
          )}
        </div>
      </div>

      {/* KPI Row */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">Total Serials</div>
          <div className="text-xl font-extrabold font-mono text-[var(--gvpl-text)]">{valveSerials.length}</div>
        </div>
        <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">Final Certified PASS</div>
          <div className="text-xl font-extrabold font-mono text-emerald-600">{passCount}</div>
        </div>
        <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">Pending Hydro/Final</div>
          <div className="text-xl font-extrabold font-mono text-amber-600">{pendingCount}</div>
        </div>
        <div className="p-3 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
          <div className="text-[11px] text-[var(--gvpl-text-sec)]">Failed / Hold</div>
          <div className="text-xl font-extrabold font-mono text-rose-600">{failCount}</div>
        </div>
      </div>

      {/* PRC Filter Pills */}
      {prcKeys.length > 1 && (
        <div className="flex flex-wrap gap-1.5">
          {prcKeys.map((k) => (
            <button
              key={k}
              type="button"
              onClick={() => setPrcFilter(k)}
              className={`px-3 py-1 rounded-full text-xs font-semibold border ${
                prcFilter === k
                  ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                  : 'bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] border-[var(--gvpl-border)]'
              }`}
            >
              {k === 'ALL' ? `All PRCs (${valveSerials.length})` : k}
            </button>
          ))}
        </div>
      )}

      {grouped.length === 0 ? (
        <div className="p-10 rounded-xl border border-dashed border-[var(--gvpl-border)] text-center text-sm text-[var(--gvpl-text-sec)]">
          No Valve Serial Numbers found. Click <b>Generate Batch Serials</b> to create sequential EN 10204 3.1 traceable serial numbers for any PRC batch.
        </div>
      ) : (
        <div className="space-y-4">
          {grouped.map(([prcNo, batch]) => {
            const first = batch[0];
            const linkedPrc = prcOrders.find((p) => p.prcNo === prcNo);
            const custParty = parties.find((p) => p.companyName.toLowerCase() === first.customerName.toLowerCase());
            const passedInBatch = batch.filter((s) => s.finalResult === 'PASS').length;
            return (
              <div key={prcNo} className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] overflow-hidden">
                <div className="px-4 py-3 bg-[var(--gvpl-bg)] border-b border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono font-extrabold text-sm text-[var(--gvpl-accent)]">{first.mtcNo || `MTC-${prcNo}`}</span>
                      <StatusBadge label={`${passedInBatch}/${batch.length} PASS`} />
                      <span className="text-xs font-semibold text-[var(--gvpl-text)]">{first.productName}</span>
                    </div>
                    <div className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
                      PRC: <b>{prcNo}</b> • Customer: <b>{first.customerName || 'SELF'}</b> • Grade: <b>{first.materialGrade}</b> • Heat (B/BN/T): {first.bodyHeatNo}/{first.bonnetHeatNo}/{first.trimHeatNo}
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => printEn10204MtcWeb(companyInfo, batch, linkedPrc)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white"
                    >
                      <Printer className="w-3.5 h-3.5" /> Print 3.1 MTC PDF
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        setLabelPayloads(
                          batch.map((s) => ({
                            title: s.productName,
                            code: s.serialNo,
                            subtitle: `${s.materialGrade} | ${s.customerName || 'GVPL'}`,
                            heatOrBatch: `B:${s.bodyHeatNo} / BN:${s.bonnetHeatNo}`,
                            qtyOrSpec: `Hydro ${s.shellTestBar}/${s.seatTestBar} bar | ${s.finalResult}`,
                            dateText: s.mtcDate,
                            footerNote: 'GVPL EN 10204 3.1 VALVE TAG',
                          }))
                        )
                      }
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      <QrCode className="w-3.5 h-3.5" /> Print Nameplates
                    </button>
                    <button
                      type="button"
                      onClick={() => printSsNameplateWeb(companyInfo, batch)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)]"
                    >
                      <Printer className="w-3.5 h-3.5" /> SS Nameplate
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        openWhatsAppShare(
                          custParty?.mobile,
                          `GHANSHYAM VALVES PVT LTD - EN 10204 3.1 MTC\nMTC No: ${first.mtcNo}\nPRC: ${prcNo} | Product: ${first.productName} (${first.materialGrade})\nSerials: ${batch[0].serialNo} to ${batch[batch.length - 1].serialNo} (${batch.length} NOS)\nBody/Bonnet Heat: ${first.bodyHeatNo}/${first.bonnetHeatNo}\nCertified PASS: ${passedInBatch}/${batch.length}`
                        )
                      }
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold bg-emerald-600 text-white"
                    >
                      <MessageCircle className="w-3.5 h-3.5" /> WhatsApp
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        openEmailShare(
                          custParty?.email,
                          `EN 10204 3.1 MTC ${first.mtcNo} - ${prcNo}`,
                          `Dear ${first.customerName || 'Customer'},\n\nEN 10204 3.1 MTC Summary:\nMTC No: ${first.mtcNo}\nPRC: ${prcNo}\nProduct: ${first.productName} (${first.materialGrade})\nSerials: ${batch.map((b) => b.serialNo).join(', ')}\nBody/Bonnet Heat: ${first.bodyHeatNo} / ${first.bonnetHeatNo}\nHydro Test: ${first.shellTestBar}/${first.seatTestBar} bar\n\nRegards,\nGhanshyam Valves Private Limited`
                        )
                      }
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold bg-sky-600 text-white"
                    >
                      <Mail className="w-3.5 h-3.5" /> Email
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        setSf7ModalData({
                          prc:
                            linkedPrc ||
                            ({
                              id: first.prcNo || 'prc_fallback',
                              prcNo: prcNo,
                              prcDate: first.mtcDate,
                              soNo: first.soNo,
                              soDate: '',
                              customerName: first.customerName,
                              productName: first.productName,
                              valveCategory: first.valveType,
                              mfgRoute: 'REGULAR',
                              prcType: 'REGULAR',
                              batchNo: first.bodyHeatNo,
                              heatNo: first.bodyHeatNo,
                              qty: batch.length,
                              completedQty: passedInBatch,
                              rejectedQty: 0,
                              pendingQcQty: 0,
                              currentStage: 'Assembly',
                              status: 'IN_PROGRESS',
                              targetDate: '',
                              requiredMaterialsJson: '',
                              processRouteJson: '',
                              remark: '',
                            } as PrcRecord),
                          serials: batch,
                        })
                      }
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-amber-600 text-white"
                      title="7-Bit Binary SF-Code Heatmap & Stage Advancement"
                    >
                      SF7 Heatmap / Advance
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        printSf7JobCardDossier(
                          linkedPrc ||
                            ({
                              id: first.prcNo,
                              prcNo,
                              prcDate: first.mtcDate,
                              soNo: first.soNo,
                              customerName: first.customerName,
                              productName: first.productName,
                              valveCategory: first.valveType,
                              qty: batch.length,
                              heatNo: first.bodyHeatNo,
                              batchNo: first.bodyHeatNo,
                            } as PrcRecord),
                          batch,
                          companyInfo
                        )
                      }
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      <Printer className="w-3.5 h-3.5" /> SF7 Card
                    </button>
                    <button
                      type="button"
                      onClick={() => printApi598AndHeatCorrelation(batch, qcRecords, companyInfo, prcNo)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
                    >
                      <Printer className="w-3.5 h-3.5" /> API 598 Chart
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const linkedDispatch = dispatchRecords.find(
                          (d) =>
                            (first.dcNo && d.dispatchNo.toLowerCase() === first.dcNo.toLowerCase()) ||
                            (first.prcNo && d.prcNo.toLowerCase() === first.prcNo.toLowerCase())
                        );
                        openPrintHtmlWindow(
                          buildCompleteQualityDossierHtml(companyInfo, first, linkedPrc, qcRecords, qaComplianceRecords, linkedDispatch)
                        );
                      }}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-bold bg-indigo-600 text-white"
                      title="Print 1-Click Quality Dossier (3.1 MTC + Hydro + TPI + NABL + Dispatch)"
                    >
                      <Printer className="w-3.5 h-3.5" /> Quality Dossier PDF
                    </button>
                  </div>
                </div>

                <div className="overflow-x-auto">
                  <table className="w-full text-xs">
                    <thead>
                      <tr className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-surface-soft)] text-left text-[11px] text-[var(--gvpl-text-sec)]">
                        <th className="px-3 py-2">Valve Serial No</th>
                        <th className="px-3 py-2">SF-Code / WH</th>
                        <th className="px-3 py-2">Body / Bonnet / Trim Heat</th>
                        <th className="px-3 py-2">API 598 Shell / Seat / Air</th>
                        <th className="px-3 py-2">NDT</th>
                        <th className="px-3 py-2">Hydro</th>
                        <th className="px-3 py-2">Final</th>
                        <th className="px-3 py-2 text-right">Actions</th>
                      </tr>
                    </thead>
                    <tbody>
                      {batch.map((s) => {
                        const sf7 = inferSf7FromSerial(s);
                        return (
                        <tr key={s.id} className="border-b border-[var(--gvpl-border)]/60 hover:bg-[var(--gvpl-surface-soft)]/50">
                          <td className="px-3 py-2 font-mono font-bold text-[var(--gvpl-text)]">{s.serialNo}</td>
                          <td className="px-3 py-2">
                            <div className="flex items-center gap-1">
                              <span className="px-1.5 py-0.5 rounded font-mono text-[10px] font-bold bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]">
                                {sf7.sfCode}
                              </span>
                              <StatusBadge label={sf7.warehouse} />
                            </div>
                          </td>
                          <td className="px-3 py-2 font-mono text-[var(--gvpl-text-sec)]">
                            {s.bodyHeatNo || '-'} / {s.bonnetHeatNo || '-'} / {s.trimHeatNo || '-'}
                          </td>
                          <td className="px-3 py-2 font-mono">
                            {s.shellTestBar} / {s.seatTestBar} / {s.airTestBar} bar ({s.holdTimeSec}s)
                          </td>
                          <td className="px-3 py-2"><StatusBadge label={s.ndtStatus} /></td>
                          <td className="px-3 py-2"><StatusBadge label={s.hydroResult} /></td>
                          <td className="px-3 py-2"><StatusBadge label={s.finalResult} /></td>
                          <td className="px-3 py-2 text-right">
                            <div className="inline-flex items-center gap-1">
                              {rbac.canModifyQuality && s.finalResult !== 'PASS' && (
                                <button
                                  type="button"
                                  onClick={() => void handleQuickPass(s)}
                                  className="inline-flex items-center gap-1 px-2 py-1 rounded text-[11px] font-semibold bg-emerald-600 text-white"
                                >
                                  <CheckCircle2 className="w-3 h-3" /> Pass All
                                </button>
                              )}
                              <button
                                type="button"
                                onClick={() => {
                                  const linkedDispatch = dispatchRecords.find(
                                    (d) =>
                                      (s.dcNo && d.dispatchNo.toLowerCase() === s.dcNo.toLowerCase()) ||
                                      (s.prcNo && d.prcNo.toLowerCase() === s.prcNo.toLowerCase())
                                  );
                                  openPrintHtmlWindow(
                                    buildCompleteQualityDossierHtml(companyInfo, s, linkedPrc, qcRecords, qaComplianceRecords, linkedDispatch)
                                  );
                                }}
                                className="p-1.5 rounded bg-indigo-500/15 text-indigo-600"
                                title="Print Quality Dossier PDF"
                              >
                                <Printer className="w-3.5 h-3.5" />
                              </button>
                              {rbac.canModifyQuality && (
                                <button
                                  type="button"
                                  onClick={() => {
                                    setEditErr(null);
                                    setEditing(s);
                                  }}
                                  className="p-1.5 rounded bg-[var(--gvpl-surface-soft)] text-[var(--gvpl-text)]"
                                  title="Edit Serial"
                                >
                                  <Edit2 className="w-3.5 h-3.5" />
                                </button>
                              )}
                              {rbac.canDeleteQuality && (
                                <button
                                  type="button"
                                  onClick={() =>
                                    void deleteRecord(FIRESTORE_COLLECTIONS.VALVE_SERIALS, s.id, 'Valve Serial', s.serialNo)
                                  }
                                  className="p-1.5 rounded bg-rose-500/15 text-rose-600"
                                  title="Delete Serial"
                                >
                                  <Trash2 className="w-3.5 h-3.5" />
                                </button>
                              )}
                            </div>
                          </td>
                        </tr>
                      );
                      })}
                    </tbody>
                  </table>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Generate Batch Serials Modal */}
      {genOpen && (
        <div className="fixed inset-0 z-50 bg-black/55 flex items-center justify-center p-4">
          <div className="w-full max-w-lg rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] flex items-center justify-between">
              <h3 className="text-sm font-bold text-[var(--gvpl-text)]">Auto-Generate Sequential PRC Valve Serials</h3>
              <button type="button" onClick={() => setGenOpen(false)} className="p-1 rounded hover:bg-[var(--gvpl-surface-soft)]">
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-5 space-y-3 text-xs">
              <div>
                <label className="block font-semibold mb-1">PRC Batch</label>
                <select
                  value={selectedPrcId}
                  onChange={(e) => {
                    const id = e.target.value;
                    setSelectedPrcId(id);
                    const p = prcOrders.find((x) => x.id === id);
                    if (p) {
                      setGenCount(Math.min(50, Math.max(1, Math.round(p.qty || 5))));
                      setGenBodyHeat(p.heatNo || p.batchNo || '');
                      setGenBonnetHeat(p.heatNo || p.batchNo || '');
                    }
                  }}
                  className="w-full px-3 py-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                >
                  {prcOrders.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.prcNo} — {p.productName} ({p.qty} NOS)
                    </option>
                  ))}
                </select>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold mb-1">Serial Qty (1–200)</label>
                  <input
                    type="number"
                    min={1}
                    max={200}
                    value={genCount}
                    onChange={(e) => setGenCount(Math.max(1, Math.min(200, Number(e.target.value) || 1)))}
                    className="w-full px-3 py-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Material Grade Preset</label>
                  <select
                    value={genGrade}
                    onChange={(e) => setGenGrade(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
                  >
                    {MTC_GRADES.map((g) => (
                      <option key={g} value={g}>{g}</option>
                    ))}
                  </select>
                </div>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <label className="block font-semibold mb-1">Body Heat No</label>
                  <input value={genBodyHeat} onChange={(e) => setGenBodyHeat(e.target.value)} className="w-full px-2.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Bonnet Heat No</label>
                  <input value={genBonnetHeat} onChange={(e) => setGenBonnetHeat(e.target.value)} className="w-full px-2.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Trim Heat No</label>
                  <input value={genTrimHeat} onChange={(e) => setGenTrimHeat(e.target.value)} className="w-full px-2.5 py-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
              </div>
              <div className="p-3 rounded-lg bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-[11px] text-[var(--gvpl-text-sec)]">
                <div><b>Preset Hydro:</b> Shell {materialGradeMtcPreset(genGrade).shellBar} bar / Seat {materialGradeMtcPreset(genGrade).seatBar} bar</div>
                <div><b>Chemical:</b> {materialGradeMtcPreset(genGrade).chemical}</div>
                <div><b>Mechanical:</b> {materialGradeMtcPreset(genGrade).mechanical}</div>
              </div>
            </div>
            <div className="px-5 py-3 border-t border-[var(--gvpl-border)] flex justify-end gap-2 bg-[var(--gvpl-bg)]">
              <button type="button" onClick={() => setGenOpen(false)} className="px-3.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)]">Cancel</button>
              <button
                type="button"
                disabled={generating || !selectedPrcId}
                onClick={() => void handleGenerate()}
                className="px-4 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white disabled:opacity-50"
              >
                {generating ? 'Generating...' : `Generate ${genCount} Serials`}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Edit Serial Modal */}
      {editing && (
        <div className="fixed inset-0 z-50 bg-black/55 flex items-center justify-center p-4">
          <div className="w-full max-w-2xl max-h-[90vh] flex flex-col rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[var(--gvpl-border)] flex items-center justify-between shrink-0">
              <h3 className="text-sm font-bold font-mono text-[var(--gvpl-text)]">Edit {editing.serialNo}</h3>
              <button type="button" onClick={() => setEditing(null)} className="p-1 rounded hover:bg-[var(--gvpl-surface-soft)]">
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-5 space-y-3 text-xs overflow-y-auto flex-1">
              <InlineFormError message={editErr} />
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <label className="block font-semibold mb-1">Body Heat</label>
                  <input value={editing.bodyHeatNo} onChange={(e) => setEditing({ ...editing, bodyHeatNo: e.target.value })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Bonnet Heat</label>
                  <input value={editing.bonnetHeatNo} onChange={(e) => setEditing({ ...editing, bonnetHeatNo: e.target.value })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Trim Heat</label>
                  <input value={editing.trimHeatNo} onChange={(e) => setEditing({ ...editing, trimHeatNo: e.target.value })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <label className="block font-semibold mb-1">Shell (bar)</label>
                  <input type="number" value={editing.shellTestBar} onChange={(e) => setEditing({ ...editing, shellTestBar: Number(e.target.value) || 0 })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Seat (bar)</label>
                  <input type="number" value={editing.seatTestBar} onChange={(e) => setEditing({ ...editing, seatTestBar: Number(e.target.value) || 0 })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Air (bar)</label>
                  <input type="number" value={editing.airTestBar} onChange={(e) => setEditing({ ...editing, airTestBar: Number(e.target.value) || 0 })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
              </div>
              <div className="grid grid-cols-3 gap-2">
                <div>
                  <label className="block font-semibold mb-1">Hydro Result</label>
                  <select value={editing.hydroResult} onChange={(e) => setEditing({ ...editing, hydroResult: e.target.value as ValveSerialRecord['hydroResult'] })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                    <option value="PENDING">PENDING</option>
                    <option value="PASS">PASS</option>
                    <option value="FAIL">FAIL</option>
                  </select>
                </div>
                <div>
                  <label className="block font-semibold mb-1">NDT Status</label>
                  <select value={editing.ndtStatus} onChange={(e) => setEditing({ ...editing, ndtStatus: e.target.value as ValveSerialRecord['ndtStatus'] })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                    <option value="PENDING">PENDING</option>
                    <option value="PASS">PASS</option>
                    <option value="N/A">N/A</option>
                    <option value="FAIL">FAIL</option>
                  </select>
                </div>
                <div>
                  <label className="block font-semibold mb-1">Final Result</label>
                  <select value={editing.finalResult} onChange={(e) => setEditing({ ...editing, finalResult: e.target.value as ValveSerialRecord['finalResult'] })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
                    <option value="PENDING">PENDING</option>
                    <option value="PASS">PASS</option>
                    <option value="FAIL">FAIL</option>
                  </select>
                </div>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-semibold mb-1">DC No</label>
                  <input value={editing.dcNo} onChange={(e) => setEditing({ ...editing, dcNo: e.target.value })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
                <div>
                  <label className="block font-semibold mb-1">Invoice No</label>
                  <input value={editing.invoiceNo} onChange={(e) => setEditing({ ...editing, invoiceNo: e.target.value })} className="w-full px-2.5 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]" />
                </div>
              </div>
              <SerialAssemblyMetaPanel
                meta={parseSerialAssemblyMeta(editing.remark)}
                onChange={(nextMeta) =>
                  setEditing({
                    ...editing,
                    remark: mergeSerialAssemblyMeta(stripSerialAssemblyMeta(editing.remark), nextMeta),
                  })
                }
              />
            </div>
            <div className="px-5 py-3 border-t border-[var(--gvpl-border)] flex justify-end gap-2 bg-[var(--gvpl-bg)]">
              <button type="button" onClick={() => setEditing(null)} className="px-3.5 py-1.5 rounded-lg text-xs font-semibold border border-[var(--gvpl-border)]">Cancel</button>
              <button
                type="button"
                onClick={async () => {
                  const check = validateValveSerialRecord(editing);
                  if (!check.valid) {
                    setEditErr(check.errors[0]);
                    return;
                  }
                  setEditErr(null);
                  await saveRecord(FIRESTORE_COLLECTIONS.VALVE_SERIALS, editing.id, editing as unknown as Record<string, unknown>, 'Valve Serial', editing.serialNo);
                  setEditing(null);
                }}
                className="px-4 py-1.5 rounded-lg text-xs font-bold bg-[var(--gvpl-accent)] text-white"
              >
                Save Changes
              </button>
            </div>
          </div>
        </div>
      )}

      <ThermalLabelModal
        open={labelPayloads.length > 0}
        labels={labelPayloads}
        defaultSize="100x50"
        onClose={() => setLabelPayloads([])}
      />
      <Sf7BatchHeatmapModal
        open={sf7ModalData !== null}
        prc={sf7ModalData?.prc || null}
        serials={sf7ModalData?.serials || []}
        onClose={() => setSf7ModalData(null)}
      />
    </div>
  );
};
