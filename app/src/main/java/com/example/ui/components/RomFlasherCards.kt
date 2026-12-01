package com.example.ui.components

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

/**
 * Flash Custom & Fastboot ROM Card (Matching Screenshot 1)
 */
@Composable
fun FlashCustomRomCard(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  var isExpanded by remember { mutableStateOf(true) }
  val chevronRotation by animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "rom_card_chevron")

  // SAF ROM Archive Picker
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

  // SAF Folder Picker
  val folderPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree()
  ) { uri: Uri? ->
    uri?.let {
      viewModel.selectRomExtractedFolder(uri)
    }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonGreen.copy(alpha = 0.8f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header Row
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
          // Green rounded icon box with Android icon
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(NeonGreenDark.copy(alpha = 0.25f))
              .border(0.5.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Android,
              contentDescription = null,
              tint = NeonGreen,
              modifier = Modifier.size(24.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Text(
              text = "Flash Custom & Fastboot ROM",
              color = TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "MIUI | HyperOS | Stock | Custom",
              color = TextSecondary,
              fontSize = 11.5.sp
            )
          }
        }

        IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(32.dp)) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = TextPrimary,
            modifier = Modifier.rotate(chevronRotation)
          )
        }
      }

      // Body (Expanded)
      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          // Item 1: Select ROM Archive
          RomOptionItem(
            title = "Select ROM Archive (.zip, .7z, .tgz, .tar)",
            subtitle = "Auto-extract + detect flash script, then flash every partition",
            icon = Icons.Default.FileDownload,
            iconTint = NeonGreen,
            onClick = {
              archivePicker.launch(arrayOf("*/*"))
            }
          )

          // Item 2: Select ROM Extracted Folder
          RomOptionItem(
            title = "Select ROM Extracted Folder",
            subtitle = "ROM already uncompressed? Pick its folder to run the script",
            icon = Icons.Default.Folder,
            iconTint = NeonCyan,
            onClick = {
              folderPicker.launch(null)
            }
          )
        }
      }
    }
  }
}

@Composable
fun RomOptionItem(
  title: String,
  subtitle: String,
  icon: ImageVector,
  iconTint: Color,
  onClick: () -> Unit
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(10.dp),
    color = CyberSurfaceElevated.copy(alpha = 0.7f),
    border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.7f)),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(36.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(iconTint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = iconTint,
          modifier = Modifier.size(20.dp)
        )
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          color = TextPrimary,
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          color = TextTertiary,
          fontSize = 10.5.sp
        )
      }
    }
  }
}

/**
 * Root Device Card (Matching Screenshot 2, Card 1)
 */
@Composable
fun RootDeviceCard(
  viewModel: MainViewModel,
  initialExpanded: Boolean = true,
  modifier: Modifier = Modifier
) {
  var isExpanded by remember(initialExpanded) { mutableStateOf(initialExpanded) }
  val chevronRotation by animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "root_card_chevron")

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonGreen.copy(alpha = 0.8f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header Row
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
          // Green rounded icon box with Shield icon
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(NeonGreenDark.copy(alpha = 0.25f))
              .border(0.5.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Security,
              contentDescription = null,
              tint = NeonGreen,
              modifier = Modifier.size(22.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Text(
              text = "Root Device",
              color = TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "KernelSU / Magisk - guided auto rooting",
              color = TextSecondary,
              fontSize = 11.5.sp
            )
          }
        }

        IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(32.dp)) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = TextPrimary,
            modifier = Modifier.rotate(chevronRotation)
          )
        }
      }

      // Body (Expanded)
      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Pick KernelSU / Magisk (or 'My Own Root File' to use your own root APK) - the wizard installs it, walks you through the patch steps, and flashes the patched init_boot to both slots.",
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
          )

          // Vibrant Green Button: OPEN ROOT WIZARD
          Button(
            onClick = { viewModel.openRootWizard() },
            colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(44.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Security,
              contentDescription = null,
              tint = Color.Black,
              modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "OPEN ROOT WIZARD",
              color = Color.Black,
              fontSize = 12.sp,
              fontWeight = FontWeight.Black,
              fontFamily = FontFamily.Monospace
            )
          }
        }
      }
    }
  }
}

