package com.example.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Pure-Kotlin/Android-SDK helper for:
 * 1. Generating a valid self-signed X.509 v3 certificate from our persistent ADB RSA KeyPair
 *    (required for Android 11+ Wireless Debugging TLS 1.3 pairing & A_STLS connection).
 * 2. Creating an SSLContext configured with our ADB client certificate and trust-all peer verifier.
 * 3. Opening LAN TCP sockets over Wi-Fi even when Android's default route prefers Cellular
 *    (a major cause of Hotspot / no-internet Wi-Fi Wireless ADB timeouts on Android 10+).
 */
object AdbTlsCertGenerator {

  private const val TAG = "AdbTlsCertGenerator"

  @Volatile
  private var cachedCert: X509Certificate? = null
  @Volatile
  private var cachedKeyPubEncoded: ByteArray? = null

  /**
   * Returns a cached or newly generated self-signed X.509 v3 certificate for [keyPair].
   */
  @Synchronized
  fun getOrCreateSelfSignedCert(keyPair: KeyPair): X509Certificate {
    val pubEncoded = keyPair.public.encoded
    val existing = cachedCert
    val existingPub = cachedKeyPubEncoded
    if (existing != null && existingPub != null && existingPub.contentEquals(pubEncoded)) {
      return existing
    }

    val cert = generateSelfSignedX509(keyPair)
    cachedCert = cert
    cachedKeyPubEncoded = pubEncoded
    return cert
  }

  /**
   * Generates a valid ASN.1 DER-encoded X.509 v3 self-signed certificate signed with SHA256withRSA.
   * Compatible with BoringSSL / Conscrypt TLS 1.3 client authentication on Android 11+ adbd.
   */
  fun generateSelfSignedX509(keyPair: KeyPair): X509Certificate {
    val now = System.currentTimeMillis()
    val notBefore = Date(now - 24L * 60L * 60L * 1000L) // -1 day for clock skew safety
    val notAfter = Date(now + 10L * 365L * 24L * 60L * 60L * 1000L) // +10 years

    // Deterministic positive serial number derived from public key bytes (or random fallback)
    val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)

    // OID 1.2.840.113549.1.1.11 = sha256WithRSAEncryption
    val sigAlgId = derSequence(
      derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
      derNull()
    )

    // Subject & Issuer DN: CN=ADB & Fastboot tools, O=Android
    val dn = derSequence(
      derSet(
        derSequence(
          derOid(intArrayOf(2, 5, 4, 3)), // commonName
          derUtf8String("ADB & Fastboot tools")
        )
      ),
      derSet(
        derSequence(
          derOid(intArrayOf(2, 5, 4, 10)), // organizationName
          derUtf8String("Android")
        )
      )
    )

    val validity = derSequence(
      derTime(notBefore),
      derTime(notAfter)
    )

    // SubjectPublicKeyInfo is already DER-encoded in keyPair.public.encoded
    val spki = keyPair.public.encoded

    // v3 version tag [0] EXPLICIT INTEGER 2
    val version = derExplicitTag(0, derInteger(BigInteger.valueOf(2)))

    val tbsCertificate = derSequence(
      version,
      derInteger(serial),
      sigAlgId,
      dn,
      validity,
      dn,
      spki
    )

    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(keyPair.private)
    signer.update(tbsCertificate)
    val sigBytes = signer.sign()

    val certDer = derSequence(
      tbsCertificate,
      sigAlgId,
      derBitString(sigBytes)
    )

