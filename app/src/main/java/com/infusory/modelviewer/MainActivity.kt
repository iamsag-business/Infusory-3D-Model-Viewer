package com.infusory.modelviewer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.Viewport
import com.google.android.filament.android.ChoreographerHelper
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer

class MainActivity : Activity() {

    companion object {
        init {
            Gltfio.init()
        }
    }

    private lateinit var surfaceView: SurfaceView
    private lateinit var uiHelper: UiHelper
    private lateinit var displayHelper: DisplayHelper

    // Shared Filament rendering engine
    private lateinit var engine: Engine
    private lateinit var renderer: Renderer

    // Shared GLB loading components
    private lateinit var materialProvider: UbershaderProvider
    private lateinit var assetLoader: AssetLoader
    private lateinit var resourceLoader: ResourceLoader

    // Rendering surface
    private var swapChain: SwapChain? = null

    // Model containers
    private lateinit var modelOverlay: FrameLayout
    private val modelInstances = mutableListOf<ModelInstance>()

    private var fpsFrameCount = 0
    private var fpsWindowStartNanos = 0L
    // Gesture modes
    private enum class GestureMode {
        NONE,
        MOVE_CONTAINER,
        RESIZE_CONTAINER,
        ROTATE_MODEL,
        ZOOM_MODEL
    }

    // Frame rendering
    private val frameCallback = object : ChoreographerHelper() {

        override fun onFrame(frameTimeNanos: Long) {

            val currentSwapChain = swapChain

            if (uiHelper.isReadyToRender && currentSwapChain != null) {

                if (renderer.beginFrame(currentSwapChain, frameTimeNanos)) {

                    modelInstances.forEach { instance ->

                        renderer.render(instance.view)

                        if (instance.labelsVisible) {
                            instance.labelOverlay?.invalidate()
                        }
                    }

                    renderer.endFrame()

                    // Count successfully rendered frames.
                    fpsFrameCount++

                    if (fpsWindowStartNanos == 0L) {
                        fpsWindowStartNanos = frameTimeNanos
                    }

                    val elapsedNanos =
                        frameTimeNanos - fpsWindowStartNanos

                    // Update FPS once every second.
                    if (elapsedNanos >= 1_000_000_000L) {

                        val fps = (
                                fpsFrameCount * 1_000_000_000.0 /
                                        elapsedNanos
                                ).toInt()

                        fpsFrameCount = 0
                        fpsWindowStartNanos = frameTimeNanos

                        findViewById<TextView>(R.id.status_text).post {
                            findViewById<TextView>(R.id.status_text).text =
                                "${modelInstances.size}/5 models active • $fps FPS"
                        }
                    }
                }
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        setContentView(R.layout.activity_main)

        surfaceView = findViewById(R.id.filament_surface)

        setupSafeArea()
        setupModelContainers()

        initializeFilament()
        loadAllModels()
        setupModelControls()
        configureSurface()

        modelOverlay.post {
            updateModelViewports(
                surfaceView.height
            )
        }
    }


    private fun setupSafeArea() {

        val root = findViewById<View>(R.id.root_layout)
        val header = findViewById<View>(R.id.header_container)
        val status = findViewById<View>(R.id.status_text)

        val headerPaddingTop = header.paddingTop
        val statusPaddingBottom = status.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->

            val systemInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout()
            )

            header.setPadding(
                header.paddingLeft,
                headerPaddingTop + systemInsets.top,
                header.paddingRight,
                header.paddingBottom
            )

            status.setPadding(
                status.paddingLeft,
                status.paddingTop,
                status.paddingRight,
                statusPaddingBottom + systemInsets.bottom
            )

            insets
        }

        ViewCompat.requestApplyInsets(root)
    }



