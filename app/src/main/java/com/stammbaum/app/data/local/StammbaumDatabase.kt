package com.stammbaum.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [PersonEntity::class, RelationshipEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(StammbaumConverters::class)
abstract class StammbaumDatabase : RoomDatabase() {
    abstract fun stammbaumDao(): StammbaumDao

    companion object {
        @Volatile
        private var INSTANCE: StammbaumDatabase? = null

        fun getInstance(context: Context): StammbaumDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StammbaumDatabase::class.java,
                    "stammbaum.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
