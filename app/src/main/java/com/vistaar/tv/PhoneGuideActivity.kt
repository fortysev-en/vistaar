package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Vistaar for Android phone: programme guide. Port of M6, simplified to today's schedule only (no day tabs, no
 * reminders -- the TV app's own GuideActivity has neither either) and a plain scrollable row of chips per channel
 * in place of the mockup's pixel-positioned timeline, which needs real per-minute layout math to pull off.
 */
class PhoneGuideActivity : Activity() {
    private lateinit var adapter: Adapter
    private lateinit var sheet: FrameLayout
    private lateinit var sheetArt: ArtView
    private lateinit var sheetMeta: TextView
    private lateinit var sheetTitle: TextView
    private lateinit var sheetDesc: TextView
    private lateinit var sheetWatch: View
    private var channels: List<Channel> = emptyList()

    private inner class VH(val v: LinearLayout, val logo: PhoneLogo, val name: TextView, val row: LinearLayout, val scroller: HorizontalScrollView) : RecyclerView.ViewHolder(v)

    // Minutes-to-pixels for the timeline: a block's width is its real duration, like an actual guide grid, not a
    // uniform chip -- a 30-min show and a 3-hour movie should visibly differ.
    private val pxPerMin get() = dp(2)

    private inner class Adapter : RecyclerView.Adapter<VH>() {
        var items: List<Channel> = emptyList()
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val logo = PhoneLogo(p.context, 40, 11)
            val name = p.context.ptxt("", 15, N.TEXT, 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            val row = LinearLayout(p.context)
            val scroller = HorizontalScrollView(p.context).apply { isHorizontalScrollBarEnabled = false; addView(row) }
            val v = LinearLayout(p.context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(0), dp(14))
                addView(LinearLayout(p.context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(logo); addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
                addView(scroller, LinearLayout.LayoutParams(-1, -2))
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            return VH(v, logo, name, row, scroller)
        }
        override fun onBindViewHolder(h: VH, i: Int) {
            val ch = items[i]
            h.logo.bind(ch); h.name.text = Catalog.label(ch)
            h.row.removeAllViews()
            // A recycled row keeps whatever scroll position its previous channel left it at -- reset now so a
            // slow-to-load row shows its own start, not a stale leftover position from the view it used to be.
            h.scroller.scrollTo(0, 0)
            Epg.load(ch.id) { list ->
                if (h.bindingAdapterPosition != i) return@load
                h.row.removeAllViews()
                if (list.isEmpty()) { h.row.addView(h.v.context.ptxt("No schedule available", 13, N.DIM)); return@load }
                val now = System.currentTimeMillis()
                list.forEach { p -> h.row.addView(chip(ch, p, now)) }
                // Real EPG grids open on what's airing right now, not at the start of the day's list. Scroll to
                // the live chip's actual laid-out position rather than computing it from duration math -- short
                // programs get clamped to a minimum chip width, so a few short shows before the live one would
                // throw off any offset computed purely from their real durations.
                val live = list.indexOfFirst { now in it.start..it.end }
                if (live > 0) h.scroller.post { h.row.getChildAt(live)?.let { h.scroller.scrollTo(it.left, 0) } }
            }
        }
        private fun chip(ch: Channel, p: Program, now: Long): View {
            val on = now in p.start..p.end; val past = p.end <= now
            val minutes = ((p.end - p.start) / 60000).coerceAtLeast(15L).toInt()
            return LinearLayout(this@PhoneGuideActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0); gravity = Gravity.CENTER_VERTICAL
                background = rr(if (on) N.TEXT else if (past) N.SURFACE2 else N.SURFACE, dp(12)); clipRound(dp(12))
                addView(ptxt(p.title, 14, if (on) N.INK else if (past) N.DIM else N.TEXT, if (on) 600 else 500).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(ptxt(fmtRange(p), 12, if (on) N.INK2 else N.MUTED, mono = true), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
                if (on) addView(Bar(context, dp(3)).apply { progress = ((now - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f) }, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(6) })
                isClickable = true; setOnClickListener { openDetails(ch, p) }; ripple()
                layoutParams = LinearLayout.LayoutParams((pxPerMin * minutes).coerceAtLeast(dp(110)), dp(64)).apply { marginEnd = dp(6) }
            }
        }
    }

    private fun fmtRange(p: Program): String {
        val f = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
        return f.format(java.util.Date(p.start)) + " \u2013 " + f.format(java.util.Date(p.end))
    }

    private fun openDetails(ch: Channel, p: Program) {
        sheetArt.setStyle(ch.id.toInt())
        val on = System.currentTimeMillis() in p.start..p.end
        sheetMeta.text = (if (on) "LIVE \u00b7 " else "") + Catalog.label(ch) + " \u00b7 " + fmtRange(p)
        sheetTitle.text = p.title
        sheetDesc.text = p.desc.ifEmpty { "No description from the broadcaster." }
        sheetWatch.visibility = if (on) View.VISIBLE else View.GONE
        sheetWatch.setOnClickListener { play(ch) }
        sheet.visibility = View.VISIBLE
    }
    private fun closeSheet() { sheet.visibility = View.GONE }
    private fun play(ch: Channel) = goPhone(Intent(this, PhonePlayerActivity::class.java).putExtra("id", ch.id).putExtra("ids", channels.map { it.id }.toLongArray()))

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        adapter = Adapter()
        val list = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@PhoneGuideActivity); adapter = this@PhoneGuideActivity.adapter; setPadding(0, 0, 0, dp(90)); clipToPadding = false }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(ptxt("Guide", 28, N.TEXT, 600), LinearLayout.LayoutParams(0, -2, 1f))
        }

