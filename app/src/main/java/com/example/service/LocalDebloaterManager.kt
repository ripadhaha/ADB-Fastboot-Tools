package com.example.service

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.model.AppPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.io.InputStream
import java.io.OutputStream

enum class ShizukuStatus(val title: String, val isOperable: Boolean) {
  ACTIVE("Shizuku Aktif & Diizinkan", true),
  NEED_PERMISSION("Izin Shizuku Diperlukan", false),
  NOT_RUNNING("Layanan Shizuku Belum Aktif", false),
  NOT_INSTALLED("Aplikasi Shizuku Belum Terpasang", false),
  ROOT_FALLBACK("Root Superuser Aktif", true)
}

data class ShizukuDiagnosticReport(
  val status: ShizukuStatus,
  val isInstalled: Boolean,
  val isBinderAlive: Boolean,
  val version: Int = -1,
  val uid: Int = -1,
  val seLinuxContext: String? = null,
  val permissionGranted: Boolean = false,
  val isRootAvailable: Boolean = false,
  val lastCheckedMs: Long = System.currentTimeMillis()
)

/**
 * Manages local debloating on the current device using Shizuku API
 * or Root fallback without requiring a secondary phone or USB host cable.
 */
class LocalDebloaterManager(private val context: Context) {
  companion object {
    private const val TAG = "LocalDebloaterManager"
    const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
  }

  private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
  val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

