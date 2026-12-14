package com.financetracker.data.splits

import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.Share
import com.financetracker.domain.splits.SplitBill
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

@Serializable
internal data class WireFriend(val id: String, val name: String, val archived: Boolean, val balances: Map<String, String>) {
    fun toDomain() = Friend(id, name, archived, balances)
}

@Serializable
internal data class WireShare(
    @SerialName("friend_id") val friend: String,
    val amount: String,
    @SerialName("settled_amount") val settled: String,
    @SerialName("outstanding_amount") val outstanding: String,
) {
    fun toDomain() = Share(friend, amount, settled, outstanding)
}

@Serializable
internal data class WireSplit(
    val id: String,
    @SerialName("transaction_id") val transactionId: String,
    val description: String?,
    val currency: String,
    @SerialName("gross_amount") val gross: String,
    @SerialName("refunded_amount") val refunded: String,
    @SerialName("personal_amount") val personal: String,
    val version: Int,
    val voided: Boolean,
    val shares: List<WireShare>,
) {
    fun toDomain() = SplitBill(id, transactionId, description ?: "Shared payment", currency, gross, refunded, personal,
        version, voided, shares.map(WireShare::toDomain))
}

@Serializable
internal data class WireCash(
    val id: String,
    @SerialName("friend_id") val friend: String?,
    val kind: CashKind,
    val currency: String,
    val amount: String,
    @SerialName("created_at") val date: String,
    @SerialName("reverses_id") val reverses: String?,
) {
    fun toDomain() = CashEvent(id, friend, kind, currency, amount, date, reverses)
}

@Serializable
internal data class FriendChange(val name: String? = null, val archived: Boolean? = null)

@Serializable
internal data class MemberInput(@SerialName("friend_id") val id: String, val value: String? = null)

@Serializable
internal data class AllocationInput(
    val strategy: String, val members: List<MemberInput>, @SerialName("personal_value") val personal: String? = null,
)

@Serializable
internal data class CreateSplit(
    @SerialName("transaction_id") val transaction: String, val version: Int, val allocation: AllocationInput,
)

@Serializable
internal data class EditSplit(val version: Int, val allocation: AllocationInput)

@Serializable
internal data class Receive(
    @SerialName("split_id") val split: String, @SerialName("friend_id") val friend: String,
    @SerialName("account_id") val account: String, val amount: String,
)

@Serializable
internal data class RefundInput(val version: Int, val amount: String)

internal interface SplitApi {
    @GET("friends")
    suspend fun friends(@Header("Authorization") token: String): List<WireFriend>

    @GET("splits")
    suspend fun bills(@Header("Authorization") token: String): List<WireSplit>

    @GET("settlements")
    suspend fun history(@Header("Authorization") token: String): List<WireCash>

    @POST("friends")
    suspend fun addFriend(@Header("Authorization") token: String, @Body body: FriendChange): WireFriend

    @PATCH("friends/{id}")
    suspend fun editFriend(@Header("Authorization") token: String, @Path("id") id: String, @Body body: FriendChange): WireFriend

    @POST("splits")
    suspend fun create(@Header("Authorization") token: String, @Body body: CreateSplit): WireSplit

    @PATCH("splits/{id}")
    suspend fun edit(@Header("Authorization") token: String, @Path("id") id: String, @Body body: EditSplit): WireSplit

    @POST("settlements")
    suspend fun receive(
        @Header("Authorization") token: String, @Header("Idempotency-Key") key: String, @Body body: Receive,
    ): WireCash

    @POST("splits/{id}/refunds")
    suspend fun refund(
        @Header("Authorization") token: String, @Path("id") id: String,
        @Header("Idempotency-Key") key: String, @Body body: RefundInput,
    ): WireCash

    @POST("settlements/{id}/reverse")
    suspend fun reverse(@Header("Authorization") token: String, @Path("id") id: String): WireCash
}
