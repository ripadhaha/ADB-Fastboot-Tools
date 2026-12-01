package com.example.ui.screens

import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionMode
import com.example.model.FlashExecutionMode
import com.example.model.FlashOptions
import com.example.model.FlashSlot
import com.example.model.PartitionType
import com.example.model.TargetDevice
import com.example.ui.components.FuturisticCard
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

@Composable
fun FlashScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current

  val device by viewModel.device.collectAsState()
  val selectedImageName by viewModel.selectedImageName.collectAsState()
  val selectedImageSize by viewModel.selectedImageSize.collectAsState()
  val selectedImageUri by viewModel.selectedImageUri.collectAsState()
  val selectedPartition by viewModel.selectedPartition.collectAsState()
  val customPartition by viewModel.customPartition.collectAsState()
  val selectedSlot by viewModel.selectedSlot.collectAsState()
  val flashOptions by viewModel.flashOptions.collectAsState()
  val flashExecutionMode by viewModel.flashExecutionMode.collectAsState()
  val showUnlockDialog by viewModel.showUnlockDialog.collectAsState()
  val showRomArchiveDialog by viewModel.showRomArchiveDialog.collectAsState()
  val targetDeviceSpecs by viewModel.targetDeviceSpecs.collectAsState()

  // SAF File Picker (.img / .bin)
  val filePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = "partition.img"
      var size = 64L * 1024 * 1024
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: displayName
          if (sizeIndex != -1) size = cursor.getLong(sizeIndex).coerceAtLeast(1024)
        }
      }
      viewModel.setImageFile(uri, displayName, size)
    }
  }

  // SAF ROM Archive Picker (.zip, .7z, .tgz, .tar)
  val archivePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = "rom_package.zip"
      var size = 0L
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: displayName
          if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
        }
      }
      viewModel.selectRomArchive(uri, displayName, size)
    }
  }

  // SAF ROM Extracted Folder Picker
  val folderPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri: Uri? ->
    uri?.let {
      viewModel.selectRomExtractedFolder(it)
    }
  }

  // Confirmation dialog for Bootloader Unlock
  if (showUnlockDialog) {
    AlertDialog(
      onDismissRequest = { viewModel.setShowUnlockDialog(false) },
      containerColor = CyberSurface,
      title = {
        Text(tr("Konfirmasi Unlock Bootloader", "Confirm Bootloader Unlock"), color = NeonRed, fontWeight = FontWeight.Bold)
      },
      text = {
        Text(
          tr(
            "Membuka bootloader (flashing unlock) akan menghapus data pada HP target (factory reset) dan memungkinkan pemasangan custom ROM/root. Lanjutkan?",
            "Unlocking the bootloader (flashing unlock) will wipe data on the target device (factory reset) and allow custom ROM/root installation. Continue?"
          ),
          color = TextPrimary,
          fontSize = 13.sp
        )
      },
      confirmButton = {
        Button(
          onClick = { viewModel.unlockBootloader() },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text(tr("Ya, Buka Bootloader", "Yes, Unlock Bootloader"), color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { viewModel.setShowUnlockDialog(false) }) {
          Text(tr("Batal", "Cancel"), color = TextSecondary)
        }
      }
    )
  }

  // Custom ROM Archive Flash Dialog Modal
  if (showRomArchiveDialog) {
    RomArchiveDialog(
      viewModel = viewModel,
      onDismiss = { viewModel.closeRomArchiveDialog() }
    )
  }

  val isTargetConnected = device.mode == ConnectionMode.ADB_USB ||
    device.mode == ConnectionMode.ADB_WIFI ||
    device.mode == ConnectionMode.FASTBOOT_USB

  BoxWithConstraints(
    modifier = modifier.fillMaxSize()
  ) {
    val isWide = maxWidth >= 600.dp

    if (isWide) {
      // -------------------------------------------------------------
      // TABLET / LANDSCAPE MODE: Top Auto-Target Details + Clean 2-Column Workstation
      // -------------------------------------------------------------
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 1280.dp)
            .padding(horizontal = 16.dp)
        ) {
          AnimatedVisibility(
            visible = isTargetConnected,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
          ) {
            TargetDeviceDetailsCard(
              specs = targetDeviceSpecs,
              onRefresh = { viewModel.refreshTargetDeviceSpecs() },
              initialExpanded = false,
              autoCollapseKey = "${device.mode.name}|${device.serial}",
              maxExpandedHeight = 320.dp,
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 6.dp)
            )
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
          ) {
            // Left Column: Menu Flasher & Kernel Flasher (auto-hidden before/after use)
            LazyColumn(
              modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight(),
              verticalArrangement = Arrangement.spacedBy(12.dp),
              contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
            ) {
              item {
                UnifiedFlasherCard(
                  viewModel = viewModel,
                  device = device,
                  selectedImageUri = selectedImageUri,
                  selectedImageName = selectedImageName,
                  selectedImageSize = selectedImageSize,
                  selectedPartition = selectedPartition,
                  customPartition = customPartition,
                  selectedSlot = selectedSlot,
                  flashOptions = flashOptions,
                  flashExecutionMode = flashExecutionMode,
                  onPickImageFile = { filePicker.launch(arrayOf("*/*")) },
                  onPickRomArchive = { archivePicker.launch(arrayOf("*/*")) },
                  onPickRomFolder = { folderPicker.launch(null) }
                )
              }
              item {
                KernelFlasherCard(viewModel = viewModel)
              }
            }

            // Right Column: Tindakan Cepat Fastboot (auto-hidden before/after use)
            LazyColumn(
              modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
              verticalArrangement = Arrangement.spacedBy(12.dp),
              contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
            ) {
              item {
                QuickFastbootActionSection(
                  onReboot = { viewModel.rebootFastbootTarget(it) },
                  onGetVars = { viewModel.executeFastbootCommand("fastboot getvar all") }
                )
              }
            }
          }
        }
      }
    } else {
      // -------------------------------------------------------------
      // PORTRAIT MODE: Top Auto-Target Details + Compact Auto-Collapsible Accordion List
      // -------------------------------------------------------------
      Column(
        modifier = Modifier.fillMaxSize()
      ) {
        AnimatedVisibility(
          visible = isTargetConnected,
          enter = expandVertically() + fadeIn(),
          exit = shrinkVertically() + fadeOut()
        ) {
          TargetDeviceDetailsCard(
            specs = targetDeviceSpecs,
            onRefresh = { viewModel.refreshTargetDeviceSpecs() },
            initialExpanded = false,
            autoCollapseKey = "${device.mode.name}|${device.serial}",
            maxExpandedHeight = 360.dp,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
          )
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(top = 8.dp, bottom = 95.dp)
        ) {
          item {
            UnifiedFlasherCard(
              viewModel = viewModel,
              device = device,
              selectedImageUri = selectedImageUri,
              selectedImageName = selectedImageName,
              selectedImageSize = selectedImageSize,
              selectedPartition = selectedPartition,
              customPartition = customPartition,
              selectedSlot = selectedSlot,
              flashOptions = flashOptions,
              flashExecutionMode = flashExecutionMode,
              onPickImageFile = { filePicker.launch(arrayOf("*/*")) },
              onPickRomArchive = { archivePicker.launch(arrayOf("*/*")) },
              onPickRomFolder = { folderPicker.launch(null) }
            )
          }
          item {
            KernelFlasherCard(viewModel = viewModel)
          }
          item {
            QuickFastbootActionSection(
              onReboot = { viewModel.rebootFastbootTarget(it) },
              onGetVars = { viewModel.executeFastbootCommand("fastboot getvar all") }
            )
          }
        }
      }
    }
  }
}

