package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ContactGroupEntity::class,
        ContactEntity::class,
        MessageTemplateEntity::class,
        DispatchLogEntity::class,
        ScheduledCampaignEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class WaveSendDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun contactDao(): ContactDao
    abstract fun templateDao(): TemplateDao
    abstract fun dispatchLogDao(): DispatchLogDao
    abstract fun scheduledCampaignDao(): ScheduledCampaignDao

    companion object {
        @Volatile
        private var INSTANCE: WaveSendDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE contacts ADD COLUMN extraFields TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_campaigns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `groupId` INTEGER,
                        `templateId` INTEGER,
                        `customMessage` TEXT NOT NULL DEFAULT '',
                        `scheduledAtMillis` INTEGER NOT NULL,
                        `repeatType` TEXT NOT NULL DEFAULT 'ONCE',
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        `status` TEXT NOT NULL DEFAULT 'SCHEDULED',
                        `lastTriggeredAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`groupId`) REFERENCES `contact_groups`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`templateId`) REFERENCES `message_templates`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_campaigns_groupId` ON `scheduled_campaigns` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_campaigns_templateId` ON `scheduled_campaigns` (`templateId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_campaigns_scheduledAtMillis` ON `scheduled_campaigns` (`scheduledAtMillis`)")
            }
        }

        fun getInstance(context: Context): WaveSendDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WaveSendDatabase::class.java,
                    "wavesend.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
