package dev.ilamparithi.aournalpp.ui.settings.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.R
import dev.ilamparithi.aournalpp.ui.common.AppDropdownMenuItem
import dev.ilamparithi.aournalpp.ui.common.AppExposedDropdownMenu
import dev.ilamparithi.aournalpp.utils.a11yHeading
import dev.ilamparithi.aournalpp.utils.minTouchTarget
import kotlin.math.abs

/**
 * Shared design tokens for the unified Material 3 Expressive Settings experience.
 *
 * Enforces:
 * - Gestalt proximity: [SectionHeaderToCardGap] (8dp) vs [SectionSpacing] (24dp) (3:1 ratio).
 * - Canonical M3 List-Detail readable measure: [DetailMaxWidth] (840dp).
 * - Uniform horizontal rhythm across rows, headers, switches, sliders, and actions.
 */
object SettingsTokens {
    val DetailMaxWidth: Dp = 840.dp
    val ScreenHorizontalPadding: Dp = 16.dp
    val ScreenVerticalPadding: Dp = 12.dp
    val BottomContentPadding: Dp = 32.dp
    val SectionHeaderToCardGap: Dp = 8.dp
    val SectionSpacing: Dp = 24.dp
    val CardCornerRadius: Dp = 24.dp
    val RowHorizontalPadding: Dp = 16.dp
    val RowVerticalPadding: Dp = 12.dp
    val IconBadgeSize: Dp = 40.dp
    val IconBadgeGap: Dp = 14.dp
    val IconIndentStart: Dp = IconBadgeSize + IconBadgeGap // 54.dp
    val IndentedDividerStart: Dp = RowHorizontalPadding + IconIndentStart // 70.dp
    const val DividerAlpha: Float = 0.35f
    const val DisabledAlpha: Float = 0.55f
}

/**
 * Standardized Settings TopAppBar with bold accessible heading and consistent surface color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTopAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.a11yHeading()
                )
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.minTouchTarget()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

/**
 * Lazy, centered detail-pane scroll container enforcing the M3 840dp readable width cap
 * and uniform 24dp inter-section spacing. Replaces eager Column + verticalScroll to eliminate
 * category-switch composition jank.
 */
@Composable
fun SettingsLazyPage(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(
        start = SettingsTokens.ScreenHorizontalPadding,
        end = SettingsTokens.ScreenHorizontalPadding,
        top = SettingsTokens.ScreenVerticalPadding,
        bottom = SettingsTokens.BottomContentPadding
    ),
    content: LazyListScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = SettingsTokens.DetailMaxWidth),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(SettingsTokens.SectionSpacing),
            content = content
        )
    }
}

/**
 * Grouped settings section with optional leading icon in the section header (per design spec),
 * an 8dp gap to the 24dp rounded surface card, and an optional attached info footer strip.
 */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .a11yHeading(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(SettingsTokens.SectionHeaderToCardGap))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SettingsTokens.CardCornerRadius)),
            shape = RoundedCornerShape(SettingsTokens.CardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
                if (!footer.isNullOrBlank()) {
                    SettingsInfoFooter(text = footer)
                }
            }
        }
    }
}

/**
 * Uniform inset divider inside [SettingsSection].
 * Pass [indented] = true inside Floating Toolbar cards where rows carry leading icon badges.
 */
@Composable
fun SettingsDivider(
    modifier: Modifier = Modifier,
    indented: Boolean = false
) {
    HorizontalDivider(
        modifier = modifier.padding(
            start = if (indented) SettingsTokens.IndentedDividerStart else SettingsTokens.RowHorizontalPadding,
            end = SettingsTokens.RowHorizontalPadding
        ),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SettingsTokens.DividerAlpha)
    )
}

/**
 * Attached bottom info footer strip inside a [SettingsSection] card.
 */
@Composable
fun SettingsInfoFooter(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.Info
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SettingsTokens.DividerAlpha)
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp)
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun SettingsLeadingSlot(
    icon: ImageVector?,
    containerColor: Color,
    iconTint: Color,
    reserveIconSpace: Boolean
) {
    when {
        icon != null -> {
            SettingsIconBadge(
                icon = icon,
                containerColor = containerColor,
                iconTint = iconTint,
                badgeSize = SettingsTokens.IconBadgeSize
            )
            Spacer(modifier = Modifier.width(SettingsTokens.IconBadgeGap))
        }
        reserveIconSpace -> {
            Spacer(modifier = Modifier.width(SettingsTokens.IconIndentStart))
        }
    }
}

/**
 * Standard flush-aligned row header used inside [SettingsSliderRow], [SettingsDropdownRow],
 * and [SettingsButtonGroupRow].
 */
