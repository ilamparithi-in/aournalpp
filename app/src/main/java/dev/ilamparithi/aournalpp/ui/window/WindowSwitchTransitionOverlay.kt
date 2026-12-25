package dev.ilamparithi.aournalpp.ui.window

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

/**
 * Transition overlay displayed over `LorieView` while switching between fullscreen document windows.
 *
 * Uses Material 3's Android **Forward and backward** screen transition pattern via
 * [M3Transitions.forwardBackward] (`30dp` short horizontal slide + clean sequential fade,
 * zero spring bounce) backed by the configured desktop wallpaper so Openbox window activation
 * underneath is never exposed mid-frame (ADR 0017).
 *
 * Purely visual: window activation is dispatched immediately by `WorkspaceWindowCoordinator`
 * via `X11CommandExecutor`, so rapid Alt+Tab taps never double-fire `ACTIVATE`.
 */
@Composable
fun WindowSwitchTransitionOverlay(
    sequence: Int,
    outgoingBitmap: Bitmap?,
    outgoingIsFullViewport: Boolean,
    incomingBitmap: Bitmap?,
    incomingIsFullViewport: Boolean,
    targetTitle: String,
    targetIcon: ImageVector,
    wallpaperBitmap: ImageBitmap,
    isForward: Boolean,
    onTransitionFinished: (Int) -> Unit
) {
    val completedFlag = remember(sequence) { AtomicBoolean(false) }
    var animationState by remember(sequence) { mutableIntStateOf(0) }
    val transition = updateTransition(targetState = animationState, label = "WindowSwitchForwardBackward")

    fun finishOnce() {
        if (completedFlag.compareAndSet(false, true)) {
            onTransitionFinished(sequence)
        }
    }

    LaunchedEffect(sequence) {
        animationState = 1
    }

    // Complete cleanly once M3 forward/backward transition reaches its target state
    LaunchedEffect(transition.currentState, transition.targetState, sequence) {
        if (transition.currentState == 1 && transition.targetState == 1) {
            finishOnce()
        }
    }

    // Safety fallback timeout (longer than 300ms transition duration) with idempotent guard
    LaunchedEffect(sequence) {
        delay(650.milliseconds)
        finishOnce()
    }

    // Touch barrier so gestures do not hit the X11 surface mid-transition
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        Image(
            bitmap = wallpaperBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        val reduceMotion = LocalMotionPreferences.current.reduceAnimations
        val slideOffsetPx = M3Transitions.rememberSharedAxisOffsetPx()
        transition.AnimatedContent(
            transitionSpec = M3Transitions.forwardBackward(
                isForward = isForward,
                slideOffsetPx = slideOffsetPx,
                reduceAnimations = reduceMotion
            ),
            contentKey = { it },
            modifier = Modifier.fillMaxSize()
        ) { targetStep ->
            val displayBitmap = if (targetStep == 0) outgoingBitmap else incomingBitmap
            val isFullViewport = if (targetStep == 0) outgoingIsFullViewport else incomingIsFullViewport
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (displayBitmap != null && !displayBitmap.isRecycled) {
                    Image(
                        bitmap = displayBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = if (isFullViewport) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (targetStep == 1) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = targetIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(56.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = targetTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
