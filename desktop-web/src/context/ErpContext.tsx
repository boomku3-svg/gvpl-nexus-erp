import React, { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { onAuthStateChanged, type User } from 'firebase/auth';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  type Firestore,
  type Unsubscribe,
} from 'firebase/firestore';
import {
  ERP_CONSTANTS,
  type AccentPalette,
  type AuditLogRecord,
  type CompanyInfo,
  type ConfigMasterRecord,
  type DispatchRecord,
  type EmployeeRecord,
  type ErpDestination,
  type ErpSmartAlert,
  type ItemRecord,
  type MachineDowntimeRecord,
  type OutsourceChallanRecord,
  type PartyRecord,
  type PrcRecord,
  type ProcessLogRecord,
  type PurchaseDocRecord,
  type QcRecord,
  type ShiftAttendanceRecord,
  type StoreTxnRecord,
  type TeamMessageRecord,
  type ThemeMode,
  type WorkspaceMember,
  type WorkspaceMeta,
} from '../types/erp';
import {
  initFirebaseHandles,
  resolveActiveFirebaseConfig,
  saveStoredFirebaseConfig,
  signInWithGooglePopup,
  signOutFirebase,
  type FirebaseHandles,
  type FirebaseWebConfig,
} from '../lib/firebase';
import { authenticConfigDefaults, authenticGvplParties, DEFAULT_COMPANY_INFO } from '../data/gvplCatalogs';
import { nowDisplayTime, slugId } from '../lib/csv';

export type AccessStatus = 'CONFIG_REQUIRED' | 'SIGNED_OUT' | 'LOADING' | 'PENDING_APPROVAL' | 'ACTIVE';

interface ToastMessage {
  id: number;
  text: string;
  tone: 'info' | 'success' | 'error';
}

interface ErpContextValue {
  // Config & Auth
  firebaseConfig: FirebaseWebConfig | null;
  configureFirebase: (cfg: FirebaseWebConfig) => Promise<void>;
  accessStatus: AccessStatus;
  user: User | null;
  currentMember: WorkspaceMember | null;
  isAdmin: boolean;
  canWrite: boolean;
  authError: string | null;
  signIn: () => Promise<void>;
  signOutUser: () => Promise<void>;
  refreshAccess: () => Promise<void>;

  // Navigation & Theme
  destination: ErpDestination;
  setDestination: (d: ErpDestination) => void;
  financialYear: string;
  setFinancialYear: (fy: string) => void;
  themeMode: ThemeMode;
  setThemeMode: (m: ThemeMode) => void;
  accentPalette: AccentPalette;
  setAccentPalette: (p: AccentPalette) => void;
  toasts: ToastMessage[];
  notify: (text: string, tone?: 'info' | 'success' | 'error') => void;

  // Live ERP Data
  workspace: WorkspaceMeta | null;
  members: WorkspaceMember[];
  companyInfo: CompanyInfo | null;
  configMasters: ConfigMasterRecord[];
  employees: EmployeeRecord[];
  parties: PartyRecord[];
  items: ItemRecord[];
  purchaseDocs: PurchaseDocRecord[];
  storeTxns: StoreTxnRecord[];
  prcOrders: PrcRecord[];
  processLogs: ProcessLogRecord[];
  outsourceChallans: OutsourceChallanRecord[];
  qcRecords: QcRecord[];
  dispatchRecords: DispatchRecord[];
  shiftAttendance: ShiftAttendanceRecord[];
  machineDowntime: MachineDowntimeRecord[];
  auditLogs: AuditLogRecord[];
  teamMessages: TeamMessageRecord[];
  smartAlerts: ErpSmartAlert[];

  // Mutations
  saveCompanyInfo: (info: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'>) => Promise<void>;
  saveRecord: <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRef: string
  ) => Promise<void>;
  deleteRecord: (collectionName: string, id: string, moduleLabel: string, docRef: string) => Promise<void>;
  approveOrUpdateMember: (member: WorkspaceMember, role: WorkspaceMember['role'], active: boolean, permissions?: Record<string, string>) => Promise<void>;
  sendTeamMessage: (channel: TeamMessageRecord['channel'], text: string, recipientUid?: string, recipientName?: string, priority?: 'NORMAL' | 'URGENT') => Promise<void>;
  seedConfigDefaults: () => Promise<number>;
  seedAccountDefaults: () => Promise<number>;
}

