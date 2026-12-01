package com.example.service

import android.content.Context
import android.net.ssl.SSLSockets
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket

/**
 * Full Android 11+ Wireless Debugging Pairing Client (`adb pair IP:PAIR_PORT CODE`).
 *
 * Implements the AOSP `packages/modules/adb/pairing_connection` + `pairing_auth` protocol:
 * 1. Connect TCP over LAN/Wi-Fi to `host:pairingPort` and upgrade to TLS 1.3 using our persistent
 *    ADB RSA KeyPair & self-signed X.509 certificate.
 * 2. Export 64-byte TLS keying material with label `"adb-label\0"`.
 * 3. Perform SPAKE25519 PAKE with password = `pairingCode + exportedKeyingMaterial`,
 *    Alice = `"adb pair client\0"`, Bob = `"adb pair server\0"`.
 * 4. Derive AES-128-GCM key via HKDF-SHA256 (`info = "adb pairing_auth aes-128-gcm key"`).
 * 5. Exchange encrypted 8192-byte `PeerInfo` packets to permanently register our ADB RSA key
 *    on the target Android device.
 */
object AdbWirelessPairingClient {

  private const val TAG = "AdbWirelessPairing"

  private const val PROTOCOL_VERSION: Byte = 1
  private const val TYPE_SPAKE2_MSG: Byte = 0
  private const val TYPE_PEER_INFO: Byte = 1

  private const val PEER_INFO_TYPE_RSA_PUB_KEY: Byte = 0
  private const val PEER_INFO_SIZE = 8192

  private const val EXPORT_KEY_LABEL = "adb-label\u0000"
  private const val EXPORT_KEY_LENGTH = 64

  private val CLIENT_NAME = "adb pair client\u0000".toByteArray(StandardCharsets.UTF_8)
  private val SERVER_NAME = "adb pair server\u0000".toByteArray(StandardCharsets.UTF_8)
  private val HKDF_INFO = "adb pairing_auth aes-128-gcm key".toByteArray(StandardCharsets.UTF_8)

  suspend fun pair(
    context: Context,
    host: String,
    port: Int,
    pairingCode: String
  ): Result<String> = withContext(Dispatchers.IO) {
    val cleanCode = pairingCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
      return@withContext Result.failure(
        IllegalArgumentException("Kode Pairing harus 6 digit angka (contoh: 482910).")
      )
    }

