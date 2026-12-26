package dev.ilamparithi.aournalpp.ui.onboarding
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog

import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.runtime.DocumentTreePathResolver
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionPolicy
import dev.ilamparithi.aournalpp.backup.model.FileConflictGroup
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.runtime.NotesHomeConfigManager
import dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserDialog
import dev.ilamparithi.aournalpp.ui.cloud.FolderBrowserMode
import dev.ilamparithi.aournalpp.ui.cloud.ServiceConfigDialog
import dev.ilamparithi.aournalpp.ui.cloud.CloudProviderIcon
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun OnboardingChooseFolderPage(
    env: LinuxEnvironment,
    isStorageGranted: Boolean = true,
    onRequestStoragePermission: () -> Unit = {},
    onContinue: () -> Unit,
    onRestoreLocal: (File) -> Unit,
    onStartOnboardingCloudRestore: (ServiceConfig, String, File) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val vault = remember { CredentialsVault.getInstance(context) }
    val backupEngine = remember { BackupEngine(context, env, vault) }
    val scope = rememberCoroutineScope()

    val appDataNotesPath = remember(env) { env.appDataNotesDir.absolutePath }
    var selectedPath by rememberSaveable { mutableStateOf<String?>(null) }
    val isUsingAppData = remember(selectedPath, appDataNotesPath) {
        selectedPath?.let { env.isAppDataFolder(File(it)) } ?: false
    }
    var showStoragePermissionDialog by remember { mutableStateOf(false) }
    var showAppDataAckDialog by remember { mutableStateOf(false) }
    var prevStorageGranted by remember { mutableStateOf(isStorageGranted) }
    var showGrantedCheckOnContinue by remember { mutableStateOf(false) }
    var pendingRestoreAfterStorageGrant by rememberSaveable { mutableStateOf(false) }

    val isCompatible = remember(selectedPath, isStorageGranted, isUsingAppData) {
        val path = selectedPath ?: return@remember false
        if (!isUsingAppData && !isStorageGranted) {
            false
        } else {
            NotesHomeConfigManager.isAournalCompatible(File(path))
        }
    }

    fun requireStoragePermissionOrRun(
        resumeRestoreAfterGrant: Boolean = false,
        action: () -> Unit
    ) {
        if (selectedPath == null) return
        if (isUsingAppData || isStorageGranted) {
            pendingRestoreAfterStorageGrant = false
            action()
        } else {
            pendingRestoreAfterStorageGrant = resumeRestoreAfterGrant
            showStoragePermissionDialog = true
        }
    }

    // Cloud Restore Dialog & State variables
    var showProviderPickerDialog by remember { mutableStateOf(false) }
    var chosenProviderType by remember { mutableStateOf(StorageProviderType.NEXTCLOUD) }
    var showServiceConfigDialog by remember { mutableStateOf(false) }
    var showServiceSelectionDialog by remember { mutableStateOf(false) }
    var showNoCompleteSyncDialog by remember { mutableStateOf(false) }
    var showFolderBrowserDialog by remember { mutableStateOf(false) }
    var isCheckingCloud by remember { mutableStateOf(false) }
    var isResolvingCloudConflict by remember { mutableStateOf(false) }

    var selectedCloudService by remember { mutableStateOf<ServiceConfig?>(null) }
    var currentRemotePath by remember { mutableStateOf(BackupEngine.COMPLETE_BACKUP_REMOTE_ROOT) }
    val configuredServices by vault.servicesFlow.collectAsStateWithLifecycle()

    var cloudErrorMessage by remember { mutableStateOf<String?>(null) }
    var showCloudErrorDialog by remember { mutableStateOf(false) }

    fun checkCloudCompleteSync(service: ServiceConfig, remotePath: String) {
        selectedCloudService = service
        currentRemotePath = remotePath
        isCheckingCloud = true
        scope.launch {
            val result = backupEngine.checkRemoteCompleteSync(service, remotePath)
            isCheckingCloud = false
            if (result.isSuccess) {
                if (result.getOrNull() == true) {
                    val currentPath = selectedPath ?: return@launch
                    val localFolder = File(currentPath)
                    onStartOnboardingCloudRestore(service, remotePath, localFolder)
                } else {
                    // No complete sync found in this remote folder
                    showNoCompleteSyncDialog = true
                }
            } else {
                cloudErrorMessage = result.exceptionOrNull()?.message ?: context.getString(R.string.error_cloud_connection_failed, "Unknown connection error")
                showCloudErrorDialog = true
            }
        }
    }

    fun handleRestoreFromCloudClick() {
        requireStoragePermissionOrRun(resumeRestoreAfterGrant = true) {
            val services = vault.getAllServices()
            if (services.isEmpty()) {
                showProviderPickerDialog = true
            } else if (services.size == 1) {
                val srv = services.first()
                selectedCloudService = srv
                val defaultPath = BackupEngine.getCompleteBackupRemoteRoot(srv)
                checkCloudCompleteSync(srv, defaultPath)
            } else {
                showServiceSelectionDialog = true
            }
        }
    }

    LaunchedEffect(isStorageGranted, selectedPath, isUsingAppData) {
        val justGranted = !prevStorageGranted && isStorageGranted
        prevStorageGranted = isStorageGranted
        when {
            selectedPath == null || (!isUsingAppData && !isStorageGranted) -> {
                showGrantedCheckOnContinue = false
            }
            justGranted && !isUsingAppData -> {
                showGrantedCheckOnContinue = true
                if (pendingRestoreAfterStorageGrant) {
                    pendingRestoreAfterStorageGrant = false
                    handleRestoreFromCloudClick()
                }
            }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val resolved = DocumentTreePathResolver.resolveTreeUri(context, uri)
            if (resolved == null) {
                isResolvingCloudConflict = false
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show(context.getString(dev.ilamparithi.aournalpp.R.string.error_unsupported_notes_folder), dev.ilamparithi.aournalpp.ui.common.ToastDuration.LONG)
            } else {
                env.setNotesDirectoryPathOnly(resolved)
                selectedPath = resolved
                dev.ilamparithi.aournalpp.ui.common.AppToastController.show(context.getString(dev.ilamparithi.aournalpp.R.string.msg_notes_folder_set, resolved))

                if (isResolvingCloudConflict && selectedCloudService != null) {
                    isResolvingCloudConflict = false
                    checkCloudCompleteSync(selectedCloudService!!, currentRemotePath)
                }
            }
        } else {
            isResolvingCloudConflict = false
        }
    }

    val defaultNotesPath = remember {
        File(Environment.getExternalStorageDirectory(), "Documents/Notes").absolutePath
    }
    val defaultXournalPath = remember {
        File(Environment.getExternalStorageDirectory(), "Documents/Xournal").absolutePath
    }
    val defaultDownloadPath = remember {
        File(Environment.getExternalStorageDirectory(), "Download").absolutePath
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.onboarding_folder_screen_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.a11yHeading()
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.onboarding_folder_screen_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Compatible Workspace Detected Card
        if (isCompatible) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { role = Role.Button }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.SettingsBackupRestore,
                        contentDescription = stringResource(R.string.cd_folder_compatible_badge),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.title_onboarding_folder_compatible),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.a11yHeading()
                        )
                        Text(
                            text = stringResource(R.string.desc_onboarding_folder_compatible),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        val isCustomSelected = selectedPath != null &&
            !isUsingAppData &&
            selectedPath != defaultNotesPath &&
            selectedPath != defaultXournalPath &&
            selectedPath != defaultDownloadPath

        // Grouped M3 Expressive inset list for shared device folders
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                FolderInsetRow(
                    icon = Icons.Default.Folder,
                    title = "Documents/Notes",
                    selected = selectedPath == defaultNotesPath,
                    onClick = {
                        env.setNotesDirectoryPathOnly(defaultNotesPath)
                        selectedPath = defaultNotesPath
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                FolderInsetRow(
                    icon = Icons.Default.Folder,
                    title = stringResource(R.string.onboarding_folder_preset_xournal),
                    selected = selectedPath == defaultXournalPath,
                    onClick = {
                        env.setNotesDirectoryPathOnly(defaultXournalPath)
                        selectedPath = defaultXournalPath
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                FolderInsetRow(
                    icon = Icons.Default.Download,
                    title = stringResource(R.string.onboarding_folder_preset_download),
                    selected = selectedPath == defaultDownloadPath,
                    onClick = {
                        env.setNotesDirectoryPathOnly(defaultDownloadPath)
                        selectedPath = defaultDownloadPath
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                FolderInsetRow(
                    icon = Icons.Default.FolderOpen,
                    title = if (isCustomSelected) {
                        selectedPath.orEmpty()
                    } else {
                        stringResource(R.string.onboarding_folder_custom_title)
                    },
                    subtitle = stringResource(R.string.onboarding_folder_custom_subtitle),
                    selected = isCustomSelected,
                    useChevronWhenUnselected = true,
                    onClick = { folderPickerLauncher.launch(null) }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Divider separating shared folders from private app data
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Text(
                text = stringResource(R.string.onboarding_folder_or_skip_permission).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Distinct tonal card for private App Data Folder
        val privateCardShape = RoundedCornerShape(18.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(privateCardShape)
                .clickable(role = Role.RadioButton) {
                    if (!isUsingAppData) {
                        showAppDataAckDialog = true
                    }
                },
            shape = privateCardShape,
            color = if (isUsingAppData) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.tertiaryContainer
            },
            border = BorderStroke(
                width = if (isUsingAppData) 1.5.dp else 1.dp,
                color = if (isUsingAppData) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                }
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isUsingAppData) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = if (isUsingAppData) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.onboarding_folder_app_data_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isUsingAppData) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.onboarding_folder_app_data_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isUsingAppData) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                        }
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                RadioButton(
                    selected = isUsingAppData,
                    onClick = {
                        if (!isUsingAppData) {
                            showAppDataAckDialog = true
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (selectedPath == null) {
                stringResource(R.string.onboarding_folder_select_hint)
            } else {
                stringResource(
                    R.string.onboarding_folder_selected_prefix,
                    if (isUsingAppData) {
                        stringResource(R.string.onboarding_folder_app_data_badge)
                    } else {
                        selectedPath.orEmpty()
                    }
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Restore from Cloud Action Button
        OutlinedButton(
            onClick = { handleRestoreFromCloudClick() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            enabled = selectedPath != null && !isCheckingCloud
        ) {
            if (isCheckingCloud) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = stringResource(R.string.action_restore_from_cloud),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Primary Action: Restore & Get Started (if compatible) OR Continue (if normal)
        Button(
            onClick = {
                requireStoragePermissionOrRun {
                    val path = selectedPath ?: return@requireStoragePermissionOrRun
                    if (isCompatible) {
                        onRestoreLocal(File(path))
                    } else {
                        onContinue()
                    }
                }
            },
            enabled = selectedPath != null,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            AppAnimatedVisibility(
                visible = showGrantedCheckOnContinue && selectedPath != null && (isUsingAppData || isStorageGranted),
                enter = fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.4f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + expandHorizontally(expandFrom = Alignment.Start),
                exit = fadeOut(tween(150)) + shrinkHorizontally()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
            Text(
                text = if (isCompatible) androidx.compose.ui.res.stringResource(R.string.action_restore_and_finish)
                       else androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_continue),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isCompatible) Icons.Default.SettingsBackupRestore
                              else Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }

        if (isCompatible) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { requireStoragePermissionOrRun(action = onContinue) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.action_continue_without_restoring),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }

    // Dialog -1: Mandatory acknowledgment when selecting App Data Folder
    if (showAppDataAckDialog) {
        AppAlertDialog(
            onDismissRequest = { showAppDataAckDialog = false },
            properties = AppDialogDefaults.properties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            ),
            icon = {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.onboarding_folder_app_data_ack_title),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.a11yHeading()
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.onboarding_folder_app_data_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.onboarding_folder_app_data_ack_callout),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            showAppDataAckDialog = false
                            env.setNotesDirectoryPathOnly(appDataNotesPath)
                            selectedPath = appDataNotesPath
                            showGrantedCheckOnContinue = true
                        }
                    }
                ) {
                    Text(stringResource(R.string.onboarding_folder_app_data_ack_confirm))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showAppDataAckDialog = false } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Dialog 0: Storage Permission Required for Shared Storage Folder
    if (showStoragePermissionDialog) {
        AppAlertDialog(
            onDismissRequest = {
                showStoragePermissionDialog = false
                pendingRestoreAfterStorageGrant = false
            },
            properties = AppDialogDefaults.Properties,
            icon = {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.onboarding_folder_storage_perm_title),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.a11yHeading()
                )
            },
            text = {
                Text(androidx.compose.ui.res.stringResource(R.string.onboarding_folder_storage_perm_desc))
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            showStoragePermissionDialog = false
                            onRequestStoragePermission()
                        }
                    }
                ) {
                    Text(androidx.compose.ui.res.stringResource(R.string.action_grant_permission))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(
                    onClick = { dismissDialog {
                        showStoragePermissionDialog = false
                        pendingRestoreAfterStorageGrant = false
                        showAppDataAckDialog = true
                    } }
                ) {
                    Text(androidx.compose.ui.res.stringResource(R.string.action_switch_to_app_data))
                }
            }
        )
    }

    // Dialog 1: Service Selection Dialog (when multiple services exist)
    if (showServiceSelectionDialog) {
        AppAlertDialog(
            onDismissRequest = { showServiceSelectionDialog = false },
            properties = AppDialogDefaults.Properties,
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.action_restore_from_cloud),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.a11yHeading()
                )
            },
            text = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    configuredServices.forEach { service ->
                        OutlinedCard(
                            onClick = {
                                dismissDialog {
                                    showServiceSelectionDialog = false
                                    selectedCloudService = service
                                    val path = BackupEngine.getCompleteBackupRemoteRoot(service)
                                    checkCloudCompleteSync(service, path)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CloudProviderIcon(
                                    providerType = service.providerType,
                                    contentDescription = service.name,
                                    size = 24.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = service.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = service.providerType.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        dismissDialog {
                            showServiceSelectionDialog = false
                            showProviderPickerDialog = true
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(androidx.compose.ui.res.stringResource(R.string.action_connect_cloud))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showServiceSelectionDialog = false } }) {
                    Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_cancel))
                }
            }
        )
    }

    // Dialog 1b: Onboarding-exclusive Cloud Service Picker (Nextcloud / Google Drive + expandable protocols)
    if (showProviderPickerDialog) {
        OnboardingCloudProviderPickerDialog(
            onSelectProvider = { provider ->
                chosenProviderType = provider
                showProviderPickerDialog = false
                showServiceConfigDialog = true
            },
            onDismiss = { showProviderPickerDialog = false }
        )
    }

    // Dialog 2: Service Config Dialog (add new service — non-dismissible by tapping outside)
    if (showServiceConfigDialog) {
        ServiceConfigDialog(
            initialService = null,
            initialProviderType = chosenProviderType,
            dismissOnClickOutside = false,
            existingServices = configuredServices,
            onDismissRequest = { showServiceConfigDialog = false },
            onSaveService = { service ->
                vault.saveService(service)
                dev.ilamparithi.aournalpp.backup.worker.BackupScheduler.updateSchedules(context)
                showServiceConfigDialog = false
                selectedCloudService = service
                val defaultPath = BackupEngine.getCompleteBackupRemoteRoot(service)
                checkCloudCompleteSync(service, defaultPath)
            }
        )
    }

    // Dialog 3: No Complete Sync Found Dialog
    if (showNoCompleteSyncDialog && selectedCloudService != null) {
        AppAlertDialog(
            onDismissRequest = { showNoCompleteSyncDialog = false },
            properties = AppDialogDefaults.Properties,
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.title_dialog_no_complete_sync),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.a11yHeading()
                )
            },
            text = {
                Text(
                    androidx.compose.ui.res.stringResource(
                        R.string.dialog_no_complete_sync_desc,
                        currentRemotePath,
                        selectedCloudService!!.name
                    )
                )
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            showNoCompleteSyncDialog = false
                            showFolderBrowserDialog = true
                        }
                    }
                ) {
                    Text(androidx.compose.ui.res.stringResource(R.string.action_choose_remote_folder))
                }
            },
            dismissButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            dismissDialog {
                                showNoCompleteSyncDialog = false
                                // Continue anyway: exits cloud restore loop, returns to local folder selection
                                // Saved cloud services remain in vault!
                            }
                        }
                    ) {
                        Text(androidx.compose.ui.res.stringResource(R.string.action_continue_anyway))
                    }
                    TextButton(
                        onClick = {
                            dismissDialog {
                                showNoCompleteSyncDialog = false
                                val currentList = vault.getAllServices()
                                if (currentList.size > 1) {
                                    showServiceSelectionDialog = true
                                } else {
                                    showServiceConfigDialog = true
                                }
                            }
                        }
                    ) {
                        Text(androidx.compose.ui.res.stringResource(R.string.action_select_diff_service))
                    }
                }
            }
        )
    }

    // Dialog 3b: Cloud Check Failure Dialog
    if (showCloudErrorDialog && selectedCloudService != null) {
        AppAlertDialog(
            onDismissRequest = { showCloudErrorDialog = false },
            properties = AppDialogDefaults.Properties,
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.title_onboarding_restoring_failed),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.a11yHeading()
                )
            },
            text = {
                Text(
                    cloudErrorMessage ?: androidx.compose.ui.res.stringResource(
                        R.string.error_cloud_connection_failed,
                        selectedCloudService!!.name
                    )
                )
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            showCloudErrorDialog = false
                            checkCloudCompleteSync(selectedCloudService!!, currentRemotePath)
                        }
                    }
                ) {
                    Text(androidx.compose.ui.res.stringResource(R.string.action_retry_restoration))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showCloudErrorDialog = false } }) {
                    Text(androidx.compose.ui.res.stringResource(R.string.action_back_to_folder_select))
                }
            }
        )
    }

    // Dialog 4: Remote Folder Browser Dialog
    if (showFolderBrowserDialog && selectedCloudService != null) {
        FolderBrowserDialog(
            mode = FolderBrowserMode.REMOTE,
            title = androidx.compose.ui.res.stringResource(R.string.action_choose_remote_folder),
            serviceConfig = selectedCloudService,
            onFolderSelected = { pickedRemotePath ->
                showFolderBrowserDialog = false
                currentRemotePath = pickedRemotePath
                val updated = selectedCloudService!!.copy(remoteBasePath = pickedRemotePath)
                vault.saveService(updated)
                selectedCloudService = updated
                checkCloudCompleteSync(updated, pickedRemotePath)
            },
            onDismissRequest = { showFolderBrowserDialog = false }
        )
    }
}

@Composable
private fun FolderInsetRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    useChevronWhenUnselected: Boolean = false,
    onClick: () -> Unit
) {
    val rowBg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        if (useChevronWhenUnselected && !selected) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        } else {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
        }
    }
}

