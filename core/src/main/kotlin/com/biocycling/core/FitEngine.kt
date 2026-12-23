package com.biocycling.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** Piezas en el orden en que se ajustan. */
enum class Component(val label: String) {
    FRAME("Talla de la bici"),
    CRANK("Bielas"),
    SADDLE_HEIGHT("Altura del sillín"),
    SETBACK("Retroceso del sillín"),
    SADDLE_TILT("Inclinación del sillín"),
    STEM("Potencia y espaciadores"),
    REACH("Distancia al manillar"),
    BAR_HEIGHT("Altura del manillar"),
    BAR_WIDTH("Anchura del manillar"),
    LEVERS("Manetas de freno"),
    CLEATS("Pies y calas"),
}

/** Cuánto respaldo tiene la recomendación en los estudios consultados. */
enum class Evidence(val label: String) {
    GOOD("Respaldo sólido"),
    MODERATE("Respaldo moderado"),
    PRACTICE("Práctica habitual"),
}

data class Recommendation(
    val component: Component,
    val target: String,
    val range: String?,
    val current: String?,
    val status: Status,
    /** Diferencia con signo entre objetivo y valor actual, en la unidad del componente. */
    val delta: Double?,
    val action: String,
    val howToMeasure: String,
    val why: String,
    val evidence: Evidence,
    val sources: List<Source>,
)

/** Rango angular aceptado, en grados. */
data class AngleRange(val min: Double, val target: Double, val max: Double)

data class PostureTargets(
    val kneeBdc: AngleRange,
    val kneeBdcStatic: AngleRange,
    val trunk: AngleRange,
    val shoulder: AngleRange,
    val elbow: AngleRange,
)

/** Posición objetivo en cm respecto al pedalier: x hacia delante, y hacia arriba. */
data class FitGeometry(
    val saddleHeightCm: Double,
    val crankCm: Double,
    val saddle: Point,
    val bar: Point,
    val hand: Point,
    val hip: Point,
    val shoulder: Point,
    val elbow: Point,
    val knee: Point,
    val ankle: Point,
    val pedal: Point,
    val head: Point,
)

data class StemPlan(val lengthMm: Double, val spacersMm: Double)

data class FitResult(
    val recommendations: List<Recommendation>,
    val targets: PostureTargets,
    val geometry: FitGeometry,
    val warnings: List<String>,
    /** Potencia y espaciadores redondeados a piezas que se venden, si se conoce el cuadro. */
    val stem: StemPlan? = null,
) {
    operator fun get(c: Component): Recommendation? = recommendations.firstOrNull { it.component == c }
}

/**
 * Calcula la posición de partida de cada componente a partir de las medidas del ciclista.
 *
 * El resultado es un punto de partida: la grabación lateral es la que confirma la altura del
 * sillín, porque ninguna fórmula acierta en todos los cuerpos.
 */
object FitEngine {
    private const val SEAT_ANGLE = 74.0
    private const val HEAD_ANGLE = 72.0

    /** Lo que ocupan la tapa de la dirección y media potencia, en mm. */
    private const val HEADSET_STACK = 30.0

    fun rad(d: Double) = d * PI / 180

    fun postureTargets(rider: Rider, discipline: Discipline, currentYear: Int): PostureTargets {
        val age = rider.age(currentYear)
        val base = when {
            age < 12 -> AngleRange(45.0, 52.0, 62.0)
            age < 16 -> when (rider.level) {
                Level.BEGINNER -> AngleRange(43.0, 50.0, 60.0)
                else -> AngleRange(40.0, 46.0, 56.0)
            }
            else -> when (rider.level) {
                Level.BEGINNER -> AngleRange(42.0, 49.0, 58.0)
                Level.REGULAR -> AngleRange(38.0, 45.0, 52.0)
                Level.ADVANCED -> AngleRange(34.0, 43.0, 49.0)
            }
        }
        var shift = when (discipline) {
            Discipline.ROAD -> 0.0
            Discipline.GRAVEL -> 2.0
            Discipline.MTB -> 4.0
            Discipline.URBAN -> 10.0
        }
        if (rider.flexibility == Flexibility.LOW) shift += 4
        if (rider.pains.any { it in setOf(PainZone.LOWER_BACK, PainZone.NECK, PainZone.HANDS, PainZone.SHOULDERS) }) shift += 4
        shift = min(shift, 14.0)
        // En crecimiento se busca la mitad más flexionada del rango para no forzar la extensión.
        val knee = if (age < 18) AngleRange(33.0, 38.0, 43.0) else AngleRange(33.0, 37.0, 43.0)
        return PostureTargets(
            kneeBdc = knee,
            kneeBdcStatic = AngleRange(25.0, 30.0, 35.0),
            trunk = AngleRange(base.min + shift, base.target + shift, base.max + shift),
            // Cuanto más erguido va, más cerca del tronco caen los brazos.
            shoulder = AngleRange(65.0, (85.0 - 0.9 * (base.target + shift - 45)).coerceIn(72.0, 89.0), 98.0),
            elbow = AngleRange(10.0, 22.0, 40.0),
        )
    }

