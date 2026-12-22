package com.vistaar.tv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import com.vistaar.tv.R
import com.vistaar.tv.ui.theme.N

/** Tab switch via a bottom-nav tap: single-top, restores each tab's saved scroll/state instead of rebuilding it
 * from scratch, and never grows the back stack -- the whole reason bottom-nav tabs felt like they lagged. */
fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** VBottomNav (ANDROID_GUIDE.md section 2/5): 80dp bar, 56x30 pill indicator at accent@18% on the selected tab,
 * label 12/600 selected vs 12/500 unselected, icon 22dp, inactive color textTertiary. 5 tabs, not the design's 4:
 * Jio TV keeps its own dedicated tab per an explicit, later product decision, reusing the same icon set as the
 * View-based nav it replaces. */
enum class NavTab(val label: String, val iconRes: Int, val route: String) {
    Home("Home", R.drawable.ic_home, "home"),
    LiveTv("Live TV", R.drawable.ic_livetv, "live"),
    JioTv("Jio TV", R.drawable.ic_crown, "jio"),
    Guide("Guide", R.drawable.ic_guide, "guide"),
    Favorites("Favorites", R.drawable.ic_star, "favorites"),
}

/** `current` is null for a screen reached by drilling in rather than by a tab (e.g. My Playlist, opened from a
 * Home card) -- the bar still shows for quick navigation elsewhere, just with no tab marked selected. */
@Composable
fun VBottomNav(current: NavTab?, onSelect: (NavTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(80.dp).background(N.surface1.copy(alpha = 0.96f)).padding(PaddingValues(top = 8.dp, bottom = 16.dp, start = 8.dp, end = 8.dp)),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        NavTab.entries.forEach { tab ->
            val selected = tab == current
            val tint = if (selected) N.accentGradientStart else N.textTertiary
            Column(
                Modifier.width(0.dp).weight(1f)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.size(width = 56.dp, height = 30.dp)
                        .background(if (selected) N.accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(15.dp)),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Image(
                        painterResource(tab.iconRes), tab.label,
                        Modifier.size(19.dp).align(Alignment.CenterVertically),
                        colorFilter = ColorFilter.tint(tint),
                    )
                }
                Text(
                    tab.label, Modifier.padding(top = 4.dp), fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) N.textPrimary else N.textTertiary,
                )
            }
        }
    }
}
