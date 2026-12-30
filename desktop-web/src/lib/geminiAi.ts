import { ERP_CONSTANTS, type AiLearningRuleRecord, type DiagnosticIssue, type ErpDestination } from '../types/erp';
import {
  buildAllGuidesCompactReference,
  type AiHumorLevel,
  type AiPersonaVibe,
} from '../data/aiKnowledgeCatalog';
import type { WorkspaceIntegritySnapshot } from './referentialIntegrity';
import {
  buildLearningMemoryPromptBlock,
  generateOfflineBrainReply,
} from './aiLearningMemory';
import { buildModelFallbackChain, validateApiKeyFormat } from './aiSettingsEngine';

export type AgentActionType =
  | 'NAVIGATE'
  | 'OPEN_EXPLAIN'
  | 'OPEN_QR_LOOKUP'
  | 'SWITCH_FY'
  | 'SWITCH_THEME'
  | 'OPEN_PR'
  | 'OPEN_PRC'
  | 'OPEN_OUTSOURCE'
  | 'OPEN_QC'
  | 'OPEN_MAINTENANCE'
  | 'OPEN_SALES'
  | 'OPEN_AUTOFIX'
  | 'RUN_AI_SELF_HEAL'
  | 'CREATE_PURCHASE_INDENT'
  | 'CREATE_RFQ_DRAFT'
  | 'CREATE_PO_DRAFT'
  | 'CREATE_ITEM_DRAFT'
  | 'UPDATE_ITEM_MIN_STOCK'
  | 'CREATE_PARTY_DRAFT'
  | 'LOG_STORE_GRN'
  | 'LOG_RM_ISSUE'
  | 'LOG_MANUAL_REJECTION'
  | 'LOG_OUT_CHALLAN'
  | 'PLAN_PRC_ORDER'
  | 'LOG_PRODUCTION_STAGE'
  | 'CREATE_OUTSOURCE_CHALLAN'
  | 'LOG_QC_INSPECTION'
  | 'LOG_HYDRO_TEST'
  | 'LOG_MACHINE_BREAKDOWN'
  | 'SCHEDULE_PM_TASK'
  | 'CREATE_SALES_ENQUIRY'
  | 'CREATE_QUOTATION_DRAFT'
  | 'LOG_CRM_FOLLOWUP'
  | 'LOG_WARRANTY_TICKET'
  | 'LOG_SHIFT_ATTENDANCE'
  | 'CREATE_FINANCE_VOUCHER_DRAFT'
  | 'SEND_TEAM_CHAT_MESSAGE';

export interface AgentAction {
  id?: string;
  type: AgentActionType | string;
  label: string;
  description?: string;
  destination?: ErpDestination;
  subSection?: string;
  payload?: Record<string, unknown>;
  requiresWrite?: boolean;
  status?: 'PENDING' | 'EXECUTING' | 'EXECUTED' | 'FAILED';
  resultNote?: string;
}

export interface AgentResponse {
  text: string;
  actions: AgentAction[];
  followUps: string[];
  modelUsed: string;
  isFallbackOffline?: boolean;
  fallbackReason?: string;
  modelsAttempted?: string[];
}

export type ScreenCopilotLanguage =
  | 'AUTO'
  | 'ENGLISH'
  | 'HINDI'
  | 'HINGLISH'
  | 'GUJARATI'
  | 'MARATHI'
  | 'TAMIL';

export interface AttachedScreenImage {
  mimeType: string;
  dataBase64: string;
  name?: string;
}

export interface ScreenCopilotTurn {
  id: string;
  role: 'user' | 'assistant';
  text: string;
  screenTitle?: string;
  questionAsked?: string;
  actions?: AgentAction[];
  followUps?: string[];
  modelUsed?: string;
  isFallbackOffline?: boolean;
  fallbackReason?: string;
  feedback?: 'UP' | 'DOWN';
  imagePreviewUrl?: string;
  error?: boolean;
  reasoningContent?: string;
  isStreaming?: boolean;
  providerUsed?: 'DEFAULT' | 'NVIDIA_NEMOTRON' | 'OPENROUTER';
}

export interface DostPersonaOptions {
  vibe: AiPersonaVibe;
  humorLevel: AiHumorLevel;
  languageMode?: ScreenCopilotLanguage;
}

const WRITE_ACTION_TYPES = new Set<string>([
  'CREATE_PURCHASE_INDENT',
  'CREATE_RFQ_DRAFT',
  'CREATE_PO_DRAFT',
  'CREATE_ITEM_DRAFT',
  'UPDATE_ITEM_MIN_STOCK',
  'CREATE_PARTY_DRAFT',
  'LOG_STORE_GRN',
  'LOG_RM_ISSUE',
  'LOG_MANUAL_REJECTION',
  'LOG_OUT_CHALLAN',
  'PLAN_PRC_ORDER',
  'LOG_PRODUCTION_STAGE',
  'CREATE_OUTSOURCE_CHALLAN',
  'LOG_QC_INSPECTION',
  'LOG_HYDRO_TEST',
  'LOG_MACHINE_BREAKDOWN',
  'SCHEDULE_PM_TASK',
  'CREATE_SALES_ENQUIRY',
  'CREATE_QUOTATION_DRAFT',
  'LOG_CRM_FOLLOWUP',
  'LOG_WARRANTY_TICKET',
  'LOG_SHIFT_ATTENDANCE',
  'CREATE_FINANCE_VOUCHER_DRAFT',
  'SEND_TEAM_CHAT_MESSAGE',
]);

