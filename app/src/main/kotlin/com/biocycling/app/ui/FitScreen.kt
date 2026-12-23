package com.biocycling.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.BikeLayout
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.art.FaceArt
import com.biocycling.app.art.SceneScale
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.Component
import com.biocycling.core.FitEngine
import com.biocycling.core.FitResult
import com.biocycling.core.PainZone
import com.biocycling.core.Plan
import com.biocycling.core.Recommendation
import com.biocycling.core.Rider
import com.biocycling.core.Risk
import com.biocycling.core.RiskAdvisor
import com.biocycling.core.Status
import com.biocycling.core.fmt

/** Posición recomendada: un dibujo con marcadores y el detalle de la pieza elegida. */
@Composable
fun FitScreen(rider: Rider, bike: Bike, onBack: () -> Unit, onCamera: () -> Unit, onEditBike: () -> Unit, onBike: (Bike) -> Unit, onZone: (PainZone) -> Unit) {
    val context = LocalContext.current
    val fit = remember(rider, bike) { FitEngine.compute(rider, bike, RiderStore.year) }
    val steps = remember(fit, bike) { Plan.steps(fit, bike, Plan.bestSize(rider, bike, RiderStore.year)) }
    val risks = remember(fit) { RiskAdvisor.risks(fit) }
    var chosen by rememberSaveable { mutableStateOf<Component?>(null) }
    val number = { c: Component -> fit.recommendations.indexOfFirst { it.component == c } + 1 }

    Page("Ajustar la bici", onBack, bottom = { BigButton("Comprobar con la cámara", Modifier.weight(1f), color = Ink.navy, onClick = onCamera) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(bike.displayName + bike.sizeText, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            LinkButton("Cambiar", onClick = onEditBike)
        }
        if (bike.frame == null) {
            Panel(color = Ink.watchSoft) {
                Text("Falta la talla de la bici", style = MaterialTheme.typography.titleMedium)
                Text("Con la talla, la app dice si es la suya y qué potencia y espaciadores poner.", style = MaterialTheme.typography.bodyMedium)
                BigButton("Elegir la talla", Modifier.fillMaxWidth(), onClick = onEditBike)
            }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(1.18f).clip(RoundedCornerShape(24.dp)).background(Ink.sky)) {
            CyclistArt(fit.geometry, rider.heightCm, Modifier.fillMaxSize(), pedaling = false, highlight = chosen, jersey = jerseyFor(rider.id))
            Markers(fit, rider.heightCm, chosen, number) { chosen = it }
        }
        Heading("Qué hay que hacer")
        Muted("En este orden. Toca un paso para ver cómo se mide o para apuntar cómo lo lleva.")
        steps.forEach { step ->
            if (step.component == chosen) {
                val into = remember { BringIntoViewRequester() }
                LaunchedEffect(Unit) { into.bringIntoView() }
                Box(Modifier.bringIntoViewRequester(into)) {
                    Detail(fit[step.component]!!, number(step.component), step.text, risks.firstOrNull { it.component == step.component }, bike, onBike)
                }
            } else {
                Panel(padding = 12.dp, onClick = { chosen = step.component }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Badge(number(step.component), step.status, false)
                        Column(Modifier.weight(1f)) {
                            Text(step.component.label, style = MaterialTheme.typography.titleSmall, color = Ink.slate)
                            Text(step.text, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (step.status == Status.ADJUST || step.status == Status.WATCH) FaceArt(step.status, Modifier.size(26.dp))
                    }
                }
            }
        }
        if (risks.isNotEmpty()) RiskSection(risks, onZone) { chosen = it }
        fit.warnings.forEach { Panel(color = Ink.watchSoft) { Text(it, style = MaterialTheme.typography.bodyMedium) } }

        Panel(color = Ink.sky) {
            Text("Cómo hacer los cambios", style = MaterialTheme.typography.titleMedium)
            Text("1. Primero el sillín, después el manillar.\n2. Una sola cosa cada vez, de 5 en 5 mm.\n3. Dos o tres salidas suaves antes del siguiente cambio.\n4. Marca con cinta la posición de antes, por si hay que volver.", style = MaterialTheme.typography.bodyMedium)
            Text("Aprieta cada tornillo con el par que marca el fabricante y respeta la marca de altura mínima de la tija.", style = MaterialTheme.typography.titleSmall)
        }
        SoftButton("Compartir la ficha", Modifier.fillMaxWidth()) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fitText(rider, bike, fit))
            context.startActivity(Intent.createChooser(send, "Compartir la ficha"))
        }
    }
}

