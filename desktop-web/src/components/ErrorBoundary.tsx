import React from 'react';
import { AlertTriangle, Check, Copy, Home, RefreshCw, RotateCcw, Sparkles } from 'lucide-react';

interface ErrorBoundaryProps {
  children: React.ReactNode;
  moduleName?: string;
  onResetToDashboard?: () => void;
  onResetSubTab?: () => void;
  resetSubTabLabel?: string;
  onAutoHealAndRetry?: () => Promise<{ fixedIssues: number; summary: string }>;
  compact?: boolean;
  resetKey?: string | number | null;
}

interface ErrorBoundaryState {
  hasError: boolean;
  errorMessage: string;
  componentStack: string;
  occurredAt: string;
  copied: boolean;
  healing: boolean;
  healMessage: string;
}

export class ErrorBoundary extends React.Component<ErrorBoundaryProps, ErrorBoundaryState> {
  private copyTimer: ReturnType<typeof setTimeout> | null = null;

  constructor(props: ErrorBoundaryProps) {
    super(props);
    this.state = {
      hasError: false,
      errorMessage: '',
      componentStack: '',
      occurredAt: '',
      copied: false,
      healing: false,
      healMessage: '',
    };
  }

  static getDerivedStateFromError(error: Error): Partial<ErrorBoundaryState> {
    return {
      hasError: true,
      errorMessage: error?.message || 'An unexpected rendering error occurred.',
      occurredAt: new Date().toISOString(),
    };
  }

  componentDidUpdate(prevProps: Readonly<ErrorBoundaryProps>): void {
    if (this.state.hasError && prevProps.resetKey !== this.props.resetKey) {
      this.setState({
        hasError: false,
        errorMessage: '',
        componentStack: '',
        occurredAt: '',
        copied: false,
        healing: false,
        healMessage: '',
      });
    }
  }

  componentWillUnmount(): void {
    if (this.copyTimer) {
      clearTimeout(this.copyTimer);
      this.copyTimer = null;
    }
  }

  componentDidCatch(error: Error, info: React.ErrorInfo): void {
    const stack = (info?.componentStack || '').trim();
    this.setState({ componentStack: stack });
    console.error(`[GVPL ErrorBoundary${this.props.moduleName ? `: ${this.props.moduleName}` : ''}]`, error, stack);
  }

  private handleRetry = () => {
    this.setState({
      hasError: false,
      errorMessage: '',
      componentStack: '',
      occurredAt: '',
      copied: false,
      healing: false,
      healMessage: '',
    });
  };

  private handleAutoHealAndRetry = async () => {
    if (!this.props.onAutoHealAndRetry || this.state.healing) return;
    this.setState({ healing: true, healMessage: 'Running AI Self-Heal and listener recovery...' });
    try {
      const res = await this.props.onAutoHealAndRetry();
      this.setState({
        healing: false,
        healMessage: res?.summary || 'Self-heal check complete.',
      });
      this.handleRetry();
    } catch (err) {
      this.setState({
        healing: false,
        healMessage: err instanceof Error ? err.message : 'Auto-heal failed; try Reload App.',
      });
    }
  };

  private handleCopyDiagnostics = async () => {
    const lines = [
      `GVPL Nexus ERP Diagnostic Report`,
      `Module: ${this.props.moduleName || 'Global Shell'}`,
      `Occurred At: ${this.state.occurredAt || new Date().toISOString()}`,
      `Message: ${this.state.errorMessage || 'Unknown rendering error'}`,
      this.state.componentStack ? `Component Stack:\n${this.state.componentStack.slice(0, 1200)}` : '',
    ].filter(Boolean);
    const text = lines.join('\n');
    let ok = false;
    try {
      if (navigator?.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        ok = true;
      }
    } catch {
      ok = false;
    }
    if (!ok) {
      try {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed';
        ta.style.left = '-9999px';
        document.body.appendChild(ta);
        ta.focus();
        ta.select();
        ok = document.execCommand('copy');
        document.body.removeChild(ta);
      } catch {
        ok = false;
      }
    }
    if (ok) {
      this.setState({ copied: true });
      if (this.copyTimer) clearTimeout(this.copyTimer);
      this.copyTimer = setTimeout(() => {
        this.setState({ copied: false });
      }, 2500);
    }
  };

