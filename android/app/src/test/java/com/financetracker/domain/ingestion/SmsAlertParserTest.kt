package com.financetracker.domain.ingestion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsAlertParserTest {
    @Test
    fun sharedSyntheticCasesNormalizeIdenticallyToGmail() {
        val json = checkNotNull(javaClass.getResourceAsStream("/ingestion_cases.json"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        Json.parseToJsonElement(json).jsonArray.forEach { element ->
            val item = element.jsonObject
            fun field(key: String) = item[key]?.jsonPrimitive?.contentOrNull
            val body = checkNotNull(field("body"))
            val outcome = SmsAlertParser().parse(body)
            when (field("result")) {
                "failed" -> assertEquals(body, SmsParseResult.Malformed, outcome)
                "skipped" -> assertEquals(body, SmsParseResult.Skipped, outcome)
                else -> {
                    val facts = (outcome as SmsParseResult.Parsed).facts
                    assertEquals(body, field("amount"), facts.amount)
                    assertEquals(body, field("currency") ?: "INR", facts.currency)
                    assertEquals(body, field("direction"), facts.direction)
                    assertEquals(body, field("kind"), facts.kind)
                    assertEquals(body, field("merchant"), facts.merchant)
                    assertEquals(body, field("account"), facts.accountReference)
                    assertEquals(body, field("reference"), facts.externalReference)
                    assertEquals(body, field("timestamp"), facts.timestamp?.toString())
                }
            }
        }
    }

    @Test
    fun masksFullAccountAndCardNumbersToLastFourDigits() {
        val parsed = SmsAlertParser().parse(
            "INR 1,250.00 debited from account 4532123456789012 at SAMPLE STORE. Ref TXN998877.",
        ) as SmsParseResult.Parsed
        assertEquals("9012", parsed.facts.accountReference)
        assertTrue((parsed.facts.accountReference?.length ?: 0) <= 4)
        assertEquals("TXN998877", parsed.facts.externalReference)
    }
}
