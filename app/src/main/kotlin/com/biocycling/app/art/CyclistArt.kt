package com.biocycling.app.art

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.biocycling.app.ui.Ink
import com.biocycling.core.Component
import com.biocycling.core.FitGeometry
import com.biocycling.core.Point
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Medidas del dibujo en cm respecto al pedalier, con y hacia arriba. */
class BikeLayout(val g: FitGeometry, heightCm: Double) {
    val k = heightCm / 175.0
    val wheel = (34.0 * (0.35 + 0.65 * k)).coerceIn(20.0, 35.0)
    private val axleY = 7.0 * k
    val rear = Point(-(wheel + 8 * k), axleY)
    private val stem = 8.0 * k
    val headTop = Point(g.bar.x - stem, g.bar.y - 3 * k)
    private val cot = 1 / kotlin.math.tan(72 * PI / 180)
    val headBottom = headTop + Point(12 * k * cot, -12 * k)
    val front = Point(max(headTop.x + (headTop.y - axleY) * cot + 4 * k, wheel + 9 * k), axleY)
    val ground = axleY - wheel
    val minX = rear.x - wheel
    val maxX = front.x + wheel
    val headR = 0.088 * heightCm
    val maxY = g.head.y + headR * 1.5
    val aspect = ((maxX - minX) / (maxY - ground)).toFloat()

    /** Punto del dibujo que corresponde a cada componente, para colocar marcadores. */
    fun anchor(c: Component): Point = when (c) {
        Component.CRANK -> Point(9 * k, -4 * k)
        Component.SADDLE_HEIGHT -> g.saddle * 0.72 + Point(-5 * k, 0.0)
        Component.SETBACK -> g.saddle + Point(-15 * k, 2 * k)
        Component.SADDLE_TILT -> g.saddle + Point(14 * k, 3 * k)
        Component.REACH -> Point((g.saddle.x + g.bar.x) / 2 + 9 * k, g.saddle.y - 5 * k)
        Component.BAR_HEIGHT -> g.bar + Point(3 * k, 11 * k)
        Component.BAR_WIDTH -> g.bar + Point(10 * k, -11 * k)
        Component.LEVERS -> g.hand + Point(12 * k, 1 * k)
        Component.CLEATS -> g.pedal + Point(-14 * k, -4 * k)
        Component.FRAME -> Point((g.saddle.x + headTop.x) / 2, headBottom.y * 0.62)
        Component.STEM -> headBottom + Point(-3 * k, -5 * k)
    }
}

class SceneScale(val layout: BikeLayout, size: Size, pad: Float) {
    private val w = layout.maxX - layout.minX
    private val h = layout.maxY - layout.ground
    val s = minOf((size.width - 2 * pad) / w, (size.height - 2 * pad) / h).toFloat()
    private val ox = (size.width - w * s).toFloat() / 2 - (layout.minX * s).toFloat()
    private val oy = size.height - pad + (layout.ground * s).toFloat()
    operator fun invoke(p: Point) = Offset(ox + (p.x * s).toFloat(), oy - (p.y * s).toFloat())
    fun len(cm: Double) = (cm * s).toFloat()
}

/** Ciclista con las proporciones reales calculadas para esa persona. */
@Composable
fun CyclistArt(g: FitGeometry, heightCm: Double, modifier: Modifier = Modifier, pedaling: Boolean = true, highlight: Component? = null, jersey: Color = Ink.yellow, withRider: Boolean = true) {
    val spin by rememberInfiniteTransition(label = "pedal").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "spin",
    )
    val layout = BikeLayout(g, heightCm)
    Canvas(modifier) {
        val m = SceneScale(layout, size, size.minDimension * 0.05f)
        // El pedal delantero empieza abajo; la rotación avanza en el sentido de la marcha.
        val a = -PI / 2 - if (pedaling) spin * 2 * PI else 0.0
        drawScene(layout, m, a, highlight, jersey, withRider)
    }
}

fun DrawScope.limb(a: Offset, b: Offset, w: Float, c: Color) = drawLine(c, a, b, w, StrokeCap.Round)

