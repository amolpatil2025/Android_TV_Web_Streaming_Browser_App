package com.patilweb.tvstreambrowser.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Restorable (non-private) tab. Only the URL and title are kept; never cookies or page state. */
@Entity(tableName = "tabs")
data class TabEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val position: Int,
)
