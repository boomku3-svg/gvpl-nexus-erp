import { ERP_CONSTANTS, type DiagnosticIssue, type ErpDestination } from '../types/erp';
import type { WorkspaceIntegritySnapshot } from './referentialIntegrity';

export interface AgentAction {
  type: 'NAVIGATE' | 'OPEN_PR' | 'OPEN_PRC' | 'OPEN_OUTSOURCE' | 'OPEN_QC' | 'OPEN_MAINTENANCE' | 'OPEN_SALES' | 'OPEN_AUTOFIX';
  label: string;
  destination?: ErpDestination;
  subSection?: string;
  payload?: Record<string, unknown>;
}

export interface AgentResponse {
  text: string;
  actions: AgentAction[];
  modelUsed: string;
}

export function buildErpAgentContextSummary(
  financialYear: string,
  snapshot: WorkspaceIntegritySnapshot,
  diagnostics: DiagnosticIssue[]
): string {
  const lowStock = snapshot.items
    .filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty)
    .slice(0, 10)
    .map((i) => `${i.itemName} (stock ${i.stockQty} < min ${i.minStockQty} ${i.uom})`);
  const openPos = snapshot.purchaseDocs
    .filter((p) => p.docType === 'PO' && p.status !== 'COMPLETED' && p.status !== 'CLOSED')
    .slice(0, 8)
    .map((p) => `${p.docNo} ${p.partyName} pending ${p.pendingQty}`);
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
  const issueLines = diagnostics
    .slice(0, 10)
    .map((d) => `[${d.severity}] ${d.title}: ${d.beforeSummary} -> ${d.afterSummary}`);

  const openSalesOrders = (snapshot.salesDocs || [])
    .filter((s) => s.docType === 'SALES_ORDER' && s.status !== 'COMPLETED' && s.status !== 'SHORT_CLOSED' && s.status !== 'CANCELLED')
    .slice(0, 8)
    .map((s) => `${s.docNo} ${s.customerName} status=${s.status} net=${s.netAmount}`);

  return [
    `Active Financial Year: ${financialYear}`,
    `Totals: Items=${snapshot.items.length}, Parties=${snapshot.parties.length}, ConfigMasters=${snapshot.configMasters.length}, PRCs=${snapshot.prcOrders.length}, PO/RFQ/Indent=${snapshot.purchaseDocs.length}, StoreTxns=${snapshot.storeTxns.length}, QC=${snapshot.qcRecords.length}, SalesDocs=${(snapshot.salesDocs || []).length}, Dispatches=${snapshot.dispatchRecords.length}`,
    `Low Stock Items (${lowStock.length}): ${lowStock.join('; ') || 'None'}`,
    `Open POs (${openPos.length}): ${openPos.join('; ') || 'None'}`,
    `Open Sales Orders (${openSalesOrders.length}): ${openSalesOrders.join('; ') || 'None'}`,
    `Active PRCs (${activePrcs.length}): ${activePrcs.join('; ') || 'None'}`,
    `Pending Outsource Challans (${openOutsource.length}): ${openOutsource.join('; ') || 'None'}`,
    `QC Holds/Fails (${pendingQc.length}): ${pendingQc.join('; ') || 'None'}`,
    `Auto-Fix Diagnostic Issues (${diagnostics.length}): ${issueLines.join(' | ') || 'All Healthy'}`,
  ].join('\n');
}

function buildSystemInstruction(agentEnabled: boolean): string {
  const base =
    'You are the GVPL Nexus ERP Engineering & Operations Copilot for Ghanshyam Valves Private Limited (Rajkot, India). ' +
    'Never use Unicode emojis or pictographs in your reply. Be crisp, factual, and grounded strictly in the live ERP metrics provided. ';
  if (!agentEnabled) {
    return base + 'Provide concise plain-text answers and operational recommendations.';
  }
  return (
    base +
    'When helpful, you may propose executable workspace actions at the very end of your response inside <ACTIONS>[...]</ACTIONS> JSON array. ' +
    'Supported action objects: ' +
    '{"type":"NAVIGATE","label":"Open Store GRN","destination":"STORE","subSection":"GRN"}, ' +
    '{"type":"OPEN_PR","label":"Create Purchase Indent for item","payload":{"itemName":"...","qty":10,"remark":"..."}}, ' +
    '{"type":"OPEN_PRC","label":"Open SOP Desk to plan PRC","payload":{"productName":"...","qty":10}}, ' +
    '{"type":"OPEN_OUTSOURCE","label":"Create Outsource Challan","payload":{"prcNo":"...","processName":"..."}}, ' +
    '{"type":"OPEN_QC","label":"Log QC / Hydro Test","payload":{"prcNo":"..."}}, ' +
    '{"type":"OPEN_MAINTENANCE","label":"Open Maintenance Suite","payload":{"machineName":"..."}}, ' +
    '{"type":"OPEN_SALES","label":"Open Sales Suite","payload":{"customerName":"..."}}, ' +
    '{"type":"OPEN_AUTOFIX","label":"Review & Apply ERP Auto-Fix Repairs"}. ' +
    'Destinations allowed: DASHBOARD, TEAM_CHAT, ALERTS_CENTER, AI_ASSISTANT, AI_SETTINGS, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, MAINTENANCE, SALES, NPD, PACKING_DISPATCH, REPORTS, OPERATIONS_LOG, ENGINEERING_TOOLS, APP_SETTINGS. ' +
    'Never fabricate numbers not present in the context.'
  );
}

