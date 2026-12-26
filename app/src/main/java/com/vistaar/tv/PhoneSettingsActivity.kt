package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Vistaar for Android phone: Settings. No mockup board for this one (the design canvas never drew it) --
 * a flat, phone-styled list of the same rows the TV app's SettingsActivity groups under Account/About, since
 * those are the two categories that matter without Library's TV-only row set (channel scan, Home category order,
 * custom playlists) also being ported. */
class PhoneSettingsActivity : Activity() {
    private lateinit var rows: LinearLayout
    private var updateState = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(40)) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(12), dp(20), dp(16))
            addView(tapCircle(44, picon(R.drawable.ic_left, 20)).apply { setOnClickListener { finishPhone() } })
            addView(ptxt("Settings", 24, N.TEXT, 600), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(N.BG)
            addView(LinearLayout(this@PhoneSettingsActivity).apply { orientation = LinearLayout.VERTICAL; addView(header); addView(ScrollView(this@PhoneSettingsActivity).apply { addView(rows) }) }, FrameLayout.LayoutParams(-1, -1))
        })
        render()
    }

    private fun sectionLabel(text: String) = ptxt(text.uppercase(), 12, N.DIM, 600).apply { letterSpacing = 0.06f }

    private fun row(label: String, desc: String = "", value: String = "", destructive: Boolean = false, act: (() -> Unit)? = null): View =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(64); setPadding(dp(16), dp(12), dp(16), dp(12)); background = rr(N.SURFACE, dp(14))
            isClickable = act != null; if (act != null) setOnClickListener { act() }
            addView(LinearLayout(this@PhoneSettingsActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(ptxt(label, 15, if (destructive) 0xFFFF6B6B.toInt() else N.TEXT, 500))
                if (desc.isNotEmpty()) addView(ptxt(desc, 12, N.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (value.isNotEmpty()) addView(ptxt(value, 13, N.MUTED).apply { maxLines = 1 }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
            if (act != null && value.isEmpty()) addView(picon(R.drawable.ic_right, 16, N.DIM), LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(12) })
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }

    private fun toggleRow(label: String, desc: String, on: Boolean, flip: () -> Unit): View {
        val sw = Switch(this).apply { isChecked = on; setOnCheckedChangeListener { _, _ -> flip(); render() } }
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(64); setPadding(dp(16), dp(12), dp(16), dp(12)); background = rr(N.SURFACE, dp(14))
            addView(LinearLayout(this@PhoneSettingsActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(ptxt(label, 15, N.TEXT, 500)); addView(ptxt(desc, 12, N.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(sw)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
    }

    private fun openLink(url: String) = try { startActivity(Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { Toast.makeText(this, "No browser found", Toast.LENGTH_SHORT).show() }

    private fun checkUpdate() {
        updateState = "Checking\u2026"; render()
        Updater.check(this, os = "android-phone") { r, e ->
            updateState = if (e != null) "Couldn't check" else if (r == null) "You're up to date" else "Version ${r.version} available"
            render()
            // The TV's Updater.show() renders a TV-styled dialog; safer on a phone to just open the APK's own
            // download URL and let the user's own browser/download manager handle it.
            if (r != null) { if (r.apk.isNotEmpty()) openLink(r.apk) else Toast.makeText(this, "This release has no download URL set.", Toast.LENGTH_LONG).show() }
        }
    }

    private fun signOut() {
        Thread {
            Api.logoutRemote()
            runOnUiThread {
                Store.clear(); Store.freeOnly = true; Catalog.reset()
                goPhone(Intent(this, PhoneAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
            }
        }.start()
    }

    private fun render() {
        val jio = Store.loggedIn
        val info = try { packageManager.getPackageInfo(packageName, 0) } catch (e: Exception) { null }
        rows.removeAllViews()
        rows.addView(sectionLabel("Account"), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(8) })
        rows.addView(if (jio) row("Sign out", "Frees this device on your Jio account", destructive = true) { signOut() }
            else row("Sign in to Jio", "Add your Jio channels, guide and HD") { goPhone(Intent(this, PhoneLoginActivity::class.java).putExtra("add", true)) })
        rows.addView(View(this), LinearLayout.LayoutParams(-2, dp(16)))

        rows.addView(sectionLabel("About"), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(8) })
        rows.addView(toggleRow("Debug mode", "Turn on only if asked, while reporting an issue", Store.debugMode) { Store.debugMode = !Store.debugMode })
        rows.addView(row("App version", value = info?.let { "${it.versionName} (${it.versionCode})" } ?: ""))
        rows.addView(row("Check for updates", "Looks for a newer Vistaar", updateState) { checkUpdate() })
        rows.addView(row("Disclaimer", "What Vistaar is and is not") { goPhone(Intent(this, DisclaimerActivity::class.java).putExtra("view", true)) })
        rows.addView(row("GitHub", "Source code and releases", "fortysev-en/vistaar") { openLink("https://github.com/fortysev-en/vistaar") })
        rows.addView(row("Documentation", "Guides and how it works", "fortyseven.dev/projects/vistaar") { openLink("https://fortyseven.dev/projects/vistaar") })
        rows.addView(row("Device", value = "${Build.MANUFACTURER} ${Build.MODEL}"))
        rows.addView(row("Device ID", "Share this if you report an issue -- it stays the same for this phone", Store.supportCode))
        if (jio) {
            rows.addView(row("Channels on your plan", value = "${Catalog.playableChannels().size} of ${Catalog.all.size}"))
        }
    }

    override fun onResume() { super.onResume(); render() }
}
