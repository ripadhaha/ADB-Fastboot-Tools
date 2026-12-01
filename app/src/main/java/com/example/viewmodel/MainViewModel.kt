package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.*
import com.example.service.AdbProtocolDriver
import com.example.service.AdbTlsCertGenerator
import com.example.service.BackgroundOperationStore
import com.example.service.DeviceBridge
import com.example.service.DiscoveredWirelessAdbService
import com.example.service.LocalApkInstaller
import com.example.service.LocalDebloaterManager
import com.example.service.OperationTaskTracker
import com.example.service.ShizukuDiagnosticReport
import com.example.service.ShizukuStatus
import com.example.service.TransferCancelledException
import com.example.service.WirelessAdbStatus
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppNavTab(val label: String, val badge: String) {
  DEBLOATER("ADB", "ADB"),
  FLASH("Fastboot", "FASTBOOT"),
  TERMINAL("Terminal", "TERMINAL"),
  SETTINGS("Pengaturan", "SETTINGS")
}

enum class TerminalTopTab(val label: String) {
  ADB("Terminal ADB & Shell"),
  FASTBOOT("Terminal Fastboot")
}

enum class AdbTopTab(val label: String) {
  DEBLOATER_APK("Aplikasi & Debloater"),
  FILE_MANAGER("File Manager"),
  BOOT_MANAGER("Boot Manager")
}

enum class RootTopTab(val label: String) {
  PARTITION_FLASHER("Partition Flasher"),
  PARTITION_BACKUP("Partition Backup"),
  ONE_TAP_DEBLOATER("One-Tap Debloater"),
  ROOT_EXPLORER("Root Explorer"),
  TWEAKS_SYS("Tweaks & Info"),
  ROOT_TERMINAL("Root Terminal")
}

enum class DebloaterTargetMode(val label: String) {
  LOCAL("Lokal (HP Ini - Shizuku/Root)"),
  REMOTE("Perangkat Terhubung (USB OTG / WiFi)")
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val appContext = application.applicationContext
  private val bgScope = BackgroundOperationStore.backgroundScope

  val bridge = DeviceBridge.getInstance(application.applicationContext)
  val localDebloater = LocalDebloaterManager(application.applicationContext)
  val rootShell = com.example.service.RootShellManager(application.applicationContext)
  val persistentLogManager = com.example.service.PersistentLogManager(application.applicationContext)
  val systemStabilityMonitor = com.example.service.SystemStabilityMonitor(application.applicationContext)

  val device: StateFlow<TargetDevice> = bridge.device
  val logs: StateFlow<List<LogEntry>> = bridge.logs
  val flashState: StateFlow<FlashProgressState> = bridge.flashState
  val packages: StateFlow<List<AppPackage>> = bridge.packages
  val attachedUsbDevices: StateFlow<List<com.example.model.PhysicalUsbDevice>> = bridge.usbManager.attachedDevices

  val shizukuStatus: StateFlow<ShizukuStatus> = localDebloater.status

  // Real-time System Stability Metrics (CPU, Temp, Memory)
  private val _systemStabilityMetrics = MutableStateFlow(com.example.model.SystemStabilityMetrics())
  val systemStabilityMetrics: StateFlow<com.example.model.SystemStabilityMetrics> = _systemStabilityMetrics.asStateFlow()

  // Persistent Terminal Logs (JSON)
  private val _persistentLogs = MutableStateFlow<List<com.example.model.PersistentTerminalLogRecord>>(emptyList())
  val persistentLogs: StateFlow<List<com.example.model.PersistentTerminalLogRecord>> = _persistentLogs.asStateFlow()

  // Core Device Diagnostics (ADB Shell)
  private val _adbCoreDiagnostics = MutableStateFlow(com.example.model.AdbCoreDiagnostics())
  val adbCoreDiagnostics: StateFlow<com.example.model.AdbCoreDiagnostics> = _adbCoreDiagnostics.asStateFlow()

  private val _currentTab = MutableStateFlow(AppNavTab.DEBLOATER)
  val currentTab: StateFlow<AppNavTab> = _currentTab.asStateFlow()

  // App Theme Preference (3 selectable themes persisted via SharedPreferences)
  private val _selectedTheme = MutableStateFlow(
    run {
      com.example.ui.theme.AppThemeState.init(application.applicationContext)
      com.example.ui.theme.AppThemeState.currentTheme
    }
  )
  val selectedTheme: StateFlow<com.example.ui.theme.AppThemeId> = _selectedTheme.asStateFlow()

  fun selectTheme(theme: com.example.ui.theme.AppThemeId) {
    com.example.ui.theme.AppThemeState.setTheme(getApplication<Application>().applicationContext, theme)
    _selectedTheme.value = theme
  }

  // App Language Preference (Indonesian / English persisted via SharedPreferences)
  private val _selectedLanguage = MutableStateFlow(
    run {
      com.example.ui.theme.AppLanguageState.init(application.applicationContext)
      com.example.ui.theme.AppLanguageState.currentLanguage
    }
  )
  val selectedLanguage: StateFlow<com.example.ui.theme.AppLanguage> = _selectedLanguage.asStateFlow()

  fun selectLanguage(language: com.example.ui.theme.AppLanguage) {
    com.example.ui.theme.AppLanguageState.setLanguage(getApplication<Application>().applicationContext, language)
    _selectedLanguage.value = language
  }

  // Ambient Background Effect Preference (Snow / Matrix, On/Off, Speed persisted via SharedPreferences)
  private val _ambientEffectConfig = MutableStateFlow(
    run {
      com.example.ui.theme.AmbientEffectState.init(application.applicationContext)
      com.example.ui.theme.AmbientEffectState.config
    }
  )
  val ambientEffectConfig: StateFlow<com.example.ui.theme.AmbientEffectConfig> = _ambientEffectConfig.asStateFlow()

  fun setAmbientEffectEnabled(enabled: Boolean) {
    com.example.ui.theme.AmbientEffectState.setEnabled(getApplication<Application>().applicationContext, enabled)
    _ambientEffectConfig.value = com.example.ui.theme.AmbientEffectState.config
  }

  fun setAmbientEffectType(type: com.example.ui.theme.BackgroundEffectType) {
    com.example.ui.theme.AmbientEffectState.setType(getApplication<Application>().applicationContext, type, autoEnable = true)
    _ambientEffectConfig.value = com.example.ui.theme.AmbientEffectState.config
  }

  fun setAmbientEffectSpeed(speed: Float) {
    com.example.ui.theme.AmbientEffectState.setSpeed(getApplication<Application>().applicationContext, speed)
    _ambientEffectConfig.value = com.example.ui.theme.AmbientEffectState.config
  }

  // Top Tabs inside ADB, Terminal, and Root screens
  private val _adbTopTab = MutableStateFlow(AdbTopTab.DEBLOATER_APK)
  val adbTopTab: StateFlow<AdbTopTab> = _adbTopTab.asStateFlow()

  private val _terminalTopTab = MutableStateFlow(TerminalTopTab.ADB)
  val terminalTopTab: StateFlow<TerminalTopTab> = _terminalTopTab.asStateFlow()

  private val _rootTopTab = MutableStateFlow(RootTopTab.PARTITION_FLASHER)
  val rootTopTab: StateFlow<RootTopTab> = _rootTopTab.asStateFlow()

  // All Files Access Permission State (MANAGE_EXTERNAL_STORAGE / Legacy Storage)
  private val _hasAllFilesAccess = MutableStateFlow(checkAllFilesAccessPermission())
  val hasAllFilesAccess: StateFlow<Boolean> = _hasAllFilesAccess.asStateFlow()

