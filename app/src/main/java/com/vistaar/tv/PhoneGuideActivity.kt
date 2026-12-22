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
 * Vistaar for Android phone: programme guide -- a real EPG grid, today's schedule only (no day tabs, no
 * reminders -- the TV app's own guide concept has neither either): channel logos frozen in a left column, a
 * shared timeline scrolling under a sticky time ruler, with a line marking the current time through the whole
 * grid, same idea as any TV guide grid. Two RecyclerViews (logos, timeline rows) share one vertical scroll
 * position so 1000+ channels still recycle normally; the timeline's own horizontal scroll is the single shared
 * position every row and the ruler read from, instead of each row scrolling independently.
 */
class PhoneGuideActivity : Activity() {
    private lateinit var logoAdapter: LogoAdapter
    private lateinit var rowAdapter: RowAdapter
    private lateinit var logoList: RecyclerView
    private lateinit var rowList: RecyclerView
    private lateinit var mainScroll: HorizontalScrollView
    private lateinit var rulerScroll: HorizontalScrollView
    private lateinit var nowLine: View
    private lateinit var sheet: FrameLayout
    private lateinit var sheetArt: ArtView
    private lateinit var sheetMeta: TextView
    private lateinit var sheetTitle: TextView
    private lateinit var sheetDesc: TextView
    private lateinit var sheetWatch: View
    private var channels: List<Channel> = emptyList()

    private val leftColWidth get() = dp(68)
    private val rowHeight get() = dp(64)
    private val pxPerMin get() = dp(2)
    private val totalMinutes = 24 * 60
    private val gridWidth get() = pxPerMin * totalMinutes
    private val dayStart: Long
        get() = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    private fun xOf(t: Long) = (pxPerMin * ((t - dayStart) / 60000)).toInt().coerceIn(0, gridWidth)

