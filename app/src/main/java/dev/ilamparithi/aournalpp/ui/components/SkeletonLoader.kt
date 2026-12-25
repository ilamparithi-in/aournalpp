package dev.ilamparithi.aournalpp.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.rememberAppInfiniteTransition
import dev.ilamparithi.aournalpp.ui.collage.OrganicCollageEngine
import java.io.File

/**
 * Returns an M3-compliant subtle pulsing skeleton brush sweeping from top-left to bottom-right.
 * Under reduced motion (in-app preference OR Android Accessibility "Remove animations"),
 * returns a static tonal fill with zero infinite frame invalidation.
 */
@Composable
fun rememberSkeletonBrush(): Brush {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerLow

    if (reduceMotion) {
        return SolidColor(baseColor)
    }

    val infiniteTransition = rememberAppInfiniteTransition(label = "m3SkeletonPulse")
    val progress by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skeletonSweep"
    )
    val start = Offset(x = progress * 600f, y = progress * 600f)
    val end = Offset(x = start.x + 420f, y = start.y + 420f)

    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = start,
        end = end
    )
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    brush: Brush = rememberSkeletonBrush(),
    shape: Shape = RoundedCornerShape(8.dp)
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush = brush)
    )
}

/**
 * Organic collage skeleton generated with the exact [OrganicCollageEngine.computeLayout]
 * packing algorithm (`14dp` corners, `10dp` spacing) and [StandardNoteCard]-matched overlays
 * (top-left format pill + bottom floating details pill).
 */
