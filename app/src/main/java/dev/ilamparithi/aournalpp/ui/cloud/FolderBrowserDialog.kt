package dev.ilamparithi.aournalpp.ui.cloud

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.model.ServiceConfig
import dev.ilamparithi.aournalpp.backup.model.StorageProviderType
import dev.ilamparithi.aournalpp.backup.provider.StorageProviderFactory
import dev.ilamparithi.aournalpp.data.AppPreferences
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.model.FolderItem
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.AppDialogDefaults
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.PredictiveBackContainer
import dev.ilamparithi.aournalpp.ui.common.AppIconButton
import dev.ilamparithi.aournalpp.ui.hub.ExpressiveNoteCard
import dev.ilamparithi.aournalpp.ui.hub.FolderBreadcrumbsBar
import dev.ilamparithi.aournalpp.ui.hub.FolderCard
import dev.ilamparithi.aournalpp.ui.promptWidth
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.utils.ThumbnailManager
import dev.ilamparithi.aournalpp.utils.a11yHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class FolderBrowserMode {
    LOCAL,
    REMOTE
}

data class BrowserFolderItem(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean = true,
    val colorHex: String? = null,
    val iconEmoji: String? = null,
    val iconType: String? = null,
    val isEmergencyFolder: Boolean = false,
    val isPinned: Boolean = false,
    val fileCount: Int = 0,
    val sizeFormatted: String? = null,
    val lastModifiedFormatted: String? = null,
    val extension: String = ""
)

