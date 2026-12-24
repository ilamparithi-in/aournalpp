package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.ui.animation.AppAnimationSpecs
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import java.io.File
import java.util.Locale

/**
 * Pure helper that filters and sorts sibling directory entries inside [rootDirectory].
 * Excludes non-directories, `.trash`, hidden dot-directories (unless [showHiddenFiles] is true),
 * and any entry that escapes [rootDirectory] canonically.
 */
internal fun filterAndSortSiblingFolders(
    entries: List<File>,
    rootDirectory: File,
    showHiddenFiles: Boolean
): List<File> {
    val rootCanonical = runCatching { rootDirectory.canonicalPath }.getOrNull()
    return entries
        .filter { file ->
            if (!file.isDirectory) return@filter false
            if (file.name.equals(DocumentRepository.TRASH_DIR_NAME, ignoreCase = true)) return@filter false
            if (!showHiddenFiles && file.name.startsWith(".")) return@filter false
            if (rootCanonical != null) {
                val entryCanonical = runCatching { file.canonicalPath }.getOrNull() ?: return@filter false
                if (entryCanonical != rootCanonical && !entryCanonical.startsWith("$rootCanonical${File.separator}")) {
                    return@filter false
                }
            }
            true
        }
        .sortedBy { it.name.lowercase(Locale.ROOT) }
}

/**
 * Loads sibling directories at the same level as [currentDirectory] strictly within [rootDirectory].
 */
internal fun loadSiblingFolders(
    currentDirectory: File,
    rootDirectory: File,
    showHiddenFiles: Boolean
): List<File> {
    val rootCanonical = runCatching { rootDirectory.canonicalPath }.getOrNull() ?: return emptyList()
    val currentCanonical = runCatching { currentDirectory.canonicalPath }.getOrNull() ?: return emptyList()
    if (currentCanonical == rootCanonical || !currentCanonical.startsWith("$rootCanonical${File.separator}")) {
        return emptyList()
    }
    val parentDir = currentDirectory.parentFile ?: return emptyList()
    val entries = parentDir.listFiles()?.toList() ?: return emptyList()
    return filterAndSortSiblingFolders(entries, rootDirectory, showHiddenFiles)
}

/**
 * Breadcrumb navigation bar showing the folder path from "Notes" root down to the current active directory.
 * Automatically scrolls to the current folder segment whenever navigating up or down a level,
 * and offers a Material 3 Expressive sibling-folder dropdown on the current folder chip.
 */
@Composable
fun FolderBreadcrumbsBar(
    currentDirectory: File,
    rootDirectory: File,
    onNavigateTo: (File) -> Unit,
    siblingFolders: List<File> = emptyList(),
    enabled: Boolean = true,
    showBackButton: Boolean = true,
    backgroundColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier: Modifier = Modifier
) {
    val relativePath = remember(currentDirectory, rootDirectory) {
        val rootPath = rootDirectory.absolutePath
        val currPath = currentDirectory.absolutePath
        if (currPath.startsWith(rootPath)) {
            currPath.removePrefix(rootPath).trim('/')
        } else {
            ""
        }
    }

    val rootFolderName = stringResource(R.string.hub_root_folder_name)
    val pathSegments = remember(relativePath, rootFolderName) {
        if (relativePath.isEmpty()) listOf(rootFolderName) else listOf(rootFolderName) + relativePath.split('/').filter { it.isNotEmpty() }
    }

    val currentCanonicalPath = remember(currentDirectory) {
        runCatching { currentDirectory.canonicalPath }.getOrDefault(currentDirectory.absolutePath)
    }

    FolderBreadcrumbsBar(
        pathSegments = pathSegments,
        onSegmentClick = { index ->
            if (index == 0) {
                onNavigateTo(rootDirectory)
            } else {
                val targetSegments = pathSegments.subList(1, index + 1)
                val targetRelative = targetSegments.joinToString("/")
                onNavigateTo(File(rootDirectory, targetRelative))
            }
        },
        onBackClick = {
            val parentFile = currentDirectory.parentFile
            if (parentFile != null && parentFile.absolutePath.startsWith(rootDirectory.absolutePath)) {
                onNavigateTo(parentFile)
            } else {
                onNavigateTo(rootDirectory)
            }
        },
        siblingFolders = siblingFolders,
        currentDirectoryCanonicalPath = currentCanonicalPath,
        onSiblingFolderClick = onNavigateTo,
        enabled = enabled,
        showBackButton = showBackButton,
        backgroundColor = backgroundColor,
        modifier = modifier
    )
}

