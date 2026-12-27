package com.vistaar.tv

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Custom Playlist M3U: the viewer's own name and link, typed with the on-screen keyboard. The old ones are kept if the new link fails. */
class PlaylistActivity : Activity(), RemoteText {
    override fun onRemoteText(s: String) { if (editingName) name = s.take(40) else url = s.trim().take(300); update() }
    private lateinit var nameText: TextView
    private lateinit var urlText: TextView
    private lateinit var nameBox: View
    private lateinit var urlBox: View
    private lateinit var status: TextView
    private lateinit var removeBtn: View
    private var name = ""
    private var url = ""
    private var editingName = true // which field the keyboard and remote-text target
    private var busy = false
    private var caps = false
    private val letterKeys = ArrayList<Pair<Char, TextView>>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        name = Store.customPlaylistName; url = Store.customPlaylistUrl

        nameText = txt("", 26, N.TEXT, 500).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        urlText = txt("", 26, N.TEXT, 500, mono = true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.START }
        status = txt("", 20, N.MUTED)
        nameBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(px(24), px(12), px(24), px(12)); isFocusable = true; isClickable = true
            addView(nameText, LinearLayout.LayoutParams(-1, -2))
            setOnClickListener { editingName = true; update() }
            setOnFocusChangeListener { v, f -> v.focusScale(f, 1.02f); update() }
        }
        val box = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(px(24), px(12), px(24), px(12)); isFocusable = true; isClickable = true
            addView(urlText, LinearLayout.LayoutParams(-1, -2))
            setOnClickListener { editingName = false; update() }
            setOnFocusChangeListener { v, f -> v.focusScale(f, 1.02f); update() }
        }
        urlBox = box
        fun key(label: String?, ico: Int?, click: () -> Unit) = FrameLayout(this).apply {
            focusSkin(px(14), N.SURFACE, 1.06f); setOnClickListener { click() }
            if (ico != null) addView(icon(ico, 28, N.TEXT, "p"), FrameLayout.LayoutParams(px(28), px(28), Gravity.CENTER))
            else addView(txt(label!!, if (label.length > 1) 20 else 26, N.TEXT, 500, tag = "p"), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        // A letter key's own label flips case with Caps; built lowercase so the keyboard starts matching caps' actual (off) state.
        fun letterKey(c: Char) = FrameLayout(this).apply {
            focusSkin(px(14), N.SURFACE, 1.06f); setOnClickListener { type(c) }
            val tv = txt(c.toString(), 26, N.TEXT, 500, tag = "p").also { letterKeys.add(c to it) }
            addView(tv, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        fun row(vararg items: Pair<View, Float>) = LinearLayout(this).apply {
            noClip(); items.forEachIndexed { i, (v, w) -> addView(v, LinearLayout.LayoutParams(0, px(64), w).apply { if (i > 0) marginStart = px(10) }) }
        }
        val keyboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; noClip()
            "abcdefghijklmnopqrstuvwxyz0123456789".chunked(9).forEach { r ->
                addView(row(*r.map { c -> letterKey(c) to 1f }.toTypedArray()), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            }
            // Full symbol set a URL (or query string) might need, not just the handful that used to be here.
            "~!@#$^*()+[]{}|;'\"<>,:/.-_?=&%".chunked(10).forEach { r ->
                addView(row(*r.map { c -> key(c.toString(), null) { type(c) } to 1f }.toTypedArray()), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            }
            addView(row(key("Caps", null) { caps = !caps; update() } to 2f, key("https://", null) { editingName = false; url = "https://"; update() } to 2f,
                key(null, R.drawable.ic_backspace) { if (editingName) name = name.dropLast(1) else if (url.isNotEmpty()) url = url.dropLast(1); update() } to 1f,
                key("Clear", null) { if (editingName) name = "" else url = ""; update() } to 1f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        }
        val use = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(16), N.TEXT, 1.03f)
            addView(txt("Use this playlist", 24, N.INK, 600)); setOnClickListener { apply(name.trim(), url.trim()) }
        }
        val remove = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(16), N.SURFACE, 1.03f)
            addView(txt("Remove saved playlist", 24, N.TEXT, 600, tag = "p"))
            setOnClickListener {
                if (busy) return@setOnClickListener
                Custom.clear(); name = ""; url = ""; update(); say("Removed. My Playlist is empty now.", false)
            }
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG); noClip()
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; focusSkin(px(26), N.SURFACE, 1.04f); setPadding(px(16), 0, px(22), 0)
                addView(icon(R.drawable.ic_left, 20, N.TEXT2, "p"), LinearLayout.LayoutParams(px(20), px(20)))
                addView(txt("Settings", 20, N.TEXT2, 500, tag = "p"), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(8) })
                setOnClickListener { finish() }
            }, FrameLayout.LayoutParams(-2, px(52)).apply { setMargins(px(96), px(54), 0, 0) })
            // Side by side instead of one tall column: the fields+buttons and the keyboard each fit their own
            // height this way, so the page never needs to scroll.
            addView(LinearLayout(context).apply {
                noClip()
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; noClip()
                    addView(txt("Custom Playlist M3U", 48, N.TEXT, 600).apply { letterSpacing = -0.01f })
                    addView(txt("A name and your own M3U link. The name becomes its tab.", 22, N.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(8); bottomMargin = px(20) })
                    addView(nameBox, LinearLayout.LayoutParams(-1, px(72)).apply { bottomMargin = px(12) })
                    addView(box, LinearLayout.LayoutParams(-1, px(104)))
                    addView(LinearLayout(context).apply {
                        noClip()
                        addView(use, LinearLayout.LayoutParams(0, -1, 1f))
                        addView(remove, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = px(16) })
                        removeBtn = remove
                    }, LinearLayout.LayoutParams(-1, px(72)).apply { topMargin = px(28) })
                    addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(14) })
                }, LinearLayout.LayoutParams(px(820), -2))
                addView(keyboard, LinearLayout.LayoutParams(px(900), -2).apply { marginStart = px(48) })
            }, FrameLayout.LayoutParams(-2, -2).apply { setMargins(px(96), px(150), px(96), px(40)) })
        })
        update()
        nameBox.requestFocus()
    }

    private fun type(c: Char) {
        if (editingName) { if (name.length < 40) name += if (caps) c.uppercaseChar() else c }
        else if (url.length < 300) url += if (caps) c.uppercaseChar() else c
        update()
    }

    private fun update() {
        nameText.text = name.ifEmpty { "Playlist name" } + if (editingName && caps) "   ⇧" else ""
        nameText.setTextColor(if (name.isEmpty()) N.DIM else N.TEXT)
        urlText.text = url.ifEmpty { "https://" } + if (!editingName && caps) "   ⇧" else ""
        urlText.setTextColor(if (url.isEmpty()) N.DIM else N.TEXT)
        nameBox.background = rr(N.SURFACE, px(20), if (nameBox.hasFocus()) N.TEXT else if (editingName) 0x995AA9FF.toInt() else N.HAIR, px(2))
        urlBox.background = rr(N.SURFACE, px(20), if (urlBox.hasFocus()) N.TEXT else if (!editingName) 0x995AA9FF.toInt() else N.HAIR, px(2))
        removeBtn.visibility = if (Store.customPlaylistUrl.isNotEmpty()) View.VISIBLE else View.GONE
        letterKeys.forEach { (c, tv) -> tv.text = (if (caps) c.uppercaseChar() else c).toString() }
    }

    private fun apply(playlistName: String, link: String) {
        if (busy) return
        if (!link.startsWith("http://") && !link.startsWith("https://")) { say("The link must start with http:// or https://", true); return }
        val finalName = playlistName.ifEmpty { "My Playlist" }
        // Same link as what's already loaded: just rename it, no need to hit the server again (and some
        // providers reject a second fetch with the same credentials as "already in use").
        if (link == Store.customPlaylistUrl && Custom.channels.isNotEmpty()) {
            Store.customPlaylistName = finalName; say("Renamed to ${Custom.name}.", false); return
        }
        busy = true; say("Loading playlist…", false)
        Custom.switchTo(link, finalName) { err ->
            busy = false
            if (err == null) say("Loaded ${Custom.channels.size} channels under ${Custom.name}.", false) else say("$err. The previous playlist is still in use.", true)
        }
    }

    private fun say(m: String, bad: Boolean) { status.text = m; status.setTextColor(if (bad) 0xFFF2B544.toInt() else N.MUTED) }
}
