package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.FileTransferUiState
import com.example.model.RootFlashState
import com.example.model.TerminalOperationState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Process-scoped holder for active background operation states & cancel handles.
 * Survives MainActivity destruction / swipe-from-recents while OperationForegroundService
 * keeps the process alive, so reopening the app seamlessly reconnects to live UI state.
 */
object BackgroundOperationStore {
  val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  // File Manager & Remote App Transfer/Download/Install State
  val showFileTransferDialog = MutableStateFlow(false)
  val fileTransferState = MutableStateFlow(FileTransferUiState())
  val isRemoteTransferring = MutableStateFlow(false)
  val remoteTransferProgress = MutableStateFlow(0f)
  val remoteTransferMessage = MutableStateFlow<String?>(null)
  @Volatile var activeTransferJob: Job? = null
  val activeTransferCancelFlag = AtomicBoolean(false)

  // APK Install to Target State
  val isInstallingApk = MutableStateFlow(false)
  val apkInstallProgress = MutableStateFlow(0f)
  val apkInstallMessage = MutableStateFlow<String?>(null)
  @Volatile var apkInstallJob: Job? = null
  val apkInstallCancelFlag = AtomicBoolean(false)

  // Fastboot Flash / Boot Job
  @Volatile var flashJob: Job? = null
  val flashCancelFlag = AtomicBoolean(false)

  // Terminal Operation State
  val terminalOperationState = MutableStateFlow(TerminalOperationState())
  @Volatile var terminalJob: Job? = null
  val terminalCancelFlag = AtomicBoolean(false)

  // Root Partition Flash / Backup State
  val rootFlashState = MutableStateFlow<RootFlashState>(RootFlashState.Idle)
  @Volatile var rootFlashJob: Job? = null
  val rootFlashCancelFlag = AtomicBoolean(false)

  // Root One-Tap Debloat State
  val isExecutingRootDebloat = MutableStateFlow(false)
  val rootDebloatMessage = MutableStateFlow<String?>(null)
  @Volatile var rootDebloatJob: Job? = null
  val rootDebloatCancelFlag = AtomicBoolean(false)

  // Batch App Operations (Uninstall / Clear Data)
  @Volatile var batchAppsJob: Job? = null
  val batchAppsCancelFlag = AtomicBoolean(false)

  // Toolkit Operations (Root Wizard, Kernel Flash/Backup, ROM Archive Flash)
  val isRootWizardFlashing = MutableStateFlow(false)
  @Volatile var rootWizardJob: Job? = null
  val rootWizardCancelFlag = AtomicBoolean(false)

  val isKernelOperating = MutableStateFlow(false)
  val kernelFlashMessage = MutableStateFlow<String?>(null)
  @Volatile var kernelJob: Job? = null
  val kernelCancelFlag = AtomicBoolean(false)

  val isRomExtracting = MutableStateFlow(false)
  @Volatile var romFlashJob: Job? = null
  val romFlashCancelFlag = AtomicBoolean(false)
}

data class ActiveOperationTask(
  val id: String,
  val title: String,
  val detail: String,
  val progressPercent: Int, // 0..100, or -1 for indeterminate
  val canCancel: Boolean = true,
  val onCancel: () -> Unit = {}
)

/**
 * Centralized manager for ongoing foreground notifications + completion notifications
 * across every processing operation in the app (upload, download, flash, APK install,
 * terminal long-running commands, root dump/flash, batch debloat, ROM/kernel flash).
 */
object OperationTaskTracker {
  const val CHANNEL_ACTIVE_OPS = "zack_active_operations"
  const val CHANNEL_OP_RESULTS = "zack_operation_results"
  const val FOREGROUND_NOTIFICATION_ID = 41001

  const val ACTION_START_OR_UPDATE = "com.example.action.OP_START_OR_UPDATE"
  const val ACTION_STOP_SERVICE = "com.example.action.OP_STOP_SERVICE"
  const val ACTION_CANCEL_TASK = "com.example.action.OP_CANCEL_TASK"
  const val ACTION_CANCEL_ALL = "com.example.action.OP_CANCEL_ALL"
  const val EXTRA_TASK_ID = "extra_task_id"

  private val lock = Any()
  private val activeTasks = LinkedHashMap<String, ActiveOperationTask>()
  private val lastNotifUpdateMs = AtomicLong(0L)
  private val lastWakeLockRefreshMs = AtomicLong(0L)
  private val resultNotificationSeq = AtomicInteger(42000)

