package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.ShizukuStatus
import com.example.ui.theme.*

/**
 * Persistent status bar at the top of the main screen displaying
 * real-time Shizuku service connectivity with colored indicator (green/red)
 * and interactive refresh button.
 */
@Composable
fun ShizukuPersistentStatusBar(
  shizukuStatus: ShizukuStatus,
  onRefresh: () -> Unit,
  onRequestPermission: () -> Unit,
  onOpenShizuku: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isConnected = shizukuStatus == ShizukuStatus.ACTIVE
  val indicatorColor = if (isConnected) NeonGreen else NeonRed

  val infiniteTransition = rememberInfiniteTransition(label = "shizukuPulse")
  val pulseAlpha by infiniteTransition.animateFloat(
    initialValue = 0.45f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(800, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "pulseAlpha"
  )

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 3.dp),
    shape = RoundedCornerShape(8.dp),
    color = CyberSurfaceElevated.copy(alpha = 0.90f),
    border = androidx.compose.foundation.BorderStroke(
      width = 0.5.dp,
      color = if (isConnected) NeonGreen.copy(alpha = 0.4f) else NeonRed.copy(alpha = 0.5f)
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      // Left: Indicator dot & Single-line Status text
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f, fill = false)
      ) {
        // Colored Indicator (Green / Red)
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(indicatorColor.copy(alpha = pulseAlpha))
        )

        Spacer(modifier = Modifier.width(6.dp))

        Text(
          text = "SHIZUKU: ",
          color = TextSecondary,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace,
          letterSpacing = 0.5.sp
        )
        Text(
          text = when (shizukuStatus) {
            ShizukuStatus.ACTIVE -> "AKTIF & TERHUBUNG"
            ShizukuStatus.NEED_PERMISSION -> "PERLU IZIN"
            ShizukuStatus.NOT_RUNNING -> "BELUM AKTIF"
            ShizukuStatus.NOT_INSTALLED -> "BELUM TERPASANG"
            ShizukuStatus.ROOT_FALLBACK -> "ROOT FALLBACK"
          },
          color = indicatorColor,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
      }

      Spacer(modifier = Modifier.width(6.dp))

      // Right: Quick Action Chip + Refresh Button
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) {
          FilledTonalButton(
            onClick = onRequestPermission,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 1.dp),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = NeonRed.copy(alpha = 0.2f),
              contentColor = NeonRed
            ),
            modifier = Modifier.height(22.dp)
          ) {
            Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(10.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text("Minta Izin", fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
          }
        } else if (shizukuStatus == ShizukuStatus.NOT_RUNNING || shizukuStatus == ShizukuStatus.NOT_INSTALLED) {
          FilledTonalButton(
            onClick = onOpenShizuku,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 1.dp),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = NeonCyan.copy(alpha = 0.2f),
              contentColor = NeonCyan
            ),
            modifier = Modifier.height(22.dp)
          ) {
            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(10.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text("Buka", fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
          }
        }

        // Compact Refresh Button
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.size(22.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Refresh Shizuku Status",
            tint = if (isConnected) NeonGreen else NeonCyan,
            modifier = Modifier.size(13.dp)
          )
        }
      }
    }
  }
}
