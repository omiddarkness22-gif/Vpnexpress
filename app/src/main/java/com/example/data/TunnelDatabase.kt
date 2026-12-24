package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [TunnelProfile::class], version = 1, exportSchema = false)
abstract class TunnelDatabase : RoomDatabase() {
    abstract fun tunnelDao(): TunnelDao

    companion object {
        @Volatile
        private var INSTANCE: TunnelDatabase? = null

        fun getInstance(context: Context): TunnelDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TunnelDatabase::class.java,
                    "dualbridge.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
