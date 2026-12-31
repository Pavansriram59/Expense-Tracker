package com.financetracker.data.splits

import com.financetracker.domain.splits.CashEvent
import com.financetracker.domain.splits.CashKind
import com.financetracker.domain.splits.Friend
import com.financetracker.domain.splits.GroupStatus
import com.financetracker.domain.splits.Share
import com.financetracker.domain.splits.SplitBill
import com.financetracker.domain.splits.SplitGroup
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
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
internal data class WireGroup(
    val id: String,
    val name: String,
    val description: String? = null,
    val archived: Boolean = false,
    val version: Int = 1,
    @SerialName("member_ids") val memberIds: List<String> = emptyList(),
    @SerialName("bill_ids") val billIds: List<String> = emptyList(),
    @SerialName("total_gross") val totalGross: Map<String, String> = emptyMap(),
    @SerialName("total_outstanding") val totalOutstanding: Map<String, String> = emptyMap(),
    val status: String = "empty",
    @SerialName("settled_at") val settledAt: String? = null,
) {
    fun toDomain() = SplitGroup(
        id = id,
        name = name,
        description = description,
        archived = archived,
        version = version,
        memberIds = memberIds,
        billIds = billIds,
        totalGross = totalGross,
        totalOutstanding = totalOutstanding,
        status = when (status.lowercase()) {
            "active" -> GroupStatus.ACTIVE
            "settled" -> GroupStatus.SETTLED
            else -> GroupStatus.EMPTY
        },
        settledAt = settledAt,
    )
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
    @SerialName("group_id") val groupId: String? = null,
) {
    fun toDomain() = SplitBill(id, transactionId, description ?: "Shared payment", currency, gross, refunded, personal,
        version, voided, shares.map(WireShare::toDomain), groupId)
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
    @SerialName("split_id") val splitId: String? = null,
) {
    fun toDomain() = CashEvent(id, friend, kind, currency, amount, date, reverses, splitId)
}

@Serializable
internal data class FriendChange(val name: String? = null, val archived: Boolean? = null)

@Serializable
internal data class CreateGroupInput(
    val name: String,
    val description: String? = null,
    @SerialName("member_ids") val memberIds: List<String> = emptyList(),
)

@Serializable
internal data class GroupMemberInput(@SerialName("friend_id") val friendId: String)

@Serializable
internal data class MemberInput(@SerialName("friend_id") val id: String, val value: String? = null)

@Serializable
internal data class AllocationInput(
    val strategy: String, val members: List<MemberInput>, @SerialName("personal_value") val personal: String? = null,
)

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

    @GET("split-groups")
    suspend fun groups(@Header("Authorization") token: String): List<WireGroup>

    @GET("splits")
    suspend fun bills(@Header("Authorization") token: String): List<WireSplit>

    @GET("settlements")
    suspend fun history(@Header("Authorization") token: String): List<WireCash>

    @POST("friends")
    suspend fun addFriend(@Header("Authorization") token: String, @Body body: FriendChange): WireFriend

    @PATCH("friends/{id}")
    suspend fun editFriend(@Header("Authorization") token: String, @Path("id") id: String, @Body body: FriendChange): WireFriend

    @DELETE("friends/{id}")
    suspend fun deleteFriend(@Header("Authorization") token: String, @Path("id") id: String): Response<Unit>

    @POST("split-groups")
    suspend fun addGroup(@Header("Authorization") token: String, @Body body: CreateGroupInput): WireGroup

    @PATCH("split-groups/{id}")
    suspend fun editGroup(@Header("Authorization") token: String, @Path("id") id: String, @Body body: JsonObject): WireGroup

    @DELETE("split-groups/{id}")
    suspend fun deleteGroup(@Header("Authorization") token: String, @Path("id") id: String): Response<Unit>

    @POST("split-groups/{id}/members")
    suspend fun addGroupMember(
        @Header("Authorization") token: String,
        @Path("id") groupId: String,
        @Body body: GroupMemberInput,
    ): WireGroup

    @DELETE("split-groups/{id}/members/{friendId}")
    suspend fun removeGroupMember(
        @Header("Authorization") token: String,
        @Path("id") groupId: String,
        @Path("friendId") friendId: String,
    ): WireGroup

    @POST("splits")
    suspend fun create(@Header("Authorization") token: String, @Body body: JsonObject): WireSplit

    @PATCH("splits/{id}")
    suspend fun edit(@Header("Authorization") token: String, @Path("id") id: String, @Body body: JsonObject): WireSplit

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
