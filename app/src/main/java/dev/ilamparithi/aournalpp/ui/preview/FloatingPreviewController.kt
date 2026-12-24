package dev.ilamparithi.aournalpp.ui.preview

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.model.NoteDocument
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Supported drag action target regions when dragging during floating preview.
 */
enum class DragActionTarget {
    NONE,
    VIEW_PDF,
    EDIT_CANVAS
}

/**
 * Data describing the source preview to morph and float.
 */
data class FloatingPreviewData(
    val note: NoteDocument,
    val initialBounds: Rect,
    val initialCornerRadiusDp: Float = 16f,
    val thumbnailFile: File? = null,
    val folderColor: Color = Color(0xFF6750A4),
    val touchPositionInWindow: Offset = Offset.Unspecified
)

/**
 * Controller managing the lifecycle, visibility, drag offsets,
 * and action selection of the floating preview overlay.
 */
class FloatingPreviewController {
    private val _currentPreview = mutableStateOf<FloatingPreviewData?>(null)
    val currentPreview: State<FloatingPreviewData?> = _currentPreview

    private val _isFingerDown = mutableStateOf(false)
    val isFingerDown: State<Boolean> = _isFingerDown

    private val _dragDelta = mutableStateOf(Offset.Zero)
    val dragDelta: State<Offset> = _dragDelta

    private val _activeAction = mutableStateOf(DragActionTarget.NONE)
    val activeAction: State<DragActionTarget> = _activeAction

    private var onActionTriggeredCallback: ((NoteDocument, DragActionTarget) -> Unit)? = null

    fun registerActionCallback(callback: ((NoteDocument, DragActionTarget) -> Unit)?) {
        onActionTriggeredCallback = callback
    }

    fun showPreview(data: FloatingPreviewData) {
        _currentPreview.value = data
        _isFingerDown.value = true
        _dragDelta.value = Offset.Zero
        _activeAction.value = DragActionTarget.NONE
    }

    fun updateDrag(delta: Offset, isLandscape: Boolean, screenWidthPx: Float, screenHeightPx: Float) {
        if (!_isFingerDown.value) return
        _dragDelta.value = delta

        val threshold = if (isLandscape) {
            (screenWidthPx * 0.08f).coerceIn(48f, 150f)
        } else {
            (screenHeightPx * 0.06f).coerceIn(48f, 150f)
        }

        val newAction = if (isLandscape) {
            when {
                delta.x < -threshold -> DragActionTarget.VIEW_PDF
                delta.x > threshold -> DragActionTarget.EDIT_CANVAS
                else -> DragActionTarget.NONE
            }
        } else {
            when {
                delta.y < -threshold -> DragActionTarget.VIEW_PDF
                delta.y > threshold -> DragActionTarget.EDIT_CANVAS
                else -> DragActionTarget.NONE
            }
        }

        _activeAction.value = newAction
    }

    fun onFingerReleased(): DragActionTarget {
        _isFingerDown.value = false
        val finalAction = _activeAction.value
        val note = _currentPreview.value?.note
        if (finalAction != DragActionTarget.NONE && note != null) {
            onActionTriggeredCallback?.invoke(note, finalAction)
        }
        return finalAction
    }

    fun dismissImmediately() {
        _currentPreview.value = null
        _isFingerDown.value = false
        _dragDelta.value = Offset.Zero
        _activeAction.value = DragActionTarget.NONE
    }
}

val LocalFloatingPreviewController = compositionLocalOf<FloatingPreviewController> {
    error("No FloatingPreviewController provided. Wrap UI in FloatingPreviewHost.")
}

private enum class GesturePhase {
    TAP,
    CANCEL,
    LONG_PRESS
}

/**
 * Modifier to attach long-press floating preview behavior and drag-to-action gesture tracking.
 * - Tap: invokes [onClick].
 * - Long press: captures current window bounds, triggers haptic feedback,
 *   and holds the floating preview open.
 * - Drag while held in preview: tracks directional displacement to highlight action regions ("View as PDF" / "Edit in Xournal++").
 * - Release: executes chosen action if threshold is reached, or dismisses preview if neutral.
 */
fun Modifier.floatingPreviewLongPress(
    note: NoteDocument,
    thumbnailFile: File?,
    folderColor: Color = Color(0xFF6750A4),
    initialCornerRadiusDp: Float = 16f,
    onClick: () -> Unit,
    onLongPressFallback: (() -> Unit)? = null
): Modifier = this.then(
    FloatingPreviewLongPressElement(
        note = note,
        thumbnailFile = thumbnailFile,
        folderColor = folderColor,
        initialCornerRadiusDp = initialCornerRadiusDp,
        onClick = onClick,
        onLongPressFallback = onLongPressFallback
    )
)

