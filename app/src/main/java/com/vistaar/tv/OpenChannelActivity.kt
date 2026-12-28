package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Opens one channel from a home screen card (vistaar://channel/<id>): waits for the channel list, then hands over to the player. */
class OpenChannelActivity : Activity() {
    private companion object { const val WAIT_MS = 10_000L }
    private val ui = Handler(Looper.getMainLooper())
    private val check: () -> Unit = { tryOpen() }
    private val giveUp = Runnable { Toast.makeText(this, "That channel isn’t available right now", Toast.LENGTH_LONG).show(); openApp() }
    private var id = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        id = intent.data?.lastPathSegment?.toLongOrNull() ?: return openApp()
        if (!Store.hasAccess || Store.disclaimerV < DisclaimerActivity.VERSION) return openApp()
        Catalog.listen(check)
        ui.postDelayed(giveUp, WAIT_MS)
        Catalog.start(false); tryOpen()
    }

    private fun tryOpen() {
        if (isFinishing || (Catalog.all + Free.shown + Custom.shown).none { it.id == id }) return
        val favs = Catalog.favourites().map { it.id }
        val play = Intent(this, PlayerActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP) // replaces a channel already playing
        startActivity(play.putExtra("ids", if (id in favs) favs.toLongArray() else longArrayOf(id)))
        finish()
    }

    private fun openApp() { startActivity(Intent(this, SplashActivity::class.java)); finish() }

    override fun onDestroy() { super.onDestroy(); Catalog.unlisten(check); ui.removeCallbacksAndMessages(null) }
}
