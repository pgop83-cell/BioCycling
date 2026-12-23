package com.biocycling.app.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.OutlinedTextField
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
import com.biocycling.core.Discipline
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
                Text("Con el tipo de bici ya sale una posición. Si mides cómo está, la app dirá qué mover.", style = MaterialTheme.typography.bodyMedium)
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
                Text(b.displayName, style = MaterialTheme.typography.titleMedium)
                Muted("${b.discipline.label} · sillín a ${fit[Component.SADDLE_HEIGHT]!!.target}")
            }
            LinkButton("Editar", onClick = onEdit)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Ajustar la bici", Modifier.weight(1f), onClick = onFit)
            BigButton("Grabar postura", Modifier.weight(1f), color = Ink.navy, onClick = onCamera)
        }
    }
}

@Composable
fun BikeForm(rider: Rider, existing: Bike?, onBack: () -> Unit, onSave: (Bike) -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    fun init(v: Double?) = v?.let(::fmt).orEmpty()
    var brand by rememberSaveable { mutableStateOf(existing?.brand.orEmpty()) }
    var model by rememberSaveable { mutableStateOf(existing?.model.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(existing?.discipline ?: Discipline.ROAD) }
    var clipless by rememberSaveable { mutableStateOf(existing?.clipless ?: false) }
    var crank by rememberSaveable { mutableStateOf(init(existing?.crankMm)) }
    var saddle by rememberSaveable { mutableStateOf(init(existing?.saddleHeightCm)) }
    var setback by rememberSaveable { mutableStateOf(init(existing?.setbackCm)) }
    var nose by rememberSaveable { mutableStateOf(init(existing?.noseToBarCm)) }
    var saddleFloor by rememberSaveable { mutableStateOf("") }
    var barFloor by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf(init(existing?.barWidthCm)) }
    var stack by rememberSaveable { mutableStateOf(init(existing?.stackMm)) }
    var reach by rememberSaveable { mutableStateOf(init(existing?.reachMm)) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }

    fun save() {
        fun check(label: String, text: String, range: ClosedFloatingPointRange<Double>, unit: String): String? =
            if (text.isBlank() || text.toNumber()?.let { it in range } == true) null else "$label: revisa el valor, debe estar entre ${fmt(range.start)} y ${fmt(range.endInclusive)} $unit."
        error = check("Bielas", crank, 80.0..190.0, "mm") ?: check("Altura del sillín", saddle, 25.0..95.0, "cm")
            ?: check("Retroceso", setback, -5.0..25.0, "cm") ?: check("Punta del sillín al manillar", nose, 20.0..75.0, "cm")
            ?: check("Sillín al suelo", saddleFloor, 40.0..125.0, "cm") ?: check("Manillar al suelo", barFloor, 40.0..125.0, "cm")
            ?: check("Anchura del manillar", width, 28.0..85.0, "cm") ?: check("Stack", stack, 300.0..720.0, "mm") ?: check("Reach", reach, 220.0..540.0, "mm")
            ?: if (saddleFloor.isBlank() != barFloor.isBlank()) "Para la altura del manillar hacen falta las dos medidas desde el suelo." else null
        if (error != null) return
        val sf = saddleFloor.toNumber()
        val bf = barFloor.toNumber()
        onSave(
            Bike(
                existing?.id ?: RiderStore.newId(), brand.trim(), model.trim(), type, crank.toNumber(), saddle.toNumber(), setback.toNumber(), nose.toNumber(),
                if (sf != null && bf != null) sf - bf else existing?.dropCm, width.toNumber(), existing?.saddleLengthCm, stack.toNumber(), reach.toNumber(), clipless,
            ),
        )
    }

    Page(if (existing == null) "Nueva bici" else "Editar bici", onBack, bottom = { BigButton("Guardar bici", Modifier.weight(1f)) { save() } }) {
        error?.let { Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.badSoft).padding(12.dp), color = Ink.bad, style = MaterialTheme.typography.titleSmall) }
        Text("¿Qué tipo de bici es?", style = MaterialTheme.typography.titleLarge)
        Discipline.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { d ->
                    val g = remember(d) { FitEngine.compute(rider, Bike("x", discipline = d), RiderStore.year).geometry }
                    Choice(d.label, type == d, { type = d }, Modifier.weight(1f), art = {
                        CyclistArt(g, rider.heightCm, Modifier.fillMaxWidth().aspectRatio(1.35f), pedaling = type == d, jersey = jerseyFor(rider.id))
                    })
                }
            }
        }
        OutlinedTextField(brand, { brand = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Marca") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
        OutlinedTextField(model, { model = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Modelo y talla") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("Pedal normal", !clipless, { clipless = false }, Modifier.weight(1f))
            Choice("Con calas", clipless, { clipless = true }, Modifier.weight(1f))
        }

        Heading("¿Cómo está ahora?")
        Muted("Rellena lo que puedas. Con cada medida, la app te dirá cuánto mover esa pieza.")
        BikeMeasure(rider, type, Component.CRANK, "Bielas", crank, { crank = it }, "mm", "Está grabado por dentro de la biela")
        BikeMeasure(rider, type, Component.SADDLE_HEIGHT, "Altura del sillín", saddle, { saddle = it }, "cm", "Del centro del pedalier a la parte de arriba")
        BikeMeasure(rider, type, Component.SETBACK, "Retroceso del sillín", setback, { setback = it }, "cm", "Plomada desde la punta: cm por detrás del pedalier")
        BikeMeasure(rider, type, Component.REACH, "Punta del sillín al manillar", nose, { nose = it }, "cm", "Hasta el centro, junto a la potencia")
        Text("Altura del manillar: mide las dos desde el suelo", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("Suelo a sillín", saddleFloor, { saddleFloor = it }, "cm", Modifier.weight(1f))
            NumberField("Suelo a manillar", barFloor, { barFloor = it }, "cm", Modifier.weight(1f))
        }
        existing?.dropCm?.let { Muted("Guardado: el manillar está ${fmt(kotlin.math.abs(it))} cm por ${if (it >= 0) "debajo" else "encima"} del sillín.") }
        NumberField("Anchura del manillar", width, { width = it }, "cm")

        Heading("Cuadro (opcional)")
        Muted("Con el stack y el reach de su talla, la app dice qué potencia poner y si el cuadro le queda grande o pequeño.")
        SoftButton("Buscar la geometría en internet", Modifier.fillMaxWidth(), enabled = brand.isNotBlank() || model.isNotBlank()) {
            val q = Uri.encode("$brand $model geometría stack reach")
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q"))) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("Stack", stack, { stack = it }, "mm", Modifier.weight(1f))
            NumberField("Reach", reach, { reach = it }, "mm", Modifier.weight(1f))
        }
        if (existing != null) LinkButton("Borrar esta bici", color = Ink.bad) { confirm = true }
    }
    if (confirm) ConfirmDelete("¿Borrar esta bici?", "Se pierden las medidas de la bici.", "Borrar bici", { confirm = false }, onDelete)
}

@Composable
private fun BikeMeasure(r: Rider, d: Discipline, c: Component, label: String, value: String, onChange: (String) -> Unit, unit: String, hint: String) {
    val g = remember(d) { FitEngine.compute(r, Bike("x", discipline = d), RiderStore.year).geometry }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CyclistArt(g, r.heightCm, Modifier.weight(.42f).aspectRatio(1.35f).clip(RoundedCornerShape(14.dp)).background(Ink.sky), pedaling = false, highlight = c, withRider = false)
        NumberField(label, value, onChange, unit, Modifier.weight(.58f), hint)
    }
}
