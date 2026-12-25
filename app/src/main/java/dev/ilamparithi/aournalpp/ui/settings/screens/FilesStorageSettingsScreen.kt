package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.Context
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonGroup
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.worker.BackupPreferences
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.ui.hub.dialog.EmptyNotesCleanupDialog
import dev.ilamparithi.aournalpp.runtime.DocumentTreePathResolver
import dev.ilamparithi.aournalpp.runtime.FolderMigrationMode
import dev.ilamparithi.aournalpp.runtime.FolderMigrationScope
import dev.ilamparithi.aournalpp.runtime.FolderMigrationStats
import dev.ilamparithi.aournalpp.runtime.FolderMigrator
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.onboarding.hasStorageAccessForPath
import dev.ilamparithi.aournalpp.ui.onboarding.launchStoragePermissionSettings
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.ui.settings.components.FileNameTemplateTarget
import dev.ilamparithi.aournalpp.ui.settings.components.FolderMigrationDialog
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsSwitchListItem
import dev.ilamparithi.aournalpp.utils.FileNameTemplateEngine
import dev.ilamparithi.aournalpp.utils.NoteOpenAction
import dev.ilamparithi.aournalpp.utils.NoteOpenManager
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Redesigned Section 1: Files & Storage settings screen.
 * Implements M3 Expressive Inset Group containers, clear Documents folder hierarchy,
 * segmented note actions, and an intuitive file name template builder.
 */
