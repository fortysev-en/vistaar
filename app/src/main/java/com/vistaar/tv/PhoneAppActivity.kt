package com.vistaar.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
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
                    VistaarNavHost(rememberNavController(), start)
                }
            }
        }
    }
}

@Composable
fun VistaarNavHost(nav: NavHostController, start: String = "home") {
    // Bottom-nav tabs are siblings, not a forward/back push -- even a 120ms crossfade keeps both screens alive
    // and compositing (including their AndroidView-backed logos/art) for the whole transition, which is what
    // still read as laggy. Real apps don't animate sibling bottom-tab switches at all, so neither does this one.
    NavHost(
        navController = nav, startDestination = start, modifier = Modifier.fillMaxSize().background(N.bg),
        enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None },
    ) {
        composable("home") { HomeScreen(nav) }
        composable("live") { LiveTvScreen(nav, source = 0) }
        composable("jio") { LiveTvScreen(nav, source = 1) }
        composable("myplaylist") { LiveTvScreen(nav, source = 2) }
        composable("guide") { GuideScreen(nav) }
        composable("favorites") { FavoritesScreen(nav) }
    }
}
