package com.example.muscle3d.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.muscle3d.domain.AndroidMemorySnapshotProvider
import com.example.muscle3d.domain.CameraTarget
import com.example.muscle3d.domain.FrameTimeWindow
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.Managed3dSession
import com.example.muscle3d.domain.Muscle3dEntityMappingResult
import com.example.muscle3d.domain.Muscle3dEntityNodeMapper
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dGestureDebugThrottle
import com.example.muscle3d.domain.Muscle3dGesturePublishReason
import com.example.muscle3d.domain.Muscle3dMeshStyle
import com.example.muscle3d.domain.Muscle3dPanMath
import com.example.muscle3d.domain.Muscle3dSessionCoordinator
import com.example.muscle3d.domain.PanHalfExtents
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.EnumMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Production Filament-backed [Muscle3dViewportFactory].
 *
 * Condition 3: Single session creation path — this composable is mounted only while the hosting
 * lifecycle is `RESUMED` (via [ResumedOnly3dViewportHost]), so composition mount/unmount is the
 * sole lifecycle path creating and destroying [FilamentMuscleSession].
 *
 * Condition 4: GLB bytes are read on [Dispatchers.IO] into a local [ByteBuffer] only to feed
 * Filament's `createAsset`; never retained in `remember`, Compose state, or a ViewModel.
 *
 * Only instantiated in production UI; never loaded or constructed during Robolectric unit tests.
 */
object FilamentMuscleViewportFactory : Muscle3dViewportFactory {
    @Composable
    override fun Render(
        state: Muscle3dViewportState,
        callbacks: Muscle3dViewportCallbacks,
        modifier: Modifier
    ) {
        val latestState by rememberUpdatedState(state)
        val latestCallbacks by rememberUpdatedState(callbacks)
        var surfaceView by remember { mutableStateOf<SurfaceView?>(null) }
        var session by remember { mutableStateOf<FilamentMuscleSession?>(null) }

        AndroidView(
            factory = { context ->
                SurfaceView(context).also { view ->
                    surfaceView = view
                }
            },
            modifier = modifier
                .fillMaxSize()
                .testTag("muscle_3d_filament_surface")
        )

        // Single cleanup path: leaving composition (e.g. RESUMED -> STARTED) destroys the session immediately.
        DisposableEffect(surfaceView) {
            onDispose {
                session?.destroy()
                session = null
            }
        }

        // Single creation path: defer past first frame and read GLB bytes off-main into a local buffer.
        LaunchedEffect(surfaceView) {
            val view = surfaceView ?: return@LaunchedEffect
            withFrameNanos { }

            val initial = latestState
            val localBuffer: ByteBuffer? = try {
                loadGlbDirectBufferOffMain(view.context.applicationContext, initial)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                latestCallbacks.onRendererError()
                return@LaunchedEffect
            }
            if (localBuffer == null) {
                latestCallbacks.onRendererError()
                return@LaunchedEffect
            }

            currentCoroutineContext().ensureActive()
            val created = FilamentMuscleSession(
                surfaceView = view,
                initialState = latestState,
                initialDirectBuffer = localBuffer,
                onMeshPicked = { nodeIndex -> latestCallbacks.onMeshPicked(nodeIndex) },
                onFrameTimeAverageUpdated = { avgMs -> latestCallbacks.onFrameTimeAverageUpdated(avgMs) },
                onGestureDebugUpdated = { debug -> latestCallbacks.onGestureDebugUpdated(debug) },
                onRendererReady = { gpuMs, memBytes -> latestCallbacks.onRendererReady(gpuMs, memBytes) },
                onRendererError = { latestCallbacks.onRendererError() }
            )
            session = created
        }

        LaunchedEffect(
            session,
            state.glbPayload,
            state.glbAssetPath,
            state.selectedNodeIndex,
            state.visibleNodeIndices,
            state.backgroundColorArgb,
            state.highlightColorArgb,
            state.resetCameraTrigger,
            state.renderMode,
            state.initialYawRad
        ) {
            val activeSession = session ?: return@LaunchedEffect
            val view = surfaceView ?: return@LaunchedEffect
            if (activeSession.needsAssetReload(state)) {
                val localReloadBuffer: ByteBuffer? = try {
                    loadGlbDirectBufferOffMain(view.context.applicationContext, state)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    latestCallbacks.onRendererError()
                    return@LaunchedEffect
                }
                if (localReloadBuffer == null) {
                    latestCallbacks.onRendererError()
                    return@LaunchedEffect
                }
                currentCoroutineContext().ensureActive()
                activeSession.applyState(state, reloadDirectBuffer = localReloadBuffer)
            } else {
                activeSession.applyState(state, reloadDirectBuffer = null)
            }
        }
    }

    private suspend fun loadGlbDirectBufferOffMain(
        appContext: Context,
        state: Muscle3dViewportState
    ): ByteBuffer? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val payloadBytes = state.glbPayload?.bytes
        if (payloadBytes != null) {
            val direct = ByteBuffer.allocateDirect(payloadBytes.size).order(ByteOrder.nativeOrder())
            direct.put(payloadBytes)
            direct.rewind()
            return@withContext direct
        }
        val out = ByteArrayOutputStream(64 * 1024)
        val chunk = ByteArray(64 * 1024)
        appContext.assets.open(state.glbAssetPath).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(chunk)
                if (read < 0) break
                if (read > 0) {
                    out.write(chunk, 0, read)
                }
            }
        }
        currentCoroutineContext().ensureActive()
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) return@withContext null
        val direct = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        direct.put(bytes)
        direct.rewind()
        direct
    }
}

