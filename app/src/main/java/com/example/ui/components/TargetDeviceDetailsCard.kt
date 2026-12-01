package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TargetDeviceSpecs
import com.example.ui.theme.*

/**
 * Collapsible comprehensive Target Device Details card.
 * Starts collapsed by default (auto-hide before use) to keep screen height clean,
 * and reveals full hardware, processor, OS, memory, display, battery, and bootloader specs on demand.
 */
@Composable
fun TargetDeviceDetailsCard(
  specs: TargetDeviceSpecs,
  onRefresh: () -> Unit,
  initialExpanded: Boolean = false,
  autoCollapseKey: Any = Unit,
  maxExpandedHeight: Dp = Dp.Unspecified,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  var isExpanded by remember(initialExpanded, autoCollapseKey) { mutableStateOf(initialExpanded) }
  val chevronRotation by animateFloatAsState(
    targetValue = if (isExpanded) 180f else 0f,
    label = "target_device_details_chevron"
  )

  val isFastboot = specs.connectionMode.contains("Fastboot", ignoreCase = true)
  val accentColor = when {
    !specs.isConnectedTarget -> PlasmaAmber
    isFastboot -> NeonPurple
    else -> NeonCyan
  }
  val badgeLabel = when {
    !specs.isConnectedTarget -> tr("LOKAL", "LOCAL")
    isFastboot -> "FASTBOOT"
    specs.connectionMode.contains("Wireless", ignoreCase = true) -> "ADB WI-FI"
    else -> "ADB USB"
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.8f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("target_device_details_card")
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Compact Accordion Header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .testTag("target_device_details_header")
          .clickable {
            val next = !isExpanded
            isExpanded = next
            if (next) {
              onRefresh()
            }
          }
          .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(accentColor.copy(alpha = 0.16f))
              .border(0.5.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.PermDeviceInformation,
              contentDescription = "Detail Perangkat Target",
              tint = accentColor,
              modifier = Modifier.size(22.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                text = tr("Detail Perangkat Target", "Target Device Details"),
                color = TextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Surface(
                color = accentColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.45f))
              ) {
                Text(
                  text = badgeLabel,
                  color = accentColor,
                  fontSize = 8.5.sp,
                  fontWeight = FontWeight.Black,
                  fontFamily = FontFamily.Monospace,
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                )
              }
            }
            Spacer(modifier = Modifier.height(2.dp))
            val subtitle = if (specs.model != "-" && specs.model.isNotBlank()) {
              buildString {
                append(specs.deviceName.ifBlank { specs.model })
                if (specs.androidVersion != "-" && specs.androidVersion.isNotBlank()) {
                  append(" • ")
                  append(specs.androidVersion)
                }
                if (specs.socModel != "-" && specs.socModel.isNotBlank()) {
                  append(" • ")
                  append(specs.socModel)
                }
              }
            } else {
              tr(
                "Ketuk untuk melihat spesifikasi lengkap HP target (Model, Prosesor, OS, RAM, dll.)",
                "Tap to inspect full target device specs (Model, Processor, OS, RAM, etc.)"
              )
            }
            Text(
              text = subtitle,
              color = TextSecondary,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (specs.isLoading) {
            CircularProgressIndicator(
              color = accentColor,
              strokeWidth = 2.dp,
              modifier = Modifier
                .padding(end = 4.dp)
                .size(16.dp)
            )
          }
          IconButton(
            onClick = {
              val next = !isExpanded
              isExpanded = next
              if (next) onRefresh()
            },
            modifier = Modifier.size(36.dp)
          ) {
            Icon(
              imageVector = Icons.Default.KeyboardArrowDown,
              contentDescription = if (isExpanded) "Tutup detail" else "Buka detail",
              tint = TextPrimary,
              modifier = Modifier.rotate(chevronRotation)
            )
          }
        }
      }

      // Expandable Detailed Specifications
      AnimatedVisibility(visible = isExpanded) {
        val bodyModifier = if (maxExpandedHeight != Dp.Unspecified) {
          Modifier
            .fillMaxWidth()
            .heightIn(max = maxExpandedHeight)
            .verticalScroll(rememberScrollState())
        } else {
          Modifier.fillMaxWidth()
        }
        Column(
          modifier = bodyModifier,
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Toolbar: Source, Last Updated, Refresh & Copy
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(CyberSurfaceElevated.copy(alpha = 0.7f))
              .border(0.5.dp, BorderGlow, RoundedCornerShape(8.dp))
              .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = specs.sourceLabel,
                color = accentColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Text(
                text = "Diperbarui: ${specs.lastUpdated}",
                color = TextTertiary,
                fontSize = 9.5.sp
              )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(
                onClick = {
                  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  clipboard.setPrimaryClip(ClipData.newPlainText("Device Specs", buildSpecsSummaryText(specs)))
                  Toast.makeText(context, "Spesifikasi perangkat disalin", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(7.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                border = BorderStroke(0.6.dp, BorderGlow),
                modifier = Modifier.height(32.dp)
              ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Salin", tint = TextSecondary, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Salin", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
              }

              Button(
                onClick = onRefresh,
                enabled = !specs.isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyanDark),
                shape = RoundedCornerShape(7.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                  .height(32.dp)
                  .testTag("refresh_target_specs_button")
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Segarkan", tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Scan", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
              }
            }
          }

          // Quick Highlight Chips (Model, Android, SoC, Battery)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            SpecHighlightTile(
              label = "ANDROID",
              value = specs.androidVersion,
              accent = NeonGreen,
              modifier = Modifier.weight(1f)
            )
            SpecHighlightTile(
              label = "PROSESOR",
              value = specs.socModel,
              accent = NeonCyan,
              modifier = Modifier.weight(1f)
            )
            SpecHighlightTile(
              label = "RAM",
              value = specs.ramTotal,
              accent = NeonPurple,
              modifier = Modifier.weight(1f)
            )
          }

          // Category 1: Identitas Perangkat
          SpecCategorySection(
            title = "IDENTITAS PERANGKAT",
            icon = Icons.Default.Smartphone,
            accent = NeonCyan,
            rows = listOf(
              "Nama Device" to specs.deviceName,
              "Merek / Pabrikan" to "${specs.brand} / ${specs.manufacturer}",
              "Model Device" to specs.model,
              "Codename" to specs.codename,
              "Serial Number" to specs.serialNumber,
              "Mode Koneksi" to specs.connectionMode
            )
          )

          // Category 2: Prosesor (SoC), CPU & GPU
          SpecCategorySection(
            title = "PROSESOR (CPU / SoC) & GPU",
            icon = Icons.Default.Memory,
            accent = NeonPurple,
            rows = listOf(
              "Jenis Prosesor (SoC)" to specs.socModel,
              "Platform / Hardware" to specs.cpuHardware,
              "Arsitektur ABI" to specs.cpuArchitecture,
              "Jumlah Core CPU" to specs.cpuCores,
              "Frekuensi Maks CPU" to specs.cpuMaxFreq,
              "GPU / Renderer" to specs.gpuRenderer
            )
          )

          // Category 3: Sistem Operasi, Build & Kernel
          SpecCategorySection(
            title = "SISTEM OPERASI & KERNEL",
            icon = Icons.Default.Android,
            accent = NeonGreen,
            rows = listOf(
              "Versi Android" to specs.androidVersion,
              "API / SDK Level" to specs.sdkVersion,
              "Antarmuka / OS" to specs.customUiVersion,
              "Patch Keamanan" to specs.securityPatch,
              "Nomor Build" to specs.buildNumber,
              "Versi Kernel" to specs.kernelVersion,
              "Baseband / Modem" to specs.basebandVersion,
              "Uptime Sistem" to specs.uptime,
              "Build Fingerprint" to specs.fingerprint
            )
          )

          // Category 4: Memori (RAM) & Penyimpanan
          SpecCategorySection(
            title = "MEMORI & PENYIMPANAN",
            icon = Icons.Default.Storage,
            accent = PlasmaAmber,
            rows = listOf(
              "Total RAM" to specs.ramTotal,
              "RAM Tersedia" to specs.ramAvailable,
              "Total Penyimpanan" to specs.storageTotal,
              "Penyimpanan Bebas" to specs.storageFree
            )
          )

          // Category 5: Layar & Baterai
          SpecCategorySection(
            title = "LAYAR & BATERAI",
            icon = Icons.Default.BatteryChargingFull,
            accent = NeonCyan,
            rows = listOf(
              "Resolusi Layar" to specs.screenResolution,
              "Kepadatan (DPI)" to specs.screenDensity,
              "Refresh Rate" to specs.refreshRate,
              "Level Baterai" to specs.batteryLevel,
              "Status Pengisian" to specs.batteryStatus,
              "Kesehatan Baterai" to specs.batteryHealth,
              "Suhu & Tegangan" to "${specs.batteryTemp} • ${specs.batteryVoltage}"
            )
          )

          // Category 6: Bootloader, Partisi & Keamanan
          SpecCategorySection(
            title = "BOOTLOADER, PARTISI & KEAMANAN",
            icon = Icons.Default.VerifiedUser,
            accent = NeonRed,
            rows = listOf(
              "Status Bootloader" to specs.bootloaderStatus,
              "Verified Boot" to specs.verifiedBootState,
              "Slot Partisi Aktif" to specs.activeSlot,
              "Partisi Seamless A/B" to specs.isAbPartition,
              "Dynamic Partitions" to specs.isDynamicPartitions,
              "Project Treble" to specs.trebleEnabled,
              "SELinux Mode" to specs.selinuxMode,
              "Enkripsi Storage" to specs.encryptionState,
              "Konfigurasi USB" to specs.usbConfig,
              "Alamat IP Wi-Fi" to specs.ipAddress
            )
          )
        }
      }
    }
  }
}

