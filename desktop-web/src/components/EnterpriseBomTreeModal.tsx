import React, { useMemo, useState } from 'react';
import { AlertTriangle, GitBranch, Layers, Wrench } from 'lucide-react';
import { Modal } from './UiPrimitives';
import type { BomDefinitionRecord, ItemRecord } from '../types/erp';
import {
  buildMultiLevelBomTree,
  extractEngineeringBoms,
  extractRoutingStepsFromBom,
  findBomForTarget,
  type BomTreeNode,
  type MultiLevelBomStep,
} from '../lib/mrpAndBomTreeEngine';

const fmt2 = (n: number) => Number(n || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

interface RoutingGroup {
  bomNo: string;
  itemName: string;
  level: number;
  steps: MultiLevelBomStep[];
}

export const EnterpriseBomTreeModal: React.FC<{
  open: boolean;
  onClose: () => void;
  rootItemName: string;
  items: ItemRecord[];
  bomDefinitions: BomDefinitionRecord[];
}> = ({ open, onClose, rootItemName, items, bomDefinitions }) => {
  const [tab, setTab] = useState<'ITEM_TREE' | 'PROCESS_ROUTING'>('ITEM_TREE');
  const [rootQtyText, setRootQtyText] = useState('1');
  const rootQty = Math.max(1, Number(rootQtyText) || 1);

  const tree = useMemo(
    () =>
      open && rootItemName
        ? buildMultiLevelBomTree({
            rootItemName,
            rootQty,
            items,
            bomDefinitions,
          })
        : null,
    [open, rootItemName, rootQty, items, bomDefinitions]
  );

  const { flatNodes, hasCycle, totalEstCost, routingGroups } = useMemo(() => {
    if (!tree) return { flatNodes: [] as BomTreeNode[], hasCycle: false, totalEstCost: 0, routingGroups: [] as RoutingGroup[] };
    const nodes: BomTreeNode[] = [];
    const groups: RoutingGroup[] = [];
    const seenBomIds = new Set<string>();
    const engBoms = extractEngineeringBoms(bomDefinitions);
    let cycleDetected = false;
    let costSum = 0;

    const walk = (n: BomTreeNode) => {
      nodes.push(n);
      if (n.isCycle) cycleDetected = true;
      if (n.children.length === 0) {
        costSum += n.cumulativeQty * n.unitCost;
      }
      if (n.childBomId || n.level === 0) {
        const key = n.childBomId || n.itemName;
        if (!seenBomIds.has(key)) {
          seenBomIds.add(key);
          const matchedItem = items.find((i) => i.itemName.trim().toLowerCase() === n.itemName.trim().toLowerCase()) || null;
          const bom = findBomForTarget(n.itemName, n.partCode, items, engBoms, n.childBomId);
          const steps = extractRoutingStepsFromBom(bom, matchedItem);
          if (steps.length > 0) {
            groups.push({
              bomNo: n.childBomNo || bom?.drawingNo || n.partCode,
              itemName: n.itemName,
              level: n.level,
              steps,
            });
          }
        }
      }
      n.children.forEach(walk);
    };

    walk(tree);
    return { flatNodes: nodes, hasCycle: cycleDetected, totalEstCost: costSum, routingGroups: groups };
  }, [tree, items, bomDefinitions]);

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={`Multi-Level BOM Tree — ${rootItemName || 'Valve'}`}
      maxWidthClass="max-w-4xl"
      footer={
        <button
          type="button"
          onClick={onClose}
          className="px-4 py-1.5 rounded border border-[var(--gvpl-border)] text-xs font-semibold"
        >
          Close
        </button>
      }
    >
      <div className="space-y-3 text-xs">
        <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={() => setTab('ITEM_TREE')}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded font-semibold ${
                tab === 'ITEM_TREE'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              <GitBranch className="w-3.5 h-3.5" /> Item-Wise Tree ({flatNodes.length})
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
              <Wrench className="w-3.5 h-3.5" /> Process-Wise Routing ({routingGroups.reduce((s, g) => s + g.steps.length, 0)})
            </button>
          </div>
          <div className="flex items-center gap-3">
            <label className="flex items-center gap-1.5 font-semibold">
              Parent Qty:
              <input
                type="number"
                min={1}
                value={rootQtyText}
                onChange={(e) => setRootQtyText(e.target.value)}
                className="w-16 px-2 py-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] font-mono text-right"
              />
            </label>
            <span className="font-mono font-bold text-emerald-700 dark:text-emerald-300">
              Roll-Up Cost: INR {fmt2(totalEstCost)}
            </span>
          </div>
        </div>

        {hasCycle && (
          <div className="flex items-center gap-2 px-3 py-2 rounded border border-rose-400/60 bg-rose-50 dark:bg-rose-950/30 text-rose-700 dark:text-rose-200 font-semibold">
            <AlertTriangle className="w-4 h-4 shrink-0" />
            <span>Circular BOM dependency detected in hierarchy. Break the sub-assembly cycle before releasing MRP.</span>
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
                    : n.level === 0
                    ? 'bg-sky-50/70 dark:bg-sky-950/20'
                    : 'bg-[var(--gvpl-card)]'
                }`}
              >
                <div className="flex items-center gap-2 min-w-0">
                  <span className="px-1.5 py-0.5 rounded bg-slate-200 dark:bg-slate-800 font-mono text-[10px] font-bold">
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
                      {n.isCycle && (
                        <span className="px-1.5 py-0.5 rounded bg-rose-600 text-white text-[10px] font-bold">CYCLE</span>
                      )}
                    </div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] font-mono">
                      Code: {n.partCode} | Stage: {n.stageUsed} | LT: {n.leadTimeDays}d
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
                  <div className="text-right font-mono">
                    <div className="font-bold">
                      {n.cumulativeQty} {n.uom}
                    </div>
                    <div className="text-[10px] text-[var(--gvpl-text-meta)]">
                      ({n.qtyPerParent}/parent) @ {fmt2(n.unitCost)}
                    </div>
                  </div>
                </div>
              </div>
            ))}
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
                  <div className="px-3 py-2 bg-[var(--gvpl-bg)] border-b border-[var(--gvpl-border)] flex items-center justify-between">
                    <span className="font-bold flex items-center gap-1.5">
                      <Layers className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />
                      L{grp.level} — {grp.itemName} ({grp.bomNo})
                    </span>
                    <span className="text-[11px] font-mono text-[var(--gvpl-text-sec)]">{grp.steps.length} Operations</span>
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
                          <span className="font-mono text-[11px]">
                            {st.leadTimeDays}d | INR {fmt2(st.processCost)}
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
