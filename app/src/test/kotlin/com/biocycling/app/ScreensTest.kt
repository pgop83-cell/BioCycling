package com.biocycling.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.biocycling.app.art.ExerciseArt
import com.biocycling.app.data.RiderStore
import com.biocycling.app.ui.BikePicker
import com.biocycling.app.ui.BioTheme
import com.biocycling.app.ui.CameraGuide
import com.biocycling.app.ui.FitScreen
import com.biocycling.app.ui.HomeScreen
import com.biocycling.app.ui.InfoScreen
import com.biocycling.app.ui.Ink
import com.biocycling.app.ui.LookupPanel
import com.biocycling.app.ui.LookupState
import com.biocycling.app.ui.PainDetailScreen
import com.biocycling.app.ui.PainMapScreen
import com.biocycling.app.ui.ReportScreen
import com.biocycling.app.ui.RiderScreen
import com.biocycling.app.ui.RiderWizard
import com.biocycling.app.ui.WorkingScreen
import com.biocycling.app.update.UpdateState
import com.biocycling.core.AngleRange
import com.biocycling.core.Bike
import com.biocycling.core.Catalog
import com.biocycling.core.Component
import com.biocycling.core.Correction
import com.biocycling.core.Discipline
import com.biocycling.core.Exercise
import com.biocycling.core.Joint
import com.biocycling.core.KeyFrame
import com.biocycling.core.KeyMoment
import com.biocycling.core.Level
import com.biocycling.core.Measurement
import com.biocycling.core.Metric
import com.biocycling.core.PainZone
import com.biocycling.core.Point
import com.biocycling.core.PoseReport
import com.biocycling.core.Quality
import com.biocycling.core.Release
import com.biocycling.core.ReleaseAsset
import com.biocycling.core.Rider
import com.biocycling.core.Status
import com.biocycling.core.WebGeometry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Abre cada pantalla con datos de ejemplo y guarda una captura en build/capturas. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val bike = Bike("b", "Conor", "WRC 24", Discipline.ROAD, crankMm = 165.0, saddleHeightCm = 52.0, setbackCm = 5.0, noseToBarCm = 47.0, dropCm = 3.0)
    private val kid = Rider("k1", "Lucía", RiderStore.year - 11, 143.0, 66.0, level = Level.REGULAR, measuredOnEpochDay = RiderStore.today - 100, bikes = listOf(bike), pains = setOf(PainZone.KNEE_FRONT))
    private val adult = Rider("a7", "Marcos", RiderStore.year - 34, 178.0, 84.0, level = Level.ADVANCED, measuredOnEpochDay = RiderStore.today)

    private fun shot(name: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { BioTheme(content) }
        snap(name)
    }

    private fun snap(name: String) {
        rule.mainClock.advanceTimeBy(700)
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/capturas").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun scrollTo(text: String) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasText(text, substring = true)).onFirst().performScrollTo()
        rule.mainClock.autoAdvance = false
    }

    @Test fun inicioVacio() = shot("01-inicio") { HomeScreen(emptyList(), UpdateState.Idle, {}, {}, {}, {}, {}) }

    @Test fun inicioConEquipo() = shot("02-equipo") {
        val r = Release("v1.1.0", "- Dibujos nuevos", assets = listOf(ReleaseAsset("a.apk", url = "https://github.com/x")))
        HomeScreen(listOf(kid, adult), UpdateState.Available(r), {}, {}, {}, {}, {})
    }

    @Test fun asistente() {
        var saved: Rider? = null
        shot("03-asistente-1") { RiderWizard(null, {}, { saved = it }) }
        fun next(text: String = "Siguiente") { rule.onNodeWithText(text).performClick(); rule.mainClock.advanceTimeBy(300) }
        rule.onNodeWithText("Nombre o apodo").performTextInput("Leo")
        rule.onNodeWithText("Año de nacimiento").performTextInput("${RiderStore.year - 10}")
        next()
        rule.onNodeWithText("Altura").performTextInput("138"); snap("03-asistente-2"); next()
        rule.onNodeWithText("Entrepierna").performTextInput("63,5"); snap("03-asistente-3"); next()
        snap("03-asistente-4"); next("Saltar esta medida")
        snap("03-asistente-5"); next("Saltar esta medida")
        rule.onNodeWithText("Llega a los tobillos o a los pies").performClick(); snap("03-asistente-6"); next()
        rule.onNodeWithText("Habitual").performClick(); snap("03-asistente-7"); next("Guardar")
        assertEquals("Leo", saved!!.name)
        assertEquals(63.5, saved!!.inseamCm, 0.0)
    }

    @Test fun ficha() = shot("04-ficha") { RiderScreen(kid, {}, {}, {}, {}, {}, {}, {}) }

    private fun tap(text: String, substring: Boolean = false) {
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(hasText(text, substring = substring)).onFirst().performScrollTo().performClick()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(300)
    }

    @Test fun elegirBici() {
        var saved: Bike? = null
        shot("05-bici-marcas") { BikePicker(kid, null, {}, { saved = it }, {}) }
        tap("Orbea"); snap("05-bici-modelos")
        tap("MX 24 Team Disc"); snap("05-bici-talla-unica")
        rule.onNodeWithText("Ver qué hay que hacer").performClick()
        assertEquals("MX 24 Team Disc", saved!!.model)
        assertEquals(152.0, saved!!.crankMm!!, 0.0)
        assertEquals(Discipline.MTB, saved!!.discipline)
    }

    @Test fun elegirTallaAdulto() {
        var saved: Bike? = null
        shot("05-bici-x") { BikePicker(adult, null, {}, { saved = it }, {}) }
        rule.onNodeWithText("Busca marca o modelo").performTextInput("orca"); snap("05-bici-buscar")
        tap("Orbea Orca"); snap("05-bici-tallas")
        tap("53"); snap("05-bici-tallas")
        rule.onNodeWithText("Ver qué hay que hacer").performClick()
        assertEquals("53", saved!!.frame!!.name)
    }

    @Test fun biciQueNoEsta() {
        var saved: Bike? = null
        shot("05-bici-y") { BikePicker(kid, null, {}, { saved = it }, {}) }
        rule.onNodeWithText("Busca marca o modelo").performTextInput("Conor WRC Junior"); snap("05-bici-no-esta")
        tap("Escribir mi bici"); snap("05-bici-escribir")
        rule.onNodeWithText("Talla").performTextInput("XS"); snap("05-bici-escribir-talla")
        tap("Seguir sin buscarla")
        assertEquals("XS", saved!!.frame!!.name)
        assertEquals("Conor" to "WRC Junior", saved!!.brand to saved!!.model)
    }

    /** Una bici guardada con la versión 1.0.0 no tiene talla: al editarla salen las de su modelo. */
    @Test fun biciAntiguaSinTalla() {
        var saved: Bike? = null
        val old = Bike("v", "orbea", "Orca M30", saddleHeightCm = 73.0)
        shot("05-bici-antigua") { BikePicker(adult, old, {}, { saved = it }, {}) }
        tap("55")
        rule.onNodeWithText("Ver qué hay que hacer").performClick()
        assertEquals("55", saved!!.frame!!.name)
        assertEquals(73.0, saved!!.saddleHeightCm!!, 0.0)
    }

    @Test fun buscandoEnInternet() = shot("05-bici-web") {
        val g = WebGeometry(Catalog.models.first { it.model == "Orca" }.sizes, "https://www.orbea.com/es-es/orca", "Orca M30i, Orbea")
        Column {
            listOf(LookupState.Searching("Mirando orbea.com"), LookupState.Found(g, true), LookupState.Manual(true), LookupState.Offline).forEach { LookupPanel(it, Modifier.padding(8.dp), {}, {}, {}) }
        }
    }

    @Test fun ajusteNino() {
        shot("06-ajuste") { FitScreen(kid, kid.bikes.first(), {}, {}, {}, {}, {}) }
        scrollTo("Son relaciones"); snap("06-ajuste-riesgos")
        scrollTo("Cómo hacer los cambios"); snap("06-ajuste-abajo")
    }

    @Test fun compararMedidaActual() {
        val state = androidx.compose.runtime.mutableStateOf(Bike("c", "Orbea", "Orca").withSize(Catalog.models.first { it.model == "Orca" }.sizes.first { it.name == "53" }, "x"))
        shot("06-comparar-1") { FitScreen(adult, state.value, {}, {}, {}, { state.value = it }, {}) }
        tap("Altura del sillín")
        tap("¿Cómo la lleva ahora?"); snap("06-comparar-2")
        rule.onNodeWithText("Ahora mide").performTextInput("70")
        tap("Comparar"); snap("06-comparar-3")
        assertEquals(70.0, state.value.saddleHeightCm!!, 0.0)
        rule.onAllNodes(hasText("bajo", substring = true)).onFirst().assertExists()
    }

    @Test fun ajusteBiciGrande() = shot("06-ajuste-grande") {
        val orca = Catalog.models.first { it.model == "Orca" }
        FitScreen(kid, Bike("c", "Orbea", "Orca").withSize(orca.sizes.first(), orca.source), {}, {}, {}, {}, {})
    }

    @Test fun mapaDolor() {
        shot("07-dolor") { PainMapScreen(kid, {}, {}) }
        rule.onNodeWithText("Delante", substring = false).assertExists()
    }

    @Test fun dolorDetalle() {
        shot("08-alarma") { PainDetailScreen(kid, PainZone.KNEE_FRONT, {}, {}, {}) }
        rule.onNodeWithText("No le pasa nada de esto").performClick(); snap("08-dolor")
        scrollTo("Ejercicios"); snap("08-ejercicios")
    }

    @Test fun dolorUrgente() {
        shot("08-x") { PainDetailScreen(kid, PainZone.HIP, {}, {}, {}) }
        rule.onNodeWithText("Tiene fiebre o se encuentra mal").performClick()
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithText("Continuar").performClick(); snap("08-urgente")
        rule.onNodeWithText("Id a urgencias hoy").assertExists()
    }

    @Test fun guiaCamara() = shot("09-camara") { CameraGuide(kid, {}, {}, {}) }

    @Test fun analizando() = shot("10-analizando") { WorkingScreen(kid, bike, .42f) {} }

    @Test fun informe() {
        val joints = mapOf(
            Joint.HIP to Point(400.0, 300.0), Joint.KNEE to Point(500.0, 420.0), Joint.ANKLE to Point(470.0, 570.0), Joint.HEEL to Point(445.0, 590.0),
            Joint.TOE to Point(530.0, 605.0), Joint.SHOULDER to Point(540.0, 170.0), Joint.ELBOW to Point(620.0, 260.0), Joint.WRIST to Point(700.0, 290.0),
        )
        val report = PoseReport(
            listOf(
                Measurement(Metric.KNEE_BDC, 49.0, AngleRange(33.0, 38.0, 43.0), Status.ADJUST, 5.0),
                Measurement(Metric.HIP_TDC, 66.0, AngleRange(55.0, 72.0, 180.0), Status.OK, 5.0),
                Measurement(Metric.TRUNK, 47.0, AngleRange(45.0, 52.0, 62.0), Status.OK, 5.0),
                Measurement(Metric.ELBOW, 8.0, AngleRange(10.0, 22.0, 40.0), Status.WATCH, 5.0),
            ),
            listOf(Correction("Sube el sillín 0,5 cm", "La rodilla va muy doblada abajo del todo (49°).", Component.SADDLE_HEIGHT, Status.ADJUST), Correction("Suelta los codos", "Lleva los brazos casi rectos.", null, Status.WATCH)),
            listOf(KeyFrame(KeyMoment.BOTTOM, 0, 0, joints), KeyFrame(KeyMoment.TOP, 1, 0, joints)), Quality(300, 300, 17, emptyList()), false, 1,
        )
        val frame = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF8FA5B5.toInt()) }
        shot("11-informe") { ReportScreen(kid, report, false, false, { frame }, {}, {}, {}, {}) }
        Thread.sleep(300); snap("11-informe")
        scrollTo("Tus ángulos"); snap("11-angulos")
    }

    @Test fun info() = shot("12-info") { InfoScreen(UpdateState.UpToDate, {}, {}, {}) }

    @Test @Config(application = Application::class, qualifiers = "w620dp-h900dp-xhdpi")
    fun ejercicios() = shot("13-ejercicios") {
        Column {
            Exercise.entries.chunked(5).forEach { row ->
                Row { row.forEach { e -> Column { ExerciseArt(e, Modifier.size(120.dp).background(Ink.sky)); Text(e.title, style = MaterialTheme.typography.labelSmall) } } }
            }
        }
    }
}
