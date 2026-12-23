package com.biocycling.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.biocycling.app.BuildConfig
import com.biocycling.app.update.UpdateState
import com.biocycling.core.Source

@Composable
fun InfoScreen(update: UpdateState, onCheck: () -> Unit, onUpdate: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    Page("Sobre BioCycling", onBack) {
        Heading("Versión ${BuildConfig.VERSION_NAME}")
        UpdateBanner(update, onUpdate)
        when (update) {
            UpdateState.UpToDate -> Muted("Tienes la última versión.")
            is UpdateState.Failed -> Text(update.message, color = Ink.bad, style = MaterialTheme.typography.bodyMedium)
            else -> Unit
        }
        SoftButton(if (update == UpdateState.Checking) "Buscando…" else "Buscar versión nueva", Modifier.fillMaxWidth(), enabled = update != UpdateState.Checking, onClick = onCheck)
        Muted("Se busca sola al abrir la app y dos veces al día con wifi. La primera actualización pide permiso; en Android 12 o posterior, las siguientes suelen instalarse solas.")

        Heading("Lo que esta app no es")
        Panel(color = Ink.watchSoft) {
            Text("No es un médico ni hace diagnósticos. Da un punto de partida basado en estudios publicados y ayuda a detectar errores claros de posición. Ninguna app puede asegurar que no habrá lesiones.", style = MaterialTheme.typography.bodyLarge)
            Text("Si un niño tiene dolor, manda el pediatra. Si el ajuste es importante, compártelo con un biomecánico o fisioterapeuta.", style = MaterialTheme.typography.bodyLarge)
        }
        Heading("Lo que se sabe y lo que no")
        Panel {
            Bullet("La IA de la cámara es MediaPipe Pose de Google. En un estudio con ciclistas tuvo un error de 3 a 6° en rodilla y cadera.")
            Bullet("El tobillo lo mide mal, así que la app no da ese ángulo.")
            Bullet("Casi todos los estudios son con adultos. Para niños se usan rangos más prudentes: espalda más alta y sillín algo más bajo al empezar.")
            Bullet("Las medidas de las bicis vienen de sus fabricantes o de recopilaciones, y cambian de un año a otro. En cada bici puedes ver de dónde salen.")
            Bullet("Los riesgos de una mala posición son relaciones vistas en estudios. Nadie puede predecir una lesión concreta.")
            Bullet("La anchura del manillar, las calas y la inclinación del sillín siguen la práctica habitual, con poco respaldo científico.")
        }
        Heading("Privacidad")
        Panel(color = Ink.okSoft) {
            Bullet("Los datos se guardan solo en este móvil, sin cuentas ni copias en la nube. Si borras la app, se pierden.")
            Bullet("Vídeos y fotos se analizan aquí y se borran al terminar.")
            Bullet("Internet se usa para dos cosas: buscar versiones nuevas en GitHub y, si lo pides, buscar una bici. Entonces solo se envían la marca y el modelo, a DuckDuckGo y a las webs que se abren.")
        }
        Heading("Fuentes")
        Panel {
            Source.entries.forEach { s ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }.padding(vertical = 8.dp)) {
                    Text(s.short, style = MaterialTheme.typography.titleSmall, color = Ink.blue)
                    Text(s.title, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Muted("Tipografías Fredoka y Nunito, licencia SIL OFL. MediaPipe, licencia Apache 2.0.")
    }
}
