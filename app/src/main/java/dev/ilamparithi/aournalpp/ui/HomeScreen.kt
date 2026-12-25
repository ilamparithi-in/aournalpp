package dev.ilamparithi.aournalpp.ui

import dev.ilamparithi.aournalpp.ui.dialog.AutosaveResolutionDialog
import dev.ilamparithi.aournalpp.ui.home.HomeTopAppBar
import dev.ilamparithi.aournalpp.ui.home.HomeFloatingActionMenu
import dev.ilamparithi.aournalpp.MainActivity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import dev.ilamparithi.aournalpp.ui.animation.appAnimateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.widthIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ilamparithi.aournalpp.runtime.ActiveNotesTracker
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import dev.ilamparithi.aournalpp.utils.AccessibilityUtils
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import dev.ilamparithi.aournalpp.ui.hub.dialog.DeleteNoteDialog
import dev.ilamparithi.aournalpp.utils.FileNameTemplateEngine
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.FileProvider
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PushPin
import dev.ilamparithi.aournalpp.CanvasActivity
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.ui.common.NoteFileTypeFilterRow
import dev.ilamparithi.aournalpp.ui.common.ViewModeCycleButton
import dev.ilamparithi.aournalpp.ui.common.ViewModeOption
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.utils.NoteOpenAction
import dev.ilamparithi.aournalpp.utils.NoteOpenManager
import dev.ilamparithi.aournalpp.ui.NoteOpenActionDialog
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.mutableLongStateOf
import dev.ilamparithi.aournalpp.ui.collage.CollageCardView
import dev.ilamparithi.aournalpp.ui.collage.CreativeEmptyCollageState
import dev.ilamparithi.aournalpp.ui.collage.OrganicCollageView
import kotlinx.coroutines.delay
import dev.ilamparithi.aournalpp.ui.theme.ArchShape
import dev.ilamparithi.aournalpp.ui.theme.AsymmetricCardShape
import dev.ilamparithi.aournalpp.ui.theme.CloverShape
import dev.ilamparithi.aournalpp.ui.theme.ExpressiveSprings
import dev.ilamparithi.aournalpp.ui.theme.ScallopShape
import dev.ilamparithi.aournalpp.ui.theme.SunnyShape
import dev.ilamparithi.aournalpp.utils.ExternalFileHandler
import dev.ilamparithi.aournalpp.ui.preview.floatingPreviewLongPress
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.ThumbnailManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.Locale
import android.view.View
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ilamparithi.aournalpp.ui.home.HomeViewModel
import dev.ilamparithi.aournalpp.ui.home.HomeDialogState
import dev.ilamparithi.aournalpp.ui.home.HomeUiState
import dev.ilamparithi.aournalpp.ui.hub.NoteActionLabels
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteActionLabels
import androidx.activity.result.ActivityResultLauncher

