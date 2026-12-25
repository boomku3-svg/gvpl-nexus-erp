import type {
  AiLearningRuleRecord,
  DiagnosticIssue,
  ErpDestination,
} from '../types/erp';
import type { WorkspaceIntegritySnapshot } from './referentialIntegrity';
import type {
  AgentAction,
  AgentResponse,
  DostPersonaOptions,
  ScreenCopilotLanguage,
} from './geminiAi';

const LEARNING_CACHE_KEY = 'gvpl_ai_learning_memory_v1';

export type ErpRemarkDomain = 'QC' | 'STORE_GRN' | 'REJECTION' | 'DISPATCH' | 'VENDOR';

export function loadCachedLearningRules(): AiLearningRuleRecord[] {
  if (typeof window === 'undefined') return [];
  try {
    const raw = window.localStorage.getItem(LEARNING_CACHE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as AiLearningRuleRecord[]) : [];
  } catch {
    return [];
  }
}

export function saveCachedLearningRules(rules: AiLearningRuleRecord[]): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(LEARNING_CACHE_KEY, JSON.stringify(rules.slice(0, 120)));
  } catch {
    // ignore storage quota
  }
}

export function mergeLearningRules(
  cloudRules: AiLearningRuleRecord[],
  cachedRules: AiLearningRuleRecord[]
): AiLearningRuleRecord[] {
  const byId = new Map<string, AiLearningRuleRecord>();
  cachedRules.forEach((r) => {
    if (r?.id) byId.set(r.id, r);
  });
  cloudRules.forEach((r) => {
    if (r?.id) byId.set(r.id, r);
  });
  return Array.from(byId.values());
}

export function buildLearningMemoryPromptBlock(
  rules: AiLearningRuleRecord[],
  activeDestination?: ErpDestination | string
): string {
  const active = rules
    .filter((r) => r.enabled && r.recordType === 'RULE' && r.instruction.trim())
    .sort((a, b) => (b.helpfulCount || 0) - (a.helpfulCount || 0))
    .filter(
      (r) =>
        !r.moduleScope ||
        r.moduleScope === 'ALL' ||
        !activeDestination ||
        r.moduleScope.toUpperCase() === String(activeDestination).toUpperCase()
    )
    .slice(0, 14);

  if (active.length === 0) return '';

  const lines = active.map(
    (r, idx) =>
      `${idx + 1}. [${r.category}${r.moduleScope ? ` | ${r.moduleScope}` : ''}] ${r.title}: ${r.instruction}`
  );
  return [
    'LEARNED WORKSPACE RULES & PLANT SOP MEMORY (ALWAYS APPLY WHEN RELEVANT):',
    ...lines,
  ].join('\n');
}

export function detectRemarkVoiceIntent(prompt: string): {
  isRemarkRequest: boolean;
  wantsSpeech: boolean;
  domain: ErpRemarkDomain;
} {
  const q = prompt.toLowerCase();
  const isRemarkRequest =
    /\b(remark|remarks|note|comment|narration|summary note|tippani)\b/.test(q) ||
    q.includes('remark') ||
    q.includes('लिख') ||
    q.includes('बोल');
  const wantsSpeech =
    /\b(bol|bolna|bolke|speak|voice|read|aloud|sunao|audio)\b/.test(q) ||
    q.includes('bol na') ||
    q.includes('बोल');

  let domain: ErpRemarkDomain = 'STORE_GRN';
  if (/(qc|hydro|ndt|inspection|api\s*598|mtc|ibr|shell|seat|test)/.test(q)) {
    domain = 'QC';
  } else if (/(reject|rework|scrap|fail|hold|ncr|capa)/.test(q)) {
    domain = 'REJECTION';
  } else if (/(dispatch|challan|dc|packing|invoice|lr|vehicle)/.test(q)) {
    domain = 'DISPATCH';
  } else if (/(vendor|supplier|po|follow\s*up|indent|rfq|outsource)/.test(q)) {
    domain = 'VENDOR';
  } else if (/(store|grn|stock|rm|issue|inward|inventory)/.test(q)) {
    domain = 'STORE_GRN';
  }
  return { isRemarkRequest, wantsSpeech, domain };
}

