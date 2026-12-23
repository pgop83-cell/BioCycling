package com.biocycling.core

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Punto del cuerpo en píxeles de la imagen, con y hacia abajo. */
data class Landmark(val x: Double, val y: Double, val visibility: Double) {
    val point get() = Point(x, y)
}

/** Los 33 puntos que devuelve MediaPipe Pose para un fotograma. */
data class PoseFrame(val timeMs: Long, val landmarks: List<Landmark>)

enum class Joint(val left: Int, val right: Int, val label: String) {
    SHOULDER(11, 12, "Hombro"),
    ELBOW(13, 14, "Codo"),
    WRIST(15, 16, "Muñeca"),
    HIP(23, 24, "Cadera"),
    KNEE(25, 26, "Rodilla"),
    ANKLE(27, 28, "Tobillo"),
    HEEL(29, 30, "Talón"),
    TOE(31, 32, "Punta del pie"),
    ;

    fun index(leftSide: Boolean) = if (leftSide) left else right
}

@Serializable
enum class Metric(val label: String, val unit: String, val explain: String) {
    KNEE_BDC("Rodilla con el pedal abajo", "°", "Flexión de la rodilla en el punto más bajo. 0° sería la pierna recta."),
    KNEE_TDC("Rodilla con el pedal arriba", "°", "Flexión máxima de la rodilla en cada pedalada."),
    HIP_TDC("Cadera con el pedal arriba", "°", "Ángulo entre tronco y muslo cuando la cadera está más cerrada."),
    TRUNK("Inclinación del tronco", "°", "Ángulo de la espalda sobre la horizontal. Más bajo es más tumbado."),
    SHOULDER("Hombro", "°", "Ángulo entre el tronco y el brazo."),
    ELBOW("Flexión del codo", "°", "0° sería el brazo completamente estirado."),
    HIP_BOUNCE("Balanceo de la cadera", "%", "Cuánto sube y baja la cadera, en porcentaje de la pierna."),
    KNEE_FORWARD("Rodilla sobre el pedal", "cm", "Con la biela horizontal. Positivo: rodilla por delante del eje."),
    CADENCE("Cadencia", "rpm", "Vueltas de pedal por minuto durante la grabación."),
}

data class Measurement(
    val metric: Metric,
    val value: Double,
    val range: AngleRange?,
    val status: Status,
    /** Margen de error esperable de la medida. */
    val margin: Double,
)

data class Correction(
    val title: String,
    val detail: String,
    val component: Component?,
    val status: Status,
)

enum class KeyMoment(val label: String) {
    BOTTOM("Pedal abajo"),
    TOP("Pedal arriba"),
    FORWARD("Biela horizontal"),
}

/** Fotograma representativo que el usuario puede revisar y corregir a mano. */
data class KeyFrame(val moment: KeyMoment, val frameIndex: Int, val timeMs: Long, val joints: Map<Joint, Point>)

data class Quality(
    val usableFrames: Int,
    val totalFrames: Int,
    val cycles: Int,
    val problems: List<String>,
) {
    val reliable: Boolean get() = problems.isEmpty()
}

data class PoseReport(
    val measurements: List<Measurement>,
    val corrections: List<Correction>,
    val keyFrames: List<KeyFrame>,
    val quality: Quality,
    val leftSide: Boolean,
    val facing: Int,
) {
    operator fun get(m: Metric): Measurement? = measurements.firstOrNull { it.metric == m }
}

/**
 * Convierte los puntos del cuerpo detectados en ángulos de ciclismo y en correcciones.
 *
 * Los rangos dinámicos son los publicados para pedaleo real. El margen de error por ángulo viene
 * de la validación de este mismo modelo con marcadores reflectantes en ciclistas (3-6° en rodilla
 * y cadera). El tobillo no se informa: en ese estudio la correlación fue de solo 0,25.
 */
