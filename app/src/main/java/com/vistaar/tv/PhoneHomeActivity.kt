package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Vistaar for Android phone: Home. Port of M3 in the design canvas -- hero, continue watching, favourites, mini-player. */
class PhoneHomeActivity : Activity() {
    private lateinit var hero: LinearLayout
    private lateinit var recentRow: LinearLayout
    private lateinit var favRow: LinearLayout
    private lateinit var miniBar: View
    private lateinit var miniBarHost: FrameLayout
    private lateinit var loading: android.widget.TextView
    private lateinit var sections: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)

        hero = LinearLayout(this).apply { setPadding(dp(16), 0, dp(16), 0) }
        recentRow = LinearLayout(this).apply { setPadding(dp(20), 0, dp(20), 0) }
        favRow = LinearLayout(this).apply { setPadding(dp(20), 0, dp(20), 0) }
        miniBarHost = FrameLayout(this)

        fun section(title: String, link: String, row: LinearLayout, onLink: () -> Unit): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(this@PhoneHomeActivity).apply {
                setPadding(dp(20), 0, dp(20), 0); gravity = Gravity.CENTER_VERTICAL
                addView(ptxt(title, 18, N.TEXT, 600), LinearLayout.LayoutParams(0, -2, 1f))
                addView(ptxt(link, 14, N.ACCENT, 500).apply { setOnClickListener { onLink() } })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            addView(HorizontalScrollView(this@PhoneHomeActivity).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(-1, -2))
        }

        loading = ptxt("Loading your channels\u2026", 16, N.MUTED).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        sections = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(HorizontalScrollView(this@PhoneHomeActivity).apply { isHorizontalScrollBarEnabled = false; addView(hero) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
            addView(section("Continue watching", "See all", recentRow) { goPhone(Intent(this@PhoneHomeActivity, PhoneLiveTvActivity::class.java)) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
            addView(section("Your favourites", "Edit", favRow) { goPhone(Intent(this@PhoneHomeActivity, PhoneFavoritesActivity::class.java)) }, LinearLayout.LayoutParams(-1, -2))
        }
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(104), 0, dp(152))
            addView(loading, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(160) })
            addView(sections)
        }

        val header = LinearLayout(this).apply {
            // The window isn't edge-to-edge, so Android already reserves space below the status bar on its own --
            // a dp(44)-ish top pad here was double-counting that inset on top of the system's own, which is
            // exactly the "padding at the top" every screen had. This is just breathing room now.
            setPadding(dp(20), dp(12), dp(8), 0); gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(N.BG, 0))
            addView(BrandMark(this@PhoneHomeActivity), LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(ptxt("Vistaar", 22, N.TEXT, 600), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
            addView(View(this@PhoneHomeActivity), LinearLayout.LayoutParams(0, 0, 1f))
            addView(tapCircle(48, picon(R.drawable.ic_cast, 22)).apply { setOnClickListener { Toast.makeText(this@PhoneHomeActivity, "No TV found nearby", Toast.LENGTH_SHORT).show() } })
            addView(tapCircle(48, picon(R.drawable.ic_search, 22)).apply { setOnClickListener { goPhone(Intent(this@PhoneHomeActivity, PhoneLiveTvActivity::class.java)) } })
            addView(tapCircle(48, picon(R.drawable.ic_settings, 20)).apply { setOnClickListener { goPhone(Intent(this@PhoneHomeActivity, PhoneSettingsActivity::class.java)) } })
        }

        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(ScrollView(this@PhoneHomeActivity).apply { addView(main) }, FrameLayout.LayoutParams(-1, -1))
            addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
            addView(miniBarHost, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(90) })
            addView(phoneBottomNav(PhoneHomeActivity::class.java), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
    }

    private fun play(c: Channel, list: List<Channel>) = goPhone(Intent(this, PhonePlayerActivity::class.java).putExtra("id", c.id).putExtra("ids", list.map { it.id }.toLongArray()))

    private fun heroCard(c: Channel, pool: List<Channel>): View {
        val art = ArtView(this, c.id.toInt())
        // A giant, barely-there copy of the channel's own logo bleeding off the top-right corner -- the backdrop
        // is otherwise just an abstract gradient (no real stills to show), so this gives each card its own
        // identity and some depth instead of empty colour, without the cost/risk of an actual video preview.
        val watermark = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; alpha = 0.14f }
        Images.load(watermark, c.logo)
        // Two-stage scrim: a soft lift from the very bottom plus a shallower one most of the way up, so title
        // text is always legible against the art without flattening the whole card to one block of black.
        val shade = View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xF2070809.toInt(), 0x66070809.toInt(), 0)) }
        val logo = PhoneLogo(this, 40, 11)
        logo.bind(c)
        val title = ptxt(Catalog.label(c), 21, N.TEXT, 700).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        val sub = ptxt(langName(c.lang) + (if (c.hd) " · HD" else ""), 13, N.TEXT2)
        val live = ptxt("LIVE", 11, N.TEXT, 700).apply { setPadding(dp(8), dp(2), dp(8), dp(2)); background = rr(N.LIVE, dp(6)) }
        val playBtn = tapCircle(46, picon(R.drawable.ic_play, 18, N.INK)).apply { background = rr(N.ACCENT, dp(23)); setOnClickListener { play(c, pool) } }
        return FrameLayout(this).apply {
            clipRound(dp(22)); isClickable = true; setOnClickListener { play(c, pool) }; ripple(); pressScale(0.97f)
            elevation = dp(10).toFloat()
            addView(art, FrameLayout.LayoutParams(-1, -1))
            addView(watermark, FrameLayout.LayoutParams(dp(190), dp(190), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(-30), dp(-30), 0) })
            addView(shade, FrameLayout.LayoutParams(-1, -1))
            addView(live, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(16), dp(16), 0, 0) })
            addView(LinearLayout(this@PhoneHomeActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(logo)
                addView(LinearLayout(this@PhoneHomeActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(title)
                    addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
                addView(playBtn)
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(16), 0, dp(16), dp(16)) })
            layoutParams = LinearLayout.LayoutParams(dp(334), dp(224)).apply { marginEnd = dp(14); topMargin = dp(4) }
        }
    }

    private fun continueCard(c: Channel, pool: List<Channel>): View {
        val art = ArtView(this, c.id.toInt())
        val logo = PhoneLogo(this, 26, 7)
        logo.bind(c)
        val live = ptxt("LIVE", 10, N.TEXT, 700).apply { setPadding(dp(6), dp(1), dp(6), dp(1)); background = rr(N.LIVE, dp(5)) }
        val art2 = FrameLayout(this).apply {
            clipRound(dp(14)); elevation = dp(4).toFloat()
            addView(art, FrameLayout.LayoutParams(-1, -1)); addView(live, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(8), dp(8), 0, 0) })
            addView(logo, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(8), 0, 0, dp(10)) })
            layoutParams = LinearLayout.LayoutParams(-1, dp(112))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true; setOnClickListener { play(c, pool) }; ripple(); pressScale(0.97f)
            addView(art2)
            addView(ptxt(Catalog.label(c), 14, N.TEXT, 600).apply { maxLines = 1 }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
            addView(ptxt(langName(c.lang), 12, N.MUTED), LinearLayout.LayoutParams(-2, -2))
            layoutParams = LinearLayout.LayoutParams(dp(200), -2).apply { marginEnd = dp(12) }
        }
    }

    private fun favCircle(c: Channel, pool: List<Channel>): View {
        val logo = PhoneLogo(this, 60, 30)
        logo.bind(c)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isClickable = true; setOnClickListener { play(c, pool) }
            addView(logo, LinearLayout.LayoutParams(dp(60), dp(60)))
            addView(ptxt(Catalog.label(c), 11, N.TEXT2).apply { maxLines = 1 }, LinearLayout.LayoutParams(dp(64), -2).apply { topMargin = dp(6) })
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(16) }
        }
    }

    private fun render() {
        val pool = Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }
        // The scan can take a few seconds on a large Jio plan; without this, Home just sat blank under the
        // header until it finished, which reads as broken rather than loading.
        val stillScanning = pool.isEmpty() && Catalog.scanning
        loading.visibility = if (stillScanning) View.VISIBLE else View.GONE
        sections.visibility = if (stillScanning) View.GONE else View.VISIBLE
        if (stillScanning) return
        hero.removeAllViews()
        pool.take(2).forEach { hero.addView(heroCard(it, pool)) }

        val recents = Catalog.recents()
        recentRow.removeAllViews()
        recents.forEach { recentRow.addView(continueCard(it, recents)) }

        val favs = Catalog.favourites()
        favRow.removeAllViews()
        favs.forEach { favRow.addView(favCircle(it, favs)) }

        miniBarHost.removeAllViews()
        val np = recents.firstOrNull()
        if (np != null) {
            val art = ArtView(this, np.id.toInt())
            miniBarHost.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(12), 0); isClickable = true
                background = rr(0xFF1A1D24.toInt(), dp(16)); clipRound(dp(16)); setOnClickListener { play(np, recents) }; ripple()
                addView(FrameLayout(this@PhoneHomeActivity).apply { clipRound(dp(10)); addView(art, FrameLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(dp(76), dp(44)))
                addView(LinearLayout(this@PhoneHomeActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(ptxt(Catalog.label(np), 14, N.TEXT, 600).apply { maxLines = 1 })
                    addView(ptxt(langName(np.lang) + " · Live", 12, N.MUTED))
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
                addView(picon(R.drawable.ic_play, 18, N.ACCENT), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(12) })
            }, FrameLayout.LayoutParams(-1, dp(56)).apply { setMargins(dp(12), 0, dp(12), 0) })
        }
    }

    override fun onResume() { super.onResume(); Catalog.onChange = { render() }; Catalog.start(false); render() }
    override fun onPause() { super.onPause(); Catalog.onChange = null }
}
