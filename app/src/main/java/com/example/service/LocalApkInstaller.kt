package com.example.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.io.File

/**
 * Installs single or split APK files onto THIS Android device using Android's official
 * [PackageInstaller] session API, with cooperative cancellation support.
 */
object LocalApkInstaller {

  private const val TAG = "LocalApkInstaller"
  private const val EXTRA_APP_LABEL = "extra_app_label"
  private const val EXTRA_STAGING_DIR = "extra_staging_dir"

  @Volatile
  var onInstallStatusCallback: ((success: Boolean, message: String) -> Unit)? = null

  fun canRequestPackageInstalls(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else {
      true
    }
  }

  fun openUnknownSourcesSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        val intent = Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}")
        ).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to open unknown app sources settings: ${e.message}")
      }
    }
  }

  /**
   * Streams one or more APK files into a [PackageInstaller.Session] and commits it,
   * triggering Android's native system install prompt for the user.
   */
  fun installApks(
    context: Context,
    apkFiles: List<File>,
    appLabel: String,
    stagingDir: File?,
    isCancelled: () -> Boolean = { false },
    onProgress: (Float) -> Unit = {}
  ): Result<String> {
    if (apkFiles.isEmpty()) {
      return Result.failure(Exception("Tidak ada berkas APK yang siap dipasang."))
    }
    if (!canRequestPackageInstalls(context)) {
      openUnknownSourcesSettings(context)
      return Result.failure(
        Exception("Izinkan 'Pasang aplikasi tidak dikenal' untuk aplikasi ini di Pengaturan yang baru dibuka, lalu tap Install lagi.")
      )
    }

    val packageInstaller = context.packageManager.packageInstaller
    val totalBytes = apkFiles.sumOf { it.length() }.coerceAtLeast(1L)
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
      setSize(totalBytes)
    }

    var sessionId = -1
    var session: PackageInstaller.Session? = null
    return try {
      if (isCancelled()) {
        throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")
      }

      sessionId = packageInstaller.createSession(params)
      session = packageInstaller.openSession(sessionId)

      val buf = ByteArray(64 * 1024)
      var writtenTotal = 0L

      apkFiles.forEachIndexed { idx, file ->
        if (isCancelled()) {
          throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")
        }
        val entryName = if (idx == 0) "base.apk" else "split_$idx.apk"
        session.openWrite(entryName, 0, file.length()).use { out ->
          file.inputStream().use { input ->
            while (true) {
              if (isCancelled()) {
                throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")
              }
              val read = input.read(buf)
              if (read <= 0) break
              out.write(buf, 0, read)
              writtenTotal += read
              onProgress((writtenTotal.toFloat() / totalBytes).coerceIn(0f, 1f))
            }
          }
          session.fsync(out)
        }
      }

      if (isCancelled()) {
        throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")
      }

      val statusIntent = Intent(context, LocalApkInstallReceiver::class.java).apply {
        action = LocalApkInstallReceiver.ACTION_INSTALL_STATUS
        putExtra(EXTRA_APP_LABEL, appLabel)
        if (stagingDir != null) {
          putExtra(EXTRA_STAGING_DIR, stagingDir.absolutePath)
        }
      }

      val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }

      val pendingIntent = PendingIntent.getBroadcast(
        context,
        sessionId,
        statusIntent,
        piFlags
      )

      session.commit(pendingIntent.intentSender)
      session.close()
      session = null

      Result.success("Dialog pemasangan sistem Android untuk '$appLabel' telah dibuka. Konfirmasi pemasangan di layar.")
    } catch (e: Exception) {
      try {
        session?.abandon()
      } catch (_: Exception) {}
      try {
        session?.close()
      } catch (_: Exception) {}
      if (sessionId != -1) {
        try {
          packageInstaller.abandonSession(sessionId)
        } catch (_: Exception) {}
      }
      Result.failure(e)
    }
  }
}

class LocalApkInstallReceiver : BroadcastReceiver() {
  companion object {
    const val ACTION_INSTALL_STATUS = "com.example.action.LOCAL_APK_INSTALL_STATUS"
    private const val TAG = "LocalApkInstallReceiver"
  }

  override fun onReceive(context: Context, intent: Intent) {
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
    val appLabel = intent.getStringExtra("extra_app_label") ?: "Aplikasi"
    val stagingPath = intent.getStringExtra("extra_staging_dir")

    when (status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
          @Suppress("DEPRECATION")
          intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        if (confirmIntent != null) {
          confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          try {
            context.startActivity(confirmIntent)
          } catch (e: Exception) {
            Log.e(TAG, "Failed to launch install confirmation activity: ${e.message}")
            LocalApkInstaller.onInstallStatusCallback?.invoke(
              false,
              "Gagal membuka dialog installer sistem untuk $appLabel: ${e.message}"
            )
          }
        }
      }
      PackageInstaller.STATUS_SUCCESS -> {
        cleanupStagingDir(stagingPath)
        Log.i(TAG, "Local APK install SUCCESS for $appLabel")
        LocalApkInstaller.onInstallStatusCallback?.invoke(
          true,
          "Aplikasi '$appLabel' BERHASIL dipasang di HP ini!"
        )
      }
      PackageInstaller.STATUS_FAILURE_ABORTED -> {
        cleanupStagingDir(stagingPath)
        LocalApkInstaller.onInstallStatusCallback?.invoke(
          false,
          "Pemasangan '$appLabel' dibatalkan di dialog sistem."
        )
      }
      else -> {
        cleanupStagingDir(stagingPath)
        val detail = message.ifBlank { "Status kode $status" }
        Log.w(TAG, "Local APK install FAILED for $appLabel: $detail")
        LocalApkInstaller.onInstallStatusCallback?.invoke(
          false,
          "Gagal memasang '$appLabel' di HP ini: $detail"
        )
      }
    }
  }

  private fun cleanupStagingDir(stagingPath: String?) {
    if (stagingPath.isNullOrBlank()) return
    try {
      File(stagingPath).deleteRecursively()
    } catch (_: Exception) {}
  }
}
