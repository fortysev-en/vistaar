package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Vistaar for Android phone: Live TV browser. Port of M4 -- search, source + genre chips, a flat channel list.
 * The TV app splits Jio TV/Free TV/HD into separate tabs; on a 4-slot bottom nav that's one tab too many, so this
 * is a second chip row instead -- same 3-way split (plus a combined "All" and My Playlist), no nav slot spent. */
class PhoneLiveTvActivity : Activity() {
    private var all: List<Channel> = emptyList()
    private var source = 0 // 0=All, 1=Jio TV, 2=Free TV, 3=HD, 4=My Playlist
    private var cat = 0 // 0 = All, else a GENRES key
    private var q = ""
    private lateinit var sourceChips: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var count: android.widget.TextView
    private lateinit var adapter: Adapter
    private lateinit var empty: android.widget.TextView

    private inner class VH(val v: View) : RecyclerView.ViewHolder(v) {
        val logo = PhoneLogo(v.context, 52, 14)
        // Channel name leads (bold, bigger) with its number folded in; what's actually playing right now sits
        // below it, muted -- the channel is what you're scanning this list for, the programme is context.
        val title = v.context.ptxt("", 16, N.TEXT, 600).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val sub = v.context.ptxt("", 13, N.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val bar = Bar(v.context, dp(3))
        val live = v.context.ptxt("LIVE", 10, N.TEXT, 700).apply { setPadding(dp(7), dp(1), dp(7), dp(1)); background = rr(N.LIVE, dp(5)) }
    }

    private inner class Adapter : RecyclerView.Adapter<VH>() {
        var items: List<Channel> = emptyList()
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            lateinit var h: VH
            val row = LinearLayout(p.context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(10), dp(8), dp(10)); isClickable = true
                ripple() // a 1600+ row scrolling list with no tap feedback at all reads as unresponsive
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            h = VH(row)
            row.addView(h.logo, LinearLayout.LayoutParams(dp(52), dp(52)))
            row.addView(LinearLayout(p.context).apply {
                orientation = LinearLayout.VERTICAL
                addView(h.title)
                addView(h.sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
                addView(h.bar, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(4) })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
            row.addView(h.live, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
            return h
        }
        override fun onBindViewHolder(h: VH, i: Int) {
            val c = items[i]
            h.logo.bind(c)
            h.v.setOnClickListener { play(c) }
            h.title.text = Catalog.numberOf(c.id).let { if (it > 0) "$it · " else "" } + Catalog.label(c)
            h.sub.text = "Loading\u2026"; h.bar.progress = 0f; h.live.visibility = View.GONE
            Epg.load(c.id) { list ->
                if (h.bindingAdapterPosition != i) return@load
                val p = Epg.now(list)
                h.live.visibility = if (p != null) View.VISIBLE else View.GONE
                h.sub.text = p?.title ?: if (list.isEmpty()) "No schedule available" else "Off air"
                if (p != null) h.bar.progress = ((System.currentTimeMillis() - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
            }
        }
    }

    private fun play(c: Channel) = goPhone(Intent(this, PhonePlayerActivity::class.java).putExtra("id", c.id).putExtra("ids", adapter.items.map { it.id }.toLongArray()))

    private lateinit var navHost: FrameLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        adapter = Adapter()
        // Jio TV is its own bottom-nav tab but the same screen, source-filtered -- the intent extra is how the
        // nav tells this Activity which filter to land on.
        if (intent.getIntExtra("source", 0) == 1) source = 1

        val title = ptxt("Live TV", 28, N.TEXT, 600)
        count = ptxt("", 13, N.MUTED)
        val search = EditText(this).apply {
            hint = "Search channels"; setHintTextColor(N.MUTED); setTextColor(N.TEXT); background = null
            setPadding(0, 0, 0, 0); textSize = 16f
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { q = s?.toString() ?: ""; refresh() }
            })
        }
        sourceChips = LinearLayout(this).apply { setPadding(dp(20), 0, dp(20), 0) }
        chips = LinearLayout(this).apply { setPadding(dp(20), 0, dp(20), 0) }

        val list = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@PhoneLiveTvActivity); adapter = this@PhoneLiveTvActivity.adapter; setPadding(dp(8), 0, dp(8), dp(90)); clipToPadding = false }
        empty = ptxt("", 15, N.MUTED).apply { gravity = Gravity.CENTER; visibility = View.GONE }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(LinearLayout(this@PhoneLiveTvActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(title, LinearLayout.LayoutParams(0, -2, 1f)); addView(count)
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
            addView(LinearLayout(this@PhoneLiveTvActivity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0); background = rr(N.SURFACE, dp(24))
                addView(picon(R.drawable.ic_search, 20, N.MUTED), LinearLayout.LayoutParams(dp(20), dp(20)))
                addView(search, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(12) })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
            addView(HorizontalScrollView(this@PhoneLiveTvActivity).apply { isHorizontalScrollBarEnabled = false; addView(sourceChips) }, LinearLayout.LayoutParams(-1, -2).apply { marginStart = dp(-20); marginEnd = dp(-20); bottomMargin = dp(10) })
            addView(HorizontalScrollView(this@PhoneLiveTvActivity).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, LinearLayout.LayoutParams(-1, -2).apply { marginStart = dp(-20); marginEnd = dp(-20) })
        }

        navHost = FrameLayout(this)
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(LinearLayout(this@PhoneLiveTvActivity).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(FrameLayout(this@PhoneLiveTvActivity).apply { addView(list); addView(empty) }, LinearLayout.LayoutParams(-1, 0, 1f)) }, FrameLayout.LayoutParams(-1, -1))
            addView(navHost, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
    }

    private fun sourcePool(s: Int): List<Channel> = when (s) {
        1 -> Catalog.playableChannels()
        2 -> Catalog.freeChannels()
        3 -> Catalog.playableChannels().filter { it.hd }
        4 -> Custom.shown
        else -> (Catalog.playableChannels() + Catalog.freeChannels() + Custom.shown).distinctBy { it.id }
    }

    private fun buildSourceChips() {
        sourceChips.removeAllViews()
        val defs = listOfNotNull(0 to "All", 1 to "Jio TV", 2 to "Free TV", 3 to "HD",
            if (Custom.shown.isNotEmpty()) 4 to Custom.name else null)
        defs.forEach { (key, label) ->
            val on = key == source
            sourceChips.addView(android.widget.TextView(this).apply {
                text = label; textSize = 14f; setTextColor(if (on) N.INK else N.TEXT2); setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                setPadding(dp(14), 0, dp(14), 0); gravity = Gravity.CENTER
                background = rr(if (on) N.ACCENT else N.SURFACE, dp(18))
                isClickable = true; setOnClickListener { source = key; cat = 0; render(force = true) }
                layoutParams = LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(8) }
            })
        }
    }

