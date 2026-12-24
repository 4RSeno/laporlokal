package com.lapor.lokal.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentNotificationsBinding
import com.lapor.lokal.ui.adapter.NotificationListAdapter
import com.lapor.lokal.viewmodel.MainViewModel

/**
 * Halaman Daftar Notifikasi dengan penanda baca & navigasi langsung ke laporan terkait.
 */
class NotificationFragment : Fragment() {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var notifAdapter: NotificationListAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        notifAdapter = NotificationListAdapter { item ->
            if (!item.isRead) {
                viewModel.markNotificationRead(item.id)
            }
            val targetReportId = item.reportId
            if (!targetReportId.isNullOrBlank()) {
                findNavController().navigate(
                    R.id.action_global_to_report_detail,
                    bundleOf("reportId" to targetReportId)
                )
            }
        }

        binding.rvNotifications.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = notifAdapter
        }

        binding.btnMarkAllRead.setOnClickListener {
            viewModel.markAllNotificationsRead()
        }

        binding.swipeRefreshNotif.setOnRefreshListener {
            viewModel.refreshNotifications()
            binding.swipeRefreshNotif.isRefreshing = false
        }

        viewModel.notifications.observe(viewLifecycleOwner) { list ->
            notifAdapter.submitList(list)
            binding.tvNotifEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }

        viewModel.unreadNotificationCount.observe(viewLifecycleOwner) { unread ->
            binding.tvNotifSummary.text = "$unread notifikasi belum dibaca"
            binding.btnMarkAllRead.isEnabled = unread > 0
        }

        viewModel.refreshNotifications()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
