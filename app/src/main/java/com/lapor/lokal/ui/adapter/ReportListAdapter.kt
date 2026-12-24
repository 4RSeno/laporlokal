package com.lapor.lokal.ui.adapter

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.button.MaterialButton
import com.lapor.lokal.R
import com.lapor.lokal.databinding.ItemReportBinding
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.util.formatCoordinates
import com.lapor.lokal.util.formatTimestamp

/**
 * RecyclerView ListAdapter + DiffUtil untuk daftar pengaduan (Ketentuan Wajib #7 UAS).
 */
class ReportListAdapter(
    private val onReportClick: (Report) -> Unit,
    private val onVoteClick: (Report, VoteType) -> Unit,
    private val onPhotoClick: (String) -> Unit
) : ListAdapter<Report, ReportListAdapter.ReportViewHolder>(ReportDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReportViewHolder {
        val binding = ItemReportBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ReportViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ReportViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ReportViewHolder(
        private val binding: ItemReportBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(report: Report) = with(binding) {
            val ctx = root.context
            tvItemCategory.text = report.category.label
            MapHelpers.applyStatusBadge(tvItemStatus, report.status)

            if (report.isArchived) {
                tvItemArchived.visibility = View.VISIBLE
                MapHelpers.applyPillBackground(tvItemArchived, R.color.archive_bg, R.color.white)
            } else {
                tvItemArchived.visibility = View.GONE
            }

            tvItemTitle.text = report.title
            tvItemDesc.text = report.description

            val photo = report.photoUri
            if (!photo.isNullOrBlank()) {
                ivItemPhoto.visibility = View.VISIBLE
                ivItemPhoto.load(photo) {
                    crossfade(true)
                }
                ivItemPhoto.setOnClickListener { onPhotoClick(photo) }
            } else {
                ivItemPhoto.visibility = View.GONE
                ivItemPhoto.setOnClickListener(null)
            }

            tvItemAddress.text = report.address.ifBlank {
                formatCoordinates(report.latitude, report.longitude)
            }
            tvItemAuthorTime.text = "${report.authorName} • ${formatTimestamp(report.createdAtMillis)}"
            tvItemComments.text = "${report.totalCommentCount} komentar"

            btnItemLike.text = report.agreeCount.toString()
            btnItemDislike.text = report.disagreeCount.toString()

            styleVoteButton(
                btnItemLike,
                isActive = report.myVote == VoteType.AGREE,
                activeColor = ContextCompat.getColor(ctx, R.color.primary_blue)
            )
            styleVoteButton(
                btnItemDislike,
                isActive = report.myVote == VoteType.DISAGREE,
                activeColor = ContextCompat.getColor(ctx, R.color.danger_red)
            )

            btnItemLike.setOnClickListener { onVoteClick(report, VoteType.AGREE) }
            btnItemDislike.setOnClickListener { onVoteClick(report, VoteType.DISAGREE) }
            root.setOnClickListener { onReportClick(report) }
        }

        private fun styleVoteButton(button: MaterialButton, isActive: Boolean, activeColor: Int) {
            val ctx = button.context
            if (isActive) {
                button.backgroundTintList = ColorStateList.valueOf(activeColor)
                button.setTextColor(ContextCompat.getColor(ctx, R.color.white))
                button.iconTint = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.white))
                button.strokeColor = ColorStateList.valueOf(activeColor)
            } else {
                button.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                val defaultColor = ContextCompat.getColor(ctx, R.color.primary_blue)
                button.setTextColor(defaultColor)
                button.iconTint = ColorStateList.valueOf(defaultColor)
                button.strokeColor = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.divider_color))
            }
        }
    }

    object ReportDiffCallback : DiffUtil.ItemCallback<Report>() {
        override fun areItemsTheSame(oldItem: Report, newItem: Report): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Report, newItem: Report): Boolean =
            oldItem == newItem
    }
}
