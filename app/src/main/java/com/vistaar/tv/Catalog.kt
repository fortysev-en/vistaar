package com.vistaar.tv

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Today's programmes per channel, fetched on demand and cached for two minutes. Main-thread API. */
object Epg {
    private val cache = HashMap<Pair<Long, Int>, Pair<Long, List<Program>>>()
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun cached(id: Long, offset: Int = 0): List<Program>? = cache[id to offset]?.takeIf { System.currentTimeMillis() - it.first < 120_000 }?.second

    /** [offset] is the day relative to today (0 = today); only the Guide asks for other days. */
    fun load(id: Long, offset: Int = 0, done: (List<Program>) -> Unit) {
        if (id < 0) {
            // A custom-playlist channel has its own XMLTV guide, if the playlist advertises one; a Free channel
            // has none of its own, so borrow the one of the same channel on the Jio plan, if there is one.
            val custom = Custom.channels.firstOrNull { it.id == id }
            if (custom != null) return CustomEpg.load(custom.tvgId, offset, done)
            return Catalog.twinOf(id)?.let { load(it, offset, done) } ?: done(emptyList())
        }
        cached(id, offset)?.let { return done(it) }
        pool.execute { val l = Api.epg(id, offset); main.post { cache[id to offset] = System.currentTimeMillis() to l; done(l) } }
    }

    fun now(list: List<Program>): Program? { val t = System.currentTimeMillis(); return list.firstOrNull { t in it.start..it.end } }
    fun next(list: List<Program>): Program? = now(list)?.let { c -> list.firstOrNull { it.start >= c.end } }
}

/**
 * Channel list, "which channels does this account actually get a stream for" and favourites.
 * All state is touched on the main thread only; workers post results back.
 */
object Catalog {
    private const val CACHE_MS = 6 * 3600_000L
    private val main = Handler(Looper.getMainLooper())
    private var gen = 0

