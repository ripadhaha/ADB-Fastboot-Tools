package com.example.ui.screens

import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ApkInstallSourceMode
import com.example.model.AppPackage
import com.example.model.ConnectionMode
import com.example.model.HostInstalledApp
import com.example.service.ShizukuStatus
import com.example.ui.components.ApkFileIcon
import com.example.ui.components.AppPackageIcon
import com.example.ui.components.BootManagerView
import com.example.ui.components.FileTransferProgressDialog
import com.example.ui.components.FuturisticCard
import com.example.ui.components.FuturisticSectionHeader
import com.example.ui.components.ShizukuServiceBanner
import com.example.ui.components.TargetDeviceDetailsCard
import com.example.ui.components.TopTabChoiceBar
import com.example.ui.theme.*
import com.example.viewmodel.AdbTopTab
import com.example.viewmodel.DebloaterTargetMode
import com.example.viewmodel.MainViewModel

@Composable
fun AdbScreen(
  viewModel: MainViewModel,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

  val adbTopTab by viewModel.adbTopTab.collectAsState()
  val debloaterTarget by viewModel.debloaterTarget.collectAsState()
  val shizukuStatus by viewModel.shizukuStatus.collectAsState()
  val localPackages by viewModel.localPackages.collectAsState()
  val remotePackages by viewModel.packages.collectAsState()
  val searchQuery by viewModel.packageSearchQuery.collectAsState()
  val filter by viewModel.packageFilter.collectAsState()
  val isRefreshing by viewModel.isRefreshingPackages.collectAsState()

  // APK Install State (USB/Remote target mode)
  val selectedApkUri by viewModel.selectedApkUri.collectAsState()
  val selectedApkName by viewModel.selectedApkName.collectAsState()
  val selectedApkSize by viewModel.selectedApkSize.collectAsState()
  val isInstallingApk by viewModel.isInstallingApk.collectAsState()
  val apkInstallProgress by viewModel.apkInstallProgress.collectAsState()
  val apkInstallMessage by viewModel.apkInstallMessage.collectAsState()
  val apkSourceMode by viewModel.apkInstallSourceMode.collectAsState()
  val hostInstalledApps by viewModel.hostInstalledApps.collectAsState()
  val isLoadingHostApps by viewModel.isLoadingHostApps.collectAsState()
  val selectedHostApp by viewModel.selectedHostApp.collectAsState()
  val device by viewModel.device.collectAsState()
  val targetDeviceSpecs by viewModel.targetDeviceSpecs.collectAsState()
  val fileTransferState by viewModel.fileTransferState.collectAsState()
  val showFileTransferDialog by viewModel.showFileTransferDialog.collectAsState()

  val isRemoteAdbConnected = device.mode == ConnectionMode.ADB_USB ||
    device.mode == ConnectionMode.ADB_WIFI
  val isTargetConnected = isRemoteAdbConnected ||
    device.mode == ConnectionMode.FASTBOOT_USB
  val isRemoteDisconnected = debloaterTarget == DebloaterTargetMode.REMOTE && !isRemoteAdbConnected

  var showApkSection by remember { mutableStateOf(false) }
  var packageToUninstall by remember { mutableStateOf<AppPackage?>(null) }
  var packageToClearData by remember { mutableStateOf<AppPackage?>(null) }
  var selectedPackages by remember { mutableStateOf(setOf<String>()) }
  var showBatchUninstallDialog by remember { mutableStateOf(false) }
  var showBatchClearDataDialog by remember { mutableStateOf(false) }

  LaunchedEffect(debloaterTarget, isRemoteAdbConnected) {
    selectedPackages = emptySet()
  }

  // SAF APK Picker
  val apkPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      var displayName = "aplikasi.apk"
      var size = 0L
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
          if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: displayName
          if (sizeIndex != -1) size = cursor.getLong(sizeIndex).coerceAtLeast(1024)
        }
      }
      viewModel.setApkFile(uri, displayName, size)
      showApkSection = true
    }
  }

  // Active package list based on selected target mode (strictly empty for remote when not connected via USB/Wi-Fi)
  val activePackageList = when (debloaterTarget) {
    DebloaterTargetMode.LOCAL -> localPackages
    DebloaterTargetMode.REMOTE -> if (isRemoteAdbConnected) remotePackages else emptyList()
  }

  // Filtered packages
  val filteredPackages = remember(activePackageList, searchQuery, filter) {
    activePackageList.filter { pkg ->
      val matchesSearch = pkg.appName.contains(searchQuery, ignoreCase = true) ||
          pkg.packageName.contains(searchQuery, ignoreCase = true)

      val matchesFilter = when (filter) {
        "SYSTEM" -> pkg.isSystemApp
        "USER" -> !pkg.isSystemApp
        "DISABLED" -> !pkg.isEnabled
        else -> true
      }

      matchesSearch && matchesFilter
    }
  }

  // Confirmation dialog for debloating package
  packageToUninstall?.let { pkg ->
    AlertDialog(
      onDismissRequest = { packageToUninstall = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.WarningAmber, contentDescription = null, tint = NeonRed)
          Spacer(modifier = Modifier.width(8.dp))
          Text(tr("Debloat Aplikasi?", "Debloat App?"), color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = tr(
              "Anda akan menghapus ${pkg.appName} (${pkg.packageName}) untuk User 0.",
              "You are about to remove ${pkg.appName} (${pkg.packageName}) for User 0."
            ),
            color = TextPrimary,
            fontSize = 13.sp
          )
          Text(
            text = if (debloaterTarget == DebloaterTargetMode.LOCAL) {
              tr(
                "Aplikasi ini akan di-uninstall langsung dari HP ini melalui Shizuku / Root.",
                "This app will be uninstalled directly from this device via Shizuku / Root."
              )
            } else {
              tr(
                "Aplikasi akan di-uninstall dari HP target yang terhubung via ADB.",
                "This app will be uninstalled from the connected target device via ADB."
              )
            },
            color = TextSecondary,
            fontSize = 12.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.debloatPackage(pkg)
            selectedPackages = selectedPackages - pkg.packageName
            packageToUninstall = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRedDark),
          shape = RoundedCornerShape(10.dp)
        ) {
          Text(tr("Ya, Uninstall Sekarang", "Yes, Uninstall Now"), color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { packageToUninstall = null }) {
          Text(tr("Batal", "Cancel"), color = TextSecondary)
        }
      }
    )
  }

  // Confirmation dialog for clearing package data
  packageToClearData?.let { pkg ->
    AlertDialog(
      onDismissRequest = { packageToClearData = null },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, tint = NeonYellow)
          Spacer(modifier = Modifier.width(8.dp))
          Text(tr("Hapus Data Aplikasi?", "Clear App Data?"), color = NeonYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = tr(
              "Seluruh cache, data lokal, akun, dan pengaturan ${pkg.appName} (${pkg.packageName}) akan dibersihkan (pm clear).",
              "All cache, local data, accounts, and settings for ${pkg.appName} (${pkg.packageName}) will be wiped (pm clear)."
            ),
            color = TextPrimary,
            fontSize = 13.sp
          )
          Text(
            text = if (debloaterTarget == DebloaterTargetMode.LOCAL) {
              tr(
                "Data akan dibersihkan langsung di HP ini via Shizuku / Root.",
                "Data will be cleared directly on this device via Shizuku / Root."
              )
            } else {
              tr(
                "Data akan dibersihkan pada HP target via ADB.",
                "Data will be cleared on the target device via ADB."
              )
            },
            color = TextSecondary,
            fontSize = 12.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearAppData(pkg)
            packageToClearData = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark),
          shape = RoundedCornerShape(10.dp)
        ) {
          Text("Ya, Bersihkan Data", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { packageToClearData = null }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // Batch Uninstall confirmation dialog
  if (showBatchUninstallDialog) {
    AlertDialog(
      onDismissRequest = { showBatchUninstallDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = NeonRed)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Batch Uninstall (${selectedPackages.size} Aplikasi)?", color = NeonRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Aplikasi berikut akan di-uninstall sekaligus untuk User 0:",
            color = TextPrimary,
            fontSize = 13.sp
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 140.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(CyberSurfaceElevated)
              .padding(8.dp)
              .verticalScroll(rememberScrollState())
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              selectedPackages.forEach { pkgName ->
                Text(
                  text = "• $pkgName",
                  color = TextSecondary,
                  fontSize = 11.sp,
                  fontFamily = FontFamily.Monospace
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.batchUninstallPackages(selectedPackages) {
              selectedPackages = emptySet()
            }
            showBatchUninstallDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonRedDark),
          shape = RoundedCornerShape(10.dp)
        ) {
          Text("Ya, Uninstall Semua", color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showBatchUninstallDialog = false }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // Batch Clear Data confirmation dialog
  if (showBatchClearDataDialog) {
    AlertDialog(
      onDismissRequest = { showBatchClearDataDialog = false },
      containerColor = CyberSurface,
      shape = RoundedCornerShape(16.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, tint = NeonYellow)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Batch Hapus Data (${selectedPackages.size} Aplikasi)?", color = NeonYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Seluruh cache dan data untuk ${selectedPackages.size} aplikasi yang dipilih akan dibersihkan bersih (pm clear).",
            color = TextPrimary,
            fontSize = 13.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.batchClearDataPackages(selectedPackages) {
              selectedPackages = emptySet()
            }
            showBatchClearDataDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = NeonYellowDark),
          shape = RoundedCornerShape(10.dp)
        ) {
          Text("Ya, Bersihkan Data", color = Color.Black, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showBatchClearDataDialog = false }) {
          Text("Batal", color = TextSecondary)
        }
      }
    )
  }

  // Progress & Cancel dialog for Download APK / Install to This Phone when not in File Manager tab
  if (adbTopTab != AdbTopTab.FILE_MANAGER && showFileTransferDialog && fileTransferState.isVisible) {
    FileTransferProgressDialog(
      transferState = fileTransferState,
      onDismiss = { viewModel.dismissFileTransferDialog() },
      onCancel = { viewModel.cancelActiveFileTransfer() }
    )
  }

  BoxWithConstraints(
    modifier = modifier.fillMaxSize()
  ) {
    val isWide = maxWidth >= 600.dp
    val isExpandedTablet = maxWidth >= 880.dp

    Column(
      modifier = Modifier.fillMaxSize()
    ) {
      // Auto-appearing Detail Perangkat Target at the very top whenever target connects in ADB or Fastboot mode (auto-hide before use)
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
          maxExpandedHeight = if (isWide) 320.dp else 360.dp,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
        )
      }

      // Top selector bar: Aplikasi, File Manager, Boot Manager
      TopTabChoiceBar(
        tabs = listOf(
          Pair(tr("Aplikasi", "Apps"), Icons.Default.Apps),
          Pair("File", Icons.Default.Folder),
          Pair("Boot", Icons.Default.PowerSettingsNew)
        ),
        selectedIndex = when (adbTopTab) {
          AdbTopTab.DEBLOATER_APK -> 0
          AdbTopTab.FILE_MANAGER -> 1
          AdbTopTab.BOOT_MANAGER -> 2
        },
        activeColor = NeonCyan,
        onSelect = { idx ->
          viewModel.setAdbTopTab(
            when (idx) {
              0 -> AdbTopTab.DEBLOATER_APK
              1 -> AdbTopTab.FILE_MANAGER
              else -> AdbTopTab.BOOT_MANAGER
            }
          )
        },
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 6.dp)
      )

      when (adbTopTab) {
        AdbTopTab.FILE_MANAGER -> {
          RemoteFileManagerView(
            viewModel = viewModel,
            modifier = Modifier.fillMaxSize()
          )
        }
        AdbTopTab.BOOT_MANAGER -> {
          BootManagerView(
            device = device,
            onRebootTarget = { target -> viewModel.rebootDevice(target, isLocalShizuku = false) },
            onOpenConnectDialog = { viewModel.setShowConnectDialog(true) },
            modifier = Modifier.fillMaxSize()
          )
        }
        AdbTopTab.DEBLOATER_APK -> {
          if (isWide) {
            // -------------------------------------------------------------
            // TABLET / LANDSCAPE MODE: Proportional 2-Column Layout
            // -------------------------------------------------------------
            val leftWeight = if (isExpandedTablet) 0.36f else 0.42f
            val rightWeight = 1f - leftWeight

            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
              // Left Controls Sidebar (Proportional, Scrollable)
              Column(
                modifier = Modifier
                  .weight(leftWeight)
                  .fillMaxHeight()
                  .verticalScroll(rememberScrollState())
                  .padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                DebloaterModeSwitcher(
                  debloaterTarget = debloaterTarget,
                  onSelectTarget = { viewModel.setDebloaterTarget(it) }
                )

                if (debloaterTarget == DebloaterTargetMode.LOCAL && !shizukuStatus.isOperable) {
                  ShizukuServiceBanner(
                    shizukuStatus = shizukuStatus,
                    permissionHint = tr(
                      "Berikan izin Shizuku agar aplikasi dapat menonaktifkan atau uninstall paket lokal.",
                      "Grant Shizuku permission to disable or uninstall local packages."
                    ),
                    inactiveHint = tr(
                      "Jalankan Shizuku melalui wireless debugging untuk debloat & kelola aplikasi lokal.",
                      "Start Shizuku via Wireless Debugging to debloat & manage local apps."
                    ),
                    onRequestPermission = { viewModel.requestShizukuPermission() },
                    onOpenShizuku = { viewModel.openShizukuApp() },
                    onRefresh = { viewModel.refreshShizukuStatus() }
                  )
                }

                if (debloaterTarget == DebloaterTargetMode.REMOTE) {
                  ApkInstallerSection(
                    showApkSection = showApkSection,
                    onToggleApkSection = { showApkSection = !showApkSection },
                    sourceMode = apkSourceMode,
                    onSelectSourceMode = { viewModel.setApkInstallSourceMode(it) },
                    selectedApkUri = selectedApkUri,
                    selectedApkName = selectedApkName,
                    selectedApkSize = selectedApkSize,
                    hostInstalledApps = hostInstalledApps,
                    isLoadingHostApps = isLoadingHostApps,
                    selectedHostApp = selectedHostApp,
                    onSelectHostApp = { viewModel.selectHostAppForInstall(it) },
                    onRefreshHostApps = { viewModel.loadHostInstalledApps() },
                    isInstallingApk = isInstallingApk,
                    apkInstallProgress = apkInstallProgress,
                    apkInstallMessage = apkInstallMessage,
                    onPickApk = { apkPicker.launch(arrayOf("*/*")) },
                    onInstallApkFile = { viewModel.installSelectedApk() },
                    onInstallHostApp = { viewModel.installSelectedHostAppToTarget() },
                    onCancelApkInstall = { viewModel.cancelApkInstall() }
                  )
                }

                PackageSearchBox(
                  searchQuery = searchQuery,
                  onSearchChange = { viewModel.setPackageSearch(it) }
                )

                PackageFilterChips(
                  filter = filter,
                  onFilterSelect = { viewModel.setPackageFilter(it) }
                )
              }

              // Right Pane: Package List with full vertical height
              Column(
                modifier = Modifier
                  .weight(rightWeight)
                  .fillMaxHeight()
                  .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                PackageListHeader(
                  debloaterTarget = debloaterTarget,
                  totalCount = activePackageList.size,
                  displayedCount = filteredPackages.size,
                  isRefreshing = isRefreshing,
                  selectedCount = selectedPackages.size,
                  onSelectAll = { selectedPackages = filteredPackages.map { it.packageName }.toSet() },
                  onClearAll = { selectedPackages = emptySet() },
                  onRefresh = { viewModel.refreshPackages() }
                )

              if (selectedPackages.isNotEmpty()) {
                BatchActionBar(
                  selectedCount = selectedPackages.size,
                  onClearSelection = { selectedPackages = emptySet() },
                  onBatchClearData = { showBatchClearDataDialog = true },
                  onBatchUninstall = { showBatchUninstallDialog = true }
                )
              }

              PackageListContent(
                filteredPackages = filteredPackages,
                selectedPackages = selectedPackages,
                isRemoteMode = debloaterTarget == DebloaterTargetMode.REMOTE,
                isRemoteDisconnected = isRemoteDisconnected,
                isRefreshing = isRefreshing,
                onConnectRemote = { viewModel.setShowConnectDialog(true) },
                onToggleSelect = { pkgName ->
                  selectedPackages = if (selectedPackages.contains(pkgName)) {
                    selectedPackages - pkgName
                  } else {
                    selectedPackages + pkgName
                  }
                },
                onInstallToHost = { viewModel.installTargetAppToHost(it) },
                onDownloadApk = { viewModel.downloadTargetAppApk(it) },
                onToggle = { pkg ->
                  if (pkg.isEnabled) viewModel.disablePackage(pkg) else viewModel.enablePackage(pkg)
                },
                onClearData = { packageToClearData = it },
                onFreeze = { viewModel.freezePackage(it) },
                onUninstall = { packageToUninstall = it },
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f),
                bottomPadding = 20.dp
              )
            }
          }
        } else {
          // -------------------------------------------------------------
          // PORTRAIT MODE: Unified Full-Screen Scrollable Layout
          // -------------------------------------------------------------
          LazyColumn(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 90.dp)
          ) {
            item {
              DebloaterModeSwitcher(
                debloaterTarget = debloaterTarget,
                onSelectTarget = { viewModel.setDebloaterTarget(it) }
              )
            }

            if (debloaterTarget == DebloaterTargetMode.LOCAL && !shizukuStatus.isOperable) {
              item {
                ShizukuServiceBanner(
                  shizukuStatus = shizukuStatus,
                  permissionHint = tr(
                    "Berikan izin Shizuku agar aplikasi dapat menonaktifkan atau uninstall paket lokal.",
                    "Grant Shizuku permission to disable or uninstall local packages."
                  ),
                  inactiveHint = tr(
                    "Jalankan Shizuku melalui wireless debugging untuk debloat & kelola aplikasi lokal.",
                    "Start Shizuku via Wireless Debugging to debloat & manage local apps."
                  ),
                  onRequestPermission = { viewModel.requestShizukuPermission() },
                  onOpenShizuku = { viewModel.openShizukuApp() },
                  onRefresh = { viewModel.refreshShizukuStatus() }
                )
              }
            }

            if (debloaterTarget == DebloaterTargetMode.REMOTE) {
              item {
                ApkInstallerSection(
                  showApkSection = showApkSection,
                  onToggleApkSection = { showApkSection = !showApkSection },
                  sourceMode = apkSourceMode,
                  onSelectSourceMode = { viewModel.setApkInstallSourceMode(it) },
                  selectedApkUri = selectedApkUri,
                  selectedApkName = selectedApkName,
                  selectedApkSize = selectedApkSize,
                  hostInstalledApps = hostInstalledApps,
                  isLoadingHostApps = isLoadingHostApps,
                  selectedHostApp = selectedHostApp,
                  onSelectHostApp = { viewModel.selectHostAppForInstall(it) },
                  onRefreshHostApps = { viewModel.loadHostInstalledApps() },
                  isInstallingApk = isInstallingApk,
                  apkInstallProgress = apkInstallProgress,
                  apkInstallMessage = apkInstallMessage,
                  onPickApk = { apkPicker.launch(arrayOf("*/*")) },
                  onInstallApkFile = { viewModel.installSelectedApk() },
                  onInstallHostApp = { viewModel.installSelectedHostAppToTarget() },
                  onCancelApkInstall = { viewModel.cancelApkInstall() }
                )
              }
            }

            item {
              PackageSearchBox(
                searchQuery = searchQuery,
                onSearchChange = { viewModel.setPackageSearch(it) }
              )
            }

            item {
              PackageFilterChips(
                filter = filter,
                onFilterSelect = { viewModel.setPackageFilter(it) }
              )
            }

            item {
              PackageListHeader(
                debloaterTarget = debloaterTarget,
                totalCount = activePackageList.size,
                displayedCount = filteredPackages.size,
                isRefreshing = isRefreshing,
                selectedCount = selectedPackages.size,
                onSelectAll = { selectedPackages = filteredPackages.map { it.packageName }.toSet() },
                onClearAll = { selectedPackages = emptySet() },
                onRefresh = { viewModel.refreshPackages() }
              )
            }

            if (selectedPackages.isNotEmpty()) {
              item {
                BatchActionBar(
                  selectedCount = selectedPackages.size,
                  onClearSelection = { selectedPackages = emptySet() },
                  onBatchClearData = { showBatchClearDataDialog = true },
                  onBatchUninstall = { showBatchUninstallDialog = true }
                )
              }
            }

            if (isRemoteDisconnected) {
              item {
                RemoteAdbDisconnectedAppsState(
                  onOpenConnect = { viewModel.setShowConnectDialog(true) },
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                )
              }
            } else if (filteredPackages.isEmpty()) {
              item {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                  contentAlignment = Alignment.Center
                ) {
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                      Icons.Default.SearchOff,
                      contentDescription = null,
                      tint = TextTertiary,
                      modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                      text = if (isRefreshing) {
                        tr("Sedang membaca daftar aplikasi...", "Loading installed apps...")
                      } else {
                        tr("Tidak ada aplikasi yang cocok.", "No matching apps found.")
                      },
                      color = TextSecondary,
                      fontSize = 11.sp
                    )
                  }
                }
              }
            } else {
              items(
                items = filteredPackages,
                key = { it.packageName }
              ) { pkg ->
                PackageItemCard(
                  pkg = pkg,
                  isSelected = selectedPackages.contains(pkg.packageName),
                  isRemoteMode = debloaterTarget == DebloaterTargetMode.REMOTE,
                  onToggleSelect = {
                    selectedPackages = if (selectedPackages.contains(pkg.packageName)) {
                      selectedPackages - pkg.packageName
                    } else {
                      selectedPackages + pkg.packageName
                    }
                  },
                  onInstallToHost = { viewModel.installTargetAppToHost(pkg) },
                  onDownloadApk = { viewModel.downloadTargetAppApk(pkg) },
                  onToggle = {
                    if (pkg.isEnabled) viewModel.disablePackage(pkg) else viewModel.enablePackage(pkg)
                  },
                  onClearData = { packageToClearData = pkg },
                  onFreeze = { viewModel.freezePackage(pkg) },
                  onUninstall = { packageToUninstall = pkg }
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
private fun DebloaterModeSwitcher(
  debloaterTarget: DebloaterTargetMode,
  onSelectTarget: (DebloaterTargetMode) -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 6.dp, bottom = 2.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(CyberSurfaceElevated)
      .border(1.dp, BorderGlow, RoundedCornerShape(12.dp))
      .padding(3.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    val isLocal = debloaterTarget == DebloaterTargetMode.LOCAL
    Box(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(9.dp))
        .background(if (isLocal) NeonCyan.copy(alpha = 0.25f) else Color.Transparent)
        .border(1.dp, if (isLocal) NeonCyan else Color.Transparent, RoundedCornerShape(9.dp))
        .clickable { onSelectTarget(DebloaterTargetMode.LOCAL) }
        .padding(vertical = 8.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.Smartphone,
          contentDescription = null,
          tint = if (isLocal) NeonCyan else TextSecondary,
          modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = tr("Lokal (HP Ini - Shizuku)", "Local (This Phone - Shizuku)"),
          color = if (isLocal) NeonCyan else TextSecondary,
          fontSize = 11.sp,
          fontWeight = if (isLocal) FontWeight.Bold else FontWeight.Medium
        )
      }
    }

    val isRemote = debloaterTarget == DebloaterTargetMode.REMOTE
    Box(
      modifier = Modifier
        .weight(1f)
        .clip(RoundedCornerShape(9.dp))
        .background(if (isRemote) NeonPurple.copy(alpha = 0.25f) else Color.Transparent)
        .border(1.dp, if (isRemote) NeonPurple else Color.Transparent, RoundedCornerShape(9.dp))
        .clickable { onSelectTarget(DebloaterTargetMode.REMOTE) }
        .padding(vertical = 8.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.Usb,
          contentDescription = null,
          tint = if (isRemote) NeonPurple else TextSecondary,
          modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = tr("HP Terhubung (USB/WiFi)", "Connected Device (USB/WiFi)"),
          color = if (isRemote) NeonPurple else TextSecondary,
          fontSize = 11.sp,
          fontWeight = if (isRemote) FontWeight.Bold else FontWeight.Medium
        )
      }
    }
  }
}

