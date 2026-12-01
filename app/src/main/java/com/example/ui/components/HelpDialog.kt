package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.*

@Composable
fun HelpDialog(
  onOpenDiagnostics: (() -> Unit)? = null,
  onDismiss: () -> Unit
) {
  Dialog(onDismissRequest = onDismiss) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(CyberSurface)
        .border(
          width = 1.dp,
          brush = Brush.verticalGradient(listOf(NeonCyan, BorderGlow)),
          shape = RoundedCornerShape(24.dp)
        )
        .padding(20.dp)
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // Title
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.HelpOutline, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Panduan Singkat",
              color = TextPrimary,
              fontSize = 18.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
          }
        }

        Divider(color = BorderGlow)

        // OTG & Cable Step
        HelpStepCard(
          icon = Icons.Default.Usb,
          title = "1. Sambungkan via Kabel OTG",
          desc = "Colokkan adapter OTG ke HP ini, lalu sambungkan kabel data USB ke HP target. Jika perangkat Anda memiliki opsi 'Koneksi OTG' di Pengaturan, pastikan opsi tersebut diaktifkan."
        )

        // Fastboot Step
        HelpStepCard(
          icon = Icons.Default.Bolt,
          title = "2. Mode Fastboot (Untuk Flashing)",
          desc = "Matikan HP target, lalu tekan tombol Power + Volume Down bersamaan sampai muncul logo Fastboot. Tab 'Flash' akan langsung mendeteksi HP dan siap flash boot/recovery."
        )

        // ADB Step
        HelpStepCard(
          icon = Icons.Default.PhoneAndroid,
          title = "3. Mode ADB (Debloater & Install APK)",
          desc = "Nyalakan HP target, buka Pengaturan -> Opsi Pengembang -> Aktifkan 'USB Debugging'. Saat dicolok, lihat layar HP target dan pilih 'Selalu Izinkan dari komputer/HP ini'."
        )

        // Root Mode Step
        HelpStepCard(
          icon = Icons.Default.Security,
          title = "4. Mode Root (Flashing Mandiri di HP Ini)",
          desc = "Jika HP ini sudah di-root (Magisk/KernelSU/APatch), gunakan tab 'Root Mode' untuk mem-flash file .img (boot, recovery, init_boot, dll) langsung ke blok partisi tanpa butuh HP kedua atau PC. Tersedia juga Root Explorer dan System Tweaks."
        )

        // Universal Connection & USB Loop Troubleshooting Step
        if (onOpenDiagnostics != null) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .background(NeonYellow.copy(alpha = 0.1f))
              .border(1.dp, NeonYellow.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.Troubleshoot, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Troubleshooting USB & Shizuku",
                color = NeonYellow,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
              )
            }
            Text(
              text = "Jika USB Debugging kedip-kedip, koneksi putus-nyambung, atau Shizuku belum aktif, periksa panduan diagnostik interaktif kami.",
              color = TextPrimary,
              fontSize = 11.sp,
              lineHeight = 16.sp
            )
            Button(
              onClick = {
                onDismiss()
                onOpenDiagnostics()
              },
              colors = ButtonDefaults.buttonColors(containerColor = CyberSurfaceElevated),
              border = androidx.compose.foundation.BorderStroke(1.dp, NeonYellow),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth().height(36.dp)
            ) {
              Text("Buka Diagnostik & Solusi USB", color = NeonYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          }
        }

        Button(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth(),
          colors = ButtonDefaults.buttonColors(containerColor = NeonCyanDark),
          shape = RoundedCornerShape(12.dp)
        ) {
          Text("Saya Mengerti", color = Color.White, fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@Composable
private fun HelpStepCard(
  icon: ImageVector,
  title: String,
  desc: String
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, BorderGlow, RoundedCornerShape(14.dp))
      .padding(14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = title,
        color = NeonCyan,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = desc,
      color = TextSecondary,
      fontSize = 12.sp,
      lineHeight = 17.sp
    )
  }
}
