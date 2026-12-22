package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ContactGroupEntity::class,
        ContactEntity::class,
        MessageTemplateEntity::class,
        DispatchLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class WaveSendDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun contactDao(): ContactDao
    abstract fun templateDao(): TemplateDao
    abstract fun dispatchLogDao(): DispatchLogDao

    companion object {
        @Volatile
        private var INSTANCE: WaveSendDatabase? = null

        fun getInstance(context: Context): WaveSendDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WaveSendDatabase::class.java,
                    "wavesend.db"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
