package dev.ilamparithi.aournalpp.ui.common

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/**
 * Descriptor for a single view mode option displayed in [ViewModeCycleButton].
 */
data class ViewModeOption<T>(
    val mode: T,
    @StringRes val labelRes: Int,
    val icon: ImageVector
)

/**
 * Pure helper returning the next [ViewModeOption] in [options], wrapping around to the first item.
 * If [currentMode] is not present in [options], returns the first option.
 */
fun <T> nextViewModeOption(
    currentMode: T,
    options: List<ViewModeOption<T>>
): ViewModeOption<T> {
    require(options.isNotEmpty()) { "View mode options must not be empty" }
    val currentIndex = options.indexOfFirst { it.mode == currentMode }
    return options[(currentIndex + 1) % options.size]
}

/**
 * Shared cycling icon button for switching between view modes (used in Notes Home and Home Recent Notes).
 * Displays the currently selected mode's icon and tooltip, advances to the next mode on tap,
 * and shows a short system [Toast] announcing the newly selected mode name.
 */
@Composable
fun <T> ViewModeCycleButton(
    currentMode: T,
    options: List<ViewModeOption<T>>,
    onModeSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOption = options.firstOrNull { it.mode == currentMode } ?: options.first()
    val currentLabel = stringResource(currentOption.labelRes)

    AppIconButton(
        onClick = {
            val nextOption = nextViewModeOption(currentMode, options)
            onModeSelected(nextOption.mode)
            Toast.makeText(
                context,
                context.getString(nextOption.labelRes),
                Toast.LENGTH_SHORT
            ).show()
        },
        tooltip = currentLabel,
        modifier = modifier
    ) {
        Icon(
            imageVector = currentOption.icon,
            contentDescription = currentLabel
        )
    }
}
