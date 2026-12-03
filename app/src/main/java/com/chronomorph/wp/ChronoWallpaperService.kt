package com.chronomorph.wp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Movie
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import org.json.JSONArray
import kotlin.math.max

/** Renders the selected local media playlist to Android's wallpaper surface. */
class ChronoWallpaperService : WallpaperService() {
    companion object { const val PREFS = "chrono_morph_settings" }
    override fun onCreateEngine(): Engine = ChronoEngine()

    inner class ChronoEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private var playlist = emptyList<String>()
        private var index = 0
        private var visible = false
        private var movie: Movie? = null
        private var player: MediaPlayer? = null
        private var started = 0L
        private val tick = object : Runnable {
            override fun run() {
                if (!visible) return
                readPlaylist(); advanceIfDue(); drawFrame(); handler.postDelayed(this, 50)
            }
        }

        override fun onCreate(holder: SurfaceHolder) { super.onCreate(holder); readPlaylist(); handler.post(tick) }
        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            if (isVisible) { readPlaylist(); drawFrame(); handler.removeCallbacks(tick); handler.post(tick) }
            else handler.removeCallbacks(tick)
        }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height); drawFrame()
        }
        override fun onDestroy() { handler.removeCallbacks(tick); stopPlayer(); movie = null; super.onDestroy() }

        private fun readPlaylist() {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val array = runCatching { JSONArray(prefs.getString("playlist", "[]") ?: "[]") }.getOrNull() ?: return
            val fresh = (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
            if (fresh != playlist) {
                playlist = fresh; index = 0; started = System.currentTimeMillis(); activateCurrent()
            }
        }
        private fun intervalMillis(): Long {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val value = prefs.getLong("interval", 30).coerceAtLeast(1)
            val multiplier = when (prefs.getInt("unit", 0)) {
                1 -> 3_600_000L; 2 -> 86_400_000L; 3 -> 604_800_000L; else -> 1_000L
            }
            return if (value > Long.MAX_VALUE / multiplier) Long.MAX_VALUE else value * multiplier
        }
        private fun advanceIfDue() {
            if (playlist.size < 2 || System.currentTimeMillis() - started < intervalMillis()) return
            index = (index + 1) % playlist.size; started = System.currentTimeMillis(); activateCurrent()
        }
        private fun activateCurrent() {
            if (playlist.isEmpty()) { movie = null; stopPlayer(); return }
            movie = null; stopPlayer()
            val uri = Uri.parse(playlist[index])
            if (contentResolver.getType(uri)?.startsWith("video/", ignoreCase = true) == true) {
                runCatching {
                    val mediaPlayer = MediaPlayer()
                    mediaPlayer.setDataSource(this@ChronoWallpaperService, uri)
                    mediaPlayer.setSurface(surfaceHolder.surface); mediaPlayer.isLooping = true
                    mediaPlayer.setVolume(0f, 0f)
                    mediaPlayer.setOnPreparedListener { if (visible && player === it) it.start() }
                    mediaPlayer.setOnErrorListener { mp, _, _ -> mp.release(); if (player === mp) player = null; true }
                    player = mediaPlayer; mediaPlayer.prepareAsync()
                }
            } else {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes(); movie = Movie.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
                drawFrame()
            }
        }
        private fun stopPlayer() { runCatching { player?.setSurface(null); player?.release() }; player = null }
        private fun drawFrame() {
            if (!visible || player?.isPlaying == true) return
            val canvas = runCatching { surfaceHolder.lockCanvas() }.getOrNull() ?: return
            try { render(canvas) } finally { runCatching { surfaceHolder.unlockCanvasAndPost(canvas) } }
        }
        private fun render(canvas: Canvas) {
            val width = canvas.width.toFloat(); val height = canvas.height.toFloat()
            canvas.drawColor(Color.rgb(16, 16, 25))
            if (playlist.isEmpty()) return
            val uri = Uri.parse(playlist[index])
            val bitmap = if (movie == null) runCatching {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull() else null

            if (bitmap != null) {
                val scale = max(width / bitmap.width, height / bitmap.height)
                val destWidth = bitmap.width * scale; val destHeight = bitmap.height * scale
                val destination = RectF((width - destWidth) / 2f, (height - destHeight) / 2f,
                    (width + destWidth) / 2f, (height + destHeight) / 2f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter() }
                canvas.drawBitmap(bitmap, null, destination, paint)
                bitmap.recycle()
            }
            movie?.let { gif ->
                if (gif.width() > 0 && gif.height() > 0) {
                    val scale = max(width / gif.width(), height / gif.height())
                    gif.setTime((System.currentTimeMillis() % max(1, gif.duration())).toInt())
                    canvas.save(); canvas.scale(scale, scale)
                    gif.draw(canvas, (width - gif.width() * scale) / (2f * scale), (height - gif.height() * scale) / (2f * scale),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter() })
                    canvas.restore()
                }
            }
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val overlayAlpha = prefs.getInt("overlay", 0).coerceIn(0, 100) * 95 / 100
            if (overlayAlpha > 0) canvas.drawColor(Color.argb(overlayAlpha, 35, 22, 75))
            if (prefs.getBoolean("glitch_enabled", false)) {
                GlitchEffect.draw(canvas, width, height, prefs.getInt("glitch_intensity", 55))
            }
            val caption = prefs.getString("caption", "").orEmpty()
            if (caption.isNotBlank()) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = width * .065f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); setShadowLayer(8f, 0f, 2f, Color.BLACK)
                }
                canvas.drawText(caption, width / 2f, height * .82f, textPaint)
            }
        }
        private fun filter(): ColorFilter {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val matrix = ColorMatrix().apply { setSaturation(prefs.getInt("saturation", 100) / 100f) }
            val hue = prefs.getInt("hue", 0).toFloat()
            if (hue != 0f) { val rotate = ColorMatrix(); rotate.setRotate(0, hue); matrix.postConcat(rotate) }
            return ColorMatrixColorFilter(matrix)
        }
    }
}
