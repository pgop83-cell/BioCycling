package com.biocycling.app.art

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.biocycling.app.ui.Ink
import com.biocycling.core.Exercise
import com.biocycling.core.PainZone
import com.biocycling.core.Status
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Los dibujos usan una cuadrícula de 100 x 100 que se escala al tamaño disponible.

private class Pose(
    val head: Offset, val shoulder: Offset, val hip: Offset,
    val kneeA: Offset, val footA: Offset, val kneeB: Offset, val footB: Offset,
    val elbowA: Offset, val handA: Offset, val elbowB: Offset, val handB: Offset,
    val bend: Offset = Offset.Zero,
    /** Giro de la cara en grados; -90 mira al techo. */
    val look: Float = 0f,
)

private fun o(x: Number, y: Number) = Offset(x.toFloat(), y.toFloat())
private fun mix(a: Offset, b: Offset, t: Float) = a + (b - a) * t
private fun mix(a: Pose, b: Pose, t: Float) = Pose(
    mix(a.head, b.head, t), mix(a.shoulder, b.shoulder, t), mix(a.hip, b.hip, t), mix(a.kneeA, b.kneeA, t), mix(a.footA, b.footA, t),
    mix(a.kneeB, b.kneeB, t), mix(a.footB, b.footB, t), mix(a.elbowA, b.elbowA, t), mix(a.handA, b.handA, t),
    mix(a.elbowB, b.elbowB, t), mix(a.handB, b.handB, t), mix(a.bend, b.bend, t), a.look,
)

@Composable
private fun breathe(): Float {
    val t by rememberInfiniteTransition(label = "pose").animateFloat(
        0f, 1f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 1700
                0f at 0 using FastOutSlowInEasing
                0f at 350 using FastOutSlowInEasing
                1f at 1350 using FastOutSlowInEasing
                1f at 1700
            },
            RepeatMode.Reverse,
        ),
        label = "t",
    )
    return t
}

private inline fun DrawScope.grid(block: DrawScope.(Float) -> Unit) {
    val u = size.minDimension / 100f
    translate((size.width - 100 * u) / 2, (size.height - 100 * u) / 2) { block(u) }
}

/** Persona de perfil a partir de sus articulaciones. */
private fun DrawScope.person(p: Pose, u: Float, shirt: Color = Ink.yellow) {
    fun l(a: Offset, b: Offset, w: Float, c: Color) = limb(a * u, b * u, w * u, c)
    fun leg(k: Offset, f: Offset, near: Boolean) {
        val skin = if (near) Ink.skin else Ink.skinShade
        l(k, f, 6.2f, skin)
        l(p.hip, k, 8.2f, skin)
        l(p.hip, mix(p.hip, k, .6f), 9.4f, if (near) Ink.navy else Color(0xFF0E1A2E))
        val d = (f - k).let { it / it.getDistance().coerceAtLeast(.01f) }
        // El pie sale perpendicular a la pierna, hacia el lado de la cara.
        val n = Offset(d.y, -d.x)
        val toe = if (n.x * (p.head.x - p.hip.x + .01f) + n.y * -.4f >= 0) n else -n
        l(f, f + toe * 5.5f, 5f, if (near) Ink.orange else Color(0xFFB9452B))
    }
    fun arm(e: Offset, h: Offset, near: Boolean) {
        val skin = if (near) Ink.skin else Ink.skinShade
        l(e, h, 4.6f, skin)
        l(p.shoulder, e, 5.2f, skin)
        l(p.shoulder, mix(p.shoulder, e, .5f), 6.8f, if (near) Color(0xFFF0B41C) else Color(0xFFD99E12))
        drawCircle(skin, 2.9f * u, h * u)
    }
    arm(p.elbowB, p.handB, false)
    leg(p.kneeB, p.footB, false)
    leg(p.kneeA, p.footA, true)
    val mid = mix(p.hip, p.shoulder, .5f) + p.bend
    val torso = Path().apply {
        moveTo(p.hip.x * u, p.hip.y * u)
        quadraticTo(mid.x * u, mid.y * u, p.shoulder.x * u, p.shoulder.y * u)
    }
    drawPath(torso, shirt, style = Stroke(12.5f * u, cap = StrokeCap.Round))
    l(p.shoulder, p.head, 5f, Ink.skin)
    rotate(p.look, p.head * u) {
        drawCircle(Ink.hair, 8.2f * u, (p.head + o(-.8, -.9)) * u)
        drawCircle(Ink.skin, 7.4f * u, p.head * u)
        drawCircle(Ink.navy, .9f * u, (p.head + o(3.2, -.4)) * u)
        val mouth = Path().apply {
            moveTo((p.head.x + 1.6f) * u, (p.head.y + 3f) * u)
            quadraticTo((p.head.x + 4f) * u, (p.head.y + 5f) * u, (p.head.x + 5.6f) * u, (p.head.y + 2.4f) * u)
        }
        drawPath(mouth, Ink.navy, style = Stroke(.9f * u, cap = StrokeCap.Round))
    }
    arm(p.elbowA, p.handA, true)
}

