package dev.ilamparithi.aournalpp.ui

import androidx.compose.ui.res.pluralStringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.model.NoteFileType

fun getFileTypeColor(fileType: NoteFileType): Color {
    return when (fileType) {
        NoteFileType.XOPP -> Color(0xFF3F51B5) // Indigo Blue (.xopp)
        NoteFileType.XOJ -> Color(0xFFE65100)  // Deep Orange / Warm Amber (.xoj)
        NoteFileType.PDF -> Color(0xFFD32F2F)  // Crimson Red (.pdf)
        NoteFileType.OGG -> AudioBadgeContainerColor // Teal (.ogg audio recording)
    }
}

private val AudioBadgeContainerColor = Color(0xFF00796B)
private val AudioMissingBadgeContainerColor = Color(0xFFC62828)
private val EmptyBadgeContainerColor = Color(0xFF546E7A)

/**
 * Compact pill badge shown on `.xopp`/`.xoj` note cards that remain unmodified and empty
 * (single blank solid page with no strokes, text, images, audio, or extra layers).
 */
@Composable
fun NoteEmptyBadge(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp,
    compact: Boolean = false
) {
    val label = stringResource(R.string.badge_note_empty)
    val a11yText = stringResource(R.string.cd_note_empty)
    val fontSize = if (compact) 9f else 10f

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = EmptyBadgeContainerColor.copy(alpha = 0.90f),
        modifier = modifier.semantics { contentDescription = a11yText }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = fontSize.sp,
            modifier = Modifier.padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun FileTypePill(
    fileType: NoteFileType,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp,
    fontSize: Float = 10f
) {
    val badgeColor = getFileTypeColor(fileType)
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = badgeColor.copy(alpha = 0.90f),
        modifier = modifier
    ) {
        Text(
            text = fileType.displayName, // ".xopp", ".xoj", ".pdf"
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontSize = fontSize.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * Vector headphone badge shown on `.xopp`/`.xoj` note cards that have linked audio.
 * Switches to a warning color with an exclamation mark beside the headphone icon when
 * any referenced `.ogg` recording is missing from the configured `audioFolder` (ADR 0023 § 6).
 */
@Composable
fun NoteAudioBadge(
    audioCount: Int,
    missingAudioCount: Int,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp,
    compact: Boolean = false
) {
    if (audioCount <= 0) return
    val hasMissing = missingAudioCount > 0
    val bgColor = if (hasMissing) AudioMissingBadgeContainerColor else AudioBadgeContainerColor
    val a11yText = if (hasMissing) {
        pluralStringResource(R.plurals.cd_note_missing_audio, audioCount, audioCount, missingAudioCount)
    } else {
        pluralStringResource(R.plurals.cd_note_has_audio, audioCount, audioCount)
    }
    val iconSize = if (compact) 11.dp else 12.dp
    val fontSize = if (compact) 9f else 10f

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = bgColor.copy(alpha = 0.92f),
        modifier = modifier.semantics { contentDescription = a11yText }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 4.dp else 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Headphones,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
            if (hasMissing) {
                Icon(
                    imageVector = Icons.Default.PriorityHigh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            } else if (audioCount > 1) {
                Text(
                    text = audioCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = fontSize.sp
                )
            }
        }
    }
}
