import { ERP_CONSTANTS, type OnlineUserPresenceSummary, type PresencePlatform, type PresenceSessionRecord, type WorkspaceMember } from '../types/erp';
import type { FirebaseWebConfig } from './firebase';
import { firestoreDbArg } from './cloudSyncParity';
import { safeTimestampMillis } from './cloudSanitizer';

export const PRESENCE_HEARTBEAT_MS = 60_000;
export const PRESENCE_TTL_MS = 135_000;

const DEVICE_ID_STORAGE_KEY = 'gvpl_presence_device_id_v1';
const SESSION_ID_STORAGE_KEY = 'gvpl_presence_session_id_v1';

function randomId(prefix: string): string {
  try {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `${prefix}_${crypto.randomUUID().replace(/-/g, '').slice(0, 16)}`;
    }
  } catch {
    // fallback below
  }
  return `${prefix}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 10)}`;
}

export function getOrCreatePresenceDeviceId(): string {
  try {
    const existing = localStorage.getItem(DEVICE_ID_STORAGE_KEY);
    if (existing && /^[A-Za-z0-9_-]{6,40}$/.test(existing)) return existing;
    const created = randomId('dev').slice(0, 32);
    localStorage.setItem(DEVICE_ID_STORAGE_KEY, created);
    return created;
  } catch {
    return randomId('dev').slice(0, 32);
  }
}

export function getOrCreatePresenceSessionId(): string {
  try {
    const existing = sessionStorage.getItem(SESSION_ID_STORAGE_KEY);
    if (existing && /^[A-Za-z0-9_-]{6,40}$/.test(existing)) return existing;
    const created = randomId('ses').slice(0, 32);
    sessionStorage.setItem(SESSION_ID_STORAGE_KEY, created);
    return created;
  } catch {
    return randomId('ses').slice(0, 32);
  }
}

export function detectWebOrDesktopPlatform(): PresencePlatform {
  if (typeof window !== 'undefined' && (window as unknown as { gvplDesktop?: unknown }).gvplDesktop) {
    return 'desktop';
  }
  return 'web';
}

export function buildPresenceDocId(uid: string, deviceId: string, sessionId: string): string {
  const clean = (raw: string, maxLen: number) => raw.replace(/[^A-Za-z0-9_-]/g, '').slice(0, maxLen) || 'id';
  return `${clean(uid, 40)}__${clean(deviceId, 28)}__${clean(sessionId, 28)}`;
}

export function resolveSessionLastSeenMs(session: Partial<PresenceSessionRecord>): number {
  const serverLastSeen = safeTimestampMillis(session.lastSeen);
  const cachedLastSeen = session.lastSeenMillis || 0;
  const serverUpdatedAt = session.updatedAtMillis || 0;
  const bestServerMs = Math.max(serverLastSeen || 0, cachedLastSeen, serverUpdatedAt);
  if (bestServerMs > 0) return bestServerMs;
  return typeof session.clientHeartbeatMs === 'number' && Number.isFinite(session.clientHeartbeatMs)
    ? session.clientHeartbeatMs
    : 0;
}

export function isPresenceSessionOnline(
  session: Partial<PresenceSessionRecord>,
  nowMs: number = Date.now(),
  ttlMs: number = PRESENCE_TTL_MS
): boolean {
  if (!session || session.status !== 'online') return false;
  if (!session.uid) return false;
  const lastSeenMs = resolveSessionLastSeenMs(session);
  if (lastSeenMs <= 0) return false;
  const ageMs = nowMs - lastSeenMs;
  // Tolerate slight client/server clock skew up to 60s in the future, reject anything older than ttlMs
  return ageMs <= ttlMs && ageMs >= -60_000;
}

const PLATFORM_ORDER: Record<PresencePlatform, number> = {
  desktop: 0,
  web: 1,
  android: 2,
};

