package com.proboo.app.limits

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.view.WindowInsets
import android.widget.ImageView
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ScrollView
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import com.proboo.app.data.ToneSettings
import com.proboo.app.tasks.callAudioActive
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.proboo.app.MainActivity

/** Non-modal and short-lived. Controls are offered only after leaving the restricted app. */
internal class LimitAlert(private val service: LimitService) {
    private val handler = Handler(Looper.getMainLooper())
    private val windows get() = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var banner: android.view.View? = null
    private var tone: Ringtone? = null
    private var lastSound = -30_000L
    private val stopSound = Runnable {
        runCatching { tone?.stop() }
        tone = null
    }
    private var expandOnHome: (() -> Unit)? = null
    fun onHome() { expandOnHome?.invoke() }
    var blocked = false
        private set
    private val hide = Runnable { dismiss() }
    private val Int.dp get() = (this * service.resources.displayMetrics.density).toInt()

    private class Banner(context: Context) : LinearLayout(context) {
        override fun getAccessibilityClassName(): CharSequence = Banner::class.java.name
    }

    fun dismiss() {
        expandOnHome = null
        handler.removeCallbacks(stopSound)
        stopSound.run()
        blocked = false
        handler.removeCallbacks(hide)
        val old = banner ?: return
        banner = null
        runCatching { windows.removeViewImmediate(old) }
    }

    private fun chime() {
        if (!ToneSettings.limitSound(service) || service.callAudioActive() ||
            service.getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            SystemClock.elapsedRealtime() - lastSound < 30_000L) return
        lastSound = SystemClock.elapsedRealtime()
        runCatching {
            val uri = ToneSettings.uri(service).takeIf { it.startsWith("content:") }?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            tone = RingtoneManager.getRingtone(service, uri)
            tone?.isLooping = false
            tone?.play()
            handler.postDelayed(stopSound, 3000)
        }
    }

    fun show(title: String, message: String, blocked: Boolean = false, wallet: Boolean = false,
             expanded: Boolean = false) {
        dismiss()
        this.blocked = blocked
        if (blocked && !expanded) expandOnHome = { show(title, message, true, wallet, true) }
        val dark = expanded || service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val tint = Color.parseColor(if (dark) "#A8F078" else "#176B50")
        val ink = Color.parseColor(if (dark) "#F5F7FA" else "#14251F")
        val glass = if (dark) intArrayOf(Color.parseColor("#F52D403A"), Color.parseColor("#F2162029"))
            else intArrayOf(Color.parseColor("#F5EEFAF6"), Color.parseColor("#F8FFFFFF"))
        val frame = Banner(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp, 14.dp, 18.dp, if (blocked) 5.dp else 16.dp)
            elevation = 14.dp.toFloat()
            clipToOutline = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, glass).apply {
                cornerRadius = 24.dp.toFloat()
                setStroke(1.dp, (tint and 0xffffff) or 0x75000000)
            }
        }
        val header = LinearLayout(service).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 6.dp)
            addView(ImageView(service).apply { setImageResource(com.proboo.app.R.drawable.mark) },
                LinearLayout.LayoutParams(24.dp, 24.dp))
            addView(TextView(service).apply {
                text = if (blocked) "PROBOO   /   LIMIT" else "PROBOO"
                letterSpacing = .12f
                textSize = 11f
                setPadding(8.dp, 0, 0, 0)
                setTextColor(tint)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
        }
        frame.addView(header)
        fun line(label: String, size: Float, color: Int, bold: Boolean) {
            frame.addView(TextView(service).apply {
                text = label
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
        }
        if (expanded) line("Limit reached", 32f, ink, true)
        line(title.take(48), if (expanded) 23f else 19f, if (expanded) tint else ink, true)
        line(message, if (expanded) 17f else 14f, ink, false)
        if (expanded) {
            frame.setPadding(24.dp, 28.dp, 24.dp, 20.dp)
            line(" ", 12f, ink, false)
            line("Take a breath. What deserves your next five minutes?", 16f, ink, false)
            frame.addView(Button(service).apply {
                text = "Dismiss and stay on Home"
                isAllCaps = false
                setTextColor(Color.parseColor("#10281F"))
                minHeight = 52.dp
                background = GradientDrawable().apply {
                    cornerRadius = 28.dp.toFloat()
                    setColor(tint)
                }
                setOnClickListener { dismiss() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 22.dp })
        }
        if (blocked) {
            val row = LinearLayout(service)
            fun button(label: String, route: String?) {
                row.addView(Button(service, null, android.R.attr.borderlessButtonStyle).apply {
                    text = label
                    textSize = 13f
                    isAllCaps = false
                    setPadding(0, 0, 0, 0)
                    setTextColor(tint)
                    minHeight = 48.dp
                    setOnClickListener {
                        dismiss()
                        if (route == null) service.performGlobalAction(
                            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                        else runCatching {
                            service.startActivity(Intent(service, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra("route", route)
                            })
                        }.onFailure {
                            Toast.makeText(service, "Open ProBoo to continue.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            button("Home", null)
            button("Focus", "focus")
            if (wallet) button("Rewards", "wallet") else button("Progress", "analytics")
            frame.addView(row)
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if (blocked) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        val width = minOf(service.resources.displayMetrics.widthPixels - 32.dp, 420.dp).coerceAtLeast(1)
        val view = if (!expanded) frame else ScrollView(service).apply {
            isFillViewport = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#F0186159"), Color.parseColor("#F40A1422"), Color.parseColor("#EF48366E")))
            val holder = LinearLayout(service).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, 20.dp, 0, 20.dp)
                setOnClickListener { dismiss() }
                addView(frame, LinearLayout.LayoutParams(width, WRAP_CONTENT))
            }
            addView(holder, MATCH_PARENT, WRAP_CONTENT)
        }
        val params = WindowManager.LayoutParams(
            if (expanded) MATCH_PARENT else width,
            if (expanded) MATCH_PARENT else WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = if (expanded) 0 else 12.dp
            if (Build.VERSION.SDK_INT >= 30) {
                setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            }
        }
        banner = view
        runCatching { windows.addView(view, params) }
            .onSuccess {
                LimitService.issue.value = null
                if (expanded) chime()
                handler.postDelayed(hide, if (expanded) 12_000 else if (blocked) 6_000 else 3_800)
            }
            .onFailure {
                expandOnHome = null
                banner = null
                this.blocked = false
                LimitService.issue.value = "Android declined an alert. Reconnect Accessibility and tap Test alert."
                Toast.makeText(service, "ProBoo • $title · $message", Toast.LENGTH_SHORT).show()
            }
    }
}
