package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/**
 * Vistaar for Android phone: the live player. Port of M5 (portrait). Reuses Streams.resolve()/source() -- the same
 * DRM/HLS/DASH logic the TV player and preview panel already use -- rather than inventing a second playback path;
 * only the DRM-retry/decoder-rebuild policy below is trimmed from PlayerActivity's (no catch-up here, live only).
 */
class PhonePlayerActivity : Activity() {
    private val DRM_ERROR_CODES = setOf(
        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED, PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED, PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED, PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
        PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR, PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED, PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
    )
    private val DECODER_ERROR_CODES = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    )

    private var channels: List<Channel> = emptyList()
    private var index = 0
    private var gen = 0
    private var retries = 0
    private var program: Program? = null
    private var upNext: Program? = null
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var player: ExoPlayer
    private lateinit var pv: PlayerView
    private lateinit var art: ArtView
    private lateinit var logo: PhoneLogo
    private lateinit var name: TextView
    private lateinit var num: TextView
    private lateinit var fav: ImageView
    private lateinit var progTitle: TextView
    private lateinit var progMeta: TextView
    private lateinit var liveBadge: View
    private lateinit var bar: Bar
    private lateinit var upNextRow: LinearLayout
    private lateinit var upNextTitle: TextView
    private lateinit var upNextEnd: TextView
    private lateinit var others: LinearLayout
    private lateinit var errorCard: FrameLayout
    private lateinit var errMsg: TextView
    private lateinit var audioSheet: FrameLayout
    private lateinit var audioSheetCard: View
    private lateinit var audioSheetTitle: TextView
    private lateinit var audioList: LinearLayout
    private lateinit var video: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var topRow: View
    private lateinit var bottomRow: View
    private lateinit var lockBtn: View
    private lateinit var centerRow: View
    private lateinit var chNumBig: TextView
    private var locked = false
    private var manualQuality = false
    private lateinit var gestureIndicator: TextView
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var gestureMode = 0 // 0=undecided, 1=volume (left side), 2=brightness (right side)
    private var gestureStartX = 0f; private var gestureStartY = 0f
    private var gestureVolStart = 0; private var gestureBriStart = 0f

    private fun newPlayer(): ExoPlayer = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_000, 2_000).build()).build().apply {
            playWhenReady = true; volume = 1f
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { art.animate().alpha(0f).setDuration(200).start() }
                override fun onPlayerError(e: PlaybackException) {
                    val http = e.cause as? HttpDataSource.InvalidResponseCodeException
                    RemoteLog.e("phone player error ${e.errorCodeName}: ${e.cause} http=${http?.responseCode}")
                    val g = gen
                    if (e.errorCode in DECODER_ERROR_CODES) { recreatePlayer(); return }
                    if (e.errorCode in DRM_ERROR_CODES && retries++ < 4) { ui.postDelayed({ if (g == gen) tune(index) }, 600); return }
                    showError("${channels.getOrNull(index)?.name ?: "This channel"} can't be played right now. Check your connection and try again.")
                }
            })
        }

    private fun recreatePlayer() {
        player.release(); player = newPlayer(); pv.player = player; retries = 0; tune(index)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        val want = intent.getLongExtra("id", -1)
        val ids = intent.getLongArrayExtra("ids")
        channels = if (ids != null) { val byId = (Catalog.all + Free.shown + Custom.shown).associateBy { it.id }; ids.toList().mapNotNull { byId[it] } }
            else Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }
        index = channels.indexOfFirst { it.id == want }.coerceAtLeast(0)
        if (channels.isEmpty()) { finish(); return }

        player = newPlayer()
        art = ArtView(this)
        // PlayerView defaults to a SurfaceView, which real Jio channels need: their Widevine L1 (hardware-secure)
        // session only initializes against a secure surface, and a TextureView can't provide one -- confirmed on
        // this device (ERROR_CODE_DECODER_INIT_FAILED on OMX.MTK.VIDEO.DECODER.AVC.secure, in an endless retry/
        // recreate loop) when this was briefly switched to TextureView to fix the backdrop art not showing
        // through while loading. Hiding pv itself doesn't work either: INVISIBLE/GONE on a SurfaceView tears down
        // its underlying surface, so there's nothing to render onto and onRenderedFirstFrame never fires at all
        // (confirmed: playback reached STATE_READY/isPlaying=true with the video area still solid black) -- a
        // SurfaceView has to stay visible to decode anything. So pv stays visible underneath from the start, and
        // art (not pv) is what fades out once a frame actually renders.
        pv = PlayerView(this).apply { useController = false; player = this@PhonePlayerActivity.player }

        val back = tapCircle(48, picon(R.drawable.ic_left, 22)).apply {
            setOnClickListener { if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else finishPhone() }
        }
        liveBadge = ptxt("LIVE", 10, N.TEXT, 700).apply { setPadding(dp(6), dp(1), dp(6), dp(1)); background = rr(N.LIVE, dp(5)) }
        bar = Bar(this, dp(2))

        val fullBtn = tapCircle(44, picon(R.drawable.ic_fullscreen, 18)).apply { setOnClickListener { requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE } }
        // A gear in the video's own control row, next to fullscreen -- same spot YouTube puts quality/settings --
        // instead of a pill buried in the scrollable info below the video.
        val qualityBtn = tapCircle(44, picon(R.drawable.ic_quality, 18)).apply { setOnClickListener { openQuality() } }
        lockBtn = tapCircle(44, picon(R.drawable.ic_lock, 18)).apply { visibility = View.GONE; setOnClickListener { locked = !locked; applyLock() } }
        chNumBig = ptxt("", 28, N.TEXT, 600, mono = true).apply { gravity = Gravity.CENTER_HORIZONTAL }
        centerRow = LinearLayout(this).apply {
            visibility = View.GONE; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(chNumBig)
        }

        // lockBtn used to be a separate sibling pinned to this same top-right corner on its own -- harmless in
        // portrait, where it's GONE, but in landscape (where it's shown) it landed exactly on top of the row's
        // other end, both anchored to the same edge. Making it topRow's own last child keeps it in that row's flow instead.
        topRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; addView(back); addView(View(this@PhonePlayerActivity), LinearLayout.LayoutParams(0, 0, 1f)); addView(lockBtn) }
        bottomRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(liveBadge); addView(bar, LinearLayout.LayoutParams(0, dp(3), 1f).apply { marginStart = dp(10); marginEnd = dp(10) })
            addView(qualityBtn); addView(fullBtn, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(4) })
        }
        gestureIndicator = ptxt("", 15, N.TEXT, 600).apply {
            visibility = View.GONE; background = rr(0x99000000.toInt(), dp(12)); setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        video = FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(pv, FrameLayout.LayoutParams(-1, -1))
            addView(art, FrameLayout.LayoutParams(-1, -1))
            addView(View(this@PhonePlayerActivity).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x8C000000.toInt(), 0, 0, 0x99000000.toInt())) }, FrameLayout.LayoutParams(-1, -1))
            addView(topRow, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(40) })
            addView(centerRow, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            addView(gestureIndicator, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            addView(bottomRow, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(16), 0, dp(16), dp(10)) })
            layoutParams = LinearLayout.LayoutParams(-1, dp(260))
            setOnTouchListener { v, e -> onVideoTouch(v, e) }
        }

        logo = PhoneLogo(this, 44, 12); name = ptxt("", 15, N.TEXT, 600); num = ptxt("", 12, N.MUTED, mono = true)
        fav = picon(R.drawable.ic_star_outline, 22, N.TEXT)
        progTitle = ptxt("", 24, N.TEXT, 600)
        progMeta = ptxt("", 14, N.MUTED)
        upNextTitle = ptxt("", 14, N.TEXT, 500)
        upNextEnd = ptxt("", 12, N.MUTED, mono = true)
        others = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        upNextRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = rr(0xFF111318.toInt(), dp(16))
            addView(ptxt("UP NEXT", 11, N.DIM, 600)); addView(upNextTitle, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) }); addView(upNextEnd)
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(24))
            addView(LinearLayout(this@PhonePlayerActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(logo, LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(LinearLayout(this@PhonePlayerActivity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(num) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
                addView(tapCircle(48, fav).apply { background = rr(0x14FFFFFF, dp(24)); setOnClickListener { toggleFav() } })
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
            addView(progTitle, LinearLayout.LayoutParams(-1, -2))
            addView(progMeta, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            // Plain pills with no icon, border, or tap feedback read as inert labels, not buttons -- a leading
            // icon plus the ripple() every other tappable row on this screen already has fixes both.
            fun pillBtn(label: String, iconRes: Int, onClick: () -> Unit) = LinearLayout(this@PhonePlayerActivity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(16), 0)
                background = rr(N.SURFACE, dp(20)); clipRound(dp(20)); setOnClickListener { onClick() }; ripple()
                addView(picon(iconRes, 16, N.TEXT2), LinearLayout.LayoutParams(dp(16), dp(16)))
                addView(ptxt(label, 14, N.TEXT, 500), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
                layoutParams = LinearLayout.LayoutParams(-2, dp(40))
            }
            addView(LinearLayout(this@PhonePlayerActivity).apply {
                addView(pillBtn("Audio", R.drawable.ic_audio) { openAudio() }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10) })
                addView(pillBtn("Guide", R.drawable.ic_guide) { goPhone(Intent(this@PhonePlayerActivity, PhoneAppActivity::class.java).putExtra("start", "guide")) })
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14); bottomMargin = dp(16) })
            addView(upNextRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
            addView(ptxt("More live channels", 16, N.TEXT, 600), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) })
            addView(others, LinearLayout.LayoutParams(-1, -2))
        }

        errMsg = ptxt("", 15, N.TEXT2).apply { gravity = Gravity.CENTER }
        errorCard = FrameLayout(this).apply {
            visibility = View.GONE; setBackgroundColor(0xE6070809.toInt())
            addView(LinearLayout(this@PhonePlayerActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(ptxt("Playback error", 20, N.TEXT, 600))
                addView(errMsg, LinearLayout.LayoutParams(dp(280), -2).apply { topMargin = dp(10) })
                addView(ptxt("Try again", 16, N.INK, 600).apply {
                    setPadding(dp(20), dp(12), dp(20), dp(12)); background = rr(N.TEXT, dp(20)); clipRound(dp(20)); isClickable = true; setOnClickListener { tune(index) }; ripple()
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(20) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }

        audioList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        audioSheetTitle = ptxt("Audio", 18, N.TEXT, 600)
        audioSheet = FrameLayout(this).apply {
            visibility = View.GONE; setBackgroundColor(0x80000000.toInt()); isClickable = true; setOnClickListener { closeAudio() }
            audioSheetCard = LinearLayout(this@PhonePlayerActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(28)); background = rr(0xFF15181E.toInt(), dp(24))
                addView(ptxt("", 4, 0).apply { background = rr(0x33FFFFFF, dp(2)) }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(14) })
                addView(audioSheetTitle, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(12) })
                addView(audioList)
            }
            addView(audioSheetCard, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }

        scroll = ScrollView(this).apply { addView(info) }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(LinearLayout(this@PhonePlayerActivity).apply { orientation = LinearLayout.VERTICAL; addView(video); addView(scroll) }, FrameLayout.LayoutParams(-1, -1))
            addView(errorCard, FrameLayout.LayoutParams(-1, -1))
            addView(audioSheet, FrameLayout.LayoutParams(-1, -1))
        })
        tune(index)
        applyOrientation(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }

    /** The mockup's "Player, landscape" board is the same screen rotated, not a different one (both link back to
     * the portrait board) -- so this is a layout swap in place, not a second Activity. Entering it also hides the
     * system bars for an edge-to-edge video, same idea as any full-screen video player. */
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); applyOrientation(c.orientation == Configuration.ORIENTATION_LANDSCAPE) }

    private fun applyOrientation(landscape: Boolean) {
        video.layoutParams = LinearLayout.LayoutParams(-1, if (landscape) -1 else dp(260))
        scroll.visibility = if (landscape) View.GONE else View.VISIBLE
        centerRow.visibility = if (landscape) View.VISIBLE else View.GONE
        lockBtn.visibility = if (landscape) View.VISIBLE else View.GONE
        if (!landscape) locked = false
        applyLock()
        val controller = window.insetsController
        if (landscape) {
            if (Build.VERSION.SDK_INT >= 30 && controller != null) {
                controller.hide(WindowInsets.Type.systemBars()); controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY }
        } else {
            if (Build.VERSION.SDK_INT >= 30 && controller != null) controller.show(WindowInsets.Type.systemBars())
            else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE }
        }
    }

    /** Locked: only the unlock button itself stays tappable, so a pocket or a palm resting on the screen can't
     * zap the channel or back out mid-match. */
    private fun applyLock() {
        lockBtn.background = rr(if (locked) 0x6EFFFFFF else 0, dp(22))
        if (locked) {
            ui.removeCallbacks(uiHideRunnable)
            topRow.visibility = View.INVISIBLE; bottomRow.visibility = View.INVISIBLE
        } else {
            setControlsVisible(true)
        }
    }

    private var controlsShown = true
    private val uiHideRunnable = Runnable { if (!locked) setControlsVisible(false) }

    /** Controls fade in/out and auto-hide during playback (YouTube-style) instead of sitting on screen
     * permanently -- a tap toggles them, any touch postpones the hide, and locking always wins. */
    private fun setControlsVisible(show: Boolean) {
        controlsShown = show
        for (v in listOf(topRow, bottomRow)) {
            v.animate().cancel()
            if (show) {
                if (v.visibility != View.VISIBLE) v.alpha = 0f
                v.visibility = View.VISIBLE
                v.animate().alpha(1f).setDuration(180).start()
            } else {
                v.animate().alpha(0f).setDuration(220).withEndAction { if (!controlsShown) v.visibility = View.INVISIBLE }.start()
            }
        }
        ui.removeCallbacks(uiHideRunnable)
        if (show && !locked) ui.postDelayed(uiHideRunnable, 3500)
    }

    private fun toggleControls() { if (!locked) setControlsVisible(!controlsShown) }

    /** MX Player-style transport gestures: a vertical drag starting on the left half of the video adjusts the
     * media volume, the right half adjusts screen brightness -- direction only locks in once the drag clears a
     * small threshold, so an ordinary tap on back/lock/etc. (which claim touch before it reaches [video]) is
     * never affected. */
    private fun onVideoTouch(v: View, e: MotionEvent): Boolean {
        if (locked) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartX = e.x; gestureStartY = e.y; gestureMode = 0
                gestureVolStart = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                gestureBriStart = currentBrightness()
                if (controlsShown) ui.removeCallbacks(uiHideRunnable) // don't let it hide mid-interaction
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - gestureStartX; val dy = gestureStartY - e.y
                if (gestureMode == 0 && abs(dy) > dp(24) && abs(dy) > abs(dx)) {
                    gestureMode = if (gestureStartX < v.width / 2f) 1 else 2
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                if (gestureMode != 0) {
                    val frac = (dy / (v.height * 0.66f)).coerceIn(-1f, 1f)
                    if (gestureMode == 1) {
                        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val nv = (gestureVolStart + frac * max).roundToInt().coerceIn(0, max)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                        showGesture("Volume", (nv * 100f / max).roundToInt())
                    } else {
                        val nb = (gestureBriStart + frac).coerceIn(0.02f, 1f)
                        setBrightness(nb)
                        showGesture("Brightness", (nb * 100).roundToInt())
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                gestureIndicator.visibility = View.GONE
                if (gestureMode == 0 && e.actionMasked == MotionEvent.ACTION_UP) toggleControls()
                else if (controlsShown && !locked) ui.postDelayed(uiHideRunnable, 3500)
                gestureMode = 0
            }
        }
        return true
    }

    private fun showGesture(label: String, pct: Int) { gestureIndicator.text = "$label  $pct%"; gestureIndicator.visibility = View.VISIBLE }

    private fun currentBrightness(): Float {
        val cur = window.attributes.screenBrightness
        if (cur in 0f..1f) return cur
        // Some OEMs (this device included) use an extended brightness range well past the documented 0-255,
        // which would otherwise read back as "already at max" on the very first gesture -- only trust the
        // system value when it actually looks like it's on that 0-255 scale.
        val sys = try { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { -1 }
        return if (sys in 0..255) sys / 255f else 0.5f
    }
    private fun setBrightness(v: Float) { window.attributes = window.attributes.apply { screenBrightness = v } }

    private fun toggleFav() {
        fav.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        val ch = channels[index]; Catalog.toggleFav(ch.id); paintFav(ch)
    }
    private fun paintFav(ch: Channel) {
        val on = Catalog.isFav(ch.id)
        fav.setImageResource(if (on) R.drawable.ic_star else R.drawable.ic_star_outline)
        fav.setColorFilter(if (on) N.ACCENT else N.TEXT)
    }

    private fun bindChannel(ch: Channel) {
        art.setStyle(ch.id.toInt()); logo.bind(ch)
        name.text = Catalog.label(ch); num.text = Catalog.numberOf(ch.id).let { if (it > 0) it.toString() + " \u00b7 " else "" } + langName(ch.lang) + (if (ch.hd) " \u00b7 HD" else "")
        chNumBig.text = Catalog.numberOf(ch.id).takeIf { it > 0 }?.toString() ?: ""
        paintFav(ch)
        others.removeAllViews()
        channels.indices.filter { it != index }.take(4).forEach { i -> others.addView(otherRow(channels[i], i)) }
    }

    private fun otherRow(c: Channel, i: Int): View {
        val a = ArtView(this, c.id.toInt())
        val logo = PhoneLogo(this, 22, 6)
        logo.bind(c)
        val title = ptxt("", 14, N.TEXT, 600).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        Epg.load(c.id) { list -> title.text = Epg.now(list)?.title ?: "Off air" }
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(8), dp(4), dp(8)); isClickable = true; setOnClickListener { tune(i) }; ripple()
            addView(FrameLayout(this@PhonePlayerActivity).apply {
                clipRound(dp(10)); addView(a, FrameLayout.LayoutParams(-1, -1))
                addView(logo, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
            }, LinearLayout.LayoutParams(dp(88), dp(50)))
            addView(LinearLayout(this@PhonePlayerActivity).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(ptxt(Catalog.label(c), 12, N.MUTED)) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        }
    }

    private fun showError(msg: String) { errorCard.visibility = View.VISIBLE; errMsg.text = msg }
    private fun hideError() { errorCard.visibility = View.GONE }

    /** Slide-up + fade instead of an instant VISIBLE/GONE flip -- a bottom sheet that just appears reads as a
     * glitch, not a deliberate surface sliding into place. */
    private fun showAudioSheet() {
        audioSheet.visibility = View.VISIBLE
        audioSheet.alpha = 0f
        audioSheetCard.translationY = dp(400).toFloat()
        audioSheet.animate().alpha(1f).setDuration(160).start()
        audioSheetCard.animate().translationY(0f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    private fun closeAudio() {
        audioSheet.animate().alpha(0f).setDuration(150).start()
        audioSheetCard.animate().translationY(dp(400).toFloat()).setDuration(180)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { audioSheet.visibility = View.GONE }.start()
    }

    /** Same track-selection logic as PlayerActivity's openAudio() (pure ExoPlayer/Media3 API, nothing TV-specific) --
     * only the list itself is a new phone-styled bottom sheet instead of a D-pad side panel. */
    private fun openAudio() {
        audioSheetTitle.text = "Audio"
        val tracks = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { Triple(g.mediaTrackGroup, it, g.getTrackFormat(it)) } }
        val selected = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
        if (tracks.isEmpty()) { android.widget.Toast.makeText(this, "No alternative audio tracks on this channel", android.widget.Toast.LENGTH_SHORT).show(); return }
        audioList.removeAllViews()
        tracks.forEachIndexed { n, (group, idx, f) ->
            val name = f.language?.takeIf { it.isNotEmpty() && it != "und" }?.let { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH) } ?: f.label ?: "Track ${n + 1}"
            val sub = listOfNotNull(f.channelCount.takeIf { it > 0 }?.let { "$it ch" }, f.codecs).joinToString("  \u00b7  ")
            val on = selected.contains(f)
            audioList.addView(sheetRow(name, sub, on) {
                (f.language?.takeIf { it.isNotEmpty() && it != "und" } ?: f.label ?: "").takeIf { it.isNotEmpty() }?.let { Store.setAudioPref(channels[index].id, it) }
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(group, idx)).build()
                closeAudio()
            })
        }
        showAudioSheet()
    }

    /** Same idea as [openAudio] but for C.TRACK_TYPE_VIDEO -- picking a resolution/bitrate rendition instead of
     * a language track. */
    private fun openQuality() {
        audioSheetTitle.text = "Quality"
        val tracks = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { Triple(g.mediaTrackGroup, it, g.getTrackFormat(it)) } }
        val selected = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
        if (tracks.size <= 1) { android.widget.Toast.makeText(this, "Only one quality available on this channel", android.widget.Toast.LENGTH_SHORT).show(); return }
        audioList.removeAllViews()
        audioList.addView(sheetRow("Auto", "Adjusts to your connection", !manualQuality) {
            manualQuality = false
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
            closeAudio()
        })
        tracks.sortedByDescending { it.third.height }.forEach { (group, idx, f) ->
            val name = if (f.height > 0) "${f.height}p" else "Track"
            val sub = f.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: ""
            val on = manualQuality && selected.contains(f)
            audioList.addView(sheetRow(name, sub, on) {
                manualQuality = true
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(group, idx)).build()
                closeAudio()
            })
        }
        showAudioSheet()
    }

    private fun sheetRow(name: String, sub: String, on: Boolean, onClick: () -> Unit): View =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(14), dp(4), dp(14)); isClickable = true; ripple()
            setOnClickListener { onClick() }
            addView(LinearLayout(this@PhonePlayerActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(ptxt(name, 15, N.TEXT, 500)); if (sub.isNotEmpty()) addView(ptxt(sub, 12, N.MUTED))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (on) addView(picon(R.drawable.ic_check, 20, N.ACCENT), LinearLayout.LayoutParams(dp(20), dp(20)))
        }

    private fun tune(i: Int) {
        index = (i + channels.size) % channels.size
        val ch = channels[index]; val g = ++gen
        retries = 0; hideError(); art.animate().cancel(); art.alpha = 1f
        bindChannel(ch)
        Thread {
            try {
                val r = Streams.resolve(ch)
                runOnUiThread {
                    if (g != gen) return@runOnUiThread
                    program = r.cur; upNext = r.nxt; Catalog.pushRecent(ch.id)
                    player.setMediaSource(Streams.source(ch, r.play, r.cur?.srno ?: 0)); player.prepare()
                    val p = r.cur
                    progTitle.text = p?.title ?: ch.name
                    progMeta.text = if (p != null) "${fmtTime(p.start)} \u2013 ${fmtTime(p.end)}" else ""
                    liveBadge.visibility = if (p != null) View.VISIBLE else View.GONE
                    bar.progress = if (p != null) ((System.currentTimeMillis() - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f) else 0f
                    val nxt = r.nxt
                    upNextRow.visibility = if (nxt != null) View.VISIBLE else View.GONE
                    upNextTitle.text = nxt?.title ?: ""; upNextEnd.text = nxt?.let { fmtTime(it.end) } ?: ""
                }
            } catch (e: Exception) {
                runOnUiThread { if (g == gen) showError("${ch.name} can't be played right now. It may not be part of your plan, or the broadcaster is off air.\n(${e.message?.take(90)})") }
            }
        }.start()
    }

    private fun fmtTime(t: Long): String {
        val d = java.util.Date(t); val f = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US); return f.format(d)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            audioSheet.visibility == View.VISIBLE -> closeAudio()
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> { @Suppress("DEPRECATION") super.onBackPressed() }
        }
    }

    override fun onPause() { super.onPause(); player.pause() }
    override fun onResume() { super.onResume(); player.play() }
    override fun onDestroy() { super.onDestroy(); player.release() }
}