function resolveEffectiveLanguage(
  languageMode: ScreenCopilotLanguage | undefined,
  persona: DostPersonaOptions,
  prompt: string
): Exclude<ScreenCopilotLanguage, 'AUTO'> {
  if (languageMode && languageMode !== 'AUTO') return languageMode;
  if (/[\u0A80-\u0AFF]/.test(prompt)) return 'GUJARATI';
  if (/[\u0B80-\u0BFF]/.test(prompt)) return 'TAMIL';
  if (/[\u0900-\u097F]/.test(prompt)) return 'HINDI';
  if (persona.vibe === 'EXECUTIVE') return 'ENGLISH';
  if (persona.vibe === 'SIMPLE_HINDI') return 'HINDI';
  if (/\b(kya|hai|he|karo|batao|kaun|kitna|bol|sunao|samjhao|chahiye|nahi)\b/i.test(prompt)) {
    return 'HINGLISH';
  }
  return 'ENGLISH';
}

function remarkLabelsForLang(
  lang: Exclude<ScreenCopilotLanguage, 'AUTO'>,
  strictFormal: boolean
): {
  header: string;
  remarkTitle: string;
  metricsTitle: string;
  actionsTitle: string;
  voiceReadyNote: string;
} {
  switch (lang) {
    case 'HINDI':
      return {
        header: strictFormal ? '## कार्यकारिणी सारांश (ऑफ़लाइन ERP ब्रेन)' : '## लाइव फैक्ट्री रिपोर्ट (ऑफ़लाइन ब्रेन)',
        remarkTitle: '## तैयार ERP रिमार्क (कॉपी और आवाज़ के लिए)',
        metricsTitle: '## मुख्य आंकड़े और विश्लेषण',
        actionsTitle: '## अगले कदम',
        voiceReadyNote: 'यह रिमार्क साफ़ पढ़ने और तुरंत आवाज़ (TTS) प्लेबैक के लिए तैयार है।',
      };
    case 'GUJARATI':
      return {
        header: '## લાઇવ ERP સારાંશ (ઓફલાઇન બ્રેઇન)',
        remarkTitle: '## તૈયાર ERP રિમાર્ક',
        metricsTitle: '## મુખ્ય આંકડા',
        actionsTitle: '## આગળના પગલાં',
        voiceReadyNote: 'આ રિમાર્ક કોપી અને વૉઇસ પ્લેબેક માટે તૈયાર છે.',
      };
    case 'MARATHI':
      return {
        header: '## थेट ERP सारांश (ऑफलाइन ब्रेन)',
        remarkTitle: '## तयार ERP रिमार्क',
        metricsTitle: '## मुख्य आकडेवारी',
        actionsTitle: '## पुढील पावले',
        voiceReadyNote: 'हा रिमार्क कॉपी आणि व्हॉइस प्लेबॅकसाठी तयार आहे.',
      };
    case 'TAMIL':
      return {
        header: '## நேரடி ERP சுருக்கம் (ஆஃப்லைன் மூளை)',
        remarkTitle: '## தயார் செய்யப்பட்ட ERP குறிப்பு',
        metricsTitle: '## முக்கிய அளவுகள்',
        actionsTitle: '## அடுத்த நடவடிக்கைகள்',
        voiceReadyNote: 'இந்த குறிப்பு நகலெடுக்கவும் குரல் வாசிப்பிற்கும் தயாராக உள்ளது.',
      };
    case 'HINGLISH':
      return {
        header: strictFormal ? '## Executive Summary (Offline ERP Brain)' : '## Live Plant Summary (Offline ERP Brain)',
        remarkTitle: '## Ready-to-Use ERP Remark',
        metricsTitle: '## Key Numbers & Findings',
        actionsTitle: '## Recommended Next Steps',
        voiceReadyNote: 'Yeh remark copy aur voice readout dono ke liye ready hai.',
      };
    case 'ENGLISH':
    default:
      return {
        header: '## Executive Summary (Offline ERP Brain)',
        remarkTitle: '## Ready-to-Use ERP Remark',
        metricsTitle: '## Live Inventory & Operations Breakdown',
        actionsTitle: '## Recommended Next Actions',
        voiceReadyNote: 'Structured for instant copy and clear Text-to-Speech readout.',
      };
  }
}

