package com.example.myapplication.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index


/**
 * One captured notification.
 *
 * Uniqueness is (packageName, dateTime, contentHash): 
 * the SAME notification delivered twice is ignored,
 * but the same TEXT arriving again later
 * (e.g. a repeated "New message") is stored normally.
 * [synced] = already written to the backup folder.
 */
@Entity(
    tableName = "notifications",
    indices = [
        Index(value = ["packageName", "dateTime", "contentHash"], unique = true),
        Index(value = ["dateTime"]),
        Index(value = ["synced"])
    ]
)
data class NotificationRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val packageName: String?,
    val title: String?,
    val content: String?,
    val dateTime: Long?,
    val appName: String? = null,
    @ColumnInfo(defaultValue = "0")
    val contentHash: Long = 0,
    @ColumnInfo(defaultValue = "0")
    val synced: Boolean = false
) {
    companion object {
        /** FNV-1a 64-bit hash of title + text. Stable across devices, so backups can be de-duplicated. */
        fun hashOf(title: String?, content: String?): Long {
            var h = -3750763034362895579L
            val s = (title ?: "") + '\u0000' + (content ?: "")
            for (c in s) {
                h = (h xor c.code.toLong()) * 1099511628211L
            }
            return h
        }
    }
}