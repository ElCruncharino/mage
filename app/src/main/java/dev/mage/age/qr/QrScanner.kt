/*
 * Mage — a modern Android GUI for age file encryption.
 * Copyright (c) 2026 Nick Haghiri
 */

package dev.mage.age.qr

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

// How long to wait for the first animated frame before suggesting a distance change.
private const val STALL_MS = 4000L

/**
 * Full-bleed camera QR scanner. Decoding runs on a background executor (ZXing on the main thread
 * would jank the preview); [onResult] fires exactly once for the first decoded code. Fully offline.
 */
@Composable
fun QrScanner(
    onResult: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    // Animated-code progress, updated from the analyzer thread via the main executor.
    var received by remember { mutableIntStateOf(0) }
    var expected by remember { mutableIntStateOf(0) }
    var frames by remember { mutableIntStateOf(0) }
    var seen by remember { mutableStateOf(false) }
    var stalled by remember { mutableStateOf(false) }
    // Camera zoom, 0..1 of the camera's range (CameraX linear zoom), so it works on any phone.
    var camera by remember { mutableStateOf<Camera?>(null) }
    var zoom by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(seen) {
        if (!seen) {
            delay(STALL_MS)
            stalled = true
        }
    }

    DisposableEffect(granted) {
        var provider: ProcessCameraProvider? = null
        if (granted) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                provider = future.get()
                val preview =
                    Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                // 720p analysis reads codes at a distance that the default 640x480 misses.
                val analysis =
                    ImageAnalysis
                        .Builder()
                        .setResolutionSelector(
                            ResolutionSelector
                                .Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        Size(1280, 720),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                    ),
                                ).build(),
                        ).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(
                                executor,
                                QrAnalyzer(onResult) { r, e, f ->
                                    ContextCompat.getMainExecutor(context).execute {
                                        received = r
                                        expected = e
                                        frames = f
                                        seen = true
                                    }
                                },
                            )
                        }
                runCatching {
                    provider?.unbindAll()
                    camera =
                        provider?.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                }
            }, ContextCompat.getMainExecutor(context))
        }
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    // A full-screen dialog covers the app bar and bottom nav, so only the camera and status show.
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Camera scene: fixed black with white text, so colours don't follow the app theme.
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(Modifier.fillMaxSize()) {
                if (granted) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xE6000000),
                        contentColor = Color.White,
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                if (seen) "Reading animated code" else "Point the camera at the code",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                            )
                            if (seen) {
                                // Indeterminate: source parts can arrive in a batch once the rest are
                                // recovered, so a fixed fraction would sit still and then jump.
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = Color.White,
                                    trackColor = Color(0x66FFFFFF),
                                )
                                Text(
                                    if (expected > 0) {
                                        "Parts recovered: $received of $expected, $frames frames read"
                                    } else {
                                        "$frames frames read"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                )
                            }
                            if (stalled && !seen) {
                                Text(
                                    "Nothing read yet. Move the phone closer or farther, and hold it steady.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Zoom", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Slider(
                            value = zoom,
                            onValueChange = {
                                zoom = it
                                camera?.cameraControl?.setLinearZoom(it)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = onClose) { Text("Cancel") }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "Camera permission is needed to scan a recipient's QR code.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.padding(top = 16.dp),
                        ) { Text("Grant camera access") }
                        Button(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

/**
 * ZXing analyzer that decodes the luminance plane of each frame. A plain code is reported at once; an
 * animated (UR) sequence is reported only when every frame has been read.
 */
private class QrAnalyzer(
    private val onDecoded: (String) -> Unit,
    private val onProgress: (received: Int, expected: Int, frames: Int) -> Unit,
) : ImageAnalysis.Analyzer {
    private val reader =
        MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
    private val parts = MultipartQr.Decoder()

    @Volatile private var done = false

    override fun analyze(image: ImageProxy) {
        if (done) {
            image.close()
            return
        }
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val source =
                PlanarYUVLuminanceSource(
                    data,
                    plane.rowStride,
                    image.height,
                    0,
                    0,
                    image.width,
                    image.height,
                    false,
                )
            val text = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            if (MultipartQr.isFrame(text)) {
                val key = parts.receive(text)
                onProgress(parts.received, parts.expected, parts.frames)
                if (key != null && !done) {
                    done = true
                    onDecoded(key)
                }
            } else if (!done) {
                done = true
                onDecoded(text)
            }
        } catch (_: NotFoundException) {
            // No QR in this frame; keep scanning.
        } catch (_: Exception) {
            // Ignore transient decode errors.
        } finally {
            reader.reset()
            image.close()
        }
    }
}
