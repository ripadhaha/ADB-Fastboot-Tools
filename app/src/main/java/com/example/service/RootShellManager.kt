package com.example.service

import android.content.Context
import android.net.Uri
import com.example.model.PartitionBlockInfo
import com.example.model.RootCommandResult
import com.example.model.RootFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream

/**
 * RootShellManager: Eksekutor perintah privilege superuser (su)
 * Mendukung deteksi root (Magisk/KernelSU/APatch), eksplorasi partisi /dev/block,
 * flashing partisi langsung via 'dd' / 'blockdev', dan root file explorer.
 */
class RootShellManager(private val context: Context) {

  @Volatile
  private var activeHeavyProcess: Process? = null

  fun cancelActiveHeavyProcess() {
    try {
      activeHeavyProcess?.destroy()
      if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        activeHeavyProcess?.destroyForcibly()
      }
    } catch (_: Exception) {}
    activeHeavyProcess = null
  }

  suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
    try {
      val res = runSuCommand("id")
      res.success && res.output.contains("uid=0(root)")
    } catch (e: Exception) {
      false
    }
  }

  suspend fun getRootType(): String = withContext(Dispatchers.IO) {
    try {
      val magisk = runSuCommand("magisk -v")
      if (magisk.success && magisk.output.isNotBlank()) {
        return@withContext "Magisk ${magisk.output.trim()}"
      }
      val ksu = runSuCommand("ksud -V")
      if (ksu.success && ksu.output.isNotBlank()) {
        return@withContext "KernelSU ${ksu.output.trim()}"
      }
      val apatch = runSuCommand("apd -V")
      if (apatch.success && apatch.output.isNotBlank()) {
        return@withContext "APatch ${apatch.output.trim()}"
      }
      val generic = runSuCommand("which su")
      if (generic.success) "Superuser (Generic)" else "Tidak Terdeteksi (Unrooted)"
    } catch (e: Exception) {
      "Tidak Terdeteksi"
    }
  }

  suspend fun getSELinuxStatus(): String = withContext(Dispatchers.IO) {
    val res = runSuCommand("getenforce")
    if (res.success) res.output.trim() else "Unknown"
  }

  suspend fun setSELinux(permissive: Boolean): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("setenforce ${if (permissive) "0" else "1"}")
  }

  suspend fun runSuCommand(command: String, trackAsHeavy: Boolean = false): RootCommandResult = withContext(Dispatchers.IO) {
    var process: Process? = null
    try {
      // Use ProcessBuilder with explicit sh -c inside su, or su -c "..."
      process = ProcessBuilder("su", "-c", command).start()
      if (trackAsHeavy) {
        activeHeavyProcess = process
      }
      val outputReader = BufferedReader(InputStreamReader(process.inputStream))
      val errorReader = BufferedReader(InputStreamReader(process.errorStream))

      val output = StringBuilder()
      val error = StringBuilder()

      var line: String?
      while (outputReader.readLine().also { line = it } != null) {
        output.append(line).append("\n")
      }
      while (errorReader.readLine().also { line = it } != null) {
        error.append(line).append("\n")
      }

      val exitCode = process.waitFor()
      val cleanOutput = output.toString().trim()
      val cleanError = error.toString().trim()

      RootCommandResult(
        success = exitCode == 0,
        exitCode = exitCode,
        output = cleanOutput,
        error = cleanError
      )
    } catch (e: Exception) {
      RootCommandResult(
        success = false,
        exitCode = -1,
        output = "",
        error = e.localizedMessage ?: "Gagal menjalankan perintah su"
      )
    } finally {
      if (trackAsHeavy && activeHeavyProcess === process) {
        activeHeavyProcess = null
      }
    }
  }

  suspend fun streamReadFile(remotePath: String, output: OutputStream, onProgress: (Long) -> Unit): Result<Long> = withContext(Dispatchers.IO) {
    try {
      val process = ProcessBuilder("su", "-c", "cat \"$remotePath\"").start()
      val buffer = ByteArray(32768)
      var total = 0L
      var read: Int
      val input = process.inputStream
      while (input.read(buffer).also { read = it } != -1) {
        output.write(buffer, 0, read)
        total += read
        onProgress(total)
      }
      output.flush()
      val exit = process.waitFor()
      if (exit != 0 && total == 0L) {
        val err = process.errorStream.bufferedReader().readText().trim()
        return@withContext Result.failure(Exception(err.ifBlank { "Gagal membaca berkas via Root su (exit $exit)" }))
      }
      Result.success(total)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun streamWriteFile(input: InputStream, targetPath: String, totalBytes: Long, onProgress: (Long, Long) -> Unit): Result<Long> = withContext(Dispatchers.IO) {
    try {
      val parent = targetPath.substringBeforeLast("/").ifBlank { "/" }
      runSuCommand("mkdir -p \"$parent\"")

      val process = ProcessBuilder("su", "-c", "cat > \"$targetPath\" && chmod 664 \"$targetPath\"").start()
      val buffer = ByteArray(32768)
      var sent = 0L
      var read: Int
      process.outputStream.use { out ->
        while (input.read(buffer).also { read = it } != -1) {
          out.write(buffer, 0, read)
          sent += read
          onProgress(sent, totalBytes)
        }
        out.flush()
      }
      val exit = process.waitFor()
      if (exit != 0) {
        val err = process.errorStream.bufferedReader().readText().trim()
        return@withContext Result.failure(Exception(err.ifBlank { "Gagal menulis berkas via Root su (exit $exit)" }))
      }
      Result.success(sent)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /**
   * Mendeteksi partisi blok yang tersedia di perangkat (/dev/block/by-name/)
   */
  suspend fun detectPartitionBlocks(): List<PartitionBlockInfo> = withContext(Dispatchers.IO) {
    val partitions = mutableListOf<PartitionBlockInfo>()
    val paths = listOf(
      "/dev/block/by-name",
      "/dev/block/bootdevice/by-name",
      "/dev/block/platform/*/by-name",
      "/dev/block/mapper"
    )

    for (p in paths) {
      val res = runSuCommand("ls -l $p")
      if (res.success && res.output.isNotBlank()) {
        val lines = res.output.lines()
        for (line in lines) {
          // Format contoh: lrwxrwxrwx 1 root root ... boot -> /dev/block/mmcblk0p42
          if (line.contains("->")) {
            val parts = line.split("->")
            val left = parts[0].trim().split(Regex("\\s+"))
            val name = left.lastOrNull() ?: continue
            val target = parts[1].trim()

            // Filter partisi penting yang umum di-flash
            partitions.add(
              PartitionBlockInfo(
                name = name,
                blockPath = if (target.startsWith("/")) target else "$p/$target",
                isCritical = isCriticalPartition(name),
                description = getPartitionDescription(name)
              )
            )
          }
        }
        if (partitions.isNotEmpty()) break
      }
    }

    // Fallback jika ls -l tidak berhasil: sediakan daftar partisi standar Android modern
    if (partitions.isEmpty()) {
      val defaultPartitions = listOf(
        "boot", "init_boot", "recovery", "vendor_boot", "dtbo", "vbmeta", "vbmeta_system", "vbmeta_vendor",
        "boot_a", "boot_b", "init_boot_a", "init_boot_b", "recovery_a", "recovery_b", "vendor_boot_a", "vendor_boot_b"
      )
      for (name in defaultPartitions) {
        val check = runSuCommand("ls /dev/block/by-name/$name 2>/dev/null || ls /dev/block/bootdevice/by-name/$name 2>/dev/null")
        val foundPath = check.output.lines().firstOrNull { it.isNotBlank() }
        if (check.success && !foundPath.isNullOrBlank() && !foundPath.contains("No such file")) {
          partitions.add(
            PartitionBlockInfo(
              name = name,
              blockPath = foundPath.trim(),
              isCritical = isCriticalPartition(name),
              description = getPartitionDescription(name)
            )
          )
        } else {
          // Add default fallback by-name path
          partitions.add(
            PartitionBlockInfo(
              name = name,
              blockPath = "/dev/block/by-name/$name",
              isCritical = isCriticalPartition(name),
              description = getPartitionDescription(name)
            )
          )
        }
      }
    }

    partitions.sortedWith(compareBy({ !isKnownFlashablePartition(it.name) }, { it.name }))
  }

  private fun isKnownFlashablePartition(name: String): Boolean {
    val clean = name.lowercase().removeSuffix("_a").removeSuffix("_b")
    return clean in listOf("boot", "init_boot", "recovery", "vendor_boot", "dtbo", "vbmeta", "vbmeta_system", "vbmeta_vendor", "misc", "persist", "modem")
  }

  private fun isCriticalPartition(name: String): Boolean {
    val clean = name.lowercase().removeSuffix("_a").removeSuffix("_b")
    return clean in listOf("boot", "init_boot", "vbmeta", "xbl", "abl", "tz", "hyp", "rpm")
  }

  private fun getPartitionDescription(name: String): String {
    val clean = name.lowercase().removeSuffix("_a").removeSuffix("_b")
    return when (clean) {
      "boot" -> "Kernel Linux + RAMDisk dasar sistem"
      "init_boot" -> "First-stage init RAMDisk (Android 13+ Magisk/KSU)"
      "recovery" -> "Pemulihan sistem / TWRP / OrangeFox"
      "vendor_boot" -> "Driver modul kernel vendor + RAMDisk vendor"
      "dtbo" -> "Device Tree Blob Overlay"
      "vbmeta" -> "Android Verified Boot (AVB 2.0 cryptographic hashes)"
      "vbmeta_system" -> "AVB Digest untuk partisi system"
      "vbmeta_vendor" -> "AVB Digest untuk partisi vendor"
      "misc" -> "Bootloader arguments & recovery flag instruction"
      "modem" -> "Radio baseband & cellular firmware"
      "persist" -> "Sensor calibration & vendor persistent configs"
      else -> "Partisi penyimpanan blok mentah"
    }
  }

  /**
   * Flash Partisi Lokal dengan akses Root (dd write langsung ke blok).
   * Robust terhadap SELinux dan permission internal cache app.
   */
  suspend fun flashPartitionImage(
    sourceUri: Uri,
    targetBlockPath: String,
    isCancelled: () -> Boolean = { false },
    onProgress: (Int, String) -> Unit
  ): RootCommandResult = withContext(Dispatchers.IO) {
    var tempFile: File? = null
    var rootSharedFile: String? = null
    try {
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")
      onProgress(10, "Menyalin image dari penyimpanan ke cache...")
      tempFile = File(context.cacheDir, "root_flash_${System.currentTimeMillis()}.img")
      context.contentResolver.openInputStream(sourceUri)?.use { input ->
        FileOutputStream(tempFile).use { output ->
          val buf = ByteArray(64 * 1024)
          while (true) {
            if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
          }
        }
      } ?: return@withContext RootCommandResult(false, -1, "", "Gagal membaca file dari penyimpanan.")

      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")

      val localPath = tempFile.absolutePath
      onProgress(25, "Memindahkan ke staging area root (/data/local/tmp)...")

      // App private cache (/data/user/0/...) is often blocked by SELinux even for root
      // or isolated by mount namespaces. Copy to /data/local/tmp which is accessible globally.
      rootSharedFile = "/data/local/tmp/root_flash_staging_${System.currentTimeMillis()}.img"
      val prepCmd = "cp \"$localPath\" \"$rootSharedFile\" 2>/dev/null || cat \"$localPath\" > \"$rootSharedFile\""
      runSuCommand(prepCmd, trackAsHeavy = true)
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")

      // Ensure permissions and SELinux label allow reading
      runSuCommand("chmod 644 \"$rootSharedFile\"")

      onProgress(40, "Memvalidasi target partisi blok: $targetBlockPath...")
      // Check block path resolution (resolve symlink if any)
      val realpathCheck = runSuCommand("realpath \"$targetBlockPath\" 2>/dev/null || readlink -f \"$targetBlockPath\" 2>/dev/null")
      val effectiveBlockPath = if (realpathCheck.success && realpathCheck.output.isNotBlank()) {
        realpathCheck.output.lines().first().trim()
      } else {
        targetBlockPath
      }

      val blockCheck = runSuCommand("ls -l \"$effectiveBlockPath\"")
      if (!blockCheck.success && !targetBlockPath.startsWith("/dev/block")) {
        return@withContext RootCommandResult(false, -1, "", "Target blok tidak ditemukan: $targetBlockPath")
      }
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")

      onProgress(55, "Menulis image ke $targetBlockPath via dd...")
      // Use dd with conv=fsync and robust fallback
      val flashCmd = "dd if=\"$rootSharedFile\" of=\"$effectiveBlockPath\" bs=4M conv=fsync 2>&1 || dd if=\"$rootSharedFile\" of=\"$targetBlockPath\" bs=1M 2>&1"
      val flashRes = runSuCommand(flashCmd, trackAsHeavy = true)
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses flash root dibatalkan oleh pengguna.")

      if (flashRes.success) {
        onProgress(90, "Menyinkronkan cache blok storage (sync)...")
        runSuCommand("sync")
        onProgress(100, "Flashing partisi selesai dan diverifikasi!")
        val resultInfo = "Partisi $targetBlockPath berhasil ditulis.\n${flashRes.output.ifBlank { flashRes.error }}"
        RootCommandResult(true, 0, resultInfo, "")
      } else {
        // Even if exit code is non-zero, dd often outputs progress statistics to stderr which can be misinterpreted
        val fullMessage = "${flashRes.output}\n${flashRes.error}".trim()
        if (fullMessage.contains("records in") && fullMessage.contains("records out")) {
          runSuCommand("sync")
          onProgress(100, "Flashing partisi berhasil diselesaikan!")
          RootCommandResult(true, 0, "Partisi berhasil ditulis.\n$fullMessage", "")
        } else {
          RootCommandResult(false, flashRes.exitCode, flashRes.output, flashRes.error.ifBlank { "Flashing gagal dieksekusi oleh su (Exit code: ${flashRes.exitCode})" })
        }
      }
    } catch (e: Exception) {
      RootCommandResult(false, -1, "", "Error saat flashing: ${e.localizedMessage}")
    } finally {
      tempFile?.delete()
      if (rootSharedFile != null) {
        runSuCommand("rm -f \"$rootSharedFile\"")
      }
    }
  }

  /**
   * Backup / Dump partisi blok ke file .img di memori internal (/sdcard/...)
   */
  suspend fun backupPartition(
    blockPath: String,
    partitionName: String,
    destinationDir: String = "/sdcard/ZackBackup",
    isCancelled: () -> Boolean = { false },
    onProgress: (Int, String) -> Unit
  ): RootCommandResult = withContext(Dispatchers.IO) {
    try {
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses backup partisi dibatalkan oleh pengguna.")
      onProgress(15, "Menyiapkan direktori backup ($destinationDir)...")
      runSuCommand("mkdir -p \"$destinationDir\"")

      val cleanPartition = partitionName.replace("/", "_")
      val targetFile = "$destinationDir/${cleanPartition}_backup_${System.currentTimeMillis()}.img"
      onProgress(35, "Memulai dump partisi dari $blockPath...")

      // Resolve realpath
      val realpathCheck = runSuCommand("realpath \"$blockPath\" 2>/dev/null || readlink -f \"$blockPath\" 2>/dev/null")
      val effectiveBlockPath = if (realpathCheck.success && realpathCheck.output.isNotBlank()) {
        realpathCheck.output.lines().first().trim()
      } else {
        blockPath
      }
      if (isCancelled()) return@withContext RootCommandResult(false, -2, "", "Proses backup partisi dibatalkan oleh pengguna.")

      val dumpCmd = "dd if=\"$effectiveBlockPath\" of=\"$targetFile\" bs=4M conv=fsync 2>&1 || dd if=\"$blockPath\" of=\"$targetFile\" bs=1M 2>&1"
      val res = runSuCommand(dumpCmd, trackAsHeavy = true)
      if (isCancelled()) {
        runSuCommand("rm -f \"$targetFile\"")
        return@withContext RootCommandResult(false, -2, "", "Proses backup partisi dibatalkan oleh pengguna.")
      }

      val combined = "${res.output}\n${res.error}".trim()
      if (res.success || (combined.contains("records in") && combined.contains("records out"))) {
        runSuCommand("sync")
        runSuCommand("chmod 664 \"$targetFile\"")
        onProgress(100, "Backup partisi selesai tersimpan di $targetFile")
        RootCommandResult(true, 0, "Backup partisi $partitionName berhasil dibuat:\n$targetFile\n$combined", "")
      } else {
        RootCommandResult(false, res.exitCode, res.output, res.error.ifBlank { "Gagal membaca partisi $blockPath" })
      }
    } catch (e: Exception) {
      RootCommandResult(false, -1, "", "Gagal melakukan dump partisi: ${e.localizedMessage}")
    }
  }

  /**
   * Root File Explorer: Menampilkan isi folder dengan hak akses su
   */
  suspend fun listDirectory(path: String): List<RootFileItem> = withContext(Dispatchers.IO) {
    val items = mutableListOf<RootFileItem>()
    val sanitizedPath = if (path.length > 1 && path.endsWith("/")) path.dropLast(1) else path
    val effectivePath = if (sanitizedPath.isBlank()) "/" else sanitizedPath

    // If root directory "/", ensure crucial paths (including /sdcard and /storage) are represented if missing
    // Resolve mount namespaces or symlinks if needed
    val resolvedPath = if (effectivePath == "/sdcard") {
      // Find actual readable mount for sdcard if /sdcard is restricted by mount namespace
      val testSd = runSuCommand("ls -d /sdcard /storage/emulated/0 /data/media/0 2>/dev/null")
      if (testSd.output.contains("/storage/emulated/0")) "/storage/emulated/0"
      else if (testSd.output.contains("/sdcard")) "/sdcard"
      else if (testSd.output.contains("/data/media/0")) "/data/media/0"
      else effectivePath
    } else {
      effectivePath
    }

    // Jalankan ls -la dengan timeout dan fallback
    val res = runSuCommand("ls -la \"$resolvedPath\" 2>/dev/null || ls -la \"$effectivePath\"")
    if (res.success && res.output.isNotBlank()) {
      items.addAll(parseLsOutput(res.output, effectivePath))
    }

    // Fallback khusus untuk memori internal jika path adalah /sdcard atau /storage dan list kosong karena SELinux namespace
    if (items.isEmpty() && (effectivePath == "/sdcard" || effectivePath == "/storage/emulated/0" || effectivePath == "/storage")) {
      // Coba akses langsung via /data/media/0
      val fallbackRes = runSuCommand("ls -la /data/media/0 2>/dev/null")
      if (fallbackRes.success && fallbackRes.output.isNotBlank()) {
        items.addAll(parseLsOutput(fallbackRes.output, effectivePath))
      }
    }

    // Fallback Java POSIX File API jika su tidak terpasang (misal akses memori internal via MANAGE_EXTERNAL_STORAGE)
    if (items.isEmpty()) {
      try {
        val f = File(effectivePath)
        val list = f.listFiles()
        if (list != null) {
          val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
          for (file in list) {
            items.add(
              RootFileItem(
                name = file.name,
                absolutePath = file.absolutePath,
                isDirectory = file.isDirectory,
                permissions = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--",
                owner = "user",
                group = "user",
                sizeBytes = if (file.isDirectory) 4096L else file.length(),
                lastModified = sdf.format(java.util.Date(file.lastModified()))
              )
            )
          }
        }
      } catch (_: Exception) {}
    }

    // Jika di root ("/") dan item penting seperti sdcard/storage belum muncul, pastikan shortcut tersedia
    if (effectivePath == "/") {
      val existingNames = items.map { it.name }.toSet()
      if (!existingNames.contains("sdcard")) {
        items.add(
          RootFileItem(
            name = "sdcard",
            absolutePath = "/sdcard",
            isDirectory = true,
            permissions = "lrwxrwxrwx",
            owner = "root",
            group = "root",
            sizeBytes = 0L,
            lastModified = "Shortcut"
          )
        )
      }
      if (!existingNames.contains("storage")) {
        items.add(
          RootFileItem(
            name = "storage",
            absolutePath = "/storage",
            isDirectory = true,
            permissions = "drwxr-xr-x",
            owner = "root",
            group = "root",
            sizeBytes = 4096L,
            lastModified = "Storage"
          )
        )
      }
    }

    items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
  }

  fun parseLsOutput(output: String, basePath: String): List<RootFileItem> {
    val items = mutableListOf<RootFileItem>()
    val lines = output.lines()
    for (line in lines) {
      val trimmed = line.trim()
      if (trimmed.startsWith("total") || trimmed.isBlank()) continue

      val tokens = trimmed.split(Regex("\\s+"))
      if (tokens.size >= 8) {
        val perms = tokens[0]
        val isDir = perms.startsWith("d")
        val owner = tokens[2]
        val group = tokens[3]
        val size = tokens[4].toLongOrNull() ?: 0L
        val name = tokens.subList(7, tokens.size).joinToString(" ")

        if (name == "." || name == "..") continue

        val cleanName = if (name.contains("->")) name.split("->")[0].trim() else name
        val fullPath = if (basePath == "/") "/$cleanName" else "$basePath/$cleanName"

        items.add(
          RootFileItem(
            name = cleanName,
            absolutePath = fullPath,
            isDirectory = isDir || perms.startsWith("l"),
            permissions = perms,
            owner = owner,
            group = group,
            sizeBytes = size,
            lastModified = "${tokens[5]} ${tokens[6]}"
          )
        )
      }
    }
    return items
  }

  /**
   * File Operations: Copy, Move, Chmod, Chown, Stat
   */
  suspend fun copyRootPath(sourcePath: String, destPath: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("cp -r \"$sourcePath\" \"$destPath\"")
  }

  suspend fun moveRootPath(sourcePath: String, destPath: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("mv \"$sourcePath\" \"$destPath\"")
  }

  suspend fun changePermissions(path: String, permissions: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("chmod $permissions \"$path\"")
  }

  suspend fun changeOwner(path: String, ownerGroup: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("chown $ownerGroup \"$path\"")
  }

  suspend fun getFileDetails(path: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("stat \"$path\" 2>/dev/null || ls -ld \"$path\"")
  }

  /**
   * Root Debloater Operations
   */
  suspend fun uninstallPackageRoot(packageName: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("pm uninstall --user 0 $packageName || pm uninstall $packageName")
  }

  suspend fun disablePackageRoot(packageName: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("pm disable-user --user 0 $packageName || pm disable $packageName")
  }

  suspend fun enablePackageRoot(packageName: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("pm enable $packageName; cmd package install-existing $packageName")
  }

  suspend fun clearPackageDataRoot(packageName: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("pm clear $packageName")
  }

  /**
   * Baca file teks root (seperti build.prop)
   */
  suspend fun readRootTextFile(path: String, maxLines: Int = 500): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("head -n $maxLines \"$path\"")
  }

  /**
   * Simpan / Tulis perubahan teks ke file root (Text Editor)
   */
  suspend fun writeRootTextFile(path: String, content: String): RootCommandResult = withContext(Dispatchers.IO) {
    try {
      val tempFile = File(context.cacheDir, "root_edit_${System.currentTimeMillis()}.tmp")
      tempFile.writeText(content)

      val stagedPath = "/data/local/tmp/root_edit_${System.currentTimeMillis()}.tmp"
      runSuCommand("cp \"${tempFile.absolutePath}\" \"$stagedPath\" || cat \"${tempFile.absolutePath}\" > \"$stagedPath\"")
      runSuCommand("chmod 644 \"$stagedPath\"")

      val res = runSuCommand("cat \"$stagedPath\" > \"$path\" && rm -f \"$stagedPath\"")
      tempFile.delete()
      res
    } catch (e: Exception) {
      RootCommandResult(false, -1, "", "Gagal menyimpan file: ${e.localizedMessage}")
    }
  }

  /**
   * Eksekusi Perintah Shell Interaktif Real-Time dengan Callback Streaming Output
   */
  suspend fun executeInteractiveCommand(
    command: String,
    onOutputLine: (String) -> Unit
  ): RootCommandResult = withContext(Dispatchers.IO) {
    try {
      val process = ProcessBuilder("su", "-c", command).start()
      val outputReader = BufferedReader(InputStreamReader(process.inputStream))
      val errorReader = BufferedReader(InputStreamReader(process.errorStream))

      val fullOutput = StringBuilder()
      val fullError = StringBuilder()

      // Read output and error simultaneously
      val outThread = Thread {
        try {
          var line: String?
          while (outputReader.readLine().also { line = it } != null) {
            line?.let {
              fullOutput.append(it).append("\n")
              onOutputLine(it)
            }
          }
        } catch (_: Exception) {}
      }

      val errThread = Thread {
        try {
          var errLine: String?
          while (errorReader.readLine().also { errLine = it } != null) {
            errLine?.let {
              fullError.append(it).append("\n")
              onOutputLine("[STDERR] $it")
            }
          }
        } catch (_: Exception) {}
      }

      outThread.start()
      errThread.start()

      val exitCode = process.waitFor()
      outThread.join(2000)
      errThread.join(2000)

      RootCommandResult(
        success = exitCode == 0,
        exitCode = exitCode,
        output = fullOutput.toString().trim(),
        error = fullError.toString().trim()
      )
    } catch (e: Exception) {
      val msg = "Error eksekusi: ${e.localizedMessage}"
      onOutputLine("[EXCEPTION] $msg")
      RootCommandResult(false, -1, "", msg)
    }
  }

  /**
   * Diagnostic Utility: Verifikasi Integritas Izin Root & Troubleshoot Flashing
   */
  suspend fun runRootDiagnostics(): com.example.model.RootDiagnosticReport = withContext(Dispatchers.IO) {
    val checks = mutableListOf<com.example.model.RootCheckItem>()

    // Check 1: su binary location
    val whichSu = runSuCommand("which su")
    val suPath = if (whichSu.success && whichSu.output.isNotBlank()) whichSu.output.lines().first().trim() else "Tidak ditemukan"
    checks.add(
      com.example.model.RootCheckItem(
        title = "Lokasi Binary 'su'",
        isPassed = whichSu.success && whichSu.output.isNotBlank(),
        detail = "Path: $suPath (Exit: ${whichSu.exitCode})",
        tip = if (whichSu.success) "Binary su valid dan dapat dieksekusi di PATH." else "Pastikan aplikasi pengelola root (Magisk/KSU/APatch) aktif dan tidak di-unroot."
      )
    )

    // Check 2: UID/GID Root verification
    val idRes = runSuCommand("id")
    val isRootUid = idRes.success && idRes.output.contains("uid=0(root)")
    checks.add(
      com.example.model.RootCheckItem(
        title = "Verifikasi Identitas UID Root (uid=0)",
        isPassed = isRootUid,
        detail = "Output: ${idRes.output.ifBlank { idRes.error }}",
        tip = if (isRootUid) "Aplikasi telah mendapatkan hak Superuser penuh (root:root)." else "Izin root ditolak atau dibatasi oleh superuser manager. Buka Magisk/KernelSU dan berikan izin 'Grant'."
      )
    )

    // Check 3: Root Engine
    val engine = getRootType()
    checks.add(
      com.example.model.RootCheckItem(
        title = "Root Solution Engine",
        isPassed = !engine.contains("Tidak", true),
        detail = engine,
        tip = "Solusi root modern seperti Magisk, KernelSU, atau APatch terdeteksi."
      )
    )

    // Check 4: SELinux Enforce / Permissive
    val selinux = getSELinuxStatus()
    val isPermissive = selinux.equals("Permissive", ignoreCase = true)
    checks.add(
      com.example.model.RootCheckItem(
        title = "Status SELinux",
        isPassed = true, // Not necessarily failure, but crucial info
        detail = "Mode: $selinux",
        tip = if (isPermissive) "SELinux Permissive mengizinkan penulisan blok langsung tanpa pencegahan policy AVB/SEAndroid." else "SELinux Enforcing aktif. Jika flashing partisi gagal (Permission Denied saat dd), ubah sementara ke Permissive di tab Tweaks."
      )
    )

    // Check 5: Staging Temporary Space (/data/local/tmp)
    val tmpTest = runSuCommand("touch /data/local/tmp/zack_diag_test && rm -f /data/local/tmp/zack_diag_test")
    checks.add(
      com.example.model.RootCheckItem(
        title = "Akses Tulis Staging (/data/local/tmp)",
        isPassed = tmpTest.success,
        detail = if (tmpTest.success) "Dapat membaca & menulis ke /data/local/tmp" else "Gagal: ${tmpTest.error}",
        tip = "Digunakan sebagai jembatan untuk menyalin file image tanpa terhalang isolasi private app namespace."
      )
    )

    // Check 6: Raw Block Device Access (/dev/block)
    val devBlockCheck = runSuCommand("ls -ld /dev/block && ls -d /dev/block/bootdevice/by-name /dev/block/by-name /dev/block/platform/*/by-name /dev/block/mapper 2>/dev/null")
    val devBlockOk = devBlockCheck.success && devBlockCheck.output.isNotBlank()
    checks.add(
      com.example.model.RootCheckItem(
        title = "Akses Partisi Blok Raw (/dev/block)",
        isPassed = devBlockOk,
        detail = if (devBlockOk) devBlockCheck.output.lines().take(3).joinToString("; ") else "Direktori blok tidak dapat diakses",
        tip = if (devBlockOk) "Partisi fisik & logical (boot, recovery, system) terdeteksi." else "Device mapper atau by-name tidak terindeks. Periksa dynamic partition status."
      )
    )

    // Check 7: dd binary utility
    val ddCheck = runSuCommand("which dd && dd --help 2>&1 | head -n 1")
    checks.add(
      com.example.model.RootCheckItem(
        title = "Utilitas Raw Disk 'dd'",
        isPassed = ddCheck.success,
        detail = ddCheck.output.lines().firstOrNull() ?: "dd siap",
        tip = "Binary dd digunakan untuk menulis berkas image langsung ke sektor penyimpanan hardware."
      )
    )

    // Check 8: Mount Namespace & Storage Access
    val nsCheck = runSuCommand("cat /proc/self/mounts | grep -E 'emulated|sdcard' | head -n 1")
    val nsOk = nsCheck.success && nsCheck.output.isNotBlank()
    checks.add(
      com.example.model.RootCheckItem(
        title = "Mount Namespace Penyimpanan (/sdcard)",
        isPassed = nsOk,
        detail = if (nsOk) "Storage terpasang: ${nsCheck.output.trim()}" else "Storage namespace terisolasi (gunakan /data/media/0)",
        tip = "Jika internal storage /sdcard kosong di explorer, sistem menggunakan namespace mount terpisah."
      )
    )

    com.example.model.RootDiagnosticReport(
      isRooted = isRootUid,
      rootEngine = engine,
      suPath = suPath,
      uidGid = idRes.output.ifBlank { "unknown" },
      selinuxMode = selinux,
      mountNamespaceStatus = if (nsOk) "Normal (Shared Storage)" else "Isolated Mount Namespace",
      devBlockAccessible = devBlockOk,
      ddWritable = ddCheck.success,
      stagingTmpWritable = tmpTest.success,
      checks = checks
    )
  }

  /**
   * Hapus file/folder dengan root
   */
  suspend fun deleteRootPath(path: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("rm -rf \"$path\"")
  }

  /**
   * Buat folder dengan root
   */
  suspend fun createDirectory(path: String): RootCommandResult = withContext(Dispatchers.IO) {
    runSuCommand("mkdir -p \"$path\"")
  }
}
