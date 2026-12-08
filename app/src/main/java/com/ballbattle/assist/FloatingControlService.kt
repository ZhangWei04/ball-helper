package com.ballbattle.assist

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class FloatingControlService : Service() {

    companion object {
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "ball_assist_channel"

        fun createIntent(context: Context, resultCode: Int, resultData: Intent?): Intent {
            return Intent(context, FloatingControlService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var floatView: ViewGroup? = null
    private var buttonContainer: LinearLayout? = null

    private var mediaProjection: MediaProjection? = null
    private val capture by lazy { ScreenCaptureManager(this) }
    private var engine: TacticalEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundInternal()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (engine == null) {
            val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
            val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(EXTRA_RESULT_DATA)
            }
            if (resultCode != -1 && resultData != null) {
                startCapture(resultCode, resultData)
            }
            BallAccessibilityService.instance?.let {
                engine = TacticalEngine(it, capture, serviceScope)
            }
        }
        if (floatView == null) showFloatingPanel()
        return START_STICKY
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = manager.getMediaProjection(resultCode, resultData)
        mediaProjection?.let { capture.start(it) }
    }

    private fun showFloatingPanel() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 50
            y = 100
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xAA000000.toInt())
            setPadding(16, 16, 16, 16)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val title = TextView(this).apply {
            text = "球球辅助"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            setPadding(8, 8, 8, 8)
        }
        val toggleBtn = Button(this).apply {
            text = "收起"
            setOnClickListener {
                val visible = buttonContainer?.visibility == View.VISIBLE
                buttonContainer?.visibility = if (visible) View.GONE else View.VISIBLE
                text = if (visible) "展开" else "收起"
            }
        }
        header.addView(title)
        header.addView(toggleBtn)

        buttonContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        buttonContainer?.addView(makeButton("锁定队友") {
            engine?.start(TacticalEngine.Tactic.LOCK_TEAM)
        })
        buttonContainer?.addView(makeButton("左三角") {
            engine?.start(TacticalEngine.Tactic.LEFT_TRIANGLE)
        })
        buttonContainer?.addView(makeButton("右三角") {
            engine?.start(TacticalEngine.Tactic.RIGHT_TRIANGLE)
        })
        buttonContainer?.addView(makeButton("蛇手") {
            engine?.start(TacticalEngine.Tactic.SNAKE_HAND)
        })
        buttonContainer?.addView(makeButton("16分锁球") {
            engine?.start(TacticalEngine.Tactic.SPLIT_16_LOCK)
        })
        buttonContainer?.addView(makeButton("停止") {
            engine?.stop()
            TacticalConfig.lockTeammate = false
        })

        root.addView(header)
        root.addView(buttonContainer)

        header.setOnTouchListener(object : View.OnTouchListener {
            private var lastX = 0
            private var lastY = 0
            private var downX = 0f
            private var downY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                event ?: return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = params.x
                        lastY = params.y
                        downX = event.rawX
                        downY = event.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = lastX + (event.rawX - downX).toInt()
                        params.y = lastY + (event.rawY - downY).toInt()
                        windowManager.updateViewLayout(root, params)
                    }
                }
                return true
            }
        })

        floatView = root
        windowManager.addView(root, params)
    }

    private fun makeButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setOnClickListener { onClick() }
        }
    }

    private fun startForegroundInternal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "球球辅助前台服务",
                NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("球球辅助")
            .setContentText("悬浮控制与屏幕录制运行中")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        startForeground(1, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        engine?.stop()
        capture.stop()
        mediaProjection = null
        floatView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        serviceScope.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }
}
