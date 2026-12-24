package com.lapor.lokal.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.tabs.TabLayout
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentAdminBinding
import com.lapor.lokal.model.User
import com.lapor.lokal.ui.adapter.AdminCommentListAdapter
import com.lapor.lokal.ui.adapter.AdminUserListAdapter
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.viewmodel.MainViewModel

/**
 * Panel Admin: Kelola User (Blokir dengan alasan, Buka Blokir, Hapus) & Moderasi Komentar.
 */
class AdminFragment : Fragment() {

    private var _binding: FragmentAdminBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var userAdapter: AdminUserListAdapter
    private lateinit var commentAdapter: AdminCommentListAdapter
    private var selectedTab = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        userAdapter = AdminUserListAdapter(
            onBanClick = { user -> showBanDialog(user) },
            onUnbanClick = { user ->
                viewModel.unbanUser(user.id) { err ->
                    showToast(err ?: "Blokir ${user.name} dibuka.")
                }
            },
            onDeleteClick = { user ->
                AlertDialog.Builder(requireContext())
                    .setTitle("Hapus Pengguna")
                    .setMessage("Hapus akun ${user.name} (${user.email}) secara permanen?")
                    .setPositiveButton("Hapus") { _, _ ->
                        viewModel.deleteUser(user.id) { err ->
                            showToast(err ?: "Pengguna dihapus.")
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        )

        commentAdapter = AdminCommentListAdapter(
            onOpenReport = { reportId ->
                findNavController().navigate(
                    R.id.action_global_to_report_detail,
                    bundleOf("reportId" to reportId)
                )
            },
            onDeleteComment = { item ->
                AlertDialog.Builder(requireContext())
                    .setTitle("Hapus Komentar")
                    .setMessage("Hapus komentar dari ${item.authorName}?")
                    .setPositiveButton("Hapus") { _, _ ->
                        viewModel.deleteComment(item.reportId, item.id) { err ->
                            showToast(err ?: "Komentar dihapus.")
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            },
            onPhotoClick = { url ->
                MapHelpers.showFullScreenPhotoDialog(requireContext(), url)
            }
        )

        binding.rvAdmin.layoutManager = LinearLayoutManager(requireContext())
        applySelectedTab()

        binding.tabLayoutAdmin.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                selectedTab = tab.position
                applySelectedTab()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        binding.swipeRefreshAdmin.setOnRefreshListener {
            viewModel.refreshAdminData()
            binding.swipeRefreshAdmin.isRefreshing = false
        }

        viewModel.adminUsers.observe(viewLifecycleOwner) { users ->
            userAdapter.submitList(users)
            updateEmptyState()
        }

        viewModel.adminComments.observe(viewLifecycleOwner) { comments ->
            commentAdapter.submitList(comments)
            updateEmptyState()
        }

        viewModel.refreshAdminData()
    }

    private fun applySelectedTab() {
        binding.rvAdmin.adapter = if (selectedTab == 0) userAdapter else commentAdapter
        updateEmptyState()
    }

    private fun updateEmptyState() {
        val empty = if (selectedTab == 0) {
            (viewModel.adminUsers.value ?: emptyList()).isEmpty()
        } else {
            (viewModel.adminComments.value ?: emptyList()).isEmpty()
        }
        binding.tvAdminEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        binding.tvAdminEmpty.text = if (selectedTab == 0) {
            "Belum ada daftar pengguna."
        } else {
            "Belum ada komentar yang perlu dimoderasi."
        }
    }

    private fun showBanDialog(user: User) {
        val input = EditText(requireContext()).apply {
            hint = "Contoh: Melanggar aturan / laporan palsu"
            setPadding(48, 32, 48, 24)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Blokir ${user.name}")
            .setMessage("Masukkan alasan pemblokiran yang akan ditampilkan saat pengguna mencoba masuk:")
            .setView(input)
            .setPositiveButton("Blokir") { _, _ ->
                val reason = input.text?.toString()?.trim().orEmpty()
                    .ifBlank { "Melanggar ketentuan penggunaan Lapor Lokal." }
                viewModel.banUser(user.id, reason) { err ->
                    showToast(err ?: "${user.name} telah diblokir.")
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showToast(msg: String) {
        if (context != null) {
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
