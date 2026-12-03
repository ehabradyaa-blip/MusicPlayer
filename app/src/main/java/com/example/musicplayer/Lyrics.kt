package com.example.musicplayer

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val synced: List<LyricLine>, val plain: String?)

private val TAG = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")

fun parseLyrics(text: String): Lyrics {
    val lines = mutableListOf<LyricLine>()
    text.lines().forEach { l ->
        val tags = TAG.findAll(l).toList()
        if (tags.isEmpty()) return@forEach
        val content = l.substring(tags.last().range.last + 1).trim()
        tags.forEach { m ->
            val frac = m.groupValues[3]
            val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
            lines += LyricLine(m.groupValues[1].toLong() * 60000 + m.groupValues[2].toLong() * 1000 + ms, content)
        }
    }
    return if (lines.isNotEmpty()) Lyrics(lines.sortedBy { it.timeMs }, null) else Lyrics(emptyList(), text.trim())
}

/** Lyrics from LRCLIB (free, no API key), cached locally per song. */
object LyricsRepository {
    private fun dir(c: Context) = File(c.filesDir, "lyrics").apply { mkdirs() }
    private fun file(c: Context, s: Song) = File(dir(c), "${s.id}.lrc")

    fun save(c: Context, s: Song, text: String) = file(c, s).writeText(text)

    suspend fun fetch(c: Context, s: Song): String? = withContext(Dispatchers.IO) {
        file(c, s).takeIf { it.exists() }?.let { return@withContext it.readText() }
        val text = runCatching { remote(s) }.getOrNull()
        if (text != null) save(c, s, text)
        text
    }

    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    private fun get(url: String): String? {
        val con = URL(url).openConnection() as HttpURLConnection
        con.setRequestProperty("User-Agent", "MusicPlayer/1.0")
        con.connectTimeout = 8000; con.readTimeout = 8000
        return try { if (con.responseCode == 200) con.inputStream.bufferedReader().readText() else null } finally { con.disconnect() }
    }

    private fun pick(o: JSONObject): String? {
        for (k in listOf("syncedLyrics", "plainLyrics")) {
            if (!o.isNull(k)) o.optString(k).takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun remote(s: Song): String? {
        val known = s.artist != "غير معروف"
        if (known) {
            val q = "track_name=${enc(s.title)}&artist_name=${enc(s.artist)}&album_name=${enc(s.album)}&duration=${s.duration / 1000}"
            get("https://lrclib.net/api/get?$q")?.let { pick(JSONObject(it)) }?.let { return it }
        }
        val q = if (known) "${s.title} ${s.artist}" else s.title
        get("https://lrclib.net/api/search?q=${enc(q)}")?.let {
            val a = JSONArray(it)
            for (i in 0 until a.length()) pick(a.getJSONObject(i))?.let { r -> return r }
        }
        return null
    }
}

@Composable
fun LyricsView(vm: PlayerViewModel) {
    when (vm.lyricsStatus) {
        1 -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        2 -> {
            val l = vm.lyrics ?: return
            if (l.synced.isNotEmpty()) SyncedLyrics(vm, l.synced)
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(l.plain.orEmpty(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth())
            }
        }
        else -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text("لا توجد كلمات لهذه الأغنية\nيمكنك استيراد ملف LRC من الزر بالأعلى", textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SyncedLyrics(vm: PlayerViewModel, lines: List<LyricLine>) {
    val idx by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= vm.position + 300 }.coerceAtLeast(0) } }
    val state = rememberLazyListState()
    LaunchedEffect(idx) { state.animateScrollToItem((idx - 2).coerceAtLeast(0)) }
    LazyColumn(Modifier.fillMaxSize(), state = state, horizontalAlignment = Alignment.CenterHorizontally) {
        itemsIndexed(lines) { i, ln ->
            val active = i == idx
            Text(
                ln.text.ifBlank { "♪" }, textAlign = TextAlign.Center,
                style = if (active) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().clickable { vm.seekTo(ln.timeMs) }.padding(vertical = 8.dp)
            )
        }
    }
}