@Composable
fun CollageSkeletonPlaceholder(
    availableWidthDp: Float,
    modifier: Modifier = Modifier,
    contentDescriptionText: String = "Loading notes"
) {
    val brush = rememberSkeletonBrush()
    val placeholderLayout = remember(availableWidthDp) {
        val dummyNotes = List(6) { index ->
            NoteDocument(
                file = File("placeholder_$index.xopp"),
                title = "Placeholder Note $index",
                lastModifiedMs = 0L,
                sizeBytes = 0L
            )
        }
        OrganicCollageEngine.computeLayout(
            notes = dummyNotes,
            maxWidthDp = availableWidthDp,
            seed = 42L
        )
    }

    Box(
        modifier = modifier
            .width(placeholderLayout.totalWidth.dp)
            .height(placeholderLayout.totalHeight.dp)
            .clearAndSetSemantics { contentDescription = contentDescriptionText }
    ) {
        placeholderLayout.cards.forEach { card ->
            val shape = RoundedCornerShape(14.dp)
            Card(
                modifier = Modifier
                    .offset(x = card.x.dp, y = card.y.dp)
                    .size(width = card.width.dp, height = card.height.dp),
                shape = shape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        .compositeOver(MaterialTheme.colorScheme.surface)
                )
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Subtle shimmering preview background
                    SkeletonBox(
                        modifier = Modifier.fillMaxSize(),
                        brush = brush,
                        shape = shape
                    )
                    // Top-left FileTypePill placeholder
                    SkeletonBox(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(width = 42.dp, height = 20.dp),
                        brush = SolidColor(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                        shape = RoundedCornerShape(50)
                    )
                    // Top-right action bar placeholder
                    SkeletonBox(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(26.dp),
                        brush = SolidColor(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                        shape = CircleShape
                    )
                    // Bottom floating details pill placeholder matching StandardNoteCard
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(12.dp),
                                brush = brush,
                                shape = RoundedCornerShape(4.dp)
                            )
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(9.dp),
                                brush = brush,
                                shape = RoundedCornerShape(4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * LazyVerticalGrid skeleton items closely matching `FolderCard` and `ExpressiveNoteCard`
 * geometry for the user's current grid/list preference (zero layout jump and never flashes "No files").
 */
fun LazyGridScope.documentHubSkeletonItems(
    isFolderGridView: Boolean,
    isNoteGridView: Boolean,
    showFolderPlaceholders: Boolean = true,
    folderPlaceholderCount: Int = 3,
    notePlaceholderCount: Int = 6
) {
    if (showFolderPlaceholders) {
        item(
            span = { GridItemSpan(maxLineSpan) },
            key = "skeleton_folders_header",
            contentType = "skeleton_header"
        ) {
            val brush = rememberSkeletonBrush()
            SkeletonBox(
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .width(86.dp)
                    .height(16.dp),
                brush = brush,
                shape = RoundedCornerShape(6.dp)
            )
        }

        items(
            count = folderPlaceholderCount,
            span = if (isFolderGridView) null else ({ GridItemSpan(maxLineSpan) }),
            key = { index -> "skeleton_folder_$index" },
            contentType = { "skeleton_folder" }
        ) {
            FolderCardSkeleton(isGridView = isFolderGridView)
        }
    }

    item(
        span = { GridItemSpan(maxLineSpan) },
        key = "skeleton_notes_header",
        contentType = "skeleton_header"
    ) {
        val brush = rememberSkeletonBrush()
        SkeletonBox(
            modifier = Modifier
                .padding(top = if (showFolderPlaceholders) 8.dp else 2.dp, bottom = 2.dp)
                .width(72.dp)
                .height(16.dp),
            brush = brush,
            shape = RoundedCornerShape(6.dp)
        )
    }

    items(
        count = notePlaceholderCount,
        span = if (isNoteGridView) null else ({ GridItemSpan(maxLineSpan) }),
        key = { index -> "skeleton_note_$index" },
        contentType = { "skeleton_note" }
    ) {
        ExpressiveNoteCardSkeleton(isGridView = isNoteGridView)
    }
}

@Composable
private fun FolderCardSkeleton(isGridView: Boolean) {
    val brush = rememberSkeletonBrush()
    val cardShape = RoundedCornerShape(if (isGridView) 16.dp else 12.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "Loading folder" },
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (isGridView) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SkeletonBox(
                modifier = Modifier.size(if (isGridView) 36.dp else 40.dp),
                brush = brush,
                shape = RoundedCornerShape(10.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(if (isGridView) 15.dp else 14.dp),
                    brush = brush,
                    shape = RoundedCornerShape(5.dp)
                )
                SkeletonBox(
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(11.dp),
                    brush = brush,
                    shape = RoundedCornerShape(4.dp)
                )
            }
            SkeletonBox(
                modifier = Modifier.size(if (isGridView) 18.dp else 20.dp),
                brush = brush,
                shape = CircleShape
            )
        }
    }
}

@Composable
private fun ExpressiveNoteCardSkeleton(isGridView: Boolean) {
    val brush = rememberSkeletonBrush()
    val cardShape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "Loading note" },
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                .compositeOver(MaterialTheme.colorScheme.surface)
        )
    ) {
        if (isGridView) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Matches ExpressiveNoteCard 1.35f landscape preview header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.35f)
                        .background(brush)
                ) {
                    // Top-left FileTypePill capsule placeholder
                    SkeletonBox(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(width = 40.dp, height = 18.dp),
                        brush = SolidColor(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                        shape = RoundedCornerShape(50)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkeletonBox(
                            modifier = Modifier
                                .weight(1f)
                                .height(15.dp),
                            brush = brush,
                            shape = RoundedCornerShape(5.dp)
                        )
                        SkeletonBox(
                            modifier = Modifier.size(18.dp),
                            brush = brush,
                            shape = CircleShape
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(11.dp),
                        brush = brush,
                        shape = RoundedCornerShape(4.dp)
                    )
                }
            }
        } else {
            // Matches ExpressiveNoteCard Horizontal List Mode (44dp square thumbnail, 10dp corners)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SkeletonBox(
                    modifier = Modifier.size(44.dp),
                    brush = brush,
                    shape = RoundedCornerShape(10.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(15.dp),
                        brush = brush,
                        shape = RoundedCornerShape(5.dp)
                    )
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(11.dp),
                        brush = brush,
                        shape = RoundedCornerShape(4.dp)
                    )
                }
                SkeletonBox(
                    modifier = Modifier.size(20.dp),
                    brush = brush,
                    shape = CircleShape
                )
            }
        }
    }
}
