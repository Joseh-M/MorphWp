package com.chronomorph.wp

import android.app.Activity
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import kotlin.math.roundToInt

/** Dark-first editor for the local wallpaper playlist and live visual controls. */
class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(ChronoWallpaperService.PREFS, MODE_PRIVATE) }
    private val items = mutableListOf<String>()
    private lateinit var listHost: LinearLayout
    private lateinit var preview: ImageView
    private lateinit var emptyLabel: TextView
    private lateinit var glitchOverlay: GlitchPreviewOverlay
    private val lavender = Color.rgb(167, 139, 250)
    private val panel = Color.rgb(29, 28, 43)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 16, 25)
        window.navigationBarColor = Color.rgb(16, 16, 25)
        loadItems()
        buildScreen()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun loadItems() {
        runCatching {
            JSONArray(prefs.getString("playlist", "[]") ?: "[]").let { a ->
                for (i in 0 until a.length()) items.add(a.getString(i))
            }
        }
    }
    private fun saveItems() {
        val array = JSONArray(); items.forEach(array::put)
        prefs.edit().putString("playlist", array.toString()).apply()
        refreshList(); updatePreview()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(16, 16, 25)) }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(28)) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); scroll.addView(content)

        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(14)) }
        val icon = ImageView(this).apply { setImageResource(R.drawable.ic_chronomorph); scaleType = ImageView.ScaleType.FIT_CENTER }
        brand.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), 0, 0, 0) }
        titleBlock.addView(label("CHRONOMORPH", 11, lavender, true))
        titleBlock.addView(label("Your wallpaper, in motion", 19, Color.WHITE, true))
        brand.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        brand.addView(label("NO ADS", 10, Color.rgb(69, 224, 193), true)); content.addView(brand)

        val hero = FrameLayout(this).apply { background = rounded(panel, 22) }
        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = .96f }
        hero.addView(preview, FrameLayout.LayoutParams(-1, dp(232)))
        emptyLabel = label("A living canvas starts with a moment.\nAdd images, GIFs or videos to begin.", 14, Color.LTGRAY, false)
            .apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), 0) }
        hero.addView(emptyLabel, FrameLayout.LayoutParams(-1, dp(232)))
        glitchOverlay = GlitchPreviewOverlay(this).apply {
            enabled = prefs.getBoolean("glitch_enabled", false)
            intensity = prefs.getInt("glitch_intensity", 55)
        }
        hero.addView(glitchOverlay, FrameLayout.LayoutParams(-1, dp(232)))
        val badge = label("LIVE PREVIEW", 10, Color.WHITE, true).apply {
            setPadding(dp(11), dp(7), dp(11), dp(7)); background = rounded(0xAA171625.toInt(), 30)
        }
        hero.addView(badge, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(12), 0, 0) })
        content.addView(hero, LinearLayout.LayoutParams(-1, dp(232)))

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(13), 0, dp(9)) }
        actions.addView(button("＋  Add media", true) { openPicker() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(Space(this), LinearLayout.LayoutParams(dp(10), 1))
        actions.addView(button("Set wallpaper", false) { openWallpaperPicker() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        content.addView(actions)

        section(content, "YOUR ROTATION", "Reorder your moments with ↑ and ↓")
        listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listHost); refreshList()

        section(content, "ROTATION TIMER", "Choose how long each background stays")
        val timeRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val duration = EditText(this).apply {
            setTextColor(Color.WHITE); setHintTextColor(0xFF9694A8.toInt()); hint = "1"; setSingleLine(); inputType = 2
            setText(prefs.getLong("interval", 30L).toString()); setPadding(dp(13), 0, dp(13), 0); background = rounded(panel, 12)
        }
        timeRow.addView(duration, LinearLayout.LayoutParams(0, dp(48), 1f))
        val unit = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("seconds", "hours", "days", "weeks"))
            setSelection(prefs.getInt("unit", 0)); background = rounded(panel, 12)
        }
        timeRow.addView(unit, LinearLayout.LayoutParams(dp(112), dp(48)).apply { leftMargin = dp(8) }); content.addView(timeRow)
        content.addView(button("Save rotation timer", false) {
            prefs.edit().putLong("interval", duration.text.toString().toLongOrNull()?.coerceAtLeast(1) ?: 1L)
                .putInt("unit", unit.selectedItemPosition).apply()
            toast("Rotation timer saved")
        }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })

        section(content, "LOOK & FEEL", "Adjustments are reflected in the preview")
        val look = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = rounded(panel, 18); setPadding(dp(14), dp(8), dp(14), dp(8)) }
        slider(look, "Color intensity", "saturation", 0, 200, prefs.getInt("saturation", 100), "%")
        slider(look, "Hue", "hue", 0, 360, prefs.getInt("hue", 0), "°")
        slider(look, "Overlay strength", "overlay", 0, 100, prefs.getInt("overlay", 0), "%")
        content.addView(look)

        addCollapsible(content, "GLITCH EFFECT", "Animated RGB scan bands · source file remains untouched") {
            val enabled = Switch(this@MainActivity).apply {
                text = "Enable glitch effect"; setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean("glitch_enabled", false)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean("glitch_enabled", checked).apply()
                    glitchOverlay.enabled = checked
                }
            }
            addView(enabled)
            addView(label("Intensity", 13, Color.LTGRAY, false))
            val valueLabel = label("${prefs.getInt("glitch_intensity", 55)}%", 12, lavender, true)
            addView(valueLabel)
            val seek = SeekBar(this@MainActivity).apply {
                max = 100; progress = prefs.getInt("glitch_intensity", 55)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        valueLabel.text = "$value%"
                        if (fromUser) {
                            prefs.edit().putInt("glitch_intensity", value).apply()
                            glitchOverlay.intensity = value
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }
            addView(seek)
            addView(label("Applied as a real-time visual overlay; original media is not altered or re-encoded.", 12, 0xFFAAA8B8.toInt(), false))
        }

        addCollapsible(content, "TEXT OVERLAY", "Add a caption to your wallpaper") {
            val input = EditText(this@MainActivity).apply {
                setTextColor(Color.WHITE); setHintTextColor(0xFF9694A8.toInt()); hint = "Type something worth seeing"
                setText(prefs.getString("caption", "") ?: ""); background = rounded(panel, 12); setPadding(dp(12), 0, dp(12), 0)
            }
            addView(input, LinearLayout.LayoutParams(-1, dp(48)))
            addView(button("Apply caption", false) {
                prefs.edit().putString("caption", input.text.toString()).apply(); updatePreview(); toast("Caption applied")
            }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        }
        addCollapsible(content, "TRANSITIONS", "Transition timing · more styles coming") {
            addView(label("Crossfade duration", 13, Color.LTGRAY, false))
            val seek = SeekBar(this@MainActivity).apply {
                max = 5000; progress = prefs.getInt("transition", 900)
                setOnSeekBarChangeListener(simpleSeek { prefs.edit().putInt("transition", it).apply() })
            }
            addView(seek)
            addView(label("Choose a duration from 0 to 5 seconds.", 12, 0xFFAAA8B8.toInt(), false))
        }
        addCollapsible(content, "DISPLAY", "Preview and app appearance") {
            val alphaValue = label("Editor control opacity · ${prefs.getInt("button_alpha", 85)}%", 13, Color.LTGRAY, false)
            addView(alphaValue)
            val alphaSeek = SeekBar(this@MainActivity).apply {
                max = 100; progress = prefs.getInt("button_alpha", 85)
                setOnSeekBarChangeListener(simpleSeek { prefs.edit().putInt("button_alpha", it).apply(); alphaValue.text = "Editor control opacity · $it%" })
            }
            addView(alphaSeek)
            addView(label("Dark studio theme · no ads · media stays on your device", 12, 0xFFAAA8B8.toInt(), false))
        }
        content.addView(label("CHRONOMORPH WP  ·  A small studio for your screen", 11, 0xFF78768C.toInt(), false)
            .apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(4)) })
        setContentView(root); updatePreview()
    }

    private fun slider(host: LinearLayout, title: String, key: String, min: Int, max: Int, value: Int, suffix: String) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(label(title, 13, Color.WHITE, false), LinearLayout.LayoutParams(0, dp(32), 1f))
        val valueView = label("$value$suffix", 12, lavender, true); row.addView(valueView); host.addView(row)
        val seek = SeekBar(this).apply { this.max = max - min; progress = (value - min).coerceIn(0, max - min) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val n = progress + min; valueView.text = "$n$suffix"
                if (fromUser) { prefs.edit().putInt(key, n).apply(); updatePreview() }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        host.addView(seek)
    }
    private fun simpleSeek(change: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seek: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) change(progress) }
        override fun onStartTrackingTouch(seek: SeekBar?) {}
        override fun onStopTrackingTouch(seek: SeekBar?) {}
    }
    private fun section(host: LinearLayout, title: String, subtitle: String) {
        host.addView(label(title, 11, lavender, true).apply { setPadding(0, dp(22), 0, dp(4)) })
        host.addView(label(subtitle, 12, 0xFFAAA8B8.toInt(), false).apply { setPadding(0, 0, 0, dp(9)) })
    }
    private fun addCollapsible(host: LinearLayout, title: String, subtitle: String, build: LinearLayout.() -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(panel, 16); setPadding(dp(14), dp(8), dp(14), dp(10))
            val body = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            val head = TextView(this@MainActivity).apply {
                text = "＋   $title\n      $subtitle"; setTextColor(Color.WHITE); textSize = 13f; setPadding(0, dp(5), 0, dp(5))
            }
            addView(head); addView(body)
            head.setOnClickListener {
                body.visibility = if (body.visibility == View.GONE) View.VISIBLE else View.GONE
                head.text = (if (body.visibility == View.VISIBLE) "−   " else "＋   ") + title + "\n      " + subtitle
            }
            body.build()
        }
        host.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun button(text: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        setTextColor(if (primary) Color.rgb(24, 22, 37) else Color.WHITE)
        background = rounded(if (primary) lavender else panel, 14); setOnClickListener { onClick() }
    }
    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")); putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, 44)
    }
    @Deprecated("Handled for Android's document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 44 || resultCode != RESULT_OK || data == null) return
        val got = mutableListOf<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) got.add(clip.getItemAt(i).uri) }
        data.data?.let { if (got.isEmpty()) got.add(it) }
        got.forEach { uri ->
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            if (uri.toString() !in items) items.add(uri.toString())
        }
        saveItems(); toast("${got.size} item${if (got.size == 1) "" else "s"} added")
    }
    private fun refreshList() {
        if (!::listHost.isInitialized) return
        listHost.removeAllViews()
        if (items.isEmpty()) {
            listHost.addView(label("Your rotation is empty — add media above.", 13, 0xFFAAA8B8.toInt(), false).apply { setPadding(dp(14), dp(15), 0, dp(15)) })
            return
        }
        items.forEachIndexed { index, raw ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = rounded(panel, 14); setPadding(dp(12), dp(7), dp(7), dp(7)) }
            val name = label("${index + 1}.  ${Uri.parse(raw).lastPathSegment?.substringAfterLast('/')?.takeLast(26) ?: "Media item"}", 13, Color.WHITE, true)
            row.addView(name, LinearLayout.LayoutParams(0, dp(42), 1f))
            row.addView(tinyButton("↑") { if (index > 0) { java.util.Collections.swap(items, index, index - 1); saveItems() } })
            row.addView(tinyButton("↓") { if (index < items.lastIndex) { java.util.Collections.swap(items, index, index + 1); saveItems() } })
            row.addView(tinyButton("×") { items.removeAt(index); saveItems() })
            listHost.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
    }
    private fun tinyButton(text: String, action: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 16f; gravity = Gravity.CENTER; setTextColor(lavender)
        background = rounded(Color.rgb(43, 41, 60), 10); setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(dp(35), dp(35)).apply { leftMargin = dp(4) }
    }
    private fun updatePreview() {
        if (!::preview.isInitialized) return
        val uri = items.firstOrNull()?.let(Uri::parse)
        if (uri == null) { preview.setImageDrawable(null); emptyLabel.visibility = View.VISIBLE }
        else {
            emptyLabel.visibility = View.GONE
            runCatching { preview.setImageURI(uri) }.onFailure { preview.setImageDrawable(null); emptyLabel.visibility = View.VISIBLE }
        }
        val saturation = prefs.getInt("saturation", 100) / 100f
        val matrix = android.graphics.ColorMatrix().apply { setSaturation(saturation) }
        val hue = prefs.getInt("hue", 0).toFloat()
        if (hue != 0f) { val rotate = android.graphics.ColorMatrix(); rotate.setRotate(0, hue); matrix.postConcat(rotate) }
        preview.colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
        glitchOverlay.enabled = prefs.getBoolean("glitch_enabled", false) && uri != null
        glitchOverlay.intensity = prefs.getInt("glitch_intensity", 55)
    }
    private fun openWallpaperPicker() {
        if (items.isEmpty()) { toast("Add at least one item first"); return }
        startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, android.content.ComponentName(this, ChronoWallpaperService::class.java)))
    }
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
