package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.RootFileItem
import com.example.ui.components.FuturisticCard
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

/**
 * Full-featured Root File Explorer:
 * Browse filesystem, Copy/Cut/Paste, Chmod/Permissions, File details/stat, New folder, Delete.
 */
@Composable
fun FullRootExplorerView(viewModel: MainViewModel) {
  val currentPath by viewModel.currentRootPath.collectAsState()
  val fileList by viewModel.rootFileList.collectAsState()
  val isLoading by viewModel.isLoadingRootFiles.collectAsState()
  val clipboard by viewModel.fileClipboard.collectAsState()
  val inspectedDetails by viewModel.inspectedFileDetails.collectAsState()
  val editingFilePath by viewModel.editingFilePath.collectAsState()
  val editingFileContent by viewModel.editingFileContent.collectAsState()
  val isSavingFile by viewModel.isSavingFile.collectAsState()

  var itemToDelete by remember { mutableStateOf<RootFileItem?>(null) }
  var itemForOptions by remember { mutableStateOf<RootFileItem?>(null) }
  var itemForChmod by remember { mutableStateOf<RootFileItem?>(null) }
  var showNewFolderDialog by remember { mutableStateOf(false) }
  var newFolderName by remember { mutableStateOf("") }
  var chmodInput by remember { mutableStateOf("0755") }

  val shortcuts = remember {
    listOf(
      Triple("Root (/)", "/", Icons.Default.Computer),
      Triple("Internal (/sdcard)", "/sdcard", Icons.Default.PhoneAndroid),
      Triple("Media (/data/media/0)", "/data/media/0", Icons.Default.SdStorage),
      Triple("System", "/system", Icons.Default.SettingsSystemDaydream),
      Triple("Data", "/data", Icons.Default.Storage)
    )
  }

  val explorerMainPane: @Composable (Modifier) -> Unit = { paneModifier ->
    Column(
      modifier = paneModifier,
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      // Path Navigation & Action Bar
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = CyberSurfaceElevated,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
          ) {
            IconButton(
              onClick = { viewModel.navigateUpRootDirectory() },
              modifier = Modifier.size(30.dp),
              enabled = currentPath != "/"
            ) {
              Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = if (currentPath != "/") NeonCyan else TextTertiary, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = currentPath,
              color = TextPrimary,
              fontSize = 11.5.sp,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = {
                newFolderName = ""
                showNewFolderDialog = true
              },
              modifier = Modifier.size(30.dp)
            ) {
              Icon(Icons.Default.CreateNewFolder, contentDescription = "Folder Baru", tint = PlasmaAmber, modifier = Modifier.size(16.dp))
            }

            IconButton(
              onClick = { viewModel.loadRootDirectory(currentPath) },
              modifier = Modifier.size(30.dp)
            ) {
              Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = NeonCyan, modifier = Modifier.size(16.dp))
            }
          }
        }
      }

      // Clipboard Bar (If item is copied or cut)
      if (clipboard != null) {
        val clip = clipboard!!
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(6.dp),
          color = NeonPurple.copy(alpha = 0.15f),
          border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonPurple)
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f)
            ) {
              Icon(
                imageVector = if (clip.isCut) Icons.Default.ContentCut else Icons.Default.ContentCopy,
                contentDescription = null,
                tint = NeonPurple,
                modifier = Modifier.size(14.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "${if (clip.isCut) "Cut" else "Copy"}: ${clip.fileName}",
                color = NeonPurple,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Button(
                onClick = { viewModel.pasteClipboardToCurrentDir() },
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(26.dp)
              ) {
                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Paste Sini", fontSize = 9.sp, fontWeight = FontWeight.Bold)
              }

              IconButton(
                onClick = { viewModel.clearFileClipboard() },
                modifier = Modifier.size(26.dp)
              ) {
                Icon(Icons.Default.Close, contentDescription = "Batal", tint = TextTertiary, modifier = Modifier.size(14.dp))
              }
            }
          }
        }
      }

      // File List
      if (isLoading) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(28.dp))
        }
      } else if (fileList.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
          Text("Folder kosong atau tidak dapat diakses", color = TextTertiary, fontSize = 11.sp)
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          contentPadding = PaddingValues(bottom = 16.dp)
        ) {
          items(fileList) { item ->
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  if (item.isDirectory) {
                    viewModel.loadRootDirectory(item.absolutePath)
                  } else {
                    viewModel.viewRootTextFile(item.absolutePath, item.name)
                  }
                },
              shape = RoundedCornerShape(6.dp),
              color = CyberSurface,
              border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.5f))
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f)
                ) {
                  Icon(
                    imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                    contentDescription = null,
                    tint = if (item.isDirectory) PlasmaAmber else NeonCyan,
                    modifier = Modifier.size(18.dp)
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Column {
                    Text(
                      text = item.name,
                      color = if (item.isDirectory) TextPrimary else TextSecondary,
                      fontSize = 11.sp,
                      fontWeight = if (item.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                      fontFamily = FontFamily.Monospace,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = "${item.permissions} | ${item.owner}:${item.group} | ${item.sizeBytes} B",
                      color = TextTertiary,
                      fontSize = 8.5.sp,
                      fontFamily = FontFamily.Monospace
                    )
                  }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(
                    onClick = { itemForOptions = item },
                    modifier = Modifier.size(28.dp)
                  ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Opsi", tint = NeonCyan, modifier = Modifier.size(16.dp))
                  }

                  IconButton(
                    onClick = { itemToDelete = item },
                    modifier = Modifier.size(28.dp)
                  ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus", tint = TextTertiary, modifier = Modifier.size(15.dp))
                  }
                }
              }
            }
          }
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
        // Left Quick Jump Sidebar
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = CyberSurfaceElevated.copy(alpha = 0.95f),
          border = androidx.compose.foundation.BorderStroke(0.8.dp, BorderGlow),
          modifier = Modifier
            .width(216.dp)
            .fillMaxHeight()
        ) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Text(
              text = "LOKASI ROOT",
              color = TextTertiary,
              fontSize = 9.5.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              letterSpacing = 0.8.sp,
              modifier = Modifier.padding(bottom = 2.dp)
            )
            shortcuts.forEach { (label, targetPath, icon) ->
              val isActive = currentPath == targetPath || (targetPath != "/" && currentPath.startsWith(targetPath))
              Surface(
                onClick = { viewModel.loadRootDirectory(targetPath) },
                shape = RoundedCornerShape(8.dp),
                color = if (isActive) NeonCyan.copy(alpha = 0.18f) else CyberSurface,
                border = androidx.compose.foundation.BorderStroke(
                  if (isActive) 0.9.dp else 0.5.dp,
                  if (isActive) NeonCyan else BorderGlow.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isActive) NeonCyan else TextSecondary,
                    modifier = Modifier.size(16.dp)
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = label.substringBefore(" "),
                      color = if (isActive) NeonCyan else TextPrimary,
                      fontSize = 11.sp,
                      fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = targetPath,
                      color = TextTertiary,
                      fontSize = 9.sp,
                      fontFamily = FontFamily.Monospace,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                }
              }
            }
          }
        }

        // Right File Explorer Pane
        explorerMainPane(Modifier.weight(1f).fillMaxHeight())
      }
    } else {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Quick Storage Jump Shortcuts
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          shortcuts.forEach { (label, targetPath, icon) ->
            val isActive = currentPath == targetPath || (targetPath != "/" && currentPath.startsWith(targetPath))
            Surface(
              onClick = { viewModel.loadRootDirectory(targetPath) },
              shape = RoundedCornerShape(6.dp),
              color = if (isActive) NeonCyan.copy(alpha = 0.2f) else CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(
                0.5.dp,
                if (isActive) NeonCyan else BorderGlow.copy(alpha = 0.6f)
              ),
              modifier = Modifier.weight(1f)
            ) {
              Row(
                modifier = Modifier.padding(vertical = 5.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = label,
                  tint = if (isActive) NeonCyan else TextSecondary,
                  modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                  text = label.substringBefore(" "),
                  color = if (isActive) NeonCyan else TextPrimary,
                  fontSize = 9.sp,
                  fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                  maxLines = 1
                )
              }
            }
          }
        }

        explorerMainPane(Modifier.weight(1f).fillMaxWidth())
      }
    }
  }

  // Dialog Opsi File (Properties, Copy, Cut, Chmod)
  if (itemForOptions != null) {
    val target = itemForOptions!!
    AlertDialog(
      onDismissRequest = { itemForOptions = null },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            if (target.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
            contentDescription = null,
            tint = NeonCyan,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(target.name, color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          // Action 1: Salin (Copy)
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                viewModel.setFileClipboard(target, isCut = false)
                itemForOptions = null
              },
            shape = RoundedCornerShape(6.dp),
            color = CyberSurfaceElevated
          ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.ContentCopy, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Text("Salin (Copy) dengan Root", color = TextPrimary, fontSize = 11.sp)
            }
          }

          // Action 2: Potong (Cut / Move)
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                viewModel.setFileClipboard(target, isCut = true)
                itemForOptions = null
              },
            shape = RoundedCornerShape(6.dp),
            color = CyberSurfaceElevated
          ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.ContentCut, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Text("Pindahkan (Cut / Move)", color = TextPrimary, fontSize = 11.sp)
            }
          }

          // Action 3: Ubah Izin (Chmod)
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                chmodInput = "0755"
                itemForChmod = target
                itemForOptions = null
              },
            shape = RoundedCornerShape(6.dp),
            color = CyberSurfaceElevated
          ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.Security, contentDescription = null, tint = PlasmaAmber, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Text("Ubah Izin (chmod) [${target.permissions}]", color = TextPrimary, fontSize = 11.sp)
            }
          }

          // Action 4: Lihat Properti / Stat Lengkap
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                viewModel.inspectFile(target)
                itemForOptions = null
              },
            shape = RoundedCornerShape(6.dp),
            color = CyberSurfaceElevated
          ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.Info, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Text("Lihat Properti Lengkap (stat)", color = TextPrimary, fontSize = 11.sp)
            }
          }

          // Action 5: Edit File Teks (Khusus File)
          if (!target.isDirectory) {
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  viewModel.startEditingRootFile(target.absolutePath, target.name)
                  itemForOptions = null
                },
              shape = RoundedCornerShape(6.dp),
              color = CyberSurfaceElevated
            ) {
              Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Edit File Teks (Root Editor)", color = TextPrimary, fontSize = 11.sp)
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { itemForOptions = null }) { Text("Tutup") }
      },
      containerColor = CyberSurface
    )
  }

  // Dialog Chmod Permissions
  if (itemForChmod != null) {
    val target = itemForChmod!!
    AlertDialog(
      onDismissRequest = { itemForChmod = null },
      title = { Text("Ubah Izin (chmod)", color = PlasmaAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Masukkan mode izin numerik (contoh: 0755, 0644, 0777) untuk '${target.name}':", color = TextSecondary, fontSize = 10.sp)
          OutlinedTextField(
            value = chmodInput,
            onValueChange = { chmodInput = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
              focusedBorderColor = PlasmaAmber,
              unfocusedBorderColor = BorderGlow
            ),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace)
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("0644", "0755", "0777").forEach { preset ->
              OutlinedButton(
                onClick = { chmodInput = preset },
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.height(28.dp),
                contentPadding = PaddingValues(horizontal = 6.dp)
              ) {
                Text(preset, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val path = target.absolutePath
            val mode = chmodInput.trim()
            itemForChmod = null
            viewModel.changeFilePermissions(path, mode)
          },
          colors = ButtonDefaults.buttonColors(containerColor = PlasmaAmber)
        ) {
          Text("Terapkan (chmod)", color = CyberBackground, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { itemForChmod = null }) { Text("Batal") }
      },
      containerColor = CyberSurface
    )
  }

  // Dialog Properti File (Stat Inspector)
  if (inspectedDetails != null) {
    val (item, details) = inspectedDetails!!
    AlertDialog(
      onDismissRequest = { viewModel.dismissFileDetails() },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Info, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Properti File (stat)", color = NeonGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Path: ${item.absolutePath}", color = TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(6.dp))
              .background(CyberSurfaceElevated)
              .padding(8.dp)
          ) {
            Text(details, color = TextSecondary, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.dismissFileDetails() },
          colors = ButtonDefaults.buttonColors(containerColor = NeonGreen)
        ) {
          Text("Tutup", color = CyberBackground, fontWeight = FontWeight.Bold)
        }
      },
      containerColor = CyberSurface
    )
  }

  // Dialog Buat Folder Baru
  if (showNewFolderDialog) {
    AlertDialog(
      onDismissRequest = { showNewFolderDialog = false },
      title = { Text("Buat Folder Baru", color = PlasmaAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Lokasi: $currentPath", color = TextTertiary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
          OutlinedTextField(
            value = newFolderName,
            onValueChange = { newFolderName = it },
            placeholder = { Text("Nama folder...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
              focusedBorderColor = PlasmaAmber,
              unfocusedBorderColor = BorderGlow
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val name = newFolderName.trim()
            showNewFolderDialog = false
            viewModel.createFolderInCurrentDir(name)
          },
          enabled = newFolderName.isNotBlank(),
          colors = ButtonDefaults.buttonColors(containerColor = PlasmaAmber)
        ) {
          Text("Buat Folder", color = CyberBackground, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showNewFolderDialog = false }) { Text("Batal") }
      },
      containerColor = CyberSurface
    )
  }

  // Dialog Konfirmasi Hapus Root File
  if (itemToDelete != null) {
    AlertDialog(
      onDismissRequest = { itemToDelete = null },
      title = { Text("Konfirmasi Hapus File/Folder", color = NeonRed, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
      text = {
        Text("Apakah Anda yakin ingin menghapus '${itemToDelete!!.name}' secara permanen dengan hak akses Superuser?", color = TextPrimary, fontSize = 11.sp)
      },
      confirmButton = {
        Button(
          onClick = {
            val path = itemToDelete!!.absolutePath
            itemToDelete = null
            viewModel.deleteRootItem(path)
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRed)
        ) {
          Text("Hapus Permanen", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { itemToDelete = null }) { Text("Batal") }
      },
      containerColor = CyberSurface
    )
  }

  // Root Text Editor Dialog (Edit & Save file with Root)
  if (editingFilePath != null) {
    androidx.compose.ui.window.Dialog(
      onDismissRequest = { viewModel.cancelEditingRootFile() },
      properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth(0.95f)
          .fillMaxHeight(0.85f),
        shape = RoundedCornerShape(12.dp),
        color = CyberSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, NeonPurple)
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // Top Header Bar
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(Icons.Default.EditNote, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Column {
                Text("ROOT TEXT EDITOR", color = NeonPurple, fontSize = 12.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                Text(editingFilePath ?: "", color = TextTertiary, fontSize = 9.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              if (isSavingFile) {
                CircularProgressIndicator(color = NeonPurple, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              } else {
                Button(
                  onClick = { viewModel.saveEditingRootFile() },
                  colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                  shape = RoundedCornerShape(6.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  modifier = Modifier.height(30.dp)
                ) {
                  Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Simpan", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
              }
              Spacer(modifier = Modifier.width(4.dp))
              IconButton(onClick = { viewModel.cancelEditingRootFile() }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
              }
            }
          }

          HorizontalDivider(color = BorderGlow.copy(alpha = 0.5f))

          // Text Editor Body
          OutlinedTextField(
            value = editingFileContent,
            onValueChange = { viewModel.updateEditingContent(it) },
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            textStyle = androidx.compose.ui.text.TextStyle(
              fontFamily = FontFamily.Monospace,
              fontSize = 11.sp,
              color = TextPrimary
            ),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = TerminalBackground,
              unfocusedContainerColor = TerminalBackground,
              focusedBorderColor = NeonPurple,
              unfocusedBorderColor = BorderGlow
            )
          )
        }
      }
    }
  }
}
