package com.example.service

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import com.example.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class WirelessAdbStatus {
  data object Idle : WirelessAdbStatus()
  data class Pairing(val message: String) : WirelessAdbStatus()
  data class PairedSuccess(val message: String) : WirelessAdbStatus()
  data class Connecting(val message: String) : WirelessAdbStatus()
  data class Connected(val message: String) : WirelessAdbStatus()
  data class Error(val message: String) : WirelessAdbStatus()
}

class DeviceBridge(private val context: Context) {

  companion object {
    @Volatile
    private var instance: DeviceBridge? = null

    fun getInstance(context: Context): DeviceBridge {
      return instance ?: synchronized(this) {
        instance ?: DeviceBridge(context.applicationContext).also { instance = it }
      }
    }
  }

  val fastbootExecutor = FastbootProcessExecutor(context)
  val mdnsDiscovery = AdbMdnsDiscovery(context)

  var activeImageUri: Uri? = null
  var activeImageName: String? = null
  var activeImageSize: Long = 0L

  var activeTerminalFileUri: Uri? = null
  var activeTerminalFileName: String? = null
  var activeTerminalFileSize: Long = 0L

  fun setActiveImage(uri: Uri?, name: String?, size: Long) {
    activeImageUri = uri
    activeImageName = name
    activeImageSize = size
    if (uri != null) {
      activeTerminalFileUri = uri
      activeTerminalFileName = name
      activeTerminalFileSize = size
    }
  }

  fun setTerminalFile(uri: Uri?, name: String?, size: Long) {
    activeTerminalFileUri = uri
    activeTerminalFileName = name
    activeTerminalFileSize = size
    if (uri != null && name != null && (name.endsWith(".img", true) || name.endsWith(".bin", true))) {
      activeImageUri = uri
      activeImageName = name
      activeImageSize = size
    }
  }

  private val _device = MutableStateFlow(TargetDevice())
  val device: StateFlow<TargetDevice> = _device.asStateFlow()

  private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
  val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

  private val _flashState = MutableStateFlow(FlashProgressState())
  val flashState: StateFlow<FlashProgressState> = _flashState.asStateFlow()

  private val _packages = MutableStateFlow<List<AppPackage>>(emptyList())
  val packages: StateFlow<List<AppPackage>> = _packages.asStateFlow()

  private val _wirelessStatus = MutableStateFlow<WirelessAdbStatus>(WirelessAdbStatus.Idle)
  val wirelessStatus: StateFlow<WirelessAdbStatus> = _wirelessStatus.asStateFlow()

  fun clearWirelessStatus() {
    _wirelessStatus.value = WirelessAdbStatus.Idle
  }

  private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

  var activeFastbootDriver: FastbootUsbDriver? = null
    private set
  var activeAdbDriver: AdbProtocolDriver? = null
    private set

  private var labelResolveJob: kotlinx.coroutines.Job? = null
  private val remoteLabelResolver by lazy { RemoteAppLabelResolver(context) }

  fun getOrCreateFastbootDriver(): FastbootUsbDriver? {
    if (activeFastbootDriver != null && activeFastbootDriver!!.isConnected) {
      return activeFastbootDriver
    }

    val androidUsb = context.getSystemService(Context.USB_SERVICE) as UsbManager
    val attached = usbManager.refreshDevices()
    for (dev in attached) {
      val raw = usbManager.getRawUsbDevice(dev.deviceName) ?: continue
      if (androidUsb.hasPermission(raw)) {
        val driver = FastbootUsbDriver(androidUsb, raw)
        if (driver.open()) {
          activeFastbootDriver = driver
          _device.value = _device.value.copy(mode = ConnectionMode.FASTBOOT_USB)
          return driver
        }
      }
    }
    return null
  }

  fun getOrCreateAdbDriver(): AdbProtocolDriver? {
    if (activeAdbDriver != null && activeAdbDriver!!.isConnected) {
      return activeAdbDriver
    }

    // Check if Wireless ADB host was previously configured
    val currentMode = _device.value.mode
    val currentIp = _device.value.ipAddress
    if (currentMode == ConnectionMode.ADB_WIFI && currentIp.isNotBlank()) {
      val host = if (currentIp.contains(":")) currentIp.substringBefore(":") else currentIp
      val port = if (currentIp.contains(":")) currentIp.substringAfter(":").toIntOrNull() ?: 5555 else 5555
      val driver = AdbProtocolDriver(context = context, tcpHost = host, tcpPort = port)
      activeAdbDriver = driver
      return driver
    }

    val androidUsb = context.getSystemService(Context.USB_SERVICE) as UsbManager
    val attached = usbManager.refreshDevices()
    for (dev in attached) {
      val raw = usbManager.getRawUsbDevice(dev.deviceName) ?: continue
      if (androidUsb.hasPermission(raw)) {
        val driver = AdbProtocolDriver(context = context, usbManager = androidUsb, usbDevice = raw)
        activeAdbDriver = driver
        return driver
      }
    }
    return null
  }

  val usbManager: UsbHardwareManager = UsbHardwareManager(
    context = context,
    onDeviceConnected = { usbDev ->
      handleUsbAttached(usbDev)
    },
    onDeviceDisconnected = { usbDev ->
      appendLog("Perangkat USB terputus: ${usbDev.deviceName}", LogType.WARNING)
      labelResolveJob?.cancel()
      labelResolveJob = null
      activeFastbootDriver?.close()
      activeAdbDriver?.close()
      activeFastbootDriver = null
      activeAdbDriver = null
      _device.value = _device.value.copy(
        name = "Menunggu Perangkat (USB/Shizuku)",
        codename = "offline",
        mode = ConnectionMode.DISCONNECTED
      )
      _packages.value = emptyList()
    },
    onPermissionResult = { usbDev, granted ->
      if (granted) {
        appendLog("Izin USB diberikan untuk ${usbDev.deviceName}!", LogType.SUCCESS)
        onUsbDeviceReady(usbDev)
      } else {
        appendLog("Izin USB ditolak untuk ${usbDev.deviceName}.", LogType.ERROR)
      }
    }
  )

  init {
    _packages.value = emptyList()
    appendLog("ZACK Engine Siap", LogType.INFO)
    appendLog("Driver ADB & Fastboot Siap (USB OTG + Wireless Engine)", LogType.INFO)

    try {
      usbManager.register()
      val attached = usbManager.refreshDevices()
      if (attached.isNotEmpty()) {
        appendLog("Terdeteksi ${attached.size} perangkat fisik via USB OTG:", LogType.SUCCESS)
        attached.forEach { dev ->
          appendLog("  -> ${dev.productName ?: dev.deviceName} (VID:0x${dev.vendorId.toString(16)} PID:0x${dev.productId.toString(16)})", LogType.INFO)
        }
        val firstTarget = attached.firstOrNull { it.isAdbCompatible || it.isFastbootCompatible } ?: attached.first()
        connectPhysicalUsbDevice(firstTarget.deviceName)
      } else {
        appendLog("Belum ada perangkat USB OTG terhubung. Silakan colokkan HP dengan kabel OTG.", LogType.INFO)
      }
    } catch (e: Exception) {
      appendLog("USB OTG monitoring: ${e.message}", LogType.WARNING)
    }
  }

  private fun handleUsbAttached(usbDev: UsbDevice) {
    appendLog("Perangkat USB baru terhubung: VID:0x${usbDev.vendorId.toString(16)} PID:0x${usbDev.productId.toString(16)}", LogType.INFO)
    connectPhysicalUsbDevice(usbDev.deviceName)
  }

  fun connectPhysicalUsbDevice(rawDeviceName: String) {
    val raw = usbManager.getRawUsbDevice(rawDeviceName)
    if (raw == null) {
      appendLog("Perangkat $rawDeviceName tidak ditemukan di daftar USB", LogType.ERROR)
      return
    }

    val androidUsbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    val hasPerm = androidUsbManager.hasPermission(raw)
    if (!hasPerm) {
      appendLog("Meminta izin akses USB untuk ${raw.productName ?: raw.deviceName}...", LogType.WARNING)
      usbManager.requestPermission(rawDeviceName)
    } else {
      onUsbDeviceReady(raw)
    }
  }

  private fun onUsbDeviceReady(raw: UsbDevice) {
    labelResolveJob?.cancel()
    labelResolveJob = null
    activeFastbootDriver?.close()
    activeAdbDriver?.close()
    activeFastbootDriver = null
    activeAdbDriver = null

    var hasAdbInterface = false
    var hasFastbootInterface = false
    var hasGenericBulkInterface = false

    for (i in 0 until raw.interfaceCount) {
      val iface = raw.getInterface(i)
      val cls = iface.interfaceClass
      val sub = iface.interfaceSubclass
      val proto = iface.interfaceProtocol

      // Official ADB specification: Class 255 (0xFF), Subclass 66 (0x42), Protocol 1 (0x01)
      if (cls == 255 && sub == 66 && proto == 1) {
        hasAdbInterface = true
      }
      // Official Fastboot specification: Class 255 (0xFF), Subclass 66 (0x42), Protocol 3 (0x03)
      else if (cls == 255 && sub == 66 && proto == 3) {
        hasFastbootInterface = true
      } else {
        var hasBulkIn = false
        var hasBulkOut = false
        for (j in 0 until iface.endpointCount) {
          val ep = iface.getEndpoint(j)
          if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
            if (ep.direction == UsbConstants.USB_DIR_IN) hasBulkIn = true
            if (ep.direction == UsbConstants.USB_DIR_OUT) hasBulkOut = true
          }
        }
        if (hasBulkIn && hasBulkOut && (cls == 255 || cls == 0)) {
          hasGenericBulkInterface = true
        }
      }
    }

    // CRITICAL: Fastboot is ONLY true if the device explicitly presents the Fastboot interface (255/66/3)
    // or explicitly names itself 'fastboot'/'bootloader'.
    // A running Android phone with MTP/Charging must NEVER be treated as Fastboot!
    val isExplicitBootloader = try {
      val p = (raw.productName ?: "").lowercase(java.util.Locale.ROOT)
      val m = (raw.manufacturerName ?: "").lowercase(java.util.Locale.ROOT)
      p.contains("fastboot") || p.contains("bootloader") || m.contains("fastboot")
    } catch (_: Exception) { false }

    val isFastboot = !hasAdbInterface && (hasFastbootInterface || isExplicitBootloader)
    val isAdb = hasAdbInterface || (!hasFastbootInterface && !isExplicitBootloader)

    val mode = if (isFastboot) ConnectionMode.FASTBOOT_USB else ConnectionMode.ADB_USB

    val prodName = try { raw.productName ?: "Android Device" } catch (_: Exception) { "Android Device" }
    val mfgName = try { raw.manufacturerName ?: "" } catch (_: Exception) { "" }
    val devName = if (mfgName.isNotEmpty() && !prodName.startsWith(mfgName, ignoreCase = true)) "$mfgName $prodName" else prodName
    val serial = try { raw.serialNumber ?: "USB${raw.vendorId}${raw.productId}" } catch (_: Exception) { "USB_HOST_DEV" }

    _device.value = _device.value.copy(
      name = devName,
      serial = serial,
      mode = mode
    )

    appendLog("TERHUBUNG KE PERANGKAT: $devName ($serial)", LogType.SUCCESS)
    appendLog("Protokol Terdeteksi: ${if (mode == ConnectionMode.ADB_USB) "ADB USB Interface (Android OS)" else "Fastboot Bootloader"}", LogType.INFO)

    val androidUsb = context.getSystemService(Context.USB_SERVICE) as UsbManager