/**
 * Self-contained Filament rendering session bound to a single [SurfaceView] composition lifecycle.
 *
 * Destroys engine, scene, renderer, swapChain, lights, duplicated material instances, and asset
 * deterministically on [destroy] (called when leaving RESUMED / composition disposal).
 */
internal class FilamentMuscleSession(
    private val surfaceView: SurfaceView,
    initialState: Muscle3dViewportState,
    initialDirectBuffer: ByteBuffer,
    private val onMeshPicked: (Int) -> Unit,
    private val onFrameTimeAverageUpdated: (Double) -> Unit,
    private val onGestureDebugUpdated: (Muscle3dGestureDebugState) -> Unit,
    private val onRendererReady: (Long, Long) -> Unit,
    private val onRendererError: () -> Unit
) {
    private val choreographer: Choreographer = Choreographer.getInstance()
    private val frameTimeWindow = FrameTimeWindow(windowSize = 120)

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var keyLightEntity: Int = 0
    private var indirectLight: IndirectLight? = null
    private var swapChain: SwapChain? = null
    private var displayHelper: DisplayHelper? = null
    private var uiHelper: UiHelper? = null

    private var materialProvider: MaterialProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var filamentAsset: FilamentAsset? = null

    private val coordinatorHandle = Managed3dSession { destroy() }

    private var currentState: Muscle3dViewportState = initialState
    private var loadedAssetKey: String? = null
    private var lastResetCameraTrigger: Int = initialState.resetCameraTrigger
    private var destroyed: Boolean = false
    private var lastFrameNanos: Long = 0L
    private var framesSinceUiPublish: Int = 0

    // Camera spherical orbit & pan state around normalized unit-cube model
    private var yawRad: Double = initialState.initialYawRad
    private var pitchRad: Double = DEFAULT_PITCH_RAD
    private var distance: Double = DEFAULT_DISTANCE
    private var cameraTarget: CameraTarget = Muscle3dPanMath.reset()
    private var modelPanHalfExtents: PanHalfExtents = PanHalfExtents()

    // Two-finger pan midpoint tracking (runs simultaneously with pinch zoom)
    private var isTwoFingerPanning: Boolean = false
    private var lastTwoFingerFocusX: Float = 0f
    private var lastTwoFingerFocusY: Float = 0f

    // Read-only gesture debug telemetry
    private val gestureDebugThrottle = Muscle3dGestureDebugThrottle(
        minIntervalMs = Muscle3dGestureDebugThrottle.DEFAULT_MIN_INTERVAL_MS,
        clockMs = { SystemClock.elapsedRealtime() }
    )
    private var touchDownCount: Int = 0
    private var touchMoveCount: Int = 0
    private var touchUpCount: Int = 0
    private var lastPointerCount: Int = 0
    private var resetCount: Int = 0
    private var mappedEntityCount: Int = 0
    private var totalMeshCount: Int = initialState.meshes.size

    // Entity <-> glTF nodeIndex mapping
    private val nodeIndexToEntity = LinkedHashMap<Int, Int>()
    private val entityToNodeIndex = LinkedHashMap<Int, Int>()
    private val attachedEntities = LinkedHashSet<Int>()

    // Per-mesh isolated highlight state for LabHighlight mode (never mutate shared gltfio instance)
    private var highlightedEntity: Int? = null
    private var highlightedColorArgb: Int = 0
    private val savedOriginalMaterials = mutableListOf<SavedPrimitiveMaterial>()
    private val ownedHighlightInstances = mutableListOf<MaterialInstance>()

    // Fixed set of 3 shared tinted MaterialInstances for RegionStyled mode (SECONDARY, PRIMARY, SELECTED).
    // NEUTRAL meshes keep their original gltfio MaterialInstances untouched.
    private val savedRegionOriginalsByEntity = LinkedHashMap<Int, List<SavedPrimitiveMaterial>>()
    private val sharedStyleInstances = EnumMap<Muscle3dMeshStyle, MaterialInstance>(Muscle3dMeshStyle::class.java)
    private var appliedRegionPalette: Muscle3dStylePalette? = null
    private var appliedRegionNodeStyles: Map<Int, Muscle3dMeshStyle>? = null

    private data class SavedPrimitiveMaterial(
        val primitiveIndex: Int,
        val original: MaterialInstance
    )

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (destroyed) return
            choreographer.postFrameCallback(this)

            if (lastFrameNanos != 0L) {
                val frameMs = (frameTimeNanos - lastFrameNanos) / 1_000_000.0
                val avg = frameTimeWindow.recordFrameMs(frameMs)
                framesSinceUiPublish++
                if (avg != null && (framesSinceUiPublish >= FRAME_PUBLISH_STRIDE || framesSinceUiPublish == 1)) {
                    framesSinceUiPublish = 0
                    onFrameTimeAverageUpdated(avg)
                }
            }
            lastFrameNanos = frameTimeNanos

            val activeRenderer = renderer ?: return
            val activeSwapChain = swapChain ?: return
            val activeView = view ?: return

            if (activeRenderer.beginFrame(activeSwapChain, frameTimeNanos)) {
                activeRenderer.render(activeView)
                activeRenderer.endFrame()
            }
        }
    }

    init {
        // Condition 5: destroy any stale session first, never throw
        Muscle3dSessionCoordinator.shared.activate(coordinatorHandle)
        ensureFilamentInitialized()
        setupEngineAndScene()
        setupSurfaceCallbacks()
        setupTouchGestures()
        val loadedOk = loadAssetFromBuffer(initialState, initialDirectBuffer)
        applyBackgroundColor(initialState.backgroundColorArgb)
        if (loadedOk) {
            applyVisibility(initialState.visibleNodeIndices)
            applyRenderMode(initialState)
        }
        updateCameraLookAt()
        publishGestureDebug(Muscle3dGesturePublishReason.INIT)
        choreographer.postFrameCallback(frameCallback)
    }

    fun needsAssetReload(state: Muscle3dViewportState): Boolean {
        return !destroyed && assetKeyFor(state) != loadedAssetKey
    }

    fun applyState(state: Muscle3dViewportState, reloadDirectBuffer: ByteBuffer? = null) {
        if (destroyed) return
        val previous = currentState
        currentState = state

        val desiredAssetKey = assetKeyFor(state)
        val reloadedAsset = desiredAssetKey != loadedAssetKey && reloadDirectBuffer != null
        if (reloadedAsset) {
            val loadedOk = loadAssetFromBuffer(state, reloadDirectBuffer!!)
            if (!loadedOk) {
                publishGestureDebug(Muscle3dGesturePublishReason.ASSET_LOAD)
                return
            }
            publishGestureDebug(Muscle3dGesturePublishReason.ASSET_LOAD)
        }
        if (state.backgroundColorArgb != previous.backgroundColorArgb) {
            applyBackgroundColor(state.backgroundColorArgb)
        }
        if (reloadedAsset || state.visibleNodeIndices != previous.visibleNodeIndices) {
            applyVisibility(state.visibleNodeIndices)
        }
        if (reloadedAsset ||
            state.renderMode != previous.renderMode ||
            state.selectedNodeIndex != previous.selectedNodeIndex ||
            state.highlightColorArgb != previous.highlightColorArgb
        ) {
            applyRenderMode(state)
        }
        if (state.initialYawRad != previous.initialYawRad) {
            yawRad = state.initialYawRad
            pitchRad = DEFAULT_PITCH_RAD
            distance = DEFAULT_DISTANCE
            cameraTarget = Muscle3dPanMath.reset()
            updateCameraLookAt()
            publishGestureDebug(Muscle3dGesturePublishReason.CAMERA_RESET)
        }
        if (state.resetCameraTrigger != lastResetCameraTrigger) {
            lastResetCameraTrigger = state.resetCameraTrigger
            resetCamera()
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        Muscle3dSessionCoordinator.shared.deactivate(coordinatorHandle)
        choreographer.removeFrameCallback(frameCallback)
        surfaceView.setOnTouchListener(null)

        val eng = engine
        if (eng != null) {
            restoreHighlightAndDestroyCopies(eng)
            restoreRegionStylesAndDestroyShared(eng)
            destroyLoadedAsset(eng)

            uiHelper?.detach()
            uiHelper = null
            displayHelper?.detach()
            displayHelper = null

            swapChain?.let { eng.destroySwapChain(it) }
            swapChain = null

            resourceLoader?.destroy()
            resourceLoader = null

            assetLoader?.destroy()
            assetLoader = null

            materialProvider?.destroyMaterials()
            materialProvider?.destroy()
            materialProvider = null

            indirectLight?.let {
                scene?.indirectLight = null
                eng.destroyIndirectLight(it)
            }
            indirectLight = null

            if (keyLightEntity != 0) {
                scene?.removeEntity(keyLightEntity)
                eng.destroyEntity(keyLightEntity)
                EntityManager.get().destroy(keyLightEntity)
                keyLightEntity = 0
            }

            view?.let { eng.destroyView(it) }
            view = null

            scene?.let { eng.destroyScene(it) }
            scene = null

            if (cameraEntity != 0) {
                eng.destroyCameraComponent(cameraEntity)
                EntityManager.get().destroy(cameraEntity)
                cameraEntity = 0
            }
            camera = null

            renderer?.let { eng.destroyRenderer(it) }
            renderer = null

            eng.destroy()
            engine = null
        }
    }

    private fun setupEngineAndScene() {
        val eng = Engine.create()
        engine = eng
        renderer = eng.createRenderer()
        scene = eng.createScene()
        view = eng.createView()

        val camEntity = EntityManager.get().create()
        cameraEntity = camEntity
        val cam = eng.createCamera(camEntity)
        camera = cam

        view?.apply {
            this.scene = this@FilamentMuscleSession.scene
            this.camera = cam
            this.isPostProcessingEnabled = true
        }

        // One directional key light for crisp anatomical surface shading
        val lightEntity = EntityManager.get().create()
        keyLightEntity = lightEntity
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.98f, 0.95f)
            .intensity(95_000f)
            .direction(-0.45f, -0.7f, -0.55f)
            .castShadows(false)
            .build(eng, lightEntity)
        scene?.addEntity(lightEntity)

        // Procedural 3-band Spherical Harmonics ambient/IBL fill (no extra KTX asset needed)
        val irradianceSh = floatArrayOf(
            0.78f, 0.78f, 0.80f,
            0.16f, 0.16f, 0.18f,
            0.05f, 0.05f, 0.06f,
            0.08f, 0.07f, 0.07f,
            0.00f, 0.00f, 0.00f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.02f,
            0.00f, 0.00f, 0.00f,
            0.01f, 0.01f, 0.01f
        )
        val ibl = IndirectLight.Builder()
            .irradiance(3, irradianceSh)
            .intensity(32_000f)
            .build(eng)
        indirectLight = ibl
        scene?.indirectLight = ibl

        val provider = UbershaderProvider(eng)
        materialProvider = provider
        assetLoader = AssetLoader(eng, provider, EntityManager.get())
        resourceLoader = ResourceLoader(eng, true)
    }

    private fun setupSurfaceCallbacks() {
        val helperDisplay = DisplayHelper(surfaceView.context)
        displayHelper = helperDisplay

        val helperUi = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        helperUi.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                if (destroyed) return
                val eng = engine ?: return
                swapChain?.let { eng.destroySwapChain(it) }
                swapChain = eng.createSwapChain(surface)
                surfaceView.display?.let { helperDisplay.attach(renderer!!, it) }
            }

            override fun onDetachedFromSurface() {
                helperDisplay.detach()
                val eng = engine ?: return
                swapChain?.let {
                    eng.destroySwapChain(it)
                    eng.flushAndWait()
                }
                swapChain = null
            }

            override fun onResized(width: Int, height: Int) {
                if (destroyed || width <= 0 || height <= 0) return
                view?.viewport = Viewport(0, 0, width, height)
                val aspect = width.toDouble() / height.toDouble()
                camera?.setProjection(45.0, aspect, 0.1, 100.0, Camera.Fov.VERTICAL)
            }
        }
        helperUi.attachTo(surfaceView)
        uiHelper = helperUi
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchGestures() {
        val scaleDetector = ScaleGestureDetector(
            surfaceView.context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val factor = detector.scaleFactor
                    if (factor.isFinite() && factor > 0f) {
                        distance = (distance / factor.toDouble()).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
                        updateCameraLookAt()
                    }
                    return true
                }
            }
        )

        val gestureDetector = GestureDetector(
            surfaceView.context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float
                ): Boolean {
                    if (e2.pointerCount == 1 && !scaleDetector.isInProgress) {
                        yawRad -= distanceX.toDouble() * ORBIT_SENSITIVITY_RAD_PER_PX
                        pitchRad = (pitchRad + distanceY.toDouble() * ORBIT_SENSITIVITY_RAD_PER_PX)
                            .coerceIn(MIN_PITCH_RAD, MAX_PITCH_RAD)
                        updateCameraLookAt()
                        return true
                    }
                    return false
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    resetCamera()
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    performPick(e.x.toInt(), e.y.toInt())
                    return true
                }
            }
        )

        surfaceView.setOnTouchListener { view, event ->
            if (destroyed) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.parent?.requestDisallowInterceptTouchEvent(false)
            }
            lastPointerCount = event.pointerCount
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> touchDownCount++
                MotionEvent.ACTION_MOVE -> touchMoveCount++
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> touchUpCount++
            }
            handleTwoFingerPan(event)
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            val publishReason = when (event.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Muscle3dGesturePublishReason.TOUCH_END
                else -> Muscle3dGesturePublishReason.TOUCH_STREAM
            }
            publishGestureDebug(publishReason)
            true
        }
    }

    private fun handleTwoFingerPan(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTwoFingerPanning = false
                return
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount <= 2) {
                    isTwoFingerPanning = false
                    return
                }
            }
        }

        if (event.pointerCount != 2) {
            isTwoFingerPanning = false
            return
        }

        val focusX = (event.getX(0) + event.getX(1)) * 0.5f
        val focusY = (event.getY(0) + event.getY(1)) * 0.5f

        if (!isTwoFingerPanning || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            isTwoFingerPanning = true
            lastTwoFingerFocusX = focusX
            lastTwoFingerFocusY = focusY
            return
        }

        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            val dx = (focusX - lastTwoFingerFocusX).toDouble()
            val dy = (focusY - lastTwoFingerFocusY).toDouble()
            lastTwoFingerFocusX = focusX
            lastTwoFingerFocusY = focusY
            if (dx != 0.0 || dy != 0.0) {
                cameraTarget = Muscle3dPanMath.applyScreenPan(
                    currentTarget = cameraTarget,
                    deltaScreenX = dx,
                    deltaScreenY = dy,
                    yawRad = yawRad,
                    pitchRad = pitchRad,
                    cameraDistance = distance,
                    viewportHeightPx = surfaceView.height.toDouble(),
                    modelHalfExtents = modelPanHalfExtents
                )
                updateCameraLookAt()
            }
        }
    }

    private fun performPick(touchX: Int, touchY: Int) {
        val activeView = view ?: return
        val height = surfaceView.height
        val width = surfaceView.width
        if (width <= 0 || height <= 0) return

        val filamentX = touchX.coerceIn(0, width - 1)
        val filamentY = (height - 1 - touchY).coerceIn(0, height - 1)
        val handler = surfaceView.handler ?: return

        activeView.pick(filamentX, filamentY, handler) { result ->
            if (destroyed) return@pick
            val pickedEntity = result.renderable
            if (pickedEntity != 0) {
                val nodeIndex = entityToNodeIndex[pickedEntity]
                if (nodeIndex != null) {
                    onMeshPicked(nodeIndex)
                }
            }
        }
    }

    private fun assetKeyFor(state: Muscle3dViewportState): String {
        val payload = state.glbPayload
        return if (payload != null) "payload:${payload.loadId}" else "asset:${state.glbAssetPath}"
    }

    private fun loadAssetFromBuffer(
        state: Muscle3dViewportState,
        directBuffer: ByteBuffer
    ): Boolean {
        val eng = engine ?: return false
        val loader = assetLoader ?: return false
        val resLoader = resourceLoader ?: return false

        restoreHighlightAndDestroyCopies(eng)
        restoreRegionStylesAndDestroyShared(eng)
        destroyLoadedAsset(eng)

        val gpuStartMs = SystemClock.elapsedRealtime()
        directBuffer.rewind()
        val asset = loader.createAsset(directBuffer)
        if (asset == null) {
            onRendererError()
            return false
        }

        resLoader.loadResources(asset)
        asset.releaseSourceData()
        filamentAsset = asset
        loadedAssetKey = assetKeyFor(state)

        centerAndFitModelToUnitCube(eng, asset)
        val mappedOk = buildEntityNodeMapping(eng, asset, state.meshes)
        if (!mappedOk) {
            return false
        }

        val gpuElapsedMs = (SystemClock.elapsedRealtime() - gpuStartMs).coerceAtLeast(0L)
        val postLoadMem = AndroidMemorySnapshotProvider.currentAllocatedBytes()
        onRendererReady(gpuElapsedMs, postLoadMem)
        return true
    }

    private fun centerAndFitModelToUnitCube(eng: Engine, asset: FilamentAsset) {
        val tm = eng.transformManager
        val rootInstance = tm.getInstance(asset.root)
        if (rootInstance == 0) return

        val box = asset.boundingBox
        val center = box.center
        val halfExtent = box.halfExtent
        val maxHalfExtent = max(halfExtent[0], max(halfExtent[1], halfExtent[2]))
        val scale = if (maxHalfExtent > 1e-6f) 1.0f / maxHalfExtent else 1.0f

        // Column-major 4x4 affine matrix: scale then translate(-center * scale)
        val matrix = floatArrayOf(
            scale, 0f, 0f, 0f,
            0f, scale, 0f, 0f,
            0f, 0f, scale, 0f,
            -center[0] * scale, -center[1] * scale, -center[2] * scale, 1f
        )
        tm.setTransform(rootInstance, matrix)

        val scaledHalfX = (halfExtent[0] * scale).toDouble().let { if (it.isFinite() && it > 1e-6) it else 1.0 }
        val scaledHalfY = (halfExtent[1] * scale).toDouble().let { if (it.isFinite() && it > 1e-6) it else 1.0 }
        val scaledHalfZ = (halfExtent[2] * scale).toDouble().let { if (it.isFinite() && it > 1e-6) it else 1.0 }
        modelPanHalfExtents = PanHalfExtents(scaledHalfX, scaledHalfY, scaledHalfZ)
        cameraTarget = Muscle3dPanMath.clampTarget(cameraTarget, modelPanHalfExtents)
    }

    private fun buildEntityNodeMapping(
        eng: Engine,
        asset: FilamentAsset,
        parsedMeshes: List<GlbMeshNode>
    ): Boolean {
        nodeIndexToEntity.clear()
        entityToNodeIndex.clear()
        attachedEntities.clear()

        val namedEntities = asset.renderableEntities.map { entity ->
            entity to asset.getName(entity)
        }
        return when (val result = Muscle3dEntityNodeMapper.mapByExactName(namedEntities, parsedMeshes)) {
            is Muscle3dEntityMappingResult.Success -> {
                nodeIndexToEntity.putAll(result.nodeIndexToEntity)
                entityToNodeIndex.putAll(result.entityToNodeIndex)
                mappedEntityCount = result.diagnostics.matchedCount
                totalMeshCount = result.diagnostics.meshCount
                publishGestureDebug(Muscle3dGesturePublishReason.MAPPED_COUNT_UPDATE)
                true
            }
            is Muscle3dEntityMappingResult.Failure -> {
                val diag = result.diagnostics
                mappedEntityCount = diag.matchedCount
                totalMeshCount = diag.meshCount
                publishGestureDebug(Muscle3dGesturePublishReason.MAPPED_COUNT_UPDATE)
                Log.w(
                    TAG,
                    "Exact entity-to-mesh mapping failed (${result.reason}): " +
                        "entities=${diag.entityCount}, meshes=${diag.meshCount}, " +
                        "matched=${diag.matchedCount}, nameless=${diag.namelessEntityCount}, " +
                        "firstUnmatched=${diag.firstUnmatchedMeshName ?: "<none>"}"
                )
                destroyLoadedAsset(eng)
                onRendererError()
                false
            }
        }
    }

    private fun applyVisibility(visibleNodeIndices: Set<Int>) {
        val activeScene = scene ?: return
        val desiredEntities = LinkedHashSet<Int>(visibleNodeIndices.size)
        for (nodeIdx in visibleNodeIndices) {
            nodeIndexToEntity[nodeIdx]?.let { desiredEntities.add(it) }
        }

        val toRemove = attachedEntities.filter { it !in desiredEntities }
        for (entity in toRemove) {
            activeScene.removeEntity(entity)
            attachedEntities.remove(entity)
        }

        val toAdd = desiredEntities.filter { it !in attachedEntities }
        for (entity in toAdd) {
            activeScene.addEntity(entity)
            attachedEntities.add(entity)
        }
    }

    /**
     * Condition 1: Never mutate a shared gltfio [MaterialInstance].
     *
     * Always restore any previously highlighted entity's original [MaterialInstance]s and destroy
     * our duplicated highlight copies; then duplicate each primitive's original [MaterialInstance]
     * for the newly selected entity, tint only the copy, and bind it via
     * [com.google.android.filament.RenderableManager.setMaterialInstanceAt].
     */
    private fun applyHighlight(selectedNodeIndex: Int?, highlightColorArgb: Int) {
        val eng = engine ?: return
        val targetEntity = selectedNodeIndex?.let { nodeIndexToEntity[it] }

        if (targetEntity == highlightedEntity && highlightColorArgb == highlightedColorArgb) {
            return
        }

        restoreHighlightAndDestroyCopies(eng)

        if (targetEntity == null) return

        val rm = eng.renderableManager
        val renderableInstance = rm.getInstance(targetEntity)
        if (renderableInstance == 0) return

        val (linR, linG, linB) = argbToLinearRgb(highlightColorArgb)
        val primitiveCount = rm.getPrimitiveCount(renderableInstance)

        for (primIndex in 0 until primitiveCount) {
            val original = rm.getMaterialInstanceAt(renderableInstance, primIndex)
            savedOriginalMaterials.add(SavedPrimitiveMaterial(primIndex, original))

            val copy = MaterialInstance.duplicate(original, "muscle3d_highlight_$primIndex")
            val material = copy.material
            if (material.hasParameter("baseColorFactor")) {
                copy.setParameter("baseColorFactor", linR, linG, linB, 1.0f)
            }
            if (material.hasParameter("emissiveFactor")) {
                copy.setParameter("emissiveFactor", linR * 0.25f, linG * 0.25f, linB * 0.25f)
            }
            rm.setMaterialInstanceAt(renderableInstance, primIndex, copy)
            ownedHighlightInstances.add(copy)
        }

        highlightedEntity = targetEntity
        highlightedColorArgb = highlightColorArgb
    }

    private fun restoreHighlightAndDestroyCopies(eng: Engine) {
        val prevEntity = highlightedEntity
        if (prevEntity != null) {
            val rm = eng.renderableManager
            val renderableInstance = rm.getInstance(prevEntity)
            if (renderableInstance != 0) {
                for (saved in savedOriginalMaterials) {
                    rm.setMaterialInstanceAt(renderableInstance, saved.primitiveIndex, saved.original)
                }
            }
        }
        savedOriginalMaterials.clear()

        for (copy in ownedHighlightInstances) {
            eng.destroyMaterialInstance(copy)
        }
        ownedHighlightInstances.clear()
        highlightedEntity = null
        highlightedColorArgb = 0
    }

    private fun applyRenderMode(state: Muscle3dViewportState) {
        val eng = engine ?: return
        when (val mode = state.renderMode) {
            is Muscle3dRenderMode.LabHighlight -> {
                if (sharedStyleInstances.isNotEmpty() || savedRegionOriginalsByEntity.isNotEmpty()) {
                    restoreRegionStylesAndDestroyShared(eng)
                }
                applyHighlight(state.selectedNodeIndex, state.highlightColorArgb)
            }
            is Muscle3dRenderMode.RegionStyled -> {
                if (highlightedEntity != null || ownedHighlightInstances.isNotEmpty()) {
                    restoreHighlightAndDestroyCopies(eng)
                }
                applyRegionStyles(eng, mode)
            }
        }
    }

    /**
     * Styled 3D mode: creates a fixed set of 3 shared tinted [MaterialInstance]s (SECONDARY,
     * PRIMARY, SELECTED) once per loaded asset. NEUTRAL meshes keep their original gltfio
     * [MaterialInstance]s untouched, and are restored to their saved originals whenever a mesh
     * transitions back to NEUTRAL or when the session is disposed.
     */
    private fun applyRegionStyles(eng: Engine, mode: Muscle3dRenderMode.RegionStyled) {
        val rm = eng.renderableManager
        if (sharedStyleInstances.isEmpty()) {
            var template: MaterialInstance? = null
            for (entity in nodeIndexToEntity.values) {
                val ri = rm.getInstance(entity)
                if (ri == 0) continue
                val primCount = rm.getPrimitiveCount(ri)
                val originals = ArrayList<SavedPrimitiveMaterial>(primCount)
                for (primIndex in 0 until primCount) {
                    val original = rm.getMaterialInstanceAt(ri, primIndex)
                    if (template == null) {
                        template = original
                    }
                    originals.add(SavedPrimitiveMaterial(primIndex, original))
                }
                savedRegionOriginalsByEntity[entity] = originals
            }
            val baseTemplate = template ?: return
            for (style in TINTED_REGION_STYLES) {
                sharedStyleInstances[style] = MaterialInstance.duplicate(
                    baseTemplate,
                    "muscle3d_region_${style.name.lowercase()}"
                )
            }
            appliedRegionPalette = null
            appliedRegionNodeStyles = null
        }

        if (appliedRegionPalette != mode.palette) {
            updateSharedStylePalette(mode.palette)
            appliedRegionPalette = mode.palette
        }

        if (appliedRegionNodeStyles != mode.nodeStyles) {
            val previousStyles = appliedRegionNodeStyles
            for ((nodeIndex, entity) in nodeIndexToEntity) {
                val newStyle = mode.nodeStyles[nodeIndex] ?: Muscle3dMeshStyle.NEUTRAL
                val prevStyle = previousStyles?.get(nodeIndex) ?: Muscle3dMeshStyle.NEUTRAL
                if (previousStyles != null && newStyle == prevStyle) continue

                val ri = rm.getInstance(entity)
                if (ri == 0) continue

                if (newStyle == Muscle3dMeshStyle.NEUTRAL) {
                    // On initial load (prevStyle == NEUTRAL), original gltfio material is already bound.
                    if (prevStyle != Muscle3dMeshStyle.NEUTRAL) {
                        val originals = savedRegionOriginalsByEntity[entity].orEmpty()
                        for (saved in originals) {
                            rm.setMaterialInstanceAt(ri, saved.primitiveIndex, saved.original)
                        }
                    }
                } else {
                    val instance = sharedStyleInstances[newStyle] ?: continue
                    val primCount = rm.getPrimitiveCount(ri)
                    for (primIndex in 0 until primCount) {
                        rm.setMaterialInstanceAt(ri, primIndex, instance)
                    }
                }
            }
            appliedRegionNodeStyles = mode.nodeStyles
        }
    }

    private fun updateSharedStylePalette(palette: Muscle3dStylePalette) {
        for (style in Muscle3dMeshStyle.entries) {
            when (style) {
                Muscle3dMeshStyle.NEUTRAL -> Unit // NEUTRAL keeps original gltfio materials untouched
                Muscle3dMeshStyle.SECONDARY -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.secondaryArgb,
                    emissiveScale = palette.secondaryEmissiveScale
                )
                Muscle3dMeshStyle.PRIMARY -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.primaryArgb,
                    emissiveScale = palette.primaryEmissiveScale
                )
                Muscle3dMeshStyle.SELECTED -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.selectedArgb,
                    emissiveScale = palette.selectedEmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_1 -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand1Argb,
                    emissiveScale = palette.volumeBand1EmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_2 -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand2Argb,
                    emissiveScale = palette.volumeBand2EmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_3 -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand3Argb,
                    emissiveScale = palette.volumeBand3EmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_4 -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand4Argb,
                    emissiveScale = palette.volumeBand4EmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_1_SELECTED -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand1Argb,
                    emissiveScale = palette.volumeBand1SelectedEmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_2_SELECTED -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand2Argb,
                    emissiveScale = palette.volumeBand2SelectedEmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand3Argb,
                    emissiveScale = palette.volumeBand3SelectedEmissiveScale
                )
                Muscle3dMeshStyle.VOLUME_BAND_4_SELECTED -> tintMaterialInstance(
                    instance = sharedStyleInstances[style],
                    argb = palette.volumeBand4Argb,
                    emissiveScale = palette.volumeBand4SelectedEmissiveScale
                )
            }
        }
    }

    private fun tintMaterialInstance(instance: MaterialInstance?, argb: Int, emissiveScale: Float) {
        if (instance == null) return
        val (linR, linG, linB) = argbToLinearRgb(argb)
        val material = instance.material
        if (material.hasParameter("baseColorFactor")) {
            instance.setParameter("baseColorFactor", linR, linG, linB, 1.0f)
        }
        if (material.hasParameter("emissiveFactor")) {
            instance.setParameter(
                "emissiveFactor",
                linR * emissiveScale,
                linG * emissiveScale,
                linB * emissiveScale
            )
        } else {
            Log.w(
                TAG,
                "Material '${material.name}' does not expose emissiveFactor; glow scale $emissiveScale not applied"
            )
        }
    }

    private fun restoreRegionStylesAndDestroyShared(eng: Engine) {
        if (savedRegionOriginalsByEntity.isNotEmpty()) {
            val rm = eng.renderableManager
            for ((entity, originals) in savedRegionOriginalsByEntity) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    for (saved in originals) {
                        rm.setMaterialInstanceAt(ri, saved.primitiveIndex, saved.original)
                    }
                }
            }
            savedRegionOriginalsByEntity.clear()
        }
        for (instance in sharedStyleInstances.values) {
            eng.destroyMaterialInstance(instance)
        }
        sharedStyleInstances.clear()
        appliedRegionPalette = null
        appliedRegionNodeStyles = null
    }

    private fun destroyLoadedAsset(eng: Engine) {
        val asset = filamentAsset ?: return
        val activeScene = scene
        if (activeScene != null) {
            for (entity in attachedEntities) {
                activeScene.removeEntity(entity)
            }
        }
        attachedEntities.clear()
        nodeIndexToEntity.clear()
        entityToNodeIndex.clear()

        assetLoader?.destroyAsset(asset)
        filamentAsset = null
        loadedAssetKey = null
    }

    private fun applyBackgroundColor(argb: Int) {
        val activeRenderer = renderer ?: return
        val (r, g, b) = argbToLinearRgb(argb)
        val options = Renderer.ClearOptions().apply {
            clear = true
            discard = true
            clearColor = floatArrayOf(r, g, b, 1.0f)
        }
        activeRenderer.clearOptions = options
    }

    private fun resetCamera() {
        yawRad = currentState.initialYawRad
        pitchRad = DEFAULT_PITCH_RAD
        distance = DEFAULT_DISTANCE
        cameraTarget = Muscle3dPanMath.reset()
        resetCount++
        updateCameraLookAt()
        publishGestureDebug(Muscle3dGesturePublishReason.CAMERA_RESET)
    }

    private fun updateCameraLookAt() {
        val cam = camera ?: return
        val cosPitch = cos(pitchRad)
        val eyeX = cameraTarget.x + distance * cosPitch * sin(yawRad)
        val eyeY = cameraTarget.y + distance * sin(pitchRad)
        val eyeZ = cameraTarget.z + distance * cosPitch * cos(yawRad)
        cam.lookAt(
            eyeX, eyeY, eyeZ,
            cameraTarget.x, cameraTarget.y, cameraTarget.z,
            0.0, 1.0, 0.0
        )
    }

    private fun publishGestureDebug(reason: Muscle3dGesturePublishReason) {
        if (destroyed) return
        val isLabHighlightMode = currentState.renderMode is Muscle3dRenderMode.LabHighlight
        if (!gestureDebugThrottle.shouldPublish(isLabHighlightMode = isLabHighlightMode, reason = reason)) {
            return
        }
        onGestureDebugUpdated(
            Muscle3dGestureDebugState(
                downCount = touchDownCount,
                moveCount = touchMoveCount,
                upCount = touchUpCount,
                lastPointerCount = lastPointerCount,
                yawDeg = Math.toDegrees(yawRad),
                pitchDeg = Math.toDegrees(pitchRad),
                distance = distance,
                panX = cameraTarget.x,
                panY = cameraTarget.y,
                resetCount = resetCount,
                mappedEntityCount = mappedEntityCount,
                totalMeshCount = totalMeshCount
            )
        )
    }

    companion object {
        private const val TAG = "FilamentMuscleRenderer"
        private val TINTED_REGION_STYLES = listOf(
            Muscle3dMeshStyle.SECONDARY,
            Muscle3dMeshStyle.PRIMARY,
            Muscle3dMeshStyle.SELECTED,
            Muscle3dMeshStyle.VOLUME_BAND_1,
            Muscle3dMeshStyle.VOLUME_BAND_2,
            Muscle3dMeshStyle.VOLUME_BAND_3,
            Muscle3dMeshStyle.VOLUME_BAND_4,
            Muscle3dMeshStyle.VOLUME_BAND_1_SELECTED,
            Muscle3dMeshStyle.VOLUME_BAND_2_SELECTED,
            Muscle3dMeshStyle.VOLUME_BAND_3_SELECTED,
            Muscle3dMeshStyle.VOLUME_BAND_4_SELECTED
        )
        private const val DEFAULT_YAW_RAD = 0.0
        private const val DEFAULT_PITCH_RAD = 0.12
        private const val DEFAULT_DISTANCE = 2.7
        private const val MIN_DISTANCE = 1.15
        private const val MAX_DISTANCE = 6.5
        private const val MIN_PITCH_RAD = -1.43 // ~ -82 deg
        private const val MAX_PITCH_RAD = 1.43  // ~ +82 deg
        private const val ORBIT_SENSITIVITY_RAD_PER_PX = 0.0085
        private const val FRAME_PUBLISH_STRIDE = 15

        @Volatile
        private var filamentInitialized = false

        private fun ensureFilamentInitialized() {
            if (!filamentInitialized) {
                synchronized(this) {
                    if (!filamentInitialized) {
                        Utils.init()
                        filamentInitialized = true
                    }
                }
            }
        }

        private fun argbToLinearRgb(argb: Int): Triple<Float, Float, Float> {
            val sr = Color.red(argb) / 255.0f
            val sg = Color.green(argb) / 255.0f
            val sb = Color.blue(argb) / 255.0f
            return Triple(srgbToLinear(sr), srgbToLinear(sg), srgbToLinear(sb))
        }

        private fun srgbToLinear(c: Float): Float {
            return if (c <= 0.04045f) {
                c / 12.92f
            } else {
                ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
            }
        }
    }
}
