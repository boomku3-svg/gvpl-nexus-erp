import React, { useState } from 'react';
import { Clock, ExternalLink, KeyRound, LogOut, RefreshCw, ShieldCheck, Wrench } from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { ERP_CONSTANTS } from '../types/erp';
import { isElectronApp, openExternalUrl } from '../lib/updater';
import { clearStoredFirebaseConfig, type FirebaseWebConfig } from '../lib/firebase';

export const FirebaseConfigSetup: React.FC<{ onDone?: () => void }> = ({ onDone }) => {
  const { firebaseConfig, configureFirebase } = useErp();
  const [jsonPaste, setJsonPaste] = useState('');
  const [apiKey, setApiKey] = useState(firebaseConfig?.apiKey || '');
  const [authDomain, setAuthDomain] = useState(
    firebaseConfig?.authDomain || `${ERP_CONSTANTS.DEFAULT_PROJECT_ID}.firebaseapp.com`
  );
  const [projectId, setProjectId] = useState(firebaseConfig?.projectId || ERP_CONSTANTS.DEFAULT_PROJECT_ID);
  const [storageBucket, setStorageBucket] = useState(
    firebaseConfig?.storageBucket || `${ERP_CONSTANTS.DEFAULT_PROJECT_ID}.firebasestorage.app`
  );
  const [messagingSenderId, setMessagingSenderId] = useState(firebaseConfig?.messagingSenderId || '843610939284');
  const [appId, setAppId] = useState(firebaseConfig?.appId || '');
  const [databaseId, setDatabaseId] = useState(firebaseConfig?.databaseId || ERP_CONSTANTS.DEFAULT_DATABASE_ID);
  const [err, setErr] = useState<string | null>(null);

  const parseSnippet = () => {
    setErr(null);
    const raw = jsonPaste.trim();
    if (!raw) return;
    try {
      const parsed = JSON.parse(raw) as Partial<FirebaseWebConfig>;
      if (parsed.apiKey) setApiKey(parsed.apiKey);
      if (parsed.authDomain) setAuthDomain(parsed.authDomain);
      if (parsed.projectId) setProjectId(parsed.projectId);
      if (parsed.storageBucket) setStorageBucket(parsed.storageBucket);
      if (parsed.messagingSenderId) setMessagingSenderId(parsed.messagingSenderId);
      if (parsed.appId) setAppId(parsed.appId);
      if (parsed.databaseId) setDatabaseId(parsed.databaseId);
      return;
    } catch {
      // Try extracting JS object fields from Firebase Console snippet
      const grab = (k: string) => {
        const m = raw.match(new RegExp(`${k}\\s*[:=]\\s*["']([^"']+)["']`));
        return m ? m[1] : '';
      };
      const ak = grab('apiKey');
      if (!ak) {
        setErr('Could not detect apiKey in pasted text. Paste either JSON or the firebaseConfig snippet from Firebase Console.');
        return;
      }
      setApiKey(ak);
      if (grab('authDomain')) setAuthDomain(grab('authDomain'));
      if (grab('projectId')) setProjectId(grab('projectId'));
      if (grab('storageBucket')) setStorageBucket(grab('storageBucket'));
      if (grab('messagingSenderId')) setMessagingSenderId(grab('messagingSenderId'));
      if (grab('appId')) setAppId(grab('appId'));
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!apiKey.trim() || !projectId.trim()) {
      setErr('Firebase Web API Key and Project ID are required.');
      return;
    }
    await configureFirebase({
      apiKey: apiKey.trim(),
      authDomain: authDomain.trim() || `${projectId.trim()}.firebaseapp.com`,
      projectId: projectId.trim(),
      storageBucket: storageBucket.trim() || `${projectId.trim()}.firebasestorage.app`,
      messagingSenderId: messagingSenderId.trim(),
      appId: appId.trim(),
      databaseId: databaseId.trim() || ERP_CONSTANTS.DEFAULT_DATABASE_ID,
    });
    onDone?.();
  };

  return (
    <div className="min-h-screen flex items-center justify-center p-4 bg-[var(--gvpl-bg)]">
      <form
        onSubmit={handleSave}
        className="w-full max-w-2xl rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-xl overflow-hidden"
      >
        <div className="px-6 py-4 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] flex items-center gap-3">
          <img src="./icon.png" alt="GVPL" className="w-10 h-10 rounded-lg border border-[var(--gvpl-border)]" />
          <div>
            <h1 className="text-base font-bold text-[var(--gvpl-text)]">Connect GVPL Nexus ERP Cloud</h1>
            <p className="text-xs text-[var(--gvpl-text-sec)]">
              One-time setup to link this Desktop / Web app with your Android app&apos;s live Firebase database
            </p>
          </div>
        </div>

        <div className="p-6 space-y-4 text-xs">
          <div className="p-3.5 rounded-lg bg-[var(--gvpl-accent-soft)] border border-[var(--gvpl-accent-border)] text-[var(--gvpl-text)] space-y-1">
            <div className="font-semibold flex items-center gap-1.5 text-[var(--gvpl-accent)]">
              <KeyRound className="w-3.5 h-3.5" />
              Where to get these values (takes 30 seconds):
            </div>
            <p className="text-[var(--gvpl-text-sec)] leading-relaxed">
              Open Firebase Console → Project <span className="font-mono font-semibold">{ERP_CONSTANTS.DEFAULT_PROJECT_ID}</span> → Project Settings →
              Your apps → Add Web App (<span className="font-mono">&lt;/&gt;</span>) → copy the <span className="font-mono">firebaseConfig</span> block and paste below.
              To bake it automatically into every GitHub `.exe`/`.dmg`/`.AppImage` build, add the same JSON as GitHub Repository Secret{' '}
              <span className="font-mono font-semibold">FIREBASE_WEB_CONFIG_JSON</span>.
            </p>
          </div>

          <div className="space-y-1.5">
            <label className="font-medium text-[var(--gvpl-text-sec)]">Quick Paste Firebase Config Snippet (Optional)</label>
            <div className="flex gap-2">
              <textarea
                rows={3}
                value={jsonPaste}
                onChange={(e) => setJsonPaste(e.target.value)}
                placeholder='{ "apiKey": "AIza...", "authDomain": "...", "projectId": "gen-lang-client-0238064153", "appId": "1:..." }'
                className="flex-1 px-3 py-2 font-mono text-[11px] rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)]"
              />
              <button
                type="button"
                onClick={parseSnippet}
                className="px-3 py-2 rounded-md border border-[var(--gvpl-accent)] text-[var(--gvpl-accent)] font-semibold hover:bg-[var(--gvpl-accent-soft)] self-start"
              >
                Auto-Fill
              </button>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Web API Key *</span>
              <input
                required
                value={apiKey}
                onChange={(e) => setApiKey(e.target.value)}
                placeholder="AIzaSy..."
                className="w-full px-3 py-2 font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Web App ID</span>
              <input
                value={appId}
                onChange={(e) => setAppId(e.target.value)}
                placeholder="1:843610939284:web:..."
                className="w-full px-3 py-2 font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Project ID *</span>
              <input
                required
                value={projectId}
                onChange={(e) => setProjectId(e.target.value)}
                className="w-full px-3 py-2 font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Auth Domain</span>
              <input
                value={authDomain}
                onChange={(e) => setAuthDomain(e.target.value)}
                className="w-full px-3 py-2 font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              />
            </label>
            <label className="space-y-1 sm:col-span-2">
              <span className="font-medium text-[var(--gvpl-text-sec)]">Named Firestore Database ID (Synced with Android)</span>
              <input
                value={databaseId}
                onChange={(e) => setDatabaseId(e.target.value)}
                className="w-full px-3 py-2 font-mono rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] text-[var(--gvpl-text)]"
              />
            </label>
          </div>

          {err && (
            <div className="p-3 rounded-md bg-rose-50 dark:bg-rose-950/60 border border-rose-300 dark:border-rose-800 text-rose-700 dark:text-rose-300">
              {err}
            </div>
          )}

          <div className="flex items-center justify-between pt-2">
            <button
              type="button"
              onClick={() => openExternalUrl(`https://console.firebase.google.com/project/${projectId}/settings/general`)}
              className="inline-flex items-center gap-1.5 text-[var(--gvpl-accent)] font-medium hover:underline"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              Open Firebase Console
            </button>
            <button
              type="submit"
              className="px-5 py-2.5 rounded-md bg-[var(--gvpl-accent)] text-white font-semibold hover:opacity-95"
            >
              Save &amp; Connect Cloud
            </button>
          </div>
        </div>
      </form>
    </div>
  );
};

