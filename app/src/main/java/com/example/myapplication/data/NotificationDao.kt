package com.example.myapplication.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.OnConflictStrategy

@Dao
interface NotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(record: NotificationRecord): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(records: List<NotificationRecord>): List<Long>
    
    /**
     * Keyset pagination (newest first): constant memory no matter how big the history is.
     * First page: beforeTime = Long.MAX_VALUE, beforeId = Long.MAX_VALUE. Empty [q] = no filter.
     */
    @Query(
        """
        SELECT * FROM notifications
        WHERE (dateTime < :beforeTime OR (dateTime = :beforeTime AND id < :beforeId))
          AND (:q = '' OR title LIKE '%' || :q || '%' OR content LIKE '%' || :q || '%'
               OR appName LIKE '%' || :q || '%' OR packageName LIKE '%' || :q || '%')
        ORDER BY dateTime DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun page(beforeTime: Long, beforeId: Long, q: String, limit: Int): List<NotificationRecord>

    @Query("SELECT * FROM notifications WHERE synced = 0 ORDER BY id ASC LIMIT :limit")
    suspend fun unsynced(limit: Int): List<NotificationRecord>

    @Query("UPDATE notifications SET synced = 1 WHERE synced = 0 AND id <= :maxId")
    suspend fun markSyncedUpTo(maxId: Long)

    /** Used when the backup folder changes: everything gets written again to the new place. */
    @Query("UPDATE notifications SET synced = 0")
    suspend fun resetSynced()

    @Query("SELECT COUNT(*) FROM notifications")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM notifications WHERE synced = 0")
    suspend fun pendingCount(): Int

    /** Only entries that are already safe in the backup folder can ever be deleted. */
    @Query("DELETE FROM notifications WHERE synced = 1 AND dateTime < :cutoff")
    suspend fun deleteSyncedOlderThan(cutoff: Long): Int
}