package com.example.model

enum class PartitionType(val id: String, val displayName: String, val isCrucial: Boolean) {
  BOOT("boot", "Boot (Kernel & Ramdisk)", true),
  INIT_BOOT("init_boot", "Init Boot (Magisk A13+)", true),
  RECOVERY("recovery", "Recovery (TWRP / PBRP)", true),
  VBMETA("vbmeta", "VBMeta (AVB Verity)", true),
  VENDOR_BOOT("vendor_boot", "Vendor Boot", true),
  DTBO("dtbo", "DTBO Overlay", false),
  SYSTEM("system", "System OS Partition", false),
  VENDOR("vendor", "Vendor Drivers", false),
  PRODUCT("product", "Product Partition", false),
  USERDATA("userdata", "Userdata Storage", false),
  SUPER("super", "Dynamic Super Partition", false),
  CUSTOM("custom", "Custom Specified Partition", false)
}

enum class FlashExecutionMode(val label: String, val description: String) {
  FLASH("Flash Permanen", "Tulis file .img langsung ke partisi NAND internal"),
  BOOT("Boot Sementara (fastboot boot)", "Kirim & jalankan kernel/recovery langsung di RAM tanpa menimpa partisi")
}

enum class FlashSlot(val label: String, val arg: String) {
  ACTIVE("Active Slot", "--slot=current"),
  SLOT_A("Slot A", "--slot=a"),
  SLOT_B("Slot B", "--slot=b"),
  BOTH("Both (a & b)", "--slot=all")
}

data class FlashOptions(
  val disableVerity: Boolean = false,
  val disableVerification: Boolean = false,
  val eraseBeforeFlash: Boolean = false,
  val forceFlash: Boolean = false
)

enum class FlashStage(val title: String) {
  IDLE("Ready to Flash"),
  PREPARING("Preparing Image & Hashes..."),
  ERASING("Erasing Partition Target..."),
  SENDING("Sending Sparse Blocks via USB..."),
  WRITING("Writing Blocks to Flash Memory..."),
  VERIFYING("Verifying Cryptographic Checksum..."),
  COMPLETED("Flashing Succeeded!"),
  FAILED("Flashing Aborted or Failed")
}

data class FlashProgressState(
  val isFlashing: Boolean = false,
  val stage: FlashStage = FlashStage.IDLE,
  val progress: Float = 0f,
  val bytesSent: Long = 0L,
  val totalBytes: Long = 0L,
  val speedMBs: Float = 0f,
  val message: String = "",
  val targetPartition: String = "boot",
  val imageName: String = ""
)

data class PresetFlashRecipe(
  val id: String,
  val title: String,
  val subtitle: String,
  val iconName: String,
  val commands: List<String>,
  val warning: String? = null
)
