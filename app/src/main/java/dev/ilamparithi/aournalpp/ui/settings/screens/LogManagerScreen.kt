package dev.ilamparithi.aournalpp.ui.settings.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import dev.ilamparithi.aournalpp.ui.settings.components.ConnectedButtonItem
import dev.ilamparithi.aournalpp.ui.settings.components.MultiSelectConnectedButtonGroup
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.logging.CrashReport
import dev.ilamparithi.aournalpp.logging.CrashType
import dev.ilamparithi.aournalpp.logging.CrashUploadStatus
import dev.ilamparithi.aournalpp.logging.DiagnosticBundleExporter
import dev.ilamparithi.aournalpp.logging.DsnSource
import dev.ilamparithi.aournalpp.logging.GitHubIssueHelper
import dev.ilamparithi.aournalpp.logging.LogEntry
import dev.ilamparithi.aournalpp.logging.LogLevel
import dev.ilamparithi.aournalpp.logging.LogShareHelper
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsTopAppBar
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import dev.ilamparithi.aournalpp.ui.settings.dialogs.CrashDetailsDialog
import dev.ilamparithi.aournalpp.ui.settings.viewmodel.LogManagerUiState
import dev.ilamparithi.aournalpp.ui.settings.viewmodel.LogManagerViewModel
import dev.ilamparithi.aournalpp.ui.settings.viewmodel.LogTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds



