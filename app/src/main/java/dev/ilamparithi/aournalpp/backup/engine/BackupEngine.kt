package dev.ilamparithi.aournalpp.backup.engine

import android.content.Context
import android.util.Log
import dev.ilamparithi.aournalpp.backup.db.SyncDatabase
import dev.ilamparithi.aournalpp.backup.db.SyncMetadataDao
import dev.ilamparithi.aournalpp.backup.db.SyncMetadataEntity
import dev.ilamparithi.aournalpp.backup.model.BackupScope
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionAction
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionPolicy
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionReport
import dev.ilamparithi.aournalpp.backup.model.CustomFolderMapping
import dev.ilamparithi.aournalpp.backup.model.DeviceIdentity
import dev.ilamparithi.aournalpp.backup.model.FileConflictGroup
import dev.ilamparithi.aournalpp.backup.model.FileConflictResolution
import dev.ilamparithi.aournalpp.backup.model.FileVersionItem
import dev.ilamparithi.aournalpp.backup.model.FileVersionSource
import dev.ilamparithi.aournalpp.backup.model.LocalDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification
import dev.ilamparithi.aournalpp.backup.model.RemoteDeletionPolicy
import dev.ilamparithi.aournalpp.backup.model.RemoteFileMetadata
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.model.SyncResult
import dev.ilamparithi.aournalpp.backup.model.TransferDirection
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import dev.ilamparithi.aournalpp.backup.provider.CloudStorageProvider
import dev.ilamparithi.aournalpp.backup.provider.StorageProviderFactory
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.scanner.BackupScanner
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.runtime.CrossProcessLock
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Core coordinator of the Aournal++ Cloud Synchronization subsystem.
 * Implements deterministic 3-way reconciliation, tombstone deletion tracking,
 * and decentralized multi-endpoint symmetry per CLOUD_SYNC_SPECIFICATION.md.
 */
