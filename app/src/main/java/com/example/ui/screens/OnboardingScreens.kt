package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FuturisticCard
import com.example.ui.theme.*

/**
 * Mandatory Welcome Screen displaying Terms, Conditions, and Operational Risks.
 * Users MUST explicitly check agreement and tap "Setuju & Lanjutkan" to unlock the main menu.
 * Declining or pressing Back exits the application without granting main menu access.
 */
@Composable
fun WelcomeTermsGateScreen(
  onAccept: () -> Unit,
  onDeclineExit: () -> Unit,
  onSelectLanguage: (AppLanguage) -> Unit,
  modifier: Modifier = Modifier
) {
  val currentLanguage = AppLanguageState.currentLanguage
  var isAgreed by remember { mutableStateOf(false) }

  // Prevent bypassing the mandatory agreement via system Back button
  BackHandler(enabled = true) {
    onDeclineExit()
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.Center
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 620.dp)
        .padding(horizontal = 18.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      // Top Bar: App Badge + Quick Language Switcher
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                Brush.linearGradient(
                  listOf(NeonCyan.copy(alpha = 0.25f), NeonPurple.copy(alpha = 0.25f))
                )
              )
              .border(1.dp, NeonCyan.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Shield,
              contentDescription = tr("Persetujuan Keamanan", "Safety Agreement"),
              tint = NeonCyan,
              modifier = Modifier.size(22.dp)
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = "ADB & FASTBOOT TOOL",
              color = NeonCyan,
              fontSize = 11.sp,
              fontWeight = FontWeight.Black,
              fontFamily = FontFamily.Monospace,
              letterSpacing = 1.sp
            )
            Text(
              text = tr("Selamat Datang", "Welcome"),
              color = TextPrimary,
              fontSize = 16.sp,
              fontWeight = FontWeight.ExtraBold
            )
          }
        }

        // Compact ID / EN switcher so user can read Terms in preferred language
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = CyberSurface,
          border = BorderStroke(1.dp, BorderGlow)
        ) {
          Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            AppLanguage.entries.forEach { lang ->
              val selected = currentLanguage == lang
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (selected) NeonCyan.copy(alpha = 0.22f) else Color.Transparent)
                  .border(
                    width = if (selected) 0.8.dp else 0.dp,
                    color = if (selected) NeonCyan else Color.Transparent,
                    shape = RoundedCornerShape(7.dp)
                  )
                  .testTag("welcome_lang_${lang.storageKey}")
                  .clickable { onSelectLanguage(lang) }
                  .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
              ) {
                Text(
                  text = lang.shortCode,
                  color = if (selected) NeonCyan else TextSecondary,
                  fontSize = 10.5.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Scrollable Terms, Conditions & Risk Disclaimer Body
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        FuturisticCard(
          borderColor = PlasmaAmber.copy(alpha = 0.65f),
          glowColor = PlasmaAmber.copy(alpha = 0.14f),
          cornerSize = 16.dp
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(PlasmaAmber.copy(alpha = 0.18f)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = PlasmaAmber,
                modifier = Modifier.size(20.dp)
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = tr("SYARAT, KETENTUAN & RISIKO PENGGUNAAN", "TERMS, CONDITIONS & RISK NOTICE"),
                color = PlasmaAmber,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp
              )
              Text(
                text = tr(
                  "Wajib dibaca dan disetujui sebelum membuka menu utama",
                  "Must be read and accepted before accessing the main menu"
                ),
                color = TextSecondary,
                fontSize = 11.sp
              )
            }
          }
        }

        TermsClauseCard(
          icon = Icons.Default.Bolt,
          accent = NeonRed,
          title = tr("1. Risiko Operasi Fastboot & Bootloader", "1. Fastboot & Bootloader Risks"),
          body = tr(
            "Flashing partisi (boot, init_boot, recovery, vbmeta, dll.), pergantian slot A/B, maupun unlock/lock bootloader dapat menghapus seluruh data, membatalkan garansi pabrikan, atau menyebabkan bootloop/hard-brick apabila file image tidak sesuai dengan perangkat target.",
            "Flashing partitions (boot, init_boot, recovery, vbmeta, etc.), switching A/B slots, or unlocking/locking the bootloader can wipe all data, void manufacturer warranty, or cause bootloops/bricking if an incompatible image is flashed."
          )
        )

        TermsClauseCard(
          icon = Icons.Default.DeleteSweep,
          accent = PlasmaAmber,
          title = tr("2. Risiko Debloater & Penghapusan Aplikasi Sistem", "2. Debloater & System App Removal Risks"),
          body = tr(
            "Menghapus atau menonaktifkan paket sistem inti Android melalui ADB, USB OTG, Wireless Debugging, maupun Shizuku dapat membuat sistem tidak stabil, fitur berhenti bekerja, atau gagal booting. Pastikan hanya menghapus bloatware yang aman.",
            "Uninstalling or disabling core Android system packages via ADB, USB OTG, Wireless Debugging, or Shizuku can cause system instability, broken features, or boot failure. Only remove packages you understand."
          )
        )

        TermsClauseCard(
          icon = Icons.Default.Terminal,
          accent = NeonCyan,
          title = tr("3. Risiko Terminal Shell & File Manager", "3. Shell Terminal & File Manager Risks"),
          body = tr(
            "Perintah ADB Shell, Fastboot, dan perubahan berkas melalui File Manager dieksekusi langsung ke perangkat yang tersambung. Kesalahan perintah dapat menghapus berkas penting atau mengubah konfigurasi sistem secara permanen.",
            "ADB Shell commands, Fastboot actions, and File Manager changes execute directly on the connected device. Incorrect commands may permanently delete important files or alter system settings."
          )
        )

        TermsClauseCard(
          icon = Icons.Default.Gavel,
          accent = NeonPurple,
          title = tr("4. Tanggung Jawab Pengguna & Ketentuan (AS-IS)", "4. User Responsibility & AS-IS Terms"),
          body = tr(
            "Aplikasi ini disediakan apa adanya (AS-IS) untuk kebutuhan teknisi, pengembang, dan pemeliharaan perangkat mandiri. Pengembang (ZACKA) tidak bertanggung jawab atas kehilangan data, kerusakan perangkat lunak/perangkat keras, maupun penyalahgunaan perangkat. Selalu cadangkan (backup) data penting terlebih dahulu.",
            "This software is provided \"AS-IS\" for technicians, developers, and personal device maintenance. The developer (ZACKA) is not liable for data loss, software/hardware damage, or misuse. Always back up critical data before proceeding."
          )
        )

        Spacer(modifier = Modifier.height(4.dp))
      }

      Spacer(modifier = Modifier.height(10.dp))

      // Bottom Mandatory Agreement Card + Action Buttons
      FuturisticCard(
        borderColor = if (isAgreed) LaserGreen.copy(alpha = 0.75f) else BorderGlow,
        glowColor = if (isAgreed) LaserGreen.copy(alpha = 0.14f) else NeonCyan.copy(alpha = 0.06f),
        cornerSize = 16.dp
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CyberSurfaceElevated.copy(alpha = 0.55f))
              .border(
                width = 1.dp,
                color = if (isAgreed) LaserGreen.copy(alpha = 0.65f) else BorderGlow,
                shape = RoundedCornerShape(10.dp)
              )
              .testTag("welcome_terms_checkbox_row")
              .clickable { isAgreed = !isAgreed }
              .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Checkbox(
              checked = isAgreed,
              onCheckedChange = { isAgreed = it },
              modifier = Modifier.testTag("welcome_terms_checkbox"),
              colors = CheckboxDefaults.colors(
                checkedColor = LaserGreen,
                uncheckedColor = TextSecondary,
                checkmarkColor = if (AppThemeState.currentTheme.isLight) Color.White else CyberVoid
              )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = tr(
                "Saya telah membaca, memahami, dan menyetujui seluruh Syarat, Ketentuan, serta menanggung penuh Risiko Penggunaan aplikasi ini.",
                "I have read, understood, and agree to all Terms, Conditions, and assume full responsibility for all Risks of using this app."
              ),
              color = TextPrimary,
              fontSize = 11.5.sp,
              lineHeight = 16.sp,
              fontWeight = FontWeight.Medium
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            OutlinedButton(
              onClick = onDeclineExit,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.65f)),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed),
              modifier = Modifier
                .weight(0.42f)
                .heightIn(min = 48.dp)
                .testTag("welcome_decline_button")
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text(
                text = tr("Tolak", "Decline"),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
              )
            }

            Button(
              onClick = onAccept,
              enabled = isAgreed,
              shape = RoundedCornerShape(12.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = NeonCyanDark,
                contentColor = Color.White,
                disabledContainerColor = CyberSurfaceElevated,
                disabledContentColor = TextTertiary
              ),
              modifier = Modifier
                .weight(0.58f)
                .heightIn(min = 48.dp)
                .testTag("welcome_accept_button")
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = tr("Setuju & Lanjutkan", "Agree & Continue"),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TermsClauseCard(
  icon: ImageVector,
  accent: Color,
  title: String,
  body: String
) {
  FuturisticCard(
    borderColor = accent.copy(alpha = 0.4f),
    glowColor = accent.copy(alpha = 0.08f),
    cornerSize = 14.dp
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Top
    ) {
      Box(
        modifier = Modifier
          .padding(top = 2.dp)
          .size(32.dp)
          .clip(RoundedCornerShape(9.dp))
          .background(accent.copy(alpha = 0.16f))
          .border(0.8.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(17.dp)
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Text(
          text = title,
          color = TextPrimary,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = body,
          color = TextSecondary,
          fontSize = 11.5.sp,
          lineHeight = 16.5.sp
        )
      }
    }
  }
}

private data class TourStepInfo(
  val badge: String,
  val title: String,
  val subtitle: String,
  val icon: ImageVector,
  val accentColor: Color,
  val tips: List<String>
)

/**
 * First-Launch Interactive Feature Tour covering every core module of the app.
 * Shown ONLY on the first launch after accepting terms; includes a Skip button.
 */
@Composable
fun FirstLaunchTourScreen(
  onCompleteOrSkip: () -> Unit,
  modifier: Modifier = Modifier
) {
  val steps = listOf(
    TourStepInfo(
      badge = tr("LANGKAH 1 • KONEKSI", "STEP 1 • CONNECTION"),
      title = tr("Hubungkan Perangkat Target", "Connect Your Target Device"),
      subtitle = tr(
        "Pilih cara koneksi di bar status bagian atas sesuai kebutuhan perangkat Anda.",
        "Choose a connection method from the top status bar based on your device setup."
      ),
      icon = Icons.Default.Usb,
      accentColor = NeonCyan,
      tips = listOf(
        tr("USB OTG: Sambungkan 2 HP dengan kabel OTG & aktifkan USB Debugging di HP target.", "USB OTG: Connect two phones with an OTG cable and enable USB Debugging on the target."),
        tr("Wireless ADB (Wi-Fi): Masukkan IP & Port dari menu Wireless Debugging di jaringan Wi-Fi yang sama.", "Wireless ADB (Wi-Fi): Enter the IP & Port from Wireless Debugging on the same Wi-Fi network."),
        tr("Shizuku Lokal: Kelola aplikasi & reboot langsung di HP ini tanpa kabel atau PC.", "Local Shizuku: Manage apps & reboot directly on this phone without cables or a PC.")
      )
    ),
    TourStepInfo(
      badge = tr("LANGKAH 2 • MENU ADB", "STEP 2 • ADB MENU"),
      title = tr("Aplikasi, Debloater & Pasang APK", "Apps, Debloater & APK Installer"),
      subtitle = tr(
        "Kelola aplikasi HP lokal (Shizuku) maupun HP terhubung (USB/Wi-Fi) dalam satu tempat.",
        "Manage both local apps (Shizuku) and connected target apps (USB/Wi-Fi) in one screen."
      ),
      icon = Icons.Default.Apps,
      accentColor = NeonPurple,
      tips = listOf(
        tr("Gunakan tab Lokal (Shizuku) atau HP Terhubung (USB/Wi-Fi) untuk berpindah target.", "Switch between Local (Shizuku) and Connected Device (USB/Wi-Fi) tabs at the top."),
        tr("Pilih banyak aplikasi sekaligus untuk Hapus Data atau Uninstall massal (Batch).", "Select multiple apps at once for batch Clear Data or Uninstall."),
        tr("Buka bagian Pasang APK untuk mengirim file .apk atau aplikasi terpasang dari HP ini ke HP target.", "Expand Install APK to push .apk files or apps installed on this phone to the target.")
      )
    ),
    TourStepInfo(
      badge = tr("LANGKAH 3 • ADB LANJUTAN", "STEP 3 • ADVANCED ADB"),
      title = tr("File Manager & Boot Manager", "File Manager & Boot Manager"),
      subtitle = tr(
        "Akses penyimpanan perangkat target dan pindah mode boot hanya dengan satu ketukan.",
        "Browse target device storage and reboot into special boot modes with a single tap."
      ),
      icon = Icons.Default.FolderOpen,
      accentColor = LaserGreen,
      tips = listOf(
        tr("File Manager: Jelajahi folder HP target, unggah (push), unduh (pull), atau hapus berkas.", "File Manager: Browse target folders, push/pull files, and delete items directly."),
        tr("Boot Manager: Reboot cepat ke System, Recovery, Bootloader (Fastboot), FastbootD, atau EDL.", "Boot Manager: Quickly reboot into System, Recovery, Bootloader, FastbootD, or EDL."),
        tr("Tersedia pula kontrol layanan Shizuku langsung dari dalam sub-menu.", "Includes built-in Shizuku service controls right inside the sub-menus.")
      )
    ),
    TourStepInfo(
      badge = tr("LANGKAH 4 • FASTBOOT", "STEP 4 • FASTBOOT"),
      title = tr("Fastboot Flasher & Diagnostik", "Fastboot Flasher & Diagnostics"),
      subtitle = tr(
        "Flashing partisi sistem dengan aman beserta kartu detail spesifikasi perangkat target.",
        "Flash system partitions safely with an automatic target device specification card."
      ),
      icon = Icons.Default.Bolt,
      accentColor = PlasmaAmber,
      tips = listOf(
        tr("Pilih partisi tujuan (boot, init_boot, recovery, vbmeta, dll.) lalu pilih file .img.", "Pick your target partition (boot, init_boot, recovery, vbmeta, etc.) and select the .img file."),
        tr("Gunakan tombol aksi cepat untuk pindah Slot A/B, Erase partisi, atau Boot image sementara.", "Use quick actions to switch A/B slots, erase partitions, or temporary-boot an image."),
        tr("Kartu Detail Perangkat muncul otomatis saat HP target terdeteksi di mode ADB/Fastboot.", "The Target Device Details card appears automatically whenever a target connects.")
      )
    ),
    TourStepInfo(
      badge = tr("LANGKAH 5 • TERMINAL", "STEP 5 • TERMINAL"),
      title = tr("Terminal Perintah Real-Time", "Real-Time Command Terminal"),
      subtitle = tr(
        "Jalankan perintah ADB, Fastboot, dan Shizuku secara manual dengan log keluaran langsung.",
        "Run manual ADB, Fastboot, and Shizuku commands with instant live console logs."
      ),
      icon = Icons.Default.Terminal,
      accentColor = NeonCyan,
      tips = listOf(
        tr("Kolom ketik perintah berada di bagian atas agar tetap nyaman saat keyboard terbuka di HP maupun tablet.", "The command input sits at the top so typing stays effortless on both phones and tablets."),
        tr("Gunakan chip perintah cepat (adb devices, fastboot getvar all, dll.) tanpa mengetik ulang.", "Tap quick command chips (adb devices, fastboot getvar all, etc.) to execute faster."),
        tr("Salin atau bersihkan seluruh riwayat log kapan saja melalui tombol aksi terminal.", "Copy or clear the entire console log anytime from the terminal toolbar.")
      )
    ),
    TourStepInfo(
      badge = tr("LANGKAH 6 • PENGATURAN", "STEP 6 • SETTINGS"),
      title = tr("Tema, Bahasa, Efek & Dukungan", "Themes, Language, Effects & Support"),
      subtitle = tr(
        "Personalisasi tampilan aplikasi sesuai selera Anda di menu Pengaturan.",
        "Personalize the look, language, and visual effects from the Settings menu."
      ),
      icon = Icons.Default.Tune,
      accentColor = NeonPurple,
      tips = listOf(
        tr("Tersedia 3 Tema Tampilan (Cyber Neon, Carbon Amber, dan Arctic Daylight cerah) bergaya glass.", "Choose from 3 frosted-glass themes: Cyber Neon, Carbon Amber, and Arctic Daylight (light)."),
        tr("Aktifkan efek Salju atau Matrix di belakang layar lengkap dengan pengatur kecepatan turun.", "Enable ambient Snowfall or Matrix Rain behind all menus with adjustable fall speed."),
        tr("Ubah bahasa Indonesia/Inggris, lihat info pengembang ZACKA, dan dukungan QRIS kapan saja.", "Switch between Indonesian/English, view developer ZACKA info, or support via QRIS anytime.")
      )
    )
  )

  var currentIndex by remember { mutableIntStateOf(0) }
  val isFirst = currentIndex == 0
  val isLast = currentIndex == steps.lastIndex
  val step = steps[currentIndex]

  BackHandler(enabled = !isFirst) {
    currentIndex = (currentIndex - 1).coerceAtLeast(0)
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.Center
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 620.dp)
        .padding(horizontal = 18.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      // Top Header: Tour Label + Step Counter + Skip Button
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.Explore,
            contentDescription = null,
            tint = step.accentColor,
            modifier = Modifier.size(20.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = tr("PANDUAN PENGGUNAAN", "USAGE TOUR"),
              color = step.accentColor,
              fontSize = 11.sp,
              fontWeight = FontWeight.Black,
              fontFamily = FontFamily.Monospace,
              letterSpacing = 0.8.sp
            )
            Text(
              text = "${currentIndex + 1} / ${steps.size}",
              color = TextSecondary,
              fontSize = 11.sp,
              fontFamily = FontFamily.Monospace
            )
          }
        }

        // Prominent Skip Tour Button
        OutlinedButton(
          onClick = onCompleteOrSkip,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, BorderGlow),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
          modifier = Modifier
            .heightIn(min = 40.dp)
            .testTag("tour_skip_button")
        ) {
          Text(
            text = tr("Lewati (Skip)", "Skip Tour"),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
          )
          Spacer(modifier = Modifier.width(4.dp))
          Icon(
            imageVector = Icons.Default.SkipNext,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Animated Feature Step Card
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        contentAlignment = Alignment.Center
      ) {
        AnimatedContent(
          targetState = currentIndex,
          transitionSpec = {
            if (targetState >= initialState) {
              (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                (slideOutHorizontally { -it / 4 } + fadeOut())
            } else {
              (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                (slideOutHorizontally { it / 4 } + fadeOut())
            }
          },
          label = "tour_step_transition"
        ) { idx ->
          val item = steps[idx]
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
          ) {
            // Hero Icon Badge
            Box(
              modifier = Modifier
                .size(82.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                  Brush.linearGradient(
                    listOf(
                      item.accentColor.copy(alpha = 0.28f),
                      CyberSurfaceElevated.copy(alpha = 0.65f)
                    )
                  )
                )
                .border(1.5.dp, item.accentColor.copy(alpha = 0.75f), RoundedCornerShape(22.dp)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = item.icon,
                contentDescription = item.title,
                tint = item.accentColor,
                modifier = Modifier.size(40.dp)
              )
            }

            Surface(
              shape = RoundedCornerShape(8.dp),
              color = item.accentColor.copy(alpha = 0.14f),
              border = BorderStroke(0.8.dp, item.accentColor.copy(alpha = 0.45f))
            ) {
              Text(
                text = item.badge,
                color = item.accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.7.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
              )
            }

            Text(
              text = item.title,
              color = TextPrimary,
              fontSize = 19.sp,
              fontWeight = FontWeight.ExtraBold,
              textAlign = TextAlign.Center
            )

            Text(
              text = item.subtitle,
              color = TextSecondary,
              fontSize = 12.5.sp,
              lineHeight = 18.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 8.dp)
            )

            FuturisticCard(
              borderColor = item.accentColor.copy(alpha = 0.45f),
              glowColor = item.accentColor.copy(alpha = 0.10f),
              cornerSize = 16.dp,
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item.tips.forEachIndexed { tipIdx, tipText ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                  ) {
                    Box(
                      modifier = Modifier
                        .padding(top = 2.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(item.accentColor.copy(alpha = 0.18f))
                        .border(0.8.dp, item.accentColor.copy(alpha = 0.55f), CircleShape),
                      contentAlignment = Alignment.Center
                    ) {
                      Text(
                        text = "${tipIdx + 1}",
                        color = item.accentColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                      )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                      text = tipText,
                      color = TextPrimary,
                      fontSize = 12.sp,
                      lineHeight = 17.5.sp,
                      modifier = Modifier.weight(1f)
                    )
                  }
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Step Progress Dots
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
      ) {
        steps.forEachIndexed { index, item ->
          val active = index == currentIndex
          Box(
            modifier = Modifier
              .padding(horizontal = 4.dp)
              .height(7.dp)
              .width(if (active) 26.dp else 8.dp)
              .clip(CircleShape)
              .background(if (active) item.accentColor else BorderGlow)
              .clickable { currentIndex = index }
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Bottom Navigation Controls: Back / Next or Finish
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        if (!isFirst) {
          OutlinedButton(
            onClick = { currentIndex = (currentIndex - 1).coerceAtLeast(0) },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, BorderGlow),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            modifier = Modifier
              .weight(0.42f)
              .heightIn(min = 48.dp)
              .testTag("tour_prev_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = null,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = tr("Kembali", "Back"),
              fontSize = 12.5.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Button(
          onClick = {
            if (isLast) {
              onCompleteOrSkip()
            } else {
              currentIndex = (currentIndex + 1).coerceAtMost(steps.lastIndex)
            }
          },
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (isLast) NeonGreenDark else NeonCyanDark,
            contentColor = Color.White
          ),
          modifier = Modifier
            .weight(if (isFirst) 1f else 0.58f)
            .heightIn(min = 48.dp)
            .testTag(if (isLast) "tour_finish_button" else "tour_next_button")
        ) {
          Text(
            text = if (isLast) {
              tr("Mulai Gunakan Aplikasi", "Start Using App")
            } else {
              tr("Lanjut", "Next")
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
          )
          Spacer(modifier = Modifier.width(6.dp))
          Icon(
            imageVector = if (isLast) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(17.dp)
          )
        }
      }
    }
  }
}
