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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vistaar.tv.Catalog
import com.vistaar.tv.Channel
import com.vistaar.tv.Custom
import com.vistaar.tv.Epg
import com.vistaar.tv.Free
import com.vistaar.tv.GENRES
import com.vistaar.tv.PhoneLogo
import com.vistaar.tv.PhonePlayerActivity
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.PhoneNav
import com.vistaar.tv.ui.components.VBottomNav
import com.vistaar.tv.ui.components.pressScale
import com.vistaar.tv.ui.components.shimmer
import com.vistaar.tv.ui.theme.N

/** source 0 = Live TV: the admin-curated community list, pulled server-side from Supabase ([Free]).
 * source 1 = Jio TV: the viewer's own Jio subscription. source 2 = My Playlist: the viewer's own remote
 * (M3U) link ([Custom]), entered from this same screen's "Add playlist" affordance. */
private fun sourcePool(source: Int): List<Channel> = when (source) { 1 -> Catalog.playableChannels(); 2 -> Custom.shown; else -> Free.shown }

/** AndLiveTV: search, genre chips, a flat (virtualized) channel list -- program-first rows, matching the new
 * design (the old View screen led with the channel name; this leads with what's playing). Jio TV and My
 * Playlist are the same screen with a different source, exactly like the View-based PhoneLiveTvActivity it replaces. */
