package com.financetracker.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable internal data object Dashboard
@Serializable internal data class Insights(val month: String? = null)
@Serializable internal data class CategoryTransactions(val category: String, val start: String, val end: String)
@Serializable internal data object ManualTransaction
@Serializable internal data object Transactions
@Serializable internal data object Accounts
@Serializable internal data object Budgets
@Serializable internal data object SavingsGoals
@Serializable internal data object RecurringPayments
@Serializable internal data class ContributionHistory(val goalId: String, val currency: String)
@Serializable internal data object Profile
@Serializable internal data object ConnectedAccounts
@Serializable internal data object GmailConnection
@Serializable internal data object Synchronization
@Serializable internal data object PendingTransactions
@Serializable internal data object ImportSearch
@Serializable internal data class SplitExpenses(val transactionId: String? = null)
@Serializable internal data class FriendDetail(val friendId: String)
@Serializable internal data class GroupChat(val groupId: String)
@Serializable internal data class GroupDetails(val groupId: String)
