import type {
  BankingComplianceRecord,
  ConfigMasterRecord,
  DispatchRecord,
  ErpSmartAlert,
  GateAndAuditRecord,
  ItemRecord,
  MachineDowntimeRecord,
  OutsourceChallanRecord,
  PrcRecord,
  PurchaseDocRecord,
  QaComplianceRecord,
  QcRecord,
  SalesDocRecord,
  ToolingAssetRecord,
  WorkspaceMember,
} from '../types/erp';
import { requiresManagementApproval } from './enterpriseEngines';
import { computeAutoDuePmRows, effectiveRecordType } from './maintenanceHelpers';
import { daysUntilDate, fmtInr } from './phase4Engines';
import { computeDueDays } from './salesHelpers';
import { daysOverdueForChallan } from './v2vTransferEngine';
import { computeSalesOrderShortages } from './orderTracking360Engine';

export interface AlertTriageEntry {
  mode: 'ACK' | 'SNOOZE';
  untilMillis: number;
}

export const ALERT_CATEGORIES = [
  'Inventory',
  'Production',
  'Quality',
  'Sales & Dispatch',
  'Maintenance',
  'Outsource',
  'Tooling',
  'Banking',
  'Security & Store',
  'Approvals',
] as const;

export const SNOOZE_4H_MS = 4 * 60 * 60 * 1000;
export const SNOOZE_24H_MS = 24 * 60 * 60 * 1000;

export function isAlertTriaged(entry: AlertTriageEntry | undefined, nowMs: number = Date.now()): boolean {
  if (!entry) return false;
  if (entry.mode === 'ACK') return true;
  if (entry.mode === 'SNOOZE') return entry.untilMillis > nowMs;
  return false;
}

export function formatSnoozeRemaining(untilMillis: number, nowMs: number = Date.now()): string {
  const diff = untilMillis - nowMs;
  if (diff <= 0) return 'Expired';
  const totalMinutes = Math.max(1, Math.floor(diff / 60000));
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  return hours > 0 ? `${hours}h ${minutes}m` : `${minutes}m`;
}

export interface SmartAlertInput {
  items: ItemRecord[];
  prcs: PrcRecord[];
  qcRecords: QcRecord[];
  configMasters: ConfigMasterRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  dispatches: DispatchRecord[];
  machineDowntime: MachineDowntimeRecord[];
  members: WorkspaceMember[];
  salesDocs: SalesDocRecord[];
  purchaseDocs: PurchaseDocRecord[];
  qaComplianceRecords: QaComplianceRecord[];
  gateAndAuditRecords: GateAndAuditRecord[];
  toolingAssets: ToolingAssetRecord[];
  bankingComplianceRecords: BankingComplianceRecord[];
  isAdmin: boolean;
  lowStockMultiplier?: number;
}

const SEVERITY_RANK: Record<ErpSmartAlert['severity'], number> = {
  CRITICAL: 0,
  WARNING: 1,
  INFO: 2,
};

