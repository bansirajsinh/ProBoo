package com.proboo.app.limits

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import com.proboo.app.ui.DropletBackdrop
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** A denial has exactly one presentation. The launcher callback is diagnostic only. */
internal enum class LimitNotice(val fullScreen: Boolean, val lifetime: Long) {
    VISIT(false, 3_800L), BLOCK(true, 12_000L), PREVIEW(true, 12_000L)
}

/** Short-lived and dismissible. A newer window, lock or unbind cancels pending display work. */
internal class LimitAlert(private val service: LimitService, private val scope: CoroutineScope) {
    private val handler = Handler(Looper.getMainLooper())
    private val windows get() = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var banner: android.view.View? = null
    private var sound: Job? = null
    private var lastSound = -30_000L
    private var retry: Runnable? = null
    var blocked = false
        private set
    private val hide = Runnable { dismiss() }
    private val Int.dp get() = (this * service.resources.displayMetrics.density).toInt()

    private val displayFont by lazy {
        runCatching { Typeface.create(service.resources.getFont(com.proboo.app.R.font.manrope), 800, false) }
            .getOrDefault(Typeface.DEFAULT_BOLD)
    }

    private class Banner(context: Context) : LinearLayout(context) {
        override fun getAccessibilityClassName(): CharSequence = Banner::class.java.name
    }

    fun dismiss() {
        retry?.let(handler::removeCallbacks)
        retry = null
        sound?.cancel()
        sound = null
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
        sound = scope.launch(Dispatchers.IO) {
            val tone = runCatching {
                val uri = ToneSettings.uri(service).takeIf { it.startsWith("content:") }?.let(Uri::parse)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                RingtoneManager.getRingtone(service, uri)
            }.getOrNull() ?: return@launch
            try {
                ensureActive()
                runCatching { tone.isLooping = false; tone.play() }
                delay(3_000)
            } finally {
                runCatching { tone.stop() }
            }
        }
    }

    fun show(title: String, message: String) = render(LimitNotice.VISIT, title, message)

    fun preview() = render(LimitNotice.PREVIEW, "Test alert",
        "This is how a blocked visit looks. Your limits and opening counts are unchanged.")

    fun showBlock(title: String, message: String, wallet: Boolean) =
        render(LimitNotice.BLOCK, title, message, wallet)

    private fun render(kind: LimitNotice, title: String, message: String, wallet: Boolean = false) {
        dismiss()
        val expanded = kind.fullScreen
        blocked = kind == LimitNotice.BLOCK
        val tint = Color.parseColor("#A8F078")
        val ink = Color.parseColor("#F5F7FA")
        val glass = when {
            expanded -> intArrayOf(0x73608194.toInt(), 0x8A030C1B.toInt(), 0x6D352765.toInt())
            else -> intArrayOf(0xEC173640.toInt(), 0xF3080D20.toInt())
        }
        val frame = Banner(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp, 14.dp, 18.dp, if (blocked) 5.dp else 16.dp)
            elevation = 14.dp.toFloat()
            clipToOutline = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, glass).apply {
                cornerRadius = (if (expanded) 34 else 24).dp.toFloat()
                setStroke(1.dp.coerceAtLeast(1), if (expanded) 0x91D6FAFF.toInt() else (tint and 0xffffff) or 0x75000000)
            }
        }
        val header = LinearLayout(service).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 6.dp)
            addView(ImageView(service).apply { setImageResource(com.proboo.app.R.drawable.mark) },
                LinearLayout.LayoutParams(24.dp, 24.dp))
            addView(TextView(service).apply {
                text = if (expanded) "PROBOO   ·   APP LIMITS" else "PROBOO"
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
                if (bold) typeface = displayFont
                if (bold && expanded) letterSpacing = -.018f
                if (!bold) setLineSpacing(2.dp.toFloat(), 1f)
            })
        }
        if (expanded) line(if (blocked) "Limit reached" else "Alert preview", 32f, ink, true)
        line(title.take(48), if (expanded) 23f else 19f, if (expanded) tint else ink, true)
        line(message, if (expanded) 17f else 14f, ink, false)
        if (expanded) {
            frame.setPadding(24.dp, 28.dp, 24.dp, 20.dp)
            frame.addView(android.view.View(service), LinearLayout.LayoutParams(MATCH_PARENT, 14.dp))
            line("Take a breath. What deserves your next five minutes?", 16f, ink, false)
            frame.addView(Button(service).apply {
                text = if (blocked) "Dismiss" else "Back to App limits"
                isAllCaps = false
                setTextColor(Color.parseColor("#10281F"))
                minHeight = 52.dp
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFFE0FFC4.toInt(), tint, 0xFF6BDDB5.toInt())).apply {
                    cornerRadius = 28.dp.toFloat()
                    setStroke(1.dp.coerceAtLeast(1), 0xAAFFFFFF.toInt())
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
                    setTextColor(ink)
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        intArrayOf(0x35FFFFFF, 0x141C293D)).apply {
                        cornerRadius = 26.dp.toFloat()
                        setStroke(1.dp.coerceAtLeast(1), 0x60D6F2FF)
                    }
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
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    setMargins(2.dp, 12.dp, 2.dp, 0)
                })
            }
            button("Home", null)
            button("Focus", "focus")
            if (wallet) button("Rewards", "wallet") else button("Progress", "analytics")
            frame.addView(row)
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            (if (expanded) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        val width = minOf(service.resources.displayMetrics.widthPixels - 32.dp, 420.dp).coerceAtLeast(1)
        val view = if (!expanded) frame else ScrollView(service).apply {
            isFillViewport = true
            val display = service.resources.displayMetrics
            background = BitmapDrawable(resources, DropletBackdrop.render(display.widthPixels, display.heightPixels))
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
        fun attach(first: Boolean) {
            if (banner !== view) return
            if (!service.canPresentAlert()) {
                dismiss()
                return
            }
            if (runCatching { windows.addView(view, params) }.isSuccess) {
                if (LimitService.issue.value == DISPLAY_ERROR) LimitService.issue.value = null
                handler.postDelayed(hide, kind.lifetime)
                if (blocked) runCatching { chime() }
            } else if (first && expanded && view.parent == null) {
                // A launcher animation can briefly reject a new window. Retry the
                // same full screen once, only while it is still the current alert.
                retry = Runnable { retry = null; attach(false) }.also { handler.postDelayed(it, 300L) }
            } else {
                banner = null
                blocked = false
                LimitService.issue.value = DISPLAY_ERROR
            }
        }
        attach(true)
    }

    private companion object {
        const val DISPLAY_ERROR = "Android could not display the alert. Open App limits and try Test alert."
    }
}
