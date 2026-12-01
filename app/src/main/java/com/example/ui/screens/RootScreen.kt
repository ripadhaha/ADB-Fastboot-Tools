package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.PartitionBlockInfo
import com.example.model.RootFileItem
import com.example.model.RootFlashState
import com.example.model.RootTweakType
import com.example.ui.components.AdbCoreDiagnosticsCard
import com.example.ui.components.FuturisticCard
import com.example.ui.components.FuturisticSectionHeader
import com.example.ui.components.PersistentLogViewerDialog
import com.example.ui.components.RootSystemStabilityCard
import com.example.ui.components.TopTabChoiceBar
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.RootTopTab

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RootScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val rootTopTab by viewModel.rootTopTab.collectAsState()
  val isRootAvailable by viewModel.isRootAvailable.collectAsState()
  val rootType by viewModel.rootType.collectAsState()
  val selinuxStatus by viewModel.selinuxStatus.collectAsState()

  val rootFlashState by viewModel.rootFlashState.collectAsState()
  val selectedFileContent by viewModel.selectedFileContent.collectAsState()
  val selectedFileName by viewModel.selectedFileName.collectAsState()
  val diagnosticReport by viewModel.rootDiagnosticReport.collectAsState()
  val isRunningDiagnostic by viewModel.isRunningDiagnostic.collectAsState()

  val stabilityMetrics by viewModel.systemStabilityMetrics.collectAsState()
  val adbCoreDiagnostics by viewModel.adbCoreDiagnostics.collectAsState()

  var showStabilityCard by remember { mutableStateOf(true) }
  var showDiagnosticsCard by remember { mutableStateOf(false) }

  // Inisialisasi status root saat dibuka
  LaunchedEffect(Unit) {
    viewModel.checkAndRefreshRootStatus()
  }

  BoxWithConstraints(
    modifier = modifier.fillMaxSize()
  ) {
    val isWide = maxWidth >= 600.dp

    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
      // Root Status Banner (Sleek Cyber Card)
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 6.dp),
        shape = RoundedCornerShape(10.dp),
        color = CyberSurfaceElevated.copy(alpha = 0.90f),
        border = androidx.compose.foundation.BorderStroke(
          0.5.dp,
          if (isRootAvailable) NeonGreen.copy(alpha = 0.5f) else NeonRed.copy(alpha = 0.5f)
        )
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 7.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            Box(
              modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isRootAvailable) NeonGreen else NeonRed)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = "SUPERUSER: ",
                  color = TextSecondary,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace
                )
                Text(
                  text = if (isRootAvailable) rootType.uppercase() else "TIDAK ADA AKSES ROOT",
                  color = if (isRootAvailable) NeonGreen else NeonRed,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Black,
                  fontFamily = FontFamily.Monospace
                )
              }
              Text(
                text = if (isRootAvailable) "SELinux: $selinuxStatus | Akses tulis langsung /dev/block diizinkan" else "Buka Magisk / KernelSU / APatch dan izinkan akses Superuser",
                color = TextTertiary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            // Toggle Stability Card
            IconButton(
              onClick = { showStabilityCard = !showStabilityCard },
              modifier = Modifier.size(30.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Speed,
                contentDescription = "Stability",
                tint = if (showStabilityCard) NeonCyan else TextTertiary,
                modifier = Modifier.size(16.dp)
              )
            }

            // Toggle Core Diagnostics Card
            IconButton(
              onClick = { showDiagnosticsCard = !showDiagnosticsCard },
              modifier = Modifier.size(30.dp)
            ) {
              Icon(
                imageVector = Icons.Default.PermDeviceInformation,
                contentDescription = "Core ADB Info",
                tint = if (showDiagnosticsCard) NeonCyan else TextTertiary,
                modifier = Modifier.size(16.dp)
              )
            }

            // Tombol Diagnostik Root
            IconButton(
              onClick = { viewModel.runDiagnostics() },
              modifier = Modifier.size(30.dp)
            ) {
              if (isRunningDiagnostic) {
                CircularProgressIndicator(color = NeonPurple, modifier = Modifier.size(15.dp), strokeWidth = 1.5.dp)
              } else {
                Icon(
                  imageVector = Icons.Default.Troubleshoot,
                  contentDescription = "Diagnostik Root",
                  tint = NeonPurple,
                  modifier = Modifier.size(16.dp)
                )
              }
            }

            IconButton(
              onClick = { viewModel.checkAndRefreshRootStatus() },
              modifier = Modifier.size(30.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh",
                tint = if (isRootAvailable) NeonGreen else NeonCyan,
                modifier = Modifier.size(16.dp)
              )
            }
          }
        }
      }

      // Hardware Stability Monitor Card (compact single-row strip on wide landscape tablets)
      AnimatedVisibility(visible = showStabilityCard && rootTopTab != RootTopTab.ROOT_TERMINAL) {
        Column {
          RootSystemStabilityCard(
            metrics = stabilityMetrics,
            isCompactRow = isWide,
            modifier = Modifier.padding(bottom = 6.dp)
          )
        }
      }

      // Core ADB Device Diagnostics Card (Model, Bootloader, Battery)
      AnimatedVisibility(visible = showDiagnosticsCard) {
        Column {
          AdbCoreDiagnosticsCard(
            diagnostics = adbCoreDiagnostics,
            onRefresh = { viewModel.refreshAdbCoreDiagnostics() },
            modifier = Modifier.padding(bottom = 6.dp)
          )
        }
      }

      // Top Selector Bar: Partition Flasher, Backup, Debloater, Root Explorer, Tweaks & Info, Terminal
      val tabs = listOf(
        Pair("Flasher", Icons.Default.FlashOn),
        Pair("Backup", Icons.Default.SaveAlt),
        Pair("Debloater", Icons.Default.DeleteSweep),
        Pair("Explorer", Icons.Default.FolderOpen),
        Pair("Tweaks", Icons.Default.Tune),
        Pair("Terminal", Icons.Default.Terminal)
      )

      TopTabChoiceBar(
        tabs = tabs,
        selectedIndex = rootTopTab.ordinal,
        activeColor = NeonPurple,
        onSelect = { index ->
          viewModel.setRootTopTab(RootTopTab.values()[index])
        },
        modifier = Modifier.padding(bottom = 8.dp)
      )

      // Sub-Screen Content
      Box(modifier = Modifier.weight(1f)) {
        when (rootTopTab) {
          RootTopTab.PARTITION_FLASHER -> RootPartitionFlasherView(viewModel = viewModel)
          RootTopTab.PARTITION_BACKUP -> RootPartitionBackupView(viewModel = viewModel)
          RootTopTab.ONE_TAP_DEBLOATER -> RootDebloaterView(viewModel = viewModel)
          RootTopTab.ROOT_EXPLORER -> FullRootExplorerView(viewModel = viewModel)
          RootTopTab.TWEAKS_SYS -> RootTweaksView(viewModel = viewModel)
          RootTopTab.ROOT_TERMINAL -> RootTerminalView(viewModel = viewModel)
        }
      }
    }
  }

  // Dialog Progress / Hasil Flash Root
  if (rootFlashState !is RootFlashState.Idle) {
    Dialog(onDismissRequest = {
      if (rootFlashState !is RootFlashState.Flashing) {
        viewModel.resetRootFlashState()
      }
    }) {
      FuturisticCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = when (rootFlashState) {
          is RootFlashState.Success -> NeonGreen
          is RootFlashState.Error -> NeonRed
          else -> NeonPurple
        }
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          when (val state = rootFlashState) {
            is RootFlashState.Flashing -> {
              Text(
                text = "MENULIS PARTISI ${state.partition.uppercase()}",
                color = NeonPurple,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
              LinearProgressIndicator(
                progress = { state.progressPercent / 100f },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(8.dp)
                  .clip(RoundedCornerShape(4.dp)),
                color = NeonPurple,
                trackColor = CyberSurfaceElevated
              )
              Text(
                text = state.message,
                color = TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
              )
            }
            is RootFlashState.Success -> {
              Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(36.dp))
              Text(
                text = "FLASH PARTISI SUKSES",
                color = NeonGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
              )
              Text(
                text = state.message,
                color = TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
              )
              Button(
                onClick = { viewModel.resetRootFlashState() },
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text("Tutup", color = CyberBackground, fontWeight = FontWeight.Bold)
              }
            }
            is RootFlashState.Error -> {
              Icon(Icons.Default.Error, contentDescription = null, tint = NeonRed, modifier = Modifier.size(36.dp))
              Text(
                text = "FLASH PARTISI GAGAL",
                color = NeonRed,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
              )
              Text(
                text = state.error,
                color = TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
              )
              Button(
                onClick = { viewModel.resetRootFlashState() },
                colors = ButtonDefaults.buttonColors(containerColor = NeonRed),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text("Tutup", color = TextPrimary, fontWeight = FontWeight.Bold)
              }
            }
            else -> {}
          }
        }
      }
    }
  }

  // Dialog Lihat Isi File Root (Text Viewer)
  if (selectedFileName != null && selectedFileContent != null) {
    Dialog(onDismissRequest = { viewModel.dismissFileViewer() }) {
      FuturisticCard(
        modifier = Modifier
          .fillMaxWidth()
          .fillMaxHeight(0.85f),
        borderColor = NeonCyan
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = selectedFileName ?: "File",
              color = NeonCyan,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.dismissFileViewer() }) {
              Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
            }
          }
          HorizontalDivider(color = BorderGlow, modifier = Modifier.padding(vertical = 6.dp))
          LazyColumn(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .background(TerminalBackground)
              .padding(8.dp)
          ) {
            item {
              Text(
                text = selectedFileContent ?: "",
                color = TerminalText,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }
        }
      }
    }
  }

  // Dialog Laporan Diagnostik Root Superuser
  if (diagnosticReport != null) {
    val report = diagnosticReport!!
    Dialog(onDismissRequest = { viewModel.dismissDiagnosticReport() }) {
      FuturisticCard(
        modifier = Modifier
          .fillMaxWidth()
          .fillMaxHeight(0.85f),
        borderColor = if (report.isRooted) NeonGreen else NeonRed
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // Header
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = if (report.isRooted) Icons.Default.VerifiedUser else Icons.Default.GppBad,
                contentDescription = null,
                tint = if (report.isRooted) NeonGreen else NeonRed,
                modifier = Modifier.size(22.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Column {
                Text(
                  text = "DIAGNOSTIK ROOT SUPERUSER",
                  color = if (report.isRooted) NeonGreen else NeonRed,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Black,
                  fontFamily = FontFamily.Monospace
                )
                Text(
                  text = "Engine: ${report.rootEngine} | SELinux: ${report.selinuxMode}",
                  color = TextTertiary,
                  fontSize = 9.sp,
                  fontFamily = FontFamily.Monospace
                )
              }
            }

            IconButton(onClick = { viewModel.dismissDiagnosticReport() }, modifier = Modifier.size(28.dp)) {
              Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
            }
          }

          HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f))

          // Summary Banner
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            color = if (report.isRooted) NeonGreen.copy(alpha = 0.12f) else NeonRed.copy(alpha = 0.12f),
            border = androidx.compose.foundation.BorderStroke(
              0.5.dp,
              if (report.isRooted) NeonGreen.copy(alpha = 0.5f) else NeonRed.copy(alpha = 0.5f)
            )
          ) {
            Column(modifier = Modifier.padding(8.dp)) {
              Text(
                text = "UID/GID: ${report.uidGid.ifBlank { "N/A" }}",
                color = TextPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "Path su: ${report.suPath.ifBlank { "Tidak ditemukan" }}",
                color = TextSecondary,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace
              )
            }
          }

          Text(
            text = "DAFTAR PEMERIKSAAN INTEGRITAS:",
            color = TextSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )

          // List of Diagnostic Checks
          LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(report.checks) { check ->
              Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = CyberSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(
                  0.5.dp,
                  if (check.isPassed) NeonGreen.copy(alpha = 0.4f) else NeonRed.copy(alpha = 0.4f)
                )
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Icon(
                    imageVector = if (check.isPassed) Icons.Default.CheckCircle else Icons.Default.Cancel,
                    contentDescription = null,
                    tint = if (check.isPassed) NeonGreen else NeonRed,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = check.title,
                      color = TextPrimary,
                      fontSize = 10.sp,
                      fontWeight = FontWeight.SemiBold
                    )
                    Text(
                      text = check.detail,
                      color = TextTertiary,
                      fontSize = 8.5.sp,
                      fontFamily = FontFamily.Monospace
                    )
                    if (check.tip.isNotBlank()) {
                      Text(
                        text = "Tip: ${check.tip}",
                        color = PlasmaAmber,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace
                      )
                    }
                  }
                }
              }
            }
          }

          // Bottom Action
          Button(
            onClick = { viewModel.dismissDiagnosticReport() },
            colors = ButtonDefaults.buttonColors(
              containerColor = if (report.isRooted) NeonGreen else NeonRed
            ),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Text("Tutup Laporan", color = CyberBackground, fontWeight = FontWeight.Bold, fontSize = 11.sp)
          }
        }
      }
    }
  }
}

