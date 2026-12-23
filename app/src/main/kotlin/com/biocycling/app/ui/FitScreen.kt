package com.biocycling.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.biocycling.app.art.SceneScale
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.Component
import com.biocycling.core.FitEngine
import com.biocycling.core.FitResult
import com.biocycling.core.Recommendation
import com.biocycling.core.Rider
import com.biocycling.core.Status

/** Posición recomendada: un dibujo con marcadores y el detalle de la pieza elegida. */
@Composable
fun FitScreen(rider: Rider, bike: Bike, onBack: () -> Unit, onCamera: () -> Unit, onEditBike: () -> Unit) {
    val context = LocalContext.current
    val fit = remember(rider, bike) { FitEngine.compute(rider, bike, RiderStore.year) }
    val first = fit.recommendations.firstOrNull { it.status == Status.ADJUST } ?: fit[Component.SADDLE_HEIGHT]!!
    var chosen by rememberSaveable { mutableStateOf(first.component) }
    val selected = fit[chosen] ?: first
    val number = { c: Component -> fit.recommendations.indexOfFirst { it.component == c } + 1 }

    Page("Ajustar la bici", onBack, bottom = { BigButton("Comprobar con la cámara", Modifier.weight(1f), color = Ink.navy, onClick = onCamera) }) {
        Text("Toca un número para ver cómo va esa pieza.", style = MaterialTheme.typography.bodyLarge)
        Box(Modifier.fillMaxWidth().aspectRatio(1.18f).clip(RoundedCornerShape(24.dp)).background(Ink.sky)) {
            CyclistArt(fit.geometry, rider.heightCm, Modifier.fillMaxSize(), pedaling = false, highlight = selected.component, jersey = jerseyFor(rider.id))
            Markers(fit, rider.heightCm, selected.component, number) { chosen = it }
        }
        Detail(selected, number(selected.component))
        fit.warnings.forEach { Panel(color = Ink.watchSoft) { Text(it, style = MaterialTheme.typography.bodyMedium) } }

        Heading("Todas las piezas")
        Panel(padding = 6.dp) {
            fit.recommendations.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (r == selected) Ink.sky else Ink.white)
                        .clickable(role = Role.Button) { chosen = r.component }.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Badge(number(r.component), r.status, false)
                    Column(Modifier.weight(1f)) {
                        Text(r.component.label, style = MaterialTheme.typography.titleSmall)
                        Text(r.target, style = MaterialTheme.typography.bodyMedium, color = Ink.slate)
                    }
                    if (r.status != Status.UNKNOWN) StatusTag(r.status)
                }
            }
        }
        if (bike.saddleHeightCm == null) SoftButton("Medir cómo está la bici ahora", Modifier.fillMaxWidth(), onClick = onEditBike)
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
    appendLine("BioCycling: ${r.name}, ${b.displayName}")
    f.recommendations.forEach { appendLine("${it.component.label}: ${it.target}" + (it.current?.let { c -> " (ahora $c)" } ?: "")) }
    append("Es un punto de partida. Cambios de 5 en 5 mm, y si hay dolor que no se va, al médico o fisio.")
}

@Composable
private fun Markers(fit: FitResult, heightCm: Double, selected: Component, number: (Component) -> Int, onPick: (Component) -> Unit) {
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
private fun Detail(r: Recommendation, n: Int) {
    var more by rememberSaveable(r.component) { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Badge(n, r.status, true)
            Text(r.component.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (r.status != Status.UNKNOWN) StatusTag(r.status)
        }
        Text(r.target, style = if (r.target.length <= 18) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, color = Ink.blue)
        r.current?.let { Text("Ahora: $it", style = MaterialTheme.typography.titleSmall) }
        Text(r.action, style = MaterialTheme.typography.bodyLarge)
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

@Composable
fun Labeled(title: String, text: String) = Column {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Ink.slate)
}