@Composable
fun LogManagerScreen(
    onBack: () -> Unit,
    viewModel: LogManagerViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearConfirmationDialog by remember { mutableStateOf(false) }
    var showDsnDialog by remember { mutableStateOf(false) }

    val bundleSavedMsg = stringResource(R.string.log_manager_bundle_saved)
    val shareBundleTitle = stringResource(R.string.log_manager_share_bundle_title)

    val saveBundleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportDiagnosticBundleToUri(
                uri = uri,
                successMessage = bundleSavedMsg,
                errorMessageProvider = { err -> context.getString(R.string.log_manager_bundle_failed, err) }
            )
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedbackMessage()
        }
    }

    if (showDsnDialog) {
        GlitchTipDsnDialog(
            initialDsn = uiState.customDsn,
            onDismiss = { showDsnDialog = false },
            onSave = { dsn ->
                val ok = viewModel.setCustomDsn(dsn)
                if (ok) showDsnDialog = false
                ok
            }
        )
    }

    if (showClearConfirmationDialog) {
        AppAlertDialog(
            onDismissRequest = { showClearConfirmationDialog = false },
            title = { Text(stringResource(R.string.log_manager_clear_dialog_title)) },
            text = { Text(stringResource(R.string.log_manager_clear_dialog_desc)) },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        dismissDialog {
                            viewModel.clearAllCrashReports()
                            showClearConfirmationDialog = false
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showClearConfirmationDialog = false } }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    uiState.selectedCrashReport?.let { report ->
        CrashDetailsDialog(
            report = report,
            onDismiss = { viewModel.selectCrashReport(null) },
            onDelete = { reportId ->
                viewModel.deleteCrashReport(reportId)
                viewModel.selectCrashReport(null)
            }
        )
    }

    Scaffold(
        snackbarHost = { dev.ilamparithi.aournalpp.ui.common.AppSnackbarHost(snackbarHostState) },
        topBar = {
            SettingsTopAppBar(
                title = stringResource(R.string.pref_log_manager_title),
                subtitle = stringResource(R.string.pref_cat_system_maintenance),
                onBack = onBack,
                actions = {
                    if (uiState.activeTab == LogTab.CRASHES && uiState.crashReports.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearConfirmationDialog = true },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = stringResource(R.string.log_manager_clear_all_crashes),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (uiState.activeTab == LogTab.LIVE_LOGS) {
                        IconButton(
                            onClick = { viewModel.toggleAutoRefresh() },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            if (uiState.isAutoRefreshEnabled) {
                                Icon(
                                    imageVector = Icons.Default.Pause,
                                    contentDescription = stringResource(R.string.cd_pause_auto_refresh),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_resume_auto_refresh),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.clearLiveLogs() },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = stringResource(R.string.log_manager_clear_logs),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Material 3 Primary Tab Row with Icons & Labels
            PrimaryTabRow(
                selectedTabIndex = uiState.activeTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                val crashCount = uiState.crashReports.size
                val crashesLabel = if (crashCount > 0) {
                    "${stringResource(R.string.log_manager_tab_crashes)} ($crashCount)"
                } else {
                    stringResource(R.string.log_manager_tab_crashes)
                }

                Tab(
                    selected = uiState.activeTab == LogTab.CRASHES,
                    onClick = { viewModel.switchTab(LogTab.CRASHES) },
                    icon = { Icon(Icons.Default.BugReport, contentDescription = null) },
                    text = {
                        Text(
                            text = crashesLabel,
                            fontWeight = if (uiState.activeTab == LogTab.CRASHES) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
                Tab(
                    selected = uiState.activeTab == LogTab.LIVE_LOGS,
                    onClick = { viewModel.switchTab(LogTab.LIVE_LOGS) },
                    icon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                    text = {
                        Text(
                            text = stringResource(R.string.log_manager_tab_live_logs),
                            fontWeight = if (uiState.activeTab == LogTab.LIVE_LOGS) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                when (uiState.activeTab) {
                    LogTab.CRASHES -> {
                        CrashReportsTabContent(
                            uiState = uiState,
                            onSelectReport = { viewModel.selectCrashReport(it) },
                            onDeleteReport = { viewModel.deleteCrashReport(it) },
                            onClearAll = { showClearConfirmationDialog = true },
                            onShareBundle = {
                                viewModel.exportDiagnosticBundleToCache(
                                    onReady = { file ->
                                        LogShareHelper.shareFile(
                                            context = context,
                                            file = file,
                                            mimeType = "application/zip",
                                            subject = "Aournal++ Diagnostic Bundle",
                                            chooserTitle = shareBundleTitle
                                        )
                                    },
                                    onError = { err ->
                                        dev.ilamparithi.aournalpp.ui.common.AppToastController.show(
                                            context.getString(
                                                R.string.log_manager_bundle_failed,
                                                err.localizedMessage ?: "Unknown error"
                                            )
                                        )
                                    }
                                )
                            },
                            onSaveBundle = {
                                saveBundleLauncher.launch(DiagnosticBundleExporter.generateBundleFileName())
                            },
                            onReportGitHub = {
                                GitHubIssueHelper.openIssueInBrowser(
                                    context = context,
                                    crashReport = uiState.crashReports.firstOrNull()
                                )
                            },
                            onToggleCrashReporting = { viewModel.setCrashReportingEnabled(it) },
                            onConfigureDsn = { showDsnDialog = true },
                            onSendPending = { viewModel.triggerPendingUploads() }
                        )
                    }
                    LogTab.LIVE_LOGS -> {
                        LiveLogsTabContent(
                            uiState = uiState,
                            onLogLevelToggled = { viewModel.toggleLogLevel(it) },
                            onSearchQueryChanged = { viewModel.setSearchQuery(it) },
                            onAutoRefresh = { viewModel.refresh(silent = true) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrashReportsTabContent(
    uiState: LogManagerUiState,
    onSelectReport: (CrashReport) -> Unit,
    onDeleteReport: (String) -> Unit,
    onClearAll: () -> Unit,
    onShareBundle: () -> Unit,
    onSaveBundle: () -> Unit,
    onReportGitHub: () -> Unit,
    onToggleCrashReporting: (Boolean) -> Unit,
    onConfigureDsn: () -> Unit,
    onSendPending: () -> Unit
) {
    val context = LocalContext.current
    val copiedToastMsg = stringResource(R.string.log_manager_copied_toast)
    val shareChooserTitle = stringResource(R.string.log_manager_share_report)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "diagnostics_controls") {
                DiagnosticsAndReportingCard(
                    uiState = uiState,
                    onShareBundle = onShareBundle,
                    onSaveBundle = onSaveBundle,
                    onReportGitHub = onReportGitHub,
                    onToggleCrashReporting = onToggleCrashReporting,
                    onConfigureDsn = onConfigureDsn,
                    onSendPending = onSendPending
                )
            }

            if (uiState.crashReports.isEmpty()) {
                item(key = "empty_crashes") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp)),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.log_manager_no_crashes_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.log_manager_no_crashes_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            } else {
                items(uiState.crashReports, key = { it.id }) { report ->
                    val uploadStatus = if (uiState.isCrashReportingEnabled) {
                        uiState.uploadStates[report.id]?.status ?: CrashUploadStatus.PENDING
                    } else {
                        null
                    }
                    CrashReportCard(
                        report = report,
                        uploadStatus = uploadStatus,
                        onViewDetails = { onSelectReport(report) },
                        onDelete = { onDeleteReport(report.id) },
                        onCopy = {
                            LogShareHelper.copyToClipboard(
                                context = context,
                                label = "Crash Report",
                                text = report.toMarkdown(),
                                toastMessage = copiedToastMsg
                            )
                        },
                        onShare = {
                            LogShareHelper.shareTextFile(
                                context = context,
                                fileName = "crash_${report.id}.md",
                                content = report.toMarkdown(),
                                subject = "Aournal++ Crash Report - ${report.id}",
                                chooserTitle = shareChooserTitle
                            )
                        }
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onClearAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minTouchTarget()
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.log_manager_clear_all_crashes),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }

        if (uiState.crashReports.isNotEmpty()) {
            // Draggable Scroll Handle with 48dp touch target
            LazyListScrollHandle(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp)
            )

            // Scroll to bottom floating button
            dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility(
                visible = listState.canScrollForward,
                enter = fadeIn(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.SHORT_4_MS,
                        easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardDecelerateEasing
                    )
                ),
                exit = fadeOut(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.TOP_LEVEL_EXIT_MS,
                        easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardAccelerateEasing
                    )
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 16.dp, end = 24.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(uiState.crashReports.lastIndex + 1)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_scroll_to_bottom)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticsAndReportingCard(
    uiState: LogManagerUiState,
    onShareBundle: () -> Unit,
    onSaveBundle: () -> Unit,
    onReportGitHub: () -> Unit,
    onToggleCrashReporting: (Boolean) -> Unit,
    onConfigureDsn: () -> Unit,
    onSendPending: () -> Unit
) {
    val dsnSourceLabel = when (uiState.dsnSource) {
        DsnSource.CUSTOM -> stringResource(R.string.log_manager_dsn_source_custom)
        DsnSource.DEFAULT -> stringResource(R.string.log_manager_dsn_source_default)
        DsnSource.NONE -> ""
    }
    val statusText = when {
        !uiState.isCrashReportingEnabled -> stringResource(R.string.log_manager_crash_reporting_status_off)
        uiState.dsnSource == DsnSource.NONE -> stringResource(R.string.log_manager_crash_reporting_status_no_dsn)
        else -> stringResource(R.string.log_manager_crash_reporting_status_ready, dsnSourceLabel, uiState.pendingUploadCount)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsIconBadge(icon = Icons.Default.Archive)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.log_manager_export_bundle_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.log_manager_export_bundle_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onShareBundle,
                    enabled = !uiState.isExportingBundle,
                    modifier = Modifier.minTouchTarget()
                ) {
                    if (uiState.isExportingBundle) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.log_manager_share_bundle))
                }

                OutlinedButton(
                    onClick = onSaveBundle,
                    enabled = !uiState.isExportingBundle,
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.log_manager_save_bundle))
                }

                OutlinedButton(
                    onClick = onReportGitHub,
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.log_manager_report_github))
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.log_manager_crash_reporting_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.log_manager_crash_reporting_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.isCrashReportingEnabled,
                            onCheckedChange = onToggleCrashReporting
                        )
                    }

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.isCrashReportingEnabled && uiState.dsnSource != DsnSource.NONE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = onConfigureDsn,
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.log_manager_dsn_configure))
                        }

                        if (uiState.isCrashReportingEnabled && uiState.dsnSource != DsnSource.NONE && uiState.pendingUploadCount > 0) {
                            TextButton(
                                onClick = onSendPending,
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CloudUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.log_manager_send_pending))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlitchTipDsnDialog(
    initialDsn: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean
) {
    var dsnText by remember(initialDsn) { mutableStateOf(initialDsn) }
    var isError by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.log_manager_dsn_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.log_manager_dsn_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = dsnText,
                    onValueChange = {
                        dsnText = it
                        isError = false
                    },
                    placeholder = { Text(stringResource(R.string.log_manager_dsn_hint)) },
                    isError = isError,
                    supportingText = if (isError) {
                        { Text(stringResource(R.string.log_manager_dsn_invalid)) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            Button(
                onClick = {
                    val saved = onSave(dsnText)
                    if (saved) {
                        dismissDialog { onDismiss() }
                    } else {
                        isError = true
                    }
                }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
            TextButton(onClick = { dismissDialog { onDismiss() } }) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
private fun CrashReportCard(
    report: CrashReport,
    uploadStatus: CrashUploadStatus? = null,
    onViewDetails: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    val formattedDate = remember(report.timestamp) {
        val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        df.format(Date(report.timestamp))
    }

    val typeLabel = when (report.type) {
        CrashType.JVM_EXCEPTION -> stringResource(R.string.log_manager_crash_type_jvm)
        CrashType.NATIVE_PROCESS -> stringResource(R.string.log_manager_crash_type_native)
        CrashType.ANR -> stringResource(R.string.log_manager_crash_type_anr)
        CrashType.PROCESS_EXIT -> stringResource(R.string.log_manager_crash_type_exit)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(
                        icon = Icons.Default.BugReport
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = typeLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = report.processName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (uploadStatus != null) {
                        val badgeLabel = when (uploadStatus) {
                            CrashUploadStatus.UPLOADED -> stringResource(R.string.log_manager_upload_status_uploaded)
                            CrashUploadStatus.FAILED -> stringResource(R.string.log_manager_upload_status_failed)
                            CrashUploadStatus.PENDING -> stringResource(R.string.log_manager_upload_status_pending)
                        }
                        val badgeBg = when (uploadStatus) {
                            CrashUploadStatus.UPLOADED -> MaterialTheme.colorScheme.primaryContainer
                            CrashUploadStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
                            CrashUploadStatus.PENDING -> MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                        val badgeFg = when (uploadStatus) {
                            CrashUploadStatus.UPLOADED -> MaterialTheme.colorScheme.onPrimaryContainer
                            CrashUploadStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
                            CrashUploadStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = report.errorClass,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (report.errorMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = report.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = stringResource(R.string.folder_migration_action_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = stringResource(R.string.log_manager_share_report),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FilledTonalButton(
                        onClick = onViewDetails,
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Text(stringResource(R.string.log_manager_view_details))
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveLogsTabContent(
    uiState: LogManagerUiState,
    onLogLevelToggled: (LogLevel) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onAutoRefresh: () -> Unit
) {
    val context = LocalContext.current
    val logsCopiedToastMsg = stringResource(R.string.log_manager_logs_copied_toast)
    val shareAllTitle = stringResource(R.string.log_manager_share_all)
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    // Auto-refresh every 5 seconds if enabled and user not actively dragging scroll
    LaunchedEffect(uiState.isAutoRefreshEnabled) {
        if (uiState.isAutoRefreshEnabled) {
            while (isActive) {
                delay(5.seconds)
                if (!scrollState.isScrollInProgress) {
                    onAutoRefresh()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Search Input
        dev.ilamparithi.aournalpp.ui.common.AppSearchBar(
            query = uiState.searchQuery,
            onQueryChange = onSearchQueryChanged,
            onSearch = { focusManager.clearFocus() },
            placeholderText = stringResource(R.string.log_manager_search_hint),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Material 3 Expressive Multi-Select Connected Button Group
        val levelItems = remember {
            listOf(
                ConnectedButtonItem(value = LogLevel.DEBUG, label = "DEBUG"),
                ConnectedButtonItem(value = LogLevel.INFO, label = "INFO"),
                ConnectedButtonItem(value = LogLevel.WARN, label = "WARN"),
                ConnectedButtonItem(value = LogLevel.ERROR, label = "ERROR")
            )
        }

        MultiSelectConnectedButtonGroup(
            items = levelItems,
            selectedItems = uiState.selectedLogLevels,
            onItemToggled = onLogLevelToggled,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Info bar + Copy/Share quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${uiState.filteredLogs.size} lines",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        val text = uiState.filteredLogs.joinToString("\n") { it.raw }
                        LogShareHelper.copyToClipboard(
                            context = context,
                            label = "Application Logs",
                            text = text,
                            toastMessage = logsCopiedToastMsg
                        )
                    },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.log_manager_copy_all))
                }

                TextButton(
                    onClick = {
                        val text = uiState.filteredLogs.joinToString("\n") { it.raw }
                        LogShareHelper.shareTextFile(
                            context = context,
                            fileName = "aournalpp_logs.txt",
                            content = text,
                            subject = "Aournal++ Application Logs",
                            chooserTitle = shareAllTitle
                        )
                    },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.log_manager_share_all))
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Fast, 120 FPS pure Jetpack Compose log viewer with whole-log selection
        if (uiState.filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.log_manager_no_logs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val primaryColor = MaterialTheme.colorScheme.primary
            val errorColor = MaterialTheme.colorScheme.error
            val warnColor = Color(0xFFE65100)
            val infoColor = MaterialTheme.colorScheme.primary
            val debugColor = MaterialTheme.colorScheme.onSurfaceVariant
            val verboseColor = MaterialTheme.colorScheme.outline

            val annotatedString = remember(uiState.filteredLogs) {
                buildAnnotatedString {
                    for (entry in uiState.filteredLogs) {
                        val start = length
                        if (entry.isNew) {
                            withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold)) {
                                append("▌ ")
                            }
                        } else {
                            append("  ")
                        }

                        val levelColor = when (entry.level) {
                            LogLevel.ERROR, LogLevel.ASSERT -> errorColor
                            LogLevel.WARN -> warnColor
                            LogLevel.INFO -> infoColor
                            LogLevel.DEBUG -> debugColor
                            LogLevel.VERBOSE -> verboseColor
                        }

                        withStyle(SpanStyle(color = levelColor)) {
                            append(entry.raw)
                        }
                        append("\n")

                        if (entry.isNew) {
                            addStyle(
                                SpanStyle(background = primaryColor.copy(alpha = 0.10f)),
                                start,
                                length - 1
                            )
                        }
                    }
                }
            }

            // Auto-follow when at the bottom and not actively scrolling
            LaunchedEffect(annotatedString) {
                if (!scrollState.canScrollForward && !scrollState.isScrollInProgress) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                SelectionContainer(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = 16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = annotatedString,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        )
                    }
                }

                // Draggable Scrollbar Handle
                DraggableScrollStateBar(
                    scrollState = scrollState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 8.dp)
                )

                // Scroll to bottom floating action button
                dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility(
                    visible = scrollState.canScrollForward,
                    enter = fadeIn(
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.SHORT_4_MS,
                            easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardDecelerateEasing
                        )
                    ),
                    exit = fadeOut(
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.TOP_LEVEL_EXIT_MS,
                            easing = dev.ilamparithi.aournalpp.ui.animation.M3Transitions.StandardAccelerateEasing
                        )
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 16.dp, end = 24.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            coroutineScope.launch {
                                scrollState.animateScrollTo(scrollState.maxValue)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_scroll_to_bottom)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Material 3 draggable scroll handle for ScrollState with 48dp touch target.
 */
@Composable
fun DraggableScrollStateBar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val maxScrollPx = scrollState.maxValue.toFloat()
        val showScrollbar by remember {
            derivedStateOf { maxScrollPx > 0 }
        }

        if (showScrollbar) {
            val trackHeightPx = constraints.maxHeight.toFloat()
            val thumbHeightPx = (trackHeightPx * 0.15f).coerceIn(60f, 220f)
            val maxTravelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

            val currentScrollVal by remember { derivedStateOf { scrollState.value.toFloat() } }
            val thumbOffsetPx = (currentScrollVal / maxScrollPx.coerceAtLeast(1f)) * maxTravelPx
            val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

            var isDragging by remember { mutableStateOf(false) }

            val currentMaxScroll by rememberUpdatedState(maxScrollPx)
            val currentThumbHeight by rememberUpdatedState(thumbHeightPx)
            val currentMaxTravel by rememberUpdatedState(maxTravelPx)
            val currentOffset by rememberUpdatedState(thumbOffsetPx)

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(48.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val targetOffset = (offset.y - currentThumbHeight / 2).coerceIn(0f, currentMaxTravel)
                            val fraction = targetOffset / currentMaxTravel
                            val targetY = (fraction * currentMaxScroll).toInt()
                            coroutineScope.launch {
                                scrollState.scrollTo(targetY)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val newOffset = (currentOffset + dragAmount).coerceIn(0f, currentMaxTravel)
                                val fraction = newOffset / currentMaxTravel
                                val targetY = (fraction * currentMaxScroll).toInt()
                                coroutineScope.launch {
                                    scrollState.scrollTo(targetY)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.TopEnd
            ) {
                Surface(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .offset { IntOffset(0, thumbOffsetPx.roundToInt()) }
                        .height(thumbHeightDp)
                        .width(if (isDragging) 8.dp else 5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    }
                ) {}
            }
        }
    }
}

/**
 * Draggable Material 3 scroll handle overlay for LazyColumn with 48dp touch target.
 */
@Composable
fun LazyListScrollHandle(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val totalItems by remember { derivedStateOf { listState.layoutInfo.totalItemsCount } }
        val visibleItems by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.size } }

        val showScrollbar by remember {
            derivedStateOf { totalItems > visibleItems && totalItems > 0 }
        }

        if (showScrollbar) {
            val trackHeightPx = constraints.maxHeight.toFloat()
            val thumbMetrics by remember(trackHeightPx) {
                derivedStateOf {
                    val total = listState.layoutInfo.totalItemsCount
                    val visible = listState.layoutInfo.visibleItemsInfo.size
                    val thumbHeight = (trackHeightPx * (visible.toFloat() / total)).coerceIn(60f, trackHeightPx)
                    val maxScrollIndex = (total - visible).coerceAtLeast(1)
                    val scrollFraction = (listState.firstVisibleItemIndex.toFloat() / maxScrollIndex).coerceIn(0f, 1f)
                    val maxTravel = (trackHeightPx - thumbHeight).coerceAtLeast(1f)
                    val thumbOffset = maxTravel * scrollFraction
                    Triple(thumbHeight, thumbOffset, maxTravel)
                }
            }

            val thumbHeightPx = thumbMetrics.first
            val thumbOffsetPx = thumbMetrics.second
            val maxTravelPx = thumbMetrics.third
            val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

            var isDragging by remember { mutableStateOf(false) }

            val currentTotalItems by rememberUpdatedState(totalItems)
            val currentThumbHeight by rememberUpdatedState(thumbHeightPx)
            val currentMaxTravel by rememberUpdatedState(maxTravelPx)
            val currentThumbOffset by rememberUpdatedState(thumbOffsetPx)

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(48.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val targetOffset = (offset.y - currentThumbHeight / 2).coerceIn(0f, currentMaxTravel)
                            val fraction = targetOffset / currentMaxTravel
                            val targetIndex = (fraction * (currentTotalItems - 1)).toInt().coerceIn(0, currentTotalItems - 1)
                            coroutineScope.launch {
                                listState.scrollToItem(targetIndex)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val newOffset = (currentThumbOffset + dragAmount).coerceIn(0f, currentMaxTravel)
                                val newFraction = if (currentMaxTravel > 0) newOffset / currentMaxTravel else 0f
                                val targetIndex = (newFraction * (currentTotalItems - 1)).toInt().coerceIn(0, currentTotalItems - 1)
                                coroutineScope.launch {
                                    listState.scrollToItem(targetIndex)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.TopEnd
            ) {
                Surface(
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .offset { IntOffset(0, thumbOffsetPx.roundToInt()) }
                        .height(thumbHeightDp)
                        .width(if (isDragging) 8.dp else 5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    shape = RoundedCornerShape(4.dp),
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    }
                ) {}
            }
        }
    }
}