export function isWriteActionType(type: string): boolean {
  return WRITE_ACTION_TYPES.has(type.toUpperCase());
}

export function buildErpAgentContextSummary(
  financialYear: string,
  snapshot: WorkspaceIntegritySnapshot,
  diagnostics: DiagnosticIssue[]
): string {
  const lowStock = snapshot.items
    .filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty)
    .slice(0, 12)
    .map((i) => `${i.itemName} (stock ${i.stockQty} < min ${i.minStockQty} ${i.uom})`);
  const openPos = snapshot.purchaseDocs
    .filter((p) => p.docType === 'PO' && p.status !== 'COMPLETED' && p.status !== 'CLOSED')
    .slice(0, 8)
    .map((p) => `${p.docNo} ${p.partyName} item=${p.itemName} pending=${p.pendingQty}`);
  const activePrcs = snapshot.prcOrders
    .filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED')
    .slice(0, 10)
    .map((p) => `${p.prcNo} ${p.productName} stage=${p.currentStage} qty=${p.qty} done=${p.completedQty}`);
  const pendingQc = snapshot.qcRecords
    .filter((q) => q.result === 'FAIL' || q.result === 'HOLD')
    .slice(0, 6)
    .map((q) => `${q.reportNo} ${q.productName} ${q.result}`);
  const openOutsource = snapshot.outsourceChallans
    .filter((o) => o.status === 'PENDING')
    .slice(0, 8)
    .map((o) => `${o.challanNo} ${o.vendorName} ${o.processName} pend=${o.pendingQty}`);
  const openBreakdowns = snapshot.machineDowntime
    .filter((m) => m.status !== 'RESOLVED')
    .slice(0, 6)
    .map((m) => `${m.logNo} ${m.machineName} (${m.recordType || 'BREAKDOWN'}) ${m.status}`);
  const issueLines = diagnostics
    .slice(0, 10)
    .map((d) => `[${d.severity}] ${d.title}: ${d.beforeSummary} -> ${d.afterSummary}`);
  const openSalesOrders = (snapshot.salesDocs || [])
    .filter((s) => s.docType === 'SALES_ORDER' && s.status !== 'COMPLETED' && s.status !== 'SHORT_CLOSED' && s.status !== 'CANCELLED')
    .slice(0, 8)
    .map((s) => `${s.docNo} ${s.customerName} status=${s.status} due=${s.deliveryDate || '-'} net=${s.netAmount}`);

  return [
    `Active Financial Year: ${financialYear}`,
    `Totals: Items=${snapshot.items.length}, Parties=${snapshot.parties.length}, ConfigMasters=${snapshot.configMasters.length}, Employees=${snapshot.employees.length}, PRCs=${snapshot.prcOrders.length}, PO/RFQ/Indent=${snapshot.purchaseDocs.length}, StoreTxns=${snapshot.storeTxns.length}, QC=${snapshot.qcRecords.length}, SalesDocs=${(snapshot.salesDocs || []).length}, Dispatches=${snapshot.dispatchRecords.length}, Downtime/PM=${snapshot.machineDowntime.length}`,
    `Low Stock Items (${lowStock.length}): ${lowStock.join('; ') || 'None'}`,
    `Open POs (${openPos.length}): ${openPos.join('; ') || 'None'}`,
    `Open Sales Orders (${openSalesOrders.length}): ${openSalesOrders.join('; ') || 'None'}`,
    `Active PRCs (${activePrcs.length}): ${activePrcs.join('; ') || 'None'}`,
    `Pending Outsource Challans (${openOutsource.length}): ${openOutsource.join('; ') || 'None'}`,
    `QC Holds/Fails (${pendingQc.length}): ${pendingQc.join('; ') || 'None'}`,
    `Open Machine Breakdowns/PM (${openBreakdowns.length}): ${openBreakdowns.join('; ') || 'None'}`,
    `Auto-Fix Diagnostic Issues (${diagnostics.length}): ${issueLines.join(' | ') || 'All Healthy'}`,
  ].join('\n');
}

export function buildLanguageDirective(lang: ScreenCopilotLanguage = 'AUTO'): string {
  switch (lang) {
    case 'ENGLISH':
      return "OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply 100% in clear, fluent English. Do NOT use Hindi, Hinglish, regional filler phrases (like 'Arre Boss', 'Bhai', 'karein', 'batao'), or non-English sentences.";
    case 'HINDI':
      return 'OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply 100% in clean, simple Hindi (Devanagari script), keeping only essential GVPL ERP codes, numbers, and button names in English.';
    case 'HINGLISH':
      return 'OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply in crisp, natural Hinglish (Hindi written in clean Roman script mixed with standard GVPL ERP terms).';
    case 'GUJARATI':
      return 'OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply 100% in clear, natural Gujarati (Gujarati script), keeping only essential GVPL ERP codes, numbers, and button names in English.';
    case 'MARATHI':
      return 'OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply 100% in clear, natural Marathi (Devanagari script), keeping only essential GVPL ERP codes, numbers, and button names in English.';
    case 'TAMIL':
      return 'OUTPUT LANGUAGE LOCK (HIGHEST PRIORITY): Reply 100% in clear, natural Tamil (Tamil script), keeping only essential GVPL ERP codes, numbers, and button names in English.';
    case 'AUTO':
    default:
      return "OUTPUT LANGUAGE: Match the language of the user's latest prompt clearly (reply in English if the user asks in English, or Hindi/Hinglish/Gujarati/Marathi/Tamil if the user writes in that language).";
  }
}

