package dev.ilamparithi.aournalpp.backup.model

import java.util.UUID

/**
 * Supported remote storage providers and protocols.
 * Ordered with dedicated services first (alphabetically), then standard protocols (alphabetically).
 */
enum class StorageProviderType(
    val id: String,
    val displayName: String,
    val isDedicatedService: Boolean,
    val defaultPort: Int? = null,
    val defaultScheme: String = "https"
) {
    // Dedicated Cloud Services (Alphabetical)
    GOOGLE_DRIVE("gdrive", "Google Drive", isDedicatedService = true, defaultPort = null, defaultScheme = "https"),
    NEXTCLOUD("nextcloud", "Nextcloud", isDedicatedService = true, defaultPort = 443, defaultScheme = "https"),

    // Standard Protocols (Alphabetical)
    FTP("ftp", "FTP / FTPS", isDedicatedService = false, defaultPort = 21, defaultScheme = "ftp"),
    SFTP("sftp", "SFTP", isDedicatedService = false, defaultPort = 22, defaultScheme = "sftp"),
    SMB3("smb3", "SMB3 / Samba", isDedicatedService = false, defaultPort = 445, defaultScheme = "smb"),
    WEBDAV("webdav", "WebDAV", isDedicatedService = false, defaultPort = 443, defaultScheme = "https");

    companion object {
        fun fromId(id: String): StorageProviderType {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: WEBDAV
        }

        /**
         * Returns all provider types ordered with dedicated services alphabetically first,
         * followed by standard protocols alphabetically.
         */
        fun getOrderedTypes(): List<StorageProviderType> {
            val services = entries.filter { it.isDedicatedService }.sortedBy { it.displayName }
            val protocols = entries.filter { !it.isDedicatedService }.sortedBy { it.displayName }
            return services + protocols
        }
    }
}

/**
 * Metadata representation of a file or directory on a remote storage provider.
 */
data class RemoteFileMetadata(
    val remotePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val contentHash: String? = null // ETag, MD5, or SHA-256
)

/**
 * Target domain scopes for complete backup mirroring.
 */
enum class BackupScope(val id: String, val displayName: String) {
    NOTES("notes", "Notes & Documents (~/Notes)"),
    CONFIG("config", "Settings & Palettes (~/.config/xournalpp)");

    companion object {
        fun fromId(id: String): BackupScope? {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
        }

        /**
         * Returns true for paths stored under the `config` scope (`.config/` files and
         * per-folder `.aoppfolder` metadata files, which still live in their own folders).
         */
        fun isConfigScopePath(relativePath: String): Boolean {
            val normalized = relativePath.trim().replace('\\', '/')
            return normalized.startsWith(".config/") ||
                normalized == ".config" ||
                normalized == ".aoppfolder" ||
                normalized.endsWith("/.aoppfolder")
        }

        fun resolveForPath(relativePath: String, defaultScope: String = NOTES.id): String {
            if (defaultScope.startsWith("custom_")) return defaultScope
            return if (isConfigScopePath(relativePath)) CONFIG.id else NOTES.id
        }
    }
}

/**
 * Remote Deletion Policy: Governs what occurs on the remote cloud storage
 * when a file is deleted locally on the Android device.
 */
enum class RemoteDeletionPolicy(val id: String, val displayName: String, val description: String) {
    MOVE_TO_REMOTE_TRASH(
        id = "move_to_remote_trash",
        displayName = "Move to Remote Trash",
        description = "Safely quarantine deleted remote files to cloud trash or .trash/ directory"
    ),
    DELETE_PERMANENTLY(
        id = "delete_permanently",
        displayName = "Delete Permanently",
        description = "Immediately and irreversibly delete the file from the cloud server"
    ),
    DETACH_AND_KEEP_REMOTE(
        id = "detach_and_keep_remote",
        displayName = "Detach & Keep on Cloud",
        description = "Clear local synchronization record and retain the file in cloud storage"
    ),
    ASK_USER(
        id = "ask_user",
        displayName = "Ask User Confirmation",
        description = "Hold remote deletions and prompt for explicit confirmation before deleting"
    );

    companion object {
        fun fromId(id: String): RemoteDeletionPolicy {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MOVE_TO_REMOTE_TRASH
        }
    }
}

/**
 * Local Deletion Policy: Governs what occurs on the local Android tablet
 * when a file is deleted on the cloud server.
 */