    /** Biela orientativa en mm: 21 % de la entrepierna, que equivale a un 20 % de la pierna completa. */
    fun crankTargetMm(inseamCm: Double): Double = (round(inseamCm * 10 * 0.21 / 5) * 5).coerceIn(90.0, 175.0)

    /** (mínimo, objetivo, máximo) de altura de sillín en cm desde el centro del pedalier. */
    fun saddleHeight(inseamCm: Double, crankMm: Double, age: Int, discipline: Discipline): AngleRange {
        // Dos métodos: 109 % de la entrepierna hasta el pedal, y fracción de entrepierna al pedalier.
        val byPedal = 1.09 * inseamCm - crankMm / 10
        val byFraction = (if (age < 16) 0.875 else 0.883) * inseamCm
        var lo = min(byPedal, byFraction)
        var hi = max(byPedal, byFraction)
        val margin = 0.01 * inseamCm
        if (hi - lo < 2 * margin) {
            val mid = (lo + hi) / 2
            lo = mid - margin
            hi = mid + margin
        }
        // En crecimiento se arranca por debajo del centro; la cámara dirá si hay que subir.
        val target = if (age < 18) lo + (hi - lo) * 0.35 else (lo + hi) / 2
        val offRoad = if (discipline == Discipline.MTB || discipline == Discipline.URBAN) 0.5 else 0.0
        return AngleRange(lo - offRoad, target - offRoad, hi - offRoad)
    }

    /**
     * Cuántos cm hay que mover el sillín para pasar de una flexión de rodilla a otra.
     * Positivo: subir. Modelo de dos segmentos (muslo y pierna) por el teorema del coseno.
     */
    fun saddleChangeForKnee(rider: Rider, fromDeg: Double, toDeg: Double): Double {
        val b = Body(rider)
        fun len(flex: Double) = sqrt(b.thigh * b.thigh + b.shank * b.shank + 2 * b.thigh * b.shank * cos(rad(flex)))
        return len(toDeg) - len(fromDeg)
    }

    /** Longitudes de segmentos en cm, con proporciones antropométricas ajustadas a la entrepierna real. */
    internal class Body(r: Rider) {
        private val legScale = r.inseamCm / (0.47 * r.heightCm)
        val thigh = 0.245 * r.heightCm * legScale
        val shank = 0.246 * r.heightCm * legScale
        val trunk = 0.288 * r.heightCm * ((r.heightCm - r.inseamCm) / (0.53 * r.heightCm))
        val arm = r.armCm ?: (0.382 * r.heightCm)
        val upperArm = arm * 0.487
        val foreArm = arm * 0.513
        val hipAboveSaddle = 0.05 * r.heightCm
        val hipBehindSaddle = 0.025 * r.heightCm
    }

    private data class Cockpit(val shoulder: Point, val elbow: Point, val hand: Point, val bar: Point)

    /** Posición del manillar que deja el tronco, el hombro y el codo en los ángulos pedidos. */
    private fun cockpit(b: Body, hip: Point, trunkDeg: Double, shoulderDeg: Double, elbowDeg: Double, d: Discipline, small: Boolean): Cockpit {
        val shoulder = hip + Point(b.trunk * cos(rad(trunkDeg)), b.trunk * sin(rad(trunkDeg)))
        val reachLen = sqrt(b.upperArm * b.upperArm + b.foreArm * b.foreArm + 2 * b.upperArm * b.foreArm * cos(rad(elbowDeg)))
        val armDir = rad(trunkDeg - 180 + shoulderDeg)
        val hand = shoulder + Point(reachLen * cos(armDir), reachLen * sin(armDir))
        val cosA = (b.upperArm * b.upperArm + reachLen * reachLen - b.foreArm * b.foreArm) / (2 * b.upperArm * reachLen)
        val elbowDir = armDir - kotlin.math.acos(cosA.coerceIn(-1.0, 1.0))
        val elbow = shoulder + Point(b.upperArm * cos(elbowDir), b.upperArm * sin(elbowDir))
        // En carretera la mano va en las manetas, por delante y encima del centro del manillar.
        val bar = if (d == Discipline.ROAD || d == Discipline.GRAVEL) {
            hand + Point(if (small) -7.0 else -8.0, -3.0)
        } else {
            hand + Point(2.0, -1.0)
        }
        return Cockpit(shoulder, elbow, hand, bar)
    }