data class PendingSingleExport(
    val note: NoteDocument,
    val format: dev.ilamparithi.aournalpp.data.DocumentRepository.ShareExportFormat,
    val customName: String
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onNavigateToFiles: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onOpenActiveTransfers: () -> Unit = {},
    viewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val generalPrefs = remember(context) { AppPreferences.getGeneralPrefs(context) }
    val scope = rememberCoroutineScope()
    val repository = viewModel.repository
    val env = viewModel.env
    val supervisor = viewModel.supervisor
    val pdfExportManager = viewModel.pdfExportManager
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showLastPage by ThumbnailManager.showLastPageFlow.collectAsStateWithLifecycle()
    val noteActionLabels = rememberNoteActionLabels()

    val listState = rememberLazyListState()
    val localView = LocalView.current

    // Defer disk-only 1200px HQ long-press prewarming until scrolling settles
    LaunchedEffect(listState, uiState.rawRecentNotes, uiState.continueNote) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { isScrolling ->
                if (!isScrolling) {
                    viewModel.prewarmHighQualityPreviews()
                }
            }
    }

    LaunchedEffect(uiState.quarantinedEmergencyFile) {
        val emergencyFile = uiState.quarantinedEmergencyFile
        if (emergencyFile != null && emergencyFile.exists() && emergencyFile.length() > 0) {
            val mainActivity = context as? MainActivity
            mainActivity?.quarantinedEmergencySave?.value = emergencyFile
            viewModel.clearQuarantinedEmergencyFile()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val handleNoteOpen: (File) -> Unit = remember(context, pdfExportManager, scope, repository, localView, viewModel, snackbarHostState) {
        { file: File ->
            NoteOpenManager.handleFileOpen(
                context = context,
                file = file,
                pdfExportManager = pdfExportManager,
                scope = scope,
                repository = repository,
                localView = localView,
                onShowPrompt = { viewModel.setDialogState(HomeDialogState.NoteAction(it)) },
                onShowActiveNotePrompt = { targetFile, match ->
                    viewModel.setDialogState(HomeDialogState.ActiveSessionPrompt(targetFile, match))
                },
                onShowAutosavePrompt = { noteDoc, _ ->
                    viewModel.setDialogState(HomeDialogState.AutosavePrompt(noteDoc))
                },
                onConvertingState = { isConverting ->
                    if (isConverting) {
                        viewModel.setDialogState(
                            HomeDialogState.PdfConverting("Rendering PDF for \"${file.nameWithoutExtension}\"...")
                        )
                    } else if (viewModel.dialogState.value is HomeDialogState.PdfConverting) {
                        viewModel.dismissDialog()
                    }
                },
                onError = { err ->
                    scope.launch { snackbarHostState.showSnackbar(err) }
                }
            )
        }
    }

    val onNoteClick: (NoteDocument) -> Unit = remember(viewModel, context, handleNoteOpen) {
        { note ->
            viewModel.onNoteClick(note, context) { file ->
                handleNoteOpen(file)
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rootNotesDir = repository.getRootNotesDirectory()
                val existingNote = ExternalFileHandler.resolveIfInNotesDirectory(context, uri, rootNotesDir)
                if (existingNote != null) {
                    handleNoteOpen(existingNote)
                    return@launch
                }

                val staged = ExternalFileHandler.stageExternalUri(context, uri, repository.getLinuxEnvironment())
                if (staged.isSuccess) {
                    val file = staged.getOrThrow()
                    viewModel.loadHomeData()
                    handleNoteOpen(file)
                } else {
                    snackbarHostState.showSnackbar("Failed to import file: ${staged.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val onTogglePin: (NoteDocument) -> Unit = remember(viewModel) {
        { note -> viewModel.togglePin(note) }
    }

    val onDuplicate: (NoteDocument) -> Unit = remember(viewModel, scope, snackbarHostState) {
        { note ->
            viewModel.duplicateNote(note) { result ->
                if (result.isSuccess) {
                    scope.launch { snackbarHostState.showSnackbar("Duplicated \"${note.title}\"") }
                } else {
                    scope.launch { snackbarHostState.showSnackbar("Failed to duplicate: ${result.exceptionOrNull()?.message}") }
                }
            }
        }
    }

    var pendingSingleExport by remember { mutableStateOf<PendingSingleExport?>(null) }

    val singleSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val pending = pendingSingleExport
        pendingSingleExport = null
        if (uri != null && pending != null) {
            viewModel.setDialogState(HomeDialogState.PdfConverting("Saving \"${pending.customName}\"..."))
            scope.launch {
                val result = repository.exportDocumentToUri(
                    context = context,
                    doc = pending.note,
                    format = pending.format,
                    destUri = uri,
                    pdfExportManager = pdfExportManager
                )
                viewModel.dismissDialog()
                if (result.isSuccess) {
                    val ext = if (pending.format == dev.ilamparithi.aournalpp.data.DocumentRepository.ShareExportFormat.PDF) "pdf" else "xopp"
                    snackbarHostState.showSnackbar(context.getString(dev.ilamparithi.aournalpp.R.string.msg_exported_success, "${pending.customName}.$ext"))
                } else {
                    snackbarHostState.showSnackbar("Export failed: ${result.exceptionOrNull()?.message}")
                }
            }
        }
    }

    val onOpenAs: (NoteDocument) -> Unit = remember(viewModel) {
        { note -> viewModel.setDialogState(HomeDialogState.NoteAction(note.file)) }
    }

    val onShareExport: (NoteDocument) -> Unit = remember(viewModel) {
        { note -> viewModel.setDialogState(HomeDialogState.ShareExport(note)) }
    }

    val onRename: (NoteDocument) -> Unit = remember(context, viewModel) {
        { note ->
            val activeMatch = ActiveNotesTracker.findActiveNote(context, note.file)
            if (activeMatch != null) {
                viewModel.setDialogState(
                    HomeDialogState.ActiveNoteBlocked(note.file, activeMatch, ActiveNoteBlockedOperation.RENAME)
                )
            } else {
                viewModel.setDialogState(HomeDialogState.RenameNote(note))
            }
        }
    }

    val performMoveNoteToTrash: (NoteDocument) -> Unit = remember(viewModel, scope, snackbarHostState) {
        { note ->
            viewModel.deleteNote(note) { result ->
                if (result.isSuccess) {
                    scope.launch {
                        val action = snackbarHostState.showSnackbar(
                            message = "Moved \"${note.title}\" to Trash",
                            actionLabel = "Undo",
                            duration = androidx.compose.material3.SnackbarDuration.Short
                        )
                        if (action == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                            viewModel.restoreFromTrash(note)
                        }
                    }
                } else {
                    scope.launch { snackbarHostState.showSnackbar("Failed to delete: ${result.exceptionOrNull()?.message}") }
                }
            }
        }
    }

    val onDelete: (NoteDocument) -> Unit = remember(context, viewModel, generalPrefs, performMoveNoteToTrash) {
        { note ->
            val activeMatch = ActiveNotesTracker.findActiveNote(context, note.file)
            if (activeMatch != null) {
                viewModel.setDialogState(
                    HomeDialogState.ActiveNoteBlocked(note.file, activeMatch, ActiveNoteBlockedOperation.DELETE)
                )
            } else if (!generalPrefs.getBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, true)) {
                performMoveNoteToTrash(note)
            } else {
                viewModel.setDialogState(HomeDialogState.DeleteNote(note))
            }
        }
    }

    val onToggleFileType: (NoteFileType) -> Unit = remember(viewModel) {
        { type -> viewModel.toggleFileType(type) }
    }

    val onViewModeSelected: (String) -> Unit = remember(viewModel) {
        { mode -> viewModel.setViewMode(mode) }
    }

    val onNewNoteClick: () -> Unit = remember(viewModel, context) {
        { viewModel.promptNewNote(context) }
    }

    val onSyncFinished: (String) -> Unit = remember(scope, snackbarHostState) {
        { message ->
            scope.launch { snackbarHostState.showSnackbar(message) }
        }
    }

    fun startNewNote() {
        val intent = Intent(context, CanvasActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val options = ActivityOptionsCompat.makeCustomAnimation(context, 0, 0).toBundle()
        context.startActivity(intent, options)
        val activity = context as? android.app.Activity
        if (activity != null) {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                activity.overrideActivityTransition(android.app.Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        }
    }

    // Dynamic greeting
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> context.getString(dev.ilamparithi.aournalpp.R.string.greeting_morning)
            in 12..16 -> context.getString(dev.ilamparithi.aournalpp.R.string.greeting_afternoon)
            in 17..21 -> context.getString(dev.ilamparithi.aournalpp.R.string.greeting_evening)
            else -> context.getString(dev.ilamparithi.aournalpp.R.string.greeting_welcome_back)
        }
    }

    // Dynamic fun subhero phrase
    val funSubhero = remember(uiState.rawRecentNotes.size, uiState.totalNotesCount) {
        when {
            uiState.totalNotesCount == 0 -> "✨ Ready to sketch your first idea?"
            uiState.rawRecentNotes.size == 1 -> "✨ 1 note active • Ideas ready to flow"
            else -> "✨ ${uiState.rawRecentNotes.size} notes in studio • Ideas ready to flow"
        }
    }

    val reduceAnimations = dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences.current.reduceAnimations

    val configuration = LocalConfiguration.current
    val isWideOrLandscape = configuration.screenWidthDp >= 600 || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                HomeTopAppBar(
                    isWideOrLandscape = isWideOrLandscape,
                    onSyncFinished = onSyncFinished,
                    onOpenActiveTransfers = onOpenActiveTransfers
                )
            }
        ) { innerPadding ->
            HomeRefreshContainer(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val homeViewModeOptions = remember {
                    listOf(
                        ViewModeOption(
                            mode = "EXPRESSIVE",
                            labelRes = dev.ilamparithi.aournalpp.R.string.home_view_mode_collage,
                            icon = Icons.Default.AutoAwesome
                        ),
                        ViewModeOption(
                            mode = "NORMAL",
                            labelRes = dev.ilamparithi.aournalpp.R.string.home_view_mode_grid,
                            icon = Icons.Default.GridView
                        )
                    )
                }
                val galleryPinnedRows = remember(uiState.recentNotes, uiState.viewMode) {
                    if (uiState.viewMode == "NORMAL") uiState.recentNotes.filter { it.isPinned }.chunked(2) else emptyList()
                }
                val galleryRegularRows = remember(uiState.recentNotes, uiState.viewMode) {
                    if (uiState.viewMode == "NORMAL") uiState.recentNotes.filter { !it.isPinned }.chunked(2) else emptyList()
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Dynamic Hero Header & Stats
                    item(key = "home_header", contentType = "header") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface,
                                letterSpacing = (-0.5).sp,
                                modifier = Modifier.a11yHeading()
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = funSubhero,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Expressive Stats Row
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            androidx.compose.ui.res.pluralStringResource(
                                                dev.ilamparithi.aournalpp.R.plurals.home_stat_notes_count,
                                                uiState.totalNotesCount,
                                                uiState.totalNotesCount
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Folder,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.tertiary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            androidx.compose.ui.res.pluralStringResource(
                                                dev.ilamparithi.aournalpp.R.plurals.home_stat_folders_count,
                                                uiState.totalFoldersCount,
                                                uiState.totalFoldersCount
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Enlarged "Continue where you left off" Section
                    val continueNote = uiState.continueNote
                    if (continueNote != null) {
                        item(key = "home_hero", contentType = "hero") {
                            EnlargedContinueHeroSection(
                                note = continueNote,
                                pdfExportManager = pdfExportManager,
                                showLastPage = showLastPage,
                                onResume = onNoteClick
                            )
                        }
                    }

                    // 3. Recent Notes Header & Controls
                    item(key = "home_recent_header", contentType = "recent_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (isWideOrLandscape) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.a11yHeading()
                                    ) {
                                        Icon(
                                            Icons.Default.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_title_recent_notes),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        NoteFileTypeFilterRow(
                                            enabledFileTypes = uiState.enabledFileTypes,
                                            onToggleFileType = onToggleFileType
                                        )

                                        ViewModeCycleButton(
                                            currentMode = uiState.viewMode,
                                            options = homeViewModeOptions,
                                            onModeSelected = onViewModeSelected
                                        )

                                        TextButton(onClick = onNavigateToFiles) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.tab_files), fontWeight = FontWeight.Bold)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_title_recent_notes),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Black
                                        )
                                    }

                                    TextButton(onClick = onNavigateToFiles) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.tab_files), fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ViewModeCycleButton(
                                        currentMode = uiState.viewMode,
                                        options = homeViewModeOptions,
                                        onModeSelected = onViewModeSelected
                                    )

                                    NoteFileTypeFilterRow(
                                        enabledFileTypes = uiState.enabledFileTypes,
                                        onToggleFileType = onToggleFileType
                                    )
                                }
                            }
                        }
                    }

                    // 4. Studio Notes Content (Viewport-culled Collage or Row-recycled Gallery)
                    if (uiState.recentNotes.isEmpty()) {
                        item(key = "home_empty", contentType = "empty") {
                            CreativeEmptyCollageState(onNewNoteClick = onNewNoteClick)
                        }
                    } else if (uiState.viewMode == "EXPRESSIVE") {
                        item(key = "home_collage", contentType = "collage") {
                            OrganicCollageView(
                                notes = uiState.recentNotes,
                                pdfExportManager = pdfExportManager,
                                onNoteClick = onNoteClick,
                                onNewNoteClick = onNewNoteClick,
                                refreshSeed = uiState.refreshSeed,
                                onOpenAs = onOpenAs,
                                onTogglePin = onTogglePin,
                                onShareExport = onShareExport,
                                onRename = onRename,
                                onDuplicate = onDuplicate,
                                onDelete = onDelete,
                                showLastPage = showLastPage,
                                actionLabels = noteActionLabels,
                                lazyListState = listState,
                                lazyItemKey = "home_collage"
                            )
                        }
                    } else {
                        normalHomeGalleryItems(
                            pinnedRows = galleryPinnedRows,
                            regularRows = galleryRegularRows,
                            pdfExportManager = pdfExportManager,
                            onNoteClick = onNoteClick,
                            onOpenAs = onOpenAs,
                            onTogglePin = onTogglePin,
                            onShareExport = onShareExport,
                            onRename = onRename,
                            onDuplicate = onDuplicate,
                            onDelete = onDelete,
                            showLastPage = showLastPage,
                            actionLabels = noteActionLabels
                        )
                    }

                    item(key = "home_bottom_spacer", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }

        // 4. Expressive Speed Dial Floating Action Menu (Bottom Right, isolated state read)
        HomeFabOverlay(
            viewModel = viewModel,
            onCreateFolderClick = {
                viewModel.setDialogState(HomeDialogState.CreateFolder)
            },
            onOpenFileClick = {
                importFileLauncher.launch(arrayOf("*/*", "application/pdf", "application/x-xopp", "application/x-xoj", "application/octet-stream"))
            },
            onCreateNoteClick = onNewNoteClick,
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }

    HomeDialogHostLayer(
        viewModel = viewModel,
        pdfExportManager = pdfExportManager,
        snackbarHostState = snackbarHostState,
        localView = localView,
        singleSaveLauncher = singleSaveLauncher,
        onSavePendingExport = { pendingSingleExport = it },
        onStartNewNote = { startNewNote() },
        onDirectOpen = handleNoteOpen
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeRefreshContainer(
    viewModel: HomeViewModel,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val pullRefreshState = rememberPullToRefreshState()
    val onRefresh = remember(viewModel) { { viewModel.refresh() } }
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullRefreshState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                color = MaterialTheme.colorScheme.primary
            )
        },
        modifier = modifier
    ) {
        content()
    }
}

