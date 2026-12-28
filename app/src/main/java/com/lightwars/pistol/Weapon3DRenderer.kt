package com.lightwars.pistol

import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.widget.FrameLayout
import com.google.android.filament.IndirectLight
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode

data class Weapon3DPose(
    val x: Float,
    val y: Float,
    val z: Float,
    val yaw: Float,
    val pitch: Float,
    val roll: Float
)

class Weapon3DRenderer(context: Context) : FrameLayout(context) {
    private var sceneView: SceneView? = null
    private var pistolNode: ModelNode? = null
    private var modelCenterOffset = Position()

    val modelAvailable: Boolean
        get() = pistolNode != null

    init {
        try {
            val scene = SceneView(context, isOpaque = false)
            sceneView = scene
            scene.setZOrderOnTop(false)
            scene.setZOrderMediaOverlay(true)
            scene.holder.setFormat(PixelFormat.TRANSLUCENT)
            scene.renderer.clearOptions = scene.renderer.clearOptions.apply {
                clear = true
                clearColor = floatArrayOf(0f, 0f, 0f, 0f)
            }
            scene.skybox = null
            scene.mainLightNode?.apply {
                intensity = MAIN_LIGHT_INTENSITY
                lightDirection = Direction(x = -0.35f, y = -0.65f, z = -0.68f)
            }
            val fill = IndirectLight.Builder()
                .irradiance(1, floatArrayOf(0.25f, 0.25f, 0.25f))
                .intensity(INDIRECT_LIGHT_INTENSITY)
                .build(scene.engine)
            scene.environment = scene.environmentLoader.createEnvironment(indirectLight = fill)
            val model = scene.modelLoader.createModelInstance(MODEL_PATH)
            val node = ModelNode(model, autoAnimate = false, scaleToUnits = MODEL_LONGEST_DIMENSION).apply {
                val modelCenter = center
                val unitScale = scale.x
                modelCenterOffset = Position(
                    x = -modelCenter.x * unitScale,
                    y = -modelCenter.y * unitScale,
                    z = -modelCenter.z * unitScale
                )
                position = Position(
                    x = DEFAULT_X + modelCenterOffset.x,
                    y = DEFAULT_Y + modelCenterOffset.y,
                    z = DEFAULT_Z + modelCenterOffset.z
                )
                rotation = Rotation(y = DEFAULT_YAW)
            }
            pistolNode = node
            scene.addChildNode(node)
            addView(scene, FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ))
        } catch (error: Exception) {
            Log.e(TAG, "Required tactical pistol GLB could not be loaded.", error)
            destroyScene()
        }
    }

    fun updatePose(pose: Weapon3DPose) {
        val node = pistolNode ?: return
        node.position = Position(
            x = pose.x + modelCenterOffset.x,
            y = pose.y + modelCenterOffset.y,
            z = pose.z + modelCenterOffset.z
        )
        node.rotation = Rotation(x = pose.pitch, y = pose.yaw, z = pose.roll)
    }

    fun playFireAnimation() {
        val node = pistolNode ?: return
        if (node.animationCount == 0) return
        node.playAnimation("FireSlide", loop = false)
        node.playAnimation("ShellEject", loop = false)
        node.playAnimation("GoldenTracer", loop = false)
        node.playAnimation("MuzzleFlash", loop = false)
        node.playAnimation("MuzzleSmoke", loop = false)
    }

    fun playReloadAnimation() {
        val node = pistolNode ?: return
        if (node.animationCount == 0) return
        node.playAnimation("ReloadMagazine", loop = false)
        node.playAnimation("ReloadSupportHand", loop = false)
        node.playAnimation("ReloadSlideRack", loop = false)
    }

    override fun onDetachedFromWindow() {
        destroyScene()
        super.onDetachedFromWindow()
    }

    private fun destroyScene() {
        sceneView?.destroy()
        sceneView = null
        pistolNode = null
        modelCenterOffset = Position()
    }

    private companion object {
        const val TAG = "Weapon3DRenderer"
        const val MODEL_PATH = "models/tactical_pistol.glb"
        const val MODEL_LONGEST_DIMENSION = 0.42f
        const val DEFAULT_X = 0.14f
        const val DEFAULT_Y = -0.18f
        const val DEFAULT_Z = -0.52f
        const val DEFAULT_YAW = 6f
        const val MAIN_LIGHT_INTENSITY = 110_000f
        const val INDIRECT_LIGHT_INTENSITY = 20_000f
    }
}
