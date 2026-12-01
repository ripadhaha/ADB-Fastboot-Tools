package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class SnowFlake(
  var xNorm: Float,
  var yNorm: Float,
  val radiusDp: Float,
  val speedFactor: Float,
  val alpha: Float,
  val driftPhase: Float,
  val driftAmplitudeDp: Float,
  val driftFrequency: Float,
  val isCrystal: Boolean
)

private class MatrixStream(
  var yNorm: Float,
  val speedFactor: Float,
  val trailLength: Int,
  val seed: Int,
  val brightness: Float
)

private val MATRIX_GLYPHS = charArrayOf(
  '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
  'A', 'B', 'C', 'D', 'E', 'F',
  'ｱ', 'ｲ', 'ｳ', 'ｴ', 'ｵ', 'ｶ', 'ｷ', 'ｸ', 'ｹ', 'ｺ',
  'ｻ', 'ｼ', 'ｽ', 'ｾ', 'ｿ', 'ﾀ', 'ﾁ', 'ﾂ', 'ﾃ', 'ﾄ',
  '$', '#', '>', '_', ':'
)

/**
 * Lightweight, non-intrusive background ambient animation layer (Snowfall or Matrix Rain).
 * Always rendered BEHIND all menus, cards, and interactive UI so it never blocks touch input or readability.
 */
@Composable
fun AmbientBackgroundEffect(
  config: AmbientEffectConfig,
  modifier: Modifier = Modifier
) {
  if (!config.enabled) return

  val isLightTheme = AppThemeState.currentTheme.isLight
  val primaryColor = NeonCyan
  val greenColor = LaserGreen
  val currentSpeed by rememberUpdatedState(config.speed)

  when (config.type) {
    BackgroundEffectType.SNOW -> {
      SnowfallCanvas(
        speedProvider = { currentSpeed },
        isLightTheme = isLightTheme,
        accentColor = primaryColor,
        modifier = modifier.fillMaxSize()
      )
    }
    BackgroundEffectType.MATRIX -> {
      MatrixRainCanvas(
        speedProvider = { currentSpeed },
        isLightTheme = isLightTheme,
        primaryColor = primaryColor,
        trailColor = greenColor,
        modifier = modifier.fillMaxSize()
      )
    }
  }
}

@Composable
private fun SnowfallCanvas(
  speedProvider: () -> Float,
  isLightTheme: Boolean,
  accentColor: Color,
  modifier: Modifier = Modifier
) {
  val flakes = remember {
    val rng = Random(4207)
    List(64) { i ->
      val depth = rng.nextFloat() // 0 = far/small/slow, 1 = near/larger/faster
      SnowFlake(
        xNorm = rng.nextFloat(),
        yNorm = rng.nextFloat(),
        radiusDp = 1.4f + depth * 3.1f,
        speedFactor = 0.045f + depth * 0.095f,
        alpha = 0.20f + depth * 0.42f,
        driftPhase = rng.nextFloat() * (2f * PI.toFloat()),
        driftAmplitudeDp = 6f + (1f - depth) * 14f,
        driftFrequency = 0.55f + rng.nextFloat() * 0.9f,
        isCrystal = i % 5 == 0 && depth > 0.55f
      )
    }
  }

  var elapsedSec by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(Unit) {
    var lastFrameNanos = 0L
    while (true) {
      withFrameNanos { frameNanos ->
        if (lastFrameNanos != 0L) {
          val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
          val speed = speedProvider()
          elapsedSec += dt
          for (flake in flakes) {
            flake.yNorm += flake.speedFactor * speed * dt
            if (flake.yNorm > 1.05f) {
              flake.yNorm = -0.04f
              flake.xNorm = (flake.xNorm + 0.37f) % 1f
            }
          }
        }
        lastFrameNanos = frameNanos
      }
    }
  }

  val baseColor = if (isLightTheme) accentColor else Color(0xFFEAF6FF)
  val haloColor = if (isLightTheme) accentColor else accentColor

  Canvas(modifier = modifier) {
    // Read elapsedSec so Compose redraws smoothly each frame
    val t = elapsedSec
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@Canvas

    val densityScale = density
    val alphaScale = if (isLightTheme) 0.72f else 0.92f

    for (flake in flakes) {
      val swayPx = sin(t * flake.driftFrequency + flake.driftPhase) * flake.driftAmplitudeDp * densityScale
      val cx = (flake.xNorm * w + swayPx).let {
        when {
          it < -20f -> it + w + 40f
          it > w + 20f -> it - w - 40f
          else -> it
        }
      }
      val cy = flake.yNorm * h
      val radiusPx = flake.radiusDp * densityScale
      val a = (flake.alpha * alphaScale).coerceIn(0.08f, 0.65f)

      // Soft ambient glow behind flake
      drawCircle(
        color = haloColor.copy(alpha = a * 0.24f),
        radius = radiusPx * 2.1f,
        center = Offset(cx, cy)
      )

      // Crisp snow core
      drawCircle(
        color = baseColor.copy(alpha = a),
        radius = radiusPx,
        center = Offset(cx, cy)
      )

      // Subtle 6-point crystal sparkle on select flakes
      if (flake.isCrystal) {
        val arm = radiusPx * 1.65f
        val stroke = (0.8f * densityScale).coerceAtLeast(1f)
        for (spoke in 0 until 3) {
          val angle = (spoke * PI / 3.0) + (t * 0.25)
          val dx = (cos(angle) * arm).toFloat()
          val dy = (sin(angle) * arm).toFloat()
          drawLine(
            color = baseColor.copy(alpha = a * 0.75f),
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
            strokeWidth = stroke
          )
        }
      }
    }
  }
}

