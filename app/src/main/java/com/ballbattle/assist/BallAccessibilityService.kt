package com.ballbattle.assist
import android.accessibilityservice.AccessibilityService.GestureResultCallback

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

class BallAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: BallAccessibilityService? = null
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var leftDown = false
    private var lastLeftX = 0f
    private var lastLeftY = 0f
    private var lastLeftStroke: GestureDescription.StrokeDescription? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** 左手摇杆按角度 offset 持续按住 */
    fun joystickTo(angleRad: Float) {
        if (!TacticalConfig.enabled) return
        val cx = TacticalConfig.joystickCenterX * screenWidth
        val cy = TacticalConfig.joystickCenterY * screenHeight
        val r = TacticalConfig.joystickRadiusPx
        val x = cx + cos(angleRad) * r
        val y = cy + sin(angleRad) * r
        moveLeftTo(x, y, hold = true)
    }

    /** 左手瞬间归位到摇杆绝对中心并按住 */
    fun joystickCenterHold() {
        if (!TacticalConfig.enabled) return
        val cx = TacticalConfig.joystickCenterX * screenWidth
        val cy = TacticalConfig.joystickCenterY * screenHeight
        moveLeftTo(cx, cy, hold = true)
    }

    /** 松开左手摇杆 */
    fun releaseLeft() {
        if (!leftDown || lastLeftStroke == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            leftDown = false
            lastLeftStroke = null
            return
        }
        val stayPath = Path().apply {
            moveTo(lastLeftX, lastLeftY)
            lineTo(lastLeftX, lastLeftY)
        }
        val releaseStroke = lastLeftStroke!!.continueStroke(stayPath, 0, 30, false)
        postGesture(GestureDescription.Builder().addStroke(releaseStroke).build())
        leftDown = false
        lastLeftStroke = null
    }

    /** 右手分身键，可指定次数与间隔 */
    suspend fun pressSplit(times: Int = 1, intervalMs: Long = 80) {
        repeat(times) { i ->
            tapAt(TacticalConfig.splitBtnX * screenWidth, TacticalConfig.splitBtnY * screenHeight)
            if (i < times - 1) delay(intervalMs)
        }
    }

    /** 右手吐球键，可指定次数与间隔 */
    suspend fun pressSpit(times: Int = 1, intervalMs: Long = 40) {
        repeat(times) { i ->
            tapAt(TacticalConfig.spitBtnX * screenWidth, TacticalConfig.spitBtnY * screenHeight)
            if (i < times - 1) delay(intervalMs)
        }
    }

    private fun moveLeftTo(x: Float, y: Float, hold: Boolean) {
        val path = Path()
        if (leftDown) {
            path.moveTo(lastLeftX, lastLeftY)
        } else {
            val cx = TacticalConfig.joystickCenterX * screenWidth
            val cy = TacticalConfig.joystickCenterY * screenHeight
            path.moveTo(cx, cy)
        }
        path.lineTo(x, y)

        val duration = 30L
        val stroke = if (leftDown && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lastLeftStroke != null) {
            lastLeftStroke!!.continueStroke(path, 0, duration, hold)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                GestureDescription.StrokeDescription(path, 0, duration, hold)
            } else {
                GestureDescription.StrokeDescription(path, 0, duration)
            }
        }

        lastLeftStroke = if (hold) stroke else null
        leftDown = hold
        lastLeftX = x
        lastLeftY = y
        postGesture(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun tapAt(x: Float, y: Float, duration: Long = 35) {
        val builder = GestureDescription.Builder()
        // 若左手正按住，则保持左手不松手，实现双指并发
        if (leftDown && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lastLeftStroke != null) {
            val stayPath = Path().apply {
                moveTo(lastLeftX, lastLeftY)
                lineTo(lastLeftX, lastLeftY)
            }
            val continuation = lastLeftStroke!!.continueStroke(stayPath, 0, duration, true)
            builder.addStroke(continuation)
            lastLeftStroke = continuation
        }
        val tapPath = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        val tapStroke = GestureDescription.StrokeDescription(tapPath, 0, duration)
        builder.addStroke(tapStroke)
        dispatchGestureAndWait(builder.build())
    }

    private fun postGesture(gesture: GestureDescription) {
        mainHandler.post { dispatchGesture(gesture, null, null) }
    }

    private suspend fun dispatchGestureAndWait(gesture: GestureDescription) {
        val deferred = CompletableDeferred<Boolean>()
        mainHandler.post {
            dispatchGesture(gesture, object : GestureDescription.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            }, null)
        }
        deferred.await()
    }

    private val screenWidth: Float
        get() = resources.displayMetrics.widthPixels.toFloat()
    private val screenHeight: Float
        get() = resources.displayMetrics.heightPixels.toFloat()

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        instance = null
    }
}
