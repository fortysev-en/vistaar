package com.vistaar.tv

/** HD tab: every HD channel, from your Jio plan, the free playlist and My Playlist, in the Free TV layout. */
class HdTvActivity : FreeTvActivity() {
    override val hdOnly = true
    override fun pool() = Catalog.playableChannels().filter { it.hd } + Catalog.freeChannels().filter { it.hd } + Custom.channels.filter { it.hd }
    // Free and Custom channels both have a non-empty url, so Jio is told apart by that but Free/Custom need an id check.
    override fun catOf(ch: Channel) = when { ch.url.isEmpty() -> "Jio TV"; Custom.channels.any { it.id == ch.id } -> Custom.name; else -> "Free TV" }
    override fun poolLabelFor(ch: Channel) = catOf(ch)
    override val orderKey: String? = null
    override fun catOrder(counts: Map<String, Int>) = listOf("Jio TV", "Free TV", Custom.name).filter { it in counts }
}