/**
 * Sub-modes for the Unified Flasher Menu
 */
private enum class FlasherModeTab(val title: String, val icon: ImageVector) {
  PARTITION("Flash Partisi (.img)", Icons.Default.Bolt),
  CUSTOM_ROM("Paket Custom ROM (.zip)", Icons.Default.Android)
}

/**
 * Unified Flasher Menu Card
 * Consolidates Manual Partition Flashing (.img/.bin) and Custom Fastboot ROM packages (.zip/folder)
 * into a single unified, clean, and intuitive component.
 */
@Composable
private fun UnifiedFlasherCard(
  viewModel: MainViewModel,
  device: TargetDevice,
  selectedImageUri: Uri?,
  selectedImageName: String?,
  selectedImageSize: Long,
  selectedPartition: PartitionType,
  customPartition: String,
  selectedSlot: FlashSlot,
  flashOptions: FlashOptions,
  flashExecutionMode: FlashExecutionMode,
  onPickImageFile: () -> Unit,
  onPickRomArchive: () -> Unit,
  onPickRomFolder: () -> Unit,
  modifier: Modifier = Modifier
) {
  var isExpanded by remember { mutableStateOf(false) }
  val chevronRotation by animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "flasher_card_chevron")
  var activeTab by remember { mutableStateOf(FlasherModeTab.PARTITION) }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.85f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header with expand/collapse
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .clickable { isExpanded = !isExpanded }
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
              .background(NeonCyanDark.copy(alpha = 0.25f))
              .border(0.5.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Bolt,
              contentDescription = null,
              tint = NeonCyan,
              modifier = Modifier.size(24.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = "Menu Flasher",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
              )
              Spacer(modifier = Modifier.width(8.dp))
              Surface(
                color = NeonCyan.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan.copy(alpha = 0.4f))
              ) {
                Text(
                  text = "FASTBOOT",
                  color = NeonCyan,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Black,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Partisi Manual (.img) & Paket Custom ROM (.zip)",
              color = TextSecondary,
              fontSize = 11.5.sp
            )
          }
        }

        IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(32.dp)) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = TextPrimary,
            modifier = Modifier.rotate(chevronRotation)
          )
        }
      }

      // Body (Expanded)
      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          // Sub-mode Switcher Pills
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CyberSurfaceElevated)
              .border(0.5.dp, BorderGlow, RoundedCornerShape(10.dp))
              .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            FlasherModeTab.values().forEach { tab ->
              val isSelected = activeTab == tab
              Box(
                modifier = Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (isSelected) NeonCyan.copy(alpha = 0.22f) else Color.Transparent)
                  .border(1.dp, if (isSelected) NeonCyan else Color.Transparent, RoundedCornerShape(8.dp))
                  .clickable { activeTab = tab }
                  .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.Center
                ) {
                  Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (isSelected) NeonCyan else TextSecondary,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = tab.title,
                    color = if (isSelected) NeonCyan else TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                  )
                }
              }
            }
          }

          // Content according to selected tab
          when (activeTab) {
            FlasherModeTab.PARTITION -> {
              // 1. File Selection & Mode (Flash vs Boot)
              FileSelectionAndModeCard(
                selectedImageUri = selectedImageUri,
                selectedImageName = selectedImageName,
                selectedImageSize = selectedImageSize,
                flashExecutionMode = flashExecutionMode,
                onPickFile = onPickImageFile,
                onSetMode = { viewModel.setFlashExecutionMode(it) }
              )

              // 2. Partition Selection & Slot
              if (flashExecutionMode == FlashExecutionMode.FLASH) {
                PartitionSelectionCard(
                  selectedPartition = selectedPartition,
                  customPartition = customPartition,
                  onSelectPartition = { viewModel.setPartition(it) },
                  onSetCustomPartition = { viewModel.setCustomPartition(it) }
                )

                SlotAndOptionsCard(
                  device = device,
                  selectedSlot = selectedSlot,
                  flashOptions = flashOptions,
                  onSelectSlot = { viewModel.setSlot(it) },
                  onUpdateOptions = { viewModel.updateFlashOptions(it) }
                )
              }

              // 3. Execution CTA Button (auto-collapses after triggering flash)
              FlashExecutionCtaCard(
                flashExecutionMode = flashExecutionMode,
                selectedImageName = selectedImageName,
                selectedPartition = selectedPartition,
                customPartition = customPartition,
                onStartFlash = {
                  viewModel.startFlashing()
                  isExpanded = false
                }
              )
            }

            FlasherModeTab.CUSTOM_ROM -> {
              Text(
                text = "Flash paket ROM utuh (MIUI, HyperOS, Custom AOSP, Stock) yang berisi script flash fastboot lengkap:",
                color = TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
              )

              // Option 1: Select ROM Archive (auto-collapses after picking)
              RomOptionItem(
                title = "Pilih Arsip ROM (.zip, .7z, .tgz, .tar)",
                subtitle = "Auto-ekstrak & jalankan script flash fastboot ke semua partisi",
                icon = Icons.Default.FileDownload,
                iconTint = NeonGreen,
                onClick = {
                  onPickRomArchive()
                  isExpanded = false
                }
              )

              // Option 2: Select Extracted Folder (auto-collapses after picking)
              RomOptionItem(
                title = "Pilih Folder ROM Hasil Ekstrak",
                subtitle = "Pilih folder ROM yang sudah diekstrak untuk menjalankan flash_all",
                icon = Icons.Default.Folder,
                iconTint = NeonCyan,
                onClick = {
                  onPickRomFolder()
                  isExpanded = false
                }
              )

              Surface(
                shape = RoundedCornerShape(8.dp),
                color = CyberSurfaceElevated.copy(alpha = 0.6f),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.Top
                ) {
                  Icon(Icons.Default.Info, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "Perangkat target harus dalam mode Fastboot dan bootloader sudah terbuka (Unlocked). Script akan mem-flash partisi seperti boot, dtbo, vbmeta, super/system, dan vendor.",
                    color = TextTertiary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun FileSelectionAndModeCard(
  selectedImageUri: Uri?,
  selectedImageName: String?,
  selectedImageSize: Long,
  flashExecutionMode: FlashExecutionMode,
  onPickFile: () -> Unit,
  onSetMode: (FlashExecutionMode) -> Unit
) {
  FuturisticCard(glowColor = NeonCyan) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      // File Picker Button & Selected Info
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(CyberSurfaceElevated)
          .border(1.dp, if (selectedImageUri != null) NeonCyan else BorderGlow, RoundedCornerShape(12.dp))
          .clickable(onClick = onPickFile)
          .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(
          imageVector = if (selectedImageUri != null) Icons.Default.CheckCircle else Icons.Default.FolderOpen,
          contentDescription = null,
          tint = if (selectedImageUri != null) NeonGreen else NeonCyan,
          modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = selectedImageName ?: "Ketuk untuk memilih file partisi (.img)",
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = if (selectedImageUri != null) "Ukuran: ${selectedImageSize / (1024 * 1024)} MB - Siap Flash" else "Mendukung boot.img, recovery.img, vbmeta, super, dll.",
            color = if (selectedImageUri != null) NeonGreen else TextSecondary,
            fontSize = 11.sp
          )
        }
        Icon(Icons.Default.UploadFile, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
      }

      // Execution Mode Selector (Flash vs Fastboot Boot)
      Text("Mode Eksekusi Fastboot:", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(CyberSurfaceElevated)
          .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        listOf(
          FlashExecutionMode.FLASH to "Flash Permanen",
          FlashExecutionMode.BOOT to "Fastboot Boot (RAM)"
        ).forEach { (mode, label) ->
          val isSel = flashExecutionMode == mode
          Box(
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSel) NeonCyan.copy(alpha = 0.25f) else Color.Transparent)
              .border(1.dp, if (isSel) NeonCyan else Color.Transparent, RoundedCornerShape(8.dp))
              .clickable { onSetMode(mode) }
              .padding(vertical = 7.dp),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = label,
              color = if (isSel) NeonCyan else TextSecondary,
              fontSize = 11.sp,
              fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
            )
          }
        }
      }

      if (flashExecutionMode == FlashExecutionMode.BOOT) {
        Text(
          text = "ℹ️ 'fastboot boot' mengirim image ke RAM HP tanpa mengubah partisi internal (aman untuk tes recovery).",
          color = NeonGreen,
          fontSize = 10.sp,
          lineHeight = 14.sp
        )
      }
    }
  }
}

