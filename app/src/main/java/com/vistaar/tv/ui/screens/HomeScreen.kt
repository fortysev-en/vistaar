package com.vistaar.tv.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.vistaar.tv.ArtView
import com.vistaar.tv.BrandMark
import com.vistaar.tv.Catalog
import com.vistaar.tv.Channel
import com.vistaar.tv.PhoneLogo
import com.vistaar.tv.PhonePlayerActivity
import com.vistaar.tv.PhoneSettingsActivity
import com.vistaar.tv.R
import com.vistaar.tv.Streams
import com.vistaar.tv.langName
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.PhoneNav
import com.vistaar.tv.ui.components.VBottomNav
import com.vistaar.tv.ui.components.pressScale
import com.vistaar.tv.ui.theme.N

/** AndHome: hero carousel, continue watching, favorites, mini-player, bottom nav. Hero art and channel logos
 * reuse the app's existing ArtView/PhoneLogo (same procedural gradients and real logos the rest of the app
 * already has) rather than redrawing them in Compose. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(nav: PhoneNav, active: Boolean) {
    val ctx = LocalContext.current
    var pool by remember { mutableStateOf(Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }) }
    var recents by remember { mutableStateOf(Catalog.recents()) }
    var favs by remember { mutableStateOf(Catalog.favourites()) }
    var scanning by remember { mutableStateOf(Catalog.scanning) }

    DisposableEffect(Unit) {
        fun refresh() {
            pool = Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }
            recents = Catalog.recents(); favs = Catalog.favourites(); scanning = Catalog.scanning
        }
        val listener = { refresh() }
        Catalog.listen(listener); Catalog.start(false); refresh()
        onDispose { Catalog.unlisten(listener) }
    }

    fun play(c: Channel, playlist: List<Channel>) {
        val ids = playlist.map { it.id }.toLongArray()
        ctx.startActivity(android.content.Intent(ctx, PhonePlayerActivity::class.java).putExtra("id", c.id).putExtra("ids", ids))
    }

    Scaffold(
        containerColor = N.bg,
        topBar = { HomeHeader(onSearch = { nav.go("live") }, onSettings = { ctx.startActivity(android.content.Intent(ctx, PhoneSettingsActivity::class.java)) }) },
        bottomBar = { VBottomNav(NavTab.Home) { nav.go(it.route) } },
    ) { padding ->
        if (pool.isEmpty() && scanning) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Loading your channels\u2026", color = N.textSecondary)
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            val heroListState = rememberLazyListState()
            val heroDensity = androidx.compose.ui.platform.LocalDensity.current
            // Only move the muted preview once the fling has actually settled -- reading firstVisibleItemIndex
            // live during the drag flipped it (and tore the ExoPlayer down/rebuilt it) on every item boundary
            // crossed mid-swipe, which is what made the carousel feel broken rather than just not auto-switching.
            // firstVisibleItemIndex itself lags behind the real settled card once its scroll offset has run past
            // a full card's width (it can stay 0 with an 900+px offset after a snap to card 2) -- dividing the
            // offset by one card's on-screen pitch gives the card actually in view instead of trusting that index.
            var heroSnappedIndex by remember { mutableStateOf(0) }
            LaunchedEffect(heroListState.isScrollInProgress) {
                if (!heroListState.isScrollInProgress) {
                    val pitchPx = with(heroDensity) { (334.dp + 12.dp).toPx() }
                    val shift = (heroListState.firstVisibleItemScrollOffset / pitchPx).let { kotlin.math.round(it).toInt() }
                    heroSnappedIndex = heroListState.firstVisibleItemIndex + shift
                }
            }
            // Top row is what the viewer was actually watching, not just the first few channels in plan order --
            // falls back to the plain channel pool only on a fresh install with no watch history yet.
            val heroPool = recents.ifEmpty { pool }
            val heroCards = heroPool.take(4)

            // Resolving a stream and buffering its first segment is what made a freshly-swiped-to card take over
            // a second to start -- keeping the snapped card's immediate neighbours already resolved and prepared
            // (buffering, but muted with no attached PlayerView, so nothing decodes or renders off-screen) means
            // a swipe just re-points an already-ready player instead of building one from scratch.
            val heroPlayers = remember { mutableStateMapOf<Long, ExoPlayer>() }
            val heroWindowIds = heroCards.indices.filter { kotlin.math.abs(it - heroSnappedIndex) <= 1 }.map { heroCards[it].id }
            LaunchedEffect(heroWindowIds) {
                val stale = heroPlayers.keys - heroWindowIds.toSet()
                stale.forEach { id -> heroPlayers.remove(id)?.release() }
                heroWindowIds.forEach { id ->
                    if (id in heroPlayers) return@forEach
                    val c = heroCards.first { it.id == id }
                    val player = ExoPlayer.Builder(ctx).build().apply {
                        volume = 0f; playWhenReady = true
                        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
                        trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                    }
                    heroPlayers[id] = player
                    Thread {
                        try {
                            val r = Streams.resolve(c)
                            val src = Streams.source(c, r.play, r.cur?.srno ?: 0)
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                if (heroPlayers[id] === player) { player.setMediaSource(src); player.prepare() }
                            }
                        } catch (_: Exception) { /* preview is decorative; the static art underneath is enough on failure */ }
                    }.start()
                }
            }
            // Home now stays composed (and its hero players alive) even while another tab is showing -- see
            // PhoneNav -- so without this they'd keep decoding and drawing in the background forever instead of
            // just while the Home tab is the one actually on screen.
            LaunchedEffect(active, heroWindowIds) {
                if (active) {
                    // stop() (not just pause()) while hidden, then prepare() again here: a plain pause/resume
                    // left the decoder bound to a surface that had gone through an invisible stretch and came
                    // back showing solid black, and separately would have had a live stream resume from its
                    // stale paused position instead of catching back up to live. Re-preparing the same player
                    // (its MediaSource survives stop()) re-binds a fresh decoder without re-resolving the stream.
                    // Skipped for a player that has no media yet -- the window effect above is still resolving
                    // it on a background thread, and calling prepare() before setMediaSource() is what made the
                    // PlayerView paint an opaque black surface over the art immediately, before a real frame.
                    heroPlayers.values.forEach { if (it.mediaItemCount > 0) it.prepare(); it.play() }
                } else heroPlayers.values.forEach { it.stop() }
            }
            val heroLifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
            DisposableEffect(heroLifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_PAUSE -> heroPlayers.values.forEach { it.pause() }
                        Lifecycle.Event.ON_RESUME -> heroPlayers.values.forEach { it.play() }
                        else -> {}
                    }
                }
                heroLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    heroLifecycleOwner.lifecycle.removeObserver(observer)
                    heroPlayers.values.forEach { it.release() }; heroPlayers.clear()
                }
            }
            LazyRow(
                state = heroListState, flingBehavior = rememberSnapFlingBehavior(heroListState),
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(heroCards, key = { _, c -> c.id }) { i, c ->
                    HeroCard(c, heroPool, autoplayMuted = i == heroSnappedIndex, previewPlayer = heroPlayers[c.id]) { ch, p -> play(ch, p) }
                }
            }
            Section(title = "Continue watching") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    recents.forEach { ContinueCard(it, recents) { c, p -> play(c, p) } }
                }
            }
            Section(title = "Your favorites", action = "Edit", onAction = { nav.go("favorites") }) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    favs.forEach { FavCircle(it, favs) { c, p -> play(c, p) } }
                }
            }
            MyPlaylistCard(Modifier.padding(horizontal = 20.dp)) { nav.go("myplaylist") }
            Spacer(Modifier.height(72.dp)) // room for the mini player docked above the bottom nav
        }
        recents.firstOrNull()?.let { np ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                MiniPlayer(np, recents, Modifier.align(Alignment.BottomStart)) { c, p -> play(c, p) }
            }
        }
    }
}