@Composable
private fun HomeFabOverlay(
    viewModel: HomeViewModel,
    onCreateFolderClick: () -> Unit,
    onOpenFileClick: () -> Unit,
    onCreateNoteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFabExpanded by viewModel.isFabExpanded.collectAsStateWithLifecycle()
    val onExpandedChange: (Boolean) -> Unit = remember(viewModel) { { viewModel.setFabExpanded(it) } }
    HomeFloatingActionMenu(
        isExpanded = isFabExpanded,
        onExpandedChange = onExpandedChange,
        onCreateFolderClick = onCreateFolderClick,
        onOpenFileClick = onOpenFileClick,
        onCreateNoteClick = onCreateNoteClick,
        modifier = modifier
    )
}

@Composable
private fun HomeDialogHostLayer(
    viewModel: HomeViewModel,
    pdfExportManager: PdfExportManager,
    snackbarHostState: SnackbarHostState,
    localView: View,
    singleSaveLauncher: ActivityResultLauncher<String>,
    onSavePendingExport: (PendingSingleExport) -> Unit,
    onStartNewNote: () -> Unit,
    onDirectOpen: (File) -> Unit
) {
    val dialogState by viewModel.dialogState.collectAsStateWithLifecycle()
    HomeDialogHost(
        dialogState = dialogState,
        viewModel = viewModel,
        pdfExportManager = pdfExportManager,
        snackbarHostState = snackbarHostState,
        localView = localView,
        singleSaveLauncher = singleSaveLauncher,
        onSavePendingExport = onSavePendingExport,
        onStartNewNote = onStartNewNote,
        onDirectOpen = onDirectOpen
    )
}

