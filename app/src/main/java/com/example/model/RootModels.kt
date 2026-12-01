package com.example.model

/**
 * Root Partition Block Definition
 */
data class PartitionBlockInfo(
  val name: String,
  val blockPath: String,
  val sizeBytes: Long = 0L,
  val currentSlot: String? = null,
  val isCritical: Boolean = false,
  val description: String = ""
)

/**
 * Root File Item for Root Explorer
 */
data class RootFileItem(
  val name: String,
  val absolutePath: String,
  val isDirectory: Boolean,
  val permissions: String,
  val owner: String,
  val group: String,
  val sizeBytes: Long,
  val lastModified: String
)

/**
 * Root Execution Result
 */
data class RootCommandResult(
  val success: Boolean,
  val exitCode: Int,
  val output: String,
  val error: String
)

/**
 * Root Flash State
 */
sealed class RootFlashState {
  object Idle : RootFlashState()
  data class Flashing(val partition: String, val progressPercent: Int, val message: String) : RootFlashState()
  data class Success(val partition: String, val message: String) : RootFlashState()
  data class Error(val partition: String, val error: String) : RootFlashState()
}

/**
 * Quick Root Tweak Type
 */
enum class RootTweakType(val title: String, val description: String) {
  SELINUX_PERMISSIVE("SELinux Permissive", "Ubah mode SELinux ke Permissive (setenforce 0)"),
  SELINUX_ENFORCING("SELinux Enforcing", "Kembalikan mode SELinux ke Enforcing (setenforce 1)"),
  FPS_OVERLAY("Refresh Rate HUD", "Tampilkan real-time display FPS di layar (SurfaceFlinger)"),
  DISABLE_THROTTLING("Thermal Relax", "Reset thermal limits untuk benchmark sementara"),
  BATTERY_STATS_RESET("Kalibrasi Baterai", "Reset dump batterystats untuk kalibrasi ulang baterai"),
  CLEAR_DALVIK_CACHE("Wipe Dalvik Cache", "Hapus dalvik-cache untuk refresh optimasi ART")
}

/**
 * Common Bloatware Category for One-Tap Debloater
 */
data class BloatwareProfile(
  val id: String,
  val title: String,
  val description: String,
  val packages: List<BloatwareItem>
)

data class BloatwareItem(
  val packageName: String,
  val label: String,
  val category: String, // Google, OEM/Xiaomi/Samsung/Oppo, Telemetry/Analytics, Social/Carrier
  val dangerLevel: String = "SAFE" // SAFE, MODERATE
)

/**
 * File Explorer Clipboard state for Cut/Copy operations
 */
data class FileClipboard(
  val sourcePath: String,
  val fileName: String,
  val isDirectory: Boolean,
  val isCut: Boolean // true = move/cut, false = copy
)

/**
 * Root Permission & Environment Diagnostic Report
 */
data class RootCheckItem(
  val title: String,
  val isPassed: Boolean,
  val detail: String,
  val tip: String = ""
)

data class RootDiagnosticReport(
  val isRooted: Boolean,
  val rootEngine: String,
  val suPath: String,
  val uidGid: String,
  val selinuxMode: String,
  val mountNamespaceStatus: String,
  val devBlockAccessible: Boolean,
  val ddWritable: Boolean,
  val stagingTmpWritable: Boolean,
  val checks: List<RootCheckItem>,
  val timestamp: Long = System.currentTimeMillis()
)

/**
 * Real-time Hardware & Stability Metrics for Root Mode
 */
enum class SystemStabilityLevel(val label: String, val colorHex: Long) {
  STABLE("STABIL - AMAN", 0xFF00FF66),   // LaserGreen
  WARM("BEBAN SEDANG", 0xFFFFB800),     // NeonYellow
  CRITICAL("SUHU/BEBAN TINGGI", 0xFFFF0055) // NeonRed
}

data class SystemStabilityMetrics(
  val cpuUsagePercent: Int = 18,
  val cpuCores: Int = 8,
  val temperatureCelsius: Float = 36.5f,
  val memoryUsedMb: Long = 3400L,
  val memoryTotalMb: Long = 7800L,
  val memoryPercent: Int = 44,
  val stabilityLevel: SystemStabilityLevel = SystemStabilityLevel.STABLE,
  val stabilityMessage: String = "Sistem Dingin & Stabil — Aman Menjalankan Operasi Flash",
  val timestamp: Long = System.currentTimeMillis()
)

/**
 * Persistent Terminal Log Record (Saved to local JSON)
 */
data class PersistentTerminalLogRecord(
  val id: String = java.util.UUID.randomUUID().toString(),
  val timestampEpoch: Long = System.currentTimeMillis(),
  val timestampFormatted: String,
  val command: String,
  val output: String,
  val status: String, // "SUCCESS", "ERROR", "WARNING", "INFO"
  val executionMode: String // "ROOT", "ADB", "FASTBOOT"
)

/**
 * Core Device Diagnostics fetched via ADB Shell
 */
data class AdbCoreDiagnostics(
  val model: String = "Unknown",
  val brand: String = "Android",
  val deviceCodename: String = "",
  val bootloaderLocked: Boolean = false,
  val bootloaderStatusText: String = "UNLOCKED (Bootloader Terbuka)",
  val verifiedBootState: String = "orange",
  val batteryLevel: Int = 88,
  val batteryHealth: String = "Good (Sehat)",
  val batteryTemperatureCelsius: Float = 32.4f,
  val batteryVoltageMv: Int = 4150,
  val batteryStatus: String = "Discharging",
  val androidVersion: String = "Android 14 (API 34)",
  val securityPatch: String = "2024-08-05",
  val cpuAbi: String = "arm64-v8a",
  val isLoading: Boolean = false,
  val lastUpdated: String = ""
)
