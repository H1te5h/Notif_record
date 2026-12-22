package com.example.myapplication

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication.data.NotificationDatabase
import com.example.myapplication.data.NotificationRecord
import com.example.myapplication.ui.notificationViewingUI.NotificationAdapter
import com.example.myapplication.utils.NotificationExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** History screen. Loads 40 rows at a time, so memory stays flat even with 100k+ notifications. */
class NotificationListActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyView: TextView
    private val adapter = NotificationAdapter()
    private val items = ArrayList<NotificationRecord>()
    private val dao by lazy { NotificationDatabase.getDatabase(this).notificationDao() }

    private var query = ""
    private var loading = false
    private var endReached = false
    private var generation = 0          // invalidates in-flight loads when the search text changes
    private var searchJob: Job? = null

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) export(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notification_list)

        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Notification History"

        recyclerView = findViewById(R.id.recyclerView)
        emptyView = findViewById(R.id.emptyView)
        val layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager
        recyclerView.adapter = adapter
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && layoutManager.findLastVisibleItemPosition() >= items.size - 10) loadMore()
            }
        })

        findViewById<EditText>(R.id.searchInput).doAfterTextChanged { text ->
            searchJob?.cancel()
            searchJob = lifecycleScope.launch {
                delay(300)
                query = text?.toString()?.trim().orEmpty()
                reload()
            }
        }

        findViewById<Button>(R.id.exportButton).setOnClickListener {
            val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            exportLauncher.launch("notifications_$stamp.csv")
        }

        reload()
    }

    private fun reload() {
        generation++
        loading = false
        endReached = false
        items.clear()
        adapter.submitList(emptyList())
        loadMore()
    }

    private fun loadMore() {
        if (loading || endReached) return
        loading = true
        val g = generation
        val beforeTime = items.lastOrNull()?.dateTime ?: Long.MAX_VALUE
        val beforeId = items.lastOrNull()?.id ?: Long.MAX_VALUE
        val q = query
        lifecycleScope.launch {
            val page = withContext(Dispatchers.IO) { dao.page(beforeTime, beforeId, q, PAGE_SIZE) }
            if (g != generation) return@launch
            if (page.size < PAGE_SIZE) endReached = true
            items.addAll(page)
            adapter.submitList(items.toList())
            loading = false
            emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun export(uri: Uri) {
        lifecycleScope.launch {
            try {
                val n = withContext(Dispatchers.IO) { NotificationExporter.exportCsv(this@NotificationListActivity, uri, dao) }
                Toast.makeText(this@NotificationListActivity, "Exported $n notifications", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@NotificationListActivity, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private companion object {
        const val PAGE_SIZE = 40
    }
}