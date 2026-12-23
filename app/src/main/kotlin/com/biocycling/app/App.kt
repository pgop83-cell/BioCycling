package com.biocycling.app

import android.app.Application
import com.biocycling.app.data.RiderStore
import com.biocycling.app.update.UpdateWorker
import com.biocycling.app.update.Updater
import java.io.File

class App : Application() {
    lateinit var store: RiderStore
        private set
    lateinit var updater: Updater
        private set

    override fun onCreate() {
        super.onCreate()
        store = RiderStore(this)
        updater = Updater(this)
        // Si la app se cerró a mitad de un análisis, no deben quedar imágenes.
        captureDir.deleteRecursively()
        UpdateWorker.schedule(this)
    }

    /** Carpeta temporal de vídeos y fotogramas. Se vacía al terminar cada análisis. */
    val captureDir: File get() = File(cacheDir, "captura")
}
