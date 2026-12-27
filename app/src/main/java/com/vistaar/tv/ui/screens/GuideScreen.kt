package com.vistaar.tv.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vistaar.tv.ArtView
import com.vistaar.tv.Catalog
import com.vistaar.tv.Channel
import com.vistaar.tv.Epg
import com.vistaar.tv.PhoneLogo
import com.vistaar.tv.PhonePlayerActivity
import com.vistaar.tv.Program
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.PhoneNav
import com.vistaar.tv.ui.components.VBottomNav
import com.vistaar.tv.ui.theme.N

private const val LEFT_COL_DP = 70
private const val ROW_DP = 64
private const val PX_PER_MIN_DP = 3
private const val TOTAL_MINUTES = 24 * 60
private const val TICK_STEP_MIN = 15

private fun dayStartMillis(): Long = java.util.Calendar.getInstance().apply {
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis

private fun xOfDp(t: Long): Int {
    val m = ((t - dayStartMillis()) / 60000).toInt().coerceIn(0, TOTAL_MINUTES)
    return PX_PER_MIN_DP * m
}

/** AndGuide: a real EPG grid -- channel logos frozen in a left column, a time ruler sticky at the top, and the
 * timeline (full 24h, not the mockup's 3h demo window -- Review Focus below) scrolling in sync across every
 * row via one shared horizontal ScrollState, with a line marking the current time through the whole grid. Tapping
 * a programme opens a bottom sheet with its details, matching the design.
 *
 * Review focus: the mockup's own fictional data uses a narrow +/-90min sliding window (PPM=4, SPAN=180) since it
 * has no real multi-hour schedule to show; real Epg data spans a full day, so this uses the same full-day grid the
 * View-based Guide (PhoneGuideActivity) already shipped with, just restyled to the new tokens/components. */
@Composable
fun GuideScreen(nav: PhoneNav) {
    var channels by remember { mutableStateOf(Catalog.playableChannels().ifEmpty { Catalog.freeChannels() }) }
    var sheetChannel by remember { mutableStateOf<Channel?>(null) }
    var sheetProgram by remember { mutableStateOf<Program?>(null) }
    val ctx = LocalContext.current

    DisposableEffect(Unit) {
        fun refresh() { channels = Catalog.playableChannels().ifEmpty { Catalog.freeChannels() } }
        val listener = { refresh() }
        Catalog.listen(listener); Catalog.start(false); refresh()
        onDispose { Catalog.unlisten(listener) }
    }

    val vState = remember { LazyListState() }
    val hState = rememberScrollState()
    val gridWidthDp = PX_PER_MIN_DP * TOTAL_MINUTES
    val density = androidx.compose.ui.platform.LocalDensity.current
    // How wide the scrollable area actually is on screen, so each row can skip laying out programmes nowhere
    // near it -- every row used to lay out its whole day regardless of scroll position, which is what made
    // first opening Guide (and every big scroll) so much heavier than Live TV's equally long but lazy list.
    var viewportPx by remember { mutableStateOf(0) }

    // Real EPG grids open centred on right now, not at the start of the day.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val px = with(density) { (xOfDp(System.currentTimeMillis()) - 60).coerceAtLeast(0).dp.toPx() }
        hState.scrollTo(px.toInt())
    }

    Scaffold(
        containerColor = N.bg,
        bottomBar = { VBottomNav(NavTab.Guide) { nav.go(it.route) } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Guide", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
            }
            // Ruler row: a leading spacer matches the frozen logo column so hour labels land over the right columns.
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Spacer(Modifier.width(LEFT_COL_DP.dp).height(28.dp))
                Box(Modifier.horizontalScroll(hState).weight(1f)) {
                    Box(Modifier.width(gridWidthDp.dp).height(28.dp)) {
                        // The day's tick labels never change once computed -- they don't depend on `channels` at
                        // all -- but used to live inline in the composable body, so every unrelated recomposition
                        // (e.g. a Catalog.scanning tick) re-ran ~50 SimpleDateFormat formats for nothing.
                        val ticks = remember {
                            (0..TOTAL_MINUTES step TICK_STEP_MIN).map { m ->
                                val onHour = m % 60 == 0
                                val t = dayStartMillis() + m * 60000L
                                val label = if (onHour) java.text.SimpleDateFormat("h a", java.util.Locale.US).format(java.util.Date(t)) else ":" + (m % 60).toString().padStart(2, '0')
                                Triple(label, onHour, xOfDp(t))
                            }
                        }
                        ticks.forEach { (label, onHour, x) ->
                            Text(
                                label, fontSize = if (onHour) 11.sp else 9.sp, color = if (onHour) N.textTertiary else N.textTertiary.copy(alpha = 0.6f),
                                modifier = Modifier.padding(start = (x + 4).dp, top = if (onHour) 6.dp else 9.dp),
                            )
                        }
                        val nowX = xOfDp(System.currentTimeMillis())
                        Box(Modifier.padding(start = nowX.dp).width(2.dp).fillMaxSize().background(N.accent))
                    }
                }
            }
            Row(Modifier.weight(1f)) {
                LazyColumn(state = vState, userScrollEnabled = false, modifier = Modifier.width(LEFT_COL_DP.dp)) {
                    items(channels, key = { it.id }) { c ->
                        Box(Modifier.fillMaxWidth().height(ROW_DP.dp), contentAlignment = Alignment.Center) {
                            AndroidView(factory = { ctx2 -> PhoneLogo(ctx2, 44, 12).apply { bind(c) } })
                        }
                    }
                }
                Box(
                    Modifier.horizontalScroll(hState).weight(1f)
                        .onSizeChanged { viewportPx = it.width },
                ) {
                    Box(Modifier.width(gridWidthDp.dp)) {
                        LazyColumn(state = vState) {
                            items(channels, key = { it.id }) { c ->
                                GuideRow(c, gridWidthDp, hState, viewportPx) { p -> sheetChannel = c; sheetProgram = p }
                            }
                        }
                        val nowX = xOfDp(System.currentTimeMillis())
                        Box(Modifier.padding(start = nowX.dp).width(2.dp).fillMaxSize().background(N.accent.copy(alpha = 0.85f)))
                    }
                }
            }
        }
    }

    val sc = sheetChannel; val sp = sheetProgram
    if (sc != null && sp != null) {
        ProgramSheet(sc, sp, onClose = { sheetChannel = null; sheetProgram = null }, onWatch = {
            ctx.startActivity(android.content.Intent(ctx, PhonePlayerActivity::class.java).putExtra("id", sc.id).putExtra("ids", channels.map { it.id }.toLongArray()))
        })
    }
}