    /** Altura de sillín objetivo en cm con esas bielas, o con las suyas ideales si no se conocen. */
    fun saddleTarget(rider: Rider, d: Discipline, crankMm: Double?, currentYear: Int): Double =
        saddleHeight(rider.inseamCm, crankMm ?: crankTargetMm(rider.inseamCm), rider.age(currentYear), d).target

    /** Centro del manillar objetivo, en cm desde el pedalier. */
    fun barTarget(rider: Rider, d: Discipline, crankMm: Double?, currentYear: Int): Point =
        compute(rider, Bike("", discipline = d, crankMm = crankMm), currentYear).geometry.bar

    /** Resuelve la potencia (de -6°) y los espaciadores que llevan el manillar a [bar] con ese cuadro. */
    fun stemFit(stackMm: Double, reachMm: Double, headAngle: Double?, bar: Point, small: Boolean): StemFit {
        val head = headAngle ?: HEAD_ANGLE
        val stemAng = rad(90 - head - 6)
        val dx = bar.x * 10 - reachMm
        val dy = bar.y * 10 - stackMm
        val ch = cos(rad(head))
        val sh = sin(rad(head))
        // L·cos(a) − s·cos(dirección) = dx ; L·sin(a) + s·sin(dirección) = dy
        val det = cos(stemAng) * sh + sin(stemAng) * ch
        val steerer = (dy * cos(stemAng) - dx * sin(stemAng)) / det
        return StemFit((dx * sh + dy * ch) / det, steerer - HEADSET_STACK, if (small) 30.0 else 35.0)
    }