@Composable
private fun PartitionSelectionCard(
  selectedPartition: PartitionType,
  customPartition: String,
  onSelectPartition: (PartitionType) -> Unit,
  onSetCustomPartition: (String) -> Unit
) {
  FuturisticCard(glowColor = NeonPurple) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("Pilih Partisi Target:", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
      val popularPartitions = listOf(
        PartitionType.BOOT,
        PartitionType.RECOVERY,
        PartitionType.INIT_BOOT,
        PartitionType.VENDOR_BOOT,
        PartitionType.VBMETA,
        PartitionType.DTBO,
        PartitionType.SYSTEM,
        PartitionType.CUSTOM
      )

      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(popularPartitions) { p ->
          val isSelected = selectedPartition == p
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSelected) NeonCyan.copy(alpha = 0.25f) else CyberSurfaceElevated)
              .border(1.dp, if (isSelected) NeonCyan else BorderGlow, RoundedCornerShape(8.dp))
              .clickable { onSelectPartition(p) }
              .padding(horizontal = 10.dp, vertical = 6.dp)
          ) {
            Text(
              text = p.name,
              color = if (isSelected) NeonCyan else TextSecondary,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }

      if (selectedPartition == PartitionType.CUSTOM) {
        OutlinedTextField(
          value = customPartition,
          onValueChange = onSetCustomPartition,
          label = { Text("Nama Partisi Kustom (misal: modem, abl)") },
          modifier = Modifier.fillMaxWidth(),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = BorderGlow,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
          ),
          singleLine = true
        )
      }
    }
  }
}

