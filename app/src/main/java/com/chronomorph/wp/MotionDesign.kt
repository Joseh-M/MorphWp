package com.chronomorph.wp

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

/** Small, dependency-free preset catalog and timeline evaluator shared by the editor and renderer. */
object MotionDesign {
    val textStyles = listOf(
        "Clean", "Soft shadow", "Neon", "Outline", "Glass", "Bold", "Serif", "Mono", "Retro", "Glow",
        "Gradient", "Capsule", "Label", "Double shadow", "Emboss", "Minimal", "Typewriter", "Poster", "Pixel", "Elegant",
        "Highlight", "Underline", "Uppercase", "Letter spaced", "Film title", "Hologram", "Chromatic", "Soft glow", "Framed", "Matrix"
    )
    val textAnimations = listOf(
        "Still", "Fade in", "Fade out", "Pulse", "Breathe", "Slide left", "Slide right", "Slide up", "Slide down", "Float",
        "Bounce", "Zoom in", "Zoom out", "Spin", "Wobble", "Shake", "Typewriter", "Blink", "Wave", "Drift",
        "Pop", "Elastic", "Swing", "Flip", "Jitter", "Glide", "Rise", "Fall", "Heartbeat", "Flicker",
        "Orbit", "Sway", "Stretch", "Squash", "Glitch", "Scan", "Shimmer", "Rain", "Spark", "Ticker",
        "Pendulum", "Rubber", "Reveal", "Dissolve", "Ripple", "Strobe", "March", "Hover", "Snap", "Matrix"
    )
    val transitions = listOf("Fade", "Wipe left", "Wipe right", "Wipe up", "Wipe down", "Zoom", "Flash", "Curtain", "Dissolve", "Slide left", "Slide right", "Pixelate")

    /** Numeric keyframes are JSON objects {"time": seconds, "value": number}; endpoints are held. */
    fun numberAt(prefs: SharedPreferences, property: String, base: Float, timeSeconds: Float): Float {
        val frames = runCatching { JSONArray(prefs.getString("keyframes_$property", "[]")) }.getOrNull() ?: return base
        if (frames.length() == 0) return base
        val points = (0 until frames.length()).mapNotNull { i ->
            val o = frames.optJSONObject(i) ?: return@mapNotNull null
            o.optDouble("time", Double.NaN).toFloat().takeIf { it.isFinite() }?.let { it to o.optDouble("value", base.toDouble()).toFloat() }
        }.sortedBy { it.first }
        if (points.isEmpty()) return base
        if (timeSeconds <= points.first().first) return points.first().second
        if (timeSeconds >= points.last().first) return points.last().second
        for (i in 0 until points.lastIndex) {
            val (t0, v0) = points[i]; val (t1, v1) = points[i + 1]
            if (timeSeconds in t0..t1) {
                val f = ((timeSeconds - t0) / max(.001f, t1 - t0)).coerceIn(0f, 1f)
                return v0 + (v1 - v0) * f
            }
        }
        return base
    }

    fun textAt(prefs: SharedPreferences, fallback: String, timeSeconds: Float): String {
        val frames = runCatching { JSONArray(prefs.getString("keyframes_caption", "[]")) }.getOrNull() ?: return fallback
        if (frames.length() == 0) return fallback
        val points = (0 until frames.length()).mapNotNull { i ->
            val o = frames.optJSONObject(i) ?: return@mapNotNull null
            val t = o.optDouble("time", Double.NaN).toFloat()
            if (t.isFinite()) t to o.optString("value", fallback) else null
        }.sortedBy { it.first }
        return points.lastOrNull { it.first <= timeSeconds }?.second ?: points.firstOrNull()?.second ?: fallback
    }

    fun addNumberFrame(prefs: SharedPreferences, property: String, time: Float, value: Float) {
        val a = runCatching { JSONArray(prefs.getString("keyframes_$property", "[]")) }.getOrDefault(JSONArray())
        a.put(JSONObject().put("time", time.coerceAtLeast(0f)).put("value", value))
        prefs.edit().putString("keyframes_$property", a.toString()).apply()
    }
    fun addTextFrame(prefs: SharedPreferences, time: Float, value: String) {
        val a = runCatching { JSONArray(prefs.getString("keyframes_caption", "[]")) }.getOrDefault(JSONArray())
        a.put(JSONObject().put("time", time.coerceAtLeast(0f)).put("value", value))
        prefs.edit().putString("keyframes_caption", a.toString()).apply()
    }
}
