package com.example.service

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Pure-Kotlin BoringSSL-compatible SPAKE2 over Ed25519 (SPAKE25519).
 *
 * Implements the exact specification used by Android 11+ `adbd` Wireless Debugging Pairing
 * (`packages/modules/adb/pairing_auth` -> BoringSSL `crypto/curve25519/spake25519.cc`):
 * - Curve: Twisted Edwards Ed25519 (p = 2^255 - 19, d = -121665/121666 mod p, order L)
 * - Fixed generators M and N from BoringSSL / RFC 9382 ("edwards25519 point generation seed (M/N)")
 * - Password scalar: SHA-512(password) -> little-endian mod L
 * - Transcript hash: SHA-512 over 8-byte little-endian length-prefixed
 *   (alice_name, bob_name, alice_msg, bob_msg, dh_shared, password_hash[64])
 */
class Spake25519(
  private val role: Role,
  private val myName: ByteArray,
  private val theirName: ByteArray
) {
  enum class Role { ALICE, BOB }

  private var state: Int = STATE_INIT
  private var privateScalar: BigInteger = BigInteger.ZERO
  private var passwordScalar: BigInteger = BigInteger.ZERO
  private var passwordHash: ByteArray = ByteArray(64)
  private var myMsg: ByteArray = ByteArray(32)

  /**
   * Generates the 32-byte SPAKE2 public message to transmit to the peer.
   */
  fun generateMsg(password: ByteArray, random: SecureRandom = SecureRandom()): ByteArray {
    check(state == STATE_INIT) { "SPAKE2 generateMsg already called" }

    // 1. Compute SHA-512(password) -> 64-byte password_hash & reduce mod L -> password_scalar
    passwordHash = MessageDigest.getInstance("SHA-512").digest(password)
    passwordScalar = decodeLittleEndian(passwordHash).mod(L)

    // 2. Generate random 32-byte clamped scalar (multiple of 8 so cofactor is always cleared)
    val privBytes = ByteArray(32)
    random.nextBytes(privBytes)
    privBytes[0] = (privBytes[0].toInt() and 248).toByte()
    privBytes[31] = (privBytes[31].toInt() and 63).toByte()
    privBytes[31] = (privBytes[31].toInt() or 64).toByte()
    privateScalar = decodeLittleEndian(privBytes)

    // 3. Compute X = privateScalar * B + passwordScalar * (M if ALICE else N)
    val p = scalarMult(BASE_POINT, privateScalar)
    val maskPoint = if (role == Role.ALICE) POINT_M else POINT_N
    val q = scalarMult(maskPoint, passwordScalar)
    val msgPoint = pointAdd(p, q)

    myMsg = encodePoint(msgPoint)
    state = STATE_MSG_GENERATED
    return myMsg.copyOf()
  }

  /**
   * Processes the peer's 32-byte SPAKE2 message and derives the 64-byte shared key material.
   * Returns null if the peer's point is invalid or produces the identity element.
   */
  fun processMsg(theirMsg: ByteArray): ByteArray? {
    check(state == STATE_MSG_GENERATED) { "SPAKE2 processMsg called in invalid state" }
    state = STATE_DONE

    if (theirMsg.size != 32) return null
    val theirPoint = decodePoint(theirMsg) ?: return null

    // 1. Unblind peer point: S = theirPoint - passwordScalar * (N if ALICE else M)
    val peerMaskPoint = if (role == Role.ALICE) POINT_N else POINT_M
    val q = scalarMult(peerMaskPoint, passwordScalar)
    val unblinded = pointAdd(theirPoint, pointNegate(q))

    // 2. Compute shared point K = privateScalar * S (privateScalar is a multiple of 8)
    val kPoint = scalarMult(unblinded, privateScalar)
    if (isIdentity(kPoint)) return null
    val dhShared = encodePoint(kPoint)

    // 3. Derive 64-byte key via BoringSSL SHA-512 length-prefixed transcript
    val sha512 = MessageDigest.getInstance("SHA-512")
    if (role == Role.ALICE) {
      updateWithLengthPrefix(sha512, myName)
      updateWithLengthPrefix(sha512, theirName)
      updateWithLengthPrefix(sha512, myMsg)
      updateWithLengthPrefix(sha512, theirMsg)
    } else {
      updateWithLengthPrefix(sha512, theirName)
      updateWithLengthPrefix(sha512, myName)
      updateWithLengthPrefix(sha512, theirMsg)
      updateWithLengthPrefix(sha512, myMsg)
    }
    updateWithLengthPrefix(sha512, dhShared)
    updateWithLengthPrefix(sha512, passwordHash)

    return sha512.digest()
  }

  private fun updateWithLengthPrefix(md: MessageDigest, data: ByteArray) {
    val lenBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
    lenBuf.putLong(data.size.toLong())
    md.update(lenBuf.array())
    md.update(data)
  }

  companion object {
    private const val STATE_INIT = 0
    private const val STATE_MSG_GENERATED = 1
    private const val STATE_DONE = 2

    // Field prime p = 2^255 - 19
    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))

    // Prime subgroup order L = 2^252 + 27742317777372353535851937790883648493
    private val L: BigInteger = BigInteger.ONE.shiftLeft(252)
      .add(BigInteger("27742317777372353535851937790883648493"))

    // Curve parameter d = -121665 / 121666 mod p
    private val D: BigInteger = BigInteger.valueOf(-121665)
      .multiply(BigInteger.valueOf(121666).modInverse(P))
      .mod(P)

    private val TWO_D: BigInteger = D.shiftLeft(1).mod(P)

    // sqrt(-1) mod p = 2^((p-1)/4) mod p
    private val SQRT_MINUS_1: BigInteger = BigInteger.valueOf(2)
      .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)

    private val P_PLUS_3_DIV_8: BigInteger = P.add(BigInteger.valueOf(3)).shiftRight(3)

    // Extended homogeneous coordinates (X : Y : Z : T) where x = X/Z, y = Y/Z, xy = T/Z
    private data class ExtPoint(
      val x: BigInteger,
      val y: BigInteger,
      val z: BigInteger,
      val t: BigInteger
    )

    private val IDENTITY = ExtPoint(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

    // Standard Ed25519 base point B: y = 4/5 mod p, positive (even) x
    private val BASE_POINT: ExtPoint by lazy {
      val y = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
      val x = recoverX(y, sign = 0) ?: error("Invalid Ed25519 base point")
      ExtPoint(x, y, BigInteger.ONE, x.multiply(y).mod(P))
    }

    // Exact BoringSSL crypto/curve25519/spake25519.cc generator points M and N
    // (NOTE: Android adbd uses BoringSSL's pre-RFC-9382 M_str / N_str constants, NOT RFC 9382!)
    // BoringSSL M:
    //   x = 31406539342727633121250288103050113562375374900226415211311216773867585644232
    //   y = 21177308356423958466833845032658859666296341766942662650232962324899758529114
    internal const val BORINGSSL_M_HEX =
      "5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"

    // BoringSSL N:
    //   x = 49918732221787544735331783592030787422991506689877079631459872391322455579424
    //   y = 54629554431565467720832445949441049581317094546788069926228343916274969994000
    internal const val BORINGSSL_N_HEX =
      "10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778"

    private val POINT_M: ExtPoint by lazy {
      decodePoint(hexToBytes(BORINGSSL_M_HEX))
        ?: error("Invalid BoringSSL SPAKE2 point M")
    }

    private val POINT_N: ExtPoint by lazy {
      decodePoint(hexToBytes(BORINGSSL_N_HEX))
        ?: error("Invalid BoringSSL SPAKE2 point N")
    }

    internal fun debugDecodeAffine(hex: String): Pair<BigInteger, BigInteger>? {
      val pt = decodePoint(hexToBytes(hex)) ?: return null
      val zInv = pt.z.modInverse(P)
      return Pair(pt.x.multiply(zInv).mod(P), pt.y.multiply(zInv).mod(P))
    }

    internal fun debugIsOnCurveAndOrderDivides8L(hex: String): Boolean {
      val pt = decodePoint(hexToBytes(hex)) ?: return false
      val zInv = pt.z.modInverse(P)
      val x = pt.x.multiply(zInv).mod(P)
      val y = pt.y.multiply(zInv).mod(P)
      val x2 = x.multiply(x).mod(P)
      val y2 = y.multiply(y).mod(P)
      val lhs = y2.subtract(x2).mod(P)
      val rhs = BigInteger.ONE.add(D.multiply(x2).mod(P).multiply(y2).mod(P)).mod(P)
      if (lhs != rhs) return false
      val order8L = L.shiftLeft(3)
      return !isIdentity(pt) && isIdentity(scalarMult(pt, order8L))
    }

    private fun isIdentity(pt: ExtPoint): Boolean {
      val zInv = pt.z.modInverse(P)
      val x = pt.x.multiply(zInv).mod(P)
      val y = pt.y.multiply(zInv).mod(P)
      return x == BigInteger.ZERO && y == BigInteger.ONE
    }

    private fun pointNegate(pt: ExtPoint): ExtPoint {
      return ExtPoint(
        x = P.subtract(pt.x).mod(P),
        y = pt.y,
        z = pt.z,
        t = P.subtract(pt.t).mod(P)
      )
    }

    // Complete addition formula for twisted Edwards curve with a = -1 (Hisil et al. 2008)
    private fun pointAdd(p1: ExtPoint, p2: ExtPoint): ExtPoint {
      val a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P)
      val b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P)
      val c = TWO_D.multiply(p1.t).mod(P).multiply(p2.t).mod(P)
      val d = p1.z.multiply(p2.z).shiftLeft(1).mod(P)
      val e = b.subtract(a).mod(P)
      val f = d.subtract(c).mod(P)
      val g = d.add(c).mod(P)
      val h = b.add(a).mod(P)
      val x3 = e.multiply(f).mod(P)
      val y3 = g.multiply(h).mod(P)
      val t3 = e.multiply(h).mod(P)
      val z3 = f.multiply(g).mod(P)
      return ExtPoint(x3, y3, z3, t3)
    }

    private fun pointDouble(pt: ExtPoint): ExtPoint {
      return pointAdd(pt, pt)
    }

    private fun scalarMult(base: ExtPoint, scalar: BigInteger): ExtPoint {
      var result = IDENTITY
      var addend = base
      val bitLen = scalar.bitLength()
      for (i in 0 until bitLen) {
        if (scalar.testBit(i)) {
          result = pointAdd(result, addend)
        }
        addend = pointDouble(addend)
      }
      return result
    }

    private fun encodePoint(pt: ExtPoint): ByteArray {
      val zInv = pt.z.modInverse(P)
      val x = pt.x.multiply(zInv).mod(P)
      val y = pt.y.multiply(zInv).mod(P)
      val out = encodeLittleEndian32(y)
      if (x.testBit(0)) {
        out[31] = (out[31].toInt() or 0x80).toByte()
      }
      return out
    }

    private fun decodePoint(bytes: ByteArray): ExtPoint? {
      if (bytes.size != 32) return null
      val copy = bytes.copyOf()
      val sign = (copy[31].toInt() ushr 7) and 1
      copy[31] = (copy[31].toInt() and 0x7F).toByte()
      val y = decodeLittleEndian(copy)
      if (y >= P) return null
      val x = recoverX(y, sign) ?: return null
      return ExtPoint(x, y, BigInteger.ONE, x.multiply(y).mod(P))
    }

    // Recover x from y on -x^2 + y^2 = 1 + d*x^2*y^2  =>  x^2 = (y^2 - 1) / (d*y^2 + 1) mod p
    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
      val y2 = y.multiply(y).mod(P)
      val u = y2.subtract(BigInteger.ONE).mod(P)
      val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
      if (v == BigInteger.ZERO) return null
      val x2 = u.multiply(v.modInverse(P)).mod(P)
      if (x2 == BigInteger.ZERO) {
        return if (sign == 1) null else BigInteger.ZERO
      }
      var x = x2.modPow(P_PLUS_3_DIV_8, P)
      if (x.multiply(x).subtract(x2).mod(P) != BigInteger.ZERO) {
        x = x.multiply(SQRT_MINUS_1).mod(P)
      }
      if (x.multiply(x).subtract(x2).mod(P) != BigInteger.ZERO) {
        return null
      }
      if ((if (x.testBit(0)) 1 else 0) != sign) {
        x = P.subtract(x).mod(P)
      }
      return x
    }

    private fun decodeLittleEndian(bytes: ByteArray): BigInteger {
      val be = ByteArray(bytes.size)
      for (i in bytes.indices) {
        be[bytes.size - 1 - i] = bytes[i]
      }
      return BigInteger(1, be)
    }

    private fun encodeLittleEndian32(value: BigInteger): ByteArray {
      val be = value.toByteArray()
      val out = ByteArray(32)
      var bi = be.size - 1
      var oi = 0
      while (bi >= 0 && oi < 32) {
        out[oi] = be[bi]
        bi--
        oi++
      }
      return out
    }

    private fun hexToBytes(hex: String): ByteArray {
      val len = hex.length / 2
      val out = ByteArray(len)
      for (i in 0 until len) {
        out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
      }
      return out
    }
  }
}
