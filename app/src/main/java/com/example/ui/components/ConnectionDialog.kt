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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import com.example.model.ConnectionMode
import com.example.service.DiscoveredWirelessAdbService
import com.example.service.WirelessAdbServiceType
import com.example.service.WirelessAdbStatus
import com.example.ui.theme.*

@Composable
fun ConnectionDialog(
  currentMode: ConnectionMode,
  wirelessHost: String,
  wirelessPairingHost: String = "",
  wirelessPairingCode: String = "",
  wirelessStatus: WirelessAdbStatus = WirelessAdbStatus.Idle,
  discoveredWirelessServices: List<DiscoveredWirelessAdbService> = emptyList(),
  isScanningWirelessMdns: Boolean = false,
  localLanIp: String? = null,
  attachedUsbDevices: List<com.example.model.PhysicalUsbDevice> = emptyList(),
  shizukuStatus: com.example.service.ShizukuStatus = com.example.service.ShizukuStatus.NOT_RUNNING,
  onRefreshUsbDevices: () -> Unit = {},
  onConnectUsbDevice: (String) -> Unit = {},
  onWirelessHostChange: (String) -> Unit,
  onWirelessPairingHostChange: (String) -> Unit = {},
  onWirelessPairingCodeChange: (String) -> Unit = {},
  onPairWireless: () -> Unit = {},
  onConnectWireless: () -> Unit,
  onRefreshWirelessMdns: () -> Unit = {},
  onEnableTcpIp5555: () -> Unit = {},
  onSwitchMode: (ConnectionMode) -> Unit,
  onSelectSimProfile: (name: String, codename: String, unlocked: Boolean, slot: String) -> Unit,
  onRequestShizukuPermission: () -> Unit = {},
  onOpenShizuku: () -> Unit = {},
  onRefreshShizuku: () -> Unit = {},
  onOpenDiagnostics: () -> Unit = {},
  onDismiss: () -> Unit
) {
  var activeSubTab by remember { mutableStateOf(0) } // 0: USB OTG, 1: Wireless, 2: ADB Shizuku, 3: Sim Profiles
  var wirelessStep by remember { mutableStateOf(0) } // 0: Hubungkan (Connect), 1: Pairing 6 Digit (Android 11+)
  var showWirelessTips by remember { mutableStateOf(false) }

  // Automatically switch to Connect step right after pairing succeeds!
  LaunchedEffect(wirelessStatus) {
    if (wirelessStatus is WirelessAdbStatus.PairedSuccess) {
      wirelessStep = 0
    }
  }

  Dialog(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .clip(RoundedCornerShape(20.dp))
        .background(CyberSurface)
        .border(1.dp, BorderGlow, RoundedCornerShape(20.dp))
        .verticalScroll(rememberScrollState())
        .padding(18.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "DEVICE CONNECTION",
          color = NeonCyan,
          fontSize = 15.sp,
          fontWeight = FontWeight.Black,
          fontFamily = FontFamily.Monospace,
          letterSpacing = 1.sp
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Tab bar for connection types
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(CyberSurfaceElevated)
          .padding(3.dp)
      ) {
        listOf("USB OTG", "WIRELESS", "ADB SHIZUKU", "SIMULATOR").forEachIndexed { index, title ->
          val isSelected = activeSubTab == index
          Box(
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSelected) NeonCyan.copy(alpha = 0.2f) else Color.Transparent)
              .clickable { activeSubTab = index }
              .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = title,
              color = if (isSelected) NeonCyan else TextSecondary,
              fontSize = 9.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              fontFamily = FontFamily.Monospace
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      when (activeSubTab) {
        0 -> { // USB OTG
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "USB Host OTG Link",
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
              )
              TextButton(
                onClick = onRefreshUsbDevices,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Scan", tint = NeonCyan, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("SCAN USB", color = NeonCyan, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              }
            }

            Text(
              text = "Hubungkan HP target via kabel OTG (ujung OTG wajib di HP ini). Aktifkan USB Debugging atau masuk mode Fastboot di HP target.",
              color = TextSecondary,
              fontSize = 12.sp,
              lineHeight = 16.sp,
              modifier = Modifier.padding(vertical = 6.dp)
            )

            // Hardware detection status / list
            if (attachedUsbDevices.isEmpty()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(1.dp, CrimsonAlert.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Default.UsbOff, contentDescription = null, tint = PlasmaAmber, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                  Text(
                    text = "Belum Ada Perangkat OTG Terdeteksi",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                  )
                  Text(
                    text = "Pastikan toggle OTG aktif di Pengaturan HP Anda & kabel OTG terpasang rapat.",
                    color = TextSecondary,
                    fontSize = 10.sp
                  )
                }
              }
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "PERANGKAT USB TERDETEKSI (${attachedUsbDevices.size}):",
                  color = LaserGreen,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
                attachedUsbDevices.forEach { dev ->
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(10.dp))
                      .background(CyberSurfaceElevated)
                      .border(1.dp, if (dev.hasPermission) LaserGreen.copy(alpha = 0.5f) else BorderGlow, RoundedCornerShape(10.dp))
                      .clickable { onConnectUsbDevice(dev.deviceName) }
                      .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.weight(1f)
                    ) {
                      Icon(Icons.Default.Usb, contentDescription = null, tint = if (dev.hasPermission) LaserGreen else NeonCyan)
                      Spacer(modifier = Modifier.width(8.dp))
                      Column {
                        Text(
                          text = dev.productName ?: dev.deviceName,
                          color = TextPrimary,
                          fontSize = 12.sp,
                          fontWeight = FontWeight.Bold
                        )
                        Text(
                          text = "VID:0x${dev.vendorId.toString(16).padStart(4, '0')} PID:0x${dev.productId.toString(16).padStart(4, '0')} ${if (dev.isAdbCompatible) "• ADB" else ""} ${if (dev.isFastbootCompatible) "• Fastboot" else ""}",
                          color = TextTertiary,
                          fontSize = 9.sp,
                          fontFamily = FontFamily.Monospace
                        )
                      }
                    }

                    Button(
                      onClick = { onConnectUsbDevice(dev.deviceName) },
                      colors = ButtonDefaults.buttonColors(
                        containerColor = if (dev.hasPermission) LaserGreen.copy(alpha = 0.2f) else NeonCyan.copy(alpha = 0.2f),
                        contentColor = if (dev.hasPermission) LaserGreen else NeonCyan
                      ),
                      shape = RoundedCornerShape(8.dp),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                      modifier = Modifier.height(28.dp)
                    ) {
                      Text(
                        text = if (dev.hasPermission) "TERHUBUNG" else "IZINKAN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                      )
                    }
                  }
                }
              }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
              text = "PAKSA MODE KONEKSI MANUAL:",
              color = TextTertiary,
              fontSize = 9.sp,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { onSwitchMode(ConnectionMode.FASTBOOT_USB) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = if (currentMode == ConnectionMode.FASTBOOT_USB) NeonPurple else CyberSurfaceElevated,
                  contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NeonPurple.copy(alpha = 0.6f)),
                modifier = Modifier.weight(1f)
              ) {
                Text("FASTBOOT", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              }
              Button(
                onClick = { onSwitchMode(ConnectionMode.ADB_USB) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = if (currentMode == ConnectionMode.ADB_USB) NeonCyanDark else CyberSurfaceElevated,
                  contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f)),
                modifier = Modifier.weight(1f)
              ) {
                Text("ADB OTG", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              }
            }

            if (currentMode == ConnectionMode.ADB_USB) {
              OutlinedButton(
                onClick = onEnableTcpIp5555,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NeonGreen.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonGreen),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("usb_enable_tcpip_button")
              ) {
                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  "AKTIFKAN WI-FI ADB PORT 5555 (TCPIP)",
                  fontSize = 10.sp,
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold
                )
              }
            }
          }
        }

        1 -> { // Wireless ADB (Android 11+ Pairing TLS 1.3 + Connect + Classic TCP 5555)
          val isBusy = wirelessStatus is WirelessAdbStatus.Pairing || wirelessStatus is WirelessAdbStatus.Connecting

          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Wireless ADB Debugging",
                  color = TextPrimary,
                  fontSize = 14.sp,
                  fontWeight = FontWeight.Bold
                )
                Text(
                  text = if (!localLanIp.isNullOrBlank()) {
                    "IP HP Ini: $localLanIp"
                  } else {
                    "Hubungkan ke Wi-Fi / Hotspot yang sama"
                  },
                  color = if (!localLanIp.isNullOrBlank()) NeonCyan else NeonYellow,
                  fontSize = 10.5.sp,
                  fontFamily = FontFamily.Monospace
                )
              }
              OutlinedButton(
                onClick = onRefreshWirelessMdns,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(0.75.dp, NeonCyan.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan),
                modifier = Modifier.testTag("wireless_scan_mdns_button")
              ) {
                if (isScanningWirelessMdns) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = NeonCyan
                  )
                } else {
                  Icon(Icons.Default.Radar, contentDescription = "Scan Wireless ADB", modifier = Modifier.size(14.dp))
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text("SCAN", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              }
            }

            // Discovered Android 11+ Wireless ADB mDNS Services (1-tap autofill!)
            if (discoveredWirelessServices.isNotEmpty()) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.75.dp, LaserGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                  .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Text(
                  text = "TERDETEKSI OTOMATIS DI JARINGAN (TAP UNTUK ISI):",
                  color = LaserGreen,
                  fontSize = 9.5.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
                discoveredWirelessServices.forEach { svc ->
                  val isPairingSvc = svc.type == WirelessAdbServiceType.PAIRING
                  val accent = if (isPairingSvc) NeonYellow else NeonCyan
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(8.dp))
                      .background(accent.copy(alpha = 0.10f))
                      .border(0.5.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                      .clickable {
                        if (isPairingSvc) {
                          onWirelessPairingHostChange(svc.address)
                          wirelessStep = 1
                        } else {
                          onWirelessHostChange(svc.address)
                          wirelessStep = 0
                        }
                      }
                      .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = svc.address,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                      )
                      Text(
                        text = if (isPairingSvc) "Port Pairing (6 Digit)" else "Port Connect Utama (TLS)",
                        color = accent,
                        fontSize = 9.5.sp
                      )
                    }
                    Surface(
                      shape = RoundedCornerShape(6.dp),
                      color = accent.copy(alpha = 0.2f)
                    ) {
                      Text(
                        text = if (isPairingSvc) "PAIR" else "CONNECT",
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                      )
                    }
                  }
                }
              }
            }

            // Mode switcher: Connect vs Pair (Android 11+)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CyberSurfaceElevated)
                .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
                .padding(3.dp),
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              listOf(
                1 to "1. PAIRING (6 DIGIT)",
                0 to "2. HUBUNGKAN (CONNECT)"
              ).forEach { (stepIdx, label) ->
                val selected = wirelessStep == stepIdx
                val accent = if (stepIdx == 1) NeonYellow else NeonCyan
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { wirelessStep = stepIdx }
                    .padding(vertical = 8.dp),
                  contentAlignment = Alignment.Center
                ) {
                  Text(
                    text = label,
                    color = if (selected) accent else TextSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                  )
                }
              }
            }

            // Live Status Banner
            when (wirelessStatus) {
              is WirelessAdbStatus.Idle -> Unit
              is WirelessAdbStatus.Pairing,
              is WirelessAdbStatus.Connecting -> {
                val msg = when (wirelessStatus) {
                  is WirelessAdbStatus.Pairing -> wirelessStatus.message
                  is WirelessAdbStatus.Connecting -> wirelessStatus.message
                  else -> ""
                }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeonCyan.copy(alpha = 0.12f))
                    .border(0.75.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = NeonCyan
                  )
                  Text(text = msg, color = NeonCyan, fontSize = 11.sp, lineHeight = 15.sp)
                }
              }
              is WirelessAdbStatus.PairedSuccess,
              is WirelessAdbStatus.Connected -> {
                val msg = when (wirelessStatus) {
                  is WirelessAdbStatus.PairedSuccess -> wirelessStatus.message
                  is WirelessAdbStatus.Connected -> wirelessStatus.message
                  else -> ""
                }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(LaserGreen.copy(alpha = 0.12f))
                    .border(0.75.dp, LaserGreen.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Default.CheckCircle, contentDescription = null, tint = LaserGreen, modifier = Modifier.size(16.dp))
                  Text(text = msg, color = LaserGreen, fontSize = 11.sp, lineHeight = 15.sp)
                }
              }
              is WirelessAdbStatus.Error -> {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeonRed.copy(alpha = 0.12f))
                    .border(0.75.dp, NeonRed.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = NeonRed, modifier = Modifier.size(16.dp))
                  Text(text = wirelessStatus.message, color = NeonRed, fontSize = 11.sp, lineHeight = 15.sp)
                }
              }
            }

            if (wirelessStep == 1) {
              // STEP 1: ANDROID 11+ PAIRING (TLS 1.3 + SPAKE25519)
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.5.dp, NeonYellow.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                  .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
              ) {
                Text(
                  text = "LANGKAH 1 — WAJIB 1x UNTUK ANDROID 11+:",
                  color = NeonYellow,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
                Text(
                  text = "Di HP target: Opsi Pengembang > Proses debug nirkabel > tap 'Pasangkan perangkat dengan kode penyandingan'. Biarkan popup kode 6 digit tetap TERBUKA lalu masukkan IP:Port & Kode di bawah.",
                  color = TextSecondary,
                  fontSize = 10.5.sp,
                  lineHeight = 14.5.sp
                )
              }

              OutlinedTextField(
                value = wirelessPairingHost,
                onValueChange = onWirelessPairingHostChange,
                label = { Text("IP : Port Pairing (dari popup)") },
                placeholder = { Text("192.168.43.10:37421") },
                singleLine = true,
                enabled = !isBusy,
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = NeonYellow,
                  unfocusedBorderColor = BorderGlow,
                  focusedTextColor = TextPrimary,
                  unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wireless_pairing_host_input")
              )

              OutlinedTextField(
                value = wirelessPairingCode,
                onValueChange = onWirelessPairingCodeChange,
                label = { Text("Kode Pairing Wi-Fi (6 Digit)") },
                placeholder = { Text("482910") },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = NeonYellow,
                  unfocusedBorderColor = BorderGlow,
                  focusedTextColor = TextPrimary,
                  unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wireless_pairing_code_input")
              )

              Button(
                onClick = onPairWireless,
                enabled = !isBusy && wirelessPairingHost.isNotBlank() && wirelessPairingCode.length == 6,
                colors = ButtonDefaults.buttonColors(containerColor = NeonYellow, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wireless_pair_button")
              ) {
                Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (wirelessStatus is WirelessAdbStatus.Pairing) "MEMASANGKAN..." else "PASANGKAN (PAIR) PERANGKAT",
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold
                )
              }
            } else {
              // STEP 2: CONNECT TO MAIN WIRELESS DEBUGGING PORT OR CLASSIC :5555
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.5.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                  .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
              ) {
                Text(
                  text = "LANGKAH 2 — HUBUNGKAN KE PORT UTAMA:",
                  color = NeonCyan,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
                Text(
                  text = "• Android 11+: Masukkan 'Alamat IP & port' UTAMA di halaman Proses debug nirkabel (BERBEDA dari port pairing!). Pastikan sudah Pairing 1x di Langkah 1.\n• Mode Klasik (adb tcpip): Masukkan IP:5555 lalu izinkan popup RSA di HP target.",
                  color = TextSecondary,
                  fontSize = 10.5.sp,
                  lineHeight = 14.5.sp
                )
              }

              OutlinedTextField(
                value = wirelessHost,
                onValueChange = onWirelessHostChange,
                label = { Text("IP Address : Port Utama") },
                placeholder = { Text("192.168.43.10:39421 atau :5555") },
                singleLine = true,
                enabled = !isBusy,
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = NeonCyan,
                  unfocusedBorderColor = BorderGlow,
                  focusedTextColor = TextPrimary,
                  unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wireless_connect_host_input")
              )

              // Quick preset chips
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Surface(
                  onClick = {
                    val base = wirelessHost.substringBefore(":").trim()
                    if (base.isNotBlank()) onWirelessHostChange("$base:5555") else onWirelessHostChange("192.168.43.1:5555")
                  },
                  shape = RoundedCornerShape(6.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
                ) {
                  Text(
                    text = ":5555",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                  )
                }

                Surface(
                  onClick = { onWirelessHostChange("127.0.0.1:5555") },
                  shape = RoundedCornerShape(6.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
                ) {
                  Text(
                    text = "Localhost (127.0.0.1)",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                  )
                }

                Surface(
                  onClick = { wirelessStep = 1 },
                  shape = RoundedCornerShape(6.dp),
                  color = NeonYellow.copy(alpha = 0.14f),
                  border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonYellow.copy(alpha = 0.5f))
                ) {
                  Text(
                    text = "Belum Pairing?",
                    color = NeonYellow,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                  )
                }
              }

              Button(
                onClick = onConnectWireless,
                enabled = !isBusy && wirelessHost.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = CyberVoid),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wireless_connect_button")
              ) {
                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (wirelessStatus is WirelessAdbStatus.Connecting) "MENGHUBUNGKAN..." else "HUBUNGKAN WIRELESS ADB",
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold
                )
              }
            }

            // Collapsible Anti-Gagal Hotspot Tips
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CyberSurfaceElevated)
                .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { showWirelessTips = !showWirelessTips }
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(Icons.Default.TipsAndUpdates, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(14.dp))
                  Text(
                    text = "Tips Anti-Gagal (Hotspot & Android 11+)",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                  )
                }
                Icon(
                  imageVector = if (showWirelessTips) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp)
                )
              }
              if (showWirelessTips) {
                Column(
                  modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Text(
                    text = "1. Port Pairing ≠ Port Connect! Setelah Pairing sukses di Langkah 1, tutup popup kode lalu baca Port UTAMA di halaman Proses debug nirkabel.",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                  )
                  Text(
                    text = "2. Paling stabil: Nyalakan Hotspot di HP INI (pengendali), lalu HP Target sambungkan ke Wi-Fi Hotspot HP ini (karena HP Target wajib terhubung ke Wi-Fi agar Wireless Debugging bisa menyala).",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                  )
                  Text(
                    text = "3. Jika Hotspot tidak ada kuota internet, matikan sementara Data Seluler di HP ini agar Android tidak membelokkan koneksi LAN ke 4G/5G.",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                  )
                  Text(
                    text = "4. Beberapa router/hotspot mengaktifkan 'AP Isolation' yang memblokir komunikasi antar-HP. Gunakan Hotspot HP atau router rumah biasa.",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                  )
                }
              }
            }
          }
        }

        2 -> { // ADB Shizuku (Local)
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text(
                  text = "Koneksi ADB Shizuku (Lokal)",
                  color = TextPrimary,
                  fontSize = 14.sp,
                  fontWeight = FontWeight.Bold
                )
                Text(
                  text = "Eksekusi shell ADB langsung di HP ini tanpa kabel PC/OTG",
                  color = TextSecondary,
                  fontSize = 11.sp
                )
              }
              IconButton(onClick = onRefreshShizuku, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Shizuku", tint = NeonCyan)
              }
            }

            // Real-time connectivity status card
            val statusColor = when (shizukuStatus) {
              com.example.service.ShizukuStatus.ACTIVE -> LaserGreen
              com.example.service.ShizukuStatus.NEED_PERMISSION -> NeonYellow
              com.example.service.ShizukuStatus.ROOT_FALLBACK -> NeonOrange
              else -> NeonRed
            }

            Surface(
              color = CyberSurfaceElevated,
              shape = RoundedCornerShape(12.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Box(
                  modifier = Modifier
                    .size(12.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(statusColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "STATUS: ${shizukuStatus.title.uppercase()}",
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                  )
                  Text(
                    text = when (shizukuStatus) {
                      com.example.service.ShizukuStatus.ACTIVE -> "Layanan Shizuku aktif & izin aplikasi telah diberikan."
                      com.example.service.ShizukuStatus.NEED_PERMISSION -> "Shizuku berjalan, izin aplikasi belum diberikan."
                      com.example.service.ShizukuStatus.NOT_RUNNING -> "Shizuku terpasang namun layanannya belum berjalan."
                      com.example.service.ShizukuStatus.ROOT_FALLBACK -> "Shizuku tidak aktif, beralih ke fallback Root (su)."
                      com.example.service.ShizukuStatus.NOT_INSTALLED -> "Aplikasi Shizuku belum terpasang di perangkat ini."
                    },
                    color = TextSecondary,
                    fontSize = 11.sp
                  )
                }
              }
            }

            // Action buttons
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              if (shizukuStatus == com.example.service.ShizukuStatus.NEED_PERMISSION) {
                Button(
                  onClick = onRequestShizukuPermission,
                  colors = ButtonDefaults.buttonColors(containerColor = NeonYellow, contentColor = Color.Black),
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("MINTA IZIN SHIZUKU SEKARANG", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
              }

              Button(
                onClick = onOpenShizuku,
                colors = ButtonDefaults.buttonColors(containerColor = CyberSurfaceElevated, contentColor = NeonCyan),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
              ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("BUKA APLIKASI SHIZUKU", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
              }

              OutlinedButton(
                onClick = onOpenDiagnostics,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
                modifier = Modifier.fillMaxWidth()
              ) {
                Icon(Icons.Default.BugReport, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("DIAGNOSTIK SHIZUKU & BINDER", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
              }
            }
          }
        }

        3 -> { // Simulator Profiles
          Column {
            Text(
              text = "Simulation Devices (Demo)",
              color = TextPrimary,
              fontSize = 14.sp,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = "Test flashing partitions, fastboot commands, and ADB tools instantly without physical cables.",
              color = TextSecondary,
              fontSize = 12.sp,
              modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )

            val profiles = listOf(
              Triple("Perangkat Android Universal (Slot A)", "generic_arm64", "a"),
              Triple("Perangkat Android Universal (Slot B)", "generic_arm64", "b"),
              Triple("Perangkat A/B Universal", "android_arm64", "a")
            )

            profiles.forEach { (name, codename, slot) ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
                  .clickable {
                    onSelectSimProfile(name, codename, true, slot)
                  }
                  .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column {
                  Text(text = name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                  Text(text = "Codename: $codename | Slot: $slot", color = NeonCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                Icon(Icons.Default.Check, contentDescription = null, tint = LaserGreen, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }
    }
  }
}