@Composable
private fun MatrixRainCanvas(
  speedProvider: () -> Float,
  isLightTheme: Boolean,
  primaryColor: Color,
  trailColor: Color,
  modifier: Modifier = Modifier
) {
  val columnCount = 34
  val streams = remember {
    val rng = Random(9013)
    List(columnCount) { idx ->
      MatrixStream(
        yNorm = rng.nextFloat() * 1.4f - 0.4f,
        speedFactor = 0.11f + rng.nextFloat() * 0.20f,
        trailLength = 8 + rng.nextInt(11),
        seed = rng.nextInt(10_000) + idx * 31,
        brightness = 0.55f + rng.nextFloat() * 0.45f
      )
    }
  }

  val textPaint = remember {
    Paint().apply {
      isAntiAlias = true
      typeface = Typeface.MONOSPACE
      textAlign = Paint.Align.CENTER
    }
  }

  var elapsedSec by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(Unit) {
    var lastFrameNanos = 0L
    while (true) {
      withFrameNanos { frameNanos ->
        if (lastFrameNanos != 0L) {
          val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
          val speed = speedProvider()
          elapsedSec += dt
          for (stream in streams) {
            stream.yNorm += stream.speedFactor * speed * dt
            if (stream.yNorm > 1.45f) {
              stream.yNorm = -0.25f - (stream.seed % 17) * 0.015f
            }
          }
        }
        lastFrameNanos = frameNanos
      }
    }
  }

  val headColor = if (isLightTheme) primaryColor else Color(0xFFD8FFF0)
  val bodyColor = trailColor

  Canvas(modifier = modifier) {
    val t = elapsedSec
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@Canvas

    val densityScale = density
    val stepY = 16f * densityScale
    val activeCols = (w / (18f * densityScale)).toInt().coerceIn(14, columnCount)
    val colWidth = w / activeCols
    val glyphTick = (t * 6.5f).toInt()
    val maxAlpha = if (isLightTheme) 0.28f else 0.42f

    textPaint.textSize = 12f * densityScale

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      for (col in 0 until activeCols) {
        val stream = streams[col]
        val x = col * colWidth + colWidth * 0.5f
        val headY = stream.yNorm * h

        for (step in 0 until stream.trailLength) {
          val charY = headY - step * stepY
          if (charY < -stepY || charY > h + stepY) continue

          val fade = (1f - (step.toFloat() / stream.trailLength.toFloat()))
          val alpha = (fade * fade * stream.brightness * maxAlpha).coerceIn(0.02f, 0.52f)
          val glyphIndex = ((stream.seed + step * 7 + glyphTick + col * 3) and 0x7FFFFFFF) % MATRIX_GLYPHS.size
          val ch = MATRIX_GLYPHS[glyphIndex].toString()

          textPaint.color = if (step == 0) {
            headColor.copy(alpha = (alpha * 1.45f).coerceAtMost(if (isLightTheme) 0.48f else 0.72f)).toArgb()
          } else {
            bodyColor.copy(alpha = alpha).toArgb()
          }

          native.drawText(ch, x, charY, textPaint)
        }
      }
    }
  }
}
