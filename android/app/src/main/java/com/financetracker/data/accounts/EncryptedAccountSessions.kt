package com.financetracker.data.accounts

import android.content.Context
import android.util.Base64
import com.financetracker.data.local.AccountCipher
import com.financetracker.data.local.FinanceDatabase
import com.financetracker.data.transactions.TransactionSyncScheduler
import com.financetracker.domain.accounts.AccountSession
import com.financetracker.domain.accounts.AccountSessions
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Persists only the short-lived API access credential; no password or refresh token is stored. */
@Singleton
internal class EncryptedAccountSessions @Inject constructor(
    @ApplicationContext context: Context,
    private val cipher: AccountCipher,
    private val scheduler: TransactionSyncScheduler,
    database: FinanceDatabase,
) : AccountSessions {
    private val preferences = context.getSharedPreferences("finance-session", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val session = MutableStateFlow<AccountSession?>(null)
    private val outbox = database.transactionOutbox()
    private var restored = false
    override val active = session.asStateFlow()

    override suspend fun restore() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (restored) return@withLock
            val encoded = preferences.getString("access", null)
            val saved = encoded?.let { runCatching {
                val stored = Json.decodeFromString<SavedSession>(
                    cipher.decrypt("session", "access", Base64.decode(it, Base64.NO_WRAP)),
                )
                AccountSession(stored.owner, stored.accessToken)
            }.getOrNull() }
            saved?.let { outbox.resetInterrupted(it.owner) }
            session.value = saved
            restored = true
        }
    }

    override suspend fun establish(session: AccountSession) = withContext(Dispatchers.IO) {
        lock.withLock {
            val data = Json.encodeToString(SavedSession.serializer(), SavedSession(session.owner, session.accessToken))
            val encoded = Base64.encodeToString(cipher.encrypt("session", "access", data.encodeToByteArray()), Base64.NO_WRAP)
            check(preferences.edit().putString("access", encoded).commit()) { "Could not store the session." }
            restored = true
            this@EncryptedAccountSessions.session.value = session
        }
        scheduler.schedule()
    }

    override suspend fun clear(expected: AccountSession): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (session.value !== expected) return@withLock false
            session.value = null
            check(preferences.edit().remove("access").commit()) { "Could not clear the stored session." }
            true
        }
    }

    @Serializable
    private data class SavedSession(val owner: String, val accessToken: String)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface AccountSessionsModule {
    @Binds
    fun bind(implementation: EncryptedAccountSessions): AccountSessions
}