@Composable
private fun ApkInstallerSection(
  showApkSection: Boolean,
  onToggleApkSection: () -> Unit,
  sourceMode: ApkInstallSourceMode,
  onSelectSourceMode: (ApkInstallSourceMode) -> Unit,
  selectedApkUri: Uri?,
  selectedApkName: String?,
  selectedApkSize: Long,
  hostInstalledApps: List<HostInstalledApp>,
  isLoadingHostApps: Boolean,
  selectedHostApp: HostInstalledApp?,
  onSelectHostApp: (HostInstalledApp?) -> Unit,
  onRefreshHostApps: () -> Unit,
  isInstallingApk: Boolean,
  apkInstallProgress: Float,
  apkInstallMessage: String?,
  onPickApk: () -> Unit,
  onInstallApkFile: () -> Unit,
  onInstallHostApp: () -> Unit,
  onCancelApkInstall: () -> Unit
) {
  var hostAppQuery by remember { mutableStateOf("") }
  var showSystemHostApps by remember { mutableStateOf(false) }

  val filteredHostApps = remember(hostInstalledApps, hostAppQuery, showSystemHostApps) {
    hostInstalledApps.filter { app ->
      val matchSystem = showSystemHostApps || !app.isSystemApp
      val matchQuery = hostAppQuery.isBlank() ||
        app.appName.contains(hostAppQuery, ignoreCase = true) ||
        app.packageName.contains(hostAppQuery, ignoreCase = true)
      matchSystem && matchQuery
    }
  }

  FuturisticCard(glowColor = if (showApkSection) NeonCyan else BorderGlow) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("apk_installer_header")
          .clickable(onClick = onToggleApkSection),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.InstallMobile, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "PASANG FILE APK KE TARGET (USB)",
            color = NeonCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
          )
        }
        Icon(
          imageVector = if (showApkSection) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(18.dp)
        )
      }

      AnimatedVisibility(visible = showApkSection) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "Pasang aplikasi ke HP target melalui USB OTG / Wireless ADB dari file .apk atau langsung dari aplikasi yang terpasang di HP ini.",
            color = TextSecondary,
            fontSize = 10.sp
          )

          // Source Mode Switcher: File Manager vs Installed Apps on this HP
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CyberSurfaceElevated)
              .border(0.6.dp, BorderGlow, RoundedCornerShape(10.dp))
              .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            val isFileMode = sourceMode == ApkInstallSourceMode.FILE_MANAGER
            Box(
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isFileMode) NeonCyan.copy(alpha = 0.22f) else Color.Transparent)
                .border(1.dp, if (isFileMode) NeonCyan else Color.Transparent, RoundedCornerShape(8.dp))
                .testTag("apk_source_file_manager")
                .clickable { onSelectSourceMode(ApkInstallSourceMode.FILE_MANAGER) }
                .padding(vertical = 8.dp, horizontal = 6.dp),
              contentAlignment = Alignment.Center
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.FolderOpen,
                  contentDescription = null,
                  tint = if (isFileMode) NeonCyan else TextSecondary,
                  modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "File Manager (.apk)",
                  color = if (isFileMode) NeonCyan else TextSecondary,
                  fontSize = 10.5.sp,
                  fontWeight = if (isFileMode) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }

            val isInstalledMode = sourceMode == ApkInstallSourceMode.INSTALLED_APPS
            Box(
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isInstalledMode) NeonPurple.copy(alpha = 0.24f) else Color.Transparent)
                .border(1.dp, if (isInstalledMode) NeonPurple else Color.Transparent, RoundedCornerShape(8.dp))
                .testTag("apk_source_installed_apps")
                .clickable { onSelectSourceMode(ApkInstallSourceMode.INSTALLED_APPS) }
                .padding(vertical = 8.dp, horizontal = 6.dp),
              contentAlignment = Alignment.Center
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.Apps,
                  contentDescription = null,
                  tint = if (isInstalledMode) NeonPurple else TextSecondary,
                  modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "Aplikasi HP Ini",
                  color = if (isInstalledMode) NeonPurple else TextSecondary,
                  fontSize = 10.5.sp,
                  fontWeight = if (isInstalledMode) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
            }
          }

          if (sourceMode == ApkInstallSourceMode.FILE_MANAGER) {
            // Option 1: Pick .apk from File Manager
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CyberSurfaceElevated)
                .border(1.dp, if (selectedApkUri != null) NeonCyan else BorderGlow, RoundedCornerShape(10.dp))
                .testTag("pick_apk_file_button")
                .clickable(onClick = onPickApk)
                .padding(10.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              ApkFileIcon(
                apkUri = selectedApkUri,
                size = 38.dp
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = selectedApkName ?: tr("Pilih File APK dari File Manager", "Pick APK File from File Manager"),
                  color = TextPrimary,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Text(
                  text = if (selectedApkUri != null) {
                    tr("Ukuran: ${selectedApkSize / 1024} KB", "Size: ${selectedApkSize / 1024} KB")
                  } else {
                    tr("Tekan untuk memilih file .apk dari memori HP ini", "Tap to select an .apk file from this phone")
                  },
                  color = if (selectedApkUri != null) NeonGreen else TextSecondary,
                  fontSize = 10.sp
                )
              }
              Icon(Icons.Default.FileOpen, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
            }
          } else {
            // Option 2: Pick an App Installed on This Host Phone
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              OutlinedTextField(
                value = hostAppQuery,
                onValueChange = { hostAppQuery = it },
                placeholder = { Text("Cari aplikasi di HP ini...", fontSize = 10.5.sp, color = TextTertiary) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp),
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = NeonPurple,
                  unfocusedBorderColor = BorderGlow,
                  focusedTextColor = TextPrimary,
                  unfocusedTextColor = TextPrimary
                )
              )
              IconButton(
                onClick = onRefreshHostApps,
                modifier = Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.6.dp, BorderGlow, RoundedCornerShape(8.dp))
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Segarkan aplikasi HP ini", tint = NeonPurple, modifier = Modifier.size(17.dp))
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "${filteredHostApps.size} aplikasi siap dikirim ke target USB",
                color = TextTertiary,
                fontSize = 10.sp
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(if (showSystemHostApps) NeonPurple.copy(alpha = 0.2f) else CyberSurfaceElevated)
                  .border(0.5.dp, if (showSystemHostApps) NeonPurple else BorderGlow, RoundedCornerShape(6.dp))
                  .clickable { showSystemHostApps = !showSystemHostApps }
                  .padding(horizontal = 8.dp, vertical = 4.dp)
              ) {
                Text(
                  text = if (showSystemHostApps) "Semua App" else "App User",
                  color = if (showSystemHostApps) NeonPurple else TextSecondary,
                  fontSize = 9.5.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }

            if (isLoadingHostApps) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
              ) {
                CircularProgressIndicator(color = NeonPurple, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Memindai aplikasi terpasang di HP ini...", color = TextSecondary, fontSize = 11.sp)
              }
            } else {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(max = 210.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(CyberSurfaceElevated)
                  .border(0.6.dp, BorderGlow, RoundedCornerShape(10.dp))
                  .verticalScroll(rememberScrollState())
                  .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
              ) {
                if (filteredHostApps.isEmpty()) {
                  Text(
                    text = "Tidak ada aplikasi yang cocok.",
                    color = TextTertiary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(12.dp)
                  )
                } else {
                  filteredHostApps.take(80).forEach { app ->
                    val isSel = selectedHostApp?.packageName == app.packageName
                    val sizeMb = String.format(java.util.Locale.US, "%.1f MB", app.totalSizeBytes / (1024.0 * 1024.0))
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) NeonPurple.copy(alpha = 0.22f) else CyberSurfaceElevated.copy(alpha = 0.5f))
                        .border(
                          width = if (isSel) 1.dp else 0.5.dp,
                          color = if (isSel) NeonPurple else BorderGlow.copy(alpha = 0.5f),
                          shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectHostApp(app) }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      AppPackageIcon(
                        packageName = app.packageName,
                        isSystemApp = app.isSystemApp,
                        isSelected = isSel,
                        size = 36.dp
                      )
                      Spacer(modifier = Modifier.width(10.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = app.appName,
                          color = TextPrimary,
                          fontSize = 11.5.sp,
                          fontWeight = FontWeight.Bold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                        Text(
                          text = "${app.packageName} • v${app.versionName}",
                          color = TextTertiary,
                          fontSize = 9.5.sp,
                          fontFamily = FontFamily.Monospace,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                      }
                      Spacer(modifier = Modifier.width(6.dp))
                      Column(horizontalAlignment = Alignment.End) {
                        Text(
                          text = sizeMb,
                          color = NeonCyan,
                          fontSize = 9.5.sp,
                          fontWeight = FontWeight.Bold,
                          fontFamily = FontFamily.Monospace
                        )
                        if (app.isSplitApk) {
                          Text(
                            text = "${app.apkPaths.size} SPLIT",
                            color = PlasmaAmber,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }

          if (isInstallingApk) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = apkInstallMessage ?: "Sedang memasang APK ke HP target...",
                color = NeonCyan,
                fontSize = 10.sp,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "${(apkInstallProgress * 100).toInt()}%",
                color = NeonCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
              )
            }
            LinearProgressIndicator(
              progress = { apkInstallProgress },
              modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
              color = if (sourceMode == ApkInstallSourceMode.FILE_MANAGER) NeonCyan else NeonPurple,
              trackColor = CyberSurfaceElevated
            )
          } else if (apkInstallMessage != null) {
            val isSuccess = apkInstallMessage.contains("berhasil", ignoreCase = true)
            val isCancelled = apkInstallMessage.contains("dibatalkan", ignoreCase = true)
            Text(
              text = apkInstallMessage,
              color = when {
                isSuccess -> NeonGreen
                isCancelled -> NeonYellow
                else -> NeonRed
              },
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }

          val canInstall = if (sourceMode == ApkInstallSourceMode.FILE_MANAGER) {
            selectedApkUri != null && !isInstallingApk
          } else {
            selectedHostApp != null && !isInstallingApk
          }

          if (isInstallingApk && apkInstallProgress < 1f) {
            OutlinedButton(
              onClick = onCancelApkInstall,
              modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("cancel_apk_install_button"),
              shape = RoundedCornerShape(10.dp),
              colors = ButtonDefaults.outlinedButtonColors(
                containerColor = NeonRed.copy(alpha = 0.14f),
                contentColor = NeonRed
              ),
              border = androidx.compose.foundation.BorderStroke(1.dp, NeonRed.copy(alpha = 0.7f))
            ) {
              Icon(Icons.Default.Cancel, contentDescription = "Batalkan pemasangan APK", tint = NeonRed, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = tr("Batalkan Pemasangan (${(apkInstallProgress * 100).toInt()}%)", "Cancel Install (${(apkInstallProgress * 100).toInt()}%)"),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = NeonRed
              )
            }
          } else {
            Button(
              onClick = {
                if (sourceMode == ApkInstallSourceMode.FILE_MANAGER) {
                  onInstallApkFile()
                } else {
                  onInstallHostApp()
                }
              },
              enabled = canInstall,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("install_apk_target_button"),
              colors = ButtonDefaults.buttonColors(
                containerColor = if (sourceMode == ApkInstallSourceMode.FILE_MANAGER) NeonCyanDark else NeonPurpleDark
              ),
              shape = RoundedCornerShape(10.dp)
            ) {
              Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = when {
                  isInstallingApk -> "Menyelesaikan Pemasangan..."
                  sourceMode == ApkInstallSourceMode.INSTALLED_APPS && selectedHostApp != null ->
                    "Pasang '${selectedHostApp.appName}' ke Target (USB)"
                  sourceMode == ApkInstallSourceMode.INSTALLED_APPS ->
                    "Pilih Aplikasi Lalu Pasang ke Target (USB)"
                  else -> "Pasang File APK ke Target (USB)"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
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

@Composable
private fun PackageSearchBox(
  searchQuery: String,
  onSearchChange: (String) -> Unit
) {
  OutlinedTextField(
    value = searchQuery,
    onValueChange = onSearchChange,
    placeholder = { Text(tr("Cari nama app / package (facebook, google...)", "Search app / package name (facebook, google...)"), fontSize = 11.sp) },
    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp)) },
    trailingIcon = {
      if (searchQuery.isNotEmpty()) {
        IconButton(onClick = { onSearchChange("") }) {
          Icon(Icons.Default.Clear, contentDescription = tr("Hapus", "Clear"), tint = TextSecondary, modifier = Modifier.size(14.dp))
        }
      }
    },
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = NeonCyan,
      unfocusedBorderColor = BorderGlow,
      focusedTextColor = TextPrimary,
      unfocusedTextColor = TextPrimary,
      focusedContainerColor = CyberSurfaceElevated,
      unfocusedContainerColor = CyberSurfaceElevated
    ),
    singleLine = true
  )
}

@Composable
private fun PackageFilterChips(
  filter: String,
  onFilterSelect: (String) -> Unit
) {
  val filterOptions = listOf(
    "ALL" to tr("Semua", "All"),
    "SYSTEM" to tr("Sistem / Bloat", "System / Bloat"),
    "USER" to tr("Aplikasi User", "User Apps"),
    "DISABLED" to tr("Dinonaktifkan", "Disabled")
  )

  LazyRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    items(filterOptions) { (key, label) ->
      val isSelected = filter == key
      Box(
        modifier = Modifier
          .clip(RoundedCornerShape(8.dp))
          .background(if (isSelected) NeonCyan.copy(alpha = 0.25f) else CyberSurfaceElevated)
          .border(1.dp, if (isSelected) NeonCyan else BorderGlow, RoundedCornerShape(8.dp))
          .clickable { onFilterSelect(key) }
          .padding(horizontal = 10.dp, vertical = 5.dp)
      ) {
        Text(
          text = label,
          color = if (isSelected) NeonCyan else TextSecondary,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold
        )
      }
    }
  }
}

@Composable
private fun PackageListHeader(
  debloaterTarget: DebloaterTargetMode,
  totalCount: Int,
  displayedCount: Int,
  isRefreshing: Boolean,
  selectedCount: Int,
  onSelectAll: () -> Unit,
  onClearAll: () -> Unit,
  onRefresh: () -> Unit
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column {
        Text(
          text = if (debloaterTarget == DebloaterTargetMode.LOCAL) {
            tr("DAFTAR APLIKASI HP INI", "LOCAL DEVICE APPS")
          } else {
            tr("DAFTAR APLIKASI HP TARGET", "TARGET DEVICE APPS")
          },
          color = if (debloaterTarget == DebloaterTargetMode.LOCAL) NeonCyan else NeonPurple,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace
        )
        Text(
          text = tr("Total $totalCount paket ($displayedCount ditampilkan)", "Total $totalCount packages ($displayedCount shown)"),
          color = TextSecondary,
          fontSize = 10.sp
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (displayedCount > 0) {
          OutlinedButton(
            onClick = {
              if (selectedCount == displayedCount && displayedCount > 0) onClearAll() else onSelectAll()
            },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan),
            border = androidx.compose.foundation.BorderStroke(0.8.dp, NeonCyan.copy(alpha = 0.6f)),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.height(30.dp)
          ) {
            Icon(
              imageVector = if (selectedCount == displayedCount && displayedCount > 0) Icons.Default.Deselect else Icons.Default.SelectAll,
              contentDescription = null,
              modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (selectedCount == displayedCount && displayedCount > 0) tr("Batal Pilih", "Deselect") else tr("Pilih Semua", "Select All"),
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }

        Button(
          onClick = onRefresh,
          enabled = !isRefreshing,
          colors = ButtonDefaults.buttonColors(containerColor = CyberSurfaceElevated),
          shape = RoundedCornerShape(8.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
          modifier = Modifier.height(30.dp)
        ) {
          if (isRefreshing) {
            CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp)
            Spacer(modifier = Modifier.width(4.dp))
            Text("Membaca...", fontSize = 10.sp, color = NeonCyan)
          } else {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Refresh", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NeonCyan)
          }
        }
      }
    }
  }
}

@Composable
private fun BatchActionBar(
  selectedCount: Int,
  onClearSelection: () -> Unit,
  onBatchClearData: () -> Unit,
  onBatchUninstall: () -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = CyberSurfaceElevated,
    border = androidx.compose.foundation.BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
    shadowElevation = 8.dp
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(NeonCyan.copy(alpha = 0.2f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
          Text(
            text = "$selectedCount Dipilih",
            color = NeonCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
        TextButton(
          onClick = onClearSelection,
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
        ) {
          Text("Batal", color = TextSecondary, fontSize = 11.sp)
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
          onClick = onBatchClearData,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonYellow),
          border = androidx.compose.foundation.BorderStroke(1.dp, NeonYellow.copy(alpha = 0.6f)),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          modifier = Modifier.height(34.dp)
        ) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(13.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Hapus Data", fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        Button(
          onClick = onBatchUninstall,
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(containerColor = NeonRedDark),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.height(34.dp)
        ) {
          Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(13.dp), tint = Color.White)
          Spacer(modifier = Modifier.width(4.dp))
          Text("Uninstall", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
      }
    }
  }
}

@Composable
private fun RemoteAdbDisconnectedAppsState(
  onOpenConnect: () -> Unit,
  modifier: Modifier = Modifier
) {
  FuturisticCard(
    modifier = modifier,
    glowColor = NeonPurple.copy(alpha = 0.7f)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 18.dp, horizontal = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Box(
        modifier = Modifier
          .size(52.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(NeonPurple.copy(alpha = 0.16f))
          .border(1.dp, NeonPurple.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.UsbOff,
          contentDescription = null,
          tint = NeonPurple,
          modifier = Modifier.size(26.dp)
        )
      }

      Text(
        text = tr("Belum Ada HP Target Tersambung", "No Target Device Connected"),
        color = TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
      )

      Text(
        text = tr(
          "Daftar aplikasi HP target akan muncul setelah perangkat tersambung melalui USB OTG atau Wireless ADB (Wi-Fi).",
          "Target device apps will appear once a device is connected via USB OTG or Wireless ADB (Wi-Fi)."
        ),
        color = TextSecondary,
        fontSize = 11.5.sp,
        textAlign = TextAlign.Center
      )

      Button(
        onClick = onOpenConnect,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = NeonPurpleDark),
        modifier = Modifier.testTag("connect_remote_adb_button")
      ) {
        Icon(
          imageVector = Icons.Default.Usb,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = tr("Hubungkan USB / Wi-Fi", "Connect USB / Wi-Fi"),
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
      }
    }
  }
}

@Composable
private fun PackageListContent(
  filteredPackages: List<AppPackage>,
  selectedPackages: Set<String>,
  isRemoteMode: Boolean,
  isRemoteDisconnected: Boolean,
  isRefreshing: Boolean,
  onConnectRemote: () -> Unit,
  onToggleSelect: (String) -> Unit,
  onInstallToHost: (AppPackage) -> Unit,
  onDownloadApk: (AppPackage) -> Unit,
  onToggle: (AppPackage) -> Unit,
  onClearData: (AppPackage) -> Unit,
  onFreeze: (AppPackage) -> Unit,
  onUninstall: (AppPackage) -> Unit,
  modifier: Modifier = Modifier,
  bottomPadding: androidx.compose.ui.unit.Dp = 80.dp
) {
  if (isRemoteDisconnected) {
    Box(
      modifier = modifier,
      contentAlignment = Alignment.Center
    ) {
      RemoteAdbDisconnectedAppsState(
        onOpenConnect = onConnectRemote,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 420.dp)
      )
    }
  } else if (filteredPackages.isEmpty()) {
    Box(
      modifier = modifier,
      contentAlignment = Alignment.Center
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.SearchOff, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(36.dp))
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = if (isRefreshing) {
            tr("Sedang membaca daftar aplikasi...", "Loading installed apps...")
          } else {
            tr("Tidak ada aplikasi yang cocok.", "No matching apps found.")
          },
          color = TextSecondary,
          fontSize = 11.sp
        )
      }
    }
  } else {
    LazyColumn(
      modifier = modifier,
      verticalArrangement = Arrangement.spacedBy(6.dp),
      contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
      items(filteredPackages, key = { it.packageName }) { pkg ->
        PackageItemCard(
          pkg = pkg,
          isSelected = selectedPackages.contains(pkg.packageName),
          isRemoteMode = isRemoteMode,
          onToggleSelect = { onToggleSelect(pkg.packageName) },
          onInstallToHost = { onInstallToHost(pkg) },
          onDownloadApk = { onDownloadApk(pkg) },
          onToggle = { onToggle(pkg) },
          onClearData = { onClearData(pkg) },
          onFreeze = { onFreeze(pkg) },
          onUninstall = { onUninstall(pkg) }
        )
      }
    }
  }
}

