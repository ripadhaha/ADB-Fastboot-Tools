package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import com.example.model.ConnectionMode
import com.example.model.TargetDevice
import com.example.service.ShizukuStatus
import com.example.ui.theme.*

data class BootOption(
  val id: String,
  val title: String,
  val subtitle: String,
  val command: String,
  val icon: ImageVector,
  val color: Color,
  val badge: String,
  val warning: String
)

@Composable
fun BootManagerView(
  device: TargetDevice,
  onRebootTarget: (target: String) -> Unit,
  onOpenConnectDialog: () -> Unit,
  modifier: Modifier = Modifier
) {
  var pendingBootOption by remember { mutableStateOf<BootOption?>(null) }

  val isAdbConnected = device.mode == ConnectionMode.ADB_USB || device.mode == ConnectionMode.ADB_WIFI

  val bootOptions = listOf(
    BootOption(
      id = "system",
      title = "Reboot System",
      subtitle = tr(
        "Mulai ulang HP target secara normal kembali ke sistem operasi Android.",
        "Restart the target phone normally back into Android."
      ),
      command = "adb reboot",
      icon = Icons.Default.RestartAlt,
      color = NeonCyan,
      badge = "NORMAL",
      warning = tr(
        "HP target akan memulai ulang ke Android. Pastikan pekerjaan di HP target sudah tersimpan.",
        "The target phone will restart into Android. Make sure work on the target device is saved."
      )
    ),
    BootOption(
      id = "fastbootd",
      title = "Reboot FastbootD",
      subtitle = tr(
        "Masuk ke Userspace Fastboot (Android 10+) pada HP target untuk flashing partisi dinamis (super, system, vendor, product).",
        "Enter Userspace Fastboot (Android 10+) on the target phone for dynamic partitions (super, system, vendor, product)."
      ),
      command = "adb reboot fastboot",
      icon = Icons.Default.Bolt,
      color = LaserGreen,
      badge = "USERSPACE",
      warning = tr(
        "HP target akan restart langsung ke menu FastbootD (tampilan Fastboot dengan menu grafis).",
        "The target phone will restart directly into FastbootD."
      )
    ),
    BootOption(
      id = "bootloader",
      title = "Reboot Bootloader",
      subtitle = tr(
        "Masuk ke mode Fastboot hardware pada HP target untuk flashing partisi inti (boot, recovery, init_boot, vbmeta).",
        "Enter hardware Fastboot mode on the target phone for core partition flashing (boot, recovery, init_boot, vbmeta)."
      ),
      command = "adb reboot bootloader",
      icon = Icons.Default.DeveloperMode,
      color = NeonOrange,
      badge = "FASTBOOT",
      warning = tr(
        "HP target akan restart ke layar Bootloader / Fastboot mode.",
        "The target phone will restart into Bootloader / Fastboot mode."
      )
    ),
    BootOption(
      id = "recovery",
      title = "Reboot Recovery",
      subtitle = tr(
        "Masuk ke partisi pemulihan HP target (TWRP, OrangeFox, PBRP, atau Stock Recovery) untuk flash zip / wipe data.",
        "Enter target Recovery (TWRP, OrangeFox, PBRP, or Stock Recovery) to flash zips or wipe data."
      ),
      command = "adb reboot recovery",
      icon = Icons.Default.Build,
      color = NeonPurple,
      badge = "RECOVERY",
      warning = tr(
        "HP target akan restart langsung ke mode Recovery.",
        "The target phone will restart directly into Recovery mode."
      )
    ),
    BootOption(
      id = "edl",
      title = "Reboot EDL (9008)",
      subtitle = tr(
        "Masuk ke Qualcomm Emergency Download Mode (HS-USB QDLoader 9008) pada HP target untuk unbrick/flashing tingkat rendah.",
        "Enter Qualcomm Emergency Download Mode (HS-USB QDLoader 9008) on the target phone for low-level flashing/unbricking."
      ),
      command = "adb reboot edl",
      icon = Icons.Default.Memory,
      color = NeonRed,
      badge = "EDL 9008",
      warning = tr(
        "Layar HP target akan tampak hitam/mati total saat masuk mode EDL 9008. Untuk keluar, tahan tombol Power 10-15 detik.",
        "The target screen will appear completely black in EDL 9008 mode. Hold Power for 10-15 seconds to exit."
      )
    )
  )

  // Confirmation Dialog
  pendingBootOption?.let { option ->
    AlertDialog(
      onDismissRequest = { pendingBootOption = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      icon = {
        Icon(
          imageVector = option.icon,
          contentDescription = null,
          tint = option.color,
          modifier = Modifier.size(32.dp)
        )
      },
      title = {
        Text(
          text = tr("Konfirmasi ${option.title}", "Confirm ${option.title}"),
          color = TextPrimary,
          fontWeight = FontWeight.Bold,
          fontSize = 17.sp
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = option.warning,
            color = TextSecondary,
            fontSize = 13.sp
          )
          Surface(
            color = CyberSurfaceElevated,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(10.dp)) {
              Text(
                text = tr("Target Perangkat (ADB):", "Target Device (ADB):"),
                color = TextTertiary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
              )
              Text(
                text = "${device.name} (${device.mode.label})",
                color = LaserGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = "${tr("Perintah", "Command")}: ${option.command}",
                color = TextPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onRebootTarget(option.id)
            pendingBootOption = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = option.color),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.testTag("confirm_boot_target_${option.id}")
        ) {
          Text(tr("Lanjutkan Reboot", "Continue Reboot"), color = Color.Black, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingBootOption = null }) {
          Text(tr("Batal", "Cancel"), color = TextSecondary)
        }
      }
    )
  }

  BoxWithConstraints(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter
  ) {
    val isWide = maxWidth >= 600.dp

    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 1120.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      FuturisticSectionHeader(
        title = tr("BOOT MANAGER (HP TARGET ADB)", "BOOT MANAGER (TARGET ADB)"),
        subtitle = tr(
          "Kontrol mode boot HP target secara instan lewat ADB USB OTG atau Wireless ADB",
          "Instantly control the connected target phone's boot mode over ADB USB OTG or Wireless ADB"
        )
      )

      // Target ADB Connection Status Banner
      Surface(
        color = CyberSurface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(
          1.dp,
          if (isAdbConnected) LaserGreen.copy(alpha = 0.6f) else NeonYellow.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            Box(
              modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isAdbConnected) LaserGreen.copy(alpha = 0.16f) else NeonYellow.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = if (isAdbConnected) Icons.Default.Usb else Icons.Default.UsbOff,
                contentDescription = null,
                tint = if (isAdbConnected) LaserGreen else NeonYellow,
                modifier = Modifier.size(19.dp)
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = if (isAdbConnected) {
                  tr("HP Target Terhubung: ${device.name}", "Target Connected: ${device.name}")
                } else {
                  tr("HP Target (ADB) Belum Terhubung", "Target Phone (ADB) Not Connected")
                },
                color = if (isAdbConnected) LaserGreen else NeonYellow,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = if (isAdbConnected) {
                  "${device.mode.label} • ${device.ipAddress.ifBlank { device.serial }}"
                } else {
                  tr(
                    "Hubungkan HP target via USB OTG atau Wireless ADB untuk mengirim perintah reboot.",
                    "Connect a target phone via USB OTG or Wireless ADB to send reboot commands."
                  )
                },
                color = TextSecondary,
                fontSize = 10.5.sp,
                lineHeight = 14.sp
              )
            }
          }

          if (!isAdbConnected) {
            Spacer(modifier = Modifier.width(8.dp))
            Button(
              onClick = onOpenConnectDialog,
              colors = ButtonDefaults.buttonColors(containerColor = NeonYellow),
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.testTag("boot_manager_connect_btn")
            ) {
              Text(tr("Hubungkan", "Connect"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
          }
        }
      }

      // Boot Options: 2-Column Grid in Wide/Tablet Landscape, Single Column in Portrait
      if (isWide) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          bootOptions.chunked(2).forEach { rowItems ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              rowItems.forEach { option ->
                BootOptionCard(
                  option = option,
                  onClick = {
                    if (isAdbConnected) pendingBootOption = option else onOpenConnectDialog()
                  },
                  modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("boot_option_${option.id}")
                )
              }
              if (rowItems.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
              }
            }
          }
        }
      } else {
        bootOptions.forEach { option ->
          BootOptionCard(
            option = option,
            onClick = {
              if (isAdbConnected) pendingBootOption = option else onOpenConnectDialog()
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("boot_option_${option.id}")
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

@Composable
private fun BootOptionCard(
  option: BootOption,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlow),
    modifier = modifier
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(option.color.copy(alpha = 0.12f))
          .border(1.dp, option.color.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = option.icon,
          contentDescription = null,
          tint = option.color,
          modifier = Modifier.size(24.dp)
        )
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = option.title,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = option.badge,
            color = option.color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(option.color.copy(alpha = 0.15f))
              .padding(horizontal = 4.dp, vertical = 1.dp)
          )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
          text = option.subtitle,
          color = TextSecondary,
          fontSize = 11.sp,
          lineHeight = 15.sp
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Icon(
        imageVector = Icons.Default.ChevronRight,
        contentDescription = "Pilih",
        tint = TextTertiary,
        modifier = Modifier.size(20.dp)
      )
    }
  }
}

