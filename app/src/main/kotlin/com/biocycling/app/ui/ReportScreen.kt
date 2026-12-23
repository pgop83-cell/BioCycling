package com.biocycling.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.art.FaceArt
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.FitEngine
import com.biocycling.core.Joint
import com.biocycling.core.KeyFrame
import com.biocycling.core.Measurement
import com.biocycling.core.Metric
import com.biocycling.core.Point
import com.biocycling.core.PoseReport
import com.biocycling.core.Rider
import com.biocycling.core.Status
import com.biocycling.core.fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun WorkingScreen(rider: Rider, bike: Bike?, progress: Float, onCancel: () -> Unit) {
    val g = remember(rider, bike) { FitEngine.compute(rider, bike ?: Bike("x"), RiderStore.year).geometry }
    Page("Mirando cada pedalada", null, bottom = { SoftButton("Cancelar", Modifier.weight(1f), onClick = onCancel) }) {
        CyclistArt(g, rider.heightCm, Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(24.dp)).background(Ink.sky), jersey = jerseyFor(rider.id))
        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
        Text("${(progress * 100).toInt()} %. La IA busca 33 puntos del cuerpo en cada imagen. Puede tardar uno o dos minutos: deja la app abierta.", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ReportScreen(
    rider: Rider, report: PoseReport, isStatic: Boolean, saved: Boolean, loadFrame: (Int) -> Bitmap?,
    onCorrect: (KeyFrame) -> Unit, onSave: () -> Unit, onAgain: () -> Unit, onBack: () -> Unit,
) {
    if (report.measurements.isEmpty()) {
        Page("No se ha podido medir", onBack, bottom = { BigButton("Grabar otra vez", Modifier.weight(1f), onClick = onAgain) }) {
            FaceArt(Status.WATCH, Modifier.size(110.dp).align(Alignment.CenterHorizontally))
            report.quality.problems.forEach { Bullet(it) }
        }
        return
    }
    val worst = when {
        report.corrections.any { it.status == Status.ADJUST } -> Status.ADJUST
        report.corrections.any { it.status == Status.WATCH } -> Status.WATCH
        else -> Status.OK
    }
    Page("Tu postura", onBack, bottom = {
        SoftButton("Repetir", Modifier.weight(1f), onClick = onAgain)
        BigButton(if (saved) "Guardado" else "Guardar", Modifier.weight(1f), enabled = !saved, onClick = onSave)
    }) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(worst.soft).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FaceArt(worst, Modifier.size(76.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (worst) {
                        Status.OK -> "¡Vas muy bien!"
                        Status.WATCH -> if (report.quality.reliable) "Casi perfecto" else "Hay que repetirla"
                        else -> "Hay algo que ajustar"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(if (isStatic) "Medido en una foto" else "Medido en ${report.quality.cycles} pedaladas", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!report.quality.reliable) {
            Panel(color = Ink.watchSoft) {
                Text("Qué ha fallado", style = MaterialTheme.typography.titleMedium)
                report.quality.problems.forEach { Bullet(it) }
            }
        }
        FrameReview(report, loadFrame, onCorrect)

        Heading("Qué hacer")
        report.corrections.forEach { c ->
            Panel(color = c.status.soft) {
                Text(c.title, style = MaterialTheme.typography.titleLarge)
                Text(c.detail, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Heading("Tus ángulos")
        Panel { report.measurements.forEach { Gauge(it) } }
        if (isStatic) Muted("Una foto falla más que un vídeo, sobre todo con ropa suelta. Revisa los puntos a mano antes de cambiar nada.")
        Muted("La cámara puede fallar unos 5° en cada ángulo. Por eso los cambios van de 5 en 5 mm y se vuelve a grabar. Con dolor, consulta primero a un médico o fisio.")
    }
}

/** Fotograma con el esqueleto encima. Los puntos se pueden arrastrar para corregir a la IA. */
@Composable
private fun FrameReview(report: PoseReport, loadFrame: (Int) -> Bitmap?, onCorrect: (KeyFrame) -> Unit) {
    if (report.keyFrames.isEmpty()) return
    var index by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val key = report.keyFrames[index.coerceIn(report.keyFrames.indices)]
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key.frameIndex) { bmp = withContext(Dispatchers.IO) { loadFrame(key.frameIndex) } }

    if (report.keyFrames.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            report.keyFrames.forEachIndexed { i, k -> Choice(k.moment.label, i == index, { index = i }, Modifier.weight(1f)) }
        }
    }
    val image = bmp ?: return
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.navy)) {
        FrameCanvas(image, key, editing, onCorrect)
    }
    if (editing) Text("Arrastra cada punto al centro de su articulación. Los ángulos se recalculan al soltar.", style = MaterialTheme.typography.bodyMedium)
    SoftButton(if (editing) "Ya está" else "Corregir los puntos a mano", Modifier.fillMaxWidth()) { editing = !editing }
}

@Composable
private fun FrameCanvas(image: Bitmap, key: KeyFrame, editing: Boolean, onCorrect: (KeyFrame) -> Unit) {
    val picture = remember(image) { image.asImageBitmap() }
    // Se recorta la imagen alrededor del ciclista para verlo grande.
    val crop = remember(image, key.frameIndex) {
        val xs = key.joints.values.map { it.x }
        val ys = key.joints.values.map { it.y }
        val padX = (xs.max() - xs.min()) * .22 + 20
        val top = (ys.min() - (ys.max() - ys.min()) * .30).coerceAtLeast(0.0)
        val bottom = (ys.max() + (ys.max() - ys.min()) * .12).coerceAtMost(image.height.toDouble())
        val l = (xs.min() - padX).coerceAtLeast(0.0)
        val r = (xs.max() + padX).coerceAtMost(image.width.toDouble())
        doubleArrayOf(l, top, (r - l).coerceAtLeast(40.0), (bottom - top).coerceAtLeast(40.0))
    }
    var joints by remember(key) { mutableStateOf(key.joints) }
    var active by remember { mutableStateOf<Joint?>(null) }
    val ratio = (crop[2] / crop[3]).toFloat().coerceIn(.55f, 1.8f)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(ratio).clipToBounds().semantics { contentDescription = "Fotograma con los puntos detectados" }
            .then(
                if (!editing) Modifier else Modifier.pointerInput(key, crop) {
                    val k = minOf(size.width / crop[2], size.height / crop[3])
                    val ox = (size.width - crop[2] * k) / 2
                    val oy = (size.height - crop[3] * k) / 2
                    detectDragGestures(
                        onDragStart = { p ->
                            active = joints.minByOrNull { (_, q) -> hypot(ox + (q.x - crop[0]) * k - p.x, oy + (q.y - crop[1]) * k - p.y) }
                                ?.takeIf { (_, q) -> hypot(ox + (q.x - crop[0]) * k - p.x, oy + (q.y - crop[1]) * k - p.y) < 40.dp.toPx() }?.key
                        },
                        onDrag = { change, d ->
                            active?.let { j ->
                                change.consume()
                                joints = joints + (j to joints.getValue(j) + Point(d.x / k, d.y / k))
                            }
                        },
                        onDragEnd = { if (active != null) onCorrect(key.copy(joints = joints)); active = null },
                        onDragCancel = { joints = key.joints; active = null },
                    )
                },
            ),
    ) {
        val k = minOf(size.width / crop[2], size.height / crop[3])
        val ox = (size.width - crop[2] * k) / 2
        val oy = (size.height - crop[3] * k) / 2
        drawImage(
            picture, IntOffset(crop[0].toInt(), crop[1].toInt()), IntSize(crop[2].toInt(), crop[3].toInt()),
            IntOffset(ox.toInt(), oy.toInt()), IntSize((crop[2] * k).toInt(), (crop[3] * k).toInt()),
        )
        fun at(j: Joint) = joints.getValue(j).let { Offset((ox + (it.x - crop[0]) * k).toFloat(), (oy + (it.y - crop[1]) * k).toFloat()) }
        for ((a, b) in bones) {
            drawLine(Ink.navy.copy(alpha = .5f), at(a), at(b), 7.dp.toPx(), StrokeCap.Round)
            drawLine(Ink.yellow, at(a), at(b), 3.5.dp.toPx(), StrokeCap.Round)
        }
        for (j in Joint.entries) {
            val r = if (j == active) 13.dp else if (editing) 9.dp else 6.dp
            drawCircle(if (editing) Ink.orange else Ink.navy, r.toPx(), at(j))
            // Al corregir, el centro queda hueco para ver la articulación.
            drawCircle(if (editing) Ink.white.copy(alpha = .35f) else Ink.white, r.toPx() * .6f, at(j))
        }
    }
}

/** Medida sobre su rango: la zona verde es la recomendada. */
@Composable
private fun Gauge(m: Measurement) {
    val value = if (m.metric == Metric.HIP_BOUNCE || m.metric == Metric.KNEE_FORWARD) fmt(m.value) else m.value.roundToInt().toString()
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.metric.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(value + (if (m.metric.unit == "°") "°" else " ${m.metric.unit}"), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
            StatusTag(m.status)
        }
        val r = m.range
        if (r != null) {
            val open = r.max >= 180
            val hi = if (open) r.min + 45 else r.max
            val span = (hi - r.min).coerceAtLeast(1.0)
            val lo = r.min - span * .8
            val top = hi + span * .8
            Canvas(Modifier.fillMaxWidth().size(18.dp).semantics { contentDescription = "Recomendado de ${fmt(r.min)} a ${if (open) "más" else fmt(r.max)}" }) {
                fun x(v: Double) = ((v - lo) / (top - lo)).coerceIn(.02, .98).toFloat() * size.width
                val h = 10.dp.toPx()
                val y = (size.height - h) / 2
                drawRoundRect(Ink.line, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
                val end = if (open) size.width else x(r.max)
                drawRoundRect(androidx.compose.ui.graphics.Color(0xFF7ACB92), Offset(x(r.min), y), Size(end - x(r.min), h), CornerRadius(h / 2))
                drawCircle(Ink.white, 9.dp.toPx(), Offset(x(m.value), size.height / 2))
                drawCircle(m.status.color, 6.5.dp.toPx(), Offset(x(m.value), size.height / 2))
            }
        }
        Muted(m.metric.explain)
    }
}