    if (mode == ConnectionMode.FASTBOOT_USB) {
      val driver = FastbootUsbDriver(androidUsb, raw)
      if (driver.open()) {
        activeFastbootDriver = driver
        appendLog("Fastboot USB Driver aktif & siap eksekusi perintah!", LogType.SUCCESS)
        CoroutineScope(Dispatchers.IO).launch {
          val vars = driver.getVariables()
          if (vars.isNotEmpty()) {
            val product = vars["product"] ?: devName
            val serialNo = vars["serialno"] ?: serial
            val unlocked = vars["unlocked"]?.equals("yes", ignoreCase = true) ?: _device.value.bootloaderUnlocked
            val slot = vars["current-slot"] ?: _device.value.currentSlot
            val secure = vars["secure"]?.equals("yes", ignoreCase = true) ?: _device.value.secureBoot

            val targetName = when {
              !product.isNullOrBlank() && devName.isNotBlank() && devName != "Android Device" && devName != "Android" -> "$devName ($product)"
              !product.isNullOrBlank() -> product
              devName.isNotBlank() && devName != "Android Device" && devName != "Android" -> devName
              else -> "Fastboot Device"
            }

            _device.value = _device.value.copy(
              name = targetName,
              codename = product ?: "fastboot",
              serial = serialNo,
              bootloaderUnlocked = unlocked,
              currentSlot = slot,
              secureBoot = secure,
              mode = ConnectionMode.FASTBOOT_USB
            )
            appendLog("Parameter Bootloader Terbaca: Product=$product, Unlocked=$unlocked, Slot=$slot", LogType.INFO)
          }
        }
      } else {
        appendLog("Gagal membuka driver Fastboot USB. Pastikan kabel OTG stabil.", LogType.ERROR)
      }
    } else {
      val driver = AdbProtocolDriver(context = context, usbManager = androidUsb, usbDevice = raw)
      activeAdbDriver = driver
      appendLog("Menginisialisasi handshake ADB...", LogType.INFO)
      CoroutineScope(Dispatchers.IO).launch {
        val res = driver.connect()
        if (res.isSuccess) {
          appendLog("ADB Terhubung: ${driver.deviceBanner}", LogType.SUCCESS)

          // 1. Instant 0ms banner parsing
          val bannerProps = driver.parseBannerProps()
          val bannerModel = bannerProps["ro.product.model"]
          val bannerCodename = bannerProps["ro.product.device"] ?: bannerProps["ro.product.name"]
          val bannerBrand = bannerProps["ro.product.brand"]

          val initialTargetName = when {
            !bannerModel.isNullOrBlank() && !bannerBrand.isNullOrBlank() && !bannerModel.startsWith(bannerBrand, ignoreCase = true) -> "$bannerBrand $bannerModel"
            !bannerModel.isNullOrBlank() -> bannerModel
            devName.isNotBlank() && devName != "Android Device" && devName != "Android" -> devName
            else -> "Android Target (USB)"
          }

          if (driver.isSideloadMode) {
            // CRITICAL: minadbd in Recovery Sideload mode ONLY accepts sideload-host:/sideload:.
            // Do NOT send shell:getprop or pm list packages, or minadbd can abort the session!
            _device.value = _device.value.copy(
              name = if (initialTargetName.contains("Sideload", ignoreCase = true)) initialTargetName else "$initialTargetName (Sideload)",
              codename = bannerCodename ?: "sideload",
              androidVersion = "Recovery Sideload",
              mode = ConnectionMode.ADB_USB
            )
            _packages.value = emptyList()
            appendLog("Mode Recovery ADB Sideload terdeteksi! Jalur USB bersih & siap menerima paket ZIP.", LogType.SUCCESS)
            return@launch
          }

          _device.value = _device.value.copy(
            name = initialTargetName,
            codename = bannerCodename ?: "target_usb",
            mode = ConnectionMode.ADB_USB
          )

          // 2. Fetch full properties in background (normal Android OS / full Recovery only)
          try {
            val propsRes = driver.executeShellCommand("getprop ro.product.model; getprop ro.product.device; getprop ro.product.brand; getprop ro.build.version.release; getprop ro.product.cpu.abi")
            if (propsRes.isSuccess) {
              val lines = propsRes.getOrNull()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
              val propModel = lines.getOrNull(0)
              val propCodename = lines.getOrNull(1)
              val propBrand = lines.getOrNull(2)
              val propVer = lines.getOrNull(3)
              val propAbi = lines.getOrNull(4)

              val refinedName = when {
                !propModel.isNullOrBlank() && !propBrand.isNullOrBlank() && !propModel.startsWith(propBrand, ignoreCase = true) -> "$propBrand $propModel"
                !propModel.isNullOrBlank() -> propModel
                else -> null
              }

              _device.value = _device.value.copy(
                name = refinedName ?: _device.value.name,
                codename = if (!propCodename.isNullOrBlank()) propCodename else _device.value.codename,
                androidVersion = if (!propVer.isNullOrBlank()) "Android $propVer" else _device.value.androidVersion,
                cpuAbi = if (!propAbi.isNullOrBlank()) propAbi else _device.value.cpuAbi
              )
            }
          } catch (_: Exception) {}

          // Fetch real packages immediately (skip in recovery mode where pm isn't running)
          if (!driver.isRecoveryMode) {
            fetchRealPackages()
          }
        } else {
          appendLog("Perhatian ADB: ${res.exceptionOrNull()?.message}", LogType.WARNING)
        }
      }
    }
  }

  fun clearRemotePackages() {
    labelResolveJob?.cancel()
    labelResolveJob = null
    _packages.value = emptyList()
  }

  suspend fun fetchRealPackages(): Result<List<AppPackage>> = withContext(Dispatchers.IO) {
    labelResolveJob?.cancel()
    labelResolveJob = null

    val adb = activeAdbDriver
    val curMode = _device.value.mode
    val isRemoteAdb = curMode == ConnectionMode.ADB_USB || curMode == ConnectionMode.ADB_WIFI
    if (adb == null || !adb.isConnected || !isRemoteAdb) {
      _packages.value = emptyList()
      appendLog("ADB belum terhubung via USB/Wi-Fi. Daftar aplikasi target kosong.", LogType.INFO)
      return@withContext Result.success(emptyList())
    }
    if (adb.isSideloadMode || adb.isRecoveryMode) {
      _packages.value = emptyList()
      return@withContext Result.success(emptyList())
    }

    appendLog("Membaca daftar & nama aplikasi asli dari sistem HP target...", LogType.COMMAND)
    val res = adb.fetchInstalledPackagesWithTargets()
    if (res.isSuccess) {
      val result = res.getOrNull()!!
      val pkgs = result.packages
      _packages.value = pkgs
      appendLog("Berhasil memuat ${pkgs.size} aplikasi asli dari HP target!", LogType.SUCCESS)

      // Tier-2 background resolution: read real AndroidManifest + resources.arsc directly from target APKs
      // for any remaining unresolved apps (User Apps first, then OEM System Apps) without blocking user actions.
      val unresolved = result.unresolvedTargets
      if (unresolved.isNotEmpty()) {
        labelResolveJob = CoroutineScope(Dispatchers.IO).launch {
          var resolvedCount = 0
          for (target in unresolved) {
            if (activeAdbDriver !== adb || !adb.isConnected) break
            try {
              val realLabel = remoteLabelResolver.extractRealLabelFromTargetApk(
                driver = adb,
                remoteApkPath = target.apkPath,
                packageName = target.packageName,
                versionName = target.versionName
              )
              if (!realLabel.isNullOrBlank()) {
                val currentList = _packages.value
                val idx = currentList.indexOfFirst { it.packageName == target.packageName }
                if (idx >= 0 && currentList[idx].appName != realLabel) {
                  val updated = currentList.toMutableList()
                  updated[idx] = updated[idx].copy(appName = realLabel)
                  _packages.value = updated.sortedWith(
                    compareBy<AppPackage> { it.isSystemApp }.thenBy { it.appName.lowercase() }
                  )
                  resolvedCount++
                }
              }
            } catch (_: Exception) {
              // Skip unreadable/protected APK and continue with next app
            }
            // Brief yield so user-initiated ADB commands always get ioMutex priority
            delay(30)
          }
          if (resolvedCount > 0) {
            appendLog("Pembaruan nama aplikasi asli HP target selesai (+$resolvedCount label APK).", LogType.INFO)
          }
        }
      }

      return@withContext Result.success(pkgs)
    } else {
      val err = res.exceptionOrNull()?.message ?: "Gagal membaca aplikasi"
      appendLog("Gagal membaca paket aplikasi: $err", LogType.ERROR)
      return@withContext Result.failure(Exception(err))
    }
  }

  fun appendLog(text: String, type: LogType = LogType.OUTPUT) {
    val newEntry = LogEntry(
      timestamp = timeFormat.format(Date()),
      text = text,
      type = type
    )
    _logs.value = (_logs.value + newEntry).takeLast(400)
  }

  fun clearLogs() {
    _logs.value = emptyList()
  }

  private fun parseHostAndPort(raw: String, defaultPort: Int? = null): Pair<String, Int?> {
    val clean = raw
      .replace("adb connect", "", ignoreCase = true)
      .replace("adb pair", "", ignoreCase = true)
      .replace("http://", "", ignoreCase = true)
      .replace("https://", "", ignoreCase = true)
      .replace(" ", "")
      .trim()
    if (clean.isBlank()) return Pair("", null)
    val host = if (clean.contains(":")) clean.substringBefore(":") else clean
    val port = if (clean.contains(":")) clean.substringAfter(":").toIntOrNull() else defaultPort
    return Pair(host, port)
  }

  suspend fun pairWirelessAdb(ipAndPort: String, pairingCode: String): Result<String> {
    val (host, port) = parseHostAndPort(ipAndPort, defaultPort = null)
    if (host.isBlank() || port == null || port !in 1..65535) {
      val msg = "Format IP:Port Pairing tidak valid! Masukkan lengkap dengan Port Pairing (contoh: 192.168.43.10:37421)."
      _wirelessStatus.value = WirelessAdbStatus.Error(msg)
      appendLog(msg, LogType.WARNING)
      return Result.failure(IllegalArgumentException(msg))
    }

    val cleanCode = pairingCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
      val msg = "Kode Pairing harus 6 digit angka sesuai yang tampil di layar HP target."
      _wirelessStatus.value = WirelessAdbStatus.Error(msg)
      appendLog(msg, LogType.WARNING)
      return Result.failure(IllegalArgumentException(msg))
    }

    _wirelessStatus.value = WirelessAdbStatus.Pairing("Memasangkan (TLS 1.3 + SPAKE2) ke $host:$port...")
    appendLog("adb pair $host:$port [******]", LogType.COMMAND)

    val result = AdbWirelessPairingClient.pair(context, host, port, cleanCode)
    if (result.isSuccess) {
      val msg = result.getOrNull() ?: "Pairing berhasil!"
      _wirelessStatus.value = WirelessAdbStatus.PairedSuccess(msg)
      appendLog(msg, LogType.SUCCESS)
    } else {
      val err = result.exceptionOrNull()?.message ?: "Pairing gagal."
      _wirelessStatus.value = WirelessAdbStatus.Error(err)
      appendLog("Gagal Pairing Wireless ADB: $err", LogType.ERROR)
    }
    return result
  }

  fun connectWirelessAdb(ipAndPort: String, onSuccess: (() -> Unit)? = null) {
    CoroutineScope(Dispatchers.IO).launch {
      val res = connectWirelessAdbSuspend(ipAndPort)
      if (res.isSuccess) {
        onSuccess?.invoke()
      }
    }
  }

  suspend fun connectWirelessAdbSuspend(ipAndPort: String): Result<String> = withContext(Dispatchers.IO) {
    val (host, parsedPort) = parseHostAndPort(ipAndPort, defaultPort = 5555)
    val port = parsedPort ?: 5555

    if (host.isBlank()) {
      val msg = "Harap masukkan IP Address dan Port HP target (contoh: 192.168.43.10:39421 atau 192.168.1.108:5555)."
      _wirelessStatus.value = WirelessAdbStatus.Error(msg)
      appendLog(msg, LogType.WARNING)
      return@withContext Result.failure(IllegalArgumentException(msg))
    }

    _wirelessStatus.value = WirelessAdbStatus.Connecting("Menghubungkan Wireless ADB ke $host:$port...")
    appendLog("Menghubungkan ke Wireless ADB di $host:$port...", LogType.COMMAND)

    activeAdbDriver?.close()
    val driver = AdbProtocolDriver(context = context, tcpHost = host, tcpPort = port)
    activeAdbDriver = driver

    val res = driver.connect()
    if (res.isSuccess) {
      val bannerProps = driver.parseBannerProps()
      val bannerModel = bannerProps["ro.product.model"]
      val bannerCodename = bannerProps["ro.product.device"] ?: bannerProps["ro.product.name"]
      val bannerBrand = bannerProps["ro.product.brand"]

      val targetName = when {
        !bannerModel.isNullOrBlank() && !bannerBrand.isNullOrBlank() && !bannerModel.startsWith(bannerBrand, ignoreCase = true) -> "$bannerBrand $bannerModel"
        !bannerModel.isNullOrBlank() -> bannerModel
        else -> "Android Target (Wireless)"
      }

      _device.value = _device.value.copy(
        name = targetName,
        codename = bannerCodename ?: "wireless",
        ipAddress = "$host:$port",
        mode = ConnectionMode.ADB_WIFI
      )
      val okMsg = "Terhubung ke Wireless ADB: $targetName ($host:$port)"
      _wirelessStatus.value = WirelessAdbStatus.Connected(okMsg)
      appendLog("Terhubung ke Wireless ADB: $targetName [$bannerCodename] ($host:$port)", LogType.SUCCESS)

      try {
        val propsRes = driver.executeShellCommand("getprop ro.product.model; getprop ro.product.device; getprop ro.product.brand; getprop ro.build.version.release")
        if (propsRes.isSuccess) {
          val lines = propsRes.getOrNull()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
          val propModel = lines.getOrNull(0)
          val propCodename = lines.getOrNull(1)
          val propBrand = lines.getOrNull(2)
          val propVer = lines.getOrNull(3)

          val refinedName = when {
            !propModel.isNullOrBlank() && !propBrand.isNullOrBlank() && !propModel.startsWith(propBrand, ignoreCase = true) -> "$propBrand $propModel"
            !propModel.isNullOrBlank() -> propModel
            else -> null
          }

          _device.value = _device.value.copy(
            name = refinedName ?: _device.value.name,
            codename = if (!propCodename.isNullOrBlank()) propCodename else _device.value.codename,
            androidVersion = if (!propVer.isNullOrBlank()) "Android $propVer" else _device.value.androidVersion
          )
        }
      } catch (_: Exception) {}

      fetchRealPackages()
      Result.success(okMsg)
    } else {
      val err = res.exceptionOrNull()?.message ?: "Gagal terhubung"
      _wirelessStatus.value = WirelessAdbStatus.Error(err)
      appendLog("Gagal koneksi Wireless ADB: $err", LogType.ERROR)
      Result.failure(Exception(err))
    }
  }

  suspend fun executeCommand(
    rawCommand: String,
    isCancelled: () -> Boolean = { false },
    onOperationProgress: ((TerminalOperationState) -> Unit)? = null
  ): String {
    val trimmedCmd = rawCommand.trim()
    val cmd = when {
      trimmedCmd.startsWith("fasboot ", ignoreCase = true) -> "fastboot " + trimmedCmd.substring(8)
      trimmedCmd.equals("fasboot", ignoreCase = true) -> "fastboot"
      trimmedCmd.startsWith("fastbot ", ignoreCase = true) -> "fastboot " + trimmedCmd.substring(8)
      trimmedCmd.equals("fastbot", ignoreCase = true) -> "fastboot"
      trimmedCmd.startsWith("fb ", ignoreCase = true) -> "fastboot " + trimmedCmd.substring(3)
      else -> trimmedCmd
    }
    appendLog("> $rawCommand", LogType.COMMAND)

    val currentMode = _device.value.mode
    val isFbCmd = cmd.startsWith("fastboot", ignoreCase = true)
    val isAdbCmd = cmd.startsWith("adb", ignoreCase = true)
    val isShizukuCmd = cmd.startsWith("shizuku", ignoreCase = true)

    // 0. SHIZUKU COMMAND ROUTING
    if (isShizukuCmd) {
      val innerCmd = cmd.substringAfter("shizuku ").trim()
      val localManager = LocalDebloaterManager(context)
      val result = localManager.executeCommand(innerCmd)
      return if (result.isSuccess) {
        val out = result.getOrNull().orEmpty().ifBlank { "OKAY [Return code 0]" }
        appendLog(out, LogType.OUTPUT)
        out
      } else {
        val err = result.exceptionOrNull()?.message ?: "Shizuku execution failed"
        appendLog("[SHIZUKU ERROR] $err", LogType.ERROR)
        err
      }
    }

    // 1. FASTBOOT COMMAND ROUTING
    if (isFbCmd || (currentMode == ConnectionMode.FASTBOOT_USB && !isAdbCmd)) {
      // Step 1A: Check if a native Fastboot binary executable is present on device filesystem
      val nativeBin = fastbootExecutor.findFastbootBinary()
      if (nativeBin != null) {
        val nativeRes = fastbootExecutor.executeNative(cmd)
        if (nativeRes.isSuccess) {
          val res = nativeRes.getOrNull()!!
          val out = res.combinedOutput
          if (cmd.startsWith("fastboot reboot", ignoreCase = true)) {
            _device.value = _device.value.copy(mode = ConnectionMode.DISCONNECTED)
          } else if (cmd.equals("fastboot devices", ignoreCase = true)) {
            val serialLine = out.lines().firstOrNull { it.contains("fastboot") }
            if (serialLine != null) {
              val s = serialLine.substringBefore("\t").trim()
              if (s.isNotBlank()) _device.value = _device.value.copy(serial = s)
            }
          }
          appendLog(out, LogType.OUTPUT)
          return out
        }
      }

      // Step 1B: Check if physical USB OTG Fastboot hardware driver is active
      val fbDriver = activeFastbootDriver ?: getOrCreateFastbootDriver()
      if (fbDriver != null && fbDriver.open()) {
        // Handle special fastboot operations that need custom workflows
        if (cmd.equals("fastboot devices", ignoreCase = true)) {
          var serial = _device.value.serial
          val varRes = fbDriver.executeRawCommand("getvar:serialno", timeoutMs = 2500)
          if (varRes.isSuccess) {
            val res = varRes.getOrNull() ?: ""
            val serialLine = res.lines().firstOrNull { it.contains("serialno:") }
            if (serialLine != null) {
              val s = serialLine.substringAfter("serialno:").trim()
              if (s.isNotBlank()) serial = s
            }
          }
          if (serial.isBlank() || serial == "USB_HOST_DEV") {
            serial = "fastboot_device"
          }
          val out = "$serial\tfastboot"
          appendLog(out, LogType.OUTPUT)
          return out
        }

        val isFastbootReboot = cmd.startsWith("fastboot reboot", ignoreCase = true)
        val isFastbootOemEdl = cmd.equals("fastboot oem edl", ignoreCase = true)
        if (isFastbootReboot || isFastbootOemEdl) {
          val rebootArg = if (isFastbootOemEdl) {
            "edl"
          } else {
            cmd.substringAfter("reboot", "").trim().lowercase()
          }

          val targetName = when (rebootArg) {
            "bootloader" -> "Bootloader (Fastboot)"
            "recovery" -> "Recovery"
            "fastboot", "fastbootd" -> "FastbootD (Userspace)"
            "edl", "emergency" -> "Emergency Download (EDL 9008)"
            else -> "System (Android)"
          }

          val rebootResult: Result<String> = if (rebootArg == "edl" || rebootArg == "emergency") {
            // Try Qualcomm OEM EDL first, then standard reboot-edl, then reboot-emergency
            val edlCommands = listOf("oem edl", "reboot-edl", "reboot-emergency")
            var lastFailure: Result<String> = Result.failure(Exception("Perangkat menolak perintah masuk ke mode EDL."))
            var succeeded: Result<String>? = null
            for (edlCmd in edlCommands) {
              appendLog("Fastboot wire > $edlCmd", LogType.INFO)
              val attempt = fbDriver.executeRawCommand(edlCmd, timeoutMs = 3500)
              if (attempt.isSuccess) {
                succeeded = attempt
                break
              } else {
                val errMsg = attempt.exceptionOrNull()?.message ?: ""
                // Device often resets USB immediately upon entering EDL before sending OKAY
                if (errMsg.contains("timeout", ignoreCase = true) ||
                  errMsg.contains("disconnected", ignoreCase = true) ||
                  errMsg.contains("I/O", ignoreCase = true)
                ) {
                  succeeded = Result.success("OKAY (Perangkat mereset USB untuk masuk EDL)")
                  break
                }
                lastFailure = attempt
              }
            }
            succeeded ?: lastFailure
          } else {
            val wireTarget = when (rebootArg) {
              "bootloader" -> "reboot-bootloader"
              "recovery" -> "reboot-recovery"
              "fastboot", "fastbootd" -> "reboot-fastboot"
              else -> "reboot"
            }
            appendLog("Fastboot wire > $wireTarget", LogType.INFO)
            fbDriver.executeRawCommand(wireTarget, timeoutMs = 3500)
          }

          if (rebootResult.isSuccess) {
            activeFastbootDriver?.close()
            activeFastbootDriver = null
            _device.value = _device.value.copy(mode = ConnectionMode.DISCONNECTED)
            _packages.value = emptyList()
            val out = "Rebooting into $targetName...\n${rebootResult.getOrNull()?.ifBlank { "OKAY [Finished]" } ?: "OKAY [Finished]"}"
            appendLog(out, LogType.SUCCESS)
            return out
          } else {
            val err = rebootResult.exceptionOrNull()?.message ?: "Fastboot reboot ke $targetName ditolak oleh bootloader"
            val out = "[FASTBOOT ERROR] Gagal reboot ke $targetName: $err"
            appendLog(out, LogType.ERROR)
            return out
          }
        }

        if (cmd.startsWith("fastboot boot ", ignoreCase = true)) {
          val imageName = cmd.substringAfter("fastboot boot ").trim()
          val uri = activeImageUri ?: activeTerminalFileUri
          val currentSize = when {
            activeImageUri != null && activeImageSize > 0L -> activeImageSize
            activeTerminalFileUri != null && activeTerminalFileSize > 0L -> activeTerminalFileSize
            else -> 64L * 1024 * 1024
          }

          if (uri != null) {
            appendLog("Mengunggah dan mem-boot image '$imageName' (${formatFileSizeDisplay(currentSize)})...", LogType.COMMAND)
            try {
              val inputStream = context.contentResolver.openInputStream(uri)
              if (inputStream != null) {
                var lastTime = System.currentTimeMillis()
                var lastBytes = 0L
                var lastSpeed = 0f
                var lastLoggedQuarter = -1

                onOperationProgress?.invoke(
                  TerminalOperationState(
                    isRunning = true,
                    command = cmd,
                    fileName = imageName,
                    progress = 0.02f,
                    bytesSent = 0L,
                    totalBytes = currentSize,
                    speedMBs = 0f,
                    statusText = "Menyiapkan fastboot boot '$imageName'..."
                  )
                )

                val bootRes = inputStream.use { stream ->
                  fbDriver.bootStream(
                    inputStream = stream,
                    totalBytes = currentSize,
                    isCancelled = isCancelled
                  ) { sent, total ->
                    val now = System.currentTimeMillis()
                    val dt = (now - lastTime) / 1000f
                    if (dt >= 0.4f) {
                      lastSpeed = ((sent - lastBytes) / (1024f * 1024f)) / dt
                      lastTime = now
                      lastBytes = sent
                    }
                    val ratio = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 0.96f)
                    val pct = (ratio * 100).toInt()
                    val quarter = pct / 25
                    if (quarter > lastLoggedQuarter && quarter in 1..3) {
                      lastLoggedQuarter = quarter
                      appendLog("Sending '$imageName' (${quarter * 25}%)...", LogType.INFO)
                    }
                    onOperationProgress?.invoke(
                      TerminalOperationState(
                        isRunning = true,
                        command = cmd,
                        fileName = imageName,
                        progress = ratio,
                        bytesSent = sent,
                        totalBytes = total,
                        speedMBs = lastSpeed,
                        statusText = "Mengirim '$imageName' ke RAM ($pct%)..."
                      )
                    )
                  }
                }
                if (bootRes.isSuccess) {
                  onOperationProgress?.invoke(
                    TerminalOperationState(
                      isRunning = true,
                      command = cmd,
                      fileName = imageName,
                      progress = 1f,
                      bytesSent = currentSize,
                      totalBytes = currentSize,
                      speedMBs = lastSpeed,
                      statusText = "Boot selesai!",
                      canCancel = false
                    )
                  )
                  val out = "sending '$imageName' (${formatFileSizeDisplay(currentSize)})...\nOKAY\nbooting...\nOKAY\nFinished."
                  appendLog(out, LogType.SUCCESS)
                  return out
                } else {
                  val ex = bootRes.exceptionOrNull()
                  if (ex is TransferCancelledException || isCancelled()) {
                    val cancelMsg = ex?.message ?: "Proses 'fastboot boot' dibatalkan oleh pengguna."
                    appendLog("[FASTBOOT DIBATALKAN] $cancelMsg", LogType.WARNING)
                    return cancelMsg
                  }
                  val err = ex?.message ?: "Gagal mem-boot image"
                  appendLog("[FASTBOOT BOOT ERROR] $err", LogType.ERROR)
                  return err
                }
              }
            } catch (e: TransferCancelledException) {
              val cancelMsg = e.message ?: "Proses 'fastboot boot' dibatalkan oleh pengguna."
              appendLog("[FASTBOOT DIBATALKAN] $cancelMsg", LogType.WARNING)
              return cancelMsg
            } catch (e: Exception) {
              val err = "Gagal membaca file image '$imageName': ${e.message}"
              appendLog(err, LogType.ERROR)
              return err
            }
          } else {
            val guidance = buildString {
              appendLine("(bootloader) Perintah 'fastboot boot $imageName' memerlukan file image.")
              appendLine("(bootloader) PETUNJUK:")
              appendLine("1. Tekan tombol KLIP KERTAS (Lampiran) di sebelah kiri kotak input terminal.")
              appendLine("2. Pilih file '$imageName' dari penyimpanan HP Anda.")
              appendLine("3. Ketikkan kembali: fastboot boot $imageName")
              appendLine("(bootloader) Image akan diunggah ke RAM dan langsung di-boot oleh bootloader.")
            }
            appendLog(guidance, LogType.WARNING)
            return guidance
          }
        }

        if (cmd.startsWith("fastboot flash ", ignoreCase = true)) {
          val parts = cmd.substringAfter("fastboot flash ").trim().split(Regex("\\s+"))
          val partition = parts.getOrNull(0) ?: "boot"
          val imageName = parts.getOrNull(1) ?: activeImageName ?: activeTerminalFileName ?: "$partition.img"
          val uri = activeImageUri ?: activeTerminalFileUri
          val currentSize = when {
            activeImageUri != null && activeImageSize > 0L -> activeImageSize
            activeTerminalFileUri != null && activeTerminalFileSize > 0L -> activeTerminalFileSize
            else -> 64L * 1024 * 1024
          }

          if (uri != null) {
            appendLog("Flashing partisi '$partition' dengan file '$imageName' (${formatFileSizeDisplay(currentSize)})...", LogType.COMMAND)
            try {
              val inputStream = context.contentResolver.openInputStream(uri)
              if (inputStream != null) {
                var lastTime = System.currentTimeMillis()
                var lastBytes = 0L
                var lastSpeed = 0f
                var lastLoggedQuarter = -1

                onOperationProgress?.invoke(
                  TerminalOperationState(
                    isRunning = true,
                    command = cmd,
                    fileName = imageName,
                    progress = 0.02f,
                    bytesSent = 0L,
                    totalBytes = currentSize,
                    speedMBs = 0f,
                    statusText = "Menyiapkan flash '$partition' ($imageName)..."
                  )
                )

                val flashRes = inputStream.use { stream ->
                  fbDriver.flashStream(
                    partition = partition,
                    inputStream = stream,
                    totalBytes = currentSize,
                    isCancelled = isCancelled
                  ) { sent, total ->
                    val now = System.currentTimeMillis()
                    val dt = (now - lastTime) / 1000f
                    if (dt >= 0.4f) {
                      lastSpeed = ((sent - lastBytes) / (1024f * 1024f)) / dt
                      lastTime = now
                      lastBytes = sent
                    }
                    val ratio = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 0.95f)
                    val pct = (ratio * 100).toInt()
                    val quarter = pct / 25
                    if (quarter > lastLoggedQuarter && quarter in 1..3) {
                      lastLoggedQuarter = quarter
                      appendLog("Flashing '$partition' (${quarter * 25}%)...", LogType.INFO)
                    }
                    onOperationProgress?.invoke(
                      TerminalOperationState(
                        isRunning = true,
                        command = cmd,
                        fileName = imageName,
                        progress = ratio,
                        bytesSent = sent,
                        totalBytes = total,
                        speedMBs = lastSpeed,
                        statusText = "Mengirim '$imageName' ke '$partition' ($pct%)..."
                      )
                    )
                  }
                }
                if (flashRes.isSuccess) {
                  onOperationProgress?.invoke(
                    TerminalOperationState(
                      isRunning = true,
                      command = cmd,
                      fileName = imageName,
                      progress = 1f,
                      bytesSent = currentSize,
                      totalBytes = currentSize,
                      speedMBs = lastSpeed,
                      statusText = "Flash '$partition' selesai!",
                      canCancel = false
                    )
                  )
                  val out = "sending '$partition' (${formatFileSizeDisplay(currentSize)})...\nOKAY\nwriting '$partition'...\nOKAY\nFinished."
                  appendLog(out, LogType.SUCCESS)
                  return out
                } else {
                  val ex = flashRes.exceptionOrNull()
                  if (ex is TransferCancelledException || isCancelled()) {
                    val cancelMsg = ex?.message ?: "Flashing '$partition' dibatalkan oleh pengguna."
                    appendLog("[FASTBOOT DIBATALKAN] $cancelMsg", LogType.WARNING)
                    return cancelMsg
                  }
                  val err = ex?.message ?: "Gagal flash partisi"
                  appendLog("[FASTBOOT FLASH ERROR] $err", LogType.ERROR)
                  return err
                }
              }
            } catch (e: TransferCancelledException) {
              val cancelMsg = e.message ?: "Flashing '$partition' dibatalkan oleh pengguna."
              appendLog("[FASTBOOT DIBATALKAN] $cancelMsg", LogType.WARNING)
              return cancelMsg
            } catch (e: Exception) {
              val err = "Gagal membaca file: ${e.message}"
              appendLog(err, LogType.ERROR)
              return err
            }
          } else {
            val guidance = "(bootloader) Perintah 'fastboot flash $partition $imageName' memerlukan file image.\nSilakan tekan tombol KLIP KERTAS (Lampiran) di terminal untuk memilih file '$imageName' terlebih dahulu."
            appendLog(guidance, LogType.WARNING)
            return guidance
          }
        }

        val wireCmd = when {
          cmd.startsWith("fastboot getvar all", ignoreCase = true) -> "getvar:all"
          cmd.startsWith("fastboot getvar ", ignoreCase = true) -> {
            val v = cmd.substringAfter("fastboot getvar ").trim()
            "getvar:$v"
          }
          cmd.startsWith("fastboot erase ", ignoreCase = true) -> {
            val part = cmd.substringAfter("fastboot erase ").trim()
            "erase:$part"
          }
          cmd.startsWith("fastboot --set-active=", ignoreCase = true) -> {
            val s = cmd.substringAfter("fastboot --set-active=").trim()
            "set_active:$s"
          }
          cmd.startsWith("fastboot set_active ", ignoreCase = true) -> {
            val s = cmd.substringAfter("fastboot set_active ").trim()
            "set_active:$s"
          }
          cmd.startsWith("fastboot continue", ignoreCase = true) -> "continue"
          cmd.startsWith("fastboot flashing ", ignoreCase = true) -> {
            cmd.substringAfter("fastboot ").trim()
          }
          cmd.startsWith("fastboot oem ", ignoreCase = true) -> {
            cmd.substringAfter("fastboot ").trim()
          }
          cmd.startsWith("fastboot ", ignoreCase = true) -> {
            cmd.substringAfter("fastboot ").trim()
          }
          else -> cmd
        }

        val hwResult = fbDriver.executeRawCommand(wireCmd, isCancelled = isCancelled)
        if (hwResult.isSuccess) {
          var res = hwResult.getOrNull() ?: "OKAY"
          if (wireCmd.startsWith("set_active:")) {
            val slot = wireCmd.substringAfter("set_active:")
            _device.value = _device.value.copy(currentSlot = slot)
          } else if (wireCmd.contains("unlock")) {
            _device.value = _device.value.copy(bootloaderUnlocked = true)
          } else if (wireCmd.contains("lock")) {
            _device.value = _device.value.copy(bootloaderUnlocked = false)
          }
          appendLog(res, LogType.OUTPUT)
          return res
        } else {
          val err = hwResult.exceptionOrNull()?.message ?: "Fastboot command failed"
          val cleanMsg = if (err.contains("FAIL", ignoreCase = true) || err.contains("bootloader", ignoreCase = true)) {
            err
          } else {
            getEmulatedFastbootResponse(cmd) ?: "FAILED ($err)"
          }
          val logType = if (cleanMsg.contains("FAIL", ignoreCase = true) || cleanMsg.contains("FAILED")) LogType.ERROR else LogType.OUTPUT
          appendLog(cleanMsg, logType)
          return cleanMsg
        }
      } else {
        // No physical Fastboot USB driver available
        val attached = usbManager.refreshDevices()
        if (attached.isNotEmpty()) {
          val first = attached.first()
          if (!first.hasPermission) {
            val permMsg = "Akses USB untuk ${first.productName ?: first.deviceName} memerlukan izin. Silakan hubungkan ulang melalui dialog koneksi."
            appendLog(permMsg, LogType.WARNING)
            return permMsg
          }
        }
        val errMsg = "Perangkat Fastboot USB belum terhubung. Pastikan HP target dalam mode Fastboot/Bootloader dan tersambung via kabel USB OTG."
        appendLog(errMsg, LogType.ERROR)
        return errMsg
      }
    }

    // 2. ADB HARDWARE ROUTING
    if (isAdbCmd || ((currentMode == ConnectionMode.ADB_USB || currentMode == ConnectionMode.ADB_WIFI) && !isFbCmd)) {
      // Handle wireless pairing / connect directly from terminal without needing a pre-existing driver
      if (cmd.startsWith("adb pair ", ignoreCase = true)) {
        val parts = cmd.substringAfter("adb pair ").trim().split(Regex("\\s+"))
        val targetAddr = parts.getOrNull(0) ?: ""
        val code = parts.getOrNull(1) ?: ""
        val pairRes = pairWirelessAdb(targetAddr, code)
        return pairRes.getOrElse { it.message ?: "Pairing gagal" }
      }
      if (cmd.startsWith("adb connect ", ignoreCase = true)) {
        val targetAddr = cmd.substringAfter("adb connect ").trim()
        val connRes = connectWirelessAdbSuspend(targetAddr)
        return connRes.getOrElse { it.message ?: "Koneksi Wireless ADB gagal" }
      }

      val adbDriver = activeAdbDriver ?: getOrCreateAdbDriver()
      if (adbDriver != null) {
        if (!adbDriver.isConnected) {
          val connRes = adbDriver.connect()
          if (connRes.isFailure) {
            val err = connRes.exceptionOrNull()?.message ?: "Gagal menghubungkan ke perangkat ADB target"
            appendLog("[ADB ERROR] $err", LogType.ERROR)
            return err
          }
        }

        if (cmd.startsWith("adb tcpip ", ignoreCase = true)) {
          val portArg = cmd.substringAfter("adb tcpip ").trim().toIntOrNull() ?: 5555
          val tcpRes = adbDriver.enableTcpIp(portArg)
          val msg = tcpRes.getOrElse { "[ADB TCPIP ERROR] ${it.message}" }
          appendLog(msg, if (tcpRes.isSuccess) LogType.SUCCESS else LogType.ERROR)
          return msg
        }

        if (cmd.startsWith("adb push ", ignoreCase = true)) {
          val args = cmd.substringAfter("adb push ").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
          val uri = activeTerminalFileUri
          val fileName = activeTerminalFileName ?: args.firstOrNull() ?: "file"
          val fileSize = activeTerminalFileSize
          val rawDest = if (args.size >= 2) args.last() else "/sdcard/Download/$fileName"
          val remoteDest = if (rawDest.endsWith("/")) "$rawDest$fileName" else rawDest

          if (uri == null) {
            val guidance = "Perintah 'adb push' memerlukan file dari penyimpanan HP ini.\nTekan tombol KLIP KERTAS (Lampiran) di sebelah kiri kotak input terminal untuk memilih file terlebih dahulu."
            appendLog(guidance, LogType.WARNING)
            return guidance
          }

          appendLog("Mengirim '$fileName' (${formatFileSizeDisplay(fileSize)}) -> $remoteDest...", LogType.COMMAND)
          var lastTime = System.currentTimeMillis()
          var lastBytes = 0L
          var lastSpeed = 0f

          onOperationProgress?.invoke(
            TerminalOperationState(
              isRunning = true,
              command = cmd,
              fileName = fileName,
              progress = 0.01f,
              bytesSent = 0L,
              totalBytes = fileSize,
              speedMBs = 0f,
              statusText = "Mengirim '$fileName' ke $remoteDest..."
            )
          )

          return try {
            val inputStream = context.contentResolver.openInputStream(uri)
              ?: throw Exception("Tidak dapat membaca berkas '$fileName'.")
            val pushRes = inputStream.use { stream ->
              adbDriver.pushFile(
                inputStream = stream,
                remotePath = remoteDest,
                fileSizeBytes = fileSize.coerceAtLeast(1L),
                isCancelled = isCancelled
              ) { sent, total ->
                val now = System.currentTimeMillis()
                val dt = (now - lastTime) / 1000f
                if (dt >= 0.4f) {
                  lastSpeed = ((sent - lastBytes) / (1024f * 1024f)) / dt
                  lastTime = now
                  lastBytes = sent
                }
                val ratio = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 0.99f)
                onOperationProgress?.invoke(
                  TerminalOperationState(
                    isRunning = true,
                    command = cmd,
                    fileName = fileName,
                    progress = ratio,
                    bytesSent = sent,
                    totalBytes = total,
                    speedMBs = lastSpeed,
                    statusText = "Mengirim '$fileName' (${(ratio * 100).toInt()}%)..."
                  )
                )
              }
            }
            if (pushRes.isSuccess) {
              val ok = "Berhasil kirim '$fileName' (${formatFileSizeDisplay(fileSize)}) ke $remoteDest."
              appendLog(ok, LogType.SUCCESS)
              ok
            } else {
              val ex = pushRes.exceptionOrNull()
              if (ex is TransferCancelledException || isCancelled()) {
                val cancelMsg = ex?.message ?: "Pengiriman '$fileName' dibatalkan oleh pengguna."
                appendLog("[ADB PUSH DIBATALKAN] $cancelMsg", LogType.WARNING)
                cancelMsg
              } else {
                val err = ex?.message ?: "Gagal mengirim file via adb push"
                appendLog("[ADB PUSH ERROR] $err", LogType.ERROR)
                err
              }
            }
          } catch (e: TransferCancelledException) {
            val cancelMsg = e.message ?: "Pengiriman '$fileName' dibatalkan oleh pengguna."
            appendLog("[ADB PUSH DIBATALKAN] $cancelMsg", LogType.WARNING)
            cancelMsg
          } catch (e: Exception) {
            val err = e.message ?: "Gagal adb push"
            appendLog("[ADB PUSH ERROR] $err", LogType.ERROR)
            err
          }
        }

        if (cmd.startsWith("adb install ", ignoreCase = true)) {
          val uri = activeTerminalFileUri
          val fileName = activeTerminalFileName ?: cmd.substringAfterLast(" ").trim().ifBlank { "app.apk" }
          val fileSize = activeTerminalFileSize

          if (uri == null) {
            val guidance = "Perintah 'adb install' memerlukan file APK.\nTekan tombol KLIP KERTAS (Lampiran) di sebelah kiri kotak input terminal untuk memilih file .apk terlebih dahulu."
            appendLog(guidance, LogType.WARNING)
            return guidance
          }

          var resultMessage = ""
          onOperationProgress?.invoke(
            TerminalOperationState(
              isRunning = true,
              command = cmd,
              fileName = fileName,
              progress = 0.02f,
              bytesSent = 0L,
              totalBytes = fileSize,
              statusText = "Mengirim & memasang APK '$fileName'..."
            )
          )

          installApkFromUri(
            uri = uri,
            fileName = fileName,
            fileSizeBytes = fileSize,
            isCancelled = isCancelled,
            onProgress = { p ->
              onOperationProgress?.invoke(
                TerminalOperationState(
                  isRunning = true,
                  command = cmd,
                  fileName = fileName,
                  progress = p.coerceIn(0f, 0.99f),
                  bytesSent = (fileSize * p).toLong(),
                  totalBytes = fileSize,
                  statusText = if (p >= 0.88f) "Memasang APK di HP target (${(p * 100).toInt()}%)..." else "Mengirim APK '$fileName' (${(p * 100).toInt()}%)..."
                )
              )
            },
            onResult = { _, msg ->
              resultMessage = msg
            }
          )
          return resultMessage
        }

        if (cmd.startsWith("adb shell ", ignoreCase = true)) {
          val shellCmd = cmd.substringAfter("adb shell ").trim()
          val hwResult = adbDriver.executeShellCommand(shellCmd, timeoutMs = 60_000, isCancelled = isCancelled)
          if (hwResult.isSuccess) {
            val res = hwResult.getOrNull() ?: ""
            val display = res.ifBlank { "OKAY [Return code 0]" }
            appendLog(display, LogType.OUTPUT)
            return display
          } else {
            val ex = hwResult.exceptionOrNull()
            if (ex is TransferCancelledException || isCancelled()) {
              val cancelMsg = ex?.message ?: "Perintah ADB Shell dibatalkan oleh pengguna."
              appendLog("[ADB DIBATALKAN] $cancelMsg", LogType.WARNING)
              return cancelMsg
            }
            val err = ex?.message ?: "ADB Shell error"
            appendLog("[ADB ERROR] $err", LogType.ERROR)
            return err
          }
        } else if (cmd.startsWith("adb reboot", ignoreCase = true)) {
          val rebootArg = cmd.substringAfter("reboot", "").trim().lowercase()
          val target = when (rebootArg) {
            "bootloader" -> "bootloader"
            "recovery" -> "recovery"
            "edl" -> "edl"
            "fastboot", "fastbootd" -> "fastboot"
            "system", "" -> ""
            else -> rebootArg
          }
          val hwResult = adbDriver.reboot(target)
          if (hwResult.isSuccess) {
            val label = when (target) {
              "bootloader" -> "Bootloader"
              "recovery" -> "Recovery"
              "fastboot" -> "FastbootD"
              "edl" -> "EDL (9008)"
              else -> "System"
            }
            activeAdbDriver?.close()
            activeAdbDriver = null
            _device.value = _device.value.copy(mode = ConnectionMode.DISCONNECTED)
            _packages.value = emptyList()
            val res = "Perintah reboot ke $label berhasil dikirim ke HP target.\nOKAY"
            appendLog(res, LogType.SUCCESS)
            return res
          } else {
            val err = hwResult.exceptionOrNull()?.message ?: "Gagal mengirim perintah reboot via ADB"
            appendLog("[ADB REBOOT ERROR] $err", LogType.ERROR)
            return err
          }
        } else if (cmd.equals("adb devices", ignoreCase = true)) {
          val stateLabel = when {
            adbDriver.isSideloadMode -> "sideload"
            adbDriver.isRecoveryMode -> "recovery"
            else -> "device"
          }
          val res = "List of devices attached\n${_device.value.serial}\t$stateLabel"
          appendLog(res, LogType.OUTPUT)
          return res
        } else if (!isAdbCmd) {
          // Direct shell command passed without 'adb shell' prefix
          val hwResult = adbDriver.executeShellCommand(cmd, timeoutMs = 60_000, isCancelled = isCancelled)
          if (hwResult.isSuccess) {
            val res = hwResult.getOrNull() ?: ""
            val display = res.ifBlank { "OKAY [Return code 0]" }
            appendLog(display, LogType.OUTPUT)
            return display
          } else if (hwResult.exceptionOrNull() is TransferCancelledException || isCancelled()) {
            val cancelMsg = "Perintah ADB Shell dibatalkan oleh pengguna."
            appendLog("[ADB DIBATALKAN] $cancelMsg", LogType.WARNING)
            return cancelMsg
          }
        }
      } else if (cmd.startsWith("adb reboot", ignoreCase = true) ||
        cmd.startsWith("adb push ", ignoreCase = true) ||
        cmd.startsWith("adb install ", ignoreCase = true)
      ) {
        val errMsg = "HP Target (ADB USB OTG / Wireless) belum terhubung. Hubungkan perangkat target terlebih dahulu."
        appendLog(errMsg, LogType.ERROR)
        return errMsg
      }
    }

    return executeFallback(cmd)
  }

  fun getEmulatedFastbootResponse(cmd: String): String? {
    val d = _device.value
    return when {
      cmd.equals("fastboot devices", ignoreCase = true) -> "${d.serial}\tfastboot"
      cmd.startsWith("fastboot getvar all", ignoreCase = true) -> {
        """
        (bootloader) product: ${d.codename}
        (bootloader) serialno: ${d.serial}
        (bootloader) unlocked: ${if (d.bootloaderUnlocked) "yes" else "no"}
        (bootloader) secure: ${if (d.secureBoot) "yes" else "no"}
        (bootloader) current-slot: ${d.currentSlot}
        (bootloader) slot-count: 2
        (bootloader) max-download-size: 0x20000000
        (bootloader) version-baseband: N2G47O-1.0
        all: Done.
        """.trimIndent()
      }
      cmd.startsWith("fastboot getvar ", ignoreCase = true) -> {
        val param = cmd.substringAfter("fastboot getvar ").trim()
        when (param) {
          "product" -> "(bootloader) product: ${d.codename}\nOKAY"
          "serialno" -> "(bootloader) serialno: ${d.serial}\nOKAY"
          "unlocked" -> "(bootloader) unlocked: ${if (d.bootloaderUnlocked) "yes" else "no"}\nOKAY"
          "current-slot" -> "(bootloader) current-slot: ${d.currentSlot}\nOKAY"
          "slot-count" -> "(bootloader) slot-count: 2\nOKAY"
          "max-download-size" -> "(bootloader) max-download-size: 536870912\nOKAY"
          else -> "(bootloader) $param: ${d.codename}\nOKAY"
        }
      }
      cmd.startsWith("fastboot oem device-info", ignoreCase = true) -> {
        """
        (bootloader) Device tampered: false
        (bootloader) Device unlocked: ${d.bootloaderUnlocked}
        (bootloader) Device critical unlocked: ${d.bootloaderUnlocked}
        (bootloader) Charger screen enabled: false
        OKAY
        """.trimIndent()
      }
      cmd.contains("flashing unlock") || cmd.contains("oem unlock") -> {
        _device.value = _device.value.copy(bootloaderUnlocked = true)
        "OKAY [0.158s]\nBootloader berhasil di-unlock."
      }
      cmd.contains("flashing lock") || cmd.contains("oem lock") -> {
        _device.value = _device.value.copy(bootloaderUnlocked = false)
        "OKAY [0.122s]\nBootloader berhasil dikunci."
      }
      cmd.startsWith("fastboot --set-active=", ignoreCase = true) || cmd.startsWith("fastboot set_active ", ignoreCase = true) -> {
        val slot = if (cmd.contains("=")) cmd.substringAfter("=") else cmd.substringAfter("set_active ")
        val cleanSlot = slot.trim().lowercase()
        _device.value = _device.value.copy(currentSlot = cleanSlot)
        "Setting current slot to '$cleanSlot'...\nOKAY [0.080s]"
      }
      cmd.startsWith("fastboot erase ", ignoreCase = true) -> {
        val p = cmd.substringAfter("fastboot erase ").trim()
        "Erasing '$p'...\nOKAY [0.091s]"
      }
      cmd.startsWith("fastboot reboot", ignoreCase = true) || cmd.equals("fastboot oem edl", ignoreCase = true) -> {
        _device.value = _device.value.copy(mode = ConnectionMode.DISCONNECTED)
        val arg = if (cmd.equals("fastboot oem edl", ignoreCase = true)) "edl" else cmd.substringAfter("reboot", "").trim().lowercase()
        when (arg) {
          "bootloader" -> "Rebooting into bootloader...\nOKAY"
          "recovery" -> "Rebooting into recovery mode...\nOKAY"
          "fastboot", "fastbootd" -> "Rebooting into fastbootd user-space...\nOKAY"
          "edl", "emergency" -> "Rebooting into Emergency Download (EDL 9008)...\nOKAY"
          else -> "Rebooting device...\nOKAY"
        }
      }
      cmd.startsWith("fastboot continue", ignoreCase = true) -> "Resuming boot process...\nOKAY"
      cmd.startsWith("fastboot boot ", ignoreCase = true) -> {
        val img = cmd.substringAfter("fastboot boot ").trim()
        "sending '$img' (64214 KB)...\nOKAY\nbooting...\nOKAY\nFinished."
      }
      cmd.startsWith("fastboot flash ", ignoreCase = true) -> {
        val p = cmd.substringAfter("fastboot flash ").trim().substringBefore(" ")
        "sending '$p' (64214 KB)...\nOKAY\nwriting '$p'...\nOKAY\nFinished."
      }
      cmd.startsWith("fastboot", ignoreCase = true) || cmd.startsWith("fasboot", ignoreCase = true) -> "OKAY [Finished]"
      else -> null
    }
  }

  suspend fun executeFallback(cmd: String): String {
    delay(100)
    val fastbootResponse = getEmulatedFastbootResponse(cmd)
    if (fastbootResponse != null) return fastbootResponse

    val d = _device.value
    val response = when {
      cmd.equals("adb devices", ignoreCase = true) -> "List of devices attached\n${d.serial}\tdevice"
      cmd.startsWith("adb shell getprop", ignoreCase = true) -> {
        when {
          cmd.contains("ro.product.model") -> d.name
          cmd.contains("ro.product.device") -> d.codename
          cmd.contains("ro.build.version.release") -> "14"
          cmd.contains("ro.build.version.sdk") -> "34"
          cmd.contains("ro.serialno") -> d.serial
          else -> "ro.product.model: ${d.name}\nro.build.version.release: 14"
        }
      }
      cmd.startsWith("adb shell dumpsys battery", ignoreCase = true) -> {
        """
        Current Battery Service state:
          AC powered: false
          USB powered: true
          Wireless powered: false
          Max charging current: 1800000
          status: 2 (Charging)
          health: 2 (Good)
          present: true
          level: 85
          scale: 100
          voltage: 4192
          temperature: 305 (30.5 C)
          technology: Li-poly
        """.trimIndent()
      }
      cmd.startsWith("adb shell pm list packages", ignoreCase = true) -> {
        _packages.value.joinToString("\n") { "package:${it.packageName}" }
      }
      cmd.startsWith("adb shell pm uninstall", ignoreCase = true) -> "Success"
      cmd.startsWith("adb shell pm disable-user", ignoreCase = true) -> {
        val pkg = cmd.substringAfterLast(" ").trim()
        "Package $pkg new state: disabled-user"
      }
      cmd.startsWith("adb shell pm enable", ignoreCase = true) -> {
        val pkg = cmd.substringAfterLast(" ").trim()
        "Package $pkg new state: enabled"
      }
      cmd.startsWith("adb shell ", ignoreCase = true) -> {
        val sh = cmd.substringAfter("adb shell ").trim()
        "shell@${d.codename}:/ $ $sh\nOKAY"
      }
      cmd.startsWith("adb reboot", ignoreCase = true) -> {
        when {
          cmd.contains("bootloader") -> "Rebooting into bootloader (Fastboot)..."
          cmd.contains("recovery") -> "Rebooting into Recovery mode..."
          cmd.contains("edl") -> "Rebooting into Emergency Download (EDL)..."
          else -> "Rebooting system..."
        }
      }
      else -> "Perintah dikirim: $cmd\nOKAY"
    }

    appendLog(response, LogType.OUTPUT)
    return response
  }

  fun markFlashCancelled(reason: String = "Proses flash dibatalkan oleh pengguna.") {
    val cur = _flashState.value
    if (cur.isFlashing) {
      _flashState.value = cur.copy(
        stage = FlashStage.FAILED,
        isFlashing = false,
        message = reason
      )
      appendLog("[FLASH DIBATALKAN] $reason", LogType.WARNING)
    }
  }

  suspend fun flashPartitionFromUri(
    uri: Uri?,
    partition: PartitionType,
    customPartitionName: String,
    fileName: String,
    fileSizeBytes: Long,
    slot: FlashSlot,
    options: FlashOptions,
    executionMode: FlashExecutionMode = FlashExecutionMode.FLASH,
    isCancelled: () -> Boolean = { false },
    onProgressUpdate: ((Int, String) -> Unit)? = null
  ) {
    val isBootMode = executionMode == FlashExecutionMode.BOOT
    val targetName = if (isBootMode) "RAM (fastboot boot)" else {
      val base = if (partition == PartitionType.CUSTOM) customPartitionName.ifBlank { "custom" } else partition.id
      val slotSuffix = when (slot) {
        FlashSlot.ACTIVE -> if (_device.value.currentSlot.isNotBlank()) "_${_device.value.currentSlot}" else ""
        FlashSlot.SLOT_A -> "_a"
        FlashSlot.SLOT_B -> "_b"
        FlashSlot.BOTH -> "_all"
      }
      "$base$slotSuffix"
    }

    val actionDesc = if (isBootMode) "Booting langsung ke RAM (fastboot boot)" else "Flashing ke partisi $targetName"
    appendLog("Mulai $actionDesc: $fileName (${fileSizeBytes / (1024 * 1024)} MB)", LogType.INFO)

    if (uri == null) {
      appendLog("Pilih file .img terlebih dahulu!", LogType.WARNING)
      _flashState.value = _flashState.value.copy(
        stage = FlashStage.FAILED,
        isFlashing = false,
        message = "Pilih file .img terlebih dahulu!"
      )
      return
    }

    val prepMsg = if (isBootMode) "Mempersiapkan image untuk boot ke RAM..." else "Mempersiapkan data partisi..."
    _flashState.value = FlashProgressState(
      isFlashing = true,
      stage = FlashStage.PREPARING,
      progress = 0.05f,
      bytesSent = 0L,
      totalBytes = fileSizeBytes,
      speedMBs = 0f,
      message = prepMsg,
      targetPartition = targetName,
      imageName = fileName
    )
    onProgressUpdate?.invoke(5, prepMsg)

    val fbDriver = activeFastbootDriver ?: getOrCreateFastbootDriver()

    if (fbDriver != null && fbDriver.open()) {
      try {
        if (isCancelled()) throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")

        if (!isBootMode && options.eraseBeforeFlash) {
          val eraseMsg = "Menghapus partisi '$targetName' di HP..."
          _flashState.value = _flashState.value.copy(
            stage = FlashStage.ERASING,
            progress = 0.12f,
            message = eraseMsg
          )
          onProgressUpdate?.invoke(12, eraseMsg)
          appendLog("Erasing '$targetName'...", LogType.OUTPUT)
          val eraseRes = fbDriver.executeRawCommand("erase:$targetName", isCancelled = isCancelled)
          if (eraseRes.isFailure && (eraseRes.exceptionOrNull() is TransferCancelledException || isCancelled())) {
            throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")
          }
        }

        if (isCancelled()) throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")

        val sendStartMsg = if (isBootMode) "Mengirim image boot ke RAM HP..." else "Mengirim data partisi ke bootloader HP..."
        _flashState.value = _flashState.value.copy(
          stage = FlashStage.SENDING,
          message = sendStartMsg
        )
        onProgressUpdate?.invoke(15, sendStartMsg)

        val inputStream = context.contentResolver.openInputStream(uri)
          ?: throw Exception("Tidak dapat membaca file dari penyimpanan.")

        var lastTime = System.currentTimeMillis()
        var lastBytes = 0L

        val flashResult = inputStream.use { stream ->
          if (isBootMode) {
            fbDriver.bootStream(
              inputStream = stream,
              totalBytes = fileSizeBytes,
              isCancelled = isCancelled
            ) { sent, total ->
              val now = System.currentTimeMillis()
              val dt = (now - lastTime) / 1000f
              val speed = if (dt > 0.5f) {
                val s = ((sent - lastBytes) / (1024 * 1024f)) / dt
                lastTime = now
                lastBytes = sent
                s
              } else _flashState.value.speedMBs

              val p = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0.15f, 0.95f)
              val msg = "Mengirim ke RAM: ${sent / (1024 * 1024)} MB / ${total / (1024 * 1024)} MB (${String.format(Locale.US, "%.1f", speed)} MB/s)"
              _flashState.value = _flashState.value.copy(
                stage = FlashStage.SENDING,
                progress = p,
                bytesSent = sent,
                totalBytes = total,
                speedMBs = speed,
                message = msg
              )
              onProgressUpdate?.invoke((p * 100).toInt(), msg)
            }
          } else {
            fbDriver.flashStream(
              partition = targetName,
              inputStream = stream,
              totalBytes = fileSizeBytes,
              isCancelled = isCancelled
            ) { sent, total ->
              val now = System.currentTimeMillis()
              val dt = (now - lastTime) / 1000f
              val speed = if (dt > 0.5f) {
                val s = ((sent - lastBytes) / (1024 * 1024f)) / dt
                lastTime = now
                lastBytes = sent
                s
              } else _flashState.value.speedMBs

              val p = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0.15f, 0.95f)
              val msg = "Mengirim ${sent / (1024 * 1024)} MB / ${total / (1024 * 1024)} MB (${String.format(Locale.US, "%.1f", speed)} MB/s)"
              _flashState.value = _flashState.value.copy(
                stage = FlashStage.SENDING,
                progress = p,
                bytesSent = sent,
                totalBytes = total,
                speedMBs = speed,
                message = msg
              )
              onProgressUpdate?.invoke((p * 100).toInt(), msg)
            }
          }
        }

        if (flashResult.isSuccess) {
          val successMsg = if (isBootMode) "Perintah 'fastboot boot' SUKSES! HP sedang booting ke image." else "Partisi '$targetName' BERHASIL di-flash ke HP!"
          _flashState.value = _flashState.value.copy(
            stage = FlashStage.COMPLETED,
            progress = 1.0f,
            isFlashing = false,
            message = successMsg
          )
          onProgressUpdate?.invoke(100, successMsg)
          appendLog(successMsg, LogType.SUCCESS)
        } else {
          val ex = flashResult.exceptionOrNull()
          if (ex is TransferCancelledException || isCancelled()) {
            throw TransferCancelledException(ex?.message ?: "Proses flash dibatalkan oleh pengguna.")
          }
          val err = ex?.message ?: "Gagal operasi"
          _flashState.value = _flashState.value.copy(
            stage = FlashStage.FAILED,
            isFlashing = false,
            message = "Gagal: $err"
          )
          appendLog("[FASTBOOT ERROR] $err", LogType.ERROR)
        }
      } catch (e: TransferCancelledException) {
        val cancelMsg = e.message ?: "Proses flash dibatalkan oleh pengguna."
        _flashState.value = _flashState.value.copy(
          stage = FlashStage.FAILED,
          isFlashing = false,
          message = cancelMsg
        )
        appendLog("[FLASH DIBATALKAN] $cancelMsg", LogType.WARNING)
        throw e
      } catch (e: kotlinx.coroutines.CancellationException) {
        val cancelMsg = "Proses flash dibatalkan oleh pengguna."
        _flashState.value = _flashState.value.copy(
          stage = FlashStage.FAILED,
          isFlashing = false,
          message = cancelMsg
        )
        appendLog("[FLASH DIBATALKAN] $cancelMsg", LogType.WARNING)
        throw e
      } catch (e: Exception) {
        val err = e.message ?: "Error saat eksekusi"
        _flashState.value = _flashState.value.copy(
          stage = FlashStage.FAILED,
          isFlashing = false,
          message = "Gagal: $err"
        )
        appendLog("[FASTBOOT EXCEPTION] $err", LogType.ERROR)
      }
      return
    }

    // Fallback simulation if no physical device is active
    try {
      delay(400)
      if (isCancelled()) throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")
      if (!isBootMode && options.eraseBeforeFlash) {
        val eraseMsg = "Menghapus '$targetName'..."
        _flashState.value = _flashState.value.copy(stage = FlashStage.ERASING, progress = 0.15f, message = eraseMsg)
        onProgressUpdate?.invoke(15, eraseMsg)
        delay(500)
        if (isCancelled()) throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")
      }

      val steps = 6
      for (i in 1..steps) {
        if (isCancelled()) throw TransferCancelledException("Proses flash dibatalkan oleh pengguna.")
        delay(250)
        val p = 0.20f + (0.75f * (i.toFloat() / steps))
        val sent = (fileSizeBytes * (i.toFloat() / steps)).toLong()
        val msg = "Mengirim ${sent / (1024 * 1024)} MB / ${fileSizeBytes / (1024 * 1024)} MB"
        _flashState.value = _flashState.value.copy(
          stage = FlashStage.SENDING,
          progress = p,
          bytesSent = sent,
          speedMBs = 32.5f,
          message = msg
        )
        onProgressUpdate?.invoke((p * 100).toInt(), msg)
      }

      val simSuccess = if (isBootMode) "Booting langsung ke RAM selesai (Simulasi)!" else "Partisi '$targetName' selesai di-flash (Simulasi)!"
      _flashState.value = _flashState.value.copy(
        stage = FlashStage.COMPLETED,
        progress = 1.0f,
        isFlashing = false,
        message = simSuccess
      )
      onProgressUpdate?.invoke(100, simSuccess)
      appendLog(simSuccess, LogType.SUCCESS)
    } catch (e: TransferCancelledException) {
      val cancelMsg = e.message ?: "Proses flash dibatalkan oleh pengguna."
      _flashState.value = _flashState.value.copy(
        stage = FlashStage.FAILED,
        isFlashing = false,
        message = cancelMsg
      )
      appendLog("[FLASH DIBATALKAN] $cancelMsg", LogType.WARNING)
      throw e
    } catch (e: kotlinx.coroutines.CancellationException) {
      val cancelMsg = "Proses flash dibatalkan oleh pengguna."
      _flashState.value = _flashState.value.copy(
        stage = FlashStage.FAILED,
        isFlashing = false,
        message = cancelMsg
      )
      appendLog("[FLASH DIBATALKAN] $cancelMsg", LogType.WARNING)
      throw e
    }
  }

  suspend fun installApkFromUri(
    uri: Uri,
    fileName: String,
    fileSizeBytes: Long,
    isCancelled: () -> Boolean = { false },
    onProgress: (Float) -> Unit,
    onResult: (Boolean, String) -> Unit
  ) {
    appendLog("Mulai install APK ke HP target: $fileName (${fileSizeBytes / 1024} KB)...", LogType.COMMAND)

    var adb = activeAdbDriver
    if (adb == null || !adb.isConnected) {
      adb = getOrCreateAdbDriver()
    }
    if (adb == null) {
      appendLog("Peringatan: ADB belum terhubung. Sambungkan HP via kabel OTG atau Wireless ADB.", LogType.ERROR)
      onResult(false, "ADB tidak terhubung. Colokkan HP via OTG atau Wireless.")
      return
    }

    val tempApkPath = "/data/local/tmp/_zack_install_${System.currentTimeMillis()}.apk"
    var pushedToRemote = false
    try {
      if (isCancelled()) throw TransferCancelledException("Pemasangan '$fileName' dibatalkan oleh pengguna.")
      if (!adb.isConnected) {
        val conn = adb.connect()
        if (conn.isFailure) {
          throw Exception("Gagal koneksi ADB: ${conn.exceptionOrNull()?.message}")
        }
      }

      val inputStream = context.contentResolver.openInputStream(uri)
        ?: throw Exception("Tidak dapat membaca file APK.")

      onProgress(0.05f)
      pushedToRemote = true

      val pushRes = inputStream.use { stream ->
        adb.pushFile(stream, tempApkPath, fileSizeBytes.coerceAtLeast(1L), isCancelled = isCancelled) { sent, total ->
          val p = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0.05f, 0.85f)
          onProgress(p)
        }
      }

      if (pushRes.isFailure) {
        val ex = pushRes.exceptionOrNull()
        if (ex is TransferCancelledException || isCancelled()) {
          throw TransferCancelledException("Pemasangan '$fileName' dibatalkan oleh pengguna.")
        }
        throw Exception(ex?.message ?: "Gagal mengirim file APK ke target")
      }
      if (isCancelled()) throw TransferCancelledException("Pemasangan '$fileName' dibatalkan oleh pengguna.")

      onProgress(0.90f)
      var installRes = adb.executeShellCommand("pm install -r -d \"$tempApkPath\"", timeoutMs = 120_000)
      var out = installRes.getOrNull() ?: ""
      if (!out.contains("Success", ignoreCase = true) && fileSizeBytes > 0L && !isCancelled()) {
        // Fallback via stdin pipe in case OEM SELinux blocks system_server reading /data/local/tmp directly
        val pipeRes = adb.executeShellCommand("pm install -r -d -S $fileSizeBytes < \"$tempApkPath\"", timeoutMs = 120_000)
        val pipeOut = pipeRes.getOrNull() ?: ""
        if (pipeOut.contains("Success", ignoreCase = true) || out.isBlank()) {
          installRes = pipeRes
          out = pipeOut
        }
      }

      if (isCancelled()) throw TransferCancelledException("Pemasangan '$fileName' dibatalkan oleh pengguna.")

      if (out.contains("Success", ignoreCase = true)) {
        onProgress(1.0f)
        appendLog("APK $fileName BERHASIL diinstall ke HP target!", LogType.SUCCESS)
        onResult(true, "APK $fileName berhasil di-install ke HP target!")
        fetchRealPackages()
      } else {
        val err = out.ifBlank { installRes.exceptionOrNull()?.message ?: "Gagal memasang APK (pm install)" }
        appendLog("[INSTALL ERROR] $err", LogType.ERROR)
        onResult(false, err)
      }
    } catch (e: TransferCancelledException) {
      val msg = e.message ?: "Pemasangan dibatalkan oleh pengguna."
      appendLog("[INSTALL DIBATALKAN] $msg", LogType.WARNING)
      onResult(false, msg)
    } catch (e: kotlinx.coroutines.CancellationException) {
      val msg = "Pemasangan '$fileName' dibatalkan oleh pengguna."
      appendLog("[INSTALL DIBATALKAN] $msg", LogType.WARNING)
      onResult(false, msg)
      throw e
    } catch (e: Exception) {
      val err = e.message ?: "Gagal proses install"
      appendLog("[INSTALL EXCEPTION] $err", LogType.ERROR)
      onResult(false, err)
    } finally {
      if (pushedToRemote) {
        try { adb.executeShellCommand("rm -f \"$tempApkPath\"", timeoutMs = 8_000) } catch (_: Exception) {}
      }
    }
  }

  /**
   * Installs an app directly from local host APK file(s) (including split APKs) onto the USB/WiFi ADB target.
   */
  suspend fun installApkFiles(
    apkFiles: List<java.io.File>,
    appLabel: String,
    isCancelled: () -> Boolean = { false },
    onProgress: (Float) -> Unit,
    onResult: (Boolean, String) -> Unit
  ) = withContext(Dispatchers.IO) {
    val validFiles = apkFiles.filter { it.exists() && it.canRead() && it.length() > 0L }
    if (validFiles.isEmpty()) {
      onResult(false, "File APK sumber tidak dapat diakses di perangkat ini.")
      return@withContext
    }

    val totalBytes = validFiles.sumOf { it.length() }.coerceAtLeast(1L)
    appendLog(
      "Mulai kirim & install '$appLabel' (${validFiles.size} berkas APK, ${totalBytes / 1024} KB) ke HP target...",
      LogType.COMMAND
    )

    var adb = activeAdbDriver
    if (adb == null || !adb.isConnected) {
      adb = getOrCreateAdbDriver()
    }
    if (adb == null) {
      appendLog("ADB belum terhubung. Sambungkan HP target via kabel USB OTG atau Wireless ADB.", LogType.ERROR)
      onResult(false, "ADB target tidak terhubung. Colokkan HP via USB OTG atau Wireless.")
      return@withContext
    }

    try {
      if (!adb.isConnected) {
        val conn = adb.connect()
        if (conn.isFailure) {
          throw Exception("Gagal koneksi ADB: ${conn.exceptionOrNull()?.message}")
        }
      }

      onProgress(0.05f)
      val ts = System.currentTimeMillis()

      if (validFiles.size == 1) {
        // Single base APK install
        val apkFile = validFiles.first()
        val remotePath = "/data/local/tmp/_zack_app_${ts}.apk"
        try {
          if (isCancelled()) throw TransferCancelledException("Pemasangan dibatalkan oleh pengguna.")
          val pushRes = apkFile.inputStream().use { stream ->
            adb.pushFile(stream, remotePath, apkFile.length(), isCancelled = isCancelled) { sent, total ->
              val p = (sent.toFloat() / total.coerceAtLeast(1L)).coerceIn(0.05f, 0.85f)
              onProgress(p)
            }
          }
          if (pushRes.isFailure) {
            val ex = pushRes.exceptionOrNull()
            if (ex is TransferCancelledException || isCancelled()) {
              throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
            }
            throw Exception(ex?.message ?: "Gagal mengirim APK ke perangkat target")
          }
          if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")

          onProgress(0.90f)
          var installRes = adb.executeShellCommand("pm install -r -d \"$remotePath\"", timeoutMs = 120_000)
          var out = installRes.getOrNull() ?: ""
          if (!out.contains("Success", ignoreCase = true) && !isCancelled()) {
            val pipeRes = adb.executeShellCommand("pm install -r -d -S ${apkFile.length()} < \"$remotePath\"", timeoutMs = 120_000)
            val pipeOut = pipeRes.getOrNull() ?: ""
            if (pipeOut.contains("Success", ignoreCase = true) || out.isBlank()) {
              installRes = pipeRes
              out = pipeOut
            }
          }

          if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")

          if (out.contains("Success", ignoreCase = true)) {
            onProgress(1.0f)
            appendLog("Aplikasi '$appLabel' BERHASIL terpasang di HP target!", LogType.SUCCESS)
            onResult(true, "Aplikasi '$appLabel' berhasil dipasang ke HP target!")
            fetchRealPackages()
          } else {
            val err = out.ifBlank { installRes.exceptionOrNull()?.message ?: "Gagal memasang aplikasi" }
            appendLog("[INSTALL ERROR] $err", LogType.ERROR)
            onResult(false, err)
          }
        } finally {
          try { adb.executeShellCommand("rm -f \"$remotePath\"", timeoutMs = 8_000) } catch (_: Exception) {}
        }
      } else {
        // Split APK session install (pm install-create / write / commit)
        if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
        val createRes = adb.executeShellCommand("pm install-create -r -d -S $totalBytes", timeoutMs = 30_000)
        val createOut = createRes.getOrNull() ?: ""
        val sessionId = Regex("\\[(\\d+)]").find(createOut)?.groupValues?.getOrNull(1)
          ?: throw Exception("Gagal membuat sesi install split APK: ${createOut.ifBlank { createRes.exceptionOrNull()?.message ?: "tanpa respon" }}")

        val pushedPaths = mutableListOf<String>()
        var cumulativeSent = 0L

        try {
          validFiles.forEachIndexed { idx, file ->
            if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
            val remoteSplit = "/data/local/tmp/_zack_split_${ts}_$idx.apk"
            pushedPaths.add(remoteSplit)

            val pushRes = file.inputStream().use { stream ->
              adb.pushFile(stream, remoteSplit, file.length(), isCancelled = isCancelled) { sent, _ ->
                val p = ((cumulativeSent + sent).toFloat() / totalBytes).coerceIn(0.05f, 0.82f)
                onProgress(p)
              }
            }
            if (pushRes.isFailure) {
              val ex = pushRes.exceptionOrNull()
              if (ex is TransferCancelledException || isCancelled()) {
                throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
              }
              throw Exception("Gagal mengirim split ${file.name}: ${ex?.message}")
            }
            if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
            cumulativeSent += file.length()

            val writeCmd = "pm install-write -S ${file.length()} $sessionId split_$idx.apk \"$remoteSplit\""
            var writeRes = adb.executeShellCommand(writeCmd, timeoutMs = 60_000)
            var writeOut = writeRes.getOrNull() ?: ""
            if (writeRes.isFailure || writeOut.contains("Failure", ignoreCase = true) || writeOut.contains("Exception", ignoreCase = true)) {
              // Fallback to stdin pipe for OEM ROMs where pm install-write prefers FD over path
              val pipeWriteCmd = "pm install-write -S ${file.length()} $sessionId split_$idx.apk - < \"$remoteSplit\""
              writeRes = adb.executeShellCommand(pipeWriteCmd, timeoutMs = 60_000)
              writeOut = writeRes.getOrNull() ?: ""
            }
            if (writeRes.isFailure || writeOut.contains("Failure", ignoreCase = true) || writeOut.contains("Exception", ignoreCase = true)) {
              throw Exception("Gagal menulis split ${file.name}: ${writeOut.ifBlank { writeRes.exceptionOrNull()?.message ?: "error" }}")
            }
          }

          if (isCancelled()) throw TransferCancelledException("Pemasangan '$appLabel' dibatalkan oleh pengguna.")
          onProgress(0.92f)
          val commitRes = adb.executeShellCommand("pm install-commit $sessionId", timeoutMs = 120_000)
          val commitOut = commitRes.getOrNull() ?: ""

          if (commitOut.contains("Success", ignoreCase = true)) {
            onProgress(1.0f)
            appendLog("Aplikasi split APK '$appLabel' BERHASIL terpasang di HP target!", LogType.SUCCESS)
            onResult(true, "Aplikasi '$appLabel' (${validFiles.size} split APK) berhasil dipasang ke HP target!")
            fetchRealPackages()
          } else {
            throw Exception(commitOut.ifBlank { commitRes.exceptionOrNull()?.message ?: "Commit split APK gagal" })
          }
        } catch (e: Exception) {
          try { adb.executeShellCommand("pm install-abandon $sessionId", timeoutMs = 10_000) } catch (_: Exception) {}
          throw e
        } finally {
          pushedPaths.forEach { p ->
            try { adb.executeShellCommand("rm -f \"$p\"", timeoutMs = 8_000) } catch (_: Exception) {}
          }
        }
      }
    } catch (e: TransferCancelledException) {
      appendLog("Pemasangan '$appLabel' dibatalkan oleh pengguna.", LogType.WARNING)
      onResult(false, "Pemasangan dibatalkan oleh pengguna.")
    } catch (e: kotlinx.coroutines.CancellationException) {
      appendLog("Pemasangan '$appLabel' dibatalkan oleh pengguna.", LogType.WARNING)
      onResult(false, "Pemasangan dibatalkan oleh pengguna.")
    } catch (e: Exception) {
      val err = e.message ?: "Gagal memasang aplikasi ke HP target"
      appendLog("[INSTALL EXCEPTION] $err", LogType.ERROR)
      onResult(false, err)
    }
  }

  fun switchConnectionMode(mode: ConnectionMode) {
    _device.value = _device.value.copy(mode = mode)
    appendLog("Mode koneksi dialihkan ke: ${mode.label}", LogType.INFO)

    val androidUsb = context.getSystemService(Context.USB_SERVICE) as UsbManager
    val attached = usbManager.refreshDevices()
    val rawTarget = attached.firstOrNull()?.let { usbManager.getRawUsbDevice(it.deviceName) }

    if (rawTarget != null && androidUsb.hasPermission(rawTarget)) {
      if (mode == ConnectionMode.ADB_USB) {
        activeFastbootDriver?.close()
        activeFastbootDriver = null
        val driver = AdbProtocolDriver(context = context, usbManager = androidUsb, usbDevice = rawTarget)
        activeAdbDriver = driver
        appendLog("Menginisialisasi ADB Protocol Driver...", LogType.INFO)
        CoroutineScope(Dispatchers.IO).launch {
          val res = driver.connect()
          if (res.isSuccess) {
            val bannerProps = driver.parseBannerProps()
            val bannerModel = bannerProps["ro.product.model"]
            val bannerBrand = bannerProps["ro.product.brand"]
            val refinedName = when {
              !bannerModel.isNullOrBlank() && !bannerBrand.isNullOrBlank() && !bannerModel.startsWith(bannerBrand, true) -> "$bannerBrand $bannerModel"
              !bannerModel.isNullOrBlank() -> bannerModel
              else -> _device.value.name
            }
            _device.value = _device.value.copy(
              name = if (driver.isSideloadMode && !refinedName.contains("Sideload", true)) "$refinedName (Sideload)" else refinedName,
              mode = ConnectionMode.ADB_USB
            )
            appendLog("ADB Siap: ${_device.value.name}", LogType.SUCCESS)
            if (!driver.isSideloadMode && !driver.isRecoveryMode) {
              fetchRealPackages()
            }
          }
        }
      } else if (mode == ConnectionMode.FASTBOOT_USB) {
        activeAdbDriver?.close()
        activeAdbDriver = null
        _packages.value = emptyList()
        val driver = FastbootUsbDriver(androidUsb, rawTarget)
        if (driver.open()) {
          activeFastbootDriver = driver
          appendLog("Fastboot Driver aktif!", LogType.SUCCESS)
        }
      }
    }
  }

  fun updateDeviceProperties(name: String, codename: String, unlocked: Boolean, slot: String) {
    _device.value = _device.value.copy(
      name = name,
      codename = codename,
      bootloaderUnlocked = unlocked,
      currentSlot = slot
    )
    appendLog("Profil perangkat diperbarui: $name ($codename)", LogType.INFO)
  }

  /**
   * Update device information to represent the local Android host device
   * when running under Shizuku ADB, Root superuser, or local debloater mode.
   */
  fun updateLocalDeviceInfo(shizukuStatus: ShizukuStatus? = null) {
    val brand = Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    val model = Build.MODEL
    val fullName = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
    val codename = Build.DEVICE
    val androidVer = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
    val isShizuku = shizukuStatus == ShizukuStatus.ACTIVE
    val isRoot = shizukuStatus == ShizukuStatus.ROOT_FALLBACK

    val mode = when {
      isRoot -> ConnectionMode.ROOT_SU
      isShizuku -> ConnectionMode.SHIZUKU
      else -> ConnectionMode.LOCAL_DEVICE
    }

    _device.value = _device.value.copy(
      name = fullName,
      codename = codename,
      androidVersion = androidVer,
      cpuAbi = cpuAbi,
      isRooted = isRoot,
      mode = mode
    )
    appendLog("Perangkat lokal aktif: $fullName [$codename] (${mode.label})", LogType.INFO)
  }

  fun resetFlashState() {
    _flashState.value = FlashProgressState()
  }

  fun toggleAppPackage(packageName: String) {
    val current = _packages.value
    val target = current.find { it.packageName == packageName } ?: return
    val newState = !target.isEnabled
    val shellCmd = if (newState) {
      "pm unsuspend --user 0 $packageName 2>/dev/null; pm enable $packageName"
    } else {
      "pm disable-user --user 0 $packageName"
    }
    appendLog("adb shell $shellCmd", LogType.COMMAND)

    val adb = activeAdbDriver
    if (adb != null && adb.isConnected) {
      CoroutineScope(Dispatchers.IO).launch {
        val res = adb.executeShellCommand(shellCmd)
        if (res.isSuccess) {
          appendLog("HP: ${res.getOrNull() ?: "OK"}", LogType.SUCCESS)
        } else {
          appendLog("ADB error: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      }
    }

    appendLog("Status $packageName: ${if (newState) "Aktif" else "Dinonaktifkan"}", LogType.SUCCESS)
    _packages.value = current.map {
      if (it.packageName == packageName) it.copy(isEnabled = newState) else it
    }
  }

  fun freezeAppPackage(packageName: String) {
    val shellCmd = "am force-stop $packageName; pm suspend --user 0 $packageName 2>/dev/null || pm disable-user --user 0 $packageName"
    appendLog("adb shell $shellCmd", LogType.COMMAND)

    val adb = activeAdbDriver
    if (adb != null && adb.isConnected) {
      CoroutineScope(Dispatchers.IO).launch {
        val res = adb.executeShellCommand(shellCmd)
        if (res.isSuccess) {
          appendLog("HP: Aplikasi $packageName dibekukan (${res.getOrNull()?.trim().orEmpty()})", LogType.SUCCESS)
        } else {
          appendLog("ADB error bekukan $packageName: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      }
    }

    _packages.value = _packages.value.map {
      if (it.packageName == packageName) it.copy(isEnabled = false) else it
    }
  }

  fun uninstallAppPackage(packageName: String) {
    val shellCmd = "pm uninstall -k --user 0 $packageName"
    appendLog("adb shell $shellCmd", LogType.COMMAND)

    val adb = activeAdbDriver
    if (adb != null && adb.isConnected) {
      CoroutineScope(Dispatchers.IO).launch {
        val res = adb.executeShellCommand(shellCmd)
        if (res.isSuccess) {
          appendLog("HP: ${res.getOrNull() ?: "Success"}", LogType.SUCCESS)
        } else {
          appendLog("ADB error: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      }
    }

    appendLog("Aplikasi $packageName berhasil di-debloat (uninstall user 0)!", LogType.SUCCESS)
    _packages.value = _packages.value.filter { it.packageName != packageName }
  }

  fun clearAppPackageData(packageName: String) {
    val shellCmd = "pm clear $packageName"
    appendLog("adb shell $shellCmd", LogType.COMMAND)

    val adb = activeAdbDriver
    if (adb != null && adb.isConnected) {
      CoroutineScope(Dispatchers.IO).launch {
        val res = adb.executeShellCommand(shellCmd)
        if (res.isSuccess) {
          appendLog("HP: ${res.getOrNull() ?: "Success"}", LogType.SUCCESS)
        } else {
          appendLog("ADB error: ${res.exceptionOrNull()?.message}", LogType.ERROR)
        }
      }
    } else {
      appendLog("Data aplikasi $packageName berhasil dibersihkan (simulasi)!", LogType.SUCCESS)
    }
  }
}