private fun DrawScope.floor(u: Float, y: Float = 90f) = drawLine(Ink.skyDeep, o(4, y) * u, o(96, y) * u, 2.4f * u, StrokeCap.Round)
private fun DrawScope.wall(u: Float, x: Float) = drawRoundRect(Ink.skyDeep, o(x, 8) * u, Size(5 * u, 82 * u), CornerRadius(2 * u))

private val standing = Pose(o(50, 18), o(49, 33), o(49, 55), o(50, 71), o(49, 86), o(48, 71), o(47, 86), o(51, 44), o(53, 54), o(47, 44), o(46, 54))

private fun poses(e: Exercise): Pair<Pose, Pose> = when (e) {
    Exercise.WALL_SIT -> Pose(o(28, 22), o(27, 36), o(27, 58), o(28, 73), o(29, 86), o(27, 73), o(27, 86), o(31, 46), o(34, 55), o(30, 46), o(32, 55)) to
        Pose(o(28, 34), o(27, 48), o(27, 69), o(45, 69), o(45, 86), o(44, 70), o(43, 86), o(34, 57), o(43, 63), o(33, 58), o(41, 64))
    Exercise.BRIDGE -> Pose(o(16, 80), o(28, 83), o(49, 83), o(64, 67), o(70, 86), o(63, 68), o(68, 86), o(36, 86), o(44, 87), o(36, 87), o(44, 88), look = -90f) to
        Pose(o(16, 80), o(28, 82), o(49, 68), o(66, 64), o(70, 86), o(65, 65), o(68, 86), o(36, 86), o(44, 87), o(36, 87), o(44, 88), look = -90f)
    Exercise.QUAD_STRETCH -> standing to
        Pose(o(50, 18), o(49, 33), o(49, 55), o(48, 72), o(38, 60), o(50, 71), o(50, 86), o(43, 43), o(39, 57), o(57, 40), o(66, 35))
    Exercise.HAMSTRING_STRETCH -> Pose(o(34, 38), o(33, 52), o(32, 76), o(52, 82), o(73, 86), o(48, 70), o(52, 86), o(42, 61), o(50, 70), o(42, 62), o(50, 71)) to
        Pose(o(48, 42), o(43, 54), o(32, 76), o(52, 82), o(73, 86), o(48, 72), o(52, 86), o(56, 62), o(69, 75), o(55, 63), o(67, 76))
    Exercise.SIDE_LEG_RAISE -> Pose(o(16, 72), o(28, 78), o(48, 80), o(65, 79), o(82, 80), o(65, 84), o(82, 86), o(32, 66), o(38, 77), o(22, 84), o(14, 82)) to
        Pose(o(16, 72), o(28, 78), o(48, 80), o(63, 68), o(78, 56), o(65, 84), o(82, 86), o(32, 66), o(38, 77), o(22, 84), o(14, 82))
    Exercise.CLAMSHELL -> Pose(o(16, 72), o(28, 78), o(48, 80), o(65, 72), o(58, 85), o(65, 80), o(58, 87), o(32, 66), o(38, 77), o(22, 84), o(14, 82)) to
        Pose(o(16, 72), o(28, 78), o(48, 80), o(59, 61), o(58, 84), o(65, 80), o(58, 87), o(32, 66), o(38, 77), o(22, 84), o(14, 82))
    Exercise.MIRROR_SQUAT -> standing to
        Pose(o(52, 30), o(48, 44), o(38, 63), o(54, 71), o(49, 86), o(52, 72), o(47, 86), o(58, 48), o(70, 47), o(57, 50), o(69, 50))
    Exercise.PLANK -> Pose(o(82, 60), o(71, 66), o(48, 73), o(32, 79), o(16, 84), o(32, 80), o(17, 85), o(71, 82), o(83, 86), o(69, 83), o(80, 87)) to
        Pose(o(82, 58), o(71, 64), o(48, 70), o(32, 77), o(16, 84), o(32, 78), o(17, 85), o(71, 82), o(83, 86), o(69, 83), o(80, 87))
    Exercise.CAT_CAMEL -> Pose(o(80, 48), o(68, 56), o(36, 57), o(36, 73), o(20, 86), o(38, 74), o(22, 87), o(68, 71), o(68, 86), o(65, 71), o(65, 86), o(0, 12)) to
        Pose(o(80, 66), o(68, 58), o(36, 59), o(36, 73), o(20, 86), o(38, 74), o(22, 87), o(68, 71), o(68, 86), o(65, 71), o(65, 86), o(0, -20))
    Exercise.HIP_FLEXOR -> Pose(o(42, 26), o(41, 41), o(41, 62), o(60, 67), o(61, 86), o(37, 82), o(20, 86), o(48, 51), o(57, 61), o(40, 52), o(43, 61)) to
        Pose(o(51, 28), o(49, 43), o(48, 64), o(67, 66), o(61, 86), o(38, 82), o(20, 86), o(56, 53), o(65, 62), o(48, 54), o(51, 63))
    Exercise.CHIN_TUCK -> standing.let { Pose(o(57, 20), o(49, 34), it.hip, it.kneeA, it.footA, it.kneeB, it.footB, it.elbowA, it.handA, it.elbowB, it.handB) to it }
    Exercise.SHOULDER_BLADES -> Pose(o(50, 18), o(50, 33), o(49, 55), o(50, 71), o(49, 86), o(48, 71), o(47, 86), o(58, 43), o(68, 40), o(57, 44), o(67, 42)) to
        Pose(o(50, 18), o(49, 33), o(49, 55), o(50, 71), o(49, 86), o(48, 71), o(47, 86), o(38, 42), o(50, 45), o(37, 43), o(48, 47), o(3, 0))
    Exercise.BAND_ROW -> Pose(o(40, 18), o(39, 33), o(39, 55), o(40, 71), o(39, 86), o(37, 71), o(35, 86), o(51, 40), o(64, 44), o(50, 42), o(63, 46)) to
        Pose(o(40, 18), o(39, 33), o(39, 55), o(40, 71), o(39, 86), o(37, 71), o(35, 86), o(29, 44), o(45, 47), o(28, 46), o(44, 49))
    Exercise.CALF_STRETCH -> Pose(o(50, 22), o(48, 36), o(43, 56), o(54, 70), o(53, 86), o(35, 71), o(27, 86), o(58, 40), o(72, 38), o(58, 43), o(72, 42)) to
        Pose(o(58, 24), o(55, 38), o(48, 58), o(62, 70), o(56, 86), o(38, 72), o(27, 86), o(64, 44), o(73, 38), o(64, 46), o(73, 42))
    Exercise.HEEL_RAISE -> standing to
        Pose(o(50, 12), o(49, 27), o(49, 49), o(50, 65), o(48, 80), o(48, 65), o(46, 80), o(51, 38), o(53, 48), o(47, 38), o(46, 48))
    Exercise.FOOT_BALL -> Pose(o(32, 24), o(31, 39), o(30, 62), o(50, 64), o(46, 79), o(48, 65), o(40, 86), o(38, 50), o(46, 60), o(37, 51), o(44, 61)) to
        Pose(o(32, 24), o(31, 39), o(30, 62), o(50, 63), o(57, 79), o(48, 65), o(40, 86), o(38, 50), o(46, 60), o(37, 51), o(44, 61))
    Exercise.OPEN_HANDS -> standing to standing
}