    fun compute(rider: Rider, bike: Bike, currentYear: Int): FitResult {
        val age = rider.age(currentYear)
        val minor = age < 18
        val small = rider.heightCm < 150
        val d = bike.discipline
        val b = Body(rider)
        val targets = postureTargets(rider, d, currentYear)
        val warnings = mutableListOf<String>()
        val recs = mutableListOf<Recommendation>()

        // --- Talla
        bike.frame?.let { frame ->
            val v = SizeAdvisor.judge(rider, frame, d, currentYear)
            if (v.match != SizeMatch.UNKNOWN) recs += frameRecommendation(rider, frame, v, minor, warnings)
        }

        // --- Bielas
        val crankTarget = crankTargetMm(rider.inseamCm)
        val crankMin = crankTarget - 12.5
        val crankMax = crankTarget + 7.5
        val crank = bike.crankMm ?: crankTarget
        val crankTooLong = bike.crankMm != null && bike.crankMm > crankMax
        recs += Recommendation(
            Component.CRANK,
            target = "${fmt(crankTarget)} mm",
            range = "${fmt(crankMin)} a ${fmt(crankMax)} mm",
            current = bike.crankMm?.let { "${fmt(it)} mm" },
            status = when {
                bike.crankMm == null -> Status.UNKNOWN
                crankTooLong && bike.crankMm > crankTarget + 20 -> Status.ADJUST
                bike.crankMm in crankMin..crankMax -> Status.OK
                else -> Status.WATCH
            },
            delta = bike.crankMm?.let { crankTarget - it },
            action = when {
                bike.crankMm == null -> "Mira el número grabado en la cara interior de la biela y apúntalo en la bici."
                crankTooLong -> "Son largas para su pierna: obligan a doblar más la rodilla y la cadera arriba del todo. Si puedes, cambia a unas de unos ${fmt(crankTarget)} mm."
                bike.crankMm < crankMin -> "Son más cortas de lo habitual. No es un problema para las articulaciones: no hace falta cambiarlas."
                else -> "Correctas para su longitud de pierna."
            },
            howToMeasure = "Del centro del eje del pedal al centro del pedalier. Suele venir grabado en la biela.",
            why = "Una biela larga aumenta la flexión de rodilla y cadera en cada pedalada. En niños de 8 a 11 años, bielas del 20 % de la pierna dieron la misma potencia que las de 170 mm.",
            evidence = Evidence.MODERATE,
            sources = listOf(Source.MARTIN_KIDS, Source.BURRUS),
        )
        if (crankTooLong && bike.crankMm > crankTarget + 20) {
            warnings += "Las bielas son ${fmt(bike.crankMm - crankTarget)} mm más largas de lo recomendable para su pierna. Es lo primero que cambiaría si aparece dolor de rodilla o cadera."
        }

        // --- Altura del sillín
        val sh = saddleHeight(rider.inseamCm, crank, age, d)
        val shDelta = bike.saddleHeightCm?.let { sh.target - it }
        val shOk = bike.saddleHeightCm?.let { it in (sh.min - 0.3)..(sh.max + 0.3) }
        recs += Recommendation(
            Component.SADDLE_HEIGHT,
            target = "${fmt(sh.target)} cm",
            range = "${fmt(sh.min)} a ${fmt(sh.max)} cm",
            current = bike.saddleHeightCm?.let { "${fmt(it)} cm" },
            status = statusOf(shOk, shDelta, 2.5),
            delta = shDelta,
            action = when {
                shDelta == null -> "Coloca el sillín a ${fmt(sh.target)} cm y confírmalo con la cámara."
                shOk == true -> "Está en su rango. Confírmalo con la cámara."
                else -> moveText(shDelta, "Sube", "Baja", "el sillín") + stepText(shDelta)
            } + if (rider.level == Level.BEGINNER && age < 12) {
                " Si todavía no se maneja bien, déjalo 2 o 3 cm más bajo para que apoye los pies al parar, y súbelo poco a poco cuando gane confianza."
            } else {
                ""
            },
            howToMeasure = "Del centro del pedalier a la parte de arriba del sillín, siguiendo la línea del tubo.",
            why = "Es el ajuste que más cambia la carga de la rodilla. Bajo, comprime la rótula; alto, estira la parte de atrás y hace bailar la cadera.",
            evidence = Evidence.MODERATE,
            sources = if (age < 16) listOf(Source.BRITISH_CYCLING, Source.WAINWRIGHT, Source.MILLOUR) else listOf(Source.WAINWRIGHT, Source.ENCARNACION, Source.MILLOUR),
        )

        // --- Retroceso
        val setbackFactor = if (d == Discipline.MTB) 0.085 else 0.103
        val sb = setbackFactor * sh.target
        val sbMargin = 0.023 * sh.target
        val sbDelta = bike.setbackCm?.let { sb - it }
        val sbOk = bike.setbackCm?.let { abs(it - sb) <= sbMargin }
        recs += Recommendation(
            Component.SETBACK,
            target = "${fmt(sb)} cm",
            range = "${fmt(sb - sbMargin)} a ${fmt(sb + sbMargin)} cm",
            current = bike.setbackCm?.let { "${fmt(it)} cm" },
            status = statusOf(sbOk, sbDelta, 3.0),
            delta = sbDelta,
            action = when {
                sbDelta == null -> "Deja la punta del sillín ${fmt(sb)} cm por detrás del pedalier y comprueba la plomada."
                sbOk == true -> "Está en su rango. Compruébalo con la plomada."
                else -> moveText(sbDelta, "Retrasa", "Adelanta", "el sillín")
            } + " Con la biela horizontal, una plomada desde el bulto de debajo de la rótula debe caer en el eje del pedal o justo detrás.",
            howToMeasure = "Cuelga una plomada de la punta del sillín y mide en horizontal hasta el centro del pedalier.",
            why = "Reparte la carga entre la rodilla y la cadera. La regla de la plomada es una referencia de partida, no una ley: no está validada como óptimo.",
            evidence = Evidence.PRACTICE,
            sources = listOf(Source.HOLLIDAY, Source.BINI_REVIEW),
        )

        // --- Inclinación
        recs += Recommendation(
            Component.SADDLE_TILT,
            target = "Nivelado (0°)",
            range = "0° a 3° con la punta hacia abajo",
            current = null,
            status = Status.UNKNOWN,
            delta = null,
            action = "Pon un nivel sobre el sillín y déjalo horizontal. Si hay presión delante o dolor lumbar, baja la punta de grado en grado. Nunca la punta hacia arriba.",
            howToMeasure = "Apoya una tabla recta a lo largo del sillín y el móvil encima con la app de nivel.",
            why = "La punta alta presiona la zona genital y bloquea la pelvis. Demasiado baja hace resbalar hacia delante y carga las manos.",
            evidence = Evidence.PRACTICE,
            sources = listOf(Source.LBP_REVIEW, Source.CYCLINGNEWS),
        )

        // --- Manillar: modelo del cuerpo sentado sobre el sillín
        val saddle = Point(-sh.target * cos(rad(SEAT_ANGLE)), sh.target * sin(rad(SEAT_ANGLE)))
        val hip = saddle + Point(-b.hipBehindSaddle, b.hipAboveSaddle)
        val mid = cockpit(b, hip, targets.trunk.target, targets.shoulder.target, targets.elbow.target, d, small)
        val low = cockpit(b, hip, (targets.trunk.min + targets.trunk.target) / 2, targets.shoulder.target, targets.elbow.target, d, small)
        val high = cockpit(b, hip, (targets.trunk.max + targets.trunk.target) / 2, targets.shoulder.target, targets.elbow.target, d, small)

        val noseFromBb = -sb
        val noseToBar = mid.bar.x - noseFromBb
        val reachMargin = 0.012 * rider.heightCm
        val reachDelta = bike.noseToBarCm?.let { noseToBar - it }
        val reachOk = bike.noseToBarCm?.let { abs(it - noseToBar) <= reachMargin }
        recs += Recommendation(
            Component.REACH,
            target = "${fmt(noseToBar)} cm",
            range = "${fmt(noseToBar - reachMargin)} a ${fmt(noseToBar + reachMargin)} cm",
            current = bike.noseToBarCm?.let { "${fmt(it)} cm" },
            status = statusOf(reachOk, reachDelta, 3.5),
            delta = reachDelta,
            action = when {
                reachDelta == null -> "Busca ${fmt(noseToBar)} cm entre la punta del sillín y el centro del manillar."
                reachOk == true -> "Está en su rango."
                reachDelta < 0 -> "Acerca el manillar ${fmt(-reachDelta)} cm con una potencia más corta. No lo compenses adelantando el sillín: eso cambia la rodilla."
                else -> "Aleja el manillar ${fmt(reachDelta)} cm con una potencia más larga."
            },
            howToMeasure = "En línea recta y horizontal, de la punta del sillín al centro del manillar, junto a la potencia.",
            why = "Demasiado lejos obliga a estirar los brazos y carga cuello, hombros y zona lumbar. Demasiado cerca encoge el pecho.",
            evidence = Evidence.MODERATE,
            sources = listOf(Source.HOLLIDAY, Source.WILLIAMS),
        )

        val drop = saddle.y - mid.bar.y
        val dropMax = saddle.y - low.bar.y
        val dropMin = saddle.y - high.bar.y
        val dropDelta = bike.dropCm?.let { drop - it }
        val dropOk = bike.dropCm?.let { it in (dropMin - 0.5)..(dropMax + 0.5) }
        recs += Recommendation(
            Component.BAR_HEIGHT,
            target = dropText(drop),
            range = "De ${dropText(dropMin).lowercase()} a ${dropText(dropMax).lowercase()}",
            current = bike.dropCm?.let { dropText(it) },
            status = statusOf(dropOk, dropDelta, 4.0),
            delta = dropDelta,
            action = when {
                dropDelta == null -> "Coloca el manillar así: ${dropText(drop).lowercase()} respecto al sillín."
                dropOk == true -> "Está en su rango."
                dropDelta < 0 -> "Sube el manillar ${fmt(-dropDelta)} cm: pon espaciadores bajo la potencia, dale la vuelta o usa una con más ángulo."
                else -> "Puedes bajar el manillar hasta ${fmt(dropDelta)} cm quitando espaciadores. No es urgente: solo si va cómodo y quiere ir más aerodinámico."
            },
            howToMeasure = "Mide la altura del suelo al sillín y del suelo al centro del manillar, y resta.",
            why = if (minor) {
                "En edad de crecimiento manda la comodidad y el control: primero una espalda larga y brazos sueltos, la aerodinámica ya llegará."
            } else {
                "Marca la inclinación del tronco. Muy bajo carga la zona lumbar, el cuello y las manos."
            },
            evidence = Evidence.MODERATE,
            sources = if (minor) listOf(Source.BRITISH_CYCLING, Source.WILLIAMS) else listOf(Source.HOLLIDAY, Source.WILLIAMS),
        )

        // --- Potencia y espaciadores a partir del cuadro
        var stem: StemPlan? = null
        if (bike.stackMm != null && bike.reachMm != null) {
            val f = stemFit(bike.stackMm, bike.reachMm, bike.headAngle, mid.bar, small)
            stem = StemPlan(roundStem(f), max(0.0, round(f.spacersMm.coerceAtMost(40.0) / 5) * 5))
            recs += stemRecommendation(f, stem, bike, warnings)
        }

        // --- Anchura del manillar
        val shoulders = rider.shoulderCm ?: (0.225 * rider.heightCm)
        val dropBar = d == Discipline.ROAD || d == Discipline.GRAVEL
        val widthTarget = when (d) {
            Discipline.ROAD -> shoulders
            Discipline.GRAVEL -> shoulders + 2
            Discipline.MTB -> 0.42 * rider.heightCm
            Discipline.URBAN -> 0.36 * rider.heightCm
        }
        // Las bicis infantiles de montaña traen de serie manillares más estrechos, y no es un problema.
        val widthMargin = if (dropBar) 2.0 else if (minor) 8.0 else 4.0
        // En crecimiento, y en montaña, un manillar algo más ancho es normal.
        val widthOver = if (!dropBar) 8.0 else if (minor) 4.0 else 2.5
        val widthDelta = bike.barWidthCm?.let { widthTarget - it }
        val widthOk = bike.barWidthCm?.let { it in (widthTarget - widthMargin)..(widthTarget + widthOver) }
        recs += Recommendation(
            Component.BAR_WIDTH,
            target = "${fmt(round(widthTarget))} cm",
            range = "${fmt(round(widthTarget - widthMargin))} a ${fmt(round(widthTarget + widthOver))} cm",
            current = bike.barWidthCm?.let { "${fmt(it)} cm" },
            status = estimated(statusOf(widthOk, widthDelta, if (dropBar) 6.0 else 12.0), Component.BAR_WIDTH in bike.stock),
            delta = widthDelta,
            action = when {
                widthDelta == null -> "Mide el manillar y compáralo con la anchura de los hombros."
                widthOk == true -> "Correcta para su cuerpo."
                widthDelta < 0 && !dropBar -> "Es ancho para su cuerpo. Un manillar recto se puede recortar por los dos lados si el fabricante lo permite."
                widthDelta < 0 -> "Es ancho para sus hombros. Busca uno de unos ${fmt(round(widthTarget))} cm."
                else -> "Es estrecho. Busca uno de unos ${fmt(round(widthTarget))} cm."
            },
            howToMeasure = if (dropBar) "De centro a centro, a la altura de las manetas." else "De punta a punta, por fuera de los puños.",
            why = "Un manillar muy ancho abre los brazos y carga los hombros; muy estrecho quita control.",
            evidence = Evidence.PRACTICE,
            sources = listOf(Source.CYCLINGNEWS),
        )

        recs += Recommendation(
            Component.LEVERS,
            target = "Al alcance de un dedo",
            range = null,
            current = null,
            status = Status.UNKNOWN,
            delta = null,
            action = "Con la mano en su sitio, la primera falange del índice debe rodear la maneta sin mover la muñeca. Acércala con el tornillo de alcance" +
                (if (small) "; las manos pequeñas casi siempre lo necesitan." else ".") +
                if (dropBar) "" else " Inclínalas para que la muñeca quede recta con el antebrazo.",
            howToMeasure = "Pídele que frene sentado en la bici y mira la muñeca de lado.",
            why = "Es seguridad: si no llega bien al freno, frena tarde. También evita dolor de manos y muñecas.",
            evidence = Evidence.PRACTICE,
            sources = emptyList(),
        )

        recs += Recommendation(
            Component.CLEATS,
            target = if (bike.clipless) "Eje bajo la zona ancha del pie" else "Pie centrado en el pedal",
            range = null,
            current = null,
            status = Status.UNKNOWN,
            delta = null,
            action = if (bike.clipless) {
                "Coloca la cala con el eje del pedal entre las cabezas del primer y el quinto metatarsiano. Deja el giro como cae el pie al sentarse en una mesa y usa calas con holgura."
            } else {
                "La parte más ancha del pie va sobre el eje del pedal, con la punta mirando donde mira de forma natural. Mejor zapatilla de suela firme."
            } + if (minor) " Revisa el número de zapatilla cada vez que midas: el pie crece antes que el resto." else "",
            howToMeasure = "Toca el hueso saliente de la base del dedo gordo y el del meñique, y márcalos en la zapatilla.",
            why = "Un pie girado a la fuerza retuerce la rodilla miles de veces en cada salida.",
            evidence = Evidence.PRACTICE,
            sources = listOf(Source.KIDS_RACING),
        )

        if (minor) {
            warnings += "Está creciendo: vuelve a medirle cada 3 meses y siempre que haya dado un estirón."
        }
        if (age < 6) {
            warnings += "Con menos de 6 años lo importante es jugar, llegar al suelo con los pies y frenar bien. Usa estos números solo como orientación."
        }
        val order = Component.entries
        val sorted = recs.sortedBy { order.indexOf(it.component) }
        val geometry = buildGeometry(b, sh.target, crank / 10, saddle, hip, mid)
        return FitResult(sorted, targets, geometry, warnings, stem)
    }