@Composable
private fun PackageActionChipButton(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  accentColor: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  tag: String = ""
) {
  Row(
    modifier = modifier
      .heightIn(min = 34.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(accentColor.copy(alpha = 0.12f))
      .border(0.75.dp, accentColor.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
      .then(if (tag.isNotBlank()) Modifier.testTag(tag) else Modifier)
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = accentColor,
      modifier = Modifier.size(13.dp)
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = label,
      color = accentColor,
      fontSize = 9.5.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun PackageItemCard(
  pkg: AppPackage,
  isSelected: Boolean,
  isRemoteMode: Boolean,
  onToggleSelect: () -> Unit,
  onInstallToHost: () -> Unit,
  onDownloadApk: () -> Unit,
  onToggle: () -> Unit,
  onClearData: () -> Unit,
  onFreeze: () -> Unit,
  onUninstall: () -> Unit
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(if (isSelected) CyberSurfaceElevated else CyberSurface)
      .border(
        1.dp,
        if (isSelected) NeonCyan else if (pkg.isEnabled) BorderGlow else NeonRed.copy(alpha = 0.4f),
        RoundedCornerShape(10.dp)
      )
      .clickable { onToggleSelect() }
      .padding(10.dp)
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(
            checked = isSelected,
            onCheckedChange = { onToggleSelect() },
            colors = CheckboxDefaults.colors(
              checkedColor = NeonCyan,
              uncheckedColor = TextTertiary,
              checkmarkColor = CyberBackground
            ),
            modifier = Modifier.size(24.dp)
          )

          Spacer(modifier = Modifier.width(8.dp))

          AppPackageIcon(
            packageName = pkg.packageName,
            isSystemApp = pkg.isSystemApp,
            isEnabled = pkg.isEnabled,
            size = 40.dp
          )

          Spacer(modifier = Modifier.width(10.dp))

          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = pkg.appName,
                color = if (pkg.isEnabled) TextPrimary else TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Box(
                modifier = Modifier
                  .clip(RoundedCornerShape(4.dp))
                  .background(if (pkg.isSystemApp) NeonPurple.copy(alpha = 0.2f) else NeonGreen.copy(alpha = 0.2f))
                  .padding(horizontal = 5.dp, vertical = 1.dp)
              ) {
                Text(
                  text = if (pkg.isSystemApp) "SISTEM" else "USER",
                  color = if (pkg.isSystemApp) NeonPurple else NeonGreen,
                  fontSize = 8.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }
            Text(
              text = pkg.packageName,
              color = TextSecondary,
              fontSize = 10.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (pkg.isEnabled) NeonGreen.copy(alpha = 0.15f) else NeonRed.copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
          Text(
            text = if (pkg.isEnabled) "AKTIF" else "NONAKTIF",
            color = if (pkg.isEnabled) NeonGreen else NeonRed,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }

      // Row 1: Install (HP Target -> HP Ini), Download (APK), Nonaktifkan/Aktifkan
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (isRemoteMode) {
          PackageActionChipButton(
            label = "Install",
            icon = Icons.Default.InstallMobile,
            accentColor = NeonCyan,
            onClick = onInstallToHost,
            modifier = Modifier.weight(1f),
            tag = "pkg_install_${pkg.packageName}"
          )
        }

        PackageActionChipButton(
          label = "Download",
          icon = Icons.Default.Download,
          accentColor = NeonGreen,
          onClick = onDownloadApk,
          modifier = Modifier.weight(1f),
          tag = "pkg_download_${pkg.packageName}"
        )

        PackageActionChipButton(
          label = if (pkg.isEnabled) "Nonaktifkan" else "Aktifkan",
          icon = if (pkg.isEnabled) Icons.Default.PauseCircleOutline else Icons.Default.PlayCircleOutline,
          accentColor = if (pkg.isEnabled) NeonYellow else NeonGreen,
          onClick = onToggle,
          modifier = Modifier.weight(1f),
          tag = "pkg_toggle_${pkg.packageName}"
        )
      }

      // Row 2: Hapus Data, Bekukan, Uninstall
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        PackageActionChipButton(
          label = "Hapus Data",
          icon = Icons.Default.CleaningServices,
          accentColor = PlasmaAmber,
          onClick = onClearData,
          modifier = Modifier.weight(1f),
          tag = "pkg_clear_${pkg.packageName}"
        )

        PackageActionChipButton(
          label = "Bekukan",
          icon = Icons.Default.AcUnit,
          accentColor = NeonPurple,
          onClick = onFreeze,
          modifier = Modifier.weight(1f),
          tag = "pkg_freeze_${pkg.packageName}"
        )

        PackageActionChipButton(
          label = "Uninstall",
          icon = Icons.Default.DeleteOutline,
          accentColor = NeonRed,
          onClick = onUninstall,
          modifier = Modifier.weight(1f),
          tag = "pkg_uninstall_${pkg.packageName}"
        )
      }
    }
  }
}
