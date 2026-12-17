package com.financetracker.data.transactions

import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.CachedLedgerPage
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.CandidateDecision
import com.financetracker.domain.transactions.LedgerFilter
import com.financetracker.domain.transactions.LedgerFailure
import com.financetracker.domain.transactions.LedgerKind
import com.financetracker.domain.transactions.LedgerPage
import com.financetracker.domain.transactions.LedgerRepository
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.PostingDraft
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import retrofit2.Retrofit

internal class RoomLedgerRepository @Inject constructor(
    retrofit: Retrofit,
    database: FinanceDatabase,
    private val cipher: AccountCipher,
) : LedgerRepository {
    private val api = retrofit.create(LedgerApi::class.java)
    private val dao = database.cachedLedger()
    private val postingSerializer = WirePage.serializer(WirePosting.serializer())
    private val candidateSerializer = WirePage.serializer(WireCandidate.serializer())

    override fun observePostings(owner: String, filter: LedgerFilter, page: Int): Flow<LedgerPage<Posting>?> =
        observe(owner, postingKey(filter, page), postingSerializer).map { wire ->
            wire?.let { LedgerPage(it.items.map { item -> item.forOwner(owner) }, it.hasMore) }
        }.flowOn(Dispatchers.IO)

    override fun observeCandidates(owner: String, status: String, page: Int): Flow<LedgerPage<Candidate>?> =
        observe(owner, candidateKey(status, page), candidateSerializer).map { wire ->
            wire?.let { LedgerPage(it.items.map(WireCandidate::toDomain), it.hasMore) }
        }.flowOn(Dispatchers.IO)

    override suspend fun refreshPostings(session: AccountSession, filter: LedgerFilter, page: Int) {
        val response = authenticated { api.list(session.bearer, filter.toQuery(page)) }
        response.items.forEach { it.forOwner(session.owner) }
        write(session.owner, postingKey(filter, page), postingSerializer, response)
    }

    override suspend fun refreshCandidates(session: AccountSession, status: String, page: Int) {
        val response = authenticated { api.candidates(session.bearer, status, page) }
        write(session.owner, candidateKey(status, page), candidateSerializer, response)
    }

    override suspend fun detail(session: AccountSession, id: String): Posting =
        authenticated { api.get(session.bearer, id) }.forOwner(session.owner)

    override suspend fun create(session: AccountSession, draft: PostingDraft, key: String) {
        require(draft.validate() == null)
        val wire = draft.toWire()
        authenticated {
            if (draft.kind == LedgerKind.TRANSFER) api.transfer(session.bearer, key, wire)
            else api.create(session.bearer, key, wire)
        }.forOwner(session.owner)
    }

    override suspend fun edit(session: AccountSession, id: String, version: Int, draft: PostingDraft) {
        require(draft.validate() == null)
        authenticated { api.edit(session.bearer, id, WireRevision(version, draft.toWire())) }.forOwner(session.owner)
    }

    override suspend fun void(session: AccountSession, id: String) {
        authenticated { api.void(session.bearer, id) }.forOwner(session.owner)
    }

    override suspend fun review(session: AccountSession, id: String, version: Int, draft: PostingDraft) {
        require(draft.validate() == null)
        authenticated { api.review(session.bearer, id, WireRevision(version, draft.toWire())) }
    }

    override suspend fun matches(session: AccountSession, id: String) =
        authenticated { api.matches(session.bearer, id) }.map(WireCandidateMatch::toDomain)

    override suspend fun decide(session: AccountSession, id: String, decision: CandidateDecision): String? {
        require(decision.draft == null || decision.draft.validate() == null)
        val payload = WireDecision(decision.version, decision.action.name, decision.draft?.toWire(),
            decision.transactionId, decision.otherCandidateId, decision.allowSeparate, decision.occurrenceId)
        return authenticated { api.decide(session.bearer, id, payload) }.transactionId
    }

    private fun <T> observe(owner: String, id: String, serializer: KSerializer<T>): Flow<T?> =
        dao.observe(owner, id).map { row ->
            row?.let { Json.decodeFromString(serializer, cipher.decrypt(it.owner, it.id, it.ciphertext)) }
        }.flowOn(Dispatchers.IO)

    private suspend fun <T> write(owner: String, id: String, serializer: KSerializer<T>, payload: T) {
        val result = withContext(Dispatchers.IO) {
            val bytes = Json.encodeToString(serializer, payload).encodeToByteArray()
            CachedLedgerPage(owner, id, cipher.encrypt(owner, id, bytes))
        }
        dao.upsert(result)
    }

    private val AccountSession.bearer: String get() = "Bearer $accessToken"

    private suspend fun <T> authenticated(call: suspend () -> T): T = try {
        call()
    } catch (error: HttpException) {
        if (error.code() == 401 || error.code() == 403) throw SessionExpired()
        val code = runCatching {
            error.response()?.errorBody()?.use { body ->
                Json.parseToJsonElement(body.string()).jsonObject["code"]?.jsonPrimitive?.content
            }
        }.getOrNull()
        val message = when (code) {
            "INSUFFICIENT_FUNDS" -> "The source account has insufficient funds."
            "VERSION_CONFLICT", "ALREADY_REVIEWED" -> "This record changed. Close the form and refresh."
            "POTENTIAL_DUPLICATE", "MATCH_CHANGED" -> "Review the current possible matches before continuing."
            "IDEMPOTENCY_CONFLICT" -> "This request key is already in use. Refresh before starting another posting."
            "ACCOUNT_ARCHIVED" -> "An archived account cannot receive a new posting."
            "CURRENCY_MISMATCH" -> "The posting and account currencies must match."
            else -> null
        }
        if (message != null) throw LedgerFailure(message)
        throw error
    }

    private fun postingKey(filter: LedgerFilter, page: Int): String {
        val stable = Json.encodeToString(
            MapSerializer(String.serializer(), String.serializer()), filter.toQuery(page).toSortedMap(),
        )
        val digest = MessageDigest.getInstance("SHA-256").digest(stable.encodeToByteArray())
        return "ledger:" + digest.joinToString("") { "%02x".format(it) }
    }

    private fun candidateKey(status: String, page: Int) = "candidates:$status:$page"
}

@Module
@InstallIn(SingletonComponent::class)
internal interface LedgerRepositoryModule {
    @Binds
    @Singleton
    fun bind(implementation: RoomLedgerRepository): LedgerRepository
}
