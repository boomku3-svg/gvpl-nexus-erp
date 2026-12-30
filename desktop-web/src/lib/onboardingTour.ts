import type { ErpDestination } from '../types/erp.ts';

export type OnboardingTourProfile =
  | 'ADMIN'
  | 'STORE'
  | 'PRODUCTION'
  | 'QUALITY'
  | 'ACCOUNTS'
  | 'GENERAL';

export type OnboardingIconKey =
  | 'DASHBOARD'
  | 'SHIELD_LOCK'
  | 'STORE'
  | 'PRODUCTION'
  | 'QUALITY_NDT'
  | 'ACCOUNTS'
  | 'PURCHASE'
  | 'PACKING_DISPATCH'
  | 'QR_SCAN'
  | 'SEARCH'
  | 'BELL_ALERT'
  | 'SETTINGS_GEAR'
  | 'AI_ASSISTANT'
  | 'AUDIT_HISTORY';

export interface OnboardingTourStep {
  id: string;
  title: string;
  description: string;
  targetDestination: ErpDestination;
  shortcutHint: string;
  iconKey: OnboardingIconKey;
  actionLabel: string;
}

export interface OnboardingProfileMeta {
  profile: OnboardingTourProfile;
  label: string;
  summary: string;
}

export const ONBOARDING_STORAGE_KEY = 'gvpl_onboarding_completed_v1';
export const REPLAY_ONBOARDING_EVENT = 'gvpl:replay-onboarding';

export const ONBOARDING_PROFILE_META: Record<OnboardingTourProfile, OnboardingProfileMeta> = {
  ADMIN: {
    profile: 'ADMIN',
    label: 'Admin & Plant Head',
    summary: 'Governance, live telemetry, approvals, backups, and security controls.',
  },
  STORE: {
    profile: 'STORE',
    label: 'Store & Inventory',
    summary: 'Stock ledgers, inward GRNs, material issues, and reorder thresholds.',
  },
  PRODUCTION: {
    profile: 'PRODUCTION',
    label: 'Production & Shop Floor',
    summary: 'PRC routing, heat traceability, stage logs, and QR scanning.',
  },
  QUALITY: {
    profile: 'QUALITY',
    label: 'Quality & NDT',
    summary: 'Inward QC, Hydro/Pneumatic testing, NDT reports, and NCR control.',
  },
  ACCOUNTS: {
    profile: 'ACCOUNTS',
    label: 'Accounts & GST Billing',
    summary: '3-way match, GST invoicing, receivables, and FY reconciliation.',
  },
  GENERAL: {
    profile: 'GENERAL',
    label: 'GVPL Operator',
    summary: 'Core navigation, universal QR lookup, command search, and alerts.',
  },
};

export function resolveTourProfile(
  role?: string | null,
  department?: string | null,
  isAdmin = false
): OnboardingTourProfile {
  const normRole = (role ?? '').trim().toLowerCase();
  const normDept = (department ?? '').trim().toLowerCase();
  if (isAdmin || normRole === 'admin' || normRole === 'owner' || normRole === 'superadmin') {
    return 'ADMIN';
  }
  if (
    normRole.includes('store') ||
    normRole.includes('inventory') ||
    normDept.includes('store') ||
    normDept.includes('warehouse') ||
    normDept.includes('inventory')
  ) {
    return 'STORE';
  }
  if (
    normRole.includes('qc') ||
    normRole.includes('quality') ||
    normRole.includes('ndt') ||
    normDept.includes('quality') ||
    normDept.includes('qc') ||
    normDept.includes('ndt') ||
    normDept.includes('testing')
  ) {
    return 'QUALITY';
  }
  if (
    normRole.includes('account') ||
    normRole.includes('finance') ||
    normRole.includes('billing') ||
    normDept.includes('account') ||
    normDept.includes('finance') ||
    normDept.includes('gst') ||
    normDept.includes('billing')
  ) {
    return 'ACCOUNTS';
  }
  if (
    normRole.includes('prod') ||
    normRole.includes('operator') ||
    normRole.includes('shop') ||
    normDept.includes('production') ||
    normDept.includes('machin') ||
    normDept.includes('assembly') ||
    normDept.includes('foundry')
  ) {
    return 'PRODUCTION';
  }
  return 'GENERAL';
}

