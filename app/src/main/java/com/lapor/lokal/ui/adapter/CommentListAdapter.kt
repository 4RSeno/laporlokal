package com.lapor.lokal.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.lapor.lokal.databinding.ItemCommentBinding
import com.lapor.lokal.model.ReportComment
import com.lapor.lokal.util.formatTimestamp

/**
 * RecyclerView ListAdapter + DiffUtil untuk komentar & bukti tambahan laporan.
 */
class CommentListAdapter(
    private val onPhotoClick: (String) -> Unit,
    private val onDeleteClick: ((ReportComment) -> Unit)? = null
) : ListAdapter<ReportComment, CommentListAdapter.CommentViewHolder>(CommentDiffCallback) {

    var showAdminDelete: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CommentViewHolder {
        val binding = ItemCommentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CommentViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CommentViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class CommentViewHolder(
        private val binding: ItemCommentBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(comment: ReportComment) = with(binding) {
            tvCommentAuthor.text = comment.authorName
            tvCommentTime.text = formatTimestamp(comment.createdAtMillis)
            tvCommentText.text = comment.text

            val photo = comment.photoUri
            if (!photo.isNullOrBlank()) {
                ivCommentPhoto.visibility = View.VISIBLE
                ivCommentPhoto.load(photo) {
                    crossfade(true)
                }
                ivCommentPhoto.setOnClickListener { onPhotoClick(photo) }
            } else {
                ivCommentPhoto.visibility = View.GONE
                ivCommentPhoto.setOnClickListener(null)
            }

            if (showAdminDelete && onDeleteClick != null) {
                btnDeleteComment.visibility = View.VISIBLE
                btnDeleteComment.setOnClickListener { onDeleteClick.invoke(comment) }
            } else {
                btnDeleteComment.visibility = View.GONE
                btnDeleteComment.setOnClickListener(null)
            }
        }
    }

    object CommentDiffCallback : DiffUtil.ItemCallback<ReportComment>() {
        override fun areItemsTheSame(oldItem: ReportComment, newItem: ReportComment): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: ReportComment, newItem: ReportComment): Boolean =
            oldItem == newItem
    }
}