private fun DrawScope.drawScene(l: BikeLayout, m: SceneScale, crankAngle: Double, highlight: Component?, jersey: Color, withRider: Boolean) {
    val g = l.g
    val k = l.k
    fun legJoints(a: Double): Triple<Point, Point, Point> {
        val pedal = Point(g.crankCm * cos(a), g.crankCm * sin(a))
        val ankle = pedal + (g.ankle - g.pedal)
        val thigh = (g.knee - g.hip).length()
        val shank = (g.ankle - g.knee).length()
        val v = ankle - g.hip
        val d = v.length().coerceIn(1.0, (thigh + shank) * 0.999)
        val dir = atan2(v.y, v.x) + acos(((thigh * thigh + d * d - shank * shank) / (2 * thigh * d)).coerceIn(-1.0, 1.0))
        return Triple(g.hip + Point(thigh * cos(dir), thigh * sin(dir)), ankle, pedal)
    }
    fun leg(a: Double, near: Boolean) {
        val (knee, ankle, pedal) = legJoints(a)
        val skin = if (near) Ink.skin else Ink.skinShade
        val shorts = if (near) Ink.navy else Color(0xFF0E1A2E)
        limb(m(knee), m(ankle), m.len(8.5 * k), skin)
        limb(m(ankle + (knee - ankle) * 0.32), m(ankle), m.len(8.8 * k), if (near) Ink.white else Ink.line)
        limb(m(g.hip), m(knee), m.len(12.5 * k), skin)
        limb(m(g.hip), m(g.hip + (knee - g.hip) * 0.68), m.len(14.0 * k), shorts)
        val heel = ankle + Point(-3 * k, -4.5 * k)
        limb(m(heel), m(pedal + Point(5 * k, 1.8 * k)), m.len(6.5 * k), if (near) Ink.orange else Color(0xFFB9452B))
    }
    fun crank(a: Double, near: Boolean) {
        val p = Point(g.crankCm * cos(a), g.crankCm * sin(a))
        val c = if (highlight == Component.CRANK) Ink.orange else if (near) Ink.navy else Ink.slate
        limb(m(Point(0.0, 0.0)), m(p), m.len(3.2 * k), c)
        limb(m(p + Point(-4.0 * k, 0.0)), m(p + Point(4.0 * k, 0.0)), m.len(2.6 * k), if (highlight == Component.CLEATS) Ink.orange else c)
    }

    // Suelo
    drawLine(Ink.skyDeep, Offset(0f, m(Point(0.0, l.ground)).y + m.len(1.2)), Offset(size.width, m(Point(0.0, l.ground)).y + m.len(1.2)), m.len(2.4))

    if (withRider) leg(crankAngle + PI, near = false)
    crank(crankAngle + PI, false)

    // Ruedas
    for (c in listOf(l.rear, l.front)) {
        drawCircle(Ink.white.copy(alpha = .55f), m.len(l.wheel), m(c))
        for (i in 0 until 8) {
            val t = i * PI / 4 + crankAngle * 2
            drawLine(Ink.line, m(c), m(c + Point(l.wheel * cos(t), l.wheel * sin(t))), m.len(0.6))
        }
        drawCircle(Ink.navy, m.len(l.wheel - 1.2), m(c), style = Stroke(m.len(2.8)))
        drawCircle(Ink.navy, m.len(2.2 * k), m(c))
    }

    // Cuadro
    val bb = Point(0.0, 0.0)
    val frame = Ink.blue
    val seatTop = g.saddle * 0.70
    val tube = m.len(3.8 * k)
    limb(m(l.headBottom), m(l.front), m.len(3.0 * k), Ink.navy)
    limb(m(l.rear), m(bb), m.len(2.8 * k), frame)
    limb(m(l.rear), m(seatTop), m.len(2.4 * k), frame)
    limb(m(bb), m(seatTop), tube, frame)
    limb(m(bb), m(l.headBottom), m.len(4.6 * k), frame)
    limb(m(seatTop), m(l.headTop + Point(1.0 * k, -3.0 * k)), tube, frame)
    limb(m(l.headTop), m(l.headBottom), m.len(4.8 * k), frame)
    drawCircle(Ink.navy, m.len(7.0 * k), m(bb), style = Stroke(m.len(1.8 * k)))

    // Tija y sillín
    val post = if (highlight == Component.SADDLE_HEIGHT) Ink.orange else Ink.slate
    limb(m(seatTop), m(g.saddle + Point(0.0, -3.0 * k)), m.len(2.6 * k), post)
    val saddleColor = if (highlight == Component.SETBACK || highlight == Component.SADDLE_TILT || highlight == Component.SADDLE_HEIGHT) Ink.orange else Ink.navy
    val saddle = Path().apply {
        val a = m(g.saddle + Point(-13.0 * k, 1.0 * k))
        val b = m(g.saddle + Point(13.0 * k, -0.4 * k))
        val c = m(g.saddle + Point(0.0, -4.2 * k))
        moveTo(a.x, a.y)
        quadraticTo(m(g.saddle).x, m(g.saddle + Point(0.0, 0.6 * k)).y, b.x, b.y)
        quadraticTo(c.x, m(g.saddle + Point(0.0, -2.2 * k)).y, m(g.saddle + Point(-9.0 * k, -4.4 * k)).x, m(g.saddle + Point(0.0, -4.4 * k)).y)
        close()
    }
    drawPath(saddle, saddleColor)
    drawPath(saddle, saddleColor, style = Stroke(m.len(1.8 * k), join = StrokeJoin.Round))

    // Potencia y manillar
    val barHot = highlight in setOf(Component.REACH, Component.BAR_HEIGHT, Component.BAR_WIDTH, Component.STEM)
    limb(m(l.headTop), m(g.bar), m.len(3.4 * k), if (barHot) Ink.orange else Ink.navy)
    val dropBar = g.hand.x > g.bar.x
    val barColor = if (barHot || highlight == Component.LEVERS) Ink.orange else Ink.navy
    if (dropBar) {
        val p = Path().apply {
            val h = m(g.hand + Point(0.0, -1.5 * k))
            val b = m(g.bar)
            moveTo(b.x, b.y)
            lineTo(h.x, m(g.bar + Point(0.0, 0.5 * k)).y)
            val d1 = m(g.bar + Point(12.0 * k, -5.0 * k))
            val d2 = m(g.bar + Point(3.0 * k, -11.5 * k))
            cubicTo(d1.x + m.len(2.0 * k), d1.y, d1.x, d2.y, d2.x, d2.y)
        }
        drawPath(p, barColor, style = Stroke(m.len(3.0 * k), cap = StrokeCap.Round, join = StrokeJoin.Round))
        limb(m(g.hand + Point(2.0 * k, 0.5 * k)), m(g.hand + Point(4.0 * k, -8.0 * k)), m.len(1.6 * k), if (highlight == Component.LEVERS) Ink.orange else Ink.slate)
    } else {
        limb(m(g.bar), m(g.hand), m.len(3.4 * k), barColor)
        limb(m(g.hand + Point(1.0 * k, 0.0)), m(g.hand + Point(7.0 * k, -5.0 * k)), m.len(1.6 * k), if (highlight == Component.LEVERS) Ink.orange else Ink.slate)
    }

    crank(crankAngle, true)
    if (!withRider) return

    // Cuerpo
    leg(crankAngle, near = true)
    val neck = g.shoulder + (g.head - g.shoulder) * 0.35
    val back = Path().apply {
        val h = m(g.hip + Point(0.0, 1.0 * k))
        val s = m(g.shoulder)
        val mid = m((g.hip + g.shoulder) * 0.5 + Point(-4.0 * k, 4.0 * k))
        moveTo(h.x, h.y)
        quadraticTo(mid.x, mid.y, s.x, s.y)
    }
    drawPath(back, jersey, style = Stroke(m.len(19.0 * k), cap = StrokeCap.Round))
    limb(m(g.shoulder), m(neck), m.len(8.0 * k), Ink.skin)
    drawHead(m(g.head), m.len(l.headR), helmet = Ink.orange)

    // Brazo
    limb(m(g.elbow), m(g.hand), m.len(6.4 * k), Ink.skin)
    limb(m(g.shoulder), m(g.elbow), m.len(7.4 * k), Ink.skin)
    limb(m(g.shoulder), m(g.shoulder + (g.elbow - g.shoulder) * 0.55), m.len(9.4 * k), lerp(jersey, Ink.navy, .14f))
    drawCircle(Ink.navy, m.len(4.0 * k), m(g.hand))
}

