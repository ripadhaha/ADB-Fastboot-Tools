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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionMode
import com.example.model.FileTransferUiState
import com.example.model.RootFileItem
import com.example.model.TransferStatus
import com.example.ui.components.FileTransferProgressDialog
import com.example.ui.components.FuturisticCard
import com.example.ui.theme.*
import com.example.viewmodel.MainViewModel

@Composable
fun RemoteFileManagerView(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val device by viewModel.device.collectAsState()
  val currentPath by viewModel.currentRemotePath.collectAsState()
  val fileList by viewModel.remoteFileList.collectAsState()
  val isLoading by viewModel.isLoadingRemoteFiles.collectAsState()
  val searchQuery by viewModel.remoteFileSearchQuery.collectAsState()
  val isTransferring by viewModel.isRemoteTransferring.collectAsState()
  val transferProgress by viewModel.remoteTransferProgress.collectAsState()
  val transferMessage by viewModel.remoteTransferMessage.collectAsState()
  val fileTransferState by viewModel.fileTransferState.collectAsState()
  val showFileTransferDialog by viewModel.showFileTransferDialog.collectAsState()
  val viewerFileName by viewModel.selectedRemoteFileName.collectAsState()
  val viewerFileContent by viewModel.selectedRemoteFileContent.collectAsState()
  val wirelessHostInput by viewModel.wirelessHostInput.collectAsState()
  val attachedUsbDevices by viewModel.attachedUsbDevices.collectAsState()

  var wirelessInputText by remember(wirelessHostInput) { mutableStateOf(wirelessHostInput) }
  var pathInput by remember(currentPath) { mutableStateOf(currentPath) }
  var isEditingPath by remember { mutableStateOf(false) }
  var itemToDelete by remember { mutableStateOf<RootFileItem?>(null) }
  var itemToRename by remember { mutableStateOf<RootFileItem?>(null) }
  var newRenameName by remember { mutableStateOf("") }
  var showNewFolderDialog by remember { mutableStateOf(false) }
  var newFolderName by remember { mutableStateOf("") }

  // SAF Upload Picker (select file from host phone to push into connected HP Target)
  val uploadPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = "file_upload"
      var size = 0L
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: displayName
          if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
        }
      }
      viewModel.uploadFileToRemote(uri, displayName, size)
    }
  }

  val isConnected = device.mode == ConnectionMode.ADB_USB || device.mode == ConnectionMode.ADB_WIFI

  // Auto-load target directory when connected via ADB USB/Wi-Fi, or clear stale list when disconnected
  LaunchedEffect(device.mode, device.serial) {
    if (isConnected) {
      viewModel.loadRemoteFiles(currentPath.ifBlank { "/sdcard" })
    } else {
      viewModel.clearRemoteFiles()
    }
  }

  // Filtered files
  val filteredFiles = remember(fileList, searchQuery) {
    if (searchQuery.isBlank()) fileList
    else fileList.filter { it.name.contains(searchQuery, ignoreCase = true) }
  }

  // Confirmation dialog for deletion
  itemToDelete?.let { item ->
    AlertDialog(
      onDismissRequest = { itemToDelete = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DeleteForever, contentDescription = null, tint = NeonRed)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Hapus ${if (item.isDirectory) "Folder" else "File"}?", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Text(
          text = "Yakin ingin menghapus ${item.name} (${item.absolutePath}) dari perangkat target?",
          color = TextPrimary,
          fontSize = 13.sp
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteRemoteItem(item.absolutePath)
            itemToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRedDark),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Ya, Hapus", color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { itemToDelete = null }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // New Folder Dialog
  if (showNewFolderDialog) {
    AlertDialog(
      onDismissRequest = { showNewFolderDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = NeonCyan)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Buat Folder Baru", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Folder akan dibuat di: $currentPath", color = TextSecondary, fontSize = 12.sp)
          OutlinedTextField(
            value = newFolderName,
            onValueChange = { newFolderName = it },
            placeholder = { Text("Nama folder...", color = TextTertiary) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = BorderGlow,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (newFolderName.isNotBlank()) {
              viewModel.createRemoteFolder(newFolderName.trim())
              newFolderName = ""
              showNewFolderDialog = false
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonCyanDark),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Buat", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showNewFolderDialog = false }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // Rename Dialog
  itemToRename?.let { item ->
    AlertDialog(
      onDismissRequest = { itemToRename = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null, tint = NeonYellow)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Ganti Nama", color = NeonYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Nama saat ini: ${item.name}", color = TextSecondary, fontSize = 12.sp)
          OutlinedTextField(
            value = newRenameName,
            onValueChange = { newRenameName = it },
            placeholder = { Text("Nama baru...", color = TextTertiary) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonYellow,
              unfocusedBorderColor = BorderGlow,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (newRenameName.isNotBlank()) {
              viewModel.renameRemoteItem(item.absolutePath, newRenameName.trim())
              itemToRename = null
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Simpan", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { itemToRename = null }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // Remote Text File Viewer Modal
  if (viewerFileName != null && viewerFileContent != null) {
    AlertDialog(
      onDismissRequest = { viewModel.dismissRemoteFileViewer() },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Description, contentDescription = null, tint = NeonCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Text(viewerFileName!!, color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          }
          IconButton(onClick = { viewModel.dismissRemoteFileViewer() }, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary, modifier = Modifier.size(16.dp))
          }
        }
      },
      text = {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(CyberVoid)
            .border(0.5.dp, BorderGlow, RoundedCornerShape(8.dp))
            .padding(8.dp)
            .verticalScroll(rememberScrollState())
        ) {
          Text(
            text = viewerFileContent!!,
            color = TextSecondary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp
          )
        }
      },
      confirmButton = {
        TextButton(onClick = { viewModel.dismissRemoteFileViewer() }) {
          Text("Tutup", color = NeonCyan, fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  // File Transfer Progress & Status Dialog
  if (showFileTransferDialog && fileTransferState.isVisible) {
    FileTransferProgressDialog(
      transferState = fileTransferState,
      onDismiss = { viewModel.dismissFileTransferDialog() },
      onCancel = { viewModel.cancelActiveFileTransfer() }
    )
  }

  val shortcuts = remember {
    listOf(
      Pair("Internal (/sdcard)", "/sdcard"),
      Pair("Download", "/sdcard/Download"),
      Pair("DCIM (Foto)", "/sdcard/DCIM"),
      Pair("Tmp (/data/local/tmp)", "/data/local/tmp"),
      Pair("Root (/)", "/")
    )
  }

  val statusDotColor = if (isConnected) NeonGreen else NeonYellow

  BoxWithConstraints(
    modifier = modifier.fillMaxSize()
  ) {
    val isWide = maxWidth >= 600.dp
    val isExpandedTablet = maxWidth >= 880.dp

    if (isWide) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Left Sidebar: Sleek Proportional Storage & Shortcuts Panel
        Column(
          modifier = Modifier
            .width(if (isExpandedTablet) 232.dp else 204.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Target ADB Status Card (HP Target Only)
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = CyberSurface,
            border = androidx.compose.foundation.BorderStroke(
              0.8.dp,
              if (isConnected) NeonGreen.copy(alpha = 0.5f) else BorderGlow
            )
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.Usb,
                  contentDescription = null,
                  tint = if (isConnected) NeonGreen else NeonPurple,
                  modifier = Modifier.size(15.dp)
                )
                Text(
                  text = tr("HP TARGET (ADB)", "TARGET PHONE (ADB)"),
                  color = if (isConnected) NeonGreen else NeonPurple,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace,
                  letterSpacing = 0.8.sp
                )
              }

              HorizontalDivider(color = BorderGlow.copy(alpha = 0.4f))

              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
              ) {
                Box(
                  modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = if (isConnected) device.name else tr("BELUM TERHUBUNG", "NOT CONNECTED"),
                    color = if (isConnected) NeonCyan else NeonYellow,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = if (isConnected) {
                      "${device.mode.label} • ${device.ipAddress.ifBlank { device.serial }}"
                    } else {
                      tr("Sambungkan USB OTG / Wi-Fi", "Connect USB OTG / Wi-Fi")
                    },
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }

              if (!isConnected) {
                Button(
                  onClick = { viewModel.setShowConnectDialog(true) },
                  colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                  shape = RoundedCornerShape(8.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("file_manager_connect_sidebar_btn")
                ) {
                  Icon(Icons.Default.Link, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = tr("Hubungkan Target", "Connect Target"),
                    color = Color.Black,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }

          // Quick Storage Shortcuts Panel
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = CyberSurface,
            border = androidx.compose.foundation.BorderStroke(0.8.dp, BorderGlow)
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
              Text(
                text = "LOKASI CEPAT",
                color = TextTertiary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(bottom = 2.dp)
              )
              shortcuts.forEach { (label, targetPath) ->
                val isActive = currentPath == targetPath || (targetPath != "/" && currentPath.startsWith(targetPath))
                Surface(
                  onClick = { viewModel.loadRemoteFiles(targetPath) },
                  shape = RoundedCornerShape(8.dp),
                  color = if (isActive) NeonCyan.copy(alpha = 0.16f) else CyberSurfaceElevated.copy(alpha = 0.6f),
                  border = androidx.compose.foundation.BorderStroke(
                    if (isActive) 0.9.dp else 0.5.dp,
                    if (isActive) NeonCyan else BorderGlow.copy(alpha = 0.4f)
                  ),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 9.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Icon(
                      imageVector = when {
                        targetPath.contains("Download") -> Icons.Default.FileDownload
                        targetPath.contains("DCIM") -> Icons.Default.CameraAlt
                        targetPath == "/" -> Icons.Default.Storage
                        else -> Icons.Default.Folder
                      },
                      contentDescription = null,
                      tint = if (isActive) NeonCyan else TextSecondary,
                      modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = label,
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
        }

        // Right Workspace Pane: Unified 2-Tier Toolbar + Transfer Banner + File Explorer List
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // Unified Toolbar Card (Path Navigation + Pixel-Aligned Search & Action Controls)
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = CyberSurface,
            border = androidx.compose.foundation.BorderStroke(0.8.dp, BorderGlow)
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              // Tier 1: Path Navigation Bar
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Surface(
                  onClick = { viewModel.navigateUpRemoteDirectory() },
                  enabled = currentPath != "/" && currentPath.isNotBlank(),
                  shape = RoundedCornerShape(8.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.6.dp, BorderGlow.copy(alpha = 0.6f)),
                  modifier = Modifier.size(36.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Default.ArrowUpward,
                      contentDescription = "Naik direktori",
                      tint = if (currentPath != "/") NeonCyan else TextTertiary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }

                if (isEditingPath) {
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CyberSurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan),
                    modifier = Modifier
                      .weight(1f)
                      .height(36.dp)
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      BasicTextField(
                        value = pathInput,
                        onValueChange = { pathInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                          color = TextPrimary,
                          fontSize = 12.sp,
                          fontFamily = FontFamily.Monospace
                        ),
                        cursorBrush = SolidColor(NeonCyan),
                        modifier = Modifier.weight(1f)
                      )
                    }
                  }
                  Surface(
                    onClick = {
                      isEditingPath = false
                      viewModel.loadRemoteFiles(pathInput.trim())
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = NeonGreen.copy(alpha = 0.18f),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonGreen),
                    modifier = Modifier.size(36.dp)
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(Icons.Default.Check, contentDescription = "Terapkan", tint = NeonGreen, modifier = Modifier.size(18.dp))
                    }
                  }
                } else {
                  Surface(
                    onClick = { isEditingPath = true },
                    shape = RoundedCornerShape(8.dp),
                    color = CyberSurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(0.6.dp, BorderGlow.copy(alpha = 0.55f)),
                    modifier = Modifier
                      .weight(1f)
                      .height(36.dp)
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      Icon(Icons.Default.FolderOpen, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(8.dp))
                      Text(
                        text = currentPath,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                      )
                      Surface(
                        color = NeonCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(5.dp)
                      ) {
                        Text(
                          text = "${filteredFiles.size} item",
                          color = NeonCyan,
                          fontSize = 9.5.sp,
                          fontWeight = FontWeight.Bold,
                          fontFamily = FontFamily.Monospace,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                      }
                    }
                  }
                }

                Surface(
                  onClick = { viewModel.loadRemoteFiles(currentPath) },
                  shape = RoundedCornerShape(8.dp),
                  color = CyberSurfaceElevated,
                  border = androidx.compose.foundation.BorderStroke(0.6.dp, BorderGlow.copy(alpha = 0.6f)),
                  modifier = Modifier.size(36.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = NeonCyan, modifier = Modifier.size(18.dp))
                  }
                }
              }

              HorizontalDivider(color = BorderGlow.copy(alpha = 0.35f))

              // Tier 2: Adaptive Pixel-Aligned Action & Search Row (never wraps or squishes!)
              BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val singleLineToolbar = maxWidth >= 460.dp
                val uploadLabel = "Upload"

                if (singleLineToolbar) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    CompactFileSearchField(
                      query = searchQuery,
                      onQueryChange = { viewModel.setRemoteSearchQuery(it) },
                      modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                    )

                    Button(
                      onClick = { uploadPicker.launch(arrayOf("*/*")) },
                      colors = ButtonDefaults.buttonColors(containerColor = NeonGreenDark),
                      shape = RoundedCornerShape(8.dp),
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                      modifier = Modifier.height(38.dp)
                    ) {
                      Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text(
                        text = uploadLabel,
                        color = Color.Black,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                      )
                    }

                    OutlinedButton(
                      onClick = {
                        newFolderName = ""
                        showNewFolderDialog = true
                      },
                      shape = RoundedCornerShape(8.dp),
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                      border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.75f)),
                      modifier = Modifier.height(38.dp)
                    ) {
                      Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text(
                        text = "Folder Baru",
                        color = NeonCyan,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                      )
                    }
                  }
                } else {
                  Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                  ) {
                    CompactFileSearchField(
                      query = searchQuery,
                      onQueryChange = { viewModel.setRemoteSearchQuery(it) },
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                    )
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                      Button(
                        onClick = { uploadPicker.launch(arrayOf("*/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonGreenDark),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                          .weight(1f)
                          .height(38.dp)
                      ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(uploadLabel, color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                      }
                      OutlinedButton(
                        onClick = {
                          newFolderName = ""
                          showNewFolderDialog = true
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.75f)),
                        modifier = Modifier
                          .weight(1f)
                          .height(38.dp)
                      ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Folder Baru", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                      }
                    }
                  }
                }
              }
            }
          }

          // Transfer Progress Card
          AnimatedVisibility(visible = fileTransferState.isVisible) {
            val isUp = fileTransferState.direction == com.example.model.TransferDirection.UPLOAD
            val cardColor = when {
              fileTransferState.isSuccess -> NeonGreen
              fileTransferState.isError -> NeonRed
              isUp -> NeonGreen
              else -> NeonCyan
            }

            Surface(
              shape = RoundedCornerShape(10.dp),
              color = CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(1.dp, cardColor.copy(alpha = 0.75f)),
              modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.openFileTransferDialog() }
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                  ) {
                    Icon(
                      imageVector = when {
                        fileTransferState.isSuccess -> Icons.Default.CheckCircle
                        fileTransferState.isError -> Icons.Default.ErrorOutline
                        isUp -> Icons.Default.CloudUpload
                        else -> Icons.Default.CloudDownload
                      },
                      contentDescription = null,
                      tint = cardColor,
                      modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = when {
                        fileTransferState.isSuccess -> "✅ Selesai: ${fileTransferState.fileName}"
                        fileTransferState.isError -> "❌ Gagal: ${fileTransferState.fileName}"
                        isUp -> "Mengunggah: ${fileTransferState.fileName}"
                        else -> "Mengunduh: ${fileTransferState.fileName}"
                      },
                      color = cardColor,
                      fontSize = 11.5.sp,
                      fontWeight = FontWeight.Bold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }

                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                  ) {
                    if (fileTransferState.isTransferring) {
                      Text(
                        text = if (fileTransferState.progress >= 0f) "${(fileTransferState.progress * 100).toInt()}%" else "...",
                        color = cardColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                      )
                    }
                    IconButton(
                      onClick = { viewModel.openFileTransferDialog() },
                      modifier = Modifier.size(28.dp)
                    ) {
                      Icon(Icons.Default.OpenInFull, contentDescription = "Buka Detail", tint = cardColor, modifier = Modifier.size(15.dp))
                    }
                    if (!fileTransferState.isTransferring) {
                      IconButton(
                        onClick = { viewModel.clearFileTransferState() },
                        modifier = Modifier.size(28.dp)
                      ) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary, modifier = Modifier.size(15.dp))
                      }
                    }
                  }
                }

                if (fileTransferState.isTransferring) {
                  if (fileTransferState.progress >= 0f) {
                    LinearProgressIndicator(
                      progress = { fileTransferState.progress.coerceIn(0f, 1f) },
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                      color = cardColor,
                      trackColor = CyberVoid
                    )
                  } else {
                    LinearProgressIndicator(
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                      color = cardColor,
                      trackColor = CyberVoid
                    )
                  }
                }

                Text(
                  text = when {
                    fileTransferState.isSuccess -> "Tersimpan di: ${fileTransferState.destinationPath}. Ketuk kartu untuk melihat ringkasan."
                    fileTransferState.isError -> "Error: ${fileTransferState.errorMessage ?: fileTransferState.message}. Ketuk kartu untuk solusi."
                    else -> fileTransferState.message.ifBlank { "Sedang memproses transfer..." }
                  },
                  color = TextSecondary,
                  fontSize = 10.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }

          // Files List View
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f)
          ) {
            if (isLoading) {
              Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(32.dp))
                  Text("Membaca isi direktori...", color = TextSecondary, fontSize = 11.sp)
                }
              }
            } else if (!isConnected) {
              AdbRemoteDisconnectedGuide(
                wirelessInputText = wirelessInputText,
                onWirelessInputChange = { wirelessInputText = it },
                onConnectWireless = { viewModel.connectWirelessAdbAndLoadFiles(wirelessInputText) },
                onOpenPairingDialog = { viewModel.setShowConnectDialog(true) },
                onScanUsb = { viewModel.refreshUsbDevices() },
                attachedUsbDevices = attachedUsbDevices,
                onConnectUsbDevice = { rawName ->
                  viewModel.connectUsbDevice(rawName)
                }
              )
            } else if (filteredFiles.isEmpty()) {
              Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.padding(20.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(42.dp)
                  )
                  Text(
                    text = tr("Folder ini kosong atau tidak ada file yang cocok", "This folder is empty or no matching files"),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                  )
                  Text(
                    text = tr("Gunakan tombol 'Upload ke Target' untuk menambahkan file", "Use 'Upload to Target' to add files"),
                    color = TextTertiary,
                    fontSize = 10.5.sp,
                    textAlign = TextAlign.Center
                  )
                }
              }
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
              ) {
                items(filteredFiles, key = { it.absolutePath }) { item ->
                  val isThisItemDownloading = fileTransferState.isTransferring &&
                    fileTransferState.direction == com.example.model.TransferDirection.DOWNLOAD &&
                    fileTransferState.fileName == item.name

                  RemoteFileItemRow(
                    item = item,
                    isDownloading = isThisItemDownloading,
                    onClick = {
                      if (item.isDirectory) {
                        viewModel.loadRemoteFiles(item.absolutePath)
                      } else {
                        val ext = item.name.substringAfterLast(".", "").lowercase()
                        if (listOf("txt", "sh", "prop", "json", "xml", "log", "rc", "cfg", "conf").contains(ext)) {
                          viewModel.viewRemoteTextFile(item.absolutePath, item.name)
                        } else {
                          viewModel.downloadRemoteFile(item)
                        }
                      }
                    },
                    onDownload = { viewModel.downloadRemoteFile(item) },
                    onViewText = { viewModel.viewRemoteTextFile(item.absolutePath, item.name) },
                    onRename = {
                      newRenameName = item.name
                      itemToRename = item
                    },
                    onDelete = { itemToDelete = item }
                  )
                }
              }
            }
          }
        }
      }
    } else {
      // Portrait / Compact Layout
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Top HP Target (ADB) Status Bar
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = CyberSurface,
          border = androidx.compose.foundation.BorderStroke(
            0.8.dp,
            if (isConnected) NeonGreen.copy(alpha = 0.5f) else BorderGlow
          )
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(statusDotColor)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Column {
                Text(
                  text = if (isConnected) {
                    "HP TARGET (ADB): ${device.name}"
                  } else {
                    tr("HP TARGET (ADB): Belum Terhubung", "TARGET PHONE (ADB): Not Connected")
                  },
                  color = if (isConnected) NeonCyan else NeonYellow,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = if (isConnected) {
                    "Jalur: ${device.mode.label} (${device.ipAddress.ifBlank { device.serial }})"
                  } else {
                    tr("Sambungkan HP target via USB OTG atau Wireless ADB", "Connect target phone via USB OTG or Wireless ADB")
                  },
                  color = TextTertiary,
                  fontSize = 9.5.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }

            if (!isConnected) {
              Button(
                onClick = { viewModel.setShowConnectDialog(true) },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("file_manager_connect_banner_btn")
              ) {
                Text(tr("Hubungkan", "Connect"), color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }

        // Quick Storage Shortcuts
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          items(shortcuts) { (label, targetPath) ->
            val isActive = currentPath == targetPath || (targetPath != "/" && currentPath.startsWith(targetPath))
            Surface(
              onClick = { viewModel.loadRemoteFiles(targetPath) },
              shape = RoundedCornerShape(6.dp),
              color = if (isActive) NeonCyan.copy(alpha = 0.15f) else CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(
                0.5.dp,
                if (isActive) NeonCyan else BorderGlow.copy(alpha = 0.5f)
              )
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(
                  imageVector = if (targetPath.contains("Download")) Icons.Default.FileDownload
                  else if (targetPath.contains("DCIM")) Icons.Default.CameraAlt
                  else Icons.Default.Folder,
                  contentDescription = null,
                  tint = if (isActive) NeonCyan else TextSecondary,
                  modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = label,
                  color = if (isActive) NeonCyan else TextPrimary,
                  fontSize = 10.sp,
                  fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                )
              }
            }
          }
        }

        // Path Bar & Navigation
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = CyberSurface,
          border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow)
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(
              onClick = { viewModel.navigateUpRemoteDirectory() },
              enabled = currentPath != "/" && currentPath.isNotBlank(),
              modifier = Modifier.size(28.dp)
            ) {
              Icon(
                imageVector = Icons.Default.ArrowUpward,
                contentDescription = "Naik direktori",
                tint = if (currentPath != "/") NeonCyan else TextTertiary,
                modifier = Modifier.size(16.dp)
              )
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (isEditingPath) {
              OutlinedTextField(
                value = pathInput,
                onValueChange = { pathInput = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = NeonCyan,
                  unfocusedBorderColor = BorderGlow,
                  focusedTextColor = TextPrimary,
                  unfocusedTextColor = TextPrimary
                )
              )
              IconButton(
                onClick = {
                  isEditingPath = false
                  viewModel.loadRemoteFiles(pathInput.trim())
                },
                modifier = Modifier.size(28.dp)
              ) {
                Icon(Icons.Default.Check, contentDescription = "Terapkan", tint = NeonGreen, modifier = Modifier.size(16.dp))
              }
            } else {
              Row(
                modifier = Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(4.dp))
                  .clickable { isEditingPath = true }
                  .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = currentPath,
                  color = TextPrimary,
                  fontSize = 11.sp,
                  fontFamily = FontFamily.Monospace,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }

            IconButton(
              onClick = { viewModel.loadRemoteFiles(currentPath) },
              modifier = Modifier.size(28.dp)
            ) {
              Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = NeonCyan, modifier = Modifier.size(16.dp))
            }
          }
        }

        // Action Bar: Upload, New Folder, Search
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Button(
            onClick = { uploadPicker.launch(arrayOf("*/*")) },
            colors = ButtonDefaults.buttonColors(containerColor = NeonGreenDark),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
          ) {
            Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Upload ke Target", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }

          OutlinedButton(
            onClick = {
              newFolderName = ""
              showNewFolderDialog = true
            },
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonCyan.copy(alpha = 0.7f))
          ) {
            Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text("Folder Baru", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
          }

          OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setRemoteSearchQuery(it) },
            placeholder = { Text("Cari file...", color = TextTertiary, fontSize = 10.5.sp) },
            leadingIcon = {
              Icon(Icons.Default.Search, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(14.dp))
            },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { viewModel.setRemoteSearchQuery("") }, modifier = Modifier.size(20.dp)) {
                  Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextTertiary, modifier = Modifier.size(12.dp))
                }
              }
            },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonCyan,
              unfocusedBorderColor = BorderGlow.copy(alpha = 0.5f),
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary
            )
          )
        }

        // Transfer Progress & Result Card
        AnimatedVisibility(visible = fileTransferState.isVisible) {
          val isUp = fileTransferState.direction == com.example.model.TransferDirection.UPLOAD
          val cardColor = when {
            fileTransferState.isSuccess -> NeonGreen
            fileTransferState.isError -> NeonRed
            isUp -> NeonGreen
            else -> NeonCyan
          }

          Surface(
            shape = RoundedCornerShape(10.dp),
            color = CyberSurfaceElevated,
            border = androidx.compose.foundation.BorderStroke(1.dp, cardColor.copy(alpha = 0.75f)),
            modifier = Modifier
              .fillMaxWidth()
              .clickable { viewModel.openFileTransferDialog() }
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f)
                ) {
                  Icon(
                    imageVector = when {
                      fileTransferState.isSuccess -> Icons.Default.CheckCircle
                      fileTransferState.isError -> Icons.Default.ErrorOutline
                      isUp -> Icons.Default.CloudUpload
                      else -> Icons.Default.CloudDownload
                    },
                    contentDescription = null,
                    tint = cardColor,
                    modifier = Modifier.size(17.dp)
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = when {
                      fileTransferState.isSuccess -> "✅ Selesai: ${fileTransferState.fileName}"
                      fileTransferState.isError -> "❌ Gagal: ${fileTransferState.fileName}"
                      isUp -> "Mengunggah: ${fileTransferState.fileName}"
                      else -> "Mengunduh: ${fileTransferState.fileName}"
                    },
                    color = cardColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }

                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  if (fileTransferState.isTransferring) {
                    Text(
                      text = if (fileTransferState.progress >= 0f) "${(fileTransferState.progress * 100).toInt()}%" else "...",
                      color = cardColor,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                      fontFamily = FontFamily.Monospace
                    )
                  }
                  IconButton(
                    onClick = { viewModel.openFileTransferDialog() },
                    modifier = Modifier.size(24.dp)
                  ) {
                    Icon(Icons.Default.OpenInFull, contentDescription = "Buka Detail", tint = cardColor, modifier = Modifier.size(14.dp))
                  }
                  if (!fileTransferState.isTransferring) {
                    IconButton(
                      onClick = { viewModel.clearFileTransferState() },
                      modifier = Modifier.size(24.dp)
                    ) {
                      Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary, modifier = Modifier.size(14.dp))
                    }
                  }
                }
              }

              if (fileTransferState.isTransferring) {
                if (fileTransferState.progress >= 0f) {
                  LinearProgressIndicator(
                    progress = { fileTransferState.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(5.dp)
                      .clip(RoundedCornerShape(3.dp)),
                    color = cardColor,
                    trackColor = CyberVoid
                  )
                } else {
                  LinearProgressIndicator(
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(5.dp)
                      .clip(RoundedCornerShape(3.dp)),
                    color = cardColor,
                    trackColor = CyberVoid
                  )
                }
              }

              Text(
                text = when {
                  fileTransferState.isSuccess -> "Tersimpan di: ${fileTransferState.destinationPath}. Ketuk kartu untuk melihat ringkasan."
                  fileTransferState.isError -> "Error: ${fileTransferState.errorMessage ?: fileTransferState.message}. Ketuk kartu untuk solusi."
                  else -> fileTransferState.message.ifBlank { "Sedang memproses transfer..." }
                },
                color = TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }

        // Files List View
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
        ) {
          if (isLoading) {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(32.dp))
                Text("Membaca isi direktori...", color = TextSecondary, fontSize = 11.sp)
              }
            }
          } else if (!isConnected) {
            AdbRemoteDisconnectedGuide(
              wirelessInputText = wirelessInputText,
              onWirelessInputChange = { wirelessInputText = it },
              onConnectWireless = { viewModel.connectWirelessAdbAndLoadFiles(wirelessInputText) },
              onOpenPairingDialog = { viewModel.setShowConnectDialog(true) },
              onScanUsb = { viewModel.refreshUsbDevices() },
              attachedUsbDevices = attachedUsbDevices,
              onConnectUsbDevice = { rawName ->
                viewModel.connectUsbDevice(rawName)
              }
            )
          } else if (filteredFiles.isEmpty()) {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(20.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.FolderOpen,
                  contentDescription = null,
                  tint = TextTertiary,
                  modifier = Modifier.size(42.dp)
                )
                Text(
                  text = tr("Folder ini kosong atau tidak ada file yang cocok", "This folder is empty or no matching files"),
                  color = TextSecondary,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  textAlign = TextAlign.Center
                )
                Text(
                  text = tr("Gunakan tombol 'Upload ke Target' untuk menambahkan file", "Use 'Upload to Target' to add files"),
                  color = TextTertiary,
                  fontSize = 10.5.sp,
                  textAlign = TextAlign.Center
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.spacedBy(4.dp),
              contentPadding = PaddingValues(bottom = 60.dp)
            ) {
              items(filteredFiles, key = { it.absolutePath }) { item ->
                val isThisItemDownloading = fileTransferState.isTransferring &&
                  fileTransferState.direction == com.example.model.TransferDirection.DOWNLOAD &&
                  fileTransferState.fileName == item.name

                RemoteFileItemRow(
                  item = item,
                  isDownloading = isThisItemDownloading,
                  onClick = {
                    if (item.isDirectory) {
                      viewModel.loadRemoteFiles(item.absolutePath)
                    } else {
                      val ext = item.name.substringAfterLast(".", "").lowercase()
                      if (listOf("txt", "sh", "prop", "json", "xml", "log", "rc", "cfg", "conf").contains(ext)) {
                        viewModel.viewRemoteTextFile(item.absolutePath, item.name)
                      } else {
                        viewModel.downloadRemoteFile(item)
                      }
                    }
                  },
                  onDownload = { viewModel.downloadRemoteFile(item) },
                  onViewText = { viewModel.viewRemoteTextFile(item.absolutePath, item.name) },
                  onRename = {
                    newRenameName = item.name
                    itemToRename = item
                  },
                  onDelete = { itemToDelete = item }
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun RemoteFileItemRow(
  item: RootFileItem,
  isDownloading: Boolean = false,
  onClick: () -> Unit,
  onDownload: () -> Unit,
  onViewText: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit
) {
  val ext = item.name.substringAfterLast(".", "").lowercase()
  val isTextDoc = listOf("txt", "sh", "prop", "json", "xml", "log", "rc", "cfg", "conf").contains(ext)
  val isArchive = listOf("zip", "7z", "tar", "gz", "tgz", "rar").contains(ext)
  val isApk = ext == "apk"
  val isImg = listOf("img", "bin", "iso").contains(ext)

  val icon = when {
    item.isDirectory -> Icons.Default.Folder
    isApk -> Icons.Default.Android
    isArchive -> Icons.Default.FolderZip
    isImg -> Icons.Default.Memory
    isTextDoc -> Icons.Default.Description
    else -> Icons.Default.InsertDriveFile
  }

  val iconColor = when {
    item.isDirectory -> NeonYellow
    isApk -> NeonGreen
    isArchive -> NeonPurple
    isImg -> NeonCyan
    isTextDoc -> NeonCyan
    else -> TextSecondary
  }

  val formattedSize = remember(item.sizeBytes) {
    if (item.isDirectory) ""
    else if (item.sizeBytes >= 1024 * 1024) "${String.format("%.1f", item.sizeBytes / (1024.0 * 1024.0))} MB"
    else if (item.sizeBytes >= 1024) "${item.sizeBytes / 1024} KB"
    else "${item.sizeBytes} B"
  }

  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(8.dp),
    color = CyberSurface,
    border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow.copy(alpha = 0.5f)),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(iconColor.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = iconColor,
          modifier = Modifier.size(18.dp)
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.name,
          color = TextPrimary,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (formattedSize.isNotEmpty()) {
            Text(
              text = formattedSize,
              color = NeonGreen,
              fontSize = 9.5.sp,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold
            )
          }
          if (item.permissions.isNotEmpty()) {
            Text(
              text = item.permissions,
              color = TextTertiary,
              fontSize = 9.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          if (item.lastModified.isNotEmpty()) {
            Text(
              text = item.lastModified,
              color = TextTertiary,
              fontSize = 9.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(6.dp))

      // Action Buttons (clean touch spacing without crowding)
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (!item.isDirectory) {
          IconButton(
            onClick = onDownload,
            enabled = !isDownloading,
            modifier = Modifier.size(34.dp)
          ) {
            if (isDownloading) {
              CircularProgressIndicator(
                color = NeonCyan,
                strokeWidth = 2.dp,
                modifier = Modifier.size(15.dp)
              )
            } else {
              Icon(
                imageVector = Icons.Default.Download,
                contentDescription = "Unduh ke folder Download HP",
                tint = NeonGreen,
                modifier = Modifier.size(17.dp)
              )
            }
          }
          if (isTextDoc) {
            IconButton(onClick = onViewText, modifier = Modifier.size(34.dp)) {
              Icon(Icons.Default.Visibility, contentDescription = "Lihat", tint = NeonCyan, modifier = Modifier.size(17.dp))
            }
          }
        }

        IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Ganti Nama", tint = TextSecondary, modifier = Modifier.size(16.dp))
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
          Icon(Icons.Default.DeleteOutline, contentDescription = "Hapus", tint = NeonRed.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
        }
      }
    }
  }
}

@Composable
private fun CompactFileSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = CyberSurfaceElevated,
    border = androidx.compose.foundation.BorderStroke(0.8.dp, BorderGlow.copy(alpha = 0.65f)),
    modifier = modifier
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Icon(
        imageVector = Icons.Default.Search,
        contentDescription = null,
        tint = TextTertiary,
        modifier = Modifier.size(16.dp)
      )
      Spacer(modifier = Modifier.width(8.dp))
      Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.CenterStart
      ) {
        if (query.isEmpty()) {
          Text(
            text = "Cari file di direktori ini...",
            color = TextTertiary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = TextStyle(
            color = TextPrimary,
            fontSize = 12.sp
          ),
          cursorBrush = SolidColor(NeonCyan),
          modifier = Modifier.fillMaxWidth()
        )
      }
      if (query.isNotEmpty()) {
        IconButton(
          onClick = { onQueryChange("") },
          modifier = Modifier.size(26.dp)
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Hapus pencarian",
            tint = TextSecondary,
            modifier = Modifier.size(14.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun AdbRemoteDisconnectedGuide(
  wirelessInputText: String,
  onWirelessInputChange: (String) -> Unit,
  onConnectWireless: () -> Unit,
  onOpenPairingDialog: () -> Unit,
  onScanUsb: () -> Unit,
  attachedUsbDevices: List<com.example.model.PhysicalUsbDevice>,
  onConnectUsbDevice: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Header Banner
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, NeonYellow.copy(alpha = 0.6f)),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(NeonYellow.copy(alpha = 0.15f)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Default.UsbOff,
            contentDescription = null,
            tint = NeonYellow,
            modifier = Modifier.size(24.dp)
          )
        }

        Text(
          text = tr("HP Target (ADB) Belum Terhubung", "Target Phone (ADB) Not Connected"),
          color = NeonYellow,
          fontSize = 14.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center
        )

        Text(
          text = tr(
            "File Manager ADB digunakan untuk menjelajahi, mengunggah, mengunduh, dan mengelola file di HP target lewat kabel USB OTG atau Wireless ADB (Wi-Fi).",
            "ADB File Manager lets you browse, upload, download, and manage files on a connected target phone via USB OTG or Wireless ADB (Wi-Fi)."
          ),
          color = TextSecondary,
          fontSize = 11.5.sp,
          textAlign = TextAlign.Center,
          lineHeight = 16.sp
        )
      }
    }

    // Wireless ADB Section
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Wifi, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("1. Hubungkan lewat Wireless ADB (Wi-Fi)", color = NeonPurple, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }

        Text(
          text = "Untuk Android 11+, lakukan Pairing 6 Digit dulu 1x sebelum memasukkan IP:Port Utama (atau pakai IP:5555 jika sudah adb tcpip).",
          color = TextTertiary,
          fontSize = 10.sp
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          OutlinedTextField(
            value = wirelessInputText,
            onValueChange = onWirelessInputChange,
            placeholder = { Text("192.168.43.10:39421 / :5555", color = TextTertiary, fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = NeonPurple,
              unfocusedBorderColor = BorderGlow.copy(alpha = 0.5f),
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary
            )
          )

          Button(
            onClick = onConnectWireless,
            colors = ButtonDefaults.buttonColors(containerColor = NeonPurpleDark),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
          ) {
            Icon(Icons.Default.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Hubungkan", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }

        OutlinedButton(
          onClick = onOpenPairingDialog,
          shape = RoundedCornerShape(8.dp),
          border = androidx.compose.foundation.BorderStroke(0.75.dp, NeonYellow.copy(alpha = 0.6f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonYellow),
          modifier = Modifier.fillMaxWidth()
        ) {
          Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            "Pairing 6 Digit (Android 11+) & Scan Otomatis",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
          )
        }
      }
    }

    // USB OTG Section
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = CyberSurface,
      border = androidx.compose.foundation.BorderStroke(0.5.dp, BorderGlow),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Usb, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("2. Hubungkan lewat Kabel USB OTG", color = NeonGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }

        Text(
          text = "Sambungkan kabel OTG dari HP ini ke HP kedua (pastikan USB Debugging aktif di HP kedua).",
          color = TextTertiary,
          fontSize = 10.sp
        )

        Button(
          onClick = onScanUsb,
          colors = ButtonDefaults.buttonColors(containerColor = NeonGreenDark),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Icon(Icons.Default.Search, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Pindai Perangkat USB OTG", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        if (attachedUsbDevices.isNotEmpty()) {
          Text(
            text = "Ditemukan ${attachedUsbDevices.size} Perangkat USB:",
            color = NeonGreen,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
          )
          attachedUsbDevices.forEach { usb ->
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = CyberSurfaceElevated,
              border = androidx.compose.foundation.BorderStroke(0.5.dp, NeonGreen.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(usb.productName?.ifBlank { usb.deviceName } ?: usb.deviceName, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                  Text("VID: 0x${Integer.toHexString(usb.vendorId).uppercase()} | PID: 0x${Integer.toHexString(usb.productId).uppercase()}", color = TextTertiary, fontSize = 9.sp)
                }
                Button(
                  onClick = { onConnectUsbDevice(usb.deviceName) },
                  colors = ButtonDefaults.buttonColors(containerColor = NeonGreen),
                  shape = RoundedCornerShape(6.dp),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                  Text("Sambungkan", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }
  }
}

