package com.financetracker.presentation.planning

import com.financetracker.data.planning.PaymentConfirmation
import com.financetracker.domain.planning.PlanningSnapshot
import com.financetracker.domain.planning.RecurringWorkspace
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringContractTest {
    @Test
    fun expectedPaymentAndReminderSurviveAnEncryptedCacheRoundTrip() {
        val workspace = Json { ignoreUnknownKeys = true }.decodeFromString<RecurringWorkspace>(
            """
            {"schedules":[],"preferences":{"enabled":true,"lead_days":3},"more_due":false,
              "upcoming":[{"id":"sample","name":"Synthetic bill","amount":"30.10","currency":"INR",
              "status":"OVERDUE","due_date":"2026-12-10","transaction_type":"EXPENSE",
              "transaction_id":null,"attempts":0,"reminder_visible":true}]}
            """.trimIndent(),
        )
        val snapshot = PlanningSnapshot.Recurring(workspace, emptyList())
        val cached = Json.encodeToString(PlanningSnapshot.serializer(), snapshot)
        assertEquals(snapshot, Json.decodeFromString<PlanningSnapshot>(cached))
        assertTrue(workspace.upcoming.single().reminderVisible)
        assertEquals("30.10", workspace.upcoming.single().amount)
    }

    @Test
    fun selectingAnExistingTransactionDoesNotSendANewPaymentDate() {
        val body = Json.encodeToString(PaymentConfirmation.serializer(), PaymentConfirmation(transactionId = "canonical"))
        assertEquals("""{"transaction_id":"canonical"}""", body)
    }
}
