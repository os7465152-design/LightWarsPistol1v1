package com.lightwars.pistol

import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class Weapon3DRenderer : GLSurfaceView.Renderer {
    data class Pose(
        val aim: Float = 0f,
        val motionX: Float = 0f,
        val motionY: Float = 0f,
        val pitch: Float = 0f,
        val yaw: Float = 0f,
        val roll: Float = 0f,
        val shotAt: Long = 0L,
        val reloadAt: Long = 0L,
        val luminance: Float = 0.5f,
        val warmth: Float = 0f
    )

    @Volatile private var pose = Pose()
    private var program = 0
    private var positionLocation = 0
    private var normalLocation = 0
    private var mvpLocation = 0
    private var modelLocation = 0
    private var colorLocation = 0
    private var lightLocation = 0
    private var warmthLocation = 0
    private var emissiveLocation = 0
    private lateinit var cube: Mesh
    private lateinit var sphere: Mesh
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val root = FloatArray(16)
    private val model = FloatArray(16)
    private val world = FloatArray(16)
    private val mvp = FloatArray(16)
    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var smoothedAim = 0f
    private var previousFrameNanos = 0L
    private val steel = floatArrayOf(0.35f, 0.39f, 0.43f, 1f)
    private val darkSteel = floatArrayOf(0.10f, 0.12f, 0.14f, 1f)
    private val polymer = floatArrayOf(0.045f, 0.055f, 0.062f, 1f)
    private val glove = floatArrayOf(0.025f, 0.031f, 0.034f, 1f)
    private val darkGlove = floatArrayOf(0.018f, 0.022f, 0.024f, 1f)
    private val cuff = floatArrayOf(0.045f, 0.052f, 0.057f, 1f)
    private val tritium = FloatArray(4) { 1f }
    private val brass = floatArrayOf(0.79f, 0.48f, 0.12f, 1f)
    private val flash = floatArrayOf(1f, 0.74f, 0.31f, 0.92f)
    private val smoke = floatArrayOf(0.56f, 0.61f, 0.63f, 0.15f)

    fun updatePose(value: Pose) {
        pose = value
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        program = linkProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
        normalLocation = GLES20.glGetAttribLocation(program, "aNormal")
        mvpLocation = GLES20.glGetUniformLocation(program, "uMvp")
        modelLocation = GLES20.glGetUniformLocation(program, "uModel")
        colorLocation = GLES20.glGetUniformLocation(program, "uColor")
        lightLocation = GLES20.glGetUniformLocation(program, "uLight")
        warmthLocation = GLES20.glGetUniformLocation(program, "uWarmth")
        emissiveLocation = GLES20.glGetUniformLocation(program, "uEmissive")
        cube = createCube()
        sphere = createSphere()
        Matrix.setLookAtM(view, 0, 0f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
        Matrix.perspectiveM(projection, 0, 48f, surfaceWidth.toFloat() / surfaceHeight, 0.08f, 20f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val state = pose
        val nowNanos = System.nanoTime()
        val dt = if (previousFrameNanos == 0L) 0f else
            ((nowNanos - previousFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        previousFrameNanos = nowNanos
        smoothedAim += (state.aim - smoothedAim) * (1f - kotlin.math.exp(-dt * 9f))

        val elapsed = nowNanos / 1_000_000_000f
        val breath = sin(elapsed * 1.1f)
        val figureEight = sin(elapsed * 0.55f) * 0.018f
        val kick = springKick(state.shotAt)
        val reloadAge = if (state.reloadAt == 0L) Long.MAX_VALUE else
            (android.os.SystemClock.elapsedRealtime() - state.reloadAt).coerceAtLeast(0L)

        Matrix.setIdentityM(root, 0)
        Matrix.translateM(
            root, 0,
            0.10f * (1f - smoothedAim) + state.motionX / surfaceWidth * 2f + figureEight,
            -0.42f + smoothedAim * 0.11f - state.motionY / surfaceHeight * 2f -
                breath * 0.012f - kick.first * 0.02f,
            -2.25f + smoothedAim * 0.12f + kick.second
        )
        Matrix.rotateM(root, 0, state.pitch + breath * 1.2f + kick.first * 12f, 1f, 0f, 0f)
        Matrix.rotateM(root, 0, state.yaw + figureEight * 30f, 0f, 1f, 0f)
        Matrix.rotateM(root, 0, state.roll, 0f, 0f, 1f)
        Matrix.rotateM(root, 0, -5f * (1f - smoothedAim), 0f, 1f, 0f)

        drawWeapon(state, reloadAge)
    }

    private fun drawWeapon(state: Pose, reloadAge: Long) {
        val reloadT = if (reloadAge <= 1_350L) reloadAge / 1_350f else 0f
        val cant = if (reloadAge < 450L) -reloadT * 34f else if (reloadAge < 900L) {
            -34f * (1f - (reloadAge - 450L) / 450f)
        } else 0f
        val reloadYaw = if (reloadAge < 450L) reloadT * 24f else if (reloadAge < 900L) {
            24f * (1f - (reloadAge - 450L) / 450f)
        } else 0f
        val reloadY = when {
            reloadAge < 450L -> -reloadAge / 450f * 0.32f
            reloadAge < 900L -> -0.32f + (reloadAge - 450L) / 450f * 0.16f
            reloadAge < 1_350L -> -0.16f * (1f - (reloadAge - 900L) / 450f)
            else -> 0f
        }
        val slideAge = if (state.shotAt == 0L) Long.MAX_VALUE else
            (android.os.SystemClock.elapsedRealtime() - state.shotAt).coerceAtLeast(0L)
        val slideBack = if (slideAge <= 65L) 0.19f * (1f - slideAge / 65f) else 0f
        val rackPull = if (reloadAge in 900L..1_350L) {
            val t = (reloadAge - 900L) / 450f
            if (t < 0.45f) 0.21f * (t / 0.45f) else 0.21f * (1f - (t - 0.45f) / 0.55f)
        } else 0f

        Matrix.translateM(root, 0, 0f, reloadY, 0f)
        Matrix.rotateM(root, 0, cant, 0f, 0f, 1f)
        Matrix.rotateM(root, 0, reloadYaw, 0f, 1f, 0f)

        part(cube, 0f, 0.06f, -0.34f + slideBack + rackPull, 0.205f, 0.16f, 0.66f, steel, 0f, 0f, 0f, state)
        part(cube, 0f, -0.095f, -0.24f, 0.15f, 0.105f, 0.49f, polymer, 0f, 0f, 0f, state)
        part(cube, 0f, -0.34f, -0.02f, 0.135f, 0.31f, 0.18f, polymer, -12f, 0f, 0f, state)
        part(cube, 0f, 0.01f, -0.97f, 0.056f, 0.056f, 0.25f, darkSteel, 0f, 0f, 0f, state)
        part(cube, 0f, 0.01f, -1.19f, 0.075f, 0.075f, 0.018f, darkSteel, 0f, 0f, 0f, state)
        part(cube, 0f, -0.06f, -0.49f, 0.16f, 0.035f, 0.12f, darkSteel, 0f, 0f, 0f, state)
        part(cube, 0f, 0.158f, -0.79f, 0.026f, 0.024f, 0.035f, darkSteel, 0f, 0f, 0f, state)

        val glow = 0.55f + 0.25f * state.luminance
        tritium[0] = 0.5f * glow
        tritium[1] = 0.95f * glow
        tritium[2] = 0.6f * glow
        part(sphere, 0f, 0.19f, -0.78f, 0.025f, 0.02f, 0.025f, tritium, 0f, 0f, 0f, state, emissive = 0.8f)
        part(sphere, -0.115f, 0.142f, -0.02f, 0.018f, 0.018f, 0.018f, tritium, 0f, 0f, 0f, state, emissive = 0.65f)
        part(sphere, 0.115f, 0.142f, -0.02f, 0.018f, 0.018f, 0.018f, tritium, 0f, 0f, 0f, state, emissive = 0.65f)

        val magDrop = when {
            reloadAge < 450L -> reloadAge / 450f
            reloadAge < 900L -> 1f - (reloadAge - 450L) / 450f
            else -> 0f
        }
        val magSlap = if (reloadAge in 450L..900L) {
            val t = (reloadAge - 450L) / 450f
            (1f - t) * (1f - t)
        } else 0f
        val magOffset = -magDrop * 0.40f + magSlap * 0.16f
        part(cube, 0f, -0.43f + magOffset, -0.01f, 0.10f, 0.22f, 0.11f, darkSteel, 0f, 0f, 0f, state)
        part(cube, 0f, -0.40f + magOffset, -0.01f, 0.084f, 0.15f, 0.085f, polymer, 0f, 0f, 0f, state)

        drawHandsAndCuffs(state, reloadAge, glove, cuff)
        drawSlideDetails(state, slideBack + rackPull, darkSteel)
        drawShell(state, slideAge)
        drawMuzzleEffects(state, slideAge)
    }

    private fun drawHandsAndCuffs(state: Pose, reloadAge: Long, glove: FloatArray, cuff: FloatArray) {
        part(cube, 0.40f, -0.91f, -0.90f, 0.33f, 0.44f, 0.50f, cuff, -8f, 0f, -7f, state)
        part(cube, -0.40f, -0.91f, -0.90f, 0.33f, 0.44f, 0.50f, cuff, -8f, 0f, 7f, state)
        part(cube, 0.22f, -0.53f, -0.27f, 0.16f, 0.14f, 0.28f, glove, -16f, -8f, 10f, state)
        part(sphere, 0.21f, -0.48f, -0.31f, 0.16f, 0.105f, 0.16f, glove, 0f, 0f, 0f, state)
        for (finger in 0..3) {
            val x = 0.105f + finger * 0.067f
            val y = -0.43f - finger * 0.025f
            part(cube, x, y, -0.44f, 0.052f, 0.047f, 0.20f, glove, 4f, 0f, 0f, state)
            part(sphere, x, y, -0.53f, 0.052f, 0.046f, 0.056f, darkGlove, 0f, 0f, 0f, state)
        }
        part(cube, 0.12f, -0.36f, -0.30f, 0.17f, 0.048f, 0.08f, glove, -28f, 0f, -18f, state)
        part(sphere, -0.20f, -0.30f, -0.57f, 0.17f, 0.09f, 0.21f, glove, -18f, 14f, 0f, state)
        val leftReach = when {
            reloadAge in 450L..900L -> 0.36f * ((reloadAge - 450L) / 450f)
            reloadAge in 900L..1_350L -> 0.32f
            else -> 0f
        }
        val magInsert = if (reloadAge in 450L..900L) {
            ((reloadAge - 450L) / 450f).coerceIn(0f, 1f)
        } else 0f
        val rackReach = if (reloadAge in 900L..1_350L) {
            ((reloadAge - 900L) / 450f).coerceIn(0f, 1f)
        } else 0f
        val handY = -0.42f + 0.16f * magInsert + 0.34f * rackReach
        val handZ = -0.70f - 0.16f * rackReach
        part(cube, -0.20f + leftReach, handY, handZ, 0.17f, 0.085f, 0.23f, glove, -14f, 8f, -8f, state)
        part(sphere, -0.15f + leftReach, handY + 0.03f, handZ + 0.10f, 0.15f, 0.09f, 0.13f, glove, 0f, 0f, 0f, state)
        for (finger in 0..3) {
            val x = -0.29f + leftReach + finger * 0.07f
            part(cube, x, -0.18f + 0.34f * rackReach, -0.84f - 0.16f * rackReach, 0.038f, 0.036f, 0.19f, glove, -12f, 0f, 0f, state)
            part(sphere, x, -0.18f + 0.34f * rackReach, -0.91f - 0.16f * rackReach, 0.039f, 0.036f, 0.045f, darkGlove, 0f, 0f, 0f, state)
        }
        part(cube, -0.03f + leftReach, -0.30f + 0.34f * rackReach, -0.77f - 0.16f * rackReach, 0.12f, 0.043f, 0.07f, glove, 12f, 0f, 22f, state)
    }

    private fun drawSlideDetails(state: Pose, slideBack: Float, steel: FloatArray) {
        for (groove in 0..4) {
            part(cube, -0.174f, 0.07f, -0.15f + groove * 0.075f + slideBack, 0.012f, 0.105f, 0.018f, steel, 0f, 0f, 0f, state)
            part(cube, 0.174f, 0.07f, -0.15f + groove * 0.075f + slideBack, 0.012f, 0.105f, 0.018f, steel, 0f, 0f, 0f, state)
        }
    }

    private fun drawShell(state: Pose, slideAge: Long) {
        if (slideAge !in 0L..650L) return
        val t = slideAge / 1_000f
        part(
            cube, 0.38f + t * 0.42f, 0.10f + t * 0.45f - t * t * 0.65f,
            -0.22f + t * 0.25f, 0.035f, 0.035f, 0.10f, brass,
            t * 900f, 0f, t * 1_300f, state
        )
    }

    private fun drawMuzzleEffects(state: Pose, slideAge: Long) {
        val flashAge = if (state.shotAt == 0L) Long.MAX_VALUE else
            (android.os.SystemClock.elapsedRealtime() - state.shotAt).coerceAtLeast(0L)
        if (flashAge <= 40L) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            flash[3] = 0.92f * (1f - flashAge / 40f)
            part(sphere, 0f, 0.04f, -1.42f, 0.13f, 0.13f, 0.18f, flash, 0f, 0f, 0f, state, emissive = 1f)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
        if (flashAge <= 420L) {
            val t = ((flashAge - 40L).coerceAtLeast(0L) / 420f).coerceIn(0f, 1f)
            smoke[3] = 0.15f * (1f - t)
            part(sphere, t * 0.05f, 0.04f + t * 0.22f, -1.48f - t * 0.18f,
                0.08f + t * 0.10f, 0.08f + t * 0.10f, 0.08f + t * 0.10f,
                smoke, 0f, 0f, 0f, state)
        }
    }

    private fun part(
        mesh: Mesh,
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        color: FloatArray,
        rx: Float, ry: Float, rz: Float,
        state: Pose,
        emissive: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (rx != 0f) Matrix.rotateM(model, 0, rx, 1f, 0f, 0f)
        if (ry != 0f) Matrix.rotateM(model, 0, ry, 0f, 1f, 0f)
        if (rz != 0f) Matrix.rotateM(model, 0, rz, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        Matrix.multiplyMM(world, 0, root, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, viewProjection, 0, world, 0)
        GLES20.glUniformMatrix4fv(mvpLocation, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(modelLocation, 1, false, world, 0)
        GLES20.glUniform4fv(colorLocation, 1, color, 0)
        GLES20.glUniform3f(lightLocation, 0.25f + state.luminance * 0.55f, 0.68f, 0.56f)
        GLES20.glUniform1f(warmthLocation, state.warmth)
        GLES20.glUniform1f(emissiveLocation, emissive)
        mesh.draw(positionLocation, normalLocation)
    }

    private data class Mesh(val vertices: FloatBuffer, val vertexCount: Int) {
        fun draw(positionAttribute: Int, normalAttribute: Int) {
            vertices.position(0)
            GLES20.glEnableVertexAttribArray(positionAttribute)
            GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, 24, vertices)
            vertices.position(3)
            GLES20.glEnableVertexAttribArray(normalAttribute)
            GLES20.glVertexAttribPointer(normalAttribute, 3, GLES20.GL_FLOAT, false, 24, vertices)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
            GLES20.glDisableVertexAttribArray(positionAttribute)
            GLES20.glDisableVertexAttribArray(normalAttribute)
        }
    }

    private fun createCube(): Mesh {
        val faces = arrayOf(
            floatArrayOf(0f, 0f, 1f, -1f,-1f,1f, 1f,-1f,1f, 1f,1f,1f, -1f,-1f,1f, 1f,1f,1f, -1f,1f,1f),
            floatArrayOf(0f, 0f,-1f, 1f,-1f,-1f, -1f,-1f,-1f, -1f,1f,-1f, 1f,-1f,-1f, -1f,1f,-1f, 1f,1f,-1f),
            floatArrayOf(-1f,0f,0f, -1f,-1f,-1f, -1f,-1f,1f, -1f,1f,1f, -1f,-1f,-1f, -1f,1f,1f, -1f,1f,-1f),
            floatArrayOf(1f,0f,0f, 1f,-1f,1f, 1f,-1f,-1f, 1f,1f,-1f, 1f,-1f,1f, 1f,1f,-1f, 1f,1f,1f),
            floatArrayOf(0f,1f,0f, -1f,1f,1f, 1f,1f,1f, 1f,1f,-1f, -1f,1f,1f, 1f,1f,-1f, -1f,1f,-1f),
            floatArrayOf(0f,-1f,0f, -1f,-1f,-1f, 1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,1f)
        )
        val data = ArrayList<Float>(36 * 6)
        for (face in faces) {
            val nx = face[0]; val ny = face[1]; val nz = face[2]
            for (i in 3 until face.size step 3) {
                data.add(face[i]); data.add(face[i + 1]); data.add(face[i + 2])
                data.add(nx); data.add(ny); data.add(nz)
            }
        }
        return mesh(data.toFloatArray())
    }

    private fun createSphere(): Mesh {
        val data = ArrayList<Float>()
        val latitudes = 8
        val longitudes = 12
        for (lat in 0 until latitudes) {
            val lat0 = -Math.PI / 2 + Math.PI * lat / latitudes
            val lat1 = -Math.PI / 2 + Math.PI * (lat + 1) / latitudes
            for (lon in 0 until longitudes) {
                val lon0 = 2 * Math.PI * lon / longitudes
                val lon1 = 2 * Math.PI * (lon + 1) / longitudes
                val a = sphereVertex(lat0, lon0)
                val b = sphereVertex(lat1, lon0)
                val c = sphereVertex(lat1, lon1)
                val d = sphereVertex(lat0, lon1)
                for (vertex in arrayOf(a, b, c, a, c, d)) {
                    data.add(vertex[0]); data.add(vertex[1]); data.add(vertex[2])
                    data.add(vertex[0]); data.add(vertex[1]); data.add(vertex[2])
                }
            }
        }
        return mesh(data.toFloatArray())
    }

    private fun sphereVertex(latitude: Double, longitude: Double): FloatArray {
        val cosLatitude = cos(latitude).toFloat()
        return floatArrayOf(
            cosLatitude * cos(longitude).toFloat(),
            sin(latitude).toFloat(),
            cosLatitude * sin(longitude).toFloat()
        )
    }

    private fun mesh(data: FloatArray): Mesh {
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(data).position(0)
        return Mesh(buffer, data.size / 6)
    }

    private fun linkProgram(vertexSource: String, fragmentSource: String): Int {
        fun compile(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) {
                "Weapon shader compilation failed: ${GLES20.glGetShaderInfoLog(shader)}"
            }
            return shader
        }
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val linked = GLES20.glCreateProgram()
        GLES20.glAttachShader(linked, vertex)
        GLES20.glAttachShader(linked, fragment)
        GLES20.glLinkProgram(linked)
        val status = IntArray(1)
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "Weapon shader link failed: ${GLES20.glGetProgramInfoLog(linked)}"
        }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return linked
    }

    private fun springKick(shotAt: Long): Pair<Float, Float> {
        if (shotAt == 0L) return 0f to 0f
        val elapsed = (android.os.SystemClock.elapsedRealtime() - shotAt).coerceAtLeast(0L)
        if (elapsed >= 300L) return 0f to 0f
        val t = elapsed / 1_000f
        val envelope = (1f + 18f * t) * kotlin.math.exp(-18f * t)
        return envelope to (0.20f * envelope)
    }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            varying vec3 vPosition;
            void main() {
                vec4 world = uModel * vec4(aPosition, 1.0);
                vPosition = world.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLight;
            uniform float uWarmth;
            uniform float uEmissive;
            varying vec3 vNormal;
            varying vec3 vPosition;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 lightDir = normalize(vec3(-0.35, 0.72, 0.65));
                vec3 viewDir = normalize(-vPosition);
                float diffuse = max(dot(n, lightDir), 0.0);
                float specular = pow(max(dot(reflect(-lightDir, n), viewDir), 0.0), 30.0);
                float rim = pow(1.0 - max(dot(n, viewDir), 0.0), 2.2);
                vec3 warm = vec3(1.0 + uWarmth * 0.08, 1.0, 1.0 - uWarmth * 0.08);
                vec3 lit = uColor.rgb * (0.24 + diffuse * uLight.x) * warm;
                lit += vec3(0.48, 0.58, 0.67) * specular * 0.72;
                lit += vec3(0.24, 0.62, 0.52) * rim * 0.28;
                lit += uColor.rgb * uEmissive;
                gl_FragColor = vec4(lit, uColor.a);
            }
        """
    }
}

class Weapon3DSurfaceView(context: android.content.Context, val weaponRenderer: Weapon3DRenderer) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderMediaOverlay(true)
        setRenderer(weaponRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        isClickable = false
        isFocusable = false
    }
}