enum class LocalDeletionPolicy(val id: String, val displayName: String, val description: String) {
    MOVE_TO_LOCAL_TRASH(
        id = "move_to_local_trash",
        displayName = "Move to Local Trash",
        description = "Move local note to ~/Notes/.trash/ folder with 30-day retention"
    ),
    DELETE_LOCAL_PERMANENTLY(
        id = "delete_local_permanently",
        displayName = "Delete Permanently",
        description = "Delete the local note immediately from tablet storage"
    ),
    KEEP_LOCAL_AND_DETACH(
        id = "keep_local_and_detach",
        displayName = "Keep Local & Detach",
        description = "Retain the local file and clear the remote synchronization link"
    ),
    ASK_USER(
        id = "ask_user",
        displayName = "Ask User Confirmation",
        description = "Hold local deletions and prompt for explicit confirmation before removing"
    );

    companion object {
        fun fromId(id: String): LocalDeletionPolicy {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MOVE_TO_LOCAL_TRASH
        }
    }
}

/**
 * Mass-Deletion Safeguards configuration (Circuit Breaker).
 */
data class MassDeletionSafeguards(
    val maxDeletionCount: Int = 5,
    val maxDeletionPercentage: Int = 25
)

/**
 * 12-State Reconciliation Classification per Section 5.1 of Cloud Sync Specification.
 */
enum class ReconciliationClassification(val stateId: Int, val description: String) {
    IN_SYNC(1, "Unchanged on both sides"),
    CLEAN_LOCAL_MOD(2, "Modified locally, clean egress"),
    CLEAN_REMOTE_MOD(3, "Modified remotely, clean ingress"),
    LOCAL_DELETION(4, "Deleted locally, clean state"),
    REMOTE_DELETION(5, "Deleted remotely, clean state"),
    NEW_LOCAL_FILE(6, "New local file, upload"),
    NEW_REMOTE_FILE(7, "New remote file, auto-pull"),
    TRUE_CONFLICT(8, "Concurrent modification on both local and remote"),
    DELETE_MOD_CONFLICT(9, "Deleted locally but modified remotely"),
    MOD_DELETE_CONFLICT(10, "Modified locally but deleted remotely"),
    DUAL_DELETION(11, "Deleted on both local and remote"),
    INITIAL_COLLISION(12, "Pre-existing different files at same path on first sync");

    val isConflict: Boolean
        get() = this == TRUE_CONFLICT || this == DELETE_MOD_CONFLICT || this == MOD_DELETE_CONFLICT || this == INITIAL_COLLISION
}

/**
 * Legacy conflict policy retained for backwards compatibility.
 */
enum class ConflictResolutionPolicy(val id: String, val displayName: String, val description: String) {
    KEEP_NEWER(
        id = "keep_newer",
        displayName = "Keep Newer (Timestamp-based)",
        description = "Overwrite only if incoming file has a newer last-modified timestamp"
    ),
    OVERWRITE_LOCAL(
        id = "overwrite_local",
        displayName = "Overwrite Local",
        description = "Always overwrite local files with remote cloud versions"
    ),
    SKIP_CONFLICTS(
        id = "skip_conflicts",
        displayName = "Skip Conflicts",
        description = "Do not overwrite existing local files; only download missing files"
    ),
    ASK_USER(
        id = "ask_user",
        displayName = "Ask User (Interactive Resolution)",
        description = "Hold conflicting files and prompt user to choose versions"
    );

    companion object {
        fun fromId(id: String): ConflictResolutionPolicy {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: KEEP_NEWER
        }
    }
}

/**
 * Custom mapping between a local folder and a remote directory.
 */
data class CustomFolderMapping(
    val id: String = UUID.randomUUID().toString(),
    val serviceId: String,
    val name: String = "",
    val localFolderPath: String,
    val remoteFolderPath: String,
    val isEnabled: Boolean = true
)

/**
 * Item within a reusable mapping template set.
 */
data class MappingTemplateItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val localFolderPath: String,
    val remoteFolderPath: String,
    val isEnabled: Boolean = true
)

/**
 * Named reusable profile or template containing multiple folder mapping items.
 */
data class MappingSet(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val items: List<MappingTemplateItem> = emptyList()
) {
    companion object {
        fun filter(sets: List<MappingSet>, query: String): List<MappingSet> {
            if (query.isBlank()) return sets
            val q = query.trim().lowercase()
            return sets.filter { set ->
                set.name.lowercase().contains(q) ||
                    set.description.lowercase().contains(q) ||
                    set.items.any { item ->
                        item.name.lowercase().contains(q) ||
                            item.localFolderPath.lowercase().contains(q) ||
                            item.remoteFolderPath.lowercase().contains(q)
                    }
            }
        }
    }
}