export function buildLocalErpRemark(params: {
  domain: ErpRemarkDomain;
  language: Exclude<ScreenCopilotLanguage, 'AUTO'>;
  persona: DostPersonaOptions;
  snapshot?: WorkspaceIntegritySnapshot;
  screenTitle?: string;
}): { title: string; remarkText: string; actions: AgentAction[] } {
  const s = params.snapshot;
  const zeroStock = s ? s.items.filter((i) => i.stockQty <= 0).length : 0;
  const lowStock = s ? s.items.filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty).length : 0;
  const qcFails = s ? s.qcRecords.filter((q) => q.result === 'FAIL' || q.result === 'HOLD').length : 0;
  const pendingOut = s ? s.outsourceChallans.filter((o) => o.status === 'PENDING').length : 0;
  const pendingGrn = s ? s.storeTxns.filter((t) => t.txnType === 'GRN' && t.status === 'PENDING_INSPECTION').length : 0;
  const topLowItem = s?.items.find((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty);

  const lang = params.language;

  if (params.domain === 'QC') {
    const text =
      lang === 'HINDI'
        ? `गुणवत्ता जांच रिमार्क: शेल और सीट परीक्षण API 598 मानक के अनुसार जांचा गया। हीट नंबर और प्रेशर होल्ड समय रिकॉर्ड से सत्यापित है। वर्तमान QC होल्ड/फेल मामले: ${qcFails}। स्वीकृत लॉट आगे पैकिंग/डिस्पैच के लिए पास करें और होल्ड लॉट पर रिमार्क सहित रीवर्क दर्ज करें।`
        : lang === 'HINGLISH'
          ? `QC Inspection Remark: API 598 shell aur seat pressure hold test check kiya gaya. Heat No aur dimension records verified hain. Abhi ${qcFails} QC hold/fail record pending hain; pass lot ko dispatch ke liye release karein aur failed pieces ko Rework PRC mein shift karein.`
          : `QC Inspection Remark: Inspected dimensional tolerance, Heat No. traceability, and API 598 shell/seat pressure retention. Active QC Hold/Fail count is ${qcFails}. Release compliant lots for final packing and route non-conforming items to Rework PRC or CAPA review.`;
    return {
      title: 'QC & Hydro Test Remark',
      remarkText: text,
      actions: [
        {
          type: 'LOG_QC_INSPECTION',
          label: 'Draft QC Log with Remark',
          requiresWrite: true,
          payload: {
            productName: topLowItem?.itemName || 'Industrial Valve Lot',
            inspectedQty: 10,
            acceptedQty: 10,
            rejectedQty: 0,
            result: 'PASS',
            remarks: text.slice(0, 240),
          },
        },
      ],
    };
  }

  if (params.domain === 'REJECTION') {
    const text =
      lang === 'HINDI'
        ? `अस्वीकृति (रिजेक्शन) रिमार्क: निरीक्षण के दौरान विचलन पाए जाने पर सामग्री को होल्ड-बे में अलग रखा गया है। कारण सत्यापन के बाद रीवर्क PRC, सप्लायर रिटर्न या स्क्रैप रजिस्टर में दर्ज करें। कुल लंबित QC होल्ड: ${qcFails}।`
        : lang === 'HINGLISH'
          ? `Rejection Remark: Material ko inspection hold-bay mein alag rakha gaya hai. Root cause verify karke Rework PRC, Supplier Return ya Scrap Register mein update karein. Current hold/fail count: ${qcFails}.`
          : `Rejection & Non-Conformance Remark: Segregated non-conforming stock in HOLD-BAY pending MRB disposition. Verify root cause and route balance quantity to Rework PRC, Return to Supplier, or Scrap Register (Active QC holds: ${qcFails}).`;
    return {
      title: 'Rejection Disposition Remark',
      remarkText: text,
      actions: [
        {
          type: 'LOG_MANUAL_REJECTION',
          label: 'Log Store Rejection with Remark',
          requiresWrite: true,
          payload: {
            itemName: topLowItem?.itemName || 'Valve Body Casting',
            qty: 1,
            uom: topLowItem?.uom || 'NOS',
            location: 'HOLD-BAY',
            remark: text.slice(0, 240),
          },
        },
      ],
    };
  }

  if (params.domain === 'DISPATCH') {
    const text =
      lang === 'HINDI'
        ? `पैकिंग और डिस्पैच रिमार्क: सामग्री अंतिम निरीक्षण (PDI) और IBR MTC सत्यापन के बाद सुरक्षित पैक की गई है। बॉक्स संख्या, शुद्ध वजन और डिलीवरी चालान मिलान पूर्ण है।`
        : lang === 'HINGLISH'
          ? `Dispatch & Packing Remark: Material PDI aur IBR MTC verification ke baad securely pack ho chuka hai. Box count, net/gross weight aur Delivery Challan details verified hain.`
          : `Packing & Dispatch Remark: Finished valves verified against Final Inspection (PDI) and IBR MTC traceability. Box count, net/gross weight, and Delivery Challan details reconciled for dispatch clearance.`;
    return {
      title: 'Packing & Dispatch Remark',
      remarkText: text,
      actions: [
        {
          type: 'NAVIGATE',
          label: 'Open Packing & Dispatch',
          destination: 'PACKING_DISPATCH',
          requiresWrite: false,
        },
      ],
    };
  }

  if (params.domain === 'VENDOR') {
    const text =
      lang === 'HINDI'
        ? `वेंडर फॉलो-अप रिमार्क: कृपया लंबित आउटसोर्स/खरीद ऑर्डर सामग्री (${pendingOut} लंबित जॉबवर्क चालान, ${lowStock} कम स्टॉक आइटम) की डिलीवरी तिथि और हीट नंबर MTC के साथ प्राथमिकता पर भेजें।`
        : lang === 'HINGLISH'
          ? `Vendor Follow-Up Remark: Pending Outsource Challans (${pendingOut}) aur low stock items (${lowStock}) ki delivery MTC aur heat number ke saath priority par dispatch karne ka request bheja gaya.`
          : `Vendor Follow-Up Remark: Requesting priority dispatch schedule and Heat No. MTC copies for open orders (${pendingOut} pending outsource challans, ${lowStock} items below minimum stock threshold).`;
    return {
      title: 'Vendor Follow-Up Remark',
      remarkText: text,
      actions: [
        {
          type: 'SEND_TEAM_CHAT_MESSAGE',
          label: 'Post Follow-Up Notice to Team',
          requiresWrite: true,
          payload: {
            channel: 'PRODUCTION',
            priority: 'NORMAL',
            messageText: text.slice(0, 260),
          },
        },
      ],
    };
  }

  // STORE_GRN default
  const text =
    lang === 'HINDI'
      ? `स्टोर व GRN रिमार्क (${params.screenTitle || 'Store Register'}): कुल ${s?.items.length || 0} आइटम जांच में ${lowStock} न्यूनतम स्टॉक से कम और ${zeroStock} शून्य स्टॉक पर हैं; ${pendingGrn} GRN निरीक्षण के लिए लंबित हैं। तुरंत रीऑर्डर इंडेंट जारी करें।`
      : lang === 'HINGLISH'
        ? `Store & Inventory Remark (${params.screenTitle || 'Store Register'}): Total ${s?.items.length || 0} items mein se ${lowStock} Min Stock ke neeche aur ${zeroStock} zero stock par hain, aur ${pendingGrn} GRN inspection pending hain. Urgent Purchase Indent raise karein.`
        : `Store & Inventory Remark (${params.screenTitle || 'Store Register'}): Verified ${s?.items.length || 0} stock records — ${lowStock} item(s) below minimum stock, ${zeroStock} zero-stock item(s), and ${pendingGrn} GRN(s) awaiting inspection. Prioritize replenishment indent and inspection clearance.`;

  return {
    title: 'Store & GRN Remark',
    remarkText: text,
    actions: topLowItem
      ? [
          {
            type: 'CREATE_PURCHASE_INDENT',
            label: `Draft Indent: ${topLowItem.itemName}`,
            requiresWrite: true,
            payload: {
              itemName: topLowItem.itemName,
              qty: Math.max(10, Math.ceil((topLowItem.minStockQty || 10) - (topLowItem.stockQty || 0))),
              uom: topLowItem.uom || 'NOS',
              remark: text.slice(0, 220),
            },
          },
        ]
      : [
          {
            type: 'NAVIGATE',
            label: 'Open Store GRN',
            destination: 'STORE',
            subSection: 'GRN',
            requiresWrite: false,
          },
        ],
  };
}