  private const val WAKE_LOCK_TIMEOUT_MS = 2L * 60L * 60L * 1000L // 2 hours safety cap, refreshed while active
  private const val WAKE_LOCK_REFRESH_INTERVAL_MS = 10L * 60L * 1000L

  private val wakeGuardLock = Any()
  @Volatile private var cpuWakeLock: PowerManager.WakeLock? = null
  @Volatile private var wifiLock: WifiManager.WifiLock? = null

  @Volatile
  internal var isServiceRunning: Boolean = false

  /**
   * Acquires a PARTIAL_WAKE_LOCK (keeps CPU, USB OTG & storage active while screen is OFF/locked)
   * and a WifiLock (prevents Wi-Fi sleep/throttling for Wireless ADB during lock screen).
   * Automatically released as soon as all tasks finish or are cancelled.
   */
  fun acquireSleepWakeLocks(context: Context, forceRefresh: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!forceRefresh && (now - lastWakeLockRefreshMs.get()) < WAKE_LOCK_REFRESH_INTERVAL_MS &&
      cpuWakeLock?.isHeld == true
    ) {
      return
    }
    val appCtx = context.applicationContext
    synchronized(wakeGuardLock) {
      try {
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null) {
          val wl = cpuWakeLock ?: pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "ADBTools:ActiveProcessWakeLock"
          ).apply {
            setReferenceCounted(false)
            cpuWakeLock = this
          }
          wl.acquire(WAKE_LOCK_TIMEOUT_MS)
        }
      } catch (_: Exception) {}

      try {
        val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wm != null) {
          val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
          } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
          }
          val wfl = wifiLock ?: wm.createWifiLock(lockMode, "ADBTools:ActiveProcessWifiLock").apply {
            setReferenceCounted(false)
            wifiLock = this
          }
          if (!wfl.isHeld) {
            wfl.acquire()
          }
        }
      } catch (_: Exception) {}

      lastWakeLockRefreshMs.set(now)
    }
  }

  fun releaseSleepWakeLocks() {
    synchronized(wakeGuardLock) {
      try {
        cpuWakeLock?.let { if (it.isHeld) it.release() }
      } catch (_: Exception) {}
      cpuWakeLock = null

      try {
        wifiLock?.let { if (it.isHeld) it.release() }
      } catch (_: Exception) {}
      wifiLock = null

      lastWakeLockRefreshMs.set(0L)
    }
  }

  fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    return try {
      val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
      pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Exception) {
      true
    }
  }

  fun openBatteryOptimizationSettings(context: Context) {
    try {
      val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
    } catch (_: Exception) {
      try {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.fromParts("package", context.packageName, null)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
      } catch (_: Exception) {}
    }
  }

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

    val activeChannel = NotificationChannel(
      CHANNEL_ACTIVE_OPS,
      "Proses Berjalan (Upload / Flash / Transfer)",
      NotificationManager.IMPORTANCE_LOW
    ).apply {
      description = "Menampilkan progres real-time proses yang sedang berjalan di latar belakang atau saat layar mati/terkunci."
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      setShowBadge(false)
      setSound(null, null)
      enableVibration(false)
    }

    val resultChannel = NotificationChannel(
      CHANNEL_OP_RESULTS,
      "Hasil Proses (Selesai / Dibatalkan / Gagal)",
      NotificationManager.IMPORTANCE_DEFAULT
    ).apply {
      description = "Memberi tahu saat proses flash, upload, download, atau instalasi selesai atau dibatalkan."
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      setShowBadge(true)
    }

    nm.createNotificationChannel(activeChannel)
    nm.createNotificationChannel(resultChannel)
  }

  fun hasActiveTasks(): Boolean = synchronized(lock) { activeTasks.isNotEmpty() }

  fun getActiveTasksSnapshot(): List<ActiveOperationTask> = synchronized(lock) {
    activeTasks.values.toList()
  }

  fun startTask(
    context: Context,
    taskId: String,
    title: String,
    detail: String,
    progressPercent: Int = -1,
    canCancel: Boolean = true,
    onCancel: () -> Unit = {}
  ) {
    val appCtx = context.applicationContext
    ensureChannels(appCtx)
    synchronized(lock) {
      activeTasks[taskId] = ActiveOperationTask(
        id = taskId,
        title = title,
        detail = detail,
        progressPercent = progressPercent.coerceIn(-1, 100),
        canCancel = canCancel,
        onCancel = onCancel
      )
    }
    lastNotifUpdateMs.set(System.currentTimeMillis())
    acquireSleepWakeLocks(appCtx, forceRefresh = true)
    dispatchStartOrUpdateService(appCtx, forceStartService = true)
  }

  fun updateTask(
    context: Context,
    taskId: String,
    detail: String? = null,
    progressPercent: Int? = null,
    title: String? = null,
    forceImmediate: Boolean = false
  ) {
    val appCtx = context.applicationContext
    var updated = false
    var switchedMode = false
    synchronized(lock) {
      val existing = activeTasks[taskId] ?: return
      val newProgress = progressPercent?.coerceIn(-1, 100) ?: existing.progressPercent
      switchedMode = (existing.progressPercent < 0) != (newProgress < 0) || newProgress == 100
      activeTasks[taskId] = existing.copy(
        title = title ?: existing.title,
        detail = detail ?: existing.detail,
        progressPercent = newProgress
      )
      updated = true
    }
    if (!updated) return

    val now = System.currentTimeMillis()
    val elapsed = now - lastNotifUpdateMs.get()
    if (!forceImmediate && !switchedMode && elapsed < 350L) {
      return
    }
    lastNotifUpdateMs.set(now)
    acquireSleepWakeLocks(appCtx, forceRefresh = false)

    if (isServiceRunning) {
      postOngoingNotification(appCtx)
    } else {
      dispatchStartOrUpdateService(appCtx, forceStartService = true)
    }
  }

  fun finishTask(
    context: Context,
    taskId: String,
    resultTitle: String? = null,
    resultMessage: String? = null,
    isSuccess: Boolean = true,
    isCancelled: Boolean = false,
    postResultNotification: Boolean = true
  ) {
    val appCtx = context.applicationContext
    val removed: ActiveOperationTask?
    val remainingCount: Int
    synchronized(lock) {
      removed = activeTasks.remove(taskId)
      remainingCount = activeTasks.size
    }

    if (postResultNotification && removed != null) {
      val finalTitle = resultTitle ?: when {
        isCancelled -> "Dibatalkan: ${removed.title}"
        isSuccess -> "Selesai: ${removed.title}"
        else -> "Gagal: ${removed.title}"
      }
      val finalBody = resultMessage ?: when {
        isCancelled -> "Proses dibatalkan oleh pengguna."
        isSuccess -> "Proses selesai dengan sukses."
        else -> "Proses berhenti karena kesalahan."
      }
      postCompletionNotification(appCtx, finalTitle, finalBody)
    }

    if (remainingCount == 0) {
      releaseSleepWakeLocks()
      stopServiceIfRunning(appCtx)
    } else {
      lastNotifUpdateMs.set(System.currentTimeMillis())
      postOngoingNotification(appCtx)
    }
  }

  fun cancelTask(context: Context, taskId: String) {
    val appCtx = context.applicationContext
    val task: ActiveOperationTask?
    val remainingCount: Int
    synchronized(lock) {
      task = activeTasks.remove(taskId)
      remainingCount = activeTasks.size
    }
    if (task != null) {
      try {
        task.onCancel()
      } catch (_: Exception) {}
      postCompletionNotification(
        appCtx,
        "Dibatalkan: ${task.title}",
        "Proses dibatalkan langsung dari notifikasi."
      )
    }
    if (remainingCount == 0) {
      releaseSleepWakeLocks()
      stopServiceIfRunning(appCtx)
    } else {
      lastNotifUpdateMs.set(System.currentTimeMillis())
      postOngoingNotification(appCtx)
    }
  }

  fun cancelAll(context: Context) {
    val appCtx = context.applicationContext
    val tasksToCancel: List<ActiveOperationTask>
    synchronized(lock) {
      tasksToCancel = activeTasks.values.toList()
      activeTasks.clear()
    }
    tasksToCancel.forEach { task ->
      try {
        task.onCancel()
      } catch (_: Exception) {}
    }
    if (tasksToCancel.isNotEmpty()) {
      val summaryTitle = if (tasksToCancel.size == 1) {
        "Dibatalkan: ${tasksToCancel.first().title}"
      } else {
        "${tasksToCancel.size} Proses Dibatalkan"
      }
      postCompletionNotification(
        appCtx,
        summaryTitle,
        "Proses dibatalkan langsung dari notifikasi."
      )
    }
    releaseSleepWakeLocks()
    stopServiceIfRunning(appCtx)
  }

  private fun canPostNotifications(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) return false
    }
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
  }

  private fun dispatchStartOrUpdateService(context: Context, forceStartService: Boolean) {
    if (!forceStartService && isServiceRunning) {
      postOngoingNotification(context)
      return
    }
    val intent = Intent(context, OperationForegroundService::class.java).apply {
      action = ACTION_START_OR_UPDATE
    }
    try {
      ContextCompat.startForegroundService(context, intent)
    } catch (_: Exception) {
      // Android 12+ background FGS restriction fallback: still show regular notification if permitted
      postOngoingNotification(context)
    }
  }

  private fun stopServiceIfRunning(context: Context) {
    try {
      if (isServiceRunning) {
        val stopIntent = Intent(context, OperationForegroundService::class.java).apply {
          action = ACTION_STOP_SERVICE
        }
        context.startService(stopIntent)
      } else {
        NotificationManagerCompat.from(context).cancel(FOREGROUND_NOTIFICATION_ID)
      }
    } catch (_: Exception) {
      try {
        NotificationManagerCompat.from(context).cancel(FOREGROUND_NOTIFICATION_ID)
      } catch (_: Exception) {}
    }
  }

  fun postOngoingNotification(context: Context) {
    if (!canPostNotifications(context)) return
    val tasks = getActiveTasksSnapshot()
    if (tasks.isEmpty()) {
      try {
        NotificationManagerCompat.from(context).cancel(FOREGROUND_NOTIFICATION_ID)
      } catch (_: Exception) {}
      return
    }
    try {
      NotificationManagerCompat.from(context)
        .notify(FOREGROUND_NOTIFICATION_ID, buildOngoingNotification(context, tasks))
    } catch (_: SecurityException) {
    } catch (_: Exception) {}
  }

  private fun postCompletionNotification(context: Context, title: String, body: String) {
    if (!canPostNotifications(context)) return
    ensureChannels(context)
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
    }
    val openPendingIntent = PendingIntent.getActivity(
      context,
      43001,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_OP_RESULTS)
      .setSmallIcon(R.drawable.ic_notif_process)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setAutoCancel(true)
      .setContentIntent(openPendingIntent)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .build()

    try {
      val id = resultNotificationSeq.incrementAndGet()
      NotificationManagerCompat.from(context).notify(id, notification)
    } catch (_: SecurityException) {
    } catch (_: Exception) {}
  }

  fun buildOngoingNotification(
    context: Context,
    tasks: List<ActiveOperationTask> = getActiveTasksSnapshot()
  ): Notification {
    ensureChannels(context)

    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
    }
    val openPendingIntent = PendingIntent.getActivity(
      context,
      41002,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_OPS)
      .setSmallIcon(R.drawable.ic_notif_process)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setShowWhen(true)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setContentIntent(openPendingIntent)

    if (tasks.isEmpty()) {
      return builder
        .setContentTitle("Memproses tugas...")
        .setContentText("Menyiapkan operasi latar belakang...")
        .setProgress(0, 0, true)
        .build()
    }

    if (tasks.size == 1) {
      val t = tasks.first()
      val isIndeterminate = t.progressPercent < 0
      val pctLabel = if (!isIndeterminate) " (${t.progressPercent}%)" else ""
      builder
        .setContentTitle("${t.title}$pctLabel")
        .setContentText(t.detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(t.detail))
        .setProgress(100, if (isIndeterminate) 0 else t.progressPercent, isIndeterminate)

      if (t.canCancel) {
        val cancelIntent = Intent(context, OperationCancelReceiver::class.java).apply {
          action = ACTION_CANCEL_TASK
          putExtra(EXTRA_TASK_ID, t.id)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
          context,
          41010 + (t.id.hashCode() and 0x7FF),
          cancelIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
          android.R.drawable.ic_menu_close_clear_cancel,
          "Batalkan",
          cancelPendingIntent
        )
      }
    } else {
      val primary = tasks.first()
      val determinateTasks = tasks.filter { it.progressPercent >= 0 }
      val avgPct = if (determinateTasks.isNotEmpty()) {
        determinateTasks.map { it.progressPercent }.average().toInt().coerceIn(0, 100)
      } else {
        -1
      }
      val summaryLines = tasks.joinToString("\n") { task ->
        val p = if (task.progressPercent >= 0) "${task.progressPercent}% — " else ""
        "• ${task.title}: $p${task.detail}"
      }
      builder
        .setContentTitle("${tasks.size} Proses Sedang Berjalan")
        .setContentText("${primary.title}: ${primary.detail}")
        .setStyle(NotificationCompat.BigTextStyle().bigText(summaryLines))
        .setProgress(100, if (avgPct < 0) 0 else avgPct, avgPct < 0)

      if (tasks.any { it.canCancel }) {
        val cancelAllIntent = Intent(context, OperationCancelReceiver::class.java).apply {
          action = ACTION_CANCEL_ALL
        }
        val cancelAllPendingIntent = PendingIntent.getBroadcast(
          context,
          41099,
          cancelAllIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
          android.R.drawable.ic_menu_close_clear_cancel,
          "Batalkan Semua",
          cancelAllPendingIntent
        )
      }
    }

    return builder.build()
  }
}

