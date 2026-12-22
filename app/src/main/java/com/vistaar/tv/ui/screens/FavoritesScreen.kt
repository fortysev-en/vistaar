package com.vistaar.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.navigation.NavHostController
import kotlin.math.roundToInt
import com.vistaar.tv.ArtView
import com.vistaar.tv.Catalog
import com.vistaar.tv.Channel
import com.vistaar.tv.Epg
import com.vistaar.tv.PhoneLogo
import com.vistaar.tv.PhonePlayerActivity
import com.vistaar.tv.ui.components.NavTab
import com.vistaar.tv.ui.components.VBottomNav
import com.vistaar.tv.ui.components.navigateTab
import com.vistaar.tv.ui.components.pressScale
import com.vistaar.tv.ui.theme.N

/** AndFavorites: a 2-column grid, program-first card text matching Live TV/Guide, with an Edit mode that shows
 * a remove button per card and a long-press drag to reorder -- the same persisted order (Catalog.saveFavOrder)
 * TV/web's own Move already writes to. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FavoritesScreen(nav: NavHostController) {
    var favs by remember { mutableStateOf(Catalog.favourites()) }
    var editing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // Drag-to-reorder state: the dragged card tracks the finger via translation (graphicsLayer) instead of
    // taking part in the grid's own layout pass, while every other card still animates into its new slot.
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableStateOf(0) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val spacingPx = with(density) { 14.dp.toPx() }

    DisposableEffect(Unit) {
        // A drag reorders `favs` locally ahead of Catalog.saveFavOrder on drag end; a background refresh mid-drag
        // would otherwise yank the list out from under the user's finger.
        fun refresh() { if (draggingId == null) favs = Catalog.favourites() }
        Catalog.onChange = { refresh() }; Catalog.start(false); refresh()
        onDispose { Catalog.onChange = null }
    }

    fun play(c: Channel) {
        ctx.startActivity(android.content.Intent(ctx, PhonePlayerActivity::class.java).putExtra("id", c.id).putExtra("ids", favs.map { it.id }.toLongArray()))
    }

    Scaffold(
        containerColor = N.bg,
        bottomBar = { VBottomNav(NavTab.Favorites) { nav.navigateTab(it.route) } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Favorites", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
                    Text(
                        favs.size.toString() + if (favs.size == 1) " channel" else " channels",
                        fontSize = 13.sp, color = N.textSecondary, modifier = Modifier.padding(start = 10.dp, bottom = 4.dp),
                    )
                }
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (editing) N.primaryButtonFill else N.surface2)
                        .clickable { editing = !editing }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (editing) "Done" else "Edit", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (editing) N.primaryButtonText else N.textPrimary)
                }
            }
            Text(
                if (editing) "Tap \u2212 to remove, or hold and drag to reorder." else "Your list syncs to TV and PC.",
                fontSize = 13.sp, color = N.textTertiary,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 14.dp),
            )
            if (favs.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No favorites yet", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary)
                    Text(
                        "Tap the star on any channel to pin it here.", fontSize = 14.sp, color = N.textSecondary, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Box(
                        Modifier.padding(top = 20.dp).height(48.dp).clip(RoundedCornerShape(16.dp))
                            .background(N.primaryButtonFill).clickable { nav.navigate("live") }.padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Browse Live TV", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = N.primaryButtonText) }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(favs, key = { _, c -> c.id }) { index, c ->
                        val isDragging = c.id == draggingId
                        val itemModifier = Modifier
                            .onSizeChanged { if (cardSize == IntSize.Zero) cardSize = it }
                            .then(
                                if (isDragging) {
                                    Modifier.zIndex(1f).graphicsLayer {
                                        translationX = dragOffset.x; translationY = dragOffset.y
                                        scaleX = 1.04f; scaleY = 1.04f
                                    }
                                } else Modifier.animateItemPlacement()
                            )
                            .pointerInput(editing) {
                                if (!editing) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingId = c.id; dragStartIndex = index; dragOffset = Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd = { draggingId = null; Catalog.saveFavOrder(favs.map { it.id }) },
                                    onDragCancel = { draggingId = null },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount
                                        val cellW = cardSize.width + spacingPx
                                        val cellH = cardSize.height + spacingPx
                                        if (cellW <= 0f || cellH <= 0f) return@detectDragGesturesAfterLongPress
                                        val targetCol = (dragStartIndex % 2 + (dragOffset.x / cellW).roundToInt()).coerceIn(0, 1)
                                        val targetRow = (dragStartIndex / 2 + (dragOffset.y / cellH).roundToInt()).coerceIn(0, favs.lastIndex / 2)
                                        val targetIndex = (targetRow * 2 + targetCol).coerceIn(0, favs.lastIndex)
                                        val currentIndex = favs.indexOfFirst { it.id == draggingId }
                                        if (targetIndex != currentIndex && currentIndex >= 0) {
                                            favs = favs.toMutableList().apply { add(targetIndex, removeAt(currentIndex)) }
                                        }
                                    },
                                )
                            }
                        FavCard(
                            c, editing, itemModifier,
                            onPlay = { play(c) },
                            onRemove = { Catalog.toggleFav(c.id); favs = Catalog.favourites() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavCard(c: Channel, editing: Boolean, modifier: Modifier = Modifier, onPlay: () -> Unit, onRemove: () -> Unit) {
    var programTitle by remember(c.id) { mutableStateOf("") }
    var progress by remember(c.id) { mutableStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    DisposableEffect(c.id) {
        Epg.load(c.id) { list ->
            val p = Epg.now(list)
            programTitle = p?.title ?: ""
            if (p != null) progress = ((System.currentTimeMillis() - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
        onDispose {}
    }
    Box(modifier) {
        Column {
            Box(Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(16.dp)).pressScale(enabled = !editing, onClick = onPlay)) {
                AndroidView(factory = { ArtView(it, c.id.toInt()) }, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to N.bg.copy(alpha = 0.88f))))
                Text(
                    "LIVE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = N.textPrimary,
                    modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(5.dp)).background(N.live).padding(horizontal = 6.dp, vertical = 1.dp),
                )
                Box(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 10.dp)) {
                    AndroidView(factory = { ctx -> PhoneLogo(ctx, 30, 8).apply { bind(c) } })
                }
                if (progress > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(progress).height(3.dp).background(N.accent))
                    }
                }
            }
            Text(programTitle.ifEmpty { Catalog.label(c) }, Modifier.padding(top = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = N.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Catalog.label(c), fontSize = 12.sp, color = N.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (editing) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(end = 6.dp).size(28.dp).clip(RoundedCornerShape(14.dp))
                    .background(N.primaryButtonFill).clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRemove()
                    },
                contentAlignment = Alignment.Center,
            ) { Text("\u2212", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = N.primaryButtonText) }
        }
    }
}
