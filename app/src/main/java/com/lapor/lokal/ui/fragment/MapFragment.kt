package com.lapor.lokal.ui.fragment

import android.Manifest
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.button.MaterialButton
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentMapBinding
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.ui.adapter.CommentListAdapter
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.util.fetchCurrentLocation
import com.lapor.lokal.util.formatCoordinates
import com.lapor.lokal.util.getLastKnownLocation
import com.lapor.lokal.util.hasLocationPermission
import com.lapor.lokal.util.openAppSettings
import com.lapor.lokal.util.reverseGeocodeAddress
import com.lapor.lokal.util.shouldShowLocationRationale
import com.lapor.lokal.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

/**
 * Halaman Peta Interaktif OpenStreetMap:
 * - Otomatis terpusat pada lokasi HP user (dengan perbaikan izin Android 16 + onResume recheck).
 * - Mode Fullscreen toggle, switch Arsip, hitungan status Menunggu/Diproses/Selesai.
 * - Like/Dislike & komentar langsung per lokasi pin, serta ketuk peta kosong untuk "Lapor di Sini".
 */
class MapFragment : Fragment() {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var inlineCommentAdapter: CommentListAdapter

    private var selectedPinReportId: String? = null
    private var showInlineComments = false
    private var userLocation: GeoPoint? = null
    private var hasCenteredOnUser = false
    private var tapLocation: GeoPoint? = null
    private var tapMarker: Marker? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        updatePermissionBanner()
        if (granted) {
            centerOnUserLocation(forceAnimate = true)
        } else if (!shouldShowLocationRationale(requireContext())) {
            showSettingsPromptDialog()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        MapHelpers.configureOsmMap(binding.mapViewMain, requireContext())
        binding.mapViewMain.controller.setZoom(15.0)
        // Fallback sementara sebelum GPS masuk (Monas Jakarta)
        binding.mapViewMain.controller.setCenter(GeoPoint(-6.1754, 106.8272))

        inlineCommentAdapter = CommentListAdapter(
            onPhotoClick = { url -> MapHelpers.showFullScreenPhotoDialog(requireContext(), url) },
            onDeleteClick = { comment ->
                val repId = selectedPinReportId ?: return@CommentListAdapter
                AlertDialog.Builder(requireContext())
                    .setTitle("Hapus Komentar")
                    .setMessage("Hapus komentar dari ${comment.authorName}?")
                    .setPositiveButton("Hapus") { _, _ ->
                        viewModel.deleteComment(repId, comment.id) { err ->
                            if (err != null && context != null) {
                                Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        )

        binding.rvPinComments.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = inlineCommentAdapter
        }

        binding.switchMapArchive.isChecked = viewModel.mapShowArchived.value == true
        binding.switchMapArchive.setOnCheckedChangeListener { _, isChecked ->
            viewModel.mapShowArchived.value = isChecked
        }

        binding.tvMapPermissionWarning.setOnClickListener {
            requestOrOpenLocationSettings()
        }

        binding.btnMapMyLocation.setOnClickListener {
            if (hasLocationPermission(requireContext())) {
                centerOnUserLocation(forceAnimate = true)
            } else {
                requestOrOpenLocationSettings()
            }
        }

        binding.btnMapFullscreen.setOnClickListener {
            val next = viewModel.isMapFullScreen.value != true
            viewModel.setMapFullScreen(next)
        }

        binding.btnClosePinCard.setOnClickListener {
            clearSelectedPin()
        }

        binding.btnCloseTapCard.setOnClickListener {
            clearTapToReport()
        }

        binding.btnPinCommentsToggle.setOnClickListener {
            showInlineComments = !showInlineComments
            binding.layoutPinComments.visibility = if (showInlineComments) View.VISIBLE else View.GONE
            val repId = selectedPinReportId
            if (showInlineComments && repId != null) {
                viewModel.loadReportDetail(repId)
            }
        }

        binding.btnPinSendComment.setOnClickListener {
            val repId = selectedPinReportId ?: return@setOnClickListener
            val text = binding.etPinQuickComment.text?.toString()?.trim().orEmpty()
            if (text.isBlank()) return@setOnClickListener
            binding.btnPinSendComment.isEnabled = false
            viewModel.addComment(repId, text, null) { err ->
                if (_binding == null) return@addComment
                binding.btnPinSendComment.isEnabled = true
                if (err == null) {
                    binding.etPinQuickComment.setText("")
                } else {
                    Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnConfirmTapReport.setOnClickListener {
            val point = tapLocation ?: return@setOnClickListener
            viewModel.setMapFullScreen(false)
            findNavController().navigate(
                R.id.action_global_to_create_report,
                bundleOf(
                    "initialLat" to point.latitude.toFloat(),
                    "initialLng" to point.longitude.toFloat(),
                    "hasInitialLocation" to true
                )
            )
        }

        observeState()
        updatePermissionBanner()
        if (hasLocationPermission(requireContext())) {
            centerOnUserLocation(forceAnimate = false)
        }
    }

    private fun observeState() {
        viewModel.reports.observe(viewLifecycleOwner) {
            renderMapAndPins()
            refreshSelectedPinCard()
        }
        viewModel.mapShowArchived.observe(viewLifecycleOwner) {
            renderMapAndPins()
        }
        viewModel.selectedReport.observe(viewLifecycleOwner) { detail ->
            if (detail != null && detail.id == selectedPinReportId) {
                bindSelectedPinData(detail)
            }
        }
        viewModel.currentUser.observe(viewLifecycleOwner) { user ->
            inlineCommentAdapter.showAdminDelete = user?.role == UserRole.ADMIN
        }
        viewModel.isMapFullScreen.observe(viewLifecycleOwner) { full ->
            binding.btnMapFullscreen.setImageResource(
                if (full) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen
            )
        }
    }

    private fun visibleReports(): List<Report> {
        val all = viewModel.reports.value ?: emptyList()
        val showArchived = viewModel.mapShowArchived.value == true
        return all.filter { if (showArchived) true else !it.isArchived }
    }

    private fun renderMapAndPins() {
        val reports = visibleReports()
        val pendingCount = reports.count { it.status == ReportStatus.MENUNGGU }
        val processCount = reports.count { it.status == ReportStatus.DIPROSES }
        val doneCount = reports.count { it.status == ReportStatus.SELESAI }

        binding.tvMapCount.text = "${reports.size} Pengaduan di Peta"
        binding.tvLegendPending.text = "Menunggu ($pendingCount)"
        binding.tvLegendProcess.text = "Diproses ($processCount)"
        binding.tvLegendDone.text = "Selesai ($doneCount)"

        val map = binding.mapViewMain
        map.overlays.clear()

        // Tap overlay untuk memilih lokasi baru ("Lapor di Sini")
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                onMapEmptyTapped(p)
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })
        map.overlays.add(eventsOverlay)

        // Pin biru lokasi HP pengguna
        userLocation?.let { loc ->
            val userMarker = Marker(map).apply {
                position = loc
                title = "Lokasi Saya"
                icon = MapHelpers.createUserLocationDot(requireContext())
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            }
            map.overlays.add(userMarker)
        }

        // Pin laporan berwarna sesuai status
        reports.forEach { report ->
            val marker = Marker(map).apply {
                position = GeoPoint(report.latitude, report.longitude)
                title = report.title
                icon = MapHelpers.createColoredPinDrawable(
                    requireContext(),
                    MapHelpers.statusColorInt(report.status)
                )
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { _, _ ->
                    selectPinReport(report)
                    true
                }
            }
            map.overlays.add(marker)
        }

        // Pin sementara jika user baru mengetuk peta kosong
        tapLocation?.let { p ->
            val marker = Marker(map).apply {
                position = p
                title = "Lokasi Laporan Baru"
                icon = MapHelpers.createColoredPinDrawable(requireContext(), 0xFFC62828.toInt())
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            tapMarker = marker
            map.overlays.add(marker)
        }

        map.invalidate()
    }

    private fun selectPinReport(report: Report) {
        clearTapToReport()
        selectedPinReportId = report.id
        showInlineComments = false
        binding.layoutPinComments.visibility = View.GONE
        binding.cardMapHint.visibility = View.GONE
        binding.cardSelectedPin.visibility = View.VISIBLE
        bindSelectedPinData(report)
        viewModel.loadReportDetail(report.id)
        binding.mapViewMain.controller.animateTo(GeoPoint(report.latitude, report.longitude))
    }

    private fun refreshSelectedPinCard() {
        val id = selectedPinReportId ?: return
        val fromList = (viewModel.reports.value ?: emptyList()).find { it.id == id }
        val detail = viewModel.selectedReport.value?.takeIf { it.id == id }
        val report = detail?.copy(
            serverAgreeCount = fromList?.agreeCount ?: detail.agreeCount,
            serverDisagreeCount = fromList?.disagreeCount ?: detail.disagreeCount,
            myVote = fromList?.myVote ?: detail.myVote
        ) ?: fromList
        if (report != null) {
            bindSelectedPinData(report)
        }
    }

    private fun bindSelectedPinData(report: Report) = with(binding) {
        val ctx = requireContext()
        MapHelpers.applyStatusBadge(tvPinStatus, report.status)
        if (report.isArchived) {
            tvPinArchiveBadge.visibility = View.VISIBLE
            MapHelpers.applyPillBackground(tvPinArchiveBadge, R.color.archive_bg, R.color.white)
        } else {
            tvPinArchiveBadge.visibility = View.GONE
        }
        tvPinTitle.text = report.title
        tvPinAddress.text = report.address.ifBlank { formatCoordinates(report.latitude, report.longitude) }
        btnPinLike.text = report.agreeCount.toString()
        btnPinDislike.text = report.disagreeCount.toString()
        btnPinCommentsToggle.text = report.totalCommentCount.toString()

        stylePinVoteButton(
            btnPinLike,
            report.myVote == VoteType.AGREE,
            ContextCompat.getColor(ctx, R.color.primary_blue)
        )
        stylePinVoteButton(
            btnPinDislike,
            report.myVote == VoteType.DISAGREE,
            ContextCompat.getColor(ctx, R.color.danger_red)
        )

        btnPinLike.setOnClickListener { viewModel.voteReport(report.id, VoteType.AGREE) }
        btnPinDislike.setOnClickListener { viewModel.voteReport(report.id, VoteType.DISAGREE) }
        btnPinOpenDetail.setOnClickListener {
            viewModel.setMapFullScreen(false)
            findNavController().navigate(
                R.id.action_global_to_report_detail,
                bundleOf("reportId" to report.id)
            )
        }

        val comments = report.comments
        inlineCommentAdapter.submitList(comments)
        tvPinCommentsEmpty.visibility = if (comments.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun stylePinVoteButton(button: MaterialButton, isActive: Boolean, activeColor: Int) {
        val ctx = requireContext()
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

    private fun clearSelectedPin() {
        selectedPinReportId = null
        showInlineComments = false
        binding.cardSelectedPin.visibility = View.GONE
        binding.layoutPinComments.visibility = View.GONE
        if (tapLocation == null) {
            binding.cardMapHint.visibility = View.VISIBLE
        }
    }

    private fun onMapEmptyTapped(point: GeoPoint) {
        clearSelectedPin()
        tapLocation = point
        binding.cardMapHint.visibility = View.GONE
        binding.cardTapToReport.visibility = View.VISIBLE
        binding.tvTapAddress.text = "Koordinat: ${formatCoordinates(point.latitude, point.longitude)}"
        renderMapAndPins()

        viewLifecycleOwner.lifecycleScope.launch {
            val addr = reverseGeocodeAddress(requireContext(), point.latitude, point.longitude)
            if (_binding != null && tapLocation == point && !addr.isNullOrBlank()) {
                binding.tvTapAddress.text = addr
            }
        }
    }

    private fun clearTapToReport() {
        tapLocation = null
        tapMarker = null
        binding.cardTapToReport.visibility = View.GONE
        if (selectedPinReportId == null) {
            binding.cardMapHint.visibility = View.VISIBLE
        }
        renderMapAndPins()
    }

    private fun updatePermissionBanner() {
        val granted = hasLocationPermission(requireContext())
        binding.tvMapPermissionWarning.visibility = if (granted) View.GONE else View.VISIBLE
    }

    private fun requestOrOpenLocationSettings() {
        if (hasLocationPermission(requireContext())) {
            centerOnUserLocation(forceAnimate = true)
            return
        }
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun showSettingsPromptDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Aktifkan Izin Lokasi")
            .setMessage("Izin lokasi ditolak sebelumnya. Buka Pengaturan aplikasi untuk mengaktifkan GPS agar peta terpusat ke posisi HP Anda.")
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                openAppSettings(requireContext())
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun centerOnUserLocation(forceAnimate: Boolean) {
        val ctx = requireContext()
        val cached = getLastKnownLocation(ctx)
        if (cached != null && (forceAnimate || !hasCenteredOnUser)) {
            val gp = GeoPoint(cached.first, cached.second)
            userLocation = gp
            hasCenteredOnUser = true
            binding.mapViewMain.controller.setZoom(16.0)
            binding.mapViewMain.controller.animateTo(gp)
            renderMapAndPins()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val fresh = fetchCurrentLocation(ctx)
            if (_binding == null || fresh == null) return@launch
            val gp = GeoPoint(fresh.first, fresh.second)
            userLocation = gp
            if (forceAnimate || !hasCenteredOnUser) {
                hasCenteredOnUser = true
                binding.mapViewMain.controller.setZoom(16.0)
                binding.mapViewMain.controller.animateTo(gp)
            }
            renderMapAndPins()
        }
    }

    override fun onResume() {
        super.onResume()
        binding.mapViewMain.onResume()
        updatePermissionBanner()
        if (hasLocationPermission(requireContext()) && !hasCenteredOnUser) {
            centerOnUserLocation(forceAnimate = false)
        }
    }

    override fun onPause() {
        super.onPause()
        binding.mapViewMain.onPause()
    }

    override fun onDestroyView() {
        viewModel.setMapFullScreen(false)
        binding.mapViewMain.onDetach()
        super.onDestroyView()
        _binding = null
    }
}
