package com.financetracker.domain.planning

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class RecurringRuleInput(
    val name: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("transaction_type") val type: String,
    val amount: String,
    val frequency: String,
    @SerialName("start_date") val start: String,
    @SerialName("end_date") val end: String?,
    val category: String?,
    @SerialName("reminder_days") val lead: Int?,
    val version: Int? = null,
)

@Serializable
internal data class RecurringRule(
    val id: String, val name: String, val amount: String, val currency: String, val status: String,
    val version: Int, val frequency: String, val category: String?,
    @SerialName("account_id") val accountId: String,
    @SerialName("transaction_type") val type: String,
    @SerialName("start_date") val start: String,
    @SerialName("end_date") val end: String?,
    @SerialName("reminder_days") val lead: Int?,
    @SerialName("next_due_date") val nextDue: String?,
)

@Serializable
internal data class RecurringPayment(
    val id: String, val name: String, val amount: String, val currency: String,
    val status: String, val attempts: Int,
    @SerialName("due_date") val due: String,
    @SerialName("transaction_type") val type: String,
    @SerialName("reminder_visible") val reminderVisible: Boolean,
    @SerialName("last_error_detail") val error: String? = null,
)

@Serializable
internal data class ReminderPreferences(val enabled: Boolean, @SerialName("lead_days") val days: Int)

@Serializable
internal data class RecurringWorkspace(
    val schedules: List<RecurringRule>,
    val upcoming: List<RecurringPayment>,
    val preferences: ReminderPreferences,
    @SerialName("more_due") val moreDue: Boolean,
)

@Serializable
internal data class RecurringOption(val id: String, val label: String)