/**
 * Sub-view: Root Partition Flasher & Dumper
 */
@Composable
private fun RootPartitionFlasherView(viewModel: MainViewModel) {
  val context = LocalContext.current
  val isRootAvailable by viewModel.isRootAvailable.collectAsState()
  val partitions by viewModel.rootPartitionBlocks.collectAsState()
  val selectedPartition by viewModel.selectedRootPartition.collectAsState()

  var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
  var selectedImageName by remember { mutableStateOf<String?>(null) }
  var selectedImageSize by remember { mutableStateOf(0L) }
  var showConfirmDialog by remember { mutableStateOf(false) }

  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      selectedImageUri = it
      context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) selectedImageName = cursor.getString(nameIndex)
          if (sizeIndex != -1) selectedImageSize = cursor.getLong(sizeIndex)
        }
      }
    }
  }

  val flasherControlCard: @Composable () -> Unit = {
    FuturisticCard(
      borderColor = NeonPurple,
      cornerSize = 12.dp
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "DIRECT PARTITION FLASHER (DD)",
            color = NeonPurple,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
          Text(
            text = "LOCAL ROOT",
            color = LaserGreen,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(LaserGreen.copy(alpha = 0.15f))
              .padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }

        Text(
          text = "Menulis file image langsung ke blok partisi HP ini tanpa kabel USB dan tanpa PC. Pastikan partisi tujuan cocok dengan isi image untuk menghindari brick.",
          color = TextSecondary,
          fontSize = 10.sp
        )

        HorizontalDivider(color = BorderGlow, modifier = Modifier.padding(vertical = 4.dp))

        // 1. Pilih File Image
        Text(
          text = "1. FILE IMAGE SUMBER (.img):",
          color = TextPrimary,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(
            modifier = Modifier
              .weight(1f)
              .height(38.dp),
            shape = RoundedCornerShape(8.dp),
            color = CyberSurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
          ) {
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = selectedImageName ?: "Pilih file .img (boot/recovery/dll)...",
                color = if (selectedImageName != null) TextPrimary else TextTertiary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }

          Button(
            onClick = { filePicker.launch(arrayOf("*/*")) },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan.copy(alpha = 0.2f), contentColor = NeonCyan),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan),
            modifier = Modifier.height(38.dp)
          ) {
            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Browse", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }

        // 2. Partisi Terpilih
        Text(
          text = "2. TARGET PARTISI BLOK:",
          color = TextPrimary,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(top = 4.dp)
        )

        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(8.dp),
          color = CyberSurfaceElevated,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonPurple.copy(alpha = 0.6f))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = selectedPartition?.name?.uppercase() ?: "BELUM DIPILIH",
                color = NeonPurple,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
              Text(
                text = selectedPartition?.blockPath ?: "Pilih dari daftar partisi",
                color = TextTertiary,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              if (selectedPartition?.description?.isNotBlank() == true) {
                Text(
                  text = selectedPartition!!.description,
                  color = TextSecondary,
                  fontSize = 9.sp
                )
              }
            }

            if (selectedPartition != null) {
              FilledTonalButton(
                onClick = {
                  selectedPartition?.let { viewModel.backupRootPartition(it) }
                },
                enabled = isRootAvailable,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = NeonCyan.copy(alpha = 0.2f), contentColor = NeonCyan),
                modifier = Modifier.height(32.dp)
              ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Dump Backup", fontSize = 9.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }

        // Tombol Flash Partisi
        Button(
          onClick = { showConfirmDialog = true },
          enabled = isRootAvailable && selectedImageUri != null && selectedPartition != null,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = NeonPurple,
            contentColor = TextPrimary,
            disabledContainerColor = CyberSurfaceElevated
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(top = 4.dp)
        ) {
          Icon(Icons.Default.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (selectedPartition != null) "FLASH PARTISI [${selectedPartition!!.name.uppercase()}] SEKARANG" else "PILIH PARTISI TERLEBIH DAHULU",
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }

  val partitionItemRow: @Composable (PartitionBlockInfo) -> Unit = { partition ->
    val isSelected = selectedPartition?.name == partition.name
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .clickable { viewModel.selectRootPartition(partition) },
      shape = RoundedCornerShape(8.dp),
      color = if (isSelected) NeonPurple.copy(alpha = 0.15f) else CyberSurface,
      border = androidx.compose.foundation.BorderStroke(
        if (isSelected) 1.dp else 0.5.dp,
        if (isSelected) NeonPurple else BorderGlow
      )
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f)
        ) {
          Icon(
            imageVector = if (partition.isCritical) Icons.Default.Warning else Icons.Default.SdStorage,
            contentDescription = null,
            tint = if (partition.isCritical) NeonOrange else NeonCyan,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = partition.name,
                color = if (isSelected) NeonPurple else TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
              if (partition.isCritical) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "CRITICAL",
                  color = NeonRed,
                  fontSize = 8.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(NeonRed.copy(alpha = 0.2f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
                )
              }
            }
            Text(
              text = partition.blockPath,
              color = TextTertiary,
              fontSize = 9.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            if (partition.description.isNotBlank()) {
              Text(
                text = partition.description,
                color = TextSecondary,
                fontSize = 9.sp
              )
            }
          }
        }

        RadioButton(
          selected = isSelected,
          onClick = { viewModel.selectRootPartition(partition) },
          colors = RadioButtonDefaults.colors(selectedColor = NeonPurple, unselectedColor = TextTertiary)
        )
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp

    if (isWide) {
      Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Column(
          modifier = Modifier
            .weight(0.46f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          flasherControlCard()
        }

        Column(
          modifier = Modifier
            .weight(0.54f)
            .fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FuturisticSectionHeader(
            title = "DAFTAR BLOK PARTISI TERDETEKSI",
            subtitle = "Pilih partisi yang ingin di-flash atau di-backup (dump)",
            icon = Icons.Default.SdStorage
          )

          if (partitions.isEmpty()) {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(8.dp),
              color = CyberSurface
            ) {
              Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = if (isRootAvailable) "Memindai partisi /dev/block..." else "Izin root diperlukan untuk memindai partisi blok.",
                  color = TextTertiary,
                  fontSize = 11.sp
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              contentPadding = PaddingValues(bottom = 16.dp)
            ) {
              items(partitions) { partition ->
                partitionItemRow(partition)
              }
            }
          }
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item { flasherControlCard() }

        item {
          FuturisticSectionHeader(
            title = "DAFTAR BLOK PARTISI TERDETEKSI",
            subtitle = "Pilih partisi yang ingin di-flash atau di-backup (dump)",
            icon = Icons.Default.SdStorage
          )
        }

        if (partitions.isEmpty()) {
          item {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(8.dp),
              color = CyberSurface
            ) {
              Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                  text = if (isRootAvailable) "Memindai partisi /dev/block..." else "Izin root diperlukan untuk memindai partisi blok.",
                  color = TextTertiary,
                  fontSize = 11.sp
                )
              }
            }
          }
        } else {
          items(partitions) { partition ->
            partitionItemRow(partition)
          }
        }
      }
    }
  }

  // Dialog Konfirmasi Keamanan Flash Partisi
  if (showConfirmDialog && selectedPartition != null && selectedImageUri != null) {
    AlertDialog(
      onDismissRequest = { showConfirmDialog = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Warning, contentDescription = null, tint = NeonRed, modifier = Modifier.size(22.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Konfirmasi Flashing Root",
            color = NeonRed,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
          )
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Anda akan menulis file image langsung ke partisi fisik HP ini:",
            color = TextPrimary,
            fontSize = 11.sp
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = CyberBackground,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text("Target Partisi: ${selectedPartition!!.name}", color = NeonPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
              Text("Block: ${selectedPartition!!.blockPath}", color = TextSecondary, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
              Text("File: $selectedImageName", color = NeonCyan, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
          }
          Text(
            text = "Peringatan: Menulis image yang salah ke partisi sistem dapat menyebabkan perangkat mengalami bootloop atau brick permanen. Lanjutkan hanya jika Anda yakin image sesuai.",
            color = NeonOrange,
            fontSize = 9.5.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showConfirmDialog = false
            selectedImageUri?.let { uri ->
              viewModel.flashRootPartition(uri)
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text("Ya, Tulis Partisi", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showConfirmDialog = false }) {
          Text("Batal")
        }
      },
      containerColor = CyberSurface
    )
  }
}

/**
 * Sub-view: Root Tweaks & Hardware Info
 */
@Composable
private fun RootTweaksView(viewModel: MainViewModel) {
  val isRootAvailable by viewModel.isRootAvailable.collectAsState()
  val rootType by viewModel.rootType.collectAsState()
  val selinuxStatus by viewModel.selinuxStatus.collectAsState()

  val kernelInfoCard: @Composable () -> Unit = {
    FuturisticCard(borderColor = NeonCyan, cornerSize = 12.dp) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "SISTEM SUPERUSER & KERNEL",
          color = NeonCyan,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        Text("Root Engine: $rootType", color = TextPrimary, fontSize = 11.sp)
        Text(
          "SELinux Status: $selinuxStatus",
          color = if (selinuxStatus.contains("Permissive", true)) NeonOrange else LaserGreen,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold
        )
        Text(
          "Kernel: ${System.getProperty("os.version") ?: "Linux"}",
          color = TextSecondary,
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace
        )
      }
    }
  }

  val tweakRow: @Composable (RootTweakType) -> Unit = { tweak ->
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(8.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            text = tweak.title,
            color = TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = tweak.description,
            color = TextSecondary,
            fontSize = 9.5.sp
          )
        }

        Button(
          onClick = { viewModel.applyRootTweak(tweak) },
          enabled = isRootAvailable,
          shape = RoundedCornerShape(6.dp),
          colors = ButtonDefaults.buttonColors(containerColor = NeonPurple.copy(alpha = 0.2f), contentColor = NeonPurple),
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonPurple),
          modifier = Modifier.heightIn(min = 34.dp)
        ) {
          Text("Terapkan", fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp

    if (isWide) {
      Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Column(
          modifier = Modifier
            .weight(0.36f)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          kernelInfoCard()
        }

        Column(
          modifier = Modifier
            .weight(0.64f)
            .fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FuturisticSectionHeader(
            title = "QUICK SYSTEM TWEAKS",
            subtitle = "Tweak performa, display, dan status SELinux instan"
          )

          LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
          ) {
            items(RootTweakType.values()) { tweak ->
              tweakRow(tweak)
            }
          }
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item { kernelInfoCard() }

        item {
          FuturisticSectionHeader(
            title = "QUICK SYSTEM TWEAKS",
            subtitle = "Tweak performa, display, dan status SELinux instan"
          )
        }

        items(RootTweakType.values()) { tweak ->
          tweakRow(tweak)
        }
      }
    }
  }
}

