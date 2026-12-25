package dev.ilamparithi.aournalpp.ui.cloud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import dev.ilamparithi.aournalpp.backup.queue.FileTransferQueueManager
import dev.ilamparithi.aournalpp.backup.security.CredentialsVault
import dev.ilamparithi.aournalpp.ui.common.AppTooltipBox
import dev.ilamparithi.aournalpp.utils.minTouchTarget

internal enum class QuickSyncAction {
    OPEN_ACTIVE_TRANSFERS,
    TRIGGER_SYNC
}

/**
 * Pure decision helper determining what tapping [QuickSyncButton] should do.
 * While a sync is active, tapping navigates to active transfers instead of starting another sync.
 */
internal fun resolveQuickSyncAction(isSyncing: Boolean): QuickSyncAction =
    if (isSyncing) QuickSyncAction.OPEN_ACTIVE_TRANSFERS else QuickSyncAction.TRIGGER_SYNC

/**
 * Pure helper counting transfers that are currently active or queued.
 */
internal fun countActiveTransfers(items: List<TransferItem>): Int =
    items.count { it.status == TransferStatus.IN_PROGRESS || it.status == TransferStatus.QUEUED }

@Composable
fun QuickSyncButton(
    modifier: Modifier = Modifier,
    onSyncFinished: ((String) -> Unit)? = null,
    onOpenActiveTransfers: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val vault = remember { CredentialsVault.getInstance(context) }
    val prefs = remember { dev.ilamparithi.aournalpp.backup.worker.BackupPreferences(context) }
    val isSyncRunningByManager by FileTransferQueueManager.isSyncRunning.collectAsStateWithLifecycle()

    val activeCountFlow = remember {
        FileTransferQueueManager.items
            .map(::countActiveTransfers)
            .distinctUntilChanged()
    }
    val initialActiveCount = remember {
        countActiveTransfers(FileTransferQueueManager.items.value)
    }
    val activeCount by activeCountFlow.collectAsStateWithLifecycle(initialValue = initialActiveCount)

    val isSyncing = activeCount > 0 || isSyncRunningByManager

    // Keep as State<Float> and read strictly inside graphicsLayer so spinning stays in the draw layer
    val rotationState: State<Float>? = if (isSyncing) {
        val infiniteTransition = dev.ilamparithi.aournalpp.ui.animation.rememberAppInfiniteTransition(label = "quickSyncSpin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "quickSyncRotation"
        )
    } else {
        null
    }

    val syncTooltip = if (isSyncing) {
        stringResource(R.string.cd_view_active_transfers)
    } else {
        stringResource(R.string.cd_quick_sync)
    }

    val extraEndPadding = when {
        activeCount >= 100 -> 10.dp
        activeCount >= 10 -> 4.dp
        else -> 0.dp
    }

    AppTooltipBox(tooltipText = syncTooltip) {
        // Use a non-clipped Box instead of IconButton so multi-digit transfer count badges
        // are never clipped by IconButton's circular state-layer clip.
        Box(
            modifier = modifier
                .padding(end = extraEndPadding)
                .minTouchTarget()
                .semantics {
                    role = Role.Button
                    contentDescription = syncTooltip
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 20.dp),
                    onClick = {
                        try {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        } catch (_: Exception) {}

                        when (resolveQuickSyncAction(isSyncing)) {
                            QuickSyncAction.OPEN_ACTIVE_TRANSFERS -> {
                                onOpenActiveTransfers?.invoke()
                            }
                            QuickSyncAction.TRIGGER_SYNC -> {
                                if (!vault.hasActiveEnabledServices()) {
                                    onSyncFinished?.invoke("No active cloud services configured")
                                    return@clickable
                                }

                                val netCheck = dev.ilamparithi.aournalpp.utils.NetworkUtils.checkSyncNetworkPreconditions(
                                    context,
                                    wifiOnly = prefs.isWifiOnlyEnabled
                                )
                                if (!netCheck.canSync) {
                                    onSyncFinished?.invoke(netCheck.errorMessage ?: "Network not available")
                                    return@clickable
                                }

                                dev.ilamparithi.aournalpp.backup.worker.BackupScheduler.triggerImmediateSync(
                                    context,
                                    wifiOnly = prefs.isWifiOnlyEnabled
                                )
                                onSyncFinished?.invoke("Synchronization queued in background...")
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            BadgedBox(
                badge = {
                    if (activeCount > 0) {
                        Badge {
                            Text(
                                text = activeCount.toString(),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = if (isSyncing) Icons.Default.Sync else Icons.Default.CloudDone,
                    contentDescription = null,
                    tint = if (isSyncing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            rotationZ = if (isSyncing) rotationState?.value ?: 0f else 0f
                        }
                )
            }
        }
    }
}
