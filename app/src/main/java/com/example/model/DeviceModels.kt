package com.example.model

enum class ConnectionMode(val label: String, val badgeColor: Long) {
  DISCONNECTED("Offline", 0xFF64748B),
  ADB_USB("ADB (USB OTG)", 0xFF00F0FF),
  ADB_WIFI("ADB (Wireless)", 0xFF38BDF8),
  FASTBOOT_USB("Fastboot Mode", 0xFFA855F7),
  SHIZUKU("Shizuku (Lokal)", 0xFF10B981),
  ROOT_SU("Root Superuser", 0xFFEF4444),
  LOCAL_DEVICE("Perangkat Lokal", 0xFF3B82F6),
  SIMULATION("Simulator (Demo)", 0xFF10B981)
}

data class TargetDevice(
  val name: String = "Menunggu Perangkat (USB/Shizuku)",
  val codename: String = "offline",
  val serial: String = "NONE",
  val mode: ConnectionMode = ConnectionMode.DISCONNECTED,
  val androidVersion: String = "Android",
  val securityPatch: String = "-",
  val batteryLevel: Int = 100,
  val batteryTemp: Float = 30.0f,
  val cpuAbi: String = "arm64-v8a",
  val isRooted: Boolean = false,
  val bootloaderUnlocked: Boolean = false,
  val currentSlot: String = "a",
  val secureBoot: Boolean = false,
  val ipAddress: String = "192.168.1.108:5555",
  val screenResolution: String = "1080 x 2400",
  val screenDensity: Int = 440
)

enum class LogType {
  COMMAND, OUTPUT, ERROR, SUCCESS, WARNING, INFO
}

data class LogEntry(
  val id: Long = System.currentTimeMillis() + (0..999).random(),
  val timestamp: String,
  val text: String,
  val type: LogType = LogType.OUTPUT
)

data class AppPackage(
  val packageName: String,
  val appName: String,
  val isSystemApp: Boolean,
  val isEnabled: Boolean,
  val versionName: String
)

enum class ApkInstallSourceMode {
  FILE_MANAGER,
  INSTALLED_APPS
}

data class HostInstalledApp(
  val packageName: String,
  val appName: String,
  val versionName: String,
  val apkPaths: List<String>,
  val totalSizeBytes: Long,
  val isSystemApp: Boolean
) {
  val isSplitApk: Boolean get() = apkPaths.size > 1
}

data class TargetDeviceSpecs(
  val isLoading: Boolean = false,
  val isConnectedTarget: Boolean = false,
  val sourceLabel: String = "Belum Terhubung",
  val lastUpdated: String = "-",
  // Identity
  val deviceName: String = "-",
  val brand: String = "-",
  val manufacturer: String = "-",
  val model: String = "-",
  val codename: String = "-",
  val serialNumber: String = "-",
  val connectionMode: String = "-",
  // Processor & GPU
  val socModel: String = "-",
  val cpuHardware: String = "-",
  val cpuArchitecture: String = "-",
  val cpuCores: String = "-",
  val cpuMaxFreq: String = "-",
  val gpuRenderer: String = "-",
  // OS & Build
  val androidVersion: String = "-",
  val sdkVersion: String = "-",
  val customUiVersion: String = "-",
  val securityPatch: String = "-",
  val buildNumber: String = "-",
  val kernelVersion: String = "-",
  val basebandVersion: String = "-",
  val fingerprint: String = "-",
  val uptime: String = "-",
  // Memory & Storage
  val ramTotal: String = "-",
  val ramAvailable: String = "-",
  val storageTotal: String = "-",
  val storageFree: String = "-",
  // Display & Battery
  val screenResolution: String = "-",
  val screenDensity: String = "-",
  val refreshRate: String = "-",
  val batteryLevel: String = "-",
  val batteryStatus: String = "-",
  val batteryHealth: String = "-",
  val batteryTemp: String = "-",
  val batteryVoltage: String = "-",
  // Bootloader, Partitions & Security
  val bootloaderStatus: String = "-",
  val verifiedBootState: String = "-",
  val activeSlot: String = "-",
  val isAbPartition: String = "-",
  val isDynamicPartitions: String = "-",
  val trebleEnabled: String = "-",
  val selinuxMode: String = "-",
  val encryptionState: String = "-",
  val usbConfig: String = "-",
  val ipAddress: String = "-"
)

