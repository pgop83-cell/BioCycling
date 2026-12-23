package com.biocycling.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.Component
import com.biocycling.core.FitEngine
import com.biocycling.core.Metric
import com.biocycling.core.Rider
import com.biocycling.core.fmt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-ES"))
fun dayText(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)

@Composable
fun RiderScreen(
    rider: Rider, onBack: () -> Unit, onMeasure: () -> Unit, onBike: (String?) -> Unit, onFit: (String) -> Unit,
    onCamera: (String) -> Unit, onPain: () -> Unit, onDelete: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    Page(rider.name, onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact("${rider.age(RiderStore.year)}", "años", Modifier.weight(1f))
            Fact(fmt(rider.heightCm), "cm de altura", Modifier.weight(1f))
            Fact(fmt(rider.inseamCm), "cm entrepierna", Modifier.weight(1f))
        }
        if (rider.needsRemeasure(RiderStore.today, RiderStore.year)) {
            Panel(color = Ink.watchSoft) {
                Text("¡Seguro que ha crecido!", style = MaterialTheme.typography.titleMedium)
                Text("Han pasado ${RiderStore.today - rider.measuredOnEpochDay} días desde la última medida.", style = MaterialTheme.typography.bodyMedium)
                BigButton("Volver a medir", Modifier.fillMaxWidth(), color = Ink.watch, onClick = onMeasure)
            }
        }
        rider.bikes.forEach { b -> BikePanel(rider, b, { onBike(b.id) }, { onFit(b.id) }, { onCamera(b.id) }) }
        if (rider.bikes.isEmpty()) {
            Panel(color = Ink.sky) {
                Text("Ahora, su bici", style = MaterialTheme.typography.titleLarge)
                Text("Elige marca, modelo y talla, y la app dice a qué medida va cada pieza.", style = MaterialTheme.typography.bodyMedium)
                BigButton("Añadir bici", Modifier.fillMaxWidth()) { onBike(null) }
            }
        } else {
            SoftButton("Añadir otra bici", Modifier.fillMaxWidth()) { onBike(null) }
        }
        Panel(color = Ink.badSoft, onClick = onPain) {
            Text("Dolores y molestias", style = MaterialTheme.typography.titleMedium)
            Text(
                if (rider.pains.isEmpty()) "Señala dónde le duele y mira qué hacer." else "Apuntado: " + rider.pains.joinToString(", ") { it.label.lowercase() },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (rider.sessions.isNotEmpty()) {
            Heading("Grabaciones")
            rider.sessions.asReversed().take(8).forEach { s ->
                Panel {
                    Text(dayText(s.epochDay), style = MaterialTheme.typography.titleSmall)
                    val main = s.metrics.filter { it.metric in listOf(Metric.KNEE_BDC, Metric.TRUNK, Metric.SHOULDER) }
                    main.forEach { m ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${m.metric.label}: ${m.value.toInt()}${m.metric.unit}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            StatusTag(m.status)
                        }
                    }
                    s.advice.take(3).forEach { Muted(it) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LinkButton("Editar medidas", onClick = onMeasure)
            LinkButton("Borrar ciclista", color = Ink.bad) { confirm = true }
        }
    }
    if (confirm) {
        ConfirmDelete("¿Borrar a ${rider.name}?", "Se borran sus medidas, sus bicis y sus grabaciones. No se puede deshacer.", "Borrar ciclista", { confirm = false }, onDelete)
    }
}

@Composable
fun ConfirmDelete(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { LinkButton(action, color = Ink.bad, onClick = onConfirm) }, dismissButton = { LinkButton("Cancelar", onClick = onDismiss) },
)

@Composable
private fun Fact(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Ink.sky).padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Ink.slate)
    }
}

@Composable
private fun BikePanel(r: Rider, b: Bike, onEdit: () -> Unit, onFit: () -> Unit, onCamera: () -> Unit) {
    val fit = remember(r, b) { FitEngine.compute(r, b, RiderStore.year) }
    Panel {
        CyclistArt(fit.geometry, r.heightCm, Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(16.dp)).background(Ink.sky), jersey = jerseyFor(r.id))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.displayName + b.sizeText, style = MaterialTheme.typography.titleMedium)
                Muted(if (b.frame == null) "Falta la talla. Tócala en Editar." else "${b.discipline.label} · sillín a ${fit[Component.SADDLE_HEIGHT]!!.target}")
            }
            LinkButton("Editar", onClick = onEdit)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Ajustar la bici", Modifier.weight(1f), onClick = onFit)
            BigButton("Grabar postura", Modifier.weight(1f), color = Ink.navy, onClick = onCamera)
        }
    }
}
