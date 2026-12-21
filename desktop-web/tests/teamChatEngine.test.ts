import assert from 'node:assert/strict';
import test from 'node:test';
import {
  computeUnreadByThread,
  filterTeamMessages,
  formatChatTimestamp,
  listOtherStaffDmThreads,
  normalizeOutgoingMessage,
} from '../src/lib/teamChatEngine';
import type { TeamMessageRecord } from '../src/types/erp';

function makeMsg(overrides: Partial<TeamMessageRecord> & { id: string }): TeamMessageRecord {
  return {
    id: overrides.id,
    senderUid: overrides.senderUid ?? 'u1',
    senderName: overrides.senderName ?? 'User 1',
    senderEmail: overrides.senderEmail ?? 'u1@gvpl.in',
    senderRole: overrides.senderRole ?? 'staff',
    recipientUid: overrides.recipientUid ?? 'ALL',
    recipientName: overrides.recipientName ?? 'All Staff',
    channel: overrides.channel ?? 'GENERAL',
    messageText: overrides.messageText ?? 'Test',
    sentTimeText: overrides.sentTimeText ?? '10-05 09:00',
    priority: overrides.priority ?? 'NORMAL',
    createdAtMillis: overrides.createdAtMillis,
  };
}

test('normalizeOutgoingMessage forces ALL for group channels and trims text', () => {
  const res = normalizeOutgoingMessage({
    channel: 'PRODUCTION',
    recipientUid: '',
    recipientName: '',
    messageText: '  Check PRC-101  ',
    priority: 'URGENT',
    senderUid: 'u1',
  });
  assert.equal(res.ok, true);
  if (res.ok) {
    assert.equal(res.value.recipientUid, 'ALL');
    assert.equal(res.value.recipientName, 'All Staff');
    assert.equal(res.value.messageText, 'Check PRC-101');
    assert.equal(res.value.priority, 'URGENT');
  }
});

test('normalizeOutgoingMessage blocks DIRECT to ALL, blank, or self', () => {
  assert.equal(
    normalizeOutgoingMessage({ channel: 'DIRECT', recipientUid: 'ALL', messageText: 'Hi', senderUid: 'u1' }).ok,
    false
  );
  assert.equal(
    normalizeOutgoingMessage({ channel: 'DIRECT', recipientUid: ' ', messageText: 'Hi', senderUid: 'u1' }).ok,
    false
  );
  assert.equal(
    normalizeOutgoingMessage({ channel: 'DIRECT', recipientUid: 'u1', messageText: 'Hi', senderUid: 'u1' }).ok,
    false
  );
});

test('filterTeamMessages enforces DM privacy, search, urgent filter, and pending timestamp sort', () => {
  const msgs: TeamMessageRecord[] = [
    makeMsg({ id: 'm_pending', channel: 'GENERAL', messageText: 'Pending hydro alert', priority: 'URGENT', createdAtMillis: 0 }),
    makeMsg({ id: 'm_early', channel: 'GENERAL', messageText: 'Hydro started', priority: 'URGENT', createdAtMillis: 1000 }),
    makeMsg({ id: 'm_norm', channel: 'GENERAL', messageText: 'Hydro normal', priority: 'NORMAL', createdAtMillis: 1500 }),
    makeMsg({ id: 'm_dm_priv', channel: 'DIRECT', senderUid: 'u1', recipientUid: 'u2', messageText: 'Private DM' }),
  ];

  const generalFiltered = filterTeamMessages({
    messages: msgs,
    channel: 'GENERAL',
    myUid: 'u3',
    isAdmin: false,
    searchQuery: 'hydro',
    urgentOnly: true,
  });
  assert.deepEqual(
    generalFiltered.map((m) => m.id),
    ['m_early', 'm_pending']
  );

  const nonAdminDmView = filterTeamMessages({
    messages: msgs,
    channel: 'DIRECT',
    dmTargetUid: 'u2',
    myUid: 'u3',
    isAdmin: false,
  });
  assert.equal(nonAdminDmView.length, 0);

  const adminOversight = listOtherStaffDmThreads(msgs, 'admin1', true);
  assert.equal(adminOversight.length, 1);
  assert.equal(adminOversight[0].messageCount, 1);
  assert.equal(listOtherStaffDmThreads(msgs, 'admin1', false).length, 0);
});

test('computeUnreadByThread excludes self, third-party DMs, and already-read messages', () => {
  const msgs: TeamMessageRecord[] = [
    makeMsg({ id: 'm1', channel: 'GENERAL', senderUid: 'u1', createdAtMillis: 200 }),
    makeMsg({ id: 'm2', channel: 'GENERAL', senderUid: 'u2', createdAtMillis: 100 }),
    makeMsg({ id: 'm3', channel: 'GENERAL', senderUid: 'u2', createdAtMillis: 300 }),
    makeMsg({ id: 'm4', channel: 'DIRECT', senderUid: 'u2', recipientUid: 'u1', createdAtMillis: 300 }),
    makeMsg({ id: 'm5', channel: 'DIRECT', senderUid: 'u3', recipientUid: 'u4', createdAtMillis: 300 }),
    makeMsg({ id: 'm6', channel: 'PRODUCTION', senderUid: 'u2', createdAtMillis: 0 }),
    makeMsg({ id: 'm7', channel: 'QUALITY', senderUid: 'u2', createdAtMillis: 0 }),
  ];
  const unread = computeUnreadByThread(msgs, { GENERAL: 150, QUALITY: 150 }, 'u1');
  assert.equal(unread.GENERAL, 1);
  assert.equal(unread['DM:u2'], 1);
  assert.equal(unread.PRODUCTION, 1);
  assert.equal(unread.QUALITY, undefined);
});

test('formatChatTimestamp matches dd-MM HH:mm format', () => {
  const formatted = formatChatTimestamp(new Date(2026, 4, 9, 8, 5).getTime());
  assert.equal(formatted, '09-05 08:05');
});