export const AuthGate: React.FC = () => {
  const { accessStatus, user, authError, signIn, signOutUser, refreshAccess } = useErp();
  const [showConfigEdit, setShowConfigEdit] = useState(false);

  if (accessStatus === 'CONFIG_REQUIRED' || showConfigEdit) {
    return <FirebaseConfigSetup onDone={() => setShowConfigEdit(false)} />;
  }

  if (accessStatus === 'LOADING') {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center gap-3 bg-[var(--gvpl-bg)]">
        <div className="w-10 h-10 rounded-full border-4 border-[var(--gvpl-accent)]/25 border-t-[var(--gvpl-accent)] animate-spin" />
        <p className="text-sm font-medium text-[var(--gvpl-text-sec)]">Connecting to GVPL Nexus ERP Cloud...</p>
      </div>
    );
  }

  if (accessStatus === 'PENDING_APPROVAL') {
    return (
      <div className="min-h-screen flex items-center justify-center p-4 bg-[var(--gvpl-bg)]">
        <div className="w-full max-w-md rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-6 shadow-xl space-y-4">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-lg bg-amber-100 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 flex items-center justify-center">
              <Clock className="w-6 h-6" />
            </div>
            <div>
              <h2 className="text-base font-bold text-[var(--gvpl-text)]">Pending Admin Approval</h2>
              <span className="inline-block mt-0.5 px-2 py-0.5 text-[10px] font-bold rounded bg-amber-100 text-amber-800 border border-amber-300">
                ACCESS REQUESTED
              </span>
            </div>
          </div>
          <p className="text-xs leading-relaxed text-[var(--gvpl-text-sec)]">
            Your Google account has requested access to the Ghanshyam Valves Private Limited shared ERP workspace.
            Ask your GVPL ERP Administrator to approve your account in <strong>User Master &amp; RBAC</strong> (on Android or Desktop).
          </p>
          <div className="rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] p-3 text-xs space-y-1.5">
            <div className="flex justify-between gap-2">
              <span className="text-[var(--gvpl-text-meta)]">Account Name</span>
              <span className="font-semibold text-[var(--gvpl-text)]">{user?.displayName || '-'}</span>
            </div>
            <div className="flex justify-between gap-2">
              <span className="text-[var(--gvpl-text-meta)]">Email</span>
              <span className="font-mono text-[var(--gvpl-text)]">{user?.email || '-'}</span>
            </div>
            <div className="flex justify-between gap-2">
              <span className="text-[var(--gvpl-text-meta)]">Request UID</span>
              <span className="font-mono text-[11px] text-[var(--gvpl-text)] truncate">{user?.uid || '-'}</span>
            </div>
          </div>
          <div className="flex gap-2 pt-1">
            <button
              type="button"
              onClick={signOutUser}
              className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2.5 rounded-md border border-[var(--gvpl-border)] text-xs font-semibold text-[var(--gvpl-text)] hover:border-[var(--gvpl-accent)]"
            >
              <LogOut className="w-3.5 h-3.5" />
              Sign Out
            </button>
            <button
              type="button"
              onClick={refreshAccess}
              className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2.5 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              Check Status
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-4 bg-[var(--gvpl-bg)]">
      <div className="w-full max-w-md rounded-xl border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] shadow-2xl overflow-hidden">
        <div className="p-6 bg-gradient-to-br from-[#0052CC] to-[#003380] text-white space-y-3">
          <div className="flex items-center gap-3">
            <img src="./icon.png" alt="GVPL Nexus ERP" className="w-12 h-12 rounded-xl bg-white p-1 shadow" />
            <div>
              <h1 className="text-lg font-bold tracking-tight">GVPL Nexus ERP</h1>
              <p className="text-xs text-blue-100">Ghanshyam Valves Private Limited</p>
            </div>
          </div>
          <p className="text-xs text-blue-100/90 leading-relaxed">
            Industrial Valve Manufacturing ERP — Desktop &amp; Web Edition synced live with your Android shop-floor devices.
          </p>
        </div>

        <div className="p-6 space-y-4">
          <div className="flex items-start gap-2.5 p-3 rounded-lg bg-[var(--gvpl-header)] border border-[var(--gvpl-border)] text-xs text-[var(--gvpl-text-sec)]">
            <ShieldCheck className="w-4 h-4 text-[var(--gvpl-accent)] shrink-0 mt-0.5" />
            <span>
              Zero-trust Google Sign-In protected by GVPL Cloud RBAC. All entries sync instantly with Android devices.
            </span>
          </div>

          {authError && (
            <div className="p-3 rounded-lg bg-rose-50 dark:bg-rose-950/60 border border-rose-300 dark:border-rose-800 text-xs text-rose-700 dark:text-rose-300">
              {authError}
            </div>
          )}

          <button
            type="button"
            onClick={signIn}
            className="w-full flex items-center justify-center gap-2.5 px-4 py-3 rounded-lg bg-[var(--gvpl-accent)] text-white font-semibold text-sm hover:opacity-95 shadow-sm"
          >
            Sign in with Google
          </button>

          {isElectronApp() && (
            <button
              type="button"
              onClick={() => openExternalUrl(window.location.href)}
              className="w-full flex items-center justify-center gap-2 px-4 py-2 rounded-lg border border-[var(--gvpl-border)] text-xs font-medium text-[var(--gvpl-text-sec)] hover:border-[var(--gvpl-accent)] hover:text-[var(--gvpl-text)]"
            >
              <ExternalLink className="w-3.5 h-3.5" />
              Open in System Browser (Chrome / Edge / Safari)
            </button>
          )}

          <div className="pt-2 border-t border-[var(--gvpl-border)] flex items-center justify-between text-[11px] text-[var(--gvpl-text-meta)]">
            <button
              type="button"
              onClick={() => setShowConfigEdit(true)}
              className="inline-flex items-center gap-1 hover:text-[var(--gvpl-accent)]"
            >
              <Wrench className="w-3 h-3" />
              Edit Firebase Web Config
            </button>
            <button
              type="button"
              onClick={() => {
                clearStoredFirebaseConfig();
                window.location.reload();
              }}
              className="hover:text-rose-500"
            >
              Reset Local Config
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
