package com.lightwars.pistol

import android.content.Context
import android.util.Log
import android.widget.FrameLayout
import io.github.sceneview.SceneView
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

    val modelAvailable: Boolean
        get() = pistolNode != null

    init {
        try {
            val scene = SceneView(context, isOpaque = false)
            sceneView = scene
            val model = scene.modelLoader.createModelInstance(MODEL_PATH)
            val node = ModelNode(model, autoAnimate = false, scaleToUnits = 0.36f).apply {
                position = Position(x = 0.16f, y = -0.22f, z = -0.62f)
            }
            pistolNode = node
            scene.addChildNode(node)
            addView(scene, FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ))
        } catch (error: Exception) {
            Log.e(TAG, "Required tactical pistol GLB could not be loaded.", error)
            sceneView?.destroy()
            sceneView = null
            pistolNode = null
        }
    }

    fun updatePose(pose: Weapon3DPose) {
        val node = pistolNode ?: return
        node.position = Position(x = pose.x, y = pose.y, z = pose.z)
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
        sceneView?.destroy()
        sceneView = null
        pistolNode = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAG = "Weapon3DRenderer"
        const val MODEL_PATH = "models/tactical_pistol.glb"
    }
}
