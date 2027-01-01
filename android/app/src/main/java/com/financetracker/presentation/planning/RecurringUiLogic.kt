package com.financetracker.presentation.planning

import com.financetracker.domain.planning.RecurringPayment
import com.financetracker.domain.planning.RecurringRule
import com.financetracker.domain.planning.ReminderPreferences
import com.financetracker.domain.transactions.CategoryCatalog
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.presentation.components.formatCurrencyAmount
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Client-side defaults for creating a recurring schedule from a quick template card. */
internal enum class RecurringTemplate(
    val id: String,
    val label: String,
    val subtitle: String,
    val defaultName: String,
    val defaultCategory: String,
    val defaultFrequency: String = "MONTHLY",
    val defaultType: String = "EXPENSE",
) {
    RENT(
        id = "rent",
        label = "Rent",
        subtitle = "Monthly · Housing",
        defaultName = "Rent",
        defaultCategory = "Housing",
    ),
    SUBSCRIPTION(
        id = "subscription",
        label = "Subscription",
        subtitle = "Monthly · Digital",
        defaultName = "Subscription",
        defaultCategory = "Subscriptions",
    ),
    UTILITIES(
        id = "utilities",
        label = "Utilities",
        subtitle = "Monthly · Bills",
        defaultName = "Utilities",
        defaultCategory = "Bills & utilities",
    ),
}

/** Seed values used by the schedule editor when starting a new rule or editing an existing one. */
internal data class ScheduleEditorDefaults(
    val name: String,
    val type: String,
    val frequency: String,
    val category: String,
)

/** Per-currency monetary sum for a list of recurring amounts. */
internal data class CurrencyTotal(
    val currency: String,
    val formattedAmount: String,
)

/** Glanceable KPI summary derived from the current [com.financetracker.domain.planning.RecurringWorkspace]. */
internal data class RecurringBentoSummary(
    val dueTotals: List<CurrencyTotal>,
    val expectedCount: Int,
    val activeCount: Int,
    val pausedCount: Int,
    val singleCurrencyMonthlyTotal: CurrencyTotal?,
)

/** Timing urgency badge for an expected recurring payment. */
internal enum class PaymentUrgency(val label: String) {
    OVERDUE("Overdue"),
    DUE_SOON("Due soon"),
}

/** Returns initial editor fields for [template], or neutral defaults when creating a blank schedule. */
internal fun initialScheduleDefaults(template: RecurringTemplate?): ScheduleEditorDefaults =
    if (template != null) {
        ScheduleEditorDefaults(
            name = template.defaultName,
            type = template.defaultType,
            frequency = template.defaultFrequency,
            category = template.defaultCategory,
        )
    } else {
        ScheduleEditorDefaults(
            name = "",
            type = "EXPENSE",
            frequency = "MONTHLY",
            category = "",
        )
    }

/** Aggregates upcoming payment totals per currency and counts active/paused schedules. */
internal fun buildRecurringBentoSummary(
    upcoming: List<RecurringPayment>,
    schedules: List<RecurringRule>,
): RecurringBentoSummary {
    val dueTotals = sumAmountsByCurrency(upcoming.map { it.currency to it.amount })
    val activeRules = schedules.filter { it.status == "ACTIVE" }
    val pausedCount = schedules.count { it.status == "PAUSED" }
    val monthlyActive = activeRules.filter { it.frequency == "MONTHLY" }
    val monthlyTotals = sumAmountsByCurrency(monthlyActive.map { it.currency to it.amount })
    val singleMonthly = monthlyTotals.singleOrNull()?.takeIf { monthlyActive.size == activeRules.size }
    return RecurringBentoSummary(
        dueTotals = dueTotals,
        expectedCount = upcoming.size,
        activeCount = activeRules.size,
        pausedCount = pausedCount,
        singleCurrencyMonthlyTotal = singleMonthly,
    )
}

