package com.lightwars.pistol

import android.content.Context
import android.util.Log
import android.widget.FrameLayout
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import java.io.IOException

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
        if (!hasBundledModel()) {
            Log.w(TAG, "Bundled tactical pistol GLB is unavailable; using the first-person pistol image.")
        } else {
            try {
                val scene = SceneView(context, isOpaque = false)
                sceneView = scene
                val model = scene.modelLoader.createModelInstance(MODEL_PATH)
                val node = ModelNode(model, scaleToUnits = 0.36f).apply {
                    position = Position(x = 0.18f, y = -0.22f, z = -0.65f)
                }
                pistolNode = node
                scene.addChildNode(node)
                addView(scene, FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                ))
            } catch (error: Exception) {
                Log.w(TAG, "Tactical pistol GLB could not be loaded; using the first-person pistol image.", error)
                sceneView?.destroy()
                sceneView = null
                pistolNode = null
            }
        }
    }

    fun updatePose(pose: Weapon3DPose) {
        val node = pistolNode ?: return
        node.position = Position(x = pose.x, y = pose.y, z = pose.z)
        node.rotation = Rotation(x = pose.pitch, y = pose.yaw, z = pose.roll)
    }

    override fun onDetachedFromWindow() {
        sceneView?.destroy()
        sceneView = null
        pistolNode = null
        super.onDetachedFromWindow()
    }

    private fun hasBundledModel(): Boolean = try {
        context.assets.open(MODEL_PATH).use { }
        true
    } catch (_: IOException) {
        false
    }

    private companion object {
        const val TAG = "Weapon3DRenderer"
        const val MODEL_PATH = "models/tactical_pistol.glb"
    }
}
