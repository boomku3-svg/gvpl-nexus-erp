import React, { useMemo, useState } from 'react';
import {
  AlertCircle,
  BookOpen,
  CheckCircle2,
  Compass,
  HelpCircle,
  MessageCircleQuestion,
  Search,
  Sparkles,
  X,
} from 'lucide-react';
import {
  MODULE_EXPLAIN_GUIDES,
  VALVE_ERP_GLOSSARY,
  resolveModuleExplainGuide,
} from '../data/aiKnowledgeCatalog';
import { GvplDostEmblem } from './GvplDostEmblem';
import type { ErpDestination } from '../types/erp';

export interface ExplainSectionModalProps {
  open: boolean;
  onClose: () => void;
  destination: ErpDestination;
  subSection?: string;
  onAskDostLive?: (question: string) => void;
}

export const ExplainSectionModal: React.FC<ExplainSectionModalProps> = ({
  open,
  onClose,
  destination,
  subSection,
  onAskDostLive,
}) => {
  const [tab, setTab] = useState<'GUIDE' | 'GLOSSARY'>('GUIDE');
  const [glossarySearch, setGlossarySearch] = useState('');
  const [selectedModuleKey, setSelectedModuleKey] = useState<string | null>(null);

  const guide = useMemo(
    () =>
      selectedModuleKey && MODULE_EXPLAIN_GUIDES[selectedModuleKey]
        ? MODULE_EXPLAIN_GUIDES[selectedModuleKey]
        : resolveModuleExplainGuide(destination, subSection),
    [selectedModuleKey, destination, subSection]
  );

  const activeGuideKey = guide.key;

  const filteredGlossary = useMemo(() => {
    const q = glossarySearch.trim().toLowerCase();
    if (!q) return VALVE_ERP_GLOSSARY;
    return VALVE_ERP_GLOSSARY.filter(
      (g) =>
        g.term.toLowerCase().includes(q) ||
        g.simpleHinglish.toLowerCase().includes(q) ||
        g.technicalNote.toLowerCase().includes(q) ||
        g.category.toLowerCase().includes(q)
    );
  }, [glossarySearch]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-3 sm:p-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-label="GVPL Dost Section & Field Guide"
        className="flex max-h-[88vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl"
      >
        {/* Header */}
        <div className="flex items-center justify-between gap-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3.5">
          <div className="flex items-center gap-3 min-w-0">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]">
              <GvplDostEmblem size={30} state="EXPLAINING" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <h2 className="text-sm sm:text-base font-extrabold text-[var(--gvpl-text)] truncate">
                  Samjhao (?) — {guide.title}
                </h2>
                <span className="rounded-full bg-[var(--gvpl-accent-soft)] px-2 py-0.5 text-[10px] font-bold text-[var(--gvpl-accent)]">
                  GVPL DOST GUIDE
                </span>
              </div>
              <p className="text-xs text-[var(--gvpl-text-sec)] truncate">
                Step-by-step Hinglish explanation, field meanings &amp; 26 valve-industry terms
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close Explain Guide"
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Tabs + Module Switcher */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-2.5">
          <div className="inline-flex rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-0.5 text-xs font-bold">
            <button
              type="button"
              onClick={() => setTab('GUIDE')}
              className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 transition-colors ${
                tab === 'GUIDE'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              <Compass className="h-3.5 w-3.5" />
              This Screen Guide
            </button>
            <button
              type="button"
              onClick={() => setTab('GLOSSARY')}
              className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 transition-colors ${
                tab === 'GLOSSARY'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:text-[var(--gvpl-text)]'
              }`}
            >
              <BookOpen className="h-3.5 w-3.5" />
              Valve Glossary ({VALVE_ERP_GLOSSARY.length})
            </button>
          </div>

          {tab === 'GUIDE' && (
            <select
              aria-label="Choose Module Guide"
              value={activeGuideKey}
              onChange={(e) => setSelectedModuleKey(e.target.value)}
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] px-3 py-1.5 text-xs font-semibold text-[var(--gvpl-text)]"
            >
              {Object.values(MODULE_EXPLAIN_GUIDES).map((m) => (
                <option key={m.key} value={m.key}>
                  {m.title}
                </option>
              ))}
            </select>
          )}
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto p-5 space-y-4">
          {tab === 'GUIDE' ? (
            <>
              {/* Dost Intro Bubble */}
              <div className="rounded-xl border border-[var(--gvpl-accent)]/30 bg-[var(--gvpl-accent-soft)] p-4 space-y-1.5">
                <div className="flex items-center gap-2 text-xs font-extrabold text-[var(--gvpl-accent)]">
                  <Sparkles className="h-4 w-4 shrink-0" />
                  GVPL Dost Bol Raha Hai:
                </div>
                <p className="text-sm font-semibold text-[var(--gvpl-text)] leading-relaxed">
                  &ldquo;{guide.dostLine}&rdquo;
                </p>
                <p className="text-xs text-[var(--gvpl-text-sec)] leading-relaxed">
                  {guide.whatItDoes}
                </p>
              </div>

              {/* Step by Step + Key Fields */}
              <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
                <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3">
                  <h3 className="text-xs font-extrabold uppercase tracking-wide text-[var(--gvpl-accent)] flex items-center gap-1.5">
                    <CheckCircle2 className="h-4 w-4" />
                    Step-by-Step Kaise Use Karein
                  </h3>
                  <ol className="space-y-2.5 text-xs text-[var(--gvpl-text)]">
                    {guide.howToUseSteps.map((step, idx) => (
                      <li key={idx} className="flex items-start gap-2.5">
                        <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-[var(--gvpl-accent)] text-[10px] font-bold text-white">
                          {idx + 1}
                        </span>
                        <span className="leading-relaxed pt-0.5">{step}</span>
                      </li>
                    ))}
                  </ol>
                </div>

                <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-3">
                  <h3 className="text-xs font-extrabold uppercase tracking-wide text-[var(--gvpl-accent)] flex items-center gap-1.5">
                    <HelpCircle className="h-4 w-4" />
                    Important Fields Ka Matlab
                  </h3>
                  <div className="space-y-2">
                    {guide.keyFields.map((kf, idx) => (
                      <div
                        key={idx}
                        className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-2.5 space-y-0.5 text-xs"
                      >
                        <div className="font-bold text-[var(--gvpl-text)]">{kf.label}</div>
                        <div className="text-[11px] text-[var(--gvpl-text-sec)] leading-relaxed">
                          {kf.meaning}
                        </div>
                        {kf.example && (
                          <div className="font-mono text-[10px] text-[var(--gvpl-accent)]">
                            Example: {kf.example}
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              </div>

              {/* Common Mistakes */}
              <div className="rounded-xl border border-amber-300 bg-amber-50/70 p-4 dark:border-amber-800 dark:bg-amber-950/30 space-y-2">
                <div className="flex items-center gap-2 text-xs font-extrabold text-amber-800 dark:text-amber-300">
                  <AlertCircle className="h-4 w-4 shrink-0" />
                  In Galtiyon Se Bachein (Common Mistakes)
                </div>
                <ul className="space-y-1 pl-5 list-disc text-xs text-amber-900 dark:text-amber-200">
                  {guide.commonMistakes.map((m, idx) => (
                    <li key={idx}>{m}</li>
                  ))}
                </ul>
              </div>

              {/* Ask Dost Live Prompts */}
              {onAskDostLive && (
                <div className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-4 space-y-2">
                  <div className="text-xs font-bold text-[var(--gvpl-text)] flex items-center gap-1.5">
                    <MessageCircleQuestion className="h-4 w-4 text-[var(--gvpl-accent)]" />
                    Abhi bhi doubt hai? Seedha GVPL Dost se poochho:
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {guide.samplePrompts.map((qp: string, idx: number) => (
                      <button
                        key={idx}
                        type="button"
                        onClick={() => {
                          onAskDostLive(qp);
                          onClose();
                        }}
                        className="rounded-full border border-[var(--gvpl-accent)]/40 bg-[var(--gvpl-card)] px-3 py-1.5 text-[11px] font-semibold text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition-colors"
                      >
                        {qp}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </>
          ) : (
            <div className="space-y-3">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-[var(--gvpl-text-meta)]" />
                <input
                  type="text"
                  value={glossarySearch}
                  onChange={(e) => setGlossarySearch(e.target.value)}
                  placeholder="Search valve & ERP terms (e.g., PRC, Heat No, API 598, IBR, BOM, GRN)..."
                  className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] pl-9 pr-3 py-2 text-xs text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
                />
              </div>
              <div className="grid grid-cols-1 gap-2.5 md:grid-cols-2">
                {filteredGlossary.map((item) => (
                  <div
                    key={item.term}
                    className="rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 space-y-1 text-xs"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-extrabold text-[var(--gvpl-accent)]">{item.term}</span>
                      <span className="rounded bg-[var(--gvpl-card)] px-2 py-0.5 text-[10px] font-semibold text-[var(--gvpl-text-meta)]">
                        {item.category}
                      </span>
                    </div>
                    <p className="text-[var(--gvpl-text-sec)] leading-relaxed">{item.simpleHinglish}</p>
                    <p className="text-[10px] text-[var(--gvpl-text-meta)] leading-relaxed">{item.technicalNote}</p>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between gap-3 border-t border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3">
          <span className="text-[11px] text-[var(--gvpl-text-meta)]">
            Tip: Copilot chat mein <strong className="font-mono">/explain</strong> likh kar bhi guide khol sakte ho.
          </span>
          <div className="flex items-center gap-2">
            {onAskDostLive && (
              <button
                type="button"
                onClick={() => {
                  onAskDostLive(
                    `Bhai Dost, mujhe ${guide.title} screen aur uske saare important fields simple Hinglish mein samjhao aur batao abhi is screen par next best step kya hai.`
                  );
                  onClose();
                }}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--gvpl-accent)] px-3.5 py-2 text-xs font-bold text-white hover:opacity-95"
              >
                <Sparkles className="h-3.5 w-3.5" />
                Ask GVPL Dost Live
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-3.5 py-2 text-xs font-semibold text-[var(--gvpl-text)]"
            >
              Close
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
