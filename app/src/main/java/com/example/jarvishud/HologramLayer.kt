package com.example.jarvishud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Data describing a detected face on the user's hologram picture.
 * Coordinates are normalized 0f..1f relative to the image.
 */
data class FaceBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val mouthLeft: Offset,
    val mouthRight: Offset,
    val mouthBottom: Offset,
    val leftEye: Offset,
    val rightEye: Offset
) {
    val center: Offset get() = Offset((left + right) / 2f, (top + bottom) / 2f)
    val mouthCenter: Offset get() = Offset((mouthLeft.x + mouthRight.x) / 2f, (mouthLeft.y + mouthRight.y) / 2f)
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Full-screen hologram layer.
 *
 * - Draws either a stylized hologram head (default) or the owner's own picture.
 * - If a [FaceBox] is supplied for the picture, the mouth region is warped while [speaking].
 * - Always draws cyan projection tint, scan-lines, flicker, floating sway and a base ring beam.
 */
@Composable
fun HologramLayer(
    modifier: Modifier = Modifier,
    speaking: Boolean,
    mouthStrength: Float = 1f,
    intensity: Float = 1f,
    sizeFactor: Float = 1f,
    verticalOffset: Float = 0f,
    accent: Color = Color(0xFF00E5FF),
    showBaseRing: Boolean = true,
    fullScreen: Boolean = true,
    picture: ImageBitmap? = null,
    faceBox: FaceBox? = null
) {
    val infinite = rememberInfiniteTransition(label = "holo")

    val scan by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan"
    )
    val flicker by infinite.animateFloat(
        initialValue = 0.86f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 120, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flicker"
    )
    val floatY by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float"
    )
    val sway by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sway"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // Mouth opens smoothly while speaking, driven by a fast oscillation.
    val mouthPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 160, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mouth"
    )
    val mouthOpen = if (speaking) {
        val shape = 0.35f + 0.65f * mouthPhase
        shape * mouthStrength.coerceIn(0f, 1.6f)
    } else 0f

    val blink by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )
    val blinkAmount = when {
        blink > 0.96f -> ((blink - 0.96f) / 0.04f).coerceIn(0f, 1f)
        blink < 0.02f -> (1f - blink / 0.02f).coerceIn(0f, 1f)
        else -> 0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 0.dp),
        contentAlignment = Alignment.Center
    ) {
        // Base ring and projection beam are anchored near the bottom of the screen.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val baseY = h * 0.90f + verticalOffset * h * 0.35f
            val ringW = w * 0.62f * sizeFactor.coerceIn(0.4f, 1.2f)
            val ringH = ringW * 0.16f

            // Soft ambient projection glow across the whole layer.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.02f * intensity),
                        accent.copy(alpha = 0.08f * intensity),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = h
                )
            )

            if (showBaseRing) {
                // Projection beam (cone) from ring up toward the character.
                val beamTop = Offset(cx, h * 0.30f)
                val beamLeft = Offset(cx - ringW / 2f, baseY)
                val beamRight = Offset(cx + ringW / 2f, baseY)
                val beamPath = Path().apply {
                    moveTo(beamLeft.x, beamLeft.y)
                    lineTo(beamTop.x, beamTop.y)
                    lineTo(beamRight.x, beamRight.y)
                    close()
                }
                drawPath(
                    path = beamPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0f),
                            accent.copy(alpha = 0.10f * intensity),
                            accent.copy(alpha = 0.22f * intensity)
                        ),
                        startY = beamTop.y,
                        endY = baseY
                    )
                )

                // Outer ring ellipse
                drawOval(
                    color = accent.copy(alpha = (0.55f + 0.25f * pulse) * intensity),
                    topLeft = Offset(cx - ringW / 2f, baseY - ringH / 2f),
                    size = Size(ringW, ringH),
                    style = Stroke(width = 2.4f)
                )
                // Inner ring ellipse
                drawOval(
                    color = accent.copy(alpha = 0.30f * intensity),
                    topLeft = Offset(cx - ringW * 0.38f, baseY - ringH * 0.36f),
                    size = Size(ringW * 0.76f, ringH * 0.72f),
                    style = Stroke(width = 1.4f)
                )
                // Ring core highlight
                drawOval(
                    color = accent.copy(alpha = 0.18f * intensity),
                    topLeft = Offset(cx - ringW * 0.24f, baseY - ringH * 0.22f),
                    size = Size(ringW * 0.48f, ringH * 0.44f),
                    style = Fill
                )
            }
        }

        // The character itself, floating and swaying inside a clipped HUD frame.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (fullScreen) 1f else 0.62f)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val floatPx = floatY * h * 0.012f
                val swayPx = sway * w * 0.008f

                val charW = w * 0.72f * sizeFactor.coerceIn(0.4f, 1.2f)
                val charH = charW * 1.28f
                val center = Offset(cx + swayPx, cy + floatPx + verticalOffset * h * 0.25f)

                if (picture != null) {
                    drawPictureHologram(
                        picture = picture,
                        faceBox = faceBox,
                        charW = charW,
                        charH = charH,
                        center = center,
                        accent = accent,
                        intensity = intensity,
                        flicker = flicker,
                        mouthOpen = mouthOpen,
                        blink = blinkAmount,
                        speaking = speaking
                    )
                } else {
                    drawDefaultHead(
                        charW = charW,
                        charH = charH,
                        center = center,
                        accent = accent,
                        intensity = intensity,
                        flicker = flicker,
                        mouthOpen = mouthOpen,
                        blink = blinkAmount,
                        speaking = speaking,
                        pulse = pulse
                    )
                }

                // Moving scan-line overlay across the character area.
                val scanY = size.height * scan
                clipRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height
                ) {
                    val band = size.height * 0.045f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accent.copy(alpha = 0.16f * intensity),
                                Color.Transparent
                            ),
                            startY = scanY - band,
                            endY = scanY + band
                        ),
                        topLeft = Offset(0f, scanY - band),
                        size = Size(size.width, band * 2f)
                    )
                }

                // Horizontal scan-lines (fine).
                val lineGap = 4f.dp.toPx()
                val lineAlpha = (0.05f + 0.03f * flicker) * intensity
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = accent.copy(alpha = lineAlpha),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += lineGap
                }

                // Vignette edge glow.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            accent.copy(alpha = 0.10f * intensity)
                        ),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.minDimension * 0.75f
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawDefaultHead(
    charW: Float,
    charH: Float,
    center: Offset,
    accent: Color,
    intensity: Float,
    flicker: Float,
    mouthOpen: Float,
    blink: Float,
    speaking: Boolean,
    pulse: Float
) {
    val headW = charW * 0.50f
    val headH = charH * 0.52f
    val headCenter = Offset(center.x, center.y - charH * 0.10f)

    // Glow behind head
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = 0.18f * intensity * flicker),
                Color.Transparent
            ),
            center = headCenter,
            radius = headW * 1.05f
        ),
        radius = headW * 1.05f,
        center = headCenter
    )

    // Shoulders / bust outline
    val shoulderY = headCenter.y + headH * 0.55f
    val shoulderPath = Path().apply {
        moveTo(center.x - headW * 1.15f, shoulderY + charH * 0.22f)
        quadraticBezierTo(
            center.x, shoulderY - charH * 0.06f,
            center.x + headW * 1.15f, shoulderY + charH * 0.22f
        )
    }
    drawPath(
        path = shoulderPath,
        color = accent.copy(alpha = 0.55f * intensity),
        style = Stroke(width = 2.2f)
    )

    // Neck
    drawLine(
        color = accent.copy(alpha = 0.5f * intensity),
        start = Offset(center.x - headW * 0.18f, headCenter.y + headH * 0.42f),
        end = Offset(center.x - headW * 0.22f, shoulderY),
        strokeWidth = 2f
    )
    drawLine(
        color = accent.copy(alpha = 0.5f * intensity),
        start = Offset(center.x + headW * 0.18f, headCenter.y + headH * 0.42f),
        end = Offset(center.x + headW * 0.22f, shoulderY),
        strokeWidth = 2f
    )

    // Head: angular hexagon-ish outline for sci-fi feel.
    val top = headCenter.y - headH / 2f
    val bottom = headCenter.y + headH / 2f
    val left = headCenter.x - headW / 2f
    val right = headCenter.x + headW / 2f
    val cut = headW * 0.16f

    val headPath = Path().apply {
        moveTo(center.x, top)
        lineTo(right - cut, top + headH * 0.10f)
        lineTo(right, headCenter.y)
        lineTo(right - cut, bottom - headH * 0.10f)
        lineTo(center.x, bottom)
        lineTo(left + cut, bottom - headH * 0.10f)
        lineTo(left, headCenter.y)
        lineTo(left + cut, top + headH * 0.10f)
        close()
    }

    // Filled faint face plate
    drawPath(
        path = headPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.10f * intensity),
                accent.copy(alpha = 0.03f * intensity)
            ),
            startY = top,
            endY = bottom
        )
    )
    // Outline
    drawPath(
        path = headPath,
        color = accent.copy(alpha = 0.85f * intensity * flicker),
        style = Stroke(width = 2.6f)
    )
    // Inner rim
    drawPath(
        path = headPath,
        color = accent.copy(alpha = 0.25f * intensity),
        style = Stroke(width = 6f)
    )

    // Eyes (glowing bars)
    val eyeY = headCenter.y - headH * 0.10f
    val eyeW = headW * 0.20f
    val eyeH = headH * 0.055f
    val eyeGap = headW * 0.16f
    val eyeAlpha = (1f - 0.85f * blink) * (0.85f + 0.15f * flicker)

    // Left eye
    drawRoundRect(
        color = accent.copy(alpha = eyeAlpha * intensity),
        topLeft = Offset(headCenter.x - eyeGap - eyeW, eyeY - eyeH / 2f),
        size = Size(eyeW, eyeH * (1f - 0.85f * blink)),
        cornerRadius = CornerRadius(eyeH / 2f, eyeH / 2f)
    )
    // Right eye
    drawRoundRect(
        color = accent.copy(alpha = eyeAlpha * intensity),
        topLeft = Offset(headCenter.x + eyeGap, eyeY - eyeH / 2f),
        size = Size(eyeW, eyeH * (1f - 0.85f * blink)),
        cornerRadius = CornerRadius(eyeH / 2f, eyeH / 2f)
    )

    // Eye glow
    if (blink < 0.5f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.35f * intensity),
                    Color.Transparent
                ),
                center = Offset(headCenter.x - eyeGap - eyeW / 2f, eyeY),
                radius = eyeW * 0.9f
            ),
            radius = eyeW * 0.9f,
            center = Offset(headCenter.x - eyeGap - eyeW / 2f, eyeY)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.35f * intensity),
                    Color.Transparent
                ),
                center = Offset(headCenter.x + eyeGap + eyeW / 2f, eyeY),
                radius = eyeW * 0.9f
            ),
            radius = eyeW * 0.9f,
            center = Offset(headCenter.x + eyeGap + eyeW / 2f, eyeY)
        )
    }

    // Mouth: a horizontal bar that opens into an ellipse while speaking.
    val mouthY = headCenter.y + headH * 0.22f
    val mouthW = headW * 0.34f
    val openH = headH * 0.16f * mouthOpen

    if (mouthOpen > 0.02f) {
        drawOval(
            color = accent.copy(alpha = (0.55f + 0.35f * pulse) * intensity),
            topLeft = Offset(headCenter.x - mouthW / 2f, mouthY - openH / 2f),
            size = Size(mouthW, openH.coerceAtLeast(2f)),
            style = Fill
        )
        drawOval(
            color = accent.copy(alpha = 0.9f * intensity),
            topLeft = Offset(headCenter.x - mouthW / 2f, mouthY - openH / 2f),
            size = Size(mouthW, openH.coerceAtLeast(2f)),
            style = Stroke(width = 1.6f)
        )
    } else {
        drawLine(
            color = accent.copy(alpha = 0.75f * intensity),
            start = Offset(headCenter.x - mouthW / 2f, mouthY),
            end = Offset(headCenter.x + mouthW / 2f, mouthY),
            strokeWidth = 2.4f
        )
    }

    // Speaking sound-wave arcs near the mouth.
    if (speaking) {
        val waveR = mouthW * 0.55f
        for (i in 0..2) {
            val rr = waveR + i * mouthW * 0.16f
            drawArc(
                color = accent.copy(alpha = (0.45f - i * 0.12f) * intensity),
                startAngle = -60f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(headCenter.x - rr, mouthY + openH * 0.2f - rr),
                size = Size(rr * 2f, rr * 2f),
                style = Stroke(width = 1.6f)
            )
        }
    }
}

