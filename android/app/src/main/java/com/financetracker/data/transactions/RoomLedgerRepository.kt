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
import com.financetracker.domain.transactions.LedgerPage
import com.financetracker.domain.transactions.LedgerRepository
import com.financetracker.domain.transactions.LocalTransactionChange
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.PostingDraft
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import retrofit2.Retrofit

internal class RoomLedgerRepository @Inject constructor(
    retrofit: Retrofit,
    database: FinanceDatabase,
    private val cipher: AccountCipher,
    private val outbox: RoomTransactionOutbox,
    private val sync: TransactionSyncScheduler,
) : LedgerRepository {
    private val api = retrofit.create(LedgerApi::class.java)
    private val dao = database.cachedLedger()
    private val postingSerializer = WirePage.serializer(WirePosting.serializer())
    private val candidateSerializer = WirePage.serializer(WireCandidate.serializer())

    override fun observePostings(owner: String, filter: LedgerFilter, page: Int): Flow<LedgerPage<Posting>?> =
        observe(owner, postingKey(filter, page), postingSerializer)
            .combine(outbox.observeAcknowledgements(owner)) { cached, acknowledgements ->
                mergeAcknowledgements(cached, acknowledgements, filter, page)?.let { wire ->
                    LedgerPage(wire.items.map { it.forOwner(owner) }, wire.hasMore)
                }
            }.flowOn(Dispatchers.IO)

    override fun observeLocalChanges(owner: String) = outbox.observe(owner)

    override fun observeCandidates(owner: String, status: String, page: Int): Flow<LedgerPage<Candidate>?> =
        observe(owner, candidateKey(status, page), candidateSerializer).map { wire ->
            wire?.let { LedgerPage(it.items.map(WireCandidate::toDomain), it.hasMore) }
        }.flowOn(Dispatchers.IO)

    override suspend fun refreshPostings(session: AccountSession, filter: LedgerFilter, page: Int) {
        // The canonical page supersedes writes already acknowledged when this request began.
        val covered = if (page == 1 && filter == LedgerFilter()) {
            outbox.observeAcknowledgements(session.owner).first().associate { it.id to it.version }
        } else emptyMap()
        val response = authenticated { api.list(session.bearer, filter.toQuery(page)) }
        response.items.forEach { it.forOwner(session.owner) }
        write(session.owner, postingKey(filter, page), postingSerializer, response.copy(coveredAcknowledgements = covered))
    }

    override suspend fun refreshCandidates(session: AccountSession, status: String, page: Int) {
        val response = authenticated { api.candidates(session.bearer, status, page) }
        write(session.owner, candidateKey(status, page), candidateSerializer, response)
    }

    override suspend fun detail(session: AccountSession, id: String): Posting =
        authenticated { api.get(session.bearer, outbox.cachedResult(session.owner, id)?.id ?: id) }.forOwner(session.owner)

    override suspend fun create(session: AccountSession, draft: PostingDraft, key: String) {
        require(draft.validate() == null)
        outbox.create(session.owner, key, draft.toWire())
        sync.schedule()
    }

    override suspend fun edit(session: AccountSession, posting: Posting, draft: PostingDraft) {
        require(draft.validate() == null)
        outbox.edit(session.owner, posting, draft.toWire())
        sync.schedule()
    }

    override suspend fun retry(session: AccountSession, change: LocalTransactionChange) {
        outbox.retry(session.owner, change)
        sync.schedule()
    }

    override suspend fun replace(session: AccountSession, change: LocalTransactionChange, draft: PostingDraft, version: Int?) {
        require(draft.validate() == null)
        outbox.replace(session.owner, change, draft.toWire(), version)
        sync.schedule()
    }

    override suspend fun discard(session: AccountSession, change: LocalTransactionChange) {
        outbox.discard(session.owner, change)
    }

    override suspend fun void(session: AccountSession, id: String) {
        val serverId = outbox.cachedResult(session.owner, id)?.id ?: id
        val voided = authenticated { api.void(session.bearer, serverId) }
        outbox.rememberVoid(session.owner, voided)
    }

    override suspend fun deleteAll(session: AccountSession) {
        authenticated { api.deleteAll(session.bearer) }
        refreshPostings(session, LedgerFilter(), 1)
        refreshCandidates(session, "PENDING", 1)
        refreshCandidates(session, "CONFIRMED", 1)
        refreshCandidates(session, "REJECTED", 1)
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
        val code = error.ledgerCode()
        val message = when (code) {
            "INSUFFICIENT_FUNDS" -> "The source account has insufficient funds."
            "VERSION_CONFLICT", "ALREADY_REVIEWED" -> "This record changed. Close the form and refresh."
            "POTENTIAL_DUPLICATE", "MATCH_CHANGED" -> "Review the current possible matches before continuing."
            "IDEMPOTENCY_CONFLICT" -> "This request key is already in use. Refresh before starting another posting."
            "ACCOUNT_ARCHIVED" -> "An archived account cannot receive a new posting."
            "CURRENCY_MISMATCH" -> "The posting and account currencies must match."
            else -> null
        }
        if (message != null) throw LedgerFailure(message, code)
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

/** Overlay acknowledged writes until a server page has caught up, never displaying an ID twice. */
internal fun mergeAcknowledgements(
    cached: WirePage<WirePosting>?, acknowledgements: List<WirePosting>, filter: LedgerFilter, page: Int,
): WirePage<WirePosting>? {
    val includeNew = page == 1 && filter == LedgerFilter()
    if (cached == null && (!includeNew || acknowledgements.isEmpty())) return null
    val items = cached?.items.orEmpty().associateBy { it.id }.toMutableMap()
    acknowledgements.forEach { confirmed ->
        val older = items[confirmed.id]
        if (confirmed.status == "VOIDED") {
            if (older != null && older.version <= confirmed.version) items.remove(confirmed.id)
        } else if (older != null && older.version < confirmed.version) {
            if (matchesFilter(confirmed, filter)) items[confirmed.id] = confirmed else items.remove(confirmed.id)
        } else if (older == null && includeNew &&
            confirmed.version > (cached?.coveredAcknowledgements?.get(confirmed.id) ?: 0)
        ) {
            items[confirmed.id] = confirmed
        }
    }
    val sorted = items.values.sortedWith(
        compareByDescending<WirePosting> { Instant.parse(it.date) }.thenByDescending { it.id },
    )
    return WirePage(sorted.take(25), cached?.hasMore == true || sorted.size > 25)
}

private fun matchesFilter(item: WirePosting, filter: LedgerFilter): Boolean =
    (filter.kind == null || filter.kind.name == item.kind) &&
        (filter.accountId.isBlank() || filter.accountId in listOf(item.accountId, item.destinationId)) &&
        (filter.category.isBlank() || filter.category.trim().equals(item.category, ignoreCase = true)) &&
        (filter.query.isBlank() || listOfNotNull(item.description, item.notes).any { it.contains(filter.query.trim(), true) }) &&
        (filter.from.isBlank() || Instant.parse(item.date) >= Instant.parse(filter.from)) &&
        (filter.to.isBlank() || Instant.parse(item.date) <= Instant.parse(filter.to)) &&
        (filter.minimum.isBlank() || item.amount.toBigDecimal() >= filter.minimum.toBigDecimal()) &&
        (filter.maximum.isBlank() || item.amount.toBigDecimal() <= filter.maximum.toBigDecimal())

@Module
@InstallIn(SingletonComponent::class)
internal interface LedgerRepositoryModule {
    @Binds
    @Singleton
    fun bind(implementation: RoomLedgerRepository): LedgerRepository
}