    private fun buildChips() {
        chips.removeAllViews()
        val present = all.map { it.cat }.toSet()
        val defs = listOf(0 to "All") + GENRES.entries.filter { it.key in present }.map { it.key to it.value }
        defs.forEach { (key, label) ->
            val on = key == cat
            chips.addView(android.widget.TextView(this).apply {
                text = label; textSize = 14f; setTextColor(if (on) N.INK else N.TEXT2); setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                setPadding(dp(14), 0, dp(14), 0); gravity = Gravity.CENTER
                background = rr(if (on) N.TEXT else 0, dp(18), if (on) 0 else 0x29FFFFFF, dp(1))
                isClickable = true; setOnClickListener { cat = key; buildChips(); refresh() }
                layoutParams = LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(8) }
            })
        }
    }

    private fun refresh() {
        val ql = q.trim().lowercase()
        val list = all.filter { (cat == 0 || it.cat == cat) && (ql.isEmpty() || it.name.lowercase().contains(ql)) }
        adapter.items = list; adapter.notifyDataSetChanged()
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        // An empty list while Catalog is still scanning isn't "no results" -- it's not loaded yet, and saying so
        // was the one gap left over from the Home/Guide loading-state pass earlier this session.
        empty.text = if (Catalog.scanning) "Checking which channels your plan includes\u2026 (${Catalog.scanned}/${Catalog.all.size})"
            else if (q.isNotEmpty()) "No channels match \u201c$q\u201d" else "No channels found for your plan and languages."
        count.text = (if (Catalog.scanning) "Checking\u2026 " else "") + all.size.toString() + " channels"
    }

    private fun render(force: Boolean = false) {
        val fresh = sourcePool(source)
        if (!force && fresh == all) return
        all = fresh; buildSourceChips(); buildChips(); refresh()
        navHost.removeAllViews()
        navHost.addView(phoneBottomNav(PhoneLiveTvActivity::class.java, if (source == 1) "jio" else "default"))
    }

    override fun onResume() { super.onResume(); Catalog.onChange = { render() }; Catalog.start(false); render() }
    override fun onPause() { super.onPause(); Catalog.onChange = null }
}
