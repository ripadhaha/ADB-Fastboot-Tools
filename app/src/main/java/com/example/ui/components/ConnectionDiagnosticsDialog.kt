package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.PhysicalUsbDevice
import com.example.service.ShizukuDiagnosticReport
import com.example.service.ShizukuStatus
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

/**
 * Diagnostic UI component that checks Shizuku service connectivity status
 * and provides comprehensive troubleshooting steps for USB debugging connection loops,
 * universally applicable to all Android devices.
 */
@Composable
fun ConnectionDiagnosticsDialog(
  viewModel: MainViewModel,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  val shizukuReport by viewModel.shizukuDiagnosticReport.collectAsState()
  val isTestingShizuku by viewModel.isTestingShizuku.collectAsState()
  val shizukuTestOutput by viewModel.shizukuTestOutput.collectAsState()
  val shizukuTestSuccess by viewModel.shizukuTestSuccess.collectAsState()
  val attachedUsbDevices by viewModel.attachedUsbDevices.collectAsState()

  // 0: Shizuku Service Health, 1: Universal USB Loop Wizard
  var activeTab by remember { mutableIntStateOf(0) }

  // Refresh data upon opening
  LaunchedEffect(Unit) {
    viewModel.refreshShizukuDiagnostics()
    viewModel.refreshUsbDevices()
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .fillMaxHeight(0.92f)
        .clip(RoundedCornerShape(24.dp))
        .background(CyberSurface)
        .border(
          width = 1.dp,
          brush = Brush.verticalGradient(listOf(NeonCyan, BorderGlow, NeonPurple.copy(alpha = 0.5f))),
          shape = RoundedCornerShape(24.dp)
        )
        .padding(18.dp)
    ) {
      Column(
        modifier = Modifier.fillMaxSize()
      ) {
        // Top Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CyberSurfaceElevated)
                .border(1.dp, NeonCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Default.Troubleshoot,
                contentDescription = null,
                tint = NeonCyan,
                modifier = Modifier.size(20.dp)
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = "DIAGNOSTIK KONEKSI & SHIZUKU",
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp
              )
              Text(
                text = "Analisis IPC Shizuku & Solusi Koneksi USB Universal",
                color = TextSecondary,
                fontSize = 11.sp
              )
            }
          }

          IconButton(
            onClick = onDismiss,
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(CyberSurfaceElevated)
          ) {
            Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Diagnostic Navigation Tabs
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CyberSurfaceElevated)
            .border(0.5.dp, BorderGlow, RoundedCornerShape(12.dp))
            .padding(4.dp)
        ) {
          DiagnosticTabItem(
            title = "Status Shizuku",
            icon = Icons.Default.Security,
            isSelected = activeTab == 0,
            activeColor = NeonGreen,
            onClick = { activeTab = 0 },
            modifier = Modifier.weight(1f)
          )
          DiagnosticTabItem(
            title = "Solusi Koneksi USB",
            icon = Icons.Default.SyncProblem,
            isSelected = activeTab == 1,
            activeColor = NeonYellow,
            onClick = { activeTab = 1 },
            modifier = Modifier.weight(1f)
          )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Tab Content
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
        ) {
          when (activeTab) {
            0 -> ShizukuDiagnosticTabContent(
              report = shizukuReport,
              isTesting = isTestingShizuku,
              testOutput = shizukuTestOutput,
              testSuccess = shizukuTestSuccess,
              onRefresh = { viewModel.refreshShizukuDiagnostics() },
              onRunTest = { viewModel.testShizukuShellPing() },
              onRequestPermission = { viewModel.requestShizukuPermission() },
              onOpenShizuku = { viewModel.openShizukuApp() }
            )
            1 -> UniversalUsbLoopTabContent(
              attachedDevices = attachedUsbDevices,
              onRefreshUsb = { viewModel.refreshUsbDevices() },
              onOpenDeveloperSettings = { viewModel.openDeveloperSettings() },
              onOpenShizuku = { viewModel.openShizukuApp() }
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom Dismiss Button
        Button(
          onClick = onDismiss,
          colors = ButtonDefaults.buttonColors(containerColor = CyberSurfaceElevated),
          shape = RoundedCornerShape(12.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlow),
          modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
          Text("Tutup Diagnostik", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun DiagnosticTabItem(
  title: String,
  icon: ImageVector,
  isSelected: Boolean,
  activeColor: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .background(if (isSelected) activeColor.copy(alpha = 0.2f) else Color.Transparent)
      .border(
        width = if (isSelected) 1.dp else 0.dp,
        color = if (isSelected) activeColor.copy(alpha = 0.7f) else Color.Transparent,
        shape = RoundedCornerShape(10.dp)
      )
      .clickable { onClick() }
      .padding(vertical = 9.dp),
    contentAlignment = Alignment.Center
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (isSelected) activeColor else TextTertiary,
        modifier = Modifier.size(16.dp)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = title,
        color = if (isSelected) activeColor else TextSecondary,
        fontSize = 11.sp,
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
        fontFamily = FontFamily.Monospace
      )
    }
  }
}

/**
 * Tab 1: Comprehensive Shizuku Service Diagnostics
 */
@Composable
private fun ShizukuDiagnosticTabContent(
  report: ShizukuDiagnosticReport?,
  isTesting: Boolean,
  testOutput: String?,
  testSuccess: Boolean?,
  onRefresh: () -> Unit,
  onRunTest: () -> Unit,
  onRequestPermission: () -> Unit,
  onOpenShizuku: () -> Unit
) {
  val status = report?.status ?: ShizukuStatus.NOT_RUNNING
  val (statusColor, statusTitle, statusBadge) = when (status) {
    ShizukuStatus.ACTIVE -> Triple(NeonGreen, "Layanan Shizuku Berjalan Normal", "AKTIF (SIAP)")
    ShizukuStatus.NEED_PERMISSION -> Triple(NeonYellow, "Izin Shizuku Belum Diberikan", "PERLU IZIN")
    ShizukuStatus.NOT_RUNNING -> Triple(PlasmaAmber, "Layanan Shizuku Belum Aktif", "NONAKTIF")
    ShizukuStatus.NOT_INSTALLED -> Triple(NeonRed, "Aplikasi Shizuku Belum Terpasang", "BELUM ADA")
    ShizukuStatus.ROOT_FALLBACK -> Triple(NeonPurple, "Mode Fallback Root Aktif (su)", "ROOT")
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Top Status Card
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(CyberSurfaceElevated)
        .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        .padding(14.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (status == ShizukuStatus.ACTIVE) Icons.Default.CheckCircle else Icons.Default.Info,
              contentDescription = null,
              tint = statusColor,
              modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = statusTitle,
              color = TextPrimary,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold
            )
          }
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(statusColor.copy(alpha = 0.18f))
              .padding(horizontal = 8.dp, vertical = 3.dp)
          ) {
            Text(
              text = statusBadge,
              color = statusColor,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }
        }

        Text(
          text = when (status) {
            ShizukuStatus.ACTIVE -> "Shizuku IPC Binder terhubung dan merespon panggilan perintah shell privilege. Aplikasi dapat melakukan debloat & install APK secara lokal tanpa komputer."
            ShizukuStatus.NEED_PERMISSION -> "Shizuku server sedang berjalan, namun aplikasi ini belum mendapatkan izin akses IPC. Silakan klik tombol 'Minta Izin' di bawah."
            ShizukuStatus.NOT_RUNNING -> "Aplikasi Shizuku terpasang tetapi layanannya belum dinyalakan. Jalankan Shizuku melalui opsi 'Wireless Debugging' di Opsi Pengembang."
            ShizukuStatus.NOT_INSTALLED -> "Paket 'moe.shizuku.privileged.api' tidak ditemukan di sistem. Pasang aplikasi Shizuku terlebih dahulu."
            ShizukuStatus.ROOT_FALLBACK -> "Biner 'su' ditemukan di sistem. Perintah shell privilege akan dieksekusi langsung via Superuser root."
          },
          color = TextSecondary,
          fontSize = 11.sp,
          lineHeight = 16.sp
        )

        // Action Buttons Row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (status == ShizukuStatus.NEED_PERMISSION) {
            Button(
              onClick = onRequestPermission,
              colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f).height(38.dp)
            ) {
              Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Black)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Minta Izin", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          } else if (status == ShizukuStatus.NOT_RUNNING || status == ShizukuStatus.NOT_INSTALLED) {
            Button(
              onClick = onOpenShizuku,
              colors = ButtonDefaults.buttonColors(containerColor = NeonCyanDark),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f).height(38.dp)
            ) {
              Icon(Icons.Default.Launch, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Buka Shizuku", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          }

          OutlinedButton(
            onClick = onRefresh,
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlow),
            modifier = Modifier.height(38.dp)
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Cek Ulang", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }

    // Detailed Telemetry Metrics Table
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(CyberSurfaceElevated)
        .border(1.dp, BorderGlow, RoundedCornerShape(12.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(
        text = "RINCIAN TELEMETRI BINDER & PRIVILEGE",
        color = NeonCyan,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace
      )

      DiagnosticMetricRow(
        label = "Paket Aplikasi",
        value = if (report?.isInstalled == true) "Terpasang (moe.shizuku.privileged.api)" else "Tidak Terpasang",
        isOk = report?.isInstalled == true
      )
      DiagnosticMetricRow(
        label = "Ping Binder IPC",
        value = if (report?.isBinderAlive == true) "Merespon (Alive)" else "Terputus (Dead)",
        isOk = report?.isBinderAlive == true
      )
      DiagnosticMetricRow(
        label = "Versi Protokol Shizuku",
        value = if ((report?.version ?: -1) > 0) "v${report?.version}" else "N/A",
        isOk = (report?.version ?: -1) > 0
      )
      DiagnosticMetricRow(
        label = "Server UID",
        value = if ((report?.uid ?: -1) >= 0) "uid=${report?.uid} (${if (report?.uid == 2000) "Shell" else if (report?.uid == 0) "Root" else "User"})" else "N/A",
        isOk = (report?.uid ?: -1) >= 0
      )
      DiagnosticMetricRow(
        label = "Status Izin App",
        value = if (report?.permissionGranted == true) "Diberikan (PERMISSION_GRANTED)" else "Belum Diberikan",
        isOk = report?.permissionGranted == true
      )
      DiagnosticMetricRow(
        label = "SELinux Context",
        value = report?.seLinuxContext ?: "Default/Unknown",
        isOk = report?.seLinuxContext != null
      )
      DiagnosticMetricRow(
        label = "Biner Root (su)",
        value = if (report?.isRootAvailable == true) "Tersedia (/system/bin/su)" else "Tidak Ada",
        isOk = report?.isRootAvailable == true
      )
    }

    // Interactive Shell Ping Test Section
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(CyberSurfaceElevated)
        .border(1.dp, BorderGlow, RoundedCornerShape(12.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            text = "UJI LIVE SHELL COMMAND",
            color = NeonPurple,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
          Text(
            text = "Menjalankan perintah 'id' & 'getprop' melalui Shizuku IPC",
            color = TextSecondary,
            fontSize = 10.sp
          )
        }

        Button(
          onClick = onRunTest,
          enabled = !isTesting,
          colors = ButtonDefaults.buttonColors(containerColor = NeonPurpleDark),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.height(34.dp)
        ) {
          if (isTesting) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Menguji...", fontSize = 10.sp, color = Color.White)
          } else {
            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Jalankan Test", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
          }
        }
      }

      if (testOutput != null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(CyberVoid)
            .border(
              width = 1.dp,
              color = if (testSuccess == true) NeonGreen.copy(alpha = 0.6f) else NeonRed.copy(alpha = 0.6f),
              shape = RoundedCornerShape(8.dp)
            )
            .padding(10.dp)
        ) {
          Text(
            text = testOutput,
            color = if (testSuccess == true) NeonGreen else CrimsonAlert,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 14.sp
          )
        }
      }
    }

    // Quick Guide for Shizuku Activation
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(CyberSurfaceElevated.copy(alpha = 0.6f))
        .border(0.5.dp, BorderGlow, RoundedCornerShape(12.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Lightbulb, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Tips: Cara Mengaktifkan Shizuku Tanpa PC", color = NeonYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
      }
      Text(
        text = "1. Sambungkan HP ini ke jaringan Wi-Fi.\n" +
            "2. Buka Opsi Pengembang -> Aktifkan 'Debugging Nirkabel' (Wireless Debugging).\n" +
            "3. Buka aplikasi Shizuku, pilih 'Pairing' dengan memasukkan kode 6 digit dari Wireless Debugging.\n" +
            "4. Klik 'Start' di Shizuku. Setelah aktif, kembali ke aplikasi ini dan klik 'Cek Ulang'.",
        color = TextSecondary,
        fontSize = 10.sp,
        lineHeight = 15.sp
      )
    }
  }
}

