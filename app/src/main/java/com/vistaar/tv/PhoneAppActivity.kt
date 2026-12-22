package com.vistaar.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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

/** Single Activity hosting the whole Compose phone app (ANDROID_GUIDE.md's Navigation Compose graph),
 * replacing the per-screen View Activities one route at a time as each is ported. */
class PhoneAppActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        setContent {
            VistaarTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = N.bg) {
                    VistaarNavHost(rememberNavController())
                }
            }
        }
    }
}

@Composable
fun VistaarNavHost(nav: NavHostController) {
    NavHost(navController = nav, startDestination = "home", modifier = Modifier.fillMaxSize().background(N.bg)) {
        composable("home") { HomeScreen(nav) }
        composable("live") { LiveTvScreen(nav, source = 0) }
        composable("jio") { LiveTvScreen(nav, source = 1) }
        composable("guide") { GuideScreen(nav) }
        composable("favorites") { FavoritesScreen(nav) }
    }
}