@Composable
fun LiveTvScreen(nav: PhoneNav, source: Int) {
    var all by remember(source) { mutableStateOf(sourcePool(source)) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var cat by remember(source) { mutableStateOf(0) }
    var q by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(Catalog.scanning) }

    DisposableEffect(source) {
        fun refresh() { all = sourcePool(source); scanning = Catalog.scanning }
        val listener = { refresh() }
        Catalog.listen(listener); Catalog.start(false); refresh()
        onDispose { Catalog.unlisten(listener) }
    }

    val ql = q.trim().lowercase()
    // Catalog.scanning ticks several times a second while the Jio plan scan runs, each tick recomposing this
    // whole screen -- without remember(), filtering/grouping hundreds of channels redid itself on every single
    // tick, which is what made switching into (or sitting on) a scanning tab feel janky.
    val list = remember(all, cat, ql) { all.filter { (cat == 0 || it.cat == cat) && (ql.isEmpty() || it.name.lowercase().contains(ql)) } }
    val cats = remember(all) {
        val present = all.map { it.cat }.toSet()
        listOf(0 to "All") + GENRES.entries.filter { it.key in present }.map { it.key to it.value }
    }
    val ctx = LocalContext.current
    fun play(c: Channel) {
        ctx.startActivity(
            android.content.Intent(ctx, PhonePlayerActivity::class.java)
                .putExtra("id", c.id).putExtra("ids", list.map { it.id }.toLongArray()),
        )
    }

    if (showPlaylistDialog) {
        // Custom.switchTo()/clear() don't go through Catalog.onChange, so this screen's own `all` would
        // otherwise go stale (still showing the pre-edit playlist, or the old "no playlist" empty state).
        PlaylistDialog(onDismiss = { showPlaylistDialog = false; all = sourcePool(source) })
    }

    Scaffold(
        containerColor = N.bg,
        bottomBar = {
            VBottomNav(when (source) { 1 -> NavTab.JioTv; 2 -> null; else -> NavTab.LiveTv }) { nav.go(it.route) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // My Playlist isn't a tab -- it's opened from a Home card -- so unlike the tabs it gets an
                    // explicit way back instead of relying on the system back gesture alone.
                    if (source == 2) {
                        IconButton(onClick = { nav.back() }, modifier = Modifier.size(32.dp)) {
                            Icon(painterResource(com.vistaar.tv.R.drawable.ic_left), "Back", tint = N.textPrimary)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        when (source) { 1 -> "Jio TV"; 2 -> Custom.name; else -> "Live TV" },
                        fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, modifier = Modifier.weight(1f),
                    )
                    if (source == 2) {
                        Box(
                            Modifier.clip(RoundedCornerShape(16.dp)).background(N.surface2).clickable { showPlaylistDialog = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text(if (Custom.channels.isEmpty()) "Add playlist" else "Edit", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = N.textPrimary) }
                    } else {
                        Text(
                            (if (scanning && source == 1) "Checking\u2026 " else "") + "${all.size} channels",
                            fontSize = 13.sp, color = N.textSecondary, modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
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
                    if (source == 2 && q.isEmpty()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (Custom.channels.isEmpty()) "No playlist added yet" else "Your playlist has no playable channels",
                                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary,
                            )
                            Text(
                                if (Custom.channels.isEmpty()) "Paste your own M3U link to see it here." else Custom.error ?: "",
                                fontSize = 14.sp, color = N.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp, start = 32.dp, end = 32.dp),
                            )
                            Box(
                                Modifier.padding(top = 20.dp).clip(RoundedCornerShape(22.dp)).background(N.primaryButtonFill)
                                    .clickable { showPlaylistDialog = true }.padding(horizontal = 24.dp, vertical = 12.dp),
                            ) { Text("Add playlist", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = N.primaryButtonText) }
                        }
                    } else {
                        Text(
                            // scanning/Catalog.scanned track the Jio plan scan -- only source 1 (Jio TV) depends on it;
                            // Free TV and My Playlist have their own, unrelated loading paths.
                            if (scanning && source == 1) "Checking which channels your plan includes\u2026 (${Catalog.scanned}/${Catalog.all.size})"
                            else if (q.isNotEmpty()) "No channels match \u201c$q\u201d" else "No channels found for your plan and languages.",
                            fontSize = 15.sp, color = N.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                    }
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
    // Not remembered: a favourite toggled on the player screen (a separate Activity) only reaches this row
    // through Catalog.onChange recomposing LiveTvScreen, so this has to be re-read on every recomposition
    // rather than frozen at the row's first composition.
    val fav = Catalog.isFav(c.id)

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
            .pressScale(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(factory = { ctx -> PhoneLogo(ctx, 52, 14).apply { bind(c) } })
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fav) Icon(Icons.Filled.Star, "Favorite", tint = N.accent, modifier = Modifier.size(14.dp).padding(end = 4.dp))
                if (programTitle == "Loading\u2026") {
                    Box(Modifier.padding(vertical = 2.dp).height(14.dp).fillMaxWidth(0.5f).clip(RoundedCornerShape(4.dp)).shimmer())
                } else {
                    Text(programTitle, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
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
    }
}

/** Phone-native playlist editor (name + URL fields, soft keyboard) -- a Compose stand-in for the TV app's
 * [com.vistaar.tv.PlaylistActivity], which types with a remote-control D-pad keyboard and isn't reusable here. */
@Composable
private fun PlaylistDialog(onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(com.vistaar.tv.Store.customPlaylistName) }
    var url by remember { mutableStateOf(com.vistaar.tv.Store.customPlaylistUrl) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Playlist M3U") },
        text = {
            Column {
                Text("A name and your own M3U link. The name becomes its tab.", fontSize = 13.sp, color = N.textSecondary)
                androidx.compose.material3.OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                androidx.compose.material3.OutlinedTextField(
                    value = url, onValueChange = { url = it }, label = { Text("M3U link") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                status?.let { Text(it, fontSize = 13.sp, color = N.textSecondary, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = !busy, onClick = {
                val link = url.trim()
                if (!link.startsWith("http://") && !link.startsWith("https://")) { status = "The link must start with http:// or https://"; return@TextButton }
                busy = true; status = "Loading playlist\u2026"
                Custom.switchTo(link, name.trim().ifEmpty { "My Playlist" }) { err ->
                    busy = false
                    if (err == null) onDismiss() else status = "$err. The previous playlist is still in use."
                }
            }) { Text(if (busy) "Loading\u2026" else "Use this playlist") }
        },
        dismissButton = {
            Row {
                if (Custom.channels.isNotEmpty()) {
                    androidx.compose.material3.TextButton(onClick = { Custom.clear(); onDismiss() }) { Text("Remove") }
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
