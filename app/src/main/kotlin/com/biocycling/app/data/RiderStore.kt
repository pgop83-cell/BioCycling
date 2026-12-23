package com.biocycling.app.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.biocycling.core.Bike
import com.biocycling.core.Rider
import com.biocycling.core.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Ciclistas del club, guardados solo en este móvil. */
class RiderStore(context: Context) {
    private val base = File(context.filesDir, "ciclistas.json")
    private val file = AtomicFile(base)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val state = MutableStateFlow(load())
    val riders: StateFlow<List<Rider>> = state.asStateFlow()

    private fun load(): List<Rider> {
        if (!base.exists()) return emptyList()
        return try {
            json.decodeFromString(file.readFully().decodeToString())
        } catch (e: Exception) {
            // Se aparta el archivo dañado en lugar de machacarlo con una lista vacía.
            Log.e("RiderStore", "No se pudieron leer los datos", e)
            base.copyTo(File(base.parentFile, "ciclistas-${System.currentTimeMillis()}.bak"), overwrite = true)
            emptyList()
        }
    }

    private fun change(f: (List<Rider>) -> List<Rider>) {
        state.update(f)
        scope.launch {
            lock.withLock {
                val out = file.startWrite()
                try {
                    out.write(json.encodeToString(state.value).encodeToByteArray())
                    file.finishWrite(out)
                } catch (e: Exception) {
                    file.failWrite(out)
                    Log.e("RiderStore", "No se pudieron guardar los datos", e)
                }
            }
        }
    }

    fun find(id: String?): Rider? = state.value.firstOrNull { it.id == id }

    fun save(r: Rider) = change { list -> if (list.any { it.id == r.id }) list.map { if (it.id == r.id) r else it } else list + r }

    fun delete(id: String) = change { list -> list.filterNot { it.id == id } }

    fun edit(id: String, f: (Rider) -> Rider) = change { list -> list.map { if (it.id == id) f(it) else it } }

    fun saveBike(riderId: String, bike: Bike) = edit(riderId) { r ->
        r.copy(bikes = if (r.bikes.any { it.id == bike.id }) r.bikes.map { if (it.id == bike.id) bike else it } else r.bikes + bike)
    }

    fun deleteBike(riderId: String, bikeId: String) = edit(riderId) { r -> r.copy(bikes = r.bikes.filterNot { it.id == bikeId }) }

    fun addSession(riderId: String, s: Session) = edit(riderId) { r -> r.copy(sessions = (r.sessions + s).takeLast(50)) }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
        val year: Int get() = LocalDate.now().year
        val today: Long get() = LocalDate.now().toEpochDay()
    }
}
