package com.hyder.tudu.shared

import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * RFC 9562 monotonic UUIDv7 generator and 16-byte BLOB <-> 36-char string codec.
 * Client-generated primary keys allow offline creation without ID rewriting and
 * deterministic tie-breaking in composite keyset pagination.
 */
object UuidV7 {
    private var lastTimestampMs: Long = 0L
    private var monotonicCounter: Int = 0
    private val hexChars = "0123456789abcdef".toCharArray()
    private val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    @OptIn(ExperimentalTime::class)
    fun generate(nowMs: Long = Clock.System.now().toEpochMilliseconds()): String =
        formatBytes(generateBytes(nowMs))

    @OptIn(ExperimentalTime::class)
    fun generateBytes(nowMs: Long = Clock.System.now().toEpochMilliseconds()): ByteArray {
        val ts = if (nowMs < 0L) 0L else nowMs
        val effectiveTs: Long
        val counter: Int
        if (ts > lastTimestampMs) {
            lastTimestampMs = ts
            monotonicCounter = Random.nextInt(0, 0x0800)
            effectiveTs = lastTimestampMs
            counter = monotonicCounter
        } else {
            monotonicCounter = (monotonicCounter + 1) and 0x0FFF
            if (monotonicCounter == 0) {
                lastTimestampMs += 1L
            }
            effectiveTs = lastTimestampMs
            counter = monotonicCounter
        }

        val bytes = Random.nextBytes(16)
        // 48-bit big-endian Unix timestamp in milliseconds
        bytes[0] = ((effectiveTs ushr 40) and 0xFF).toByte()
        bytes[1] = ((effectiveTs ushr 32) and 0xFF).toByte()
        bytes[2] = ((effectiveTs ushr 24) and 0xFF).toByte()
        bytes[3] = ((effectiveTs ushr 16) and 0xFF).toByte()
        bytes[4] = ((effectiveTs ushr 8) and 0xFF).toByte()
        bytes[5] = (effectiveTs and 0xFF).toByte()

        // Version 7 (0111) + 12-bit monotonic rand_a
        bytes[6] = (0x70 or ((counter ushr 8) and 0x0F)).toByte()
        bytes[7] = (counter and 0xFF).toByte()

        // RFC 9562 variant 10xx
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()

        return bytes
    }

    fun formatBytes(bytes: ByteArray): String {
        require(bytes.size == 16) { "UUID byte array must be exactly 16 bytes, got ${bytes.size}" }
        val out = CharArray(36)
        var outIdx = 0
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) {
                out[outIdx++] = '-'
            }
            val v = bytes[i].toInt() and 0xFF
            out[outIdx++] = hexChars[v ushr 4]
            out[outIdx++] = hexChars[v and 0x0F]
        }
        return out.concatToString()
    }

    fun parseToBytes(uuid: String): ByteArray {
        require(isValid(uuid)) { "Invalid UUID string: $uuid" }
        val clean = uuid.replace("-", "")
        val out = ByteArray(16)
        for (i in 0 until 16) {
            val hi = hexDigit(clean[i * 2])
            val lo = hexDigit(clean[i * 2 + 1])
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun extractTimestampMs(uuid: String): Long = extractTimestampMs(parseToBytes(uuid))

    fun extractTimestampMs(bytes: ByteArray): Long {
        require(bytes.size == 16) { "UUID byte array must be exactly 16 bytes" }
        var ts = 0L
        for (i in 0 until 6) {
            ts = (ts shl 8) or (bytes[i].toLong() and 0xFFL)
        }
        return ts
    }

    fun isValid(value: String): Boolean = uuidRegex.matches(value)

    fun compareBytesUnsigned(a: ByteArray, b: ByteArray): Int {
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            val av = a[i].toInt() and 0xFF
            val bv = b[i].toInt() and 0xFF
            if (av != bv) return av.compareTo(bv)
        }
        return a.size.compareTo(b.size)
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> throw IllegalArgumentException("Invalid hex digit: $c")
    }
}
