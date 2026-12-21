import type { TeamMessageRecord } from '../types/erp';

export const GROUP_CHANNELS = ['GENERAL', 'PRODUCTION', 'QUALITY', 'DISPATCH'] as const;
export type GroupChannelCode = (typeof GROUP_CHANNELS)[number];

export interface ChatChannelMeta {
  id: GroupChannelCode;
  label: string;
  desc: string;
}

export const PLANT_CHANNELS: ChatChannelMeta[] = [
  { id: 'GENERAL', label: '# All Staff', desc: 'Plant-wide broadcast & announcements' },
  { id: 'PRODUCTION', label: '# Production', desc: 'PRC progress, CNC, forging & shift handover' },
  { id: 'QUALITY', label: '# Quality & NDT', desc: 'Hydro testing, API 598 & QC hold coordination' },
  { id: 'DISPATCH', label: '# Dispatch', desc: 'Packing boxes, LR details & urgent deliveries' },
];

export const QUICK_PLANT_TEMPLATES: string[] = [
  'Shift started - all machines running',
  'Please check PRC status update',
  'QC hydro test ready for inspection',
  'Dispatch vehicle arrived at gate',
];

export interface NormalizedTeamMessage {
  channel: TeamMessageRecord['channel'];
  recipientUid: string;
  recipientName: string;
  messageText: string;
  priority: 'NORMAL' | 'URGENT';
}

export interface AdminDmPairThread {
  pairKey: string;
  uidA: string;
  nameA: string;
  uidB: string;
  nameB: string;
  messageCount: number;
  urgentCount: number;
  lastMessageText: string;
  lastSentTimeText: string;
  lastMillis: number;
}

export function formatChatTimestamp(millis: number = Date.now()): string {
  const d = new Date(millis);
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const min = String(d.getMinutes()).padStart(2, '0');
  return `${dd}-${mm} ${hh}:${min}`;
}

export function isGroupChannel(ch: string): ch is GroupChannelCode {
  return (GROUP_CHANNELS as readonly string[]).includes(ch);
}

export function threadKeyFor(channel: TeamMessageRecord['channel'], dmTargetUid?: string | null): string {
  if (channel === 'DIRECT' && dmTargetUid && dmTargetUid.trim()) {
    return `DM:${dmTargetUid.trim()}`;
  }
  return channel;
}

export function dmPairKey(uidA: string, uidB: string): string {
  const a = uidA.trim();
  const b = uidB.trim();
  return a <= b ? `DM_PAIR:${a}__${b}` : `DM_PAIR:${b}__${a}`;
}

export function normalizeOutgoingMessage(params: {
  channel: TeamMessageRecord['channel'];
  recipientUid?: string;
  recipientName?: string;
  messageText: string;
  priority?: 'NORMAL' | 'URGENT';
  senderUid: string;
}): { ok: true; value: NormalizedTeamMessage } | { ok: false; error: string } {
  const cleanChannel = (params.channel || '').trim().toUpperCase() as TeamMessageRecord['channel'];
  if (!isGroupChannel(cleanChannel) && cleanChannel !== 'DIRECT') {
    return { ok: false, error: `Invalid chat channel: ${params.channel}` };
  }
  const cleanText = (params.messageText || '').trim().slice(0, 1950);
  if (!cleanText) {
    return { ok: false, error: 'Message cannot be empty.' };
  }
  const cleanPriority: 'NORMAL' | 'URGENT' =
    (params.priority || 'NORMAL').trim().toUpperCase() === 'URGENT' ? 'URGENT' : 'NORMAL';

  if (cleanChannel === 'DIRECT') {
    const cleanRecipient = (params.recipientUid || '').trim().slice(0, 128);
    if (!cleanRecipient || cleanRecipient.toUpperCase() === 'ALL') {
      return { ok: false, error: 'Select a colleague before sending a direct message.' };
    }
    if (params.senderUid && cleanRecipient === params.senderUid.trim()) {
      return { ok: false, error: 'You cannot send a direct message to yourself.' };
    }
    const cleanName = (params.recipientName || '').trim().slice(0, 120) || 'Colleague';
    return {
      ok: true,
      value: {
        channel: 'DIRECT',
        recipientUid: cleanRecipient,
        recipientName: cleanName,
        messageText: cleanText,
        priority: cleanPriority,
      },
    };
  }

  return {
    ok: true,
    value: {
      channel: cleanChannel,
      recipientUid: 'ALL',
      recipientName: 'All Staff',
      messageText: cleanText,
      priority: cleanPriority,
    },
  };
}