export function buildTurnOverrideHeader(persona: DostPersonaOptions): string {
  const humorRule =
    persona.humorLevel === 'OFF'
      ? 'Zero jokes, zero casual slang (Strict)'
      : persona.humorLevel === 'SUBTLE'
        ? 'Light polite warmth, stay crisp (Subtle)'
        : 'Light factory wit allowed (Playful)';
  return [
    '[ACTIVE OUTPUT SETTINGS — STRICT IMMEDIATE OVERRIDE]',
    `- Conversation Style: ${persona.vibe}`,
    `- Humor / Strictness: ${persona.humorLevel} (${humorRule})`,
    `- Output Language: ${persona.languageMode || 'AUTO'}`,
    'CRITICAL: Ignore tone/language patterns from earlier turns if these active settings changed. Follow these settings strictly starting from the very first word.',
  ].join('\n');
}

function resolveTemperature(persona: DostPersonaOptions): number {
  if (persona.humorLevel === 'OFF' || persona.vibe === 'EXECUTIVE') return 0.15;
  if (persona.vibe === 'FUNNY_DOST' && persona.humorLevel === 'PLAYFUL') return 0.45;
  return 0.25;
}

function buildPersonaDirective(opts: DostPersonaOptions): string {
  const humorNote =
    opts.humorLevel === 'OFF'
      ? 'STRICT PROFESSIONAL TONE: Zero jokes, zero banter, zero casual slang (no "Arre Boss", no "Bhai", no nicknames). Be direct, structured, and factual.'
      : opts.humorLevel === 'SUBTLE'
        ? 'TONE: Warm, polite, and clear with at most one subtle smile—never sacrifice clarity or brevity for jokes.'
        : 'TONE: Warm, witty, and approachable with light manufacturing humor where natural, while keeping every number 100% accurate.';

  const vibeNote =
    opts.vibe === 'EXECUTIVE'
      ? 'CONVERSATION STYLE — BOSS BRIEF (EXECUTIVE): Lead directly with KPIs, operational risks, variances, ROI impact, and prioritized action items. Be concise and structured.'
      : opts.vibe === 'SIMPLE_HINDI'
        ? 'CONVERSATION STYLE — EASY GUIDE: Explain workflows in simple, respectful, everyday step-by-step words so shop-floor staff understand immediately without heavy jargon.'
        : 'CONVERSATION STYLE — GVPL DOST: Explain confusing ERP steps like a sharp, helpful senior factory colleague sitting right beside the user.';

  const langOverride = buildLanguageDirective(opts.languageMode || 'AUTO');

  return [
    'IDENTITY & PERSONALITY:',
    'You are "GVPL Dost" — the AI Engineering, Operations & Guide Companion inside GVPL Nexus ERP for Ghanshyam Valves Private Limited (Padavala, Rajkot, India).',
    vibeNote,
    humorNote,
    langOverride,
    'CONFLICT RESOLUTION: The Output Language Lock and Humor Strictness strictly override all default habits, sample prompt phrasing, and earlier conversation turns.',
    'STRICT RULE: NEVER use Unicode emojis or pictographs anywhere in your reply (no smiley faces, no stars, no rockets). Express clarity purely through words and clean Markdown.',
  ].join('\n');
}

