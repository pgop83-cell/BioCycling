package com.biocycling.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.tan

/** Una talla de un modelo. Longitudes en mm; alturas del ciclista en cm. */
@Serializable
data class BikeSize(
    @SerialName("talla") val name: String,
    @SerialName("alturaMin") val heightMin: Double? = null,
    @SerialName("alturaMax") val heightMax: Double? = null,
    @SerialName("entrepiernaMin") val inseamMin: Double? = null,
    @SerialName("tubo") val seatTubeMm: Double? = null,
    @SerialName("stack") val stackMm: Double? = null,
    @SerialName("reach") val reachMm: Double? = null,
    @SerialName("anguloSillin") val seatAngle: Double? = null,
    @SerialName("anguloDireccion") val headAngle: Double? = null,
    @SerialName("biela") val crankMm: Double? = null,
    @SerialName("potencia") val stemMm: Double? = null,
    @SerialName("manillar") val barMm: Double? = null,
) {
    val hasHeights get() = heightMin != null || heightMax != null
    val hasGeometry get() = stackMm != null && reachMm != null

    /** Lo que se sabe de esta talla, para enseñarlo junto a ella. */
    val frameText: String?
        get() = listOfNotNull(
            stackMm?.let { "stack ${fmt(it)}" }, reachMm?.let { "reach ${fmt(it)}" }, seatTubeMm?.let { "tubo del sillín ${fmt(it)}" },
        ).takeIf { it.isNotEmpty() }?.joinToString(", ", "Cuadro: ", " mm")
    val partsText: String?
        get() = listOfNotNull(
            crankMm?.let { "bielas ${fmt(it)}" }, stemMm?.let { "potencia ${fmt(it)}" }, barMm?.let { "manillar ${fmt(it)}" },
        ).takeIf { it.isNotEmpty() }?.joinToString(", ", "De serie: ", " mm")

    val heightText: String?
        get() = when {
            heightMin != null && heightMax != null -> "${fmt(heightMin)} a ${fmt(heightMax)} cm"
            heightMin != null -> "Más de ${fmt(heightMin)} cm"
            heightMax != null -> "Hasta ${fmt(heightMax)} cm"
            else -> null
        }
}

@Serializable
data class BikeModel(
    @SerialName("marca") val brand: String,
    @SerialName("modelo") val model: String,
    @SerialName("tipo") val discipline: Discipline,
    @SerialName("fuente") val source: String,
    /** true si las medidas salen de la web o el manual del fabricante; false si son de una recopilación. */
    @SerialName("oficial") val official: Boolean = false,
    @SerialName("tallas") val sizes: List<BikeSize>,
    @SerialName("infantil") val kids: Boolean = false,
    @SerialName("rueda") val wheel: Int? = null,
    /** Dónde está la guía de tallas, si no es la misma página que la geometría. */
    @SerialName("guiaTallas") val sizeGuide: String? = null,
) {
    val sizesText: String
        get() = sizes.singleOrNull()?.let { s -> "Talla única" + s.heightText?.let { ", ${it.replaceFirstChar(Char::lowercase)}" }.orEmpty() } ?: ("Tallas " + sizes.joinToString(", ") { it.name })
}

object Catalog {
    val models: List<BikeModel> by lazy {
        val text = checkNotNull(Catalog::class.java.getResourceAsStream("/bicis.json")).use { it.readBytes().decodeToString() }
        Json.decodeFromString(text)
    }
    val brands: List<String> by lazy { models.map { it.brand }.distinct() }

