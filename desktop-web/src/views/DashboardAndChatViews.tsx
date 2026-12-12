import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Boxes,
  CheckCircle2,
  Factory,
  MessageSquare,
  PackageCheck,
  Send,
  ShieldCheck,
  Truck,
  Users,
} from 'lucide-react';
import { useErp } from '../context/ErpContext';
import { KpiCard, StatusBadge } from '../components/UiPrimitives';
import type { TeamMessageRecord } from '../types/erp';

export const DashboardView: React.FC = () => {
  const {
    companyInfo,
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
            Live Cloud Workspace • Synced with Android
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
            onClick={() => setDestination('ACCOUNT_MASTER')}
            className="px-3.5 py-2 rounded-md bg-white/15 hover:bg-white/25 text-xs font-semibold border border-white/20"
          >
            Account Master ({parties.length})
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

export const TeamChatView: React.FC = () => {
  const { teamMessages, members, user, sendTeamMessage } = useErp();
  const [channel, setChannel] = useState<TeamMessageRecord['channel']>('GENERAL');
  const [dmTarget, setDmTarget] = useState<{ uid: string; name: string } | null>(null);
  const [text, setText] = useState('');
  const [urgent, setUrgent] = useState(false);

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
      .sort((a, b) => a.sentTimeText.localeCompare(b.sentTimeText));
  }, [teamMessages, channel, dmTarget, user]);

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!text.trim()) return;
    await sendTeamMessage(
      channel,
      text,
      channel === 'DIRECT' && dmTarget ? dmTarget.uid : 'ALL',
      channel === 'DIRECT' && dmTarget ? dmTarget.name : 'All Staff',
      urgent ? 'URGENT' : 'NORMAL'
    );
    setText('');
    setUrgent(false);
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-4 gap-4 h-[calc(100vh-140px)] min-h-[520px]">
      {/* Channels & Online Users */}
      <div className="rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] p-3 flex flex-col gap-3 overflow-y-auto">
        <div>
          <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)] px-2 mb-1.5">
            Plant Channels
          </div>
          {(['GENERAL', 'PRODUCTION', 'QUALITY', 'DISPATCH'] as const).map((ch) => (
            <button
              key={ch}
              type="button"
              onClick={() => {
                setChannel(ch);
                setDmTarget(null);
              }}
              className={`w-full text-left px-2.5 py-2 rounded-md text-xs font-semibold flex items-center gap-2 ${
                channel === ch && !dmTarget
                  ? 'bg-[var(--gvpl-accent)] text-white'
                  : 'text-[var(--gvpl-text-sec)] hover:bg-[var(--gvpl-header)]'
              }`}
            >
              <MessageSquare className="w-3.5 h-3.5" />
              # {ch.toLowerCase()}
            </button>
          ))}
        </div>
        <div className="pt-2 border-t border-[var(--gvpl-border)]">
          <div className="text-[11px] font-bold uppercase tracking-wider text-[var(--gvpl-text-meta)] px-2 mb-1.5">
            Direct Messages (Online Staff)
          </div>
          {members
            .filter((m) => m.active && m.uid !== user?.uid)
            .map((m) => (
              <button
                key={m.id}
                type="button"
                onClick={() => {
                  setChannel('DIRECT');
                  setDmTarget({ uid: m.uid, name: m.displayName });
                }}
                className={`w-full text-left px-2.5 py-2 rounded-md text-xs flex items-center justify-between gap-2 ${
                  channel === 'DIRECT' && dmTarget?.uid === m.uid
                    ? 'bg-[var(--gvpl-accent)] text-white'
                    : 'text-[var(--gvpl-text)] hover:bg-[var(--gvpl-header)]'
                }`}
              >
                <span className="flex items-center gap-2 truncate">
                  <span className={`w-2 h-2 rounded-full ${m.online ? 'bg-emerald-500' : 'bg-slate-400'}`} />
                  <span className="truncate font-medium">{m.displayName}</span>
                </span>
                <span className="text-[10px] opacity-75 uppercase">{m.role}</span>
              </button>
            ))}
        </div>
      </div>

      {/* Chat Pane */}
      <div className="lg:col-span-3 rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-card)] flex flex-col overflow-hidden">
        <div className="px-4 py-3 bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)] flex items-center justify-between">
          <div>
            <h3 className="text-sm font-bold text-[var(--gvpl-text)]">
              {channel === 'DIRECT' && dmTarget ? `Direct Message — ${dmTarget.name}` : `# ${channel}`}
            </h3>
            <p className="text-[11px] text-[var(--gvpl-text-sec)]">Real-time sync with GVPL Nexus ERP Android chat</p>
          </div>
        </div>
        <div className="flex-1 overflow-y-auto p-4 space-y-2.5">
          {visibleMessages.length === 0 ? (
            <div className="py-12 text-center text-xs text-[var(--gvpl-text-meta)]">
              No messages in this channel yet. Start a conversation with your GVPL team.
            </div>
          ) : (
            visibleMessages.map((msg) => {
              const mine = msg.senderUid === user?.uid;
              return (
                <div key={msg.id} className={`flex ${mine ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[78%] rounded-lg px-3.5 py-2.5 border text-xs space-y-1 ${
                      mine
                        ? 'bg-[var(--gvpl-accent)] text-white border-[var(--gvpl-accent)]'
                        : 'bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] border-[var(--gvpl-border)]'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-3 text-[10px] opacity-85">
                      <span className="font-bold">{msg.senderName}</span>
                      <span className="font-mono">{msg.sentTimeText}</span>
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
        </div>
        <form onSubmit={handleSend} className="p-3 border-t border-[var(--gvpl-border)] flex items-center gap-2">
          <label className="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--gvpl-text-sec)] cursor-pointer select-none px-2">
            <input type="checkbox" checked={urgent} onChange={(e) => setUrgent(e.target.checked)} />
            Urgent
          </label>
          <input
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Write a message to GVPL team..."
            className="flex-1 px-3 py-2 text-xs rounded-md border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)] text-[var(--gvpl-text)] focus:outline-none focus:border-[var(--gvpl-accent)]"
          />
          <button
            type="submit"
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-md bg-[var(--gvpl-accent)] text-white text-xs font-semibold hover:opacity-95"
          >
            <Send className="w-3.5 h-3.5" />
            Send
          </button>
        </form>
      </div>
    </div>
  );
};

export const SmartAlertsView: React.FC = () => {
  const { smartAlerts, setDestination } = useErp();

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
          {smartAlerts.map((a) => (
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
              <button
                type="button"
                onClick={() => setDestination(a.targetDestination)}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-md bg-[var(--gvpl-accent-soft)] text-[var(--gvpl-accent)] text-xs font-semibold shrink-0"
              >
                Open <ArrowRight className="w-3.5 h-3.5" />
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
