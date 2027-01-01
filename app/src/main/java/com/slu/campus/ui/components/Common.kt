package com.slu.campus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.data.GlassStyle
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.isDarkSurface
import com.slu.campus.ui.theme.LocalAppearanceConfig

val PagePadding: Dp = 20.dp

@Composable
fun CampusCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    glassControl: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val appearance = LocalAppearanceConfig.current
    val isDark = isDarkSurface()
    val shape = if (glassControl && onClick != null && appearance.glassStyle == GlassStyle.LIQUID_GLASS) CircleShape
        else RoundedCornerShape(appearance.cardCornerRadiusDp.dp)
    val resolvedBorder = borderColor ?: MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.78f else 0.7f,
    )
    val border = if (resolvedBorder == Color.Transparent) null else BorderStroke(1.dp, resolvedBorder)
    val elevation = if (isDark) 0.dp else 1.5.dp
    val solidStyle = appearance.glassStyle == GlassStyle.SOLID
    val glassModifier = if (solidStyle) {
        Modifier
    } else {
        Modifier.liquidGlassSurface(
            shape = shape,
            solidColor = containerColor,
            solidBorderColor = resolvedBorder,
            control = glassControl,
        )
    }
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource, pressedScale = 0.982f).then(glassModifier),
            shape = shape,
            color = if (solidStyle) containerColor else Color.Transparent,
            border = if (solidStyle) border else null,
            shadowElevation = if (solidStyle) elevation else 0.dp,
            interactionSource = interactionSource,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier.then(glassModifier),
            shape = shape,
            color = if (solidStyle) containerColor else Color.Transparent,
            border = if (solidStyle) border else null,
            shadowElevation = if (solidStyle) elevation else 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
        }
    }
}

/** A set of related actions shares one continuous lens, including the gaps. */
@Composable
internal fun HeaderActions(content: @Composable RowScope.() -> Unit) {
    val liquid = LocalGlassScene.current != null
    Row(
        modifier = if (liquid) Modifier.liquidGlassSurface(CircleShape) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (liquid) 0.dp else 8.dp),
        content = content,
    )
}

@Composable
internal fun HeaderAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f),
    content: @Composable () -> Unit,
) {
    val liquid = LocalGlassScene.current != null
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(if (liquid) 48.dp else 40.dp)
            .pressScale(interaction, enabled, pressedScale = 0.94f),
        shape = CircleShape,
        color = if (liquid) Color.Transparent else color,
        border = if (liquid) null else BorderStroke(1.dp, borderColor),
        interactionSource = interaction,
        content = content,
    )
}

/**
 * Elevated gradient hero card with layered radial highlights and a crisp 1dp glass edge.
 * Provides consistent depth across Home, Life, Device, YKT, Recharge, and Profile screens.
 */
@Composable
fun HeroCardContainer(
    gradient: List<Color>,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val appearance = LocalAppearanceConfig.current
    val isDark = isDarkSurface()
    val shape = RoundedCornerShape(cornerRadius)
    val glassHero = appearance.glassStyle == GlassStyle.LIQUID_GLASS
    val borderBrush = if (glassHero) {
        val spec = appearance.glassSpecularStrength.coerceIn(0f, 1f) * 0.68f
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (if (isDark) 0.38f else 0.68f) * spec),
                Color.White.copy(alpha = 0.16f * spec),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f * spec),
            ),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.18f else 0.32f),
                Color.White.copy(alpha = 0.05f),
            ),
        )
    }
    val backgroundBrush = if (glassHero) {
        Brush.linearGradient(glassHeroColors(gradient))
    } else {
        Brush.linearGradient(gradient)
    }
    val sheenEndPx = with(LocalDensity.current) { 20.dp.toPx() }
    val sheenBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(
                alpha = if (isDark) 0.10f * appearance.glassSpecularStrength
                else 0.20f * appearance.glassSpecularStrength,
            ),
            Color.Transparent,
        ),
        startY = 0f,
        endY = sheenEndPx,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (glassHero) 6.dp else if (isDark) 4.dp else 10.dp,
                shape = shape,
                ambientColor = gradient.first().copy(alpha = if (glassHero) 0.20f else 0.35f),
                spotColor = gradient.first().copy(alpha = if (glassHero) 0.18f else 0.28f),
            )
            .clip(shape)
            .background(backgroundBrush)
            .then(if (glassHero) Modifier.background(sheenBrush, shape) else Modifier)
            .border(width = if (glassHero) 0.8.dp else 1.dp, brush = borderBrush, shape = shape),
    ) {
        HeroDecorations(modifier = Modifier.matchParentSize())
        Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
    }
}