    /** Minúsculas y sin acentos, para comparar textos. */
    fun plain(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** El modelo del catálogo que corresponde a un nombre escrito a mano, como "Orca M30 talla 53". */
    fun match(brand: String, model: String): BikeModel? {
        val words = plain("$brand $model").split(Regex("[^a-z0-9]+"))
        return models.filter { m -> plain("${m.brand} ${m.model}").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.all { it in words } }.maxByOrNull { it.model.length }
    }

    /** Modelos que contienen todas las palabras escritas. */
    fun search(query: String): List<BikeModel> {
        val words = plain(query).split(Regex("\\s+")).filter { it.isNotBlank() }
        return models.filter { m -> plain("${m.brand} ${m.model}").let { t -> words.all { it in t } } }
    }
}

enum class SizeMatch(val label: String) {
    BEST("Su talla"),
    FITS("También le vale"),
    SMALL("Pequeña"),
    BIG("Grande"),
    UNKNOWN("Sin datos"),
}

data class SizeVerdict(val size: BikeSize, val match: SizeMatch, val why: String)

/** Potencia y espaciadores que harían falta para llevar el manillar a su sitio. */
data class StemFit(val lengthMm: Double, val spacersMm: Double, val minLengthMm: Double) {
    val frameTooLong get() = lengthMm < minLengthMm
    val frameTooShort get() = lengthMm > MAX_LENGTH
    val headTooLow get() = spacersMm > 45
    val headTooHigh get() = spacersMm < -15

    companion object { const val MAX_LENGTH = 130.0 }
}

/**
 * Elige talla con la guía del fabricante. Cuando la altura cae en dos tallas, o no hay guía,
 * decide la geometría: gana la que pide una potencia más normal.
 */
object SizeAdvisor {
    /** Lo mínimo entre el final del tubo y la parte alta del sillín: abrazadera, tija y sillín. */
    private const val SADDLE_STACK_CM = 6.0

    /** Altura a partir de la que una bici infantil se queda corta si el fabricante no da un máximo. */
    private fun wheelLimit(wheel: Int?): Double = when (wheel) { 20 -> 135.0; 24 -> 155.0; 26 -> 170.0; else -> 999.0 }

    fun evaluate(rider: Rider, model: BikeModel, currentYear: Int): List<SizeVerdict> {
        val basics = model.sizes.map { s ->
            val v = judge(rider, s, model.discipline, currentYear)
            val limit = wheelLimit(model.wheel)
            if (s.heightMax == null && rider.heightCm > limit) v.copy(match = SizeMatch.SMALL, why = "Con ruedas de ${model.wheel}\" se queda corta a partir de unos ${fmt(limit)} cm.") else v
        }
        val candidates = basics.withIndex().filter { it.value.match == SizeMatch.FITS }
        val best = candidates.minByOrNull { cost(rider, it.value.size, model.discipline, currentYear) }?.index
        return basics.mapIndexed { i, v -> if (i == best) v.copy(match = SizeMatch.BEST) else v }
    }

    fun judge(rider: Rider, s: BikeSize, d: Discipline, currentYear: Int): SizeVerdict {
        val h = rider.heightCm
        fun v(m: SizeMatch, why: String) = SizeVerdict(s, m, why)
        val saddle = FitEngine.saddleTarget(rider, d, s.crankMm, currentYear)
        if (s.seatTubeMm != null && s.seatTubeMm / 10 + SADDLE_STACK_CM > saddle + 0.5) {
            return v(SizeMatch.BIG, "Ni con el sillín abajo del todo quedaría a su altura.")
        }
        if (s.inseamMin != null && rider.inseamCm < s.inseamMin) return v(SizeMatch.BIG, "Pide ${fmt(s.inseamMin)} cm de entrepierna y tiene ${fmt(rider.inseamCm)}.")
        val stem = stemFit(rider, s, d, currentYear)
        if (s.hasHeights) {
            return when {
                // "Hasta 166 cm" no dice desde cuánto: lo dice el cuadro.
                s.heightMin == null && (stem?.frameTooLong ?: (h < s.heightMax!! - 12)) -> v(SizeMatch.BIG, "Quedaría muy estirado, incluso con una potencia corta.")
                s.heightMax == null && (stem?.frameTooShort ?: (h > s.heightMin!! + 15)) -> v(SizeMatch.SMALL, "El manillar quedaría demasiado cerca.")
                s.heightMin != null && h < s.heightMin -> v(SizeMatch.BIG, "Es para ${s.heightText!!.replaceFirstChar(Char::lowercase)}.")
                s.heightMax != null && h > s.heightMax -> v(SizeMatch.SMALL, "Es para ${s.heightText!!.replaceFirstChar(Char::lowercase)}.")
                else -> v(SizeMatch.FITS, "Guía de tallas: ${s.heightText!!.replaceFirstChar(Char::lowercase)}.")
            }
        }
        if (stem != null) {
            return when {
                stem.frameTooLong -> v(SizeMatch.BIG, "Quedaría muy estirado, incluso con una potencia corta.")
                stem.frameTooShort || stem.headTooLow -> v(SizeMatch.SMALL, "El manillar quedaría demasiado cerca o demasiado bajo.")
                else -> v(SizeMatch.FITS, "Calculado con las medidas del cuadro.")
            }
        }
        return if (s.inseamMin != null) v(SizeMatch.FITS, "Desde ${fmt(s.inseamMin)} cm de entrepierna.") else v(SizeMatch.UNKNOWN, "No hay guía de tallas para este modelo.")
    }

