package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.FlashProgressState
import com.example.model.FlashStage
import com.example.ui.theme.*

@Composable
fun FlashProgressDialog(
  state: FlashProgressState,
  onDismiss: () -> Unit,
  onCancel: (() -> Unit)? = null
) {
  if (state.stage == FlashStage.IDLE) return

  Dialog(onDismissRequest = {
    if (!state.isFlashing) onDismiss()
  }) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(20.dp))
        .background(CyberSurface)
        .border(
          width = 1.5.dp,
          brush = Brush.linearGradient(
            listOf(
              if (state.stage == FlashStage.COMPLETED) LaserGreen else if (state.stage == FlashStage.FAILED) CrimsonAlert else NeonCyan,
              NeonPurple
            )
          ),
          shape = RoundedCornerShape(20.dp)
        )
        .padding(22.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      // Header icon
      Box(
        modifier = Modifier
          .size(54.dp)
          .clip(CircleShape)
          .background(
            if (state.stage == FlashStage.COMPLETED) LaserGreen.copy(alpha = 0.15f)
            else if (state.stage == FlashStage.FAILED) CrimsonAlert.copy(alpha = 0.15f)
            else NeonCyan.copy(alpha = 0.15f)
          ),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = when (state.stage) {
            FlashStage.COMPLETED -> Icons.Default.CheckCircle
            FlashStage.FAILED -> Icons.Default.Error
            else -> Icons.Default.FlashOn
          },
          contentDescription = null,
          tint = when (state.stage) {
            FlashStage.COMPLETED -> LaserGreen
            FlashStage.FAILED -> CrimsonAlert
            else -> NeonCyan
          },
          modifier = Modifier.size(28.dp)
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = if (state.stage == FlashStage.COMPLETED) "FLASH COMPLETE"
        else if (state.stage == FlashStage.FAILED) "FLASH FAILED"
        else "FLASHING IN PROGRESS",
        color = when (state.stage) {
          FlashStage.COMPLETED -> LaserGreen
          FlashStage.FAILED -> CrimsonAlert
          else -> NeonCyan
        },
        fontSize = 17.sp,
        fontWeight = FontWeight.Black,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 1.sp
      )

      Text(
        text = "Partition: ${state.targetPartition}",
        color = TextPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(top = 4.dp)
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Stage description
      Text(
        text = state.stage.title,
        color = NeonPurple,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center
      )

      Spacer(modifier = Modifier.height(12.dp))

      // Progress bar
      LinearProgressIndicator(
        progress = { state.progress },
        modifier = Modifier
          .fillMaxWidth()
          .height(10.dp)
          .clip(RoundedCornerShape(5.dp)),
        color = if (state.stage == FlashStage.COMPLETED) LaserGreen else NeonCyan,
        trackColor = CyberSurfaceElevated
      )

      Spacer(modifier = Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = "${(state.progress * 100).toInt()}%",
          color = TextPrimary,
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        if (state.speedMBs > 0) {
          Text(
            text = "%.1f MB/s".format(state.speedMBs),
            color = PlasmaAmber,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Details log box
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(TerminalBackground)
          .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
          .padding(10.dp)
      ) {
        Text(
          text = state.message.ifBlank { "Executing fastboot flash sparse protocol..." },
          color = TerminalText,
          fontSize = 11.sp,
          fontFamily = FontFamily.Monospace,
          lineHeight = 15.sp
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      AnimatedVisibility(visible = state.isFlashing && onCancel != null) {
        OutlinedButton(
          onClick = { onCancel?.invoke() },
          colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
          border = androidx.compose.foundation.BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.7f)),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
        ) {
          Text(
            text = "BATALKAN PROSES",
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
          )
        }
      }

      AnimatedVisibility(visible = !state.isFlashing) {
        Button(
          onClick = onDismiss,
          colors = ButtonDefaults.buttonColors(
            containerColor = if (state.stage == FlashStage.COMPLETED) LaserGreen else NeonCyan,
            contentColor = CyberVoid
          ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
        ) {
          Text(
            text = "DISMISS",
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
          )
        }
      }
    }
  }
}
