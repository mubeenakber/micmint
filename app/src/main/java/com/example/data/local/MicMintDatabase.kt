package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserProfileEntity::class,
        ExpenseEntity::class,
        CategoryBudgetEntity::class,
        MerchantRuleEntity::class,
        SharedWalletEntity::class,
        SharedExpenseEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MicMintDatabase : RoomDatabase() {
    abstract fun micMintDao(): MicMintDao

    companion object {
        @Volatile
        private var INSTANCE: MicMintDatabase? = null

        fun getInstance(context: Context): MicMintDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MicMintDatabase::class.java,
                    "micmint_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
