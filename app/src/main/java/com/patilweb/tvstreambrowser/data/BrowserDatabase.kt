package com.patilweb.tvstreambrowser.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [BookmarkEntity::class, HistoryEntity::class, TabEntity::class, SiteSettingsEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun tabDao(): TabDao
    abstract fun siteSettingsDao(): SiteSettingsDao

    companion object {
        val DEFAULT_SHORTCUTS = listOf(
            "Kick" to "https://kick.com/",
            "Twitch" to "https://www.twitch.tv/",
            "YouTube" to "https://www.youtube.com/",
            "Vimeo" to "https://vimeo.com/watch",
            "Dailymotion" to "https://www.dailymotion.com/",
        )

        fun create(context: Context): BrowserDatabase =
            Room.databaseBuilder(context, BrowserDatabase::class.java, "browser.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val now = System.currentTimeMillis()
                        DEFAULT_SHORTCUTS.forEachIndexed { index, (title, url) ->
                            db.execSQL(
                                "INSERT INTO bookmarks (title, url, position, createdAt) VALUES (?, ?, ?, ?)",
                                arrayOf<Any>(title, url, index, now + index),
                            )
                        }
                    }
                })
                .build()
    }
}
