package com.vistaar.tv

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.FileNotFoundException

/**
 * 16:9 pictures for the home screen cards ([HomeScreenRow]). Launchers crop a picture to fill its card, which cuts most
 * channel logos, so each logo is drawn whole on a card of our own. Read-only, and exported because the launcher loads it.
 */
class CardArt : ContentProvider() {
    companion object {
        private const val W = 480; private const val H = 270
        private val NAME = Regex("[0-9a-f]+\\.png")
        private fun dir(c: Context) = File(c.filesDir, "cards")
        internal fun validName(s: String?) = s != null && NAME.matches(s)
        /** A new logo or title gets a new name, so launchers don't keep showing the picture they cached. */
        internal fun name(id: Long, title: String, logo: String) = "%016x%08x.png".format(id, "$title|$logo".hashCode())

        /** Draws the card unless it is already there. Blocking (may download the logo). */
        fun make(c: Context, id: Long, title: String, logo: String): Uri {
            val name = name(id, title, logo); val f = File(dir(c), name)
            if (!f.exists()) {
                val art = Images.fetch(logo)
                f.parentFile?.mkdirs()
                val tmp = File(f.path + ".tmp")
                tmp.outputStream().use { draw(title, art).compress(Bitmap.CompressFormat.PNG, 100, it) }
                tmp.renameTo(f)
            }
            return Uri.parse("content://${c.packageName}.cards/$name")
        }

        fun keepOnly(c: Context, names: Set<String>) { dir(c).listFiles()?.forEach { if (it.name !in names) it.delete() } }

        private fun draw(title: String, logo: Bitmap?): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { b ->
            val canvas = Canvas(b); canvas.drawColor(N.SURFACE)
            if (logo != null) {
                val k = minOf(W * 0.76f / logo.width, H * 0.76f / logo.height)
                val w = logo.width * k; val h = logo.height * k
                canvas.drawBitmap(logo, null, RectF((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = N.TEXT; textSize = 44f; textAlign = Paint.Align.CENTER }
                canvas.drawText(TextUtils.ellipsize(title, p, W * 0.86f, TextUtils.TruncateAt.END).toString(), W / 2f, H / 2f + 15, p)
            }
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment
        if (mode != "r" || !validName(name)) throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(File(dir(context!!), name!!), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun insert(uri: Uri, v: ContentValues?) = null
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
}
