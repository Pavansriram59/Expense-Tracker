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
        val merchant = UpiNamedVpa.find(alert)?.groupValues?.get(1)?.let(::cleanMerchant)
            ?.takeIf { it.isNotEmpty() && !NotParty.containsMatchIn(it) }
            ?: UpiParty.find(alert)?.let { match ->
                val display = cleanMerchant(match.groupValues[2].ifEmpty { match.groupValues[3] })
                if (display.isNotEmpty() && !NotParty.containsMatchIn(display)) display else match.groupValues[1].trim()
            }
            ?: UpiInfo.find(alert)?.groupValues?.get(1)?.let(::cleanMerchant)
                ?.takeIf { it.isNotEmpty() && !NotParty.containsMatchIn(it) }
            ?: Party.findAll(alert).map { cleanMerchant(it.groupValues[1]) }
                .firstOrNull { it.isNotEmpty() && !NotParty.containsMatchIn(it) }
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
        Iso.find(alert)?.let {
            return OffsetDateTime.parse(it.value.uppercase(Locale.ROOT).replace(' ', 'T')).toInstant()
        }
        IsoIst.find(alert)?.let {
            val (year, month, day, hour, minute, second, meridiem) = it.destructured
            return istInstant(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(),
                second.toIntOrNull() ?: 0, meridiem.ifEmpty { null })
        }
        Ist.find(alert)?.let {
            val (day, month, year, hour, minute, second, meridiem) = it.destructured
            return istInstant(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(),
                second.toIntOrNull() ?: 0, meridiem.ifEmpty { null })
        }
        MonthIst.find(alert)?.let {
            val (day, monthName, year, hour, minute, second, meridiem) = it.destructured
            val month = MonthIndex[monthName.take(3).lowercase(Locale.ROOT)] ?: return null
            return istInstant(year.toInt(), month, day.toInt(), hour.toInt(), minute.toInt(),
                second.toIntOrNull() ?: 0, meridiem.ifEmpty { null })
        }
        DateIso.find(alert)?.let {
            val (year, month, day) = it.destructured
            return istInstant(year.toInt(), month.toInt(), day.toInt(), 0, 0, 0, null)
        }
        DateNumeric.find(alert)?.let {
            val (day, month, year) = it.destructured
            return istInstant(year.toInt(), month.toInt(), day.toInt(), 0, 0, 0, null)
        }
        DateMonth.find(alert)?.let {
            val (day, monthName, year) = it.destructured
            val month = MonthIndex[monthName.take(3).lowercase(Locale.ROOT)] ?: return null
            return istInstant(year.toInt(), month, day.toInt(), 0, 0, 0, null)
        }
    } catch (_: DateTimeException) {
        null
    }

    private fun istInstant(
        year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int, meridiem: String?,
    ): Instant {
        val fullYear = if (year < 100) year + 2000 else year
        val resolvedHour = if (meridiem != null) {
            if (hour !in 1..12) throw DateTimeException("Invalid 12-hour value.")
            when (meridiem.uppercase(Locale.ROOT)) {
                "AM" -> if (hour == 12) 0 else hour
                else -> if (hour == 12) 12 else hour + 12
            }
        } else hour
        return LocalDateTime.of(fullYear, month, day, resolvedHour, minute, second)
            .toInstant(ZoneOffset.ofHoursMinutes(5, 30))
    }

    private companion object {
        val Whitespace = Regex("""[\s\p{Z}]+""")
        val Limit = pattern("""\b(?:avl\.?|available|remaining|closing|current)\s+(?:bal(?:ance)?|limit)\b""")
        val Skip = pattern(
            """\b(?:OTP|one.time (?:password|code)|verification code""" +
                """|passcode|login code|security code|auth(?:entication|orization) code|secret code""" +
                """|2FA|two.factor|MPIN|TPIN|UPI PIN|ATM PIN|card PIN|CVV|CVC""" +
                """|do not share (?:this|your) (?:otp|code|pin|password)""" +
                """|amount due|statement ready""" +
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
        val UpiStop = """(?:at|to|from|on|via|under|through|using|with|if\s+(?:you|this|not)|not\s+(?:you|done|authorized)|please\s+(?:note|contact|call|do)|your\s+(?:upi|transaction|account|a/c)|upi\s+ref|ref(?:erence)?|rrn|utr|avl\.?|available|call|report|to\s+report)"""
        val UpiNamedVpa = pattern(
            """\b(?:to|from)\s*:?\s+([A-Za-z][A-Za-z0-9 &'+_-]{1,79}?)""" +
                """\s*\(\s*(?:vpa\s*[:#]?\s+)?[A-Za-z0-9._-]+@[A-Za-z0-9-]+(?![A-Za-z0-9-]|\.[A-Za-z0-9])\s*\)""",
        )
        val UpiInfo = pattern("""\bupi/[A-Za-z0-9-]+/([A-Za-z][A-Za-z0-9 &'+_-]{1,79}?)(?=/|[.,;!]|$)""")
        val UpiParty = pattern(
            """\b(?:(?:to|from)\s*:?\s+(?:vpa\s*[:#]?\s+)?|vpa\s*[:#]?\s+)""" +
                """([A-Za-z0-9._-]+@[A-Za-z0-9-]+)(?![A-Za-z0-9-]|\.[A-Za-z0-9])""" +
                """(?:\s*\(\s*([A-Za-z][A-Za-z0-9 &'+_.-]{0,79}?)\s*\)|\s+(?:[-/:]\s+|\*+)?(?!$UpiStop\b)([A-Za-z][A-Za-z0-9 &'+_-]{1,79}?))?""" +
                """(?=\s+$UpiStop\b|\*+|[.,;!()]|$)""",
        )
        val Party = pattern(
            """\b(?:at|to|from)\s*:?\s+([A-Z][A-Z0-9 &'+_-]{1,79}?)""" +
                """(?=\s+(?:at|to|from|on|via|under|through|using|with|upi\s+ref|ref(?:erence)?|rrn|utr)\b|[.,;!()*]|$)""",
        )
        val TrailingRail = pattern("""\s+(?:under|via|through)\s+upi\b.*$""")
        val NotParty = pattern(
            """^(?:a/c|acct|account|card|upi|vpa|bank|your\b)|[0-9]{4}|@""" +
                """|\bbank(?:\s+of\s+[a-z]+)?$|\bbank\s+(?:a/c|acct|account|card)\b""" +
                """|\b(?:support\s+you|help\s+you|assist\s+you|serve\s+you|every\s+step|reach\s+out""" +
                """|thank\s+you|warm\s+regards|best\s+regards|customer\s+(?:care|service|support)""" +
                """|disclaimer|unsubscribe|privacy\s+policy|terms\s+(?:and|&)\s+conditions""" +
                """|do\s+not\s+share|not\s+authorized|please\s+note|click\s+here)\b""",
        )

        fun cleanMerchant(raw: String): String =
            TrailingRail.replace(raw, "").trim(' ', '-', '/', ':', '*')
        const val Sep = """(?:[T ]|\s+at\s+)"""
        const val Meridiem = """(?:\s*(AM|PM))?"""
        const val Months = """(Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?""" +
            """|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)"""
        val Iso = pattern("""\b\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:\.\d{1,6})?(?:Z|[+-]\d{2}:\d{2})(?!\w)""")
        val IsoIst = pattern("""\b(\d{4})-(\d{2})-(\d{2})$Sep(\d{1,2}):(\d{2})(?::(\d{2}))?$Meridiem(?:\s+IST)?\b""")
        val Ist = pattern("""\b(\d{2})[/-](\d{2})[/-](\d{4}|\d{2})$Sep(\d{1,2}):(\d{2})(?::(\d{2}))?$Meridiem(?:\s+IST)?\b""")
        val MonthIst = pattern("""\b(\d{1,2})[\s-]+$Months,?[\s-]+(\d{4}|\d{2})$Sep(\d{1,2}):(\d{2})(?::(\d{2}))?$Meridiem(?:\s+IST)?\b""")
        const val DatePrefix = """\b(?:on|dated?)\s*:?\s*"""
        val DateIso = pattern("""$DatePrefix(\d{4})-(\d{2})-(\d{2})(?!\d)""")
        val DateNumeric = pattern("""$DatePrefix(\d{2})[/-](\d{2})[/-](\d{4}|\d{2})(?!\d)""")
        val DateMonth = pattern("""$DatePrefix(\d{1,2})[\s-]+$Months,?[\s-]+(\d{4}|\d{2})(?!\d)""")
        val MonthIndex = mapOf(
            "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
            "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
        )

        fun pattern(value: String) = Regex(value, RegexOption.IGNORE_CASE)
    }
}
