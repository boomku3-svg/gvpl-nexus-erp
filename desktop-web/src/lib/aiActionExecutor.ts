import {
  FIRESTORE_COLLECTIONS,
  type ErpDestination,
  type FinanceVoucherRecord,
  type ItemRecord,
  type PartyRecord,
  type PurchaseDocRecord,
  type StoreTxnRecord,
} from '../types/erp';
import { validateAndNormalizeParty } from './accountValidation';
import {
  nextSequentialDocNo,
  nextVoucherDocNo,
  round2,
  validateVoucher,
} from './accountsGstValidation';
import type { AgentAction } from './geminiAi';
import { validateAndNormalizeItem } from './itemValidation';
import { validateStoreStockIssue } from './storeValidation';

export function normalizePrcValveCategory(
  rawCategory = '',
  itemCategory = '',
  productName = ''
): 'CAST' | 'FORGED' {
  const combined = `${rawCategory} ${itemCategory} ${productName}`.toLowerCase();
  return combined.includes('cast') ? 'CAST' : 'FORGED';
}

export interface AiActionContextBridge {
  financialYear: string;
  canWrite: boolean;
  isAdmin: boolean;
  activeUserName?: string;
  canWriteModule: (moduleKey: string) => boolean;
  setDestination: (d: ErpDestination) => void;
  setItemSubSection: (s: never) => void;
  setPurchaseSubSection: (s: never) => void;
  setStoreSubSection: (s: never) => void;
  setProductionSubSection: (s: never) => void;
  setQualitySubSection?: (s: never) => void;
  setSalesSubSection: (s: never) => void;
  setFinancialYear: (fy: string) => void;
  setThemeMode: (m: 'LIGHT' | 'DARK' | 'SYSTEM') => void;
  setAutoFixOpen: (open: boolean) => void;
  runAiSelfHeal?: (
    trigger?: 'AUTO_SWEEP' | 'LEGACY_REPAIR' | 'SYNC_RECOVERY' | 'ERROR_BOUNDARY' | 'AI_DOST' | 'MANUAL',
    options?: { silent?: boolean; retryFailedListeners?: boolean }
  ) => Promise<{ fixedIssues: number; repairedLegacyDocs: number; retriedCollections: number; summary: string }>;
  setAgentDraftAction: (act: { type: string; payload: Record<string, unknown> } | null) => void;
  onOpenExplainModal?: (dest?: ErpDestination, subSection?: string) => void;
  onOpenQrLookup?: () => void;
  saveRecord: <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRef: string
  ) => Promise<unknown>;
  sendTeamMessage: (
    channel: 'GENERAL' | 'PRODUCTION' | 'QUALITY' | 'DISPATCH' | 'DIRECT',
    text: string,
    recipientUid?: string,
    recipientName?: string,
    priority?: 'NORMAL' | 'URGENT'
  ) => Promise<{ ok: boolean; error?: string }>;
  adjustItemStock: (itemName: string, delta: number, absoluteValue?: number) => Promise<void>;
  items: Array<{
    id: string;
    itemName: string;
    uom: string;
    minStockQty: number;
    itemCode: string;
    hsnCode: string;
    materialGrade: string;
    category?: string;
    itemType?: string;
    stockQty?: number;
  }>;
  storeTxns?: Array<{
    id?: string;
    docNo?: string;
    txnNo?: string;
    txnType?: string;
    itemName?: string;
    qty?: number;
    status?: string;
    heatBatchNo?: string;
    qcStatus?: string;
  }>;
  prcOrders?: Array<{
    id?: string;
    prcNo?: string;
    productName?: string;
    batchNo?: string;
    heatNo?: string;
    qty?: number;
    completedQty?: number;
    pendingQcQty?: number;
    currentStage?: string;
    status?: string;
  }>;
  qcRecords?: Array<{
    id?: string;
    reportNo?: string;
    productName?: string;
    prcNo?: string;
    grnNo?: string;
    refDocNo?: string;
    inspectedQty?: number;
    qcModule?: string;
    testCategory?: string;
  }>;
  purchaseDocs?: Array<{ id?: string; docNo?: string } & Partial<PurchaseDocRecord>>;
  parties?: PartyRecord[];
  outsourceChallans?: Array<{ challanNo?: string }>;
  machineDowntime?: Array<{ logNo?: string }>;
  salesDocs?: Array<{ docNo?: string }>;
  crmServiceRecords?: Array<{ docNo?: string }>;
  financeVouchers?: FinanceVoucherRecord[];
  notify: (text: string, tone?: 'info' | 'success' | 'error') => void;
}

export interface ActionExecutionOutcome {
  ok: boolean;
  message: string;
  docNo?: string;
  jumpDestination?: ErpDestination;
  jumpSubSection?: string;
  ctaLabel?: string;
}

