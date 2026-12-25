package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.M3VerticalExpandContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

/** Duration tiers matching Android `Toast.LENGTH_SHORT` / `Toast.LENGTH_LONG`. */
enum class ToastDuration(val millis: Long) {
    SHORT(2000L),
    LONG(3500L)
}

/** Immutable queued in-app toast payload. */
data class ToastMessage(
    val id: Long,
    val text: String,
    val duration: ToastDuration
)

/**
 * Pure, Host-JVM-testable FIFO queue controller backing [AppToastHost] (ADR 0018).
 * Replaces Android's SystemUI-locked `Toast.makeText` inside Aournal++'s Compose windows
 * so every toast uses the M3 vertical-expand animation and honors Reduce Animations.
 */
class AppToastQueue {
    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val pending = ArrayDeque<ToastMessage>()
    private val _current = MutableStateFlow<ToastMessage?>(null)
    val current: StateFlow<ToastMessage?> = _current.asStateFlow()

    /**
     * Enqueues [text] with [duration]. Suppresses consecutive duplicate messages matching
     * either the currently displayed toast or the tail of the pending queue.
     */
    fun show(text: String, duration: ToastDuration = ToastDuration.SHORT) {
        if (text.isBlank()) return
        synchronized(lock) {
            val active = _current.value
            val tail = pending.peekLast()
            if ((active != null && active.text == text && pending.isEmpty()) ||
                (tail != null && tail.text == text)
            ) {
                return
            }
            val msg = ToastMessage(id = nextId.getAndIncrement(), text = text, duration = duration)
            if (active == null) {
                _current.value = msg
            } else {
                pending.addLast(msg)
            }
        }
    }

    /** Dismisses the currently displayed toast (if matching [expectedId] or null) and advances. */
    fun dismissCurrent(expectedId: Long? = null) {
        synchronized(lock) {
            val active = _current.value ?: return
            if (expectedId != null && active.id != expectedId) return
            _current.value = pending.pollFirst()
        }
    }

    private val _activeDialogCount = MutableStateFlow(0)
    val activeDialogCount: StateFlow<Int> = _activeDialogCount.asStateFlow()

    /** Increments active modal dialog window count so root [AppToastHost] yields to the top dialog. */
    fun onDialogWindowShown() {
        synchronized(lock) { _activeDialogCount.value = _activeDialogCount.value + 1 }
    }

    /** Decrements active modal dialog window count when a dialog window leaves composition. */
    fun onDialogWindowHidden() {
        synchronized(lock) { _activeDialogCount.value = (_activeDialogCount.value - 1).coerceAtLeast(0) }
    }

    /** Clears all pending and current messages. */
    fun clear() {
        synchronized(lock) {
            pending.clear()
            _current.value = null
        }
    }
}

/**
 * Default per-process toast controller (`:main` and `:canvas` each maintain their own
 * overlay queue inside their own Activity windows without IPC overhead).
 */
object AppToastController {
    val defaultQueue = AppToastQueue()

    val current: StateFlow<ToastMessage?> get() = defaultQueue.current
    val activeDialogCount: StateFlow<Int> get() = defaultQueue.activeDialogCount

    fun show(text: String, duration: ToastDuration = ToastDuration.SHORT) {
        defaultQueue.show(text, duration)
    }

    fun dismissCurrent(expectedId: Long? = null) {
        defaultQueue.dismissCurrent(expectedId)
    }

    fun onDialogWindowShown() = defaultQueue.onDialogWindowShown()
    fun onDialogWindowHidden() = defaultQueue.onDialogWindowHidden()
}

/**
 * Root-level overlay rendering [AppToastController] messages using the exact same
 * [M3VerticalExpandContainer] (`M3Transitions.SnackbarVerticalExpand`, `AnchorEdge.BOTTOM`)
 * as [AppSnackbarHost].
 */
@Composable
fun AppToastHost(
    modifier: Modifier = Modifier,
    queue: AppToastQueue = AppToastController.defaultQueue,
    isDialogHost: Boolean = false
) {
    val activeDialogCount by queue.activeDialogCount.collectAsState()
    if (!isDialogHost && activeDialogCount > 0) return

    val current by queue.current.collectAsState()
    val accessibilityManager = LocalAccessibilityManager.current

    var displayedMessage by remember { mutableStateOf<ToastMessage?>(null) }
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(current?.id) {
        val next = current
        if (next != null) {
            displayedMessage = next
            isVisible = true
            val timeoutMs = accessibilityManager?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = next.duration.millis,
                containsIcons = false,
                containsText = true,
                containsControls = false
            ) ?: next.duration.millis
            delay(timeoutMs)
            isVisible = false
            // Allow exit transition to finish before advancing to the next message
        } else {
            isVisible = false
        }
    }

    val active = displayedMessage ?: return

    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        M3VerticalExpandContainer(
            visible = isVisible,
            spec = M3Transitions.SnackbarVerticalExpand,
            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            shadowElevation = 6.dp,
            topCornerRadius = 24.dp,
            bottomCornerRadius = 24.dp,
            modifier = Modifier
                .widthIn(min = 120.dp, max = 420.dp)
                .semantics {
                    if (isVisible) {
                        liveRegion = LiveRegionMode.Polite
                    }
                    dismiss {
                        isVisible = false
                        true
                    }
                },
            onExitFinished = {
                if (!isVisible && displayedMessage?.id == active.id) {
                    val finishedId = active.id
                    displayedMessage = null
                    queue.dismissCurrent(finishedId)
                }
            }
        ) {
            Text(
                text = active.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
    }
}