@Composable
private fun SpecHighlightTile(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(CyberSurfaceElevated.copy(alpha = 0.75f))
      .border(0.6.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
      .padding(horizontal = 8.dp, vertical = 7.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    Text(
      text = label,
      color = accent,
      fontSize = 8.5.sp,
      fontWeight = FontWeight.Black,
      fontFamily = FontFamily.Monospace
    )
    Text(
      text = value.ifBlank { "-" },
      color = TextPrimary,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun SpecCategorySection(
  title: String,
  icon: ImageVector,
  accent: Color,
  rows: List<Pair<String, String>>
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(CyberSurfaceElevated)
      .border(0.6.dp, BorderGlow.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
      .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(5.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = accent,
        modifier = Modifier.size(14.dp)
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = title,
        color = accent,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 0.6.sp
      )
    }

    HorizontalDivider(color = BorderGlow.copy(alpha = 0.4f))

    rows.forEach { (label, rawVal) ->
      val value = rawVal.ifBlank { "-" }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 1.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
      ) {
        Text(
          text = label,
          color = TextSecondary,
          fontSize = 10.5.sp,
          modifier = Modifier.weight(0.42f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = value,
          color = TextPrimary,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.SemiBold,
          fontFamily = FontFamily.Monospace,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(0.58f)
        )
      }
    }
  }
}

private fun buildSpecsSummaryText(specs: TargetDeviceSpecs): String = buildString {
  appendLine("=== DETAIL PERANGKAT (${specs.sourceLabel}) ===")
  appendLine("Nama Device: ${specs.deviceName}")
  appendLine("Merek/Pabrikan: ${specs.brand} / ${specs.manufacturer}")
  appendLine("Model: ${specs.model} (${specs.codename})")
  appendLine("Serial: ${specs.serialNumber}")
  appendLine("Prosesor (SoC): ${specs.socModel}")
  appendLine("Hardware/Platform: ${specs.cpuHardware}")
  appendLine("CPU ABI / Core / Max Freq: ${specs.cpuArchitecture} | ${specs.cpuCores} | ${specs.cpuMaxFreq}")
  appendLine("GPU: ${specs.gpuRenderer}")
  appendLine("Android: ${specs.androidVersion} (SDK ${specs.sdkVersion})")
  appendLine("OS/UI: ${specs.customUiVersion}")
  appendLine("Security Patch: ${specs.securityPatch}")
  appendLine("Build: ${specs.buildNumber}")
  appendLine("Kernel: ${specs.kernelVersion}")
  appendLine("Baseband: ${specs.basebandVersion}")
  appendLine("RAM: ${specs.ramTotal} (Tersedia: ${specs.ramAvailable})")
  appendLine("Storage: ${specs.storageTotal} (Bebas: ${specs.storageFree})")
  appendLine("Layar: ${specs.screenResolution} @ ${specs.screenDensity} (${specs.refreshRate})")
  appendLine("Baterai: ${specs.batteryLevel} | ${specs.batteryStatus} | ${specs.batteryHealth} | ${specs.batteryTemp} | ${specs.batteryVoltage}")
  appendLine("Bootloader: ${specs.bootloaderStatus} | Verified Boot: ${specs.verifiedBootState}")
  appendLine("Slot: ${specs.activeSlot} | A/B: ${specs.isAbPartition} | Dynamic: ${specs.isDynamicPartitions} | Treble: ${specs.trebleEnabled}")
  appendLine("SELinux: ${specs.selinuxMode} | Enkripsi: ${specs.encryptionState}")
  appendLine("USB: ${specs.usbConfig} | IP: ${specs.ipAddress}")
}