const ACTION_SCHEMA_DOCS = `
EXECUTABLE ACTION PREVIEW CARDS (User gets an editable 1-click Confirm Card — NEVER claim data is already saved before user confirms!):
When the user wants to DO something, fix something, create a record, log an entry, switch screen/settings, or explain a module, append at the VERY END inside <ACTIONS>[...]</ACTIONS> a valid JSON array of action objects:
Supported types & payload keys:
- {"type":"NAVIGATE","label":"Open Store GRN","destination":"STORE","subSection":"GRN"}
- {"type":"OPEN_EXPLAIN","label":"Open Step-by-Step Section Guide","destination":"PRODUCTION","subSection":"SOP_DESK"}
- {"type":"OPEN_QR_LOOKUP","label":"Open Thermal QR Lookup"}
- {"type":"SWITCH_FY","label":"Switch to FY 26-27","payload":{"financialYear":"26-27"}}
- {"type":"SWITCH_THEME","label":"Switch Dark/Light Mode","payload":{"themeMode":"DARK"}}
- {"type":"OPEN_AUTOFIX","label":"Review & Apply ERP Auto-Fix Repairs"}
- {"type":"RUN_AI_SELF_HEAL","label":"Run AI Self-Heal (Safe Auto-Repair & Sync Recovery)"}
- {"type":"CREATE_PURCHASE_INDENT","label":"Draft Purchase Indent","description":"Creates Indent in Purchase","payload":{"itemName":"...","qty":25,"uom":"NOS","deliveryDate":"2026-04-30","remark":"..."}}
- {"type":"CREATE_RFQ_DRAFT","label":"Draft Vendor RFQ","payload":{"partyName":"...","itemName":"...","qty":20,"uom":"NOS","remark":"..."}}
- {"type":"CREATE_PO_DRAFT","label":"Draft Purchase Order","payload":{"partyName":"...","itemName":"...","qty":20,"uom":"NOS","rate":0,"deliveryDate":"","remark":"..."}}
- {"type":"CREATE_ITEM_DRAFT","label":"Create Item Master Entry","payload":{"itemName":"...","itemCode":"...","itemType":"RAW_MATERIAL","materialGrade":"CF8M","uom":"NOS","hsnCode":"8481","minStockQty":10,"price":0}}
- {"type":"UPDATE_ITEM_MIN_STOCK","label":"Update Item Min Stock","payload":{"itemName":"...","minStockQty":25}}
- {"type":"CREATE_PARTY_DRAFT","label":"Add Supplier / Customer","payload":{"companyName":"...","partyType":"SUPPLIER","city":"Rajkot","state":"Gujarat","gstin":"","mobile":"","creditDays":30}}
- {"type":"LOG_STORE_GRN","label":"Log Store GRN Entry","payload":{"partyName":"...","poNo":"","itemName":"...","qty":10,"uom":"NOS","location":"MAIN-STORE","heatBatchNo":"","challanInvNo":"","remark":"..."}}
- {"type":"LOG_RM_ISSUE","label":"Log Store RM/SF Issue","payload":{"itemName":"...","qty":10,"uom":"NOS","prcNo":"","location":"MAIN-STORE","heatBatchNo":"","issuedTo":"Shop Floor","remark":"..."}}
- {"type":"LOG_MANUAL_REJECTION","label":"Log Store Manual Rejection","payload":{"itemName":"...","qty":2,"uom":"NOS","location":"HOLD-BAY","heatBatchNo":"","remark":"..."}}
- {"type":"LOG_OUT_CHALLAN","label":"Create Store Out Challan","payload":{"partyName":"...","itemName":"...","qty":5,"uom":"NOS","returnable":"true","remark":"..."}}
- {"type":"PLAN_PRC_ORDER","label":"Plan Production PRC","payload":{"productName":"...","qty":10,"customerName":"SELF","soNo":"","batchNo":"","heatNo":"","targetDate":"","instruction":"..."}}
- {"type":"LOG_PRODUCTION_STAGE","label":"Log PRC Stage Progress","payload":{"prcNo":"...","stageName":"Finish Machining","acceptedQty":10,"rejectedQty":0,"operatorName":"","machineName":"","remark":"..."}}
- {"type":"CREATE_OUTSOURCE_CHALLAN","label":"Create Outsource Jobwork Challan","payload":{"prcNo":"...","vendorName":"...","processName":"VMC Machining","challanQty":10,"rate":0,"remark":"..."}}
- {"type":"LOG_QC_INSPECTION","label":"Log QC / NDT Inspection","payload":{"productName":"...","prcNo":"","batchNo":"","heatNo":"","inspectedQty":10,"acceptedQty":10,"rejectedQty":0,"result":"PASS","testCategory":"LINE_INSPECTION","inspectorName":"","remarks":"..."}}
- {"type":"LOG_HYDRO_TEST","label":"Log Hydrostatic Shell & Seat Test","payload":{"productName":"...","prcNo":"","heatNo":"","shellPressureBar":30,"seatPressureBar":22,"holdTimeSec":60,"inspectedQty":5,"acceptedQty":5,"rejectedQty":0,"result":"PASS","remarks":"..."}}
- {"type":"LOG_MACHINE_BREAKDOWN","label":"Log Machine Breakdown","payload":{"machineName":"...","department":"Machine Shop","category":"MECHANICAL","downtimeMinutes":45,"rootCause":"...","actionTaken":"...","status":"OPEN"}}
- {"type":"SCHEDULE_PM_TASK","label":"Schedule Preventive Maintenance","payload":{"machineName":"...","activityName":"...","frequency":"MONTHLY","dueDate":"","assignedTo":"","remark":"..."}}
- {"type":"CREATE_SALES_ENQUIRY","label":"Log Sales Enquiry (SE)","payload":{"customerName":"...","itemSummary":"...","qty":10,"deliveryDate":"","remark":"..."}}
- {"type":"CREATE_QUOTATION_DRAFT","label":"Draft Sales Quotation (SQ)","payload":{"customerName":"...","itemSummary":"...","netAmount":0,"gstType":"LOCAL","remark":"..."}}
- {"type":"LOG_CRM_FOLLOWUP","label":"Log CRM Follow-Up","payload":{"customerName":"...","quotationNo":"","stage":"FOLLOW_UP","followUpDate":"","expectedValue":0,"remark":"..."}}
- {"type":"LOG_WARRANTY_TICKET","label":"Log Service / Warranty Ticket","payload":{"customerName":"...","productName":"...","valveSerialNo":"","serviceType":"SITE_SERVICE","assignedTo":"","remark":"..."}}
- {"type":"LOG_SHIFT_ATTENDANCE","label":"Log Shift Attendance","payload":{"employeeName":"...","department":"Production","shift":"DAY","status":"PRESENT","overtimeHours":0,"machineName":"","remark":"..."}}
- {"type":"CREATE_FINANCE_VOUCHER_DRAFT","label":"Draft Finance / Expense Voucher","payload":{"voucherType":"EXPENSE","partyName":"...","amount":0,"paymentMode":"BANK","narration":"..."}}
- {"type":"SEND_TEAM_CHAT_MESSAGE","label":"Draft Team Chat Post","payload":{"channel":"PRODUCTION","priority":"NORMAL","messageText":"..."}}

OPTIONAL FOLLOW-UP SUGGESTIONS:
Right after <ACTIONS> (or at the end if no actions), you may optionally include <FOLLOWUPS>["Short question 1","Short question 2"]</FOLLOWUPS> with 2 helpful next questions matching the active Output Language.

Destinations allowed for NAVIGATE / OPEN_EXPLAIN:
DASHBOARD, TEAM_CHAT, ALERTS_CENTER, AI_ASSISTANT, AI_SETTINGS, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, MAINTENANCE, SALES, ACCOUNTS_BILLING, NPD, PACKING_DISPATCH, REPORTS, OPERATIONS_LOG, ENGINEERING_TOOLS, APP_SETTINGS.
`;

