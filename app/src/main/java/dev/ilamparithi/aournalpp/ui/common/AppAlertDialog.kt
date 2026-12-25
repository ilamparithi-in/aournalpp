package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.M3VerticalExpandContainer

/**
 * Provides an animated dismiss helper inside [AppBasicAlertDialog] / [AppAlertDialog].
 * Calling `dismissDialog { showDialog = false }` plays the full exit collapse + scrim fade-out
 * before executing the lambda that removes the dialog window.
 */
val LocalDialogDismiss = compositionLocalOf<(() -> Unit) -> Unit> { { after -> after() } }

/**
 * Drop-in replacement for Compose Material 3's [androidx.compose.material3.AlertDialog]
 * delegating all window, scrim, toast-layer, and vertical-expand animation logic to
 * [AppBasicAlertDialog].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
    visible: Boolean = true
) {
    AppBasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.widthIn(min = 280.dp, max = 560.dp),
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = 6.dp,
        properties = properties,
        visible = visible
    ) {
        Column(modifier = Modifier.padding(DialogContentPadding)) {
            if (icon != null) {
                CompositionLocalProvider(LocalContentColor provides iconContentColor) {
                    Box(
                        modifier = Modifier
                            .padding(IconBottomPadding)
                            .align(Alignment.CenterHorizontally)
                    ) {
                        icon()
                    }
                }
            }
            if (title != null) {
                CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                        Box(
                            modifier = Modifier
                                .padding(TitleBottomPadding)
                                .align(
                                    if (icon == null) Alignment.Start
                                    else Alignment.CenterHorizontally
                                )
                        ) {
                            title()
                        }
                    }
                }
            }
            if (text != null) {
                CompositionLocalProvider(LocalContentColor provides textContentColor) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                        Box(
                            modifier = Modifier
                                .weight(weight = 1f, fill = false)
                                .padding(TextBottomPadding)
                                .align(Alignment.Start)
                        ) {
                            text()
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.End),
                contentAlignment = Alignment.CenterEnd
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.primary
                ) {
                    ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(ButtonsMainAxisSpacing),
                            verticalArrangement = Arrangement.spacedBy(ButtonsCrossAxisSpacing)
                        ) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Single reusable modal dialog host implementing the Android M3 enter/exit transition from
 * `GM3-Transitions-TransitionPatterns-7-1-v01.mp4` (left phone):
 * - Fixed width, crisp rounded corners expanding downward via [M3VerticalExpandContainer]
 *   (`M3Transitions.DialogVerticalExpand`, `AnchorEdge.TOP`).
 * - Clears Android's OS `DialogWindow` fade/zoom (`windowAnimations = 0`, `dimAmount = 0f`)
 *   and drives a synchronized Compose scrim fade instead.
 * - On Back / tap-outside dismiss, plays the collapse + scrim fade-out before invoking [onDismissRequest].
 * - Mounts [AppToastHost] inside the dialog window so active toasts render crisp above the scrim.
 * - Automatically degrades to a short non-spatial fade when `reduceAnimations` is true.
 */
@Composable
fun AppBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    shadowElevation: Dp = 6.dp,
    properties: DialogProperties = DialogProperties(),
    visible: Boolean = true,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    var shouldMount by remember { mutableStateOf(visible) }
    var isVisible by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }
    var pendingDismissAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(visible) {
        if (visible) {
            pendingDismissAction = null
            isDismissing = false
            shouldMount = true
        } else if (shouldMount && !isDismissing) {
            if (!isVisible) {
                shouldMount = false
            } else {
                isDismissing = true
                isVisible = false
            }
        }
    }

    if (!shouldMount) return

    DisposableEffect(Unit) {
        AppToastController.onDialogWindowShown()
        onDispose { AppToastController.onDialogWindowHidden() }
    }

    val requestAnimatedDismiss: (() -> Unit) -> Unit = { afterDismiss ->
        if (!isDismissing) {
            if (!isVisible) {
                shouldMount = false
                afterDismiss()
            } else {
                pendingDismissAction = afterDismiss
                isDismissing = true
                isVisible = false
            }
        }
    }

    val scrimDurationMs = M3Transitions.DialogVerticalExpand.durationMs(
        isEntering = isVisible,
        reduceAnimations = reduceMotion
    )
    val scrimEasing = if (isVisible) {
        M3Transitions.StandardDecelerateEasing
    } else {
        M3Transitions.StandardAccelerateEasing
    }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (isVisible) 0.32f else 0f,
        animationSpec = tween(durationMillis = scrimDurationMs, easing = scrimEasing),
        label = "dialogScrimAlpha"
    )

    val customProperties = remember(properties) {
        DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = false,
            securePolicy = properties.securePolicy,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    }

    Dialog(
        onDismissRequest = { if (properties.dismissOnBackPress) requestAnimatedDismiss(onDismissRequest) },
        properties = customProperties
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            if (window != null) {
                window.setWindowAnimations(0)
                window.setDimAmount(0f)
            }
        }
        // Trigger enter strictly AFTER the DialogWindow's own view is attached & has drawn a frame,
        // so cold window creation never eats the start of the 300ms animation.
        LaunchedEffect(dialogView, visible) {
            if (!visible) return@LaunchedEffect
            if (!dialogView.isAttachedToWindow) {
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                    val listener = object : android.view.View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: android.view.View) {
                            v.removeOnAttachStateChangeListener(this)
                            if (cont.isActive) cont.resumeWith(Result.success(Unit))
                        }

                        override fun onViewDetachedFromWindow(v: android.view.View) {
                            v.removeOnAttachStateChangeListener(this)
                            if (cont.isActive) cont.cancel()
                        }
                    }
                    dialogView.addOnAttachStateChangeListener(listener)
                    cont.invokeOnCancellation { dialogView.removeOnAttachStateChangeListener(listener) }
                }
            }
            withFrameNanos { }
            if (!isDismissing && visible) {
                isVisible = true
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = properties.dismissOnClickOutside && !isDismissing
                ) { requestAnimatedDismiss(onDismissRequest) },
            contentAlignment = Alignment.Center
        ) {
            M3VerticalExpandContainer(
                visible = isVisible,
                spec = M3Transitions.DialogVerticalExpand,
                anchorEdge = M3Transitions.AnchorEdge.TOP,
                shape = shape,
                containerColor = containerColor,
                tonalElevation = tonalElevation,
                shadowElevation = shadowElevation,
                topCornerRadius = 28.dp,
                bottomCornerRadius = 28.dp,
                modifier = modifier
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                onExitFinished = {
                    if (isDismissing) {
                        val action = pendingDismissAction
                        pendingDismissAction = null
                        if (!visible) {
                            shouldMount = false
                        }
                        action?.invoke()
                    }
                }
            ) {
                Box {
                    CompositionLocalProvider(LocalDialogDismiss provides requestAnimatedDismiss) {
                        content()
                    }
                    // Swallow double-taps while the exit collapse animation is running.
                    if (isDismissing) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        )
                    }
                }
            }
            AppToastHost(isDialogHost = true)
        }
    }
}

private val DialogContentPadding = PaddingValues(all = 24.dp)
private val IconBottomPadding = PaddingValues(bottom = 16.dp)
private val TitleBottomPadding = PaddingValues(bottom = 16.dp)
private val TextBottomPadding = PaddingValues(bottom = 24.dp)
private val ButtonsMainAxisSpacing = 8.dp
private val ButtonsCrossAxisSpacing = 12.dp
