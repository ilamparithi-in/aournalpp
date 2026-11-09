package dev.ilamparithi.aournalpp.backup.model

enum class TransferDirection(val displayName: String) {
    UPLOAD("Upload"),
    DOWNLOAD("Download"),
    DELETE_REMOTE("Remote Delete"),
    DELETE_LOCAL("Local Delete"),
    TRASH_REMOTE("Move to Remote Trash"),
    TRASH_LOCAL("Move to Local Trash");

    val isDeletion: Boolean
        get() = this == DELETE_REMOTE || this == DELETE_LOCAL || this == TRASH_REMOTE || this == TRASH_LOCAL
}

enum class TransferStatus(val displayName: String) {
    QUEUED("Queued"),
    IN_PROGRESS("In Progress"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    SKIPPED("Skipped"),
    CANCELLED("Cancelled"),
    PENDING_APPROVAL("Pending Approval")
}

/**
 * Representation of a file or deletion operation currently in the transfer pipeline.
 */
data class TransferItem(
    val id: String,
    val serviceId: String,
    val serviceName: String,
    val localFilePath: String,
    val remotePath: String,
    val fileName: String,
    val direction: TransferDirection,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val progress: Float = 0f,
    val speedBytesPerSec: Long = 0L,
    val status: TransferStatus = TransferStatus.QUEUED,
    val errorMessage: String? = null,
    val queuedAtEpochMs: Long = System.currentTimeMillis(),
    val startedAtEpochMs: Long = 0L,
    val completedAtEpochMs: Long = 0L,
    val scope: String? = null,
    val relativePath: String? = null
)
