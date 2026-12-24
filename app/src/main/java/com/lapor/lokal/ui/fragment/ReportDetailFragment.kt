package com.lapor.lokal.ui.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.google.android.material.button.MaterialButton
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentReportDetailBinding
import com.lapor.lokal.model.Report
import com.lapor.lokal.model.ReportStatus
import com.lapor.lokal.model.UserRole
import com.lapor.lokal.model.VoteType
import com.lapor.lokal.ui.adapter.CommentListAdapter
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.util.copyImageToAppStorage
import com.lapor.lokal.util.createCameraPhotoUri
import com.lapor.lokal.util.formatCoordinates
import com.lapor.lokal.util.formatTimestamp
import com.lapor.lokal.viewmodel.MainViewModel
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/**
 * Halaman Detail Pengaduan:
 * - Foto zoom layar penuh, peta mini & peta layar penuh, Like/Dislike.
 * - Hak akses ketat: HANYA pembuat laporan atau Admin yang dapat menyelesaikan & mengarsipkan.
 * - Warga lain dapat mengirim bukti "Laporkan Sudah Diperbaiki" agar pembuat/Admin menerima notifikasi.
 * - Komentar & bukti foto dengan moderasi hapus oleh Admin.
 */
class ReportDetailFragment : Fragment() {

    private enum class PhotoTarget { COMMENT, COMPLETE, SUGGEST_FIX }

    private var _binding: FragmentReportDetailBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var commentAdapter: CommentListAdapter
    private var reportId: String = ""

