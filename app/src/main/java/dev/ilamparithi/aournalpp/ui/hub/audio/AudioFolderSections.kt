package dev.ilamparithi.aournalpp.ui.hub.audio

import androidx.compose.ui.res.pluralStringResource

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import dev.ilamparithi.aournalpp.ui.common.AppAlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.data.db.IndexedAudioEntity
import dev.ilamparithi.aournalpp.ui.animation.AppAnimationSpecs
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenu
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppMenuDefaults
import dev.ilamparithi.aournalpp.utils.FormatUtils
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget

private val EXPAND_BUTTON_SIZE = 34.dp
private val GROUP_RAIL_STROKE_WIDTH = 2.dp

@Composable
private fun rememberFolderAccent(colorHex: String?): Color =
    dev.ilamparithi.aournalpp.ui.theme.rememberFolderAccentColor(colorHex = colorHex)

/**
 * Homepage-style folder pill showing folder icon/emoji + folder name + folder color tint.
 * Intentionally omits any decorative status dot (ADR 0023 § 6).
 */
@Composable
fun AudioFolderPill(
    folderName: String,
    colorHex: String?,
    iconEmoji: String?,
    modifier: Modifier = Modifier
) {
    val accent = rememberFolderAccent(colorHex)

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!iconEmoji.isNullOrBlank()) {
                Text(text = iconEmoji, fontSize = 11.sp)
            } else {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = folderName,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact mini-page thumbnail mirroring the mockup's document icon with colored accent bar,
 * faint rule lines, and uppercase extension label (`XOPP` / `XOJ`).
 */
@Composable
fun AudioNoteMiniThumb(
    extension: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val extLabel = remember(extension) { extension.uppercase().ifBlank { "XOPP" } }
    Column(
        modifier = modifier
            .size(width = 36.dp, height = 44.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(5.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(accent.copy(alpha = 0.85f))
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f))
            )
        }
        Text(
            text = extLabel,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Cardless note group header laid directly on the background.
 * Supports an optional springy collapse/expand chevron (used in **Grouped view**),
 * mini note thumbnail, folder pill (no dot), and **Open Note** / **Share ZIP** icon buttons.
 */
@Composable
fun AudioNoteGroupHeader(
    group: AudioNoteGroup,
    onOpenNote: () -> Unit,
    onShareZip: () -> Unit,
    modifier: Modifier = Modifier,
    collapsible: Boolean = false,
    isExpanded: Boolean = true,
    onToggleExpand: (() -> Unit)? = null,
    showBottomDivider: Boolean = true
) {
    val accent = rememberFolderAccent(group.folderColorHex)
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(
            dampingRatio = AppAnimationSpecs.FAST_SPATIAL_DAMPING,
            stiffness = AppAnimationSpecs.FAST_SPATIAL_STIFFNESS
        ),
        label = "audioGroupChevronRotation"
    )

    val rowClickModifier = if (collapsible && onToggleExpand != null) {
        Modifier
            .semantics { role = Role.Button }
            .clickable(onClick = onToggleExpand)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(rowClickModifier)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (collapsible && onToggleExpand != null) {
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(EXPAND_BUTTON_SIZE).minTouchTarget()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(
                            if (isExpanded) R.string.cd_collapse_audio_group else R.string.cd_expand_audio_group,
                            group.noteTitle
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                    )
                }
            }

            AudioNoteMiniThumb(
                extension = group.noteExtension,
                accent = accent
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = group.noteTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .a11yHeading()
                    )
                    AudioFolderPill(
                        folderName = group.folderName,
                        colorHex = group.folderColorHex,
                        iconEmoji = group.folderIconEmoji
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(group.clips.size)
                        append(if (group.clips.size == 1) " recording" else " recordings")
                        append(" · ")
                        append(formatAudioDuration(group.totalDurationMs))
                        append(" · ")
                        append(FormatUtils.formatFileSize(group.totalSizeBytes))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onOpenNote,
                modifier = Modifier.minTouchTarget()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.cd_open_linked_note),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onShareZip,
                modifier = Modifier.minTouchTarget()
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(R.string.cd_share_note_audio_zip),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (showBottomDivider) {
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        }
    }
}

/**
 * Full collapsible cardless note group for **Grouped view**, featuring a Material 3 Expressive
 * springy expand/collapse animation wired to [AppAnimationSpecs] and [LocalMotionPreferences].
 *
 * Expanded recordings sit indented beside a subtle folder-colored vertical rail to make
 * the correlation between the note and its recordings unmistakable.
 */
