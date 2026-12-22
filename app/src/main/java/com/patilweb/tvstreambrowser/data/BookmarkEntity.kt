package com.patilweb.tvstreambrowser.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Favorites; they double as the editable shortcuts on the start page. */
@Entity(tableName = "bookmarks", indices = [Index(value = ["url"], unique = true)])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)
