package com.financetracker.data.accounts

import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountType
import com.financetracker.domain.accounts.toMinorUnits
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.POST

@Serializable
internal class Credentials(val email: String, val password: String)

@Serializable
internal class Registration(@SerialName("full_name") val name: String, val email: String, val password: String)

@Serializable
internal class LoginToken(@SerialName("access_token") val token: String)

@Serializable
internal class ProfileId(val id: String)

@Serializable
internal class CreateAccountBody(
    val name: String,
    @SerialName("account_type") val type: String,
    val currency: String,
    @SerialName("opening_balance") val opening: String,
    @SerialName("account_number_suffix") val suffix: String?,
)

@Serializable
internal class EditAccountBody(
    val name: String,
    @SerialName("account_number_suffix") val suffix: String?,
    @SerialName("opening_balance") val opening: String,
)

@Serializable
internal class AccountDto(
    val id: String,
    @SerialName("user_id") val owner: String,
    val name: String,
    @SerialName("account_type") val type: String,
    val currency: String,
    @SerialName("opening_balance") val opening: String,
    @SerialName("current_balance") val balance: String,
    @SerialName("account_number_suffix") val suffix: String?,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("archived_at") val archivedAt: String?,
) {
    fun forOwner(expectedOwner: String): Account {
        require(owner == expectedOwner) { "Account owner mismatch." }
        return Account(
            id, owner, name, AccountType.valueOf(type), currency, toMinorUnits(opening),
            toMinorUnits(balance), suffix, createdAt, updatedAt, archivedAt,
        )
    }
}

internal interface AccountApi {
    @POST("auth/register")
    suspend fun register(@Body input: Registration): ProfileId

    @POST("auth/login")
    suspend fun login(@Body input: Credentials): LoginToken

    @POST("auth/logout")
    suspend fun logout(@Header("Authorization") bearer: String)

    @GET("users/me")
    suspend fun profile(@Header("Authorization") bearer: String): ProfileId

    @GET("accounts")
    suspend fun list(@Header("Authorization") bearer: String): List<AccountDto>

    @GET("accounts/{id}")
    suspend fun get(@Header("Authorization") bearer: String, @Path("id") id: String): AccountDto

    @POST("accounts")
    suspend fun create(@Header("Authorization") bearer: String, @Body input: CreateAccountBody): AccountDto

    @PATCH("accounts/{id}")
    suspend fun update(
        @Header("Authorization") bearer: String, @Path("id") id: String, @Body input: EditAccountBody,
    ): AccountDto

    @POST("accounts/{id}/archive")
    suspend fun archive(@Header("Authorization") bearer: String, @Path("id") id: String): AccountDto
}
