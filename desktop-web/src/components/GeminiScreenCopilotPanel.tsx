import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowRight,
  Copy,
  FileSpreadsheet,
  ImagePlus,
  KeyRound,
  Printer,
  RefreshCw,
  Send,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { GeminiEmblem } from './GeminiEmblem';
import { scanErpHealth } from '../lib/erpDiagnostics';
import { buildScreenContext } from '../lib/screenContextBuilder';
import { exportAiReportToCsv, parseReportBlocks, printAiReportPdf } from '../lib/screenReportExport';
import {
  callGeminiScreenCopilot,
  type AgentAction,
  type AttachedScreenImage,
  type ScreenCopilotLanguage,
  type ScreenCopilotTurn,
} from '../lib/geminiAi';

const DEFAULT_AUTO_ANALYZE_PROMPT =
  'Is screen par jo live data aur active controls dikh rahe hain uska Executive Summary, Key Findings / Data Breakdown table, aur koi missing field, mismatch, alert ya next action item ho toh structured report banao.';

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

  // Resize large screenshots down cleanly to max 1280px so Gemini API stays fast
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
    salesSubSection,
    financialYear,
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
    smartAlerts,
    resolvedAiKey,
    sharedAiConfig,
    legacyFlags,
    setAutoFixOpen,
    setAgentDraftAction,
    notify,
  } = useErp();

  const [languageMode, setLanguageMode] = useState<ScreenCopilotLanguage>('AUTO');
  const [turns, setTurns] = useState<ScreenCopilotTurn[]>([]);
  const [prompt, setPrompt] = useState('');
  const [loading, setLoading] = useState(false);
  const [attachedImage, setAttachedImage] = useState<AttachedScreenImage | null>(null);
  const [imagePreviewUrl, setImagePreviewUrl] = useState<string>('');
  const lastAutoAnalyzedKeyRef = useRef<string>('');
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const diagnostics = useMemo(
    () =>
      scanErpHealth({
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
    ]
  );

  // Build snapshot on open and whenever destination / tab / data changes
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

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [turns, loading]);

  const executeAgentAction = (act: AgentAction) => {
    if (act.type === 'OPEN_AUTOFIX') {
      setAutoFixOpen(true);
      return;
    }
    if (act.type === 'OPEN_PR') {
      setAgentDraftAction({ type: 'OPEN_PR', payload: act.payload || {} });
      setPurchaseSubSection('PURCHASE_INDENT');
      setDestination('PURCHASE');
      return;
    }
    if (act.type === 'OPEN_PRC') {
      setAgentDraftAction({ type: 'OPEN_PRC', payload: act.payload || {} });
      setProductionSubSection('SOP_DESK');
      setDestination('PRODUCTION');
      return;
    }
    if (act.type === 'OPEN_OUTSOURCE') {
      setAgentDraftAction({ type: 'OPEN_OUTSOURCE', payload: act.payload || {} });
      setProductionSubSection('OUTSOURCE');
      setDestination('PRODUCTION');
      return;
    }
    if (act.type === 'OPEN_QC') {
      setAgentDraftAction({ type: 'OPEN_QC', payload: act.payload || {} });
      setDestination('QUALITY_NDT');
      return;
    }
    if (act.type === 'OPEN_MAINTENANCE') {
      setAgentDraftAction({ type: 'OPEN_MAINTENANCE', payload: act.payload || {} });
      setDestination('MAINTENANCE');
      return;
    }
    if (act.type === 'OPEN_SALES') {
      setAgentDraftAction({ type: 'OPEN_SALES', payload: act.payload || {} });
      setDestination('SALES');
      return;
    }
    if (act.destination) {
      setDestination(act.destination);
      if (act.destination === 'ITEM_MASTER' && act.subSection) setItemSubSection(act.subSection as never);
      if (act.destination === 'PURCHASE' && act.subSection) setPurchaseSubSection(act.subSection as never);
      if (act.destination === 'STORE' && act.subSection) setStoreSubSection(act.subSection as never);
      if (act.destination === 'PRODUCTION' && act.subSection) setProductionSubSection(act.subSection as never);
      if (act.destination === 'OUTSOURCE') setProductionSubSection('OUTSOURCE');
    }
  };

  const runScreenAnalysis = async (userQuestion: string, isAutoAnalysis = false) => {
    const q = userQuestion.trim();
    if (!q || loading) return;
    if (!resolvedAiKey.apiKey) {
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

    const imgToSend = attachedImage;
    const previewToShow = imagePreviewUrl;
    if (!isAutoAnalysis) {
      setPrompt('');
    }
    setAttachedImage(null);
    setImagePreviewUrl('');

    setTurns((prev) => [
      ...prev,
      {
        id: `u_${Date.now()}`,
        role: 'user',
        text: isAutoAnalysis ? `Auto-Analyze Screen: ${activeSnapshot.screenTitle}` : q,
        screenTitle: activeSnapshot.screenTitle,
        imagePreviewUrl: previewToShow || undefined,
      },
    ]);

    setLoading(true);
    try {
      const agentEnabled = !legacyFlags.legacyStaticAiMode && (sharedAiConfig?.aiAgentEnabled ?? true);
      const reply = await callGeminiScreenCopilot({
        apiKey: resolvedAiKey.apiKey,
        model: resolvedAiKey.model,
        prompt: q,
        screenContext: activeSnapshot.contextText,
        history: turns,
        attachedImage: imgToSend,
        agentEnabled,
        languageMode,
      });

      lastAutoAnalyzedKeyRef.current = activeSnapshot.screenKey;
      setTurns((prev) => [
        ...prev,
        {
          id: `a_${Date.now()}`,
          role: 'assistant',
          text: reply.text,
          screenTitle: activeSnapshot.screenTitle,
          questionAsked: isAutoAnalysis ? 'Auto Screen Analysis' : q,
          actions: reply.actions,
          modelUsed: reply.modelUsed,
        },
      ]);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Screen analysis failed.';
      setTurns((prev) => [
        ...prev,
        {
          id: `e_${Date.now()}`,
          role: 'assistant',
          text: msg,
          screenTitle: activeSnapshot.screenTitle,
          error: true,
        },
      ]);
    } finally {
      setLoading(false);
    }
  };

  // Auto-analyze current screen when panel opens for the first time on a screenKey
  useEffect(() => {
    if (!screenCopilotOpen) return;
    if (!resolvedAiKey.apiKey) return;
    if (loading) return;
    if (turns.length === 0 && lastAutoAnalyzedKeyRef.current !== screenSnapshot.screenKey) {
      lastAutoAnalyzedKeyRef.current = screenSnapshot.screenKey;
      void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [screenCopilotOpen, resolvedAiKey.apiKey]);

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

  if (!screenCopilotOpen) return null;

  return (
    <aside
      aria-label="Gemini Screen Analysis Copilot"
      className="fixed inset-y-0 right-0 z-40 flex w-full max-w-[440px] flex-col border-l border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl lg:static lg:z-auto lg:w-[430px] xl:w-[465px] lg:shrink-0 lg:shadow-none"
    >
      {/* Header */}
      <div className="flex items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-3.5 py-2.5">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
            <GeminiEmblem size={22} analyzing={loading} active />
          </div>
          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <h2 className="text-xs font-extrabold tracking-tight text-[var(--gvpl-text)] truncate">
                Gemini Screen Copilot
              </h2>
              <span className="rounded bg-[var(--gvpl-accent-soft)] px-1.5 py-0.5 text-[9px] font-bold uppercase text-[var(--gvpl-accent)]">
                LIVE
              </span>
            </div>
            <p className="text-[10px] font-medium text-[var(--gvpl-text-meta)] truncate">
              {screenSnapshot.screenTitle} • FY {financialYear}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-1 shrink-0">
          <button
            type="button"
            onClick={() => {
              lastAutoAnalyzedKeyRef.current = screenSnapshot.screenKey;
              void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true);
            }}
            disabled={loading || !resolvedAiKey.apiKey}
            title="Re-Analyze Current Screen"
            className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px] font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] disabled:opacity-45"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin text-[var(--gvpl-accent)]' : ''}`} />
            <span className="hidden sm:inline">Analyze</span>
          </button>

          {turns.length > 0 && (
            <button
              type="button"
              onClick={() => {
                setTurns([]);
                lastAutoAnalyzedKeyRef.current = '';
              }}
              title="Clear Chat"
              aria-label="Clear Screen Copilot Chat"
              className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-1.5 text-[var(--gvpl-text-sec)] hover:border-rose-400 hover:text-rose-500"
            >
              <Trash2 className="h-3.5 w-3.5" />
            </button>
          )}

          <button
            type="button"
            onClick={() => setScreenCopilotOpen(false)}
            title="Close Screen Copilot"
            aria-label="Close Screen Copilot"
            className="rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-1.5 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>

      {/* Language Switcher + Model Badge */}
      <div className="flex items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3.5 py-2">
        <div className="inline-flex rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-0.5 text-[10px] font-bold">
          {(['AUTO', 'HINGLISH', 'ENGLISH'] as ScreenCopilotLanguage[]).map((mode) => (
            <button
              key={mode}
              type="button"
              onClick={() => setLanguageMode(mode)}
              className={`rounded px-2 py-0.5 transition-colors ${
                languageMode === mode
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              {mode === 'AUTO' ? 'Auto' : mode === 'HINGLISH' ? 'Hinglish' : 'English'}
            </button>
          ))}
        </div>

        <span className="text-[10px] font-mono text-[var(--gvpl-text-meta)] truncate">
          {resolvedAiKey.source === 'NONE' ? 'Key Needed' : resolvedAiKey.model}
        </span>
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

      {/* Missing API Key Banner */}
      {resolvedAiKey.source === 'NONE' && (
        <div className="m-3 rounded-xl border border-amber-300 bg-amber-50 p-3.5 text-xs text-amber-900 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200 space-y-2">
          <div className="flex items-center gap-2 font-bold">
            <KeyRound className="h-4 w-4 text-amber-600 shrink-0" />
            <span>Gemini API Key Required</span>
          </div>
          <p className="text-[11px] leading-relaxed">
            Screen analysis and report generation use your Personal Device Key or Shared Workspace Key from AI Settings.
          </p>
          <button
            type="button"
            onClick={() => setDestination('AI_SETTINGS')}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3 py-1.5 text-[11px] font-bold text-white"
          >
            Open AI Settings <ArrowRight className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      {/* Quick Prompts */}
      <div className="flex items-center gap-1.5 overflow-x-auto border-b border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2">
        <Sparkles className="h-3.5 w-3.5 shrink-0 text-[var(--gvpl-accent)]" />
        {screenSnapshot.quickPrompts.map((qp, idx) => (
          <button
            key={idx}
            type="button"
            disabled={loading || resolvedAiKey.source === 'NONE'}
            onClick={() => void runScreenAnalysis(qp, false)}
            className="shrink-0 rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1 text-[10px] font-semibold text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] disabled:opacity-45"
          >
            {qp}
          </button>
        ))}
      </div>

      {/* Chat & Reports Body */}
      <div className="flex-1 overflow-y-auto p-3.5 space-y-3">
        {turns.length === 0 && !loading && resolvedAiKey.source !== 'NONE' && (
          <div className="rounded-xl border border-dashed border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-5 text-center space-y-2">
            <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-full border border-[var(--gvpl-border)] bg-[var(--gvpl-card)]">
              <GeminiEmblem size={24} analyzing={false} active />
            </div>
            <div className="text-xs font-bold text-[var(--gvpl-text)]">
              Ready to Analyze {screenSnapshot.screenTitle}
            </div>
            <p className="text-[11px] text-[var(--gvpl-text-sec)]">
              Ask any question in Hinglish or English, paste/attach a screenshot, or click Analyze to build an audit report with PDF &amp; CSV export.
            </p>
            <button
              type="button"
              onClick={() => void runScreenAnalysis(DEFAULT_AUTO_ANALYZE_PROMPT, true)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white"
            >
              Analyze Active Screen
            </button>
          </div>
        )}

        {turns.map((turn) => (
          <div key={turn.id} className={turn.role === 'user' ? 'flex justify-end' : 'flex justify-start'}>
            {turn.role === 'user' ? (
              <div className="max-w-[90%] rounded-xl bg-[var(--gvpl-accent)] px-3 py-2 text-xs text-white space-y-1.5 shadow-sm">
                {turn.imagePreviewUrl && (
                  <img
                    src={turn.imagePreviewUrl}
                    alt="Attached screen capture"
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
                  <span className="font-mono">{turn.modelUsed || resolvedAiKey.model}</span>
                </div>

                <FormattedReportBody text={turn.text} />

                {/* Executable ERP Actions */}
                {turn.actions && turn.actions.length > 0 && (
                  <div className="flex flex-wrap gap-1.5 pt-1 border-t border-[var(--gvpl-border)]">
                    {turn.actions.map((act, aIdx) => (
                      <button
                        key={aIdx}
                        type="button"
                        onClick={() => executeAgentAction(act)}
                        className="inline-flex items-center gap-1 rounded-md border border-[var(--gvpl-accent)] bg-[var(--gvpl-accent-soft)] px-2.5 py-1 text-[10px] font-bold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
                      >
                        {act.label}
                        <ArrowRight className="h-3 w-3" />
                      </button>
                    ))}
                  </div>
                )}

                {/* Report Export Toolbar */}
                <div className="flex flex-wrap items-center gap-1.5 pt-2 border-t border-[var(--gvpl-border)]">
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
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
                  >
                    <Printer className="h-3 w-3" /> Print / Save PDF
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
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
                  >
                    <FileSpreadsheet className="h-3 w-3" /> Export CSV
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      void navigator.clipboard?.writeText(turn.text);
                      notify('Report copied to clipboard.', 'success');
                    }}
                    className="inline-flex items-center gap-1 rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-bold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)]"
                  >
                    <Copy className="h-3 w-3" /> Copy
                  </button>
                </div>
              </div>
            )}
          </div>
        ))}

        {loading && (
          <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3.5 flex items-center gap-3 text-xs text-[var(--gvpl-text-sec)]">
            <GeminiEmblem size={20} analyzing active />
            <span>Reading {screenSnapshot.screenTitle} and preparing grounded report...</span>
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
        className="border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] p-3 space-y-2"
      >
        {imagePreviewUrl && (
          <div className="flex items-center justify-between gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2">
            <div className="flex items-center gap-2 min-w-0">
              <img src={imagePreviewUrl} alt="Screenshot preview" className="h-10 w-10 rounded object-cover border border-[var(--gvpl-border)]" />
              <span className="truncate text-[11px] font-medium text-[var(--gvpl-text-sec)]">
                {attachedImage?.name || 'Attached Screenshot'}
              </span>
            </div>
            <button
              type="button"
              onClick={() => {
                setAttachedImage(null);
                setImagePreviewUrl('');
              }}
              aria-label="Remove attached screenshot"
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
            title="Attach Screenshot or Photo"
            aria-label="Attach Screenshot or Photo"
            className="shrink-0 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-accent)] disabled:opacity-45"
          >
            <ImagePlus className="h-4 w-4" />
          </button>

          <input
            type="text"
            value={prompt}
            onChange={(e) => setPrompt(e.target.value)}
            onPaste={(e) => void handlePasteImage(e)}
            disabled={loading || resolvedAiKey.source === 'NONE'}
            placeholder="Ask about this screen or request a report..."
            className="flex-1 min-w-0 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3 py-2 text-xs text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:border-[var(--gvpl-accent)] focus:outline-none disabled:opacity-45"
          />

          <button
            type="submit"
            disabled={loading || !prompt.trim() || resolvedAiKey.source === 'NONE'}
            aria-label="Send Screen Question"
            className="shrink-0 rounded-lg bg-[var(--gvpl-accent)] p-2 text-white hover:opacity-95 disabled:opacity-45"
          >
            <Send className="h-4 w-4" />
          </button>
        </div>
      </form>
    </aside>
  );
};
