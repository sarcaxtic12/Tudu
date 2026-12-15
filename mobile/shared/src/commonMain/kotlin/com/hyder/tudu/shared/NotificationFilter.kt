package com.hyder.tudu.shared

/**
 * Pure-Kotlin representation of Android StatusBarNotification extras extracted
 * on-device prior to allowlist filtering, redaction detection, and server ingestion.
 * Zero Android framework imports — fully JVM & KMP testable.
 */
data class RawNotificationExtras(
    val packageName: String,
    val channelId: String? = null,
    val isGroupSummary: Boolean = false,
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val summaryText: String? = null,
    val infoText: String? = null,
    val textLines: List<String> = emptyList(),
    val postedAtUtcMs: Long,
    val tzIana: String = Temporal.DEFAULT_TZ_IANA,
)

sealed class NotificationFilterResult {
    data class Accepted(
        val payloadSha256: String,
        val packageName: String,
        val channelId: String?,
        val title: String,
        val body: String,
        val postedAtUtcMs: Long,
        val tzIana: String,
    ) : NotificationFilterResult()

    data class Redacted(
        val packageName: String,
        val postedAtUtcMs: Long,
    ) : NotificationFilterResult()

    data class Dropped(
        val reason: String,
    ) : NotificationFilterResult()
}

/**
 * Deterministic, pure-Kotlin notification allowlist, 7-extra merger, OS-redaction
 * detector, ignore-keyword filter, and SHA-256 payload hasher.
 */
object NotificationFilter {
    const val PACKAGE_CIBC = "com.cibc.android.mobi"
    const val PACKAGE_GOOGLE_WALLET = "com.google.android.apps.walletnfcrel"
    const val PACKAGE_GMS = "com.google.android.gms"
    const val PACKAGE_GPAY_INDIA = "com.google.android.apps.nbu.paisa.user"

    const val REASON_GROUP_SUMMARY = "GROUP_SUMMARY"
    const val REASON_PACKAGE_NOT_ALLOWLISTED = "PACKAGE_NOT_ALLOWLISTED"
    const val REASON_GMS_NON_PAYMENT = "GMS_NON_PAYMENT"
    const val REASON_IGNORED_KEYWORD = "IGNORED_KEYWORD"
    const val REASON_EMPTY_CONTENT = "EMPTY_CONTENT"

    private const val DEFAULT_REDACTED_EN = "sensitive notification content hidden"
    private const val DEFAULT_REDACTED_FR = "contenu de notification sensible masqué"
    private const val DEFAULT_REDACTED_FR_ASCII = "contenu de notification sensible masque"

    private val allowedPackages = setOf(
        PACKAGE_CIBC,
        PACKAGE_GOOGLE_WALLET,
        PACKAGE_GMS,
    )

    private val currencySignalRegex = Regex("""(\$|(?i)\b(?:CAD|USD)\b)""")
    private val cardOrTapSignalRegex = Regex(
        """(?i)(\b(?:visa|mastercard|interac|debit|credit|amex|american\s+express)\b|(?:••••|\*{4}|ending\s+in|se\s+terminant\s+par)\s*\d{4}\b)""",
    )

    private val lineSplitRegex = Regex("""\r?\n""")

    /**
     * Evaluates a captured notification's extras against the allowlist, group-summary guard,
     * 7-extra deduplicating merger, OS redaction detector, tight GMS payment filter, and
     * user-configured ignore keywords.
     */
    fun filter(
        extras: RawNotificationExtras,
        ignoreKeywords: List<String> = emptyList(),
        redactedMessage: String? = null,
    ): NotificationFilterResult {
        if (extras.isGroupSummary) {
            return NotificationFilterResult.Dropped(REASON_GROUP_SUMMARY)
        }

        val pkg = extras.packageName.trim()
        if (pkg == PACKAGE_GPAY_INDIA || pkg !in allowedPackages) {
            return NotificationFilterResult.Dropped(REASON_PACKAGE_NOT_ALLOWLISTED)
        }

        val (cleanTitle, cleanBody) = mergeExtras(extras)
        val combined = buildCombinedText(cleanTitle, cleanBody)
        if (combined.isEmpty()) {
            return NotificationFilterResult.Dropped(REASON_EMPTY_CONTENT)
        }

        if (isOsRedacted(cleanTitle, cleanBody, combined, redactedMessage)) {
            return NotificationFilterResult.Redacted(
                packageName = pkg,
                postedAtUtcMs = extras.postedAtUtcMs,
            )
        }

        if (pkg == PACKAGE_GMS) {
            val hasCurrency = currencySignalRegex.containsMatchIn(combined)
            val hasCardSignal = cardOrTapSignalRegex.containsMatchIn(combined)
            if (!hasCurrency || !hasCardSignal) {
                return NotificationFilterResult.Dropped(REASON_GMS_NON_PAYMENT)
            }
        }

        for (rawKeyword in ignoreKeywords) {
            val kw = rawKeyword.trim()
            if (kw.isNotEmpty() && combined.contains(kw, ignoreCase = true)) {
                return NotificationFilterResult.Dropped(REASON_IGNORED_KEYWORD)
            }
        }

        val tz = extras.tzIana.trim().ifEmpty { Temporal.DEFAULT_TZ_IANA }
        val sha = payloadSha256(
            packageName = pkg,
            title = cleanTitle,
            body = cleanBody,
            postedAtUtcMs = extras.postedAtUtcMs,
            channelId = extras.channelId,
        )

        return NotificationFilterResult.Accepted(
            payloadSha256 = sha,
            packageName = pkg,
            channelId = extras.channelId,
            title = cleanTitle,
            body = cleanBody,
            postedAtUtcMs = extras.postedAtUtcMs,
            tzIana = tz,
        )
    }

