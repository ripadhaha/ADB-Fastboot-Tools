package com.example.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.example.model.PhysicalUsbDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UsbHardwareManager(
  private val context: Context,
  private val onDeviceConnected: (UsbDevice) -> Unit,
  private val onDeviceDisconnected: (UsbDevice) -> Unit,
  private val onPermissionResult: (UsbDevice, Boolean) -> Unit
) {
  companion object {
    const val ACTION_USB_PERMISSION = "com.adb.fastboot.tools.USB_PERMISSION"
  }

  private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager

  private val _attachedDevices = MutableStateFlow<List<PhysicalUsbDevice>>(emptyList())
  val attachedDevices: StateFlow<List<PhysicalUsbDevice>> = _attachedDevices.asStateFlow()

  private val usbReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      val action = intent.action
      when (action) {
        UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
          val device = getDeviceFromIntent(intent)
          if (device != null) {
            refreshDevices()
            onDeviceConnected(device)
          }
        }
        UsbManager.ACTION_USB_DEVICE_DETACHED -> {
          val device = getDeviceFromIntent(intent)
          if (device != null) {
            refreshDevices()
            onDeviceDisconnected(device)
          }
        }
        ACTION_USB_PERMISSION -> {
          val device = getDeviceFromIntent(intent)
          val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
          if (device != null) {
            refreshDevices()
            onPermissionResult(device, granted)
          }
        }
      }
    }
  }

  @Suppress("DEPRECATION")
  private fun getDeviceFromIntent(intent: Intent): UsbDevice? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    } else {
      intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
    }
  }

  fun register() {
    val filter = IntentFilter().apply {
      addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
      addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
      addAction(ACTION_USB_PERMISSION)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      context.registerReceiver(usbReceiver, filter, Context.RECEIVER_EXPORTED)
    } else {
      context.registerReceiver(usbReceiver, filter)
    }
    refreshDevices()
  }

  fun unregister() {
    try {
      context.unregisterReceiver(usbReceiver)
    } catch (_: Exception) {}
  }

  fun refreshDevices(): List<PhysicalUsbDevice> {
    val manager = usbManager ?: return emptyList()
    val deviceList = manager.deviceList ?: emptyMap()
    val list = mutableListOf<PhysicalUsbDevice>()

    for ((_, usbDev) in deviceList) {
      var hasAdbInterface = false
      var hasFastbootInterface = false
      var hasGenericVendorBulk = false

      for (i in 0 until usbDev.interfaceCount) {
        val iface = usbDev.getInterface(i)
        val cls = iface.interfaceClass
        val subCls = iface.interfaceSubclass
        val proto = iface.interfaceProtocol

        // ADB specification: Class 255 (0xFF), Subclass 66 (0x42), Protocol 1 (0x01)
        if (cls == 255 && subCls == 66 && proto == 1) {
          hasAdbInterface = true
        }
        // Fastboot specification: Class 255 (0xFF), Subclass 66 (0x42), Protocol 3 (0x03)
        else if (cls == 255 && subCls == 66 && proto == 3) {
          hasFastbootInterface = true
        } else {
          var hasBulkIn = false
          var hasBulkOut = false
          for (j in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(j)
            if (ep.type == android.hardware.usb.UsbConstants.USB_ENDPOINT_XFER_BULK) {
              if (ep.direction == android.hardware.usb.UsbConstants.USB_DIR_IN) hasBulkIn = true
              if (ep.direction == android.hardware.usb.UsbConstants.USB_DIR_OUT) hasBulkOut = true
            }
          }
          if (hasBulkIn && hasBulkOut && (cls == 255 || cls == 0)) {
            hasGenericVendorBulk = true
          }
        }
      }

      // ADB takes precedence: if device presents an ADB interface, it is running Android OS, NOT in bootloader.
      val isAdb = hasAdbInterface
      val isFastboot = !hasAdbInterface && (hasFastbootInterface || (hasGenericVendorBulk && usbDev.interfaceCount <= 2))

      val hasPerm = manager.hasPermission(usbDev)

      list.add(
        PhysicalUsbDevice(
          deviceName = usbDev.deviceName,
          vendorId = usbDev.vendorId,
          productId = usbDev.productId,
          manufacturerName = try { usbDev.manufacturerName } catch (_: Exception) { null },
          productName = try { usbDev.productName } catch (_: Exception) { null },
          serialNumber = try { usbDev.serialNumber } catch (_: Exception) { null },
          interfaceCount = usbDev.interfaceCount,
          isAdbCompatible = isAdb,
          isFastbootCompatible = isFastboot,
          hasPermission = hasPerm
        )
      )
    }

    _attachedDevices.value = list
    return list
  }

  private var lastRequestedDeviceKey: String? = null
  private var lastRequestedTimestamp: Long = 0L

  fun requestPermission(rawDeviceName: String, force: Boolean = false) {
    val manager = usbManager ?: return
    val device = manager.deviceList.values.find { it.deviceName == rawDeviceName } ?: return

    if (manager.hasPermission(device)) {
      // Already granted! Never prompt again.
      onPermissionResult(device, true)
      return
    }

    val devKey = "${device.vendorId}:${device.productId}"
    val now = System.currentTimeMillis()
    if (!force && devKey == lastRequestedDeviceKey && (now - lastRequestedTimestamp) < 8000) {
      // Cooldown active to prevent infinite USB permission request dialog loops
      return
    }
    lastRequestedDeviceKey = devKey
    lastRequestedTimestamp = now

    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    } else {
      PendingIntent.FLAG_UPDATE_CURRENT
    }
    val permissionIntent = PendingIntent.getBroadcast(
      context,
      0,
      Intent(ACTION_USB_PERMISSION).apply {
        setPackage(context.packageName)
      },
      flags
    )
    manager.requestPermission(device, permissionIntent)
  }

  fun getRawUsbDevice(rawDeviceName: String): UsbDevice? {
    return usbManager?.deviceList?.values?.find { it.deviceName == rawDeviceName }
  }

  fun getUsbManager(): UsbManager? = usbManager

  fun createFastbootDriver(rawDevice: UsbDevice): FastbootUsbDriver? {
    val manager = usbManager ?: return null
    return FastbootUsbDriver(manager, rawDevice)
  }

  fun createAdbDriver(rawDevice: UsbDevice): AdbProtocolDriver? {
    val manager = usbManager ?: return null
    return AdbProtocolDriver(context, manager, rawDevice)
  }
}
