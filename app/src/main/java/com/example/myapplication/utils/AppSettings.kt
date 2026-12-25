package com.example.myapplication.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.net.toUri

/** All app preferences in one place. */
object AppSettings {
    private const val FILE = "app_prefs"
    private const val K_RECORDING = "recording_enabled"
    private const val K_FOLDER = "backup_folder_uri"
    private const val K_RETENTION = "retention_days"
    private const val K_SYNC_OK = "last_sync_ok"
    private const val K_SYNC_MSG = "last_sync_msg"
    private const val K_SYNC_TIME = "last_sync_time"

    private fun p(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isRecording(ctx: Context): Boolean = p(ctx).getBoolean(K_RECORDING, true)
    fun setRecording(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(K_RECORDING, on).apply()

    fun folderUri(ctx: Context): Uri? = p(ctx).getString(K_FOLDER, null)?.toUri()
    fun setFolderUri(ctx: Context, uri: Uri?) =
        p(ctx).edit().putString(K_FOLDER, uri?.toString()).apply()

    /** 0 = keep everything on the phone. Only entries already backed up are ever removed. */
    fun retentionDays(ctx: Context): Int = p(ctx).getInt(K_RETENTION, 0)
    fun setRetentionDays(ctx: Context, days: Int) = p(ctx).edit().putInt(K_RETENTION, days).apply()

    fun setSyncResult(ctx: Context, ok: Boolean, message: String) {
        p(ctx).edit()
            .putBoolean(K_SYNC_OK, ok)
            .putString(K_SYNC_MSG, message)
            .putLong(K_SYNC_TIME, System.currentTimeMillis())
            .apply()
    }

    fun lastSyncOk(ctx: Context): Boolean = p(ctx).getBoolean(K_SYNC_OK, true)
    fun lastSyncMessage(ctx: Context): String? = p(ctx).getString(K_SYNC_MSG, null)
    fun lastSyncTime(ctx: Context): Long = p(ctx).getLong(K_SYNC_TIME, 0L)
}