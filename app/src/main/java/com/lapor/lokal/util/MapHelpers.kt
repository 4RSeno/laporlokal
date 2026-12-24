package com.lapor.lokal.util

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import coil.load
import com.lapor.lokal.R
import com.lapor.lokal.model.ReportStatus
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.MapView
import java.io.File

/**
 * Helper terpusat untuk OpenStreetMap (osmdroid), badge status, dan pratinjau foto penuh.
 */
object MapHelpers {

    fun configureOsmMap(mapView: MapView, context: Context) {
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = context.packageName
        cfg.osmdroidBasePath = File(context.cacheDir, "osmdroid")
        cfg.osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
    }

    /**
     * Mencegah NestedScrollView / ScrollView mencuri sentuhan saat user menggeser peta mini.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun enableTouchInScrollView(mapView: MapView) {
        mapView.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
    }

    fun statusColorInt(status: ReportStatus): Int = when (status) {
        ReportStatus.MENUNGGU -> 0xFFE65100.toInt()
        ReportStatus.DIPROSES -> 0xFF1565C0.toInt()
        ReportStatus.SELESAI -> 0xFF2E7D32.toInt()
    }

    fun createColoredPinDrawable(context: Context, colorInt: Int): Drawable {
        val density = context.resources.displayMetrics.density
        val width = (32 * density).toInt()
        val height = (42 * density).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = width / 2f
        val radius = width * 0.38f
        val cy = radius + 3 * density

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * density
        }

        // Bentuk pin tetesan air
        val path = Path().apply {
            moveTo(cx, height - 2 * density)
            lineTo(cx - radius * 0.78f, cy + radius * 0.45f)
            lineTo(cx + radius * 0.78f, cy + radius * 0.45f)
            close()
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, strokePaint)

        // Titik putih tengah
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius * 0.36f, centerPaint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun createUserLocationDot(context: Context): Drawable {
        val density = context.resources.displayMetrics.density
        val size = (28 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x441565C0
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1976D2.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cx, cx, haloPaint)
        canvas.drawCircle(cx, cx, cx * 0.56f, borderPaint)
        canvas.drawCircle(cx, cx, cx * 0.40f, corePaint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun applyStatusBadge(textView: TextView, status: ReportStatus) {
        val ctx = textView.context
        val (bgRes, textRes) = when (status) {
            ReportStatus.MENUNGGU -> R.color.status_pending_bg to R.color.status_pending_text
            ReportStatus.DIPROSES -> R.color.status_process_bg to R.color.status_process_text
            ReportStatus.SELESAI -> R.color.status_done_bg to R.color.status_done_text
        }
        textView.text = status.label
        textView.setTextColor(ContextCompat.getColor(ctx, textRes))
        val bg = GradientDrawable().apply {
            cornerRadius = 16f * ctx.resources.displayMetrics.density
            setColor(ContextCompat.getColor(ctx, bgRes))
        }
        textView.background = bg
    }

    fun applyPillBackground(textView: TextView, bgColorRes: Int, textColorRes: Int) {
        val ctx = textView.context
        textView.setTextColor(ContextCompat.getColor(ctx, textColorRes))
        val bg = GradientDrawable().apply {
            cornerRadius = 16f * ctx.resources.displayMetrics.density
            setColor(ContextCompat.getColor(ctx, bgColorRes))
        }
        textView.background = bg
    }

    fun showFullScreenPhotoDialog(context: Context, photoUrl: String) {
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val imageView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            load(photoUrl) {
                crossfade(true)
            }
            setOnClickListener { dialog.dismiss() }
        }

        val density = context.resources.displayMetrics.density
        val closeBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x99000000.toInt())
            }
            val size = (44 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply {
                topMargin = (20 * density).toInt()
                marginEnd = (16 * density).toInt()
            }
            contentDescription = "Tutup pratinjau foto"
            setOnClickListener { dialog.dismiss() }
        }

        root.addView(imageView)
        root.addView(closeBtn)
        dialog.setContentView(root)
        dialog.show()
    }
}
