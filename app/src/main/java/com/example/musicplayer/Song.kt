package com.example.musicplayer

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class Song(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val duration: Long) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val art: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
}

object MusicRepository {
    fun load(c: Context): List<Song> {
        val out = mutableListOf<Song>()
        val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION
        )
        val sel = "${MediaStore.Audio.Media.DURATION}>0 AND ${MediaStore.Audio.Media.IS_RINGTONE}=0 AND " +
            "${MediaStore.Audio.Media.IS_NOTIFICATION}=0 AND ${MediaStore.Audio.Media.IS_ALARM}=0"
        c.contentResolver.query(m, proj, sel, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { q ->
            while (q.moveToNext()) {
                val artist = q.getString(2)?.takeIf { it != "<unknown>" } ?: "غير معروف"
                out += Song(q.getLong(0), q.getString(1) ?: "بدون عنوان", artist, q.getString(3) ?: "غير معروف", q.getLong(4), q.getLong(5))
            }
        }
        return out
    }
}
