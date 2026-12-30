import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  ArrowRight,
  Command,
  Copy,
  FileSpreadsheet,
  FileText,
  GraduationCap,
  HelpCircle,
  ImagePlus,
  KeyRound,
  Languages,
  Mic,
  MicOff,
  Pause,
  Play,
  Printer,
  RefreshCw,
  Send,
  Share2,
  Sparkles,
  Square,
  ThumbsDown,
  ThumbsUp,
  Trash2,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { GvplDostEmblem, type DostVisualState } from './GvplDostEmblem';
import { AiActionPreviewCard } from './AiActionPreviewCard';
import { AiCommandDrawer } from './AiCommandDrawer';
import { TrainAiModal } from './TrainAiModal';
import { scanErpHealth } from '../lib/erpDiagnostics';
import { buildScreenContext } from '../lib/screenContextBuilder';
import { exportAiReportToCsv, parseReportBlocks, printAiReportPdf } from '../lib/screenReportExport';
import {
  AI_POWER_COMMANDS,
  type AiHumorLevel,
  type AiPersonaVibe,
  type AiPowerCommand,
} from '../data/aiKnowledgeCatalog';
import type { AiActionContextBridge } from '../lib/aiActionExecutor';
import {
  buildLocalErpRemark,
  detectRemarkVoiceIntent,
  type ErpRemarkDomain,
} from '../lib/aiLearningMemory';
import {
  AI_LANGUAGE_OPTIONS,
  TTS_SPEED_OPTIONS,
  isTtsSupported,
  isVoiceInputSupported,
  loadDostPrefs,
  pauseSpeaking,
  pushRecentPrompt,
  resolveSpeechLocale,
  resumeSpeaking,
  saveDostPrefs,
  speakText,
  startWebSpeechRecognition,
  stopSpeaking,
  subscribeDostPrefs,
  toggleFavoriteCommand,
  type DostUserPrefs,
} from '../lib/aiVoiceAndPrefs';
import {
  type AttachedScreenImage,
  type ScreenCopilotLanguage,
  type ScreenCopilotTurn,
} from '../lib/geminiAi';
import {
  callUnifiedScreenCopilot,
  translateUnifiedAiText,
} from '../lib/unifiedAiRouter';
import { NvidiaApiError } from '../lib/nvidiaNemotronClient';
import {
  getActiveCompatConfig,
  isOpenAiCompatProvider,
} from '../lib/aiProviderConfig';
import {
  AiProviderQuickBadge,
  CollapsibleThinkingBlock,
  useAiProviderSettings,
} from './AiProviderBadgeAndThinking';
import { ChatMarkdownRenderer } from './ChatMarkdownRenderer';

const DEFAULT_AUTO_ANALYZE_PROMPT =
  'Analyze the live data and active controls on this screen. Provide a structured overview, a Key Findings breakdown table, and any missing fields, mismatches, alerts, or recommended next actions.';

function renderFormattedInline(text: string): React.ReactNode {
  const segments = text.split(/(\*\*[^*]+\*\*)/g);
  return segments.map((seg, idx) => {
    if (seg.startsWith('**') && seg.endsWith('**') && seg.length > 4) {
      return (
        <strong key={idx} className="font-bold text-[var(--gvpl-text)]">
          {seg.slice(2, -2)}
        </strong>
      );
    }
    return <React.Fragment key={idx}>{seg}</React.Fragment>;
  });
}

