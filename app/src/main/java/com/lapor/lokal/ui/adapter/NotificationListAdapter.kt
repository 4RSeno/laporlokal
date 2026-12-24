package com.lapor.lokal.ui.adapter

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.lapor.lokal.R
import com.lapor.lokal.databinding.ItemNotificationBinding
import com.lapor.lokal.model.AppNotification
import com.lapor.lokal.util.formatTimestamp

/**
 * RecyclerView ListAdapter + DiffUtil untuk daftar notifikasi pengguna.
 */
class NotificationListAdapter(
    private val onNotificationClick: (AppNotification) -> Unit
) : ListAdapter<AppNotification, NotificationListAdapter.NotifViewHolder>(NotifDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotifViewHolder {
        val binding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NotifViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NotifViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class NotifViewHolder(
        private val binding: ItemNotificationBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AppNotification) = with(binding) {
            val ctx = root.context
            tvNotifTitle.text = item.title
            tvNotifMessage.text = item.message
            tvNotifTime.text = formatTimestamp(item.createdAtMillis)

            val (iconRes, tintRes) = when (item.type) {
                "FIX_REPORTED" -> R.drawable.ic_build to R.color.secondary_teal
                "COMPLETED" -> R.drawable.ic_check_circle to R.color.status_done_text
                "COMMENT" -> R.drawable.ic_comment to R.color.primary_blue
                "VOTE" -> R.drawable.ic_thumb_up to R.color.primary_blue
                else -> R.drawable.ic_notifications to R.color.primary_blue
            }
            ivNotifIcon.setImageResource(iconRes)
            ivNotifIcon.setColorFilter(ContextCompat.getColor(ctx, tintRes))

            if (!item.isRead) {
                cardNotifRoot.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.unread_notif_bg))
                viewNotifUnreadDot.visibility = View.VISIBLE
            } else {
                val tv = TypedValue()
                ctx.theme.resolveAttribute(com.google.android.material.R.attr.colorSurface, tv, true)
                cardNotifRoot.setCardBackgroundColor(tv.data)
                viewNotifUnreadDot.visibility = View.GONE
            }

            root.setOnClickListener { onNotificationClick(item) }
        }
    }

    object NotifDiffCallback : DiffUtil.ItemCallback<AppNotification>() {
        override fun areItemsTheSame(oldItem: AppNotification, newItem: AppNotification): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: AppNotification, newItem: AppNotification): Boolean =
            oldItem == newItem
    }
}
