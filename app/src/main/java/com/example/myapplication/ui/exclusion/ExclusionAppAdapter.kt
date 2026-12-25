package com.example.myapplication.ui.exclusion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication.databinding.ItemExclusionAppBinding
import com.example.myapplication.utils.AppExclusionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Light-weight row model: no Drawable is kept for every app (that used to eat RAM). */
data class AppEntry(val label: String, val packageName: String)

class ExclusionAppAdapter(
    private val context: Context,
    private val scope: CoroutineScope
) : RecyclerView.Adapter<ExclusionAppAdapter.ViewHolder>() {

    private var apps: List<AppEntry> = emptyList()
    private val excluded = HashSet<String>()
    private val icons = LruCache<String, Drawable>(48)   // icons are loaded on demand, only for visible rows

    inner class ViewHolder(val binding: ItemExclusionAppBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemExclusionAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = apps[position]
        val b = holder.binding
        b.tvAppName.text = app.label

        b.switchAppExcluded.setOnCheckedChangeListener(null)
        b.switchAppExcluded.isChecked = excluded.contains(app.packageName)
        b.switchAppExcluded.setOnCheckedChangeListener { _, checked ->
            if (checked) excluded.add(app.packageName) else excluded.remove(app.packageName)
            AppExclusionManager.setExcluded(context, app.packageName, checked)   // explicit set, not "toggle"
        }

        b.ivAppIcon.tag = app.packageName
        val cached = icons.get(app.packageName)
        if (cached != null) {
            b.ivAppIcon.setImageDrawable(cached)
        } else {
            b.ivAppIcon.setImageDrawable(null)
            scope.launch {
                val icon = withContext(Dispatchers.IO) {
                    try {
                        context.packageManager.getApplicationIcon(app.packageName)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (icon != null) {
                    icons.put(app.packageName, icon)
                    if (b.ivAppIcon.tag == app.packageName) b.ivAppIcon.setImageDrawable(icon)
                }
            }
        }
    }

    override fun getItemCount(): Int = apps.size

    @SuppressLint("NotifyDataSetChanged")
    fun updateData(newApps: List<AppEntry>, newExcluded: Set<String>) {
        apps = newApps
        excluded.clear()
        excluded.addAll(newExcluded)
        notifyDataSetChanged()
    }
}