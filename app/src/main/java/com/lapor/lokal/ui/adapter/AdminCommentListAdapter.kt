package com.lapor.lokal.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.lapor.lokal.databinding.ItemAdminCommentBinding
import com.lapor.lokal.model.AdminCommentItem
import com.lapor.lokal.util.formatTimestamp

/**
 * RecyclerView ListAdapter + DiffUtil untuk moderasi komentar oleh Admin.
 */
class AdminCommentListAdapter(
    private val onOpenReport: (String) -> Unit,
    private val onDeleteComment: (AdminCommentItem) -> Unit,
    private val onPhotoClick: (String) -> Unit
) : ListAdapter<AdminCommentItem, AdminCommentListAdapter.AdminCommentViewHolder>(AdminCommentDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AdminCommentViewHolder {
        val binding = ItemAdminCommentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AdminCommentViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AdminCommentViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AdminCommentViewHolder(
        private val binding: ItemAdminCommentBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AdminCommentItem) = with(binding) {
            tvAdminCommentReportTitle.text = "Laporan: ${item.reportTitle}"
            tvAdminCommentAuthorTime.text = "${item.authorName} • ${formatTimestamp(item.createdAtMillis)}"
            tvAdminCommentText.text = item.text

            val photo = item.photoUri
            if (!photo.isNullOrBlank()) {
                ivAdminCommentPhoto.visibility = View.VISIBLE
                ivAdminCommentPhoto.load(photo) {
                    crossfade(true)
                }
                ivAdminCommentPhoto.setOnClickListener { onPhotoClick(photo) }
            } else {
                ivAdminCommentPhoto.visibility = View.GONE
                ivAdminCommentPhoto.setOnClickListener(null)
            }

            btnAdminOpenReport.setOnClickListener { onOpenReport(item.reportId) }
            btnAdminDeleteComment.setOnClickListener { onDeleteComment(item) }
        }
    }

    object AdminCommentDiffCallback : DiffUtil.ItemCallback<AdminCommentItem>() {
        override fun areItemsTheSame(oldItem: AdminCommentItem, newItem: AdminCommentItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: AdminCommentItem, newItem: AdminCommentItem): Boolean =
            oldItem == newItem
    }
}
