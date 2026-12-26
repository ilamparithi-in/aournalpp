package dev.ilamparithi.aournalpp.ui.canvas

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import dev.ilamparithi.aournalpp.ui.animation.appAnimateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.ui.res.stringResource
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.FloatingToolbarContent
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.ilamparithi.aournalpp.ui.SafeAreaInsets
import dev.ilamparithi.aournalpp.ui.animation.AppAnimationSpecs
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.rememberCutoutPlacement
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutConfig
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutToolbarButton
import dev.ilamparithi.aournalpp.utils.WindowPreviewUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun TemporarySaveCard(
    file: File,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmapState = produceState<ImageBitmap?>(initialValue = null, key1 = file.path) {
        value = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val targetSize = 256
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > targetSize || bounds.outHeight / sampleSize > targetSize) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bm = BitmapFactory.decodeFile(file.absolutePath, opts)
                bm?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }

    val timeFormatted = remember(file.lastModified()) {
        val sdf = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        sdf.format(Date(file.lastModified()))
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
        modifier = modifier
            .width(110.dp)
            .height(130.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onSelect() }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bitmap = bitmapState.value
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                        )
                    )
            )

            Text(
                text = timeFormatted,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable { onDelete() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete temporary image",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

internal data class TitleDisplayState(
    val cleanTitle: String,
    val isDirty: Boolean,
    val icon: ImageVector,
    val index: Int,
    val windowId: String = ""
)

@Composable
fun FloatingToolbarOverlay(
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    defaultNormX: Float,
    defaultNormY: Float,
    centerTopBarWithinBounds: Boolean,
    effectiveInsets: SafeAreaInsets,
    systemBarPadding: PaddingValues,
    isFullscreen: Boolean,
    displayTitle: String,
    windowIcon: ImageVector,
    windowIndex: Int = 0,
    windowId: String = "",
    startCollapsed: Boolean,
    pinButtonMode: Boolean,
    autoCollapseTimeoutMs: Int,
    showStylusClickOverride: Boolean,
    showTouchStylus: Boolean,
    isFingerAsStylus: Boolean,
    onToggleFingerAsStylus: () -> Unit,
    stylusClickMode: Int,
    onStylusClickModeChange: (Int) -> Unit,
    showTitle: Boolean,
    showBack: Boolean,
    showClose: Boolean,
    showWindowSwitcher: Boolean = true,
    showSnapLayouts: Boolean = true,
    showNewWindow: Boolean = true,
    onOpenNewWindow: () -> Unit = {},
    onOpenNewWindowDialog: () -> Unit = {},
    activeSnapMode: SnapLayoutMode = SnapLayoutMode.SINGLE,
    activeSnapConfig: SnapLayoutConfig? = null,
    isSnapMirrored: Boolean = false,
    isLandscape: Boolean = true,
    dividerRatios: Map<String, Float> = emptyMap(),
    isForwardSwitch: Boolean = true,
    isRapidTitleSwitchHint: Boolean = false,
    onSelectSnapMode: (SnapLayoutMode, Boolean) -> Unit = { _, _ -> },
    onToggleSnapMirror: () -> Unit = {},
    openWindowCount: Int = 1,
    onQuickSwitchWindow: () -> Unit = {},
    onOpenWindowGallery: () -> Unit = {},
    showKeyboard: Boolean,
    showDragHandle: Boolean,
    showCut: Boolean,
    showCopy: Boolean,
    showPaste: Boolean,
    showImage: Boolean,
    showSync: Boolean = true,
    onOpenImageSelector: () -> Unit,
    onSyncNow: () -> Unit = {},
    stylusHoverExpands: Boolean,
    onSmartBackPress: () -> Unit,
    onCloseWindow: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onInjectShortcut: (Int, String) -> Unit,
    isKeyboardOpen: Boolean,
    isSyncing: Boolean = false
) {
    val m3MorphEasing = remember { CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f) }
    val cutoutPlacement = rememberCutoutPlacement()
    val density = LocalDensity.current
    val cutoutTopOffsetDp = with(density) { cutoutPlacement.topOffsetPx.toDp() }

    var isHeaderExpanded by rememberSaveable { mutableStateOf(!startCollapsed) }
    var isPinned by rememberSaveable { mutableStateOf(false) }
    var lastCollapseTimeMs by remember { mutableLongStateOf(0L) }

    val toolbarResizeDebounceMs = remember(autoCollapseTimeoutMs) {
        WindowPreviewUtils.calculateToolbarResizeDebounceMs(autoCollapseTimeoutMs)
    }
    var altTabClickCount by remember { mutableIntStateOf(0) }
    var isAltTabDebouncing by remember { mutableStateOf(false) }
    var heldDebounceWidthDp by remember { mutableStateOf(0.dp) }

    val textMeasurer = rememberTextMeasurer()
    val titleTextStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    val currentTitleNaturalWidthDp = remember(displayTitle, density) {
        val measuredPx = textMeasurer.measure(
            text = displayTitle,
            style = titleTextStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
        with(density) { measuredPx.toDp() }.coerceIn(90.dp, 220.dp) + 32.dp
    }
    val maxSafeTitleWidthDp = with(density) {
        (canvasWidthPx - 32.dp.toPx()).coerceAtLeast(0f).toDp()
    }
    val safeCurrentTitleWidthDp = minOf(currentTitleNaturalWidthDp, maxSafeTitleWidthDp)

    LaunchedEffect(altTabClickCount) {
        if (altTabClickCount > 0) {
            isAltTabDebouncing = true
            delay(toolbarResizeDebounceMs.milliseconds)
            isAltTabDebouncing = false
            heldDebounceWidthDp = 0.dp
        }
    }

    LaunchedEffect(isAltTabDebouncing, safeCurrentTitleWidthDp) {
        if (isAltTabDebouncing) {
            heldDebounceWidthDp = maxOf(heldDebounceWidthDp, safeCurrentTitleWidthDp)
        }
    }

    LaunchedEffect(openWindowCount) {
        if (openWindowCount <= 1) {
            isAltTabDebouncing = false
            heldDebounceWidthDp = 0.dp
        }
    }

    val targetTitleWidthDp = if (isAltTabDebouncing) {
        minOf(maxOf(heldDebounceWidthDp, safeCurrentTitleWidthDp), maxSafeTitleWidthDp)
    } else {
        safeCurrentTitleWidthDp
    }

    val isDirtyCurrent = displayTitle.startsWith("*")
    val cleanDisplayTitle = remember(displayTitle) { displayTitle.removePrefix("*").trim() }
    val currentTitleState = TitleDisplayState(
        cleanTitle = cleanDisplayTitle,
        isDirty = isDirtyCurrent,
        icon = windowIcon,
        index = windowIndex,
        windowId = windowId
    )

    var lastObservedTitleState by remember { mutableStateOf<TitleDisplayState?>(null) }
    var lastSwitchTimestampMs by remember { mutableLongStateOf(0L) }
    var isRapidTitleSwitch by remember { mutableStateOf(false) }

    LaunchedEffect(currentTitleState) {
        val prev = lastObservedTitleState
        if (prev != null && prev != currentTitleState) {
            val now = System.currentTimeMillis()
            val delta = now - lastSwitchTimestampMs
            isRapidTitleSwitch = isRapidTitleSwitchHint || (lastSwitchTimestampMs > 0L && delta < 320L)
            lastSwitchTimestampMs = now
            if (isRapidTitleSwitch) {
                delay(320.milliseconds)
                isRapidTitleSwitch = false
            }
        }
        lastObservedTitleState = currentTitleState
    }

    val effectiveRapidSwitch = isRapidTitleSwitch || isRapidTitleSwitchHint
    val sharedAxisOffsetPx = M3Transitions.rememberSharedAxisOffsetPx()
    val animatedTitleWidthDp by appAnimateDpAsState(
        targetValue = targetTitleWidthDp,
        animationSpec = if (effectiveRapidSwitch) {
            tween(durationMillis = M3Transitions.SHORT_4_MS, easing = M3Transitions.StandardEasing)
        } else {
            AppAnimationSpecs.springDp(
                dampingRatio = AppAnimationSpecs.STANDARD_DEFAULT_SPATIAL_DAMPING,
                stiffness = AppAnimationSpecs.STANDARD_DEFAULT_SPATIAL_STIFFNESS
            )
        },
        label = "ToolbarTitleWidthSpring"
    )

    val interactionSignal = remember {
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    }

    var isSnapDropdownOpen by remember { mutableStateOf(false) }
    var isToolbarHovered by remember { mutableStateOf(false) }

    LaunchedEffect(isHeaderExpanded) {
        if (!isHeaderExpanded) {
            isSnapDropdownOpen = false
            isToolbarHovered = false
        }
    }

    LaunchedEffect(
        isHeaderExpanded,
        isPinned,
        pinButtonMode,
        autoCollapseTimeoutMs,
        isSnapDropdownOpen,
        isToolbarHovered
    ) {
        if (FloatingToolbarUtils.shouldAutoCollapse(
                pinButtonMode = pinButtonMode,
                isHeaderExpanded = isHeaderExpanded,
                isPinned = isPinned,
                isSnapDropdownOpen = isSnapDropdownOpen,
                isHovered = isToolbarHovered
            )
        ) {
            while (isActive) {
                val triggered = withTimeoutOrNull(autoCollapseTimeoutMs.milliseconds) {
                    interactionSignal.first()
                }
                if (triggered == null) {
                    if (FloatingToolbarUtils.shouldAutoCollapse(
                            pinButtonMode = pinButtonMode,
                            isHeaderExpanded = isHeaderExpanded,
                            isPinned = isPinned,
                            isSnapDropdownOpen = isSnapDropdownOpen,
                            isHovered = isToolbarHovered
                        )
                    ) {
                        lastCollapseTimeMs = SystemClock.uptimeMillis()
                        isHeaderExpanded = false
                    }
                    break
                }
            }
        }
    }

    var dragNormX by remember { mutableFloatStateOf(defaultNormX) }
    var dragNormY by remember { mutableFloatStateOf(defaultNormY) }
    val animPixelOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var isMovedFromDefault by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var toolbarSizePx by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .zIndex(100f)
            .offset {
                val tWidthPx = if (toolbarSizePx.width > 0) toolbarSizePx.width.toFloat() else 320.dp.toPx()
                val tHeightPx = if (toolbarSizePx.height > 0) toolbarSizePx.height.toFloat() else 48.dp.toPx()

                val minX: Float
                val maxX: Float
                val minY: Float
                val maxY: Float

                if (centerTopBarWithinBounds) {
                    minX = effectiveInsets.left.dp.toPx() + systemBarPadding.calculateStartPadding(LayoutDirection.Ltr)
                        .toPx() + 8.dp.toPx()
                    maxX = maxOf(
                        minX,
                        canvasWidthPx - tWidthPx - effectiveInsets.right.dp.toPx() - systemBarPadding.calculateEndPadding(
                            LayoutDirection.Ltr
                        ).toPx() - 8.dp.toPx()
                    )
                    minY = effectiveInsets.top.dp.toPx() + systemBarPadding.calculateTopPadding().toPx() + 8.dp.toPx()
                    maxY = maxOf(
                        minY,
                        canvasHeightPx - tHeightPx - effectiveInsets.bottom.dp.toPx() - systemBarPadding.calculateBottomPadding()
                            .toPx() - 8.dp.toPx()
                    )
                } else {
                    minX = 8.dp.toPx()
                    maxX = maxOf(minX, canvasWidthPx - tWidthPx - 8.dp.toPx())
                    minY = if (isFullscreen) {
                        if (cutoutPlacement.hasCenterCutout) cutoutTopOffsetDp.toPx() + 8.dp.toPx() else 8.dp.toPx()
                    } else {
                        systemBarPadding.calculateTopPadding().toPx() + 8.dp.toPx()
                    }
                    maxY = maxOf(minY, canvasHeightPx - tHeightPx - 8.dp.toPx())
                }

                val basePosX = minX + (maxX - minX) * dragNormX
                val basePosY = minY + (maxY - minY) * dragNormY
                val posX = (basePosX + animPixelOffset.value.x).roundToInt()
                val posY = (basePosY + animPixelOffset.value.y).roundToInt()
                IntOffset(posX, posY)
            }
            .onSizeChanged { size ->
                if (toolbarSizePx != size) {
                    toolbarSizePx = size
                }
            }
    ) {
        Surface(
            modifier = Modifier
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .pointerInput(stylusHoverExpands) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            var hasHoverPointer = false
                            var isAnyInside = false
                            val changes = event.changes
                            for (i in changes.indices) {
                                val change = changes[i]
                                if (FloatingToolbarUtils.isHoverPointerType(change.type)) {
                                    hasHoverPointer = true
                                    val pos = change.position
                                    if (pos.x in 0f..size.width.toFloat() && pos.y in 0f..size.height.toFloat()) {
                                        isAnyInside = true
                                        break
                                    }
                                }
                            }
                            if (hasHoverPointer) {
                                if (event.type == PointerEventType.Exit || !isAnyInside) {
                                    if (isToolbarHovered) {
                                        isToolbarHovered = false
                                    }
                                } else {
                                    if (!isToolbarHovered) {
                                        isToolbarHovered = true
                                    }
                                    if (!isHeaderExpanded && stylusHoverExpands &&
                                        (event.type == PointerEventType.Enter || event.type == PointerEventType.Move)
                                    ) {
                                        val now = SystemClock.uptimeMillis()
                                        if (FloatingToolbarUtils.canExpandOnHover(now, lastCollapseTimeMs)) {
                                            isHeaderExpanded = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            shape = RoundedCornerShape(24.dp),
            color = if (dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surface
            },
            border = if (dev.ilamparithi.aournalpp.ui.theme.LocalFolderAccentThemeActive.current) {
                androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                )
            } else {
                null
            },
            tonalElevation = 6.dp
        ) {
            val reduceMotion = LocalMotionPreferences.current.reduceAnimations
            AnimatedContent(
                targetState = isHeaderExpanded,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(
                            animationSpec = tween(
                                durationMillis = M3Transitions.REDUCED_ENTER_MS,
                                easing = M3Transitions.StandardDecelerateEasing
                            )
                        ) togetherWith fadeOut(
                            animationSpec = tween(
                                durationMillis = M3Transitions.REDUCED_EXIT_MS,
                                easing = M3Transitions.StandardAccelerateEasing
                            )
                        ) using SizeTransform(clip = true, sizeAnimationSpec = { _, _ -> snap() })
                    } else {
                        fadeIn(
                            animationSpec = tween(
                                durationMillis = M3Transitions.SHORT_4_MS,
                                delayMillis = M3Transitions.TOP_LEVEL_EXIT_MS,
                                easing = M3Transitions.StandardDecelerateEasing
                            )
                        ) togetherWith fadeOut(
                            animationSpec = tween(
                                durationMillis = M3Transitions.TOP_LEVEL_EXIT_MS,
                                easing = M3Transitions.StandardAccelerateEasing
                            )
                        ) using SizeTransform(
                            clip = true,
                            sizeAnimationSpec = { _, _ ->
                                tween(durationMillis = M3Transitions.MEDIUM_2_MS, easing = M3Transitions.StandardEasing)
                            }
                        )
                    }
                },
                contentAlignment = Alignment.Center,
                label = "HeaderMorphTransition"
            ) { expanded ->
                if (expanded) {
                    val triggerLongPressHaptic: () -> Unit = {
                        try {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        } catch (_: Exception) {
                        }
                    }
                    val triggerTickHaptic: () -> Unit = {
                        try {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } catch (_: Exception) {
                        }
                    }
                    FloatingToolbarContent(
                        layoutModifier = Modifier
                            .widthIn(max = with(density) { (canvasWidthPx - 16.dp.toPx()).toDp() })
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { interactionSignal.tryEmit(Unit) },
                        showBack = showBack,
                        showClose = showClose,
                        showWindowSwitcher = showWindowSwitcher,
                        showSnapLayouts = showSnapLayouts && openWindowCount > 1,
                        showNewWindow = showNewWindow,
                        showTitle = showTitle,
                        showStylusClickOverride = showStylusClickOverride,
                        stylusClickMode = stylusClickMode,
                        onStylusClickModeChange = onStylusClickModeChange,
                        showTouchStylus = showTouchStylus,
                        isFingerAsStylus = isFingerAsStylus,
                        onToggleFingerAsStylus = onToggleFingerAsStylus,
                        showCut = showCut,
                        showCopy = showCopy,
                        showPaste = showPaste,
                        showImage = showImage,
                        showSync = showSync,
                        showKeyboard = showKeyboard,
                        isKeyboardOpen = isKeyboardOpen,
                        onToggleKeyboard = onToggleKeyboard,
                        pinButtonMode = pinButtonMode,
                        isPinned = isPinned,
                        onTogglePinOrCollapse = {
                            if (pinButtonMode) {
                                isPinned = !isPinned
                            } else {
                                lastCollapseTimeMs = SystemClock.uptimeMillis()
                                isToolbarHovered = false
                                isHeaderExpanded = false
                            }
                        },
                        showDragHandle = showDragHandle,
                        openWindowCount = openWindowCount,
                        onSmartBackPress = onSmartBackPress,
                        onCloseWindow = onCloseWindow,
                        onQuickSwitchWindow = {
                            heldDebounceWidthDp = maxOf(heldDebounceWidthDp, safeCurrentTitleWidthDp)
                            altTabClickCount++
                            onQuickSwitchWindow()
                        },
                        onOpenWindowGallery = onOpenWindowGallery,
                        onOpenNewWindow = onOpenNewWindow,
                        onOpenNewWindowDialog = onOpenNewWindowDialog,
                        onOpenImageSelector = onOpenImageSelector,
                        onInjectShortcut = onInjectShortcut,
                        onSyncNow = onSyncNow,
                        isSyncing = isSyncing,
                        snapLayoutsContent = {
                            SnapLayoutToolbarButton(
                                activeMode = activeSnapMode,
                                activeConfig = activeSnapConfig,
                                isMirrored = isSnapMirrored,
                                isLandscape = isLandscape,
                                dividerRatios = dividerRatios,
                                openWindowCount = openWindowCount,
                                isMenuOpen = isSnapDropdownOpen,
                                onMenuOpenChange = { isSnapDropdownOpen = it },
                                onSelectMode = { mode, mirrored ->
                                    interactionSignal.tryEmit(Unit)
                                    onSelectSnapMode(mode, mirrored)
                                },
                                onToggleMirror = {
                                    interactionSignal.tryEmit(Unit)
                                    onToggleSnapMirror()
                                }
                            )
                        },
                        titleContent = {
                            Box(
                                modifier = Modifier.width(animatedTitleWidthDp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = currentTitleState,
                                    transitionSpec = {
                                        M3Transitions.forwardBackward<TitleDisplayState>(
                                            isForward = isForwardSwitch,
                                            slideOffsetPx = sharedAxisOffsetPx,
                                            reduceAnimations = reduceMotion
                                        )(this)
                                    },
                                    label = "windowTitleSwitchTransition"
                                ) { targetTitleState ->
                                    val titleText = if (targetTitleState.isDirty) "*${targetTitleState.cleanTitle}" else targetTitleState.cleanTitle
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .height(36.dp)
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = targetTitleState.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        dev.ilamparithi.aournalpp.ui.InteractiveMarqueeText(
                                            text = titleText,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            minWidth = 90.dp,
                                            maxWidth = 220.dp
                                        )
                                    }
                                }
                            }
                        },
                        extraMainContent = {
                            AppAnimatedVisibility(
                                visible = isMovedFromDefault,
                                enter = fadeIn() + scaleIn(initialScale = 0.6f),
                                exit = fadeOut() + scaleOut(targetScale = 0.6f)
                            ) {
                                IconButton(
                                    onClick = {
                                        interactionSignal.tryEmit(Unit)
                                        triggerLongPressHaptic()

                                        val (startDeltaX, startDeltaY) = with(density) {
                                            val tW =
                                                if (toolbarSizePx.width > 0) toolbarSizePx.width.toFloat() else 320f
                                            val tH =
                                                if (toolbarSizePx.height > 0) toolbarSizePx.height.toFloat() else 48f

                                            val minX: Float
                                            val maxX: Float
                                            val minY: Float
                                            val maxY: Float

                                            if (centerTopBarWithinBounds) {
                                                minX =
                                                    effectiveInsets.left.dp.toPx() + systemBarPadding.calculateStartPadding(
                                                        LayoutDirection.Ltr
                                                    ).toPx() + 8.dp.toPx()
                                                maxX = maxOf(
                                                    minX,
                                                    canvasWidthPx - tW - effectiveInsets.right.dp.toPx() - systemBarPadding.calculateEndPadding(
                                                        LayoutDirection.Ltr
                                                    ).toPx() - 8.dp.toPx()
                                                )
                                                minY =
                                                    effectiveInsets.top.dp.toPx() + systemBarPadding.calculateTopPadding()
                                                        .toPx() + 8.dp.toPx()
                                                maxY = maxOf(
                                                    minY,
                                                    canvasHeightPx - tH - effectiveInsets.bottom.dp.toPx() - systemBarPadding.calculateBottomPadding()
                                                        .toPx() - 8.dp.toPx()
                                                )
                                            } else {
                                                minX = 8.dp.toPx()
                                                maxX = maxOf(minX, canvasWidthPx - tW - 8.dp.toPx())
                                                minY = if (isFullscreen) {
                                                    if (cutoutPlacement.hasCenterCutout) cutoutTopOffsetDp.toPx() + 8.dp.toPx() else 8.dp.toPx()
                                                } else {
                                                    systemBarPadding.calculateTopPadding().toPx() + 8.dp.toPx()
                                                }
                                                maxY = maxOf(minY, canvasHeightPx - tH - 8.dp.toPx())
                                            }

                                            val currentBaseX = minX + (maxX - minX) * dragNormX
                                            val currentBaseY = minY + (maxY - minY) * dragNormY
                                            val targetBaseX = minX + (maxX - minX) * defaultNormX
                                            val targetBaseY = minY + (maxY - minY) * defaultNormY

                                            (currentBaseX - targetBaseX) to (currentBaseY - targetBaseY)
                                        }

                                        dragNormX = defaultNormX
                                        dragNormY = defaultNormY
                                        isMovedFromDefault = false

                                        coroutineScope.launch {
                                            animPixelOffset.snapTo(Offset(startDeltaX, startDeltaY))
                                            if (reduceMotion) {
                                                animPixelOffset.snapTo(Offset.Zero)
                                            } else {
                                                animPixelOffset.animateTo(
                                                    targetValue = Offset.Zero,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.RestartAlt,
                                        contentDescription = stringResource(R.string.toolbar_cd_reset_position),
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        },
                        dragHandleModifier = Modifier.pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    coroutineScope.launch { animPixelOffset.snapTo(Offset.Zero) }
                                    interactionSignal.tryEmit(Unit)
                                    triggerLongPressHaptic()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    interactionSignal.tryEmit(Unit)
                                    val tW =
                                        if (toolbarSizePx.width > 0) toolbarSizePx.width.toFloat() else 320f
                                    val tH =
                                        if (toolbarSizePx.height > 0) toolbarSizePx.height.toFloat() else 48f
                                    val spanX = maxOf(1f, canvasWidthPx - tW)
                                    val spanY = maxOf(1f, canvasHeightPx - tH)
                                    dragNormX = (dragNormX + dragAmount.x / spanX).coerceIn(0f, 1f)
                                    dragNormY = (dragNormY + dragAmount.y / spanY).coerceIn(0f, 1f)
                                    isMovedFromDefault =
                                        abs(dragNormX - defaultNormX) > 0.03f || abs(dragNormY - defaultNormY) > 0.03f
                                },
                                onDragEnd = {
                                    interactionSignal.tryEmit(Unit)
                                    triggerTickHaptic()
                                    isMovedFromDefault =
                                        abs(dragNormX - defaultNormX) > 0.03f || abs(dragNormY - defaultNormY) > 0.03f
                                },
                                onDragCancel = {}
                            )
                        },
                        dragHandleTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onInteraction = { interactionSignal.tryEmit(Unit) },
                        onHapticLongPress = triggerLongPressHaptic,
                        onHapticTick = triggerTickHaptic
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = {
                                        interactionSignal.tryEmit(Unit)
                                        isHeaderExpanded = true
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        coroutineScope.launch { animPixelOffset.snapTo(Offset.Zero) }
                                        interactionSignal.tryEmit(Unit)
                                        try {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } catch (_: Exception) {
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        interactionSignal.tryEmit(Unit)
                                        val tW = if (toolbarSizePx.width > 0) toolbarSizePx.width.toFloat() else 140f
                                        val tH = if (toolbarSizePx.height > 0) toolbarSizePx.height.toFloat() else 36f
                                        val spanX = maxOf(1f, canvasWidthPx - tW)
                                        val spanY = maxOf(1f, canvasHeightPx - tH)
                                        dragNormX = (dragNormX + dragAmount.x / spanX).coerceIn(0f, 1f)
                                        dragNormY = (dragNormY + dragAmount.y / spanY).coerceIn(0f, 1f)
                                        isMovedFromDefault =
                                            abs(dragNormX - defaultNormX) > 0.03f || abs(dragNormY - defaultNormY) > 0.03f
                                    },
                                    onDragEnd = {
                                        interactionSignal.tryEmit(Unit)
                                        try {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } catch (_: Exception) {
                                        }
                                        isMovedFromDefault =
                                            abs(dragNormX - defaultNormX) > 0.03f || abs(dragNormY - defaultNormY) > 0.03f
                                    },
                                    onDragCancel = {}
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showTitle) {
                            val reduceMotion = LocalMotionPreferences.current.reduceAnimations
                            Box(contentAlignment = Alignment.Center) {
                                AnimatedContent(
                                    targetState = currentTitleState,
                                    transitionSpec = {
                                        M3Transitions.forwardBackward<TitleDisplayState>(
                                            isForward = isForwardSwitch,
                                            slideOffsetPx = sharedAxisOffsetPx,
                                            reduceAnimations = reduceMotion
                                        )(this)
                                    },
                                    label = "collapsedWindowTitleSwitchTransition"
                                ) { targetTitleState ->
                                    val titleText = if (targetTitleState.isDirty) "*${targetTitleState.cleanTitle}" else targetTitleState.cleanTitle
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = targetTitleState.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = titleText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = stringResource(R.string.cd_expand_toolbar),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
