package dev.ilamparithi.aournalpp.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.AppLogoBadge
import dev.ilamparithi.aournalpp.ui.cloud.QuickSyncButton

/**
 * Top app bar for the Home screen, featuring the app title/badge and quick sync action.
 */
@Composable
fun HomeTopAppBar(
    isWideOrLandscape: Boolean,
    onSyncFinished: (String) -> Unit,
    onOpenActiveTransfers: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Suppress the "A" logo badge in landscape/wide mode (where the navigation rail is on the left)
                if (!isWideOrLandscape) {
                    AppLogoBadge(
                        size = 36.dp,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        actions = {
            QuickSyncButton(
                onSyncFinished = onSyncFinished,
                onOpenActiveTransfers = onOpenActiveTransfers
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = modifier
    )
}
