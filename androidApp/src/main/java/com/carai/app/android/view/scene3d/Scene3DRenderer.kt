package com.carai.app.android.view.scene3d

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.KTX1Loader
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Filament 渲染，只在主线程用。iOS 的对应实现是 iosApp/iosApp/Scene3D/Scene3DCore.cpp，两边的画面参数要一致。
 * 创建失败（没有 OpenGL ES 3、so 不匹配）会抛异常，由 [KRScene3DView] 转成 onError。
 */
internal class Scene3DRenderer(private val surface: TextureView, private val onSurface: () -> Unit) : SceneRenderer {
    private class Turn(val rest: FloatArray, var axis: FloatArray) {
        var from = 0f
        var to = 0f
        var now = 0f
        var progress = 1f
    }

    init { Utils.init() }

    private val main = Handler(Looper.getMainLooper())
    private val engine = Engine.create()
    private val renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera = engine.createCamera(cameraEntity)
    private val sun = EntityManager.get().create()
    private val grading = ColorGrading.Builder().toneMapper(ToneMapper.PBRNeutralToneMapper()).build(engine)
    private val plain = Skybox.Builder().color(0f, 0f, 0f, 1f).build(engine)
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val resources = ResourceLoader(engine)
    private val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swapChain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var inScene = false
    private var light: IndirectLight? = null
    private var lightTexture: Texture? = null
    private var sky: Skybox? = null
    private var skyTexture: Texture? = null
    private var background = "transparent"
    private val textures = HashMap<String, Texture>()
    private val turns = HashMap<String, Turn>()
    private var width = 1
    private var height = 1

    override val hasSurface get() = swapChain != null