/**
 * Tab 2: Universal Troubleshooting Guide for USB Connection Loops & Debugging Instability
 */
@Composable
private fun UniversalUsbLoopTabContent(
  attachedDevices: List<PhysicalUsbDevice>,
  onRefreshUsb: () -> Unit,
  onOpenDeveloperSettings: () -> Unit,
  onOpenShizuku: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Problem Explanation Banner
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(CrimsonAlert.copy(alpha = 0.12f))
        .border(1.dp, CrimsonAlert.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        .padding(14.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.WarningAmber, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Kenapa USB Debugging Kedip-kedip atau Putus-Nyambung?",
            color = CrimsonAlert,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
          )
        }
        Text(
          text = "Koneksi USB yang terputus setiap beberapa detik (looping) umumnya disebabkan oleh perebutan peran Host/Device (DRP) pada kabel Type-C to Type-C, mode USB terkunci di 'Hanya Mengisi Daya', otorisasi RSA yang korup, atau proteksi arus port.",
          color = TextPrimary,
          fontSize = 11.sp,
          lineHeight = 16.sp
        )
      }
    }

    // Connected USB Hardware Scanner
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(CyberSurfaceElevated)
        .border(1.dp, BorderGlow, RoundedCornerShape(12.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Usb, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "HARDWARE USB TERHUBUNG (${attachedDevices.size})",
            color = NeonCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
        }

        TextButton(
          onClick = onRefreshUsb,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
          modifier = Modifier.height(28.dp)
        ) {
          Icon(Icons.Default.Refresh, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(12.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Scan Ulang", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
      }

      if (attachedDevices.isEmpty()) {
        Text(
          text = "Tidak ada perangkat USB terdeteksi di port perangkat ini. Sambungkan kabel OTG dan pastikan toggle OTG di Pengaturan perangkat Anda aktif jika diperlukan.",
          color = TextSecondary,
          fontSize = 10.sp,
          lineHeight = 14.sp
        )
      } else {
        attachedDevices.forEach { dev ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(CyberVoid)
              .border(
                width = 1.dp,
                color = BorderGlow,
                shape = RoundedCornerShape(8.dp)
              )
              .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text(
                text = dev.productName ?: dev.deviceName,
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "VID: 0x${dev.vendorId.toString(16).padStart(4, '0')} | PID: 0x${dev.productId.toString(16).padStart(4, '0')}",
                color = TextTertiary,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }
      }
    }

    // Step-by-Step Interactive Remediation Checklist
    Text(
      text = "PANDUAN LANGKAH UNIVERSAL MENGATASI KONEKSI LOOP:",
      color = TextPrimary,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      fontFamily = FontFamily.Monospace
    )

    // Step 1: Default USB Configuration
    TroubleshootingStepCard(
      stepNumber = "1",
      title = "Ubah Konfigurasi USB Default (Hindari Hanya Isi Daya)",
      description = "Jika koneksi USB berada pada mode 'Hanya Mengisi Daya' (Charging Only), sistem perangkat target sering memutus sambungan endpoint data ADB secara berkala.\n\nSolusi: Buka Opsi Pengembang pada perangkat target -> Ubah 'Konfigurasi USB Default' ke 'Transfer File (MTP)' atau 'Transfer Foto (PTP)'.",
      actionLabel = "Buka Opsi Pengembang",
      actionIcon = Icons.Default.Settings,
      onAction = onOpenDeveloperSettings
    )

    // Step 2: Revoke USB Debugging Authorizations
    TroubleshootingStepCard(
      stepNumber = "2",
      title = "Cabut Otorisasi Debugging USB (Reset Kunci RSA)",
      description = "Jika pop-up 'Izinkan Debugging USB?' muncul sekilas lalu hilang terus-menerus, otorisasi kunci RSA di perangkat target mungkin bermasalah.\n\nSolusi: Di perangkat target, buka Opsi Pengembang -> Tekan 'Cabut otorisasi debugging USB' -> Matikan sakelar USB Debugging selama 5 detik, lalu nyalakan kembali. Hubungkan ulang kabel dan centang 'Selalu izinkan dari perangkat ini'.",
      actionLabel = "Buka Opsi Pengembang",
      actionIcon = Icons.Default.Restore,
      onAction = onOpenDeveloperSettings
    )

    // Step 3: Hardware OTG Adapter vs Type-C to Type-C
    TroubleshootingStepCard(
      stepNumber = "3",
      title = "Gunakan Adapter OTG USB-A Fisik (Kunci Peran Host)",
      description = "Kabel Type-C to Type-C melakukan negosiasi daya dua arah bolak-balik (DRP) yang dapat menyebabkan kedua perangkat berebut menjadi Host.\n\nSolusi: Pasang adapter OTG USB-A fisik di perangkat Host, lalu sambungkan kabel USB-A to USB-C ke perangkat target. Pin ground adapter fisik memastikan perangkat Host terkunci 100% tanpa perebutan peran daya.",
      actionLabel = null,
      actionIcon = null,
      onAction = null
    )

    // Step 4: Security Permissions in Developer Options
    TroubleshootingStepCard(
      stepNumber = "4",
      title = "Aktifkan Opsi Keamanan Debugging di Opsi Pengembang",
      description = "Pada perangkat target, pastikan opsi-opsi berikut diaktifkan di Opsi Pengembang jika tersedia:\n" +
          "• Debugging USB (Aktifkan)\n" +
          "• Pasang melalui USB / Install via USB (Aktifkan)\n" +
          "• Debugging USB (Setelan Keamanan) jika tersedia (Aktifkan).",
      actionLabel = "Buka Opsi Pengembang",
      actionIcon = Icons.Default.Security,
      onAction = onOpenDeveloperSettings
    )

    // Step 5: Power & Battery Overcurrent Protection
    TroubleshootingStepCard(
      stepNumber = "5",
      title = "Perhatikan Proteksi Arus Port (Kapasitas Baterai)",
      description = "Jika perangkat target memiliki baterai jauh lebih besar (seperti tablet) dibandingkan perangkat sumber, perangkat target dapat menarik arus pengisian besar yang memicu proteksi arus berlebih pada port perangkat sumber sehingga sambungan terputus otomatis.\n\nSolusi: Pastikan kedua perangkat memiliki daya baterai di atas 50% atau gunakan USB Hub bertenaga eksternal.",
      actionLabel = null,
      actionIcon = null,
      onAction = null
    )

    // Step 6: Cable-Free Alternative (Shizuku / Wireless ADB)
    TroubleshootingStepCard(
      stepNumber = "6",
      title = "Solusi Mandiri Tanpa Kabel via Shizuku",
      description = "Jika port fisik tetap longgar atau kabel OTG tidak stabil, aktifkan Shizuku melalui 'Debugging Nirkabel'. Anda dapat mengelola dan membersihkan aplikasi langsung di perangkat secara mandiri tanpa menggunakan kabel!",
      actionLabel = "Buka Shizuku",
      actionIcon = Icons.Default.Launch,
      onAction = onOpenShizuku
    )
  }
}

@Composable
private fun DiagnosticMetricRow(
  label: String,
  value: String,
  isOk: Boolean
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = label,
      color = TextSecondary,
      fontSize = 11.sp
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier
          .size(6.dp)
          .clip(CircleShape)
          .background(if (isOk) NeonGreen else CrimsonAlert)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = value,
        color = if (isOk) TextPrimary else TextTertiary,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace
      )
    }
  }
}

@Composable
private fun TroubleshootingStepCard(
  stepNumber: String,
  title: String,
  description: String,
  actionLabel: String?,
  actionIcon: ImageVector?,
  onAction: (() -> Unit)?
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, BorderGlow, RoundedCornerShape(12.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier
          .size(24.dp)
          .clip(CircleShape)
          .background(NeonCyan.copy(alpha = 0.2f))
          .border(1.dp, NeonCyan, CircleShape),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = stepNumber,
          color = NeonCyan,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = title,
        color = TextPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
      )
    }

    Text(
      text = description,
      color = TextSecondary,
      fontSize = 11.sp,
      lineHeight = 16.sp
    )

    if (actionLabel != null && onAction != null) {
      Button(
        onClick = onAction,
        colors = ButtonDefaults.buttonColors(containerColor = CyberSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(34.dp)
      ) {
        if (actionIcon != null) {
          Icon(actionIcon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
          text = actionLabel,
          color = NeonCyan,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
      }
    }
  }
}