    private var currentPhotoTarget = PhotoTarget.COMMENT
    private var pendingCameraUri: Uri? = null
    private var commentPhotoUri: String? = null
    private var completePhotoUri: String? = null
    private var suggestFixPhotoUri: String? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            Toast.makeText(requireContext(), "Izin kamera ditolak.", Toast.LENGTH_SHORT).show()
        }
    }

    private val cameraCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            applyPickedPhoto(uri)
        }
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            applyPickedPhoto(uri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        reportId = arguments?.getString("reportId").orEmpty()
        MapHelpers.configureOsmMap(binding.mapViewDetail, requireContext())
        MapHelpers.enableTouchInScrollView(binding.mapViewDetail)
        MapHelpers.configureOsmMap(binding.mapViewDetailFull, requireContext())

        commentAdapter = CommentListAdapter(
            onPhotoClick = { url -> MapHelpers.showFullScreenPhotoDialog(requireContext(), url) },
            onDeleteClick = { comment ->
                AlertDialog.Builder(requireContext())
                    .setTitle("Hapus Komentar")
                    .setMessage("Hapus komentar dari ${comment.authorName}?")
                    .setPositiveButton("Hapus") { _, _ ->
                        viewModel.deleteComment(reportId, comment.id) { err ->
                            if (context != null) {
                                Toast.makeText(
                                    requireContext(),
                                    err ?: "Komentar dihapus.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        )

        binding.rvDetailComments.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = commentAdapter
        }

        setupClickListeners()
        observeState()

        if (reportId.isNotBlank()) {
            viewModel.loadReportDetail(reportId)
        }
    }

    private fun setupClickListeners() = with(binding) {
        btnDetailFullMap.setOnClickListener {
            val report = currentDisplayedReport() ?: return@setOnClickListener
            layoutDetailFullMap.visibility = View.VISIBLE
            renderMarkerOnMap(mapViewDetailFull, report, 17.0)
        }

        btnCloseDetailFullMap.setOnClickListener {
            layoutDetailFullMap.visibility = View.GONE
        }

        btnDetailLike.setOnClickListener {
            if (reportId.isNotBlank()) viewModel.voteReport(reportId, VoteType.AGREE)
        }

        btnDetailDislike.setOnClickListener {
            if (reportId.isNotBlank()) viewModel.voteReport(reportId, VoteType.DISAGREE)
        }

        btnStatusPending.setOnClickListener {
            updateStatus(ReportStatus.MENUNGGU)
        }

        btnStatusProcess.setOnClickListener {
            updateStatus(ReportStatus.DIPROSES)
        }

        // Photo pickers for Completion (Owner/Admin)
        btnCompleteCamera.setOnClickListener { startCameraFor(PhotoTarget.COMPLETE) }
        btnCompleteGallery.setOnClickListener { startGalleryFor(PhotoTarget.COMPLETE) }

        btnCompleteSubmit.setOnClickListener {
            val note = etCompleteNote.text?.toString()?.trim().orEmpty()
            if (note.length < 4) {
                Toast.makeText(requireContext(), "Isi catatan bukti penyelesaian minimal 4 karakter.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnCompleteSubmit.isEnabled = false
            viewModel.completeReport(reportId, note, completePhotoUri) { err ->
                if (_binding == null) return@completeReport
                btnCompleteSubmit.isEnabled = true
                if (err == null) {
                    etCompleteNote.setText("")
                    completePhotoUri = null
                    ivCompletePreview.visibility = View.GONE
                    Toast.makeText(requireContext(), "Pengaduan ditandai selesai & diarsipkan.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnToggleArchive.setOnClickListener {
            val report = currentDisplayedReport() ?: return@setOnClickListener
            val targetArchived = !report.isArchived
            btnToggleArchive.isEnabled = false
            viewModel.setReportArchived(reportId, targetArchived) { err ->
                if (_binding == null) return@setReportArchived
                btnToggleArchive.isEnabled = true
                if (err == null) {
                    val msg = if (targetArchived) "Pengaduan dipindahkan ke Arsip." else "Pengaduan dikeluarkan dari Arsip."
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Photo pickers for Non-Author Suggest Fix
        btnFixCamera.setOnClickListener { startCameraFor(PhotoTarget.SUGGEST_FIX) }
        btnFixGallery.setOnClickListener { startGalleryFor(PhotoTarget.SUGGEST_FIX) }

        btnSubmitSuggestFix.setOnClickListener {
            val note = etSuggestFixNote.text?.toString()?.trim().orEmpty()
            if (note.length < 4) {
                Toast.makeText(requireContext(), "Jelaskan kondisi perbaikan minimal 4 karakter.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnSubmitSuggestFix.isEnabled = false
            viewModel.suggestFix(reportId, note, suggestFixPhotoUri) { err ->
                if (_binding == null) return@suggestFix
                btnSubmitSuggestFix.isEnabled = true
                if (err == null) {
                    etSuggestFixNote.setText("")
                    suggestFixPhotoUri = null
                    ivFixPreview.visibility = View.GONE
                    Toast.makeText(
                        requireContext(),
                        "Laporan perbaikan terkirim ke pembuat laporan & Admin.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Photo pickers for Comments
        btnCommentCamera.setOnClickListener { startCameraFor(PhotoTarget.COMMENT) }
        btnCommentGallery.setOnClickListener { startGalleryFor(PhotoTarget.COMMENT) }

        btnSendComment.setOnClickListener {
            val text = etCommentText.text?.toString()?.trim().orEmpty()
            if (text.isBlank()) {
                Toast.makeText(requireContext(), "Tulis komentar terlebih dahulu.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnSendComment.isEnabled = false
            viewModel.addComment(reportId, text, commentPhotoUri) { err ->
                if (_binding == null) return@addComment
                btnSendComment.isEnabled = true
                if (err == null) {
                    etCommentText.setText("")
                    commentPhotoUri = null
                    ivCommentPhotoPreview.visibility = View.GONE
                    Toast.makeText(requireContext(), "Komentar ditambahkan.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateStatus(status: ReportStatus) {
        viewModel.updateReportStatus(reportId, status) { err ->
            if (context != null) {
                Toast.makeText(
                    requireContext(),
                    err ?: "Status diubah menjadi ${status.label}.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun startCameraFor(target: PhotoTarget) {
        currentPhotoTarget = target
        val granted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startGalleryFor(target: PhotoTarget) {
        currentPhotoTarget = target
        galleryLauncher.launch("image/*")
    }

    private fun launchCamera() {
        val uri = createCameraPhotoUri(requireContext())
        pendingCameraUri = uri
        cameraCaptureLauncher.launch(uri)
    }

    private fun applyPickedPhoto(rawUri: Uri) {
        val stored = copyImageToAppStorage(requireContext(), rawUri) ?: rawUri.toString()
        when (currentPhotoTarget) {
            PhotoTarget.COMMENT -> {
                commentPhotoUri = stored
                binding.ivCommentPhotoPreview.visibility = View.VISIBLE
                binding.ivCommentPhotoPreview.load(stored) { crossfade(true) }
            }
            PhotoTarget.COMPLETE -> {
                completePhotoUri = stored
                binding.ivCompletePreview.visibility = View.VISIBLE
                binding.ivCompletePreview.load(stored) { crossfade(true) }
            }
            PhotoTarget.SUGGEST_FIX -> {
                suggestFixPhotoUri = stored
                binding.ivFixPreview.visibility = View.VISIBLE
                binding.ivFixPreview.load(stored) { crossfade(true) }
            }
        }
    }

    private fun observeState() {
        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.pbDetailLoading.visibility =
                if (loading && currentDisplayedReport() == null) View.VISIBLE else View.GONE
        }

        viewModel.selectedReport.observe(viewLifecycleOwner) { detail ->
            if (detail != null && detail.id == reportId) {
                bindReport(detail)
            }
        }

        viewModel.reports.observe(viewLifecycleOwner) { list ->
            val fromRoom = list.find { it.id == reportId }
            if (fromRoom != null && viewModel.selectedReport.value?.id != reportId) {
                bindReport(fromRoom)
            }
        }

        viewModel.currentUser.observe(viewLifecycleOwner) { user ->
            commentAdapter.showAdminDelete = user?.role == UserRole.ADMIN
            currentDisplayedReport()?.let { bindReport(it) }
        }
    }

    private fun currentDisplayedReport(): Report? {
        val detail = viewModel.selectedReport.value?.takeIf { it.id == reportId }
        if (detail != null) return detail
        return viewModel.reports.value?.find { it.id == reportId }
    }

    private fun bindReport(report: Report) = with(binding) {
        val ctx = requireContext()
        val currentUser = viewModel.currentUser.value
        val isAdmin = currentUser?.role == UserRole.ADMIN
        val isOwnerOrAdmin = currentUser != null && (currentUser.id == report.authorId || isAdmin)

        tvDetailCategory.text = report.category.label
        MapHelpers.applyStatusBadge(tvDetailStatus, report.status)
        if (report.isArchived) {
            tvDetailArchiveBadge.visibility = View.VISIBLE
            MapHelpers.applyPillBackground(tvDetailArchiveBadge, R.color.archive_bg, R.color.white)
        } else {
            tvDetailArchiveBadge.visibility = View.GONE
        }

        tvDetailTitle.text = report.title
        tvDetailMeta.text = "Oleh ${report.authorName} • ${formatTimestamp(report.createdAtMillis)}"
        tvDetailDesc.text = report.description
        tvDetailAddress.text = "${report.address.ifBlank { "-" }}\nKoordinat: ${formatCoordinates(report.latitude, report.longitude)}"

        val photo = report.photoUri
        if (!photo.isNullOrBlank()) {
            ivDetailPhoto.visibility = View.VISIBLE
            ivDetailPhoto.load(photo) { crossfade(true) }
            ivDetailPhoto.setOnClickListener { MapHelpers.showFullScreenPhotoDialog(ctx, photo) }
        } else {
            ivDetailPhoto.visibility = View.GONE
        }

        renderMarkerOnMap(mapViewDetail, report, 16.0)

        btnDetailLike.text = "Setuju (${report.agreeCount})"
        btnDetailDislike.text = "Tidak (${report.disagreeCount})"
        styleVoteButton(btnDetailLike, report.myVote == VoteType.AGREE, ContextCompat.getColor(ctx, R.color.primary_blue))
        styleVoteButton(btnDetailDislike, report.myVote == VoteType.DISAGREE, ContextCompat.getColor(ctx, R.color.danger_red))

        // Admin status section
        cardAdminStatus.visibility = if (isAdmin) View.VISIBLE else View.GONE

        // Completion proof display
        val proof = report.completionProof
        if (proof != null) {
            cardCompletionProof.visibility = View.VISIBLE
            tvProofMeta.text = "Diselesaikan oleh ${proof.completedByName} • ${formatTimestamp(proof.completedAtMillis)}"
            tvProofNote.text = proof.note
            if (!proof.photoUri.isNullOrBlank()) {
                ivProofPhoto.visibility = View.VISIBLE
                ivProofPhoto.load(proof.photoUri) { crossfade(true) }
                ivProofPhoto.setOnClickListener { MapHelpers.showFullScreenPhotoDialog(ctx, proof.photoUri) }
            } else {
                ivProofPhoto.visibility = View.GONE
            }
        } else {
            cardCompletionProof.visibility = View.GONE
        }

        // Hak akses ketat: HANYA pembuat post atau Admin yang bisa menyelesaikan & mengarsipkan
        if (isOwnerOrAdmin) {
            cardOwnerActions.visibility = View.VISIBLE
            layoutCompleteForm.visibility = if (report.status != ReportStatus.SELESAI) View.VISIBLE else View.GONE
            btnToggleArchive.text = if (report.isArchived) "Keluarkan dari Arsip" else "Arsipkan Pengaduan"
            cardSuggestFix.visibility = View.GONE
        } else {
            cardOwnerActions.visibility = View.GONE
            cardSuggestFix.visibility = if (report.status != ReportStatus.SELESAI) View.VISIBLE else View.GONE
        }

        // Comments list
        val comments = report.comments
        tvCommentsHeader.text = "Komentar & Bukti Tambahan (${comments.size})"
        commentAdapter.showAdminDelete = isAdmin
        commentAdapter.submitList(comments)
        tvCommentsEmpty.visibility = if (comments.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun renderMarkerOnMap(mapView: MapView, report: Report, zoom: Double) {
        val point = GeoPoint(report.latitude, report.longitude)
        mapView.overlays.clear()
        val marker = Marker(mapView).apply {
            position = point
            title = report.title
            icon = MapHelpers.createColoredPinDrawable(
                requireContext(),
                MapHelpers.statusColorInt(report.status)
            )
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView.overlays.add(marker)
        mapView.controller.setZoom(zoom)
        mapView.controller.setCenter(point)
        mapView.invalidate()
    }

    private fun styleVoteButton(button: MaterialButton, isActive: Boolean, activeColor: Int) {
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

    override fun onResume() {
        super.onResume()
        binding.mapViewDetail.onResume()
        binding.mapViewDetailFull.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.mapViewDetail.onPause()
        binding.mapViewDetailFull.onPause()
    }

    override fun onDestroyView() {
        binding.mapViewDetail.onDetach()
        binding.mapViewDetailFull.onDetach()
        super.onDestroyView()
        _binding = null
    }
}