private fun DrawScope.drawPictureHologram(
    picture: ImageBitmap,
    faceBox: FaceBox?,
    charW: Float,
    charH: Float,
    center: Offset,
    accent: Color,
    intensity: Float,
    flicker: Float,
    mouthOpen: Float,
    blink: Float,
    speaking: Boolean
) {
    // Preserve the picture aspect ratio inside the character box.
    val imgAspect = picture.width.toFloat() / picture.height.toFloat()
    var dstW = charW
    var dstH = charW / imgAspect
    if (dstH > charH) {
        dstH = charH
        dstW = charH * imgAspect
    }
    val dstLeft = center.x - dstW / 2f
    val dstTop = center.y - dstH / 2f
    val dstRect = Rect(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH)

    // Hologram glow behind the picture.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = 0.22f * intensity * flicker),
                Color.Transparent
            ),
            center = center,
            radius = maxOf(dstW, dstH) * 0.62f
        ),
        radius = maxOf(dstW, dstH) * 0.62f,
        center = center
    )

    // Projection tint + picture with scan-line modulation applied per row.
    val rows = 48
    val rowH = dstH / rows
    for (i in 0 until rows) {
        val sy = picture.height * (i.toFloat() / rows)
        val sh = picture.height / rows
        val rowRect = Rect(dstLeft, dstTop + i * rowH, dstLeft + dstW, dstTop + (i + 1) * rowH)

        // Flicker per row and cyan tint.
        val rowFlicker = 0.88f + 0.12f * flicker * (if (i % 3 == 0) 1f else 0.94f)
        drawImage(
            image = picture,
            srcOffset = androidx.compose.ui.unit.IntOffset(0, sy.toInt()),
            srcSize = androidx.compose.ui.unit.IntSize(picture.width, sh.toInt().coerceAtLeast(1)),
            dstOffset = androidx.compose.ui.unit.IntOffset(rowRect.left.toInt(), rowRect.top.toInt()),
            dstSize = androidx.compose.ui.unit.IntSize(rowRect.width.toInt(), rowRect.height.toInt().coerceAtLeast(1)),
            alpha = (0.86f * intensity.coerceIn(0.4f, 1f)) * rowFlicker,
            colorFilter = ColorFilter.tint(
                color = accent.copy(alpha = 0.55f),
                blendMode = BlendMode.SrcAtop
            )
        )
    }

    // Cyan wash over the whole picture.
    drawRect(
        color = accent.copy(alpha = 0.12f * intensity),
        topLeft = Offset(dstLeft, dstTop),
        size = Size(dstW, dstH)
    )

    // Thin HUD frame around the picture.
    drawRect(
        color = accent.copy(alpha = 0.7f * intensity * flicker),
        topLeft = Offset(dstLeft, dstTop),
        size = Size(dstW, dstH),
        style = Stroke(width = 1.8f)
    )
    // Corner ticks
    val tick = minOf(dstW, dstH) * 0.08f
    drawLine(accent, Offset(dstLeft, dstTop), Offset(dstLeft + tick, dstTop), 2.6f)
    drawLine(accent, Offset(dstLeft, dstTop), Offset(dstLeft, dstTop + tick), 2.6f)
    drawLine(accent, Offset(dstLeft + dstW, dstTop), Offset(dstLeft + dstW - tick, dstTop), 2.6f)
    drawLine(accent, Offset(dstLeft + dstW, dstTop), Offset(dstLeft + dstW, dstTop + tick), 2.6f)
    drawLine(accent, Offset(dstLeft, dstTop + dstH), Offset(dstLeft + tick, dstTop + dstH), 2.6f)
    drawLine(accent, Offset(dstLeft, dstTop + dstH), Offset(dstLeft, dstTop + dstH - tick), 2.6f)
    drawLine(accent, Offset(dstLeft + dstW, dstTop + dstH), Offset(dstLeft + dstW - tick, dstTop + dstH), 2.6f)
    drawLine(accent, Offset(dstLeft + dstW, dstTop + dstH), Offset(dstLeft + dstW, dstTop + dstH - tick), 2.6f)

    if (faceBox != null) {
        // Convert normalized face coordinates to screen space inside the picture rect.
        fun toScreen(p: Offset): Offset {
            return Offset(
                dstLeft + p.x * dstW,
                dstTop + p.y * dstH
            )
        }

        val mouthL = toScreen(faceBox.mouthLeft)
        val mouthR = toScreen(faceBox.mouthRight)
        val mouthC = Offset((mouthL.x + mouthR.x) / 2f, (mouthL.y + mouthR.y) / 2f)
        val mouthW = (mouthR.x - mouthL.x).coerceAtLeast(4f)
        val mouthH = (mouthR.y - mouthL.y).coerceAtLeast(2f)

        if (mouthOpen > 0.02f) {
            // Darken the mouth interior to simulate an opening.
            val openH = mouthH * (0.6f + 1.3f * mouthOpen)
            drawOval(
                color = Color.Black.copy(alpha = (0.55f * mouthOpen).coerceIn(0f, 0.75f)),
                topLeft = Offset(mouthC.x - mouthW * 0.46f, mouthC.y - openH * 0.5f),
                size = Size(mouthW * 0.92f, openH),
                style = Fill
            )
            // Bright rim so the mouth reads as glowing on the hologram.
            drawOval(
                color = accent.copy(alpha = 0.85f * intensity * mouthOpen.coerceIn(0f, 1f)),
                topLeft = Offset(mouthC.x - mouthW * 0.46f, mouthC.y - openH * 0.5f),
                size = Size(mouthW * 0.92f, openH),
                style = Stroke(width = 1.6f)
            )
            // Lower jaw shadow line (gives the warp a sense of motion).
            drawLine(
                color = accent.copy(alpha = 0.45f * intensity * mouthOpen),
                start = Offset(mouthC.x - mouthW * 0.42f, mouthC.y + openH * 0.55f),
                end = Offset(mouthC.x + mouthW * 0.42f, mouthC.y + openH * 0.55f),
                strokeWidth = 1.4f
            )
        }

        // Eyelid blink overlay on the detected eyes.
        if (blink > 0.02f) {
            val eyeL = toScreen(faceBox.leftEye)
            val eyeR = toScreen(faceBox.rightEye)
            val eyeW = mouthW * 0.9f
            val eyeH = eyeW * 0.55f * blink
            drawOval(
                color = accent.copy(alpha = 0.7f * intensity),
                topLeft = Offset(eyeL.x - eyeW / 2f, eyeL.y - eyeH / 2f),
                size = Size(eyeW, eyeH.coerceAtLeast(1f)),
                style = Fill
            )
            drawOval(
                color = accent.copy(alpha = 0.7f * intensity),
                topLeft = Offset(eyeR.x - eyeW / 2f, eyeR.y - eyeH / 2f),
                size = Size(eyeW, eyeH.coerceAtLeast(1f)),
                style = Fill
            )
        }

        // Face tracking reticle (subtle, only while speaking).
        if (speaking) {
            val faceRect = Rect(
                dstLeft + faceBox.left * dstW,
                dstTop + faceBox.top * dstH,
                dstLeft + faceBox.right * dstW,
                dstTop + faceBox.bottom * dstH
            )
            val c = faceRect.center
            val size = minOf(faceRect.width, faceRect.height) * 0.34f
            drawCircle(
                color = accent.copy(alpha = 0.35f * intensity),
                radius = size,
                center = c,
                style = Stroke(width = 1.4f)
            )
        }
    } else {
        // No face detected: simple mouth overlay near the lower center of the picture.
        val mouthC = Offset(dstLeft + dstW * 0.5f, dstTop + dstH * 0.72f)
        val mouthW = dstW * 0.18f
        if (mouthOpen > 0.02f) {
            val openH = dstH * 0.05f * mouthOpen
            drawOval(
                color = Color.Black.copy(alpha = 0.5f * mouthOpen),
                topLeft = Offset(mouthC.x - mouthW / 2f, mouthC.y - openH / 2f),
                size = Size(mouthW, openH.coerceAtLeast(2f))
            )
            drawOval(
                color = accent.copy(alpha = 0.8f * intensity * mouthOpen),
                topLeft = Offset(mouthC.x - mouthW / 2f, mouthC.y - openH / 2f),
                size = Size(mouthW, openH.coerceAtLeast(2f)),
                style = Stroke(width = 1.5f)
            )
        } else if (!speaking) {
            drawLine(
                color = accent.copy(alpha = 0.5f * intensity),
                start = Offset(mouthC.x - mouthW / 2f, mouthC.y),
                end = Offset(mouthC.x + mouthW / 2f, mouthC.y),
                strokeWidth = 1.8f
            )
        }
    }

    // Speaking equalizer marks at the bottom edge of the picture.
    if (speaking) {
        val bars = 9
        val barW = dstW * 0.03f
        val gap = dstW * 0.018f
        val totalW = bars * barW + (bars - 1) * gap
        var x = dstLeft + (dstW - totalW) / 2f
        val baseY = dstTop + dstH - dstH * 0.04f
        for (i in 0 until bars) {
            val h = dstH * 0.02f + dstH * 0.06f * abs(sin((i * 0.9f) + flicker * 4.2f))
            drawRoundRect(
                color = accent.copy(alpha = 0.85f * intensity),
                topLeft = Offset(x, baseY - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
            x += barW + gap
        }
    }
}

/**
 * Pulsing glow placeholder used if a picture is chosen but could not be loaded.
 */
@Composable
fun HologramPulseFallback(
    accent: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "pulseFallback")
    val pulse by infinite.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.28f * (0.7f + 0.3f * pulse)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.55f * pulse),
                    accent.copy(alpha = 0.12f * pulse),
                    Color.Transparent
                ),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
        drawCircle(
            color = accent.copy(alpha = 0.8f * pulse),
            radius = r * 0.32f,
            center = c,
            style = Stroke(width = 2.4f)
        )
    }
}
