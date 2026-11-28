package com.example.muscle3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.muscle3d.domain.AssetManagerGlbAssetSource
import com.example.muscle3d.domain.GlbMeshNode
import com.example.muscle3d.domain.Muscle3dGestureDebugState
import com.example.muscle3d.domain.Muscle3dMeshStyle

/**
 * Wrapper around loaded GLB bytes using identity equality so StateFlow / Compose never
 * compares multi-megabyte byte arrays element-by-element on UI state updates.
 */
class GlbBytePayload(
    val bytes: ByteArray,
    val loadId: Long
) {
    override fun equals(other: Any?): Boolean = other is GlbBytePayload && other.loadId == loadId
    override fun hashCode(): Int = loadId.hashCode()
}

/**
 * Fixed 3D viewport studio ARGB colors and emissive scales (background + shared tinted materials
 * for [Muscle3dRenderMode.RegionStyled]; NEUTRAL meshes keep their original GLB MaterialInstances).
 */
data class Muscle3dStylePalette(
    val backgroundArgb: Int,
    val secondaryArgb: Int,
    val primaryArgb: Int,
    val selectedArgb: Int,
    val secondaryEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_SECONDARY_EMISSIVE_SCALE,
    val primaryEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_PRIMARY_EMISSIVE_SCALE,
    val selectedEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_SELECTED_EMISSIVE_SCALE,
    val volumeBand1Argb: Int = com.example.ui.theme.Muscle3dVolumeBand1Color.toArgb(),
    val volumeBand2Argb: Int = com.example.ui.theme.Muscle3dVolumeBand2Color.toArgb(),
    val volumeBand3Argb: Int = com.example.ui.theme.Muscle3dVolumeBand3Color.toArgb(),
    val volumeBand4Argb: Int = com.example.ui.theme.Muscle3dVolumeBand4Color.toArgb(),
    val volumeBand1EmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_EMISSIVE_SCALE,
    val volumeBand2EmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_EMISSIVE_SCALE,
    val volumeBand3EmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_EMISSIVE_SCALE,
    val volumeBand4EmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_EMISSIVE_SCALE,
    val volumeBand1SelectedEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_1_SELECTED_EMISSIVE_SCALE,
    val volumeBand2SelectedEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_2_SELECTED_EMISSIVE_SCALE,
    val volumeBand3SelectedEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_3_SELECTED_EMISSIVE_SCALE,
    val volumeBand4SelectedEmissiveScale: Float = com.example.ui.theme.MUSCLE_3D_VOLUME_BAND_4_SELECTED_EMISSIVE_SCALE
)

/**
 * Rendering mode for [Muscle3dViewportFactory].
 * - [LabHighlight]: single selected mesh highlight copy (existing 3D lab behavior).
 * - [RegionStyled]: per-node [Muscle3dMeshStyle] mapped onto 3 shared Filament MaterialInstances
 *   (PRIMARY, SECONDARY, SELECTED) while NEUTRAL meshes preserve their original gltfio materials.
 */
sealed interface Muscle3dRenderMode {
    data object LabHighlight : Muscle3dRenderMode
    data class RegionStyled(
        val nodeStyles: Map<Int, Muscle3dMeshStyle>,
        val palette: Muscle3dStylePalette
    ) : Muscle3dRenderMode
}

/**
 * Immutable render inputs passed to any [Muscle3dViewportFactory].
 *
 * When [glbPayload] is null (styled exercise/workouts views, Condition 2), the renderer loads the
 * GLB directly from [glbAssetPath] via `AssetManager.open`.
 */
data class Muscle3dViewportState(
    val glbPayload: GlbBytePayload?,
    val meshes: List<GlbMeshNode>,
    val selectedNodeIndex: Int?,
    val visibleNodeIndices: Set<Int>,
    val backgroundColorArgb: Int,
    val highlightColorArgb: Int,
    val resetCameraTrigger: Int,
    val glbAssetPath: String = AssetManagerGlbAssetSource.DEFAULT_ASSET_PATH,
    val renderMode: Muscle3dRenderMode = Muscle3dRenderMode.LabHighlight,
    val initialYawRad: Double = 0.0
)

/**
 * Callbacks emitted by the 3D viewport back to the ViewModel.
 */
interface Muscle3dViewportCallbacks {
    fun onMeshPicked(nodeIndex: Int)
    fun onFrameTimeAverageUpdated(avgFrameTimeMs: Double)
    fun onGestureDebugUpdated(debug: Muscle3dGestureDebugState) {}
    fun onRendererReady(gpuLoadTimeMs: Long, postLoadMemoryBytes: Long)
    fun onRendererError()
}

/**
 * Composable viewport abstraction so tests inject a pure-Kotlin fake viewport without ever
 * loading Filament native libraries.
 */
fun interface Muscle3dViewportFactory {
    @Composable
    fun Render(
        state: Muscle3dViewportState,
        callbacks: Muscle3dViewportCallbacks,
        modifier: Modifier
    )
}

/**
 * Single lifecycle gate for every 3D viewport (Condition 3): mounts [viewportFactory] only while
 * the hosting [LocalLifecycleOwner] (the `NavBackStackEntry` inside `NavHost`) is at least
 * [Lifecycle.State.RESUMED]. Whenever the entry pauses/stops or leaves the foreground, the 3D
 * `SurfaceView` is unmounted immediately (disposing its Filament session) and replaced by a
 * lightweight studio-background placeholder box.
 */
@Composable
fun ResumedOnly3dViewportHost(
    viewportFactory: Muscle3dViewportFactory,
    state: Muscle3dViewportState,
    callbacks: Muscle3dViewportCallbacks,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var lifecycleState by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState)
    }

    DisposableEffect(lifecycleOwner) {
        lifecycleState = lifecycleOwner.lifecycle.currentState
        val observer = LifecycleEventObserver { source, _ ->
            lifecycleState = source.lifecycle.currentState
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
        viewportFactory.Render(
            state = state,
            callbacks = callbacks,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(state.backgroundColorArgb))
                .testTag("muscle_3d_paused_placeholder")
        )
    }
}

