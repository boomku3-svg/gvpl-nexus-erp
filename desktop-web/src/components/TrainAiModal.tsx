import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowRightCircle,
  BookOpen,
  CheckCircle2,
  Copy,
  Download,
  GraduationCap,
  MessageSquare,
  Plus,
  Search,
  ThumbsDown,
  ThumbsUp,
  ToggleLeft,
  ToggleRight,
  Trash2,
  Upload,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import {
  buildRulesExportJson,
  findDuplicateRule,
  parseRulesImportJson,
} from '../lib/aiSettingsEngine';
import type { AiLearningCategory, AiLearningRuleRecord } from '../types/erp';

const CATEGORIES: Array<{ id: AiLearningCategory; label: string }> = [
  { id: 'SOP_RULE', label: 'Company / Plant SOP Rule' },
  { id: 'TERMINOLOGY', label: 'Valve Terminology & Grades' },
  { id: 'REMARK_TEMPLATE', label: 'ERP Remark Template' },
  { id: 'WORKFLOW_SHORTCUT', label: 'Workflow Shortcut' },
  { id: 'CORRECTION', label: 'AI Correction Note' },
];

const MODULE_SCOPES = [
  'ALL',
  'PURCHASE',
  'STORE',
  'PRODUCTION',
  'QUALITY_NDT',
  'SALES',
  'PACKING_DISPATCH',
  'MAINTENANCE',
  'ACCOUNTS_BILLING',
  'ITEM_MASTER',
];

type ModalTab = 'RULES' | 'FEEDBACK';
type FeedbackFilter = 'ALL' | 'POSITIVE' | 'CORRECTIONS';

export interface TrainAiModalProps {
  open: boolean;
  onClose: () => void;
  prefill?: {
    title?: string;
    instruction?: string;
    category?: AiLearningCategory;
    moduleScope?: string;
  } | null;
}

