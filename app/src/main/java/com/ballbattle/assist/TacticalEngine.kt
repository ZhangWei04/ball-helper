package com.ballbattle.assist
import kotlinx.coroutines.currentCoroutineContext

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI

class TacticalEngine(
    private val service: BallAccessibilityService,
    private val screen: ScreenCaptureManager,
    private val scope: CoroutineScope
) {

    enum class Tactic {
        LOCK_TEAM,
        LEFT_TRIANGLE,
        RIGHT_TRIANGLE,
        SNAKE_HAND,
        SPLIT_16_LOCK
    }

    private var activeJob: Job? = null

    fun isRunning(): Boolean = activeJob?.isActive == true

    fun start(tactic: Tactic) {
        stop()
        activeJob = scope.launch(Dispatchers.Default) {
            when (tactic) {
                Tactic.LOCK_TEAM -> lockTeammateLoop()
                Tactic.LEFT_TRIANGLE -> leftTriangle()
                Tactic.RIGHT_TRIANGLE -> rightTriangle()
                Tactic.SNAKE_HAND -> snakeHand()
                Tactic.SPLIT_16_LOCK -> split16Lock()
            }
        }
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        service.joystickCenterHold()
    }

    private suspend fun lockTeammateLoop() {
        TacticalConfig.lockTeammate = true
        while (currentCoroutineContext().isActive) {
            if (TacticalConfig.enabled && TacticalConfig.lockTeammate) {
                val angle = screen.targetAngle.value
                if (angle != null) service.joystickTo(angle)
            }
            delay(33) // ~30Hz
        }
    }

    private suspend fun leftTriangle() {
        if (!TacticalConfig.enabled) return
        val base = screen.targetAngle.value ?: 0f
        service.joystickTo(base - Math.toRadians(40.0).toFloat())
        delay(100)
        service.pressSplit(3, 60)
        delay(250)
        service.joystickCenterHold()
    }

    private suspend fun rightTriangle() {
        if (!TacticalConfig.enabled) return
        val base = screen.targetAngle.value ?: 0f
        service.joystickTo(base + Math.toRadians(40.0).toFloat())
        delay(100)
        service.pressSplit(3, 60)
        delay(250)
        service.joystickCenterHold()
    }

    private suspend fun snakeHand() {
        if (!TacticalConfig.enabled) return
        val base = screen.targetAngle.value ?: 0f
        val offset = Math.toRadians(30.0).toFloat()
        repeat(4) {
            if (!currentCoroutineContext().isActive) return
            service.joystickTo(base - offset)
            delay(60)
            service.pressSplit(1)
            service.joystickTo(base + offset)
            delay(60)
            service.pressSplit(1)
        }
        delay(150)
        service.joystickCenterHold()
    }

    private suspend fun split16Lock() {
        if (!TacticalConfig.enabled) return
        service.pressSplit(4, 45)
        delay(160)
        service.joystickCenterHold()
        service.pressSpit(1)
        delay(200)
        service.joystickCenterHold()
    }
}