  render(): React.ReactNode {
    if (!this.state.hasError) {
      return this.props.children;
    }

    const { moduleName, onResetToDashboard, onResetSubTab, resetSubTabLabel, compact } = this.props;
    return (
      <div
        className={`${
          compact ? 'p-6 my-4' : 'min-h-screen p-6'
        } flex items-center justify-center bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]`}
      >
        <div className="w-full max-w-lg rounded-xl border border-rose-300 dark:border-rose-800 bg-[var(--gvpl-card)] p-6 shadow-xl space-y-4">
          <div className="flex items-start gap-3">
            <div className="w-10 h-10 rounded-lg bg-rose-100 text-rose-700 dark:bg-rose-950/60 dark:text-rose-300 flex items-center justify-center shrink-0">
              <AlertTriangle className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h2 className="text-base font-bold text-[var(--gvpl-text)]">
                {moduleName ? `${moduleName} paused safely` : 'GVPL Nexus ERP paused safely'}
              </h2>
              <p className="text-xs text-[var(--gvpl-text-sec)] mt-0.5">
                Any unsaved form entries are preserved locally. Use Retry below or switch tabs to resume without losing your session.
              </p>
            </div>
          </div>

          {this.state.errorMessage && (
            <div className="px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[11px] font-mono text-rose-600 dark:text-rose-300 break-words space-y-1">
              <div>{this.state.errorMessage}</div>
              {this.state.occurredAt && (
                <div className="text-[10px] text-[var(--gvpl-text-meta)]">Captured: {this.state.occurredAt}</div>
              )}
            </div>
          )}

          {this.state.healMessage && (
            <div className="px-3 py-2 rounded-md border border-emerald-300 bg-emerald-50 dark:border-emerald-800 dark:bg-emerald-950/30 text-[11px] text-emerald-800 dark:text-emerald-200">
              {this.state.healMessage}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-end gap-2 pt-1">
            {this.props.onAutoHealAndRetry && (
              <button
                type="button"
                disabled={this.state.healing}
                onClick={() => void this.handleAutoHealAndRetry()}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-emerald-600 text-white hover:bg-emerald-500 disabled:opacity-60"
              >
                <Sparkles className={`w-3.5 h-3.5 ${this.state.healing ? 'animate-spin' : ''}`} />
                {this.state.healing ? 'Healing...' : 'AI Self-Heal & Retry'}
              </button>
            )}
            <button
              type="button"
              onClick={() => void this.handleCopyDiagnostics()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
            >
              {this.state.copied ? (
                <>
                  <Check className="w-3.5 h-3.5 text-emerald-600" /> Diagnostics Copied
                </>
              ) : (
                <>
                  <Copy className="w-3.5 h-3.5" /> Copy Diagnostics
                </>
              )}
            </button>
            {onResetSubTab && (
              <button
                type="button"
                onClick={() => {
                  onResetSubTab();
                  this.handleRetry();
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
              >
                <RotateCcw className="w-3.5 h-3.5" /> {resetSubTabLabel || 'Switch Sub-Tab'}
              </button>
            )}
            {onResetToDashboard && (
              <button
                type="button"
                onClick={() => {
                  onResetToDashboard();
                  this.handleRetry();
                }}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
              >
                <Home className="w-3.5 h-3.5" /> Return to Dashboard
              </button>
            )}
            <button
              type="button"
              onClick={this.handleRetry}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold bg-[var(--gvpl-accent)] text-white hover:opacity-95"
            >
              <RotateCcw className="w-3.5 h-3.5" /> Retry Screen
            </button>
            <button
              type="button"
              onClick={() => window.location.reload()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] hover:bg-[var(--gvpl-header)]"
            >
              <RefreshCw className="w-3.5 h-3.5" /> Reload App
            </button>
          </div>
        </div>
      </div>
    );
  }
}