    private fun frameRecommendation(rider: Rider, frame: BikeSize, v: SizeVerdict, minor: Boolean, warnings: MutableList<String>): Recommendation {
        val big = v.match == SizeMatch.BIG
        val small = v.match == SizeMatch.SMALL
        val nearTop = minor && !big && !small && frame.heightMax != null && frame.heightMax - rider.heightCm <= 3
        if (nearTop) warnings += "Está cerca del tope de esta talla (${fmt(frame.heightMax!!)} cm). Cuando dé otro estirón tocará cambiar de bici."
        val off = when {
            big -> (frame.heightMin?.minus(rider.heightCm)) ?: frame.inseamMin?.minus(rider.inseamCm)
            small -> frame.heightMax?.let { rider.heightCm - it }
            else -> null
        }
        return Recommendation(
            Component.FRAME,
            target = when { big -> "Le queda grande"; small -> "Se le queda pequeña"; else -> "Es de su talla" },
            range = frame.heightText?.let { "Ciclistas de ${it.replaceFirstChar(Char::lowercase)}" },
            current = if (frame.name.startsWith("Ú")) "Talla única" else "Talla ${frame.name}",
            status = when { !big && !small -> Status.OK; off != null && off in 0.0..2.0 -> Status.WATCH; else -> Status.ADJUST },
            delta = when { big -> -1.0; small -> 1.0; else -> null },
            action = v.why + when {
                big -> " Mejor una más pequeña: con una bici grande se llega peor a los frenos y al suelo."
                small -> " Mejor una más grande."
                nearTop -> " Le queda poco: vigílalo en cada medida."
                else -> ""
            },
            howToMeasure = "La talla viene en una pegatina del cuadro, casi siempre en el tubo del sillín.",
            why = "Es la base de todo: sillín, potencia y espaciadores solo corrigen unos centímetros.",
            evidence = Evidence.PRACTICE,
            sources = listOf(Source.BRITISH_CYCLING),
        )
    }