const FormattedReportBody: React.FC<{ text: string }> = ({ text }) => {
  return <ChatMarkdownRenderer text={text} />;
};
// Keep parseReportBlocks & renderFormattedInline unused-safe for report export imports
void parseReportBlocks;
void renderFormattedInline;
const _LegacyFormattedUnused: React.FC<{ text: string }> = ({ text }) => {
  const blocks = useMemo(() => parseReportBlocks(text), [text]);
  return (
    <div className="space-y-2.5 text-xs leading-relaxed text-[var(--gvpl-text)]">
      {blocks.map((block, idx) => {
        if (block.type === 'heading') {
          return (
            <div
              key={idx}
              className="pt-1 text-[11px] font-extrabold uppercase tracking-wide text-[var(--gvpl-accent)] border-b border-[var(--gvpl-border)] pb-1"
            >
              {block.text}
            </div>
          );
        }
        if (block.type === 'bullets') {
          return (
            <ul key={idx} className="space-y-1 pl-4 list-disc marker:text-[var(--gvpl-accent)]">
              {block.items.map((item, bIdx) => (
                <li key={bIdx} className="text-[var(--gvpl-text-sec)]">
                  {renderFormattedInline(item)}
                </li>
              ))}
            </ul>
          );
        }
        if (block.type === 'table') {
          return (
            <div key={idx} className="overflow-x-auto rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <table className="w-full border-collapse text-[11px]">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
                    {block.headers.map((h, hIdx) => (
                      <th
                        key={hIdx}
                        className="px-2.5 py-1.5 text-left font-bold text-[var(--gvpl-text)] whitespace-nowrap"
                      >
                        {h}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {block.rows.map((row, rIdx) => (
                    <tr
                      key={rIdx}
                      className="border-b border-[var(--gvpl-border)] last:border-b-0 odd:bg-transparent even:bg-[var(--gvpl-card)]/40"
                    >
                      {row.map((cell, cIdx) => (
                        <td key={cIdx} className="px-2.5 py-1.5 text-[var(--gvpl-text-sec)] align-top">
                          {renderFormattedInline(cell || '-')}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          );
        }
        return (
          <p key={idx} className="text-[var(--gvpl-text-sec)]">
            {renderFormattedInline(block.text)}
          </p>
        );
      })}
    </div>
  );
};

async function fileToCompressedImage(file: File): Promise<AttachedScreenImage> {
  const dataUrl = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('Failed to read image file.'));
    reader.readAsDataURL(file);
  });

  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const i = new Image();
      i.onload = () => resolve(i);
      i.onerror = () => reject(new Error('Invalid image.'));
      i.src = dataUrl;
    });
    const maxDim = 1280;
    const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
    const targetW = Math.max(1, Math.round(img.width * scale));
    const targetH = Math.max(1, Math.round(img.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = targetW;
    canvas.height = targetH;
    const ctx = canvas.getContext('2d');
    if (ctx) {
      ctx.drawImage(img, 0, 0, targetW, targetH);
      const jpegUrl = canvas.toDataURL('image/jpeg', 0.82);
      const commaIdx = jpegUrl.indexOf(',');
      if (commaIdx > -1) {
        return {
          mimeType: 'image/jpeg',
          dataBase64: jpegUrl.slice(commaIdx + 1),
          name: file.name,
        };
      }
    }
  } catch {
    // Fallback to raw base64 if canvas decode fails
  }

  const idx = dataUrl.indexOf(',');
  return {
    mimeType: file.type || 'image/png',
    dataBase64: idx > -1 ? dataUrl.slice(idx + 1) : dataUrl,
    name: file.name,
  };
}

export const GeminiScreenCopilotPanel: React.FC = () => {
  const {
    screenCopilotOpen,
    setScreenCopilotOpen,
    destination,
    setDestination,
    itemSubSection,
    setItemSubSection,
    userSubSection,
    purchaseSubSection,
    setPurchaseSubSection,
    storeSubSection,
    setStoreSubSection,
    productionSubSection,
    setProductionSubSection,
    setQualitySubSection,
    salesSubSection,
    setSalesSubSection,
    packingDispatchSubSection,
    currentMember,
    user,
    financialYear,
    setFinancialYear,
    setThemeMode,
    companyInfo,
    items,
    parties,
    configMasters,
    employees,
    members,
    purchaseDocs,
    storeTxns,
    prcOrders,
    processLogs,
    outsourceChallans,
    qcRecords,
    salesDocs,
    dispatchRecords,
    shiftAttendance,
    machineDowntime,
    allPurchaseDocs,
    allStoreTxns,
    allPrcOrders,
    allOutsourceChallans,
    allQcRecords,
    allSalesDocs,
    allDispatchRecords,
    financeVouchers,
    smartAlerts,
    resolvedAiKey,
    sharedAiConfig,
    legacyFlags,
    setAutoFixOpen,
    setAgentDraftAction,
    setExplainGuideOpen,
    pendingCopilotPrompt,
    setPendingCopilotPrompt,
    aiLearningRules,
    recordAiMessageFeedback,
    canWrite,
    isAdmin,
    canWriteModule,
    saveRecord,
    sendTeamMessage,
    adjustItemStock,
    legacyDiagnosticIssues,
    runAiSelfHeal,
    notify,
  } = useErp();

  const [prefs, setPrefs] = useState<DostUserPrefs>(() => loadDostPrefs());
  const languageMode: ScreenCopilotLanguage = prefs.language || 'AUTO';
  const [turns, setTurns] = useState<ScreenCopilotTurn[]>([]);
  const [prompt, setPrompt] = useState('');
  const [loading, setLoading] = useState(false);
  const [listening, setListening] = useState(false);
  const [speakingTurnId, setSpeakingTurnId] = useState<string | null>(null);
  const [speechPaused, setSpeechPaused] = useState(false);
  const [translatingTurnId, setTranslatingTurnId] = useState<string | null>(null);
  const [commandDrawerOpen, setCommandDrawerOpen] = useState(false);
  const [trainModalOpen, setTrainModalOpen] = useState(false);
  const [teachPrefill, setTeachPrefill] = useState<{
    title?: string;
    instruction?: string;
    moduleScope?: string;
  } | null>(null);
  const [attachedImage, setAttachedImage] = useState<AttachedScreenImage | null>(null);
  const [imagePreviewUrl, setImagePreviewUrl] = useState<string>('');
  const [emblemOverride, setEmblemOverride] = useState<DostVisualState | null>(null);
  const [dismissedFallbackTurnIds, setDismissedFallbackTurnIds] = useState<Record<string, boolean>>({});

  const providerSettings = useAiProviderSettings();
  const stopMicRef = useRef<(() => void) | null>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  const lastAutoAnalyzedKeyRef = useRef<string>('');
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    return subscribeDostPrefs((next) => setPrefs(next));
  }, []);

  const updatePrefs = (patch: Partial<DostUserPrefs>) => {
    setPrefs((prev) => {
      const next = { ...prev, ...patch };
      saveDostPrefs(next);
      return next;
    });
  };

  const emblemState: DostVisualState = useMemo(() => {
    if (listening) return 'LISTENING';
    if (loading) return 'THINKING';
    if (emblemOverride) return emblemOverride;
    if (prefs.vibe === 'FUNNY_DOST' && prefs.humorLevel === 'PLAYFUL') return 'WITTY';
    return 'IDLE';
  }, [listening, loading, emblemOverride, prefs.vibe, prefs.humorLevel]);

  const diagnostics = useMemo(
    () => [
      ...scanErpHealth({
        items,
        parties,
        configMasters,
        purchaseDocs: allPurchaseDocs,
        storeTxns: allStoreTxns,
        prcOrders: allPrcOrders,
        outsourceChallans: allOutsourceChallans,
        qcRecords: allQcRecords,
        salesDocs: allSalesDocs,
        dispatchRecords: allDispatchRecords,
      }),
      ...legacyDiagnosticIssues,
    ],
    [
      items,
      parties,
      configMasters,
      allPurchaseDocs,
      allStoreTxns,
      allPrcOrders,
      allOutsourceChallans,
      allQcRecords,
      allSalesDocs,
      allDispatchRecords,
      legacyDiagnosticIssues,
    ]
  );

  const screenSnapshot = useMemo(
    () =>
      buildScreenContext({
        destination,
        financialYear,
        companyInfo,
        itemSubSection,
        userSubSection,
        purchaseSubSection,
        storeSubSection,
        productionSubSection,
        salesSubSection,
        packingDispatchSubSection,
        items,
        parties,
        configMasters,
        employees,
        members,
        purchaseDocs,
        storeTxns,
        prcOrders,
        processLogs,
        outsourceChallans,
        qcRecords,
        salesDocs,
        dispatchRecords,
        shiftAttendance,
        machineDowntime,
        diagnostics,
        smartAlerts,
      }),
    [
      destination,
      financialYear,
      companyInfo,
      itemSubSection,
      userSubSection,
      purchaseSubSection,
      storeSubSection,
      productionSubSection,
      salesSubSection,
      packingDispatchSubSection,
      items,
      parties,
      configMasters,
      employees,
      members,
      purchaseDocs,
      storeTxns,
      prcOrders,
      processLogs,
      outsourceChallans,
      qcRecords,
      salesDocs,
      dispatchRecords,
      shiftAttendance,
      machineDowntime,
      diagnostics,
      smartAlerts,
      screenCopilotOpen,
    ]
  );

  const actionBridge: AiActionContextBridge = useMemo(
    () => ({
      financialYear,
      canWrite,
      isAdmin,
      activeUserName: currentMember?.displayName || user?.displayName || user?.email || 'GVPL QC Engineer',
      canWriteModule,
      setDestination,
      setItemSubSection: setItemSubSection as (s: never) => void,
      setPurchaseSubSection: setPurchaseSubSection as (s: never) => void,
      setStoreSubSection: setStoreSubSection as (s: never) => void,
      setProductionSubSection: setProductionSubSection as (s: never) => void,
      setQualitySubSection: setQualitySubSection as (s: never) => void,
      setSalesSubSection: setSalesSubSection as (s: never) => void,
      setFinancialYear,
      setThemeMode,
      setAutoFixOpen,
      setAgentDraftAction,
      onOpenExplainModal: () => setExplainGuideOpen(true),
      onOpenQrLookup: () => window.dispatchEvent(new CustomEvent('gvpl:open-qr-lookup')),
      saveRecord,
      sendTeamMessage,
      adjustItemStock,
      runAiSelfHeal,
      items,
      parties,
      purchaseDocs,
      storeTxns: allStoreTxns.length > 0 ? allStoreTxns : storeTxns,
      prcOrders: allPrcOrders.length > 0 ? allPrcOrders : prcOrders,
      outsourceChallans,
      qcRecords: allQcRecords.length > 0 ? allQcRecords : qcRecords,
      machineDowntime,
      salesDocs,
      financeVouchers,
      notify,
    }),
    [
      financialYear,
      canWrite,
      isAdmin,
      currentMember,
      user,
      canWriteModule,
      setDestination,
      setItemSubSection,
      setPurchaseSubSection,
      setStoreSubSection,
      setProductionSubSection,
      setQualitySubSection,
      setSalesSubSection,
      setFinancialYear,
      setThemeMode,
      setAutoFixOpen,
      setAgentDraftAction,
      setExplainGuideOpen,
      saveRecord,
      sendTeamMessage,
      adjustItemStock,
      runAiSelfHeal,
      items,
      parties,
      purchaseDocs,
      allStoreTxns,
      storeTxns,
      allPrcOrders,
      prcOrders,
      outsourceChallans,
      allQcRecords,
      qcRecords,
      machineDowntime,
      salesDocs,
      financeVouchers,
      notify,
    ]
  );

  const slashSuggestions = useMemo(() => {
    const trimmed = prompt.trimStart();
    if (!trimmed.startsWith('/')) return [];
    const q = trimmed.toLowerCase();
    return AI_POWER_COMMANDS.filter(
      (c) =>
        c.slash.toLowerCase().includes(q) ||
        c.title.toLowerCase().includes(q.slice(1))
    ).slice(0, 6);
  }, [prompt]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [turns, loading]);

  useEffect(() => {
    return () => {
      stopMicRef.current?.();
      stopSpeaking();
    };
  }, []);

  const startTurnSpeech = (turnId: string, textToSpeak: string, rateOverride?: number) => {
    if (!isTtsSupported()) return;
    setSpeakingTurnId(turnId);
    setSpeechPaused(false);
    speakText(textToSpeak, {
      lang: resolveSpeechLocale(languageMode, textToSpeak),
      rate: rateOverride ?? prefs.playbackRate ?? 1.0,
      onEnd: () => {
        setSpeakingTurnId(null);
        setSpeechPaused(false);
      },
    });
  };

  const runScreenAnalysis = async (
    userQuestion: string,
    isAutoAnalysis = false,
    forceSpeakReply = false
  ) => {
    const q = userQuestion.trim();
    if (!q || loading) return;

    // Instant local slash shortcuts that do not require an API call
    if (q.toLowerCase() === '/explain') {
      setPrompt('');
      setExplainGuideOpen(true);
      return;
    }
    if (q.toLowerCase() === '/commands') {
      setPrompt('');
      setCommandDrawerOpen(true);
      return;
    }
    if (q.toLowerCase() === '/qr') {
      setPrompt('');
      window.dispatchEvent(new CustomEvent('gvpl:open-qr-lookup'));
      return;
    }
    if (q.toLowerCase() === '/train') {
      setPrompt('');
      setTeachPrefill(null);
      setTrainModalOpen(true);
      return;
    }

    const activeSnapshot = buildScreenContext({
      destination,
      financialYear,
      companyInfo,
      itemSubSection,
      userSubSection,
      purchaseSubSection,
      storeSubSection,
      productionSubSection,
      salesSubSection,
      packingDispatchSubSection,
      items,
      parties,
      configMasters,
      employees,
      members,
      purchaseDocs,
      storeTxns,
      prcOrders,
      processLogs,
      outsourceChallans,
      qcRecords,
      salesDocs,
      dispatchRecords,
      shiftAttendance,
      machineDowntime,
      diagnostics,
      smartAlerts,
    });

    const remarkIntent = detectRemarkVoiceIntent(q);
    const imgToSend = attachedImage;
    const previewToShow = imagePreviewUrl;
    if (!isAutoAnalysis) {
      setPrompt('');
      setPrefs((prev) => pushRecentPrompt(prev, q));
    }
    setAttachedImage(null);
    setImagePreviewUrl('');

    const expandedCommand = q.startsWith('/')
      ? AI_POWER_COMMANDS.find((c) => c.slash.toLowerCase() === q.toLowerCase())
      : undefined;
    const promptForModel = expandedCommand ? expandedCommand.prompt : q;

    const userTurnId = `u_${Date.now()}`;
    const assistantTurnId = `a_${Date.now() + 1}`;
    const historySnapshot = turns;
    const wantsStreamBubble = isOpenAiCompatProvider(providerSettings.activeProvider);

    setTurns((prev) => [
      ...prev,
      {
        id: userTurnId,
        role: 'user',
        text: isAutoAnalysis
          ? `Analyze Screen: ${activeSnapshot.screenTitle}`
          : expandedCommand
            ? `${expandedCommand.slash} — ${expandedCommand.title}`
            : q,
        screenTitle: activeSnapshot.screenTitle,
        imagePreviewUrl: previewToShow || undefined,
      },
      ...(wantsStreamBubble
        ? [
            {
              id: assistantTurnId,
              role: 'assistant' as const,
              text: '',
              screenTitle: activeSnapshot.screenTitle,
              questionAsked: isAutoAnalysis ? DEFAULT_AUTO_ANALYZE_PROMPT : q,
              isStreaming: true,
              providerUsed: providerSettings.activeProvider,
            },
          ]
        : []),
    ]);

    setLoading(true);
    const controller = new AbortController();
    abortControllerRef.current = controller;
    let fallbackNoticeText: string | undefined;

    try {
      const agentEnabled = !legacyFlags.legacyStaticAiMode && (sharedAiConfig?.aiAgentEnabled ?? true);
      const reply = await callUnifiedScreenCopilot({
        apiKey: resolvedAiKey.apiKey,
        model: resolvedAiKey.model,
        prompt: promptForModel,
        screenContext: activeSnapshot.contextText,
        history: historySnapshot,
        attachedImage: imgToSend,
        agentEnabled,
        languageMode,
        signal: controller.signal,
        persona: {
          vibe: prefs.vibe,
          humorLevel: prefs.humorLevel,
          languageMode,
        },
        learningRules: aiLearningRules,
        offlineContext: {
          destination,
          screenTitle: activeSnapshot.screenTitle,
          snapshot: {
            configMasters,
            items,
            parties,
            employees,
            purchaseDocs,
            storeTxns,
            prcOrders,
            processLogs,
            outsourceChallans,
            qcRecords,
            salesDocs,
            dispatchRecords,
            shiftAttendance,
            machineDowntime,
          },
          diagnostics,
          learningRules: aiLearningRules,
        },
        onContentDelta: wantsStreamBubble
          ? (_delta, fullContent) => {
              setTurns((prev) =>
                prev.map((t) => (t.id === assistantTurnId ? { ...t, text: fullContent } : t))
              );
            }
          : undefined,
        onReasoningDelta: wantsStreamBubble
          ? (_delta, fullReasoning) => {
              setTurns((prev) =>
                prev.map((t) =>
                  t.id === assistantTurnId ? { ...t, reasoningContent: fullReasoning } : t
                )
              );
            }
          : undefined,
        onFallbackNotice: (notice) => {
          fallbackNoticeText = notice;
          if (wantsStreamBubble) {
            setTurns((prev) =>
              prev.map((t) =>
                t.id === assistantTurnId
                  ? { ...t, fallbackReason: notice, reasoningContent: undefined, text: '' }
                  : t
              )
            );
          }
        },
      });

      lastAutoAnalyzedKeyRef.current = activeSnapshot.screenKey;
      const finalTurn: ScreenCopilotTurn = {
        id: assistantTurnId,
        role: 'assistant',
        text: reply.text,
        screenTitle: activeSnapshot.screenTitle,
        questionAsked: isAutoAnalysis ? DEFAULT_AUTO_ANALYZE_PROMPT : q,
        actions: reply.actions,
        followUps: reply.followUps,
        modelUsed: reply.modelUsed,
        isFallbackOffline: reply.isFallbackOffline,
        fallbackReason: reply.fallbackReason || fallbackNoticeText,
        reasoningContent: reply.reasoningContent,
        providerUsed: reply.providerUsed,
        isStreaming: false,
      };
      setTurns((prev) =>
        wantsStreamBubble
          ? prev.map((t) => (t.id === assistantTurnId ? finalTurn : t))
          : [...prev, finalTurn]
      );

      setEmblemOverride(reply.actions.length > 0 ? 'SUCCESS' : 'EXPLAINING');
      window.setTimeout(() => setEmblemOverride(null), 2600);

      if ((prefs.autoSpeak || forceSpeakReply || remarkIntent.wantsSpeech) && isTtsSupported()) {
        startTurnSpeech(assistantTurnId, reply.text);
      }
    } catch (err) {
      const isAborted = err instanceof NvidiaApiError && err.code === 'ABORTED';
      const msg = isAborted
        ? 'Generation stopped by user.'
        : err instanceof Error
          ? err.message
          : 'Screen analysis failed.';
      setTurns((prev) => {
        const exists = prev.some((t) => t.id === assistantTurnId);
        const errTurn: ScreenCopilotTurn = {
          id: assistantTurnId,
          role: 'assistant',
          text: msg,
          screenTitle: activeSnapshot.screenTitle,
          questionAsked: isAutoAnalysis ? DEFAULT_AUTO_ANALYZE_PROMPT : q,
          error: !isAborted,
          isStreaming: false,
        };
        return exists ? prev.map((t) => (t.id === assistantTurnId ? { ...t, ...errTurn } : t)) : [...prev, errTurn];
      });
    } finally {
      abortControllerRef.current = null;
      setLoading(false);
    }
  };

  const handleQuickRemark = (domain: ErpRemarkDomain, label: string) => {
    const lang = languageMode === 'AUTO' ? (prefs.vibe === 'SIMPLE_HINDI' ? 'HINDI' : 'ENGLISH') : languageMode;
    if (!resolvedAiKey.apiKey) {
      const local = buildLocalErpRemark({
        domain,
        language: lang,
        persona: { vibe: prefs.vibe, humorLevel: prefs.humorLevel, languageMode },
        snapshot: {
          configMasters,
          items,
          parties,
          employees,
          purchaseDocs,
          storeTxns,
          prcOrders,
          processLogs,
          outsourceChallans,
          qcRecords,
          salesDocs,
          dispatchRecords,
          shiftAttendance,
          machineDowntime,
        },
        screenTitle: screenSnapshot.screenTitle,
      });
      const turnId = `a_${Date.now()}`;
      setTurns((prev) => [
        ...prev,
        { id: `u_${Date.now()}`, role: 'user', text: `Generate ${label} (with voice readout)` },
        {
          id: turnId,
          role: 'assistant',
          text: `## ${local.title}\n${local.remarkText}`,
          screenTitle: screenSnapshot.screenTitle,
          questionAsked: `Draft ${label}`,
          actions: local.actions,
          modelUsed: 'GVPL Offline ERP Brain',
          isFallbackOffline: true,
          fallbackReason: 'Drafted locally with instant TTS voice readout',
        },
      ]);
      startTurnSpeech(turnId, local.remarkText);
      return;
    }
    void runScreenAnalysis(
      `Generate a concise, copy-ready ${label} based on the current screen records and include the matching 1-click ERP Action Card.`,
      false,
      true
    );
  };

  // Pick up external Ask Dost Live triggers (e.g. from ExplainSectionModal or Command Palette)
  useEffect(() => {
    if (!screenCopilotOpen || !pendingCopilotPrompt) return;
    const q = pendingCopilotPrompt;
    setPendingCopilotPrompt(null);
    void runScreenAnalysis(q, false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [screenCopilotOpen, pendingCopilotPrompt]);

  // Auto-analyze current screen when panel opens cleanly
  useEffect(() => {
    if (!screenCopilotOpen) return;
    if (loading || pendingCopilotPrompt) return;
    if (turns.length === 0 && lastAutoAnalyzedKeyRef.current !== screenSnapshot.screenKey) {
      lastAutoAnalyzedKeyRef.current = screenSnapshot.screenKey;
      void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [screenCopilotOpen]);

  const screenChangedAfterAnalysis =
    Boolean(lastAutoAnalyzedKeyRef.current) &&
    lastAutoAnalyzedKeyRef.current !== screenSnapshot.screenKey &&
    turns.length > 0;

  const handleAttachFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const compressed = await fileToCompressedImage(file);
      setAttachedImage(compressed);
      setImagePreviewUrl(`data:${compressed.mimeType};base64,${compressed.dataBase64}`);
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Failed to attach image.', 'error');
    }
  };

  const handlePasteImage = async (e: React.ClipboardEvent<HTMLInputElement>) => {
    const itemsList = e.clipboardData?.items;
    if (!itemsList) return;
    for (let i = 0; i < itemsList.length; i++) {
      const item = itemsList[i];
      if (item.type.startsWith('image/')) {
        const file = item.getAsFile();
        if (file) {
          e.preventDefault();
          const compressed = await fileToCompressedImage(file);
          setAttachedImage(compressed);
          setImagePreviewUrl(`data:${compressed.mimeType};base64,${compressed.dataBase64}`);
          break;
        }
      }
    }
  };

  const handleToggleMic = () => {
    if (listening) {
      stopMicRef.current?.();
      stopMicRef.current = null;
      setListening(false);
      return;
    }
    if (!isVoiceInputSupported()) {
      notify('Voice Mic works in Chrome or Edge desktop browsers.', 'error');
      return;
    }
    setListening(true);
    stopMicRef.current = startWebSpeechRecognition({
      lang: resolveSpeechLocale(languageMode),
      onTranscript: (spoken) => {
        setPrompt((prev) => (prev ? `${prev} ${spoken}` : spoken));
      },
      onError: (msg) => {
        notify(msg, 'error');
        setListening(false);
      },
      onEnd: () => {
        setListening(false);
        stopMicRef.current = null;
      },
    });
  };

  const handleTranslateTurn = async (
    turn: ScreenCopilotTurn,
    target: Exclude<ScreenCopilotLanguage, 'AUTO'>
  ) => {
    const hasCompatKey =
      isOpenAiCompatProvider(providerSettings.activeProvider) &&
      getActiveCompatConfig(providerSettings).apiKey.trim().length > 0;
    if ((!resolvedAiKey.apiKey && !hasCompatKey) || translatingTurnId) return;
    setTranslatingTurnId(turn.id);
    try {
      const translated = await translateUnifiedAiText({
        apiKey: resolvedAiKey.apiKey,
        model: resolvedAiKey.model,
        text: turn.text,
        target,
      });
      setTurns((prev) => prev.map((t) => (t.id === turn.id ? { ...t, text: translated } : t)));
      notify(`Translated reply to ${target}.`, 'success');
    } catch (err) {
      notify(err instanceof Error ? err.message : 'Translation failed.', 'error');
    } finally {
      setTranslatingTurnId(null);
    }
  };

  const handleShareTurnToTeamChat = async (turn: ScreenCopilotTurn) => {
    const summary = `[GVPL Dost • ${turn.screenTitle || screenSnapshot.screenTitle}]\n${turn.text.slice(0, 700)}`;
    const res = await sendTeamMessage('GENERAL', summary, '', '', 'NORMAL');
    if (res.ok) {
      notify('Posted GVPL Dost insight to #GENERAL Team Chat.', 'success');
    } else {
      notify(res.error || 'Could not share to Team Chat.', 'error');
    }
  };

  const handleRunPowerCommand = (cmd: AiPowerCommand) => {
    if (cmd.id === 'cmd_explain_screen' && !resolvedAiKey.apiKey) {
      setExplainGuideOpen(true);
      return;
    }
    void runScreenAnalysis(cmd.prompt, false);
  };

  if (!screenCopilotOpen) return null;

  return (
    <aside
      aria-label="GVPL Dost AI Copilot"
      className="fixed inset-y-0 right-0 z-40 flex w-full max-w-[460px] flex-col border-l border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl lg:static lg:z-auto lg:w-[445px] xl:w-[480px] lg:shrink-0 lg:shadow-none"
    >
      {/* Header */}
      <div className="flex items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-3.5 py-2.5">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            <GvplDostEmblem size={30} state={emblemState} />
          </div>
          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <h2 className="text-xs font-extrabold tracking-tight text-[var(--gvpl-text)] truncate">
                GVPL Dost AI
              </h2>
              <span className="rounded bg-[var(--gvpl-accent-soft)] px-1.5 py-0.5 text-[9px] font-bold uppercase text-[var(--gvpl-accent)]">
                DOST 3.0
              </span>
              <AiProviderQuickBadge
                compact
                onOpenSettings={() => {
                  setScreenCopilotOpen(false);
                  setDestination('AI_SETTINGS');
                }}
              />
            </div>
            <p className="text-[10px] font-medium text-[var(--gvpl-text-meta)] truncate">
              {screenSnapshot.screenTitle} • FY {financialYear}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-1 shrink-0">
          <button
            type="button"
            onClick={() => setExplainGuideOpen(true)}
            title="Guideline (?) — Offline + Live Section & Field Guide"
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
          >
            <HelpCircle className="h-3.5 w-3.5" />
            <span>Guideline</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setTeachPrefill(null);
              setTrainModalOpen(true);
            }}
            title="Train My AI — Manage SOP Rules & Learned Memory"
            aria-label="Train My AI"
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <GraduationCap className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
          </button>

          <button
            type="button"
            onClick={() => setCommandDrawerOpen(true)}
            title="Open 108 AI Power Commands (/)"
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
          >
            <Command className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
            <span>108</span>
          </button>

          <button
            type="button"
            onClick={() => {
              lastAutoAnalyzedKeyRef.current = screenSnapshot.screenKey;
              void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true);
            }}
            disabled={loading}
            title="Analyze Current Screen"
            aria-label="Analyze Current Screen"
            className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-1.5 text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-45"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin text-[var(--gvpl-accent)]' : ''}`} />
          </button>

          {turns.length > 0 && (
            <button
              type="button"
              onClick={() => {
                stopSpeaking();
                setSpeakingTurnId(null);
                setTurns([]);
                lastAutoAnalyzedKeyRef.current = '';
              }}
              title="Clear Chat"
              aria-label="Clear GVPL Dost Chat"
              className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-1.5 text-[var(--gvpl-text-sec)] hover:border-rose-400 hover:text-rose-500"
            >
              <Trash2 className="h-3.5 w-3.5" />
            </button>
          )}

          <button
            type="button"
            onClick={() => setScreenCopilotOpen(false)}
            title="Close GVPL Dost"
            aria-label="Close GVPL Dost"
            className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-1.5 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>

      {/* Vibe, Humor & Language Strip */}
      <div className="flex flex-wrap items-center justify-between gap-1.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5">
        <div className="inline-flex rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-0.5 text-[10px] font-bold">
          {(
            [
              { id: 'FUNNY_DOST', label: 'Dost Hinglish' },
              { id: 'SIMPLE_HINDI', label: 'Hindi' },
              { id: 'EXECUTIVE', label: 'Boss Brief' },
            ] as Array<{ id: AiPersonaVibe; label: string }>
          ).map((v) => (
            <button
              key={v.id}
              type="button"
              onClick={() => updatePrefs({ vibe: v.id })}
              className={`rounded px-2 py-0.5 transition-colors ${
                prefs.vibe === v.id
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              {v.label}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-1.5">
          <select
            aria-label="Humor Level"
            value={prefs.humorLevel}
            onChange={(e) => updatePrefs({ humorLevel: e.target.value as AiHumorLevel })}
            className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--gvpl-text)]"
          >
            <option value="PLAYFUL">Humor: Playful</option>
            <option value="SUBTLE">Humor: Light</option>
            <option value="OFF">Humor: Strict</option>
          </select>

          <select
            aria-label="Language Mode"
            value={languageMode}
            onChange={(e) => updatePrefs({ language: e.target.value as ScreenCopilotLanguage })}
            className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--gvpl-text)]"
          >
            {AI_LANGUAGE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                Lang: {opt.shortLabel}
              </option>
            ))}
          </select>

          {isTtsSupported() && (
            <>
              <select
                aria-label="Voice Playback Speed"
                value={prefs.playbackRate || 1.0}
                onChange={(e) => updatePrefs({ playbackRate: Number(e.target.value) })}
                className="rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-1 py-0.5 text-[10px] font-mono font-semibold text-[var(--gvpl-text)]"
              >
                {TTS_SPEED_OPTIONS.map((spd) => (
                  <option key={spd} value={spd}>
                    {spd}x
                  </option>
                ))}
              </select>
              <button
                type="button"
                onClick={() => {
                  if (prefs.autoSpeak) {
                    stopSpeaking();
                    setSpeakingTurnId(null);
                    setSpeechPaused(false);
                  }
                  updatePrefs({ autoSpeak: !prefs.autoSpeak });
                }}
                title={prefs.autoSpeak ? 'Auto-Speak ON (Click to mute)' : 'Auto-Speak OFF'}
                aria-label="Toggle Auto Speak"
                className={`rounded border p-1 ${
                  prefs.autoSpeak
                    ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                    : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-meta)]'
                }`}
              >
                {prefs.autoSpeak ? <Volume2 className="h-3 w-3" /> : <VolumeX className="h-3 w-3" />}
              </button>
            </>
          )}
        </div>
      </div>

      {/* Screen Changed Notification Banner */}
      {screenChangedAfterAnalysis && (
        <div className="flex items-center justify-between gap-2 border-b border-sky-300 bg-sky-50 px-3.5 py-2 text-[11px] text-sky-900 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-200">
          <span className="truncate font-semibold">
            Switched to <strong>{screenSnapshot.screenTitle}</strong>
          </span>
          <button
            type="button"
            disabled={loading}
            onClick={() => {
              lastAutoAnalyzedKeyRef.current = screenSnapshot.screenKey;
              void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true);
            }}
            className="shrink-0 rounded bg-[var(--gvpl-accent)] px-2.5 py-1 text-[10px] font-bold text-white hover:opacity-90"
          >
            Analyze New Screen
          </button>
        </div>
      )}

      {/* Proactive Screen Anomaly Coach Banner */}
      {screenSnapshot.anomalyTips.length > 0 && (
        <div className="flex items-center justify-between gap-2 border-b border-amber-300/70 bg-amber-50/80 px-3 py-1.5 text-[11px] text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
          <div className="flex items-center gap-1.5 min-w-0">
            <AlertTriangle className="h-3.5 w-3.5 shrink-0 text-amber-600 dark:text-amber-400" />
            <span className="truncate font-semibold">{screenSnapshot.anomalyTips[0].title}</span>
          </div>
          <button
            type="button"
            disabled={loading}
            onClick={() => void runScreenAnalysis(screenSnapshot.anomalyTips[0].fixPrompt, false)}
            className="shrink-0 rounded bg-amber-600 px-2 py-0.5 text-[10px] font-bold text-white hover:bg-amber-500 disabled:opacity-45"
          >
            Fix with Dost
          </button>
        </div>
      )}

      {/* Offline Brain Info Pill when no Cloud API key configured */}
      {resolvedAiKey.source === 'NONE' && (
        <div className="flex items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-1.5 text-[10px] text-[var(--gvpl-text-sec)]">
          <span className="inline-flex items-center gap-1.5 truncate">
            <KeyRound className="h-3 w-3 text-[var(--gvpl-accent)] shrink-0" />
            <span>Offline ERP Brain active — works without API key. Add Gemini key for image vision.</span>
          </span>
          <button
            type="button"
            onClick={() => setDestination('AI_SETTINGS')}
            className="shrink-0 font-bold text-[var(--gvpl-accent)] hover:underline"
          >
            AI Key
          </button>
        </div>
      )}

      {/* Quick Prompts & 1-Click ERP Remarks */}
      <div className="space-y-1.5 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2">
        <div className="flex items-center gap-1.5 overflow-x-auto">
          <Sparkles className="h-3.5 w-3.5 shrink-0 text-[var(--gvpl-accent)]" />
          <button
            type="button"
            onClick={() => setExplainGuideOpen(true)}
            className="shrink-0 rounded-full border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-accent-soft)] px-2.5 py-1 text-[10px] font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
          >
            Screen Guideline
          </button>
          {screenSnapshot.quickPrompts.map((qp, idx) => (
            <button
              key={idx}
              type="button"
              disabled={loading}
              onClick={() => void runScreenAnalysis(qp, false)}
              className="shrink-0 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] disabled:opacity-45"
            >
              {qp}
            </button>
          ))}
        </div>

        {/* 1-Click ERP Remark + Voice Suite */}
        <div className="flex items-center gap-1 overflow-x-auto">
          <FileText className="h-3 w-3 shrink-0 text-[var(--gvpl-text-meta)]" />
          <span className="shrink-0 text-[9px] font-bold uppercase text-[var(--gvpl-text-meta)] mr-0.5">
            Remark + Voice:
          </span>
          {(
            [
              { domain: 'QC', label: 'QC Remark' },
              { domain: 'STORE_GRN', label: 'Store/GRN' },
              { domain: 'REJECTION', label: 'Rejection' },
              { domain: 'DISPATCH', label: 'Dispatch' },
              { domain: 'VENDOR', label: 'Vendor' },
            ] as Array<{ domain: ErpRemarkDomain; label: string }>
          ).map((chip) => (
            <button
              key={chip.domain}
              type="button"
              disabled={loading}
              onClick={() => handleQuickRemark(chip.domain, chip.label)}
              className="shrink-0 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-0.5 text-[10px] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
            >
              {chip.label}
            </button>
          ))}
        </div>
      </div>

      {/* Chat & Reports Body */}
      <div className="flex-1 overflow-y-auto p-3.5 space-y-3">
        {turns.length === 0 && !loading && (
          <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-5 text-center space-y-2.5">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <GvplDostEmblem size={34} state={emblemState} />
            </div>
            <div className="text-xs font-extrabold text-[var(--gvpl-text)]">
              GVPL Dost Ready — {screenSnapshot.screenTitle}
            </div>
            <p className="text-[11px] text-[var(--gvpl-text-sec)] leading-relaxed">
              Ask in your selected language, attach a bill/MTC/slip photo, browse <span className="font-mono font-bold">/commands</span> for 108 AI powers, or confirm 1-click ERP Action Cards.
            </p>
            <div className="flex flex-wrap items-center justify-center gap-2 pt-1">
              <button
                type="button"
                onClick={() => void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true)}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white"
              >
                Analyze Screen
              </button>
              <button
                type="button"
                onClick={() => setExplainGuideOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3.5 py-1.5 text-xs font-bold text-[var(--gvpl-text)]"
              >
                <HelpCircle className="h-3.5 w-3.5 text-[var(--gvpl-accent)]" />
                Guideline (?)
              </button>
            </div>
          </div>
        )}

        {turns.map((turn) => (
          <div key={turn.id} className={turn.role === 'user' ? 'flex justify-end' : 'flex justify-start'}>
            {turn.role === 'user' ? (
              <div className="max-w-[90%] rounded-xl bg-[var(--gvpl-accent)] px-3 py-2 text-xs text-white space-y-1.5 shadow-sm">
                {turn.imagePreviewUrl && (
                  <img
                    src={turn.imagePreviewUrl}
                    alt="Attached screen or slip capture"
                    className="max-h-36 w-auto rounded-lg border border-white/25 object-contain"
                  />
                )}
                <p className="leading-relaxed whitespace-pre-wrap">{turn.text}</p>
              </div>
            ) : turn.error ? (
              <div className="w-full rounded-xl border border-rose-300 bg-rose-50 p-3 text-xs text-rose-800 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-200 flex items-start gap-2">
                <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
                <div className="space-y-1">
                  <div className="font-bold">Analysis Error</div>
                  <p>{turn.text}</p>
                </div>
              </div>
            ) : (
              <div className="w-full rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 space-y-2.5 shadow-sm">
                <div className="flex items-center justify-between gap-2 text-[10px] font-bold text-[var(--gvpl-text-meta)]">
                  <span className="truncate uppercase">
                    {turn.screenTitle || screenSnapshot.screenTitle}
                  </span>
                  <div className="flex items-center gap-1.5 shrink-0">
                    {turn.isFallbackOffline && (
                      <span className="rounded bg-amber-100 px-1.5 py-0.5 text-[9px] font-bold text-amber-800 dark:bg-amber-950/60 dark:text-amber-300">
                        Offline Brain
                      </span>
                    )}
                    <span className="font-mono">{turn.modelUsed || resolvedAiKey.model}</span>
                  </div>
                </div>

                {(turn.isFallbackOffline || turn.fallbackReason) && !dismissedFallbackTurnIds[turn.id] && (
                  <div className="flex flex-wrap items-start justify-between gap-2 rounded-lg border border-amber-300/60 bg-amber-50/60 px-2.5 py-1.5 text-[10px] text-amber-900 dark:border-amber-800 dark:bg-amber-950/30 dark:text-amber-200">
                    <span className="min-w-0 flex-1 break-words leading-snug">
                      {turn.fallbackReason || 'Answered locally from live ERP data'}
                    </span>
                    <div className="flex shrink-0 items-center gap-2">
                      {resolvedAiKey.apiKey && turn.isFallbackOffline && (
                        <button
                          type="button"
                          disabled={loading}
                          onClick={() => void runScreenAnalysis(turn.questionAsked || DEFAULT_AUTO_ANALYZE_PROMPT, false)}
                          className="font-bold text-[var(--gvpl-accent)] hover:underline"
                        >
                          Retry Cloud
                        </button>
                      )}
                      <button
                        type="button"
                        aria-label="Dismiss fallback notice"
                        onClick={() => setDismissedFallbackTurnIds((prev) => ({ ...prev, [turn.id]: true }))}
                        className="rounded p-0.5 text-amber-800/80 hover:bg-amber-200/60 dark:text-amber-200/80 dark:hover:bg-amber-900/50"
                      >
                        <X className="h-3 w-3" />
                      </button>
                    </div>
                  </div>
                )}

                {getActiveCompatConfig(providerSettings).showThinkingProcess && turn.reasoningContent && (
                  <CollapsibleThinkingBlock
                    reasoning={turn.reasoningContent}
                    isStreaming={Boolean(turn.isStreaming)}
                    hasContent={turn.text.trim().length > 0}
                  />
                )}

                {turn.isStreaming && !turn.text ? (
                  <div className="text-[11px] italic text-[var(--gvpl-text-meta)]">
                    Generating response...
                  </div>
                ) : (
                  <FormattedReportBody text={turn.text} />
                )}

                {/* 1-Click Editable ERP Action Preview Cards */}
                {turn.actions && turn.actions.length > 0 && (
                  <div className="space-y-2 pt-2 border-t border-[var(--gvpl-border)]">
                    <div className="text-[10px] font-extrabold uppercase tracking-wide text-[var(--gvpl-accent)]">
                      1-Click ERP Actions
                    </div>
                    <div className="flex flex-wrap gap-2">
                      {turn.actions.map((act, aIdx) => (
                        <AiActionPreviewCard
                          key={act.id || `${turn.id}_act_${aIdx}`}
                          action={act}
                          bridge={actionBridge}
                        />
                      ))}
                    </div>
                  </div>
                )}

                {/* Dynamic Follow-up Chips */}
                {turn.followUps && turn.followUps.length > 0 && (
                  <div className="flex flex-wrap items-center gap-1.5 pt-1.5 border-t border-[var(--gvpl-border)]">
                    <span className="text-[10px] font-bold text-[var(--gvpl-text-meta)]">Next:</span>
                    {turn.followUps.map((f, fIdx) => (
                      <button
                        key={fIdx}
                        type="button"
                        disabled={loading}
                        onClick={() => void runScreenAnalysis(f, false)}
                        className="rounded-full border border-[var(--gvpl-accent)]/35 bg-[var(--gvpl-card)] px-2.5 py-1 text-[10px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
                      >
                        {f}
                      </button>
                    ))}
                  </div>
                )}

                {/* Report Export, Voice (Play/Pause/Stop), Feedback & Translate Toolbar */}
                <div className="flex flex-wrap items-center gap-1.5 pt-2 border-t border-[var(--gvpl-border)]">
                  {isTtsSupported() && (
                    <>
                      <button
                        type="button"
                        onClick={() => {
                          if (speakingTurnId === turn.id) {
                            stopSpeaking();
                            setSpeakingTurnId(null);
                            setSpeechPaused(false);
                          } else {
                            startTurnSpeech(turn.id, turn.text);
                          }
                        }}
                        className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[10px] font-bold ${
                          speakingTurnId === turn.id
                            ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)] text-white'
                            : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]'
                        }`}
                      >
                        {speakingTurnId === turn.id ? <VolumeX className="h-3 w-3" /> : <Volume2 className="h-3 w-3" />}
                        {speakingTurnId === turn.id ? 'Stop' : 'Speak'}
                      </button>
                      {speakingTurnId === turn.id && (
                        <button
                          type="button"
                          onClick={() => {
                            if (speechPaused) {
                              resumeSpeaking();
                              setSpeechPaused(false);
                            } else {
                              pauseSpeaking();
                              setSpeechPaused(true);
                            }
                          }}
                          className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)]"
                        >
                          {speechPaused ? <Play className="h-3 w-3" /> : <Pause className="h-3 w-3" />}
                          {speechPaused ? 'Resume' : 'Pause'}
                        </button>
                      )}
                    </>
                  )}

                  {/* Feedback & Teach AI */}
                  <button
                    type="button"
                    title="Helpful Reply (Save to Learning Memory)"
                    aria-label="Helpful Reply"
                    onClick={() => {
                      setTurns((prev) =>
                        prev.map((t) => (t.id === turn.id ? { ...t, feedback: 'UP' } : t))
                      );
                      void recordAiMessageFeedback({
                        prompt: turn.questionAsked || screenSnapshot.screenTitle,
                        responseSnippet: turn.text,
                        helpful: true,
                        moduleScope: destination,
                        languageHint: languageMode,
                      });
                    }}
                    className={`rounded border p-1 ${
                      turn.feedback === 'UP'
                        ? 'border-emerald-500 bg-emerald-50 text-emerald-600'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:text-emerald-600'
                    }`}
                  >
                    <ThumbsUp className="h-3 w-3" />
                  </button>
                  <button
                    type="button"
                    title="Needs Correction (Teach AI)"
                    aria-label="Teach AI Correction"
                    onClick={() => {
                      setTurns((prev) =>
                        prev.map((t) => (t.id === turn.id ? { ...t, feedback: 'DOWN' } : t))
                      );
                      void recordAiMessageFeedback({
                        prompt: turn.questionAsked || screenSnapshot.screenTitle,
                        responseSnippet: turn.text,
                        helpful: false,
                        moduleScope: destination,
                        languageHint: languageMode,
                      });
                      setTeachPrefill({
                        title: `Rule for ${screenSnapshot.screenTitle}`.slice(0, 80),
                        instruction: `When answering "${(turn.questionAsked || '').slice(0, 80)}", follow: `,
                        moduleScope: destination,
                      });
                      setTrainModalOpen(true);
                    }}
                    className={`rounded border p-1 ${
                      turn.feedback === 'DOWN'
                        ? 'border-rose-500 bg-rose-50 text-rose-600'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)] hover:text-rose-600'
                    }`}
                  >
                    <ThumbsDown className="h-3 w-3" />
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setTeachPrefill({
                        title: `SOP: ${screenSnapshot.screenTitle}`.slice(0, 80),
                        instruction: turn.text.slice(0, 260),
                        moduleScope: destination,
                      });
                      setTrainModalOpen(true);
                    }}
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                  >
                    <GraduationCap className="h-3 w-3" /> Teach
                  </button>

                  {(
                    [
                      { target: 'ENGLISH', label: 'EN', title: 'Translate to English' },
                      { target: 'HINDI', label: 'HI', title: 'Translate to Hindi' },
                      { target: 'GUJARATI', label: 'GU', title: 'Translate to Gujarati' },
                      { target: 'MARATHI', label: 'MR', title: 'Translate to Marathi' },
                      { target: 'TAMIL', label: 'TA', title: 'Translate to Tamil' },
                    ] as Array<{ target: Exclude<ScreenCopilotLanguage, 'AUTO'>; label: string; title: string }>
                  ).map((item) => (
                    <button
                      key={item.target}
                      type="button"
                      disabled={translatingTurnId === turn.id || !resolvedAiKey.apiKey}
                      onClick={() => void handleTranslateTurn(turn, item.target)}
                      title={item.title}
                      className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-45"
                    >
                      {item.target === 'ENGLISH' && <Languages className="h-3 w-3" />}
                      {translatingTurnId === turn.id ? '...' : item.label}
                    </button>
                  ))}

                  <button
                    type="button"
                    onClick={() => void handleShareTurnToTeamChat(turn)}
                    title="Post insight to #GENERAL Team Chat"
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <Share2 className="h-3 w-3" /> Team Chat
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      const ok = printAiReportPdf({
                        screenTitle: turn.screenTitle || screenSnapshot.screenTitle,
                        financialYear,
                        company: companyInfo,
                        modelUsed: turn.modelUsed || resolvedAiKey.model,
                        question: turn.questionAsked,
                        rawText: turn.text,
                      });
                      if (!ok) {
                        notify('Allow popups for GVPL Nexus ERP to open print/PDF preview.', 'error');
                      }
                    }}
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <Printer className="h-3 w-3" /> PDF
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      const count = exportAiReportToCsv(
                        turn.screenTitle || screenSnapshot.screenTitle,
                        turn.text
                      );
                      notify(`Exported ${count} report row(s) to CSV.`, 'success');
                    }}
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <FileSpreadsheet className="h-3 w-3" /> CSV
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      void navigator.clipboard?.writeText(turn.text);
                      notify('Copied to clipboard.', 'success');
                    }}
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
                  >
                    <Copy className="h-3 w-3" />
                  </button>
                </div>
              </div>
            )}
          </div>
        ))}

        {loading && (
          <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 flex items-center gap-3 text-xs text-[var(--gvpl-text-sec)]">
            <GvplDostEmblem size={28} state="THINKING" />
            <span>GVPL Dost {screenSnapshot.screenTitle} padh raha hai...</span>
          </div>
        )}
        <div ref={messagesEndRef} />
      </div>

      {/* Bottom Input Composer */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void runScreenAnalysis(prompt, false);
        }}
        className="relative border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2"
      >
        {/* Slash Autocomplete Menu */}
        {slashSuggestions.length > 0 && (
          <div className="absolute bottom-full left-3 right-3 mb-1.5 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-1.5 shadow-xl space-y-1 max-h-48 overflow-y-auto">
            {slashSuggestions.map((cmd) => (
              <button
                key={cmd.id}
                type="button"
                onClick={() => {
                  setPrompt('');
                  handleRunPowerCommand(cmd);
                }}
                className="flex w-full items-center justify-between gap-2 rounded-lg px-2.5 py-1.5 text-left text-xs hover:bg-[var(--gvpl-accent-soft)]"
              >
                <div className="min-w-0">
                  <span className="font-mono text-[11px] font-bold text-[var(--gvpl-accent)] mr-2">
                    {cmd.slash}
                  </span>
                  <span className="font-semibold text-[var(--gvpl-text)]">{cmd.title}</span>
                </div>
                <span className="text-[10px] text-[var(--gvpl-text-meta)] shrink-0">{cmd.category}</span>
              </button>
            ))}
          </div>
        )}

        {imagePreviewUrl && (
          <div className="flex items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2">
            <div className="flex items-center gap-2 min-w-0">
              <img src={imagePreviewUrl} alt="Slip or screen preview" width={40} height={40} decoding="async" className="h-10 w-10 rounded object-cover border border-[var(--gvpl-border)]" />
              <div className="min-w-0">
                <div className="truncate text-[11px] font-bold text-[var(--gvpl-text)]">
                  {attachedImage?.name || 'Attached Image'}
                </div>
                <button
                  type="button"
                  onClick={() =>
                    void runScreenAnalysis(
                      'Is photo/slip/MTC/challan ko read karke sari details extract karo aur sahi GVPL ERP Action Preview Card banao.',
                      false
                    )
                  }
                  className="text-[10px] font-bold text-[var(--gvpl-accent)] hover:underline"
                >
                  Extract Slip into Action Card
                </button>
              </div>
            </div>
            <button
              type="button"
              onClick={() => {
                setAttachedImage(null);
                setImagePreviewUrl('');
              }}
              aria-label="Remove attached image"
              className="rounded p-1 text-[var(--gvpl-text-sec)] hover:text-rose-500"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        <div className="flex items-center gap-1.5">
          <input
            ref={fileInputRef}
            type="file"
            accept="image/*"
            onChange={(e) => void handleAttachFile(e)}
            className="hidden"
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            disabled={loading || resolvedAiKey.source === 'NONE'}
            title={
              resolvedAiKey.source === 'NONE'
                ? 'Add a Gemini API key in AI Settings for image scanning'
                : 'Attach Screenshot, Handwritten Slip, MTC or Defect Photo'
            }
            aria-label="Attach Screenshot or Photo"
            className="shrink-0 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] disabled:opacity-45"
          >
            <ImagePlus className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={handleToggleMic}
            disabled={loading}
            title={listening ? 'Stop Voice Mic' : 'Voice Input'}
            aria-label={listening ? 'Stop Voice Mic' : 'Voice Input Mic'}
            className={`shrink-0 rounded-lg border p-2 transition-colors disabled:opacity-45 ${
              listening
                ? 'border-rose-500 bg-rose-500 text-white animate-pulse'
                : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]'
            }`}
          >
            {listening ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
          </button>

          <input
            type="text"
            value={prompt}
            onChange={(e) => setPrompt(e.target.value)}
            onPaste={(e) => void handlePasteImage(e)}
            disabled={loading}
            placeholder="Ask anything, type /commands, or request a remark with voice..."
            className="flex-1 min-w-0 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:border-[var(--gvpl-accent)] focus:outline-none disabled:opacity-45"
          />

          {loading ? (
            <button
              type="button"
              onClick={() => abortControllerRef.current?.abort()}
              aria-label="Stop AI generation"
              data-testid="screen_copilot_stop_btn"
              className="shrink-0 rounded-lg bg-rose-600 p-2 text-white hover:bg-rose-700"
            >
              <Square className="h-4 w-4" />
            </button>
          ) : (
            <button
              type="submit"
              disabled={!prompt.trim()}
              aria-label="Send to GVPL Dost"
              className="shrink-0 rounded-lg bg-[var(--gvpl-accent)] p-2 text-white hover:opacity-95 disabled:opacity-45"
            >
              <Send className="h-4 w-4" />
            </button>
          )}
        </div>
      </form>

      <AiCommandDrawer
        open={commandDrawerOpen}
        onClose={() => setCommandDrawerOpen(false)}
        favoriteIds={prefs.favoriteCommandIds}
        onToggleFavorite={(id) => setPrefs((prev) => toggleFavoriteCommand(prev, id))}
        onRunCommand={handleRunPowerCommand}
      />

      <TrainAiModal
        open={trainModalOpen}
        onClose={() => setTrainModalOpen(false)}
        prefill={teachPrefill}
      />
    </aside>
  );
};
