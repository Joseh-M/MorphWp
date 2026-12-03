package com.chronomorph.wp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min

/** Local-media wallpaper renderer. URI grants and all media remain on-device. */
class ChronoWallpaperService : WallpaperService() {
    companion object { const val PREFS = "chrono_morph_settings" }
    override fun onCreateEngine(): Engine = ChronoEngine()

    inner class ChronoEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private var playlist = emptyList<String>()
        private var index = 0
        private var visible = false
        private var movie: Movie? = null
        private var bitmap: Bitmap? = null
        private var activeUri = ""
        private var player: MediaPlayer? = null
        private var started = System.currentTimeMillis()
        private var mediaStarted = started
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
        override fun onDestroy() { handler.removeCallbacks(tick); stopPlayer(); bitmap?.recycle(); bitmap = null; movie = null; super.onDestroy() }

        private fun readPlaylist() {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val array = runCatching { JSONArray(prefs.getString("playlist", "[]") ?: "[]") }.getOrNull() ?: return
            val fresh = (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
            if (fresh != playlist) { playlist = fresh; index = 0; started = System.currentTimeMillis(); activateCurrent() }
        }
        private fun intervalMillis(): Long {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val value = prefs.getLong("interval", 30).coerceAtLeast(1)
            val multiplier = when (prefs.getInt("unit", 0)) { 1 -> 3_600_000L; 2 -> 86_400_000L; 3 -> 604_800_000L; else -> 1_000L }
            return if (value > Long.MAX_VALUE / multiplier) Long.MAX_VALUE else value * multiplier
        }
        private fun advanceIfDue() {
            if (playlist.size < 2 || System.currentTimeMillis() - started < intervalMillis()) return
            index = (index + 1) % playlist.size; started = System.currentTimeMillis(); activateCurrent()
        }
        private fun activateCurrent() {
            stopPlayer(); bitmap?.recycle(); bitmap = null; movie = null
            if (playlist.isEmpty()) { activeUri = ""; return }
            val raw = playlist[index]; activeUri = raw; mediaStarted = System.currentTimeMillis()
            val uri = Uri.parse(raw)
            if (contentResolver.getType(uri)?.startsWith("video/", ignoreCase = true) == true) {
                runCatching {
                    val mp = MediaPlayer()
                    mp.setDataSource(this@ChronoWallpaperService, uri); mp.setSurface(surfaceHolder.surface); mp.isLooping = true
                    mp.setOnPreparedListener { prepared ->
                        if (player === prepared && visible) {
                            val sound = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("audio_enabled", false)
                            val volume = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("audio_volume", 60).coerceIn(0, 100) / 100f
                            prepared.setVolume(if (sound) volume else 0f, if (sound) volume else 0f); prepared.start()
                        }
                    }
                    mp.setOnErrorListener { failed, _, _ -> failed.release(); if (player === failed) player = null; true }
                    player = mp; mp.prepareAsync()
                }
            } else runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    movie = Movie.decodeByteArray(bytes, 0, bytes.size)
                    if (movie == null) bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
            drawFrame()
        }
        private fun stopPlayer() { runCatching { player?.setSurface(null); player?.release() }; player = null }
        private fun drawFrame() {
            if (!visible || player?.isPlaying == true) return
            val canvas = runCatching { surfaceHolder.lockCanvas() }.getOrNull() ?: return
            try { render(canvas) } finally { runCatching { surfaceHolder.unlockCanvasAndPost(canvas) } }
        }
        private fun render(canvas: Canvas) {
            val w = canvas.width.toFloat(); val h = canvas.height.toFloat()
            canvas.drawColor(Color.rgb(16, 16, 25))
            if (playlist.isEmpty()) return
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val textDuration = prefs.getInt("text_cycle_seconds", 12).coerceAtLeast(1)
            val textTime = ((System.currentTimeMillis() - mediaStarted) / 1000f) % textDuration
            val saturation = MotionDesign.numberAt(prefs, "saturation", prefs.getInt("saturation", 100).toFloat(), textTime) / 100f
            val hue = MotionDesign.numberAt(prefs, "hue", prefs.getInt("hue", 0).toFloat(), textTime)
            val filter = makeFilter(saturation, hue)
            val elapsedTransition = (System.currentTimeMillis() - started).coerceAtLeast(0L)
            val transitionMs = prefs.getInt("transition", 900).coerceIn(0, 10_000)
            val progress = if (transitionMs == 0) 1f else (elapsedTransition.toFloat() / transitionMs).coerceIn(0f, 1f)
            movie?.let { gif ->
                if (gif.width() > 0 && gif.height() > 0) {
                    gif.setTime((System.currentTimeMillis() % max(1, gif.duration())).toInt())
                    drawMedia(canvas, w, h, gif.width().toFloat(), gif.height().toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter }, progress, prefs.getInt("transition_style", 0)) { p ->
                        canvas.save(); canvas.scale(p, p)
                        gif.draw(canvas, (w / p - gif.width()) / 2f, (h / p - gif.height()) / 2f, p)
                        canvas.restore()
                    }
                }
            } ?: bitmap?.let { image ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter }
                val scale = max(w / image.width, h / image.height)
                val dw = image.width * scale; val dh = image.height * scale
                val dest = RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
                drawTransition(canvas, dest, w, h, progress, prefs.getInt("transition_style", 0), paint) { canvas.drawBitmap(image, null, dest, paint) }
            }
            val overlay = MotionDesign.numberAt(prefs, "overlay", prefs.getInt("overlay", 0).toFloat(), textTime).toInt().coerceIn(0, 100)
            if (overlay > 0) canvas.drawColor(Color.argb(overlay * 95 / 100, 35, 22, 75))
            val gradientStrength = prefs.getInt("gradient_strength", 0).coerceIn(0, 100)
            if (gradientStrength > 0) {
                val c1 = runCatching { Color.parseColor(prefs.getString("gradient_start", "#552A1A62")) }.getOrDefault(0x552A1A62)
                val c2 = runCatching { Color.parseColor(prefs.getString("gradient_end", "#0018B6A4")) }.getOrDefault(0x0018B6A4)
                val shader = LinearGradient(0f, 0f, w, h, c1, c2, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader; alpha = gradientStrength * 255 / 100 })
            }
            if (prefs.getBoolean("glitch_enabled", false)) GlitchEffect.draw(canvas, w, h, prefs.getInt("glitch_intensity", 55))
            val fallback = prefs.getString("caption", "").orEmpty()
            val caption = MotionDesign.textAt(prefs, fallback, textTime)
            if (caption.isNotBlank()) drawCaption(canvas, caption, w, h, textTime, prefs)
        }
        private fun drawMedia(canvas: Canvas, w: Float, h: Float, mw: Float, mh: Float, paint: Paint, progress: Float, style: Int, draw: (Float) -> Unit) {
            drawTransition(canvas, RectF(0f, 0f, w, h), w, h, progress, style, paint, draw)
        }
        private fun drawTransition(canvas: Canvas, dest: RectF, w: Float, h: Float, p: Float, style: Int, paint: Paint, draw: () -> Unit) {
            when (style.coerceIn(0, MotionDesign.transitions.lastIndex)) {
                1, 2 -> { val right = style == 1; canvas.save(); canvas.clipRect(if (right) w * (1f - p) else 0f, 0f, if (right) w else w * p, h); paint.alpha = 255; draw(); canvas.restore() }
                3, 4 -> { val down = style == 3; canvas.save(); canvas.clipRect(0f, if (down) h * (1f - p) else 0f, w, if (down) h else h * p); draw(); canvas.restore() }
                5, 9, 10 -> { paint.alpha = (p * 255).toInt(); draw() }
                6 -> { paint.alpha = if (p < .5f) 255 else ((p - .5f) * 510).toInt().coerceIn(0, 255); draw() }
                else -> { paint.alpha = (p * 255).toInt(); draw() }
            }
        }
        private fun drawTransition(canvas: Canvas, dest: RectF, w: Float, h: Float, p: Float, style: Int, paint: Paint, draw: () -> Unit) = drawTransition(canvas, dest, w, h, p, style, paint) { draw() }
        private fun drawCaption(canvas: Canvas, text: String, w: Float, h: Float, t: Float, prefs: android.content.SharedPreferences) {
            val style = prefs.getInt("text_style", 0).coerceIn(0, MotionDesign.textStyles.lastIndex)
            val animation = prefs.getInt("text_animation", 0).coerceIn(0, MotionDesign.textAnimations.lastIndex)
            val cycle = (t / prefs.getInt("text_cycle_seconds", 12).coerceAtLeast(1)).coerceIn(0f, 1f)
            val phase = (System.currentTimeMillis() % 2400L) / 2400f
            var x = w / 2f; var y = h * .82f; var alpha = 255; var scale = 1f
            when (animation % 10) {
                1 -> alpha = (cycle * 255).toInt()
                2 -> alpha = ((1f - cycle) * 255).toInt()
                3, 4 -> scale = 0.92f + .08f * (1f + kotlin.math.sin(phase * Math.PI * 2).toFloat())
                5 -> x -= (1f - cycle) * w * .25f
                6 -> x += (1f - cycle) * w * .25f
                7 -> y -= (1f - cycle) * h * .12f
                8 -> y += (1f - cycle) * h * .12f
                9 -> y += kotlin.math.sin(phase * Math.PI * 2).toFloat() * h * .018f
            }
            val label = when (style) { 22 -> text.uppercase(); else -> text }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == 29) Color.rgb(80, 255, 130) else Color.WHITE
                textSize = w * if (style == 5 || style == 17) .075f else .06f
                textAlign = Paint.Align.CENTER; alpha = alpha.coerceIn(0, 255)
                typeface = when (style) { 6, 19 -> Typeface.create("serif", Typeface.BOLD); 7, 18, 29 -> Typeface.create("monospace", Typeface.BOLD); else -> Typeface.create("sans-serif-medium", Typeface.BOLD) }
                if (style in listOf(1, 2, 9, 13, 27)) setShadowLayer(if (style == 2 || style == 9) 18f else 7f, 0f, 2f, if (style == 2 || style == 9) 0xFF62E9FF.toInt() else Color.BLACK)
                if (style == 3 || style == 28) { this.style = Paint.Style.STROKE; strokeWidth = 2.5f; color = Color.WHITE }
            }
            canvas.save(); canvas.scale(scale, scale, x, y)
            if (style == 3 || style == 28) { canvas.drawText(label, x, y, paint); paint.style = Paint.Style.FILL; paint.color = Color.WHITE }
            if (style == 11 || style == 12 || style == 20) {
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (style == 20) 0xAA7C5CFF.toInt() else 0xAA171625.toInt() }
                val tw = paint.measureText(label); canvas.drawRoundRect(RectF(x - tw / 2 - 18, y - paint.textSize, x + tw / 2 + 18, y + 10), 16f, 16f, bg)
            }
            canvas.drawText(label, x, y, paint)
            if (style == 21 || style == 24) canvas.drawLine(x - paint.measureText(label) / 2, y + 6, x + paint.measureText(label) / 2, y + 6, paint)
            canvas.restore()
        }
        private fun makeFilter(saturation: Float, hue: Float): ColorFilter {
            val matrix = ColorMatrix().apply { setSaturation(saturation.coerceIn(0f, 2f)) }
            if (hue != 0f) { val rotate = ColorMatrix(); rotate.setRotate(0, hue); matrix.postConcat(rotate) }
            return ColorMatrixColorFilter(matrix)
        }
    }
}