private fun fitText(r: Rider, b: Bike, f: FitResult) = buildString {
    appendLine("BioCycling: ${r.name}, ${b.displayName}${b.sizeText}")
    Plan.steps(f, b, Plan.bestSize(r, b, RiderStore.year)).forEachIndexed { i, s -> appendLine("${i + 1}. ${s.component.label}: ${s.text}") }
    append("Es un punto de partida. Cambios de 5 en 5 mm, y si hay dolor que no se va, al médico o fisio.")
}

@Composable
private fun Markers(fit: FitResult, heightCm: Double, selected: Component?, number: (Component) -> Int, onPick: (Component) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val layout = remember(fit) { BikeLayout(fit.geometry, heightCm) }
        val scale = SceneScale(layout, Size(w, h), minOf(w, h) * 0.05f)
        val half = with(density) { 22.dp.toPx() }
        fit.recommendations.sortedBy { it.component == selected }.forEach { r ->
            val p = scale(layout.anchor(r.component))
            Box(
                Modifier.offset { IntOffset((p.x - half).toInt().coerceIn(0, (w - 2 * half).toInt()), (p.y - half).toInt().coerceIn(0, (h - 2 * half).toInt())) }
                    .size(44.dp).clip(CircleShape).clickable(role = Role.Button) { onPick(r.component) }
                    .semantics { contentDescription = "${r.component.label}, ${r.status.word}" },
                contentAlignment = Alignment.Center,
            ) { Badge(number(r.component), r.status, r.component == selected) }
        }
    }
}

