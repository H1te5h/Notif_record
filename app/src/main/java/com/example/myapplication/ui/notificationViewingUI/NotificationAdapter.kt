package com.example.myapplication.ui.notificationViewingUI

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication.R
import com.example.myapplication.data.NotificationRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotificationAdapter :
    ListAdapter<NotificationRecord, NotificationAdapter.NotificationViewHolder>(NotificationDiffCallback()) {

    private val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())   // created once, not per row

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_notification, parent, false)
        return NotificationViewHolder(view)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class NotificationViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.notification_title)
        private val content: TextView = itemView.findViewById(R.id.notification_content)
        private val timestamp: TextView = itemView.findViewById(R.id.notification_date_and_time)

        fun bind(record: NotificationRecord) {
            title.text = record.title.orEmpty().ifEmpty { "(no title)" }
            content.text = record.content.orEmpty().ifEmpty { "No Content" }
            val whenText = record.dateTime?.let { dateFormat.format(Date(it)) } ?: "Unknown"
            val app = record.appName ?: record.packageName
            timestamp.text = if (app.isNullOrEmpty()) whenText else "$app  ·  $whenText"
        }
    }
}

class NotificationDiffCallback : DiffUtil.ItemCallback<NotificationRecord>() {
    override fun areItemsTheSame(old: NotificationRecord, new: NotificationRecord) = old.id == new.id
    override fun areContentsTheSame(old: NotificationRecord, new: NotificationRecord) = old == new
}