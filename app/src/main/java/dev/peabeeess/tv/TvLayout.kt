package dev.peabeeess.tv

import android.view.KeyEvent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.Text
import coil.compose.AsyncImage

val Night = Color(0xFF0B1327)
val Slate = Color(0xFF202F4C)
val Mint = Color(0xFF62F2CD)
val Frost = Color(0xFFB8C7DF)
val Snow = Color(0xFFF8FBFF)
val Accent = Color(0xFFFFD466)
private val corners = RoundedCornerShape(13.dp)

@Composable
fun Label(value: String, size: Int = 15, color: Color = Snow, bold: Boolean = false,
          lines: Int = 1, mod: Modifier = Modifier) {
    Text(value, modifier = mod, color = color, fontSize = size.sp, lineHeight = (size * 1.23f).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}

enum class Tab(val title: String) {
    Home("Home"), Browse("Browse"), Search("Search"), Library("My Library"), Settings("Settings")
}

class Route(val tab: Tab, val show: Show? = null, val video: Video? = null, val hidden: Boolean = false) {
    var row by mutableStateOf("")
    var column by mutableStateOf("")
    var filter by mutableStateOf("")
    var query by mutableStateOf("")
    var matches = emptyList<Video>()
    val last = mutableMapOf<String, String>()
    val vertical = LazyListState()
    val horizontal = mutableMapOf<String, LazyListState>()
}

data class Tile(val title: String, val id: String = title, val show: Show? = null,
                val video: Video? = null, val mark: Mark? = null, val chosen: Boolean = false,
                val action: () -> Unit)

data class Hero(val badge: String, val title: String, val summary: String, val image: String, val show: Show? = null)
data class Strip(val name: String, val tiles: List<Tile>, val heading: String = "",
                 val hero: Hero? = null, val grid: Boolean = false, val setting: Boolean = false)

private val icons = listOf(Icons.Default.Home, Icons.Default.List, Icons.Default.Search,
    Icons.Default.Favorite, Icons.Default.Settings)

@Composable
private fun Rail(active: Tab, menu: Tab?, select: (Tab) -> Unit) {
    Column(Modifier.fillMaxHeight().width(if (menu == null) 68.dp else 185.dp)
        .background(Color(0xFF0E1930)).padding(horizontal = 10.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Crop the adaptive icon's safe padding for the navigation rail.
            Image(painterResource(R.drawable.bee_foreground), null, Modifier.size(46.dp).scale(1.65f))
            if (menu != null) Label("  PeaBeeEss", 19, bold = true)
        }
        Spacer(Modifier.height(23.dp))
        for (tab in Tab.entries) {
            if (tab == Tab.Settings) Spacer(Modifier.weight(1f))
            val on = menu == tab
            val color = when { on -> Night; active == tab -> Mint; else -> Frost }
            Row(Modifier.fillMaxWidth().height(47.dp).clip(corners)
                .background(if (on) Mint else if (active == tab) Slate else Color.Transparent)
                .clickable { select(tab) }.padding(start = 12.dp)
                .semantics { contentDescription = tab.title; selected = on },
                verticalAlignment = Alignment.CenterVertically) {
                IconImage(icons[tab.ordinal], color, 24)
                if (menu != null) Label("   ${tab.title}", 16, color, true)
            }
        }
    }
}

@Composable
private fun IconImage(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, size: Int) =
    Image(icon, null, Modifier.size(size.dp), colorFilter = ColorFilter.tint(color))

@Composable
private fun Art(show: Show, modifier: Modifier) {
    Box(modifier.background(Slate)) {
        AsyncImage(show.background, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        AsyncImage(show.art, null, Modifier.align(Alignment.BottomEnd).fillMaxHeight().fillMaxWidth(.55f),
            alignment = Alignment.BottomEnd)
        AsyncImage(show.logo, null, Modifier.align(Alignment.CenterStart).fillMaxWidth(.58f).padding(6.dp))
    }
}

@Composable
fun Pill(tile: Tile, focus: Boolean, setting: Boolean = false, modifier: Modifier = Modifier) {
    val bg = if (focus) Mint else if (tile.chosen) Color(0xFF385A71) else Slate
    Box(modifier.then(if (setting) Modifier.width(600.dp) else Modifier)
        .height(if (setting) 47.dp else 38.dp).clip(RoundedCornerShape(if (setting) 12.dp else 22.dp))
        .background(bg).clickable(onClick = tile.action).padding(horizontal = if (tile.title.length == 1) 13.dp else 18.dp)
        .semantics { selected = focus }, contentAlignment = Alignment.CenterStart) {
        Label(tile.title, if (setting) 16 else 14, if (focus) Night else if (tile.chosen) Mint else Snow, true)
    }
}

@Composable
private fun HeroPanel(hero: Hero, actions: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(238.dp).clip(RoundedCornerShape(20.dp)).background(Slate)) {
        val image = Modifier.fillMaxHeight().fillMaxWidth(.59f).align(Alignment.CenterEnd)
        if (hero.show != null) Art(hero.show, image)
        else AsyncImage(hero.image, null, image, contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Color(0xFF152442), .46f to Color(0xFF152442), .72f to Color.Transparent)))
        Column(Modifier.align(Alignment.CenterStart).padding(start = 25.dp).fillMaxWidth(.57f),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Label(hero.badge, 13, Mint, true)
            Label(hero.title, if (hero.title.length > 29) 24 else 30, bold = true, lines = 2)
            if (hero.summary.isNotBlank()) Label(hero.summary, 14, Frost, lines = 2, mod = Modifier.fillMaxWidth(.82f))
            actions()
        }
    }
}

