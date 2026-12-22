package com.example.myapplication.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase


@Database(
    entities = [NotificationRecord::class],
    version = 5,
    exportSchema = false
)
abstract class NotificationDatabase : RoomDatabase() {
    abstract fun notificationDao(): NotificationDao

    companion object {
        @Volatile
        private var INSTANCE: NotificationDatabase? = null
        private const val DATABASE_NAME = "notification_db"

        /**
         * v4 -> v5: removes the (title, content, package) unique index that silently discarded repeated
         * messages, adds appName / contentHash / synced, and keeps every existing row.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_notifications_title_content_packageName")
                db.execSQL("ALTER TABLE notifications ADD COLUMN appName TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN contentHash INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN synced INTEGER NOT NULL DEFAULT 0")
                // Old rows get a unique hash (their id) so the new unique index can never conflict.
                db.execSQL("UPDATE notifications SET contentHash = id")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_notifications_packageName_dateTime_contentHash " +
                        "ON notifications (packageName, dateTime, contentHash)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_notifications_dateTime ON notifications (dateTime)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_notifications_synced ON notifications (synced)")
            }
        }

        fun getDatabase(context: Context): NotificationDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NotificationDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_4_5)   // never destructive: user data is never wiped
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}