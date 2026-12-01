package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AdbCoreDiagnostics
import com.example.ui.theme.*

/**
 * Diagnostic card that retrieves and displays core device info like model,
 * bootloader status, and battery health using ADB shell commands.
 */
@Composable
fun AdbCoreDiagnosticsCard(
  diagnostics: AdbCoreDiagnostics,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier
) {
  val blColor = if (!diagnostics.bootloaderLocked) LaserGreen else NeonYellow
  val batColor = if (diagnostics.batteryHealth.contains("Good", true)) LaserGreen else NeonRed

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = CyberSurfaceElevated.copy(alpha = 0.95f),
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f))
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header: Title, Last Updated, Refresh Button
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.PermDeviceInformation,
            contentDescription = null,
            tint = NeonCyan,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Column {
            Text(
              text = "ADB CORE DEVICE DIAGNOSTICS",
              color = NeonCyan,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              letterSpacing = 0.5.sp
            )
            Text(
              text = "Diperoleh via ADB shell getprop & dumpsys",
              color = TextTertiary,
              fontSize = 8.5.sp
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (diagnostics.lastUpdated.isNotBlank()) {
            Text(
              text = diagnostics.lastUpdated,
              color = TextTertiary,
              fontSize = 9.sp,
              fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.width(6.dp))
          }

          IconButton(
            onClick = onRefresh,
            modifier = Modifier.size(28.dp),
            enabled = !diagnostics.isLoading
          ) {
            if (diagnostics.isLoading) {
              CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(16.dp), strokeWidth = 1.5.dp)
            } else {
              Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh Diagnostik",
                tint = NeonCyan,
                modifier = Modifier.size(16.dp)
              )
            }
          }
        }
      }

      // Device Model & Brand Hero Tile
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = CyberSurface,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Smartphone,
              contentDescription = null,
              tint = NeonCyan,
              modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "${diagnostics.brand} ${diagnostics.model}",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "Codename: ${diagnostics.deviceCodename} | ABI: ${diagnostics.cpuAbi}",
                color = TextTertiary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }

          Surface(
            shape = RoundedCornerShape(4.dp),
            color = NeonCyan.copy(alpha = 0.12f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan)
          ) {
            Text(
              text = "ADB SHELL",
              color = NeonCyan,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
      }

      // Diagnostics 3-Column Grid: Bootloader, Battery, OS
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // 1. Bootloader Status Card
        DiagnosticMetricBlock(
          title = "BOOTLOADER",
          mainText = if (diagnostics.bootloaderLocked) "LOCKED" else "UNLOCKED",
          subText = "AVB: ${diagnostics.verifiedBootState}",
          icon = if (diagnostics.bootloaderLocked) Icons.Default.Lock else Icons.Default.LockOpen,
          accentColor = blColor,
          modifier = Modifier.weight(1f)
        )

        // 2. Battery Health Card
        DiagnosticMetricBlock(
          title = "BATTERY HEALTH",
          mainText = "${diagnostics.batteryLevel}% (${diagnostics.batteryHealth.takeWhile { it != ' ' && it != '(' }})",
          subText = "${diagnostics.batteryTemperatureCelsius}°C • ${diagnostics.batteryVoltageMv}mV",
          icon = Icons.Default.BatteryChargingFull,
          accentColor = batColor,
          modifier = Modifier.weight(1.1f)
        )

        // 3. Android Version Card
        DiagnosticMetricBlock(
          title = "OS & PATCH",
          mainText = diagnostics.androidVersion.substringBefore(" ("),
          subText = "Patch: ${diagnostics.securityPatch}",
          icon = Icons.Default.Android,
          accentColor = NeonPurple,
          modifier = Modifier.weight(1f)
        )
      }
    }
  }
}

@Composable
private fun DiagnosticMetricBlock(
  title: String,
  mainText: String,
  subText: String,
  icon: ImageVector,
  accentColor: Color,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(0.5.dp, accentColor.copy(alpha = 0.5f))
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = title,
          color = TextTertiary,
          fontSize = 8.sp,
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
        text = mainText,
        color = accentColor,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Black,
        fontFamily = FontFamily.Monospace
      )

      Text(
        text = subText,
        color = TextSecondary,
        fontSize = 8.sp,
        maxLines = 1
      )
    }
  }
}
