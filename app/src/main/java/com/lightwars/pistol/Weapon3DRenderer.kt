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
import io.github.sceneview.math.Size
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.CylinderNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.Node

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
    private var pistolNode: Node? = null
    private var modelCenterOffset = Position()
    private var loadedModelNode: ModelNode? = null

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
            try {
                val model = scene.modelLoader.createModelInstance(MODEL_PATH)
                val node = ModelNode(
                    model,
                    autoAnimate = false,
                    scaleToUnits = MODEL_LONGEST_DIMENSION
                ).apply {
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
                    parent = scene.cameraNode
                }
                loadedModelNode = node
                pistolNode = node
            } catch (error: Exception) {
                Log.e(TAG, "Tactical pistol GLB could not be loaded; creating a procedural pistol.", error)
                pistolNode = createProceduralPistol(scene).apply {
                    position = Position(x = DEFAULT_X, y = DEFAULT_Y, z = DEFAULT_Z)
                    rotation = Rotation(y = DEFAULT_YAW)
                    parent = scene.cameraNode
                }
            }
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
        val node = loadedModelNode ?: return
        if (node.animationCount == 0) return
        node.playAnimation("FireSlide", loop = false)
        node.playAnimation("ShellEject", loop = false)
        node.playAnimation("GoldenTracer", loop = false)
        node.playAnimation("MuzzleFlash", loop = false)
        node.playAnimation("MuzzleSmoke", loop = false)
    }

    fun playReloadAnimation() {
        val node = loadedModelNode ?: return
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
        pistolNode?.destroy()
        sceneView?.destroy()
        sceneView = null
        pistolNode = null
        loadedModelNode = null
        modelCenterOffset = Position()
    }

    private fun createProceduralPistol(scene: SceneView): Node {
        val engine = scene.engine
        val steel = scene.materialLoader.createColorInstance(0xff626b72.toInt(), 0.88f, 0.28f)
        val polymer = scene.materialLoader.createColorInstance(0xff171c20.toInt(), 0.05f, 0.62f)
        val grip = scene.materialLoader.createColorInstance(0xff101416.toInt(), 0.0f, 0.82f)
        val tritium = scene.materialLoader.createColorInstance(0xff56ff64.toInt(), 0.0f, 0.25f)
        val root = Node(engine)
        fun cube(size: Size, position: Position, material: com.google.android.filament.MaterialInstance) {
            CubeNode(engine, size = size, materialInstance = material).apply {
                this.position = position
                parent = root
            }
        }
        cube(Size(0.17f, 0.075f, 0.31f), Position(0f, 0f, -0.13f), steel)
        cube(Size(0.135f, 0.075f, 0.22f), Position(0f, -0.058f, -0.095f), polymer)
        cube(Size(0.095f, 0.18f, 0.105f), Position(0f, -0.13f, 0.035f), grip)
        CylinderNode(
            engine,
            radius = 0.021f,
            height = 0.25f,
            materialInstance = steel
        ).apply {
            position = Position(0f, 0f, -0.30f)
            rotation = Rotation(x = 90f)
            parent = root
        }
        cube(Size(0.065f, 0.025f, 0.035f), Position(0f, 0.05f, 0.005f), polymer)
        cube(Size(0.04f, 0.025f, 0.025f), Position(0f, 0.05f, -0.265f), polymer)
        cube(Size(0.012f, 0.008f, 0.01f), Position(0f, 0.066f, -0.265f), tritium)
        return root
    }

    private companion object {
        const val TAG = "Weapon3DRenderer"
        const val MODEL_PATH = "models/tactical_pistol.glb"
        const val MODEL_LONGEST_DIMENSION = 0.45f
        const val DEFAULT_X = 0.14f
        const val DEFAULT_Y = -0.18f
        const val DEFAULT_Z = -0.50f
        const val DEFAULT_YAW = 6f
        const val MAIN_LIGHT_INTENSITY = 110_000f
        const val INDIRECT_LIGHT_INTENSITY = 20_000f
    }
}
