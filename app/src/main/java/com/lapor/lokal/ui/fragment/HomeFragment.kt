package com.lapor.lokal.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentHomeBinding
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.ui.adapter.ReportListAdapter
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.viewmodel.MainViewModel

/**
 * Halaman Beranda Feed Pengaduan dengan pencarian, filter status, switch Arsip,
 * SwipeRefresh, serta RecyclerView ListAdapter berbasis LiveData dari Room cache.
 */
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var reportAdapter: ReportListAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        reportAdapter = ReportListAdapter(
            onReportClick = { report ->
                findNavController().navigate(
                    R.id.action_global_to_report_detail,
                    bundleOf("reportId" to report.id)
                )
            },
            onVoteClick = { report, voteType ->
                viewModel.voteReport(report.id, voteType)
            },
            onPhotoClick = { photoUrl ->
                MapHelpers.showFullScreenPhotoDialog(requireContext(), photoUrl)
            }
        )

        binding.rvReports.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = reportAdapter
        }

        // Pulihkan state filter dari ViewModel (tahan saat rotasi layar)
        val savedQuery = viewModel.homeSearchQuery.value.orEmpty()
        if (binding.etSearch.text?.toString() != savedQuery) {
            binding.etSearch.setText(savedQuery)
        }
        binding.switchShowArchived.isChecked = viewModel.homeShowArchived.value == true
        when (viewModel.homeStatusFilter.value) {
            ReportStatus.MENUNGGU -> binding.chipGroupStatus.check(R.id.chipPending)
            ReportStatus.DIPROSES -> binding.chipGroupStatus.check(R.id.chipProcess)
            ReportStatus.SELESAI -> binding.chipGroupStatus.check(R.id.chipDone)
            null -> binding.chipGroupStatus.check(R.id.chipAll)
        }

        binding.etSearch.doAfterTextChanged { editable ->
            val q = editable?.toString().orEmpty()
            if (viewModel.homeSearchQuery.value != q) {
                viewModel.homeSearchQuery.value = q
            }
        }

        binding.switchShowArchived.setOnCheckedChangeListener { _, isChecked ->
            viewModel.homeShowArchived.value = isChecked
        }

        binding.chipGroupStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            val status = when (checkedId) {
                R.id.chipPending -> ReportStatus.MENUNGGU
                R.id.chipProcess -> ReportStatus.DIPROSES
                R.id.chipDone -> ReportStatus.SELESAI
                else -> null
            }
            viewModel.homeStatusFilter.value = status
        }

        binding.swipeRefreshHome.setOnRefreshListener {
            viewModel.refreshReports()
            viewModel.refreshNotifications()
        }

        binding.btnRetryError.setOnClickListener {
            viewModel.refreshReports()
        }

        observeState()
    }

    private fun observeState() {
        viewModel.reports.observe(viewLifecycleOwner) { renderFilteredList() }
        viewModel.homeSearchQuery.observe(viewLifecycleOwner) { renderFilteredList() }
        viewModel.homeShowArchived.observe(viewLifecycleOwner) { renderFilteredList() }
        viewModel.homeStatusFilter.observe(viewLifecycleOwner) { renderFilteredList() }

        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.swipeRefreshHome.isRefreshing = loading
        }

        viewModel.errorMessage.observe(viewLifecycleOwner) { error ->
            if (!error.isNullOrBlank()) {
                binding.layoutErrorBanner.visibility = View.VISIBLE
                binding.tvErrorBanner.text = "$error (menampilkan data cache offline)"
            } else {
                binding.layoutErrorBanner.visibility = View.GONE
            }
        }
    }

    private fun renderFilteredList() {
        val allReports = viewModel.reports.value ?: emptyList()
        val query = viewModel.homeSearchQuery.value.orEmpty().trim().lowercase()
        val showArchived = viewModel.homeShowArchived.value == true
        val statusFilter = viewModel.homeStatusFilter.value

        val archivedCount = allReports.count { it.isArchived }
        val filtered = allReports.filter { report ->
            val archiveMatch = if (showArchived) true else !report.isArchived
            val statusMatch = statusFilter == null || report.status == statusFilter
            val queryMatch = query.isBlank() ||
                report.title.lowercase().contains(query) ||
                report.description.lowercase().contains(query) ||
                report.address.lowercase().contains(query) ||
                report.authorName.lowercase().contains(query) ||
                report.category.label.lowercase().contains(query)
            archiveMatch && statusMatch && queryMatch
        }

        reportAdapter.submitList(filtered)

        binding.tvReportSummaryCount.text = if (showArchived) {
            "${filtered.size} pengaduan ($archivedCount diarsipkan)"
        } else {
            "${filtered.size} pengaduan aktif"
        }

        val isEmpty = filtered.isEmpty() && viewModel.isLoading.value != true
        binding.layoutEmptyHome.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            if (allReports.isNotEmpty() && !showArchived && archivedCount > 0 && query.isBlank()) {
                binding.tvEmptyTitle.text = "Semua pengaduan ada di Arsip"
                binding.tvEmptySubtitle.text = "Aktifkan switch \"Tampilkan Arsip\" di atas untuk melihat pengaduan selesai."
            } else if (query.isNotBlank() || statusFilter != null) {
                binding.tvEmptyTitle.text = "Tidak ada pengaduan yang cocok"
                binding.tvEmptySubtitle.text = "Coba ubah kata kunci pencarian atau filter status."
            } else {
                binding.tvEmptyTitle.text = "Belum ada pengaduan"
                binding.tvEmptySubtitle.text = "Tekan tombol + di kanan bawah untuk membuat pengaduan infrastruktur pertama."
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
