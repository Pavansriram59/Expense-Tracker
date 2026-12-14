package com.financetracker.data.local

import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase

// Room requires an entity. This technical table has no DAO, writes, or domain data.
@Entity(tableName = "schema_anchor")
internal data class SchemaAnchor(@PrimaryKey val id: Int)

@Database(entities = [SchemaAnchor::class, CachedAccount::class, CachedLedgerPage::class], version = 3, exportSchema = true)
internal abstract class FinanceDatabase : RoomDatabase() {
    abstract fun cachedAccounts(): CachedAccountDao
    abstract fun cachedLedger(): CachedLedgerDao
}