/**
 * Result of checking whether local and remote folders in a custom mapping exist.
 */
data class FolderValidationResult(
    val mappingId: String,
    val localExists: Boolean,
    val remoteExists: Boolean,
    val checkedAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Configurable exclusion filter for scanning local files.
 */
data class ExclusionFilterConfig(
    val isWhitelistMode: Boolean = false,
    val syncTrash: Boolean = false,
    val regexPatterns: List<String> = emptyList(),
    val excludedExtensions: Set<String> = emptySet(),
    val includedExtensions: Set<String>? = null, // null means all allowed by scope
    val excludedFolderPaths: Set<String> = emptySet(),
    val skipDefaultTransient: Boolean = true
) {
    companion object {
        val DEFAULT = ExclusionFilterConfig(
            isWhitelistMode = false,
            syncTrash = false,
            regexPatterns = listOf(
                "^\\..*\\.autosave\\.xopp$",
                "^\\..*\\.xopp~$",
                "^\\.X0-lock$",
                "^\\.X11-unix$",
                "^bootstrap_installed\\.ver$"
            ),
            excludedExtensions = setOf("sock", "swp", "tmp", "cache", "log"),
            skipDefaultTransient = true
        )
    }
}

/**
 * Configuration parameters for a configured cloud storage service.
 */
data class ServiceConfig(
    val id: String,
    val name: String,
    val providerType: StorageProviderType,
    val serverUrl: String = "",
    val host: String = "",
    val port: Int = providerType.defaultPort ?: 443,
    val username: String = "",
    val passwordOrSecret: String = "",
    val privateKey: String = "",
    val privateKeyPassphrase: String = "",
    val authToken: String = "",
    val refreshToken: String = "",
    val tokenExpiryEpochMs: Long = 0L,
    val accountIdentifier: String = "",
    val shareName: String = "",
    val domain: String = "",
    val remoteBasePath: String = "",
    val isFtpsImplicit: Boolean = false,
    val isFtpsExplicit: Boolean = true,
    val trustSelfSignedCerts: Boolean = false,
    val allowParallelConnections: Boolean = false,
    val isCompleteBackupEnabled: Boolean = true,
    val isEnabled: Boolean = true,
    val hostKeyFingerprint: String = "",
    val lastSyncedAtEpochMs: Long = 0L,
    val lastSyncStatus: String? = null,
    val customMappings: List<CustomFolderMapping> = emptyList(),
    val remoteDeletionPolicy: RemoteDeletionPolicy = RemoteDeletionPolicy.MOVE_TO_REMOTE_TRASH,
    val localDeletionPolicy: LocalDeletionPolicy = LocalDeletionPolicy.MOVE_TO_LOCAL_TRASH,
    val maxDeletionCount: Int = 5,
    val maxDeletionPercentage: Int = 25
) {
    /**
     * Generates a deterministic unique key identifying the account/endpoint (Section 2.1).
     */
    fun getAccountKey(): String = when (providerType) {
        StorageProviderType.GOOGLE_DRIVE -> {
            val acc = accountIdentifier.ifBlank { username }.ifBlank { name }.trim().lowercase()
            "gdrive::$acc"
        }
        StorageProviderType.NEXTCLOUD, StorageProviderType.WEBDAV -> {
            val cleanUrl = serverUrl.trim().trimEnd('/').lowercase()
            val user = username.trim().lowercase()
            "${providerType.id}::$cleanUrl::$user"
        }
        StorageProviderType.SFTP, StorageProviderType.FTP -> {
            val h = host.trim().lowercase()
            val user = username.trim().lowercase()
            "${providerType.id}::$h:$port::$user"
        }
        StorageProviderType.SMB3 -> {
            val h = host.trim().lowercase()
            val share = shareName.trim().lowercase()
            val user = username.trim().lowercase()
            "smb3::$h:$port/$share::$user"
        }
    }
}

/**
 * Summary result of a completed or partial sync operation.
 */
data class SyncResult(
    val serviceId: String,
    val serviceName: String,
    val totalFilesEvaluated: Int = 0,
    val filesUploaded: Int = 0,
    val filesDownloaded: Int = 0,
    val filesDeletedLocally: Int = 0,
    val filesDeletedRemotely: Int = 0,
    val filesSkipped: Int = 0,
    val filesFailed: Int = 0,
    val totalBytesTransferred: Long = 0L,
    val durationMs: Long = 0L,
    val errors: List<String> = emptyList(),
    val detectedConflicts: List<FileConflictGroup> = emptyList(),
    val massDeletionHalted: Boolean = false,
    val massDeletionPendingCount: Int = 0
) {
    val isSuccess: Boolean get() = filesFailed == 0 && errors.isEmpty() && !massDeletionHalted
}

/**
 * Retained for backward-compatibility aliases where BackupResult / RestoreResult were used.
 */
typealias BackupResult = SyncResult

data class RestoreResult(
    val serviceId: String,
    val serviceName: String,
    val totalFilesDiscovered: Int,
    val filesRestored: Int,
    val filesSkipped: Int,
    val filesFailed: Int,
    val totalBytesDownloaded: Long,
    val durationMs: Long,
    val errors: List<String> = emptyList(),
    val hasRestoredConfigs: Boolean = false
) {
    val isSuccess: Boolean get() = filesFailed == 0 && errors.isEmpty()
}

/**
 * Sync comparison status between local workspace config and remote cloud backup.
 */
enum class ConfigSyncStatus {
    IN_SYNC,
    MISMATCH,
    NO_LOCAL_CONFIG,
    NO_REMOTE_CONFIG
}

/**
 * Origin source for a file version.
 */
sealed class FileVersionSource {
    data object LOCAL : FileVersionSource()
    data class REMOTE(
        val serviceId: String,
        val serviceName: String,
        val providerType: StorageProviderType,
        val mappingId: String? = null,
        val mappingRemotePath: String? = null
    ) : FileVersionSource()

    val displayName: String
        get() = when (this) {
            is LOCAL -> "This Device (Local)"
            is REMOTE -> {
                val cleanMapping = mappingRemotePath?.trim()?.trim('/')
                if (!cleanMapping.isNullOrEmpty()) {
                    "$serviceName ($cleanMapping)"
                } else {
                    serviceName
                }
            }
        }

    val sanitizedFileSuffix: String
        get() = when (this) {
            is LOCAL -> "Local"
            is REMOTE -> {
                val cleanMapping = mappingRemotePath?.trim()?.trim('/')?.replace('/', '_')
                if (!cleanMapping.isNullOrEmpty()) {
                    "$serviceName - $cleanMapping"
                } else {
                    serviceName
                }
            }
        }
}

/**
 * Representation of a specific version of a file (local, remote, or tombstone/deletion).
 */
data class FileVersionItem(
    val source: FileVersionSource,
    val fileName: String,
    val relativePath: String,
    val localFilePath: String,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val contentHash: String? = null,
    val remotePath: String? = null,
    val originApp: String? = null,
    val originDevice: String? = null,
    val isDeleted: Boolean = false,
    val tombstoneEpochMs: Long = 0L
)

/**
 * Group of conflicting versions for a specific relative file path.
 */
data class FileConflictGroup(
    val id: String = UUID.randomUUID().toString(),
    val relativePath: String,
    val localVersion: FileVersionItem?,
    val remoteVersions: List<FileVersionItem>,
    val description: String? = null,
    val localFilePath: String? = null,
    val remoteFilePath: String? = null,
    val classification: ReconciliationClassification = ReconciliationClassification.TRUE_CONFLICT,
    val scope: String? = null
) {
    val allVersions: List<FileVersionItem>
        get() = listOfNotNull(localVersion) + remoteVersions

    val fileName: String
        get() = allVersions.firstOrNull()?.fileName ?: java.io.File(relativePath).name
}

/**
 * Action chosen by the user to resolve a file conflict.
 */
sealed class ConflictResolutionAction {
    data class ChoosePrimary(val chosenVersion: FileVersionItem) : ConflictResolutionAction()
    data class KeepAlongside(val versionsToKeep: List<FileVersionItem>) : ConflictResolutionAction()
    data class ResolveSelection(
        val primaryVersion: FileVersionItem,
        val alongsideVersions: List<FileVersionItem>
    ) : ConflictResolutionAction()
    data object KeepBoth : ConflictResolutionAction()
    data object Skip : ConflictResolutionAction()
}

/**
 * Resolution instruction for a conflict group.
 */
data class FileConflictResolution(
    val conflictGroupId: String,
    val relativePath: String,
    val action: ConflictResolutionAction,
    val targetLocalPath: String? = null
)

/**
 * Result report after executing conflict resolutions.
 */
data class ConflictResolutionReport(
    val filesUpdated: Int,
    val filesSavedAlongside: Int,
    val filesSkipped: Int,
    val errors: List<String> = emptyList()
) {
    val isSuccess: Boolean get() = errors.isEmpty()
}
