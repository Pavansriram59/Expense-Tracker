package com.financetracker.domain.ingestion

import java.math.BigDecimal
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject

/** Minimized SMS facts matching the backend transaction observation contract. */
internal data class SmsFacts(
    val amount: String,
    val currency: String,
    val direction: String?,
    val kind: String,
    val timestamp: Instant?,
    val merchant: String?,
    val accountReference: String?,
    val externalReference: String?,
    val confidence: String,
)

/** Separates non-financial input from recognized alerts that cannot be normalized. */
internal sealed interface SmsParseResult {
    data class Parsed(val facts: SmsFacts) : SmsParseResult
    data object Skipped : SmsParseResult
    data object Malformed : SmsParseResult
}

/** Parses one financial alert entirely on-device, independent of the Android SMS API. */
internal class SmsAlertParser @Inject constructor() {
    /** Extract supported transaction facts without storing the original text. */
    fun parse(body: String): SmsParseResult {
        if (body.length > 12_000) return SmsParseResult.Malformed
        val text = body.trim().replace(Whitespace, " ")
        if (Skip.containsMatchIn(text)) return SmsParseResult.Skipped
        val alert = Limit.split(text, limit = 2).first()
        val (kind, direction) = classification(alert) ?: return SmsParseResult.Skipped
        val money = Money.findAll(alert).toList().singleOrNull() ?: return SmsParseResult.Malformed
        val (currencyToken, amountText) = money.destructured
        if (!Amount.matches(amountText)) return SmsParseResult.Malformed
        val amount = BigDecimal(amountText.replace(",", "")).setScale(2)
        if (amount.signum() <= 0 || amount.precision() > 14) return SmsParseResult.Malformed
        val currency = currencyToken.trimEnd('.').uppercase(Locale.ROOT)
        val account = Account.find(alert)?.groupValues?.get(1)?.takeLast(4)
        val reference = Reference.find(alert)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        val merchant = Party.findAll(alert).map { it.groupValues[1].trim() }
            .firstOrNull { !NotParty.containsMatchIn(it) }
        val timestamp = transactionTime(alert)
        val confidence = if (timestamp != null && merchant != null && direction != null) "0.90" else "0.55"
        return SmsParseResult.Parsed(
            SmsFacts(amount.toPlainString(), Currencies[currency] ?: currency, direction, kind,
                timestamp, merchant, account, reference, confidence),
        )
    }

    private fun classification(alert: String): Pair<String, String?>? {
        val debit = Debit.containsMatchIn(alert)
        val credit = Credit.containsMatchIn(alert)
        val direction = when {
            debit && !credit -> "debit"
            credit && !debit -> "credit"
            else -> null
        }
        return when {
            Reversal.containsMatchIn(alert) && (debit || credit || Reversed.containsMatchIn(alert)) ->
                "reversal" to direction.takeIf { it == "credit" }
            Refund.containsMatchIn(alert) && (credit || debit || Refunded.containsMatchIn(alert)) ->
                "refund" to direction
            debit || credit -> "payment" to direction
            else -> null
        }
    }

    private fun transactionTime(alert: String): Instant? = try {
        val iso = Iso.find(alert)?.value
        if (iso != null) {
            OffsetDateTime.parse(iso.uppercase(Locale.ROOT).replace(' ', 'T')).toInstant()
        } else {
            Ist.find(alert)?.let {
                val (day, month, year, hour, minute, second) = it.destructured
                LocalDateTime.of(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(),
                    second.toIntOrNull() ?: 0).toInstant(ZoneOffset.ofHoursMinutes(5, 30))
            }
        }
    } catch (_: DateTimeException) {
        null
    }

    private companion object {
        val Whitespace = Regex("""[\s\p{Z}]+""")
        val Limit = pattern("""\b(?:avl\.?|available|remaining|closing|current)\s+(?:bal(?:ance)?|limit)\b""")
        val Skip = pattern(
            """\b(?:OTP|one.time (?:password|code)|verification code|amount due|statement ready""" +
                """|declined|unsuccessful|failed|not (?:debited|credited)|pending""" +
                """|(?:refund|reversal) (?:requested|initiated|scheduled)|will be (?:debited|credited|refunded)""" +
                """|forwarded message|original message)\b""",
        )
        val Debit = pattern("""\b(?:debited|charged|spent|withdrawn|paid)\b""")
        val Credit = pattern("""\b(?:credited|deposited|received)\b""")
        val Refund = pattern("""\brefund(?:ed)?\b""")
        val Refunded = pattern("""\brefunded\b""")
        val Reversal = pattern("""\b(?:reversal|reversed)\b""")
        val Reversed = pattern("""\breversed\b""")
        val Money = pattern("""(?<!\w)(INR|Rs\.?|₹|USD|EUR|GBP|€|£)\s*([0-9][0-9,]*(?:\.[0-9]+)?)(?![\w,])""")
        val Amount = Regex("""(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,2})?""")
        val Currencies = mapOf("RS" to "INR", "₹" to "INR", "€" to "EUR", "£" to "GBP")
        val Account = pattern(
            """\b(?:a/c|acct\.?|account|card)\s*(?:no\.?|number|ending(?:\s+in)?|[:#])?\s*""" +
                """(?:[X*•-]\s*)*(\d{4,19})(?!\d)""",
        )
        val Reference = pattern(
            """\b(?:ref(?:erence)?|rrn|utr|txn(?:\s+id)?|transaction\s+id)""" +
                """\s*(?:no\.?|number|id)?\s*[:#]?\s*([A-Z0-9][A-Z0-9-]{4,39})\b""",
        )
        val Party = pattern(
            """\b(?:at|to|from)\s+([A-Z][A-Z0-9 &'+_-]{1,79}?)""" +
                """(?=\s+(?:at|to|from|on|via|using|with|upi\s+ref|ref(?:erence)?|rrn|utr)\b|[.,;!]|$)""",
        )
        val NotParty = pattern("""^(?:a/c|acct|account|card|upi|vpa|bank)\b|[0-9]{4}|@""")
        val Iso = pattern("""\b\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:Z|[+-]\d{2}:\d{2})(?!\w)""")
        val Ist = pattern("""\b(\d{2})[/-](\d{2})[/-](\d{4})[ T](\d{2}):(\d{2})(?::(\d{2}))?\s+IST\b""")

        fun pattern(value: String) = Regex(value, RegexOption.IGNORE_CASE)
    }
}