/** Sums decimal strings grouped by uppercase ISO currency code without mixing currencies. */
internal fun sumAmountsByCurrency(entries: List<Pair<String, String>>): List<CurrencyTotal> {
    if (entries.isEmpty()) return emptyList()
    val totals = linkedMapOf<String, BigDecimal>()
    for ((rawCurrency, rawAmount) in entries) {
        val code = rawCurrency.trim().uppercase(Locale.ROOT)
        val amount = rawAmount.trim().toBigDecimalOrNull() ?: continue
        totals[code] = (totals[code] ?: BigDecimal.ZERO).add(amount)
    }
    return totals.entries.map { (code, sum) ->
        val plain = sum.setScale(2, RoundingMode.HALF_UP).toPlainString()
        CurrencyTotal(currency = code, formattedAmount = formatCurrencyAmount(code, plain))
    }
}

/** Computes an urgency badge for an unconfirmed expected payment relative to [today]. */
internal fun paymentUrgency(payment: RecurringPayment, today: LocalDate): PaymentUrgency? {
    if (payment.status == "CONFIRMED") return null
    if (payment.status == "OVERDUE") return PaymentUrgency.OVERDUE
    val dueDate = runCatching { LocalDate.parse(payment.due.take(10)) }.getOrNull() ?: return null
    val daysUntilDue = ChronoUnit.DAYS.between(today, dueDate)
    return when {
        daysUntilDue < 0 -> PaymentUrgency.OVERDUE
        daysUntilDue in 0..5 -> PaymentUrgency.DUE_SOON
        else -> null
    }
}

/** Returns an accurate, non-contradictory reminder status message based on permission and preference. */
internal fun reminderBannerStatus(preferences: ReminderPreferences, notificationsGranted: Boolean): String {
    val leadLabel = if (preferences.days == 1) "1 day before due" else "${preferences.days} days before due"
    return when {
        !notificationsGranted -> "Alerts off · $leadLabel"
        !preferences.enabled -> "Reminders disabled · $leadLabel"
        else -> "Reminders on · $leadLabel"
    }
}

/** Returns a single uppercase monogram letter for an expected payment badge. */
internal fun paymentMonogram(name: String): String =
    name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "R"

/** Formats wire status/frequency constants into title case for UI display. */
internal fun humanizeEnumLabel(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(Locale.ROOT) }

/** Builds the concise subtitle for a grouped schedule row. */
internal fun scheduleRowSubtitle(rule: RecurringRule): String {
    val frequency = humanizeEnumLabel(rule.frequency)
    return when {
        rule.status == "PAUSED" -> "$frequency · Paused"
        rule.status == "CANCELLED" -> "$frequency · Cancelled"
        !rule.nextDue.isNullOrBlank() -> "$frequency · Next ${rule.nextDue}"
        else -> frequency
    }
}

/** Resolves the best built-in category icon id for a recurring schedule. */
internal fun resolveScheduleCategoryId(rule: RecurringRule): String {
    val kind = if (rule.type == "INCOME") LedgerKind.INCOME else LedgerKind.EXPENSE
    CategoryCatalog.resolveCategory(kind, rule.category)?.id?.let { return it }
    val name = rule.name.trim().lowercase(Locale.ROOT)
    return when {
        kind == LedgerKind.INCOME -> when {
            "salary" in name || "payroll" in name || "stipend" in name -> "salary"
            "freelance" in name || "invoice" in name -> "freelance"
            else -> "other_income"
        }
        "rent" in name || "lease" in name || "housing" in name || "maintenance" in name -> "housing"
        "broadband" in name || "internet" in name || "wifi" in name || "electric" in name ||
            "water" in name || "gas" in name || "mobile" in name || "utility" in name || "bill" in name -> "bills"
        "netflix" in name || "spotify" in name || "prime" in name || "subscription" in name ||
            "icloud" in name || "hotstar" in name || "youtube" in name -> "subscriptions"
        "gym" in name || "health" in name || "fitness" in name || "insurance" in name -> "health"
        else -> "other"
    }
}

/** Formats the reminder lead-time pill label shown inside the schedule actions bottom sheet. */
internal fun scheduleReminderLabel(rule: RecurringRule, preferences: ReminderPreferences): String? {
    if (!preferences.enabled) return null
    val days = rule.lead ?: preferences.days
    return if (days == 1) "Reminder: 1 day before" else "Reminder: $days days before"
}
