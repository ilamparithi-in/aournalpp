package dev.ilamparithi.aournalpp.ui.collage

import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedContent
import dev.ilamparithi.aournalpp.ui.animation.rememberAppInfiniteTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ilamparithi.aournalpp.model.NoteDocument
import dev.ilamparithi.aournalpp.model.NoteFileType
import dev.ilamparithi.aournalpp.runtime.PdfExportManager
import dev.ilamparithi.aournalpp.ui.FileTypePill
import dev.ilamparithi.aournalpp.ui.hub.NoteActionLabels
import dev.ilamparithi.aournalpp.ui.hub.rememberNoteActionLabels
import dev.ilamparithi.aournalpp.ui.theme.ArchShape
import dev.ilamparithi.aournalpp.ui.theme.CloverShape
import dev.ilamparithi.aournalpp.ui.theme.ScallopShape
import dev.ilamparithi.aournalpp.ui.theme.SunnyShape
import dev.ilamparithi.aournalpp.ui.preview.floatingPreviewLongPress
import dev.ilamparithi.aournalpp.utils.ThumbnailManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Data class representing a note placed geometrically in the organic collage.
 */
data class PlacedCollageCard(
    val note: NoteDocument,
    val x: Float, // in dp
    val y: Float, // in dp
    val width: Float, // in dp
    val height: Float, // in dp
    val shape: Shape
)

data class CollageLayoutResult(
    val cards: List<PlacedCollageCard>,
    val totalWidth: Float,
    val totalHeight: Float,
    val isScrollable: Boolean
)

/**
 * Directional enum for round-robin adjacent packing.
 */
enum class CollageDirection {
    RIGHT, BOTTOM, LEFT, TOP
}

/**
 * Computes organic center-outward adjacent-packing layout with controlled non-deterministic randomness.
 *
 * Rules:
 * 1. Note 0 (Primary / Pinned #1) is placed at the center (0, 0).
 * 2. Additions evaluate all 4 directions around perimeter cards.
 * 3. At least one side of the new incoming note is adjacent to an existing note with uniform spacing (10dp).
 * 4. Sides need NOT be of the same length, creating an organic, varied collage look.
 * 5. Full width space is filled before expanding downwards, and downward rows span all columns evenly.
 * 6. Non-deterministic seed adds subtle organic variations on refresh.
 */
object OrganicCollageEngine {

    private const val SPACING_DP = 10f
    private const val CORNER_RADIUS_DP = 14f

    fun computeLayout(
        notes: List<NoteDocument>,
        maxWidthDp: Float = 840f,
        seed: Long = 0L
    ): CollageLayoutResult {
        if (notes.isEmpty()) {
            return CollageLayoutResult(emptyList(), 0f, 0f, isScrollable = false)
        }

        val random = if (seed != 0L) Random(seed) else Random(notes.hashCode().toLong())
        val placedList = mutableListOf<PlacedCollageCard>()
        val defaultShape = RoundedCornerShape(CORNER_RADIUS_DP.dp)
        val usableWidth = (maxWidthDp - 28f).coerceAtLeast(320f)

        // Note 0: Center Hero Card (centered at origin (0,0))
        val (firstW, firstH) = getCardDimensions(notes[0], index = 0, isSingle = (notes.size == 1), maxWidthDp = maxWidthDp, random = random)
        placedList.add(
            PlacedCollageCard(
                note = notes[0],
                x = -firstW / 2f,
                y = -firstH / 2f,
                width = firstW,
                height = firstH,
                shape = defaultShape
            )
        )

        for (i in 1 until notes.size) {
            val note = notes[i]
            val (w, h) = getCardDimensions(note, index = i, isSingle = false, maxWidthDp = maxWidthDp, random = random)

            val (candX, candY) = findBestAdjacentPosition(
                placed = placedList,
                width = w,
                height = h,
                stepIndex = i,
                usableWidth = usableWidth,
                random = random
            )

            placedList.add(
                PlacedCollageCard(
                    note = note,
                    x = candX,
                    y = candY,
                    width = w,
                    height = h,
                    shape = defaultShape
                )
            )
        }

        // Normalize bounds so min(x)=0, min(y)=0
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE

        for ((_, x, y, width, height) in placedList) {
            minX = minOf(minX, x)
            minY = minOf(minY, y)
            maxX = maxOf(maxX, x + width)
            maxY = maxOf(maxY, y + height)
        }

        val totalW = maxX - minX
        val totalH = maxY - minY

        val normalized = placedList.map { card ->
            card.copy(x = card.x - minX, y = card.y - minY)
        }

        return CollageLayoutResult(
            cards = normalized,
            totalWidth = totalW,
            totalHeight = totalH,
            isScrollable = (notes.size > 5)
        )
    }