class PoseAnalyzer(
    private val rider: Rider,
    private val bike: Bike?,
    private val targets: PostureTargets,
    private val currentYear: Int,
) {
    private companion object {
        const val MIN_VISIBILITY = 0.5
        const val JOINT_MARGIN = 5.0
        const val WATCH_BAND = 3.0
    }

    private class Sample(val source: Int, val timeMs: Long, val joints: Map<Joint, Point>)

    fun analyze(frames: List<PoseFrame>, rollDeg: Double = 0.0, isStatic: Boolean = false): PoseReport {
        val valid = frames.withIndex().filter { it.value.landmarks.size >= 33 }
        if (valid.isEmpty()) return empty(frames.size, "No se ha detectado a ninguna persona.")

        val left = isLeftNearest(valid.map { it.value })
        val legs = listOf(Joint.HIP, Joint.KNEE, Joint.ANKLE)
        val usable = valid.filter { (_, f) ->
            legs.all { f.landmarks[it.index(left)].visibility >= MIN_VISIBILITY }
        }
        if (usable.isEmpty()) return empty(frames.size, "No se ven bien la cadera, la rodilla y el tobillo a la vez.")

        val raw = usable.map { (i, f) ->
            Sample(i, f.timeMs, Joint.entries.associateWith { f.landmarks[it.index(left)].point.rotate(-rollDeg) })
        }
        val samples = if (isStatic || raw.size < 5) raw else smooth(raw)
        val facing = facing(samples)
        val leg = samples.map { legLength(it) }.median()
        val armsVisible = usable.map { (_, f) ->
            listOf(Joint.SHOULDER, Joint.ELBOW, Joint.WRIST).minOf { f.landmarks[it.index(left)].visibility }
        }.median() >= MIN_VISIBILITY

        val problems = mutableListOf<String>()
        if (usable.size < frames.size * 0.75) problems += "El cuerpo se pierde en parte de la grabación. Aléjate un poco y mejora la luz."
        if (!isSideView(usable.map { it.value })) problems += "La cámara no está de lado. Ponla perpendicular a la bici, a la altura de la cadera."

        val lengths = samples.map { legLength(it) }
        if (!isStatic && (lengths.percentile(0.9) - lengths.percentile(0.1)) > 0.35 * leg) {
            problems += "Los puntos saltan de sitio. Que no haya nadie más ni objetos delante de la bici."
        }

        if (isStatic && !pedalDown(usable.first().value, left, samples.first(), leg)) {
            problems += "En la foto el pedal no está abajo del todo. Pon ese pie en el punto más bajo y repite."
        }

        return if (isStatic) {
            staticReport(samples, facing, armsVisible, frames.size, left, problems)
        } else {
            dynamicReport(raw, samples, facing, leg, armsVisible, frames.size, left, problems)
        }
    }

    // --- Análisis de vídeo

    private fun dynamicReport(
        raw: List<Sample>, s: List<Sample>, facing: Int, leg: Double, arms: Boolean, total: Int, left: Boolean, problems: MutableList<String>,
    ): PoseReport {
        val pedalY = s.map { pedalPoint(it).y }
        val pedalX = s.map { pedalPoint(it).x * facing }
        val amplitude = pedalY.percentile(0.95) - pedalY.percentile(0.05)
        val extremes = if (amplitude > 0.2 * leg) turningPoints(pedalY, amplitude * 0.4) else emptyList()
        val bottoms = extremes.filter { it.second }.map { it.first }
        val tops = extremes.filter { !it.second }.map { it.first }
        val cycles = maxOf(0, bottoms.size - 1)

        if (cycles < 5) {
            problems += if (amplitude <= 0.2 * leg) {
                "No se aprecia pedaleo. Graba pedaleando en un rodillo o usa el modo foto."
            } else {
                "Solo se ven $cycles pedaladas completas. Graba al menos 10 segundos pedaleando."
            }
        }

        val m = mutableListOf<Measurement>()
        val keys = mutableListOf<KeyFrame>()
        if (cycles >= 2) {
            val knees = raw.map { kneeFlexion(it) }
            val kneeB = bottoms.map { fitted(knees, it) }
            val kneeBottom = kneeB.median()
            m += measure(Metric.KNEE_BDC, kneeBottom, targets.kneeBdc)
            keys += key(KeyMoment.BOTTOM, s, bottoms.minBy { abs(kneeFlexion(s[it]) - kneeBottom) })

            if (tops.isNotEmpty()) {
                // La flexión máxima cae cerca del punto más alto: se busca en su entorno.
                val kneeT = tops.map { t -> around(t, s.size, 2).maxOf { fitted(knees, it) } }.median()
                m += measure(Metric.KNEE_TDC, kneeT, AngleRange(0.0, 108.0, 115.0))
                if (arms) {
                    val hips = raw.map { hipAngle(it) }
                    val hipT = tops.map { t -> around(t, s.size, 2).minOf { fitted(hips, it) } }.median()
                    m += measure(Metric.HIP_TDC, hipT, AngleRange(55.0, 72.0, 180.0))
                }
                keys += key(KeyMoment.TOP, s, tops.minBy { abs(kneeFlexion(s[it]) - kneeT) })
            }

            val forward = tops.mapNotNull { t ->
                val b = bottoms.firstOrNull { it > t } ?: return@mapNotNull null
                (t..b).maxByOrNull { pedalX[it] }
            }
            val cm = cmPerPixel(leg)
            if (forward.isNotEmpty()) {
                val offs = forward.map { i -> (s[i].joints.getValue(Joint.KNEE).x * facing - pedalX[i]) * cm }
                val off = offs.median()
                // El punto del modelo es el centro de la rodilla, unos 3 cm por detrás de la tibia.
                m += Measurement(Metric.KNEE_FORWARD, off, AngleRange(-7.0, -3.0, 2.0), classify(off, AngleRange(-7.0, -3.0, 2.0), 2.0), 3.0)
                keys += key(KeyMoment.FORWARD, s, forward.minBy { i -> abs((s[i].joints.getValue(Joint.KNEE).x * facing - pedalX[i]) * cm - off) })
            }

            val hipY = s.map { it.joints.getValue(Joint.HIP).y }
            val perCycle = bottoms.zipWithNext { a, b -> hipY.subList(a, b + 1).let { it.max() - it.min() } }
            val bounce = perCycle.median() / leg * 100
            m += Measurement(Metric.HIP_BOUNCE, bounce, AngleRange(0.0, 2.5, 6.0), classify(bounce, AngleRange(0.0, 2.5, 6.0), 2.0), 2.0)

            val span = (s[bottoms.last()].timeMs - s[bottoms.first()].timeMs) / 60000.0
            if (span > 0) {
                val rpm = cycles / span
                val range = AngleRange(60.0, 80.0, 110.0)
                m += Measurement(Metric.CADENCE, rpm, range, if (rpm < 60) Status.WATCH else Status.OK, 2.0)
            }
        }
        m += upperBody(s, facing, arms)
        return finish(m, keys, problems, s.size, total, cycles, left, facing, isStatic = false)
    }

    // --- Análisis de foto, parado con el pedal abajo

    private fun staticReport(
        s: List<Sample>, facing: Int, arms: Boolean, total: Int, left: Boolean, problems: MutableList<String>,
    ): PoseReport {
        val m = mutableListOf<Measurement>()
        m += measure(Metric.KNEE_BDC, s.map { kneeFlexion(it) }.median(), targets.kneeBdcStatic)
        m += upperBody(s, facing, arms)
        return finish(m, listOf(key(KeyMoment.BOTTOM, s, s.size / 2)), problems, s.size, total, 0, left, facing, isStatic = true)
    }

    /** Con la biela abajo, el pie cercano queda más bajo que el otro y la rodilla casi estirada. */
    private fun pedalDown(f: PoseFrame, left: Boolean, s: Sample, leg: Double): Boolean {
        if (kneeFlexion(s) > 65) return false
        val other = f.landmarks[Joint.ANKLE.index(!left)]
        if (other.visibility < MIN_VISIBILITY) return true
        return f.landmarks[Joint.ANKLE.index(left)].y - other.y > 0.15 * leg
    }

    private fun upperBody(s: List<Sample>, facing: Int, arms: Boolean): List<Measurement> {
        if (!arms) return emptyList()
        val trunk = s.map { Geometry.trunkAngle(it.joints.getValue(Joint.HIP), it.joints.getValue(Joint.SHOULDER), facing) }.median()
        return listOf(
            measure(Metric.TRUNK, trunk, targets.trunk),
            measure(Metric.SHOULDER, s.map { shoulderAngle(it) }.median(), targets.shoulder),
            measure(Metric.ELBOW, s.map { elbowFlexion(it) }.median(), targets.elbow),
        )
    }

    private fun finish(
        m: List<Measurement>, keys: List<KeyFrame>, problems: List<String>, usable: Int, total: Int, cycles: Int,
        left: Boolean, facing: Int, isStatic: Boolean,
    ): PoseReport {
        val ordered = m.sortedBy { it.metric.ordinal }
        return PoseReport(ordered, advice(ordered, problems.isEmpty(), isStatic), keys, Quality(usable, total, cycles, problems), left, facing)
    }

    /**
     * Rehace el informe después de mover puntos a mano en un fotograma clave. La diferencia que
     * introduce la corrección en ese fotograma se aplica al valor de toda la grabación.
     */
    fun applyManual(report: PoseReport, edited: KeyFrame, isStatic: Boolean = false): PoseReport {
        val before = report.keyFrames.first { it.moment == edited.moment }
        val a = Sample(0, 0, before.joints)
        val b = Sample(0, 0, edited.joints)
        fun shift(f: (Sample) -> Double) = f(b) - f(a)
        val cm = cmPerPixel(legLength(b))
        val updated = report.measurements.map { x ->
            val d = when (x.metric) {
                Metric.KNEE_BDC -> if (edited.moment == KeyMoment.BOTTOM) shift(::kneeFlexion) else 0.0
                Metric.KNEE_TDC -> if (edited.moment == KeyMoment.TOP) shift(::kneeFlexion) else 0.0
                Metric.HIP_TDC -> if (edited.moment == KeyMoment.TOP) shift(::hipAngle) else 0.0
                // El tronco y los brazos casi no cambian durante la pedalada: manda el pedal abajo.
                Metric.TRUNK -> if (edited.moment == KeyMoment.BOTTOM) {
                    shift { Geometry.trunkAngle(it.joints.getValue(Joint.HIP), it.joints.getValue(Joint.SHOULDER), report.facing) }
                } else 0.0
                Metric.SHOULDER -> if (edited.moment == KeyMoment.BOTTOM) shift(::shoulderAngle) else 0.0
                Metric.ELBOW -> if (edited.moment == KeyMoment.BOTTOM) shift(::elbowFlexion) else 0.0
                Metric.KNEE_FORWARD -> if (edited.moment == KeyMoment.FORWARD) {
                    shift { (it.joints.getValue(Joint.KNEE).x - pedalPoint(it).x) * report.facing * cm }
                } else 0.0
                Metric.HIP_BOUNCE, Metric.CADENCE -> 0.0
            }
            if (d == 0.0) {
                x
            } else {
                val v = x.value + d
                x.copy(value = v, status = x.range?.let { classify(v, it, if (x.metric == Metric.KNEE_FORWARD) 2.0 else WATCH_BAND) } ?: x.status)
            }
        }
        val keys = report.keyFrames.map { if (it.moment == edited.moment) edited else it }
        return report.copy(measurements = updated, corrections = advice(updated, report.quality.reliable, isStatic), keyFrames = keys)
    }

    // --- Correcciones

    /** Con una grabación mala no se propone mover nada: un consejo equivocado puede hacer daño. */
    private fun advice(m: List<Measurement>, reliable: Boolean, isStatic: Boolean): List<Correction> = when {
        m.isEmpty() -> emptyList()
        reliable -> corrections(m, isStatic)
        else -> listOf(
            Correction("Repite la grabación", "Los números de abajo no son de fiar. No muevas nada de la bici hasta tener una grabación buena.", null, Status.WATCH),
        )
    }

    private fun corrections(m: List<Measurement>, isStatic: Boolean): List<Correction> {
        val by = m.associateBy { it.metric }
        val out = mutableListOf<Correction>()
        val young = rider.age(currentYear) < 18
        val knee = by[Metric.KNEE_BDC]
        val bounce = by[Metric.HIP_BOUNCE]
        var saddleMoves = false

        if (knee != null && knee.status != Status.OK && knee.range != null) {
            val low = knee.value < knee.range.min
            // Se apunta al borde más cercano del centro del rango y se avanza por pasos.
            val total = FitEngine.saddleChangeForKnee(rider, knee.value, knee.range.target)
            val step = if (abs(total) > 0.7) 0.5 else round05(abs(total))
            saddleMoves = true
            if (knee.status == Status.WATCH) {
                out += Correction(
                    "Sillín en el límite: algo ${if (low) "alto" else "bajo"}",
                    "La rodilla queda en ${fmt0(knee.value)}°, a menos de ${WATCH_BAND.toInt()}° del rango (${fmt0(knee.range.min)}-${fmt0(knee.range.max)}°). " +
                        "Esa diferencia cabe en el error de la cámara: revisa los puntos o repite la grabación antes de tocar nada.",
                    Component.SADDLE_HEIGHT, Status.WATCH,
                )
            } else {
                out += Correction(
                    if (low) "Baja el sillín ${fmt(step)} cm" else "Sube el sillín ${fmt(step)} cm",
                    (if (low) {
                        "La pierna se estira demasiado (${fmt0(knee.value)}°). Eso tira de la parte de atrás de la rodilla y hace bailar la cadera."
                    } else {
                        "La rodilla va muy doblada abajo del todo (${fmt0(knee.value)}°). Eso aumenta la presión en la rótula."
                    }) + " El cambio total estimado es de unos ${fmt(abs(total))} cm: hazlo de 5 en 5 mm y vuelve a grabar después de cada paso.",
                    Component.SADDLE_HEIGHT, Status.ADJUST,
                )
            }
        }

        if (bounce != null && bounce.status != Status.OK) {
            out += if (knee != null && knee.value <= knee.range!!.target) {
                saddleMoves = true
                Correction(
                    "La cadera se balancea",
                    "Sube y baja en cada pedalada. Junto con una pierna tan estirada, apunta a un sillín alto: bájalo 5 mm y repite.",
                    Component.SADDLE_HEIGHT, bounce.status,
                )
            } else {
                Correction(
                    "La cadera se mueve mucho",
                    "El sillín no parece alto, así que suele ser un desarrollo muy duro o cansancio. Pon una marcha más ligera y busca una pedalada redonda.",
                    null, bounce.status,
                )
            }
        }

        by[Metric.KNEE_TDC]?.takeIf { it.status != Status.OK }?.let {
            val longCrank = bike?.crankMm?.let { c -> c > FitEngine.crankTargetMm(rider.inseamCm) + 7.5 } == true
            out += Correction(
                "La rodilla se dobla mucho arriba",
                "Llega a ${fmt0(it.value)}°. " + when {
                    longCrank -> "Las bielas son largas para su pierna: unas más cortas lo arreglan mejor que mover el sillín."
                    knee != null && knee.value > knee.range!!.target -> "Se corrige al subir el sillín. Si sigue igual, mira la longitud de las bielas."
                    else -> "Con el sillín ya en su sitio, lo más probable es que las bielas sean largas."
                },
                if (longCrank) Component.CRANK else Component.SADDLE_HEIGHT, it.status,
            )
        }

        by[Metric.HIP_TDC]?.takeIf { it.status != Status.OK }?.let {
            out += Correction(
                "La cadera va muy cerrada",
                "El muslo se acerca demasiado al tronco (${fmt0(it.value)}°). Sube el manillar o usa bielas más cortas.",
                Component.BAR_HEIGHT, it.status,
            )
        }

        val trunk = by[Metric.TRUNK]
        val shoulder = by[Metric.SHOULDER]
        val elbow = by[Metric.ELBOW]
        val trunkLow = trunk?.range != null && trunk.status != Status.OK && trunk.value < trunk.range.min
        val stretched = shoulder?.range != null && shoulder.status != Status.OK && shoulder.value > shoulder.range.max
        val locked = elbow?.range != null && elbow.status != Status.OK && elbow.value < elbow.range.min

        if (stretched || (trunkLow && locked)) {
            out += Correction(
                "El manillar queda lejos",
                "Va estirado: ${if (shoulder != null) "hombro a ${fmt0(shoulder.value)}°" else ""}${if (locked) " y codos bloqueados" else ""}. " +
                    "Prueba una potencia 1 cm más corta. Esto descansa cuello, hombros y zona lumbar.",
                Component.REACH, maxStatus(shoulder?.takeIf { stretched }?.status, trunk?.takeIf { trunkLow }?.status),
            )
        } else {
            if (trunkLow) {
                out += Correction(
                    "La espalda va muy tumbada",
                    "Está a ${fmt0(trunk.value)}° y para su edad y nivel conviene al menos ${fmt0(trunk.range.min)}°. Sube el manillar 1 cm con un espaciador.",
                    Component.BAR_HEIGHT, trunk.status,
                )
            }
            if (locked) {
                out += Correction(
                    "Suelta los codos",
                    "Lleva los brazos casi rectos (${fmt0(elbow.value)}°) y cada bache pasa a los hombros y al cuello. Pídele que los doble un poco, como si tocara el piano.",
                    null, elbow.status,
                )
            }
        }
        if (trunk?.range != null && trunk.status != Status.OK && trunk.value > trunk.range.max) {
            out += Correction(
                "Va bastante erguido",
                "El tronco está a ${fmt0(trunk.value)}°. No es lesivo, pero carga más peso en el sillín. " +
                    if (young) "Si va cómodo, no lo cambies." else "Si nota presión en el sillín, baja el manillar 1 cm.",
                Component.BAR_HEIGHT, Status.WATCH,
            )
        }
        if (shoulder?.range != null && shoulder.status != Status.OK && shoulder.value < shoulder.range.min) {
            out += Correction(
                "El manillar queda cerca",
                "Los brazos van recogidos (hombro a ${fmt0(shoulder.value)}°). ${if (young) "Si ha crecido, puede que la bici se le esté quedando pequeña." else "Prueba una potencia 1 cm más larga."}",
                Component.REACH, shoulder.status,
            )
        } else if (elbow?.range != null && elbow.status != Status.OK && elbow.value > elbow.range.max) {
            out += Correction(
                "Codos muy doblados",
                "Están a ${fmt0(elbow.value)}°. Si no es una postura buscada, el manillar puede quedar cerca o demasiado bajo.",
                Component.REACH, Status.WATCH,
            )
        }

        by[Metric.KNEE_FORWARD]?.takeIf { it.status != Status.OK }?.let {
            val ahead = it.value > 0
            out += Correction(
                if (ahead) "La rodilla se adelanta al pedal" else "La rodilla queda muy atrás",
                "La cámara lo mide con poca precisión, así que confírmalo con la plomada. " +
                    if (ahead) "Si se confirma, retrasa el sillín 5 mm." else "Si se confirma, adelanta el sillín 5 mm.",
                Component.SETBACK, Status.WATCH,
            )
        }

        by[Metric.CADENCE]?.takeIf { it.status != Status.OK }?.let {
            out += Correction(
                "Pedalea más ligero",
                "Va a ${fmt0(it.value)} rpm. Una marcha más suave, por encima de 70 rpm, reduce la fuerza en cada pedalada${if (young) ", y eso importa más mientras crece" else ""}.",
                null, Status.WATCH,
            )
        }

        if (saddleMoves && out.any { it.component == Component.REACH || it.component == Component.BAR_HEIGHT }) {
            out += Correction(
                "Primero el sillín",
                "Al mover el sillín cambian también el tronco y los brazos. Ajústalo, vuelve a grabar y después decide sobre el manillar.",
                Component.SADDLE_HEIGHT, Status.WATCH,
            )
        }
        if (out.isEmpty() && m.isNotEmpty()) {
            out += Correction(
                "Buena posición",
                if (isStatic) "La foto no muestra nada que corregir. Confírmalo con un vídeo pedaleando." else "Todos los ángulos están en su rango. Si va sin molestias, no toques nada.",
                null, Status.OK,
            )
        }
        return out.sortedBy { if (it.title == "Primero el sillín") -1 else if (it.status == Status.ADJUST) 0 else 1 }
    }

    // --- Medidas de un fotograma

    private fun kneeFlexion(s: Sample) = 180 - Geometry.angle(s.joints.getValue(Joint.HIP), s.joints.getValue(Joint.KNEE), s.joints.getValue(Joint.ANKLE))
    private fun hipAngle(s: Sample) = Geometry.angle(s.joints.getValue(Joint.SHOULDER), s.joints.getValue(Joint.HIP), s.joints.getValue(Joint.KNEE))
    private fun shoulderAngle(s: Sample) = Geometry.angle(s.joints.getValue(Joint.HIP), s.joints.getValue(Joint.SHOULDER), s.joints.getValue(Joint.WRIST))
    private fun elbowFlexion(s: Sample) = 180 - Geometry.angle(s.joints.getValue(Joint.SHOULDER), s.joints.getValue(Joint.ELBOW), s.joints.getValue(Joint.WRIST))
    private fun legLength(s: Sample) =
        (s.joints.getValue(Joint.HIP) - s.joints.getValue(Joint.KNEE)).length() + (s.joints.getValue(Joint.KNEE) - s.joints.getValue(Joint.ANKLE)).length()

    /** Eje del pedal estimado: bajo la zona ancha del pie. */
    private fun pedalPoint(s: Sample): Point {
        val heel = s.joints.getValue(Joint.HEEL)
        return heel + (s.joints.getValue(Joint.TOE) - heel) * 0.75
    }

    private fun cmPerPixel(legPx: Double): Double {
        val b = FitEngine.Body(rider)
        return if (legPx > 0) (b.thigh + b.shank) / legPx else 0.0
    }

    // --- Señal

    /** Mediana de 3 y media móvil de 3, igual que en el estudio de validación del modelo. */
    private fun smooth(s: List<Sample>): List<Sample> {
        fun window(i: Int, list: List<Map<Joint, Point>>) = around(i, list.size, 1).map { list[it] }
        val raw = s.map { it.joints }
        val med = raw.indices.map { i ->
            val w = window(i, raw)
            Joint.entries.associateWith { j -> Point(w.map { it.getValue(j).x }.median(), w.map { it.getValue(j).y }.median()) }
        }
        return s.mapIndexed { i, x ->
            val w = window(i, med)
            Sample(x.source, x.timeMs, Joint.entries.associateWith { j -> Point(w.map { it.getValue(j).x }.average(), w.map { it.getValue(j).y }.average()) })
        }
    }

    /**
     * Valor suavizado con una parábola sobre 7 muestras (Savitzky-Golay). Una media normal
     * recortaría justo los extremos de la pedalada, que es donde se mide.
     */
    private fun fitted(v: List<Double>, i: Int): Double {
        if (i < 3 || i > v.size - 4) return around(i, v.size, 1).map { v[it] }.median()
        val w = doubleArrayOf(-2.0, 3.0, 6.0, 7.0, 6.0, 3.0, -2.0)
        return w.indices.sumOf { w[it] * v[i - 3 + it] } / 21
    }

    private fun around(i: Int, size: Int, r: Int) = maxOf(0, i - r)..minOf(size - 1, i + r)

    /** Extremos alternos de la señal que superan la prominencia. El segundo valor es true en los máximos. */
    private fun turningPoints(v: List<Double>, prominence: Double): List<Pair<Int, Boolean>> {
        val out = mutableListOf<Pair<Int, Boolean>>()
        var hi = 0
        var lo = 0
        var lookingMax: Boolean? = null
        for (i in v.indices) {
            if (v[i] > v[hi]) hi = i
            if (v[i] < v[lo]) lo = i
            if (lookingMax != false && v[hi] - v[i] > prominence) {
                // El primer extremo puede ser el borde de la grabación: solo vale si no está en él.
                if (hi > 0) out += hi to true
                lookingMax = false
                lo = i
                hi = i
            } else if (lookingMax != true && v[i] - v[lo] > prominence) {
                if (lo > 0) out += lo to false
                lookingMax = true
                hi = i
                lo = i
            }
        }
        return out
    }

    private fun isLeftNearest(f: List<PoseFrame>): Boolean {
        fun vis(left: Boolean) = f.sumOf { fr -> Joint.entries.sumOf { fr.landmarks[it.index(left)].visibility } }
        return vis(true) >= vis(false)
    }

    private fun facing(s: List<Sample>): Int {
        val foot = s.map { it.joints.getValue(Joint.TOE).x - it.joints.getValue(Joint.HEEL).x }.median()
        val body = s.map { it.joints.getValue(Joint.WRIST).x - it.joints.getValue(Joint.HIP).x }.median()
        return if (foot + body >= 0) 1 else -1
    }

    /** De lado, los dos hombros y las dos caderas casi coinciden en la imagen. */
    private fun isSideView(f: List<PoseFrame>): Boolean {
        val ratio = f.map { fr ->
            val l = fr.landmarks
            val trunk = (l[11].point - l[23].point).length().coerceAtLeast(1.0)
            (abs(l[11].x - l[12].x) + abs(l[23].x - l[24].x)) / 2 / trunk
        }.median()
        return ratio < 0.35
    }

    private fun key(k: KeyMoment, s: List<Sample>, i: Int) = KeyFrame(k, s[i].source, s[i].timeMs, s[i].joints)

    private fun measure(metric: Metric, v: Double, r: AngleRange) = Measurement(metric, v, r, classify(v, r, WATCH_BAND), JOINT_MARGIN)

    private fun classify(v: Double, r: AngleRange, band: Double): Status = when {
        v.isNaN() -> Status.UNKNOWN
        v in r.min..r.max -> Status.OK
        v in (r.min - band)..(r.max + band) -> Status.WATCH
        else -> Status.ADJUST
    }

    private fun maxStatus(vararg s: Status?): Status = if (s.any { it == Status.ADJUST }) Status.ADJUST else Status.WATCH

    private fun round05(v: Double) = maxOf(0.2, kotlin.math.round(v * 10) / 10)

    private fun fmt0(v: Double) = kotlin.math.round(v).toInt().toString()

    private fun empty(total: Int, msg: String) =
        PoseReport(emptyList(), emptyList(), emptyList(), Quality(0, total, 0, listOf(msg)), true, 1)
}