    /**
     * Computes lowercase 64-character hex SHA-256 matching server/src/routes/spendRoutes.ts:
     * `${package_name}|${channel_id ?? ''}|${title ?? ''}|${body ?? ''}|${posted_at_utc}`
     */
    fun payloadSha256(
        packageName: String,
        title: String,
        body: String,
        postedAtUtcMs: Long,
        channelId: String? = null,
    ): String {
        val canonical = "$packageName|${channelId.orEmpty()}|$title|$body|$postedAtUtcMs"
        return sha256Hex(canonical.encodeToByteArray())
    }

    internal fun sha256Hex(input: ByteArray): String {
        val digest = PureSha256.digest(input)
        val hexChars = "0123456789abcdef"
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[b ushr 4]
            out[i * 2 + 1] = hexChars[b and 0x0F]
        }
        return out.concatToString()
    }

    private fun mergeExtras(extras: RawNotificationExtras): Pair<String, String> {
        val cleanTitle = extras.title?.trim().orEmpty()
        val titleKey = cleanTitle.lowercase()

        val bodyLines = ArrayList<String>()
        val seenKeys = HashSet<String>()

        fun addLines(raw: String?) {
            if (raw.isNullOrBlank()) return
            for (part in raw.split(lineSplitRegex)) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                val key = trimmed.lowercase()
                if (titleKey.isNotEmpty() && key == titleKey) continue
                if (seenKeys.add(key)) {
                    bodyLines.add(trimmed)
                }
            }
        }

        val bigTextTrimmed = extras.bigText?.trim().orEmpty()
        val textTrimmed = extras.text?.trim().orEmpty()

        // Prefer bigText first; skip plain text only if bigText is a full superset of it.
        addLines(extras.bigText)
        if (textTrimmed.isNotEmpty() && (bigTextTrimmed.isEmpty() || !bigTextTrimmed.contains(textTrimmed, ignoreCase = true))) {
            addLines(extras.text)
        }
        for (line in extras.textLines) {
            addLines(line)
        }
        addLines(extras.subText)
        addLines(extras.summaryText)
        addLines(extras.infoText)

        return cleanTitle to bodyLines.joinToString("\n")
    }

    private fun buildCombinedText(title: String, body: String): String = when {
        title.isEmpty() -> body
        body.isEmpty() -> title
        else -> "$title\n$body"
    }

    private fun isOsRedacted(
        title: String,
        body: String,
        combined: String,
        redactedMessage: String?,
    ): Boolean {
        val custom = redactedMessage?.trim()
        if (!custom.isNullOrEmpty()) {
            if (combined.contains(custom, ignoreCase = true) ||
                title.equals(custom, ignoreCase = true) ||
                body.equals(custom, ignoreCase = true)
            ) {
                return true
            }
        }
        return combined.contains(DEFAULT_REDACTED_EN, ignoreCase = true) ||
            combined.contains(DEFAULT_REDACTED_FR, ignoreCase = true) ||
            combined.contains(DEFAULT_REDACTED_FR_ASCII, ignoreCase = true)
    }
}

/**
 * Pure-Kotlin FIPS 180-4 SHA-256 implementation with zero platform dependencies.
 */
private object PureSha256 {
    private val k = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
    )

    fun digest(input: ByteArray): ByteArray {
        var h0 = 0x6a09e667
        var h1 = 0xbb67ae85.toInt()
        var h2 = 0x3c6ef372
        var h3 = 0xa54ff53a.toInt()
        var h4 = 0x510e527f
        var h5 = 0x9b05688c.toInt()
        var h6 = 0x1f83d9ab
        var h7 = 0x5be0cd19

        val bitLength = input.size.toLong() * 8L
        val padRemainder = (input.size + 1) % 64
        val zeroPadBytes = if (padRemainder <= 56) 56 - padRemainder else 120 - padRemainder
        val padded = ByteArray(input.size + 1 + zeroPadBytes + 8)
        input.copyInto(padded, destinationOffset = 0)
        padded[input.size] = 0x80.toByte()

        val lenOffset = padded.size - 8
        for (i in 0 until 8) {
            padded[lenOffset + i] = ((bitLength ushr (56 - i * 8)) and 0xFFL).toByte()
        }

        val w = IntArray(64)
        var chunkStart = 0
        while (chunkStart < padded.size) {
            for (i in 0 until 16) {
                val base = chunkStart + i * 4
                w[i] = ((padded[base].toInt() and 0xFF) shl 24) or
                    ((padded[base + 1].toInt() and 0xFF) shl 16) or
                    ((padded[base + 2].toInt() and 0xFF) shl 8) or
                    (padded[base + 3].toInt() and 0xFF)
            }
            for (i in 16 until 64) {
                val w15 = w[i - 15]
                val s0 = w15.rotateRight(7) xor w15.rotateRight(18) xor (w15 ushr 3)
                val w2 = w[i - 2]
                val s1 = w2.rotateRight(17) xor w2.rotateRight(19) xor (w2 ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }

            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7

            for (i in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = h + s1 + ch + k[i] + w[i]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj

                h = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }

            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            h5 += f
            h6 += g
            h7 += h

            chunkStart += 64
        }

        val out = ByteArray(32)
        val words = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
        for (i in words.indices) {
            val word = words[i]
            val offset = i * 4
            out[offset] = ((word ushr 24) and 0xFF).toByte()
            out[offset + 1] = ((word ushr 16) and 0xFF).toByte()
            out[offset + 2] = ((word ushr 8) and 0xFF).toByte()
            out[offset + 3] = (word and 0xFF).toByte()
        }
        return out
    }
}
