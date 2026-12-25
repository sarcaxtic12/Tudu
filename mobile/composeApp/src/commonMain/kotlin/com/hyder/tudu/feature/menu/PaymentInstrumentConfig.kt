package com.hyder.tudu.feature.menu

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class PaymentInstrumentConfig(
    val id: String,
    val label: String,
    val last4: String,
    val kind: String, // "DEBIT_INTERAC" | "VISA_DEBIT" | "CREDIT_CARD"
) {
    val kindDisplayLabel: String
        get() = when (kind.uppercase()) {
            KIND_DEBIT_INTERAC -> "Debit Interac"
            KIND_VISA_DEBIT -> "Visa Debit"
            KIND_CREDIT_CARD -> "Credit Card"
            else -> kind
        }

    companion object {
        const val KIND_DEBIT_INTERAC = "DEBIT_INTERAC"
        const val KIND_VISA_DEBIT = "VISA_DEBIT"
        const val KIND_CREDIT_CARD = "CREDIT_CARD"

        val VALID_KINDS: List<String> = listOf(
            KIND_DEBIT_INTERAC,
            KIND_VISA_DEBIT,
            KIND_CREDIT_CARD,
        )

        private val json = Json { ignoreUnknownKeys = true }
        private val listSerializer = ListSerializer(serializer())

        fun parseList(rawJson: String?): List<PaymentInstrumentConfig> {
            if (rawJson.isNullOrBlank()) return emptyList()
            return runCatching {
                json.decodeFromString(listSerializer, rawJson)
            }.getOrDefault(emptyList())
        }

        fun encodeList(items: List<PaymentInstrumentConfig>): String =
            json.encodeToString(listSerializer, items)

        fun normalizeKind(raw: String): String = when (raw.trim().uppercase()) {
            KIND_DEBIT_INTERAC -> KIND_DEBIT_INTERAC
            KIND_VISA_DEBIT -> KIND_VISA_DEBIT
            KIND_CREDIT_CARD -> KIND_CREDIT_CARD
            else -> KIND_DEBIT_INTERAC
        }
    }
}