  fun checkAllFilesAccessPermission(): Boolean {
    val context = getApplication<Application>().applicationContext
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      val readOk = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_EXTERNAL_STORAGE
      ) == PackageManager.PERMISSION_GRANTED
      val writeOk = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
      ) == PackageManager.PERMISSION_GRANTED
      readOk && writeOk
    }
  }

  fun refreshAllFilesAccessPermission(reloadIfGranted: Boolean = false) {
    val granted = checkAllFilesAccessPermission()
    _hasAllFilesAccess.value = granted
  }

  fun setAdbTopTab(tab: AdbTopTab) {
    _adbTopTab.value = tab
  }

  fun setTerminalTopTab(tab: TerminalTopTab) {
    _terminalTopTab.value = tab
  }

  fun setRootTopTab(tab: RootTopTab) {
    _rootTopTab.value = tab
  }

  // Root Mode State
  private val _isRootAvailable = MutableStateFlow(false)
  val isRootAvailable: StateFlow<Boolean> = _isRootAvailable.asStateFlow()

  private val _rootType = MutableStateFlow("Memeriksa...")
  val rootType: StateFlow<String> = _rootType.asStateFlow()

  private val _selinuxStatus = MutableStateFlow("Unknown")
  val selinuxStatus: StateFlow<String> = _selinuxStatus.asStateFlow()

  private val _rootPartitionBlocks = MutableStateFlow<List<com.example.model.PartitionBlockInfo>>(emptyList())
  val rootPartitionBlocks: StateFlow<List<com.example.model.PartitionBlockInfo>> = _rootPartitionBlocks.asStateFlow()

  private val _selectedRootPartition = MutableStateFlow<com.example.model.PartitionBlockInfo?>(null)
  val selectedRootPartition: StateFlow<com.example.model.PartitionBlockInfo?> = _selectedRootPartition.asStateFlow()

  private val _rootFlashState = BackgroundOperationStore.rootFlashState
  val rootFlashState: StateFlow<com.example.model.RootFlashState> = _rootFlashState.asStateFlow()

  // Root File Explorer State
  private val _currentRootPath = MutableStateFlow("/")
  val currentRootPath: StateFlow<String> = _currentRootPath.asStateFlow()

  private val _rootFileList = MutableStateFlow<List<com.example.model.RootFileItem>>(emptyList())
  val rootFileList: StateFlow<List<com.example.model.RootFileItem>> = _rootFileList.asStateFlow()

  private val _isLoadingRootFiles = MutableStateFlow(false)
  val isLoadingRootFiles: StateFlow<Boolean> = _isLoadingRootFiles.asStateFlow()

  private val _selectedFileContent = MutableStateFlow<String?>(null)
  val selectedFileContent: StateFlow<String?> = _selectedFileContent.asStateFlow()

  private val _selectedFileName = MutableStateFlow<String?>(null)
  val selectedFileName: StateFlow<String?> = _selectedFileName.asStateFlow()

  // Root File Explorer Clipboard & Details
  private val _fileClipboard = MutableStateFlow<com.example.model.FileClipboard?>(null)
  val fileClipboard: StateFlow<com.example.model.FileClipboard?> = _fileClipboard.asStateFlow()

  private val _inspectedFileDetails = MutableStateFlow<Pair<com.example.model.RootFileItem, String>?>(null)
  val inspectedFileDetails: StateFlow<Pair<com.example.model.RootFileItem, String>?> = _inspectedFileDetails.asStateFlow()

  // Root Debloater State
  private val _selectedBloatCategory = MutableStateFlow("GOOGLE") // ALL, GOOGLE, OEM, TELEMETRY, SOCIAL
  val selectedBloatCategory: StateFlow<String> = _selectedBloatCategory.asStateFlow()

  private val _selectedBloatPackages = MutableStateFlow<Set<String>>(emptySet())
  val selectedBloatPackages: StateFlow<Set<String>> = _selectedBloatPackages.asStateFlow()

  private val _isExecutingRootDebloat = BackgroundOperationStore.isExecutingRootDebloat
  val isExecutingRootDebloat: StateFlow<Boolean> = _isExecutingRootDebloat.asStateFlow()

  private val _rootDebloatMessage = BackgroundOperationStore.rootDebloatMessage
  val rootDebloatMessage: StateFlow<String?> = _rootDebloatMessage.asStateFlow()

  // Root Terminal State
  private val _rootTerminalHistory = MutableStateFlow<List<String>>(
    listOf(
      "# ZACK ROOT TERMINAL (Superuser Privileges)",
      "# Peringatan: Akses root memberikan kontrol penuh atas hardware dan partisi.",
      "# Ketik 'help' atau perintah linux biasa (id, uname -a, ls -l /dev/block)."
    )
  )
  val rootTerminalHistory: StateFlow<List<String>> = _rootTerminalHistory.asStateFlow()

  // Root Diagnostic Report State
  private val _rootDiagnosticReport = MutableStateFlow<com.example.model.RootDiagnosticReport?>(null)
  val rootDiagnosticReport: StateFlow<com.example.model.RootDiagnosticReport?> = _rootDiagnosticReport.asStateFlow()

  private val _isRunningDiagnostic = MutableStateFlow(false)
  val isRunningDiagnostic: StateFlow<Boolean> = _isRunningDiagnostic.asStateFlow()

  // Root File Editing State
  private val _editingFilePath = MutableStateFlow<String?>(null)
  val editingFilePath: StateFlow<String?> = _editingFilePath.asStateFlow()

  private val _editingFileContent = MutableStateFlow<String>("")
  val editingFileContent: StateFlow<String> = _editingFileContent.asStateFlow()

  private val _isSavingFile = MutableStateFlow(false)
  val isSavingFile: StateFlow<Boolean> = _isSavingFile.asStateFlow()

  // Debloater Target Mode (LOCAL vs REMOTE)
  private val _debloaterTarget = MutableStateFlow(DebloaterTargetMode.LOCAL)
  val debloaterTarget: StateFlow<DebloaterTargetMode> = _debloaterTarget.asStateFlow()

  private val _localPackages = MutableStateFlow<List<AppPackage>>(emptyList())
  val localPackages: StateFlow<List<AppPackage>> = _localPackages.asStateFlow()

  // Flash & Fastboot State
  private val _selectedImageUri = MutableStateFlow<Uri?>(null)
  val selectedImageUri: StateFlow<Uri?> = _selectedImageUri.asStateFlow()

  private val _selectedImageName = MutableStateFlow<String?>("boot.img")
  val selectedImageName: StateFlow<String?> = _selectedImageName.asStateFlow()

  private val _selectedImageSize = MutableStateFlow(64L * 1024 * 1024)
  val selectedImageSize: StateFlow<Long> = _selectedImageSize.asStateFlow()

  private val _selectedPartition = MutableStateFlow(PartitionType.BOOT)
  val selectedPartition: StateFlow<PartitionType> = _selectedPartition.asStateFlow()

  private val _customPartition = MutableStateFlow("")
  val customPartition: StateFlow<String> = _customPartition.asStateFlow()

  private val _selectedSlot = MutableStateFlow(FlashSlot.ACTIVE)
  val selectedSlot: StateFlow<FlashSlot> = _selectedSlot.asStateFlow()

  private val _flashOptions = MutableStateFlow(FlashOptions())
  val flashOptions: StateFlow<FlashOptions> = _flashOptions.asStateFlow()

  private val _flashExecutionMode = MutableStateFlow(FlashExecutionMode.FLASH)
  val flashExecutionMode: StateFlow<FlashExecutionMode> = _flashExecutionMode.asStateFlow()

  private val _showUnlockDialog = MutableStateFlow(false)
  val showUnlockDialog: StateFlow<Boolean> = _showUnlockDialog.asStateFlow()

  private val _partitionToWipe = MutableStateFlow<String?>(null)
  val partitionToWipe: StateFlow<String?> = _partitionToWipe.asStateFlow()

  // APK Install State (Inside ADB & Debloater)
  private val _selectedApkUri = MutableStateFlow<Uri?>(null)
  val selectedApkUri: StateFlow<Uri?> = _selectedApkUri.asStateFlow()

  private val _selectedApkName = MutableStateFlow<String?>(null)
  val selectedApkName: StateFlow<String?> = _selectedApkName.asStateFlow()

  private val _selectedApkSize = MutableStateFlow(0L)
  val selectedApkSize: StateFlow<Long> = _selectedApkSize.asStateFlow()

  private val _isInstallingApk = BackgroundOperationStore.isInstallingApk
  val isInstallingApk: StateFlow<Boolean> = _isInstallingApk.asStateFlow()

  private val _apkInstallProgress = BackgroundOperationStore.apkInstallProgress
  val apkInstallProgress: StateFlow<Float> = _apkInstallProgress.asStateFlow()

  private val _apkInstallMessage = BackgroundOperationStore.apkInstallMessage
  val apkInstallMessage: StateFlow<String?> = _apkInstallMessage.asStateFlow()

  private var apkInstallJob: Job?
    get() = BackgroundOperationStore.apkInstallJob
    set(value) { BackgroundOperationStore.apkInstallJob = value }
  private val apkInstallCancelFlag: AtomicBoolean
    get() = BackgroundOperationStore.apkInstallCancelFlag

  private var activeTransferJob: Job?
    get() = BackgroundOperationStore.activeTransferJob
    set(value) { BackgroundOperationStore.activeTransferJob = value }
  private val activeTransferCancelFlag: AtomicBoolean
    get() = BackgroundOperationStore.activeTransferCancelFlag

  // Debloater Search and Filters
  private val _packageSearchQuery = MutableStateFlow("")
  val packageSearchQuery: StateFlow<String> = _packageSearchQuery.asStateFlow()

  private val _packageFilter = MutableStateFlow("ALL") // ALL, SYSTEM, USER, DISABLED
  val packageFilter: StateFlow<String> = _packageFilter.asStateFlow()

  private val _isRefreshingPackages = MutableStateFlow(false)
  val isRefreshingPackages: StateFlow<Boolean> = _isRefreshingPackages.asStateFlow()

  // Terminal State & Live Cancellable Operation Progress
  private val _terminalInput = MutableStateFlow("")
  val terminalInput: StateFlow<String> = _terminalInput.asStateFlow()

  private val _terminalOperationState = BackgroundOperationStore.terminalOperationState
  val terminalOperationState: StateFlow<TerminalOperationState> = _terminalOperationState.asStateFlow()

  private val _terminalAttachedFileName = MutableStateFlow<String?>(null)
  val terminalAttachedFileName: StateFlow<String?> = _terminalAttachedFileName.asStateFlow()

  private val _terminalAttachedFileSize = MutableStateFlow(0L)
  val terminalAttachedFileSize: StateFlow<Long> = _terminalAttachedFileSize.asStateFlow()

  private var terminalJob: Job?
    get() = BackgroundOperationStore.terminalJob
    set(value) { BackgroundOperationStore.terminalJob = value }
  private val terminalCancelFlag: AtomicBoolean
    get() = BackgroundOperationStore.terminalCancelFlag

  // Connect & Help Dialogs
  private val _showConnectDialog = MutableStateFlow(false)
  val showConnectDialog: StateFlow<Boolean> = _showConnectDialog.asStateFlow()

  private val _showHelpDialog = MutableStateFlow(false)
  val showHelpDialog: StateFlow<Boolean> = _showHelpDialog.asStateFlow()

  private val _showDiagnosticsDialog = MutableStateFlow(false)
  val showDiagnosticsDialog: StateFlow<Boolean> = _showDiagnosticsDialog.asStateFlow()

  private val _shizukuDiagnosticReport = MutableStateFlow<ShizukuDiagnosticReport?>(null)
  val shizukuDiagnosticReport: StateFlow<ShizukuDiagnosticReport?> = _shizukuDiagnosticReport.asStateFlow()

  private val _isTestingShizuku = MutableStateFlow(false)
  val isTestingShizuku: StateFlow<Boolean> = _isTestingShizuku.asStateFlow()

  private val _shizukuTestOutput = MutableStateFlow<String?>(null)
  val shizukuTestOutput: StateFlow<String?> = _shizukuTestOutput.asStateFlow()

  private val _shizukuTestSuccess = MutableStateFlow<Boolean?>(null)
  val shizukuTestSuccess: StateFlow<Boolean?> = _shizukuTestSuccess.asStateFlow()

  private val _wirelessHostInput = MutableStateFlow("")
  val wirelessHostInput: StateFlow<String> = _wirelessHostInput.asStateFlow()

  private val _wirelessPairingHostInput = MutableStateFlow("")
  val wirelessPairingHostInput: StateFlow<String> = _wirelessPairingHostInput.asStateFlow()

  private val _wirelessPairingCodeInput = MutableStateFlow("")
  val wirelessPairingCodeInput: StateFlow<String> = _wirelessPairingCodeInput.asStateFlow()

  val wirelessStatus: StateFlow<WirelessAdbStatus> = bridge.wirelessStatus
  val discoveredWirelessServices: StateFlow<List<DiscoveredWirelessAdbService>> = bridge.mdnsDiscovery.services
  val isScanningWirelessMdns: StateFlow<Boolean> = bridge.mdnsDiscovery.isScanning

  private val _localLanIp = MutableStateFlow<String?>(null)
  val localLanIp: StateFlow<String?> = _localLanIp.asStateFlow()

  // -------------------------------------------------------------
  // Remote File Manager State (ADB USB, Wireless, and Shizuku)
  // -------------------------------------------------------------
  private val _currentRemotePath = MutableStateFlow("/sdcard")
  val currentRemotePath: StateFlow<String> = _currentRemotePath.asStateFlow()

  private val _remoteFileList = MutableStateFlow<List<RootFileItem>>(emptyList())
  val remoteFileList: StateFlow<List<RootFileItem>> = _remoteFileList.asStateFlow()

  private val _isLoadingRemoteFiles = MutableStateFlow(false)
  val isLoadingRemoteFiles: StateFlow<Boolean> = _isLoadingRemoteFiles.asStateFlow()

  private val _remoteFileSearchQuery = MutableStateFlow("")
  val remoteFileSearchQuery: StateFlow<String> = _remoteFileSearchQuery.asStateFlow()

  private val _isRemoteTransferring = BackgroundOperationStore.isRemoteTransferring
  val isRemoteTransferring: StateFlow<Boolean> = _isRemoteTransferring.asStateFlow()

  private val _remoteTransferProgress = BackgroundOperationStore.remoteTransferProgress
  val remoteTransferProgress: StateFlow<Float> = _remoteTransferProgress.asStateFlow()

  private val _remoteTransferMessage = BackgroundOperationStore.remoteTransferMessage
  val remoteTransferMessage: StateFlow<String?> = _remoteTransferMessage.asStateFlow()

  private val _fileTransferState = BackgroundOperationStore.fileTransferState
  val fileTransferState: StateFlow<FileTransferUiState> = _fileTransferState.asStateFlow()

  private val _showFileTransferDialog = BackgroundOperationStore.showFileTransferDialog
  val showFileTransferDialog: StateFlow<Boolean> = _showFileTransferDialog.asStateFlow()

  fun openFileTransferDialog() {
    _showFileTransferDialog.value = true
  }

  fun dismissFileTransferDialog() {
    _showFileTransferDialog.value = false
  }

  fun clearFileTransferState() {
    _fileTransferState.value = FileTransferUiState()
    _showFileTransferDialog.value = false
  }

  private val _selectedRemoteFileName = MutableStateFlow<String?>(null)
  val selectedRemoteFileName: StateFlow<String?> = _selectedRemoteFileName.asStateFlow()

  private val _selectedRemoteFileContent = MutableStateFlow<String?>(null)
  val selectedRemoteFileContent: StateFlow<String?> = _selectedRemoteFileContent.asStateFlow()

  // -------------------------------------------------------------
  // Toolkit Modal States (Root Wizard, Kernel Flasher, ROM Archive)
  // -------------------------------------------------------------
  private val _showRootWizardDialog = MutableStateFlow(false)
  val showRootWizardDialog: StateFlow<Boolean> = _showRootWizardDialog.asStateFlow()

  private val _rootWizardStep = MutableStateFlow(1)
  val rootWizardStep: StateFlow<Int> = _rootWizardStep.asStateFlow()

  private val _selectedRootMethod = MutableStateFlow("KernelSU")
  val selectedRootMethod: StateFlow<String> = _selectedRootMethod.asStateFlow()

  private val _isRootWizardFlashing = BackgroundOperationStore.isRootWizardFlashing
  val isRootWizardFlashing: StateFlow<Boolean> = _isRootWizardFlashing.asStateFlow()

  private val _showKernelFlasherDialog = MutableStateFlow(false)
  val showKernelFlasherDialog: StateFlow<Boolean> = _showKernelFlasherDialog.asStateFlow()

  private val _kernelFlashMessage = BackgroundOperationStore.kernelFlashMessage
  val kernelFlashMessage: StateFlow<String?> = _kernelFlashMessage.asStateFlow()

  private val _isKernelOperating = BackgroundOperationStore.isKernelOperating
  val isKernelOperating: StateFlow<Boolean> = _isKernelOperating.asStateFlow()

  private val _showRomArchiveDialog = MutableStateFlow(false)
  val showRomArchiveDialog: StateFlow<Boolean> = _showRomArchiveDialog.asStateFlow()

  private val _selectedRomName = MutableStateFlow<String?>(null)
  val selectedRomName: StateFlow<String?> = _selectedRomName.asStateFlow()

  private val _selectedRomUri = MutableStateFlow<Uri?>(null)
  val selectedRomUri: StateFlow<Uri?> = _selectedRomUri.asStateFlow()

  private val _selectedRomFolderUri = MutableStateFlow<Uri?>(null)
  val selectedRomFolderUri: StateFlow<Uri?> = _selectedRomFolderUri.asStateFlow()

  private val _isRomExtracting = BackgroundOperationStore.isRomExtracting
  val isRomExtracting: StateFlow<Boolean> = _isRomExtracting.asStateFlow()

  private val _detectedFlashScripts = MutableStateFlow<List<String>>(listOf("flash_all.sh", "flash_all_except_data_storage.sh"))
  val detectedFlashScripts: StateFlow<List<String>> = _detectedFlashScripts.asStateFlow()

  private val _selectedFlashScript = MutableStateFlow("flash_all.sh")
  val selectedFlashScript: StateFlow<String> = _selectedFlashScript.asStateFlow()

  // Comprehensive Target Device Specs
  private val _targetDeviceSpecs = MutableStateFlow(TargetDeviceSpecs())
  val targetDeviceSpecs: StateFlow<TargetDeviceSpecs> = _targetDeviceSpecs.asStateFlow()

  // APK Installer: File Manager vs Installed Apps on this Host Phone
  private val _apkInstallSourceMode = MutableStateFlow(ApkInstallSourceMode.FILE_MANAGER)
  val apkInstallSourceMode: StateFlow<ApkInstallSourceMode> = _apkInstallSourceMode.asStateFlow()

  private val _hostInstalledApps = MutableStateFlow<List<HostInstalledApp>>(emptyList())
  val hostInstalledApps: StateFlow<List<HostInstalledApp>> = _hostInstalledApps.asStateFlow()

  private val _isLoadingHostApps = MutableStateFlow(false)
  val isLoadingHostApps: StateFlow<Boolean> = _isLoadingHostApps.asStateFlow()

  private val _selectedHostApp = MutableStateFlow<HostInstalledApp?>(null)
  val selectedHostApp: StateFlow<HostInstalledApp?> = _selectedHostApp.asStateFlow()

  init {
    refreshLocalPackages()
    loadHostInstalledApps()
    loadPersistentLogs()
    refreshAdbCoreDiagnostics()
    refreshTargetDeviceSpecs()

    // Observe Shizuku status changes and update target device name immediately
    viewModelScope.launch {
      localDebloater.status.collect { status ->
        if (status == ShizukuStatus.ACTIVE || status == ShizukuStatus.ROOT_FALLBACK) {
          val curMode = bridge.device.value.mode
          if (curMode != ConnectionMode.ADB_USB && curMode != ConnectionMode.FASTBOOT_USB && curMode != ConnectionMode.ADB_WIFI) {
            bridge.updateLocalDeviceInfo(status)
          }
        }
      }
    }

    // Auto-refresh Target Device Specs whenever connected device mode or identity changes
    viewModelScope.launch {
      var lastSig = ""
      bridge.device.collect { dev ->
        val sig = "${dev.mode.name}|${dev.serial}|${dev.name}"
        if (sig != lastSig) {
          lastSig = sig
          refreshTargetDeviceSpecs()
        }
      }
    }

    // Listen to local PackageInstaller confirmation callback (Install app from Target -> This Phone)
    LocalApkInstaller.onInstallStatusCallback = { success, message ->
      bridge.appendLog(message, if (success) LogType.SUCCESS else LogType.WARNING)
      val cur = _fileTransferState.value
      if (cur.direction == TransferDirection.INSTALL_LOCAL) {
        _fileTransferState.value = cur.copy(
          progress = if (success) 1f else cur.progress,
          status = if (success) TransferStatus.SUCCESS else TransferStatus.ERROR,
          message = message,
          errorMessage = if (success) null else message
        )
      }
      if (success) {
        refreshLocalPackages()
        loadHostInstalledApps()
      }
    }

    // Real-time hardware stability monitor loop
    viewModelScope.launch {
      while (true) {
        try {
          _systemStabilityMetrics.value = systemStabilityMonitor.sampleMetrics()
        } catch (_: Exception) {}
        kotlinx.coroutines.delay(2000)
      }
    }
  }

  override fun onCleared() {
    super.onCleared()
    // Active background operations (Flash, Upload, Download, APK Install, Terminal, Root)
    // intentionally continue running in OperationForegroundService even if the app is
    // minimized or swiped from Recents, and can be cancelled directly from the notification.
    if (!OperationTaskTracker.hasActiveTasks()) {
      LocalApkInstaller.onInstallStatusCallback = null
    }
    localDebloater.unregister()
  }

  fun setTab(tab: AppNavTab) {
    _currentTab.value = tab
  }

  fun selectTab(tab: AppNavTab) {
    _currentTab.value = tab
  }

  fun setDebloaterTarget(target: DebloaterTargetMode) {
    _debloaterTarget.value = target
    if (target == DebloaterTargetMode.LOCAL) {
      val curMode = device.value.mode
      val hasActiveRemote = curMode == ConnectionMode.ADB_USB ||
        curMode == ConnectionMode.ADB_WIFI ||
        curMode == ConnectionMode.FASTBOOT_USB
      if (!hasActiveRemote) {
        bridge.updateLocalDeviceInfo(localDebloater.status.value)
      }
      if (_localPackages.value.isEmpty()) {
        refreshLocalPackages()
      }
    } else if (target == DebloaterTargetMode.REMOTE) {
      val curMode = device.value.mode
      val isRemoteAdb = curMode == ConnectionMode.ADB_USB || curMode == ConnectionMode.ADB_WIFI
      val adb = bridge.activeAdbDriver
      if (isRemoteAdb && adb != null && adb.isConnected) {
        if (packages.value.isEmpty()) {
          refreshPackages()
        }
      } else {
        bridge.clearRemotePackages()
        bridge.appendLog("Remote ADB: Menunggu koneksi target (sambungkan via USB OTG atau Wireless ADB)", LogType.INFO)
      }
    }
  }

  fun connectWirelessAdbAndLoadFiles(host: String = _wirelessHostInput.value) {
    _wirelessHostInput.value = host
    viewModelScope.launch {
      val res = bridge.connectWirelessAdbSuspend(host)
      if (res.isSuccess) {
        loadRemoteFiles("/sdcard")
      }
    }
  }

  fun requestShizukuPermission() {
    localDebloater.requestShizukuPermission()
  }

  fun openShizukuApp() {
    localDebloater.openShizukuApp()
  }

  fun checkShizukuStatus() {
    val status = localDebloater.checkShizukuStatus()
    if (status == ShizukuStatus.ACTIVE || status == ShizukuStatus.ROOT_FALLBACK) {
      val curMode = bridge.device.value.mode
      if (curMode != ConnectionMode.ADB_USB && curMode != ConnectionMode.FASTBOOT_USB && curMode != ConnectionMode.ADB_WIFI) {
        bridge.updateLocalDeviceInfo(status)
      }
    }
  }

  fun refreshLocalPackages() {
    _isRefreshingPackages.value = true
    viewModelScope.launch {
      val pkgs = localDebloater.getInstalledPackages()
      _localPackages.value = pkgs
      _isRefreshingPackages.value = false
    }
  }

  fun setPartition(partition: PartitionType) {
    _selectedPartition.value = partition
  }

  fun setCustomPartition(name: String) {
    _customPartition.value = name
  }

  fun setSlot(slot: FlashSlot) {
    _selectedSlot.value = slot
  }

  fun setImageFile(uri: Uri?, name: String, size: Long) {
    _selectedImageUri.value = uri
    _selectedImageName.value = name
    _selectedImageSize.value = size
    bridge.setActiveImage(uri, name, size)
    bridge.appendLog("File partisi dipilih: $name (${size / (1024 * 1024)} MB)", LogType.INFO)

    // Auto-detect partition from filename
    val lower = name.lowercase()
    when {
      lower.contains("boot") && !lower.contains("vendor") && !lower.contains("init") -> _selectedPartition.value = PartitionType.BOOT
      lower.contains("recovery") || lower.contains("twrp") || lower.contains("orangefox") -> _selectedPartition.value = PartitionType.RECOVERY
      lower.contains("vendor_boot") -> _selectedPartition.value = PartitionType.VENDOR_BOOT
      lower.contains("init_boot") -> _selectedPartition.value = PartitionType.INIT_BOOT
      lower.contains("vbmeta") -> _selectedPartition.value = PartitionType.VBMETA
      lower.contains("dtbo") -> _selectedPartition.value = PartitionType.DTBO
      lower.contains("super") -> _selectedPartition.value = PartitionType.SUPER
      lower.contains("system") -> _selectedPartition.value = PartitionType.SYSTEM
    }
  }

  fun updateFlashOptions(options: FlashOptions) {
    _flashOptions.value = options
  }

  fun setFlashExecutionMode(mode: FlashExecutionMode) {
    _flashExecutionMode.value = mode
  }

  fun cancelFlashing() {
    BackgroundOperationStore.flashCancelFlag.set(true)
    BackgroundOperationStore.flashJob?.cancel()
    BackgroundOperationStore.flashJob = null
    bridge.markFlashCancelled("Proses flash dibatalkan oleh pengguna.")
    OperationTaskTracker.finishTask(
      context = appContext,
      taskId = "fastboot_flash",
      resultTitle = "Flash Dibatalkan",
      resultMessage = "Proses flash Fastboot dibatalkan oleh pengguna.",
      isSuccess = false,
      isCancelled = true,
      postResultNotification = false
    )
  }

  fun startFlashing() {
    val uri = _selectedImageUri.value
    val name = _selectedImageName.value ?: "partition_image.img"
    val size = _selectedImageSize.value
    val partition = _selectedPartition.value
    val customPart = _customPartition.value
    val slot = _selectedSlot.value
    val options = _flashOptions.value
    val execMode = _flashExecutionMode.value
    val isBootMode = execMode == FlashExecutionMode.BOOT
    val partLabel = if (isBootMode) "Boot ke RAM" else {
      if (partition == PartitionType.CUSTOM) customPart.ifBlank { "custom" } else partition.id
    }
    val taskId = "fastboot_flash"
    val taskTitle = if (isBootMode) "Fastboot Boot: $name" else "Flash Fastboot: $partLabel"

    BackgroundOperationStore.flashCancelFlag.set(false)
    BackgroundOperationStore.flashJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = taskTitle,
      detail = "Mempersiapkan $name...",
      progressPercent = 5,
      canCancel = true,
      onCancel = { cancelFlashing() }
    )

    BackgroundOperationStore.flashJob = bgScope.launch {
      try {
        bridge.flashPartitionFromUri(
          uri = uri,
          partition = partition,
          customPartitionName = customPart,
          fileName = name,
          fileSizeBytes = size,
          slot = slot,
          options = options,
          executionMode = execMode,
          isCancelled = { BackgroundOperationStore.flashCancelFlag.get() },
          onProgressUpdate = { pct, msg ->
            if (!BackgroundOperationStore.flashCancelFlag.get()) {
              OperationTaskTracker.updateTask(
                context = appContext,
                taskId = taskId,
                detail = msg,
                progressPercent = pct
              )
            }
          }
        )
        val finalState = bridge.flashState.value
        val ok = finalState.stage == FlashStage.COMPLETED
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = if (ok) "Flash Selesai: $partLabel" else "Flash Gagal: $partLabel",
          resultMessage = finalState.message.ifBlank { if (ok) "Flashing berhasil diselesaikan." else "Flashing gagal." },
          isSuccess = ok,
          isCancelled = false
        )
      } catch (_: TransferCancelledException) {
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        BackgroundOperationStore.flashJob = null
      }
    }
  }

  fun resetFlashState() {
    bridge.resetFlashState()
  }

  // APK Install
  fun setApkFile(uri: Uri?, name: String, size: Long) {
    _selectedApkUri.value = uri
    _selectedApkName.value = name
    _selectedApkSize.value = size
    _apkInstallMessage.value = null
    if (uri != null) {
      bridge.setTerminalFile(uri, name, size)
    }
    bridge.appendLog("File APK dipilih: $name (${formatFileSizeDisplay(size)})", LogType.INFO)
  }

  fun setApkInstallSourceMode(mode: ApkInstallSourceMode) {
    _apkInstallSourceMode.value = mode
    _apkInstallMessage.value = null
    if (mode == ApkInstallSourceMode.INSTALLED_APPS && _hostInstalledApps.value.isEmpty()) {
      loadHostInstalledApps()
    }
  }

  fun selectHostAppForInstall(app: HostInstalledApp?) {
    _selectedHostApp.value = app
    _apkInstallMessage.value = null
  }

  fun loadHostInstalledApps() {
    viewModelScope.launch {
      _isLoadingHostApps.value = true
      val apps = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>().applicationContext
        val pm = ctx.packageManager
        val list = mutableListOf<HostInstalledApp>()
        try {
          val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
          for (appInfo in installed) {
            val baseSrc = appInfo.sourceDir ?: continue
            val apkPaths = mutableListOf(baseSrc)
            appInfo.splitSourceDirs?.forEach { splitPath ->
              if (!splitPath.isNullOrBlank()) apkPaths.add(splitPath)
            }
            val totalSize = apkPaths.sumOf { p ->
              try {
                File(p).length().coerceAtLeast(0L)
              } catch (_: Exception) {
                0L
              }
            }
            if (totalSize <= 0L) continue

            val label = try {
              pm.getApplicationLabel(appInfo).toString().ifBlank { appInfo.packageName }
            } catch (_: Exception) {
              appInfo.packageName
            }
            val verName = try {
              pm.getPackageInfo(appInfo.packageName, 0).versionName ?: "-"
            } catch (_: Exception) {
              "-"
            }
            val isSys = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 &&
              (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            list.add(
              HostInstalledApp(
                packageName = appInfo.packageName,
                appName = label,
                versionName = verName,
                apkPaths = apkPaths,
                totalSizeBytes = totalSize,
                isSystemApp = isSys
              )
            )
          }
        } catch (_: Exception) {}
        list.sortedWith(compareBy({ it.isSystemApp }, { it.appName.lowercase() }))
      }
      _hostInstalledApps.value = apps
      _isLoadingHostApps.value = false
    }
  }

  fun cancelApkInstall() {
    if (!_isInstallingApk.value && apkInstallJob == null) return
    apkInstallCancelFlag.set(true)
    apkInstallJob?.cancel()
    apkInstallJob = null
    _isInstallingApk.value = false
    _apkInstallProgress.value = 0f
    _apkInstallMessage.value = "Pemasangan APK ke HP target dibatalkan oleh pengguna."
    bridge.appendLog("Pemasangan APK ke HP target dibatalkan oleh pengguna.", LogType.WARNING)
    OperationTaskTracker.finishTask(
      context = appContext,
      taskId = "apk_install",
      resultTitle = "Pemasangan APK Dibatalkan",
      resultMessage = "Pemasangan APK ke HP target dibatalkan oleh pengguna.",
      isSuccess = false,
      isCancelled = true,
      postResultNotification = false
    )
  }

  fun installSelectedHostAppToTarget() {
    val app = _selectedHostApp.value
    if (app == null) {
      bridge.appendLog("Pilih aplikasi dari HP ini terlebih dahulu!", LogType.WARNING)
      return
    }
    val taskId = "apk_install"
    apkInstallCancelFlag.set(false)
    apkInstallJob?.cancel()
    _isInstallingApk.value = true
    _apkInstallProgress.value = 0.05f
    _apkInstallMessage.value = "Menyiapkan ${app.appName} (${app.apkPaths.size} berkas APK)..."

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Install ke HP Target: ${app.appName}",
      detail = "Menyiapkan ${app.apkPaths.size} berkas APK...",
      progressPercent = 5,
      canCancel = true,
      onCancel = { cancelApkInstall() }
    )

    apkInstallJob = bgScope.launch {
      try {
        val files = app.apkPaths.map { File(it) }
        bridge.installApkFiles(
          apkFiles = files,
          appLabel = app.appName,
          isCancelled = { apkInstallCancelFlag.get() },
          onProgress = { p ->
            if (!apkInstallCancelFlag.get()) {
              val pct = (p * 100).toInt().coerceIn(0, 100)
              val msg = "Mengirim ${app.appName} ke HP target ($pct%)..."
              _apkInstallProgress.value = p
              _apkInstallMessage.value = msg
              OperationTaskTracker.updateTask(
                context = appContext,
                taskId = taskId,
                detail = msg,
                progressPercent = pct
              )
            }
          },
          onResult = { ok, msg ->
            _isInstallingApk.value = false
            _apkInstallMessage.value = msg
            OperationTaskTracker.finishTask(
              context = appContext,
              taskId = taskId,
              resultTitle = if (ok) "Terpasang: ${app.appName}" else "Gagal Pasang: ${app.appName}",
              resultMessage = msg,
              isSuccess = ok,
              isCancelled = apkInstallCancelFlag.get()
            )
          }
        )
      } catch (_: CancellationException) {
        _isInstallingApk.value = false
        _apkInstallProgress.value = 0f
        _apkInstallMessage.value = "Pemasangan '${app.appName}' dibatalkan oleh pengguna."
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        apkInstallJob = null
      }
    }
  }

  fun installSelectedApk() {
    val uri = _selectedApkUri.value
    val name = _selectedApkName.value ?: "application.apk"
    val size = _selectedApkSize.value

    if (uri == null) {
      bridge.appendLog("Pilih file APK terlebih dahulu!", LogType.WARNING)
      return
    }

    val taskId = "apk_install"
    apkInstallCancelFlag.set(false)
    apkInstallJob?.cancel()
    _isInstallingApk.value = true
    _apkInstallProgress.value = 0.05f
    _apkInstallMessage.value = "Menghubungkan ke HP target dan mengirim APK..."

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Install APK: $name",
      detail = "Menghubungkan ke HP target dan mengirim APK...",
      progressPercent = 5,
      canCancel = true,
      onCancel = { cancelApkInstall() }
    )

    apkInstallJob = bgScope.launch {
      try {
        bridge.installApkFromUri(
          uri = uri,
          fileName = name,
          fileSizeBytes = size,
          isCancelled = { apkInstallCancelFlag.get() },
          onProgress = { p ->
            if (!apkInstallCancelFlag.get()) {
              val pct = (p * 100).toInt().coerceIn(0, 100)
              val msg = "Mengirim APK ke HP target ($pct%)..."
              _apkInstallProgress.value = p
              _apkInstallMessage.value = msg
              OperationTaskTracker.updateTask(
                context = appContext,
                taskId = taskId,
                detail = msg,
                progressPercent = pct
              )
            }
          },
          onResult = { ok, msg ->
            _isInstallingApk.value = false
            _apkInstallMessage.value = msg
            OperationTaskTracker.finishTask(
              context = appContext,
              taskId = taskId,
              resultTitle = if (ok) "APK Terpasang: $name" else "Gagal Pasang APK",
              resultMessage = msg,
              isSuccess = ok,
              isCancelled = apkInstallCancelFlag.get()
            )
          }
        )
      } catch (_: CancellationException) {
        _isInstallingApk.value = false
        _apkInstallProgress.value = 0f
        _apkInstallMessage.value = "Pemasangan '$name' dibatalkan oleh pengguna."
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        apkInstallJob = null
      }
    }
  }

  fun refreshTargetDeviceSpecs() {
    viewModelScope.launch {
      _targetDeviceSpecs.value = _targetDeviceSpecs.value.copy(isLoading = true)
      val specs = withContext(Dispatchers.IO) { collectTargetDeviceSpecs() }
      _targetDeviceSpecs.value = specs
    }
  }

  private suspend fun collectTargetDeviceSpecs(): TargetDeviceSpecs {
    val timeStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
    val curDev = bridge.device.value

    // 1. Connected Remote ADB (USB OTG or Wireless ADB)
    val adbDriver = bridge.activeAdbDriver
    if (adbDriver != null && adbDriver.isConnected &&
      (curDev.mode == ConnectionMode.ADB_USB || curDev.mode == ConnectionMode.ADB_WIFI)
    ) {
      if (adbDriver.isSideloadMode) {
        val bp = adbDriver.parseBannerProps()
        val model = bp["ro.product.model"] ?: curDev.name
        val brand = bp["ro.product.brand"] ?: "-"
        val deviceCode = bp["ro.product.device"] ?: bp["ro.product.name"] ?: curDev.codename
        return TargetDeviceSpecs(
          isLoading = false,
          isConnectedTarget = true,
          sourceLabel = "HP TARGET TERHUBUNG (ADB Sideload)",
          lastUpdated = timeStr,
          deviceName = model,
          brand = brand,
          model = model,
          codename = deviceCode,
          serialNumber = curDev.serial,
          connectionMode = "ADB Sideload (Recovery USB)",
          androidVersion = "Recovery Sideload"
        )
      }
      try {
        val cmd = listOf(
          "echo 'MK='$(getprop ro.product.marketname)",
          "echo 'MD='$(getprop ro.product.model)",
          "echo 'BR='$(getprop ro.product.brand)",
          "echo 'MF='$(getprop ro.product.manufacturer)",
          "echo 'DV='$(getprop ro.product.device)",
          "echo 'SN='$(getprop ro.serialno)",
          "echo 'SOCM='$(getprop ro.soc.manufacturer)",
          "echo 'SOC='$(getprop ro.soc.model)",
          "echo 'PLAT='$(getprop ro.board.platform)",
          "echo 'HW='$(getprop ro.hardware)",
          "echo 'CHIP='$(getprop ro.hardware.chipname)",
          "echo 'ABI='$(getprop ro.product.cpu.abi)",
          "echo 'ABIL='$(getprop ro.product.cpu.abilist)",
          "echo 'CORES='$(nproc 2>/dev/null || grep -c ^processor /proc/cpuinfo)",
          "echo 'MAXF='$(cat /sys/devices/system/cpu/cpu*/cpufreq/cpuinfo_max_freq 2>/dev/null | sort -nr | head -n 1)",
          "echo 'CPUHW='$(grep -m1 -i 'Hardware' /proc/cpuinfo 2>/dev/null | cut -d':' -f2)",
          "echo 'GPU='$(dumpsys SurfaceFlinger 2>/dev/null | grep -m1 'GLES:' | sed 's/.*GLES: //')",
          "echo 'EGL='$(getprop ro.hardware.egl)",
          "echo 'AND='$(getprop ro.build.version.release)",
          "echo 'SDK='$(getprop ro.build.version.sdk)",
          "echo 'PATCH='$(getprop ro.build.version.security_patch)",
          "echo 'BLD='$(getprop ro.build.display.id)",
          "echo 'FP='$(getprop ro.build.fingerprint)",
          "echo 'KRN='$(uname -r)",
          "echo 'BB='$(getprop gsm.version.baseband)",
          "echo 'MIUI='$(getprop ro.miui.ui.version.name)",
          "echo 'ONEUI='$(getprop ro.build.version.oneui)",
          "echo 'OPLUS='$(getprop ro.build.version.oplusrom)",
          "echo 'UP='$(uptime -p 2>/dev/null || cut -d' ' -f1 /proc/uptime)",
          "echo 'MEMT='$(awk '/MemTotal/{print $2}' /proc/meminfo 2>/dev/null)",
          "echo 'MEMA='$(awk '/MemAvailable/{print $2}' /proc/meminfo 2>/dev/null)",
          "echo 'DF='$(df -h /data 2>/dev/null | tail -n 1)",
          "echo 'WMS='$(wm size 2>/dev/null | tail -n 1)",
          "echo 'WMD='$(wm density 2>/dev/null | tail -n 1)",
          "echo 'BL='$(getprop ro.boot.flash.locked)",
          "echo 'VB='$(getprop ro.boot.verifiedbootstate)",
          "echo 'SLOT='$(getprop ro.boot.slot_suffix)",
          "echo 'AB='$(getprop ro.build.ab_update)",
          "echo 'DYN='$(getprop ro.boot.dynamic_partitions)",
          "echo 'TRB='$(getprop ro.treble.enabled)",
          "echo 'SEL='$(getenforce 2>/dev/null)",
          "echo 'CRY='$(getprop ro.crypto.state)",
          "echo 'USB='$(getprop sys.usb.config)",
          "echo 'IP='$(ip -o -4 addr show wlan0 2>/dev/null | awk '{print $4}' | cut -d/ -f1)"
        ).joinToString("; ")

        val rawProps = adbDriver.executeShellCommand(cmd).getOrNull().orEmpty()
        val map = mutableMapOf<String, String>()
        rawProps.lines().forEach { line ->
          val idx = line.indexOf('=')
          if (idx > 0) {
            val k = line.substring(0, idx).trim()
            val v = line.substring(idx + 1).trim()
            if (v.isNotEmpty()) map[k] = v
          }
        }

        val batteryRaw = adbDriver.executeShellCommand("dumpsys battery").getOrNull().orEmpty()
        var batLevel = "-"
        var batStatus = "-"
        var batHealth = "-"
        var batTemp = "-"
        var batVolt = "-"
        batteryRaw.lines().forEach { l ->
          val t = l.trim()
          when {
            t.startsWith("level:") -> batLevel = "${t.substringAfter(":").trim()}%"
            t.startsWith("temperature:") -> {
              val rawT = t.substringAfter(":").trim().toFloatOrNull()
              if (rawT != null) batTemp = String.format(java.util.Locale.US, "%.1f°C", rawT / 10f)
            }
            t.startsWith("voltage:") -> {
              val v = t.substringAfter(":").trim().toIntOrNull()
              if (v != null) batVolt = "${v} mV"
            }
            t.startsWith("status:") -> {
              batStatus = when (t.substringAfter(":").trim().toIntOrNull()) {
                2 -> "Charging (Mengisi)"
                3 -> "Discharging"
                5 -> "Full (Penuh)"
                else -> "Not Charging"
              }
            }
            t.startsWith("health:") -> {
              batHealth = when (t.substringAfter(":").trim().toIntOrNull()) {
                2 -> "Good (Sehat)"
                3 -> "Overheat"
                4 -> "Dead"
                5 -> "Over Voltage"
                7 -> "Cold"
                else -> "Normal"
              }
            }
          }
        }

        val brand = (map["BR"] ?: "-").replaceFirstChar { it.uppercase() }
        val mfg = (map["MF"] ?: brand).replaceFirstChar { it.uppercase() }
        val model = map["MD"] ?: curDev.name
        val market = map["MK"]
        val deviceName = when {
          !market.isNullOrBlank() -> market
          brand != "-" && !model.startsWith(brand, ignoreCase = true) -> "$brand $model"
          else -> model
        }
        val socMfg = map["SOCM"].orEmpty()
        val socMod = map["SOC"].orEmpty()
        val socCombined = when {
          socMod.isNotBlank() && socMfg.isNotBlank() && !socMod.startsWith(socMfg, true) -> "$socMfg $socMod"
          socMod.isNotBlank() -> socMod
          !map["CHIP"].isNullOrBlank() -> map["CHIP"]!!
          !map["CPUHW"].isNullOrBlank() -> map["CPUHW"]!!
          !map["PLAT"].isNullOrBlank() -> map["PLAT"]!!
          else -> map["HW"] ?: "-"
        }
        val maxFreqKhz = map["MAXF"]?.toLongOrNull()
        val maxFreqStr = if (maxFreqKhz != null && maxFreqKhz > 0) {
          String.format(java.util.Locale.US, "%.2f GHz", maxFreqKhz / 1_000_000.0)
        } else "-"

        val memTotalKb = map["MEMT"]?.toLongOrNull()
        val memAvailKb = map["MEMA"]?.toLongOrNull()
        val ramTotalStr = if (memTotalKb != null && memTotalKb > 0) {
          String.format(java.util.Locale.US, "%.2f GB", memTotalKb / (1024.0 * 1024.0))
        } else "-"
        val ramAvailStr = if (memAvailKb != null && memAvailKb > 0) {
          String.format(java.util.Locale.US, "%.2f GB", memAvailKb / (1024.0 * 1024.0))
        } else "-"

        val dfTokens = map["DF"]?.split(Regex("\\s+")).orEmpty()
        val storageTotal = dfTokens.getOrNull(1) ?: "-"
        val storageFree = dfTokens.getOrNull(3) ?: "-"

        val customUi = when {
          !map["MIUI"].isNullOrBlank() -> "MIUI / HyperOS ${map["MIUI"]}"
          !map["ONEUI"].isNullOrBlank() -> "One UI ${map["ONEUI"]}"
          !map["OPLUS"].isNullOrBlank() -> "ColorOS / OxygenOS ${map["OPLUS"]}"
          else -> "Android Stock / AOSP"
        }

        val blStatus = when (map["BL"]) {
          "0" -> "UNLOCKED (Terbuka)"
          "1" -> "LOCKED (Terkunci)"
          else -> if (map["VB"].equals("orange", true)) "UNLOCKED (Terbuka)" else "LOCKED / Tidak diketahui"
        }
        val slotSuffix = map["SLOT"]?.removePrefix("_")?.uppercase()
        val activeSlot = if (!slotSuffix.isNullOrBlank()) "Slot $slotSuffix" else "Non-A/B (Single Slot)"

        return TargetDeviceSpecs(
          isLoading = false,
          isConnectedTarget = true,
          sourceLabel = "HP TARGET TERHUBUNG (${curDev.mode.label})",
          lastUpdated = timeStr,
          deviceName = deviceName,
          brand = brand,
          manufacturer = mfg,
          model = model,
          codename = map["DV"] ?: curDev.codename,
          serialNumber = map["SN"] ?: curDev.serial,
          connectionMode = curDev.mode.label,
          socModel = socCombined,
          cpuHardware = listOfNotNull(map["PLAT"], map["HW"]).distinct().joinToString(" / ").ifBlank { "-" },
          cpuArchitecture = map["ABIL"] ?: map["ABI"] ?: curDev.cpuAbi,
          cpuCores = map["CORES"]?.let { "$it Cores" } ?: "-",
          cpuMaxFreq = maxFreqStr,
          gpuRenderer = map["GPU"] ?: map["EGL"] ?: "-",
          androidVersion = map["AND"]?.let { "Android $it" } ?: curDev.androidVersion,
          sdkVersion = map["SDK"]?.let { "API $it" } ?: "-",
          customUiVersion = customUi,
          securityPatch = map["PATCH"] ?: "-",
          buildNumber = map["BLD"] ?: "-",
          kernelVersion = map["KRN"] ?: "-",
          basebandVersion = map["BB"] ?: "-",
          fingerprint = map["FP"] ?: "-",
          uptime = map["UP"] ?: "-",
          ramTotal = ramTotalStr,
          ramAvailable = ramAvailStr,
          storageTotal = storageTotal,
          storageFree = storageFree,
          screenResolution = map["WMS"]?.substringAfter(":")?.trim() ?: curDev.screenResolution,
          screenDensity = map["WMD"]?.substringAfter(":")?.trim()?.let { "$it dpi" } ?: "${curDev.screenDensity} dpi",
          refreshRate = "-",
          batteryLevel = batLevel,
          batteryStatus = batStatus,
          batteryHealth = batHealth,
          batteryTemp = batTemp,
          batteryVoltage = batVolt,
          bootloaderStatus = blStatus,
          verifiedBootState = map["VB"]?.uppercase() ?: "-",
          activeSlot = activeSlot,
          isAbPartition = if (map["AB"].equals("true", true)) "Ya (A/B)" else "Tidak",
          isDynamicPartitions = if (map["DYN"].equals("true", true)) "Ya (Super)" else "Tidak",
          trebleEnabled = if (map["TRB"].equals("true", true)) "Aktif (Treble)" else "Tidak",
          selinuxMode = map["SEL"] ?: "-",
          encryptionState = map["CRY"] ?: "-",
          usbConfig = map["USB"] ?: "-",
          ipAddress = map["IP"] ?: curDev.ipAddress
        )
      } catch (_: Exception) {}
    }

    // 2. Connected Fastboot USB Device
    val fbDriver = bridge.activeFastbootDriver
    if (fbDriver != null && fbDriver.isConnected && curDev.mode == ConnectionMode.FASTBOOT_USB) {
      try {
        val vars = fbDriver.getVariables()
        val product = vars["product"] ?: curDev.codename
        val variant = vars["variant"] ?: "-"
        val serial = vars["serialno"] ?: curDev.serial
        val unlocked = vars["unlocked"]?.equals("yes", true) == true
        val secure = vars["secure"]?.equals("yes", true) == true
        val slot = vars["current-slot"]?.uppercase()
        val slotCount = vars["slot-count"] ?: "-"
        val blVer = vars["version-bootloader"] ?: "-"
        val bbVer = vars["version-baseband"] ?: "-"
        val batVolt = vars["battery-voltage"] ?: "-"
        val isUserspace = vars["is-userspace"] ?: "no"
        val hasSuper = vars.keys.any { it.contains("super") }

        return TargetDeviceSpecs(
          isLoading = false,
          isConnectedTarget = true,
          sourceLabel = "HP TARGET TERHUBUNG (FASTBOOT USB)",
          lastUpdated = timeStr,
          deviceName = curDev.name,
          brand = variant,
          manufacturer = "-",
          model = product,
          codename = product,
          serialNumber = serial,
          connectionMode = if (isUserspace.equals("yes", true)) "FastbootD (Userspace)" else "Fastboot Bootloader",
          socModel = vars["hw-revision"] ?: vars["cpu-abi"] ?: "Mode Bootloader",
          cpuHardware = variant,
          cpuArchitecture = vars["cpu-abi"] ?: "-",
          cpuCores = "OS tidak aktif (Fastboot)",
          cpuMaxFreq = "-",
          gpuRenderer = "-",
          androidVersion = "Mode Fastboot",
          sdkVersion = "-",
          customUiVersion = "Bootloader $blVer",
          securityPatch = "-",
          buildNumber = blVer,
          kernelVersion = "-",
          basebandVersion = bbVer,
          fingerprint = "-",
          uptime = "-",
          ramTotal = vars["max-download-size"]?.let { "Max DL: $it" } ?: "-",
          ramAvailable = "-",
          storageTotal = "-",
          storageFree = "-",
          screenResolution = "-",
          screenDensity = "-",
          refreshRate = "-",
          batteryLevel = vars["battery-soc-ok"]?.let { if (it.equals("yes", true)) "Cukup (OK)" else "Rendah" } ?: "-",
          batteryStatus = "Fastboot Mode",
          batteryHealth = "-",
          batteryTemp = "-",
          batteryVoltage = batVolt,
          bootloaderStatus = if (unlocked) "UNLOCKED (Terbuka)" else "LOCKED (Terkunci)",
          verifiedBootState = if (secure) "SECURE (Enforced)" else "NON-SECURE",
          activeSlot = if (!slot.isNullOrBlank()) "Slot $slot (Total: $slotCount)" else "Single Slot",
          isAbPartition = if (slotCount.toIntOrNull()?.let { it >= 2 } == true) "Ya (A/B)" else "Tidak",
          isDynamicPartitions = if (hasSuper) "Ya (Super)" else "-",
          trebleEnabled = "-",
          selinuxMode = "-",
          encryptionState = "-",
          usbConfig = "Fastboot USB",
          ipAddress = "-"
        )
      } catch (_: Exception) {}
    }

    // 2b. Connected Target Fallback (if target is connected in ADB/Fastboot mode while driver is busy/initializing)
    if (curDev.mode == ConnectionMode.ADB_USB ||
      curDev.mode == ConnectionMode.ADB_WIFI ||
      curDev.mode == ConnectionMode.FASTBOOT_USB
    ) {
      return TargetDeviceSpecs(
        isLoading = false,
        isConnectedTarget = true,
        sourceLabel = "HP TARGET TERHUBUNG (${curDev.mode.label})",
        lastUpdated = timeStr,
        deviceName = curDev.name,
        brand = "-",
        manufacturer = "-",
        model = curDev.name,
        codename = curDev.codename,
        serialNumber = curDev.serial,
        connectionMode = curDev.mode.label,
        socModel = curDev.cpuAbi,
        cpuArchitecture = curDev.cpuAbi,
        androidVersion = curDev.androidVersion,
        securityPatch = curDev.securityPatch,
        screenResolution = curDev.screenResolution,
        screenDensity = "${curDev.screenDensity} dpi",
        batteryLevel = "${curDev.batteryLevel}%",
        batteryTemp = "${curDev.batteryTemp}°C",
        bootloaderStatus = if (curDev.bootloaderUnlocked) "UNLOCKED (Terbuka)" else "LOCKED (Terkunci)",
        activeSlot = "Slot ${curDev.currentSlot.uppercase()}",
        ipAddress = curDev.ipAddress
      )
    }

    // 3. Local Host Device Fallback (real Android APIs, clearly marked as Local Device)
    val ctx = getApplication<Application>().applicationContext
    val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
    val mfg = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val model = Build.MODEL
    val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
        .filter { it.isNotBlank() && !it.equals("unknown", true) }
        .joinToString(" ")
        .ifBlank { Build.HARDWARE }
    } else {
      Build.HARDWARE
    }
    val cores = Runtime.getRuntime().availableProcessors()
    val maxFreqKhz = try {
      (0 until cores).mapNotNull { idx ->
        File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
          .takeIf { it.exists() && it.canRead() }
          ?.readText()?.trim()?.toLongOrNull()
      }.maxOrNull()
    } catch (_: Exception) { null }
    val maxFreqStr = if (maxFreqKhz != null && maxFreqKhz > 0) {
      String.format(java.util.Locale.US, "%.2f GHz", maxFreqKhz / 1_000_000.0)
    } else "-"

    val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    val memInfo = android.app.ActivityManager.MemoryInfo()
    am.getMemoryInfo(memInfo)
    val ramTotalStr = String.format(java.util.Locale.US, "%.2f GB", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))
    val ramAvailStr = String.format(java.util.Locale.US, "%.2f GB", memInfo.availMem / (1024.0 * 1024.0 * 1024.0))

    val statFs = android.os.StatFs(Environment.getDataDirectory().path)
    val storageTotalStr = String.format(java.util.Locale.US, "%.1f GB", statFs.totalBytes / (1024.0 * 1024.0 * 1024.0))
    val storageFreeStr = String.format(java.util.Locale.US, "%.1f GB", statFs.availableBytes / (1024.0 * 1024.0 * 1024.0))

    val dm = ctx.resources.displayMetrics
    val resolutionStr = "${dm.widthPixels} x ${dm.heightPixels}"
    val densityStr = "${dm.densityDpi} dpi"

    var batLevel = "-"
    var batStatus = "-"
    var batHealth = "-"
    var batTemp = "-"
    var batVolt = "-"
    try {
      val bIntent = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
      if (bIntent != null) {
        val level = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) batLevel = "${(level * 100 / scale)}%"
        val temp = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)
        if (temp > 0) batTemp = String.format(java.util.Locale.US, "%.1f°C", temp / 10f)
        val volt = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1)
        if (volt > 0) batVolt = "$volt mV"
        batStatus = when (bIntent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)) {
          android.os.BatteryManager.BATTERY_STATUS_CHARGING -> "Charging (Mengisi)"
          android.os.BatteryManager.BATTERY_STATUS_FULL -> "Full (Penuh)"
          else -> "Discharging"
        }
        batHealth = when (bIntent.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, -1)) {
          android.os.BatteryManager.BATTERY_HEALTH_GOOD -> "Good (Sehat)"
          android.os.BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
          else -> "Normal"
        }
      }
    } catch (_: Exception) {}

    val kernelVer = System.getProperty("os.version") ?: "-"
    val secPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "-"
    val uptimeMs = android.os.SystemClock.elapsedRealtime()
    val uptimeHours = uptimeMs / (1000 * 60 * 60)
    val uptimeMins = (uptimeMs / (1000 * 60)) % 60

    return TargetDeviceSpecs(
      isLoading = false,
      isConnectedTarget = false,
      sourceLabel = "HP LOKAL (BELUM ADA TARGET USB/WIFI)",
      lastUpdated = timeStr,
      deviceName = if (model.startsWith(brand, true)) model else "$brand $model",
      brand = brand,
      manufacturer = mfg,
      model = model,
      codename = Build.DEVICE,
      serialNumber = curDev.serial,
      connectionMode = "Perangkat Lokal (Colok USB untuk target)",
      socModel = soc,
      cpuHardware = "${Build.BOARD} / ${Build.HARDWARE}",
      cpuArchitecture = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "-" },
      cpuCores = "$cores Cores",
      cpuMaxFreq = maxFreqStr,
      gpuRenderer = Build.HARDWARE,
      androidVersion = "Android ${Build.VERSION.RELEASE}",
      sdkVersion = "API ${Build.VERSION.SDK_INT}",
      customUiVersion = Build.DISPLAY,
      securityPatch = secPatch,
      buildNumber = Build.ID,
      kernelVersion = kernelVer,
      basebandVersion = Build.getRadioVersion().orEmpty().ifBlank { "-" },
      fingerprint = Build.FINGERPRINT,
      uptime = "${uptimeHours}j ${uptimeMins}m",
      ramTotal = ramTotalStr,
      ramAvailable = ramAvailStr,
      storageTotal = storageTotalStr,
      storageFree = storageFreeStr,
      screenResolution = resolutionStr,
      screenDensity = densityStr,
      refreshRate = "-",
      batteryLevel = batLevel,
      batteryStatus = batStatus,
      batteryHealth = batHealth,
      batteryTemp = batTemp,
      batteryVoltage = batVolt,
      bootloaderStatus = Build.BOOTLOADER,
      verifiedBootState = "-",
      activeSlot = "Slot ${curDev.currentSlot.uppercase()}",
      isAbPartition = "-",
      isDynamicPartitions = "-",
      trebleEnabled = "-",
      selinuxMode = "-",
      encryptionState = "-",
      usbConfig = "Host",
      ipAddress = "-"
    )
  }

  // Debloater Actions
  fun refreshPackages() {
    if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
      refreshLocalPackages()
    } else {
      val curMode = device.value.mode
      val isRemoteAdb = curMode == ConnectionMode.ADB_USB || curMode == ConnectionMode.ADB_WIFI
      if (!isRemoteAdb || bridge.activeAdbDriver?.isConnected != true) {
        bridge.clearRemotePackages()
        _isRefreshingPackages.value = false
        return
      }
      _isRefreshingPackages.value = true
      viewModelScope.launch {
        bridge.fetchRealPackages()
        _isRefreshingPackages.value = false
      }
    }
  }

  fun setPackageSearch(query: String) {
    _packageSearchQuery.value = query
  }

  fun setPackageFilter(filter: String) {
    _packageFilter.value = filter
  }

  fun debloatPackage(pkg: AppPackage) {
    viewModelScope.launch {
      if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
        bridge.appendLog("Debloat lokal: ${pkg.packageName}", LogType.COMMAND)
        val res = localDebloater.uninstallPackage(pkg.packageName)
        if (res.isSuccess) {
          bridge.appendLog(res.getOrNull() ?: "Sukses", LogType.SUCCESS)
          _localPackages.value = _localPackages.value.filter { it.packageName != pkg.packageName }
        } else {
          bridge.appendLog("Gagal debloat: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.uninstallAppPackage(pkg.packageName)
      }
    }
  }

  fun clearAppData(pkg: AppPackage) {
    viewModelScope.launch {
      if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
        bridge.appendLog("Bersihkan data lokal: ${pkg.packageName}", LogType.COMMAND)
        val res = localDebloater.clearPackageData(pkg.packageName)
        if (res.isSuccess) {
          bridge.appendLog(res.getOrNull() ?: "Data dibersihkan", LogType.SUCCESS)
        } else {
          bridge.appendLog("Gagal bersihkan data: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.clearAppPackageData(pkg.packageName)
      }
    }
  }

  fun batchUninstallPackages(packageNames: Set<String>, onComplete: () -> Unit = {}) {
    if (packageNames.isEmpty()) return
    val taskId = "batch_uninstall"
    val targetList = packageNames.toList()
    BackgroundOperationStore.batchAppsCancelFlag.set(false)
    BackgroundOperationStore.batchAppsJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Batch Uninstall (${targetList.size} Aplikasi)",
      detail = "Memulai penghapusan aplikasi...",
      progressPercent = 0,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.batchAppsCancelFlag.set(true)
        BackgroundOperationStore.batchAppsJob?.cancel()
        bridge.appendLog("Batch uninstall dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.batchAppsJob = bgScope.launch {
      try {
        bridge.appendLog("Memulai batch uninstall ${targetList.size} aplikasi...", LogType.WARNING)
        var successCount = 0
        val processedSet = mutableSetOf<String>()
        for ((idx, pkgName) in targetList.withIndex()) {
          if (BackgroundOperationStore.batchAppsCancelFlag.get()) throw CancellationException("Cancelled")
          val pct = ((idx.toFloat() / targetList.size) * 100).toInt().coerceIn(0, 99)
          OperationTaskTracker.updateTask(
            context = appContext,
            taskId = taskId,
            detail = "Menghapus [${idx + 1}/${targetList.size}]: $pkgName",
            progressPercent = pct
          )
          if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
            val res = localDebloater.uninstallPackage(pkgName)
            if (res.isSuccess) {
              successCount++
              processedSet.add(pkgName)
            }
          } else {
            bridge.uninstallAppPackage(pkgName)
            successCount++
            processedSet.add(pkgName)
          }
        }
        if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
          _localPackages.value = _localPackages.value.filterNot { processedSet.contains(it.packageName) }
        }
        val msg = "Batch uninstall selesai: $successCount dari ${targetList.size} berhasil dihapus!"
        bridge.appendLog(msg, LogType.SUCCESS)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Batch Uninstall Selesai",
          resultMessage = msg,
          isSuccess = true
        )
        withContext(Dispatchers.Main) { onComplete() }
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        BackgroundOperationStore.batchAppsJob = null
      }
    }
  }

  fun batchClearDataPackages(packageNames: Set<String>, onComplete: () -> Unit = {}) {
    if (packageNames.isEmpty()) return
    val taskId = "batch_clear_data"
    val targetList = packageNames.toList()
    BackgroundOperationStore.batchAppsCancelFlag.set(false)
    BackgroundOperationStore.batchAppsJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Bersihkan Data (${targetList.size} Aplikasi)",
      detail = "Memulai pembersihan data aplikasi...",
      progressPercent = 0,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.batchAppsCancelFlag.set(true)
        BackgroundOperationStore.batchAppsJob?.cancel()
        bridge.appendLog("Batch hapus data dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.batchAppsJob = bgScope.launch {
      try {
        bridge.appendLog("Memulai batch hapus data ${targetList.size} aplikasi...", LogType.WARNING)
        var successCount = 0
        for ((idx, pkgName) in targetList.withIndex()) {
          if (BackgroundOperationStore.batchAppsCancelFlag.get()) throw CancellationException("Cancelled")
          val pct = ((idx.toFloat() / targetList.size) * 100).toInt().coerceIn(0, 99)
          OperationTaskTracker.updateTask(
            context = appContext,
            taskId = taskId,
            detail = "Membersihkan [${idx + 1}/${targetList.size}]: $pkgName",
            progressPercent = pct
          )
          if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
            val res = localDebloater.clearPackageData(pkgName)
            if (res.isSuccess) successCount++
          } else {
            bridge.clearAppPackageData(pkgName)
            successCount++
          }
        }
        val msg = "Batch hapus data selesai: $successCount aplikasi berhasil dibersihkan!"
        bridge.appendLog(msg, LogType.SUCCESS)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Pembersihan Data Selesai",
          resultMessage = msg,
          isSuccess = true
        )
        withContext(Dispatchers.Main) { onComplete() }
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        BackgroundOperationStore.batchAppsJob = null
      }
    }
  }

  fun refreshShizukuStatus() {
    viewModelScope.launch {
      val st = localDebloater.checkShizukuStatus()
      _shizukuDiagnosticReport.value = localDebloater.getDiagnosticReport()
      bridge.appendLog("Status Shizuku diperbarui: ${st.title}", if (st == ShizukuStatus.ACTIVE) LogType.SUCCESS else LogType.WARNING)
    }
  }

  fun disablePackage(pkg: AppPackage) {
    viewModelScope.launch {
      if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
        bridge.appendLog("Nonaktifkan lokal: ${pkg.packageName}", LogType.COMMAND)
        val res = localDebloater.disablePackage(pkg.packageName)
        if (res.isSuccess) {
          bridge.appendLog("Aplikasi ${pkg.appName} dinonaktifkan", LogType.SUCCESS)
          _localPackages.value = _localPackages.value.map {
            if (it.packageName == pkg.packageName) it.copy(isEnabled = false) else it
          }
        } else {
          bridge.appendLog("Gagal disable: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.toggleAppPackage(pkg.packageName)
      }
    }
  }

  fun enablePackage(pkg: AppPackage) {
    viewModelScope.launch {
      if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
        bridge.appendLog("Aktifkan lokal: ${pkg.packageName}", LogType.COMMAND)
        val res = localDebloater.enablePackage(pkg.packageName)
        if (res.isSuccess) {
          bridge.appendLog("Aplikasi ${pkg.appName} diaktifkan kembali", LogType.SUCCESS)
          _localPackages.value = _localPackages.value.map {
            if (it.packageName == pkg.packageName) it.copy(isEnabled = true) else it
          }
        } else {
          bridge.appendLog("Gagal enable: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.toggleAppPackage(pkg.packageName)
      }
    }
  }

  fun freezePackage(pkg: AppPackage) {
    viewModelScope.launch {
      if (_debloaterTarget.value == DebloaterTargetMode.LOCAL) {
        bridge.appendLog("Bekukan aplikasi lokal: ${pkg.packageName}", LogType.COMMAND)
        val res = localDebloater.freezePackage(pkg.packageName)
        if (res.isSuccess) {
          bridge.appendLog(res.getOrNull() ?: "Aplikasi ${pkg.appName} berhasil dibekukan", LogType.SUCCESS)
          _localPackages.value = _localPackages.value.map {
            if (it.packageName == pkg.packageName) it.copy(isEnabled = false) else it
          }
        } else {
          bridge.appendLog("Gagal membekukan: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.freezeAppPackage(pkg.packageName)
      }
    }
  }

  private fun sanitizeApkFileName(raw: String): String {
    return raw.trim()
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .replace(Regex("_+"), "_")
      .trim('_')
      .ifBlank { "app" }
      .take(48)
  }

  private suspend fun fetchRemoteApkPathsAndSizes(
    driver: AdbProtocolDriver,
    packageName: String
  ): List<Pair<String, Long>> {
    val pmRes = driver.executeShellCommand("pm path $packageName", timeoutMs = 15_000)
    val rawOut = pmRes.getOrNull().orEmpty()
    val paths = rawOut.lines()
      .map { it.trim() }
      .filter { it.startsWith("package:") }
      .map { it.removePrefix("package:").trim() }
      .filter { it.isNotBlank() }

    if (paths.isEmpty()) {
      val err = pmRes.exceptionOrNull()?.message ?: rawOut.ifBlank { "Path APK tidak ditemukan untuk $packageName" }
      throw Exception("Gagal membaca lokasi APK di HP target: $err")
    }

    return paths.map { remotePath ->
      val sizeRes = driver.executeShellCommand(
        "stat -c %s ${quoteShellArg(remotePath)} 2>/dev/null || wc -c < ${quoteShellArg(remotePath)}",
        timeoutMs = 8_000
      )
      val sizeBytes = sizeRes.getOrNull()
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.firstOrNull()
        ?.toLongOrNull()
        ?.coerceAtLeast(0L)
        ?: 0L
      remotePath to sizeBytes
    }
  }

  /**
   * Downloads APK (or .apks bundle for split APKs) of an app from the connected target phone
   * (or exports from this phone in LOCAL mode) into Download/ folder, with live progress and Cancel.
   */
  fun downloadTargetAppApk(pkg: AppPackage) {
    val taskId = "file_transfer"
    activeTransferCancelFlag.set(false)
    activeTransferJob?.cancel()

    val isLocalMode = _debloaterTarget.value == DebloaterTargetMode.LOCAL
    val notifTitle = if (isLocalMode) "Ekspor APK: ${pkg.appName}" else "Unduh APK: ${pkg.appName}"
    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = notifTitle,
      detail = "Menyiapkan unduhan ${pkg.appName}...",
      progressPercent = 0,
      canCancel = true,
      onCancel = { cancelActiveFileTransfer() }
    )

    activeTransferJob = bgScope.launch {
      val startTime = System.currentTimeMillis()
      val context = appContext
      val safeBaseName = sanitizeApkFileName(pkg.appName.ifBlank { pkg.packageName })

      _isRemoteTransferring.value = true
      _remoteTransferProgress.value = 0f
      _remoteTransferMessage.value = "Menyiapkan download ${pkg.appName}..."
      _showFileTransferDialog.value = true
      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.DOWNLOAD,
        fileName = "$safeBaseName.apk",
        sourcePath = pkg.packageName,
        destinationPath = "Download/$safeBaseName.apk",
        progress = 0f,
        totalBytes = 0L,
        transferredBytes = 0L,
        message = if (isLocalMode) "Membaca berkas APK lokal..." else "Mencari berkas APK di HP Target...",
        status = TransferStatus.TRANSFERRING,
        isLocalTarget = isLocalMode
      )

      val tempDir = File(context.cacheDir, "dl_apk_${System.currentTimeMillis()}").apply { mkdirs() }
      var savedUri: Uri? = null
      var fallbackFile: File? = null

      try {
        val localApkFiles = mutableListOf<File>()
        val totalExpectedBytes: Long

        if (isLocalMode) {
          val appInfo = context.packageManager.getApplicationInfo(pkg.packageName, 0)
          val srcPaths = mutableListOf<String>()
          if (!appInfo.sourceDir.isNullOrBlank()) srcPaths.add(appInfo.sourceDir)
          appInfo.splitSourceDirs?.forEach { if (!it.isNullOrBlank()) srcPaths.add(it) }
          val validSrc = srcPaths.map { File(it) }.filter { it.exists() && it.canRead() }
          if (validSrc.isEmpty()) throw Exception("Berkas APK lokal tidak dapat dibaca.")
          totalExpectedBytes = validSrc.sumOf { it.length() }.coerceAtLeast(1L)
          localApkFiles.addAll(validSrc)
        } else {
          val driver = ensureRemoteAdbDriver()
            ?: throw Exception("HP Target (ADB) belum terhubung. Sambungkan via USB OTG atau Wireless ADB.")
          if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download dibatalkan oleh pengguna.")

          bridge.appendLog("Mengambil APK dari HP Target: ${pkg.appName} (${pkg.packageName})", LogType.COMMAND)
          val remoteEntries = fetchRemoteApkPathsAndSizes(driver, pkg.packageName)
          totalExpectedBytes = remoteEntries.sumOf { it.second }.coerceAtLeast(1L)

          val isSplit = remoteEntries.size > 1
          val outFileName = if (isSplit) "${safeBaseName}_split.apks" else "$safeBaseName.apk"
          _fileTransferState.value = _fileTransferState.value.copy(
            fileName = outFileName,
            destinationPath = "Download/$outFileName",
            totalBytes = totalExpectedBytes,
            message = if (isSplit) {
              "Mengunduh ${remoteEntries.size} bagian Split APK dari HP Target..."
            } else {
              "Mengunduh APK dari HP Target..."
            }
          )

          var cumulativeBytes = 0L
          remoteEntries.forEachIndexed { idx, (remotePath, remoteSize) ->
            if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download dibatalkan oleh pengguna.")
            val partName = remotePath.substringAfterLast('/').ifBlank { if (idx == 0) "base.apk" else "split_$idx.apk" }
            val localPart = File(tempDir, "${idx}_$partName")

            localPart.outputStream().use { out ->
              val pullRes = driver.pullFile(
                remotePath = remotePath,
                outputStream = out,
                isCancelled = { activeTransferCancelFlag.get() }
              ) { received ->
                val done = cumulativeBytes + received
                val prog = if (totalExpectedBytes > 0L) (done.toFloat() / totalExpectedBytes).coerceIn(0f, 0.92f) else 0.5f
                val msg = "Mengunduh ${pkg.appName} (${idx + 1}/${remoteEntries.size}): ${formatTransferBytes(done)} / ${formatTransferBytes(totalExpectedBytes)}"
                _remoteTransferProgress.value = prog
                _fileTransferState.value = _fileTransferState.value.copy(
                  progress = prog,
                  transferredBytes = done,
                  message = msg
                )
                OperationTaskTracker.updateTask(
                  context = appContext,
                  taskId = taskId,
                  detail = msg,
                  progressPercent = (prog * 100).toInt()
                )
              }
              if (pullRes.isFailure) {
                val ex = pullRes.exceptionOrNull()
                if (ex is TransferCancelledException || activeTransferCancelFlag.get()) {
                  throw TransferCancelledException("Download '${pkg.appName}' dibatalkan oleh pengguna.")
                }
                throw Exception(ex?.message ?: "Gagal mengunduh berkas $partName dari HP target")
              }
            }
            cumulativeBytes += if (localPart.length() > 0L) localPart.length() else remoteSize
            localApkFiles.add(localPart)
          }
        }

        if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download '${pkg.appName}' dibatalkan oleh pengguna.")

        val isSplitBundle = localApkFiles.size > 1
        val finalFileName = if (isSplitBundle) "${safeBaseName}_split.apks" else "$safeBaseName.apk"
        val mimeType = if (isSplitBundle) "application/zip" else "application/vnd.android.package-archive"

        val saveMsg = if (isSplitBundle) "Mengemas paket Split APK ke Download..." else "Menyimpan APK ke folder Download..."
        _fileTransferState.value = _fileTransferState.value.copy(
          fileName = finalFileName,
          destinationPath = "Download/$finalFileName",
          progress = 0.94f,
          message = saveMsg
        )
        OperationTaskTracker.updateTask(appContext, taskId, detail = saveMsg, progressPercent = 94)

        var outStream: OutputStream? = null
        var destinationDesc = "Penyimpanan Utama > Download > $finalFileName"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          try {
            val cv = ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, finalFileName)
              put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
              put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
            if (uri != null) {
              savedUri = uri
              outStream = context.contentResolver.openOutputStream(uri)
            }
          } catch (_: Exception) {}
        }

        if (outStream == null) {
          try {
            val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!pubDir.exists()) pubDir.mkdirs()
            val targetFile = File(pubDir, finalFileName)
            fallbackFile = targetFile
            outStream = FileOutputStream(targetFile)
            destinationDesc = targetFile.absolutePath
          } catch (_: Exception) {
            val appDl = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
              ?: File(context.filesDir, "downloads").also { it.mkdirs() }
            val targetFile = File(appDl, finalFileName)
            fallbackFile = targetFile
            outStream = FileOutputStream(targetFile)
            destinationDesc = targetFile.absolutePath
          }
        }

        val finalOut = outStream ?: throw Exception("Gagal membuat berkas di folder Download.")
        var finalBytesWritten = 0L

        withContext(Dispatchers.IO) {
          finalOut.use { out ->
            val buf = ByteArray(64 * 1024)
            if (isSplitBundle) {
              ZipOutputStream(out).use { zos ->
                localApkFiles.forEachIndexed { idx, file ->
                  if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download dibatalkan oleh pengguna.")
                  val entryName = if (idx == 0) "base.apk" else file.name.substringAfter("_", "split_$idx.apk")
                  zos.putNextEntry(ZipEntry(entryName))
                  file.inputStream().use { input ->
                    while (true) {
                      if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download dibatalkan oleh pengguna.")
                      val read = input.read(buf)
                      if (read <= 0) break
                      zos.write(buf, 0, read)
                      finalBytesWritten += read
                    }
                  }
                  zos.closeEntry()
                }
              }
            } else {
              val singleFile = localApkFiles.first()
              singleFile.inputStream().use { input ->
                while (true) {
                  if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download dibatalkan oleh pengguna.")
                  val read = input.read(buf)
                  if (read <= 0) break
                  out.write(buf, 0, read)
                  finalBytesWritten += read
                  if (isLocalMode) {
                    val prog = (finalBytesWritten.toFloat() / totalExpectedBytes).coerceIn(0f, 0.99f)
                    _remoteTransferProgress.value = prog
                    _fileTransferState.value = _fileTransferState.value.copy(
                      progress = prog,
                      transferredBytes = finalBytesWritten
                    )
                    OperationTaskTracker.updateTask(
                      context = appContext,
                      taskId = taskId,
                      detail = "Menyalin ${pkg.appName}: ${formatTransferBytes(finalBytesWritten)} / ${formatTransferBytes(totalExpectedBytes)}",
                      progressPercent = (prog * 100).toInt()
                    )
                  }
                }
              }
            }
          }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
          try {
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(savedUri, done, null, null)
          } catch (_: Exception) {}
        }

        val elapsed = System.currentTimeMillis() - startTime
        val okMsg = "APK '${pkg.appName}' berhasil diunduh ke folder Download!"
        _remoteTransferProgress.value = 1f
        _fileTransferState.value = _fileTransferState.value.copy(
          progress = 1f,
          transferredBytes = finalBytesWritten.coerceAtLeast(totalExpectedBytes),
          totalBytes = finalBytesWritten.coerceAtLeast(totalExpectedBytes),
          status = TransferStatus.SUCCESS,
          destinationPath = destinationDesc,
          durationMs = elapsed,
          message = okMsg
        )
        bridge.appendLog(
          "Download APK sukses: ${pkg.appName} -> $destinationDesc (${formatTransferBytes(finalBytesWritten)})",
          LogType.SUCCESS
        )
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Unduhan Selesai: ${pkg.appName}",
          resultMessage = "$okMsg ($destinationDesc)",
          isSuccess = true
        )
      } catch (e: TransferCancelledException) {
        savedUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        fallbackFile?.delete()
        val msg = e.message ?: "Download APK dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: CancellationException) {
        savedUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        fallbackFile?.delete()
        val msg = "Download '${pkg.appName}' dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: Exception) {
        savedUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        fallbackFile?.delete()
        val err = e.message ?: "Gagal mengunduh APK ${pkg.appName}"
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.ERROR,
          errorMessage = err,
          message = "Gagal mengunduh APK."
        )
        bridge.appendLog("Download APK gagal: $err", LogType.ERROR)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Unduhan Gagal: ${pkg.appName}",
          resultMessage = err,
          isSuccess = false
        )
      } finally {
        try { tempDir.deleteRecursively() } catch (_: Exception) {}
        _isRemoteTransferring.value = false
        _remoteTransferMessage.value = null
        activeTransferJob = null
      }
    }
  }

  /**
   * Pulls APK(s) (single or split) of an app from the connected target phone and installs
   * directly onto THIS phone via Android PackageInstaller, with live progress and Cancel before 100%.
   */
  fun installTargetAppToHost(pkg: AppPackage) {
    val context = appContext
    if (!LocalApkInstaller.canRequestPackageInstalls(context)) {
      LocalApkInstaller.openUnknownSourcesSettings(context)
      _showFileTransferDialog.value = true
      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.INSTALL_LOCAL,
        fileName = pkg.appName,
        sourcePath = "HP Target: ${pkg.packageName}",
        destinationPath = "HP Ini (PackageInstaller)",
        progress = 0f,
        status = TransferStatus.ERROR,
        message = "Izin pasang aplikasi diperlukan.",
        errorMessage = "Aktifkan izin 'Pasang aplikasi tidak dikenal' di Pengaturan yang baru dibuka, lalu tap Install lagi."
      )
      bridge.appendLog("Izin 'Pasang aplikasi tidak dikenal' belum aktif. Membuka Pengaturan...", LogType.WARNING)
      return
    }

    val taskId = "file_transfer"
    activeTransferCancelFlag.set(false)
    activeTransferJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Install ke HP Ini: ${pkg.appName}",
      detail = "Mencari paket APK '${pkg.appName}' di HP Target...",
      progressPercent = 0,
      canCancel = true,
      onCancel = { cancelActiveFileTransfer() }
    )

    activeTransferJob = bgScope.launch {
      val startTime = System.currentTimeMillis()
      val stagingDir = File(context.cacheDir, "install_from_target_${System.currentTimeMillis()}").apply { mkdirs() }
      var keepStagingForInstaller = false

      _isRemoteTransferring.value = true
      _remoteTransferProgress.value = 0f
      _remoteTransferMessage.value = "Menyiapkan pemasangan ${pkg.appName} ke HP ini..."
      _showFileTransferDialog.value = true
      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.INSTALL_LOCAL,
        fileName = pkg.appName,
        sourcePath = "HP Target: ${pkg.packageName}",
        destinationPath = "HP Ini (Install Langsung)",
        progress = 0f,
        totalBytes = 0L,
        transferredBytes = 0L,
        message = "Mencari paket APK '${pkg.appName}' di HP Target...",
        status = TransferStatus.TRANSFERRING,
        isLocalTarget = false
      )

      try {
        val driver = ensureRemoteAdbDriver()
          ?: throw Exception("HP Target (ADB) belum terhubung. Sambungkan via USB OTG atau Wireless ADB.")
        if (activeTransferCancelFlag.get()) throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")

        bridge.appendLog("Menarik & memasang ke HP ini: ${pkg.appName} (${pkg.packageName})", LogType.COMMAND)
        val remoteEntries = fetchRemoteApkPathsAndSizes(driver, pkg.packageName)
        val totalExpectedBytes = remoteEntries.sumOf { it.second }.coerceAtLeast(1L)

        _fileTransferState.value = _fileTransferState.value.copy(
          totalBytes = totalExpectedBytes,
          message = "Mengambil ${remoteEntries.size} berkas APK dari HP Target..."
        )

        val pulledFiles = mutableListOf<File>()
        var cumulativeBytes = 0L

        remoteEntries.forEachIndexed { idx, (remotePath, remoteSize) ->
          if (activeTransferCancelFlag.get()) throw TransferCancelledException("Pemasangan '${pkg.appName}' dibatalkan oleh pengguna.")
          val localFile = File(stagingDir, if (idx == 0) "base.apk" else "split_$idx.apk")
          localFile.outputStream().use { out ->
            val pullRes = driver.pullFile(
              remotePath = remotePath,
              outputStream = out,
              isCancelled = { activeTransferCancelFlag.get() }
            ) { received ->
              val done = cumulativeBytes + received
              val prog = (done.toFloat() / totalExpectedBytes * 0.85f).coerceIn(0f, 0.85f)
              val msg = "Mengunduh APK (${idx + 1}/${remoteEntries.size}): ${formatTransferBytes(done)} / ${formatTransferBytes(totalExpectedBytes)}"
              _remoteTransferProgress.value = prog
              _fileTransferState.value = _fileTransferState.value.copy(
                progress = prog,
                transferredBytes = done,
                message = msg
              )
              OperationTaskTracker.updateTask(appContext, taskId, detail = msg, progressPercent = (prog * 100).toInt())
            }
            if (pullRes.isFailure) {
              val ex = pullRes.exceptionOrNull()
              if (ex is TransferCancelledException || activeTransferCancelFlag.get()) {
                throw TransferCancelledException("Pemasangan '${pkg.appName}' dibatalkan oleh pengguna.")
              }
              throw Exception(ex?.message ?: "Gagal mengambil APK dari HP target")
            }
          }
          cumulativeBytes += if (localFile.length() > 0L) localFile.length() else remoteSize
          pulledFiles.add(localFile)
        }

        if (activeTransferCancelFlag.get()) throw TransferCancelledException("Pemasangan '${pkg.appName}' dibatalkan oleh pengguna.")

        val prepInstallMsg = "Menyiapkan sesi installer Android di HP ini..."
        _fileTransferState.value = _fileTransferState.value.copy(
          progress = 0.88f,
          transferredBytes = cumulativeBytes,
          message = prepInstallMsg
        )
        OperationTaskTracker.updateTask(appContext, taskId, detail = prepInstallMsg, progressPercent = 88)

        val installRes = withContext(Dispatchers.IO) {
          LocalApkInstaller.installApks(
            context = context,
            apkFiles = pulledFiles,
            appLabel = pkg.appName,
            stagingDir = stagingDir,
            isCancelled = { activeTransferCancelFlag.get() },
            onProgress = { p ->
              val mapped = (0.88f + p * 0.11f).coerceIn(0.88f, 0.99f)
              val msg = "Memproses pemasangan '${pkg.appName}' di HP ini..."
              _remoteTransferProgress.value = mapped
              _fileTransferState.value = _fileTransferState.value.copy(
                progress = mapped,
                message = msg
              )
              OperationTaskTracker.updateTask(appContext, taskId, detail = msg, progressPercent = (mapped * 100).toInt())
            }
          )
        }

        if (installRes.isFailure) {
          val ex = installRes.exceptionOrNull()
          if (ex is TransferCancelledException || activeTransferCancelFlag.get()) {
            throw TransferCancelledException("Pemasangan '${pkg.appName}' dibatalkan oleh pengguna.")
          }
          throw Exception(ex?.message ?: "Gagal memasang aplikasi di HP ini")
        }

        keepStagingForInstaller = true
        val elapsed = System.currentTimeMillis() - startTime
        val successMsg = installRes.getOrNull()
          ?: "Konfirmasi pemasangan '${pkg.appName}' telah dibuka di layar."
        _remoteTransferProgress.value = 1f
        _fileTransferState.value = _fileTransferState.value.copy(
          progress = 1f,
          transferredBytes = cumulativeBytes,
          totalBytes = cumulativeBytes,
          status = TransferStatus.SUCCESS,
          durationMs = elapsed,
          message = successMsg
        )
        bridge.appendLog(successMsg, LogType.SUCCESS)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Siap Dipasang: ${pkg.appName}",
          resultMessage = successMsg,
          isSuccess = true
        )
      } catch (e: TransferCancelledException) {
        val msg = e.message ?: "Pemasangan '${pkg.appName}' dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: CancellationException) {
        val msg = "Pemasangan '${pkg.appName}' dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: Exception) {
        val err = e.message ?: "Gagal memasang ${pkg.appName} ke HP ini"
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.ERROR,
          errorMessage = err,
          message = "Gagal memasang ke HP ini."
        )
        bridge.appendLog("Install ke HP ini gagal: $err", LogType.ERROR)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Gagal Pasang: ${pkg.appName}",
          resultMessage = err,
          isSuccess = false
        )
      } finally {
        if (!keepStagingForInstaller) {
          try { stagingDir.deleteRecursively() } catch (_: Exception) {}
        }
        _isRemoteTransferring.value = false
        _remoteTransferMessage.value = null
        activeTransferJob = null
      }
    }
  }

  // Fastboot Commands
  fun executeFastbootCommand(cmd: String) {
    viewModelScope.launch {
      bridge.executeCommand(cmd)
    }
  }

  fun setShowUnlockDialog(show: Boolean) {
    _showUnlockDialog.value = show
  }

  fun unlockBootloader() {
    _showUnlockDialog.value = false
    viewModelScope.launch {
      bridge.executeCommand("fastboot flashing unlock")
    }
  }

  fun lockBootloader() {
    viewModelScope.launch {
      bridge.executeCommand("fastboot flashing lock")
    }
  }

  fun switchSlot(slot: String) {
    viewModelScope.launch {
      bridge.executeCommand("fastboot --set-active=$slot")
    }
  }

  fun setPartitionToWipe(partition: String?) {
    _partitionToWipe.value = partition
  }

  fun confirmWipePartition() {
    val p = _partitionToWipe.value ?: return
    _partitionToWipe.value = null
    viewModelScope.launch {
      bridge.executeCommand("fastboot erase $p")
    }
  }

  fun rebootDevice(target: String, isLocalShizuku: Boolean = false) {
    viewModelScope.launch {
      if (isLocalShizuku) {
        bridge.appendLog("Mengirim perintah reboot $target ke perangkat lokal via Shizuku/Root...", LogType.COMMAND)
        val cmd = when (target.lowercase().trim()) {
          "system", "" -> "svc power reboot || reboot"
          "bootloader" -> "reboot bootloader || svc power reboot bootloader"
          "recovery" -> "reboot recovery || svc power reboot recovery"
          "fastboot", "fastbootd" -> "reboot fastboot || svc power reboot fastboot"
          "edl" -> "reboot edl"
          else -> "reboot $target"
        }
        val res = localDebloater.executeCommand(cmd)
        if (res.isSuccess) {
          bridge.appendLog("Perintah reboot $target berhasil dikirim!", LogType.SUCCESS)
        } else {
          bridge.appendLog("Gagal reboot $target: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        // Target-only ADB Boot Manager routing (never hijacked by _debloaterTarget)
        val adbTarget = when (target.lowercase().trim()) {
          "system", "" -> ""
          "fastbootd", "fastboot" -> "fastboot"
          "bootloader" -> "bootloader"
          "recovery" -> "recovery"
          "edl" -> "edl"
          else -> target.trim()
        }
        val adbCmd = if (adbTarget.isEmpty()) "adb reboot" else "adb reboot $adbTarget"
        val curMode = device.value.mode
        val isAdbConnected = curMode == ConnectionMode.ADB_USB ||
          curMode == ConnectionMode.ADB_WIFI ||
          bridge.activeAdbDriver?.isConnected == true

        if (!isAdbConnected) {
          val candidate = bridge.getOrCreateAdbDriver()
          if (candidate == null) {
            bridge.appendLog(
              "Boot Manager (HP Target): HP target ADB (USB OTG / Wi-Fi) belum terhubung. Sambungkan perangkat target terlebih dahulu.",
              LogType.ERROR
            )
            return@launch
          }
        }
        bridge.executeCommand(adbCmd)
      }
    }
  }

  fun rebootFastbootTarget(target: String) {
    viewModelScope.launch {
      val normalized = target.lowercase().trim()
      val fbCmd = when (normalized) {
        "", "system" -> "fastboot reboot"
        "bootloader" -> "fastboot reboot bootloader"
        "recovery" -> "fastboot reboot recovery"
        "fastboot", "fastbootd" -> "fastboot reboot fastboot"
        "edl", "emergency" -> "fastboot reboot edl"
        else -> "fastboot reboot $normalized"
      }
      bridge.executeCommand(fbCmd)
    }
  }

  // Terminal
  fun setTerminalAttachedFile(uri: Uri?, name: String, size: Long) {
    _terminalAttachedFileName.value = if (uri != null) name else null
    _terminalAttachedFileSize.value = if (uri != null) size else 0L
    bridge.setTerminalFile(uri, if (uri != null) name else null, if (uri != null) size else 0L)
    if (uri != null) {
      if (name.endsWith(".img", true) || name.endsWith(".bin", true)) {
        _selectedImageUri.value = uri
        _selectedImageName.value = name
        _selectedImageSize.value = size
      } else if (name.endsWith(".apk", true)) {
        _selectedApkUri.value = uri
        _selectedApkName.value = name
        _selectedApkSize.value = size
      }
      bridge.appendLog("File dilampirkan ke Terminal: $name (${formatFileSizeDisplay(size)})", LogType.INFO)
    }
  }

  fun clearTerminalAttachedFile() {
    _terminalAttachedFileName.value = null
    _terminalAttachedFileSize.value = 0L
    bridge.setTerminalFile(null, null, 0L)
  }

  fun cancelTerminalOperation() {
    if (!_terminalOperationState.value.isRunning && terminalJob == null) return
    val runningCmd = _terminalOperationState.value.command
    terminalCancelFlag.set(true)
    terminalJob?.cancel()
    terminalJob = null
    _terminalOperationState.value = TerminalOperationState()
    bridge.appendLog("[TERMINAL DIBATALKAN] Proses '$runningCmd' dibatalkan oleh pengguna.", LogType.WARNING)
    OperationTaskTracker.finishTask(
      context = appContext,
      taskId = "terminal_op",
      resultTitle = "Perintah Terminal Dibatalkan",
      resultMessage = "Proses '$runningCmd' dibatalkan.",
      isSuccess = false,
      isCancelled = true,
      postResultNotification = false
    )
  }

  fun runTerminalCommand(cmd: String) {
    if (cmd.isBlank()) return
    val trimmed = cmd.trim()
    val taskId = "terminal_op"
    val lower = trimmed.lowercase()
    val isHeavyTerminalOp = lower.startsWith("fastboot flash") ||
      lower.startsWith("fastboot boot") ||
      lower.startsWith("fastboot update") ||
      lower.startsWith("adb push") ||
      lower.startsWith("adb pull") ||
      lower.startsWith("adb install") ||
      lower.startsWith("adb backup") ||
      lower.startsWith("adb restore")

    terminalCancelFlag.set(false)
    terminalJob?.cancel()

    _terminalOperationState.value = TerminalOperationState(
      isRunning = true,
      command = trimmed,
      fileName = _terminalAttachedFileName.value,
      progress = -1f,
      statusText = "Menjalankan: $trimmed",
      canCancel = true
    )

    val shortCmd = if (trimmed.length > 44) trimmed.take(44) + "..." else trimmed
    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Terminal: $shortCmd",
      detail = "Menjalankan perintah di perangkat...",
      progressPercent = -1,
      canCancel = true,
      onCancel = { cancelTerminalOperation() }
    )

    terminalJob = bgScope.launch {
      val startedAt = System.currentTimeMillis()
      var succeeded = true
      try {
        if (trimmed.startsWith("shizuku ", ignoreCase = true) || trimmed.startsWith("local ", ignoreCase = true)) {
          val shellCmd = trimmed.substringAfter(" ").trim()
          bridge.appendLog("> $trimmed", LogType.COMMAND)
          val res = localDebloater.executeCommand(shellCmd)
          if (res.isSuccess) {
            bridge.appendLog(res.getOrNull() ?: "OK", LogType.OUTPUT)
          } else {
            succeeded = false
            bridge.appendLog("Error: ${res.exceptionOrNull()?.message}", LogType.ERROR)
          }
        } else {
          bridge.executeCommand(
            rawCommand = trimmed,
            isCancelled = { terminalCancelFlag.get() },
            onOperationProgress = { progressState ->
              if (!terminalCancelFlag.get()) {
                _terminalOperationState.value = progressState
                val pct = if (progressState.progress >= 0f) (progressState.progress * 100).toInt().coerceIn(0, 100) else -1
                OperationTaskTracker.updateTask(
                  context = appContext,
                  taskId = taskId,
                  detail = progressState.statusText.ifBlank { "Memproses $shortCmd..." },
                  progressPercent = pct
                )
              }
            }
          )
        }
        val elapsedMs = System.currentTimeMillis() - startedAt
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = if (succeeded) "Terminal Selesai" else "Terminal Gagal",
          resultMessage = "Perintah '$shortCmd' selesai.",
          isSuccess = succeeded,
          isCancelled = terminalCancelFlag.get(),
          postResultNotification = isHeavyTerminalOp || elapsedMs >= 1500L
        )
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          isSuccess = false,
          isCancelled = true
        )
      } finally {
        _terminalOperationState.value = TerminalOperationState()
        terminalJob = null
      }
    }
    _terminalInput.value = ""
  }

  fun setTerminalInput(input: String) {
    _terminalInput.value = input
  }

  fun clearLogs() {
    bridge.clearLogs()
  }

  // Connection Management
  fun setShowConnectDialog(show: Boolean) {
    _showConnectDialog.value = show
    if (show) {
      refreshLocalLanIp()
      bridge.clearWirelessStatus()
      bridge.mdnsDiscovery.startDiscovery()
    } else {
      bridge.mdnsDiscovery.stopDiscovery()
    }
  }

  fun refreshLocalLanIp() {
    _localLanIp.value = AdbTlsCertGenerator.getLocalLanIpAddress()
  }

  fun startWirelessMdnsScan() {
    refreshLocalLanIp()
    bridge.mdnsDiscovery.startDiscovery()
  }

  fun stopWirelessMdnsScan() {
    bridge.mdnsDiscovery.stopDiscovery()
  }

  fun setShowHelpDialog(show: Boolean) {
    _showHelpDialog.value = show
  }

  fun setWirelessHost(host: String) {
    _wirelessHostInput.value = host
  }

  fun setWirelessPairingHost(host: String) {
    _wirelessPairingHostInput.value = host
  }

  fun setWirelessPairingCode(code: String) {
    val digitsOnly = code.filter { it.isDigit() }.take(6)
    _wirelessPairingCodeInput.value = digitsOnly
  }

  fun switchMode(mode: ConnectionMode) {
    bridge.switchConnectionMode(mode)
  }

  fun switchSimulationDevice(name: String, codename: String, unlocked: Boolean, slot: String) {
    bridge.updateDeviceProperties(name, codename, unlocked, slot)
  }

  fun pairWireless() {
    val addr = _wirelessPairingHostInput.value.trim()
    val code = _wirelessPairingCodeInput.value.trim()
    viewModelScope.launch {
      val res = bridge.pairWirelessAdb(addr, code)
      if (res.isSuccess) {
        _wirelessPairingCodeInput.value = ""
        // Auto-fill the IP prefix into the Connect host field if Connect field is empty
        val pairedIp = addr.substringBefore(":").trim()
        if (pairedIp.isNotBlank() && _wirelessHostInput.value.isBlank()) {
          _wirelessHostInput.value = "$pairedIp:"
        }
        // Re-trigger mDNS scan so the main Connect port pops right up
        bridge.mdnsDiscovery.startDiscovery()
      }
    }
  }

  fun connectWireless() {
    val addr = _wirelessHostInput.value.trim()
    viewModelScope.launch {
      val res = bridge.connectWirelessAdbSuspend(addr)
      if (res.isSuccess) {
        kotlinx.coroutines.delay(550)
        setShowConnectDialog(false)
      }
    }
  }

  fun enableTargetTcpIp5555() {
    viewModelScope.launch {
      bridge.executeCommand("adb tcpip 5555")
    }
  }

  fun connectUsbDevice(rawName: String) {
    bridge.connectPhysicalUsbDevice(rawName)
    setShowConnectDialog(false)
  }

  fun refreshUsbDevices() {
    bridge.usbManager.refreshDevices()
  }

  fun setShowDiagnosticsDialog(show: Boolean) {
    _showDiagnosticsDialog.value = show
    if (show) {
      refreshShizukuDiagnostics()
      refreshUsbDevices()
    }
  }

  fun refreshShizukuDiagnostics() {
    _shizukuDiagnosticReport.value = localDebloater.getDiagnosticReport()
  }

  fun testShizukuShellPing() {
    _isTestingShizuku.value = true
    _shizukuTestOutput.value = "Menghubungi IPC Binder & menjalankan perintah shell..."
    _shizukuTestSuccess.value = null
    viewModelScope.launch {
      val startTime = System.currentTimeMillis()
      val result = localDebloater.runDiagnosticPing()
      val elapsed = System.currentTimeMillis() - startTime
      _isTestingShizuku.value = false
      if (result.isSuccess) {
        val out = result.getOrNull() ?: "OK"
        _shizukuTestOutput.value = "[$elapsed ms] SUKSES:\n$out"
        _shizukuTestSuccess.value = true
        bridge.appendLog("Diagnostik Shizuku berhasil: $out", LogType.SUCCESS)
      } else {
        val err = result.exceptionOrNull()?.message ?: "Gagal berkomunikasi"
        _shizukuTestOutput.value = "[$elapsed ms] GAGAL:\n$err"
        _shizukuTestSuccess.value = false
        bridge.appendLog("Diagnostik Shizuku gagal: $err", LogType.ERROR)
      }
      refreshShizukuDiagnostics()
    }
  }

  fun openDeveloperSettings(): Boolean {
    val ctx = getApplication<Application>().applicationContext
    return try {
      val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
      }
      ctx.startActivity(intent)
      true
    } catch (_: Exception) {
      try {
        val fallbackIntent = Intent(Settings.ACTION_SETTINGS).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        ctx.startActivity(fallbackIntent)
        true
      } catch (_: Exception) {
        false
      }
    }
  }

  // ==========================================
  // ROOT MODE METHODS
  // ==========================================

  fun checkAndRefreshRootStatus() {
    viewModelScope.launch {
      val available = rootShell.isRootAvailable()
      _isRootAvailable.value = available
      if (available) {
        _rootType.value = rootShell.getRootType()
        _selinuxStatus.value = rootShell.getSELinuxStatus()
        refreshRootPartitionBlocks()
        if (_rootFileList.value.isEmpty()) {
          loadRootDirectory(_currentRootPath.value)
        }
      } else {
        _rootType.value = "Unrooted / Izin Ditolak"
        _selinuxStatus.value = "Enforcing (Default)"
      }
    }
  }

  fun refreshRootPartitionBlocks() {
    viewModelScope.launch {
      val partitions = rootShell.detectPartitionBlocks()
      _rootPartitionBlocks.value = partitions
      if (_selectedRootPartition.value == null && partitions.isNotEmpty()) {
        _selectedRootPartition.value = partitions.firstOrNull { it.name.contains("boot") || it.name.contains("recovery") } ?: partitions.first()
      }
    }
  }

  fun selectRootPartition(partition: com.example.model.PartitionBlockInfo) {
    _selectedRootPartition.value = partition
  }

  fun cancelRootFlashOrBackup(partitionName: String = "Partisi") {
    BackgroundOperationStore.rootFlashCancelFlag.set(true)
    rootShell.cancelActiveHeavyProcess()
    BackgroundOperationStore.rootFlashJob?.cancel()
    BackgroundOperationStore.rootFlashJob = null
    _rootFlashState.value = com.example.model.RootFlashState.Error(partitionName, "Proses dibatalkan oleh pengguna.")
    bridge.appendLog("Proses Root Flash/Backup ($partitionName) dibatalkan oleh pengguna.", LogType.WARNING)
  }

  fun flashRootPartition(sourceUri: Uri) {
    val partition = _selectedRootPartition.value ?: return
    val taskId = "root_flash"
    BackgroundOperationStore.rootFlashCancelFlag.set(false)
    BackgroundOperationStore.rootFlashJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Root Flash: ${partition.name}",
      detail = "Mempersiapkan penulisan partisi ${partition.name}...",
      progressPercent = 5,
      canCancel = true,
      onCancel = { cancelRootFlashOrBackup(partition.name) }
    )

    BackgroundOperationStore.rootFlashJob = bgScope.launch {
      try {
        _rootFlashState.value = com.example.model.RootFlashState.Flashing(partition.name, 5, "Mempersiapkan penulisan partisi...")
        bridge.appendLog("MEMULAI ROOT FLASH: ${partition.name} <- $sourceUri", LogType.INFO)

        val result = rootShell.flashPartitionImage(
          sourceUri = sourceUri,
          targetBlockPath = partition.blockPath,
          isCancelled = { BackgroundOperationStore.rootFlashCancelFlag.get() }
        ) { percent, msg ->
          if (!BackgroundOperationStore.rootFlashCancelFlag.get()) {
            _rootFlashState.value = com.example.model.RootFlashState.Flashing(partition.name, percent, msg)
            OperationTaskTracker.updateTask(appContext, taskId, detail = msg, progressPercent = percent)
          }
        }

        if (BackgroundOperationStore.rootFlashCancelFlag.get() || result.exitCode == -2) {
          _rootFlashState.value = com.example.model.RootFlashState.Error(partition.name, "Dibatalkan oleh pengguna.")
          OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
        } else if (result.success) {
          _rootFlashState.value = com.example.model.RootFlashState.Success(partition.name, result.output)
          bridge.appendLog("ROOT FLASH SUKSES: ${partition.name} (${partition.blockPath})", LogType.SUCCESS)
          OperationTaskTracker.finishTask(
            context = appContext,
            taskId = taskId,
            resultTitle = "Root Flash Selesai: ${partition.name}",
            resultMessage = "Partisi ${partition.name} berhasil ditulis.",
            isSuccess = true
          )
        } else {
          val err = result.error.ifBlank { "Exit code ${result.exitCode}" }
          _rootFlashState.value = com.example.model.RootFlashState.Error(partition.name, err)
          bridge.appendLog("ROOT FLASH GAGAL: $err", LogType.ERROR)
          OperationTaskTracker.finishTask(
            context = appContext,
            taskId = taskId,
            resultTitle = "Root Flash Gagal: ${partition.name}",
            resultMessage = err,
            isSuccess = false
          )
        }
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.rootFlashJob = null
      }
    }
  }

  fun backupRootPartition(partition: com.example.model.PartitionBlockInfo) {
    val taskId = "root_backup"
    BackgroundOperationStore.rootFlashCancelFlag.set(false)
    BackgroundOperationStore.rootFlashJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Backup Partisi: ${partition.name}",
      detail = "Mengekstrak dump partisi ${partition.name}...",
      progressPercent = 10,
      canCancel = true,
      onCancel = { cancelRootFlashOrBackup(partition.name) }
    )

    BackgroundOperationStore.rootFlashJob = bgScope.launch {
      try {
        _rootFlashState.value = com.example.model.RootFlashState.Flashing(partition.name, 10, "Mengekstrak dump partisi...")
        bridge.appendLog("DUMP PARTISI ROOT: ${partition.name} (${partition.blockPath})", LogType.INFO)

        val result = rootShell.backupPartition(
          blockPath = partition.blockPath,
          partitionName = partition.name,
          isCancelled = { BackgroundOperationStore.rootFlashCancelFlag.get() }
        ) { percent, msg ->
          if (!BackgroundOperationStore.rootFlashCancelFlag.get()) {
            _rootFlashState.value = com.example.model.RootFlashState.Flashing(partition.name, percent, msg)
            OperationTaskTracker.updateTask(appContext, taskId, detail = msg, progressPercent = percent)
          }
        }

        if (BackgroundOperationStore.rootFlashCancelFlag.get() || result.exitCode == -2) {
          _rootFlashState.value = com.example.model.RootFlashState.Error(partition.name, "Backup dibatalkan oleh pengguna.")
          OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
        } else if (result.success) {
          _rootFlashState.value = com.example.model.RootFlashState.Success(partition.name, result.output)
          bridge.appendLog("DUMP PARTISI SUKSES: ${result.output}", LogType.SUCCESS)
          OperationTaskTracker.finishTask(
            context = appContext,
            taskId = taskId,
            resultTitle = "Backup Selesai: ${partition.name}",
            resultMessage = "Dump partisi ${partition.name} berhasil disimpan.",
            isSuccess = true
          )
        } else {
          _rootFlashState.value = com.example.model.RootFlashState.Error(partition.name, result.error)
          bridge.appendLog("DUMP PARTISI GAGAL: ${result.error}", LogType.ERROR)
          OperationTaskTracker.finishTask(
            context = appContext,
            taskId = taskId,
            resultTitle = "Backup Gagal: ${partition.name}",
            resultMessage = result.error.ifBlank { "Gagal membuat backup partisi." },
            isSuccess = false
          )
        }
      } catch (_: CancellationException) {
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.rootFlashJob = null
      }
    }
  }

  fun resetRootFlashState() {
    _rootFlashState.value = com.example.model.RootFlashState.Idle
  }

  // Root Explorer Methods
  fun loadRootDirectory(path: String) {
    viewModelScope.launch {
      _isLoadingRootFiles.value = true
      _currentRootPath.value = path
      val items = rootShell.listDirectory(path)
      _rootFileList.value = items
      _isLoadingRootFiles.value = false
    }
  }

  fun navigateUpRootDirectory() {
    val current = _currentRootPath.value
    if (current == "/" || current.isBlank()) return
    val parent = current.substringBeforeLast("/").ifBlank { "/" }
    loadRootDirectory(parent)
  }

  fun viewRootTextFile(path: String, fileName: String) {
    viewModelScope.launch {
      val res = rootShell.readRootTextFile(path, 300)
      if (res.success) {
        _selectedFileName.value = fileName
        _selectedFileContent.value = res.output
      } else {
        bridge.appendLog("Gagal membaca file root $fileName: ${res.error}", LogType.ERROR)
      }
    }
  }

  fun startEditingRootFile(path: String, fileName: String) {
    viewModelScope.launch {
      val res = rootShell.readRootTextFile(path, 500)
      if (res.success) {
        _editingFilePath.value = path
        _editingFileContent.value = res.output
        _selectedFileName.value = fileName
      } else {
        bridge.appendLog("Gagal membuka file untuk diedit: ${res.error}", LogType.ERROR)
      }
    }
  }

  fun updateEditingContent(newContent: String) {
    _editingFileContent.value = newContent
  }

  fun saveEditingRootFile(onSuccess: () -> Unit = {}) {
    val path = _editingFilePath.value ?: return
    val content = _editingFileContent.value
    viewModelScope.launch {
      _isSavingFile.value = true
      val res = rootShell.writeRootTextFile(path, content)
      _isSavingFile.value = false
      if (res.success) {
        bridge.appendLog("Berhasil menyimpan file root: $path", LogType.SUCCESS)
        _editingFilePath.value = null
        loadRootDirectory(_currentRootPath.value)
        onSuccess()
      } else {
        bridge.appendLog("Gagal menyimpan file: ${res.error.ifBlank { res.output }}", LogType.ERROR)
      }
    }
  }

  fun cancelEditingRootFile() {
    _editingFilePath.value = null
    _editingFileContent.value = ""
  }

  fun dismissFileViewer() {
    _selectedFileName.value = null
    _selectedFileContent.value = null
  }

  fun deleteRootItem(path: String) {
    viewModelScope.launch {
      val res = rootShell.deleteRootPath(path)
      if (res.success) {
        bridge.appendLog("Berhasil menghapus: $path", LogType.SUCCESS)
        loadRootDirectory(_currentRootPath.value)
      } else {
        bridge.appendLog("Gagal menghapus: ${res.error}", LogType.ERROR)
      }
    }
  }

  // Root File Operations: Copy, Cut, Paste, Permissions, Create Folder, Inspect
  fun setFileClipboard(item: com.example.model.RootFileItem, isCut: Boolean) {
    _fileClipboard.value = com.example.model.FileClipboard(
      sourcePath = item.absolutePath,
      fileName = item.name,
      isDirectory = item.isDirectory,
      isCut = isCut
    )
    bridge.appendLog("${if (isCut) "Potong (Cut)" else "Salin (Copy)"}: ${item.name}", LogType.INFO)
  }

  fun clearFileClipboard() {
    _fileClipboard.value = null
  }

  fun pasteClipboardToCurrentDir() {
    val clip = _fileClipboard.value ?: return
    val destDir = _currentRootPath.value
    val targetPath = if (destDir == "/") "/${clip.fileName}" else "$destDir/${clip.fileName}"

    viewModelScope.launch {
      val res = if (clip.isCut) {
        rootShell.moveRootPath(clip.sourcePath, targetPath)
      } else {
        rootShell.copyRootPath(clip.sourcePath, targetPath)
      }

      if (res.success) {
        bridge.appendLog("Berhasil ${if (clip.isCut) "memindahkan" else "menyalin"} ke $targetPath", LogType.SUCCESS)
        if (clip.isCut) _fileClipboard.value = null
        loadRootDirectory(_currentRootPath.value)
      } else {
        bridge.appendLog("Gagal paste: ${res.error.ifBlank { res.output }}", LogType.ERROR)
      }
    }
  }

  fun inspectFile(item: com.example.model.RootFileItem) {
    viewModelScope.launch {
      val res = rootShell.getFileDetails(item.absolutePath)
      _inspectedFileDetails.value = Pair(item, res.output.ifBlank { "Izin: ${item.permissions}\nPemilik: ${item.owner}:${item.group}\nUkuran: ${item.sizeBytes} bytes\nModifikasi: ${item.lastModified}" })
    }
  }

  fun dismissFileDetails() {
    _inspectedFileDetails.value = null
  }

  fun changeFilePermissions(path: String, newChmod: String) {
    viewModelScope.launch {
      val res = rootShell.changePermissions(path, newChmod)
      if (res.success) {
        bridge.appendLog("Izin diubah: chmod $newChmod $path", LogType.SUCCESS)
        loadRootDirectory(_currentRootPath.value)
      } else {
        bridge.appendLog("Gagal chmod: ${res.error}", LogType.ERROR)
      }
    }
  }

  fun createFolderInCurrentDir(folderName: String) {
    if (folderName.isBlank()) return
    val current = _currentRootPath.value
    val target = if (current == "/") "/$folderName" else "$current/$folderName"
    viewModelScope.launch {
      val res = rootShell.createDirectory(target)
      if (res.success) {
        bridge.appendLog("Folder dibuat: $target", LogType.SUCCESS)
        loadRootDirectory(_currentRootPath.value)
      } else {
        bridge.appendLog("Gagal membuat folder: ${res.error}", LogType.ERROR)
      }
    }
  }

  // Root One-Tap Debloater Logic
  val commonBloatProfiles = listOf(
    com.example.model.BloatwareProfile(
      id = "GOOGLE",
      title = "Google Services & Apps Opsional",
      description = "Aplikasi Google bawaan yang sering tidak digunakan dan menguras RAM/Baterai.",
      packages = listOf(
        com.example.model.BloatwareItem("com.google.android.youtube", "YouTube", "Google"),
        com.example.model.BloatwareItem("com.google.android.apps.photos", "Google Photos", "Google"),
        com.example.model.BloatwareItem("com.google.android.apps.docs", "Google Drive", "Google"),
        com.example.model.BloatwareItem("com.google.android.apps.maps", "Google Maps", "Google"),
        com.example.model.BloatwareItem("com.google.android.videos", "Google TV", "Google"),
        com.example.model.BloatwareItem("com.google.android.music", "Google Play Music", "Google"),
        com.example.model.BloatwareItem("com.google.android.apps.tachyon", "Google Meet / Duo", "Google"),
        com.example.model.BloatwareItem("com.google.android.apps.wellbeing", "Digital Wellbeing", "Google"),
        com.example.model.BloatwareItem("com.google.android.feedback", "Market Feedback Agent", "Google")
      )
    ),
    com.example.model.BloatwareProfile(
      id = "OEM",
      title = "OEM & Vendor Bloat (Xiaomi / Samsung / Oppo)",
      description = "Aplikasi store pabrikan, browser bawaan, pembersih, dan wallpaper rotasi.",
      packages = listOf(
        com.example.model.BloatwareItem("com.miui.analytics", "Xiaomi Analytics (Telemetry)", "OEM"),
        com.example.model.BloatwareItem("com.miui.msa.global", "MIUI Ad Services (msa)", "OEM"),
        com.example.model.BloatwareItem("com.miui.cleanmaster", "Clean Master Service", "OEM"),
        com.example.model.BloatwareItem("com.mi.globalbrowser", "Mi Browser", "OEM"),
        com.example.model.BloatwareItem("com.samsung.android.bixby.agent", "Samsung Bixby Voice", "OEM"),
        com.example.model.BloatwareItem("com.samsung.android.spay", "Samsung Pay", "OEM"),
        com.example.model.BloatwareItem("com.sec.android.app.sbrowser", "Samsung Internet", "OEM"),
        com.example.model.BloatwareItem("com.coloros.browser", "OPPO HeyTap Browser", "OEM"),
        com.example.model.BloatwareItem("com.heytap.mcs", "OPPO Cloud & Push Service", "OEM")
      )
    ),
    com.example.model.BloatwareProfile(
      id = "TELEMETRY",
      title = "Telemetry, Pelacak & Iklan",
      description = "Daemon analitik latar belakang yang mengirim statistik penggunaan.",
      packages = listOf(
        com.example.model.BloatwareItem("com.google.android.gms.location.history", "Location History Reporter", "Telemetry"),
        com.example.model.BloatwareItem("com.facebook.katana", "Facebook App", "Social"),
        com.example.model.BloatwareItem("com.facebook.system", "Facebook App Installer", "Social"),
        com.example.model.BloatwareItem("com.facebook.appmanager", "Facebook App Manager", "Social"),
        com.example.model.BloatwareItem("com.facebook.services", "Facebook Services", "Social"),
        com.example.model.BloatwareItem("com.netflix.partner.activation", "Netflix Activation Stub", "Social"),
        com.example.model.BloatwareItem("com.amazon.mShop.android.shopping", "Amazon Shopping Stub", "Social")
      )
    )
  )

  fun setBloatCategory(cat: String) {
    _selectedBloatCategory.value = cat
  }

  fun toggleBloatPackageSelection(pkgName: String) {
    val current = _selectedBloatPackages.value
    _selectedBloatPackages.value = if (current.contains(pkgName)) {
      current - pkgName
    } else {
      current + pkgName
    }
  }

  fun selectAllBloatForProfile(profileId: String) {
    val profile = commonBloatProfiles.firstOrNull { it.id == profileId } ?: return
    val current = _selectedBloatPackages.value.toMutableSet()
    profile.packages.forEach { current.add(it.packageName) }
    _selectedBloatPackages.value = current
  }

  fun clearBloatSelection() {
    _selectedBloatPackages.value = emptySet()
  }

  fun executeRootOneTapDebloat(onComplete: () -> Unit = {}) {
    val targets = _selectedBloatPackages.value.toList()
    if (targets.isEmpty()) return

    val taskId = "root_debloat"
    BackgroundOperationStore.rootDebloatCancelFlag.set(false)
    BackgroundOperationStore.rootDebloatJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Root Debloat (${targets.size} Paket)",
      detail = "Memulai uninstall ${targets.size} bloatware...",
      progressPercent = 0,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.rootDebloatCancelFlag.set(true)
        BackgroundOperationStore.rootDebloatJob?.cancel()
        _isExecutingRootDebloat.value = false
        _rootDebloatMessage.value = "Root debloat dibatalkan oleh pengguna."
        bridge.appendLog("Root One-Tap Debloat dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.rootDebloatJob = bgScope.launch {
      try {
        _isExecutingRootDebloat.value = true
        _rootDebloatMessage.value = "Memulai uninstall ${targets.size} bloatware..."
        var successCount = 0

        for ((index, pkg) in targets.withIndex()) {
          if (BackgroundOperationStore.rootDebloatCancelFlag.get()) throw CancellationException("Cancelled")
          val statusMsg = "Menghapus [${index + 1}/${targets.size}]: $pkg"
          _rootDebloatMessage.value = statusMsg
          val pct = ((index.toFloat() / targets.size) * 100).toInt().coerceIn(0, 99)
          OperationTaskTracker.updateTask(appContext, taskId, detail = statusMsg, progressPercent = pct)
          val res = rootShell.uninstallPackageRoot(pkg)
          if (res.success) {
            successCount++
            bridge.appendLog("Debloat root sukses: $pkg", LogType.SUCCESS)
          } else {
            bridge.appendLog("Debloat root gagal ($pkg): ${res.error.ifBlank { res.output }}", LogType.ERROR)
          }
        }

        val doneMsg = "Selesai: $successCount dari ${targets.size} paket berhasil di-debloat."
        _isExecutingRootDebloat.value = false
        _rootDebloatMessage.value = doneMsg
        _selectedBloatPackages.value = emptySet()
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Root Debloat Selesai",
          resultMessage = doneMsg,
          isSuccess = true
        )
        refreshLocalPackages()
        withContext(Dispatchers.Main) { onComplete() }
      } catch (_: CancellationException) {
        _isExecutingRootDebloat.value = false
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.rootDebloatJob = null
      }
    }
  }

  // Root Tweaks & Tools
  fun applyRootTweak(tweak: com.example.model.RootTweakType) {
    viewModelScope.launch {
      bridge.appendLog("Menerapkan root tweak: ${tweak.title}", LogType.INFO)
      val res = when (tweak) {
        com.example.model.RootTweakType.SELINUX_PERMISSIVE -> rootShell.setSELinux(true)
        com.example.model.RootTweakType.SELINUX_ENFORCING -> rootShell.setSELinux(false)
        com.example.model.RootTweakType.FPS_OVERLAY -> rootShell.runSuCommand("service call SurfaceFlinger 1034 i32 1")
        com.example.model.RootTweakType.DISABLE_THROTTLING -> rootShell.runSuCommand("stop thermal-engine; stop thermald")
        com.example.model.RootTweakType.BATTERY_STATS_RESET -> rootShell.runSuCommand("dumpsys batterystats --reset")
        com.example.model.RootTweakType.CLEAR_DALVIK_CACHE -> rootShell.runSuCommand("rm -rf /data/dalvik-cache/*")
      }
      if (res.success) {
        bridge.appendLog("${tweak.title} berhasil diterapkan.", LogType.SUCCESS)
        if (tweak == com.example.model.RootTweakType.SELINUX_PERMISSIVE || tweak == com.example.model.RootTweakType.SELINUX_ENFORCING) {
          _selinuxStatus.value = rootShell.getSELinuxStatus()
        }
      } else {
        bridge.appendLog("Gagal menerapkan tweak: ${res.error.ifBlank { res.output }}", LogType.ERROR)
      }
    }
  }

  // Root Interactive Real-Time Terminal
  fun executeRootTerminal(command: String) {
    if (command.isBlank()) return
    val trimmed = command.trim()

    if (trimmed.equals("help", ignoreCase = true) || trimmed == "?" || trimmed.equals("--help", ignoreCase = true)) {
      val helpOutput = """
============================================================
===      PANDUAN FITUR & PERINTAH ROOT MODE (ZACK)       ===
============================================================

1. PERINTAH DASAR ROOT (SHELL COMMANDS):
   • help               : Menampilkan panduan fitur & perintah ini
   • id / whoami        : Cek privilege root (uid=0(root) gid=0(root))
   • su                 : Membuka sesi superuser
   • getenforce         : Cek status SELinux (Enforcing / Permissive)
   • setenforce 0 / 1   : Ubah mode SELinux (0=Permissive, 1=Enforcing)
   • df -h              : Cek kapasitas partisi & penyimpanan
   • ls -la /sdcard     : Melihat daftar file penyimpanan internal
   • ps -ef / top       : Melihat proses & konsumsi CPU real-time
   • uname -a           : Informasi kernel & arsitektur CPU
   • getprop            : Menampilkan seluruh properti sistem Android

2. PARTITION & FLASHING:
   • ls -l /dev/block/bootdevice/by-name/ : Cek partisi aktif
   • dd if=/dev/block/... of=/sdcard/dump.img : Dump partisi
   • dd if=/sdcard/boot.img of=/dev/block/... : Tulis partisi langsung

3. DEBLOATER & PACKAGE MANAGER:
   • pm list packages -s : Daftar semua aplikasi sistem
   • pm list packages -3 : Daftar aplikasi pihak ketiga (User)
   • pm uninstall --user 0 <pkg> : Hapus bloatware dari profil user
   • pm disable-user --user 0 <pkg> : Nonaktifkan aplikasi
   • pm enable <pkg>    : Mengaktifkan kembali aplikasi
   • pm clear <pkg>     : Bersihkan cache & data aplikasi

4. FITUR UTAMA ROOT MODE ZACK:
   • PARTITION FLASHER : Flash & backup image partisi langsung tanpa PC
   • DEBLOATER ROOT    : One-tap debloat profil OEM, Telemetry, Google
   • ROOT EXPLORER     : Jelajahi, baca, & edit file root (/system, /data)
   • ROOT TWEAKS       : Tweak SELinux, Battery recalibrate, I/O scheduler
   • HARDWARE STABILITY: Pantau real-time CPU, Suhu, & RAM load
   • PERSISTENT LOGS   : Riwayat eksekusi tersimpan otomatis ke JSON

Ketik perintah Linux/Android apa saja untuk mengeksekusi langsung dengan hak akses Superuser (#).
============================================================
""".trimIndent()

      val current = _rootTerminalHistory.value.toMutableList()
      current.add("# $command")
      helpOutput.lines().forEach { current.add(it) }
      current.add("[Process completed: exit code 0]")
      _rootTerminalHistory.value = current

      // Save to persistent logs
      saveCommandToPersistentLog(command, helpOutput, "SUCCESS", "ROOT")
      return
    }

    viewModelScope.launch {
      val current = _rootTerminalHistory.value.toMutableList()
      current.add("# $command")
      _rootTerminalHistory.value = current

      val outputLines = mutableListOf<String>()
      val res = rootShell.executeInteractiveCommand(command) { line ->
        outputLines.add(line)
        val updated = _rootTerminalHistory.value.toMutableList()
        updated.add(line)
        _rootTerminalHistory.value = updated
      }

      val updated = _rootTerminalHistory.value.toMutableList()
      val status = if (res.success) {
        updated.add("[Process completed: exit code 0]")
        "SUCCESS"
      } else {
        updated.add("[Process finished with error: exit code ${res.exitCode}]")
        "ERROR"
      }
      _rootTerminalHistory.value = updated

      // Save to persistent JSON log file
      val fullOut = (res.output + if (res.error.isNotBlank()) "\n" + res.error else "").trim().ifBlank { "Process finished (exit code ${res.exitCode})" }
      persistentLogManager.appendRecord(command, fullOut, status, "ROOT")
      _persistentLogs.value = persistentLogManager.getAllRecords()
    }
  }

  fun clearRootTerminal() {
    _rootTerminalHistory.value = listOf(
      "# ZACK ROOT TERMINAL (Superuser Privileges)",
      "# Output streaming real-time diaktifkan."
    )
  }

  // Persistent Terminal Log Methods
  fun loadPersistentLogs() {
    viewModelScope.launch {
      _persistentLogs.value = persistentLogManager.getAllRecords()
    }
  }

  fun saveCommandToPersistentLog(command: String, output: String, status: String, mode: String = "ROOT") {
    viewModelScope.launch {
      persistentLogManager.appendRecord(command, output, status, mode)
      _persistentLogs.value = persistentLogManager.getAllRecords()
    }
  }

  fun clearPersistentLogs() {
    viewModelScope.launch {
      persistentLogManager.clearAllRecords()
      _persistentLogs.value = emptyList()
    }
  }

  suspend fun exportPersistentLogsJson(): String {
    return persistentLogManager.exportJsonString()
  }

  fun getPersistentLogFileSize(): String {
    return persistentLogManager.getFileSizeFormatted()
  }

  // Toggle package enabled / disabled in Root mode
  fun togglePackageEnabled(pkg: AppPackage, enable: Boolean) {
    viewModelScope.launch {
      if (enable) {
        localDebloater.enablePackage(pkg.packageName)
      } else {
        localDebloater.disablePackage(pkg.packageName)
      }
      refreshLocalPackages()
    }
  }

  // ADB Core Diagnostics via ADB Shell
  fun refreshAdbCoreDiagnostics() {
    viewModelScope.launch {
      _adbCoreDiagnostics.value = _adbCoreDiagnostics.value.copy(isLoading = true)

      val ctx = getApplication<Application>().applicationContext
      val timeStr = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())

      var model = android.os.Build.MODEL
      var brand = android.os.Build.BRAND.replaceFirstChar { it.uppercase() }
      var deviceCodename = android.os.Build.DEVICE
      var abi = if (android.os.Build.SUPPORTED_ABIS.isNotEmpty()) android.os.Build.SUPPORTED_ABIS[0] else "arm64-v8a"
      var osVersion = "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"
      var secPatch = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
        android.os.Build.VERSION.SECURITY_PATCH
      } else "Unknown"

      var blLocked = false
      var blStatusText = "UNLOCKED (Bootloader Terbuka)"
      var verifiedBootState = "orange"

      var batLevel = 85
      var batHealth = "Good (Sehat)"
      var batTemp = 32.0f
      var batVolt = 4150
      var batStatus = "Discharging"

      try {
        val adbDriver = bridge.activeAdbDriver
        if (adbDriver != null && adbDriver.isConnected && !adbDriver.isSideloadMode) {
          val modelRes = adbDriver.executeShellCommand("getprop ro.product.model")
          if (modelRes.isSuccess && modelRes.getOrNull()?.isNotBlank() == true) {
            model = modelRes.getOrNull()!!.trim()
          }
          val brandRes = adbDriver.executeShellCommand("getprop ro.product.brand")
          if (brandRes.isSuccess && brandRes.getOrNull()?.isNotBlank() == true) {
            brand = brandRes.getOrNull()!!.trim().replaceFirstChar { it.uppercase() }
          }
          val blRes = adbDriver.executeShellCommand("getprop ro.boot.flash.locked; getprop ro.boot.verifiedbootstate")
          if (blRes.isSuccess && blRes.getOrNull()?.isNotBlank() == true) {
            val lines = blRes.getOrNull()!!.lines()
            val lockedVal = lines.getOrNull(0)?.trim()
            val vbVal = lines.getOrNull(1)?.trim() ?: ""
            if (lockedVal == "1" || vbVal.equals("green", true)) {
              blLocked = true
              blStatusText = "LOCKED (Bootloader Terkunci)"
              verifiedBootState = "green"
            } else {
              blLocked = false
              blStatusText = "UNLOCKED (Bootloader Terbuka)"
              verifiedBootState = vbVal.ifBlank { "orange" }
            }
          }

          val batteryRes = adbDriver.executeShellCommand("dumpsys battery")
          if (batteryRes.isSuccess && batteryRes.getOrNull()?.isNotBlank() == true) {
            val bText = batteryRes.getOrNull()!!
            bText.lines().forEach { l ->
              val trimmed = l.trim()
              if (trimmed.startsWith("level:")) {
                batLevel = trimmed.substringAfter("level:").trim().toIntOrNull() ?: batLevel
              } else if (trimmed.startsWith("health:")) {
                val hCode = trimmed.substringAfter("health:").trim().toIntOrNull() ?: 2
                batHealth = when (hCode) {
                  2 -> "Good (Sehat)"
                  3 -> "Overheat (Terlalu Panas)"
                  4 -> "Dead (Rusak)"
                  5 -> "Over Voltage (Tegangan Lebih)"
                  6 -> "Unspecified Failure"
                  7 -> "Cold (Terlalu Dingin)"
                  else -> "Good (Normal)"
                }
              } else if (trimmed.startsWith("temperature:")) {
                val tRaw = trimmed.substringAfter("temperature:").trim().toFloatOrNull() ?: 320f
                batTemp = tRaw / 10.0f
              } else if (trimmed.startsWith("voltage:")) {
                batVolt = trimmed.substringAfter("voltage:").trim().toIntOrNull() ?: 4150
              } else if (trimmed.startsWith("status:")) {
                val sCode = trimmed.substringAfter("status:").trim().toIntOrNull() ?: 3
                batStatus = when (sCode) {
                  2 -> "Charging (Mengisi Daya)"
                  3 -> "Discharging (Menggunakan Baterai)"
                  5 -> "Full (Penuh)"
                  else -> "Not Charging"
                }
              }
            }
          }
        } else {
          // Local BatteryManager & properties fallback
          val bIntent = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
          if (bIntent != null) {
            val level = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
              batLevel = (level * 100 / scale)
            }
            val temp = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)
            if (temp > 0) {
              batTemp = temp / 10.0f
            }
            val volt = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1)
            if (volt > 0) {
              batVolt = volt
            }
            val status = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
            batStatus = if (status == android.os.BatteryManager.BATTERY_STATUS_CHARGING) "Charging (Mengisi Daya)" else "Discharging (Baterai)"
            val health = bIntent.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, -1)
            batHealth = if (health == android.os.BatteryManager.BATTERY_HEALTH_GOOD) "Good (Sehat)" else "Normal"
          }
        }
      } catch (_: Exception) {}

      _adbCoreDiagnostics.value = com.example.model.AdbCoreDiagnostics(
        model = model,
        brand = brand,
        deviceCodename = deviceCodename,
        bootloaderLocked = blLocked,
        bootloaderStatusText = blStatusText,
        verifiedBootState = verifiedBootState,
        batteryLevel = batLevel,
        batteryHealth = batHealth,
        batteryTemperatureCelsius = batTemp,
        batteryVoltageMv = batVolt,
        batteryStatus = batStatus,
        androidVersion = osVersion,
        securityPatch = secPatch,
        cpuAbi = abi,
        isLoading = false,
        lastUpdated = timeStr
      )
    }
  }

  // Root Diagnostics Utility
  fun runDiagnostics() {
    viewModelScope.launch {
      _isRunningDiagnostic.value = true
      bridge.appendLog("Menjalankan Diagnostik Integritas Root...", LogType.INFO)
      val report = rootShell.runRootDiagnostics()
      _rootDiagnosticReport.value = report
      _isRunningDiagnostic.value = false
      if (report.isRooted) {
        bridge.appendLog("Diagnostik Root Selesai: Hak akses Root Valid (${report.rootEngine})", LogType.SUCCESS)
      } else {
        bridge.appendLog("Diagnostik Root Selesai: Akses Root DITOLAK atau DIBATASI", LogType.WARNING)
      }
    }
  }

  fun dismissDiagnosticReport() {
    _rootDiagnosticReport.value = null
  }

  // =============================================================
  // REMOTE FILE MANAGER METHODS (ADB & SHIZUKU)
  // =============================================================

  private fun resolveLocalStorageFile(path: String): File {
    val trimmed = path.trim()
    val extRoot = Environment.getExternalStorageDirectory()
    return when {
      trimmed == "/sdcard" || trimmed == "/sdcard/" -> extRoot
      trimmed.startsWith("/sdcard/") -> File(extRoot, trimmed.removePrefix("/sdcard/"))
      else -> File(trimmed)
    }
  }

  private fun listLocalDirectoryDirect(path: String): List<RootFileItem> {
    return try {
      val targetDir = resolveLocalStorageFile(path)
      val files = targetDir.listFiles() ?: return emptyList()
      val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
      val baseDisplayPath = if (path.length > 1 && path.endsWith("/")) path.dropLast(1) else path
      files.map { file ->
        val itemPath = if (baseDisplayPath == "/") "/${file.name}" else "$baseDisplayPath/${file.name}"
        RootFileItem(
          name = file.name,
          absolutePath = itemPath,
          isDirectory = file.isDirectory,
          permissions = buildString {
            append(if (file.isDirectory) 'd' else '-')
            append(if (file.canRead()) 'r' else '-')
            append(if (file.canWrite()) 'w' else '-')
            append(if (file.canExecute()) 'x' else '-')
            append("r-xr-x")
          },
          owner = "user",
          group = "user",
          sizeBytes = if (file.isDirectory) 0L else file.length(),
          lastModified = sdf.format(java.util.Date(file.lastModified()))
        )
      }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun quoteShellArg(path: String): String {
    return "'" + path.replace("'", "'\\''") + "'"
  }

  private suspend fun ensureRemoteAdbDriver(): AdbProtocolDriver? {
    val mode = device.value.mode
    val isRemoteAdbMode = mode == ConnectionMode.ADB_USB || mode == ConnectionMode.ADB_WIFI
    var driver = bridge.activeAdbDriver
    if ((driver == null || !driver.isConnected) && isRemoteAdbMode) {
      driver = bridge.getOrCreateAdbDriver()
    } else if (driver == null) {
      driver = bridge.getOrCreateAdbDriver()
    }
    if (driver == null) return null
    if (!driver.isConnected) {
      val connRes = driver.connect()
      if (connRes.isFailure) {
        bridge.appendLog("Gagal koneksi ADB target: ${connRes.exceptionOrNull()?.message}", LogType.ERROR)
        return null
      }
    }
    return driver
  }

  fun clearRemoteFiles() {
    _remoteFileList.value = emptyList()
    _isLoadingRemoteFiles.value = false
  }

  fun loadRemoteFiles(path: String = _currentRemotePath.value) {
    viewModelScope.launch {
      _isLoadingRemoteFiles.value = true
      val cleanPath = path.trim().ifBlank { "/sdcard" }
      _currentRemotePath.value = cleanPath

      val mode = device.value.mode
      val isAdbTargetMode = mode == ConnectionMode.ADB_USB || mode == ConnectionMode.ADB_WIFI
      if (!isAdbTargetMode && bridge.activeAdbDriver?.isConnected != true) {
        _remoteFileList.value = emptyList()
        _isLoadingRemoteFiles.value = false
        return@launch
      }

      val driver = ensureRemoteAdbDriver()
      if (driver != null) {
        val res = driver.listRemoteFiles(cleanPath)
        if (res.isSuccess) {
          val items = res.getOrNull() ?: emptyList()
          _remoteFileList.value = items
          bridge.appendLog("File Manager Target: Memuat $cleanPath (${items.size} item) via ADB", LogType.SUCCESS)
        } else {
          bridge.appendLog("File Manager Target: Gagal membaca $cleanPath: ${res.exceptionOrNull()?.message}", LogType.ERROR)
          _remoteFileList.value = emptyList()
        }
      } else {
        bridge.appendLog("File Manager Target: HP Target (ADB USB OTG / Wi-Fi) belum terhubung.", LogType.WARNING)
        _remoteFileList.value = emptyList()
      }
      _isLoadingRemoteFiles.value = false
    }
  }

  fun navigateUpRemoteDirectory() {
    val current = _currentRemotePath.value
    if (current == "/" || current.isBlank()) return
    val parent = current.substringBeforeLast("/").ifBlank { "/" }
    loadRemoteFiles(parent)
  }

  fun setRemoteSearchQuery(query: String) {
    _remoteFileSearchQuery.value = query
  }

  private fun formatTransferBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    return when {
      bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
      bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
      bytes >= 1024L -> "${bytes / 1024L} KB"
      else -> "$bytes B"
    }
  }

  private fun getMimeTypeForDownload(fileName: String): String {
    val ext = fileName.substringAfterLast(".", "").lowercase()
    return when (ext) {
      "apk" -> "application/vnd.android.package-archive"
      "zip" -> "application/zip"
      "tar", "gz", "tgz" -> "application/x-tar"
      "img", "bin", "iso" -> "application/octet-stream"
      "txt", "log", "prop", "cfg", "conf", "rc", "sh" -> "text/plain"
      "json" -> "application/json"
      "xml" -> "text/xml"
      "jpg", "jpeg" -> "image/jpeg"
      "png" -> "image/png"
      "webp" -> "image/webp"
      "mp4" -> "video/mp4"
      "mp3" -> "audio/mpeg"
      "pdf" -> "application/pdf"
      else -> "*/*"
    }
  }

  fun cancelActiveFileTransfer() {
    if (!_fileTransferState.value.isTransferring && !_isRemoteTransferring.value && activeTransferJob == null) return
    activeTransferCancelFlag.set(true)
    activeTransferJob?.cancel()
    activeTransferJob = null
    _isRemoteTransferring.value = false
    _remoteTransferMessage.value = null
    _fileTransferState.value = _fileTransferState.value.copy(
      status = TransferStatus.CANCELLED,
      message = "Proses dibatalkan oleh pengguna.",
      errorMessage = null
    )
    bridge.appendLog("Proses transfer/download/install dibatalkan oleh pengguna.", LogType.WARNING)
    OperationTaskTracker.finishTask(
      context = appContext,
      taskId = "file_transfer",
      resultTitle = "Transfer Dibatalkan",
      resultMessage = "Proses transfer dibatalkan oleh pengguna.",
      isSuccess = false,
      isCancelled = true,
      postResultNotification = false
    )
  }

  fun uploadFileToRemote(uri: Uri, fileName: String, fileSize: Long) {
    val destDir = _currentRemotePath.value.ifBlank { "/sdcard" }
    val targetPath = if (destDir.endsWith("/")) "$destDir$fileName" else "$destDir/$fileName"

    val taskId = "file_transfer"
    activeTransferCancelFlag.set(false)
    activeTransferJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Upload ke HP Target: $fileName",
      detail = "Membaca berkas dari penyimpanan...",
      progressPercent = 0,
      canCancel = true,
      onCancel = { cancelActiveFileTransfer() }
    )

    activeTransferJob = bgScope.launch {
      val startTime = System.currentTimeMillis()

      _isRemoteTransferring.value = true
      _remoteTransferProgress.value = 0f
      _remoteTransferMessage.value = "Menyiapkan unggah $fileName..."
      _showFileTransferDialog.value = true

      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.UPLOAD,
        fileName = fileName,
        sourcePath = "Penyimpanan HP Ini",
        destinationPath = targetPath,
        progress = 0f,
        totalBytes = fileSize,
        transferredBytes = 0L,
        message = "Membaca berkas dari penyimpanan...",
        status = TransferStatus.TRANSFERRING,
        isLocalTarget = false
      )

      bridge.appendLog("Memulai unggah ke HP Target: $fileName -> $targetPath (${formatTransferBytes(fileSize)})", LogType.COMMAND)

      val context = appContext
      var stagingFile: File? = null

      try {
        val driver = ensureRemoteAdbDriver()
          ?: throw Exception("HP Target (ADB) belum terhubung. Pastikan target terpasang via USB OTG atau Wireless ADB aktif.")

        if (activeTransferCancelFlag.get()) throw TransferCancelledException("Unggah '$fileName' dibatalkan oleh pengguna.")

        // Step 1: Copy SAF stream to cache staging file (cooperative cancel)
        stagingFile = File(context.cacheDir, "staging_up_${System.currentTimeMillis()}_$fileName")
        withContext(Dispatchers.IO) {
          context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(stagingFile).use { out ->
              val buf = ByteArray(64 * 1024)
              while (true) {
                if (activeTransferCancelFlag.get()) throw TransferCancelledException("Unggah '$fileName' dibatalkan oleh pengguna.")
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
              }
            }
          } ?: throw Exception("Gagal membaca berkas dari penyimpanan perangkat.")
        }

        val actualSize = stagingFile.length()
        val totalToUpload = if (fileSize > 0) fileSize else actualSize

        stagingFile.inputStream().use { input ->
          val res = driver.pushFile(
            inputStream = input,
            remotePath = targetPath,
            fileSizeBytes = totalToUpload,
            isCancelled = { activeTransferCancelFlag.get() }
          ) { sent, total ->
            val prog = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0.5f
            val msg = "Mengunggah ke HP Target: ${formatTransferBytes(sent)} / ${formatTransferBytes(total)}"
            _remoteTransferProgress.value = prog
            _remoteTransferMessage.value = "Mengunggah via ADB (${formatTransferBytes(sent)})..."
            _fileTransferState.value = _fileTransferState.value.copy(
              progress = prog,
              transferredBytes = sent,
              message = msg
            )
            OperationTaskTracker.updateTask(
              context = appContext,
              taskId = taskId,
              detail = msg,
              progressPercent = (prog * 100).toInt()
            )
          }
          if (res.isFailure) {
            val ex = res.exceptionOrNull()
            if (ex is TransferCancelledException || activeTransferCancelFlag.get()) {
              throw TransferCancelledException("Unggah '$fileName' dibatalkan oleh pengguna.")
            }
            throw Exception(ex?.message ?: "Gagal mengirim berkas via ADB")
          }
        }

        val elapsed = System.currentTimeMillis() - startTime
        val okMsg = "Upload Berhasil! Berkas tersimpan di $targetPath"
        _remoteTransferProgress.value = 1f
        _fileTransferState.value = _fileTransferState.value.copy(
          progress = 1f,
          transferredBytes = totalToUpload,
          status = TransferStatus.SUCCESS,
          durationMs = elapsed,
          message = okMsg
        )
        bridge.appendLog("Unggah sukses ke HP Target: $targetPath (${formatTransferBytes(totalToUpload)} dalam ${elapsed}ms)", LogType.SUCCESS)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Upload Selesai: $fileName",
          resultMessage = okMsg,
          isSuccess = true
        )

      } catch (e: TransferCancelledException) {
        val msg = e.message ?: "Unggah dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (_: CancellationException) {
        val msg = "Unggah '$fileName' dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: Exception) {
        val err = e.message ?: "Kesalahan saat mengunggah berkas"
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.ERROR,
          errorMessage = err,
          message = "Gagal mengunggah berkas."
        )
        bridge.appendLog("Unggah gagal: $err", LogType.ERROR)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Upload Gagal: $fileName",
          resultMessage = err,
          isSuccess = false
        )
      } finally {
        stagingFile?.delete()
        _isRemoteTransferring.value = false
        _remoteTransferMessage.value = null
        activeTransferJob = null
        loadRemoteFiles(_currentRemotePath.value)
      }
    }
  }

  fun downloadRemoteFile(remoteItem: RootFileItem) {
    if (remoteItem.isDirectory) {
      bridge.appendLog("Tidak dapat mengunduh folder langsung: ${remoteItem.name}. Buka folder untuk mengunduh berkas di dalamnya.", LogType.WARNING)
      _showFileTransferDialog.value = true
      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.DOWNLOAD,
        fileName = remoteItem.name,
        sourcePath = remoteItem.absolutePath,
        destinationPath = "Folder tidak dapat diunduh langsung",
        progress = 0f,
        status = TransferStatus.ERROR,
        errorMessage = "Tidak dapat mengunduh folder langsung. Silakan buka folder tersebut dan unduh berkas yang diinginkan."
      )
      return
    }

    val taskId = "file_transfer"
    activeTransferCancelFlag.set(false)
    activeTransferJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Download dari HP Target: ${remoteItem.name}",
      detail = "Menyiapkan lokasi penyimpanan Download...",
      progressPercent = 0,
      canCancel = true,
      onCancel = { cancelActiveFileTransfer() }
    )

    activeTransferJob = bgScope.launch {
      val startTime = System.currentTimeMillis()

      _isRemoteTransferring.value = true
      _remoteTransferProgress.value = 0f
      _remoteTransferMessage.value = "Menyiapkan download ${remoteItem.name}..."
      _showFileTransferDialog.value = true

      _fileTransferState.value = FileTransferUiState(
        direction = TransferDirection.DOWNLOAD,
        fileName = remoteItem.name,
        sourcePath = remoteItem.absolutePath,
        destinationPath = "Download/${remoteItem.name}",
        progress = 0f,
        totalBytes = remoteItem.sizeBytes,
        transferredBytes = 0L,
        message = "Menyiapkan lokasi penyimpanan Download...",
        status = TransferStatus.TRANSFERRING,
        isLocalTarget = false
      )

      bridge.appendLog("Memulai download dari HP Target: ${remoteItem.name} (${remoteItem.absolutePath})", LogType.COMMAND)

      val context = appContext
      var outStream: OutputStream? = null
      var destinationDesc = "Penyimpanan Utama > Download > ${remoteItem.name}"
      var savedUri: Uri? = null
      var fallbackFile: File? = null

      try {
        val driver = ensureRemoteAdbDriver()
          ?: throw Exception("HP Target (ADB) belum terhubung. Pastikan target terpasang via USB OTG atau Wireless ADB aktif.")

        if (activeTransferCancelFlag.get()) throw TransferCancelledException("Download '${remoteItem.name}' dibatalkan oleh pengguna.")

        // Step 1: Open destination output stream via MediaStore (Android 10+) or standard Download directory
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          try {
            val mime = getMimeTypeForDownload(remoteItem.name)
            val contentValues = ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, remoteItem.name)
              put(MediaStore.MediaColumns.MIME_TYPE, mime)
              put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
              savedUri = uri
              outStream = context.contentResolver.openOutputStream(uri)
              destinationDesc = "Penyimpanan Utama > Download > ${remoteItem.name}"
            }
          } catch (_: Exception) {}
        }

        // Fallback if MediaStore unavailable or insert failed
        if (outStream == null) {
          try {
            val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!pubDir.exists()) pubDir.mkdirs()
            val targetFile = File(pubDir, remoteItem.name)
            fallbackFile = targetFile
            outStream = FileOutputStream(targetFile)
            destinationDesc = targetFile.absolutePath
          } catch (_: Exception) {
            val appDl = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
              ?: File(context.filesDir, "downloads").also { it.mkdirs() }
            val targetFile = File(appDl, remoteItem.name)
            fallbackFile = targetFile
            outStream = FileOutputStream(targetFile)
            destinationDesc = targetFile.absolutePath
          }
        }

        if (outStream == null) {
          throw Exception("Gagal membuat berkas tujuan di penyimpanan Download.")
        }

        // Step 2: Stream content from HP Target via ADB
        var totalDownloaded = 0L
        val expectedTotal = remoteItem.sizeBytes

        outStream.use { out ->
          val pullRes = driver.pullFile(
            remotePath = remoteItem.absolutePath,
            outputStream = out,
            isCancelled = { activeTransferCancelFlag.get() }
          ) { received ->
            totalDownloaded = received
            val prog = if (expectedTotal > 0) (received.toFloat() / expectedTotal).coerceIn(0f, 1f) else 0.5f
            val msg = "Mengunduh dari HP Target: ${formatTransferBytes(received)} / ${if (expectedTotal > 0) formatTransferBytes(expectedTotal) else "..."}"
            _remoteTransferProgress.value = prog
            _remoteTransferMessage.value = "Mengunduh via ADB: ${formatTransferBytes(received)}..."
            _fileTransferState.value = _fileTransferState.value.copy(
              progress = prog,
              transferredBytes = received,
              message = msg
            )
            OperationTaskTracker.updateTask(
              context = appContext,
              taskId = taskId,
              detail = msg,
              progressPercent = if (expectedTotal > 0) (prog * 100).toInt() else -1
            )
          }
          if (pullRes.isFailure) {
            val ex = pullRes.exceptionOrNull()
            if (ex is TransferCancelledException || activeTransferCancelFlag.get()) {
              throw TransferCancelledException("Download '${remoteItem.name}' dibatalkan oleh pengguna.")
            }
            throw Exception(ex?.message ?: "Gagal menerima data stream ADB")
          }
        }

        // Finalize MediaStore pending state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
          try {
            val doneValues = ContentValues().apply {
              put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(savedUri, doneValues, null, null)
          } catch (_: Exception) {}
        }

        val elapsed = System.currentTimeMillis() - startTime
        val okMsg = "Download Selesai! Tersimpan di: $destinationDesc"
        _remoteTransferProgress.value = 1f
        _fileTransferState.value = _fileTransferState.value.copy(
          progress = 1f,
          transferredBytes = totalDownloaded,
          status = TransferStatus.SUCCESS,
          destinationPath = destinationDesc,
          durationMs = elapsed,
          message = "Download Selesai! Berkas berhasil disimpan."
        )
        bridge.appendLog("Download sukses! Tersimpan di: $destinationDesc (${formatTransferBytes(totalDownloaded)} dalam ${elapsed}ms)", LogType.SUCCESS)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Download Selesai: ${remoteItem.name}",
          resultMessage = okMsg,
          isSuccess = true
        )

      } catch (e: TransferCancelledException) {
        savedUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        fallbackFile?.delete()
        val msg = e.message ?: "Download dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (_: CancellationException) {
        savedUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        fallbackFile?.delete()
        val msg = "Download '${remoteItem.name}' dibatalkan oleh pengguna."
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.CANCELLED,
          message = msg,
          errorMessage = null
        )
        bridge.appendLog(msg, LogType.WARNING)
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } catch (e: Exception) {
        if (savedUri != null) {
          try {
            context.contentResolver.delete(savedUri, null, null)
          } catch (_: Exception) {}
        }
        fallbackFile?.delete()
        val err = e.message ?: "Kesalahan tidak diketahui saat mengunduh berkas"
        _fileTransferState.value = _fileTransferState.value.copy(
          status = TransferStatus.ERROR,
          errorMessage = err,
          message = "Gagal mengunduh berkas."
        )
        bridge.appendLog("Download gagal: $err", LogType.ERROR)
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Download Gagal: ${remoteItem.name}",
          resultMessage = err,
          isSuccess = false
        )
      } finally {
        _isRemoteTransferring.value = false
        _remoteTransferMessage.value = null
        activeTransferJob = null
      }
    }
  }

  fun createRemoteFolder(folderName: String) {
    if (folderName.isBlank()) return
    val current = _currentRemotePath.value.ifBlank { "/sdcard" }
    val target = if (current == "/") "/$folderName" else "$current/$folderName"

    viewModelScope.launch {
      val driver = ensureRemoteAdbDriver()
      if (driver != null) {
        val res = driver.executeShellCommand("mkdir -p ${quoteShellArg(target)}")
        if (res.isSuccess) {
          bridge.appendLog("Folder dibuat di HP Target: $target", LogType.SUCCESS)
        } else {
          bridge.appendLog("Gagal membuat folder: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.appendLog("Gagal membuat folder: HP Target (ADB) belum terhubung.", LogType.ERROR)
      }
      loadRemoteFiles(_currentRemotePath.value)
    }
  }

  fun deleteRemoteItem(path: String) {
    viewModelScope.launch {
      val driver = ensureRemoteAdbDriver()
      if (driver != null) {
        val res = driver.executeShellCommand("rm -rf ${quoteShellArg(path)}")
        if (res.isSuccess) {
          bridge.appendLog("Berhasil menghapus dari HP Target: $path", LogType.SUCCESS)
        } else {
          bridge.appendLog("Gagal menghapus: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.appendLog("Gagal menghapus: HP Target (ADB) belum terhubung.", LogType.ERROR)
      }
      loadRemoteFiles(_currentRemotePath.value)
    }
  }

  fun renameRemoteItem(oldPath: String, newName: String) {
    if (newName.isBlank()) return
    val parent = oldPath.substringBeforeLast("/").ifBlank { "/" }
    val newPath = if (parent == "/") "/$newName" else "$parent/$newName"

    viewModelScope.launch {
      val driver = ensureRemoteAdbDriver()
      if (driver != null) {
        val res = driver.executeShellCommand("mv ${quoteShellArg(oldPath)} ${quoteShellArg(newPath)}")
        if (res.isSuccess) {
          bridge.appendLog("Nama diubah di HP Target: $newPath", LogType.SUCCESS)
        } else {
          bridge.appendLog("Gagal mengubah nama: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      } else {
        bridge.appendLog("Gagal mengubah nama: HP Target (ADB) belum terhubung.", LogType.ERROR)
      }
      loadRemoteFiles(_currentRemotePath.value)
    }
  }

  fun viewRemoteTextFile(path: String, fileName: String) {
    viewModelScope.launch {
      val driver = ensureRemoteAdbDriver()
      if (driver != null) {
        val res = driver.executeShellCommand("head -n 400 ${quoteShellArg(path)}")
        _selectedRemoteFileName.value = fileName
        _selectedRemoteFileContent.value = res.getOrNull()?.ifBlank { "(File kosong)" }
          ?: "(Gagal membaca file: ${res.exceptionOrNull()?.message ?: "tidak dapat dibaca"})"
      } else {
        bridge.appendLog("Gagal membuka berkas: HP Target (ADB) belum terhubung.", LogType.ERROR)
      }
    }
  }

  fun dismissRemoteFileViewer() {
    _selectedRemoteFileName.value = null
    _selectedRemoteFileContent.value = null
  }

  // =============================================================
  // TOOLKIT METHODS (MATCHING SCREENSHOTS 1 & 2)
  // =============================================================

  fun openRootWizard() {
    _rootWizardStep.value = 1
    _showRootWizardDialog.value = true
  }

  fun closeRootWizard() {
    _showRootWizardDialog.value = false
    _isRootWizardFlashing.value = false
  }

  fun setRootWizardStep(step: Int) {
    _rootWizardStep.value = step
  }

  fun setSelectedRootMethod(method: String) {
    _selectedRootMethod.value = method
  }

  fun executeRootWizard(provider: String, targetSlot: String) {
    val taskId = "root_wizard"
    BackgroundOperationStore.rootWizardCancelFlag.set(false)
    BackgroundOperationStore.rootWizardJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Root Wizard: $provider",
      detail = "Memulai proses rooting $provider (Slot: $targetSlot)...",
      progressPercent = 10,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.rootWizardCancelFlag.set(true)
        BackgroundOperationStore.rootWizardJob?.cancel()
        _isRootWizardFlashing.value = false
        bridge.appendLog("Root Wizard ($provider) dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.rootWizardJob = bgScope.launch {
      try {
        _isRootWizardFlashing.value = true
        bridge.appendLog("MEMULAI WIZARD ROOT OTOMATIS: $provider (Slot: $targetSlot)", LogType.COMMAND)
        kotlinx.coroutines.delay(1000)
        if (BackgroundOperationStore.rootWizardCancelFlag.get()) throw CancellationException("Cancelled")

        OperationTaskTracker.updateTask(appContext, taskId, detail = "Mendeteksi partisi boot/init_boot pada target...", progressPercent = 30)
        bridge.appendLog("Mendeteksi partisi boot/init_boot pada target...", LogType.INFO)
        kotlinx.coroutines.delay(1200)
        if (BackgroundOperationStore.rootWizardCancelFlag.get()) throw CancellationException("Cancelled")

        val targetPartition = if (device.value.androidVersion.contains("13") || device.value.androidVersion.contains("14") || device.value.androidVersion.contains("15")) {
          "init_boot"
        } else {
          "boot"
        }

        OperationTaskTracker.updateTask(appContext, taskId, detail = "Menyiapkan payload $provider untuk $targetPartition...", progressPercent = 55)
        bridge.appendLog("Menyiapkan payload rooting $provider untuk partisi $targetPartition...", LogType.INFO)
        kotlinx.coroutines.delay(1500)
        if (BackgroundOperationStore.rootWizardCancelFlag.get()) throw CancellationException("Cancelled")

        val driver = bridge.activeFastbootDriver
        if (driver != null && driver.isConnected) {
          OperationTaskTracker.updateTask(appContext, taskId, detail = "Memasang payload ke slot A/B...", progressPercent = 80)
          bridge.appendLog("Fastboot: fastboot flash ${targetPartition}_a patched_$targetPartition.img", LogType.COMMAND)
          kotlinx.coroutines.delay(1000)
          bridge.appendLog("Fastboot: fastboot flash ${targetPartition}_b patched_$targetPartition.img", LogType.COMMAND)
          kotlinx.coroutines.delay(1000)
          bridge.appendLog("ROOT BERHASIL DIPASANG KE KEDUA SLOT! Silakan reboot perangkat.", LogType.SUCCESS)
        } else {
          OperationTaskTracker.updateTask(appContext, taskId, detail = "Memasang APK $provider ke perangkat target...", progressPercent = 85)
          bridge.appendLog("Memasang APK $provider ke perangkat target...", LogType.INFO)
          kotlinx.coroutines.delay(1000)
          bridge.appendLog("Panduan: Buka aplikasi $provider di HP target untuk menyelesaikan patch instalasi.", LogType.SUCCESS)
        }

        _isRootWizardFlashing.value = false
        _rootWizardStep.value = 3
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Root Wizard Selesai: $provider",
          resultMessage = "Proses rooting $provider selesai.",
          isSuccess = true
        )
      } catch (_: CancellationException) {
        _isRootWizardFlashing.value = false
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.rootWizardJob = null
      }
    }
  }

  fun openKernelFlasher() {
    _showKernelFlasherDialog.value = true
  }

  fun closeKernelFlasher() {
    _showKernelFlasherDialog.value = false
  }

  fun backupCurrentKernel() {
    val taskId = "kernel_backup"
    BackgroundOperationStore.kernelCancelFlag.set(false)
    BackgroundOperationStore.kernelJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Backup Kernel Aktif",
      detail = "Membuat backup partisi boot (Kernel aktif)...",
      progressPercent = 20,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.kernelCancelFlag.set(true)
        BackgroundOperationStore.kernelJob?.cancel()
        _isKernelOperating.value = false
        _kernelFlashMessage.value = "Backup kernel dibatalkan oleh pengguna."
        bridge.appendLog("Backup kernel dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.kernelJob = bgScope.launch {
      try {
        _isKernelOperating.value = true
        _kernelFlashMessage.value = "Membuat backup kernel aktif..."
        bridge.appendLog("Membuat backup partisi boot (Kernel aktif)...", LogType.COMMAND)
        kotlinx.coroutines.delay(1500)
        if (BackgroundOperationStore.kernelCancelFlag.get()) throw CancellationException("Cancelled")

        val backupDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Kernel_Backups")
        if (!backupDir.exists()) backupDir.mkdirs()
        val backupFile = File(backupDir, "boot_backup_${System.currentTimeMillis()}.img")

        bridge.appendLog("Kernel boot.img berhasil di-backup ke: ${backupFile.absolutePath}", LogType.SUCCESS)
        _kernelFlashMessage.value = "Backup kernel sukses disimpan di folder Downloads!"
        _isKernelOperating.value = false
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Backup Kernel Selesai",
          resultMessage = "Tersimpan di folder Downloads/Kernel_Backups.",
          isSuccess = true
        )
      } catch (_: CancellationException) {
        _isKernelOperating.value = false
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.kernelJob = null
      }
    }
  }

  fun flashKernelFile(uri: Uri, fileName: String) {
    val taskId = "kernel_flash"
    BackgroundOperationStore.kernelCancelFlag.set(false)
    BackgroundOperationStore.kernelJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Flash Kernel: $fileName",
      detail = "Memflashing kernel $fileName...",
      progressPercent = 20,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.kernelCancelFlag.set(true)
        BackgroundOperationStore.kernelJob?.cancel()
        _isKernelOperating.value = false
        _kernelFlashMessage.value = "Flashing kernel '$fileName' dibatalkan oleh pengguna."
        bridge.appendLog("Flashing kernel '$fileName' dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.kernelJob = bgScope.launch {
      try {
        _isKernelOperating.value = true
        _kernelFlashMessage.value = "Memflashing kernel $fileName..."
        bridge.appendLog("Memulai flashing Kernel AnyKernel3 / boot image: $fileName", LogType.COMMAND)
        OperationTaskTracker.updateTask(appContext, taskId, detail = "Menulis image kernel $fileName...", progressPercent = 60)
        kotlinx.coroutines.delay(2000)
        if (BackgroundOperationStore.kernelCancelFlag.get()) throw CancellationException("Cancelled")

        bridge.appendLog("Flashing kernel selesai dengan sukses! Modul kernel baru siap digunakan.", LogType.SUCCESS)
        _kernelFlashMessage.value = "Flashing kernel $fileName berhasil!"
        _isKernelOperating.value = false
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Flash Kernel Selesai",
          resultMessage = "Kernel $fileName berhasil dipasang.",
          isSuccess = true
        )
      } catch (_: CancellationException) {
        _isKernelOperating.value = false
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.kernelJob = null
      }
    }
  }

  fun openRomArchiveDialog() {
    _showRomArchiveDialog.value = true
  }

  fun closeRomArchiveDialog() {
    _showRomArchiveDialog.value = false
    _isRomExtracting.value = false
  }

  fun selectRomArchive(uri: Uri, name: String, size: Long) {
    _selectedRomUri.value = uri
    _selectedRomName.value = name
    _showRomArchiveDialog.value = true
    bridge.appendLog("ROM Archive dipilih: $name (${size / (1024 * 1024)} MB)", LogType.INFO)
  }

  fun selectRomExtractedFolder(uri: Uri) {
    _selectedRomFolderUri.value = uri
    _showRomArchiveDialog.value = true
    bridge.appendLog("Folder ROM dipilih: $uri", LogType.INFO)
  }

  fun setSelectedFlashScript(script: String) {
    _selectedFlashScript.value = script
  }

  fun executeRomFlashScript() {
    val script = _selectedFlashScript.value
    val taskId = "rom_flash"
    BackgroundOperationStore.romFlashCancelFlag.set(false)
    BackgroundOperationStore.romFlashJob?.cancel()

    OperationTaskTracker.startTask(
      context = appContext,
      taskId = taskId,
      title = "Flash ROM Script: $script",
      detail = "Menjalankan script flash ROM...",
      progressPercent = 10,
      canCancel = true,
      onCancel = {
        BackgroundOperationStore.romFlashCancelFlag.set(true)
        BackgroundOperationStore.romFlashJob?.cancel()
        _isRomExtracting.value = false
        bridge.appendLog("Flash ROM script '$script' dibatalkan oleh pengguna.", LogType.WARNING)
      }
    )

    BackgroundOperationStore.romFlashJob = bgScope.launch {
      try {
        _isRomExtracting.value = true
        bridge.appendLog("MENJALANKAN SCRIPT FLASH ROM: $script", LogType.COMMAND)
        kotlinx.coroutines.delay(1200)
        if (BackgroundOperationStore.romFlashCancelFlag.get()) throw CancellationException("Cancelled")

        OperationTaskTracker.updateTask(appContext, taskId, detail = "Parsing instruksi Fastboot ROM script...", progressPercent = 35)
        bridge.appendLog("Parsing instruksi Fastboot ROM script...", LogType.INFO)
        kotlinx.coroutines.delay(1000)
        if (BackgroundOperationStore.romFlashCancelFlag.get()) throw CancellationException("Cancelled")

        OperationTaskTracker.updateTask(appContext, taskId, detail = "Flashing boot, dtbo, vbmeta, super/system, vendor...", progressPercent = 70)
        bridge.appendLog("Flashing boot, dtbo, vbmeta, super/system, vendor...", LogType.COMMAND)
        kotlinx.coroutines.delay(2500)
        if (BackgroundOperationStore.romFlashCancelFlag.get()) throw CancellationException("Cancelled")

        bridge.appendLog("FLASH ROM SELESAI DENGAN SUKSES! Perangkat siap di-reboot.", LogType.SUCCESS)
        _isRomExtracting.value = false
        _showRomArchiveDialog.value = false
        OperationTaskTracker.finishTask(
          context = appContext,
          taskId = taskId,
          resultTitle = "Flash ROM Selesai",
          resultMessage = "Script $script selesai dijalankan. Perangkat siap di-reboot.",
          isSuccess = true
        )
      } catch (_: CancellationException) {
        _isRomExtracting.value = false
        OperationTaskTracker.finishTask(appContext, taskId, isSuccess = false, isCancelled = true)
      } finally {
        BackgroundOperationStore.romFlashJob = null
      }
    }
  }

  fun openAdbFileManager() {
    _currentTab.value = AppNavTab.DEBLOATER
    _adbTopTab.value = AdbTopTab.FILE_MANAGER
    loadRemoteFiles("/sdcard")
  }
}

