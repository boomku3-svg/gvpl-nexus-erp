import { initializeApp, getApps, deleteApp, type FirebaseApp } from 'firebase/app';
import { getAuth, GoogleAuthProvider, reauthenticateWithPopup, signInWithPopup, signOut, type Auth, type User } from 'firebase/auth';
import {
  clearIndexedDbPersistence,
  getFirestore,
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  terminate,
  waitForPendingWrites,
  type Firestore,
} from 'firebase/firestore';
import { initializeAppCheck, ReCaptchaV3Provider } from 'firebase/app-check';
import { ERP_CONSTANTS } from '../types/erp';
import { firestoreDbArg, normalizeFirestoreDatabaseId } from './cloudSyncParity';

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
  storageBucket: string;
  messagingSenderId: string;
  appId: string;
  databaseId: string;
}

const STORAGE_KEY = 'gvpl_firebase_web_config_v1';

export function getEnvFirebaseConfig(): FirebaseWebConfig | null {
  const apiKey = (import.meta.env.VITE_FIREBASE_API_KEY || '').trim();
  const projectId = (import.meta.env.VITE_FIREBASE_PROJECT_ID || ERP_CONSTANTS.DEFAULT_PROJECT_ID).trim();
  const appId = (import.meta.env.VITE_FIREBASE_APP_ID || '').trim();
  const authDomain = (import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || `${projectId}.firebaseapp.com`).trim();
  const storageBucket = (import.meta.env.VITE_FIREBASE_STORAGE_BUCKET || `${projectId}.firebasestorage.app`).trim();
  const messagingSenderId = (import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID || '').trim();
  const databaseId = normalizeFirestoreDatabaseId(import.meta.env.VITE_FIREBASE_DATABASE_ID);

  if (!apiKey || !projectId) return null;
  return { apiKey, authDomain, projectId, storageBucket, messagingSenderId, appId, databaseId };
}

export function getStoredFirebaseConfig(): FirebaseWebConfig | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<FirebaseWebConfig>;
    if (!parsed.apiKey || !parsed.projectId) return null;
    return {
      apiKey: parsed.apiKey.trim(),
      authDomain: (parsed.authDomain || `${parsed.projectId}.firebaseapp.com`).trim(),
      projectId: parsed.projectId.trim(),
      storageBucket: (parsed.storageBucket || `${parsed.projectId}.firebasestorage.app`).trim(),
      messagingSenderId: (parsed.messagingSenderId || '').trim(),
      appId: (parsed.appId || '').trim(),
      databaseId: normalizeFirestoreDatabaseId(parsed.databaseId),
    };
  } catch {
    return null;
  }
}

export function saveStoredFirebaseConfig(cfg: FirebaseWebConfig): void {
  localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({ ...cfg, databaseId: normalizeFirestoreDatabaseId(cfg.databaseId) })
  );
}

export function clearStoredFirebaseConfig(): void {
  localStorage.removeItem(STORAGE_KEY);
}

export function resolveActiveFirebaseConfig(): FirebaseWebConfig | null {
  return getEnvFirebaseConfig() || getStoredFirebaseConfig();
}

export interface FirebaseHandles {
  app: FirebaseApp;
  auth: Auth;
  db: Firestore;
  config: FirebaseWebConfig;
}

let activeHandles: FirebaseHandles | null = null;

export async function initFirebaseHandles(config: FirebaseWebConfig): Promise<FirebaseHandles> {
  const normalizedConfig: FirebaseWebConfig = {
    ...config,
    databaseId: normalizeFirestoreDatabaseId(config.databaseId),
  };
  if (
    activeHandles &&
    activeHandles.config.apiKey === normalizedConfig.apiKey &&
    activeHandles.config.projectId === normalizedConfig.projectId &&
    activeHandles.config.databaseId === normalizedConfig.databaseId
  ) {
    return activeHandles;
  }

  for (const existing of getApps()) {
    try {
      await deleteApp(existing);
    } catch {
      // ignore teardown errors
    }
  }

  const app = initializeApp({
    apiKey: normalizedConfig.apiKey,
    authDomain: normalizedConfig.authDomain,
    projectId: normalizedConfig.projectId,
    storageBucket: normalizedConfig.storageBucket,
    messagingSenderId: normalizedConfig.messagingSenderId || undefined,
    appId: normalizedConfig.appId || undefined,
  });

  const appCheckSiteKey = (import.meta.env.VITE_FIREBASE_APP_CHECK_SITE_KEY || '').trim();
  if (appCheckSiteKey && typeof window !== 'undefined' && window.location.protocol.startsWith('http')) {
    try {
      initializeAppCheck(app, {
        provider: new ReCaptchaV3Provider(appCheckSiteKey),
        isTokenAutoRefreshEnabled: true,
      });
    } catch {
      // ignore duplicate or unsupported App Check init in offline/Electron contexts
    }
  }

  const auth = getAuth(app);
  let db: Firestore;
  const targetDbId = firestoreDbArg(normalizedConfig.databaseId);
  try {
    db = initializeFirestore(
      app,
      {
        localCache: persistentLocalCache({
          tabManager: persistentMultipleTabManager(),
        }),
      },
      targetDbId
    );
  } catch {
    db = targetDbId ? getFirestore(app, targetDbId) : getFirestore(app);
  }
  activeHandles = { app, auth, db, config: normalizedConfig };
  return activeHandles;
}

