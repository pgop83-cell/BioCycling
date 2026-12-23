package com.biocycling.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.FlexArt
import com.biocycling.app.art.Measure
import com.biocycling.app.art.MeasureArt
import com.biocycling.app.data.RiderStore
import com.biocycling.core.Flexibility
import com.biocycling.core.Level
import com.biocycling.core.Rider
import com.biocycling.core.RiderValidator
import com.biocycling.core.fmt

private const val STEPS = 7

/** Una pregunta por pantalla, cada una con su dibujo. */
@Composable
fun RiderWizard(existing: Rider?, onCancel: () -> Unit, onSave: (Rider) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var birth by rememberSaveable { mutableStateOf(existing?.birthYear?.toString().orEmpty()) }
    var height by rememberSaveable { mutableStateOf(existing?.heightCm?.let(::fmt).orEmpty()) }
    var inseam by rememberSaveable { mutableStateOf(existing?.inseamCm?.let(::fmt).orEmpty()) }
    var arm by rememberSaveable { mutableStateOf(existing?.armCm?.let(::fmt).orEmpty()) }
    var shoulders by rememberSaveable { mutableStateOf(existing?.shoulderCm?.let(::fmt).orEmpty()) }
    var flex by rememberSaveable { mutableStateOf(existing?.flexibility) }
    var level by rememberSaveable { mutableStateOf(existing?.level) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    val year = RiderStore.year
    fun problem(): String? = when (step) {
        0 -> when {
            name.isBlank() -> "Escribe un nombre o un apodo."
            birth.toIntOrNull()?.let { year - it in 3..100 } != true -> "Escribe el año con cuatro cifras, por ejemplo ${year - 11}."
            else -> null
        }
        1 -> if (height.toNumber()?.let { it in 85.0..220.0 } != true) "La altura debe estar entre 85 y 220 cm." else null
        2 -> RiderValidator.problems(birth.toIntOrNull(), height.toNumber(), inseam.toNumber(), null, year).firstOrNull()
        3 -> if (arm.isNotBlank()) RiderValidator.problems(birth.toIntOrNull(), height.toNumber(), inseam.toNumber(), arm.toNumber() ?: 0.0, year).firstOrNull() else null
        4 -> if (shoulders.isNotBlank() && shoulders.toNumber()?.let { it in 18.0..55.0 } != true) "Debe estar entre 18 y 55 cm." else null
        5 -> if (flex == null) "Elige el dibujo que más se parece." else null
        else -> if (level == null) "Elige una opción." else null
    }
    fun back() { error = null; if (step == 0) onCancel() else step-- }
    fun next() {
        error = problem()
        if (error != null) return
        if (step < STEPS - 1) { step++; return }
        onSave(
            (existing ?: Rider(RiderStore.newId(), "", 0, 0.0, 0.0)).copy(
                name = name.trim(), birthYear = birth.toInt(), heightCm = height.toNumber()!!, inseamCm = inseam.toNumber()!!,
                armCm = arm.toNumber(), shoulderCm = shoulders.toNumber(), flexibility = flex!!, level = level!!, measuredOnEpochDay = RiderStore.today,
            ),
        )
    }
    BackHandler { back() }

    Page(
        when (step) {
            0 -> if (existing == null) "¿Quién eres?" else "Volver a medir"
            1 -> "¿Cuánto mides?"
            2 -> "Tu entrepierna"
            3 -> "Tu brazo"
            4 -> "Tus hombros"
            5 -> "¿Hasta dónde llegas?"
            else -> "¿Cuánto montas?"
        },
        ::back,
        bottom = {
            val optional = (step == 3 && arm.isBlank()) || (step == 4 && shoulders.isBlank())
            BigButton(if (step == STEPS - 1) "Guardar" else if (optional) "Saltar esta medida" else "Siguiente", Modifier.weight(1f)) { next() }
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(STEPS) { Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(if (it <= step) Ink.orange else Ink.line)) }
        }
        when (step) {
            0 -> {
                OutlinedTextField(
                    name, { name = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Nombre o apodo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.titleMedium, colors = fieldColors(),
                )
                NumberField("Año de nacimiento", birth, { birth = it.filter(Char::isDigit).take(4) }, "")
                Muted("Todo se queda en este móvil. Para los niños basta con un apodo.")
            }
            1 -> MeasureStep(Measure.HEIGHT, "Descalzo, con la espalda en la pared y mirando al frente.", "Altura", height) { height = it }
            2 -> MeasureStep(Measure.INSEAM, "Descalzo y contra la pared, sube un libro entre las piernas hasta que haga tope, como un sillín. Mide del lomo al suelo. Hazlo dos veces.", "Entrepierna", inseam) { inseam = it }
            3 -> MeasureStep(Measure.ARM, "Con el brazo estirado, del hueso del hombro al centro del puño cerrado. Si no la sabes, la calculamos por tu altura.", "Brazo (opcional)", arm) { arm = it }
            4 -> MeasureStep(Measure.SHOULDERS, "Por detrás, de un hueso del hombro al otro. Sirve para elegir el manillar.", "Hombros (opcional)", shoulders) { shoulders = it }
            5 -> {
                Text("De pie, baja las manos sin doblar las rodillas.", style = MaterialTheme.typography.bodyLarge)
                Flexibility.entries.forEach { f ->
                    ChoiceRow(f.hint.substringAfter("rodillas, ").replaceFirstChar(Char::uppercase), null, flex == f, { flex = f }) { FlexArt(f.ordinal, Modifier.size(96.dp)) }
                }
            }
            else -> Level.entries.forEach { l -> ChoiceRow(l.label, l.hint, level == l, { level = l }, null) }
        }
        error?.let {
            Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.badSoft).padding(12.dp), style = MaterialTheme.typography.titleSmall, color = Ink.bad)
        }
    }
}

@Composable
private fun MeasureStep(m: Measure, text: String, label: String, value: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink.sky).padding(10.dp), contentAlignment = Alignment.Center) {
        MeasureArt(m, Modifier.widthIn(max = 290.dp))
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
    NumberField(label, value, onChange, "cm")
}

@Composable
fun ChoiceRow(title: String, hint: String?, selected: Boolean, onClick: () -> Unit, art: (@Composable () -> Unit)?) {
    Choice("", selected, onClick, Modifier.fillMaxWidth(), art = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            art?.invoke()
            androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (hint != null) Muted(hint)
            }
        }
    })
}