@Composable
fun AudioCollapsibleNoteGroup(
    group: AudioNoteGroup,
    isExpanded: Boolean,
    playingClipPath: String?,
    highlightedFileName: String?,
    onToggleExpand: () -> Unit,
    onOpenNote: () -> Unit,
    onShareZip: () -> Unit,
    onPlayClip: (IndexedAudioEntity) -> Unit,
    onShareOgg: (IndexedAudioEntity) -> Unit,
    onDeleteClip: (IndexedAudioEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = rememberFolderAccent(group.folderColorHex)
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val railColor = accent.copy(alpha = 0.38f)

    Column(modifier = modifier.fillMaxWidth()) {
        AudioNoteGroupHeader(
            group = group,
            collapsible = true,
            isExpanded = isExpanded,
            onToggleExpand = onToggleExpand,
            onOpenNote = onOpenNote,
            onShareZip = onShareZip,
            showBottomDivider = false
        )

        AnimatedVisibility(
            visible = isExpanded,
            enter = if (reduceMotion) EnterTransition.None else (
                expandVertically(
                    animationSpec = spring<IntSize>(
                        dampingRatio = AppAnimationSpecs.FAST_SPATIAL_DAMPING,
                        stiffness = AppAnimationSpecs.FAST_SPATIAL_STIFFNESS
                    ),
                    expandFrom = Alignment.Top
                ) + fadeIn(
                    animationSpec = spring(
                        dampingRatio = AppAnimationSpecs.FAST_EFFECTS_DAMPING,
                        stiffness = AppAnimationSpecs.FAST_EFFECTS_STIFFNESS
                    )
                )
            ),
            exit = if (reduceMotion) ExitTransition.None else (
                shrinkVertically(
                    animationSpec = spring<IntSize>(
                        dampingRatio = AppAnimationSpecs.DEFAULT_SPATIAL_DAMPING,
                        stiffness = AppAnimationSpecs.FAST_SPATIAL_STIFFNESS
                    ),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(
                    animationSpec = spring(
                        dampingRatio = AppAnimationSpecs.FAST_EFFECTS_DAMPING,
                        stiffness = AppAnimationSpecs.FAST_EFFECTS_STIFFNESS
                    )
                )
            ),
            label = "audioGroupExpand_${group.key}"
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (EXPAND_BUTTON_SIZE - GROUP_RAIL_STROKE_WIDTH) / 2f, top = 6.dp, bottom = 6.dp)
                    .drawBehind {
                        val strokeWidth = GROUP_RAIL_STROKE_WIDTH.toPx()
                        drawLine(
                            color = railColor,
                            start = Offset(strokeWidth / 2f, 0f),
                            end = Offset(strokeWidth / 2f, size.height),
                            strokeWidth = strokeWidth
                        )
                    }
                    .padding(start = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                group.clips.forEach { clip ->
                    AudioClipItem(
                        clip = clip,
                        isGridMode = false,
                        isPlaying = playingClipPath == clip.path,
                        isHighlighted = highlightedFileName.equals(clip.fileName, ignoreCase = true),
                        onPlayClick = { onPlayClip(clip) },
                        onOpenNoteClick = onOpenNote,
                        onShareZipClick = onShareZip,
                        onShareOggClick = { onShareOgg(clip) },
                        onDeleteClick = { onDeleteClip(clip) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

/**
 * Cardless section header for flat sections (e.g. ungrouped **Linked Recordings** in List view).
 */
@Composable
fun AudioFlatSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.a11yHeading()
        )
        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

/**
 * Cardless section header for untagged/orphaned `.ogg` recordings.
 */
@Composable
fun AudioUntaggedSectionHeader(
    count: Int,
    totalBytes: Long,
    onCleanupClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${stringResource(R.string.audio_section_untagged)} ($count)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .a11yHeading()
            )
            Text(
                text = FormatUtils.formatFileSize(totalBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onCleanupClick) {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.audio_cleanup_action),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

/**
 * Subtle summary stats footer placed at the end of the Untagged section
 * (or after the final audio section if Untagged is empty).
 */
@Composable
fun AudioFolderStatsFooter(
    stats: AudioFolderStats,
    modifier: Modifier = Modifier
) {
    Text(
        text = buildString {
            append(stats.totalRecordings)
            append(if (stats.totalRecordings == 1) " recording" else " recordings")
            append(" · ")
            append(stats.linkedNoteCount)
            append(if (stats.linkedNoteCount == 1) " linked note" else " linked notes")
            if (stats.untaggedCount > 0) {
                append(" · ")
                append(stats.untaggedCount)
                append(" untagged")
            }
            append(" · ")
            append(formatAudioDuration(stats.totalDurationMs))
            append(" total · ")
            append(FormatUtils.formatFileSize(stats.totalSizeBytes))
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 4.dp)
    )
}

/**
 * Audio clip item respecting `GROUPED`, `GRID`, and `LIST` modes.
 * Displays [formatAudioMetadataLine] in **all three views**, with zero provenance badges.
 *
 * In ungrouped **List view**, pass [linkedNoteRelPath] and [linkedFolderColorHex] to tint
 * the card with the linked note's immediate parent folder color and show its relative path.
 */
@Composable
fun AudioClipItem(
    clip: IndexedAudioEntity,
    isGridMode: Boolean,
    isPlaying: Boolean,
    isHighlighted: Boolean,
    onPlayClick: () -> Unit,
    onOpenNoteClick: (() -> Unit)?,
    onShareZipClick: (() -> Unit)?,
    onShareOggClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    linkedNoteRelPath: String? = null,
    linkedFolderColorHex: String? = null
) {
    var showMenu by remember { mutableStateOf(false) }

    val hasTint = !linkedNoteRelPath.isNullOrBlank()
    val tintAccent = if (hasTint) rememberFolderAccent(linkedFolderColorHex) else MaterialTheme.colorScheme.primary

    val borderStroke = when {
        isHighlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isPlaying -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
        hasTint -> BorderStroke(1.dp, tintAccent.copy(alpha = 0.30f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
    val containerColor = when {
        isPlaying || isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        hasTint -> tintAccent.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
    }

    val metaLine = remember(clip.durationMs, clip.sizeBytes, clip.sampleRateHz, clip.channels) {
        formatAudioMetadataLine(clip)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
            .clickable(onClick = onPlayClick)
    ) {
        if (isGridMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Headphones else Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_audio_clip),
                                tint = if (isPlaying) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(30.dp).minTouchTarget()
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.action_details),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AudioClipMenu(
                            expanded = showMenu,
                            onDismiss = { showMenu = false },
                            onPlay = onPlayClick,
                            onOpenNote = onOpenNoteClick,
                            onShareZip = onShareZipClick,
                            onShareOgg = onShareOggClick,
                            onDelete = onDeleteClick
                        )
                    }
                }
                Text(
                    text = clip.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Headphones else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_audio_clip),
                            tint = if (isPlaying) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!linkedNoteRelPath.isNullOrBlank()) {
                        Text(
                            text = linkedNoteRelPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = tintAccent,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.action_details)
                        )
                    }
                    AudioClipMenu(
                        expanded = showMenu,
                        onDismiss = { showMenu = false },
                        onPlay = onPlayClick,
                        onOpenNote = onOpenNoteClick,
                        onShareZip = onShareZipClick,
                        onShareOgg = onShareOggClick,
                        onDelete = onDeleteClick
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioClipMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onOpenNote: (() -> Unit)?,
    onShareZip: (() -> Unit)?,
    onShareOgg: () -> Unit,
    onDelete: () -> Unit
) {
    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        AppDropdownMenuItem(
            text = { Text(stringResource(R.string.cd_play_audio_clip)) },
            leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
            onClick = { onDismiss(); onPlay() }
        )
        if (onOpenNote != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.cd_open_linked_note)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = { onDismiss(); onOpenNote() }
            )
        }
        if (onShareZip != null) {
            AppDropdownMenuItem(
                text = { Text(stringResource(R.string.action_share_note_with_audio)) },
                leadingIcon = { Icon(Icons.Default.FolderZip, contentDescription = null) },
                onClick = { onDismiss(); onShareZip() }
            )
        }
        AppMenuDefaults.InsetDivider()
        AppDropdownMenuItem(
            text = { Text(stringResource(R.string.audio_action_share_ogg)) },
            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
            onClick = { onDismiss(); onShareOgg() }
        )
        AppMenuDefaults.InsetDivider()
        AppDropdownMenuItem(
            text = { Text(stringResource(R.string.audio_action_delete_clip), color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

/**
 * Double-confirmation gate for deleting untagged/orphaned recordings (ADR 0023 § 6).
 */
@Composable
fun UntaggedCleanupDoubleConfirmDialogs(
    step: Int,
    count: Int,
    totalBytes: Long,
    onDismiss: () -> Unit,
    onProceedToStep2: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val sizeText = FormatUtils.formatFileSize(totalBytes)
    if (step == 1) {
        AppAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.audio_cleanup_confirm_title_1)) },
            text = { Text(pluralStringResource(R.plurals.audio_cleanup_confirm_body_1, count, count, sizeText)) },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                TextButton(onClick = { dismissDialog { onProceedToStep2() } }) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { onDismiss() } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    } else if (step == 2) {
        AppAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.audio_cleanup_confirm_title_2)) },
            text = { Text(pluralStringResource(R.plurals.audio_cleanup_confirm_body_2, count, count, sizeText)) },
            confirmButton = {
                val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current
                TextButton(onClick = { dismissDialog { onConfirmDelete() } }) {
                    Text(
                        text = stringResource(R.string.action_delete_permanent),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
            val dismissDialog = dev.ilamparithi.aournalpp.ui.common.LocalDialogDismiss.current

                TextButton(onClick = { dismissDialog { onDismiss() } }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