    private fun roundStem(f: StemFit) = round(f.lengthMm.coerceIn(f.minLengthMm, StemFit.MAX_LENGTH) / 10) * 10

    private fun stemRecommendation(f: StemFit, plan: StemPlan, bike: Bike, warnings: MutableList<String>): Recommendation {
        val ok = !f.frameTooLong && !f.frameTooShort && !f.headTooLow
        if (f.frameTooLong) warnings += "Este cuadro le queda largo: ni con una potencia muy corta llegaría cómodo al manillar. Convendría una talla menos."
        if (f.frameTooShort) warnings += "Este cuadro se le ha quedado corto: haría falta una potencia demasiado larga. Convendría una talla más."
        val target = plan.lengthMm
        val spacers = plan.spacersMm
        // En montaña y paseo las potencias cortas son normales: solo importa si es larga.
        val dropBar = bike.discipline == Discipline.ROAD || bike.discipline == Discipline.GRAVEL
        val delta = bike.stemMm?.let { target - it }?.let { if (it > 0 && !dropBar) 0.0 else it }
        val shown = if (delta == 0.0) bike.stemMm else target
        val change = delta != null && abs(delta) > 10
        return Recommendation(
            Component.STEM,
            target = "Potencia de ${fmt(shown)} mm y ${fmt(spacers)} mm de espaciadores",
            range = "${fmt(shown - 10)} a ${fmt(shown + 10)} mm",
            current = bike.stemMm?.let { "${fmt(it)} mm" },
            status = when {
                delta != null && abs(delta) > 20 -> estimated(Status.ADJUST, Component.STEM in bike.stock)
                !ok || change -> Status.WATCH
                else -> Status.OK
            },
            delta = delta,
            action = when {
                f.frameTooLong -> "Es la más corta razonable, y aun así el manillar queda algo lejos con este cuadro."
                f.frameTooShort -> "Es la más larga razonable, y aun así el manillar queda algo cerca con este cuadro."
                change && delta < 0 -> "La que lleva es larga: cámbiala por una de unos ${fmt(target)} mm para acercar el manillar."
                change -> "La que lleva es corta: una de unos ${fmt(target)} mm le dará más sitio."
                f.headTooLow -> "La dirección queda baja: usa una potencia con ángulo hacia arriba o un manillar con elevación."
                f.headTooHigh -> "La dirección queda alta para la posición calculada: quita todos los espaciadores. Ir algo más erguido no hace daño."
                delta != null -> "La que lleva le vale."
                else -> "Es una estimación con potencia de -6°. Comprueba siempre las dos medidas del manillar."
            },
            howToMeasure = "Del centro de la dirección al centro del manillar. Suele venir escrito en la propia potencia.",
            why = "Traduce la posición del manillar a piezas concretas, con el stack y el reach de su cuadro.",
            evidence = Evidence.PRACTICE,
            sources = emptyList(),
        )
    }

