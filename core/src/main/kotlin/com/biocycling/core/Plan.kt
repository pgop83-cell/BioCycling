package com.biocycling.core

import kotlin.math.abs

/** Una orden concreta para una pieza, con su número. */
data class PlanStep(val component: Component, val text: String, val status: Status)

/** Convierte el estudio en "haz esto": qué poner, a qué medida y qué cambiar de lo que ya lleva. */
object Plan {
    fun steps(fit: FitResult, bike: Bike, bestSize: String? = null): List<PlanStep> =
        fit.recommendations.map { PlanStep(it.component, text(it, fit, bike, bestSize), it.status) }

    /** La talla del mismo modelo que le va a este ciclista, si la bici está en el catálogo. */
    fun bestSize(rider: Rider, bike: Bike, year: Int): String? =
        Catalog.models.firstOrNull { it.brand == bike.brand && it.model == bike.model }
            ?.let { m -> SizeAdvisor.evaluate(rider, m, year).firstOrNull { it.match == SizeMatch.BEST }?.size?.name }

    private fun text(r: Recommendation, fit: FitResult, bike: Bike, bestSize: String?): String {
        val delta = r.delta
        val ok = r.status == Status.OK
        fun move(what: String, plus: String, minus: String) = "${if (delta!! > 0) plus else minus} $what ${fmt(abs(delta))} cm: de ${r.current!!.removeSuffix(" cm")} a ${r.target}."
        return when (r.component) {
            Component.FRAME -> if (ok) "${r.current}. Es la suya." else "${r.current}. ${r.target}." + (bestSize?.takeIf { it != bike.frame?.name }?.let { " La suya es la $it." } ?: "")
            Component.CRANK -> when {
                bike.crankMm == null -> "Mira el número grabado en la biela. Le van de unos ${r.target}."
                delta!! < 0 && !ok -> "Cambia las de ${r.current} por unas de unos ${r.target}."
                else -> "Deja las de ${r.current}."
            }
            Component.SADDLE_HEIGHT -> when {
                delta == null -> "Ponlo a ${r.target}, del centro del pedalier a la parte de arriba."
                ok -> "Déjalo a ${r.current}."
                else -> move("el sillín", "Sube", "Baja")
            }
            Component.SETBACK -> when {
                delta == null -> "Deja la punta ${r.target} por detrás del pedalier."
                ok -> "Déjalo como está, a ${r.current}."
                else -> move("el sillín", "Retrasa", "Adelanta")
            }
            Component.SADDLE_TILT -> "Horizontal, con un nivel encima."
            Component.STEM -> {
                val p = fit.stem ?: return r.action
                val spacers = if (p.spacersMm > 0) "Debajo, ${fmt(p.spacersMm)} mm de espaciadores." else "Sin espaciadores debajo."
                when {
                    // Una potencia rara no arregla una talla equivocada: que nadie la compre por eso.
                    fit[Component.FRAME]?.status == Status.ADJUST -> "Primero la talla: la potencia no la arregla. No compres otra para compensar."
                    bike.stemMm == null -> "Mira cuánto mide la suya. Le va una de unos ${fmt(p.lengthMm)} mm. $spacers"
                    abs(delta ?: 0.0) > 10 -> "Cambia la potencia de ${r.current} por una de ${fmt(p.lengthMm)} mm. $spacers"
                    else -> "Deja la potencia de ${r.current}. $spacers"
                }
            }
            Component.REACH -> when {
                delta == null -> "Comprueba que haya ${r.target} de la punta del sillín al centro del manillar."
                ok -> "Déjala en ${r.current}."
                else -> move("el manillar", "Aleja", "Acerca")
            }
            Component.BAR_HEIGHT -> when {
                delta == null -> "Comprueba que el centro quede ${r.target.replaceFirstChar(Char::lowercase)}${if (r.target.startsWith("A la")) "" else " del sillín"}."
                ok -> "Déjalo como está."
                else -> "${if (delta < 0) "Sube" else "Puedes bajar"} el manillar ${fmt(abs(delta))} cm."
            }
            Component.BAR_WIDTH -> when {
                bike.barWidthCm == null -> "Unos ${r.target} de ancho."
                ok -> "Deja el de ${r.current}."
                else -> "El de ${r.current} es ${if (delta!! < 0) "ancho" else "estrecho"}. Si lo cambias, busca uno de unos ${r.target}."
            }
            Component.LEVERS -> "Acércalas hasta que llegue al freno con un dedo."
            Component.CLEATS -> if (bike.clipless) "Eje del pedal bajo la zona ancha del pie." else "La zona ancha del pie, sobre el eje del pedal."
        }
    }
}