@Composable
private fun HomeDialogHost(
    dialogState: HomeDialogState,
    viewModel: HomeViewModel,
    pdfExportManager: PdfExportManager,
    snackbarHostState: SnackbarHostState,
    localView: View,
    singleSaveLauncher: ActivityResultLauncher<String>,
    onSavePendingExport: (PendingSingleExport) -> Unit,
    onStartNewNote: () -> Unit,
    onDirectOpen: (File) -> Unit
) {
    val context = LocalContext.current
    val generalPrefs = remember(context) { AppPreferences.getGeneralPrefs(context) }
    val scope = rememberCoroutineScope()

    when (dialogState) {
        HomeDialogState.None -> Unit

        HomeDialogState.CreateFolder -> {
            CreateFolderDialog(
                title = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.dialog_new_folder_title),
                confirmButtonLabel = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.dialog_create_button),
                onDismiss = { viewModel.dismissDialog() },
                onCreate = { name, colorHex, iconEmoji, iconType ->
                    viewModel.dismissDialog()
                    viewModel.createFolder(name, colorHex, iconEmoji, iconType) { res ->
                        if (res.isSuccess) {
                            scope.launch { snackbarHostState.showSnackbar("Created folder \"$name\"") }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Failed to create folder: ${res.exceptionOrNull()?.message}") }
                        }
                    }
                }
            )
        }

        is HomeDialogState.NewNote -> {
            var allFolders by remember(dialogState) { mutableStateOf(dialogState.folders) }
            SaveAsNoteDialog(
                title = "New Note",
                subtitle = "Choose a name and destination folder for your new note.",
                icon = Icons.Default.Edit,
                initialName = dialogState.defaultName,
                initialFolder = viewModel.repository.getRootNotesDirectory(),
                availableFolders = allFolders,
                rootFolder = viewModel.repository.getRootNotesDirectory(),
                confirmButtonLabel = "Create & Open",
                onDismiss = { viewModel.dismissDialog() },
                onSkip = {
                    viewModel.dismissDialog()
                    onStartNewNote()
                },
                onSave = { name, targetFolder ->
                    viewModel.dismissDialog()
                    viewModel.createBlankNote(name, targetFolder) { result ->
                        if (result.isSuccess) {
                            val file = result.getOrThrow()
                            NoteOpenManager.openInCanvas(
                                context = context,
                                file = file,
                                repository = viewModel.repository,
                                localView = localView
                            )
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "Failed to create note: ${result.exceptionOrNull()?.message}"
                                )
                            }
                        }
                    }
                },
                onCreateFolder = { name, colorHex, iconEmoji, iconType ->
                    val result = viewModel.repository.createFolder(
                        parentDir = viewModel.repository.getRootNotesDirectory(),
                        name = name,
                        colorHex = colorHex,
                        iconEmoji = iconEmoji,
                        iconType = iconType
                    )
                    if (result.isSuccess) {
                        val newFolder = result.getOrThrow()
                        allFolders = allFolders + dev.ilamparithi.aournalpp.model.FolderItem(
                            file = newFolder,
                            name = newFolder.name,
                            colorHex = colorHex,
                            iconEmoji = iconEmoji,
                            iconType = iconType,
                            isEmergencyFolder = false
                        )
                        viewModel.loadHomeData(force = true)
                    }
                    result
                }
            )
        }

        HomeDialogState.AutoloadOverride -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissAutoloadOverride() },
                properties = AppDialogDefaults.Properties,
                modifier = Modifier.promptWidth(),
                icon = {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text("Startup Preference Overridden", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(
                        "In Xournal++ Preferences > Load/Save, \"Enable autoloading of most recent file on application startup\" was detected and has been cleared to \"false\".\n\n" +
                        "This setting conflicts with Aournal++'s \"Continue where you left off\" workspace control. You can continue launching recent notes directly from your Home Screen."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { viewModel.dismissAutoloadOverride() }
                    ) {
                        Text("Understood")
                    }
                }
            )
        }

        is HomeDialogState.AutosavePrompt -> {
            val note = dialogState.note
            val autoInfo = note.autosaveInfo
            if (autoInfo != null) {
                AutosaveResolutionDialog(
                    note = note,
                    autosaveInfo = autoInfo,
                    onDismiss = { viewModel.dismissDialog() },
                    onReplaceWithAutosave = {
                        val target = viewModel.replaceWithAutosave(note)
                        viewModel.dismissDialog()
                        onDirectOpen(target)
                    },
                    onKeepBoth = {
                        viewModel.setDialogState(HomeDialogState.SaveAutosavePrompt(note))
                    },
                    onKeepExisting = {
                        val target = viewModel.discardAutosave(note)
                        viewModel.dismissDialog()
                        onDirectOpen(target)
                    }
                )
            }
        }

        is HomeDialogState.SaveAutosavePrompt -> {
            val note = dialogState.note
            val autoInfo = note.autosaveInfo
            if (autoInfo != null) {
                val allAvailableFolders by produceState<List<FolderItem>>(emptyList(), note) {
                    value = viewModel.repository.getAllFolders()
                }

                SaveAsNoteDialog(
                    title = "Save Autosave as Note",
                    subtitle = "Save a separate copy of the autosaved version with your chosen name and folder.",
                    icon = Icons.Default.Description,
                    initialName = "${note.title} (Autosave)",
                    initialFolder = note.file.parentFile ?: viewModel.repository.getRootNotesDirectory(),
                    availableFolders = allAvailableFolders,
                    rootFolder = viewModel.repository.getRootNotesDirectory(),
                    onDismiss = { viewModel.dismissDialog() },
                    onSave = { name, targetFolder ->
                        val savedFile = viewModel.saveAutosaveAsNote(autoInfo, name, targetFolder)
                        viewModel.dismissDialog()
                        onDirectOpen(note.file)
                        scope.launch {
                            snackbarHostState.showSnackbar("Saved autosave copy as \"${savedFile.name}\"")
                        }
                    },
                    onCreateFolder = { name, colorHex, iconEmoji, iconType ->
                        val result = viewModel.repository.createFolder(
                            parentDir = viewModel.repository.getRootNotesDirectory(),
                            name = name,
                            colorHex = colorHex,
                            iconEmoji = iconEmoji,
                            iconType = iconType
                        )
                        if (result.isSuccess) {
                            viewModel.loadHomeData(force = true)
                        }
                        result
                    }
                )
            }
        }

        is HomeDialogState.NoteAction -> {
            val file = dialogState.file
            NoteOpenActionDialog(
                file = file,
                onDismiss = { viewModel.dismissDialog() },
                onViewAsPdf = {
                    viewModel.dismissDialog()
                    NoteOpenManager.openAsPdf(
                        context = context,
                        file = file,
                        pdfExportManager = pdfExportManager,
                        scope = scope,
                        repository = viewModel.repository,
                        onConvertingState = { isConverting ->
                            if (isConverting) {
                                viewModel.setDialogState(
                                    HomeDialogState.PdfConverting("Rendering PDF for \"${file.nameWithoutExtension}\"...")
                                )
                            } else {
                                viewModel.dismissDialog()
                            }
                        },
                        onError = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err) }
                        }
                    )
                },
                onEditInCanvas = {
                    viewModel.dismissDialog()
                    NoteOpenManager.openInCanvasWithActiveCheck(
                        context = context,
                        file = file,
                        repository = viewModel.repository,
                        localView = localView,
                        onActiveSessionFound = { _, activeMatch ->
                            viewModel.setDialogState(HomeDialogState.ActiveSessionPrompt(file, activeMatch))
                        }
                    )
                }
            )
        }

        is HomeDialogState.ActiveSessionPrompt -> {
            val file = dialogState.file
            val match = dialogState.match
            val pendingNote = dialogState.pendingNote
            ActiveNoteOpenPromptDialog(
                file = file,
                activeMatch = match,
                onDismiss = { viewModel.dismissDialog() },
                onViewExistingWindow = {
                    viewModel.dismissDialog()
                    NoteOpenManager.viewExistingWindow(context, match.windowId)
                },
                onOpenInNewWindow = {
                    viewModel.dismissDialog()
                    if (pendingNote?.autosaveInfo != null) {
                        viewModel.setDialogState(HomeDialogState.AutosavePrompt(pendingNote))
                    } else {
                        NoteOpenManager.openInCanvas(
                            context = context,
                            file = file,
                            repository = viewModel.repository,
                            localView = localView
                        )
                    }
                }
            )
        }

        is HomeDialogState.ActiveNoteBlocked -> {
            ActiveNoteBlockedDialog(
                file = dialogState.file,
                activeMatch = dialogState.match,
                operation = dialogState.operation,
                onDismiss = { viewModel.dismissDialog() },
                onViewExistingWindow = {
                    viewModel.dismissDialog()
                    NoteOpenManager.viewExistingWindow(context, dialogState.match.windowId)
                }
            )
        }

        is HomeDialogState.PdfConverting -> {
            PdfConversionProgressDialog(message = dialogState.message)
        }

        is HomeDialogState.RenameNote -> {
            val note = dialogState.note
            var renameInputText by remember(note) { mutableStateOf(note.file.nameWithoutExtension) }
            AlertDialog(
                onDismissRequest = { viewModel.dismissDialog() },
                properties = AppDialogDefaults.Properties,
                modifier = Modifier.promptWidth(),
                icon = {
                    Icon(
                        Icons.Default.DriveFileRenameOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text(
                        androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.dialog_rename_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = renameInputText,
                            onValueChange = { renameInputText = it },
                            label = { Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.dialog_note_name_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                autoCorrectEnabled = true,
                                imeAction = ImeAction.Done
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.dismissDialog()
                        if (renameInputText.isNotBlank()) {
                            viewModel.renameNote(note, renameInputText) { result ->
                                if (result.isSuccess) {
                                    scope.launch { snackbarHostState.showSnackbar("Renamed to \"${renameInputText.trim()}\"") }
                                } else {
                                    scope.launch { snackbarHostState.showSnackbar("Failed to rename: ${result.exceptionOrNull()?.message}") }
                                }
                            }
                        }
                    }) {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_rename))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissDialog() }) {
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.action_cancel))
                    }
                }
            )
        }

        is HomeDialogState.DeleteNote -> {
            val note = dialogState.note
            DeleteNoteDialog(
                note = note,
                isViewingTrash = false,
                onDismiss = { viewModel.dismissDialog() },
                onConfirmDelete = { doNotAskAgain ->
                    viewModel.dismissDialog()
                    if (doNotAskAgain) {
                        generalPrefs.edit().putBoolean(AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH, false).apply()
                        AppPreferences.notifyChanged(context, AppPreferences.PREF_CONFIRM_MOVE_TO_TRASH)
                    }
                    viewModel.deleteNote(note) { result ->
                        if (result.isSuccess) {
                            scope.launch {
                                val action = snackbarHostState.showSnackbar(
                                    message = "Moved \"${note.title}\" to Trash",
                                    actionLabel = "Undo",
                                    duration = androidx.compose.material3.SnackbarDuration.Short
                                )
                                if (action == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                    viewModel.restoreFromTrash(note)
                                }
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Failed to delete: ${result.exceptionOrNull()?.message}") }
                        }
                    }
                }
            )
        }

        is HomeDialogState.ShareExport -> {
            val note = dialogState.note
            val defaultName = remember(note.file.path) {
                note.file.nameWithoutExtension
            }
            SingleShareExportDialog(
                note = note,
                initialName = defaultName,
                onDismiss = { viewModel.dismissDialog() },
                onSave = { sanitizedName, format ->
                    viewModel.dismissDialog()
                    onSavePendingExport(PendingSingleExport(note, format, sanitizedName))
                    val ext = if (format == dev.ilamparithi.aournalpp.data.DocumentRepository.ShareExportFormat.PDF) "pdf" else "xopp"
                    singleSaveLauncher.launch("$sanitizedName.$ext")
                },
                onShare = { sanitizedName, format ->
                    viewModel.setDialogState(HomeDialogState.PdfConverting("Preparing to share \"$sanitizedName\"..."))
                    scope.launch {
                        val result = viewModel.repository.shareUnifiedDocuments(
                            context = context,
                            docs = listOf(note),
                            format = format,
                            customNameForSingle = sanitizedName,
                            pdfExportManager = pdfExportManager
                        )
                        viewModel.dismissDialog()
                        if (result.isFailure) {
                            snackbarHostState.showSnackbar("Failed to share: ${result.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }
    }
}



/**
 * Enlarged "Continue where you left off" Hero Section
 */
@Composable
private fun EnlargedContinueHeroSection(
    note: NoteDocument,
    pdfExportManager: PdfExportManager,
    showLastPage: Boolean,
    onResume: (NoteDocument) -> Unit
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val handleResume = remember(note, onResume) { { onResume(note) } }

    val cardScale by appAnimateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "heroScale"
    )

    val thumbnailImage by produceState<ImageBitmap?>(
        initialValue = ThumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs, highQuality = false, lastPage = showLastPage),
        key1 = "${note.path}_${note.lastModifiedMs}_$showLastPage"
    ) {
        val cached = ThumbnailManager.getCachedThumbnail(note.file, note.lastModifiedMs, highQuality = false, lastPage = showLastPage)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = ThumbnailManager.getOrCreateThumbnailBitmap(
            context = context,
            noteFile = note.file,
            pdfExportManager = pdfExportManager,
            lastModifiedMs = note.lastModifiedMs,
            highQuality = false,
            lastPage = showLastPage
        )
    }
    val thumbnailFile = remember(thumbnailImage, showLastPage) {
        ThumbnailManager.getCachedThumbnailFile(note.file, note.lastModifiedMs, highQuality = false, lastPage = showLastPage)
    }

    dev.ilamparithi.aournalpp.ui.theme.FolderAccentTheme(
        colorHex = note.folderColorHex
    ) {
        val heroFolderAccent = MaterialTheme.colorScheme.primary
        val isHeroFolderThemed = dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current

        val resumeActionLabel = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_hero_resume_action)
        val a11yHeroDescription = remember(note) {
            AccessibilityUtils.buildNoteCardA11yDescription(
                title = note.title,
                fileType = note.fileType,
                folderName = note.folder,
                lastModified = note.fuzzyLastModified,
                isPinned = note.isPinned
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .scale(cardScale)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    this.contentDescription = a11yHeroDescription
                    customActions = listOf(
                        CustomAccessibilityAction(resumeActionLabel) {
                            handleResume()
                            true
                        }
                    )
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = handleResume
                ),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isHeroFolderThemed) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
                } else {
                    heroFolderAccent.copy(alpha = 0.14f)
                        .compositeOver(MaterialTheme.colorScheme.surface)
                }
            ),
            border = BorderStroke(1.dp, heroFolderAccent.copy(alpha = 0.35f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Large Thumbnail preview
            Box(
                modifier = Modifier
                    .size(130.dp, 155.dp)
                    .shadow(elevation = 4.dp, shape = RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .floatingPreviewLongPress(
                        note = note,
                        thumbnailFile = thumbnailFile,
                        folderColor = heroFolderAccent,
                        initialCornerRadiusDp = 20f,
                        onClick = handleResume
                    )
            ) {
                if (thumbnailImage != null) {
                    Image(
                        bitmap = thumbnailImage!!,
                        contentDescription = note.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (note.fileType == NoteFileType.PDF) Icons.Default.PictureAsPdf else Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = heroFolderAccent.copy(alpha = 0.7f)
                        )
                    }
                }

                // Format pill badge
                FileTypePill(
                    fileType = note.fileType,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                )
            }

            // Info & Expanded Resume Button
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_hero_continue_header),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = heroFolderAccent,
                    letterSpacing = 1.2.sp
                )

                InteractiveMarqueeText(
                    text = note.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.fillMaxWidth()
                )

                val folderDisplayName = if (note.folder.isBlank() || note.folder == "Notes Home") "Notes Home" else "In ${note.folder}"
                val openedText = note.fuzzyLastOpened?.let { "Opened $it" }
                val modifiedText = "Modified ${note.fuzzyLastModified}"
                val metadataSubtitle = if (openedText != null) {
                    "$folderDisplayName • $openedText • $modifiedText"
                } else {
                    "$folderDisplayName • $modifiedText"
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.folder.isBlank() || note.folder == "Notes Home") {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = null,
                            tint = heroFolderAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        if (!note.folderIconEmoji.isNullOrBlank()) {
                            Text(
                                text = note.folderIconEmoji,
                                fontSize = 14.sp
                            )
                        } else if (note.folderIconType == "emergency" || note.folder.equals("Emergency Saves", ignoreCase = true)) {
                            Icon(
                                imageVector = Icons.Default.Emergency,
                                contentDescription = null,
                                tint = heroFolderAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = heroFolderAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    InteractiveMarqueeText(
                        text = metadataSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                val resumeBtnTextColor = MaterialTheme.colorScheme.onPrimary

                Button(
                    onClick = handleResume,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = heroFolderAccent,
                        contentColor = resumeBtnTextColor
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.height(42.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp), tint = resumeBtnTextColor)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_hero_resume_action), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = resumeBtnTextColor)
                    }
                }
            }
        }
    }
    }
}

