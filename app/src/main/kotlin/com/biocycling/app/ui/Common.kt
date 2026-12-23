package com.biocycling.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.FaceArt
import com.biocycling.core.Source
import com.biocycling.core.Status

/** Página con cabecera, contenido desplazable y una barra inferior opcional. */
@Composable
fun Page(title: String, onBack: (() -> Unit)?, bottom: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Ink.paper).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) BackButton(onBack)
            Text(title, Modifier.padding(horizontal = 10.dp).weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).padding(top = 6.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
        if (bottom != null) {
            Surface(color = Ink.white, shadowElevation = 6.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = bottom)
            }
        }
    }
}

@Composable
fun BackButton(onBack: () -> Unit, tint: Color = Ink.navy) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Volver" },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
            val w = 3.dp.toPx()
            val a = androidx.compose.ui.geometry.Offset(size.width * .15f, size.height / 2)
            for (y in listOf(.1f, .9f)) drawLine(tint, a, androidx.compose.ui.geometry.Offset(size.width * .6f, size.height * y), w, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(tint, a, androidx.compose.ui.geometry.Offset(size.width * .95f, size.height / 2), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Ink.blue, onClick: () -> Unit) {
    Button(
        onClick, modifier.heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Ink.white), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick, modifier.heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Ink.sky, contentColor = Ink.navy), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

@Composable
fun LinkButton(text: String, modifier: Modifier = Modifier, color: Color = Ink.blue, onClick: () -> Unit) {
    TextButton(onClick, modifier.heightIn(min = 48.dp)) { Text(text, style = MaterialTheme.typography.labelLarge, color = color) }
}

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = Ink.white, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(color)
            .then(if (color == Ink.white) Modifier.border(1.dp, Ink.line, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

@Composable
fun Heading(text: String) = Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Ink.slate)

@Composable
fun StatusTag(s: Status, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(CircleShape).background(s.soft).padding(start = 5.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FaceArt(s, Modifier.size(20.dp))
        Text(s.word, style = MaterialTheme.typography.labelMedium, color = Ink.navy)
    }
}

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit, unit: String, modifier: Modifier = Modifier, hint: String? = null, signed: Boolean = false) {
    OutlinedTextField(
        value, { t -> if (t.length <= 6 && t.all { it.isDigit() || it == ',' || it == '.' || (signed && it == '-') }) onChange(t) },
        modifier.fillMaxWidth(), label = { Text(label) }, suffix = { Text(unit) }, singleLine = true,
        supportingText = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal),
        shape = RoundedCornerShape(16.dp), textStyle = MaterialTheme.typography.titleMedium, colors = fieldColors(),
    )
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Ink.white, unfocusedContainerColor = Ink.white, unfocusedBorderColor = Ink.line,
)

fun String.toNumber(): Double? = trim().replace(',', '.').toDoubleOrNull()

/** Tarjeta de opción única, con dibujo encima si lo hay. */
@Composable
fun Choice(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, art: (@Composable () -> Unit)? = null) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(if (selected) Ink.sky else Ink.white)
            .border(if (selected) 3.dp else 1.dp, if (selected) Ink.blue else Ink.line, shape)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected }.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        art?.invoke()
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Ink.slate, textAlign = TextAlign.Center)
    }
}

@Composable
fun SourceLine(sources: List<Source>) {
    if (sources.isEmpty()) return
    Text("Fuentes: " + sources.joinToString(", ") { it.short }, style = MaterialTheme.typography.bodySmall, color = Ink.slate)
}