export function generateOfflineBrainReply(params: {
  prompt: string;
  screenTitle?: string;
  destination?: ErpDestination;
  snapshot?: WorkspaceIntegritySnapshot;
  diagnostics?: DiagnosticIssue[];
  persona: DostPersonaOptions;
  learningRules?: AiLearningRuleRecord[];
  fallbackReason?: string;
}): AgentResponse {
  const lang = resolveEffectiveLanguage(params.persona.languageMode, params.persona, params.prompt);
  const strictFormal = params.persona.vibe === 'EXECUTIVE' || params.persona.humorLevel === 'OFF';
  const labels = remarkLabelsForLang(lang, strictFormal);
  const s = params.snapshot;
  const diags = params.diagnostics || [];

  const totalItems = s?.items.length || 0;
  const lowStockItems = (s?.items || []).filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty);
  const zeroStockItems = (s?.items || []).filter((i) => i.stockQty <= 0);
  const activePrcs = (s?.prcOrders || []).filter((p) => p.status !== 'COMPLETED' && p.status !== 'SHORT_CLOSED');
  const openPos = (s?.purchaseDocs || []).filter((p) => p.docType === 'PO' && p.status !== 'COMPLETED' && p.status !== 'CLOSED');
  const pendingQc = (s?.qcRecords || []).filter((q) => q.result === 'FAIL' || q.result === 'HOLD');
  const openOut = (s?.outsourceChallans || []).filter((o) => o.status === 'PENDING');
  const openSales = (s?.salesDocs || []).filter(
    (sd) => sd.docType === 'SALES_ORDER' && sd.status !== 'COMPLETED' && sd.status !== 'SHORT_CLOSED' && sd.status !== 'CANCELLED'
  );
  const openDowntime = (s?.machineDowntime || []).filter((m) => m.status !== 'RESOLVED');

  const remarkIntent = detectRemarkVoiceIntent(params.prompt);
  const activeLearned = (params.learningRules || []).filter((r) => r.enabled && r.recordType === 'RULE');

  const actions: AgentAction[] = [];
  const lines: string[] = [labels.header];

  if (remarkIntent.isRemarkRequest) {
    const drafted = buildLocalErpRemark({
      domain: remarkIntent.domain,
      language: lang,
      persona: params.persona,
      snapshot: s,
      screenTitle: params.screenTitle,
    });
    lines.push('');
    lines.push(labels.remarkTitle);
    lines.push(`**${drafted.title}:** ${drafted.remarkText}`);
    lines.push(`- ${labels.voiceReadyNote}`);
    actions.push(...drafted.actions);
  }

  lines.push('');
  lines.push(labels.metricsTitle);
  lines.push('| Metric | Count | Status |');
  lines.push('| --- | ---: | --- |');
  lines.push(`| Total Items | ${totalItems} | ${zeroStockItems.length} Zero Stock |`);
  lines.push(`| Below Min Stock | ${lowStockItems.length} | ${lowStockItems.length > 0 ? 'Reorder Needed' : 'Healthy'} |`);
  lines.push(`| Active PRCs | ${activePrcs.length} | In Shop Floor |`);
  lines.push(`| Open POs | ${openPos.length} | Inbound Pending |`);
  lines.push(`| QC Holds / Fails | ${pendingQc.length} | ${pendingQc.length > 0 ? 'Review Required' : 'Clear'} |`);
  lines.push(`| Open Outsource Challans | ${openOut.length} | Jobwork Tracking |`);
  lines.push(`| Open Sales Orders | ${openSales.length} | Dispatch Pipeline |`);
  lines.push(`| Machine Breakdowns / PM | ${openDowntime.length} | Maintenance |`);

  if (lowStockItems.length > 0) {
    const topItems = lowStockItems.slice(0, 4);
    lines.push('');
    lines.push(
      lang === 'HINDI'
        ? `- कम स्टॉक प्रमुख आइटम: ${topItems.map((i) => `${i.itemName} (${i.stockQty}/${i.minStockQty} ${i.uom})`).join(', ')}`
        : `- Top Low-Stock Items: ${topItems.map((i) => `${i.itemName} (${i.stockQty}/${i.minStockQty} ${i.uom})`).join(', ')}`
    );
    const firstLow = topItems[0];
    if (!actions.some((a) => a.type === 'CREATE_PURCHASE_INDENT')) {
      actions.push({
        type: 'CREATE_PURCHASE_INDENT',
        label: `Indent: ${firstLow.itemName}`,
        requiresWrite: true,
        payload: {
          itemName: firstLow.itemName,
          qty: Math.max(10, Math.ceil(firstLow.minStockQty - firstLow.stockQty)),
          uom: firstLow.uom || 'NOS',
          remark: 'Replenishment generated by GVPL Offline ERP Brain',
        },
      });
    }
  }

  if (diags.length > 0 || /\b(error|errors|fix|heal|autofix|auto-fix|sync|bug|fail)\b/i.test(params.prompt || '')) {
    lines.push('');
    lines.push(
      diags.length > 0
        ? `- Auto-Fix Diagnostics (${diags.length}): ${diags.slice(0, 3).map((d) => d.title).join(' | ')}`
        : '- AI Self-Heal Ready: Scan & safely auto-repair legacy records or failed cloud listeners with 1-tap Undo.'
    );
    actions.push({
      type: 'RUN_AI_SELF_HEAL',
      label: diags.length > 0 ? `Auto-Heal ${diags.length} Issue(s) Safely` : 'Run AI Self-Heal & Sync Recovery',
      requiresWrite: false,
    });
    actions.push({
      type: 'OPEN_AUTOFIX',
      label: diags.length > 0 ? `Review ${diags.length} Auto-Fix Issue(s)` : 'Open Auto-Fix & History',
      requiresWrite: false,
    });
  }

  if (activeLearned.length > 0) {
    lines.push('');
    lines.push(
      `- Applied Learned Rules (${activeLearned.length}): ${activeLearned
        .slice(0, 2)
        .map((r) => r.title)
        .join('; ')}`
    );
  }

  if (actions.length === 0) {
    actions.push({
      type: 'NAVIGATE',
      label: 'Open Store Stock Register',
      destination: 'STORE',
      subSection: 'STOCK_REGISTER',
      requiresWrite: false,
    });
  }

  lines.push('');
  lines.push(labels.actionsTitle);
  if (lang === 'HINDI') {
    lines.push('- कम स्टॉक आइटम के लिए ऊपर दिए 1-क्लिक इंडेंट कार्ड से तुरंत खरीद मांग बनाएं।');
    lines.push('- रिमार्क को सुनने के लिए नीचे प्ले / स्पीड बटन दबाएं।');
  } else if (lang === 'HINGLISH') {
    lines.push('- Low-stock item ke liye upar diye 1-click Indent card se turant Purchase Indent save karein.');
    lines.push('- Voice readout ke liye neeche Speak / Pause / Speed controls use karein.');
  } else {
    lines.push('- Confirm the 1-click ERP Action Card above to draft replenishment or log quality updates.');
    lines.push('- Use the inline Voice controls below to play, pause, or adjust speech speed.');
  }

  const followUps =
    lang === 'HINDI'
      ? ['कम स्टॉक के लिए परचेज इंडेंट ड्राफ्ट करें', 'QC और रिजेक्शन रिमार्क तैयार करें']
      : lang === 'HINGLISH'
        ? ['Low stock ke liye Purchase Indent draft karo', 'QC inspection remark voice ke sath banao']
        : ['Draft Purchase Indent for low stock items', 'Generate formal QC inspection remark'];

  return {
    text: lines.join('\n'),
    actions: actions.slice(0, 3),
    followUps,
    modelUsed: 'GVPL Offline ERP Brain',
    isFallbackOffline: true,
    fallbackReason: params.fallbackReason || 'Cloud model busy — served locally from live ERP data',
  };
}

