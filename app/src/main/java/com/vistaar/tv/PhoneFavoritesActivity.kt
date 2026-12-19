package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Vistaar for Android phone: Favourites. Port of M7 -- a 2-column grid, with a remove button in Edit mode.
 * (The mockup's drag-to-reorder isn't built here; Move/Rename live on the TV and web apps already, this is new.) */
class PhoneFavoritesActivity : Activity() {
    private var editing = false
    private lateinit var grid: GridLayout
    private lateinit var count: TextView
    private lateinit var hint: TextView
    private lateinit var editBtn: TextView
    private lateinit var empty: View

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        grid = GridLayout(this).apply { columnCount = 2 }
        count = ptxt("", 13, N.MUTED)
        hint = ptxt("", 13, N.DIM)
        editBtn = ptxt("Edit", 14, N.TEXT, 600).apply {
            setPadding(dp(16), 0, dp(16), 0); gravity = Gravity.CENTER; background = rr(N.SURFACE, dp(20))
            setOnClickListener { editing = !editing; render() }
        }
        empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; visibility = View.GONE
            addView(ptxt("No favourites yet", 20, N.TEXT, 600))
            addView(ptxt("Tap the star on any channel to pin it here.", 14, N.MUTED).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(260), -2).apply { topMargin = dp(10) })
            addView(ptxt("Browse Live TV", 16, N.INK, 600).apply {
                gravity = Gravity.CENTER; background = rr(N.TEXT, dp(16)); setPadding(dp(22), 0, dp(22), 0)
                setOnClickListener { startActivity(Intent(this@PhoneFavoritesActivity, PhoneLiveTvActivity::class.java)) }
            }, LinearLayout.LayoutParams(-2, dp(48)).apply { topMargin = dp(20) })
        }

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(52), dp(12), dp(0))
            addView(LinearLayout(this@PhoneFavoritesActivity).apply {
                gravity = Gravity.BOTTOM
                addView(ptxt("Favourites", 28, N.TEXT, 600)); addView(count, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10); bottomMargin = dp(4) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(editBtn, LinearLayout.LayoutParams(-2, dp(40)))
        }
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(90))
            addView(hint, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(14); leftMargin = dp(4) })
            addView(grid); addView(empty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(60) })
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(LinearLayout(this@PhoneFavoritesActivity).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(ScrollView(this@PhoneFavoritesActivity).apply { addView(main) }) }, FrameLayout.LayoutParams(-1, -1))
            addView(phoneBottomNav(PhoneFavoritesActivity::class.java), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
    }

    private fun play(c: Channel, pool: List<Channel>) = startActivity(Intent(this, PhonePlayerActivity::class.java).putExtra("id", c.id).putExtra("ids", pool.map { it.id }.toLongArray()))

    private fun card(c: Channel, pool: List<Channel>): View {
        val art = ArtView(this, c.id.toInt())
        val logo = PhoneLogo(this, 30, 8)
        logo.bind(c)
        val remove = ptxt("\u2212", 16, N.INK, 700).apply {
            gravity = Gravity.CENTER; background = rr(N.TEXT, dp(16)); visibility = if (editing) View.VISIBLE else View.GONE
            setOnClickListener { Catalog.toggleFav(c.id); render() }
        }
        val thumb = FrameLayout(this).apply {
            clipRound(dp(16)); isClickable = true; setOnClickListener { if (!editing) play(c, pool) }
            addView(art, FrameLayout.LayoutParams(-1, -1))
            addView(View(this@PhoneFavoritesActivity).apply { background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0, 0xE0070809.toInt())) }, FrameLayout.LayoutParams(-1, -1))
            addView(logo, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(8), 0, 0, dp(8)) })
            layoutParams = LinearLayout.LayoutParams(dp(167), dp(100))
        }
        return FrameLayout(this).apply {
            addView(LinearLayout(this@PhoneFavoritesActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(thumb)
                addView(ptxt(Catalog.label(c), 14, N.TEXT, 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(dp(167), -2).apply { topMargin = dp(8) })
            })
            addView(remove, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply { setMargins(0, 0, dp(6), 0) })
            val lp = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED))
            lp.setMargins(0, 0, dp(14), dp(14)); layoutParams = lp
        }
    }

    private fun render() {
        val favs = Catalog.favourites()
        editBtn.text = if (editing) "Done" else "Edit"
        editBtn.background = rr(if (editing) N.TEXT else N.SURFACE, dp(20))
        editBtn.setTextColor(if (editing) N.INK else N.TEXT)
        hint.text = if (editing) "Tap \u2212 to remove." else "Hold a channel's star elsewhere to add or remove a favourite."
        count.text = favs.size.toString() + if (favs.size == 1) " channel" else " channels"
        grid.removeAllViews()
        favs.forEach { grid.addView(card(it, favs)) }
        empty.visibility = if (favs.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onResume() { super.onResume(); Catalog.onChange = { render() }; Catalog.start(false); render() }
    override fun onPause() { super.onPause(); Catalog.onChange = null }
}
