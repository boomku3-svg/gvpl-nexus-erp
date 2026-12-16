import React, { useDeferredValue, useEffect, useMemo, useRef, useState } from 'react';
import { Check, ChevronDown, Plus, Search, X } from 'lucide-react';

export interface SearchableOption {
  value: string;
  label: string;
  sublabel?: string;
  badge?: string;
  keywords?: string;
}

interface SearchableSelectProps {
  label?: string;
  value: string;
  options: SearchableOption[];
  onChange: (value: string, matched?: SearchableOption) => void;
  placeholder?: string;
  searchPlaceholder?: string;
  disabled?: boolean;
  allowCustom?: boolean;
  emptyText?: string;
  addNewLabel?: string;
  onAddNew?: (query: string) => void;
  className?: string;
}

export const SearchableSelect: React.FC<SearchableSelectProps> = ({
  label,
  value,
  options,
  onChange,
  placeholder = 'Select...',
  searchPlaceholder = 'Search...',
  disabled = false,
  allowCustom = false,
  emptyText = 'No matching options found',
  addNewLabel,
  onAddNew,
  className = '',
}) => {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [highlightIdx, setHighlightIdx] = useState(0);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);

  const deferredQuery = useDeferredValue(query);
  const normalizedValue = String(value ?? '').trim().toLowerCase();

  const indexedOptions = useMemo(
    () =>
      (Array.isArray(options) ? options : []).map((opt) => {
        const val = String(opt?.value ?? '');
        const lbl = String(opt?.label ?? val);
        return {
          opt: { ...opt, value: val, label: lbl },
          valueLower: val.trim().toLowerCase(),
          hay: `${lbl} ${val} ${String(opt?.sublabel ?? '')} ${String(opt?.badge ?? '')} ${String(opt?.keywords ?? '')}`.toLowerCase(),
        };
      }),
    [options]
  );

  const selectedOption = useMemo(
    () => indexedOptions.find((entry) => entry.valueLower === normalizedValue)?.opt || null,
    [indexedOptions, normalizedValue]
  );

  const filtered = useMemo(() => {
    const q = deferredQuery.trim().toLowerCase();
    if (!q) return indexedOptions.slice(0, 120);
    const parts = q.split(/\s+/);
    const out: typeof indexedOptions = [];
    for (let i = 0; i < indexedOptions.length; i++) {
      const entry = indexedOptions[i];
      if (parts.every((part) => entry.hay.includes(part))) {
        out.push(entry);
        if (out.length >= 120) break;
      }
    }
    return out;
  }, [indexedOptions, deferredQuery]);

  useEffect(() => {
    setHighlightIdx(0);
  }, [deferredQuery, open]);

  useEffect(() => {
    if (!open) return;
    const t = window.setTimeout(() => inputRef.current?.focus(), 20);
    const onDocClick = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => {
      window.clearTimeout(t);
      document.removeEventListener('mousedown', onDocClick);
    };
  }, [open]);

  const selectOption = (opt: SearchableOption) => {
    onChange(opt.value, opt);
    setOpen(false);
    setQuery('');
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setHighlightIdx((i) => Math.min(filtered.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setHighlightIdx((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      if (filtered[highlightIdx]) {
        selectOption(filtered[highlightIdx].opt);
      } else if (allowCustom && query.trim()) {
        onChange(query.trim());
        setOpen(false);
        setQuery('');
      }
    } else if (e.key === 'Escape') {
      e.preventDefault();
      setOpen(false);
    }
  };

  return (
    <div ref={containerRef} className={`relative space-y-1 ${className}`}>
      {(label || (onAddNew && !disabled)) && (
        <div className="flex items-center justify-between gap-2 min-h-[18px]">
          {label ? (
            <span className="text-xs font-medium text-[var(--gvpl-text-sec)] truncate">{label}</span>
          ) : (
            <span />
          )}
          {onAddNew && !disabled && (
            <button
              type="button"
              onClick={() => {
                const q = query.trim();
                setOpen(false);
                setQuery('');
                onAddNew(q);
              }}
              title={addNewLabel || 'Quick Add'}
              aria-label={addNewLabel || `Quick Add ${label || 'Option'}`}
              className="inline-flex items-center gap-0.5 px-1.5 py-0.5 text-[10.5px] font-semibold rounded border border-[var(--gvpl-accent)]/50 bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] hover:bg-[var(--gvpl-accent)] hover:text-white transition shrink-0"
            >
              <Plus className="w-3 h-3" />
              <span>Add</span>
            </button>
          )}
        </div>
      )}
      <button
        type="button"
        disabled={disabled}
        onClick={() => !disabled && setOpen((v) => !v)}
        className="w-full flex items-center justify-between gap-2 px-3 py-2 text-sm text-left rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]/70 focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40 disabled:opacity-60"
      >
        <span className={`truncate ${value ? 'text-[var(--gvpl-text)] font-medium' : 'text-[var(--gvpl-text-meta)]'}`}>
          {selectedOption ? selectedOption.label : value || placeholder}
        </span>
        <span className="flex items-center gap-1 shrink-0">
          {value && !disabled && (
            <span
              role="button"
              tabIndex={-1}
              aria-label="Clear selection"
              onClick={(e) => {
                e.stopPropagation();
                onChange('');
              }}
              className="p-0.5 rounded hover:bg-[var(--gvpl-border)]/50 text-[var(--gvpl-text-meta)]"
            >
              <X className="w-3.5 h-3.5" />
            </span>
          )}
          <ChevronDown className={`w-4 h-4 text-[var(--gvpl-text-meta)] transition-transform ${open ? 'rotate-180' : ''}`} />
        </span>
      </button>

      {open && (
        <div className="absolute left-0 right-0 z-[70] mt-1 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-xl overflow-hidden">
          <div className="p-2 border-b border-[var(--gvpl-border)] bg-[var(--gvpl-header)]">
            <div className="relative">
              <Search className="w-3.5 h-3.5 text-[var(--gvpl-text-meta)] absolute left-2.5 top-1/2 -translate-y-1/2" />
              <input
                ref={inputRef}
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                onKeyDown={handleKeyDown}
                placeholder={searchPlaceholder}
                className="w-full pl-8 pr-7 py-1.5 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)] placeholder:text-[var(--gvpl-text-meta)] focus:outline-none focus:ring-2 focus:ring-[var(--gvpl-accent)]/40"
              />
              {query && (
                <button
                  type="button"
                  onClick={() => setQuery('')}
                  className="absolute right-2 top-1/2 -translate-y-1/2 text-[var(--gvpl-text-meta)] hover:text-[var(--gvpl-text)]"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          </div>

          <div className="max-h-60 overflow-y-auto py-1">
            {filtered.length === 0 ? (
              <div className="px-3 py-3 text-xs text-[var(--gvpl-text-meta)] text-center space-y-2">
                <div>{emptyText}</div>
                {onAddNew ? (
                  <button
                    type="button"
                    onClick={() => {
                      const q = query.trim();
                      setOpen(false);
                      setQuery('');
                      onAddNew(q);
                    }}
                    className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>
                      {(addNewLabel || 'Add New').replace(/^\+\s*/, '')}
                      {query.trim() ? `: "${query.trim()}"` : ''}
                    </span>
                  </button>
                ) : (
                  allowCustom &&
                  query.trim() && (
                    <button
                      type="button"
                      onClick={() => {
                        onChange(query.trim());
                        setOpen(false);
                        setQuery('');
                      }}
                      className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] font-semibold"
                    >
                      Use &ldquo;{query.trim()}&rdquo;
                    </button>
                  )
                )}
              </div>
            ) : (
              filtered.map((entry, idx) => {
                const { opt, valueLower } = entry;
                const isSelected = valueLower === normalizedValue;
                const isHighlighted = idx === highlightIdx;
                return (
                  <button
                    key={`${opt.value}_${idx}`}
                    type="button"
                    onMouseEnter={() => setHighlightIdx(idx)}
                    onClick={() => selectOption(opt)}
                    className={`w-full px-3 py-2 text-left flex items-center justify-between gap-2 text-xs transition ${
                      isHighlighted
                        ? 'bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)]'
                        : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]'
                    }`}
                  >
                    <div className="min-w-0 flex-1">
                      <div className="font-semibold truncate">{opt.label}</div>
                      {opt.sublabel && (
                        <div className="text-[10.5px] text-[var(--gvpl-text-meta)] truncate">{opt.sublabel}</div>
                      )}
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      {opt.badge && (
                        <span className="px-1.5 py-0.5 text-[10px] font-mono font-semibold rounded border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text-sec)]">
                          {opt.badge}
                        </span>
                      )}
                      {isSelected && <Check className="w-3.5 h-3.5 text-[var(--gvpl-accent)]" />}
                    </div>
                  </button>
                );
              })
            )}
          </div>

          {onAddNew && (
            <div className="border-t border-[var(--gvpl-border)] p-1.5 bg-[var(--gvpl-header)]">
              <button
                type="button"
                onClick={() => {
                  const q = query.trim();
                  setOpen(false);
                  setQuery('');
                  onAddNew(q);
                }}
                className="w-full flex items-center justify-center gap-1.5 px-2.5 py-1.5 text-xs font-semibold rounded-md bg-[var(--gvpl-accent)] text-white hover:opacity-95"
              >
                <Plus className="w-3.5 h-3.5 shrink-0" />
                <span className="truncate">
                  {(addNewLabel || 'Add New').replace(/^\+\s*/, '')}
                  {query.trim() ? `: "${query.trim()}"` : ''}
                </span>
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
