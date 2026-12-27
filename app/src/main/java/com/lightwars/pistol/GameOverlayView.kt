package com.lightwars.pistol

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.BlurMaskFilter
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
    private data class WeaponPose(
        val x: Float = 0.18f,
        val y: Float = -0.22f,
        val z: Float = -0.65f,
        val roll: Float = 0f,
        val yaw: Float = 0f,
        val pitch: Float = 0f,
        val scale: Float = 0f
    )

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
    private var recoilScale = 0f
    private var recoilScaleVelocity = 0f
    private var recoilPitch = 0f
    private var recoilPitchVelocity = 0f
    private var recoilZ = 0f
    private var recoilZVelocity = 0f
    private var recoilY = 0f
    private var recoilYVelocity = 0f
    private var aimTransitionStartedAt = 0L
    private var aimTransitionFrom = 0f
    private var aimTransitionTarget = false
    private var shotStartedAt = 0L
    private var reloadStartedAt = 0L
    private var shellStartedAt = 0L
    private var shellDirection = 1f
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
    private var roomLuminance = 0.5f
    private var roomWarmth = 0f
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
    private val sleevePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pistolPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lightingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 82
        colorFilter = android.graphics.PorterDuffColorFilter(
            Color.BLACK, android.graphics.PorterDuff.Mode.SRC_IN
        )
        maskFilter = BlurMaskFilter(32f * density, BlurMaskFilter.Blur.NORMAL)
    }
    private val weaponCamera = android.graphics.Camera()
    private val weaponMatrix = android.graphics.Matrix()
    private val leftSleevePath = android.graphics.Path()
    private val rightSleevePath = android.graphics.Path()
    private val pistolBitmap = loadPistolBitmap()

    init {
        isClickable = true
    }

    private fun loadPistolBitmap(): Bitmap {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val bitmap = checkNotNull(BitmapFactory.decodeResource(resources, R.drawable.pistol_first_person, options)) {
            "The first-person pistol image could not be decoded."
        }
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var top = 0
        while (top < height && (0 until width).none { x -> Color.alpha(pixels[top * width + x]) > 15 }) {
            top++
        }
        check(top < height) { "The first-person pistol image is fully transparent." }
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val alpha = Color.alpha(pixel)
            val red = Color.red(pixel)
            val green = Color.green(pixel)
            val blue = Color.blue(pixel)
            if (alpha in 1..254 || (red > green + 35 && blue > green + 35)) {
                pixels[index] = Color.argb(alpha, 30, 33, 37)
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        if (top == 0) return bitmap
        return Bitmap.createBitmap(bitmap, 0, top, width, height - top).also { bitmap.recycle() }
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

    fun setRoomLighting(luminance: Float, warmth: Float) {
        roomLuminance = luminance.coerceIn(0f, 1f)
        roomWarmth = warmth.coerceIn(-1f, 1f)
        val brightness = 0.88f + roomLuminance * 0.24f
        val red = ((brightness + roomWarmth * 0.06f) * 255f).toInt().coerceIn(0, 255)
        val green = (brightness * 255f).toInt().coerceIn(0, 255)
        val blue = ((brightness - roomWarmth * 0.06f) * 255f).toInt().coerceIn(0, 255)
        pistolPaint.colorFilter = LightingColorFilter(Color.rgb(red, green, blue), Color.TRANSPARENT)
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
        drawPistol(canvas, w, h)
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

    private fun drawPistol(canvas: Canvas, w: Float, h: Float) {
        val now = android.os.SystemClock.elapsedRealtime()
        updateRecoilSpring(now)
        sensorLagX += ((parallaxX + gyroLagX).coerceIn(-18f, 18f) - sensorLagX) * 0.18f
        sensorLagY += ((parallaxY + gyroLagY).coerceIn(-18f, 18f) - sensorLagY) * 0.18f
        val breath = now / 1_800.0
        val swayX = sin(breath).toFloat() * 4f
        val swayY = sin(breath * 2.0).toFloat() * 4f
        val breathPitch = sin(breath * 1.6).toFloat() * 1.2f
        val breathYaw = sin(breath).toFloat() * 1.2f
        val reload = reloadPose(now)
        val aimScale = 1f - aimProgress
        val pose = Weapon3DPose(
            x = reload.x - 0.18f + aimScale * 0.18f + aimScale * swayX / w * 0.12f,
            y = reload.y + aimProgress * 0.08f + aimScale * swayY / h * 0.12f,
            z = reload.z + recoilZ,
            yaw = reload.yaw + aimScale * (6f + sensorYaw + breathYaw),
            pitch = reload.pitch + aimScale * (2f + sensorPitch + breathPitch) + recoilPitch,
            roll = reload.roll + aimScale * (4f + sensorRoll)
        )
        weapon3DRenderer?.updatePose(pose)
        val weaponX = w * (0.54f - aimProgress * 0.04f) + swayX
        val bottom = h + 95f
        val imageHeight = h * 0.56f
        val imageWidth = imageHeight * pistolBitmap.width / pistolBitmap.height
        val imageTop = bottom - imageHeight
        val muzzleX = width * 0.5f + imageWidth * (0.535f - 0.5f)
        val muzzleY = imageTop + imageHeight * 0.25f
        val shotAge = if (shotStartedAt == 0L) Long.MAX_VALUE else now - shotStartedAt
        if (weapon3DRenderer?.modelAvailable != true) {
            canvas.save()
            val pivotX = width * 0.5f
            val pivotY = height + 95f
            val reloadDip = (-reload.y - 0.22f) * h
            canvas.translate(
                weaponX - pivotX + sensorLagX,
                swayY + sensorLagY + recoilY + reloadDip
            )
            weaponCamera.save()
            weaponCamera.setLocation(0f, 0f, -18f)
            weaponCamera.rotateX(sensorPitch + breathPitch + recoilPitch + reload.pitch)
            weaponCamera.rotateY(sensorYaw + breathYaw + reload.yaw)
            weaponCamera.rotateZ(sensorRoll + reload.roll)
            weaponCamera.getMatrix(weaponMatrix)
            weaponCamera.restore()
            weaponMatrix.preTranslate(-pivotX, -pivotY)
            weaponMatrix.postTranslate(pivotX, pivotY)
            canvas.concat(weaponMatrix)
            canvas.scale(1f + recoilScale + reload.scale, 1f + recoilScale + reload.scale, pivotX, pivotY)
            val imageRect = RectF(
                pivotX - imageWidth * 0.5f,
                imageTop,
                pivotX + imageWidth * 0.5f,
                bottom
            )
            canvas.save()
            canvas.translate(10f, 14f)
            canvas.drawBitmap(pistolBitmap, null, imageRect, shadowPaint)
            canvas.restore()
            canvas.drawBitmap(pistolBitmap, null, imageRect, pistolPaint)
            drawWeaponLighting(canvas, imageRect)
            drawMagazine(canvas, imageRect, now)
            canvas.restore()
        }
        drawShell(canvas, now, muzzleX, muzzleY)
        if (shotAge <= 420L) drawMuzzleFlash(canvas, muzzleX, muzzleY, shotAge)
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
            step(recoilScale, recoilScaleVelocity, stepSeconds).also {
                recoilScale = it.first
                recoilScaleVelocity = it.second
            }
            step(recoilPitch, recoilPitchVelocity, stepSeconds).also {
                recoilPitch = it.first
                recoilPitchVelocity = it.second
            }
            step(recoilZ, recoilZVelocity, stepSeconds).also {
                recoilZ = it.first
                recoilZVelocity = it.second
            }
            step(recoilY, recoilYVelocity, stepSeconds).also {
                recoilY = it.first
                recoilYVelocity = it.second
            }
        }
    }

    private fun updateAimTransition(now: Long) {
        if (aimTransitionTarget != aiming || aimTransitionStartedAt == 0L) {
            aimTransitionTarget = aiming
            aimTransitionFrom = aimProgress
            aimTransitionStartedAt = now
        }
        val progress = ((now - aimTransitionStartedAt) / 140f).coerceIn(0f, 1f)
        val eased = progress * progress * (3f - 2f * progress)
        val target = if (aimTransitionTarget) 1f else 0f
        aimProgress = aimTransitionFrom + (target - aimTransitionFrom) * eased
    }

    private fun drawWeaponLighting(canvas: Canvas, rect: RectF) {
        lightingPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        lightingPaint.shader = android.graphics.LinearGradient(
            rect.left, rect.top + rect.height() * 0.76f,
            rect.left, rect.bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(24, 111, 69, 35), Color.argb(38, 80, 48, 26)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect.left, rect.top + rect.height() * 0.76f, rect.right, rect.bottom, lightingPaint)
        lightingPaint.shader = android.graphics.LinearGradient(
            rect.left + rect.width() * 0.47f, rect.top + rect.height() * 0.1f,
            rect.left + rect.width() * 0.51f, rect.top + rect.height() * 0.48f,
            intArrayOf(Color.TRANSPARENT, Color.argb(22, 235, 232, 215), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(
            rect.left + rect.width() * 0.43f, rect.top + rect.height() * 0.1f,
            rect.left + rect.width() * 0.55f, rect.top + rect.height() * 0.48f,
            lightingPaint
        )
        lightingPaint.shader = null
        lightingPaint.xfermode = null
    }

    private fun drawTacticalSleeves(canvas: Canvas, w: Float, h: Float, bottom: Float) {
        sleevePaint.shader = android.graphics.LinearGradient(
            0f, h * 0.48f, w * 0.45f, bottom,
            intArrayOf(
                Color.rgb(52, 57, 61), Color.rgb(23, 27, 31),
                Color.rgb(9, 12, 15), Color.rgb(30, 34, 37)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        leftSleevePath.reset()
        leftSleevePath.apply {
            moveTo(0f, bottom)
            lineTo(0f, h * 0.68f)
            cubicTo(w * 0.02f, h * 0.55f, w * 0.15f, h * 0.49f, w * 0.29f, h * 0.48f)
            cubicTo(w * 0.36f, h * 0.48f, w * 0.43f, h * 0.56f, w * 0.48f, h * 0.64f)
            cubicTo(w * 0.42f, h * 0.71f, w * 0.33f, h * 0.73f, w * 0.27f, h * 0.81f)
            lineTo(w * 0.29f, bottom)
            close()
        }
        rightSleevePath.reset()
        rightSleevePath.apply {
            moveTo(w, bottom)
            lineTo(w, h * 0.68f)
            cubicTo(w * 0.98f, h * 0.55f, w * 0.85f, h * 0.49f, w * 0.71f, h * 0.48f)
            cubicTo(w * 0.64f, h * 0.48f, w * 0.57f, h * 0.56f, w * 0.52f, h * 0.64f)
            cubicTo(w * 0.58f, h * 0.71f, w * 0.67f, h * 0.73f, w * 0.73f, h * 0.81f)
            lineTo(w * 0.71f, bottom)
            close()
        }
        sleevePaint.setShadowLayer(18f * density, 0f, -2f * density, Color.argb(150, 0, 0, 0))
        canvas.drawPath(leftSleevePath, sleevePaint)
        canvas.drawPath(rightSleevePath, sleevePaint)
        sleevePaint.clearShadowLayer()
        sleevePaint.shader = null
        sleevePaint.color = Color.rgb(10, 13, 16)
        canvas.drawRoundRect(w * 0.35f, h * 0.675f, w * 0.485f, h * 0.737f, 8f * density, 8f * density, sleevePaint)
        canvas.drawRoundRect(w * 0.515f, h * 0.675f, w * 0.65f, h * 0.737f, 8f * density, 8f * density, sleevePaint)
        sleevePaint.color = Color.argb(170, 104, 111, 116)
        sleevePaint.strokeWidth = 2f * density
        canvas.drawLine(w * 0.36f, h * 0.685f, w * 0.475f, h * 0.685f, sleevePaint)
        canvas.drawLine(w * 0.525f, h * 0.685f, w * 0.64f, h * 0.685f, sleevePaint)
        sleevePaint.color = Color.argb(105, 118, 124, 128)
        canvas.drawLine(w * 0.09f, h * 0.85f, w * 0.25f, h * 0.70f, sleevePaint)
        canvas.drawLine(w * 0.91f, h * 0.85f, w * 0.75f, h * 0.70f, sleevePaint)
        sleevePaint.color = Color.argb(70, 0, 0, 0)
        canvas.drawLine(w * 0.18f, h * 0.91f, w * 0.29f, h * 0.82f, sleevePaint)
        canvas.drawLine(w * 0.82f, h * 0.91f, w * 0.71f, h * 0.82f, sleevePaint)
    }

    private fun drawPistolBase(canvas: Canvas, cx: Float, bottom: Float, h: Float, recoil: Float) {
        val slideWidth = min(width * 0.17f, 74f * density)
        val slideTop = bottom - h * 0.54f + 12f * density * recoil
        val slideBottom = bottom - h * 0.14f + 12f * density * recoil
        fillPaint.shader = android.graphics.LinearGradient(
            cx - slideWidth / 2f, 0f, cx + slideWidth / 2f, 0f,
            intArrayOf(Color.rgb(7, 9, 11), Color.rgb(48, 53, 57), Color.rgb(20, 24, 28), Color.rgb(5, 7, 9)),
            floatArrayOf(0f, 0.22f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        val slide = RectF(cx - slideWidth / 2f, slideTop, cx + slideWidth / 2f, slideBottom)
        canvas.drawRoundRect(slide, 8f * density, 8f * density, fillPaint)
        fillPaint.shader = null
        fillPaint.color = Color.rgb(9, 11, 13)
        val frame = android.graphics.Path().apply {
            moveTo(cx - slideWidth * 0.39f, slideBottom - 8f * density)
            lineTo(cx + slideWidth * 0.39f, slideBottom - 8f * density)
            lineTo(cx + slideWidth * 0.34f, bottom - h * 0.025f)
            quadTo(cx, bottom + 12f * density, cx - slideWidth * 0.34f, bottom - h * 0.025f)
            close()
        }
        canvas.drawPath(frame, fillPaint)
        fillPaint.color = Color.rgb(27, 31, 35)
        val grip = RectF(cx - slideWidth * 0.33f, bottom - h * 0.19f, cx + slideWidth * 0.33f, bottom + 10f * density)
        canvas.drawRoundRect(grip, 7f * density, 7f * density, fillPaint)
        fillPaint.color = Color.argb(115, 3, 5, 7)
        for (index in 0..5) {
            val y = bottom - h * 0.17f + index * 9f * density
            canvas.drawLine(cx - slideWidth * 0.24f, y, cx + slideWidth * 0.24f, y - 2f * density, fillPaint)
        }
    }

    private fun drawGloves(canvas: Canvas, w: Float, h: Float) {
        val leftHand = android.graphics.Path().apply {
            moveTo(w * 0.34f, h * 0.71f)
            cubicTo(w * 0.38f, h * 0.69f, w * 0.43f, h * 0.70f, w * 0.47f, h * 0.74f)
            lineTo(w * 0.53f, h * 0.79f)
            cubicTo(w * 0.55f, h * 0.82f, w * 0.52f, h * 0.86f, w * 0.49f, h * 0.84f)
            lineTo(w * 0.43f, h * 0.80f)
            cubicTo(w * 0.44f, h * 0.85f, w * 0.42f, h * 0.89f, w * 0.39f, h * 0.87f)
            lineTo(w * 0.34f, h * 0.82f)
            cubicTo(w * 0.30f, h * 0.79f, w * 0.30f, h * 0.74f, w * 0.34f, h * 0.71f)
            close()
        }
        val rightHand = android.graphics.Path().apply {
            moveTo(w * 0.66f, h * 0.71f)
            cubicTo(w * 0.62f, h * 0.69f, w * 0.57f, h * 0.70f, w * 0.53f, h * 0.74f)
            lineTo(w * 0.47f, h * 0.79f)
            cubicTo(w * 0.45f, h * 0.82f, w * 0.48f, h * 0.86f, w * 0.51f, h * 0.84f)
            lineTo(w * 0.57f, h * 0.80f)
            cubicTo(w * 0.56f, h * 0.85f, w * 0.58f, h * 0.89f, w * 0.61f, h * 0.87f)
            lineTo(w * 0.66f, h * 0.82f)
            cubicTo(w * 0.70f, h * 0.79f, w * 0.70f, h * 0.74f, w * 0.66f, h * 0.71f)
            close()
        }
        fillPaint.shader = android.graphics.LinearGradient(
            0f, h * 0.70f, 0f, h * 0.90f,
            intArrayOf(Color.rgb(46, 49, 51), Color.rgb(9, 11, 13), Color.rgb(24, 27, 29)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawPath(leftHand, fillPaint)
        canvas.drawPath(rightHand, fillPaint)
        fillPaint.shader = null
        fillPaint.color = Color.rgb(14, 16, 18)
        for (finger in 0..2) {
            val y = h * (0.755f + finger * 0.033f)
            canvas.drawRoundRect(w * 0.405f, y, w * 0.49f, y + 10f * density, 5f * density, 5f * density, fillPaint)
            canvas.drawRoundRect(w * 0.51f, y, w * 0.595f, y + 10f * density, 5f * density, 5f * density, fillPaint)
        }
        fillPaint.color = Color.argb(150, 112, 116, 117)
        canvas.drawLine(w * 0.36f, h * 0.735f, w * 0.43f, h * 0.73f, fillPaint)
        canvas.drawLine(w * 0.64f, h * 0.735f, w * 0.57f, h * 0.73f, fillPaint)
        fillPaint.color = Color.argb(90, 0, 0, 0)
        for (knuckle in 0..2) {
            val x = w * (0.405f + knuckle * 0.027f)
            canvas.drawCircle(x, h * 0.76f, 3.5f * density, fillPaint)
            canvas.drawCircle(w - x, h * 0.76f, 3.5f * density, fillPaint)
        }
    }

    private fun drawPistolDetails(canvas: Canvas, cx: Float, bottom: Float, h: Float, recoil: Float) {
        val slideWidth = min(width * 0.17f, 74f * density)
        val slideTop = bottom - h * 0.54f + 12f * density * recoil
        val slideBottom = bottom - h * 0.14f + 12f * density * recoil
        fillPaint.color = Color.argb(135, 125, 132, 138)
        canvas.drawLine(cx - slideWidth * 0.39f, slideTop + 12f * density, cx - slideWidth * 0.39f, slideBottom - 18f * density, fillPaint)
        fillPaint.color = Color.argb(150, 3, 5, 7)
        for (index in 0..4) {
            val y = slideTop + h * 0.18f + index * 7f * density
            canvas.drawLine(cx - slideWidth * 0.37f, y, cx - slideWidth * 0.25f, y, fillPaint)
            canvas.drawLine(cx + slideWidth * 0.25f, y, cx + slideWidth * 0.37f, y, fillPaint)
        }
        fillPaint.color = Color.rgb(5, 7, 9)
        canvas.drawRoundRect(cx - slideWidth * 0.36f, slideBottom - 12f * density, cx - slideWidth * 0.14f, slideBottom + 2f * density, 3f * density, 3f * density, fillPaint)
        canvas.drawRoundRect(cx + slideWidth * 0.14f, slideBottom - 12f * density, cx + slideWidth * 0.36f, slideBottom + 2f * density, 3f * density, 3f * density, fillPaint)
        fillPaint.color = Color.rgb(13, 16, 18)
        canvas.drawRect(cx - slideWidth * 0.14f, slideBottom - 11f * density, cx + slideWidth * 0.14f, slideBottom + 1f * density, fillPaint)
        fillPaint.color = Color.rgb(46, 52, 56)
        canvas.drawRoundRect(cx - 8f * density, slideTop - 8f * density, cx + 8f * density, slideTop + 11f * density, 3f * density, 3f * density, fillPaint)
        canvas.drawRoundRect(cx - 17f * density, slideBottom - 5f * density, cx - 9f * density, slideBottom + 8f * density, 3f * density, 3f * density, fillPaint)
        canvas.drawRoundRect(cx + 9f * density, slideBottom - 5f * density, cx + 17f * density, slideBottom + 8f * density, 3f * density, 3f * density, fillPaint)
        fillPaint.color = Color.rgb(94, 255, 116)
        canvas.drawCircle(cx, slideTop + 1f * density, 2.4f * density, fillPaint)
        canvas.drawCircle(cx - 13f * density, slideBottom + 1f * density, 2.2f * density, fillPaint)
        canvas.drawCircle(cx + 13f * density, slideBottom + 1f * density, 2.2f * density, fillPaint)
    }

    private fun drawMagazine(canvas: Canvas, imageRect: RectF, now: Long) {
        if (!reloading || reloadStartedAt == 0L) return
        val elapsed = now - reloadStartedAt
        if (elapsed !in 0L..900L) return
        val drop = if (elapsed < 450L) {
            val t = (elapsed / 450f).coerceIn(0f, 1f)
            t * t * (3f - 2f * t)
        } else if (elapsed < 900L) {
            val t = ((elapsed - 450L) / 450f).coerceIn(0f, 1f)
            1f - t
        } else {
            0f
        }
        val scale = imageRect.height() / pistolBitmap.height
        val centerX = imageRect.left + imageRect.width() * 0.555f
        val magTop = imageRect.top + imageRect.height() * 0.69f + drop * 72f * density
        val magWidth = 15f * scale
        val magHeight = 46f * scale
        fillPaint.color = Color.rgb(5, 7, 9)
        canvas.drawRoundRect(centerX - magWidth / 2f, magTop, centerX + magWidth / 2f, magTop + magHeight, 3f * scale, 3f * scale, fillPaint)
        fillPaint.color = Color.rgb(106, 111, 114)
        canvas.drawRect(centerX - magWidth * 0.32f, magTop + 6f * scale, centerX + magWidth * 0.32f, magTop + 8f * scale, fillPaint)
    }

    private fun reloadPose(now: Long): WeaponPose {
        if (!reloading || reloadStartedAt == 0L) return WeaponPose()
        val elapsed = now - reloadStartedAt
        return when {
            elapsed < 450L -> {
                val t = (elapsed / 450f).coerceIn(0f, 1f)
                val eased = t * t * (3f - 2f * t)
                WeaponPose(y = -0.22f - 0.20f * eased, roll = 32f * eased, yaw = 22f * eased)
            }
            elapsed < 900L -> {
                val t = ((elapsed - 450L) / 450f).coerceIn(0f, 1f)
                val eased = t * t * (3f - 2f * t)
                val slap = sin(t * Math.PI).toFloat()
                WeaponPose(
                    y = -0.42f + 0.16f * eased - 0.012f * slap,
                    roll = 32f * (1f - eased),
                    yaw = 22f * (1f - eased)
                )
            }
            else -> {
                val t = ((elapsed - 900L) / 400f).coerceIn(0f, 1f)
                val rise = t * t * (3f - 2f * t)
                val rack = sin(t * Math.PI).toFloat()
                WeaponPose(
                    y = -0.26f + 0.04f * rise,
                    z = -0.65f + 0.06f * rack,
                    roll = 32f * (1f - rise),
                    yaw = 22f * (1f - rise),
                    pitch = 7f * rack
                )
            }
        }
    }

    private fun drawMuzzleFlash(canvas: Canvas, x: Float, y: Float, elapsed: Long) {
        if (elapsed <= 40L) {
            val visibility = 1f - elapsed / 40f
            val radius = 36f * density
            fillPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            fillPaint.shader = RadialGradient(
                x, y, radius,
                intArrayOf(
                    Color.argb((240 * visibility).toInt(), 255, 255, 245),
                    Color.argb((190 * visibility).toInt(), 255, 191, 88),
                    Color.argb((70 * visibility).toInt(), 255, 112, 25),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, radius, fillPaint)
            fillPaint.shader = null
            fillPaint.color = Color.argb((245 * visibility).toInt(), 255, 255, 250)
            canvas.drawCircle(x, y, 5f * density * visibility, fillPaint)
            fillPaint.xfermode = null
        }
        if (elapsed <= 420L) {
            val progress = ((elapsed - 20L).coerceAtLeast(0L) / 400f).coerceIn(0f, 1f)
            val smokeX = x + progress * 8f * density
            val smokeY = y - progress * 34f * density
            fillPaint.shader = RadialGradient(
                smokeX, smokeY, (9f + progress * 18f) * density,
                intArrayOf(
                    Color.argb((40 * (1f - progress)).toInt(), 215, 220, 222),
                    Color.argb((16 * (1f - progress)).toInt(), 167, 176, 181),
                    Color.TRANSPARENT
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(smokeX, smokeY, (9f + progress * 18f) * density, fillPaint)
            fillPaint.shader = null
        }
    }

    private fun drawShell(canvas: Canvas, now: Long, x: Float, y: Float) {
        if (shellStartedAt == 0L) return
        val elapsed = now - shellStartedAt
        if (elapsed !in 0L..420L) return
        val seconds = elapsed / 1000f
        val shellX = x + shellDirection * (24f * density + seconds * 140f * density)
        val shellY = y - seconds * 185f * density + seconds * seconds * 250f * density
        canvas.save()
        canvas.rotate(shellDirection * elapsed * 1.2f, shellX, shellY)
        fillPaint.color = Color.rgb(209, 152, 47)
        canvas.drawRoundRect(shellX - 3f * density, shellY - 8f * density, shellX + 3f * density, shellY + 8f * density, 2f * density, 2f * density, fillPaint)
        fillPaint.color = Color.rgb(255, 218, 106)
        canvas.drawCircle(shellX, shellY - 6f * density, 2f * density, fillPaint)
        canvas.restore()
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
        recoilScale = (recoilScale + 0.14f).coerceAtMost(0.28f)
        recoilPitch = (recoilPitch + 11f).coerceAtMost(22f)
        recoilZ = (recoilZ + 0.08f).coerceAtMost(0.16f)
        recoilY = (recoilY - 24f).coerceAtLeast(-48f)
        shotStartedAt = now
        shellStartedAt = now
        shellDirection = 1f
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
        invalidate()
        reloadRunnable?.let(ui::removeCallbacks)
        reloadFeedbackRunnable?.let(ui::removeCallbacks)
        reloadFeedbackRunnable = Runnable {
            if (reloading) listener.onReloadFeedback()
        }.also { ui.postDelayed(it, 650L) }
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
        recoilScale = 0f
        recoilScaleVelocity = 0f
        recoilPitch = 0f
        recoilPitchVelocity = 0f
        recoilZ = 0f
        recoilZVelocity = 0f
        recoilY = 0f
        recoilYVelocity = 0f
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
