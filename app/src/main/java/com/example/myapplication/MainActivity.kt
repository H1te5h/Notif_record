package com.example.myapplication

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import com.example.myapplication.data.NotificationDatabase
import com.example.myapplication.storage.Syncer
import com.example.myapplication.storage.BackupStore
import com.example.myapplication.ui.exclusion.AppExclusionActivity
import com.example.myapplication.utils.AppSettings
import com.example.myapplication.utils.SystemUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class MainActivity : AppCompatActivity() {

    private lateinit var recordSwitch: SwitchCompat
    private lateinit var recordStatus: TextView
    private lateinit var folderStatus: TextView
    private lateinit var syncStatus: TextView
    private lateinit var retentionStatus: TextView
    private var updatingSwitch = false

    private val dao by lazy { NotificationDatabase.getDatabase(this).notificationDao() }

    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) onFolderPicked(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))

        recordSwitch = findViewById(R.id.record_notification_switch)
        recordStatus = findViewById(R.id.record_status)
        folderStatus = findViewById(R.id.folder_status)
        syncStatus = findViewById(R.id.sync_status)
        retentionStatus = findViewById(R.id.retention_status)

        findViewById<View>(R.id.record_notification_container).setOnClickListener { recordSwitch.toggle() }
        recordSwitch.setOnCheckedChangeListener { _, checked -> if (!updatingSwitch) onRecordToggled(checked) }

        findViewById<View>(R.id.view_notification_history).setOnClickListener {
            startActivity(Intent(this, NotificationListActivity::class.java))
        }
        findViewById<View>(R.id.manage_exclusions).setOnClickListener {
            startActivity(Intent(this, AppExclusionActivity::class.java))
        }
        findViewById<View>(R.id.disable_battery_optimization).setOnClickListener {
            SystemUtils.requestDisableBatteryOptimization(this)
        }
        findViewById<View>(R.id.choose_folder).setOnClickListener { pickFolder.launch(null) }
        findViewById<View>(R.id.sync_now).setOnClickListener { syncNow() }
        findViewById<View>(R.id.import_backup).setOnClickListener { importBackup() }
        findViewById<View>(R.id.retention_row).setOnClickListener { cycleRetention() }
    }

    override fun onResume() {
        super.onResume()
        refreshRecordUi()
        refreshStatus()
        Syncer.request(this)
    }

    // ---- recording switch -------------------------------------------------------------------------------

    private fun onRecordToggled(checked: Boolean) {
        AppSettings.setRecording(this, checked)
        if (checked && !SystemUtils.isNotificationListenerEnabled(this)) {
            Toast.makeText(this, "Notification access permission required.", Toast.LENGTH_LONG).show()
            SystemUtils.requestNotificationAccessPermission(this)
        }
        refreshRecordUi()
    }

    private fun refreshRecordUi() {
        val hasAccess = SystemUtils.isNotificationListenerEnabled(this)
        val wanted = AppSettings.isRecording(this)
        updatingSwitch = true
        recordSwitch.isChecked = hasAccess && wanted
        updatingSwitch = false
        recordStatus.text = when {
            !hasAccess -> "Notification access is OFF. Turn this on and allow access."
            wanted -> "Recording is ON"
            else -> "Recording is paused"
        }
    }

    // ---- backup folder ----------------------------------------------------------------------------------

    private fun onFolderPicked(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (e: SecurityException) {
            Toast.makeText(this, "This location can't be used. Pick another folder.", Toast.LENGTH_LONG).show()
            return
        }
        val old = AppSettings.folderUri(this)
        lifecycleScope.launch {
            if (old != uri) {
                AppSettings.setFolderUri(this@MainActivity, uri)
                Syncer.onFolderChanged(this@MainActivity)        // re-export everything into the new folder
                if (old != null) runCatching { contentResolver.releasePersistableUriPermission(old, flags) }
            }
            syncNow()
        }
    }

    private fun syncNow() {
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, "Backing up…", Toast.LENGTH_SHORT).show()
            val ok = Syncer.syncNow(this@MainActivity)
            val msg = if (ok) "Backup complete" else "Backup failed: ${AppSettings.lastSyncMessage(this@MainActivity)}"
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            refreshStatus()
        }
    }

    private fun importBackup() {
        lifecycleScope.launch {
            try {
                val n = Syncer.importFromFolder(this@MainActivity)
                Toast.makeText(this@MainActivity, "Restored $n new entries from the backup folder", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
            refreshStatus()
        }
    }

    // ---- auto-clean --------------------------------------------------------------------------------------

    private val retentionChoices = intArrayOf(0, 30, 90, 180, 365)

    private fun cycleRetention() {
        val i = retentionChoices.indexOf(AppSettings.retentionDays(this))
        AppSettings.setRetentionDays(this, retentionChoices[(i + 1) % retentionChoices.size])
        refreshStatus()
    }

    // ---- status text -------------------------------------------------------------------------------------

    private fun refreshStatus() {
        folderStatus.text = BackupStore.describeDestination(this)
        val days = AppSettings.retentionDays(this)
        retentionStatus.text =
            if (days == 0) "Off: keep everything on the phone (tap to change)"
            else "Keep last $days days on the phone. Older entries are removed only after they are backed up (tap to change)"

        lifecycleScope.launch {
            val (total, pending) = withContext(Dispatchers.IO) { dao.count() to dao.pendingCount() }
            val last = AppSettings.lastSyncTime(this@MainActivity)
            val lastText = if (last == 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))
            val health = if (AppSettings.lastSyncOk(this@MainActivity)) "" else "\n⚠ ${AppSettings.lastSyncMessage(this@MainActivity)}"
            syncStatus.text = "$total saved · $pending waiting to back up · last backup: $lastText$health"
        }
    }
}