export function canViewTeamMessage(msg: TeamMessageRecord, myUid: string, isAdmin: boolean): boolean {
  if (isAdmin) return true;
  if (isGroupChannel(msg.channel)) return true;
  if (msg.channel === 'DIRECT') {
    const uid = myUid.trim();
    return Boolean(uid) && (msg.senderUid === uid || msg.recipientUid === uid);
  }
  return false;
}

export function sortTeamMessages(messages: TeamMessageRecord[]): TeamMessageRecord[] {
  return [...messages].sort((a, b) => {
    const ta = a.createdAtMillis && a.createdAtMillis > 0 ? a.createdAtMillis : Number.MAX_SAFE_INTEGER;
    const tb = b.createdAtMillis && b.createdAtMillis > 0 ? b.createdAtMillis : Number.MAX_SAFE_INTEGER;
    if (ta !== tb) return ta - tb;
    const timeCmp = (a.sentTimeText || '').localeCompare(b.sentTimeText || '');
    if (timeCmp !== 0) return timeCmp;
    return (a.id || '').localeCompare(b.id || '');
  });
}

export function filterTeamMessages(params: {
  messages: TeamMessageRecord[];
  channel: TeamMessageRecord['channel'];
  dmTargetUid?: string | null;
  oversightPair?: AdminDmPairThread | null;
  myUid: string;
  isAdmin: boolean;
  searchQuery?: string;
  urgentOnly?: boolean;
}): TeamMessageRecord[] {
  const needle = (params.searchQuery || '').trim().toLowerCase();
  const filtered = params.messages.filter((msg) => {
    if (!canViewTeamMessage(msg, params.myUid, params.isAdmin)) return false;
    let matchesThread = false;
    if (params.oversightPair && params.isAdmin) {
      const { uidA, uidB } = params.oversightPair;
      matchesThread =
        msg.channel === 'DIRECT' &&
        ((msg.senderUid === uidA && msg.recipientUid === uidB) ||
          (msg.senderUid === uidB && msg.recipientUid === uidA));
    } else if (params.channel === 'DIRECT' && params.dmTargetUid) {
      matchesThread =
        msg.channel === 'DIRECT' &&
        ((msg.senderUid === params.myUid && msg.recipientUid === params.dmTargetUid) ||
          (msg.senderUid === params.dmTargetUid && msg.recipientUid === params.myUid));
    } else {
      matchesThread = msg.channel === params.channel;
    }
    if (!matchesThread) return false;
    if (params.urgentOnly && msg.priority !== 'URGENT') return false;
    if (needle) {
      const hay = `${msg.messageText || ''} ${msg.senderName || ''} ${msg.senderEmail || ''} ${
        msg.recipientName || ''
      } ${msg.sentTimeText || ''}`.toLowerCase();
      if (!hay.includes(needle)) return false;
    }
    return true;
  });
  return sortTeamMessages(filtered);
}

