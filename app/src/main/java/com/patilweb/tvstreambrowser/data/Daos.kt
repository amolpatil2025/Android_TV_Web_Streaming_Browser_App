package com.patilweb.tvstreambrowser.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY position ASC, createdAt ASC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM bookmarks")
    suspend fun maxPosition(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Update
    suspend fun update(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HistoryEntity>>

    @Query(
        "SELECT * FROM history WHERE url LIKE '%' || :query || '%' OR title LIKE '%' || :query || '%' " +
            "ORDER BY visitedAt DESC LIMIT 300",
    )
    fun search(query: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: HistoryEntity): Long

    @Query("UPDATE history SET title = :title, visitedAt = :visitedAt, visitCount = visitCount + 1 WHERE id = :id")
    suspend fun touch(id: Long, title: String, visitedAt: Long)

    @Query("UPDATE history SET title = :title WHERE url = :url")
    suspend fun updateTitle(url: String, title: String)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visitedAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)
}

@Dao
abstract class TabDao {
    @Query("SELECT * FROM tabs ORDER BY position ASC")
    abstract suspend fun getAll(): List<TabEntity>

    @Query("DELETE FROM tabs")
    abstract suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(tabs: List<TabEntity>)

    @Transaction
    open suspend fun replaceAll(tabs: List<TabEntity>) {
        deleteAll()
        insertAll(tabs)
    }
}

@Dao
interface SiteSettingsDao {
    @Query("SELECT * FROM site_settings")
    fun observeAll(): Flow<List<SiteSettingsEntity>>

    @Upsert
    suspend fun upsert(settings: SiteSettingsEntity)

    @Query("DELETE FROM site_settings WHERE host = :host")
    suspend fun delete(host: String)
}
