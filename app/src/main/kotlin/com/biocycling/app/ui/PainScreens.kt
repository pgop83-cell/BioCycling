package com.biocycling.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.BodyMapArt
import com.biocycling.app.art.BodySpot
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.art.ExerciseArt
import com.biocycling.app.art.FaceArt
import com.biocycling.app.art.KneeArt
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.FitEngine
import com.biocycling.core.PainAdvisor
import com.biocycling.core.PainZone
import com.biocycling.core.RedFlag
import com.biocycling.core.Rider
import com.biocycling.core.Status
import com.biocycling.core.Triage

/** Mapa del cuerpo para señalar dónde duele. */
@Composable
fun PainMapScreen(rider: Rider?, onBack: () -> Unit, onZone: (PainZone) -> Unit) {
    var knee by rememberSaveable { mutableStateOf(false) }
    Page("¿Dónde te duele?", onBack) {
        Text("Toca un punto rojo.", style = MaterialTheme.typography.bodyLarge)
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(24.dp)).background(Ink.sky)) {
            val half = maxWidth / 2
            listOf(0, 1).forEach { side ->
                Box(Modifier.offset(x = half * side).size(half, maxHeight)) {
                    Text(if (side == 0) "Delante" else "Detrás", Modifier.align(Alignment.TopCenter).padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = Ink.slate)
                }
            }
            BodyMap(maxWidth, maxHeight, onSpot = { s -> if (s == BodySpot.KNEE) knee = !knee else onZone(s.zones.single()) }, kneeOpen = knee, painful = rider?.pains.orEmpty())
        }
        if (knee) {
            Heading("¿Qué parte de la rodilla?")
            BodySpot.KNEE.zones.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { z -> Choice(z.label, false, { onZone(z) }, Modifier.weight(1f), art = { KneeArt(z, Modifier.fillMaxWidth(.8f)) }) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
        Heading("O elígelo en la lista")
        Panel(padding = 4.dp) {
            PainZone.entries.forEach { z ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onZone(z) }.padding(horizontal = 14.dp, vertical = 13.dp)) {
                    Text(z.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (rider != null && z in rider.pains) Text("Apuntado", style = MaterialTheme.typography.labelMedium, color = Ink.bad)
                }
            }
        }
        LoadPanel()
    }
}

@Composable
private fun BodyMap(w: Dp, h: Dp, onSpot: ((BodySpot) -> Unit)?, kneeOpen: Boolean, painful: Set<PainZone>) {
    Box(Modifier.fillMaxSize()) {
        val u = h * 0.92f / 100
        val top = h * 0.07f
        BodyMapArt(Modifier.offset(y = top).size(w, u * 100))
        BodySpot.entries.forEach { s ->
            val x = if (s.x < 100) w * .25f + u * (s.x - 50) else w * .75f + u * (s.x - 150)
            val y = top + u * s.y
            val hot = s.zones.any { it in painful } || (s == BodySpot.KNEE && kneeOpen)
            if (onSpot == null && !hot) return@forEach
            Box(
                Modifier.offset(x - 24.dp, y - 24.dp).size(48.dp).clip(CircleShape).then(if (onSpot != null) Modifier.clickable(role = Role.Button) { onSpot(s) } else Modifier).semantics { contentDescription = s.label },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (onSpot == null) 20.dp else if (hot) 30.dp else 22.dp).clip(CircleShape).background(Ink.bad.copy(alpha = if (hot) 1f else .85f)).border(3.dp, Ink.white, CircleShape))
            }
        }
    }
}

/** Silueta por delante y por detrás con las zonas señaladas en rojo. */
@Composable
fun BodyDots(zones: Set<PainZone>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) { BodyMap(maxWidth, maxHeight, null, false, zones) }
}

@Composable
private fun LoadPanel() = Panel(color = Ink.okSoft) {
    Text("Para que no vuelva a doler", style = MaterialTheme.typography.titleMedium)
    PainAdvisor.loadAdvice.forEach { Bullet(it) }
    SourceLine(listOf(com.biocycling.core.Source.AAP))
}

@Composable
fun Bullet(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
    Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(Ink.orange))
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
}

