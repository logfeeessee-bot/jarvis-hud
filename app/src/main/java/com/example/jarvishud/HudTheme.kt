package com.example.jarvishud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Sci-fi HUD palette. Every surface is near-black, outlines are thin and glowing,
 * the primary accent is neon cyan by default and amber is the secondary accent.
 */
data class HudColors(
    val name: String,
    val accent: Color,
    val accentDim: Color,
    val amber: Color,
    val background: Color,
    val backgroundDeep: Color,
    val panel: Color,
    val panelHigh: Color,
    val outline: Color,
    val text: Color,
    val textDim: Color,
    val muted: Color,
    val grid: Color,
    val danger: Color,
    val success: Color
)

val HudCyan = HudColors(
    name = "Cyan",
    accent = Color(0xFF00E5FF),
    accentDim = Color(0xFF0097A7),
    amber = Color(0xFFFFB300),
    background = Color(0xFF05070A),
    backgroundDeep = Color(0xFF020305),
    panel = Color(0xFF0B1118),
    panelHigh = Color(0xFF101A24),
    outline = Color(0xFF1E3442),
    text = Color(0xFFE6F7FF),
    textDim = Color(0xFF9CC7D6),
    muted = Color(0xFF5F7F8C),
    grid = Color(0xFF00E5FF),
    danger = Color(0xFFFF3B30),
    success = Color(0xFF00FF9C)
)

val HudAmber = HudCyan.copy(
    name = "Amber",
    accent = Color(0xFFFFB300),
    accentDim = Color(0xFFB27D00),
    amber = Color(0xFF00E5FF),
    grid = Color(0xFFFFB300),
    text = Color(0xFFFFF4DC),
    textDim = Color(0xFFD9B978)
)

val HudGreen = HudCyan.copy(
    name = "Green",
    accent = Color(0xFF00FF9C),
    accentDim = Color(0xFF00A86B),
    grid = Color(0xFF00FF9C),
    text = Color(0xFFE3FFF3),
    textDim = Color(0xFF8FD9B9)
)

val HudRed = HudCyan.copy(
    name = "Red",
    accent = Color(0xFFFF3B30),
    accentDim = Color(0xFFB3261E),
    grid = Color(0xFFFF3B30),
    text = Color(0xFFFFE9E7),
    textDim = Color(0xFFD99A95)
)

val HudViolet = HudCyan.copy(
    name = "Violet",
    accent = Color(0xFFB388FF),
    accentDim = Color(0xFF7C5BD6),
    grid = Color(0xFFB388FF),
    text = Color(0xFFF1E9FF),
    textDim = Color(0xFFB9A6DD)
)

val HudWhite = HudCyan.copy(
    name = "White",
    accent = Color(0xFFFFFFFF),
    accentDim = Color(0xFFB0BEC5),
    grid = Color(0xFFFFFFFF),
    text = Color(0xFFFFFFFF),
    textDim = Color(0xFFB8C4CC)
)

/** Names shown in Settings > color themes. */
val HudThemeNames: List<String> = listOf("Cyan", "Amber", "Green", "Red", "Violet", "White")

fun hudColorsFor(name: String): HudColors = when (name.trim().lowercase()) {
    "amber" -> HudAmber
    "green" -> HudGreen
    "red" -> HudRed
    "violet" -> HudViolet
    "white" -> HudWhite
    else -> HudCyan
}

val LocalHud = staticCompositionLocalOf { HudCyan }

/** Shortcut for the active palette inside any composable. */
val hud: HudColors
    @Composable get() = LocalHud.current

private val hudTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = 2.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 36.sp, letterSpacing = 2.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 1.5.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 1.5.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = 1.5.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, letterSpacing = 1.2.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.2.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 1.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 15.sp, letterSpacing = 0.4.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 13.sp, letterSpacing = 0.3.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 12.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.2.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 0.8.sp)
)

/**
 * Dark-only HUD theme. Wraps MaterialTheme with a near-black scheme and exposes the
 * active palette through [LocalHud] / [hud].
 */
