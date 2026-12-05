package io.github.bags156.studylens.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.bags156.studylens.Gate
import io.github.bags156.studylens.ModelSetup
import io.github.bags156.studylens.Prefs
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * The live view. Every frame is reduced to a small signature for [SceneWatch]; when the view rests on a
 * new page (or you tap Solve now) that frame is saved as a JPEG and handed to [onFrame].
 */
@Composable
fun LiveCamera(modifier: Modifier, torch: Boolean, onFrame: (File, Boolean) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val holder = remember { arrayOfNulls<Camera>(1) }
    val previewRef = remember { arrayOfNulls<Preview>(1) }
    val configuration = LocalConfiguration.current
    val latest = rememberUpdatedState(onFrame)

    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        val watch = SceneWatch()
        // The screen stays in portrait, so follow how the phone is physically held: turn it sideways to fit a
        // laptop screen and the frames still come out with the text upright.
        val analysisRef = arrayOfNulls<ImageAnalysis>(1)
        var held = ContextCompat.getDisplayOrDefault(context).rotation
        val orientation = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) return
                held = when (degrees) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                analysisRef[0]?.targetRotation = held
            }
        }
        orientation.enable()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
            val selector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build()
            val preview = Preview.Builder()
                .setResolutionSelector(selector)
                .setTargetRotation(ContextCompat.getDisplayOrDefault(context).rotation)
                .build()
            preview.setSurfaceProvider(view.surfaceProvider)
            previewRef[0] = preview
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setTargetRotation(held)
                .build()
            analysisRef[0] = analysis
            var lastState = watch.state
            analysis.setAnalyzer(executor) { image ->
                var handing = false
                try {
                    val sig = Frames.signature(image)
                    val forced = Gate.takeCapture()
                    val trigger = watch.offer(sig, SystemClock.elapsedRealtime())
                    if (watch.state != lastState) {
                        lastState = watch.state
                        val s = lastState
                        main.post { Gate.scene = s }
                    }
                    val auto = trigger && Gate.live && Prefs.autoSolve && ModelSetup.ready
                    if (!Gate.busy && (forced || auto)) {
                        Gate.busy = true
                        handing = true
                        val file = Frames.save(context, image)
                        watch.markHanded(sig, SystemClock.elapsedRealtime())
                        main.post { latest.value(file, forced) }
                        handing = false
                    }
                } catch (t: Throwable) {
                    if (handing) Gate.busy = false
                } finally {
                    image.close()
                }
            }
            runCatching {
                provider.unbindAll()
                holder[0] = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                holder[0]?.cameraControl?.enableTorch(Gate.torch)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            orientation.disable()
            analysisRef[0] = null
            runCatching { if (future.isDone) future.get().unbindAll() }
            holder[0] = null
            previewRef[0] = null
            executor.shutdown()
        }
    }

    // The screen turned (the activity isn't restarted, so the camera keeps running): keep the preview upright.
    LaunchedEffect(configuration.orientation) {
        previewRef[0]?.targetRotation = ContextCompat.getDisplayOrDefault(context).rotation
    }

    LaunchedEffect(torch) {
        Gate.torch = torch
        holder[0]?.cameraControl?.enableTorch(torch)
    }

    AndroidView(factory = { view }, modifier = modifier)
}

object Frames {
    private const val W = 32
    private const val H = 24

    /** A 32×24 grayscale thumbnail of an RGBA frame, values 0..1. Cheap enough for every frame. */
    fun signature(image: ImageProxy): FloatArray {
        val plane = image.planes[0]
        val buf = plane.buffer
        val row = plane.rowStride
        val px = plane.pixelStride
        val w = image.width
        val h = image.height
        val out = FloatArray(W * H)
        for (gy in 0 until H) {
            for (gx in 0 until W) {
                var sum = 0f
                for (oy in 0..1) for (ox in 0..1) {
                    val x = ((gx * 2 + ox + 0.5f) * w / (W * 2)).toInt().coerceIn(0, w - 1)
                    val y = ((gy * 2 + oy + 0.5f) * h / (H * 2)).toInt().coerceIn(0, h - 1)
                    val i = y * row + x * px
                    val r = buf.get(i).toInt() and 0xFF
                    val g = buf.get(i + 1).toInt() and 0xFF
                    val b = buf.get(i + 2).toInt() and 0xFF
                    sum += (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                }
                out[gy * W + gx] = sum / 4f
            }
        }
        return out
    }

    /** The frame, upright and at most 1280 px on its long side, as a JPEG in the cache. */
    fun save(context: Context, image: ImageProxy): File {
        val src = image.toBitmap()
        val rot = image.imageInfo.rotationDegrees
        val scale = minOf(1f, 1280f / max(src.width, src.height))
        val m = Matrix().apply {
            postScale(scale, scale)
            postRotate(rot.toFloat())
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        val dir = File(context.cacheDir, "frames").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 60_000) it.delete() }
        val f = File(dir, "frame-${System.nanoTime()}.jpg")
        f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (out !== src) out.recycle()
        src.recycle()
        return f
    }
}
