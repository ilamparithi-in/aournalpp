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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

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
    private val sharedHttpClient: OkHttpClient = OkHttpClient(),
    private val conflictManager: ConflictPersistenceManager = ConflictPersistenceManager.getInstance(context)
) {
    companion object {
        private const val TAG = "BackupEngine"
        const val COMPLETE_BACKUP_REMOTE_ROOT = "Aournalpp"
        private const val SYNC_LOCK_FILE_NAME = "aournal_cloud_sync.lock"

        fun getCompleteBackupRemoteRoot(service: ServiceConfig): String {
            val base = service.remoteBasePath.trim().trim('/')
            return if (base.isNotEmpty()) base else COMPLETE_BACKUP_REMOTE_ROOT
        }

        fun isConfigFile(pathOrName: String): Boolean = ConfigDiffSyncEngine.isConfigFile(pathOrName)
        fun isTextBasedFile(pathOrName: String): Boolean = ConfigDiffSyncEngine.isTextBasedFile(pathOrName)
        fun hasContentChanges(f1: File, f2: File): Boolean = ConfigDiffSyncEngine.hasContentChanges(f1, f2)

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
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): SyncResult = withContext(Dispatchers.IO) {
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
        FileTransferQueueManager.setSyncActive(true)

        try {
            // Verify reachability
            provider.testConnection().getOrThrow()

            val remoteRoot = getCompleteBackupRemoteRoot(serviceConfig)
            val deviceId = DeviceIdentity.getDeviceId(context)

            // Step 0: Legacy Remote Migration (Section 3.1)
            migrateLegacyRemoteConfigIfNeeded(provider, remoteRoot, deviceId)

            // Step 1 & 2: Discover and Reconcile across Complete Backup and Custom Mappings
            val scanner = BackupScanner(environment, vault.getExclusionFilter())
            val baseEntities = syncDao.getAllForService(serviceConfig.id)
            val baseMap = baseEntities.associateBy { "${it.scope}:${it.relativePath}" }

            val allPlans = mutableListOf<ReconciliationPlan>()

            // Domain A: Complete Backup (Notes & Config)
            if (serviceConfig.isCompleteBackupEnabled) {
                val scannedComplete = scanner.scanCompleteBackup(baseEntities.associateBy { it.relativePath })
                val localCompleteMap = scannedComplete.associate { scanned ->
                    scanned.relativePath to LocalFileState(
                        relativePath = scanned.relativePath,
                        file = scanned.file,
                        sizeBytes = scanned.sizeBytes,
                        lastModifiedEpochMs = scanned.lastModified,
                        sha256 = scanned.sha256
                    )
                }
                val remoteCompleteMap = discoverRemoteNotesAndConfigs(provider, remoteRoot, serviceConfig, deviceId)
                val baseCompleteMap = baseEntities
                    .filter { it.scope == BackupScope.NOTES.id || it.scope == BackupScope.CONFIG.id }
                    .associateBy { it.relativePath }

                val planComplete = reconciler.reconcile(
                    serviceConfig = serviceConfig,
                    scope = BackupScope.NOTES.id,
                    localFiles = localCompleteMap,
                    baseMetadata = baseCompleteMap,
                    remoteFiles = remoteCompleteMap,
                    resolveRemotePath = { relPath ->
                        resolveRemotePathForRel(remoteRoot, deviceId, relPath)
                    }
                )
                allPlans.add(planComplete)
            }

            // Domain B: Custom Mappings
            for (mapping in serviceConfig.customMappings.filter { it.isEnabled }) {
                val mappingScope = "custom_${mapping.id}"
                val scannedCustom = scanner.scanCustomMapping(mapping, baseEntities.associateBy { it.relativePath })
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
                val baseCustomMap = baseEntities
                    .filter { it.scope == mappingScope }
                    .associateBy { it.relativePath }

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

            val cleanDownloads = allPlans.flatMap { it.cleanDownloads }
            val cleanUploads = allPlans.flatMap { it.cleanUploads }
            val remoteDeletions = allPlans.flatMap { it.remoteDeletions }
            val localDeletions = allPlans.flatMap { it.localDeletions }
            val rawConflicts = allPlans.flatMap { it.conflicts }
            val tombstonesToPurge = allPlans.flatMap { it.tombstonesToPurge }
            val alignedWithoutTransfer = allPlans.flatMap { it.alignedWithoutTransfer }.toMutableList()

            // Semantic configuration diffing (spec Section 4.3): Filter out false conflicts where semantic content is identical
            val conflicts = mutableListOf<FileConflictGroup>()
            for (conflict in rawConflicts) {
                if (isConfigFile(conflict.relativePath) || isTextBasedFile(conflict.relativePath)) {
                    val remoteVer = conflict.remoteVersions.firstOrNull { it.remotePath != null }
                    val localPath = conflict.localFilePath?.takeIf { it.isNotEmpty() } ?: conflict.localVersion?.localFilePath ?: ""
                    val localFile = if (localPath.isNotEmpty()) File(localPath) else null
                    if (localFile != null && localFile.exists() && remoteVer?.remotePath != null) {
                        val tempDiffFile = File(context.cacheDir, "diff_check_${UUID.randomUUID()}_${localFile.name}")
                        try {
                            val dl = provider.downloadFile(remoteVer.remotePath, tempDiffFile) { _, _ -> }
                            if (dl.isSuccess && tempDiffFile.exists()) {
                                val hasChanges = hasContentChanges(localFile, tempDiffFile)
                                if (!hasChanges) {
                                    Log.i(TAG, "Suppressed false conflict via semantic diff for config/text file: ${conflict.relativePath}")
                                    syncDao.insertOrUpdate(
                                        SyncMetadataEntity(
                                            serviceId = serviceConfig.id,
                                            relativePath = conflict.relativePath,
                                            scope = if (conflict.relativePath.startsWith(".config")) BackupScope.CONFIG.id else BackupScope.NOTES.id,
                                            localSha256 = conflict.localVersion?.contentHash ?: BackupScanner.calculateSha256(localFile),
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
                conflicts.add(conflict)
            }

            val totalCandidateDeletions = allPlans.sumOf { it.totalCandidateDeletions }
            val totalRepoCount = allPlans.sumOf { it.cleanUploads.size + it.cleanDownloads.size + it.alignedWithoutTransfer.size + it.conflicts.size + it.totalCandidateDeletions }

            // Step 4: Evaluate Mass-Deletion Circuit Breaker (Section 6.3)
            val cbEval = circuitBreaker.evaluate(serviceConfig, totalCandidateDeletions, totalRepoCount)

            var filesUploaded = 0
            var filesDownloaded = 0
            var filesDeletedLocally = 0
            var filesDeletedRemotely = 0
            var filesSkipped = alignedWithoutTransfer.size
            var filesFailed = 0
            var totalBytesTransferred = 0L
            val errors = mutableListOf<String>()

            if (cbEval.isTripped) {
                Log.w(TAG, "Mass deletion halted by circuit breaker for ${serviceConfig.name}: ${cbEval.reason}")
                errors.add("Mass deletion circuit breaker tripped: ${cbEval.reason}")
            }

            // Step 5: Execute Clean Ingress (Downloads)
            for (item in cleanDownloads) {
                val remoteMeta = item.remoteState ?: continue
                val destFile = resolveDestinationForItem(environment, item, serviceConfig.customMappings)
                destFile.parentFile?.mkdirs()

                val transferId = "dl_${serviceConfig.id}_${item.scope}_${item.relativePath.hashCode()}"
                val transferItem = TransferItem(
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
                )
                FileTransferQueueManager.enqueue(transferItem)
                FileTransferQueueManager.markStarted(transferId)

                val dlResult = provider.downloadFile(item.resolvedRemotePath, destFile) { transferred, total ->
                    FileTransferQueueManager.updateProgress(transferId, transferred, total)
                }

                if (dlResult.isSuccess) {
                    if (remoteMeta.lastModifiedEpochMs > 0L) {
                        destFile.setLastModified(remoteMeta.lastModifiedEpochMs)
                    }
                    val hash = remoteMeta.contentHash ?: BackupScanner.calculateSha256(destFile)
                    syncDao.insertOrUpdate(
                        SyncMetadataEntity(
                            serviceId = serviceConfig.id,
                            relativePath = item.relativePath,
                            scope = item.scope,
                            localSha256 = hash,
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
                    filesDownloaded++
                    totalBytesTransferred += destFile.length()
                } else {
                    val err = dlResult.exceptionOrNull()?.message ?: "Download failed"
                    FileTransferQueueManager.markFailed(transferId, err)
                    errors.add("Download ${item.relativePath}: $err")
                    filesFailed++
                }
            }

            // Step 6: Execute Clean Egress (Uploads)
            for (item in cleanUploads) {
                val localState = item.localState ?: continue
                val transferId = "ul_${serviceConfig.id}_${item.scope}_${item.relativePath.hashCode()}"
                val transferItem = TransferItem(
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
                )
                FileTransferQueueManager.enqueue(transferItem)
                FileTransferQueueManager.markStarted(transferId)

                val ulResult = provider.uploadFile(localState.file, item.resolvedRemotePath) { transferred, total ->
                    FileTransferQueueManager.updateProgress(transferId, transferred, total)
                }

                if (ulResult.isSuccess) {
                    syncDao.insertOrUpdate(
                        SyncMetadataEntity(
                            serviceId = serviceConfig.id,
                            relativePath = item.relativePath,
                            scope = item.scope,
                            localSha256 = localState.sha256,
                            remoteHash = localState.sha256,
                            localLastModified = localState.lastModifiedEpochMs,
                            remoteLastModified = localState.lastModifiedEpochMs,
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
                    filesUploaded++
                    totalBytesTransferred += localState.sizeBytes
                } else {
                    val err = ulResult.exceptionOrNull()?.message ?: "Upload failed"
                    FileTransferQueueManager.markFailed(transferId, err)
                    errors.add("Upload ${item.relativePath}: $err")
                    filesFailed++
                }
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
                            val trashFolder = File(environment.getNotesDirectory(), ".trash/${SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())}")
                            trashFolder.mkdirs()
                            val dest = File(trashFolder, targetFile.name)
                            if (targetFile.renameTo(dest)) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedLocally++
                            } else if (targetFile.delete()) {
                                syncDao.delete(serviceConfig.id, item.scope, item.relativePath)
                                filesDeletedLocally++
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
                            remoteHash = remote.contentHash ?: local.sha256,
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

            // Update service status in vault
            vault.saveService(
                serviceConfig.copy(
                    lastSyncedAtEpochMs = System.currentTimeMillis(),
                    lastSyncStatus = if (errors.isEmpty() && !cbEval.isTripped) "SUCCESS" else errors.firstOrNull() ?: "COMPLETED_WITH_WARNINGS"
                )
            )

            SyncResult(
                serviceId = serviceConfig.id,
                serviceName = serviceConfig.name,
                totalFilesEvaluated = totalRepoCount,
                filesUploaded = filesUploaded,
                filesDownloaded = filesDownloaded,
                filesDeletedLocally = filesDeletedLocally,
                filesDeletedRemotely = filesDeletedRemotely,
                filesSkipped = filesSkipped,
                filesFailed = filesFailed,
                totalBytesTransferred = totalBytesTransferred,
                durationMs = System.currentTimeMillis() - startTime,
                errors = errors,
                detectedConflicts = conflicts,
                massDeletionHalted = cbEval.isTripped,
                massDeletionPendingCount = if (cbEval.isTripped) totalCandidateDeletions else 0
            )
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed for ${serviceConfig.name}", e)
            vault.saveService(
                serviceConfig.copy(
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
            provider.disconnect()
            lock.release()
        }
    }

    suspend fun performMultiServiceSync(
        services: List<ServiceConfig> = vault.getAllServices().filter { it.isEnabled },
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): List<SyncResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SyncResult>()
        val total = services.size
        for ((idx, service) in services.withIndex()) {
            onProgress?.invoke(idx + 1, total, "[${service.name}] Synchronizing...")
            val result = performSync(service)
            results.add(result)
        }
        results
    }

    suspend fun performBackup(
        serviceConfig: ServiceConfig,
        concurrency: Int = 2,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): SyncResult = performSync(serviceConfig)

    suspend fun performMultiServiceBackup(
        concurrency: Int = 2,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null
    ): List<SyncResult> = performMultiServiceSync(onProgress = onProgress)

    suspend fun resolveConflicts(
        resolutions: List<FileConflictResolution>,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null,
        onLog: ((String) -> Unit)? = null
    ): ConflictResolutionReport = executeConflictResolutions(resolutions, onProgress, onLog)

    fun prepareAndEnqueueConflictTransfers(resolutions: List<FileConflictResolution>): List<TransferItem> {
        val environment = env ?: LinuxEnvironment(context)
        val items = mutableListOf<TransferItem>()
        for (res in resolutions) {
            when (val action = res.action) {
                is ConflictResolutionAction.ChoosePrimary -> {
                    val primary = action.chosenVersion
                    if (primary.source is FileVersionSource.REMOTE && primary.remotePath != null) {
                        val destFile = resolveLocalDestination(environment, res.relativePath)
                        val item = TransferItem(
                            id = "conflict_${res.conflictGroupId}_${primary.fileName}",
                            serviceId = primary.source.serviceId,
                            serviceName = primary.source.serviceName,
                            localFilePath = destFile.absolutePath,
                            remotePath = primary.remotePath,
                            fileName = primary.fileName,
                            direction = TransferDirection.DOWNLOAD,
                            totalBytes = primary.sizeBytes,
                            scope = BackupScope.NOTES.id,
                            relativePath = res.relativePath
                        )
                        FileTransferQueueManager.enqueue(item)
                        items.add(item)
                    }
                }
                is ConflictResolutionAction.KeepAlongside,
                is ConflictResolutionAction.KeepBoth -> {
                    val versions = if (action is ConflictResolutionAction.KeepAlongside) {
                        action.versionsToKeep
                    } else {
                        conflictManager.getConflicts().firstOrNull { it.id == res.conflictGroupId }?.remoteVersions ?: emptyList()
                    }
                    for (rv in versions) {
                        if (rv.source is FileVersionSource.REMOTE && rv.remotePath != null) {
                            val baseName = File(res.relativePath).nameWithoutExtension
                            val ext = File(res.relativePath).extension
                            val suffix = rv.source.sanitizedFileSuffix
                            val newFileName = "$baseName ($suffix).$ext"
                            val parent = File(res.relativePath).parent ?: ""
                            val newRelPath = if (parent.isNotEmpty()) "$parent/$newFileName" else newFileName
                            val destFile = resolveLocalDestination(environment, newRelPath)
                            val item = TransferItem(
                                id = "conflict_${res.conflictGroupId}_${rv.fileName}_alongside",
                                serviceId = rv.source.serviceId,
                                serviceName = rv.source.serviceName,
                                localFilePath = destFile.absolutePath,
                                remotePath = rv.remotePath,
                                fileName = newFileName,
                                direction = TransferDirection.DOWNLOAD,
                                totalBytes = rv.sizeBytes,
                                scope = BackupScope.NOTES.id,
                                relativePath = newRelPath
                            )
                            FileTransferQueueManager.enqueue(item)
                            items.add(item)
                        }
                    }
                }
                is ConflictResolutionAction.ResolveSelection -> {
                    // Handled recursively in executeConflictResolutions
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
            try {
                when (val action = res.action) {
                    is ConflictResolutionAction.ChoosePrimary -> {
                        val primary = action.chosenVersion
                        val destFile = resolveLocalDestination(environment, res.relativePath)
                        if (primary.source is FileVersionSource.REMOTE) {
                            val service = vault.getService(primary.source.serviceId)
                            if (service != null && primary.remotePath != null) {
                                val provider = getStorageProvider(service)
                                try {
                                    val dl = provider.downloadFile(primary.remotePath, destFile) { _, _ -> }
                                    if (dl.isSuccess) {
                                        updated++
                                        syncDao.insertOrUpdate(
                                            SyncMetadataEntity(
                                                serviceId = service.id,
                                                relativePath = res.relativePath,
                                                scope = BackupScope.NOTES.id,
                                                localSha256 = primary.contentHash ?: BackupScanner.calculateSha256(destFile),
                                                remoteHash = primary.contentHash,
                                                localLastModified = destFile.lastModified(),
                                                remoteLastModified = primary.lastModifiedEpochMs,
                                                sizeBytes = destFile.length(),
                                                lastSyncedAt = System.currentTimeMillis(),
                                                deviceId = DeviceIdentity.getDeviceId(context),
                                                syncStatus = "IN_SYNC"
                                            )
                                        )
                                    }
                                } finally {
                                    provider.disconnect()
                                }
                            }
                        } else {
                            // Local version is primary; will push on next sync cycle
                            updated++
                        }
                        conflictManager.removeConflict(res.conflictGroupId)
                    }
                    is ConflictResolutionAction.KeepAlongside,
                    is ConflictResolutionAction.KeepBoth -> {
                        val versions = if (action is ConflictResolutionAction.KeepAlongside) {
                            action.versionsToKeep
                        } else {
                            conflictManager.getConflicts().firstOrNull { it.id == res.conflictGroupId }?.remoteVersions ?: emptyList()
                        }
                        for (rv in versions) {
                            if (rv.source is FileVersionSource.REMOTE && rv.remotePath != null) {
                                val service = vault.getService(rv.source.serviceId) ?: continue
                                val provider = getStorageProvider(service)
                                try {
                                    val baseName = File(res.relativePath).nameWithoutExtension
                                    val ext = File(res.relativePath).extension
                                    val suffix = rv.source.sanitizedFileSuffix
                                    val newFileName = "$baseName ($suffix).$ext"
                                    val parent = File(res.relativePath).parent ?: ""
                                    val newRelPath = if (parent.isNotEmpty()) "$parent/$newFileName" else newFileName
                                    val branchDest = resolveLocalDestination(environment, newRelPath)
                                    branchDest.parentFile?.mkdirs()

                                    val dl = provider.downloadFile(rv.remotePath, branchDest) { _, _ -> }
                                    if (dl.isSuccess) {
                                        savedAlongside++
                                    }
                                } finally {
                                    provider.disconnect()
                                }
                            }
                        }
                        conflictManager.removeConflict(res.conflictGroupId)
                    }
                    is ConflictResolutionAction.ResolveSelection -> {
                        // Designates primary and branches alongsides
                        executeConflictResolutions(
                            listOf(
                                FileConflictResolution(res.conflictGroupId, res.relativePath, ConflictResolutionAction.ChoosePrimary(action.primaryVersion)),
                                FileConflictResolution(res.conflictGroupId, res.relativePath, ConflictResolutionAction.KeepAlongside(action.alongsideVersions))
                            )
                        )
                    }
                    is ConflictResolutionAction.Skip -> {
                        skipped++
                    }
                }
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
        val service = vault.getService(item.serviceId) ?: return@withContext Result.failure(IllegalStateException("Service not found"))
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
                        else FileTransferQueueManager.markFailed(item.id, res.exceptionOrNull()?.message ?: "Retry failed")
                    }
                }
                TransferDirection.DOWNLOAD -> {
                    val file = File(item.localFilePath)
                    provider.downloadFile(item.remotePath, file) { transferred, total ->
                        FileTransferQueueManager.updateProgress(item.id, transferred, total)
                    }.also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(item.id, res.exceptionOrNull()?.message ?: "Retry failed")
                    }
                }
                TransferDirection.DELETE_REMOTE -> {
                    provider.deleteFile(item.remotePath).also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(item.id, res.exceptionOrNull()?.message ?: "Retry failed")
                    }
                }
                TransferDirection.TRASH_REMOTE -> {
                    provider.moveToTrash(item.remotePath).also { res ->
                        if (res.isSuccess) FileTransferQueueManager.markCompleted(item.id)
                        else FileTransferQueueManager.markFailed(item.id, res.exceptionOrNull()?.message ?: "Retry failed")
                    }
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
                    val trashFolder = File(envLocal.getNotesDirectory(), ".trash")
                    trashFolder.mkdirs()
                    val dest = File(trashFolder, file.name)
                    if (file.renameTo(dest) || file.delete()) {
                        FileTransferQueueManager.markCompleted(item.id)
                        Result.success(Unit)
                    } else {
                        FileTransferQueueManager.markFailed(item.id, "Local trash failed")
                        Result.failure(Exception("Local trash failed"))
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
            try {
                val provider = getStorageProvider(service)
                val remoteRoot = getCompleteBackupRemoteRoot(service)
                val remoteListing = discoverRemoteFiles(provider, remoteRoot, service, deviceId)
                val base = syncDao.getAllForService(service.id).associateBy { it.relativePath }
                val count = remoteListing.count { (rel, meta) ->
                    val b = base[rel]
                    b == null || b.remoteHash != meta.contentHash
                }
                if (count > 0) {
                    changes[service.name] = count
                }
                provider.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "Error checking remote changes for ${service.name}", e)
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
        concurrency: Int = 2,
        onProgress: ((current: Int, total: Int, currentFile: String) -> Unit)? = null,
        onLog: ((String) -> Unit)? = null
    ): dev.ilamparithi.aournalpp.backup.model.RestoreResult = withContext(Dispatchers.IO) {
        onLog?.invoke("Starting restoration from ${serviceConfig.name}...")
        val syncResult = performSync(serviceConfig, onProgress)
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
            hasRestoredConfigs = restoreConfigs
        )
    }

    suspend fun hasRemoteConfigs(service: ServiceConfig, remotePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val provider = getStorageProvider(service)
            try {
                val deviceId = DeviceIdentity.getDeviceId(context)
                val deviceConfigFolder = "${remotePath.trimEnd('/')}/.devices/$deviceId/.config"
                val deviceFiles = provider.listFiles(deviceConfigFolder).getOrNull()
                if (!deviceFiles.isNullOrEmpty()) return@withContext true

                val legacyConfigFolder = "${remotePath.trimEnd('/')}/.config"
                val legacyFiles = provider.listFiles(legacyConfigFolder).getOrNull()
                !legacyFiles.isNullOrEmpty()
            } finally {
                provider.disconnect()
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun checkRemoteCompleteSync(service: ServiceConfig, remotePath: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val provider = getStorageProvider(service)
            try {
                val files = provider.listFiles(remotePath).getOrDefault(emptyList())
                val hasNotes = files.any { it.isDirectory && (File(it.remotePath).name == "Notes" || it.remotePath.endsWith("/Notes")) }
                val hasDevices = files.any { it.isDirectory && (File(it.remotePath).name == ".devices" || it.remotePath.endsWith("/.devices")) }
                val hasLegacyConfig = files.any { it.isDirectory && (File(it.remotePath).name == ".config" || it.remotePath.endsWith("/.config")) }
                Result.success(hasNotes || hasDevices || hasLegacyConfig)
            } finally {
                provider.disconnect()
            }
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
                    val localFile = File(localFolder, relPath.removePrefix("Notes/"))
                    if (localFile.exists()) {
                        val localHash = BackupScanner.calculateSha256(localFile)
                        if (remoteMeta.contentHash != null && localHash != remoteMeta.contentHash) {
                            if (isConfigFile(relPath) || isTextBasedFile(relPath)) {
                                val tempDiffFile = File(context.cacheDir, "restore_diff_${UUID.randomUUID()}_${localFile.name}")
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
            onTokenRefreshed = { _, _, _ -> },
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
        val entries = provider.listFiles(remoteDirectory).getOrNull() ?: return emptyList()
        for (entry in entries) {
            if (entry.isDirectory) {
                results.addAll(listRemoteRecursively(provider, entry.remotePath, currentDepth + 1, maxDepth))
            } else {
                results.add(entry)
            }
        }
        return results
    }

    private suspend fun discoverRemoteNotesAndConfigs(
        provider: CloudStorageProvider,
        remoteRoot: String,
        service: ServiceConfig,
        deviceId: String
    ): Map<String, RemoteFileMetadata> {
        val remoteMap = mutableMapOf<String, RemoteFileMetadata>()
        if (service.isCompleteBackupEnabled) {
            val notesFolder = "$remoteRoot/Notes"
            val notesListing = listRemoteRecursively(provider, notesFolder)
            for (meta in notesListing) {
                if (!meta.isDirectory) {
                    val cleanPath = meta.remotePath.trim('/').replace('\\', '/')
                    val prefix = "$remoteRoot/Notes/".trim('/').replace('\\', '/')
                    val relPath = if (cleanPath.startsWith(prefix)) {
                        "Notes/" + cleanPath.removePrefix(prefix).trim('/')
                    } else {
                        "Notes/" + File(cleanPath).name
                    }
                    remoteMap[relPath] = meta
                }
            }

            // 2. Isolated Config domain (.devices/<deviceId>/.config)
            val configFolder = "$remoteRoot/.devices/$deviceId/.config"
            val configListing = listRemoteRecursively(provider, configFolder)
            for (meta in configListing) {
                if (!meta.isDirectory) {
                    val cleanPath = meta.remotePath.trim('/').replace('\\', '/')
                    val prefix = configFolder.trim('/').replace('\\', '/')
                    val relPath = if (cleanPath.startsWith(prefix)) {
                        ".config/" + cleanPath.removePrefix(prefix).trim('/')
                    } else {
                        ".config/" + File(cleanPath).name
                    }
                    remoteMap[relPath] = meta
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
                val prefix = mapping.remoteFolderPath.trim('/').replace('\\', '/')
                val relPath = if (cleanPath.startsWith(prefix)) {
                    cleanPath.removePrefix(prefix).trim('/')
                } else {
                    File(cleanPath).name
                }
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
        return when {
            relativePath.startsWith("Notes/") -> {
                val sub = relativePath.removePrefix("Notes/").trim('/')
                resolveSafeChild(env.getNotesDirectory(), sub)
            }
            relativePath.startsWith(".config/") -> {
                val sub = relativePath.removePrefix(".config/").trim('/')
                resolveSafeChild(env.xournalConfigDir, sub)
            }
            else -> resolveSafeChild(env.getNotesDirectory(), relativePath)
        }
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
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: Legacy config migration skipped", e)
        }
    }
}