/**
 * Kernel Flasher Card (Matching Screenshot 2, Card 2)
 */
@Composable
fun KernelFlasherCard(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  var isExpanded by remember { mutableStateOf(false) }
  val chevronRotation by animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "kernel_card_chevron")

  // SAF Kernel Zip Picker
  val kernelPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = "kernel.zip"
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex != -1) {
          displayName = cursor.getString(nameIndex) ?: displayName
        }
      }
      viewModel.flashKernelFile(uri, displayName)
      isExpanded = false
    }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonPurple.copy(alpha = 0.8f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header Row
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
          // Purple/Blue rounded icon box with Chip icon
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(NeonPurple.copy(alpha = 0.2f))
              .border(0.5.dp, NeonPurple.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Memory,
              contentDescription = null,
              tint = NeonPurple,
              modifier = Modifier.size(22.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Text(
              text = "Kernel Flasher",
              color = TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Backup / restore kernel - flash a kernel .zip",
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Kelola kernel kustom pada perangkat target: backup kernel aktif (boot.img), restore backup sebelumnya, atau flash modul AnyKernel3 .zip langsung.",
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            // Backup Kernel Button
            Button(
              onClick = {
                viewModel.backupCurrentKernel()
                isExpanded = false
              },
              colors = ButtonDefaults.buttonColors(containerColor = CyberSurfaceElevated),
              border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan.copy(alpha = 0.7f)),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Default.Backup, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Backup Kernel", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            // Flash Kernel Zip Button
            Button(
              onClick = { kernelPicker.launch(arrayOf("*/*")) },
              colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Default.FlashOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Flash Kernel Zip", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

/**
 * File Manager Card (Matching Screenshot 2, Card 3)
 */
@Composable
fun FileManagerToolkitCard(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  var isExpanded by remember { mutableStateOf(true) }
  val chevronRotation by animateFloatAsState(targetValue = if (isExpanded) 180f else 0f, label = "file_card_chevron")

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonGreen.copy(alpha = 0.8f)),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header Row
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
          // Green rounded icon box with Folder icon
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(NeonGreenDark.copy(alpha = 0.25f))
              .border(0.5.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.Folder,
              contentDescription = null,
              tint = NeonGreen,
              modifier = Modifier.size(22.dp)
            )
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column {
            Text(
              text = "File Manager",
              color = TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Upload & download files to/from the target phone",
              color = TextSecondary,
              fontSize = 11.5.sp
            )
          }
        }

        IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.size(32.dp)) {
          Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = TextPrimary,
            modifier = Modifier.rotate(chevronRotation)
          )
        }
      }

      // Body (Expanded)
      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Browse the target phone's storage and move any file between the two — upload host to target, download target to host.",
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
          )

          // Vibrant Green Button: OPEN FILE MANAGER
          Button(
            onClick = { viewModel.openAdbFileManager() },
            colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(44.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Folder,
              contentDescription = null,
              tint = Color.Black,
              modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "OPEN FILE MANAGER",
              color = Color.Black,
              fontSize = 12.sp,
              fontWeight = FontWeight.Black,
              fontFamily = FontFamily.Monospace
            )
          }
        }
      }
    }
  }
}

/**
 * Root Wizard Modal Dialog
 */