        sheetArt = ArtView(this)
        sheetMeta = ptxt("", 13, N.MUTED)
        sheetTitle = ptxt("", 22, N.TEXT, 600)
        sheetDesc = ptxt("", 14, N.TEXT2)
        sheetWatch = ptxt("Watch live", 16, N.INK, 600).apply { gravity = Gravity.CENTER; background = rr(N.TEXT, dp(16)) }
        val close = ptxt("Close", 16, N.TEXT, 500).apply { gravity = Gravity.CENTER; background = rr(0x14FFFFFF, dp(16)); setOnClickListener { closeSheet() } }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(32)); background = rr(0xFF15181E.toInt(), dp(28))
            addView(FrameLayout(this@PhoneGuideActivity).apply { clipRound(dp(18)); addView(sheetArt, FrameLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(14) })
            addView(sheetMeta, LinearLayout.LayoutParams(-1, -2))
            addView(sheetTitle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            addView(sheetDesc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(16) })
            addView(LinearLayout(this@PhoneGuideActivity).apply {
                addView(sheetWatch, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(10) })
                addView(close, LinearLayout.LayoutParams(-2, dp(52)))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        sheet = FrameLayout(this).apply {
            visibility = View.GONE; setBackgroundColor(0x80000000.toInt()); isClickable = true; setOnClickListener { closeSheet() }
            addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }

        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(LinearLayout(this@PhoneGuideActivity).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(list, LinearLayout.LayoutParams(-1, 0, 1f)) }, FrameLayout.LayoutParams(-1, -1))
            addView(sheet, FrameLayout.LayoutParams(-1, -1))
            addView(phoneBottomNav(PhoneGuideActivity::class.java), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
    }

    override fun onBackPressed() { if (sheet.visibility == View.VISIBLE) closeSheet() else { @Suppress("DEPRECATION") super.onBackPressed() } }

    private fun render() {
        val fresh = Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }
        if (fresh == channels) return
        channels = fresh; adapter.items = fresh; adapter.notifyDataSetChanged()
    }

    override fun onResume() { super.onResume(); Catalog.onChange = { render() }; Catalog.start(false); render() }
    override fun onPause() { super.onPause(); Catalog.onChange = null }
}
