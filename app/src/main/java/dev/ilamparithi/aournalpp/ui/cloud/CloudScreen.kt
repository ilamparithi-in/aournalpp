package dev.ilamparithi.aournalpp.ui.cloud

import android.content.Context
import android.widget.TimePicker
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.AournalppApplication
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.engine.ConflictPersistenceManager
import dev.ilamparithi.aournalpp.ui.onboarding.findActivity
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedContent
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import dev.ilamparithi.aournalpp.ui.animation.appAnimateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.ui.res.pluralStringResource
import dev.ilamparithi.aournalpp.ui.common.AppIconButton
import dev.ilamparithi.aournalpp.ui.common.ResponsiveActionRow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.ilamparithi.aournalpp.backup.model.FolderValidationResult
import dev.ilamparithi.aournalpp.backup.model.MappingSet
import dev.ilamparithi.aournalpp.backup.model.MappingTemplateItem
import dev.ilamparithi.aournalpp.backup.security.CustomMappingRepository
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.promptWidth
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.ElevatedCard
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.compositeOver
import dev.ilamparithi.aournalpp.utils.NetworkUtils
import java.io.File
import java.util.UUID
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ilamparithi.aournalpp.backup.engine.BackupEngine
import dev.ilamparithi.aournalpp.backup.model.ConflictResolutionPolicy
import dev.ilamparithi.aournalpp.backup.model.CustomFolderMapping
import dev.ilamparithi.aournalpp.backup.model.DeviceIdentity
import dev.ilamparithi.aournalpp.backup.model.FileConflictGroup
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import androidx.compose.material.icons.filled.TabletAndroid
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import dev.ilamparithi.aournalpp.backup.provider.StorageProviderFactory
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.backup.worker.BackupPreferences
import dev.ilamparithi.aournalpp.backup.worker.BackupScheduler
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.InteractiveMarqueeText
import dev.ilamparithi.aournalpp.ui.SpeedDialActionItem
import dev.ilamparithi.aournalpp.utils.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CloudSubpage {
    OVERVIEW,
    TRANSFER_QUEUE,
    MAPPING_SETS,
    CONFLICT_RESOLUTION,
    SETTINGS
}

