package dev.ilamparithi.aournalpp.ui.onboarding

import androidx.compose.animation.*
import dev.ilamparithi.aournalpp.ui.animation.AppAnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.backup.model.TransferItem
import dev.ilamparithi.aournalpp.backup.model.TransferStatus
import dev.ilamparithi.aournalpp.ui.BootstrapState
import dev.ilamparithi.aournalpp.ui.ExpressiveHeroSpinner
import dev.ilamparithi.aournalpp.utils.FormatUtils
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

enum class OnboardingPillMode {
    LINUX_EXTRACTION,
    CLOUD_SYNC,
    HIDDEN
}

fun selectOnboardingPillMode(
    bootstrapState: BootstrapState,
    isCloudSyncRunning: Boolean,
    hasCloudSyncItems: Boolean,
    isCloudSyncDismissed: Boolean,
    isBootstrapReadyDismissed: Boolean
): OnboardingPillMode {
    if (bootstrapState !is BootstrapState.Ready) {
        return OnboardingPillMode.LINUX_EXTRACTION
    }
    if (isCloudSyncRunning || (hasCloudSyncItems && !isCloudSyncDismissed)) {
        return OnboardingPillMode.CLOUD_SYNC
    }
    return if (isBootstrapReadyDismissed) OnboardingPillMode.HIDDEN else OnboardingPillMode.LINUX_EXTRACTION
}

@Composable
fun OnboardingExtractionBottomPill(
    state: BootstrapState,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    isCloudSyncRunning: Boolean = false,
    cloudSyncStatusMessage: String? = null,
    cloudTransferItems: List<TransferItem> = emptyList()
) {
    val installingState = state as? BootstrapState.Installing
    val progress = installingState?.progress
    val isReady = state is BootstrapState.Ready
    val isError = state is BootstrapState.Error

    val totalCount = cloudTransferItems.size
    val completedCount = cloudTransferItems.count {
        it.status == TransferStatus.COMPLETED || it.status == TransferStatus.SKIPPED
    }
    val failedCount = cloudTransferItems.count { it.status == TransferStatus.FAILED }
    val activeCount = cloudTransferItems.count { it.status == TransferStatus.IN_PROGRESS }
    val queuedCount = cloudTransferItems.count { it.status == TransferStatus.QUEUED }
    val hasCloudItems = totalCount > 0
    val isCloudDone = !isCloudSyncRunning && hasCloudItems
    val cloudProgressPct = if (totalCount > 0) {
        ((completedCount + failedCount).toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    } else {
        -1f
    }
    val activeFileName = cloudTransferItems
        .firstOrNull { it.status == TransferStatus.IN_PROGRESS }
        ?.fileName

    // Auto-dismiss "Linux environment ready" 10 seconds after completion
    var isReadyDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state is BootstrapState.Ready) {
            delay(10.seconds)
            isReadyDismissed = true
        } else {
            isReadyDismissed = false
        }
    }

    // Auto-dismiss finished cloud sync summary 10 seconds after completion (if no errors)
    var isCloudDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(isCloudSyncRunning, hasCloudItems, failedCount) {
        if (isCloudSyncRunning) {
            isCloudDismissed = false
        } else if (hasCloudItems && failedCount == 0) {
            delay(10.seconds)
            isCloudDismissed = true
        } else if (!hasCloudItems) {
            isCloudDismissed = false
        }
    }

    val pillMode = selectOnboardingPillMode(
        bootstrapState = state,
        isCloudSyncRunning = isCloudSyncRunning,
        hasCloudSyncItems = hasCloudItems,
        isCloudSyncDismissed = isCloudDismissed,
        isBootstrapReadyDismissed = isReadyDismissed
    )

    AppAnimatedVisibility(
        visible = pillMode != OnboardingPillMode.HIDDEN,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        val showCloud = pillMode == OnboardingPillMode.CLOUD_SYNC
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // Collapsed Minimal Pill Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (showCloud) {
                            when {
                                failedCount > 0 && !isCloudSyncRunning -> Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                isCloudDone -> Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                else -> ExpressiveHeroSpinner(
                                    size = 20.dp,
                                    icon = Icons.Default.CloudDownload,
                                    iconDescription = null
                                )
                            }
                        } else if (isReady) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else if (isError) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            ExpressiveHeroSpinner(
                                size = 20.dp,
                                icon = Icons.Default.Sync,
                                iconDescription = null
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(
                            text = if (showCloud) {
                                when {
                                    failedCount > 0 && !isCloudSyncRunning -> androidx.compose.ui.res.pluralStringResource(
                                        R.plurals.pill_cloud_sync_issue,
                                        failedCount,
                                        failedCount
                                    )
                                    isCloudDone -> androidx.compose.ui.res.pluralStringResource(
                                        R.plurals.pill_cloud_sync_done,
                                        completedCount,
                                        completedCount
                                    )
                                    hasCloudItems -> androidx.compose.ui.res.stringResource(
                                        R.string.pill_cloud_sync_progress,
                                        completedCount,
                                        totalCount,
                                        FormatUtils.formatNumber(cloudProgressPct * 100f, maxDecimals = 0)
                                    )
                                    else -> cloudSyncStatusMessage
                                        ?: androidx.compose.ui.res.stringResource(R.string.pill_cloud_sync_discovering)
                                }
                            } else {
                                when {
                                    isReady -> androidx.compose.ui.res.stringResource(R.string.pill_env_ready)
                                    isError -> androidx.compose.ui.res.stringResource(R.string.pill_env_issue)
                                    progress != null -> androidx.compose.ui.res.stringResource(
                                        R.string.pill_setting_up,
                                        FormatUtils.formatNumber(progress.percentage, maxDecimals = 0)
                                    )
                                    else -> androidx.compose.ui.res.stringResource(R.string.pill_preparing)
                                }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if ((showCloud && failedCount > 0 && !isCloudSyncRunning) || (!showCloud && isError)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = if (isExpanded) androidx.compose.ui.res.stringResource(R.string.action_hide)
                        else androidx.compose.ui.res.stringResource(R.string.action_details),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                // Compact progress bar under minimal header when active
                if (showCloud) {
                    if (isCloudSyncRunning) {
                        Spacer(modifier = Modifier.height(6.dp))
                        if (cloudProgressPct >= 0f) {
                            LinearProgressIndicator(
                                progress = { cloudProgressPct },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                } else if (!isReady && !isError) {
                    Spacer(modifier = Modifier.height(6.dp))
                    if (progress != null) {
                        val percentage = (progress.percentage / 100f).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { percentage },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }

                // Expandable Detailed Card
                AppAnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.padding(bottom = 10.dp))

                        if (showCloud) {
                            if (hasCloudItems) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(
                                        R.string.pill_cloud_sync_stats,
                                        activeCount,
                                        queuedCount,
                                        completedCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!activeFileName.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(R.string.pill_current_file, activeFileName),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Text(
                                    text = cloudSyncStatusMessage
                                        ?: androidx.compose.ui.res.stringResource(R.string.pill_cloud_sync_discovering),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(R.string.pill_cloud_sync_open_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (progress != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pill_extracted_size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${progress.extractedBytes / (1024 * 1024)} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pill_current_file, progress.currentFile),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (isReady) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pill_ready_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (isError) {
                            val err = state.throwable
                            Text(
                                text = androidx.compose.ui.res.stringResource(
                                    dev.ilamparithi.aournalpp.R.string.pill_error_prefix,
                                    err.message ?: "Unknown extraction error"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pill_unpacking_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = androidx.compose.ui.res.stringResource(dev.ilamparithi.aournalpp.R.string.pill_tap_collapse),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
