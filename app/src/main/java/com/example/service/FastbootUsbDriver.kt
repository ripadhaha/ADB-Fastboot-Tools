package com.example.service

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Robust Fastboot USB Driver that communicates directly with Android bootloaders
 * over USB Bulk IN and Bulk OUT endpoints according to Android Fastboot protocol specifications.
 */
class FastbootUsbDriver(
  private val usbManager: UsbManager,
  private val usbDevice: UsbDevice
) {
  companion object {
    private const val TAG = "FastbootUsbDriver"
    private const val TIMEOUT_MS = 15000
    private const val FLASH_TIMEOUT_MS = 120000
    private const val BUFFER_SIZE = 4096
    private const val CHUNK_SIZE = 16384 // 16KB per bulkTransfer for maximum USB Host stability
  }

  private var connection: UsbDeviceConnection? = null
  private var fastbootInterface: UsbInterface? = null
  private var endpointIn: UsbEndpoint? = null
  private var endpointOut: UsbEndpoint? = null

  var isConnected: Boolean = false
    private set

  init {
    findFastbootInterface()
  }

  private fun findFastbootInterface() {
    var candidateInterface: UsbInterface? = null
    var candidateIn: UsbEndpoint? = null
    var candidateOut: UsbEndpoint? = null

    // 1st pass: Standard Fastboot interface (Class 255 [0xFF], Subclass 66 [0x42], Protocol 3)
    for (i in 0 until usbDevice.interfaceCount) {
      val iface = usbDevice.getInterface(i)
      var inEp: UsbEndpoint? = null
      var outEp: UsbEndpoint? = null

      for (j in 0 until iface.endpointCount) {
        val ep = iface.getEndpoint(j)
        if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
          if (ep.direction == UsbConstants.USB_DIR_IN) {
            inEp = ep
          } else if (ep.direction == UsbConstants.USB_DIR_OUT) {
            outEp = ep
          }
        }
      }

      if (inEp != null && outEp != null) {
        if (iface.interfaceClass == 255 && iface.interfaceSubclass == 66 && iface.interfaceProtocol == 3) {
          fastbootInterface = iface
          endpointIn = inEp
          endpointOut = outEp
          Log.i(TAG, "Ditemukan interface Fastboot resmi #$i (EP IN: ${inEp.address}, OUT: ${outEp.address})")
          return
        }

        // Only allow fallback if the physical USB device itself explicitly identifies as fastboot/bootloader
        val isExplicitBootloader = try {
          val p = (usbDevice.productName ?: "").lowercase(Locale.ROOT)
          val m = (usbDevice.manufacturerName ?: "").lowercase(Locale.ROOT)
          p.contains("fastboot") || p.contains("bootloader") || m.contains("fastboot")
        } catch (_: Exception) { false }

        if (isExplicitBootloader && candidateInterface == null && iface.interfaceClass == 255) {
          candidateInterface = iface
          candidateIn = inEp
          candidateOut = outEp
        }
      }
    }

    // 2nd pass: Use candidate interface only if device is explicitly in bootloader mode
    if (candidateInterface != null && candidateIn != null && candidateOut != null) {
      fastbootInterface = candidateInterface
      endpointIn = candidateIn
      endpointOut = candidateOut
      Log.i(TAG, "Ditemukan interface Fastboot alternatif (EP IN: ${candidateIn.address}, OUT: ${candidateOut.address})")
    }
  }

  fun open(): Boolean {
    if (isConnected && connection != null) return true

    val iface = fastbootInterface ?: run {
      findFastbootInterface()
      fastbootInterface ?: run {
        Log.e(TAG, "Tidak ditemukan interface USB Fastboot yang kompatibel pada perangkat.")
        return false
      }
    }

    try {
      val conn = usbManager.openDevice(usbDevice) ?: run {
        Log.e(TAG, "Gagal membuka UsbDevice: Izin USB belum diberikan atau perangkat sibuk.")
        return false
      }

      val claimed = conn.claimInterface(iface, false) || conn.claimInterface(iface, true)
      if (!claimed) {
        Log.e(TAG, "Gagal mengklaim interface Fastboot")
        conn.close()
        return false
      }

      connection = conn
      isConnected = true
      Log.i(TAG, "Koneksi USB Fastboot berhasil dibuka.")
      return true
    } catch (e: Exception) {
      Log.e(TAG, "Error saat membuka koneksi Fastboot: ${e.message}", e)
      return false
    }
  }

  fun close() {
    try {
      fastbootInterface?.let { connection?.releaseInterface(it) }
      connection?.close()
    } catch (e: Exception) {
      Log.w(TAG, "Error saat menutup koneksi: ${e.message}")
    } finally {
      connection = null
      isConnected = false
    }
  }

  /**
   * Reads fastboot responses from USB Bulk IN endpoint.
   * Handles multi-line INFO messages until terminal OKAY or FAIL or DATA is received.
   */
  private fun readFastbootResponse(
    conn: UsbDeviceConnection,
    epIn: UsbEndpoint,
    timeoutMs: Int = TIMEOUT_MS,
    isCancelled: () -> Boolean = { false }
  ): Result<String> {
    val responseBuilder = StringBuilder()
    val buffer = ByteArray(BUFFER_SIZE)
    val startTime = System.currentTimeMillis()

    while (System.currentTimeMillis() - startTime < timeoutMs) {
      if (isCancelled()) {
        return Result.failure(TransferCancelledException("Proses Fastboot dibatalkan oleh pengguna."))
      }
      val remaining = (timeoutMs - (System.currentTimeMillis() - startTime)).coerceAtLeast(250).toInt()
      val pollTimeout = minOf(remaining, 500)
      val readLen = conn.bulkTransfer(epIn, buffer, buffer.size, pollTimeout)

      if (readLen <= 0) {
        continue
      }

      val chunk = String(buffer, 0, readLen, StandardCharsets.UTF_8)
      val prefix = if (readLen >= 4) chunk.substring(0, 4) else chunk
      val payload = if (readLen > 4) chunk.substring(4) else ""

      when (prefix) {
        "INFO" -> {
          responseBuilder.append("(bootloader) ").append(payload.trimEnd()).append("\n")
        }
        "OKAY" -> {
          if (payload.isNotBlank()) {
            responseBuilder.append(payload.trimEnd()).append("\n")
          }
          responseBuilder.append("OKAY")
          return Result.success(responseBuilder.toString().trim())
        }
        "FAIL" -> {
          val failMsg = payload.trimEnd()
          val errorDesc = when {
            failMsg.contains("lock", ignoreCase = true) ->
              "Bootloader masih terkunci (LOCKED). Silakan unlock bootloader (fastboot flashing unlock) sebelum flashing!"
            failMsg.contains("size", ignoreCase = true) || failMsg.contains("large", ignoreCase = true) ->
              "Ukuran file melebihi batas buffer bootloader ($failMsg)."
            failMsg.contains("sparse", ignoreCase = true) ->
              "Bootloader membutuhkan format sparse image."
            else -> "FAIL: $failMsg"
          }
          responseBuilder.append(errorDesc)
          return Result.failure(Exception(responseBuilder.toString().trim()))
        }
        "DATA" -> {
          return Result.success("DATA$payload")
        }
        else -> {
          responseBuilder.append(chunk)
          if (chunk.contains("OKAY")) {
            return Result.success(responseBuilder.toString().trim())
          }
          if (chunk.contains("FAIL")) {
            return Result.failure(Exception(responseBuilder.toString().trim()))
          }
        }
      }
    }

    return if (responseBuilder.isNotEmpty()) {
      Result.success(responseBuilder.toString().trim())
    } else {
      Result.failure(Exception("Timeout ($timeoutMs ms): Bootloader tidak memberikan respon balasan."))
    }
  }

  /**
   * Execute raw fastboot command (e.g. "getvar:all", "reboot", "erase:cache", "flashing unlock")
   */
  suspend fun executeRawCommand(
    cmd: String,
    timeoutMs: Int = TIMEOUT_MS,
    isCancelled: () -> Boolean = { false }
  ): Result<String> = withContext(Dispatchers.IO) {
    if (isCancelled()) return@withContext Result.failure(TransferCancelledException("Perintah Fastboot dibatalkan oleh pengguna."))
    if (!open()) {
      return@withContext Result.failure(
        Exception("Gagal membuka koneksi USB Fastboot. Pastikan HP dalam mode Fastboot dan izin USB disetujui.")
      )
    }

    val conn = connection ?: return@withContext Result.failure(Exception("Koneksi USB terputus."))
    val epOut = endpointOut ?: return@withContext Result.failure(Exception("Endpoint USB OUT tidak ditemukan."))
    val epIn = endpointIn ?: return@withContext Result.failure(Exception("Endpoint USB IN tidak ditemukan."))

    // Drain residual data in bulk IN to prevent stale response matching
    val drainBuf = ByteArray(256)
    try {
      while (conn.bulkTransfer(epIn, drainBuf, drainBuf.size, 30) > 0) {
        // Drain loop
      }
    } catch (_: Exception) {}

    val cmdBytes = cmd.toByteArray(StandardCharsets.UTF_8)
    val sent = conn.bulkTransfer(epOut, cmdBytes, cmdBytes.size, timeoutMs)
    if (sent < 0) {
      return@withContext Result.failure(Exception("Gagal mengirim perintah '$cmd' ke USB hardware."))
    }

    // Reboot commands or continue may cause immediate disconnection
    if (cmd.startsWith("reboot") || cmd == "continue") {
      val ack = readFastbootResponse(conn, epIn, 1500, isCancelled)
      val ackText = ack.getOrNull()?.ifBlank { "OKAY" } ?: "OKAY"
      return@withContext Result.success("Perintah reboot berhasil dikirim ($ackText).")
    }

    readFastbootResponse(conn, epIn, timeoutMs, isCancelled)
  }

  /**
   * Streams partition image from InputStream directly to Fastboot bootloader
   * and writes to the specified target partition. Supports safe cancellation during
   * the download phase (before `flash:<partition>` is issued).
   */
  suspend fun flashStream(
    partition: String,
    inputStream: InputStream,
    totalBytes: Long,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> = withContext(Dispatchers.IO) {
    if (isCancelled()) return@withContext Result.failure(TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna."))
    if (!open()) {
      return@withContext Result.failure(Exception("Koneksi USB Fastboot gagal dibuka."))
    }

    val conn = connection ?: return@withContext Result.failure(Exception("Tidak ada koneksi USB aktif."))
    val epOut = endpointOut ?: return@withContext Result.failure(Exception("Endpoint USB OUT tidak ditemukan."))
    val epIn = endpointIn ?: return@withContext Result.failure(Exception("Endpoint USB IN tidak ditemukan."))

    // 1. Send download command
    val hexSize = String.format(Locale.US, "%08x", totalBytes)
    val downloadCmd = "download:$hexSize"
    val cmdBytes = downloadCmd.toByteArray(StandardCharsets.UTF_8)

    val sentCmd = conn.bulkTransfer(epOut, cmdBytes, cmdBytes.size, TIMEOUT_MS)
    if (sentCmd < 0) {
      return@withContext Result.failure(Exception("Gagal mengirim perintah download ke hardware."))
    }

    // Expect DATA acknowledgment from bootloader
    val downloadResp = readFastbootResponse(conn, epIn, TIMEOUT_MS, isCancelled)
    if (downloadResp.isFailure) {
      val ex = downloadResp.exceptionOrNull()
      if (ex is TransferCancelledException || isCancelled()) {
        close()
        return@withContext Result.failure(TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna."))
      }
      val err = ex?.message ?: "Gagal inisialisasi download"
      return@withContext Result.failure(Exception("Bootloader menolak download ($totalBytes bytes): $err"))
    }
    val respText = downloadResp.getOrNull() ?: ""
    if (!respText.startsWith("DATA")) {
      return@withContext Result.failure(Exception("Respon tidak sesuai dari bootloader: $respText"))
    }

    // 2. Stream data in stable chunks with cooperative cancellation
    val buffer = ByteArray(CHUNK_SIZE)
    var bytesSent = 0L

    while (bytesSent < totalBytes) {
      if (isCancelled()) {
        close()
        return@withContext Result.failure(
          TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna sebelum penulisan partisi.")
        )
      }
      val toRead = minOf(CHUNK_SIZE.toLong(), totalBytes - bytesSent).toInt()
      val read = inputStream.read(buffer, 0, toRead)
      if (read <= 0) break

      val sent = conn.bulkTransfer(epOut, buffer, read, TIMEOUT_MS)
      if (sent < 0) {
        if (isCancelled()) {
          close()
          return@withContext Result.failure(TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna."))
        }
        return@withContext Result.failure(Exception("Transfer USB terhenti di byte $bytesSent dari $totalBytes."))
      }
      bytesSent += sent
      onProgress(bytesSent, totalBytes)
    }

    if (isCancelled()) {
      close()
      return@withContext Result.failure(
        TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna sebelum penulisan partisi.")
      )
    }

    if (bytesSent < totalBytes) {
      return@withContext Result.failure(Exception("Aliran file terputus sebelum selesai: $bytesSent / $totalBytes bytes."))
    }

    // Standard USB ZLP (Zero-Length Packet)
    val maxPacketSize = epOut.maxPacketSize.coerceAtLeast(64)
    if (totalBytes % maxPacketSize == 0L) {
      conn.bulkTransfer(epOut, ByteArray(0), 0, TIMEOUT_MS)
    }

    // 3. Read OKAY acknowledgment for the download
    val downloadAck = readFastbootResponse(conn, epIn, FLASH_TIMEOUT_MS, isCancelled)
    if (downloadAck.isFailure) {
      val ex = downloadAck.exceptionOrNull()
      if (ex is TransferCancelledException || isCancelled()) {
        close()
        return@withContext Result.failure(TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna."))
      }
      val err = ex?.message ?: "Timeout saat memverifikasi data di RAM"
      return@withContext Result.failure(Exception("Gagal mengunduh image ke RAM: $err"))
    }

    if (isCancelled()) {
      close()
      return@withContext Result.failure(
        TransferCancelledException("Flashing '$partition' dibatalkan oleh pengguna sebelum penulisan partisi.")
      )
    }

    // 4. Send flash command to write to partition
    val flashCmd = "flash:$partition"
    val flashBytes = flashCmd.toByteArray(StandardCharsets.UTF_8)
    val sentFlash = conn.bulkTransfer(epOut, flashBytes, flashBytes.size, TIMEOUT_MS)
    if (sentFlash < 0) {
      return@withContext Result.failure(Exception("Gagal mengirim instruksi flash:$partition."))
    }

    // Writing partition can take up to 2 minutes on flash NAND
    readFastbootResponse(conn, epIn, FLASH_TIMEOUT_MS, isCancelled)
  }

  /**
   * Streams bootable image (e.g. recovery.img or boot.img) and executes it directly in RAM
   * via fastboot 'boot' command without modifying internal storage partitions.
   */
  suspend fun bootStream(
    inputStream: InputStream,
    totalBytes: Long,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> = withContext(Dispatchers.IO) {
    if (isCancelled()) return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
    if (!open()) {
      return@withContext Result.failure(Exception("Gagal membuka koneksi USB Fastboot."))
    }

    val conn = connection ?: return@withContext Result.failure(Exception("Koneksi USB tidak ditemukan."))
    val epOut = endpointOut ?: return@withContext Result.failure(Exception("Endpoint USB OUT tidak ditemukan."))
    val epIn = endpointIn ?: return@withContext Result.failure(Exception("Endpoint USB IN tidak ditemukan."))

    val hexSize = String.format(Locale.US, "%08x", totalBytes)
    val downloadCmd = "download:$hexSize"
    val cmdBytes = downloadCmd.toByteArray(StandardCharsets.UTF_8)

    val sentCmd = conn.bulkTransfer(epOut, cmdBytes, cmdBytes.size, TIMEOUT_MS)
    if (sentCmd < 0) {
      return@withContext Result.failure(Exception("Gagal mengirim perintah download."))
    }

    val downloadResp = readFastbootResponse(conn, epIn, TIMEOUT_MS, isCancelled)
    if (downloadResp.isFailure) {
      val ex = downloadResp.exceptionOrNull()
      if (ex is TransferCancelledException || isCancelled()) {
        close()
        return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
      }
      val err = ex?.message ?: "Gagal inisialisasi download"
      return@withContext Result.failure(Exception("Bootloader menolak download ($totalBytes bytes): $err"))
    }

    val buffer = ByteArray(CHUNK_SIZE)
    var bytesSent = 0L

    while (bytesSent < totalBytes) {
      if (isCancelled()) {
        close()
        return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
      }
      val toRead = minOf(CHUNK_SIZE.toLong(), totalBytes - bytesSent).toInt()
      val read = inputStream.read(buffer, 0, toRead)
      if (read <= 0) break

      val sent = conn.bulkTransfer(epOut, buffer, read, TIMEOUT_MS)
      if (sent < 0) {
        if (isCancelled()) {
          close()
          return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
        }
        return@withContext Result.failure(Exception("USB transfer terhenti di byte $bytesSent."))
      }
      bytesSent += sent
      onProgress(bytesSent, totalBytes)
    }

    if (isCancelled()) {
      close()
      return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
    }

    val maxPacketSize = epOut.maxPacketSize.coerceAtLeast(64)
    if (totalBytes % maxPacketSize == 0L) {
      conn.bulkTransfer(epOut, ByteArray(0), 0, TIMEOUT_MS)
    }

    val downloadAck = readFastbootResponse(conn, epIn, FLASH_TIMEOUT_MS, isCancelled)
    if (downloadAck.isFailure) {
      val ex = downloadAck.exceptionOrNull()
      if (ex is TransferCancelledException || isCancelled()) {
        close()
        return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
      }
      val err = ex?.message ?: "Gagal download"
      return@withContext Result.failure(Exception("Download gambar ke RAM gagal: $err"))
    }

    if (isCancelled()) {
      close()
      return@withContext Result.failure(TransferCancelledException("Fastboot boot dibatalkan oleh pengguna."))
    }

    executeRawCommand("boot", FLASH_TIMEOUT_MS, isCancelled)
  }

  suspend fun flashData(
    partition: String,
    data: ByteArray,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> = withContext(Dispatchers.IO) {
    val stream = data.inputStream()
    flashStream(partition, stream, data.size.toLong(), isCancelled, onProgress)
  }

  suspend fun getVariables(): Map<String, String> {
    val res = executeRawCommand("getvar:all")
    if (res.isFailure) return emptyMap()
    val map = mutableMapOf<String, String>()
    val lines = res.getOrNull()?.lines() ?: emptyList()
    for (line in lines) {
      val clean = line.removePrefix("(bootloader)").trim()
      if (clean.contains(":")) {
        val key = clean.substringBefore(":").trim()
        val value = clean.substringAfter(":").trim()
        if (key.isNotEmpty() && key != "all") {
          map[key] = value
        }
      }
    }
    return map
  }
}
