package com.example.musicplayer

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var current by mutableStateOf<Song?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set

    var lyrics by mutableStateOf<Lyrics?>(null); private set
    /** 0 none, 1 loading, 2 found, 3 not found */
    var lyricsStatus by mutableIntStateOf(0); private set
    private var lyricsJob: Job? = null

    private var controller: MediaController? = null
    private val byId get() = songs.associateBy { it.id.toString() }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) { current = item?.let { byId[it.mediaId] } }
        override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffle = enabled }
        override fun onRepeatModeChanged(mode: Int) { repeat = mode }
    }

    init {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val f = MediaController.Builder(ctx, token).buildAsync()
        f.addListener({
            controller = f.get().also {
                it.addListener(listener)
                isPlaying = it.isPlaying; shuffle = it.shuffleModeEnabled; repeat = it.repeatMode
            }
        }, ContextCompat.getMainExecutor(ctx))
        viewModelScope.launch {
            while (true) {
                controller?.let { position = it.currentPosition; duration = it.duration.coerceAtLeast(0) }
                delay(500)
            }
        }
    }

    fun loadLyrics(song: Song) {
        lyricsJob?.cancel(); lyrics = null; lyricsStatus = 1
        lyricsJob = viewModelScope.launch {
            val t = LyricsRepository.fetch(getApplication(), song)
            if (t == null) lyricsStatus = 3 else { lyrics = parseLyrics(t); lyricsStatus = 2 }
        }
    }

    fun importLrc(song: Song, uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
            }
            if (!text.isNullOrBlank()) {
                withContext(Dispatchers.IO) { LyricsRepository.save(getApplication(), song, text) }
                lyrics = parseLyrics(text); lyricsStatus = 2
            }
        }
    }

    fun load() { songs = MusicRepository.load(getApplication()) }

    fun play(list: List<Song>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(list.map { it.toItem() }, index, 0L)
        c.prepare(); c.play()
        current = list[index]
    }

    private fun Song.toItem() = MediaItem.Builder()
        .setMediaId(id.toString()).setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).setArtworkUri(art).build())
        .build()

    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun next() { controller?.seekToNext() }
    fun prev() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    override fun onCleared() { controller?.release(); super.onCleared() }
}
