import React, { useMemo, useState } from 'react';
import {
  Command,
  Search,
  Sparkles,
  Star,
  X,
} from 'lucide-react';
import {
  AI_COMMAND_CATEGORIES,
  AI_POWER_COMMANDS,
  type AiCommandCategory,
  type AiPowerCommand,
} from '../data/aiKnowledgeCatalog';

export interface AiCommandDrawerProps {
  open: boolean;
  onClose: () => void;
  favoriteIds: string[];
  onToggleFavorite: (commandId: string) => void;
  onRunCommand: (cmd: AiPowerCommand) => void;
}

export const AiCommandDrawer: React.FC<AiCommandDrawerProps> = ({
  open,
  onClose,
  favoriteIds,
  onToggleFavorite,
  onRunCommand,
}) => {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState<AiCommandCategory | 'ALL' | 'FAVORITES'>('ALL');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return AI_POWER_COMMANDS.filter((cmd) => {
      if (category === 'FAVORITES' && !favoriteIds.includes(cmd.id)) return false;
      if (category !== 'ALL' && category !== 'FAVORITES' && cmd.category !== category) return false;
      if (!q) return true;
      return (
        cmd.title.toLowerCase().includes(q) ||
        cmd.slash.toLowerCase().includes(q) ||
        cmd.prompt.toLowerCase().includes(q) ||
        cmd.category.toLowerCase().includes(q)
      );
    });
  }, [search, category, favoriteIds]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-3 sm:p-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-label="108 GVPL Dost AI Power Commands"
        className="flex max-h-[88vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl"
      >
        <div className="flex items-center justify-between gap-3 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)] px-5 py-3.5">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[var(--gvpl-accent)] text-white">
              <Command className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-extrabold text-[var(--gvpl-text)]">
                GVPL Dost Power Hub — {AI_POWER_COMMANDS.length} Instant AI Commands
              </h2>
              <p className="text-[11px] text-[var(--gvpl-text-sec)]">
                Tap any command to run immediately, or type <span className="font-mono font-bold">/slash</span> in chat.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close AI Power Commands"
            className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-2 text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)]"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Search + Category Filter */}
        <div className="border-b border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] px-5 py-3 space-y-2.5">
          <div className="relative">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-[var(--gvpl-text-meta)]" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search 108 commands (e.g., /indent, hydro, steel, whatsapp, vendor, margin, gst)..."
              className="w-full rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] pl-9 pr-3 py-2 text-xs text-[var(--gvpl-text)] focus:border-[var(--gvpl-accent)] focus:outline-none"
            />
          </div>

          <div className="flex items-center gap-1.5 overflow-x-auto pb-0.5">
            <button
              type="button"
              onClick={() => setCategory('ALL')}
              className={`shrink-0 rounded-full px-3 py-1 text-[11px] font-bold transition-colors ${
                category === 'ALL'
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              All ({AI_POWER_COMMANDS.length})
            </button>
            <button
              type="button"
              onClick={() => setCategory('FAVORITES')}
              className={`shrink-0 inline-flex items-center gap-1 rounded-full px-3 py-1 text-[11px] font-bold transition-colors ${
                category === 'FAVORITES'
                  ? 'bg-amber-500 text-white'
                  : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
              }`}
            >
              <Star className="h-3 w-3" />
              Favorites ({favoriteIds.length})
            </button>
            {AI_COMMAND_CATEGORIES.map((cat) => (
              <button
                key={cat}
                type="button"
                onClick={() => setCategory(cat)}
                className={`shrink-0 rounded-full px-3 py-1 text-[11px] font-bold transition-colors ${
                  category === cat
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text-sec)]'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>
        </div>

        {/* Grid */}
        <div className="flex-1 overflow-y-auto p-5">
          {filtered.length === 0 ? (
            <div className="py-12 text-center text-xs text-[var(--gvpl-text-meta)]">
              No AI commands match &ldquo;{search}&rdquo;.
            </div>
          ) : (
            <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
              {filtered.map((cmd) => {
                const isFav = favoriteIds.includes(cmd.id);
                return (
                  <div
                    key={cmd.id}
                    className="flex flex-col justify-between gap-2 rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] p-3 hover:border-[var(--gvpl-accent)] transition-colors"
                  >
                    <div className="space-y-1">
                      <div className="flex items-center justify-between gap-2">
                        <span className="rounded bg-[var(--gvpl-accent-soft)] px-1.5 py-0.5 font-mono text-[10px] font-bold text-[var(--gvpl-accent)]">
                          {cmd.slash}
                        </span>
                        <button
                          type="button"
                          onClick={() => onToggleFavorite(cmd.id)}
                          aria-label={isFav ? `Remove ${cmd.title} from favorites` : `Star ${cmd.title}`}
                          className={`p-1 rounded hover:bg-[var(--gvpl-card)] ${
                            isFav ? 'text-amber-500' : 'text-[var(--gvpl-text-meta)]'
                          }`}
                        >
                          <Star className={`h-3.5 w-3.5 ${isFav ? 'fill-current' : ''}`} />
                        </button>
                      </div>
                      <div className="text-xs font-bold text-[var(--gvpl-text)]">{cmd.title}</div>
                      <p className="line-clamp-2 text-[11px] text-[var(--gvpl-text-sec)] leading-snug">
                        {cmd.prompt}
                      </p>
                    </div>

                    <div className="flex items-center justify-between gap-2 pt-1">
                      <span className="text-[10px] font-semibold uppercase text-[var(--gvpl-text-meta)]">
                        {cmd.category}
                      </span>
                      <button
                        type="button"
                        onClick={() => {
                          onRunCommand(cmd);
                          onClose();
                        }}
                        className="inline-flex items-center gap-1 rounded-md bg-[var(--gvpl-accent)] px-2.5 py-1 text-[10px] font-bold text-white hover:opacity-95"
                      >
                        <Sparkles className="h-3 w-3" />
                        Run
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
