package com.nhaccon.tv.ui

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nhaccon.tv.R
import com.nhaccon.tv.data.PrefsManager
import com.nhaccon.tv.databinding.ActivityMainBinding
import com.nhaccon.tv.server.LocalServer
import com.nhaccon.tv.service.MonitorService
import com.nhaccon.tv.util.NetworkUtils
import com.nhaccon.tv.util.UsageStatsHelper
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private var pinDialog: Dialog? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        MonitorService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)

        setupButtons()
        requestNotificationPermissionAndStartService()
        observeMonitorState()

        if (!prefs.hasPin()) {
            showMandatoryPinSetupDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        updateNetworkInfo()
        updatePermissionButtons()
    }

    private fun requestNotificationPermissionAndStartService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            MonitorService.start(this)
        }
    }

    private fun setupButtons() {
        binding.btnRefreshCode.setOnClickListener {
            MonitorService.start(this, MonitorService.ACTION_REFRESH_PAIR)
        }

        binding.btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        binding.btnGrantUsage.setOnClickListener {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            startActivity(intent)
        }

        binding.btnRefreshCode.requestFocus()
    }

    private fun observeMonitorState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                MonitorService.snapshot.collect { state ->
                    binding.tvUsedMinutes.text = state.usedMinutes.toString()
                    binding.tvLimitMinutes.text = formatLimitText(state.limitMinutes)
                    binding.progressUsage.max = state.limitMinutes.coerceAtLeast(1)
                    binding.progressUsage.progress = state.usedMinutes.coerceIn(0, binding.progressUsage.max)
                    binding.tvRemainingInfo.text = if (state.isLocked) {
                        "TV đang bị khóa (Cảnh báo đỏ)"
                    } else {
                        "Còn lại: ${state.remainingMinutes} phút"
                    }
                    binding.tvCurrentApp.text = "Ứng dụng: ${state.currentApp}"
                    binding.tvSchedule.text = state.scheduleText.ifBlank {
                        getString(R.string.default_schedule)
                    }

                    binding.tvPairCode.text = state.pairCode
                    val min = state.pairRemainingSeconds / 60L
                    val sec = state.pairRemainingSeconds % 60L
                    binding.tvPairCountdown.text =
                        String.format(Locale.US, "Hết hạn sau: %02d:%02d", min, sec)

                    val bedtimeText = if (state.bedtimeEnabled) {
                        "Giờ ngủ: ${state.bedtimeStart}–${state.bedtimeEnd}"
                    } else {
                        "Giờ ngủ: Tắt"
                    }
                    val timerText = if (state.timerRemainingSeconds > 0L) {
                        val tm = state.timerRemainingSeconds / 60L
                        val ts = state.timerRemainingSeconds % 60L
                        String.format(Locale.US, " • Hẹn tắt: %02d:%02d", tm, ts)
                    } else {
                        ""
                    }
                    binding.tvRulesSummary.text =
                        "Nhắc mỗi ${state.reminderIntervalMinutes} phút • $bedtimeText$timerText"
                }
            }
        }
    }

    private fun updateNetworkInfo() {
        val net = NetworkUtils.getLocalIpv4()
        binding.tvIpAddress.text = "${net.ipAddress}:${LocalServer.DEFAULT_PORT}"
        binding.tvNetworkType.text = "Kết nối: ${net.interfaceLabel}"
    }

    private fun updatePermissionButtons() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasUsage = UsageStatsHelper.hasUsageStatsPermission(this)

        binding.btnGrantOverlay.text = if (hasOverlay) {
            "✓ Overlay: ${getString(R.string.status_granted)}"
        } else {
            "${getString(R.string.btn_grant_overlay)} (${getString(R.string.status_missing)})"
        }

        binding.btnGrantUsage.text = if (hasUsage) {
            "✓ Usage Stats: ${getString(R.string.status_granted)}"
        } else {
            "${getString(R.string.btn_grant_usage)} (${getString(R.string.status_missing)})"
        }
    }

    private fun showMandatoryPinSetupDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_pin_setup)
        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val etNewPin = dialog.findViewById<EditText>(R.id.etNewPin)
        val etConfirmPin = dialog.findViewById<EditText>(R.id.etConfirmPin)
        val tvError = dialog.findViewById<TextView>(R.id.tvPinError)
        val btnSave = dialog.findViewById<Button>(R.id.btnSavePin)

        btnSave.setOnClickListener {
            val pin1 = etNewPin.text.toString().trim()
            val pin2 = etConfirmPin.text.toString().trim()
            when {
                pin1.length != 4 || !pin1.all { it.isDigit() } -> {
                    tvError.text = "Mã PIN phải gồm đúng 4 chữ số."
                    tvError.visibility = View.VISIBLE
                }
                pin1 != pin2 -> {
                    tvError.text = "Hai lần nhập mã PIN chưa trùng khớp."
                    tvError.visibility = View.VISIBLE
                }
                else -> {
                    prefs.setPin(pin1)
                    dialog.dismiss()
                    binding.btnRefreshCode.requestFocus()
                }
            }
        }

        pinDialog = dialog
        dialog.show()
        etNewPin.requestFocus()
    }

    private fun formatLimitText(limitMinutes: Int): String {
        val h = limitMinutes / 60
        val m = limitMinutes % 60
        val label = when {
            h == 0 -> "$m phút"
            m == 0 -> "$h giờ"
            else -> "$h giờ $m phút"
        }
        return "/ $limitMinutes phút ($label)"
    }

    override fun onDestroy() {
        pinDialog?.dismiss()
        super.onDestroy()
    }
}
