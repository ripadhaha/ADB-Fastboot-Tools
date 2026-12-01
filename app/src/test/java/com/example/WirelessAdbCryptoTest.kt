package com.example

import com.example.service.AdbProtocolDriver
import com.example.service.AdbTlsCertGenerator
import com.example.service.AdbWirelessPairingClient
import com.example.service.Spake25519
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import javax.crypto.AEADBadTagException

class WirelessAdbCryptoTest {

  @Test
  fun selfSignedX509CertificateVerifiesAndBuildsSslContext() {
    val kpg = KeyPairGenerator.getInstance("RSA")
    kpg.initialize(2048)
    val kp = kpg.generateKeyPair()

    val cert = AdbTlsCertGenerator.generateSelfSignedX509(kp)
    assertEquals(3, cert.version)
    cert.checkValidity()
    cert.verify(kp.public)

    val sslCtx = AdbTlsCertGenerator.createAdbSslContext(kp)
    assertNotNull(sslCtx.socketFactory)
  }

  @Test
  fun adbAuthTokenSignatureMatchesAospRsaVerifySha1() {
    val kpg = KeyPairGenerator.getInstance("RSA")
    kpg.initialize(2048)
    val kp = kpg.generateKeyPair()

    // In AOSP adbd, RSA_verify(NID_sha1, token, 20, sig, ...) treats the 20-byte token
    // as an already-computed SHA-1 digest. Verify our signAdbAuthToken output validates
    // against Java's SHA1withRSA verifier for a known message whose SHA-1 equals `token`.
    val message = "adb-auth-test-payload".toByteArray(StandardCharsets.UTF_8)
    val sha1Digest = MessageDigest.getInstance("SHA-1").digest(message)
    assertEquals(20, sha1Digest.size)

    val signatureBytes = AdbProtocolDriver.signAdbAuthToken(kp.private, sha1Digest)

    val verifier = Signature.getInstance("SHA1withRSA")
    verifier.initVerify(kp.public)
    verifier.update(message)
    assertTrue("AdbProtocolDriver.signAdbAuthToken must produce valid PKCS#1 v1.5 SHA-1 DigestInfo signature", verifier.verify(signatureBytes))
  }

  @Test
  fun spake25519AliceAndBobDeriveIdenticalKeyAndRejectWrongPin() {
    val clientName = "adb pair client\u0000".toByteArray(StandardCharsets.UTF_8)
    val serverName = "adb pair server\u0000".toByteArray(StandardCharsets.UTF_8)
    val exportedKeyingMaterial = ByteArray(64).also { SecureRandom().nextBytes(it) }

    val passwordAlice = "482910".toByteArray(StandardCharsets.UTF_8) + exportedKeyingMaterial
    val passwordBob = "482910".toByteArray(StandardCharsets.UTF_8) + exportedKeyingMaterial

    val alice = Spake25519(Spake25519.Role.ALICE, clientName, serverName)
    val bob = Spake25519(Spake25519.Role.BOB, serverName, clientName)

    val aliceMsg = alice.generateMsg(passwordAlice)
    val bobMsg = bob.generateMsg(passwordBob)
    assertEquals(32, aliceMsg.size)
    assertEquals(32, bobMsg.size)

    val aliceKey = alice.processMsg(bobMsg)
    val bobKey = bob.processMsg(aliceMsg)
    assertNotNull(aliceKey)
    assertNotNull(bobKey)
    assertEquals(64, aliceKey!!.size)
    assertArrayEquals(aliceKey, bobKey)

    // Verify HKDF + AES-128-GCM 8192-byte PeerInfo round-trip
    val info = "adb pairing_auth aes-128-gcm key".toByteArray(StandardCharsets.UTF_8)
    val aesKeyAlice = AdbWirelessPairingClient.hkdfSha256(aliceKey, ByteArray(0), info, 16)
    val aesKeyBob = AdbWirelessPairingClient.hkdfSha256(bobKey!!, ByteArray(0), info, 16)
    assertArrayEquals(aesKeyAlice, aesKeyBob)

    val peerInfo = ByteArray(8192)
    peerInfo[0] = 0
    "test-adb-rsa-pubkey".toByteArray(StandardCharsets.UTF_8).copyInto(peerInfo, 1)

    val ct = AdbWirelessPairingClient.aesGcmEncrypt(aesKeyAlice, 0L, peerInfo)
    val pt = AdbWirelessPairingClient.aesGcmDecrypt(aesKeyBob, 0L, ct)
    assertArrayEquals(peerInfo, pt)

    // Wrong 6-digit pairing code must produce a different key and fail AES-GCM auth tag
    val wrongAlice = Spake25519(Spake25519.Role.ALICE, clientName, serverName)
    val wrongBob = Spake25519(Spake25519.Role.BOB, serverName, clientName)
    val wAliceMsg = wrongAlice.generateMsg("111111".toByteArray(StandardCharsets.UTF_8) + exportedKeyingMaterial)
    val wBobMsg = wrongBob.generateMsg("999999".toByteArray(StandardCharsets.UTF_8) + exportedKeyingMaterial)
    val wAliceKey = wrongAlice.processMsg(wBobMsg)!!
    val wBobKey = wrongBob.processMsg(wAliceMsg)!!
    assertFalse(wAliceKey.contentEquals(wBobKey))

    val wrongAesAlice = AdbWirelessPairingClient.hkdfSha256(wAliceKey, ByteArray(0), info, 16)
    val wrongAesBob = AdbWirelessPairingClient.hkdfSha256(wBobKey, ByteArray(0), info, 16)
    val wrongCt = AdbWirelessPairingClient.aesGcmEncrypt(wrongAesAlice, 0L, peerInfo)
    var authFailed = false
    try {
      AdbWirelessPairingClient.aesGcmDecrypt(wrongAesBob, 0L, wrongCt)
    } catch (_: AEADBadTagException) {
      authFailed = true
    }
    assertTrue("Wrong pairing code must fail AES-GCM authentication", authFailed)
  }

  @Test
  fun boringSslSpake2GeneratorPointsMatchExactCoordinatesAndSubgroup() {
    val expectedMx = java.math.BigInteger("31406539342727633121250288103050113562375374900226415211311216773867585644232")
    val expectedMy = java.math.BigInteger("21177308356423958466833845032658859666296341766942662650232962324899758529114")
    val expectedNx = java.math.BigInteger("49918732221787544735331783592030787422991506689877079631459872391322455579424")
    val expectedNy = java.math.BigInteger("54629554431565467720832445949441049581317094546788069926228343916274969994000")

    val m = Spake25519.debugDecodeAffine(Spake25519.BORINGSSL_M_HEX)
    val n = Spake25519.debugDecodeAffine(Spake25519.BORINGSSL_N_HEX)
    assertNotNull("BoringSSL M must decode cleanly", m)
    assertNotNull("BoringSSL N must decode cleanly", n)
    assertEquals("BoringSSL M.x mismatch", expectedMx, m!!.first)
    assertEquals("BoringSSL M.y mismatch", expectedMy, m.second)
    assertEquals("BoringSSL N.x mismatch", expectedNx, n!!.first)
    assertEquals("BoringSSL N.y mismatch", expectedNy, n.second)

    assertTrue("BoringSSL M must lie on Ed25519 with order dividing 8*L", Spake25519.debugIsOnCurveAndOrderDivides8L(Spake25519.BORINGSSL_M_HEX))
    assertTrue("BoringSSL N must lie on Ed25519 with order dividing 8*L", Spake25519.debugIsOnCurveAndOrderDivides8L(Spake25519.BORINGSSL_N_HEX))
  }
}