/**
 * Normal Gallery View for Home Screen (with Pinned section on top and folder palette detail pills).
 */
/**
 * Emits Home Gallery Mode sections as individual lazy rows so off-screen cards are recycled.
 */
private fun LazyListScope.normalHomeGalleryItems(
    pinnedRows: List<List<NoteDocument>>,
    regularRows: List<List<NoteDocument>>,
    pdfExportManager: PdfExportManager,
    onNoteClick: (NoteDocument) -> Unit,
    onOpenAs: ((NoteDocument) -> Unit)? = null,
    onTogglePin: ((NoteDocument) -> Unit)? = null,
    onShareExport: ((NoteDocument) -> Unit)? = null,
    onExportPdf: ((NoteDocument) -> Unit)? = null,
    onSharePdf: ((NoteDocument) -> Unit)? = null,
    onShareXopp: ((NoteDocument) -> Unit)? = null,
    onRename: ((NoteDocument) -> Unit)? = null,
    onDuplicate: ((NoteDocument) -> Unit)? = null,
    onDelete: ((NoteDocument) -> Unit)? = null,
    showLastPage: Boolean? = null,
    actionLabels: NoteActionLabels
) {
    if (pinnedRows.isNotEmpty()) {
        item(key = "home_pinned_header", contentType = "section_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.a11yHeading()
            ) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_section_pinned),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        items(
            items = pinnedRows,
            key = { row -> "pinned_${row.joinToString("|") { it.path }}" },
            contentType = { "gallery_row" }
        ) { rowNotes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowNotes.forEach { note ->
                    androidx.compose.runtime.key(note.path) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(240.dp)
                        ) {
                            CollageCardView(
                                note = note,
                                shape = RoundedCornerShape(18.dp),
                                pdfExportManager = pdfExportManager,
                                onNoteClick = onNoteClick,
                                onOpenAs = onOpenAs,
                                onTogglePin = onTogglePin,
                                onShareExport = onShareExport,
                                onExportPdf = onExportPdf,
                                onSharePdf = onSharePdf,
                                onShareXopp = onShareXopp,
                                onRename = onRename,
                                onDuplicate = onDuplicate,
                                onDelete = onDelete,
                                showLastPage = showLastPage,
                                actionLabels = actionLabels
                            )
                        }
                    }
                }
                if (rowNotes.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (regularRows.isNotEmpty()) {
        if (pinnedRows.isNotEmpty()) {
            item(key = "home_recent_section_header", contentType = "section_header") {
                Text(
                    androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.home_section_recent),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        items(
            items = regularRows,
            key = { row -> "recent_${row.joinToString("|") { it.path }}" },
            contentType = { "gallery_row" }
        ) { rowNotes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowNotes.forEach { note ->
                    androidx.compose.runtime.key(note.path) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(230.dp)
                        ) {
                            CollageCardView(
                                note = note,
                                shape = RoundedCornerShape(16.dp),
                                pdfExportManager = pdfExportManager,
                                onNoteClick = onNoteClick,
                                onOpenAs = onOpenAs,
                                onTogglePin = onTogglePin,
                                onShareExport = onShareExport,
                                onExportPdf = onExportPdf,
                                onSharePdf = onSharePdf,
                                onShareXopp = onShareXopp,
                                onRename = onRename,
                                onDuplicate = onDuplicate,
                                onDelete = onDelete,
                                showLastPage = showLastPage,
                                actionLabels = actionLabels
                            )
                        }
                    }
                }
                if (rowNotes.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}


