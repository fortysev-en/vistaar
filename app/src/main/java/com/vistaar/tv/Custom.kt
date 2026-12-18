package com.vistaar.tv

import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * The viewer's own M3U playlist, shown under the "My Playlist" tab. Unlike [Free] this one is
 * fully user-editable (see [switchTo]). Ids are salted differently from [Free]'s so the two
 * playlists' hashed ids don't collide.
 */
object Custom {
    private const val ID_SALT = "custom:"
    private const val CACHE_MS = 6 * 3600_000L
    private val main = Handler(Looper.getMainLooper())
    var dir: File? = null

    var channels: List<Channel> = emptyList(); private set
    var cats: List<String> = emptyList(); private set
    var loading = false; private set
    var error: String? = null; private set
    /** The playlist's own XMLTV guide, from its `#EXTM3U x-tvg-url="..."` header; empty when it doesn't advertise one. */
    var epgUrl: String = ""; private set

    private fun tvgUrlOf(text: String): String =
        Regex("""(?:x-tvg-url|url-tvg)="([^"]*)"""").find(text.lineSequence().firstOrNull { it.startsWith("#EXTM3U") } ?: "")
            ?.groupValues?.get(1)?.substringBefore(',').orEmpty()

    /** Category label for a custom channel's [Channel.lang] (-1 for the first category, -2 for the next...). */
    fun catName(lang: Int) = cats.getOrNull(-lang - 1) ?: "Custom"

    val shown: List<Channel> get() = channels
    /** The tab name: the viewer's own, or "My Playlist" while none is set. */
    val name: String get() = Store.customPlaylistName.ifEmpty { "My Playlist" }

    /** Switches to another playlist: fetches [url] first and only keeps it if it parses, so a bad link never wipes the list. */
    fun switchTo(url: String, name: String, done: (String?) -> Unit) {
        Thread {
            var text = ""; var parsed: Pair<List<Channel>, List<String>>? = null; var err: String? = null
            try {
                text = Api.text(url)
                if (!text.trimStart().startsWith("#EXTM3U")) throw ApiException("That link is not an M3U playlist")
                val r = Free.parse(text, ID_SALT); parsed = r.first; err = r.second
                if (parsed != null) File(dir, cacheName(url)).writeText(text)
            } catch (e: Exception) { err = e.message ?: e.toString() }
            main.post {
                val p = parsed
                if (p == null) { done(err ?: "Could not load that playlist"); return@post }
                Store.customPlaylistUrl = url; Store.customPlaylistName = name.trim(); channels = p.first; cats = p.second; epgUrl = tvgUrlOf(text); error = null; done(null)
            }
        }.start()
    }

    private fun cacheName(url: String = Store.customPlaylistUrl) = "custom-" + Integer.toHexString(url.hashCode()) + ".m3u"

    /** Removes the saved playlist entirely (the "My Playlist" tab goes back to its empty state). */
    fun clear() {
        File(dir, cacheName()).delete()
        Store.customPlaylistUrl = ""; Store.customPlaylistName = ""; channels = emptyList(); cats = emptyList(); epgUrl = ""; error = null
    }

    fun load(force: Boolean, done: () -> Unit) {
        val url = Store.customPlaylistUrl
        if (url.isEmpty()) { channels = emptyList(); cats = emptyList(); epgUrl = ""; error = null; done(); return }
        if (loading || (!force && channels.isNotEmpty())) return
        loading = true; error = null; done()
        Thread {
            var text = ""
            val r = try { text = Free.cachedText(cacheName(url), url, force); Free.parse(text, ID_SALT) } catch (e: Exception) { null to (e.message ?: e.toString()) }
            main.post {
                loading = false
                if (r.first != null) { channels = r.first!!.first; cats = r.first!!.second; epgUrl = tvgUrlOf(text) } else error = r.second
                done()
            }
        }.start()
    }
}
