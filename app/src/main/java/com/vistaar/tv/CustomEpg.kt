package com.vistaar.tv

import android.os.Handler
import android.os.Looper
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.PushbackInputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * Programme guide for the custom playlist, from its own XMLTV ([Custom.epgUrl]). That file lists every channel
 * the provider knows about -- tens of MB -- so it's streamed once per playlist and only <programme> elements
 * whose channel id is one of [Custom]'s [Channel.tvgId]s, inside the Guide's forward window, are kept; everything
 * else is skipped as it's read, to keep memory bounded on weak devices.
 */
object CustomEpg {
    private const val CACHE_MS = 6 * 3600_000L
    private const val FORWARD_DAYS = 8
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    var dir: File? = null

    private var byTvgId: Map<String, List<Program>> = emptyMap()
    private var loadedUrl = ""
    private var loadingUrl = ""
    private val waiters = ArrayList<() -> Unit>()

    /** [offset] is the day relative to today, same convention as [Epg.load]. */
    fun load(tvgId: String, offset: Int, done: (List<Program>) -> Unit) {
        val url = Custom.epgUrl
        if (url.isEmpty() || tvgId.isEmpty()) { done(emptyList()); return }
        if (loadedUrl == url) { done(dayOf(byTvgId[tvgId], offset)); return }
        waiters.add { done(dayOf(byTvgId[tvgId], offset)) }
        if (loadingUrl == url) return // a fetch for this same playlist is already in flight; this waiter rides it
        loadingUrl = url
        fetch(url)
    }

    private fun dayOf(list: List<Program>?, offset: Int): List<Program> {
        if (list.isNullOrEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val ds = Timeline.dayStart(now, offset); val de = Timeline.dayStart(now, offset + 1)
        return list.filter { it.end > ds && it.start < de }
    }

    private fun cacheFile(url: String) = File(dir, "custom-epg-" + Integer.toHexString(url.hashCode()) + ".bin")

    private fun fetch(url: String) {
        pool.execute {
            val f = cacheFile(url)
            val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < CACHE_MS
            if (!fresh) try { Api.download(url, f) { } } catch (e: Exception) { if (!f.exists()) { finish(url, emptyMap()); return@execute } }
            val wanted = Custom.channels.mapNotNull { it.tvgId.ifEmpty { null } }.toHashSet()
            val map = try { parse(f, wanted) } catch (e: Exception) { emptyMap() }
            finish(url, map)
        }
    }

    private fun finish(url: String, map: Map<String, List<Program>>) {
        main.post {
            byTvgId = map; loadedUrl = url; loadingUrl = ""
            val w = waiters.toList(); waiters.clear()
            w.forEach { it() }
        }
    }

    /** Streams [f] (plain XMLTV or gzipped) and keeps only programmes in [wanted] channels within the Guide's forward window. */
    private fun parse(f: File, wanted: Set<String>): Map<String, List<Program>> {
        val now = System.currentTimeMillis()
        val winStart = Timeline.dayStart(now, 0); val winEnd = Timeline.dayStart(now, FORWARD_DAYS)
        val result = HashMap<String, ArrayList<Program>>()
        PushbackInputStream(FileInputStream(f), 2).use { pb ->
            val magic = ByteArray(2); val n = pb.read(magic); if (n > 0) pb.unread(magic, 0, n)
            val gz = n == 2 && magic[0] == 0x1f.toByte() && (magic[1].toInt() and 0xFF) == 0x8b
            (if (gz) GZIPInputStream(pb) else pb).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var curId: String? = null; var curStart = 0L; var curEnd = 0L
                var title = StringBuilder(); var desc = StringBuilder(); var inTitle = false; var inDesc = false; var srno = 0L
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "programme" -> {
                                val ch = parser.getAttributeValue(null, "channel") ?: ""
                                val s = xmltvTime(parser.getAttributeValue(null, "start")); val e = xmltvTime(parser.getAttributeValue(null, "stop"))
                                curId = if (ch in wanted && e > winStart && s < winEnd && e > s) ch else null
                                curStart = s; curEnd = e; title.clear(); desc.clear()
                            }
                            "title" -> if (curId != null) inTitle = true
                            "desc" -> if (curId != null) inDesc = true
                        }
                        XmlPullParser.TEXT -> if (inTitle) title.append(parser.text) else if (inDesc) desc.append(parser.text)
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "title" -> inTitle = false
                            "desc" -> inDesc = false
                            "programme" -> {
                                curId?.let { result.getOrPut(it) { ArrayList() }.add(Program(srno++, title.toString().trim(), "", curStart, curEnd, desc.toString().trim())) }
                                curId = null
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return result
    }

}

/** XMLTV time: "yyyyMMddHHmmss [+-]HHmm". Malformed/missing times become 0 so the programme is dropped (end <= start).
 *  Top-level (not a member of [CustomEpg]) so testing it doesn't trigger that object's Looper-dependent init. */
internal fun xmltvTime(s: String?): Long {
    if (s == null || s.length < 14) return 0L
    return try {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        c.clear()
        c.set(s.substring(0, 4).toInt(), s.substring(4, 6).toInt() - 1, s.substring(6, 8).toInt(), s.substring(8, 10).toInt(), s.substring(10, 12).toInt(), s.substring(12, 14).toInt())
        var t = c.timeInMillis
        val off = s.substring(14).trim()
        if (off.length >= 5) { val sign = if (off[0] == '-') -1 else 1; t -= sign * (off.substring(1, 3).toLong() * 3_600_000L + off.substring(3, 5).toLong() * 60_000L) }
        t
    } catch (e: Exception) { 0L }
}