const ErpContext = createContext<ErpContextValue | null>(null);

const PREFS_KEY = 'gvpl_desktop_prefs_v1';

function loadPrefs(): { themeMode: ThemeMode; accentPalette: AccentPalette; financialYear: string } {
  try {
    const raw = localStorage.getItem(PREFS_KEY);
    if (raw) {
      const p = JSON.parse(raw);
      return {
        themeMode: p.themeMode || 'LIGHT',
        accentPalette: p.accentPalette || 'ROYAL_BLUE',
        financialYear: p.financialYear || '26-27',
      };
    }
  } catch {
    // ignore
  }
  return { themeMode: 'LIGHT', accentPalette: 'ROYAL_BLUE', financialYear: '26-27' };
}

export const ErpProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const initialPrefs = useMemo(loadPrefs, []);
  const [firebaseConfig, setFirebaseConfig] = useState<FirebaseWebConfig | null>(() => resolveActiveFirebaseConfig());
  const [handles, setHandles] = useState<FirebaseHandles | null>(null);
  const [user, setUser] = useState<User | null>(null);
  const [accessStatus, setAccessStatus] = useState<AccessStatus>(() =>
    resolveActiveFirebaseConfig() ? 'LOADING' : 'CONFIG_REQUIRED'
  );
  const [authError, setAuthError] = useState<string | null>(null);

  const [destination, setDestination] = useState<ErpDestination>('DASHBOARD');
  const [financialYear, setFinancialYear] = useState<string>(initialPrefs.financialYear);
  const [themeMode, setThemeMode] = useState<ThemeMode>(initialPrefs.themeMode);
  const [accentPalette, setAccentPalette] = useState<AccentPalette>(initialPrefs.accentPalette);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const [workspace, setWorkspace] = useState<WorkspaceMeta | null>(null);
  const [members, setMembers] = useState<WorkspaceMember[]>([]);
  const [companyInfo, setCompanyInfo] = useState<CompanyInfo | null>(null);
  const [configMasters, setConfigMasters] = useState<ConfigMasterRecord[]>([]);
  const [employees, setEmployees] = useState<EmployeeRecord[]>([]);
  const [parties, setParties] = useState<PartyRecord[]>([]);
  const [items, setItems] = useState<ItemRecord[]>([]);
  const [purchaseDocs, setPurchaseDocs] = useState<PurchaseDocRecord[]>([]);
  const [storeTxns, setStoreTxns] = useState<StoreTxnRecord[]>([]);
  const [prcOrders, setPrcOrders] = useState<PrcRecord[]>([]);
  const [processLogs, setProcessLogs] = useState<ProcessLogRecord[]>([]);
  const [outsourceChallans, setOutsourceChallans] = useState<OutsourceChallanRecord[]>([]);
  const [qcRecords, setQcRecords] = useState<QcRecord[]>([]);
  const [dispatchRecords, setDispatchRecords] = useState<DispatchRecord[]>([]);
  const [shiftAttendance, setShiftAttendance] = useState<ShiftAttendanceRecord[]>([]);
  const [machineDowntime, setMachineDowntime] = useState<MachineDowntimeRecord[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogRecord[]>([]);
  const [teamMessages, setTeamMessages] = useState<TeamMessageRecord[]>([]);

  const unsubsRef = useRef<Unsubscribe[]>([]);

  const notify = (text: string, tone: 'info' | 'success' | 'error' = 'info') => {
    const id = Date.now() + Math.floor(Math.random() * 1000);
    setToasts((prev) => [...prev.slice(-3), { id, text, tone }]);
    setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 3600);
  };

  // Persist & apply theme/palette to root HTML element
  useEffect(() => {
    localStorage.setItem(PREFS_KEY, JSON.stringify({ themeMode, accentPalette, financialYear }));
    const root = document.documentElement;
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    const isDark = themeMode === 'DARK' || (themeMode === 'SYSTEM' && prefersDark);
    root.classList.toggle('dark', isDark);
    root.setAttribute('data-palette', accentPalette);
  }, [themeMode, accentPalette, financialYear]);

  // Initialize Firebase whenever config changes
  useEffect(() => {
    if (!firebaseConfig) {
      setHandles(null);
      setAccessStatus('CONFIG_REQUIRED');
      return;
    }
    let cancelled = false;
    setAccessStatus('LOADING');
    initFirebaseHandles(firebaseConfig)
      .then((h) => {
        if (!cancelled) setHandles(h);
      })
      .catch((err) => {
        if (!cancelled) {
          setAuthError(err instanceof Error ? err.message : 'Firebase initialization failed.');
          setAccessStatus('CONFIG_REQUIRED');
        }
      });
    return () => {
      cancelled = true;
    };
  }, [firebaseConfig]);

  const clearListeners = () => {
    unsubsRef.current.forEach((u) => {
      try {
        u();
      } catch {
        // ignore
      }
    });
    unsubsRef.current = [];
  };

  const wsDoc = (db: Firestore) => doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  const wsCol = (db: Firestore, name: string) => collection(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, name);

  const isBootstrappedAdminUser = (u: User | null) =>
    Boolean(u && u.emailVerified && u.email?.toLowerCase() === ERP_CONSTANTS.BOOTSTRAPPED_ADMIN_EMAIL);

  const bootstrapAndSubscribe = async (h: FirebaseHandles, u: User) => {
    clearListeners();
    setAuthError(null);
    const db = h.db;
    const isBootAdmin = isBootstrappedAdminUser(u);

    try {
      // Ensure workspace meta exists for admin
      if (isBootAdmin) {
        const wSnap = await getDoc(wsDoc(db));
        if (!wSnap.exists()) {
          await setDoc(wsDoc(db), {
            name: 'Ghanshyam Valves Private Limited',
            companyCode: 'GVPL',
            financialYear: '26-27',
            ownerUid: u.uid,
            memberUids: [u.uid],
            seeded: false,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
      }

      // Check or create member document
      const myMemberRef = doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'members', u.uid);
      const mySnap = await getDoc(myMemberRef);
      let activeMember = false;

      if (!mySnap.exists()) {
        if (isBootAdmin) {
          const allPerms: Record<string, string> = {};
          ERP_CONSTANTS.PERMISSION_MODULES.forEach((m) => {
            allPerms[m] = 'R,W,M,D,A';
          });
          await setDoc(myMemberRef, {
            uid: u.uid,
            empCode: 'GVPL-ADMIN',
            displayName: u.displayName || 'GVPL Admin',
            email: u.email || ERP_CONSTANTS.BOOTSTRAPPED_ADMIN_EMAIL,
            role: 'admin',
            department: 'Administration',
            designation: 'ERP Administrator',
            active: true,
            online: true,
            lastSeenText: nowDisplayTime(),
            permissions: allPerms,
            memberUids: [u.uid],
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          activeMember = true;
        } else {
          // Strict self-registration as pending (matches firestore.rules)
          await setDoc(myMemberRef, {
            uid: u.uid,
            empCode: '',
            displayName: u.displayName || u.email?.split('@')[0] || 'GVPL User',
            email: u.email || 'user@gvpl.in',
            role: 'pending',
            department: 'Pending Approval',
            designation: 'Requested Access',
            active: false,
            online: true,
            lastSeenText: nowDisplayTime(),
            permissions: {},
            memberUids: [u.uid],
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          setAccessStatus('PENDING_APPROVAL');
          return;
        }
      } else {
        const mData = mySnap.data() as WorkspaceMember;
        activeMember = isBootAdmin || (mData.active === true && mData.role !== 'pending');
        if (!activeMember) {
          setAccessStatus('PENDING_APPROVAL');
          return;
        }
        // Update online presence
        try {
          await updateDoc(myMemberRef, {
            online: true,
            lastSeenText: nowDisplayTime(),
            updatedAt: serverTimestamp(),
          });
        } catch {
          // ignore non-critical presence update failure
        }
      }

      setAccessStatus('ACTIVE');

      // Subscribe to workspace meta
      unsubsRef.current.push(
        onSnapshot(wsDoc(db), (snap) => {
          if (snap.exists()) setWorkspace({ id: snap.id, ...(snap.data() as Omit<WorkspaceMeta, 'id'>) });
        })
      );

      // Members subscription (admin gets all incl. pending; active staff get active/all allowed by rules)
      const membersQuery = isBootAdmin
        ? wsCol(db, 'members')
        : query(wsCol(db, 'members'), where('memberUids', 'array-contains', u.uid));
      unsubsRef.current.push(
        onSnapshot(membersQuery, (snap) => {
          const list = snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<WorkspaceMember, 'id'>) }));
          setMembers(list);
        })
      );

      // Helper for workspace subcollections
      const bindCollection = <T extends { id: string }>(
        colName: string,
        setter: React.Dispatch<React.SetStateAction<T[]>>
      ) => {
        const qRef = isBootAdmin
          ? wsCol(db, colName)
          : query(wsCol(db, colName), where('memberUids', 'array-contains', u.uid));
        unsubsRef.current.push(
          onSnapshot(
            qRef,
            (snap) => {
              setter(snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<T, 'id'>) }) as T));
            },
            (err) => {
              console.warn(`[GVPL Sync] ${colName}:`, err.message);
            }
          )
        );
      };

      // Company Info (primary doc)
      unsubsRef.current.push(
        onSnapshot(doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'companyInfo', 'primary'), (snap) => {
          if (snap.exists()) {
            setCompanyInfo({ id: snap.id, ...(snap.data() as Omit<CompanyInfo, 'id'>) });
          } else {
            setCompanyInfo({ id: 'primary', ...DEFAULT_COMPANY_INFO, memberUids: [u.uid], createdBy: u.uid });
          }
        })
      );

      bindCollection<ConfigMasterRecord>('configMasters', setConfigMasters);
      bindCollection<EmployeeRecord>('employees', setEmployees);
      bindCollection<PartyRecord>('parties', setParties);
      bindCollection<ItemRecord>('items', setItems);
      bindCollection<PurchaseDocRecord>('purchaseDocs', setPurchaseDocs);
      bindCollection<StoreTxnRecord>('storeTxns', setStoreTxns);
      bindCollection<PrcRecord>('prcOrders', setPrcOrders);
      bindCollection<ProcessLogRecord>('processLogs', setProcessLogs);
      bindCollection<OutsourceChallanRecord>('outsourceChallans', setOutsourceChallans);
      bindCollection<QcRecord>('qcRecords', setQcRecords);
      bindCollection<DispatchRecord>('dispatchRecords', setDispatchRecords);
      bindCollection<ShiftAttendanceRecord>('shiftAttendance', setShiftAttendance);
      bindCollection<MachineDowntimeRecord>('machineDowntime', setMachineDowntime);
      bindCollection<AuditLogRecord>('auditLogs', setAuditLogs);
      bindCollection<TeamMessageRecord>('teamMessages', setTeamMessages);
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Failed to connect to GVPL cloud workspace.');
      setAccessStatus('SIGNED_OUT');
    }
  };

  // Auth listener
  useEffect(() => {
    if (!handles) return;
    const unsub = onAuthStateChanged(handles.auth, (u) => {
      setUser(u);
      if (!u) {
        clearListeners();
        setAccessStatus('SIGNED_OUT');
      } else {
        void bootstrapAndSubscribe(handles, u);
      }
    });
    return () => {
      unsub();
      clearListeners();
    };
  }, [handles]);

  // Periodic online presence heartbeat
  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE') return;
    const timer = window.setInterval(() => {
      const ref = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'members', user.uid);
      updateDoc(ref, { online: true, lastSeenText: nowDisplayTime(), updatedAt: serverTimestamp() }).catch(() => {});
    }, 60000);
    return () => window.clearInterval(timer);
  }, [handles, user, accessStatus]);

  const currentMember = useMemo(
    () => members.find((m) => m.uid === user?.uid || m.id === user?.uid) || null,
    [members, user]
  );

  const isAdmin = useMemo(
    () => isBootstrappedAdminUser(user) || (currentMember?.active === true && currentMember?.role === 'admin'),
    [user, currentMember]
  );

  const canWrite = useMemo(() => {
    if (isAdmin) return true;
    return Boolean(currentMember?.active && ['manager', 'staff', 'operator', 'qc'].includes(currentMember.role));
  }, [isAdmin, currentMember]);

  const activeMemberUids = useMemo(() => {
    const set = new Set<string>();
    if (user?.uid) set.add(user.uid);
    if (workspace?.memberUids) workspace.memberUids.forEach((uid) => uid && set.add(uid));
    members.filter((m) => m.active && m.uid).forEach((m) => set.add(m.uid));
    return Array.from(set).slice(0, 95);
  }, [user, workspace, members]);

  const writeAudit = async (
    db: Firestore,
    u: User,
    moduleLabel: string,
    action: AuditLogRecord['action'],
    docRef: string,
    summary: string
  ) => {
    try {
      const ref = doc(wsCol(db, 'auditLogs'), slugId('aud'));
      await setDoc(ref, {
        logTime: nowDisplayTime(),
        actorEmail: u.email || 'user@gvpl.in',
        actorName: u.displayName || u.email || 'GVPL User',
        module: moduleLabel.slice(0, 60),
        action,
        docRef: docRef.slice(0, 80),
        summary: summary.slice(0, 290),
        memberUids: activeMemberUids.length ? activeMemberUids : [u.uid],
        createdBy: u.uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } catch {
      // ignore audit errors
    }
  };

  const configureFirebase = async (cfg: FirebaseWebConfig) => {
    saveStoredFirebaseConfig(cfg);
    setFirebaseConfig(cfg);
    notify('Firebase Web configuration saved.', 'success');
  };

  const signIn = async () => {
    if (!handles) return;
    setAuthError(null);
    try {
      await signInWithGooglePopup(handles.auth);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Google Sign-In failed.';
      setAuthError(msg);
      notify(msg, 'error');
    }
  };

  const signOutUser = async () => {
    if (!handles) return;
    if (user) {
      try {
        await updateDoc(doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'members', user.uid), {
          online: false,
          lastSeenText: nowDisplayTime(),
          updatedAt: serverTimestamp(),
        });
      } catch {
        // ignore
      }
    }
    clearListeners();
    await signOutFirebase(handles.auth);
    notify('Signed out of GVPL Nexus ERP.', 'info');
  };

  const refreshAccess = async () => {
    if (handles && user) {
      await bootstrapAndSubscribe(handles, user);
    }
  };

  const saveCompanyInfo = async (info: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'>) => {
    if (!handles || !user) return;
    const ref = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'companyInfo', 'primary');
    const existingSnap = await getDoc(ref);
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    if (existingSnap.exists()) {
      await updateDoc(ref, { ...info, memberUids: membersList, updatedAt: serverTimestamp() });
    } else {
      await setDoc(ref, {
        ...info,
        memberUids: membersList,
        createdBy: user.uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
    await writeAudit(handles.db, user, 'Configuration', 'UPDATE', 'Company Info', `Updated company profile for ${info.companyName}`);
    notify('Company Info saved to GVPL Cloud.', 'success');
  };

  const saveRecord = async <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRefLabel: string
  ) => {
    if (!handles || !user) return;
    const clean: Record<string, unknown> = { ...payload };
    delete clean.id;
    delete clean.createdAt;
    delete clean.updatedAt;
    delete clean.createdBy;
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];

    if (id) {
      const ref = doc(wsCol(handles.db, collectionName), id);
      await updateDoc(ref, {
        ...clean,
        memberUids: membersList,
        updatedAt: serverTimestamp(),
      });
      await writeAudit(handles.db, user, moduleLabel, 'UPDATE', docRefLabel, `Updated ${docRefLabel} from Desktop`);
      notify(`${docRefLabel} updated in cloud.`, 'success');
    } else {
      const newId = slugId(collectionName.slice(0, 4));
      const ref = doc(wsCol(handles.db, collectionName), newId);
      await setDoc(ref, {
        ...clean,
        memberUids: membersList,
        createdBy: user.uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      await writeAudit(handles.db, user, moduleLabel, 'CREATE', docRefLabel, `Created ${docRefLabel} from Desktop`);
      notify(`${docRefLabel} saved to cloud.`, 'success');
    }
  };

  const deleteRecord = async (collectionName: string, id: string, moduleLabel: string, docRefLabel: string) => {
    if (!handles || !user) return;
    await deleteDoc(doc(wsCol(handles.db, collectionName), id));
    await writeAudit(handles.db, user, moduleLabel, 'DELETE', docRefLabel, `Deleted ${docRefLabel} from Desktop`);
    notify(`${docRefLabel} deleted.`, 'info');
  };

  const approveOrUpdateMember = async (
    member: WorkspaceMember,
    role: WorkspaceMember['role'],
    active: boolean,
    permissions?: Record<string, string>
  ) => {
    if (!handles || !user || !isAdmin) return;
    const updatedUids = Array.from(new Set([...activeMemberUids, member.uid])).slice(0, 95);
    const ref = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, 'members', member.id);
    await updateDoc(ref, {
      role,
      active,
      permissions: permissions ?? member.permissions ?? {},
      memberUids: updatedUids,
      updatedAt: serverTimestamp(),
    });
    if (active) {
      try {
        await updateDoc(wsDoc(handles.db), { memberUids: updatedUids, updatedAt: serverTimestamp() });
      } catch {
        // ignore
      }
    }
    await writeAudit(
      handles.db,
      user,
      'User Master',
      'APPROVE',
      member.email,
      `Set ${member.displayName} (${member.email}) -> ${role.toUpperCase()} (${active ? 'ACTIVE' : 'INACTIVE'})`
    );
    notify(`Updated access for ${member.displayName}.`, 'success');
  };

  const sendTeamMessage = async (
    channel: TeamMessageRecord['channel'],
    text: string,
    recipientUid = 'ALL',
    recipientName = 'All Staff',
    priority: 'NORMAL' | 'URGENT' = 'NORMAL'
  ) => {
    if (!handles || !user || !text.trim()) return;
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    const ref = doc(wsCol(handles.db, 'teamMessages'), slugId('msg'));
    await setDoc(ref, {
      senderUid: user.uid,
      senderName: currentMember?.displayName || user.displayName || 'GVPL User',
      senderEmail: user.email || 'user@gvpl.in',
      senderRole: currentMember?.role || (isAdmin ? 'admin' : 'staff'),
      recipientUid,
      recipientName,
      channel,
      messageText: text.trim().slice(0, 1200),
      sentTimeText: nowDisplayTime(),
      priority,
      memberUids: membersList,
      createdBy: user.uid,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  };

  const seedConfigDefaults = async (): Promise<number> => {
    if (!handles || !user || !canWrite) return 0;
    const defaults = authenticConfigDefaults();
    const existingKeys = new Set(configMasters.map((c) => `${c.masterType}::${c.name.toLowerCase()}`));
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    let added = 0;
    for (const item of defaults) {
      const k = `${item.masterType}::${item.name.toLowerCase()}`;
      if (!existingKeys.has(k)) {
        await setDoc(doc(wsCol(handles.db, 'configMasters'), slugId('cfg')), {
          ...item,
          memberUids: membersList,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        added++;
      }
    }
    if (added > 0) {
      notify(`Loaded ${added} GVPL Configuration records to cloud.`, 'success');
    } else {
      notify('All GVPL Configuration defaults are already present.', 'info');
    }
    return added;
  };

  const seedAccountDefaults = async (): Promise<number> => {
    if (!handles || !user || !canWrite) return 0;
    const defaults = authenticGvplParties();
    const existingKeys = new Set(parties.map((p) => `${p.partyType}::${p.companyName.toLowerCase()}`));
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    let added = 0;
    for (const p of defaults) {
      const k = `${p.partyType}::${p.companyName.toLowerCase()}`;
      if (!existingKeys.has(k)) {
        await setDoc(doc(wsCol(handles.db, 'parties'), slugId('pty')), {
          ...p,
          memberUids: membersList,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        added++;
      }
    }
    if (added > 0) {
      notify(`Loaded ${added} authentic GVPL accounts to cloud.`, 'success');
    } else {
      notify('All 26 GVPL accounts are already loaded.', 'info');
    }
    return added;
  };

  const smartAlerts = useMemo<ErpSmartAlert[]>(() => {
    const alerts: ErpSmartAlert[] = [];
    const pendingApprovals = members.filter((m) => !m.active || m.role === 'pending');
    if (isAdmin && pendingApprovals.length > 0) {
      alerts.push({
        id: 'pending-users',
        title: `${pendingApprovals.length} Pending Access Request${pendingApprovals.length > 1 ? 's' : ''}`,
        message: pendingApprovals.map((m) => m.email).join(', '),
        category: 'Access Control',
        severity: 'WARNING',
        targetDestination: 'USER_MASTER',
        badgeCode: 'RBAC',
      });
    }
    items
      .filter((i) => i.minStockQty > 0 && i.stockQty < i.minStockQty)
      .slice(0, 6)
      .forEach((i) => {
        alerts.push({
          id: `low-stock-${i.id}`,
          title: `Low Stock: ${i.itemName}`,
          message: `Current ${i.stockQty} ${i.uom} is below minimum ${i.minStockQty} ${i.uom}.`,
          category: 'Inventory',
          severity: 'CRITICAL',
          targetDestination: 'ITEM_MASTER',
          badgeCode: i.itemCode || 'STOCK',
        });
      });
    qcRecords
      .filter((q) => q.result === 'FAIL' || q.result === 'HOLD')
      .slice(0, 5)
      .forEach((q) => {
        alerts.push({
          id: `qc-${q.id}`,
          title: `QC ${q.result}: ${q.reportNo}`,
          message: `${q.productName} (PRC ${q.prcNo}) requires quality review.`,
          category: 'Quality & NDT',
          severity: q.result === 'FAIL' ? 'CRITICAL' : 'WARNING',
          targetDestination: 'QUALITY_NDT',
          badgeCode: q.reportNo,
        });
      });
    machineDowntime
      .filter((d) => d.status !== 'RESOLVED')
      .slice(0, 4)
      .forEach((d) => {
        alerts.push({
          id: `dt-${d.id}`,
          title: `Machine Downtime: ${d.machineName}`,
          message: `${d.category} — ${d.rootCause || 'Active maintenance log'} (${d.downtimeMinutes} min).`,
          category: 'Maintenance',
          severity: 'WARNING',
          targetDestination: 'OPERATIONS_LOG',
          badgeCode: d.logNo || 'MAINT',
        });
      });
    return alerts;
  }, [members, isAdmin, items, qcRecords, machineDowntime]);

  const value: ErpContextValue = {
    firebaseConfig,
    configureFirebase,
    accessStatus,
    user,
    currentMember,
    isAdmin,
    canWrite,
    authError,
    signIn,
    signOutUser,
    refreshAccess,
    destination,
    setDestination,
    financialYear,
    setFinancialYear,
    themeMode,
    setThemeMode,
    accentPalette,
    setAccentPalette,
    toasts,
    notify,
    workspace,
    members,
    companyInfo,
    configMasters,
    employees,
    parties,
    items,
    purchaseDocs,
    storeTxns,
    prcOrders,
    processLogs,
    outsourceChallans,
    qcRecords,
    dispatchRecords,
    shiftAttendance,
    machineDowntime,
    auditLogs,
    teamMessages,
    smartAlerts,
    saveCompanyInfo,
    saveRecord,
    deleteRecord,
    approveOrUpdateMember,
    sendTeamMessage,
    seedConfigDefaults,
    seedAccountDefaults,
  };

  return <ErpContext.Provider value={value}>{children}</ErpContext.Provider>;
};

export function useErp(): ErpContextValue {
  const ctx = useContext(ErpContext);
  if (!ctx) throw new Error('useErp must be used inside ErpProvider');
  return ctx;
}