export function buildTourSteps(profile: OnboardingTourProfile): OnboardingTourStep[] {
  switch (profile) {
    case 'ADMIN':
      return [
        {
          id: 'admin_command',
          title: 'Plant Command Dashboard',
          description:
            'Monitor live production KPIs, pending approvals, sync health, and low-stock risk across your active financial year.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Ctrl+K to jump anywhere',
          iconKey: 'DASHBOARD',
          actionLabel: 'Open Dashboard',
        },
        {
          id: 'admin_users',
          title: 'RBAC & Approval Governance',
          description:
            'Approve newly signed-in staff, assign role permissions, and enforce strict admin re-authentication before escalating privileges.',
          targetDestination: 'USER_MASTER',
          shortcutHint: 'Sensitive changes require re-auth',
          iconKey: 'SHIELD_LOCK',
          actionLabel: 'Open User Master',
        },
        {
          id: 'admin_alerts',
          title: 'Smart Alerts & Approvals',
          description:
            'Review stockout warnings, overdue POs, QC holds, and pending multi-module approvals from a single prioritized queue.',
          targetDestination: 'ALERTS_CENTER',
          shortcutHint: 'Review alerts before shift handoff',
          iconKey: 'BELL_ALERT',
          actionLabel: 'Open Smart Alerts',
        },
        {
          id: 'admin_audit',
          title: 'Immutable Operations Audit',
          description:
            'Trace shift logs, downtime events, and signed admin overrides across the entire plant ledger with timestamped provenance.',
          targetDestination: 'OPERATIONS_LOG',
          shortcutHint: 'Filter by FY, user, or action',
          iconKey: 'AUDIT_HISTORY',
          actionLabel: 'Open Operations Log',
        },
        {
          id: 'admin_settings',
          title: 'Security, Sessions & Backups',
          description:
            'Manage PBKDF2 app PIN lock, revoke active devices remotely, run verified JSON backups, and replay this tour anytime.',
          targetDestination: 'APP_SETTINGS',
          shortcutHint: 'App Settings -> Security / Display',
          iconKey: 'SETTINGS_GEAR',
          actionLabel: 'Open App Settings',
        },
      ];
    case 'STORE':
      return [
        {
          id: 'store_hub',
          title: 'Store & Inventory Control',
          description:
            'Track live raw material, WIP, and finished goods balances by bin, grade, heat number, and reorder level.',
          targetDestination: 'STORE',
          shortcutHint: 'Check stock before issuing material',
          iconKey: 'STORE',
          actionLabel: 'Open Store',
        },
        {
          id: 'store_purchase',
          title: 'PO & Inward GRN Workflow',
          description:
            'Receive vendor deliveries against approved Purchase Orders with automatic lot and inward QC tracking.',
          targetDestination: 'PURCHASE',
          shortcutHint: 'Verify challan quantity and heat no.',
          iconKey: 'PURCHASE',
          actionLabel: 'Open Purchase',
        },
        {
          id: 'store_qr',
          title: 'Instant QR Part Lookup',
          description:
            'Scan any bin, material tag, or PRC barcode to inspect live stock, movement history, and linked orders immediately.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Click QR button in top header',
          iconKey: 'QR_SCAN',
          actionLabel: 'Go to Header',
        },
        {
          id: 'store_dispatch',
          title: 'Packing & Dispatch Readiness',
          description:
            'Stage cleared valve assemblies for packing lists, challans, and serial-number verified outward dispatch.',
          targetDestination: 'PACKING_DISPATCH',
          shortcutHint: 'Confirm QC release before dispatch',
          iconKey: 'PACKING_DISPATCH',
          actionLabel: 'Open Dispatch',
        },
      ];
    case 'PRODUCTION':
      return [
        {
          id: 'prod_prc',
          title: 'Production Route Cards (PRC)',
          description:
            'Follow active valve manufacturing batches through machining, assembly, and stage completions with heat traceability.',
          targetDestination: 'PRODUCTION',
          shortcutHint: 'Keep screen awake on shop-floor tablet',
          iconKey: 'PRODUCTION',
          actionLabel: 'Open Production',
        },
        {
          id: 'prod_qr',
          title: 'Shop-Floor QR Scanning',
          description:
            'Scan a PRC traveler sheet to jump straight to stage updates, material consumption, and linked quality status.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Top-bar QR icon',
          iconKey: 'QR_SCAN',
          actionLabel: 'Go to Header',
        },
        {
          id: 'prod_quality',
          title: 'Handoff to Quality & NDT',
          description:
            'Submit completed machining and assembly lots to inward, hydro, or NDT inspection queues without paper slips.',
          targetDestination: 'QUALITY_NDT',
          shortcutHint: 'Attach heat and serial references',
          iconKey: 'QUALITY_NDT',
          actionLabel: 'Open Quality',
        },
        {
          id: 'prod_alerts',
          title: 'Material & Downtime Alerts',
          description:
            'Spot missing BOM components, delayed outsource returns, and equipment maintenance holds before shift bottlenecks hit.',
          targetDestination: 'ALERTS_CENTER',
          shortcutHint: 'Log downtime under Operations',
          iconKey: 'BELL_ALERT',
          actionLabel: 'Open Smart Alerts',
        },
      ];
    case 'QUALITY':
      return [
        {
          id: 'qc_hub',
          title: 'Quality, NDT & Pressure Testing',
          description:
            'Record dimensional checks, hydro/pneumatic shell and seat tests, radiography/DPI results, and NCR dispositions.',
          targetDestination: 'QUALITY_NDT',
          shortcutHint: 'Verify gauge calibration dates',
          iconKey: 'QUALITY_NDT',
          actionLabel: 'Open Quality',
        },
        {
          id: 'qc_prc',
          title: 'Trace Lots Back to PRC',
          description:
            'Inspect upstream heat numbers, vendor certificates, and stage operator logs directly from each linked route card.',
          targetDestination: 'PRODUCTION',
          shortcutHint: 'Use QR scan for instant lot lookup',
          iconKey: 'PRODUCTION',
          actionLabel: 'Open Production',
        },
        {
          id: 'qc_dispatch',
          title: 'Release Gate for Dispatch',
          description:
            'Only cleared serial numbers advance to packing lists and customer dispatch certificates for full auditability.',
          targetDestination: 'PACKING_DISPATCH',
          shortcutHint: 'NCR holds block premature dispatch',
          iconKey: 'PACKING_DISPATCH',
          actionLabel: 'Open Dispatch',
        },
        {
          id: 'qc_reports',
          title: 'Audit-Ready History & Logs',
          description:
            'Review historical inspection records and completed order archives across active and prior financial years.',
          targetDestination: 'OPERATIONS_LOG',
          shortcutHint: 'Replay tour in App Settings',
          iconKey: 'AUDIT_HISTORY',
          actionLabel: 'Open Operations Log',
        },
      ];
    case 'ACCOUNTS':
      return [
        {
          id: 'acc_billing',
          title: 'Accounts & GST Billing',
          description:
            'Manage sales tax invoices, purchase vouchers, GST reconciliation, and payment tracking inside the active FY.',
          targetDestination: 'ACCOUNTS_BILLING',
          shortcutHint: 'Check FY selector in top header',
          iconKey: 'ACCOUNTS',
          actionLabel: 'Open Accounts',
        },
        {
          id: 'acc_purchase',
          title: '3-Way Match Verification',
          description:
            'Cross-check Purchase Order rates, received GRN quantities, and vendor bills to prevent overpayment or duplicate entries.',
          targetDestination: 'PURCHASE',
          shortcutHint: 'Resolve quantity variances before posting',
          iconKey: 'PURCHASE',
          actionLabel: 'Open Purchase',
        },
        {
          id: 'acc_search',
          title: 'Global Command & Ledger Search',
          description:
            'Jump directly to customers, suppliers, invoices, or reports using universal search without drilling through menus.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Ctrl+K / Search button',
          iconKey: 'SEARCH',
          actionLabel: 'Go to Dashboard',
        },
        {
          id: 'acc_audit',
          title: 'Period Controls & Audit Trail',
          description:
            'Verify every voucher edit, reversal, and backup snapshot before monthly GST filing or year-end rollover.',
          targetDestination: 'OPERATIONS_LOG',
          shortcutHint: 'Export safe CSVs anytime',
          iconKey: 'AUDIT_HISTORY',
          actionLabel: 'Open Operations Log',
        },
      ];
    default:
      return [
        {
          id: 'gen_dashboard',
          title: 'GVPL Nexus Workspace',
          description:
            'Your live workspace surfaces tasks, sync status, and department KPIs tailored to your assigned ERP permissions.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Sidebar menu opens all modules',
          iconKey: 'DASHBOARD',
          actionLabel: 'Open Dashboard',
        },
        {
          id: 'gen_search',
          title: 'Universal Search & Shortcuts',
          description:
            'Find items, orders, PRCs, or screens instantly with global search and quick QR scanning from the top toolbar.',
          targetDestination: 'DASHBOARD',
          shortcutHint: 'Press Ctrl+K / Cmd+K',
          iconKey: 'SEARCH',
          actionLabel: 'Go to Header',
        },
        {
          id: 'gen_alerts',
          title: 'Alerts & Live Team Updates',
          description:
            'Stay ahead of action items, approvals, and critical plant notifications directly inside Smart Alerts.',
          targetDestination: 'ALERTS_CENTER',
          shortcutHint: 'Filter unread operational alerts',
          iconKey: 'BELL_ALERT',
          actionLabel: 'Open Smart Alerts',
        },
        {
          id: 'gen_settings',
          title: 'Display, Theme & Tour Replay',
          description:
            'Switch light/dark mode, adjust density or zoom for shop-floor visibility, and replay this walkthrough anytime.',
          targetDestination: 'APP_SETTINGS',
          shortcutHint: 'App Settings -> Display',
          iconKey: 'SETTINGS_GEAR',
          actionLabel: 'Open App Settings',
        },
      ];
  }
}

