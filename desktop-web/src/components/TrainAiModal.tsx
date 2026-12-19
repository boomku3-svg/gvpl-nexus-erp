import React, { useEffect, useMemo, useState } from 'react';
import {
  BookOpen,
  CheckCircle2,
  GraduationCap,
  Plus,
  Search,
  ToggleLeft,
  ToggleRight,
  Trash2,
  X,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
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
  const { aiLearningRules, saveAiLearningRule, deleteAiLearningRule, destination, notify } = useErp();

  const [editingRule, setEditingRule] = useState<AiLearningRuleRecord | null>(null);
  const [category, setCategory] = useState<AiLearningCategory>('SOP_RULE');
  const [title, setTitle] = useState('');
  const [instruction, setInstruction] = useState('');
  const [moduleScope, setModuleScope] = useState<string>('ALL');
  const [search, setSearch] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    if (prefill) {
      setEditingRule(null);
      setCategory(prefill.category || 'CORRECTION');
      setTitle(prefill.title || '');
      setInstruction(prefill.instruction || '');
      setModuleScope(prefill.moduleScope || destination || 'ALL');
    } else if (!editingRule) {
      setCategory('SOP_RULE');
      setTitle('');
      setInstruction('');
      setModuleScope('ALL');
    }
  }, [open, prefill, destination, editingRule]);

  const ruleList = useMemo(() => {
    const q = search.trim().toLowerCase();
    return aiLearningRules
      .filter((r) => r.recordType === 'RULE')
      .filter(
        (r) =>
          !q ||
          r.title.toLowerCase().includes(q) ||
          r.instruction.toLowerCase().includes(q) ||
          (r.moduleScope || '').toLowerCase().includes(q)
      );
  }, [aiLearningRules, search]);

  const feedbackCount = useMemo(
    () => aiLearningRules.filter((r) => r.recordType === 'FEEDBACK').length,
    [aiLearningRules]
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

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4">
      <div className="flex max-h-[88vh] w-full max-w-3xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-[var(--gvpl-accent)] text-white">
              <GraduationCap className="h-5 w-5" />
            </div>
            <div>
              <h3 className="text-sm font-extrabold text-[var(--gvpl-text)]">
                Train My AI — GVPL Knowledge Memory
              </h3>
              <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                {ruleList.filter((r) => r.enabled).length} active rule(s) • {feedbackCount} feedback signal(s) synced across PC &amp; Android
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Train My AI"
            className="rounded-lg p-1.5 text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-bg)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Form */}
        <form onSubmit={(e) => void handleSave(e)} className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3">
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

        {/* Search & Rules List */}
        <div className="flex items-center gap-2 border-b border-[var(--gvpl-border)] px-4 py-2.5">
          <Search className="h-3.5 w-3.5 text-[var(--gvpl-text-meta)]" />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search learned rules, SOPs, or module scope..."
            className="flex-1 bg-transparent text-xs text-[var(--gvpl-text)] focus:outline-none"
          />
        </div>

        <div className="flex-1 overflow-y-auto p-4 space-y-2">
          {ruleList.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-8 text-center text-xs text-[var(--gvpl-text-meta)] space-y-1.5">
              <BookOpen className="h-7 w-7 opacity-40" />
              <div className="font-semibold text-[var(--gvpl-text-sec)]">No custom rules taught yet</div>
              <p className="max-w-sm text-[11px]">
                Add your plant SOPs, custom QC remark formats, or corrections above so Dost AI remembers them permanently.
              </p>
            </div>
          ) : (
            ruleList.map((rule) => (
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
                      {rule.enabled ? <ToggleRight className="h-4 w-4" /> : <ToggleLeft className="h-4 w-4 text-slate-400" />}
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
      </div>
    </div>
  );
};