export function aggregateOnlineUsers(
  sessions: PresenceSessionRecord[],
  members: WorkspaceMember[],
  nowMs: number = Date.now(),
  ttlMs: number = PRESENCE_TTL_MS
): OnlineUserPresenceSummary[] {
  const approvedMembers = members.filter((m) => m.active && m.role !== 'pending');
  const memberByUid = new Map<string, WorkspaceMember>();
  approvedMembers.forEach((m) => {
    const key = m.uid || m.id;
    if (key) memberByUid.set(key, m);
  });

  const activeByUid = new Map<
    string,
    {
      platforms: Set<PresencePlatform>;
      sessionCount: number;
      lastSeenMs: number;
      fallbackName: string;
      fallbackRole: string;
    }
  >();

  for (const session of sessions) {
    if (!isPresenceSessionOnline(session, nowMs, ttlMs)) continue;
    const uid = session.uid;
    if (!uid) continue;
    // Only show approved active members (or if member doc hasn't finished loading yet, verify against memberByUid when populated)
    if (memberByUid.size > 0 && !memberByUid.has(uid)) continue;
    const existing = activeByUid.get(uid) || {
      platforms: new Set<PresencePlatform>(),
      sessionCount: 0,
      lastSeenMs: 0,
      fallbackName: session.displayName || 'GVPL Staff',
      fallbackRole: session.role || 'staff',
    };
    const plat: PresencePlatform =
      session.platform === 'android' || session.platform === 'desktop' ? session.platform : 'web';
    existing.platforms.add(plat);
    existing.sessionCount += 1;
    existing.lastSeenMs = Math.max(existing.lastSeenMs, resolveSessionLastSeenMs(session));
    if (session.displayName) existing.fallbackName = session.displayName;
    if (session.role) existing.fallbackRole = session.role;
    activeByUid.set(uid, existing);
  }

  const summaries: OnlineUserPresenceSummary[] = [];
  activeByUid.forEach((entry, uid) => {
    const mbr = memberByUid.get(uid);
    const platforms = Array.from(entry.platforms).sort((a, b) => PLATFORM_ORDER[a] - PLATFORM_ORDER[b]);
    summaries.push({
      uid,
      displayName: mbr?.displayName || entry.fallbackName,
      role: mbr?.role || entry.fallbackRole,
      department: mbr?.department || '',
      email: mbr?.email || '',
      platforms,
      sessionCount: entry.sessionCount,
      lastSeenMs: entry.lastSeenMs,
      online: true,
    });
  });

  return summaries.sort((a, b) => a.displayName.localeCompare(b.displayName));
}

export function formatPlatformBadgeLabel(platform: PresencePlatform): string {
  if (platform === 'android') return 'Android';
  if (platform === 'desktop') return 'Desktop';
  return 'Web';
}

export interface OfflinePresenceBeaconParams {
  config: FirebaseWebConfig | null;
  idToken: string;
  sessionDocId: string;
  platform: PresencePlatform;
  displayName: string;
  role: string;
  appVersion: string;
  memberUids: string[];
}

export interface ActiveDeviceSessionItem {
  docId: string;
  uid: string;
  sessionId: string;
  deviceId: string;
  platform: PresencePlatform;
  status: 'online' | 'offline' | 'revoked';
  displayName: string;
  role: string;
  appVersion: string;
  lastSeenMs: number;
  lastSeenText: string;
  isCurrentDevice: boolean;
  isOnlineNow: boolean;
  isRevoked: boolean;
}

export function isPresenceSessionRevoked(session: Partial<PresenceSessionRecord> | null | undefined): boolean {
  return String(session?.status || '').trim().toLowerCase() === 'revoked';
}