/** Primero las señales de alarma; después, el consejo. */
@Composable
fun PainDetailScreen(rider: Rider?, zone: PainZone, onBack: () -> Unit, onTogglePain: (Boolean) -> Unit, onFit: (String) -> Unit) {
    var flags by rememberSaveable { mutableStateOf(setOf<RedFlag>()) }
    var answered by rememberSaveable { mutableStateOf(false) }
    val guide = remember(zone) { PainAdvisor.guide(zone) }
    val minor = rider == null || rider.age(RiderStore.year) < 18

    if (!answered) {
        Page(zone.label, onBack, bottom = {
            BigButton(if (flags.isEmpty()) "No le pasa nada de esto" else "Continuar", Modifier.weight(1f)) { answered = true }
        }) {
            Text("Antes de nada, ¿le pasa algo de esto?", style = MaterialTheme.typography.titleLarge)
            Muted("Que lo responda una persona adulta junto al niño o la niña.")
            Panel(padding = 6.dp) {
                RedFlag.entries.forEach { f ->
                    val on = f in flags
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Ink.badSoft else Ink.white)
                            .clickable(role = Role.Checkbox) { flags = if (on) flags - f else flags + f }.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, null, Modifier.padding(6.dp))
                        Text(f.question, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        return
    }

    val triage = PainAdvisor.triage(flags)
    Page(zone.label, { if (triage != Triage.CONTINUE) answered = false else onBack() }) {
        if (triage != Triage.CONTINUE) {
            Panel(color = Ink.badSoft) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    FaceArt(Status.ADJUST, Modifier.size(64.dp))
                    Text(if (triage == Triage.URGENT) "Id a urgencias hoy" else "Pide cita con el médico", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = Ink.bad)
                }
                flags.forEach { Bullet(it.question) }
                Text(
                    if (triage == Triage.URGENT) "Nada de bici hasta que lo vean. Si está muy mal o no se puede mover, llama al 112."
                    else "Mientras tanto, nada de bici ni deporte que le duela. Esto no se arregla moviendo el sillín.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Muted("Cuando el médico le dé permiso, vuelve aquí para revisar la bici.")
            return@Page
        }

        if (zone in BodySpot.KNEE.zones) KneeArt(zone, Modifier.size(150.dp).align(Alignment.CenterHorizontally))
        Text(guide.summary, style = MaterialTheme.typography.bodyLarge)
        if (guide.growing != null || (guide.doctorFirstForMinors && minor)) {
            Panel(color = if (guide.doctorFirstForMinors) Ink.badSoft else Ink.watchSoft) {
                Text(if (guide.doctorFirstForMinors) "Si es menor, primero el pediatra" else "Mientras crece", style = MaterialTheme.typography.titleMedium)
                guide.growing?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }

        val bike = rider?.bikes?.firstOrNull()
        val matches = remember(rider, zone) { bike?.let { PainAdvisor.matches(guide, FitEngine.compute(rider, it, RiderStore.year)) }.orEmpty() }
        if (matches.isNotEmpty()) {
            Panel(color = Ink.sky) {
                Text("En su bici encaja esto", style = MaterialTheme.typography.titleMedium)
                matches.forEach { Bullet(it) }
                BigButton("Ver el ajuste", Modifier.fillMaxWidth()) { onFit(bike!!.id) }
            }
        }

        Heading("Mira en la bici")
        val base = rider ?: remember { Rider("demo", "", RiderStore.year - 11, 145.0, 67.0) }
        val g = remember(base) { FitEngine.compute(base, bike ?: Bike("demo", crankMm = 140.0), RiderStore.year).geometry }
        guide.fixes.forEach { f ->
            Panel(padding = 12.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CyclistArt(g, base.heightCm, Modifier.size(104.dp, 80.dp).clip(RoundedCornerShape(12.dp)).background(Ink.sky), pedaling = false, highlight = f.component, withRider = false)
                    Column(Modifier.weight(1f)) {
                        Text(f.component.label, style = MaterialTheme.typography.titleSmall)
                        Text(f.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Heading("Al pedalear")
        Panel { guide.habits.forEach { Bullet(it) } }
        if (guide.exercises.isNotEmpty()) {
            Heading("Ejercicios")
            Muted("Suaves y sin dolor. Si alguno molesta, déjalo.")
            guide.exercises.forEach { e ->
                Panel(padding = 12.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ExerciseArt(e, Modifier.size(124.dp).clip(RoundedCornerShape(14.dp)).background(Ink.sky))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                            Text(e.dose, style = MaterialTheme.typography.labelLarge, color = Ink.blue)
                            Text(e.how, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Panel(color = Ink.badSoft) {
            Text("Cuándo ir al médico", style = MaterialTheme.typography.titleMedium)
            Text(guide.seeDoctor, style = MaterialTheme.typography.bodyMedium)
        }
        if (rider != null) {
            val saved = zone in rider.pains
            SoftButton(if (saved) "Ya no le duele" else "Apuntar en la ficha de ${rider.name}", Modifier.fillMaxWidth()) { onTogglePain(!saved) }
            Muted(if (saved) "Está apuntado y se tiene en cuenta al calcular el manillar." else "Así la app lo tiene en cuenta al calcular su posición.")
        }
        SourceLine(guide.sources)
    }
}
