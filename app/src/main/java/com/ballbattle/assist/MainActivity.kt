package com.ballbattle.assist

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var captureLauncher: ActivityResultLauncher<Intent>
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        val title = TextView(this).apply {
            text = "球球辅助"
            textSize = 24f
            setPadding(0, 0, 0, 24)
        }
        root.addView(title)

        statusText = TextView(this).apply {
            text = "状态：初始化"
            setPadding(0, 0, 0, 16)
        }
        root.addView(statusText)

        root.addView(makeButton("授权悬浮窗") { requestOverlay() })
        root.addView(makeButton("开启无障碍服务") { requestAccessibility() })
        root.addView(makeButton("开始屏幕录制并启动悬浮控制") { requestMediaProjection() })

        // 百分比 / 像素微调滑块
        root.addView(makeSlider("左手摇杆 X%", 0..100, (TacticalConfig.joystickCenterX * 100).roundToInt()) {
            TacticalConfig.joystickCenterX = it / 100f
        })
        root.addView(makeSlider("左手摇杆 Y%", 0..100, (TacticalConfig.joystickCenterY * 100).roundToInt()) {
            TacticalConfig.joystickCenterY = it / 100f
        })
        root.addView(makeSlider("摇杆半径 px", 0..300, TacticalConfig.joystickRadiusPx.toInt()) {
            TacticalConfig.joystickRadiusPx = it.toFloat()
        })
        root.addView(makeSlider("分身键 X%", 0..100, (TacticalConfig.splitBtnX * 100).roundToInt()) {
            TacticalConfig.splitBtnX = it / 100f
        })
        root.addView(makeSlider("分身键 Y%", 0..100, (TacticalConfig.splitBtnY * 100).roundToInt()) {
            TacticalConfig.splitBtnY = it / 100f
        })
        root.addView(makeSlider("吐球键 X%", 0..100, (TacticalConfig.spitBtnX * 100).roundToInt()) {
            TacticalConfig.spitBtnX = it / 100f
        })
        root.addView(makeSlider("吐球键 Y%", 0..100, (TacticalConfig.spitBtnY * 100).roundToInt()) {
            TacticalConfig.spitBtnY = it / 100f
        })

        setContentView(root)

        captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                val serviceIntent = FloatingControlService.createIntent(
                    this,
                    result.resultCode,
                    result.data
                )
                ContextCompat.startForegroundService(this, serviceIntent)
                updateStatus("已启动悬浮控制")
            } else {
                updateStatus("屏幕录制授权被拒绝")
            }
        }

        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun requestOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            updateStatus("悬浮窗权限已开启")
        }
    }

    private fun requestAccessibility() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun requestMediaProjection() {
        if (!Settings.canDrawOverlays(this)) {
            updateStatus("请先授权悬浮窗")
            return
        }
        if (BallAccessibilityService.instance == null) {
            updateStatus("请先开启无障碍服务")
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun updateStatus(msg: String? = null) {
        val overlay = if (Settings.canDrawOverlays(this)) "悬浮窗✓" else "悬浮窗✗"
        val access = if (BallAccessibilityService.instance != null) "无障碍✓" else "无障碍✗"
        val base = "$overlay  |  $access"
        statusText.text = msg?.let { "$base\n$it" } ?: base
    }

    private fun makeButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 8) }
            setOnClickListener { onClick() }
        }
    }

    private fun makeSlider(
        label: String,
        range: IntRange,
        initial: Int,
        onChange: (Int) -> Unit
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12, 0, 12)
        }
        val labelView = TextView(this).apply {
            text = "$label: $initial"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f)
        }
        val seekBar = SeekBar(this).apply {
            max = range.last - range.first
            progress = initial - range.first
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f)
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + range.first
                labelView.text = "$label: $value"
                onChange(value)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        container.addView(labelView)
        container.addView(seekBar)
        return container
    }
}