    var rawSocket: java.net.Socket? = null
    var sslSocket: SSLSocket? = null
    try {
      val keyPair = AdbProtocolDriver.getOrCreateAdbKeyPair(context)
      val sslContext = AdbTlsCertGenerator.createAdbSslContext(keyPair)

      rawSocket = try {
        AdbTlsCertGenerator.createLanSocket(
          context = context,
          host = host,
          port = port,
          connectTimeoutMs = 7000,
          readTimeoutMs = 10000
        )
      } catch (e: ConnectException) {
        return@withContext Result.failure(
          Exception(
            "Port pairing $host:$port ditolak. Pastikan dialog 'Pasangkan perangkat dengan kode penyandingan' di HP target masih TERBUKA dan port yang dimasukkan adalah Port Pairing (bukan port utama)."
          )
        )
      } catch (e: SocketTimeoutException) {
        return@withContext Result.failure(
          Exception(
            "Timeout ke $host:$port. Pastikan kedua HP ada di Wi-Fi/Hotspot yang sama, tidak ada AP Isolation, dan coba matikan sementara Data Seluler jika memakai Hotspot tanpa internet."
          )
        )
      } catch (e: UnknownHostException) {
        return@withContext Result.failure(
          Exception("IP Address '$host' tidak valid. Periksa kembali angka IP di layar HP target.")
        )
      }

      sslSocket = (sslContext.socketFactory.createSocket(rawSocket, host, port, true) as SSLSocket).apply {
        AdbTlsCertGenerator.configureTlsProtocols(this)
        useClientMode = true
        soTimeout = 10000
      }

      try {
        sslSocket.startHandshake()
      } catch (e: SSLHandshakeException) {
        return@withContext Result.failure(
          Exception(
            "Handshake TLS pairing gagal (${e.message}). Pastikan Anda memasukkan IP:Port dari popup 'Kode Penyandingan', bukan IP:Port utama Wireless Debugging."
          )
        )
      }

      val exportedKey = exportKeyingMaterial(sslSocket)
        ?: return@withContext Result.failure(
          Exception(
            "Perangkat ini (Android ${Build.VERSION.RELEASE}) tidak mendukung TLS exportKeyingMaterial untuk Pairing Android 11+. Gunakan metode kabel USB OTG lalu aktifkan 'adb tcpip 5555'."
          )
        )

      val codeBytes = cleanCode.toByteArray(StandardCharsets.UTF_8)
      val password = ByteArray(codeBytes.size + exportedKey.size)
      System.arraycopy(codeBytes, 0, password, 0, codeBytes.size)
      System.arraycopy(exportedKey, 0, password, codeBytes.size, exportedKey.size)

      // 1. Generate & exchange SPAKE25519 messages
      val spake = Spake25519(
        role = Spake25519.Role.ALICE,
        myName = CLIENT_NAME,
        theirName = SERVER_NAME
      )
      val mySpakeMsg = spake.generateMsg(password)

      val input = DataInputStream(sslSocket.inputStream)
      val output = sslSocket.outputStream

      writePairingPacket(output, TYPE_SPAKE2_MSG, mySpakeMsg)
      val (peerType1, peerSpakeMsg) = readPairingPacket(input)
      if (peerType1 != TYPE_SPAKE2_MSG) {
        return@withContext Result.failure(
          Exception("Protokol pairing tidak cocok (tipe paket $peerType1). Pastikan Anda memasukkan Port Pairing, bukan Port Connect.")
        )
      }

      val sharedKey = spake.processMsg(peerSpakeMsg)
        ?: return@withContext Result.failure(
          Exception("Verifikasi kunci SPAKE2 gagal. Periksa kembali 6 digit Kode Pairing.")
        )

      // 2. Derive AES-128-GCM key via HKDF-SHA256
      val aesKey = hkdfSha256(ikm = sharedKey, salt = ByteArray(0), info = HKDF_INFO, length = 16)

      // 3. Build 8192-byte PeerInfo containing our ADB RSA public key
      val pubKeyBytes = AdbProtocolDriver.formatAdbPublicKey(keyPair)
      val myPeerInfo = ByteArray(PEER_INFO_SIZE)
      myPeerInfo[0] = PEER_INFO_TYPE_RSA_PUB_KEY
      val copyLen = minOf(pubKeyBytes.size, PEER_INFO_SIZE - 1)
      System.arraycopy(pubKeyBytes, 0, myPeerInfo, 1, copyLen)

      val encryptedPeerInfo = aesGcmEncrypt(aesKey, seq = 0L, plaintext = myPeerInfo)
      writePairingPacket(output, TYPE_PEER_INFO, encryptedPeerInfo)

      // 4. Read & decrypt server's PeerInfo (this proves the 6-digit pairing code matched!)
      val (peerType2, peerEncryptedInfo) = try {
        readPairingPacket(input)
      } catch (e: EOFException) {
        return@withContext Result.failure(
          Exception("Kode Pairing 6 digit SALAH atau sesi pairing sudah kedaluwarsa. Buka ulang 'Pasangkan dengan kode penyandingan' dan coba lagi.")
        )
      }
      if (peerType2 != TYPE_PEER_INFO) {
        return@withContext Result.failure(
          Exception("HP target menolak pertukaran PeerInfo (tipe $peerType2). Coba ulangi kode pairing baru.")
        )
      }

      val peerPlainInfo = try {
        aesGcmDecrypt(aesKey, seq = 0L, ciphertext = peerEncryptedInfo)
      } catch (e: AEADBadTagException) {
        Log.w(TAG, "PeerInfo AEADBadTagException from $host:$port (pairing code mismatch)")
        return@withContext Result.failure(
          Exception("Kode Pairing 6 digit SALAH! Silakan cek ulang 6 angka di layar HP target dan coba lagi.")
        )
      }

      // byte[0] is PeerInfo.type (1 = ADB_DEVICE_GUID), null-terminated string starts at byte[1]
      var guidEnd = 1
      while (guidEnd < peerPlainInfo.size && peerPlainInfo[guidEnd] != 0.toByte()) {
        guidEnd++
      }
      val deviceGuid = if (guidEnd > 1) {
        String(peerPlainInfo, 1, guidEnd - 1, StandardCharsets.UTF_8)
      } else {
        "Android-Target"
      }

      Log.i(TAG, "Wireless ADB pairing SUCCESS with $host:$port (guid=$deviceGuid)")
      Result.success(
        "Pairing BERHASIL dengan HP target ($deviceGuid)! Sekarang masukkan IP & Port UTAMA Wireless Debugging di Langkah 2 lalu tap Hubungkan."
      )
    } catch (e: Exception) {
      Log.e(TAG, "Wireless ADB pairing error: ${e.message}", e)
      Result.failure(Exception("Pairing gagal: ${e.message ?: e.javaClass.simpleName}"))
    } finally {
      try { sslSocket?.close() } catch (_: Exception) {}
      try { rawSocket?.close() } catch (_: Exception) {}
    }
  }

  private fun exportKeyingMaterial(sslSocket: SSLSocket): ByteArray? {
    // 1. Official Android 13+ (API 33+) API
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      try {
        val key = SSLSockets.exportKeyingMaterial(sslSocket, EXPORT_KEY_LABEL, null, EXPORT_KEY_LENGTH)
        if (key != null && key.size == EXPORT_KEY_LENGTH) return key
      } catch (e: Exception) {
        Log.w(TAG, "SSLSockets.exportKeyingMaterial failed: ${e.message}")
      }
    }

    // 2. Reflection on Android's bundled Conscrypt (API 29-32)
    val conscryptClasses = listOf(
      "com.android.org.conscrypt.Conscrypt",
      "org.conscrypt.Conscrypt"
    )
    for (clsName in conscryptClasses) {
      try {
        val cls = Class.forName(clsName)
        val method = cls.getMethod(
          "exportKeyingMaterial",
          SSLSocket::class.java,
          String::class.java,
          ByteArray::class.java,
          Int::class.javaPrimitiveType
        )
        val key = method.invoke(null, sslSocket, EXPORT_KEY_LABEL, null, EXPORT_KEY_LENGTH) as? ByteArray
        if (key != null && key.size == EXPORT_KEY_LENGTH) return key
      } catch (_: Exception) {}
    }

    // 3. Direct method on SSLSocket implementation (some OEM Conscrypt subclasses)
    try {
      val method = sslSocket.javaClass.getMethod(
        "exportKeyingMaterial",
        String::class.java,
        ByteArray::class.java,
        Int::class.javaPrimitiveType
      )
      val key = method.invoke(sslSocket, EXPORT_KEY_LABEL, null, EXPORT_KEY_LENGTH) as? ByteArray
      if (key != null && key.size == EXPORT_KEY_LENGTH) return key
    } catch (_: Exception) {}

    return null
  }

  private fun writePairingPacket(output: java.io.OutputStream, type: Byte, payload: ByteArray) {
    val header = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
    header.put(PROTOCOL_VERSION)
    header.put(type)
    header.putInt(payload.size)
    output.write(header.array())
    output.write(payload)
    output.flush()
  }

  private fun readPairingPacket(input: DataInputStream): Pair<Byte, ByteArray> {
    val header = ByteArray(6)
    input.readFully(header)
    val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
    val version = buf.get()
    val type = buf.get()
    val payloadLen = buf.int
    if (version != PROTOCOL_VERSION || payloadLen < 0 || payloadLen > 16384) {
      throw IOException("Header paket pairing tidak valid (v=$version, type=$type, len=$payloadLen)")
    }
    val payload = ByteArray(payloadLen)
    input.readFully(payload)
    return Pair(type, payload)
  }

  internal fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
    val extractMac = Mac.getInstance("HmacSHA256").apply {
      init(SecretKeySpec(actualSalt, "HmacSHA256"))
    }
    val prk = extractMac.doFinal(ikm)

    val out = ByteArray(length)
    var offset = 0
    var counter = 1
    var prevT = ByteArray(0)
    while (offset < length) {
      val expandMac = Mac.getInstance("HmacSHA256").apply {
        init(SecretKeySpec(prk, "HmacSHA256"))
      }
      expandMac.update(prevT)
      expandMac.update(info)
      expandMac.update(counter.toByte())
      prevT = expandMac.doFinal()
      val take = minOf(prevT.size, length - offset)
      System.arraycopy(prevT, 0, out, offset, take)
      offset += take
      counter++
    }
    return out
  }

  private fun makeGcmNonce(seq: Long): ByteArray {
    val nonce = ByteArray(12)
    ByteBuffer.wrap(nonce, 0, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(seq)
    return nonce
  }

  internal fun aesGcmEncrypt(key: ByteArray, seq: Long, plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, makeGcmNonce(seq)))
    return cipher.doFinal(plaintext)
  }

  internal fun aesGcmDecrypt(key: ByteArray, seq: Long, ciphertext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, makeGcmNonce(seq)))
    return cipher.doFinal(ciphertext)
  }
}