@Composable
fun ExerciseArt(e: Exercise, modifier: Modifier = Modifier) {
    val t = breathe()
    Canvas(modifier.aspectRatio(1f)) {
        grid { u ->
            if (e == Exercise.OPEN_HANDS) {
                hand(u, t)
                return@grid
            }
            val (a, b) = poses(e)
            val p = mix(a, b, t)
            floor(u)
            when (e) {
                Exercise.WALL_SIT -> wall(u, 15f)
                Exercise.CALF_STRETCH -> wall(u, 74f)
                Exercise.BAND_ROW -> {
                    drawLine(Ink.slate, o(90, 20) * u, o(90, 88) * u, 3 * u, StrokeCap.Round)
                    drawLine(Ink.orange, p.handA * u, o(90, 46) * u, 1.8f * u, StrokeCap.Round)
                }
                Exercise.FOOT_BALL -> {
                    drawRoundRect(Ink.slate, o(20, 67) * u, Size(24 * u, 4 * u), CornerRadius(2 * u))
                    drawLine(Ink.slate, o(23, 70) * u, o(23, 88) * u, 3 * u)
                    drawLine(Ink.slate, o(41, 70) * u, o(41, 88) * u, 3 * u)
                }
                Exercise.MIRROR_SQUAT -> {
                    drawRoundRect(Ink.white, o(84, 18) * u, Size(8 * u, 70 * u), CornerRadius(4 * u))
                    drawRoundRect(Ink.slate, o(84, 18) * u, Size(8 * u, 70 * u), CornerRadius(4 * u), style = Stroke(1.6f * u))
                }
                else -> Unit
            }
            person(p, u)
            if (e == Exercise.FOOT_BALL) drawCircle(Ink.grass, 4.2f * u, (p.footA + o(1, 6.6)) * u)
        }
    }
}