@Composable
fun FilesStorageSettingsScreen(
    showTopBar: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val prefs = remember { AppPreferences.getGeneralPrefs(context) }
    val env = remember { LinuxEnvironment(context) }

    data class PendingFolderChange(
        val label: String,
        val path: String,
        val stats: FolderMigrationStats
    )

    val appDataNotesPath = remember(env) { env.appDataNotesDir.absolutePath }
    var currentNotesDir by remember { mutableStateOf(env.getNotesDirectory().absolutePath) }
    var showCustomPathDialog by remember { mutableStateOf(false) }
    var customPathInput by remember { mutableStateOf(currentNotesDir) }
    var pendingFolderChange by remember { mutableStateOf<PendingFolderChange?>(null) }
    var showStoragePermRequiredDialog by remember { mutableStateOf(false) }
    var isMigratingNotes by remember { mutableStateOf(false) }
    var migrationProcessed by remember { mutableIntStateOf(0) }
    var migrationTotal by remember { mutableIntStateOf(0) }
    var migrationCurrentFile by remember { mutableStateOf("") }

    fun requestNotesFolderChange(label: String, targetPath: String) {
        if (targetPath == currentNotesDir) return
        val targetFile = File(targetPath)
        if (!hasStorageAccessForPath(context, targetFile, env)) {
            showStoragePermRequiredDialog = true
            return
        }
        scope.launch {
            val stats = withContext(Dispatchers.IO) {
                FolderMigrator.inspect(
                    sourceDir = File(currentNotesDir),
                    scope = FolderMigrationScope.RecursiveWorkspace(excludedTopLevelDirs = setOf(".config")),
                    targetDir = targetFile
                )
            }
            pendingFolderChange = PendingFolderChange(label = label, path = targetPath, stats = stats)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val resolved = DocumentTreePathResolver.resolveTreeUri(context, uri)
            if (resolved == null) {
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.error_unsupported_notes_folder))
                }
            } else if (resolved != currentNotesDir) {
                val label = if (resolved.contains("Documents/")) "Documents / " + resolved.substringAfter("Documents/") else resolved.substringAfterLast('/')
                requestNotesFolderChange(label, resolved)
            }
        }
    }

    if (showCustomPathDialog) {
        AppAlertDialog(
            onDismissRequest = { showCustomPathDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            title = {
                Text(
                    text = stringResource(R.string.dialog_custom_folder_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.dialog_custom_folder_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = customPathInput,
                        onValueChange = { customPathInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.pref_directory_path)) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            if (customPathInput.isNotBlank()) {
                                val trimmed = customPathInput.trim()
                                if (trimmed != currentNotesDir) {
                                    val label = if (trimmed.contains("Documents/")) "Documents / " + trimmed.substringAfter("Documents/") else trimmed.substringAfterLast('/')
                                    requestNotesFolderChange(label, trimmed)
                                }
                                showCustomPathDialog = false
                            }
                        })
                    )
                }
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        if (customPathInput.isNotBlank()) {
                            val trimmed = customPathInput.trim()
                            dismissDialog {
                                if (trimmed != currentNotesDir) {
                                    val label = if (trimmed.contains("Documents/")) "Documents / " + trimmed.substringAfter("Documents/") else trimmed.substringAfterLast('/')
                                    requestNotesFolderChange(label, trimmed)
                                }
                                showCustomPathDialog = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showCustomPathDialog = false } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showStoragePermRequiredDialog) {
        AppAlertDialog(
            onDismissRequest = { showStoragePermRequiredDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.folder_migration_perm_required_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.folder_migration_perm_required_desc))
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            showStoragePermRequiredDialog = false
                            launchStoragePermissionSettings(context)
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_open_settings))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showStoragePermRequiredDialog = false } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingFolderChange?.let { pending ->
        FolderMigrationDialog(
            title = stringResource(R.string.folder_migration_notes_title),
            targetPath = pending.path,
            stats = pending.stats,
            isMigrating = isMigratingNotes,
            progressProcessed = migrationProcessed,
            progressTotal = migrationTotal,
            progressCurrentFile = migrationCurrentFile,
            onDismiss = { pendingFolderChange = null },
            onSelectMode = { mode ->
                scope.launch {
                    isMigratingNotes = true
                    migrationProcessed = 0
                    migrationTotal = pending.stats.fileCount
                    migrationCurrentFile = ""
                    val oldDir = File(currentNotesDir)
                    val newDir = File(pending.path)
                    val result = withContext(Dispatchers.IO) {
                        val migrationRes = FolderMigrator.migrate(
                            sourceDir = oldDir,
                            targetDir = newDir,
                            scope = FolderMigrationScope.RecursiveWorkspace(excludedTopLevelDirs = setOf(".config")),
                            mode = mode,
                            overwrite = false,
                            onProgress = { done, total, name ->
                                migrationProcessed = done
                                migrationTotal = total
                                migrationCurrentFile = name
                            }
                        )
                        env.setNotesDirectory(pending.path)
                        if (env.isAppDataFolder(newDir)) {
                            BackupPreferences(context).resetAppDataBackupReminderCount()
                        }
                        DocumentRepository.invalidateAllCaches()
                        migrationRes
                    }
                    AppPreferences.notifyChanged(context, LinuxEnvironment.PREF_KEY_NOTES_DIR)
                    currentNotesDir = pending.path
                    val label = pending.label
                    isMigratingNotes = false
                    pendingFolderChange = null

                    val message = when {
                        mode == FolderMigrationMode.MOVE && (result.processedCount > 0 || result.skippedCount > 0 || result.failedCount > 0) -> {
                            if (result.skippedCount == 0 && result.failedCount == 0) {
                                context.getString(R.string.folder_migration_summary_moved, result.processedCount, label)
                            } else {
                                context.getString(
                                    R.string.folder_migration_summary_partial_moved,
                                    result.processedCount,
                                    result.skippedCount,
                                    result.failedCount
                                )
                            }
                        }
                        mode == FolderMigrationMode.COPY && (result.processedCount > 0 || result.skippedCount > 0 || result.failedCount > 0) -> {
                            if (result.skippedCount == 0 && result.failedCount == 0) {
                                context.getString(R.string.folder_migration_summary_copied, result.processedCount, label)
                            } else {
                                context.getString(
                                    R.string.folder_migration_summary_partial_copied,
                                    result.processedCount,
                                    result.skippedCount,
                                    result.failedCount
                                )
                            }
                        }
                        else -> context.getString(R.string.msg_notes_folder_set, label)
                    }
                    snackbarHostState.showSnackbar(message)
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.pref_cat_files_storage),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.a11yHeading()
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack, modifier = Modifier.minTouchTarget()) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // =================================================================
            // 1. Storage Location & Recommended Presets Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_storage_location_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Active Folder Display Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsIconBadge(
                            imageVector = Icons.Default.Folder,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_notes_storage_folder),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = currentNotesDir,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // Documents Folder Presets using Connected Button Group
                    Text(
                        text = stringResource(R.string.pref_folder_presets_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val documentBase = Environment.getExternalStorageDirectory()
                    val notesPreset = File(documentBase, "Documents/Notes").absolutePath
                    val xoppPreset = File(documentBase, "Documents/Xournal++").absolutePath
                    val notebooksPreset = File(documentBase, "Documents/Notebooks").absolutePath

                    val presetButtons = listOf(
                        ConnectedButtonItem(appDataNotesPath, stringResource(R.string.pref_preset_app_data)),
                        ConnectedButtonItem(notesPreset, stringResource(R.string.pref_preset_notes)),
                        ConnectedButtonItem(xoppPreset, stringResource(R.string.pref_preset_xournal)),
                        ConnectedButtonItem(notebooksPreset, stringResource(R.string.pref_preset_notebooks))
                    )

                    ConnectedButtonGroup(
                        items = presetButtons,
                        selectedItem = currentNotesDir,
                        onItemSelected = { path ->
                            if (path != currentNotesDir) {
                                val label = when (path) {
                                    appDataNotesPath -> context.getString(R.string.onboarding_folder_app_data_badge)
                                    notesPreset -> "Documents / Notes"
                                    xoppPreset -> "Documents / Xournal++"
                                    notebooksPreset -> "Documents / Notebooks"
                                    else -> path.substringAfterLast('/')
                                }
                                requestNotesFolderChange(label, path)
                            }
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_browse_system),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee()
                            )
                        }

                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                customPathInput = currentNotesDir
                                showCustomPathDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_custom_path),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    }
                }
            }

            // =================================================================
            // 2. Default Open Action Group (XOPP vs PDF)
            // =================================================================
            // =================================================================
            // 2. Default Open Action Group (XOPP vs PDF)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_default_note_action_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            var xoppActionPref by remember {
                mutableStateOf(NoteOpenManager.getDefaultAction(context, isPdf = false).value)
            }
            var pdfActionPref by remember {
                mutableStateOf(NoteOpenManager.getDefaultAction(context, isPdf = true).value)
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Notebook Files
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.pref_notebook_files_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val notebookButtons = listOf(
                            ConnectedButtonItem(NoteOpenAction.ASK.value, stringResource(R.string.pref_action_ask)),
                            ConnectedButtonItem(NoteOpenAction.EDIT.value, stringResource(R.string.pref_action_edit_canvas)),
                            ConnectedButtonItem(NoteOpenAction.VIEW.value, stringResource(R.string.pref_action_view_pdf))
                        )
                        ConnectedButtonGroup(
                            items = notebookButtons,
                            selectedItem = xoppActionPref,
                            onItemSelected = { selected ->
                                xoppActionPref = selected
                                val action = NoteOpenAction.entries.firstOrNull { it.value == selected } ?: NoteOpenAction.ASK
                                NoteOpenManager.setDefaultAction(context, isPdf = false, action)
                            }
                        )

                        Text(
                            text = when (xoppActionPref) {
                                NoteOpenAction.EDIT.value -> stringResource(R.string.pref_notebook_action_edit_desc)
                                NoteOpenAction.VIEW.value -> stringResource(R.string.pref_notebook_action_view_desc)
                                else -> stringResource(R.string.pref_notebook_action_ask_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    // 2. PDF Documents
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.pref_pdf_documents_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val pdfButtons = listOf(
                            ConnectedButtonItem(NoteOpenAction.ASK.value, stringResource(R.string.pref_action_ask)),
                            ConnectedButtonItem(NoteOpenAction.EDIT.value, stringResource(R.string.pref_action_annotate)),
                            ConnectedButtonItem(NoteOpenAction.VIEW.value, stringResource(R.string.pref_action_view_system))
                        )
                        ConnectedButtonGroup(
                            items = pdfButtons,
                            selectedItem = pdfActionPref,
                            onItemSelected = { selected ->
                                pdfActionPref = selected
                                val action = NoteOpenAction.entries.firstOrNull { it.value == selected } ?: NoteOpenAction.ASK
                                NoteOpenManager.setDefaultAction(context, isPdf = true, action)
                            }
                        )

                        Text(
                            text = when (pdfActionPref) {
                                NoteOpenAction.EDIT.value -> stringResource(R.string.pref_pdf_action_annotate_desc)
                                NoteOpenAction.VIEW.value -> stringResource(R.string.pref_pdf_action_view_desc)
                                else -> stringResource(R.string.pref_pdf_action_ask_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // =================================================================
            // 3. File Name Templates Group (Clean, No-Russian-Doll UI)
            // =================================================================
            Text(
                text = stringResource(R.string.pref_filename_templates_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            FileNameTemplateSection(
                prefs = prefs,
                context = context,
                snackbarHostState = snackbarHostState
            )

            // =================================================================
            // 4. File Management & Recovery Group
            // =================================================================
            Text(
                text = stringResource(R.string.pref_file_management_recovery_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    var showHiddenFilesPref by remember {
                        mutableStateOf(prefs.getBoolean("pref_show_hidden_files", false))
                    }
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_show_hidden_files_title),
                        supporting = stringResource(R.string.pref_show_hidden_files_desc),
                        checked = showHiddenFilesPref,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        onCheckedChange = {
                            showHiddenFilesPref = it
                            prefs.edit().putBoolean("pref_show_hidden_files", it).apply()
                            AppPreferences.notifyChanged(context, "pref_show_hidden_files")
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    var intelligentRecoveryPref by remember {
                        mutableStateOf(prefs.getBoolean("pref_intelligent_emergency_recovery", true))
                    }
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_intelligent_recovery_title),
                        supporting = stringResource(R.string.pref_intelligent_recovery_desc),
                        checked = intelligentRecoveryPref,
                        shape = RoundedCornerShape(0.dp),
                        onCheckedChange = {
                            intelligentRecoveryPref = it
                            prefs.edit().putBoolean("pref_intelligent_emergency_recovery", it).apply()
                            AppPreferences.notifyChanged(context, "pref_intelligent_emergency_recovery")
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    var confirmMoveToTrashPref by remember {
                        mutableStateOf(prefs.getBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, true))
                    }
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_confirm_move_to_trash_title),
                        supporting = stringResource(R.string.pref_confirm_move_to_trash_desc),
                        checked = confirmMoveToTrashPref,
                        shape = RoundedCornerShape(0.dp),
                        onCheckedChange = {
                            confirmMoveToTrashPref = it
                            prefs.edit().putBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, it).apply()
                            AppPreferences.notifyChanged(context, AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    var autoDeleteEmptyPref by remember {
                        mutableStateOf(prefs.getBoolean(AppPreferences.PREF_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE, false))
                    }
                    SettingsSwitchListItem(
                        headline = stringResource(R.string.pref_auto_delete_empty_notes_title),
                        supporting = stringResource(R.string.pref_auto_delete_empty_notes_desc),
                        checked = autoDeleteEmptyPref,
                        shape = RoundedCornerShape(0.dp),
                        onCheckedChange = {
                            autoDeleteEmptyPref = it
                            prefs.edit().putBoolean(AppPreferences.PREF_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE, it).apply()
                            AppPreferences.notifyChanged(context, AppPreferences.PREF_AUTO_DELETE_EMPTY_NOTES_ON_CLOSE)
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    val repository = remember(context) { DocumentRepository.getInstance(context) }
                    var isScanningEmpty by remember { mutableStateOf(false) }
                    var foundEmptyNotes by remember { mutableStateOf<List<NoteDocument>?>(null) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
                            .clickable(enabled = !isScanningEmpty) {
                                isScanningEmpty = true
                                scope.launch {
                                    try {
                                        val emptyList = repository.findEmptyNotesRecursively()
                                        if (emptyList.isEmpty()) {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.msg_no_empty_notes_found)
                                            )
                                        } else {
                                            foundEmptyNotes = emptyList
                                        }
                                    } finally {
                                        isScanningEmpty = false
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.pref_cleanup_empty_notes_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isScanningEmpty) {
                                    stringResource(R.string.dialog_cleanup_empty_notes_scanning)
                                } else {
                                    stringResource(R.string.pref_cleanup_empty_notes_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    foundEmptyNotes?.let { notesToClean ->
                        EmptyNotesCleanupDialog(
                            emptyNotes = notesToClean,
                            onDismiss = { foundEmptyNotes = null },
                            onConfirmCleanup = { selected ->
                                foundEmptyNotes = null
                                scope.launch {
                                    val res = repository.moveToTrash(selected)
                                    val receipt = res.getOrNull()
                                    if (receipt != null) {
                                        val msg = context.resources.getQuantityString(
                                            R.plurals.msg_moved_empty_notes_to_trash,
                                            receipt.movedCount,
                                            receipt.movedCount
                                        )
                                        val snackbarResult = snackbarHostState.showSnackbar(
                                            message = msg,
                                            actionLabel = context.getString(R.string.action_undo)
                                        )
                                        if (snackbarResult == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                            repository.restoreTrashItems(receipt.trashFileNames)
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun getTemplateTargetLabel(target: FileNameTemplateTarget): String {
    return when (target) {
        FileNameTemplateTarget.NEW_FILE -> stringResource(R.string.template_target_new_note)
        FileNameTemplateTarget.SAVE_AS -> stringResource(R.string.template_target_save_as)
        FileNameTemplateTarget.EXPORT_PDF -> stringResource(R.string.template_target_export_pdf)
        FileNameTemplateTarget.SHARE_PDF -> stringResource(R.string.template_target_share_pdf)
        FileNameTemplateTarget.SHARE_XOPP -> stringResource(R.string.template_target_share_xopp)
    }
}

/**
 * File Name Template interactive builder section featuring full-width connected target selector,
 * dynamic live preview card with sample context, high-contrast editable template field,
 * cursor-aware token insertion palette, and an explicit reset button.
 */
@Composable
private fun FileNameTemplateSection(
    prefs: android.content.SharedPreferences,
    context: Context,
    snackbarHostState: SnackbarHostState
) {
    var selectedTarget by remember { mutableStateOf(FileNameTemplateTarget.NEW_FILE) }

    val initialTemplate = remember(selectedTarget) {
        prefs.getString(selectedTarget.key, selectedTarget.defaultTemplate) ?: selectedTarget.defaultTemplate
    }

    var textFieldValue by remember(selectedTarget) {
        mutableStateOf(TextFieldValue(initialTemplate, selection = TextRange(initialTemplate.length)))
    }

    val dummySampleFile = remember {
        File(
            File(File(context.filesDir, "sample_root"), "Physics_101"),
            "Mechanics_Lecture.xopp"
        )
    }

    val invalidSyntaxMessage = stringResource(R.string.template_invalid_syntax)
    val livePreviewResult = remember(textFieldValue.text, selectedTarget, invalidSyntaxMessage) {
        try {
            FileNameTemplateEngine.evaluate(textFieldValue.text, context, dummySampleFile)
        } catch (_: Exception) {
            invalidSyntaxMessage
        }
    }

    val extensionSuffix = when (selectedTarget) {
        FileNameTemplateTarget.EXPORT_PDF, FileNameTemplateTarget.SHARE_PDF -> ".pdf"
        else -> ".xopp"
    }

    val resetPatternDesc = stringResource(R.string.action_reset_pattern_desc)
    val msgPatternResetDefault = stringResource(R.string.msg_pattern_reset_default)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.pref_filename_templates_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val targetButtons = listOf(
                ConnectedButtonItem(FileNameTemplateTarget.NEW_FILE, getTemplateTargetLabel(FileNameTemplateTarget.NEW_FILE)),
                ConnectedButtonItem(FileNameTemplateTarget.SAVE_AS, getTemplateTargetLabel(FileNameTemplateTarget.SAVE_AS)),
                ConnectedButtonItem(FileNameTemplateTarget.EXPORT_PDF, getTemplateTargetLabel(FileNameTemplateTarget.EXPORT_PDF)),
                ConnectedButtonItem(FileNameTemplateTarget.SHARE_PDF, getTemplateTargetLabel(FileNameTemplateTarget.SHARE_PDF)),
                ConnectedButtonItem(FileNameTemplateTarget.SHARE_XOPP, getTemplateTargetLabel(FileNameTemplateTarget.SHARE_XOPP))
            )
            ConnectedButtonGroup(
                items = targetButtons,
                selectedItem = selectedTarget,
                modifier = Modifier.fillMaxWidth(),
                isScrollable = false,
                showCheckmark = false,
                onItemSelected = { target ->
                    selectedTarget = target
                    val t = prefs.getString(target.key, target.defaultTemplate) ?: target.defaultTemplate
                    textFieldValue = TextFieldValue(t, selection = TextRange(t.length))
                }
            )

            // Live Preview Banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.template_live_preview_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = getTemplateTargetLabel(selectedTarget),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = "$livePreviewResult$extensionSuffix",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.template_live_preview_sample_context),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Template Editor TextField with explicit Reset Button
            OutlinedTextField(
                value = textFieldValue,
                onValueChange = {
                    textFieldValue = it
                    prefs.edit().putString(selectedTarget.key, it.text).apply()
                },
                label = { Text(stringResource(R.string.template_pattern_field_label, getTemplateTargetLabel(selectedTarget))) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val def = selectedTarget.defaultTemplate
                            textFieldValue = TextFieldValue(def, selection = TextRange(def.length))
                            prefs.edit().putString(selectedTarget.key, def).apply()
                            dev.ilamparithi.aournalpp.ui.common.AppToastController.show(msgPatternResetDefault)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = resetPatternDesc,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )

            // Categorized Placeholder Tokens Palette
            Text(
                text = stringResource(R.string.template_insert_tokens_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val tokenGroups = listOf(
                stringResource(R.string.template_token_group_datetime) to listOf("{date}", "{time}", "{datetime}", "{year}", "{month}", "{day}"),
                stringResource(R.string.template_token_group_context) to listOf("{name}", "{folder}", "{ext}"),
                stringResource(R.string.template_token_group_metadata) to listOf("{created}", "{modified}", "{random}")
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tokenGroups.forEach { (groupTitle, tokens) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = groupTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            tokens.forEach { token ->
                                SuggestionChip(
                                    onClick = {
                                        val currentText = textFieldValue.text
                                        val selStart = textFieldValue.selection.start.coerceIn(0, currentText.length)
                                        val selEnd = textFieldValue.selection.end.coerceIn(0, currentText.length)
                                        val newText = currentText.substring(0, selStart) + token + currentText.substring(selEnd)
                                        val newCursor = selStart + token.length
                                        textFieldValue = TextFieldValue(newText, selection = TextRange(newCursor))
                                        prefs.edit().putString(selectedTarget.key, newText).apply()
                                    },
                                    label = {
                                        Text(
                                            text = token,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