export const TrainAiModal: React.FC<TrainAiModalProps> = ({ open, onClose, prefill }) => {
  const {
    aiLearningRules,
    saveAiLearningRule,
    importAiLearningRules,
    deleteAiLearningRule,
    clearAiFeedbackLogs,
    confirmAction,
    destination,
    notify,
  } = useErp();

  const [tab, setTab] = useState<ModalTab>('RULES');
  const [editingRule, setEditingRule] = useState<AiLearningRuleRecord | null>(null);
  const [category, setCategory] = useState<AiLearningCategory>('SOP_RULE');
  const [title, setTitle] = useState('');
  const [instruction, setInstruction] = useState('');
  const [moduleScope, setModuleScope] = useState<string>('ALL');

  const [search, setSearch] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<string>('ALL');
  const [moduleFilter, setModuleFilter] = useState<string>('ALL');
  const [feedbackFilter, setFeedbackFilter] = useState<FeedbackFilter>('ALL');
  const [saving, setSaving] = useState(false);

  const [importOpen, setImportOpen] = useState(false);
  const [importText, setImportText] = useState('');
  const [overwriteDuplicates, setOverwriteDuplicates] = useState(false);
  const [importing, setImporting] = useState(false);
  const [clearingFeedback, setClearingFeedback] = useState(false);

  const wasOpenRef = useRef(false);
  const lastPrefillRef = useRef<TrainAiModalProps['prefill']>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // Only initialize/prefill when the modal transitions closed -> open or prefill changes
  useEffect(() => {
    const openingNow = open && !wasOpenRef.current;
    const prefillChanged = open && prefill !== lastPrefillRef.current && Boolean(prefill);
    if (openingNow || prefillChanged) {
      setTab('RULES');
      setEditingRule(null);
      setImportOpen(false);
      setImportText('');
      if (prefill) {
        setCategory(prefill.category || 'CORRECTION');
        setTitle(prefill.title || '');
        setInstruction(prefill.instruction || '');
        setModuleScope(prefill.moduleScope || destination || 'ALL');
      } else {
        setCategory('SOP_RULE');
        setTitle('');
        setInstruction('');
        setModuleScope('ALL');
      }
    }
    wasOpenRef.current = open;
    lastPrefillRef.current = prefill;
  }, [open, prefill, destination]);

  const allRules = useMemo(
    () => aiLearningRules.filter((r) => r.recordType === 'RULE'),
    [aiLearningRules]
  );

  const allFeedback = useMemo(
    () => aiLearningRules.filter((r) => r.recordType === 'FEEDBACK'),
    [aiLearningRules]
  );

  const filteredRules = useMemo(() => {
    const q = search.trim().toLowerCase();
    return allRules.filter((r) => {
      if (categoryFilter !== 'ALL' && r.category !== categoryFilter) return false;
      if (moduleFilter !== 'ALL' && (r.moduleScope || 'ALL') !== moduleFilter) return false;
      if (!q) return true;
      return (
        r.title.toLowerCase().includes(q) ||
        r.instruction.toLowerCase().includes(q) ||
        (r.moduleScope || '').toLowerCase().includes(q) ||
        r.category.toLowerCase().includes(q)
      );
    });
  }, [allRules, search, categoryFilter, moduleFilter]);

  const filteredFeedback = useMemo(() => {
    const q = search.trim().toLowerCase();
    return allFeedback.filter((r) => {
      const isPositive = (r.helpfulCount || 0) >= (r.unhelpfulCount || 0) && (r.unhelpfulCount || 0) === 0;
      if (feedbackFilter === 'POSITIVE' && !isPositive) return false;
      if (feedbackFilter === 'CORRECTIONS' && isPositive) return false;
      if (!q) return true;
      return (
        r.title.toLowerCase().includes(q) ||
        r.instruction.toLowerCase().includes(q) ||
        (r.moduleScope || '').toLowerCase().includes(q)
      );
    });
  }, [allFeedback, search, feedbackFilter]);

  const duplicateMatch = useMemo(
    () => findDuplicateRule(aiLearningRules, title, moduleScope, editingRule?.id || ''),
    [aiLearningRules, title, moduleScope, editingRule]
  );

  const importPreview = useMemo(
    () => (importOpen && importText.trim() ? parseRulesImportJson(importText, aiLearningRules) : null),
    [importOpen, importText, aiLearningRules]
  );

  if (!open) return null;

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim() || !instruction.trim()) {
      notify('Enter both a Rule Title and Instruction for GVPL Dost to learn.', 'error');
      return;
    }
    setSaving(true);
    try {
      await saveAiLearningRule({
        id: editingRule?.id,
        recordType: 'RULE',
        category,
        title: title.trim(),
        instruction: instruction.trim(),
        moduleScope,
        enabled: editingRule ? editingRule.enabled : true,
        helpfulCount: editingRule?.helpfulCount ?? 0,
        unhelpfulCount: editingRule?.unhelpfulCount ?? 0,
      });
      setEditingRule(null);
      setTitle('');
      setInstruction('');
    } finally {
      setSaving(false);
    }
  };

  const handleCopyExport = async () => {
    if (allRules.length === 0) {
      notify('No custom rules available to export.', 'info');
      return;
    }
    const json = buildRulesExportJson(aiLearningRules);
    try {
      await navigator.clipboard.writeText(json);
      notify(`Copied ${allRules.length} AI learning rule(s) JSON to clipboard.`, 'success');
    } catch {
      notify('Clipboard permission blocked. Use Download JSON instead.', 'error');
    }
  };

  const handleDownloadExport = () => {
    if (allRules.length === 0) {
      notify('No custom rules available to export.', 'info');
      return;
    }
    const json = buildRulesExportJson(aiLearningRules);
    const blob = new Blob([json], { type: 'application/json;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `gvpl-ai-rules-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    notify(`Exported ${allRules.length} AI learning rule(s).`, 'success');
  };

  const handleFileSelected = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      setImportText(text);
    } catch {
      notify('Unable to read the selected JSON file.', 'error');
    } finally {
      e.target.value = '';
    }
  };

  const handleConfirmImport = async () => {
    if (!importPreview || !importPreview.ok) return;
    setImporting(true);
    try {
      const result = await importAiLearningRules(importPreview.candidates, overwriteDuplicates);
      if (result.imported > 0) {
        setImportOpen(false);
        setImportText('');
      }
    } finally {
      setImporting(false);
    }
  };

  const handleConvertFeedbackToRule = (fb: AiLearningRuleRecord) => {
    setTab('RULES');
    setEditingRule(null);
    setCategory('CORRECTION');
    setModuleScope(fb.moduleScope || 'ALL');
    setTitle(fb.title.replace(/^Feedback:\s*/i, '').slice(0, 100));
    setInstruction(fb.instruction);
    notify('Feedback loaded into rule editor. Refine and click Teach GVPL Dost.', 'info');
  };

  const handleClearAllFeedback = async () => {
    if (allFeedback.length === 0) return;
    const confirmed = await confirmAction({
      title: 'Clear All Feedback Logs?',
      message: `Delete all ${allFeedback.length} feedback log entries? Custom SOP rules will not be affected.`,
      confirmLabel: 'Delete All Feedback',
      cancelLabel: 'Cancel',
      tone: 'danger',
    });
    if (!confirmed) return;
    setClearingFeedback(true);
    try {
      await clearAiFeedbackLogs();
    } finally {
      setClearingFeedback(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4">
      <div className="flex max-h-[90vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--gvpl-accent)] text-white">
              <GraduationCap className="h-5 w-5" />
            </div>
            <div>
              <h3 className="text-sm font-extrabold text-[var(--gvpl-text)]">
                Train My AI — GVPL Knowledge Memory
              </h3>
              <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                {allRules.filter((r) => r.enabled).length} active rule(s) • {allFeedback.length} feedback log(s) synced across PC &amp; Android
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => void handleCopyExport()}
              className="inline-flex items-center gap-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-[11px] font-semibold text-[var(--gvpl-text)]"
            >
              <Copy className="h-3.5 w-3.5" />
              Copy JSON
            </button>
            <button
              type="button"
              onClick={handleDownloadExport}
              className="inline-flex items-center gap-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-[11px] font-semibold text-[var(--gvpl-text)]"
            >
              <Download className="h-3.5 w-3.5" />
              Export
            </button>
            <button
              type="button"
              onClick={() => setImportOpen((o) => !o)}
              className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-[11px] font-semibold ${
                importOpen
                  ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)] text-white'
                  : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]'
              }`}
            >
              <Upload className="h-3.5 w-3.5" />
              Import
            </button>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close Train My AI"
              className="rounded-lg p-1.5 text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)]"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Collapsible JSON Import Panel */}
        {importOpen && (
          <div className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="text-xs font-bold text-[var(--gvpl-text)]">
                Import AI Learning Rules (Versioned JSON Backup)
              </div>
              <div className="flex items-center gap-2">
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".json,application/json"
                  onChange={(e) => void handleFileSelected(e)}
                  className="hidden"
                />
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  className="inline-flex items-center gap-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1 text-[11px] font-semibold text-[var(--gvpl-text)]"
                >
                  <Upload className="h-3 w-3" />
                  Select .json File
                </button>
                <button
                  type="button"
                  onClick={() => setImportOpen(false)}
                  className="text-[11px] font-semibold text-[var(--gvpl-text-sec)]"
                >
                  Close
                </button>
              </div>
            </div>
            <textarea
              rows={3}
              value={importText}
              onChange={(e) => setImportText(e.target.value)}
              placeholder='Paste JSON exported from Android or Desktop Web (e.g., {"version":1,"rules":[...]})'
              className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 font-mono text-[11px] text-[var(--gvpl-text)]"
            />
            {importPreview && (
              <div
                className={`rounded-lg border px-3 py-2 text-[11px] ${
                  importPreview.ok
                    ? 'border-emerald-300 bg-emerald-50 text-emerald-800 dark:border-emerald-800 dark:bg-emerald-950/40 dark:text-emerald-200'
                    : 'border-rose-300 bg-rose-50 text-rose-800 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-200'
                }`}
              >
                {importPreview.ok ? (
                  <span>
                    Schema v{importPreview.version}: <strong>{importPreview.newCount} new</strong>,{' '}
                    <strong>{importPreview.duplicateCount} duplicate(s)</strong>
                    {importPreview.invalidCount > 0 ? `, ${importPreview.invalidCount} skipped invalid` : ''}.
                  </span>
                ) : (
                  <span>{importPreview.errorMessage}</span>
                )}
              </div>
            )}
            <div className="flex flex-wrap items-center justify-between gap-2">
              <label className="flex cursor-pointer items-center gap-2 text-[11px] font-medium text-[var(--gvpl-text)]">
                <input
                  type="checkbox"
                  checked={overwriteDuplicates}
                  onChange={(e) => setOverwriteDuplicates(e.target.checked)}
                />
                Overwrite existing rules with matching title &amp; module
              </label>
              <button
                type="button"
                disabled={importing || !importPreview?.ok}
                onClick={() => void handleConfirmImport()}
                className="rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white disabled:opacity-50"
              >
                {importing ? 'Importing...' : 'Import Rules'}
              </button>
            </div>
          </div>
        )}

        {/* Tabs */}
        <div className="flex items-center gap-2 border-b border-[var(--gvpl-border)] px-4 pt-2.5">
          <button
            type="button"
            onClick={() => setTab('RULES')}
            className={`inline-flex items-center gap-1.5 border-b-2 px-3 pb-2 text-xs font-bold ${
              tab === 'RULES'
                ? 'border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]'
                : 'border-transparent text-[var(--gvpl-text-sec)]'
            }`}
          >
            <BookOpen className="h-3.5 w-3.5" />
            Rules ({allRules.length})
          </button>
          <button
            type="button"
            onClick={() => setTab('FEEDBACK')}
            className={`inline-flex items-center gap-1.5 border-b-2 px-3 pb-2 text-xs font-bold ${
              tab === 'FEEDBACK'
                ? 'border-[var(--gvpl-accent)] text-[var(--gvpl-accent)]'
                : 'border-transparent text-[var(--gvpl-text-sec)]'
            }`}
          >
            <MessageSquare className="h-3.5 w-3.5" />
            Feedback Logs ({allFeedback.length})
          </button>
        </div>

        {tab === 'RULES' ? (
          <>
            {/* Rule Editor Form */}
            <form
              onSubmit={(e) => void handleSave(e)}
              className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3"
            >
              <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                <div className="space-y-1">
                  <label className="text-[11px] font-bold text-[var(--gvpl-text-sec)]">Category</label>
                  <select
                    value={category}
                    onChange={(e) => setCategory(e.target.value as AiLearningCategory)}
                    className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  >
                    {CATEGORIES.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.label}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="space-y-1">
                  <label className="text-[11px] font-bold text-[var(--gvpl-text-sec)]">Module Scope</label>
                  <select
                    value={moduleScope}
                    onChange={(e) => setModuleScope(e.target.value)}
                    className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  >
                    {MODULE_SCOPES.map((m) => (
                      <option key={m} value={m}>
                        {m === 'ALL' ? 'All ERP Modules' : m}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="space-y-1">
                  <label className="text-[11px] font-bold text-[var(--gvpl-text-sec)]">Rule Title</label>
                  <input
                    value={title}
                    onChange={(e) => setTitle(e.target.value)}
                    placeholder="e.g., IBR MTC Heat Check"
                    className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2.5 py-1.5 text-xs text-[var(--gvpl-text)]"
                  />
                </div>
              </div>

              {duplicateMatch && (
                <div className="flex items-center gap-2 rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-[11px] text-amber-800 dark:border-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
                  <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
                  <span>
                    A rule titled <strong>{duplicateMatch.title}</strong> already exists for{' '}
                    <strong>{duplicateMatch.moduleScope || 'ALL'}</strong>. Saving will add a duplicate unless you edit it below.
                  </span>
                </div>
              )}

              <div className="space-y-1">
                <label className="text-[11px] font-bold text-[var(--gvpl-text-sec)]">
                  Instruction / Remark Template / Correction for GVPL Dost
                </label>
                <textarea
                  rows={2}
                  value={instruction}
                  onChange={(e) => setInstruction(e.target.value)}
                  placeholder="e.g., Always verify CF8M Heat Number matches IBR MTC before recommending dispatch approval."
                  className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-2 text-xs text-[var(--gvpl-text)]"
                />
              </div>

              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-[10px] text-[var(--gvpl-text-meta)]">
                  Applied automatically to both Cloud Gemini &amp; Offline ERP Brain replies.
                </span>
                <div className="flex items-center gap-2">
                  {editingRule && (
                    <button
                      type="button"
                      onClick={() => {
                        setEditingRule(null);
                        setTitle('');
                        setInstruction('');
                      }}
                      className="rounded-lg border border-[var(--gvpl-border)] px-3 py-1.5 text-xs font-semibold text-[var(--gvpl-text-sec)]"
                    >
                      Cancel Edit
                    </button>
                  )}
                  <button
                    type="submit"
                    disabled={saving}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-1.5 text-xs font-bold text-white hover:opacity-95 disabled:opacity-50"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    {saving ? 'Saving...' : editingRule ? 'Update Rule' : 'Teach GVPL Dost'}
                  </button>
                </div>
              </div>
            </form>

            {/* Search & Filters */}
            <div className="flex flex-wrap items-center gap-2 border-b border-[var(--gvpl-border)] px-4 py-2.5">
              <div className="flex min-w-[180px] flex-1 items-center gap-2 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1">
                <Search className="h-3.5 w-3.5 text-[var(--gvpl-text-meta)]" />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search rules, SOPs, or module scope..."
                  className="flex-1 bg-transparent text-xs text-[var(--gvpl-text)] focus:outline-none"
                />
              </div>
              <select
                aria-label="Filter by category"
                value={categoryFilter}
                onChange={(e) => setCategoryFilter(e.target.value)}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px] text-[var(--gvpl-text)]"
              >
                <option value="ALL">All Categories</option>
                {CATEGORIES.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.label}
                  </option>
                ))}
              </select>
              <select
                aria-label="Filter by module"
                value={moduleFilter}
                onChange={(e) => setModuleFilter(e.target.value)}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2 py-1 text-[11px] text-[var(--gvpl-text)]"
              >
                {MODULE_SCOPES.map((m) => (
                  <option key={m} value={m}>
                    {m === 'ALL' ? 'All Modules' : m}
                  </option>
                ))}
              </select>
            </div>

            <div className="flex-1 overflow-y-auto p-4 space-y-2">
              {filteredRules.length === 0 ? (
                <div className="flex flex-col items-center justify-center py-8 text-center text-xs text-[var(--gvpl-text-meta)] space-y-1.5">
                  <BookOpen className="h-7 w-7 opacity-40" />
                  <div className="font-semibold text-[var(--gvpl-text-sec)]">
                    {allRules.length === 0 ? 'No custom rules taught yet' : 'No rules match current filters'}
                  </div>
                  <p className="max-w-sm text-[11px]">
                    Add your plant SOPs, custom QC remark formats, or corrections above so Dost AI remembers them permanently.
                  </p>
                </div>
              ) : (
                filteredRules.map((rule) => (
                  <div
                    key={rule.id}
                    className={`rounded-xl border p-3 text-xs space-y-1 ${
                      rule.enabled
                        ? 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-card)] opacity-60'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="rounded bg-[var(--gvpl-accent-soft)] px-1.5 py-0.5 text-[10px] font-bold text-[var(--gvpl-accent)]">
                          {rule.category}
                        </span>
                        <span className="rounded border border-[var(--gvpl-border)] px-1.5 py-0.5 text-[10px] font-mono text-[var(--gvpl-text-sec)]">
                          {rule.moduleScope || 'ALL'}
                        </span>
                        <span className="font-bold text-[var(--gvpl-text)]">{rule.title}</span>
                      </div>
                      <div className="flex items-center gap-1 shrink-0">
                        <button
                          type="button"
                          title={rule.enabled ? 'Disable Rule' : 'Enable Rule'}
                          onClick={() =>
                            void saveAiLearningRule({
                              ...rule,
                              enabled: !rule.enabled,
                            })
                          }
                          className="rounded p-1 text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-card)]"
                        >
                          {rule.enabled ? (
                            <ToggleRight className="h-4 w-4" />
                          ) : (
                            <ToggleLeft className="h-4 w-4 text-slate-400" />
                          )}
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setEditingRule(rule);
                            setCategory(rule.category);
                            setModuleScope(rule.moduleScope || 'ALL');
                            setTitle(rule.title);
                            setInstruction(rule.instruction);
                          }}
                          className="rounded px-2 py-0.5 text-[10px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-card)]"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          aria-label={`Delete ${rule.title}`}
                          onClick={() => void deleteAiLearningRule(rule)}
                          className="rounded p-1 text-rose-500 hover:bg-rose-500/10"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                    <p className="text-[11px] text-[var(--gvpl-text-sec)] leading-relaxed">{rule.instruction}</p>
                    {rule.createdByName && (
                      <div className="flex items-center gap-1 text-[10px] text-[var(--gvpl-text-meta)]">
                        <CheckCircle2 className="h-3 w-3 text-emerald-500" />
                        <span>By {rule.createdByName}</span>
                      </div>
                    )}
                  </div>
                ))
              )}
            </div>
          </>
        ) : (
          <>
            {/* Feedback Logs Toolbar */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] px-4 py-2.5">
              <div className="flex flex-wrap items-center gap-1.5">
                {(['ALL', 'POSITIVE', 'CORRECTIONS'] as FeedbackFilter[]).map((f) => (
                  <button
                    key={f}
                    type="button"
                    onClick={() => setFeedbackFilter(f)}
                    className={`rounded-lg border px-2.5 py-1 text-[11px] font-semibold ${
                      feedbackFilter === f
                        ? 'border-[var(--gvpl-accent)] bg-[var(--gvpl-accent)] text-white'
                        : 'border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]'
                    }`}
                  >
                    {f === 'ALL' ? 'All Signals' : f === 'POSITIVE' ? 'Positive' : 'Needs Improvement'}
                  </button>
                ))}
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <div className="flex items-center gap-1.5 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-2.5 py-1">
                  <Search className="h-3.5 w-3.5 text-[var(--gvpl-text-meta)]" />
                  <input
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    placeholder="Search feedback..."
                    className="w-36 bg-transparent text-xs text-[var(--gvpl-text)] focus:outline-none"
                  />
                </div>
                {allFeedback.length > 0 && (
                  <button
                    type="button"
                    disabled={clearingFeedback}
                    onClick={() => void handleClearAllFeedback()}
                    className="inline-flex items-center gap-1 rounded-lg border border-rose-300 bg-rose-50 px-2.5 py-1 text-[11px] font-semibold text-rose-700 dark:border-rose-800 dark:bg-rose-950/40 dark:text-rose-300 disabled:opacity-50"
                  >
                    <Trash2 className="h-3 w-3" />
                    {clearingFeedback ? 'Clearing...' : 'Clear All'}
                  </button>
                )}
              </div>
            </div>

            <div className="flex-1 overflow-y-auto p-4 space-y-2">
              {filteredFeedback.length === 0 ? (
                <div className="flex flex-col items-center justify-center py-8 text-center text-xs text-[var(--gvpl-text-meta)] space-y-1.5">
                  <MessageSquare className="h-7 w-7 opacity-40" />
                  <div className="font-semibold text-[var(--gvpl-text-sec)]">
                    {allFeedback.length === 0 ? 'No feedback signals recorded yet' : 'No feedback logs match this filter'}
                  </div>
                  <p className="max-w-sm text-[11px]">
                    Thumbs up and thumbs down ratings on GVPL Dost responses appear here so you can convert corrections into permanent rules.
                  </p>
                </div>
              ) : (
                filteredFeedback.map((fb) => {
                  const isPositive = (fb.unhelpfulCount || 0) === 0;
                  return (
                    <div
                      key={fb.id}
                      className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 text-xs space-y-1.5"
                    >
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span
                            className={`inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[10px] font-bold ${
                              isPositive
                                ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300'
                                : 'bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-300'
                            }`}
                          >
                            {isPositive ? <ThumbsUp className="h-3 w-3" /> : <ThumbsDown className="h-3 w-3" />}
                            {isPositive ? 'Positive' : 'Needs Improvement'}
                          </span>
                          <span className="rounded border border-[var(--gvpl-border)] px-1.5 py-0.5 text-[10px] font-mono text-[var(--gvpl-text-sec)]">
                            {fb.moduleScope || 'ALL'}
                          </span>
                          <span className="font-bold text-[var(--gvpl-text)]">{fb.title}</span>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <button
                            type="button"
                            onClick={() => handleConvertFeedbackToRule(fb)}
                            className="inline-flex items-center gap-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-2 py-1 text-[10px] font-semibold text-[var(--gvpl-accent)] hover:border-[var(--gvpl-accent)]"
                          >
                            <ArrowRightCircle className="h-3 w-3" />
                            Convert to Rule
                          </button>
                          <button
                            type="button"
                            aria-label={`Delete feedback ${fb.title}`}
                            onClick={() => void deleteAiLearningRule(fb)}
                            className="rounded p-1 text-rose-500 hover:bg-rose-500/10"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </div>
                      <p className="text-[11px] text-[var(--gvpl-text-sec)] leading-relaxed">{fb.instruction}</p>
                    </div>
                  );
                })
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
};
