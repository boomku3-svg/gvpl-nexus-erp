import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Bot,
  Boxes,
  CheckCircle2,
  Factory,
  MessageSquare,
  PackageCheck,
  RefreshCw,
  Send,
  ShieldCheck,
  Trash2,
  Truck,
  Users,
  Wrench,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { KpiCard, StatusBadge } from '../components/UiPrimitives';
import { MdAnalyticsCharts } from '../components/MdAnalyticsCharts';
import type { TeamMessageRecord } from '../types/erp';

export const DashboardView: React.FC = () => {
  const {
    companyInfo,
    financialYear,
    parties,
    items,
    prcOrders,
    qcRecords,
    dispatchRecords,
    purchaseDocs,
    members,
    auditLogs,
    smartAlerts,
    setDestination,
    setAutoFixOpen,
  } = useErp();

  const activePrcs = prcOrders.filter((p) => p.status === 'IN_PROGRESS' || p.status === 'PLANNING').length;
  const qcPassRate = useMemo(() => {
    if (qcRecords.length === 0) return '100%';
    const passed = qcRecords.filter((q) => q.result === 'PASS').length;
    return `${Math.round((passed / qcRecords.length) * 100)}%`;
  }, [qcRecords]);
  const onlineUsers = members.filter((m) => m.active && m.online);
  const lowStockCount = items.filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty).length;
  const openPos = purchaseDocs.filter((p) => p.docType === 'PO' && p.status !== 'COMPLETED').length;
  const pendingDispatches = dispatchRecords.filter((d) => d.status !== 'DISPATCHED').length;

  return (
    <div className="space-y-5">
      {/* Plant Banner */}
      <div className="rounded-xl border border-[var(--gvpl-border)] bg-gradient-to-r from-[#0052CC] to-[#003A94] text-white p-5 flex flex-wrap items-center justify-between gap-4 shadow-sm">
        <div className="space-y-1">
          <div className="text-[11px] font-semibold uppercase tracking-widest text-blue-200">
            Live Cloud Workspace • FY {financialYear} • Synced with Android
          </div>
          <h2 className="text-xl font-bold tracking-tight">
            {companyInfo?.companyName || 'Ghanshyam Valves Private Limited'}
          </h2>
          <p className="text-xs text-blue-100">
            GSTIN: <span className="font-mono font-semibold">{companyInfo?.gstin || '24AAKCG2599R1ZP'}</span> •{' '}
            {companyInfo?.city || 'Padavala - Rajkot'}, {companyInfo?.state || 'Gujarat'}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => setDestination('AI_ASSISTANT')}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            <Bot className="w-3.5 h-3.5" />
            AI Agent
          </button>
          <button
            type="button"
            onClick={() => setAutoFixOpen(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            <Wrench className="w-3.5 h-3.5" />
            Auto-Fix Scan
          </button>
          <button
            type="button"
            onClick={() => setDestination('ACCOUNT_MASTER')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            Account Master ({parties.length})
          </button>
          <button
            type="button"
            onClick={() => setDestination('MAINTENANCE')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            Maintenance Suite
          </button>
          <button
            type="button"
            onClick={() => setDestination('SALES')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            Sales Suite
          </button>
          <button
            type="button"
            onClick={() => setDestination('NPD')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            NPD Desk
          </button>
          <button
            type="button"
            onClick={() => setDestination('REPORTS')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            Reports (26)
          </button>
          <button
            type="button"
            onClick={() => setDestination('PRODUCTION')}
            className="px-3.5 py-2 rounded-md bg-white text-[#0052CC] text-xs font-bold hover:bg-blue-50"
          >
            Production PRCs ({prcOrders.length})
          </button>
        </div>
      </div>

      {/* Primary KPI Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
        <KpiCard
          title="Active Production PRCs"
          value={activePrcs}
          subtitle={`${prcOrders.length} total route cards`}
          icon={<Factory className="w-4 h-4" />}
          onClick={() => setDestination('PRODUCTION')}
        />
        <KpiCard
          title="Quality & NDT Pass Rate"
          value={qcPassRate}
          subtitle={`${qcRecords.length} API 598 / NDT reports`}
          icon={<ShieldCheck className="w-4 h-4" />}
          onClick={() => setDestination('QUALITY_NDT')}
        />
        <KpiCard
          title="Inventory Items"
          value={items.length}
          subtitle={lowStockCount > 0 ? `${lowStockCount} below min stock` : 'All stock healthy'}
          icon={<Boxes className="w-4 h-4" />}
          onClick={() => setDestination('ITEM_MASTER')}
        />
        <KpiCard
          title="Pending Dispatches"
          value={pendingDispatches}
          subtitle={`${dispatchRecords.length} total packing lists`}
          icon={<Truck className="w-4 h-4" />}
          onClick={() => setDestination('PACKING_DISPATCH')}
        />
      </div>

      {/* Executive MD Visual Analytics Charts */}
      <MdAnalyticsCharts />

      {/* Second Row */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        {/* Smart Alerts Preview */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Bell className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Smart Alerts ({smartAlerts.length})
            </h3>
            <button
              type="button"
              onClick={() => setDestination('ALERTS_CENTER')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              View All
            </button>
          </div>
          {smartAlerts.length === 0 ? (
            <div className="py-6 text-center text-xs text-[var(--gvpl-text-meta)] flex flex-col items-center gap-1.5">
              <CheckCircle2 className="w-5 h-5 text-emerald-500" />
              No active operational alerts.
            </div>
          ) : (
            <div className="space-y-2">
              {smartAlerts.slice(0, 4).map((a) => (
                <button
                  key={a.id}
                  type="button"
                  onClick={() => setDestination(a.targetDestination)}
                  className="w-full text-left p-2.5 rounded-md border border-[var(--gvpl-border)] hover:border-[var(--gvpl-accent)] flex items-start justify-between gap-2"
                >
                  <div className="min-w-0">
                    <div className="text-xs font-semibold text-[var(--gvpl-text)] truncate">{a.title}</div>
                    <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">{a.message}</div>
                  </div>
                  <StatusBadge label={a.severity} />
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Online Staff & Summary */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <Users className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Online Team ({onlineUsers.length})
            </h3>
            <button
              type="button"
              onClick={() => setDestination('TEAM_CHAT')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              Open Chat
            </button>
          </div>
          <div className="space-y-2">
            {members
              .filter((m) => m.active)
              .slice(0, 5)
              .map((m) => (
                <div
                  key={m.id}
                  className="flex items-center justify-between p-2 rounded-md bg-[var(--gvpl-bg)] border border-[var(--gvpl-border)] text-xs"
                >
                  <div className="flex items-center gap-2 min-w-0">
                    <span className={`w-2 h-2 rounded-full ${m.online ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                    <div className="min-w-0">
                      <div className="font-semibold text-[var(--gvpl-text)] truncate">{m.displayName}</div>
                      <div className="text-[11px] text-[var(--gvpl-text-meta)] truncate">{m.email}</div>
                    </div>
                  </div>
                  <StatusBadge label={m.role} />
                </div>
              ))}
          </div>
          <div className="pt-2 border-t border-[var(--gvpl-border)] flex justify-between text-xs text-[var(--gvpl-text-sec)]">
            <span>Open Purchase Orders</span>
            <span className="font-bold font-mono text-[var(--gvpl-text)]">{openPos}</span>
          </div>
        </div>

        {/* Recent Cloud Activity */}
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
              <PackageCheck className="w-4 h-4 text-[var(--gvpl-accent)]" />
              Live Audit Trail
            </h3>
            <button
              type="button"
              onClick={() => setDestination('OPERATIONS_LOG')}
              className="text-xs font-medium text-[var(--gvpl-accent)] hover:underline"
            >
              Logs
            </button>
          </div>
          <div className="space-y-2">
            {auditLogs.slice(-5).reverse().map((log) => (
              <div key={log.id} className="p-2 rounded-md border border-[var(--gvpl-border)] text-xs space-y-0.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-[var(--gvpl-text)] truncate">{log.module} — {log.docRef}</span>
                  <StatusBadge label={log.action} />
                </div>
                <div className="text-[11px] text-[var(--gvpl-text-sec)] truncate">{log.summary}</div>
                <div className="text-[10px] text-[var(--gvpl-text-meta)] font-mono">
                  {log.actorName} • {log.logTime}
                </div>
              </div>
            ))}
            {auditLogs.length === 0 && (
              <div className="py-6 text-center text-xs text-[var(--gvpl-text-meta)]">
                Actions taken on Android or Desktop appear here live.
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

const CHANNEL_META: Array<{ id: Exclude<TeamMessageRecord['channel'], 'DIRECT'>; label: string; desc: string }> = [
  { id: 'GENERAL', label: '# All Staff', desc: 'Plant-wide broadcast & announcements' },
  { id: 'PRODUCTION', label: '# Production', desc: 'Shop floor PRCs, CNC & stage handoffs' },
  { id: 'QUALITY', label: '# Quality & NDT', desc: 'API 598 hydro testing, NDT & hold clearances' },
  { id: 'DISPATCH', label: '# Dispatch', desc: 'Packing lists, transporters & LR tracking' },
];

export const TeamChatView: React.FC = () => {
  const {
    teamMessages,
    members,
    user,
    isAdmin,
    sendTeamMessage,
    deleteTeamMessage,
    unreadByThread,
    markChatThreadRead,
    syncErrors,
    resyncAll,
    notify,
  } = useErp();
  const [channel, setChannel] = useState<TeamMessageRecord['channel']>('GENERAL');
  const [dmTarget, setDmTarget] = useState<{ uid: string; name: string } | null>(null);
  const [text, setText] = useState('');
  const [urgent, setUrgent] = useState(false);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<string | null>(null);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  const activeThreadKey = channel === 'DIRECT' && dmTarget ? `DM:${dmTarget.uid}` : channel;

  const visibleMessages = useMemo(() => {
    return teamMessages
      .filter((m) => {
        if (channel === 'DIRECT' && dmTarget) {
          return (
            m.channel === 'DIRECT' &&
            ((m.senderUid === user?.uid && m.recipientUid === dmTarget.uid) ||
              (m.senderUid === dmTarget.uid && m.recipientUid === user?.uid))
          );
        }
        return m.channel === channel;
      })
      .sort((a, b) => {
        const ta = a.createdAtMillis ?? 0;
        const tb = b.createdAtMillis ?? 0;
        if (ta !== tb) return ta - tb;
        return (a.sentTimeText || '').localeCompare(b.sentTimeText || '');
      });
  }, [teamMessages, channel, dmTarget, user]);

  // Mark active thread as read & auto-scroll to newest message
  useEffect(() => {
    markChatThreadRead(activeThreadKey);
  }, [activeThreadKey, visibleMessages.length]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [activeThreadKey, visibleMessages.length]);

  const activeMembers = useMemo(
    () =>
      members
        .filter((m) => m.active && m.uid !== user?.uid)
        .sort((a, b) => Number(Boolean(b.online)) - Number(Boolean(a.online))),
    [members, user]
  );

  const onlineCount = members.filter((m) => m.active && m.online).length;
  const activeChannelInfo = CHANNEL_META.find((c) => c.id === channel);
  const chatSyncError = syncErrors.team_messages;

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!text.trim() || sending) return;
    if (channel === 'DIRECT' && !dmTarget) {
      const msg = 'Select a staff member before sending a direct message.';
      setSendError(msg);
      notify(msg, 'error');
      return;
    }
    setSendError(null);
    setSending(true);
    try {
      const res = await sendTeamMessage(
        channel,
        text,
        channel === 'DIRECT' && dmTarget ? dmTarget.uid : 'ALL',
        channel === 'DIRECT' && dmTarget ? dmTarget.name : 'All Staff',
        urgent ? 'URGENT' : 'NORMAL'
      );
      if (res.ok) {
        setText('');
        setUrgent(false);
        markChatThreadRead(activeThreadKey);
      } else {
        setSendError(res.error || 'Could not send message. Please check your connection and try again.');
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-4 gap-4 h-[calc(100vh-140px)] min-h-[520px]">
      {/* Channels & Online Users */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 flex flex-col gap-3 overflow-y-auto">
        <div>
          <div className="flex items-center justify-between px-2 mb-1.5">
            <span className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)]">
              Plant Channels
            </span>
            <span className="px-1.5 py-0.5 text-[10px] font-bold rounded bg-emerald-500/15 text-emerald-600 dark:text-emerald-300">
              {onlineCount} ONLINE
            </span>
          </div>
          {CHANNEL_META.map((ch) => {
            const unread = unreadByThread[ch.id] || 0;
            const isActive = channel === ch.id && !dmTarget;
            return (
              <button
                key={ch.id}
                type="button"
                onClick={() => {
                  setChannel(ch.id);
                  setDmTarget(null);
                  setSendError(null);
                  markChatThreadRead(ch.id);
                }}
                className={`w-full text-left px-2.5 py-2 rounded-md text-xs font-semibold flex items-center justify-between gap-2 ${
                  isActive
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <MessageSquare className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">{ch.label}</span>
                </span>
                {unread > 0 && !isActive && (
                  <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-emerald-600 text-white shrink-0">
                    {unread > 99 ? '99+' : unread}
                  </span>
                )}
              </button>
            );
          })}
        </div>
        <div className="pt-2 border-t border-[var(--gvpl-border)]">
          <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)] px-2 mb-1.5">
            Direct Messages ({activeMembers.length} Staff)
          </div>
          {activeMembers.map((m) => {
            const dmKey = `DM:${m.uid}`;
            const unread = unreadByThread[dmKey] || 0;
            const isActive = channel === 'DIRECT' && dmTarget?.uid === m.uid;
            return (
              <button
                key={m.id}
                type="button"
                onClick={() => {
                  setChannel('DIRECT');
                  setDmTarget({ uid: m.uid, name: m.displayName });
                  setSendError(null);
                  markChatThreadRead(dmKey);
                }}
                className={`w-full text-left px-2.5 py-2 rounded-md text-xs flex items-center justify-between gap-2 ${
                  isActive
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <span className={`w-2 h-2 rounded-full shrink-0 ${m.online ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                  <span className="truncate font-medium">{m.displayName}</span>
                </span>
                <span className="flex items-center gap-1.5 shrink-0">
                  {unread > 0 && !isActive && (
                    <span className="px-1.5 py-0.5 text-[10px] font-bold rounded-full bg-emerald-600 text-white">
                      {unread > 99 ? '99+' : unread}
                    </span>
                  )}
                  <span className="text-[10px] opacity-75 uppercase">{m.role}</span>
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Chat Pane */}
      <div className="lg:col-span-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col overflow-hidden">
        <div className="px-4 py-3 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] flex items-center justify-between gap-2">
          <div className="min-w-0">
            <h3 className="text-sm font-bold text-[var(--gvpl-text)] truncate">
              {channel === 'DIRECT' && dmTarget
                ? `Direct Chat — ${dmTarget.name}`
                : activeChannelInfo?.label || `# ${channel}`}
            </h3>
            <p className="text-[11px] text-[var(--gvpl-text-sec)] truncate">
              {channel === 'DIRECT' && dmTarget
                ? '1-to-1 encrypted sync with GVPL Nexus ERP Android & Desktop'
                : activeChannelInfo?.desc || 'Real-time sync with GVPL Nexus ERP Android chat'}
            </p>
          </div>
          <span className="text-[11px] font-mono text-[var(--gvpl-text-meta)] shrink-0">
            {visibleMessages.length} msg{visibleMessages.length === 1 ? '' : 's'}
          </span>
        </div>
        {chatSyncError && (
          <div className="px-4 py-2 bg-rose-50 dark:bg-rose-950/60 border-b border-rose-300 dark:border-rose-800 flex items-center justify-between gap-2 text-xs text-rose-700 dark:text-rose-300">
            <span className="truncate">Chat sync error: {chatSyncError}</span>
            <button
              type="button"
              onClick={() => void resyncAll()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-rose-600 text-white text-[11px] font-semibold shrink-0"
            >
              <RefreshCw className="w-3 h-3" /> Re-Sync
            </button>
          </div>
        )}
        <div className="flex-1 overflow-y-auto p-4 space-y-2.5">
          {visibleMessages.length === 0 ? (
            <div className="py-12 text-center text-xs text-[var(--gvpl-text-meta)]">
              No messages in this channel yet. Start a conversation with your GVPL team.
            </div>
          ) : (
            visibleMessages.map((msg) => {
              const mine = msg.senderUid === user?.uid;
              const canDelete = mine || isAdmin;
              return (
                <div key={msg.id} className={`flex ${mine ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[78%] rounded-lg px-3.5 py-2.5 border text-xs space-y-1 ${
                      mine
                        ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                        : msg.priority === 'URGENT'
                        ? 'bg-rose-500/10 text-[var(--gvpl-text)] border-rose-500/50'
                        : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-3 text-[10px] opacity-85">
                      <span className="font-bold">
                        {mine ? 'You' : msg.senderName}
                        {msg.senderRole ? ` • ${msg.senderRole.toUpperCase()}` : ''}
                      </span>
                      <div className="flex items-center gap-2">
                        <span className="font-mono">{msg.sentTimeText}</span>
                        {canDelete && (
                          <button
                            type="button"
                            title="Delete message"
                            onClick={() => void deleteTeamMessage(msg.id)}
                            className="opacity-75 hover:opacity-100"
                          >
                            <Trash2 className="w-3 h-3" />
                          </button>
                        )}
                      </div>
                    </div>
                    {msg.priority === 'URGENT' && (
                      <span className="inline-block px-1.5 py-0.5 text-[10px] font-bold rounded bg-rose-600 text-white">
                        URGENT
                      </span>
                    )}
                    <p className="whitespace-pre-wrap leading-relaxed">{msg.messageText}</p>
                  </div>
                </div>
              );
            })
          )}
          <div ref={messagesEndRef} />
        </div>
        {sendError && (
          <div
            role="alert"
            className="px-4 py-2 bg-rose-50 dark:bg-rose-950/60 border-t border-rose-300 dark:border-rose-800 flex items-center justify-between gap-2 text-xs text-rose-700 dark:text-rose-200"
          >
            <span className="break-words">{sendError}</span>
            <button
              type="button"
              onClick={() => {
                setSendError(null);
                void resyncAll();
              }}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded bg-rose-600 text-white text-[11px] font-semibold shrink-0"
            >
              <RefreshCw className="w-3 h-3" /> Re-Sync
            </button>
          </div>
        )}
        <form onSubmit={handleSend} className="p-3 border-t border-[var(--gvpl-border)] flex items-center gap-2">
          <label className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--gvpl-text-sec)] cursor-pointer select-none px-2">
            <input type="checkbox" checked={urgent} onChange={(e) => setUrgent(e.target.checked)} />
            Urgent
          </label>
          <input
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              if (sendError) setSendError(null);
            }}
            disabled={sending}
            placeholder={
              channel === 'DIRECT' && dmTarget
                ? `Message ${dmTarget.name}...`
                : `Message ${activeChannelInfo?.label || 'GVPL team'}...`
            }
            className="flex-1 px-3 py-2 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)] disabled:opacity-60"
          />
          <button
            type="submit"
            disabled={sending || !text.trim()}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50"
          >
            <Send className="w-3.5 h-3.5" />
            {sending ? 'Sending...' : 'Send'}
          </button>
        </form>
      </div>
    </div>
  );
};

export const SmartAlertsView: React.FC = () => {
  const { smartAlerts, items, purchaseDocs, isAdmin, canWriteModule, setDestination, requestPurchaseIndentForItem, approvePurchaseOrder } = useErp();

  return (
    <div className="space-y-3">
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex items-center justify-between">
        <div>
          <h2 className="text-sm font-bold text-[var(--gvpl-text)] flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-500" />
            GVPL Smart Operational Alerts ({smartAlerts.length})
          </h2>
          <p className="text-xs text-[var(--gvpl-text-sec)]">
            Automatically detects pending access approvals, low stock, QC holds/fails, and open machine downtime.
          </p>
        </div>
      </div>

      {smartAlerts.length === 0 ? (
        <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-10 text-center space-y-2">
          <CheckCircle2 className="w-8 h-8 text-emerald-500 mx-auto" />
          <div className="text-sm font-bold text-[var(--gvpl-text)]">All Systems Nominal</div>
          <div className="text-xs text-[var(--gvpl-text-meta)]">Zero critical alerts across inventory, quality, and maintenance.</div>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {smartAlerts.map((a) => {
            const matchedLowStock =
              a.category === 'Inventory'
                ? items.find(
                    (it) =>
                      (a.badgeCode && it.itemCode.toLowerCase() === a.badgeCode.toLowerCase()) ||
                      a.title.toLowerCase().includes(it.itemName.toLowerCase())
                  ) || null
                : null;
            return (
              <div
                key={a.id}
                className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-4 flex items-start justify-between gap-3"
              >
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <StatusBadge label={a.severity} />
                    <span className="font-mono text-[11px] text-[var(--gvpl-text-meta)]">{a.badgeCode}</span>
                  </div>
                  <div className="text-sm font-bold text-[var(--gvpl-text)]">{a.title}</div>
                  <div className="text-xs text-[var(--gvpl-text-sec)]">{a.message}</div>
                </div>
                <div className="flex flex-col items-end gap-1.5 shrink-0">
                  <button
                    type="button"
                    onClick={() => setDestination(a.targetDestination)}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] text-xs font-semibold"
                  >
                    Open <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                  {matchedLowStock && canWriteModule('Purchase') && (
                    <button
                      type="button"
                      onClick={() => requestPurchaseIndentForItem(matchedLowStock, undefined, 'Low Stock Alert')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-amber-500/15 text-amber-700 dark:text-amber-300 border border-amber-500/30 text-xs font-semibold"
                    >
                      Raise Indent <ArrowRight className="w-3.5 h-3.5" />
                    </button>
                  )}
                  {isAdmin && a.id.startsWith('po_approval_') && (() => {
                    const po = purchaseDocs.find((p) => p.id === a.id.replace('po_approval_', ''));
                    if (!po) return null;
                    return (
                      <button
                        type="button"
                        onClick={() => void approvePurchaseOrder(po)}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-emerald-600 text-white text-xs font-bold"
                      >
                        MD Approve PO
                      </button>
                    );
                  })()}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
