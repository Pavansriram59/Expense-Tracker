package com.financetracker.data.accounts

import androidx.room.withTransaction
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.CachedAccount
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.domain.accounts.Account
import com.financetracker.domain.accounts.AccountDraft
import com.financetracker.domain.accounts.AccountRepository
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.SessionExpired
import dagger.Binds
import dagger.hilt.components.SingletonComponent
import dagger.hilt.InstallIn
import dagger.Module
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import retrofit2.Retrofit

internal class RoomAccountRepository @Inject constructor(
    retrofit: Retrofit,
    private val database: FinanceDatabase,
    private val cipher: AccountCipher,
) : AccountRepository {
    private val api = retrofit.create(AccountApi::class.java)
    private val dao = database.cachedAccounts()

    override suspend fun register(name: String, email: String, password: String) {
        api.register(Registration(name.trim(), email.trim(), password))
    }

    override suspend fun signIn(email: String, password: String): AccountSession {
        val token = api.login(Credentials(email.trim(), password)).token
        return AccountSession(api.profile("Bearer $token").id, token)
    }

    override suspend fun signOut(session: AccountSession) {
        authenticated { api.logout(session.bearer) }
    }

    override fun accounts(owner: String): Flow<List<Account>> = dao.observe(owner).map { rows ->
        rows.map { row -> Json.decodeFromString(AccountDto.serializer(), cipher.decrypt(row)).forOwner(owner) }
            .sortedWith(compareBy<Account> { it.archivedAt != null }.thenBy { it.createdAt }.thenBy { it.id })
    }.flowOn(Dispatchers.IO)

    override suspend fun refresh(session: AccountSession) {
        val rows = authenticated { api.list(session.bearer) }
            .map { encrypt(session.owner, it) }
        database.withTransaction {
            dao.clear(session.owner)
            dao.upsert(rows)
        }
    }

    override suspend fun detail(session: AccountSession, id: String): Account {
        val dto = authenticated { api.get(session.bearer, id) }
        store(session, dto)
        return dto.forOwner(session.owner)
    }

    override suspend fun create(session: AccountSession, draft: AccountDraft) {
        require(draft.validate(creating = true) == null)
        val input = CreateAccountBody(
            draft.name.trim(), draft.type.name, draft.currency, draft.opening, draft.suffix.ifEmpty { null },
        )
        store(session, authenticated { api.create(session.bearer, input) })
    }

    override suspend fun update(session: AccountSession, id: String, draft: AccountDraft) {
        require(draft.validate(creating = false) == null)
        val input = EditAccountBody(draft.name.trim(), draft.suffix.ifEmpty { null }, draft.opening)
        store(session, authenticated { api.update(session.bearer, id, input) })
    }

    override suspend fun archive(session: AccountSession, id: String) {
        store(session, authenticated { api.archive(session.bearer, id) })
    }

    private suspend fun store(session: AccountSession, dto: AccountDto) {
        dao.upsert(listOf(encrypt(session.owner, dto)))
    }

    private suspend fun encrypt(owner: String, dto: AccountDto): CachedAccount = withContext(Dispatchers.IO) {
        dto.forOwner(owner)
        val payload = Json.encodeToString(AccountDto.serializer(), dto).encodeToByteArray()
        CachedAccount(owner, dto.id, cipher.encrypt(owner, dto.id, payload))
    }

    private val AccountSession.bearer: String get() = "Bearer $accessToken"

    private suspend fun <T> authenticated(call: suspend () -> T): T = try {
        call()
    } catch (error: HttpException) {
        if (error.code() == 401 || error.code() == 403) throw SessionExpired()
        throw error
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface AccountRepositoryModule {
    @Binds @Singleton
    fun bind(implementation: RoomAccountRepository): AccountRepository
}