private fun decodeUrlSafe(value: String): String {
    return try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolderBrowserDialog(
    mode: FolderBrowserMode,
    title: String = if (mode == FolderBrowserMode.LOCAL) "Select Local Folder" else "Select Remote Folder",
    subtitle: String? = null,
    itemBeingCopiedName: String? = null,
    initialPath: String = "",
    rootDirectory: File? = null, // Used for LOCAL mode
    serviceConfig: ServiceConfig? = null, // Used for REMOTE mode
    pdfExportManager: PdfExportManager? = null,
    showCopyMoveActions: Boolean = false,
    onFolderSelected: ((String) -> Unit)? = null,
    onFileSelected: ((String) -> Unit)? = null,
    onCopyAction: ((String) -> Unit)? = null,
    onMoveAction: ((String) -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val localRoot = remember(rootDirectory) { rootDirectory ?: File("/sdcard") }
    val prefs = remember { AppPreferences.getGeneral(context) }
    var isGridView by remember { mutableStateOf(prefs.getBoolean("pref_is_grid_view", true)) }

    val effectivePdfExportManager: PdfExportManager = remember(pdfExportManager) {
        pdfExportManager ?: run {
            val repo = DocumentRepository.getInstance(context)
            val env = repo.getLinuxEnvironment()
            PdfExportManager(env, ProcessSupervisor(env))
        }
    }

    val resolvedItemName: String? = remember(itemBeingCopiedName, subtitle) {
        if (!itemBeingCopiedName.isNullOrBlank()) {
            itemBeingCopiedName
        } else {
            subtitle?.substringAfter("Copy or move \"", "")?.substringBeforeLast("\"", "")?.takeIf { it.isNotBlank() }
                ?: subtitle?.substringAfter("Copy \"", "")?.substringBeforeLast("\"", "")?.takeIf { it.isNotBlank() }
                ?: subtitle?.substringAfter("Move \"", "")?.substringBeforeLast("\"", "")?.takeIf { it.isNotBlank() }
        }
    }

    fun toggleGridView() {
        val updated = !isGridView
        isGridView = updated
        prefs.edit().putBoolean("pref_is_grid_view", updated).apply()
    }

    // Normalize initial relative path
    val normalizedInitial = remember(initialPath, mode, localRoot) {
        val raw = initialPath.trim().trimEnd('/')
        if (mode == FolderBrowserMode.LOCAL) {
            if (raw.startsWith(localRoot.absolutePath)) {
                raw.removePrefix(localRoot.absolutePath).trim('/')
            } else {
                ""
            }
        } else {
            raw.trim('/')
        }
    }

    var currentRelativePath by remember { mutableStateOf(normalizedInitial) }

    // Content state for local mode
    var localFolders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var localNotes by remember { mutableStateOf<List<NoteDocument>>(emptyList()) }
    val localFolderCache = remember { mutableStateMapOf<String, Pair<List<FolderItem>, List<NoteDocument>>>() }

    // Content state for remote mode
    var remoteFolders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var remoteFiles by remember { mutableStateOf<List<BrowserFolderItem>>(emptyList()) }
    val remoteFolderCache = remember { mutableStateMapOf<String, Pair<List<FolderItem>, List<BrowserFolderItem>>>() }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    val pullRefreshState = rememberPullToRefreshState()

    fun loadFolders(relPath: String) {
        isLoading = true
        errorMessage = null
        coroutineScope.launch {
            try {
                if (mode == FolderBrowserMode.LOCAL) {
                    val targetDir = if (relPath.isEmpty()) localRoot else File(localRoot, relPath)
                    if (targetDir.exists() && targetDir.isDirectory) {
                        val repository = DocumentRepository.getInstance(context)
                        val (scannedFolders, scannedNotes) = withContext(Dispatchers.IO) {
                            repository.scanDirectory(targetDir)
                        }
                        localFolderCache[relPath] = Pair(scannedFolders, scannedNotes)
                        localFolders = scannedFolders
                        localNotes = scannedNotes
                        if (scannedNotes.isNotEmpty()) {
                            ThumbnailManager.prefetchThumbnails(context, scannedNotes, effectivePdfExportManager, this)
                        }
                    } else {
                        localFolderCache[relPath] = Pair(emptyList(), emptyList())
                        localFolders = emptyList()
                        localNotes = emptyList()
                    }
                } else {
                    if (serviceConfig == null) {
                        errorMessage = "No cloud service configured"
                        remoteFolders = emptyList()
                        remoteFiles = emptyList()
                    } else {
                        val provider = StorageProviderFactory.createProvider(serviceConfig)
                        val listResult = provider.listFiles(relPath)
                        provider.disconnect()
                        if (listResult.isSuccess) {
                            val entries = listResult.getOrNull() ?: emptyList()
                            val mappedDirs = entries.filter { it.isDirectory }.map {
                                val decodedRemotePath = decodeUrlSafe(it.remotePath)
                                val rawName = File(decodedRemotePath).name.ifBlank { decodedRemotePath }
                                val decodedName = decodeUrlSafe(rawName)
                                val cleanFullPath = if (it.remotePath.startsWith(relPath) && relPath.isNotEmpty()) {
                                    it.remotePath.trim('/')
                                } else if (relPath.isEmpty()) {
                                    rawName
                                } else {
                                    "$relPath/$rawName"
                                }
                                FolderItem(
                                    file = File(cleanFullPath),
                                    name = decodedName,
                                    itemCount = 0,
                                    isPinned = false
                                )
                            }.sortedBy { it.name.lowercase() }

                            val mappedFiles = entries.filter { !it.isDirectory }.map {
                                val decodedRemotePath = decodeUrlSafe(it.remotePath)
                                val rawName = File(decodedRemotePath).name.ifBlank { decodedRemotePath }
                                val decodedName = decodeUrlSafe(rawName)
                                val cleanFullPath = if (it.remotePath.startsWith(relPath) && relPath.isNotEmpty()) {
                                    it.remotePath.trim('/')
                                } else if (relPath.isEmpty()) {
                                    rawName
                                } else {
                                    "$relPath/$rawName"
                                }
                                BrowserFolderItem(
                                    name = decodedName,
                                    fullPath = cleanFullPath,
                                    isDirectory = false,
                                    extension = File(decodedName).extension.lowercase()
                                )
                            }.sortedBy { it.name.lowercase() }

                            remoteFolderCache[relPath] = Pair(mappedDirs, mappedFiles)
                            remoteFolders = mappedDirs
                            remoteFiles = mappedFiles
                        } else {
                            errorMessage = listResult.exceptionOrNull()?.message ?: "Failed to list remote folders"
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                errorMessage = e.message ?: "Failed to load directory"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(currentRelativePath) {
        loadFolders(currentRelativePath)
    }

    fun navigateUp() {
        if (currentRelativePath.isNotEmpty()) {
            val parentPath = if (currentRelativePath.contains('/')) {
                currentRelativePath.substringBeforeLast('/')
            } else {
                ""
            }
            currentRelativePath = parentPath
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            AppDialogDefaults.makeDialogFullscreenEdgeToEdge(view)
            onDispose {}
        }

        // Breadcrumbs segments
        val rootLabel = if (mode == FolderBrowserMode.LOCAL) (localRoot.name.ifBlank { "Notes" }) else "Cloud Root"
        val pathSegments = remember(currentRelativePath, rootLabel) {
            if (currentRelativePath.isEmpty()) listOf(rootLabel)
            else listOf(rootLabel) + currentRelativePath.split('/').filter { it.isNotEmpty() }
        }

        val dialogAxisOffsetPx = M3Transitions.rememberSharedAxisOffsetPx()
        PredictiveBackContainer(
            enabled = true,
            onBack = {
                if (currentRelativePath.isNotEmpty()) {
                    navigateUp()
                } else {
                    onDismissRequest()
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    title = {
                        if (currentRelativePath.isNotEmpty()) {
                            FolderBreadcrumbsBar(
                                pathSegments = pathSegments,
                                onSegmentClick = { index ->
                                    if (index == 0) {
                                        currentRelativePath = ""
                                    } else {
                                        val targetSegments = pathSegments.subList(1, index + 1)
                                        currentRelativePath = targetSegments.joinToString("/")
                                    }
                                },
                                onBackClick = { navigateUp() },
                                enabled = true,
                                showBackButton = false,
                                backgroundColor = Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Column {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.a11yHeading()
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        if (currentRelativePath.isNotEmpty()) {
                            val backLabel = stringResource(R.string.action_back)
                            AppIconButton(
                                onClick = { navigateUp() },
                                tooltip = backLabel
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = backLabel
                                )
                            }
                        } else {
                            val cancelLabel = stringResource(R.string.action_cancel)
                            AppIconButton(
                                onClick = onDismissRequest,
                                tooltip = cancelLabel
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = cancelLabel
                                )
                            }
                        }
                    },
                    actions = {
                        val viewModeLabel = if (isGridView) stringResource(R.string.hub_view_list)
                        else stringResource(R.string.hub_view_grid)
                        AppIconButton(
                            onClick = { toggleGridView() },
                            tooltip = viewModeLabel
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                                contentDescription = viewModeLabel
                            )
                        }

                        AppIconButton(
                            onClick = {
                                newFolderName = ""
                                showNewFolderDialog = true
                            },
                            tooltip = "New Folder"
                        ) {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = "New Folder",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (currentRelativePath.isNotEmpty()) {
                            val cancelLabel = stringResource(R.string.action_cancel)
                            AppIconButton(
                                onClick = onDismissRequest,
                                tooltip = cancelLabel
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = cancelLabel
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
                            )
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Destination Path indicator
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                val currentDisplayPath = if (mode == FolderBrowserMode.LOCAL) {
                                    if (currentRelativePath.isEmpty()) localRoot.name.ifBlank { "Notes" } else "${localRoot.name}/$currentRelativePath"
                                } else {
                                    if (currentRelativePath.isEmpty()) "Cloud Root" else "/${decodeUrlSafe(currentRelativePath)}"
                                }
                                val destinationText = if (!resolvedItemName.isNullOrBlank()) {
                                    "Destination: $currentDisplayPath/$resolvedItemName"
                                } else {
                                    "Destination: $currentDisplayPath"
                                }
                                Text(
                                    text = destinationText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    newFolderName = ""
                                    showNewFolderDialog = true
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New Folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            val selectedResult = if (mode == FolderBrowserMode.LOCAL) {
                                if (currentRelativePath.isEmpty()) localRoot.absolutePath else File(localRoot, currentRelativePath).absolutePath
                            } else {
                                decodeUrlSafe(currentRelativePath)
                            }

                            if (showCopyMoveActions) {
                                FilledTonalButton(
                                    onClick = {
                                        onCopyAction?.invoke(selectedResult)
                                        onDismissRequest()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Here", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(
                                    onClick = {
                                        onMoveAction?.invoke(selectedResult)
                                        onDismissRequest()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Move Here", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        onFolderSelected?.invoke(selectedResult)
                                        onDismissRequest()
                                    },
                                    modifier = Modifier.weight(1.3f),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.cd_select_folder), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            dev.ilamparithi.aournalpp.ui.common.AppPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = { loadFolders(currentRelativePath) },
                state = pullRefreshState,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                indicatorColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                val reduceAnimations = LocalMotionPreferences.current.reduceAnimations
                AnimatedContent(
                    targetState = currentRelativePath,
                    transitionSpec = {
                        M3Transitions.folderNavigation<String>(
                            initialPath = initialState,
                            targetPath = targetState,
                            initialIsTrash = false,
                            targetIsTrash = false,
                            slideOffsetPx = dialogAxisOffsetPx,
                            reduceAnimations = reduceAnimations
                        )(this)
                    },
                    label = "dialogFolderTransition",
                    modifier = Modifier.fillMaxSize()
                ) { animPath ->
                    val (displayFolders, displayNotes) = if (mode == FolderBrowserMode.LOCAL) {
                        localFolderCache[animPath] ?: if (animPath == currentRelativePath) Pair(localFolders, localNotes) else Pair(emptyList(), emptyList())
                    } else {
                        val (f, _) = remoteFolderCache[animPath] ?: if (animPath == currentRelativePath) Pair(remoteFolders, remoteFiles) else Pair(emptyList(), emptyList())
                        Pair(f, emptyList())
                    }
                    val displayRemoteFiles = if (mode == FolderBrowserMode.REMOTE) {
                        remoteFolderCache[animPath]?.second ?: if (animPath == currentRelativePath) remoteFiles else emptyList()
                    } else emptyList()

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (isLoading && displayFolders.isEmpty() && displayNotes.isEmpty() && displayRemoteFiles.isEmpty()) {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Loading directories…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (errorMessage != null && animPath == currentRelativePath) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(0.9f),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = errorMessage!!,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            textAlign = TextAlign.Center
                                        )
                                        FilledTonalButton(onClick = { loadFolders(currentRelativePath) }) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry")
                                        }
                                    }
                                }
                            }
                        } else if (displayFolders.isEmpty() && displayNotes.isEmpty() && displayRemoteFiles.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No subfolders found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "You can select this folder or create a new one below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (mode == FolderBrowserMode.REMOTE && serviceConfig?.providerType == StorageProviderType.GOOGLE_DRIVE) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(R.string.hint_google_drive_folder_browser_scope),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                OutlinedButton(
                                    onClick = {
                                        newFolderName = ""
                                        showNewFolderDialog = true
                                    }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Create Folder")
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = if (isGridView) GridCells.Adaptive(minSize = 200.dp) else GridCells.Fixed(1),
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                // Folders Section
                                if (displayFolders.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_folders") {
                                        Text(
                                            text = pluralStringResource(R.plurals.hub_section_folders_count, displayFolders.size, displayFolders.size),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .a11yHeading()
                                                .padding(top = 4.dp, bottom = 4.dp)
                                        )
                                    }

                                    items(displayFolders, key = { "dir_${it.file.absolutePath}" }) { folderItem ->
                                        FolderCard(
                                            folder = folderItem,
                                            isGridView = isGridView,
                                            showActionsMenu = true,
                                            onClick = {
                                                val targetRel = if (mode == FolderBrowserMode.LOCAL) {
                                                    if (folderItem.file.absolutePath == localRoot.absolutePath) ""
                                                    else folderItem.file.relativeTo(localRoot).path
                                                } else {
                                                    folderItem.file.path
                                                }
                                                currentRelativePath = targetRel
                                            }
                                        )
                                    }
                                }

                                // Documents Section (LOCAL mode)
                                if (displayNotes.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_documents") {
                                        Text(
                                            text = pluralStringResource(R.plurals.hub_section_notes_count, displayNotes.size, displayNotes.size),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .a11yHeading()
                                                .padding(top = if (displayFolders.isNotEmpty()) 12.dp else 4.dp, bottom = 4.dp)
                                        )
                                    }

                                    items(displayNotes, key = { "note_${it.path}" }) { noteDoc ->
                                        ExpressiveNoteCard(
                                            note = noteDoc,
                                            isGridView = isGridView,
                                            isSelected = false,
                                            isSelectionMode = false,
                                            isTrashMode = false,
                                            pdfExportManager = effectivePdfExportManager,
                                            onClick = {
                                                onFileSelected?.invoke(noteDoc.path)
                                            },
                                            onLongClick = {},
                                            onTogglePin = {},
                                            onRename = {},
                                            onDuplicate = {},
                                            onDelete = {}
                                        )
                                    }
                                }

                                // Remote Files Section (REMOTE mode)
                                if (displayRemoteFiles.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_remote_files") {
                                        Text(
                                            text = "Files (${displayRemoteFiles.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .a11yHeading()
                                                .padding(top = if (displayFolders.isNotEmpty()) 12.dp else 4.dp, bottom = 4.dp)
                                        )
                                    }

                                    items(displayRemoteFiles, key = { "remotefile_${it.fullPath}" }) { fileItem ->
                                        BrowserFileCard(
                                            item = fileItem,
                                            isGridView = isGridView,
                                            onClick = if (onFileSelected != null) {
                                                { onFileSelected(fileItem.fullPath) }
                                            } else null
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
    }

    if (showNewFolderDialog) {
        AppAlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            properties = AppDialogDefaults.Properties,
            modifier = Modifier.promptWidth(),
            title = { Text("Create New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        autoCorrectEnabled = true,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                Button(
                    onClick = {
                        val cleanName = newFolderName.trim()
                        if (cleanName.isNotBlank()) {
                            dismissDialog {
                                showNewFolderDialog = false
                                coroutineScope.launch {
                                    if (mode == FolderBrowserMode.LOCAL) {
                                        val parent = if (currentRelativePath.isEmpty()) localRoot else File(localRoot, currentRelativePath)
                                        val newDir = File(parent, cleanName)
                                        newDir.mkdirs()
                                        localFolderCache.remove(currentRelativePath)
                                        currentRelativePath = if (currentRelativePath.isEmpty()) cleanName else "$currentRelativePath/$cleanName"
                                    } else if (serviceConfig != null) {
                                        val newRemotePath = if (currentRelativePath.isEmpty()) cleanName else "$currentRelativePath/$cleanName"
                                        val provider = StorageProviderFactory.createProvider(serviceConfig)
                                        provider.createDirectory(newRemotePath)
                                        provider.disconnect()
                                        remoteFolderCache.remove(currentRelativePath)
                                        currentRelativePath = newRemotePath
                                    }
                                }
                            }
                        }
                    },
                    enabled = newFolderName.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { showNewFolderDialog = false } }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BrowserFileCard(
    item: BrowserFolderItem,
    isGridView: Boolean,
    onClick: (() -> Unit)? = null
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val shape = RoundedCornerShape(if (isGridView) 16.dp else 12.dp)
    val cardModifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    val iconContainerColor = when (item.extension) {
        "pdf" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        "xopp", "xoj" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    val iconTint = when (item.extension) {
        "pdf" -> MaterialTheme.colorScheme.error
        "xopp", "xoj" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val fileIcon = when (item.extension) {
        "pdf" -> Icons.Default.PictureAsPdf
        "xopp" -> Icons.Default.Description
        "xoj" -> Icons.Default.History
        "m4a", "mp3", "wav" -> Icons.Default.AudioFile
        "png", "jpg", "jpeg" -> Icons.Default.Image
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = cardModifier
    ) {
        if (isGridView) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = iconContainerColor,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = fileIcon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (item.sizeFormatted != null) {
                        Text(
                            text = item.sizeFormatted,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.lastModifiedFormatted.isNullOrBlank()) {
                    Text(
                        text = item.lastModifiedFormatted,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = iconContainerColor,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = fileIcon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaDetails = listOfNotNull(item.lastModifiedFormatted, item.sizeFormatted).filter { it.isNotBlank() }
                    if (metaDetails.isNotEmpty()) {
                        Text(
                            text = metaDetails.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
