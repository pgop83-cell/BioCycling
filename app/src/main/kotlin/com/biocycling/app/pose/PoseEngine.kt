package com.biocycling.app.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.biocycling.core.Landmark
import com.biocycling.core.PoseFrame
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

/** Red neuronal de MediaPipe que localiza 33 puntos del cuerpo. Se ejecuta entera en el móvil. */
object PoseEngine {
    private const val LIVE_MODEL = "pose_landmarker_full.task"
    private const val PRECISE_MODEL = "pose_landmarker_heavy.task"

    private fun options(model: String, mode: RunningMode) = PoseLandmarker.PoseLandmarkerOptions.builder()
        // En CPU: algo más lento que la GPU, pero igual de fiable en todos los móviles.
        .setBaseOptions(BaseOptions.builder().setModelAssetPath(model).setDelegate(Delegate.CPU).build())
        .setRunningMode(mode)
        .setNumPoses(1)
        .setMinPoseDetectionConfidence(0.5f)
        .setMinPosePresenceConfidence(0.5f)
        .setMinTrackingConfidence(0.5f)

    fun live(context: Context, onResult: (PoseFrame?) -> Unit): PoseLandmarker = PoseLandmarker.createFromOptions(
        context,
        options(LIVE_MODEL, RunningMode.LIVE_STREAM)
            .setResultListener { r, image -> onResult(frame(r, r.timestampMs(), image.width, image.height)) }
            .setErrorListener { onResult(null) }
            .build(),
    )

    fun forVideo(context: Context): PoseLandmarker = PoseLandmarker.createFromOptions(context, options(PRECISE_MODEL, RunningMode.VIDEO).build())

    fun forPhoto(context: Context): PoseLandmarker = PoseLandmarker.createFromOptions(context, options(PRECISE_MODEL, RunningMode.IMAGE).build())

    fun PoseLandmarker.detectVideo(b: Bitmap, timeMs: Long): PoseFrame =
        frame(detectForVideo(BitmapImageBuilder(b).build(), timeMs), timeMs, b.width, b.height)

    fun PoseLandmarker.detectPhoto(b: Bitmap): PoseFrame = frame(detect(BitmapImageBuilder(b).build()), 0, b.width, b.height)

    private fun frame(r: PoseLandmarkerResult, timeMs: Long, w: Int, h: Int): PoseFrame {
        val pts: List<NormalizedLandmark> = r.landmarks().firstOrNull().orEmpty()
        return PoseFrame(timeMs, pts.map { Landmark(it.x().toDouble() * w, it.y().toDouble() * h, it.visibility().orElse(0f).toDouble()) })
    }
}

fun Bitmap.rotated(degrees: Int): Bitmap =
    if (degrees % 360 == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

fun Bitmap.fitWithin(maxSide: Int): Bitmap {
    val m = maxOf(width, height)
    if (m <= maxSide) return this
    val k = maxSide.toFloat() / m
    return Bitmap.createScaledBitmap(this, (width * k).toInt(), (height * k).toInt(), true)
}
