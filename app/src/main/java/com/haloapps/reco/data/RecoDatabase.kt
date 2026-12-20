package com.haloapps.reco.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Message::class, MediaItem::class], version = 2, exportSchema = false)
abstract class RecoDatabase : RoomDatabase() {
    abstract fun dao(): RecoDao

    companion object {
        /** v2: messages from every app (pkg), SMS inbox (outgoing) and edited messages. Keeps everything already saved. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN pkg TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN edited INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN originalText TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN outgoing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE messages SET pkg = 'com.whatsapp' WHERE app = 'WhatsApp'")
                db.execSQL("UPDATE messages SET pkg = 'com.whatsapp.w4b' WHERE app = 'Business'")
            }
        }

        fun build(context: Context): RecoDatabase =
            Room.databaseBuilder(context, RecoDatabase::class.java, "reco.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
