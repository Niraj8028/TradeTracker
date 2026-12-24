package com.wallstreet.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.wallstreet.data.local.dao.TradeDao
import com.wallstreet.data.local.entity.TradeEntity

@Database(entities = [TradeEntity::class], version = 3, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN trendDirection TEXT")
            }
        }

        /** v3: planned stop/target, costs, contract size, clock times and the trader's own review. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "stopLoss REAL",
                    "target REAL",
                    "fees REAL",
                    "multiplier REAL",
                    "entryTime INTEGER",
                    "exitTime INTEGER",
                    "emotion TEXT",
                    "followedPlan INTEGER",
                    "rating INTEGER",
                    "updatedAt INTEGER",
                ).forEach { column -> db.execSQL("ALTER TABLE trades ADD COLUMN $column") }
            }
        }
    }
}
