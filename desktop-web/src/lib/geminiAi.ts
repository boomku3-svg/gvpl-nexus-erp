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