    private fun getCardDimensions(
        note: NoteDocument,
        index: Int,
        isSingle: Boolean,
        maxWidthDp: Float,
        random: Random
    ): Pair<Float, Float> {
        if (isSingle) {
            return Pair(if (maxWidthDp >= 700f) 360f else 280f, 240f)
        }

        val variations = if (maxWidthDp >= 700f) {
            listOf(
                Pair(270f, 220f), // Landscape
                Pair(240f, 275f), // Portrait
                Pair(285f, 210f), // Wide
                Pair(230f, 255f), // Medium portrait
                Pair(255f, 245f), // Square
                Pair(280f, 235f), // Large
                Pair(240f, 205f)  // Compact
            )
        } else {
            listOf(
                Pair(180f, 190f),
                Pair(160f, 170f),
                Pair(190f, 160f),
                Pair(170f, 180f),
                Pair(175f, 175f)
            )
        }
        val baseIndex = (abs(note.title.hashCode() + index * 31) + random.nextInt(variations.size)) % variations.size
        val (baseW, baseH) = variations[baseIndex]
        val jitterW = (random.nextFloat() - 0.5f) * 12f
        val jitterH = (random.nextFloat() - 0.5f) * 12f
        return Pair((baseW + jitterW).coerceAtLeast(160f), (baseH + jitterH).coerceAtLeast(160f))
    }

    private data class CandidatePos(val x: Float, val y: Float, val score: Float)

    private fun findBestAdjacentPosition(
        placed: List<PlacedCollageCard>,
        width: Float,
        height: Float,
        stepIndex: Int,
        usableWidth: Float,
        random: Random
    ): CandidatePos {
        val candidates = mutableListOf<CandidatePos>()
        val alignOptions = listOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)
        val allDirections = listOf(CollageDirection.RIGHT, CollageDirection.LEFT, CollageDirection.BOTTOM, CollageDirection.TOP)

        for ((_, tx, ty, tw, th) in placed) {
            for (dir in allDirections) {
                for (align in alignOptions) {
                    val (x, y) = when (dir) {
                        CollageDirection.RIGHT -> Pair(tx + tw + SPACING_DP, ty + align * (th - height))
                        CollageDirection.LEFT -> Pair(tx - SPACING_DP - width, ty + align * (th - height))
                        CollageDirection.BOTTOM -> Pair(tx + align * (tw - width), ty + th + SPACING_DP)
                        CollageDirection.TOP -> Pair(tx + align * (tw - width), ty - SPACING_DP - height)
                    }

                    if (isValidPlacement(x, y, width, height, placed, usableWidth, stepIndex)) {
                        val baseScore = calculateCandidateScore(x, y, width, height, placed, dir, stepIndex, usableWidth)
                        val jitter = (random.nextFloat() - 0.5f) * 28f
                        candidates.add(CandidatePos(x, y, baseScore + jitter))
                    }
                }
            }
        }

        if (candidates.isNotEmpty()) {
            return candidates.minByOrNull { it.score }!!
        }