    var all: List<Channel> = emptyList(); private set
    val playable = HashSet<Long>()
    /** Channels Jio confirmed (on both the blank probe and the real-programme retry) are not part of this plan;
     *  shown rather than hidden, so the viewer sees why and can recharge instead of wondering where the channel went. */
    val noPlan = HashSet<Long>()
    var scanned = 0; private set
    var scanning = false; private set
    var error: String? = null; private set
    var onChange: (() -> Unit)? = null
    // The phone UI keeps every tab's screen composed at once (see PhoneNav), so more than one of them
    // can be listening for a refresh at the same time -- a single onChange slot meant each new listener
    // silently evicted the last, which is why some tabs stopped seeing scan progress after this stopped
    // being a one-screen-at-a-time app.
    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }

    private val favs = LinkedHashSet<Long>()
    private var pending = false
    private val fire = Runnable { pending = false; onChange?.invoke(); listeners.toList().forEach { it() }; publishFavs() }
    /** Throttled, not debounced: during a scan results arrive constantly, and a debounce would never fire until the scan ended. */
    private var twinFor = -1
    private val twinIdx = HashMap<String, Long>()
    private fun twinKey(n: String) = n.lowercase().replace(Regex("[(].*?[)]"), "").replace(Regex("[^a-z0-9]"), "").removeSuffix("hd")

    /** The playable Jio channel with the same name as free channel [id] ("StarPlus (India) HD" is "Star Plus HD"), or null. */
    fun twinOf(id: Long): Long? {
        val f = Free.shown.firstOrNull { it.id == id } ?: return null
        if (twinFor != playable.size) { twinIdx.clear(); playableChannels().forEach { twinIdx.putIfAbsent(twinKey(it.name), it.id) }; twinFor = playable.size }
        return twinKey(f.name).takeIf { it.length >= 4 }?.let { twinIdx[it] }
    }

    private fun changed() { if (!pending) { pending = true; main.postDelayed(fire, 700) } }

    /** Channels the plan includes, plus ones it confirmed are excluded (shown locked, not hidden), limited to the
     *  languages chosen on first run (none chosen = all). */
    fun playableChannels() = all.filter { (it.id in playable || it.id in noPlan) && visible(it) }
    fun visible(c: Channel): Boolean { val l = Store.langs; return l.isEmpty() || c.lang !in LANGUAGES || c.lang in l }
    fun isFav(id: Long) = id in favs
    fun isNoPlan(id: Long) = id in noPlan

    // These four mirror the same pattern: a pref string parsed on every call (isBad()/label() etc. run on every row
    // render and every player error-retry), reparsed only when the backing pref string actually changed instead.
    private var badRaw: String? = null; private var badParsed: Map<Long, Long> = emptyMap()
    /** Channels that listed fine but failed to play twice in a row; remembered for 6 hours, then tried again. */
    private fun bad(): Map<Long, Long> {
        val raw = Store.prefs.getString("bad", "")!!
        if (raw != badRaw) {
            badRaw = raw
            badParsed = raw.split(",").mapNotNull { e ->
                val p = e.split(":"); val id = p.getOrNull(0)?.toLongOrNull(); val t = p.getOrNull(1)?.toLongOrNull()
                if (id != null && t != null) id to t else null
            }.toMap()
        }
        return badParsed.filterValues { System.currentTimeMillis() - it < CACHE_MS } // freshness still checked every call
    }
    fun isBad(id: Long) = id in bad()
    private fun saveBad(m: Map<Long, Long>) = Store.prefs.edit().putString("bad", m.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()
    fun markBad(id: Long) = saveBad(bad() + (id to System.currentTimeMillis()))
    fun clearBad(id: Long) { val m = bad(); if (id in m) saveBad(m - id) }
    /** Saved channels in the viewer's own order (ones never moved keep Jio first, then free, after the arranged ones). */
    fun favourites(): List<Channel> {
        pruneDeadFavs()
        val all = (playableChannels().filter { it.id in favs } + Free.shown.filter { it.id in favs } + Custom.shown.filter { it.id in favs }).distinctBy { it.id }
        return Order.arrange(all, favOrder()) { it.id.toString() }
    }

    private val publish = Runnable {
        // While a list is still loading (or failed to), favourites() is short: don't take cards off the home screen for that.
        if (Free.loading || Custom.loading || scanning) return@Runnable
        val f = favourites()
        if (f.isEmpty() && favs.isNotEmpty() && (error ?: Free.error ?: Custom.error) != null) return@Runnable
        HomeScreenRow.sync(f)
    }
    /** Passes the favourites on to the TV's home screen shortly after they change (see [HomeScreenRow]). */
    fun publishFavs() { main.removeCallbacks(publish); if (Store.homeRow) main.postDelayed(publish, 1000) }

    /** Drops favourites whose channel came from Free TV or My Playlist once that source has fully reloaded and no
     * longer has them (the admin emptied Free TV, or the playlist was removed/switched) -- a stale favourite shouldn't
     * outlive its own playlist. Jio favourites (positive ids) are never pruned here: [playableChannels] can be
     * legitimately empty for a moment (offline, scanning, signed out) without the plan actually dropping the channel. */
    private fun pruneDeadFavs() {
        if (Free.loading || Custom.loading || favs.isEmpty()) return
        val alive = (Free.shown.map { it.id } + Custom.shown.map { it.id }).toHashSet()
        val dead = favs.filter { it < 0 && it !in alive }
        if (dead.isEmpty()) return
        favs.removeAll(dead.toSet())
        val deadStr = dead.map { it.toString() }.toSet()
        Store.prefs.edit().putString("favs", favs.joinToString(","))
            .putString("favNames", names().apply { dead.forEach { remove(it.toString()) } }.toString())
            .putString("favOrder", favOrder().filter { it !in deadStr }.joinToString(","))
            .apply()
    }

    private var favOrderRaw: String? = null; private var favOrderParsed: List<String> = emptyList()
    private fun favOrder(): List<String> {
        val raw = Store.prefs.getString("favOrder", "")!!
        if (raw != favOrderRaw) { favOrderRaw = raw; favOrderParsed = raw.split(",").filter { it.isNotEmpty() } }
        return favOrderParsed
    }
    /** [ids] is the order on screen; saved ids that are hidden right now (another language, signed out) are kept behind them. */
    fun saveFavOrder(ids: List<Long>) {
        val shown = ids.map { it.toString() }
        Store.prefs.edit().putString("favOrder", (shown + favOrder().filter { it !in shown }).joinToString(",")).apply()
        publishFavs()
    }

    private var namesRaw: String? = null; private var namesParsed = org.json.JSONObject()
    /** Names the viewer gave to favourites; shown everywhere in place of the channel's own name. */
    private fun names(): org.json.JSONObject {
        val raw = Store.prefs.getString("favNames", "{}")!!
        if (raw != namesRaw) { namesRaw = raw; namesParsed = try { org.json.JSONObject(raw) } catch (e: Exception) { org.json.JSONObject() } }
        return namesParsed
    }
    fun label(ch: Channel): String = if (ch.id !in favs) ch.name else names().optString(ch.id.toString()).ifEmpty { ch.name }
    /** A blank [name], or the channel's own, goes back to the original. */
    fun rename(ch: Channel, name: String) {
        val n = names(); val t = name.trim()
        if (t.isEmpty() || t == ch.name) n.remove(ch.id.toString()) else n.put(ch.id.toString(), t)
        Store.prefs.edit().putString("favNames", n.toString()).apply()
        publishFavs()
    }
    fun freeChannels() = Free.shown
    fun customChannels() = Custom.shown

    fun toggleFav(id: Long): Boolean {
        if (!favs.remove(id)) favs.add(id)
        else Store.prefs.edit().putString("favNames", names().apply { remove(id.toString()) }.toString())
            .putString("favOrder", favOrder().filter { it != id.toString() }.joinToString(",")).apply() // a removed favourite forgets its name and place
        Store.prefs.edit().putString("favs", favs.joinToString(",")).apply()
        // Toggled from the player (its own Activity, not this screen) is still toggled here -- without this,
        // nothing listening for Catalog.onChange ever found out, so a channel row's star stayed stale until
        // something unrelated happened to trigger a refresh.
        changed()
        return id in favs
    }

    fun favCount() = favs.size

    private var recentRaw: String? = null; private var recentParsed: List<Long> = emptyList()
    /** Most recently watched channel ids, newest first (UI convenience; playback logic doesn't use it). */
    private fun recentIds(): List<Long> {
        val raw = Store.prefs.getString("recent", "")!!
        if (raw != recentRaw) { recentRaw = raw; recentParsed = raw.split(",").mapNotNull { it.toLongOrNull() } }
        return recentParsed
    }
    fun pushRecent(id: Long) {
        val l = (listOf(id) + recentIds().filter { it != id }).take(12)
        Store.prefs.edit().putString("recent", l.joinToString(",")).apply()
    }
    fun recents(): List<Channel> = recentIds().mapNotNull { id ->
        if (id < 0) Free.shown.firstOrNull { it.id == id } ?: Custom.shown.firstOrNull { it.id == id } else all.firstOrNull { it.id == id && it.id in playable }
    }
    fun clearRecents() { Store.prefs.edit().remove("recent").apply() }

    /** Number shown for a channel: its position among the channels the plan includes. */
    fun numberOf(id: Long): Int {
        val pool = if (id >= 0) playableChannels() else if (Free.shown.any { it.id == id }) Free.shown else Custom.shown
        return pool.indexOfFirst { it.id == id } + 1
    }

    fun clearFavs() {
        favs.clear(); Store.prefs.edit().remove("favs").remove("favNames").remove("favOrder").apply()
        publishFavs()
    }

    fun reset() {
        gen++; all = emptyList(); playable.clear(); noPlan.clear(); scanning = false; scanned = 0; error = null
        Store.prefs.edit().remove("ok").remove("noPlan").remove("okAt").remove("chlist").apply()
    }

    /** The channel list as last downloaded, kept so the next launch can show it before the network answers. */
    private fun save(c: List<Channel>) {
        val a = org.json.JSONArray()
        c.forEach { a.put(org.json.JSONObject().put("i", it.id).put("n", it.name).put("o", it.order).put("l", it.lang).put("h", it.hd).put("g", it.logo).put("c", it.cat).put("p", it.premium)) }
        Store.prefs.edit().putString("chlist", a.toString()).apply()
    }

    private fun loadSaved(): List<Channel> = try {
        val a = org.json.JSONArray(Store.prefs.getString("chlist", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Channel(it.getLong("i"), it.getString("n"), it.getInt("o"), it.getInt("l"), it.getBoolean("h"), it.getString("g"), cat = it.getInt("c"), premium = it.getBoolean("p"))
        }
    } catch (e: Exception) { emptyList() }

    /** Shows the saved list at once (fast open, like the Jio TV app), then always re-fetches and re-tests every channel in the background. */
    fun start(force: Boolean) {
        if (favs.isEmpty()) favs.addAll(Store.prefs.getString("favs", "")!!.split(",").mapNotNull { it.toLongOrNull() })
        Free.load(force) { changed() }
        Free.loadLangs { changed() }
        Custom.load(force) { changed() }
        if (!Store.loggedIn) { changed(); return } // free-only mode: nothing to check against a Jio plan
        if (!force && (scanning || all.isNotEmpty())) { changed(); return }
        val g = ++gen
        scanning = true; error = null; scanned = 0; playable.clear(); noPlan.clear(); if (force) all = emptyList()
        // Show the last known list at once (favourites, Home, Guide) while the network refresh runs; a rescan replaces it.
        val saved = if (force) emptyList() else loadSaved()
        val savedOk = Store.prefs.getString("ok", "")!!.split(",").mapNotNull { it.toLongOrNull() }
        val savedNoPlan = Store.prefs.getString("noPlan", "")!!.split(",").mapNotNull { it.toLongOrNull() }
        val seeded = saved.isNotEmpty() && savedOk.isNotEmpty()
        if (seeded) { all = saved; playable.addAll(savedOk); noPlan.addAll(savedNoPlan) }
        changed()
        Thread {
            try {
                try { Api.beginSession() } catch (e: Exception) { RemoteLog.d("beginsession failed: $e") }
                val c = Api.channels()
                save(c)
                main.post { if (g == gen) { all = c; scan(c, g) } }
            } catch (e: Exception) {
                // Offline or Jio down: the saved list stays usable; only report an error when there is nothing to show.
                main.post { if (g == gen) { if (!seeded) error = "Channel list failed: ${e.message}"; scanning = false; changed() } }
            }
        }.start()
    }

    /** Favourites, recents and the chosen languages go first so what the user cares about shows up straight away. */
    private fun scan(all: List<Channel>, g: Int) {
        val first = favs + recentIds(); val langs = Store.langs
        val c = all.sortedBy { if (it.id in first) 0 else if (langs.isEmpty() || it.lang in langs) 1 else 2 }
        val pool = Executors.newFixedThreadPool(8)
        val found = HashSet<Long>()
        var done = 0
        val halted = java.util.concurrent.atomic.AtomicBoolean(false)
        // A dead session says nothing about the plan: stop, keep the saved results, and let the screens ask for a sign-in.
        fun halt() {
            if (halted.compareAndSet(false, true)) main.post {
                if (g != gen) return@post
                scanning = false
                playable.addAll(Store.prefs.getString("ok", "")!!.split(",").mapNotNull { it.toLongOrNull() })
                noPlan.addAll(Store.prefs.getString("noPlan", "")!!.split(",").mapNotNull { it.toLongOrNull() })
                changed()
            }
        }
        c.forEach { ch ->
            pool.execute {
                if (halted.get()) return@execute
                var reason: String? = null
                val ok = try { Api.streamUrl(ch, null); true } catch (e: Exception) {
                    if (Api.authFailed(e.message)) { halt(); return@execute }
                    // Most channels now only answer with a real programme id -- Jio's "no eligible plan" (code 3012) on the
                    // blank probe is no proof of actual ineligibility, confirmed live: it fires for entitled channels across
                    // every bouquet (Star, Sony, Colors, Discovery...) as long as programId is 0, and the retry below with
                    // the real current programme id succeeds for them. A genuinely unsubscribed channel still gets excluded,
                    // since Jio's entitlement check runs again on the retry too.
                    val again = try { Api.streamUrl(ch, Api.nowPlaying(ch.id)); true } catch (r: Exception) { if (Api.authFailed(r.message)) { halt(); return@execute }; reason = r.message; false }
                    if (!again) RemoteLog.d("not playable: ${ch.name} (${e.message?.take(60)})")
                    again
                }
                main.post {
                    if (g != gen || halted.get()) return@post
                    if (ok) { playable.add(ch.id); found.add(ch.id); noPlan.remove(ch.id) }
                    else if (Api.noEligiblePlan(reason)) noPlan.add(ch.id) else noPlan.remove(ch.id)
                    scanned++
                    if (++done == c.size) {
                        scanning = false
                        playable.retainAll(found) // drop channels the saved list had but the rescan refused
                        RemoteLog.d("scan done: ${playable.size} of ${this.all.size} playable, ${noPlan.size} no-plan")
                        Store.prefs.edit().putString("ok", playable.joinToString(",")).putString("noPlan", noPlan.joinToString(","))
                            .putLong("okAt", System.currentTimeMillis()).apply()
                    }
                    changed()
                }
            }
        }
        pool.shutdown()
    }
}
