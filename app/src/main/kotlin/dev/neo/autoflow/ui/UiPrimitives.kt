package dev.neo.autoflow.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

internal object AutoFlowMotion {
    val SnappySpring = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
    val PlayfulSpring = spring<Float>(dampingRatio = 0.58f, stiffness = 360f)
    val ColorSpring = spring<Color>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
    val DpSpring = spring<Dp>(dampingRatio = 0.68f, stiffness = 420f)
    val ExpandSizeSpring = spring<IntSize>(
        dampingRatio = 0.85f,
        stiffness = 460f,
        visibilityThreshold = IntSize(1, 1),
    )
    val CollapseSizeSpring = spring<IntSize>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 620f,
        visibilityThreshold = IntSize(1, 1),
    )
    val PageOffsetSpring = spring<IntOffset>(dampingRatio = 0.82f, stiffness = 420f)
    val ListPlacementSpring = spring<IntOffset>(dampingRatio = 0.74f, stiffness = 380f)
    val ListFadeSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 450f)

    val expandEnter: EnterTransition =
        expandVertically(animationSpec = ExpandSizeSpring) + fadeIn(animationSpec = ListFadeSpring)
    val expandExit: ExitTransition =
        shrinkVertically(animationSpec = CollapseSizeSpring) +
            fadeOut(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 750f))
}

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.bringIntoViewOnIme(extraBottomDp: Dp = 24.dp): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val extraBottomPx = with(density) { extraBottomDp.toPx() }
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var focused by remember { mutableStateOf(false) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(focused, imeBottomPx, fieldSize.height) {
        if (focused && imeBottomPx > 0) {
            withFrameNanos { }
            val rect = if (fieldSize.width > 0 && fieldSize.height > 0) {
                Rect(0f, 0f, fieldSize.width.toFloat(), fieldSize.height.toFloat() + extraBottomPx)
            } else {
                null
            }
            requester.bringIntoView(rect)
        }
    }

    this
        .bringIntoViewRequester(requester)
        .onSizeChanged { fieldSize = it }
        .onFocusEvent { state -> focused = state.hasFocus }
}

internal fun Modifier.springPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.95f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AutoFlowMotion.PlayfulSpring,
        label = "press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
internal fun ExpandChevron(
    expanded: Boolean,
    contentDescription: String? = null,
    tint: Color = LocalContentColor.current,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AutoFlowMotion.PlayfulSpring,
        label = "chevron-rotation",
    )
    Icon(
        imageVector = Icons.Default.ExpandMore,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = rotation },
    )
}

internal object AutoFlowSpace {
    val ScreenX = 20.dp
    val ScreenTop = 16.dp
    val SectionGap = 14.dp
    val CardPadding = 16.dp
    val CardPaddingCompact = 14.dp
    val CardPaddingEmpty = 24.dp
    val CardGap = 12.dp
    val CardGapCompact = 8.dp
    val ChipGapX = 8.dp
    val ChipGapY = 8.dp
    val ActionGapX = 10.dp
    val ActionGapY = 10.dp
}

internal enum class PillTone { NEUTRAL, ACCENT, POSITIVE, ERROR }

@Composable
internal fun AutoFlowCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    contentPadding: Dp = AutoFlowSpace.CardPadding,
    verticalSpacing: Dp = AutoFlowSpace.CardGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    val animatedContainer by animateColorAsState(containerColor, AutoFlowMotion.ColorSpring, label = "card-bg")
    val animatedBorder by animateColorAsState(borderColor, AutoFlowMotion.ColorSpring, label = "card-border")
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = animatedContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, animatedBorder),
        shadowElevation = 0.5.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

@Composable
internal fun AutoFlowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

@Composable
internal fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
internal fun FieldHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipFlowRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = AutoFlowSpace.ChipGapX,
    verticalSpacing: Dp = AutoFlowSpace.ChipGapY,
    content: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionFlowRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = AutoFlowSpace.ActionGapX,
    verticalSpacing: Dp = AutoFlowSpace.ActionGapY,
    content: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

@Composable
internal fun AutoFlowChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier.springPressScale(interactionSource, pressedScale = 0.93f),
        shape = MaterialTheme.shapes.small,
        leadingIcon = leadingIcon,
        label = { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
    )
}

@Composable
internal fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    val animatedBg by animateColorAsState(containerColor, AutoFlowMotion.ColorSpring, label = "badge-bg")
    val animatedFg by animateColorAsState(contentColor, AutoFlowMotion.ColorSpring, label = "badge-fg")
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(animatedBg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = animatedFg, modifier = Modifier.size(iconSize))
    }
}

@Composable
internal fun StatusPill(
    text: String,
    tone: PillTone = PillTone.NEUTRAL,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
) {
    val (bg, fg, dotColor) = when (tone) {
        PillTone.NEUTRAL -> Triple(
            MaterialTheme.colorScheme.surfaceContainer,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PillTone.ACCENT -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.primary,
        )
        PillTone.POSITIVE -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary,
        )
        PillTone.ERROR -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error,
        )
    }
    val animatedBg by animateColorAsState(bg, AutoFlowMotion.ColorSpring, label = "pill-bg")
    val animatedFg by animateColorAsState(fg, AutoFlowMotion.ColorSpring, label = "pill-fg")
    val animatedDot by animateColorAsState(dotColor, AutoFlowMotion.ColorSpring, label = "pill-dot")
    Surface(
        modifier = modifier,
        color = animatedBg,
        contentColor = animatedFg,
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (showDot) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(animatedDot))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
internal fun SectionGroupLabel(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp).semantics { heading() },
    )
}

@Composable
internal fun HorizontalFilterRail(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AutoFlowSpace.ChipGapX),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
internal fun AutoFlowSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
            dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
        )
    }
}
