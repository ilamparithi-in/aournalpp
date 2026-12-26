package dev.ilamparithi.aournalpp.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.CanvasRestartNoticeManager
import dev.ilamparithi.aournalpp.ui.ScreenSafeAreaEditorScreen
import dev.ilamparithi.aournalpp.ui.ToolbarPositionEditorScreen
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.PredictiveBackContainer
import dev.ilamparithi.aournalpp.ui.settings.components.SettingsIconBadge
import dev.ilamparithi.aournalpp.ui.settings.dialogs.CanvasRestartNoticeDialog
import dev.ilamparithi.aournalpp.ui.settings.screens.AboutSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.AppearanceCanvasSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.AudioRecordingSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.CloudBackupSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.DisplaySettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.EnvironmentInfoScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.FilesStorageSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.InputSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.LenovoPenSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.LogManagerScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.SystemMaintenanceSettingsScreen
import dev.ilamparithi.aournalpp.ui.settings.screens.ToolbarSettingsScreen
import dev.ilamparithi.aournalpp.utils.a11yHeading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SettingsTransitionHelper {
    fun isForwardCategoryTransition(
        initial: SettingsCategory,
        target: SettingsCategory
    ): Boolean = target.ordinal > initial.ordinal

    fun isForwardCompactTransition(
        initial: SettingsCategory?,
        target: SettingsCategory?
    ): Boolean = when {
        initial == null && target != null -> true
        initial != null && target == null -> false
        initial != null && target != null -> target.ordinal > initial.ordinal
        else -> true
    }
}

/**
 * Pure Host-JVM-testable filter helper for the Settings sidebar search bar (ADR 0018).
 */
object SettingsSearchHelper {
    fun filterCategories(
        query: String,
        categories: List<SettingsCategory> = SettingsCategory.entries,
        titleProvider: (SettingsCategory) -> String,
        descriptionProvider: (SettingsCategory) -> String
    ): List<SettingsCategory> {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return categories
        return categories.filter { category ->
            titleProvider(category).lowercase().contains(trimmed) ||
                descriptionProvider(category).lowercase().contains(trimmed) ||
                category.searchKeywords.any { it.contains(trimmed) }
        }
    }
}

/**
 * Active pane content key for the landscape right-hand detail pane so sub-pages
 * (Logs, Environment Info, Lenovo Pen) transition smoothly inline without hiding the sidebar.
 */
private data class DetailPaneTarget(
    val category: SettingsCategory,
    val inlineSubpage: SettingsSubpage?
)

@Composable
fun SettingsScreen(onBack: (() -> Unit)? = null) {
    SettingsNavigationHost(onFinish = { onBack?.invoke() })
}

/**
 * Material 3 Adaptive Settings Navigation Host.
 * - Wide screens (>= 720dp): Two-pane List-Detail layout with animated Per-Item Crossfade + Expand
 *   category highlight (matching NavigationRailItem), sidebar search, and inline sub-pages.
 * - Compact screens (< 720dp): Single-pane push-pop navigation with predictive back.
 * - Fullscreen calibration editors (Toolbar Position Editor & Safe Area Editor) always open fullscreen.
 */
