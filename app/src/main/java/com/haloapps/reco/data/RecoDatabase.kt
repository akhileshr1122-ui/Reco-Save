package com.haloapps.reco.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Message::class, MediaItem::class], version = 1, exportSchema = false)
abstract class RecoDatabase : RoomDatabase() {
    abstract fun dao(): RecoDao

    companion object {
        fun build(context: Context): RecoDatabase =
            Room.databaseBuilder(context, RecoDatabase::class.java, "reco.db").build()
    }
}
