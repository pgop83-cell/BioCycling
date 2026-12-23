package com.biocycling.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.util.Log
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.biocycling.app.art.CameraSetupArt
import com.biocycling.app.pose.PoseEngine
import com.biocycling.app.pose.rotated
import com.biocycling.core.Bike
import com.biocycling.core.Joint
import com.biocycling.core.PoseFrame
import com.biocycling.core.Rider
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

private const val RECORD_SECONDS = 15

@Composable
fun CameraGuide(rider: Rider, onBack: () -> Unit, onLive: () -> Unit, onImport: (Uri) -> Unit) {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) onLive() else denied = true }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(onImport) }
    Page("Grabar la postura", onBack, bottom = {
        BigButton("Abrir la cámara", Modifier.weight(1f)) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onLive() else ask.launch(Manifest.permission.CAMERA)
        }
    }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink.sky).padding(14.dp)) { CameraSetupArt(Modifier.fillMaxWidth()) }
        Bullet("Bici en un rodillo, o alguien que la sujete para la foto.")
        Bullet("Móvil de lado, a unos 3 metros y a la altura de la cadera, apoyado y recto.")
        Bullet("Ropa ajustada, con la rodilla y el tobillo a la vista. Buena luz.")
        Bullet("Zapatillas y casco como cuando sale, y las manos donde las lleva siempre.")
        if (denied) Panel(color = Ink.watchSoft) { Text("Sin permiso de cámara no se puede grabar. Actívalo en Ajustes > Aplicaciones > BioCycling, o elige un vídeo ya grabado.", style = MaterialTheme.typography.bodyMedium) }
        SoftButton("Elegir un vídeo o una foto", Modifier.fillMaxWidth()) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
        Panel(color = Ink.okSoft) {
            Text("Las imágenes no salen del móvil", style = MaterialTheme.typography.titleMedium)
            Text("La IA funciona aquí dentro, sin internet. Al terminar se borran y solo quedan los números." + if (rider.age(com.biocycling.app.data.RiderStore.year) < 18) " Pide permiso a su familia antes de grabar." else "", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private enum class Phase { READY, COUNTDOWN, RECORDING }

@SuppressLint("ClickableViewAccessibility")
@Composable
fun LiveCamera(rider: Rider, bike: Bike?, model: CaptureModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    var pose by remember { mutableStateOf<PoseFrame?>(null) }
    var frameSize by remember { mutableStateOf(1 to 1) }
    var phase by remember { mutableStateOf(Phase.READY) }
    var photo by rememberSaveable { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(0) }
    var roll by remember { mutableDoubleStateOf(0.0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    val wantPhoto = remember { AtomicBoolean(false) }
    val closed = remember { AtomicBoolean(false) }
    val currentRider by rememberUpdatedState(rider)
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }.getOrNull() }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }

    BackHandler { onClose() }
    LevelSensor { roll = it }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        val worker = Executors.newSingleThreadExecutor()
        val net = AtomicReference<PoseLandmarker?>(null)
        worker.execute {
            try {
                net.set(PoseEngine.live(context) { f -> view.post { if (!closed.get()) pose = f } })
            } catch (e: Throwable) {
                Log.e("LiveCamera", "No arranca la detección", e)
                view.post { problem = "La detección en directo no funciona en este móvil. Puedes grabar igualmente." }
            }
        }
        fun onFrame(p: ImageProxy) {
            val bmp = p.use { it.toBitmap().rotated(it.imageInfo.rotationDegrees) }
            if (closed.get()) return
            if (wantPhoto.compareAndSet(true, false)) {
                val r = roll
                view.post { model.analyzePhoto(bmp, r, currentRider, bike) }
                return
            }
            view.post { frameSize = bmp.width to bmp.height }
            net.get()?.detectAsync(BitmapImageBuilder(bmp).build(), android.os.SystemClock.uptimeMillis())
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (closed.get()) return@addListener
            try {
                val provider = future.get()
                val rotation = view.display?.rotation ?: Surface.ROTATION_0
                val wide = AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                val preview = Preview.Builder().setTargetRotation(rotation).setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(wide).build()).build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setTargetRotation(rotation)
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setAspectRatioStrategy(wide)
                            .setResolutionStrategy(ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
                    .also { a -> a.setAnalyzer(worker) { onFrame(it) } }
                val video = VideoCapture.Builder(
                    Recorder.Builder().setAspectRatio(AspectRatio.RATIO_16_9)
                        .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.higherQualityOrLowerThan(Quality.HD))).build(),
                ).setTargetRotation(rotation).build()
                provider.unbindAll()
                try {
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, video)
                    recorder = video
                } catch (e: IllegalArgumentException) {
                    // Móviles que no admiten las tres salidas a la vez: se renuncia al esqueleto en directo, no al vídeo.
                    Log.w("LiveCamera", "Sin análisis en directo", e)
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, video)
                    recorder = video
                    problem = "Este móvil no puede grabar y detectar a la vez. Graba sin esqueleto: el análisis se hace después."
                }
            } catch (e: Exception) {
                Log.e("LiveCamera", "No arranca la cámara", e)
                problem = "No se puede abrir la cámara. Cierra otras apps que la usen o elige un vídeo."
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            closed.set(true)
            view.keepScreenOn = false
            recording?.stop()
            if (future.isDone) runCatching { future.get().unbindAll() }
            worker.execute { net.getAndSet(null)?.close() }
            worker.shutdown()
            tone?.release()
        }
    }

    LaunchedEffect(phase) {
        when (phase) {
            Phase.READY -> Unit
            Phase.COUNTDOWN -> {
                for (i in 10 downTo 1) {
                    left = i
                    if (i <= 3) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                    delay(1000)
                }
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
                if (photo) {
                    phase = Phase.READY
                    wantPhoto.set(true)
                } else {
                    phase = Phase.RECORDING
                }
            }
            Phase.RECORDING -> {
                val video = recorder
                if (video == null) {
                    problem = "La cámara todavía no está lista. Inténtalo otra vez."
                    phase = Phase.READY
                    return@LaunchedEffect
                }
                val file = model.newVideoFile()
                val startRoll = roll
                recording = video.output.prepareRecording(context, FileOutputOptions.Builder(file).build()).start(ContextCompat.getMainExecutor(context)) { e ->
                    if (e is VideoRecordEvent.Finalize && !closed.get()) {
                        recording = null
                        if (e.hasError() && file.length() == 0L) {
                            problem = "La grabación ha fallado. Inténtalo otra vez."
                            phase = Phase.READY
                        } else {
                            model.analyzeVideo(Uri.fromFile(file), startRoll, currentRider, bike)
                        }
                    }
                }
                for (i in RECORD_SECONDS downTo 1) { left = i; delay(1000) }
                tone?.startTone(ToneGenerator.TONE_PROP_ACK, 600)
                recording?.stop()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        pose?.let { Skeleton(it, frameSize, Modifier.fillMaxSize()) }

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.clip(CircleShape).background(Ink.white)) { BackButton(onClose) }
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val c = liveChecks(pose, frameSize, roll)
                Check("Te veo entero", c.whole)
                Check("Estás de lado", c.side)
                Check(if (c.level) "Móvil recto" else "Endereza el móvil: ${abs(roll).toInt()}°", c.level)
            }
        }

        if (phase != Phase.READY) {
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(28.dp)).background(Ink.navy.copy(alpha = .82f)).padding(horizontal = 34.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$left", style = MaterialTheme.typography.displaySmall, color = Ink.yellow)
                Text(if (phase == Phase.COUNTDOWN) (if (photo) "Quieto, pedal abajo" else "¡A la bici!") else "Pedalea normal", style = MaterialTheme.typography.titleLarge, color = Ink.white)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Ink.navy.copy(alpha = .72f)).navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            problem?.let { Text(it, color = Ink.white, style = MaterialTheme.typography.bodyMedium) }
            if (phase == Phase.READY) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Choice("Vídeo pedaleando", !photo, { photo = false }, Modifier.weight(1f), "Lo más preciso")
                    Choice("Foto parado", photo, { photo = true }, Modifier.weight(1f), "Pedal abajo del todo")
                }
                BigButton(if (photo) "Foto en 10 segundos" else "Grabar en 10 segundos", Modifier.fillMaxWidth(), color = Ink.orange.copy(red = .80f, green = .24f, blue = .12f)) { problem = null; phase = Phase.COUNTDOWN }
            } else {
                SoftButton("Cancelar", Modifier.fillMaxWidth()) { if (phase == Phase.RECORDING) onClose() else phase = Phase.READY }
            }
        }
    }
}