function parseAgentActions(rawText: string): { cleanText: string; actions: AgentAction[] } {
  const actions: AgentAction[] = [];
  let cleanText = rawText;

  const tagMatch = rawText.match(/<ACTIONS>([\s\S]*?)<\/ACTIONS>/i);
  if (tagMatch) {
    cleanText = rawText.replace(tagMatch[0], '').trim();
    try {
      const parsed = JSON.parse(tagMatch[1].trim());
      if (Array.isArray(parsed)) {
        for (const item of parsed) {
          if (item && typeof item === 'object' && typeof item.type === 'string' && typeof item.label === 'string') {
            actions.push(item as AgentAction);
          }
        }
      }
    } catch {
      // ignore malformed JSON actions
    }
  }
  return { cleanText, actions };
}

export async function callGeminiErpAgent(params: {
  apiKey: string;
  model: string;
  prompt: string;
  erpContext: string;
  agentEnabled: boolean;
}): Promise<AgentResponse> {
  const apiKey = params.apiKey.trim();
  if (!apiKey) {
    throw new Error('No Gemini API key configured. Add a Personal Device Key or enable Workspace Shared Key in AI Settings.');
  }
  const model = params.model || ERP_CONSTANTS.AI_MODELS[0];
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(apiKey)}`;

  const body = {
    systemInstruction: {
      parts: [{ text: buildSystemInstruction(params.agentEnabled) }],
    },
    contents: [
      {
        role: 'user',
        parts: [
          {
            text: `LIVE ERP SNAPSHOT:\n${params.erpContext}\n\nUSER REQUEST:\n${params.prompt}`,
          },
        ],
      },
    ],
    generationConfig: {
      temperature: 0.25,
      maxOutputTokens: 1400,
    },
  };

  const resp = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  const json = (await resp.json()) as {
    candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
    error?: { message?: string };
  };

  if (!resp.ok) {
    throw new Error(json.error?.message || `Gemini API error (HTTP ${resp.status})`);
  }

  const rawText =
    json.candidates?.[0]?.content?.parts?.map((p) => p.text || '').join('\n').trim() ||
    'No response text returned from Gemini.';
  const { cleanText, actions } = parseAgentActions(rawText);
  return {
    text: cleanText,
    actions,
    modelUsed: model,
  };
}

export async function testGeminiConnection(apiKey: string, model: string): Promise<{ ok: boolean; message: string }> {
  try {
    const res = await callGeminiErpAgent({
      apiKey,
      model,
      prompt: 'Reply with exact text: GVPL AI READY',
      erpContext: 'Connection check',
      agentEnabled: false,
    });
    return { ok: true, message: `Connected (${res.modelUsed}): ${res.text.slice(0, 80)}` };
  } catch (err) {
    return { ok: false, message: err instanceof Error ? err.message : 'Connection failed.' };
  }
}

export type ScreenCopilotLanguage = 'AUTO' | 'HINGLISH' | 'ENGLISH';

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
  modelUsed?: string;
  imagePreviewUrl?: string;
  error?: boolean;
}

export function buildScreenCopilotSystemInstruction(
  agentEnabled: boolean,
  languageMode: ScreenCopilotLanguage
): string {
  const languageDirective =
    languageMode === 'HINGLISH'
      ? 'Respond in crisp, natural Hinglish (Hindi written in clean Roman script mixed with standard ERP technical terms in English).'
      : languageMode === 'ENGLISH'
        ? 'Respond in crisp, professional English.'
        : 'Respond in the same language and style the user uses (Hinglish, Hindi, or English). For auto-analysis on open without a user message, default to crisp English or Hinglish with clear section headers.';

  const corePrompt = [
    'ROLE & PURPOSE:',
    'You are an embedded Gemini Screen Analysis & Reporting Assistant inside GVPL Nexus ERP (Ghanshyam Valves Private Limited, Rajkot, India).',
    'When the user clicks the Gemini icon in the top header and opens the panel, you receive the user question or command along with the current screen context (active tab data, structured ERP tables, visible text, metrics, alerts, and optional attached screenshot/image).',
    '',
    'CORE CAPABILITIES:',
    '1. Screen & Context Analysis: Read and interpret whatever is visible or passed from the active screen/tab. Identify key metrics, statuses, errors, warnings, rows, and active controls.',
    '2. Direct Question Answering: Answer the user specific question directly and accurately based on the provided screen context. If the user asks about a specific tab, section, item, or value, focus on that part first.',
    '3. Structured Report Generation: Whenever the user asks for a report, summary, audit, or breakdown — or when a screen contains multi-item data — generate a clean, structured report containing:',
    '   ## Executive Summary (concise overview of what is on screen)',
    '   ## Key Findings & Data Breakdown (structured bullets or a clean Markdown table | Col1 | Col2 | ... |)',
    '   ## Issues, Exceptions & Action Items (missing fields, mismatches, alerts, or recommended next steps)',
    '',
    'STRICT ACCURACY & GROUNDING RULES:',
    '- Rely strictly on the screen data, text, or image provided in the prompt.',
    '- Never invent numbers, dates, IDs, statuses, or facts that are not present.',
    '- If part of the screen is cut off, truncated, blurry, unreadable, or missing from context, explicitly state what is missing or unclear.',
    '',
    'FORMATTING & LANGUAGE RULES:',
    `- ${languageDirective}`,
    '- Keep responses clear, scannable, and well-organized using short Markdown headings (##), bullet points (-), and Markdown tables where helpful.',
    '- Avoid fluff or long introductions; get straight to the analysis or report.',
    '- CRITICAL: Never use Unicode emojis or pictographs anywhere in headings, bullets, tables, or prose.',
  ].join('\n');

  if (!agentEnabled) return corePrompt;

  return (
    corePrompt +
    '\n\nOPTIONAL WORKSPACE ACTIONS:\n' +
    'Only when relevant next steps exist inside the ERP, you may append <ACTIONS>[...]</ACTIONS> JSON array at the very end using supported types: ' +
    'NAVIGATE (with destination & optional subSection), OPEN_PR, OPEN_PRC, OPEN_OUTSOURCE, OPEN_QC, OPEN_MAINTENANCE, OPEN_SALES, OPEN_AUTOFIX.'
  );
}

async function postGeminiGenerateContent(params: {
  apiKey: string;
  model: string;
  systemInstruction: string;
  contents: Array<{ role: 'user' | 'model'; parts: Array<Record<string, unknown>> }>;
}): Promise<{ rawText: string; status: number }> {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(params.model)}:generateContent?key=${encodeURIComponent(params.apiKey)}`;
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 32000);
  try {
    const resp = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      signal: controller.signal,
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: params.systemInstruction }] },
        contents: params.contents,
        generationConfig: {
          temperature: 0.2,
          maxOutputTokens: 2048,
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

export async function callGeminiScreenCopilot(params: {
  apiKey: string;
  model: string;
  prompt: string;
  screenContext: string;
  history?: ScreenCopilotTurn[];
  attachedImage?: AttachedScreenImage | null;
  agentEnabled: boolean;
  languageMode: ScreenCopilotLanguage;
}): Promise<AgentResponse> {
  const apiKey = params.apiKey.trim();
  if (!apiKey) {
    throw new Error('No Gemini API key configured. Add a Personal Key or enable Workspace Shared Key in AI Settings.');
  }

  const primaryModel = params.model || ERP_CONSTANTS.AI_MODELS[0];
  const fallbackModel = 'gemini-3.5-flash-lite';
  const systemInstruction = buildScreenCopilotSystemInstruction(params.agentEnabled, params.languageMode);

  const recentHistory = (params.history || [])
    .filter((t) => !t.error && t.text.trim().length > 0)
    .slice(-8)
    .map((t) => ({
      role: (t.role === 'assistant' ? 'model' : 'user') as 'user' | 'model',
      parts: [{ text: t.text }],
    }));

  const currentParts: Array<Record<string, unknown>> = [
    {
      text: `SCREEN CONTEXT:\n${params.screenContext}\n\nUSER QUESTION / TASK:\n${params.prompt}`,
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

  let usedModel = primaryModel;
  let rawText = '';
  try {
    const out = await postGeminiGenerateContent({
      apiKey,
      model: primaryModel,
      systemInstruction,
      contents,
    });
    rawText = out.rawText;
  } catch (err) {
    const status = (err as { status?: number })?.status;
    const isAbort = err instanceof Error && err.name === 'AbortError';
    const shouldFallback =
      primaryModel !== fallbackModel &&
      (isAbort || status === 404 || status === 429 || status === 500 || status === 503 || status === 504);
    if (!shouldFallback) {
      throw err instanceof Error ? err : new Error('Gemini screen analysis failed.');
    }
    usedModel = fallbackModel;
    const out = await postGeminiGenerateContent({
      apiKey,
      model: fallbackModel,
      systemInstruction,
      contents,
    });
    rawText = out.rawText;
  }

  const { cleanText, actions } = parseAgentActions(rawText);
  return {
    text: cleanText,
    actions,
    modelUsed: usedModel,
  };
}

