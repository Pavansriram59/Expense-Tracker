package com.financetracker.presentation.planning

import com.financetracker.domain.planning.RecurringPayment
import com.financetracker.domain.planning.RecurringRule
import com.financetracker.domain.planning.ReminderPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RecurringUiLogicTest {
    private fun payment(
        id: String = "p1",
        name: String = "Netflix",
        amount: String = "649.00",
        currency: String = "INR",
        status: String = "PENDING",
        due: String = "2027-01-05",
    ) = RecurringPayment(
        id = id,
        name = name,
        amount = amount,
        currency = currency,
        status = status,
        attempts = 0,
        due = due,
        type = "EXPENSE",
        reminderVisible = false,
    )

    private fun rule(
        id: String = "r1",
        name: String = "House Rent",
        amount: String = "15000.00",
        currency: String = "INR",
        status: String = "ACTIVE",
        frequency: String = "MONTHLY",
        category: String? = "Housing",
        type: String = "EXPENSE",
        lead: Int? = null,
        nextDue: String? = "2027-02-07",
    ) = RecurringRule(
        id = id,
        name = name,
        amount = amount,
        currency = currency,
        status = status,
        version = 1,
        frequency = frequency,
        category = category,
        accountId = "acc-1",
        type = type,
        start = "2027-01-01",
        end = null,
        lead = lead,
        nextDue = nextDue,
    )

    @Test
    fun blankTemplateReturnsNeutralMonthlyExpenseDefaults() {
        val defaults = initialScheduleDefaults(null)
        assertEquals("", defaults.name)
        assertEquals("EXPENSE", defaults.type)
        assertEquals("MONTHLY", defaults.frequency)
        assertEquals("", defaults.category)
    }

    @Test
    fun rentTemplatePrefillsHousingMonthlyExpense() {
        val defaults = initialScheduleDefaults(RecurringTemplate.RENT)
        assertEquals("Rent", defaults.name)
        assertEquals("EXPENSE", defaults.type)
        assertEquals("MONTHLY", defaults.frequency)
        assertEquals("Housing", defaults.category)
    }

    @Test
    fun subscriptionTemplatePrefillsSubscriptionsMonthlyExpense() {
        val defaults = initialScheduleDefaults(RecurringTemplate.SUBSCRIPTION)
        assertEquals("Subscription", defaults.name)
        assertEquals("EXPENSE", defaults.type)
        assertEquals("MONTHLY", defaults.frequency)
        assertEquals("Subscriptions", defaults.category)
    }

    @Test
    fun utilitiesTemplatePrefillsBillsAndUtilitiesMonthlyExpense() {
        val defaults = initialScheduleDefaults(RecurringTemplate.UTILITIES)
        assertEquals("Utilities", defaults.name)
        assertEquals("EXPENSE", defaults.type)
        assertEquals("MONTHLY", defaults.frequency)
        assertEquals("Bills & utilities", defaults.category)
    }

    @Test
    fun bentoSummaryGroupsUpcomingTotalsPerCurrencyWithoutMixing() {
        val summary = buildRecurringBentoSummary(
            upcoming = listOf(
                payment(id = "1", amount = "649.00", currency = "INR"),
                payment(id = "2", amount = "15000.00", currency = "INR"),
                payment(id = "3", amount = "12.50", currency = "USD"),
            ),
            schedules = listOf(
                rule(id = "r1", amount = "15000.00", currency = "INR", status = "ACTIVE"),
                rule(id = "r2", amount = "10.00", currency = "USD", status = "ACTIVE"),
                rule(id = "r3", amount = "1500.00", currency = "INR", status = "PAUSED"),
            ),
        )
        assertEquals(2, summary.dueTotals.size)
        assertEquals("₹15649.00", summary.dueTotals[0].formattedAmount)
        assertEquals("$12.50", summary.dueTotals[1].formattedAmount)
        assertEquals(3, summary.expectedCount)
        assertEquals(2, summary.activeCount)
        assertEquals(1, summary.pausedCount)
        assertNull(summary.singleCurrencyMonthlyTotal)
    }

    @Test
    fun bentoSummaryIncludesSingleCurrencyMonthlyTotalWhenAllActiveAreMonthly() {
        val summary = buildRecurringBentoSummary(
            upcoming = emptyList(),
            schedules = listOf(
                rule(id = "r1", amount = "15000.00", currency = "INR", status = "ACTIVE", frequency = "MONTHLY"),
                rule(id = "r2", amount = "1299.00", currency = "INR", status = "ACTIVE", frequency = "MONTHLY"),
                rule(id = "r3", amount = "1500.00", currency = "INR", status = "PAUSED", frequency = "MONTHLY"),
            ),
        )
        assertEquals("₹16299.00", summary.singleCurrencyMonthlyTotal?.formattedAmount)
    }

    @Test
    fun paymentUrgencyClassifiesOverdueAndDueSoonCorrectly() {
        val today = LocalDate.of(2027, 1, 1)
        assertEquals(PaymentUrgency.DUE_SOON, paymentUrgency(payment(due = "2027-01-05"), today))
        assertEquals(PaymentUrgency.OVERDUE, paymentUrgency(payment(due = "2026-12-30"), today))
        assertEquals(PaymentUrgency.OVERDUE, paymentUrgency(payment(status = "OVERDUE", due = "2027-01-10"), today))
        assertNull(paymentUrgency(payment(due = "2027-01-20"), today))
        assertNull(paymentUrgency(payment(status = "CONFIRMED", due = "2027-01-01"), today))
    }

    @Test
    fun reminderBannerStatusReflectsPermissionAndPreferenceWithoutContradictions() {
        val prefsEnabled = ReminderPreferences(enabled = true, days = 3)
        val prefsDisabled = ReminderPreferences(enabled = false, days = 1)
        assertEquals("Alerts off · 3 days before due", reminderBannerStatus(prefsEnabled, false))
        assertEquals("Reminders disabled · 1 day before due", reminderBannerStatus(prefsDisabled, true))
        assertEquals("Reminders on · 3 days before due", reminderBannerStatus(prefsEnabled, true))
    }

    @Test
    fun scheduleCategoryResolutionUsesCatalogAndNameFallbacks() {
        assertEquals("housing", resolveScheduleCategoryId(rule(name = "Flat", category = "Housing")))
        assertEquals("bills", resolveScheduleCategoryId(rule(name = "Broadband Fiber", category = null)))
        assertEquals("subscriptions", resolveScheduleCategoryId(rule(name = "Spotify", category = null)))
        assertEquals("health", resolveScheduleCategoryId(rule(name = "Gym Membership", category = null)))
        assertEquals("salary", resolveScheduleCategoryId(rule(name = "Monthly Salary", category = null, type = "INCOME")))
    }

    @Test
    fun scheduleSubtitleAndReminderLabelFormatStatesCleanly() {
        val activeRule = rule(status = "ACTIVE", frequency = "MONTHLY", nextDue = "2027-02-07", lead = 5)
        val pausedRule = rule(status = "PAUSED", frequency = "WEEKLY", nextDue = null)
        assertEquals("Monthly · Next 2027-02-07", scheduleRowSubtitle(activeRule))
        assertEquals("Weekly · Paused", scheduleRowSubtitle(pausedRule))
        assertEquals("Reminder: 5 days before", scheduleReminderLabel(activeRule, ReminderPreferences(true, 3)))
        assertEquals("Reminder: 3 days before", scheduleReminderLabel(pausedRule, ReminderPreferences(true, 3)))
        assertNull(scheduleReminderLabel(activeRule, ReminderPreferences(false, 3)))
        assertEquals("N", paymentMonogram("netflix"))
    }
}