private class Checks(val whole: Boolean, val side: Boolean, val level: Boolean)

private fun liveChecks(p: PoseFrame?, size: Pair<Int, Int>, roll: Double): Checks {
    val l = p?.landmarks?.takeIf { it.size >= 33 } ?: return Checks(false, false, abs(roll) < 4)
    val left = Joint.entries.sumOf { l[it.left].visibility } >= Joint.entries.sumOf { l[it.right].visibility }
    val whole = Joint.entries.all { j ->
        val q = l[j.index(left)]
        q.visibility > .5 && q.x > 0 && q.y > 0 && q.x < size.first && q.y < size.second
    }
    val trunk = (l[11].point - l[23].point).length().coerceAtLeast(1.0)
    val side = (abs(l[11].x - l[12].x) + abs(l[23].x - l[24].x)) / 2 / trunk < .35
    return Checks(whole, side, abs(roll) < 4)
}

@Composable
private fun Check(text: String, ok: Boolean) = Row(
    Modifier.clip(CircleShape).background(if (ok) Ink.okSoft else Ink.watchSoft).padding(start = 5.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    com.biocycling.app.art.FaceArt(if (ok) com.biocycling.core.Status.OK else com.biocycling.core.Status.WATCH, Modifier.size(22.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

val bones = listOf(
    Joint.SHOULDER to Joint.HIP, Joint.HIP to Joint.KNEE, Joint.KNEE to Joint.ANKLE, Joint.ANKLE to Joint.HEEL, Joint.HEEL to Joint.TOE, Joint.ANKLE to Joint.TOE,
    Joint.SHOULDER to Joint.ELBOW, Joint.ELBOW to Joint.WRIST,
)

@Composable
private fun Skeleton(p: PoseFrame, size: Pair<Int, Int>, modifier: Modifier) = Canvas(modifier) {
    val l = p.landmarks
    if (l.size < 33) return@Canvas
    val left = Joint.entries.sumOf { l[it.left].visibility } >= Joint.entries.sumOf { l[it.right].visibility }
    val k = minOf(this.size.width / size.first, this.size.height / size.second)
    val ox = (this.size.width - size.first * k) / 2
    val oy = (this.size.height - size.second * k) / 2
    fun at(j: Joint) = l[j.index(left)].let { Offset(ox + it.x.toFloat() * k, oy + it.y.toFloat() * k) }
    fun seen(j: Joint) = l[j.index(left)].visibility > .5
    for ((a, b) in bones) if (seen(a) && seen(b)) {
        drawLine(Ink.navy.copy(alpha = .5f), at(a), at(b), 8.dp.toPx(), StrokeCap.Round)
        drawLine(Ink.yellow, at(a), at(b), 4.5.dp.toPx(), StrokeCap.Round)
    }
    for (j in Joint.entries) if (seen(j)) {
        drawCircle(Ink.navy, 7.dp.toPx(), at(j))
        drawCircle(Ink.white, 4.5.dp.toPx(), at(j))
    }
}

/** Giro de la imagen en grados según la gravedad: 0 con el móvil recto, positivo hacia la derecha. */
@Composable
private fun LevelSensor(onRoll: (Double) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val callback by rememberUpdatedState(onRoll)
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            private var fx = 0.0
            private var fy = 0.0
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(e: SensorEvent) {
                val gx = e.values[0].toDouble()
                val gy = e.values[1].toDouble()
                val (x, y) = when (view.display?.rotation) {
                    Surface.ROTATION_90 -> -gy to gx
                    Surface.ROTATION_180 -> -gx to -gy
                    Surface.ROTATION_270 -> gy to -gx
                    else -> gx to gy
                }
                fx = fx * .85 + x * .15
                fy = fy * .85 + y * .15
                // Con el móvil casi tumbado el giro no significa nada.
                if (fx * fx + fy * fy > 9) callback(atan2(fx, fy) * 180 / PI)
            }
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
}