@Composable
fun HudTheme(
    themeName: String = "Cyan",
    content: @Composable () -> Unit
) {
    val colors = remember(themeName) { hudColorsFor(themeName) }
    val scheme = remember(colors) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.backgroundDeep,
            primaryContainer = colors.panelHigh,
            onPrimaryContainer = colors.text,
            secondary = colors.amber,
            onSecondary = colors.backgroundDeep,
            tertiary = colors.accentDim,
            onTertiary = colors.text,
            background = colors.background,
            onBackground = colors.text,
            surface = colors.panel,
            onSurface = colors.text,
            surfaceVariant = colors.panelHigh,
            onSurfaceVariant = colors.textDim,
            outline = colors.outline,
            outlineVariant = colors.outline,
            error = colors.danger,
            onError = Color.Black
        )
    }
    CompositionLocalProvider(LocalHud provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = hudTypography,
            content = content
        )
    }
}

/** Angular cut-corner panel shape. */
fun HudCutShape(cutFraction: Float = 0.09f): Shape = GenericShape { size, _ ->
    val c = minOf(size.width, size.height) * cutFraction.coerceIn(0.01f, 0.35f)
    val path = Path().apply {
        moveTo(c, 0f)
        lineTo(size.width - c, 0f)
        lineTo(size.width, c)
        lineTo(size.width, size.height - c)
        lineTo(size.width - c, size.height)
        lineTo(c, size.height)
        lineTo(0f, size.height - c)
        lineTo(0f, c)
        close()
    }
    path
}

/** Small cut for chips and buttons. */
val HudChipShape: Shape get() = HudCutShape(0.22f)

/** Panel background with a thin glowing outline. */
fun Modifier.hudPanel(
    colors: HudColors = HudCyan,
    cutFraction: Float = 0.09f,
    outlineAlpha: Float = 0.55f,
    width: Dp = 1.dp
): Modifier {
    val shape = HudCutShape(cutFraction)
    return this
        .clip(shape)
        .background(colors.panel)
        .border(width, colors.accent.copy(alpha = outlineAlpha), shape)
}

/** Border-only glowing outline on an existing surface. */
fun Modifier.hudOutline(
    color: Color = HudCyan.accent,
    cutFraction: Float = 0.09f,
    alpha: Float = 0.7f,
    width: Dp = 1.dp
): Modifier = this.border(width, color.copy(alpha = alpha), HudCutShape(cutFraction))

/** Draws a faint static grid; used behind panels and as the Home fallback backdrop. */
fun DrawScope.drawHudGrid(
    color: Color,
    step: Float = 28f,
    alpha: Float = 0.10f,
    lineWidth: Float = 1f
) {
    val c = color.copy(alpha = alpha)
    var x = 0f
    while (x <= size.width) {
        drawLine(c, Offset(x, 0f), Offset(x, size.height), lineWidth)
        x += step
    }
    var y = 0f
    while (y <= size.height) {
        drawLine(c, Offset(0f, y), Offset(size.width, y), lineWidth)
        y += step
    }
}

/** Draws a soft glowing sweep line at [y] with the given band height. */
fun DrawScope.drawHudSweep(
    color: Color,
    y: Float,
    bandHeight: Float = 90f,
    alpha: Float = 0.22f
) {
    val top = y - bandHeight
    val bottom = y + bandHeight
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                color.copy(alpha = alpha),
                Color.Transparent
            ),
            startY = top,
            endY = bottom
        ),
        topLeft = Offset(0f, top),
        size = Size(size.width, bandHeight * 2f)
    )
    drawLine(
        color = color.copy(alpha = alpha * 2.2f),
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.5f
    )
}

/**
 * Full-size animated scan-lines + faint grid overlay. Place it on top of the Home
 * backdrop with low alpha so the HUD stays readable.
 */
@Composable
fun HudScanLines(
    modifier: Modifier = Modifier,
    color: Color = LocalHud.current.accent,
    alpha: Float = 0.06f,
    showGrid: Boolean = true,
    gridStep: Float = 28f
) {
    val transition = rememberInfiniteTransition(label = "hud_scan")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_scan_y"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        if (showGrid) {
            drawHudGrid(color = color, step = gridStep, alpha = alpha * 0.9f)
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += 5f
        }
        drawHudSweep(color = color, y = size.height * sweep, bandHeight = 110f, alpha = alpha * 2.4f)
    }
}