@Composable
fun RootWizardDialog(
  viewModel: MainViewModel,
  onDismiss: () -> Unit
) {
  val step by viewModel.rootWizardStep.collectAsState()
  val selectedMethod by viewModel.selectedRootMethod.collectAsState()
  val isFlashing by viewModel.isRootWizardFlashing.collectAsState()
  val device by viewModel.device.collectAsState()

  AlertDialog(
    onDismissRequest = { if (!isFlashing) onDismiss() },
    containerColor = CyberSurface,
    shape = RoundedCornerShape(16.dp),
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Security, contentDescription = null, tint = NeonGreen)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Guided Auto Root Wizard", color = NeonGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Step indicator
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Langkah $step dari 3", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          Text(device.name, color = TextTertiary, fontSize = 10.5.sp, maxLines = 1)
        }

        if (step == 1) {
          Text(
            text = "Pilih modul root yang ingin dipasang secara otomatis ke perangkat target:",
            color = TextPrimary,
            fontSize = 12.5.sp
          )

          val methods = listOf(
            Triple("KernelSU", "Root berbasis Kernel Linux resmi (GKI) - Tidak terdeteksi Play Integrity & Banking.", Icons.Default.Security),
            Triple("Magisk", "Systemless root universal - Kompatibel dengan semua Android & Zygisk.", Icons.Default.Shield),
            Triple("APatch", "KernelPatch next-gen - Menggabungkan kemudahan Magisk & stealth KernelSU.", Icons.Default.Security),
            Triple("My Own Root File", "Gunakan file boot.img yang sudah di-patch sendiri sebelumnya.", Icons.Default.InsertDriveFile)
          )

          methods.forEach { (name, desc, icon) ->
            val isSelected = selectedMethod == name
            Surface(
              onClick = { viewModel.setSelectedRootMethod(name) },
              shape = RoundedCornerShape(10.dp),
              color = if (isSelected) NeonGreen.copy(alpha = 0.15f) else CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (isSelected) NeonGreen else BorderGlow.copy(alpha = 0.6f)
              ),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = null,
                  tint = if (isSelected) NeonGreen else TextSecondary,
                  modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = name,
                    color = if (isSelected) NeonGreen else TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                  )
                  Text(text = desc, color = TextTertiary, fontSize = 10.5.sp)
                }
                RadioButton(
                  selected = isSelected,
                  onClick = { viewModel.setSelectedRootMethod(name) },
                  colors = RadioButtonDefaults.colors(selectedColor = NeonGreen)
                )
              }
            }
          }
        } else if (step == 2) {
          Text(
            text = "Konfigurasi Partisi Target untuk $selectedMethod:",
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
          )

          Surface(
            shape = RoundedCornerShape(8.dp),
            color = CyberSurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("• Target Partisi: init_boot / boot", color = NeonCyan, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
              Text("• Target Slot: Slot A & Slot B (Dual-slot auto patch)", color = NeonGreen, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
              Text("• Status Bootloader: ${if (device.bootloaderUnlocked) "UNLOCKED (Siap)" else "LOCKED (Perlu Unlock)"}", color = if (device.bootloaderUnlocked) NeonGreen else NeonRed, fontSize = 11.5.sp)
            }
          }

          Text(
            text = "Wizard akan menyuntikkan binary $selectedMethod dan mem-flash image ke partisi target. Pastikan kabel OTG tidak terlepas selama proses.",
            color = TextSecondary,
            fontSize = 11.sp
          )
        } else {
          // Step 3: Complete
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(48.dp))
            Text("Instalasi Root Selesai!", color = NeonGreen, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
              text = "Binary $selectedMethod telah berhasil di-flash ke partisi perangkat target. Silakan reboot perangkat sekarang untuk mengaktifkan superuser.",
              color = TextSecondary,
              fontSize = 12.sp,
              lineHeight = 16.sp
            )
          }
        }
      }
    },
    confirmButton = {
      if (step == 1) {
        Button(
          onClick = { viewModel.setRootWizardStep(2) },
          colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Lanjut ke Konfigurasi", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      } else if (step == 2) {
        Button(
          onClick = { viewModel.executeRootWizard(selectedMethod, "all") },
          enabled = !isFlashing,
          colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
          shape = RoundedCornerShape(8.dp)
        ) {
          if (isFlashing) {
            CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Flashing...", color = Color.Black)
          } else {
            Text("Mulai Auto Root", color = Color.Black, fontWeight = FontWeight.Bold)
          }
        }
      } else {
        Button(
          onClick = onDismiss,
          colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Selesai & Tutup", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      }
    },
    dismissButton = {
      if (step > 1 && step < 3 && !isFlashing) {
        TextButton(onClick = { viewModel.setRootWizardStep(step - 1) }) {
          Text("Kembali", color = TextSecondary)
        }
      } else if (!isFlashing) {
        TextButton(onClick = onDismiss) {
          Text("Tutup", color = TextSecondary)
        }
      }
    }
  )
}

/**
 * ROM Archive Flash Dialog Modal
 */
@Composable
fun RomArchiveDialog(
  viewModel: MainViewModel,
  onDismiss: () -> Unit
) {
  val selectedRomName by viewModel.selectedRomName.collectAsState()
  val selectedRomFolderUri by viewModel.selectedRomFolderUri.collectAsState()
  val isExtracting by viewModel.isRomExtracting.collectAsState()
  val detectedScripts by viewModel.detectedFlashScripts.collectAsState()
  val selectedScript by viewModel.selectedFlashScript.collectAsState()
  val device by viewModel.device.collectAsState()

  val displayName = selectedRomName ?: selectedRomFolderUri?.lastPathSegment ?: "Paket ROM Fastboot"

  AlertDialog(
    onDismissRequest = { if (!isExtracting) onDismiss() },
    containerColor = CyberSurface,
    shape = RoundedCornerShape(16.dp),
    title = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Android, contentDescription = null, tint = NeonGreen)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Flash Paket ROM Custom", color = NeonGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = CyberSurfaceElevated,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Paket Dipilih:", color = TextSecondary, fontSize = 11.sp)
            Text(displayName, color = NeonCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text("Target: ${device.name} (${if (device.bootloaderUnlocked) "UNLOCKED" else "LOCKED"})", color = if (device.bootloaderUnlocked) NeonGreen else NeonRed, fontSize = 11.sp)
          }
        }

        Text("Pilih Script Instalasi Fastboot:", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)

        detectedScripts.forEach { script ->
          val isSelected = selectedScript == script
          val isCleanAll = script.contains("all", ignoreCase = true) && !script.contains("except", ignoreCase = true)
          val labelDesc = if (isCleanAll) "Clean Install (Hapus semua data & partisi bersih)" else "Save User Data (Simpan partisi userdata)"
          Surface(
            onClick = { viewModel.setSelectedFlashScript(script) },
            shape = RoundedCornerShape(8.dp),
            color = if (isSelected) NeonGreen.copy(alpha = 0.12f) else CyberSurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) NeonGreen else BorderGlow.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(script, color = if (isSelected) NeonGreen else TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(labelDesc, color = TextTertiary, fontSize = 10.5.sp)
              }
              RadioButton(
                selected = isSelected,
                onClick = { viewModel.setSelectedFlashScript(script) },
                colors = RadioButtonDefaults.colors(selectedColor = NeonGreen)
              )
            }
          }
        }

        if (isExtracting) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
              color = NeonGreen,
              trackColor = BorderGlow
            )
            Text("Mengekstrak paket & mem-flash partisi melalui Fastboot...", color = NeonGreen, fontSize = 11.sp)
          }
        } else {
          Text(
            text = "⚠️ Script akan mem-flash seluruh partisi firmware secara berurutan. Jangan cabut kabel USB OTG selama proses.",
            color = NeonYellow,
            fontSize = 11.sp,
            lineHeight = 15.sp
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { viewModel.executeRomFlashScript() },
        enabled = !isExtracting,
        colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
        shape = RoundedCornerShape(8.dp)
      ) {
        if (isExtracting) {
          CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Flashing...", color = Color.Black)
        } else {
          Text("Mulai Flash ROM", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      }
    },
    dismissButton = {
      if (!isExtracting) {
        TextButton(onClick = onDismiss) {
          Text("Batal", color = TextSecondary)
        }
      }
    }
  )
}
