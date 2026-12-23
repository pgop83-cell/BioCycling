package com.biocycling.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.BodyMapArt
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.data.RiderStore
import com.biocycling.app.update.UpdateState
import com.biocycling.core.Bike
import com.biocycling.core.FitEngine
import com.biocycling.core.Rider

private val jerseys = listOf(Color(0xFFFFC933), Color(0xFF7CC8F2), Color(0xFFFF9A7B), Color(0xFF9BD07A), Color(0xFFC6A6F0))
fun jerseyFor(id: String): Color = jerseys[(id.hashCode() and 0x7fffffff) % jerseys.size]

private val demo = Rider("demo", "", RiderStore.year - 11, 145.0, 67.0)

@Composable
fun HomeScreen(riders: List<Rider>, update: UpdateState, onUpdate: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onPain: () -> Unit, onInfo: () -> Unit) {
    Page("BioCycling", null, bottom = {
        BigButton(if (riders.isEmpty()) "Añadir al primer ciclista" else "Añadir ciclista", Modifier.weight(1f), onClick = onNew)
    }) {
        UpdateBanner(update, onUpdate)
        val fit = FitEngine.compute(demo, Bike("demo", crankMm = 140.0), RiderStore.year)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink.sky)) {
            CyclistArt(fit.geometry, 145.0, Modifier.fillMaxWidth().aspectRatio(1.45f).padding(horizontal = 12.dp))
            if (riders.isEmpty()) {
                Text(
                    "Mide, ajusta la bici y grábate. Pedalear no debe doler.",
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp), style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        if (riders.isNotEmpty()) {
            Heading("Tu equipo")
            riders.forEach { r -> RiderRow(r) { onOpen(r.id) } }
        }
        Panel(color = Color(0xFFFFE9E1), onClick = onPain) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BodyMapArt(Modifier.size(width = 128.dp, height = 64.dp).clearAndSetSemantics {})
                Column(Modifier.weight(1f)) {
                    Text("¿Te duele algo?", style = MaterialTheme.typography.titleMedium)
                    Text("Señálalo en el dibujo", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        LinkButton("Cómo funciona, límites y versión", onClick = onInfo)
    }
}

@Composable
private fun RiderRow(r: Rider, onClick: () -> Unit) {
    val remeasure = r.needsRemeasure(RiderStore.today, RiderStore.year)
    Panel(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(r)
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium)
                Muted("${r.age(RiderStore.year)} años · ${r.bikes.firstOrNull()?.displayName ?: "Sin bici todavía"}")
            }
        }
        if (remeasure) {
            Text(
                "Toca volver a medir: han pasado ${(RiderStore.today - r.measuredOnEpochDay)} días",
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.watchSoft).padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
fun Avatar(r: Rider) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(jerseyFor(r.id)).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(r.name.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
fun UpdateBanner(s: UpdateState, onUpdate: () -> Unit) {
    when (s) {
        is UpdateState.Available -> Panel(color = Ink.okSoft) {
            Text("Hay una versión nueva: ${s.release.version}", style = MaterialTheme.typography.titleMedium)
            s.release.body?.lineSequence()?.map { it.trim().removePrefix("- ").removePrefix("* ") }?.filter { it.isNotBlank() && !it.startsWith("#") }?.take(3)?.forEach { Muted(it) }
            BigButton("Actualizar ahora", Modifier.fillMaxWidth(), color = Ink.ok, onClick = onUpdate)
        }
        is UpdateState.Downloading -> Panel(color = Ink.sky) {
            Text("Descargando la versión ${s.release.version}: ${(s.progress * 100).toInt()} %", style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator({ s.progress }, Modifier.fillMaxWidth())
        }
        is UpdateState.Installing -> Panel(color = Ink.sky) {
            Text("Instalando la versión ${s.release.version}. La app se cerrará un momento.", style = MaterialTheme.typography.titleSmall)
        }
        else -> Unit
    }
}