export function buildSystemInstruction(
  agentEnabled: boolean,
  persona: DostPersonaOptions,
  learningMemoryBlock = ''
): string {
  const personaText = buildPersonaDirective(persona);
  const guideMap = buildAllGuidesCompactReference();
  const base = [
    personaText,
    learningMemoryBlock ? `\n${learningMemoryBlock}` : '',
    '',
    'HOW TO GUIDE & EXPLAIN:',
    '- If the user seems confused or asks what to do, how a flow works, "explain", or "guideline", break it down in simple numbered steps with practical shop-floor examples in the active Output Language.',
    '- Below is the complete ERP module map so you can guide users to ANY feature across all 23 modules:',
    guideMap,
    '',
    'STRICT GROUNDING:',
    '- Always cite exact metrics, item names, PRCs, POs, or numbers from LIVE ERP SNAPSHOT only. Never invent fake numbers.',
    '- Use clean Markdown headings (##), bullets (-), and Markdown tables (| Col | ... |) when reporting.',
  ]
    .filter((line) => line !== undefined)
    .join('\n');

  if (!agentEnabled) {
    return base + '\nProvide clear, friendly guidance without action tags.';
  }
  return base + '\n\n' + ACTION_SCHEMA_DOCS;
}

export function buildScreenCopilotSystemInstruction(
  agentEnabled: boolean,
  languageMode: ScreenCopilotLanguage,
  persona: DostPersonaOptions = { vibe: 'FUNNY_DOST', humorLevel: 'PLAYFUL', languageMode },
  learningMemoryBlock = ''
): string {
  const effectivePersona: DostPersonaOptions = { ...persona, languageMode };
  const personaText = buildPersonaDirective(effectivePersona);
  const guideMap = buildAllGuidesCompactReference();
  const leadHeading =
    effectivePersona.vibe === 'EXECUTIVE' || effectivePersona.humorLevel === 'OFF'
      ? '## Executive Summary'
      : '## Dost Quick Take';

  const corePrompt = [
    personaText,
    learningMemoryBlock ? `\n${learningMemoryBlock}` : '',
    '',
    'EMBEDDED SCREEN & WORKFLOW COPILOT MISSION:',
    '1. Screen & Live Data Audit: Read the active screen context, visible viewport text, alerts, and any attached image/slip/photo carefully.',
    '2. Step-by-Step Section Guideline: Whenever the user asks about a button, column, GST rule, Heat No, Hydro test, or workflow, provide a clear step-by-step guide strictly honoring the active Conversation Style, Humor Level, and Output Language.',
    '3. Photo / Slip-to-ERP Extraction: If an image of a challan, handwritten slip, MTC, invoice, or defective casting is attached, extract every readable field (Party, Item, Qty, Heat No, Invoice No, Amount, Defect) into a clean Markdown table AND propose the matching Action Preview Card so the user can save with 1 click!',
    '4. Structured Reports: When summarizing data or auditing a screen, organize clearly with:',
    `   ${leadHeading}`,
    '   ## Key Findings & Breakdown (use clean Markdown tables | Col1 | Col2 | ... |)',
    '   ## Next Steps & Mistake Watch',
    '',
    'AVAILABLE ERP MODULES MAP:',
    guideMap,
    '',
    'STRICT ACCURACY:',
    '- Rely strictly on provided screen data, tables, or attached photos. Never fabricate doc numbers or quantities.',
    '- If something in a photo is blurry or missing from screen context, clearly tell the user what to fill in the Action Card.',
  ].join('\n');

  if (!agentEnabled) return corePrompt;

  return corePrompt + '\n\n' + ACTION_SCHEMA_DOCS;
}

export function parseAgentPayload(rawText: string): {
  cleanText: string;
  actions: AgentAction[];
  followUps: string[];
} {
  const actions: AgentAction[] = [];
  const followUps: string[] = [];
  let cleanText = rawText;

  const followMatch = cleanText.match(/<FOLLOWUPS>([\s\S]*?)<\/FOLLOWUPS>/i);
  if (followMatch) {
    cleanText = cleanText.replace(followMatch[0], '').trim();
    try {
      const arr = JSON.parse(followMatch[1].trim());
      if (Array.isArray(arr)) {
        for (const item of arr) {
          if (typeof item === 'string' && item.trim()) {
            followUps.push(item.trim().slice(0, 120));
          }
        }
      }
    } catch {
      // ignore malformed follow-up JSON
    }
  }

  const tagMatch = cleanText.match(/<ACTIONS>([\s\S]*?)<\/ACTIONS>/i);
  if (tagMatch) {
    cleanText = cleanText.replace(tagMatch[0], '').trim();
    try {
      const parsed = JSON.parse(tagMatch[1].trim());
      if (Array.isArray(parsed)) {
        parsed.forEach((item, idx) => {
          if (item && typeof item === 'object' && typeof item.type === 'string' && typeof item.label === 'string') {
            const typeUpper = item.type.trim().toUpperCase();
            actions.push({
              id: `act_${Date.now()}_${idx}`,
              type: typeUpper,
              label: item.label.trim(),
              description: typeof item.description === 'string' ? item.description.trim() : undefined,
              destination: item.destination as ErpDestination | undefined,
              subSection: typeof item.subSection === 'string' ? item.subSection.trim() : undefined,
              payload:
                item.payload && typeof item.payload === 'object'
                  ? (item.payload as Record<string, unknown>)
                  : {},
              requiresWrite: isWriteActionType(typeUpper),
              status: 'PENDING',
            });
          }
        });
      }
    } catch {
      // ignore malformed JSON actions
    }
  }

  // Also strip unclosed trailing tags if output hit max tokens mid-tag
  cleanText = cleanText
    .replace(/<ACTIONS>[\s\S]*$/i, '')
    .replace(/<FOLLOWUPS>[\s\S]*$/i, '')
    .trim();

  return { cleanText, actions, followUps };
}

