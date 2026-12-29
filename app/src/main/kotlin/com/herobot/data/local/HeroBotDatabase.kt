package com.herobot.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationSessionEntity::class,
        ConversationMessageEntity::class,
        ManagedModelEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class HeroBotDatabase : RoomDatabase() {

    abstract fun conversationDao(): ConversationDao
    abstract fun modelRegistryDao(): ModelRegistryDao

    companion object {
        @Volatile
        private var INSTANCE: HeroBotDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `managed_models` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `modelIdentifier` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `roleTag` TEXT NOT NULL,
                        `systemPrompt` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `inRoundtable` INTEGER NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `temperature` REAL NOT NULL,
                        `topP` REAL NOT NULL,
                        `endpointUrl` TEXT,
                        `status` TEXT NOT NULL,
                        `lastError` TEXT,
                        `lastLatencyMs` INTEGER,
                        `requestCount` INTEGER NOT NULL,
                        `successCount` INTEGER NOT NULL,
                        `lastUsedAtMillis` INTEGER,
                        `isBuiltIn` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_managed_models_provider` ON `managed_models` (`provider`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_managed_models_priority` ON `managed_models` (`priority`)")
            }
        }

        fun getInstance(context: Context): HeroBotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HeroBotDatabase::class.java,
                    "herobot_conversations.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