private data class FloatingPreviewLongPressElement(
    val note: NoteDocument,
    val thumbnailFile: File?,
    val folderColor: Color,
    val initialCornerRadiusDp: Float,
    val onClick: () -> Unit,
    val onLongPressFallback: (() -> Unit)?
) : ModifierNodeElement<FloatingPreviewLongPressNode>() {
    override fun create(): FloatingPreviewLongPressNode = FloatingPreviewLongPressNode(
        note = note,
        thumbnailFile = thumbnailFile,
        folderColor = folderColor,
        initialCornerRadiusDp = initialCornerRadiusDp,
        onClick = onClick,
        onLongPressFallback = onLongPressFallback
    )

    override fun update(node: FloatingPreviewLongPressNode) {
        val shouldResetPointer =
            node.note.path != note.path ||
                node.note.lastModifiedMs != note.lastModifiedMs ||
                node.thumbnailFile?.absolutePath != thumbnailFile?.absolutePath
        node.note = note
        node.thumbnailFile = thumbnailFile
        node.folderColor = folderColor
        node.initialCornerRadiusDp = initialCornerRadiusDp
        node.onClick = onClick
        node.onLongPressFallback = onLongPressFallback
        if (shouldResetPointer) {
            node.resetPointerInput()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "floatingPreviewLongPress"
        properties["notePath"] = note.path
        properties["thumbnailPath"] = thumbnailFile?.absolutePath
        properties["initialCornerRadiusDp"] = initialCornerRadiusDp
    }
}

private class FloatingPreviewLongPressNode(
    var note: NoteDocument,
    var thumbnailFile: File?,
    var folderColor: Color,
    var initialCornerRadiusDp: Float,
    var onClick: () -> Unit,
    var onLongPressFallback: (() -> Unit)?
) : DelegatingNode(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var coords: LayoutCoordinates? = null

    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downPos = down.position
                val touchSlop = viewConfiguration.touchSlop
                val pointerType = down.type
                // Stylus handling:
                // 1. Long-press hold tolerance:
                // When holding a stylus down on glass for ~400-500ms, active digitizers capture minute
                // hand tremor and micro-jitter at high sampling rates. We give adequate slop tolerance
                // during the wait window so holding still does NOT prematurely cancel the long press.
                val isStylus = pointerType == PointerType.Stylus || pointerType == PointerType.Eraser
                val longPressSlop = if (isStylus) touchSlop * 1.5f else touchSlop

                // 2. Tap vs scroll/swipe rejection tolerance:
                // If released before long-press timeout, we check if the gesture was a quick flick/swipe.
                // A tighter slop for stylus ensures fast scrolling swipes are rejected and not mistaken for taps.
                val swipeRejectionSlop = if (isStylus) touchSlop * 0.5f else touchSlop

                var maxDist = 0f
                var previousAction = DragActionTarget.NONE

                // Detect long press timeout or cancellation from early movement / child consumption.
                // Use PointerEventPass.Final so parent scroll detectors have already consumed MOVEs.
                val gesturePhase = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            val isScrollSwipe = change != null && (change.isConsumed || maxDist > swipeRejectionSlop)
                            if (isScrollSwipe) {
                                return@withTimeoutOrNull GesturePhase.CANCEL
                            }
                            return@withTimeoutOrNull GesturePhase.TAP
                        }
                        if (change.isConsumed) {
                            return@withTimeoutOrNull GesturePhase.CANCEL
                        }
                        val dist = (change.position - downPos).getDistance()
                        maxDist = maxOf(maxDist, dist)
                        if (dist > longPressSlop) {
                            return@withTimeoutOrNull GesturePhase.CANCEL
                        }
                    }
                } ?: GesturePhase.LONG_PRESS

                when (gesturePhase) {
                    GesturePhase.TAP -> {
                        onClick()
                    }
                    GesturePhase.CANCEL -> {
                        // User swiped or moved beyond touch slop before long press.
                    }
                    GesturePhase.LONG_PRESS -> {
                        val controller = currentValueOf(LocalFloatingPreviewController)
                        val haptics = currentValueOf(LocalHapticFeedback)
                        val configuration = currentValueOf(LocalConfiguration)
                        val density = currentValueOf(LocalDensity)
                        val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
                        val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
                        val isLandscape = configuration.screenWidthDp >= configuration.screenHeightDp

                        try {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        } catch (_: Exception) {}

                        val currentBounds = coords?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero
                        val globalTouch = if (currentBounds != Rect.Zero) {
                            Offset(currentBounds.left + downPos.x, currentBounds.top + downPos.y)
                        } else {
                            downPos
                        }

                        controller.showPreview(
                            FloatingPreviewData(
                                note = note,
                                initialBounds = currentBounds,
                                initialCornerRadiusDp = initialCornerRadiusDp,
                                thumbnailFile = thumbnailFile,
                                folderColor = folderColor,
                                touchPositionInWindow = globalTouch
                            )
                        )
                        onLongPressFallback?.invoke()

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                val finalAction = controller.onFingerReleased()
                                if (finalAction != DragActionTarget.NONE) {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    } catch (_: Exception) {}
                                }
                                break
                            }

                            val delta = change.position - downPos
                            controller.updateDrag(delta, isLandscape, screenWidthPx, screenHeightPx)

                            val currentAction = controller.activeAction.value
                            if (currentAction != previousAction) {
                                if (currentAction != DragActionTarget.NONE) {
                                    try {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } catch (_: Exception) {}
                                }
                                previousAction = currentAction
                            }

                            change.consume()
                        }
                    }
                }
            }
        }
    )

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        coords = coordinates
    }

    override fun onDetach() {
        coords = null
    }

    fun resetPointerInput() {
        pointerInputNode.resetPointerInputHandler()
    }
}
