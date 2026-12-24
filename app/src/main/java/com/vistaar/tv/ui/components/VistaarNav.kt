package com.vistaar.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vistaar.tv.R
import com.vistaar.tv.ui.theme.N

/** Replaces real Navigation-Compose destinations for the 5 bottom-nav tabs and for My Playlist: switching tabs
 * used to tear the current screen's composition down and rebuild the new one from scratch -- refiltering hundreds
 * of channels, recreating every AndroidView-backed logo, rebuilding the hero carousel's ExoPlayers -- which is
 * what read as laggy no matter how the back stack itself was managed. [go] takes the same route strings the tabs
 * and My Playlist card always used ("home", "live", "jio", "guide", "favorites", "myplaylist"); [back] undoes a
 * My Playlist push, the only screen reached by drilling in rather than by a tab. */
class PhoneNav(val go: (String) -> Unit, val back: () -> Unit)

/** VBottomNav (ANDROID_GUIDE.md section 2/5): 80dp bar, 48dp circular indicator at accent@18% that slides to sit
 * behind whichever tab is selected (seen live on the sibling Vistaar+ app's dock, rather than each tab independently
 * fading its own pill in place), label 12/600 selected vs 12/500 unselected -- every tab keeps its label visible
 * regardless of selection, same as before. Icon 22dp, inactive color textTertiary. 5 tabs, not the design's 4:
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
    val haptic = LocalHapticFeedback.current
    val tabs = NavTab.entries
    val sidePadding = 8.dp
    val indicatorSize = 48.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(80.dp).background(N.surface1.copy(alpha = 0.96f))) {
        val slotWidth = (maxWidth - sidePadding * 2) / tabs.size
        val selectedIndex = tabs.indexOf(current).takeIf { it >= 0 }
        val indicatorTarget = sidePadding + slotWidth * (selectedIndex ?: 0) + (slotWidth - indicatorSize) / 2
        val indicatorX by animateDpAsState(
            indicatorTarget, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            label = "navIndicatorX",
        )
        val indicatorAlpha by animateFloatAsState(if (selectedIndex != null) 1f else 0f, label = "navIndicatorAlpha")
        Box(
            Modifier.offset(x = indicatorX, y = 8.dp).size(indicatorSize)
                .graphicsLayer { alpha = indicatorAlpha }
                .background(N.accent.copy(alpha = 0.18f), CircleShape),
        )
        Row(
            Modifier.fillMaxWidth().padding(PaddingValues(top = 8.dp, bottom = 16.dp, start = sidePadding, end = sidePadding)),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEach { tab ->
                val selected = tab == current
                // Animated instead of an instant colour/size swap -- the icon settles with a tiny spring pop and
                // the label eases its weight/colour, instead of a flat on/off toggle, same idea as the card
                // press-scale elsewhere. The indicator itself (its own slide + fade above) carries the "selected"
                // read, so these are a secondary, per-tab touch, not a second copy of the same highlight.
                val tint by animateColorAsState(if (selected) N.accentGradientStart else N.textTertiary, label = "navTint")
                val iconScale by animateFloatAsState(
                    if (selected) 1f else 0.9f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                    label = "navIconScale",
                )
                Column(
                    Modifier.width(0.dp).weight(1f)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(tab)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(width = 56.dp, height = 30.dp), contentAlignment = Alignment.Center) {
                        Image(
                            painterResource(tab.iconRes), tab.label,
                            Modifier.size(19.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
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
}
