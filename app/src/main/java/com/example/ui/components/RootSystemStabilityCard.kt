package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SystemStabilityLevel
import com.example.model.SystemStabilityMetrics
import com.example.ui.theme.*

/**
 * Dashboard card in Root Mode that displays real-time CPU usage,
 * temperature, and memory load to ensure system stability during heavy flashing operations.
 */
@Composable
fun RootSystemStabilityCard(
  metrics: SystemStabilityMetrics,
  modifier: Modifier = Modifier,
  isCompactRow: Boolean = false
) {
  val levelColor = when (metrics.stabilityLevel) {
    SystemStabilityLevel.STABLE -> LaserGreen
    SystemStabilityLevel.WARM -> NeonYellow
    SystemStabilityLevel.CRITICAL -> NeonRed
  }

  val animatedBorderColor by animateColorAsState(
    targetValue = levelColor.copy(alpha = 0.6f),
    animationSpec = tween(500),
    label = "stabilityBorder"
  )

  val cpuColor = if (metrics.cpuUsagePercent > 80) NeonRed else NeonCyan
  val tempColor = when {
    metrics.temperatureCelsius >= 48f -> NeonRed
    metrics.temperatureCelsius >= 40f -> NeonYellow
    else -> LaserGreen
  }
  val memColor = if (metrics.memoryPercent > 85) NeonRed else NeonPurple

  if (isCompactRow) {
    Surface(
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(10.dp),
      color = CyberSurfaceElevated.copy(alpha = 0.95f),
      border = androidx.compose.foundation.BorderStroke(0.8.dp, animatedBorderColor)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Security,
            contentDescription = null,
            tint = levelColor,
            modifier = Modifier.size(15.dp)
          )
          Text(
            text = "STABILITY",
            color = TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.6.sp
          )
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = levelColor.copy(alpha = 0.15f),
            border = androidx.compose.foundation.BorderStroke(0.7.dp, levelColor)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Box(
                modifier = Modifier
                  .size(6.dp)
                  .clip(CircleShape)
                  .background(levelColor)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = metrics.stabilityLevel.label,
                color = levelColor,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          CompactMetricPill(
            icon = Icons.Default.Speed,
            label = "CPU",
            value = "${metrics.cpuUsagePercent}%",
            accentColor = cpuColor
          )
          CompactMetricPill(
            icon = Icons.Default.Thermostat,
            label = "TEMP",
            value = "${metrics.temperatureCelsius}°C",
            accentColor = tempColor
          )
          CompactMetricPill(
            icon = Icons.Default.Memory,
            label = "RAM",
            value = "${metrics.memoryPercent}%",
            accentColor = memColor
          )
        }
      }
    }
    return
  }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = CyberSurfaceElevated.copy(alpha = 0.95f),
    border = androidx.compose.foundation.BorderStroke(1.dp, animatedBorderColor)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // Header: Title and Stability Status Pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.Security,
            contentDescription = null,
            tint = levelColor,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "HARDWARE STABILITY MONITOR",
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.5.sp
          )
        }

        Surface(
          shape = RoundedCornerShape(20.dp),
          color = levelColor.copy(alpha = 0.15f),
          border = androidx.compose.foundation.BorderStroke(0.8.dp, levelColor)
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(levelColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = metrics.stabilityLevel.label,
              color = levelColor,
              fontSize = 9.sp,
              fontWeight = FontWeight.Black,
              fontFamily = FontFamily.Monospace
            )
          }
        }
      }

      // Metric Gauges Grid (CPU, Temperature, RAM)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // CPU Usage Metric
        MetricGaugeTile(
          title = "CPU USAGE",
          value = "${metrics.cpuUsagePercent}%",
          subtitle = "${metrics.cpuCores} Cores Active",
          fraction = (metrics.cpuUsagePercent / 100f).coerceIn(0f, 1f),
          icon = Icons.Default.Speed,
          accentColor = cpuColor,
          modifier = Modifier.weight(1f)
        )

        // Temperature Metric
        MetricGaugeTile(
          title = "TEMPERATURE",
          value = "${metrics.temperatureCelsius}°C",
          subtitle = if (metrics.temperatureCelsius < 40f) "Thermal Normal" else "Thermal Warning",
          fraction = (metrics.temperatureCelsius / 70f).coerceIn(0f, 1f),
          icon = Icons.Default.Thermostat,
          accentColor = tempColor,
          modifier = Modifier.weight(1f)
        )

        // Memory Load Metric
        val usedGb = String.format(java.util.Locale.US, "%.1f", metrics.memoryUsedMb / 1024f)
        val totalGb = String.format(java.util.Locale.US, "%.1f", metrics.memoryTotalMb / 1024f)
        MetricGaugeTile(
          title = "RAM LOAD",
          value = "${metrics.memoryPercent}%",
          subtitle = "$usedGb / $totalGb GB",
          fraction = (metrics.memoryPercent / 100f).coerceIn(0f, 1f),
          icon = Icons.Default.Memory,
          accentColor = memColor,
          modifier = Modifier.weight(1f)
        )
      }

      // Stability Safety Advisory Banner
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        color = CyberSurface,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.5f))
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "SAFETY: ",
            color = levelColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
          Text(
            text = metrics.stabilityMessage,
            color = TextSecondary,
            fontSize = 9.sp,
            maxLines = 2
          )
        }
      }
    }
  }
}

@Composable
private fun CompactMetricPill(
  icon: ImageVector,
  label: String,
  value: String,
  accentColor: Color
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(0.5.dp, accentColor.copy(alpha = 0.45f))
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = accentColor,
        modifier = Modifier.size(13.dp)
      )
      Text(
        text = label,
        color = TextTertiary,
        fontSize = 8.5.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace
      )
      Text(
        text = value,
        color = accentColor,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Black,
        fontFamily = FontFamily.Monospace
      )
    }
  }
}

@Composable
private fun MetricGaugeTile(
  title: String,
  value: String,
  subtitle: String,
  fraction: Float,
  icon: ImageVector,
  accentColor: Color,
  modifier: Modifier = Modifier
) {
  val animatedProgress by animateFloatAsState(
    targetValue = fraction,
    animationSpec = tween(400),
    label = "gaugeProgress"
  )

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.7f))
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = title,
          color = TextTertiary,
          fontSize = 8.5.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(13.dp)
        )
      }

      Text(
        text = value,
        color = accentColor,
        fontSize = 14.sp,
        fontWeight = FontWeight.Black,
        fontFamily = FontFamily.Monospace
      )

      // Linear Cyber Progress Bar
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(4.dp)
          .clip(RoundedCornerShape(2.dp))
          .background(CyberSurfaceElevated)
      ) {
        Box(
          modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(animatedProgress)
            .background(
              Brush.horizontalGradient(
                listOf(accentColor.copy(alpha = 0.6f), accentColor)
              )
            )
        )
      }

      Text(
        text = subtitle,
        color = TextTertiary,
        fontSize = 8.sp,
        maxLines = 1
      )
    }
  }
}