@Suppress("FunctionName")
@Composable
fun CloudScreen(
    initialSubpage: CloudSubpage = CloudSubpage.OVERVIEW,
    initialFolderToMapPath: String? = null,
    onSubpageHandled: () -> Unit = {},
    targetMassDeletionServiceId: String? = null,
    onMassDeletionHandled: () -> Unit = {},
    onNavigateToSettings: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val vault = remember { CredentialsVault.getInstance(context) }
    val backupPrefs = remember { BackupPreferences(context) }
    val engine = remember { BackupEngine(context, vault = vault) }
    val mappingRepo = remember { CustomMappingRepository(context) }

    var currentSubpage by remember { mutableStateOf(initialSubpage) }
    LaunchedEffect(initialSubpage) {
        if (initialSubpage != CloudSubpage.OVERVIEW) {
            currentSubpage = initialSubpage
            onSubpageHandled()
        }
    }
    var selectedDetailServiceId by remember { mutableStateOf<String?>(null) }
    var showDeviceRenameDialog by remember { mutableStateOf(false) }

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                dev.ilamparithi.aournalpp.ui.onboarding.checkNotificationPermissionGranted(context)
            } else {
                true
            }
        )
    }

    val notificationLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            dev.ilamparithi.aournalpp.notifications.NotificationCoordinator.currentInstance()?.reconcileNow()
        }
    }

    var isBatteryOptimizationsIgnored by remember {
        mutableStateOf(dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    hasNotificationPermission = dev.ilamparithi.aournalpp.ui.onboarding.checkNotificationPermissionGranted(context)
                }
                isBatteryOptimizationsIgnored = dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val services by vault.servicesFlow.collectAsStateWithLifecycle()
    val pendingDeletedServiceIds by vault.pendingDeletionsFlow.collectAsStateWithLifecycle()
    var exclusionFilter by remember { mutableStateOf(vault.getExclusionFilter()) }

    var isWifiOnly by remember { mutableStateOf(backupPrefs.isWifiOnlyEnabled) }
    var concurrencyWorkers by remember { mutableIntStateOf(backupPrefs.concurrencyWorkers) }
    val activeConcurrency by FileTransferQueueManager.concurrencyWorkers.collectAsStateWithLifecycle()
    LaunchedEffect(activeConcurrency) {
        if (concurrencyWorkers != activeConcurrency) {
            concurrencyWorkers = activeConcurrency
        }
    }
    var selectedConflictPolicy by remember { mutableStateOf(backupPrefs.defaultConflictPolicy) }

    var showMassDeletionDialog by remember { mutableStateOf(false) }
    var massDeletionCandidateItems by remember { mutableStateOf<List<dev.ilamparithi.aournalpp.backup.engine.ReconciliationPlanItem>>(emptyList()) }
    var massDeletionServiceName by remember { mutableStateOf("") }
    var activeMassDeletionHold by remember { mutableStateOf<dev.ilamparithi.aournalpp.notifications.MassDeletionHold?>(null) }

    val syncAlertStore = remember { dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context) }
    val syncAlertState by syncAlertStore.state.collectAsStateWithLifecycle()

    LaunchedEffect(targetMassDeletionServiceId, syncAlertState.massDeletionHolds) {
        val serviceId = targetMassDeletionServiceId ?: return@LaunchedEffect
        val hold = syncAlertState.massDeletionHolds[serviceId]
        if (hold != null) {
            currentSubpage = CloudSubpage.OVERVIEW
            activeMassDeletionHold = hold
            massDeletionServiceName = hold.serviceName
            massDeletionCandidateItems = hold.candidates.map { cand ->
                val classification = runCatching {
                    dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification.valueOf(cand.classificationName)
                }.getOrDefault(dev.ilamparithi.aournalpp.backup.model.ReconciliationClassification.REMOTE_DELETION)
                dev.ilamparithi.aournalpp.backup.engine.ReconciliationPlanItem(
                    relativePath = cand.relativePath,
                    scope = cand.scope,
                    classification = classification,
                    localState = null,
                    baseState = null,
                    remoteState = null,
                    resolvedRemotePath = cand.resolvedRemotePath
                )
            }
            showMassDeletionDialog = true
        }
        onMassDeletionHandled()
    }

    var showServiceDialog by remember { mutableStateOf(false) }
    var editingService by remember { mutableStateOf<ServiceConfig?>(null) }

    var showMappingDialog by remember { mutableStateOf(initialFolderToMapPath != null) }
    var mappingTargetServiceId by remember { mutableStateOf<String?>(null) }
    var editingMapping by remember { mutableStateOf<CustomFolderMapping?>(null) }
    var initialMappingLocalPath by remember { mutableStateOf(initialFolderToMapPath ?: "") }

    var showExclusionDialog by remember { mutableStateOf(false) }
    var showTimePickerDialog by remember { mutableStateOf(false) }

    var showRestoreConfirmDialog by remember { mutableStateOf(false) }
    var restoreTargetService by remember { mutableStateOf<ServiceConfig?>(null) }

    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var servicePendingDeletion by remember { mutableStateOf<ServiceConfig?>(null) }

    val isSyncRunningByManager by FileTransferQueueManager.isSyncRunning.collectAsStateWithLifecycle()
    val syncStatusMessage by FileTransferQueueManager.syncStatusMessage.collectAsStateWithLifecycle()
    var isLocalSyncRunning by remember { mutableStateOf(false) }
    val isGlobalSyncRunning = isSyncRunningByManager || isLocalSyncRunning

    // Multi-service Conflict States
    val conflictManager = remember { ConflictPersistenceManager.getInstance(context) }
    val persistedConflicts by conflictManager.unresolvedConflicts.collectAsStateWithLifecycle()
    var detectedConflicts by remember { mutableStateOf<List<FileConflictGroup>>(emptyList()) }

    val activeConflicts = detectedConflicts.ifEmpty { persistedConflicts }

    val queueItems by FileTransferQueueManager.items.collectAsStateWithLifecycle()
    val activeTransfers = queueItems.filter { it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED }

    var queueSelectedFilter by remember { mutableStateOf(QueueFilter.ALL) }
    var queueSelectedServiceId by remember { mutableStateOf<String?>(null) }
    val queueRetryingItemIds = remember { mutableStateMapOf<String, Boolean>() }
    var isQueueRetryingAll by remember { mutableStateOf(false) }

    val cloudServices = remember(queueItems) {
        queueItems.map { it.serviceId to it.serviceName }.distinct()
    }
    val serviceProviderMap = remember(cloudServices, services) {
        services.associate { it.id to it.providerType }
    }

    LaunchedEffect(cloudServices) {
        if (queueSelectedServiceId != null && cloudServices.none { it.first == queueSelectedServiceId }) {
            queueSelectedServiceId = null
        }
    }

    val queueCloudFilteredItems = remember(queueItems, queueSelectedServiceId) {
        if (queueSelectedServiceId == null) queueItems else queueItems.filter { it.serviceId == queueSelectedServiceId }
    }

    val queueActiveCount = queueCloudFilteredItems.count { it.status == TransferStatus.IN_PROGRESS }
    val queueQueuedCount = queueCloudFilteredItems.count { it.status == TransferStatus.QUEUED }
    val queuePausedCount = queueCloudFilteredItems.count { it.status == TransferStatus.PAUSED }
    val queueCompletedCount = queueCloudFilteredItems.count { it.status == TransferStatus.COMPLETED }
    val queueFailedCount = queueCloudFilteredItems.count { it.status == TransferStatus.FAILED }
    val totalActiveSpeed = queueCloudFilteredItems.filter { it.status == TransferStatus.IN_PROGRESS }.sumOf { it.speedBytesPerSec }

    val queueFilteredItems = remember(queueCloudFilteredItems, queueSelectedFilter) {
        val list = when (queueSelectedFilter) {
            QueueFilter.ALL -> queueCloudFilteredItems
            QueueFilter.ACTIVE -> queueCloudFilteredItems.filter { it.status == TransferStatus.IN_PROGRESS }
            QueueFilter.QUEUED -> queueCloudFilteredItems.filter { it.status == TransferStatus.QUEUED }
            QueueFilter.PAUSED -> queueCloudFilteredItems.filter { it.status == TransferStatus.PAUSED }
            QueueFilter.COMPLETED -> queueCloudFilteredItems.filter { it.status == TransferStatus.COMPLETED }
            QueueFilter.FAILED -> queueCloudFilteredItems.filter { it.status == TransferStatus.FAILED }
        }
        list.distinctBy { it.id }
    }

    val reduceAnimations = dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences.current.reduceAnimations

    // FAB Speed Dial States
    var isFabExpanded by remember { mutableStateOf(false) }
    val fabRotation by dev.ilamparithi.aournalpp.ui.animation.rememberFabRotation(isFabExpanded, reduceAnimations)

    fun refreshState() {
        exclusionFilter = vault.getExclusionFilter()
        isWifiOnly = backupPrefs.isWifiOnlyEnabled
        selectedConflictPolicy = backupPrefs.defaultConflictPolicy
    }

    LaunchedEffect(currentSubpage) {
        if (currentSubpage == CloudSubpage.OVERVIEW) {
            refreshState()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isSyncRunningByManager) {
        if (!isSyncRunningByManager) {
            refreshState()
        }
    }

    val sharedAxisOffsetPx = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.rememberSharedAxisOffsetPx()
    dev.ilamparithi.aournalpp.ui.animation.PredictiveBackContainer(
        enabled = currentSubpage != CloudSubpage.OVERVIEW || selectedDetailServiceId != null,
        onBack = {
            if (currentSubpage != CloudSubpage.OVERVIEW) {
                currentSubpage = CloudSubpage.OVERVIEW
            } else if (selectedDetailServiceId != null) {
                selectedDetailServiceId = null
            }
        }
    ) {
    AppAnimatedContent(
        targetState = currentSubpage,
        transitionSpec = {
            dev.ilamparithi.aournalpp.ui.animation.M3Transitions.forwardBackward<CloudSubpage>(
                isForward = targetState.ordinal > initialState.ordinal,
                slideOffsetPx = sharedAxisOffsetPx,
                reduceAnimations = reduceAnimations
            )(this)
        },
        label = "CloudSubpageTransition"
    ) { subpage ->
        when (subpage) {
            CloudSubpage.SETTINGS -> {
                CloudSettingsSubpage(
                    onNavigateBack = { currentSubpage = CloudSubpage.OVERVIEW }
                )
            }
            CloudSubpage.MAPPING_SETS -> {
                MappingSetsSubpage(
                    services = services,
                    mappingRepo = mappingRepo,
                    onNavigateBack = { currentSubpage = CloudSubpage.OVERVIEW },
                    onApplySetToService = { targetService, set, replace ->
                        val updatedMappings = mappingRepo.applyMappingSetToService(targetService.id, set, replace = replace)
                        val updatedSrv = targetService.copy(customMappings = updatedMappings)
                        vault.saveService(updatedSrv)
                        val env = LinuxEnvironment(context)
                        mappingRepo.syncToNotesHome(env.getNotesDirectory())
                        refreshState()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                context.resources.getQuantityString(
                                    R.plurals.msg_mapping_set_applied,
                                    set.items.size,
                                    set.name,
                                    targetService.name,
                                    set.items.size
                                )
                            )
                        }
                    },
                    onShowSnackbar = { msg ->
                        coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
            CloudSubpage.TRANSFER_QUEUE -> {
                TransferQueueSubpage(
                    engine = engine,
                    onNavigateBack = { currentSubpage = CloudSubpage.OVERVIEW }
                )
            }
            CloudSubpage.CONFLICT_RESOLUTION -> {
                val activeConflicts = detectedConflicts.ifEmpty { persistedConflicts }
                ConflictResolutionScreen(
                    conflictGroups = activeConflicts,
                    engine = engine,
                    onNavigateBack = { currentSubpage = CloudSubpage.OVERVIEW },
                    onApplyResolutions = { resolutions ->
                        // 1. Enqueue all transfers in transfer manager immediately
                        engine.prepareAndEnqueueConflictTransfers(resolutions)
                        // 2. Redirect to cloud sync page where active transfers are displayed
                        currentSubpage = CloudSubpage.OVERVIEW
                        detectedConflicts = emptyList()

                        // 3. Launch background execution in application scope so navigating back does not cancel transfers
                        AournalppApplication.applicationScope.launch(Dispatchers.IO) {
                            try {
                                val report = engine.resolveConflicts(resolutions)
                                refreshState()
                                if (report.errors.isNotEmpty()) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            "Resolved with error(s): ${report.errors.first()}"
                                        )
                                    }
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            "Resolved conflicts: ${report.filesUpdated} primary updated, ${report.filesSavedAlongside} saved alongside"
                                        )
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("CloudScreen", "Error resolving conflicts in background", e)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Conflict resolution error: ${e.message}")
                                }
                            }
                        }
                    }
                )
            }
            CloudSubpage.OVERVIEW -> {
                AppAnimatedContent(
                    targetState = selectedDetailServiceId,
                    transitionSpec = {
                        when {
                            targetState != null && initialState == null ->
                                dev.ilamparithi.aournalpp.ui.animation.M3Transitions.forwardBackward<String?>(
                                    isForward = true,
                                    slideOffsetPx = sharedAxisOffsetPx,
                                    reduceAnimations = reduceAnimations
                                )(this)
                            targetState == null && initialState != null ->
                                dev.ilamparithi.aournalpp.ui.animation.M3Transitions.forwardBackward<String?>(
                                    isForward = false,
                                    slideOffsetPx = sharedAxisOffsetPx,
                                    reduceAnimations = reduceAnimations
                                )(this)
                            else ->
                                dev.ilamparithi.aournalpp.ui.animation.M3Transitions.topLevel<String?>(
                                    reduceAnimations = reduceAnimations
                                )(this)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "ServiceDetailTransition"
                ) { detailId ->
                    if (detailId != null) {
                        val detailService = services.firstOrNull { it.id == detailId }
                        if (detailService != null) {
                            ServiceDetailSubpage(
                                service = detailService,
                                engine = engine,
                                mappingRepo = mappingRepo,
                                onNavigateBack = { selectedDetailServiceId = null },
                                onEditService = {
                                    editingService = detailService
                                    showServiceDialog = true
                                },
                                onDeleteService = {
                                    servicePendingDeletion = detailService
                                    showDeleteConfirmDialog = true
                                },
                                onToggleEnabled = { enabled ->
                                    val updated = detailService.copy(isEnabled = enabled)
                                    vault.saveService(updated)
                                    refreshState()
                                },
                                onToggleCompleteBackup = { enabled ->
                                    val updated = detailService.copy(isCompleteBackupEnabled = enabled)
                                    vault.saveService(updated)
                                    refreshState()
                                },
                                onRestore = {
                                    restoreTargetService = detailService
                                    showRestoreConfirmDialog = true
                                },
                                onAddMapping = {
                                    mappingTargetServiceId = detailService.id
                                    editingMapping = null
                                    initialMappingLocalPath = ""
                                    showMappingDialog = true
                                },
                                onEditMapping = { mapping ->
                                    mappingTargetServiceId = detailService.id
                                    editingMapping = mapping
                                    initialMappingLocalPath = mapping.localFolderPath
                                    showMappingDialog = true
                                },
                                onOpenMappingSets = {
                                    currentSubpage = CloudSubpage.MAPPING_SETS
                                },
                                onShowSnackbar = { msg ->
                                    coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                                onMappingsUpdated = { updatedMappings ->
                                    val updated = detailService.copy(customMappings = updatedMappings)
                                    vault.saveService(updated)
                                    mappingRepo.saveMappingsForService(detailService.id, updatedMappings)
                                    val env = LinuxEnvironment(context)
                                    mappingRepo.syncToNotesHome(env.getNotesDirectory())
                                    refreshState()
                                }
                            )
                        } else {
                            selectedDetailServiceId = null
                        }
                    } else {
                        Scaffold(
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.cloud_title),
                                fontWeight = FontWeight.Bold
                            )
                            val nonPendingServices = services.filter { it.id !in pendingDeletedServiceIds }
                            val lastSyncEpoch = nonPendingServices.maxOfOrNull { it.lastSyncedAtEpochMs } ?: 0L
                            val lastSyncText = if (lastSyncEpoch > 0) {
                                stringResource(R.string.cloud_last_synced, FormatUtils.formatDateTimeMedium(lastSyncEpoch))
                            } else {
                                stringResource(R.string.cloud_never_synced)
                            }

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Text(
                                    text = lastSyncText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                        .basicMarquee(),
                                    maxLines = 1
                                )
                            }
                        }
                    },
                    actions = {
                        val nonPendingServices = services.filter { it.id !in pendingDeletedServiceIds }
                        val enabledCount = nonPendingServices.count { it.isEnabled }

                        // 1. Sync All Active Cloud Services (or view active transfers while syncing)
                        AppIconButton(
                            onClick = {
                                if (isGlobalSyncRunning) {
                                    currentSubpage = CloudSubpage.TRANSFER_QUEUE
                                    return@AppIconButton
                                }
                                val netCheck = NetworkUtils.checkSyncNetworkPreconditions(context, wifiOnly = isWifiOnly)
                                if (!netCheck.canSync) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = netCheck.errorMessage ?: "Network not available",
                                            duration = androidx.compose.material3.SnackbarDuration.Short
                                        )
                                    }
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Synchronization queued in background...")
                                    }
                                    BackupScheduler.triggerImmediateSync(context, wifiOnly = isWifiOnly)
                                }
                            },
                            tooltip = stringResource(
                                if (isGlobalSyncRunning) R.string.cd_view_active_transfers
                                else R.string.cloud_sync_all_button
                            ),
                            enabled = isGlobalSyncRunning || enabledCount > 0
                        ) {
                            if (isGlobalSyncRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = stringResource(R.string.cloud_sync_all_button)
                                )
                            }
                        }

                        // 2. Resolve Conflicts (visible only if there are active conflicts)
                        if (activeConflicts.isNotEmpty()) {
                            AppIconButton(
                                onClick = {
                                    detectedConflicts = activeConflicts
                                    currentSubpage = CloudSubpage.CONFLICT_RESOLUTION
                                },
                                tooltip = stringResource(R.string.cloud_action_resolve_conflicts)
                            ) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ) {
                                            Text(activeConflicts.size.toString())
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ReportProblem,
                                        contentDescription = stringResource(R.string.cloud_action_resolve_conflicts),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {

            if (activeConflicts.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                detectedConflicts = activeConflicts
                                currentSubpage = CloudSubpage.CONFLICT_RESOLUTION
                            },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        ResponsiveActionRow(
                            modifier = Modifier.padding(16.dp),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ReportProblem,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            content = {
                                Text(
                                    text = pluralStringResource(R.plurals.cloud_conflicts_detected, activeConflicts.size, activeConflicts.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = stringResource(R.string.cloud_conflicts_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                )
                            },
                            action = {
                                Button(
                                    onClick = {
                                        detectedConflicts = activeConflicts
                                        currentSubpage = CloudSubpage.CONFLICT_RESOLUTION
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(stringResource(R.string.cloud_conflicts_button))
                                }
                            }
                        )
                    }
                }
            }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                item {
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                                .copy(alpha = 0.7f)
                                .compositeOver(MaterialTheme.colorScheme.surface)
                        )
                    ) {
                        ResponsiveActionRow(
                            modifier = Modifier.padding(16.dp),
                            stackThreshold = 540.dp,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            content = {
                                Text(
                                    text = stringResource(R.string.onboarding_notification_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.permission_notification_missing_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            action = {
                                Button(
                                    onClick = {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                            val runtimePrefs = dev.ilamparithi.aournalpp.runtime.AppPreferences(context)
                                            val shouldShowRationale = context.findActivity()
                                                ?.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS) == true
                                            when (
                                                dev.ilamparithi.aournalpp.ui.onboarding.decideNotificationPermissionAction(
                                                    hasPermission = hasNotificationPermission,
                                                    wasRequestedBefore = runtimePrefs.wasNotificationPermissionRequested(),
                                                    shouldShowRationale = shouldShowRationale
                                                )
                                            ) {
                                                dev.ilamparithi.aournalpp.ui.onboarding.PermissionRequestAction.ALLOW -> {
                                                    hasNotificationPermission = true
                                                }
                                                dev.ilamparithi.aournalpp.ui.onboarding.PermissionRequestAction.REQUEST_RUNTIME -> {
                                                    runtimePrefs.setNotificationPermissionRequested(true)
                                                    notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                                dev.ilamparithi.aournalpp.ui.onboarding.PermissionRequestAction.OPEN_APP_SETTINGS -> {
                                                    dev.ilamparithi.aournalpp.ui.onboarding.launchNotificationSettings(context)
                                                }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.action_grant_notification_permission),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        )
                    }
                }
            }

            val nonPendingServicesForBattery = services.filter { it.id !in pendingDeletedServiceIds }
            if (!isBatteryOptimizationsIgnored && nonPendingServicesForBattery.any { it.isEnabled }) {
                item {
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        ResponsiveActionRow(
                            modifier = Modifier.padding(16.dp),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ReportProblem,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            content = {
                                Text(
                                    text = "Unrestricted Battery Required",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "Android power saver blocks background sync while the screen is off or in background. Set battery to 'Unrestricted' for reliable backups.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                )
                            },
                            action = {
                                Button(
                                    onClick = {
                                        dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper.requestIgnoreBatteryOptimization(context)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        "Unrestrict",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            },
                            secondaryAction = {
                                TextButton(
                                    onClick = {
                                        dev.ilamparithi.aournalpp.backup.util.BatteryOptimizationHelper.openDontKillMyApp(context)
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = "OEM setup guide ↗",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        )
                    }
                }
            }

            item {
                ConfiguredServicesCarousel(
                    services = services,
                    pendingDeletedServiceIds = pendingDeletedServiceIds,
                    onSelectService = { service ->
                        showServiceDialog = false
                        editingService = null
                        selectedDetailServiceId = service.id
                    },
                    onEditService = { service ->
                        editingService = service
                        showServiceDialog = true
                    },
                    onToggleEnabled = { service, enabled ->
                        val updated = service.copy(isEnabled = enabled)
                        vault.saveService(updated)
                        refreshState()
                    },
                    onRestoreService = { service ->
                        vault.restorePendingDeletedService(service.id)
                        refreshState()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("${context.getString(R.string.action_restore_cloud)}: \"${service.name}\"")
                        }
                    },
                    onAddService = {
                        editingService = null
                        showServiceDialog = true
                    }
                )
            }

            // Expandable Mapping Sets Section
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { currentSubpage = CloudSubpage.MAPPING_SETS },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.title_mapping_sets),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val setsCount = mappingRepo.getAllMappingSets().size
                                if (setsCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "$setsCount",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.desc_mapping_sets),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.title_mapping_sets),
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Active Transfers Section Header & Actions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_tab_queue),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (queueActiveCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "$queueActiveCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (queueFailedCount > 0) {
                            FilledTonalButton(
                                onClick = {
                                    isQueueRetryingAll = true
                                    AournalppApplication.applicationScope.launch {
                                        try {
                                            val failed = queueFilteredItems.filter { it.status == TransferStatus.FAILED }
                                            for (item in failed) {
                                                engine.retryTransfer(item)
                                            }
                                        } finally {
                                            isQueueRetryingAll = false
                                        }
                                    }
                                },
                                enabled = !isQueueRetryingAll,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                if (isQueueRetryingAll) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_retry_all), style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (queueActiveCount > 0 || queueQueuedCount > 0) {
                            IconButton(
                                onClick = {
                                    if (queueSelectedServiceId != null) {
                                        val activeInView = queueCloudFilteredItems.filter { it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED }
                                        FileTransferQueueManager.pauseItems(activeInView.map { it.id }.toSet())
                                    } else {
                                        FileTransferQueueManager.pauseAll()
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Pause,
                                    contentDescription = stringResource(R.string.action_pause_all),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (queuePausedCount > 0) {
                            IconButton(
                                onClick = {
                                    AournalppApplication.applicationScope.launch {
                                        if (queueSelectedServiceId != null) {
                                            val pausedInView = queueCloudFilteredItems.filter { it.status == TransferStatus.PAUSED }
                                            engine.resumeItems(pausedInView)
                                        } else {
                                            engine.resumeAllPaused()
                                        }
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.action_resume_all),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (queueCompletedCount > 0) {
                            IconButton(
                                onClick = { FileTransferQueueManager.clearCompleted(queueSelectedServiceId) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = stringResource(R.string.action_clear_completed),
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (queueFailedCount > 0) {
                            TextButton(
                                onClick = {
                                    FileTransferQueueManager.clearFailed(queueSelectedServiceId)
                                    val store = dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context)
                                    if (queueSelectedServiceId != null) {
                                        store.clearServiceError(queueSelectedServiceId!!)
                                    } else {
                                        store.clearAllErrors()
                                    }
                                    dev.ilamparithi.aournalpp.notifications.NotificationCoordinator.currentInstance()?.reconcileNow()
                                }
                            ) {
                                Text(stringResource(R.string.action_clear_failed))
                            }
                        }

                        if (queueCloudFilteredItems.any { it.status != TransferStatus.IN_PROGRESS }) {
                            TextButton(
                                onClick = {
                                    FileTransferQueueManager.clearAll(queueSelectedServiceId)
                                    val store = dev.ilamparithi.aournalpp.notifications.SyncAlertStore.getInstance(context)
                                    if (queueSelectedServiceId != null) {
                                        store.clearServiceError(queueSelectedServiceId!!)
                                    } else {
                                        store.clearAllErrors()
                                        store.dismissCompletedSummary()
                                    }
                                    dev.ilamparithi.aournalpp.notifications.NotificationCoordinator.currentInstance()?.reconcileNow()
                                }
                            ) {
                                Text(stringResource(R.string.action_clear_all))
                            }
                        }
                    }
                }
            }

            // Live Stats Cards Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatCard(
                        title = stringResource(R.string.queue_active_transfers),
                        value = "$queueActiveCount",
                        icon = Icons.Default.Sync,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "Speed",
                        value = formatSpeedRate(totalActiveSpeed),
                        icon = Icons.Default.Speed,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = stringResource(R.string.queue_queued_transfers),
                        value = "$queueQueuedCount",
                        icon = Icons.Default.HourglassEmpty,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weight(1f)
                    )
                    if (queuePausedCount > 0) {
                        StatCard(
                            title = stringResource(R.string.queue_paused_transfers),
                            value = "$queuePausedCount",
                            icon = Icons.Default.PauseCircle,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    StatCard(
                        title = stringResource(R.string.queue_completed_transfers),
                        value = "$queueCompletedCount",
                        icon = Icons.Default.CheckCircle,
                        color = Color(0xFF2E7D32),
                        modifier = Modifier.weight(1f)
                    )
                    if (queueFailedCount > 0) {
                        StatCard(
                            title = stringResource(R.string.queue_failed_transfers),
                            value = "$queueFailedCount",
                            icon = Icons.Default.Error,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Cloud Service filter chips
            if (cloudServices.isNotEmpty() && queueItems.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = queueSelectedServiceId == null,
                                onClick = { queueSelectedServiceId = null },
                                leadingIcon = {
                                    Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("${stringResource(R.string.queue_filter_all_clouds)} (${queueItems.size})") }
                            )
                        }
                        items(cloudServices, key = { it.first }) { (svcId, svcName) ->
                            val count = queueItems.count { it.serviceId == svcId }
                            val providerType = serviceProviderMap[svcId]
                            FilterChip(
                                selected = queueSelectedServiceId == svcId,
                                onClick = { queueSelectedServiceId = svcId },
                                leadingIcon = {
                                    CloudProviderIcon(
                                        providerType = providerType ?: StorageProviderType.WEBDAV,
                                        size = 16.dp
                                    )
                                },
                                label = { Text("$svcName ($count)") }
                            )
                        }
                    }
                }
            }

            // Status filter chips
            if (queueItems.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = queueSelectedFilter == QueueFilter.ALL,
                                onClick = { queueSelectedFilter = QueueFilter.ALL },
                                label = { Text("All (${queueCloudFilteredItems.size})") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = queueSelectedFilter == QueueFilter.ACTIVE,
                                onClick = { queueSelectedFilter = QueueFilter.ACTIVE },
                                label = { Text("${stringResource(R.string.queue_active_transfers)} ($queueActiveCount)") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = queueSelectedFilter == QueueFilter.QUEUED,
                                onClick = { queueSelectedFilter = QueueFilter.QUEUED },
                                label = { Text("${stringResource(R.string.queue_queued_transfers)} ($queueQueuedCount)") }
                            )
                        }
                        if (queuePausedCount > 0) {
                            item {
                                FilterChip(
                                    selected = queueSelectedFilter == QueueFilter.PAUSED,
                                    onClick = { queueSelectedFilter = QueueFilter.PAUSED },
                                    label = { Text("${stringResource(R.string.queue_paused_transfers)} ($queuePausedCount)") }
                                )
                            }
                        }
                        item {
                            FilterChip(
                                selected = queueSelectedFilter == QueueFilter.COMPLETED,
                                onClick = { queueSelectedFilter = QueueFilter.COMPLETED },
                                label = { Text("${stringResource(R.string.queue_completed_transfers)} ($queueCompletedCount)") }
                            )
                        }
                        if (queueFailedCount > 0) {
                            item {
                                FilterChip(
                                    selected = queueSelectedFilter == QueueFilter.FAILED,
                                    onClick = { queueSelectedFilter = QueueFilter.FAILED },
                                    label = { Text("${stringResource(R.string.queue_failed_transfers)} ($queueFailedCount)") }
                                )
                            }
                        }
                    }
                }
            }

            // Overall Sync Progress Banner (visible during discovery or active transfers)
            if (isGlobalSyncRunning && queueCloudFilteredItems.isNotEmpty()) {
                item {
                    val totalItems = queueCloudFilteredItems.size
                    val doneItems = queueCompletedCount + queueFailedCount
                    val progressFraction = (doneItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = syncStatusMessage ?: stringResource(
                                            R.string.cloud_queue_overall_progress,
                                            doneItems,
                                            totalItems,
                                            FormatUtils.formatNumber(progressFraction * 100f, maxDecimals = 0)
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "$doneItems/$totalItems",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            }

            // Transfer Items or Empty / Discovering State
            if (queueFilteredItems.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isGlobalSyncRunning) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (isGlobalSyncRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = syncStatusMessage ?: stringResource(R.string.cloud_queue_syncing_discovering),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.HourglassEmpty,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.queue_empty_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(queueFilteredItems, key = { it.id }) { item ->
                    val isItemRetrying = queueRetryingItemIds[item.id] == true
                    QueueItemCard(
                        item = item,
                        isRetrying = isItemRetrying,
                        onPause = { FileTransferQueueManager.requestPause(item.id) },
                        onResume = {
                            AournalppApplication.applicationScope.launch {
                                queueRetryingItemIds[item.id] = true
                                try {
                                    engine.resumeTransfer(item)
                                } finally {
                                    queueRetryingItemIds.remove(item.id)
                                }
                            }
                        },
                        onCancel = { FileTransferQueueManager.requestCancel(item.id) },
                        onRetry = {
                            AournalppApplication.applicationScope.launch {
                                queueRetryingItemIds[item.id] = true
                                try {
                                    engine.retryTransfer(item)
                                } finally {
                                    queueRetryingItemIds.remove(item.id)
                                }
                            }
                        },
                        onDismiss = { FileTransferQueueManager.dismissItem(item.id) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    AppAnimatedVisibility(
        visible = isFabExpanded,
        enter = fadeIn(animationSpec = spring(stiffness = 400f)),
        exit = fadeOut(animationSpec = spring(stiffness = 400f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { isFabExpanded = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        val mappingItemSpring by appAnimateFloatAsState(
            targetValue = if (isFabExpanded) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f),
            label = "mappingItemSpring"
        )
        val serviceItemSpring by appAnimateFloatAsState(
            targetValue = if (isFabExpanded) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
            label = "serviceItemSpring"
        )

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SpeedDialActionItem(
                progress = mappingItemSpring,
                icon = Icons.Default.CreateNewFolder,
                label = stringResource(R.string.action_add_custom_mapping),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = {
                    isFabExpanded = false
                    editingMapping = null
                    initialMappingLocalPath = ""
                    mappingTargetServiceId = null
                    showMappingDialog = true
                }
            )

            SpeedDialActionItem(
                progress = serviceItemSpring,
                icon = Icons.Default.Add,
                label = stringResource(R.string.action_add_cloud_service),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = {
                    isFabExpanded = false
                    editingService = null
                    showServiceDialog = true
                }
            )

            val fabInteractionSource = remember { MutableInteractionSource() }
            val isFabPressed by fabInteractionSource.collectIsPressedAsState()
            val fabPressScale by appAnimateFloatAsState(
                targetValue = if (isFabPressed) 0.90f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                label = "fabPressScale"
            )

            FloatingActionButton(
                onClick = { isFabExpanded = !isFabExpanded },
                interactionSource = fabInteractionSource,
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .size(64.dp)
                    .scale(fabPressScale)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Expand Cloud Actions",
                    modifier = Modifier
                        .size(32.dp)
                        .rotate(fabRotation)
                )
            }
        }
    }
}
}
}
}
}
    }

    if (showServiceDialog) {
        key(editingService?.id ?: "new_service") {
            ServiceConfigDialog(
                initialService = editingService,
                existingServices = services,
                onDismissRequest = {
                    showServiceDialog = false
                    editingService = null
                },
                onSaveService = { service ->
                    vault.saveService(service)
                    refreshState()
                    BackupScheduler.updateSchedules(context)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Saved service \"${service.name}\"")
                    }
                }
            )
        }
    }

    if (showMappingDialog) {
        CustomMappingDialog(
            services = services,
            initialServiceId = mappingTargetServiceId,
            initialMapping = editingMapping,
            initialLocalPath = initialMappingLocalPath,
            onDismissRequest = {
                showMappingDialog = false
                editingMapping = null
                mappingTargetServiceId = null
                initialMappingLocalPath = ""
            },
            onSaveMapping = { targetServiceId, mapping ->
                val srv = services.firstOrNull { it.id == targetServiceId }
                if (srv != null) {
                    val updatedMappings = srv.customMappings.filterNot { it.id == mapping.id } + mapping
                    val updatedSrv = srv.copy(customMappings = updatedMappings)
                    vault.saveService(updatedSrv)
                    mappingRepo.saveMappingsForService(srv.id, updatedMappings)
                    val env = LinuxEnvironment(context)
                    mappingRepo.syncToNotesHome(env.getNotesDirectory())
                    refreshState()
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Mapped \"${mapping.localFolderPath}\" to \"${mapping.remoteFolderPath}\"")
                    }
                }
            }
        )
    }

    if (showExclusionDialog) {
        ExclusionFilterDialog(
            initialConfig = exclusionFilter,
            onDismissRequest = { showExclusionDialog = false },
            onSaveFilter = { config ->
                vault.saveExclusionFilter(config)
                CredentialsVault.saveExclusionFilterToNotesHome(LinuxEnvironment(context).getNotesDirectory(), config)
                backupPrefs.isSyncTrashEnabled = config.syncTrash
                refreshState()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Updated exclusion filters")
                }
            }
        )
    }

    if (showRestoreConfirmDialog && restoreTargetService != null) {
        val srv = restoreTargetService!!
        AlertDialog(
            onDismissRequest = {
                showRestoreConfirmDialog = false
                restoreTargetService = null
            },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = { Icon(Icons.Default.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.cloud_restore_dialog_title, srv.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cloud_restore_dialog_desc, srv.name))
                    Text(
                        stringResource(R.string.cloud_restore_dialog_policy, selectedConflictPolicy.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirmDialog = false
                        restoreTargetService = null
                        dev.ilamparithi.aournalpp.AournalppApplication.applicationScope.launch(Dispatchers.IO) {
                            withContext(Dispatchers.Main) {
                                snackbarHostState.showSnackbar("Restoring from ${srv.name}...")
                            }
                            try {
                                val result = engine.performRestore(
                                    serviceConfig = srv,
                                    conflictPolicy = selectedConflictPolicy,
                                    concurrency = concurrencyWorkers
                                )
                                refreshState()
                                withContext(Dispatchers.Main) {
                                    if (result.isSuccess) {
                                        snackbarHostState.showSnackbar(
                                            context.resources.getQuantityString(
                                                R.plurals.msg_restore_files_complete,
                                                result.filesRestored,
                                                result.filesRestored
                                            )
                                        )
                                    } else {
                                        snackbarHostState.showSnackbar("Restore errors: ${result.errors.firstOrNull() ?: "failed"}")
                                    }
                                }
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                withContext(Dispatchers.Main) {
                                    snackbarHostState.showSnackbar("Restore failed: ${e.message}")
                                }
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.cloud_restore_now_button))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreConfirmDialog = false
                    restoreTargetService = null
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showDeleteConfirmDialog && servicePendingDeletion != null) {
        val target = servicePendingDeletion!!
        AlertDialog(
            onDismissRequest = {
                showDeleteConfirmDialog = false
                servicePendingDeletion = null
            },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.dialog_delete_cloud_title, target.name), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.dialog_delete_cloud_message, target.name))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        servicePendingDeletion = null
                        vault.markServicePendingDeletion(target.id)
                        selectedDetailServiceId = null
                        refreshState()
                        coroutineScope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = context.getString(R.string.label_cloud_pending_deletion),
                                actionLabel = context.getString(R.string.action_restore_cloud),
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                vault.restorePendingDeletedService(target.id)
                                refreshState()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete_cloud_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        servicePendingDeletion = null
                    }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showDeviceRenameDialog) {
        var editName by remember {
            mutableStateOf(DeviceIdentity.getCustomDeviceName(context) ?: DeviceIdentity.getDeviceName())
        }
        AlertDialog(
            onDismissRequest = { showDeviceRenameDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            icon = {
                Icon(
                    imageVector = Icons.Default.TabletAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.cloud_device_rename_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.cloud_device_rename_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text(stringResource(R.string.cloud_device_rename_field_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        DeviceIdentity.setCustomDeviceName(context, editName.trim())
                        showDeviceRenameDialog = false
                        refreshState()
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            DeviceIdentity.setCustomDeviceName(context, null)
                            showDeviceRenameDialog = false
                            refreshState()
                        }
                    ) {
                        Text(stringResource(R.string.cloud_device_reset_default))
                    }
                    TextButton(onClick = { showDeviceRenameDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            }
        )
    }

    if (showMassDeletionDialog) {
        val currentHold = activeMassDeletionHold
        MassDeletionReviewDialog(
            serviceName = massDeletionServiceName,
            candidateItems = massDeletionCandidateItems,
            onApproveDeletions = {
                showMassDeletionDialog = false
                if (currentHold != null) {
                    coroutineScope.launch {
                        val res = engine.executeMassDeletionHold(currentHold, quarantineToTrash = false)
                        if (res.isSuccess) {
                            snackbarHostState.showSnackbar("Deleted ${res.getOrDefault(0)} item(s) on ${currentHold.serviceName}")
                        } else {
                            snackbarHostState.showSnackbar("Failed: ${res.exceptionOrNull()?.message}")
                        }
                        refreshState()
                    }
                }
            },
            onQuarantineAllToTrash = {
                showMassDeletionDialog = false
                if (currentHold != null) {
                    coroutineScope.launch {
                        val res = engine.executeMassDeletionHold(currentHold, quarantineToTrash = true)
                        if (res.isSuccess) {
                            snackbarHostState.showSnackbar("Moved ${res.getOrDefault(0)} item(s) to trash on ${currentHold.serviceName}")
                        } else {
                            snackbarHostState.showSnackbar("Failed: ${res.exceptionOrNull()?.message}")
                        }
                        refreshState()
                    }
                }
            },
            onCancel = {
                showMassDeletionDialog = false
                if (currentHold != null) {
                    dev.ilamparithi.aournalpp.notifications.NotificationCoordinator.currentInstance()
                        ?.onMassDeletionResolved(currentHold.serviceId)
                        ?: syncAlertStore.clearMassDeletionHold(currentHold.serviceId)
                }
            }
        )
    }
}

@Composable
private fun DeviceIdentityCard(
    context: Context,
    onShowRenameDialog: () -> Unit
) {
    val effectiveName = DeviceIdentity.getEffectiveDeviceName(context)
    val deviceId = DeviceIdentity.getDeviceId(context)
    val customName = DeviceIdentity.getCustomDeviceName(context)
    val isCustom = customName != null

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.TabletAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = effectiveName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.cloud_device_identity_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = stringResource(R.string.cloud_device_id_badge, deviceId.take(8)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (isCustom) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = DeviceIdentity.getDeviceName(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            AppIconButton(
                onClick = onShowRenameDialog,
                tooltip = stringResource(R.string.cloud_device_rename_button)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.cloud_device_rename_button),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