    private fun buildGeometry(b: Body, sh: Double, crank: Double, saddle: Point, hip: Point, c: Cockpit): FitGeometry {
        // Pedal abajo del todo; el tobillo queda por detrás y por encima del eje del pedal.
        val pedal = Point(0.0, -crank)
        val foot = b.shank * 0.28
        var ankle = pedal + Point(-foot, foot * 0.75)
        val maxLeg = (b.thigh + b.shank) * 0.985
        val dist = (ankle - hip).length()
        if (dist > maxLeg) ankle = hip + (ankle - hip) * (maxLeg / dist)
        val dd = (ankle - hip).length()
        val cosHip = ((b.thigh * b.thigh + dd * dd - b.shank * b.shank) / (2 * b.thigh * dd)).coerceIn(-1.0, 1.0)
        val dir = kotlin.math.atan2(ankle.y - hip.y, ankle.x - hip.x) + kotlin.math.acos(cosHip)
        val knee = hip + Point(b.thigh * cos(dir), b.thigh * sin(dir))
        val trunkDir = kotlin.math.atan2(c.shoulder.y - hip.y, c.shoulder.x - hip.x)
        val headDir = min(trunkDir + rad(12.0), rad(80.0))
        val head = c.shoulder + Point(b.trunk * 0.46 * cos(headDir), b.trunk * 0.46 * sin(headDir))
        return FitGeometry(sh, crank, saddle, c.bar, c.hand, hip, c.shoulder, c.elbow, knee, ankle, pedal, head)
    }

