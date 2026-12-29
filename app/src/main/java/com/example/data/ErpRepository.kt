package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

enum class AccessStatus {
    LOADING,
    AUTHORIZED,
    PENDING_APPROVAL,
    ERROR
}

data class WorkspaceSession(
    val status: AccessStatus = AccessStatus.LOADING,
    val member: WorkspaceMember? = null,
    val workspace: WorkspaceMeta? = null,
    val isAdmin: Boolean = false,
    val errorMessage: String? = null
)

data class CollectionSyncError(
    val collectionName: String,
    val code: String,
    val message: String,
    val timestamp: String
)

class ErpRepository(
    private val defaultDb: FirebaseFirestore,
    private val databaseId: String = "ai-studio-android-gvplnexu-0c2161f7-7f86-4ec8-aa61-03b5102a4491"
) {
    init {
        // Explicitly enable persistent SQLite offline cache once at startup if Firestore hasn't started yet
        runCatching {
            defaultDb.firestoreSettings = firestoreSettings {
                setLocalCacheSettings(persistentCacheSettings {})
            }
        }
    }

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        context.applicationContext.getString(R.string.firestore_database_id)
    )

    private val activeDbFlow = MutableStateFlow<FirebaseFirestore?>(defaultDb)
    private val _activeProfileName = MutableStateFlow("PRIMARY")
    val activeProfileName: StateFlow<String> = _activeProfileName.asStateFlow()

    private val _activeDatabaseIdFlow = MutableStateFlow(CloudSyncParity.normalizeDatabaseId(databaseId))
    val activeDatabaseIdFlow: StateFlow<String> = _activeDatabaseIdFlow.asStateFlow()

    private val _activeProjectIdFlow = MutableStateFlow(defaultDb.app.options.projectId.orEmpty())
    val activeProjectIdFlow: StateFlow<String> = _activeProjectIdFlow.asStateFlow()

    private val _lastServerSyncAt = MutableStateFlow<String?>(null)
    val lastServerSyncAt: StateFlow<String?> = _lastServerSyncAt.asStateFlow()

    private val _syncErrorDetails = MutableStateFlow<Map<String, String>>(emptyMap())
    val syncErrorDetails: StateFlow<Map<String, String>> = _syncErrorDetails.asStateFlow()

    private val _syncErrorInfo = MutableStateFlow<Map<String, CollectionSyncError>>(emptyMap())
    val syncErrorInfo: StateFlow<Map<String, CollectionSyncError>> = _syncErrorInfo.asStateFlow()

    private val _reconnectTick = MutableStateFlow(0L)
    private val _unorderedSwitchTick = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val forceResyncMutex = Mutex()
    private val collectionsWithoutUpdatedAt = ConcurrentHashMap.newKeySet<String>()
    private val updatedAtProbeAttempted = ConcurrentHashMap.newKeySet<String>()

    private fun triggerCollectionUnorderedSwitch(collectionName: String) {
        _unorderedSwitchTick.update { curr ->
            curr + (collectionName to ((curr[collectionName] ?: 0L) + 1L))
        }
    }

    private val _streamEpoch = MutableStateFlow(0L)
    val streamEpoch: StateFlow<Long> = _streamEpoch.asStateFlow()

    private val _sanitizedDocCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val sanitizedDocCounts: StateFlow<Map<String, Int>> = _sanitizedDocCounts.asStateFlow()

    private val legacyPatchQueue = ConcurrentHashMap<String, QueuedLegacySchemaPatch>()
    private val _legacySchemaPatches = MutableStateFlow<List<QueuedLegacySchemaPatch>>(emptyList())
    val legacySchemaPatches: StateFlow<List<QueuedLegacySchemaPatch>> = _legacySchemaPatches.asStateFlow()

    private val _pendingWriteCollections = MutableStateFlow<Map<String, Int>>(emptyMap())
    val pendingWriteCollections: StateFlow<Map<String, Int>> = _pendingWriteCollections.asStateFlow()

    private val _fromCacheCollections = MutableStateFlow<Set<String>>(emptySet())
    val fromCacheCollections: StateFlow<Set<String>> = _fromCacheCollections.asStateFlow()

    private val _isForceSyncing = MutableStateFlow(false)
    val isForceSyncing: StateFlow<Boolean> = _isForceSyncing.asStateFlow()

    private val _savedDocumentEvents = MutableSharedFlow<Triple<String, String, Map<String, Any>>>(extraBufferCapacity = 32)
    val savedDocumentEvents: SharedFlow<Triple<String, String, Map<String, Any>>> = _savedDocumentEvents.asSharedFlow()

    private val _globalRollup = MutableStateFlow<ErpRollupRecord?>(null)
    val globalRollup: StateFlow<ErpRollupRecord?> = _globalRollup.asStateFlow()

    private val _collectionWindowMeta = MutableStateFlow<Map<String, CollectionWindowMeta>>(emptyMap())
    val collectionWindowMeta: StateFlow<Map<String, CollectionWindowMeta>> = _collectionWindowMeta.asStateFlow()

    private val _windowRevision = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val pagedHistoryByCollection = ConcurrentHashMap<String, List<Pair<String, Any>>>()
    private val cursorDocsByCollection = ConcurrentHashMap<String, DocumentSnapshot>()
    private val hasMoreByCollection = ConcurrentHashMap<String, Boolean>()
    private val loadingMoreCollections = ConcurrentHashMap.newKeySet<String>()
    private val searchingCloudCollections = ConcurrentHashMap.newKeySet<String>()
    private val cloudSearchQueryByCollection = ConcurrentHashMap<String, String>()
    private val serverExactCounts = ConcurrentHashMap<String, Long>()
    private val serverCountRequested = ConcurrentHashMap.newKeySet<String>()
    private val liveTailSizeByCollection = ConcurrentHashMap<String, Int>()
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cachedMemberUidsRef = AtomicReference<List<String>>(emptyList())
    @Volatile
    private var cachedMembersSyncedAtMs: Long = 0L

    @Volatile
    private var rollupDocExists = false

    private val db: FirebaseFirestore get() = activeDbFlow.value ?: defaultDb

    private fun updateCachedMemberUids(rawList: List<String>?, currentUid: String? = auth.currentUser?.uid) {
        val merged = (listOfNotNull(currentUid?.trim()?.takeIf { it.isNotBlank() }) + rawList.orEmpty())
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(95)
        if (merged.isNotEmpty()) {
            cachedMemberUidsRef.set(merged)
            cachedMembersSyncedAtMs = System.currentTimeMillis()
        }
    }

    fun getDatabaseId(): String = _activeDatabaseIdFlow.value
    fun getProjectId(): String = _activeProjectIdFlow.value
    fun isPrimaryCloudTarget(): Boolean =
        _activeProfileName.value == "PRIMARY" &&
            CloudSyncParity.isPrimaryTarget(_activeProjectIdFlow.value, _activeDatabaseIdFlow.value)
    fun getSignedInEmail(): String = auth.currentUser?.email.orEmpty()
    fun getActiveFirestore(): FirebaseFirestore = activeDbFlow.value ?: defaultDb
    fun getDefaultFirestore(): FirebaseFirestore = defaultDb

    private fun nowSyncTimestamp(): String =
        SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).format(Date())

    private fun clearHyperScaleCaches() {
        pagedHistoryByCollection.clear()
        cursorDocsByCollection.clear()
        hasMoreByCollection.clear()
        loadingMoreCollections.clear()
        searchingCloudCollections.clear()
        cloudSearchQueryByCollection.clear()
        serverExactCounts.clear()
        serverCountRequested.clear()
        liveTailSizeByCollection.clear()
        collectionsWithoutUpdatedAt.clear()
        updatedAtProbeAttempted.clear()
        legacyPatchQueue.clear()
        _legacySchemaPatches.value = emptyList()
        cachedMemberUidsRef.set(emptyList())
        cachedMembersSyncedAtMs = 0L
        rollupDocExists = false
        _globalRollup.value = null
        _collectionWindowMeta.value = emptyMap()
        _windowRevision.value = emptyMap()
    }

    private fun anyToJsonValue(raw: Any?): Any = when (raw) {
        null -> JSONObject.NULL
        is JSONObject, is JSONArray, is String, is Number, is Boolean -> raw
        is Map<*, *> -> JSONObject().apply {
            raw.forEach { (k, v) ->
                val keyStr = k?.toString()?.takeIf { it.isNotBlank() } ?: return@forEach
                put(keyStr, anyToJsonValue(v))
            }
        }
        is Iterable<*> -> JSONArray().apply {
            raw.forEach { put(anyToJsonValue(it)) }
        }
        else -> raw.toString()
    }

    private fun extractLegacySchemaPatch(
        collectionName: String,
        doc: DocumentSnapshot,
        supportsUpdatedAt: Boolean
    ): QueuedLegacySchemaPatch? {
        if (ErpDiagnostics.collectionToModuleKey(collectionName) == null) return null
        val raw = doc.data ?: return null
        val fields = mutableMapOf<String, Any>()
        val previousFields = mutableMapOf<String, Any>()
        val reasons = mutableListOf<String>()

        val needsUpdatedAt = supportsUpdatedAt && raw["updatedAt"] == null
        if (needsUpdatedAt) {
            reasons += "missing updatedAt"
        }

        when (collectionName) {
            "purchase_orders" -> {
                val rawFeas = raw["feasible"]
                if (rawFeas != null && (rawFeas !is String || rawFeas.trim() !in setOf("YES", "NO"))) {
                    val normalized = ErpDiagnostics.normalizeFeasibleStrict(rawFeas.toString())
                    fields["feasible"] = normalized
                    if (rawFeas is String || rawFeas is Boolean) {
                        previousFields["feasible"] = rawFeas
                    }
                    reasons += "normalized feasible=$normalized"
                }
            }
            "sales_docs", "dispatches" -> {
                val rawItems = raw["itemsJson"]
                if (rawItems is List<*>) {
                    fields["itemsJson"] = (anyToJsonValue(rawItems) as? JSONArray)?.toString() ?: "[]"
                    reasons += "serialized itemsJson list"
                }
                val rawCust = raw["customerName"]
                if (rawCust != null && rawCust !is String) {
                    val coerced = rawCust.toString().trim().ifBlank { "Customer" }.take(180)
                    fields["customerName"] = coerced
                    reasons += "coerced customerName"
                }
            }
            "qc_records" -> {
                val cat = raw["testCategory"]?.toString()?.trim()?.uppercase(Locale.US).orEmpty()
                if (cat == "FINAL_INSPECTION") {
                    if ((raw["qcModule"] as? String).isNullOrBlank()) {
                        fields["qcModule"] = "FINAL_PDI"
                        previousFields["qcModule"] = raw["qcModule"]?.toString().orEmpty()
                        reasons += "backfilled qcModule"
                    }
                    if ((raw["subStatus"] as? String).isNullOrBlank()) {
                        fields["subStatus"] = "COMPLETED"
                        previousFields["subStatus"] = raw["subStatus"]?.toString().orEmpty()
                        reasons += "backfilled subStatus"
                    }
                }
            }
            "ibr_mtcs" -> {
                val rawNo = raw["no"]
                if (rawNo != null && rawNo !is String) {
                    fields["no"] = rawNo.toString().trim().ifBlank { doc.id.take(24) }
                    reasons += "coerced MTC no"
                }
            }
            "ibr_logs" -> {
                val rawClient = raw["clientName"]
                if (rawClient != null && rawClient !is String) {
                    fields["clientName"] = rawClient.toString().trim().ifBlank { "Client" }
                    reasons += "coerced clientName"
                }
            }
        }

        if (reasons.isEmpty()) return null
        val docRef = (raw["docNo"] ?: raw["prcNo"] ?: raw["reportNo"] ?: raw["dispatchNo"]
            ?: raw["challanNo"] ?: raw["voucherNo"] ?: raw["itemCode"] ?: raw["itemName"]
            ?: raw["companyName"] ?: raw["no"] ?: doc.id).toString().ifBlank { doc.id }.take(64)
        return QueuedLegacySchemaPatch(
            key = "$collectionName::${doc.id}",
            collectionName = collectionName,
            docId = doc.id,
            docRef = docRef,
            fields = ErpDiagnostics.sanitizePatchFields(fields),
            previousFields = ErpDiagnostics.sanitizePatchFields(previousFields),
            needsUpdatedAt = needsUpdatedAt,
            reason = reasons.joinToString(", ")
        )
    }

    fun clearLegacyPatches(patches: List<DiagnosticPatch>) {
        if (patches.isEmpty()) return
        var changed = false
        patches.forEach { p ->
            if (legacyPatchQueue.remove("${p.collectionName}::${p.docId}") != null) {
                changed = true
            }
        }
        if (changed) {
            _legacySchemaPatches.value = legacyPatchQueue.values.toList()
        }
    }

    private fun recordCollectionError(collectionName: String, error: Throwable) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val codeName = fsError?.code?.name ?: error.javaClass.simpleName
        val fallbackMsg = if (fsError != null) {
            fsError.localizedMessage ?: "Cloud sync error"
        } else {
            DashboardMetrics.formatThrowableHint(error, "Cloud sync error")
        }
        val formatted = formatCloudError(
            error = fsError ?: error,
            fallback = fallbackMsg,
            collectionName = collectionName
        )
        _syncErrorDetails.value = _syncErrorDetails.value + (collectionName to formatted)
        _syncErrorInfo.value = _syncErrorInfo.value + (
            collectionName to CollectionSyncError(
                collectionName = collectionName,
                code = codeName,
                message = formatted,
                timestamp = nowSyncTimestamp()
            )
            )
    }

    private fun clearCollectionError(collectionName: String) {
        if (collectionName in _syncErrorDetails.value) {
            _syncErrorDetails.value = _syncErrorDetails.value - collectionName
        }
        if (collectionName in _syncErrorInfo.value) {
            _syncErrorInfo.value = _syncErrorInfo.value - collectionName
        }
    }

    fun nudgeReconnect() {
        _reconnectTick.value = _reconnectTick.value + 1L
    }

    fun switchFirestore(
        target: FirebaseFirestore,
        profileName: String = "CUSTOM_BACKUP",
        targetDatabaseId: String = "(default)"
    ) {
        _activeProfileName.value = profileName
        _activeDatabaseIdFlow.value = CloudSyncParity.normalizeDatabaseId(targetDatabaseId)
        _activeProjectIdFlow.value = target.app.options.projectId.orEmpty()
        _syncErrorDetails.value = emptyMap()
        _syncErrorInfo.value = emptyMap()
        _fromCacheCollections.value = emptySet()
        _pendingWriteCollections.value = emptyMap()
        clearHyperScaleCaches()
        activeDbFlow.value = target
        _streamEpoch.value = _streamEpoch.value + 1L
    }

    fun resetToDefaultFirestore() {
        _activeProfileName.value = "PRIMARY"
        _activeDatabaseIdFlow.value = CloudSyncParity.normalizeDatabaseId(databaseId)
        _activeProjectIdFlow.value = defaultDb.app.options.projectId.orEmpty()
        _syncErrorDetails.value = emptyMap()
        _syncErrorInfo.value = emptyMap()
        _fromCacheCollections.value = emptySet()
        _pendingWriteCollections.value = emptyMap()
        clearHyperScaleCaches()
        activeDbFlow.value = defaultDb
        _streamEpoch.value = _streamEpoch.value + 1L
    }

    private val auth = Firebase.auth
    private val workspaceRef get() = db.collection("workspaces").document(ErpConstants.WORKSPACE_ID)

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun isBootstrappedAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified && user.email.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
    }

    /**
     * Initializes or verifies the current Google user's membership in the shared GVPL workspace.
     * Bootstrapped admin automatically provisions the workspace & admin role.
     * Non-admin staff create a pending inactive request until approved by an admin.
     */
    suspend fun ensureWorkspaceSession(): Result<WorkspaceSession> {
        val wsPath = "workspaces/${ErpConstants.WORKSPACE_ID}"
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("Not authenticated"))
            val uid = user.uid
            val email = user.email.orEmpty().ifBlank { "$uid@gvpl.local" }
            val name = user.displayName.orEmpty().ifBlank { email.substringBefore("@") }

            val nowSeen = java.text.SimpleDateFormat("dd-MM HH:mm", java.util.Locale.US).format(java.util.Date())
            val memberRef = workspaceRef.collection("members").document(uid)
            val isBootstrap = isBootstrappedAdmin()

            if (isBootstrap) {
                val wsSnap = workspaceRef.get().await()
                val currentMembers = if (wsSnap.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    ((wsSnap.get("memberUids") as? List<String>) ?: emptyList())
                        .plus(uid).distinct()
                } else {
                    listOf(uid)
                }

                if (!wsSnap.exists()) {
                    workspaceRef.set(
                        mapOf(
                            "name" to "Ghanshyam Valves Private Limited",
                            "companyCode" to "GVPL",
                            "financialYear" to FinancialYearHelper.computeIndianFy(),
                            "ownerUid" to uid,
                            "memberUids" to currentMembers,
                            "seeded" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (!((wsSnap.get("memberUids") as? List<*>)?.contains(uid) == true)) {
                    workspaceRef.update(
                        mapOf(
                            "memberUids" to currentMembers,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }

                val memSnap = memberRef.get().await()
                val fullPerms = ErpConstants.PERMISSION_MODULES.associateWith { "RWMDA" }
                if (!memSnap.exists()) {
                    memberRef.set(
                        mapOf(
                            "uid" to uid,
                            "empCode" to "GVPL-ADMIN",
                            "displayName" to name,
                            "email" to email,
                            "role" to "admin",
                            "department" to "Administration",
                            "designation" to "Managing Director",
                            "active" to true,
                            "online" to true,
                            "lastSeenText" to nowSeen,
                            "permissions" to fullPerms,
                            "memberUids" to currentMembers,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    runCatching {
                        memberRef.update(
                            mapOf(
                                "online" to true,
                                "lastSeenText" to nowSeen,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }

                val freshWs = ErpSnapshotMappers.workspaceMeta(workspaceRef.get().await())
                val freshMember = ErpSnapshotMappers.workspaceMember(memberRef.get().await())
                updateCachedMemberUids(freshWs.memberUids, uid)

                return Result.success(
                    WorkspaceSession(
                        status = AccessStatus.AUTHORIZED,
                        member = freshMember,
                        workspace = freshWs,
                        isAdmin = true
                    )
                )
            }

            // Standard staff member path
            val memSnap = memberRef.get().await()
            if (!memSnap.exists()) {
                memberRef.set(
                    mapOf(
                        "uid" to uid,
                        "empCode" to "PENDING",
                        "displayName" to name,
                        "email" to email,
                        "role" to "pending",
                        "department" to "Unassigned",
                        "designation" to "Pending Approval",
                        "active" to false,
                        "online" to true,
                        "lastSeenText" to nowSeen,
                        "permissions" to emptyMap<String, String>(),
                        "memberUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                return Result.success(
                    WorkspaceSession(
                        status = AccessStatus.PENDING_APPROVAL,
                        member = WorkspaceMember(
                            uid = uid,
                            displayName = name,
                            email = email,
                            role = "pending",
                            active = false,
                            online = true,
                            lastSeenText = nowSeen
                        ),
                        isAdmin = false
                    )
                )
            }

            val member = ErpSnapshotMappers.workspaceMember(memSnap)
            runCatching {
                memberRef.update(
                    mapOf(
                        "online" to true,
                        "lastSeenText" to nowSeen,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (!member.active || member.role == "pending") {
                return Result.success(
                    WorkspaceSession(
                        status = AccessStatus.PENDING_APPROVAL,
                        member = member,
                        isAdmin = false
                    )
                )
            }

            val wsMeta = ErpSnapshotMappers.workspaceMeta(workspaceRef.get().await())
            updateCachedMemberUids(wsMeta.memberUids, uid)
            Result.success(
                WorkspaceSession(
                    status = AccessStatus.AUTHORIZED,
                    member = member.copy(online = true, lastSeenText = nowSeen),
                    workspace = wsMeta,
                    isAdmin = member.role == "admin"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, wsPath)
            Result.failure(e)
        }
    }

    private fun <T : Any> decodeCollectionDoc(
        collectionName: String,
        clazz: Class<T>,
        doc: DocumentSnapshot
    ): Pair<T?, Boolean> {
        var hadIssue = false
        val model: T? = try {
            val raw = doc.data
            if (raw != null) {
                when (clazz) {
                    DispatchRecord::class.java,
                    SalesDocRecord::class.java -> {
                        if (raw["customerName"] == null || raw["customerName"] !is String || raw["itemsJson"] is List<*>) {
                            hadIssue = true
                        }
                    }
                    IbrMtcRecord::class.java -> {
                        if (raw["no"] == null || raw["no"] !is String) {
                            hadIssue = true
                        }
                    }
                    IbrLogRecord::class.java -> {
                        if (raw["clientName"] == null || raw["clientName"] !is String) {
                            hadIssue = true
                        }
                    }
                    PurchaseDocRecord::class.java -> {
                        val rawFeas = raw["feasible"]
                        if (rawFeas != null && (rawFeas !is String || rawFeas.trim() !in setOf("YES", "NO", ""))) {
                            hadIssue = true
                        }
                    }
                }
            }
            ErpSnapshotMappers.decodeByClass(clazz, doc)
        } catch (e: RuntimeException) {
            hadIssue = true
            android.util.Log.w(
                "ErpRepository",
                "Skipped malformed doc ${doc.id} in $collectionName: ${e.localizedMessage}"
            )
            null
        }
        return model to hadIssue
    }

    private fun refreshCollectionWindowMeta(collectionName: String, loadedSize: Int, memoryCapped: Boolean) {
        val liveLen = liveTailSizeByCollection[collectionName] ?: loadedSize
        val pagedLen = pagedHistoryByCollection[collectionName]?.size ?: 0
        val exact = serverExactCounts[collectionName]
        val total = HyperScaleEngine.effectiveTotalCount(
            collectionName = collectionName,
            loadedCount = loadedSize,
            rollup = _globalRollup.value,
            serverExactCount = exact
        )
        val meta = CollectionWindowMeta(
            collectionName = collectionName,
            liveLoadedCount = liveLen,
            pagedExtraCount = pagedLen,
            totalServerCount = total,
            hasMore = hasMoreByCollection[collectionName] == true,
            isLoadingMore = loadingMoreCollections.contains(collectionName),
            isSearchingCloud = searchingCloudCollections.contains(collectionName),
            cloudSearchQuery = cloudSearchQueryByCollection[collectionName].orEmpty(),
            memoryCapped = memoryCapped,
            lastCursorDoc = cursorDocsByCollection[collectionName]
        )
        _collectionWindowMeta.value = _collectionWindowMeta.value + (collectionName to meta)
    }

    private fun bumpWindowRevision(collectionName: String) {
        val curr = _windowRevision.value
        _windowRevision.value = curr + (collectionName to ((curr[collectionName] ?: 0L) + 1L))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeGlobalRollup(): Flow<ErpRollupRecord?> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            requireUserId()
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection("erp_rollups").document("global_counters")
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { snap ->
                        if (snap.exists()) {
                            rollupDocExists = true
                            val r = ErpRollupRecord.fromSnapshot(snap)
                            _globalRollup.value = r
                            r
                        } else {
                            rollupDocExists = false
                            _globalRollup.value = null
                            null
                        }
                    }
                    .catch {
                        emit(null)
                    }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T : Any> observeScopedCollection(
        collectionName: String,
        clazz: Class<T>
    ): Flow<List<T>> = combine(
        activeDbFlow,
        _reconnectTick,
        _unorderedSwitchTick.map { it[collectionName] ?: 0L }.distinctUntilChanged()
    ) { currentDb, _, _ -> currentDb }
        .flatMapLatest { currentDb ->
            if (currentDb == null) return@flatMapLatest emptyFlow()
            flow {
                val uid = requireUserId()
                val path = "workspaces/${ErpConstants.WORKSPACE_ID}/$collectionName"
                val winLimit = HyperScaleLimits.liveWindowLimitFor(collectionName).toLong()
                val colRef = currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection(collectionName)
                val revFlow = _windowRevision.map { it[collectionName] ?: 0L }.distinctUntilChanged()

                var retryDelayMs = 2000L
                while (auth.currentUser?.uid == uid) {
                    val useOrderBy = HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt(
                        collectionName,
                        hasWhereClause = false
                    ) && !collectionsWithoutUpdatedAt.contains(collectionName)
                    val colQuery: Query = if (useOrderBy) {
                        colRef.orderBy("updatedAt", Query.Direction.DESCENDING).limit(winLimit)
                    } else {
                        colRef.limit(winLimit)
                    }

                    var shouldSwitchToUnordered = false
                    var encounteredError: Throwable? = null
                    try {
                        emitAll(
                            combine(colQuery.snapshots(MetadataChanges.INCLUDE), revFlow) { snap, _ ->
                                val pendingDocs = snap.documents.count { it.metadata.hasPendingWrites() }
                                val pendingForCol = if (pendingDocs > 0) pendingDocs else if (snap.metadata.hasPendingWrites()) 1 else 0
                                val currPending = _pendingWriteCollections.value
                                if (pendingForCol == 0 && collectionName in currPending) {
                                    _pendingWriteCollections.value = currPending - collectionName
                                } else if (pendingForCol > 0 && currPending[collectionName] != pendingForCol) {
                                    _pendingWriteCollections.value = currPending + (collectionName to pendingForCol)
                                }
                                val isFromCache = snap.metadata.isFromCache
                                val currCache = _fromCacheCollections.value
                                if (isFromCache && collectionName !in currCache) {
                                    _fromCacheCollections.value = currCache + collectionName
                                } else if (!isFromCache && collectionName in currCache) {
                                    _fromCacheCollections.value = currCache - collectionName
                                }
                                // Detect legacy or mixed collections where documents lack updatedAt (Firestore orderBy omits them silently)
                                if (useOrderBy && !isFromCache && updatedAtProbeAttempted.add(collectionName)) {
                                    if (snap.documents.isEmpty()) {
                                        val probe = runCatching { colRef.limit(1).get().await() }.getOrNull()
                                        if (probe != null && !probe.isEmpty) {
                                            if (collectionsWithoutUpdatedAt.add(collectionName)) {
                                                triggerCollectionUnorderedSwitch(collectionName)
                                            }
                                        }
                                    } else if (snap.documents.size < winLimit) {
                                        serverCountRequested.add(collectionName)
                                        val agg = runCatching {
                                            colRef.count().get(AggregateSource.SERVER).await()
                                        }.getOrNull()
                                        if (agg != null) {
                                            serverExactCounts[collectionName] = agg.count
                                            if (agg.count > snap.documents.size) {
                                                if (collectionsWithoutUpdatedAt.add(collectionName)) {
                                                    triggerCollectionUnorderedSwitch(collectionName)
                                                }
                                            }
                                        }
                                    }
                                }

                                val supportsUpdatedAt = HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt(
                                    collectionName,
                                    hasWhereClause = false
                                )
                                var badCount = 0
                                var legacyChanged = false
                                val seenDocIds = HashSet<String>(snap.documents.size)
                                val livePairs = snap.documents.mapNotNull { doc ->
                                    seenDocIds.add(doc.id)
                                    val (model, bad) = decodeCollectionDoc(collectionName, clazz, doc)
                                    if (bad) badCount += 1
                                    val patchKey = "$collectionName::${doc.id}"
                                    val queuedPatch = extractLegacySchemaPatch(collectionName, doc, supportsUpdatedAt)
                                    if (queuedPatch != null) {
                                        val prev = legacyPatchQueue[patchKey]
                                        if (prev != queuedPatch) {
                                            legacyPatchQueue[patchKey] = queuedPatch
                                            legacyChanged = true
                                        }
                                    } else if (legacyPatchQueue.remove(patchKey) != null) {
                                        legacyChanged = true
                                    }
                                    model?.let { doc.id to it }
                                }
                                if (collectionName == "members") {
                                    val activeMemberIds = livePairs.mapNotNull { (_, m) ->
                                        (m as? WorkspaceMember)?.takeIf { it.active }?.let { mbr ->
                                            mbr.uid.ifBlank { mbr.id }
                                        }
                                    }
                                    if (activeMemberIds.isNotEmpty()) {
                                        updateCachedMemberUids(activeMemberIds)
                                    }
                                }
                                val colPrefix = "$collectionName::"
                                val staleKeys = legacyPatchQueue.keys.filter { it.startsWith(colPrefix) && it.removePrefix(colPrefix) !in seenDocIds }
                                staleKeys.forEach { k ->
                                    if (legacyPatchQueue.remove(k) != null) legacyChanged = true
                                }
                                if (legacyChanged) {
                                    _legacySchemaPatches.value = legacyPatchQueue.values.toList()
                                }
                                liveTailSizeByCollection[collectionName] = livePairs.size
                                val existingPaged = pagedHistoryByCollection[collectionName].orEmpty()
                                if (existingPaged.isEmpty()) {
                                    DashboardMetrics.putOrRemove(
                                        cursorDocsByCollection,
                                        collectionName,
                                        snap.documents.lastOrNull()
                                    )
                                    hasMoreByCollection[collectionName] = snap.documents.size >= winLimit
                                }

                                if (snap.documents.size >= winLimit && serverCountRequested.add(collectionName)) {
                                    runCatching {
                                        val agg = colRef.count().get(AggregateSource.SERVER).await()
                                        serverExactCounts[collectionName] = agg.count
                                    }
                                }

                                val currMap = _sanitizedDocCounts.value
                                if (badCount == 0 && collectionName in currMap) {
                                    _sanitizedDocCounts.value = currMap - collectionName
                                } else if (badCount > 0 && currMap[collectionName] != badCount) {
                                    _sanitizedDocCounts.value = currMap + (collectionName to badCount)
                                }

                                @Suppress("UNCHECKED_CAST")
                                val pagedTyped = existingPaged.mapNotNull { (id, rawObj) ->
                                    if (clazz.isInstance(rawObj)) id to (rawObj as T) else null
                                }
                                val (mergedPairs, capped) = HyperScaleEngine.mergeBoundedWindow(
                                    liveTail = livePairs,
                                    pagedHistory = pagedTyped,
                                    idOf = { it.first },
                                    maxInMemory = HyperScaleLimits.MAX_IN_MEMORY_ROWS_PER_COLLECTION
                                )
                                refreshCollectionWindowMeta(collectionName, mergedPairs.size, capped)
                                if (!isFromCache && pendingForCol == 0) {
                                    _lastServerSyncAt.value = nowSyncTimestamp()
                                    clearCollectionError(collectionName)
                                    retryDelayMs = 2000L
                                }
                                mergedPairs.map { it.second }
                            }
                                .flowOn(Dispatchers.Default)
                                .catch { error ->
                                    val fsError = generateSequence(error) { it.cause }
                                        .filterIsInstance<FirebaseFirestoreException>()
                                        .firstOrNull()
                                    if (fsError == null && error is CancellationException) throw error
                                    encounteredError = fsError ?: error
                                    val toLog = fsError ?: (error as? Exception)
                                    if (toLog != null && auth.currentUser?.uid == uid) {
                                        recordCollectionError(collectionName, toLog)
                                        handleFirestoreError(toLog, OperationType.LIST, path)
                                    }
                                }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        encounteredError = e
                        if (auth.currentUser?.uid == uid) {
                            recordCollectionError(collectionName, e)
                            handleFirestoreError(e, OperationType.LIST, path)
                        }
                    }

                    if (shouldSwitchToUnordered || collectionsWithoutUpdatedAt.contains(collectionName)) {
                        continue
                    }
                    if (encounteredError != null && auth.currentUser?.uid == uid) {
                        // Exponential backoff without wiping the last valid emitted list
                        delay(retryDelayMs)
                        retryDelayMs = (retryDelayMs * 2L).coerceAtMost(30_000L)
                        continue
                    }
                    break
                }
            }
        }

    suspend fun <T : Any> loadMoreCollection(collectionName: String, clazz: Class<T>): Result<Int> {
        val cursor = cursorDocsByCollection[collectionName] ?: return Result.success(0)
        if (!loadingMoreCollections.add(collectionName)) return Result.success(0)
        refreshCollectionWindowMeta(
            collectionName,
            liveTailSizeByCollection[collectionName] ?: 0,
            false
        )
        return try {
            requireUserId()
            val currentDb = activeDbFlow.value ?: defaultDb
            val colRef = currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                .collection(collectionName)
            val pageSize = HyperScaleLimits.PAGE_SIZE.toLong()
            val useOrderBy = HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt(collectionName, hasWhereClause = false) &&
                !collectionsWithoutUpdatedAt.contains(collectionName)
            val pageQuery = if (useOrderBy) {
                colRef.orderBy("updatedAt", Query.Direction.DESCENDING).startAfter(cursor).limit(pageSize)
            } else {
                colRef.startAfter(cursor).limit(pageSize)
            }
            val snap = withContext(Dispatchers.IO) { pageQuery.get().await() }
            val nextPairs = withContext(Dispatchers.Default) {
                snap.documents.mapNotNull { doc ->
                    val (model, _) = decodeCollectionDoc(collectionName, clazz, doc)
                    model?.let { doc.id to (it as Any) }
                }
            }
            val prev = pagedHistoryByCollection[collectionName].orEmpty()
            pagedHistoryByCollection[collectionName] = prev + nextPairs
            DashboardMetrics.putOrRemove(
                cursorDocsByCollection,
                collectionName,
                snap.documents.lastOrNull()
            )
            hasMoreByCollection[collectionName] = snap.documents.size >= pageSize
            loadingMoreCollections.remove(collectionName)
            bumpWindowRevision(collectionName)
            Result.success(nextPairs.size)
        } catch (e: CancellationException) {
            loadingMoreCollections.remove(collectionName)
            throw e
        } catch (e: Exception) {
            loadingMoreCollections.remove(collectionName)
            refreshCollectionWindowMeta(
                collectionName,
                liveTailSizeByCollection[collectionName] ?: 0,
                false
            )
            Result.failure(e)
        }
    }

    suspend fun <T : Any> searchCollectionHistory(
        collectionName: String,
        clazz: Class<T>,
        queryText: String
    ): Result<List<T>> {
        val term = queryText.trim()
        if (term.isBlank()) return Result.success(emptyList())
        if (!searchingCloudCollections.add(collectionName)) return Result.success(emptyList())
        cloudSearchQueryByCollection[collectionName] = term
        refreshCollectionWindowMeta(collectionName, liveTailSizeByCollection[collectionName] ?: 0, false)
        return try {
            requireUserId()
            val currentDb = activeDbFlow.value ?: defaultDb
            val colRef = currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                .collection(collectionName)
            val fields = listOf(
                "docNo", "voucherNo", "prcNo", "itemCode", "itemName",
                "partyName", "companyName", "dispatchNo", "reportNo", "mtcNo", "empCode", "logNo"
            )
            val variants = linkedSetOf(term, term.uppercase(Locale.US))
            val searchLimit = HyperScaleLimits.CLOUD_SEARCH_LIMIT.toLong()
            val foundPairs = linkedMapOf<String, T>()
            withContext(Dispatchers.IO) {
                for (field in fields) {
                    for (variant in variants) {
                        val snap = runCatching {
                            colRef.whereGreaterThanOrEqualTo(field, variant)
                                .whereLessThanOrEqualTo(field, "$variant\uf8ff")
                                .limit(searchLimit)
                                .get()
                                .await()
                        }.getOrNull() ?: continue
                        for (doc in snap.documents) {
                            if (doc.id !in foundPairs) {
                                val (model, _) = decodeCollectionDoc(collectionName, clazz, doc)
                                if (model != null) foundPairs[doc.id] = model
                            }
                        }
                    }
                }
            }
            if (foundPairs.isNotEmpty()) {
                val asAny = foundPairs.entries.map { it.key to (it.value as Any) }
                val prev = pagedHistoryByCollection[collectionName].orEmpty()
                pagedHistoryByCollection[collectionName] = asAny + prev
                bumpWindowRevision(collectionName)
            }
            searchingCloudCollections.remove(collectionName)
            refreshCollectionWindowMeta(collectionName, liveTailSizeByCollection[collectionName] ?: 0, false)
            Result.success(foundPairs.values.toList())
        } catch (e: CancellationException) {
            searchingCloudCollections.remove(collectionName)
            throw e
        } catch (e: Exception) {
            searchingCloudCollections.remove(collectionName)
            refreshCollectionWindowMeta(collectionName, liveTailSizeByCollection[collectionName] ?: 0, false)
            Result.failure(e)
        }
    }

    private fun scheduleGlobalRollupCounter(
        uid: String,
        members: List<String>,
        collectionName: String,
        delta: Long
    ) {
        if (delta == 0L || collectionName == "erp_rollups") return
        repoScope.launch {
            bumpGlobalRollupCounter(uid, members, collectionName, delta)
        }
    }

    private suspend fun bumpGlobalRollupCounter(
        uid: String,
        members: List<String>,
        collectionName: String,
        delta: Long
    ) {
        if (delta == 0L || collectionName == "erp_rollups") return
        runCatching {
            val rollupRef = workspaceRef.collection("erp_rollups").document("global_counters")
            val safeMembers = members.ifEmpty { listOf(uid) }
            if (rollupDocExists) {
                rollupRef.update(
                    mapOf(
                        "rollupScope" to "GLOBAL",
                        "counts.$collectionName" to FieldValue.increment(delta),
                        "memberUids" to safeMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                rollupRef.set(
                    mapOf(
                        "rollupScope" to "GLOBAL",
                        "counts" to mapOf(collectionName to delta.coerceAtLeast(0L)),
                        "memberUids" to safeMembers,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
                rollupDocExists = true
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMyMemberDoc(): Flow<WorkspaceMember?> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}/members/$uid"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection("members").document(uid).snapshots(MetadataChanges.INCLUDE)
                    .map { snap -> if (snap.exists()) ErpSnapshotMappers.workspaceMember(snap) else null }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        emit(null)
                    }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeWorkspaceMeta(): Flow<WorkspaceMeta?> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID).snapshots(MetadataChanges.INCLUDE)
                    .map { snap ->
                        if (snap.exists()) {
                            ErpSnapshotMappers.workspaceMeta(snap).also { meta ->
                                if (meta.memberUids.isNotEmpty()) {
                                    updateCachedMemberUids(meta.memberUids, uid)
                                }
                            }
                        } else null
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        throw error
                    }
            )
        }
    }

    fun observeCompanyInfo(): Flow<List<CompanyInfo>> = observeScopedCollection("company_info", CompanyInfo::class.java)
    fun observeConfigMasters(): Flow<List<ConfigMasterRecord>> = observeScopedCollection("config_masters", ConfigMasterRecord::class.java)
    fun observeEmployees(): Flow<List<EmployeeRecord>> = observeScopedCollection("employees", EmployeeRecord::class.java)
    fun observeMembers(): Flow<List<WorkspaceMember>> = observeScopedCollection("members", WorkspaceMember::class.java)
    fun observeParties(): Flow<List<PartyRecord>> = observeScopedCollection("parties", PartyRecord::class.java)
    fun observeItems(): Flow<List<ItemRecord>> = observeScopedCollection("items", ItemRecord::class.java)
    fun observePurchaseDocs(): Flow<List<PurchaseDocRecord>> = observeScopedCollection("purchase_orders", PurchaseDocRecord::class.java)
    fun observeStoreTxns(): Flow<List<StoreTxnRecord>> = observeScopedCollection("store_transactions", StoreTxnRecord::class.java)
    fun observePrcs(): Flow<List<PrcRecord>> = observeScopedCollection("prcs", PrcRecord::class.java)
    fun observeProcessLogs(): Flow<List<ProcessLogRecord>> = observeScopedCollection("process_logs", ProcessLogRecord::class.java)
    fun observeOutsourceChallans(): Flow<List<OutsourceChallanRecord>> = observeScopedCollection("outsource_challans", OutsourceChallanRecord::class.java)
    fun observeQcRecords(): Flow<List<QcRecord>> = observeScopedCollection("qc_records", QcRecord::class.java)
    fun observeSalesDocs(): Flow<List<SalesDocRecord>> = observeScopedCollection("sales_docs", SalesDocRecord::class.java)
    fun observeDispatches(): Flow<List<DispatchRecord>> = observeScopedCollection("dispatches", DispatchRecord::class.java)
    fun observeShiftAttendance(): Flow<List<ShiftAttendanceRecord>> = observeScopedCollection("shift_attendance", ShiftAttendanceRecord::class.java)
    fun observeMachineDowntime(): Flow<List<MachineDowntimeRecord>> = observeScopedCollection("machine_downtime", MachineDowntimeRecord::class.java)
    fun observeAuditLogs(): Flow<List<AuditLogRecord>> = observeScopedCollection("audit_logs", AuditLogRecord::class.java)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTeamMessages(isAdmin: Boolean = false, myUid: String? = null): Flow<List<TeamMessageRecord>> =
        when {
            isAdmin -> observeScopedCollection("team_messages", TeamMessageRecord::class.java)
            myUid.isNullOrBlank() -> emptyFlow()
            else -> activeDbFlow.flatMapLatest { currentDb ->
                if (currentDb == null) return@flatMapLatest emptyFlow()
                flow {
                    val uid = requireUserId()
                    val targetUid = myUid.trim()
                    val colRef = currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                        .collection("team_messages")

                    fun observeBranch(query: com.google.firebase.firestore.Query): Flow<Pair<List<TeamMessageRecord>, Boolean>> =
                        query.snapshots(MetadataChanges.INCLUDE)
                            .map { snap ->
                                val list = snap.documents.mapNotNull { doc ->
                                    decodeCollectionDoc("team_messages", TeamMessageRecord::class.java, doc).first
                                }
                                list to snap.metadata.isFromCache
                            }
                            .catch { error ->
                                val fsError = generateSequence(error) { it.cause }
                                    .filterIsInstance<FirebaseFirestoreException>()
                                    .firstOrNull()
                                if (fsError == null && error is CancellationException) throw error
                                if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && auth.currentUser?.uid == uid) {
                                    _syncErrorDetails.value = _syncErrorDetails.value + (
                                        "team_messages" to formatCloudError(
                                            fsError,
                                            "Team Chat access denied. Ask Admin to check your access.",
                                            collectionName = "team_messages"
                                        )
                                        )
                                    emit(emptyList<TeamMessageRecord>() to false)
                                } else {
                                    val toLog = fsError ?: (error as? Exception)
                                    if (toLog != null && auth.currentUser?.uid == uid) {
                                        _syncErrorDetails.value = _syncErrorDetails.value + (
                                            "team_messages" to formatCloudError(
                                                toLog,
                                                toLog.localizedMessage ?: "Chat stream error",
                                                collectionName = "team_messages"
                                            )
                                            )
                                        handleFirestoreError(toLog, OperationType.LIST, "workspaces/${ErpConstants.WORKSPACE_ID}/team_messages")
                                    }
                                    emit(emptyList<TeamMessageRecord>() to false)
                                }
                            }

                    val chatWindowLimit = HyperScaleLimits.LIVE_WINDOW_LOGS.toLong()
                    val groupFlow = observeBranch(colRef.whereIn("channel", TeamChatEngine.GROUP_CHANNEL_CODES).limit(chatWindowLimit))
                    val sentFlow = observeBranch(colRef.whereEqualTo("senderUid", targetUid).limit(chatWindowLimit))
                    val receivedFlow = observeBranch(colRef.whereEqualTo("recipientUid", targetUid).limit(chatWindowLimit))

                    emitAll(
                        combine(groupFlow, sentFlow, receivedFlow) { grp, snt, rcv ->
                            val anyFromCache = grp.second || snt.second || rcv.second
                            val currCache = _fromCacheCollections.value
                            if (anyFromCache && "team_messages" !in currCache) {
                                _fromCacheCollections.value = currCache + "team_messages"
                            } else if (!anyFromCache && "team_messages" in currCache) {
                                _fromCacheCollections.value = currCache - "team_messages"
                            }
                            if (!anyFromCache && "team_messages" in _syncErrorDetails.value) {
                                _syncErrorDetails.value = _syncErrorDetails.value - "team_messages"
                            }
                            val merged = LinkedHashMap<String, TeamMessageRecord>()
                            (grp.first + snt.first + rcv.first).forEach { msg ->
                                val key = msg.id.ifBlank { "${msg.senderUid}_${msg.recipientUid}_${msg.sentTimeText}_${msg.messageText.hashCode()}" }
                                merged[key] = msg
                            }
                            TeamChatEngine.sortMessages(merged.values.toList())
                        }
                    )
                }
            }
        }

    private fun chatReadPrefs() = runCatching {
        defaultDb.app.applicationContext.getSharedPreferences("gvpl_chat_read_prefs_v1", Context.MODE_PRIVATE)
    }.getOrNull()

    fun loadChatReadMap(uid: String): Map<String, Long> {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return emptyMap()
        val raw = chatReadPrefs()?.getString("read_$cleanUid", null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (v > 0L) result[k] = v
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun saveChatReadMap(uid: String, readMap: Map<String, Long>) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        runCatching {
            val obj = JSONObject()
            readMap.forEach { (k, v) -> if (v > 0L) obj.put(k, v) }
            chatReadPrefs()?.edit()?.putString("read_$cleanUid", obj.toString())?.apply()
        }
    }

    private fun alertTriagePrefs() = runCatching {
        defaultDb.app.applicationContext.getSharedPreferences("gvpl_alert_triage_prefs_v1", Context.MODE_PRIVATE)
    }.getOrNull()

    fun loadAlertTriageMap(uid: String): Map<String, AlertTriageEntry> {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return emptyMap()
        val raw = alertTriagePrefs()?.getString("triage_$cleanUid", null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, AlertTriageEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val entry = obj.optJSONObject(k) ?: continue
                val mode = entry.optString("mode", "ACK")
                val until = entry.optLong("untilMillis", Long.MAX_VALUE)
                result[k] = AlertTriageEntry(mode = mode, untilMillis = until)
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun saveAlertTriageMap(uid: String, triageMap: Map<String, AlertTriageEntry>) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        runCatching {
            val obj = JSONObject()
            triageMap.forEach { (k, v) ->
                val inner = JSONObject()
                    .put("mode", v.mode)
                    .put("untilMillis", v.untilMillis)
                obj.put(k, inner)
            }
            alertTriagePrefs()?.edit()?.putString("triage_$cleanUid", obj.toString())?.apply()
        }
    }

    private fun autoFixUndoPrefs() = runCatching {
        defaultDb.app.applicationContext.getSharedPreferences("gvpl_autofix_undo_v1", Context.MODE_PRIVATE)
    }.getOrNull()

    private fun jsonToValue(raw: Any?): Any? = when (raw) {
        null, JSONObject.NULL -> null
        is Number, is Boolean, is String -> raw
        else -> raw.toString()
    }

    fun loadLastAutoFixUndo(uid: String): AutoFixUndoEntry? {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return null
        return runCatching {
            val raw = autoFixUndoPrefs()?.getString("undo_$cleanUid", null) ?: return null
            if (raw.isBlank()) return null
            val root = JSONObject(raw)
            val appliedAt = root.optString("appliedAt", "")
            val summary = root.optString("summary", "")
            val arr = root.optJSONArray("patches") ?: return null
            val patches = mutableListOf<DiagnosticPatch>()
            for (i in 0 until arr.length()) {
                val pObj = arr.optJSONObject(i) ?: continue
                val col = pObj.optString("collectionName", "")
                val docId = pObj.optString("docId", "")
                if (col.isBlank() || docId.isBlank()) continue
                val docRef = pObj.optString("docRef", docId)
                val fObj = pObj.optJSONObject("fields") ?: JSONObject()
                val prevObj = pObj.optJSONObject("previousFields") ?: JSONObject()
                val fields = mutableMapOf<String, Any>()
                fObj.keys().forEach { k -> jsonToValue(fObj.opt(k))?.let { fields[k] = it } }
                val previousFields = mutableMapOf<String, Any>()
                prevObj.keys().forEach { k -> jsonToValue(prevObj.opt(k))?.let { previousFields[k] = it } }
                patches += DiagnosticPatch(
                    collectionName = col,
                    docId = docId,
                    docRef = docRef,
                    fields = ErpDiagnostics.sanitizePatchFields(fields),
                    previousFields = ErpDiagnostics.sanitizePatchFields(previousFields)
                )
            }
            if (patches.isEmpty()) null else AutoFixUndoEntry(appliedAt = appliedAt, patches = patches, summary = summary)
        }.getOrNull()
    }

    fun saveLastAutoFixUndo(uid: String, entry: AutoFixUndoEntry?) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        runCatching {
            val editor = autoFixUndoPrefs()?.edit() ?: return
            if (entry == null || entry.patches.isEmpty()) {
                editor.remove("undo_$cleanUid").apply()
                return
            }
            val arr = JSONArray()
            entry.patches.forEach { p ->
                val fObj = JSONObject()
                ErpDiagnostics.sanitizePatchFields(p.fields).forEach { (k, v) -> fObj.put(k, v) }
                val prevObj = JSONObject()
                ErpDiagnostics.sanitizePatchFields(p.previousFields).forEach { (k, v) -> prevObj.put(k, v) }
                arr.put(
                    JSONObject()
                        .put("collectionName", p.collectionName)
                        .put("docId", p.docId)
                        .put("docRef", p.docRef)
                        .put("fields", fObj)
                        .put("previousFields", prevObj)
                )
            }
            val root = JSONObject()
                .put("appliedAt", entry.appliedAt)
                .put("summary", entry.summary)
                .put("patches", arr)
            editor.putString("undo_$cleanUid", root.toString()).apply()
        }
    }
    fun observeFinanceVouchers(): Flow<List<FinanceVoucherRecord>> = observeScopedCollection("finance_vouchers", FinanceVoucherRecord::class.java)
    fun observeValveSerials(): Flow<List<ValveSerialRecord>> = observeScopedCollection("valve_serials", ValveSerialRecord::class.java)
    fun observeBomDefinitions(): Flow<List<BomDefinitionRecord>> = observeScopedCollection("bom_definitions", BomDefinitionRecord::class.java)
    fun observeCapaRecords(): Flow<List<CapaRecord>> = observeScopedCollection("capa_records", CapaRecord::class.java)
    fun observeVendorRates(): Flow<List<VendorRateRecord>> = observeScopedCollection("vendor_rates", VendorRateRecord::class.java)
    fun observeFactoryExpenses(): Flow<List<FactoryExpenseRecord>> = observeScopedCollection("factory_expenses", FactoryExpenseRecord::class.java)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePayrollRecords(uidFilter: String? = null): Flow<List<PayrollRecord>> =
        if (uidFilter.isNullOrBlank()) {
            observeScopedCollection("payroll_records", PayrollRecord::class.java)
        } else {
            activeDbFlow.flatMapLatest { currentDb ->
                if (currentDb == null) return@flatMapLatest emptyFlow()
                flow {
                    val uid = requireUserId()
                    emitAll(
                        currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                            .collection("payroll_records")
                            .whereEqualTo("createdBy", uidFilter)
                            .limit(HyperScaleLimits.LIVE_WINDOW_TXNS.toLong())
                            .snapshots(MetadataChanges.INCLUDE)
                            .map { snap ->
                                snap.documents.mapNotNull { doc ->
                                    decodeCollectionDoc("payroll_records", PayrollRecord::class.java, doc).first
                                }
                            }
                            .catch { error ->
                                val fsError = generateSequence(error) { it.cause }
                                    .filterIsInstance<FirebaseFirestoreException>()
                                    .firstOrNull()
                                if (fsError == null && error is CancellationException) throw error
                                if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && auth.currentUser?.uid == uid) {
                                    emit(emptyList())
                                } else {
                                    val toLog = fsError ?: (error as? Exception)
                                    if (toLog != null && auth.currentUser?.uid == uid) {
                                        handleFirestoreError(toLog, OperationType.LIST, "workspaces/${ErpConstants.WORKSPACE_ID}/payroll_records")
                                    }
                                    emit(emptyList())
                                }
                            }
                    )
                }
            }
        }
    fun observeGateAndAuditRecords(): Flow<List<GateAndAuditRecord>> = observeScopedCollection("gate_and_audit_records", GateAndAuditRecord::class.java)
    fun observeToolingAssets(): Flow<List<ToolingAssetRecord>> = observeScopedCollection("tooling_assets", ToolingAssetRecord::class.java)
    fun observeQaComplianceRecords(): Flow<List<QaComplianceRecord>> = observeScopedCollection("qa_compliance_records", QaComplianceRecord::class.java)
    fun observeCrmServiceRecords(): Flow<List<CrmServiceRecord>> = observeScopedCollection("crm_and_service_records", CrmServiceRecord::class.java)
    fun observeBankingComplianceRecords(): Flow<List<BankingComplianceRecord>> = observeScopedCollection("banking_compliance_records", BankingComplianceRecord::class.java)
    fun observeIbrMtcs(): Flow<List<IbrMtcRecord>> = observeScopedCollection("ibr_mtcs", IbrMtcRecord::class.java)
    fun observeIbrLogs(): Flow<List<IbrLogRecord>> = observeScopedCollection("ibr_logs", IbrLogRecord::class.java)
    fun observeIbrMoves(): Flow<List<IbrMoveRecord>> = observeScopedCollection("ibr_moves", IbrMoveRecord::class.java)
    fun observeIbrOrders(): Flow<List<IbrOrderRecord>> = observeScopedCollection("ibr_orders", IbrOrderRecord::class.java)
    fun observeAiLearningRules(): Flow<List<AiLearningRuleRecord>> =
        observeScopedCollection(ErpConstants.COLLECTION_AI_LEARNING_MEMORY, AiLearningRuleRecord::class.java)

    suspend fun saveAiLearningRule(record: AiLearningRuleRecord, actorName: String): Result<String> {
        val docId = record.id.trim().takeIf { it.isNotBlank() && !it.startsWith("local_") }
        return saveDocument(
            collectionName = ErpConstants.COLLECTION_AI_LEARNING_MEMORY,
            docId = docId,
            createPayload = { uid, members -> record.toCreateMap(uid, members, actorName) },
            updateFields = record.toUpdateMap(actorName)
        )
    }

    suspend fun deleteAiLearningRule(docId: String): Result<Unit> =
        deleteDocument(ErpConstants.COLLECTION_AI_LEARNING_MEMORY, docId)

    fun observePresenceSessions(): Flow<List<PresenceSessionRecord>> =
        observeScopedCollection("presence_sessions", PresenceSessionRecord::class.java)

    fun observeSystemCounters(): Flow<List<SystemCounterRecord>> =
        observeScopedCollection("system_counters", SystemCounterRecord::class.java)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeSharedAiConfig(): Flow<SharedAiConfig?> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}/ai_config/${AiSettingsEngine.PUBLIC_CONFIG_DOC_ID}"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection("ai_config").document(AiSettingsEngine.PUBLIC_CONFIG_DOC_ID).snapshots(MetadataChanges.INCLUDE)
                    .map { snap -> if (snap.exists()) ErpSnapshotMappers.sharedAiConfig(snap) else null }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        emit(null)
                    }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAdminAiKey(): Flow<String> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}/ai_config/${AiSettingsEngine.ADMIN_KEY_DOC_ID}"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection("ai_config").document(AiSettingsEngine.ADMIN_KEY_DOC_ID).snapshots(MetadataChanges.INCLUDE)
                    .map { snap -> snap.getString("sharedApiKey").orEmpty().trim() }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        emit("")
                    }
            )
        }
    }

    suspend fun saveAdminAiKey(sharedApiKey: String, updatedByName: String): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/ai_config/${AiSettingsEngine.ADMIN_KEY_DOC_ID}"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids().ifEmpty { listOf(uid) }
            val cleanKey = sharedApiKey.trim().take(256)
            val cleanActor = updatedByName.trim().ifBlank { "Admin" }.take(120)
            val keyRef = workspaceRef.collection("ai_config").document(AiSettingsEngine.ADMIN_KEY_DOC_ID)
            val existingSnap = keyRef.get().await()
            val hasAudit = existingSnap.exists() &&
                !existingSnap.getString("createdBy").isNullOrBlank() &&
                existingSnap.getTimestamp("createdAt") != null
            if (hasAudit) {
                keyRef.update(
                    mapOf(
                        "sharedApiKey" to cleanKey,
                        "updatedByName" to cleanActor,
                        "memberUids" to members,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                keyRef.set(
                    mapOf(
                        "sharedApiKey" to cleanKey,
                        "updatedByName" to cleanActor,
                        "memberUids" to members,
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(AiSettingsEngine.ADMIN_KEY_DOC_ID)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSharedAiConfig(
        config: SharedAiConfig,
        updatedByName: String,
        saveSecretToAdminVault: Boolean = false
    ): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/ai_config/${AiSettingsEngine.PUBLIC_CONFIG_DOC_ID}"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids().ifEmpty { listOf(uid) }
            val cleanActor = updatedByName.trim().ifBlank { "Admin" }.take(120)
            if (saveSecretToAdminVault) {
                val secretRes = saveAdminAiKey(config.sharedApiKey, cleanActor)
                if (secretRes.isFailure) return secretRes
            }
            // Keep public doc strictly free of secret API keys so all active members can read defaults & flags.
            val publicMerged = config.copy(
                sharedApiKey = "",
                defaultModel = config.defaultModel.trim().ifBlank { ErpConstants.AI_MODELS.first() }.take(80),
                updatedByName = cleanActor
            )
            val docRef = workspaceRef.collection("ai_config").document(AiSettingsEngine.PUBLIC_CONFIG_DOC_ID)
            val existingSnap = docRef.get().await()
            val hasAudit = existingSnap.exists() &&
                !existingSnap.getString("createdBy").isNullOrBlank() &&
                existingSnap.getTimestamp("createdAt") != null
            if (hasAudit) {
                docRef.update(
                    mapOf(
                        "sharedApiKey" to "",
                        "defaultModel" to publicMerged.defaultModel,
                        "workspaceKeyEnabled" to publicMerged.workspaceKeyEnabled,
                        "aiAgentEnabled" to publicMerged.aiAgentEnabled,
                        "legacyFeatureFlags" to publicMerged.legacyFeatureFlags.toMap(),
                        "updatedByName" to publicMerged.updatedByName,
                        "memberUids" to members,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(publicMerged.toCreateMap(uid, members)).await()
            }
            Result.success(AiSettingsEngine.PUBLIC_CONFIG_DOC_ID)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun parseConnectionProfileMap(
        raw: Any?,
        fallback: StorageConnectionProfile
    ): StorageConnectionProfile {
        val m = raw as? Map<*, *> ?: return fallback
        return fallback.copy(
            id = (m["id"] as? String)?.ifBlank { fallback.id } ?: fallback.id,
            category = runCatching { StorageDomainCategory.valueOf(m["category"] as? String ?: "") }
                .getOrDefault(fallback.category),
            label = (m["label"] as? String)?.ifBlank { fallback.label } ?: fallback.label,
            protocol = runCatching { PrivateServerProtocol.valueOf(m["protocol"] as? String ?: "") }
                .getOrDefault(fallback.protocol),
            otherCloudProtocol = runCatching { OtherCloudProtocol.valueOf(m["otherCloudProtocol"] as? String ?: "") }
                .getOrDefault(fallback.otherCloudProtocol),
            hostUrl = (m["hostUrl"] as? String).orEmpty(),
            port = (m["port"] as? String).orEmpty(),
            rootPath = StoragePathBuilder.sanitizeRootFolder(m["rootPath"] as? String ?: fallback.rootPath),
            usernameOrClientId = (m["usernameOrClientId"] as? String).orEmpty(),
            bucketOrContainer = (m["bucketOrContainer"] as? String)?.ifBlank { fallback.bucketOrContainer }
                ?: fallback.bucketOrContainer,
            region = (m["region"] as? String)?.ifBlank { fallback.region } ?: fallback.region,
            useTls = (m["useTls"] as? Boolean) ?: fallback.useTls,
            allowLanHttp = (m["allowLanHttp"] as? Boolean) ?: fallback.allowLanHttp,
            syncMode = runCatching { StorageSyncMode.valueOf(m["syncMode"] as? String ?: "") }
                .getOrDefault(fallback.syncMode)
        )
    }

    private fun parseSecretsMap(raw: Any?): StorageProfileSecrets {
        val m = raw as? Map<*, *> ?: return StorageProfileSecrets()
        return StorageProfileSecrets(
            passwordOrToken = (m["passwordOrToken"] as? String).orEmpty(),
            secretAccessKey = (m["secretAccessKey"] as? String).orEmpty(),
            customHeadersJson = (m["customHeadersJson"] as? String)?.ifBlank { "{}" } ?: "{}"
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUniversalStorageConfig(): Flow<UniversalStoragePublicConfig> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}/${UniversalStorageEngine.COLLECTION_STORAGE_CONFIG}/${UniversalStorageEngine.DOC_PUBLIC_MAIN}"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection(UniversalStorageEngine.COLLECTION_STORAGE_CONFIG)
                    .document(UniversalStorageEngine.DOC_PUBLIC_MAIN)
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { snap ->
                        if (!snap.exists()) {
                            UniversalStoragePublicConfig()
                        } else {
                            val d = snap.data.orEmpty()
                            val defaults = UniversalStoragePublicConfig()
                            @Suppress("UNCHECKED_CAST")
                            val allowHosts = (d["lanAllowlistHosts"] as? List<*>)
                                ?.mapNotNull { it as? String }
                                ?.map { it.trim() }
                                ?.filter { it.isNotBlank() }
                                ?.distinct()
                                ?: defaults.lanAllowlistHosts
                            UniversalStoragePublicConfig(
                                activeDatabaseProvider = runCatching {
                                    DatabaseProviderType.valueOf(d["activeDatabaseProvider"] as? String ?: "")
                                }.getOrDefault(defaults.activeDatabaseProvider),
                                activeFileProvider = runCatching {
                                    FileProviderType.valueOf(d["activeFileProvider"] as? String ?: "")
                                }.getOrDefault(defaults.activeFileProvider),
                                databaseSyncMode = runCatching {
                                    StorageSyncMode.valueOf(d["databaseSyncMode"] as? String ?: "")
                                }.getOrDefault(defaults.databaseSyncMode),
                                fileSyncMode = runCatching {
                                    StorageSyncMode.valueOf(d["fileSyncMode"] as? String ?: "")
                                }.getOrDefault(defaults.fileSyncMode),
                                liveMirrorTarget = (d["liveMirrorTarget"] as? String)?.ifBlank { "NONE" } ?: "NONE",
                                allowLanHttp = (d["allowLanHttp"] as? Boolean) ?: false,
                                lanAllowlistHosts = allowHosts,
                                privateDatabaseProfile = parseConnectionProfileMap(
                                    d["privateDatabaseProfile"],
                                    defaults.privateDatabaseProfile
                                ),
                                privateFilesProfile = parseConnectionProfileMap(
                                    d["privateFilesProfile"],
                                    defaults.privateFilesProfile
                                ),
                                otherCloudDatabaseProfile = parseConnectionProfileMap(
                                    d["otherCloudDatabaseProfile"],
                                    defaults.otherCloudDatabaseProfile
                                ),
                                otherCloudFilesProfile = parseConnectionProfileMap(
                                    d["otherCloudFilesProfile"],
                                    defaults.otherCloudFilesProfile
                                ),
                                updatedByName = (d["updatedByName"] as? String).orEmpty()
                            )
                        }
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        emit(UniversalStoragePublicConfig())
                    }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUniversalStorageAdminSecrets(): Flow<UniversalStorageAdminSecrets> = activeDbFlow.flatMapLatest { currentDb ->
        if (currentDb == null) return@flatMapLatest emptyFlow()
        flow {
            val uid = requireUserId()
            val path = "workspaces/${ErpConstants.WORKSPACE_ID}/${UniversalStorageEngine.COLLECTION_STORAGE_CONFIG}/${UniversalStorageEngine.DOC_ADMIN_SECRETS}"
            emitAll(
                currentDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                    .collection(UniversalStorageEngine.COLLECTION_STORAGE_CONFIG)
                    .document(UniversalStorageEngine.DOC_ADMIN_SECRETS)
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { snap ->
                        if (!snap.exists()) {
                            UniversalStorageAdminSecrets()
                        } else {
                            val d = snap.data.orEmpty()
                            UniversalStorageAdminSecrets(
                                privateDatabaseSecrets = parseSecretsMap(d["privateDatabaseSecrets"]),
                                privateFilesSecrets = parseSecretsMap(d["privateFilesSecrets"]),
                                otherCloudDatabaseSecrets = parseSecretsMap(d["otherCloudDatabaseSecrets"]),
                                otherCloudFilesSecrets = parseSecretsMap(d["otherCloudFilesSecrets"]),
                                updatedByName = (d["updatedByName"] as? String).orEmpty()
                            )
                        }
                    }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        val toLog = fsError ?: (error as? Exception)
                        if (toLog != null && auth.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, path)
                        }
                        emit(UniversalStorageAdminSecrets())
                    }
            )
        }
    }

    suspend fun saveUniversalStorageAdminSecrets(
        secrets: UniversalStorageAdminSecrets,
        updatedByName: String,
        preserveBlankFromExisting: Boolean = false
    ): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/${UniversalStorageEngine.COLLECTION_STORAGE_CONFIG}/${UniversalStorageEngine.DOC_ADMIN_SECRETS}"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids().ifEmpty { listOf(uid) }
            val cleanActor = updatedByName.trim().ifBlank { "Admin" }.take(120)
            val docRef = workspaceRef.collection(UniversalStorageEngine.COLLECTION_STORAGE_CONFIG)
                .document(UniversalStorageEngine.DOC_ADMIN_SECRETS)
            val existingSnap = runCatching { docRef.get(Source.SERVER).await() }
                .getOrElse { docRef.get().await() }
            val exists = existingSnap.exists()
            val existingCreatedBy = if (exists) {
                existingSnap.getString("createdBy")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val hasExistingCreatedAt = exists && existingSnap.getTimestamp("createdAt") != null
            val effectiveSecrets = if (exists) {
                val d = existingSnap.data.orEmpty()
                val existingParsed = UniversalStorageAdminSecrets(
                    privateDatabaseSecrets = parseSecretsMap(d["privateDatabaseSecrets"]),
                    privateFilesSecrets = parseSecretsMap(d["privateFilesSecrets"]),
                    otherCloudDatabaseSecrets = parseSecretsMap(d["otherCloudDatabaseSecrets"]),
                    otherCloudFilesSecrets = parseSecretsMap(d["otherCloudFilesSecrets"]),
                    updatedByName = (d["updatedByName"] as? String).orEmpty()
                )
                UniversalStorageEngine.mergePreservingMaskedSecrets(
                    incoming = secrets,
                    existing = existingParsed,
                    preserveBlankFromExisting = preserveBlankFromExisting
                )
            } else {
                secrets
            }
            val payload = effectiveSecrets.copy(updatedByName = cleanActor).toFirestoreMap(
                uid = uid,
                members = members,
                existingCreatedBy = existingCreatedBy,
                hasExistingCreatedAt = hasExistingCreatedAt
            )
            if (exists) {
                docRef.update(payload).await()
            } else {
                docRef.set(payload).await()
            }
            Result.success(UniversalStorageEngine.DOC_ADMIN_SECRETS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUniversalStorageConfig(
        config: UniversalStoragePublicConfig,
        updatedByName: String
    ): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/${UniversalStorageEngine.COLLECTION_STORAGE_CONFIG}/${UniversalStorageEngine.DOC_PUBLIC_MAIN}"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids().ifEmpty { listOf(uid) }
            val cleanActor = updatedByName.trim().ifBlank { "Admin" }.take(120)
            val docRef = workspaceRef.collection(UniversalStorageEngine.COLLECTION_STORAGE_CONFIG)
                .document(UniversalStorageEngine.DOC_PUBLIC_MAIN)
            val existingSnap = runCatching { docRef.get(Source.SERVER).await() }
                .getOrElse { docRef.get().await() }
            val exists = existingSnap.exists()
            val existingCreatedBy = if (exists) {
                existingSnap.getString("createdBy")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val hasExistingCreatedAt = exists && existingSnap.getTimestamp("createdAt") != null
            val payload = config.copy(updatedByName = cleanActor).toFirestoreMap(
                uid = uid,
                members = members,
                existingCreatedBy = existingCreatedBy,
                hasExistingCreatedAt = hasExistingCreatedAt
            )
            if (exists) {
                docRef.update(payload).await()
            } else {
                docRef.set(payload).await()
            }
            Result.success(UniversalStorageEngine.DOC_PUBLIC_MAIN)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun applyDiagnosticPatchesBatch(patches: List<DiagnosticPatch>): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/autofix"
        return try {
            requireUserId()
            val members = getActiveMemberUids()
            if (patches.isEmpty()) return Result.success(0)
            val appliedPatches = mutableListOf<DiagnosticPatch>()
            patches.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { patch ->
                    val ref = workspaceRef.collection(patch.collectionName).document(patch.docId)
                    val safeFields = ErpDiagnostics.sanitizePatchFields(patch.fields).toMutableMap().apply {
                        put("memberUids", members)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    batch.update(ref, safeFields)
                }
                val batchRes = runCatching { batch.commit().await() }
                if (batchRes.isSuccess) {
                    appliedPatches.addAll(chunk)
                } else {
                    chunk.forEach { patch ->
                        val ref = workspaceRef.collection(patch.collectionName).document(patch.docId)
                        val safeFields = ErpDiagnostics.sanitizePatchFields(patch.fields).toMutableMap().apply {
                            put("memberUids", members)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                        if (runCatching { ref.update(safeFields).await() }.isSuccess) {
                            appliedPatches.add(patch)
                        }
                    }
                }
            }
            if (appliedPatches.isNotEmpty()) {
                clearLegacyPatches(appliedPatches)
            }
            if (appliedPatches.isEmpty() && patches.isNotEmpty()) {
                val err = IllegalStateException("All ${patches.size} diagnostic repair update(s) were rejected by Firestore rules or missing.")
                handleFirestoreError(err, OperationType.WRITE, path)
                Result.failure(err)
            } else {
                Result.success(appliedPatches.size)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    @Volatile private var lastPresenceQuotaBackoffUntilMs: Long = 0L

    suspend fun upsertPresenceSession(
        deviceId: String,
        sessionId: String,
        displayName: String,
        role: String,
        appVersion: String,
        isOnline: Boolean,
        updateMemberDoc: Boolean = false
    ) {
        val nowCheckMs = System.currentTimeMillis()
        if (isOnline && nowCheckMs < lastPresenceQuotaBackoffUntilMs) return
        try {
            val uid = auth.currentUser?.uid ?: return
            val cleanDeviceId = deviceId.trim().ifBlank { "android_device" }.take(80)
            val cleanSessionId = sessionId.trim().ifBlank { "session" }.take(80)
            val docId = PresenceEngine.buildPresenceDocId(uid, cleanDeviceId, cleanSessionId)
            val docRef = workspaceRef.collection("presence_sessions").document(docId)
            val members = getActiveMemberUids().ifEmpty { listOf(uid) }
            val cleanName = displayName.trim().ifBlank {
                auth.currentUser?.displayName?.ifBlank { null }
                    ?: auth.currentUser?.email?.substringBefore("@")
                    ?: "GVPL Staff"
            }.take(120)
            val cleanRole = role.trim().ifBlank { "staff" }.take(40)
            val cleanVersion = appVersion.trim().take(40)
            val nowMs = System.currentTimeMillis()
            val existing = runCatching { docRef.get(Source.CACHE).await() }
                .getOrNull()
                ?.takeIf { it.exists() }
                ?: runCatching { docRef.get().await() }.getOrNull()
            val canUpdate = existing != null && existing.exists() &&
                !existing.getString("createdBy").isNullOrBlank() &&
                existing.getTimestamp("createdAt") != null
            if (canUpdate) {
                val updates = mutableMapOf<String, Any>(
                    "platform" to "android",
                    "status" to if (isOnline) "online" else "offline",
                    "displayName" to cleanName,
                    "role" to cleanRole,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "clientHeartbeatMs" to nowMs,
                    "memberUids" to members,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanVersion.isNotBlank()) {
                    updates["appVersion"] = cleanVersion
                }
                docRef.update(updates).await()
            } else {
                val record = PresenceSessionRecord(
                    uid = uid,
                    deviceId = cleanDeviceId,
                    sessionId = cleanSessionId,
                    platform = "android",
                    status = if (isOnline) "online" else "offline",
                    displayName = cleanName,
                    role = cleanRole,
                    appVersion = cleanVersion,
                    clientHeartbeatMs = nowMs
                )
                docRef.set(record.toCreateMap(uid, members)).await()
            }
            if (updateMemberDoc) {
                val nowSeen = SimpleDateFormat("dd-MM HH:mm", Locale.US).format(Date(nowMs))
                runCatching {
                    workspaceRef.collection("members").document(uid).update(
                        mapOf(
                            "online" to isOnline,
                            "lastSeenText" to nowSeen,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        } catch (err: Exception) {
            val msg = err.localizedMessage.orEmpty().lowercase(Locale.US)
            if (msg.contains("resource_exhausted") || msg.contains("quota exceeded")) {
                lastPresenceQuotaBackoffUntilMs = System.currentTimeMillis() + 300_000L
            }
            // Non-fatal presence heartbeat
        }
    }

    fun launchOfflinePresenceCleanup(
        deviceId: String,
        sessionId: String,
        displayName: String,
        role: String,
        appVersion: String
    ) {
        repoScope.launch {
            upsertPresenceSession(
                deviceId = deviceId,
                sessionId = sessionId,
                displayName = displayName,
                role = role,
                appVersion = appVersion,
                isOnline = false
            )
        }
    }

    suspend fun updateMyOnlinePresence(isOnline: Boolean) {
        try {
            val uid = auth.currentUser?.uid ?: return
            val nowSeen = SimpleDateFormat("dd-MM HH:mm", Locale.US).format(Date())
            workspaceRef.collection("members").document(uid).update(
                mapOf(
                    "online" to isOnline,
                    "lastSeenText" to nowSeen,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-fatal presence heartbeat
        }
    }

    suspend fun sendTeamMessage(
        channel: String,
        recipientUid: String,
        recipientName: String,
        messageText: String,
        priority: String,
        senderRole: String
    ): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/team_messages"
        return try {
            val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not authenticated"))
            val uid = user.uid
            val normalized = TeamChatEngine.normalizeOutgoingMessage(
                channel = channel,
                recipientUid = recipientUid,
                recipientName = recipientName,
                messageText = messageText,
                priority = priority,
                senderUid = uid
            ).getOrElse { return Result.failure(it) }
            val email = user.email.orEmpty().ifBlank { "$uid@gvpl.local" }
            val name = user.displayName.orEmpty().ifBlank { email.substringBefore("@") }
            val members = getActiveMemberUids()
            val timeStr = TeamChatEngine.formatChatTimestamp()
            val record = TeamMessageRecord(
                senderUid = uid,
                senderName = name,
                senderEmail = email,
                senderRole = senderRole.ifBlank { "staff" },
                recipientUid = normalized.recipientUid,
                recipientName = normalized.recipientName,
                channel = normalized.channel,
                messageText = normalized.messageText,
                sentTimeText = timeStr,
                priority = normalized.priority
            )
            val docRef = workspaceRef.collection("team_messages").document()
            docRef.set(record.toCreateMap(uid, members)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTeamMessage(docId: String): Result<Unit> = deleteDocument("team_messages", docId)

    suspend fun rejectMemberRequest(targetUid: String): Result<Unit> {
        val wsSnap = runCatching { workspaceRef.get().await() }.getOrNull()
        val ownerUid = wsSnap?.getString("ownerUid").orEmpty()
        if (targetUid == ownerUid) {
            return Result.failure(IllegalStateException("Primary Workspace Owner cannot be removed."))
        }
        val targetSnap = runCatching { workspaceRef.collection("members").document(targetUid).get().await() }.getOrNull()
        val targetEmail = targetSnap?.getString("email").orEmpty()
        if (targetEmail.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)) {
            return Result.failure(IllegalStateException("Primary Workspace Owner cannot be removed."))
        }
        return deleteDocument("members", targetUid)
    }

    suspend fun recordAuditLog(module: String, action: String, docRef: String, summary: String) {
        try {
            val user = auth.currentUser ?: return
            val uid = user.uid
            val members = getActiveMemberUids()
            val timeStr = java.text.SimpleDateFormat("dd-MM-yyyy HH:mm", java.util.Locale.US).format(java.util.Date())
            val record = AuditLogRecord(
                logTime = timeStr,
                actorEmail = user.email.orEmpty().ifBlank { "$uid@gvpl.local" },
                actorName = user.displayName.orEmpty().ifBlank { user.email.orEmpty().substringBefore("@") },
                module = module,
                action = action,
                docRef = docRef.take(110),
                summary = summary.take(480)
            )
            workspaceRef.collection("audit_logs").document().set(record.toCreateMap(uid, members)).await()
        } catch (_: Exception) {
            // Non-fatal audit trail write
        }
    }

    suspend fun getActiveMemberUids(forceServer: Boolean = false): List<String> {
        val uid = requireUserId()
        val cached = cachedMemberUidsRef.get()
        val ageMs = System.currentTimeMillis() - cachedMembersSyncedAtMs
        if (!forceServer && cached.isNotEmpty()) {
            if (ageMs > 60_000L) {
                repoScope.launch {
                    runCatching {
                        val snap = workspaceRef.get(Source.SERVER).await()
                        val freshList = (snap.get("memberUids") as? List<*>)
                            ?.mapNotNull { (it as? String)?.trim() }
                            ?.filter { it.isNotBlank() }
                        updateCachedMemberUids(freshList, uid)
                    }
                }
            }
            return (listOf(uid) + cached).distinct().take(95)
        }
        return try {
            val snap = if (forceServer) {
                runCatching { workspaceRef.get(Source.SERVER).await() }
                    .getOrElse { workspaceRef.get().await() }
            } else {
                runCatching { workspaceRef.get(Source.CACHE).await() }
                    .getOrNull()
                    ?.takeIf { it.exists() }
                    ?: runCatching { workspaceRef.get(Source.SERVER).await() }
                        .getOrElse { workspaceRef.get().await() }
            }
            @Suppress("UNCHECKED_CAST")
            val list = (snap.get("memberUids") as? List<*>)
                ?.mapNotNull { (it as? String)?.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            updateCachedMemberUids(list, uid)
            (listOf(uid) + list).distinct().take(95)
        } catch (_: Exception) {
            listOf(uid)
        }
    }

    suspend fun forceServerResync(isAdmin: Boolean = true, myUid: String? = null): Result<ServerResyncReport> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/force_resync"
        if (!forceResyncMutex.tryLock()) {
            return Result.failure(IllegalStateException("A cloud sync is already in progress."))
        }
        return try {
            val currentUid = requireUserId()
            val activeDb = activeDbFlow.value
                ?: return Result.failure(IllegalStateException("Cloud database is resetting. Try again in a moment."))
            _isForceSyncing.value = true
            val flushCompleted = withTimeoutOrNull(6000L) {
                runCatching { activeDb.waitForPendingWrites().await() }.isSuccess
            } ?: false
            val wsRef = activeDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
            val keyCollections = listOf(
                "company_info",
                "config_masters",
                "employees",
                "members",
                "parties",
                "items",
                "purchase_orders",
                "store_transactions",
                "prcs",
                "process_logs",
                "outsource_challans",
                "qc_records",
                "sales_docs",
                "dispatches",
                "shift_attendance",
                "machine_downtime",
                "audit_logs",
                "team_messages",
                "finance_vouchers",
                "valve_serials",
                "bom_definitions",
                "capa_records",
                "vendor_rates",
                "factory_expenses",
                "payroll_records",
                "gate_and_audit_records",
                "tooling_assets",
                "qa_compliance_records",
                "crm_and_service_records",
                "banking_compliance_records",
                "ibr_mtcs",
                "ibr_logs",
                "ibr_moves",
                "ibr_orders",
                "presence_sessions",
                "system_counters"
            )
            val effectiveUid = myUid?.takeIf { it.isNotBlank() } ?: currentUid
            val semaphore = Semaphore(8)
            val refreshedCounter = java.util.concurrent.atomic.AtomicInteger(0)
            val succeededCounter = java.util.concurrent.atomic.AtomicInteger(0)
            val failedCollections = ConcurrentHashMap<String, String>()
            val recoveredCols = ConcurrentHashMap.newKeySet<String>()
            val newlyUnordered = ConcurrentHashMap.newKeySet<String>()

            coroutineScope {
                keyCollections.map { col ->
                    async {
                        semaphore.withPermit {
                            try {
                                val colLimit = HyperScaleLimits.liveWindowLimitFor(col).toLong()
                                if (col == "team_messages" && !isAdmin) {
                                    val colRef = wsRef.collection(col)
                                    val seenIds = mutableSetOf<String>()
                                    val grpTask = async { colRef.whereIn("channel", TeamChatEngine.GROUP_CHANNEL_CODES).limit(colLimit).get(Source.SERVER).await() }
                                    val sntTask = async { colRef.whereEqualTo("senderUid", effectiveUid).limit(colLimit).get(Source.SERVER).await() }
                                    val rcvTask = async { colRef.whereEqualTo("recipientUid", effectiveUid).limit(colLimit).get(Source.SERVER).await() }
                                    grpTask.await().documents.forEach { seenIds.add(it.id) }
                                    sntTask.await().documents.forEach { seenIds.add(it.id) }
                                    rcvTask.await().documents.forEach { seenIds.add(it.id) }
                                    succeededCounter.incrementAndGet()
                                    refreshedCounter.addAndGet(seenIds.size)
                                    recoveredCols.add(col)
                                } else if (col == "payroll_records" && !isAdmin) {
                                    val res = wsRef.collection(col).whereEqualTo("createdBy", effectiveUid).limit(colLimit).get(Source.SERVER).await()
                                    succeededCounter.incrementAndGet()
                                    refreshedCounter.addAndGet(res.size())
                                    recoveredCols.add(col)
                                } else {
                                    val baseRef = wsRef.collection(col)
                                    val useOrderBy = HyperScaleLimits.supportsSingleFieldOrderByUpdatedAt(col, hasWhereClause = false) &&
                                        !collectionsWithoutUpdatedAt.contains(col)
                                    var res = if (useOrderBy) {
                                        baseRef.orderBy("updatedAt", Query.Direction.DESCENDING).limit(colLimit).get(Source.SERVER).await()
                                    } else {
                                        baseRef.limit(colLimit).get(Source.SERVER).await()
                                    }
                                    if (useOrderBy && res.isEmpty) {
                                        val fallbackRes = baseRef.limit(colLimit).get(Source.SERVER).await()
                                        if (!fallbackRes.isEmpty) {
                                            if (collectionsWithoutUpdatedAt.add(col)) {
                                                newlyUnordered.add(col)
                                            }
                                            res = fallbackRes
                                        }
                                    } else if (useOrderBy && res.size() < colLimit) {
                                        val agg = runCatching { baseRef.count().get(AggregateSource.SERVER).await() }.getOrNull()
                                        if (agg != null) {
                                            serverExactCounts[col] = agg.count
                                            if (agg.count > res.size()) {
                                                val fallbackRes = baseRef.limit(colLimit).get(Source.SERVER).await()
                                                if (collectionsWithoutUpdatedAt.add(col)) {
                                                    newlyUnordered.add(col)
                                                }
                                                res = fallbackRes
                                            }
                                        }
                                    }
                                    succeededCounter.incrementAndGet()
                                    refreshedCounter.addAndGet(res.size())
                                    recoveredCols.add(col)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                recordCollectionError(col, e)
                                failedCollections[col] = _syncErrorDetails.value[col]
                                    ?: formatCloudError(
                                        error = e,
                                        fallback = e.localizedMessage ?: "Server fetch failed",
                                        collectionName = col
                                    )
                            }
                        }
                    }
                }.awaitAll()
            }
            if (recoveredCols.isNotEmpty()) {
                _fromCacheCollections.value = _fromCacheCollections.value - recoveredCols
                recoveredCols.forEach { clearCollectionError(it) }
            }
            val refreshedCount = refreshedCounter.get()
            val succeededCollections = succeededCounter.get()
            val ts = nowSyncTimestamp()
            if (succeededCollections > 0) {
                _lastServerSyncAt.value = ts
            }
            if (newlyUnordered.isNotEmpty()) {
                newlyUnordered.forEach { triggerCollectionUnorderedSwitch(it) }
            }
            val report = ServerResyncReport(
                totalDocs = refreshedCount,
                succeededCollections = succeededCollections,
                totalCollections = keyCollections.size,
                failedCollections = failedCollections.toMap(),
                pendingWriteFlushTimedOut = !flushCompleted,
                syncedAt = ts
            )
            if (report.allFailed) {
                val firstErr = failedCollections.values.firstOrNull() ?: "Unable to reach Firebase Server."
                handleFirestoreError(IllegalStateException(firstErr), OperationType.GET, path)
                Result.failure(IllegalStateException(CloudSyncParity.formatResyncSummary(report)))
            } else {
                Result.success(report)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        } finally {
            _isForceSyncing.value = false
            forceResyncMutex.unlock()
        }
    }

    suspend fun clearFirestorePersistenceCache(): Result<Unit> {
        return try {
            requireUserId()
            _isForceSyncing.value = true
            val current = activeDbFlow.value ?: defaultDb
            val app = current.app
            val isPrimary = _activeProfileName.value == "PRIMARY"
            val targetDbId = _activeDatabaseIdFlow.value

            // Step 1: Detach ALL live snapshot listeners before terminating Firestore!
            activeDbFlow.value = null
            _pendingWriteCollections.value = emptyMap()
            _fromCacheCollections.value = emptySet()
            _syncErrorDetails.value = emptyMap()
            clearHyperScaleCaches()
            delay(350L)

            // Step 2: Terminate client & clear persistent SQLite cache without swallowing errors.
            val termResult = runCatching { current.terminate().await() }
            if (termResult.isFailure) {
                android.util.Log.w("ErpRepository", "terminate() warning: ${termResult.exceptionOrNull()?.localizedMessage}")
            }
            val clearResult = runCatching { current.clearPersistence().await() }

            // Step 3: Always re-bind a fresh Firestore instance so listeners reconnect cleanly.
            val freshDb = if (isPrimary) {
                FirebaseFirestore.getInstance(app, databaseId)
            } else if (targetDbId == "(default)") {
                FirebaseFirestore.getInstance(app)
            } else {
                FirebaseFirestore.getInstance(app, targetDbId)
            }
            activeDbFlow.value = freshDb
            _streamEpoch.value = _streamEpoch.value + 1L

            clearResult.exceptionOrNull()?.let { err ->
                Result.failure(err)
            } ?: Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Ensure listeners are never left permanently detached on error
            if (activeDbFlow.value == null) {
                activeDbFlow.value = defaultDb
                _streamEpoch.value = _streamEpoch.value + 1L
            }
            Result.failure(e)
        } finally {
            _isForceSyncing.value = false
        }
    }

    suspend fun verifyDeleteOnServer(collectionName: String, docId: String): ServerDeleteStatus {
        val activeDb = activeDbFlow.value ?: return ServerDeleteStatus.UNVERIFIED_OFFLINE
        val flushed = withTimeoutOrNull(6000L) {
            runCatching { activeDb.waitForPendingWrites().await() }.isSuccess
        } ?: false
        if (!flushed) return ServerDeleteStatus.STILL_PENDING
        return try {
            val snap = activeDb.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                .collection(collectionName).document(docId)
                .get(Source.SERVER).await()
            if (snap.exists()) {
                ServerDeleteStatus.STILL_EXISTS
            } else {
                _lastServerSyncAt.value = nowSyncTimestamp()
                ServerDeleteStatus.VERIFIED_DELETED
            }
        } catch (_: Exception) {
            ServerDeleteStatus.UNVERIFIED_OFFLINE
        }
    }

    fun formatCloudError(
        error: Throwable,
        fallback: String = "Cloud operation failed",
        role: String? = null,
        collectionName: String? = null
    ): String {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val email = auth.currentUser?.email ?: "not signed in"
        val roleTag = role?.ifBlank { null } ?: "unknown"
        val colTag = collectionName?.ifBlank { null } ?: "workspace"
        return when (fsErr?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Permission denied on $colTag (User: $email | Role: $roleTag | DB: $databaseId). Verify User Master active status and Firebase Rules."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Document not found in $colTag (DB: $databaseId). Try Force Sync or Clear Cache."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Network unavailable (User: $email | DB: $databaseId). Reading cached data until online."
            else ->
                fsErr?.localizedMessage ?: error.localizedMessage ?: fallback
        }
    }

    private val writeIdempotencyGuard = WriteIdempotencyGuard()

    fun idempotencySummary(): IdempotencySummary = writeIdempotencyGuard.getSummary()

    suspend fun saveDocument(
        collectionName: String,
        docId: String?,
        createPayload: (uid: String, members: List<String>) -> Map<String, Any>,
        updateFields: Map<String, Any>? = null
    ): Result<String> {
        val basePath = "workspaces/${ErpConstants.WORKSPACE_ID}/$collectionName"
        val opStartedAt = System.currentTimeMillis()
        val opName = "firestore:save:$collectionName"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val col = workspaceRef.collection(collectionName)
            if (docId.isNullOrBlank()) {
                val payload = createPayload(uid, members)
                ErpValidation.validatePayloadFieldSizes(collectionName, payload)?.let { sizeErr ->
                    return Result.failure(IllegalArgumentException(sizeErr))
                }
                val fp = buildAndroidWriteFingerprint(collectionName, null, payload)
                writeIdempotencyGuard.runWithRetry(fp, windowMs = 1500L, maxRetries = 1) {
                    val docRef = col.document()
                    docRef.set(payload).await()
                    scheduleGlobalRollupCounter(uid, members, collectionName, 1L)
                    if (collectionName != UniversalStorageEngine.COLLECTION_STORAGE_CONFIG && collectionName != "audit_logs") {
                        _savedDocumentEvents.tryEmit(Triple(collectionName, docRef.id, payload))
                    }
                    AppObservability.tracker.recordOperation(opName, System.currentTimeMillis() - opStartedAt, true)
                    Result.success(docRef.id)
                }
            } else {
                val docRef = col.document(docId)
                if (updateFields != null) {
                    val safeUpdate = updateFields.toMutableMap().apply {
                        remove("id")
                        remove("createdAt")
                        remove("createdBy")
                        put("memberUids", members)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    ErpValidation.validatePayloadFieldSizes(collectionName, safeUpdate)?.let { sizeErr ->
                        return Result.failure(IllegalArgumentException(sizeErr))
                    }
                    try {
                        docRef.update(safeUpdate).await()
                    } catch (e: FirebaseFirestoreException) {
                        if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                            val fallbackPayload = createPayload(uid, members)
                            ErpValidation.validatePayloadFieldSizes(collectionName, fallbackPayload)?.let { sizeErr ->
                                return Result.failure(IllegalArgumentException(sizeErr))
                            }
                            docRef.set(fallbackPayload).await()
                            scheduleGlobalRollupCounter(uid, members, collectionName, 1L)
                        } else {
                            throw e
                        }
                    }
                    if (collectionName != UniversalStorageEngine.COLLECTION_STORAGE_CONFIG && collectionName != "audit_logs") {
                        _savedDocumentEvents.tryEmit(Triple(collectionName, docId, safeUpdate))
                    }
                } else {
                    val cachedSnap = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
                    val existingSnap = cachedSnap?.takeIf { it.exists() }
                        ?: runCatching { docRef.get().await() }.getOrNull()
                    val existed = existingSnap?.exists() == true
                    if (existed) {
                        val createMap = createPayload(uid, members)
                        val patch = createMap.toMutableMap().apply {
                            remove("id")
                            remove("createdAt")
                            remove("createdBy")
                            put("memberUids", members)
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                        ErpValidation.validatePayloadFieldSizes(collectionName, patch)?.let { sizeErr ->
                            return Result.failure(IllegalArgumentException(sizeErr))
                        }
                        docRef.update(patch).await()
                        if (collectionName != UniversalStorageEngine.COLLECTION_STORAGE_CONFIG && collectionName != "audit_logs") {
                            _savedDocumentEvents.tryEmit(Triple(collectionName, docId, patch))
                        }
                    } else {
                        val createdPayload = createPayload(uid, members)
                        ErpValidation.validatePayloadFieldSizes(collectionName, createdPayload)?.let { sizeErr ->
                            return Result.failure(IllegalArgumentException(sizeErr))
                        }
                        docRef.set(createdPayload).await()
                        scheduleGlobalRollupCounter(uid, members, collectionName, 1L)
                        if (collectionName != UniversalStorageEngine.COLLECTION_STORAGE_CONFIG && collectionName != "audit_logs") {
                            _savedDocumentEvents.tryEmit(Triple(collectionName, docId, createdPayload))
                        }
                    }
                }
                AppObservability.tracker.recordOperation(opName, System.currentTimeMillis() - opStartedAt, true)
                Result.success(docId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppObservability.tracker.recordOperation(
                opName,
                System.currentTimeMillis() - opStartedAt,
                false,
                e.localizedMessage ?: "save error"
            )
            handleFirestoreError(e, if (docId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, "$basePath/${docId ?: "new"}")
            Result.failure(e)
        }
    }

    suspend fun updateFields(
        collectionName: String,
        docId: String,
        fields: Map<String, Any>
    ): Result<String> {
        val basePath = "workspaces/${ErpConstants.WORKSPACE_ID}/$collectionName"
        return try {
            requireUserId()
            val members = getActiveMemberUids()
            val safeUpdate = fields.toMutableMap().apply {
                remove("id")
                remove("createdAt")
                remove("createdBy")
                put("memberUids", members)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ErpValidation.validatePayloadFieldSizes(collectionName, safeUpdate)?.let { sizeErr ->
                return Result.failure(IllegalArgumentException(sizeErr))
            }
            workspaceRef.collection(collectionName).document(docId).update(safeUpdate).await()
            if (collectionName != UniversalStorageEngine.COLLECTION_STORAGE_CONFIG && collectionName != "audit_logs") {
                _savedDocumentEvents.tryEmit(Triple(collectionName, docId, safeUpdate))
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$basePath/$docId")
            Result.failure(e)
        }
    }

    suspend fun saveValveSerialsBatch(records: List<ValveSerialRecord>): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/valve_serials"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            if (records.isEmpty()) return Result.success(0)
            records.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { rec ->
                    val ref = workspaceRef.collection("valve_serials").document()
                    batch.set(ref, rec.toCreateMap(uid, members))
                }
                batch.commit().await()
            }
            Result.success(records.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDocument(collectionName: String, docId: String): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/$collectionName/$docId"
        val opStartedAt = System.currentTimeMillis()
        val opName = "firestore:delete:$collectionName"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID required for deletion" }
            workspaceRef.collection(collectionName).document(docId).delete().await()
            val members = runCatching { getActiveMemberUids() }.getOrDefault(listOf(uid))
            scheduleGlobalRollupCounter(uid, members, collectionName, -1L)
            AppObservability.tracker.recordOperation(opName, System.currentTimeMillis() - opStartedAt, true)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppObservability.tracker.recordOperation(
                opName,
                System.currentTimeMillis() - opStartedAt,
                false,
                e.localizedMessage ?: "delete error"
            )
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearWorkspaceForGoLive(includeMasters: Boolean): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}"
        var currentPath = path
        val validDocIdRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        return try {
            requireUserId()
            // Note: audit_logs is intentionally excluded because firestore.rules enforces
            // an immutable, append-only audit trail (allow update: if false; allow delete: if false).
            val transactionCollections = listOf(
                "sales_docs", "dispatches", "purchase_orders", "store_transactions",
                "prcs", "process_logs", "outsource_challans", "qc_records",
                "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders",
                "valve_serials", "capa_records", "qa_compliance_records",
                "crm_and_service_records", "gate_and_audit_records", "tooling_assets",
                "shift_attendance", "machine_downtime", "finance_vouchers",
                "factory_expenses", "payroll_records", "banking_compliance_records"
            )
            val masterCollections = listOf(
                "config_masters", "employees", "parties", "items",
                "bom_definitions", "vendor_rates"
            )
            val toClear = if (includeMasters) transactionCollections + masterCollections else transactionCollections
            var deletedCount = 0
            for (colName in toClear) {
                currentPath = "$path/$colName"
                val snap = runCatching {
                    workspaceRef.collection(colName).get(Source.SERVER).await()
                }.getOrElse {
                    workspaceRef.collection(colName).get().await()
                }
                val validDocs = snap.documents.filter { validDocIdRegex.matches(it.id) }
                validDocs.chunked(350).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                    deletedCount += chunk.size
                }
            }
            if (!includeMasters) {
                currentPath = "$path/items"
                val itemsSnap = runCatching {
                    workspaceRef.collection("items").get(Source.SERVER).await()
                }.getOrElse {
                    workspaceRef.collection("items").get().await()
                }
                val validItems = itemsSnap.documents.filter { validDocIdRegex.matches(it.id) }
                validItems.chunked(350).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc ->
                        batch.update(
                            doc.reference,
                            mapOf(
                                "stockQty" to 0.0,
                                "wipQty" to 0.0,
                                "demandQty" to 0.0,
                                "poQty" to 0.0,
                                "pendingQcQty" to 0.0,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                }
            }
            currentPath = path
            // Non-fatal workspace seeded-flag reset (matches Web ErpContext parity)
            runCatching {
                workspaceRef.update(
                    mapOf(
                        "seeded" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val modeLabel = if (includeMasters) {
                "FULL RESET (Transactions + Masters cleared)"
            } else {
                "GO-LIVE READY (Transactions cleared, Masters preserved & Stock reset to 0)"
            }
            recordAuditLog("Go-Live Cleanup", "CLEAR", "WORKSPACE", "$modeLabel: $deletedCount records deleted")
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, currentPath)
            val detailedMsg = formatCloudError(
                error = e,
                fallback = e.localizedMessage ?: "Go-Live cleanup failed",
                collectionName = currentPath
            )
            Result.failure(Exception(detailedMsg, e))
        }
    }

    suspend fun updateFinancialYear(fy: String): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}"
        return try {
            requireUserId()
            workspaceRef.update(
                mapOf(
                    "financialYear" to fy,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun approveOrUpdateMember(
        targetUid: String,
        role: String,
        active: Boolean,
        permissions: Map<String, String>,
        empCode: String,
        department: String,
        designation: String
    ): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/members/$targetUid"
        return try {
            val adminUid = requireUserId()
            val wsSnap = runCatching { workspaceRef.get().await() }.getOrNull()
            val ownerUid = wsSnap?.getString("ownerUid").orEmpty()
            val targetSnap = runCatching { workspaceRef.collection("members").document(targetUid).get().await() }.getOrNull()
            val targetEmail = targetSnap?.getString("email").orEmpty()
            val isTargetOwner = (ownerUid.isNotBlank() && targetUid == ownerUid) ||
                targetEmail.equals(ErpConstants.BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
            if (isTargetOwner && !isBootstrappedAdmin() && targetUid != adminUid) {
                return Result.failure(IllegalStateException("Primary Workspace Owner cannot be modified by another Admin."))
            }
            val safeRole = if (isTargetOwner) "admin" else role
            val safeActive = if (isTargetOwner) true else active
            val resolvedPerms = when {
                safeRole.equals("admin", ignoreCase = true) && safeActive ->
                    GvplUserCatalog.buildRolePreset("admin")
                else -> permissions
            }
            val currentMembers = getActiveMemberUids()
            val members = if (safeActive) {
                (currentMembers + targetUid + listOfNotNull(ownerUid.takeIf { it.isNotBlank() })).distinct()
            } else {
                currentMembers.filter { it != targetUid || it == adminUid || it == ownerUid }
            }
            workspaceRef.update(
                mapOf(
                    "memberUids" to members,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            workspaceRef.collection("members").document(targetUid).update(
                mapOf(
                    "role" to safeRole,
                    "active" to safeActive,
                    "permissions" to resolvedPerms,
                    "empCode" to empCode,
                    "department" to department,
                    "designation" to designation,
                    "memberUids" to members,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun seedConfigurationDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/config_masters"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("config_masters").get().await()
            val existingIds = existingSnap.documents.map { it.id }.toSet()
            val existingKeys = existingSnap.documents.mapNotNull { doc ->
                val mt = doc.getString("masterType") ?: return@mapNotNull null
                val code = doc.getString("code").orEmpty().trim().uppercase()
                val name = doc.getString("name").orEmpty().trim().uppercase()
                "$mt|$code|$name"
            }.toSet()

            val toWrite = GvplConfigCatalog.authenticGvplConfigMasters().filter { (docId, rec) ->
                val key = "${rec.masterType}|${rec.code.trim().uppercase()}|${rec.name.trim().uppercase()}"
                docId !in existingIds && key !in existingKeys
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec) ->
                    batch.set(
                        workspaceRef.collection("config_masters").document(docId),
                        rec.toCreateMap(uid, members)
                    )
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedAccountDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/parties"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("parties").get().await()
            val existingIds = existingSnap.documents.map { it.id }.toSet()
            val existingKeys = existingSnap.documents.mapNotNull { doc ->
                val pt = doc.getString("partyType").orEmpty().trim().uppercase()
                val name = doc.getString("companyName").orEmpty().trim().uppercase()
                if (name.isBlank()) null else "$pt|$name"
            }.toSet()

            val toWrite = GvplAccountCatalog.authenticGvplParties().filter { (docId, rec) ->
                val key = "${rec.partyType.uppercase()}|${rec.companyName.trim().uppercase()}"
                docId !in existingIds && key !in existingKeys
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec) ->
                    batch.set(
                        workspaceRef.collection("parties").document(docId),
                        rec.toCreateMap(uid, members)
                    )
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedItemMasterDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/config_masters"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("config_masters").get().await()
            val existingIds = existingSnap.documents.map { it.id }.toSet()
            val existingKeys = existingSnap.documents.mapNotNull { doc ->
                val mt = doc.getString("masterType") ?: return@mapNotNull null
                val name = doc.getString("name").orEmpty().trim().uppercase()
                if (name.isBlank()) null else "$mt|$name"
            }.toSet()

            val toWrite = GvplItemCatalog.authenticItemMasterDefaults().filter { (docId, rec) ->
                val key = "${rec.masterType}|${rec.name.trim().uppercase()}"
                docId !in existingIds && key !in existingKeys
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec) ->
                    batch.set(
                        workspaceRef.collection("config_masters").document(docId),
                        rec.toCreateMap(uid, members)
                    )
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedUserMasterDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/config_masters"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("config_masters").get().await()
            val existingIds = existingSnap.documents.map { it.id }.toSet()
            val existingKeys = existingSnap.documents.mapNotNull { doc ->
                val mt = doc.getString("masterType") ?: return@mapNotNull null
                val name = doc.getString("name").orEmpty().trim().uppercase()
                if (name.isBlank()) null else "$mt|$name"
            }.toSet()

            val toWrite = GvplUserCatalog.authenticUserMasterDefaults().filter { (docId, rec) ->
                val key = "${rec.masterType}|${rec.name.trim().uppercase()}"
                docId !in existingIds && key !in existingKeys
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec) ->
                    batch.set(
                        workspaceRef.collection("config_masters").document(docId),
                        rec.toCreateMap(uid, members)
                    )
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedSamplePurchaseOrders(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/purchase_orders"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("purchase_orders").get().await()
            val existingDocNos = existingSnap.documents.mapNotNull { doc ->
                doc.getString("docNo")?.trim()?.uppercase()
            }.toSet()

            val toWrite = GvplPurchaseCatalog.authenticGvplSamplePurchaseOrders().filter { rec ->
                rec.docNo.trim().uppercase() !in existingDocNos
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { rec ->
                    val ref = workspaceRef.collection("purchase_orders")
                        .document(PurchaseValidation.deterministicPurchaseSampleId(rec.docNo))
                    batch.set(ref, rec.toCreateMap(uid, members))
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStoreDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/store_transactions"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val existingSnap = workspaceRef.collection("store_transactions").get().await()
            val existingDocNos = existingSnap.documents.mapNotNull { doc ->
                doc.getString("docNo")?.trim()?.uppercase()
            }.toSet()

            val toWrite = StoreCatalog.authenticGvplStoreDefaults().filter { rec ->
                rec.docNo.trim().uppercase() !in existingDocNos
            }

            toWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { rec ->
                    val ref = workspaceRef.collection("store_transactions").document()
                    batch.set(ref, rec.toCreateMap(uid, members))
                }
                batch.commit().await()
            }
            Result.success(toWrite.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedProductionDefaults(): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/production_defaults"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            var added = 0

            val existingConfigSnap = workspaceRef.collection("config_masters").get().await()
            val existingConfigKeys = existingConfigSnap.documents.mapNotNull { doc ->
                val mt = doc.getString("masterType")?.trim().orEmpty()
                val nm = doc.getString("name")?.trim()?.lowercase().orEmpty()
                if (mt.isNotBlank() && nm.isNotBlank()) "$mt::$nm" else null
            }.toSet()

            val configToWrite = (ProductionCatalog.defaultProcesses() + ProductionCatalog.defaultReasons()).filter { (_, rec) ->
                "${rec.masterType}::${rec.name.trim().lowercase()}" !in existingConfigKeys
            }
            configToWrite.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec) ->
                    batch.set(workspaceRef.collection("config_masters").document(docId), rec.toCreateMap(uid, members))
                }
                batch.commit().await()
            }
            added += configToWrite.size

            val existingPrcSnap = workspaceRef.collection("prcs").get().await()
            val existingPrcNos = existingPrcSnap.documents.mapNotNull { it.getString("prcNo")?.trim()?.uppercase() }.toSet()
            val prcsToWrite = ProductionCatalog.samplePrcs().filter { (_, rec) ->
                rec.prcNo.trim().uppercase() !in existingPrcNos
            }
            if (prcsToWrite.isNotEmpty()) {
                val batch = db.batch()
                prcsToWrite.forEach { (docId, rec) ->
                    batch.set(workspaceRef.collection("prcs").document(docId), rec.toCreateMap(uid, members))
                }
                batch.commit().await()
                added += prcsToWrite.size
            }

            val existingVcSnap = workspaceRef.collection("outsource_challans").get().await()
            val existingVcNos = existingVcSnap.documents.mapNotNull { it.getString("challanNo")?.trim()?.uppercase() }.toSet()
            val vcsToWrite = ProductionCatalog.sampleChallans().filter { (_, rec) ->
                rec.challanNo.trim().uppercase() !in existingVcNos
            }
            if (vcsToWrite.isNotEmpty()) {
                val batch = db.batch()
                vcsToWrite.forEach { (docId, rec) ->
                    batch.set(workspaceRef.collection("outsource_challans").document(docId), rec.toCreateMap(uid, members))
                }
                batch.commit().await()
                added += vcsToWrite.size
            }

            Result.success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUserPermissions(
        employeeId: String?,
        memberUid: String?,
        permissions: Map<String, String>
    ): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/permissions"
        return try {
            requireUserId()
            val members = getActiveMemberUids()
            val normalized = GvplUserCatalog.summarizeModulePermissions(permissions)

            if (!employeeId.isNullOrBlank()) {
                val empUpdates = mutableMapOf<String, Any>(
                    "permissions" to normalized,
                    "memberUids" to members,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!memberUid.isNullOrBlank()) {
                    empUpdates["linkedUid"] = memberUid
                }
                workspaceRef.collection("employees").document(employeeId).update(empUpdates).await()
            }

            if (!memberUid.isNullOrBlank()) {
                workspaceRef.collection("members").document(memberUid).update(
                    mapOf(
                        "permissions" to normalized,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCurrencyRatesBatch(
        updates: List<Triple<String, ConfigMasterRecord, Double>>
    ): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/config_masters"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            if (updates.isEmpty()) return Result.success(0)

            val existingSnap = workspaceRef.collection("config_masters")
                .whereEqualTo("masterType", "CURRENCY")
                .get()
                .await()
            val existingIds = existingSnap.documents.map { it.id }.toSet()

            updates.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, rec, newRate) ->
                    val safeDocId = docId.ifBlank { "cfg_cur_${rec.code.lowercase()}" }
                    val ref = workspaceRef.collection("config_masters").document(safeDocId)
                    if (safeDocId in existingIds) {
                        batch.update(
                            ref,
                            mapOf(
                                "name" to rec.name,
                                "code" to rec.code,
                                "symbol" to rec.symbol.ifBlank { rec.subtitle },
                                "subtitle" to rec.symbol.ifBlank { rec.subtitle },
                                "numericA" to newRate,
                                "status" to "ACTIVE",
                                "memberUids" to members,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        val createRec = rec.copy(
                            masterType = "CURRENCY",
                            numericA = newRate,
                            symbol = rec.symbol.ifBlank { rec.subtitle },
                            subtitle = rec.symbol.ifBlank { rec.subtitle },
                            status = "ACTIVE"
                        )
                        batch.set(ref, createRec.toCreateMap(uid, members))
                    }
                }
                batch.commit().await()
            }
            Result.success(updates.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun seedSampleDataset(): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            GvplSampleSeeder.seedAll(db, ErpConstants.WORKSPACE_ID, uid, members)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllSampleRecords(): Result<Unit> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}"
        return try {
            val uid = requireUserId()
            val collections = listOf(
                "config_masters", "employees", "parties", "items",
                "purchase_orders", "store_transactions", "prcs",
                "process_logs", "outsource_challans", "qc_records", "dispatches"
            )
            for (colName in collections) {
                val snap = workspaceRef.collection(colName)
                    .get()
                    .await()
                snap.documents.chunked(350).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
            }
            workspaceRef.update(
                mapOf(
                    "seeded" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun exportFullWorkspaceSnapshotJson(): Result<String> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/backup"
        return try {
            requireUserId()
            val collections = listOf(
                "company_info", "config_masters", "employees", "parties", "items",
                "purchase_orders", "store_transactions", "prcs", "process_logs",
                "outsource_challans", "qc_records", "sales_docs", "dispatches",
                "shift_attendance", "machine_downtime", "finance_vouchers",
                "valve_serials", "bom_definitions", "capa_records", "vendor_rates",
                "factory_expenses", "payroll_records", "gate_and_audit_records",
                "tooling_assets", "qa_compliance_records", "crm_and_service_records",
                "banking_compliance_records", "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders"
            )
            val root = org.json.JSONObject()
            root.put("schemaVersion", "GVPL_NEXUS_BACKUP_V4")
            root.put("workspaceId", ErpConstants.WORKSPACE_ID)
            root.put("exportedAt", java.text.SimpleDateFormat("dd-MM-yyyy HH:mm:ss", java.util.Locale.US).format(java.util.Date()))
            val colsObj = org.json.JSONObject()
            for (col in collections) {
                val snap = workspaceRef.collection(col).get().await()
                val arr = org.json.JSONArray()
                snap.documents.forEach { d ->
                    val data = d.data ?: return@forEach
                    val clean = org.json.JSONObject()
                    clean.put("_id", d.id)
                    data.forEach { (k, v) ->
                        if (k != "createdAt" && k != "updatedAt" && v != null) {
                            when (v) {
                                is List<*> -> clean.put(k, org.json.JSONArray(v))
                                is Map<*, *> -> clean.put(k, org.json.JSONObject(v))
                                is Number, is Boolean, is String -> clean.put(k, v)
                            }
                        }
                    }
                    arr.put(clean)
                }
                colsObj.put(col, arr)
            }
            root.put("collections", colsObj)
            Result.success(root.toString(2))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun restoreFullWorkspaceSnapshotJson(jsonText: String): Result<Int> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/restore"
        return try {
            val uid = requireUserId()
            val members = getActiveMemberUids()
            val root = org.json.JSONObject(jsonText)
            val colsObj = root.optJSONObject("collections")
                ?: return Result.failure(IllegalArgumentException("Invalid GVPL backup file: missing collections node."))
            val allowedCols = setOf(
                "company_info", "config_masters", "employees", "parties", "items",
                "purchase_orders", "store_transactions", "prcs", "process_logs",
                "outsource_challans", "qc_records", "sales_docs", "dispatches",
                "shift_attendance", "machine_downtime", "finance_vouchers",
                "valve_serials", "bom_definitions", "capa_records", "vendor_rates",
                "factory_expenses", "payroll_records", "gate_and_audit_records",
                "tooling_assets", "qa_compliance_records", "crm_and_service_records",
                "banking_compliance_records", "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders"
            )
            var restoredCount = 0
            val keys = colsObj.keys()
            while (keys.hasNext()) {
                val colName = keys.next()
                if (colName !in allowedCols) continue
                val arr = colsObj.optJSONArray(colName) ?: continue
                val docsToWrite = mutableListOf<Pair<String, Map<String, Any>>>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val docId = obj.optString("_id").ifBlank { "${colName}_rst_${System.currentTimeMillis()}_$i" }
                    val map = mutableMapOf<String, Any>()
                    val fKeys = obj.keys()
                    while (fKeys.hasNext()) {
                        val fk = fKeys.next()
                        if (fk == "_id" || fk == "createdAt" || fk == "updatedAt" || fk == "createdBy" || fk == "memberUids") continue
                        val fv = obj.opt(fk)
                        if (fv != null && fv != org.json.JSONObject.NULL) {
                            when (fv) {
                                is org.json.JSONArray -> {
                                    val list = mutableListOf<Any>()
                                    for (j in 0 until fv.length()) {
                                        fv.opt(j)?.let { list.add(it) }
                                    }
                                    map[fk] = list
                                }
                                is org.json.JSONObject -> {
                                    val sub = mutableMapOf<String, Any>()
                                    val sks = fv.keys()
                                    while (sks.hasNext()) {
                                        val sk = sks.next()
                                        fv.opt(sk)?.let { if (it != org.json.JSONObject.NULL) sub[sk] = it }
                                    }
                                    map[fk] = sub
                                }
                                else -> map[fk] = fv
                            }
                        }
                    }
                    map["memberUids"] = members
                    map["createdBy"] = uid
                    map["createdAt"] = FieldValue.serverTimestamp()
                    map["updatedAt"] = FieldValue.serverTimestamp()
                    docsToWrite.add(docId to map)
                }
                docsToWrite.chunked(300).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { (id, payload) ->
                        batch.set(workspaceRef.collection(colName).document(id), payload)
                    }
                    batch.commit().await()
                    restoredCount += chunk.size
                }
            }
            Result.success(restoredCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveValveSerialCounterConfig(
        prefix: String,
        padLength: Int,
        lastSeq: Long,
        overrideAuditReason: String,
        actorName: String,
        members: List<String>
    ): Result<ValveSerialCounterConfig> {
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/system_counters/${ValveSerialCounterEngine.COUNTER_DOC_ID}"
        return try {
            val uid = requireUserId()
            val cleanPrefix = ValveSerialCounterEngine.sanitizePrefix(prefix)
            val cleanPad = ValveSerialCounterEngine.clampPadLength(padLength)
            val cleanSeq = lastSeq.coerceAtLeast(0L)
            val cleanReason = overrideAuditReason.trim().take(300)
            val cleanActor = actorName.trim().take(120)
            val memberList = members.ifEmpty { listOf(uid) }
            val counterRef = db.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                .collection("system_counters").document(ValveSerialCounterEngine.COUNTER_DOC_ID)

            db.runTransaction { tx ->
                val snap = tx.get(counterRef)
                if (snap.exists()) {
                    tx.update(
                        counterRef,
                        mapOf(
                            "prefix" to cleanPrefix,
                            "padLength" to cleanPad,
                            "lastSeq" to cleanSeq,
                            "updatedByName" to cleanActor,
                            "overrideAuditReason" to cleanReason,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        counterRef,
                        mapOf(
                            "counterType" to "VALVE_SERIAL",
                            "prefix" to cleanPrefix,
                            "padLength" to cleanPad,
                            "lastSeq" to cleanSeq,
                            "updatedByName" to cleanActor,
                            "overrideAuditReason" to cleanReason,
                            "lastReservedRange" to "",
                            "memberUids" to memberList,
                            "createdBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            Result.success(
                ValveSerialCounterConfig(
                    prefix = cleanPrefix,
                    padLength = cleanPad,
                    lastSeq = cleanSeq,
                    updatedByName = cleanActor,
                    overrideAuditReason = cleanReason
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun reserveValveSerialSequence(
        count: Int,
        actorName: String,
        members: List<String>
    ): Result<List<String>> {
        if (count <= 0) return Result.success(emptyList())
        val path = "workspaces/${ErpConstants.WORKSPACE_ID}/system_counters/${ValveSerialCounterEngine.COUNTER_DOC_ID}"
        return try {
            val uid = requireUserId()
            val cleanActor = actorName.trim().take(120)
            val memberList = members.ifEmpty { listOf(uid) }
            val counterRef = db.collection("workspaces").document(ErpConstants.WORKSPACE_ID)
                .collection("system_counters").document(ValveSerialCounterEngine.COUNTER_DOC_ID)

            val allocated = db.runTransaction { tx ->
                val snap = tx.get(counterRef)
                val prefix = if (snap.exists()) {
                    ValveSerialCounterEngine.sanitizePrefix(snap.getString("prefix"))
                } else {
                    ValveSerialCounterEngine.DEFAULT_PREFIX
                }
                val padLength = if (snap.exists()) {
                    ValveSerialCounterEngine.clampPadLength((snap.getLong("padLength") ?: 4L).toInt())
                } else {
                    ValveSerialCounterEngine.DEFAULT_PAD_LENGTH
                }
                val currentSeq = if (snap.exists()) {
                    (snap.getLong("lastSeq") ?: 0L).coerceAtLeast(0L)
                } else {
                    0L
                }
                val startSeq = currentSeq + 1L
                val endSeq = currentSeq + count.toLong()
                val serials = ValveSerialCounterEngine.generateSequentialSerials(prefix, startSeq, count, padLength)
                val rangeSummary = ValveSerialCounterEngine.formatSerialRangeSummary(serials).take(120)

                if (snap.exists()) {
                    tx.update(
                        counterRef,
                        mapOf(
                            "lastSeq" to endSeq,
                            "updatedByName" to cleanActor,
                            "lastReservedRange" to rangeSummary,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        counterRef,
                        mapOf(
                            "counterType" to "VALVE_SERIAL",
                            "prefix" to prefix,
                            "padLength" to padLength,
                            "lastSeq" to endSeq,
                            "updatedByName" to cleanActor,
                            "overrideAuditReason" to "",
                            "lastReservedRange" to rangeSummary,
                            "memberUids" to memberList,
                            "createdBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                serials
            }.await()

            Result.success(allocated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}