@Composable
fun SettingsRowHeader(
    title: String,
    supporting: String? = null,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    reserveIconSpace: Boolean = false,
    isDestructive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsLeadingSlot(
            icon = icon,
            containerColor = if (isDestructive) MaterialTheme.colorScheme.errorContainer else containerColor,
            iconTint = if (isDestructive) MaterialTheme.colorScheme.onErrorContainer else iconTint,
            reserveIconSpace = reserveIconSpace
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * Flush-aligned Material 3 Switch row with checkmark thumb and unified 16dp horizontal padding.
 * Fixes the 4dp ListItem misalignment bug present in legacy screens.
 */
@Composable
fun SettingsSwitchRow(
    headline: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    leadingBadge: (@Composable () -> Unit)? = null,
    reserveIconSpace: Boolean = false,
    isDestructive: Boolean = false
) {
    val contentAlpha = if (enabled) 1f else SettingsTokens.DisabledAlpha
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(contentAlpha)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingBadge != null) {
            leadingBadge()
            Spacer(modifier = Modifier.width(SettingsTokens.IconBadgeGap))
        } else {
            SettingsLeadingSlot(
                icon = icon,
                containerColor = if (isDestructive) MaterialTheme.colorScheme.errorContainer else containerColor,
                iconTint = if (isDestructive) MaterialTheme.colorScheme.onErrorContainer else iconTint,
                reserveIconSpace = reserveIconSpace
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            } else null
        )
    }
}

/**
 * Standardized inline reset icon button placed immediately left of [ValueEditPill] or dropdowns.
 */
@Composable
fun SettingsResetButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isAtDefault: Boolean = false,
    enabled: Boolean = true
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .size(32.dp)
            .alpha(if (!enabled) SettingsTokens.DisabledAlpha else if (isAtDefault) 0.45f else 1f)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Standardized integer slider row using [ExpressiveSlider] + inline [SettingsResetButton] + [ValueEditPill].
 */
@Composable
fun SettingsIntSliderRow(
    title: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    valueRange: IntRange,
    unitSuffix: String,
    limitToastMessage: String,
    defaultValue: Int,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    steps: Int = 0,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    reserveIconSpace: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
    resetContentDescription: String = stringResource(R.string.action_reset)
) {
    val hasLeadingIndent = icon != null || reserveIconSpace
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else SettingsTokens.DisabledAlpha)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsRowHeader(
            title = title,
            supporting = supporting,
            icon = icon,
            reserveIconSpace = reserveIconSpace,
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsResetButton(
                        onClick = {
                            onValueChange(defaultValue)
                            onValueChangeFinished?.invoke()
                        },
                        contentDescription = resetContentDescription,
                        isAtDefault = value == defaultValue,
                        enabled = enabled
                    )
                    ValueEditPill(
                        value = value,
                        onValueChange = {
                            onValueChange(it)
                            onValueChangeFinished?.invoke()
                        },
                        valueRange = valueRange,
                        unitSuffix = unitSuffix.trim(),
                        limitToastMessage = limitToastMessage,
                        enabled = enabled
                    )
                }
            }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (hasLeadingIndent) SettingsTokens.IconIndentStart else 0.dp)
        ) {
            ExpressiveSlider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.toInt().coerceIn(valueRange.first, valueRange.last)) },
                valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
                steps = steps,
                enabled = enabled,
                onValueChangeFinished = onValueChangeFinished
            )
        }
    }
}

/**
 * Standardized floating-point slider row using [ExpressiveSlider] + inline [SettingsResetButton] + [ValueEditPill].
 */
@Composable
fun SettingsFloatSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    unitSuffix: String,
    limitToastMessage: String,
    defaultValue: Float,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    decimalPlaces: Int = 2,
    steps: Int = 0,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    reserveIconSpace: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
    resetContentDescription: String = stringResource(R.string.action_reset)
) {
    val hasLeadingIndent = icon != null || reserveIconSpace
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else SettingsTokens.DisabledAlpha)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsRowHeader(
            title = title,
            supporting = supporting,
            icon = icon,
            reserveIconSpace = reserveIconSpace,
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsResetButton(
                        onClick = {
                            onValueChange(defaultValue)
                            onValueChangeFinished?.invoke()
                        },
                        contentDescription = resetContentDescription,
                        isAtDefault = abs(value - defaultValue) < 0.005f,
                        enabled = enabled
                    )
                    ValueEditPill(
                        value = value,
                        onValueChange = {
                            onValueChange(it)
                            onValueChangeFinished?.invoke()
                        },
                        valueRange = valueRange,
                        unitSuffix = unitSuffix.trim(),
                        limitToastMessage = limitToastMessage,
                        decimalPlaces = decimalPlaces,
                        enabled = enabled
                    )
                }
            }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (hasLeadingIndent) SettingsTokens.IconIndentStart else 0.dp)
        ) {
            ExpressiveSlider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
                enabled = enabled,
                onValueChangeFinished = onValueChangeFinished
            )
        }
    }
}

