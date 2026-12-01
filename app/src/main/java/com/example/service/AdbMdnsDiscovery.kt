package com.example.service

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address

enum class WirelessAdbServiceType {
  PAIRING,
  CONNECT
}

data class DiscoveredWirelessAdbService(
  val serviceName: String,
  val host: String,
  val port: Int,
  val type: WirelessAdbServiceType
) {
  val address: String get() = "$host:$port"
}

/**
 * Discovers Android 11+ Wireless Debugging services on the local Wi-Fi / Hotspot network
 * via mDNS (NsdManager):
 * - `_adb-tls-pairing._tcp.` -> active Pairing Port (when 6-digit pairing dialog is open on target)
 * - `_adb-tls-connect._tcp.` -> active Connect Port (when Wireless Debugging is toggled ON)
 */
class AdbMdnsDiscovery(context: Context) {

  companion object {
    private const val TAG = "AdbMdnsDiscovery"
    private const val TYPE_PAIRING = "_adb-tls-pairing._tcp."
    private const val TYPE_CONNECT = "_adb-tls-connect._tcp."
  }

  private val nsdManager: NsdManager? =
    context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

  private val _services = MutableStateFlow<List<DiscoveredWirelessAdbService>>(emptyList())
  val services: StateFlow<List<DiscoveredWirelessAdbService>> = _services.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private var pairingListener: NsdManager.DiscoveryListener? = null
  private var connectListener: NsdManager.DiscoveryListener? = null
  private val lock = Any()

  fun startDiscovery() {
    val mgr = nsdManager ?: return
    synchronized(lock) {
      stopDiscoveryLocked()
      _services.value = emptyList()
      _isScanning.value = true

      val pListener = createDiscoveryListener(WirelessAdbServiceType.PAIRING)
      val cListener = createDiscoveryListener(WirelessAdbServiceType.CONNECT)
      pairingListener = pListener
      connectListener = cListener

      try {
        mgr.discoverServices(TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pListener)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to start pairing mDNS scan: ${e.message}")
      }
      try {
        mgr.discoverServices(TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, cListener)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to start connect mDNS scan: ${e.message}")
      }
    }
  }

  fun stopDiscovery() {
    synchronized(lock) {
      stopDiscoveryLocked()
    }
  }

  private fun stopDiscoveryLocked() {
    val mgr = nsdManager
    pairingListener?.let {
      try { mgr?.stopServiceDiscovery(it) } catch (_: Exception) {}
    }
    connectListener?.let {
      try { mgr?.stopServiceDiscovery(it) } catch (_: Exception) {}
    }
    pairingListener = null
    connectListener = null
    _isScanning.value = false
  }

  private fun createDiscoveryListener(serviceType: WirelessAdbServiceType): NsdManager.DiscoveryListener {
    return object : NsdManager.DiscoveryListener {
      override fun onStartDiscoveryFailed(regType: String?, errorCode: Int) {
        Log.w(TAG, "mDNS start failed ($regType): code=$errorCode")
      }

      override fun onStopDiscoveryFailed(regType: String?, errorCode: Int) {
        Log.w(TAG, "mDNS stop failed ($regType): code=$errorCode")
      }

      override fun onDiscoveryStarted(regType: String?) {
        Log.d(TAG, "mDNS discovery started for $regType")
      }

      override fun onDiscoveryStopped(regType: String?) {
        Log.d(TAG, "mDNS discovery stopped for $regType")
      }

      override fun onServiceFound(serviceInfo: NsdServiceInfo) {
        resolveService(serviceInfo, serviceType)
      }

      override fun onServiceLost(serviceInfo: NsdServiceInfo) {
        synchronized(lock) {
          _services.value = _services.value.filterNot {
            it.serviceName == serviceInfo.serviceName && it.type == serviceType
          }
        }
      }
    }
  }

  private fun resolveService(serviceInfo: NsdServiceInfo, serviceType: WirelessAdbServiceType) {
    val mgr = nsdManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        mgr.registerServiceInfoCallback(
          serviceInfo,
          { r -> r.run() },
          object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {}
            override fun onServiceUpdated(resolved: NsdServiceInfo) {
              val ipv4 = resolved.hostAddresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?: resolved.hostAddresses.firstOrNull { !it.isLoopbackAddress }
              val hostStr = ipv4?.hostAddress
              if (!hostStr.isNullOrBlank() && resolved.port > 0) {
                addOrUpdateService(
                  DiscoveredWirelessAdbService(
                    serviceName = resolved.serviceName,
                    host = hostStr,
                    port = resolved.port,
                    type = serviceType
                  )
                )
              }
              try { mgr.unregisterServiceInfoCallback(this) } catch (_: Exception) {}
            }
            override fun onServiceLost() {
              try { mgr.unregisterServiceInfoCallback(this) } catch (_: Exception) {}
            }
            override fun onServiceInfoCallbackUnregistered() {}
          }
        )
      } else {
        @Suppress("DEPRECATION")
        mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
          override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) {}
          override fun onServiceResolved(resolved: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            val hostStr = resolved.host?.hostAddress
            if (!hostStr.isNullOrBlank() && resolved.port > 0) {
              addOrUpdateService(
                DiscoveredWirelessAdbService(
                  serviceName = resolved.serviceName,
                  host = hostStr,
                  port = resolved.port,
                  type = serviceType
                )
              )
            }
          }
        })
      }
    } catch (e: Exception) {
      Log.w(TAG, "mDNS resolve failed: ${e.message}")
    }
  }

  private fun addOrUpdateService(item: DiscoveredWirelessAdbService) {
    synchronized(lock) {
      val filtered = _services.value.filterNot {
        (it.host == item.host && it.port == item.port) ||
          (it.serviceName == item.serviceName && it.type == item.type)
      }
      _services.value = (filtered + item).sortedBy { it.type.ordinal }
    }
  }
}