class BackupEngine(
    private val context: Context,
    private val env: LinuxEnvironment? = null,
    private val vault: CredentialsVault = CredentialsVault.getInstance(context),
    private val syncDb: SyncDatabase = SyncDatabase.getInstance(context),
    private val conflictManager: ConflictPersistenceManager = ConflictPersistenceManager.getInstance(context),
    private val onNotesChanged: (suspend () -> Unit)? = {
        dev.ilamparithi.aournalpp.data.DocumentRepository.invalidateAllCaches()
        dev.ilamparithi.aournalpp.data.DocumentRepository.getInstance(context).syncAudioFolderIndex()
    }
) {
    companion object {
        private const val TAG = "BackupEngine"
        const val COMPLETE_BACKUP_REMOTE_ROOT = "Aournalpp"
        private const val SYNC_LOCK_FILE_NAME = "aournal_cloud_sync.lock"

        fun getCompleteBackupRemoteRoot(service: ServiceConfig): String {
            val base = service.remoteBasePath.trim().trim('/')
            return if (base.isNotEmpty()) base else COMPLETE_BACKUP_REMOTE_ROOT
        }

        /**
         * Pure selector choosing the default remote device config profile to pre-select
         * during onboarding restoration: prefers the exact matching [currentDeviceId],
         * otherwise falls back to the most recently synced profile.
         */
        fun pickDefaultDeviceConfigProfile(
            profiles: List<RemoteDeviceConfigProfile>,
            currentDeviceId: String
        ): RemoteDeviceConfigProfile? {
            if (profiles.isEmpty()) return null
            return profiles.firstOrNull { it.deviceId == currentDeviceId }
                ?: profiles.maxByOrNull { it.lastSyncedAtEpochMs }
        }

        fun isConfigFile(pathOrName: String): Boolean = ConfigDiffSyncEngine.isConfigFile(pathOrName)
        fun isTextBasedFile(pathOrName: String): Boolean = ConfigDiffSyncEngine.isTextBasedFile(pathOrName)
        fun hasContentChanges(f1: File, f2: File): Boolean = ConfigDiffSyncEngine.hasContentChanges(f1, f2)

        /**
         * Determines whether a relative path belongs to the requested restore scope.
         * Folder metadata (`.aoppfolder`) travels with notes so restored folders keep their
         * colors, icons, and sorting even when device configs are restored separately.
         */
        fun shouldIncludeInRestoreScope(
            relPath: String,
            restoreNotes: Boolean,
            restoreConfigs: Boolean
        ): Boolean {
            val normalized = relPath.trim().replace('\\', '/')
            val isFolderMeta = normalized == ".aoppfolder" || normalized.endsWith("/.aoppfolder")
            if (isFolderMeta) {
                return restoreNotes || restoreConfigs
            }
            val isCfg = isConfigFile(normalized)
            return if (isCfg) restoreConfigs else restoreNotes
        }

        /**
         * Returns true when a remote listing error represents a genuinely missing directory
         * (e.g., HTTP 404 or "no such file/directory") rather than an auth, network, or server error.
         */
        fun isRemoteNotFoundError(throwable: Throwable?): Boolean {
            val msg = throwable?.message.orEmpty()
            return msg.contains("404") ||
                msg.contains("not found", ignoreCase = true) ||
                msg.contains("no such", ignoreCase = true) ||
                msg.contains("does not exist", ignoreCase = true) ||
                msg.contains("550")
        }

        internal fun buildTransferId(
            directionPrefix: String,
            serviceId: String,
            scope: String,
            relativePath: String
        ): String = "${directionPrefix}_${serviceId}_${scope}_${relativePath.hashCode()}"

        /**
         * Resolves and bounds-checks a subpath strictly within the designated base directory.
         * Throws SecurityException on canonical path traversal attempts (SEC-03).
         */
        fun resolveSafeChild(baseDir: File, subPath: String): File {
            val cleanSubPath = subPath.trim().trim('/')
            if (cleanSubPath.isEmpty()) {
                throw SecurityException("Empty subpath provided")
            }
            val canonicalBase = baseDir.canonicalFile
            val targetFile = File(baseDir, cleanSubPath)
            val canonicalTarget = targetFile.canonicalFile
            if (!canonicalTarget.toPath().startsWith(canonicalBase.toPath())) {
                throw SecurityException("Path traversal detected: subpath '$subPath' escapes base directory '${baseDir.path}'")
            }
            return canonicalTarget
        }

        /**
         * Resolves a sync relative path to its local destination within [notesDir],
         * keeping `.config/...` files under `<notesDir>/.config/...` rather than
         * nesting them inside `xournalConfigDir`.
         */
        fun resolveLocalDestination(notesDir: File, relativePath: String): File {
            return when {
                relativePath.startsWith("Notes/") -> {
                    val sub = relativePath.removePrefix("Notes/").trim('/')
                    resolveSafeChild(notesDir, sub)
                }

                relativePath.startsWith(".config/") -> {
                    val sub = relativePath.removePrefix(".config/").trim('/')
                    resolveSafeChild(File(notesDir, ".config"), sub)
                }

                else -> resolveSafeChild(notesDir, relativePath)
            }
        }

        /**
         * Validates that a conflict target path lies strictly within [notesDir] or one of the
         * configured [customMappingDirs], preventing SEC-03 path traversal.
         */
        fun validateConflictTargetPath(
            notesDir: File,
            customMappingDirs: List<File>,
            candidatePath: String
        ): File {
            val candidate = File(candidatePath).canonicalFile
            val allowedBases = listOf(notesDir.canonicalFile) + customMappingDirs.map { it.canonicalFile }
            val allowed = allowedBases.any { base ->
                val prefix = base.path.trimEnd(File.separatorChar) + File.separatorChar
                candidate.path.startsWith(prefix)
            }
            if (!allowed) {
                throw SecurityException("Conflict target path escapes allowed storage roots: $candidatePath")
            }
            return candidate
        }

        internal fun hasRemoteFileChanged(
            base: SyncMetadataEntity?,
            remote: RemoteFileMetadata
        ): Boolean {
            if (base == null) return true
            val baseHash = base.remoteHash?.takeIf { it.isNotBlank() }
            val remoteHash = remote.contentHash?.takeIf { it.isNotBlank() }
            if (baseHash != null && remoteHash != null) {
                return baseHash != remoteHash
            }
            if (base.sizeBytes != remote.sizeBytes) return true
            return if (base.remoteLastModified > 0L && remote.lastModifiedEpochMs > 0L) {
                kotlin.math.abs(base.remoteLastModified - remote.lastModifiedEpochMs) > 2000L
            } else {
                false
            }
        }

        /**
         * Executes items concurrently with dynamic worker scaling based on [concurrencyFlow].
         * If concurrency is adjusted during execution (e.g. from UI settings), workers scale up
         * immediately or scale down gracefully as in-flight items complete.
         */
        internal suspend fun <T> processWithDynamicConcurrency(
            items: List<T>,
            concurrencyFlow: StateFlow<Int> = FileTransferQueueManager.concurrencyWorkers,
            processItem: suspend (T) -> Unit
        ) = coroutineScope {
            if (items.isEmpty()) return@coroutineScope

            val totalItems = items.size
            val processedItems = AtomicInteger(0)

            val channel = Channel<T>(Channel.UNLIMITED)
            for (item in items) {
                channel.send(item)
            }
            channel.close()

            val activeWorkers = AtomicInteger(0)
            lateinit var supervisor: Job

            fun launchWorker() {
                launch {
                    try {
                        while (isActive) {
                            if (activeWorkers.get() > concurrencyFlow.value.coerceIn(1, 4)) {
                                // Target concurrency reduced: worker gracefully steps down
                                break
                            }
                            val receive = channel.receiveCatching()
                            if (receive.isClosed) {
                                break
                            }
                            val item = receive.getOrNull() ?: break
                            try {
                                processItem(item)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Log.e(TAG, "Error in dynamic concurrency worker", e)
                            } finally {
                                val finished = processedItems.incrementAndGet()
                                if (finished >= totalItems) {
                                    supervisor.cancel()
                                }
                            }
                        }
                    } finally {
                        val remaining = activeWorkers.decrementAndGet()
                        if (remaining == 0 && processedItems.get() >= totalItems) {
                            supervisor.cancel()
                        } else if (processedItems.get() < totalItems && activeWorkers.get() < concurrencyFlow.value.coerceIn(
                                1,
                                4
                            )
                        ) {
                            val current = activeWorkers.incrementAndGet()
                            if (current <= concurrencyFlow.value.coerceIn(1, 4)) {
                                launchWorker()
                            } else {
                                activeWorkers.decrementAndGet()
                            }
                        }
                    }
                }
            }

            supervisor = launch {
                concurrencyFlow.collect { desired ->
                    val target = desired.coerceIn(1, 4)
                    while (activeWorkers.get() < target && processedItems.get() < totalItems) {
                        val current = activeWorkers.incrementAndGet()
                        if (current <= target) {
                            launchWorker()
                        } else {
                            activeWorkers.decrementAndGet()
                            break
                        }
                    }
                }
            }
        }
    }

    private val reconciler = ThreeWayReconciler()
    private val circuitBreaker = MassDeletionCircuitBreaker()
    private val syncDao: SyncMetadataDao get() = syncDb.syncMetadataDao()
    private val syncLockFile get() = File(context.filesDir, SYNC_LOCK_FILE_NAME)

    suspend fun testConnection(serviceConfig: ServiceConfig): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val provider = getStorageProvider(serviceConfig)
            try {
                provider.testConnection().getOrThrow()
            } finally {
                provider.disconnect()
            }
        }
    }

    /**
     * Executes the complete bidirectional synchronization pipeline for a given service.
     */
    suspend fun performSync(
        serviceConfig: ServiceConfig,
        concurrency: Int? = null,
        restoreOnly: Boolean = false,
        restoreNotes: Boolean = true,
        restoreConfigs: Boolean = true,
        configDeviceIdOverride: String? = null,
        conflictPolicyOverride: ConflictResolutionPolicy? = null,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): SyncResult = withContext(Dispatchers.IO) {
        if (concurrency != null) {
            FileTransferQueueManager.setConcurrencyWorkers(concurrency)
        }
        val startTime = System.currentTimeMillis()
        val environment = env ?: LinuxEnvironment(context)
        val lock = CrossProcessLock.tryAcquire(syncLockFile)
        if (lock == null) {
            Log.w(TAG, "Sync aborted: CrossProcessLock already active for ${serviceConfig.name}")
            return@withContext SyncResult(
                serviceId = serviceConfig.id,
                serviceName = serviceConfig.name,
                errors = listOf("Sync already active")
            )
        }

        val provider = getStorageProvider(serviceConfig)
        val useWorkerPool = serviceConfig.allowParallelConnections &&
            (serviceConfig.providerType == StorageProviderType.FTP || serviceConfig.providerType == StorageProviderType.SFTP)
        val idleWorkerProviders = java.util.concurrent.ConcurrentLinkedQueue<CloudStorageProvider>()
        val allWorkerProviders = Collections.synchronizedList(mutableListOf<CloudStorageProvider>())

        suspend fun <R> withTransferProvider(block: suspend (CloudStorageProvider) -> R): R {
            if (!useWorkerPool) return block(provider)
            val pooled = idleWorkerProviders.poll() ?: getStorageProvider(serviceConfig).also {
                allWorkerProviders.add(it)
            }
            return try {
                block(pooled)
            } finally {
                idleWorkerProviders.offer(pooled)
            }
        }

        FileTransferQueueManager.setSyncActive(true)
        FileTransferQueueManager.setSyncStatusMessage("Connecting to ${serviceConfig.name}…")
        updateSyncActiveFlag(true, serviceConfig.name)

        try {
            // Verify reachability
            check(provider.testConnection().getOrThrow()) { "Connection test failed for ${serviceConfig.name}" }

            // Re-scope legacy .config/ and .aoppfolder rows from 'notes' to 'config'
            syncDao.migrateConfigScopes()

            val remoteRoot = getCompleteBackupRemoteRoot(serviceConfig)
            val deviceId = DeviceIdentity.getDeviceId(context)
            val effectiveConfigDeviceId = configDeviceIdOverride?.takeIf { it.isNotBlank() } ?: deviceId

            // Step 0: Legacy Remote Migration (Section 3.1) - skip during restore-only flows
            if (!restoreOnly) {
                migrateLegacyRemoteConfigIfNeeded(provider, remoteRoot, deviceId)
            }

            // Step 1 & 2: Discover and Reconcile across Complete Backup and Custom Mappings
            FileTransferQueueManager.setSyncStatusMessage("Discovering files on ${serviceConfig.name}…")
            val scanner = BackupScanner(environment, vault.getExclusionFilter())
            val baseEntities = syncDao.getAllForService(serviceConfig.id)
            val baseMap = baseEntities.associateBy { "${it.scope}:${it.relativePath}" }

            val allPlans = mutableListOf<ReconciliationPlan>()

            // Domain A: Complete Backup (Notes & Config)
            if (serviceConfig.isCompleteBackupEnabled && (restoreNotes || restoreConfigs)) {
                fun matchesRestoreScope(relPath: String): Boolean =
                    shouldIncludeInRestoreScope(relPath, restoreNotes, restoreConfigs)
                val baseCompleteMap = if (restoreOnly) {
                    // During an explicit restore, compare local state directly against remote so
                    // stale metadata rows can never classify missing local notes as deletions.
                    emptyMap()
                } else {
                    baseEntities
                        .filter { (it.scope == BackupScope.NOTES.id || it.scope == BackupScope.CONFIG.id) && matchesRestoreScope(it.relativePath) }
                        .associateBy { it.relativePath }
                }
                val scannedComplete = scanner.scanCompleteBackup(baseCompleteMap)
                val localCompleteMap = scannedComplete
                    .filter { matchesRestoreScope(it.relativePath) }
                    .associate { scanned ->
                        scanned.relativePath to LocalFileState(
                            relativePath = scanned.relativePath,
                            file = scanned.file,
                            sizeBytes = scanned.sizeBytes,
                            lastModifiedEpochMs = scanned.lastModified,
                            sha256 = scanned.sha256
                        )
                    }
                val remoteCompleteMap = discoverRemoteNotesAndConfigs(
                    provider = provider,
                    remoteRoot = remoteRoot,
                    service = serviceConfig,
                    deviceId = effectiveConfigDeviceId,
                    includeNotes = restoreNotes,
                    includeConfigs = restoreConfigs
                ).filterKeys { matchesRestoreScope(it) }

                val planComplete = reconciler.reconcile(
                    serviceConfig = serviceConfig,
                    scope = BackupScope.NOTES.id,
                    localFiles = localCompleteMap,
                    baseMetadata = baseCompleteMap,
                    remoteFiles = remoteCompleteMap,
                    resolveRemotePath = { relPath ->
                        resolveRemotePathForRel(remoteRoot, effectiveConfigDeviceId, relPath)
                    }
                )
                allPlans.add(planComplete)
            }

            // Domain B: Custom Mappings (skipped during restore-only flows)
            if (!restoreOnly) {
                for (mapping in serviceConfig.customMappings.filter { it.isEnabled }) {
                    val mappingScope = "custom_${mapping.id}"
                    val baseCustomMap = baseEntities
                        .filter { it.scope == mappingScope }
                        .associateBy { it.relativePath }
                    val scannedCustom = scanner.scanCustomMapping(mapping, baseCustomMap)
                    val localCustomMap = scannedCustom.associate { scanned ->
                        scanned.relativePath to LocalFileState(
                            relativePath = scanned.relativePath,
                            file = scanned.file,
                            sizeBytes = scanned.sizeBytes,
                            lastModifiedEpochMs = scanned.lastModified,
                            sha256 = scanned.sha256
                        )
                    }
                    val remoteCustomMap = discoverRemoteCustomMappingFiles(provider, mapping)

                    val planCustom = reconciler.reconcile(
                        serviceConfig = serviceConfig,
                        scope = mappingScope,
                        localFiles = localCustomMap,
                        baseMetadata = baseCustomMap,
                        remoteFiles = remoteCustomMap,
                        resolveRemotePath = { relPath ->
                            "${mapping.remoteFolderPath.trimEnd('/')}/$relPath"
                        }
                    )
                    allPlans.add(planCustom)
                }
            }

            val cleanDownloads = allPlans.flatMap { it.cleanDownloads }.toMutableList()
            val cleanUploads = if (restoreOnly) emptyList() else allPlans.flatMap { it.cleanUploads }
            val remoteDeletions = if (restoreOnly) emptyList() else allPlans.flatMap { it.remoteDeletions }
            val localDeletions = if (restoreOnly) emptyList() else allPlans.flatMap { it.localDeletions }
            val rawConflicts = allPlans.flatMap { it.conflicts }
            val tombstonesToPurge = if (restoreOnly) emptyList() else allPlans.flatMap { it.tombstonesToPurge }
            val alignedWithoutTransfer = allPlans.flatMap { it.alignedWithoutTransfer }.toMutableList()

            // Semantic configuration diffing (spec Section 4.3): Filter out false conflicts where semantic content is identical
            val conflicts = mutableListOf<FileConflictGroup>()
            for (conflict in rawConflicts) {
                if (isConfigFile(conflict.relativePath) || isTextBasedFile(conflict.relativePath)) {
                    val remoteVer = conflict.remoteVersions.firstOrNull { it.remotePath != null }
                    val localPath =
                        conflict.localFilePath?.takeIf { it.isNotEmpty() } ?: conflict.localVersion?.localFilePath ?: ""
                    val localFile = if (localPath.isNotEmpty()) File(localPath) else null
                    if (localFile != null && localFile.exists() && remoteVer?.remotePath != null) {
                        val tempDiffFile = File(context.cacheDir, "diff_check_${UUID.randomUUID()}_${localFile.name}")
                        try {
                            val dl = provider.downloadFile(remoteVer.remotePath, tempDiffFile) { _, _ -> }
                            if (dl.isSuccess && tempDiffFile.exists()) {
                                val hasChanges = hasContentChanges(localFile, tempDiffFile)
                                if (!hasChanges) {
                                    Log.i(
                                        TAG,
                                        "Suppressed false conflict via semantic diff for config/text file: ${conflict.relativePath}"
                                    )
                                    syncDao.insertOrUpdate(
                                        SyncMetadataEntity(
                                            serviceId = serviceConfig.id,
                                            relativePath = conflict.relativePath,
                                            scope = if (conflict.relativePath.startsWith(".config")) BackupScope.CONFIG.id else BackupScope.NOTES.id,
                                            localSha256 = conflict.localVersion?.contentHash?.takeIf { it.length == 64 }
                                                ?: BackupScanner.calculateSha256(localFile),
                                            remoteHash = remoteVer.contentHash,
                                            localLastModified = localFile.lastModified(),
                                            remoteLastModified = remoteVer.lastModifiedEpochMs,
                                            sizeBytes = localFile.length(),
                                            lastSyncedAt = System.currentTimeMillis(),
                                            deviceId = deviceId,
                                            isDeletedLocally = false,
                                            isDeletedRemotely = false,
                                            tombstoneEpochMs = 0L,
                                            syncStatus = "IN_SYNC"
                                        )
                                    )
                                    alignedWithoutTransfer.add(
                                        ReconciliationPlanItem(
                                            relativePath = conflict.relativePath,
                                            scope = if (conflict.relativePath.startsWith(".config")) BackupScope.CONFIG.id else BackupScope.NOTES.id,
                                            classification = ReconciliationClassification.IN_SYNC,
                                            localState = null,
                                            baseState = null,
                                            remoteState = null,
                                            resolvedRemotePath = remoteVer.remotePath
                                        )
                                    )
                                    continue
                                }
                            }
                        } finally {
                            tempDiffFile.delete()
                        }
                    }
                }
                if (conflictPolicyOverride != null && conflictPolicyOverride != ConflictResolutionPolicy.ASK_USER) {
                    val remoteVer = conflict.remoteVersions.firstOrNull { !it.isDeleted && it.remotePath != null }
                    val localVer = conflict.localVersion
                    val shouldDownloadRemote = when (conflictPolicyOverride) {
                        ConflictResolutionPolicy.OVERWRITE_LOCAL -> remoteVer != null
                        ConflictResolutionPolicy.KEEP_NEWER ->
                            remoteVer != null && remoteVer.lastModifiedEpochMs > (localVer?.lastModifiedEpochMs ?: 0L)
                        ConflictResolutionPolicy.SKIP_CONFLICTS -> false
                        ConflictResolutionPolicy.ASK_USER -> false
                    }
                    if (shouldDownloadRemote && remoteVer?.remotePath != null) {
                        val scope = if (conflict.relativePath.startsWith(".config")) BackupScope.CONFIG.id else BackupScope.NOTES.id
                        val localFile = (conflict.localFilePath?.takeIf { it.isNotEmpty() } ?: localVer?.localFilePath)
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { File(it) }
                        val localState = localFile?.takeIf { it.exists() }?.let {
                            LocalFileState(
                                relativePath = conflict.relativePath,
                                file = it,
                                sizeBytes = it.length(),
                                lastModifiedEpochMs = it.lastModified(),
                                sha256 = localVer?.contentHash?.takeIf { h -> h.length == 64 }
                            )
                        }
                        cleanDownloads.add(
                            ReconciliationPlanItem(
                                relativePath = conflict.relativePath,
                                scope = scope,
                                classification = ReconciliationClassification.CLEAN_REMOTE_MOD,
                                localState = localState,
                                baseState = null,
                                remoteState = RemoteFileMetadata(
                                    remotePath = remoteVer.remotePath,
                                    isDirectory = false,
                                    sizeBytes = remoteVer.sizeBytes,
                                    lastModifiedEpochMs = remoteVer.lastModifiedEpochMs,
                                    contentHash = remoteVer.contentHash
                                ),
                                resolvedRemotePath = remoteVer.remotePath
                            )
                        )
                    }
                    continue
                }
                conflicts.add(conflict)
            }

            val totalCandidateDeletions = if (restoreOnly) 0 else allPlans.sumOf { it.totalCandidateDeletions }
            val totalRepoCount =
                allPlans.sumOf {
                    it.cleanUploads.size + it.cleanDownloads.size + it.alignedWithoutTransfer.size + it.conflicts.size +
                        if (restoreOnly) 0 else it.totalCandidateDeletions
                }

            // Step 4: Evaluate Mass-Deletion Circuit Breaker (Section 6.3) - never trip during restoreOnly
            val cbEval = if (restoreOnly) {
                CircuitBreakerEvaluation(
                    isTripped = false,
                    candidateDeletionCount = 0,
                    totalRepositoryCount = totalRepoCount,
                    deletionPercentage = 0.0
                )
            } else {
                circuitBreaker.evaluate(serviceConfig, totalCandidateDeletions, totalRepoCount)
            }

            val filesUploaded = AtomicInteger(0)
            val filesDownloaded = AtomicInteger(0)
            var filesDeletedLocally = 0
            var filesDeletedRemotely = 0
            var filesSkipped = alignedWithoutTransfer.size
            val filesFailed = AtomicInteger(0)
            val totalBytesTransferred = AtomicLong(0L)
            val errors = Collections.synchronizedList(mutableListOf<String>())

            if (!restoreOnly) {
                if (cbEval.isTripped) {
                    Log.w(TAG, "Mass deletion halted by circuit breaker for ${serviceConfig.name}: ${cbEval.reason}")
                    errors.add("Mass deletion circuit breaker tripped: ${cbEval.reason}")
                    val candidates = (remoteDeletions + localDeletions).map { item ->
                        dev.ilamparithi.aournalpp.notifications.MassDeletionCandidate(
                            relativePath = item.relativePath,
                            scope = item.scope,
                            resolvedRemotePath = item.resolvedRemotePath,
                            classificationName = item.classification.name
                        )
                    }
                    dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context)
                        .recordMassDeletionHold(
                            serviceId = serviceConfig.id,
                            serviceName = serviceConfig.name,
                            pendingCount = totalCandidateDeletions,
                            candidates = candidates
                        )
                } else {
                    dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context)
                        .clearMassDeletionHold(serviceConfig.id)
                }
            }

            // Enqueue all planned transfers upfront so Cloud tab & onboarding pill display
            // accurate Queued / Total counts and overall progress immediately.
            val plannedDownloadItems = cleanDownloads.mapNotNull { item ->
                val remoteMeta = item.remoteState ?: return@mapNotNull null
                val destFile = resolveDestinationForItem(environment, item, serviceConfig.customMappings)
                val transferId = buildTransferId("dl", serviceConfig.id, item.scope, item.relativePath)
                Triple(item, destFile, TransferItem(
                    id = transferId,
                    serviceId = serviceConfig.id,
                    serviceName = serviceConfig.name,
                    localFilePath = destFile.absolutePath,
                    remotePath = item.resolvedRemotePath,
                    fileName = destFile.name,
                    direction = TransferDirection.DOWNLOAD,
                    totalBytes = remoteMeta.sizeBytes,
                    scope = item.scope,
                    relativePath = item.relativePath
                ))
            }
            val plannedUploadItems = cleanUploads.mapNotNull { item ->
                val localState = item.localState ?: return@mapNotNull null
                val transferId = buildTransferId("ul", serviceConfig.id, item.scope, item.relativePath)
                Pair(item, TransferItem(
                    id = transferId,
                    serviceId = serviceConfig.id,
                    serviceName = serviceConfig.name,
                    localFilePath = localState.file.absolutePath,
                    remotePath = item.resolvedRemotePath,
                    fileName = localState.file.name,
                    direction = TransferDirection.UPLOAD,
                    totalBytes = localState.sizeBytes,
                    scope = item.scope,
                    relativePath = item.relativePath
                ))
            }
            val allPlannedQueueItems = plannedDownloadItems.map { it.third } + plannedUploadItems.map { it.second }
            if (allPlannedQueueItems.isNotEmpty()) {
                FileTransferQueueManager.enqueueAll(allPlannedQueueItems)
                FileTransferQueueManager.setSyncStatusMessage(
                    if (restoreOnly) "Restoring ${allPlannedQueueItems.size} file(s) from ${serviceConfig.name}…"
                    else "Syncing ${allPlannedQueueItems.size} file(s) with ${serviceConfig.name}…"
                )
            } else {
                FileTransferQueueManager.setSyncStatusMessage(null)
            }

            val totalTransfersCount = allPlannedQueueItems.size
            val completedTransfersCounter = AtomicInteger(0)

            // Step 5: Execute Clean Ingress (Downloads)
            processWithDynamicConcurrency(plannedDownloadItems) { (item, destFile, transferItem) ->
                val remoteMeta = item.remoteState ?: return@processWithDynamicConcurrency
                destFile.parentFile?.mkdirs()

                val transferId = transferItem.id
                FileTransferQueueManager.markStarted(transferId)

                val dlResult = withTransferProvider { workerProvider ->
                    workerProvider.downloadFile(item.resolvedRemotePath, destFile) { transferred, total ->
                        FileTransferQueueManager.updateProgress(transferId, transferred, total)
                    }
                }

                if (dlResult.isSuccess) {
                    if (remoteMeta.lastModifiedEpochMs > 0L) {
                        destFile.setLastModified(remoteMeta.lastModifiedEpochMs)
                    }
                    val localSha =
                        if (remoteMeta.contentHash?.length == 64) remoteMeta.contentHash else BackupScanner.calculateSha256(
                            destFile
                        )
                    syncDao.insertOrUpdate(
                        SyncMetadataEntity(
                            serviceId = serviceConfig.id,
                            relativePath = item.relativePath,
                            scope = item.scope,
                            localSha256 = localSha,
                            remoteHash = remoteMeta.contentHash,
                            localLastModified = destFile.lastModified(),
                            remoteLastModified = remoteMeta.lastModifiedEpochMs,
                            sizeBytes = destFile.length(),
                            lastSyncedAt = System.currentTimeMillis(),
                            deviceId = deviceId,
                            isDeletedLocally = false,
                            isDeletedRemotely = false,
                            tombstoneEpochMs = 0L,
                            syncStatus = "IN_SYNC"
                        )
                    )
                    FileTransferQueueManager.markCompleted(transferId)
                    filesDownloaded.incrementAndGet()
                    totalBytesTransferred.addAndGet(destFile.length())
                } else {
                    val err = dlResult.exceptionOrNull()?.message ?: "Download failed"
                    FileTransferQueueManager.markFailed(transferId, err)
                    errors.add("Download ${item.relativePath}: $err")
                    filesFailed.incrementAndGet()
                }
                val done = completedTransfersCounter.incrementAndGet()
                onProgress?.invoke(done, totalTransfersCount, destFile.name)
            }

            // Step 6: Execute Clean Egress (Uploads)
            processWithDynamicConcurrency(plannedUploadItems) { (item, transferItem) ->
                val localState = item.localState ?: return@processWithDynamicConcurrency
                val transferId = transferItem.id
                FileTransferQueueManager.markStarted(transferId)

                val ulResult = withTransferProvider { workerProvider ->
                    workerProvider.uploadFile(localState.file, item.resolvedRemotePath) { transferred, total ->
                        FileTransferQueueManager.updateProgress(transferId, transferred, total)
                    }
                }

                if (ulResult.isSuccess) {
                    val mtimeSeconds = (localState.lastModifiedEpochMs / 1000L).coerceAtLeast(0L)
                    val expectedRemoteMtime = mtimeSeconds * 1000L
                    syncDao.insertOrUpdate(
                        SyncMetadataEntity(
                            serviceId = serviceConfig.id,
                            relativePath = item.relativePath,
                            scope = item.scope,
                            localSha256 = localState.sha256,
                            remoteHash = ulResult.getOrNull(),
                            localLastModified = localState.lastModifiedEpochMs,
                            remoteLastModified = expectedRemoteMtime,
                            sizeBytes = localState.sizeBytes,
                            lastSyncedAt = System.currentTimeMillis(),
                            deviceId = deviceId,
                            isDeletedLocally = false,
                            isDeletedRemotely = false,
                            tombstoneEpochMs = 0L,
                            syncStatus = "IN_SYNC"
                        )
                    )
                    FileTransferQueueManager.markCompleted(transferId)
                    filesUploaded.incrementAndGet()
                    totalBytesTransferred.addAndGet(localState.sizeBytes)
                } else {
                    val err = ulResult.exceptionOrNull()?.message ?: "Upload failed"
                    FileTransferQueueManager.markFailed(transferId, err)
                    errors.add("Upload ${item.relativePath}: $err")
                    filesFailed.incrementAndGet()
                }
                val done = completedTransfersCounter.incrementAndGet()
                onProgress?.invoke(done, totalTransfersCount, localState.file.name)
            }

            // Step 7: Execute Remote Deletions (if not halted by circuit breaker)
            if (!cbEval.isTripped) {
                for (item in remoteDeletions) {
                    when (serviceConfig.remoteDeletionPolicy) {
                        RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH -> {
                            val res = provider.moveToTrash(item.resolvedRemotePath)
                            if (res.isSuccess) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedRemotely++
                            } else {
                                errors.add("Trash remote ${item.relativePath}: ${res.exceptionOrNull()?.message}")
                            }
                        }

                        RemoteDeletionPolicy.DELETE_PERMANENTLY -> {
                            val res = provider.deleteFile(item.resolvedRemotePath)
                            if (res.isSuccess) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedRemotely++
                            } else {
                                errors.add("Delete remote ${item.relativePath}: ${res.exceptionOrNull()?.message}")
                            }
                        }

                        RemoteDeletionPolicy.ASK_USER -> {
                            FileTransferQueueManager.enqueue(
                                TransferItem(
                                    id = "del_rem_${serviceConfig.id}_${item.scope}_${item.relativePath.hashCode()}",
                                    serviceId = serviceConfig.id,
                                    serviceName = serviceConfig.name,
                                    localFilePath = "",
                                    remotePath = item.resolvedRemotePath,
                                    fileName = File(item.relativePath).name,
                                    direction = TransferDirection.TRASH_REMOTE,
                                    totalBytes = 0L,
                                    status = TransferStatus.PENDING_APPROVAL,
                                    scope = item.scope,
                                    relativePath = item.relativePath
                                )
                            )
                        }

                        RemoteDeletionPolicy.DETACH_AND_KEEP_REMOTE -> {
                            syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                        }
                    }
                }

                // Step 8: Execute Local Deletions
                for (item in localDeletions) {
                    val targetFile = resolveDestinationForItem(environment, item, serviceConfig.customMappings)
                    when (serviceConfig.localDeletionPolicy) {
                        LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH -> {
                            val trashRes = dev.ilamparithi.aournalpp.data.TrashRepository
                                .moveFileToTrashSafe(environment.getNotesDirectory(), targetFile)
                            if (trashRes.isSuccess) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedLocally++
                            } else {
                                errors.add("Trash local ${item.relativePath}: ${trashRes.exceptionOrNull()?.message}")
                            }
                        }

                        LocalDeletionPolicy.DELETE_LOCAL_PERMANENTLY -> {
                            if (targetFile.delete()) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedLocally++
                            }
                        }

                        LocalDeletionPolicy.ASK_USER -> {
                            FileTransferQueueManager.enqueue(
                                TransferItem(
                                    id = "del_loc_${serviceConfig.id}_${item.scope}_${item.relativePath.hashCode()}",
                                    serviceId = serviceConfig.id,
                                    serviceName = serviceConfig.name,
                                    localFilePath = targetFile.absolutePath,
                                    remotePath = item.resolvedRemotePath,
                                    fileName = targetFile.name,
                                    direction = TransferDirection.TRASH_LOCAL,
                                    totalBytes = targetFile.length(),
                                    status = TransferStatus.PENDING_APPROVAL,
                                    scope = item.scope,
                                    relativePath = item.relativePath
                                )
                            )
                        }

                        LocalDeletionPolicy.KEEP_LOCAL_AND_DETACH -> {
                            syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                        }
                    }
                }
            }

            // Step 9: Purge Tombstones & Unchanged Alignments
            for (item in tombstonesToPurge) {
                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
            }
            for (item in alignedWithoutTransfer) {
                val local = item.localState
                val remote = item.remoteState
                if (local != null && remote != null) {
                    syncDao.insertOrUpdate(
                        SyncMetadataEntity(
                            serviceId = serviceConfig.id,
                            relativePath = item.relativePath,
                            scope = item.scope,
                            localSha256 = local.sha256,
                            remoteHash = remote.contentHash,
                            localLastModified = local.lastModifiedEpochMs,
                            remoteLastModified = remote.lastModifiedEpochMs,
                            sizeBytes = local.sizeBytes,
                            lastSyncedAt = System.currentTimeMillis(),
                            deviceId = deviceId,
                            isDeletedLocally = false,
                            isDeletedRemotely = false,
                            tombstoneEpochMs = 0L,
                            syncStatus = "IN_SYNC"
                        )
                    )
                }
            }

            // Step 10: Record Conflicts
            conflictManager.updateConflictsForService(serviceConfig.id, conflicts)

            // Refresh document caches and audio index when sync changed local files so
            // missing-audio badges and the Audio folder reflect restored/deleted clips immediately.
            if (filesDownloaded.get() > 0 || filesDeletedLocally > 0) {
                try {
                    onNotesChanged?.invoke()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to refresh caches/audio index after sync", e)
                }
            }

            // Update service status in vault using latest persisted snapshot so mid-sync
            // OAuth token refreshes and TOFU host key updates are never overwritten.
            val latestService = vault.getService(serviceConfig.id) ?: serviceConfig
            vault.saveService(
                latestService.copy(
                    lastSyncedAtEpochMs = System.currentTimeMillis(),
                    lastSyncStatus = if (errors.isEmpty() && !cbEval.isTripped) "SUCCESS" else errors.firstOrNull()
                        ?: "COMPLETED_WITH_WARNINGS"
                )
            )

            SyncResult(
                serviceId = serviceConfig.id,
                serviceName = serviceConfig.name,
                totalFilesEvaluated = totalRepoCount,
                filesUploaded = filesUploaded.get(),
                filesDownloaded = filesDownloaded.get(),
                filesDeletedLocally = filesDeletedLocally,
                filesDeletedRemotely = filesDeletedRemotely,
                filesSkipped = filesSkipped,
                filesFailed = filesFailed.get(),
                totalBytesTransferred = totalBytesTransferred.get(),
                durationMs = System.currentTimeMillis() - startTime,
                errors = errors.toList(),
                detectedConflicts = conflicts,
                massDeletionHalted = cbEval.isTripped,
                massDeletionPendingCount = if (cbEval.isTripped) totalCandidateDeletions else 0
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed for ${serviceConfig.name}", e)
            val latestService = vault.getService(serviceConfig.id) ?: serviceConfig
            vault.saveService(
                latestService.copy(
                    lastSyncedAtEpochMs = System.currentTimeMillis(),
                    lastSyncStatus = e.message ?: "Failed"
                )
            )
            SyncResult(
                serviceId = serviceConfig.id,
                serviceName = serviceConfig.name,
                errors = listOf(e.message ?: "Sync failed with exception"),
                durationMs = System.currentTimeMillis() - startTime
            )
        } finally {
            FileTransferQueueManager.setSyncActive(false)
            updateSyncActiveFlag(false, serviceConfig.name)
            allWorkerProviders.forEach { pooled ->
                try {
                    pooled.disconnect()
                } catch (_: Exception) {
                }
            }
            provider.disconnect()
            lock.release()
        }
    }

    /**
     * Executes user-reviewed deletions from a tripped mass-deletion circuit breaker hold.
     * Clears the hold and notification on completion.
     */
    suspend fun executeMassDeletionHold(
        hold: dev.ilamparithi.aournalpp.notifications.MassDeletionHold,
        quarantineToTrash: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        val serviceConfig = vault.getService(hold.serviceId)
            ?: return@withContext Result.failure(IllegalStateException("Cloud service no longer exists"))
        val environment = env ?: LinuxEnvironment(context)
        val provider = getStorageProvider(serviceConfig)
        var processed = 0
        try {
            check(provider.testConnection().getOrThrow()) { "Connection test failed for ${serviceConfig.name}" }
            for (cand in hold.candidates) {
                val classification = runCatching {
                    ReconciliationClassification.valueOf(cand.classificationName)
                }.getOrDefault(ReconciliationClassification.REMOTE_DELETION)

                if (classification == ReconciliationClassification.LOCAL_DELETION) {
                    if (quarantineToTrash) {
                        val res = provider.moveToTrash(cand.resolvedRemotePath)
                        if (res.isSuccess) {
                            syncDao.delete(serviceConfig.id, cand.scope, cand.relativePath)
                            processed++
                        }
                    } else {
                        val res = provider.deleteFile(cand.resolvedRemotePath)
                        if (res.isSuccess) {
                            syncDao.delete(serviceConfig.id, cand.scope, cand.relativePath)
                            processed++
                        }
                    }
                } else {
                    val planItem = ReconciliationPlanItem(
                        relativePath = cand.relativePath,
                        scope = cand.scope,
                        classification = classification,
                        localState = null,
                        baseState = null,
                        remoteState = null,
                        resolvedRemotePath = cand.resolvedRemotePath
                    )
                    val targetFile = resolveDestinationForItem(environment, planItem, serviceConfig.customMappings)
                    if (quarantineToTrash) {
                        if (!targetFile.exists()) {
                            syncDao.delete(serviceConfig.id, cand.scope, cand.relativePath)
                            processed++
                        } else {
                            val trashRes = dev.ilamparithi.aournalpp.data.TrashRepository
                                .moveFileToTrashSafe(environment.getNotesDirectory(), targetFile)
                            if (trashRes.isSuccess) {
                                syncDao.delete(serviceConfig.id, cand.scope, cand.relativePath)
                                processed++
                            }
                        }
                    } else {
                        if (!targetFile.exists() || targetFile.delete()) {
                            syncDao.delete(serviceConfig.id, cand.scope, cand.relativePath)
                            processed++
                        }
                    }
                }
            }
            dev.ilamparithi.aournalpp.notifications.NotificationCoordinator.currentInstance()
                ?.onMassDeletionResolved(hold.serviceId)
                ?: dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context)
                    .clearMassDeletionHold(hold.serviceId)
            if (processed > 0) {
                try {
                    onNotesChanged?.invoke()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to refresh caches/audio index after mass deletion resolution", e)
                }
            }
            Result.success(processed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed executing mass deletion hold for ${hold.serviceName}", e)
            Result.failure(e)
        } finally {
            provider.disconnect()
        }
    }

    suspend fun performMultiServiceSync(
        services: List<ServiceConfig> = vault.getAllServices().filter { it.isEnabled },
        concurrency: Int? = null,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): List<SyncResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SyncResult>()
        val total = services.size
        for ((idx, service) in services.withIndex()) {
            onProgress?.invoke(idx + 1, total, "[${service.name}] Synchronizing...")
            val result = performSync(service, concurrency = concurrency)
            results.add(result)
        }
        results
    }

    suspend fun resolveConflicts(
        resolutions: List<FileConflictResolution>,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null,
        onLog: ((String) -> Unit)? = null
    ): ConflictResolutionReport = executeConflictResolutions(resolutions, onProgress, onLog)

    fun prepareAndEnqueueConflictTransfers(resolutions: List<FileConflictResolution>): List<TransferItem> {
        val environment = env ?: LinuxEnvironment(context)
        val items = mutableListOf<TransferItem>()
        for (res in resolutions) {
            val group = conflictManager.getConflicts().firstOrNull { it.id == res.conflictGroupId }
            val rawTargetPath = res.targetLocalPath?.takeIf { it.isNotEmpty() }
                ?: group?.localFilePath?.takeIf { it.isNotEmpty() }
            val targetLocalFile = if (rawTargetPath != null) {
                validateConflictTargetPath(
                    notesDir = environment.getNotesDirectory(),
                    customMappingDirs = vault.getAllServices().flatMap { s -> s.customMappings.map { File(it.localFolderPath) } },
                    candidatePath = rawTargetPath
                )
            } else {
                resolveLocalDestination(environment, res.relativePath)
            }
            val scope = group?.scope
                ?: group?.remoteVersions?.firstOrNull()?.let { (it.source as? FileVersionSource.REMOTE)?.mappingId }
                    ?.let { "custom_$it" }
                ?: if (res.relativePath.startsWith(".config/")) BackupScope.CONFIG.id else BackupScope.NOTES.id

            when (val action = res.action) {
                is ConflictResolutionAction.ChoosePrimary -> {
                    val primary = action.chosenVersion
                    val deviceId = DeviceIdentity.getDeviceId(context)
                    if (primary.source is FileVersionSource.REMOTE) {
                        if (primary.isDeleted) {
                            if (targetLocalFile.exists()) {
                                val item = TransferItem(
                                    id = "conflict_${res.conflictGroupId}_delete_local",
                                    serviceId = primary.source.serviceId,
                                    serviceName = primary.source.serviceName,
                                    localFilePath = targetLocalFile.absolutePath,
                                    remotePath = primary.remotePath ?: "",
                                    fileName = primary.fileName,
                                    direction = TransferDirection.DELETE_LOCAL,
                                    totalBytes = 0L,
                                    scope = scope,
                                    relativePath = res.relativePath
                                )
                                FileTransferQueueManager.enqueue(item)
                                items.add(item)
                            }
                        } else if (primary.remotePath != null) {
                            val item = TransferItem(
                                id = "conflict_${res.conflictGroupId}_${primary.fileName}",
                                serviceId = primary.source.serviceId,
                                serviceName = primary.source.serviceName,
                                localFilePath = targetLocalFile.absolutePath,
                                remotePath = primary.remotePath,
                                fileName = primary.fileName,
                                direction = TransferDirection.DOWNLOAD,
                                totalBytes = primary.sizeBytes,
                                scope = scope,
                                relativePath = res.relativePath
                            )
                            FileTransferQueueManager.enqueue(item)
                            items.add(item)
                        }
                    } else if (primary.source is FileVersionSource.LOCAL) {
                        for (rv in group?.remoteVersions ?: emptyList()) {
                            val rvSource = rv.source as? FileVersionSource.REMOTE ?: continue
                            val service = vault.getService(rvSource.serviceId) ?: continue
                            val remotePath = resolveConflictRemotePath(rv, rvSource, service, res.relativePath, deviceId)
                            if (primary.isDeleted) {
                                if (!rv.isDeleted) {
                                    val item = TransferItem(
                                        id = "conflict_${res.conflictGroupId}_${rv.fileName}_delete_remote",
                                        serviceId = rvSource.serviceId,
                                        serviceName = rvSource.serviceName,
                                        localFilePath = targetLocalFile.absolutePath,
                                        remotePath = remotePath,
                                        fileName = rv.fileName,
                                        direction = TransferDirection.DELETE_REMOTE,
                                        totalBytes = 0L,
                                        scope = scope,
                                        relativePath = res.relativePath
                                    )
                                    FileTransferQueueManager.enqueue(item)
                                    items.add(item)
                                }
                            } else {
                                val item = TransferItem(
                                    id = "conflict_${res.conflictGroupId}_${rv.fileName}_upload",
                                    serviceId = rvSource.serviceId,
                                    serviceName = rvSource.serviceName,
                                    localFilePath = targetLocalFile.absolutePath,
                                    remotePath = remotePath,
                                    fileName = targetLocalFile.name,
                                    direction = TransferDirection.UPLOAD,
                                    totalBytes = if (targetLocalFile.exists()) targetLocalFile.length() else primary.sizeBytes,
                                    scope = scope,
                                    relativePath = res.relativePath
                                )
                                FileTransferQueueManager.enqueue(item)
                                items.add(item)
                            }
                        }
                    }
                }

                is ConflictResolutionAction.KeepAlongside,
                is ConflictResolutionAction.KeepBoth -> {
                    val versions = if (action is ConflictResolutionAction.KeepAlongside) {
                        action.versionsToKeep
                    } else {
                        group?.remoteVersions ?: emptyList()
                    }
                    for (rv in versions) {
                        if (rv.source is FileVersionSource.REMOTE && !rv.isDeleted && rv.remotePath != null) {
                            val baseName = targetLocalFile.nameWithoutExtension
                            val ext = targetLocalFile.extension
                            val suffix = rv.source.sanitizedFileSuffix
                            val newFileName =
                                if (ext.isNotEmpty()) "$baseName ($suffix).$ext" else "$baseName ($suffix)"
                            val parentDir = targetLocalFile.parentFile ?: resolveLocalDestination(
                                environment,
                                res.relativePath
                            ).parentFile ?: environment.getNotesDirectory()
                            val destFile = resolveSafeChild(parentDir, newFileName)
                            val alongsideRelPath = if (res.relativePath.contains('/')) {
                                res.relativePath.substringBeforeLast('/') + "/" + newFileName
                            } else newFileName

                            val item = TransferItem(
                                id = "conflict_${res.conflictGroupId}_${rv.fileName}_alongside",
                                serviceId = rv.source.serviceId,
                                serviceName = rv.source.serviceName,
                                localFilePath = destFile.absolutePath,
                                remotePath = rv.remotePath,
                                fileName = newFileName,
                                direction = TransferDirection.DOWNLOAD,
                                totalBytes = rv.sizeBytes,
                                scope = scope,
                                relativePath = alongsideRelPath
                            )
                            FileTransferQueueManager.enqueue(item)
                            items.add(item)
                        }
                    }
                }

                is ConflictResolutionAction.ResolveSelection -> {
                    items.addAll(
                        prepareAndEnqueueConflictTransfers(
                            listOf(
                                FileConflictResolution(
                                    conflictGroupId = res.conflictGroupId,
                                    relativePath = res.relativePath,
                                    action = ConflictResolutionAction.ChoosePrimary(action.primaryVersion),
                                    targetLocalPath = targetLocalFile.absolutePath
                                ),
                                FileConflictResolution(
                                    conflictGroupId = res.conflictGroupId,
                                    relativePath = res.relativePath,
                                    action = ConflictResolutionAction.KeepAlongside(action.alongsideVersions),
                                    targetLocalPath = targetLocalFile.absolutePath
                                )
                            )
                        )
                    )
                }

                is ConflictResolutionAction.Skip -> {}
            }
        }
        return items
    }

    /**
     * Resolves and executes conflict resolutions designated by the user.
     */
    suspend fun executeConflictResolutions(
        resolutions: List<FileConflictResolution>,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null,
        onLog: ((String) -> Unit)? = null
    ): ConflictResolutionReport = withContext(Dispatchers.IO) {
        val environment = env ?: LinuxEnvironment(context)
        var updated = 0
        var savedAlongside = 0
        var skipped = 0
        val errors = mutableListOf<String>()

        for ((idx, res) in resolutions.withIndex()) {
            onProgress?.invoke(idx + 1, resolutions.size, res.relativePath)
            onLog?.invoke("Resolving conflict for ${res.relativePath}...")
            val group = conflictManager.getConflicts().firstOrNull { it.id == res.conflictGroupId }
            val rawTargetPath = res.targetLocalPath?.takeIf { it.isNotEmpty() }
                ?: group?.localFilePath?.takeIf { it.isNotEmpty() }
            val targetLocalFile = if (rawTargetPath != null) {
                validateConflictTargetPath(
                    notesDir = environment.getNotesDirectory(),
                    customMappingDirs = vault.getAllServices().flatMap { s -> s.customMappings.map { File(it.localFolderPath) } },
                    candidatePath = rawTargetPath
                )
            } else {
                resolveLocalDestination(environment, res.relativePath)
            }
            val scope = group?.scope
                ?: group?.remoteVersions?.firstOrNull()?.let { (it.source as? FileVersionSource.REMOTE)?.mappingId }
                    ?.let { "custom_$it" }
                ?: if (res.relativePath.startsWith(".config/")) BackupScope.CONFIG.id else BackupScope.NOTES.id

            try {
                when (val action = res.action) {
                    is ConflictResolutionAction.ChoosePrimary -> {
                        val primary = action.chosenVersion
                        val deviceId = DeviceIdentity.getDeviceId(context)
                        if (primary.source is FileVersionSource.REMOTE) {
                            val service = vault.getService(primary.source.serviceId)
                            if (primary.isDeleted) {
                                var anyDeleteFailed = false
                                if (targetLocalFile.exists() && !targetLocalFile.delete()) {
                                    anyDeleteFailed = true
                                    errors.add("Failed to delete local file for ${res.relativePath}")
                                }
                                if (!anyDeleteFailed) {
                                    if (service != null) {
                                        syncDao.delete(service.id, scope, res.relativePath)
                                    }
                                    for (otherRv in group?.remoteVersions.orEmpty()) {
                                        val otherSource = otherRv.source as? FileVersionSource.REMOTE ?: continue
                                        if (otherSource.serviceId == primary.source.serviceId) continue
                                        val otherService = vault.getService(otherSource.serviceId) ?: continue
                                        val otherScope =
                                            if (otherSource.mappingId != null) "custom_${otherSource.mappingId}" else scope
                                        if (!otherRv.isDeleted) {
                                            val otherRemotePath = resolveConflictRemotePath(
                                                otherRv, otherSource, otherService, res.relativePath, deviceId
                                            )
                                            val otherProvider = getStorageProvider(otherService)
                                            try {
                                                val del = otherProvider.deleteFile(otherRemotePath)
                                                if (del.isSuccess) {
                                                    syncDao.delete(otherService.id, otherScope, res.relativePath)
                                                } else {
                                                    anyDeleteFailed = true
                                                    errors.add("Delete ${res.relativePath} on ${otherService.name}: ${del.exceptionOrNull()?.message ?: "Delete failed"}")
                                                }
                                            } finally {
                                                otherProvider.disconnect()
                                            }
                                        } else {
                                            syncDao.delete(otherService.id, otherScope, res.relativePath)
                                        }
                                    }
                                }
                                if (!anyDeleteFailed) {
                                    updated++
                                    conflictManager.removeConflict(res.conflictGroupId)
                                }
                            } else if (service != null && primary.remotePath != null) {
                                val provider = getStorageProvider(service)
                                val transferId = "conflict_${res.conflictGroupId}_${primary.fileName}"
                                FileTransferQueueManager.markStarted(transferId)
                                try {
                                    targetLocalFile.parentFile?.mkdirs()
                                    val dl = provider.downloadFile(
                                        primary.remotePath,
                                        targetLocalFile
                                    ) { transferred, total ->
                                        FileTransferQueueManager.updateProgress(transferId, transferred, total)
                                    }
                                    if (dl.isSuccess) {
                                        FileTransferQueueManager.markCompleted(transferId)
                                        if (primary.lastModifiedEpochMs > 0L) {
                                            targetLocalFile.setLastModified(primary.lastModifiedEpochMs)
                                        }
                                        val localSha = BackupScanner.calculateSha256(targetLocalFile)
                                        updated++
                                        syncDao.insertOrUpdate(
                                            SyncMetadataEntity(
                                                serviceId = service.id,
                                                relativePath = res.relativePath,
                                                scope = scope,
                                                localSha256 = localSha,
                                                remoteHash = primary.contentHash,
                                                localLastModified = targetLocalFile.lastModified(),
                                                remoteLastModified = primary.lastModifiedEpochMs,
                                                sizeBytes = targetLocalFile.length(),
                                                lastSyncedAt = System.currentTimeMillis(),
                                                deviceId = DeviceIdentity.getDeviceId(context),
                                                isDeletedLocally = false,
                                                isDeletedRemotely = false,
                                                tombstoneEpochMs = 0L,
                                                syncStatus = "IN_SYNC"
                                            )
                                        )

                                        // Propagate primary version to other remote services in this conflict group
                                        for (otherRv in group?.remoteVersions.orEmpty()) {
                                            val otherSource = otherRv.source as? FileVersionSource.REMOTE ?: continue
                                            if (otherSource.serviceId == service.id || otherRv.remotePath == null) continue
                                            val otherService = vault.getService(otherSource.serviceId) ?: continue
                                            val otherProvider = getStorageProvider(otherService)
                                            try {
                                                val ul = otherProvider.uploadFile(
                                                    targetLocalFile,
                                                    otherRv.remotePath
                                                ) { _, _ -> }
                                                if (ul.isSuccess) {
                                                    val otherScope =
                                                        if (otherSource.mappingId != null) "custom_${otherSource.mappingId}" else scope
                                                    val mtimeSeconds =
                                                        (targetLocalFile.lastModified() / 1000L).coerceAtLeast(0L)
                                                    syncDao.insertOrUpdate(
                                                        SyncMetadataEntity(
                                                            serviceId = otherService.id,
                                                            relativePath = res.relativePath,
                                                            scope = otherScope,
                                                            localSha256 = localSha,
                                                            remoteHash = ul.getOrNull(),
                                                            localLastModified = targetLocalFile.lastModified(),
                                                            remoteLastModified = mtimeSeconds * 1000L,
                                                            sizeBytes = targetLocalFile.length(),
                                                            lastSyncedAt = System.currentTimeMillis(),
                                                            deviceId = DeviceIdentity.getDeviceId(context),
                                                            isDeletedLocally = false,
                                                            isDeletedRemotely = false,
                                                            tombstoneEpochMs = 0L,
                                                            syncStatus = "IN_SYNC"
                                                        )
                                                    )
                                                }
                                            } finally {
                                                otherProvider.disconnect()
                                            }
                                        }
                                        conflictManager.removeConflict(res.conflictGroupId)
                                    } else {
                                        val err = dl.exceptionOrNull()?.message ?: "Download failed"
                                        FileTransferQueueManager.markFailed(transferId, err)
                                        errors.add("Download ${res.relativePath}: $err")
                                    }
                                } finally {
                                    provider.disconnect()
                                }
                            }
                        } else {
                            // Local version is primary -> align all conflicting remote services
                            if (primary.isDeleted) {
                                var anyDeleteFailed = false
                                val remoteVersions = group?.remoteVersions ?: emptyList()
                                for (rv in remoteVersions) {
                                    val rvSource = rv.source as? FileVersionSource.REMOTE ?: continue
                                    val service = vault.getService(rvSource.serviceId) ?: continue
                                    val rvScope = if (rvSource.mappingId != null) "custom_${rvSource.mappingId}" else scope
                                    if (!rv.isDeleted) {
                                        val remotePath = resolveConflictRemotePath(
                                            rv, rvSource, service, res.relativePath, deviceId
                                        )
                                        val provider = getStorageProvider(service)
                                        val transferId = "conflict_${res.conflictGroupId}_${rv.fileName}_delete_remote"
                                        FileTransferQueueManager.markStarted(transferId)
                                        try {
                                            val del = provider.deleteFile(remotePath)
                                            if (del.isSuccess) {
                                                FileTransferQueueManager.markCompleted(transferId)
                                                syncDao.delete(service.id, rvScope, res.relativePath)
                                            } else {
                                                anyDeleteFailed = true
                                                val err = del.exceptionOrNull()?.message ?: "Delete failed"
                                                FileTransferQueueManager.markFailed(transferId, err)
                                                errors.add("Delete ${res.relativePath} on ${service.name}: $err")
                                            }
                                        } finally {
                                            provider.disconnect()
                                        }
                                    } else {
                                        syncDao.delete(service.id, rvScope, res.relativePath)
                                    }
                                }
                                if (!anyDeleteFailed) {
                                    updated++
                                    conflictManager.removeConflict(res.conflictGroupId)
                                }
                            } else {
                                if (!targetLocalFile.exists()) {
                                    errors.add("Local file for ${res.relativePath} not found at ${targetLocalFile.absolutePath}")
                                    continue
                                }
                                val localSha = BackupScanner.calculateSha256(targetLocalFile)
                                val localLastModified = targetLocalFile.lastModified()
                                val localSize = targetLocalFile.length()
                                val mtimeSeconds = (localLastModified / 1000L).coerceAtLeast(0L)
                                val expectedRemoteMtime = mtimeSeconds * 1000L

                                var anyUploadFailed = false
                                val remoteVersions = group?.remoteVersions ?: emptyList()
                                for (rv in remoteVersions) {
                                    val rvSource = rv.source as? FileVersionSource.REMOTE ?: continue
                                    val service = vault.getService(rvSource.serviceId) ?: continue
                                    val remotePath = resolveConflictRemotePath(
                                        rv, rvSource, service, res.relativePath, deviceId
                                    )
                                    val provider = getStorageProvider(service)
                                    val transferId = "conflict_${res.conflictGroupId}_${rv.fileName}_upload"
                                    FileTransferQueueManager.markStarted(transferId)
                                try {
                                    val ul = provider.uploadFile(targetLocalFile, remotePath) { transferred, total ->
                                        FileTransferQueueManager.updateProgress(transferId, transferred, total)
                                    }
                                    if (ul.isSuccess) {
                                        FileTransferQueueManager.markCompleted(transferId)
                                        val rvScope =
                                            if (rvSource.mappingId != null) "custom_${rvSource.mappingId}" else scope
                                        syncDao.insertOrUpdate(
                                            SyncMetadataEntity(
                                                serviceId = service.id,
                                                relativePath = res.relativePath,
                                                scope = rvScope,
                                                localSha256 = localSha,
                                                remoteHash = ul.getOrNull(),
                                                localLastModified = localLastModified,
                                                remoteLastModified = expectedRemoteMtime,
                                                sizeBytes = localSize,
                                                lastSyncedAt = System.currentTimeMillis(),
                                                deviceId = DeviceIdentity.getDeviceId(context),
                                                isDeletedLocally = false,
                                                isDeletedRemotely = false,
                                                tombstoneEpochMs = 0L,
                                                syncStatus = "IN_SYNC"
                                            )
                                        )
                                    } else {
                                        anyUploadFailed = true
                                        val err = ul.exceptionOrNull()?.message ?: "Upload failed"
                                        FileTransferQueueManager.markFailed(transferId, err)
                                        errors.add("Upload ${res.relativePath} to ${service.name}: $err")
                                    }
                                } finally {
                                    provider.disconnect()
                                }
                            }

                            if (!anyUploadFailed) {
                                updated++
                                conflictManager.removeConflict(res.conflictGroupId)
                            }
                        }
                        }
                    }

                    is ConflictResolutionAction.KeepAlongside,
                    is ConflictResolutionAction.KeepBoth -> {
                        val errorsBefore = errors.size
                        val versions = if (action is ConflictResolutionAction.KeepAlongside) {
                            action.versionsToKeep
                        } else {
                            group?.remoteVersions ?: emptyList()
                        }
                        for (rv in versions) {
                            if (rv.source is FileVersionSource.REMOTE && !rv.isDeleted && rv.remotePath != null) {
                                val service = vault.getService(rv.source.serviceId) ?: continue
                                val provider = getStorageProvider(service)
                                val transferId = "conflict_${res.conflictGroupId}_${rv.fileName}_alongside"
                                FileTransferQueueManager.markStarted(transferId)
                                try {
                                    val baseName = targetLocalFile.nameWithoutExtension
                                    val ext = targetLocalFile.extension
                                    val suffix = rv.source.sanitizedFileSuffix
                                    val newFileName =
                                        if (ext.isNotEmpty()) "$baseName ($suffix).$ext" else "$baseName ($suffix)"
                                    val parentDir = targetLocalFile.parentFile ?: resolveLocalDestination(
                                        environment,
                                        res.relativePath
                                    ).parentFile ?: environment.getNotesDirectory()
                                    val branchDest = resolveSafeChild(parentDir, newFileName)
                                    branchDest.parentFile?.mkdirs()

                                    val dl = provider.downloadFile(rv.remotePath, branchDest) { transferred, total ->
                                        FileTransferQueueManager.updateProgress(transferId, transferred, total)
                                    }
                                    if (dl.isSuccess) {
                                        FileTransferQueueManager.markCompleted(transferId)
                                        if (rv.lastModifiedEpochMs > 0L) {
                                            branchDest.setLastModified(rv.lastModifiedEpochMs)
                                        }
                                        savedAlongside++
                                    } else {
                                        val err = dl.exceptionOrNull()?.message ?: "Download alongside failed"
                                        FileTransferQueueManager.markFailed(transferId, err)
                                        errors.add("Download alongside ${rv.fileName}: $err")
                                    }
                                } finally {
                                    provider.disconnect()
                                }
                            }
                        }
                        if (errors.size == errorsBefore) {
                            conflictManager.removeConflict(res.conflictGroupId)
                        }
                    }

                    is ConflictResolutionAction.ResolveSelection -> {
                        // Designates primary and branches alongsides
                        val subReport = executeConflictResolutions(
                            listOf(
                                FileConflictResolution(
                                    conflictGroupId = res.conflictGroupId,
                                    relativePath = res.relativePath,
                                    action = ConflictResolutionAction.ChoosePrimary(action.primaryVersion),
                                    targetLocalPath = targetLocalFile.absolutePath
                                ),
                                FileConflictResolution(
                                    conflictGroupId = res.conflictGroupId,
                                    relativePath = res.relativePath,
                                    action = ConflictResolutionAction.KeepAlongside(action.alongsideVersions),
                                    targetLocalPath = targetLocalFile.absolutePath
                                )
                            ),
                            onProgress,
                            onLog
                        )
                        updated += subReport.filesUpdated
                        savedAlongside += subReport.filesSavedAlongside
                        skipped += subReport.filesSkipped
                        errors.addAll(subReport.errors)
                    }

                    is ConflictResolutionAction.Skip -> {
                        skipped++
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                Log.e(TAG, "Error executing conflict resolution for ${res.relativePath}", e)
                errors.add("Error on ${res.relativePath}: ${e.message}")
            }
        }

        ConflictResolutionReport(
            filesUpdated = updated,
            filesSavedAlongside = savedAlongside,
            filesSkipped = skipped,
            errors = errors
        )
    }

    suspend fun retryTransfer(item: TransferItem): Result<Unit> = withContext(Dispatchers.IO) {
        val service = vault.getService(item.serviceId)
            ?: return@withContext Result.failure(IllegalStateException("Service not found"))
        val provider = getStorageProvider(service)
        FileTransferQueueManager.markStarted(item.id)
        try {
            when (item.direction) {
                TransferDirection.UPLOAD -> {
                    val file = File(item.localFilePath)
                    provider.uploadFile(file, item.remotePath) { transferred, total ->
                        FileTransferQueueManager.updateProgress(item.id, transferred, total)
                    }.also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(
                            item.id,
                            res.exceptionOrNull()?.message ?: "Retry failed"
                        )
                    }.map { }
                }

                TransferDirection.DOWNLOAD -> {
                    val file = File(item.localFilePath)
                    provider.downloadFile(item.remotePath, file) { transferred, total ->
                        FileTransferQueueManager.updateProgress(item.id, transferred, total)
                    }.also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(
                            item.id,
                            res.exceptionOrNull()?.message ?: "Retry failed"
                        )
                    }.map { }
                }

                TransferDirection.DELETE_REMOTE -> {
                    provider.deleteFile(item.remotePath).also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(
                            item.id,
                            res.exceptionOrNull()?.message ?: "Retry failed"
                        )
                    }.map { }
                }

                TransferDirection.TRASH_REMOTE -> {
                    provider.moveToTrash(item.remotePath).also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(
                            item.id,
                            res.exceptionOrNull()?.message ?: "Retry failed"
                        )
                    }.map { }
                }

                TransferDirection.DELETE_LOCAL -> {
                    val file = File(item.localFilePath)
                    if (file.delete()) {
                        FileTransferQueueManager.markCompleted(item.id)
                        Result.success(Unit)
                    } else {
                        FileTransferQueueManager.markFailed(item.id, "Local delete failed")
                        Result.failure(Exception("Local delete failed"))
                    }
                }

                TransferDirection.TRASH_LOCAL -> {
                    val file = File(item.localFilePath)
                    val envLocal = env ?: LinuxEnvironment(context)
                    val trashRes = dev.ilamparithi.aournalpp.data.TrashRepository
                        .moveFileToTrashSafe(envLocal.getNotesDirectory(), file)
                    if (trashRes.isSuccess) {
                        FileTransferQueueManager.markCompleted(item.id)
                        Result.success(Unit)
                    } else {
                        val msg = trashRes.exceptionOrNull()?.message ?: "Local trash failed"
                        FileTransferQueueManager.markFailed(item.id, msg)
                        Result.failure(Exception(msg))
                    }
                }
            }
        } finally {
            provider.disconnect()
        }
    }

    suspend fun resumeTransfer(item: TransferItem): Result<Unit> = retryTransfer(item)

    suspend fun resumeItems(items: List<TransferItem>): List<Result<Unit>> = withContext(Dispatchers.IO) {
        items.map { resumeTransfer(it) }
    }

    suspend fun retryAllFailed(): Unit = withContext(Dispatchers.IO) {
        val failed = FileTransferQueueManager.items.value.filter { it.status == TransferStatus.FAILED }
        for (item in failed) {
            retryTransfer(item)
        }
    }

    suspend fun resumeAllPaused(): Unit = withContext(Dispatchers.IO) {
        val paused = FileTransferQueueManager.items.value.filter { it.status == TransferStatus.PAUSED }
        for (item in paused) {
            resumeTransfer(item)
        }
    }

    suspend fun checkAllServicesForRemoteChanges(): Map<String, Int> = withContext(Dispatchers.IO) {
        val changes = mutableMapOf<String, Int>()
        val services = vault.getAllServices().filter { it.isEnabled }
        val deviceId = DeviceIdentity.getDeviceId(context)
        for (service in services) {
            val provider = getStorageProvider(service)
            try {
                val remoteRoot = getCompleteBackupRemoteRoot(service)
                val baseEntities = syncDao.getAllForService(service.id)
                var count = 0

                if (service.isCompleteBackupEnabled) {
                    val baseComplete = baseEntities
                        .filter { it.scope == BackupScope.NOTES.id || it.scope == BackupScope.CONFIG.id }
                        .associateBy { it.relativePath }
                    val remoteComplete = discoverRemoteNotesAndConfigs(provider, remoteRoot, service, deviceId)
                    count += remoteComplete.count { (rel, meta) ->
                        hasRemoteFileChanged(baseComplete[rel], meta)
                    }
                }

                for (mapping in service.customMappings.filter { it.isEnabled }) {
                    val mappingScope = "custom_${mapping.id}"
                    val baseCustom = baseEntities
                        .filter { it.scope == mappingScope }
                        .associateBy { it.relativePath }
                    val remoteCustom = discoverRemoteCustomMappingFiles(provider, mapping)
                    count += remoteCustom.count { (rel, meta) ->
                        hasRemoteFileChanged(baseCustom[rel], meta)
                    }
                }

                if (count > 0) {
                    changes[service.name] = count
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                Log.w(TAG, "Error checking remote changes for ${service.name}", e)
            } finally {
                try {
                    provider.disconnect()
                } catch (_: Exception) {
                }
            }
        }
        changes
    }

    suspend fun detectMultiServiceConflicts(): List<FileConflictGroup> = withContext(Dispatchers.IO) {
        conflictManager.getConflicts()
    }

    suspend fun performRestore(
        serviceConfig: ServiceConfig,
        conflictPolicy: ConflictResolutionPolicy? = null,
        restoreNotes: Boolean = true,
        restoreConfigs: Boolean = true,
        configDeviceIdOverride: String? = null,
        concurrency: Int = 2,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null,
        onLog: ((String) -> Unit)? = null
    ): dev.ilamparithi.aournalpp.backup.model.RestoreResult = withContext(Dispatchers.IO) {
        onLog?.invoke("Starting restoration from ${serviceConfig.name}...")
        val syncResult = performSync(
            serviceConfig = serviceConfig,
            concurrency = concurrency,
            restoreOnly = true,
            restoreNotes = restoreNotes,
            restoreConfigs = restoreConfigs,
            configDeviceIdOverride = configDeviceIdOverride,
            conflictPolicyOverride = conflictPolicy,
            onProgress = onProgress
        )
        onLog?.invoke("Restoration finished. Downloaded: ${syncResult.filesDownloaded}, skipped: ${syncResult.filesSkipped}")
        dev.ilamparithi.aournalpp.backup.model.RestoreResult(
            serviceId = serviceConfig.id,
            serviceName = serviceConfig.name,
            totalFilesDiscovered = syncResult.totalFilesEvaluated,
            filesRestored = syncResult.filesDownloaded,
            filesSkipped = syncResult.filesSkipped,
            filesFailed = syncResult.filesFailed,
            totalBytesDownloaded = syncResult.totalBytesTransferred,
            durationMs = syncResult.durationMs,
            errors = syncResult.errors,
            hasRestoredConfigs = restoreConfigs && syncResult.filesDownloaded > 0
        )
    }

    /**
     * Metadata describing a device configuration backup discovered on the cloud provider.
     */
    data class RemoteDeviceConfigProfile(
        val deviceId: String,
        val deviceName: String,
        val model: String = "",
        val lastSyncedAtEpochMs: Long = 0L,
        val isCurrentDevice: Boolean = false,
        val isLegacyConfig: Boolean = false,
        val configRemotePath: String
    )

    /**
     * Lists all device configuration backups available under [remotePath] (both per-device
     * `.devices/<id>/.config/` profiles and legacy root `.config/`), allowing any device to
     * restore any other device's config.
     */
    suspend fun listRemoteDeviceConfigs(
        service: ServiceConfig,
        remotePath: String
    ): Result<List<RemoteDeviceConfigProfile>> = withContext(Dispatchers.IO) {
        try {
            val provider = getStorageProvider(service)
            try {
                check(provider.testConnection().getOrThrow()) { "Connection test failed for ${service.name}" }
                val root = remotePath.trimEnd('/')
                val currentDeviceId = DeviceIdentity.getDeviceId(context)
                val profiles = mutableListOf<RemoteDeviceConfigProfile>()

                val devicesEntries = provider.listFiles("$root/.devices").getOrElse { err ->
                    if (isRemoteNotFoundError(err)) emptyList() else throw err
                }
                for (entry in devicesEntries) {
                    if (!entry.isDirectory) continue
                    val devId = File(entry.remotePath.trimEnd('/')).name
                    if (devId.isBlank()) continue
                    val configPath = "${entry.remotePath.trimEnd('/')}/.config"
                    val configEntries = provider.listFiles(configPath).getOrElse { err ->
                        if (isRemoteNotFoundError(err)) emptyList() else throw err
                    }
                    if (configEntries.isEmpty()) continue

                    var deviceName = "Device ${devId.take(6)}"
                    var model = ""
                    var lastSyncedMs = entry.lastModifiedEpochMs

                    val infoFilePath = "${entry.remotePath.trimEnd('/')}/device_info.json"
                    val tempInfo = File(context.cacheDir, "onboarding_dev_info_${UUID.randomUUID()}.json")
                    try {
                        val dl = provider.downloadFile(infoFilePath, tempInfo) { _, _ -> }
                        if (dl.isSuccess && tempInfo.exists() && tempInfo.length() > 0L) {
                            val json = JSONObject(tempInfo.readText())
                            val info = dev.ilamparithi.aournalpp.backup.model.DeviceInfo.fromJson(json)
                            if (info.deviceName.isNotBlank() && info.deviceName != "Unknown Device") {
                                deviceName = info.deviceName
                            }
                            model = info.model
                            if (info.lastSyncedAtEpochMs > 0L) {
                                lastSyncedMs = info.lastSyncedAtEpochMs
                            }
                        }
                    } catch (_: Exception) {
                        // Metadata file is optional; fall back to short device ID label
                    } finally {
                        tempInfo.delete()
                    }

                    profiles.add(
                        RemoteDeviceConfigProfile(
                            deviceId = devId,
                            deviceName = deviceName,
                            model = model,
                            lastSyncedAtEpochMs = lastSyncedMs,
                            isCurrentDevice = devId == currentDeviceId,
                            isLegacyConfig = false,
                            configRemotePath = configPath
                        )
                    )
                }

                val legacyConfigPath = "$root/.config"
                val legacyEntries = provider.listFiles(legacyConfigPath).getOrElse { err ->
                    if (isRemoteNotFoundError(err)) emptyList() else throw err
                }
                if (legacyEntries.isNotEmpty()) {
                    profiles.add(
                        RemoteDeviceConfigProfile(
                            deviceId = "legacy",
                            deviceName = "Legacy Backup",
                            model = "",
                            lastSyncedAtEpochMs = legacyEntries.maxOfOrNull { it.lastModifiedEpochMs } ?: 0L,
                            isCurrentDevice = false,
                            isLegacyConfig = true,
                            configRemotePath = legacyConfigPath
                        )
                    )
                }

                val sorted = profiles.sortedWith(
                    compareByDescending<RemoteDeviceConfigProfile> { it.isCurrentDevice }
                        .thenByDescending { it.lastSyncedAtEpochMs }
                )
                Result.success(sorted)
            } finally {
                provider.disconnect()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads all allowed configuration files from [profile] into `[localNotesDir]/.config/`.
     * Runs independently of the notes-restore [CrossProcessLock] so onboarding can apply a
     * chosen device's settings immediately while notes continue downloading in the background.
     *
     * Fails closed if listing fails, if no allowed config files are downloaded when some exist,
     * or if any allowed config file fails to download. When restoring the current device's own
     * profile, records baseline [SyncMetadataEntity] rows so subsequent syncs stay in sync.
     */
    suspend fun downloadDeviceConfigToLocal(
        service: ServiceConfig,
        profile: RemoteDeviceConfigProfile,
        localNotesDir: File,
        onLog: ((String) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val provider = getStorageProvider(service)
            try {
                check(provider.testConnection().getOrThrow()) { "Connection test failed for ${service.name}" }
                val configRoot = profile.configRemotePath.trimEnd('/')
                val entries = listRemoteRecursivelyOptional(provider, configRoot, throwOnUnexpectedError = true)
                val targetConfigDir = File(localNotesDir, ".config").apply { mkdirs() }
                val cleanPrefix = configRoot.trim('/').replace('\\', '/') + "/"
                val deviceId = DeviceIdentity.getDeviceId(context)
                var attempted = 0
                var downloaded = 0
                val failures = mutableListOf<String>()

                for (entry in entries) {
                    if (entry.isDirectory) continue
                    val cleanPath = entry.remotePath.trim('/').replace('\\', '/')
                    if (!cleanPath.startsWith(cleanPrefix)) continue
                    val subPath = cleanPath.removePrefix(cleanPrefix).trim('/')
                    val relPath = ".config/$subPath"
                    if (!ConfigDiffSyncEngine.isAllowedConfigRelativePath(relPath)) continue

                    val destFile = try {
                        resolveSafeChild(targetConfigDir, subPath)
                    } catch (e: SecurityException) {
                        Log.w(TAG, "Skipping unsafe config path during device restore: $relPath", e)
                        continue
                    }
                    attempted++
                    destFile.parentFile?.mkdirs()
                    onLog?.invoke("Downloading $relPath...")
                    val dl = provider.downloadFile(entry.remotePath, destFile) { _, _ -> }
                    if (dl.isSuccess && destFile.exists()) {
                        downloaded++
                        if (profile.isCurrentDevice) {
                            if (entry.lastModifiedEpochMs > 0L) {
                                destFile.setLastModified(entry.lastModifiedEpochMs)
                            }
                            val localSha = if (entry.contentHash?.length == 64) {
                                entry.contentHash
                            } else {
                                BackupScanner.calculateSha256(destFile)
                            }
                            syncDao.insertOrUpdate(
                                SyncMetadataEntity(
                                    serviceId = service.id,
                                    relativePath = relPath,
                                    scope = BackupScope.CONFIG.id,
                                    localSha256 = localSha,
                                    remoteHash = entry.contentHash,
                                    localLastModified = destFile.lastModified(),
                                    remoteLastModified = entry.lastModifiedEpochMs,
                                    sizeBytes = destFile.length(),
                                    lastSyncedAt = System.currentTimeMillis(),
                                    deviceId = deviceId,
                                    isDeletedLocally = false,
                                    isDeletedRemotely = false,
                                    tombstoneEpochMs = 0L,
                                    syncStatus = "IN_SYNC"
                                )
                            )
                        }
                    } else {
                        val msg = dl.exceptionOrNull()?.message ?: "Download failed"
                        Log.w(TAG, "Failed downloading config $relPath: $msg")
                        failures.add("$relPath ($msg)")
                    }
                }
                when {
                    failures.isNotEmpty() -> Result.failure(
                        IllegalStateException("Failed to download ${failures.size} config file(s): ${failures.take(3).joinToString(", ")}")
                    )
                    attempted == 0 -> Result.failure(
                        IllegalStateException("No restorable configuration files found at ${profile.configRemotePath}")
                    )
                    else -> Result.success(downloaded)
                }
            } finally {
                provider.disconnect()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun hasRemoteConfigs(service: ServiceConfig, remotePath: String): Boolean = withContext(Dispatchers.IO) {
        val profiles = listRemoteDeviceConfigs(service, remotePath).getOrNull()
        !profiles.isNullOrEmpty()
    }

    suspend fun checkRemoteCompleteSync(service: ServiceConfig, remotePath: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val provider = getStorageProvider(service)
                try {
                    check(provider.testConnection().getOrThrow()) { "Connection test failed for ${service.name}" }
                    val listResult = provider.listFiles(remotePath)
                    val files = listResult.getOrElse { err ->
                        val msg = err.message.orEmpty()
                        if (msg.contains("404") || msg.contains("not found", ignoreCase = true) || msg.contains("no such", ignoreCase = true)) {
                            return@withContext Result.success(false)
                        }
                        return@withContext Result.failure(err)
                    }
                    val hasNotes = files.any {
                        it.isDirectory && File(it.remotePath.trimEnd('/')).name.equals("Notes", ignoreCase = true)
                    }
                    val hasDevices = files.any {
                        it.isDirectory && File(it.remotePath.trimEnd('/')).name.equals(".devices", ignoreCase = true)
                    }
                    val hasLegacyConfig = files.any {
                        it.isDirectory && File(it.remotePath.trimEnd('/')).name.equals(".config", ignoreCase = true)
                    }
                    Result.success(hasNotes || hasDevices || hasLegacyConfig)
                } finally {
                    provider.disconnect()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun detectRestoreConflicts(
        service: ServiceConfig,
        remotePath: String,
        localFolder: File
    ): List<FileConflictGroup> = withContext(Dispatchers.IO) {
        try {
            val provider = getStorageProvider(service)
            try {
                val deviceId = DeviceIdentity.getDeviceId(context)
                val remoteFiles = discoverRemoteFiles(provider, remotePath, service, deviceId)
                val conflicts = mutableListOf<FileConflictGroup>()
                for ((relPath, remoteMeta) in remoteFiles) {
                    val localFile = try {
                        resolveSafeChild(localFolder, relPath.removePrefix("Notes/"))
                    } catch (e: SecurityException) {
                        Log.w(TAG, "Skipping unsafe remote restore path: $relPath", e)
                        continue
                    }
                    if (localFile.exists()) {
                        val localHash = BackupScanner.calculateSha256(localFile)
                        if (remoteMeta.contentHash != null && localHash != remoteMeta.contentHash) {
                            if (isConfigFile(relPath) || isTextBasedFile(relPath)) {
                                val tempDiffFile =
                                    File(context.cacheDir, "restore_diff_${UUID.randomUUID()}_${localFile.name}")
                                try {
                                    val dl = provider.downloadFile(remoteMeta.remotePath, tempDiffFile) { _, _ -> }
                                    if (dl.isSuccess && tempDiffFile.exists()) {
                                        val hasChanges = hasContentChanges(localFile, tempDiffFile)
                                        if (!hasChanges) {
                                            continue // Suppress conflict when semantic content is identical
                                        }
                                    }
                                } finally {
                                    tempDiffFile.delete()
                                }
                            }
                            val localVersion = FileVersionItem(
                                source = FileVersionSource.LOCAL,
                                fileName = localFile.name,
                                relativePath = relPath,
                                localFilePath = localFile.absolutePath,
                                sizeBytes = localFile.length(),
                                lastModifiedEpochMs = localFile.lastModified(),
                                contentHash = localHash
                            )
                            val remoteVersion = FileVersionItem(
                                source = FileVersionSource.REMOTE(
                                    serviceId = service.id,
                                    serviceName = service.name,
                                    providerType = service.providerType
                                ),
                                fileName = File(remoteMeta.remotePath).name,
                                relativePath = relPath,
                                localFilePath = localFile.absolutePath,
                                sizeBytes = remoteMeta.sizeBytes,
                                lastModifiedEpochMs = remoteMeta.lastModifiedEpochMs,
                                contentHash = remoteMeta.contentHash,
                                remotePath = remoteMeta.remotePath
                            )
                            conflicts.add(
                                FileConflictGroup(
                                    id = UUID.randomUUID().toString(),
                                    relativePath = relPath,
                                    localVersion = localVersion,
                                    remoteVersions = listOf(remoteVersion),
                                    classification = ReconciliationClassification.TRUE_CONFLICT
                                )
                            )
                        }
                    }
                }
                conflicts
            } finally {
                provider.disconnect()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun getStorageProvider(config: ServiceConfig): CloudStorageProvider {
        return StorageProviderFactory.createProvider(
            config = config,
            onTokenRefreshed = { accessToken, refreshToken, expiryEpochMs ->
                vault.updateOAuthTokens(config.id, accessToken, refreshToken.orEmpty(), expiryEpochMs)
            },
            onHostKeyTrusted = { fingerprint -> vault.saveHostKeyFingerprint(config.id, fingerprint) }
        )
    }

    private suspend fun listRemoteRecursively(
        provider: CloudStorageProvider,
        remoteDirectory: String,
        currentDepth: Int = 0,
        maxDepth: Int = 15
    ): List<RemoteFileMetadata> {
        if (currentDepth > maxDepth) return emptyList()
        val results = mutableListOf<RemoteFileMetadata>()
        val entries = provider.listFiles(remoteDirectory).getOrElse { err ->
            throw IllegalStateException("Failed to list remote directory '$remoteDirectory': ${err.message}", err)
        }
        for (entry in entries) {
            if (entry.isDirectory) {
                results.addAll(listRemoteRecursively(provider, entry.remotePath, currentDepth + 1, maxDepth))
            } else {
                results.add(entry)
            }
        }
        return results
    }

    private suspend fun listRemoteRecursivelyOptional(
        provider: CloudStorageProvider,
        remoteDirectory: String,
        currentDepth: Int = 0,
        maxDepth: Int = 15,
        throwOnUnexpectedError: Boolean = true
    ): List<RemoteFileMetadata> {
        if (currentDepth > maxDepth) return emptyList()
        val entries = provider.listFiles(remoteDirectory).getOrElse { err ->
            if (!throwOnUnexpectedError || isRemoteNotFoundError(err)) {
                return emptyList()
            }
            throw IllegalStateException("Failed to list remote directory '$remoteDirectory': ${err.message}", err)
        }
        val results = mutableListOf<RemoteFileMetadata>()
        for (entry in entries) {
            if (entry.isDirectory) {
                results.addAll(
                    listRemoteRecursivelyOptional(
                        provider = provider,
                        remoteDirectory = entry.remotePath,
                        currentDepth = currentDepth + 1,
                        maxDepth = maxDepth,
                        throwOnUnexpectedError = throwOnUnexpectedError
                    )
                )
            } else {
                results.add(entry)
            }
        }
        return results
    }

    private fun updateSyncActiveFlag(isSyncing: Boolean, serviceName: String?) {
        try {
            val flagFile = File(context.cacheDir, "sync_active.flag")
            if (isSyncing) flagFile.createNewFile() else flagFile.delete()
        } catch (_: Exception) {
        }
        try {
            val intent = android.content.Intent(dev.ilamparithi.aournalpp.CanvasCommandReceiver.ACTION_SYNC_STATE_CHANGED).apply {
                setPackage(context.packageName)
                putExtra(dev.ilamparithi.aournalpp.CanvasCommandReceiver.EXTRA_IS_SYNCING, isSyncing)
                putExtra(dev.ilamparithi.aournalpp.CanvasCommandReceiver.EXTRA_SERVICE_NAME, serviceName)
            }
            context.sendBroadcast(intent)
        } catch (_: Exception) {
        }
    }

    private suspend fun discoverRemoteNotesAndConfigs(
        provider: CloudStorageProvider,
        remoteRoot: String,
        service: ServiceConfig,
        deviceId: String,
        includeNotes: Boolean = true,
        includeConfigs: Boolean = true
    ): Map<String, RemoteFileMetadata> {
        val remoteMap = mutableMapOf<String, RemoteFileMetadata>()
        if (service.isCompleteBackupEnabled) {
            if (includeNotes) {
                val notesFolder = "$remoteRoot/Notes"
                val notesListing = listRemoteRecursivelyOptional(provider, notesFolder)
                for (meta in notesListing) {
                    if (!meta.isDirectory) {
                        val cleanPath = meta.remotePath.trim('/').replace('\\', '/')
                        val prefix = "$remoteRoot/Notes/".trim('/').replace('\\', '/') + "/"
                        if (!cleanPath.startsWith(prefix)) {
                            Log.w(TAG, "Skipping unexpected remote note path outside prefix '$prefix': $cleanPath")
                            continue
                        }
                        val relPath = "Notes/" + cleanPath.removePrefix(prefix).trim('/')
                        remoteMap[relPath] = meta
                    }
                }
            }

            // 2. Isolated Config domain (.devices/<deviceId>/.config)
            if (includeConfigs) {
                val configFolder = "$remoteRoot/.devices/$deviceId/.config"
                val configListing = listRemoteRecursivelyOptional(provider, configFolder)
                for (meta in configListing) {
                    if (!meta.isDirectory) {
                        val cleanPath = meta.remotePath.trim('/').replace('\\', '/')
                        val prefix = configFolder.trim('/').replace('\\', '/') + "/"
                        if (!cleanPath.startsWith(prefix)) {
                            Log.w(TAG, "Skipping unexpected remote config path outside prefix '$prefix': $cleanPath")
                            continue
                        }
                        val relPath = ".config/" + cleanPath.removePrefix(prefix).trim('/')
                        if (ConfigDiffSyncEngine.isAllowedConfigRelativePath(relPath)) {
                            remoteMap[relPath] = meta
                        }
                    }
                }
            }
        }
        return remoteMap
    }

    private suspend fun discoverRemoteCustomMappingFiles(
        provider: CloudStorageProvider,
        mapping: CustomFolderMapping
    ): Map<String, RemoteFileMetadata> {
        val remoteMap = mutableMapOf<String, RemoteFileMetadata>()
        val customListing = listRemoteRecursively(provider, mapping.remoteFolderPath)
        for (meta in customListing) {
            if (!meta.isDirectory) {
                val cleanPath = meta.remotePath.trim('/').replace('\\', '/')
                val prefix = mapping.remoteFolderPath.trim('/').replace('\\', '/') + "/"
                if (!cleanPath.startsWith(prefix)) {
                    Log.w(TAG, "Skipping unexpected remote custom mapping path outside prefix '$prefix': $cleanPath")
                    continue
                }
                val relPath = cleanPath.removePrefix(prefix).trim('/')
                remoteMap[relPath] = meta
            }
        }
        return remoteMap
    }

    private suspend fun discoverRemoteFiles(
        provider: CloudStorageProvider,
        remoteRoot: String,
        service: ServiceConfig,
        deviceId: String
    ): Map<String, RemoteFileMetadata> {
        val remoteMap = mutableMapOf<String, RemoteFileMetadata>()
        remoteMap.putAll(discoverRemoteNotesAndConfigs(provider, remoteRoot, service, deviceId))
        for (mapping in service.customMappings.filter { it.isEnabled }) {
            remoteMap.putAll(discoverRemoteCustomMappingFiles(provider, mapping))
        }
        return remoteMap
    }

    private fun resolveDestinationForItem(
        env: LinuxEnvironment,
        item: ReconciliationPlanItem,
        customMappings: List<CustomFolderMapping>
    ): File {
        if (item.localState != null) {
            return item.localState.file
        }
        if (item.scope.startsWith("custom_")) {
            val mappingId = item.scope.removePrefix("custom_")
            val mapping = customMappings.firstOrNull { it.id == mappingId }
            if (mapping != null) {
                return resolveSafeChild(File(mapping.localFolderPath), item.relativePath)
            }
        }
        return resolveLocalDestination(env, item.relativePath)
    }

    private fun resolveConflictRemotePath(
        rv: FileVersionItem,
        rvSource: FileVersionSource.REMOTE,
        service: ServiceConfig,
        relativePath: String,
        deviceId: String
    ): String {
        rv.remotePath?.takeIf { it.isNotBlank() }?.let { return it }
        if (rvSource.mappingId != null && !rvSource.mappingRemotePath.isNullOrBlank()) {
            return "${rvSource.mappingRemotePath.trimEnd('/')}/${relativePath.trimStart('/')}"
        }
        return resolveRemotePathForRel(getCompleteBackupRemoteRoot(service), deviceId, relativePath)
    }

    private fun resolveRemotePathForRel(remoteRoot: String, deviceId: String, relativePath: String): String {
        return when {
            relativePath.startsWith("Notes/") -> {
                val sub = relativePath.removePrefix("Notes/").trim('/')
                "$remoteRoot/Notes/$sub"
            }

            relativePath.startsWith(".config/") -> {
                val sub = relativePath.removePrefix(".config/").trim('/')
                "$remoteRoot/.devices/$deviceId/.config/$sub"
            }

            else -> "$remoteRoot/$relativePath"
        }
    }

    private fun resolveLocalDestination(env: LinuxEnvironment, relativePath: String): File {
        return Companion.resolveLocalDestination(env.getNotesDirectory(), relativePath)
    }

    private suspend fun migrateLegacyRemoteConfigIfNeeded(
        provider: CloudStorageProvider,
        remoteRoot: String,
        deviceId: String
    ) {
        try {
            val legacyConfigPath = "$remoteRoot/.config"
            val newDeviceConfigPath = "$remoteRoot/.devices/$deviceId/.config"

            val legacyListing = provider.listFiles(legacyConfigPath).getOrNull()
            if (!legacyListing.isNullOrEmpty()) {
                val newListing = provider.listFiles(newDeviceConfigPath).getOrNull()
                if (newListing.isNullOrEmpty()) {
                    Log.i(TAG, "Migrating legacy root .config/ to isolated .devices/$deviceId/.config/")
                    provider.createDirectory(newDeviceConfigPath)
                    for (file in legacyListing) {
                        if (!file.isDirectory) {
                            val fileName = File(file.remotePath).name
                            provider.renameOrMove(file.remotePath, "$newDeviceConfigPath/$fileName")
                        }
                    }
                    // Write device_info.json
                    val infoObj = JSONObject().apply {
                        put("deviceId", deviceId)
                        put("migratedAtEpochMs", System.currentTimeMillis())
                        put("client", "Aournal++")
                    }
                    val tempInfo = File(context.cacheDir, "device_info.json").apply { writeText(infoObj.toString()) }
                    provider.uploadFile(tempInfo, "$remoteRoot/.devices/$deviceId/device_info.json") { _, _ -> }
                    tempInfo.delete()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: Legacy config migration skipped", e)
        }
    }

    /**
     * Executes items concurrently with dynamic worker scaling based on [concurrencyFlow].
     * If concurrency is adjusted during execution (e.g. from UI settings), workers scale up
     * immediately or scale down gracefully as in-flight items complete.
     */
    private suspend fun <T> processWithDynamicConcurrency(
        items: List<T>,
        concurrencyFlow: StateFlow<Int> = FileTransferQueueManager.concurrencyWorkers,
        processItem: suspend (T) -> Unit
    ) = Companion.processWithDynamicConcurrency(items, concurrencyFlow, processItem)
}
