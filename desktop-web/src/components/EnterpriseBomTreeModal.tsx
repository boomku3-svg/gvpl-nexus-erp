import React, { useMemo, useState } from 'react';
import { AlertTriangle, GitBranch, Layers, Package, Wrench } from 'lucide-react';
import { Modal } from './UiPrimitives';
import type { BomDefinitionRecord, ItemRecord } from '../types/erp';
import { evaluateMultiLevelBomRollup } from '../lib/bomRollupEngine';

const fmt2 = (n: number) =>
  Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const fmt3 = (n: number) =>
  Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 3, maximumFractionDigits: 3 });

export const EnterpriseBomTreeModal: React.FC<{
  open: boolean;
  onClose: () => void;
  rootItemName: string;
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
}> = ({ open, onClose, rootItemName, items, bomDefinitions }) => {
  const [tab, setTab] = useState<'ITEM_TREE' | 'FLATTENED_RM' | 'PROCESS_ROUTING'>('ITEM_TREE');
  const [rootQtyText, setRootQtyText] = useState('1');
  const parsedRootQty = Number(rootQtyText);
  const rootQty = Number.isFinite(parsedRootQty) && parsedRootQty > 0 ? parsedRootQty : 1;

  const report = useMemo(
    () =>
      open && rootItemName
        ? evaluateMultiLevelBomRollup({
            rootItemName,
            rootQty,
            items,
            bomDefinitions,
          })
        : null,
    [open, rootItemName, rootQty, items, bomDefinitions]
  );

  const flatNodes = report?.flatNodes || [];
  const flattenedMaterials = report?.flattenedMaterials || [];
  const routingGroups = report?.routingGroups || [];
  const nonCriticalWarnings = (report?.warnings || []).filter(
    (w) => w.code !== 'BOM_CYCLE' && w.code !== 'DEPTH_CAP_REACHED'
  );

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={`Multi-Level BOM Tree & Rollup — ${rootItemName || 'Valve'}`}
      maxWidthClass="max-w-5xl"
      footer={
        <button
          type="button"
          onClick={onClose}
          className="px-4 py-2 rounded border border-[var(--gvpl-border)] text-xs font-semibold"
        >
          Close
        </button>
      }
    >
      <div className="space-y-3 text-xs">
        <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => setTab('ITEM_TREE')}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded font-semibold ${
                tab === 'ITEM_TREE'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              <GitBranch className="w-3.5 h-3.5" /> Item Tree ({flatNodes.length})
            </button>
            <button
              type="button"
              onClick={() => setTab('FLATTENED_RM')}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded font-semibold ${
                tab === 'FLATTENED_RM'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              <Package className="w-3.5 h-3.5" /> Flattened RM ({flattenedMaterials.length})
            </button>
            <button
              type="button"
              onClick={() => setTab('PROCESS_ROUTING')}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded font-semibold ${
                tab === 'PROCESS_ROUTING'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              <Wrench className="w-3.5 h-3.5" /> Routing ({routingGroups.reduce((s, g) => s + g.steps.length, 0)})
            </button>
          </div>
          <label className="flex items-center gap-1.5 font-semibold">
            Parent Qty:
            <input
              type="number"
              min={1}
              step="any"
              value={rootQtyText}
              onChange={(e) => setRootQtyText(e.target.value)}
              className="w-20 px-2 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono tabular-nums text-right"
            />
          </label>
        </div>

        {report && (
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[10px] uppercase tracking-wide text-[var(--gvpl-text-meta)] font-semibold">Material Cost</div>
              <div className="text-sm font-bold font-mono tabular-nums text-[var(--gvpl-text)] mt-0.5">
                INR {fmt2(report.materialCost)}
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)] font-mono tabular-nums">
                {flattenedMaterials.length} leaf SKU(s)
              </div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[10px] uppercase tracking-wide text-[var(--gvpl-text-meta)] font-semibold">Process / Routing</div>
              <div className="text-sm font-bold font-mono tabular-nums text-[var(--gvpl-text)] mt-0.5">
                INR {fmt2(report.totalProcessCost)}
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)] font-mono tabular-nums">
                In {fmt2(report.insideProcessCost)} | Sub {fmt2(report.subcontractProcessCost)}
              </div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[10px] uppercase tracking-wide text-[var(--gvpl-text-meta)] font-semibold">Total Rolled-Up Cost</div>
              <div className="text-sm font-bold font-mono tabular-nums text-emerald-700 dark:text-emerald-300 mt-0.5">
                INR {fmt2(report.totalCost)}
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)] font-mono tabular-nums">
                Unit: INR {fmt2(report.unitCost)}
              </div>
            </div>
            <div className="p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <div className="text-[10px] uppercase tracking-wide text-[var(--gvpl-text-meta)] font-semibold">Net / Gross Weight</div>
              <div className="text-sm font-bold font-mono tabular-nums text-[var(--gvpl-text)] mt-0.5">
                {fmt3(report.netWeightKg)} kg
              </div>
              <div className="text-[10px] text-[var(--gvpl-text-sec)] font-mono tabular-nums">
                Gross (w/ scrap): {fmt3(report.grossWeightKg)} kg
              </div>
            </div>
          </div>
        )}

        {report?.hasCycle && (
          <div className="flex items-start gap-2 px-3 py-2 rounded border border-rose-400/60 bg-rose-50 dark:bg-rose-950/30 text-rose-700 dark:text-rose-200 font-semibold">
            <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
            <div className="space-y-0.5">
              <div>Circular BOM dependency detected. Break the sub-assembly cycle before releasing MRP:</div>
              {report.cyclePaths.map((cp, idx) => (
                <div key={idx} className="font-mono text-[11px]">
                  {cp.join(' -> ')}
                </div>
              ))}
            </div>
          </div>
        )}

        {report?.isDepthTruncated && (
          <div className="flex items-center gap-2 px-3 py-2 rounded border border-amber-400/60 bg-amber-50 dark:bg-amber-950/30 text-amber-800 dark:text-amber-200 font-semibold">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>
              Maximum BOM depth ({report.maxDepth}) reached. Truncated branches fall back to Item Master unit cost and weight.
            </span>
          </div>
        )}

        {nonCriticalWarnings.length > 0 && (
          <div className="px-3 py-1.5 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[11px] text-[var(--gvpl-text-sec)]">
            {nonCriticalWarnings.length} engineering advisory note(s): {nonCriticalWarnings.slice(0, 3).map((w) => w.message).join(' | ')}
            {nonCriticalWarnings.length > 3 ? ` (+${nonCriticalWarnings.length - 3} more)` : ''}
          </div>
        )}

        {tab === 'ITEM_TREE' ? (
          <div className="rounded-lg border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] overflow-hidden">
            {flatNodes.map((n) => (
              <div
                key={n.nodeId}
                style={{ paddingLeft: `${12 + n.level * 22}px` }}
                className={`pr-3 py-2 flex flex-wrap items-center justify-between gap-2 ${
                  n.isCycle
                    ? 'bg-rose-50 dark:bg-rose-950/20'
                    : n.isDepthTruncated
                    ? 'bg-amber-50/70 dark:bg-amber-950/20'
                    : n.level === 0
                    ? 'bg-sky-50/70 dark:bg-sky-950/20'
                    : 'bg-[var(--gvpl-card)]'
                }`}
              >
                <div className="flex items-center gap-2 min-w-0">
                  <span className="px-1.5 py-0.5 rounded bg-slate-200 dark:bg-slate-800 font-mono text-[10px] font-bold tabular-nums">
                    L{n.level}
                  </span>
                  <div>
                    <div className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5 flex-wrap">
                      <span>{n.itemName}</span>
                      {n.childBomNo && (
                        <span className="px-1.5 py-0.5 rounded bg-violet-500/15 text-violet-700 dark:text-violet-300 font-mono text-[10px]">
                          {n.childBomNo}
                        </span>
                      )}
                      {n.scrapAllowancePct > 0 && (
                        <span className="px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-700 dark:text-amber-300 font-mono text-[10px] tabular-nums">
                          +{n.scrapAllowancePct}% Scrap
                        </span>
                      )}
                      {n.isCycle && (
                        <span className="px-1.5 py-0.5 rounded bg-rose-600 text-white text-[10px] font-bold">CYCLE</span>
                      )}
                      {n.isDepthTruncated && (
                        <span className="px-1.5 py-0.5 rounded bg-amber-600 text-white text-[10px] font-bold">DEPTH CAP</span>
                      )}
                    </div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] font-mono tabular-nums">
                      Code: {n.partCode} | Stage: {n.stageUsed} | LT: {n.leadTimeDays}d | Wt: {fmt3(n.rolledUpNetWeightKg)} kg net ({fmt3(n.rolledUpGrossWeightKg)} kg gross)
                    </div>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span
                    className={`px-2 py-0.5 rounded text-[10px] font-bold ${
                      n.executionType === 'PURCHASE'
                        ? 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
                        : n.executionType === 'SUBCONTRACT'
                        ? 'bg-purple-500/15 text-purple-700 dark:text-purple-300'
                        : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                    }`}
                  >
                    {n.executionType}
                  </span>
                  <div className="text-right font-mono tabular-nums">
                    <div className="font-bold">
                      {n.cumulativeEffectiveQty} {n.uom}
                      {n.cumulativeNetQty !== n.cumulativeEffectiveQty ? (
                        <span className="text-[10px] font-normal text-[var(--gvpl-text-meta)]"> (net {n.cumulativeNetQty})</span>
                      ) : null}
                    </div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                      INR {fmt2(n.rolledUpTotalCost)} ({n.qtyPerParent}/parent)
                    </div>
                  </div>
                </div>
              </div>
            ))}
          </div>
        ) : tab === 'FLATTENED_RM' ? (
          <div className="rounded-lg border border-[var(--gvpl-border)] divide-y divide-[var(--gvpl-border)] overflow-hidden">
            {flattenedMaterials.length === 0 ? (
              <div className="p-6 text-center text-[var(--gvpl-text-meta)]">
                No non-cyclic leaf materials rolled up.
              </div>
            ) : (
              flattenedMaterials.map((row) => (
                <div
                  key={`${row.itemName}_${row.partCode}_${row.uom}`}
                  className="px-3 py-2 flex flex-wrap items-center justify-between gap-2 bg-[var(--gvpl-card)]"
                >
                  <div>
                    <div className="font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
                      <span>{row.itemName}</span>
                      {row.occurrenceCount > 1 && (
                        <span className="px-1.5 py-0.5 rounded bg-sky-500/15 text-sky-700 dark:text-sky-300 font-mono text-[10px]">
                          x{row.occurrenceCount} branches
                        </span>
                      )}
                    </div>
                    <div className="text-[11px] font-mono tabular-nums text-[var(--gvpl-text-sec)]">
                      Code: {row.partCode} | Rate: INR {fmt2(row.unitCost)} | Unit Wt: {fmt3(row.unitWeightKg)} kg
                    </div>
                  </div>
                  <div className="text-right font-mono tabular-nums">
                    <div className="font-bold">
                      {row.totalEffectiveQty} {row.uom}
                      {row.totalNetQty !== row.totalEffectiveQty ? (
                        <span className="text-[10px] font-normal text-[var(--gvpl-text-meta)]"> (net {row.totalNetQty})</span>
                      ) : null}
                    </div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                      INR {fmt2(row.totalMaterialCost)} | {fmt3(row.totalGrossWeightKg)} kg
                    </div>
                  </div>
                </div>
              ))
            )}
          </div>
        ) : (
          <div className="space-y-3">
            {routingGroups.length === 0 ? (
              <div className="p-6 text-center text-[var(--gvpl-text-meta)] border border-dashed border-[var(--gvpl-border)] rounded-lg">
                No process routing steps configured on this BOM hierarchy yet. Edit the BOM to add Inside / Subcontract routing operations.
              </div>
            ) : (
              routingGroups.map((grp, gIdx) => (
                <div key={`${grp.bomNo}_${gIdx}`} className="rounded-lg border border-[var(--gvpl-border)] overflow-hidden">
                  <div className="px-3 py-2 bg-[var(--gvpl-bg)] border-b border-[var(--gvpl-border)] flex flex-wrap items-center justify-between gap-2">
                    <span className="font-bold flex items-center gap-1.5">
                      <Layers className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
                      L{grp.level} — {grp.itemName} ({grp.bomNo})
                    </span>
                    <span className="text-[11px] font-mono tabular-nums text-[var(--gvpl-text-sec)]">
                      Qty {grp.cumulativeEffectiveQty} | {grp.steps.length} Ops | INR {fmt2(grp.totalProcessCost)}
                    </span>
                  </div>
                  <div className="divide-y divide-[var(--gvpl-border)]">
                    {grp.steps.map((st, idx) => (
                      <div key={`${st.processNo}_${idx}`} className="px-3 py-2 flex flex-wrap items-center justify-between gap-2">
                        <div>
                          <span className="font-mono font-bold mr-2">{st.processNo}</span>
                          <span className="font-semibold">{st.processName}</span>
                          <span className="text-[var(--gvpl-text-meta)] ml-2">({st.workCenter})</span>
                        </div>
                        <div className="flex items-center gap-2">
                          <span
                            className={`px-2 py-0.5 rounded text-[10px] font-bold ${
                              st.executionType === 'SUBCONTRACT'
                                ? 'bg-purple-500/15 text-purple-700 dark:text-purple-300'
                                : 'bg-sky-500/15 text-sky-700 dark:text-sky-300'
                            }`}
                          >
                            {st.executionType}
                          </span>
                          {st.requiresQcInspection && (
                            <span className="px-2 py-0.5 rounded bg-amber-500/15 text-amber-700 dark:text-amber-300 text-[10px] font-bold">
                              QC GATE
                            </span>
                          )}
                          <span className="font-mono tabular-nums text-[11px]">
                            {st.leadTimeDays}d | INR {fmt2(st.processCost)}/unit
                          </span>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              ))
            )}
          </div>
        )}
      </div>
    </Modal>
  );
};
