package com.lapor.lokal.ui.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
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
import coil.load
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentCreateReportBinding
import com.lapor.lokal.model.ReportCategory
import com.lapor.lokal.model.SubmitReportResult
import com.lapor.lokal.util.MapHelpers
import com.lapor.lokal.util.copyImageToAppStorage
import com.lapor.lokal.util.createCameraPhotoUri
import com.lapor.lokal.util.extractGpsFromPhoto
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
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

/**
 * Halaman Buat Pengaduan:
 * - Foto dari Kamera (FileProvider) & Galeri + otomatis ekstrak GPS EXIF foto.
 * - Lokasi otomatis terpusat pada GPS HP user + pemilih lokasi peta mini & peta penuh.
 * - Penanganan batas frekuensi lokasi sama (429 RATE_LIMITED) dengan tautan laporan terkait.
 */
class CreateReportFragment : Fragment() {

    private var _binding: FragmentCreateReportBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private var localPhotoUri: String? = null
    private var pendingCameraUri: Uri? = null
    private var selectedLat: Double = -6.1754
    private var selectedLng: Double = 106.8272
    private var hasUserPickedLocation = false
    private var hasAutoCenteredGps = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(requireContext(), "Izin kamera ditolak.", Toast.LENGTH_SHORT).show()
        }
    }

    private val cameraCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            onPhotoSelected(uri)
        }
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            onPhotoSelected(uri)
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchAndApplyPhoneGps(forceUpdate = true)
        } else if (!shouldShowLocationRationale(requireContext())) {
            AlertDialog.Builder(requireContext())
                .setTitle("Izin Lokasi Diperlukan")
                .setMessage("Buka Pengaturan aplikasi agar peta laporan otomatis menuju lokasi HP Anda.")
                .setPositiveButton("Buka Pengaturan") { _, _ -> openAppSettings(requireContext()) }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCreateReportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        MapHelpers.configureOsmMap(binding.mapViewPicker, requireContext())
        MapHelpers.enableTouchInScrollView(binding.mapViewPicker)
        MapHelpers.configureOsmMap(binding.mapViewFullPicker, requireContext())

        val hasInitial = arguments?.getBoolean("hasInitialLocation", false) == true
        if (hasInitial) {
            selectedLat = arguments?.getFloat("initialLat", -6.1754f)?.toDouble() ?: -6.1754
            selectedLng = arguments?.getFloat("initialLng", 106.8272f)?.toDouble() ?: 106.8272
            hasUserPickedLocation = true
            binding.tvLocationSource.text = "Sumber: Titik yang dipilih dari Peta"
            updateMapsAndAddress(selectedLat, selectedLng, shouldReverseGeocode = true)
        } else {
            updateMapsAndAddress(selectedLat, selectedLng, shouldReverseGeocode = false)
            if (hasLocationPermission(requireContext())) {
                fetchAndApplyPhoneGps(forceUpdate = false)
            } else {
                binding.tvLocationSource.text = "Ketuk \"Lokasi HP\" untuk memusatkan ke GPS Anda"
            }
        }

        binding.btnPickCamera.setOnClickListener {
            val granted = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                launchCameraCapture()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        binding.btnPickGallery.setOnClickListener {
            galleryLauncher.launch("image/*")
        }

        binding.btnRemovePhoto.setOnClickListener {
            localPhotoUri = null
            binding.layoutPhotoPreview.visibility = View.GONE
            binding.tvExifStatus.visibility = View.GONE
        }

        binding.btnUsePhoneGps.setOnClickListener {
            if (hasLocationPermission(requireContext())) {
                fetchAndApplyPhoneGps(forceUpdate = true)
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        binding.btnUsePhotoGps.setOnClickListener {
            val photo = localPhotoUri
            if (photo.isNullOrBlank()) {
                Toast.makeText(requireContext(), "Pilih atau ambil foto terlebih dahulu.", Toast.LENGTH_SHORT).show()
            } else {
                applyExifGpsFromPhoto(photo, notifyIfMissing = true)
            }
        }

        binding.btnOpenFullPicker.setOnClickListener {
            binding.layoutFullPickerOverlay.visibility = View.VISIBLE
            renderSingleMarker(binding.mapViewFullPicker, selectedLat, selectedLng)
            binding.mapViewFullPicker.controller.setZoom(17.0)
            binding.mapViewFullPicker.controller.setCenter(GeoPoint(selectedLat, selectedLng))
        }

        binding.btnCloseFullPicker.setOnClickListener {
            binding.layoutFullPickerOverlay.visibility = View.GONE
            renderSingleMarker(binding.mapViewPicker, selectedLat, selectedLng)
            binding.mapViewPicker.controller.animateTo(GeoPoint(selectedLat, selectedLng))
        }

        binding.btnFullPickerMyLoc.setOnClickListener {
            if (hasLocationPermission(requireContext())) {
                fetchAndApplyPhoneGps(forceUpdate = true)
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        binding.btnSubmitReport.setOnClickListener {
            handleSubmitReport()
        }
    }

    private fun launchCameraCapture() {
        val uri = createCameraPhotoUri(requireContext())
        pendingCameraUri = uri
        cameraCaptureLauncher.launch(uri)
    }

    private fun onPhotoSelected(rawUri: Uri) {
        val stored = copyImageToAppStorage(requireContext(), rawUri) ?: rawUri.toString()
        localPhotoUri = stored
        binding.layoutPhotoPreview.visibility = View.VISIBLE
        binding.ivPhotoPreview.load(stored) { crossfade(true) }
        binding.ivPhotoPreview.setOnClickListener {
            MapHelpers.showFullScreenPhotoDialog(requireContext(), stored)
        }
        // Coba ekstrak GPS dari rawUri terlebih dulu (lebih utuh metadata EXIF-nya), fallback ke stored
        applyExifGpsFromPhoto(rawUri.toString(), fallbackUri = stored, notifyIfMissing = false)
    }

    private fun applyExifGpsFromPhoto(
        primaryUri: String,
        fallbackUri: String? = null,
        notifyIfMissing: Boolean
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            val ctx = context ?: return@launch
            val coords = extractGpsFromPhoto(ctx, primaryUri)
                ?: fallbackUri?.let { extractGpsFromPhoto(ctx, it) }
            if (_binding == null) return@launch

            if (coords != null) {
                hasUserPickedLocation = true
                binding.tvExifStatus.visibility = View.VISIBLE
                binding.tvExifStatus.text = "GPS foto ditemukan otomatis (${formatCoordinates(coords.first, coords.second)})"
                binding.tvLocationSource.text = "Sumber: Metadata EXIF GPS Foto"
                updateMapsAndAddress(coords.first, coords.second, shouldReverseGeocode = true)
            } else if (notifyIfMissing) {
                Toast.makeText(
                    ctx,
                    "Foto ini tidak memiliki data lokasi GPS (EXIF).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun fetchAndApplyPhoneGps(forceUpdate: Boolean) {
        val ctx = requireContext()
        binding.tvLocationSource.text = "Mengambil lokasi GPS HP..."
        val cached = getLastKnownLocation(ctx)
        if (cached != null && (forceUpdate || !hasUserPickedLocation)) {
            hasAutoCenteredGps = true
            binding.tvLocationSource.text = "Sumber: GPS HP Anda"
            updateMapsAndAddress(cached.first, cached.second, shouldReverseGeocode = true)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val fresh = fetchCurrentLocation(ctx)
            if (_binding == null || fresh == null) return@launch
            if (forceUpdate || !hasUserPickedLocation) {
                hasAutoCenteredGps = true
                binding.tvLocationSource.text = "Sumber: GPS HP Anda (Terkini)"
                updateMapsAndAddress(fresh.first, fresh.second, shouldReverseGeocode = true)
            }
        }
    }

    private fun updateMapsAndAddress(lat: Double, lng: Double, shouldReverseGeocode: Boolean) {
        selectedLat = lat
        selectedLng = lng
        val coordText = "Koordinat: ${formatCoordinates(lat, lng)}"
        binding.tvSelectedCoords.text = coordText
        binding.tvFullPickerCoords.text = "Pin terpilih: ${formatCoordinates(lat, lng)} (ketuk peta untuk memindahkan)"

        renderSingleMarker(binding.mapViewPicker, lat, lng)
        binding.mapViewPicker.controller.setZoom(16.0)
        binding.mapViewPicker.controller.setCenter(GeoPoint(lat, lng))

        if (binding.layoutFullPickerOverlay.visibility == View.VISIBLE) {
            renderSingleMarker(binding.mapViewFullPicker, lat, lng)
            binding.mapViewFullPicker.controller.animateTo(GeoPoint(lat, lng))
        }

        if (shouldReverseGeocode) {
            viewLifecycleOwner.lifecycleScope.launch {
                val ctx = context ?: return@launch
                val addr = reverseGeocodeAddress(ctx, lat, lng)
                if (_binding != null && !addr.isNullOrBlank()) {
                    binding.etReportAddress.setText(addr)
                }
            }
        }
    }

    private fun renderSingleMarker(mapView: MapView, lat: Double, lng: Double) {
        mapView.overlays.clear()
        val tapOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                hasUserPickedLocation = true
                binding.tvLocationSource.text = "Sumber: Dipilih manual di peta"
                updateMapsAndAddress(p.latitude, p.longitude, shouldReverseGeocode = true)
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean = false
        })
        mapView.overlays.add(tapOverlay)

        val marker = Marker(mapView).apply {
            position = GeoPoint(lat, lng)
            title = "Lokasi Pengaduan"
            icon = MapHelpers.createColoredPinDrawable(requireContext(), 0xFFC62828.toInt())
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView.overlays.add(marker)
        mapView.invalidate()
    }

    private fun selectedCategory(): ReportCategory = when (binding.chipGroupCategory.checkedChipId) {
        R.id.chipCatLampu -> ReportCategory.LAMPU_JALAN
        R.id.chipCatDrainase -> ReportCategory.DRAINASE
        R.id.chipCatTrotoar -> ReportCategory.TROTOAR_JEMBATAN
        R.id.chipCatFasilitas -> ReportCategory.FASILITAS_UMUM
        else -> ReportCategory.JALAN_RUSAK
    }

    private fun handleSubmitReport() {
        val title = binding.etReportTitle.text?.toString()?.trim().orEmpty()
        val desc = binding.etReportDesc.text?.toString()?.trim().orEmpty()
        val address = binding.etReportAddress.text?.toString()?.trim()
            .orEmpty()
            .ifBlank { formatCoordinates(selectedLat, selectedLng) }

        if (title.length < 4) {
            showError("Judul pengaduan minimal 4 karakter.")
            return
        }
        if (desc.length < 8) {
            showError("Deskripsi kerusakan minimal 8 karakter.")
            return
        }

        binding.tvCreateError.visibility = View.GONE
        binding.btnSubmitReport.isEnabled = false
        binding.pbSubmitReport.visibility = View.VISIBLE

        viewModel.submitReport(
            title = title,
            description = desc,
            category = selectedCategory(),
            localPhotoUri = localPhotoUri,
            latitude = selectedLat,
            longitude = selectedLng,
            address = address
        ) { result ->
            if (_binding == null) return@submitReport
            binding.btnSubmitReport.isEnabled = true
            binding.pbSubmitReport.visibility = View.GONE

            when (result) {
                is SubmitReportResult.Success -> {
                    Toast.makeText(requireContext(), "Pengaduan berhasil dikirim!", Toast.LENGTH_SHORT).show()
                    findNavController().popBackStack()
                }
                is SubmitReportResult.RateLimited -> {
                    AlertDialog.Builder(requireContext())
                        .setTitle("Batas Frekuensi Lokasi Sama")
                        .setMessage(
                            "Sudah ada pengaduan aktif \"${result.existingReport.title}\" dalam radius " +
                                "${result.distanceMeters} meter (jeda ${result.cooldownHours} jam).\n\n" +
                                "Anda dapat menambahkan dukungan atau bukti foto pada laporan tersebut."
                        )
                        .setPositiveButton("Buka Laporan Tersebut") { _, _ ->
                            if (result.existingReport.id.isNotBlank()) {
                                findNavController().navigate(
                                    R.id.action_global_to_report_detail,
                                    bundleOf("reportId" to result.existingReport.id)
                                )
                            }
                        }
                        .setNegativeButton("Tutup", null)
                        .show()
                }
                is SubmitReportResult.Error -> {
                    showError(result.message)
                }
            }
        }
    }

    private fun showError(msg: String) {
        binding.tvCreateError.text = msg
        binding.tvCreateError.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        binding.mapViewPicker.onResume()
        binding.mapViewFullPicker.onResume()
        if (!hasUserPickedLocation && !hasAutoCenteredGps && hasLocationPermission(requireContext())) {
            fetchAndApplyPhoneGps(forceUpdate = false)
        }
    }

    override fun onPause() {
        super.onPause()
        binding.mapViewPicker.onPause()
        binding.mapViewFullPicker.onPause()
    }

    override fun onDestroyView() {
        binding.mapViewPicker.onDetach()
        binding.mapViewFullPicker.onDetach()
        super.onDestroyView()
        _binding = null
    }
}