private fun DrawScope.hand(u: Float, t: Float) {
    val c = o(50, 60)
    limb(o(50, 95) * u, c * u, 20 * u, Ink.skin)
    drawCircle(Ink.skin, 17 * u, c * u)
    for (i in 0 until 4) {
        val a = (-125 + i * 24) * PI / 180
        val len = 12f + 24f * t
        val base = c + o(12 * cos(a), 12 * sin(a))
        limb(base * u, (base + o(len * cos(a), len * sin(a))) * u, 8 * u, if (i % 2 == 0) Ink.skin else Color(0xFFEDB48A))
    }
    val th = (-15 - (1 - t) * 60) * PI / 180
    limb((c + o(10, 4)) * u, (c + o(10 + 22 * cos(th), 4 + 22 * sin(th))) * u, 8.5f * u, Ink.skinShade)
}

enum class Measure { HEIGHT, INSEAM, ARM, SHOULDERS }

private fun DrawScope.arrow(a: Offset, b: Offset, u: Float, c: Color = Ink.orange) {
    drawLine(c, a * u, b * u, 1.8f * u, StrokeCap.Round)
    val d = (b - a).let { it / it.getDistance() }
    val n = Offset(-d.y, d.x)
    for ((p, s) in listOf(a to 1f, b to -1f)) {
        drawLine(c, p * u, (p + d * (3.6f * s) + n * 2.6f) * u, 1.8f * u, StrokeCap.Round)
        drawLine(c, p * u, (p + d * (3.6f * s) - n * 2.6f) * u, 1.8f * u, StrokeCap.Round)
    }
}

