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
import com.lapor.lokal.databinding.FragmentHistoryBinding
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.ui.adapter.ReportListAdapter
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.viewmodel.MainViewModel

/**
 * Halaman Riwayat Pengaduan milik user yang sedang login.
 */
class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var reportAdapter: ReportListAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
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
            onPhotoClick = { url ->
                MapHelpers.showFullScreenPhotoDialog(requireContext(), url)
            }
        )

        binding.rvHistory.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = reportAdapter
        }

        binding.swipeRefreshHistory.setOnRefreshListener {
            viewModel.refreshReports()
        }

        binding.btnCreateFromHistory.setOnClickListener {
            findNavController().navigate(R.id.action_global_to_create_report)
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.swipeRefreshHistory.isRefreshing = loading
        }

        viewModel.reports.observe(viewLifecycleOwner) { renderHistory() }
        viewModel.currentUser.observe(viewLifecycleOwner) { renderHistory() }
    }

    private fun renderHistory() {
        val userId = viewModel.currentUser.value?.id.orEmpty()
        val mine = (viewModel.reports.value ?: emptyList()).filter { it.authorId == userId }
        val doneCount = mine.count { it.status == ReportStatus.SELESAI }
        val activeCount = mine.size - doneCount

        binding.tvHistoryTotal.text = mine.size.toString()
        binding.tvHistoryActive.text = activeCount.toString()
        binding.tvHistoryDone.text = doneCount.toString()

        reportAdapter.submitList(mine)
        binding.layoutEmptyHistory.visibility = if (mine.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