export interface Api598PressureCalcResult {
  nominalBar: number;
  shellTestBar: number;
  seatHydroBar: number;
  seatPneumaticBar: number;
  shellTestPsi: number;
  seatHydroPsi: number;
  recommendedHoldSec: number;
}

export function calculateApi598Pressure(
  classRating: 150 | 300 | 600 | 800 | 1500,
  sizeInches: number
): Api598PressureCalcResult {
  const nominalMap: Record<number, number> = {
    150: 19.6,
    300: 51.1,
    600: 102.1,
    800: 136.0,
    1500: 255.3,
  };
  const nominalBar = nominalMap[classRating] || 19.6;
  const shellTestBar = Number((nominalBar * 1.5).toFixed(1));
  const seatHydroBar = Number((nominalBar * 1.1).toFixed(1));
  const seatPneumaticBar = 6.0;
  const recommendedHoldSec = sizeInches <= 2 ? 15 : sizeInches <= 8 ? 60 : 120;
  return {
    nominalBar,
    shellTestBar,
    seatHydroBar,
    seatPneumaticBar,
    shellTestPsi: Math.round(shellTestBar * 14.5038),
    seatHydroPsi: Math.round(seatHydroBar * 14.5038),
    recommendedHoldSec,
  };
}

export function calculateGstSplit(
  amount: number,
  gstPercent: number,
  isInterstate: boolean,
  isInclusive = false
): { taxable: number; cgst: number; sgst: number; igst: number; total: number } {
  const cleanAmt = Math.max(0, amount);
  const rate = Math.max(0, gstPercent);
  const taxable = isInclusive ? cleanAmt / (1 + rate / 100) : cleanAmt;
  const taxTotal = taxable * (rate / 100);
  const cgst = isInterstate ? 0 : taxTotal / 2;
  const sgst = isInterstate ? 0 : taxTotal / 2;
  const igst = isInterstate ? taxTotal : 0;
  return {
    taxable: Number(taxable.toFixed(2)),
    cgst: Number(cgst.toFixed(2)),
    sgst: Number(sgst.toFixed(2)),
    igst: Number(igst.toFixed(2)),
    total: Number((taxable + taxTotal).toFixed(2)),
  };
}

export function estimateSteelBarWeightKg(
  shape: 'ROUND_BAR' | 'HEX_BAR' | 'PIPE',
  outerMm: number,
  lengthMm: number,
  wallMm = 0,
  densityGcm3 = 7.85
): number {
  const d = Math.max(0, outerMm);
  const lenCm = Math.max(0, lengthMm) / 10;
  const rCm = d / 20;
  let areaCm2 = 0;
  if (shape === 'ROUND_BAR') {
    areaCm2 = Math.PI * rCm * rCm;
  } else if (shape === 'HEX_BAR') {
    areaCm2 = (Math.sqrt(3) / 2) * (d / 10) * (d / 10);
  } else {
    const innerRcm = Math.max(0, d - 2 * wallMm) / 20;
    areaCm2 = Math.PI * (rCm * rCm - innerRcm * innerRcm);
  }
  return Number(((areaCm2 * lenCm * densityGcm3) / 1000).toFixed(3));
}
