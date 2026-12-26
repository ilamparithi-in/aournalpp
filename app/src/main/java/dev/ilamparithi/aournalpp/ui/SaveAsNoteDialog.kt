package dev.ilamparithi.aournalpp.ui

import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Clear
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ilamparithi.aournalpp.model.FolderItem
import kotlinx.coroutines.launch
import java.io.File

/**
 * Unified, reusable Material 3 dialog for saving notes (Emergency Recovery, Autosaves, Duplicate/Save As).
 * Includes:
 * 1. Note name input field with clear button.
 * 2. Real-time folder selection dropdown with custom folder colors and icons/emojis.
 * 3. On-the-spot "+ New Folder" creation with integrated color and icon/emoji pickers.
 */
@Composable
fun SaveAsNoteDialog(
    title: String = "Save as Note",
    subtitle: String? = "Choose a name and destination folder for this note.",
    icon: ImageVector = Icons.Default.Description,
    initialName: String = "",
    initialFolder: File? = null,
    availableFolders: List<FolderItem>,
    rootFolder: File,
    onDismiss: () -> Unit,
    onSave: (name: String, targetFolder: File) -> Unit,
    confirmButtonLabel: String = "Save",
    onSkip: (() -> Unit)? = null,
    onCreateFolder: (suspend (name: String, colorHex: String?, iconEmoji: String?, iconType: String?) -> Result<File>)? = null
) {
    val cleanInitialName = remember(initialName) {
        if (initialName.endsWith(".xopp", ignoreCase = true)) {
            initialName.substring(0, initialName.length - 5)
        } else {
            initialName
        }
    }

    var noteNameInput by remember { mutableStateOf(cleanInitialName) }
    var selectedFolder by remember { mutableStateOf(initialFolder ?: rootFolder) }
    var isFolderDropdownExpanded by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current

    val currentFolders = remember(availableFolders) {
        mutableStateListOf<FolderItem>().apply { addAll(availableFolders) }
    }

    val coroutineScope = rememberCoroutineScope()

    val isRootSelected = remember(selectedFolder, rootFolder) {
        selectedFolder.absolutePath == rootFolder.absolutePath
    }

    val selectedFolderItem = remember(selectedFolder, currentFolders) {
        currentFolders.firstOrNull { it.file.absolutePath == selectedFolder.absolutePath }
    }

    val targetFolderDisplayName = when {
        isRootSelected -> "Notes Home (Root)"
        selectedFolderItem != null -> selectedFolderItem.name
        else -> selectedFolder.name
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = AppDialogDefaults.Properties,
        modifier = Modifier.promptWidth(),
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!subtitle.isNullOrBlank()) {
                    InteractiveMarqueeText(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 1. Note Name Input
                OutlinedTextField(
                    value = noteNameInput,
                    onValueChange = { noteNameInput = it },
                    label = { Text("Note Name") },
                    placeholder = { Text("e.g. Physics Lecture Notes") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = true,
                        imeAction = ImeAction.Done
                    ),
                    trailingIcon = {
                        if (noteNameInput.isNotEmpty()) {
                            IconButton(onClick = { noteNameInput = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cd_clear_text))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                // 2. Destination Folder Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Destination Folder",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    anchorWidthPx = coordinates.size.width
                                }
                                .clickable { isFolderDropdownExpanded = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Folder Leading Icon / Emoji
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when {
                                        isRootSelected -> {
                                            Icon(
                                                imageVector = Icons.Default.Home,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        selectedFolderItem?.iconEmoji?.isNotBlank() == true -> {
                                            Text(selectedFolderItem.iconEmoji, fontSize = 16.sp, textAlign = TextAlign.Center)
                                        }
                                        selectedFolderItem?.iconType == "emergency" || selectedFolderItem?.isEmergencyFolder == true || selectedFolderItem?.role == "emergency" -> {
                                            Icon(
                                                imageVector = Icons.Default.Emergency,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        selectedFolderItem?.iconType == "import" || selectedFolderItem?.iconType == "imported" || selectedFolderItem?.role == "import" -> {
                                            val tintColor = parseHexColor(selectedFolderItem.colorHex) ?: MaterialTheme.colorScheme.primary
                                            Icon(
                                                imageVector = Icons.Default.FileDownload,
                                                contentDescription = null,
                                                tint = tintColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        selectedFolderItem?.iconType == "audio" || selectedFolderItem?.role == "audio" -> {
                                            val tintColor = parseHexColor(selectedFolderItem.colorHex) ?: MaterialTheme.colorScheme.primary
                                            Icon(
                                                imageVector = Icons.Default.AudioFile,
                                                contentDescription = null,
                                                tint = tintColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        else -> {
                                            val tintColor = parseHexColor(selectedFolderItem?.colorHex) ?: MaterialTheme.colorScheme.primary
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = tintColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }


                                Spacer(modifier = Modifier.width(10.dp))

                                InteractiveMarqueeText(
                                    text = targetFolderDisplayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )

                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = stringResource(R.string.cd_select_folder),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        AppDropdownMenu(
                            expanded = isFolderDropdownExpanded,
                            onDismissRequest = { isFolderDropdownExpanded = false },
                            modifier = if (anchorWidthPx > 0) {
                                Modifier.width(with(density) { anchorWidthPx.toDp() })
                            } else {
                                Modifier.fillMaxWidth()
                            }
                        ) {
                            // Option: Create New Folder on the spot
                            if (onCreateFolder != null) {
                                AppDropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "+ New Folder",
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.CreateNewFolder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        isFolderDropdownExpanded = false
                                        showCreateFolderDialog = true
                                    }
                                )
                                AppMenuDefaults.InsetDivider()
                            }

                            // Option: Notes Home (Root)
                            val isRootSelected = selectedFolder.canonicalPath == rootFolder.canonicalPath
                            AppDropdownMenuItem(
                                text = { Text("Notes Home (Root)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Home,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                selected = isRootSelected,
                                onClick = {
                                    selectedFolder = rootFolder
                                    isFolderDropdownExpanded = false
                                }
                            )

                            // List of all other folders
                            currentFolders.forEach { folder ->
                                val isFolderSelected = selectedFolder.canonicalPath == folder.file.canonicalPath
                                AppDropdownMenuItem(
                                    text = {
                                        Text(
                                            text = folder.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    selected = isFolderSelected,
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier.size(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            when {
                                                !folder.iconEmoji.isNullOrBlank() -> {
                                                    Text(folder.iconEmoji, fontSize = 16.sp, textAlign = TextAlign.Center)
                                                }
                                                folder.iconType == "emergency" || folder.isEmergencyFolder || folder.role == "emergency" -> {
                                                    Icon(
                                                        imageVector = Icons.Default.Emergency,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                folder.iconType == "import" || folder.iconType == "imported" || folder.role == "import" -> {
                                                    val folderColor = parseHexColor(folder.colorHex) ?: MaterialTheme.colorScheme.primary
                                                    Icon(
                                                        imageVector = Icons.Default.FileDownload,
                                                        contentDescription = null,
                                                        tint = folderColor,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                folder.iconType == "audio" || folder.role == "audio" -> {
                                                    val folderColor = parseHexColor(folder.colorHex) ?: MaterialTheme.colorScheme.primary
                                                    Icon(
                                                        imageVector = Icons.Default.AudioFile,
                                                        contentDescription = null,
                                                        tint = folderColor,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                else -> {
                                                    val folderColor = parseHexColor(folder.colorHex) ?: MaterialTheme.colorScheme.onSurfaceVariant
                                                    Icon(
                                                        imageVector = Icons.Default.Folder,
                                                        contentDescription = null,
                                                        tint = folderColor,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        selectedFolder = folder.file
                                        isFolderDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                onClick = {
                    if (noteNameInput.isNotBlank()) {
                        val trimmed = noteNameInput.trim()
                        val target = selectedFolder
                        dismissDialog { onSave(trimmed, target) }
                    }
                },
                enabled = noteNameInput.isNotBlank()
            ) {
                Text(confirmButtonLabel)
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { dismissDialog { onDismiss() } }) {
                    Text("Cancel")
                }
                if (onSkip != null) {
                    TextButton(onClick = { dismissDialog { onSkip() } }) {
                        Text("Skip")
                    }
                }
            }
        }
    )

    // Inline "Create New Folder" Dialog
    // Modular CreateFolderDialog
    if (showCreateFolderDialog && onCreateFolder != null) {
        var isCreating by remember { mutableStateOf(false) }

        CreateFolderDialog(
            title = "Create New Folder",
            confirmButtonLabel = "Create & Select",
            isCreating = isCreating,
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name, colorHex, iconEmoji, iconType ->
                isCreating = true
                coroutineScope.launch {
                    val result = onCreateFolder(name, colorHex, iconEmoji, iconType)
                    if (result.isSuccess) {
                        val createdDir = result.getOrThrow()
                        val newFolderItem = FolderItem(
                            file = createdDir,
                            name = createdDir.name,
                            colorHex = colorHex,
                            iconEmoji = iconEmoji,
                            iconType = iconType,
                            isEmergencyFolder = false
                        )
                        currentFolders.add(newFolderItem)
                        selectedFolder = createdDir
                        showCreateFolderDialog = false
                    }
                    isCreating = false
                }
            }
        )
    }
}

private fun parseHexColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return try {
        Color(AndroidColor.parseColor(hex))
    } catch (e: Exception) {
        null
    }
}

