package com.ballbattle.assist

object TacticalConfig {
    @Volatile
    var enabled = true

    // 左手摇杆在横屏下的绝对百分比中心与滑动半径
    @Volatile
    var joystickCenterX = 0.18f
    @Volatile
    var joystickCenterY = 0.72f
    @Volatile
    var joystickRadiusPx = 120f

    // 右手分身 / 吐球按钮的绝对百分比坐标
    @Volatile
    var splitBtnX = 0.85f
    @Volatile
    var splitBtnY = 0.72f
    @Volatile
    var spitBtnX = 0.92f
    @Volatile
    var spitBtnY = 0.85f

    // 队友色块默认 HSV 阈值（绿色调示例）
    val teammateLowerHsv = floatArrayOf(80f, 120f, 120f)
    val teammateUpperHsv = floatArrayOf(140f, 255f, 255f)

    // 战术协程开关
    @Volatile
    var lockTeammate = false
    @Volatile
    var leftTriangle = false
    @Volatile
    var rightTriangle = false
    @Volatile
    var snakeHand = false
    @Volatile
    var split16Lock = false
}
