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
    
    }