/**
 * Standardized row containing a [ConnectedButtonGroup] with optional header and indentation support.
 */
@Composable
fun <T> SettingsButtonGroupRow(
    items: List<ConnectedButtonItem<T>>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    supporting: String? = null,
    icon: ImageVector? = null,
    reserveIconSpace: Boolean = false,
    showCheckmark: Boolean = true,
    isScrollable: Boolean = false,
    height: Dp = 44.dp
) {
    val hasLeadingIndent = icon != null || reserveIconSpace
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!title.isNullOrBlank()) {
            SettingsRowHeader(
                title = title,
                supporting = supporting,
                icon = icon,
                reserveIconSpace = reserveIconSpace
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (hasLeadingIndent) SettingsTokens.IconIndentStart else 0.dp)
        ) {
            ConnectedButtonGroup(
                items = items,
                selectedItem = selectedItem,
                onItemSelected = onItemSelected,
                height = height,
                isScrollable = isScrollable,
                showCheckmark = showCheckmark
            )
        }
    }
}

/**
 * Standardized Material 3 ExposedDropdownMenu row with flush alignment and optional inline reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SettingsDropdownRow(
    title: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    helperText: String? = null,
    icon: ImageVector? = null,
    reserveIconSpace: Boolean = false,
    enabled: Boolean = true,
    onReset: (() -> Unit)? = null,
    isAtDefault: Boolean = false
) {
    val hasLeadingIndent = icon != null || reserveIconSpace
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else SettingsTokens.DisabledAlpha)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsRowHeader(
            title = title,
            supporting = supporting,
            icon = icon,
            reserveIconSpace = reserveIconSpace,
            trailing = if (onReset != null) {
                {
                    SettingsResetButton(
                        onClick = onReset,
                        contentDescription = stringResource(R.string.action_reset),
                        isAtDefault = isAtDefault,
                        enabled = enabled
                    )
                }
            } else null
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (hasLeadingIndent) SettingsTokens.IconIndentStart else 0.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { if (enabled) onExpandedChange(it) },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = selectedLabel,
                    onValueChange = {},
                    readOnly = true,
                    enabled = enabled,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                )
                AppExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { onExpandedChange(false) }
                ) {
                    options.forEach { (value, label) ->
                        AppDropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onOptionSelected(value)
                                onExpandedChange(false)
                            }
                        )
                    }
                }
            }
            if (!helperText.isNullOrBlank()) {
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Standardized trailing [FilledTonalButton] action row (Configure / Rename / Calibrate / Change / Guide).
 */
@Composable
fun SettingsActionRow(
    title: String,
    buttonLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    buttonIcon: ImageVector? = null,
    trailingButtonIcon: ImageVector? = null,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    reserveIconSpace: Boolean = false,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else SettingsTokens.DisabledAlpha)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsLeadingSlot(
            icon = icon,
            containerColor = containerColor,
            iconTint = iconTint,
            reserveIconSpace = reserveIconSpace
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            if (buttonIcon != null) {
                Icon(
                    imageVector = buttonIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            if (trailingButtonIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = trailingButtonIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Standardized navigation row with optional status/count pill badge and trailing chevron.
 */
@Composable
fun SettingsNavRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    badgeText: String? = null,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    reserveIconSpace: Boolean = false,
    isDestructive: Boolean = false,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else SettingsTokens.DisabledAlpha)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsLeadingSlot(
            icon = icon,
            containerColor = if (isDestructive) MaterialTheme.colorScheme.errorContainer else containerColor,
            iconTint = if (isDestructive) MaterialTheme.colorScheme.onErrorContainer else iconTint,
            reserveIconSpace = reserveIconSpace
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Standardized read-only info row with optional pill badge (e.g., About version, active folder).
 */
@Composable
fun SettingsInfoRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    badgeText: String? = null,
    icon: ImageVector? = null,
    reserveIconSpace: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(
                horizontal = SettingsTokens.RowHorizontalPadding,
                vertical = SettingsTokens.RowVerticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsLeadingSlot(
            icon = icon,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
            reserveIconSpace = reserveIconSpace
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!supporting.isNullOrBlank()) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailingContent()
        } else if (!badgeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
