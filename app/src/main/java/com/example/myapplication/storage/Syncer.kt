package com.example.myapplication.storage

import android.content.Context
import com.example.myapplication.data.NotificationDatabase
import com.example.myapplication.data.NotificationRecord
import com.example.myapplication.utils.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Syncer {
    private const val DEBOUNCE_MS = 5_000L
    private const val RETRY_MS = 5 * 60_000L
    private const val BATCH = 300
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val mutex = Mutex()
    @Volatile private var started = false
    /** Cheap and safe to call as often as you like; 
     * bursts of notifications become one write. */
    fun request(ctx:Context){
        val app = ctx.applicationContext
        if (!started){
            synchronized(this){
                if (!started){
                    started= true
                    scope.launch {
                        for (ignored in signal){
                            delay(DEBOUNCE_MS)
                            if (!syncNow(app)){
                                delay(RETRY_MS)
                                signal.trySend(Unit)
                            }
                        }
                    }
                }
            }
        }
        signal.trySend(Unit)
    }
    
    /** Backs up everything pending right now.
    * Returns true when nothing is left waiting. */
    suspend fun syncNow(ctx:Context):Boolean = withContext(Dispatchers.IO){
        val app = ctx.applicationContext
        mutex.withLock {
            try{
                val dao = NotificationDatabase.getDatabase(app).notificationDao()
                if (dao.pendingCount() > 0){
                    val sink = BackupStore.openSink(app)
                    val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                    while(true){
                        val batch = dao.unsynced(BATCH)
                        if (batch.isEmpty()) break
                        val byDay = LinkedHashMap<String,StringBuilder>()
                        for (r in batch){
                            val day = dayFmt.format(Date(r.dateTime ?:0L))
                            byDay.getOrPut(day){StringBuilder()}
                                .append(BackupStore.encode(r, timeFmt)).append("\n")
                            
                        }
                        //Never interrupt "write + mark synced" half-way
                        withContext(NonCancellable){
                            for ((day, text) in byDay){
                                sink.append("$day.jsonl", text.toString().toByteArray(Charsets.UTF_8))
                            }
                            dao.markSyncedUpTo(batch.last().id)
                        }
                    }
                }
                val days = AppSettings.retentionsDays(app)
                if (days > 0){
                    dao.deleteSyncedOlderThan(System.currentTimeMillis()- days * 86_400_000L)
                }
                AppSettings.setSynceResult(app,true,"Backup is up to date")
                true
            } catch (e: CancellationException){
                throw e
            } catch (e: Exception){
                AppSettings.setSynceResult(app,false,e.message ?: e.javaClass.simpleName)
                false
            }
        }
    }
    
<<<<<<< HEAD
    }
=======
    /** Call after the user picks a different folder: everything is written again into the new one. */
    suspend fun onFolderChanged(ctx: Context) = withContext(Dispatchers.IO){
        NotificationDatabase.getDatabase(ctx).notificationDao().resetSynced()
        
    }
    
    /** Restore: reads every *.jsonl in the backup folder back into the database (duplicates are ignored). */
    suspend fun importFromFolder(ctx: Context): Int = withContext(Dispatchers.IO){
        val app = ctx.applicationContext
        val dao = NotificationDatabase.getDatabase(app).notificationDao()
        val sink = BackupStore.openSink(app)
        var inserted = 0
        for (name in sink.listJson()){
            sink.open(name).bufferedReader(Charsets.UTF_8).useLines { lines ->
                val buf = ArrayList<NotificationRecord>(500)
                for (line in lines){
                    if (line.isBlank()) continue
                        // Process the line and add to buf
                        BackupStore.decode(line)?.let { buf.add(it) }
                    if (buf.size >= 500) {
                        inserted += dao.insertAll(buf).count { it != -1L }
                        buf.clear()
                    }
                }
                if (buf.isNotEmpty()) inserted += dao.insertAll(buf).count { it != -1L }
            }
        }
        inserted
    }
}
>>>>>>> 78807c7 (Added BackupStore and Syncer but Syncer is incomplete.)
