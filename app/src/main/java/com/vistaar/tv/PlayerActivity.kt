package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** The live player: playback logic unchanged, with an overlay for info, controls, a side sheet and an error card. */
class PlayerActivity : Activity() {
    private val DRM_ERROR_CODES = setOf(
        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED, PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED, PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED, PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
        PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR, PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
        PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
    )
    // Seen live on a budget box (Changhong AI PONT): once the hardware secure decoder wedges, every later channel
    // keeps hitting the same stuck codec and fails the same way -- retrying tune() on the same ExoPlayer instance
    // just resubmits to the wedged decoder. Tearing the whole player down and building a fresh one clears it.
    private val DECODER_ERROR_CODES = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    )
    private data class Item(val label: String, val sub: String = "", val checked: Boolean = false)
    private data class Track(val group: TrackGroup, val index: Int, val format: Format)

    private lateinit var player: ExoPlayer
    private lateinit var pv: PlayerView
    private lateinit var hud: FrameLayout
    private lateinit var logo: LogoBox
    private lateinit var chName: TextView
    private lateinit var chNum: TextView
    private lateinit var star: ImageView
    private lateinit var title: TextView
    private lateinit var meta: TextView
    private lateinit var liveTag: View
    private lateinit var tStart: TextView
    private lateinit var tEnd: TextView
    private lateinit var bar: Bar
    private lateinit var qualityBtn: View
    private lateinit var guideBtn: View
    private lateinit var watchLiveBtn: View
    private lateinit var qualityLabel: TextView
    private lateinit var aspectLabel: TextView
    private lateinit var favIcon: ImageView
    private lateinit var favLabel: TextView
    private lateinit var panel: LinearLayout
    private lateinit var panelTitle: TextView
    private lateinit var panelList: RecyclerView
    private lateinit var zapper: FrameLayout
    private lateinit var zapperCard: View
    private lateinit var zapperChList: RecyclerView
    private lateinit var zapperLogo: LogoBox
    private lateinit var zapperName: TextView
    private lateinit var zapperNum: TextView
    private lateinit var zapperWatchLive: View
    private lateinit var zapperProgList: RecyclerView
    private lateinit var zapperGuideCol: LinearLayout
    private lateinit var zapperEmpty: TextView
    private lateinit var errorCard: FrameLayout
    private lateinit var noAudio: TextView
    private lateinit var errTitle: TextView
    private lateinit var errMsg: TextView
    private lateinit var retryBtn: View

    private var channels: List<Channel> = emptyList()
    private var index = 0
    private var lastIndex = -1 // the channel LAST switches back to -- updated on every real channel change, so pressing it again toggles back
    private var gen = 0 // discards results from superseded zaps
    private var retries = 0
    private var lastId = -1L
    private var tuneAt = 0L
    private var audit = false // debug: zap through the list and log one audio line per channel (adb shell am start ... --ez audit true)
    private val auditNext = Runnable { logAudio(); if (index + 1 < channels.size) tune(index + 1) else RemoteLog.i("audio audit done") }
    private var audioDone = -1L // channel whose remembered audio language has been applied
    private var program: Program? = null
    private var upcoming: Program? = null
    private var replay: Program? = null // non-null while watching a past programme's catch-up stream instead of this channel's live feed
    private var zapperCh: Channel? = null // channel the right-hand guide column is currently showing (not necessarily the one playing)
    private var zapperPrograms: List<Program> = emptyList()
    private var panelItems: List<Item> = emptyList()
    private var panelPick: (Int) -> Unit = {}
    private val ui = Handler(Looper.getMainLooper())
    /** Stream URL + guide for a channel, resolved ahead of time for the neighbouring channels so zapping starts at once. */
    private val ready = ConcurrentHashMap<Long, Streams.Resolved>()
    private val prefetcher = Executors.newSingleThreadExecutor()
    private val modes = listOf(AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit", AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom", AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch")
    private var mode = 0

    private val barVisible get() = hud.visibility == View.VISIBLE
    private val panelOpen get() = panel.visibility == View.VISIBLE
    private val zapperOpen get() = zapper.visibility == View.VISIBLE
    private val errorShown get() = errorCard.visibility == View.VISIBLE
    private val hide = Runnable { if (!panelOpen && !errorShown) hud.animate().alpha(0f).setDuration(300).withEndAction { hud.visibility = View.GONE }.start() }
    private val tick = object : Runnable { override fun run() { if (barVisible) { refreshProgress(); ui.postDelayed(this, 15_000) } } }
    // Up/Down normally open the zapper; a second press in the same direction within this window zaps straight
    // to the next/previous channel instead, same as CH+/CH-, without waiting for the zapper to open.
    private var zapPressDir = 0
    private val zapOpen = Runnable { zapPressDir = 0; openZapper() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val want = intent.getLongExtra("id", -1)
        val ids = intent.getLongArrayExtra("ids") // the list the user was browsing (a category, Free TV, favourites): zap inside it
        channels = if (ids != null) { val byId = (Catalog.all + Free.shown + Custom.shown).associateBy { it.id }; ids.toList().mapNotNull { byId[it] } }
            else (if (want < 0) Catalog.freeChannels() else Catalog.playableChannels()) // free channels zap among themselves
                .filter { !intent.getBooleanExtra("hd", false) || it.hd } // opened from the HD tab: zap through HD only
        index = channels.indexOfFirst { it.id == want }
        if (index < 0) return finish()
        val replaySrno = intent.getLongExtra("replaySrno", -1)

        player = newPlayer()
        audit = intent.getBooleanExtra("audit", false)
        pv = PlayerView(this).apply { useController = false; player = this@PlayerActivity.player }
        buildOverlay(); buildPanel(); buildZapper(); buildError()
        noAudio = txt("This stream has no audio", 22, N.TEXT, 500).apply {
            visibility = View.GONE; setPadding(px(26), px(14), px(26), px(14)); background = rr(0xDB16191F.toInt(), px(28), 0x24FFFFFF, px(1))
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK); noClip()
            addView(pv, FrameLayout.LayoutParams(-1, -1))
            addView(hud, FrameLayout.LayoutParams(-1, -1))
            addView(panel, FrameLayout.LayoutParams(px(600), -1, Gravity.END).apply { setMargins(0, px(54), px(96), px(54)) })
            addView(zapper, FrameLayout.LayoutParams(-1, -1))
            addView(noAudio, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, px(54), px(96), 0) })
            addView(errorCard, FrameLayout.LayoutParams(-1, -1))
        })
        if (replaySrno >= 0) tuneReplay(Program(replaySrno, intent.getStringExtra("replayTitle") ?: "",
            intent.getStringExtra("replayShowtime") ?: "", intent.getLongExtra("replayStart", 0),
            intent.getLongExtra("replayEnd", 0), intent.getStringExtra("replayDesc") ?: "", catchup = true))
        else tune(index)
    }

    // ---------------------------------------------------------------- UI

    private fun control(res: Int, label: String?, desc: String, click: () -> Unit): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER; contentDescription = desc; focusSkin(px(14), N.FILL, 1.06f); setPadding(px(if (label == null) 0 else 24), 0, px(if (label == null) 0 else 24), 0)
        addView(icon(res, 24, N.TEXT, "p"), LinearLayout.LayoutParams(px(24), px(24)))
        if (label != null) addView(txt(label, 22, N.TEXT, 500, tag = "p"), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(12) })
        setOnClickListener { click() }
    }

    private fun buildOverlay() {
        logo = LogoBox(this, 64, 14)
        chName = txt("", 22, N.TEXT, 600); chNum = txt("", 20, N.MUTED, mono = true)
        star = icon(R.drawable.ic_star, 26, N.ACCENT)
        title = txt("", 52, N.TEXT, 600).apply { letterSpacing = -0.02f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        meta = txt("", 22, N.TEXT2); liveTag = liveBadge()
        tStart = txt("", 20, N.TEXT2, mono = true); tEnd = txt("", 20, N.TEXT2, mono = true); bar = Bar(this, px(3))

        val fav = control(R.drawable.ic_star_outline, "Favourite", "Toggle favourite") { toggleFav() }
        favIcon = fav.getChildAt(0) as ImageView; favLabel = fav.getChildAt(1) as TextView
        qualityBtn = control(R.drawable.ic_quality, "Quality", "Quality") { openQuality() }
        qualityLabel = (qualityBtn as LinearLayout).getChildAt(1) as TextView
        val audio = control(R.drawable.ic_audio, "Audio", "Audio") { openAudio() }
        val aspect = control(R.drawable.ic_aspect, "Fit", "Aspect ratio") { cycleAspect() }
        aspectLabel = aspect.getChildAt(1) as TextView
        val guide = control(R.drawable.ic_guide, "Guide", "Programme guide") { startActivity(Intent(this, GuideActivity::class.java).putExtra("id", channels[index].id)) }
        guideBtn = guide
        watchLiveBtn = control(R.drawable.ic_play, "Watch Live", "Watch live") { tune(index) }
        val last = control(R.drawable.ic_history, "Last", "Switch to last channel") { zapLast() }
        // Hold OK on a control to move it with Left/Right, same as the header tabs (Theme.kt's Header); the order
        // is remembered under its own key so it doesn't collide with "tabs".
        val controls = Order.arrange(listOf("Favourite" to fav, "Quality" to qualityBtn, "Audio" to audio, "Fit" to aspect,
            "Last" to last, "Guide" to guide, "Watch Live" to watchLiveBtn), "playerControls") { it.first }
        val row = LinearLayout(this).apply {
            noClip(); gravity = Gravity.CENTER_VERTICAL
            val names = HashMap<View, String>()
            fun fixMargins() = (0 until childCount).forEach { (getChildAt(it).layoutParams as LinearLayout.LayoutParams).marginStart = if (it == 0) 0 else px(16) }
            val mover = Mover(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, 0, { childCount }, { from, to ->
                val v = getChildAt(from); removeView(v); addView(v, to); fixMargins()
                Order.save("playerControls", (0 until childCount).mapNotNull { names[getChildAt(it)] })
            }, { }, px(14), { getChildAt(it) })
            controls.forEachIndexed { i, (label, v) ->
                names[v] = label
                v.setOnLongClickListener { mover.begin(this@PlayerActivity, indexOfChild(v)) }
                v.setOnKeyListener { _, code, e -> mover.key(indexOfChild(v), code, e) }
                addView(v, LinearLayout.LayoutParams(-2, px(64)).apply { if (i > 0) marginStart = px(16) })
            }
        }
        val close = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = rr(0x9907080A.toInt(), px(26)); setPadding(px(16), 0, px(22), 0)
            addView(icon(R.drawable.ic_left, 20, N.TEXT2), LinearLayout.LayoutParams(px(20), px(20)))
            addView(txt("Back to channels", 20, N.TEXT2), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(8) })
        }
        hud = FrameLayout(this).apply {
            noClip(); visibility = View.GONE
            addView(View(context).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0x9E000000.toInt(), 0xE6000000.toInt())) },
                FrameLayout.LayoutParams(-1, px(620), Gravity.BOTTOM))
            addView(close, FrameLayout.LayoutParams(-2, px(52)).apply { setMargins(px(96), px(54), 0, 0) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; noClip()
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(logo, LinearLayout.LayoutParams(px(64), px(64)))
                    addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(chName); addView(chNum) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(16) })
                    addView(star, LinearLayout.LayoutParams(px(26), px(26)).apply { marginStart = px(16) })
                })
                addView(title, LinearLayout.LayoutParams(px(1500), -2).apply { topMargin = px(26) })
                addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(liveTag); addView(meta, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(16) }) },
                    LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(22) })
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tStart); addView(bar, LinearLayout.LayoutParams(0, px(6), 1f).apply { setMargins(px(20), 0, px(20), 0) }); addView(tEnd)
                }, LinearLayout.LayoutParams(px(1500), -2).apply { topMargin = px(26) })
                addView(row, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(26) })
                addView(txt("▲ ▼ channels & guide, twice to zap   ·   OK controls   ·   Back to leave", 18, N.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(22) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM).apply { setMargins(px(96), 0, 0, px(54)) })
        }
    }

    private fun buildPanel() {
        panelTitle = txt("", 36, N.TEXT, 600)
        panelList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(context); adapter = PanelAdapter(); itemAnimator = null; noClip(); setPadding(px(6), px(6), px(6), px(6)) }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; noClip()
            background = rr(0xDB16191F.toInt(), px(24), 0x14FFFFFF, px(1)); setPadding(px(34), px(40), px(34), px(30))
            addView(panelTitle, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = px(24); marginStart = px(6) })
            addView(panelList, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    /** Up/Down's zapper: channels on the left (scroll to browse, OK/click to watch), that channel's today guide
     *  on the right (OK/click on a past programme plays its catch-up, on the live one watches it). */
    private fun buildZapper() {
        zapperChList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(context); adapter = ZapChAdapter(); noClip(); setPadding(px(16), px(16), px(16), px(40)) }
        zapperLogo = LogoBox(this, 56, 12); zapperName = txt("", 28, N.TEXT, 600); zapperNum = txt("", 22, N.MUTED, mono = true)
        zapperWatchLive = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; focusSkin(px(14), N.FILL, 1.03f); setPadding(px(20), 0, px(20), 0)
            addView(icon(R.drawable.ic_play, 24, N.TEXT, "p"), LinearLayout.LayoutParams(px(24), px(24)))
            addView(txt("Watch Live", 24, N.TEXT, 600, tag = "p"), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(12) })
            setOnClickListener { zapperCh?.let { playZap(it, null) } }
        }
        zapperEmpty = txt("No schedule available for this channel.", 22, N.MUTED).apply { visibility = View.GONE }
        zapperProgList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(context); adapter = ZapProgAdapter(); noClip(); setPadding(px(16), px(16), px(16), px(40)) }
        zapperGuideCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; noClip()
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(zapperLogo, LinearLayout.LayoutParams(px(56), px(56)))
                addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(zapperName); addView(zapperNum) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(16) })
            }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = px(20) })
            addView(zapperWatchLive, LinearLayout.LayoutParams(-1, px(68)).apply { bottomMargin = px(28) })
            // Not noClip(): it must clip its own children at its own top edge, or a focused row at the top of the
            // list -- scaled up slightly by focusSkin -- bleeds upward over the Watch Live row above it.
            addView(FrameLayout(context).apply { addView(zapperProgList, FrameLayout.LayoutParams(-1, -1)); addView(zapperEmpty, FrameLayout.LayoutParams(-2, -2)) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val card = LinearLayout(this).apply {
            noClip(); background = rr(N.GLASS, 0); setPadding(px(36), px(36), px(36), px(36))
            addView(zapperChList, LinearLayout.LayoutParams(px(460), -1))
            // A hairline between the two columns, so "channels" and "this channel's guide" read as two distinct
            // panels instead of one list that happens to change style partway across.
            addView(View(this@PlayerActivity).apply { setBackgroundColor(N.HAIR) }, LinearLayout.LayoutParams(px(2), -1).apply { marginStart = px(28) })
            addView(zapperGuideCol, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = px(28) })
        }
        zapperCard = card
        zapper = FrameLayout(this).apply {
            visibility = View.GONE; isClickable = true
            addView(View(context).apply { setBackgroundColor(0x80000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
            addView(card, FrameLayout.LayoutParams(px(1240), -1))
        }
    }

    private fun openZapper() {
        ui.removeCallbacks(hide); hud.visibility = View.GONE
        zapperChList.adapter?.notifyDataSetChanged()
        // Up/Down already waits 300ms before opening (see handleZapKey), so this shows up instantly rather than
        // adding its own animation on top -- any further delay here reads as lag, not polish, on a 1000+ channel list.
        zapper.alpha = 1f; zapper.visibility = View.VISIBLE
        zapperCard.translationX = 0f; zapperCard.alpha = 1f
        (zapperChList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, px(160))
        zapperChList.post { zapperChList.findViewHolderForAdapterPosition(index)?.itemView?.requestFocus() }
    }

    private fun closeZapper() {
        zapper.animate().alpha(0f).setDuration(150).withEndAction { zapper.visibility = View.GONE }.start()
        zapperCard.animate().translationX(px(24).toFloat()).setDuration(150).withEndAction { zapperCard.translationX = 0f }.start()
        if (barVisible) bump()
    }

    /** The right column follows whichever channel is focused on the left, not whichever is actually playing. */
    private fun loadZapperGuide(ch: Channel) {
        if (zapperCh?.id == ch.id) return
        zapperCh = ch; zapperPrograms = emptyList(); zapperProgList.adapter?.notifyDataSetChanged()
        zapperLogo.bind(ch); zapperName.text = Catalog.label(ch); zapperNum.text = Catalog.numberOf(ch.id).toString()
        zapperGuideCol.animate().cancel(); zapperGuideCol.alpha = 0.35f; zapperGuideCol.animate().alpha(1f).setDuration(180).start()
        Epg.load(ch.id, 0) { list ->
            if (zapperCh?.id != ch.id) return@load
            zapperPrograms = list.sortedBy { it.start }
            zapperEmpty.visibility = if (zapperPrograms.isEmpty()) View.VISIBLE else View.GONE
            zapperProgList.adapter?.notifyDataSetChanged()
            // The live (or next) programme leads the list, at the very top; past ones scroll up out of view.
            val now = System.currentTimeMillis()
            val liveIdx = zapperPrograms.indexOfFirst { now < it.end }.coerceAtLeast(0)
            (zapperProgList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(liveIdx, 0)
        }
    }

    /** Plays [ch] live, or [p]'s catch-up on it, switching the zap index to it first if it wasn't already playing. */
    private fun playZap(ch: Channel, p: Program?) {
        val i = channels.indexOfFirst { it.id == ch.id }; if (i < 0) return
        fun go() { closeZapper(); if (p != null) { if (i != index) lastIndex = index; index = i; tuneReplay(p) } else tune(i) }
        if (replay != null) confirmSwitchToLive { go() } else go()
    }

    private inner class ZapChAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = channels.size
        override fun onCreateViewHolder(parent: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val c = this@PlayerActivity
            val num = c.txt("", 22, N.MUTED, mono = true, tag = "s"); val logo = LogoBox(c, 48, 10)
            val name = c.txt("", 24, N.TEXT, 600, tag = "p").apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            val now = c.txt("", 20, N.MUTED, tag = "s").apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            val live = c.liveBadge()
            val row = LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(px(16), 0, px(16), 0); focusSkin(px(14), Color.TRANSPARENT, 1.03f)
                layoutParams = RecyclerView.LayoutParams(-1, px(88)).apply { bottomMargin = px(10) }
                addView(num, LinearLayout.LayoutParams(px(44), -2)); addView(logo, LinearLayout.LayoutParams(px(48), px(48)).apply { marginEnd = px(16) })
                addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(now) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(live, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(8) })
            }
            val refs = arrayOf<Any?>(num, logo, name, now, live, null)
            row.tag = refs
            val skin = row.onFocusChangeListener
            row.setOnFocusChangeListener { x, f -> skin.onFocusChange(x, f); if (f) (refs[5] as? Channel)?.let { loadZapperGuide(it) } }
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
            val ch = channels[p]; val row = h.itemView
            @Suppress("UNCHECKED_CAST") val v = row.tag as Array<Any?>
            v[5] = ch
            (v[0] as TextView).text = Catalog.numberOf(ch.id).toString(); (v[1] as LogoBox).bind(ch)
            (v[2] as TextView).text = Catalog.label(ch); (v[3] as TextView).text = langName(ch.lang) + if (ch.hd) " · HD" else ""
            (v[4] as View).visibility = if (ch.id == channels[index].id) View.VISIBLE else View.GONE
            Epg.load(ch.id) { list -> if (channels.getOrNull(p)?.id != ch.id) return@load; Epg.now(list)?.let { (v[3] as TextView).text = it.title } }
            row.setOnClickListener { playZap(ch, null) }
        }
    }

    private inner class ZapProgAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = zapperPrograms.size
        override fun onCreateViewHolder(parent: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val c = this@PlayerActivity
            val title = c.txt("", 24, N.TEXT, 500, tag = "p").apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            val time = c.txt("", 20, N.MUTED, tag = "s", mono = true)
            // Not tagged "a": that convention swaps the text to the same accent blue as this pill's own fill when idle, erasing it.
            val pill = c.txt("", 18, N.INK, 700).apply { background = rr(N.ACCENT, px(10)); setPadding(px(12), px(4), px(12), px(4)) }
            val row = LinearLayout(c).apply {
                // Idle rows keep a faint card fill (the channel list stays flat text): the schedule side reads as
                // a list of entries at a glance, not just type that happens to line up, and the two columns read
                // as two different kinds of list rather than one plain one.
                gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), 0, px(20), 0); focusSkin(px(14), N.FILL, 1.03f)
                layoutParams = RecyclerView.LayoutParams(-1, px(80)).apply { bottomMargin = px(12) }
                addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(time) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(pill, LinearLayout.LayoutParams(-2, -2))
            }
            row.tag = arrayOf<Any?>(title, time, pill, null)
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
            val prog = zapperPrograms[p]; val ch = zapperCh ?: return
            @Suppress("UNCHECKED_CAST") val v = h.itemView.tag as Array<Any?>
            v[3] = prog
            val now = System.currentTimeMillis()
            val airing = now in prog.start until prog.end; val past = prog.end <= now
            val action = blockAction(prog, airing, past)
            val unavailable = action == BlockAction.UNAVAILABLE
            (v[0] as TextView).text = prog.title; (v[0] as TextView).setTextColor(if (unavailable) N.DIM else N.TEXT)
            (v[1] as TextView).text = "${fmt(prog.start)} – ${fmt(prog.end)}"; (v[1] as TextView).setTextColor(if (unavailable) N.DIM else N.MUTED)
            h.itemView.alpha = if (unavailable) 0.5f else 1f
            (v[2] as TextView).apply {
                visibility = if (action == BlockAction.LIVE) View.VISIBLE else if (action == BlockAction.CATCHUP) View.VISIBLE else View.GONE
                text = if (action == BlockAction.LIVE) "LIVE" else "CATCH UP"
            }
            h.itemView.setOnClickListener {
                when (action) {
                    BlockAction.LIVE -> playZap(ch, null)
                    BlockAction.CATCHUP -> playZap(ch, prog)
                    BlockAction.UNAVAILABLE -> toastPill("Catch-up isn't available for this programme", R.drawable.ic_info)
                    BlockAction.SELECT -> {}
                }
            }
        }
    }

    private fun buildError() {
        errTitle = txt("", 40, N.TEXT, 600); errMsg = txt("", 22, N.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) }
        retryBtn = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(14), N.FILL, 1.04f); setPadding(px(32), 0, px(32), 0)
            addView(txt("Try again", 24, N.TEXT, 600, tag = "p")); setOnClickListener { hideError(); retries = 0; tune(index) }
        }
        val close = LinearLayout(this).apply {
            gravity = Gravity.CENTER; focusSkin(px(14), N.FILL, 1.04f); setPadding(px(32), 0, px(32), 0)
            addView(txt("Back to channels", 24, N.TEXT, 500, tag = "p")); setOnClickListener { finish() }
        }
        errorCard = FrameLayout(this).apply {
            visibility = View.GONE; setBackgroundColor(0xF207080A.toInt()); isClickable = true
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; noClip()
                addView(FrameLayout(context).apply { background = rr(N.SURFACE, px(60)); addView(icon(R.drawable.ic_warning, 56, N.MUTED), FrameLayout.LayoutParams(px(56), px(56), Gravity.CENTER)) }, LinearLayout.LayoutParams(px(120), px(120)))
                addView(errTitle, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(32) })
                addView(errMsg, LinearLayout.LayoutParams(px(760), -2).apply { topMargin = px(14) })
                addView(LinearLayout(context).apply {
                    noClip(); addView(retryBtn, LinearLayout.LayoutParams(-2, px(68)))
                    addView(close, LinearLayout.LayoutParams(-2, px(68)).apply { marginStart = px(20) })
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(40) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
    }

    private fun showError(t: String, m: String) {
        errTitle.text = t; errMsg.text = m; errorCard.visibility = View.VISIBLE; retryBtn.requestFocus()
        ui.removeCallbacks(hide); hud.visibility = View.GONE; panel.visibility = View.GONE
    }

    private fun hideError() { errorCard.visibility = View.GONE }

    // ---------------------------------------------------------------- info hud

    private fun refreshProgress() {
        if (replay != null) { val d = player.duration; bar.progress = if (d > 0) player.currentPosition.toFloat() / d else 0f; return }
        val p = program ?: return
        bar.progress = (System.currentTimeMillis() - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)
    }

    private fun setMeta(s: String) { meta.text = s }

    private fun selectedVideoHeight(): Int? {
        val o = player.trackSelectionParameters.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO } ?: return null
        return videoTracks().firstOrNull { it.group == o.mediaTrackGroup && o.trackIndices.contains(it.index) }?.format?.height
    }

    private fun updateLabels() {
        if (!::qualityLabel.isInitialized) return
        (liveTag as TextView).text = if (replay != null) "CATCH UP" else "LIVE"
        val h = selectedVideoHeight()
        qualityLabel.text = "Quality: " + (if (h != null && h > 0) "${h}p" else "Auto")
        aspectLabel.text = modes[mode].second
        guideBtn.visibility = if (channels[index].url.isEmpty()) View.VISIBLE else View.GONE // free channels have no guide
        watchLiveBtn.visibility = if (replay != null) View.VISIBLE else View.GONE
        val fav = Catalog.isFav(channels[index].id)
        favIcon.setImageResource(if (fav) R.drawable.ic_star else R.drawable.ic_star_outline); favIcon.tag = if (fav) "a" else "p"; favIcon.setColorFilter(if (fav) N.ACCENT else N.TEXT)
        favLabel.text = if (fav) "Favourited" else "Favourite"; star.visibility = if (fav) View.VISIBLE else View.GONE
    }

    /** Fills and shows the hud, then hides it after 7s. [focus] moves the remote onto the controls. */
    private fun showInfo(focus: Boolean = false) {
        val ch = channels[index]; val p = program
        logo.bind(ch); chName.text = Catalog.label(ch); chNum.text = Catalog.numberOf(ch.id).toString()
        title.text = p?.title ?: Catalog.label(ch)
        meta.text = listOfNotNull(langName(ch.lang), if (ch.hd) "HD" else null, p?.let { "Until ${fmt(it.end)}" }, upcoming?.let { "Next: ${it.title}" }).joinToString("  ·  ")
        tStart.text = p?.let { fmt(it.start) } ?: ""; tEnd.text = p?.let { fmt(it.end) } ?: ""
        bar.visibility = if (p != null) View.VISIBLE else View.INVISIBLE; refreshProgress(); updateLabels(); reveal(false)
        if (focus) qualityBtn.requestFocus()
    }

    private fun showLoading() {
        val ch = channels[index]
        logo.bind(ch); chName.text = Catalog.label(ch); chNum.text = Catalog.numberOf(ch.id).toString(); title.text = Catalog.label(ch); meta.text = "Loading…"
        tStart.text = ""; tEnd.text = ""; bar.progress = 0f; updateLabels(); reveal(true)
    }

    private fun reveal(sticky: Boolean) {
        ui.removeCallbacks(hide); ui.removeCallbacks(tick)
        hud.animate().cancel(); hud.alpha = 1f; hud.visibility = View.VISIBLE
        ui.postDelayed(tick, 15_000)
        if (!sticky) ui.postDelayed(hide, 7000)
    }

    private fun bump() { if (barVisible && !panelOpen) { ui.removeCallbacks(hide); ui.postDelayed(hide, 7000) } }

    // ---------------------------------------------------------------- side sheet

    private fun openPanel(heading: String, items: List<Item>, pick: (Int) -> Unit) {
        panelTitle.text = heading; panelItems = items; panelPick = pick
        panelList.adapter?.notifyDataSetChanged()
        ui.removeCallbacks(hide); panel.visibility = View.VISIBLE
        panel.slideIn(px(40), 240)
        val sel = items.indexOfFirst { it.checked }.coerceAtLeast(0)
        (panelList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(sel, px(120))
        panelList.post { panelList.findViewHolderForAdapterPosition(sel)?.itemView?.requestFocus() }
    }

    private fun closePanel() {
        panel.animate().alpha(0f).translationX(px(24).toFloat()).setDuration(150).withEndAction { panel.visibility = View.GONE; panel.translationX = 0f }.start()
        if (barVisible) { qualityBtn.requestFocus(); bump() }
    }

    private fun videoTracks(): List<Track> = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { Track(g.mediaTrackGroup, it, g.getTrackFormat(it)) } }
        .sortedWith(compareByDescending<Track> { it.format.height }.thenByDescending { it.format.bitrate })
        .distinctBy { if (it.format.height > 0) it.format.height else it.format.bitrate }

    private fun openQuality() {
        val tracks = videoTracks()
        val o = player.trackSelectionParameters.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
        val items = listOf(Item("Auto", "Adapts to your connection", o == null)) + tracks.map { t ->
            val mbps = if (t.format.bitrate > 0) "%.1f Mbps".format(t.format.bitrate / 1_000_000.0) else ""
            Item(if (t.format.height > 0) "${t.format.height}p" else mbps, if (t.format.height > 0) mbps else "",
                o != null && o.mediaTrackGroup == t.group && o.trackIndices.contains(t.index))
        }
        openPanel("Quality", items) { i ->
            val params = player.trackSelectionParameters.buildUpon()
            player.trackSelectionParameters = if (i == 0) params.clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                else params.setOverrideForType(TrackSelectionOverride(tracks[i - 1].group, tracks[i - 1].index)).build()
            closePanel(); updateLabels()
        }
    }

    private fun openAudio() {
        val tracks = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { Triple(g.mediaTrackGroup, it, g.getTrackFormat(it)) } }
        val selected = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
        val items = tracks.mapIndexed { n, (_, _, f) ->
            val name = f.language?.takeIf { it.isNotEmpty() && it != "und" }?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH) } ?: f.label ?: "Track ${n + 1}"
            Item(name, listOfNotNull(f.channelCount.takeIf { it > 0 }?.let { "$it ch" }, f.codecs).joinToString("  ·  "), selected.contains(f))
        }
        if (items.isEmpty()) { setMeta("No alternative audio tracks on this channel"); reveal(false); return }
        openPanel("Audio", items) { i ->
            audioKey(tracks[i].third).takeIf { it.isNotEmpty() }?.let { Store.setAudioPref(channels[index].id, it) } // remembered for this channel
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(tracks[i].first, tracks[i].second)).build()
            closePanel()
        }
    }

    private fun audioKey(f: androidx.media3.common.Format) = f.language?.takeIf { it.isNotEmpty() && it != "und" } ?: f.label ?: ""

    /** Re-selects the audio language the user last chose on this channel, once its tracks are known. */
    private fun applySavedAudio() {
        val ch = channels[index]
        if (audioDone == ch.id) return
        val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (groups.isEmpty()) return
        audioDone = ch.id
        val pref = Store.audioPref(ch.id).ifEmpty { return }
        for (g in groups) for (i in 0 until g.length) {
            if (!g.isTrackSupported(i) || audioKey(g.getTrackFormat(i)) != pref) continue
            if (!g.isTrackSelected(i)) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
            return
        }
    }

    private fun cycleAspect() { mode = (mode + 1) % modes.size; pv.resizeMode = modes[mode].first; updateLabels(); bump() }

    private fun toggleFav() {
        Catalog.toggleFav(channels[index].id); updateLabels(); bump()
        favIcon.pop(); favToast(Catalog.isFav(channels[index].id))
    }

    private inner class PanelAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = panelItems.size
        override fun onCreateViewHolder(parent: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val c = this@PlayerActivity
            val label = c.txt("", 22, N.TEXT, 600, tag = "p"); val sub = c.txt("", 18, N.MUTED, tag = "s"); val check = c.icon(R.drawable.ic_check, 26, N.ACCENT, "a")
            val row = LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), 0, px(20), 0); focusSkin(px(14), Color.TRANSPARENT, 1.03f)
                layoutParams = RecyclerView.LayoutParams(-1, px(72)).apply { bottomMargin = px(8) }
                addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(label); addView(sub) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(check, LinearLayout.LayoutParams(px(26), px(26)))
            }
            row.tag = arrayOf<View>(label, sub, check)
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
            val it = panelItems[p]; @Suppress("UNCHECKED_CAST") val v = h.itemView.tag as Array<View>
            (v[0] as TextView).text = it.label
            (v[1] as TextView).apply { text = it.sub; visibility = if (it.sub.isEmpty()) View.GONE else View.VISIBLE }
            v[2].visibility = if (it.checked) View.VISIBLE else View.INVISIBLE
            h.itemView.setOnClickListener { panelPick(h.bindingAdapterPosition) }
        }
    }

    // ---------------------------------------------------------------- playback

    /** Why a channel might be silent: no audio track in the stream, none the device can decode, none selected, or nothing reaching the output. */
    private fun audioStatus(): String {
        val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (groups.isEmpty()) return "NO_AUDIO_TRACK"
        val fmts = groups.flatMap { g -> (0 until g.length).map { g.getTrackFormat(it) to g.isTrackSupported(it) } }
        if (fmts.none { it.second }) return "UNSUPPORTED:" + fmts.joinToString(",") { it.first.sampleMimeType ?: "?" }
        if (groups.none { it.isSelected }) return "NOT_SELECTED"
        val f = player.audioFormat ?: return "NO_AUDIO_OUTPUT"
        return "OK:${f.sampleMimeType}${f.codecs?.let { "/$it" } ?: ""} ${f.channelCount}ch"
    }
    private fun logAudio() { val ch = channels[index]; RemoteLog.i("audio [${index + 1}/${channels.size}] ${ch.name} (${ch.id}${if (ch.url.isNotEmpty()) ", free" else ""}) state=${player.playbackState}: ${audioStatus()}") }

    /** A few seconds after playback starts: a stream that carries no audio track at all says so, instead of just being silent. */
    private val audioCheck = Runnable { noAudio.visibility = if (player.playbackState == Player.STATE_READY && audioStatus() == "NO_AUDIO_TRACK") View.VISIBLE else View.GONE }

    private fun newPlayer(): ExoPlayer = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
        // start playing after 1s of media instead of the 2.5s default
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_000, 2_000).build()).build().apply {
        playWhenReady = true
        addListener(object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                val http = e.cause as? HttpDataSource.InvalidResponseCodeException
                RemoteLog.e("player error ${e.errorCodeName}: ${e.cause} uri=${http?.dataSpec?.uri?.let { it.host + it.path }}")
                // Widevine key/session races right after a channel switch (confirmed live: ERROR_CODE_DRM_SYSTEM_ERROR,
                // "Crypto key not available") are transient -- a fresh DRM session a beat later usually gets the key fine.
                // Give those more attempts, with a short delay so the device's DRM stack has time to settle, before
                // giving up on a channel that's actually fine.
                val drm = e.errorCode in DRM_ERROR_CODES
                val decoderStuck = e.errorCode in DECODER_ERROR_CODES
                val maxRetries = if (drm) 5 else 2
                val delay = if (drm) 600L else 0L
                if (decoderStuck) recreatePlayer() // the stuck codec lives in this player instance; a fresh one starts clean
                val replaying = replay
                if (replaying != null) { // a catch-up stream that "resolved" OK but won't actually play: retry it, then give up on catch-up, not on live
                    if (retries++ < maxRetries) { setMeta("Reconnecting…"); reveal(true); ui.postDelayed({ tuneReplay(replaying) }, delay) }
                    else showError("Catch-up unavailable", "${replaying.title} can't be played back right now. Try watching live instead.")
                    return
                }
                // Live token/edge expiry: re-resolve the URL a couple of times instead of dying.
                ready.remove(channels[index].id) // its URL may be what expired
                if (retries++ < maxRetries) { setMeta("Reconnecting…"); reveal(true); ui.postDelayed({ tune(index) }, delay) }
                else { Catalog.markBad(channels[index].id); showError("Playback error", "The stream stopped (${e.errorCodeName}). Check your connection and try again.") }
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { updateLabels(); applySavedAudio(); if (audioStatus() != "NO_AUDIO_TRACK") noAudio.visibility = View.GONE }
            override fun onPlaybackStateChanged(s: Int) {
                if (s == Player.STATE_READY) { Catalog.clearBad(channels[index].id); ui.removeCallbacks(audioCheck); ui.postDelayed(audioCheck, 3_000) }
                if (s == Player.STATE_READY && tuneAt != 0L) { RemoteLog.d("first frame ready ${System.currentTimeMillis() - tuneAt} ms after tune"); tuneAt = 0L }
            }
        })
        addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioCodecError(t: AnalyticsListener.EventTime, e: Exception) { RemoteLog.w("audio codec error on ${channels[index].name}: $e") }
            override fun onAudioSinkError(t: AnalyticsListener.EventTime, e: Exception) { RemoteLog.w("audio sink error on ${channels[index].name}: $e") }
        })
    }

    /** Swaps in a fresh ExoPlayer, releasing the one whose decoder just wedged. [tune]/[tuneReplay], called right after by the caller, picks up [player] fresh. */
    private fun recreatePlayer() {
        RemoteLog.w("recreating player after a stuck decoder on ${channels.getOrNull(index)?.name}")
        player.release()
        player = newPlayer()
        pv.player = player
    }

    private fun tune(i: Int) {
        ui.removeCallbacks(audioCheck); noAudio.visibility = View.GONE
        val newIndex = (i + channels.size) % channels.size
        if (newIndex != index) lastIndex = index
        index = newIndex
        val ch = channels[index]; val g = ++gen
        if (ch.id != lastId) {
            retries = 0
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        }
        if (ch.lang <= 0) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguages().build() // free channels: drop the previous channel's preference
        if (ch.lang > 0) { // no saved choice: prefer the channel's own language, then the user's chosen ones
            val prefer = (listOfNotNull(LANG_CODES[ch.lang]) + Store.langs.mapNotNull { LANG_CODES[it] }).distinct()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguages(*prefer.toTypedArray()).build()
        }
        hideError(); lastId = ch.id; program = null; upcoming = null; replay = null
        if (Catalog.isNoPlan(ch.id)) {
            showError("No eligible plan", "${ch.name} isn't included in your current Jio plan. Recharge or upgrade your Jio subscription, then use Settings > Refresh channels.")
            return
        }
        tuneAt = System.currentTimeMillis()
        if (audit) { ui.removeCallbacks(auditNext); ui.postDelayed(auditNext, 8_000) }
        showLoading()
        Thread {
            try {
                val free = ch.url.isNotEmpty() // third-party stream: never send Jio tokens to it
                val r = ready.remove(ch.id)?.takeIf { System.currentTimeMillis() - it.at < 90_000 } ?: Streams.resolve(ch)
                val cur = r.cur; val nxt = r.nxt; val play = r.play
                runOnUiThread {
                    if (g != gen) return@runOnUiThread
                    program = cur; upcoming = nxt; Catalog.pushRecent(ch.id)
                    player.setMediaSource(Streams.source(ch, play, cur?.srno ?: 0))
                    player.prepare()
                    showInfo()
                    prefetch(index + 1); prefetch(index - 1)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (g == gen && ch.url.isEmpty() && Api.sessionExpired) { showError("Session expired", "Sign in again to watch your Jio channels."); askSignIn() }
                    else if (g == gen) showError("Channel unavailable", when {
                        ch.url.isNotEmpty() -> "${ch.name} can't be played right now. Free streams go offline often, so try another channel."
                        Api.authFailed(e.message) -> "Couldn't renew your Jio session. Check your connection and try again."
                        else -> "${ch.name} can't be played right now. It may not be part of your plan, or the broadcaster is off air."
                    } + "\n(${e.message?.take(90)})")
                }
            }
        }.start()
    }

    /** Plays a past programme's catch-up stream on the current channel, instead of resolving what's live. */
    private fun tuneReplay(p: Program) {
        ui.removeCallbacks(audioCheck); noAudio.visibility = View.GONE
        val ch = channels[index]; val g = ++gen
        if (ch.id != lastId) {
            retries = 0
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        }
        if (ch.lang <= 0) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguages().build()
        if (ch.lang > 0) {
            val prefer = (listOfNotNull(LANG_CODES[ch.lang]) + Store.langs.mapNotNull { LANG_CODES[it] }).distinct()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguages(*prefer.toTypedArray()).build()
        }
        hideError(); lastId = ch.id; program = p; upcoming = null; replay = p
        tuneAt = System.currentTimeMillis()
        showLoading()
        Thread {
            try {
                val r = Streams.resolveCatchup(ch, p)
                runOnUiThread {
                    if (g != gen) return@runOnUiThread
                    player.setMediaSource(Streams.source(ch, r.play, p.srno))
                    player.prepare()
                    showInfo()
                    prefetch(index + 1); prefetch(index - 1)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (g == gen) showError("Catch-up unavailable", "${p.title} can't be played back right now. Try watching live instead.\n(${e.message?.take(90)})")
                }
            }
        }.start()
    }

    /** Warms the next/previous Jio channel so a channel change doesn't wait on two round trips. */
    private fun prefetch(i: Int) {
        val ch = channels[(i + channels.size) % channels.size]
        if (ch.url.isNotEmpty() || ready[ch.id]?.let { System.currentTimeMillis() - it.at < 60_000 } == true) return
        ready.values.removeAll { System.currentTimeMillis() - it.at > 90_000 }
        prefetcher.execute { try { ready[ch.id] = Streams.resolve(ch) } catch (_: Exception) { } }
    }

    /** Zaps to channel index [i]; while watching catch-up, asks first so an accidental press can't lose the viewer's place. */
    private fun zap(i: Int) { if (replay != null) confirmSwitchToLive { tune(i) } else tune(i) }

    /** LAST: zaps back to the previously-watched channel, same as a real remote's "last channel" button. */
    private fun zapLast() { if (lastIndex in channels.indices) zap(lastIndex) }

    /** A single Up/Down opens the zapper, after a short wait; a second press the same way within it zaps directly instead. */
    private fun handleZapKey(dir: Int) {
        if (zapPressDir == dir) { ui.removeCallbacks(zapOpen); zapPressDir = 0; zap(index + dir) }
        else { zapPressDir = dir; ui.removeCallbacks(zapOpen); ui.postDelayed(zapOpen, 300) }
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (panelOpen || errorShown || zapperOpen) return super.onKeyDown(code, e) // let the sheet / zapper / error buttons handle focus movement
        bump()
        return when (code) {
            // Up/Down open the channel + guide zapper instead of changing the channel outright. The remote's CH +/- still zap directly.
            KeyEvent.KEYCODE_DPAD_UP -> { handleZapKey(-1); true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { handleZapKey(1); true }
            KeyEvent.KEYCODE_CHANNEL_UP -> { zap(index - 1); true }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(index + 1); true }
            KeyEvent.KEYCODE_LAST_CHANNEL -> { zapLast(); true }
            // Reaching here means no focused control took the key: bring the hud up and focus its controls.
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { showInfo(focus = true); true }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (!barVisible) { showInfo(focus = true); true } else super.onKeyDown(code, e)
            KeyEvent.KEYCODE_PROG_RED -> if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) { audit = true; RemoteLog.i("audio audit started at ${channels[index].name}"); tune(index); true } else super.onKeyDown(code, e) // debug builds only
            else -> super.onKeyDown(code, e)
        }
    }

    // Every exit path (back, "Back to channels", an error screen) ends here, so the caller's list can focus
    // whichever channel was actually left on -- the zapped-to one, not just the one originally tapped to get in.
    override fun finish() {
        if (index in channels.indices) setResult(RESULT_OK, Intent().putExtra("id", channels[index].id))
        super.finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            zapperOpen -> closeZapper()
            panelOpen -> closePanel()
            errorShown -> finish()
            barVisible -> { ui.removeCallbacks(hide); hud.visibility = View.GONE }
            else -> super.onBackPressed()
        }
    }

    override fun onStop() { super.onStop(); player.pause() }
    override fun onStart() { super.onStart(); if (::player.isInitialized) player.play() }
    override fun onDestroy() { super.onDestroy(); prefetcher.shutdownNow(); ui.removeCallbacksAndMessages(null); if (::player.isInitialized) player.release() }
}