    private class LogoVH(val v: View, val logo: PhoneLogo) : RecyclerView.ViewHolder(v)
    private inner class LogoAdapter : RecyclerView.Adapter<LogoVH>() {
        override fun getItemCount() = channels.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): LogoVH {
            val logo = PhoneLogo(p.context, 36, 10)
            val v = FrameLayout(p.context).apply {
                addView(logo, FrameLayout.LayoutParams(p.context.dp(36), p.context.dp(36), Gravity.CENTER))
                layoutParams = RecyclerView.LayoutParams(leftColWidth, rowHeight)
            }
            return LogoVH(v, logo)
        }
        override fun onBindViewHolder(h: LogoVH, i: Int) = h.logo.bind(channels[i])
    }

    private class RowVH(val v: FrameLayout) : RecyclerView.ViewHolder(v)
    private inner class RowAdapter : RecyclerView.Adapter<RowVH>() {
        override fun getItemCount() = channels.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RowVH =
            RowVH(FrameLayout(p.context).apply { layoutParams = RecyclerView.LayoutParams(gridWidth, rowHeight) })
        override fun onBindViewHolder(h: RowVH, i: Int) {
            val ch = channels[i]
            h.v.removeAllViews()
            val loading = h.v.context.ptxt("Loading\u2026", 13, N.DIM).apply { setPadding(dp(12), 0, 0, 0) }
            h.v.addView(loading, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
            Epg.load(ch.id) { list ->
                if (h.bindingAdapterPosition != i) return@load
                h.v.removeAllViews()
                if (list.isEmpty()) { h.v.addView(h.v.context.ptxt("No schedule available", 13, N.DIM).apply { setPadding(dp(12), 0, 0, 0) }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL)); return@load }
                val now = System.currentTimeMillis()
                list.forEach { p -> h.v.addView(chip(ch, p, now)) }
            }
        }
        private fun chip(ch: Channel, p: Program, now: Long): View {
            val on = now in p.start..p.end; val past = p.end <= now
            val x0 = xOf(p.start); val x1 = xOf(p.end)
            val w = (x1 - x0).coerceAtLeast(dp(90))
            return LinearLayout(this@PhoneGuideActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0); gravity = Gravity.CENTER_VERTICAL
                background = rr(if (on) N.TEXT else if (past) N.SURFACE2 else N.SURFACE, dp(12)); clipRound(dp(12))
                addView(ptxt(p.title, 14, if (on) N.INK else if (past) N.DIM else N.TEXT, if (on) 600 else 500).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(ptxt(fmtRange(p), 12, if (on) N.INK2 else N.MUTED, mono = true), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
                if (on) addView(Bar(context, dp(3)).apply { progress = ((now - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f) }, LinearLayout.LayoutParams(-1, dp(3)).apply { topMargin = dp(6) })
                isClickable = true; setOnClickListener { openDetails(ch, p) }; ripple()
                layoutParams = FrameLayout.LayoutParams(w, dp(56), Gravity.TOP or Gravity.START).apply { leftMargin = x0; topMargin = (rowHeight - dp(56)) / 2 }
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

    private fun buildRuler(): View {
        val content = FrameLayout(this).apply { layoutParams = FrameLayout.LayoutParams(gridWidth, dp(28)) }
        for (m in 0..totalMinutes step 60) {
            val t = dayStart + m * 60000L
            val label = java.text.SimpleDateFormat("h a", java.util.Locale.US).format(java.util.Date(t))
            content.addView(ptxt(label, 11, N.DIM, mono = true), FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = xOf(t) + dp(4) })
        }
        content.addView(View(this).apply { setBackgroundColor(N.ACCENT) }, FrameLayout.LayoutParams(dp(2), -1, Gravity.START).apply { leftMargin = xOf(System.currentTimeMillis()) })
        return content
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        logoAdapter = LogoAdapter(); rowAdapter = RowAdapter()

        logoList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@PhoneGuideActivity); adapter = logoAdapter
            setPadding(0, 0, 0, dp(90)); clipToPadding = false
            isNestedScrollingEnabled = false
            // The frozen logo column only ever follows the timeline's own vertical scroll -- it has nothing of
            // its own to scroll, so a direct touch here would otherwise try (and fail) to drag just this list.
            setOnTouchListener { _, _ -> true }
        }
        rowList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@PhoneGuideActivity); adapter = rowAdapter
            setPadding(0, 0, 0, dp(90)); clipToPadding = false
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { if (dy != 0) logoList.scrollBy(0, dy) }
            })
        }
        nowLine = View(this).apply { setBackgroundColor(N.ACCENT) }
        // The now-line lives inside the same horizontally-scrolled content as the rows (not as a sibling of
        // mainScroll) so it shifts in sync with the timeline instead of staying fixed on screen while it scrolls.
        val gridContent = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(gridWidth, -1)
            addView(rowList, FrameLayout.LayoutParams(-1, -1))
            addView(nowLine, FrameLayout.LayoutParams(dp(2), -1, Gravity.START).apply { leftMargin = xOf(System.currentTimeMillis()) })
        }
        mainScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(gridContent, FrameLayout.LayoutParams(gridWidth, -1))
            setOnScrollChangeListener { _, scrollX, _, _, _ -> rulerScroll.scrollTo(scrollX, 0) }
        }
        rulerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; isEnabled = false // driven only by mainScroll, see above
            addView(buildRuler())
        }

        val body = LinearLayout(this).apply {
            addView(logoList, LinearLayout.LayoutParams(leftColWidth, -1))
            addView(mainScroll, LinearLayout.LayoutParams(0, -1, 1f))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(8))
            addView(ptxt("Guide", 28, N.TEXT, 600), LinearLayout.LayoutParams(0, -2, 1f))
        }
        val rulerRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(6))
            addView(View(this@PhoneGuideActivity), LinearLayout.LayoutParams(leftColWidth, dp(28)))
            addView(rulerScroll, LinearLayout.LayoutParams(0, dp(28), 1f))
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
            addView(LinearLayout(this@PhoneGuideActivity).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(rulerRow); addView(body, LinearLayout.LayoutParams(-1, 0, 1f)) }, FrameLayout.LayoutParams(-1, -1))
            addView(sheet, FrameLayout.LayoutParams(-1, -1))
            addView(phoneBottomNav(PhoneGuideActivity::class.java), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
        // Real EPG grids open centred on right now, not at the start of the day.
        mainScroll.post { mainScroll.scrollTo((xOf(System.currentTimeMillis()) - dp(60)).coerceAtLeast(0), 0) }
    }

    override fun onBackPressed() { if (sheet.visibility == View.VISIBLE) closeSheet() else { @Suppress("DEPRECATION") super.onBackPressed() } }

    private fun render() {
        val fresh = Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }
        if (fresh == channels) return
        channels = fresh; logoAdapter.notifyDataSetChanged(); rowAdapter.notifyDataSetChanged()
    }

    override fun onResume() { super.onResume(); Catalog.onChange = { render() }; Catalog.start(false); render() }
    override fun onPause() { super.onPause(); Catalog.onChange = null }
}
