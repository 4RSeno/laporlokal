package com.lapor.lokal.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Menghitung jarak antara dua titik koordinat (meter) menggunakan rumus Haversine.
 */
fun calculateDistanceMeters(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double
): Double {
    val earthRadiusMeters = 6371000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return earthRadiusMeters * c
}

fun formatTimestamp(millis: Long): String {
    val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))
    return formatter.format(Date(millis))
}

fun formatCoordinates(lat: Double, lng: Double): String {
    return String.format(Locale.US, "%.5f, %.5f", lat, lng)
}

fun createCameraPhotoUri(context: Context): Uri {
    val photoDir = File(context.cacheDir, "photos").apply { mkdirs() }
    val photoFile = File(photoDir, "cam_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        photoFile
    )
}

fun copyImageToAppStorage(context: Context, sourceUri: Uri): String? {
    return try {
        val photoDir = File(context.filesDir, "photos").apply { mkdirs() }
        val destFile = File(photoDir, "img_${System.currentTimeMillis()}.jpg")
        val readableUri = resolveOriginalPhotoUri(context, sourceUri)
        context.contentResolver.openInputStream(readableUri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
        Uri.fromFile(destFile).toString()
    } catch (_: Exception) {
        sourceUri.toString()
    }
}

private fun resolveOriginalPhotoUri(context: Context, uri: Uri): Uri {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
        val hasMediaLoc = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_MEDIA_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMediaLoc) {
            return try {
                MediaStore.setRequireOriginal(uri)
            } catch (_: Exception) {
                uri
            }
        }
    }
    return uri
}

/**
 * Mengekstrak koordinat GPS dari metadata EXIF foto (kamera maupun galeri).
 */
suspend fun extractGpsFromPhoto(context: Context, uriString: String): Pair<Double, Double>? =
    withContext(Dispatchers.IO) {
        try {
            val rawUri = Uri.parse(uriString)
            val uri = resolveOriginalPhotoUri(context, rawUri)
            val stream = context.contentResolver.openInputStream(uri)
                ?: context.contentResolver.openInputStream(rawUri)
                ?: return@withContext null

            stream.use { input ->
                val exif = ExifInterface(input)
                val latLong = exif.latLong
                if (latLong != null && latLong.size >= 2) {
                    val lat = latLong[0]
                    val lng = latLong[1]
                    if (lat != 0.0 || lng != 0.0) {
                        return@withContext lat to lng
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

/**
 * Mengecilkan resolusi (maks 1280px) & mengompresi foto ke JPEG ~82% sebelum upload.
 */
fun compressImageForUpload(context: Context, uri: Uri, maxEdgePx: Int = 1280): ByteArray? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }

        var sampleSize = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / sampleSize > maxEdgePx * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val scale = minOf(1f, maxEdgePx.toFloat() / max(decoded.width, decoded.height).toFloat())
        val finalBitmap = if (scale < 1f) {
            val targetW = max(1, (decoded.width * scale).toInt())
            val targetH = max(1, (decoded.height * scale).toInt())
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        finalBitmap.recycle()
        out.toByteArray()
    } catch (_: Exception) {
        try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }
}

fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

fun shouldShowLocationRationale(context: Context): Boolean {
    val activity = findActivity(context) ?: return false
    return ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION) ||
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_COARSE_LOCATION)
}

fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

@SuppressLint("MissingPermission")
fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
    if (!hasLocationPermission(context)) return null
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return null

    val providers = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER
    )

    var bestLocation: Location? = null
    for (provider in providers) {
        val loc = try {
            locationManager.getLastKnownLocation(provider)
        } catch (_: Exception) {
            null
        }
        if (loc != null && (bestLocation == null || loc.time > bestLocation.time)) {
            bestLocation = loc
        }
    }

    return bestLocation?.let { it.latitude to it.longitude }
}

/**
 * Mengambil lokasi HP terkini secara aktif dari GPS dan Network sekaligus (siapa cepat dia dapat),
 * dengan fallback otomatis ke lastKnownLocation agar map selalu terpusat pada lokasi HP user.
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
suspend fun fetchCurrentLocation(context: Context): Pair<Double, Double>? {
    if (!hasLocationPermission(context)) return null
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return null

    val enabledProviders = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER
    ).filter { provider ->
        try {
            locationManager.isProviderEnabled(provider)
        } catch (_: Exception) {
            false
        }
    }

    if (enabledProviders.isNotEmpty()) {
        val fresh = withTimeoutOrNull(6000L) {
            suspendCancellableCoroutine<Pair<Double, Double>?> { cont ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val signals = mutableListOf<CancellationSignal>()
                    val executor = ContextCompat.getMainExecutor(context)
                    cont.invokeOnCancellation {
                        signals.forEach { it.cancel() }
                    }
                    enabledProviders.forEach { provider ->
                        val signal = CancellationSignal()
                        signals.add(signal)
                        try {
                            locationManager.getCurrentLocation(provider, signal, executor) { loc ->
                                if (loc != null && cont.isActive) {
                                    signals.forEach { it.cancel() }
                                    cont.resume(loc.latitude to loc.longitude)
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                } else {
                    val listeners = mutableListOf<LocationListener>()
                    cont.invokeOnCancellation {
                        listeners.forEach {
                            try {
                                locationManager.removeUpdates(it)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    enabledProviders.forEach { provider ->
                        val listener = object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                listeners.forEach {
                                    try {
                                        locationManager.removeUpdates(it)
                                    } catch (_: Exception) {
                                    }
                                }
                                if (cont.isActive) {
                                    cont.resume(location.latitude to location.longitude)
                                }
                            }

                            override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) = Unit
                            override fun onProviderEnabled(p: String) = Unit
                            override fun onProviderDisabled(p: String) = Unit
                        }
                        listeners.add(listener)
                        try {
                            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
        if (fresh != null) return fresh
    }

    return getLastKnownLocation(context)
}

/**
 * Mengubah koordinat lat/lng menjadi alamat singkat yang mudah dibaca (reverse geocoding).
 */
@Suppress("DEPRECATION")
suspend fun reverseGeocodeAddress(context: Context, lat: Double, lng: Double): String? =
    withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(context, Locale("id", "ID"))
            val results = geocoder.getFromLocation(lat, lng, 1)
            val addr = results?.firstOrNull() ?: return@withContext null
            val line = addr.getAddressLine(0)
            if (!line.isNullOrBlank()) {
                line
            } else {
                listOfNotNull(addr.thoroughfare, addr.subLocality, addr.locality)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