/** Niño de frente o de espaldas. */
private fun DrawScope.frontKid(u: Float, cx: Float, back: Boolean = false, barefoot: Boolean = false, shirt: Color = Ink.yellow) {
    fun l(x1: Number, y1: Number, x2: Number, y2: Number, w: Number, c: Color) =
        limb(o(cx + x1.toFloat(), y1) * u, o(cx + x2.toFloat(), y2) * u, w.toFloat() * u, c)
    for (s in listOf(-1, 1)) {
        l(s * 5.2, 56, s * 6, 73, 7.8, Ink.skin)
        l(s * 6, 73, s * 6.2, 88, 6.2, Ink.skin)
        l(s * 5, 56, s * 5.7, 65, 9.4, Ink.navy)
        if (!barefoot) l(s * 6.2, 84, s * 6.3, 87, 6.6, Ink.white)
        l(s * 6.4, 91, s * (if (back) 7.0 else 8.4), 91.6, 6, if (barefoot) Ink.skinShade else Ink.orange)
        l(s * 9, 33, s * 14, 45, 5.2, Ink.skin)
        l(s * 14, 45, s * 15.5, 56, 4.6, Ink.skin)
        l(s * 9, 33, s * 11.6, 39, 7, Color(0xFFF0B41C))
        drawCircle(Ink.skin, 3f * u, o(cx + s * 15.6f, 57.5) * u)
    }
    drawRoundRect(shirt, o(cx - 9.6f, 28) * u, Size(19.2f * u, 28 * u), CornerRadius(7 * u))
    drawRoundRect(Ink.navy, o(cx - 9.2f, 50) * u, Size(18.4f * u, 9 * u), CornerRadius(4 * u))
    l(0, 25, 0, 29, 6, Ink.skin)
    val hc = o(cx, 16)
    drawCircle(Ink.hair, 9.4f * u, (hc + o(0, -1.2)) * u)
    if (!back) {
        drawCircle(Ink.skin, 8.4f * u, (hc + o(0, .8)) * u)
        for (s in listOf(-1, 1)) drawCircle(Ink.navy, 1f * u, (hc + o(s * 3, .4)) * u)
        val m = Path().apply { moveTo((hc.x - 3) * u, (hc.y + 4) * u); quadraticTo(hc.x * u, (hc.y + 7) * u, (hc.x + 3) * u, (hc.y + 4) * u) }
        drawPath(m, Ink.navy, style = Stroke(1f * u, cap = StrokeCap.Round))
    }
}

@Composable
fun MeasureArt(m: Measure, modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1f)) {
    grid { u ->
        floor(u, 95f)
        when (m) {
            Measure.HEIGHT -> {
                drawRoundRect(Ink.white, o(70, 4) * u, Size(9 * u, 91 * u), CornerRadius(2 * u))
                for (i in 0..17) drawLine(Ink.slate, o(70, 6 + i * 5) * u, o(if (i % 2 == 0) 75 else 73, 6 + i * 5) * u, .9f * u)
                frontKid(u, 48f, barefoot = true)
                drawRoundRect(Ink.navy, o(36, 3) * u, Size(36 * u, 2.6f * u), CornerRadius(u))
                arrow(o(24, 6), o(24, 94), u)
            }
            Measure.INSEAM -> {
                wall(u, 71f)
                frontKid(u, 48f, barefoot = true)
                drawRoundRect(Ink.orange, o(44.6, 57) * u, Size(27 * u, 5 * u), CornerRadius(1.2f * u))
                drawRoundRect(Ink.white, o(46, 58.4) * u, Size(25.6f * u, 2.2f * u), CornerRadius(.6f * u))
                arrow(o(48, 63.5), o(48, 94), u)
            }
            Measure.ARM -> {
                person(Pose(o(34, 19), o(33, 34), o(33, 57), o(34, 74), o(33, 90), o(32, 74), o(31, 90), o(49, 34), o(66, 34), o(47, 35), o(63, 36)), u)
                drawCircle(Ink.skin, 4.4f * u, o(67, 34) * u)
                arrow(o(33, 44), o(67, 44), u)
            }
            Measure.SHOULDERS -> {
                frontKid(u, 50f, back = true)
                for (s in listOf(-1, 1)) drawCircle(Ink.orange, 2f * u, o(50 + s * 9.2, 31) * u)
                arrow(o(40, 37), o(60, 37), u)
            }
        }
    }
}

