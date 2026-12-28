package com.lightwars.pistol

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.content.Context.SENSOR_SERVICE
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class ClothingSignature(
    val upperRed: Float,
    val upperGreen: Float,
    val upperBlue: Float,
    val lowerRed: Float,
    val lowerGreen: Float,
    val lowerBlue: Float
)

class GameOverlayView(
    context: Context,
    private val practiceMode: Boolean,
    private val listener: Listener,
    private val weapon3DRenderer: Weapon3DRenderer? = null
) : View(context), SensorEventListener {
    interface Listener {
        fun onFire()
        fun onHit(damage: Int, headshot: Boolean)
        fun onReload()
        fun onAimChanged(isAiming: Boolean)
        fun onRoundLost()
        fun onRematch()
        fun onReloadFeedback()
        fun onPlayerLocked()
        fun onCountdownEvent(label: String)
    }

    private val ui = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val maxAmmo = 15
    private var ammo = maxAmmo
    private var health = 100
    private var myScore = 0
    private var enemyScore = 0
    private var round = 1
    private var aiming = false
    private var reloading = false
    private var gameOver = false
    private var rematchRequested = false
    private var roundEnding = false
    private var targetLocked = false
    private var calibrationPhase = true
    private var opponentLocked = false
    private var waitingForOpponent = false
    private var countdownStarted = false
    private var fightStarted = false
    private var countdownLabel = ""
    private var countdownTask: Runnable? = null
    private var lockCenter = PointF()
    private val markRect = RectF()
    private var calibrationMessage = "PHYSICALLY AIM AT THE ENEMY"
    private var hitMarkerX = 0f
    private var hitMarkerY = 0f
    private var targetHead: RectF? = null
    private var targetBody: RectF? = null
    private var targetLowerBody: RectF? = null
    private var currentClothingSignature: ClothingSignature? = null
    private var lockedClothingSignature: ClothingSignature? = null
    private var aimProgress = 0f
    private var recoilLastUpdateAt = 0L
    private var recoilPitch = 0f
    private var recoilPitchVelocity = 0f
    private var recoilZ = 0f
    private var recoilZVelocity = 0f
    private var aimTransitionStartedAt = 0L
    private var aimTransitionFrom = 0f
    private var aimTransitionTarget = false
    private var reloadStartedAt = 0L
    private var damageFlash = 0
    private var hitMarkerUntil = 0L
    private var damagePopupUntil = 0L
    private var damagePopup = ""
    private var damagePopupHeadshot = false
    private var banner = ""
    private var networkMessage = ""
    private var networkGood = true
    private var droneHealth = 100
    private var reloadRunnable: Runnable? = null
    private var roundRunnable: Runnable? = null
    private var reloadFeedbackRunnable: Runnable? = null
    private var aimingPointerId = MotionEvent.INVALID_POINTER_ID
    private var aimCenter = PointF()
    private var fireCenter = PointF()
    private var aimRadius = 1f
    private var fireRadius = 1f
    private val lockRect = RectF()
    private val reloadRect = RectF()
    private val ammoRect = RectF()
    private val calibrationRect = RectF()
    private val rematchRect = RectF()
    private val sensorManager = context.getSystemService(SENSOR_SERVICE) as? SensorManager
    private var parallaxX = 0f
    private var parallaxY = 0f
    private var sensorLagX = 0f
    private var sensorLagY = 0f
    private var gyroLagX = 0f
    private var gyroLagY = 0f
    private var sensorRoll = 0f
    private var sensorPitch = 0f
    private var sensorYaw = 0f
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val dronePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sensorManager?.let { manager ->
            manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let {
                manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
            manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
                manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            parallaxX = (-event.values[0] * 2.5f).coerceIn(-18f, 18f)
            parallaxY = (event.values[1] * 2.5f).coerceIn(-18f, 18f)
            sensorPitch = (event.values[1] * 0.7f).coerceIn(-4f, 4f)
            sensorYaw = (-event.values[0] * 0.7f).coerceIn(-4f, 4f)
        } else if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            gyroLagX = (-event.values[2] * 4f).coerceIn(-18f, 18f)
            gyroLagY = (event.values[0] * 4f).coerceIn(-18f, 18f)
            sensorPitch = (event.values[0] * 1.2f).coerceIn(-4f, 4f)
            sensorYaw = (-event.values[2] * 1.2f).coerceIn(-4f, 4f)
            sensorRoll = (-event.values[1] * 1.2f).coerceIn(-4f, 4f)
        }
        invalidate()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDetachedFromWindow() {
        reloadRunnable?.let(ui::removeCallbacks)
        reloadFeedbackRunnable?.let(ui::removeCallbacks)
        roundRunnable?.let(ui::removeCallbacks)
        countdownTask?.let(ui::removeCallbacks)
        sensorManager?.unregisterListener(this)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val now = android.os.SystemClock.elapsedRealtime()
        updateAimTransition(now)
        damageFlash = max(0, damageFlash - 12)
        drawTarget(canvas, now)
        drawHitMarker(canvas)
        drawDamagePopup(canvas, w, h, now)
        updateWeaponPose(w, h)
        drawHud(canvas, w, h)
        drawControls(canvas, w, h)
        drawCalibration(canvas, w, h)
        drawFeedback(canvas, w, h, now)
        postInvalidateOnAnimation()
    }

    private fun drawTarget(canvas: Canvas, now: Long) {
        if (practiceMode) {
            val bounds = droneBounds(now)
            val cx = bounds.centerX()
            val cy = bounds.centerY()
            val radius = bounds.width() / 2f
            dronePaint.color = Color.argb(115, 177, 184, 188)
            canvas.drawCircle(cx, cy - radius * 1.1f, radius * 0.36f, dronePaint)
            canvas.drawRoundRect(
                cx - radius * 0.46f, cy - radius * 0.56f,
                cx + radius * 0.46f, cy + radius * 0.85f,
                radius * 0.18f, radius * 0.18f, dronePaint
            )
            dronePaint.strokeWidth = radius * 0.16f
            dronePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(cx - radius * 0.25f, cy + radius * 0.65f, cx - radius * 0.4f, cy + radius * 1.65f, dronePaint)
            canvas.drawLine(cx + radius * 0.25f, cy + radius * 0.65f, cx + radius * 0.4f, cy + radius * 1.65f, dronePaint)
            dronePaint.strokeWidth = radius * 0.13f
            canvas.drawLine(cx - radius * 0.35f, cy - radius * 0.35f, cx - radius * 0.85f, cy + radius * 0.5f, dronePaint)
            canvas.drawLine(cx + radius * 0.35f, cy - radius * 0.35f, cx + radius * 0.85f, cy + radius * 0.5f, dronePaint)
            dronePaint.strokeCap = Paint.Cap.BUTT
            dronePaint.color = Color.WHITE
            textPaint.textSize = 12f * density
            canvas.drawText("$droneHealth", cx, cy + radius * 2f + 18f * density, textPaint)
        }
        val target = targetBody ?: targetHead
        if (target != null && (targetLocked || isNearCrosshair(target))) {
            linePaint.color = if (targetLocked) Color.argb(210, 90, 245, 205) else Color.argb(145, 255, 255, 255)
            val head = targetHead
            if (head != null) drawCorners(canvas, head, 9f * density)
            targetBody?.let { drawCorners(canvas, it, 12f * density) }
        }
    }

    private fun isNearCrosshair(rect: RectF): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        return rect.contains(cx, cy) || kotlin.math.hypot(rect.centerX() - cx, rect.centerY() - cy) < width * 0.13f
    }

    private fun drawCorners(canvas: Canvas, rect: RectF, size: Float) {
        val x = rect.left
        val y = rect.top
        val r = rect.right
        val b = rect.bottom
        canvas.drawLine(x, y + size, x, y, linePaint)
        canvas.drawLine(x, y, x + size, y, linePaint)
        canvas.drawLine(r - size, y, r, y, linePaint)
        canvas.drawLine(r, y, r, y + size, linePaint)
        canvas.drawLine(x, b - size, x, b, linePaint)
        canvas.drawLine(x, b, x + size, b, linePaint)
        canvas.drawLine(r - size, b, r, b, linePaint)
        canvas.drawLine(r, b - size, r, b, linePaint)
    }

    private fun drawHitMarker(canvas: Canvas) {
        if (hitMarkerUntil > android.os.SystemClock.elapsedRealtime()) {
            val cx = hitMarkerX
            val cy = hitMarkerY
            val arm = 11f * density
            linePaint.color = Color.WHITE
            linePaint.strokeWidth = 2.5f * density
            canvas.drawLine(cx - arm, cy - arm, cx - 3f * density, cy - 3f * density, linePaint)
            canvas.drawLine(cx + arm, cy + arm, cx + 3f * density, cy + 3f * density, linePaint)
            canvas.drawLine(cx + arm, cy - arm, cx + 3f * density, cy - 3f * density, linePaint)
            canvas.drawLine(cx - arm, cy + arm, cx - 3f * density, cy + 3f * density, linePaint)
        }
    }

    private fun drawDamagePopup(canvas: Canvas, w: Float, h: Float, now: Long) {
        if (damagePopup.isEmpty() || damagePopupUntil <= now) return
        val progress = ((damagePopupUntil - now) / 700f).coerceIn(0f, 1f)
        textPaint.textSize = (if (damagePopupHeadshot) 22f else 19f) * density
        textPaint.color = if (damagePopupHeadshot) Color.rgb(255, 195, 75) else Color.WHITE
        canvas.drawText(damagePopup, w / 2f, h / 2f - 26f * density - (1f - progress) * 18f * density, textPaint)
        textPaint.color = Color.WHITE
    }

    private fun updateWeaponPose(w: Float, h: Float) {
        val now = android.os.SystemClock.elapsedRealtime()
        updateRecoilSpring(now)
        sensorLagX += ((parallaxX + gyroLagX).coerceIn(-18f, 18f) - sensorLagX) * 0.18f
        sensorLagY += ((parallaxY + gyroLagY).coerceIn(-18f, 18f) - sensorLagY) * 0.18f
        val breath = now / 1_800.0
        val swayX = sin(breath).toFloat() * 4f
        val swayY = sin(breath * 2.0).toFloat() * 4f
        val breathPitch = sin(breath * 1.6).toFloat() * 1.2f
        val breathYaw = sin(breath).toFloat() * 1.2f
        val aimScale = 1f - aimProgress

        var reloadY = 0f
        var reloadYaw = 0f
        var reloadRoll = 0f
        var reloadPitch = 0f
        var reloadZ = 0f
        if (reloading && reloadStartedAt != 0L) {
            val elapsed = now - reloadStartedAt
            when {
                elapsed < 450L -> {
                    val t = (elapsed / 450f).coerceIn(0f, 1f)
                    val eased = t * t * (3f - 2f * t)
                    reloadY = -0.20f * eased
                    reloadRoll = 34f * eased
                    reloadYaw = 22f * eased
                }
                elapsed < 900L -> {
                    val t = ((elapsed - 450L) / 450f).coerceIn(0f, 1f)
                    val eased = t * t * (3f - 2f * t)
                    reloadY = -0.20f + 0.16f * eased - 0.012f * sin(t * Math.PI).toFloat()
                    reloadRoll = 34f * (1f - eased)
                    reloadYaw = 22f * (1f - eased)
                }
                else -> {
                    val t = ((elapsed - 900L) / 400f).coerceIn(0f, 1f)
                    val eased = t * t * (3f - 2f * t)
                    val rack = sin(t * Math.PI).toFloat()
                    reloadY = -0.04f + 0.04f * eased
                    reloadZ = 0.06f * rack
                    reloadRoll = 34f * (1f - eased)
                    reloadYaw = 22f * (1f - eased)
                    reloadPitch = 7f * rack
                }
            }
        }

        weapon3DRenderer?.updatePose(
            Weapon3DPose(
                x = 0.14f * aimScale + aimScale * (swayX + sensorLagX) / w * 0.12f,
                y = -0.18f + 0.06f * aimProgress + reloadY + aimScale * (swayY + sensorLagY) / h * 0.12f,
                z = -0.52f + 0.07f * aimProgress + reloadZ + recoilZ,
                yaw = 6f * aimScale + reloadYaw + aimScale * (sensorYaw + breathYaw),
                pitch = reloadPitch + aimScale * (sensorPitch + breathPitch) + recoilPitch,
                roll = reloadRoll + aimScale * sensorRoll
            )
        )
    }

    private fun updateRecoilSpring(now: Long) {
        if (recoilLastUpdateAt == 0L) recoilLastUpdateAt = now
        var elapsedSeconds = ((now - recoilLastUpdateAt).coerceAtLeast(0L) / 1_000f).coerceAtMost(0.05f)
        recoilLastUpdateAt = now
        if (elapsedSeconds == 0f) return

        fun step(position: Float, velocity: Float, deltaSeconds: Float): Pair<Float, Float> {
            val omega = 38f
            val acceleration = -omega * omega * position - 2f * omega * velocity
            val nextVelocity = velocity + acceleration * deltaSeconds
            return (position + nextVelocity * deltaSeconds) to nextVelocity
        }
        while (elapsedSeconds > 0f) {
            val stepSeconds = elapsedSeconds.coerceAtMost(1f / 240f)
            elapsedSeconds -= stepSeconds
            step(recoilPitch, recoilPitchVelocity, stepSeconds).also {
                recoilPitch = it.first
                recoilPitchVelocity = it.second
            }
            step(recoilZ, recoilZVelocity, stepSeconds).also {
                recoilZ = it.first
                recoilZVelocity = it.second
            }
        }
    }

    private fun updateAimTransition(now: Long) {
        if (aimTransitionTarget != aiming || aimTransitionStartedAt == 0L) {
            aimTransitionTarget = aiming
            aimTransitionFrom = aimProgress
            aimTransitionStartedAt = now
        }
        val progress = ((now - aimTransitionStartedAt) / 130f).coerceIn(0f, 1f)
        val eased = progress * progress * (3f - 2f * progress)
        val target = if (aimTransitionTarget) 1f else 0f
        aimProgress = aimTransitionFrom + (target - aimTransitionFrom) * eased
    }

    private fun drawHud(canvas: Canvas, w: Float, h: Float) {
        val pillWidth = min(w * 0.46f, 330f * density)
        val left = (w - pillWidth) / 2f
        val top = 16f * density
        fillPaint.color = Color.argb(170, 14, 18, 23)
        canvas.drawRoundRect(left, top, left + pillWidth, top + 48f * density, 24f * density, 24f * density, fillPaint)
        textPaint.textSize = 18f * density
        textPaint.color = Color.WHITE
        canvas.drawText("$myScore  •  10 ROUNDS  •  $enemyScore", w / 2f, top + 31f * density, textPaint)
        val barTop = h * 0.25f
        val barBottom = h * 0.63f
        val healthX = w * 0.055f
        val ammoX = w * 0.985f
        ammoRect.set(ammoX - 34f * density, barTop - 24f * density, ammoX + 34f * density, barBottom + 6f * density)
        textPaint.textSize = 17f * density
        canvas.drawText("$health", healthX + 28f * density, barTop - 10f * density, textPaint)
        fillPaint.color = Color.argb(90, 255, 255, 255)
        canvas.drawRect(healthX - 3f * density, barTop, healthX + 3f * density, barBottom, fillPaint)
        fillPaint.color = if (health > 30) Color.WHITE else Color.RED
        canvas.drawRect(healthX - 4f * density, barBottom - (barBottom - barTop) * (health / 100f), healthX + 4f * density, barBottom, fillPaint)
        textPaint.textSize = 17f * density
        canvas.drawText(if (reloading) "..." else "$ammo / $maxAmmo", ammoX - 24f * density, barTop - 10f * density, textPaint)
        val gap = 4f * density
        val segmentHeight = ((barBottom - barTop) - gap * (maxAmmo - 1)) / maxAmmo
        for (index in 0 until maxAmmo) {
            val bottom = barBottom - index * (segmentHeight + gap)
            fillPaint.color = if (index < ammo) Color.WHITE else Color.argb(65, 255, 255, 255)
            canvas.drawRect(ammoX - 7f * density, bottom - segmentHeight, ammoX + 7f * density, bottom, fillPaint)
        }
        if (!networkGood || networkMessage.isNotBlank()) {
            textPaint.textSize = 13f * density
            textPaint.color = if (networkGood) Color.WHITE else Color.rgb(255, 100, 100)
            canvas.drawText(networkMessage, w / 2f, h - 12f * density, textPaint)
            textPaint.color = Color.WHITE
        }
    }

    private fun drawControls(canvas: Canvas, w: Float, h: Float) {
        aimRadius = h * 0.105f
        fireRadius = h * 0.118f
        aimCenter.set(w * 0.105f, h * 0.83f)
        fireCenter.set(w * 0.895f, h * 0.83f)
        fillPaint.color = if (aiming) Color.argb(125, 210, 221, 226) else Color.argb(72, 0, 0, 0)
        canvas.drawCircle(aimCenter.x, aimCenter.y, aimRadius, fillPaint)
        linePaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(aimCenter.x, aimCenter.y, aimRadius, linePaint)
        textPaint.textSize = 19f * density
        canvas.drawText("AIM", aimCenter.x, aimCenter.y + 7f * density, textPaint)
        val pillW = 108f * density
        lockRect.set(aimCenter.x - pillW / 2f, aimCenter.y - aimRadius - 47f * density, aimCenter.x + pillW / 2f, aimCenter.y - aimRadius - 10f * density)
        fillPaint.color = if (targetLocked) Color.argb(95, 85, 98, 105) else Color.argb(135, 0, 84, 65)
        canvas.drawRoundRect(lockRect, 18f * density, 18f * density, fillPaint)
        textPaint.textSize = 14f * density
        textPaint.textSize = if (targetLocked) 11f * density else 14f * density
        canvas.drawText(if (targetLocked) "TARGET LOCKED" else "LOCK", lockRect.centerX(), lockRect.centerY() + 5f * density, textPaint)
        fillPaint.color = Color.argb(80, 240, 40, 40)
        canvas.drawCircle(fireCenter.x, fireCenter.y, fireRadius, fillPaint)
        linePaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(fireCenter.x, fireCenter.y, fireRadius, linePaint)
        textPaint.textSize = 19f * density
        canvas.drawText("FIRE", fireCenter.x, fireCenter.y + 7f * density, textPaint)
        val reloadW = 118f * density
        reloadRect.set(fireCenter.x - reloadW / 2f, fireCenter.y - fireRadius - 47f * density, fireCenter.x + reloadW / 2f, fireCenter.y - fireRadius - 10f * density)
        fillPaint.color = Color.argb(135, 104, 53, 36)
        canvas.drawRoundRect(reloadRect, 18f * density, 18f * density, fillPaint)
        textPaint.textSize = 14f * density
        canvas.drawText(if (reloading) "RELOADING" else "RELOAD", reloadRect.centerX(), reloadRect.centerY() + 5f * density, textPaint)
        rematchRect.set(w / 2f - 90f * density, h * 0.62f, w / 2f + 90f * density, h * 0.62f + 46f * density)
    }

    private fun drawFeedback(canvas: Canvas, w: Float, h: Float, now: Long) {
        if (damageFlash > 0) {
            fillPaint.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.72f, intArrayOf(Color.TRANSPARENT, Color.argb(damageFlash, 255, 0, 0)), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            fillPaint.shader = null
        }
        if (banner.isNotEmpty()) {
            fillPaint.color = Color.argb(205, 10, 14, 18)
            canvas.drawRoundRect(w * 0.28f, h * 0.36f, w * 0.72f, h * 0.53f, 14f * density, 14f * density, fillPaint)
            textPaint.textSize = 27f * density
            canvas.drawText(banner, w / 2f, h * 0.46f, textPaint)
        }
        if (waitingForOpponent) {
            fillPaint.color = Color.argb(215, 8, 12, 16)
            canvas.drawRoundRect(w * 0.22f, h * 0.39f, w * 0.78f, h * 0.53f, 14f * density, 14f * density, fillPaint)
            textPaint.textSize = 16f * density
            canvas.drawText("ENEMY LOCKED — WAITING FOR OPPONENT...", w / 2f, h * 0.475f, textPaint)
        }
        if (countdownLabel.isNotEmpty()) {
            fillPaint.color = Color.argb(215, 8, 12, 16)
            canvas.drawRoundRect(w * 0.38f, h * 0.36f, w * 0.62f, h * 0.54f, 16f * density, 16f * density, fillPaint)
            textPaint.textSize = 54f * density
            canvas.drawText(countdownLabel, w / 2f, h * 0.485f, textPaint)
        }
        if (gameOver) {
            fillPaint.color = Color.argb(230, 8, 12, 16)
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            textPaint.textSize = 34f * density
            canvas.drawText(if (myScore >= enemyScore) "VICTORY" else "DEFEAT", w / 2f, h * 0.43f, textPaint)
            textPaint.textSize = 20f * density
            canvas.drawText("FINAL SCORE  $myScore  -  $enemyScore", w / 2f, h * 0.51f, textPaint)
            fillPaint.color = Color.argb(210, 35, 95, 85)
            canvas.drawRoundRect(rematchRect, 14f * density, 14f * density, fillPaint)
            textPaint.textSize = 18f * density
            canvas.drawText("PLAY AGAIN", rematchRect.centerX(), rematchRect.centerY() + 6f * density, textPaint)
        }
        if (hitMarkerUntil > now) invalidate()
    }

    private fun drawCalibration(canvas: Canvas, w: Float, h: Float) {
        if (!calibrationPhase) return
        fillPaint.color = Color.argb(220, 10, 14, 18)
        val frameWidth = w * 0.32f
        val frameHeight = h * 0.78f
        val frame = RectF((w - frameWidth) / 2f, h * 0.08f, (w + frameWidth) / 2f, h * 0.08f + frameHeight)
        calibrationRect.set(frame)
        linePaint.color = Color.argb(205, 80, 255, 190)
        linePaint.strokeWidth = 2f * density
        canvas.drawRoundRect(frame, 12f * density, 12f * density, linePaint)
        canvas.drawLine(frame.left, frame.top + frameHeight * 0.48f, frame.right, frame.top + frameHeight * 0.48f, linePaint)
        textPaint.textSize = 21f * density
        canvas.drawText("MARK & LOCK ENEMY", w / 2f, h * 0.13f, textPaint)
        textPaint.textSize = 14f * density
        canvas.drawText(calibrationMessage, w / 2f, h * 0.18f, textPaint)
        textPaint.textSize = 13f * density
        canvas.drawText("Fit the full body inside the frame.", w / 2f, h * 0.22f, textPaint)
        markRect.set(w / 2f - 145f * density, h * 0.77f, w / 2f + 145f * density, h * 0.77f + 52f * density)
        fillPaint.color = Color.argb(230, 32, 150, 112)
        canvas.drawRoundRect(markRect, 14f * density, 14f * density, fillPaint)
        textPaint.textSize = 16f * density
        canvas.drawText(
            if (targetLocked) "WAITING FOR OPPONENT" else "MARK & LOCK ENEMY",
            markRect.centerX(), markRect.centerY() + 6f * density, textPaint
        )
    }

    fun updateTargets(
        head: RectF?,
        body: RectF?,
        lowerBody: RectF?,
        signature: ClothingSignature?
    ) {
        currentClothingSignature = signature
        val matchesLock = !targetLocked || signaturesMatch(lockedClothingSignature, signature)
        targetHead = if (matchesLock) head?.let(::RectF) else null
        targetBody = if (matchesLock) body?.let(::RectF) else null
        targetLowerBody = if (matchesLock) lowerBody?.let(::RectF) else null
        invalidate()
    }

    private fun signaturesMatch(locked: ClothingSignature?, current: ClothingSignature?): Boolean {
        if (locked == null || current == null) return false
        fun similarity(r1: Float, g1: Float, b1: Float, r2: Float, g2: Float, b2: Float): Float {
            val dr = r1 - r2
            val dg = g1 - g2
            val db = b1 - b2
            val rms = kotlin.math.sqrt((dr * dr + dg * dg + db * db) / 3f)
            return 1f - rms / 255f
        }
        val upper = similarity(
            locked.upperRed, locked.upperGreen, locked.upperBlue,
            current.upperRed, current.upperGreen, current.upperBlue
        )
        val lower = similarity(
            locked.lowerRed, locked.lowerGreen, locked.lowerBlue,
            current.lowerRed, current.lowerGreen, current.lowerBlue
        )
        return upper >= 0.75f && lower >= 0.75f
    }

    fun markAndLockEnemy(x: Float = width / 2f, y: Float = height / 2f): Boolean {
        if (!calibrationPhase) return false
        if (practiceMode) {
            targetLocked = true
            calibrationPhase = false
            waitingForOpponent = false
            calibrationMessage = "TARGET LOCKED"
            startCountdown()
            invalidate()
            return true
        }
        val candidate = if (targetHead?.contains(x, y) == true) targetHead
        else if (targetBody?.contains(x, y) == true) targetBody
        else targetBody ?: targetHead
        val signature = currentClothingSignature
        if (candidate == null || targetLowerBody == null || signature == null) {
            calibrationMessage = "FULL BODY REQUIRED — CENTER THE ENEMY"
            invalidate()
            return false
        }
        lockCenter.set(candidate.centerX(), candidate.centerY())
        lockedClothingSignature = signature
        targetLocked = true
        calibrationPhase = false
        waitingForOpponent = !practiceMode && !opponentLocked
        calibrationMessage = "TARGET LOCKED"
        listener.onPlayerLocked()
        if (practiceMode || opponentLocked) startCountdown()
        invalidate()
        return true
    }

    fun setOpponentLocked(locked: Boolean) {
        opponentLocked = locked
        if (targetLocked && opponentLocked) {
            calibrationPhase = false
            waitingForOpponent = false
            startCountdown()
        }
        invalidate()
    }

    private fun startCountdown() {
        if (countdownStarted || fightStarted) return
        countdownStarted = true
        waitingForOpponent = false
        var count = 3
        fun showNext() {
            if (count > 0) {
                countdownLabel = count.toString()
                listener.onCountdownEvent(countdownLabel)
                count--
                countdownTask = Runnable { showNext() }.also { ui.postDelayed(it, 1_000L) }
            } else {
                countdownLabel = "FIGHT!"
                fightStarted = true
                listener.onCountdownEvent(countdownLabel)
                invalidate()
                countdownTask = Runnable {
                    countdownLabel = ""
                    invalidate()
                }.also { ui.postDelayed(it, 600L) }
            }
            invalidate()
        }
        showNext()
    }

    fun setNetworkStatus(message: String, connected: Boolean) {
        networkGood = connected
        networkMessage = message
        invalidate()
    }

    fun fireShot(): Boolean {
        if (ammo <= 0 || reloading || gameOver || roundEnding || calibrationPhase || !fightStarted) return false
        if (!practiceMode && (!targetLocked || !opponentLocked)) return false
        ammo--
        val now = android.os.SystemClock.elapsedRealtime()
        recoilLastUpdateAt = now
        recoilPitch = (recoilPitch + 13f).coerceAtMost(26f)
        recoilZ = (recoilZ + 0.09f).coerceAtMost(0.18f)
        weapon3DRenderer?.playFireAnimation()
        if (ammo == 0) {
            ui.postDelayed({ beginReload() }, 80L)
        }
        invalidate()
        return true
    }

    fun shootAtCrosshair() {
        if (gameOver || roundEnding || reloading || !fightStarted) return
        if (!practiceMode && (!targetLocked || !opponentLocked)) return
        val cx = if (aiming) {
            width / 2f
        } else {
            width / 2f + Random.nextInt(-35, 36).toFloat()
        }
        val cy = if (aiming) {
            height / 2f
        } else {
            height / 2f + Random.nextInt(-35, 36).toFloat()
        }
        val headHit = targetLocked && targetHead?.contains(cx, cy) == true
        val bodyHit = targetLocked && targetBody?.contains(cx, cy) == true
        val practiceTarget = droneBounds(android.os.SystemClock.elapsedRealtime())
        val practiceHit = practiceMode && practiceTarget.contains(cx, cy)
        if (headHit || bodyHit || practiceHit) {
            val practiceHeadshot = practiceHit && cy < practiceTarget.centerY()
            val headshot = headHit || practiceHeadshot
            val damage = if (headshot) (10..13).random() else (4..9).random()
            hitMarkerUntil = android.os.SystemClock.elapsedRealtime() + 240L
            hitMarkerX = cx
            hitMarkerY = cy
            damagePopup = "-$damage${if (headshot) " HEADSHOT" else ""}"
            damagePopupHeadshot = headshot
            damagePopupUntil = android.os.SystemClock.elapsedRealtime() + 700L
            if (practiceHit) {
                droneHealth = (droneHealth - damage).coerceAtLeast(0)
                if (droneHealth == 0) {
                    myScore++
                    roundWon()
                    droneHealth = 100
                }
            } else listener.onHit(damage, headshot)
        }
        invalidate()
    }

    private fun droneBounds(now: Long): RectF {
        val cx = width / 2f + sin(now / 850.0).toFloat() * width * 0.16f
        val cy = height * 0.48f + sin(now / 530.0).toFloat() * height * 0.07f
        val radius = height * 0.055f
        return RectF(cx - radius, cy - radius, cx + radius, cy + radius)
    }

    fun beginReload() {
        if (reloading || gameOver || roundEnding || ammo == maxAmmo) return
        reloading = true
        reloadStartedAt = android.os.SystemClock.elapsedRealtime()
        weapon3DRenderer?.playReloadAnimation()
        invalidate()
        reloadRunnable?.let(ui::removeCallbacks)
        reloadFeedbackRunnable?.let(ui::removeCallbacks)
        reloadFeedbackRunnable = Runnable {
            if (reloading) listener.onReloadFeedback()
        }.also { ui.postDelayed(it, 500L) }
        val task = Runnable {
            reloading = false
            reloadStartedAt = 0L
            ammo = maxAmmo
            invalidate()
        }
        reloadRunnable = task
        ui.postDelayed(task, 1_300L)
    }

    fun receiveDamage(damage: Int, headshot: Boolean) {
        if (gameOver || roundEnding) return
        val actualDamage = damage.coerceIn(4, 13)
        health = (health - actualDamage).coerceAtLeast(0)
        damageFlash = 170
        damagePopup = "-$actualDamage${if (headshot) " HEADSHOT" else ""}"
        damagePopupHeadshot = headshot
        damagePopupUntil = android.os.SystemClock.elapsedRealtime() + 700L
        if (health == 0) roundLost()
        invalidate()
    }

    fun opponentRoundOver() {
        if (gameOver || roundEnding) return
        myScore++
        roundWon()
    }

    private fun roundWon() {
        showRoundResult("ROUND WON")
    }

    private fun roundLost() {
        enemyScore++
        listener.onRoundLost()
        showRoundResult("ROUND LOST")
    }

    private fun showRoundResult(result: String) {
        if (gameOver || roundEnding) return
        roundEnding = true
        banner = result
        roundRunnable?.let(ui::removeCallbacks)
        val task = Runnable {
            banner = ""
            if (round >= 10) {
                gameOver = true
                if (rematchRequested) {
                    resetGame()
                    return@Runnable
                }
            } else {
                round++
                health = 100
                ammo = maxAmmo
                droneHealth = 100
                roundEnding = false
            }
            invalidate()
        }
        roundRunnable = task
        ui.postDelayed(task, 3_000L)
        invalidate()
    }

    fun requestRematch() {
        if (gameOver) resetGame() else rematchRequested = true
    }

    fun resetGame() {
        if (!gameOver) return
        reloadRunnable?.let(ui::removeCallbacks)
        roundRunnable?.let(ui::removeCallbacks)
        reloadRunnable = null
        roundRunnable = null
        ammo = maxAmmo
        health = 100
        myScore = 0
        enemyScore = 0
        round = 1
        droneHealth = 100
        rematchRequested = false
        recoilLastUpdateAt = 0L
        recoilPitch = 0f
        recoilPitchVelocity = 0f
        recoilZ = 0f
        recoilZVelocity = 0f
        aimProgress = 0f
        aimTransitionStartedAt = 0L
        aimTransitionFrom = 0f
        aimTransitionTarget = false
        reloading = false
        gameOver = false
        roundEnding = false
        aiming = false
        aimingPointerId = MotionEvent.INVALID_POINTER_ID
        banner = ""
        targetLocked = false
        lockedClothingSignature = null
        currentClothingSignature = null
        targetLowerBody = null
        calibrationPhase = true
        opponentLocked = false
        waitingForOpponent = false
        countdownStarted = false
        fightStarted = false
        countdownLabel = ""
        countdownTask?.let(ui::removeCallbacks)
        countdownTask = null
        lockCenter.set(0f, 0f)
        calibrationMessage = "PHYSICALLY AIM AT THE ENEMY"
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (gameOver) {
            if (event.actionMasked == MotionEvent.ACTION_UP && rematchRect.contains(event.x, event.y)) {
                resetGame()
                listener.onRematch()
            }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                val x = event.getX(index)
                val y = event.getY(index)
                when {
                    lockRect.contains(x, y) && calibrationPhase && !targetLocked -> markAndLockEnemy(x, y)
                    calibrationRect.contains(x, y) && calibrationPhase && !targetLocked -> markAndLockEnemy(x, y)
                    !calibrationPhase && reloadRect.contains(x, y) -> listener.onReload()
                    !calibrationPhase && ammoRect.contains(x, y) -> listener.onReload()
                    calibrationPhase -> Unit
                    isInCircle(x, y, aimCenter, aimRadius * 1.25f) -> {
                        aimingPointerId = event.getPointerId(index)
                        aiming = true
                        listener.onAimChanged(true)
                        invalidate()
                    }
                    isInCircle(x, y, fireCenter, fireRadius * 1.25f) -> listener.onFire()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                if (calibrationPhase && event.actionMasked == MotionEvent.ACTION_UP &&
                    markRect.contains(event.x, event.y)
                ) {
                    markAndLockEnemy(event.x, event.y)
                    return true
                }
                val index = event.actionIndex
                if (event.getPointerId(index) == aimingPointerId) {
                    aimingPointerId = MotionEvent.INVALID_POINTER_ID
                    aiming = false
                    listener.onAimChanged(false)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                aimingPointerId = MotionEvent.INVALID_POINTER_ID
                aiming = false
                listener.onAimChanged(false)
                invalidate()
                return true
            }
        }
        return true
    }

    private fun isInCircle(x: Float, y: Float, center: PointF, radius: Float): Boolean =
        kotlin.math.hypot(x - center.x, y - center.y) <= radius
}
