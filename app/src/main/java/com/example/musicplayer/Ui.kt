package com.example.musicplayer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage

fun fmt(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun Art(song: Song, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp = 8.dp) {
    val ph = rememberVectorPainter(Icons.Default.MusicNote)
    AsyncImage(
        model = song.art, contentDescription = null, contentScale = ContentScale.Crop,
        error = ph, fallback = ph, placeholder = ph,
        modifier = Modifier.size(size).clip(RoundedCornerShape(radius))
    )
}

@Composable
fun App(vm: PlayerViewModel) {
    var showNow by remember { mutableStateOf(false) }
    BackHandler(showNow) { showNow = false }
    Box(Modifier.fillMaxSize()) {
        Library(vm) { showNow = true }
        AnimatedVisibility(showNow, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            NowPlaying(vm) { showNow = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Library(vm: PlayerViewModel, openNow: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val shown = remember(vm.songs, query, group) {
        val g = group
        vm.songs.filter { s ->
            (query.isBlank() || s.title.contains(query, true) || s.artist.contains(query, true) || s.album.contains(query, true)) &&
                (g == null || (if (g.first == 1) s.album else s.artist) == g.second)
        }
    }
    Scaffold(bottomBar = { vm.current?.let { MiniPlayer(vm, it, openNow) } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("ابحث عن أغنية أو فنان أو ألبوم") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, null) } },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            )
            TabRow(selectedTabIndex = tab) {
                listOf("الأغاني", "الألبومات", "الفنانين").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i; group = null }, text = { Text(t) })
                }
            }
            group?.let { g ->
                AssistChip(onClick = { group = null }, label = { Text(g.second) },
                    trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 12.dp))
            }
            when {
                tab == 0 -> SongList(shown) { vm.play(shown, it) }
                tab == 1 -> GroupList(vm.songs.groupBy { it.album }.filterKeys { query.isBlank() || it.contains(query, true) }) { group = 1 to it; tab = 0 }
                else -> GroupList(vm.songs.groupBy { it.artist }.filterKeys { query.isBlank() || it.contains(query, true) }) { group = 2 to it; tab = 0 }
            }
        }
    }
}

@Composable
fun SongList(list: List<Song>, onClick: (Int) -> Unit) {
    if (list.isEmpty()) { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("لا توجد أغاني") }; return }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
            ListItem(
                modifier = Modifier.clickable { onClick(i) },
                leadingContent = { Art(s, 48.dp) },
                headlineContent = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${s.artist} • ${s.album}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = { Text(fmt(s.duration)) }
            )
        }
    }
}

@Composable
fun GroupList(groups: Map<String, List<Song>>, onClick: (String) -> Unit) {
    val items = groups.entries.sortedBy { it.key.lowercase() }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(items, key = { _, e -> e.key }) { _, e ->
            ListItem(
                modifier = Modifier.clickable { onClick(e.key) },
                leadingContent = { Art(e.value.first(), 56.dp) },
                headlineContent = { Text(e.key, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${e.value.size} أغنية") }
            )
        }
    }
}

@Composable
fun MiniPlayer(vm: PlayerViewModel, s: Song, open: () -> Unit) {
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth().clickable { open() }) {
        Column {
            LinearProgressIndicator(
                progress = { if (vm.duration > 0) vm.position.toFloat() / vm.duration else 0f },
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(s, 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(vm::toggle) { Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null) }
                IconButton(vm::next) { Icon(Icons.Default.SkipNext, null) }
            }
        }
    }
}

@Composable
fun NowPlaying(vm: PlayerViewModel, close: () -> Unit) {
    val s = vm.current ?: return
    var drag by remember { mutableStateOf<Float?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    LaunchedEffect(s.id) { vm.loadLyrics(s) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importLrc(s, it) } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(close) { Icon(Icons.Default.KeyboardArrowDown, null) }
                Row {
                    if (showLyrics) IconButton({ picker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.UploadFile, null) }
                    IconButton({ showLyrics = !showLyrics }) {
                        Icon(Icons.Default.Lyrics, null, tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                if (showLyrics) LyricsView(vm) else Art(s, 300.dp, 24.dp)
            }
            Spacer(Modifier.height(16.dp))
            Text(s.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(s.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Slider(
                value = drag ?: if (vm.duration > 0) vm.position.toFloat() / vm.duration else 0f,
                onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { vm.seekTo((it * vm.duration).toLong()) }; drag = null }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(vm.position)); Text(fmt(vm.duration))
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(vm::toggleShuffle) {
                    Icon(Icons.Default.Shuffle, null, tint = if (vm.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(vm::prev) { Icon(Icons.Default.SkipPrevious, null, Modifier.size(40.dp)) }
                FilledIconButton(vm::toggle, Modifier.size(72.dp)) {
                    Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(40.dp))
                }
                IconButton(vm::next) { Icon(Icons.Default.SkipNext, null, Modifier.size(40.dp)) }
                IconButton(vm::cycleRepeat) {
                    Icon(
                        if (vm.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, null,
                        tint = if (vm.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