    fun stemFit(rider: Rider, s: BikeSize, d: Discipline, currentYear: Int): StemFit? {
        if (s.stackMm == null || s.reachMm == null) return null
        val bar = FitEngine.barTarget(rider, d, s.crankMm, currentYear)
        return FitEngine.stemFit(s.stackMm, s.reachMm, s.headAngle, bar, rider.heightCm < 150)
    }

    private fun cost(rider: Rider, s: BikeSize, d: Discipline, currentYear: Int): Double {
        var c = 0.0
        val lo = s.heightMin ?: s.heightMax?.minus(8)
        val hi = s.heightMax ?: s.heightMin?.plus(8)
        // Lejos del centro de la franja del fabricante, peor.
        if (lo != null && hi != null) c += abs(rider.heightCm - (lo + hi) / 2) / ((hi - lo) / 2)
        val usual = s.stemMm ?: when (d) { Discipline.ROAD -> 95.0; Discipline.GRAVEL -> 75.0; else -> 55.0 }
        stemFit(rider, s, d, currentYear)?.let { c += abs(it.lengthMm - usual) / 20 + if (it.headTooLow || it.frameTooLong || it.frameTooShort) 1.0 else 0.0 }
        return c
    }
}

/**
 * Comprueba que una tabla de geometría sea creíble. Los sitios que publican datos falsos para
 * evitar copias, o las tablas mal leídas, no cumplen estas reglas.
 */
object GeometryCheck {
    fun plausible(sizes: List<BikeSize>): Boolean {
        val g = sizes.filter { it.hasGeometry }
        if (g.isEmpty()) return false
        if (g.any { it.stackMm!! !in 300.0..720.0 || it.reachMm!! !in 220.0..560.0 || it.stackMm < it.reachMm * 0.95 }) return false
        if (g.any { (it.seatAngle ?: 74.0) !in 68.0..80.0 || (it.headAngle ?: 70.0) !in 60.0..76.0 }) return false
        return g.zipWithNext().all { (a, b) -> b.stackMm!! >= a.stackMm!! - 3 && b.reachMm!! >= a.reachMm!! - 3 } ||
            g.zipWithNext().all { (a, b) -> b.stackMm!! <= a.stackMm!! + 3 && b.reachMm!! <= a.reachMm!! + 3 }
    }

    /** El tubo superior efectivo sale del stack, el reach y el ángulo: si no cuadra, algo está mal. */
    fun topTubeMatches(s: BikeSize, topTubeMm: Double): Boolean {
        val a = s.seatAngle ?: return true
        if (!s.hasGeometry) return true
        return abs(s.reachMm!! + s.stackMm!! / tan(FitEngine.rad(a)) - topTubeMm) < 25
    }
}
