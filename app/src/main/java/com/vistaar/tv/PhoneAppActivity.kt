package com.vistaar.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.PhoneNav
import com.vistaar.tv.ui.screens.FavoritesScreen
import com.vistaar.tv.ui.screens.GuideScreen
import com.vistaar.tv.ui.screens.HomeScreen
import com.vistaar.tv.ui.screens.LiveTvScreen
import com.vistaar.tv.ui.theme.N
import com.vistaar.tv.ui.theme.VistaarTheme

/** Single Activity hosting the whole Compose phone app (ANDROID_GUIDE.md's Navigation Compose graph) --
 * the real entry point now, launched by SplashActivity in place of the old per-screen View Activities. */
class PhoneAppActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        val start = intent.getStringExtra("start") ?: "home"
        setContent {
            VistaarTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = N.bg) {
                    VistaarNavHost(start)
                }
            }
        }
    }
}

/** Every bottom-nav tab is composed once and kept alive for the life of the app, all five stacked full-size in
 * the same Box; switching tabs only flips which one is opaque and on top (a draw-phase-only change) instead of
 * a Navigation-Compose destination swap tearing the old screen's whole composition down and relaying out the new
 * one from scratch on every tap (see PhoneNav's doc for why that lagged -- and why giving the inactive ones a
 * literal zero size turned out no faster: Compose still has to re-measure a whole screen's worth of layout nodes
 * every time its constraints jump between 0 and full-screen, same as a fresh layout). An inactive tab keeps its
 * last real layout and is simply invisible and un-hit-tested underneath. My Playlist sits on top the same way,
 * since it's a drill-in from a Home card rather than a sibling tab. */
@Composable
fun VistaarNavHost(start: String = "home") {
    var tab by remember { mutableStateOf(NavTab.entries.firstOrNull { it.route == start } ?: NavTab.Home) }
    var myPlaylist by remember { mutableStateOf(false) }
    val nav = remember {
        PhoneNav(
            go = { route ->
                if (route == "myplaylist") myPlaylist = true
                else { myPlaylist = false; NavTab.entries.firstOrNull { it.route == route }?.let { tab = it } }
            },
            back = { myPlaylist = false },
        )
    }
    Box(Modifier.fillMaxSize().background(N.bg)) {
        NavTab.entries.forEach { t ->
            val active = t == tab && !myPlaylist
            // Draw-phase only (alpha + scale), same as the plain instant toggle this replaces -- constraints never
            // change, so this costs nothing on the measure/layout side that made the old NavHost switch laggy.
            val alpha by animateFloatAsState(if (active) 1f else 0f, tween(180), label = "tabAlpha")
            val scale by animateFloatAsState(if (active) 1f else 0.98f, tween(180), label = "tabScale")
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
                    .zIndex(if (active) 1f else 0f),
            ) {
                when (t) {
                    NavTab.Home -> HomeScreen(nav, active)
                    NavTab.LiveTv -> LiveTvScreen(nav, source = 0)
                    NavTab.JioTv -> LiveTvScreen(nav, source = 1)
                    NavTab.Guide -> GuideScreen(nav)
                    NavTab.Favorites -> FavoritesScreen(nav)
                }
            }
        }
        if (myPlaylist) Box(Modifier.fillMaxSize().zIndex(2f)) { LiveTvScreen(nav, source = 2) }
    }
}