@Composable
fun SettingsNavigationHost(onFinish: () -> Unit) {
    var selectedCategory by rememberSaveable { mutableStateOf(SettingsCategory.FILES_STORAGE) }
    var activeCompactCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var activeDialogSubpage by rememberSaveable { mutableStateOf<SettingsSubpage?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val reduceAnimations = LocalMotionPreferences.current.reduceAnimations
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPendingRestartNotice by remember { mutableStateOf(false) }
    var showRestartNoticeDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedCategory, activeCompactCategory, activeDialogSubpage) {
        hasPendingRestartNotice = withContext(Dispatchers.IO) {
            CanvasRestartNoticeManager.hasPendingNotice(context)
        }
    }

    val onCategorySelect: (SettingsCategory) -> Unit = { category ->
        if (selectedCategory != category) {
            selectedCategory = category
        }
        // Selecting any category returns from an inline sub-page back to that category root.
        if (activeDialogSubpage?.isFullPage == true) {
            activeDialogSubpage = null
        }
    }

    val handleFinish: () -> Unit = {
        scope.launch {
            val pending = withContext(Dispatchers.IO) {
                CanvasRestartNoticeManager.hasPendingNotice(context)
            }
            if (pending) {
                hasPendingRestartNotice = true
                showRestartNoticeDialog = true
            } else {
                onFinish()
            }
        }
    }

    val sharedAxisOffsetPx = M3Transitions.rememberSharedAxisOffsetPx()
    val shouldInterceptBack = activeDialogSubpage != null || activeCompactCategory != null || hasPendingRestartNotice
    val onBackAction: () -> Unit = {
        when {
            activeDialogSubpage != null -> activeDialogSubpage = null
            activeCompactCategory != null -> activeCompactCategory = null
            else -> handleFinish()
        }
    }

    if (showRestartNoticeDialog) {
        CanvasRestartNoticeDialog(
            onDismiss = {
                CanvasRestartNoticeManager.clearPendingNotice(context)
                hasPendingRestartNotice = false
                showRestartNoticeDialog = false
                onFinish()
            }
        )
    }

    // Resolve category titles/descriptions once for fast search filtering
    val categoryTitles = SettingsCategory.entries.associateWith { stringResource(it.titleRes) }
    val categoryDescs = SettingsCategory.entries.associateWith { stringResource(it.descriptionRes) }
    val filteredCategories = remember(searchQuery, categoryTitles, categoryDescs) {
        SettingsSearchHelper.filterCategories(
            query = searchQuery,
            titleProvider = { categoryTitles[it].orEmpty() },
            descriptionProvider = { categoryDescs[it].orEmpty() }
        )
    }

    PredictiveBackContainer(
        enabled = shouldInterceptBack,
        onBack = onBackAction,
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isTwoPane = maxWidth >= 720.dp
            val inlineSubpage = activeDialogSubpage?.takeIf { it.isFullPage }

            if (isTwoPane) {
                // =================================================================
                // Wide Screen: Two-Pane Adaptive Scaffold
                // =================================================================
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Master Pane: Title + Search + Animated Categories List
                    Column(
                        modifier = Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
                        TopAppBar(
                            title = {
                                Text(
                                    text = stringResource(R.string.settings_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.a11yHeading()
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        )

                        SettingsSidebarSearchField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                        )

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredCategories, key = { it.name }) { category ->
                                CategoryNavTile(
                                    category = category,
                                    isSelected = selectedCategory == category,
                                    reduceAnimations = reduceAnimations,
                                    onClick = { onCategorySelect(category) }
                                )
                            }
                            if (filteredCategories.isEmpty()) {
                                item(key = "empty_search") {
                                    Text(
                                        text = "No matching settings",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                                    )
                                }
                            }
                        }
                    }

                    VerticalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxHeight()
                    )

                    // Right Detail Pane: Category OR inline sub-page (keeping sidebar visible!)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val paneTarget = DetailPaneTarget(selectedCategory, inlineSubpage)
                        AnimatedContent(
                            targetState = paneTarget,
                            transitionSpec = {
                                val isSubpageToggle = initialState.category == targetState.category &&
                                    initialState.inlineSubpage != targetState.inlineSubpage
                                if (isSubpageToggle) {
                                    val isEntering = targetState.inlineSubpage != null
                                    M3Transitions.forwardBackward<DetailPaneTarget>(
                                        isForward = isEntering,
                                        slideOffsetPx = sharedAxisOffsetPx,
                                        reduceAnimations = reduceAnimations
                                    )(this)
                                } else {
                                    M3Transitions.topLevel<DetailPaneTarget>(
                                        reduceAnimations = reduceAnimations
                                    )(this)
                                }
                            },
                            label = "SettingsDetailTransition"
                        ) { target ->
                            val sub = target.inlineSubpage
                            if (sub != null) {
                                InlineSubpageContent(
                                    subpage = sub,
                                    onBack = { activeDialogSubpage = null }
                                )
                            } else {
                                DetailPaneContent(
                                    category = target.category,
                                    showTopBar = true,
                                    onBack = null,
                                    onNavigateDialog = { activeDialogSubpage = it },
                                    onSelectCategory = onCategorySelect
                                )
                            }
                        }
                    }
                }
            } else {
                // =================================================================
                // Compact Screen: Single-Pane Push-Pop Navigation
                // =================================================================
                val compactKey: Any? = inlineSubpage ?: activeCompactCategory
                AnimatedContent(
                    targetState = compactKey,
                    transitionSpec = {
                        val from = initialState
                        val to = targetState
                        val isForward = when {
                            to is SettingsSubpage && from !is SettingsSubpage -> true
                            from is SettingsSubpage && to !is SettingsSubpage -> false
                            from == null && to != null -> true
                            from != null && to == null -> false
                            from is SettingsCategory && to is SettingsCategory ->
                                SettingsTransitionHelper.isForwardCategoryTransition(from, to)
                            else -> true
                        }
                        M3Transitions.forwardBackward<Any?>(
                            isForward = isForward,
                            slideOffsetPx = sharedAxisOffsetPx,
                            reduceAnimations = reduceAnimations
                        )(this)
                    },
                    label = "CompactSettingsTransition"
                ) { target ->
                    when (target) {
                        is SettingsSubpage -> {
                            InlineSubpageContent(
                                subpage = target,
                                onBack = { activeDialogSubpage = null }
                            )
                        }
                        is SettingsCategory -> {
                            DetailPaneContent(
                                category = target,
                                showTopBar = true,
                                onBack = { activeCompactCategory = null },
                                onNavigateDialog = { activeDialogSubpage = it },
                                onSelectCategory = { activeCompactCategory = it }
                            )
                        }
                        else -> {
                            Scaffold(
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                topBar = {
                                    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
                                    TopAppBar(
                                        title = {
                                            Text(
                                                text = stringResource(R.string.settings_title),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.a11yHeading()
                                            )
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
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    item(key = "search_bar") {
                                        SettingsSidebarSearchField(
                                            query = searchQuery,
                                            onQueryChange = { searchQuery = it },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 6.dp)
                                        )
                                    }
                                    items(filteredCategories, key = { it.name }) { category ->
                                        CompactCategoryRow(
                                            category = category,
                                            onClick = { activeCompactCategory = category }
                                        )
                                    }
                                    if (filteredCategories.isEmpty()) {
                                        item(key = "empty_search") {
                                            Text(
                                                text = "No matching settings",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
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

    // Fullscreen Modal Editors (always fullscreen even on tablet landscape)
    when (activeDialogSubpage) {
        SettingsSubpage.TOOLBAR_POSITION_EDITOR -> {
            Dialog(
                onDismissRequest = { activeDialogSubpage = null },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                ToolbarPositionEditorScreen(
                    onNavigateBack = { activeDialogSubpage = null }
                )
            }
        }
        SettingsSubpage.SAFE_AREA_EDITOR -> {
            Dialog(
                onDismissRequest = { activeDialogSubpage = null },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                ScreenSafeAreaEditorScreen(
                    onNavigateBack = { activeDialogSubpage = null }
                )
            }
        }
        else -> {}
    }
}

@Composable
private fun SettingsSidebarSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        placeholder = {
            Text(
                text = "Search settings…",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.hub_search_clear),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        textStyle = MaterialTheme.typography.bodyMedium,
        modifier = modifier.heightIn(min = 48.dp)
    )
}

/**
 * Landscape sidebar category item with Per-Item Crossfade + Expand accent pill animation
 * matching Material 3 NavigationRailItem indicator physics.
 */
@Composable
private fun CategoryNavTile(
    category: SettingsCategory,
    isSelected: Boolean,
    reduceAnimations: Boolean,
    onClick: () -> Unit
) {
    val indicatorScaleX by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.35f,
        animationSpec = if (reduceAnimations) {
            snap()
        } else {
            tween(
                durationMillis = M3Transitions.MEDIUM_1_MS,
                easing = M3Transitions.EmphasizedDecelerateEasing
            )
        },
        label = "SidebarIndicatorScaleX"
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (reduceAnimations) {
            tween(durationMillis = M3Transitions.REDUCED_ENTER_MS)
        } else {
            tween(
                durationMillis = M3Transitions.SHORT_4_MS,
                easing = M3Transitions.StandardDecelerateEasing
            )
        },
        label = "SidebarIndicatorAlpha"
    )
    val colorSpec = if (reduceAnimations) {
        tween<androidx.compose.ui.graphics.Color>(durationMillis = M3Transitions.REDUCED_ENTER_MS)
    } else {
        tween(
            durationMillis = M3Transitions.SHORT_4_MS,
            easing = M3Transitions.StandardEasing
        )
    }
    val badgeBgColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "SidebarBadgeBg"
    )
    val badgeIconTint by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "SidebarBadgeTint"
    )
    val titleColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "SidebarTitleColor"
    )
    val descColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = colorSpec,
        label = "SidebarDescColor"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (isSelected && !reduceAnimations) 1.04f else 1f,
        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "SidebarBadgeScale"
    )

    val tileShape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(tileShape)
            .semantics {
                selected = isSelected
            }
            .clickable(role = Role.Tab, onClick = onClick)
    ) {
        // Animated active indicator pill expanding horizontally from center (mirrors NavigationRailItem)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = indicatorScaleX
                    transformOrigin = TransformOrigin.Center
                    alpha = indicatorAlpha
                }
                .clip(tileShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBadge(
                icon = category.icon,
                containerColor = badgeBgColor,
                iconTint = badgeIconTint,
                modifier = Modifier.graphicsLayer {
                    scaleX = badgeScale
                    scaleY = badgeScale
                }
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(category.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(category.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = descColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CompactCategoryRow(
    category: SettingsCategory,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBadge(
                icon = category.icon,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(category.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(category.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun InlineSubpageContent(
    subpage: SettingsSubpage,
    onBack: () -> Unit
) {
    when (subpage) {
        SettingsSubpage.LOG_MANAGER -> LogManagerScreen(onBack = onBack)
        SettingsSubpage.ENVIRONMENT_INFO -> EnvironmentInfoScreen(onBack = onBack)
        SettingsSubpage.LENOVO_PEN -> LenovoPenSettingsScreen(onBack = onBack)
        else -> {}
    }
}

@Composable
private fun DetailPaneContent(
    category: SettingsCategory,
    showTopBar: Boolean,
    onBack: (() -> Unit)?,
    onNavigateDialog: (SettingsSubpage) -> Unit,
    onSelectCategory: (SettingsCategory) -> Unit
) {
    when (category) {
        SettingsCategory.FILES_STORAGE -> {
            FilesStorageSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack
            )
        }
        SettingsCategory.CLOUD_BACKUP_SYNC -> {
            CloudBackupSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack
            )
        }
        SettingsCategory.APPEARANCE_CANVAS -> {
            AppearanceCanvasSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack
            )
        }
        SettingsCategory.TOOLBAR -> {
            ToolbarSettingsScreen(
                showTopBar = showTopBar,
                onNavigateToPositionEditor = { onNavigateDialog(SettingsSubpage.TOOLBAR_POSITION_EDITOR) },
                onBack = onBack
            )
        }
        SettingsCategory.INPUT_STYLUS -> {
            InputSettingsScreen(
                showTopBar = showTopBar,
                onNavigateToLenovoPen = { onNavigateDialog(SettingsSubpage.LENOVO_PEN) },
                onNavigateToToolbar = { onSelectCategory(SettingsCategory.TOOLBAR) },
                onBack = onBack
            )
        }
        SettingsCategory.AUDIO_RECORDING -> {
            AudioRecordingSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack
            )
        }
        SettingsCategory.DISPLAY_KEYBOARD -> {
            DisplaySettingsScreen(
                showTopBar = showTopBar,
                onNavigateToSafeAreaEditor = { onNavigateDialog(SettingsSubpage.SAFE_AREA_EDITOR) },
                onBack = onBack
            )
        }
        SettingsCategory.SYSTEM_MAINTENANCE -> {
            SystemMaintenanceSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack,
                onNavigateToLogManager = { onNavigateDialog(SettingsSubpage.LOG_MANAGER) }
            )
        }
        SettingsCategory.ABOUT -> {
            AboutSettingsScreen(
                showTopBar = showTopBar,
                onBack = onBack,
                onNavigateToEnvironmentInfo = { onNavigateDialog(SettingsSubpage.ENVIRONMENT_INFO) }
            )
        }
    }
}