/**
 * Breadcrumb navigation bar showing an arbitrary list of folder segments.
 */
@Composable
fun FolderBreadcrumbsBar(
    pathSegments: List<String>,
    onSegmentClick: (Int) -> Unit,
    onBackClick: () -> Unit = {},
    siblingFolders: List<File> = emptyList(),
    currentDirectoryCanonicalPath: String? = null,
    onSiblingFolderClick: ((File) -> Unit)? = null,
    enabled: Boolean = true,
    showBackButton: Boolean = true,
    backgroundColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier: Modifier = Modifier
) {
    val isAtRoot = pathSegments.size <= 1
    val scrollState = rememberScrollState()
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations

    LaunchedEffect(pathSegments, siblingFolders.size) {
        // Wait for layout pass so scrollState.maxValue reflects the current folder chip width.
        withFrameNanos { }
        if (reduceMotion) {
            scrollState.scrollTo(scrollState.maxValue)
        } else {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Surface(
        color = backgroundColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = if (showBackButton) 16.dp else 4.dp, vertical = if (showBackButton) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBackButton) {
                IconButton(
                    onClick = {
                        if (enabled && !isAtRoot) {
                            onBackClick()
                        }
                    },
                    enabled = enabled && !isAtRoot,
                    modifier = Modifier
                        .size(32.dp)
                        .padding(end = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = if (enabled && !isAtRoot) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            pathSegments.forEachIndexed { index, seg ->
                if (index > 0) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val isLast = index == pathSegments.lastIndex
                val showSiblingDropdown = isLast &&
                    !isAtRoot &&
                    siblingFolders.size > 1 &&
                    onSiblingFolderClick != null

                if (showSiblingDropdown) {
                    var menuExpanded by remember(pathSegments) { mutableStateOf(false) }
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (menuExpanded) 180f else 0f,
                        animationSpec = spring(
                            dampingRatio = AppAnimationSpecs.FAST_SPATIAL_DAMPING,
                            stiffness = AppAnimationSpecs.FAST_SPATIAL_STIFFNESS
                        ),
                        label = "breadcrumbChevronRotation"
                    )
                    val switchFolderCd = stringResource(R.string.cd_switch_sibling_folder)

                    Box {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .semantics {
                                    role = Role.DropdownList
                                    contentDescription = "$seg, $switchFolderCd"
                                }
                                .clickable(enabled = enabled) {
                                    menuExpanded = !menuExpanded
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = seg,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer {
                                            rotationZ = if (reduceMotion) {
                                                if (menuExpanded) 180f else 0f
                                            } else {
                                                chevronRotation
                                            }
                                        }
                                )
                            }
                        }

                        AppDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            siblingFolders.forEach { sibling ->
                                val siblingCanonical = remember(sibling) {
                                    runCatching { sibling.canonicalPath }.getOrDefault(sibling.absolutePath)
                                }
                                val isCurrent = siblingCanonical == currentDirectoryCanonicalPath
                                AppDropdownMenuItem(
                                    text = {
                                        Text(
                                            text = sibling.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    selected = isCurrent,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isCurrent) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        if (!isCurrent) {
                                            onSiblingFolderClick.invoke(sibling)
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isLast) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled && !isLast) {
                                onSegmentClick(index)
                            }
                    ) {
                        Text(
                            text = seg,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else if (!enabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