@Composable
private fun GuideRow(c: Channel, gridWidthDp: Int, hState: ScrollState, viewportPx: Int, onPick: (Program) -> Unit) {
    var programs by remember(c.id) { mutableStateOf<List<Program>>(emptyList()) }
    DisposableEffect(c.id) { Epg.load(c.id) { programs = it }; onDispose {} }
    val density = androidx.compose.ui.platform.LocalDensity.current

    Box(Modifier.width(gridWidthDp.dp).height(ROW_DP.dp)) {
        val now = System.currentTimeMillis()
        // One screen-width of buffer either side of what's actually visible, so a programme is already laid
        // out just before a scroll brings it on screen instead of popping in at the edge.
        val windowStart = with(density) { (hState.value - viewportPx).coerceAtLeast(0).toDp().value.toInt() }
        val windowEnd = with(density) { (hState.value + 2 * viewportPx).toDp().value.toInt() }
        programs.forEach { p ->
            val x0 = xOfDp(p.start); val x1 = xOfDp(p.end)
            if (x1 < windowStart || x0 > windowEnd) return@forEach
            // A real duration's own width, less a small gap so adjacent programmes never touch or overlap --
            // forcing every block up to a shared minimum (the previous behaviour) is what made short back-to-back
            // programmes bleed into each other.
            val w = (x1 - x0 - 4).coerceAtLeast(20)
            val on = now in p.start..p.end; val past = p.end <= now
            Box(
                Modifier
                    .padding(start = x0.dp, top = 4.dp)
                    .width(w.dp).height((ROW_DP - 8).dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) N.surface3 else if (past) Color(0xFF0E1014) else N.surface2)
                    .clickable { onPick(p) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Text(
                        p.title, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (past) N.textTertiary else N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (w > 110) {
                        val f = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
                        Text(f.format(java.util.Date(p.start)) + " \u2013 " + f.format(java.util.Date(p.end)), fontSize = 12.sp, color = N.textSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramSheet(c: Channel, p: Program, onClose: () -> Unit, onWatch: () -> Unit) {
    val on = System.currentTimeMillis() in p.start..p.end
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(onClick = onClose)) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xFF15181E))
                .clickable(enabled = false) {}
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.24f)))
            Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(160.dp).clip(RoundedCornerShape(18.dp))) {
                AndroidView(factory = { ArtView(it, c.id.toInt()) }, modifier = Modifier.fillMaxSize())
            }
            val f = java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (on) {
                    Text(
                        "LIVE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = N.textPrimary,
                        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(N.live).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(Catalog.label(c) + " \u00b7 " + f.format(java.util.Date(p.start)) + " \u2013 " + f.format(java.util.Date(p.end)), fontSize = 13.sp, color = N.textSecondary)
            }
            Text(p.title, Modifier.padding(top = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
            Text(p.desc.ifEmpty { "No description from the broadcaster." }, Modifier.padding(top = 6.dp, bottom = 16.dp), fontSize = 14.sp, color = N.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (on) {
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp)).background(N.primaryButtonFill).clickable(onClick = onWatch),
                        contentAlignment = Alignment.Center,
                    ) { Text("Watch live", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = N.primaryButtonText) }
                }
                Box(
                    (if (on) Modifier.padding(horizontal = 20.dp) else Modifier.weight(1f)).height(52.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.08f)).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Text("Close", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = N.textPrimary) }
            }
        }
    }
}