export function listOtherStaffDmThreads(
  messages: TeamMessageRecord[],
  myUid: string,
  isAdmin: boolean
): AdminDmPairThread[] {
  if (!isAdmin) return [];
  const cleanMyUid = myUid.trim();
  const grouped = new Map<string, TeamMessageRecord[]>();
  for (const msg of messages) {
    if (msg.channel !== 'DIRECT') continue;
    const sUid = (msg.senderUid || '').trim();
    const rUid = (msg.recipientUid || '').trim();
    if (!sUid || !rUid || rUid.toUpperCase() === 'ALL' || sUid === rUid) continue;
    if (cleanMyUid && (sUid === cleanMyUid || rUid === cleanMyUid)) continue;
    const key = dmPairKey(sUid, rUid);
    const bucket = grouped.get(key);
    if (bucket) bucket.push(msg);
    else grouped.set(key, [msg]);
  }
  const result: AdminDmPairThread[] = [];
  for (const [pairKey, msgs] of grouped.entries()) {
    const sorted = sortTeamMessages(msgs);
    const latest = sorted[sorted.length - 1];
    const [uidA, uidB] = [latest.senderUid.trim(), latest.recipientUid.trim()].sort();
    const resolveName = (uid: string): string => {
      for (let i = sorted.length - 1; i >= 0; i--) {
        if (sorted[i].senderUid === uid && sorted[i].senderName?.trim()) return sorted[i].senderName;
      }
      for (let i = sorted.length - 1; i >= 0; i--) {
        if (sorted[i].recipientUid === uid && sorted[i].recipientName?.trim()) return sorted[i].recipientName;
      }
      return uid.slice(0, 8);
    };
    result.push({
      pairKey,
      uidA,
      nameA: resolveName(uidA),
      uidB,
      nameB: resolveName(uidB),
      messageCount: sorted.length,
      urgentCount: sorted.filter((m) => m.priority === 'URGENT').length,
      lastMessageText: latest.messageText || '',
      lastSentTimeText: latest.sentTimeText || '',
      lastMillis: latest.createdAtMillis && latest.createdAtMillis > 0 ? latest.createdAtMillis : 0,
    });
  }
  return result.sort((a, b) => {
    if (a.lastMillis !== b.lastMillis) return b.lastMillis - a.lastMillis;
    return b.lastSentTimeText.localeCompare(a.lastSentTimeText);
  });
}

export function computeUnreadByThread(
  messages: TeamMessageRecord[],
  readMap: Record<string, number>,
  myUid: string
): Record<string, number> {
  const counts: Record<string, number> = {};
  const cleanMyUid = myUid.trim();
  if (!cleanMyUid) return counts;
  for (const msg of messages) {
    if (msg.senderUid === cleanMyUid) continue;
    let key: string | null = null;
    if (msg.channel === 'DIRECT') {
      if (msg.recipientUid === cleanMyUid) {
        key = `DM:${msg.senderUid}`;
      }
    } else if (isGroupChannel(msg.channel)) {
      key = msg.channel;
    }
    if (!key) continue;
    const lastRead = readMap[key] || 0;
    const msgTime = msg.createdAtMillis && msg.createdAtMillis > 0 ? msg.createdAtMillis : 0;
    const isUnread = msgTime > 0 ? msgTime > lastRead : lastRead === 0;
    if (isUnread) {
      counts[key] = (counts[key] || 0) + 1;
    }
  }
  return counts;
}

export function latestMessageMillisForThread(
  messages: TeamMessageRecord[],
  threadKey: string,
  myUid: string
): number {
  let latest = 0;
  const cleanMyUid = myUid.trim();
  const dmPeer = threadKey.startsWith('DM:') ? threadKey.slice(3) : null;
  for (const msg of messages) {
    const matches = dmPeer
      ? msg.channel === 'DIRECT' &&
        ((msg.senderUid === cleanMyUid && msg.recipientUid === dmPeer) ||
          (msg.senderUid === dmPeer && msg.recipientUid === cleanMyUid))
      : msg.channel === threadKey;
    if (matches && msg.createdAtMillis && msg.createdAtMillis > latest) {
      latest = msg.createdAtMillis;
    }
  }
  return latest;
}