export async function waitForCloudWrites(
  db: Firestore,
  timeoutMs = 7000
): Promise<'SYNCED' | 'PENDING_TIMEOUT'> {
  let timerId: ReturnType<typeof setTimeout> | undefined;
  try {
    const result = await Promise.race<'SYNCED' | 'PENDING_TIMEOUT'>([
      waitForPendingWrites(db).then(() => 'SYNCED' as const),
      new Promise<'PENDING_TIMEOUT'>((resolve) => {
        timerId = setTimeout(() => resolve('PENDING_TIMEOUT'), timeoutMs);
      }),
    ]);
    return result;
  } finally {
    if (timerId !== undefined) clearTimeout(timerId);
  }
}

export async function clearFirestoreLocalCache(): Promise<{
  terminated: boolean;
  cleared: boolean;
  error?: string;
}> {
  const handlesToClear = activeHandles;
  activeHandles = null;
  let terminated = false;
  let cleared = false;
  let error: string | undefined;
  if (handlesToClear?.db) {
    try {
      await terminate(handlesToClear.db);
      terminated = true;
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
    try {
      await clearIndexedDbPersistence(handlesToClear.db);
      cleared = true;
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  }
  return { terminated, cleared, error };
}

const DRIVE_TOKEN_KEY = 'gvpl_gdrive_token_v1';
const DRIVE_LINK_KEY = 'gvpl_gdrive_link_v1';
export const DRIVE_FOLDER_STORAGE_KEY = 'gvpl_gdrive_folder_id_v1';
export const GOOGLE_DRIVE_FILE_SCOPE = 'https://www.googleapis.com/auth/drive.file';

let inMemoryDriveToken: GoogleDriveTokenSession | null = null;

export interface GoogleDriveTokenSession {
  accessToken: string;
  expiresAt: number;
  email: string;
}

export interface GoogleDriveLinkState {
  linked: boolean;
  email: string;
  folderId: string;
  folderUrl: string;
  linkedAt: number;
}

export function getSavedGoogleDriveLink(): GoogleDriveLinkState | null {
  try {
    const raw = localStorage.getItem(DRIVE_LINK_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<GoogleDriveLinkState>;
    if (!parsed.linked) return null;
    return {
      linked: true,
      email: parsed.email || '',
      folderId: parsed.folderId || '',
      folderUrl: parsed.folderUrl || (parsed.folderId ? `https://drive.google.com/drive/folders/${parsed.folderId}` : ''),
      linkedAt: typeof parsed.linkedAt === 'number' ? parsed.linkedAt : Date.now(),
    };
  } catch {
    return null;
  }
}

export function saveGoogleDriveLink(patch: Partial<GoogleDriveLinkState>): GoogleDriveLinkState {
  const prev = getSavedGoogleDriveLink();
  const next: GoogleDriveLinkState = {
    linked: patch.linked ?? true,
    email: patch.email ?? prev?.email ?? '',
    folderId: patch.folderId ?? prev?.folderId ?? '',
    folderUrl: patch.folderUrl ?? prev?.folderUrl ?? '',
    linkedAt: patch.linkedAt ?? prev?.linkedAt ?? Date.now(),
  };
  try {
    localStorage.setItem(DRIVE_LINK_KEY, JSON.stringify(next));
    if (next.folderId) {
      localStorage.setItem(DRIVE_FOLDER_STORAGE_KEY, next.folderId);
    }
  } catch {
    // ignore storage quota issues
  }
  return next;
}

export function getStoredGoogleDriveToken(): GoogleDriveTokenSession | null {
  try {
    // Purge any legacy persistent localStorage token immediately
    if (localStorage.getItem(DRIVE_TOKEN_KEY)) {
      localStorage.removeItem(DRIVE_TOKEN_KEY);
    }
    if (inMemoryDriveToken) {
      if (Date.now() < inMemoryDriveToken.expiresAt - 30_000) {
        return inMemoryDriveToken;
      }
      inMemoryDriveToken = null;
    }
    const raw = sessionStorage.getItem(DRIVE_TOKEN_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<GoogleDriveTokenSession>;
    if (!parsed.accessToken || typeof parsed.expiresAt !== 'number') return null;
    if (Date.now() >= parsed.expiresAt - 30_000) {
      sessionStorage.removeItem(DRIVE_TOKEN_KEY);
      return null;
    }
    inMemoryDriveToken = {
      accessToken: parsed.accessToken,
      expiresAt: parsed.expiresAt,
      email: parsed.email || '',
    };
    return inMemoryDriveToken;
  } catch {
    return null;
  }
}

export function saveGoogleDriveToken(accessToken: string, email: string, expiresInSec = 3300): GoogleDriveTokenSession {
  const session: GoogleDriveTokenSession = {
    accessToken,
    expiresAt: Date.now() + expiresInSec * 1000,
    email,
  };
  inMemoryDriveToken = session;
  try {
    localStorage.removeItem(DRIVE_TOKEN_KEY);
    sessionStorage.setItem(DRIVE_TOKEN_KEY, JSON.stringify(session));
    saveGoogleDriveLink({ linked: true, email: email || getSavedGoogleDriveLink()?.email || '', linkedAt: Date.now() });
  } catch {
    // ignore storage quota issues
  }
  return session;
}

export function clearGoogleDriveToken(keepLinkMetadata = false): void {
  inMemoryDriveToken = null;
  try {
    localStorage.removeItem(DRIVE_TOKEN_KEY);
    sessionStorage.removeItem(DRIVE_TOKEN_KEY);
    if (!keepLinkMetadata) {
      localStorage.removeItem(DRIVE_LINK_KEY);
      localStorage.removeItem(DRIVE_FOLDER_STORAGE_KEY);
      sessionStorage.removeItem(DRIVE_FOLDER_STORAGE_KEY);
    }
  } catch {
    // ignore
  }
}

export async function signInWithGooglePopup(auth: Auth): Promise<User> {
  const provider = new GoogleAuthProvider();
  provider.addScope(GOOGLE_DRIVE_FILE_SCOPE);
  provider.setCustomParameters({
    prompt: 'select_account',
    include_granted_scopes: 'true',
  });
  const result = await signInWithPopup(auth, provider);
  const cred = GoogleAuthProvider.credentialFromResult(result);
  if (cred?.accessToken) {
    saveGoogleDriveToken(cred.accessToken, result.user.email || '');
  }
  return result.user;
}

const DRIVE_AUTH_APP_NAME = 'gvpl-drive-oauth';

export async function connectGoogleDrivePopup(
  auth: Auth,
  opts?: { loginHint?: string; forceConsent?: boolean }
): Promise<GoogleDriveTokenSession> {
  const provider = new GoogleAuthProvider();
  provider.addScope(GOOGLE_DRIVE_FILE_SCOPE);
  const savedLink = getSavedGoogleDriveLink();
  const explicitHint = opts?.forceConsent ? '' : (opts?.loginHint || savedLink?.email || '').trim();
  const params: Record<string, string> = {
    include_granted_scopes: 'true',
  };
  if (explicitHint) {
    params.login_hint = explicitHint;
  }
  if (opts?.forceConsent || !savedLink?.linked) {
    params.prompt = explicitHint ? 'consent' : 'consent select_account';
  }
  provider.setCustomParameters(params);

  const driveApp =
    getApps().find((a) => a.name === DRIVE_AUTH_APP_NAME) ||
    initializeApp(auth.app.options, DRIVE_AUTH_APP_NAME);
  const driveAuth = getAuth(driveApp);
  try {
    const result = await signInWithPopup(driveAuth, provider);
    const cred = GoogleAuthProvider.credentialFromResult(result);
    const accessToken = cred?.accessToken;
    if (!accessToken) {
      throw new Error('Google Drive access token was not returned. Please allow Drive access in the Google popup.');
    }
    return saveGoogleDriveToken(accessToken, result.user.email || explicitHint);
  } finally {
    await signOut(driveAuth).catch(() => {});
  }
}

export async function signOutFirebase(auth: Auth): Promise<void> {
  clearGoogleDriveToken(false);
  await signOut(auth);
}

/**
 * Step-up Google re-authentication for sensitive Admin/Checker actions, PIN resets,
 * or disabling App Lock. Confirms the re-authenticated account matches the active session UID.
 */
export async function reauthenticateWithGooglePopup(auth: Auth): Promise<{ ok: boolean; email: string }> {
  const currentUser = auth.currentUser;
  if (!currentUser) {
    throw new Error('No active Google session found. Please sign in again.');
  }
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({
    prompt: 'select_account',
    ...(currentUser.email ? { login_hint: currentUser.email } : {}),
  });
  const result = await reauthenticateWithPopup(currentUser, provider);
  if (result.user.uid !== currentUser.uid) {
    throw new Error('Re-authenticated Google account does not match the signed-in user.');
  }
  return { ok: true, email: result.user.email || currentUser.email || '' };
}
