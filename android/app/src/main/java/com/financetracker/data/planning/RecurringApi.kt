package com.financetracker.data.planning

import com.financetracker.data.transactions.WirePosting
import com.financetracker.domain.planning.RecurringPayment
import com.financetracker.domain.planning.RecurringRule
import com.financetracker.domain.planning.RecurringRuleInput
import com.financetracker.domain.planning.RecurringWorkspace
import com.financetracker.domain.planning.ReminderPreferences
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
internal data class RuleState(val status: String, val version: Int)

@Serializable
internal data class PaymentConfirmation(
    @SerialName("payment_date") val date: String? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
)

/** Owner-scoped expected payment and preference endpoints. */
internal interface RecurringApi {
    @POST("recurring/sync")
    suspend fun sync(@Header("Authorization") token: String): RecurringWorkspace

    @POST("recurring")
    suspend fun create(@Header("Authorization") token: String, @Body body: RecurringRuleInput): RecurringRule

    @PUT("recurring/{id}")
    suspend fun edit(@Header("Authorization") token: String, @Path("id") id: String, @Body body: RecurringRuleInput): RecurringRule

    @POST("recurring/{id}/state")
    suspend fun state(@Header("Authorization") token: String, @Path("id") id: String, @Body body: RuleState): RecurringRule

    @GET("recurring/{id}/history")
    suspend fun history(@Header("Authorization") token: String, @Path("id") id: String, @Query("offset") offset: Int): List<RecurringPayment>

    @GET("recurring/occurrences/{id}/matches")
    suspend fun matches(@Header("Authorization") token: String, @Path("id") id: String): List<WirePosting>

    @POST("recurring/occurrences/{id}/confirm")
    suspend fun confirm(
        @Header("Authorization") token: String, @Path("id") id: String, @Header("Idempotency-Key") key: String,
        @Body body: PaymentConfirmation,
    ): RecurringPayment

    @POST("recurring/occurrences/{id}/dismiss")
    suspend fun dismiss(@Header("Authorization") token: String, @Path("id") id: String): RecurringPayment

    @PUT("recurring/preferences")
    suspend fun preferences(@Header("Authorization") token: String, @Body body: ReminderPreferences): ReminderPreferences
}
