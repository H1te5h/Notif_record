package com.example.myapplication.ui.exclusion

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.myapplication.databinding.ActivityAppExclusionBinding
import com.example.myapplication.utils.AppExclusionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppExclusionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppExclusionBinding
    private lateinit var adapter: ExclusionAppAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppExclusionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Manage Excluded Apps"

        adapter = ExclusionAppAdapter(this, lifecycleScope)
        binding.rvAppExclusions.layoutManager = LinearLayoutManager(this)
        binding.rvAppExclusions.adapter = adapter
        loadApps()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = packageManager
                // Every app with a launcher icon (includes Messages, Phone, etc.), without the heavy QUERY_ALL_PACKAGES.
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(launcher, 0)
                    .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
                    .distinctBy { it.packageName }
                    .filter { it.packageName != packageName }
                    .sortedBy { it.label.lowercase() }
            }
            adapter.updateData(apps, AppExclusionManager.getAllExcludedApps(this@AppExclusionActivity))
            binding.progressBar.visibility = View.GONE
        }
    }
}