/**
 * Clean inline "Layanan Shizuku" card shared by Boot Manager and Aplikasi & Debloater
 * when Local mode is selected and Shizuku needs permission or activation.
 */
@Composable
fun ShizukuServiceBanner(
  shizukuStatus: ShizukuStatus,
  permissionHint: String,
  inactiveHint: String,
  onRequestPermission: () -> Unit,
  onOpenShizuku: () -> Unit,
  onRefresh: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  Surface(
    color = CyberSurface,
    shape = RoundedCornerShape(12.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonYellow.copy(alpha = 0.55f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Default.Warning,
        contentDescription = null,
        tint = NeonYellow,
        modifier = Modifier.size(22.dp)
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) {
            tr("Izin Shizuku Belum Diberikan", "Shizuku Permission Required")
          } else {
            tr("Layanan Shizuku Tidak Aktif", "Shizuku Service Inactive")
          },
          color = NeonYellow,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) permissionHint else inactiveHint,
          color = TextSecondary,
          fontSize = 11.sp,
          lineHeight = 15.sp
        )
      }
      Spacer(modifier = Modifier.width(6.dp))
      IconButton(
        onClick = onRefresh,
        modifier = Modifier.size(34.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Refresh,
          contentDescription = tr("Cek Ulang Shizuku", "Refresh Shizuku"),
          tint = NeonYellow,
          modifier = Modifier.size(18.dp)
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      Button(
        onClick = {
          if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) onRequestPermission() else onOpenShizuku()
        },
        colors = ButtonDefaults.buttonColors(containerColor = NeonYellow),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
      ) {
        Text(
          text = if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) tr("Izin", "Grant") else tr("Buka", "Open"),
          color = Color.Black,
          fontWeight = FontWeight.Bold,
          fontSize = 11.sp
        )
      }
    }
  }
}
