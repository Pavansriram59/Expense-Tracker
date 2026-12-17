package com.financetracker.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FinanceDatabase =
        Room.databaseBuilder(context, FinanceDatabase::class.java, "finance-tracker.db")
            .addMigrations(object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS cached_accounts " +
                            "(owner TEXT NOT NULL, id TEXT NOT NULL, ciphertext BLOB NOT NULL, PRIMARY KEY(owner, id))",
                    )
                }
            })
            .addMigrations(object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS cached_ledger_pages " +
                            "(owner TEXT NOT NULL, id TEXT NOT NULL, ciphertext BLOB NOT NULL, PRIMARY KEY(owner, id))",
                    )
                }
            })
            .addMigrations(object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS cached_sms_candidates " +
                            "(owner TEXT NOT NULL, id TEXT NOT NULL, ciphertext BLOB NOT NULL, " +
                            "candidateId TEXT, PRIMARY KEY(owner, id))",
                    )
                }
            })
            .addMigrations(TransactionOutboxMigration)
            .build()
}

/** Adds the encrypted transaction queue without replacing any existing cache. */
internal object TransactionOutboxMigration : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE transaction_mutations (
                sequence INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, owner TEXT NOT NULL,
                localId TEXT NOT NULL, mutationId TEXT NOT NULL, serverId TEXT, state TEXT NOT NULL,
                errorCode TEXT, ciphertext BLOB NOT NULL
            )""",
        )
        db.execSQL("CREATE UNIQUE INDEX index_transaction_mutations_mutationId ON transaction_mutations (mutationId)")
        db.execSQL("CREATE INDEX index_transaction_mutations_owner_localId_sequence ON transaction_mutations (owner, localId, sequence)")
        db.execSQL(
            """CREATE TABLE transaction_acknowledgements (
                owner TEXT NOT NULL, localId TEXT NOT NULL, serverId TEXT NOT NULL, ciphertext BLOB NOT NULL,
                PRIMARY KEY(owner, localId)
            )""",
        )
        db.execSQL("CREATE UNIQUE INDEX index_transaction_acknowledgements_owner_serverId ON transaction_acknowledgements (owner, serverId)")
    }
}
