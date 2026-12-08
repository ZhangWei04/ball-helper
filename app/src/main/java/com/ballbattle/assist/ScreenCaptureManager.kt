package com.ballbattle.assist
import android.hardware.display.VirtualDisplay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.VirtualDisplay
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

class ScreenCaptureManager(context: Context) {

    private val appContext = context.applicationContext

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private val _targetAngle = MutableStateFlow<Float?>(null)
    val targetAngle: StateFlow<Float?> = _targetAngle.asStateFlow()

    private var smoothedAngle: Float? = null
    private val smoothAlpha = 0.25f

    fun start(mp: MediaProjection) {
        stop()
        mediaProjection = mp
        captureThread = HandlerThread("BallCapture").apply { start() }
        captureHandler = Handler(captureThread!!.looper)

        val metrics = appContext.resources.displayMetrics
        val rawW = metrics.widthPixels
        val rawH = metrics.heightPixels
        // 横屏取大边为 width
        val width = max(rawW, rawH)
        val height = min(rawW, rawH)

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mp.createVirtualDisplay(
            "BallVirtualDisplay",
            width, height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            captureHandler
        )
        imageReader!!.setOnImageAvailableListener({ reader -> onImageAvailable(reader) }, captureHandler)
    }

    private fun onImageAvailable(reader: ImageReader) {
        val image = reader.acquireLatestImage() ?: return
        val planes = image.planes ?: return
        val buffer = planes[0].buffer
        val width = image.width
        val height = image.height
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride

        val angle = detectTeammateAngle(buffer, width, height, pixelStride, rowStride)
        image.close()

        if (angle != null) {
            smoothedAngle = if (smoothedAngle == null) {
                angle
            } else {
                mixAngle(smoothedAngle!!, angle, smoothAlpha)
            }
            _targetAngle.value = smoothedAngle
        }
    }

    private fun detectTeammateAngle(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        pixelStride: Int,
        rowStride: Int
    ): Float? {
        if (pixelStride != 4) return null

        val cx = width / 2f
        val cy = height / 2f
        // 扫描屏幕中央约 60% x 50% 区域
        val scanLeft = (cx - width * 0.3f).toInt().coerceAtLeast(0)
        val scanTop = (cy - height * 0.25f).toInt().coerceAtLeast(0)
        val scanRight = (cx + width * 0.3f).toInt().coerceAtMost(width)
        val scanBottom = (cy + height * 0.25f).toInt().coerceAtMost(height)

        var sumX = 0L
        var sumY = 0L
        var count = 0
        val hsv = FloatArray(3)
        val lower = TacticalConfig.teammateLowerHsv
        val upper = TacticalConfig.teammateUpperHsv

        for (y in scanTop until scanBottom step 4) {
            val rowOffset = y * rowStride
            for (x in scanLeft until scanRight step 4) {
                val idx = rowOffset + x * pixelStride
                val r = buffer.get(idx).toInt() and 0xFF
                val g = buffer.get(idx + 1).toInt() and 0xFF
                val b = buffer.get(idx + 2).toInt() and 0xFF
                Color.colorToHSV(Color.rgb(r, g, b), hsv)
                if (hsv[0] in lower[0]..upper[0]
                    && hsv[1] in lower[1]..upper[1]
                    && hsv[2] in lower[2]..upper[2]) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }
        if (count == 0) return null

        val tx = sumX / count.toFloat()
        val ty = sumY / count.toFloat()
        // 0 方向为屏幕右侧，逆时针为正
        return atan2(cy - ty, tx - cx)
    }

    private fun mixAngle(a: Float, b: Float, alpha: Float): Float {
        var diff = b - a
        while (diff <= -PI) diff += (2 * PI).toFloat()
        while (diff > PI) diff -= (2 * PI).toFloat()
        return a + alpha * diff
    }

    fun stop() {
        imageReader?.setOnImageAvailableListener(null, null)
        virtualDisplay?.release()
        mediaProjection?.stop()
        imageReader?.close()
        captureThread?.quitSafely()
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        captureThread = null
        captureHandler = null
    }
}
