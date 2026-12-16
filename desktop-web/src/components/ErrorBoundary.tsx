import React from 'react';
import { AlertTriangle, Home, RefreshCw, RotateCcw } from 'lucide-react';

interface ErrorBoundaryProps {
  children: React.ReactNode;
  moduleName?: string;
  onResetToDashboard?: () => void;
  onResetSubTab?: () => void;
  resetSubTabLabel?: string;
  compact?: boolean;
  resetKey?: string | number | null;
}

interface ErrorBoundaryState {
  hasError: boolean;
  errorMessage: string;
}

export class ErrorBoundary extends React.Component<ErrorBoundaryProps, ErrorBoundaryState> {
  constructor(props: ErrorBoundaryProps) {
    super(props);
    this.state = {
      hasError: false,
      errorMessage: '',
    };
  }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return {
      hasError: true,
      errorMessage: error?.message || 'An unexpected rendering error occurred.',
    };
  }

  componentDidUpdate(prevProps: Readonly<ErrorBoundaryProps>): void {
    if (this.state.hasError && prevProps.resetKey !== this.props.resetKey) {
      this.setState({ hasError: false, errorMessage: '' });
    }
  }

  componentDidCatch(error: Error, info: React.ErrorInfo): void {
    console.error(`[GVPL ErrorBoundary${this.props.moduleName ? `: ${this.props.moduleName}` : ''}]`, error, info.componentStack);
  }

  private handleRetry = () => {
    this.setState({ hasError: false, errorMessage: '' });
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
            <div className="px-3 py-2 rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-header)] text-[11px] font-mono text-rose-600 dark:text-rose-300 break-words">
              {this.state.errorMessage}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-end gap-2 pt-1">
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
