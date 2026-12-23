package com.biocycling.core

import kotlin.math.abs

/** Lo que puede pasar si una pieza se queda como está. */
data class Risk(
    val component: Component,
    /** Qué pasa ahora, en una frase corta. */
    val title: String,
    /** Zonas que esa posición suele cargar, de más a menos relacionada. */
    val zones: List<PainZone>,
    /** Lo que se asocia a mantenerla así durante meses. */
    val longTerm: String,
    val fix: String,
    val status: Status,
    val sources: List<Source>,
)

/**
 * Traduce cada desajuste en las zonas que carga. Usa la misma tabla que la sección de dolores,
 * leída al revés, para que las dos digan siempre lo mismo.
 */
object RiskAdvisor {
    fun risks(fit: FitResult): List<Risk> = fit.recommendations.mapNotNull(::risk).sortedByDescending { it.status == Status.ADJUST }

    private fun risk(r: Recommendation): Risk? {
        if (r.status != Status.ADJUST && r.status != Status.WATCH) return null
        val delta = r.delta ?: return null
        if (r.component == Component.STEM && abs(delta) <= 10) return null
        // La potencia y la talla cambian la distancia al manillar: cargan lo mismo que ella.
        val asReach = r.component == Component.STEM || r.component == Component.FRAME
        val zones = PainAdvisor.guides.filter { g ->
            g.fixes.any { f -> if (asReach) f.component == Component.REACH && PainAdvisor.agrees(f, Component.REACH, delta) else f.component == r.component && PainAdvisor.agrees(f, r.component, delta) }
        }
        val (title, longTerm) = words(r.component, delta) ?: return null
        if (zones.isEmpty() && longTerm.isEmpty()) return null
        return Risk(r.component, title, zones.map { it.zone }, longTerm, r.action, r.status, zones.flatMap { it.sources }.distinct().take(3))
    }

    private fun words(c: Component, delta: Double): Pair<String, String>? {
        val d = fmt(abs(delta))
        return when (c) {
            Component.SADDLE_HEIGHT -> if (delta > 0) {
                "Sillín $d cm bajo" to "La rodilla pedalea muy doblada. Mantenido meses, se asocia a dolor alrededor de la rótula y a tendones irritados por delante."
            } else {
                "Sillín $d cm alto" to "La pierna se estira de más y la cadera se balancea. Mantenido, se asocia a molestias detrás y por fuera de la rodilla, en el tendón de Aquiles y en la zona lumbar."
            }
            Component.SETBACK -> if (delta > 0) {
                "Sillín $d cm adelantado" to "La rodilla sobrepasa el pedal y la rótula puede trabajar con más presión."
            } else {
                "Sillín $d cm retrasado" to "Alarga la pierna y tira de la parte de atrás del muslo y la rodilla."
            }
            Component.CRANK -> if (delta < 0) {
                "Bielas $d mm largas" to "Doblan más la rodilla y la cadera arriba en cada pedalada. En una pierna corta puede acabar en dolor delante de la rodilla o pinzamiento en la ingle."
            } else {
                null
            }
            Component.REACH -> if (delta < 0) {
                "Manillar $d cm lejos" to "Va estirado, con los brazos rectos. Se asocia a sobrecarga de cuello, hombros, zona lumbar y hormigueo en las manos."
            } else {
                "Manillar $d cm cerca" to "Va encogido: controla peor la bici y las rodillas pueden acercarse a los codos."
            }
            Component.BAR_HEIGHT -> if (delta < 0) {
                "Manillar $d cm bajo" to "El tronco se inclina de más. Se asocia a dolor lumbar y de cuello, y a manos dormidas por apoyar demasiado peso."
            } else {
                null
            }
            Component.BAR_WIDTH -> if (delta < 0) {
                "Manillar $d cm ancho" to "Los brazos van abiertos y los hombros trabajan de más."
            } else {
                "Manillar $d cm estrecho" to "Quita control y junta los hombros."
            }
            Component.STEM -> if (delta < 0) {
                "Potencia $d mm larga" to "Aleja el manillar: puede cargar cuello, hombros, zona lumbar y manos."
            } else {
                "Potencia $d mm corta" to "Acerca el manillar: puede ir encogido y la dirección se vuelve nerviosa."
            }
            Component.FRAME -> if (delta < 0) {
                "La bici le queda grande" to "Va estirado, frena peor y le cuesta apoyar los pies. Es lo que más caídas y sobrecargas de cuello, espalda y manos puede traer, y no se arregla del todo con ajustes."
            } else {
                "La bici se le ha quedado pequeña" to "Va encogido y con las rodillas muy dobladas si el sillín no llega a su altura."
            }
            else -> null
        }
    }
}
