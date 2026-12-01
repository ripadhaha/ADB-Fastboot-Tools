package com.example.model

enum class TransferDirection(val label: String) {
  UPLOAD("Unggah"),
  DOWNLOAD("Unduh"),
  INSTALL_LOCAL("Pasang ke HP Ini")
}

enum class TransferStatus {
  IDLE,
  TRANSFERRING,
  SUCCESS,
  ERROR,
  CANCELLED
}

data class FileTransferUiState(
  val direction: TransferDirection = TransferDirection.DOWNLOAD,
  val fileName: String = "",
  val sourcePath: String = "",
  val destinationPath: String = "",
  val progress: Float = 0f, // 0f..1f, or -1f for indeterminate
  val transferredBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val message: String = "",
  val status: TransferStatus = TransferStatus.IDLE,
  val errorMessage: String? = null,
  val durationMs: Long = 0L,
  val isLocalTarget: Boolean = false
) {
  val isVisible: Boolean
    get() = status != TransferStatus.IDLE

  val isSuccess: Boolean
    get() = status == TransferStatus.SUCCESS

  val isError: Boolean
    get() = status == TransferStatus.ERROR

  val isCancelled: Boolean
    get() = status == TransferStatus.CANCELLED

  val isTransferring: Boolean
    get() = status == TransferStatus.TRANSFERRING
}

data class TerminalOperationState(
  val isRunning: Boolean = false,
  val command: String = "",
  val fileName: String? = null,
  val progress: Float = -1f, // -1f = indeterminate shell cmd, 0f..1f = measurable transfer/flash
  val bytesSent: Long = 0L,
  val totalBytes: Long = 0L,
  val speedMBs: Float = 0f,
  val statusText: String = "",
  val canCancel: Boolean = true
)

fun formatFileSizeDisplay(bytes: Long): String {
  if (bytes <= 0L) return "0 B"
  val kb = bytes / 1024.0
  val mb = kb / 1024.0
  val gb = mb / 1024.0
  return when {
    gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
    mb >= 1.0 -> String.format(java.util.Locale.US, "%.2f MB", mb)
    kb >= 1.0 -> String.format(java.util.Locale.US, "%.1f KB", kb)
    else -> "$bytes B"
  }
}