export function computeSmartAlerts(input: SmartAlertInput): ErpSmartAlert[] {
  const alerts: ErpSmartAlert[] = [];
  const mult = Math.min(3, Math.max(0.5, Number(input.lowStockMultiplier ?? 1)));

  // 1. Low Stock (only when minStockQty > 0) or Live MRP Net Shortage
  for (const item of input.items) {
    const minStock = Number(item.minStockQty || 0);
    const stock = Number(item.stockQty || 0);
    const rawShortage = item.netShortage;
    const shortage =
      typeof rawShortage === 'number' && Number.isFinite(rawShortage)
        ? Math.max(0, rawShortage)
        : Math.max(
            0,
            Number(item.demandQty || 0) -
              (stock +
                Number(item.wipQty || 0) +
                Number(item.poQty || 0) +
                Number(item.pendingQcQty || 0))
          );
    const isBelowMin = minStock > 0 && stock <= minStock * mult;
    const hasShortage = shortage > 0;
    if (isBelowMin || hasShortage) {
      alerts.push({
        id: `stock_${item.id}`,
        title: `Low Stock: ${item.itemName}`,
        message: `Available ${stock} ${item.uom} (Min ${minStock}, Shortage ${shortage})`,
        category: 'Inventory',
        severity: stock <= 0 || hasShortage ? 'CRITICAL' : 'WARNING',
        targetDestination: 'ITEM_MASTER',
        badgeCode: item.itemCode || 'STOCK',
        targetItemId: item.id,
      });
    }
  }

  // 2. On-Hold PRCs
  for (const prc of input.prcs) {
    if ((prc.status || '').toUpperCase() === 'ON_HOLD') {
      alerts.push({
        id: `prc_${prc.id}`,
        title: `PRC On Hold: ${prc.prcNo}`,
        message: `${prc.productName} for ${prc.customerName} is halted at ${prc.currentStage}.`,
        category: 'Production',
        severity: 'CRITICAL',
        targetDestination: 'PRODUCTION',
        badgeCode: prc.prcNo,
      });
    }
  }

  // 3. QC Failures / Holds
  for (const qc of input.qcRecords) {
    if (qc.result === 'FAIL' || qc.result === 'HOLD') {
      alerts.push({
        id: `qc_${qc.id}`,
        title: `QC ${qc.result}: ${qc.reportNo}`,
        message: `${qc.productName} (${qc.testMethod || 'NDT'}) — ${Math.trunc(Number(qc.rejectedQty || 0))} rejected on ${qc.prcNo}.`,
        category: 'Quality',
        severity: qc.result === 'FAIL' ? 'CRITICAL' : 'WARNING',
        targetDestination: 'QUALITY_NDT',
        badgeCode: qc.reportNo,
      });
    }
  }

  // 4. NABL Gauge Calibration Overdue
  for (const g of input.qaComplianceRecords) {
    if (g.recordType === 'CALIBRATION') {
      const left = daysUntilDate(g.dueDate);
      if (g.status === 'OVERDUE' || (left !== null && left < 0)) {
        alerts.push({
          id: `cal_${g.id}`,
          title: `NABL Calibration Overdue: ${g.gaugeCode || g.title}`,
          message: `${g.title} calibration expired on ${g.dueDate}. Re-calibrate before inspection use.`,
          category: 'Quality',
          severity: 'CRITICAL',
          targetDestination: 'QUALITY_NDT',
          badgeCode: 'NABL DUE',
        });
      }
    }
  }

  // 5. Delayed Dispatches
  for (const dsp of input.dispatches) {
    if ((dsp.status || '').toUpperCase() === 'DELAYED') {
      alerts.push({
        id: `dsp_${dsp.id}`,
        title: `Delayed Dispatch: ${dsp.dispatchNo}`,
        message: `${dsp.customerName} (${dsp.boxCount} boxes) target ${dsp.targetDate}.`,
        category: 'Sales & Dispatch',
        severity: 'CRITICAL',
        targetDestination: 'PACKING_DISPATCH',
        badgeCode: dsp.dispatchNo,
      });
    }
  }

  // 6. Overdue Sales Orders
  for (const so of input.salesDocs) {
    if (so.docType === 'SALES_ORDER' && (so.status === 'PENDING' || so.status === 'APPROVED')) {
      const due = computeDueDays(so.deliveryDate);
      if (due !== null && due < 0) {
        alerts.push({
          id: `so_due_${so.id}`,
          title: `Overdue Sales Order: ${so.docNo}`,
          message: `${so.customerName} delivery was due ${-due} day(s) ago (${so.deliveryDate}).`,
          category: 'Sales & Dispatch',
          severity: 'CRITICAL',
          targetDestination: 'SALES',
          badgeCode: 'OVERDUE',
        });
      }
    }
  }

  // 7. Pending Quotations
  for (const sq of input.salesDocs) {
    if (sq.docType === 'QUOTATION' && sq.status === 'PENDING') {
      alerts.push({
        id: `sq_pend_${sq.id}`,
        title: `Pending Quotation: ${sq.docNo}`,
        message: `${sq.customerName} (Rev ${sq.revNo || '00'}) awaiting approval.`,
        category: 'Sales & Dispatch',
        severity: 'WARNING',
        targetDestination: 'SALES',
        badgeCode: sq.docNo,
      });
    }
  }

  // 8. Open Machine Breakdowns (excluding RESOLVED / COMPLETED / PM_PLAN)
  for (const dt of input.machineDowntime) {
    const st = String(dt.status || '').toUpperCase();
    if (effectiveRecordType(dt) === 'BREAKDOWN' && st !== 'RESOLVED' && st !== 'COMPLETED') {
      alerts.push({
        id: `dt_${dt.id}`,
        title: `Machine Breakdown: ${dt.machineName}`,
        message: `${dt.idleReason || dt.category} (${dt.downtimeMinutes || 0} min) — ${dt.remark || dt.rootCause || 'Maintenance required'}`,
        category: 'Maintenance',
        severity: dt.status === 'OPEN' ? 'CRITICAL' : 'WARNING',
        targetDestination: 'MAINTENANCE',
        badgeCode: dt.logNo || 'MAINT',
      });
    }
  }

  // 9. Overdue Preventive Maintenance
  const machines = input.configMasters.filter((c) => c.masterType === 'MACHINE');
  const activities = input.configMasters.filter((c) => c.masterType === 'MAINTENANCE_ACTIVITY');
  for (const pm of computeAutoDuePmRows(machines, activities, input.machineDowntime)) {
    if (pm.isOverdue) {
      alerts.push({
        id: `pm_due_${pm.id}`,
        title: `Overdue PM: ${pm.machineName}`,
        message: `${pm.activityName} (${pm.frequency}) due on ${pm.dueDate}. Schedule in Maintenance Plan.`,
        category: 'Maintenance',
        severity: 'WARNING',
        targetDestination: 'MAINTENANCE',
        badgeCode: 'PM DUE',
      });
    }
  }

  // 10. Pending / Overdue SLA Outsource Challans
  const todayIso = new Date().toISOString().slice(0, 10);
  for (const vc of input.outsourceChallans) {
    if (vc.status === 'PENDING' && Number(vc.pendingQty || 0) > 0) {
      const overdueDays = daysOverdueForChallan(vc, todayIso);
      alerts.push({
        id: `vc_${vc.id}`,
        title: overdueDays > 0 ? `Overdue Vendor SLA (+${overdueDays}d): ${vc.challanNo}` : `Pending Outsource: ${vc.challanNo}`,
        message: `${vc.vendorName} (${vc.processName}) — ${Math.trunc(Number(vc.pendingQty))} pcs pending${overdueDays > 0 ? `, due ${vc.expectedReturnDate || vc.deliveryDate}` : ' return'}.`,
        category: 'Outsource',
        severity: overdueDays > 0 ? 'CRITICAL' : 'WARNING',
        targetDestination: 'OUTSOURCE',
        badgeCode: overdueDays > 0 ? `SLA +${overdueDays}d` : vc.challanNo,
      });
    }
  }

  // 10b. Sales Order FG + WIP Shortage Alerts ("SO Short by X pcs")
  const fgStockByItem = new Map<string, number>();
  for (const item of input.items) {
    const k = String(item.itemName || '').trim().toUpperCase();
    if (!k) continue;
    fgStockByItem.set(k, (fgStockByItem.get(k) || 0) + Math.max(0, Number(item.stockQty) || 0));
  }
  const soShortages = computeSalesOrderShortages({
    salesDocs: input.salesDocs,
    prcs: input.prcs,
    dispatches: input.dispatches,
    fgStockByItem,
  });
  for (const sh of soShortages) {
    alerts.push({
      id: `so_short_${sh.soNo}_${sh.itemName.replace(/[^a-zA-Z0-9]/g, '_')}`,
      title: `SO Short by ${sh.shortageQty} pcs: ${sh.soNo}`,
      message: `${sh.customerName} — ${sh.itemName} (Open ${sh.openOrderQty}, FG ${sh.availableFgQty}, WIP ${sh.inProductionWipQty}).`,
      category: 'Sales & Dispatch',
      severity: 'CRITICAL',
      targetDestination: 'SALES',
      badgeCode: `SHORT ${sh.shortageQty}`,
    });
  }

  // 11. Tooling Die / Pattern / Fixture Life >= 85%
  for (const t of input.toolingAssets) {
    const isTrackedDie =
      t.assetType === 'FOUNDRY_PATTERN' || t.assetType === 'FORGING_DIE' || t.assetType === 'FIXTURE_MOULD';
    const maxShots = Number(t.maxLifeShots || 0);
    const curShots = Number(t.currentShots || 0);
    if (isTrackedDie && maxShots > 0 && curShots / maxShots >= 0.85) {
      const pct = Math.round((curShots / maxShots) * 100);
      alerts.push({
        id: `die_${t.id}`,
        title: `Die/Pattern Life Alert (${pct}%): ${t.assetCode || t.assetName}`,
        message: `${t.assetName} at ${Math.trunc(curShots)}/${Math.trunc(maxShots)} shots. Schedule re-sinking.`,
        category: 'Tooling',
        severity: pct >= 100 ? 'CRITICAL' : 'WARNING',
        targetDestination: 'PRODUCTION',
        badgeCode: `DIE ${pct}%`,
      });
    }
  }

  // 12. Bounced PDC Cheques
  for (const b of input.bankingComplianceRecords) {
    if (b.recordType === 'PDC_CHEQUE' && b.status === 'BOUNCED') {
      alerts.push({
        id: `pdc_${b.id}`,
        title: `Cheque Bounced: ${b.chequeNo}`,
        message: `${b.partyName} cheque INR ${fmtInr(b.amount)} marked BOUNCED.`,
        category: 'Banking',
        severity: 'CRITICAL',
        targetDestination: 'ACCOUNTS_BILLING',
        badgeCode: 'BOUNCED',
      });
    }
  }

  // 13. Overdue Returnable Gate Passes (RGP)
  for (const r of input.gateAndAuditRecords) {
    if (r.recordType === 'RGP' && r.status !== 'RETURNED' && r.status !== 'CLOSED') {
      const left = daysUntilDate(r.expectedReturnDate);
      if (left !== null && left < 0) {
        alerts.push({
          id: `rgp_${r.id}`,
          title: `Overdue Returnable Gate Pass: ${r.docNo}`,
          message: `${r.itemName} at ${r.partyName} was due back on ${r.expectedReturnDate}.`,
          category: 'Security & Store',
          severity: 'WARNING',
          targetDestination: 'STORE',
          badgeCode: 'RGP DUE',
        });
      }
    }
  }

  // 14. Admin-only Approvals (hidden from regular non-admin staff)
  if (input.isAdmin) {
    for (const mem of input.members) {
      if (!mem.active || mem.role === 'pending') {
        alerts.push({
          id: `mem_${mem.uid}`,
          title: `Approval Request: ${mem.displayName || mem.email}`,
          message: `${mem.email} is waiting for Admin approval in User Master & RBAC.`,
          category: 'Approvals',
          severity: 'CRITICAL',
          targetDestination: 'USER_MASTER',
          badgeCode: 'APPROVE',
          adminOnly: true,
        });
      }
    }
    for (const po of input.purchaseDocs) {
      if (requiresManagementApproval(po)) {
        alerts.push({
          id: `po_approval_${po.id}`,
          title: `PO Approval Required: ${po.docNo}`,
          message: `${po.partyName} — INR ${Number(po.netAmount || 0).toLocaleString('en-IN')} exceeds 50,000 threshold. Requires Admin/MD sign-off.`,
          category: 'Approvals',
          severity: 'CRITICAL',
          targetDestination: 'PURCHASE',
          badgeCode: '>50K PO',
          targetPoId: po.id,
          adminOnly: true,
        });
      }
    }
    for (const aud of input.gateAndAuditRecords) {
      if (aud.recordType === 'STOCK_AUDIT' && aud.approvalStatus === 'PENDING') {
        alerts.push({
          id: `stkaud_${aud.id}`,
          title: `Stock Audit Pending Admin Approval: ${aud.docNo}`,
          message: `${aud.itemName}: Variance ${aud.varianceQty} ${aud.uom} requires Admin review.`,
          category: 'Approvals',
          severity: 'WARNING',
          targetDestination: 'STORE',
          badgeCode: 'AUDIT',
          adminOnly: true,
        });
      }
    }
  }

  return alerts.sort((a, b) => {
    const sCmp = SEVERITY_RANK[a.severity] - SEVERITY_RANK[b.severity];
    if (sCmp !== 0) return sCmp;
    const cCmp = a.category.localeCompare(b.category);
    if (cCmp !== 0) return cCmp;
    return a.title.localeCompare(b.title);
  });
}

export function filterSmartAlerts(params: {
  alerts: ErpSmartAlert[];
  triageMap: Record<string, AlertTriageEntry>;
  showTriaged: boolean;
  categoryFilter: string;
  severityFilter: string;
  searchQuery: string;
  nowMs?: number;
}): ErpSmartAlert[] {
  const nowMs = params.nowMs ?? Date.now();
  const needle = params.searchQuery.trim().toLowerCase();
  return params.alerts.filter((a) => {
    const triaged = isAlertTriaged(params.triageMap[a.id], nowMs);
    if (params.showTriaged !== triaged) return false;
    if (params.categoryFilter !== 'ALL' && a.category !== params.categoryFilter) return false;
    if (params.severityFilter !== 'ALL' && a.severity !== params.severityFilter) return false;
    if (needle) {
      const hay = `${a.title} ${a.message} ${a.badgeCode} ${a.category}`.toLowerCase();
      if (!hay.includes(needle)) return false;
    }
    return true;
  });
}
