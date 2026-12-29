package com.financetracker.data.transactions

import com.financetracker.data.ingestion.SmsCandidateDelivery
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.domain.transactions.Candidate
import com.financetracker.domain.transactions.ImportSearchRepository
import com.financetracker.domain.transactions.ImportSearchSnapshot
import com.financetracker.domain.transactions.LocalSmsObservation
import com.financetracker.domain.transactions.Posting
import com.financetracker.domain.transactions.isImportedSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Reads encrypted local ledger pages and normalized SMS facts for offline search. */
@Singleton
internal class RoomImportSearchRepository @Inject constructor(
    database: FinanceDatabase,
    private val cipher: AccountCipher,
) : ImportSearchRepository {
    private val ledgerDao = database.cachedLedger()
    private val smsDao = database.cachedSmsCandidates()
    private val json = Json { ignoreUnknownKeys = true }
    private val postingPageSerializer = WirePage.serializer(WirePosting.serializer())
    private val candidatePageSerializer = WirePage.serializer(WireCandidate.serializer())

    override suspend fun load(owner: String): ImportSearchSnapshot = withContext(Dispatchers.IO) {
        val postingsById = linkedMapOf<String, Posting>()
        val candidatesById = linkedMapOf<String, Candidate>()

        ledgerDao.listForOwner(owner).forEach { row ->
            val plaintext = runCatching { cipher.decrypt(row.owner, row.id, row.ciphertext) }.getOrNull()
                ?: return@forEach
            when {
                row.id.startsWith("ledger:") -> {
                    val page = runCatching { json.decodeFromString(postingPageSerializer, plaintext) }.getOrNull()
                        ?: return@forEach
                    page.items.forEach { wire ->
                        val posting = runCatching { wire.forOwner(owner) }.getOrNull() ?: return@forEach
                        if (!posting.voided && posting.isImportedSource()) {
                            val existing = postingsById[posting.id]
                            if (existing == null || posting.version > existing.version) {
                                postingsById[posting.id] = posting
                            }
                        }
                    }
                }
                row.id.startsWith("candidates:") -> {
                    val page = runCatching { json.decodeFromString(candidatePageSerializer, plaintext) }.getOrNull()
                        ?: return@forEach
                    page.items.forEach { wire ->
                        val candidate = runCatching { wire.toDomain() }.getOrNull() ?: return@forEach
                        val existing = candidatesById[candidate.id]
                        if (existing == null || candidate.version > existing.version) {
                            candidatesById[candidate.id] = candidate
                        }
                    }
                }
            }
        }

        val smsObservations = smsDao.listForOwner(owner, limit = 200).mapNotNull { row ->
            val plaintext = runCatching { cipher.decrypt(row.owner, row.id, row.ciphertext) }.getOrNull()
                ?: return@mapNotNull null
            val delivery = runCatching { json.decodeFromString<SmsCandidateDelivery>(plaintext) }.getOrNull()
                ?: return@mapNotNull null
            val facts = delivery.facts
            LocalSmsObservation(
                id = row.id,
                merchant = facts.merchant,
                amount = facts.amount,
                currency = facts.currency,
                direction = facts.direction,
                kind = facts.kind,
                timestamp = facts.timestamp,
                accountReference = facts.accountReference,
                externalReference = facts.externalReference,
                submitted = row.candidateId != null,
            )
        }

        val sortedPostings = postingsById.values.sortedWith(
            compareByDescending<Posting> { parseInstantOrMin(it.date) }.thenByDescending { it.id },
        )
        val sortedCandidates = candidatesById.values.sortedWith(
            compareByDescending<Candidate> { parseInstantOrMin(it.draft.date) }.thenByDescending { it.id },
        )
        val sortedSms = smsObservations.sortedWith(
            compareByDescending<LocalSmsObservation> { parseInstantOrMin(it.timestamp.orEmpty()) }
                .thenByDescending { it.id },
        )

        ImportSearchSnapshot(
            importedTransactions = sortedPostings,
            candidates = sortedCandidates,
            smsObservations = sortedSms,
        )
    }

    private fun parseInstantOrMin(value: String): Instant =
        runCatching { Instant.parse(value) }.getOrDefault(Instant.MIN)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ImportSearchRepositoryModule {
    @Binds
    @Singleton
    fun bindImportSearchRepository(implementation: RoomImportSearchRepository): ImportSearchRepository
}