        // Fallback: Place in lowest row
        val lowest = placed.maxByOrNull { it.y + it.height } ?: placed.first()
        return CandidatePos(lowest.x, lowest.y + lowest.height + SPACING_DP, 1000f)
    }

    private fun isValidPlacement(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        placed: List<PlacedCollageCard>,
        usableWidth: Float,
        stepIndex: Int
    ): Boolean {
        // Horizontal bound constraint
        if (placed.isNotEmpty()) {
            val minX = minOf(placed.minOf { it.x }, x)
            val maxX = maxOf(placed.maxOf { it.x + it.width }, x + width)
            if (maxX - minX > usableWidth) {
                return false
            }
        }

        // Upward constraint: for notes 5+, do not push higher than top boundary
        if (stepIndex >= 5 && y < -360f) {
            return false
        }

        // Overlap check with existing cards
        for ((_, cx, cy, cw, ch) in placed) {
            val overlapX = (x < cx + cw) && (x + width > cx)
            val overlapY = (y < cy + ch) && (y + height > cy)
            if (overlapX && overlapY) return false
        }
        return true
    }

    private fun calculateCandidateScore(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        placed: List<PlacedCollageCard>,
        dir: CollageDirection,
        stepIndex: Int,
        usableWidth: Float
    ): Float {
        val centerX = x + w / 2f
        val centerY = y + h / 2f

        // 1. Shared edge contact length (Snugness / Corner packing)
        var sharedContactLength = 0f
        for ((_, cx, cy, cw, ch) in placed) {
            val touchingH = (abs(x - (cx + cw + SPACING_DP)) < 1.5f) || (abs((x + w + SPACING_DP) - cx) < 1.5f)
            if (touchingH) {
                val overlapY = maxOf(0f, minOf(y + h, cy + ch) - maxOf(y, cy))
                sharedContactLength += overlapY
            }
            val touchingV = (abs(y - (cy + ch + SPACING_DP)) < 1.5f) || (abs((y + h + SPACING_DP) - cy) < 1.5f)
            if (touchingV) {
                val overlapX = maxOf(0f, minOf(x + w, cx + cw) - maxOf(x, cx))
                sharedContactLength += overlapX
            }
        }

        var score = 0f
        score -= sharedContactLength * 1.5f

        if (stepIndex < 5) {
            val distFromCenter = sqrt(centerX * centerX + centerY * centerY)
            score += distFromCenter

            val preferredDir = when (stepIndex) {
                1 -> CollageDirection.RIGHT
                2 -> CollageDirection.BOTTOM
                3 -> CollageDirection.LEFT
                4 -> CollageDirection.TOP
                else -> CollageDirection.RIGHT
            }
            if (dir == preferredDir) score -= 140f
        } else {
            val minPlacedX = placed.minOf { it.x }
            val maxPlacedX = placed.maxOf { it.x + it.width }
            val currentSpanX = maxPlacedX - minPlacedX
            val maxPlacedY = placed.maxOf { it.y + it.height }

            // Priority 1: Fill upper/middle notches
            if (y < maxPlacedY - 140f) {
                score -= 500f
            }

            // Priority 2: Expand horizontally to fill available width
            if (currentSpanX < usableWidth * 0.90f) {
                if (dir == CollageDirection.LEFT || dir == CollageDirection.RIGHT) {
                    score -= 350f
                }
            }

            // Priority 3: Prevent single-file vertical column stacking
            val columnDensity = placed.count { c ->
                val cardCenterX = c.x + c.width / 2f
                abs(cardCenterX - centerX) < 130f
            }
            score += columnDensity * 160f

            // Row progression
            score += y * 0.7f
        }

        return score
    }
}

/**
 * Bounded LRU memory cache for the organic collage layout.
 * Ensures the geometric placement calculation only executes when the window size, orientation,
 * notes signature, or explicit refresh seed changes, and prevents unbounded heap growth.
 */
object CollageLayoutMemoryCache {
    private const val MAX_ENTRIES = 16
    private val lock = Any()
    private val layoutCache = object : LinkedHashMap<String, CollageLayoutResult>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CollageLayoutResult>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    private fun keyFor(widthKey: Int, notesSignature: Int, seed: Long): String =
        "$widthKey:$notesSignature:$seed"

    fun getLayout(widthKey: Int, notesSignature: Int, seed: Long = 0L): CollageLayoutResult? =
        synchronized(lock) { layoutCache[keyFor(widthKey, notesSignature, seed)] }

    fun putLayout(widthKey: Int, notesSignature: Int, layout: CollageLayoutResult, seed: Long = 0L) {
        synchronized(lock) { layoutCache[keyFor(widthKey, notesSignature, seed)] = layout }
    }

    fun clear() {
        synchronized(lock) { layoutCache.clear() }
    }
}

/**
 * Organic Expressive Collage Composable with Non-Blocking Asynchronous Computation
 * and strict window-dimension based layout caching.
 */