@Composable
private fun SlotAndOptionsCard(
  device: TargetDevice,
  selectedSlot: FlashSlot,
  flashOptions: FlashOptions,
  onSelectSlot: (FlashSlot) -> Unit,
  onUpdateOptions: (FlashOptions) -> Unit
) {
  FuturisticCard(glowColor = BorderGlow) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      // Slot Selection
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Slot Target:", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(
            FlashSlot.ACTIVE to "Aktif (${device.currentSlot.uppercase()})",
            FlashSlot.SLOT_A to "Slot A",
            FlashSlot.SLOT_B to "Slot B"
          ).forEach { (slot, label) ->
            val isSel = selectedSlot == slot
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isSel) NeonCyan.copy(alpha = 0.2f) else CyberSurfaceElevated)
                .border(1.dp, if (isSel) NeonCyan else BorderGlow, RoundedCornerShape(6.dp))
                .clickable { onSelectSlot(slot) }
                .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
              Text(
                text = label,
                color = if (isSel) NeonCyan else TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
              )
            }
          }
        }
      }

      Divider(color = BorderGlow.copy(alpha = 0.4f))

      // Options (Erase before flash, etc.)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Erase Partisi Sebelum Flash", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
          Text("Jalankan 'fastboot erase <partition>' dahulu", color = TextSecondary, fontSize = 10.sp)
        }
        Switch(
          checked = flashOptions.eraseBeforeFlash,
          onCheckedChange = { onUpdateOptions(flashOptions.copy(eraseBeforeFlash = it)) },
          colors = SwitchDefaults.colors(
            checkedThumbColor = NeonCyan,
            checkedTrackColor = NeonCyanDark
          )
        )
      }
    }
  }
}

