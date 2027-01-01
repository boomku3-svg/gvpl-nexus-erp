import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import { ErrorBoundary } from './components/ErrorBoundary';
import { setupDraftSafeSwUpdates } from './lib/swUpdateGuard';
import './index.css';
import './styles/appleGlassTheme.css';

if (typeof window !== 'undefined') {
  const scrubSecretText = (raw: string) =>
    raw.replace(/(ghp_[A-Za-z0-9_]{10,}|github_pat_[A-Za-z0-9_]{10,}|nvapi-[A-Za-z0-9_-]{10,}|sk-or-v1-[A-Za-z0-9_-]{10,}|AIza[0-9A-Za-z_-]{15,})/g, '[REDACTED]');

  window.addEventListener('unhandledrejection', (event) => {
    const msg = event.reason instanceof Error ? event.reason.message : String(event.reason || 'Unhandled rejection');
    console.warn('[GVPL Async Guard]', scrubSecretText(msg));
  });

  window.addEventListener('error', (event) => {
    const msg = event.error instanceof Error ? event.error.message : String(event.message || 'Window error');
    console.warn('[GVPL Error Guard]', scrubSecretText(msg));
  });
}

if ('serviceWorker' in navigator && window.location.protocol.startsWith('http')) {
  window.addEventListener('load', () => {
    void setupDraftSafeSwUpdates({ swUrl: './sw.js' });
  });
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ErrorBoundary moduleName="GVPL Nexus ERP">
      <App />
    </ErrorBoundary>
  </React.StrictMode>
);