@Composable
fun OrganicCollageView(
    notes: List<NoteDocument>,
    pdfExportManager: PdfExportManager,
    onNoteClick: (NoteDocument) -> Unit,
    onNewNoteClick: () -> Unit,
    refreshSeed: Long = 0L,
    modifier: Modifier = Modifier,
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
    actionLabels: NoteActionLabels = rememberNoteActionLabels(),
    lazyListState: LazyListState? = null,
    lazyItemKey: Any? = null
) {
    if (notes.isEmpty()) {
        CreativeEmptyCollageState(onNewNoteClick = onNewNoteClick)
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
            .padding(14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val availableWidthDp = maxWidth.value
        val widthKey = (availableWidthDp / 4).toInt() * 4

        val notesSignature = remember(notes) {
            notes.map { "${it.path}:${it.lastModifiedMs}" }.hashCode()
        }

        val initialLayout = remember(widthKey, notesSignature, refreshSeed) {
            CollageLayoutMemoryCache.getLayout(widthKey, notesSignature, refreshSeed)
        }

        // Layout algorithm only runs when window size / orientation, notes list, or refresh seed changes
        val layoutState by produceState<CollageLayoutResult?>(
            initialValue = initialLayout,
            key1 = widthKey,
            key2 = notesSignature,
            key3 = refreshSeed
        ) {
            val cached = CollageLayoutMemoryCache.getLayout(widthKey, notesSignature, refreshSeed)
            if (cached != null) {
                value = cached
            } else {
                val computed = withContext(Dispatchers.Default) {
                    OrganicCollageEngine.computeLayout(
                        notes = notes,
                        maxWidthDp = availableWidthDp,
                        seed = refreshSeed
                    )
                }
                CollageLayoutMemoryCache.putLayout(widthKey, notesSignature, computed, refreshSeed)
                value = computed
            }
        }

        AppAnimatedContent(
            targetState = layoutState,
            transitionSpec = {
                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                 scaleIn(initialScale = 0.96f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
                    .togetherWith(
                        fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                        scaleOut(targetScale = 0.96f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    )
            },
            label = "collageLayoutTransition"
        ) { layout ->
            if (layout == null) {
                // Material 3 Expressive Morphing/Jumping Shapes Loading Screen
                Material3ExpressiveLoadingScreen(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                )
            } else {
                val (cards, totalW, totalH) = layout
                val notesMap = remember(notes) { notes.associateBy { it.path } }
                val density = LocalDensity.current
                val visibleWindowDp by remember(lazyListState, lazyItemKey, density) {
                    derivedStateOf {
                        val state = lazyListState ?: return@derivedStateOf (Float.NEGATIVE_INFINITY to Float.POSITIVE_INFINITY)
                        val info = state.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.key == lazyItemKey }
                            ?: return@derivedStateOf null
                        val containerPaddingPx = with(density) { 14.dp.toPx() }
                        val overscanPx = with(density) { 220.dp.toPx() }
                        val topPx = info.viewportStartOffset - item.offset - containerPaddingPx - overscanPx
                        val bottomPx = info.viewportEndOffset - item.offset - containerPaddingPx + overscanPx
                        with(density) { topPx.toDp().value to bottomPx.toDp().value }
                    }
                }
                Box(
                    modifier = Modifier
                        .width(totalW.dp)
                        .height(totalH.dp)
                ) {
                    val window = visibleWindowDp
                    if (window != null) {
                        val (minY, maxY) = window
                        cards.forEachIndexed { index, (cardNote, cardX, cardY, cardW, cardH, cardShape) ->
                            if (cardY + cardH >= minY && cardY <= maxY) {
                                val liveNote = notesMap[cardNote.path] ?: notes.getOrNull(index) ?: cardNote
                                androidx.compose.runtime.key(liveNote.path) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = cardX.dp, y = cardY.dp)
                                            .size(cardW.dp, cardH.dp)
                                    ) {
                                        CollageCardView(
                                            note = liveNote,
                                            shape = cardShape,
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
                        }
                    }
                }
            }
        }
    }
}

/**
 * Individual Card in the Collage with Floating Color-Coded Details Pill.
 * Delegates to the unified [StandardNoteCard] for consistent styling across all views.
 */
@Composable
fun CollageCardView(
    note: NoteDocument,
    shape: Shape,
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
    highQualityThumbnail: Boolean = false,
    showLastPage: Boolean? = null,
    actionLabels: NoteActionLabels = rememberNoteActionLabels(),
    lazyListState: LazyListState? = null,
    lazyItemKey: Any? = null
) {
    dev.ilamparithi.aournalpp.ui.StandardNoteCard(
        note = note,
        modifier = Modifier.fillMaxSize(),
        shape = shape,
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
        highQualityThumbnail = highQualityThumbnail,
        showLastPage = showLastPage,
        actionLabels = actionLabels
    )
}

/**
 * Material 3 Expressive Loading Screen.
 * Features rotating, jumping, sliding and pulsing M3 expressive shapes (Arch, Scallop, Sunny, Clover)
 * with spring physics and fluid color transitions.
 */
@Composable
fun Material3ExpressiveLoadingScreen(
    modifier: Modifier = Modifier,
    message: String = "Arranging studio notes..."
) {
    val infiniteTransition = rememberAppInfiniteTransition(label = "m3eLoadingInfinite")
    val density = LocalDensity.current
    val rotationState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shapeRotation"
    )
    val jumpOffset1State = infiniteTransition.animateFloat(
        initialValue = -12f,
        targetValue = 12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jump1"
    )
    val jumpOffset2State = infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = -10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jump2"
    )
    val jumpOffset3State = infiniteTransition.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jump3"
    )
    val pulseScaleState = infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val cloverShape = remember { CloverShape() }
    val sunnyShape = remember { SunnyShape(vertices = 8, roundness = 0.25f) }
    val archShape = remember { ArchShape(cornerRadiusRatio = 0.45f) }
    val scallopShape = remember { ScallopShape(lobes = 8, depth = 0.10f) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Expressive Shapes Cluster — animate strictly in graphicsLayer to avoid layout invalidation
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            translationY = jumpOffset1State.value * density.density
                            val s = pulseScaleState.value
                            scaleX = s
                            scaleY = s
                            rotationZ = rotationState.value
                        }
                        .clip(cloverShape)
                        .background(MaterialTheme.colorScheme.primary)
                )

                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .graphicsLayer {
                            translationY = jumpOffset2State.value * density.density
                            val s = 2f - pulseScaleState.value
                            scaleX = s
                            scaleY = s
                            rotationZ = -rotationState.value
                        }
                        .clip(sunnyShape)
                        .background(MaterialTheme.colorScheme.tertiary)
                )

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .graphicsLayer {
                            translationY = jumpOffset3State.value * density.density
                            val s = pulseScaleState.value
                            scaleX = s
                            scaleY = s
                            rotationZ = rotationState.value
                        }
                        .clip(archShape)
                        .background(MaterialTheme.colorScheme.secondary)
                )

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            translationY = -jumpOffset1State.value * density.density
                            scaleX = 1.1f
                            scaleY = 1.1f
                            rotationZ = -rotationState.value
                        }
                        .clip(scallopShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                )
            }

            // Expressive Status Pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
                    .copy(alpha = 0.85f)
                    .compositeOver(MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                ),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Creative Animated Empty State with 4-5 scattered floating Material 3 Expressive Shapes on the background.
 */