private fun glassHeroColors(gradient: List<Color>): List<Color> =
    gradient.map { it.copy(alpha = 0.90f) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    opaqueBackground: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val appearance = LocalAppearanceConfig.current
    val colors = MaterialTheme.colorScheme
    val hasPhoto = !opaqueBackground && (appearance.globalBgImagePath != null || LocalGlassScene.current != null)
    Scaffold(
        containerColor = if (hasPhoto) Color.Transparent else colors.background,
        topBar = {
            if (!opaqueBackground && LocalGlassScene.current != null) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(title, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Box(Modifier.size(40.dp).liquidGlassSurface(CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "返回",
                                    tint = colors.onSurface, modifier = Modifier.size(28.dp))
                            }
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    modifier = Modifier.background(Brush.verticalGradient(listOf(
                        colors.background.copy(alpha = 0.62f), Color.Transparent,
                    ))).padding(horizontal = 8.dp),
                )
            } else Surface(color = if (hasPhoto) colors.surface.copy(alpha = 0.78f) else colors.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    actions()
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            content()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    supporting: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (supporting != null) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun AccentIconBox(
    icon: ImageVector,
    accent: Accent,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    iconSize: Dp = 24.dp,
) {
    val colors = accentColors(accent)
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(size * 0.32f),
        color = colors.container,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.content,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(contentColor),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun ChoicePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surface,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "choicePillBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "choicePillContent",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "choicePillBorder",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.pressScale(interactionSource, enabled = enabled, pressedScale = 0.96f),
        shape = RoundedCornerShape(50),
        color = bgColor,
        contentColor = contentColor,
        border = BorderStroke(width = 1.dp, color = borderColor),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(52.dp)
            .pressScale(interactionSource, enabled = enabled, pressedScale = 0.98f),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
        interactionSource = interactionSource,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 2.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        colors = if (containerColor != null && contentColor != null) {
            ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor)
        } else {
            ButtonDefaults.buttonColors()
        },
    ) {
        if (leadingIcon != null) {
            Icon(imageVector = leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(50.dp)
            .pressScale(interactionSource, enabled = enabled, pressedScale = 0.98f),
        shape = RoundedCornerShape(16.dp),
        interactionSource = interactionSource,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.85f)),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            disabledContainerColor = colors.surfaceContainer.copy(alpha = 0.6f),
            disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        if (leadingIcon != null) {
            Icon(imageVector = leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearanceConfig.current
    val colors = MaterialTheme.colorScheme
    val glassNote = appearance.globalBgImagePath != null && appearance.glassStyle != GlassStyle.SOLID
    val noteColor = if (glassNote) {
        colors.surfaceContainerLow.copy(
            alpha = if (appearance.glassStyle == GlassStyle.LIQUID_GLASS) 0.54f else 0.72f,
        )
    } else {
        colors.surfaceContainerLow
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(noteColor)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
            )
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            modifier = Modifier.size(16.dp).padding(top = 1.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun HeroDecorations(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val topRightCenter = Offset(size.width * 0.94f, size.height * 0.08f)
        val topRightRadius = size.minDimension * 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                center = topRightCenter,
                radius = topRightRadius,
            ),
            radius = topRightRadius,
            center = topRightCenter,
        )
        val bottomLeftCenter = Offset(size.width * 0.05f, size.height * 1.05f)
        val bottomLeftRadius = size.minDimension * 0.65f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF9FE8FF).copy(alpha = 0.16f), Color.Transparent),
                center = bottomLeftCenter,
                radius = bottomLeftRadius,
            ),
            radius = bottomLeftRadius,
            center = bottomLeftCenter,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.06f),
            radius = size.minDimension * 0.24f,
            center = Offset(size.width * 0.84f, size.height * 0.88f),
        )
    }
}

@Composable
fun DetailLabeledRow(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).padding(top = 1.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(62.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun LoadingRow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
