package com.example.scanner.ui

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.scanner.domain.BarcodeCandidate
import com.example.scanner.domain.BarcodeFrameSelector
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

val ALLOWED_MLKIT_BARCODE_FORMATS = intArrayOf(
    Barcode.FORMAT_EAN_13,
    Barcode.FORMAT_EAN_8,
    Barcode.FORMAT_UPC_A,
    Barcode.FORMAT_UPC_E,
    Barcode.FORMAT_QR_CODE
)

@OptIn(ExperimentalGetImage::class)
@Composable
fun CameraBarcodePreview(
    isAnalyzing: Boolean,
    torchEnabled: Boolean,
    onBarcodeDetected: (rawValue: String?, format: ScannedBarcodeFormat) -> Unit,
    onLifecycleStop: () -> Unit,
    onCameraUnavailable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentIsAnalyzing by rememberUpdatedState(isAnalyzing)
    val currentOnBarcodeDetected by rememberUpdatedState(onBarcodeDetected)
    val currentOnLifecycleStop by rememberUpdatedState(onLifecycleStop)
    val currentOnCameraUnavailable by rememberUpdatedState(onCameraUnavailable)

    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_QR_CODE
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(torchEnabled) }
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        var activeProvider: ProcessCameraProvider? = null
        var activeAnalysis: ImageAnalysis? = null

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                currentOnLifecycleStop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val provider = cameraProviderFuture.get()
                activeProvider = provider

                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                activeAnalysis = imageAnalysis

                imageAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage == null || !currentIsAnalyzing) {
                        imageProxy.close()
                        return@setAnalyzer
                    }
                    val rotationDegrees = imageProxy.imageInfo.rotationDegrees
                    val rotatedDims = BarcodeFrameSelector.rotatedImageDimensions(
                        rawWidth = imageProxy.width,
                        rawHeight = imageProxy.height,
                        rotationDegrees = rotationDegrees
                    )
                    val inputImage = InputImage.fromMediaImage(
                        mediaImage,
                        rotationDegrees
                    )
                    barcodeScanner.process(inputImage)
                        .addOnSuccessListener { barcodes ->
                            if (currentIsAnalyzing && barcodes.isNotEmpty()) {
                                val candidates = barcodes.map { barcode ->
                                    val mappedFormat = when (barcode.format) {
                                        Barcode.FORMAT_EAN_13 -> ScannedBarcodeFormat.EAN_13
                                        Barcode.FORMAT_EAN_8 -> ScannedBarcodeFormat.EAN_8
                                        Barcode.FORMAT_UPC_A -> ScannedBarcodeFormat.UPC_A
                                        Barcode.FORMAT_UPC_E -> ScannedBarcodeFormat.UPC_E
                                        Barcode.FORMAT_QR_CODE -> ScannedBarcodeFormat.QR_CODE
                                        else -> null
                                    }
                                    val box = barcode.boundingBox
                                    BarcodeCandidate(
                                        rawValue = barcode.rawValue,
                                        format = mappedFormat,
                                        centerX = box?.exactCenterX(),
                                        centerY = box?.exactCenterY()
                                    )
                                }
                                val selected = BarcodeFrameSelector.selectBest(
                                    candidates = candidates,
                                    rotatedImageWidth = rotatedDims.width,
                                    rotatedImageHeight = rotatedDims.height
                                )
                                if (selected != null) {
                                    currentOnBarcodeDetected(selected.rawValue, selected.format)
                                }
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                }

                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
                boundCamera = camera
            } catch (_: Exception) {
                currentOnCameraUnavailable()
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            boundCamera = null
            runCatching { activeAnalysis?.clearAnalyzer() }
            runCatching { activeProvider?.unbindAll() }
            runCatching { barcodeScanner.close() }
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
            .fillMaxSize()
            .testTag("scanner_camera_preview")
    )
}