/** Tres posturas de tocarse los pies: 0 no llega, 1 llega, 2 apoya las palmas. */
@Composable
fun FlexArt(level: Int, modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1f)) {
    grid { u ->
        floor(u)
        val p = when (level) {
            0 -> Pose(o(70, 40), o(60, 45), o(42, 54), o(43, 70), o(43, 86), o(41, 70), o(41, 86), o(62, 55), o(63, 65), o(60, 55), o(61, 65), o(0, -5))
            1 -> Pose(o(66, 58), o(59, 52), o(42, 52), o(43, 69), o(43, 86), o(41, 69), o(41, 86), o(58, 65), o(55, 79), o(56, 65), o(53, 79), o(0, -9))
            else -> Pose(o(56, 72), o(55, 60), o(42, 50), o(43, 68), o(43, 86), o(41, 68), o(41, 86), o(60, 73), o(61, 87), o(58, 73), o(59, 87), o(2, -9))
        }
        person(p, u)
    }
}

/** Zonas de dolor sobre el cuerpo: de 0 a 100 en la figura de frente y de 100 a 200 en la de espaldas. */
enum class BodySpot(val label: String, val x: Float, val y: Float, val zones: List<PainZone>) {
    SHOULDERS("Hombros", 40f, 32f, listOf(PainZone.SHOULDERS)),
    HANDS("Manos", 65.6f, 57.5f, listOf(PainZone.HANDS)),
    HIP("Cadera", 57.5f, 54f, listOf(PainZone.HIP)),
    KNEE("Rodilla", 44f, 73f, listOf(PainZone.KNEE_FRONT, PainZone.KNEE_BUMP, PainZone.KNEE_OUTER, PainZone.KNEE_INNER, PainZone.KNEE_BACK)),
    FOOT("Pie", 58f, 91.5f, listOf(PainZone.FOOT)),
    NECK("Cuello", 150f, 27f, listOf(PainZone.NECK)),
    BACK("Espalda", 150f, 46f, listOf(PainZone.LOWER_BACK)),
    SADDLE("Culete", 150f, 58f, listOf(PainZone.SADDLE)),
    CALF("Gemelo", 144f, 79f, listOf(PainZone.CALF)),
    HEEL("Talón", 157f, 90f, listOf(PainZone.HEEL)),
}

@Composable
fun BodyMapArt(modifier: Modifier = Modifier) = Canvas(modifier) {
    val u = size.height / 100f
    for ((i, back) in listOf(false, true).withIndex()) {
        val cx = size.width * (.25f + .5f * i) / u
        drawOval(Ink.skyDeep, o(cx - 24, 90) * u, Size(48 * u, 7 * u))
        frontKid(u, cx, back = back)
    }
}

/** Primer plano de la rodilla con la zona marcada. */
@Composable
fun KneeArt(zone: PainZone, modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1f)) {
    grid { u ->
        if (zone == PainZone.KNEE_OUTER || zone == PainZone.KNEE_INNER) {
            for (s in listOf(-1, 1)) {
                val x = 50f + s * 19
                limb(o(x, 8) * u, o(x, 46) * u, 27 * u, Ink.skin)
                limb(o(x, 46) * u, o(x, 94) * u, 21 * u, Ink.skin)
                limb(o(x, 2) * u, o(x, 14) * u, 31 * u, Ink.navy)
                drawOval(Ink.skinShade, o(x - 7, 43) * u, Size(14 * u, 16 * u))
            }
            val d = if (zone == PainZone.KNEE_OUTER) 32f else 7.5f
            for (s in listOf(-1, 1)) spot(o(50 + s * d, 52), u)
        } else {
            limb(o(10, 20) * u, o(52, 34) * u, 27 * u, Ink.skin)
            limb(o(52, 36) * u, o(42, 92) * u, 21 * u, Ink.skin)
            limb(o(4, 18) * u, o(20, 23) * u, 32 * u, Ink.navy)
            drawOval(Ink.skinShade, o(53, 27) * u, Size(12 * u, 17 * u))
            spot(
                when (zone) {
                    PainZone.KNEE_FRONT -> o(62, 34)
                    PainZone.KNEE_BUMP -> o(58, 55)
                    else -> o(36, 46)
                },
                u,
            )
        }
    }
}

