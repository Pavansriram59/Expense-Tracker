package com.financetracker.data.transactions

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostingSplitShareTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun mapsPersonalAmountOnlyWhenPresent() {
        val nonSplit = json.decodeFromString<WirePosting>(
            """
            {
              "id": "tx-1",
              "user_id": "owner-1",
              "account_id": "acc-1",
              "transaction_type": "EXPENSE",
              "amount": "120.00",
              "original_amount": "120.00",
              "personal_amount": null,
              "currency": "INR",
              "transaction_date": "2027-01-02T03:00:00Z",
              "version": 1,
              "status": "CONFIRMED",
              "sources": []
            }
            """.trimIndent(),
        ).forOwner("owner-1")
        assertNull(nonSplit.personalAmountMinor)

        val split = json.decodeFromString<WirePosting>(
            """
            {
              "id": "tx-2",
              "user_id": "owner-1",
              "account_id": "acc-1",
              "transaction_type": "EXPENSE",
              "amount": "2000.00",
              "original_amount": "2000.00",
              "personal_amount": "500.00",
              "currency": "INR",
              "transaction_date": "2027-01-02T03:00:00Z",
              "version": 1,
              "status": "CONFIRMED",
              "sources": []
            }
            """.trimIndent(),
        ).forOwner("owner-1")
        assertEquals(200_000L, split.amountMinor)
        assertEquals(50_000L, split.personalAmountMinor)

        val legacyCached = json.decodeFromString<WirePosting>(
            """
            {
              "id": "tx-3",
              "user_id": "owner-1",
              "account_id": "acc-1",
              "transaction_type": "EXPENSE",
              "amount": "300.00",
              "original_amount": "300.00",
              "currency": "INR",
              "transaction_date": "2027-01-02T03:00:00Z",
              "version": 1,
              "status": "CONFIRMED",
              "sources": []
            }
            """.trimIndent(),
        ).forOwner("owner-1")
        assertNull(legacyCached.personalAmountMinor)
    }
}