export function listActiveDeviceSessions(
  sessions: PresenceSessionRecord[],
  currentSessionDocId: string,
  currentSessionId: string,
  nowMs: number = Date.now(),
  ttlMs: number = PRESENCE_TTL_MS
): ActiveDeviceSessionItem[] {
  return sessions
    .filter((s) => Boolean(s.uid && s.sessionId))
    .map((s) => {
      const seenMs = resolveSessionLastSeenMs(s);
      const docId = s.id || buildPresenceDocId(s.uid, s.deviceId, s.sessionId);
      const isCurrentDevice =
        docId === currentSessionDocId || (Boolean(currentSessionId) && s.sessionId === currentSessionId);
      const revoked = isPresenceSessionRevoked(s);
      const online = !revoked && isPresenceSessionOnline(s, nowMs, ttlMs);
      const plat: PresencePlatform =
        s.platform === 'android' || s.platform === 'desktop' ? s.platform : 'web';
      const lastSeenText =
        seenMs > 0
          ? new Date(seenMs).toLocaleString('en-IN', {
              day: '2-digit',
              month: '2-digit',
              hour: '2-digit',
              minute: '2-digit',
              hour12: false,
            })
          : '-';
      return {
        docId,
        uid: s.uid,
        sessionId: s.sessionId,
        deviceId: s.deviceId,
        platform: plat,
        status: (revoked ? 'revoked' : online ? 'online' : 'offline') as 'online' | 'offline' | 'revoked',
        displayName: s.displayName || 'GVPL Staff',
        role: s.role || 'staff',
        appVersion: s.appVersion || '',
        lastSeenMs: seenMs,
        lastSeenText,
        isCurrentDevice,
        isOnlineNow: online,
        isRevoked: revoked,
      };
    })
    .filter((s) => !s.isRevoked && (s.isOnlineNow || s.isCurrentDevice || nowMs - s.lastSeenMs <= 24 * 60 * 60 * 1000))
    .sort((a, b) => {
      if (a.isCurrentDevice !== b.isCurrentDevice) return a.isCurrentDevice ? -1 : 1;
      if (a.isOnlineNow !== b.isOnlineNow) return a.isOnlineNow ? -1 : 1;
      return b.lastSeenMs - a.lastSeenMs;
    });
}

/**
 * Uses fetch(..., { keepalive: true }) against Firestore REST API so tab close / browser quit
 * completes the offline status write even after Chromium tears down JS execution.
 */
export function sendOfflinePresenceKeepalive(params: OfflinePresenceBeaconParams): void {
  const { config, idToken, sessionDocId, platform, displayName, role, appVersion, memberUids } = params;
  if (!config?.projectId || !idToken || !sessionDocId) return;
  const dbId = firestoreDbArg(config.databaseId) || '(default)';
  const docPath = `projects/${encodeURIComponent(config.projectId)}/databases/${encodeURIComponent(dbId)}/documents/workspaces/${encodeURIComponent(ERP_CONSTANTS.WORKSPACE_ID)}/presence_sessions/${encodeURIComponent(sessionDocId)}`;
  const updateMask = [
    'platform',
    'status',
    'displayName',
    'role',
    'appVersion',
    'lastSeen',
    'clientHeartbeatMs',
    'memberUids',
    'updatedAt',
  ]
    .map((f) => `updateMask.fieldPaths=${encodeURIComponent(f)}`)
    .join('&');
  const url = `https://firestore.googleapis.com/v1/${docPath}?${updateMask}`;
  const nowIso = new Date().toISOString();
  const nowMs = Date.now();
  const body = JSON.stringify({
    fields: {
      platform: { stringValue: platform },
      status: { stringValue: 'offline' },
      displayName: { stringValue: (displayName || 'GVPL Staff').slice(0, 120) },
      role: { stringValue: (role || 'staff').slice(0, 32) },
      appVersion: { stringValue: (appVersion || '').slice(0, 40) },
      lastSeen: { timestampValue: nowIso },
      clientHeartbeatMs: { integerValue: String(nowMs) },
      memberUids: {
        arrayValue: {
          values: memberUids.slice(0, 200).map((u) => ({ stringValue: u })),
        },
      },
      updatedAt: { timestampValue: nowIso },
    },
  });

  try {
    void fetch(url, {
      method: 'PATCH',
      keepalive: true,
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${idToken}`,
      },
      body,
    }).catch(() => {});
  } catch {
    // ignore unload errors
  }
}