private fun DrawScope.spot(c: Offset, u: Float) {
    drawCircle(Ink.bad.copy(alpha = .22f), 13 * u, c * u)
    drawCircle(Ink.bad.copy(alpha = .45f), 8.5f * u, c * u)
    drawCircle(Ink.bad, 4.5f * u, c * u)
}

/** Cara que resume un resultado. Siempre va acompañada de texto. */
@Composable
fun FaceArt(status: Status, modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1f)) {
    grid { u ->
        val fill = when (status) {
            Status.OK -> Color(0xFF58C27D)
            Status.WATCH -> Ink.watchFill
            Status.ADJUST -> Color(0xFFF07167)
            Status.UNKNOWN -> Color(0xFF7FB8E6)
        }
        drawCircle(fill, 48 * u, o(50, 50) * u)
        for (s in listOf(-1, 1)) drawCircle(Ink.navy, 6 * u, o(50 + s * 17, 40) * u)
        val (y, c) = when (status) {
            Status.OK -> 58f to 84f
            Status.WATCH, Status.UNKNOWN -> 66f to 66f
            Status.ADJUST -> 72f to 52f
        }
        val p = Path().apply { moveTo(28 * u, y * u); quadraticTo(50 * u, c * u, 72 * u, y * u) }
        drawPath(p, Ink.navy, style = Stroke(6 * u, cap = StrokeCap.Round))
    }
}

/** Cómo colocar el móvil: vista desde arriba con la distancia y la perpendicular. */
@Composable
fun CameraSetupArt(modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1.7f)) {
    val u = size.height / 100f
    // Cono de visión
    val cone = Path().apply { moveTo(85 * u, 84 * u); lineTo(18 * u, 24 * u); lineTo(152 * u, 24 * u); close() }
    drawPath(cone, Ink.yellow.copy(alpha = .35f))
    // Bici vista desde arriba
    limb(o(34, 24) * u, o(136, 24) * u, 3.4f * u, Ink.blue)
    limb(o(26, 24) * u, o(48, 24) * u, 5.5f * u, Ink.navy)
    limb(o(120, 24) * u, o(142, 24) * u, 5.5f * u, Ink.navy)
    limb(o(112, 11) * u, o(112, 37) * u, 3.4f * u, Ink.navy)
    limb(o(86, 17) * u, o(110, 13) * u, 5 * u, Ink.skin)
    limb(o(86, 31) * u, o(110, 35) * u, 5 * u, Ink.skin)
    limb(o(62, 24) * u, o(86, 24) * u, 18 * u, Ink.yellow)
    drawOval(Ink.orange, o(86, 15) * u, Size(22 * u, 18 * u))
    // Móvil en trípode
    drawLine(Ink.slate, o(85, 90) * u, o(75, 98) * u, 2.4f * u, StrokeCap.Round)
    drawLine(Ink.slate, o(85, 90) * u, o(95, 98) * u, 2.4f * u, StrokeCap.Round)
    drawRoundRect(Ink.navy, o(72, 84) * u, Size(26 * u, 7 * u), CornerRadius(2 * u))
    drawCircle(Ink.skyDeep, 2 * u, o(85, 84) * u)
    // Distancia
    arrow(o(85, 38), o(85, 79), u, Ink.orange)
}