@Composable
fun CreativeEmptyCollageState(
    onNewNoteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberAppInfiniteTransition(label = "emptyShapesMotion")
    val animF1 by infiniteTransition.animateFloat(
        initialValue = -8f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float1"
    )
    val animF2 by infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = -10f,
        animationSpec = infiniteRepeatable(
            animation = tween(3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float2"
    )
    val animRot by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot"
    )

    val floatAnim1 = animF1
    val floatAnim2 = animF2
    val rotAnim = animRot
    val sunnyShape = remember { SunnyShape(vertices = 8, roundness = 0.25f) }
    val scallopShape = remember { ScallopShape(lobes = 8, depth = 0.10f) }
    val cloverShape = remember { CloverShape() }
    val archShape = remember { ArchShape(cornerRadiusRatio = 0.45f) }
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        // Floating M3 Expressive Background Shapes
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 18.dp, y = 18.dp)
                .size(76.dp)
                .graphicsLayer {
                    translationY = floatAnim1 * density.density
                    rotationZ = rotAnim
                }
                .clip(sunnyShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-20).dp, y = (-20).dp)
                .size(88.dp)
                .graphicsLayer {
                    translationY = floatAnim2 * density.density
                    rotationZ = -rotAnim / 2
                }
                .clip(scallopShape)
                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-30).dp, y = 24.dp)
                .size(68.dp)
                .graphicsLayer {
                    translationY = floatAnim2 * density.density
                    rotationZ = rotAnim / 2
                }
                .clip(cloverShape)
                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 26.dp, y = (-16).dp)
                .size(72.dp)
                .graphicsLayer {
                    translationY = floatAnim1 * density.density
                }
                .clip(archShape)
                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
        )

        Box(
            modifier = Modifier
                .size(140.dp, 80.dp)
                .graphicsLayer {
                    rotationZ = 15f + floatAnim1
                }
                .clip(RoundedCornerShape(30.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
        )

        // Center Content Overlay
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 4.dp,
                modifier = Modifier.size(54.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Text(
                text = "Your Canvas Awaits",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = "Notes you create will assemble into an organic collage right here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onNewNoteClick,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Create First Note", fontWeight = FontWeight.Bold)
            }
        }
    }
}
