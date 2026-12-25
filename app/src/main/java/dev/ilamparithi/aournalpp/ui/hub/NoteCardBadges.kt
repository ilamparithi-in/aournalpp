package dev.ilamparithi.aournalpp.ui.hub

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R

import androidx.compose.foundation.background

/**
 * Pinned indicator badge for note and folder cards.
 */
@Composable
fun PinnedBadge(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    iconSize: Dp = 15.dp,
    contentDescription: String = stringResource(R.string.action_pin_note)
) {
    Box(
        modifier = modifier
            .size(size)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.PushPin,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Selection checkbox badge indicator for multi-selection mode on note cards.
 */
@Composable
fun SelectionCheckboxBadge(
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    onClick: (() -> Unit)? = null,
    contentDescription: String = stringResource(R.string.action_confirm)
) {
    val clickableModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }

    val borderModifier = if (isSelected) {
        Modifier
    } else {
        Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
    }

    Box(
        modifier = clickableModifier
            .size(size)
            .then(borderModifier)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding((size * 0.18f).coerceAtLeast(3.dp))
            )
        }
    }
}