@Composable
private fun MiniPlayer(c: Channel, pool: List<Channel>, modifier: Modifier = Modifier, onPlay: (Channel, List<Channel>) -> Unit) {
    Row(
        modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(N.surface3)
            .pressScale { onPlay(c, pool) }
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(76.dp).height(44.dp).clip(RoundedCornerShape(10.dp))) {
            AndroidView(factory = { ArtView(it, c.id.toInt()) }, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(Catalog.label(c), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(langName(c.lang) + " \u00b7 Live", fontSize = 12.sp, color = N.textSecondary)
        }
        Icon(Icons.Filled.PlayArrow, "Play", tint = N.accent)
    }
}

/** Attaches a pre-warmed hero preview player (see HomeScreen's heroPlayers) to a PlayerView -- the player itself
 * is owned and resolved up in HomeScreen so a swipe just re-points an already-buffering player instead of
 * building and resolving a new one from scratch. */
@Composable
private fun HeroPreview(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { PlayerView(it).apply { useController = false } },
        update = { it.player = player },
        modifier = modifier,
    )
}

@Composable
private fun HomeHeader(onSearch: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().background(Brush.verticalGradient(listOf(N.bg, N.bg.copy(alpha = 0f))))
            .padding(start = 20.dp, end = 8.dp, top = 12.dp).height(60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(factory = { BrandMark(it) }, modifier = Modifier.size(28.dp))
        Text("Vistaar", Modifier.padding(start = 10.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
        Spacer(Modifier.width(0.dp).weight(1f))
        IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, "Search", tint = N.textPrimary) }
        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = N.textPrimary) }
    }
}

