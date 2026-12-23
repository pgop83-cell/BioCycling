package com.biocycling.core

import kotlinx.serialization.Serializable

enum class Discipline(val label: String) {
    ROAD("Carretera"),
    GRAVEL("Gravel / ciclocross"),
    MTB("MTB"),
    URBAN("Paseo / infantil"),
}

enum class Level(val label: String, val hint: String) {
    BEGINNER("Empieza", "Menos de un año o sale de vez en cuando"),
    REGULAR("Habitual", "Entrena 1-3 días por semana"),
    ADVANCED("Compite", "Entrena 4 o más días o compite"),
}

enum class Flexibility(val label: String, val hint: String) {
    LOW("Baja", "De pie y sin doblar rodillas, no llega a los tobillos"),
    MEDIUM("Media", "Llega a los tobillos o a los pies"),
    HIGH("Alta", "Apoya las palmas en el suelo"),
}

@Serializable
data class Bike(
    val id: String,
    val brand: String = "",
    val model: String = "",
    val discipline: Discipline = Discipline.ROAD,
    /** Longitud de biela en mm. */
    val crankMm: Double? = null,
    /** Centro del pedalier a la parte superior del sillín, siguiendo el tubo (cm). */
    val saddleHeightCm: Double? = null,
    /** Punta del sillín por detrás de la vertical del pedalier (cm). */
    val setbackCm: Double? = null,
    /** Punta del sillín al centro del manillar (cm). */
    val noseToBarCm: Double? = null,
    /** Altura del sillín menos altura del manillar (cm). Positivo: manillar más bajo. */
    val dropCm: Double? = null,
    val barWidthCm: Double? = null,
    val saddleLengthCm: Double? = null,
    /** Geometría del cuadro según el fabricante (mm). */
    val stackMm: Double? = null,
    val reachMm: Double? = null,
    val clipless: Boolean = false,
    /** Largo de la potencia (mm). */
    val stemMm: Double? = null,
    val headAngle: Double? = null,
    /** Datos de la talla elegida, copiados aquí para que no cambien si cambia el catálogo. */
    val frame: BikeSize? = null,
    /** Página de donde salen las medidas del cuadro. */
    val source: String? = null,
    /** Piezas cuyo valor es el de serie según el fabricante y nadie ha comprobado en la bici. */
    val stock: Set<Component> = emptySet(),
) {
    val displayName: String
        get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Bici de ${discipline.label.lowercase()}" }

    /** Pone la talla y las piezas con las que se vende. Lo medido por el usuario se conserva si no cambia de talla. */
    fun withSize(s: BikeSize, source: String?): Bike {
        if (frame == s) return this
        val parts = buildSet {
            if (s.crankMm != null) add(Component.CRANK)
            if (s.stemMm != null) add(Component.STEM)
            if (s.barMm != null) add(Component.BAR_WIDTH)
        }
        return copy(
            frame = s, source = source, stock = parts, stackMm = s.stackMm, reachMm = s.reachMm, headAngle = s.headAngle,
            crankMm = s.crankMm, stemMm = s.stemMm, barWidthCm = s.barMm?.div(10),
            saddleHeightCm = null, setbackCm = null, noseToBarCm = null, dropCm = null,
        ).let { new ->
            // Si aún no tenía talla, lo que ya estaba medido es de esta misma bici.
            if (frame != null) return@let new
            new.copy(
                crankMm = crankMm ?: new.crankMm, stemMm = stemMm ?: new.stemMm, barWidthCm = barWidthCm ?: new.barWidthCm,
                saddleHeightCm = saddleHeightCm, setbackCm = setbackCm, noseToBarCm = noseToBarCm, dropCm = dropCm,
                stock = new.stock - setOfNotNull(Component.CRANK.takeIf { crankMm != null }, Component.STEM.takeIf { stemMm != null }, Component.BAR_WIDTH.takeIf { barWidthCm != null }),
            )
        }
    }

    /** Apunta cómo está una pieza ahora, en la unidad que usa la app para ella. */
    fun withCurrent(c: Component, v: Double?): Bike = when (c) {
        Component.CRANK -> copy(crankMm = v)
        Component.SADDLE_HEIGHT -> copy(saddleHeightCm = v)
        Component.SETBACK -> copy(setbackCm = v)
        Component.REACH -> copy(noseToBarCm = v)
        Component.BAR_HEIGHT -> copy(dropCm = v)
        Component.BAR_WIDTH -> copy(barWidthCm = v)
        Component.STEM -> copy(stemMm = v)
        else -> this
    }.copy(stock = stock - c)
}

/** Resultado guardado de una grabación: solo números, nunca imágenes. */
@Serializable
data class Session(
    val epochDay: Long,
    val bikeId: String?,
    val metrics: List<MetricValue>,
    val advice: List<String>,
)

@Serializable
data class MetricValue(val metric: Metric, val value: Double, val status: Status)

@Serializable
data class Rider(
    val id: String,
    val name: String,
    val birthYear: Int,
    val heightCm: Double,
    val inseamCm: Double,
    /** Del hueso del hombro al centro del puño cerrado (cm). */
    val armCm: Double? = null,
    /** Distancia entre los huesos de los hombros (cm). */
    val shoulderCm: Double? = null,
    val level: Level = Level.BEGINNER,
    val flexibility: Flexibility = Flexibility.MEDIUM,
    val pains: Set<PainZone> = emptySet(),
    val measuredOnEpochDay: Long = 0,
    val bikes: List<Bike> = emptyList(),
    val sessions: List<Session> = emptyList(),
) {
    fun age(currentYear: Int): Int = currentYear - birthYear

    /** Cada cuántos días conviene volver a medir. En crecimiento, cada 3 meses. */
    fun remeasureEveryDays(currentYear: Int): Int = if (age(currentYear) < 18) 90 else 365

    fun needsRemeasure(todayEpochDay: Long, currentYear: Int): Boolean =
        todayEpochDay - measuredOnEpochDay >= remeasureEveryDays(currentYear)
}

enum class Status { OK, WATCH, ADJUST, UNKNOWN }

/** Comprobaciones de los datos del ciclista; devuelve mensajes para mostrar en el formulario. */
object RiderValidator {
    fun problems(birthYear: Int?, heightCm: Double?, inseamCm: Double?, armCm: Double?, currentYear: Int): List<String> = buildList {
        if (birthYear == null || currentYear - birthYear !in 3..100) add("Revisa el año de nacimiento.")
        if (heightCm == null || heightCm !in 85.0..220.0) add("La altura debe estar entre 85 y 220 cm.")
        if (inseamCm == null) {
            add("Falta la entrepierna: es la medida más importante.")
        } else if (heightCm != null && heightCm in 85.0..220.0 && inseamCm / heightCm !in 0.38..0.54) {
            add("La entrepierna no cuadra con la altura. Mídela otra vez, descalzo y con el libro bien arriba.")
        }
        if (armCm != null && heightCm != null && armCm / heightCm !in 0.30..0.46) {
            add("El largo de brazo no cuadra con la altura. Mídelo del hombro al centro del puño cerrado.")
        }
    }
}