export function nextStepIndex(currentIndex: number, totalSteps: number): number {
  if (totalSteps <= 0) return 0;
  return Math.min(totalSteps - 1, Math.max(0, currentIndex + 1));
}

export function prevStepIndex(currentIndex: number): number {
  return Math.max(0, currentIndex - 1);
}

export function parseCompletedUids(raw: string | null | undefined): string[] {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      return Array.from(new Set(parsed.map((v) => String(v).trim()).filter(Boolean)));
    }
  } catch {
    // Fall back to comma-separated format if legacy string stored
    return Array.from(new Set(raw.split(',').map((v) => v.trim()).filter(Boolean)));
  }
  return [];
}

function getSafeStorage(): Storage | null {
  try {
    return typeof window !== 'undefined' && window.localStorage ? window.localStorage : null;
  } catch {
    return null;
  }
}

export function isOnboardingTourCompleted(uid: string | null | undefined): boolean {
  const clean = (uid ?? '').trim();
  if (!clean) return true;
  const storage = getSafeStorage();
  if (!storage) return false;
  return parseCompletedUids(storage.getItem(ONBOARDING_STORAGE_KEY)).includes(clean);
}

export function markOnboardingTourCompleted(uid: string | null | undefined): void {
  const clean = (uid ?? '').trim();
  if (!clean) return;
  const storage = getSafeStorage();
  if (!storage) return;
  const set = new Set(parseCompletedUids(storage.getItem(ONBOARDING_STORAGE_KEY)));
  set.add(clean);
  storage.setItem(ONBOARDING_STORAGE_KEY, JSON.stringify(Array.from(set).sort()));
}

export function resetOnboardingTourForReplay(uid: string | null | undefined): void {
  const clean = (uid ?? '').trim();
  if (!clean) return;
  const storage = getSafeStorage();
  if (!storage) return;
  const set = new Set(parseCompletedUids(storage.getItem(ONBOARDING_STORAGE_KEY)));
  set.delete(clean);
  storage.setItem(ONBOARDING_STORAGE_KEY, JSON.stringify(Array.from(set).sort()));
}

export function dispatchReplayOnboardingEvent(): void {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(REPLAY_ONBOARDING_EVENT));
  }
}
