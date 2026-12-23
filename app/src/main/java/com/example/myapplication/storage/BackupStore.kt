package com.example.myapplication.storage

import android.content.Content
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentContract
import com.example.myapplication.data.NotificationRecord
import com.example.myapplication.utils.AppSettings
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat

/** A place where daily backup files live. Two implementations: a user-chosen folder (SAF) or app storage. */
interface Sink {
    /** Appends bytes to [name] (creating it if needed) and forces them to disk. Throws IOException on failure. */
    fun append(name: String, data: ByteArray)
    fun listJsonl(): List<String>
    fun open(name: String): InputStream
}

/** Plain file folder (fallback when the user has not chosen a folder yet). */
class FileSink(private val dir: File) : Sink {
    init {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create folder ${dir.path}")
    }

    override fun append(name: String, data: ByteArray) {
        FileOutputStream(File(dir, name), true).use {
            it.write(data)
            it.flush()
            runCatching { it.fd.sync() }
        }
    }

    override fun listJsonl(): List<String> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".jsonl") }?.map { it.name }?.sorted() ?: emptyList()

    override fun open(name: String): InputStream = FileInputStream(File(dir, name))
}

/**
 * Folder picked with the system folder picker (Storage Access Framework).
 * Works for internal storage AND a micro SD card, with no broad storage permission.
 */
class DocSink(context: Context, private val tree: Uri) : Sink {
    private val resolver = context.applicationContext.contentResolver
    private val rootDocId: String = DocumentsContract.getTreeDocumentId(tree)
    private val rootUri: Uri = DocumentsContract.buildDocumentUriUsingTree(tree, rootDocId)
    private val files: MutableMap<String, Uri> by lazy { listChildren() }

    private fun listChildren(): MutableMap<String, Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootDocId)
        val map = HashMap<String, Uri>()
        val cursor = resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        ) ?: throw IOException("Backup folder is not accessible (SD card removed?)")
        cursor.use { c ->
            while (c.moveToNext()) {
                map[c.getString(1)] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return map
    }

    override fun append(name: String, data: ByteArray) {
        val uri = files[name] ?: (DocumentsContract.createDocument(
            resolver, rootUri, "application/octet-stream", name
        ) ?: throw IOException("Cannot create $name in backup folder")).also { files[name] = it }

        val pfd = resolver.openFileDescriptor(uri, "wa") ?: throw IOException("Cannot open $name")
        ParcelFileDescriptor.AutoCloseOutputStream(pfd).use {
            it.write(data)
            it.flush()
            runCatching { it.fd.sync() }
        }
    }

    override fun listJsonl(): List<String> = files.keys.filter { it.endsWith(".jsonl") }.sorted()

    override fun open(name: String): InputStream {
        val uri = files[name] ?: throw IOException("Missing $name")
        return resolver.openInputStream(uri) ?: throw IOException("Cannot read $name")
    }
}

object BackupStore {
    private const val DIR_NAME = "NotifRecord"

    fun hasPermission(ctx: Context, tree: Uri): Boolean =
        ctx.contentResolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }

    /** Throws IOException with a human-readable reason if the destination cannot be used right now. */
    fun openSink(ctx: Context): Sink {
        val app = ctx.applicationContext
        val tree = AppSettings.folderUri(app)
        if (tree != null) {
            if (!hasPermission(app, tree)) {
                throw IOException("Access to the backup folder was lost. Choose the folder again.")
            }
            return DocSink(app, tree)
        }
        val base = app.getExternalFilesDir(null) ?: app.filesDir
        return FileSink(File(base, DIR_NAME))
    }

    fun describeDestination(ctx: Context): String {
        val tree = AppSettings.folderUri(ctx)
            ?: return "Not chosen yet. Backups stay inside app storage only and are LOST if the app is uninstalled. Tap to choose a folder on the phone or SD card."
        val name = Uri.decode(tree.lastPathSegment ?: tree.toString())
        return if (hasPermission(ctx, tree)) "Saving to: $name" else "Access lost for: $name. Tap to choose again."
    }

    /** One JSON object per line; the key (pkg, t, h) uniquely identifies a notification across devices. */
    fun encode(r: NotificationRecord, timeFmt: SimpleDateFormat): String {
        val t = r.dateTime ?: 0L
        return JSONObject()
            .put("t", t)
            .put("time", timeFmt.format(java.util.Date(t)))
            .put("pkg", r.packageName ?: "")
            .put("app", r.appName ?: "")
            .put("title", r.title ?: "")
            .put("text", r.content ?: "")
            .put("h", r.contentHash)
            .toString()
    }

    /** Returns null for damaged lines (e.g. a half-written last line after a crash); they are simply skipped. */
    fun decode(line: String): NotificationRecord? = try {
        val o = JSONObject(line)
        val title = o.optString("title", "")
        val text = o.optString("text", "")
        NotificationRecord(
            packageName = o.getString("pkg"),
            title = title,
            content = text,
            dateTime = o.getLong("t"),
            appName = o.optString("app", "").ifEmpty { null },
            contentHash = if (o.has("h")) o.getLong("h") else NotificationRecord.hashOf(title, text),
            synced = true
        )
    } catch (e: Exception) {
        null
    }
}