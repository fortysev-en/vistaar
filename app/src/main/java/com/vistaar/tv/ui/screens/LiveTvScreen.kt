package com.vistaar.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import com.vistaar.tv.Catalog
import com.vistaar.tv.Channel
import com.vistaar.tv.Custom
import com.vistaar.tv.Epg
import com.vistaar.tv.GENRES
import com.vistaar.tv.PhoneLogo
import com.vistaar.tv.PhonePlayerActivity
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.VBottomNav
import com.vistaar.tv.ui.components.navigateTab
import com.vistaar.tv.ui.theme.N

/** Live TV is the viewer's own remote (M3U) playlist only -- Jio's channels live under their own Jio TV tab,
 * not mixed in here. */
private fun sourcePool(source: Int): List<Channel> = if (source == 1) Catalog.playableChannels() else Custom.shown

/** AndLiveTV: search, genre chips, a flat (virtualized) channel list -- program-first rows, matching the new
 * design (the old View screen led with the channel name; this leads with what's playing). Jio TV is the same
 * screen with source=1, exactly like the View-based PhoneLiveTvActivity it replaces. */
@Composable
fun LiveTvScreen(nav: NavHostController, source: Int) {
    var all by remember(source) { mutableStateOf(sourcePool(source)) }
    var cat by remember(source) { mutableStateOf(0) }
    var q by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(Catalog.scanning) }

    DisposableEffect(source) {
        fun refresh() { all = sourcePool(source); scanning = Catalog.scanning }
        Catalog.onChange = { refresh() }; Catalog.start(false); refresh()
        onDispose { Catalog.onChange = null }
    }

    val ql = q.trim().lowercase()
    val list = all.filter { (cat == 0 || it.cat == cat) && (ql.isEmpty() || it.name.lowercase().contains(ql)) }
    val present = all.map { it.cat }.toSet()
    val cats = listOf(0 to "All") + GENRES.entries.filter { it.key in present }.map { it.key to it.value }
    val ctx = LocalContext.current
    fun play(c: Channel) {
        ctx.startActivity(
            android.content.Intent(ctx, PhonePlayerActivity::class.java)
                .putExtra("id", c.id).putExtra("ids", list.map { it.id }.toLongArray()),
        )
    }

    Scaffold(
        containerColor = N.bg,
        bottomBar = { VBottomNav(if (source == 1) NavTab.JioTv else NavTab.LiveTv) { nav.navigateTab(it.route) } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (source == 1) "Jio TV" else "Live TV", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
                    Text(
                        (if (scanning) "Checking\u2026 " else "") + "${all.size} channels",
                        fontSize = 13.sp, color = N.textSecondary, modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                Row(
                    Modifier.padding(top = 14.dp).fillMaxWidth().height(48.dp)
                        .clip(RoundedCornerShape(24.dp)).background(N.surface2).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Search, null, tint = N.textSecondary, modifier = Modifier.size(20.dp))
                    Box(Modifier.padding(start = 12.dp).weight(1f)) {
                        if (q.isEmpty()) Text("Search channels and shows", fontSize = 16.sp, color = N.textTertiary)
                        BasicTextField(
                            value = q, onValueChange = { q = it }, singleLine = true,
                            textStyle = TextStyle(color = N.textPrimary, fontSize = 16.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(N.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Row(
                    Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    cats.forEach { (key, label) ->
                        val on = key == cat
                        Box(
                            Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (on) N.primaryButtonFill else Color.Transparent)
                                .border(1.dp, if (on) N.primaryButtonFill else N.outline, RoundedCornerShape(18.dp))
                                .clickable { cat = key }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (on) N.primaryButtonText else N.textSecondary)
                        }
                    }
                }
            }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (scanning) "Checking which channels your plan includes\u2026 (${Catalog.scanned}/${Catalog.all.size})"
                        else if (q.isNotEmpty()) "No channels match \u201c$q\u201d" else "No channels found for your plan and languages.",
                        fontSize = 15.sp, color = N.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    items(list, key = { it.id }) { c -> ChannelRow(c) { play(c) } }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(c: Channel, onClick: () -> Unit) {
    var programTitle by remember(c.id) { mutableStateOf("Loading\u2026") }
    var live by remember(c.id) { mutableStateOf(false) }
    var off by remember(c.id) { mutableStateOf(false) }
    var progress by remember(c.id) { mutableStateOf(0f) }
    var until by remember(c.id) { mutableStateOf("") }
    var fav by remember(c.id) { mutableStateOf(Catalog.isFav(c.id)) }

    DisposableEffect(c.id) {
        Epg.load(c.id) { epg ->
            val p = Epg.now(epg)
            live = p != null; off = p == null && epg.isNotEmpty()
            programTitle = p?.title ?: if (epg.isEmpty()) "No schedule available" else "Back at 6:00 AM"
            if (p != null) {
                progress = ((System.currentTimeMillis() - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                until = "until " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date(p.end))
            }
        }
        onDispose {}
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(factory = { ctx -> PhoneLogo(ctx, 52, 14).apply { bind(c) } })
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(programTitle, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val num = Catalog.numberOf(c.id)
            Text(
                (if (num > 0) "$num \u00b7 " else "") + Catalog.label(c) + (if (until.isNotEmpty()) " \u00b7 $until" else ""),
                fontSize = 13.sp, color = N.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).clip(RoundedCornerShape(2.dp)).background(N.accent))
            }
        }
        if (live) {
            Text(
                "LIVE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = N.textPrimary,
                modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(6.dp)).background(N.live).padding(horizontal = 7.dp, vertical = 1.dp),
            )
        } else if (off) {
            Text("Off air", fontSize = 12.sp, color = N.textTertiary, modifier = Modifier.padding(start = 10.dp))
        }
        IconButton(onClick = { fav = Catalog.toggleFav(c.id) }, modifier = Modifier.size(36.dp)) {
            Icon(
                if (fav) Icons.Filled.Star else Icons.Outlined.StarOutline, if (fav) "Remove from favorites" else "Add to favorites",
                tint = if (fav) N.accent else N.textTertiary, modifier = Modifier.size(20.dp),
            )
        }
    }
}