/** Cabeza de perfil mirando a la derecha, con casco opcional. */
fun DrawScope.drawHead(c: Offset, r: Float, helmet: Color?, happy: Boolean = true) {
    if (helmet == null) drawCircle(Ink.hair, r * 1.08f, c + Offset(-r * .1f, -r * .12f))
    drawCircle(Ink.skin, r, c)
    drawCircle(Ink.skinShade, r * .17f, c + Offset(-r * .12f, r * .12f))
    drawCircle(Ink.navy, r * .11f, c + Offset(r * .52f, -r * .02f))
    val mouth = Path().apply {
        moveTo(c.x + r * .34f, c.y + r * (if (happy) .40f else .55f))
        quadraticTo(c.x + r * .60f, c.y + r * (if (happy) .66f else .30f), c.x + r * .82f, c.y + r * (if (happy) .30f else .52f))
    }
    drawPath(mouth, Ink.navy, style = Stroke(r * .10f, cap = StrokeCap.Round))
    if (helmet != null) {
        val p = Path().apply {
            moveTo(c.x - r * 1.18f, c.y + r * .02f)
            cubicTo(c.x - r * 1.35f, c.y - r * 1.5f, c.x + r * .95f, c.y - r * 1.65f, c.x + r * 1.12f, c.y - r * .28f)
            quadraticTo(c.x, c.y - r * .42f, c.x - r * 1.18f, c.y + r * .02f)
            close()
        }
        drawPath(p, helmet)
        for (i in 0..2) {
            val x = c.x + r * (-.62f + i * .5f)
            drawLine(Ink.navy.copy(alpha = .45f), Offset(x, c.y - r * .62f), Offset(x + r * .22f, c.y - r * .95f), r * .13f, StrokeCap.Round)
        }
        drawLine(Ink.navy, Offset(c.x - r * .15f, c.y - r * .25f), Offset(c.x + r * .10f, c.y + r * .92f), r * .08f)
    }
}
