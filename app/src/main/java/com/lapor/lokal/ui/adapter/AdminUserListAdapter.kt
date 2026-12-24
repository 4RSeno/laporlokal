package com.lapor.lokal.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.lapor.lokal.R
import com.lapor.lokal.databinding.ItemAdminUserBinding
import com.lapor.lokal.model.User
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.util.MapHelpers

/**
 * RecyclerView ListAdapter + DiffUtil untuk manajemen pengguna di Panel Admin.
 */
class AdminUserListAdapter(
    private val onBanClick: (User) -> Unit,
    private val onUnbanClick: (User) -> Unit,
    private val onDeleteClick: (User) -> Unit
) : ListAdapter<User, AdminUserListAdapter.UserViewHolder>(UserDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserViewHolder {
        val binding = ItemAdminUserBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return UserViewHolder(binding)
    }

    override fun onBindViewHolder(holder: UserViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class UserViewHolder(
        private val binding: ItemAdminUserBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(user: User) = with(binding) {
            tvAdminUserName.text = "${user.name} (${user.role.label})"
            tvAdminUserEmail.text = user.email

            when {
                user.role == UserRole.ADMIN -> {
                    tvAdminUserBadge.text = "Admin"
                    MapHelpers.applyPillBackground(
                        tvAdminUserBadge,
                        R.color.status_process_bg,
                        R.color.status_process_text
                    )
                }
                user.isBanned -> {
                    tvAdminUserBadge.text = "Diblokir"
                    MapHelpers.applyPillBackground(
                        tvAdminUserBadge,
                        R.color.danger_bg,
                        R.color.danger_red
                    )
                }
                else -> {
                    tvAdminUserBadge.text = "Aktif"
                    MapHelpers.applyPillBackground(
                        tvAdminUserBadge,
                        R.color.status_done_bg,
                        R.color.status_done_text
                    )
                }
            }

            if (user.isBanned && !user.banReason.isNullOrBlank()) {
                tvAdminUserBanReason.visibility = View.VISIBLE
                tvAdminUserBanReason.text = "Alasan blokir: ${user.banReason}"
            } else {
                tvAdminUserBanReason.visibility = View.GONE
            }

            if (user.role == UserRole.ADMIN) {
                layoutAdminUserActions.visibility = View.GONE
            } else {
                layoutAdminUserActions.visibility = View.VISIBLE
                btnAdminBanToggle.text = if (user.isBanned) "Buka Blokir" else "Blokir"
                btnAdminBanToggle.setOnClickListener {
                    if (user.isBanned) onUnbanClick(user) else onBanClick(user)
                }
                btnAdminDeleteUser.setOnClickListener { onDeleteClick(user) }
            }
        }
    }

    object UserDiffCallback : DiffUtil.ItemCallback<User>() {
        override fun areItemsTheSame(oldItem: User, newItem: User): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: User, newItem: User): Boolean =
            oldItem == newItem
    }
}
