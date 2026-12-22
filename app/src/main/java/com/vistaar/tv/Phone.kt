package com.vistaar.tv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Shared building blocks for the phone UI (Home/Live TV/Player), separate from the TV app's Theme.kt: the TV's
 * px() scales everything against a fixed 1920-wide virtual screen, which is meaningless on a phone -- here sizes
 * are real dp, like any ordinary Android phone app.
 */
internal fun Context.ptxt(s: CharSequence, sizeSp: Int, color: Int = N.TEXT, weight: Int = 400, mono: Boolean = false) =
    TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat()); setTextColor(color)
        typeface = if (mono) Typeface.MONOSPACE else Typeface.create("sans-serif" + if (weight >= 600) "-medium" else "", if (weight >= 700) Typeface.BOLD else Typeface.NORMAL)
    }

internal fun Context.picon(res: Int, sizeDp: Int, color: Int = N.TEXT) =
    ImageView(this).apply { setImageResource(res); setColorFilter(color); minimumWidth = dp(sizeDp); minimumHeight = dp(sizeDp) }

/** A quick cross-fade instead of the default slide-up-from-bottom Android gives every new Activity -- the
 * single cheapest thing that makes the phone app's own navigation stop feeling like generic stock Android. */
internal fun Activity.goPhone(i: Intent) { startActivity(i); overridePendingTransition(R.anim.phone_fade_in, R.anim.phone_fade_out) }
internal fun Activity.finishPhone() { finish(); overridePendingTransition(R.anim.phone_fade_in, R.anim.phone_fade_out) }

/** The standard bounded Android ripple, as a foreground drawable. Several clickable cards and list rows across
 * the phone screens set isClickable with no visual feedback at all, which reads as unresponsive on a tap. */
internal fun View.ripple() {
    val tv = TypedValue(); context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
    foreground = androidx.core.content.ContextCompat.getDrawable(context, tv.resourceId)
}

/** A light press-down scale, layered under the ripple -- a button that only reacts on release (the ripple)
 * reads as laggy; shrinking slightly the instant a finger lands makes the whole app feel like it's actually
 * responding to touch. Returns false so the normal click/ripple handling underneath is untouched. */
internal fun View.pressScale(down: Float = 0.92f) {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(down).scaleY(down).setDuration(100).setInterpolator(EASE_OUT).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(EASE_OUT).start()
        }
        false
    }
}

/** A round touch target with a ripple and centered content, the phone equivalent of the TV's focusSkin() rings. */
internal fun Context.tapCircle(sizeDp: Int, content: View): FrameLayout = FrameLayout(this).apply {
    isClickable = true; isFocusable = true; background = rr(0, dp(sizeDp / 2))
    val tv = TypedValue(); theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
    foreground = androidx.core.content.ContextCompat.getDrawable(this@tapCircle, tv.resourceId)
    addView(content, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    pressScale()
}

/** Channel monogram: the real logo if it loads, else a flat colour tile with the channel's initials -- same idea as
 * the TV's LogoBox, sized in dp instead of px(). */
internal class PhoneLogo(ctx: Context, sizeDp: Int, radiusDp: Int, fill: Int = 0xFF1B1F27.toInt()) : FrameLayout(ctx) {
    private val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(ctx.dp(sizeDp / 8), ctx.dp(sizeDp / 10), ctx.dp(sizeDp / 8), ctx.dp(sizeDp / 10)) }
    private val ini = ctx.ptxt("", (sizeDp / 3).coerceAtLeast(10), N.TEXT, 700).apply { gravity = Gravity.CENTER }
    init {
        background = rr(fill, ctx.dp(radiusDp)); clipRound(ctx.dp(radiusDp)); addView(ini, LayoutParams(-1, -1)); addView(img, LayoutParams(-1, -1))
        // Without a fixed size of its own, a MATCH_PARENT ImageView inside a WRAP_CONTENT parent falls back to
        // the loaded drawable's raw pixel size once a logo image lands -- some channel logo assets are large
        // navy "show card" graphics, not small icons, so this ballooned to fill (and blow out) the whole row.
        layoutParams = android.view.ViewGroup.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
    }
    fun bind(ch: Channel) {
        ini.text = ch.name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }
        ini.visibility = View.VISIBLE
        Images.load(img, ch.logo) { shown -> if (shown) ini.visibility = View.GONE }
    }
}

/** Bottom tab bar: Home / Live TV / Jio TV / Guide / Favorites. "Jio TV" shares PhoneLiveTvActivity with "Live TV"
 * (a source-filtered view of the same screen, not a separate one) -- [variant] disambiguates which of the two
 * is the active tab, since both resolve to the same Activity class. */
internal fun Activity.phoneBottomNav(active: Class<out Activity>, variant: String = "default"): LinearLayout {
    fun tab(label: String, icon: Int, cls: Class<out Activity>?, tabVariant: String = "default"): LinearLayout {
        val on = cls == active && tabVariant == variant
        val col = if (on) N.ACCENT else N.MUTED
        val badge = FrameLayout(this).apply {
            if (on) background = rr(0x2E5AA9FF, dp(14))
            addView(picon(icon, 19, col), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(28))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true; isFocusable = true
            // A borderless ripple (meant for round icon buttons) spilled circularly past the tab's own column
            // edges here -- the ordinary bounded ripple keeps it inside this item, like any bottom-nav tab.
            ripple()
            addView(badge, LinearLayout.LayoutParams(-2, -2))
            addView(ptxt(label, 12, col, if (on) 600 else 500), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            pressScale(0.9f)
            setOnClickListener {
                if (cls == null) Toast.makeText(this@phoneBottomNav, "$label is coming soon", Toast.LENGTH_SHORT).show()
                else if (!on) {
                    val i = Intent(this@phoneBottomNav, cls).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    if (tabVariant == "jio") i.putExtra("source", 1)
                    goPhone(i)
                    // Jio TV and Live TV are the same Activity (just a different variant): FLAG_ACTIVITY_SINGLE_TOP
                    // reuses this very instance via onNewIntent() rather than creating a new one, so finishing it
                    // here closed the only instance there was -- finish only when actually leaving this Activity.
                    if (cls != this@phoneBottomNav::class.java) finish()
                }
            }
        }
    }
    return LinearLayout(this).apply {
        setPadding(dp(8), dp(8), dp(8), dp(16)); background = rr(0xF60E1014.toInt(), 0)
        addView(tab("Home", R.drawable.ic_home, PhoneHomeActivity::class.java))
        addView(tab("Live TV", R.drawable.ic_livetv, PhoneLiveTvActivity::class.java))
        addView(tab("Jio TV", R.drawable.ic_crown, PhoneLiveTvActivity::class.java, "jio"))
        addView(tab("Guide", R.drawable.ic_guide, PhoneGuideActivity::class.java))
        addView(tab("Favorites", R.drawable.ic_star, PhoneFavoritesActivity::class.java))
    }
}
