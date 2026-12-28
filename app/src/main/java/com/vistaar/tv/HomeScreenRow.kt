package com.vistaar.tv

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.tv.TvContract
import android.media.tv.TvContract.PreviewPrograms
import android.net.Uri
import java.util.concurrent.Executors

/**
 * Favourites as a "Vistaar favourites" row on the Android TV home screen (Settings, Library; off until turned on).
 * Google TV's launcher accepts the row but never shows it: it has no per-app rows.
 * Each card opens [OpenChannelActivity]. [sync] is main-thread API; the provider is only touched on [worker].
 */
object HomeScreenRow {
    const val SCHEME = "vistaar"
    const val HOST = "channel"
    private const val MAX = 20
    private const val SYNCED = "homeRowSynced"
    private val worker = Executors.newSingleThreadExecutor()

    internal class Card(val id: Long, val title: String, val logo: String)

    /** Which cards to add and which provider rows to delete; cards already there are updated in place, so one the viewer
     *  removed from the home screen stays removed. [existing] is channel id to provider row id. */
    internal class Plan(val add: List<Long>, val update: Map<Long, Long>, val delete: List<Long>)
    internal fun plan(existing: List<Pair<Long?, Long>>, wanted: List<Long>): Plan {
        val keep = LinkedHashMap<Long, Long>(); val delete = ArrayList<Long>()
        existing.forEach { (id, row) -> if (id != null && id in wanted && id !in keep) keep[id] = row else delete.add(row) }
        return Plan(wanted.filter { it !in keep }, keep, delete)
    }

    internal fun signature(cards: List<Card>) = cards.joinToString("\n") { "${it.id}|${it.title}|${it.logo}" }

    fun supported(c: Context) = c.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /** Brings the home screen in line with [favourites]; does nothing when they are what was published last. */
    fun sync(favourites: List<Channel>) {
        val c = Store.appContext
        if (!Store.homeRow || !supported(c)) return
        val cards = favourites.take(MAX).map { Card(it.id, Catalog.label(it), it.logo) }
        val sig = signature(cards)
        if (Store.prefs.getString(SYNCED, null) == sig) return
        Store.prefs.edit().putString(SYNCED, sig).apply()
        worker.execute {
            try { publish(c, cards) } catch (e: Exception) {
                RemoteLog.d("home screen row failed: $e")
                Store.prefs.edit().remove(SYNCED).apply() // try again on the next change
            }
        }
    }

    /** Takes everything off the home screen again. */
    fun clear() {
        val c = Store.appContext
        Store.prefs.edit().remove(SYNCED).apply()
        if (!supported(c)) return
        worker.execute {
            try { channelId(c)?.let { c.contentResolver.delete(TvContract.buildChannelUri(it), null, null) }; CardArt.keepOnly(c, emptySet()) } // its cards go with it
            catch (e: Exception) { RemoteLog.d("home screen row not removed: $e") }
        }
    }

    private fun publish(c: Context, cards: List<Card>) {
        val r = c.contentResolver
        val channel = channelId(c) ?: createChannel(c)
        val existing = ArrayList<Pair<Long?, Long>>()
        r.query(TvContract.buildPreviewProgramsUriForChannel(channel), arrayOf(PreviewPrograms._ID, PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID), null, null, null)?.use {
            while (it.moveToNext()) existing.add(it.getString(1)?.toLongOrNull() to it.getLong(0))
        }
        val plan = plan(existing, cards.map { it.id })
        plan.delete.forEach { r.delete(TvContract.buildPreviewProgramUri(it), null, null) }
        cards.forEachIndexed { i, card ->
            val v = ContentValues().apply {
                put(PreviewPrograms.COLUMN_CHANNEL_ID, channel)
                put(PreviewPrograms.COLUMN_WEIGHT, cards.size - i) // heaviest first: keeps the favourites' order
                put(PreviewPrograms.COLUMN_TYPE, PreviewPrograms.TYPE_CHANNEL)
                put(PreviewPrograms.COLUMN_TITLE, card.title)
                put(PreviewPrograms.COLUMN_LIVE, 1)
                put(PreviewPrograms.COLUMN_POSTER_ART_URI, CardArt.make(c, card.id, card.title, card.logo).toString())
                put(PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, PreviewPrograms.ASPECT_RATIO_16_9)
                put(PreviewPrograms.COLUMN_INTENT_URI, openIntent(c, card.id).toUri(Intent.URI_INTENT_SCHEME))
                put(PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, card.id.toString())
            }
            val row = plan.update[card.id]
            if (row != null) r.update(TvContract.buildPreviewProgramUri(row), v, null, null) else r.insert(PreviewPrograms.CONTENT_URI, v)
        }
        CardArt.keepOnly(c, cards.map { CardArt.name(it.id, it.title, it.logo) }.toSet())
    }

    private fun openIntent(c: Context, id: Long) = Intent(Intent.ACTION_VIEW, Uri.parse("$SCHEME://$HOST/$id")).setClass(c, OpenChannelActivity::class.java)

    private fun channelId(c: Context): Long? =
        c.contentResolver.query(TvContract.Channels.CONTENT_URI, arrayOf(TvContract.Channels._ID, TvContract.Channels.COLUMN_TYPE), null, null, null)?.use {
            while (it.moveToNext()) if (it.getString(1) == TvContract.Channels.TYPE_PREVIEW) return it.getLong(0)
            null
        }

    private fun createChannel(c: Context): Long {
        val uri = c.contentResolver.insert(TvContract.Channels.CONTENT_URI, ContentValues().apply {
            put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW)
            put(TvContract.Channels.COLUMN_DISPLAY_NAME, "Vistaar favourites")
            put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, Intent(c, SplashActivity::class.java).toUri(Intent.URI_INTENT_SCHEME))
        }) ?: throw IllegalStateException("no channel created")
        val id = ContentUris.parseId(uri)
        c.contentResolver.openOutputStream(TvContract.buildChannelLogoUri(id))?.use { out ->
            val icon = c.packageManager.getApplicationIcon(c.packageName)
            Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).also { icon.setBounds(0, 0, 160, 160); icon.draw(Canvas(it)) }.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        TvContract.requestChannelBrowsable(c, id)
        return id
    }
}
