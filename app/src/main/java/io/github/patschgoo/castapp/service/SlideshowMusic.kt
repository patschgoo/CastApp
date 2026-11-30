package io.github.patschgoo.castapp.service

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/**
 * Slideshow with music: songs the user picked (casting card → Music) play while photos are shown.
 * A CastApp TV plays them itself (`castapp:music:`, the phone serves the files); on every other TV
 * the phone plays them, since a TV without CastApp shows one thing at a time.
 */
object SlideshowMusic {
    data class Song(val uri: String, val name: String, val mime: String)

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs

    /** At most this many songs, so the list sent to the TV stays small. */
    const val MAX_SONGS = 50

    fun set(list: List<Song>) {
        _songs.value = list.distinctBy { it.uri }.take(MAX_SONGS)
    }

    fun clear() = set(emptyList())

    /** The marker's text: a JSON array of addresses. */
    fun encode(urls: List<String>): String = JSONArray(urls).toString()

    /** Addresses from [text] ([encode]); only http(s), at most [MAX_SONGS]. */
    fun decode(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf { u -> u.startsWith("http://") || u.startsWith("https://") } }
                .take(MAX_SONGS)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Plays [SlideshowMusic.songs] on the phone (or what it's connected to), one after the other and
 * round again. Every call may come from any thread; the player lives on the main thread.
 */
@OptIn(UnstableApi::class)
class PhoneMusic(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var playing: List<String> = emptyList()

    /** Plays [uris] (from the start when the list changed), or stops for an empty list. */
    fun play(uris: List<String>) = main.post {
        if (uris.isEmpty()) {
            releaseNow()
            return@post
        }
        val p = player ?: ExoPlayer.Builder(context).build().also {
            it.repeatMode = Player.REPEAT_MODE_ALL
            player = it
        }
        if (uris != playing) {
            p.setMediaItems(uris.map { MediaItem.fromUri(Uri.parse(it)) })
            p.prepare()
            playing = uris
        }
        p.play()
    }

    fun pause() = main.post { player?.pause() }

    fun release() = main.post { releaseNow() }

    private fun releaseNow() {
        player?.release()
        player = null
        playing = emptyList()
    }
}