    /** Un valor de serie que nadie ha medido en la bici avisa, pero no manda cambiar. */
    private fun estimated(s: Status, stock: Boolean) = if (stock && s == Status.ADJUST) Status.WATCH else s

    private fun statusOf(ok: Boolean?, delta: Double?, big: Double): Status = when {
        ok == null || delta == null -> Status.UNKNOWN
        ok -> Status.OK
        abs(delta) >= big -> Status.ADJUST
        else -> Status.WATCH
    }

    private fun moveText(delta: Double, plus: String, minus: String, what: String) =
        "${if (delta > 0) plus else minus} $what ${fmt(abs(delta))} cm."

    private fun stepText(delta: Double): String =
        if (abs(delta) > 1.0) " Hazlo en pasos de 5 mm, con una o dos salidas entre cada uno." else ""

    private fun dropText(drop: Double): String {
        val r = round(drop * 2) / 2
        return when {
            r == 0.0 -> "A la altura del sillín"
            r > 0 -> "${fmt(r)} cm por debajo"
            else -> "${fmt(-r)} cm por encima"
        }
    }
}

/** Número en formato español, con un decimal como máximo. */
fun fmt(v: Double): String {
    val r = round(v * 10) / 10
    val s = if (r == round(r)) r.toLong().toString() else r.toString()
    return s.replace('.', ',')
}
