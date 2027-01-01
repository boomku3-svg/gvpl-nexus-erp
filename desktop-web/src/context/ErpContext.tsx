import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { onAuthStateChanged, onIdTokenChanged, type Auth, type User } from 'firebase/auth';
import { loadWebVaultSecret, saveWebVaultSecret } from '../lib/webSecretVault';
import { sharedWebRateLimiter } from '../lib/rateLimiter';
import { buildWriteFingerprint, sharedWriteIdempotency } from '../lib/idempotencyGuard';
import { sharedWebObservability } from '../lib/observability';
import { disposeSearchWorker } from '../lib/erpWorkerClient';
import { ConfirmDialog, type ConfirmRequestOptions } from '../components/ConfirmDialog';
import { VerifyPinModalWeb } from '../components/PinLockWebModal';
import { CompactActionMenuContext } from '../components/UiPrimitives';
import { planReverseTransition } from '../lib/reverseWorkflowEngine';
import {
  applyWebDisplaySettingsToDom,
  loadWebAppSettings,
  resetWebSettingsCategory,
  saveWebAppSettings,
  shouldAutoLockOnResume,
  type SettingsResetCategory,
  type WebAppSettings,
} from '../lib/appSettingsEngine';
import {
  collection,
  deleteDoc,
  doc,
  getCountFromServer,
  getDoc,
  getDocFromServer,
  getDocs,
  getDocsFromServer,
  increment,
  limit,
  onSnapshot,
  orderBy,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  startAfter,
  updateDoc,
  where,
  writeBatch,
  type DocumentData,
  type DocumentReference,
  type Firestore,
  type QueryDocumentSnapshot,
  type Unsubscribe,
} from 'firebase/firestore';
import {
  VALVE_SERIAL_COUNTER_DOC_ID,
  clampPadLength,
  DEFAULT_VALVE_SERIAL_PAD_LENGTH,
  DEFAULT_VALVE_SERIAL_PREFIX,
  formatSerialRangeSummary,
  generateSequentialSerials,
  planExistingSoSerialDelta,
  sanitizeSerialPrefix,
} from '../lib/valveSerialCounterEngine';
import {
  HYPERSCALE_LIMITS,
  effectiveTotalCount,
  liveWindowLimitFor,
  mergeBoundedWindow,
  supportsSingleFieldOrderByUpdatedAt,
  type CollectionWindowMeta,
  type ErpRollupRecord,
} from '../lib/hyperScaleEngine';
import {
  GROUP_CHANNELS,
  computeUnreadByThread,
  formatChatTimestamp,
  latestMessageMillisForThread,
  normalizeOutgoingMessage,
  sortTeamMessages,
} from '../lib/teamChatEngine';
import {
  computeSmartAlerts,
  isAlertTriaged,
  type AlertTriageEntry,
} from '../lib/smartAlertsEngine';
import {
  canApplyDiagnosticIssue,
  collectionToModuleKey as diagnosticCollectionToModuleKey,
  sanitizePatchFields,
  scanErpHealth,
} from '../lib/erpDiagnostics';
import {
  appendSelfHealLog,
  buildLegacyDiagnosticIssues,
  canRunAutonomousHealSweep,
  createSelfHealActivityEntry,
  extractLegacySchemaPatch,
  selectSafeAutoHealIssues,
  type QueuedLegacySchemaPatch,
} from '../lib/selfHealEngine';
import {
  deterministicConfigDocId,
  validateCompanyInfo,
  validateCurrencyBatch,
} from '../lib/configurationValidation';
import {
  deterministicHrDefaultId,
  isHrMasterType,
} from '../lib/userValidation';
import {
  canApprovePurchaseDoc,
  deterministicPurchaseSampleId,
} from '../lib/purchaseValidation';
import {
  evaluatePoStatusAfterGrn,
  isStockVerificationPosted,
  roundStoreQty,
} from '../lib/storeValidation';
import { computeQrLogDeletionReversal } from '../lib/productionValidation';
import {
  AI_ADMIN_KEY_DOC_ID,
  AI_PUBLIC_CONFIG_DOC_ID,
  evaluateAiSettingsStatus,
  maskApiKey,
  resolveEffectiveAiCredentials,
  type AiSettingsStatus,
  type RuleImportCandidate,
} from '../lib/aiSettingsEngine';
import { normalizeUserScopeKey, setActiveAiUserScope } from '../lib/aiProviderConfig';
import {
  normalizeIsoDate,
  validateEInvoiceIrn,
} from '../lib/accountsGstValidation';
import {
  buildNpdRbacCapabilities,
  findMatchingNewEnquiryItems,
  validateNpdApproveDecision,
  validateNpdIndentHandoff,
  validateNpdQuotationHandoff,
  validateNpdRejectDecision,
  validateNpdReopenDecision,
  validateNpdSamplePrcHandoff,
} from '../lib/npdValidation';
import { serializeSalesLines, type SalesLineItem } from '../lib/salesHelpers';
import {
  ERP_CONSTANTS,
  FIRESTORE_COLLECTIONS,
  type AccentPalette,
  type AiKeyPreference,
  type AiLearningRuleRecord,
  type AuditLogRecord,
  type AutoFixUndoEntry,
  type CompanyInfo,
  type ConfigMasterRecord,
  type DiagnosticIssue,
  type SelfHealActivityEntry,
  type SelfHealTrigger,
  type DispatchRecord,
  type EmployeeRecord,
  type ErpDestination,
  type ErpSmartAlert,
  type IndentPrefillDraft,
  type ItemMasterSection,
  type ItemRecord,
  type LegacyFeatureFlags,
  type LinkedRecordRef,
  type MachineDowntimeRecord,
  type OutsourceChallanRecord,
  type PackingDispatchSection,
  type PartyRecord,
  type PrcPrefillDraft,
  type PrcRecord,
  type ProcessLogRecord,
  type ProductionSection,
  type PurchaseDocRecord,
  type PurchaseSection,
  type QcRecord,
  type ReturnJumpContext,
  type SalesDocRecord,
  type SalesPrefillDraft,
  type SalesSection,
  type SharedAiConfig,
  type ShiftAttendanceRecord,
  type StoreSection,
  type StoreTxnRecord,
  type TeamMessageRecord,
  type ThemeMode,
  type UserMasterSection,
  type FinanceVoucherRecord,
  type ValveSerialRecord,
  type BomDefinitionRecord,
  type CapaRecord,
  type VendorRateRecord,
  type FactoryExpenseRecord,
  type PayrollRecord,
  type GateAndAuditRecord,
  type ToolingAssetRecord,
  type QaComplianceRecord,
  type CrmServiceRecord,
  type BankingComplianceRecord,
  type WorkspaceMember,
  type WorkspaceMeta,
  type IbrMtcRecord,
  type IbrLogRecord,
  type IbrMoveRecord,
  type IbrOrderRecord,
  type IbrPrefillDraft,
  type PresenceSessionRecord,
  type OnlineUserPresenceSummary,
  type SystemCounterRecord,
} from '../types/erp';
import { APP_VERSION } from '../lib/updater';
import {
  PRESENCE_HEARTBEAT_MS,
  aggregateOnlineUsers,
  buildPresenceDocId,
  detectWebOrDesktopPlatform,
  getOrCreatePresenceDeviceId,
  getOrCreatePresenceSessionId,
  sendOfflinePresenceKeepalive,
} from '../lib/presenceEngine';
import type { QualitySectionKey } from '../lib/qualityHelpers';
import { effectiveQcModule, parseQualityDetails } from '../lib/qualityHelpers';
import { requiresManagementApproval } from '../lib/enterpriseEngines';
import { computeFyRolloverPreview, daysUntilDate, fmtInr, todayDisplayDate } from '../lib/phase4Engines';
import { computeAutoDuePmRows, effectiveRecordType } from '../lib/maintenanceHelpers';
import { computeDueDays, parseSalesLines } from '../lib/salesHelpers';
import { computeExpectedItemCounters, computeExpectedStockByItem } from '../lib/itemCountersSync';
import {
  clearFirestoreLocalCache,
  clearGoogleDriveToken,
  connectGoogleDrivePopup,
  getSavedGoogleDriveLink,
  getStoredGoogleDriveToken,
  initFirebaseHandles,
  reauthenticateWithGooglePopup,
  resolveActiveFirebaseConfig,
  saveStoredFirebaseConfig,
  signInWithGooglePopup,
  signOutFirebase,
  waitForCloudWrites,
  type FirebaseHandles,
  type FirebaseWebConfig,
  type GoogleDriveLinkState,
  type GoogleDriveTokenSession,
} from '../lib/firebase';
import {
  evaluateServerResyncResults,
  formatDeleteVerificationMessage,
  isPrimaryGvplDatabase,
  type ServerDeleteStatus,
} from '../lib/cloudSyncParity';
import {
  getPrimarySnapshotConfig,
  saveBackupFirebaseConfig,
  savePrimarySnapshotConfig,
  setActiveStorageProfile,
  testSecondaryFirebaseConnection,
  type StorageTransferProgress,
} from '../lib/storageTransfer';
import {
  buildDriveAttachmentUrl,
  formatStorageBytes,
  hasActiveDriveRelay,
  uploadFileToGoogleDrive,
  uploadFileViaCompanyDriveRelay,
} from '../lib/googleDrive';
import {
  buildStorageFileName,
  buildStorageFilePath,
  resolveErpTreeFolder,
  sanitizePathSegment,
  sanitizeRootFolder,
} from '../lib/storagePathBuilder';
import {
  STORAGE_CONFIG_COLLECTION,
  STORAGE_CONFIG_PUBLIC_DOC,
  STORAGE_CONFIG_SECRETS_DOC,
  buildUniversalAttachmentString,
  classifyStorageErrorWeb,
  createDefaultAdminStorageSecrets,
  createDefaultPublicStorageConfig,
  decryptStorageConfigBundleWeb,
  encryptStorageConfigBundleWeb,
  mergePreservingMaskedSecretsWeb,
  sha256HexWeb,
  type ConnectionTestResult,
  type DatabaseProviderType,
  type DecryptedStorageBundle,
  type FileProviderType,
  type LiveMirrorStatus,
  type MigrationCheckpoint,
  type MigrationIntegrityReport,
  type OfflineStorageQueueItem,
  type OtherCloudProtocol,
  type PrivateServerProtocol,
  type StorageActivityEntry,
  type StorageActivityTone,
  type StorageConnectionProfile,
  type StorageDiagnosticError,
  type StorageDomainCategory,
  type StorageProfileSecrets,
  type StorageSyncMode,
  type UniversalStorageAdminSecrets,
  type UniversalStoragePublicConfig,
} from '../lib/universalStorageEngine';
import {
  buildMirrorEnvelopeJsonWeb,
  mirrorRawJsonToRemoteWeb,
  pullCollectionsWithIntegrityWeb,
  pushCollectionsWithIntegrityWeb,
  testStorageConnectionWeb,
  uploadBytesToRemoteStorageWeb,
  uploadFileToRemoteStorageWeb,
} from '../lib/storageAdapters';
import {
  appendLocalStorageActivityWeb,
  base64ToUint8ArrayWeb,
  clearCachedStorageSecretsWeb,
  clearMigrationCheckpointWeb,
  enqueueOfflineQueueItemWeb,
  getLocalStorageActivitiesWeb,
  getMigrationCheckpointWeb,
  getOfflineQueueItemsWeb,
  isMirrorInFailureStateWeb,
  loadCachedStorageConfigWeb,
  loadCachedStorageSecretsWeb,
  markOfflineQueueRetryFailedWeb,
  removeOfflineQueueItemWeb,
  saveCachedStorageConfigWeb,
  saveCachedStorageSecretsWeb,
  saveMigrationCheckpointWeb,
  setMirrorInFailureStateWeb,
  uint8ArrayToBase64Web,
} from '../lib/storageOfflineQueue';
import { authenticConfigDefaults, authenticGvplParties, authenticItemMasterDefaults, DEFAULT_COMPANY_INFO } from '../data/gvplCatalogs';
import { deterministicPartyDocId } from '../lib/accountValidation';
import { deterministicItemDefaultId } from '../lib/itemValidation';
import {
  authenticUserMasterDefaults,
  buildRolePermissionPreset,
  canAccessDestination,
  canPerformModuleAction,
  collectionToModuleKey,
  hasAnyWriteAccess,
  hasPermission,
  summarizeModulePermissions,
  type PermissionAction,
} from '../data/userMasterCatalog';
import {
  authenticGvplSamplePurchaseOrders,
  calculatePurchaseTotals,
  isInterstateTransaction,
  nextPurchaseDocNo,
  parsePurchaseLineItems,
  serializePurchaseLineItems,
  summarizeLineItemName,
  type PurchaseLineItem,
} from '../data/purchaseCatalog';
import { authenticGvplStoreDefaults, parseStoreLineItems } from '../data/storeCatalog';
import {
  authenticGvplSampleChallans,
  authenticGvplSamplePrcs,
  buildDefaultPrcMaterials,
  buildDefaultPrcRoute,
  GVPL_DEFAULT_PROCESSES,
  GVPL_DEFAULT_REASONS,
  nextPrcNumber,
  serializePrcProcessRoute,
  serializePrcRequiredMaterials,
  type MrpForecastRow,
} from '../data/productionCatalog';
import {
  mergeInvoiceGovernanceMeta,
  mergeOutsourceScoMeta,
  mergePurchaseGovernanceMeta,
  mergeSalesGovernanceMeta,
  mergeStoreWarehouseMeta,
  parseInvoiceGovernanceMeta,
  parseOutsourceScoMeta,
  parsePurchaseGovernanceMeta,
  parseSalesGovernanceMeta,
  parseStoreWarehouseMeta,
  resolveTransactionApproval,
  type ApprovalInboxItem,
} from '../lib/enterpriseUpgradeEngine';
import {
  serializeMrpRunToBomRecord,
  type MrpRunSnapshot,
} from '../lib/mrpAndBomTreeEngine';
import {
  buildDualEnterpriseDemoBundle,
  resolveSf7QcApprovalUpdate,
  resolveSf7QcRejectionUpdate,
} from '../lib/serialSf7AndTraceEngine';
import { nowDisplayTime, slugId } from '../lib/csv';
import { DEFAULT_LEGACY_FLAGS, normalizeLegacyFlags } from '../lib/legacyFlags';
import { belongsToFy, buildAvailableFys, computeIndianFy } from '../lib/financialYear';
import { findLinkedRecordsForMaster } from '../lib/referentialIntegrity';
import { sanitizeFirestoreDoc } from '../lib/cloudSanitizer';
import {
  loadCachedLearningRules,
  mergeLearningRules,
  saveCachedLearningRules,
} from '../lib/aiLearningMemory';
import { sortAuditLogsNewestFirst } from '../lib/operationsLogEngine';
import { validatePayloadFieldSizes } from '../lib/erpValidation';

export type AccessStatus = 'CONFIG_REQUIRED' | 'SIGNED_OUT' | 'LOADING' | 'PENDING_APPROVAL' | 'ACTIVE';

export interface PendingDeleteNotice {
  token: string;
  collectionName: string;
  id: string;
  label: string;
  expiresAt: number;
}

interface ToastMessage {
  id: number;
  text: string;
  tone: 'info' | 'success' | 'error';
}

interface ErpContextValue {
  // Config & Auth
  firebaseConfig: FirebaseWebConfig | null;
  activeDb: Firestore | null;
  activeAuth: Auth | null;
  driveSession: GoogleDriveTokenSession | null;
  driveLink: GoogleDriveLinkState | null;
  connectGoogleDrive: (forceConsent?: boolean) => Promise<GoogleDriveTokenSession>;
  disconnectGoogleDrive: () => void;
  configureFirebase: (cfg: FirebaseWebConfig) => Promise<void>;
  accessStatus: AccessStatus;
  user: User | null;
  currentMember: WorkspaceMember | null;
  isAdmin: boolean;
  canWrite: boolean;
  canWriteModule: (moduleKey: string) => boolean;
  canModifyModule: (moduleKey: string) => boolean;
  canDeleteModule: (moduleKey: string) => boolean;
  canApproveModule: (moduleKey: string) => boolean;
  canAccess: (permKey: string, action?: PermissionAction) => boolean;
  canAccessModule: (dest: ErpDestination) => boolean;
  authError: string | null;
  signIn: () => Promise<void>;
  signOutUser: () => Promise<void>;
  refreshAccess: () => Promise<void>;

  // Navigation & Theme
  destination: ErpDestination;
  setDestination: (d: ErpDestination) => void;
  itemSubSection: ItemMasterSection;
  setItemSubSection: (s: ItemMasterSection) => void;
  userSubSection: UserMasterSection;
  setUserSubSection: (s: UserMasterSection) => void;
  purchaseSubSection: PurchaseSection;
  setPurchaseSubSection: (s: PurchaseSection) => void;
  storeSubSection: StoreSection;
  setStoreSubSection: (s: StoreSection) => void;
  productionSubSection: ProductionSection;
  setProductionSubSection: (s: ProductionSection) => void;
  salesSubSection: SalesSection;
  setSalesSubSection: (s: SalesSection) => void;
  packingDispatchSubSection: PackingDispatchSection;
  setPackingDispatchSubSection: (s: PackingDispatchSection) => void;
  qualitySubSection: QualitySectionKey;
  setQualitySubSection: (s: QualitySectionKey) => void;
  pendingIbrPrefill: IbrPrefillDraft | null;
  setPendingIbrPrefill: (d: IbrPrefillDraft | null) => void;
  navigateToIbr: (prefill: IbrPrefillDraft) => void;
  permissionTargetKey: string;
  setPermissionTargetKey: (key: string) => void;
  financialYear: string;
  setFinancialYear: (fy: string) => void;
  requestFinancialYearChange: (targetFy: string) => Promise<boolean>;
  confirmAction: (options: ConfirmRequestOptions) => Promise<boolean>;
  availableFinancialYears: string[];
  currentIndianFy: string;
  pendingReturnContext: ReturnJumpContext | null;
  navigateToMasterCreator: (
    fromLabel: string,
    targetDestination: ErpDestination,
    targetSubSection?: string
  ) => void;
  returnToCaller: () => void;
  clearReturnContext: () => void;
  themeMode: ThemeMode;
  setThemeMode: (m: ThemeMode) => void;
  accentPalette: AccentPalette;
  setAccentPalette: (p: AccentPalette) => void;
  showSampleAndDefaultLoaders: boolean;
  setShowSampleAndDefaultLoaders: (enabled: boolean) => void;
  webAppSettings: WebAppSettings;
  updateWebAppSettings: (
    patchOrUpdater: Partial<WebAppSettings> | ((prev: WebAppSettings) => WebAppSettings)
  ) => void;
  resetWebAppSettingsCategory: (category: SettingsResetCategory) => void;
  isPinLocked: boolean;
  lockAppNow: () => void;
  unlockApp: () => void;
  verifyPinOrRun: (title: string, description: string, action: () => void) => void;
  reauthenticateCurrentUser: () => Promise<{ ok: boolean; error?: string }>;
  currentSessionDocId: string;
  currentSessionId: string;
  revokeRemoteSession: (sessionDocId: string, targetLabel?: string) => Promise<void>;
  pendingDeletes: PendingDeleteNotice[];
  undoPendingDelete: (token: string) => void;
  toasts: ToastMessage[];
  notify: (text: string, tone?: 'info' | 'success' | 'error') => void;

  // AI Configuration, Legacy Feature Flags & Agent State
  sharedAiConfig: SharedAiConfig | null;
  adminSharedAiKey: string;
  legacyFlags: LegacyFeatureFlags;
  personalAiKey: string;
  personalAiModel: string;
  aiKeyPreference: AiKeyPreference;
  resolvedAiKey: { apiKey: string; source: 'PERSONAL' | 'WORKSPACE' | 'NONE'; model: string; sourceLabel?: string };
  aiSettingsStatus: AiSettingsStatus;
  setPersonalAiSettings: (patch: { apiKey?: string; model?: string; preference?: AiKeyPreference }) => void;
  clearPersonalAiKey: () => Promise<boolean>;
  saveSharedAiConfig: (patch: {
    sharedApiKey?: string;
    defaultModel?: string;
    workspaceKeyEnabled?: boolean;
    aiAgentEnabled?: boolean;
    legacyFeatureFlags?: LegacyFeatureFlags;
    saveSecretToAdminVault?: boolean;
  }) => Promise<void>;
  autoFixOpen: boolean;
  setAutoFixOpen: (open: boolean) => void;
  screenCopilotOpen: boolean;
  setScreenCopilotOpen: (open: boolean) => void;
  toggleScreenCopilot: () => void;
  explainGuideOpen: boolean;
  setExplainGuideOpen: (open: boolean) => void;
  pendingCopilotPrompt: string | null;
  setPendingCopilotPrompt: (prompt: string | null) => void;
  askDostOnScreen: (promptText: string) => void;
  aiLearningRules: AiLearningRuleRecord[];
  saveAiLearningRule: (input: Partial<AiLearningRuleRecord> & { title: string; instruction: string; id?: string }) => Promise<void>;
  importAiLearningRules: (candidates: RuleImportCandidate[], overwriteDuplicates: boolean) => Promise<{ imported: number; skipped: number }>;
  deleteAiLearningRule: (rule: AiLearningRuleRecord) => Promise<void>;
  clearAiFeedbackLogs: () => Promise<number>;
  recordAiMessageFeedback: (params: {
    prompt: string;
    responseSnippet: string;
    helpful: boolean;
    moduleScope?: string;
    languageHint?: string;
  }) => Promise<void>;
  commandPaletteOpen: boolean;
  setCommandPaletteOpen: (open: boolean) => void;
  lastAutoFixUndo: AutoFixUndoEntry | null;
  applyAutoFixBatch: (issues: DiagnosticIssue[]) => Promise<number>;
  undoLastAutoFix: () => Promise<number>;
  legacyDiagnosticIssues: DiagnosticIssue[];
  selfHealActivity: SelfHealActivityEntry[];
  isSelfHealing: boolean;
  lastSelfHealSummary: string | null;
  dismissLastSelfHealSummary: () => void;
  runAiSelfHeal: (
    trigger?: SelfHealTrigger,
    options?: { silent?: boolean; retryFailedListeners?: boolean }
  ) => Promise<{ fixedIssues: number; repairedLegacyDocs: number; retriedCollections: number; summary: string }>;
  agentDraftAction: { type: string; payload: Record<string, unknown> } | null;
  setAgentDraftAction: (act: { type: string; payload: Record<string, unknown> } | null) => void;
  pendingIndentPrefill: IndentPrefillDraft | null;
  setPendingIndentPrefill: (draft: IndentPrefillDraft | null) => void;
  requestPurchaseIndent: (draft: IndentPrefillDraft) => void;
  requestPurchaseIndentForItem: (item: ItemRecord, qtyOverride?: number, sourceLabel?: string) => void;
  pendingSalesPrefill: SalesPrefillDraft | null;
  setPendingSalesPrefill: (draft: SalesPrefillDraft | null) => void;
  requestSalesQuotationFromEnquiry: (enquiry: SalesDocRecord) => boolean;
  pendingPrcPrefill: PrcPrefillDraft | null;
  setPendingPrcPrefill: (draft: PrcPrefillDraft | null) => void;
  requestSamplePrcFromEnquiry: (enquiry: SalesDocRecord, itemName: string, qty: number, itemId?: string) => boolean;
  requestPurchaseIndentFromEnquiry: (enquiry: SalesDocRecord, itemName: string, qty: number, uom?: string, itemId?: string) => boolean;
  approveNpdEnquiry: (
    enquiry: SalesDocRecord,
    engineeringNote?: string,
    promoteNewItems?: boolean,
    updatedLines?: SalesLineItem[],
    targetDate?: string,
    estLeadTimeDays?: number,
    overrideReason?: string
  ) => Promise<boolean>;
  rejectNpdEnquiry: (
    enquiry: SalesDocRecord,
    reason: string,
    details?: string,
    overrideReason?: string
  ) => Promise<boolean>;
  reopenNpdEnquiry: (enquiry: SalesDocRecord, reopenReason: string) => Promise<boolean>;
  promoteNewEnquiryItem: (item: ItemRecord) => Promise<boolean>;

  // Delete & Reverse Integrity Guard
  deleteBlocker: {
    open: boolean;
    mode?: 'DELETE' | 'REVERSE';
    collectionName: string;
    id: string;
    moduleLabel: string;
    docRefLabel: string;
    targetLabel: string;
    links: LinkedRecordRef[];
    onCommit?: () => Promise<void>;
  };
  closeDeleteBlocker: () => void;
  forceDeleteBlockedRecord: () => Promise<boolean>;

  // Live Sync Diagnostics & Chat Unread State
  syncStatus: 'SYNCING' | 'LIVE' | 'ERROR';
  syncErrors: Record<string, string>;
  pendingSyncCount: number;
  fromCacheCount: number;
  isDeviceOffline: boolean;
  offlineGraceElapsed: boolean;
  isForceSyncing: boolean;
  sanitizedRecordCount: number;
  sanitizedCollections: Record<string, number>;
  lastSyncedAt: string | null;
  lastServerSyncAt: string | null;
  isPrimaryCloudTarget: boolean;
  resetToPrimaryCloudConfig: () => Promise<void>;
  resyncAll: (manual?: boolean) => Promise<void>;
  clearLocalCacheAndReload: () => Promise<void>;
  globalRollup: ErpRollupRecord | null;
  collectionWindowMeta: Record<string, CollectionWindowMeta>;
  loadMoreCollection: (collectionName: string) => Promise<number>;
  searchCollectionHistory: (collectionName: string, searchText: string) => Promise<Record<string, unknown>[]>;
  unreadChatCount: number;
  unreadByThread: Record<string, number>;
  markChatThreadRead: (threadKey: string) => void;

  // Live ERP Data (FY-filtered for transactions, always live for Masters)
  workspace: WorkspaceMeta | null;
  members: WorkspaceMember[];
  presenceSessions: PresenceSessionRecord[];
  onlineUsers: OnlineUserPresenceSummary[];
  systemCounters: SystemCounterRecord[];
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
  salesDocs: SalesDocRecord[];
  dispatchRecords: DispatchRecord[];
  shiftAttendance: ShiftAttendanceRecord[];
  machineDowntime: MachineDowntimeRecord[];
  auditLogs: AuditLogRecord[];
  allPurchaseDocs: PurchaseDocRecord[];
  allStoreTxns: StoreTxnRecord[];
  allPrcOrders: PrcRecord[];
  allProcessLogs: ProcessLogRecord[];
  allOutsourceChallans: OutsourceChallanRecord[];
  allQcRecords: QcRecord[];
  allSalesDocs: SalesDocRecord[];
  allDispatchRecords: DispatchRecord[];
  allShiftAttendance: ShiftAttendanceRecord[];
  allMachineDowntime: MachineDowntimeRecord[];
  teamMessages: TeamMessageRecord[];
  financeVouchers: FinanceVoucherRecord[];
  allFinanceVouchers: FinanceVoucherRecord[];
  valveSerials: ValveSerialRecord[];
  allValveSerials: ValveSerialRecord[];
  bomDefinitions: BomDefinitionRecord[];
  capaRecords: CapaRecord[];
  allCapaRecords: CapaRecord[];
  vendorRates: VendorRateRecord[];
  factoryExpenses: FactoryExpenseRecord[];
  allFactoryExpenses: FactoryExpenseRecord[];
  payrollRecords: PayrollRecord[];
  gateAndAuditRecords: GateAndAuditRecord[];
  toolingAssets: ToolingAssetRecord[];
  qaComplianceRecords: QaComplianceRecord[];
  crmServiceRecords: CrmServiceRecord[];
  bankingComplianceRecords: BankingComplianceRecord[];
  ibrMtcs: IbrMtcRecord[];
  ibrLogs: IbrLogRecord[];
  ibrMoves: IbrMoveRecord[];
  ibrOrders: IbrOrderRecord[];
  allSmartAlerts: ErpSmartAlert[];
  smartAlerts: ErpSmartAlert[];
  alertTriageMap: Record<string, AlertTriageEntry>;
  acknowledgeAlert: (alertId: string) => void;
  snoozeAlert: (alertId: string, durationMs: number, label: string) => void;
  restoreAlert: (alertId: string) => void;
  restoreAllTriagedAlerts: () => void;
  approvePurchaseOrder: (po: PurchaseDocRecord) => Promise<void>;
  saveMrpRun: (run: MrpRunSnapshot, existingId?: string) => Promise<string>;
  releaseMrpRun: (
    run: MrpRunSnapshot,
    existingId?: string
  ) => Promise<{ prNos: string[]; prcNos: string[]; skippedCount: number }>;
  createBulkPurchaseFromMrp: (
    mode: 'PR' | 'PO',
    rows: MrpForecastRow[],
    supplierName?: string,
    customQtys?: Record<string, number>
  ) => Promise<string>;
  approveInboxItem: (item: ApprovalInboxItem, reason?: string) => Promise<void>;
  rejectInboxItem: (item: ApprovalInboxItem, reason: string) => Promise<void>;
  loadEnterpriseDemoScenario: () => Promise<number>;
  approveStockAudit: (audit: GateAndAuditRecord, approve: boolean) => Promise<void>;
  approveStockVerification: (txn: StoreTxnRecord, approve: boolean) => Promise<void>;
  updateVoucherEInvoice: (
    voucherId: string,
    voucherNo: string,
    patch: { irnNo: string; ackNo: string; ackDate: string; signedQrText: string },
    overrideReason?: string
  ) => Promise<void>;
  buildWorkspaceBackupJson: () => string;
  restoreWorkspaceBackupJson: (jsonText: string) => Promise<number>;
  clearWorkspaceForGoLive: (includeMasters: boolean) => Promise<number>;
  executeFyCarryForward: (nextFy: string) => Promise<void>;

  // Mutations
  saveCompanyInfo: (info: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'>) => Promise<void>;
  saveDriveRelayConfig: (patch: { driveRelayUrl: string; driveRelaySecret: string; driveRelayOwnerEmail: string }) => Promise<void>;
  saveValveSerialCounterConfig: (config: { prefix: string; padLength: number; lastSeq: number; overrideAuditReason: string }) => Promise<void>;
  reserveValveSerialSequence: (count: number) => Promise<string[]>;

  // Universal Multi-Storage & Private Server Manager
  universalStorageConfig: UniversalStoragePublicConfig;
  universalStorageSecrets: UniversalStorageAdminSecrets;
  storageConnectionResults: Record<string, ConnectionTestResult>;
  testingStorageProfileId: string | null;
  switchingStorageProvider: boolean;
  storageLastDiagnostic: StorageDiagnosticError | null;
  liveMirrorStatus: LiveMirrorStatus;
  universalTransferProgress: StorageTransferProgress | null;
  offlineQueueItems: OfflineStorageQueueItem[];
  offlineQueueSyncing: boolean;
  migrationCheckpoint: MigrationCheckpoint | null;
  migrationIntegrityReport: MigrationIntegrityReport | null;
  storageActivityFeed: StorageActivityEntry[];
  clearStorageDiagnostic: () => void;
  retryLastStorageOperation: () => void;
  saveUniversalStorageSettings: (
    config: UniversalStoragePublicConfig,
    secrets?: UniversalStorageAdminSecrets
  ) => Promise<void>;
  testUniversalStorageConnection: (
    profile: StorageConnectionProfile,
    secrets: StorageProfileSecrets,
    globalAllowLanHttp: boolean,
    lanAllowlist: string[],
    isOtherCloud?: boolean
  ) => Promise<ConnectionTestResult>;
  activateDatabaseProvider: (
    provider: DatabaseProviderType,
    customCfg?: FirebaseWebConfig,
    draftOverride?: { config?: UniversalStoragePublicConfig; secrets?: UniversalStorageAdminSecrets }
  ) => Promise<void>;
  activateFileProvider: (
    provider: FileProviderType,
    draftOverride?: { config?: UniversalStoragePublicConfig; secrets?: UniversalStorageAdminSecrets }
  ) => Promise<void>;
  runTwoWayStorageSync: (
    direction: 'PUSH' | 'PULL',
    isOtherCloud?: boolean,
    resumeFromCheckpoint?: boolean
  ) => Promise<number>;
  discardMigrationCheckpoint: () => void;
  confirmMigrationIntegritySafetyLock: () => Promise<void>;
  flushOfflineStorageQueue: (manual?: boolean) => Promise<number>;
  exportEncryptedStorageConfig: (
    draftConfig: UniversalStoragePublicConfig,
    draftSecrets: UniversalStorageAdminSecrets,
    passphrase: string
  ) => Promise<string>;
  previewEncryptedStorageConfig: (
    encryptedJsonText: string,
    passphrase: string
  ) => Promise<DecryptedStorageBundle>;
  applyImportedStorageConfigBundle: (bundle: DecryptedStorageBundle) => Promise<void>;
  uploadFileToActiveStorage: (
    file: File,
    opts?: { categoryPrefix?: string; refNo?: string }
  ) => Promise<{
    attachmentString: string;
    name: string;
    sizeBytes: number;
    viewUrl: string;
    providerLabel: string;
    treePath: string;
  }>;

  saveRecord: <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRef: string,
    options?: { skipMemberSync?: boolean; allowApproveAction?: boolean }
  ) => Promise<string>;
  logAdminAudit: (
    moduleLabel: string,
    action: AuditLogRecord['action'],
    docRef: string,
    summary: string
  ) => Promise<void>;
  deleteRecord: (
    collectionName: string,
    id: string,
    moduleLabel: string,
    docRef: string,
    options?: { onCommit?: () => Promise<void> }
  ) => Promise<boolean>;
  reverseWorkflowRecord: (
    collectionName: string,
    id: string,
    moduleLabel: string,
    docRefLabel: string,
    reason?: string
  ) => Promise<boolean>;
  deleteStoreTxnWithReversal: (txn: StoreTxnRecord, moduleLabel?: string) => Promise<boolean>;
  approveOrUpdateMember: (
    member: WorkspaceMember,
    role: WorkspaceMember['role'],
    active: boolean,
    permissions?: Record<string, string>,
    options?: { skipEmployeeSync?: boolean }
  ) => Promise<void>;
  isProtectedOwnerMember: (member: WorkspaceMember) => boolean;
  saveUserPermissions: (
    target: { employee?: EmployeeRecord | null; member?: WorkspaceMember | null },
    permissions: Record<string, string>
  ) => Promise<void>;
  sendTeamMessage: (channel: TeamMessageRecord['channel'], text: string, recipientUid?: string, recipientName?: string, priority?: 'NORMAL' | 'URGENT') => Promise<{ ok: boolean; error?: string }>;
  deleteTeamMessage: (id: string) => Promise<void>;
  seedConfigDefaults: () => Promise<number>;
  saveCurrencyRatesBatch: (
    updates: Array<{
      docId: string;
      code: string;
      name: string;
      symbol: string;
      rate: number;
    }>
  ) => Promise<number>;
  seedAccountDefaults: () => Promise<number>;
  seedItemMasterDefaults: () => Promise<number>;
  seedUserMasterDefaults: () => Promise<number>;
  seedSamplePurchaseOrders: () => Promise<number>;
  seedStoreDefaults: () => Promise<number>;
  seedProductionDefaults: () => Promise<number>;
  adjustItemStock: (itemName: string, delta: number, absoluteValue?: number) => Promise<void>;
  applyItemStockDeltas: (deltas: Record<string, number>) => Promise<void>;
  syncItemOperationalCounters: (overrides?: {
    purchaseDocs?: PurchaseDocRecord[];
    prcOrders?: PrcRecord[];
    qcRecords?: QcRecord[];
    salesDocs?: SalesDocRecord[];
    dispatchRecords?: DispatchRecord[];
    storeTxns?: StoreTxnRecord[];
    reconcileStockItemNames?: string[];
    reconcileAllStock?: boolean;
  }) => Promise<void>;
  applyGrnToPurchaseOrder: (
    poNo: string,
    receivedLines: Array<{ itemName: string; qty: number }>,
    storeTxnsOverride?: StoreTxnRecord[]
  ) => Promise<void>;
}

const ErpContext = createContext<ErpContextValue | null>(null);

const PREFS_KEY = 'gvpl_desktop_prefs_v1';
const AI_PREFS_KEY = 'gvpl_desktop_ai_prefs_v1';
const AI_PREFS_SCOPED_PREFIX = 'gvpl_desktop_ai_prefs_u_';
const AI_PREFS_MIGRATED_KEY = 'gvpl_desktop_ai_prefs_migrated_v1';
const CHAT_READ_KEY = 'gvpl_chat_last_read_v1';
const STRICT_INT_FIELDS = new Set([
  'creditDays',
  'leadTimeDays',
  'holdTimeSec',
  'boxCount',
  'downtimeMinutes',
  'currentShots',
  'maxLifeShots',
  'clientHeartbeatMs',
  'padLength',
  'lastSeq',
]);

// Exact writable field allowlists matching firestore.rules `hasOnly(...)` per collection
const COLLECTION_ALLOWED_KEYS: Record<string, Set<string>> = {
  [FIRESTORE_COLLECTIONS.COMPANY_INFO]: new Set([
    'companyName', 'slogan', 'contactPerson', 'email', 'phone', 'country', 'state', 'city', 'pincode', 'address',
    'deliveryCountry', 'deliveryState', 'deliveryCity', 'deliveryPincode', 'deliveryAddress',
    'udyamRegNo', 'cinNo', 'msmeRegNo', 'iecNo', 'gstin', 'panNo',
    'bankName', 'bankBranch', 'accountName', 'accountNo', 'ifscCode', 'swiftCode', 'financialYear',
    'authorizedSignatoryName', 'authorizedSignatoryTitle', 'signatureImageDataUrl', 'stampImageDataUrl',
    'useBuiltInDigitalSeal', 'exportLutNo', 'defaultPortOfLoading',
    'driveRelayUrl', 'driveRelaySecret', 'driveRelayOwnerEmail',
  ]),
  [FIRESTORE_COLLECTIONS.CONFIG_MASTERS]: new Set([
    'masterType', 'code', 'name', 'subtitle', 'category', 'status', 'numericA', 'numericB', 'numericC',
    'flagA', 'flagB', 'colorCode', 'refCode', 'details', 'entryType', 'calcType', 'calcOn', 'amountEffect',
    'position', 'ledgerName', 'parentGroup', 'nature', 'effectIn', 'taxNames', 'expenseNames', 'symbol',
  ]),
  [FIRESTORE_COLLECTIONS.EMPLOYEES]: new Set([
    'empCode', 'name', 'category', 'department', 'designation', 'shift', 'phone', 'emergencyContact',
    'email', 'joiningDate', 'gender', 'address', 'active', 'linkedUid', 'role', 'permissions',
  ]),
  [FIRESTORE_COLLECTIONS.PARTIES]: new Set([
    'partyType', 'partyCode', 'companyName', 'salesExecutive', 'contactPerson', 'designation',
    'mobile', 'whatsapp', 'email', 'gstin', 'pan', 'creditDays', 'registrationType', 'currency',
    'distanceKm', 'country', 'state', 'city', 'pincode', 'address', 'extraContacts', 'gstDetails',
    'vendorProcesses', 'ledgerGroup', 'tdsApplicable', 'tdsPercent', 'tcsApplicable', 'tcsPercent', 'active',
  ]),
  [FIRESTORE_COLLECTIONS.ITEMS]: new Set([
    'itemType', 'itemCode', 'itemName', 'category', 'groupName', 'materialGrade', 'uom', 'hsnCode',
    'gstPercent', 'price', 'weightKg', 'minStockQty', 'stockQty', 'wipQty', 'demandQty', 'poQty',
    'pendingQcQty', 'mfgStatus', 'makeBrand', 'packingType', 'customerName', 'enquiryStatus', 'imageThumb',
    'bomSummary', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]: new Set([
    'docType', 'docNo', 'docDate', 'deliveryDate', 'partyName', 'gstin', 'refNo', 'refDate', 'indentRefNo',
    'deliveryAddress', 'deliveryPincode', 'itemName', 'uom', 'orderQty', 'receiveQty', 'pendingQty', 'rate',
    'discount', 'cgstPercent', 'sgstPercent', 'igstPercent', 'tcsPercent', 'tcsAmount', 'tdsPercent', 'tdsAmount',
    'roundOff', 'subTotal', 'netAmount', 'leadTimeDays', 'moq', 'quotNo', 'quotDate', 'feasible', 'quotRemark',
    'termsText', 'status', 'lineItemsText', 'remark', 'createdByName', 'updatedByName',
  ]),
  [FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS]: new Set([
    'txnType', 'docNo', 'txnDate', 'grnType', 'partyName', 'poNo', 'prcNo', 'challanInvNo', 'challanInvDate',
    'itemName', 'itemCategory', 'uom', 'location', 'rack', 'heatBatchNo', 'qty', 'returnQty', 'acceptedQty',
    'rejectedQty', 'missedQty', 'scrapQty', 'returnedDate', 'stockBefore', 'price', 'returnable', 'finalStore', 'issuedTo',
    'allocationTarget', 'soNo', 'soLineKey', 'allocatedSerials',
    'lineItemsText', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.PRCS]: new Set([
    'prcNo', 'prcDate', 'targetDate', 'customerName', 'soNo', 'soDate', 'custPoNo', 'productName',
    'valveCategory', 'mfgRoute', 'prcType', 'batchNo', 'heatNo', 'qty', 'completedQty', 'rejectedQty',
    'currentStage', 'pendingQcQty', 'stageStockQty', 'status', 'revisionNo', 'instruction', 'remark', 'orderValue',
    'requiredMaterialsJson', 'processRouteJson', 'issuedQty', 'allocationTarget', 'soLineKey', 'allocatedSerials',
  ]),
  [FIRESTORE_COLLECTIONS.PROCESS_LOGS]: new Set([
    'prcId', 'prcNo', 'productName', 'batchNo', 'stageName', 'processFrom', 'nextStage',
    'actionType', 'logDate', 'acceptedQty', 'rejectedQty', 'pendingQty', 'operatorName',
    'machineName', 'shiftName', 'reasonCode', 'reasonText', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS]: new Set([
    'challanNo', 'challanDate', 'deliveryDate', 'vendorName', 'prcNo', 'productName', 'processName',
    'batchNo', 'hsnCode', 'materialGrade', 'descriptionOfGoods', 'challanQty', 'okQty', 'rejQty', 'wpReturnQty',
    'pendingQty', 'rate', 'approxRate', 'materialWeight', 'materialPrice', 'preProcessCost', 'materialValue',
    'nextProcess', 'nextProcessQty', 'netWeightBefore', 'scrapWeight', 'processLost', 'netWeightAfter',
    'transportName', 'vehicleNo', 'status', 'remark',
    'allocationTarget', 'soNo', 'soLineKey', 'allocatedSerials',
    'transferType', 'sourceChallanId', 'sourceChallanNo', 'fromVendorName',
    'nextChallanId', 'nextChallanNo', 'expectedReturnDate', 'carriedMaterialValue',
  ]),
  [FIRESTORE_COLLECTIONS.QC_RECORDS]: new Set([
    'reportNo', 'inspectionDate', 'prcNo', 'batchNo', 'heatNo', 'productName', 'customerName',
    'testCategory', 'testMethod', 'standardSpec', 'shellPressureBar', 'seatPressureBar',
    'pneumaticPressureBar', 'holdTimeSec', 'inspectedQty', 'acceptedQty', 'rejectedQty',
    'inspectorName', 'result', 'remarks', 'qcModule', 'subStatus', 'refDocNo', 'partyName',
    'processName', 'machineName', 'operatorName', 'inspectionTime', 'samplingQty', 'decision',
    'allocatedSerials',
    'detailsJson', 'reportImageThumb', 'photoProofDataUrl', 'photoCaption', 'consequenceApplied',
  ]),
  [FIRESTORE_COLLECTIONS.SALES_DOCS]: new Set([
    'docType', 'docNo', 'docDate', 'revNo', 'customerName', 'customerGstin', 'currency', 'gstType',
    'refNo', 'refDate', 'deliveryDate', 'sourceDocId', 'sourceDocNo', 'feasibleStatus', 'status',
    'itemsJson', 'subTotal', 'freightAmount', 'packingAmount', 'cgstAmount', 'sgstAmount',
    'igstAmount', 'roundOffAmount', 'netAmount', 'termsAndConditions', 'approvedBy', 'approvedDate',
    'createdByName', 'updatedByName', 'serialMode', 'serialSummary', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.DISPATCHES]: new Set([
    'dispatchNo', 'dispatchDate', 'targetDate', 'prcNo', 'customerName', 'soNo', 'invoiceNo',
    'packingMaterial', 'boxCount', 'totalQty', 'netWeightKg', 'grossWeightKg', 'transportName',
    'vehicleNo', 'lrNo', 'boxDetailsText', 'status', 'remark', 'recordType', 'productName',
    'qtyPerBox', 'packingStandard', 'customerGstin', 'poNo', 'poDate', 'shipTo', 'itemsJson',
    'batchDetailsJson', 'allocatedSerials', 'photoProofDataUrl', 'photoCaption',
  ]),
  [FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE]: new Set([
    'attendanceDate', 'empCode', 'employeeName', 'department', 'shift', 'checkInTime',
    'checkOutTime', 'overtimeHours', 'machineName', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME]: new Set([
    'logNo', 'logDate', 'machineName', 'department', 'category', 'startTime', 'endTime',
    'downtimeMinutes', 'reportedBy', 'rootCause', 'actionTaken', 'status', 'recordType', 'prcNo',
    'idleReason', 'activityName', 'frequency', 'lastMaintenanceDate', 'dueDate', 'scheduleDate',
    'workflowStage', 'assignedTo', 'vendorName', 'sparesJson', 'spareCostTotal', 'remark', 'linkedGaugeCode',
  ]),
  [FIRESTORE_COLLECTIONS.AI_CONFIG]: new Set([
    'sharedApiKey', 'defaultModel', 'workspaceKeyEnabled', 'aiAgentEnabled', 'legacyFeatureFlags', 'updatedByName',
  ]),
  [FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY]: new Set([
    'recordType', 'category', 'title', 'instruction', 'moduleScope', 'languageHint',
    'enabled', 'helpfulCount', 'unhelpfulCount', 'createdByName', 'updatedByName',
  ]),
  [FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS]: new Set([
    'voucherType', 'voucherNo', 'voucherDate', 'dueDate', 'partyName', 'partyGstin', 'partyType', 'gstType',
    'refDocNo', 'soOrPoNo', 'ewayBillNo', 'vehicleNo', 'transportName', 'itemsJson', 'subTotal', 'freightAmount',
    'packingAmount', 'cgstAmount', 'sgstAmount', 'igstAmount', 'tcsAmount', 'tdsAmount', 'roundOffAmount',
    'netAmount', 'paidAmount', 'balanceAmount', 'paymentMode', 'paymentRef', 'isExport', 'currency',
    'exchangeRate', 'incoterms', 'portOfLoading', 'portOfDischarge', 'shippingBillNo', 'lutOrIgstType',
    'packingCratesJson', 'irnNo', 'ackNo', 'ackDate', 'signedQrText', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.VALVE_SERIALS]: new Set([
    'serialNo', 'prcNo', 'soNo', 'customerName', 'productName', 'valveType', 'sizeRating', 'materialGrade',
    'bodyHeatNo', 'bonnetHeatNo', 'trimHeatNo', 'chemicalSpec', 'mechanicalSpec', 'shellTestBar', 'seatTestBar',
    'airTestBar', 'holdTimeSec', 'hydroResult', 'ndtStatus', 'finalResult', 'mtcNo', 'mtcDate', 'packingNo',
    'dcNo', 'invoiceNo', 'inspectorName', 'serialMode', 'soLineKey', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.BOM_DEFINITIONS]: new Set([
    'parentItemId', 'parentItemCode', 'parentItemName', 'drawingNo', 'drawingRev', 'revisionDate',
    'bomLinesJson', 'workbenchJson', 'totalEstCost', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.CAPA_RECORDS]: new Set([
    'capaNo', 'recordType', 'complaintDate', 'customerName', 'valveSerialNo', 'prcNo', 'heatNo',
    'productName', 'returnQty', 'defectCategory', 'severity', 'containmentAction', 'rootCause5Why',
    'correctiveAction', 'preventiveAction', 'ownerName', 'targetDate', 'closedDate', 'status',
    'photoProofDataUrl', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.VENDOR_RATES]: new Set([
    'vendorName', 'processName', 'itemName', 'uom', 'contractRate', 'scrapAllowancePct',
    'validFrom', 'validTo', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.FACTORY_EXPENSES]: new Set([
    'expenseNo', 'expenseDate', 'category', 'ledgerName', 'vendorName', 'gstin', 'taxableAmount',
    'gstPercent', 'gstAmount', 'totalAmount', 'paymentMode', 'refNo', 'itcEligible', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.PAYROLL_RECORDS]: new Set([
    'recordType', 'docNo', 'monthKey', 'recordDate', 'empCode', 'employeeName', 'department',
    'presentDays', 'absentDays', 'leaveDays', 'otHours', 'basicSalary', 'otAmount', 'allowances',
    'grossSalary', 'advanceAmount', 'advanceDeducted', 'pfAmount', 'esicAmount', 'ptAmount',
    'otherDeductions', 'netPayable', 'paymentMode', 'paymentRef', 'leaveType', 'fromDate',
    'toDate', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS]: new Set([
    'recordType', 'docNo', 'entryDate', 'entryTime', 'partyName', 'vehicleNo', 'driverName',
    'driverPhone', 'lrNo', 'refDocNo', 'itemName', 'alloyGrade', 'qty', 'uom', 'grossWeightKg',
    'tareWeightKg', 'netWeightKg', 'ratePerUnit', 'totalValue', 'expectedReturnDate',
    'actualReturnDate', 'systemQty', 'physicalQty', 'varianceQty', 'approvalStatus', 'approvedBy',
    'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.TOOLING_ASSETS]: new Set([
    'assetType', 'assetCode', 'assetName', 'valveSizeRating', 'alloyGrade', 'locationType',
    'custodianVendor', 'currentShots', 'maxLifeShots', 'qty', 'uom', 'unitCost', 'machineName',
    'operatorName', 'prcNo', 'lastMaintDate', 'nextMaintDate', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS]: new Set([
    'recordType', 'docNo', 'title', 'category', 'gaugeCode', 'nablCertNo', 'agencyName',
    'lastDate', 'dueDate', 'prcNo', 'soNo', 'customerName', 'valveSerialNo', 'qapStage',
    'releaseNoteNo', 'drawingRev', 'docCategory', 'effectiveDate', 'ownerName',
    'photoProofDataUrl', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS]: new Set([
    'recordType', 'docNo', 'customerName', 'contactPerson', 'phone', 'quotationNo', 'soNo',
    'valveSerialNo', 'productName', 'stage', 'expectedValue', 'followUpDate', 'lastContactDate',
    'lostReason', 'warrantyStartDate', 'warrantyEndDate', 'serviceType', 'assignedTo',
    'serviceCost', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS]: new Set([
    'recordType', 'docNo', 'entryDate', 'chequeDate', 'chequeNo', 'bankName', 'partyName',
    'partyPan', 'voucherRefNo', 'direction', 'tdsSection', 'taxableBase', 'ratePercent',
    'amount', 'challanNo', 'clearedDate', 'status', 'remark',
  ]),
  [FIRESTORE_COLLECTIONS.IBR_MTCS]: new Set([
    'no', 'certDate', 'heatNo', 'material', 'invoiceNo', 'qty', 'used', 'description',
    'custodyLocation', 'clientLock', 'pinned', 'remarksJson', 'docsJson',
  ]),
  [FIRESTORE_COLLECTIONS.IBR_LOGS]: new Set([
    'mtcId', 'mtcNo', 'logDate', 'clientName', 'orderNo', 'srNo', 'qty', 'status',
    'sentDate', 'insDate', 'insNo', 'sourceModule', 'prcNo',
  ]),
  [FIRESTORE_COLLECTIONS.IBR_MOVES]: new Set([
    'mtcId', 'mtcNo', 'recNo', 'invoiceNo', 'clientName', 'poNo', 'poDate',
    'dispatchDate', 'returned', 'returnDate',
  ]),
  [FIRESTORE_COLLECTIONS.IBR_ORDERS]: new Set([
    'orderNo', 'srNo', 'orderDate', 'poNo', 'poDate', 'clientName', 'description',
    'qty', 'pending', 'specificClient', 'status',
  ]),
  [FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS]: new Set([
    'uid', 'deviceId', 'sessionId', 'platform', 'status', 'displayName', 'role', 'appVersion', 'lastSeen', 'clientHeartbeatMs',
  ]),
  [FIRESTORE_COLLECTIONS.SYSTEM_COUNTERS]: new Set([
    'counterType', 'prefix', 'padLength', 'lastSeq', 'updatedByName', 'overrideAuditReason', 'lastReservedRange',
  ]),
};

function sanitizePayloadForCollection(collectionName: string, raw: Record<string, unknown>): Record<string, unknown> {
  const allowed = COLLECTION_ALLOWED_KEYS[collectionName];
  const out: Record<string, unknown> = {};
  Object.entries(raw).forEach(([key, value]) => {
    if (key === 'id' || key === 'createdAt' || key === 'updatedAt' || key === 'createdBy' || key === 'memberUids' || key === 'createdAtMillis' || key === 'updatedAtMillis') {
      return;
    }
    if (allowed && !allowed.has(key)) return;
    if (value === undefined) return;
    if (STRICT_INT_FIELDS.has(key)) {
      const parsed = Number(value);
      out[key] = Number.isFinite(parsed) ? Math.trunc(parsed) : 0;
    } else if (typeof value === 'number') {
      out[key] = Number.isFinite(value) ? value : 0;
    } else if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS && key === 'feasible') {
      if (typeof value === 'boolean') {
        out[key] = value ? 'YES' : 'NO';
      } else {
        const s = String(value ?? '').trim();
        out[key] = s.toLowerCase() === 'true' ? 'YES' : s.toLowerCase() === 'false' ? 'NO' : s;
      }
    } else {
      out[key] = value;
    }
  });
  return out;
}

function formatCloudError(
  err: unknown,
  fallback: string,
  meta?: { email?: string | null; role?: string | null; databaseId?: string | null; collectionName?: string | null }
): string {
  const raw = err instanceof Error ? err.message : fallback;
  const lower = raw.toLowerCase();
  const diagParts = [
    meta?.email ? `User: ${meta.email}` : '',
    meta?.role ? `Role: ${meta.role}` : '',
    meta?.databaseId ? `DB: ${meta.databaseId}` : '',
    meta?.collectionName ? `Collection: ${meta.collectionName}` : '',
  ].filter(Boolean);
  const diagSuffix = diagParts.length > 0 ? ` [${diagParts.join(' | ')}]` : '';
  if (lower.includes('permission-denied') || lower.includes('insufficient permissions')) {
    return `Cloud write blocked (${raw})${diagSuffix}. Verify required fields & workspace role, or tap Force Re-Sync / Clear Cache.`;
  }
  if (lower.includes('unavailable') || lower.includes('network') || lower.includes('offline')) {
    return `Cloud connection unreachable (${raw})${diagSuffix}. Check internet access and try again.`;
  }
  return `${raw || fallback}${diagSuffix}`;
}

function extractItemNamesFromRecord(collectionName: string, rec: Record<string, unknown> | undefined | null): string[] {
  if (!rec) return [];
  const names = new Set<string>();
  const add = (v: unknown) => {
    const s = typeof v === 'string' ? v.trim() : '';
    if (s) names.add(s);
  };
  if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
    const st = rec as unknown as StoreTxnRecord;
    parseStoreLineItems(st).forEach((ln) => add(ln.itemName));
    add(st.itemName);
  } else if (collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS) {
    add((rec as unknown as QcRecord).productName);
  } else if (collectionName === FIRESTORE_COLLECTIONS.DISPATCHES) {
    const dsp = rec as unknown as DispatchRecord;
    parseSalesLines(dsp.itemsJson).forEach((ln) => add(ln.itemName));
    add(dsp.productName);
    add(dsp.boxDetailsText);
  }
  return Array.from(names);
}

function loadChatReadMap(): Record<string, number> {
  try {
    const raw = localStorage.getItem(CHAT_READ_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Record<string, unknown>;
      const out: Record<string, number> = {};
      Object.entries(parsed).forEach(([k, v]) => {
        if (typeof v === 'number' && Number.isFinite(v)) out[k] = v;
      });
      return out;
    }
  } catch {
    // ignore storage errors
  }
  return {};
}

function loadPrefs(): {
  themeMode: ThemeMode;
  accentPalette: AccentPalette;
  financialYear: string;
  lastAutoRolloverFy: string;
  showSampleAndDefaultLoaders: boolean;
} {
  const autoFy = computeIndianFy();
  try {
    const raw = localStorage.getItem(PREFS_KEY);
    if (raw) {
      const p = JSON.parse(raw);
      const lastRoll = p.lastAutoRolloverFy || autoFy;
      const rolledOver = lastRoll !== autoFy;
      return {
        themeMode: p.themeMode || 'LIGHT',
        accentPalette: p.accentPalette || 'ROYAL_BLUE',
        // Automatically start the new FY on April 1 rollover while preserving Masters
        financialYear: rolledOver ? autoFy : (p.financialYear || autoFy),
        lastAutoRolloverFy: autoFy,
        showSampleAndDefaultLoaders: Boolean(p.showSampleAndDefaultLoaders),
      };
    }
  } catch {
    // ignore
  }
  return {
    themeMode: 'LIGHT',
    accentPalette: 'ROYAL_BLUE',
    financialYear: autoFy,
    lastAutoRolloverFy: autoFy,
    showSampleAndDefaultLoaders: false,
  };
}

function getScopedAiPrefsKey(scope: string): string {
  const norm = normalizeUserScopeKey(scope);
  return norm ? `${AI_PREFS_SCOPED_PREFIX}${norm}` : AI_PREFS_KEY;
}

function migrateLegacyAiPrefsOnce(scope: string): void {
  const norm = normalizeUserScopeKey(scope);
  if (!norm) return;
  try {
    if (localStorage.getItem(AI_PREFS_MIGRATED_KEY) === '1') return;
    const legacyRaw = localStorage.getItem(AI_PREFS_KEY);
    if (legacyRaw) {
      const scopedKey = getScopedAiPrefsKey(norm);
      if (!localStorage.getItem(scopedKey)) {
        const parsed = JSON.parse(legacyRaw);
        if (parsed && typeof parsed.apiKey === 'string' && parsed.apiKey.trim()) {
          localStorage.setItem(scopedKey, JSON.stringify(parsed));
        }
      }
      localStorage.removeItem(AI_PREFS_KEY);
    }
    localStorage.setItem(AI_PREFS_MIGRATED_KEY, '1');
  } catch {
    // ignore storage errors
  }
}

function getElectronSecureStorage() {
  if (typeof window === 'undefined') return null;
  const sec = (window as unknown as {
    gvplDesktop?: {
      secureStorage?: {
        isAvailable: () => boolean;
        getItem: (key: string) => string;
        setItem: (key: string, value: string) => boolean;
        removeItem: (key: string) => boolean;
      };
    };
  }).gvplDesktop?.secureStorage;
  if (!sec || typeof sec.isAvailable !== 'function') return null;
  try {
    return sec.isAvailable() ? sec : null;
  } catch {
    return null;
  }
}

function loadAiPrefsForScope(scope: string): { apiKey: string; model: string; preference: AiKeyPreference } {
  const norm = normalizeUserScopeKey(scope);
  if (!norm) {
    return { apiKey: '', model: ERP_CONSTANTS.AI_MODELS[0], preference: 'AUTO' };
  }
  try {
    migrateLegacyAiPrefsOnce(norm);
    const raw = localStorage.getItem(getScopedAiPrefsKey(norm));
    const p = raw ? JSON.parse(raw) : {};
    const legacyApiKey = typeof p.apiKey === 'string' ? p.apiKey : '';
    const model = typeof p.model === 'string' && p.model ? p.model : ERP_CONSTANTS.AI_MODELS[0];
    const preference: AiKeyPreference =
      p.preference === 'PERSONAL' || p.preference === 'WORKSPACE' ? p.preference : 'AUTO';
    const sec = getElectronSecureStorage();
    if (sec) {
      const secKey = `gvpl_gemini_api_key::${norm}`;
      const storedKey = sec.getItem(secKey).trim();
      if (!storedKey && legacyApiKey.trim()) {
        sec.setItem(secKey, legacyApiKey.trim());
      }
      if (legacyApiKey) {
        try {
          localStorage.setItem(getScopedAiPrefsKey(norm), JSON.stringify({ apiKey: '', model, preference }));
        } catch {
          // ignore
        }
      }
      return { apiKey: storedKey || legacyApiKey, model, preference };
    }
    const browserSlot = `gvpl_web_sec::gemini_key::${norm}`;
    const sealed = loadWebVaultSecret(browserSlot, localStorage).trim();
    if (!sealed && legacyApiKey.trim()) {
      saveWebVaultSecret(browserSlot, legacyApiKey.trim(), localStorage);
    }
    if (legacyApiKey) {
      try {
        localStorage.setItem(getScopedAiPrefsKey(norm), JSON.stringify({ apiKey: '', model, preference }));
      } catch {
        // ignore
      }
    }
    if (raw || sealed) {
      return { apiKey: sealed || legacyApiKey, model, preference };
    }
  } catch {
    // ignore
  }
  return { apiKey: '', model: ERP_CONSTANTS.AI_MODELS[0], preference: 'AUTO' };
}

function saveAiPrefsForScope(
  scope: string,
  next: { apiKey: string; model: string; preference: AiKeyPreference }
): void {
  const norm = normalizeUserScopeKey(scope);
  if (!norm) return;
  const sec = getElectronSecureStorage();
  if (sec) {
    const secKey = `gvpl_gemini_api_key::${norm}`;
    if (next.apiKey.trim()) sec.setItem(secKey, next.apiKey.trim());
    else sec.removeItem(secKey);
  } else if (typeof localStorage !== 'undefined') {
    saveWebVaultSecret(`gvpl_web_sec::gemini_key::${norm}`, next.apiKey, localStorage);
  }
  try {
    const payload = { ...next, apiKey: '' };
    localStorage.setItem(getScopedAiPrefsKey(norm), JSON.stringify(payload));
  } catch {
    // ignore storage errors
  }
}

function loadAiPrefs(): { apiKey: string; model: string; preference: AiKeyPreference } {
  return { apiKey: '', model: ERP_CONSTANTS.AI_MODELS[0], preference: 'AUTO' };
}

const EMPTY_TOASTS: ToastMessage[] = [];
let currentToasts: ToastMessage[] = [];
const toastListeners = new Set<(next: ToastMessage[]) => void>();

function pushErpToast(text: string, tone: 'info' | 'success' | 'error' = 'info') {
  const id = Date.now() + Math.floor(Math.random() * 1000);
  currentToasts = [...currentToasts.slice(-3), { id, text, tone }];
  toastListeners.forEach((fn) => fn(currentToasts));
  window.setTimeout(() => {
    currentToasts = currentToasts.filter((t) => t.id !== id);
    toastListeners.forEach((fn) => fn(currentToasts));
  }, 3600);
}

export function useErpToasts(): ToastMessage[] {
  const [list, setList] = useState<ToastMessage[]>(() => currentToasts);
  useEffect(() => {
    toastListeners.add(setList);
    setList(currentToasts);
    return () => {
      toastListeners.delete(setList);
    };
  }, []);
  return list;
}

function parseStorageProfileDoc(
  raw: unknown,
  fallback: StorageConnectionProfile
): StorageConnectionProfile {
  if (!raw || typeof raw !== 'object') return fallback;
  const r = raw as Record<string, unknown>;
  const category: StorageDomainCategory = r.category === 'DATABASE' ? 'DATABASE' : r.category === 'FILES' ? 'FILES' : fallback.category;
  const protocol: PrivateServerProtocol =
    r.protocol === 'WEBDAV' || r.protocol === 'S3_COMPATIBLE' || r.protocol === 'SFTP_FTP_GATEWAY' || r.protocol === 'REST_API'
      ? r.protocol
      : fallback.protocol;
  const otherCloudProtocol: OtherCloudProtocol =
    r.otherCloudProtocol === 'WEBHOOK_EXTERNAL_DB' || r.otherCloudProtocol === 'SUPABASE_REST'
      ? r.otherCloudProtocol
      : fallback.otherCloudProtocol;
  const syncMode: StorageSyncMode =
    r.syncMode === 'ACTIVE_PRIMARY' || r.syncMode === 'LIVE_MIRROR' || r.syncMode === 'STANDBY'
      ? r.syncMode
      : fallback.syncMode;
  return {
    id: typeof r.id === 'string' && r.id ? r.id : fallback.id,
    category,
    label: typeof r.label === 'string' && r.label ? r.label : fallback.label,
    protocol,
    otherCloudProtocol,
    hostUrl: typeof r.hostUrl === 'string' ? r.hostUrl : fallback.hostUrl,
    port: typeof r.port === 'string' ? r.port : fallback.port,
    rootPath: typeof r.rootPath === 'string' && r.rootPath ? sanitizeRootFolder(r.rootPath) : fallback.rootPath,
    usernameOrClientId: typeof r.usernameOrClientId === 'string' ? r.usernameOrClientId : fallback.usernameOrClientId,
    bucketOrContainer: typeof r.bucketOrContainer === 'string' && r.bucketOrContainer ? r.bucketOrContainer : fallback.bucketOrContainer,
    region: typeof r.region === 'string' && r.region ? r.region : fallback.region,
    useTls: r.useTls === undefined ? fallback.useTls : Boolean(r.useTls),
    allowLanHttp: r.allowLanHttp === undefined ? fallback.allowLanHttp : Boolean(r.allowLanHttp),
    syncMode,
  };
}

function parseUniversalPublicStorageConfig(raw: Record<string, unknown> | undefined | null): UniversalStoragePublicConfig {
  const def = createDefaultPublicStorageConfig();
  if (!raw) return def;
  const activeDb: DatabaseProviderType =
    raw.activeDatabaseProvider === 'FIREBASE_CUSTOM' ||
    raw.activeDatabaseProvider === 'PRIVATE_SERVER' ||
    raw.activeDatabaseProvider === 'OTHER_CLOUD' ||
    raw.activeDatabaseProvider === 'FIREBASE_PRIMARY'
      ? raw.activeDatabaseProvider
      : def.activeDatabaseProvider;
  const activeFile: FileProviderType =
    raw.activeFileProvider === 'PRIVATE_SERVER' ||
    raw.activeFileProvider === 'OTHER_CLOUD' ||
    raw.activeFileProvider === 'GOOGLE_DRIVE'
      ? raw.activeFileProvider
      : def.activeFileProvider;
  const dbSync: StorageSyncMode =
    raw.databaseSyncMode === 'ACTIVE_PRIMARY' || raw.databaseSyncMode === 'LIVE_MIRROR' || raw.databaseSyncMode === 'STANDBY'
      ? raw.databaseSyncMode
      : def.databaseSyncMode;
  const fileSync: StorageSyncMode =
    raw.fileSyncMode === 'ACTIVE_PRIMARY' || raw.fileSyncMode === 'LIVE_MIRROR' || raw.fileSyncMode === 'STANDBY'
      ? raw.fileSyncMode
      : def.fileSyncMode;
  const mirrorTarget =
    raw.liveMirrorTarget === 'PRIVATE_SERVER' || raw.liveMirrorTarget === 'OTHER_CLOUD'
      ? raw.liveMirrorTarget
      : 'NONE';
  return {
    activeDatabaseProvider: activeDb,
    activeFileProvider: activeFile,
    databaseSyncMode: dbSync,
    fileSyncMode: fileSync,
    liveMirrorTarget: mirrorTarget,
    allowLanHttp: Boolean(raw.allowLanHttp),
    lanAllowlistHosts: Array.isArray(raw.lanAllowlistHosts)
      ? (raw.lanAllowlistHosts as unknown[]).map((x) => String(x || '').trim()).filter(Boolean).slice(0, 30)
      : [...def.lanAllowlistHosts],
    privateDatabaseProfile: parseStorageProfileDoc(raw.privateDatabaseProfile, def.privateDatabaseProfile),
    privateFilesProfile: parseStorageProfileDoc(raw.privateFilesProfile, def.privateFilesProfile),
    otherCloudDatabaseProfile: parseStorageProfileDoc(raw.otherCloudDatabaseProfile, def.otherCloudDatabaseProfile),
    otherCloudFilesProfile: parseStorageProfileDoc(raw.otherCloudFilesProfile, def.otherCloudFilesProfile),
    updatedByName: typeof raw.updatedByName === 'string' ? raw.updatedByName : '',
  };
}

function parseUniversalAdminStorageSecrets(raw: Record<string, unknown> | undefined | null): UniversalStorageAdminSecrets {
  const def = createDefaultAdminStorageSecrets();
  if (!raw) return def;
  const parseSec = (val: unknown, fb: StorageProfileSecrets): StorageProfileSecrets => {
    if (!val || typeof val !== 'object') return fb;
    const v = val as Record<string, unknown>;
    return {
      passwordOrToken: typeof v.passwordOrToken === 'string' ? v.passwordOrToken : fb.passwordOrToken,
      secretAccessKey: typeof v.secretAccessKey === 'string' ? v.secretAccessKey : fb.secretAccessKey,
      customHeadersJson: typeof v.customHeadersJson === 'string' && v.customHeadersJson.trim() ? v.customHeadersJson : '{}',
    };
  };
  return {
    privateDatabaseSecrets: parseSec(raw.privateDatabaseSecrets, def.privateDatabaseSecrets),
    privateFilesSecrets: parseSec(raw.privateFilesSecrets, def.privateFilesSecrets),
    otherCloudDatabaseSecrets: parseSec(raw.otherCloudDatabaseSecrets, def.otherCloudDatabaseSecrets),
    otherCloudFilesSecrets: parseSec(raw.otherCloudFilesSecrets, def.otherCloudFilesSecrets),
    updatedByName: typeof raw.updatedByName === 'string' ? raw.updatedByName : '',
  };
}

export const ErpProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const initialPrefs = useMemo(loadPrefs, []);
  const initialAiPrefs = useMemo(loadAiPrefs, []);
  const currentIndianFy = useMemo(() => computeIndianFy(), []);
  const [firebaseConfig, setFirebaseConfig] = useState<FirebaseWebConfig | null>(() => resolveActiveFirebaseConfig());
  const [handles, setHandles] = useState<FirebaseHandles | null>(null);
  const [user, setUser] = useState<User | null>(null);
  const [driveSession, setDriveSession] = useState<GoogleDriveTokenSession | null>(() => getStoredGoogleDriveToken());
  const [driveLink, setDriveLink] = useState<GoogleDriveLinkState | null>(() => getSavedGoogleDriveLink());
  const [accessStatus, setAccessStatus] = useState<AccessStatus>(() =>
    resolveActiveFirebaseConfig() ? 'LOADING' : 'CONFIG_REQUIRED'
  );
  const [authError, setAuthError] = useState<string | null>(null);

  const [destination, setDestinationRaw] = useState<ErpDestination>('DASHBOARD');
  const [itemSubSection, setItemSubSection] = useState<ItemMasterSection>('FINISH_GOODS');
  const [userSubSection, setUserSubSection] = useState<UserMasterSection>('USER_MASTER');
  const [purchaseSubSection, setPurchaseSubSection] = useState<PurchaseSection>('PURCHASE_ORDER');
  const [storeSubSection, setStoreSubSection] = useState<StoreSection>('GRN');
  const [productionSubSection, setProductionSubSection] = useState<ProductionSection>('SOP_DESK');
  const [salesSubSection, setSalesSubSection] = useState<SalesSection>('ENQUIRY');
  const [packingDispatchSubSection, setPackingDispatchSubSection] = useState<PackingDispatchSection>('QUEUE');
  const [qualitySubSection, setQualitySubSection] = useState<QualitySectionKey>('INWARD_QC');
  const [pendingIbrPrefill, setPendingIbrPrefill] = useState<IbrPrefillDraft | null>(null);
  const [permissionTargetKey, setPermissionTargetKey] = useState<string>('');

  const setDestination = useCallback((d: ErpDestination) => {
    setDestinationRaw(d);
    if (d === 'OUTSOURCE') {
      setProductionSubSection('OUTSOURCE');
    }
  }, []);
  const [pendingReturnContext, setPendingReturnContext] = useState<ReturnJumpContext | null>(null);
  const [financialYear, setFinancialYear] = useState<string>(initialPrefs.financialYear);
  const [themeMode, setThemeMode] = useState<ThemeMode>(initialPrefs.themeMode);
  const [accentPalette, setAccentPalette] = useState<AccentPalette>(initialPrefs.accentPalette);
  const [showSampleAndDefaultLoaders, setShowSampleAndDefaultLoaders] = useState<boolean>(
    initialPrefs.showSampleAndDefaultLoaders
  );
  const [webAppSettings, setWebAppSettings] = useState<WebAppSettings>(() => loadWebAppSettings());
  const [isPinLocked, setIsPinLocked] = useState<boolean>(() => {
    const s = loadWebAppSettings();
    return Boolean(s.pinLockEnabled && s.pinHash);
  });
  const hiddenAtRef = useRef<number>(0);
  const [pinVerifyState, setPinVerifyState] = useState<{
    title: string;
    description: string;
    action: () => void;
  } | null>(null);

  const updateWebAppSettings = useCallback(
    (patchOrUpdater: Partial<WebAppSettings> | ((prev: WebAppSettings) => WebAppSettings)) => {
      setWebAppSettings((prev) => {
        const next =
          typeof patchOrUpdater === 'function' ? patchOrUpdater(prev) : { ...prev, ...patchOrUpdater };
        saveWebAppSettings(next);
        return next;
      });
    },
    []
  );

  const resetWebAppSettingsCategory = useCallback((category: SettingsResetCategory) => {
    setWebAppSettings((prev) => {
      const next = resetWebSettingsCategory(prev, category);
      saveWebAppSettings(next);
      return next;
    });
  }, []);

  const lockAppNow = useCallback(() => {
    if (webAppSettings.pinLockEnabled && webAppSettings.pinHash) {
      setIsPinLocked(true);
    }
  }, [webAppSettings.pinLockEnabled, webAppSettings.pinHash]);

  const unlockApp = useCallback(() => {
    hiddenAtRef.current = 0;
    setIsPinLocked(false);
  }, []);

  const verifyPinOrRun = useCallback(
    (title: string, description: string, action: () => void) => {
      if (webAppSettings.pinLockEnabled && webAppSettings.pinHash) {
        setPinVerifyState({ title, description, action });
      } else {
        action();
      }
    },
    [webAppSettings.pinLockEnabled, webAppSettings.pinHash]
  );

  const [pendingDeletes, setPendingDeletes] = useState<PendingDeleteNotice[]>([]);
  const pendingDeleteTimersRef = useRef<Map<string, { timerId: number; label: string; commitFn: () => Promise<void> }>>(new Map());
  const [confirmState, setConfirmState] = useState<ConfirmRequestOptions | null>(null);
  const confirmResolverRef = useRef<((confirmed: boolean) => void) | null>(null);

  const confirmAction = useCallback((options: ConfirmRequestOptions): Promise<boolean> => {
    if (confirmResolverRef.current) {
      confirmResolverRef.current(false);
    }
    setConfirmState(options);
    return new Promise<boolean>((resolve) => {
      confirmResolverRef.current = resolve;
    });
  }, []);

  const resolveConfirmDialog = useCallback((confirmed: boolean) => {
    setConfirmState(null);
    const resolver = confirmResolverRef.current;
    confirmResolverRef.current = null;
    if (resolver) resolver(confirmed);
  }, []);

  const [personalAiKey, setPersonalAiKey] = useState<string>(initialAiPrefs.apiKey);
  const [personalAiModel, setPersonalAiModel] = useState<string>(initialAiPrefs.model);
  const [aiKeyPreference, setAiKeyPreference] = useState<AiKeyPreference>(initialAiPrefs.preference);
  const activeAiScopeRef = useRef<string>('');
  const [sharedAiConfig, setSharedAiConfig] = useState<SharedAiConfig | null>(null);
  const [adminSharedAiKey, setAdminSharedAiKey] = useState<string>('');
  const [universalStorageConfig, setUniversalStorageConfig] = useState<UniversalStoragePublicConfig>(() =>
    createDefaultPublicStorageConfig()
  );
  const universalStorageConfigRef = useRef<UniversalStoragePublicConfig>(universalStorageConfig);
  useEffect(() => {
    universalStorageConfigRef.current = universalStorageConfig;
  }, [universalStorageConfig]);

  const [universalStorageSecrets, setUniversalStorageSecrets] = useState<UniversalStorageAdminSecrets>(() =>
    createDefaultAdminStorageSecrets()
  );
  const universalStorageSecretsRef = useRef<UniversalStorageAdminSecrets>(universalStorageSecrets);
  useEffect(() => {
    universalStorageSecretsRef.current = universalStorageSecrets;
  }, [universalStorageSecrets]);

  const [storageConnectionResults, setStorageConnectionResults] = useState<Record<string, ConnectionTestResult>>({});
  const [testingStorageProfileId, setTestingStorageProfileId] = useState<string | null>(null);
  const [switchingStorageProvider, setSwitchingStorageProvider] = useState(false);
  const switchingStorageRef = useRef(false);
  const [storageLastDiagnostic, setStorageLastDiagnostic] = useState<StorageDiagnosticError | null>(null);
  const lastFailedStorageRetryRef = useRef<(() => Promise<unknown>) | null>(null);
  const hasLoadedCachedConfigRef = useRef(false);
  const hasCloudPublicSnapshotRef = useRef(false);
  const hasLoadedCachedSecretsRef = useRef(false);
  const hasCloudSecretsSnapshotRef = useRef(false);

  const clearStorageDiagnostic = useCallback(() => {
    setStorageLastDiagnostic(null);
  }, []);

  const retryLastStorageOperation = useCallback(() => {
    const retryFn = lastFailedStorageRetryRef.current;
    if (!retryFn) return;
    setStorageLastDiagnostic(null);
    void retryFn().catch(() => {});
  }, []);

  const [liveMirrorStatus, setLiveMirrorStatus] = useState<LiveMirrorStatus>({
    pendingCount: 0,
    lastMirrorAt: '',
    lastMirrorOk: true,
    lastMessage: 'Live Mirror idle',
  });
  const [universalTransferProgress, setUniversalTransferProgress] = useState<StorageTransferProgress | null>(null);
  const [offlineQueueItems, setOfflineQueueItems] = useState<OfflineStorageQueueItem[]>([]);
  const offlineQueueRef = useRef<OfflineStorageQueueItem[]>([]);
  useEffect(() => {
    offlineQueueRef.current = offlineQueueItems;
  }, [offlineQueueItems]);
  const [offlineQueueSyncing, setOfflineQueueSyncing] = useState(false);
  const offlineQueueSyncingRef = useRef(false);
  const [migrationCheckpoint, setMigrationCheckpoint] = useState<MigrationCheckpoint | null>(() =>
    getMigrationCheckpointWeb()
  );
  const [migrationIntegrityReport, setMigrationIntegrityReport] = useState<MigrationIntegrityReport | null>(null);
  const [localStorageActivities, setLocalStorageActivities] = useState<StorageActivityEntry[]>(() =>
    getLocalStorageActivitiesWeb()
  );
  useEffect(() => {
    let active = true;
    void getOfflineQueueItemsWeb().then((items) => {
      if (active) setOfflineQueueItems(items);
    });
    void loadCachedStorageConfigWeb().then((cachedCfg) => {
      if (!active || !cachedCfg || hasCloudPublicSnapshotRef.current) return;
      hasLoadedCachedConfigRef.current = true;
      setUniversalStorageConfig(cachedCfg);
    });
    return () => {
      active = false;
    };
  }, []);
  const [autoFixOpen, setAutoFixOpen] = useState(false);
  const [screenCopilotOpen, setScreenCopilotOpen] = useState(false);
  const toggleScreenCopilot = useCallback(() => setScreenCopilotOpen((prev) => !prev), []);
  const [explainGuideOpen, setExplainGuideOpen] = useState(false);
  const [pendingCopilotPrompt, setPendingCopilotPrompt] = useState<string | null>(null);
  const askDostOnScreen = useCallback((promptText: string) => {
    setPendingCopilotPrompt(promptText);
    setScreenCopilotOpen(true);
  }, []);
  const [lastAutoFixUndo, setLastAutoFixUndo] = useState<AutoFixUndoEntry | null>(null);
  const [agentDraftAction, setAgentDraftAction] = useState<{ type: string; payload: Record<string, unknown> } | null>(null);
  const [pendingIndentPrefill, setPendingIndentPrefill] = useState<IndentPrefillDraft | null>(null);
  const [pendingSalesPrefill, setPendingSalesPrefill] = useState<SalesPrefillDraft | null>(null);
  const [pendingPrcPrefill, setPendingPrcPrefill] = useState<PrcPrefillDraft | null>(null);
  const [deleteBlocker, setDeleteBlocker] = useState<{
    open: boolean;
    mode?: 'DELETE' | 'REVERSE';
    collectionName: string;
    id: string;
    moduleLabel: string;
    docRefLabel: string;
    targetLabel: string;
    links: LinkedRecordRef[];
    onCommit?: () => Promise<void>;
  }>({
    open: false,
    mode: 'DELETE',
    collectionName: '',
    id: '',
    moduleLabel: '',
    docRefLabel: '',
    targetLabel: '',
    links: [],
  });

  const [syncErrors, setSyncErrors] = useState<Record<string, string>>({});
  const syncErrorsRef = useRef<Record<string, string>>({});
  syncErrorsRef.current = syncErrors;
  const [pendingWriteCollections, setPendingWriteCollections] = useState<Record<string, number>>({});
  const [fromCacheCollections, setFromCacheCollections] = useState<Record<string, boolean>>({});
  const [sanitizedCollections, setSanitizedCollections] = useState<Record<string, number>>({});
  const [lastSyncedAt, setLastSyncedAt] = useState<string | null>(null);
  const [lastServerSyncAt, setLastServerSyncAt] = useState<string | null>(null);
  const [isForceSyncing, setIsForceSyncing] = useState(false);
  const [isDeviceOffline, setIsDeviceOffline] = useState(() =>
    typeof navigator !== 'undefined' ? !navigator.onLine : false
  );
  const [offlineGraceElapsed, setOfflineGraceElapsed] = useState(() =>
    typeof navigator !== 'undefined' ? !navigator.onLine : false
  );
  const forceResyncInFlightRef = useRef(false);
  const lastResumeSyncAtRef = useRef<number>(0);
  const fyUserSelectedRef = useRef<boolean>(false);
  const autoRolledTargetFyRef = useRef<string | null>(null);
  const resyncAllRef = useRef<(manual?: boolean) => Promise<void>>(async () => {});
  const collectionsWithoutUpdatedAtRef = useRef<Set<string>>(new Set());
  const updatedAtProbeAttemptedRef = useRef<Set<string>>(new Set());
  const offlineGraceTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [selfHealActivity, setSelfHealActivity] = useState<SelfHealActivityEntry[]>([]);
  const [isSelfHealing, setIsSelfHealing] = useState(false);
  const [lastSelfHealSummary, setLastSelfHealSummary] = useState<string | null>(null);
  const [legacyPatchVersion, setLegacyPatchVersion] = useState(0);
  const selfHealInFlightRef = useRef(false);
  const lastAutoHealSweepAtRef = useRef<number>(0);
  const legacyPatchQueueRef = useRef<Map<string, QueuedLegacySchemaPatch>>(new Map());
  const listenerReattachRef = useRef<Record<string, () => void>>({});
  const collectionUnsubRef = useRef<Record<string, Unsubscribe>>({});
  const [chatReadMap, setChatReadMap] = useState<Record<string, number>>(loadChatReadMap);

  const [workspace, setWorkspace] = useState<WorkspaceMeta | null>(null);
  const [members, setMembers] = useState<WorkspaceMember[]>([]);
  const [rawPresenceSessions, setRawPresenceSessions] = useState<PresenceSessionRecord[]>([]);
  const [rawSystemCounters, setRawSystemCounters] = useState<SystemCounterRecord[]>([]);
  const [presenceClockMs, setPresenceClockMs] = useState<number>(() => Date.now());
  const [companyInfo, setCompanyInfo] = useState<CompanyInfo | null>(null);
  const [rawConfigMasters, setRawConfigMasters] = useState<ConfigMasterRecord[]>([]);
  const [rawEmployees, setRawEmployees] = useState<EmployeeRecord[]>([]);
  const [rawParties, setRawParties] = useState<PartyRecord[]>([]);
  const [rawItems, setRawItems] = useState<ItemRecord[]>([]);
  const [rawPurchaseDocs, setRawPurchaseDocs] = useState<PurchaseDocRecord[]>([]);
  const [rawStoreTxns, setRawStoreTxns] = useState<StoreTxnRecord[]>([]);
  const [rawPrcOrders, setRawPrcOrders] = useState<PrcRecord[]>([]);
  const [rawProcessLogs, setRawProcessLogs] = useState<ProcessLogRecord[]>([]);
  const [rawOutsourceChallans, setRawOutsourceChallans] = useState<OutsourceChallanRecord[]>([]);
  const [rawQcRecords, setRawQcRecords] = useState<QcRecord[]>([]);
  const [rawSalesDocs, setRawSalesDocs] = useState<SalesDocRecord[]>([]);
  const [rawDispatchRecords, setRawDispatchRecords] = useState<DispatchRecord[]>([]);
  const [rawShiftAttendance, setRawShiftAttendance] = useState<ShiftAttendanceRecord[]>([]);
  const [rawMachineDowntime, setRawMachineDowntime] = useState<MachineDowntimeRecord[]>([]);
  const [rawAuditLogs, setRawAuditLogs] = useState<AuditLogRecord[]>([]);
  const [rawTeamMessages, setRawTeamMessages] = useState<TeamMessageRecord[]>([]);
  const [rawFinanceVouchers, setRawFinanceVouchers] = useState<FinanceVoucherRecord[]>([]);
  const [rawValveSerials, setRawValveSerials] = useState<ValveSerialRecord[]>([]);
  const [rawBomDefinitions, setRawBomDefinitions] = useState<BomDefinitionRecord[]>([]);
  const [rawCapaRecords, setRawCapaRecords] = useState<CapaRecord[]>([]);
  const [rawVendorRates, setRawVendorRates] = useState<VendorRateRecord[]>([]);
  const [rawFactoryExpenses, setRawFactoryExpenses] = useState<FactoryExpenseRecord[]>([]);
  const [rawPayrollRecords, setRawPayrollRecords] = useState<PayrollRecord[]>([]);
  const [rawGateAndAuditRecords, setRawGateAndAuditRecords] = useState<GateAndAuditRecord[]>([]);
  const [rawToolingAssets, setRawToolingAssets] = useState<ToolingAssetRecord[]>([]);
  const [rawQaComplianceRecords, setRawQaComplianceRecords] = useState<QaComplianceRecord[]>([]);
  const [rawCrmServiceRecords, setRawCrmServiceRecords] = useState<CrmServiceRecord[]>([]);
  const [rawBankingComplianceRecords, setRawBankingComplianceRecords] = useState<BankingComplianceRecord[]>([]);
  const [rawIbrMtcs, setRawIbrMtcs] = useState<IbrMtcRecord[]>([]);
  const [rawIbrLogs, setRawIbrLogs] = useState<IbrLogRecord[]>([]);
  const [rawIbrMoves, setRawIbrMoves] = useState<IbrMoveRecord[]>([]);
  const [rawIbrOrders, setRawIbrOrders] = useState<IbrOrderRecord[]>([]);
  const [rawAiLearningRules, setRawAiLearningRules] = useState<AiLearningRuleRecord[]>(() => loadCachedLearningRules());
  const [commandPaletteOpen, setCommandPaletteOpen] = useState(false);

  const unsubsRef = useRef<Unsubscribe[]>([]);
  const bootstrappedUidRef = useRef<string | null>(null);
  const lastSyncUiUpdateRef = useRef<number>(0);
  const lastPresenceWriteRef = useRef<number>(0);
  const lastPresenceOnlineRef = useRef<boolean | null>(null);
  const presenceDeviceIdRef = useRef<string>(getOrCreatePresenceDeviceId());
  const presenceSessionIdRef = useRef<string>(getOrCreatePresenceSessionId());
  const presenceDocCreatedRef = useRef<boolean>(false);
  const latestIdTokenRef = useRef<string>('');
  const [globalRollup, setGlobalRollup] = useState<ErpRollupRecord | null>(null);
  const globalRollupRef = useRef<ErpRollupRecord | null>(null);
  const rollupDocExistsRef = useRef<boolean>(false);
  const [collectionWindowMeta, setCollectionWindowMeta] = useState<Record<string, CollectionWindowMeta>>({});
  const collectionLiveTailRef = useRef<Record<string, Array<{ id: string }>>>({});
  const collectionPagedHistoryRef = useRef<Record<string, Array<{ id: string }>>>({});
  const collectionCursorRef = useRef<Record<string, QueryDocumentSnapshot<DocumentData> | null>>({});
  const collectionHasMoreRef = useRef<Record<string, boolean>>({});
  const collectionLoadingMoreRef = useRef<Record<string, boolean>>({});
  const collectionSearchingCloudRef = useRef<Record<string, boolean>>({});
  const collectionCloudSearchQueryRef = useRef<Record<string, string>>({});
  const collectionServerCountRef = useRef<Record<string, number>>({});
  const serverCountRequestedRef = useRef<Set<string>>(new Set());
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const collectionSetterRef = useRef<Record<string, React.Dispatch<React.SetStateAction<any[]>>>>({});
  const collectionMapperRef = useRef<
    Record<string, ((id: string, data: Record<string, unknown>) => unknown) | undefined>
  >({});
  const rawItemsRef = useRef<ItemRecord[]>(rawItems);
  const rawPurchaseDocsRef = useRef<PurchaseDocRecord[]>(rawPurchaseDocs);
  const rawStoreTxnsRef = useRef<StoreTxnRecord[]>(rawStoreTxns);
  const rawPrcOrdersRef = useRef<PrcRecord[]>(rawPrcOrders);
  const rawQcRecordsRef = useRef<QcRecord[]>(rawQcRecords);
  const rawSalesDocsRef = useRef<SalesDocRecord[]>(rawSalesDocs);
  const rawDispatchRecordsRef = useRef<DispatchRecord[]>(rawDispatchRecords);
  rawItemsRef.current = rawItems;
  rawPurchaseDocsRef.current = rawPurchaseDocs;
  rawStoreTxnsRef.current = rawStoreTxns;
  rawPrcOrdersRef.current = rawPrcOrders;
  rawQcRecordsRef.current = rawQcRecords;
  rawSalesDocsRef.current = rawSalesDocs;
  rawDispatchRecordsRef.current = rawDispatchRecords;

  const notify = useCallback((text: string, tone: 'info' | 'success' | 'error' = 'info') => {
    pushErpToast(text, tone);
  }, []);

  const setFinancialYearUser = useCallback((fy: string) => {
    const cleanFy = fy.trim();
    if (!cleanFy) return;
    fyUserSelectedRef.current = true;
    setFinancialYear(cleanFy);
  }, []);

  const requestFinancialYearChange = useCallback(
    async (targetFy: string): Promise<boolean> => {
      const cleanFy = targetFy.trim();
      if (!cleanFy || cleanFy === financialYear) return false;
      const calFy = computeIndianFy();
      const extraNote =
        cleanFy !== calFy
          ? `\n\nNote: FY ${cleanFy} is not the current Financial Year (FY ${calFy}).`
          : '';
      const ok = await confirmAction({
        title: 'Change Financial Year?',
        message: `Do you want to change Financial Year from FY ${financialYear} to FY ${cleanFy}?\nTransactions will filter to FY ${cleanFy} while Masters and Stock remain persistent.${extraNote}`,
        confirmLabel: 'Yes, Change FY',
        cancelLabel: 'No, Stay',
        tone: cleanFy !== calFy ? 'warning' : 'primary',
      });
      if (!ok) return false;
      fyUserSelectedRef.current = true;
      setFinancialYear(cleanFy);
      notify(`Switched view to FY ${cleanFy} (Masters & Stock remain safe).`, 'info');
      return true;
    },
    [financialYear, confirmAction, notify]
  );

  const flushPendingDeletes = useCallback(() => {
    const entries = Array.from(pendingDeleteTimersRef.current.values());
    pendingDeleteTimersRef.current.clear();
    entries.forEach((entry) => {
      window.clearTimeout(entry.timerId);
      void entry.commitFn();
    });
    setPendingDeletes([]);
  }, []);

  useEffect(() => {
    const onBeforeUnload = () => flushPendingDeletes();
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => {
      window.removeEventListener('beforeunload', onBeforeUnload);
      flushPendingDeletes();
    };
  }, [flushPendingDeletes]);

  // Persist & apply theme/palette/FY/display settings to root HTML element
  useEffect(() => {
    localStorage.setItem(
      PREFS_KEY,
      JSON.stringify({
        themeMode,
        accentPalette,
        financialYear,
        lastAutoRolloverFy: currentIndianFy,
        showSampleAndDefaultLoaders,
      })
    );
    applyWebDisplaySettingsToDom(webAppSettings, themeMode, accentPalette);
    if (themeMode !== 'SYSTEM' || typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const onSchemeChange = () => applyWebDisplaySettingsToDom(webAppSettings, themeMode, accentPalette);
    mq.addEventListener?.('change', onSchemeChange);
    return () => mq.removeEventListener?.('change', onSchemeChange);
  }, [themeMode, accentPalette, financialYear, currentIndianFy, showSampleAndDefaultLoaders, webAppSettings]);

  // Auto-lock App Lock PIN when browser tab returns from background after timeout
  useEffect(() => {
    if (typeof document === 'undefined') return;
    const onVis = () => {
      if (document.hidden) {
        hiddenAtRef.current = Date.now();
      } else if (hiddenAtRef.current > 0) {
        const elapsed = Date.now() - hiddenAtRef.current;
        if (
          shouldAutoLockOnResume(
            webAppSettings.pinLockEnabled,
            webAppSettings.pinHash,
            webAppSettings.autoLockMinutes,
            elapsed
          )
        ) {
          setIsPinLocked(true);
        }
        hiddenAtRef.current = 0;
      }
    };
    document.addEventListener('visibilitychange', onVis);
    return () => document.removeEventListener('visibilitychange', onVis);
  }, [webAppSettings.pinLockEnabled, webAppSettings.pinHash, webAppSettings.autoLockMinutes]);

  // Per-user AI prefs are persisted explicitly in setPersonalAiSettings / clearPersonalAiKey
  // and reloaded on auth user transitions so signing out never overwrites a user's stored key.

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
    bootstrappedUidRef.current = null;
    unsubsRef.current.forEach((u) => {
      try {
        u();
      } catch {
        // ignore
      }
    });
    unsubsRef.current = [];
    collectionLiveTailRef.current = {};
    collectionPagedHistoryRef.current = {};
    collectionCursorRef.current = {};
    collectionHasMoreRef.current = {};
    collectionLoadingMoreRef.current = {};
    collectionSearchingCloudRef.current = {};
    collectionCloudSearchQueryRef.current = {};
    collectionServerCountRef.current = {};
    serverCountRequestedRef.current = new Set();
    collectionSetterRef.current = {};
    collectionMapperRef.current = {};
    globalRollupRef.current = null;
    rollupDocExistsRef.current = false;
    presenceDocCreatedRef.current = false;
    latestIdTokenRef.current = '';
    setRawPresenceSessions([]);
    setRawSystemCounters([]);
    setGlobalRollup(null);
    setCollectionWindowMeta({});
  };

  const wsDoc = (db: Firestore) => doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID);
  const wsCol = (db: Firestore, name: string) => collection(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, name);

  const isBootstrappedAdminUser = (u: User | null) =>
    Boolean(u && u.emailVerified && u.email?.toLowerCase() === ERP_CONSTANTS.BOOTSTRAPPED_ADMIN_EMAIL);

  const bootstrapAndSubscribe = async (h: FirebaseHandles, u: User, force = false) => {
    if (!force && bootstrappedUidRef.current === u.uid && unsubsRef.current.length > 0) {
      return;
    }
    clearListeners();
    bootstrappedUidRef.current = u.uid;
    setAuthError(null);
    const db = h.db;
    const isBootAdmin = isBootstrappedAdminUser(u);

    try {
      // Ensure workspace meta exists for admin and includes admin UID in memberUids
      if (isBootAdmin) {
        const wSnap = await getDoc(wsDoc(db));
        if (!wSnap.exists()) {
          await setDoc(wsDoc(db), {
            name: 'Ghanshyam Valves Private Limited',
            companyCode: 'GVPL',
            financialYear: computeIndianFy(),
            ownerUid: u.uid,
            memberUids: [u.uid],
            seeded: false,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        } else {
          const existingUids = (wSnap.data()?.memberUids as string[] | undefined) || [];
          if (!existingUids.includes(u.uid)) {
            await updateDoc(wsDoc(db), {
              memberUids: Array.from(new Set([...existingUids, u.uid])),
              updatedAt: serverTimestamp(),
            });
          }
        }
      }

      // Check or create member document
      const myMemberRef = doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.MEMBERS, u.uid);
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
          lastPresenceWriteRef.current = Date.now();
          lastPresenceOnlineRef.current = true;
          await updateDoc(myMemberRef, {
            online: true,
            lastSeenText: nowDisplayTime(),
            updatedAt: serverTimestamp(),
          });
        } catch {
          // ignore non-critical presence update failure
        }
      }

      setSyncErrors({});
      setPendingWriteCollections({});
      setFromCacheCollections({});
      setSanitizedCollections({});
      setAccessStatus('ACTIVE');

      const recordSyncOk = (key: string, pendingCount = 0, fromCache = false) => {
        const now = Date.now();
        if (now - lastSyncUiUpdateRef.current >= 2000) {
          lastSyncUiUpdateRef.current = now;
          const ts = nowDisplayTime();
          setLastSyncedAt(ts);
          if (!fromCache && pendingCount === 0) {
            setLastServerSyncAt(ts);
          }
        }
        setFromCacheCollections((prev) => {
          if (!fromCache && !(key in prev)) return prev;
          if (!fromCache) {
            const next = { ...prev };
            delete next[key];
            return next;
          }
          if (prev[key] === true) return prev;
          return { ...prev, [key]: true };
        });
        setPendingWriteCollections((prev) => {
          if (pendingCount <= 0 && !(key in prev)) return prev;
          if (pendingCount <= 0) {
            const next = { ...prev };
            delete next[key];
            return next;
          }
          if (prev[key] === pendingCount) return prev;
          return { ...prev, [key]: pendingCount };
        });
        setSyncErrors((prev) => {
          if (!(key in prev)) return prev;
          const next = { ...prev };
          delete next[key];
          return next;
        });
      };

      const recordSyncErr = (key: string, err: { message?: string }) => {
        const msg = err?.message || 'Firestore listener error';
        console.warn(`[GVPL Sync] ${key}:`, msg);
        setSyncErrors((prev) => ({ ...prev, [key]: msg }));
      };

      // Subscribe to workspace meta
      unsubsRef.current.push(
        onSnapshot(
          wsDoc(db),
          { includeMetadataChanges: true },
          (snap) => {
            if (snap.exists()) setWorkspace({ id: snap.id, ...(snap.data() as Omit<WorkspaceMeta, 'id'>) });
            recordSyncOk('workspace', snap.metadata.hasPendingWrites ? 1 : 0, snap.metadata.fromCache);
          },
          (err) => recordSyncErr('workspace', err)
        )
      );

      // Members subscription (all active workspace members are permitted to list workspace members)
      unsubsRef.current.push(
        onSnapshot(
          wsCol(db, FIRESTORE_COLLECTIONS.MEMBERS),
          { includeMetadataChanges: true },
          (snap) => {
            const list = snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<WorkspaceMember, 'id'>) }));
            setMembers(list);
            const pCount = snap.docs.filter((d) => d.metadata.hasPendingWrites).length;
            recordSyncOk(
              FIRESTORE_COLLECTIONS.MEMBERS,
              pCount || (snap.metadata.hasPendingWrites ? 1 : 0),
              snap.metadata.fromCache
            );
          },
          (err) => recordSyncErr(FIRESTORE_COLLECTIONS.MEMBERS, err)
        )
      );

      const updateWindowMetaEntry = (colName: string, mergedLen: number, memoryCapped: boolean) => {
        const liveLen = (collectionLiveTailRef.current[colName] || []).length;
        const pagedLen = (collectionPagedHistoryRef.current[colName] || []).length;
        const exactCount = collectionServerCountRef.current[colName] ?? null;
        const total = effectiveTotalCount(colName, mergedLen, globalRollupRef.current, exactCount);
        const hasMore = Boolean(collectionHasMoreRef.current[colName]);
        const nextEntry: CollectionWindowMeta = {
          collectionName: colName,
          liveLoadedCount: liveLen,
          pagedExtraCount: pagedLen,
          totalServerCount: total,
          hasMore,
          isLoadingMore: Boolean(collectionLoadingMoreRef.current[colName]),
          isSearchingCloud: Boolean(collectionSearchingCloudRef.current[colName]),
          cloudSearchQuery: collectionCloudSearchQueryRef.current[colName] || '',
          memoryCapped,
        };
        setCollectionWindowMeta((prev) => ({ ...prev, [colName]: nextEntry }));
      };

      const emitMergedCollection = <T extends { id: string }>(
        colName: string,
        setter?: React.Dispatch<React.SetStateAction<T[]>>
      ) => {
        const live = (collectionLiveTailRef.current[colName] || []) as T[];
        const paged = (collectionPagedHistoryRef.current[colName] || []) as T[];
        const { rows, memoryCapped } = mergeBoundedWindow(
          live,
          paged,
          (item) => item.id,
          HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION
        );
        const targetSetter = setter || (collectionSetterRef.current[colName] as React.Dispatch<React.SetStateAction<T[]>> | undefined);
        if (targetSetter) targetSetter(rows);
        updateWindowMetaEntry(colName, rows.length, memoryCapped);
      };

      // Subscribe to atomic Hyper-Scale Global Rollup Counters
      unsubsRef.current.push(
        onSnapshot(
          doc(wsCol(db, 'erp_rollups'), 'global_counters'),
          { includeMetadataChanges: true },
          (snap) => {
            if (snap.exists()) {
              rollupDocExistsRef.current = true;
              const raw = (snap.data() || {}) as Record<string, unknown>;
              const rollup: ErpRollupRecord = {
                id: snap.id,
                rollupScope: typeof raw.rollupScope === 'string' ? raw.rollupScope : 'GLOBAL',
                counts: (raw.counts && typeof raw.counts === 'object' ? raw.counts : {}) as Record<string, number>,
                sums: (raw.sums && typeof raw.sums === 'object' ? raw.sums : {}) as Record<string, number>,
                lastBackfillAt: typeof raw.lastBackfillAt === 'string' ? raw.lastBackfillAt : undefined,
              };
              globalRollupRef.current = rollup;
              setGlobalRollup(rollup);
            } else {
              rollupDocExistsRef.current = false;
              globalRollupRef.current = null;
              setGlobalRollup(null);
            }
          },
          () => {
            // Rollup counters are additive optimization; never break core sync on rules lag
          }
        )
      );

      // Helper for workspace subcollections: bounded real-time live window + cursor pagination + per-doc fault isolation
      const bindCollection = <T extends { id: string }>(
        colName: string,
        setter: React.Dispatch<React.SetStateAction<T[]>>,
        mapper?: (id: string, data: Record<string, unknown>) => T
      ) => {
        collectionSetterRef.current[colName] = setter;
        collectionMapperRef.current[colName] = mapper as ((id: string, data: Record<string, unknown>) => unknown) | undefined;
        const winLimit = liveWindowLimitFor(colName);
        const attachColListener = (useOrderBy: boolean) => {
          collectionUnsubRef.current[colName]?.();
          const colQ = useOrderBy
            ? query(wsCol(db, colName), orderBy('updatedAt', 'desc'), limit(winLimit))
            : query(wsCol(db, colName), limit(winLimit));

          const unsub = onSnapshot(
            colQ,
            { includeMetadataChanges: true },
            (snap) => {
              let fixedCount = 0;
              let pendingCount = 0;
              let legacyQueueMutated = false;
              const normalized: T[] = [];
              const supportsUpdatedAt = supportsSingleFieldOrderByUpdatedAt(colName);
              for (const d of snap.docs) {
                try {
                  if (d.metadata.hasPendingWrites) pendingCount += 1;
                  const rawData = (d.data() || {}) as Record<string, unknown>;
                  const { doc: sanitized, hadFixes } = sanitizeFirestoreDoc<T>(colName, d.id, rawData);
                  if (hadFixes) fixedCount += 1;
                  const patchKey = `${colName}:${d.id}`;
                  const legacyPatch = extractLegacySchemaPatch(
                    colName,
                    d.id,
                    rawData,
                    sanitized as unknown as Record<string, unknown>,
                    hadFixes,
                    supportsUpdatedAt
                  );
                  if (legacyPatch) {
                    const prev = legacyPatchQueueRef.current.get(patchKey);
                    if (!prev || prev.reason !== legacyPatch.reason) {
                      legacyPatchQueueRef.current.set(patchKey, legacyPatch);
                      legacyQueueMutated = true;
                    }
                  } else if (legacyPatchQueueRef.current.delete(patchKey)) {
                    legacyQueueMutated = true;
                  }
                  if (!mapper) {
                    normalized.push(sanitized);
                  } else {
                    const mapped = mapper(d.id, sanitized as unknown as Record<string, unknown>);
                    normalized.push({ ...sanitized, ...mapped });
                  }
                } catch (docErr) {
                  fixedCount += 1;
                  console.warn(`[GVPL Sync] Skipped malformed doc ${d.id} in ${colName}:`, docErr);
                }
              }
              if (legacyQueueMutated) {
                setLegacyPatchVersion((v) => v + 1);
              }
              if (
                useOrderBy &&
                !snap.metadata.fromCache &&
                !updatedAtProbeAttemptedRef.current.has(colName)
              ) {
                if (snap.docs.length === 0) {
                  updatedAtProbeAttemptedRef.current.add(colName);
                  void getDocs(query(wsCol(db, colName), limit(1)))
                    .then((probe) => {
                      if (!probe.empty && !collectionsWithoutUpdatedAtRef.current.has(colName)) {
                        collectionsWithoutUpdatedAtRef.current.add(colName);
                        attachColListener(false);
                      }
                    })
                    .catch(() => {});
                } else if (snap.docs.length < winLimit) {
                  updatedAtProbeAttemptedRef.current.add(colName);
                  serverCountRequestedRef.current.add(colName);
                  void getCountFromServer(wsCol(db, colName))
                    .then((countSnap) => {
                      const c = countSnap.data().count;
                      collectionServerCountRef.current[colName] = c;
                      if (c > snap.docs.length && !collectionsWithoutUpdatedAtRef.current.has(colName)) {
                        collectionsWithoutUpdatedAtRef.current.add(colName);
                        attachColListener(false);
                      }
                    })
                    .catch(() => {});
                }
              }
              collectionLiveTailRef.current[colName] = normalized;
              if (!(collectionPagedHistoryRef.current[colName]?.length)) {
                collectionCursorRef.current[colName] = snap.docs.length > 0 ? snap.docs[snap.docs.length - 1] : null;
                collectionHasMoreRef.current[colName] = snap.docs.length >= winLimit;
              }
              emitMergedCollection(colName, setter);

              if (snap.docs.length >= winLimit && !serverCountRequestedRef.current.has(colName)) {
                serverCountRequestedRef.current.add(colName);
                void getCountFromServer(wsCol(db, colName))
                  .then((countSnap) => {
                    const c = countSnap.data().count;
                    collectionServerCountRef.current[colName] = c;
                    updateWindowMetaEntry(
                      colName,
                      Math.min(
                        HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION,
                        (collectionLiveTailRef.current[colName]?.length || 0) +
                          (collectionPagedHistoryRef.current[colName]?.length || 0)
                      ),
                      false
                    );
                  })
                  .catch(() => {});
              }

              setSanitizedCollections((prev) => {
                if (fixedCount === 0 && !(colName in prev)) return prev;
                if (fixedCount === 0) {
                  const next = { ...prev };
                  delete next[colName];
                  return next;
                }
                if (prev[colName] === fixedCount) return prev;
                return { ...prev, [colName]: fixedCount };
              });
              recordSyncOk(colName, pendingCount || (snap.metadata.hasPendingWrites ? 1 : 0), snap.metadata.fromCache);
            },
            (err) => recordSyncErr(colName, err)
          );
          collectionUnsubRef.current[colName] = unsub;
          unsubsRef.current.push(unsub);
        };
        listenerReattachRef.current[colName] = () => {
          const useOrder =
            supportsSingleFieldOrderByUpdatedAt(colName) && !collectionsWithoutUpdatedAtRef.current.has(colName);
          attachColListener(useOrder);
        };
        attachColListener(
          supportsSingleFieldOrderByUpdatedAt(colName) && !collectionsWithoutUpdatedAtRef.current.has(colName)
        );
      };

      // Company Info (observe whole collection like Android observeCompanyInfo, preferring doc "main")
      unsubsRef.current.push(
        onSnapshot(
          wsCol(db, FIRESTORE_COLLECTIONS.COMPANY_INFO),
          { includeMetadataChanges: true },
          (snap) => {
            const preferred =
              snap.docs.find((d) => d.id === FIRESTORE_COLLECTIONS.COMPANY_PRIMARY_DOC_ID) || snap.docs[0];
            if (preferred) {
              setCompanyInfo({ id: preferred.id, ...(preferred.data() as Omit<CompanyInfo, 'id'>) });
            } else {
              setCompanyInfo({
                id: FIRESTORE_COLLECTIONS.COMPANY_PRIMARY_DOC_ID,
                ...DEFAULT_COMPANY_INFO,
                memberUids: [u.uid],
                createdBy: u.uid,
              });
            }
            recordSyncOk(FIRESTORE_COLLECTIONS.COMPANY_INFO);
          },
          (err) => recordSyncErr(FIRESTORE_COLLECTIONS.COMPANY_INFO, err)
        )
      );

      bindCollection<ConfigMasterRecord>(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, setRawConfigMasters, (id, data) => {
        const cTs = data.createdAt as { toMillis?: () => number } | null | undefined;
        const uTs = data.updatedAt as { toMillis?: () => number } | null | undefined;
        return {
          id,
          ...(data as Omit<ConfigMasterRecord, 'id'>),
          createdAtMillis: typeof cTs?.toMillis === 'function' ? cTs.toMillis() : undefined,
          updatedAtMillis: typeof uTs?.toMillis === 'function' ? uTs.toMillis() : undefined,
        };
      });
      bindCollection<EmployeeRecord>(FIRESTORE_COLLECTIONS.EMPLOYEES, setRawEmployees);
      bindCollection<PartyRecord>(FIRESTORE_COLLECTIONS.PARTIES, setRawParties);
      bindCollection<ItemRecord>(FIRESTORE_COLLECTIONS.ITEMS, setRawItems, (id, data) => {
        const cTs = data.createdAt as { toMillis?: () => number } | null | undefined;
        const uTs = data.updatedAt as { toMillis?: () => number } | null | undefined;
        return {
          id,
          ...(data as Omit<ItemRecord, 'id'>),
          createdAtMillis: typeof cTs?.toMillis === 'function' ? cTs.toMillis() : undefined,
          updatedAtMillis: typeof uTs?.toMillis === 'function' ? uTs.toMillis() : undefined,
        };
      });
      bindCollection<PurchaseDocRecord>(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, setRawPurchaseDocs, (id, data) => {
        const cTs = data.createdAt as { toMillis?: () => number } | null | undefined;
        const uTs = data.updatedAt as { toMillis?: () => number } | null | undefined;
        const rawFeas = data.feasible;
        const normFeas =
          typeof rawFeas === 'boolean'
            ? rawFeas
              ? 'YES'
              : 'NO'
            : typeof rawFeas === 'string'
              ? rawFeas.trim().toLowerCase() === 'true'
                ? 'YES'
                : rawFeas.trim().toLowerCase() === 'false'
                  ? 'NO'
                  : rawFeas
              : '';
        return {
          id,
          ...(data as Omit<PurchaseDocRecord, 'id'>),
          feasible: normFeas,
          createdAtMillis: typeof cTs?.toMillis === 'function' ? cTs.toMillis() : undefined,
          updatedAtMillis: typeof uTs?.toMillis === 'function' ? uTs.toMillis() : undefined,
        };
      });
      bindCollection<StoreTxnRecord>(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, setRawStoreTxns);
      bindCollection<PrcRecord>(FIRESTORE_COLLECTIONS.PRCS, setRawPrcOrders);
      bindCollection<ProcessLogRecord>(FIRESTORE_COLLECTIONS.PROCESS_LOGS, setRawProcessLogs);
      bindCollection<OutsourceChallanRecord>(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, setRawOutsourceChallans);
      bindCollection<QcRecord>(FIRESTORE_COLLECTIONS.QC_RECORDS, setRawQcRecords);
      bindCollection<SalesDocRecord>(FIRESTORE_COLLECTIONS.SALES_DOCS, setRawSalesDocs, (id, data) => {
        const cTs = data.createdAt as { toMillis?: () => number } | null | undefined;
        const uTs = data.updatedAt as { toMillis?: () => number } | null | undefined;
        return {
          id,
          ...(data as Omit<SalesDocRecord, 'id'>),
          createdAtMillis: typeof cTs?.toMillis === 'function' ? cTs.toMillis() : undefined,
          updatedAtMillis: typeof uTs?.toMillis === 'function' ? uTs.toMillis() : undefined,
        };
      });
      bindCollection<DispatchRecord>(FIRESTORE_COLLECTIONS.DISPATCHES, setRawDispatchRecords);
      bindCollection<ShiftAttendanceRecord>(FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE, setRawShiftAttendance);
      bindCollection<MachineDowntimeRecord>(FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME, setRawMachineDowntime);
      bindCollection<AuditLogRecord>(FIRESTORE_COLLECTIONS.AUDIT_LOGS, setRawAuditLogs);
      const mForScoped = mySnap.exists() ? (mySnap.data() as WorkspaceMember) : null;
      const isAdminForChat = isBootAdmin || mForScoped?.role === 'admin';
      if (isAdminForChat) {
        bindCollection<TeamMessageRecord>(FIRESTORE_COLLECTIONS.TEAM_MESSAGES, setRawTeamMessages, (id, data) => {
          const ts = data.createdAt as { toMillis?: () => number } | null | undefined;
          return {
            id,
            ...(data as Omit<TeamMessageRecord, 'id'>),
            createdAtMillis: typeof ts?.toMillis === 'function' ? ts.toMillis() : 0,
          };
        });
      } else {
        const chatCol = wsCol(db, FIRESTORE_COLLECTIONS.TEAM_MESSAGES);
        const branchDocs = new Map<string, Map<string, TeamMessageRecord>>();
        const branchCache = new Map<string, boolean>();
        const emitMergedChat = () => {
          const merged = new Map<string, TeamMessageRecord>();
          for (const map of branchDocs.values()) {
            for (const [id, msg] of map.entries()) merged.set(id, msg);
          }
          setRawTeamMessages(sortTeamMessages(Array.from(merged.values())));
          const anyFromCache = Array.from(branchCache.values()).some(Boolean);
          setFromCacheCollections((prev) => {
            if (prev[FIRESTORE_COLLECTIONS.TEAM_MESSAGES] === anyFromCache) return prev;
            return { ...prev, [FIRESTORE_COLLECTIONS.TEAM_MESSAGES]: anyFromCache };
          });
          if (!anyFromCache) {
            recordSyncOk(FIRESTORE_COLLECTIONS.TEAM_MESSAGES);
          }
        };
        const bindChatBranch = (branchKey: string, qRef: ReturnType<typeof query>) => {
          unsubsRef.current.push(
            onSnapshot(
              qRef,
              { includeMetadataChanges: true },
              (snap) => {
                const map = new Map<string, TeamMessageRecord>();
                snap.docs.forEach((d) => {
                  const rawData = (d.data() || {}) as Record<string, unknown>;
                  const ts = rawData.createdAt as { toMillis?: () => number } | null | undefined;
                  map.set(d.id, {
                    id: d.id,
                    ...(rawData as Omit<TeamMessageRecord, 'id'>),
                    createdAtMillis: typeof ts?.toMillis === 'function' ? ts.toMillis() : 0,
                  });
                });
                branchDocs.set(branchKey, map);
                branchCache.set(branchKey, snap.metadata.fromCache);
                emitMergedChat();
              },
              (err) => {
                if ((err as { code?: string })?.code === 'permission-denied') {
                  branchDocs.set(branchKey, new Map());
                  emitMergedChat();
                } else {
                  recordSyncErr(FIRESTORE_COLLECTIONS.TEAM_MESSAGES, err);
                }
              }
            )
          );
        };
        bindChatBranch('groups', query(chatCol, where('channel', 'in', [...GROUP_CHANNELS]), limit(HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS)));
        bindChatBranch('sent', query(chatCol, where('senderUid', '==', u.uid), limit(HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS)));
        bindChatBranch('received', query(chatCol, where('recipientUid', '==', u.uid), limit(HYPERSCALE_LIMITS.LIVE_WINDOW_LOGS)));
      }
      bindCollection<FinanceVoucherRecord>(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, setRawFinanceVouchers);
      bindCollection<ValveSerialRecord>(FIRESTORE_COLLECTIONS.VALVE_SERIALS, setRawValveSerials);
      bindCollection<BomDefinitionRecord>(FIRESTORE_COLLECTIONS.BOM_DEFINITIONS, setRawBomDefinitions);
      bindCollection<CapaRecord>(FIRESTORE_COLLECTIONS.CAPA_RECORDS, setRawCapaRecords);
      bindCollection<VendorRateRecord>(FIRESTORE_COLLECTIONS.VENDOR_RATES, setRawVendorRates);
      bindCollection<FactoryExpenseRecord>(FIRESTORE_COLLECTIONS.FACTORY_EXPENSES, setRawFactoryExpenses);
      const mForPayroll = mySnap.exists() ? (mySnap.data() as WorkspaceMember) : null;
      const canReadAllPayroll =
        isBootAdmin ||
        mForPayroll?.role === 'admin' ||
        canPerformModuleAction(mForPayroll, false, 'User Master', 'R') ||
        canPerformModuleAction(mForPayroll, false, 'Account Master', 'R') ||
        canPerformModuleAction(mForPayroll, false, 'Configuration', 'R');
      if (canReadAllPayroll) {
        bindCollection<PayrollRecord>(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, setRawPayrollRecords);
      } else {
        unsubsRef.current.push(
          onSnapshot(
            query(
              wsCol(db, FIRESTORE_COLLECTIONS.PAYROLL_RECORDS),
              where('createdBy', '==', u.uid),
              limit(HYPERSCALE_LIMITS.LIVE_WINDOW_TXNS)
            ),
            { includeMetadataChanges: true },
            (snap) => {
              const normalized = snap.docs.map((d) => {
                const rawData = (d.data() || {}) as Record<string, unknown>;
                return sanitizeFirestoreDoc<PayrollRecord>(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, d.id, rawData).doc;
              });
              setRawPayrollRecords(normalized);
              recordSyncOk(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS);
            },
            (err) => {
              if ((err as { code?: string })?.code === 'permission-denied') {
                setRawPayrollRecords([]);
              } else {
                recordSyncErr(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, err);
              }
            }
          )
        );
      }
      bindCollection<GateAndAuditRecord>(FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS, setRawGateAndAuditRecords);
      bindCollection<ToolingAssetRecord>(FIRESTORE_COLLECTIONS.TOOLING_ASSETS, setRawToolingAssets);
      bindCollection<QaComplianceRecord>(FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS, setRawQaComplianceRecords);
      bindCollection<CrmServiceRecord>(FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS, setRawCrmServiceRecords);
      bindCollection<BankingComplianceRecord>(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, setRawBankingComplianceRecords);
      bindCollection<IbrMtcRecord>(FIRESTORE_COLLECTIONS.IBR_MTCS, setRawIbrMtcs);
      bindCollection<IbrLogRecord>(FIRESTORE_COLLECTIONS.IBR_LOGS, setRawIbrLogs);
      bindCollection<IbrMoveRecord>(FIRESTORE_COLLECTIONS.IBR_MOVES, setRawIbrMoves);
      bindCollection<IbrOrderRecord>(FIRESTORE_COLLECTIONS.IBR_ORDERS, setRawIbrOrders);
      bindCollection<PresenceSessionRecord>(FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS, setRawPresenceSessions);
      bindCollection<SystemCounterRecord>(FIRESTORE_COLLECTIONS.SYSTEM_COUNTERS, setRawSystemCounters);
      unsubsRef.current.push(
        onSnapshot(
          wsCol(db, FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY),
          { includeMetadataChanges: true },
          (snap) => {
            const cloudList: AiLearningRuleRecord[] = snap.docs.map((d) => {
              const raw = (d.data() || {}) as Record<string, unknown>;
              return {
                id: d.id,
                recordType: raw.recordType === 'FEEDBACK' ? 'FEEDBACK' : 'RULE',
                category: (typeof raw.category === 'string' ? raw.category : 'SOP_RULE') as AiLearningRuleRecord['category'],
                title: typeof raw.title === 'string' ? raw.title : '',
                instruction: typeof raw.instruction === 'string' ? raw.instruction : '',
                moduleScope: typeof raw.moduleScope === 'string' ? raw.moduleScope : 'ALL',
                languageHint: typeof raw.languageHint === 'string' ? raw.languageHint : 'AUTO',
                enabled: raw.enabled === undefined ? true : Boolean(raw.enabled),
                helpfulCount: Number(raw.helpfulCount || 0),
                unhelpfulCount: Number(raw.unhelpfulCount || 0),
                createdByName: typeof raw.createdByName === 'string' ? raw.createdByName : undefined,
                updatedByName: typeof raw.updatedByName === 'string' ? raw.updatedByName : undefined,
                memberUids: Array.isArray(raw.memberUids) ? (raw.memberUids as string[]) : [],
                createdBy: typeof raw.createdBy === 'string' ? raw.createdBy : '',
              };
            });
            setRawAiLearningRules((prev) => {
              const localOnly = prev.filter((r) => r.id.startsWith('local_'));
              const merged = mergeLearningRules(cloudList, localOnly);
              saveCachedLearningRules(merged);
              return merged;
            });
            recordSyncOk(FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY);
          },
          (err) => recordSyncErr(FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY, err)
        )
      );

      // Workspace Shared AI Config & Legacy Feature Flags (ai_config/main)
      unsubsRef.current.push(
        onSnapshot(
          doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.AI_CONFIG, 'main'),
          { includeMetadataChanges: true },
          (snap) => {
            if (snap.exists()) {
              const data = snap.data() as Record<string, unknown>;
              setSharedAiConfig({
                id: snap.id,
                sharedApiKey: typeof data.sharedApiKey === 'string' ? data.sharedApiKey : '',
                defaultModel: typeof data.defaultModel === 'string' && data.defaultModel ? data.defaultModel : ERP_CONSTANTS.AI_MODELS[0],
                workspaceKeyEnabled: Boolean(data.workspaceKeyEnabled),
                aiAgentEnabled: data.aiAgentEnabled === undefined ? true : Boolean(data.aiAgentEnabled),
                legacyFeatureFlags: normalizeLegacyFlags(data.legacyFeatureFlags as Record<string, unknown> | undefined),
                updatedByName: typeof data.updatedByName === 'string' ? data.updatedByName : undefined,
                memberUids: Array.isArray(data.memberUids) ? (data.memberUids as string[]) : [],
                createdBy: typeof data.createdBy === 'string' ? data.createdBy : '',
              });
            } else {
              setSharedAiConfig(null);
            }
            recordSyncOk(FIRESTORE_COLLECTIONS.AI_CONFIG);
          },
          (err) => recordSyncErr(FIRESTORE_COLLECTIONS.AI_CONFIG, err)
        )
      );

      // Workspace Universal Storage Public Config (storage_config/main)
      unsubsRef.current.push(
        onSnapshot(
          doc(db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, STORAGE_CONFIG_COLLECTION, STORAGE_CONFIG_PUBLIC_DOC),
          { includeMetadataChanges: true },
          (snap) => {
            if (snap.exists()) {
              hasCloudPublicSnapshotRef.current = true;
              const parsed = parseUniversalPublicStorageConfig(snap.data() as Record<string, unknown>);
              setUniversalStorageConfig(parsed);
              void saveCachedStorageConfigWeb(parsed);
            } else if (!hasLoadedCachedConfigRef.current) {
              setUniversalStorageConfig(createDefaultPublicStorageConfig());
            }
            recordSyncOk(STORAGE_CONFIG_COLLECTION);
          },
          (err) => recordSyncErr(STORAGE_CONFIG_COLLECTION, err)
        )
      );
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
      const nextScope = setActiveAiUserScope(u?.uid, u?.email);
      activeAiScopeRef.current = nextScope;
      const scopedPrefs = loadAiPrefsForScope(nextScope);
      setPersonalAiKey(scopedPrefs.apiKey);
      setPersonalAiModel(scopedPrefs.model);
      setAiKeyPreference(scopedPrefs.preference);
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

  // Per-session multi-device presence heartbeat (20s) + instant offline flush + 10s stale expiry ticker + fast 1.5s resume sync
  useEffect(() => {
    if (accessStatus !== 'ACTIVE') return;
    const ticker = window.setInterval(() => setPresenceClockMs(Date.now()), 10_000);
    return () => window.clearInterval(ticker);
  }, [accessStatus]);

  const presenceMembersRef = useRef<WorkspaceMember[]>(members);
  const presenceWorkspaceUidsRef = useRef<string[]>(workspace?.memberUids || []);
  const presenceQuotaBackoffUntilRef = useRef<number>(0);
  presenceMembersRef.current = members;
  presenceWorkspaceUidsRef.current = workspace?.memberUids || [];

  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE') return;
    const deviceId = presenceDeviceIdRef.current;
    const sessionId = presenceSessionIdRef.current;
    const platform = detectWebOrDesktopPlatform();
    const sessionDocId = buildPresenceDocId(user.uid, deviceId, sessionId);
    const sessionRef = doc(
      handles.db,
      'workspaces',
      ERP_CONSTANTS.WORKSPACE_ID,
      FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS,
      sessionDocId
    );
    const readIdentity = () => {
      const mList = presenceMembersRef.current;
      const myMemberSnap = mList.find((m) => m.uid === user.uid || m.id === user.uid);
      const displayName = (myMemberSnap?.displayName || user.displayName || user.email?.split('@')[0] || 'GVPL Staff').slice(0, 120);
      const role = (myMemberSnap?.role || 'staff').slice(0, 32);
      const memberList = Array.from(
        new Set([
          user.uid,
          ...(presenceWorkspaceUidsRef.current || []),
          ...mList.filter((m) => m.active && m.uid).map((m) => m.uid),
        ].filter(Boolean))
      ).slice(0, 200);
      return { displayName, role, memberList };
    };

    const pushElectronOfflineTarget = (tok: string) => {
      latestIdTokenRef.current = tok;
      const { displayName, role, memberList } = readIdentity();
      const desktopBridge = (window as unknown as {
        gvplDesktop?: { setPresenceOfflineTarget?: (target: unknown) => void };
      }).gvplDesktop;
      if (desktopBridge?.setPresenceOfflineTarget && handles.config?.projectId) {
        desktopBridge.setPresenceOfflineTarget({
          projectId: handles.config.projectId,
          databaseId: handles.config.databaseId || '(default)',
          workspaceId: ERP_CONSTANTS.WORKSPACE_ID,
          sessionDocId,
          platform,
          displayName,
          role,
          appVersion: APP_VERSION,
          memberUids: memberList,
          idToken: tok,
        });
      }
    };

    const refreshTokenAndElectronTarget = () => {
      void user.getIdToken()
        .then((tok) => pushElectronOfflineTarget(tok))
        .catch(() => {});
    };
    refreshTokenAndElectronTarget();

    const unsubIdToken = onIdTokenChanged(handles.auth, (nextUser) => {
      if (!nextUser || nextUser.uid !== user.uid) return;
      void nextUser.getIdToken()
        .then((tok) => pushElectronOfflineTarget(tok))
        .catch(() => {});
    });

    const isQuotaErr = (err: unknown): boolean => {
      const msg = String((err as { message?: string; code?: string })?.code || (err as { message?: string })?.message || err || '').toLowerCase();
      return msg.includes('resource-exhausted') || msg.includes('resource_exhausted') || msg.includes('quota exceeded');
    };

    const writeSessionStatus = async (status: 'online' | 'offline') => {
      if (sessionRevokedHandledRef.current) return;
      const myLiveRec = rawPresenceSessionsRef.current.find(
        (s) => (s.id || buildPresenceDocId(s.uid, s.deviceId, s.sessionId)) === sessionDocId
      );
      if (myLiveRec && String(myLiveRec.status || '').toLowerCase() === 'revoked') {
        return;
      }
      const nowMs = Date.now();
      if (status === 'online' && nowMs < presenceQuotaBackoffUntilRef.current) return;
      const { displayName, role, memberList } = readIdentity();
      lastPresenceWriteRef.current = nowMs;
      lastPresenceOnlineRef.current = status === 'online';
      const updatePayload = {
        platform,
        status,
        displayName,
        role,
        appVersion: APP_VERSION,
        lastSeen: serverTimestamp(),
        clientHeartbeatMs: nowMs,
        memberUids: memberList,
        updatedAt: serverTimestamp(),
      };
      const createPayload = {
        uid: user.uid,
        deviceId,
        sessionId,
        ...updatePayload,
        createdBy: user.uid,
        createdAt: serverTimestamp(),
      };
      try {
        if (!presenceDocCreatedRef.current) {
          const snap = await getDoc(sessionRef);
          presenceDocCreatedRef.current = snap.exists();
          if (snap.exists() && String((snap.data() as Record<string, unknown>)?.status || '').toLowerCase() === 'revoked') {
            return;
          }
        }
        if (presenceDocCreatedRef.current) {
          await updateDoc(sessionRef, updatePayload);
        } else {
          await setDoc(sessionRef, createPayload);
          presenceDocCreatedRef.current = true;
        }
      } catch (err) {
        if (isQuotaErr(err)) {
          presenceQuotaBackoffUntilRef.current = Date.now() + 300_000;
          return;
        }
        try {
          await setDoc(sessionRef, createPayload);
          presenceDocCreatedRef.current = true;
        } catch (err2) {
          if (isQuotaErr(err2)) {
            presenceQuotaBackoffUntilRef.current = Date.now() + 300_000;
          }
          // ignore offline/unload transient error
        }
      }
    };

    const flushOfflineBeacon = () => {
      const { displayName, role, memberList } = readIdentity();
      lastPresenceOnlineRef.current = false;
      sendOfflinePresenceKeepalive({
        config: handles.config,
        idToken: latestIdTokenRef.current,
        sessionDocId,
        platform,
        displayName,
        role,
        appVersion: APP_VERSION,
        memberUids: memberList,
      });
      void writeSessionStatus('offline');
    };

    const markOnlineIfVisible = () => {
      if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
      const now = Date.now();
      setPresenceClockMs(now);
      if (!lastPresenceOnlineRef.current || now - lastPresenceWriteRef.current > 15_000) {
        refreshTokenAndElectronTarget();
        void writeSessionStatus('online');
      }
      const erroredCols = Object.keys(syncErrorsRef.current);
      if (
        !isDeviceOffline &&
        now >= presenceQuotaBackoffUntilRef.current &&
        (erroredCols.length > 0 || now - lastResumeSyncAtRef.current > 300_000)
      ) {
        lastResumeSyncAtRef.current = now;
        erroredCols.forEach((col) => listenerReattachRef.current[col]?.());
        if (erroredCols.length > 0) {
          void resyncAllRef.current(false);
        }
      }
    };

    const onVisibilityChange = () => {
      if (document.visibilityState === 'hidden') {
        flushOfflineBeacon();
      } else {
        markOnlineIfVisible();
      }
    };

    const onOnlineResume = () => {
      markOnlineIfVisible();
    };

    const onPageUnload = () => {
      flushOfflineBeacon();
    };

    if (typeof document === 'undefined' || document.visibilityState !== 'hidden') {
      void writeSessionStatus('online');
    }

    window.addEventListener('focus', markOnlineIfVisible);
    document.addEventListener('visibilitychange', onVisibilityChange);
    window.addEventListener('online', onOnlineResume);
    window.addEventListener('pagehide', onPageUnload);
    window.addEventListener('beforeunload', onPageUnload);

    const timer = window.setInterval(() => {
      if (typeof document === 'undefined' || document.visibilityState !== 'hidden') {
        refreshTokenAndElectronTarget();
        void writeSessionStatus('online');
      }
    }, PRESENCE_HEARTBEAT_MS);

    return () => {
      unsubIdToken();
      window.clearInterval(timer);
      window.removeEventListener('focus', markOnlineIfVisible);
      document.removeEventListener('visibilitychange', onVisibilityChange);
      window.removeEventListener('online', onOnlineResume);
      window.removeEventListener('pagehide', onPageUnload);
      window.removeEventListener('beforeunload', onPageUnload);
    };
  }, [handles, user, accessStatus, isDeviceOffline]);

  const onlineUsers = useMemo(
    () => aggregateOnlineUsers(rawPresenceSessions, members, presenceClockMs),
    [rawPresenceSessions, members, presenceClockMs]
  );

  const rawPresenceSessionsRef = useRef<PresenceSessionRecord[]>(rawPresenceSessions);
  rawPresenceSessionsRef.current = rawPresenceSessions;
  const sessionRevokedHandledRef = useRef<boolean>(false);

  const currentSessionId = presenceSessionIdRef.current;
  const currentSessionDocId = useMemo(
    () => (user?.uid ? buildPresenceDocId(user.uid, presenceDeviceIdRef.current, presenceSessionIdRef.current) : ''),
    [user?.uid]
  );

  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE' || !currentSessionDocId) {
      sessionRevokedHandledRef.current = false;
      return;
    }
    const mine = rawPresenceSessions.find(
      (s) => (s.id || buildPresenceDocId(s.uid, s.deviceId, s.sessionId)) === currentSessionDocId
    );
    if (mine && String(mine.status || '').toLowerCase() === 'revoked' && !sessionRevokedHandledRef.current) {
      sessionRevokedHandledRef.current = true;
      notify('This device session was revoked by a Workspace Administrator.', 'error');
      clearListeners();
      void signOutFirebase(handles.auth).then(() => {
        setDriveSession(null);
        setDriveLink(null);
      });
    }
  }, [handles, user, accessStatus, currentSessionDocId, rawPresenceSessions, notify]);

  const currentMember = useMemo(
    () => members.find((m) => m.uid === user?.uid || m.id === user?.uid) || null,
    [members, user]
  );

  const isAdmin = useMemo(
    () => isBootstrappedAdminUser(user) || (currentMember?.active === true && currentMember?.role === 'admin'),
    [user, currentMember]
  );

  const revokeRemoteSession = useCallback(
    async (sessionDocId: string, targetLabel?: string) => {
      if (!handles || !user) return;
      if (!isAdmin) {
        notify('Only Workspace Administrators can revoke device sessions.', 'error');
        return;
      }
      const cleanId = sessionDocId.trim();
      if (!cleanId) return;
      try {
        await updateDoc(
          doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS, cleanId),
          {
            status: 'revoked',
            updatedAt: serverTimestamp(),
          }
        );
        await writeAudit(
          handles.db,
          user,
          'Security Sessions',
          'ADMIN_OVERRIDE',
          cleanId,
          `Revoked remote session ${targetLabel || cleanId}`
        );
        notify(`Session revoked: ${targetLabel || cleanId}`, 'success');
      } catch (err) {
        notify(formatCloudError(err, 'Failed to revoke device session.'), 'error');
      }
    },
    [handles, user, isAdmin, notify]
  );

  // Align PC Financial Year cleanly with Workspace FY rollover (unless manually overridden by user)
  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE' || !workspace?.financialYear) return;
    const wsFy = workspace.financialYear.trim();
    if (!wsFy) return;
    if (wsFy < currentIndianFy && isAdmin && autoRolledTargetFyRef.current !== currentIndianFy) {
      autoRolledTargetFyRef.current = currentIndianFy;
      if (!fyUserSelectedRef.current) setFinancialYear(currentIndianFy);
      void updateDoc(wsDoc(handles.db), {
        financialYear: currentIndianFy,
        updatedAt: serverTimestamp(),
      })
        .then(() =>
          writeAudit(
            handles.db,
            user,
            'Configuration',
            'SETTINGS',
            `FY ${currentIndianFy}`,
            `Automatic April 1 FY rollover from ${wsFy} to ${currentIndianFy}`
          )
        )
        .catch(() => {});
    } else if (!fyUserSelectedRef.current) {
      const targetFy = wsFy < currentIndianFy ? currentIndianFy : wsFy;
      if (targetFy && targetFy !== financialYear) {
        setFinancialYear(targetFy);
      }
    }
  }, [handles, user, accessStatus, workspace?.financialYear, currentIndianFy, isAdmin, financialYear]);

  // Admin-only listener for ai_config/admin_key so non-admin staff never trigger PERMISSION_DENIED
  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE' || !isAdmin) {
      setAdminSharedAiKey('');
      return;
    }
    const keyRef = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.AI_CONFIG, AI_ADMIN_KEY_DOC_ID);
    const unsub = onSnapshot(
      keyRef,
      { includeMetadataChanges: true },
      (snap) => {
        if (snap.exists()) {
          const data = snap.data() as Record<string, unknown>;
          setAdminSharedAiKey(typeof data.sharedApiKey === 'string' ? data.sharedApiKey.trim() : '');
        } else {
          setAdminSharedAiKey('');
        }
      },
      () => {
        setAdminSharedAiKey('');
      }
    );
    return () => unsub();
  }, [handles, user, accessStatus, isAdmin]);

  // Admin-only listener for storage_config/admin_secrets (private server tokens, passwords & S3 secret keys)
  useEffect(() => {
    if (!handles || !user || accessStatus !== 'ACTIVE' || !isAdmin) {
      hasCloudSecretsSnapshotRef.current = false;
      hasLoadedCachedSecretsRef.current = false;
      clearCachedStorageSecretsWeb();
      setUniversalStorageSecrets(createDefaultAdminStorageSecrets());
      return;
    }
    let active = true;
    void loadCachedStorageSecretsWeb().then((cached) => {
      if (!active || !cached || hasCloudSecretsSnapshotRef.current) return;
      hasLoadedCachedSecretsRef.current = true;
      setUniversalStorageSecrets(cached);
    });
    const secRef = doc(
      handles.db,
      'workspaces',
      ERP_CONSTANTS.WORKSPACE_ID,
      STORAGE_CONFIG_COLLECTION,
      STORAGE_CONFIG_SECRETS_DOC
    );
    const unsub = onSnapshot(
      secRef,
      { includeMetadataChanges: true },
      (snap) => {
        if (snap.exists()) {
          hasCloudSecretsSnapshotRef.current = true;
          const parsed = parseUniversalAdminStorageSecrets(snap.data() as Record<string, unknown>);
          setUniversalStorageSecrets(parsed);
          void saveCachedStorageSecretsWeb(parsed);
        } else if (!hasLoadedCachedSecretsRef.current) {
          setUniversalStorageSecrets(createDefaultAdminStorageSecrets());
        }
      },
      () => {
        if (!hasLoadedCachedSecretsRef.current) {
          setUniversalStorageSecrets(createDefaultAdminStorageSecrets());
        }
      }
    );
    return () => {
      active = false;
      unsub();
    };
  }, [handles, user, accessStatus, isAdmin]);
  const isProtectedOwnerMember = useCallback(
    (m: WorkspaceMember): boolean =>
      m.email.toLowerCase() === ERP_CONSTANTS.BOOTSTRAPPED_ADMIN_EMAIL.toLowerCase() ||
      Boolean(workspace?.ownerUid && (m.uid === workspace.ownerUid || m.id === workspace.ownerUid)),
    [workspace?.ownerUid]
  );

  const canWrite = useMemo(
    () => hasAnyWriteAccess(currentMember, isAdmin),
    [isAdmin, currentMember]
  );

  const canWriteModule = (moduleKey: string) =>
    canPerformModuleAction(currentMember, isAdmin, moduleKey, 'W');

  const canModifyModule = (moduleKey: string) =>
    canPerformModuleAction(currentMember, isAdmin, moduleKey, 'M');

  const canDeleteModule = (moduleKey: string) =>
    canPerformModuleAction(currentMember, isAdmin, moduleKey, 'D');

  const canApproveModule = (moduleKey: string) =>
    canPerformModuleAction(currentMember, isAdmin, moduleKey, 'A');

  const canAccess = (permKey: string, action: PermissionAction = 'R') =>
    hasPermission(currentMember, isAdmin, permKey, action);

  const canAccessModule = (dest: ErpDestination) =>
    canAccessDestination(currentMember, isAdmin, dest);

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
      const ref = doc(wsCol(db, FIRESTORE_COLLECTIONS.AUDIT_LOGS), slugId('aud'));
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
    flushPendingDeletes();
    if (user) {
      try {
        const sessionDocId = buildPresenceDocId(
          user.uid,
          presenceDeviceIdRef.current,
          presenceSessionIdRef.current
        );
        const desktopBridge = (window as unknown as {
          gvplDesktop?: { setPresenceOfflineTarget?: (target: unknown) => void };
        }).gvplDesktop;
        desktopBridge?.setPresenceOfflineTarget?.(null);
        await Promise.allSettled([
          updateDoc(
            doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS, sessionDocId),
            {
              status: 'offline',
              lastSeen: serverTimestamp(),
              clientHeartbeatMs: Date.now(),
              updatedAt: serverTimestamp(),
            }
          ),
          updateDoc(doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.MEMBERS, user.uid), {
            online: false,
            lastSeenText: nowDisplayTime(),
            updatedAt: serverTimestamp(),
          }),
        ]);
      } catch {
        // ignore
      }
    }
    clearListeners();
    await signOutFirebase(handles.auth);
    setDriveSession(null);
    setDriveLink(null);
    notify('Signed out of GVPL Nexus ERP.', 'info');
  };

  const reauthenticateCurrentUser = useCallback(async (): Promise<{ ok: boolean; error?: string }> => {
    if (!handles?.auth?.currentUser) {
      return { ok: false, error: 'No active Google session found. Please sign in again.' };
    }
    try {
      await reauthenticateWithGooglePopup(handles.auth);
      notify('Google identity re-verified.', 'success');
      return { ok: true };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Google re-authentication was cancelled or failed.';
      return { ok: false, error: msg };
    }
  }, [handles, notify]);

  const connectGoogleDrive = async (forceConsent = false): Promise<GoogleDriveTokenSession> => {
    if (!handles?.auth) {
      throw new Error('Firebase authentication is not ready yet.');
    }
    if (!forceConsent) {
      const existing = getStoredGoogleDriveToken();
      if (existing) {
        setDriveSession(existing);
        setDriveLink(getSavedGoogleDriveLink());
        return existing;
      }
    }
    const session = await connectGoogleDrivePopup(handles.auth, {
      loginHint: forceConsent ? undefined : (driveLink?.email || undefined),
      forceConsent,
    });
    setDriveSession(session);
    setDriveLink(getSavedGoogleDriveLink());
    notify(`Google Drive connected (${session.email || '5 TB Vault Ready'}).`, 'success');
    return session;
  };

  const disconnectGoogleDrive = () => {
    clearGoogleDriveToken(false);
    setDriveSession(null);
    setDriveLink(null);
    notify('Google Drive disconnected from this device.', 'info');
  };

  const refreshAccess = async () => {
    if (handles && user) {
      await bootstrapAndSubscribe(handles, user, true);
    }
  };

  const isPrimaryCloudTarget = useMemo(
    () =>
      !firebaseConfig ||
      isPrimaryGvplDatabase(firebaseConfig.projectId, firebaseConfig.databaseId),
    [firebaseConfig]
  );

  const resetToPrimaryCloudConfig = async (): Promise<void> => {
    const snap = getPrimarySnapshotConfig();
    setActiveStorageProfile('PRIMARY');
    const nextCfg: FirebaseWebConfig = snap
      ? {
          ...snap,
          projectId: ERP_CONSTANTS.DEFAULT_PROJECT_ID,
          databaseId: ERP_CONSTANTS.DEFAULT_DATABASE_ID,
        }
      : {
          apiKey: firebaseConfig?.apiKey || '',
          authDomain: firebaseConfig?.authDomain || `${ERP_CONSTANTS.DEFAULT_PROJECT_ID}.firebaseapp.com`,
          projectId: ERP_CONSTANTS.DEFAULT_PROJECT_ID,
          storageBucket: firebaseConfig?.storageBucket || `${ERP_CONSTANTS.DEFAULT_PROJECT_ID}.firebasestorage.app`,
          messagingSenderId: firebaseConfig?.messagingSenderId || '843610939284',
          appId: firebaseConfig?.appId || '',
          databaseId: ERP_CONSTANTS.DEFAULT_DATABASE_ID,
        };
    if (!nextCfg.apiKey) {
      notify('Primary Firebase API key missing. Please reopen Cloud Config Setup.', 'error');
      return;
    }
    saveStoredFirebaseConfig(nextCfg);
    setFirebaseConfig(nextCfg);
    notify(`Switched back to Primary GVPL Cloud (${ERP_CONSTANTS.DEFAULT_DATABASE_ID}).`, 'success');
  };

  const verifyDeleteOnServer = useCallback(
    async (db: Firestore, ref: DocumentReference): Promise<ServerDeleteStatus> => {
      const writeState = await waitForCloudWrites(db, 6000);
      if (writeState === 'PENDING_TIMEOUT') {
        return 'STILL_PENDING';
      }
      try {
        const snap = await getDocFromServer(ref);
        return snap.exists() ? 'STILL_EXISTS' : 'VERIFIED_DELETED';
      } catch {
        return 'UNVERIFIED_OFFLINE';
      }
    },
    []
  );

  const bumpGlobalRollupCounter = useCallback(
    async (db: Firestore, actorUid: string, membersList: string[], colName: string, delta: number) => {
      if (!delta || colName === 'erp_rollups') return;
      try {
        const rollupRef = doc(wsCol(db, 'erp_rollups'), 'global_counters');
        const safeMembers = membersList.length > 0 ? membersList : [actorUid];
        if (rollupDocExistsRef.current) {
          await updateDoc(rollupRef, {
            rollupScope: 'GLOBAL',
            [`counts.${colName}`]: increment(delta),
            memberUids: safeMembers,
            updatedAt: serverTimestamp(),
          });
        } else {
          await setDoc(
            rollupRef,
            {
              rollupScope: 'GLOBAL',
              counts: { [colName]: Math.max(0, delta) },
              memberUids: safeMembers,
              createdBy: actorUid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            },
            { merge: true }
          );
          rollupDocExistsRef.current = true;
        }
      } catch {
        // Non-critical optimization; never fail core CRUD if rollup doc update races
      }
    },
    []
  );

  const loadMoreCollection = useCallback(
    async (colName: string): Promise<number> => {
      if (!handles || !user) return 0;
      const cursor = collectionCursorRef.current[colName];
      if (!cursor || collectionLoadingMoreRef.current[colName]) return 0;
      collectionLoadingMoreRef.current[colName] = true;
      setCollectionWindowMeta((prev) =>
        prev[colName] ? { ...prev, [colName]: { ...prev[colName], isLoadingMore: true } } : prev
      );
      try {
        const useOrderBy =
          supportsSingleFieldOrderByUpdatedAt(colName) && !collectionsWithoutUpdatedAtRef.current.has(colName);
        const pageQ = useOrderBy
          ? query(wsCol(handles.db, colName), orderBy('updatedAt', 'desc'), startAfter(cursor), limit(HYPERSCALE_LIMITS.PAGE_SIZE))
          : query(wsCol(handles.db, colName), startAfter(cursor), limit(HYPERSCALE_LIMITS.PAGE_SIZE));
        const snap = await getDocs(pageQ);
        const mapper = collectionMapperRef.current[colName];
        const nextRows = snap.docs.map((d) => {
          const rawData = (d.data() || {}) as Record<string, unknown>;
          const { doc: sanitized } = sanitizeFirestoreDoc<Record<string, unknown> & { id: string }>(colName, d.id, rawData);
          if (!mapper) return { ...sanitized, id: d.id };
          const mapped = mapper(d.id, sanitized) as Record<string, unknown>;
          return { ...sanitized, ...mapped, id: d.id };
        });
        const existingPaged = collectionPagedHistoryRef.current[colName] || [];
        collectionPagedHistoryRef.current[colName] = [...existingPaged, ...nextRows] as Array<{ id: string }>;
        collectionCursorRef.current[colName] = snap.docs.length > 0 ? snap.docs[snap.docs.length - 1] : null;
        collectionHasMoreRef.current[colName] = snap.docs.length >= HYPERSCALE_LIMITS.PAGE_SIZE;
        collectionLoadingMoreRef.current[colName] = false;

        const live = collectionLiveTailRef.current[colName] || [];
        const paged = collectionPagedHistoryRef.current[colName] || [];
        const { rows, memoryCapped } = mergeBoundedWindow(
          live,
          paged,
          (item) => item.id,
          HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION
        );
        const targetSetter = collectionSetterRef.current[colName];
        if (targetSetter) targetSetter(rows);
        const total = effectiveTotalCount(
          colName,
          rows.length,
          globalRollupRef.current,
          collectionServerCountRef.current[colName] ?? null
        );
        setCollectionWindowMeta((prev) => ({
          ...prev,
          [colName]: {
            collectionName: colName,
            liveLoadedCount: live.length,
            pagedExtraCount: paged.length,
            totalServerCount: total,
            hasMore: Boolean(collectionHasMoreRef.current[colName]),
            isLoadingMore: false,
            isSearchingCloud: Boolean(collectionSearchingCloudRef.current[colName]),
            cloudSearchQuery: collectionCloudSearchQueryRef.current[colName] || '',
            memoryCapped,
          },
        }));
        if (memoryCapped) {
          notify(`Loaded +${nextRows.length} older rows. Active memory capped at ${HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION} rows; use Cloud Search for older archives.`, 'info');
        }
        return nextRows.length;
      } catch (err) {
        collectionLoadingMoreRef.current[colName] = false;
        setCollectionWindowMeta((prev) =>
          prev[colName] ? { ...prev, [colName]: { ...prev[colName], isLoadingMore: false } } : prev
        );
        notify(formatCloudError(err, `Failed to load older ${colName} records.`), 'error');
        return 0;
      }
    },
    [handles, user, notify]
  );

  const searchCollectionHistory = useCallback(
    async (colName: string, searchText: string): Promise<Record<string, unknown>[]> => {
      const term = searchText.trim();
      if (!handles || !user || !term) return [];
      collectionSearchingCloudRef.current[colName] = true;
      collectionCloudSearchQueryRef.current[colName] = term;
      setCollectionWindowMeta((prev) =>
        prev[colName]
          ? { ...prev, [colName]: { ...prev[colName], isSearchingCloud: true, cloudSearchQuery: term } }
          : prev
      );
      try {
        const candidateFields = [
          'docNo',
          'voucherNo',
          'prcNo',
          'itemCode',
          'itemName',
          'partyName',
          'companyName',
          'dispatchNo',
          'reportNo',
          'mtcNo',
          'empCode',
          'logNo',
        ];
        const variants = Array.from(new Set([term, term.toUpperCase()]));
        const mapper = collectionMapperRef.current[colName];
        const foundMap = new Map<string, Record<string, unknown>>();
        await Promise.allSettled(
          candidateFields.flatMap((field) =>
            variants.map(async (v) => {
              const qRef = query(
                wsCol(handles.db, colName),
                where(field, '>=', v),
                where(field, '<=', `${v}\uf8ff`),
                limit(HYPERSCALE_LIMITS.CLOUD_SEARCH_LIMIT)
              );
              const snap = await getDocs(qRef);
              snap.docs.forEach((d) => {
                if (foundMap.has(d.id)) return;
                const rawData = (d.data() || {}) as Record<string, unknown>;
                const { doc: sanitized } = sanitizeFirestoreDoc<Record<string, unknown> & { id: string }>(colName, d.id, rawData);
                const mapped = mapper ? (mapper(d.id, sanitized) as Record<string, unknown>) : {};
                foundMap.set(d.id, { ...sanitized, ...mapped, id: d.id });
              });
            })
          )
        );
        const foundList = Array.from(foundMap.values());
        if (foundList.length > 0) {
          const existingPaged = collectionPagedHistoryRef.current[colName] || [];
          collectionPagedHistoryRef.current[colName] = [...foundList, ...existingPaged] as Array<{ id: string }>;
          const live = collectionLiveTailRef.current[colName] || [];
          const { rows, memoryCapped } = mergeBoundedWindow(
            live,
            collectionPagedHistoryRef.current[colName],
            (item) => item.id,
            HYPERSCALE_LIMITS.MAX_IN_MEMORY_ROWS_PER_COLLECTION
          );
          const targetSetter = collectionSetterRef.current[colName];
          if (targetSetter) targetSetter(rows);
          const total = effectiveTotalCount(
            colName,
            rows.length,
            globalRollupRef.current,
            collectionServerCountRef.current[colName] ?? null
          );
          setCollectionWindowMeta((prev) => ({
            ...prev,
            [colName]: {
              collectionName: colName,
              liveLoadedCount: live.length,
              pagedExtraCount: collectionPagedHistoryRef.current[colName].length,
              totalServerCount: total,
              hasMore: Boolean(collectionHasMoreRef.current[colName]),
              isLoadingMore: false,
              isSearchingCloud: false,
              cloudSearchQuery: term,
              memoryCapped,
            },
          }));
          notify(`Cloud Search loaded ${foundList.length} matching record(s) from archive.`, 'success');
        } else {
          setCollectionWindowMeta((prev) =>
            prev[colName] ? { ...prev, [colName]: { ...prev[colName], isSearchingCloud: false } } : prev
          );
          notify(`No additional cloud archive records found for "${term}".`, 'info');
        }
        return foundList;
      } catch (err) {
        setCollectionWindowMeta((prev) =>
          prev[colName] ? { ...prev, [colName]: { ...prev[colName], isSearchingCloud: false } } : prev
        );
        notify(formatCloudError(err, `Cloud search failed for ${colName}.`), 'error');
        return [];
      } finally {
        collectionSearchingCloudRef.current[colName] = false;
      }
    },
    [handles, user, notify]
  );

  const resyncAll = async (manual = true) => {
    if (!handles || !user || forceResyncInFlightRef.current) return;
    forceResyncInFlightRef.current = true;
    setIsForceSyncing(true);
    if (manual) {
      notify('Force re-syncing live GVPL Cloud workspace from server...', 'info');
    }
    try {
      const flushState = await waitForCloudWrites(handles.db, 5000);
      const cols = [
        FIRESTORE_COLLECTIONS.COMPANY_INFO,
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        FIRESTORE_COLLECTIONS.MEMBERS,
        FIRESTORE_COLLECTIONS.EMPLOYEES,
        FIRESTORE_COLLECTIONS.PARTIES,
        FIRESTORE_COLLECTIONS.ITEMS,
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        FIRESTORE_COLLECTIONS.PRCS,
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        FIRESTORE_COLLECTIONS.DISPATCHES,
        FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        FIRESTORE_COLLECTIONS.AUDIT_LOGS,
        FIRESTORE_COLLECTIONS.TEAM_MESSAGES,
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        FIRESTORE_COLLECTIONS.VALVE_SERIALS,
        FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
        FIRESTORE_COLLECTIONS.CAPA_RECORDS,
        FIRESTORE_COLLECTIONS.VENDOR_RATES,
        FIRESTORE_COLLECTIONS.FACTORY_EXPENSES,
        FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
        FIRESTORE_COLLECTIONS.TOOLING_ASSETS,
        FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS,
        FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS,
        FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
        FIRESTORE_COLLECTIONS.IBR_MTCS,
        FIRESTORE_COLLECTIONS.IBR_LOGS,
        FIRESTORE_COLLECTIONS.IBR_MOVES,
        FIRESTORE_COLLECTIONS.IBR_ORDERS,
        FIRESTORE_COLLECTIONS.PAYROLL_RECORDS,
        FIRESTORE_COLLECTIONS.PRESENCE_SESSIONS,
        FIRESTORE_COLLECTIONS.SYSTEM_COUNTERS,
        FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY,
      ];
      const settled = await Promise.allSettled(
        cols.map(async (c) => {
          const lim = liveWindowLimitFor(c);
          if (c === FIRESTORE_COLLECTIONS.TEAM_MESSAGES && !isAdmin) {
            const chatCol = wsCol(handles.db, c);
            const [grp, snt, rcv] = await Promise.all([
              getDocsFromServer(query(chatCol, where('channel', 'in', [...GROUP_CHANNELS]), limit(lim))),
              getDocsFromServer(query(chatCol, where('senderUid', '==', user.uid), limit(lim))),
              getDocsFromServer(query(chatCol, where('recipientUid', '==', user.uid), limit(lim))),
            ]);
            const seen = new Set<string>();
            grp.docs.forEach((d) => seen.add(d.id));
            snt.docs.forEach((d) => seen.add(d.id));
            rcv.docs.forEach((d) => seen.add(d.id));
            return { size: seen.size };
          }
          if (c === FIRESTORE_COLLECTIONS.PAYROLL_RECORDS && !isAdmin && !canPerformModuleAction(currentMember, false, 'User Master', 'R') && !canPerformModuleAction(currentMember, false, 'Account Master', 'R') && !canPerformModuleAction(currentMember, false, 'Configuration', 'R')) {
            return getDocsFromServer(
              query(wsCol(handles.db, c), where('createdBy', '==', user.uid), limit(lim))
            );
          }
          const useOrderBy = supportsSingleFieldOrderByUpdatedAt(c) && !collectionsWithoutUpdatedAtRef.current.has(c);
          let res = await getDocsFromServer(
            useOrderBy ? query(wsCol(handles.db, c), orderBy('updatedAt', 'desc'), limit(lim)) : query(wsCol(handles.db, c), limit(lim))
          );
          if (useOrderBy && res.empty) {
            const fallbackRes = await getDocsFromServer(query(wsCol(handles.db, c), limit(lim)));
            if (!fallbackRes.empty) {
              collectionsWithoutUpdatedAtRef.current.add(c);
              listenerReattachRef.current[c]?.();
              res = fallbackRes;
            }
          } else if (useOrderBy && res.size < lim) {
            const agg = await getCountFromServer(wsCol(handles.db, c)).catch(() => null);
            const cCount = agg?.data()?.count;
            if (typeof cCount === 'number') {
              collectionServerCountRef.current[c] = cCount;
              if (cCount > res.size) {
                collectionsWithoutUpdatedAtRef.current.add(c);
                listenerReattachRef.current[c]?.();
                res = await getDocsFromServer(query(wsCol(handles.db, c), limit(lim)));
              }
            }
          }
          return res;
        })
      );
      const summary = evaluateServerResyncResults(cols, settled);
      // Do NOT tear down and recreate healthy real-time listeners during Force Sync
      setSyncErrors((prev) => {
        const next = { ...prev };
        cols.forEach((c) => {
          if (!(c in summary.failedCollections)) {
            delete next[c];
          }
        });
        return { ...next, ...summary.failedCollections };
      });
      if (summary.succeededCount > 0) {
        const ts = nowDisplayTime();
        setLastSyncedAt(ts);
        setLastServerSyncAt(ts);
      }
      if (manual) {
        if (summary.allFailed) {
          const firstErr = Object.values(summary.failedCollections)[0] || 'Server unreachable';
          notify(`Force Re-Sync FAILED across all collections: ${firstErr}`, 'error');
        } else if (summary.hasErrors) {
          const failedNames = Object.keys(summary.failedCollections).join(', ');
          notify(
            `Synced ${summary.succeededCount}/${cols.length} collections (${summary.totalDocs} docs). Failed: ${failedNames}.`,
            'error'
          );
        } else if (flushState === 'PENDING_TIMEOUT') {
          notify(
            `Fetched ${summary.totalDocs} server docs, but some local changes are still pending upload. Keep online & retry.`,
            'error'
          );
        } else {
          notify(
            `Server Re-Sync verified ${summary.totalDocs} docs across all ${summary.succeededCount} collections.`,
            'success'
          );
        }
      }
    } catch (err) {
      if (manual) {
        notify(
          formatCloudError(err, 'Force Re-Sync failed.', {
            email: user?.email,
            role: currentMember?.role,
            databaseId: firebaseConfig?.databaseId,
          }),
          'error'
        );
      }
    } finally {
      setIsForceSyncing(false);
      forceResyncInFlightRef.current = false;
    }
  };
  resyncAllRef.current = resyncAll;

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const handleOnline = () => {
      if (offlineGraceTimerRef.current) {
        clearTimeout(offlineGraceTimerRef.current);
        offlineGraceTimerRef.current = null;
      }
      setIsDeviceOffline(false);
      setOfflineGraceElapsed(false);
      const now = Date.now();
      if (handles && user && now >= presenceQuotaBackoffUntilRef.current && now - lastResumeSyncAtRef.current > 300_000) {
        lastResumeSyncAtRef.current = now;
        void resyncAll(false);
      }
    };
    const handleOffline = () => {
      setIsDeviceOffline(true);
      setOfflineGraceElapsed(false);
      if (offlineGraceTimerRef.current) clearTimeout(offlineGraceTimerRef.current);
      offlineGraceTimerRef.current = setTimeout(() => {
        if (typeof navigator !== 'undefined' && !navigator.onLine) {
          setOfflineGraceElapsed(true);
        }
      }, 5000);
    };
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    if (typeof navigator !== 'undefined' && !navigator.onLine) {
      handleOffline();
    }
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      if (offlineGraceTimerRef.current) clearTimeout(offlineGraceTimerRef.current);
    };
  }, [handles, user]);

  useEffect(() => () => {
    disposeSearchWorker();
  }, []);

  const clearLocalCacheAndReload = async (): Promise<void> => {
    const ok = await confirmAction({
      title: 'Clear Local Cache & Reload Server?',
      message:
        'This clears cached offline data on this device and reloads all ERP records live from Firebase Server. Cloud records remain 100% safe.',
      confirmLabel: 'Yes, Clear & Reload',
      cancelLabel: 'No, Cancel',
      tone: 'warning',
    });
    if (!ok) return;
    flushPendingDeletes();
    clearListeners();
    const res = await clearFirestoreLocalCache();
    if (!res.cleared && res.error) {
      notify(`Close other open GVPL ERP tabs if cached data persists (${res.error}). Reloading...`, 'error');
    }
    window.location.reload();
  };

  const markChatThreadRead = (threadKey: string) => {
    if (!threadKey || threadKey.startsWith('DM_PAIR:')) return;
    const latestMsg = user?.uid ? latestMessageMillisForThread(teamMessages, threadKey, user.uid) : 0;
    const stamp = Math.max(Date.now(), latestMsg);
    setChatReadMap((prev) => {
      if ((prev[threadKey] || 0) >= stamp && (prev[threadKey] || 0) > 0) return prev;
      const next = { ...prev, [threadKey]: stamp };
      try {
        localStorage.setItem(CHAT_READ_KEY, JSON.stringify(next));
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };

  const pendingSyncCount = useMemo(
    () => Object.values(pendingWriteCollections).reduce((sum, n) => sum + n, 0),
    [pendingWriteCollections]
  );

  const fromCacheCount = useMemo(
    () => Object.values(fromCacheCollections).filter(Boolean).length,
    [fromCacheCollections]
  );

  const syncStatus: 'SYNCING' | 'LIVE' | 'ERROR' = useMemo(() => {
    if (Object.keys(syncErrors).length > 0) return 'ERROR';
    if (pendingSyncCount > 0) return 'SYNCING';
    if (lastSyncedAt) return 'LIVE';
    return 'SYNCING';
  }, [syncErrors, pendingSyncCount, lastSyncedAt]);

  const saveCompanyInfo = async (info: Omit<CompanyInfo, 'id' | 'memberUids' | 'createdBy'>) => {
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (!isAdmin) {
      const msg = 'Only GVPL Workspace Administrators can update Company Info.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const validation = validateCompanyInfo(info);
    if (!validation.isValid) {
      const msg = validation.hardErrors[0];
      notify(msg, 'error');
      throw new Error(msg);
    }
    try {
      const targetId = companyInfo?.id || FIRESTORE_COLLECTIONS.COMPANY_PRIMARY_DOC_ID;
      const ref = doc(
        handles.db,
        'workspaces',
        ERP_CONSTANTS.WORKSPACE_ID,
        FIRESTORE_COLLECTIONS.COMPANY_INFO,
        targetId
      );
      const cleanInfo = sanitizePayloadForCollection(
        FIRESTORE_COLLECTIONS.COMPANY_INFO,
        info as unknown as Record<string, unknown>
      );

      const existingSnap = await getDoc(ref);
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      if (existingSnap.exists()) {
        await updateDoc(ref, { ...cleanInfo, memberUids: membersList, updatedAt: serverTimestamp() });
      } else {
        await setDoc(ref, {
          ...cleanInfo,
          memberUids: membersList,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
      }
      await writeAudit(handles.db, user, 'Configuration', 'UPDATE', 'Company Info', `Updated company profile for ${info.companyName}`);
      notify('Company Info saved to GVPL Cloud.', 'success');
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save Company Info.');
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const saveValveSerialCounterConfig = async (config: {
    prefix: string;
    padLength: number;
    lastSeq: number;
    overrideAuditReason: string;
  }) => {
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (!isAdmin && !canWriteModule('Configuration') && !canModifyModule('Configuration')) {
      const msg = 'Only Workspace Administrators or Configuration managers can edit Valve Serial numbering.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const cleanPrefix = sanitizeSerialPrefix(config.prefix);
    const cleanPad = clampPadLength(config.padLength);
    const cleanSeq = Math.max(0, Math.floor(Number(config.lastSeq) || 0));
    const cleanReason = String(config.overrideAuditReason || '').trim().slice(0, 300);
    const actorName = String(user.displayName || user.email || 'Admin').slice(0, 120);
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    const ref = doc(
      handles.db,
      'workspaces',
      ERP_CONSTANTS.WORKSPACE_ID,
      'system_counters',
      VALVE_SERIAL_COUNTER_DOC_ID
    );
    try {
      await runTransaction(handles.db, async (tx) => {
        const snap = await tx.get(ref);
        if (snap.exists()) {
          tx.update(ref, {
            prefix: cleanPrefix,
            padLength: cleanPad,
            lastSeq: cleanSeq,
            updatedByName: actorName,
            overrideAuditReason: cleanReason,
            updatedAt: serverTimestamp(),
          });
        } else {
          tx.set(ref, {
            counterType: 'VALVE_SERIAL',
            prefix: cleanPrefix,
            padLength: cleanPad,
            lastSeq: cleanSeq,
            updatedByName: actorName,
            overrideAuditReason: cleanReason,
            lastReservedRange: '',
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
      });
      await writeAudit(
        handles.db,
        user,
        'Configuration',
        'UPDATE',
        'Valve Serial Counter',
        `Set ${cleanPrefix} pad=${cleanPad} lastSeq=${cleanSeq}${cleanReason ? ` (${cleanReason})` : ''}`
      );
      notify(`Valve serial counter updated (${cleanPrefix}, last #${cleanSeq}).`, 'success');
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save Valve Serial counter.');
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const reserveValveSerialSequence = async (count: number): Promise<string[]> => {
    const qty = Math.max(0, Math.ceil(Number(count) || 0));
    if (qty <= 0) return [];
    if (!handles || !user) {
      throw new Error('Not connected to GVPL Cloud. Sign in to reserve Valve Serial numbers.');
    }
    const actorName = String(user.displayName || user.email || 'Staff').slice(0, 120);
    const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
    const ref = doc(
      handles.db,
      'workspaces',
      ERP_CONSTANTS.WORKSPACE_ID,
      'system_counters',
      VALVE_SERIAL_COUNTER_DOC_ID
    );
    const reserved = await runTransaction(handles.db, async (tx) => {
      const snap = await tx.get(ref);
      const data = snap.exists() ? (snap.data() as Record<string, unknown>) : null;
      const prefix = sanitizeSerialPrefix(data?.prefix ? String(data.prefix) : DEFAULT_VALVE_SERIAL_PREFIX);
      const padLength = clampPadLength(data?.padLength !== undefined ? Number(data.padLength) : DEFAULT_VALVE_SERIAL_PAD_LENGTH);
      const currentSeq = Math.max(0, Math.floor(Number(data?.lastSeq) || 0));
      const startSeq = currentSeq + 1;
      const endSeq = currentSeq + qty;
      const serials = generateSequentialSerials(prefix, startSeq, qty, padLength);
      const rangeSummary = formatSerialRangeSummary(serials).slice(0, 120);
      if (snap.exists()) {
        tx.update(ref, {
          lastSeq: endSeq,
          updatedByName: actorName,
          lastReservedRange: rangeSummary,
          updatedAt: serverTimestamp(),
        });
      } else {
        tx.set(ref, {
          counterType: 'VALVE_SERIAL',
          prefix,
          padLength,
          lastSeq: endSeq,
          updatedByName: actorName,
          overrideAuditReason: '',
          lastReservedRange: rangeSummary,
          memberUids: membersList,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
      }
      return serials;
    });
    return reserved;
  };

  const saveDriveRelayConfig = async (patch: {
    driveRelayUrl: string;
    driveRelaySecret: string;
    driveRelayOwnerEmail: string;
  }) => {
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (!isAdmin) {
      const msg = 'Only GVPL Workspace Administrators can update Company 5 TB Drive Relay settings.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    try {
      const targetId = companyInfo?.id || FIRESTORE_COLLECTIONS.COMPANY_PRIMARY_DOC_ID;
      const ref = doc(
        handles.db,
        'workspaces',
        ERP_CONSTANTS.WORKSPACE_ID,
        FIRESTORE_COLLECTIONS.COMPANY_INFO,
        targetId
      );
      const cleanPatch = sanitizePayloadForCollection(FIRESTORE_COLLECTIONS.COMPANY_INFO, {
        driveRelayUrl: patch.driveRelayUrl.trim().slice(0, 500),
        driveRelaySecret: patch.driveRelaySecret.trim().slice(0, 160),
        driveRelayOwnerEmail: patch.driveRelayOwnerEmail.trim().slice(0, 160),
      });
      const existingSnap = await getDoc(ref);
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      if (existingSnap.exists()) {
        await updateDoc(ref, { ...cleanPatch, updatedAt: serverTimestamp() });
      } else {
        const mergedBase = sanitizePayloadForCollection(FIRESTORE_COLLECTIONS.COMPANY_INFO, {
          ...DEFAULT_COMPANY_INFO,
          ...cleanPatch,
        } as unknown as Record<string, unknown>);
        await setDoc(ref, {
          ...mergedBase,
          memberUids: membersList,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
      }
      await writeAudit(
        handles.db,
        user,
        'Configuration',
        'UPDATE',
        'Company 5TB Drive Relay',
        cleanPatch.driveRelayUrl ? 'Configured central 5 TB Drive Relay' : 'Cleared central 5 TB Drive Relay'
      );
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save Company 5 TB Drive Relay settings.');
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const serializeUniversalProfileForFirestore = (p: StorageConnectionProfile) => ({
    id: p.id,
    category: p.category,
    label: p.label.trim().slice(0, 80) || 'Server Profile',
    protocol: p.protocol,
    otherCloudProtocol: p.otherCloudProtocol,
    hostUrl: p.hostUrl.trim().slice(0, 400),
    port: p.port.trim().slice(0, 10),
    rootPath: sanitizeRootFolder(p.rootPath),
    usernameOrClientId: p.usernameOrClientId.trim().slice(0, 200),
    bucketOrContainer: p.bucketOrContainer.trim().slice(0, 120) || 'gvpl-erp',
    region: p.region.trim().slice(0, 64) || 'us-east-1',
    useTls: Boolean(p.useTls),
    allowLanHttp: Boolean(p.allowLanHttp),
    syncMode: p.syncMode,
  });

  const toFirestoreAuditActionWeb = (actionTag: string): AuditLogRecord['action'] => {
    if (actionTag === 'CONFIG_EXPORT') return 'EXPORT';
    if (actionTag === 'SYNC_PULL') return 'RESTORE';
    if (actionTag === 'SYNC_PUSH' || actionTag === 'QUEUE_FLUSH') return 'TRANSFER';
    if (actionTag === 'INTEGRITY_VERIFIED') return 'APPROVE';
    return 'SETTINGS';
  };

  const inferStorageToneWeb = (actionTag: string, summary: string): StorageActivityTone => {
    if (actionTag === 'MIRROR_FAIL' || /failed/i.test(summary)) return 'DANGER';
    if (actionTag === 'QUEUE_ENQUEUED' || /warning/i.test(summary)) return 'WARNING';
    if (
      actionTag === 'MIRROR_RECOVERED' ||
      actionTag === 'QUEUE_FLUSH' ||
      actionTag === 'INTEGRITY_VERIFIED' ||
      actionTag === 'SWITCH' ||
      actionTag === 'CONFIG_EXPORT' ||
      actionTag === 'CONFIG_IMPORT' ||
      actionTag === 'SYNC_PUSH' ||
      actionTag === 'SYNC_PULL'
    ) {
      return 'SUCCESS';
    }
    return 'INFO';
  };

  const recordStorageActivityWeb = (opts: {
    actionTag: string;
    targetLabel: string;
    summary: string;
    tone?: StorageActivityTone;
    writeFirestore?: boolean;
  }) => {
    const actorName = currentMember?.displayName || user?.displayName || user?.email || 'GVPL Admin';
    const entry: StorageActivityEntry = {
      id: `st_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
      timestamp: nowDisplayTime(),
      actorName,
      action: opts.actionTag,
      targetLabel: opts.targetLabel.slice(0, 80),
      summary: opts.summary.slice(0, 260),
      tone: opts.tone || inferStorageToneWeb(opts.actionTag, opts.summary),
    };
    setLocalStorageActivities(appendLocalStorageActivityWeb(entry));
    if (opts.writeFirestore !== false && handles && user) {
      void writeAudit(
        handles.db,
        user,
        'Cloud Storage',
        toFirestoreAuditActionWeb(opts.actionTag),
        `[${opts.actionTag}] ${opts.targetLabel}`.slice(0, 80),
        opts.summary
      );
    }
  };

  const flushOfflineStorageQueue = async (manual = true): Promise<number> => {
    if (offlineQueueSyncingRef.current) return 0;
    const items = await getOfflineQueueItemsWeb();
    setOfflineQueueItems(items);
    if (!items.length) {
      if (manual) notify('Offline storage queue is already empty.', 'info');
      return 0;
    }
    offlineQueueSyncingRef.current = true;
    setOfflineQueueSyncing(true);
    let syncedCount = 0;
    let failedCount = 0;
    let lastErr = '';
    const cfg = universalStorageConfigRef.current;
    const secs = universalStorageSecretsRef.current;

    try {
      for (const item of items) {
        const pair =
          item.profileId === cfg.privateDatabaseProfile.id
            ? { profile: cfg.privateDatabaseProfile, secrets: secs.privateDatabaseSecrets }
            : item.profileId === cfg.otherCloudDatabaseProfile.id
              ? { profile: cfg.otherCloudDatabaseProfile, secrets: secs.otherCloudDatabaseSecrets }
              : item.profileId === cfg.privateFilesProfile.id
                ? { profile: cfg.privateFilesProfile, secrets: secs.privateFilesSecrets }
                : item.profileId === cfg.otherCloudFilesProfile.id
                  ? { profile: cfg.otherCloudFilesProfile, secrets: secs.otherCloudFilesSecrets }
                  : item.kind === 'MIRROR_DOC'
                    ? {
                        profile: item.isOtherCloud ? cfg.otherCloudDatabaseProfile : cfg.privateDatabaseProfile,
                        secrets: item.isOtherCloud ? secs.otherCloudDatabaseSecrets : secs.privateDatabaseSecrets,
                      }
                    : {
                        profile: item.isOtherCloud ? cfg.otherCloudFilesProfile : cfg.privateFilesProfile,
                        secrets: item.isOtherCloud ? secs.otherCloudFilesSecrets : secs.privateFilesSecrets,
                      };

        if (!pair.profile.hostUrl.trim()) {
          failedCount += 1;
          lastErr = `Host URL empty for ${pair.profile.label}`;
          await markOfflineQueueRetryFailedWeb(item.id, lastErr);
          continue;
        }
        try {
          if (item.kind === 'MIRROR_DOC') {
            await mirrorRawJsonToRemoteWeb({
              collectionName: item.collectionName,
              docId: item.docId,
              rawJson: item.payloadJson,
              profile: pair.profile,
              secrets: pair.secrets,
              globalAllowLanHttp: cfg.allowLanHttp,
              lanAllowlist: cfg.lanAllowlistHosts,
              isOtherCloud: item.isOtherCloud,
            });
          } else {
            const bytes = base64ToUint8ArrayWeb(item.payloadJson);
            await uploadBytesToRemoteStorageWeb({
              profile: pair.profile,
              secrets: pair.secrets,
              globalAllowLanHttp: cfg.allowLanHttp,
              lanAllowlist: cfg.lanAllowlistHosts,
              relativePathInsideRoot: item.relativeTreePath,
              fileName: item.fileName,
              bytes,
              mimeType: item.mimeType,
              isOtherCloud: item.isOtherCloud,
            });
          }
          await removeOfflineQueueItemWeb(item.id);
          syncedCount += 1;
        } catch (err) {
          failedCount += 1;
          lastErr = err instanceof Error ? err.message : 'Unreachable';
          await markOfflineQueueRetryFailedWeb(item.id, lastErr);
        }
      }

      const remaining = await getOfflineQueueItemsWeb();
      setOfflineQueueItems(remaining);
      if (syncedCount > 0) {
        const wasFailing = isMirrorInFailureStateWeb();
        if (remaining.length === 0 && wasFailing) {
          setMirrorInFailureStateWeb(false);
          recordStorageActivityWeb({
            actionTag: 'MIRROR_RECOVERED',
            targetLabel: 'Offline Queue',
            summary: `Reconnected & auto-synced all ${syncedCount} cached item(s).`,
            tone: 'SUCCESS',
          });
        } else {
          recordStorageActivityWeb({
            actionTag: 'QUEUE_FLUSH',
            targetLabel: 'Offline Queue',
            summary: `Synced ${syncedCount} cached item(s) to target server (${remaining.length} remaining).`,
            tone: remaining.length === 0 ? 'SUCCESS' : 'WARNING',
          });
        }
        setLiveMirrorStatus((prev) => ({
          ...prev,
          lastMirrorAt: nowDisplayTime(),
          lastMirrorOk: remaining.length === 0,
          lastMessage: remaining.length === 0
            ? `All ${syncedCount} queued items synced`
            : `Synced ${syncedCount}; ${remaining.length} pending`,
        }));
        if (manual) {
          notify(`Auto-Sync flushed ${syncedCount} item(s). ${remaining.length} remaining.`, 'success');
        }
      } else if (manual && failedCount > 0) {
        notify(`Queue sync deferred (${failedCount} unreachable): ${lastErr}`, 'error');
      }
      return syncedCount;
    } finally {
      offlineQueueSyncingRef.current = false;
      setOfflineQueueSyncing(false);
    }
  };

  useEffect(() => {
    const onOnline = () => {
      if (offlineQueueRef.current.length > 0 && !offlineQueueSyncingRef.current) {
        void flushOfflineStorageQueue(false);
      }
    };
    window.addEventListener('online', onOnline);
    const timer = window.setInterval(() => {
      if (typeof navigator !== 'undefined' && navigator.onLine && offlineQueueRef.current.length > 0 && !offlineQueueSyncingRef.current) {
        void flushOfflineStorageQueue(false);
      }
    }, 30_000);
    return () => {
      window.removeEventListener('online', onOnline);
      window.clearInterval(timer);
    };
  }, []);

  const mirrorRecordNonBlockingWeb = async (
    collectionName: string,
    docId: string,
    payload: Record<string, unknown>
  ): Promise<void> => {
    const cfg = universalStorageConfigRef.current;
    const secs = universalStorageSecretsRef.current;
    const mirrorIsOther =
      cfg.liveMirrorTarget === 'OTHER_CLOUD' ||
      (cfg.liveMirrorTarget === 'NONE' && cfg.otherCloudDatabaseProfile.syncMode === 'LIVE_MIRROR');
    const mirrorIsPrivate =
      cfg.liveMirrorTarget === 'PRIVATE_SERVER' ||
      (cfg.liveMirrorTarget === 'NONE' && cfg.privateDatabaseProfile.syncMode === 'LIVE_MIRROR');
    if (!mirrorIsOther && !mirrorIsPrivate) return;
    const targetProfile = mirrorIsOther ? cfg.otherCloudDatabaseProfile : cfg.privateDatabaseProfile;
    const targetSecrets = mirrorIsOther ? secs.otherCloudDatabaseSecrets : secs.privateDatabaseSecrets;
    if (!targetProfile.hostUrl.trim()) return;
    setLiveMirrorStatus((prev) => ({ ...prev, pendingCount: prev.pendingCount + 1 }));
    const rawJson = buildMirrorEnvelopeJsonWeb(collectionName, docId, payload);
    try {
      await mirrorRawJsonToRemoteWeb({
        collectionName,
        docId,
        rawJson,
        profile: targetProfile,
        secrets: targetSecrets,
        globalAllowLanHttp: cfg.allowLanHttp,
        lanAllowlist: cfg.lanAllowlistHosts,
        isOtherCloud: mirrorIsOther,
      });
      if (isMirrorInFailureStateWeb()) {
        setMirrorInFailureStateWeb(false);
        recordStorageActivityWeb({
          actionTag: 'MIRROR_RECOVERED',
          targetLabel: targetProfile.label,
          summary: `Live Mirror recovered on ${collectionName}/${docId} -> ${targetProfile.label}`,
          tone: 'SUCCESS',
        });
      }
      setLiveMirrorStatus((prev) => ({
        pendingCount: Math.max(0, prev.pendingCount - 1),
        lastMirrorAt: nowDisplayTime(),
        lastMirrorOk: true,
        lastMessage: `Mirrored ${collectionName}/${docId} to ${targetProfile.label}`,
      }));
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Mirror failed';
      const payloadBytes = new TextEncoder().encode(rawJson);
      const qItem: OfflineStorageQueueItem = {
        id: `q_doc_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
        kind: 'MIRROR_DOC',
        profileId: targetProfile.id,
        isOtherCloud: mirrorIsOther,
        collectionName,
        docId,
        payloadJson: rawJson,
        relativeTreePath: `System_Backups/Database_JSON_Snapshots/live_docs/${sanitizePathSegment(collectionName, 'collection')}/${sanitizePathSegment(docId, 'doc')}.json`,
        fileName: `${sanitizePathSegment(docId, 'doc')}.json`,
        mimeType: 'application/json',
        sizeBytes: payloadBytes.byteLength,
        sha256Hex: await sha256HexWeb(payloadBytes).catch(() => ''),
        createdAtIso: nowDisplayTime(),
        retryCount: 1,
        lastError: errMsg.slice(0, 220),
      };
      const updated = await enqueueOfflineQueueItemWeb(qItem);
      setOfflineQueueItems(updated);
      if (!isMirrorInFailureStateWeb()) {
        setMirrorInFailureStateWeb(true);
        recordStorageActivityWeb({
          actionTag: 'MIRROR_FAIL',
          targetLabel: targetProfile.label,
          summary: `Live Mirror unreachable (${errMsg}). Cached in encrypted offline queue (${updated.length} pending).`,
          tone: 'DANGER',
        });
      }
      setLiveMirrorStatus((prev) => ({
        pendingCount: Math.max(0, prev.pendingCount - 1),
        lastMirrorAt: nowDisplayTime(),
        lastMirrorOk: false,
        lastMessage: `Queued offline (${updated.length} pending): ${errMsg.slice(0, 90)}`,
      }));
    }
  };

  const saveUniversalStorageSettings = async (
    config: UniversalStoragePublicConfig,
    secrets?: UniversalStorageAdminSecrets
  ): Promise<void> => {
    lastFailedStorageRetryRef.current = () => saveUniversalStorageSettings(config, secrets);
    setStorageLastDiagnostic(null);
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      setStorageLastDiagnostic(classifyStorageErrorWeb('Save Storage Profile', msg));
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (!isAdmin) {
      const msg = 'Only GVPL Workspace Administrators can modify Universal Storage settings.';
      setStorageLastDiagnostic(classifyStorageErrorWeb('Save Storage Profile', msg));
      notify(msg, 'error');
      throw new Error(msg);
    }
    const actorName = currentMember?.displayName || user.displayName || 'GVPL Admin';
    const membersList = Array.from(new Set([user.uid, ...activeMemberUids].filter(Boolean))).slice(0, 95);
    try {
      const pubRef = doc(
        handles.db,
        'workspaces',
        ERP_CONSTANTS.WORKSPACE_ID,
        STORAGE_CONFIG_COLLECTION,
        STORAGE_CONFIG_PUBLIC_DOC
      );
      const existingPub = await getDocFromServer(pubRef).catch(() => getDoc(pubRef));
      const pubPayload: Record<string, unknown> = {
        activeDatabaseProvider: config.activeDatabaseProvider,
        activeFileProvider: config.activeFileProvider,
        databaseSyncMode: config.databaseSyncMode,
        fileSyncMode: config.fileSyncMode,
        liveMirrorTarget: config.liveMirrorTarget,
        allowLanHttp: Boolean(config.allowLanHttp),
        lanAllowlistHosts: config.lanAllowlistHosts.map((h) => h.trim()).filter(Boolean).slice(0, 30),
        privateDatabaseProfile: serializeUniversalProfileForFirestore(config.privateDatabaseProfile),
        privateFilesProfile: serializeUniversalProfileForFirestore(config.privateFilesProfile),
        otherCloudDatabaseProfile: serializeUniversalProfileForFirestore(config.otherCloudDatabaseProfile),
        otherCloudFilesProfile: serializeUniversalProfileForFirestore(config.otherCloudFilesProfile),
        updatedByName: actorName.slice(0, 120),
        memberUids: membersList,
        updatedAt: serverTimestamp(),
      };
      if (existingPub.exists()) {
        const existingData = existingPub.data() as Record<string, unknown> | undefined;
        const patch: Record<string, unknown> = { ...pubPayload };
        if (!existingData?.createdBy) {
          patch.createdBy = user.uid;
        }
        if (!existingData?.createdAt) {
          patch.createdAt = serverTimestamp();
        }
        await updateDoc(pubRef, patch);
      } else {
        await setDoc(pubRef, {
          ...pubPayload,
          createdBy: user.uid,
          createdAt: serverTimestamp(),
        });
      }

      hasCloudPublicSnapshotRef.current = true;
      setUniversalStorageConfig(config);
      void saveCachedStorageConfigWeb(config);

      if (secrets) {
        const secRef = doc(
          handles.db,
          'workspaces',
          ERP_CONSTANTS.WORKSPACE_ID,
          STORAGE_CONFIG_COLLECTION,
          STORAGE_CONFIG_SECRETS_DOC
        );
        const cleanSec = (s: StorageProfileSecrets) => ({
          passwordOrToken: s.passwordOrToken.trim().slice(0, 512),
          secretAccessKey: s.secretAccessKey.trim().slice(0, 512),
          customHeadersJson: s.customHeadersJson.trim().slice(0, 2000) || '{}',
        });
        const existingSec = await getDocFromServer(secRef).catch(() => getDoc(secRef));
        const serverBaseline = existingSec.exists()
          ? parseUniversalAdminStorageSecrets(existingSec.data() as Record<string, unknown>)
          : universalStorageSecretsRef.current;
        const mergedSecrets = mergePreservingMaskedSecretsWeb(
          secrets,
          serverBaseline,
          !hasCloudSecretsSnapshotRef.current
        );
        const secPayload: Record<string, unknown> = {
          privateDatabaseSecrets: cleanSec(mergedSecrets.privateDatabaseSecrets),
          privateFilesSecrets: cleanSec(mergedSecrets.privateFilesSecrets),
          otherCloudDatabaseSecrets: cleanSec(mergedSecrets.otherCloudDatabaseSecrets),
          otherCloudFilesSecrets: cleanSec(mergedSecrets.otherCloudFilesSecrets),
          updatedByName: actorName.slice(0, 120),
          memberUids: membersList,
          updatedAt: serverTimestamp(),
        };
        if (existingSec.exists()) {
          const existingSecData = existingSec.data() as Record<string, unknown> | undefined;
          const secPatch: Record<string, unknown> = { ...secPayload };
          if (!existingSecData?.createdBy) {
            secPatch.createdBy = user.uid;
          }
          if (!existingSecData?.createdAt) {
            secPatch.createdAt = serverTimestamp();
          }
          await updateDoc(secRef, secPatch);
        } else {
          await setDoc(secRef, {
            ...secPayload,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
          });
        }
        hasCloudSecretsSnapshotRef.current = true;
        setUniversalStorageSecrets(mergedSecrets);
        void saveCachedStorageSecretsWeb(mergedSecrets);
      }

      setStorageLastDiagnostic(null);
      recordStorageActivityWeb({
        actionTag: 'SETTINGS_SAVED',
        targetLabel: 'Universal Storage',
        summary: `Saved storage config (DB=${config.activeDatabaseProvider}, Files=${config.activeFileProvider}, Mirror=${config.liveMirrorTarget})`,
        tone: 'INFO',
      });
      notify('Universal Multi-Storage settings saved.', 'success');
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save Universal Multi-Storage settings.');
      setStorageLastDiagnostic(classifyStorageErrorWeb('Save Storage Profile', msg));
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const exportEncryptedStorageConfig = async (
    draftConfig: UniversalStoragePublicConfig,
    draftSecrets: UniversalStorageAdminSecrets,
    passphrase: string
  ): Promise<string> => {
    if (!isAdmin) {
      const msg = 'Only GVPL Workspace Admin can export encrypted storage settings & secrets.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const actorName = currentMember?.displayName || user?.displayName || 'GVPL Admin';
    const jsonText = await encryptStorageConfigBundleWeb({
      config: draftConfig,
      secrets: draftSecrets,
      passphrase,
      exportedBy: actorName,
    });
    recordStorageActivityWeb({
      actionTag: 'CONFIG_EXPORT',
      targetLabel: 'AES-256 Vault',
      summary: `Exported password-encrypted storage & secret vault (.gvplcfg.json) by ${actorName}`,
      tone: 'SUCCESS',
    });
    notify('Encrypted storage configuration exported (.gvplcfg.json).', 'success');
    return jsonText;
  };

  const previewEncryptedStorageConfig = async (
    encryptedJsonText: string,
    passphrase: string
  ): Promise<DecryptedStorageBundle> => {
    if (!isAdmin) {
      throw new Error('Only GVPL Workspace Admin can import encrypted storage settings.');
    }
    return decryptStorageConfigBundleWeb(encryptedJsonText, passphrase);
  };

  const applyImportedStorageConfigBundle = async (bundle: DecryptedStorageBundle): Promise<void> => {
    await saveUniversalStorageSettings(bundle.config, bundle.secrets);
    recordStorageActivityWeb({
      actionTag: 'CONFIG_IMPORT',
      targetLabel: bundle.config.privateDatabaseProfile.label,
      summary: `Imported encrypted config (exported by ${bundle.exportedBy || 'Admin'}); DB=${bundle.config.activeDatabaseProvider}, Files=${bundle.config.activeFileProvider}`,
      tone: 'SUCCESS',
    });
    notify('Imported & activated encrypted storage configuration.', 'success');
  };

  const testUniversalStorageConnection = async (
    profile: StorageConnectionProfile,
    secrets: StorageProfileSecrets,
    globalAllowLanHttp: boolean,
    lanAllowlist: string[],
    isOtherCloud = false
  ): Promise<ConnectionTestResult> => {
    lastFailedStorageRetryRef.current = () =>
      testUniversalStorageConnection(profile, secrets, globalAllowLanHttp, lanAllowlist, isOtherCloud);
    setStorageLastDiagnostic(null);
    setTestingStorageProfileId(profile.id);
    try {
      const res = await testStorageConnectionWeb(profile, secrets, globalAllowLanHttp, lanAllowlist, isOtherCloud);
      setStorageConnectionResults((prev) => ({ ...prev, [profile.id]: res }));
      if (res.status !== 'CONNECTED') {
        setStorageLastDiagnostic(classifyStorageErrorWeb(`Test Live Connection (${profile.label})`, res.message));
      }
      notify(res.message, res.status === 'CONNECTED' ? 'success' : 'error');
      if (res.status === 'CONNECTED' && offlineQueueRef.current.length > 0) {
        void flushOfflineStorageQueue(false);
      }
      return res;
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Live connection probe failed.';
      setStorageLastDiagnostic(classifyStorageErrorWeb(`Test Live Connection (${profile.label})`, msg));
      notify(msg, 'error');
      return {
        status: 'FAILED',
        latencyMs: 0,
        canRead: false,
        canWrite: false,
        freeBytes: null,
        totalBytes: null,
        message: msg,
        testedAt: new Date().toISOString(),
      };
    } finally {
      setTestingStorageProfileId(null);
    }
  };

  const activateDatabaseProvider = async (
    provider: DatabaseProviderType,
    customCfg?: FirebaseWebConfig,
    draftOverride?: { config?: UniversalStoragePublicConfig; secrets?: UniversalStorageAdminSecrets }
  ): Promise<void> => {
    if (!isAdmin) {
      notify('Only GVPL Admin can hot-swap the active Database provider.', 'error');
      return;
    }
    if (switchingStorageRef.current || universalTransferProgress?.running) return;
    lastFailedStorageRetryRef.current = () => activateDatabaseProvider(provider, customCfg, draftOverride);
    setStorageLastDiagnostic(null);
    switchingStorageRef.current = true;
    setSwitchingStorageProvider(true);
    try {
      const cfg = draftOverride?.config || universalStorageConfigRef.current;
      const secs = draftOverride?.secrets || universalStorageSecretsRef.current;
      if (provider === 'FIREBASE_PRIMARY') {
        await saveUniversalStorageSettings(
          {
            ...cfg,
            activeDatabaseProvider: 'FIREBASE_PRIMARY',
            databaseSyncMode: 'ACTIVE_PRIMARY',
          },
          draftOverride?.secrets
        );
        const primarySnap = getPrimarySnapshotConfig();
        setActiveStorageProfile('PRIMARY');
        if (primarySnap) {
          await configureFirebase(primarySnap);
        }
        recordStorageActivityWeb({
          actionTag: 'SWITCH',
          targetLabel: 'Firebase Primary',
          summary: 'Hot-swapped active Database to Primary Firebase',
          tone: 'SUCCESS',
        });
        notify('Hot-swapped active Database to Primary Firebase. Google Sign-In & Gemini AI stay active.', 'success');
        return;
      }
      if (provider === 'FIREBASE_CUSTOM') {
        if (!customCfg?.projectId?.trim() || !customCfg?.apiKey?.trim()) {
          const msg = 'Enter Custom Firebase Project ID & API Key first.';
          setStorageLastDiagnostic(classifyStorageErrorWeb('Switch Custom Firebase', msg));
          notify(msg, 'error');
          return;
        }
        if (firebaseConfig && isPrimaryGvplDatabase(firebaseConfig.projectId)) {
          savePrimarySnapshotConfig(firebaseConfig);
        }
        await testSecondaryFirebaseConnection(customCfg);
        saveBackupFirebaseConfig(customCfg);
        await saveUniversalStorageSettings(
          {
            ...cfg,
            activeDatabaseProvider: 'FIREBASE_CUSTOM',
            databaseSyncMode: 'ACTIVE_PRIMARY',
          },
          draftOverride?.secrets
        );
        setActiveStorageProfile('CUSTOM_BACKUP');
        await configureFirebase({
          ...customCfg,
          authDomain: (customCfg.authDomain || `${customCfg.projectId.trim()}.firebaseapp.com`).trim(),
          storageBucket: (customCfg.storageBucket || `${customCfg.projectId.trim()}.firebasestorage.app`).trim(),
          databaseId: customCfg.databaseId?.trim() || '(default)',
        });
        recordStorageActivityWeb({
          actionTag: 'SWITCH',
          targetLabel: customCfg.projectId,
          summary: `Hot-swapped active Database to Custom Backup Firebase (${customCfg.projectId})`,
          tone: 'SUCCESS',
        });
        notify(`Hot-swapped active Database to Custom Firebase (${customCfg.projectId}).`, 'success');
        return;
      }

      const isOther = provider === 'OTHER_CLOUD';
      const profile = isOther ? cfg.otherCloudDatabaseProfile : cfg.privateDatabaseProfile;
      const sec = isOther ? secs.otherCloudDatabaseSecrets : secs.privateDatabaseSecrets;
      const probe = await testUniversalStorageConnection(
        profile,
        sec,
        cfg.allowLanHttp,
        cfg.lanAllowlistHosts,
        isOther
      );
      if (probe.status !== 'CONNECTED') {
        setStorageLastDiagnostic(classifyStorageErrorWeb(`Activate ${provider}`, probe.message));
        notify(`Cannot switch Database: ${probe.message}`, 'error');
        return;
      }
      await saveUniversalStorageSettings(
        {
          ...cfg,
          activeDatabaseProvider: provider,
          databaseSyncMode: 'ACTIVE_PRIMARY',
        },
        draftOverride?.secrets
      );
      recordStorageActivityWeb({
        actionTag: 'SWITCH',
        targetLabel: profile.label,
        summary: `Hot-swapped active Database to ${profile.label} (${provider})`,
        tone: 'SUCCESS',
      });
      notify(`Hot-swapped active Database to ${profile.label}. Google Sign-In & Gemini AI stay active.`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed switching Database provider.';
      setStorageLastDiagnostic(classifyStorageErrorWeb(`Switch Database (${provider})`, msg));
      notify(msg, 'error');
    } finally {
      switchingStorageRef.current = false;
      setSwitchingStorageProvider(false);
    }
  };

  const activateFileProvider = async (
    provider: FileProviderType,
    draftOverride?: { config?: UniversalStoragePublicConfig; secrets?: UniversalStorageAdminSecrets }
  ): Promise<void> => {
    if (!isAdmin) {
      notify('Only GVPL Admin can hot-swap the active File Vault provider.', 'error');
      return;
    }
    if (switchingStorageRef.current || universalTransferProgress?.running) return;
    lastFailedStorageRetryRef.current = () => activateFileProvider(provider, draftOverride);
    setStorageLastDiagnostic(null);
    switchingStorageRef.current = true;
    setSwitchingStorageProvider(true);
    try {
      const cfg = draftOverride?.config || universalStorageConfigRef.current;
      const secs = draftOverride?.secrets || universalStorageSecretsRef.current;
      if (provider !== 'GOOGLE_DRIVE') {
        const isOther = provider === 'OTHER_CLOUD';
        const profile = isOther ? cfg.otherCloudFilesProfile : cfg.privateFilesProfile;
        const sec = isOther ? secs.otherCloudFilesSecrets : secs.privateFilesSecrets;
        const probe = await testUniversalStorageConnection(
          profile,
          sec,
          cfg.allowLanHttp,
          cfg.lanAllowlistHosts,
          isOther
        );
        if (probe.status !== 'CONNECTED') {
          setStorageLastDiagnostic(classifyStorageErrorWeb(`Switch File Vault (${provider})`, probe.message));
          notify(`Cannot switch File Vault: ${probe.message}`, 'error');
          return;
        }
      }
      await saveUniversalStorageSettings(
        {
          ...cfg,
          activeFileProvider: provider,
          fileSyncMode: 'ACTIVE_PRIMARY',
        },
        draftOverride?.secrets
      );
      recordStorageActivityWeb({
        actionTag: 'SWITCH',
        targetLabel: provider,
        summary: `Hot-swapped active File Vault to ${provider}`,
        tone: 'SUCCESS',
      });
      notify(`Hot-swapped File Vault to ${provider}. All future PDFs & MTCs save inside GVPL_ERP/ tree folders.`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed switching File Vault provider.';
      setStorageLastDiagnostic(classifyStorageErrorWeb(`Switch File Vault (${provider})`, msg));
      notify(msg, 'error');
    } finally {
      switchingStorageRef.current = false;
      setSwitchingStorageProvider(false);
    }
  };

  const runTwoWayStorageSync = async (
    direction: 'PUSH' | 'PULL',
    isOtherCloud = false,
    resumeFromCheckpoint = true
  ): Promise<number> => {
    if (!handles || !user || !isAdmin) {
      const msg = 'Admin login & active Firestore connection required for 2-Way Storage Sync.';
      setStorageLastDiagnostic(classifyStorageErrorWeb(`2-Way ${direction} Sync`, msg));
      notify(msg, 'error');
      return 0;
    }
    if (switchingStorageRef.current || universalTransferProgress?.running) return 0;
    lastFailedStorageRetryRef.current = () => runTwoWayStorageSync(direction, isOtherCloud, resumeFromCheckpoint);
    setStorageLastDiagnostic(null);
    switchingStorageRef.current = true;
    setSwitchingStorageProvider(true);
    const cfg = universalStorageConfigRef.current;
    const secs = universalStorageSecretsRef.current;
    const profile = isOtherCloud ? cfg.otherCloudDatabaseProfile : cfg.privateDatabaseProfile;
    const secrets = isOtherCloud ? secs.otherCloudDatabaseSecrets : secs.privateDatabaseSecrets;
    const existingChk = resumeFromCheckpoint
      ? migrationCheckpoint
      : (() => {
          clearMigrationCheckpointWeb();
          setMigrationCheckpoint(null);
          return null;
        })();

    const saveChk = (chk: MigrationCheckpoint) => {
      saveMigrationCheckpointWeb(chk);
      setMigrationCheckpoint(chk);
    };
    const clearChk = () => {
      clearMigrationCheckpointWeb();
      setMigrationCheckpoint(null);
    };

    try {
      const report =
        direction === 'PULL'
          ? await pullCollectionsWithIntegrityWeb({
              targetDb: handles.db,
              profile,
              secrets,
              globalAllowLanHttp: cfg.allowLanHttp,
              lanAllowlist: cfg.lanAllowlistHosts,
              isOtherCloud,
              existingCheckpoint: existingChk,
              onCheckpointSaved: saveChk,
              onCheckpointCleared: clearChk,
              onProgress: setUniversalTransferProgress,
            })
          : await pushCollectionsWithIntegrityWeb({
              sourceDb: handles.db,
              profile,
              secrets,
              globalAllowLanHttp: cfg.allowLanHttp,
              lanAllowlist: cfg.lanAllowlistHosts,
              isOtherCloud,
              existingCheckpoint: existingChk,
              onCheckpointSaved: saveChk,
              onCheckpointCleared: clearChk,
              onProgress: setUniversalTransferProgress,
            });
      setMigrationIntegrityReport(report);
      setStorageLastDiagnostic(null);
      const actionTag = direction === 'PULL' ? 'SYNC_PULL' : 'SYNC_PUSH';
      recordStorageActivityWeb({
        actionTag,
        targetLabel: profile.label,
        summary: `Verified ${report.direction}: ${report.totalDocs} docs across ${report.verifiedCollections}/${report.totalCollections} collections (SHA-256 ${report.manifestSha256.slice(0, 12)}). Source preserved by Safety Lock.`,
        tone: 'SUCCESS',
      });
      if (direction === 'PULL') {
        await resyncAll(false);
      }
      notify(
        `2-Way ${report.direction} verified (${report.verifiedCollections}/${report.totalCollections} SHA-256 matched). Source data protected.`,
        'success'
      );
      return report.totalDocs;
    } catch (err) {
      const msg = err instanceof Error ? err.message : '2-Way Sync failed';
      setStorageLastDiagnostic(classifyStorageErrorWeb(`2-Way ${direction} Sync`, msg));
      const chkCount = getMigrationCheckpointWeb()?.completedCollections.length || 0;
      recordStorageActivityWeb({
        actionTag: direction === 'PULL' ? 'SYNC_PULL' : 'SYNC_PUSH',
        targetLabel: profile.label,
        summary: `2-Way ${direction} paused at ${chkCount}/36 collections (resume checkpoint saved): ${msg}`,
        tone: 'WARNING',
      });
      notify(msg, 'error');
      throw err;
    } finally {
      switchingStorageRef.current = false;
      setSwitchingStorageProvider(false);
    }
  };

  const discardMigrationCheckpoint = () => {
    clearMigrationCheckpointWeb();
    setMigrationCheckpoint(null);
    notify('Cleared saved migration resume checkpoint.', 'info');
  };

  const confirmMigrationIntegritySafetyLock = async (): Promise<void> => {
    if (!isAdmin) {
      notify('Only Workspace Admin can confirm migration integrity verification.', 'error');
      return;
    }
    const current = migrationIntegrityReport;
    if (!current) return;
    const adminName = currentMember?.displayName || user?.displayName || 'GVPL Admin';
    const ts = nowDisplayTime();
    setMigrationIntegrityReport({
      ...current,
      adminVerifiedSafetyUnlock: true,
      verifiedByAdmin: adminName,
      verifiedAtIso: ts,
    });
    recordStorageActivityWeb({
      actionTag: 'INTEGRITY_VERIFIED',
      targetLabel: current.profileLabel,
      summary: `Admin ${adminName} verified ${current.direction} SHA-256 manifest (${current.manifestSha256.slice(0, 12)}) for ${current.totalDocs} docs. Source preserved.`,
      tone: 'SUCCESS',
    });
    notify(`Integrity verification recorded by ${adminName}. Source data remains safely untouched.`, 'success');
  };

  const uploadFileToActiveStorage = async (
    file: File,
    opts?: { categoryPrefix?: string; refNo?: string }
  ) => {
    const cfg = universalStorageConfigRef.current;
    const secs = universalStorageSecretsRef.current;
    const activeProvider = cfg.activeFileProvider;
    const categoryPrefix = opts?.categoryPrefix || 'PDF_VAULT';
    const refNo = opts?.refNo || '';

    if (activeProvider === 'PRIVATE_SERVER' || activeProvider === 'OTHER_CLOUD') {
      const isOther = activeProvider === 'OTHER_CLOUD';
      const profile = isOther ? cfg.otherCloudFilesProfile : cfg.privateFilesProfile;
      const secrets = isOther ? secs.otherCloudFilesSecrets : secs.privateFilesSecrets;
      try {
        const remote = await uploadFileToRemoteStorageWeb({
          file,
          profile,
          secrets,
          globalAllowLanHttp: cfg.allowLanHttp,
          lanAllowlist: cfg.lanAllowlistHosts,
          categoryPrefix,
          refNo,
          isOtherCloud: isOther,
        });
        notify(`Saved to ${profile.label}: ${remote.name} (${formatStorageBytes(remote.sizeBytes)})`, 'success');
        return {
          attachmentString: remote.attachmentString,
          name: remote.name,
          sizeBytes: remote.sizeBytes,
          viewUrl: remote.viewUrl,
          providerLabel: profile.label,
          treePath: remote.treePath,
        };
      } catch (uploadErr) {
        if (file.size <= 10 * 1024 * 1024) {
          const bytes = new Uint8Array(await file.arrayBuffer());
          const folder = resolveErpTreeFolder(categoryPrefix, refNo);
          const safeFileName = buildStorageFileName(file.name, categoryPrefix, refNo);
          const relPath = `${folder.relativePath}/${safeFileName}`;
          const cleanRoot = sanitizeRootFolder(profile.rootPath);
          const fullTreePath = `${cleanRoot}/${relPath}`;
          const mimeType = file.type || (file.name.toLowerCase().endsWith('.pdf') ? 'application/pdf' : 'application/octet-stream');
          const queueItem: OfflineStorageQueueItem = {
            id: `q_file_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
            kind: 'FILE_UPLOAD',
            profileId: profile.id,
            isOtherCloud: isOther,
            collectionName: '',
            docId: '',
            payloadJson: uint8ArrayToBase64Web(bytes),
            relativeTreePath: relPath,
            fileName: safeFileName,
            mimeType,
            sizeBytes: bytes.byteLength,
            sha256Hex: await sha256HexWeb(bytes).catch(() => ''),
            createdAtIso: nowDisplayTime(),
            retryCount: 1,
            lastError: uploadErr instanceof Error ? uploadErr.message.slice(0, 220) : 'Unreachable',
          };
          const updated = await enqueueOfflineQueueItemWeb(queueItem);
          setOfflineQueueItems(updated);
          recordStorageActivityWeb({
            actionTag: 'QUEUE_ENQUEUED',
            targetLabel: profile.label,
            summary: `Cached ${safeFileName} (${formatStorageBytes(bytes.byteLength)}) in encrypted offline queue (${updated.length} pending)`,
            tone: 'WARNING',
          });
          const queuedAttachment = buildUniversalAttachmentString({
            providerType: activeProvider,
            providerLabel: `${profile.label} (Queued Offline)`,
            fileId: fullTreePath,
            name: safeFileName,
            sizeBytes: bytes.byteLength,
            mimeType,
            viewUrl: `queued://${fullTreePath}`,
            treePath: fullTreePath,
          });
          notify(`Server unreachable. Cached ${safeFileName} in encrypted offline queue (${updated.length} pending).`, 'info');
          return {
            attachmentString: queuedAttachment,
            name: safeFileName,
            sizeBytes: bytes.byteLength,
            viewUrl: `queued://${fullTreePath}`,
            providerLabel: `${profile.label} (Queued Offline)`,
            treePath: fullTreePath,
          };
        }
        throw uploadErr;
      }
    }

    // GOOGLE_DRIVE primary path (Company 5 TB Relay -> Personal Drive OAuth)
    const relayActive = hasActiveDriveRelay(companyInfo);
    let uploaded;
    if (relayActive && companyInfo?.driveRelayUrl && companyInfo?.driveRelaySecret) {
      uploaded = await uploadFileViaCompanyDriveRelay(
        companyInfo.driveRelayUrl,
        companyInfo.driveRelaySecret,
        file,
        { categoryPrefix, refNo }
      );
    } else {
      let session = driveSession?.accessToken ? driveSession : await connectGoogleDrive();
      try {
        uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
          categoryPrefix,
          refNo,
        });
      } catch (firstErr) {
        const msg = firstErr instanceof Error ? firstErr.message.toLowerCase() : '';
        if (msg.includes('expired') || msg.includes('401')) {
          session = await connectGoogleDrive();
          uploaded = await uploadFileToGoogleDrive(session.accessToken, file, {
            categoryPrefix,
            refNo,
          });
        } else {
          throw firstErr;
        }
      }
    }

    const attachmentString = buildDriveAttachmentUrl(uploaded);
    const treePath = buildStorageFilePath({
      categoryPrefix,
      refNo,
      originalFileName: uploaded.name,
    });
    const destLabel = relayActive ? 'Company 5 TB Google Drive' : 'Google Drive';
    notify(`Saved to ${destLabel}: ${uploaded.name} (${formatStorageBytes(uploaded.sizeBytes)})`, 'success');

    // Non-blocking Live Mirror copy to Private Server / Other Cloud when enabled
    const mirrorIsOther =
      cfg.liveMirrorTarget === 'OTHER_CLOUD' ||
      (cfg.liveMirrorTarget === 'NONE' && cfg.otherCloudFilesProfile.syncMode === 'LIVE_MIRROR');
    const mirrorIsPrivate =
      cfg.liveMirrorTarget === 'PRIVATE_SERVER' ||
      (cfg.liveMirrorTarget === 'NONE' && cfg.privateFilesProfile.syncMode === 'LIVE_MIRROR');
    if (mirrorIsOther || mirrorIsPrivate) {
      const mProfile = mirrorIsOther ? cfg.otherCloudFilesProfile : cfg.privateFilesProfile;
      const mSecrets = mirrorIsOther ? secs.otherCloudFilesSecrets : secs.privateFilesSecrets;
      if (mProfile.hostUrl.trim()) {
        setLiveMirrorStatus((prev) => ({ ...prev, pendingCount: prev.pendingCount + 1 }));
        void uploadFileToRemoteStorageWeb({
          file,
          profile: mProfile,
          secrets: mSecrets,
          globalAllowLanHttp: cfg.allowLanHttp,
          lanAllowlist: cfg.lanAllowlistHosts,
          categoryPrefix,
          refNo,
          isOtherCloud: mirrorIsOther,
        })
          .then((mirrored) => {
            if (isMirrorInFailureStateWeb()) {
              setMirrorInFailureStateWeb(false);
              recordStorageActivityWeb({
                actionTag: 'MIRROR_RECOVERED',
                targetLabel: mProfile.label,
                summary: `File Live Mirror recovered on ${mirrored.name}`,
                tone: 'SUCCESS',
              });
            }
            setLiveMirrorStatus((prev) => ({
              pendingCount: Math.max(0, prev.pendingCount - 1),
              lastMirrorAt: nowDisplayTime(),
              lastMirrorOk: true,
              lastMessage: `Mirrored ${mirrored.name} to ${mProfile.label}`,
            }));
          })
          .catch(async (mirrorErr) => {
            const errMsg = mirrorErr instanceof Error ? mirrorErr.message : 'Mirror failed';
            let qSize = offlineQueueRef.current.length;
            if (file.size <= 10 * 1024 * 1024) {
              const bytes = new Uint8Array(await file.arrayBuffer());
              const folder = resolveErpTreeFolder(categoryPrefix, refNo);
              const safeFileName = buildStorageFileName(file.name, categoryPrefix, refNo);
              const relPath = `${folder.relativePath}/${safeFileName}`;
              const qItem: OfflineStorageQueueItem = {
                id: `q_mfile_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
                kind: 'FILE_UPLOAD',
                profileId: mProfile.id,
                isOtherCloud: mirrorIsOther,
                collectionName: '',
                docId: '',
                payloadJson: uint8ArrayToBase64Web(bytes),
                relativeTreePath: relPath,
                fileName: safeFileName,
                mimeType: file.type || 'application/octet-stream',
                sizeBytes: bytes.byteLength,
                sha256Hex: await sha256HexWeb(bytes).catch(() => ''),
                createdAtIso: nowDisplayTime(),
                retryCount: 1,
                lastError: errMsg.slice(0, 220),
              };
              const updated = await enqueueOfflineQueueItemWeb(qItem);
              setOfflineQueueItems(updated);
              qSize = updated.length;
              if (!isMirrorInFailureStateWeb()) {
                setMirrorInFailureStateWeb(true);
                recordStorageActivityWeb({
                  actionTag: 'MIRROR_FAIL',
                  targetLabel: mProfile.label,
                  summary: `File mirror unreachable (${errMsg}). Cached ${safeFileName} in offline queue (${qSize} pending).`,
                  tone: 'DANGER',
                });
              }
            }
            setLiveMirrorStatus((prev) => ({
              pendingCount: Math.max(0, prev.pendingCount - 1),
              lastMirrorAt: nowDisplayTime(),
              lastMirrorOk: false,
              lastMessage: `File mirror queued (${qSize} pending): ${errMsg.slice(0, 80)}`,
            }));
          });
      }
    }

    return {
      attachmentString,
      name: uploaded.name,
      sizeBytes: uploaded.sizeBytes,
      viewUrl: uploaded.webViewLink,
      providerLabel: destLabel,
      treePath,
    };
  };

  const saveRecord = async <T extends Record<string, unknown>>(
    collectionName: string,
    id: string | null,
    payload: T,
    moduleLabel: string,
    docRefLabel: string,
    options?: { skipMemberSync?: boolean; allowApproveAction?: boolean }
  ) => {
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const targetMod = collectionToModuleKey(collectionName);
    const reqAction: PermissionAction = options?.allowApproveAction ? 'A' : id ? 'M' : 'W';
    const isHrCfg =
      collectionName === FIRESTORE_COLLECTIONS.CONFIG_MASTERS &&
      isHrMasterType(String(payload.masterType || ''));
    const storeTxnTypeUpper =
      collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS
        ? String(payload.txnType || '').trim().toUpperCase()
        : '';
    const isInterUnitWarehouseTransfer =
      storeTxnTypeUpper === 'STOCK_ADJUSTMENT' &&
      String(payload.lineItemsText || '').includes('@WH::') &&
      String(payload.lineItemsText || '').includes('"tu":');
    const isAdminOnlyStoreAdjustment =
      collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS &&
      (storeTxnTypeUpper === 'OPENING_STOCK' ||
        (storeTxnTypeUpper === 'STOCK_ADJUSTMENT' && !isInterUnitWarehouseTransfer) ||
        (storeTxnTypeUpper === 'STOCK_VERIFICATION' &&
          isStockVerificationPosted({
            txnType: 'STOCK_VERIFICATION',
            status: String(payload.status || ''),
          })));
    const adminOnlyTarget =
      collectionName === FIRESTORE_COLLECTIONS.EMPLOYEES || isHrCfg || isAdminOnlyStoreAdjustment;
    if (adminOnlyTarget && !isAdmin) {
      const msg = isAdminOnlyStoreAdjustment
        ? 'Access Denied: Only GVPL Workspace Administrators can create, modify, or post Opening Stock or Stock Verification adjustments.'
        : 'Access Denied: Only GVPL Workspace Administrators can add or edit Users, Roles, and HR Masters.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const isStoreRequisitionIndent =
      collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS &&
      String(payload.docType || '').trim().toUpperCase() === 'INDENT' &&
      (String(payload.refNo || '').trim().toUpperCase() === 'STORE_REQ' ||
        String(payload.partyName || '').trim().toUpperCase().includes('STORE'));
    const isMrpAutoIndent =
      collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS &&
      ((String(payload.docType || '').trim().toUpperCase() === 'INDENT' &&
        (String(payload.partyName || '').trim().toUpperCase() === 'MRP AUTO INDENT' ||
          String(payload.termsText || '').includes('@PGOV::'))) ||
        (String(payload.docType || '').trim().toUpperCase() === 'PO' &&
          String(payload.termsText || '').includes('@PGOV::')));
    const isMrpBomRunDoc =
      collectionName === FIRESTORE_COLLECTIONS.BOM_DEFINITIONS &&
      String(payload.drawingRev || '').trim().toUpperCase() === 'MRP_RUN';
    const isMaintenanceIndent =
      collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS &&
      String(payload.docType || '').trim().toUpperCase() === 'INDENT' &&
      String(payload.partyName || '').trim().toUpperCase() === 'MAINTENANCE DEPT';
    const moduleAllowed =
      adminOnlyTarget
        ? isAdmin
        : isMrpBomRunDoc
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Item Master', reqAction) ||
          (Boolean(options?.allowApproveAction) && canPerformModuleAction(currentMember, isAdmin, 'Production', 'A'))
        : options?.allowApproveAction
        ? canPerformModuleAction(currentMember, isAdmin, targetMod, 'A') ||
          canPerformModuleAction(currentMember, isAdmin, targetMod, 'M')
        : collectionName === FIRESTORE_COLLECTIONS.VENDOR_RATES
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', id ? 'M' : 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', id ? 'M' : 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Account Master', id ? 'M' : 'W')
        : collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS && options?.allowApproveAction
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'A') ||
          canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'M')
        : collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS && storeTxnTypeUpper === 'RM_ISSUE'
        ? canPerformModuleAction(currentMember, isAdmin, 'Store', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'M')
        : isStoreRequisitionIndent
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', reqAction)
        : isMrpAutoIndent
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'M')
        : isMaintenanceIndent
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', reqAction)
        : collectionName === FIRESTORE_COLLECTIONS.PRCS && id
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'D')
        : collectionName === FIRESTORE_COLLECTIONS.CONFIG_MASTERS
        ? (() => {
            const mt = String(payload.masterType || '').trim().toUpperCase();
            return (
              canPerformModuleAction(currentMember, isAdmin, 'Configuration', reqAction) ||
              canPerformModuleAction(currentMember, isAdmin, 'Item Master', reqAction) ||
              (['MAINTENANCE_ACTIVITY', 'IDLE_REASON', 'MACHINE'].includes(mt) &&
                canPerformModuleAction(currentMember, isAdmin, 'Maintenance', reqAction)) ||
              (['PROCESS_STAGE', 'REJECTION_REASON', 'IDLE_REASON', 'REWORK_REASON'].includes(mt) &&
                canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction)) ||
              canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', reqAction) ||
              canPerformModuleAction(currentMember, isAdmin, 'NPD', reqAction)
            );
          })()
        : collectionName === FIRESTORE_COLLECTIONS.ITEMS && id
        ? canPerformModuleAction(currentMember, isAdmin, 'Item Master', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'NPD', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'NPD', 'W')
        : collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS && id && String(payload.docType || '').toUpperCase() === 'ENQUIRY'
        ? canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'NPD', 'M')
        : collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS &&
          String(payload.qcModule || '').trim().toUpperCase() === 'GAUGE_STOCK'
        ? canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'M') ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'W')
        : collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS &&
          Boolean(id) &&
          (() => {
            const keys = Object.keys(sanitizePayloadForCollection(collectionName, payload));
            if (keys.length === 0 || !keys.every((k) => k === 'subStatus' || k === 'consequenceApplied')) {
              return false;
            }
            const existingQcDoc = rawQcRecordsRef.current.find((x) => x.id === id);
            return !existingQcDoc || !existingQcDoc.createdBy || existingQcDoc.createdBy === user.uid;
          })()
        ? canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'W') ||
          canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'M')
        : (collectionName === FIRESTORE_COLLECTIONS.IBR_MTCS ||
            collectionName === FIRESTORE_COLLECTIONS.IBR_LOGS ||
            collectionName === FIRESTORE_COLLECTIONS.IBR_MOVES ||
            collectionName === FIRESTORE_COLLECTIONS.IBR_ORDERS)
        ? canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', reqAction)
        : collectionName === FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'User Master', reqAction)
        : collectionName === FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME
        ? canPerformModuleAction(currentMember, isAdmin, 'Maintenance', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
          (String(payload.recordType || '').trim().toUpperCase() === 'PM_PLAN' &&
            Boolean(String(payload.linkedGaugeCode || '').trim()) &&
            (canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'W') ||
              canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'M')))
        : collectionName === FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS
        ? (() => {
            const rt = String(payload.recordType || '').trim().toUpperCase();
            return (
              canPerformModuleAction(currentMember, isAdmin, 'Store', reqAction) ||
              canPerformModuleAction(currentMember, isAdmin, 'Packing & Dispatch', reqAction) ||
              canPerformModuleAction(currentMember, isAdmin, 'Purchase', reqAction) ||
              (rt === 'SCRAP_REGISTER' &&
                (canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
                  canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'W') ||
                  canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'M')))
            );
          })()
        : collectionName === FIRESTORE_COLLECTIONS.TOOLING_ASSETS
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', reqAction)
        : collectionName === FIRESTORE_COLLECTIONS.PAYROLL_RECORDS
        ? canPerformModuleAction(currentMember, isAdmin, 'User Master', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Account Master', reqAction) ||
          canPerformModuleAction(currentMember, isAdmin, 'Configuration', reqAction) ||
          hasPermission(currentMember, isAdmin, 'gen:hr:payroll', reqAction)
        : canPerformModuleAction(currentMember, isAdmin, targetMod, reqAction);

    if ((!canWrite && !(isAdmin && isAdminOnlyStoreAdjustment)) || !moduleAllowed) {
      const verb = options?.allowApproveAction ? 'approve' : id ? 'modify' : 'create';
      const msg = `Read-Only / Access Denied: You do not have permission to ${verb} records in ${targetMod}. Contact GVPL Admin.`;
      notify(msg, 'error');
      throw new Error(msg);
    }
    const opStartedAt = Date.now();
    try {
      const clean = sanitizePayloadForCollection(collectionName, payload);
      const sizeError = validatePayloadFieldSizes(collectionName, clean);
      if (sizeError) {
        notify(sizeError, 'error');
        throw new Error(sizeError);
      }
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const fp = buildWriteFingerprint(collectionName, id || undefined, clean);
      const { targetId, deduplicated } = await sharedWriteIdempotency.runWithRetry(
        fp,
        1500,
        async () => {
          const nextId = id || slugId(collectionName.replace(/_/g, '').slice(0, 4));
          const ref = doc(wsCol(handles.db, collectionName), nextId);
          if (id) {
            try {
              await updateDoc(ref, {
                ...clean,
                memberUids: membersList,
                updatedAt: serverTimestamp(),
              });
            } catch (updateErr) {
              const code = (updateErr as { code?: string })?.code;
              if (code === 'not-found') {
                await setDoc(ref, {
                  ...clean,
                  memberUids: membersList,
                  createdBy: user.uid,
                  createdAt: serverTimestamp(),
                  updatedAt: serverTimestamp(),
                });
              } else {
                throw updateErr;
              }
            }
            await writeAudit(handles.db, user, moduleLabel, 'UPDATE', docRefLabel, `Updated ${docRefLabel} from Desktop`);
            notify(`${docRefLabel} updated in cloud.`, 'success');
          } else {
            await setDoc(ref, {
              ...clean,
              memberUids: membersList,
              createdBy: user.uid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            });
            void bumpGlobalRollupCounter(handles.db, user.uid, membersList, collectionName, 1);
            await writeAudit(handles.db, user, moduleLabel, 'CREATE', docRefLabel, `Created ${docRefLabel} from Desktop`);
            notify(`${docRefLabel} saved to cloud.`, 'success');
          }
          return nextId;
        },
        { maxRetries: 1 }
      );
      if (deduplicated) {
        notify(`Duplicate write blocked for ${docRefLabel} — returning saved record.`, 'info');
        return targetId;
      }

      const upsertDoc = <R extends { id: string }>(list: R[], rec: R): R[] =>
        id ? list.map((x) => (x.id === targetId ? { ...x, ...rec } : x)) : [rec, ...list];

      if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
        const nextDocs = upsertDoc(rawPurchaseDocsRef.current, { ...(clean as unknown as PurchaseDocRecord), id: targetId });
        await syncItemOperationalCounters({ purchaseDocs: nextDocs });
      } else if (collectionName === FIRESTORE_COLLECTIONS.PRCS) {
        const nextPrcs = upsertDoc(rawPrcOrdersRef.current, { ...(clean as unknown as PrcRecord), id: targetId });
        await syncItemOperationalCounters({ prcOrders: nextPrcs });
      } else if (collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS) {
        const prevDoc = id ? rawQcRecordsRef.current.find((x) => x.id === id) : undefined;
        const nextQc = upsertDoc(rawQcRecordsRef.current, { ...(clean as unknown as QcRecord), id: targetId });
        const affectedItems = Array.from(
          new Set([
            ...extractItemNamesFromRecord(collectionName, prevDoc as unknown as Record<string, unknown>),
            ...extractItemNamesFromRecord(collectionName, clean),
          ])
        );
        await syncItemOperationalCounters({ qcRecords: nextQc, reconcileStockItemNames: affectedItems });
      } else if (collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS) {
        const nextSales = upsertDoc(rawSalesDocsRef.current, { ...(clean as unknown as SalesDocRecord), id: targetId });
        await syncItemOperationalCounters({ salesDocs: nextSales });
      } else if (collectionName === FIRESTORE_COLLECTIONS.DISPATCHES) {
        const prevDoc = id ? rawDispatchRecordsRef.current.find((x) => x.id === id) : undefined;
        const nextDispatches = upsertDoc(rawDispatchRecordsRef.current, { ...(clean as unknown as DispatchRecord), id: targetId });
        const affectedItems = Array.from(
          new Set([
            ...extractItemNamesFromRecord(collectionName, prevDoc as unknown as Record<string, unknown>),
            ...extractItemNamesFromRecord(collectionName, clean),
          ])
        );
        await syncItemOperationalCounters({ dispatchRecords: nextDispatches, reconcileStockItemNames: affectedItems });
      } else if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
        const prevDoc = id ? rawStoreTxnsRef.current.find((x) => x.id === id) : undefined;
        const nextTxns = upsertDoc(rawStoreTxnsRef.current, { ...(clean as unknown as StoreTxnRecord), id: targetId });
        const affectedItems = Array.from(
          new Set([
            ...extractItemNamesFromRecord(collectionName, prevDoc as unknown as Record<string, unknown>),
            ...extractItemNamesFromRecord(collectionName, clean),
          ])
        );
        await syncItemOperationalCounters({ storeTxns: nextTxns, reconcileStockItemNames: affectedItems });
      }

      // When saving an Employee, keep linked Cloud Member role, permissions & active status synchronized
      if (collectionName === FIRESTORE_COLLECTIONS.EMPLOYEES && isAdmin && !options?.skipMemberSync) {
        const linkedUid = typeof clean.linkedUid === 'string' ? clean.linkedUid.trim() : '';
        const empEmail = typeof clean.email === 'string' ? clean.email.trim().toLowerCase() : '';
        const matched =
          (linkedUid ? members.find((m) => m.uid === linkedUid || m.id === linkedUid) : undefined) ||
          (empEmail ? members.find((m) => m.email?.toLowerCase() === empEmail) : undefined);
        if (matched && !isProtectedOwnerMember(matched)) {
          const syncedRole =
            typeof clean.role === 'string' &&
            ['admin', 'manager', 'staff', 'operator', 'qc', 'viewer', 'pending'].includes(clean.role)
              ? (clean.role as WorkspaceMember['role'])
              : matched.role;
          const syncedActive = typeof clean.active === 'boolean' ? clean.active : matched.active;
          const syncedPerms =
            syncedRole === 'admin' && syncedActive
              ? buildRolePermissionPreset('admin')
              : (clean.permissions as Record<string, string> | undefined) || matched.permissions || {};
          try {
            await updateDoc(
              doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.MEMBERS, matched.id),
              {
                role: syncedRole,
                active: syncedActive,
                permissions: syncedPerms,
                empCode: typeof clean.empCode === 'string' ? clean.empCode : matched.empCode,
                department: typeof clean.department === 'string' ? clean.department : matched.department,
                designation: typeof clean.designation === 'string' ? clean.designation : matched.designation,
                updatedAt: serverTimestamp(),
              }
            );
          } catch {
            // ignore secondary member sync error if member doc missing
          }
        }
      }
      if (
        collectionName !== STORAGE_CONFIG_COLLECTION &&
        collectionName !== FIRESTORE_COLLECTIONS.AUDIT_LOGS &&
        collectionName !== FIRESTORE_COLLECTIONS.AI_CONFIG
      ) {
        void mirrorRecordNonBlockingWeb(collectionName, targetId, clean);
      }
      sharedWebObservability.recordOperation(
        `firestore:save:${collectionName}`,
        Date.now() - opStartedAt,
        true
      );
      return targetId;
    } catch (err) {
      const msg = formatCloudError(err, `Failed to save ${docRefLabel}.`, {
        email: user?.email,
        role: currentMember?.role,
        databaseId: firebaseConfig?.databaseId,
        collectionName,
      });
      sharedWebObservability.recordOperation(
        `firestore:save:${collectionName}`,
        Date.now() - opStartedAt,
        false,
        msg
      );
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const legacyFlags = useMemo<LegacyFeatureFlags>(
    () => normalizeLegacyFlags(sharedAiConfig?.legacyFeatureFlags || DEFAULT_LEGACY_FLAGS),
    [sharedAiConfig]
  );

  const availableFinancialYears = useMemo(() => {
    const pairs: Array<{ docNo?: string | null; date?: string | null }> = [
      ...rawPurchaseDocs.map((d) => ({ docNo: d.docNo, date: d.docDate })),
      ...rawStoreTxns.filter((s) => s.txnType !== 'STORE_LOCATION').map((s) => ({ docNo: s.docNo, date: s.txnDate })),
      ...rawPrcOrders.map((p) => ({ docNo: p.prcNo, date: p.prcDate })),
      ...rawProcessLogs.map((l) => ({ docNo: l.prcNo, date: l.logDate })),
      ...rawOutsourceChallans.map((o) => ({ docNo: o.challanNo, date: o.challanDate })),
      ...rawQcRecords.map((q) => ({ docNo: q.reportNo, date: q.inspectionDate })),
      ...rawSalesDocs.map((s) => ({ docNo: s.docNo, date: s.docDate })),
      ...rawDispatchRecords.map((d) => ({ docNo: d.dispatchNo, date: d.dispatchDate })),
      ...rawMachineDowntime.map((m) => ({ docNo: m.logNo, date: m.logDate })),
      ...rawShiftAttendance.map((s) => ({ docNo: null, date: s.attendanceDate })),
    ];
    return buildAvailableFys(pairs, companyInfo?.financialYear || workspace?.financialYear);
  }, [
    rawPurchaseDocs,
    rawStoreTxns,
    rawPrcOrders,
    rawProcessLogs,
    rawOutsourceChallans,
    rawQcRecords,
    rawSalesDocs,
    rawDispatchRecords,
    rawMachineDowntime,
    rawShiftAttendance,
    companyInfo,
    workspace,
  ]);

  const pendingDeleteKeys = useMemo(() => new Set(pendingDeletes.map((p) => p.token)), [pendingDeletes]);

  const filterNotPending = useCallback(
    <T extends { id: string }>(colName: string, list: T[]) =>
      pendingDeleteKeys.size === 0 ? list : list.filter((item) => !pendingDeleteKeys.has(`${colName}::${item.id}`)),
    [pendingDeleteKeys]
  );

  const configMasters = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.CONFIG_MASTERS, rawConfigMasters),
    [filterNotPending, rawConfigMasters]
  );
  const employees = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.EMPLOYEES, rawEmployees),
    [filterNotPending, rawEmployees]
  );
  const parties = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.PARTIES, rawParties),
    [filterNotPending, rawParties]
  );
  const items = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.ITEMS, rawItems),
    [filterNotPending, rawItems]
  );
  const teamMessages = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.TEAM_MESSAGES, rawTeamMessages),
    [filterNotPending, rawTeamMessages]
  );

  const unreadByThread = useMemo(
    () => computeUnreadByThread(teamMessages, chatReadMap, user?.uid || ''),
    [teamMessages, chatReadMap, user]
  );

  const unreadChatCount = useMemo(
    () => Object.values(unreadByThread).reduce((sum, n) => sum + n, 0),
    [unreadByThread]
  );
  const bomDefinitions = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.BOM_DEFINITIONS, rawBomDefinitions),
    [filterNotPending, rawBomDefinitions]
  );
  const vendorRates = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.VENDOR_RATES, rawVendorRates),
    [filterNotPending, rawVendorRates]
  );
  const payrollRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.PAYROLL_RECORDS, rawPayrollRecords),
    [filterNotPending, rawPayrollRecords]
  );
  const gateAndAuditRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS, rawGateAndAuditRecords),
    [filterNotPending, rawGateAndAuditRecords]
  );
  const toolingAssets = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.TOOLING_ASSETS, rawToolingAssets),
    [filterNotPending, rawToolingAssets]
  );
  const qaComplianceRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS, rawQaComplianceRecords),
    [filterNotPending, rawQaComplianceRecords]
  );
  const crmServiceRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS, rawCrmServiceRecords),
    [filterNotPending, rawCrmServiceRecords]
  );
  const bankingComplianceRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS, rawBankingComplianceRecords),
    [filterNotPending, rawBankingComplianceRecords]
  );
  const ibrMtcs = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.IBR_MTCS, rawIbrMtcs),
    [filterNotPending, rawIbrMtcs]
  );
  const ibrLogs = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.IBR_LOGS, rawIbrLogs),
    [filterNotPending, rawIbrLogs]
  );
  const ibrMoves = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.IBR_MOVES, rawIbrMoves),
    [filterNotPending, rawIbrMoves]
  );
  const ibrOrders = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.IBR_ORDERS, rawIbrOrders),
    [filterNotPending, rawIbrOrders]
  );

  const visibleRawPurchaseDocs = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, rawPurchaseDocs),
    [filterNotPending, rawPurchaseDocs]
  );
  const visibleRawStoreTxns = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, rawStoreTxns),
    [filterNotPending, rawStoreTxns]
  );
  const visibleRawPrcOrders = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.PRCS, rawPrcOrders),
    [filterNotPending, rawPrcOrders]
  );
  const visibleRawProcessLogs = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.PROCESS_LOGS, rawProcessLogs),
    [filterNotPending, rawProcessLogs]
  );
  const visibleRawOutsourceChallans = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, rawOutsourceChallans),
    [filterNotPending, rawOutsourceChallans]
  );
  const visibleRawQcRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.QC_RECORDS, rawQcRecords),
    [filterNotPending, rawQcRecords]
  );
  const visibleRawSalesDocs = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.SALES_DOCS, rawSalesDocs),
    [filterNotPending, rawSalesDocs]
  );
  const visibleRawDispatchRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.DISPATCHES, rawDispatchRecords),
    [filterNotPending, rawDispatchRecords]
  );
  const visibleRawShiftAttendance = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE, rawShiftAttendance),
    [filterNotPending, rawShiftAttendance]
  );
  const visibleRawMachineDowntime = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME, rawMachineDowntime),
    [filterNotPending, rawMachineDowntime]
  );
  const visibleRawFinanceVouchers = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS, rawFinanceVouchers),
    [filterNotPending, rawFinanceVouchers]
  );
  const visibleRawValveSerials = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.VALVE_SERIALS, rawValveSerials),
    [filterNotPending, rawValveSerials]
  );
  const visibleRawCapaRecords = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.CAPA_RECORDS, rawCapaRecords),
    [filterNotPending, rawCapaRecords]
  );
  const visibleRawFactoryExpenses = useMemo(
    () => filterNotPending(FIRESTORE_COLLECTIONS.FACTORY_EXPENSES, rawFactoryExpenses),
    [filterNotPending, rawFactoryExpenses]
  );

  const legacyAll = legacyFlags.legacyAllYearsUnfiltered;

  const purchaseDocs = useMemo(
    () => visibleRawPurchaseDocs.filter((d) => belongsToFy(financialYear, d.docNo, d.docDate, legacyAll)),
    [visibleRawPurchaseDocs, financialYear, legacyAll]
  );
  const storeTxns = useMemo(
    () =>
      visibleRawStoreTxns.filter(
        (s) => s.txnType === 'STORE_LOCATION' || belongsToFy(financialYear, s.docNo, s.txnDate, legacyAll)
      ),
    [visibleRawStoreTxns, financialYear, legacyAll]
  );
  const prcOrders = useMemo(
    () => visibleRawPrcOrders.filter((p) => belongsToFy(financialYear, p.prcNo, p.prcDate, legacyAll)),
    [visibleRawPrcOrders, financialYear, legacyAll]
  );
  const processLogs = useMemo(
    () => visibleRawProcessLogs.filter((l) => belongsToFy(financialYear, l.prcNo, l.logDate, legacyAll)),
    [visibleRawProcessLogs, financialYear, legacyAll]
  );
  const outsourceChallans = useMemo(
    () => visibleRawOutsourceChallans.filter((o) => belongsToFy(financialYear, o.challanNo, o.challanDate, legacyAll)),
    [visibleRawOutsourceChallans, financialYear, legacyAll]
  );
  const qcRecords = useMemo(
    () => visibleRawQcRecords.filter((q) => belongsToFy(financialYear, q.reportNo, q.inspectionDate, legacyAll)),
    [visibleRawQcRecords, financialYear, legacyAll]
  );
  const salesDocs = useMemo(
    () => visibleRawSalesDocs.filter((s) => belongsToFy(financialYear, s.docNo, s.docDate, legacyAll)),
    [visibleRawSalesDocs, financialYear, legacyAll]
  );
  const dispatchRecords = useMemo(
    () => visibleRawDispatchRecords.filter((d) => belongsToFy(financialYear, d.dispatchNo, d.dispatchDate, legacyAll)),
    [visibleRawDispatchRecords, financialYear, legacyAll]
  );
  const shiftAttendance = useMemo(
    () => visibleRawShiftAttendance.filter((s) => belongsToFy(financialYear, null, s.attendanceDate, legacyAll)),
    [visibleRawShiftAttendance, financialYear, legacyAll]
  );
  const machineDowntime = useMemo(
    () => visibleRawMachineDowntime.filter((m) => belongsToFy(financialYear, m.logNo, m.logDate, legacyAll)),
    [visibleRawMachineDowntime, financialYear, legacyAll]
  );
  const auditLogs = useMemo(
    () => sortAuditLogsNewestFirst(rawAuditLogs.filter((a) => belongsToFy(financialYear, a.docRef, a.logTime, legacyAll))),
    [rawAuditLogs, financialYear, legacyAll]
  );

  const storageActivityFeed = useMemo(() => {
    const fromAudits: StorageActivityEntry[] = sortAuditLogsNewestFirst(rawAuditLogs)
      .filter((a) => a.module === 'Cloud Storage' || a.module === 'Backup')
      .map((a) => {
        const match = String(a.docRef || '').trim().match(/^\[([A-Z0-9_]+)\]\s*(.*)$/);
        const actionTag = match?.[1] || a.action;
        const targetLabel = match?.[2] || a.docRef || 'Universal Storage';
        return {
          id: `aud_${a.id}`,
          timestamp: a.logTime,
          actorName: a.actorName || a.actorEmail?.split('@')[0] || 'Admin',
          action: actionTag,
          targetLabel,
          summary: a.summary,
          tone: inferStorageToneWeb(actionTag, a.summary),
        };
      });
    const merged: StorageActivityEntry[] = [];
    const seen = new Set<string>();
    for (const item of [...localStorageActivities, ...fromAudits]) {
      const k = `${item.action}|${item.targetLabel}|${item.summary.slice(0, 70)}`;
      if (!seen.has(k)) {
        seen.add(k);
        merged.push(item);
      }
    }
    return merged.slice(0, 40);
  }, [rawAuditLogs, localStorageActivities]);
  const financeVouchers = useMemo(
    () => visibleRawFinanceVouchers.filter((v) => belongsToFy(financialYear, v.voucherNo, v.voucherDate, legacyAll)),
    [visibleRawFinanceVouchers, financialYear, legacyAll]
  );
  const valveSerials = useMemo(
    () => visibleRawValveSerials.filter((s) => !s.mtcDate || belongsToFy(financialYear, s.prcNo, s.mtcDate, legacyAll)),
    [visibleRawValveSerials, financialYear, legacyAll]
  );
  const capaRecords = useMemo(
    () => visibleRawCapaRecords.filter((c) => c.status !== 'CLOSED' || belongsToFy(financialYear, c.capaNo, c.complaintDate, legacyAll)),
    [visibleRawCapaRecords, financialYear, legacyAll]
  );
  const factoryExpenses = useMemo(
    () => visibleRawFactoryExpenses.filter((e) => belongsToFy(financialYear, e.expenseNo, e.expenseDate, legacyAll)),
    [visibleRawFactoryExpenses, financialYear, legacyAll]
  );

  const approvePurchaseOrder = async (po: PurchaseDocRecord) => {
    const allowed = canApprovePurchaseDoc({
      docType: po.docType,
      netAmount: Number(po.netAmount || 0),
      hasApprovePerm: canApproveModule('Purchase'),
      isAdmin,
    });
    if (!allowed) {
      const msg =
        po.docType === 'PO' && Number(po.netAmount || 0) > 50000
          ? 'Only Admin / Managing Director can approve high-value POs (> INR 50,000).'
          : 'Access Denied: You need Approve (A) permission in Purchase to approve documents.';
      notify(msg, 'error');
      return;
    }
    const actor = currentMember?.displayName || user?.displayName || 'Admin';
    const cleanRemark = (po.remark || '').replace('[APPROVAL_REQUIRED>50K]', '').trim();
    await saveRecord(
      FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
      po.id,
      {
        status: 'APPROVED',
        updatedByName: actor,
        remark: cleanRemark ? `${cleanRemark} | Approved by ${actor}` : `Approved by ${actor}`,
      },
      'Purchase',
      po.docNo,
      { allowApproveAction: true }
    );
    notify(`Approved ${po.docType} ${po.docNo} (INR ${Number(po.netAmount || 0).toLocaleString('en-IN')}).`, 'success');
  };

  const todayLocalIsoDate = () => {
    const d = new Date();
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  };

  const saveMrpRun = async (run: MrpRunSnapshot, existingId?: string): Promise<string> => {
    const actor = currentMember?.displayName || user?.displayName || 'Planner';
    const approval = resolveTransactionApproval({
      strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
      operatorMode: webAppSettings.activeOperatorMode,
      actorName: actor,
      nowStamp: nowDisplayTime(),
    });
    const governedRun: MrpRunSnapshot =
      run.released || run.approvalState === 'RELEASED' || run.approvalState === 'REJECTED'
        ? run
        : {
            ...run,
            approvalState:
              run.approvalState === 'APPROVED' && !webAppSettings.strictMakerCheckerEnabled
                ? 'APPROVED'
                : approval.approvalState,
            approvedBy: approval.approvedBy || run.approvedBy,
            approvedAt: approval.approvedAt || run.approvedAt,
          };
    const record = serializeMrpRunToBomRecord(governedRun);
    return saveRecord(
      FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
      existingId || null,
      record as unknown as Record<string, unknown>,
      'Production',
      governedRun.mrpNo
    );
  };

  const releaseMrpRun = async (
    run: MrpRunSnapshot,
    existingId?: string
  ): Promise<{ prNos: string[]; prcNos: string[]; skippedCount: number }> => {
    if (run.approvalState === 'REJECTED') {
      const msg = `MRP Run ${run.mrpNo} was rejected and cannot be released.`;
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (
      webAppSettings.strictMakerCheckerEnabled &&
      webAppSettings.activeOperatorMode === 'MAKER' &&
      run.approvalState !== 'APPROVED' &&
      run.approvalState !== 'RELEASED'
    ) {
      const savedId = await saveMrpRun({ ...run, approvalState: 'PENDING_APPROVAL' }, existingId);
      notify(
        `MRP Run ${run.mrpNo} submitted to Approvals Inbox (Strict Maker-Checker active). Switch to Approver to release.`,
        'info'
      );
      return { prNos: [], prcNos: [], skippedCount: 0, ...(savedId ? {} : {}) };
    }

    const actor = currentMember?.displayName || user?.displayName || 'Planner';
    const workingPoDocs = [...rawPurchaseDocsRef.current];
    const workingPrcs = [...rawPrcOrdersRef.current];
    const prNos: string[] = [...run.releasedPrNos];
    const prcNos: string[] = [...run.releasedPrcNos];
    let skippedCount = 0;

    // 1. Group PO lines with netShortageQty > 0 and no releasedDocNo yet (grouped by salesOrderRef + itemName consolidation)
    const poCandidates = run.plannedLines.filter(
      (ln) => ln.segregation === 'PO' && ln.netShortageQty > 0 && !ln.releasedDocNo
    );
    const prByLineId = new Map<string, string>();
    const poBySo = new Map<string, typeof poCandidates>();
    poCandidates.forEach((ln) => {
      const soKey = ln.salesOrderRef || 'CONSOLIDATED';
      const arr = poBySo.get(soKey) || [];
      arr.push(ln);
      poBySo.set(soKey, arr);
    });

    for (const [soKey, group] of poBySo.entries()) {
      const indentNo = nextPurchaseDocNo(workingPoDocs, 'INDENT', financialYear);
      const lineItems: PurchaseLineItem[] = group.map((ln, idx) => {
        const matchedItem = rawItemsRef.current.find(
          (it) => it.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase()
        );
        return {
          id: `ln_${idx + 1}`,
          itemCode: ln.itemCode || matchedItem?.itemCode || '',
          itemType: matchedItem?.itemType || 'Raw Material',
          itemName: ln.itemName,
          hsnCode: matchedItem?.hsnCode || '',
          materialGrade: matchedItem?.materialGrade || '',
          uom: ln.uom || matchedItem?.uom || 'NOS',
          qty: Number(ln.netShortageQty.toFixed(3)),
          receiveQty: 0,
          rate: Number((ln.unitCost || matchedItem?.price || 0).toFixed(2)),
          discountPercent: 0,
          gstPercent: matchedItem?.gstPercent ?? 18,
          deliveryDate: ln.requiredDate || todayLocalIsoDate(),
          remark: `MRP ${run.mrpNo} | Start: ${ln.plannedStartDate}`,
        };
      });
      const totals = calculatePurchaseTotals(lineItems, false, 0, 0);
      const termsText = mergePurchaseGovernanceMeta(
        `Auto-released from Backward MRP Run ${run.mrpNo} (SO: ${soKey}).`,
        {
          salesOrderRef: soKey === 'CONSOLIDATED' ? '' : soKey,
          mrpRef: run.mrpNo,
          preDispatchMtcRequired: true,
          approvalState: 'APPROVED',
          approvedBy: actor,
          approvedAt: nowDisplayTime(),
          rejectedReason: '',
        }
      );
      const payload: Record<string, unknown> = {
        docType: 'INDENT',
        docNo: indentNo,
        docDate: todayLocalIsoDate(),
        deliveryDate: group[0]?.requiredDate || todayLocalIsoDate(),
        partyName: 'MRP AUTO INDENT',
        gstin: '',
        refNo: soKey === 'CONSOLIDATED' ? run.mrpNo : soKey,
        refDate: todayLocalIsoDate(),
        indentRefNo: indentNo,
        deliveryAddress: companyInfo?.deliveryAddress || companyInfo?.address || '',
        deliveryPincode: companyInfo?.deliveryPincode || companyInfo?.pincode || '',
        itemName: summarizeLineItemName(lineItems),
        uom: lineItems[0]?.uom || 'NOS',
        orderQty: totals.totalQty,
        receiveQty: 0,
        pendingQty: totals.totalQty,
        rate: lineItems[0]?.rate || 0,
        discount: totals.discountTotal,
        cgstPercent: totals.effectiveCgstPercent,
        sgstPercent: totals.effectiveSgstPercent,
        igstPercent: totals.effectiveIgstPercent,
        tcsPercent: 0,
        tcsAmount: 0,
        tdsPercent: 0,
        tdsAmount: 0,
        roundOff: totals.roundOff,
        subTotal: totals.subTotal,
        netAmount: totals.netAmount,
        leadTimeDays: group[0]?.leadTimeDays || 7,
        moq: 1,
        quotNo: '',
        quotDate: '',
        feasible: 'YES',
        quotRemark: '',
        termsText,
        status: 'PENDING',
        lineItemsText: serializePurchaseLineItems(lineItems),
        remark: `MRP Release ${run.mrpNo} | ${group.length} items`,
        createdByName: actor,
        updatedByName: actor,
      };
      await saveRecord(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, null, payload, 'Purchase', indentNo);
      workingPoDocs.unshift({ ...(payload as unknown as PurchaseDocRecord), id: indentNo });
      prNos.push(indentNo);
      group.forEach((ln) => prByLineId.set(ln.id, indentNo));
    }

    // 2. Release MFG lines into PLANNING PRCs (skip if PRC already covers same SO + item)
    const mfgCandidates = run.plannedLines.filter(
      (ln) => ln.segregation === 'MFG' && ln.netShortageQty > 0 && !ln.releasedDocNo
    );
    const prcByLineId = new Map<string, string>();
    for (const ln of mfgCandidates) {
      const alreadyExists = workingPrcs.some(
        (p) =>
          p.status !== 'SHORT_CLOSED' &&
          p.productName.trim().toLowerCase() === ln.itemName.trim().toLowerCase() &&
          (ln.salesOrderRef ? p.soNo.trim().toLowerCase() === ln.salesOrderRef.trim().toLowerCase() : false)
      );
      if (alreadyExists) {
        skippedCount++;
        continue;
      }
      const matchedItem = rawItemsRef.current.find(
        (it) => it.itemName.trim().toLowerCase() === ln.itemName.trim().toLowerCase()
      );
      const prcNo = nextPrcNumber(workingPrcs, financialYear);
      const draftPrc: PrcRecord = {
        id: '',
        prcNo,
        prcDate: todayDisplayDate(),
        targetDate: ln.requiredDate || todayDisplayDate(),
        customerName: ln.customerName || 'GVPL Stock Order',
        soNo: ln.salesOrderRef,
        soDate: '',
        custPoNo: '',
        productName: ln.itemName,
        valveCategory: /cast/i.test(matchedItem?.category || '') ? 'CAST' : 'FORGED',
        mfgRoute: ln.executionType === 'SUBCONTRACT' ? 'SUBCONTRACT' : 'IN_HOUSE',
        prcType: ln.demandCategory === 'DEPENDENT' ? 'SUB_ASSEMBLY' : 'STANDARD',
        batchNo: `B-${prcNo}`,
        heatNo: '',
        qty: Number(ln.netShortageQty.toFixed(3)),
        completedQty: 0,
        rejectedQty: 0,
        currentStage: 'Cutting',
        pendingQcQty: 0,
        stageStockQty: 0,
        status: 'PLANNING',
        revisionNo: 'R0',
        instruction: `MRP ${run.mrpNo} | Planned Start: ${ln.plannedStartDate}`,
        remark: `Auto-released from MRP ${run.mrpNo}`,
        orderValue: Number(ln.estTotalCost.toFixed(2)),
        memberUids: [],
        createdBy: user?.uid || '',
      };
      const reqMats = buildDefaultPrcMaterials(draftPrc, rawItemsRef.current, bomDefinitions);
      const routeSteps = buildDefaultPrcRoute(draftPrc, rawItemsRef.current, bomDefinitions, configMasters);
      const prcPayload: Record<string, unknown> = {
        prcNo: draftPrc.prcNo,
        prcDate: draftPrc.prcDate,
        targetDate: draftPrc.targetDate,
        customerName: draftPrc.customerName,
        soNo: draftPrc.soNo,
        soDate: draftPrc.soDate,
        custPoNo: draftPrc.custPoNo,
        productName: draftPrc.productName,
        valveCategory: draftPrc.valveCategory,
        mfgRoute: draftPrc.mfgRoute,
        prcType: draftPrc.prcType,
        batchNo: draftPrc.batchNo,
        heatNo: draftPrc.heatNo,
        qty: draftPrc.qty,
        completedQty: 0,
        rejectedQty: 0,
        currentStage: routeSteps[0]?.processName || 'Cutting',
        pendingQcQty: 0,
        stageStockQty: 0,
        status: 'PLANNING',
        revisionNo: 'R0',
        instruction: draftPrc.instruction,
        remark: draftPrc.remark,
        orderValue: draftPrc.orderValue,
        requiredMaterialsJson: serializePrcRequiredMaterials(reqMats),
        processRouteJson: serializePrcProcessRoute(routeSteps),
        issuedQty: 0,
      };
      await saveRecord(FIRESTORE_COLLECTIONS.PRCS, null, prcPayload, 'Production', prcNo);
      workingPrcs.unshift({ ...draftPrc, id: prcNo });
      prcNos.push(prcNo);
      prcByLineId.set(ln.id, prcNo);
    }

    const updatedRun: MrpRunSnapshot = {
      ...run,
      approvalState: 'RELEASED',
      approvedBy: run.approvedBy || actor,
      approvedAt: run.approvedAt || nowDisplayTime(),
      released: true,
      releasedPrNos: Array.from(new Set(prNos)),
      releasedPrcNos: Array.from(new Set(prcNos)),
      plannedLines: run.plannedLines.map((ln) => ({
        ...ln,
        releasedDocNo: prByLineId.get(ln.id) || prcByLineId.get(ln.id) || ln.releasedDocNo,
      })),
    };
    await saveRecord(
      FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
      existingId || null,
      serializeMrpRunToBomRecord(updatedRun) as unknown as Record<string, unknown>,
      'Production',
      updatedRun.mrpNo
    );
    notify(
      `Released MRP ${run.mrpNo}: ${prNos.length} Indent(s), ${prcNos.length} PRC(s)${skippedCount ? `, ${skippedCount} skipped` : ''}.`,
      'success'
    );
    return { prNos, prcNos, skippedCount };
  };

  const createBulkPurchaseFromMrp = async (
    mode: 'PR' | 'PO',
    rows: MrpForecastRow[],
    supplierName = '',
    customQtys?: Record<string, number>
  ): Promise<string> => {
    const eligible = rows.filter((r) => {
      const q = customQtys?.[r.itemName] ?? r.netShortage;
      return q > 0 && r.itemType !== 'FINISH_GOODS';
    });
    if (eligible.length === 0) {
      const msg = 'No eligible shortage lines selected for Bulk Purchase.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    const actor = currentMember?.displayName || user?.displayName || 'Planner';
    const docType: PurchaseDocRecord['docType'] = mode === 'PO' ? 'PO' : 'INDENT';
    const docNo = nextPurchaseDocNo(rawPurchaseDocsRef.current, docType, financialYear);
    const party =
      mode === 'PO'
        ? parties.find((p) => p.companyName.trim().toLowerCase() === supplierName.trim().toLowerCase()) || null
        : null;
    const isInter = party ? isInterstateTransaction(companyInfo?.gstin || '', party.gstin || '') : false;
    const lineItems: PurchaseLineItem[] = eligible.map((row, idx) => {
      const matched = rawItemsRef.current.find(
        (i) => i.itemName.trim().toLowerCase() === row.itemName.trim().toLowerCase()
      );
      const qty = Number((customQtys?.[row.itemName] ?? row.netShortage).toFixed(3));
      return {
        id: `ln_${idx + 1}`,
        itemCode: row.itemCode || matched?.itemCode || '',
        itemType: matched?.itemType || 'Raw Material',
        itemName: row.itemName,
        hsnCode: row.hsnCode || matched?.hsnCode || '',
        materialGrade: row.materialGrade || matched?.materialGrade || '',
        uom: row.uom || matched?.uom || 'NOS',
        qty,
        receiveQty: 0,
        rate: Number((row.price || matched?.price || 0).toFixed(2)),
        discountPercent: 0,
        gstPercent: matched?.gstPercent ?? 18,
        deliveryDate: todayLocalIsoDate(),
        remark: `Bulk MRP ${mode}`,
      };
    });
    const totals = calculatePurchaseTotals(lineItems, isInter, 0, 0);
    const approval = resolveTransactionApproval({
      strictMakerCheckerEnabled: webAppSettings.strictMakerCheckerEnabled,
      operatorMode: webAppSettings.activeOperatorMode,
      actorName: actor,
      nowStamp: nowDisplayTime(),
      highValueRequiresApproval: mode === 'PO' && totals.netAmount > 50000,
    });
    const soRefs = Array.from(
      new Set(eligible.flatMap((r) => (r.demandBreakdown || []).map((d) => d.refDoc).filter(Boolean)))
    )
      .slice(0, 5)
      .join(', ');
    const termsText = mergePurchaseGovernanceMeta(
      `Bulk ${mode === 'PO' ? 'Purchase Order' : 'Purchase Indent'} created from MRP shortage matrix (${eligible.length} items).`,
      {
        salesOrderRef: soRefs,
        mrpRef: 'MRP_BULK',
        preDispatchMtcRequired: true,
        approvalState: approval.approvalState,
        approvedBy: approval.approvedBy,
        approvedAt: approval.approvedAt,
        rejectedReason: '',
      }
    );
    const docStatus: PurchaseDocRecord['status'] =
      mode === 'PO' && approval.approvalState === 'APPROVED' ? 'APPROVED' : 'PENDING';
    await saveRecord(
      FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
      null,
      {
        docType,
        docNo,
        docDate: todayLocalIsoDate(),
        deliveryDate: todayLocalIsoDate(),
        partyName: mode === 'PO' ? (party?.companyName || supplierName || 'APPROVED VENDOR') : 'MRP AUTO INDENT',
        gstin: party?.gstin || '',
        refNo: soRefs || 'MRP_BULK',
        refDate: todayLocalIsoDate(),
        indentRefNo: docType === 'INDENT' ? docNo : '',
        deliveryAddress: companyInfo?.deliveryAddress || companyInfo?.address || '',
        deliveryPincode: companyInfo?.deliveryPincode || companyInfo?.pincode || '',
        itemName: summarizeLineItemName(lineItems),
        uom: lineItems[0]?.uom || 'NOS',
        orderQty: totals.totalQty,
        receiveQty: 0,
        pendingQty: totals.totalQty,
        rate: lineItems[0]?.rate || 0,
        discount: totals.discountTotal,
        cgstPercent: totals.effectiveCgstPercent,
        sgstPercent: totals.effectiveSgstPercent,
        igstPercent: totals.effectiveIgstPercent,
        tcsPercent: 0,
        tcsAmount: 0,
        tdsPercent: 0,
        tdsAmount: 0,
        roundOff: totals.roundOff,
        subTotal: totals.subTotal,
        netAmount: totals.netAmount,
        leadTimeDays: 7,
        moq: 1,
        quotNo: '',
        quotDate: '',
        feasible: 'YES',
        quotRemark: '',
        termsText,
        status: docStatus,
        lineItemsText: serializePurchaseLineItems(lineItems),
        remark: `Bulk MRP ${mode} (${eligible.length} items)`,
        createdByName: actor,
        updatedByName: actor,
      },
      'Purchase',
      docNo
    );
    notify(`Created Bulk ${docType} ${docNo} with ${eligible.length} item(s).`, 'success');
    return docNo;
  };

  const approveInboxItem = async (item: ApprovalInboxItem, reason = ''): Promise<void> => {
    const actor = currentMember?.displayName || user?.displayName || 'Approver';
    const stamp = nowDisplayTime();
    if (item.category === 'SALES_ORDER') {
      const so = rawSalesDocsRef.current.find((d) => d.id === item.id);
      if (!so) return;
      const meta = parseSalesGovernanceMeta(so);
      const nextTerms = mergeSalesGovernanceMeta(so.termsAndConditions || '', {
        ...meta,
        approvalState: 'APPROVED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: '',
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        so.id,
        { status: 'APPROVED', approvedBy: actor, approvedDate: todayLocalIsoDate(), termsAndConditions: nextTerms, updatedByName: actor },
        'Sales',
        so.docNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'MRP_RUN') {
      const mrp = bomDefinitions.find((b) => b.id === item.id);
      if (!mrp) return;
      let nextWb = mrp.workbenchJson || '{}';
      try {
        const wb = JSON.parse(nextWb) as Record<string, unknown>;
        wb.approvalState = 'APPROVED';
        wb.approvedBy = actor;
        wb.approvedAt = stamp;
        nextWb = JSON.stringify(wb);
      } catch {
        nextWb = JSON.stringify({ approvalState: 'APPROVED', approvedBy: actor, approvedAt: stamp });
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
        mrp.id,
        { status: 'ACTIVE', workbenchJson: nextWb, remark: `Approved by ${actor}${reason ? `: ${reason}` : ''}`.slice(0, 390) },
        'Production',
        mrp.drawingNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'PURCHASE') {
      const po = rawPurchaseDocsRef.current.find((p) => p.id === item.id);
      if (!po) return;
      const meta = parsePurchaseGovernanceMeta(po);
      const nextTerms = mergePurchaseGovernanceMeta(po.termsText || '', {
        ...meta,
        approvalState: 'APPROVED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: '',
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        po.id,
        { status: 'APPROVED', termsText: nextTerms, updatedByName: actor },
        'Purchase',
        po.docNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'MR_MIV' || item.category === 'GRN_IQC') {
      const txn = rawStoreTxnsRef.current.find((t) => t.id === item.id);
      if (txn) {
        const wh = parseStoreWarehouseMeta(txn);
        const isGrn = txn.txnType === 'GRN';
        const nextBucket = isGrn ? (wh.grnScNo ? 'SFG' : 'RAW') : wh.warehouseBucket;
        const nextLine = mergeStoreWarehouseMeta(txn.lineItemsText || '', {
          ...wh,
          warehouseBucket: nextBucket,
          approvalState: 'APPROVED',
          approvedBy: actor,
          approvedAt: stamp,
          rejectedReason: '',
        });
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          txn.id,
          {
            status: isGrn ? 'COMPLETED' : 'ISSUED',
            acceptedQty: isGrn ? Number(txn.acceptedQty || txn.qty || 0) : txn.acceptedQty,
            location: nextBucket,
            lineItemsText: nextLine,
          },
          'Store',
          txn.docNo,
          { allowApproveAction: true }
        );
        return;
      }
    }
    if (item.category === 'SUBCONTRACT') {
      const ch = visibleRawOutsourceChallans.find((c) => c.id === item.id);
      if (!ch) return;
      const meta = parseOutsourceScoMeta(ch);
      const nextRemark = mergeOutsourceScoMeta(ch.remark || '', { ...meta, approvalState: 'APPROVED' });
      await saveRecord(
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        ch.id,
        { remark: nextRemark },
        'Production',
        ch.challanNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'QC_SERIAL' || item.category === 'GRN_IQC') {
      const qc = rawQcRecordsRef.current.find((q) => q.id === item.id);
      if (!qc) return;
      if (item.category === 'QC_SERIAL') {
        let serialIdHint = '';
        let serialNoHint = qc.batchNo || qc.refDocNo || '';
        try {
          const parsed = JSON.parse(qc.detailsJson || '{}') as Record<string, unknown>;
          if (parsed.serialId) serialIdHint = String(parsed.serialId);
          if (parsed.serialNo) serialNoHint = String(parsed.serialNo);
        } catch {
          // ignore
        }
        const linkedSerial = visibleRawValveSerials.find(
          (vs) =>
            (serialIdHint && vs.id === serialIdHint) ||
            (serialNoHint && vs.serialNo.toLowerCase() === serialNoHint.trim().toLowerCase())
        );
        const resolved = resolveSf7QcApprovalUpdate({
          qc,
          serial: linkedSerial,
          actorName: actor,
          timestamp: stamp,
          reason,
        });
        await saveRecord(
          FIRESTORE_COLLECTIONS.QC_RECORDS,
          qc.id,
          resolved.qcPatch as unknown as Record<string, unknown>,
          'Quality & NDT',
          qc.reportNo,
          { allowApproveAction: true }
        );
        if (linkedSerial && resolved.serialPatch) {
          await saveRecord(
            FIRESTORE_COLLECTIONS.VALVE_SERIALS,
            linkedSerial.id,
            { ...linkedSerial, ...resolved.serialPatch } as unknown as Record<string, unknown>,
            'Quality & NDT',
            linkedSerial.serialNo,
            { allowApproveAction: true }
          );
        }
        return;
      }
      let nextDetails = qc.detailsJson || '{}';
      try {
        const d = JSON.parse(nextDetails) as Record<string, unknown>;
        d.approvalState = 'APPROVED';
        d.approvedBy = actor;
        d.approvedAt = stamp;
        nextDetails = JSON.stringify(d);
      } catch {
        nextDetails = JSON.stringify({ approvalState: 'APPROVED', approvedBy: actor, approvedAt: stamp });
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        qc.id,
        {
          result: 'PASS',
          subStatus: 'APPROVED',
          decision: 'ACCEPT',
          acceptedQty: Number(qc.acceptedQty || qc.inspectedQty || 0),
          detailsJson: nextDetails,
          remarks: `${qc.remarks ? `${qc.remarks} | ` : ''}Approved by ${actor}`.slice(0, 400),
        },
        'Quality & NDT',
        qc.reportNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'SALES_INVOICE') {
      const inv = visibleRawFinanceVouchers.find((v) => v.id === item.id);
      if (!inv) return;
      const meta = parseInvoiceGovernanceMeta(inv);
      const nextCrates = mergeInvoiceGovernanceMeta(inv.packingCratesJson || '[]', {
        ...meta,
        approvalState: 'APPROVED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: '',
      });
      const validStatus = ['UNPAID', 'PARTIAL', 'PAID', 'CANCELLED'].includes(inv.status)
        ? inv.status
        : 'UNPAID';
      await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        inv.id,
        { status: validStatus, packingCratesJson: nextCrates },
        'Account Master',
        inv.voucherNo,
        { allowApproveAction: true }
      );
    }
  };

  const rejectInboxItem = async (item: ApprovalInboxItem, reason: string): Promise<void> => {
    const cleanReason = reason.trim() || 'Rejected by Approver';
    const actor = currentMember?.displayName || user?.displayName || 'Approver';
    const stamp = nowDisplayTime();
    if (item.category === 'SALES_ORDER') {
      const so = rawSalesDocsRef.current.find((d) => d.id === item.id);
      if (!so) return;
      const meta = parseSalesGovernanceMeta(so);
      const nextTerms = mergeSalesGovernanceMeta(so.termsAndConditions || '', {
        ...meta,
        approvalState: 'REJECTED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: cleanReason,
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        so.id,
        { status: 'CANCELLED', termsAndConditions: nextTerms, remark: `Rejected: ${cleanReason}`.slice(0, 390) },
        'Sales',
        so.docNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'MRP_RUN') {
      const mrp = bomDefinitions.find((b) => b.id === item.id);
      if (!mrp) return;
      let nextWb = mrp.workbenchJson || '{}';
      try {
        const wb = JSON.parse(nextWb) as Record<string, unknown>;
        wb.approvalState = 'REJECTED';
        wb.approvedBy = actor;
        wb.approvedAt = stamp;
        wb.rejectedReason = cleanReason;
        nextWb = JSON.stringify(wb);
      } catch {
        nextWb = JSON.stringify({ approvalState: 'REJECTED', rejectedReason: cleanReason });
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
        mrp.id,
        { status: 'OBSOLETE', workbenchJson: nextWb, remark: `Rejected by ${actor}: ${cleanReason}`.slice(0, 390) },
        'Production',
        mrp.drawingNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'PURCHASE') {
      const po = rawPurchaseDocsRef.current.find((p) => p.id === item.id);
      if (!po) return;
      const meta = parsePurchaseGovernanceMeta(po);
      const nextTerms = mergePurchaseGovernanceMeta(po.termsText || '', {
        ...meta,
        approvalState: 'REJECTED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: cleanReason,
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        po.id,
        { status: 'REJECTED', termsText: nextTerms, updatedByName: actor, remark: `Rejected: ${cleanReason}`.slice(0, 390) },
        'Purchase',
        po.docNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'MR_MIV' || item.category === 'GRN_IQC') {
      const txn = rawStoreTxnsRef.current.find((t) => t.id === item.id);
      if (txn) {
        const wh = parseStoreWarehouseMeta(txn);
        const isGrn = txn.txnType === 'GRN';
        const nextBucket = isGrn ? 'REJECTION' : 'RAW';
        const nextLine = mergeStoreWarehouseMeta(txn.lineItemsText || '', {
          ...wh,
          warehouseBucket: nextBucket,
          approvalState: 'REJECTED',
          approvedBy: actor,
          approvedAt: stamp,
          rejectedReason: cleanReason,
        });
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          txn.id,
          {
            status: 'REJECTED',
            rejectedQty: isGrn ? Number(txn.qty || 0) : txn.rejectedQty,
            acceptedQty: isGrn ? 0 : txn.acceptedQty,
            location: nextBucket,
            lineItemsText: nextLine,
            remark: `Rejected by ${actor}: ${cleanReason}`.slice(0, 390),
          },
          'Store',
          txn.docNo,
          { allowApproveAction: true }
        );
        return;
      }
    }
    if (item.category === 'SUBCONTRACT') {
      const ch = visibleRawOutsourceChallans.find((c) => c.id === item.id);
      if (!ch) return;
      const meta = parseOutsourceScoMeta(ch);
      const nextRemark = mergeOutsourceScoMeta(`Rejected: ${cleanReason}`, { ...meta, approvalState: 'REJECTED' });
      await saveRecord(
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        ch.id,
        { remark: nextRemark },
        'Production',
        ch.challanNo,
        { allowApproveAction: true }
      );
      return;
    }
    if (item.category === 'QC_SERIAL' || item.category === 'GRN_IQC') {
      const qc = rawQcRecordsRef.current.find((q) => q.id === item.id);
      if (!qc) return;
      if (item.category === 'QC_SERIAL') {
        let serialIdHint = '';
        let serialNoHint = qc.batchNo || qc.refDocNo || '';
        try {
          const parsed = JSON.parse(qc.detailsJson || '{}') as Record<string, unknown>;
          if (parsed.serialId) serialIdHint = String(parsed.serialId);
          if (parsed.serialNo) serialNoHint = String(parsed.serialNo);
        } catch {
          // ignore
        }
        const linkedSerial = visibleRawValveSerials.find(
          (vs) =>
            (serialIdHint && vs.id === serialIdHint) ||
            (serialNoHint && vs.serialNo.toLowerCase() === serialNoHint.trim().toLowerCase())
        );
        const resolved = resolveSf7QcRejectionUpdate({
          qc,
          serial: linkedSerial,
          actorName: actor,
          timestamp: stamp,
          cleanReason,
        });
        await saveRecord(
          FIRESTORE_COLLECTIONS.QC_RECORDS,
          qc.id,
          resolved.qcPatch as unknown as Record<string, unknown>,
          'Quality & NDT',
          qc.reportNo,
          { allowApproveAction: true }
        );
        if (linkedSerial && resolved.serialPatch) {
          await saveRecord(
            FIRESTORE_COLLECTIONS.VALVE_SERIALS,
            linkedSerial.id,
            { ...linkedSerial, ...resolved.serialPatch } as unknown as Record<string, unknown>,
            'Quality & NDT',
            linkedSerial.serialNo,
            { allowApproveAction: true }
          );
        }
        return;
      }
      let nextDetails = qc.detailsJson || '{}';
      try {
        const d = JSON.parse(nextDetails) as Record<string, unknown>;
        d.approvalState = 'REJECTED';
        d.rejectedReason = cleanReason;
        nextDetails = JSON.stringify(d);
      } catch {
        nextDetails = JSON.stringify({ approvalState: 'REJECTED', rejectedReason: cleanReason });
      }
      await saveRecord(
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        qc.id,
        {
          result: 'FAIL',
          subStatus: 'REJECTED',
          decision: 'REJECT',
          rejectedQty: Number(qc.inspectedQty || 0),
          acceptedQty: 0,
          detailsJson: nextDetails,
          remarks: `Rejected: ${cleanReason}`.slice(0, 400),
        },
        'Quality & NDT',
        qc.reportNo,
        { allowApproveAction: true }
      );
      const refDocKey = (qc.refDocNo || '').trim().toLowerCase();
      if (refDocKey) {
        const linkedGrn = rawStoreTxnsRef.current.find(
          (t) =>
            t.txnType === 'GRN' &&
            (t.docNo.toLowerCase() === refDocKey ||
              parseStoreWarehouseMeta(t).grnScNo.toLowerCase() === refDocKey) &&
            (t.status === 'PENDING' || parseStoreWarehouseMeta(t).warehouseBucket === 'QUARANTINE')
        );
        if (linkedGrn) {
          const grnWh = parseStoreWarehouseMeta(linkedGrn);
          const nextGrnLine = mergeStoreWarehouseMeta(linkedGrn.lineItemsText || '', {
            ...grnWh,
            warehouseBucket: 'REJECTION',
            approvalState: 'REJECTED',
            approvedBy: actor,
            approvedAt: stamp,
            rejectedReason: cleanReason,
          });
          await saveRecord(
            FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
            linkedGrn.id,
            {
              status: 'REJECTED',
              rejectedQty: Number(linkedGrn.qty || 0),
              acceptedQty: 0,
              location: 'REJECTION',
              lineItemsText: nextGrnLine,
              remark: `Rejected by ${actor}: ${cleanReason}`.slice(0, 390),
            },
            'Store',
            linkedGrn.docNo,
            { allowApproveAction: true }
          );
        }
      }
      return;
    }
    if (item.category === 'SALES_INVOICE') {
      const inv = visibleRawFinanceVouchers.find((v) => v.id === item.id);
      if (!inv) return;
      const meta = parseInvoiceGovernanceMeta(inv);
      const nextCrates = mergeInvoiceGovernanceMeta(inv.packingCratesJson || '[]', {
        ...meta,
        approvalState: 'REJECTED',
        approvedBy: actor,
        approvedAt: stamp,
        rejectedReason: cleanReason,
      });
      await saveRecord(
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        inv.id,
        { status: 'CANCELLED', packingCratesJson: nextCrates },
        'Account Master',
        inv.voucherNo,
        { allowApproveAction: true }
      );
    }
  };

  const loadEnterpriseDemoScenario = async (): Promise<number> => {
    if (!handles || !user) {
      notify('Not connected to GVPL Cloud. Please sign in and retry.', 'error');
      return 0;
    }
    if (!isAdmin) {
      notify('Access Denied: Only Administrators can load the Dual Enterprise Demo Scenarios.', 'error');
      return 0;
    }
    const db = handles.db;
    const actor = currentMember?.displayName || user.displayName || 'GVPL Admin';
    const bundle = buildDualEnterpriseDemoBundle(financialYear || '26-27', actor);
    const groups: Array<{ col: string; entries: Array<{ docId: string; data: Record<string, unknown> }> }> = [
      { col: FIRESTORE_COLLECTIONS.ITEMS, entries: bundle.items as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.BOM_DEFINITIONS, entries: bundle.boms as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.SALES_DOCS, entries: bundle.salesDocs as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, entries: bundle.purchaseDocs as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, entries: bundle.storeTxns as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, entries: bundle.outsourceChallans as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.PRCS, entries: bundle.prcs as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.VALVE_SERIALS, entries: bundle.serials as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.QC_RECORDS, entries: bundle.qcRecords as Array<{ docId: string; data: Record<string, unknown> }> },
      { col: FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS, entries: bundle.qaRecords as Array<{ docId: string; data: Record<string, unknown> }> },
    ];
    let written = 0;
    try {
      for (const g of groups) {
        const allowed = COLLECTION_ALLOWED_KEYS[g.col];
        for (const entry of g.entries) {
          const targetRef = doc(wsCol(db, g.col), entry.docId);
          const existingSnap = await getDoc(targetRef);
          const payload: Record<string, unknown> = existingSnap.exists()
            ? {
                memberUids: activeMemberUids,
                updatedAt: serverTimestamp(),
              }
            : {
                memberUids: activeMemberUids,
                createdBy: user.uid,
                createdAt: serverTimestamp(),
                updatedAt: serverTimestamp(),
              };
          for (const [k, v] of Object.entries(entry.data)) {
            if (v === undefined) continue;
            if (!allowed || allowed.has(k)) {
              payload[k] = v;
            }
          }
          await setDoc(targetRef, payload, { merge: true });
          written += 1;
        }
      }
      notify(`Loaded Dual Enterprise Demo Scenarios (${written} records ensured across 10 collections).`, 'success');
      return written;
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      notify(`Failed to load demo scenarios: ${msg}`, 'error');
      return written;
    }
  };

  const resolvedAiKey = useMemo(() => {
    const out = resolveEffectiveAiCredentials({
      personalKey: personalAiKey,
      personalModel: personalAiModel,
      preference: aiKeyPreference,
      sharedPublic: sharedAiConfig,
      adminSharedKey: adminSharedAiKey,
    });
    return out;
  }, [personalAiKey, personalAiModel, aiKeyPreference, sharedAiConfig, adminSharedAiKey]);

  const aiSettingsStatus = useMemo(
    () =>
      evaluateAiSettingsStatus({
        personalKey: personalAiKey,
        personalModel: personalAiModel,
        preference: aiKeyPreference,
        sharedPublic: sharedAiConfig,
        adminSharedKey: adminSharedAiKey,
        isAdmin,
      }),
    [personalAiKey, personalAiModel, aiKeyPreference, sharedAiConfig, adminSharedAiKey, isAdmin]
  );

  const setPersonalAiSettings = (patch: { apiKey?: string; model?: string; preference?: AiKeyPreference }) => {
    const nextKey = patch.apiKey !== undefined ? patch.apiKey : personalAiKey;
    const nextModel = patch.model !== undefined ? patch.model : personalAiModel;
    const nextPref = patch.preference !== undefined ? patch.preference : aiKeyPreference;
    setPersonalAiKey(nextKey);
    setPersonalAiModel(nextModel);
    setAiKeyPreference(nextPref);
    if (activeAiScopeRef.current) {
      saveAiPrefsForScope(activeAiScopeRef.current, {
        apiKey: nextKey,
        model: nextModel,
        preference: nextPref,
      });
    }
  };

  const clearPersonalAiKey = async (): Promise<boolean> => {
    const ok = await confirmAction({
      title: 'Clear Personal Gemini Key?',
      message: 'This removes your personal API key from this browser/PC only. Offline ERP Brain remains available if no cloud key is active.',
      confirmLabel: 'Yes, Clear Key',
      cancelLabel: 'No, Keep Key',
      tone: 'danger',
    });
    if (!ok) return false;
    setPersonalAiKey('');
    if (activeAiScopeRef.current) {
      saveAiPrefsForScope(activeAiScopeRef.current, {
        apiKey: '',
        model: personalAiModel,
        preference: aiKeyPreference,
      });
    }
    notify('Cleared personal Gemini API key on this browser/PC.', 'info');
    return true;
  };

  const saveSharedAiConfig = async (patch: {
    sharedApiKey?: string;
    defaultModel?: string;
    workspaceKeyEnabled?: boolean;
    aiAgentEnabled?: boolean;
    legacyFeatureFlags?: LegacyFeatureFlags;
    saveSecretToAdminVault?: boolean;
  }) => {
    if (!handles || !user || !isAdmin) {
      const msg = 'Only GVPL Administrators can update Workspace Shared AI & Legacy Flags.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    try {
      const actorName = (currentMember?.displayName || user.displayName || 'Admin').trim().slice(0, 120);
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];

      const shouldWriteSecret = patch.saveSecretToAdminVault !== false && patch.sharedApiKey !== undefined;
      let maskedKeyLog = '';
      if (shouldWriteSecret) {
        const cleanSecret = (patch.sharedApiKey || '').trim().slice(0, 256);
        maskedKeyLog = maskApiKey(cleanSecret);
        const keyRef = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.AI_CONFIG, AI_ADMIN_KEY_DOC_ID);
        const keySnap = await getDoc(keyRef);
        const existingKeyData = keySnap.exists() ? keySnap.data() : null;
        const keyHasAudit = Boolean(
          existingKeyData &&
            typeof existingKeyData.createdBy === 'string' &&
            existingKeyData.createdBy.trim().length >= 2 &&
            existingKeyData.createdAt
        );
        const secretPayload = {
          sharedApiKey: cleanSecret,
          updatedByName: actorName,
          memberUids: membersList,
          updatedAt: serverTimestamp(),
        };
        if (keyHasAudit) {
          await updateDoc(keyRef, secretPayload);
        } else {
          await setDoc(keyRef, { ...secretPayload, createdBy: user.uid, createdAt: serverTimestamp() });
        }
        setAdminSharedAiKey(cleanSecret);
      }

      // Public document always stores sharedApiKey: '' so all active members can read defaults & flags with zero permission errors.
      const ref = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.AI_CONFIG, AI_PUBLIC_CONFIG_DOC_ID);
      const snap = await getDoc(ref);
      const existingData = snap.exists() ? snap.data() : null;
      const hasValidAudit = Boolean(
        existingData &&
          typeof existingData.createdBy === 'string' &&
          existingData.createdBy.trim().length >= 2 &&
          existingData.createdAt
      );
      const nextPayload = {
        sharedApiKey: '',
        defaultModel: (patch.defaultModel || sharedAiConfig?.defaultModel || ERP_CONSTANTS.AI_MODELS[0]).trim().slice(0, 80),
        workspaceKeyEnabled:
          patch.workspaceKeyEnabled !== undefined
            ? patch.workspaceKeyEnabled
            : Boolean(sharedAiConfig?.workspaceKeyEnabled),
        aiAgentEnabled:
          patch.aiAgentEnabled !== undefined
            ? patch.aiAgentEnabled
            : (sharedAiConfig?.aiAgentEnabled ?? true),
        legacyFeatureFlags: patch.legacyFeatureFlags ?? legacyFlags,
        updatedByName: actorName,
        memberUids: membersList,
        updatedAt: serverTimestamp(),
      };
      if (hasValidAudit) {
        await updateDoc(ref, nextPayload);
      } else {
        await setDoc(ref, { ...nextPayload, createdBy: user.uid, createdAt: serverTimestamp() });
      }
      await writeAudit(
        handles.db,
        user,
        'AI & System',
        'SETTINGS',
        'ai_config/main',
        `Updated workspace AI defaults & flags (sharedKeyEnabled=${nextPayload.workspaceKeyEnabled}${maskedKeyLog ? `, key=${maskedKeyLog}` : ''}, model=${nextPayload.defaultModel})`
      );
      notify('Workspace AI Settings & Feature Flags saved.', 'success');
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save Workspace AI settings.');
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const applySubSectionForDestination = (dest: ErpDestination, sub?: string) => {
    if (!sub) return;
    if (dest === 'ITEM_MASTER') setItemSubSection(sub as ItemMasterSection);
    if (dest === 'USER_MASTER') setUserSubSection(sub as UserMasterSection);
    if (dest === 'PURCHASE') setPurchaseSubSection(sub as PurchaseSection);
    if (dest === 'STORE') setStoreSubSection(sub as StoreSection);
    if (dest === 'PRODUCTION') setProductionSubSection(sub as ProductionSection);
    if (dest === 'SALES') setSalesSubSection(sub as SalesSection);
    if (dest === 'PACKING_DISPATCH') {
      const upper = sub.toUpperCase();
      if (upper === 'QUEUE' || upper === 'PACKING' || upper === 'CHALLAN' || upper === 'READINESS') {
        setPackingDispatchSubSection(upper as PackingDispatchSection);
      } else {
        setPackingDispatchSubSection('PACKING');
      }
    }
    if (dest === 'QUALITY_NDT') setQualitySubSection(sub as QualitySectionKey);
  };

  const navigateToIbr = useCallback(
    (prefill: IbrPrefillDraft) => {
      setPendingIbrPrefill(prefill);
      setQualitySubSection('IBR');
      setDestination('QUALITY_NDT');
    },
    [setDestination]
  );

  const navigateToMasterCreator = (
    fromLabel: string,
    targetDestination: ErpDestination,
    targetSubSection?: string
  ) => {
    setPendingReturnContext({
      fromLabel,
      destination,
      itemSubSection,
      userSubSection,
      purchaseSubSection,
      storeSubSection,
      productionSubSection,
    });
    setDestination(targetDestination);
    applySubSectionForDestination(targetDestination, targetSubSection);
  };

  const returnToCaller = () => {
    if (!pendingReturnContext) return;
    setDestination(pendingReturnContext.destination);
    if (pendingReturnContext.itemSubSection) setItemSubSection(pendingReturnContext.itemSubSection);
    if (pendingReturnContext.userSubSection) setUserSubSection(pendingReturnContext.userSubSection);
    if (pendingReturnContext.purchaseSubSection) setPurchaseSubSection(pendingReturnContext.purchaseSubSection);
    if (pendingReturnContext.storeSubSection) setStoreSubSection(pendingReturnContext.storeSubSection);
    if (pendingReturnContext.productionSubSection) setProductionSubSection(pendingReturnContext.productionSubSection);
    setPendingReturnContext(null);
  };

  const clearReturnContext = () => setPendingReturnContext(null);

  const undoPendingDelete = useCallback(
    (token: string) => {
      const entry = pendingDeleteTimersRef.current.get(token);
      if (entry) {
        window.clearTimeout(entry.timerId);
        pendingDeleteTimersRef.current.delete(token);
        notify(`Restored ${entry.label} (delete cancelled).`, 'success');
      }
      setPendingDeletes((prev) => prev.filter((p) => p.token !== token));
    },
    [notify]
  );

  const scheduleDeferredDelete = useCallback(
    async (
      collectionName: string,
      id: string,
      label: string,
      commitFn: () => Promise<void>,
      requireConfirm = true
    ): Promise<boolean> => {
      const token = `${collectionName}::${id}`;
      if (pendingDeleteTimersRef.current.has(token)) {
        return false;
      }
      if (requireConfirm) {
        const reversesCounters =
          collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS ||
          collectionName === FIRESTORE_COLLECTIONS.DISPATCHES ||
          collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS ||
          collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS;
        const ok = await confirmAction({
          title: 'Delete Record?',
          message: reversesCounters
            ? collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS
              ? `Are you sure you want to permanently delete "${label}"? This will immediately delete it from Firebase Cloud and recalculate live demand across Item Master, Production, MRP & Dashboard.`
              : `Are you sure you want to permanently delete "${label}"? This will immediately delete it from Firebase Cloud and recalculate stock & linked records.`
            : `Are you sure you want to permanently delete "${label}" from Firebase Cloud?`,
          confirmLabel: 'Yes, Delete Now',
          cancelLabel: 'No, Cancel',
          tone: 'danger',
        });
        if (!ok) return false;
      }
      setPendingDeletes((prev) => [...prev, { token, collectionName, id, label, expiresAt: Date.now() }]);
      try {
        await commitFn();
      } finally {
        setPendingDeletes((prev) => prev.filter((p) => p.token !== token));
      }
      return true;
    },
    [confirmAction]
  );

  const aiLearningRules = useMemo(() => rawAiLearningRules, [rawAiLearningRules]);

  const saveAiLearningRule = async (
    input: Partial<AiLearningRuleRecord> & { title: string; instruction: string; id?: string }
  ): Promise<void> => {
    const actorName = (currentMember?.displayName || user?.displayName || 'GVPL User').trim().slice(0, 100);
    const ruleId = input.id || slugId('ailr');
    const cleanPayload: Omit<AiLearningRuleRecord, 'id'> = {
      recordType: input.recordType === 'FEEDBACK' ? 'FEEDBACK' : 'RULE',
      category: input.category || 'SOP_RULE',
      title: input.title.trim().slice(0, 120),
      instruction: input.instruction.trim().slice(0, 800),
      moduleScope: (input.moduleScope || 'ALL').trim().slice(0, 40),
      languageHint: (input.languageHint || 'AUTO').trim().slice(0, 20),
      enabled: input.enabled === undefined ? true : Boolean(input.enabled),
      helpfulCount: Math.max(0, Math.trunc(Number(input.helpfulCount || 0))),
      unhelpfulCount: Math.max(0, Math.trunc(Number(input.unhelpfulCount || 0))),
      createdByName: input.createdByName || actorName,
      updatedByName: actorName,
      memberUids: activeMemberUids.length ? activeMemberUids : user?.uid ? [user.uid] : [],
      createdBy: input.createdBy || user?.uid || 'local',
    };

    const nextRecord: AiLearningRuleRecord = { id: ruleId, ...cleanPayload };
    setRawAiLearningRules((prev) => {
      const exists = prev.some((r) => r.id === ruleId);
      const next = exists ? prev.map((r) => (r.id === ruleId ? nextRecord : r)) : [nextRecord, ...prev];
      saveCachedLearningRules(next);
      return next;
    });

    if (handles && user) {
      try {
        const ref = doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY), ruleId);
        const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
        if (input.id && !input.id.startsWith('local_')) {
          await updateDoc(ref, {
            recordType: cleanPayload.recordType,
            category: cleanPayload.category,
            title: cleanPayload.title,
            instruction: cleanPayload.instruction,
            moduleScope: cleanPayload.moduleScope,
            languageHint: cleanPayload.languageHint,
            enabled: cleanPayload.enabled,
            helpfulCount: cleanPayload.helpfulCount,
            unhelpfulCount: cleanPayload.unhelpfulCount,
            updatedByName: actorName,
            memberUids: membersList,
            updatedAt: serverTimestamp(),
          });
        } else {
          await setDoc(ref, {
            ...cleanPayload,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
      } catch {
        // Local cache preserves the rule smoothly if cloud write fails
      }
    }
    notify(`GVPL Dost learned "${cleanPayload.title}".`, 'success');
  };

  const importAiLearningRules = async (
    candidates: RuleImportCandidate[],
    overwriteDuplicates: boolean
  ): Promise<{ imported: number; skipped: number }> => {
    let imported = 0;
    let skipped = 0;
    for (const c of candidates) {
      if (c.isDuplicate && !overwriteDuplicates) {
        skipped += 1;
        continue;
      }
      await saveAiLearningRule({
        ...c.record,
        id: c.isDuplicate ? c.existingId : undefined,
        recordType: 'RULE',
      });
      imported += 1;
    }
    notify(`Imported ${imported} rule(s)${skipped > 0 ? ` (${skipped} duplicate(s) skipped)` : ''}.`, 'success');
    return { imported, skipped };
  };

  const deleteAiLearningRule = async (rule: AiLearningRuleRecord): Promise<void> => {
    const isFeedback = rule.recordType === 'FEEDBACK';
    const ok = await confirmAction({
      title: isFeedback ? 'Delete Feedback Log?' : 'Delete AI Rule?',
      message: `Are you sure you want to delete "${rule.title}"?`,
      confirmLabel: 'Yes, Delete',
      cancelLabel: 'No, Cancel',
      tone: 'danger',
    });
    if (!ok) return;
    setRawAiLearningRules((prev) => {
      const next = prev.filter((r) => r.id !== rule.id);
      saveCachedLearningRules(next);
      return next;
    });
    if (handles && user && !rule.id.startsWith('local_')) {
      try {
        await deleteDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY), rule.id));
      } catch {
        // Keep deleted locally
      }
    }
    notify(`Removed ${isFeedback ? 'feedback log' : 'learned rule'} "${rule.title}".`, 'info');
  };

  const clearAiFeedbackLogs = async (): Promise<number> => {
    const logs = aiLearningRules.filter((r) => r.recordType === 'FEEDBACK');
    if (logs.length === 0) {
      notify('No feedback logs to clear.', 'info');
      return 0;
    }
    const ok = await confirmAction({
      title: 'Clear All Feedback Logs?',
      message: `Remove ${logs.length} feedback signal(s)? Your active SOP rules will not be affected.`,
      confirmLabel: 'Yes, Clear Logs',
      cancelLabel: 'No, Cancel',
      tone: 'danger',
    });
    if (!ok) return 0;
    const ids = new Set(logs.map((r) => r.id));
    setRawAiLearningRules((prev) => {
      const next = prev.filter((r) => !ids.has(r.id));
      saveCachedLearningRules(next);
      return next;
    });
    if (handles && user) {
      for (const rec of logs) {
        if (!rec.id.startsWith('local_')) {
          try {
            await deleteDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.AI_LEARNING_MEMORY), rec.id));
          } catch {
            // Keep cleared locally
          }
        }
      }
    }
    notify(`Cleared ${logs.length} feedback log(s).`, 'success');
    return logs.length;
  };

  const recordAiMessageFeedback = async (params: {
    prompt: string;
    responseSnippet: string;
    helpful: boolean;
    moduleScope?: string;
    languageHint?: string;
  }): Promise<void> => {
    await saveAiLearningRule({
      recordType: 'FEEDBACK',
      category: 'FEEDBACK_LOG',
      title: `${params.helpful ? 'Helpful' : 'Needs Improvement'}: ${(params.prompt || 'AI Reply').slice(0, 60)}`,
      instruction: `Prompt: ${params.prompt.slice(0, 200)} | Outcome: ${params.responseSnippet.slice(0, 280)}`,
      moduleScope: params.moduleScope || destination || 'ALL',
      languageHint: params.languageHint || 'AUTO',
      enabled: true,
      helpfulCount: params.helpful ? 1 : 0,
      unhelpfulCount: params.helpful ? 0 : 1,
    });
  };

  const logAdminAudit = async (
    moduleLabel: string,
    action: AuditLogRecord['action'],
    docRef: string,
    summary: string
  ): Promise<void> => {
    if (!handles || !user) return;
    await writeAudit(handles.db, user, moduleLabel, action, docRef, summary);
  };

  const executeDeleteRecord = async (
    collectionName: string,
    id: string,
    moduleLabel: string,
    docRefLabel: string,
    isAdminForceOverride: boolean,
    onCommit?: () => Promise<void>
  ): Promise<boolean> => {
    if (!handles || !user) return false;
    const db = handles.db;
    const actor = user;
    return scheduleDeferredDelete(
      collectionName,
      id,
      docRefLabel,
      async () => {
      try {
        const removedStoreTxn =
          collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS
            ? rawStoreTxnsRef.current.find((x) => x.id === id)
            : undefined;
        const removedQc =
          collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS
            ? rawQcRecordsRef.current.find((x) => x.id === id)
            : undefined;
        const removedDispatch =
          collectionName === FIRESTORE_COLLECTIONS.DISPATCHES
            ? rawDispatchRecordsRef.current.find((x) => x.id === id)
            : undefined;
        const removedPurchase =
          collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS
            ? rawPurchaseDocsRef.current.find((x) => x.id === id)
            : undefined;
        const removedSales =
          collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS
            ? rawSalesDocsRef.current.find((x) => x.id === id)
            : undefined;
        const removedPrc =
          collectionName === FIRESTORE_COLLECTIONS.PRCS
            ? rawPrcOrdersRef.current.find((x) => x.id === id)
            : undefined;
        const removedProcessLog =
          collectionName === FIRESTORE_COLLECTIONS.PROCESS_LOGS
            ? rawProcessLogs.find((x) => x.id === id)
            : undefined;
        const removedOutsource =
          collectionName === FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS
            ? rawOutsourceChallans.find((x) => x.id === id)
            : undefined;
        const removedScrap =
          collectionName === FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS
            ? rawGateAndAuditRecords.find((x) => x.id === id)
            : undefined;
        const removedMaint =
          collectionName === FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME
            ? rawMachineDowntime.find((x) => x.id === id)
            : undefined;

        const targetRef = doc(wsCol(db, collectionName), id);
        await deleteDoc(targetRef);
        void bumpGlobalRollupCounter(db, actor.uid, activeMemberUids, collectionName, -1);
        const serverCheck = await verifyDeleteOnServer(db, targetRef);
        await writeAudit(
          db,
          actor,
          moduleLabel,
          isAdminForceOverride ? 'ADMIN_FORCE_DELETE' : 'DELETE',
          docRefLabel,
          isAdminForceOverride
            ? `Admin force deleted ${docRefLabel} from Desktop (bypassed linked-record guard, status: ${serverCheck})`
            : `Deleted ${docRefLabel} from Desktop (status: ${serverCheck})`
        );

        let nextPurchaseDocs = rawPurchaseDocsRef.current;
        let nextSalesDocs = rawSalesDocsRef.current;
        let nextPrcOrders = rawPrcOrdersRef.current;
        let nextQcRecords = rawQcRecordsRef.current;
        let nextStoreTxns = rawStoreTxnsRef.current;
        const extraAffectedItems = new Set<string>();

        const resetRejectionReviewIfLinked = async (refToken: string) => {
          const token = refToken.trim().toLowerCase();
          if (!token || !token.startsWith('rej/')) return;
          const linkedReviews = nextQcRecords.filter(
            (q) =>
              effectiveQcModule(q) === 'REJECTION_REVIEW' &&
              q.consequenceApplied &&
              (q.reportNo || '').trim().toLowerCase() === token
          );
          for (const rev of linkedReviews) {
            await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.QC_RECORDS), rev.id), {
              subStatus: 'PARTIAL_PENDING',
              consequenceApplied: false,
              updatedAt: serverTimestamp(),
            }).catch(() => {});
            nextQcRecords = nextQcRecords.map((q) =>
              q.id === rev.id ? { ...q, subStatus: 'PARTIAL_PENDING', consequenceApplied: false } : q
            );
          }
        };

        if (collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS) {
          nextPurchaseDocs = nextPurchaseDocs.filter((x) => x.id !== id);
          if (removedPurchase?.docType === 'PO' && (removedPurchase.indentRefNo || '').trim()) {
            const indKey = (removedPurchase.indentRefNo || '').trim().toLowerCase();
            const hasOtherPo = nextPurchaseDocs.some(
              (p) => p.docType === 'PO' && (p.indentRefNo || '').trim().toLowerCase() === indKey
            );
            const parentIndent = nextPurchaseDocs.find(
              (p) => p.docType === 'INDENT' && p.docNo.trim().toLowerCase() === indKey
            );
            if (!hasOtherPo && parentIndent && parentIndent.status === 'COMPLETED') {
              await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.PURCHASE_ORDERS), parentIndent.id), {
                status: 'APPROVED',
                updatedAt: serverTimestamp(),
              }).catch(() => {});
              nextPurchaseDocs = nextPurchaseDocs.map((p) =>
                p.id === parentIndent.id ? { ...p, status: 'APPROVED' } : p
              );
            }
          }
          await syncItemOperationalCounters({ purchaseDocs: nextPurchaseDocs });
        } else if (collectionName === FIRESTORE_COLLECTIONS.PRCS) {
          nextPrcOrders = nextPrcOrders.filter((x) => x.id !== id);
          if (removedPrc?.prcType === 'REWORK' && removedPrc.instruction) {
            const m = removedPrc.instruction.match(/REJ\/[\w/-]+/i);
            if (m) await resetRejectionReviewIfLinked(m[0]);
          }
          await syncItemOperationalCounters({ prcOrders: nextPrcOrders, qcRecords: nextQcRecords });
        } else if (collectionName === FIRESTORE_COLLECTIONS.PROCESS_LOGS) {
          if (removedProcessLog) {
            const linkedPrc = nextPrcOrders.find(
              (p) =>
                (removedProcessLog.prcId && p.id === removedProcessLog.prcId) ||
                p.prcNo.trim().toLowerCase() === (removedProcessLog.prcNo || '').trim().toLowerCase()
            );
            if (linkedPrc) {
              const reversal = computeQrLogDeletionReversal(linkedPrc, removedProcessLog);
              await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.PRCS), linkedPrc.id), {
                ...reversal,
                updatedAt: serverTimestamp(),
              }).catch(() => {});
              nextPrcOrders = nextPrcOrders.map((p) => (p.id === linkedPrc.id ? { ...p, ...reversal } : p));
            }
          }
          await syncItemOperationalCounters({ prcOrders: nextPrcOrders });
        } else if (collectionName === FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS) {
          if (removedOutsource?.challanNo) {
            const chKey = removedOutsource.challanNo.trim().toLowerCase();
            const linkedVqc = nextQcRecords.filter(
              (q) =>
                effectiveQcModule(q) === 'VENDOR_INSPECTION' &&
                (q.refDocNo || '').trim().toLowerCase() === chKey &&
                String(q.subStatus || '').toUpperCase() !== 'COMPLETED'
            );
            for (const q of linkedVqc) {
              await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.QC_RECORDS), q.id)).catch(() => {});
              nextQcRecords = nextQcRecords.filter((x) => x.id !== q.id);
            }
            const linkedScraps = rawGateAndAuditRecords.filter(
              (g) => g.recordType === 'SCRAP_REGISTER' && (g.refDocNo || '').trim().toLowerCase() === chKey
            );
            for (const scr of linkedScraps) {
              await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS), scr.id)).catch(() => {});
            }
          }
          await syncItemOperationalCounters({ qcRecords: nextQcRecords });
        } else if (collectionName === FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS) {
          if (removedScrap?.recordType === 'SCRAP_REGISTER') {
            const refRej = (removedScrap.refDocNo || '').trim().match(/^REJ\/[\w/-]+$/i)?.[0];
            const remarkRej = (removedScrap.remark || '').match(/REJ\/[\w/-]+/i)?.[0];
            const rejToken = refRej || remarkRej || '';
            if (rejToken) await resetRejectionReviewIfLinked(rejToken);
          }
          if (nextQcRecords !== rawQcRecordsRef.current) {
            await syncItemOperationalCounters({ qcRecords: nextQcRecords });
          }
        } else if (collectionName === FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME) {
          if (
            removedMaint &&
            removedMaint.recordType === 'PM_PLAN' &&
            (removedMaint.status === 'RESOLVED' || removedMaint.workflowStage === 'COMPLETED') &&
            removedMaint.linkedGaugeCode
          ) {
            const gCode = removedMaint.linkedGaugeCode.trim().toLowerCase();
            const followUps = rawMachineDowntime.filter(
              (m) =>
                m.id !== id &&
                m.recordType === 'PM_PLAN' &&
                m.workflowStage === 'PLANNED' &&
                (m.linkedGaugeCode || '').trim().toLowerCase() === gCode &&
                (m.remark || '').toLowerCase().includes((removedMaint.logNo || '').trim().toLowerCase())
            );
            for (const fm of followUps) {
              await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME), fm.id)).catch(() => {});
            }
          }
        } else if (collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS) {
          nextQcRecords = nextQcRecords.filter((x) => x.id !== id);
          if (removedQc) {
            const qMod = effectiveQcModule(removedQc);
            if (qMod === 'INWARD_QC') {
              const grnRef = (removedQc.refDocNo || '').trim().toLowerCase();
              const grnId = parseQualityDetails(removedQc.detailsJson).grnId || '';
              const parentGrn = nextStoreTxns.find(
                (t) =>
                  t.txnType === 'GRN' &&
                  ((grnId && t.id === grnId) || (grnRef && t.docNo.trim().toLowerCase() === grnRef))
              );
              if (parentGrn) {
                await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), parentGrn.id), {
                  status: 'PENDING',
                  acceptedQty: 0,
                  rejectedQty: 0,
                  missedQty: 0,
                  scrapQty: 0,
                  updatedAt: serverTimestamp(),
                }).catch(() => {});
                nextStoreTxns = nextStoreTxns.map((t) =>
                  t.id === parentGrn.id
                    ? { ...t, status: 'PENDING', acceptedQty: 0, rejectedQty: 0, missedQty: 0, scrapQty: 0 }
                    : t
                );
                extractItemNamesFromRecord(
                  FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
                  parentGrn as unknown as Record<string, unknown>
                ).forEach((n) => extraAffectedItems.add(n));
              }
            } else if (
              qMod === 'FINAL_INSPECTION' &&
              String(removedQc.subStatus || '').trim().toUpperCase() === 'COMPLETED' &&
              removedQc.prcNo
            ) {
              const prcKey = removedQc.prcNo.trim().toLowerCase();
              const parentPrc = nextPrcOrders.find((p) => p.prcNo.trim().toLowerCase() === prcKey);
              if (parentPrc) {
                const delAcc = Number(removedQc.acceptedQty || 0);
                const delRej = Number(removedQc.rejectedQty || 0);
                const nextCompleted = Math.max(0, roundStoreQty((parentPrc.completedQty || 0) - delAcc));
                const nextRejected = Math.max(0, roundStoreQty((parentPrc.rejectedQty || 0) - delRej));
                const nextPendingQc = Math.max(0, roundStoreQty((parentPrc.pendingQcQty || 0) + delAcc + delRej));
                const prcTotal = Number(parentPrc.qty || 0);
                const isStillComplete = prcTotal > 0 && nextCompleted + nextRejected >= prcTotal && nextPendingQc <= 0.001;
                const nextStatus: PrcRecord['status'] =
                  parentPrc.status === 'COMPLETED' && !isStillComplete ? 'IN_PROGRESS' : parentPrc.status;
                await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.PRCS), parentPrc.id), {
                  completedQty: nextCompleted,
                  rejectedQty: nextRejected,
                  pendingQcQty: nextPendingQc,
                  status: nextStatus,
                  updatedAt: serverTimestamp(),
                }).catch(() => {});
                nextPrcOrders = nextPrcOrders.map((p) =>
                  p.id === parentPrc.id
                    ? {
                        ...p,
                        completedQty: nextCompleted,
                        rejectedQty: nextRejected,
                        pendingQcQty: nextPendingQc,
                        status: nextStatus,
                      }
                    : p
                );
              }
            }
          }
          extractItemNamesFromRecord(
            collectionName,
            removedQc as unknown as Record<string, unknown>
          ).forEach((n) => extraAffectedItems.add(n));
          await syncItemOperationalCounters({
            qcRecords: nextQcRecords,
            storeTxns: nextStoreTxns,
            prcOrders: nextPrcOrders,
            reconcileStockItemNames: Array.from(extraAffectedItems),
          });
        } else if (collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS) {
          nextSalesDocs = nextSalesDocs.filter((x) => x.id !== id);
          if (removedSales?.sourceDocId) {
            const srcId = removedSales.sourceDocId.trim();
            const hasOther = nextSalesDocs.some(
              (s) =>
                s.sourceDocId === srcId &&
                s.docType === removedSales.docType &&
                !['CANCELLED', 'REGRETTED'].includes(String(s.status || '').toUpperCase())
            );
            const parentDoc = nextSalesDocs.find((s) => s.id === srcId);
            if (!hasOther && parentDoc && parentDoc.status === 'COMPLETED') {
              const revertStatus = parentDoc.docType === 'ENQUIRY' ? 'PENDING' : 'APPROVED';
              await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.SALES_DOCS), parentDoc.id), {
                status: revertStatus,
                updatedAt: serverTimestamp(),
              }).catch(() => {});
              nextSalesDocs = nextSalesDocs.map((s) =>
                s.id === parentDoc.id ? { ...s, status: revertStatus } : s
              );
            }
          }
          await syncItemOperationalCounters({ salesDocs: nextSalesDocs });
        } else if (collectionName === FIRESTORE_COLLECTIONS.DISPATCHES) {
          await syncItemOperationalCounters({
            dispatchRecords: rawDispatchRecordsRef.current.filter((x) => x.id !== id),
            reconcileStockItemNames: extractItemNamesFromRecord(
              collectionName,
              removedDispatch as unknown as Record<string, unknown>
            ),
          });
        } else if (collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS) {
          await syncItemOperationalCounters({
            storeTxns: nextStoreTxns.filter((x) => x.id !== id),
            reconcileStockItemNames: extractItemNamesFromRecord(
              collectionName,
              removedStoreTxn as unknown as Record<string, unknown>
            ),
          });
        }
        if (onCommit) {
          await onCommit();
        }
        if (serverCheck === 'VERIFIED_DELETED') {
          setLastServerSyncAt(nowDisplayTime());
        }
        const msg = formatDeleteVerificationMessage(docRefLabel, serverCheck, isAdminForceOverride);
        notify(msg.text, msg.tone);
      } catch (err) {
        const msg = formatCloudError(err, `Failed to delete ${docRefLabel}.`, {
          email: actor?.email,
          role: currentMember?.role,
          databaseId: firebaseConfig?.databaseId,
          collectionName,
        });
        notify(msg, 'error');
      }
    }, !isAdminForceOverride);
  };

  const deleteRecord = async (
    collectionName: string,
    id: string,
    moduleLabel: string,
    docRefLabel: string,
    options?: { onCommit?: () => Promise<void> }
  ): Promise<boolean> => {
    if (!handles || !user) return false;
    const targetMod = collectionToModuleKey(collectionName);
    const cfgRow =
      collectionName === FIRESTORE_COLLECTIONS.CONFIG_MASTERS
        ? configMasters.find((c) => c.id === id)
        : undefined;
    const storeRow =
      collectionName === FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS
        ? rawStoreTxnsRef.current.find((s) => s.id === id)
        : undefined;
    const isAdminOnlyStoreDelete =
      storeRow != null &&
      (storeRow.txnType === 'OPENING_STOCK' || storeRow.txnType === 'STOCK_ADJUSTMENT');
    const isAdminOnlyDelete =
      collectionName === FIRESTORE_COLLECTIONS.EMPLOYEES ||
      collectionName === FIRESTORE_COLLECTIONS.MEMBERS ||
      (cfgRow ? isHrMasterType(cfgRow.masterType) : false) ||
      isAdminOnlyStoreDelete;
    if (isAdminOnlyDelete && !isAdmin) {
      notify(
        isAdminOnlyStoreDelete
          ? 'Access Denied: Only GVPL Workspace Administrators can delete Opening Stock or Stock Adjustment entries.'
          : 'Access Denied: Only GVPL Workspace Administrators can delete Users, Roles, or HR Masters.',
        'error'
      );
      return false;
    }
    if (collectionName === FIRESTORE_COLLECTIONS.EMPLOYEES) {
      const emp = employees.find((e) => e.id === id);
      const linkedOwner = emp
        ? members.find(
            (m) =>
              isProtectedOwnerMember(m) &&
              ((emp.linkedUid && (m.uid === emp.linkedUid || m.id === emp.linkedUid)) ||
                (emp.email && m.email.toLowerCase() === emp.email.toLowerCase()))
          )
        : undefined;
      if (linkedOwner) {
        notify('Primary Workspace Owner employee profile is protected and cannot be deleted.', 'error');
        return false;
      }
    }
    const purchaseRow =
      collectionName === FIRESTORE_COLLECTIONS.PURCHASE_ORDERS
        ? rawPurchaseDocs.find((p) => p.id === id)
        : undefined;
    const isStoreReqDelete =
      purchaseRow != null &&
      purchaseRow.docType === 'INDENT' &&
      (String(purchaseRow.refNo || '').trim().toUpperCase() === 'STORE_REQ' ||
        String(purchaseRow.partyName || '').trim().toUpperCase().includes('STORE'));
    const isMaintMasterDelete =
      cfgRow != null &&
      ['MAINTENANCE_ACTIVITY', 'IDLE_REASON', 'MACHINE'].includes(
        String(cfgRow.masterType || '').trim().toUpperCase()
      );
    const isProdMasterDelete =
      cfgRow != null &&
      ['PROCESS_STAGE', 'REJECTION_REASON', 'IDLE_REASON', 'REWORK_REASON'].includes(
        String(cfgRow.masterType || '').trim().toUpperCase()
      );
    const qcRow =
      collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS
        ? rawQcRecordsRef.current.find((q) => q.id === id)
        : undefined;
    const deleteAllowed =
      collectionName === FIRESTORE_COLLECTIONS.VENDOR_RATES
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Production', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Account Master', 'D')
        : isStoreReqDelete
        ? canPerformModuleAction(currentMember, isAdmin, 'Purchase', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'D')
        : isMaintMasterDelete
        ? canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Configuration', 'D')
        : isProdMasterDelete
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Configuration', 'D')
        : collectionName === FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE ||
          collectionName === FIRESTORE_COLLECTIONS.PAYROLL_RECORDS ||
          collectionName === FIRESTORE_COLLECTIONS.PROCESS_LOGS
        ? isAdmin
        : collectionName === FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME
        ? isAdmin || canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'D')
        : collectionName === FIRESTORE_COLLECTIONS.TOOLING_ASSETS
        ? canPerformModuleAction(currentMember, isAdmin, 'Production', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Maintenance', 'D') ||
          canPerformModuleAction(currentMember, isAdmin, 'Store', 'D')
        : collectionName === FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS
        ? (() => {
            const gateRow = rawGateAndAuditRecords.find((g) => g.id === id);
            return (
              isAdmin ||
              (gateRow?.recordType === 'SCRAP_REGISTER' &&
                (canPerformModuleAction(currentMember, isAdmin, 'Store', 'D') ||
                  canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'D') ||
                  canPerformModuleAction(currentMember, isAdmin, 'Production', 'D')))
            );
          })()
        : collectionName === FIRESTORE_COLLECTIONS.QC_RECORDS
        ? canPerformModuleAction(currentMember, isAdmin, 'Quality & NDT', 'D') ||
          Boolean(
            qcRow &&
              effectiveQcModule(qcRow) === 'INWARD_QC' &&
              canPerformModuleAction(currentMember, isAdmin, 'Store', 'D')
          )
        : canPerformModuleAction(currentMember, isAdmin, targetMod, 'D');
    if (!deleteAllowed) {
      notify(`Read-Only / Access Denied: You do not have permission to delete records in ${targetMod}.`, 'error');
      return false;
    }
    if (!legacyFlags.legacyAdminDeleteBypass) {
      const check = findLinkedRecordsForMaster(collectionName, id, {
        configMasters,
        items,
        parties,
        employees,
        purchaseDocs: rawPurchaseDocs,
        storeTxns: rawStoreTxns,
        prcOrders: rawPrcOrders,
        processLogs: rawProcessLogs,
        outsourceChallans: rawOutsourceChallans,
        qcRecords: rawQcRecords,
        salesDocs: rawSalesDocs,
        dispatchRecords: rawDispatchRecords,
        shiftAttendance: rawShiftAttendance,
        machineDowntime: rawMachineDowntime,
        ibrLogs: rawIbrLogs,
        ibrMoves: rawIbrMoves,
      });
      if (check.links.length > 0) {
        setDeleteBlocker({
          open: true,
          collectionName,
          id,
          moduleLabel,
          docRefLabel,
          targetLabel: check.targetLabel || docRefLabel,
          links: check.links,
          onCommit: options?.onCommit,
        });
        notify(`Cannot delete ${docRefLabel}: used in ${check.links.length} record(s).`, 'error');
        return false;
      }
    }
    return executeDeleteRecord(collectionName, id, moduleLabel, docRefLabel, false, options?.onCommit);
  };

  const forceDeleteBlockedRecord = async (): Promise<boolean> => {
    if (!isAdmin) {
      notify('Only an active Admin can force delete linked records.', 'error');
      return false;
    }
    if (!deleteBlocker.collectionName || !deleteBlocker.id) return false;
    const { collectionName, id, moduleLabel, docRefLabel, onCommit } = deleteBlocker;
    setDeleteBlocker({
      open: false,
      mode: 'DELETE',
      collectionName: '',
      id: '',
      moduleLabel: '',
      docRefLabel: '',
      targetLabel: '',
      links: [],
    });
    return executeDeleteRecord(collectionName, id, moduleLabel, docRefLabel, true, onCommit);
  };

  const reverseWorkflowRecord = async (
    collectionName: string,
    id: string,
    moduleLabel: string,
    docRefLabel: string,
    reason?: string
  ): Promise<boolean> => {
    if (!handles || !user || !id.trim()) return false;
    const targetMod = collectionToModuleKey(collectionName);
    const reverseAllowed =
      canPerformModuleAction(currentMember, isAdmin, targetMod, 'W') ||
      canPerformModuleAction(currentMember, isAdmin, targetMod, 'D');
    if (!reverseAllowed) {
      notify(`Access Denied: Modify or Delete permission required to reverse entries in ${targetMod}.`, 'error');
      return false;
    }

    const plan = planReverseTransition(
      collectionName,
      id,
      {
        salesDocs: rawSalesDocsRef.current,
        purchaseDocs: rawPurchaseDocsRef.current,
        storeTxns: rawStoreTxnsRef.current,
        prcOrders: rawPrcOrdersRef.current,
        processLogs: rawProcessLogs,
        outsourceChallans: rawOutsourceChallans,
        qcRecords: rawQcRecordsRef.current,
        dispatchRecords: rawDispatchRecordsRef.current,
        financeVouchers: rawFinanceVouchers,
        gateAndAuditRecords: rawGateAndAuditRecords,
        items: rawItemsRef.current,
        bomDefinitions,
        machineDowntime: rawMachineDowntime,
      },
      { isAdmin, reason }
    );

    if (!plan.allowed) {
      if (plan.links.length > 0) {
        setDeleteBlocker({
          open: true,
          mode: 'REVERSE',
          collectionName,
          id,
          moduleLabel,
          docRefLabel,
          targetLabel: plan.targetLabel || docRefLabel,
          links: plan.links,
        });
      }
      notify(plan.blockReason || `Cannot reverse ${docRefLabel}.`, 'error');
      return false;
    }

    const ok = await confirmAction({
      title: `Reverse ${plan.docRef || docRefLabel}?`,
      message: `Reverse ${plan.docRef || docRefLabel} from ${plan.fromStage} back to ${plan.toStage}? Record data will be kept (not deleted) and stock/linked totals will update automatically.`,
      confirmLabel: `Reverse to ${plan.toStage}`,
      cancelLabel: 'Keep Current Stage',
      tone: 'warning',
    });
    if (!ok) return false;

    const db = handles.db;
    const actor = user;
    const actorName = currentMember?.displayName || actor.displayName || actor.email || 'GVPL Staff';
    try {
      const sanitizedPrimary = sanitizePayloadForCollection(collectionName, plan.primaryPatch);
      const primarySizeErr = validatePayloadFieldSizes(collectionName, sanitizedPrimary);
      if (primarySizeErr) {
        notify(primarySizeErr, 'error');
        return false;
      }
      const reversedSalesDoc =
        collectionName === FIRESTORE_COLLECTIONS.SALES_DOCS && plan.toStage === 'PENDING'
          ? rawSalesDocsRef.current.find((sd) => sd.id === id) || null
          : null;
      const serialReversePlan =
        reversedSalesDoc && reversedSalesDoc.docType === 'SALES_ORDER'
          ? planExistingSoSerialDelta({
              soNo: reversedSalesDoc.docNo,
              lines: [],
              existingSerials: rawValveSerials,
              isCancellingOrReversing: true,
              statusTag: 'VOID',
              reason: `SO ${reversedSalesDoc.docNo} reversed to PENDING`,
              activePrcRemarks: rawPrcOrders
                .filter((p) => String(p.status || '').toUpperCase() !== 'CANCELLED')
                .map((p) => `${p.soNo || ''} ${p.prcNo || ''} ${p.remark || ''}`),
            })
          : null;
      if (serialReversePlan && serialReversePlan.blockedSerials.length > 0) {
        const preview = serialReversePlan.blockedSerials
          .slice(0, 3)
          .map((b) => `${b.serialNo} (${b.reason})`)
          .join(', ');
        notify(
          `Cannot reverse ${reversedSalesDoc?.docNo || docRefLabel}: serial(s) already linked downstream (${preview}).`,
          'error'
        );
        return false;
      }

      await updateDoc(doc(wsCol(db, collectionName), id), {
        ...sanitizedPrimary,
        updatedByName: actorName,
        updatedAt: serverTimestamp(),
      });

      for (const sec of plan.secondaryPatches) {
        const sanitizedSec = sanitizePayloadForCollection(sec.collectionName, sec.fields);
        const secSizeErr = validatePayloadFieldSizes(sec.collectionName, sanitizedSec);
        if (secSizeErr) {
          notify(secSizeErr, 'error');
          return false;
        }
        const extraMeta =
          sec.collectionName === FIRESTORE_COLLECTIONS.VALVE_SERIALS
            ? { updatedAt: serverTimestamp() }
            : { updatedByName: actorName, updatedAt: serverTimestamp() };
        await updateDoc(doc(wsCol(db, sec.collectionName), sec.docId), {
          ...sanitizedSec,
          ...extraMeta,
        });
      }

      let voidedSerialCount = 0;
      if (serialReversePlan && serialReversePlan.serialsToVoid.length > 0) {
        for (const vs of serialReversePlan.serialsToVoid) {
          await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.VALVE_SERIALS), vs.id), {
            remark: vs.nextRemark,
            updatedAt: serverTimestamp(),
          });
          voidedSerialCount += 1;
        }
      }

      const patchMap = new Map<string, Record<string, unknown>>();
      patchMap.set(`${collectionName}:${id}`, sanitizedPrimary);
      plan.secondaryPatches.forEach((sec) => {
        patchMap.set(`${sec.collectionName}:${sec.docId}`, sanitizePayloadForCollection(sec.collectionName, sec.fields));
      });
      const patchList = <T extends { id: string }>(col: string, rows: T[]): T[] =>
        rows.map((r) => {
          const p = patchMap.get(`${col}:${r.id}`);
          return p ? ({ ...r, ...p } as T) : r;
        });

      const nextPurchaseDocs = patchList(FIRESTORE_COLLECTIONS.PURCHASE_ORDERS, rawPurchaseDocsRef.current);
      const nextStoreTxns = patchList(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, rawStoreTxnsRef.current);
      const nextPrcOrders = patchList(FIRESTORE_COLLECTIONS.PRCS, rawPrcOrdersRef.current);
      const nextQcRecords = patchList(FIRESTORE_COLLECTIONS.QC_RECORDS, rawQcRecordsRef.current);
      const nextSalesDocs = patchList(FIRESTORE_COLLECTIONS.SALES_DOCS, rawSalesDocsRef.current);
      const nextDispatchRecords = patchList(FIRESTORE_COLLECTIONS.DISPATCHES, rawDispatchRecordsRef.current);

      for (const poNo of plan.recomputePoNos) {
        await applyGrnToPurchaseOrder(poNo, [], nextStoreTxns);
      }

      if (plan.recalculateCounters || plan.affectedItemNames.length > 0) {
        await syncItemOperationalCounters({
          purchaseDocs: nextPurchaseDocs,
          storeTxns: nextStoreTxns,
          prcOrders: nextPrcOrders,
          qcRecords: nextQcRecords,
          salesDocs: nextSalesDocs,
          dispatchRecords: nextDispatchRecords,
          reconcileStockItemNames: plan.affectedItemNames,
        });
      }

      const voidSuffix = voidedSerialCount > 0 ? ` • ${voidedSerialCount} valve serial(s) marked VOID` : '';
      await writeAudit(
        db,
        actor,
        moduleLabel,
        'REVERSE',
        plan.docRef || docRefLabel,
        `${plan.auditSummary || `Reversed ${plan.docRef || docRefLabel} from ${plan.fromStage} back to ${plan.toStage}`}${voidSuffix}`
      );
      setLastServerSyncAt(nowDisplayTime());
      notify(
        `${plan.docRef || docRefLabel} reversed from ${plan.fromStage} back to ${plan.toStage}${voidSuffix}.`,
        'success'
      );
      return true;
    } catch (err) {
      const msg = formatCloudError(err, `Failed to reverse ${docRefLabel}.`, {
        email: actor?.email,
        role: currentMember?.role,
        databaseId: firebaseConfig?.databaseId,
        collectionName,
      });
      notify(msg, 'error');
      return false;
    }
  };

  const deleteStoreTxnWithReversal = async (txn: StoreTxnRecord, moduleLabel = 'Store'): Promise<boolean> => {
    if (!handles || !user) return false;
    if ((txn.txnType === 'OPENING_STOCK' || txn.txnType === 'STOCK_ADJUSTMENT') && !isAdmin) {
      notify('Access Denied: Only GVPL Workspace Administrators can delete Opening Stock or Stock Adjustment records.', 'error');
      return false;
    }
    if (!canPerformModuleAction(currentMember, isAdmin, 'Store', 'D')) {
      notify('Access Denied: Store Delete permission is required to reverse & delete store transactions.', 'error');
      return false;
    }
    if (txn.txnType === 'STORE_LOCATION') {
      return deleteRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, txn.id, moduleLabel, txn.docNo);
    }
    const db = handles.db;
    const actor = user;
    return scheduleDeferredDelete(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, txn.id, txn.docNo, async () => {
      try {
        const docKey = txn.docNo.trim().toLowerCase();
        const iirDocKey = `iir/${docKey.replace(/^gi\//, '')}`;
        const affectedItems = new Set<string>(
          extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, txn as unknown as Record<string, unknown>)
        );

        const liveTxns = rawStoreTxnsRef.current;
        const liveQcs = rawQcRecordsRef.current;
        const siblingIirs =
          txn.txnType === 'GRN'
            ? liveTxns.filter(
                (s) =>
                  s.id !== txn.id &&
                  s.txnType === 'INSPECTION' &&
                  ((s.challanInvNo || '').trim().toLowerCase() === docKey || s.docNo.trim().toLowerCase() === iirDocKey)
              )
            : [];
        siblingIirs.forEach((s) =>
          extractItemNamesFromRecord(FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS, s as unknown as Record<string, unknown>).forEach(
            (n) => affectedItems.add(n)
          )
        );

        const linkedQcs =
          txn.txnType === 'GRN'
            ? liveQcs.filter(
                (q) =>
                  effectiveQcModule(q) === 'INWARD_QC' &&
                  ((q.refDocNo || '').trim().toLowerCase() === docKey || parseQualityDetails(q.detailsJson).grnId === txn.id)
              )
            : [];
        linkedQcs.forEach((q) => {
          if (q.productName.trim()) affectedItems.add(q.productName.trim());
        });

        const scrapRefKeys = new Set<string>([docKey, ...siblingIirs.map((s) => s.docNo.trim().toLowerCase())]);
        const linkedScraps = rawGateAndAuditRecords.filter(
          (g) => g.recordType === 'SCRAP_REGISTER' && scrapRefKeys.has((g.refDocNo || '').trim().toLowerCase())
        );

        const mainTxnRef = doc(wsCol(db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), txn.id);
        await deleteDoc(mainTxnRef);
        for (const s of siblingIirs) {
          await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), s.id));
        }
        for (const q of linkedQcs) {
          await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.QC_RECORDS), q.id));
        }
        for (const g of linkedScraps) {
          await deleteDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS), g.id));
        }

        const serverCheck = await verifyDeleteOnServer(db, mainTxnRef);

        const removedStoreIds = new Set<string>([txn.id, ...siblingIirs.map((s) => s.id)]);
        const removedQcIds = new Set<string>(linkedQcs.map((q) => q.id));
        let remainingStoreTxns = liveTxns.filter((t) => !removedStoreIds.has(t.id));
        const remainingQcRecords = liveQcs.filter((q) => !removedQcIds.has(q.id));

        if (txn.txnType === 'INSPECTION' && (txn.challanInvNo || '').trim()) {
          const grnKey = txn.challanInvNo.trim().toLowerCase();
          const parentGrn = remainingStoreTxns.find(
            (t) => t.txnType === 'GRN' && t.docNo.trim().toLowerCase() === grnKey
          );
          if (parentGrn) {
            await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), parentGrn.id), {
              status: 'PENDING',
              acceptedQty: 0,
              rejectedQty: 0,
              missedQty: 0,
              scrapQty: 0,
              updatedAt: serverTimestamp(),
            }).catch(() => {});
            remainingStoreTxns = remainingStoreTxns.map((t) =>
              t.id === parentGrn.id
                ? { ...t, status: 'PENDING', acceptedQty: 0, rejectedQty: 0, missedQty: 0, scrapQty: 0 }
                : t
            );
            extractItemNamesFromRecord(
              FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
              parentGrn as unknown as Record<string, unknown>
            ).forEach((n) => affectedItems.add(n));
          }
        }

        if (txn.txnType === 'GRN' && txn.poNo) {
          await applyGrnToPurchaseOrder(txn.poNo, [], remainingStoreTxns);
        }

        let nextPrcOrders = rawPrcOrdersRef.current;
        if (txn.txnType === 'RM_ISSUE' && txn.prcNo.trim()) {
          const prcKey = txn.prcNo.trim().toLowerCase();
          const targetPrc = rawPrcOrdersRef.current.find((p) => p.prcNo.trim().toLowerCase() === prcKey);
          if (targetPrc) {
            const baseMats = [...buildDefaultPrcMaterials(targetPrc, rawItemsRef.current, bomDefinitions)];
            const parsedLines = parseStoreLineItems(txn);
            const linesToReverse =
              parsedLines.length > 0 ? parsedLines : [{ itemName: txn.itemName, qty: Number(txn.qty) || 0 }];
            let changed = false;
            linesToReverse.forEach((ln) => {
              const itemKey = String(ln.itemName || '').trim().toLowerCase();
              const mIdx = baseMats.findIndex((m) => m.itemName.trim().toLowerCase() === itemKey);
              if (mIdx >= 0) {
                const decremented = Math.max(
                  0,
                  roundStoreQty((Number(baseMats[mIdx].issuedQty) || 0) - (Number(ln.qty) || 0))
                );
                baseMats[mIdx] = { ...baseMats[mIdx], issuedQty: decremented };
                changed = true;
              }
            });
            if (changed) {
              const nextReqJson = serializePrcRequiredMaterials(baseMats);
              const sizeErr = validatePayloadFieldSizes(FIRESTORE_COLLECTIONS.PRCS, {
                requiredMaterialsJson: nextReqJson,
              });
              if (sizeErr) {
                notify(sizeErr, 'error');
                throw new Error(sizeErr);
              }
              const nextIssuedTotal = roundStoreQty(baseMats.reduce((s, m) => s + (Number(m.issuedQty) || 0), 0));
              await updateDoc(doc(wsCol(db, FIRESTORE_COLLECTIONS.PRCS), targetPrc.id), {
                requiredMaterialsJson: nextReqJson,
                issuedQty: nextIssuedTotal,
                updatedAt: serverTimestamp(),
              });
              nextPrcOrders = rawPrcOrdersRef.current.map((p) =>
                p.id === targetPrc.id
                  ? { ...p, requiredMaterialsJson: nextReqJson, issuedQty: nextIssuedTotal }
                  : p
              );
            }
          }
        }

        await syncItemOperationalCounters({
          storeTxns: remainingStoreTxns,
          qcRecords: remainingQcRecords,
          prcOrders: nextPrcOrders,
          reconcileStockItemNames: Array.from(affectedItems),
        });

        await writeAudit(
          db,
          actor,
          moduleLabel,
          'DELETE',
          txn.docNo,
          `Deleted ${txn.txnType} ${txn.docNo} (removed ${siblingIirs.length} IIR, ${linkedQcs.length} Inward QC; status: ${serverCheck}) & recalculated ledger stock`
        );
        if (serverCheck === 'VERIFIED_DELETED') {
          setLastServerSyncAt(nowDisplayTime());
          notify(`${txn.docNo} deleted, verified on server & stock ledger recalculated.`, 'success');
        } else {
          const msg = formatDeleteVerificationMessage(txn.docNo, serverCheck);
          notify(msg.text, msg.tone);
        }
      } catch (err) {
        const msg = formatCloudError(err, `Failed to reverse & delete ${txn.docNo}.`, {
          email: actor?.email,
          role: currentMember?.role,
          databaseId: firebaseConfig?.databaseId,
          collectionName: FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        });
        notify(msg, 'error');
      }
    });
  };

  const autoFixUndoStorageKey = (uid: string) => `gvpl_autofix_undo_v1:${uid}`;

  useEffect(() => {
    const uid = user?.uid?.trim() || '';
    if (!uid) {
      setLastAutoFixUndo(null);
      return;
    }
    try {
      const raw = window.localStorage.getItem(autoFixUndoStorageKey(uid));
      if (!raw) {
        setLastAutoFixUndo(null);
        return;
      }
      const parsed = JSON.parse(raw) as AutoFixUndoEntry | null;
      if (parsed && Array.isArray(parsed.patches) && parsed.patches.length > 0) {
        setLastAutoFixUndo(parsed);
      } else {
        setLastAutoFixUndo(null);
      }
    } catch {
      setLastAutoFixUndo(null);
    }
  }, [user?.uid]);

  const persistAutoFixUndo = useCallback(
    (entry: AutoFixUndoEntry | null) => {
      setLastAutoFixUndo(entry);
      const uid = user?.uid?.trim() || '';
      if (!uid) return;
      try {
        if (!entry || entry.patches.length === 0) {
          window.localStorage.removeItem(autoFixUndoStorageKey(uid));
        } else {
          window.localStorage.setItem(autoFixUndoStorageKey(uid), JSON.stringify(entry));
        }
      } catch {
        // Ignore quota / private-mode storage errors cleanly
      }
    },
    [user?.uid]
  );

  const legacyDiagnosticIssues = useMemo(
    () => buildLegacyDiagnosticIssues(Array.from(legacyPatchQueueRef.current.values())),
    [legacyPatchVersion]
  );

  const dismissLastSelfHealSummary = useCallback(() => {
    setLastSelfHealSummary(null);
  }, []);

  const applyAutoFixBatch = async (issues: DiagnosticIssue[]): Promise<number> => {
    if (!handles || !user || !canWrite) return 0;
    const selected = issues.filter((i) => i.autoFixable && i.patches.length > 0);
    const fixable = selected.filter((i) => canApplyDiagnosticIssue(i, isAdmin, canWrite, canWriteModule, canModifyModule));
    if (fixable.length === 0) {
      if (selected.length > 0) {
        notify('Permission denied: You lack modify access for the module(s) in the selected fix(es).', 'error');
      }
      return 0;
    }
    const taggedPatches = fixable.flatMap((i) =>
      i.patches.map((p) => ({
        issueId: i.id,
        patch: {
          ...p,
          fields: sanitizePatchFields(p.fields),
          previousFields: sanitizePatchFields(p.previousFields),
        },
      }))
    );
    try {
      const appliedEntries: typeof taggedPatches = [];
      let failedCount = 0;
      const CHUNK_SIZE = 350;
      for (let i = 0; i < taggedPatches.length; i += CHUNK_SIZE) {
        const batch = writeBatch(handles.db);
        const chunk = taggedPatches.slice(i, i + CHUNK_SIZE);
        for (const entry of chunk) {
          const ref = doc(wsCol(handles.db, entry.patch.collectionName), entry.patch.docId);
          batch.update(ref, { ...entry.patch.fields, updatedAt: serverTimestamp() });
        }
        try {
          await batch.commit();
          appliedEntries.push(...chunk);
        } catch {
          for (const entry of chunk) {
            try {
              const ref = doc(wsCol(handles.db, entry.patch.collectionName), entry.patch.docId);
              await updateDoc(ref, { ...entry.patch.fields, updatedAt: serverTimestamp() });
              appliedEntries.push(entry);
            } catch {
              failedCount += 1;
            }
          }
        }
      }
      const failedIssueIds = new Set(
        taggedPatches.filter((e) => !appliedEntries.includes(e)).map((e) => e.issueId)
      );
      const appliedIssues = fixable.filter((i) => !failedIssueIds.has(i.id));
      const appliedPatches = appliedEntries.map((e) => e.patch);

      let removedLegacy = false;
      for (const patch of appliedPatches) {
        if (legacyPatchQueueRef.current.delete(`${patch.collectionName}:${patch.docId}`)) {
          removedLegacy = true;
        }
      }
      if (removedLegacy) {
        setLegacyPatchVersion((v) => v + 1);
      }
      if (appliedPatches.length === 0) {
        notify('Auto-Fix could not update any selected record (locked, missing, or blocked by rules).', 'error');
        return 0;
      }
      const undoablePatches = appliedPatches.filter((p) => Object.keys(p.previousFields).length > 0);
      if (undoablePatches.length > 0) {
        persistAutoFixUndo({
          appliedAt: nowDisplayTime(),
          issueCount: appliedIssues.length,
          summary: appliedIssues.map((i) => i.title).slice(0, 3).join('; '),
          patches: undoablePatches,
        });
      }
      await writeAudit(
        handles.db,
        user,
        'AI Auto-Fix',
        'UPDATE',
        `${appliedIssues.length} fixes`,
        `Applied ${appliedPatches.length} repairs (${failedCount} skipped): ${appliedIssues.map((i) => i.title).slice(0, 3).join(', ')}`
      );
      notify(
        failedCount > 0
          ? `Applied ${appliedIssues.length} Auto-Fix repair(s) (${failedCount} patch(es) skipped).`
          : `Applied ${appliedIssues.length} Auto-Fix repair(s) atomically to GVPL Cloud.`,
        failedCount > 0 ? 'info' : 'success'
      );
      return appliedIssues.length;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to apply Auto-Fix repairs.');
      notify(msg, 'error');
      return 0;
    }
  };

  const runAiSelfHeal = async (
    trigger: SelfHealTrigger = 'MANUAL',
    options: { silent?: boolean; retryFailedListeners?: boolean } = {}
  ): Promise<{ fixedIssues: number; repairedLegacyDocs: number; retriedCollections: number; summary: string }> => {
    const silent = options.silent ?? trigger === 'AUTO_SWEEP';
    const retryFailedListeners = options.retryFailedListeners ?? true;
    if (!handles || !user || selfHealInFlightRef.current) {
      return { fixedIssues: 0, repairedLegacyDocs: 0, retriedCollections: 0, summary: 'Self-heal skipped or already running.' };
    }
    selfHealInFlightRef.current = true;
    setIsSelfHealing(true);
    let fixedIssues = 0;
    let repairedLegacyDocs = 0;
    let retriedCollections = 0;
    let hasUndoableChanges = false;
    let failedPatches = 0;

    try {
      const erroredCols = Object.keys(syncErrors);
      if (retryFailedListeners && erroredCols.length > 0 && !isDeviceOffline) {
        for (const col of erroredCols) {
          if (listenerReattachRef.current[col]) {
            listenerReattachRef.current[col]();
            retriedCollections += 1;
          }
        }
        if (retriedCollections > 0) {
          await resyncAll(false);
        }
      }

      const healthIssues = scanErpHealth({
        items: rawItemsRef.current,
        parties,
        configMasters,
        purchaseDocs: rawPurchaseDocsRef.current,
        storeTxns: rawStoreTxnsRef.current,
        prcOrders: rawPrcOrdersRef.current,
        outsourceChallans: rawOutsourceChallans,
        qcRecords: rawQcRecordsRef.current,
        salesDocs: rawSalesDocsRef.current,
        dispatchRecords: rawDispatchRecordsRef.current,
      });
      const legacyIssues = buildLegacyDiagnosticIssues(Array.from(legacyPatchQueueRef.current.values()), 50);
      const safeToApply = selectSafeAutoHealIssues(
        [...healthIssues, ...legacyIssues],
        isAdmin,
        canWrite,
        canWriteModule,
        canModifyModule
      );

      if (safeToApply.length > 0 && canWrite && !isDeviceOffline) {
        const taggedPatches = safeToApply.flatMap((issue) =>
          issue.patches.map((p) => ({
            issueId: issue.id,
            patch: {
              ...p,
              fields: sanitizePatchFields(p.fields),
              previousFields: sanitizePatchFields(p.previousFields),
            },
          }))
        );
        const appliedEntries: typeof taggedPatches = [];
        const CHUNK_SIZE = 350;
        for (let i = 0; i < taggedPatches.length; i += CHUNK_SIZE) {
          const batch = writeBatch(handles.db);
          const chunk = taggedPatches.slice(i, i + CHUNK_SIZE);
          for (const entry of chunk) {
            const ref = doc(wsCol(handles.db, entry.patch.collectionName), entry.patch.docId);
            batch.update(ref, { ...entry.patch.fields, updatedAt: serverTimestamp() });
          }
          try {
            await batch.commit();
            appliedEntries.push(...chunk);
          } catch {
            for (const entry of chunk) {
              try {
                const ref = doc(wsCol(handles.db, entry.patch.collectionName), entry.patch.docId);
                await updateDoc(ref, { ...entry.patch.fields, updatedAt: serverTimestamp() });
                appliedEntries.push(entry);
              } catch {
                failedPatches += 1;
              }
            }
          }
        }
        const failedIssueIds = new Set(
          taggedPatches.filter((e) => !appliedEntries.includes(e)).map((e) => e.issueId)
        );
        const appliedIssues = safeToApply.filter((i) => !failedIssueIds.has(i.id));
        const appliedPatches = appliedEntries.map((e) => e.patch);

        let legacyCleared = false;
        for (const issue of appliedIssues) {
          if (issue.source === 'LEGACY_SCHEMA') repairedLegacyDocs += 1;
        }
        for (const patch of appliedPatches) {
          if (legacyPatchQueueRef.current.delete(`${patch.collectionName}:${patch.docId}`)) {
            legacyCleared = true;
          }
        }
        if (legacyCleared) {
          setLegacyPatchVersion((v) => v + 1);
        }
        fixedIssues = appliedIssues.length;
        if (appliedPatches.length > 0) {
          const undoSummary = appliedIssues.map((i) => i.title).slice(0, 3).join('; ');
          const undoablePatches = appliedPatches.filter((p) => Object.keys(p.previousFields).length > 0);
          hasUndoableChanges = undoablePatches.length > 0;
          if (hasUndoableChanges) {
            persistAutoFixUndo({
              appliedAt: nowDisplayTime(),
              issueCount: fixedIssues,
              summary: undoSummary,
              patches: undoablePatches,
            });
          }
          await writeAudit(
            handles.db,
            user,
            'AI Auto-Fix (Self-Heal)',
            'UPDATE',
            `${fixedIssues} self-healed`,
            `[${trigger}] Fixed ${fixedIssues} issue(s) (${repairedLegacyDocs} legacy doc(s), ${retriedCollections} listener retries, ${failedPatches} skipped): ${undoSummary}`
          );
        }
      }

      const parts: string[] = [];
      if (fixedIssues > 0) parts.push(`${fixedIssues} safe fix(es) applied`);
      if (repairedLegacyDocs > 0) parts.push(`${repairedLegacyDocs} legacy doc(s) normalized`);
      if (retriedCollections > 0) parts.push(`${retriedCollections} failed stream(s) retried`);
      if (failedPatches > 0) parts.push(`${failedPatches} skipped`);
      const summary = parts.length > 0 ? parts.join(' • ') : 'Workspace healthy — no safe auto-repairs needed.';

      setSelfHealActivity((prev) =>
        appendSelfHealLog(
          prev,
          createSelfHealActivityEntry({
            timestamp: nowDisplayTime(),
            trigger,
            fixedIssues,
            repairedLegacyDocs,
            retriedCollections,
            summary,
            canUndo: hasUndoableChanges,
            status: failedPatches > 0 ? 'PARTIAL' : fixedIssues > 0 || retriedCollections > 0 ? 'APPLIED' : 'NO_ISSUES',
          })
        )
      );

      if (fixedIssues > 0) {
        setLastSelfHealSummary(summary);
        if (!silent) {
          notify(hasUndoableChanges ? `AI Self-Heal: ${summary} (Undo available).` : `AI Self-Heal: ${summary}.`, 'success');
        }
      } else if (!silent) {
        notify(summary, retriedCollections > 0 || failedPatches > 0 ? 'info' : 'success');
      }
      return { fixedIssues, repairedLegacyDocs, retriedCollections, summary };
    } catch (err) {
      const msg = formatCloudError(err, 'AI Self-Heal encountered an error.');
      setSelfHealActivity((prev) =>
        appendSelfHealLog(
          prev,
          createSelfHealActivityEntry({
            timestamp: nowDisplayTime(),
            trigger,
            fixedIssues,
            repairedLegacyDocs,
            retriedCollections,
            summary: msg,
            canUndo: hasUndoableChanges,
            status: 'PARTIAL',
          })
        )
      );
      if (!silent) notify(msg, 'error');
      return { fixedIssues, repairedLegacyDocs, retriedCollections, summary: msg };
    } finally {
      setIsSelfHealing(false);
      selfHealInFlightRef.current = false;
    }
  };

  useEffect(() => {
    if (accessStatus !== 'ACTIVE' || !handles || !user || !lastServerSyncAt) return;
    const timer = window.setTimeout(() => {
      const nowMs = Date.now();
      const healthIssues = scanErpHealth({
        items: rawItemsRef.current,
        parties,
        configMasters,
        purchaseDocs: rawPurchaseDocsRef.current,
        storeTxns: rawStoreTxnsRef.current,
        prcOrders: rawPrcOrdersRef.current,
        outsourceChallans: rawOutsourceChallans,
        qcRecords: rawQcRecordsRef.current,
        salesDocs: rawSalesDocsRef.current,
        dispatchRecords: rawDispatchRecordsRef.current,
      });
      const legacyIssues = buildLegacyDiagnosticIssues(Array.from(legacyPatchQueueRef.current.values()), 50);
      const safeToApply = selectSafeAutoHealIssues(
        [...healthIssues, ...legacyIssues],
        isAdmin,
        canWrite,
        canWriteModule,
        canModifyModule
      );
      if (
        canRunAutonomousHealSweep({
          nowMs,
          lastSweepAtMs: lastAutoHealSweepAtRef.current,
          cooldownMs: 120_000,
          inFlight: selfHealInFlightRef.current,
          isDeviceOffline,
          canWrite,
          safeIssueCount: safeToApply.length,
          erroredCollectionsCount: Object.keys(syncErrors).length,
        })
      ) {
        lastAutoHealSweepAtRef.current = nowMs;
        void runAiSelfHeal('AUTO_SWEEP', { silent: true, retryFailedListeners: true });
      }
    }, 6000);
    return () => window.clearTimeout(timer);
  }, [
    accessStatus,
    handles,
    user,
    lastServerSyncAt,
    legacyPatchVersion,
    syncErrors,
    isDeviceOffline,
    canWrite,
    isAdmin,
  ]);

  const undoLastAutoFix = async (): Promise<number> => {
    if (!handles || !user || !canWrite || !lastAutoFixUndo) return 0;
    const rollbackPatches = lastAutoFixUndo.patches.filter(
      (p) => Object.keys(sanitizePatchFields(p.previousFields)).length > 0
    );
    if (rollbackPatches.length === 0) {
      persistAutoFixUndo(null);
      setLastSelfHealSummary(null);
      notify('No field-level rollback data exists for this repair.', 'info');
      return 0;
    }
    const canUndoAll =
      isAdmin ||
      rollbackPatches.every((p) => {
        const col = (p.collectionName || '').trim().toLowerCase();
        if (col === 'process_logs') return false;
        const mod = diagnosticCollectionToModuleKey(col);
        return mod !== null && canModifyModule(mod);
      });
    if (!canUndoAll) {
      notify('Permission denied: Admin or module modify access required to undo this Auto-Fix.', 'error');
      return 0;
    }
    try {
      let revertedCount = 0;
      const CHUNK_SIZE = 350;
      for (let i = 0; i < rollbackPatches.length; i += CHUNK_SIZE) {
        const batch = writeBatch(handles.db);
        const chunk = rollbackPatches.slice(i, i + CHUNK_SIZE);
        for (const patch of chunk) {
          const prevFields = sanitizePatchFields(patch.previousFields);
          if (Object.keys(prevFields).length === 0) continue;
          const ref = doc(wsCol(handles.db, patch.collectionName), patch.docId);
          batch.update(ref, { ...prevFields, updatedAt: serverTimestamp() });
        }
        try {
          await batch.commit();
          revertedCount += chunk.length;
        } catch {
          for (const patch of chunk) {
            const prevFields = sanitizePatchFields(patch.previousFields);
            if (Object.keys(prevFields).length === 0) continue;
            try {
              const ref = doc(wsCol(handles.db, patch.collectionName), patch.docId);
              await updateDoc(ref, { ...prevFields, updatedAt: serverTimestamp() });
              revertedCount += 1;
            } catch {
              // ignore deleted/locked doc during rollback
            }
          }
        }
      }
      await writeAudit(handles.db, user, 'AI Auto-Fix', 'UPDATE', 'UNDO', `Rolled back ${revertedCount} Auto-Fix field(s)`);
      persistAutoFixUndo(null);
      setLastSelfHealSummary(null);
      notify(`Reverted ${revertedCount} Auto-Fix change(s).`, 'info');
      return revertedCount;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to undo Auto-Fix.');
      notify(msg, 'error');
      return 0;
    }
  };

  const approveOrUpdateMember = async (
    member: WorkspaceMember,
    role: WorkspaceMember['role'],
    active: boolean,
    permissions?: Record<string, string>,
    options?: { skipEmployeeSync?: boolean }
  ) => {
    if (!handles || !user) return;
    if (!isAdmin) {
      notify('Access Denied: Only GVPL Workspace Administrators can modify cloud member roles.', 'error');
      return;
    }
    if (isProtectedOwnerMember(member) && !isBootstrappedAdminUser(user)) {
      notify('Primary Workspace Owner is protected and cannot be modified.', 'error');
      return;
    }
    if (member.uid === user.uid && (!active || role !== 'admin') && currentMember?.role === 'admin') {
      notify('Safety Lock: You cannot remove your own Admin role or suspend your own active session.', 'error');
      return;
    }
    try {
      const ownerUid = workspace?.ownerUid || '';
      const updatedUids = active
        ? Array.from(new Set([...activeMemberUids, member.uid, ...(ownerUid ? [ownerUid] : [])])).slice(0, 95)
        : activeMemberUids.filter((u) => u !== member.uid || u === user.uid || u === ownerUid);
      const resolvedPerms =
        role === 'admin' && active
          ? buildRolePermissionPreset('admin')
          : member.role === 'admin' && role !== 'admin'
            ? (permissions ?? buildRolePermissionPreset(role === 'pending' ? 'clear' : role))
            : permissions ?? (Object.keys(member.permissions || {}).length ? member.permissions : role !== 'pending' ? buildRolePermissionPreset(role) : {});

      const ref = doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID, FIRESTORE_COLLECTIONS.MEMBERS, member.id);
      await updateDoc(ref, {
        role,
        active,
        permissions: resolvedPerms,
        memberUids: updatedUids,
        updatedAt: serverTimestamp(),
      });
      try {
        await updateDoc(wsDoc(handles.db), { memberUids: updatedUids, updatedAt: serverTimestamp() });
      } catch {
        // ignore secondary workspace memberUids sync error
      }
      if (!options?.skipEmployeeSync) {
        const linkedEmp = employees.find(
          (e) =>
            (e.linkedUid && (e.linkedUid === member.uid || e.linkedUid === member.id)) ||
            (e.email && e.email.toLowerCase() === member.email.toLowerCase())
        );
        if (linkedEmp) {
          try {
            await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.EMPLOYEES), linkedEmp.id), {
              role,
              active,
              permissions: resolvedPerms,
              linkedUid: member.uid,
              updatedAt: serverTimestamp(),
            });
          } catch {
            // ignore if employee doc update fails
          }
        }
      }
      await writeAudit(
        handles.db,
        user,
        'User Master',
        'APPROVE',
        member.email,
        role === 'admin' && active
          ? `Granted FULL ADMIN access to ${member.displayName} (${member.email})`
          : `Set ${member.displayName} (${member.email}) -> ${role.toUpperCase()} (${active ? 'ACTIVE' : 'INACTIVE'})`
      );
      notify(
        role === 'admin' && active
          ? `Granted FULL ADMIN access to ${member.displayName}.`
          : `Updated access for ${member.displayName}.`,
        'success'
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to update user permissions.';
      notify(msg, 'error');
    }
  };

  const saveUserPermissions = async (
    target: { employee?: EmployeeRecord | null; member?: WorkspaceMember | null },
    permissions: Record<string, string>
  ) => {
    if (!handles || !user) {
      const msg = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    if (!isAdmin) {
      const msg = 'Only GVPL Workspace Administrators can modify user permissions.';
      notify(msg, 'error');
      throw new Error(msg);
    }
    try {
      const normalized = summarizeModulePermissions(permissions);
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const emp = target.employee || null;
      let linkedMember = target.member || null;

      if (!linkedMember && emp) {
        if (emp.linkedUid) {
          linkedMember = members.find((m) => m.uid === emp.linkedUid || m.id === emp.linkedUid) || null;
        }
        if (!linkedMember && emp.email && emp.email.trim()) {
          const emailLower = emp.email.trim().toLowerCase();
          linkedMember = members.find((m) => m.email?.toLowerCase() === emailLower) || null;
        }
      }

      if (emp) {
        const empRef = doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.EMPLOYEES), emp.id);
        await updateDoc(empRef, {
          permissions: normalized,
          ...(linkedMember && emp.linkedUid !== linkedMember.uid ? { linkedUid: linkedMember.uid } : {}),
          memberUids: membersList,
          updatedAt: serverTimestamp(),
        });
      }

      if (linkedMember) {
        const memRef = doc(
          handles.db,
          'workspaces',
          ERP_CONSTANTS.WORKSPACE_ID,
          FIRESTORE_COLLECTIONS.MEMBERS,
          linkedMember.id
        );
        await updateDoc(memRef, {
          permissions: normalized,
          updatedAt: serverTimestamp(),
        });
      }

      const label = emp?.name || linkedMember?.displayName || linkedMember?.email || 'User';
      const syncNote = emp && linkedMember ? ' & synced to Google Sign-In account' : '';
      await writeAudit(
        handles.db,
        user,
        'User Permission',
        'APPROVE',
        emp?.empCode || linkedMember?.email || label,
        `Saved granular permissions for ${label}${syncNote}`
      );
      notify(`Saved permissions for ${label}${syncNote}.`, 'success');
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to save user permissions.');
      notify(msg, 'error');
      throw new Error(msg);
    }
  };

  const sendTeamMessage = async (
    channel: TeamMessageRecord['channel'],
    text: string,
    recipientUid = 'ALL',
    recipientName = 'All Staff',
    priority: 'NORMAL' | 'URGENT' = 'NORMAL'
  ): Promise<{ ok: boolean; error?: string }> => {
    if (!handles || !user) {
      const error = 'Not connected to GVPL Cloud. Please sign in and retry.';
      notify(error, 'error');
      return { ok: false, error };
    }
    if (!sharedWebRateLimiter.tryAcquire('team_chat_send', { minIntervalMs: 350, maxPerWindow: 25, windowMs: 60_000 })) {
      const error = 'Sending too fast. Wait a moment before sending another message.';
      notify(error, 'error');
      return { ok: false, error };
    }
    const normalized = normalizeOutgoingMessage({
      channel,
      recipientUid,
      recipientName,
      messageText: text,
      priority,
      senderUid: user.uid,
    });
    if (!normalized.ok) {
      notify(normalized.error, 'error');
      return { ok: false, error: normalized.error };
    }
    try {
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const safeSenderName = (currentMember?.displayName || user.displayName || user.email || 'GVPL User').trim().slice(0, 120);
      const safeSenderEmail = (user.email || currentMember?.email || 'user@gvpl.in').trim().slice(0, 180);
      const ref = doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.TEAM_MESSAGES), slugId('msg'));
      await setDoc(ref, {
        senderUid: user.uid,
        senderName: safeSenderName,
        senderEmail: safeSenderEmail,
        senderRole: (currentMember?.role || (isAdmin ? 'admin' : 'staff')).slice(0, 32),
        recipientUid: normalized.value.recipientUid,
        recipientName: normalized.value.recipientName,
        channel: normalized.value.channel,
        messageText: normalized.value.messageText,
        sentTimeText: formatChatTimestamp(),
        priority: normalized.value.priority,
        memberUids: membersList,
        createdBy: user.uid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      return { ok: true };
    } catch (err) {
      const error = formatCloudError(err, 'Failed to send message.');
      notify(`Chat send error: ${error}`, 'error');
      return { ok: false, error };
    }
  };

  const deleteTeamMessage = async (id: string) => {
    if (!handles || !user || !id) return;
    const db = handles.db;
    await scheduleDeferredDelete(FIRESTORE_COLLECTIONS.TEAM_MESSAGES, id, 'Team message', async () => {
      try {
        const msgRef = doc(wsCol(db, FIRESTORE_COLLECTIONS.TEAM_MESSAGES), id);
        await deleteDoc(msgRef);
        const serverCheck = await verifyDeleteOnServer(db, msgRef);
        const msg = formatDeleteVerificationMessage('Message', serverCheck);
        notify(msg.text, msg.tone);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Failed to delete message.';
        notify(msg, 'error');
      }
    });
  };

  const seedConfigDefaults = async (): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Access Denied: Only Workspace Administrators can load GVPL Configuration defaults.', 'error');
      return 0;
    }
    try {
      const defaults = authenticConfigDefaults();
      const existingIds = new Set(configMasters.map((c) => c.id));
      const existingKeys = new Set(
        configMasters.map((c) => `${(c.masterType || '').toUpperCase()}|${(c.code || '').trim().toUpperCase()}|${(c.name || '').trim().toUpperCase()}`)
      );
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const toWrite = defaults.filter((item) => {
        const docId = deterministicConfigDocId(item.masterType, item.code, item.name);
        const k = `${(item.masterType || '').toUpperCase()}|${(item.code || '').trim().toUpperCase()}|${(item.name || '').trim().toUpperCase()}`;
        return !existingIds.has(docId) && !existingKeys.has(k);
      });

      const CHUNK = 350;
      for (let i = 0; i < toWrite.length; i += CHUNK) {
        const slice = toWrite.slice(i, i + CHUNK);
        const batch = writeBatch(handles.db);
        for (const item of slice) {
          const docId = deterministicConfigDocId(item.masterType, item.code, item.name);
          batch.set(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS), docId), {
            ...item,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
        await batch.commit();
      }

      if (toWrite.length > 0) {
        await writeAudit(handles.db, user, 'Configuration', 'SETTINGS', 'GVPL Defaults', `Added ${toWrite.length} missing GVPL Configuration defaults`);
        notify(`Loaded ${toWrite.length} GVPL Configuration records to cloud.`, 'success');
      } else {
        notify('All GVPL Configuration defaults are already present.', 'info');
      }
      return toWrite.length;
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to load configuration defaults.';
      notify(msg, 'error');
      return 0;
    }
  };

  const saveCurrencyRatesBatch = async (
    updates: Array<{
      docId: string;
      code: string;
      name: string;
      symbol: string;
      rate: number;
    }>
  ): Promise<number> => {
    if (!handles || !user) {
      notify('Not connected to GVPL Cloud.', 'error');
      return 0;
    }
    const allowed = isAdmin || canWriteModule('Configuration') || canModifyModule('Configuration');
    if (!allowed) {
      notify('Access Denied: Write/Modify permission in Configuration is required to update Currency rates.', 'error');
      return 0;
    }
    if (updates.length === 0) {
      notify('No currency rate changes to save.', 'info');
      return 0;
    }
    const errMsg = validateCurrencyBatch(updates);
    if (errMsg) {
      notify(errMsg, 'error');
      return 0;
    }
    try {
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const existingIds = new Set(configMasters.filter((c) => c.masterType === 'CURRENCY').map((c) => c.id));
      const CHUNK = 350;
      for (let i = 0; i < updates.length; i += CHUNK) {
        const slice = updates.slice(i, i + CHUNK);
        const batch = writeBatch(handles.db);
        for (const u of slice) {
          const safeCode = u.code.trim().toUpperCase();
          const safeDocId = u.docId || `cfg_cur_${safeCode.toLowerCase()}`;
          const ref = doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS), safeDocId);
          if (existingIds.has(safeDocId)) {
            batch.update(ref, {
              name: u.name.trim(),
              code: safeCode,
              symbol: u.symbol.trim(),
              subtitle: u.symbol.trim(),
              numericA: u.rate,
              status: 'ACTIVE',
              memberUids: membersList,
              updatedAt: serverTimestamp(),
            });
          } else {
            batch.set(ref, {
              masterType: 'CURRENCY',
              code: safeCode,
              name: u.name.trim(),
              symbol: u.symbol.trim(),
              subtitle: u.symbol.trim(),
              category: '',
              status: 'ACTIVE',
              numericA: u.rate,
              numericB: 0,
              numericC: 0,
              flagA: false,
              flagB: false,
              colorCode: '',
              refCode: '',
              details: '',
              entryType: '',
              calcType: '',
              calcOn: '',
              amountEffect: '',
              position: '',
              ledgerName: '',
              parentGroup: '',
              nature: '',
              effectIn: '',
              taxNames: '',
              expenseNames: '',
              memberUids: membersList,
              createdBy: user.uid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            });
          }
        }
        await batch.commit();
      }
      await writeAudit(
        handles.db,
        user,
        'Configuration',
        'UPDATE',
        'Currency Master',
        `Batch updated ${updates.length} INR exchange rate(s)`
      );
      notify(`Saved ${updates.length} currency exchange rate${updates.length === 1 ? '' : 's'} to GVPL Cloud.`, 'success');
      return updates.length;
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to save currency rates.';
      notify(msg, 'error');
      return 0;
    }
  };

  const seedProductionDefaults = async (): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Only GVPL Workspace Administrators can load GVPL Production Defaults.', 'error');
      return 0;
    }
    try {
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      let added = 0;

      // 1. 18 GVPL Processes in config_masters
      const existingConfigKeys = new Set(configMasters.map((c) => `${c.masterType}::${c.name.trim().toLowerCase()}`));
      for (const proc of GVPL_DEFAULT_PROCESSES) {
        const key = `PROCESS_STAGE::${proc.name.trim().toLowerCase()}`;
        if (!existingConfigKeys.has(key)) {
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS), proc.id), {
            masterType: 'PROCESS_STAGE',
            code: proc.code,
            name: proc.name,
            subtitle: proc.remark,
            category: proc.category,
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: proc.lineInspection,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: proc.remark,
            entryType: '',
            calcType: '',
            calcOn: '',
            amountEffect: '',
            position: '',
            ledgerName: '',
            parentGroup: '',
            nature: '',
            effectIn: '',
            taxNames: '',
            expenseNames: '',
            symbol: '',
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          added++;
        }
      }

      // 2. 28 GVPL Reason Master entries across 4 reason categories
      for (const rsn of GVPL_DEFAULT_REASONS) {
        const key = `${rsn.masterType}::${rsn.name.trim().toLowerCase()}`;
        if (!existingConfigKeys.has(key)) {
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS), rsn.id), {
            masterType: rsn.masterType,
            code: rsn.code,
            name: rsn.name,
            subtitle: '',
            category: rsn.masterType,
            status: 'ACTIVE',
            numericA: 0,
            numericB: 0,
            numericC: 0,
            flagA: false,
            flagB: false,
            colorCode: '',
            refCode: '',
            details: '',
            entryType: '',
            calcType: '',
            calcOn: '',
            amountEffect: '',
            position: '',
            ledgerName: '',
            parentGroup: '',
            nature: '',
            effectIn: '',
            taxNames: '',
            expenseNames: '',
            symbol: '',
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          added++;
        }
      }

      // 3. Authentic Sample PRCs
      const existingPrcNos = new Set(rawPrcOrders.map((p) => p.prcNo.trim().toUpperCase()));
      for (const prc of authenticGvplSamplePrcs()) {
        if (!existingPrcNos.has(prc.prcNo.trim().toUpperCase())) {
          const { id: prcDocId, ...rest } = prc;
          const cleanPrc = sanitizePayloadForCollection(FIRESTORE_COLLECTIONS.PRCS, rest as Record<string, unknown>);
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.PRCS), prcDocId), {
            ...cleanPrc,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          added++;
        }
      }

      // 4. Authentic Sample Outsource Challans
      const existingVcNos = new Set(rawOutsourceChallans.map((c) => c.challanNo.trim().toUpperCase()));
      for (const vc of authenticGvplSampleChallans()) {
        if (!existingVcNos.has(vc.challanNo.trim().toUpperCase())) {
          const { id: vcDocId, ...rest } = vc;
          const cleanVc = sanitizePayloadForCollection(FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS, rest as Record<string, unknown>);
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS), vcDocId), {
            ...cleanVc,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          added++;
        }
      }

      if (added > 0) {
        await writeAudit(
          handles.db,
          user,
          'Production',
          'CREATE',
          'GVPL Production Defaults',
          `Loaded ${added} GVPL Processes, Reasons, Sample PRCs & Jobwork Challans`
        );
        notify(`Loaded ${added} GVPL Production defaults (18 Processes, Reasons, PRCs & Challans).`, 'success');
      } else {
        notify('All GVPL Production defaults are already loaded.', 'info');
      }
      return added;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to load Production defaults.');
      notify(msg, 'error');
      return 0;
    }
  };

  const seedAccountDefaults = async (): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Admin access required to load default GVPL accounts.', 'error');
      return 0;
    }
    try {
      const defaults = authenticGvplParties();
      const existingIds = new Set(parties.map((p) => p.id));
      const existingKeys = new Set(
        parties.map((p) => `${p.partyType.toUpperCase()}::${p.companyName.trim().toLowerCase()}`)
      );
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const perTypeIndex: Record<string, number> = {};
      const pendingWrites: Array<{ docId: string; data: (typeof defaults)[number] }> = [];
      for (const p of defaults) {
        perTypeIndex[p.partyType] = (perTypeIndex[p.partyType] || 0) + 1;
        const docId = deterministicPartyDocId(p.partyType, perTypeIndex[p.partyType]);
        const k = `${p.partyType.toUpperCase()}::${p.companyName.trim().toLowerCase()}`;
        if (!existingIds.has(docId) && !existingKeys.has(k)) {
          pendingWrites.push({ docId, data: p });
        }
      }
      if (pendingWrites.length > 0) {
        for (let i = 0; i < pendingWrites.length; i += 350) {
          const chunk = pendingWrites.slice(i, i + 350);
          const batch = writeBatch(handles.db);
          for (const item of chunk) {
            batch.set(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.PARTIES), item.docId), {
              ...item.data,
              memberUids: membersList,
              createdBy: user.uid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            });
          }
          await batch.commit();
        }
        await writeAudit(
          handles.db,
          user,
          'Account Master',
          'SETTINGS',
          'GVPL Accounts',
          `Loaded ${pendingWrites.length} authentic GVPL accounts`
        );
        notify(`Loaded ${pendingWrites.length} authentic GVPL accounts to cloud.`, 'success');
      } else {
        notify('All 26 GVPL accounts are already loaded.', 'info');
      }
      return pendingWrites.length;
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to load account defaults.';
      notify(msg, 'error');
      return 0;
    }
  };

  const seedItemMasterDefaults = async (): Promise<number> => {
    if (!handles || !user || !isAdmin) {
      if (!isAdmin) notify('Only GVPL Administrators can load default Item Master catalogs.', 'error');
      return 0;
    }
    try {
      const defaults = authenticItemMasterDefaults();
      const existingIds = new Set(configMasters.map((c) => c.id));
      const existingKeys = new Set(
        configMasters.map((c) => `${c.masterType.toUpperCase()}::${c.name.trim().toLowerCase()}`)
      );
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const pendingWrites: Array<{ docId: string; data: (typeof defaults)[number] }> = [];
      for (const item of defaults) {
        const docId = deterministicItemDefaultId(item.masterType, item.code);
        const k = `${item.masterType.toUpperCase()}::${item.name.trim().toLowerCase()}`;
        if (!existingIds.has(docId) && !existingKeys.has(k)) {
          pendingWrites.push({ docId, data: item });
        }
      }
      if (pendingWrites.length > 0) {
        for (let i = 0; i < pendingWrites.length; i += 350) {
          const chunk = pendingWrites.slice(i, i + 350);
          const batch = writeBatch(handles.db);
          for (const entry of chunk) {
            batch.set(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS), entry.docId), {
              ...entry.data,
              memberUids: membersList,
              createdBy: user.uid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            });
          }
          await batch.commit();
        }
        await writeAudit(
          handles.db,
          user,
          'Item Master',
          'SETTINGS',
          'GVPL Defaults',
          `Loaded ${pendingWrites.length} Item Master defaults`
        );
        notify(
          `Loaded ${pendingWrites.length} GVPL Item Master defaults (Categories, ASTM Grades & Scrap Groups).`,
          'success'
        );
      } else {
        notify('All GVPL Item Master defaults are already loaded.', 'info');
      }
      return pendingWrites.length;
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to load Item Master defaults.';
      notify(msg, 'error');
      return 0;
    }
  };

  const seedUserMasterDefaults = async (): Promise<number> => {
    if (!handles || !user || !isAdmin) {
      if (!isAdmin) notify('Only GVPL Administrators can load HR Master defaults.', 'error');
      return 0;
    }
    try {
      const defaults = authenticUserMasterDefaults();
      const existingIds = new Set(configMasters.map((c) => c.id));
      const existingKeys = new Set(
        configMasters.map((c) => `${c.masterType.toUpperCase()}::${c.name.trim().toLowerCase()}`)
      );
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      const missing = defaults.filter((item) => {
        const docId = deterministicHrDefaultId(item.masterType, item.code);
        const k = `${item.masterType.toUpperCase()}::${item.name.trim().toLowerCase()}`;
        return !existingIds.has(docId) && !existingKeys.has(k);
      });
      if (missing.length === 0) {
        notify('All GVPL User Master defaults are already loaded.', 'info');
        return 0;
      }
      const colRef = wsCol(handles.db, FIRESTORE_COLLECTIONS.CONFIG_MASTERS);
      for (let i = 0; i < missing.length; i += 400) {
        const batch = writeBatch(handles.db);
        missing.slice(i, i + 400).forEach((item) => {
          const docId = deterministicHrDefaultId(item.masterType, item.code);
          batch.set(doc(colRef, docId), {
            ...item,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        });
        await batch.commit();
      }
      await writeAudit(
        handles.db,
        user,
        'User Master',
        'SETTINGS',
        'GVPL HR Defaults',
        `Loaded ${missing.length} missing User Master default(s)`
      );
      notify(
        `Loaded ${missing.length} GVPL User Master defaults (Categories, Departments, Designations & Shifts).`,
        'success'
      );
      return missing.length;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to load User Master defaults.');
      notify(msg, 'error');
      return 0;
    }
  };

  const seedSamplePurchaseOrders = async (): Promise<number> => {
    if (!handles || !user || (!isAdmin && !canWriteModule('Purchase'))) {
      notify('You need Write (W) permission in Purchase to load sample Purchase Orders.', 'error');
      return 0;
    }
    try {
      const samples = authenticGvplSamplePurchaseOrders();
      const existingNos = new Set(rawPurchaseDocs.map((p) => `${p.docType}::${p.docNo.trim().toUpperCase()}`));
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      let added = 0;
      for (const po of samples) {
        const key = `${po.docType}::${po.docNo.trim().toUpperCase()}`;
        if (!existingNos.has(key)) {
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.PURCHASE_ORDERS), deterministicPurchaseSampleId(po.docNo)), {
            ...po,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          added++;
        }
      }
      if (added > 0) {
        await writeAudit(handles.db, user, 'Purchase Order', 'CREATE', 'GVPL Samples', `Loaded ${added} sample GVPL Purchase Orders`);
        notify(`Loaded ${added} GVPL sample Purchase Orders (PO/26-27/1 to 7) to cloud.`, 'success');
      } else {
        notify('All 7 GVPL sample Purchase Orders are already loaded.', 'info');
      }
      return added;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to load sample Purchase Orders.');
      notify(msg, 'error');
      return 0;
    }
  };

  const seedStoreDefaults = async (): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Access Denied: Only Admin can load GVPL Store Defaults.', 'error');
      return 0;
    }
    try {
      const defaults = authenticGvplStoreDefaults();
      const existingKeys = new Set(rawStoreTxns.map((s) => `${s.txnType}::${s.docNo.trim().toUpperCase()}`));
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      let added = 0;
      const insertedTxns: StoreTxnRecord[] = [];
      for (const entry of defaults) {
        const key = `${entry.txnType}::${entry.docNo.trim().toUpperCase()}`;
        if (!existingKeys.has(key)) {
          const id = slugId('stx');
          await setDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), id), {
            ...entry,
            memberUids: membersList,
            createdBy: user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          insertedTxns.push({ ...(entry as StoreTxnRecord), id, memberUids: membersList, createdBy: user.uid });
          added++;
        }
      }
      if (added > 0) {
        await syncItemOperationalCounters({
          storeTxns: [...insertedTxns, ...rawStoreTxns],
          reconcileAllStock: true,
        });
        await writeAudit(handles.db, user, 'Store', 'CREATE', 'GVPL Store Defaults', `Loaded ${added} GVPL Store Locations, Opening Stock & Sample GRNs`);
        notify(`Loaded ${added} GVPL Store defaults (Locations, Opening Stock & GRNs) to cloud.`, 'success');
      } else {
        notify('All GVPL Store defaults are already loaded.', 'info');
      }
      return added;
    } catch (err) {
      const msg = formatCloudError(err, 'Failed to load Store defaults.');
      notify(msg, 'error');
      return 0;
    }
  };

  const applyItemStockDeltas = async (deltas: Record<string, number>): Promise<void> => {
    if (!handles || !user || !canWrite) return;
    const normalizedDeltas = new Map<string, number>();
    Object.entries(deltas).forEach(([rawName, d]) => {
      const k = rawName.trim().toLowerCase();
      if (!k || !Number.isFinite(d) || d === 0) return;
      normalizedDeltas.set(k, Number(((normalizedDeltas.get(k) || 0) + d).toFixed(3)));
    });
    for (const [k, delta] of normalizedDeltas.entries()) {
      if (delta === 0) continue;
      const match = items.find((i) => i.itemName.trim().toLowerCase() === k);
      if (!match) continue;
      const nextQty = Math.max(0, Number(((match.stockQty || 0) + delta).toFixed(3)));
      if (nextQty === match.stockQty) continue;
      try {
        await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS), match.id), {
          stockQty: nextQty,
          updatedAt: serverTimestamp(),
        });
      } catch {
        // non-fatal sync helper
      }
    }
  };

  const syncItemOperationalCounters = async (overrides?: {
    purchaseDocs?: PurchaseDocRecord[];
    prcOrders?: PrcRecord[];
    qcRecords?: QcRecord[];
    salesDocs?: SalesDocRecord[];
    dispatchRecords?: DispatchRecord[];
    storeTxns?: StoreTxnRecord[];
    reconcileStockItemNames?: string[];
    reconcileAllStock?: boolean;
  }): Promise<void> => {
    if (!handles || !user || !canWrite) return;
    const effectiveItems = rawItemsRef.current.length > 0 ? rawItemsRef.current : items;
    const effectivePurchaseDocs = overrides?.purchaseDocs ?? rawPurchaseDocsRef.current;
    const effectivePrcs = overrides?.prcOrders ?? rawPrcOrdersRef.current;
    const effectiveQcRecords = overrides?.qcRecords ?? rawQcRecordsRef.current;
    const effectiveSalesDocs = overrides?.salesDocs ?? rawSalesDocsRef.current;
    const effectiveDispatches = overrides?.dispatchRecords ?? rawDispatchRecordsRef.current;
    const effectiveStoreTxns = overrides?.storeTxns ?? rawStoreTxnsRef.current;

    const expected = computeExpectedItemCounters({
      items: effectiveItems,
      purchaseDocs: effectivePurchaseDocs,
      prcOrders: effectivePrcs,
      qcRecords: effectiveQcRecords,
      salesDocs: effectiveSalesDocs,
      dispatchRecords: effectiveDispatches,
      storeTxns: effectiveStoreTxns,
    });

    const targetNameSet = new Set(
      (overrides?.reconcileStockItemNames ?? []).map((n) => n.trim().toLowerCase()).filter(Boolean)
    );
    const shouldReconcileStock = Boolean(overrides?.reconcileAllStock || targetNameSet.size > 0);
    const expectedStock = shouldReconcileStock
      ? computeExpectedStockByItem(effectiveStoreTxns, effectiveQcRecords, effectiveDispatches)
      : null;

    const failedItems: string[] = [];
    for (const it of effectiveItems) {
      const exp = expected.get(it.id);
      if (!exp) continue;
      const patch: Record<string, unknown> = {};
      if (Math.abs((it.poQty || 0) - exp.poQty) > 0.001) patch.poQty = exp.poQty;
      if (Math.abs((it.wipQty || 0) - exp.wipQty) > 0.001) patch.wipQty = exp.wipQty;
      if (Math.abs((it.pendingQcQty || 0) - exp.pendingQcQty) > 0.001) patch.pendingQcQty = exp.pendingQcQty;
      if (Math.abs((it.demandQty || 0) - exp.demandQty) > 0.001) patch.demandQty = exp.demandQty;

      if (expectedStock) {
        const nameKey = it.itemName.trim().toLowerCase();
        if (overrides?.reconcileAllStock || targetNameSet.has(nameKey)) {
          const expStock = expectedStock.get(nameKey) ?? 0;
          if (Math.abs((it.stockQty || 0) - expStock) > 0.001) {
            patch.stockQty = expStock;
          }
        }
      }

      if (Object.keys(patch).length === 0) continue;
      try {
        await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS), it.id), {
          ...patch,
          updatedAt: serverTimestamp(),
        });
      } catch (err) {
        console.warn('[GVPL Demand/Stock Sync]', it.itemName, err);
        failedItems.push(it.itemCode || it.itemName);
      }
    }
    if (failedItems.length > 0) {
      notify(
        `Warning: Could not update demand/stock counters for ${failedItems.slice(0, 3).join(', ')}${failedItems.length > 3 ? ` (+${failedItems.length - 3} more)` : ''}. Check cloud permissions or run Health Check.`,
        'error'
      );
    }
  };

  const adjustItemStock = async (itemName: string, delta: number, absoluteValue?: number): Promise<void> => {
    if (!handles || !user || !canWrite) return;
    if (absoluteValue === undefined) {
      await applyItemStockDeltas({ [itemName]: delta });
      return;
    }
    const match = items.find((i) => i.itemName.trim().toLowerCase() === itemName.trim().toLowerCase());
    if (!match) return;
    const nextQty = Math.max(0, Number(absoluteValue.toFixed(3)));
    if (nextQty === match.stockQty) return;
    try {
      await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS), match.id), {
        stockQty: nextQty,
        updatedAt: serverTimestamp(),
      });
    } catch {
      // non-fatal sync helper
    }
  };

  const applyGrnToPurchaseOrder = async (
    poNo: string,
    _receivedLines: Array<{ itemName: string; qty: number }>,
    storeTxnsOverride?: StoreTxnRecord[]
  ): Promise<void> => {
    if (!handles || !user || !canWrite || !poNo.trim()) return;
    const po = rawPurchaseDocs.find(
      (d) => d.docType === 'PO' && d.docNo.trim().toLowerCase() === poNo.trim().toLowerCase()
    );
    if (!po) return;
    const activeTxns = storeTxnsOverride ?? rawStoreTxns;
    const receivedByItem = new Map<string, number>();
    let totalReceivedDirect = 0;
    for (const grn of activeTxns) {
      if (grn.txnType !== 'GRN') continue;
      if ((grn.poNo || '').trim().toLowerCase() !== po.docNo.trim().toLowerCase()) continue;
      const gLines = parseStoreLineItems(grn);
      if (gLines.length > 0) {
        for (const gl of gLines) {
          const k = gl.itemName.trim().toLowerCase();
          const q = Number(gl.qty) || 0;
          if (k && q > 0) {
            receivedByItem.set(k, Number(((receivedByItem.get(k) || 0) + q).toFixed(3)));
            totalReceivedDirect = Number((totalReceivedDirect + q).toFixed(3));
          }
        }
      } else if (grn.itemName.trim()) {
        const k = grn.itemName.trim().toLowerCase();
        const q = Number(grn.qty) || 0;
        if (q > 0) {
          receivedByItem.set(k, Number(((receivedByItem.get(k) || 0) + q).toFixed(3)));
          totalReceivedDirect = Number((totalReceivedDirect + q).toFixed(3));
        }
      }
    }

    const poLines = parsePurchaseLineItems(po);
    const updatedLines = poLines.map((ln) => {
      const exactRecv = receivedByItem.get(ln.itemName.trim().toLowerCase()) ?? 0;
      return { ...ln, receiveQty: exactRecv };
    });
    const totalOrder = updatedLines.length
      ? updatedLines.reduce((s, l) => s + (Number(l.qty) || 0), 0)
      : po.orderQty || 0;
    const totalRecv = Math.max(
      0,
      updatedLines.length
        ? updatedLines.reduce((s, l) => s + (Number(l.receiveQty) || 0), 0)
        : totalReceivedDirect
    );
    const pendingQty = Math.max(0, Number((totalOrder - totalRecv).toFixed(3)));
    const nextStatus = evaluatePoStatusAfterGrn({
      po,
      updatedLines,
      totalOrder,
      totalPending: pendingQty,
    });
    try {
      await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.PURCHASE_ORDERS), po.id), {
        receiveQty: Number(totalRecv.toFixed(3)),
        pendingQty,
        status: nextStatus,
        lineItemsText: serializePurchaseLineItems(updatedLines),
        updatedByName: currentMember?.displayName || user.displayName || 'GVPL',
        updatedAt: serverTimestamp(),
      });
      const updatedDocs = rawPurchaseDocs.map((d) =>
        d.id === po.id
          ? {
              ...d,
              receiveQty: Number(totalRecv.toFixed(3)),
              pendingQty,
              status: nextStatus,
              lineItemsText: serializePurchaseLineItems(updatedLines),
            }
          : d
      );
      await syncItemOperationalCounters({ purchaseDocs: updatedDocs, storeTxns: activeTxns });
    } catch {
      // non-fatal sync helper
    }
  };

  const requestPurchaseIndent = (draft: IndentPrefillDraft) => {
    setPendingIndentPrefill(draft);
    setPurchaseSubSection('PURCHASE_INDENT');
    setDestination('PURCHASE');
  };

  const requestPurchaseIndentForItem = (item: ItemRecord, qtyOverride?: number, sourceLabel = 'Item Master') => {
    const up = (item.itemType || '').toUpperCase();
    const mappedType = up === 'CONSUMABLE'
      ? 'Consumable'
      : up === 'PACKING_MATERIAL'
      ? 'Packing'
      : up === 'SEMI_FINISH'
      ? 'Semi-Finish'
      : up === 'FINISH_GOODS'
      ? 'Finish Goods'
      : 'Raw Material';
    const shortage = Math.max(0, (item.minStockQty || 0) - (item.stockQty || 0));
    const suggestedQty = qtyOverride && qtyOverride > 0
      ? qtyOverride
      : shortage > 0
      ? shortage
      : 10;
    requestPurchaseIndent({
      itemName: item.itemName,
      itemType: mappedType,
      uom: item.uom || 'NOS',
      qty: suggestedQty,
      remark: `Requested from ${sourceLabel} (Avail: ${item.stockQty || 0} ${item.uom || 'NOS'})`,
      sourceLabel,
    });
  };

  const getNpdRbac = () =>
    buildNpdRbacCapabilities({
      isAdmin,
      canApproveNpd: canAccess('gen:npd:sales_enquiry', 'A'),
      canModifyNpd: canAccess('gen:npd:sales_enquiry', 'M'),
      canWriteSales: canAccess('gen:sales:sales_quotation', 'W'),
      canWriteProduction: canAccess('gen:production:sop_desk', 'W'),
      canWritePurchase: canAccess('gen:purchase:purchase_indent', 'W'),
    });

  const requestSalesQuotationFromEnquiry = (enquiry: SalesDocRecord): boolean => {
    const check = validateNpdQuotationHandoff({
      enquiry,
      salesDocs,
      rbac: getNpdRbac(),
    });
    if (!check.valid) {
      notify(check.errors[0] || 'Cannot raise Quotation from this enquiry.', 'error');
      return false;
    }
    setPendingSalesPrefill({ mode: 'QUOTATION', sourceEnquiry: enquiry });
    setDestination('SALES');
    return true;
  };

  const requestSamplePrcFromEnquiry = (
    enquiry: SalesDocRecord,
    itemName: string,
    qty: number,
    itemId = ''
  ): boolean => {
    const check = validateNpdSamplePrcHandoff({
      enquiry,
      itemName,
      qty,
      prcs: visibleRawPrcOrders,
      rbac: getNpdRbac(),
    });
    if (!check.valid) {
      notify(check.errors[0] || 'Cannot raise Sample PRC from this enquiry.', 'error');
      return false;
    }
    const matched =
      (itemId ? items.find((it) => it.id === itemId) : undefined) ||
      items.find((it) => it.itemName.trim().toLowerCase() === itemName.trim().toLowerCase());
    setPendingPrcPrefill({
      customerName: enquiry.customerName || 'SELF',
      productName: matched?.itemName || itemName.trim(),
      qty: qty > 0 ? qty : 1,
      soNo: enquiry.docNo,
      mfgRoute: 'NPD',
      remark: `Sample PRC raised from NPD Feasibility (${enquiry.docNo})`,
    });
    setProductionSubSection('SOP_DESK');
    setDestination('PRODUCTION');
    return true;
  };

  const requestPurchaseIndentFromEnquiry = (
    enquiry: SalesDocRecord,
    itemName: string,
    qty: number,
    uom = 'NOS',
    itemId = ''
  ): boolean => {
    const check = validateNpdIndentHandoff({
      enquiry,
      itemName,
      qty,
      purchaseDocs,
      rbac: getNpdRbac(),
    });
    if (!check.valid) {
      notify(check.errors[0] || 'Cannot raise Purchase Indent from this enquiry.', 'error');
      return false;
    }
    const matched =
      (itemId ? items.find((it) => it.id === itemId) : undefined) ||
      items.find((it) => it.itemName.trim().toLowerCase() === itemName.trim().toLowerCase());
    requestPurchaseIndent({
      itemType: 'Raw Material',
      itemName: matched?.itemName || itemName.trim(),
      qty: qty > 0 ? qty : 1,
      uom: matched?.uom || uom || 'NOS',
      remark: `NPD Sample material indent for ${enquiry.docNo} (${enquiry.customerName})`,
      sourceLabel: `NPD ${enquiry.docNo}`,
    });
    return true;
  };

  const approveNpdEnquiry = async (
    enquiry: SalesDocRecord,
    engineeringNote = '',
    promoteNewItems = true,
    updatedLines?: SalesLineItem[],
    targetDate = '',
    estLeadTimeDays = 0,
    overrideReason = ''
  ): Promise<boolean> => {
    if (!handles || !user) {
      notify('Session not ready. Please sign in and retry.', 'error');
      return false;
    }
    const rbac = getNpdRbac();
    const linesToPersist = updatedLines ?? parseSalesLines(enquiry.itemsJson);
    const check = validateNpdApproveDecision({
      enquiry,
      lines: linesToPersist,
      targetDate,
      estLeadTimeDays,
      overrideReason,
      rbac,
    });
    if (!check.valid) {
      notify(check.errors[0] || 'NPD approval blocked by validation.', 'error');
      return false;
    }
    const actor = currentMember?.displayName || user.displayName || 'GVPL NPD';
    const cleanNote = engineeringNote.trim();
    const cleanOverride = overrideReason.trim();
    const leadText = estLeadTimeDays > 0 ? `Lead: ${estLeadTimeDays}d` : '';
    const noteBody = [cleanNote, leadText, cleanOverride ? `Override: ${cleanOverride}` : '']
      .filter(Boolean)
      .join(' | ');
    const nextRemark = [enquiry.remark?.trim(), noteBody ? `NPD Feasible (${actor}): ${noteBody}` : '']
      .filter(Boolean)
      .join(' | ');
    const normalizedLines = linesToPersist.map((ln) => ({
      ...ln,
      feasibilityStatus:
        ln.feasibilityStatus && ln.feasibilityStatus !== 'PENDING'
          ? ln.feasibilityStatus
          : ('FEASIBLE' as const),
    }));
    const { id, ...rest } = enquiry;
    const d = new Date();
    const todayDmy = `${String(d.getDate()).padStart(2, '0')}-${String(d.getMonth() + 1).padStart(2, '0')}-${d.getFullYear()}`;
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      id,
      {
        ...rest,
        feasibleStatus: 'FEASIBLE',
        status: enquiry.status === 'REGRETTED' ? 'PENDING' : enquiry.status,
        deliveryDate: targetDate.trim() || enquiry.deliveryDate,
        itemsJson: normalizedLines.length > 0 ? serializeSalesLines(normalizedLines) : enquiry.itemsJson,
        approvedBy: actor,
        approvedDate: todayDmy,
        updatedByName: actor,
        remark: nextRemark,
      },
      'NPD Feasibility',
      enquiry.docNo
    );
    let promoted = 0;
    let failedPromotions = 0;
    if (promoteNewItems) {
      const toPromote = findMatchingNewEnquiryItems(normalizedLines, items);
      for (const matched of toPromote) {
        try {
          await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS), matched.id), {
            enquiryStatus: 'EXISTING',
            updatedAt: serverTimestamp(),
          });
          promoted++;
        } catch {
          failedPromotions++;
        }
      }
    }
    if (check.warnings.length > 0) {
      notify(check.warnings[0], 'info');
    }
    if (promoted > 0 || failedPromotions > 0) {
      notify(
        `${enquiry.docNo} marked Feasible. Promoted ${promoted} item(s)${failedPromotions > 0 ? ` (${failedPromotions} failed)` : ''}.`,
        failedPromotions > 0 ? 'info' : 'success'
      );
    }
    return true;
  };

  const rejectNpdEnquiry = async (
    enquiry: SalesDocRecord,
    reason: string,
    details = '',
    overrideReason = ''
  ): Promise<boolean> => {
    if (!handles || !user) {
      notify('Session not ready. Please sign in and retry.', 'error');
      return false;
    }
    const check = validateNpdRejectDecision({
      enquiry,
      reason,
      salesDocs,
      prcs: visibleRawPrcOrders,
      overrideReason,
      rbac: getNpdRbac(),
    });
    if (!check.valid) {
      notify(check.errors[0] || 'NPD reject blocked by validation.', 'error');
      return false;
    }
    const actor = currentMember?.displayName || user.displayName || 'GVPL NPD';
    const cleanReason = reason.trim();
    const cleanOverride = overrideReason.trim();
    const extra = [details.trim(), cleanOverride ? `Override: ${cleanOverride}` : ''].filter(Boolean).join(' | ');
    const note = extra ? `Non-Feasible (${cleanReason}): ${extra}` : `Non-Feasible: ${cleanReason}`;
    const nextRemark = [enquiry.remark?.trim(), note].filter(Boolean).join(' | ');
    const parsedLines = parseSalesLines(enquiry.itemsJson).map((ln) => ({
      ...ln,
      feasibilityStatus:
        ln.feasibilityStatus === 'PENDING' || !ln.feasibilityStatus
          ? ('NOT_FEASIBLE' as const)
          : ln.feasibilityStatus,
    }));
    const { id, ...rest } = enquiry;
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      id,
      {
        ...rest,
        feasibleStatus: 'NOT_FEASIBLE',
        status: 'REGRETTED',
        itemsJson: parsedLines.length > 0 ? serializeSalesLines(parsedLines) : enquiry.itemsJson,
        updatedByName: actor,
        remark: nextRemark,
      },
      'NPD Feasibility Reject',
      enquiry.docNo
    );
    return true;
  };

  const reopenNpdEnquiry = async (enquiry: SalesDocRecord, reopenReason: string): Promise<boolean> => {
    if (!handles || !user) {
      notify('Session not ready. Please sign in and retry.', 'error');
      return false;
    }
    const check = validateNpdReopenDecision({
      enquiry,
      reopenReason,
      rbac: getNpdRbac(),
    });
    if (!check.valid) {
      notify(check.errors[0] || 'Cannot reopen enquiry.', 'error');
      return false;
    }
    const actor = currentMember?.displayName || user.displayName || 'Admin';
    const nextRemark = [enquiry.remark?.trim(), `Reopened by ${actor}: ${reopenReason.trim()}`]
      .filter(Boolean)
      .join(' | ');
    const resetLines = parseSalesLines(enquiry.itemsJson).map((ln) => ({
      ...ln,
      feasibilityStatus: 'PENDING' as const,
    }));
    const { id, ...rest } = enquiry;
    await saveRecord(
      FIRESTORE_COLLECTIONS.SALES_DOCS,
      id,
      {
        ...rest,
        feasibleStatus: 'PENDING',
        status: 'PENDING',
        approvedBy: '',
        approvedDate: '',
        itemsJson: resetLines.length > 0 ? serializeSalesLines(resetLines) : enquiry.itemsJson,
        updatedByName: actor,
        remark: nextRemark,
      },
      'NPD Reopen',
      enquiry.docNo
    );
    notify(`Reopened ${enquiry.docNo} back to Pending NPD review.`, 'success');
    return true;
  };

  const promoteNewEnquiryItem = async (item: ItemRecord): Promise<boolean> => {
    if (!handles || !user) {
      notify('Session not ready. Please sign in and retry.', 'error');
      return false;
    }
    const rbac = getNpdRbac();
    if (!rbac.canPromoteItems) {
      notify('Access denied: NPD Approve or Modify permission required to promote items.', 'error');
      return false;
    }
    if (String(item.enquiryStatus || '').toUpperCase() !== 'NEW_ENQUIRY') {
      notify(`${item.itemName} is already marked Existing.`, 'info');
      return false;
    }
    try {
      await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS), item.id), {
        enquiryStatus: 'EXISTING',
        updatedAt: serverTimestamp(),
      });
      notify(`Promoted "${item.itemName}" from New Enquiry to Existing Item Master.`, 'success');
      return true;
    } catch (err) {
      notify(`Promotion failed: ${(err as Error).message}`, 'error');
      return false;
    }
  };

  const [alertTriageMap, setAlertTriageMap] = useState<Record<string, AlertTriageEntry>>({});
  const alertTriageUidRef = useRef<string>('');

  const alertStorageKey = (uid: string) => `gvpl_alert_triage_v1:${uid}`;

  useEffect(() => {
    const uid = user?.uid || '';
    if (!uid) {
      alertTriageUidRef.current = '';
      setAlertTriageMap({});
      return;
    }
    if (alertTriageUidRef.current === uid) return;
    alertTriageUidRef.current = uid;
    try {
      const raw = localStorage.getItem(alertStorageKey(uid));
      if (!raw) {
        setAlertTriageMap({});
        return;
      }
      const parsed = JSON.parse(raw) as Record<string, AlertTriageEntry>;
      setAlertTriageMap(parsed && typeof parsed === 'object' ? parsed : {});
    } catch {
      setAlertTriageMap({});
    }
  }, [user?.uid]);

  const persistAlertTriage = useCallback(
    (next: Record<string, AlertTriageEntry>) => {
      setAlertTriageMap(next);
      const uid = user?.uid || '';
      if (!uid) return;
      try {
        localStorage.setItem(alertStorageKey(uid), JSON.stringify(next));
      } catch {
        // ignore storage errors
      }
    },
    [user?.uid]
  );

  const acknowledgeAlert = useCallback(
    (alertId: string) => {
      if (!alertId) return;
      persistAlertTriage({ ...alertTriageMap, [alertId]: { mode: 'ACK', untilMillis: Number.MAX_SAFE_INTEGER } });
      notify('Alert acknowledged', 'info');
    },
    [alertTriageMap, persistAlertTriage, notify]
  );

  const snoozeAlert = useCallback(
    (alertId: string, durationMs: number, label: string) => {
      if (!alertId) return;
      persistAlertTriage({ ...alertTriageMap, [alertId]: { mode: 'SNOOZE', untilMillis: Date.now() + durationMs } });
      notify(`Alert snoozed for ${label}`, 'info');
    },
    [alertTriageMap, persistAlertTriage, notify]
  );

  const restoreAlert = useCallback(
    (alertId: string) => {
      if (!alertId || !(alertId in alertTriageMap)) return;
      const next = { ...alertTriageMap };
      delete next[alertId];
      persistAlertTriage(next);
      notify('Alert restored to active', 'success');
    },
    [alertTriageMap, persistAlertTriage, notify]
  );

  const restoreAllTriagedAlerts = useCallback(() => {
    persistAlertTriage({});
    notify('All snoozed and acknowledged alerts restored', 'success');
  }, [persistAlertTriage, notify]);

  const allSmartAlerts = useMemo<ErpSmartAlert[]>(
    () =>
      computeSmartAlerts({
        items,
        prcs: prcOrders,
        qcRecords,
        configMasters,
        outsourceChallans,
        dispatches: dispatchRecords,
        machineDowntime,
        members,
        salesDocs,
        purchaseDocs,
        qaComplianceRecords,
        gateAndAuditRecords,
        toolingAssets,
        bankingComplianceRecords,
        isAdmin,
      }),
    [
      items,
      prcOrders,
      qcRecords,
      configMasters,
      outsourceChallans,
      dispatchRecords,
      machineDowntime,
      members,
      salesDocs,
      purchaseDocs,
      qaComplianceRecords,
      gateAndAuditRecords,
      toolingAssets,
      bankingComplianceRecords,
      isAdmin,
    ]
  );

  const smartAlerts = useMemo<ErpSmartAlert[]>(() => {
    const nowMs = Date.now();
    return allSmartAlerts.filter((a) => !isAlertTriaged(alertTriageMap[a.id], nowMs));
  }, [allSmartAlerts, alertTriageMap]);

  const approveStockAudit = async (audit: GateAndAuditRecord, approve: boolean) => {
    if (!handles || !user) return;
    if (!isAdmin) {
      notify('Admin approval is required for Physical Stock Audit variance adjustments.', 'error');
      return;
    }
    const curApproval = String(audit.approvalStatus || '').trim().toUpperCase();
    if (curApproval === 'APPROVED' || curApproval === 'REJECTED') {
      notify(`Stock Audit ${audit.docNo} is already ${curApproval} and cannot be processed again.`, 'info');
      return;
    }
    const adminName = currentMember?.displayName || user.displayName || 'GVPL Admin';
    try {
      await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS), audit.id), {
        approvalStatus: approve ? 'APPROVED' : 'REJECTED',
        approvedBy: adminName,
        status: approve ? 'CLOSED' : 'OPEN',
        updatedAt: serverTimestamp(),
      });
      if (approve) {
        const matched = items.find((i) => i.itemName.trim().toLowerCase() === audit.itemName.trim().toLowerCase());
        const varianceDelta = roundStoreQty(Number(audit.physicalQty || 0) - Number(audit.systemQty || 0));
        await saveRecord(
          FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
          null,
          {
            txnType: 'STOCK_ADJUSTMENT',
            docNo: `ADJ/${audit.docNo.slice(-8)}`,
            txnDate: todayDisplayDate(),
            grnType: 'STANDARD',
            partyName: 'Physical Stock Audit',
            poNo: '',
            prcNo: '',
            challanInvNo: audit.docNo,
            challanInvDate: audit.entryDate,
            itemName: audit.itemName,
            itemCategory: 'Audit Adjustment',
            uom: audit.uom || 'NOS',
            location: 'Main Store',
            rack: '',
            heatBatchNo: '',
            qty: varianceDelta,
            returnQty: 0,
            acceptedQty: Number(audit.physicalQty || 0),
            rejectedQty: 0,
            stockBefore: Number(audit.systemQty || 0),
            price: matched?.price ?? 0,
            returnable: false,
            finalStore: true,
            issuedTo: adminName,
            lineItemsText: '',
            status: 'COMPLETED',
            remark: `Admin (${adminName}) approved ${audit.docNo}: System ${audit.systemQty} -> Physical ${audit.physicalQty}`,
          },
          'Store Audit',
          audit.docNo
        );
        await writeAudit(handles.db, user, 'Store Audit', 'APPROVE', audit.docNo, `Adjusted ${audit.itemName}: ${audit.systemQty} -> ${audit.physicalQty}`);
        notify(`Approved ${audit.docNo} & reconciled ${audit.itemName} stock to ${audit.physicalQty} ${audit.uom}.`, 'success');
      } else {
        await writeAudit(handles.db, user, 'Store Audit', 'REJECT', audit.docNo, `Rejected stock audit for ${audit.itemName}`);
        notify(`Rejected Stock Audit ${audit.docNo}.`, 'info');
      }
    } catch (err) {
      notify(formatCloudError(err, 'Failed to update stock audit approval.'), 'error');
    }
  };

  const approveStockVerification = async (txn: StoreTxnRecord, approve: boolean) => {
    if (!handles || !user) return;
    if (!isAdmin) {
      notify('Admin approval is required to post or reject Stock Verification adjustments.', 'error');
      return;
    }
    const curStatus = String(txn.status || '').trim().toUpperCase();
    if (curStatus === 'APPROVED' || curStatus === 'VERIFIED' || curStatus === 'COMPLETED' || curStatus === 'REJECTED') {
      notify(`Stock Verification ${txn.docNo} is already ${curStatus} and cannot be processed again.`, 'info');
      return;
    }
    const adminName = currentMember?.displayName || user.displayName || 'GVPL Admin';
    const nextStatus = approve ? 'VERIFIED' : 'REJECTED';
    try {
      const ref = doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS), txn.id);
      await updateDoc(ref, {
        status: nextStatus,
        issuedTo: adminName,
        remark: [txn.remark, `${approve ? 'Approved' : 'Rejected'} by ${adminName}`].filter(Boolean).join(' • '),
        updatedAt: serverTimestamp(),
      });
      const updatedTxn: StoreTxnRecord = { ...txn, status: nextStatus, issuedTo: adminName };
      const nextTxns = rawStoreTxnsRef.current.map((s) => (s.id === txn.id ? updatedTxn : s));
      if (approve) {
        await syncItemOperationalCounters({
          storeTxns: nextTxns,
          reconcileStockItemNames: [txn.itemName],
        });
      }
      await writeAudit(
        handles.db,
        user,
        'Stock Verification',
        approve ? 'APPROVE' : 'REJECT',
        txn.docNo,
        `${approve ? 'Approved' : 'Rejected'} Stock Verification for ${txn.itemName} (${txn.stockBefore} -> ${txn.qty})`
      );
      notify(
        approve
          ? `Approved ${txn.docNo} & reconciled ${txn.itemName} ledger stock.`
          : `Rejected Stock Verification ${txn.docNo}.`,
        approve ? 'success' : 'info'
      );
    } catch (err) {
      notify(formatCloudError(err, 'Failed to process Stock Verification approval.'), 'error');
    }
  };

  const updateVoucherEInvoice = async (
    voucherId: string,
    voucherNo: string,
    patch: { irnNo: string; ackNo: string; ackDate: string; signedQrText: string },
    overrideReason = ''
  ) => {
    if (!handles || !user) return;
    if (!canModifyModule('Account Master')) {
      notify('Permission denied: Account Master modify access required for e-Invoice IRN.', 'error');
      return;
    }
    const target = financeVouchers.find((v) => v.id === voucherId);
    if (target) {
      const check = validateEInvoiceIrn({
        voucher: target,
        irnNo: patch.irnNo,
        ackNo: patch.ackNo,
        ackDate: patch.ackDate,
        isAdmin,
        overrideReason,
      });
      if (!check.isValid) {
        notify(check.hardErrors[0], 'error');
        return;
      }
    }
    try {
      const normAckDate = normalizeIsoDate(patch.ackDate.trim());
      await updateDoc(doc(wsCol(handles.db, FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS), voucherId), {
        irnNo: patch.irnNo.trim().slice(0, 128),
        ackNo: patch.ackNo.trim().slice(0, 80),
        ackDate: normAckDate.slice(0, 40),
        signedQrText: patch.signedQrText.trim().slice(0, 2000),
        updatedAt: serverTimestamp(),
      });
      const ov = overrideReason.trim() ? ` | Override: ${overrideReason.trim()}` : '';
      await writeAudit(
        handles.db,
        user,
        'Accounts & Billing',
        'UPDATE',
        voucherNo,
        `Updated NIC e-Invoice IRN ${patch.irnNo.slice(0, 18)}${ov}`
      );
      notify(`Saved e-Invoice IRN details for ${voucherNo}.`, 'success');
    } catch (err) {
      notify(formatCloudError(err, 'Failed to save IRN details.'), 'error');
    }
  };

  const buildWorkspaceBackupJson = (): string => {
    const toDocMap = <T extends { id: string }>(arr: T[]): Record<string, Omit<T, 'id'>> => {
      const out: Record<string, Omit<T, 'id'>> = {};
      for (const item of arr) {
        const { id, ...rest } = item;
        const docId = (id || '').trim() || slugId('doc');
        out[docId] = rest;
      }
      return out;
    };
    const collections = {
      [FIRESTORE_COLLECTIONS.COMPANY_INFO]: companyInfo ? toDocMap([companyInfo]) : {},
      [FIRESTORE_COLLECTIONS.CONFIG_MASTERS]: toDocMap(configMasters),
      [FIRESTORE_COLLECTIONS.EMPLOYEES]: toDocMap(employees),
      [FIRESTORE_COLLECTIONS.PARTIES]: toDocMap(parties),
      [FIRESTORE_COLLECTIONS.ITEMS]: toDocMap(items),
      [FIRESTORE_COLLECTIONS.PURCHASE_ORDERS]: toDocMap(rawPurchaseDocs),
      [FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS]: toDocMap(rawStoreTxns),
      [FIRESTORE_COLLECTIONS.PRCS]: toDocMap(rawPrcOrders),
      [FIRESTORE_COLLECTIONS.PROCESS_LOGS]: toDocMap(rawProcessLogs),
      [FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS]: toDocMap(rawOutsourceChallans),
      [FIRESTORE_COLLECTIONS.QC_RECORDS]: toDocMap(rawQcRecords),
      [FIRESTORE_COLLECTIONS.SALES_DOCS]: toDocMap(rawSalesDocs),
      [FIRESTORE_COLLECTIONS.DISPATCHES]: toDocMap(rawDispatchRecords),
      [FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE]: toDocMap(rawShiftAttendance),
      [FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME]: toDocMap(rawMachineDowntime),
      [FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS]: toDocMap(rawFinanceVouchers),
      [FIRESTORE_COLLECTIONS.VALVE_SERIALS]: toDocMap(rawValveSerials),
      [FIRESTORE_COLLECTIONS.BOM_DEFINITIONS]: toDocMap(bomDefinitions),
      [FIRESTORE_COLLECTIONS.CAPA_RECORDS]: toDocMap(rawCapaRecords),
      [FIRESTORE_COLLECTIONS.VENDOR_RATES]: toDocMap(vendorRates),
      [FIRESTORE_COLLECTIONS.FACTORY_EXPENSES]: toDocMap(rawFactoryExpenses),
      [FIRESTORE_COLLECTIONS.PAYROLL_RECORDS]: toDocMap(payrollRecords),
      [FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS]: toDocMap(gateAndAuditRecords),
      [FIRESTORE_COLLECTIONS.TOOLING_ASSETS]: toDocMap(toolingAssets),
      [FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS]: toDocMap(qaComplianceRecords),
      [FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS]: toDocMap(crmServiceRecords),
      [FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS]: toDocMap(bankingComplianceRecords),
      [FIRESTORE_COLLECTIONS.IBR_MTCS]: toDocMap(ibrMtcs),
      [FIRESTORE_COLLECTIONS.IBR_LOGS]: toDocMap(ibrLogs),
      [FIRESTORE_COLLECTIONS.IBR_MOVES]: toDocMap(ibrMoves),
      [FIRESTORE_COLLECTIONS.IBR_ORDERS]: toDocMap(ibrOrders),
    };
    const totalDocuments = Object.values(collections).reduce((sum, m) => sum + Object.keys(m).length, 0);
    const payload = {
      app: 'GVPL Nexus ERP',
      schemaVersion: 'GVPL_NEXUS_BACKUP_V4',
      workspaceId: ERP_CONSTANTS.WORKSPACE_ID,
      exportedAt: new Date().toISOString(),
      totalDocuments,
      collections,
    };
    return JSON.stringify(payload, null, 2);
  };

  const restoreWorkspaceBackupJson = async (jsonText: string): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Only GVPL Admin can restore a full workspace JSON backup.', 'error');
      return 0;
    }
    try {
      const parsed = JSON.parse(jsonText) as { collections?: Record<string, unknown> };
      if (!parsed?.collections || typeof parsed.collections !== 'object' || Array.isArray(parsed.collections)) {
        throw new Error('Invalid GVPL JSON backup file: missing collections.');
      }
      const membersList = activeMemberUids.length ? activeMemberUids : [user.uid];
      let restored = 0;
      for (const [colName, colRaw] of Object.entries(parsed.collections)) {
        if (!COLLECTION_ALLOWED_KEYS[colName]) continue;
        const entries = Array.isArray(colRaw)
          ? colRaw
              .filter((r): r is Record<string, unknown> => Boolean(r && typeof r === 'object' && !Array.isArray(r)))
              .map((rawDoc, idx) => {
                const docId =
                  typeof rawDoc._id === 'string' && rawDoc._id.trim()
                    ? rawDoc._id.trim()
                    : typeof rawDoc.id === 'string' && rawDoc.id.trim()
                      ? rawDoc.id.trim()
                      : slugId(`rst_${idx}`);
                return [docId, rawDoc] as const;
              })
          : colRaw && typeof colRaw === 'object'
            ? Object.entries(colRaw as Record<string, unknown>)
                .filter(
                  (entry): entry is [string, Record<string, unknown>] =>
                    Boolean(entry[0].trim() && entry[1] && typeof entry[1] === 'object' && !Array.isArray(entry[1])),
                )
            : [];
        for (const [docId, rawDoc] of entries) {
          const clean = sanitizePayloadForCollection(colName, rawDoc);
          await setDoc(
            doc(wsCol(handles.db, colName), docId),
            {
              ...clean,
              memberUids: membersList,
              createdBy: user.uid,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            },
            { merge: true },
          );
          restored++;
        }
      }
      await writeAudit(handles.db, user, 'Workspace Backup', 'RESTORE', 'FULL_RESTORE', `Restored ${restored} records from JSON backup`);
      notify(`Restored ${restored} workspace record(s) from backup JSON.`, 'success');
      return restored;
    } catch (err) {
      notify(formatCloudError(err, 'Workspace restore failed.'), 'error');
      return 0;
    }
  };

  const clearWorkspaceForGoLive = async (includeMasters: boolean): Promise<number> => {
    if (!handles || !user) return 0;
    if (!isAdmin) {
      notify('Only GVPL Admin can run Company Go-Live Data Cleanup.', 'error');
      return 0;
    }
    let currentStep = 'workspace';
    try {
      // Note: audit_logs is intentionally excluded because firestore.rules enforces
      // an immutable, append-only audit trail (allow update: if false; allow delete: if false).
      const transactionCollections = [
        FIRESTORE_COLLECTIONS.SALES_DOCS,
        FIRESTORE_COLLECTIONS.DISPATCHES,
        FIRESTORE_COLLECTIONS.PURCHASE_ORDERS,
        FIRESTORE_COLLECTIONS.STORE_TRANSACTIONS,
        FIRESTORE_COLLECTIONS.PRCS,
        FIRESTORE_COLLECTIONS.PROCESS_LOGS,
        FIRESTORE_COLLECTIONS.OUTSOURCE_CHALLANS,
        FIRESTORE_COLLECTIONS.QC_RECORDS,
        FIRESTORE_COLLECTIONS.IBR_MTCS,
        FIRESTORE_COLLECTIONS.IBR_LOGS,
        FIRESTORE_COLLECTIONS.IBR_MOVES,
        FIRESTORE_COLLECTIONS.IBR_ORDERS,
        FIRESTORE_COLLECTIONS.VALVE_SERIALS,
        FIRESTORE_COLLECTIONS.CAPA_RECORDS,
        FIRESTORE_COLLECTIONS.QA_COMPLIANCE_RECORDS,
        FIRESTORE_COLLECTIONS.CRM_AND_SERVICE_RECORDS,
        FIRESTORE_COLLECTIONS.GATE_AND_AUDIT_RECORDS,
        FIRESTORE_COLLECTIONS.TOOLING_ASSETS,
        FIRESTORE_COLLECTIONS.SHIFT_ATTENDANCE,
        FIRESTORE_COLLECTIONS.MACHINE_DOWNTIME,
        FIRESTORE_COLLECTIONS.FINANCE_VOUCHERS,
        FIRESTORE_COLLECTIONS.FACTORY_EXPENSES,
        FIRESTORE_COLLECTIONS.PAYROLL_RECORDS,
        FIRESTORE_COLLECTIONS.BANKING_COMPLIANCE_RECORDS,
      ];
      const masterCollections = [
        FIRESTORE_COLLECTIONS.CONFIG_MASTERS,
        FIRESTORE_COLLECTIONS.EMPLOYEES,
        FIRESTORE_COLLECTIONS.PARTIES,
        FIRESTORE_COLLECTIONS.ITEMS,
        FIRESTORE_COLLECTIONS.BOM_DEFINITIONS,
        FIRESTORE_COLLECTIONS.VENDOR_RATES,
      ];
      const toClear = includeMasters ? [...transactionCollections, ...masterCollections] : transactionCollections;
      let deletedCount = 0;

      for (const colName of toClear) {
        currentStep = colName;
        const snap = await getDocsFromServer(wsCol(handles.db, colName));
        const docs = snap.docs;
        for (let i = 0; i < docs.length; i += 350) {
          const chunk = docs.slice(i, i + 350);
          const batch = writeBatch(handles.db);
          chunk.forEach((d) => batch.delete(d.ref));
          await batch.commit();
          deletedCount += chunk.length;
        }
      }

      if (!includeMasters) {
        currentStep = FIRESTORE_COLLECTIONS.ITEMS;
        const itemsSnap = await getDocsFromServer(wsCol(handles.db, FIRESTORE_COLLECTIONS.ITEMS));
        const itemDocs = itemsSnap.docs;
        for (let i = 0; i < itemDocs.length; i += 350) {
          const chunk = itemDocs.slice(i, i + 350);
          const batch = writeBatch(handles.db);
          chunk.forEach((d) =>
            batch.update(d.ref, {
              stockQty: 0,
              wipQty: 0,
              demandQty: 0,
              poQty: 0,
              pendingQcQty: 0,
              updatedAt: serverTimestamp(),
            })
          );
          await batch.commit();
        }
      }

      currentStep = 'workspace';
      const writeState = await waitForCloudWrites(handles.db, 8000);
      if (writeState === 'PENDING_TIMEOUT') {
        notify('Go-Live cleanup queued locally. Keep PC online & tap Force Sync so Phone receives all deletions.', 'error');
      } else {
        setLastServerSyncAt(nowDisplayTime());
      }

      try {
        await updateDoc(doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID), {
          seeded: false,
          updatedAt: serverTimestamp(),
        });
      } catch {
        // Non-fatal metadata update
      }

      setShowSampleAndDefaultLoaders(false);

      await writeAudit(
        handles.db,
        user,
        'Go-Live Cleanup',
        'CLEAR',
        'WORKSPACE',
        includeMasters
          ? `Full Reset: cleared ${deletedCount} records (transactions + masters)`
          : `Go-Live Ready: cleared ${deletedCount} transaction records, preserved Masters & reset Item stock to 0`
      );

      notify(
        includeMasters
          ? `Go-Live Full Reset complete: cleared ${deletedCount} records. Company Info, staff logins & immutable Audit Trail preserved.`
          : `Go-Live Ready! Cleared ${deletedCount} test/completed entries and reset Item stock to 0. Masters, Company Info & Audit Trail preserved.`,
        'success'
      );
      return deletedCount;
    } catch (err) {
      notify(formatCloudError(err, `Go-Live cleanup failed (${currentStep}).`), 'error');
      return 0;
    }
  };

  const executeFyCarryForward = async (nextFy: string) => {
    if (!handles || !user) return;
    if (!isAdmin) {
      notify('Only GVPL Admin can execute Financial Year Closing & Rollover.', 'error');
      return;
    }
    try {
      const prevFy = financialYear;
      const preview = computeFyRolloverPreview(prevFy, items, rawFinanceVouchers, rawPrcOrders, rawSalesDocs);
      await updateDoc(doc(handles.db, 'workspaces', ERP_CONSTANTS.WORKSPACE_ID), {
        financialYear: nextFy,
        updatedAt: serverTimestamp(),
      });
      setFinancialYear(nextFy);
      await writeAudit(
        handles.db,
        user,
        'FY Closing',
        'SETTINGS',
        `FY ${prevFy} -> ${nextFy}`,
        `Carried forward ${preview.stockItemCount} items (INR ${fmtInr(preview.totalClosingStockValue)}), Receivables INR ${fmtInr(preview.totalReceivableCarryForward)}, Payables INR ${fmtInr(preview.totalPayableCarryForward)}`
      );
      notify(`Financial Year rolled over from ${prevFy} to ${nextFy}. Closing stock & open balances carried forward.`, 'success');
    } catch (err) {
      notify(formatCloudError(err, 'Financial Year rollover failed.'), 'error');
    }
  };

  const value: ErpContextValue = {
    firebaseConfig,
    activeDb: handles?.db ?? null,
    activeAuth: handles?.auth ?? null,
    driveSession,
    driveLink,
    connectGoogleDrive,
    disconnectGoogleDrive,
    configureFirebase,
    accessStatus,
    user,
    currentMember,
    isAdmin,
    canWrite,
    canWriteModule,
    canModifyModule,
    canDeleteModule,
    canApproveModule,
    canAccess,
    canAccessModule,
    authError,
    signIn,
    signOutUser,
    refreshAccess,
    destination,
    setDestination,
    itemSubSection,
    setItemSubSection,
    userSubSection,
    setUserSubSection,
    purchaseSubSection,
    setPurchaseSubSection,
    storeSubSection,
    setStoreSubSection,
    productionSubSection,
    setProductionSubSection,
    salesSubSection,
    setSalesSubSection,
    packingDispatchSubSection,
    setPackingDispatchSubSection,
    qualitySubSection,
    setQualitySubSection,
    pendingIbrPrefill,
    setPendingIbrPrefill,
    navigateToIbr,
    permissionTargetKey,
    setPermissionTargetKey,
    financialYear,
    setFinancialYear: setFinancialYearUser,
    requestFinancialYearChange,
    confirmAction,
    availableFinancialYears,
    currentIndianFy,
    pendingReturnContext,
    navigateToMasterCreator,
    returnToCaller,
    clearReturnContext,
    themeMode,
    setThemeMode,
    accentPalette,
    setAccentPalette,
    showSampleAndDefaultLoaders,
    setShowSampleAndDefaultLoaders,
    webAppSettings,
    updateWebAppSettings,
    resetWebAppSettingsCategory,
    isPinLocked,
    lockAppNow,
    unlockApp,
    verifyPinOrRun,
    reauthenticateCurrentUser,
    currentSessionDocId,
    currentSessionId,
    revokeRemoteSession,
    pendingDeletes,
    undoPendingDelete,
    toasts: EMPTY_TOASTS,
    notify,
    sharedAiConfig,
    adminSharedAiKey,
    legacyFlags,
    personalAiKey,
    personalAiModel,
    aiKeyPreference,
    resolvedAiKey,
    aiSettingsStatus,
    setPersonalAiSettings,
    clearPersonalAiKey,
    saveSharedAiConfig,
    autoFixOpen,
    setAutoFixOpen,
    screenCopilotOpen,
    setScreenCopilotOpen,
    toggleScreenCopilot,
    explainGuideOpen,
    setExplainGuideOpen,
    pendingCopilotPrompt,
    setPendingCopilotPrompt,
    askDostOnScreen,
    aiLearningRules,
    saveAiLearningRule,
    importAiLearningRules,
    deleteAiLearningRule,
    clearAiFeedbackLogs,
    recordAiMessageFeedback,
    commandPaletteOpen,
    setCommandPaletteOpen,
    lastAutoFixUndo,
    applyAutoFixBatch,
    undoLastAutoFix,
    legacyDiagnosticIssues,
    selfHealActivity,
    isSelfHealing,
    lastSelfHealSummary,
    dismissLastSelfHealSummary,
    runAiSelfHeal,
    agentDraftAction,
    setAgentDraftAction,
    pendingIndentPrefill,
    setPendingIndentPrefill,
    requestPurchaseIndent,
    requestPurchaseIndentForItem,
    pendingSalesPrefill,
    setPendingSalesPrefill,
    requestSalesQuotationFromEnquiry,
    pendingPrcPrefill,
    setPendingPrcPrefill,
    requestSamplePrcFromEnquiry,
    requestPurchaseIndentFromEnquiry,
    approveNpdEnquiry,
    rejectNpdEnquiry,
    reopenNpdEnquiry,
    promoteNewEnquiryItem,
    deleteBlocker,
    closeDeleteBlocker: () =>
      setDeleteBlocker({
        open: false,
        mode: 'DELETE',
        collectionName: '',
        id: '',
        moduleLabel: '',
        docRefLabel: '',
        targetLabel: '',
        links: [],
      }),
    forceDeleteBlockedRecord,
    syncStatus,
    syncErrors,
    pendingSyncCount,
    fromCacheCount,
    isDeviceOffline,
    offlineGraceElapsed,
    isForceSyncing,
    sanitizedRecordCount: Object.values(sanitizedCollections).reduce((sum, n) => sum + n, 0),
    sanitizedCollections,
    lastSyncedAt,
    lastServerSyncAt,
    isPrimaryCloudTarget,
    resetToPrimaryCloudConfig,
    resyncAll,
    clearLocalCacheAndReload,
    globalRollup,
    collectionWindowMeta,
    loadMoreCollection,
    searchCollectionHistory,
    unreadChatCount,
    unreadByThread,
    markChatThreadRead,
    workspace,
    members,
    presenceSessions: rawPresenceSessions,
    onlineUsers,
    systemCounters: rawSystemCounters,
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
    salesDocs,
    dispatchRecords,
    shiftAttendance,
    machineDowntime,
    auditLogs,
    allPurchaseDocs: visibleRawPurchaseDocs,
    allStoreTxns: visibleRawStoreTxns,
    allPrcOrders: visibleRawPrcOrders,
    allProcessLogs: visibleRawProcessLogs,
    allOutsourceChallans: visibleRawOutsourceChallans,
    allQcRecords: visibleRawQcRecords,
    allSalesDocs: visibleRawSalesDocs,
    allDispatchRecords: visibleRawDispatchRecords,
    allShiftAttendance: visibleRawShiftAttendance,
    allMachineDowntime: visibleRawMachineDowntime,
    teamMessages,
    financeVouchers,
    allFinanceVouchers: visibleRawFinanceVouchers,
    valveSerials,
    allValveSerials: visibleRawValveSerials,
    bomDefinitions,
    capaRecords,
    allCapaRecords: visibleRawCapaRecords,
    vendorRates,
    factoryExpenses,
    allFactoryExpenses: visibleRawFactoryExpenses,
    payrollRecords,
    gateAndAuditRecords,
    toolingAssets,
    qaComplianceRecords,
    crmServiceRecords,
    bankingComplianceRecords,
    ibrMtcs,
    ibrLogs,
    ibrMoves,
    ibrOrders,
    allSmartAlerts,
    smartAlerts,
    alertTriageMap,
    acknowledgeAlert,
    snoozeAlert,
    restoreAlert,
    restoreAllTriagedAlerts,
    approvePurchaseOrder,
    saveMrpRun,
    releaseMrpRun,
    createBulkPurchaseFromMrp,
    approveInboxItem,
    rejectInboxItem,
    loadEnterpriseDemoScenario,
    approveStockAudit,
    approveStockVerification,
    updateVoucherEInvoice,
    buildWorkspaceBackupJson,
    restoreWorkspaceBackupJson,
    clearWorkspaceForGoLive,
    executeFyCarryForward,
    saveCompanyInfo,
    saveDriveRelayConfig,
    saveValveSerialCounterConfig,
    reserveValveSerialSequence,
    universalStorageConfig,
    universalStorageSecrets,
    storageConnectionResults,
    testingStorageProfileId,
    switchingStorageProvider,
    storageLastDiagnostic,
    liveMirrorStatus,
    universalTransferProgress,
    offlineQueueItems,
    offlineQueueSyncing,
    migrationCheckpoint,
    migrationIntegrityReport,
    storageActivityFeed,
    clearStorageDiagnostic,
    retryLastStorageOperation,
    saveUniversalStorageSettings,
    testUniversalStorageConnection,
    activateDatabaseProvider,
    activateFileProvider,
    runTwoWayStorageSync,
    discardMigrationCheckpoint,
    confirmMigrationIntegritySafetyLock,
    flushOfflineStorageQueue,
    exportEncryptedStorageConfig,
    previewEncryptedStorageConfig,
    applyImportedStorageConfigBundle,
    uploadFileToActiveStorage,
    saveRecord,
    logAdminAudit,
    deleteRecord,
    reverseWorkflowRecord,
    deleteStoreTxnWithReversal,
    approveOrUpdateMember,
    isProtectedOwnerMember,
    saveUserPermissions,
    sendTeamMessage,
    deleteTeamMessage,
    seedConfigDefaults,
    saveCurrencyRatesBatch,
    seedAccountDefaults,
    seedItemMasterDefaults,
    seedUserMasterDefaults,
    seedSamplePurchaseOrders,
    seedStoreDefaults,
    seedProductionDefaults,
    adjustItemStock,
    applyItemStockDeltas,
    syncItemOperationalCounters,
    applyGrnToPurchaseOrder,
  };

  return (
    <ErpContext.Provider value={value}>
      <CompactActionMenuContext.Provider value={webAppSettings.compactActionMenu}>
        {children}
      </CompactActionMenuContext.Provider>
      <ConfirmDialog
        open={confirmState !== null}
        options={confirmState}
        onConfirm={() => {
          const active = confirmState;
          const needsPin =
            active?.tone === 'danger' &&
            webAppSettings.pinLockEnabled &&
            Boolean(webAppSettings.pinHash) &&
            webAppSettings.requirePinForDelete;
          if (needsPin && active) {
            setConfirmState(null);
            setPinVerifyState({
              title: 'Verify PIN to Proceed',
              description: `Enter your 4-digit security PIN to confirm '${active.title}'.`,
              action: () => {
                const resolver = confirmResolverRef.current;
                confirmResolverRef.current = null;
                if (resolver) resolver(true);
              },
            });
          } else {
            resolveConfirmDialog(true);
          }
        }}
        onCancel={() => resolveConfirmDialog(false)}
      />
      <VerifyPinModalWeb
        open={pinVerifyState !== null}
        title={pinVerifyState?.title || 'Verify Security PIN'}
        description={pinVerifyState?.description || 'Enter your current 4-digit PIN to continue.'}
        expectedPinHash={webAppSettings.pinHash}
        onCancel={() => {
          setPinVerifyState(null);
          if (confirmResolverRef.current) {
            const resolver = confirmResolverRef.current;
            confirmResolverRef.current = null;
            resolver(false);
          }
        }}
        onVerified={() => {
          const act = pinVerifyState?.action;
          setPinVerifyState(null);
          if (act) act();
        }}
        onReauthVerify={reauthenticateCurrentUser}
      />
    </ErpContext.Provider>
  );
};

export function useErp(): ErpContextValue {
  const ctx = useContext(ErpContext);
  if (!ctx) throw new Error('useErp must be used inside ErpProvider');
  return ctx;
}
