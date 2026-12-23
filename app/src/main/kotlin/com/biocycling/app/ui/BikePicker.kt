package com.biocycling.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.CyclistArt
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Bike
import com.biocycling.core.BikeModel
import com.biocycling.core.BikeSize
import com.biocycling.core.Catalog
import com.biocycling.core.Discipline
import com.biocycling.core.FitEngine
import com.biocycling.core.Rider
import com.biocycling.core.SizeAdvisor
import com.biocycling.core.SizeMatch
import com.biocycling.core.SizeVerdict
import com.biocycling.core.Status
import com.biocycling.core.fmt
import kotlinx.serialization.json.Json

private enum class Step { BRAND, MODEL, CUSTOM, WEB, SIZE }

/** Marca, modelo y talla. Lo que no esté en la lista se escribe y se comprueba en internet. */
@Composable
fun BikePicker(rider: Rider, existing: Bike?, onBack: () -> Unit, onSave: (Bike) -> Unit, onDelete: () -> Unit) {
    val known = remember(existing) { existing?.let { b ->
        // Las bicis guardadas sin talla, por ejemplo con la primera versión, se buscan por su nombre.
        Catalog.models.firstOrNull { it.brand == b.brand && it.model == b.model } ?: if (b.frame == null) Catalog.match(b.brand, b.model) else null
    } }
    var step by rememberSaveable { mutableStateOf(if (known != null) Step.SIZE else if (existing != null) Step.CUSTOM else Step.BRAND) }
    var query by rememberSaveable { mutableStateOf("") }
    var brand by rememberSaveable { mutableStateOf(existing?.brand.orEmpty()) }
    var model by rememberSaveable { mutableStateOf(existing?.model.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(existing?.discipline ?: Discipline.ROAD) }
    // La bici elegida, del catálogo o de internet, como texto para que sobreviva si Android cierra la app.
    var picked by rememberSaveable { mutableStateOf(known?.let { Json.encodeToString(it) }) }
    var fromWeb by rememberSaveable { mutableStateOf(false) }
    var size by rememberSaveable { mutableStateOf(existing?.frame?.name ?: known?.sizes?.singleOrNull()?.name) }
    var ownSize by rememberSaveable { mutableStateOf(if (known == null) existing?.frame?.name.orEmpty() else "") }
    var stack by rememberSaveable { mutableStateOf(if (known == null) existing?.stackMm?.let(::fmt).orEmpty() else "") }
    var reach by rememberSaveable { mutableStateOf(if (known == null) existing?.reachMm?.let(::fmt).orEmpty() else "") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var clipless by rememberSaveable { mutableStateOf(existing?.clipless ?: false) }
    var confirm by remember { mutableStateOf(false) }

    val bikeModel = remember(picked) { picked?.let { Json.decodeFromString<BikeModel>(it) } }
    fun pick(m: BikeModel, web: Boolean) {
        picked = Json.encodeToString(m)
        fromWeb = web
        // La talla la marca la persona: preseleccionar la recomendada haría creer que es la que tiene.
        size = m.sizes.singleOrNull()?.name
        step = Step.SIZE
    }
    fun back() {
        when (step) {
            Step.BRAND -> onBack()
            Step.MODEL -> step = Step.BRAND
            Step.CUSTOM -> if (existing != null) onBack() else step = Step.BRAND
            Step.WEB -> step = Step.CUSTOM
            Step.SIZE -> if (existing != null && picked == known?.let { Json.encodeToString(it) }) onBack() else step = if (fromWeb) Step.CUSTOM else if (query.isNotBlank()) Step.BRAND else Step.MODEL
        }
    }
    val base = existing ?: remember { Bike(RiderStore.newId()) }
    BackHandler { back() }

    when (step) {
        Step.BRAND -> Page("¿Qué bici es?", ::back) {
            OutlinedTextField(
                query, { query = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Busca marca o modelo") }, singleLine = true,
                shape = RoundedCornerShape(16.dp), textStyle = MaterialTheme.typography.titleMedium, colors = fieldColors(),
            )
            if (query.isBlank()) {
                Catalog.brands.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { b -> Choice(b, false, { brand = b; step = Step.MODEL }, Modifier.weight(1f)) }
                        repeat(2 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            } else {
                val found = Catalog.search(query)
                found.forEach { ModelRow(rider, it, true) { pick(it, false) } }
                if (found.isEmpty()) Text("No está en la lista, pero podemos buscarla.", style = MaterialTheme.typography.bodyLarge)
            }
            NotListed {
                brand = Catalog.brands.firstOrNull { Catalog.plain(query).startsWith(Catalog.plain(it)) } ?: query.trim().substringBefore(' ')
                model = query.trim().drop(brand.length).trim()
                step = Step.CUSTOM
            }
        }

        Step.MODEL -> Page(brand, ::back) {
            Text("¿Qué modelo?", style = MaterialTheme.typography.titleLarge)
            Catalog.models.filter { it.brand == brand }.sortedByDescending { it.kids == rider.heightCm < 150 }.forEach { ModelRow(rider, it, false) { pick(it, false) } }
            NotListed { model = ""; step = Step.CUSTOM }
        }

        Step.CUSTOM -> Page("Escribe su bici", ::back, bottom = {
            BigButton("Buscarla en internet", Modifier.weight(1f), enabled = brand.isNotBlank() && model.isNotBlank()) { step = Step.WEB }
        }) {
            OutlinedTextField(brand, { brand = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Marca") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
            OutlinedTextField(model, { model = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Modelo") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
            Muted("Viene escrito en el cuadro. Si sabes el año, ponlo también.")
            remember(brand, model) { Catalog.match(brand, model) }?.let { m ->
                Text("Esta sí la tengo, con sus tallas:", style = MaterialTheme.typography.titleMedium)
                ModelRow(rider, m, true) { pick(m, false) }
            }
            Text("¿De qué tipo es?", style = MaterialTheme.typography.titleMedium)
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
            Pedals(clipless) { clipless = it }
            Text("Si prefieres no buscarla, escribe su talla", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(ownSize, { ownSize = it.take(12) }, Modifier.fillMaxWidth(), label = { Text("Talla") }, singleLine = true, shape = RoundedCornerShape(16.dp), colors = fieldColors())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField("Stack", stack, { stack = it }, "mm", Modifier.weight(1f))
                NumberField("Reach", reach, { reach = it }, "mm", Modifier.weight(1f))
            }
            Muted("El stack y el reach vienen en la tabla de geometría de la marca. Con ellos la app dice qué potencia poner.")
            error?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = Ink.bad) }
            SoftButton("Seguir sin buscarla", Modifier.fillMaxWidth()) {
                val st = stack.toNumber()
                val re = reach.toNumber()
                error = when {
                    stack.isBlank() != reach.isBlank() -> "Hacen falta los dos: stack y reach."
                    stack.isNotBlank() && st?.let { it in 300.0..720.0 } != true -> "El stack debe estar entre 300 y 720 mm."
                    reach.isNotBlank() && re?.let { it in 220.0..560.0 } != true -> "El reach debe estar entre 220 y 560 mm."
                    st != null && ownSize.isBlank() -> "Escribe también la talla."
                    else -> null
                }
                if (error != null) return@SoftButton
                // Si cambia de bici, la talla y las medidas de la anterior ya no valen.
                val same = existing != null && existing.brand == brand.trim() && existing.model == model.trim()
                val b = if (same) base else Bike(base.id)
                val named = b.copy(brand = brand.trim(), model = model.trim(), discipline = type, clipless = clipless)
                onSave(if (ownSize.isBlank()) named else named.withSize((named.frame?.takeIf { it.name == ownSize.trim() } ?: BikeSize(ownSize.trim())).copy(stackMm = st, reachMm = re), null))
            }
            Muted("Sin esos datos, la app calcula igual dónde va cada pieza, pero no puede decir si la talla es la suya.")
            if (existing != null) LinkButton("Borrar esta bici", color = Ink.bad) { confirm = true }
        }

        Step.WEB -> WebLookup(brand.trim(), model.trim(), ::back) { g ->
            pick(BikeModel(brand.trim(), model.trim(), type, g.url, true, g.sizes), true)
        }

        Step.SIZE -> {
            val m = bikeModel ?: return
            val verdicts = remember(m, rider) { SizeAdvisor.evaluate(rider, m, RiderStore.year) }
            val chosen = verdicts.firstOrNull { it.size.name == size }
            Page("${m.brand} ${m.model}", ::back, bottom = {
                BigButton(if (chosen == null) "Marca su talla" else "Ver qué hay que hacer", Modifier.weight(1f), enabled = chosen != null) {
                    onSave(base.copy(brand = m.brand, model = m.model, discipline = m.discipline, clipless = clipless).withSize(chosen!!.size, m.source))
                }
            }) {
                val best = verdicts.firstOrNull { it.match == SizeMatch.BEST }
                Text(if (m.sizes.size == 1) "Esta bici solo tiene una talla" else "¿Qué talla tiene?", style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        best != null && m.sizes.size > 1 -> "A ${rider.name}, con ${fmt(rider.heightCm)} cm, le va la ${best.size.name}. Marca la que tiene su bici y te digo qué hay que hacer."
                        best != null -> "Por medidas, le va bien a ${rider.name}."
                        verdicts.all { it.match == SizeMatch.BIG } -> "Todavía es grande para ${rider.name}."
                        verdicts.all { it.match == SizeMatch.SMALL } -> "Se le ha quedado pequeña a ${rider.name}."
                        else -> "Marca la que pone en la pegatina del cuadro."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                verdicts.forEach { v -> SizeRow(v, v.size.name == size) { size = v.size.name } }
                if (m.sizes.size > 1) Muted("La talla viene en una pegatina, casi siempre en el tubo del sillín.")
                Pedals(clipless) { clipless = it }
                SourceNote(m, fromWeb)
                if (existing != null) {
                    LinkButton("Es otra bici") { query = ""; step = Step.BRAND }
                    LinkButton("Borrar esta bici", color = Ink.bad) { confirm = true }
                }
            }
        }
    }
    if (confirm) ConfirmDelete("¿Borrar esta bici?", "Se pierden sus medidas.", "Borrar bici", { confirm = false }, onDelete)
}

@Composable
private fun NotListed(onClick: () -> Unit) = Panel(color = Ink.sky) {
    Text("¿No está?", style = MaterialTheme.typography.titleMedium)
    Text("Escríbela y la app busca en internet si existe y qué medidas tiene.", style = MaterialTheme.typography.bodyMedium)
    BigButton("Escribir mi bici", Modifier.fillMaxWidth(), onClick = onClick)
}

@Composable
private fun ModelRow(rider: Rider, m: BikeModel, withBrand: Boolean, onClick: () -> Unit) {
    val g = remember(rider, m.discipline) { FitEngine.compute(rider, Bike("x", discipline = m.discipline), RiderStore.year).geometry }
    val hint = listOfNotNull(m.discipline.label, if (m.kids) "infantil" else null, m.wheel?.let { "ruedas de $it\"" }).joinToString(", ")
    ChoiceRow(if (withBrand) "${m.brand} ${m.model}" else m.model, "$hint\n${m.sizesText}", false, onClick) {
        CyclistArt(g, rider.heightCm, Modifier.size(92.dp, 66.dp), pedaling = false, withRider = false)
    }
}

@Composable
private fun SizeRow(v: SizeVerdict, selected: Boolean, onClick: () -> Unit) {
    val s = when (v.match) { SizeMatch.BEST, SizeMatch.FITS -> Status.OK; SizeMatch.UNKNOWN -> Status.UNKNOWN; else -> Status.ADJUST }
    Choice("", selected, onClick, Modifier.fillMaxWidth(), art = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(v.size.name, Modifier.weight(.28f), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Column(Modifier.weight(.72f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    v.match.label, Modifier.clip(RoundedCornerShape(20.dp)).background(s.soft).padding(horizontal = 11.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge, color = Ink.navy,
                )
                Muted(v.why)
                v.size.frameText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Ink.navy) }
                v.size.partsText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Ink.navy) }
            }
        }
    })
}

@Composable
private fun Pedals(clipless: Boolean, onChange: (Boolean) -> Unit) {
    Text("Los pedales", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Choice("Normales", !clipless, { onChange(false) }, Modifier.weight(1f))
        Choice("Con calas", clipless, { onChange(true) }, Modifier.weight(1f))
    }
}

@Composable
private fun SourceNote(m: BikeModel, web: Boolean) {
    val uri = LocalUriHandler.current
    Muted(
        when {
            web -> "Medidas leídas en la página que has confirmado. Compara un par de números antes de fiarte."
            m.official -> "Medidas del cuadro según el fabricante. Pueden cambiar de un año a otro."
            else -> "Medidas recopiladas por terceros. Compáralas con la web de la marca."
        },
    )
    LinkButton("Ver de dónde salen") { runCatching { uri.openUri(m.source) } }
    m.sizeGuide?.let { g -> LinkButton("Ver la guía de tallas") { runCatching { uri.openUri(g) } } }
}
