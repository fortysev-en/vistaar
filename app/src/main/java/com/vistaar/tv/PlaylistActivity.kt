package com.vistaar.tv

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Custom Playlist M3U: the viewer's own link, typed with the on-screen keyboard. The old link is kept if the new one fails. */
class PlaylistActivity : Activity(), RemoteText {
    override fun onRemoteText(s: String) { url = s.trim().take(300); update() }
    private lateinit var urlText: TextView
    private lateinit var status: TextView
    private lateinit var removeBtn: View
    private var url = ""
    private var busy = false
    private var caps = false
    private val letterKeys = ArrayList<Pair<Char, TextView>>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        url = Store.customPlaylistUrl

        urlText = txt("", 26, N.TEXT, 500, mono = true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.START }
        status = txt("", 20, N.MUTED)
        val box = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(px(24), px(12), px(24), px(12)); background = rr(N.SURFACE, px(20), 0x995AA9FF.toInt(), px(2))
            addView(urlText, LinearLayout.LayoutParams(-1, -2))
        }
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
            addView(row(key("Caps", null) { caps = !caps; update() } to 2f, key("https://", null) { url = "https://"; update() } to 2f, key(null, R.drawable.ic_backspace) { if (url.isNotEmpty()) { url = url.dropLast(1); update() } } to 1f,
                key("Clear", null) { url = ""; update() } to 1f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        }
        val use = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(16), N.TEXT, 1.03f)
            addView(txt("Use this link", 24, N.INK, 600)); setOnClickListener { apply(url.trim()) }
        }
        val remove = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(16), N.SURFACE, 1.03f)
            addView(txt("Remove saved playlist", 24, N.TEXT, 600, tag = "p"))
            setOnClickListener {
                if (busy) return@setOnClickListener
                Custom.clear(); url = ""; update(); say("Removed. My Playlist is empty now.", false)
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
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; noClip()
                addView(txt("Custom Playlist M3U", 48, N.TEXT, 600).apply { letterSpacing = -0.01f })
                addView(txt("Your own M3U link. It shows under the My Playlist tab.", 22, N.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(8); bottomMargin = px(20) })
                addView(box, LinearLayout.LayoutParams(-1, px(104)))
                addView(keyboard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(6) })
                addView(LinearLayout(context).apply {
                    noClip()
                    addView(use, LinearLayout.LayoutParams(0, -1, 1f))
                    addView(remove, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = px(16) })
                    removeBtn = remove
                }, LinearLayout.LayoutParams(-1, px(72)).apply { topMargin = px(20) })
                addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(14) })
            }, FrameLayout.LayoutParams(px(1000), -1).apply { setMargins(px(96), px(150), 0, 0) })
        })
        update()
    }

    private fun type(c: Char) { if (url.length < 300) { url += if (caps) c.uppercaseChar() else c; update() } }

    private fun update() {
        urlText.text = url.ifEmpty { "https://" } + if (caps) "   ⇧" else ""
        urlText.setTextColor(if (url.isEmpty()) N.DIM else N.TEXT)
        removeBtn.visibility = if (Store.customPlaylistUrl.isNotEmpty()) View.VISIBLE else View.GONE
        letterKeys.forEach { (c, tv) -> tv.text = (if (caps) c.uppercaseChar() else c).toString() }
    }

    private fun apply(link: String) {
        if (busy) return
        if (!link.startsWith("http://") && !link.startsWith("https://")) { say("The link must start with http:// or https://", true); return }
        busy = true; say("Loading playlist…", false)
        Custom.switchTo(link) { err ->
            busy = false
            if (err == null) say("Loaded ${Custom.channels.size} channels under My Playlist.", false) else say("$err. The previous playlist is still in use.", true)
        }
    }

    private fun say(m: String, bad: Boolean) { status.text = m; status.setTextColor(if (bad) 0xFFF2B544.toInt() else N.MUTED) }
}
