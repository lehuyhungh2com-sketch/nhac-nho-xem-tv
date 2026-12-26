package com.nhaccon.tv.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import com.nhaccon.tv.R
import com.nhaccon.tv.data.PrefsManager

class OverlayController(
    private val context: Context,
    private val prefs: PrefsManager,
    private val onUnlocked: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var reminderView: View? = null
    private var reminderTimer: CountDownTimer? = null

    private var redAlertView: View? = null
    private var redAlertTimer: CountDownTimer? = null

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun showReminder(
        message: String,
        usedMinutes: Int,
        limitMinutes: Int,
        scheduleText: String?
    ) {
        mainHandler.post {
            if (!canDrawOverlays()) return@post
            // Do not cover the full-screen red alert with a blue reminder
            if (redAlertView != null) return@post

            dismissReminderInternal()

            val inflater = LayoutInflater.from(context)
            val view = inflater.inflate(R.layout.overlay_reminder, null)

            view.findViewById<TextView>(R.id.tvOverlayMessage).text = message
            val progressBar = view.findViewById<ProgressBar>(R.id.progressOverlay)
            progressBar.max = limitMinutes.coerceAtLeast(1)
            progressBar.progress = usedMinutes.coerceIn(0, progressBar.max)

            view.findViewById<TextView>(R.id.tvOverlayUsage).text =
                "Đã xem: $usedMinutes / $limitMinutes phút"

            val tvSchedule = view.findViewById<TextView>(R.id.tvOverlaySchedule)
            if (!scheduleText.isNullOrBlank()) {
                tvSchedule.text = "Lịch học ngày mai: $scheduleText"
                tvSchedule.visibility = View.VISIBLE
            } else {
                tvSchedule.visibility = View.GONE
            }

            val tvCountdown = view.findViewById<TextView>(R.id.tvOverlayCountdown)

            val dm = context.resources.displayMetrics
            val screenWidth = dm.widthPixels
            val targetWidth = (screenWidth * 0.72f).toInt()
                .coerceAtLeast((520 * dm.density).toInt())
                .coerceAtMost((screenWidth * 0.90f).toInt())

            // Non-focusable, non-touch-modal so kids stay in YouTube/Netflix without losing focus
            val params = WindowManager.LayoutParams(
                targetWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (32 * dm.density).toInt()
            }

            try {
                windowManager.addView(view, params)
                reminderView = view
                reminderTimer = object : CountDownTimer(REMINDER_DURATION_MS, 1_000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        val secs = (millisUntilFinished / 1000L).coerceAtLeast(1L)
                        tvCountdown.text = "${secs}s"
                    }

                    override fun onFinish() {
                        dismissReminderInternal()
                    }
                }.start()
            } catch (_: Exception) {
                reminderView = null
            }
        }
    }

    fun showRedAlert(alertMessage: String? = null) {
        mainHandler.post {
            if (!canDrawOverlays()) return@post
            dismissReminderInternal()
            if (redAlertView != null) {
                if (!alertMessage.isNullOrBlank()) {
                    redAlertView?.findViewById<TextView>(R.id.tvRedAlertMessage)?.text = alertMessage
                }
                return@post
            }

            val inflater = LayoutInflater.from(context)
            val view = inflater.inflate(R.layout.overlay_red_alert, null)
            if (!alertMessage.isNullOrBlank()) {
                view.findViewById<TextView>(R.id.tvRedAlertMessage).text = alertMessage
            }

            val tvCountdown = view.findViewById<TextView>(R.id.tvRedAlertCountdown)
            val etPin = view.findViewById<EditText>(R.id.etUnlockPin)
            val btnUnlock = view.findViewById<Button>(R.id.btnUnlockAlert)
            val tvError = view.findViewById<TextView>(R.id.tvUnlockError)

            fun tryUnlock() {
                val input = etPin.text.toString().trim()
                if (input.length == 4 && prefs.verifyPin(input)) {
                    prefs.isLocked = false
                    dismissRedAlertInternal()
                    onUnlocked()
                } else {
                    tvError.text = "Mã PIN không đúng. Vui lòng thử lại!"
                    tvError.visibility = View.VISIBLE
                    etPin.text.clear()
                    etPin.requestFocus()
                }
            }

            etPin.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    if (s?.length == 4) {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                        imm?.hideSoftInputFromWindow(etPin.windowToken, 0)
                        btnUnlock.requestFocus()
                    }
                }
            })

            etPin.setOnEditorActionListener { _, actionId, event ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                    (event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)
                ) {
                    tryUnlock()
                    true
                } else {
                    false
                }
            }

            btnUnlock.setOnClickListener { tryUnlock() }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE
            ).apply {
                gravity = Gravity.CENTER
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }

            try {
                windowManager.addView(view, params)
                redAlertView = view
                etPin.requestFocus()

                redAlertTimer = object : CountDownTimer(ALERT_COUNTDOWN_MS, 1_000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        val secs = (millisUntilFinished / 1000L).coerceAtLeast(1L)
                        tvCountdown.text = "Tạm khóa TV: $secs giây"
                    }

                    override fun onFinish() {
                        tvCountdown.text = "Đã hết 60 giây. Cần nhập mã PIN bố mẹ để tiếp tục."
                    }
                }.start()
            } catch (_: Exception) {
                redAlertView = null
            }
        }
    }

    fun dismissRedAlert() {
        mainHandler.post {
            dismissRedAlertInternal()
        }
    }

    fun dismissAll() {
        mainHandler.post {
            dismissReminderInternal()
            dismissRedAlertInternal()
        }
    }

    private fun dismissReminderInternal() {
        reminderTimer?.cancel()
        reminderTimer = null
        reminderView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            reminderView = null
        }
    }

    private fun dismissRedAlertInternal() {
        redAlertTimer?.cancel()
        redAlertTimer = null
        redAlertView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            redAlertView = null
        }
    }

    companion object {
        const val REMINDER_DURATION_MS = 15_000L
        const val ALERT_COUNTDOWN_MS = 60_000L
    }
}
