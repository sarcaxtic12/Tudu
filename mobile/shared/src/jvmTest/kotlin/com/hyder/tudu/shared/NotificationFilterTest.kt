package com.hyder.tudu.shared

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NotificationFilterTest {

    @Test
    fun acceptsCibcNotificationAndComputesServerParitySha256() {
        val postedAt = 1765740000000L
        val extras = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_CIBC,
            channelId = "cibc_alerts",
            title = "CIBC Alert",
            text = "A purchase of $14.50 was made at TIM HORTONS #1234 on your CIBC card ending in 4321",
            postedAtUtcMs = postedAt,
            tzIana = "America/Toronto",
        )

        val result = NotificationFilter.filter(extras)
        val accepted = assertIs<NotificationFilterResult.Accepted>(result)
        assertEquals(NotificationFilter.PACKAGE_CIBC, accepted.packageName)
        assertEquals("cibc_alerts", accepted.channelId)
        assertEquals("CIBC Alert", accepted.title)
        assertEquals(
            "A purchase of $14.50 was made at TIM HORTONS #1234 on your CIBC card ending in 4321",
            accepted.body,
        )
        assertEquals(postedAt, accepted.postedAtUtcMs)
        assertEquals("America/Toronto", accepted.tzIana)

        val expectedCanonical =
            "${NotificationFilter.PACKAGE_CIBC}|cibc_alerts|${accepted.title}|${accepted.body}|$postedAt"
        val expectedJavaSha = MessageDigest.getInstance("SHA-256")
            .digest(expectedCanonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertEquals(64, accepted.payloadSha256.length)
        assertEquals(expectedJavaSha, accepted.payloadSha256)
    }

    @Test
    fun acceptsGoogleWalletNotification() {
        val extras = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_GOOGLE_WALLET,
            channelId = "wallet_purchases",
            title = "Tim Hortons",
            text = "$4.75 • Visa •••• 4321",
            postedAtUtcMs = 1765741000000L,
        )

        val accepted = assertIs<NotificationFilterResult.Accepted>(NotificationFilter.filter(extras))
        assertEquals(NotificationFilter.PACKAGE_GOOGLE_WALLET, accepted.packageName)
        assertEquals("Tim Hortons", accepted.title)
        assertEquals("$4.75 • Visa •••• 4321", accepted.body)
    }

    @Test
    fun tightGmsFilterAcceptsCurrencyPlusCardSignalsAndRejectsNoise() {
        val validCases = listOf(
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Loblaws",
                text = "$42.19 • Visa •••• 4321",
                postedAtUtcMs = 1765742000000L,
            ),
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Metro",
                text = "CAD 18.50 paid with Mastercard",
                postedAtUtcMs = 1765742001000L,
            ),
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Coffee Shop",
                text = "USD 5.25 on card ****9876",
                postedAtUtcMs = 1765742002000L,
            ),
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Farm Boy",
                text = "$27.00 card ending in 1122",
                postedAtUtcMs = 1765742003000L,
            ),
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Bakery",
                text = "$9.00 Interac Debit",
                postedAtUtcMs = 1765742004000L,
            ),
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Airline",
                text = "$199.00 Amex",
                postedAtUtcMs = 1765742005000L,
            ),
        )
        for (extras in validCases) {
            assertIs<NotificationFilterResult.Accepted>(
                NotificationFilter.filter(extras),
                "Expected GMS payment notification to be accepted: ${extras.text}",
            )
        }

        val rejectedCases = listOf(
            // Currency only, no card/network/masked digits
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Google Play",
                text = "You have $5.00 Play balance available",
                postedAtUtcMs = 1765742010000L,
            ),
            // Card signal only, no currency
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Google Wallet",
                text = "Your Visa •••• 4321 is ready for tap to pay",
                postedAtUtcMs = 1765742011000L,
            ),
            // Generic GMS noise
            RawNotificationExtras(
                packageName = NotificationFilter.PACKAGE_GMS,
                title = "Google Play services",
                text = "Backup complete",
                postedAtUtcMs = 1765742012000L,
            ),
        )
        for (extras in rejectedCases) {
            val dropped = assertIs<NotificationFilterResult.Dropped>(
                NotificationFilter.filter(extras),
                "Expected GMS non-payment notification to be dropped: ${extras.text}",
            )
            assertEquals(NotificationFilter.REASON_GMS_NON_PAYMENT, dropped.reason)
        }
    }

    @Test
    fun explicitlyDropsGpayIndiaAndNonAllowlistedPackages() {
        val gpayIndia = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_GPAY_INDIA,
            title = "Google Pay",
            text = "$10.00 Visa •••• 4321",
            postedAtUtcMs = 1765743000000L,
        )
        val droppedGpay = assertIs<NotificationFilterResult.Dropped>(NotificationFilter.filter(gpayIndia))
        assertEquals(NotificationFilter.REASON_PACKAGE_NOT_ALLOWLISTED, droppedGpay.reason)

        val randomApp = RawNotificationExtras(
            packageName = "com.example.chat",
            title = "Friend",
            text = "Sent you $20.00 on Visa",
            postedAtUtcMs = 1765743001000L,
        )
        val droppedRandom = assertIs<NotificationFilterResult.Dropped>(NotificationFilter.filter(randomApp))
        assertEquals(NotificationFilter.REASON_PACKAGE_NOT_ALLOWLISTED, droppedRandom.reason)
    }

    @Test
    fun dropsGroupSummaryImmediately() {
        val extras = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_CIBC,
            isGroupSummary = true,
            title = "2 new alerts",
            text = "A purchase of $12.00 was made at Metro",
            postedAtUtcMs = 1765744000000L,
        )

        val dropped = assertIs<NotificationFilterResult.Dropped>(NotificationFilter.filter(extras))
        assertEquals(NotificationFilter.REASON_GROUP_SUMMARY, dropped.reason)
    }

    @Test
    fun mergesAllSevenStandardExtrasWithoutDuplicateLines() {
        val extras = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_GOOGLE_WALLET,
            title = "Tim Hortons",
            text = "$4.50 • Visa •••• 4321",
            bigText = "Tim Hortons\n$4.50 • Visa •••• 4321\nPaid with Google Wallet",
            subText = "Ottawa ON",
            summaryText = "Paid with Google Wallet",
            infoText = "CAD",
            textLines = listOf(
                "$4.50 • Visa •••• 4321",
                "Reward points earned",
                "Ottawa ON",
            ),
            postedAtUtcMs = 1765745000000L,
        )

        val accepted = assertIs<NotificationFilterResult.Accepted>(NotificationFilter.filter(extras))
        assertEquals("Tim Hortons", accepted.title)
        assertEquals(
            listOf(
                "$4.50 • Visa •••• 4321",
                "Paid with Google Wallet",
                "Reward points earned",
                "Ottawa ON",
                "CAD",
            ).joinToString("\n"),
            accepted.body,
        )
    }

    @Test
    fun detectsOsRedactedNotificationsWithFallbackAndCustomMessage() {
        val defaultEn = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_CIBC,
            title = "CIBC",
            text = "Sensitive notification content hidden",
            postedAtUtcMs = 1765746000000L,
        )
        val redactedEn = assertIs<NotificationFilterResult.Redacted>(NotificationFilter.filter(defaultEn))
        assertEquals(NotificationFilter.PACKAGE_CIBC, redactedEn.packageName)
        assertEquals(1765746000000L, redactedEn.postedAtUtcMs)

        val defaultFr = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_GOOGLE_WALLET,
            title = "Google Wallet",
            text = "Contenu de notification sensible masqué",
            postedAtUtcMs = 1765746001000L,
        )
        assertIs<NotificationFilterResult.Redacted>(NotificationFilter.filter(defaultFr))

        val customOem = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_CIBC,
            title = "CIBC",
            text = "Unlock device to view private notification",
            postedAtUtcMs = 1765746002000L,
        )
        val redactedCustom = assertIs<NotificationFilterResult.Redacted>(
            NotificationFilter.filter(
                extras = customOem,
                redactedMessage = "unlock device to view private notification",
            ),
        )
        assertEquals(NotificationFilter.PACKAGE_CIBC, redactedCustom.packageName)
    }

    @Test
    fun dropsMatchingIgnoreKeywordsCaseInsensitively() {
        val extras = RawNotificationExtras(
            packageName = NotificationFilter.PACKAGE_CIBC,
            title = "CIBC Alert",
            text = "A purchase of $50.00 was made at ACME PAYROLL TEST",
            postedAtUtcMs = 1765747000000L,
        )

        val dropped = assertIs<NotificationFilterResult.Dropped>(
            NotificationFilter.filter(
                extras = extras,
                ignoreKeywords = listOf("  ", "payroll test", "something else"),
            ),
        )
        assertEquals(NotificationFilter.REASON_IGNORED_KEYWORD, dropped.reason)

        // Unmatched keyword still accepts
        assertIs<NotificationFilterResult.Accepted>(
            NotificationFilter.filter(
                extras = extras,
                ignoreKeywords = listOf("uber", "presto"),
            ),
        )
    }

    @Test
    fun pureKotlinSha256MatchesStandardFipsVectorsAndIsDeterministic() {
        // FIPS 180-4 standard SHA-256 test vectors
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            NotificationFilter.sha256Hex("".encodeToByteArray()),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            NotificationFilter.sha256Hex("abc".encodeToByteArray()),
        )
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            NotificationFilter.sha256Hex(
                "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray(),
            ),
        )

        // Determinism and sensitivity checks
        val h1 = NotificationFilter.payloadSha256("com.cibc.android.mobi", "Title", "Body", 1000L)
        val h2 = NotificationFilter.payloadSha256("com.cibc.android.mobi", "Title", "Body", 1000L)
        val h3 = NotificationFilter.payloadSha256("com.cibc.android.mobi", "Title", "Body", 1001L)
        val h4 = NotificationFilter.payloadSha256("com.cibc.android.mobi", "Title", "Body", 1000L, "ch1")
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
        assertNotEquals(h1, h4)
        assertTrue(h1.matches(Regex("^[0-9a-f]{64}$")))
    }

    @Test
    fun userPreferencesSnapshotDefaultsMatchTemporalBitmaskAndPhase4Contracts() {
        val prefs = UserPreferencesSnapshot()
        assertEquals(Temporal.ACTIVE_DAYS_MON_FRI, prefs.defaultActiveDaysMask)
        assertEquals(0b0111110, prefs.defaultActiveDaysMask)
        assertEquals("MONTHLY", prefs.defaultBudgetModeWire)
        assertEquals(15_000L, prefs.largePurchaseThresholdMinor)
        assertTrue(prefs.ignoreKeywords.isEmpty())
        assertEquals("[]", prefs.paymentInstrumentsJson)
        assertTrue(prefs.lockedBudgetMonths.isEmpty())
        assertEquals(0L, prefs.bankedSavingsYtdMinor)
        assertTrue(prefs.settledMonths.isEmpty())
        assertEquals(0, prefs.redactedNotificationCount)
    }
}
