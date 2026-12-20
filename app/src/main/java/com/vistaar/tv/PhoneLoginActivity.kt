package com.vistaar.tv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Vistaar for Android phone: Sign in. Port of M2 -- mobile number, then the 6-digit code, same Api.sendOtp()/
 * verifyOtp() calls LoginActivity (TV) already uses; only the interface is new. Adds a Device-limit step the
 * mockup doesn't show (expireAllUsers()), since Jio really does cap concurrent devices and TV's LoginActivity
 * already has to handle it -- a phone sign-in would hit the same wall.
 */
class PhoneLoginActivity : Activity() {
    private enum class Step { PHONE, SENDING, OTP, VERIFYING, LIMIT, EXPIRING, DONE }
    private val ui = Handler(Looper.getMainLooper())
    private val adding get() = intent.getBooleanExtra("add", false)
    private var step = Step.PHONE
    private var phone = ""
    private var otp = ""
    private var error = ""
    private val amber = 0xFFF2B544.toInt()

    private lateinit var heading: TextView
    private lateinit var sub: TextView
    private lateinit var phoneBlock: View
    private lateinit var phoneField: EditText
    private lateinit var phoneHelp: TextView
    private lateinit var otpBlock: View
    private lateinit var otpBoxes: List<TextView>
    private lateinit var otpField: EditText
    private lateinit var otpHelp: TextView
    private lateinit var limitBlock: View
    private lateinit var limitMsg: TextView
    private lateinit var limitBtn: TextView
    private lateinit var doneBlock: View
    private lateinit var primary: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)
        if (!adding && (Store.loggedIn || Store.freeOnly)) { openHome(); return }

        heading = ptxt("", 24, N.TEXT, 600)
        sub = ptxt("", 14, N.MUTED).apply { setLineSpacing(0f, 1.2f) }

        phoneField = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE; background = null; setTextColor(N.TEXT); textSize = 17f
            hint = "98765 43210"; setHintTextColor(N.DIM)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val digits = s?.toString()?.filter { it.isDigit() }?.take(10) ?: ""
                    if (digits != phone) { phone = digits; error = ""; render() }
                }
            })
        }
        phoneHelp = ptxt("", 13, N.DIM)
        phoneBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ptxt("Mobile number", 13, N.TEXT2, 500))
            addView(LinearLayout(this@PhoneLoginActivity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(14), 0); background = rr(N.SURFACE, dp(16))
                addView(ptxt("+91", 17, N.TEXT, 600).apply { setPadding(dp(12), 0, dp(12), 0); gravity = Gravity.CENTER; background = rr(0xFF20242C.toInt(), dp(12)) }, LinearLayout.LayoutParams(-2, dp(46)))
                addView(phoneField, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
            }, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(8) })
            addView(phoneHelp, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        otpBoxes = (0 until 6).map { ptxt("", 22, N.TEXT, 600, mono = true).apply { gravity = Gravity.CENTER; background = rr(N.SURFACE, dp(14)) } }
        otpField = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; background = null; alpha = 0f
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val digits = s?.toString()?.filter { it.isDigit() }?.take(6) ?: ""
                    if (digits != otp) { otp = digits; error = ""; render() }
                }
            })
        }
        otpHelp = ptxt("", 13, N.DIM)
        val otpRow = FrameLayout(this).apply {
            addView(LinearLayout(this@PhoneLoginActivity).apply { otpBoxes.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, dp(56), 1f).apply { if (i > 0) marginStart = dp(8) }) } }, FrameLayout.LayoutParams(-1, -2))
            addView(otpField, FrameLayout.LayoutParams(-1, dp(56)))
        }
        otpBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(otpRow); addView(otpHelp, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        limitMsg = ptxt("", 14, N.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) }
        limitBtn = ptxt("Log out other devices and sign in", 15, N.INK, 600).apply {
            gravity = Gravity.CENTER; background = rr(N.TEXT, dp(16)); setOnClickListener { logOutOthers() }
        }
        val limitCancel = ptxt("Cancel", 15, N.TEXT, 500).apply {
            gravity = Gravity.CENTER; background = rr(0x14FFFFFF, dp(16)); setOnClickListener { cancelLimit() }
        }
        limitBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(picon(R.drawable.ic_warning, 44, amber), LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(ptxt("Device limit reached", 20, N.TEXT, 600), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(16) })
            addView(limitMsg, LinearLayout.LayoutParams(dp(280), -2).apply { topMargin = dp(8) })
            addView(limitBtn, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(24) })
            addView(limitCancel, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(10) })
        }

        val doneCheck = picon(R.drawable.ic_check, 44, N.ACCENT)
        val doneSub = ptxt("", 15, N.MUTED).apply { gravity = Gravity.CENTER }
        doneBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(FrameLayout(this@PhoneLoginActivity).apply { background = rr(0x295AA9FF, dp(44)); addView(doneCheck, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); layoutParams = LinearLayout.LayoutParams(dp(88), dp(88)) })
            addView(ptxt("You're signed in", 22, N.TEXT, 600), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18) })
            addView(doneSub.also { it.tag = "sub" }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        }

        primary = ptxt("", 16, N.DIM, 600).apply { gravity = Gravity.CENTER; background = rr(0x0FFFFFFF, dp(16)); setOnClickListener { if (step == Step.PHONE) sendOtp() else if (step == Step.OTP) verify() else if (step == Step.DONE) openHome() } }
        val footnote = ptxt("Standard SMS rates may apply. We never share your number.", 11, N.DIM).apply { gravity = Gravity.CENTER }

        val back = tapCircle(48, picon(R.drawable.ic_left, 20)).apply { setOnClickListener { @Suppress("DEPRECATION") onBackPressed() } }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(72), dp(24), dp(24))
            addView(back, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(-12); bottomMargin = dp(8) })
            addView(BrandMark(this@PhoneLoginActivity), LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(heading, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            addView(sub, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(24) })
            addView(phoneBlock, LinearLayout.LayoutParams(-1, -2))
            addView(otpBlock, LinearLayout.LayoutParams(-1, -2))
            addView(limitBlock, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
            addView(doneBlock, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(40) })
            addView(View(this@PhoneLoginActivity), LinearLayout.LayoutParams(0, 0, 1f))
            addView(primary, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(24) })
            addView(footnote, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        }
        setContentView(FrameLayout(this).apply { setBackgroundColor(N.BG); addView(card, FrameLayout.LayoutParams(-1, -1)) })
        render()
    }

    private fun fmt(p: String) = if (p.length > 5) p.take(5) + " " + p.drop(5) else p

    private fun sendOtp() {
        if (phone.length != 10) return
        if (phone[0] !in '6'..'9') { error = "Indian mobile numbers start with 6, 7, 8 or 9"; render(); return }
        step = Step.SENDING; error = ""; render()
        Thread {
            val err = try { Api.sendOtp(phone) } catch (e: Exception) { "Network error: ${e.message}" }
            runOnUiThread { if (err != null) { step = Step.PHONE; error = err.replace(Regex("\\s+"), " ").take(110) } else { step = Step.OTP; otp = "" }; render() }
        }.start()
    }

    private fun verify() {
        if (otp.length != 6) return
        step = Step.VERIFYING; error = ""; render()
        Thread {
            val err = try { Api.verifyOtp(phone, otp) } catch (e: Exception) { "Network error: ${e.message}" }
            runOnUiThread {
                if (err == Api.DEVICE_LIMIT) { step = Step.LIMIT; otp = "" }
                else if (err != null) { step = Step.OTP; error = err.replace(Regex("\\s+"), " ").take(110); otp = "" }
                else step = Step.DONE
                render()
            }
        }.start()
    }

    private fun logOutOthers() {
        step = Step.EXPIRING; error = ""; render()
        Thread {
            val err = try { Api.expireAllUsers() } catch (e: Exception) { "Network error: ${e.message}" }
            runOnUiThread { if (err != null) { error = err.take(110); step = Step.LIMIT } else step = Step.DONE; render() }
        }.start()
    }

    private fun cancelLimit() { step = Step.PHONE; otp = ""; error = ""; render() }

    private fun render() {
        val onPhone = step == Step.PHONE || step == Step.SENDING
        val onOtp = step == Step.OTP || step == Step.VERIFYING
        val onLimit = step == Step.LIMIT || step == Step.EXPIRING
        val busy = step == Step.SENDING || step == Step.VERIFYING
        heading.text = if (step == Step.DONE) "You're signed in" else if (onOtp) "Enter the code" else if (onLimit) "Too many devices" else "Sign in to Vistaar"
        sub.text = if (step == Step.DONE) "Your channels and favourites are synced with your TV and PC."
            else if (onOtp) "Sent to +91 " + fmt(phone) + ". Check your messages."
            else if (onLimit) "Your Jio account is already signed in on the maximum number of devices."
            else "Use the mobile number linked to your subscription."

        phoneBlock.visibility = if (onPhone) View.VISIBLE else View.GONE
        phoneHelp.text = if (error.isNotEmpty() && onPhone) error else if (phone.length == 10) "Looks good" else (10 - phone.length).toString() + " digits to go"
        phoneHelp.setTextColor(if (error.isNotEmpty() && onPhone) amber else N.DIM)

        otpBlock.visibility = if (onOtp) View.VISIBLE else View.GONE
        otpBoxes.forEachIndexed { i, b ->
            b.text = otp.getOrNull(i)?.toString() ?: ""
            b.background = rr(N.SURFACE, dp(14), if (error.isNotEmpty()) amber else if (i == otp.length) N.ACCENT else 0, dp(2))
        }
        otpHelp.text = if (error.isNotEmpty()) error else "Didn't get it? Check the number above."
        otpHelp.setTextColor(if (error.isNotEmpty()) amber else N.DIM)

        limitBlock.visibility = if (onLimit) View.VISIBLE else View.GONE
        limitMsg.text = if (error.isNotEmpty()) error else "Log out the other devices to sign in here. Your plan and favourites are not affected."
        limitBtn.text = if (step == Step.EXPIRING) "Logging out\u2026" else "Log out other devices and sign in"

        doneBlock.visibility = if (step == Step.DONE) View.VISIBLE else View.GONE
        (doneBlock as LinearLayout).findViewWithTag<TextView>("sub")?.text = "+91 " + fmt(phone) + " \u00b7 this phone stays signed in"

        val ready = !busy && (if (onPhone) phone.length == 10 else if (onOtp) otp.length == 6 else step == Step.DONE)
        primary.visibility = if (onLimit) View.GONE else View.VISIBLE
        primary.text = when (step) { Step.SENDING -> "Sending code\u2026"; Step.VERIFYING -> "Verifying\u2026"; Step.DONE -> "Start watching"; else -> if (onPhone) "Send OTP" else "Log in" }
        primary.background = rr(if (ready) N.TEXT else 0x0FFFFFFF, dp(16))
        primary.setTextColor(if (ready) N.INK else N.DIM)
        primary.isClickable = ready
    }

    override fun onDestroy() { super.onDestroy(); ui.removeCallbacksAndMessages(null) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step == Step.EXPIRING) return
        if (step == Step.LIMIT) cancelLimit() else if (step == Step.OTP) { step = Step.PHONE; otp = ""; error = ""; render() } else { @Suppress("DEPRECATION") super.onBackPressed() }
    }

    private fun openHome() {
        if (Store.loggedIn) { Store.freeOnly = false; Catalog.reset() }
        startActivity(Intent(this, PhoneHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish()
    }
}
