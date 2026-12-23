package com.biocycling.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.biocycling.app.App
import com.biocycling.app.data.RiderStore
import com.biocycling.app.pose.PoseEngine
import com.biocycling.app.pose.PoseEngine.detectPhoto
import com.biocycling.app.pose.PoseEngine.detectVideo
import com.biocycling.app.pose.VideoFrames
import com.biocycling.app.pose.fitWithin
import com.biocycling.core.Bike
import com.biocycling.core.Discipline
import com.biocycling.core.FitEngine
import com.biocycling.core.KeyFrame
import com.biocycling.core.MetricValue
import com.biocycling.core.PoseAnalyzer
import com.biocycling.core.PoseFrame
import com.biocycling.core.PoseReport
import com.biocycling.core.Rider
import com.biocycling.core.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface CaptureStage {
    data object Guide : CaptureStage
    data object Live : CaptureStage
    data class Working(val progress: Float) : CaptureStage
    data class Done(val report: PoseReport, val isStatic: Boolean, val saved: Boolean) : CaptureStage
    data class Error(val message: String) : CaptureStage
}

/** Analiza la grabación con la red precisa y borra las imágenes al salir. */
class CaptureModel(app: Application) : AndroidViewModel(app) {
    private val stage = MutableStateFlow<CaptureStage>(CaptureStage.Guide)
    val state: StateFlow<CaptureStage> = stage.asStateFlow()
    private val dir get() = getApplication<App>().captureDir
    private var job: Job? = null
    private var analyzer: PoseAnalyzer? = null

    fun goLive() { stage.value = CaptureStage.Live }

    fun restart() {
        job?.cancel()
        clean()
        stage.value = CaptureStage.Guide
    }

    fun newVideoFile(): File { dir.mkdirs(); return File(dir, "grabacion.mp4") }

    fun frameFile(index: Int) = File(dir, "f$index.jpg")

    fun analyzeVideo(uri: Uri, rollDeg: Double, rider: Rider, bike: Bike?) = run(rider, bike) { analyzer ->
        val context = getApplication<App>()
        val frames = mutableListOf<PoseFrame>()
        PoseEngine.forVideo(context).use { net ->
            VideoFrames.read(context, uri, stepMs = 40, maxMs = 14_000) { t, bmp, progress ->
                ensureActive()
                frames += net.detectVideo(bmp, t)
                frameFile(frames.size - 1).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                bmp.recycle()
                stage.value = CaptureStage.Working(progress)
            }
        }
        val report = analyzer.analyze(frames, rollDeg)
        // Solo se conservan los fotogramas que se van a enseñar.
        val keep = report.keyFrames.map { frameFile(it.frameIndex).name }.toSet()
        dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        report to false
    }

    fun analyzePhoto(bitmap: Bitmap, rollDeg: Double, rider: Rider, bike: Bike?) = run(rider, bike) { analyzer ->
        val b = bitmap.fitWithin(1280)
        val frame = PoseEngine.forPhoto(getApplication()).use { it.detectPhoto(b) }
        frameFile(0).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        analyzer.analyze(listOf(frame), rollDeg, isStatic = true) to true
    }

    fun import(uri: Uri, rider: Rider, bike: Bike?) {
        val context = getApplication<App>()
        if (context.contentResolver.getType(uri)?.startsWith("video/") == true) {
            analyzeVideo(uri, 0.0, rider, bike)
        } else {
            stage.value = CaptureStage.Working(0f)
            viewModelScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1280))
                        }.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                }
                if (bmp == null) stage.value = CaptureStage.Error("No se ha podido abrir la foto.") else analyzePhoto(bmp, 0.0, rider, bike)
            }
        }
    }

    private fun run(rider: Rider, bike: Bike?, work: suspend kotlinx.coroutines.CoroutineScope.(PoseAnalyzer) -> Pair<PoseReport, Boolean>) {
        job?.cancel()
        stage.value = CaptureStage.Working(0f)
        val targets = FitEngine.postureTargets(rider, bike?.discipline ?: Discipline.ROAD, RiderStore.year)
        val a = PoseAnalyzer(rider, bike, targets, RiderStore.year).also { analyzer = it }
        job = viewModelScope.launch(Dispatchers.Default) {
            dir.mkdirs()
            stage.value = try {
                val (report, isStatic) = work(a)
                CaptureStage.Done(report, isStatic, saved = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Incluye fallos nativos de memoria: se informa en lugar de cerrar la app.
                Log.e("CaptureModel", "Falló el análisis", e)
                clean()
                CaptureStage.Error("No se ha podido analizar. Prueba con un vídeo más corto o con mejor luz.")
            }
        }
    }

    fun correct(k: KeyFrame) {
        val s = stage.value as? CaptureStage.Done ?: return
        val a = analyzer ?: return
        stage.value = s.copy(report = a.applyManual(s.report, k, s.isStatic), saved = false)
    }

    fun save(riderId: String, bikeId: String?) {
        val s = stage.value as? CaptureStage.Done ?: return
        getApplication<App>().store.addSession(
            riderId,
            Session(RiderStore.today, bikeId, s.report.measurements.map { MetricValue(it.metric, it.value, it.status) }, s.report.corrections.map { it.title }),
        )
        stage.value = s.copy(saved = true)
    }

    fun loadFrame(index: Int): Bitmap? = BitmapFactory.decodeFile(frameFile(index).path)

    private fun clean() { dir.deleteRecursively() }

    override fun onCleared() { clean() }
}