@Composable
private fun FlashExecutionCtaCard(
  flashExecutionMode: FlashExecutionMode,
  selectedImageName: String?,
  selectedPartition: PartitionType,
  customPartition: String,
  onStartFlash: () -> Unit
) {
  val targetName = if (selectedPartition == PartitionType.CUSTOM) customPartition.ifBlank { "custom" } else selectedPartition.name
  val btnText = if (flashExecutionMode == FlashExecutionMode.BOOT) {
    "⚡ BOOT KE RAM DENGAN FASTBOOT"
  } else {
    "⚡ FLASH FILE KE PARTISI $targetName"
  }

  Button(
    onClick = onStartFlash,
    enabled = selectedImageName != null,
    modifier = Modifier
      .fillMaxWidth()
      .height(50.dp),
    shape = RoundedCornerShape(12.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = if (flashExecutionMode == FlashExecutionMode.BOOT) NeonGreenDark else NeonPurpleDark
    )
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = if (flashExecutionMode == FlashExecutionMode.BOOT) Icons.Default.PlayArrow else Icons.Default.Bolt,
        contentDescription = null,
        tint = Color.White
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = btnText,
        fontWeight = FontWeight.Black,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp,
        fontFamily = FontFamily.Monospace
      )
    }
  }
}

@Composable
private fun QuickFastbootActionSection(
  onReboot: (String) -> Unit,
  onGetVars: () -> Unit
) {
  var isExpanded by remember { mutableStateOf(false) }
  var showEdlConfirmDialog by remember { mutableStateOf(false) }

  val chevronRotation by animateFloatAsState(
    targetValue = if (isExpanded) 180f else 0f,
    label = "quick_fb_chevron"
  )

  if (showEdlConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showEdlConfirmDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      icon = {
        Icon(
          imageVector = Icons.Default.Memory,
          contentDescription = null,
          tint = NeonRed,
          modifier = Modifier.size(32.dp)
        )
      },
      title = {
        Text(
          text = tr("Konfirmasi Reboot EDL (9008)", "Confirm Reboot EDL (9008)"),
          color = TextPrimary,
          fontWeight = FontWeight.Bold,
          fontSize = 17.sp
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = tr(
              "HP target akan masuk ke mode Qualcomm Emergency Download (EDL 9008). Layar perangkat akan tampak gelap/mati total selama berada di mode EDL. Untuk keluar, tahan tombol Power 10-15 detik.",
              "The target device will enter Qualcomm Emergency Download (EDL 9008) mode. The screen will appear black while in EDL mode. Hold Power for 10-15 seconds to exit."
            ),
            color = TextSecondary,
            fontSize = 12.5.sp,
            lineHeight = 18.sp
          )
          Surface(
            color = CyberSurfaceElevated,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = "fastboot oem edl / reboot-edl",
              color = NeonYellow,
              fontSize = 11.sp,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.padding(10.dp)
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showEdlConfirmDialog = false
            isExpanded = false
            onReboot("edl")
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.testTag("confirm_fb_reboot_edl_btn")
        ) {
          Text(tr("Reboot ke EDL", "Reboot to EDL"), color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showEdlConfirmDialog = false }) {
          Text(tr("Batal", "Cancel"), color = TextSecondary)
        }
      }
    )
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonYellow.copy(alpha = 0.75f)),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Accordion Header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .clickable { isExpanded = !isExpanded }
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
              .background(NeonYellow.copy(alpha = 0.16f))
              .border(0.5.dp, NeonYellow.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.FlashOn,
              contentDescription = null,
              tint = NeonYellow,
              modifier = Modifier.size(22.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Text(
              text = tr("Tindakan Cepat Fastboot", "Fastboot Quick Actions"),
              color = TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = tr(
                "Reboot System, Bootloader, Recovery, FastbootD, EDL, Get Vars",
                "Reboot System, Bootloader, Recovery, FastbootD, EDL, Get Vars"
              ),
              color = TextSecondary,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(32.dp)) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = TextPrimary,
            modifier = Modifier.rotate(chevronRotation)
          )
        }
      }

      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_reboot_system"),
              title = "Reboot System",
              icon = Icons.Default.RestartAlt,
              color = NeonGreen
            ) {
              onReboot("")
              isExpanded = false
            }

            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_reboot_bootloader"),
              title = "Reboot Bootloader",
              icon = Icons.Default.Bolt,
              color = NeonYellow
            ) {
              onReboot("bootloader")
              isExpanded = false
            }

            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_reboot_recovery"),
              title = "Reboot Recovery",
              icon = Icons.Default.Healing,
              color = NeonCyan
            ) {
              onReboot("recovery")
              isExpanded = false
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_reboot_fastbootd"),
              title = "Reboot FastbootD",
              icon = Icons.Default.DeveloperMode,
              color = LaserGreen
            ) {
              onReboot("fastboot")
              isExpanded = false
            }

            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_reboot_edl"),
              title = "Reboot EDL",
              icon = Icons.Default.Memory,
              color = NeonRed
            ) {
              showEdlConfirmDialog = true
            }

            FastbootActionButton(
              modifier = Modifier
                .weight(1f)
                .testTag("fb_quick_get_vars"),
              title = "Get Variables",
              icon = Icons.Default.Info,
              color = NeonPurple
            ) {
              onGetVars()
              isExpanded = false
            }
          }
        }
      }
    }
  }
}

@Composable
private fun FastbootActionButton(
  modifier: Modifier = Modifier,
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  color: Color,
  onClick: () -> Unit
) {
  Box(
    modifier = modifier
      .heightIn(min = 54.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp, horizontal = 6.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(icon, contentDescription = title, tint = color, modifier = Modifier.size(19.dp))
      Text(
        text = title,
        color = TextPrimary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}