async function postGeminiGenerateContent(params: {
  apiKey: string;
  model: string;
  systemInstruction: string;
  contents: Array<{ role: 'user' | 'model'; parts: Array<Record<string, unknown>> }>;
  temperature?: number;
  maxOutputTokens?: number;
}): Promise<{ rawText: string; status: number }> {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(params.model)}:generateContent`;
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 35000);
  try {
    const resp = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'x-goog-api-key': params.apiKey,
      },
      signal: controller.signal,
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: params.systemInstruction }] },
        contents: params.contents,
        generationConfig: {
          temperature: params.temperature ?? 0.35,
          maxOutputTokens: params.maxOutputTokens ?? 2400,
        },
      }),
    });
    const json = (await resp.json()) as {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      error?: { message?: string };
    };
    if (!resp.ok) {
      const msg = json.error?.message || `Gemini API error (HTTP ${resp.status})`;
      const err = new Error(msg) as Error & { status?: number };
      err.status = resp.status;
      throw err;
    }
    const rawText =
      json.candidates?.[0]?.content?.parts?.map((p) => p.text || '').join('\n').trim() ||
      'No response text returned from Gemini.';
    return { rawText, status: resp.status };
  } finally {
    window.clearTimeout(timer);
  }
}

function sleepMs(ms: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

function buildFallbackModelChain(primaryModel: string): string[] {
  return buildModelFallbackChain(primaryModel);
}

function isRetryableGeminiError(err: unknown): boolean {
  const status = (err as { status?: number })?.status;
  if (status && [404, 408, 429, 500, 502, 503, 504].includes(status)) return true;
  if (err instanceof Error) {
    if (err.name === 'AbortError' || err.name === 'TypeError') return true;
    const msg = err.message.toLowerCase();
    if (
      msg.includes('high demand') ||
      msg.includes('rate limit') ||
      msg.includes('quota') ||
      msg.includes('temporarily') ||
      msg.includes('overloaded') ||
      msg.includes('timeout') ||
      msg.includes('network') ||
      msg.includes('failed to fetch')
    ) {
      return true;
    }
  }
  return false;
}

function sanitizeHistoryForPersona(
  history: Array<{ role: 'user' | 'assistant'; text: string; error?: boolean; isFallbackOffline?: boolean }>,
  persona: DostPersonaOptions
): Array<{ role: 'user' | 'model'; parts: Array<Record<string, unknown>> }> {
  const isStrictFormal =
    persona.vibe === 'EXECUTIVE' ||
    persona.humorLevel === 'OFF' ||
    (persona.languageMode && persona.languageMode !== 'AUTO');

  const cleanTurns = history
    .filter((t) => !t.error && t.text.trim().length > 0)
    .slice(-8)
    .filter((t) => {
      // Prevent earlier playful/Hinglish assistant replies from overriding a strict English/Executive shift
      if (isStrictFormal && t.role === 'assistant') {
        const lower = t.text.toLowerCase();
        if (lower.includes('arre boss') || lower.includes('dost quick take')) {
          return false;
        }
      }
      return true;
    });

  return cleanTurns.map((t) => ({
    role: (t.role === 'assistant' ? 'model' : 'user') as 'user' | 'model',
    parts: [{ text: t.text }],
  }));
}

async function callWithFallback(params: {
  apiKey: string;
  model: string;
  systemInstruction: string;
  contents: Array<{ role: 'user' | 'model'; parts: Array<Record<string, unknown>> }>;
  temperature?: number;
  maxOutputTokens?: number;
}): Promise<{ rawText: string; modelUsed: string; modelsAttempted: string[] }> {
  const chain = buildFallbackModelChain(params.model);
  const attempted: string[] = [];
  let lastErr: Error = new Error('All Gemini models are currently busy.');

  for (let i = 0; i < chain.length; i += 1) {
    const candidate = chain[i];
    attempted.push(candidate);
    for (let attempt = 0; attempt < 2; attempt += 1) {
      try {
        const out = await postGeminiGenerateContent({ ...params, model: candidate });
        return { rawText: out.rawText, modelUsed: candidate, modelsAttempted: attempted };
      } catch (err) {
        lastErr = err instanceof Error ? err : new Error('Gemini request failed.');
        if (!isRetryableGeminiError(err)) {
          throw lastErr;
        }
        if (attempt === 0) {
          const jitter = 220 + Math.floor(Math.random() * 180);
          await sleepMs(jitter * (i + 1));
        }
      }
    }
  }
  const enriched = new Error(lastErr.message) as Error & { modelsAttempted?: string[] };
  enriched.modelsAttempted = attempted;
  throw enriched;
}

export interface OfflineFallbackContext {
  destination?: ErpDestination;
  screenTitle?: string;
  snapshot?: WorkspaceIntegritySnapshot;
  diagnostics?: DiagnosticIssue[];
  learningRules?: AiLearningRuleRecord[];
}

export async function callGeminiErpAgent(params: {
  apiKey: string;
  model: string;
  prompt: string;
  erpContext: string;
  history?: Array<{ role: 'user' | 'assistant'; text: string; error?: boolean; isFallbackOffline?: boolean }>;
  agentEnabled: boolean;
  persona?: DostPersonaOptions;
  learningRules?: AiLearningRuleRecord[];
  offlineContext?: OfflineFallbackContext;
  allowOfflineFallback?: boolean;
  extraSystemInstruction?: string;
}): Promise<AgentResponse> {
  const persona: DostPersonaOptions = params.persona || {
    vibe: 'FUNNY_DOST',
    humorLevel: 'PLAYFUL',
    languageMode: 'AUTO',
  };
  const allowOffline = params.allowOfflineFallback !== false && Boolean(params.offlineContext);
  const apiKey = params.apiKey.trim();

  if (!apiKey) {
    if (allowOffline && params.offlineContext) {
      return generateOfflineBrainReply({
        prompt: params.prompt,
        destination: params.offlineContext.destination,
        screenTitle: params.offlineContext.screenTitle,
        snapshot: params.offlineContext.snapshot,
        diagnostics: params.offlineContext.diagnostics,
        persona,
        learningRules: params.learningRules || params.offlineContext.learningRules,
        fallbackReason: 'Local Offline ERP Brain active (no cloud API key configured)',
      });
    }
    throw new Error('No Gemini API key configured. Add a Personal Device Key or enable Workspace Shared Key in AI Settings.');
  }

  const learningMemoryBlock = buildLearningMemoryPromptBlock(
    params.learningRules || params.offlineContext?.learningRules || [],
    params.offlineContext?.destination
  );
  const recentHistory = sanitizeHistoryForPersona(params.history || [], persona);
  const overrideHeader = buildTurnOverrideHeader(persona);
  const contents = [
    ...recentHistory,
    {
      role: 'user' as const,
      parts: [{ text: `${overrideHeader}\n\nLIVE ERP SNAPSHOT:\n${params.erpContext}\n\nUSER REQUEST:\n${params.prompt}` }],
    },
  ];

  try {
    const baseSys = buildSystemInstruction(params.agentEnabled, persona, learningMemoryBlock);
    const fullSys = params.extraSystemInstruction?.trim()
      ? `${baseSys}\n\n${params.extraSystemInstruction.trim()}`
      : baseSys;
    const { rawText, modelUsed, modelsAttempted } = await callWithFallback({
      apiKey,
      model: params.model,
      systemInstruction: fullSys,
      contents,
      temperature: resolveTemperature(persona),
      maxOutputTokens: 2400,
    });

    const { cleanText, actions, followUps } = parseAgentPayload(rawText);
    return {
      text: cleanText,
      actions,
      followUps,
      modelUsed,
      modelsAttempted,
    };
  } catch (err) {
    if (allowOffline && params.offlineContext) {
      const reason = err instanceof Error ? err.message : 'Cloud model temporarily busy';
      return generateOfflineBrainReply({
        prompt: params.prompt,
        destination: params.offlineContext.destination,
        screenTitle: params.offlineContext.screenTitle,
        snapshot: params.offlineContext.snapshot,
        diagnostics: params.offlineContext.diagnostics,
        persona,
        learningRules: params.learningRules || params.offlineContext.learningRules,
        fallbackReason: `Cloud busy (${reason.slice(0, 90)}) — answered locally from live ERP data`,
      });
    }
    throw err instanceof Error ? err : new Error('Gemini request failed.');
  }
}

export async function testGeminiConnection(
  apiKey: string,
  model: string
): Promise<{ ok: boolean; message: string; latencyMs: number; modelUsed?: string }> {
  const cleanKey = apiKey.trim();
  const check = validateApiKeyFormat(cleanKey);
  if (check.isBlank) {
    return { ok: false, message: 'Enter a Gemini API key first.', latencyMs: 0 };
  }
  if (!check.isValid) {
    return { ok: false, message: check.message || 'Invalid API key format.', latencyMs: 0 };
  }
  const start = performance.now();
  try {
    const { rawText, modelUsed } = await callWithFallback({
      apiKey: cleanKey,
      model,
      systemInstruction: 'You are a connectivity check for GVPL Nexus ERP. Reply briefly without emojis.',
      contents: [{ role: 'user', parts: [{ text: 'Reply with exact text: GVPL DOST AI READY' }] }],
      temperature: 0,
      maxOutputTokens: 48,
    });
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    return {
      ok: true,
      message: `Connected (${modelUsed}) in ${latencyMs} ms: ${rawText.slice(0, 80)}`,
      latencyMs,
      modelUsed,
    };
  } catch (err) {
    const latencyMs = Math.max(0, Math.round(performance.now() - start));
    return {
      ok: false,
      message: err instanceof Error ? err.message : 'Connection failed.',
      latencyMs,
    };
  }
}

export async function callGeminiScreenCopilot(params: {
  apiKey: string;
  model: string;
  prompt: string;
  screenContext: string;
  history?: ScreenCopilotTurn[];
  attachedImage?: AttachedScreenImage | null;
  agentEnabled: boolean;
  languageMode: ScreenCopilotLanguage;
  persona?: DostPersonaOptions;
  learningRules?: AiLearningRuleRecord[];
  offlineContext?: OfflineFallbackContext;
  allowOfflineFallback?: boolean;
}): Promise<AgentResponse> {
  const persona: DostPersonaOptions = params.persona
    ? { ...params.persona, languageMode: params.languageMode }
    : {
        vibe: 'FUNNY_DOST',
        humorLevel: 'PLAYFUL',
        languageMode: params.languageMode,
      };
  const allowOffline = params.allowOfflineFallback !== false && Boolean(params.offlineContext);
  const apiKey = params.apiKey.trim();

  if (!apiKey) {
    if (allowOffline && params.offlineContext) {
      return generateOfflineBrainReply({
        prompt: params.prompt,
        destination: params.offlineContext.destination,
        screenTitle: params.offlineContext.screenTitle,
        snapshot: params.offlineContext.snapshot,
        diagnostics: params.offlineContext.diagnostics,
        persona,
        learningRules: params.learningRules || params.offlineContext.learningRules,
        fallbackReason: 'Local Offline ERP Brain active (add Gemini key anytime for vision & deep chat)',
      });
    }
    throw new Error('No Gemini API key configured. Add a Personal Key or enable Workspace Shared Key in AI Settings.');
  }

  const learningMemoryBlock = buildLearningMemoryPromptBlock(
    params.learningRules || params.offlineContext?.learningRules || [],
    params.offlineContext?.destination
  );
  const systemInstruction = buildScreenCopilotSystemInstruction(
    params.agentEnabled,
    params.languageMode,
    persona,
    learningMemoryBlock
  );
  const overrideHeader = buildTurnOverrideHeader(persona);
  const recentHistory = sanitizeHistoryForPersona(params.history || [], persona);

  const currentParts: Array<Record<string, unknown>> = [
    {
      text: `${overrideHeader}\n\nSCREEN CONTEXT:\n${params.screenContext}\n\nUSER QUESTION / TASK:\n${params.prompt}`,
    },
  ];
  if (params.attachedImage?.dataBase64) {
    currentParts.push({
      inlineData: {
        mimeType: params.attachedImage.mimeType || 'image/jpeg',
        data: params.attachedImage.dataBase64,
      },
    });
  }

  const contents = [...recentHistory, { role: 'user' as const, parts: currentParts }];

  try {
    const { rawText, modelUsed, modelsAttempted } = await callWithFallback({
      apiKey,
      model: params.model,
      systemInstruction,
      contents,
      temperature: resolveTemperature(persona),
      maxOutputTokens: 2400,
    });

    const { cleanText, actions, followUps } = parseAgentPayload(rawText);
    return {
      text: cleanText,
      actions,
      followUps,
      modelUsed,
      modelsAttempted,
    };
  } catch (err) {
    if (allowOffline && params.offlineContext) {
      const reason = err instanceof Error ? err.message : 'Cloud model temporarily busy';
      return generateOfflineBrainReply({
        prompt: params.prompt,
        destination: params.offlineContext.destination,
        screenTitle: params.offlineContext.screenTitle,
        snapshot: params.offlineContext.snapshot,
        diagnostics: params.offlineContext.diagnostics,
        persona,
        learningRules: params.learningRules || params.offlineContext.learningRules,
        fallbackReason: `Cloud busy (${reason.slice(0, 90)}) — served by Offline ERP Brain`,
      });
    }
    throw err instanceof Error ? err : new Error('Gemini Screen Copilot failed.');
  }
}

export async function translateAiText(params: {
  apiKey: string;
  model: string;
  text: string;
  target: Exclude<ScreenCopilotLanguage, 'AUTO'>;
}): Promise<string> {
  const apiKey = params.apiKey.trim();
  if (!apiKey) {
    throw new Error('No Gemini API key configured.');
  }
  const targetDesc =
    params.target === 'ENGLISH'
      ? 'crisp, professional business English (preserving all tables, numbers, and doc IDs verbatim)'
      : params.target === 'HINDI'
        ? 'simple, clear everyday Hindi in Devanagari (preserving technical ERP codes, numbers, and tables verbatim)'
        : params.target === 'GUJARATI'
          ? 'simple, clear everyday Gujarati in Gujarati script (preserving technical ERP codes, numbers, and tables verbatim)'
          : params.target === 'MARATHI'
            ? 'simple, clear everyday Marathi in Devanagari script (preserving technical ERP codes, numbers, and tables verbatim)'
            : params.target === 'TAMIL'
              ? 'simple, clear everyday Tamil in Tamil script (preserving technical ERP codes, numbers, and tables verbatim)'
              : 'friendly, crisp Hinglish (Roman script Hindi + English ERP terms, preserving all numbers verbatim)';

  const { rawText } = await callWithFallback({
    apiKey,
    model: params.model,
    systemInstruction:
      'You are a precise industrial ERP translator for GVPL Nexus ERP. Never use Unicode emojis. Keep all numbers, part codes, and Markdown tables 100% intact.',
    contents: [
      {
        role: 'user',
        parts: [{ text: `Translate/rewrite this into ${targetDesc}:\n\n${params.text}` }],
      },
    ],
    temperature: 0.2,
    maxOutputTokens: 2048,
  });

  return rawText.trim();
}