  private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
    checkShizukuStatus()
  }

  private val binderDeadListener = Shizuku.OnBinderDeadListener {
    checkShizukuStatus()
  }

  private val requestPermissionResultListener =
    Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
      if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
        checkShizukuStatus()
      }
    }

  init {
    try {
      Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
      Shizuku.addBinderDeadListener(binderDeadListener)
      Shizuku.addRequestPermissionResultListener(requestPermissionResultListener)
    } catch (e: Exception) {
      Log.w(TAG, "Shizuku initialization exception: ${e.message}")
    }
    checkShizukuStatus()
  }

  fun unregister() {
    try {
      Shizuku.removeBinderReceivedListener(binderReceivedListener)
      Shizuku.removeBinderDeadListener(binderDeadListener)
      Shizuku.removeRequestPermissionResultListener(requestPermissionResultListener)
    } catch (_: Exception) {}
  }

  fun checkShizukuStatus(): ShizukuStatus {
    // 1. Check if Shizuku IPC binder is responding first!
    // If binder responds, Shizuku is 100% installed and running.
    val isRunning = try {
      Shizuku.pingBinder()
    } catch (_: Exception) {
      false
    }

    if (isRunning) {
      // Primary: Check Shizuku.checkSelfPermission() directly (Standard on v11+)
      var hasPermission = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
      } catch (_: Exception) {
        false
      }

      // Secondary: Check legacy/system permission
      if (!hasPermission) {
        try {
          hasPermission = context.checkSelfPermission("moe.shizuku.manager.permission.API_V23") == PackageManager.PERMISSION_GRANTED ||
              context.checkSelfPermission("moe.shizuku.manager.permission.API") == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {}
      }

      // Tertiary: Test direct IPC process execution to bypass false-negatives when user toggled permission in Shizuku app
      if (!hasPermission) {
        try {
          val testProc = createShizukuProcess(arrayOf("echo", "1"))
          val exit = testProc.waitFor()
          if (exit == 0) {
            hasPermission = true
          }
        } catch (_: Exception) {}
      }

      val finalStatus = if (hasPermission) {
        ShizukuStatus.ACTIVE
      } else {
        ShizukuStatus.NEED_PERMISSION
      }

      _status.value = finalStatus
      return finalStatus
    }

    // 2. If binder is not responding, check if Shizuku application is installed
    val pm = context.packageManager
    val isInstalled = try {
      pm.getPackageInfo("moe.shizuku.privileged.api", 0)
      true
    } catch (_: Exception) {
      try {
        pm.getLaunchIntentForPackage("moe.shizuku.privileged.api") != null ||
            pm.resolveContentProvider("moe.shizuku.privileged.api.provider", 0) != null
      } catch (_: Exception) {
        false
      }
    }

    if (isInstalled) {
      // Shizuku is installed! Paired via wireless debugging, but service has not been started yet
      _status.value = ShizukuStatus.NOT_RUNNING
      return ShizukuStatus.NOT_RUNNING
    }

    if (isRootAvailable()) {
      _status.value = ShizukuStatus.ROOT_FALLBACK
      return ShizukuStatus.ROOT_FALLBACK
    }

    _status.value = ShizukuStatus.NOT_INSTALLED
    return ShizukuStatus.NOT_INSTALLED
  }

  fun requestShizukuPermission() {
    try {
      if (Shizuku.pingBinder()) {
        Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
      } else {
        openShizukuApp()
      }
    } catch (e: Exception) {
      Log.e(TAG, "Error requesting Shizuku permission: ${e.message}")
      openShizukuApp()
    }
  }

  fun openShizukuApp(): Boolean {
    val launchIntent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
    return if (launchIntent != null) {
      launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(launchIntent)
      true
    } else {
      try {
        val storeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api"))
        storeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(storeIntent)
        true
      } catch (_: Exception) {
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app"))
        webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(webIntent)
        false
      }
    }
  }

  fun getDiagnosticReport(): ShizukuDiagnosticReport {
    val isAlive = try {
      Shizuku.pingBinder()
    } catch (_: Exception) {
      false
    }

    val pm = context.packageManager
    val isInstalled = if (isAlive) true else try {
      pm.getPackageInfo("moe.shizuku.privileged.api", 0)
      true
    } catch (_: Exception) {
      try {
        pm.getLaunchIntentForPackage("moe.shizuku.privileged.api") != null
      } catch (_: Exception) {
        false
      }
    }

    val version = try {
      if (isAlive) Shizuku.getVersion() else -1
    } catch (_: Exception) {
      -1
    }

    val uid = try {
      if (isAlive) Shizuku.getUid() else -1
    } catch (_: Exception) {
      -1
    }

    val seLinux = try {
      if (isAlive) Shizuku.getSELinuxContext() else null
    } catch (_: Exception) {
      null
    }

    val st = checkShizukuStatus()
    val hasPerm = if (st == ShizukuStatus.ACTIVE) {
      true
    } else {
      try {
        if (isAlive) {
          (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) ||
              context.checkSelfPermission("moe.shizuku.manager.permission.API_V23") == PackageManager.PERMISSION_GRANTED ||
              context.checkSelfPermission("moe.shizuku.manager.permission.API") == PackageManager.PERMISSION_GRANTED
        } else false
      } catch (_: Exception) {
        false
      }
    }

    val root = isRootAvailable()

    return ShizukuDiagnosticReport(
      status = st,
      isInstalled = isInstalled,
      isBinderAlive = isAlive,
      version = version,
      uid = uid,
      seLinuxContext = seLinux,
      permissionGranted = hasPerm,
      isRootAvailable = root,
      lastCheckedMs = System.currentTimeMillis()
    )
  }

  suspend fun runDiagnosticPing(): Result<String> {
    return executeCommand("id; echo \"DEVICE_MODEL=\$(getprop ro.product.model)\"; echo \"BUILD_RELEASE=\$(getprop ro.build.version.release)\"")
  }

  fun isRootAvailable(): Boolean {
    return try {
      val p = Runtime.getRuntime().exec(arrayOf("which", "su"))
      p.waitFor() == 0
    } catch (_: Exception) {
      false
    }
  }

  fun createShizukuProcess(cmd: Array<String>): Process {
    return try {
      val method = Shizuku::class.java.getMethod(
        "newProcess",
        Array<String>::class.java,
        Array<String>::class.java,
        String::class.java
      )
      method.isAccessible = true
      method.invoke(null, cmd, null, null) as Process
    } catch (_: NoSuchMethodException) {
      val method = Shizuku::class.java.getDeclaredMethod(
        "newProcess",
        Array<String>::class.java,
        Array<String>::class.java,
        String::class.java
      )
      method.isAccessible = true
      method.invoke(null, cmd, null, null) as Process
    }
  }

  suspend fun streamReadFile(remotePath: String, output: OutputStream, onProgress: (Long) -> Unit): Result<Long> = withContext(Dispatchers.IO) {
    try {
      val process = createShizukuProcess(arrayOf("sh", "-c", "cat \"$remotePath\""))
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
        return@withContext Result.failure(Exception(err.ifBlank { "Gagal membaca berkas via Shizuku (exit $exit)" }))
      }
      Result.success(total)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun streamWriteFile(input: InputStream, targetPath: String, totalBytes: Long, onProgress: (Long, Long) -> Unit): Result<Long> = withContext(Dispatchers.IO) {
    try {
      val parent = targetPath.substringBeforeLast("/").ifBlank { "/" }
      try {
        createShizukuProcess(arrayOf("sh", "-c", "mkdir -p \"$parent\"")).waitFor()
      } catch (_: Exception) {}

      val process = createShizukuProcess(arrayOf("sh", "-c", "cat > \"$targetPath\" && chmod 664 \"$targetPath\""))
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
        return@withContext Result.failure(Exception(err.ifBlank { "Gagal menulis berkas via Shizuku (exit $exit)" }))
      }
      Result.success(sent)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun executeCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
    checkShizukuStatus()

    if (_status.value == ShizukuStatus.ACTIVE) {
      try {
        val process = createShizukuProcess(arrayOf("sh", "-c", command))
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()

        val fullOutput = (output + "\n" + error).trim()
        if (exitCode == 0 || fullOutput.contains("Success", ignoreCase = true)) {
          Result.success(fullOutput.ifBlank { "OKAY [Exit code 0]" })
        } else {
          Result.failure(Exception(fullOutput.ifBlank { "Exit code $exitCode" }))
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    } else if (isRootAvailable()) {
      try {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()

        val fullOutput = (output + "\n" + error).trim()
        if (exitCode == 0 || fullOutput.contains("Success", ignoreCase = true)) {
          Result.success(fullOutput.ifBlank { "OKAY [Root exit 0]" })
        } else {
          Result.failure(Exception(fullOutput.ifBlank { "Exit code $exitCode" }))
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    } else {
      Result.failure(
        Exception(
          "Izin Shizuku atau Root diperlukan untuk debloat lokal di HP ini. Silakan buka Shizuku dan berikan izin."
        )
      )
    }
  }

  suspend fun getInstalledPackages(): List<AppPackage> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val packages = try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        pm.getInstalledPackages(0)
      }
    } catch (_: Exception) {
      emptyList()
    }

    val disabledSet = mutableSetOf<String>()
    val cmdRes = executeCommand("pm list packages -d")
    if (cmdRes.isSuccess) {
      cmdRes.getOrNull()?.lines()?.forEach { line ->
        val pkg = line.removePrefix("package:").trim()
        if (pkg.isNotBlank()) disabledSet.add(pkg)
      }
    }

    val result = packages.mapNotNull { pkgInfo ->
      val pkgName = pkgInfo.packageName ?: return@mapNotNull null
      val appInfo = pkgInfo.applicationInfo
      val isSystem = if (appInfo != null) {
        (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
      } else false

      val label = try {
        appInfo?.loadLabel(pm)?.toString() ?: pkgName
      } catch (_: Exception) {
        pkgName
      }

      val isEnabled = if (disabledSet.contains(pkgName)) {
        false
      } else {
        appInfo?.enabled ?: true
      }

      val version = pkgInfo.versionName ?: "1.0"

      AppPackage(
        packageName = pkgName,
        appName = label,
        isSystemApp = isSystem,
        isEnabled = isEnabled,
        versionName = version
      )
    }

    result.sortedWith(compareByDescending<AppPackage> { it.isSystemApp }.thenBy { it.appName })
  }

  suspend fun uninstallPackage(packageName: String): Result<String> {
    val res = executeCommand("pm uninstall -k --user 0 $packageName")
    return if (res.isSuccess) {
      Result.success("Aplikasi $packageName berhasil di-debloat (uninstalled for User 0)")
    } else {
      res
    }
  }

  suspend fun clearPackageData(packageName: String): Result<String> {
    val res = executeCommand("pm clear $packageName")
    return if (res.isSuccess) {
      Result.success("Data aplikasi $packageName berhasil dibersihkan")
    } else {
      res
    }
  }

  suspend fun disablePackage(packageName: String): Result<String> {
    return executeCommand("pm disable-user --user 0 $packageName")
  }

  suspend fun freezePackage(packageName: String): Result<String> {
    executeCommand("am force-stop $packageName")
    val suspendRes = executeCommand("pm suspend --user 0 $packageName")
    return if (suspendRes.isSuccess) {
      suspendRes
    } else {
      executeCommand("pm disable-user --user 0 $packageName")
    }
  }

  suspend fun enablePackage(packageName: String): Result<String> {
    executeCommand("pm unsuspend --user 0 $packageName")
    executeCommand("pm enable $packageName")
    return executeCommand("cmd package install-existing $packageName")
  }

  suspend fun restorePackage(packageName: String): Result<String> {
    return executeCommand("cmd package install-existing $packageName")
  }

  suspend fun installApkStream(
    inputStream: InputStream,
    fileSizeBytes: Long
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      // Write to app cache temporarily
      val tempApk = File(context.cacheDir, "temp_local_install.apk")
      tempApk.outputStream().use { out ->
        inputStream.copyTo(out)
      }

      val apkPath = tempApk.absolutePath
      val cmd = "pm install -r \"$apkPath\""
      val res = executeCommand(cmd)
      tempApk.delete()
      res
    } catch (e: Exception) {
      Result.failure(e)
    }
  }
}
