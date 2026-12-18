package com.vistaar.tv

/** My Playlist tab: the viewer's own M3U link, in the Free TV layout. */
class CustomTvActivity : FreeTvActivity() {
    override fun pool(): List<Channel> = Catalog.customChannels()
    override fun catOf(ch: Channel): String = Custom.catName(ch.lang)
    override fun catOrder(counts: Map<String, Int>): List<String> = Custom.cats.filter { it in counts }
    override val orderKey: String? = "custom"
    override val poolLabel get() = Custom.name
    override val poolNote = "A stream from your own custom playlist."
    override fun poolLoading() = Custom.loading
    override fun poolError() = Custom.error
    override fun emptyMessage() = if (Store.customPlaylistUrl.isEmpty()) "No playlist set. Add one in Settings → Custom Playlist M3U." else null
    override val showGuide = true
    override fun guideReady() = Custom.epgUrl.isNotEmpty()
}
