package com.example.service

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.util.Base64
import android.util.Log
import com.example.model.AppPackage
import com.example.model.RootFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket

class TransferCancelledException(
  message: String = "Proses dibatalkan oleh pengguna."
) : java.io.IOException(message)

/**
 * Robust, thread-safe ADB Protocol Driver for Android.
 * Communicates directly with target Android devices over:
 * 1. Physical USB OTG Host connection (Bulk IN/OUT endpoints)
 * 2. Wireless ADB TCP Socket (port 5555)
 *
 * Uses Mutex serialization across the ADB transport, stream-ID-aware packet filtering,
 * and the official ADB `sync:` binary protocol (SEND/RECV/DATA/DONE/OKAY) for reliable
 * APK installation and file transfers.
 */
class AdbProtocolDriver(
  private val context: Context,
  private val usbManager: UsbManager? = null,
  private val usbDevice: UsbDevice? = null,
  private val tcpHost: String? = null,
  private val tcpPort: Int = 5555
) {
  companion object {
    private const val TAG = "AdbProtocolDriver"

    const val A_CNXN = 0x4e584e43
    const val A_OPEN = 0x4e45504f
    const val A_OKAY = 0x59414b4f
    const val A_CLSE = 0x45534c43
    const val A_WRTE = 0x45545257
    const val A_AUTH = 0x48545541
    const val A_STLS = 0x534c5453

    const val A_VERSION = 0x01000000
    const val A_STLS_VERSION = 0x01000000
    // Advertise modern ADB MAX_PAYLOAD_V2 (256 KB) in A_CNXN so minadbd/adbd never down-caps
    // its transport receive limit to 4096 while outbound USB writes stay safely <= 4092 bytes.
    const val MAX_PAYLOAD = 256 * 1024

    // Keep USB A_WRTE payloads <= 4092 (fits even Android 5/6 MAX_PAYLOAD_V1=4096) and never an exact
    // multiple of 64/512/1024 so FunctionFS completes every bulk transfer immediately without ZLP stalls.
    private const val SAFE_WRITE_CHUNK = 4092
    private const val SYNC_DATA_CHUNK = 4084 // 8-byte "DATA"+len header + 4084 bytes = 4092 bytes

    const val AUTH_TYPE_TOKEN = 1
    const val AUTH_TYPE_SIGNATURE = 2
    const val AUTH_TYPE_RSA_PUBLIC = 3

    // ASN.1 DER DigestInfo prefix for SHA-1 (RFC 3447 / AOSP adbd RSA_verify(NID_sha1, token, 20, ...))
    private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
      0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
      0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    )

    /**
     * Signs the 20-byte ADB AUTH_TOKEN exactly as expected by AOSP `adbd` (`RSA_verify(NID_sha1)`).
     * Unlike `Signature.getInstance("SHA1withRSA")` (which double-hashes the token and fails on real
     * Android devices), this prepends the SHA-1 ASN.1 DigestInfo header and applies raw PKCS#1 v1.5
     * RSA private-key encryption.
     */
    fun signAdbAuthToken(privateKey: PrivateKey, token: ByteArray): ByteArray {
      val digestInfo = ByteArray(SHA1_DIGEST_INFO_PREFIX.size + token.size)
      System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, digestInfo, 0, SHA1_DIGEST_INFO_PREFIX.size)
      System.arraycopy(token, 0, digestInfo, SHA1_DIGEST_INFO_PREFIX.size, token.size)
      val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
      cipher.init(Cipher.ENCRYPT_MODE, privateKey)
      return cipher.doFinal(digestInfo)
    }

    private var cachedKeyPair: KeyPair? = null

    @Synchronized
    fun getOrCreateAdbKeyPair(context: Context? = null): KeyPair {
      cachedKeyPair?.let { return it }

      // 1. Try loading previously saved keypair from private SharedPreferences
      if (context != null) {
        try {
          val prefs = context.getSharedPreferences("zack_adb_crypto", Context.MODE_PRIVATE)
          val privB64 = prefs.getString("adb_priv_key", null)
          val pubB64 = prefs.getString("adb_pub_key", null)
          if (!privB64.isNullOrEmpty() && !pubB64.isNullOrEmpty()) {
            val kf = KeyFactory.getInstance("RSA")
            val privBytes = Base64.decode(privB64, Base64.DEFAULT)
            val pubBytes = Base64.decode(pubB64, Base64.DEFAULT)
            val privKey = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
            val pubKey = kf.generatePublic(X509EncodedKeySpec(pubBytes))
            val kp = KeyPair(pubKey, privKey)
            cachedKeyPair = kp
            return kp
          }
        } catch (e: Exception) {
          Log.w(TAG, "Gagal memuat kunci ADB tersimpan: ${e.message}")
        }
      }

      // 2. Generate new 2048-bit RSA keypair
      val kpg = KeyPairGenerator.getInstance("RSA")
      kpg.initialize(2048)
      val kp = kpg.generateKeyPair()
      cachedKeyPair = kp

      // 3. Save keypair to disk so the target device remembers this authorization
      if (context != null) {
        try {
          val prefs = context.getSharedPreferences("zack_adb_crypto", Context.MODE_PRIVATE)
          prefs.edit()
            .putString("adb_priv_key", Base64.encodeToString(kp.private.encoded, Base64.DEFAULT))
            .putString("adb_pub_key", Base64.encodeToString(kp.public.encoded, Base64.DEFAULT))
            .apply()
        } catch (e: Exception) {
          Log.w(TAG, "Gagal menyimpan kunci ADB: ${e.message}")
        }
      }

      return kp
    }

    /**
     * Converts an RSA Public Key into the standard 524-byte binary structure
     * expected by Android adbd (system/core/libcrypto_utils/android_pubkey.c).
     */
    fun formatAdbPublicKey(keyPair: KeyPair): ByteArray {
      try {
        val pub = keyPair.public as RSAPublicKey
        val n = pub.modulus
        val e = pub.publicExponent

        val b32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = n.remainder(b32).modInverse(b32).negate().add(b32).remainder(b32).toInt()

        val r = BigInteger.ONE.shiftLeft(2048)
        val rr = r.multiply(r).remainder(n)

        val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(64) // 2048 / 32
        buf.putInt(n0inv)

        val nBytes = toLittleEndian256(n)
        buf.put(nBytes)

        val rrBytes = toLittleEndian256(rr)
        buf.put(rrBytes)

        buf.putInt(e.toInt())

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 ADB & Fastboot tools\u0000".toByteArray(StandardCharsets.UTF_8)
      } catch (e: Exception) {
        Log.w(TAG, "Fallback to standard public key encoding: ${e.message}")
        val b64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        return "$b64 ADB & Fastboot tools\u0000".toByteArray(StandardCharsets.UTF_8)
      }
    }

    private fun toLittleEndian256(bigInt: BigInteger): ByteArray {
      val be = bigInt.toByteArray()
      val le = ByteArray(256)
      var bi = be.size - 1
      var li = 0
      while (bi >= 0 && li < 256) {
        le[li] = be[bi]
        bi--
        li++
      }
      return le
    }
  }

  // Serializes all ADB transport operations so concurrent coroutines never interleave packets
  private val ioMutex = Mutex()

  // USB specific
  private var usbConnection: UsbDeviceConnection? = null
  private var adbInterface: UsbInterface? = null
  private var endpointIn: UsbEndpoint? = null
  private var endpointOut: UsbEndpoint? = null

  // TCP specific
  private var socket: Socket? = null
  private var socketIn: InputStream? = null
  private var socketOut: OutputStream? = null

  private val localIdCounter = AtomicInteger(1)
  private var peerMaxPayload: Int = 4096
  private var usbRxPending: ByteArray = ByteArray(0)

  @Volatile
  var isConnected: Boolean = false
    private set

  @Volatile
  var deviceBanner: String = ""
    private set

  /**
   * True when the connected peer is Android Recovery's `minadbd` in sideload/rescue mode.
   * `minadbd` ONLY accepts `sideload-host:` / `sideload:` streams — sending `shell:` commands
   * to `minadbd` disrupts or aborts the sideload session!
   */
  val isSideloadMode: Boolean
    get() = deviceBanner.startsWith("sideload:", ignoreCase = true) ||
      deviceBanner.startsWith("rescue:", ignoreCase = true)

  val isRecoveryMode: Boolean
    get() = deviceBanner.startsWith("recovery:", ignoreCase = true)

  /**
   * Parse properties like ro.product.model, ro.product.name, ro.product.device,
   * ro.product.brand directly from the ADB handshake banner with zero latency.
   */
  fun parseBannerProps(): Map<String, String> {
    if (deviceBanner.isBlank()) return emptyMap()
    val map = mutableMapOf<String, String>()
    val payload = if (deviceBanner.contains("::")) deviceBanner.substringAfter("::") else deviceBanner
    payload.split(";").forEach { entry ->
      val idx = entry.indexOf('=')
      if (idx > 0) {
        val key = entry.substring(0, idx).trim()
        val value = entry.substring(idx + 1).trim()
        if (key.isNotEmpty() && value.isNotEmpty()) {
          map[key] = value
        }
      }
    }
    return map
  }

  init {
    if (usbDevice != null) {
      findAdbInterface(usbDevice)
    }
  }

  private fun findAdbInterface(device: UsbDevice) {
    // Pass 1: Strict match for standard Android ADB interface (255/66/1)
    for (i in 0 until device.interfaceCount) {
      val iface = device.getInterface(i)
      val isStrictAdb = iface.interfaceClass == 255 &&
          iface.interfaceSubclass == 66 &&
          iface.interfaceProtocol == 1

      if (isStrictAdb) {
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null

        for (j in 0 until iface.endpointCount) {
          val ep = iface.getEndpoint(j)
          if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
            if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep
            else if (ep.direction == UsbConstants.USB_DIR_OUT) outEp = ep
          }
        }

        if (inEp != null && outEp != null) {
          adbInterface = iface
          endpointIn = inEp
          endpointOut = outEp
          Log.d(TAG, "Found strict ADB interface #$i (255/66/1) with endpoints IN: ${inEp.address}, OUT: ${outEp.address}")
          return
        }
      }
    }

    // Pass 2: Fallback only if no standard 255/66/1 interface exists
    for (i in 0 until device.interfaceCount) {
      val iface = device.getInterface(i)
      val isFastboot = iface.interfaceClass == 255 &&
          iface.interfaceSubclass == 66 &&
          iface.interfaceProtocol == 3
      if (isFastboot) continue

      var inEp: UsbEndpoint? = null
      var outEp: UsbEndpoint? = null

      for (j in 0 until iface.endpointCount) {
        val ep = iface.getEndpoint(j)
        if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
          if (ep.direction == UsbConstants.USB_DIR_IN) inEp = ep
          else if (ep.direction == UsbConstants.USB_DIR_OUT) outEp = ep
        }
      }

      if (inEp != null && outEp != null && (iface.interfaceClass == 255 && iface.interfaceSubclass == 66)) {
        adbInterface = iface
        endpointIn = inEp
        endpointOut = outEp
        Log.d(TAG, "Found fallback ADB interface #$i with endpoints IN: ${inEp.address}, OUT: ${outEp.address}")
        return
      }
    }
  }

  suspend fun connect(): Result<String> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      connectLocked()
    }
  }

  private suspend fun connectLocked(): Result<String> {
    if (isConnected && (usbConnection != null || (socket != null && socket?.isClosed == false))) {
      return Result.success("Connected to ADB: $deviceBanner")
    }
    closeInternal()
    return try {
      val dev = usbDevice
      val mgr = usbManager
      if (dev != null && mgr != null) {
        val iface = adbInterface ?: run {
          findAdbInterface(dev)
          adbInterface ?: return Result.failure(Exception("ADB interface not found on USB device"))
        }
        val conn = mgr.openDevice(dev)
          ?: return Result.failure(Exception("Could not open USB device. Ensure USB permission is granted."))
        val claimed = conn.claimInterface(iface, true) || conn.claimInterface(iface, false)
        if (!claimed) {
          conn.close()
          return Result.failure(Exception("Could not claim ADB USB interface"))
        }
        usbConnection = conn
      } else if (tcpHost != null) {
        val s = try {
          AdbTlsCertGenerator.createLanSocket(
            context = context,
            host = tcpHost,
            port = tcpPort,
            connectTimeoutMs = 7000,
            readTimeoutMs = 6000
          )
        } catch (ce: java.net.ConnectException) {
          return Result.failure(
            Exception(
              "Koneksi ke $tcpHost:$tcpPort ditolak (Connection Refused). " +
                "Pastikan Wireless Debugging di HP target aktif dan Port sesuai (ingat: port Android 11+ selalu berubah setiap kali Wireless Debugging dimatikan/dinyalakan)."
            )
          )
        } catch (ste: java.net.SocketTimeoutException) {
          return Result.failure(
            Exception(
              "Timeout ke $tcpHost:$tcpPort. Pastikan kedua HP di Wi-Fi/Hotspot yang sama, AP Isolation mati, dan matikan sementara Data Seluler jika memakai Hotspot tanpa internet."
            )
          )
        } catch (uhe: java.net.UnknownHostException) {
          return Result.failure(Exception("Host '$tcpHost' tidak ditemukan. Periksa kembali IP address."))
        }
        socket = s
        socketIn = s.getInputStream()
        socketOut = s.getOutputStream()
      } else {
        return Result.failure(Exception("No connection transport configured"))
      }

      // Handshake: Send CNXN with standard ADB v1 payload size
      val hostBanner = "host::features=stat_v2,cmd\u0000".toByteArray(StandardCharsets.UTF_8)
      if (!sendPacket(A_CNXN, A_VERSION, MAX_PAYLOAD, hostBanner)) {
        closeInternal()
        return Result.failure(Exception("Gagal mengirim handshake ADB ke perangkat target."))
      }

      // Wait for response: CNXN, AUTH, or STLS (Android 11+ Wireless Debugging TLS upgrade)
      val response = readHandshakePacket(6000)
        ?: return Result.failure(
          Exception(
            if (tcpHost != null) {
              "Tidak ada respon ADB dari $tcpHost:$tcpPort. Jika memakai port Pairing, lakukan Pairing di Langkah 1 dulu lalu hubungkan ke Port UTAMA Wireless Debugging."
            } else {
              "Tidak ada respon dari HP target. Pastikan USB Debugging aktif di Opsi Pengembang HP target."
            }
          )
        )

      if (response.command == A_CNXN) {
        isConnected = true
        peerMaxPayload = minOf(MAX_PAYLOAD, response.arg1.coerceAtLeast(4096))
        deviceBanner = String(response.data, StandardCharsets.UTF_8).trimEnd('\u0000')
        return Result.success("Connected to ADB: $deviceBanner")
      } else if (response.command == A_STLS) {
        // Android 11+ Wireless Debugging TLS 1.3 Upgrade!
        val baseSocket = socket
        if (baseSocket == null || tcpHost == null) {
          closeInternal()
          return Result.failure(Exception("A_STLS hanya didukung pada koneksi Wireless ADB (TCP)."))
        }

        if (!sendPacket(A_STLS, A_STLS_VERSION, 0, ByteArray(0))) {
          closeInternal()
          return Result.failure(Exception("Gagal mengirim persetujuan TLS (A_STLS) ke HP target."))
        }

        val kp = getOrCreateAdbKeyPair(context)
        val sslContext = AdbTlsCertGenerator.createAdbSslContext(kp)
        val sslSocket = (sslContext.socketFactory.createSocket(baseSocket, tcpHost, tcpPort, true) as SSLSocket).apply {
          AdbTlsCertGenerator.configureTlsProtocols(this)
          useClientMode = true
          soTimeout = 8000
        }

        try {
          sslSocket.startHandshake()
        } catch (e: SSLException) {
          closeInternal()
          return Result.failure(
            Exception(
              "HP target menolak koneksi TLS Wireless Debugging karena HP ini BELUM di-Pairing! " +
                "Lakukan Langkah 1 (Pairing dengan Kode 6 Digit) terlebih dahulu, lalu tekan Hubungkan lagi."
            )
          )
        }

        socket = sslSocket
        socketIn = sslSocket.inputStream
        socketOut = sslSocket.outputStream

        // After TLS handshake, Android 11+ adbd immediately sends A_CNXN if our certificate is trusted,
        // or closes the TLS stream with bad_certificate if not yet paired.
        val tlsResp = readHandshakePacket(7000)
        if (tlsResp != null && tlsResp.command == A_CNXN) {
          isConnected = true
          peerMaxPayload = minOf(MAX_PAYLOAD, tlsResp.arg1.coerceAtLeast(4096))
          deviceBanner = String(tlsResp.data, StandardCharsets.UTF_8).trimEnd('\u0000')
          return Result.success("Connected via TLS Wireless ADB: $deviceBanner")
        }

        closeInternal()
        return Result.failure(
          Exception(
            "HP target menutup koneksi TLS Wireless Debugging (perangkat belum dipasangkan/paired). " +
              "Lakukan Langkah 1: Pasangkan perangkat dengan Kode 6 Digit di Wireless Debugging HP target terlebih dahulu!"
          )
        )
      } else if (response.command == A_AUTH && response.arg0 == AUTH_TYPE_TOKEN) {
        val kp = getOrCreateAdbKeyPair(context)
        val signature = signAdbAuthToken(kp.private, response.data)

        sendPacket(A_AUTH, AUTH_TYPE_SIGNATURE, 0, signature)
        val authResp = readHandshakePacket(3500)

        if (authResp != null && authResp.command == A_CNXN) {
          isConnected = true
          peerMaxPayload = minOf(MAX_PAYLOAD, authResp.arg1.coerceAtLeast(4096))
          deviceBanner = String(authResp.data, StandardCharsets.UTF_8).trimEnd('\u0000')
          return Result.success("Authenticated with ADB: $deviceBanner")
        }

        // Send AOSP-compatible public key structure so device prompts user to authorize
        val pubKeyBytes = formatAdbPublicKey(kp)
        sendPacket(A_AUTH, AUTH_TYPE_RSA_PUBLIC, 0, pubKeyBytes)

        // Wait cleanly for user to tap "Izinkan / Allow" on target device (do NOT resend A_CNXN,
        // because resending A_CNXN resets the pending authorization prompt on adbd!)
        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < 35000) {
          val promptResp = readHandshakePacket(1500)
          if (promptResp != null) {
            if (promptResp.command == A_CNXN) {
              isConnected = true
              peerMaxPayload = minOf(MAX_PAYLOAD, promptResp.arg1.coerceAtLeast(4096))
              deviceBanner = String(promptResp.data, StandardCharsets.UTF_8).trimEnd('\u0000')
              return Result.success("Authorized with ADB: $deviceBanner")
            } else if (promptResp.command == A_AUTH && promptResp.arg0 == AUTH_TYPE_TOKEN) {
              val newSig = signAdbAuthToken(kp.private, promptResp.data)
              sendPacket(A_AUTH, AUTH_TYPE_SIGNATURE, 0, newSig)
            }
          }
          delay(150)
        }

        closeInternal()
        return Result.failure(
          Exception("Menunggu otorisasi ADB. Silakan lihat layar HP target dan centang 'Selalu izinkan dari komputer ini' lalu tap 'Izinkan' / 'OK'.")
        )
      }

      closeInternal()
      Result.failure(Exception("Unexpected response from ADB device (cmd=0x${response.command.toString(16)})"))
    } catch (e: Exception) {
      closeInternal()
      Result.failure(e)
    }
  }

  /**
   * Switches a currently connected (typically USB OTG) target device's adbd into classic TCP/IP mode
   * on the given port (default 5555), allowing plain Wireless ADB without Android 11+ pairing.
   */
  suspend fun enableTcpIp(port: Int = 5555): Result<String> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      if (!isConnected) {
        return@withLock Result.failure(Exception("Perangkat belum terhubung melalui ADB."))
      }
      val localId = localIdCounter.getAndIncrement()
      val service = "tcpip:$port\u0000".toByteArray(StandardCharsets.UTF_8)
      if (!sendPacket(A_OPEN, localId, 0, service)) {
        return@withLock Result.failure(Exception("Gagal mengirim perintah tcpip:$port"))
      }
      val (remoteId, err) = waitForStreamOpen(localId, 6000)
      if (remoteId == null) {
        return@withLock Result.failure(Exception(err ?: "HP target menolak perintah tcpip:$port"))
      }
      val out = ByteArrayOutputStream()
      val deadline = System.currentTimeMillis() + 5000
      while (System.currentTimeMillis() < deadline) {
        val pkt = readPacket(1500) ?: break
        if (pkt.arg1 != localId) continue
        if (pkt.command == A_WRTE) {
          out.write(pkt.data)
          sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
        } else if (pkt.command == A_CLSE) {
          sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
          break
        }
      }
      val msg = String(out.toByteArray(), StandardCharsets.UTF_8).trim()
      Result.success(if (msg.isNotEmpty()) msg else "restarting in TCP mode port: $port")
    }
  }

  private fun readHandshakePacket(timeoutMs: Int): AdbPacket? {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(200)
      val pkt = readPacket(rem) ?: return null
      if (pkt.command == A_CNXN || pkt.command == A_AUTH || pkt.command == A_STLS) {
        return pkt
      }
      // Ignore stale stream packets (A_CLSE / A_WRTE / A_OKAY) left in USB buffer from an earlier session
    }
    return null
  }

  /**
   * Opens a stream (`localId`) and waits strictly for A_OKAY targeting `localId`.
   * Ignores and cleans up any stale packets belonging to earlier stream IDs.
   */
  private fun waitForStreamOpen(localId: Int, timeoutMs: Int): Pair<Int?, String?> {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(250)
      val pkt = readPacket(rem) ?: continue
      if (pkt.arg1 != localId) {
        // Stale packet from a previously closed stream — silence it if it's A_WRTE
        if (pkt.command == A_WRTE && pkt.arg0 != 0 && pkt.arg1 != 0) {
          sendPacket(A_CLSE, pkt.arg1, pkt.arg0, ByteArray(0))
        }
        continue
      }
      return when (pkt.command) {
        A_OKAY -> pkt.arg0 to null
        A_CLSE -> {
          val reason = if (pkt.data.isNotEmpty()) String(pkt.data, StandardCharsets.UTF_8).trim() else "Stream ditolak oleh target"
          null to reason
        }
        else -> null to "Respon stream tidak terduga (0x${Integer.toHexString(pkt.command)})"
      }
    }
    return null to null // Timed out
  }

  /**
   * Waits for an A_OKAY write acknowledgment for `(localId, remoteId)`.
   * Also detects early A_WRTE (e.g. sync FAIL/OKAY) or A_CLSE cleanly without losing the packet.
   */
  private data class WriteAckResult(
    val ok: Boolean,
    val earlyWriteData: ByteArray? = null,
    val closed: Boolean = false,
    val error: String? = null
  )

  private fun waitForWriteAck(localId: Int, remoteId: Int, timeoutMs: Int): WriteAckResult {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(250)
      val pkt = readPacket(rem) ?: continue
      if (pkt.arg1 != localId) {
        if (pkt.command == A_WRTE && pkt.arg0 != 0 && pkt.arg1 != 0) {
          sendPacket(A_CLSE, pkt.arg1, pkt.arg0, ByteArray(0))
        }
        continue
      }
      when (pkt.command) {
        A_OKAY -> return WriteAckResult(ok = true)
        A_WRTE -> {
          sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
          return WriteAckResult(ok = true, earlyWriteData = pkt.data)
        }
        A_CLSE -> {
          sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
          return WriteAckResult(ok = false, closed = true, error = "Stream upload ditutup oleh target")
        }
      }
    }
    return WriteAckResult(ok = false, error = "Timeout menunggu konfirmasi penulisan paket dari target")
  }

  /**
   * Sends a payload over an open ADB stream in USB-ZLP-safe chunks (never a multiple of 512 bytes on USB).
   */
  private fun writeStreamBytes(
    localId: Int,
    remoteId: Int,
    data: ByteArray,
    timeoutMs: Int = 10000
  ): WriteAckResult {
    val maxChunk = minOf(peerMaxPayload, SAFE_WRITE_CHUNK).coerceAtLeast(1024)
    var offset = 0
    var earlyData: ByteArray? = null

    while (offset < data.size) {
      var len = minOf(data.size - offset, maxChunk)
      // On USB, avoid exact multiples of 512 bytes so every transfer ends cleanly with a short USB packet
      if (usbConnection != null && len >= 512 && len % 512 == 0) {
        len -= 4
      }
      val slice = if (offset == 0 && len == data.size) data else data.copyOfRange(offset, offset + len)
      if (!sendPacket(A_WRTE, localId, remoteId, slice)) {
        return WriteAckResult(ok = false, error = "Gagal mengirim data ke perangkat target (USB/TCP putus)")
      }
      val ack = waitForWriteAck(localId, remoteId, timeoutMs)
      if (ack.earlyWriteData != null) {
        earlyData = ack.earlyWriteData
        // If target already sent an early FAIL packet, surface it immediately
        if (earlyData.size >= 4 && String(earlyData, 0, 4, StandardCharsets.US_ASCII) == "FAIL") {
          return WriteAckResult(ok = false, earlyWriteData = earlyData, error = parseSyncFailMessage(earlyData))
        }
      }
      if (!ack.ok) {
        return ack
      }
      offset += len
    }
    return WriteAckResult(ok = true, earlyWriteData = earlyData)
  }

  /**
   * Drains the peer's A_CLSE response after sending A_CLSE so the ADB transport has zero leftover packets.
   */
  private fun closeStreamCleanly(localId: Int, remoteId: Int) {
    sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
    val deadline = System.currentTimeMillis() + 350L
    while (System.currentTimeMillis() < deadline) {
      val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(80)
      val pkt = readPacket(rem) ?: break
      if (pkt.command == A_CLSE && pkt.arg1 == localId) {
        break
      }
      if (pkt.command == A_WRTE && pkt.arg1 == localId) {
        sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
      }
    }
  }

  private fun parseSyncFailMessage(bytes: ByteArray): String {
    if (bytes.size >= 8) {
      val len = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(0, bytes.size - 8)
      if (len > 0) {
        return String(bytes, 8, len, StandardCharsets.UTF_8).trim()
      }
    }
    return "Target menolak penyimpanan file (SYNC FAIL)"
  }

  suspend fun executeShellCommand(
    command: String,
    timeoutMs: Int = 15000,
    isCancelled: () -> Boolean = { false }
  ): Result<String> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      executeShellCommandLocked(command, timeoutMs, isCancelled)
    }
  }

  private suspend fun executeShellCommandLocked(
    command: String,
    timeoutMs: Int = 15000,
    isCancelled: () -> Boolean = { false }
  ): Result<String> {
    if (isCancelled()) return Result.failure(TransferCancelledException("Perintah dibatalkan oleh pengguna."))
    if (!isConnected) {
      val connectRes = connectLocked()
      if (connectRes.isFailure) return connectRes
    }
    if (isSideloadMode) {
      return Result.failure(
        Exception("Perangkat sedang berada dalam mode ADB Sideload (Recovery). Perintah shell dinonaktifkan agar sesi sideload tidak terganggu.")
      )
    }

    try {
      val localId = localIdCounter.getAndIncrement()
      val destination = "shell:$command\u0000".toByteArray(StandardCharsets.UTF_8)

      if (!sendPacket(A_OPEN, localId, 0, destination)) {
        if (isCancelled()) return Result.failure(TransferCancelledException("Perintah dibatalkan oleh pengguna."))
        // Attempt one transparent reconnect if transport went stale
        closeInternal()
        val reconn = connectLocked()
        if (reconn.isFailure) return reconn
        if (!sendPacket(A_OPEN, localId, 0, destination)) {
          return Result.failure(Exception("Gagal mengirim perintah ADB ke perangkat target"))
        }
      }

      val (remoteId, rejectErr) = waitForStreamOpen(localId, minOf(timeoutMs, 10000))
      if (remoteId == null) {
        return Result.failure(Exception(rejectErr ?: "Timeout menunggu stream perintah ADB"))
      }

      val outputBuilder = StringBuilder()
      val deadline = System.currentTimeMillis() + timeoutMs

      while (System.currentTimeMillis() < deadline) {
        if (isCancelled()) {
          closeStreamCleanly(localId, remoteId)
          return Result.failure(TransferCancelledException("Perintah dibatalkan oleh pengguna."))
        }
        val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(150)
        val pollMs = minOf(rem, 600)
        val packet = readPacket(pollMs) ?: continue
        if (packet.arg1 != localId) {
          if (packet.command == A_WRTE && packet.arg0 != 0 && packet.arg1 != 0) {
            sendPacket(A_CLSE, packet.arg1, packet.arg0, ByteArray(0))
          }
          continue
        }
        when (packet.command) {
          A_WRTE -> {
            if (packet.data.isNotEmpty()) {
              outputBuilder.append(String(packet.data, StandardCharsets.UTF_8))
            }
            sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
          }
          A_CLSE -> {
            sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
            break
          }
        }
      }

      return Result.success(outputBuilder.toString().trim())
    } catch (e: Exception) {
      return Result.failure(e)
    }
  }

  /**
   * Executes a command on the target device over raw binary ADB `exec:<command>` (no PTY CRLF
   * mangling) and returns its exact stdout bytes. Falls back to `shell:(<command>) | base64`
   * if an older `adbd` rejects the `exec:` service.
   */
  suspend fun executeExecBinary(
    command: String,
    timeoutMs: Int = 10000,
    maxBytes: Int = 8 * 1024 * 1024
  ): Result<ByteArray> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      if (!isConnected) {
        val connectRes = connectLocked()
        if (connectRes.isFailure) return@withLock Result.failure(connectRes.exceptionOrNull() ?: Exception("ADB tidak terhubung"))
      }
      if (isSideloadMode) {
        return@withLock Result.failure(Exception("Perintah exec dinonaktifkan pada mode sideload."))
      }

      try {
        val localId = localIdCounter.getAndIncrement()
        val destination = "exec:$command\u0000".toByteArray(StandardCharsets.UTF_8)
        if (!sendPacket(A_OPEN, localId, 0, destination)) {
          return@withLock Result.failure(Exception("Gagal membuka stream exec ADB"))
        }

        val (remoteId, rejectErr) = waitForStreamOpen(localId, minOf(timeoutMs, 6000))
        if (remoteId != null) {
          val out = ByteArrayOutputStream()
          val deadline = System.currentTimeMillis() + timeoutMs
          while (System.currentTimeMillis() < deadline) {
            val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(150)
            val pkt = readPacket(minOf(rem, 600)) ?: continue
            if (pkt.arg1 != localId) {
              if (pkt.command == A_WRTE && pkt.arg0 != 0 && pkt.arg1 != 0) {
                sendPacket(A_CLSE, pkt.arg1, pkt.arg0, ByteArray(0))
              }
              continue
            }
            when (pkt.command) {
              A_WRTE -> {
                if (pkt.data.isNotEmpty()) {
                  val allowed = (maxBytes - out.size()).coerceAtLeast(0)
                  if (allowed > 0) {
                    out.write(pkt.data, 0, minOf(pkt.data.size, allowed))
                  }
                }
                sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                if (out.size() >= maxBytes) {
                  closeStreamCleanly(localId, remoteId)
                  break
                }
              }
              A_CLSE -> {
                sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
                break
              }
            }
          }
          return@withLock Result.success(out.toByteArray())
        }

        // Fallback for older adbd without `exec:` support: pipe through base64 over `shell:`
        val b64Res = executeShellCommandLocked("($command) | base64", timeoutMs = timeoutMs)
        if (b64Res.isSuccess) {
          val clean = (b64Res.getOrNull() ?: "").replace(Regex("\\s+"), "")
          if (clean.isNotEmpty()) {
            return@withLock try {
              Result.success(Base64.decode(clean, Base64.DEFAULT))
            } catch (e: Exception) {
              Result.failure(e)
            }
          }
        }
        Result.failure(Exception(rejectErr ?: "Stream exec ditolak perangkat target"))
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
  }

  /**
   * Installs an APK directly onto the connected device using ADB sync push + pm install.
   */
  suspend fun installApkStream(
    apkStream: InputStream,
    fileSizeBytes: Long,
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> = withContext(Dispatchers.IO) {
    val tempApkPath = "/data/local/tmp/_zack_install_${System.currentTimeMillis()}.apk"
    val pushRes = pushFile(apkStream, tempApkPath, fileSizeBytes, onProgress = onProgress)
    if (pushRes.isFailure) {
      return@withContext Result.failure(pushRes.exceptionOrNull() ?: Exception("Gagal mengirim APK ke target"))
    }
    val installRes = executeShellCommand("pm install -r -d \"$tempApkPath\"", timeoutMs = 120_000)
    executeShellCommand("rm -f \"$tempApkPath\"", timeoutMs = 10_000)

    val out = installRes.getOrNull() ?: ""
    if (out.contains("Success", ignoreCase = true)) {
      Result.success("APK successfully installed on device!")
    } else {
      Result.failure(Exception(out.ifBlank { installRes.exceptionOrNull()?.message ?: "pm install failed with error" }))
    }
  }

  /**
   * Pushes/uploads any file directly to the connected target device.
   * Uses the official ADB `sync:` binary protocol (SEND -> DATA -> DONE -> OKAY) for
   * fast, 100% binary-safe, corruption-free transfers with exact 0644 permissions.
   * Automatically reconnects once on stale USB/TCP transport and falls back to `exec:` only if `sync:` is rejected.
   */
  suspend fun pushFile(
    inputStream: InputStream,
    remotePath: String,
    fileSizeBytes: Long,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      if (isCancelled()) return@withLock Result.failure(TransferCancelledException())
      if (!isConnected) {
        val connectRes = connectLocked()
        if (connectRes.isFailure) return@withLock connectRes
      }

      try {
        // Ensure parent directory exists on remote device (skip for /data/local/tmp which always exists)
        val parentDir = remotePath.substringBeforeLast("/").ifBlank { "/" }
        if (parentDir != "/" && parentDir != "/data/local/tmp" && parentDir != "/sdcard") {
          executeShellCommandLocked("mkdir -p \"$parentDir\"", timeoutMs = 8000)
        }
        if (isCancelled()) return@withLock Result.failure(TransferCancelledException())

        // Open official ADB `sync:` service (retry once with reconnect if transport stalled)
        var localId = localIdCounter.getAndIncrement()
        val syncDest = "sync:\u0000".toByteArray(StandardCharsets.UTF_8)
        var sentOpen = sendPacket(A_OPEN, localId, 0, syncDest)
        var openRes = if (sentOpen) waitForStreamOpen(localId, 10000) else (null to "send_failed")

        if (openRes.first == null && (openRes.second == null || openRes.second == "send_failed")) {
          if (isCancelled()) return@withLock Result.failure(TransferCancelledException())
          // Transport may have gone stale or out-of-sync; reconnect cleanly once and retry
          Log.w(TAG, "sync: open timed out / failed, reconnecting ADB transport and retrying...")
          closeInternal()
          val reconn = connectLocked()
          if (reconn.isFailure) {
            return@withLock Result.failure(Exception("Koneksi ADB terputus saat membuka upload: ${reconn.exceptionOrNull()?.message}"))
          }
          localId = localIdCounter.getAndIncrement()
          sentOpen = sendPacket(A_OPEN, localId, 0, syncDest)
          openRes = if (sentOpen) waitForStreamOpen(localId, 10000) else (null to "Gagal mengirim paket A_OPEN ke target")
        }

        val syncRemoteId = openRes.first
        if (syncRemoteId != null) {
          return@withLock pushViaSyncLocked(
            localId = localId,
            remoteId = syncRemoteId,
            inputStream = inputStream,
            remotePath = remotePath,
            fileSizeBytes = fileSizeBytes,
            isCancelled = isCancelled,
            onProgress = onProgress
          )
        }

        // Fallback to raw `exec:cat > "..."` only if target explicitly rejected `sync:`
        Log.w(TAG, "sync: rejected (${openRes.second}), falling back to exec:cat")
        pushViaExecLocked(
          inputStream = inputStream,
          remotePath = remotePath,
          fileSizeBytes = fileSizeBytes,
          isCancelled = isCancelled,
          onProgress = onProgress
        )
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
  }

  private fun pushViaSyncLocked(
    localId: Int,
    remoteId: Int,
    inputStream: InputStream,
    remotePath: String,
    fileSizeBytes: Long,
    isCancelled: () -> Boolean,
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> {
    try {
      // 1. SEND "<remotePath>,33188" (33188 = S_IFREG | 0644 so PackageManagerService can read APKs)
      val specBytes = "$remotePath,33188".toByteArray(StandardCharsets.UTF_8)
      val sendReq = ByteBuffer.allocate(8 + specBytes.size).order(ByteOrder.LITTLE_ENDIAN)
      sendReq.put("SEND".toByteArray(StandardCharsets.US_ASCII))
      sendReq.putInt(specBytes.size)
      sendReq.put(specBytes)

      val sendAck = writeStreamBytes(localId, remoteId, sendReq.array(), timeoutMs = 10000)
      if (!sendAck.ok) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(Exception(sendAck.error ?: "Target menolak perintah SYNC SEND untuk $remotePath"))
      }

      // 2. Stream binary DATA chunks
      val readBuf = ByteArray(SYNC_DATA_CHUNK)
      var totalSent = 0L
      var lastProgressEmit = 0L

      while (true) {
        if (isCancelled()) {
          closeStreamCleanly(localId, remoteId)
          return Result.failure(TransferCancelledException())
        }
        val read = inputStream.read(readBuf)
        if (read <= 0) break

        val frame = ByteBuffer.allocate(8 + read).order(ByteOrder.LITTLE_ENDIAN)
        frame.put("DATA".toByteArray(StandardCharsets.US_ASCII))
        frame.putInt(read)
        frame.put(readBuf, 0, read)

        val ack = writeStreamBytes(localId, remoteId, frame.array(), timeoutMs = 15000)
        if (!ack.ok) {
          closeStreamCleanly(localId, remoteId)
          return Result.failure(Exception(ack.error ?: "Gagal mengirim data file ke target"))
        }

        totalSent += read
        val now = System.currentTimeMillis()
        if (now - lastProgressEmit >= 40L || totalSent >= fileSizeBytes) {
          lastProgressEmit = now
          onProgress(totalSent, fileSizeBytes.coerceAtLeast(totalSent))
        }
      }

      if (isCancelled()) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(TransferCancelledException())
      }

      // 3. Send DONE + mtime (Unix seconds)
      val mtimeSec = (System.currentTimeMillis() / 1000L).toInt()
      val doneFrame = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      doneFrame.put("DONE".toByteArray(StandardCharsets.US_ASCII))
      doneFrame.putInt(mtimeSec)

      val doneAck = writeStreamBytes(localId, remoteId, doneFrame.array(), timeoutMs = 15000)
      if (!doneAck.ok) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(Exception(doneAck.error ?: "Gagal menyelesaikan upload file (DONE)"))
      }

      // 4. Read sync OKAY / FAIL response from adbd (may have arrived inside doneAck.earlyWriteData)
      val replyBytes: ByteArray = if (doneAck.earlyWriteData != null && doneAck.earlyWriteData.size >= 4) {
        doneAck.earlyWriteData
      } else {
        val collected = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + 15000L
        while (System.currentTimeMillis() < deadline && collected.size() < 8) {
          val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(300)
          val pkt = readPacket(rem) ?: break
          if (pkt.arg1 != localId) {
            if (pkt.command == A_WRTE && pkt.arg0 != 0 && pkt.arg1 != 0) {
              sendPacket(A_CLSE, pkt.arg1, pkt.arg0, ByteArray(0))
            }
            continue
          }
          when (pkt.command) {
            A_WRTE -> {
              if (pkt.data.isNotEmpty()) collected.write(pkt.data)
              sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
            }
            A_OKAY -> { /* Ignore delayed A_OKAY for DONE */ }
            A_CLSE -> {
              sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
              break
            }
          }
        }
        collected.toByteArray()
      }

      // 5. Send QUIT and close sync stream cleanly
      val quitFrame = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      quitFrame.put("QUIT".toByteArray(StandardCharsets.US_ASCII))
      quitFrame.putInt(0)
      sendPacket(A_WRTE, localId, remoteId, quitFrame.array())
      closeStreamCleanly(localId, remoteId)

      if (replyBytes.size >= 4) {
        val statusId = String(replyBytes, 0, 4, StandardCharsets.US_ASCII)
        if (statusId == "OKAY") {
          onProgress(totalSent, fileSizeBytes.coerceAtLeast(totalSent))
          return Result.success("File berhasil diunggah ke $remotePath")
        } else if (statusId == "FAIL") {
          return Result.failure(Exception("Gagal simpan di target: ${parseSyncFailMessage(replyBytes)}"))
        }
      }

      return Result.failure(Exception("Target tidak mengonfirmasi penyimpanan file di $remotePath"))
    } catch (e: Exception) {
      closeStreamCleanly(localId, remoteId)
      return Result.failure(e)
    }
  }

  private fun pushViaExecLocked(
    inputStream: InputStream,
    remotePath: String,
    fileSizeBytes: Long,
    isCancelled: () -> Boolean,
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
  ): Result<String> {
    val localId = localIdCounter.getAndIncrement()
    val destination = "exec:cat > \"$remotePath\"\u0000".toByteArray(StandardCharsets.UTF_8)
    if (!sendPacket(A_OPEN, localId, 0, destination)) {
      return Result.failure(Exception("Gagal mengirim paket A_OPEN untuk upload ke $remotePath"))
    }
    val (remoteId, rejectErr) = waitForStreamOpen(localId, 10000)
    if (remoteId == null) {
      return Result.failure(Exception(rejectErr ?: "Timeout membuka stream upload ke $remotePath"))
    }

    val chunk = ByteArray(SAFE_WRITE_CHUNK)
    var totalSent = 0L

    while (true) {
      if (isCancelled()) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(TransferCancelledException())
      }
      val read = inputStream.read(chunk)
      if (read <= 0) break

      val dataToSend = if (read == chunk.size) chunk else chunk.copyOf(read)
      val ack = writeStreamBytes(localId, remoteId, dataToSend, timeoutMs = 15000)
      if (!ack.ok) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(Exception(ack.error ?: "Gagal mengirim paket upload"))
      }

      totalSent += read
      onProgress(totalSent, fileSizeBytes.coerceAtLeast(totalSent))
    }

    closeStreamCleanly(localId, remoteId)
    return Result.success("File berhasil diunggah ke $remotePath")
  }

  /**
   * Pulls/downloads a file from the connected target device using the official ADB `sync:` protocol
   * (RECV -> DATA -> DONE) for 100% binary-safe downloads, with `exec:cat` fallback.
   */
  suspend fun pullFile(
    remotePath: String,
    outputStream: OutputStream,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesReceived: Long) -> Unit
  ): Result<Long> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      if (isCancelled()) return@withLock Result.failure(TransferCancelledException())
      if (!isConnected) {
        val connectRes = connectLocked()
        if (connectRes.isFailure) return@withLock Result.failure(Exception("Tidak terhubung ke ADB"))
      }

      try {
        var localId = localIdCounter.getAndIncrement()
        val syncDest = "sync:\u0000".toByteArray(StandardCharsets.UTF_8)
        var sentOpen = sendPacket(A_OPEN, localId, 0, syncDest)
        var openRes = if (sentOpen) waitForStreamOpen(localId, 10000) else (null to "send_failed")

        if (openRes.first == null && (openRes.second == null || openRes.second == "send_failed")) {
          if (isCancelled()) return@withLock Result.failure(TransferCancelledException())
          closeInternal()
          val reconn = connectLocked()
          if (reconn.isFailure) return@withLock Result.failure(Exception("Koneksi ADB terputus saat membuka download"))
          localId = localIdCounter.getAndIncrement()
          sentOpen = sendPacket(A_OPEN, localId, 0, syncDest)
          openRes = if (sentOpen) waitForStreamOpen(localId, 10000) else (null to "send_failed")
        }

        val syncRemoteId = openRes.first
        if (syncRemoteId != null) {
          return@withLock pullViaSyncLocked(localId, syncRemoteId, remotePath, outputStream, isCancelled, onProgress)
        }

        // Fallback to exec:cat if sync: rejected
        pullViaExecLocked(remotePath, outputStream, isCancelled, onProgress)
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
  }

  private fun pullViaSyncLocked(
    localId: Int,
    remoteId: Int,
    remotePath: String,
    outputStream: OutputStream,
    isCancelled: () -> Boolean,
    onProgress: (bytesReceived: Long) -> Unit
  ): Result<Long> {
    try {
      val pathBytes = remotePath.toByteArray(StandardCharsets.UTF_8)
      val recvReq = ByteBuffer.allocate(8 + pathBytes.size).order(ByteOrder.LITTLE_ENDIAN)
      recvReq.put("RECV".toByteArray(StandardCharsets.US_ASCII))
      recvReq.putInt(pathBytes.size)
      recvReq.put(pathBytes)

      val ack = writeStreamBytes(localId, remoteId, recvReq.array(), timeoutMs = 10000)
      if (!ack.ok) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(Exception(ack.error ?: "Target menolak perintah SYNC RECV"))
      }

      val pending = ByteArrayOutputStream()
      if (ack.earlyWriteData != null && ack.earlyWriteData.isNotEmpty()) {
        pending.write(ack.earlyWriteData)
      }

      var buffer = pending.toByteArray()
      var bufOffset = 0
      var totalReceived = 0L
      var state = 0 // 0 = reading 8-byte header, 1 = reading DATA payload, 2 = reading FAIL payload
      var remainingPayload = 0
      val failBytes = ByteArrayOutputStream()
      var finished = false
      var failError: String? = null
      var lastProgressEmit = 0L

      fun processBuffered() {
        while (!finished && failError == null) {
          val avail = buffer.size - bufOffset
          if (state == 0) {
            if (avail < 8) break
            val id = String(buffer, bufOffset, 4, StandardCharsets.US_ASCII)
            val len = ByteBuffer.wrap(buffer, bufOffset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            bufOffset += 8
            when (id) {
              "DATA" -> {
                if (len <= 0) continue
                remainingPayload = len
                state = 1
              }
              "DONE" -> {
                finished = true
              }
              "FAIL" -> {
                remainingPayload = len.coerceAtLeast(0)
                if (remainingPayload == 0) {
                  failError = "File tidak ditemukan atau akses ditolak"
                } else {
                  state = 2
                }
              }
              else -> {
                failError = "Header sync download tidak valid: $id"
              }
            }
          } else if (state == 1) {
            if (avail <= 0) break
            val take = minOf(avail, remainingPayload)
            outputStream.write(buffer, bufOffset, take)
            bufOffset += take
            remainingPayload -= take
            totalReceived += take
            val now = System.currentTimeMillis()
            if (now - lastProgressEmit >= 40L) {
              lastProgressEmit = now
              onProgress(totalReceived)
            }
            if (remainingPayload == 0) state = 0
          } else if (state == 2) {
            if (avail <= 0) break
            val take = minOf(avail, remainingPayload)
            failBytes.write(buffer, bufOffset, take)
            bufOffset += take
            remainingPayload -= take
            if (remainingPayload == 0) {
              failError = String(failBytes.toByteArray(), StandardCharsets.UTF_8).trim().ifBlank { "Gagal mengunduh file" }
            }
          }
        }
        // Compact unconsumed tail
        if (bufOffset > 0) {
          val rem = buffer.size - bufOffset
          buffer = if (rem > 0) buffer.copyOfRange(bufOffset, buffer.size) else ByteArray(0)
          bufOffset = 0
        }
      }

      processBuffered()

      while (!finished && failError == null) {
        if (isCancelled()) {
          closeStreamCleanly(localId, remoteId)
          return Result.failure(TransferCancelledException())
        }
        val pkt = readPacket(15000) ?: break
        if (pkt.arg1 != localId) {
          if (pkt.command == A_WRTE && pkt.arg0 != 0 && pkt.arg1 != 0) {
            sendPacket(A_CLSE, pkt.arg1, pkt.arg0, ByteArray(0))
          }
          continue
        }
        when (pkt.command) {
          A_WRTE -> {
            if (pkt.data.isNotEmpty()) {
              if (buffer.isEmpty()) {
                buffer = pkt.data
              } else {
                val combined = ByteArray(buffer.size + pkt.data.size)
                System.arraycopy(buffer, 0, combined, 0, buffer.size)
                System.arraycopy(pkt.data, 0, combined, buffer.size, pkt.data.size)
                buffer = combined
              }
              processBuffered()
            }
            sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
          }
          A_CLSE -> {
            sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
            break
          }
        }
      }

      outputStream.flush()
      onProgress(totalReceived)

      val quitFrame = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      quitFrame.put("QUIT".toByteArray(StandardCharsets.US_ASCII))
      quitFrame.putInt(0)
      sendPacket(A_WRTE, localId, remoteId, quitFrame.array())
      closeStreamCleanly(localId, remoteId)

      if (failError != null) {
        return Result.failure(Exception(failError))
      }
      if (!finished && totalReceived == 0L) {
        return Result.failure(Exception("Timeout mengunduh file dari perangkat target"))
      }
      return Result.success(totalReceived)
    } catch (e: Exception) {
      closeStreamCleanly(localId, remoteId)
      return Result.failure(e)
    }
  }

  private fun pullViaExecLocked(
    remotePath: String,
    outputStream: OutputStream,
    isCancelled: () -> Boolean,
    onProgress: (bytesReceived: Long) -> Unit
  ): Result<Long> {
    val localId = localIdCounter.getAndIncrement()
    val destination = "exec:cat \"$remotePath\"\u0000".toByteArray(StandardCharsets.UTF_8)
    if (!sendPacket(A_OPEN, localId, 0, destination)) {
      return Result.failure(Exception("Gagal membuka stream download file"))
    }
    val (remoteId, rejectErr) = waitForStreamOpen(localId, 10000)
    if (remoteId == null) {
      return Result.failure(Exception(rejectErr ?: "Timeout membuka stream download file"))
    }

    var totalReceived = 0L
    var firstChunkChecked = false
    var streamError: String? = null

    while (true) {
      if (isCancelled()) {
        closeStreamCleanly(localId, remoteId)
        return Result.failure(TransferCancelledException())
      }
      val packet = readPacket(15000) ?: break
      if (packet.arg1 != localId) continue
      when (packet.command) {
        A_WRTE -> {
          if (packet.data.isNotEmpty()) {
            if (!firstChunkChecked) {
              firstChunkChecked = true
              val preview = String(packet.data, 0, minOf(packet.data.size, 128), StandardCharsets.UTF_8)
              if (preview.startsWith("cat: ") && (preview.contains("No such file", ignoreCase = true) || preview.contains("Permission denied", ignoreCase = true) || preview.contains("Is a directory", ignoreCase = true))) {
                streamError = preview.trim()
                sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
                break
              }
            }
            outputStream.write(packet.data)
            totalReceived += packet.data.size
            onProgress(totalReceived)
          }
          sendPacket(A_OKAY, localId, remoteId, ByteArray(0))
        }
        A_CLSE -> {
          sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
          break
        }
      }
    }
    outputStream.flush()
    if (streamError != null) {
      return Result.failure(Exception(streamError))
    }
    return Result.success(totalReceived)
  }

  /**
   * Lists files and folders in a remote directory via ADB shell.
   */
  suspend fun listRemoteFiles(directoryPath: String): Result<List<RootFileItem>> = withContext(Dispatchers.IO) {
    if (!isConnected) {
      val connectRes = connect()
      if (connectRes.isFailure) return@withContext Result.failure(connectRes.exceptionOrNull() ?: Exception("ADB belum terhubung"))
    }

    val rawPath = directoryPath.trim().ifBlank { "/sdcard" }
    val dirWithSlash = if (rawPath.endsWith("/")) rawPath else "$rawPath/"
    val cleanPath = dirWithSlash.dropLast(1)

    val cmd = "ls -la \"$dirWithSlash\" 2>/dev/null || ls -la \"$cleanPath\" 2>/dev/null"
    val res = executeShellCommand(cmd)

    var lines = res.getOrNull()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("total") } ?: emptyList()

    if (lines.isEmpty() && (cleanPath == "/sdcard" || cleanPath == "/storage/self/primary")) {
      val altRes = executeShellCommand("ls -la /storage/emulated/0/ 2>/dev/null")
      val altLines = altRes.getOrNull()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("total") } ?: emptyList()
      if (altLines.isNotEmpty()) {
        lines = altLines
      }
    }

    val items = mutableListOf<RootFileItem>()

    for (line in lines) {
      val parts = line.split("\\s+".toRegex())
      if (parts.size < 4) continue

      val permissions = parts[0]
      var isDir = permissions.startsWith("d")

      val name = if (line.contains(" -> ")) {
        val beforeArrow = line.substringBefore(" -> ").trim()
        val p = beforeArrow.split("\\s+".toRegex())
        p.last()
      } else if (parts.size >= 8) {
        parts.subList(7, parts.size).joinToString(" ")
      } else {
        parts.last()
      }.removeSuffix("/")

      if (name == "." || name == ".." || name.isBlank()) continue

      val size = parts.getOrNull(4)?.toLongOrNull() ?: parts.getOrNull(3)?.toLongOrNull() ?: 0L
      val owner = parts.getOrNull(1) ?: parts.getOrNull(2) ?: "shell"
      val group = parts.getOrNull(2) ?: "shell"
      val fullPath = if (cleanPath == "/" || cleanPath.isEmpty()) "/$name" else "$cleanPath/$name"

      if (permissions.startsWith("l") && (line.contains(" -> /") || line.contains(" -> "))) {
        val dest = line.substringAfter(" -> ").trim()
        if (dest.endsWith("/") || dest.contains("/storage/") || dest.contains("/sdcard") || dest.contains("/data/")) {
          isDir = true
        }
      }

      items.add(
        RootFileItem(
          name = name,
          absolutePath = fullPath,
          isDirectory = isDir,
          permissions = permissions,
          owner = owner,
          group = group,
          sizeBytes = size,
          lastModified = parts.getOrNull(5)?.let { "$it ${parts.getOrNull(6) ?: ""}" } ?: ""
        )
      )
    }

    val sorted = items.sortedWith(compareByDescending<RootFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    Result.success(sorted)
  }

  data class RemoteApkTarget(
    val packageName: String,
    val apkPath: String,
    val versionName: String,
    val isSystemApp: Boolean
  )

  data class RemotePackagesResult(
    val packages: List<AppPackage>,
    val unresolvedTargets: List<RemoteApkTarget>
  )

  /**
   * Reads real installed packages from the target device via ADB, accurately resolving
   * human-readable app names, real versionName, system/user classification, and disabled state.
   */
  suspend fun fetchInstalledPackages(): Result<List<AppPackage>> {
    return fetchInstalledPackagesWithTargets().map { it.packages }
  }

  suspend fun fetchInstalledPackagesWithTargets(): Result<RemotePackagesResult> = withContext(Dispatchers.IO) {
    var pmOutput = ""
    val pmRes = executeShellCommand("pm list packages -f -u", timeoutMs = 20000)
    if (pmRes.isSuccess && pmRes.getOrNull()?.isNotBlank() == true) {
      pmOutput = pmRes.getOrNull()!!
    } else {
      val fallback1 = executeShellCommand("pm list packages -f", timeoutMs = 20000)
      if (fallback1.isSuccess && fallback1.getOrNull()?.isNotBlank() == true) {
        pmOutput = fallback1.getOrNull()!!
      } else {
        val fallback2 = executeShellCommand("pm list packages", timeoutMs = 20000)
        if (fallback2.isSuccess && fallback2.getOrNull()?.isNotBlank() == true) {
          pmOutput = fallback2.getOrNull()!!
        } else {
          return@withContext Result.failure(pmRes.exceptionOrNull() ?: Exception("Perangkat tidak mengembalikan daftar paket"))
        }
      }
    }

    // Fetch exact system + disabled sets in a single fast ADB round-trip (handles Play-updated system apps in /data/app/)
    val flagsOut = executeShellCommand(
      "pm list packages -s; echo '===ZACK_DISABLED==='; pm list packages -d",
      timeoutMs = 15000
    ).getOrNull() ?: ""
    val systemSet = HashSet<String>(256)
    val disabledSet = HashSet<String>(64)
    var inDisabledSection = false
    for (line in flagsOut.lines()) {
      val t = line.trim()
      if (t == "===ZACK_DISABLED===") {
        inDisabledSection = true
        continue
      }
      if (!t.startsWith("package:")) continue
      val pkg = t.removePrefix("package:").trim()
      if (pkg.isNotEmpty()) {
        if (inDisabledSection) disabledSet.add(pkg) else systemSet.add(pkg)
      }
    }

    // Fetch compact package metadata (versionName + nonLocalizedLabel) directly from target PackageManagerService
    val resolver = RemoteAppLabelResolver(context)
    val dumpOut = executeShellCommand(
      "dumpsys package packages | grep -E '^  Package \\[|    versionName=|    nonLocalizedLabel='",
      timeoutMs = 18000
    ).getOrNull() ?: ""
    val dumpMetaMap = resolver.parseDumpsysPackageMeta(dumpOut)
    val hostLabels = resolver.loadHostLabelMap()

    val rawLines = pmOutput.lines()
    val seenPkgs = HashSet<String>(rawLines.size)
    val packageList = ArrayList<AppPackage>(rawLines.size)
    val unresolvedTargets = ArrayList<RemoteApkTarget>()

    for (line in rawLines) {
      val trimmed = line.trim()
      if (!trimmed.startsWith("package:") && !trimmed.contains("=")) continue

      val clean = trimmed.removePrefix("package:").trim()
      val apkPath: String
      val pkgName: String
      if (clean.contains("=")) {
        apkPath = clean.substringBeforeLast("=").trim()
        pkgName = clean.substringAfterLast("=").trim()
      } else {
        apkPath = ""
        pkgName = clean.trim()
      }

      if (pkgName.isBlank() || !seenPkgs.add(pkgName)) continue

      val isSystem = if (systemSet.isNotEmpty()) {
        systemSet.contains(pkgName)
      } else if (apkPath.isNotEmpty()) {
        apkPath.startsWith("/system") ||
          apkPath.startsWith("/vendor") ||
          apkPath.startsWith("/product") ||
          apkPath.startsWith("/apex") ||
          apkPath.startsWith("/system_ext") ||
          apkPath.startsWith("/odm")
      } else {
        pkgName.startsWith("com.android.") || pkgName.startsWith("com.google.android.") || pkgName == "android"
      }

      val isEnabled = !disabledSet.contains(pkgName)
      val dumpMeta = dumpMetaMap[pkgName]
      val versionName = dumpMeta?.versionName?.takeIf { it.isNotBlank() } ?: if (isSystem) "System" else "User"
      val initialLabel = resolver.resolveInitialLabel(
        packageName = pkgName,
        versionName = versionName,
        dumpMeta = dumpMeta,
        hostLabels = hostLabels
      )

      packageList.add(
        AppPackage(
          packageName = pkgName,
          appName = initialLabel.label,
          isSystemApp = isSystem,
          isEnabled = isEnabled,
          versionName = versionName
        )
      )

      if (!initialLabel.isAuthoritative && apkPath.endsWith(".apk", ignoreCase = true)) {
        unresolvedTargets.add(
          RemoteApkTarget(
            packageName = pkgName,
            apkPath = apkPath,
            versionName = versionName,
            isSystemApp = isSystem
          )
        )
      }
    }

    val sortedPackages = packageList.sortedWith(
      compareBy<AppPackage> { it.isSystemApp }.thenBy { it.appName.lowercase() }
    )
    // Prioritize User Apps first so the visible user-app list gets 100% real APK names within seconds
    val prioritizedTargets = unresolvedTargets.sortedBy { it.isSystemApp }
    Result.success(RemotePackagesResult(sortedPackages, prioritizedTargets))
  }

  suspend fun reboot(target: String = ""): Result<String> = withContext(Dispatchers.IO) {
    ioMutex.withLock {
      if (!isConnected) {
        val connectRes = connectLocked()
        if (connectRes.isFailure) return@withLock connectRes
      }

      try {
        val localId = localIdCounter.getAndIncrement()
        val destString = if (target.isNotBlank()) "reboot:$target\u0000" else "reboot:\u0000"
        val destination = destString.toByteArray(StandardCharsets.UTF_8)
        sendPacket(A_OPEN, localId, 0, destination)

        val (remoteId, _) = waitForStreamOpen(localId, 4000)
        if (remoteId != null) {
          sendPacket(A_CLSE, localId, remoteId, ByteArray(0))
        }
        Result.success("Reboot command dispatched to device ($target)")
      } catch (e: Exception) {
        Result.failure(e)
      }
    }
  }

  fun close() {
    closeInternal()
  }

  private fun closeInternal() {
    try {
      adbInterface?.let { usbConnection?.releaseInterface(it) }
      usbConnection?.close()
      socket?.close()
    } catch (e: Exception) {
      Log.w(TAG, "Error closing ADB: ${e.message}")
    } finally {
      usbConnection = null
      usbRxPending = ByteArray(0)
      socket = null
      socketIn = null
      socketOut = null
      isConnected = false
    }
  }

  data class AdbPacket(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val dataLength: Int,
    val dataCrc32: Int,
    val magic: Int,
    val data: ByteArray
  )

  /**
   * Strictly complies with AOSP ADB over USB and TCP:
   * On USB, the 24-byte message header is sent in its own bulk transfer,
   * followed by the payload in a separate bulk transfer if data is not empty.
   * Returns true if the complete packet was transmitted cleanly.
   */
  private fun sendPacket(command: Int, arg0: Int, arg1: Int, data: ByteArray): Boolean {
    val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
    header.putInt(command)
    header.putInt(arg0)
    header.putInt(arg1)
    header.putInt(data.size)
    header.putInt(calculateCrc32(data))
    header.putInt(command.inv())

    val headerBytes = header.array()

    if (usbConnection != null && endpointOut != null) {
      try {
        val conn = usbConnection ?: return false
        val ep = endpointOut ?: return false
        // 1. Send the 24-byte ADB message header
        val hSent = conn.bulkTransfer(ep, headerBytes, 24, 5000)
        if (hSent != 24) {
          Log.e(TAG, "Gagal kirim 24-byte header ADB: terkirim $hSent bytes")
          return false
        }
        // 2. Send payload in its own bulk transfer (with ZLP termination if exact multiple of maxPacketSize)
        if (data.isNotEmpty()) {
          val maxPkt = ep.maxPacketSize.coerceAtLeast(64)
          if (data.size <= 16384) {
            // Single 4-arg bulkTransfer avoids vendor USB HAL quirks with offset-based transfers
            val w = conn.bulkTransfer(ep, data, data.size, 8000)
            if (w != data.size) {
              Log.e(TAG, "Gagal kirim payload ADB: terkirim $w / ${data.size} bytes")
              return false
            }
          } else {
            var offset = 0
            while (offset < data.size) {
              val toWrite = minOf(data.size - offset, 16384)
              val w = conn.bulkTransfer(ep, data, offset, toWrite, 8000)
              if (w <= 0) {
                Log.e(TAG, "Gagal kirim payload ADB: w=$w di offset $offset")
                return false
              }
              offset += w
            }
          }
          if (data.size % maxPkt == 0) {
            conn.bulkTransfer(ep, ByteArray(0), 0, 2000)
          }
        }
        return true
      } catch (e: Exception) {
        Log.w(TAG, "Exception during USB bulk send: ${e.message}")
        return false
      }
    } else if (socketOut != null) {
      try {
        socketOut!!.write(headerBytes)
        if (data.isNotEmpty()) {
          socketOut!!.write(data)
        }
        socketOut!!.flush()
        return true
      } catch (e: Exception) {
        Log.w(TAG, "Exception during socket send: ${e.message}")
        return false
      }
    }
    return false
  }

  /**
   * Reads a single ADB packet with proper ZLP skipping, coalesced USB packet preservation,
   * partial-read accumulation, header magic verification, and dynamic TCP socket timeouts.
   */
  private fun readPacket(timeoutMs: Int = 5000): AdbPacket? {
    if (usbConnection != null && endpointIn != null) {
      try {
        val conn = usbConnection ?: return null
        val ep = endpointIn ?: return null
        val deadline = System.currentTimeMillis() + timeoutMs
        val maxPkt = ep.maxPacketSize.coerceAtLeast(512)
        val rxBuf = ByteArray(maxOf(maxPkt, 1024))

        var attempts = 0
        while (System.currentTimeMillis() < deadline && attempts < 24) {
          attempts++

          val chunk: ByteArray = if (usbRxPending.size >= 24) {
            val pending = usbRxPending
            usbRxPending = ByteArray(0)
            pending
          } else {
            val rem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(150)
            val r = conn.bulkTransfer(ep, rxBuf, rxBuf.size, rem)
            if (r == 0) {
              // Ignore USB Zero-Length Packet (ZLP) and continue reading
              continue
            }
            if (r < 0) {
              return null
            }
            if (usbRxPending.isNotEmpty()) {
              val combined = ByteArray(usbRxPending.size + r)
              System.arraycopy(usbRxPending, 0, combined, 0, usbRxPending.size)
              System.arraycopy(rxBuf, 0, combined, usbRxPending.size, r)
              usbRxPending = ByteArray(0)
              combined
            } else {
              rxBuf.copyOf(r)
            }
          }

          if (chunk.size < 24) {
            Log.w(TAG, "Skipping short non-header USB packet (${chunk.size} bytes) while waiting for 24-byte ADB header")
            continue
          }

          val header = ByteBuffer.wrap(chunk, 0, 24).order(ByteOrder.LITTLE_ENDIAN)
          val command = header.getInt()
          val arg0 = header.getInt()
          val arg1 = header.getInt()
          val dataLength = header.getInt()
          val dataCrc32 = header.getInt()
          val magic = header.getInt()

          if (command xor magic != -1 || dataLength < 0 || dataLength > 1024 * 1024) {
            Log.w(TAG, "ADB packet magic mismatch (resyncing): len=${chunk.size}, cmd=0x${Integer.toHexString(command)}, dataLen=$dataLength")
            continue
          }

          val data = if (dataLength > 0) ByteArray(dataLength) else ByteArray(0)
          var dataRead = 0

          // Preserve any payload or next-packet bytes coalesced into the same USB transfer
          val extraBytes = chunk.size - 24
          if (extraBytes > 0) {
            val inlineCopy = minOf(extraBytes, dataLength)
            if (inlineCopy > 0) {
              System.arraycopy(chunk, 24, data, 0, inlineCopy)
              dataRead += inlineCopy
            }
            if (extraBytes > dataLength) {
              usbRxPending = chunk.copyOfRange(24 + dataLength, chunk.size)
            }
          }

          while (dataRead < dataLength) {
            val dataRem = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(500)
            val needed = dataLength - dataRead
            val dr = if (needed >= maxPkt) {
              val alignedLen = minOf((needed / maxPkt) * maxPkt, 16384)
              conn.bulkTransfer(ep, data, dataRead, alignedLen, dataRem)
            } else {
              // Read into maxPkt-sized buffer to prevent EOVERFLOW and preserve any coalesced next header
              val tmp = conn.bulkTransfer(ep, rxBuf, maxPkt, dataRem)
              if (tmp > 0) {
                val copyLen = minOf(tmp, needed)
                System.arraycopy(rxBuf, 0, data, dataRead, copyLen)
                if (tmp > needed) {
                  val tail = rxBuf.copyOfRange(needed, tmp)
                  usbRxPending = if (usbRxPending.isEmpty()) tail else usbRxPending + tail
                }
                copyLen
              } else {
                tmp
              }
            }
            if (dr == 0) continue
            if (dr < 0) break
            dataRead += dr
          }
          if (dataRead < dataLength) return null

          return AdbPacket(command, arg0, arg1, dataLength, dataCrc32, magic, data)
        }
        return null
      } catch (e: Exception) {
        Log.w(TAG, "Exception during USB bulk read: ${e.message}")
        return null
      }
    } else if (socketIn != null) {
      try {
        socket?.soTimeout = timeoutMs.coerceIn(250, 120_000)
        val headerBytes = ByteArray(24)
        var headerRead = 0
        while (headerRead < 24) {
          val r = socketIn!!.read(headerBytes, headerRead, 24 - headerRead)
          if (r < 0) return null
          headerRead += r
        }

        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.getInt()
        val arg0 = header.getInt()
        val arg1 = header.getInt()
        val dataLength = header.getInt()
        val dataCrc32 = header.getInt()
        val magic = header.getInt()

        if (command xor magic != -1 || dataLength < 0 || dataLength > 1024 * 1024) {
          Log.w(TAG, "TCP ADB packet magic mismatch: cmd=0x${Integer.toHexString(command)}, len=$dataLength")
          return null
        }

        val data = if (dataLength > 0) ByteArray(dataLength) else ByteArray(0)
        var dataRead = 0
        while (dataRead < dataLength) {
          val r = socketIn!!.read(data, dataRead, dataLength - dataRead)
          if (r < 0) return null
          dataRead += r
        }

        return AdbPacket(command, arg0, arg1, dataLength, dataCrc32, magic, data)
      } catch (ste: java.net.SocketTimeoutException) {
        return null
      } catch (e: Exception) {
        Log.w(TAG, "Socket read error: ${e.message}")
        return null
      }
    }

    return null
  }

  private fun calculateCrc32(data: ByteArray): Int {
    var crc = 0
    for (b in data) {
      crc += (b.toInt() and 0xFF)
    }
    return crc
  }
}