function todayIso(): string {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

let docSeqFallback = 1;

function nextDocNo(prefix: string, existingNos: Array<string | undefined | null>, fy: string): string {
  const cleanFy = (fy || '').trim() || '26-27';
  const list = existingNos.map((n) => String(n || '').trim()).filter(Boolean);
  const existingSet = new Set(list.map((n) => n.toUpperCase()));
  let candidate = nextSequentialDocNo(prefix, cleanFy, list, 3);
  let attempts = 0;
  while (existingSet.has(candidate.toUpperCase()) && attempts < 50) {
    attempts += 1;
    list.push(candidate);
    candidate = nextSequentialDocNo(prefix, cleanFy, list, 3);
  }
  if (existingSet.has(candidate.toUpperCase())) {
    const yr = String(new Date().getFullYear()).slice(-2);
    candidate = `${prefix.trim().toUpperCase()}/${cleanFy}/${yr}${docSeqFallback++}`;
  }
  return candidate;
}

function numVal(v: unknown, fallback = 0): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

function strVal(v: unknown, fallback = ''): string {
  if (v === null || v === undefined) return fallback;
  return String(v).trim() || fallback;
}

const READ_ONLY_ACTION_TYPES = new Set([
  'NAVIGATE',
  'OPEN_EXPLAIN',
  'OPEN_QR_LOOKUP',
  'SWITCH_FY',
  'SWITCH_THEME',
  'OPEN_AUTOFIX',
  'RUN_AI_SELF_HEAL',
  'OPEN_PR',
  'OPEN_PRC',
  'OPEN_OUTSOURCE',
  'OPEN_QC',
  'OPEN_MAINTENANCE',
  'OPEN_SALES',
]);

export function isWriteActionType(type: string): boolean {
  return !READ_ONLY_ACTION_TYPES.has(type.trim().toUpperCase());
}

export function requiredModuleForAction(type: string): string | null {
  switch (type.trim().toUpperCase()) {
    case 'CREATE_PURCHASE_INDENT':
    case 'CREATE_RFQ_DRAFT':
    case 'CREATE_PO_DRAFT':
      return 'purchase';
    case 'CREATE_ITEM_DRAFT':
    case 'UPDATE_ITEM_MIN_STOCK':
      return 'item_master';
    case 'CREATE_PARTY_DRAFT':
      return 'account_master';
    case 'LOG_STORE_GRN':
    case 'LOG_RM_ISSUE':
    case 'LOG_MANUAL_REJECTION':
    case 'LOG_OUT_CHALLAN':
      return 'store';
    case 'PLAN_PRC_ORDER':
    case 'LOG_PRODUCTION_STAGE':
    case 'CREATE_OUTSOURCE_CHALLAN':
      return 'production';
    case 'LOG_QC_INSPECTION':
    case 'LOG_HYDRO_TEST':
      return 'quality';
    case 'LOG_MACHINE_BREAKDOWN':
    case 'SCHEDULE_PM_TASK':
      return 'maintenance';
    case 'CREATE_SALES_ENQUIRY':
    case 'CREATE_QUOTATION_DRAFT':
    case 'LOG_CRM_FOLLOWUP':
    case 'LOG_WARRANTY_TICKET':
      return 'sales';
    case 'LOG_SHIFT_ATTENDANCE':
    case 'CREATE_FINANCE_VOUCHER_DRAFT':
      return 'finance_payroll';
    case 'SEND_TEAM_CHAT_MESSAGE':
      return null;
    default:
      return null;
  }
}

export function moduleDisplayName(moduleKey: string | null): string {
  switch ((moduleKey || '').toLowerCase()) {
    case 'purchase':
      return 'Purchase';
    case 'item_master':
      return 'Item Master';
    case 'account_master':
      return 'Account Master';
    case 'store':
      return 'Store';
    case 'production':
      return 'Production';
    case 'quality':
      return 'Quality & NDT';
    case 'maintenance':
      return 'Maintenance';
    case 'sales':
      return 'Sales & Dispatch';
    case 'finance_payroll':
      return 'Finance & Payroll';
    default:
      return 'Team Workspace';
  }
}

export function canExecuteAgentAction(
  actionType: string,
  bridge: Pick<AiActionContextBridge, 'canWrite' | 'isAdmin' | 'canWriteModule'>
): { allowed: boolean; reason: string; moduleKey: string | null } {
  const type = actionType.trim().toUpperCase();
  const moduleKey = requiredModuleForAction(type);
  if (!isWriteActionType(type)) return { allowed: true, reason: '', moduleKey: null };
  if (bridge.isAdmin) return { allowed: true, reason: '', moduleKey };
  if (!bridge.canWrite) {
    return {
      allowed: false,
      reason: 'Read-Only Access: Your account cannot save new records. Ask GVPL Admin for write permissions.',
      moduleKey,
    };
  }
  if (!moduleKey) return { allowed: true, reason: '', moduleKey: null };
  if (!bridge.canWriteModule(moduleKey)) {
    const label = moduleDisplayName(moduleKey);
    return {
      allowed: false,
      reason: `Module Locked (${label}): You need Write permission in ${label} to run this AI action.`,
      moduleKey,
    };
  }
  return { allowed: true, reason: '', moduleKey };
}

export function validateAgentActionPayload(
  actionType: string,
  payload: Record<string, unknown>
): string | null {
  const type = actionType.trim().toUpperCase();
  const raw = (k: string) => (payload[k] === null || payload[k] === undefined ? '' : String(payload[k]).trim());
  const hasKey = (k: string) => Object.prototype.hasOwnProperty.call(payload, k);
  const checkPositive = (k: string, label: string): string | null => {
    if (!raw(k)) return null;
    const n = Number(raw(k));
    return !Number.isFinite(n) || n <= 0 ? `${label} must be a positive number.` : null;
  };
  switch (type) {
    case 'CREATE_PURCHASE_INDENT':
    case 'CREATE_RFQ_DRAFT':
    case 'CREATE_PO_DRAFT':
      if (hasKey('itemName') && !raw('itemName')) return 'Item Name cannot be blank.';
      return checkPositive('qty', 'Order Qty');
    case 'CREATE_ITEM_DRAFT':
      if (hasKey('itemName') && !raw('itemName')) return 'Item Name cannot be blank.';
      return null;
    case 'UPDATE_ITEM_MIN_STOCK':
      if (!raw('itemName')) return 'Item Name is required to update Min Stock.';
      if (raw('minStockQty')) {
        const n = Number(raw('minStockQty'));
        if (!Number.isFinite(n) || n < 0) return 'Min Stock must be 0 or greater.';
      }
      return null;
    case 'CREATE_PARTY_DRAFT':
      if (hasKey('companyName') && !raw('companyName')) return 'Company Name cannot be blank.';
      return null;
    case 'LOG_STORE_GRN':
    case 'LOG_RM_ISSUE':
    case 'LOG_MANUAL_REJECTION':
    case 'LOG_OUT_CHALLAN':
      if (hasKey('itemName') && !raw('itemName')) return 'Item Name cannot be blank.';
      return checkPositive('qty', 'Quantity');
    case 'PLAN_PRC_ORDER':
      if (hasKey('productName') && !raw('productName')) return 'Product Name cannot be blank.';
      return checkPositive('qty', 'PRC Qty');
    case 'CREATE_OUTSOURCE_CHALLAN':
      if (hasKey('vendorName') && !raw('vendorName')) return 'Vendor Name cannot be blank.';
      return checkPositive('challanQty', 'Challan Qty');
    case 'CREATE_FINANCE_VOUCHER_DRAFT': {
      const amtRaw = raw('amount');
      const n = Number(amtRaw);
      if (!amtRaw || !Number.isFinite(n) || n <= 0) {
        return 'Amount must be a positive number.';
      }
      return null;
    }
    case 'SEND_TEAM_CHAT_MESSAGE':
      if (raw('channel').toUpperCase() === 'DIRECT') {
        return 'AI Action Cards can only post to group channels (#GENERAL, #PRODUCTION, #QUALITY, #DISPATCH).';
      }
      if (!raw('messageText')) return 'Message text cannot be blank.';
      return null;
    default:
      return null;
  }
}

export async function executeConfirmedAgentAction(
  action: AgentAction,
  editedPayload: Record<string, unknown>,
  bridge: AiActionContextBridge
): Promise<ActionExecutionOutcome> {
  const type = action.type.trim().toUpperCase();
  const p = { ...(action.payload || {}), ...editedPayload };

  // Non-mutating UI / workspace actions
  switch (type) {
    case 'OPEN_AUTOFIX':
      bridge.setAutoFixOpen(true);
      return { ok: true, message: 'Opened ERP Health & Auto-Fix Scanner.' };

    case 'RUN_AI_SELF_HEAL': {
      if (!bridge.runAiSelfHeal) {
        bridge.setAutoFixOpen(true);
        return { ok: true, message: 'Opened ERP Health & Auto-Fix Scanner.' };
      }
      const res = await bridge.runAiSelfHeal('AI_DOST', { silent: false, retryFailedListeners: true });
      return {
        ok: true,
        message: `AI Self-Heal complete: ${res.summary}`,
      };
    }

    case 'OPEN_EXPLAIN':
      if (action.destination) {
        bridge.setDestination(action.destination);
      }
      bridge.onOpenExplainModal?.(action.destination, action.subSection);
      return { ok: true, message: 'Opened Section & Field Guide.' };

    case 'OPEN_QR_LOOKUP':
      bridge.onOpenQrLookup?.();
      return { ok: true, message: 'Opened Universal QR Lookup.' };

    case 'SWITCH_FY': {
      const fy = strVal(p.financialYear, bridge.financialYear);
      bridge.setFinancialYear(fy);
      bridge.notify(`Financial Year switched to FY ${fy}.`, 'success');
      return { ok: true, message: `Switched active Financial Year to FY ${fy}.` };
    }

    case 'SWITCH_THEME': {
      const raw = strVal(p.themeMode, 'DARK').toUpperCase();
      const mode = raw === 'LIGHT' ? 'LIGHT' : raw === 'SYSTEM' ? 'SYSTEM' : 'DARK';
      bridge.setThemeMode(mode);
      bridge.notify(`Theme updated to ${mode}.`, 'success');
      return { ok: true, message: `Switched theme to ${mode}.` };
    }

    case 'OPEN_PR':
      bridge.setAgentDraftAction({ type: 'OPEN_PR', payload: p });
      bridge.setPurchaseSubSection('PURCHASE_INDENT' as never);
      bridge.setDestination('PURCHASE');
      return { ok: true, message: 'Opened Purchase Indent form pre-filled from AI.' };

    case 'OPEN_PRC':
      bridge.setAgentDraftAction({ type: 'OPEN_PRC', payload: p });
      bridge.setProductionSubSection('SOP_DESK' as never);
      bridge.setDestination('PRODUCTION');
      return { ok: true, message: 'Opened Production SOP Desk pre-filled from AI.' };

    case 'OPEN_OUTSOURCE':
      bridge.setAgentDraftAction({ type: 'OPEN_OUTSOURCE', payload: p });
      bridge.setProductionSubSection('OUTSOURCE' as never);
      bridge.setDestination('PRODUCTION');
      return { ok: true, message: 'Opened Outsource Challan desk.' };

    case 'OPEN_QC':
      bridge.setAgentDraftAction({ type: 'OPEN_QC', payload: p });
      bridge.setDestination('QUALITY_NDT');
      return { ok: true, message: 'Opened Quality & NDT suite.' };

    case 'OPEN_MAINTENANCE':
      bridge.setAgentDraftAction({ type: 'OPEN_MAINTENANCE', payload: p });
      bridge.setDestination('MAINTENANCE');
      return { ok: true, message: 'Opened Maintenance suite.' };

    case 'OPEN_SALES':
      bridge.setAgentDraftAction({ type: 'OPEN_SALES', payload: p });
      bridge.setDestination('SALES');
      return { ok: true, message: 'Opened Sales suite.' };

    case 'NAVIGATE': {
      const dest = action.destination || 'DASHBOARD';
      bridge.setDestination(dest);
      if (dest === 'ITEM_MASTER' && action.subSection) bridge.setItemSubSection(action.subSection as never);
      if (dest === 'PURCHASE' && action.subSection) bridge.setPurchaseSubSection(action.subSection as never);
      if (dest === 'STORE' && action.subSection) bridge.setStoreSubSection(action.subSection as never);
      if (dest === 'PRODUCTION' && action.subSection) bridge.setProductionSubSection(action.subSection as never);
      if (dest === 'OUTSOURCE') bridge.setProductionSubSection('OUTSOURCE' as never);
      return { ok: true, message: `Jumped to ${dest}.` };
    }
  }

  // Strict global + per-module RBAC guard
  const perm = canExecuteAgentAction(type, bridge);
  if (!perm.allowed) {
    return {
      ok: false,
      message: perm.reason,
    };
  }

  // Required-field validation before cloud write
  const validationError = validateAgentActionPayload(type, p);
  if (validationError) {
    return {
      ok: false,
      message: validationError,
    };
  }

  const activeFy = strVal(bridge.financialYear, '26-27');

  try {
    switch (type) {
      case 'CREATE_PURCHASE_INDENT':
      case 'CREATE_RFQ_DRAFT':
      case 'CREATE_PO_DRAFT': {
        const docType =
          type === 'CREATE_RFQ_DRAFT' ? 'RFQ' : type === 'CREATE_PO_DRAFT' ? 'PO' : 'INDENT';
        const prefix = docType === 'RFQ' ? 'RFQ' : docType === 'PO' ? 'PO' : 'IND';
        const docNo = nextDocNo(
          prefix,
          (bridge.purchaseDocs || []).map((d) => d.docNo),
          activeFy
        );
        const itemName = strVal(p.itemName, '2" Class 150 Gate Valve Body');
        const qty = Math.max(1, numVal(p.qty, 10));
        const rate = Math.max(0, numVal(p.rate, 0));
        const subTotal = round2(qty * rate);
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
          null,
          {
            docType,
            docNo,
            docDate: todayIso(),
            deliveryDate: strVal(p.deliveryDate),
            partyName: strVal(p.partyName),
            gstin: '',
            refNo: 'AI-DOST',
            itemName,
            uom: strVal(p.uom, 'NOS'),
            orderQty: qty,
            receiveQty: 0,
            pendingQty: qty,
            rate,
            discount: 0,
            cgstPercent: 0,
            sgstPercent: 0,
            igstPercent: 0,
            tcsAmount: 0,
            tdsAmount: 0,
            roundOff: 0,
            subTotal,
            netAmount: subTotal,
            leadTimeDays: 7,
            moq: 1,
            status: 'PENDING',
            lineItemsText: `${itemName} x ${qty} ${strVal(p.uom, 'NOS')}`,
            remark: strVal(p.remark, 'Drafted via GVPL Dost AI Action Card'),
          },
          'Purchase',
          docNo
        );
        const sub = docType === 'RFQ' ? 'PURCHASE_RFQ' : docType === 'PO' ? 'PURCHASE_ORDER' : 'PURCHASE_INDENT';
        return {
          ok: true,
          docNo,
          jumpDestination: 'PURCHASE',
          jumpSubSection: sub,
          message: `Saved ${docType} ${docNo} (${itemName}, Qty ${qty}) to Purchase.`,
        };
      }

      case 'CREATE_ITEM_DRAFT': {
        const itemName = strVal(p.itemName, 'New Valve Component');
        const itemCode = strVal(
          p.itemCode,
          nextDocNo(
            'GV',
            bridge.items.map((i) => i.itemCode),
            activeFy
          )
        );
        const itemTypeRaw = strVal(p.itemType, 'RAW_MATERIAL').toUpperCase();
        const itemType = (
          ['FINISH_GOODS', 'RAW_MATERIAL', 'SEMI_FINISH', 'CONSUMABLE', 'PACKING_MATERIAL', 'PRODUCT_GROUP'].includes(itemTypeRaw)
            ? itemTypeRaw
            : 'RAW_MATERIAL'
        ) as ItemRecord['itemType'];
        const rawCandidate = {
          itemType,
          itemCode,
          itemName,
          category: strVal(p.category, 'Valve Components'),
          groupName: strVal(p.groupName, 'General'),
          customerName: '',
          enquiryStatus: 'EXISTING',
          materialGrade: strVal(p.materialGrade, 'CF8M'),
          uom: strVal(p.uom, 'NOS'),
          hsnCode: strVal(p.hsnCode, '8481'),
          gstPercent: numVal(p.gstPercent, 18),
          price: numVal(p.price, 0),
          weightKg: numVal(p.weightKg, 0),
          minStockQty: numVal(p.minStockQty, 10),
          stockQty: numVal(p.stockQty, 0),
          wipQty: 0,
          demandQty: 0,
          poQty: 0,
          pendingQcQty: 0,
          mfgStatus: 'ACTIVE',
          makeBrand: 'GVPL',
          packingType: 'Standard',
          bomSummary: '',
          remark: strVal(p.remark, 'Created via GVPL Dost AI Action Card'),
        } as Omit<ItemRecord, 'id' | 'memberUids' | 'createdBy'>;

        const itemCheck = validateAndNormalizeItem({
          raw: rawCandidate,
          existingItems: bridge.items as unknown as ItemRecord[],
          lockStockOnEdit: false,
        });
        if (!itemCheck.isValid) {
          return {
            ok: false,
            message: itemCheck.hardErrors[0] || 'Invalid item data.',
          };
        }
        const normalizedItem = itemCheck.normalized;
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.ITEMS,
          null,
          normalizedItem as unknown as Record<string, unknown>,
          'Item Master',
          normalizedItem.itemCode
        );
        return {
          ok: true,
          docNo: normalizedItem.itemCode,
          jumpDestination: 'ITEM_MASTER',
          jumpSubSection: normalizedItem.itemType,
          message: `Created Item ${normalizedItem.itemName} (${normalizedItem.itemCode}) in Item Master.`,
        };
      }

      case 'UPDATE_ITEM_MIN_STOCK': {
        const itemName = strVal(p.itemName);
        const minQty = Math.max(0, numVal(p.minStockQty, 10));
        const match = bridge.items.find(
          (i) => i.itemName.toLowerCase() === itemName.toLowerCase() || i.itemCode.toLowerCase() === itemName.toLowerCase()
        );
        if (!match) {
          return { ok: false, message: `Item "${itemName}" not found in Item Master. Edit the Item Name to match an existing item.` };
        }
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.ITEMS,
          match.id,
          { minStockQty: minQty },
          'Item Master',
          match.itemName
        );
        return {
          ok: true,
          docNo: match.itemCode || match.itemName,
          jumpDestination: 'ITEM_MASTER',
          message: `Updated Min Stock for ${match.itemName} to ${minQty} ${match.uom}.`,
        };
      }

      case 'CREATE_PARTY_DRAFT': {
        const companyName = strVal(p.companyName, 'New GVPL Partner');
        const partyTypeRaw = strVal(p.partyType, 'SUPPLIER').toUpperCase();
        const partyType = (
          ['CUSTOMER', 'LEAD', 'SUPPLIER', 'VENDOR', 'BOTH'].includes(partyTypeRaw) ? partyTypeRaw : 'SUPPLIER'
        ) as PartyRecord['partyType'];
        const partyCode = strVal(
          p.partyCode,
          nextDocNo(
            'PTY',
            (bridge.parties || []).map((pt) => pt.partyCode),
            activeFy
          )
        );
        const gstin = strVal(p.gstin).toUpperCase();
        const regType = strVal(p.registrationType, gstin ? 'Registered' : 'Unregistered');
        const rawParty = {
          partyType,
          partyCode,
          companyName,
          salesExecutive: '',
          contactPerson: strVal(p.contactPerson),
          designation: '',
          mobile: strVal(p.mobile),
          whatsapp: strVal(p.whatsapp, strVal(p.mobile)),
          email: strVal(p.email),
          gstin,
          pan: '',
          creditDays: numVal(p.creditDays, 30),
          registrationType: regType,
          currency: 'INR',
          distanceKm: 0,
          country: 'India',
          state: strVal(p.state, 'Gujarat'),
          city: strVal(p.city, 'Rajkot'),
          pincode: '',
          address: strVal(p.address),
          extraContacts: '',
          gstDetails: '',
          vendorProcesses: strVal(p.vendorProcesses),
          active: true,
        } as Omit<PartyRecord, 'id' | 'memberUids' | 'createdBy'>;

        const partyCheck = validateAndNormalizeParty({
          raw: rawParty,
          existingParties: bridge.parties || [],
        });
        if (!partyCheck.isValid) {
          return {
            ok: false,
            message: partyCheck.hardErrors[0] || 'Invalid account master data.',
          };
        }
        const normalizedParty = partyCheck.normalized;
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.PARTIES,
          null,
          normalizedParty as unknown as Record<string, unknown>,
          'Account Master',
          normalizedParty.companyName
        );
        return {
          ok: true,
          docNo: normalizedParty.partyCode,
          jumpDestination: 'ACCOUNT_MASTER',
          message: `Saved ${normalizedParty.partyType} ${normalizedParty.companyName} (${normalizedParty.partyCode}) to Account Master.`,
        };
      }

      case 'LOG_STORE_GRN':
      case 'LOG_RM_ISSUE':
      case 'LOG_MANUAL_REJECTION':
      case 'LOG_OUT_CHALLAN': {
        const txnType =
          type === 'LOG_STORE_GRN'
            ? 'GRN'
            : type === 'LOG_RM_ISSUE'
              ? 'RM_ISSUE'
              : type === 'LOG_MANUAL_REJECTION'
                ? 'MANUAL_REJECTION'
                : 'OUT_CHALLAN';
        const prefix =
          txnType === 'GRN'
            ? 'GRN'
            : txnType === 'RM_ISSUE'
              ? 'ISS'
              : txnType === 'MANUAL_REJECTION'
                ? 'REJ'
                : 'OCH';
        const docNo = nextDocNo(
          prefix,
          (bridge.storeTxns || []).map((t) => t.docNo || (t as { txnNo?: string }).txnNo || ''),
          activeFy
        );
        const itemName = strVal(p.itemName, 'Raw Material Item');
        const qty = Math.max(0.01, numVal(p.qty, 10));
        const location = strVal(p.location, 'MAIN-STORE');
        const rack = strVal(p.rack, 'RACK-1');
        const heatBatchNo = strVal(p.heatBatchNo);
        if (txnType === 'RM_ISSUE' || txnType === 'OUT_CHALLAN') {
          const stockError = validateStoreStockIssue({
            txnType,
            entries: [
              {
                itemName,
                qty,
                location,
                rack,
                heatBatchNo,
              },
            ],
            items: (bridge.items || []) as ItemRecord[],
            storeTxns: (bridge.storeTxns || []) as StoreTxnRecord[],
          });
          if (stockError) {
            return {
              ok: false,
              message: stockError,
            };
          }
        }
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          {
            txnType,
            docNo,
            txnDate: todayIso(),
            partyName: strVal(p.partyName),
            poNo: strVal(p.poNo),
            prcNo: strVal(p.prcNo),
            challanInvNo: strVal(p.challanInvNo),
            itemName,
            itemCategory: strVal(p.itemCategory, 'Raw Material'),
            uom: strVal(p.uom, 'NOS'),
            location,
            rack,
            heatBatchNo,
            qty,
            acceptedQty: txnType === 'MANUAL_REJECTION' || txnType === 'GRN' ? 0 : qty,
            rejectedQty: txnType === 'MANUAL_REJECTION' ? qty : 0,
            stockBefore: 0,
            price: numVal(p.price, 0),
            returnable: String(p.returnable || '').toLowerCase() === 'true',
            finalStore: false,
            issuedTo: strVal(p.issuedTo, txnType === 'RM_ISSUE' ? 'Shop Floor' : ''),
            status: txnType === 'GRN' ? 'PENDING_INSPECTION' : 'COMPLETED',
            remark: strVal(p.remark, 'Logged via GVPL Dost AI Action Card'),
          },
          'Store',
          docNo
        );
        return {
          ok: true,
          docNo,
          jumpDestination: 'STORE',
          jumpSubSection: txnType,
          message: `Saved Store ${txnType} ${docNo} (${itemName}, Qty ${qty}).`,
        };
      }

      case 'PLAN_PRC_ORDER': {
        const prcNo = nextDocNo(
          'PRC',
          (bridge.prcOrders || []).map((r) => r.prcNo),
          activeFy
        );
        const batchNo = strVal(
          p.batchNo,
          nextDocNo(
            'BCH',
            (bridge.prcOrders || []).map((r) => r.batchNo),
            activeFy
          )
        );
        const productName = strVal(p.productName, '2" Class 150 Gate Valve');
        const qty = Math.max(1, numVal(p.qty, 10));
        const matchedItem = (bridge.items || []).find(
          (it) => it.itemName.trim().toLowerCase() === productName.trim().toLowerCase()
        );
        const normalizedValveCategory = normalizePrcValveCategory(
          strVal(p.valveCategory),
          matchedItem?.category || '',
          productName
        );
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.PRCS,
          null,
          {
            prcNo,
            prcDate: todayIso(),
            targetDate: strVal(p.targetDate, todayIso()),
            customerName: strVal(p.customerName, 'SELF'),
            soNo: strVal(p.soNo),
            custPoNo: strVal(p.custPoNo),
            productName,
            valveCategory: normalizedValveCategory,
            mfgRoute: normalizedValveCategory === 'CAST' ? 'Fettling -> Machining -> Assembly -> Hydro Test' : 'Forging -> Machining -> Assembly -> Hydro Test',
            batchNo,
            heatNo: strVal(p.heatNo),
            qty,
            completedQty: 0,
            rejectedQty: 0,
            currentStage: 'RM / Forging / Casting Inward',
            pendingQcQty: 0,
            stageStockQty: qty,
            status: 'PLANNING',
            revisionNo: 'R0',
            instruction: strVal(p.instruction, 'Planned via GVPL Dost AI'),
            orderValue: 0,
          },
          'Production',
          prcNo
        );
        return {
          ok: true,
          docNo: prcNo,
          jumpDestination: 'PRODUCTION',
          jumpSubSection: 'SOP_DESK',
          message: `Created Production PRC ${prcNo} for ${productName} (Qty ${qty}).`,
        };
      }

      case 'LOG_PRODUCTION_STAGE': {
        const logNo = nextDocNo('PLOG', [], activeFy);
        const requestedPrcNo = strVal(p.prcNo);
        const prcList = bridge.prcOrders || [];
        const matchedPrc = requestedPrcNo
          ? prcList.find(
              (r) => String(r.prcNo || '').trim().toLowerCase() === requestedPrcNo.toLowerCase()
            )
          : undefined;
        if (!matchedPrc) {
          return {
            ok: false,
            message: requestedPrcNo
              ? `PRC ${requestedPrcNo} not found. Create the PRC first before logging a production stage.`
              : 'Specify a valid PRC number (prcNo) to log a production stage.',
          };
        }
        const prcNo = matchedPrc.prcNo || requestedPrcNo;
        const stageName = strVal(p.stageName, matchedPrc.currentStage || 'Finish Machining');
        const nextStage = strVal(p.nextStage, 'Line Inspection');
        const acceptedQty = Math.max(0, numVal(p.acceptedQty, 10));
        const rejectedQty = Math.max(0, numVal(p.rejectedQty, 0));
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.PROCESS_LOGS,
          null,
          {
            prcId: matchedPrc.id,
            prcNo,
            productName: strVal(p.productName, matchedPrc.productName || ''),
            batchNo: strVal(p.batchNo, matchedPrc.batchNo || ''),
            stageName,
            processFrom: stageName,
            nextStage,
            actionType: 'ACCEPT',
            logDate: todayIso(),
            acceptedQty,
            rejectedQty,
            pendingQty: 0,
            operatorName: strVal(p.operatorName, 'Operator'),
            machineName: strVal(p.machineName, 'CNC-01'),
            remark: strVal(p.remark, 'Logged via GVPL Dost AI'),
          },
          'Production',
          `${prcNo}:${logNo}`
        );
        if (matchedPrc.id) {
          const { id: _id, memberUids: _m, createdBy: _c, ...prcRest } = matchedPrc as typeof matchedPrc & {
            memberUids?: unknown;
            createdBy?: unknown;
          };
          await bridge
            .saveRecord(
              FIRESTORE_COLLECTIONS.PRCS,
              matchedPrc.id,
              {
                ...prcRest,
                currentStage: nextStage || stageName,
                status: String(matchedPrc.status || '').toUpperCase() === 'PLANNING' ? 'IN_PROGRESS' : matchedPrc.status,
              },
              'Production',
              prcNo
            )
            .catch(() => {});
        }
        return {
          ok: true,
          docNo: prcNo,
          jumpDestination: 'PRODUCTION',
          jumpSubSection: 'PRODUCTION_LOG',
          message: `Logged stage ${stageName} on ${prcNo} (OK=${acceptedQty}, Rej=${rejectedQty}).`,
        };
      }

      case 'CREATE_OUTSOURCE_CHALLAN': {
        const challanNo = nextDocNo(
          'OCH',
          (bridge.outsourceChallans || []).map((c) => c.challanNo),
          activeFy
        );
        const challanQty = Math.max(1, numVal(p.challanQty, 10));
        const vendorName = strVal(p.vendorName, 'Jobwork Vendor');
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
          null,
          {
            challanNo,
            challanDate: todayIso(),
            deliveryDate: todayIso(),
            vendorName,
            prcNo: strVal(p.prcNo),
            productName: strVal(p.productName, 'Valve Body'),
            processName: strVal(p.processName, 'VMC Machining'),
            batchNo: strVal(p.batchNo),
            challanQty,
            okQty: 0,
            rejQty: 0,
            wpReturnQty: 0,
            pendingQty: challanQty,
            rate: numVal(p.rate, 0),
            materialWeight: 0,
            materialPrice: 0,
            preProcessCost: 0,
            materialValue: 0,
            transportName: '',
            vehicleNo: '',
            status: 'PENDING',
            remark: strVal(p.remark, 'Created via GVPL Dost AI'),
          },
          'Production',
          challanNo
        );
        return {
          ok: true,
          docNo: challanNo,
          jumpDestination: 'PRODUCTION',
          jumpSubSection: 'OUTSOURCE',
          message: `Created Outsource Challan ${challanNo} for ${vendorName} (Qty ${challanQty}).`,
        };
      }

      case 'LOG_QC_INSPECTION':
      case 'LOG_HYDRO_TEST': {
        const isHydro = type === 'LOG_HYDRO_TEST';
        const reportNo = nextDocNo(
          isHydro ? 'HYD' : 'QC',
          (bridge.qcRecords || []).map((q) => q.reportNo),
          activeFy
        );
        const rawProductName = strVal(p.productName);
        if (!rawProductName) {
          return {
            ok: false,
            message: 'Item / Product name is required. Select a valid item from Item Master before saving QC.',
          };
        }
        const matchedItem = bridge.items.find(
          (i) =>
            i.itemName.trim().toLowerCase() === rawProductName.toLowerCase() ||
            i.itemCode.trim().toLowerCase() === rawProductName.toLowerCase() ||
            i.id === rawProductName
        );
        if (!matchedItem) {
          return {
            ok: false,
            message: `Item "${rawProductName}" was not found in Item Master. Create or select an exact Item Master record before saving QC.`,
          };
        }
        const productName = matchedItem.itemName;
        const uom = matchedItem.uom || 'NOS';

        const inspectedQty = numVal(p.inspectedQty, 0);
        const acceptedQty = numVal(p.acceptedQty, inspectedQty);
        const rejectedQty = numVal(p.rejectedQty, 0);
        const shortQty = numVal(p.shortQty, 0);
        if (!Number.isFinite(inspectedQty) || inspectedQty <= 0) {
          return {
            ok: false,
            message: `Inspected Qty must be greater than 0 ${uom}.`,
          };
        }
        if (acceptedQty < 0 || rejectedQty < 0 || shortQty < 0) {
          return {
            ok: false,
            message: 'Accepted, Rejected, and Short quantities cannot be negative.',
          };
        }

        const rawCat = strVal(p.testCategory, isHydro ? 'HYDRO_PNEUMATIC' : 'LINE_INSPECTION').toUpperCase();
        const normalizedCategory =
          isHydro || rawCat === 'HYDROSTATIC_TEST' || rawCat === 'HYDRO' || rawCat === 'HYDRO_PNEUMATIC'
            ? 'HYDRO_PNEUMATIC'
            : rawCat === 'LINE_QC' || rawCat === 'LINE_INSPECTION'
              ? 'LINE_INSPECTION'
              : ['INWARD_QC', 'FINAL_INSPECTION', 'NDT', 'TP_QC', 'REJECTION_REVIEW', 'PDI', 'SAR', 'IPR', 'VENDOR_INSPECTION', 'GAUGE_STOCK', 'QC_CHALLAN'].includes(rawCat)
                ? rawCat
                : 'LINE_INSPECTION';

        const qtySum =
          normalizedCategory === 'INWARD_QC'
            ? acceptedQty + rejectedQty + shortQty
            : acceptedQty + rejectedQty;
        if (Math.abs(qtySum - inspectedQty) > 0.001) {
          return {
            ok: false,
            message:
              normalizedCategory === 'INWARD_QC'
                ? `Accepted (${acceptedQty}) + Rejected (${rejectedQty}) + Short (${shortQty}) must equal Inspected Qty (${inspectedQty}).`
                : `Accepted (${acceptedQty}) + Rejected (${rejectedQty}) must equal Inspected Qty (${inspectedQty}).`,
          };
        }

        const qcModule =
          normalizedCategory === 'FINAL_INSPECTION'
            ? 'FINAL_INSPECTION'
            : normalizedCategory === 'INWARD_QC'
              ? 'INWARD_QC'
              : normalizedCategory === 'HYDRO_PNEUMATIC' || normalizedCategory === 'NDT'
                ? 'HYDRO_NDT'
                : normalizedCategory === 'TP_QC' || normalizedCategory === 'VENDOR_INSPECTION' || normalizedCategory === 'PDI' || normalizedCategory === 'REJECTION_REVIEW'
                  ? normalizedCategory
                  : 'LINE_QC';

        const prcNo = strVal(p.prcNo);
        const grnNo = strVal(p.grnNo || p.refDocNo);
        const prcList = bridge.prcOrders || [];
        const txnList = bridge.storeTxns || [];
        const existingQc = bridge.qcRecords || [];

        const matchedPrc = prcNo
          ? prcList.find((r) => String(r.prcNo || '').trim().toLowerCase() === prcNo.toLowerCase())
          : undefined;
        const matchedGrn = grnNo
          ? txnList.find(
              (t) => String(t.docNo || (t as { txnNo?: string }).txnNo || '').trim().toLowerCase() === grnNo.toLowerCase()
            )
          : undefined;

        let maxInspectable = 0;
        if (normalizedCategory === 'INWARD_QC' && matchedGrn) {
          const alreadyInspected = existingQc
            .filter(
              (q) =>
                String(q.grnNo || q.refDocNo || '').trim().toLowerCase() === grnNo.toLowerCase() &&
                String(q.productName || '').trim().toLowerCase() === productName.toLowerCase()
            )
            .reduce((s, q) => s + (Number(q.inspectedQty) || 0), 0);
          maxInspectable = Math.max(0, (Number(matchedGrn.qty) || 0) - alreadyInspected);
        } else if (matchedPrc) {
          const prcKey = String(matchedPrc.prcNo || '').trim().toLowerCase();
          const alreadyInspectedPrc = existingQc
            .filter(
              (q) =>
                String(q.prcNo || '').trim().toLowerCase() === prcKey &&
                String(q.productName || '').trim().toLowerCase() === productName.toLowerCase() &&
                (String(q.qcModule || '').toUpperCase() === qcModule.toUpperCase() ||
                  String(q.testCategory || '').toUpperCase() === normalizedCategory.toUpperCase())
            )
            .reduce((s, q) => s + (Number(q.inspectedQty) || 0), 0);
          const baseMax = Math.max(
            0,
            Number(matchedPrc.pendingQcQty || 0),
            Number(matchedPrc.completedQty || 0),
            Number(matchedPrc.qty || 0)
          );
          maxInspectable = Math.max(0, baseMax - alreadyInspectedPrc);
        } else {
          const itemStock = Math.max(0, Number(matchedItem.stockQty) || 0);
          const pendingPrcSum = prcList
            .filter(
              (r) =>
                String(r.productName || '').trim().toLowerCase() === productName.toLowerCase() &&
                String(r.status || '').toUpperCase() !== 'CANCELLED'
            )
            .reduce((s, r) => s + Math.max(0, Number(r.pendingQcQty || 0) || Number(r.completedQty || 0)), 0);
          const pendingGrnSum = txnList
            .filter(
              (t) =>
                String(t.txnType || '').toUpperCase().includes('GRN') &&
                String(t.itemName || '').trim().toLowerCase() === productName.toLowerCase() &&
                String(t.status || '').toUpperCase() !== 'CANCELLED'
            )
            .reduce((s, t) => s + Math.max(0, Number(t.qty || 0)), 0);
          maxInspectable = Math.max(itemStock, pendingPrcSum, pendingGrnSum);
        }

        if (inspectedQty > maxInspectable + 0.001) {
          const matchedGrnDocNo = matchedGrn
            ? matchedGrn.docNo || (matchedGrn as { txnNo?: string }).txnNo || grnNo
            : '';
          const docCtx = matchedGrn
            ? `GRN ${matchedGrnDocNo}`
            : matchedPrc
              ? `PRC ${matchedPrc.prcNo}`
              : 'this item';
          return {
            ok: false,
            message: `Cannot inspect ${inspectedQty} ${uom} — available/pending stock for ${docCtx} (${productName}) is only ${maxInspectable} ${uom}.`,
          };
        }

        const defaultResult = acceptedQty <= 0 && rejectedQty > 0 ? 'FAIL' : 'PASS';
        const resultRaw = strVal(p.result, defaultResult).toUpperCase();
        const result = ['PASS', 'FAIL', 'PENDING', 'HOLD'].includes(resultRaw) ? resultRaw : defaultResult;

        const tabMeta =
          qcModule === 'FINAL_INSPECTION'
            ? { sub: 'FINAL_INSPECTION', cta: 'Open Quality - Final Inspection' }
            : qcModule === 'INWARD_QC'
              ? { sub: 'INWARD_QC', cta: 'Open Quality - Inward QC' }
              : qcModule === 'HYDRO_NDT'
                ? { sub: 'HYDRO_NDT', cta: 'Open Quality - Hydro & NDT' }
                : qcModule === 'PDI'
                  ? { sub: 'PDI', cta: 'Open Quality - PDI' }
                  : qcModule === 'REJECTION_REVIEW'
                    ? { sub: 'REJECTION_REVIEW', cta: 'Open Quality - Rejection Review' }
                    : { sub: 'FINAL_INSPECTION', cta: 'Open Quality - Final Inspection' };

        const defaultInspector = strVal(bridge.activeUserName, 'GVPL QC Engineer');
        const inspectorName = strVal(p.inspectorName, defaultInspector);
        const safeRemarks = strVal(p.remarks, 'Logged via GVPL Dost AI').slice(0, 500);
        const holdTimeSec = Math.max(0, Math.min(86400, Math.round(numVal(p.holdTimeSec, isHydro ? 60 : 0))));
        const shellPressureBar = Math.max(0, Math.min(2000, numVal(p.shellPressureBar, isHydro ? 30 : 0)));
        const seatPressureBar = Math.max(0, Math.min(2000, numVal(p.seatPressureBar, isHydro ? 22 : 0)));
        const pneumaticPressureBar = Math.max(0, Math.min(500, numVal(p.pneumaticPressureBar, 0)));

        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.QC_RECORDS,
          null,
          {
            reportNo,
            inspectionDate: todayIso(),
            prcNo: matchedPrc?.prcNo || prcNo,
            grnNo: matchedGrn ? matchedGrn.docNo || (matchedGrn as { txnNo?: string }).txnNo || grnNo : grnNo,
            refDocNo: (matchedGrn ? matchedGrn.docNo || (matchedGrn as { txnNo?: string }).txnNo || grnNo : grnNo) || matchedPrc?.prcNo || prcNo,
            batchNo: strVal(p.batchNo, matchedPrc?.batchNo || ''),
            heatNo: strVal(p.heatNo, matchedPrc?.heatNo || matchedGrn?.heatBatchNo || ''),
            itemId: matchedItem.id,
            productName,
            customerName: strVal(p.customerName),
            testCategory: normalizedCategory,
            testMethod: isHydro || normalizedCategory === 'HYDRO_PNEUMATIC' ? 'API 598 Hydrostatic' : 'Visual & Dimensional',
            standardSpec: isHydro || normalizedCategory === 'HYDRO_PNEUMATIC' ? 'API 598 / BS EN 12266' : 'GVPL QAP',
            shellPressureBar,
            seatPressureBar,
            pneumaticPressureBar,
            holdTimeSec,
            inspectedQty,
            acceptedQty,
            rejectedQty,
            inspectorName,
            result,
            remarks: safeRemarks,
            qcModule,
            subStatus: result === 'PASS' || result === 'FAIL' ? 'COMPLETED' : 'INPROGRESS',
            detailsJson:
              normalizedCategory === 'INWARD_QC' && shortQty > 0
                ? JSON.stringify({ shortQty, grnId: matchedGrn?.id || '' })
                : matchedGrn?.id
                  ? JSON.stringify({ grnId: matchedGrn.id })
                  : '',
          },
          'Quality & NDT',
          reportNo
        );
        return {
          ok: true,
          docNo: reportNo,
          jumpDestination: 'QUALITY_NDT',
          jumpSubSection: tabMeta.sub,
          ctaLabel: tabMeta.cta,
          message: `Saved ${normalizedCategory === 'HYDRO_PNEUMATIC' ? 'Hydrostatic Test' : 'QC Report'} ${reportNo} (${productName}, Result: ${result}).`,
        };
      }

      case 'LOG_MACHINE_BREAKDOWN':
      case 'SCHEDULE_PM_TASK': {
        const isPm = type === 'SCHEDULE_PM_TASK';
        const logNo = nextDocNo(
          isPm ? 'PM' : 'MNT',
          (bridge.machineDowntime || []).map((m) => m.logNo),
          activeFy
        );
        const machineName = strVal(p.machineName, 'CNC-01');
        const catRaw = strVal(p.category, isPm ? 'PREVENTIVE' : 'MECHANICAL').toUpperCase();
        const category = ['MECHANICAL', 'ELECTRICAL', 'TOOLING', 'POWER', 'PREVENTIVE'].includes(catRaw)
          ? catRaw
          : 'MECHANICAL';
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
          null,
          {
            logNo,
            logDate: todayIso(),
            machineName,
            department: strVal(p.department, 'Machine Shop'),
            category,
            startTime: '09:00',
            endTime: '',
            downtimeMinutes: isPm ? 0 : Math.max(0, numVal(p.downtimeMinutes, 30)),
            reportedBy: 'GVPL Dost AI',
            rootCause: isPm ? '' : strVal(p.rootCause, 'Breakdown reported'),
            actionTaken: strVal(p.actionTaken, ''),
            status: 'OPEN',
            recordType: isPm ? 'PM_PLAN' : 'BREAKDOWN',
            activityName: isPm ? strVal(p.activityName, 'Monthly Spindle & Lube Check') : '',
            frequency: isPm ? strVal(p.frequency, 'MONTHLY') : '',
            dueDate: isPm ? strVal(p.dueDate, todayIso()) : '',
            workflowStage: isPm ? 'PLANNED' : '',
            assignedTo: strVal(p.assignedTo),
            remark: strVal(p.remark, 'Logged via GVPL Dost AI'),
          },
          'Maintenance',
          logNo
        );
        return {
          ok: true,
          docNo: logNo,
          jumpDestination: 'MAINTENANCE',
          message: `Saved ${isPm ? 'PM Task' : 'Breakdown'} ${logNo} for ${machineName}.`,
        };
      }

      case 'CREATE_SALES_ENQUIRY':
      case 'CREATE_QUOTATION_DRAFT': {
        const isQuote = type === 'CREATE_QUOTATION_DRAFT';
        const docType = isQuote ? 'QUOTATION' : 'ENQUIRY';
        const docNo = nextDocNo(
          isQuote ? 'SQ' : 'SE',
          (bridge.salesDocs || []).map((s) => s.docNo),
          activeFy
        );
        const customerName = strVal(p.customerName, 'Valued Customer');
        const summary = strVal(p.itemSummary, 'Industrial Valve Requirement');
        const qty = Math.max(1, numVal(p.qty, 1));
        const rawNet = Math.max(0, numVal(p.netAmount, 0));
        const explicitPrice = Math.max(0, numVal(p.price, numVal(p.rate, 0)));
        const unitPrice = rawNet > 0 ? round2(rawNet / qty) : round2(explicitPrice);
        const netAmount = rawNet > 0 ? round2(rawNet) : round2(qty * unitPrice);
        const gstPercent = Math.max(0, Math.min(100, numVal(p.gstPercent, 18)));
        const uom = strVal(p.uom, 'NOS');
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.SALES_DOCS,
          null,
          {
            docType,
            docNo,
            docDate: todayIso(),
            revNo: '0',
            customerName,
            customerGstin: '',
            currency: 'INR',
            gstType: strVal(p.gstType, 'LOCAL').toUpperCase() === 'INTERSTATE' ? 'INTERSTATE' : 'LOCAL',
            refNo: 'AI-DOST',
            refDate: todayIso(),
            deliveryDate: strVal(p.deliveryDate),
            sourceDocId: '',
            sourceDocNo: '',
            feasibleStatus: 'PENDING',
            status: 'PENDING',
            itemsJson: JSON.stringify([{ itemName: summary, qty, price: unitPrice, gstPercent, uom }]),
            subTotal: netAmount,
            freightAmount: 0,
            packingAmount: 0,
            cgstAmount: 0,
            sgstAmount: 0,
            igstAmount: 0,
            roundOffAmount: 0,
            netAmount,
            termsAndConditions: '',
            approvedBy: '',
            approvedDate: '',
            createdByName: 'GVPL Dost AI',
            updatedByName: 'GVPL Dost AI',
            remark: `${summary}${p.remark ? ` — ${strVal(p.remark)}` : ''}`,
          },
          'Packing & Dispatch',
          docNo
        );
        return {
          ok: true,
          docNo,
          jumpDestination: 'SALES',
          message: `Created ${docType} ${docNo} for ${customerName}.`,
        };
      }

      case 'LOG_CRM_FOLLOWUP':
      case 'LOG_WARRANTY_TICKET': {
        const isWarranty = type === 'LOG_WARRANTY_TICKET';
        const docNo = nextDocNo(
          isWarranty ? 'SRV' : 'CRM',
          (bridge.crmServiceRecords || []).map((c) => c.docNo),
          activeFy
        );
        const customerName = strVal(p.customerName, 'Customer');
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS,
          null,
          {
            recordType: isWarranty ? 'WARRANTY_SERVICE' : 'CRM_FOLLOWUP',
            docNo,
            customerName,
            contactPerson: strVal(p.contactPerson),
            phone: strVal(p.phone),
            quotationNo: strVal(p.quotationNo),
            soNo: strVal(p.soNo),
            valveSerialNo: strVal(p.valveSerialNo),
            productName: strVal(p.productName),
            stage: strVal(p.stage, isWarranty ? 'OPEN_TICKET' : 'FOLLOW_UP'),
            expectedValue: numVal(p.expectedValue, 0),
            followUpDate: strVal(p.followUpDate, todayIso()),
            lastContactDate: todayIso(),
            lostReason: '',
            warrantyStartDate: '',
            warrantyEndDate: '',
            serviceType: isWarranty ? strVal(p.serviceType, 'SITE_SERVICE') : '',
            assignedTo: strVal(p.assignedTo),
            serviceCost: 0,
            status: 'OPEN',
            remark: strVal(p.remark, 'Logged via GVPL Dost AI'),
          },
          'Packing & Dispatch',
          docNo
        );
        return {
          ok: true,
          docNo,
          jumpDestination: 'SALES',
          message: `Saved ${isWarranty ? 'Warranty Ticket' : 'CRM Follow-Up'} ${docNo} for ${customerName}.`,
        };
      }

      case 'LOG_SHIFT_ATTENDANCE': {
        const employeeName = strVal(p.employeeName, 'Operator');
        const statusRaw = strVal(p.status, 'PRESENT').toUpperCase();
        const status = ['PRESENT', 'LATE', 'HALF_DAY', 'ABSENT', 'OVERTIME'].includes(statusRaw) ? statusRaw : 'PRESENT';
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
          null,
          {
            attendanceDate: todayIso(),
            empCode: strVal(p.empCode),
            employeeName,
            department: strVal(p.department, 'Production'),
            shift: strVal(p.shift, 'DAY'),
            checkInTime: '08:30',
            checkOutTime: '',
            overtimeHours: Math.max(0, numVal(p.overtimeHours, 0)),
            machineName: strVal(p.machineName),
            status,
            remark: strVal(p.remark, 'Logged via GVPL Dost AI'),
          },
          'Production',
          `${employeeName} (${status})`
        );
        return {
          ok: true,
          docNo: employeeName,
          jumpDestination: 'OPERATIONS_LOG',
          message: `Saved Shift Attendance for ${employeeName} (${status}).`,
        };
      }

      case 'CREATE_FINANCE_VOUCHER_DRAFT': {
        const voucherType = strVal(p.voucherType, 'PAYMENT').toUpperCase() as FinanceVoucherRecord['voucherType'];
        const existingVouchers = bridge.financeVouchers || [];
        const voucherNo = nextVoucherDocNo(voucherType, activeFy, existingVouchers);
        const amount = round2(numVal(p.amount, 0));
        const voucherDraft: Omit<FinanceVoucherRecord, 'id' | 'memberUids' | 'createdBy'> = {
          voucherNo,
          voucherDate: todayIso(),
          dueDate: strVal(p.dueDate, todayIso()),
          voucherType,
          partyName: strVal(p.partyName, 'Factory Expense'),
          partyGstin: strVal(p.partyGstin),
          partyType: strVal(p.partyType, voucherType === 'RECEIPT' ? 'CUSTOMER' : 'SUPPLIER'),
          gstType: 'CGST_SGST',
          paymentMode: strVal(p.paymentMode, 'BANK') as FinanceVoucherRecord['paymentMode'],
          paymentRef: strVal(p.paymentRef),
          refDocNo: strVal(p.refDocNo, 'AI-DOST'),
          soOrPoNo: strVal(p.soOrPoNo),
          ewayBillNo: '',
          vehicleNo: '',
          transportName: '',
          itemsJson: '[]',
          subTotal: amount,
          freightAmount: 0,
          packingAmount: 0,
          cgstAmount: 0,
          sgstAmount: 0,
          igstAmount: 0,
          tcsAmount: 0,
          tdsAmount: 0,
          roundOffAmount: 0,
          netAmount: amount,
          paidAmount: 0,
          balanceAmount: amount,
          status: 'UNPAID',
          remark: strVal(p.narration, 'Drafted via GVPL Dost AI'),
        };
        const vCheck = validateVoucher({
          voucher: voucherDraft,
          existingVouchers,
          purchaseDocs: (bridge.purchaseDocs || []) as PurchaseDocRecord[],
          storeTxns: (bridge.storeTxns || []) as StoreTxnRecord[],
          isAdmin: bridge.isAdmin,
          strictThreeWay: voucherType === 'PURCHASE_BILL',
        });
        if (!vCheck.isValid) {
          return {
            ok: false,
            message: vCheck.hardErrors[0] || 'Invalid finance voucher data.',
          };
        }
        await bridge.saveRecord(
          FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
          null,
          voucherDraft as unknown as Record<string, unknown>,
          'Accounts & Billing',
          voucherNo
        );
        return {
          ok: true,
          docNo: voucherNo,
          jumpDestination: 'ACCOUNTS_BILLING',
          message: `Saved Draft Voucher ${voucherNo} (INR ${amount.toFixed(2)}).`,
        };
      }

      case 'SEND_TEAM_CHAT_MESSAGE': {
        const rawChan = strVal(p.channel, 'GENERAL').toUpperCase();
        const channel: 'GENERAL' | 'PRODUCTION' | 'QUALITY' | 'DISPATCH' =
          rawChan === 'PRODUCTION' || rawChan === 'QUALITY' || rawChan === 'DISPATCH' ? rawChan : 'GENERAL';
        const priority = strVal(p.priority, 'NORMAL').toUpperCase() === 'URGENT' ? 'URGENT' : 'NORMAL';
        const text = strVal(p.messageText, 'GVPL Dost Update');
        const res = await bridge.sendTeamMessage(channel, text, '', '', priority);
        if (!res.ok) {
          return { ok: false, message: res.error || 'Could not post to Team Chat.' };
        }
        return {
          ok: true,
          docNo: channel,
          jumpDestination: 'TEAM_CHAT',
          message: `Posted message to #${channel} Team Chat.`,
        };
      }

      default:
        return {
          ok: false,
          message: `Unsupported action type "${type}". Use the module form directly.`,
        };
    }
  } catch (err) {
    return {
      ok: false,
      message: err instanceof Error ? err.message : 'Failed to execute AI action.',
    };
  }
}
