package com.biocycling.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.biocycling.app.ui.BikePicker
import com.biocycling.app.ui.BioTheme
import com.biocycling.app.ui.CameraGuide
import com.biocycling.app.ui.CaptureModel
import com.biocycling.app.ui.CaptureStage
import com.biocycling.app.ui.FitScreen
import com.biocycling.app.ui.HomeScreen
import com.biocycling.app.ui.InfoScreen
import com.biocycling.app.ui.LiveCamera
import com.biocycling.app.ui.PainDetailScreen
import com.biocycling.app.ui.PainMapScreen
import com.biocycling.app.ui.ReportScreen
import com.biocycling.app.ui.RiderScreen
import com.biocycling.app.ui.RiderWizard
import com.biocycling.app.ui.WorkingScreen
import com.biocycling.app.update.UpdateState
import com.biocycling.core.PainZone
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent { BioTheme { Main(application as App) } }
    }

    override fun onStart() { super.onStart(); (application as App).updater.inForeground = true }
    override fun onStop() { super.onStop(); (application as App).updater.inForeground = false }
}

private const val NONE = "-"

@Composable
fun Main(app: App, nav: NavHostController = rememberNavController()) {
    val riders by app.store.riders.collectAsStateWithLifecycle()
    val update by app.updater.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (app.updater.status.value == UpdateState.Idle) app.updater.check() }

    fun startUpdate() {
        val r = (app.updater.status.value as? UpdateState.Available)?.release ?: return
        scope.launch { app.updater.downloadAndInstall(r) }
    }
    val sourcesPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (app.updater.canInstall()) startUpdate() }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val onUpdate = { if (app.updater.canInstall()) startUpdate() else sourcesPermission.launch(app.updater.permissionIntent()) }
    val back: () -> Unit = { nav.popBackStack() }

    NavHost(nav, "home") {
        composable("home") {
            HomeScreen(riders, update, onUpdate, { nav.navigate("rider/$it") }, { nav.navigate("measure/$NONE") }, { nav.navigate("pain/$NONE") }, { nav.navigate("info") })
        }
        composable("info") { InfoScreen(update, { scope.launch { app.updater.check() } }, onUpdate, back) }
        composable("measure/{id}") { e ->
            val existing = app.store.find(e.arguments?.getString("id"))
            RiderWizard(existing, back) { r ->
                app.store.save(r)
                // Para avisar de versiones nuevas cuando la app está cerrada.
                if (existing == null && Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                if (existing != null) back() else nav.navigate("rider/${r.id}") { popUpTo("home") }
            }
        }
        composable("rider/{id}") { e ->
            val r = riders.firstOrNull { it.id == e.arguments?.getString("id") } ?: return@composable
            RiderScreen(
                r, back, { nav.navigate("measure/${r.id}") }, { nav.navigate("bike/${r.id}/${it ?: NONE}") }, { nav.navigate("fit/${r.id}/$it") },
                { nav.navigate("camera/${r.id}/$it") }, { nav.navigate("pain/${r.id}") }, { back(); app.store.delete(r.id) },
            )
        }
        composable("bike/{id}/{bike}") { e ->
            val r = riders.firstOrNull { it.id == e.arguments?.getString("id") } ?: return@composable
            val b = r.bikes.firstOrNull { it.id == e.arguments?.getString("bike") }
            BikePicker(
                r, b, back,
                onSave = {
                    app.store.saveBike(r.id, it)
                    back()
                    if (b == null) nav.navigate("fit/${r.id}/${it.id}")
                },
                onDelete = { nav.popBackStack("rider/{id}", false); app.store.deleteBike(r.id, b!!.id) },
            )
        }
        composable("fit/{id}/{bike}") { e ->
            val r = riders.firstOrNull { it.id == e.arguments?.getString("id") } ?: return@composable
            val b = r.bikes.firstOrNull { it.id == e.arguments?.getString("bike") } ?: return@composable
            FitScreen(r, b, back, { nav.navigate("camera/${r.id}/${b.id}") }, { nav.navigate("bike/${r.id}/${b.id}") }, { app.store.saveBike(r.id, it) }) { nav.navigate("zone/${r.id}/${it.name}") }
        }
        composable("pain/{id}") { e ->
            val id = e.arguments?.getString("id")
            PainMapScreen(riders.firstOrNull { it.id == id }, back) { nav.navigate("zone/$id/${it.name}") }
        }
        composable("zone/{id}/{zone}") { e ->
            val r = riders.firstOrNull { it.id == e.arguments?.getString("id") }
            val zone = PainZone.valueOf(checkNotNull(e.arguments?.getString("zone")))
            PainDetailScreen(r, zone, back, { on -> r?.let { app.store.edit(it.id) { x -> x.copy(pains = if (on) x.pains + zone else x.pains - zone) } } }) { nav.navigate("fit/${r!!.id}/$it") }
        }
        composable("camera/{id}/{bike}") { e ->
            val r = riders.firstOrNull { it.id == e.arguments?.getString("id") } ?: return@composable
            val b = r.bikes.firstOrNull { it.id == e.arguments?.getString("bike") }
            val model: CaptureModel = viewModel()
            val stage by model.state.collectAsStateWithLifecycle()
            when (val s = stage) {
                CaptureStage.Guide -> CameraGuide(r, back, model::goLive) { model.import(it, r, b) }
                CaptureStage.Live -> LiveCamera(r, b, model, model::restart)
                is CaptureStage.Working -> WorkingScreen(r, b, s.progress, model::restart)
                is CaptureStage.Done -> ReportScreen(r, s.report, s.isStatic, s.saved, model::loadFrame, model::correct, { model.save(r.id, b?.id) }, model::restart, back)
                is CaptureStage.Error -> com.biocycling.app.ui.Page("Algo ha fallado", model::restart, bottom = { com.biocycling.app.ui.BigButton("Volver a intentarlo", onClick = model::restart) }) {
                    androidx.compose.material3.Text(s.message)
                }
            }
        }
    }
}
