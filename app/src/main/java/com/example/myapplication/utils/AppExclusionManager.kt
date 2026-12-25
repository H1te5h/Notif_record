package com.example.myapplication.utils

import android.content.Context

/** Excluded-apps list, cached in memory (the listener checks it for every notification). */
object AppExclusionManager {

    private const val PREFS_NAME = "excluded_apps"          // same names as before: existing choices are kept
    private const val EXCLUDED_SET_KEY = "excluded_set"

    @Volatile
    private var cache: Set<String>? = null

    fun getAllExcludedApps(context: Context): Set<String> {
        cache?.let { return it }
        return synchronized(this) {
            cache ?: load(context).also { cache = it }
        }
    }

    fun isAppExcluded(context: Context, packageName: String): Boolean =
        getAllExcludedApps(context).contains(packageName)

    fun setExcluded(context: Context, packageName: String, excluded: Boolean) {
        synchronized(this) {
            val updated = getAllExcludedApps(context).toMutableSet()
            if (excluded) updated.add(packageName) else updated.remove(packageName)
            cache = updated
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(EXCLUDED_SET_KEY, HashSet(updated)).apply()
        }
    }

    private fun load(context: Context): Set<String> =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(EXCLUDED_SET_KEY, emptySet())?.toSet() ?: emptySet()
}