@Composable
private fun Section(title: String, action: String? = null, onAction: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
            if (action != null && onAction != null) {
                Text(action, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = N.accent, modifier = Modifier.clickable { onAction() })
            }
        }
        content()
    }
}

@Composable
private fun HeroCard(c: Channel, pool: List<Channel>, autoplayMuted: Boolean, previewPlayer: ExoPlayer?, onPlay: (Channel, List<Channel>) -> Unit) {
    Box(
        Modifier.width(334.dp).height(224.dp).clip(RoundedCornerShape(22.dp)).pressScale { onPlay(c, pool) },
    ) {
        AndroidView(factory = { ArtView(it, c.id.toInt()) }, modifier = Modifier.fillMaxSize())
        if (autoplayMuted && previewPlayer != null) HeroPreview(previewPlayer, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to androidx.compose.ui.graphics.Color.Transparent, 1f to N.bg.copy(alpha = 0.9f))))
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(
                Modifier.background(N.live, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            ) { Text("LIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = N.textPrimary, letterSpacing = 0.06.sp) }
            // The preview autoplays muted (no per-card unmute control) -- a silent badge instead of a toggle,
            // so it reads as a deliberate choice rather than a video that's just failing to play sound.
            if (autoplayMuted) {
                Icon(
                    Icons.Filled.VolumeOff, "Muted", tint = N.textPrimary,
                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f)).padding(5.dp),
                )
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AndroidView(factory = { ctx -> PhoneLogo(ctx, 40, 11).apply { bind(c) } })
                Column(Modifier.padding(start = 12.dp)) {
                    Text(Catalog.label(c), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(langName(c.lang) + (if (c.hd) " \u00b7 HD" else ""), fontSize = 13.sp, color = N.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(c: Channel, pool: List<Channel>, onPlay: (Channel, List<Channel>) -> Unit) {
    Column(Modifier.width(200.dp).clip(RoundedCornerShape(14.dp)).pressScale { onPlay(c, pool) }) {
        Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(14.dp))) {
            AndroidView(factory = { ArtView(it, c.id.toInt()) }, modifier = Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopStart).padding(8.dp).background(N.live, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) {
                Text("LIVE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = N.textPrimary)
            }
            Box(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                AndroidView(factory = { ctx -> PhoneLogo(ctx, 26, 7).apply { bind(c) } })
            }
        }
        Text(Catalog.label(c), Modifier.padding(top = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(langName(c.lang), fontSize = 12.sp, color = N.textSecondary)
    }
}

@Composable
private fun FavCircle(c: Channel, pool: List<Channel>, onPlay: (Channel, List<Channel>) -> Unit) {
    Column(Modifier.width(64.dp).clip(RoundedCornerShape(16.dp)).pressScale { onPlay(c, pool) }, horizontalAlignment = Alignment.CenterHorizontally) {
        AndroidView(factory = { ctx -> PhoneLogo(ctx, 60, 30).apply { bind(c) } })
        Text(Catalog.label(c), Modifier.padding(top = 6.dp), fontSize = 11.sp, color = N.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** My Playlist's entry point now that it's not a bottom-nav tab -- a single promo card, same idea as Netflix's
 * "My List" shortcut tucked into the home feed rather than taking a tab slot of its own. */
@Composable
private fun MyPlaylistCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(N.surface2).pressScale(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(N.surface3), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_menu), "My Playlist", tint = N.textPrimary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text("My Playlist", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
            Text("Your own M3U link", fontSize = 13.sp, color = N.textSecondary)
        }
        Icon(painterResource(R.drawable.ic_right), null, tint = N.textTertiary, modifier = Modifier.size(16.dp))
    }
}
