package dev.ilamparithi.aournalpp.model

import androidx.compose.runtime.Immutable
import java.io.File

@Immutable
data class FolderItem(
    val file: File,
    val name: String,
    val colorHex: String? = null,
    val inheritedColorHex: String? = null,
    val iconEmoji: String? = null,
    val iconType: String? = null,
    val isEmergencyFolder: Boolean = false,
    val isPinned: Boolean = false,
    val role: String? = null,
    val isExcludedFromRecents: Boolean = false,
    val itemCount: Int = 0,
    val audioFileCount: Int = 0,
    val lastModifiedMs: Long = 0L,
    val isHidden: Boolean = false
) {
    /**
     * Effective display color for this folder: its own configured color, falling back
     * to the nearest colored ancestor folder inside the notes root.
     */
    val effectiveColorHex: String?
        get() = colorHex?.takeIf { it.isNotBlank() } ?: inheritedColorHex?.takeIf { it.isNotBlank() }
}
