package com.biocycling.app.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.biocycling.app.App
import com.biocycling.app.BuildConfig
import com.biocycling.app.MainActivity
import com.biocycling.app.R
import com.biocycling.core.Release
import com.biocycling.core.Releases
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Busca versiones nuevas en las publicaciones (releases) del repositorio, las descarga,
 * comprueba su huella SHA-256 y las instala. Android exige además que la firma sea la misma.
 */
class Updater(private val context: Context) {
    private val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val status: StateFlow<UpdateState> = state.asStateFlow()
    private val lock = Mutex()
    private val dir = File(context.cacheDir, "actualizacion")

    /** La pantalla está a la vista: no se reinicia la app sin que lo pida la persona. */
    @Volatile var inForeground = false

    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        if (state.value is UpdateState.Downloading || state.value is UpdateState.Installing) return@withContext null
        state.value = UpdateState.Checking
        try {
            val release = fetchLatest()
            val update = release?.let { Releases.updateFor(it, BuildConfig.VERSION_NAME) }
            state.value = if (update != null) UpdateState.Available(update) else UpdateState.UpToDate
            if (update == null) dir.deleteRecursively()
            update
        } catch (e: Exception) {
            Log.w("Updater", "No se pudo buscar la actualización", e)
            state.value = UpdateState.Failed("No se ha podido buscar. Revisa la conexión.")
            null
        }
    }

    private fun fetchLatest(): Release? {
        val c = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            when (c.responseCode) {
                200 -> Releases.parse(c.inputStream.bufferedReader().readText())
                404 -> null // Todavía no hay ninguna versión publicada.
                else -> throw IOException("GitHub respondió ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Android 12 o posterior deja actualizar sin preguntar si la app se instaló a sí misma antes. */
    fun canInstallSilently(): Boolean = Build.VERSION.SDK_INT >= 31 && canInstall() && try {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName == context.packageName
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    suspend fun downloadAndInstall(release: Release) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val apk = download(release)
                state.value = UpdateState.Installing(release)
                install(apk)
            } catch (e: Exception) {
                Log.w("Updater", "Falló la actualización", e)
                state.value = UpdateState.Failed(if (e is SecurityException) "La descarga no coincide con la publicada. No se ha instalado." else "No se ha podido descargar. Inténtalo otra vez.")
            }
        }
    }

    private fun download(release: Release): File {
        val asset = checkNotNull(release.apk)
        val expected = checkNotNull(release.apkSha256)
        dir.mkdirs()
        val target = File(dir, "BioCycling-${release.version}.apk")
        if (target.exists() && sha256(target) == expected) return target
        dir.listFiles()?.forEach { it.delete() }

        val part = File(dir, "descarga.part")
        state.value = UpdateState.Downloading(release, 0f)
        val c = URL(asset.url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (c.responseCode != 200) throw IOException("Descarga: ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: asset.size
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) state.value = UpdateState.Downloading(release, (done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        if (sha256(part) != expected) {
            part.delete()
            throw SecurityException("La huella no coincide")
        }
        if (!part.renameTo(target)) throw IOException("No se pudo guardar la descarga")
        return target
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
            session.commit(pi.intentSender)
        }
    }

    internal fun onInstallFailed(message: String?) {
        state.value = UpdateState.Failed(message ?: "La instalación no ha terminado.")
    }

    internal fun onInstallCancelled() {
        val s = state.value
        state.value = if (s is UpdateState.Installing) UpdateState.Available(s.release) else UpdateState.Idle
    }

    fun notifyAvailable(version: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = NotificationManagerCompat.from(context)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(
            1,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("BioCycling $version está lista")
                .setContentText("Toca para actualizar").setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    private companion object {
        const val CHANNEL = "actualizaciones"
    }
}

/** Recibe del sistema el resultado de la instalación. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as App).updater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.onInstallCancelled()
            PackageInstaller.STATUS_FAILURE_STORAGE -> updater.onInstallFailed("Falta espacio en el móvil para actualizar.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                updater.onInstallFailed("Esta versión no se puede instalar encima de la actual.")
            else -> updater.onInstallFailed(null)
        }
    }
}

/** Revisión diaria. Con wifi, e instala sola si Android lo permite y la app no está abierta. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updater = (applicationContext as App).updater
        if (updater.inForeground) return Result.success()
        val release = updater.check() ?: return Result.success()
        if (updater.canInstallSilently() && !updater.inForeground) updater.downloadAndInstall(release) else updater.notifyAvailable(release.version)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("actualizar", ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}