    private fun setupModelContainers() {
        modelOverlay = findViewById(R.id.model_overlay)

        val modelNames = listOf(
            "Bulb",
            "Fiagena",
            "Lungs",
            "Microscope",
            "Solar System"
        )

        val density = resources.displayMetrics.density
        val margin = (6 * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels

        val panelWidth = (screenWidth - (3 * margin)) / 2
        val panelHeight = (235 * density).toInt()

        modelOverlay.post {
            val mainToolbar =
                findViewById<View>(R.id.header_container)

            val toolbarLocation = IntArray(2)
            mainToolbar.getLocationOnScreen(toolbarLocation)

            val overlayLocation = IntArray(2)
            modelOverlay.getLocationOnScreen(overlayLocation)

            val toolbarBottom =
                toolbarLocation[1] + mainToolbar.height -
                        overlayLocation[1]

            modelNames.forEachIndexed { index, modelName ->

                val container = LayoutInflater.from(this)
                    .inflate(
                        R.layout.item_model_container,
                        modelOverlay,
                        false
                    )

                container.findViewById<TextView>(
                    R.id.model_title
                ).text = modelName

                val column = index % 2
                val row = index / 2

                val params = FrameLayout.LayoutParams(
                    panelWidth,
                    panelHeight
                )

                params.gravity = Gravity.TOP or Gravity.START

                params.leftMargin =
                    margin + column * (panelWidth + margin)

                params.topMargin =
                    toolbarBottom + margin +
                            row * (panelHeight + margin)

                modelOverlay.addView(container, params)
            }

            loadAllModels()
            setupModelControls()
            configureSurface()

            modelOverlay.post {
                refreshOverlappingPanelUi()
            }
        }
    }

    private fun initializeFilament() {

        displayHelper = DisplayHelper(this)

        // Create the shared Filament engine and renderer
        engine = Engine.create()
        renderer = engine.createRenderer()

        // Initialize GLB model loading
        materialProvider = UbershaderProvider(engine)

        assetLoader = AssetLoader(
            engine,
            materialProvider,
            EntityManager.get()
        )

        resourceLoader = ResourceLoader(
            engine,
            true
        )
    }


    private fun loadAllModels() {
        val modelFiles = listOf(
            "Bulb" to "models/Bulb.glb",
            "Fiagena" to "models/Fiagena.glb",
            "Lungs" to "models/Lungs.glb",
            "Microscope" to "models/Microscope.glb",
            "Solar System" to "models/solarsystem.glb"
        )

        modelFiles.forEachIndexed { index, (name, filePath) ->
            try {
                val container = modelOverlay.getChildAt(index)
                    ?: throw IllegalStateException("Container not found for $name")

                val renderArea =
                    container.findViewById<FrameLayout>(R.id.model_render_area)

                val modelTitle =
                    container.findViewById<TextView>(R.id.model_title)

                modelTitle.text = name

                // Load the GLB file.
                val modelBytes = assets.open(filePath).use {
                    it.readBytes()
                }

                val modelBuffer = ByteBuffer.wrap(modelBytes)

                val asset = assetLoader.createAsset(modelBuffer)
                    ?: throw IllegalStateException("Could not load $name")

                resourceLoader.loadResources(asset)


                val partLabels = asset.entities.toList().mapNotNull { entity: Int ->

                    val extrasJson = asset.getExtras(entity)

                    if (!extrasJson.isNullOrBlank()) {
                        android.util.Log.d(
                            "ModelLabels",
                            "$name | Node: ${asset.getName(entity)} | Extras: $extrasJson"
                        )
                    }

                    if (extrasJson.isNullOrBlank()) {
                        return@mapNotNull null
                    }

                    try {
                        val extras = org.json.JSONObject(extrasJson)
                        val propValue = extras.opt("prop")

                        val labelText = when (propValue) {
                            is String -> propValue.trim()
                            null -> ""
                            else -> propValue.toString().trim()
                        }

                        if (labelText.isNotBlank()) {
                            ModelPartLabel(
                                entity = entity,
                                text = labelText
                            )
                        } else {
                            null
                        }

                    } catch (exception: Exception) {
                        android.util.Log.w(
                            "ModelLabels",
                            "Could not parse extras for $name, entity $entity",
                            exception
                        )
                        null
                    }
                }


                val modelScene = engine.createScene()
                modelScene.addEntities(asset.entities)

                // Create an independent camera.
                val modelCameraEntity = EntityManager.get().create()
                val modelCamera = engine.createCamera(modelCameraEntity)

                // Create an independent Filament view.
                val modelView = engine.createView()
                modelView.scene = modelScene
                modelView.camera = modelCamera

                // Add lighting to this model's scene.
                val modelLightEntity = EntityManager.get().create()

                LightManager.Builder(LightManager.Type.SUN)
                    .color(1.0f, 1.0f, 1.0f)
                    .intensity(100_000.0f)
                    .direction(0.0f, -1.0f, -1.0f)
                    .castShadows(false)
                    .build(engine, modelLightEntity)

                modelScene.addEntity(modelLightEntity)

                // Read the model's bounding box.
                val center = asset.boundingBox.center
                val halfExtent = asset.boundingBox.halfExtent

                val radius = maxOf(
                    halfExtent[0].toDouble(),
                    halfExtent[1].toDouble(),
                    halfExtent[2].toDouble(),
                    0.1
                )

                // Store everything belonging to this model.
                val instance = ModelInstance(
                    name = name,
                    asset = asset,
                    scene = modelScene,
                    view = modelView,
                    camera = modelCamera,
                    cameraEntity = modelCameraEntity,
                    lightEntity = modelLightEntity,
                    container = container,
                    renderArea = renderArea,
                    modelCenterX = center[0].toDouble(),
                    modelCenterY = center[1].toDouble(),
                    modelCenterZ = center[2].toDouble(),
                    modelRadius = radius,
                    cameraDistance = radius * 3.5
                )

                modelInstances.add(instance)

                updateCameraPosition(instance)

                instance.partLabels = partLabels

                val labelOverlay = ModelLabelOverlay(
                    this,
                    engine,
                    instance
                )

                instance.labelOverlay = labelOverlay

                renderArea.addView(
                    labelOverlay,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )

                labelOverlay.visibility = View.GONE

                android.util.Log.d(
                    "ModelLabels",
                    "$name: extracted ${partLabels.size} labels"
                )

                asset.releaseSourceData()

            } catch (exception: Exception) {
                exception.printStackTrace()
                findViewById<TextView>(R.id.status_text).text =
                    "Failed to load $name: ${exception.message}"
            }
        }

        findViewById<TextView>(R.id.status_text).text =
            "${modelInstances.size}/5 models loaded"
    }



    private fun setupModelControls() {
        modelInstances.toList().forEach { instance ->

            val container = instance.container

            val interactionButton =
                container.findViewById<TextView>(R.id.interaction_toggle)

            val labelsButton =
                container.findViewById<TextView>(R.id.labels_toggle)

            val closeButton =
                container.findViewById<TextView>(R.id.close_model)

            interactionButton.setOnClickListener {
                bringModelToFront(instance)

                instance.interactionEnabled = !instance.interactionEnabled

                interactionButton.text =
                    if (instance.interactionEnabled) "Panel Mode"
                    else "Rotate / Zoom"

                interactionButton.setBackgroundResource(
                    if (instance.interactionEnabled) {
                        R.drawable.bg_model_button
                    } else {
                        R.drawable.bg_model_button_secondary
                    }
                )
            }

            labelsButton.setOnClickListener {
                bringModelToFront(instance)

                instance.labelsVisible = !instance.labelsVisible

                labelsButton.text =
                    if (instance.labelsVisible) "Labels: ON"
                    else "Labels: OFF"

                instance.labelOverlay?.visibility =
                    if (instance.labelsVisible) View.VISIBLE
                    else View.GONE

                instance.labelOverlay?.invalidate()
            }

            closeButton.setOnClickListener {
                bringModelToFront(instance)

                removeModelInstance(instance)
            }

            setupModelInteraction(instance)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupModelInteraction(instance: ModelInstance) {

        val renderArea = instance.renderArea
        val header = instance.container.findViewById<View>(R.id.model_header)
        val actions = instance.container.findViewById<View>(R.id.model_actions)
        val footer = instance.container.findViewById<View>(R.id.model_footer)

        var gestureMode = GestureMode.NONE

        var startRawX = 0f
        var startRawY = 0f

        var lastX = 0f
        var lastY = 0f

        var initialPinchDistance = 0f
        var initialCameraDistance = 0.0

        var initialWidth = 0
        var initialHeight = 0

        fun pinchDistance(event: MotionEvent): Float {
            val dx = event.getX(0) - event.getX(1)
            val dy = event.getY(0) - event.getY(1)
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }

        val panelTouchListener = View.OnTouchListener { _, event ->

            when (event.actionMasked) {

                MotionEvent.ACTION_DOWN -> {

                    // Make the touched model container active.
                    bringModelToFront(instance)

                    startRawX = event.rawX
                    startRawY = event.rawY

                    lastX = event.rawX
                    lastY = event.rawY

                    gestureMode =
                        if (instance.interactionEnabled) {
                            GestureMode.ROTATE_MODEL
                        } else {
                            GestureMode.MOVE_CONTAINER
                        }

                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        initialPinchDistance = pinchDistance(event)

                        if (instance.interactionEnabled) {
                            gestureMode = GestureMode.ZOOM_MODEL
                            initialCameraDistance = instance.cameraDistance
                        } else {
                            gestureMode = GestureMode.RESIZE_CONTAINER
                            initialWidth = instance.container.width
                            initialHeight = instance.container.height
                        }
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    when (gestureMode) {

                        GestureMode.MOVE_CONTAINER -> {
                            val dx = event.rawX - startRawX
                            val dy = event.rawY - startRawY

                            instance.container.translationX += dx
                            instance.container.translationY += dy

                            startRawX = event.rawX
                            startRawY = event.rawY

                            surfaceView.post {
                                updateModelViewports(
                                    surfaceView.height
                                )
                            }
                        }

                        GestureMode.ROTATE_MODEL -> {
                            val deltaX = event.rawX - lastX
                            val deltaY = event.rawY - lastY

                            instance.cameraYaw -= deltaX * 0.008
                            instance.cameraPitch -= deltaY * 0.008

                            instance.cameraPitch =
                                instance.cameraPitch.coerceIn(-1.4, 1.4)

                            updateCameraPosition(instance)

                            lastX = event.rawX
                            lastY = event.rawY
                        }

                        GestureMode.RESIZE_CONTAINER -> {
                            if (event.pointerCount >= 2 &&
                                initialPinchDistance > 0f
                            ) {
                                val scale =
                                    pinchDistance(event) / initialPinchDistance

                                val params =
                                    instance.container.layoutParams

                                val density = resources.displayMetrics.density

                                params.width =
                                    (initialWidth * scale)
                                        .toInt()
                                        .coerceIn(
                                            (120 * density).toInt(),
                                            (resources.displayMetrics.widthPixels * 0.9).toInt()
                                        )

                                params.height =
                                    (initialHeight * scale)
                                        .toInt()
                                        .coerceAtLeast((140 * density).toInt())

                                instance.container.layoutParams = params

                                surfaceView.post {
                                    updateModelViewports(
                                        surfaceView.height
                                    )
                                }
                            }
                        }

                        GestureMode.ZOOM_MODEL -> {
                            if (event.pointerCount >= 2 &&
                                initialPinchDistance > 0f
                            ) {
                                val scale =
                                    pinchDistance(event) / initialPinchDistance

                                instance.cameraDistance =
                                    (initialCameraDistance / scale)
                                        .coerceIn(
                                            instance.modelRadius * 1.2,
                                            instance.modelRadius * 15.0
                                        )

                                updateCameraPosition(instance)
                            }
                        }

                        GestureMode.NONE -> Unit
                    }

                    true
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.pointerCount - 1 == 1) {
                        lastX = event.rawX
                        lastY = event.rawY

                        gestureMode =
                            if (instance.interactionEnabled) {
                                GestureMode.ROTATE_MODEL
                            } else {
                                GestureMode.MOVE_CONTAINER
                            }

                        startRawX = event.rawX
                        startRawY = event.rawY
                    }

                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    gestureMode = GestureMode.NONE
                    true
                }

                else -> true
            }
        }

        renderArea.setOnTouchListener(panelTouchListener)
        header.setOnTouchListener(panelTouchListener)
        actions.setOnTouchListener(panelTouchListener)
        footer.setOnTouchListener(panelTouchListener)
    }


    private fun removeModelInstance(instance: ModelInstance) {
        modelInstances.remove(instance)

        engine.destroyView(instance.view)
        engine.destroyScene(instance.scene)

        EntityManager.get().destroy(instance.cameraEntity)
        EntityManager.get().destroy(instance.lightEntity)

        assetLoader.destroyAsset(instance.asset)

        (instance.container.parent as? ViewGroup)
            ?.removeView(instance.container)

        surfaceView.post {
            updateModelViewports(surfaceView.height)
        }

        findViewById<TextView>(R.id.status_text).text =
            "${modelInstances.size}/5 models active"
    }

    private fun updateCameraPosition(instance: ModelInstance) {
        val horizontalDistance =
            instance.cameraDistance * kotlin.math.cos(instance.cameraPitch)

        val eyeX = instance.modelCenterX +
                horizontalDistance * kotlin.math.sin(instance.cameraYaw)

        val eyeY = instance.modelCenterY +
                instance.cameraDistance * kotlin.math.sin(instance.cameraPitch)

        val eyeZ = instance.modelCenterZ +
                horizontalDistance * kotlin.math.cos(instance.cameraYaw)

        instance.camera.lookAt(
            eyeX, eyeY, eyeZ,
            instance.modelCenterX,
            instance.modelCenterY,
            instance.modelCenterZ,
            0.0, 1.0, 0.0
        )
    }


    private fun updateModelViewports(
        surfaceHeight: Int
    ) {
        val surfaceLocation = IntArray(2)
        surfaceView.getLocationOnScreen(surfaceLocation)

        modelInstances.forEach { instance ->
            val renderArea = instance.renderArea

            if (renderArea.width <= 0 || renderArea.height <= 0) {
                return@forEach
            }

            val areaLocation = IntArray(2)
            renderArea.getLocationOnScreen(areaLocation)

            val left = areaLocation[0] - surfaceLocation[0]
            val top = areaLocation[1] - surfaceLocation[1]

            val width = renderArea.width
            val height = renderArea.height

            // Filament's viewport origin is at the bottom-left.
            val bottom = surfaceHeight - (top + height)

            instance.view.viewport = Viewport(
                left,
                bottom,
                width,
                height
            )

            val aspectRatio = width.toDouble() / height.toDouble()

            instance.camera.setProjection(
                45.0,
                aspectRatio,
                0.1,
                100.0,
                Camera.Fov.VERTICAL
            )
        }

        refreshOverlappingPanelUi()
    }

    private fun configureSurface() {
        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

        uiHelper.renderCallback = object : UiHelper.RendererCallback {

            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let {
                    engine.destroySwapChain(it)
                }

                swapChain = engine.createSwapChain(
                    surface,
                    uiHelper.swapChainFlags
                )

                displayHelper.attach(renderer, surfaceView.display)
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()

                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                if (height == 0 || width == 0) return

                modelOverlay.post {
                    updateModelViewports(height)
                }
            }
        }

        uiHelper.attachTo(surfaceView)
    }

    override fun onResume() {
        super.onResume()
        frameCallback.post()
    }

    override fun onPause() {
        frameCallback.remove()
        super.onPause()
    }


    override fun onDestroy() {
        frameCallback.remove()

        if (::uiHelper.isInitialized) {
            uiHelper.detach()
        }

        if (::engine.isInitialized) {
            modelInstances.forEach { instance ->
                engine.destroyView(instance.view)
                engine.destroyScene(instance.scene)

                EntityManager.get().destroy(instance.cameraEntity)
                EntityManager.get().destroy(instance.lightEntity)

                assetLoader.destroyAsset(instance.asset)
            }

            modelInstances.clear()

            if (::renderer.isInitialized) {
                engine.destroyRenderer(renderer)
            }

            engine.destroy()
        }

        super.onDestroy()
    }


    private fun bringModelToFront(instance: ModelInstance) {
        instance.container.bringToFront()

        modelInstances.remove(instance)
        modelInstances.add(instance)

        modelOverlay.invalidate()

        modelOverlay.post {
            refreshOverlappingPanelUi()
        }
    }


    private fun refreshOverlappingPanelUi() {

        // modelInstances is ordered from back to front.
        modelInstances.forEachIndexed { index, instance ->

            val area = instance.renderArea

            if (area.width <= 0 || area.height <= 0) {
                return@forEachIndexed
            }

            // Get this model's screen coordinates.
            val location = IntArray(2)
            area.getLocationOnScreen(location)

            val left = location[0]
            val top = location[1]
            val right = left + area.width
            val bottom = top + area.height

            // Check every model positioned above this one.
            val modelsAbove = modelInstances.drop(index + 1)

            fun isCoveredByModelAbove(
                target: View
            ): Boolean {

                if (target.width <= 0 || target.height <= 0) {
                    return false
                }

                val targetLocation = IntArray(2)
                target.getLocationOnScreen(targetLocation)

                val targetLeft = targetLocation[0]
                val targetTop = targetLocation[1]
                val targetRight = targetLeft + target.width
                val targetBottom = targetTop + target.height

                return modelsAbove.any { higherInstance ->

                    val higherArea = higherInstance.renderArea

                    if (higherArea.width <= 0 ||
                        higherArea.height <= 0
                    ) {
                        return@any false
                    }

                    val higherLocation = IntArray(2)
                    higherArea.getLocationOnScreen(higherLocation)

                    val higherLeft = higherLocation[0]
                    val higherTop = higherLocation[1]
                    val higherRight = higherLeft + higherArea.width
                    val higherBottom = higherTop + higherArea.height

                    targetLeft < higherRight &&
                            targetRight > higherLeft &&
                            targetTop < higherBottom &&
                            targetBottom > higherTop
                }
            }

            // Check whether this model's label area is covered.
            val labelOverlay = instance.labelOverlay

            if (labelOverlay != null) {

                val labelsCovered = modelsAbove.any { higherInstance ->

                    val higherArea = higherInstance.renderArea
                    val higherLocation = IntArray(2)

                    higherArea.getLocationOnScreen(higherLocation)

                    left < higherLocation[0] + higherArea.width &&
                            right > higherLocation[0] &&
                            top < higherLocation[1] + higherArea.height &&
                            bottom > higherLocation[1]
                }

                labelOverlay.visibility = when {
                    !instance.labelsVisible -> View.GONE
                    labelsCovered -> View.INVISIBLE
                    else -> View.VISIBLE
                }

                if (instance.labelsVisible && !labelsCovered) {
                    labelOverlay.invalidate()
                }
            }

            // Update this model's panel sections.
            val parent = instance.renderArea.parent as? ViewGroup
                ?: return@forEachIndexed

            for (i in 0 until parent.childCount) {

                val child = parent.getChildAt(i)

                // Never hide the actual 3D rendering area.
                if (child === instance.renderArea) continue

                val covered = isCoveredByModelAbove(child)

                child.visibility = if (covered) {
                    View.INVISIBLE
                } else {
                    View.VISIBLE
                }
            }
        }
    }


}

data class ModelInstance(
    val name: String,
    val asset: FilamentAsset,
    val scene: Scene,
    val view: com.google.android.filament.View,
    val camera: Camera,
    val cameraEntity: Int,
    val lightEntity: Int,

    val container: View,
    val renderArea: View,

    var modelCenterX: Double = 0.0,
    var modelCenterY: Double = 0.0,
    var modelCenterZ: Double = 0.0,
    var modelRadius: Double = 1.0,

    var cameraDistance: Double = 3.0,
    var cameraYaw: Double = 0.0,
    var cameraPitch: Double = 0.0,

    var interactionEnabled: Boolean = false,
    var labelsVisible: Boolean = false,

    var partLabels: List<ModelPartLabel> = emptyList(),
    var labelOverlay: ModelLabelOverlay? = null
)

data class ModelPartLabel(
    val entity: Int,
    val text: String
)


class ModelLabelOverlay(
    context: Context,
    private val engine: Engine,
    private val instance: ModelInstance
) : View(context) {

    private val density = resources.displayMetrics.density

    private val worldMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val projectionMatrix = DoubleArray(16)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * density
        typeface = Typeface.create(
            Typeface.DEFAULT,
            Typeface.BOLD
        )
    }

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 24, 38, 57)
        style = Paint.Style.FILL
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 190, 106)
        strokeWidth = 1.5f * density
        style = Paint.Style.STROKE
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 190, 106)
        style = Paint.Style.FILL
    }

    private val labelRect = RectF()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility =
            IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!instance.labelsVisible ||
            instance.partLabels.isEmpty() ||
            width == 0 ||
            height == 0
        ) {
            return
        }

        val transformManager = engine.transformManager

        instance.camera.getViewMatrix(viewMatrix)
        instance.camera.getProjectionMatrix(projectionMatrix)

        val padding = 5f * density
        val boxHeight = 21f * density
        val offset = 9f * density

        instance.partLabels.forEach { label ->

            if (!transformManager.hasComponent(label.entity)) {
                return@forEach
            }

            val transformInstance =
                transformManager.getInstance(label.entity)

            transformManager.getWorldTransform(
                transformInstance,
                worldMatrix
            )

            // Node world position.
            val worldX = worldMatrix[12].toDouble()
            val worldY = worldMatrix[13].toDouble()
            val worldZ = worldMatrix[14].toDouble()

            // World position -> camera view position.
            val viewX =
                viewMatrix[0] * worldX +
                        viewMatrix[4] * worldY +
                        viewMatrix[8] * worldZ +
                        viewMatrix[12]

            val viewY =
                viewMatrix[1] * worldX +
                        viewMatrix[5] * worldY +
                        viewMatrix[9] * worldZ +
                        viewMatrix[13]

            val viewZ =
                viewMatrix[2] * worldX +
                        viewMatrix[6] * worldY +
                        viewMatrix[10] * worldZ +
                        viewMatrix[14]

            // Camera position -> clip position.
            val clipX =
                projectionMatrix[0] * viewX +
                        projectionMatrix[4] * viewY +
                        projectionMatrix[8] * viewZ +
                        projectionMatrix[12]

            val clipY =
                projectionMatrix[1] * viewX +
                        projectionMatrix[5] * viewY +
                        projectionMatrix[9] * viewZ +
                        projectionMatrix[13]

            val clipZ =
                projectionMatrix[2] * viewX +
                        projectionMatrix[6] * viewY +
                        projectionMatrix[10] * viewZ +
                        projectionMatrix[14]

            val clipW =
                projectionMatrix[3] * viewX +
                        projectionMatrix[7] * viewY +
                        projectionMatrix[11] * viewZ +
                        projectionMatrix[15]

            // Ignore points behind the camera.
            if (clipW <= 0.001) {
                return@forEach
            }

            val ndcX = clipX / clipW
            val ndcY = clipY / clipW
            val ndcZ = clipZ / clipW

            // Ignore points outside the camera's visible area.
            if (ndcX !in -1.0..1.0 ||
                ndcY !in -1.0..1.0 ||
                ndcZ !in -1.0..1.0
            ) {
                return@forEach
            }

            // Convert normalized coordinates to overlay pixels.
            val anchorX =
                ((ndcX + 1.0) * 0.5 * width).toFloat()

            val anchorY =
                ((1.0 - ndcY) * 0.5 * height).toFloat()

            val textWidth = textPaint.measureText(label.text)
            val boxWidth = textWidth + padding * 2

            // Place label to the right, or left if necessary.
            var boxLeft = anchorX + offset

            if (boxLeft + boxWidth > width) {
                boxLeft = anchorX - boxWidth - offset
            }

            boxLeft = boxLeft.coerceIn(
                0f,
                (width - boxWidth).coerceAtLeast(0f)
            )

            val boxTop = (anchorY - boxHeight / 2)
                .coerceIn(
                    0f,
                    (height - boxHeight).coerceAtLeast(0f)
                )

            labelRect.set(
                boxLeft,
                boxTop,
                boxLeft + boxWidth,
                boxTop + boxHeight
            )

            // Connector line.
            val connectorX =
                if (boxLeft > anchorX) boxLeft
                else boxLeft + boxWidth

            val connectorY = boxTop + boxHeight / 2

            canvas.drawLine(
                anchorX,
                anchorY,
                connectorX,
                connectorY,
                linePaint
            )

            canvas.drawCircle(
                anchorX,
                anchorY,
                3f * density,
                dotPaint
            )

            // Label background.
            canvas.drawRoundRect(
                labelRect,
                5f * density,
                5f * density,
                backgroundPaint
            )

            // Label text.
            val baseline =
                boxTop + boxHeight / 2 -
                        (textPaint.ascent() + textPaint.descent()) / 2

            canvas.drawText(
                label.text,
                boxLeft + padding,
                baseline,
                textPaint
            )
        }
    }
}