    init {
        view.scene = scene
        view.camera = camera
        view.colorGrading = grading
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = true; sampleCount = 4 }
        camera.setExposure(16f, 1f / 125f, 100f)
        helper.isOpaque = false
        helper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let(engine::destroySwapChain)
                swapChain = engine.createSwapChain(surface, helper.swapChainFlags)
                onSurface()
            }

            override fun onDetachedFromSurface() {
                swapChain?.let(engine::destroySwapChain)
                swapChain = null
                // 系统马上要收回画布，等显卡用完再返回
                engine.flushAndWait()
            }

            override fun onResized(width: Int, height: Int) {
                this@Scene3DRenderer.width = width.coerceAtLeast(1)
                this@Scene3DRenderer.height = height.coerceAtLeast(1)
                view.viewport = Viewport(0, 0, this@Scene3DRenderer.width, this@Scene3DRenderer.height)
                val aspect = this@Scene3DRenderer.width.toDouble() / this@Scene3DRenderer.height
                camera.setProjection(OrbitCamera.fov(aspect), aspect, 0.1, 100.0, Camera.Fov.VERTICAL)
                onSurface()
            }
        }
        applyBackground()
        helper.attachTo(surface)
    }

    override fun loadModel(glb: ByteBuffer): Boolean {
        val loaded = loader.createAsset(glb) ?: return false
        asset = loaded
        return resources.asyncBeginLoad(loaded)
    }

    override fun modelReady(): Boolean {
        val loaded = asset ?: return false
        if (inScene) return true
        resources.asyncUpdateLoad()
        if (resources.asyncGetLoadProgress() < 1f) return false
        loaded.releaseSourceData()
        scene.addEntities(loaded.entities)
        inScene = true
        return true
    }

    override fun setEnvironment(ibl: ByteBuffer, skybox: ByteBuffer, info: JSONObject) {
        dropEnvironment()
        val options = KTX1Loader.Options()
        KTX1Loader.createIndirectLight(engine, ibl, options).let { light = it.indirectLight; lightTexture = it.cubemap }
        KTX1Loader.createSkybox(engine, skybox, options).let { sky = it.skybox; skyTexture = it.cubemap }
        light?.intensity = info.getDouble("intensity").toFloat()
        scene.indirectLight = light
        val lamp = info.getJSONObject("sun")
        val direction = lamp.getJSONArray("direction")
        val color = lamp.getJSONArray("color")
        fun at(a: JSONArray, i: Int) = a.getDouble(i).toFloat()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(at(color, 0), at(color, 1), at(color, 2))
            .intensity(lamp.getDouble("intensity").toFloat())
            .direction(at(direction, 0), at(direction, 1), at(direction, 2))
            .castShadows(false)
            .build(engine, sun)
        scene.addEntity(sun)
        applyBackground()
    }

    override fun setBackground(value: String) {
        background = value
        applyBackground()
    }

    private fun applyBackground() {
        val transparent = background == "transparent"
        // 有背景时告诉系统不用和下面的内容混合，滚动时省一次合成
        surface.isOpaque = !transparent
        view.blendMode = if (transparent) View.BlendMode.TRANSLUCENT else View.BlendMode.OPAQUE
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, if (transparent) 0.0 else 1.0)
        }
        scene.skybox = when {
            transparent -> null
            background.startsWith("#") -> plain.apply { setColor(linear(background)) }
            else -> sky
        }
    }

    private fun linear(hex: String): FloatArray {
        val c = Color.parseColor(hex)
        return Colors.toLinear(Colors.RgbType.SRGB, Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f) + 1f
    }

    override fun rotate(node: String, axis: FloatArray, degrees: Float, animate: Boolean) {
        val transforms = engine.transformManager
        val entity = asset?.getFirstEntityByName(node)?.takeIf { it != 0 } ?: return
        val turn = turns.getOrPut(node) { Turn(transforms.getTransform(transforms.getInstance(entity), null as FloatArray?), axis) }
        if (turn.to == degrees) return
        turn.axis = axis
        turn.from = turn.now
        turn.to = degrees
        turn.progress = if (animate) 0f else 1f
        if (!animate) apply(node, turn)
    }

    private fun apply(node: String, turn: Turn) {
        val t = turn.progress
        turn.now = if (t >= 1f) turn.to else turn.from + (turn.to - turn.from) * (t * t * (3 - 2 * t))
        val entity = asset?.getFirstEntityByName(node) ?: return
        val matrix = turn.rest.copyOf()
        android.opengl.Matrix.rotateM(matrix, 0, turn.now, turn.axis[0], turn.axis[1], turn.axis[2])
        engine.transformManager.let { it.setTransform(it.getInstance(entity), matrix) }
    }

    override fun step(dt: Float): Boolean {
        var moving = false
        for ((node, turn) in turns) {
            if (turn.progress >= 1f) continue
            turn.progress = (turn.progress + dt / TURN_SECONDS).coerceAtMost(1f)
            apply(node, turn)
            moving = moving || turn.progress < 1f
        }
        return moving
    }

    private fun material(name: String): MaterialInstance? = asset?.instance?.materialInstances?.firstOrNull { it.name == name }

    override fun setTexture(material: String, bitmap: Bitmap) {
        val target = material(material) ?: return bitmap.recycle()
        var texture = textures[material]
        if (texture == null || texture.getWidth(0) != bitmap.width) {
            val old = texture
            texture = Texture.Builder()
                .width(bitmap.width).height(bitmap.height)
                .levels(32 - Integer.numberOfLeadingZeros(bitmap.width))
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.SRGB8_A8)
                .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
                .build(engine)
            val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE)
            sampler.anisotropy = 8f
            target.setParameter("baseColorMap", texture, sampler)
            textures[material] = texture
            old?.let(engine::destroyTexture)
        }
        TextureHelper.setBitmap(engine, texture, 0, bitmap, main, Runnable { bitmap.recycle() })
        texture.generateMipmaps(engine)
    }

    override fun look(orbit: OrbitCamera) {
        val eye = orbit.eye()
        val at = orbit.target
        camera.lookAt(eye[0].toDouble(), eye[1].toDouble(), eye[2].toDouble(), at[0].toDouble(), at[1].toDouble(), at[2].toDouble(), 0.0, 1.0, 0.0)
    }

    override fun project(point: FloatArray): FloatArray? {
        val v = multiply(camera.getViewMatrix(null as DoubleArray?), doubleArrayOf(point[0].toDouble(), point[1].toDouble(), point[2].toDouble(), 1.0))
        val c = multiply(camera.getProjectionMatrix(null as DoubleArray?), v)
        if (c[3] <= 0) return null
        return floatArrayOf(((c[0] / c[3] * 0.5 + 0.5) * width).toFloat(), ((0.5 - c[1] / c[3] * 0.5) * height).toFloat())
    }

    private fun multiply(m: DoubleArray, v: DoubleArray) = DoubleArray(4) { r -> (0..3).sumOf { m[it * 4 + r] * v[it] } }

    override fun pick(x: Float, y: Float, done: (String) -> Unit) {
        if (x < 0 || y < 0 || x >= width || y >= height) return done("")
        view.pick(x.toInt(), height - 1 - y.toInt(), main) { result -> done(asset?.getName(result.renderable).orEmpty()) }
    }

    override fun render(frameTimeNanos: Long) {
        val target = swapChain ?: return
        if (!renderer.beginFrame(target, frameTimeNanos)) return
        renderer.render(view)
        renderer.endFrame()
    }

    private fun dropEnvironment() {
        scene.indirectLight = null
        scene.skybox = null
        scene.removeEntity(sun)
        engine.lightManager.destroy(sun)
        light?.let(engine::destroyIndirectLight)
        sky?.let(engine::destroySkybox)
        lightTexture?.let(engine::destroyTexture)
        skyTexture?.let(engine::destroyTexture)
        light = null
        sky = null
        lightTexture = null
        skyTexture = null
    }

    override fun destroy() {
        helper.detach()
        resources.asyncCancelLoad()
        resources.evictResourceData()
        asset?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
        asset = null
        textures.values.forEach(engine::destroyTexture)
        dropEnvironment()
        resources.destroy()
        materials.destroyMaterials()
        materials.destroy()
        loader.destroy()
        engine.destroySkybox(plain)
        engine.destroyColorGrading(grading)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        EntityManager.get().destroy(sun)
        engine.destroy()
    }

    private companion object {
        const val TURN_SECONDS = 0.7f
    }
}