/**
 * BroadcastReceiver invoked when the user taps "Batalkan" / "Batalkan Semua"
 * directly from the system notification drawer (works even when app is minimized or closed).
 */
class OperationCancelReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.action) {
      OperationTaskTracker.ACTION_CANCEL_TASK -> {
        val taskId = intent.getStringExtra(OperationTaskTracker.EXTRA_TASK_ID)
        if (!taskId.isNullOrBlank()) {
          OperationTaskTracker.cancelTask(context, taskId)
        } else {
          OperationTaskTracker.cancelAll(context)
        }
      }
      OperationTaskTracker.ACTION_CANCEL_ALL -> {
        OperationTaskTracker.cancelAll(context)
      }
    }
  }
}

/**
 * Foreground Service keeping long-running ADB/Fastboot/File/Root operations alive
 * even when the app is minimized or swiped away from Recents (stopWithTask="false").
 */
class OperationForegroundService : Service() {

  override fun onCreate() {
    super.onCreate()
    OperationTaskTracker.ensureChannels(this)
    OperationTaskTracker.isServiceRunning = true
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.action

    if (action == OperationTaskTracker.ACTION_STOP_SERVICE) {
      stopForegroundGracefully()
      stopSelf()
      return START_NOT_STICKY
    }

    if (action == OperationTaskTracker.ACTION_CANCEL_TASK) {
      val taskId = intent.getStringExtra(OperationTaskTracker.EXTRA_TASK_ID)
      if (!taskId.isNullOrBlank()) {
        OperationTaskTracker.cancelTask(this, taskId)
      } else {
        OperationTaskTracker.cancelAll(this)
      }
      if (!OperationTaskTracker.hasActiveTasks()) {
        stopForegroundGracefully()
        stopSelf()
      }
      return START_NOT_STICKY
    }

    if (action == OperationTaskTracker.ACTION_CANCEL_ALL) {
      OperationTaskTracker.cancelAll(this)
      stopForegroundGracefully()
      stopSelf()
      return START_NOT_STICKY
    }

    // Ensure CPU & Wi-Fi wake locks are held while any task is active so screen-off/lock never stalls work
    val tasks = OperationTaskTracker.getActiveTasksSnapshot()
    if (tasks.isNotEmpty()) {
      OperationTaskTracker.acquireSleepWakeLocks(this, forceRefresh = true)
    }

    // Always enter foreground promptly after startForegroundService() to avoid timeout crash
    val notification = OperationTaskTracker.buildOngoingNotification(this, tasks)
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ServiceCompat.startForeground(
          this,
          OperationTaskTracker.FOREGROUND_NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
      } else {
        startForeground(OperationTaskTracker.FOREGROUND_NOTIFICATION_ID, notification)
      }
    } catch (_: Exception) {
      OperationTaskTracker.postOngoingNotification(this)
    }

    // If all tasks already completed before service spun up, immediately stop cleanly
    if (tasks.isEmpty()) {
      stopForegroundGracefully()
      stopSelf()
    }

    return START_NOT_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // Keep service alive while active operations are still running even if user swipes app from Recents
    if (!OperationTaskTracker.hasActiveTasks()) {
      stopForegroundGracefully()
      stopSelf()
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    OperationTaskTracker.releaseSleepWakeLocks()
    OperationTaskTracker.isServiceRunning = false
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun stopForegroundGracefully() {
    OperationTaskTracker.releaseSleepWakeLocks()
    try {
      ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    } catch (_: Exception) {
      try {
        @Suppress("DEPRECATION")
        stopForeground(true)
      } catch (_: Exception) {}
    }
    OperationTaskTracker.isServiceRunning = false
  }
}
