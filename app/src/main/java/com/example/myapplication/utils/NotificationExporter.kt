package com.example.myapplication.utils

import android.content.Context
import android.net.Uri
import com.example.myapplication.data.NotificationDao
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Streams the whole history to a CSV file the user picks (phone or SD card). Constant memory. */
object NotificationExporter {

    suspend fun exportCsv(context: Context, uri: Uri, dao: NotificationDao): Int {
        var count = 0
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open file")
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("\uFEFF")                                  // BOM so Excel reads UTF-8 correctly
            w.write("time,app,package,title,text\r\n")
            var beforeTime = Long.MAX_VALUE
            var beforeId = Long.MAX_VALUE
            while (true) {
                val page = dao.page(beforeTime, beforeId, "", 500)
                if (page.isEmpty()) break
                for (r in page) {
                    w.write(
                        listOf(
                            fmt.format(Date(r.dateTime ?: 0L)), r.appName ?: "", r.packageName ?: "",
                            r.title ?: "", r.content ?: ""
                        ).joinToString(",") { csv(it) }
                    )
                    w.write("\r\n")
                    count++
                }
                beforeTime = page.last().dateTime ?: 0L
                beforeId = page.last().id
            }
        }
        return count
    }

    /** Quotes the cell and defuses spreadsheet formulas (a malicious SMS could start with "=" or "@"). */
    private fun csv(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}