@Composable
private fun Badge(n: Int, s: Status, big: Boolean) {
    Box(
        Modifier.size(if (big) 36.dp else 28.dp).clip(CircleShape).background(if (big) Ink.navy else s.color).border(2.dp, Ink.white, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text("$n", color = Ink.white, style = if (big) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium) }
}

@Composable
private fun Detail(r: Recommendation, n: Int, step: String, risk: Risk?, bike: Bike, onBike: (Bike) -> Unit) {
    var more by rememberSaveable(r.component) { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Badge(n, r.status, true)
            Text(r.component.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (r.status != Status.UNKNOWN) StatusTag(r.status)
        }
        Text(r.target, style = if (r.target.length <= 18) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, color = Ink.blue)
        val stock = r.component in bike.stock
        if (r.component != Component.FRAME) r.current?.let { Text(if (stock) "De serie: $it" else "Ahora: $it", style = MaterialTheme.typography.titleSmall) }
        Text(step, style = MaterialTheme.typography.titleMedium)
        if (r.status != Status.UNKNOWN && r.action != step) Text(r.action, style = MaterialTheme.typography.bodyMedium)
        if (stock) Muted("Es lo que monta el fabricante en esta talla. Míralo en la bici por si se ha cambiado.")
        risk?.let { Text(it.longTerm, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(it.status.soft).padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
        NowInput(r, bike, onBike)
        if (more) {
            r.range?.let { Labeled("Vale cualquier valor", it) }
            Labeled("Cómo se mide", r.howToMeasure)
            Labeled("Por qué importa", r.why)
            Labeled("Qué respaldo tiene", r.evidence.label)
            SourceLine(r.sources)
        }
        LinkButton(if (more) "Ver menos" else "Cómo se mide y por qué") { more = !more }
    }
}

/** Valores admitidos al apuntar cómo está cada pieza. */
private val limits = mapOf(
    Component.CRANK to (80.0..190.0), Component.SADDLE_HEIGHT to (25.0..95.0), Component.SETBACK to (-5.0..25.0), Component.REACH to (20.0..75.0),
    Component.BAR_HEIGHT to (40.0..125.0), Component.BAR_WIDTH to (28.0..85.0), Component.STEM to (20.0..150.0),
)

/** "¿Cómo la lleva ahora?": se escribe y la app compara al momento. */
@Composable
private fun NowInput(r: Recommendation, bike: Bike, onBike: (Bike) -> Unit) {
    val c = r.component
    val range = limits[c] ?: return
    val unit = if (c == Component.CRANK || c == Component.STEM) "mm" else "cm"
    val noted = r.current != null && c !in bike.stock
    var open by rememberSaveable(c, bike.id) { mutableStateOf(false) }
    if (!open) {
        SoftButton(if (noted) "Cambiar lo apuntado" else "¿Cómo la lleva ahora?", Modifier.fillMaxWidth()) { open = true }
        return
    }
    var a by rememberSaveable(c, bike.id) { mutableStateOf("") }
    var b by rememberSaveable(c, bike.id) { mutableStateOf("") }
    var error by rememberSaveable(c, bike.id) { mutableStateOf(false) }
    val two = c == Component.BAR_HEIGHT
    Muted(r.howToMeasure)
    if (two) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("Suelo a sillín", a, { a = it }, unit, Modifier.weight(1f))
            NumberField("Suelo a manillar", b, { b = it }, unit, Modifier.weight(1f))
        }
    } else {
        NumberField("Ahora mide", a, { a = it }, unit, signed = c == Component.SETBACK)
    }
    if (error) Text("Revisa el número: debe estar entre ${fmt(range.start)} y ${fmt(range.endInclusive)} $unit.", style = MaterialTheme.typography.titleSmall, color = Ink.bad)
    BigButton("Comparar", Modifier.fillMaxWidth()) {
        val x = a.toNumber()?.takeIf { it in range }
        val y = if (two) b.toNumber()?.takeIf { it in range } else 0.0
        error = x == null || y == null
        if (x != null && y != null) { onBike(bike.withCurrent(c, x - y)); open = false }
    }
    if (noted) LinkButton("Borrar lo apuntado") { onBike(bike.withCurrent(c, null)); open = false }
}

/** Qué puede doler con la bici como está, dibujado en el cuerpo y pieza a pieza. */
@Composable
private fun RiskSection(risks: List<Risk>, onZone: (PainZone) -> Unit, onPick: (Component) -> Unit) {
    val zones = risks.flatMap { it.zones }.distinct()
    Heading("Si se queda así, ¿qué puede doler?")
    if (zones.isNotEmpty()) {
        BodyDots(zones.toSet(), Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(24.dp)).background(Ink.sky))
    }
    risks.forEach { r ->
        Panel(padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(r.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                StatusTag(r.status)
            }
            if (r.zones.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.zones.forEach { z ->
                        Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { onZone(z) }, contentAlignment = Alignment.Center) {
                            Text(z.label, Modifier.clip(CircleShape).background(Ink.badSoft).padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = Ink.navy)
                        }
                    }
                }
            }
            LinkButton("Ver cómo se corrige") { onPick(r.component) }
        }
    }
    Muted("Son relaciones descritas en estudios de ciclistas, no un diagnóstico. Si ya le duele, entra en la zona y mira las señales de alarma.")
}

val Bike.sizeText: String get() = frame?.name?.takeIf { it != "Única" }?.let { ", talla $it" }.orEmpty()

@Composable
fun Labeled(title: String, text: String) = Column {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Ink.slate)
}