/**
 * Sub-view: Root Superuser Terminal with IME padding fix, keyboard dismissal,
 * real-time streaming, and persistent JSON log viewer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RootTerminalView(viewModel: MainViewModel) {
  val history by viewModel.rootTerminalHistory.collectAsState()
  val persistentLogs by viewModel.persistentLogs.collectAsState()
  var commandText by remember { mutableStateOf("") }
  var showLogViewerDialog by remember { mutableStateOf(false) }

  val isImeVisible = WindowInsets.isImeVisible
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val listState = rememberLazyListState()

  // Auto-scroll when new output or command arrives
  LaunchedEffect(history.size) {
    if (history.isNotEmpty()) {
      listState.animateScrollToItem(history.size - 1)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .imePadding()
      .clip(RoundedCornerShape(10.dp))
      .background(TerminalBackground)
      .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
      .padding(8.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "ROOT SHELL (#)",
          color = NeonPurple,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "• Streaming Real-Time",
          color = NeonGreen,
          fontSize = 8.5.sp,
          fontFamily = FontFamily.Monospace
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        // Help Guide Button
        Surface(
          onClick = { viewModel.executeRootTerminal("help") },
          shape = RoundedCornerShape(4.dp),
          color = NeonCyan.copy(alpha = 0.2f),
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan)
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(Icons.Default.HelpOutline, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = "HELP",
              color = NeonCyan,
              fontSize = 8.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Persistent Log Viewer Button (JSON logs)
        Surface(
          onClick = { showLogViewerDialog = true },
          shape = RoundedCornerShape(4.dp),
          color = NeonPurple.copy(alpha = 0.2f),
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonPurple)
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(Icons.Default.HistoryEdu, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = "LOGS (${persistentLogs.size})",
              color = NeonPurple,
              fontSize = 8.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace
            )
          }
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
          onClick = { viewModel.runDiagnostics() },
          modifier = Modifier.size(24.dp)
        ) {
          Icon(Icons.Default.Troubleshoot, contentDescription = "Diagnostik", tint = NeonPurple, modifier = Modifier.size(15.dp))
        }

        IconButton(
          onClick = { viewModel.clearRootTerminal() },
          modifier = Modifier.size(24.dp)
        ) {
          Icon(Icons.Default.ClearAll, contentDescription = "Clear", tint = TextTertiary, modifier = Modifier.size(14.dp))
        }
      }
    }

    // Quick Command Presets (hide when keyboard is open to maximize terminal viewing area)
    AnimatedVisibility(visible = !isImeVisible) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        val presets = listOf("help", "id", "whoami", "getenforce", "df -h", "ls -l /sdcard")
        presets.forEach { cmd ->
          Surface(
            onClick = { viewModel.executeRootTerminal(cmd) },
            shape = RoundedCornerShape(4.dp),
            color = if (cmd == "help") NeonCyan.copy(alpha = 0.15f) else CyberSurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, if (cmd == "help") NeonCyan else BorderGlow.copy(alpha = 0.5f))
          ) {
            Text(
              text = cmd,
              color = if (cmd == "help") NeonCyan else TextPrimary,
              fontSize = 8.5.sp,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
            )
          }
        }
      }
    }

    HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))

    LazyColumn(
      state = listState,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
    ) {
      items(history) { line ->
        Text(
          text = line,
          color = if (line.startsWith("#")) NeonPurple else if (line.contains("Error", true) || line.contains("[STDERR]")) NeonRed else TerminalText,
          fontSize = 10.sp,
          fontFamily = FontFamily.Monospace
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 4.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text("# ", color = NeonPurple, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
      OutlinedTextField(
        value = commandText,
        onValueChange = { commandText = it },
        placeholder = { Text("Ketik perintah root...", color = TextTertiary, fontSize = 10.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = {
          if (commandText.isNotBlank()) {
            viewModel.executeRootTerminal(commandText)
            commandText = ""
          }
        }),
        modifier = Modifier.weight(1f),
        colors = OutlinedTextFieldDefaults.colors(
          focusedTextColor = TextPrimary,
          unfocusedTextColor = TextPrimary,
          focusedBorderColor = NeonPurple,
          unfocusedBorderColor = BorderGlow
        )
      )

      if (isImeVisible) {
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(
          onClick = {
            focusManager.clearFocus()
            keyboardController?.hide()
          },
          modifier = Modifier.size(34.dp)
        ) {
          Icon(Icons.Default.KeyboardHide, contentDescription = "Tutup Keyboard", tint = TextTertiary, modifier = Modifier.size(16.dp))
        }
      }

      Spacer(modifier = Modifier.width(6.dp))
      IconButton(
        onClick = {
          if (commandText.isNotBlank()) {
            viewModel.executeRootTerminal(commandText)
            commandText = ""
          }
        },
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(NeonPurple.copy(alpha = 0.2f))
          .border(0.5.dp, NeonPurple, RoundedCornerShape(8.dp))
      ) {
        Icon(Icons.Default.Send, contentDescription = "Kirim", tint = NeonPurple, modifier = Modifier.size(16.dp))
      }
    }
  }

  // Persistent Log Viewer Dialog (JSON storage)
  if (showLogViewerDialog) {
    PersistentLogViewerDialog(
      records = persistentLogs,
      fileSizeFormatted = viewModel.getPersistentLogFileSize(),
      onDismiss = { showLogViewerDialog = false },
      onRerunCommand = { cmd ->
        viewModel.executeRootTerminal(cmd)
      },
      onClearHistory = {
        viewModel.clearPersistentLogs()
      },
      onExportJson = {
        viewModel.exportPersistentLogsJson()
      }
    )
  }
}
