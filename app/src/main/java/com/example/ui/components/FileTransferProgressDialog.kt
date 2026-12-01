package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.FileTransferUiState
import com.example.model.TransferDirection
import com.example.model.TransferStatus
import com.example.ui.theme.*

@Composable
fun FileTransferProgressDialog(
  transferState: FileTransferUiState,
  onDismiss: () -> Unit,
  onCancel: (() -> Unit)? = null
) {
  if (!transferState.isVisible) return

  val isUpload = transferState.direction == TransferDirection.UPLOAD
  val isInstallLocal = transferState.direction == TransferDirection.INSTALL_LOCAL
  val accentColor = when (transferState.status) {
    TransferStatus.SUCCESS -> NeonGreen
    TransferStatus.ERROR -> NeonRed
    TransferStatus.CANCELLED -> NeonYellow
    else -> when (transferState.direction) {
      TransferDirection.UPLOAD -> NeonGreen
      TransferDirection.INSTALL_LOCAL -> NeonPurple
      TransferDirection.DOWNLOAD -> NeonCyan
    }
  }

  // Pulsing animation for transferring state
  val infiniteTransition = rememberInfiniteTransition(label = "pulse")
  val pulseAlpha by infiniteTransition.animateFloat(
    initialValue = 0.4f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(800, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "alpha"
  )

  Dialog(
    onDismissRequest = {
      if (!transferState.isTransferring) {
        onDismiss()
      }
    },
    properties = DialogProperties(
      dismissOnBackPress = !transferState.isTransferring,
      dismissOnClickOutside = !transferState.isTransferring
    )
  ) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.8f)),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp)
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // Top Header with Direction Badge
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.15f))
                .border(1.dp, accentColor.copy(alpha = 0.5f), CircleShape),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = when {
                  transferState.isSuccess -> Icons.Default.CheckCircle
                  transferState.isError -> Icons.Default.ErrorOutline
                  transferState.isCancelled -> Icons.Default.Cancel
                  isInstallLocal -> Icons.Default.InstallMobile
                  isUpload -> Icons.Default.CloudUpload
                  else -> Icons.Default.CloudDownload
                },
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = when {
                  transferState.isCancelled -> "PROSES DIBATALKAN"
                  transferState.isSuccess -> when {
                    isInstallLocal -> "SIAP DIPASANG DI HP INI"
                    isUpload -> "UNGGAH BERHASIL"
                    else -> "UNDUH BERHASIL"
                  }
                  transferState.isError -> when {
                    isInstallLocal -> "PEMASANGAN GAGAL"
                    isUpload -> "UNGGAH GAGAL"
                    else -> "UNDUH GAGAL"
                  }
                  isInstallLocal -> "MEMASANG KE HP INI"
                  isUpload -> "MENGUNGGAH BERKAS"
                  else -> "MENGUNDUH BERKAS"
                },
                color = accentColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.5.sp
              )
              Text(
                text = when {
                  isInstallLocal -> "Target: HP Ini (PackageInstaller)"
                  transferState.isLocalTarget -> "Target: Penyimpanan Lokal"
                  else -> "Target: Remote ADB"
                },
                color = TextTertiary,
                fontSize = 10.sp
              )
            }
          }

          // Close button when not transferring
          if (!transferState.isTransferring) {
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(28.dp)
            ) {
              Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
          }
        }

        // File Details Card
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = CyberVoid,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.InsertDriveFile,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = transferState.fileName,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
              )
            }

            if (transferState.destinationPath.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = if (isUpload) Icons.Default.Output else Icons.Default.FolderSpecial,
                  contentDescription = null,
                  tint = TextTertiary,
                  modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (isUpload) "Tujuan: ${transferState.destinationPath}" else "Tersimpan: ${transferState.destinationPath}",
                  color = TextSecondary,
                  fontSize = 10.5.sp,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }
        }

        // Live Progress Section
        if (transferState.isTransferring) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = transferState.message.ifBlank { "Mentransfer berkas..." },
                color = TextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
              )
              Text(
                text = if (transferState.progress >= 0f) "${(transferState.progress * 100).toInt()}%" else "...",
                color = accentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
            }

            if (transferState.progress >= 0f) {
              LinearProgressIndicator(
                progress = { transferState.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(8.dp)
                  .clip(RoundedCornerShape(4.dp)),
                color = accentColor,
                trackColor = CyberVoid
              )
            } else {
              LinearProgressIndicator(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(8.dp)
                  .clip(RoundedCornerShape(4.dp)),
                color = accentColor,
                trackColor = CyberVoid
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(
                text = "Status: Memproses data",
                color = TextTertiary,
                fontSize = 10.sp
              )
              Text(
                text = "Jangan cabut kabel / tutup layar",
                color = NeonYellow.copy(alpha = pulseAlpha),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
              )
            }
          }
        }

        // Success State Details
        if (transferState.isSuccess) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = NeonGreen.copy(alpha = 0.08f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonGreen.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Check, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Eksekusi Transfer Berhasil!",
                  color = NeonGreen,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold
                )
              }
              Text(
                text = transferState.message,
                color = TextPrimary,
                fontSize = 11.5.sp
              )
              if (transferState.durationMs > 0) {
                Text(
                  text = "Waktu eksekusi: ${transferState.durationMs} ms",
                  color = TextTertiary,
                  fontSize = 10.sp,
                  fontFamily = FontFamily.Monospace
                )
              }
            }
          }
        }

        // Error State Details
        if (transferState.isError) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = NeonRed.copy(alpha = 0.08f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonRed.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = NeonRed, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Eksekusi Gagal",
                  color = NeonRed,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold
                )
              }
              Text(
                text = transferState.errorMessage ?: transferState.message,
                color = TextPrimary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace
              )
              HorizontalDivider(color = NeonRed.copy(alpha = 0.2f), thickness = 0.5.dp)
              Text(
                text = if (transferState.isLocalTarget) {
                  "Tips: Jika menulis ke direktori sistem atau /sdcard dibatasi OS, berikan izin Root Superuser atau aktifkan Shizuku."
                } else {
                  "Tips: Pastikan koneksi USB OTG stabil, USB Debugging aktif di HP target, dan otorisasi ADB telah disetujui."
                },
                color = TextSecondary,
                fontSize = 10.sp
              )
            }
          }
        }

        // Cancelled State Details
        if (transferState.isCancelled) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = NeonYellow.copy(alpha = 0.08f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonYellow.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cancel, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Proses Dibatalkan",
                  color = NeonYellow,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold
                )
              }
              Text(
                text = transferState.message.ifBlank { "Transfer/pemasangan dihentikan sebelum 100% dan berkas sementara sudah dibersihkan." },
                color = TextPrimary,
                fontSize = 11.5.sp
              )
            }
          }
        }

        // Action Buttons
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (transferState.isTransferring) {
            if (onCancel != null && transferState.progress < 1f) {
              Button(
                onClick = onCancel,
                colors = ButtonDefaults.buttonColors(containerColor = NeonRedDark),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
              ) {
                Icon(Icons.Default.Cancel, contentDescription = "Batalkan proses", tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Batalkan", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }
            }
            OutlinedButton(
              onClick = onDismiss,
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
              border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
            ) {
              Text("Latar Belakang", color = TextSecondary, fontSize = 11.sp)
            }
          } else {
            Button(
              onClick = onDismiss,
              colors = ButtonDefaults.buttonColors(
                containerColor = when {
                  transferState.isSuccess -> NeonGreenDark
                  transferState.isCancelled -> NeonYellow
                  else -> NeonCyanDark
                }
              ),
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
            ) {
              Text(
                text = if (transferState.isSuccess) "Selesai" else "Tutup",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
              )
            }
          }
        }
      }
    }
  }
}
