package com.financetracker.data.ingestion

import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
internal data class GmailStatus(
    val status: String,
    @SerialName("last_successful_sync_at") val lastSuccess: String? = null,
)

@Serializable
internal data class GmailBatch(
    @SerialName("batch_id") val id: String,
    val status: String,
    val mode: String = "historical",
    val stage: String = "historical",
    @SerialName("date_from") val from: String,
    @SerialName("date_to") val to: String,
    @SerialName("pages_processed") val pages: Int = 0,
    @SerialName("coverage_gap") val coverageGap: Boolean = false,
    val staged: Int,
    val duplicates: Int,
    val skipped: Int,
    val failed: Int,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("retry_at") val retryAt: String? = null,
)

@Serializable
internal data class GmailSyncRequest(
    @SerialName("batch_id") val id: String,
    val mode: String? = null,
    @SerialName("date_from") val from: String? = null,
    @SerialName("date_to") val to: String? = null,
)

@Serializable
internal data class GmailAuthorization(
    @SerialName("flow_id") val flowId: String,
    @SerialName("authorization_url") val url: String,
    @SerialName("expires_at") val expires: String,
)

@Serializable
internal data class GmailAuthorizationRequest(val platform: String)

@Serializable
internal class GmailCompletion(@SerialName("flow_id") val flowId: String, val result: String)

private const val GmailEndpoint = "email-connections/gmail/"

internal interface GmailSyncApi {
    @GET(GmailEndpoint + "status")
    suspend fun status(@Header("Authorization") bearer: String): GmailStatus

    @GET(GmailEndpoint + "sync")
    suspend fun recent(@Header("Authorization") bearer: String): List<GmailBatch>

    @POST(GmailEndpoint + "sync")
    suspend fun sync(@Header("Authorization") bearer: String, @Body request: GmailSyncRequest): GmailBatch

    @POST(GmailEndpoint + "authorize")
    suspend fun authorize(
        @Header("Authorization") bearer: String, @Body request: GmailAuthorizationRequest,
    ): GmailAuthorization

    @POST(GmailEndpoint + "complete")
    suspend fun complete(@Header("Authorization") bearer: String, @Body request: GmailCompletion): GmailStatus

    @DELETE(GmailEndpoint + "disconnect")
    suspend fun disconnect(@Header("Authorization") bearer: String)
}

/** Uses application bearer credentials only; the provider grant never reaches the device. */
internal class GmailSyncRepository @Inject constructor(retrofit: Retrofit) {
    private val api = retrofit.create(GmailSyncApi::class.java)

    suspend fun status(session: AccountSession) = request(session, api::status)
    suspend fun recent(session: AccountSession) = request(session, api::recent)
    suspend fun sync(session: AccountSession, body: GmailSyncRequest) = request(session) { api.sync(it, body) }
    suspend fun authorize(session: AccountSession) = request(session) { api.authorize(it, GmailAuthorizationRequest("android")) }
    suspend fun complete(session: AccountSession, body: GmailCompletion) = request(session) { api.complete(it, body) }
    suspend fun disconnect(session: AccountSession) = request(session, api::disconnect)

    private suspend fun <T> request(session: AccountSession, call: suspend (String) -> T): T = try {
        call("Bearer ${session.accessToken}")
    } catch (error: HttpException) {
        if (error.code() == 401 || error.code() == 403) throw SessionExpired()
        throw error
    }
}
