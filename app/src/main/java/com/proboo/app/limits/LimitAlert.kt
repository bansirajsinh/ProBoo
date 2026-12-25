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
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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
    private var banner: Banner? = null
    private val hide = Runnable { dismiss() }
    private val Int.dp get() = (this * service.resources.displayMetrics.density).toInt()

    private class Banner(context: Context) : LinearLayout(context) {
        override fun getAccessibilityClassName(): CharSequence = Banner::class.java.name
    }

    fun owns(name: CharSequence?) = banner != null &&
        (name?.toString() == Banner::class.java.name || name?.startsWith("android.") == true)

    fun dismiss() {
        handler.removeCallbacks(hide)
        val old = banner ?: return
        banner = null
        runCatching { windows.removeViewImmediate(old) }
    }

    fun show(title: String, message: String, blocked: Boolean = false, wallet: Boolean = false) {
        dismiss()
        val dark = service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val tint = Color.parseColor(if (dark) "#A8F078" else "#176B50")
        val paper = Color.parseColor(if (dark) "#141C22" else "#FFFFFF")
        val ink = Color.parseColor(if (dark) "#F5F7FA" else "#14251F")
        val frame = Banner(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18.dp, 14.dp, 18.dp, if (blocked) 4.dp else 14.dp)
            elevation = 12.dp.toFloat()
            background = GradientDrawable().apply {
                cornerRadius = 24.dp.toFloat()
                setColor(paper)
                setStroke(1.dp, (tint and 0xffffff) or 0x55000000)
            }
        }
        fun line(label: String, size: Float, color: Int, bold: Boolean) {
            frame.addView(TextView(service).apply {
                text = label
                textSize = size
                setTextColor(color)
                if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
        }
        line("ProBoo", 12f, tint, true)
        line(title.take(48), 19f, ink, true)
        line(message, 14f, ink, false)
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
        val params = WindowManager.LayoutParams(
            minOf(service.resources.displayMetrics.widthPixels - 32.dp, 420.dp).coerceAtLeast(1),
            WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 24.dp
        }
        banner = frame
        runCatching { windows.addView(frame, params) }
            .onSuccess { handler.postDelayed(hide, if (blocked) 5_000 else 2_800) }
            .onFailure {
                banner = null
                Toast.makeText(service, "ProBoo • $message", Toast.LENGTH_SHORT).show()
            }
    }
}