    val cf = CertificateFactory.getInstance("X.509")
    return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
  }

  /**
   * Builds an SSLContext presenting our ADB RSA client certificate and accepting adbd's self-signed cert.
   * Uses a custom [javax.net.ssl.X509ExtendedKeyManager] so Conscrypt always sends our client certificate
   * during Android 11+ `A_STLS` TLS 1.3 authentication regardless of server-advertised issuer DNs.
   */
  fun createAdbSslContext(keyPair: KeyPair): SSLContext {
    val cert = getOrCreateSelfSignedCert(keyPair)
    val certChain = arrayOf(cert)
    val alias = "adb"

    val keyManager = object : javax.net.ssl.X509ExtendedKeyManager() {
      override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? {
        return if (keyType == null || keyType.contains("RSA", ignoreCase = true)) arrayOf(alias) else null
      }

      override fun chooseClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out java.security.Principal>?,
        socket: Socket?
      ): String? {
        if (keyType == null || keyType.any { it.contains("RSA", ignoreCase = true) }) return alias
        return alias
      }

      override fun chooseEngineClientAlias(
        keyType: Array<out String>?,
        issuers: Array<out java.security.Principal>?,
        engine: javax.net.ssl.SSLEngine?
      ): String? = alias

      override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? = null

      override fun chooseServerAlias(
        keyType: String?,
        issuers: Array<out java.security.Principal>?,
        socket: Socket?
      ): String? = null

      override fun getCertificateChain(requestedAlias: String?): Array<X509Certificate>? {
        return if (requestedAlias == alias) certChain else null
      }

      override fun getPrivateKey(requestedAlias: String?): java.security.PrivateKey? {
        return if (requestedAlias == alias) keyPair.private else null
      }
    }

    val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
      override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
      override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
      override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    })

    val ctx = try {
      SSLContext.getInstance("TLSv1.3")
    } catch (_: Exception) {
      SSLContext.getInstance("TLS")
    }
    ctx.init(arrayOf(keyManager), trustAll, SecureRandom())
    return ctx
  }

  /**
   * Configures an SSLSocket to prefer TLSv1.3 (required by Android 11+ adbd) with TLSv1.2 fallback.
   */
  fun configureTlsProtocols(sslSocket: SSLSocket) {
    val supported = sslSocket.supportedProtocols.toSet()
    val preferred = buildList {
      if ("TLSv1.3" in supported) add("TLSv1.3")
      if ("TLSv1.2" in supported) add("TLSv1.2")
    }
    if (preferred.isNotEmpty()) {
      sslSocket.enabledProtocols = preferred.toTypedArray()
    }
  }

  /**
   * Opens a TCP socket to [host]:[port].
   * For private LAN IPs (192.168.x.x, 10.x.x.x, 172.16-31.x.x), attempts to route explicitly
   * over an active Wi-Fi Network first so Android does not mistakenly send local Hotspot traffic
   * over Mobile Data (4G/5G), then gracefully falls back to the default system Socket (which is
   * needed when THIS phone itself is the Hotspot AP hosting the target phone).
   */
  fun createLanSocket(
    context: Context?,
    host: String,
    port: Int,
    connectTimeoutMs: Int = 6000,
    readTimeoutMs: Int = 8000
  ): Socket {
    val addr = InetSocketAddress(host, port)
    if (context != null && isPrivateLanIp(host)) {
      try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
          @Suppress("DEPRECATION")
          val networks = cm.allNetworks
          for (net in networks) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
              !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            ) {
              try {
                val wifiSocket = net.socketFactory.createSocket()
                wifiSocket.tcpNoDelay = true
                wifiSocket.keepAlive = true
                wifiSocket.soTimeout = readTimeoutMs
                wifiSocket.connect(addr, minOf(connectTimeoutMs, 4000))
                Log.d(TAG, "Connected via explicit Wi-Fi Network socket to $host:$port")
                return wifiSocket
              } catch (wifiEx: Exception) {
                Log.d(TAG, "Wi-Fi Network socket attempt failed ($host:$port): ${wifiEx.message}; falling back to default socket")
              }
            }
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Wi-Fi network lookup failed: ${e.message}")
      }
    }

    val defaultSocket = Socket()
    defaultSocket.tcpNoDelay = true
    defaultSocket.keepAlive = true
    defaultSocket.soTimeout = readTimeoutMs
    defaultSocket.connect(addr, connectTimeoutMs)
    return defaultSocket
  }

  fun isPrivateLanIp(host: String): Boolean {
    return host.startsWith("192.168.") ||
      host.startsWith("10.") ||
      Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\.").containsMatchIn(host)
  }

  /**
   * Returns this phone's local Wi-Fi or Hotspot IPv4 address (e.g., 192.168.43.1 or 192.168.1.12)
   * so the UI can help the user verify both phones are on the same subnet.
   */
  fun getLocalLanIpAddress(): String? {
    return try {
      val interfaces = NetworkInterface.getNetworkInterfaces()?.toList() ?: return null
      // Prefer wlan / ap / swlan interfaces over cellular rmnet
      val ordered = interfaces.sortedBy { iface ->
        val n = iface.name.lowercase(Locale.ROOT)
        when {
          n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") -> 0
          n.startsWith("eth") || n.startsWith("rndis") -> 1
          else -> 2
        }
      }
      for (iface in ordered) {
        if (!iface.isUp || iface.isLoopback) continue
        val n = iface.name.lowercase(Locale.ROOT)
        if (n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("tun")) continue
        val addrs = iface.inetAddresses.toList()
        for (addr in addrs) {
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val ip = addr.hostAddress ?: continue
            if (isPrivateLanIp(ip)) return ip
          }
        }
      }
      null
    } catch (_: Exception) {
      null
    }
  }

  // =========================================================================
  // Minimal ASN.1 DER Encoder (pure Kotlin, zero dependencies)
  // =========================================================================

  private fun derTag(tag: Int, content: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(tag)
    val len = content.size
    when {
      len < 0x80 -> out.write(len)
      len < 0x100 -> {
        out.write(0x81)
        out.write(len)
      }
      len < 0x10000 -> {
        out.write(0x82)
        out.write((len shr 8) and 0xFF)
        out.write(len and 0xFF)
      }
      else -> {
        out.write(0x83)
        out.write((len shr 16) and 0xFF)
        out.write((len shr 8) and 0xFF)
        out.write(len and 0xFF)
      }
    }
    out.write(content)
    return out.toByteArray()
  }

  private fun derSequence(vararg elements: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    for (el in elements) out.write(el)
    return derTag(0x30, out.toByteArray())
  }

  private fun derSet(vararg elements: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    for (el in elements) out.write(el)
    return derTag(0x31, out.toByteArray())
  }

  private fun derExplicitTag(tagNumber: Int, inner: ByteArray): ByteArray {
    return derTag(0xA0 or (tagNumber and 0x1F), inner)
  }

  private fun derInteger(value: BigInteger): ByteArray {
    return derTag(0x02, value.toByteArray())
  }

  private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

  private fun derBitString(bytes: ByteArray): ByteArray {
    val content = ByteArray(bytes.size + 1)
    content[0] = 0x00 // 0 unused bits
    System.arraycopy(bytes, 0, content, 1, bytes.size)
    return derTag(0x03, content)
  }

  private fun derUtf8String(str: String): ByteArray {
    return derTag(0x0C, str.toByteArray(StandardCharsets.UTF_8))
  }

  private fun derTime(date: Date): ByteArray {
    val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    return derTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
  }

  private fun derOid(arcs: IntArray): ByteArray {
    require(arcs.size >= 2)
    val out = ByteArrayOutputStream()
    out.write(arcs[0] * 40 + arcs[1])
    for (i in 2 until arcs.size) {
      var v = arcs[i]
      val buf = ByteArray(5)
      var idx = 4
      buf[idx--] = (v and 0x7F).toByte()
      v = v ushr 7
      while (v > 0) {
        buf[idx--] = ((v and 0x7F) or 0x80).toByte()
        v = v ushr 7
      }
      out.write(buf, idx + 1, 4 - idx)
    }
    return derTag(0x06, out.toByteArray())
  }
}