@Composable
private fun Poster(tile: Tile, focus: Boolean, width: Dp) {
    val video = tile.video
    Column(Modifier.width(width).clickable(onClick = tile.action).semantics { selected = focus }) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (video != null) 1.78f else 1.96f)
            .border(3.dp, if (focus) Mint else Color.Transparent, corners).padding(5.dp)
            .clip(RoundedCornerShape(9.dp)).background(Slate)) {
            if (tile.show != null) Art(tile.show, Modifier.fillMaxSize())
            if (video != null) {
                AsyncImage(video.art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (video.duration > 0) Label("${(video.duration + 59) / 60} min", 11, bold = true,
                    mod = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Night.copy(.88f), corners)
                        .padding(horizontal = 7.dp, vertical = 3.dp))
                val pos = tile.mark?.position ?: 0
                if (pos > 0 && video.duration > 0) Box(Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth((pos / (video.duration * 1000f)).coerceIn(0f, 1f)).height(4.dp).background(Mint))
            }
            if (video?.signed == true) Label("ASL", 12, Night, true, mod = Modifier.align(Alignment.TopEnd)
                .padding(6.dp).background(Accent, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
            val icon = when { tile.mark?.favorite == true -> Icons.Default.Favorite
                tile.mark?.watched == true -> Icons.Default.Check
                else -> null }
            if (icon != null) Box(Modifier.padding(6.dp).background(Night, CircleShape).padding(4.dp)) {
                IconImage(icon, Accent, 16)
            }
        }
        Label(tile.title, 14, if (focus) Mint else Snow, true, mod = Modifier.padding(horizontal = 6.dp))
        if (video != null) Label(listOf(video.show, video.label).filter(String::isNotBlank).joinToString("   ·   "),
            12, Frost, mod = Modifier.padding(horizontal = 6.dp))
    }
}

private suspend fun LazyListState.reveal(index: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null || item.offset < info.viewportStartOffset) scrollToItem(index)
    else if (item.offset + item.size > info.viewportEndOffset)
        scrollToItem(index, (item.size - info.viewportEndOffset).coerceAtMost(0))
}

@Composable
fun TvLayout(route: Route, strips: List<Strip>, title: String, status: String,
             menu: Tab?, select: (Tab) -> Unit, rail: (Tab?) -> Unit,
             keys: ((Int) -> Boolean) -> Unit) {
    val rows = strips.filter { it.tiles.isNotEmpty() }
    val ri = rows.indexOfFirst { it.name == route.row }.coerceAtLeast(0)
    val current = rows.getOrNull(ri)
    val ci = current?.tiles?.indexOfFirst { it.id == route.column }?.coerceAtLeast(0) ?: 0
    fun move(to: Int, col: Int? = null) {
        val row = rows.getOrNull(to) ?: return
        val desired = col ?: if (row.grid && current?.grid == true) ci else
            row.tiles.indexOfFirst { it.id == route.last[row.name] }
        route.row = row.name
        route.column = row.tiles[desired.coerceIn(0, row.tiles.lastIndex)].id
        route.last[row.name] = route.column
    }
    SideEffect {
        keys { key ->
            when (key) {
                KeyEvent.KEYCODE_DPAD_UP -> if (menu != null) rail(Tab.entries[(menu.ordinal-1).coerceAtLeast(0)]) else move(ri-1)
                KeyEvent.KEYCODE_DPAD_DOWN -> if (menu != null) rail(Tab.entries[(menu.ordinal+1).coerceAtMost(Tab.entries.lastIndex)]) else move(ri+1)
                KeyEvent.KEYCODE_DPAD_LEFT -> if (ci == 0 && menu == null) rail(route.tab) else if (menu == null) move(ri, ci-1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (menu != null) rail(null) else move(ri, ci+1)
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> if (menu != null) select(menu) else current?.tiles?.get(ci)?.action?.invoke()
                KeyEvent.KEYCODE_SEARCH -> select(Tab.Search)
                else -> return@keys false
            }
            true
        }
    }
    LaunchedEffect(route, ri, current?.name) { if (current != null) route.vertical.reveal(ri) }
    Box(Modifier.fillMaxSize().background(Night)) {
        Column(Modifier.padding(start = 90.dp, end = 24.dp, top = 18.dp)) {
            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(title, 22, bold = true, mod = Modifier.weight(1f))
                Label(status, 13, Frost)
            }
            Spacer(Modifier.height(7.dp))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val width = (maxWidth - 27.dp) / 4
                LazyColumn(Modifier.fillMaxSize(), state = route.vertical,
                    verticalArrangement = Arrangement.spacedBy(13.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
                    itemsIndexed(rows, key = { _, row -> row.name }) { i, row ->
                        Column {
                            if (row.heading.isNotBlank()) Label(row.heading, 17, bold = true, mod = Modifier.padding(bottom = 6.dp))
                            val state = route.horizontal.getOrPut(row.name) { LazyListState() }
                            if (ri == i) LaunchedEffect(route, ci, row.name) { state.reveal(ci) }
                            val line: @Composable () -> Unit = {
                                LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    itemsIndexed(row.tiles, key = { _, item -> item.id }) { j, item ->
                                        val on = menu == null && ri == i && ci == j
                                        if (item.show == null && item.video == null) Pill(item, on, row.setting)
                                        else Poster(item, on, width)
                                    }
                                }
                            }
                            if (row.hero != null) HeroPanel(row.hero, line) else line()
                        }
                    }
                }
            }
        }
        if (menu != null) Box(Modifier.fillMaxSize().background(Night.copy(.75f)))
        Rail(route.tab, menu, select)
    }
}
