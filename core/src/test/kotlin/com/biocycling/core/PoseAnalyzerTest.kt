package com.biocycling.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Ciclista sintético: el pie recorre un círculo y la rodilla sale por cinemática inversa. */
private class FakeCyclist(
    val saddleUp: Double,
    val facing: Int = 1,
    val rpm: Double = 80.0,
    val fps: Double = 25.0,
    val noise: Double = 0.0,
    val roll: Double = 0.0,
    val elbowFlex: Double = 20.0,
    val sideways: Double = 0.0,
) {
    val thigh = 200.0
    val shank = 200.0
    val crank = 82.0
    val hip = Point(-105.0, -saddleUp)
    private val rnd = Random(7)

    fun trueKneeBdc(): Double = solve(PI / 2).first

    /** Ángulo 0 = biela horizontal hacia delante; PI/2 = pedal abajo (y hacia abajo). */
    private fun solve(a: Double): Pair<Double, Map<Joint, Point>> {
        val pedal = Point(crank * cos(a), crank * sin(a))
        val heel = pedal + Point(-60.0, -8.0)
        val toe = heel + (pedal - heel) * (1 / 0.75)
        val ankle = pedal + Point(-48.0, -36.0)
        val d = (ankle - hip).length()
        val c = ((thigh * thigh + d * d - shank * shank) / (2 * thigh * d)).coerceIn(-1.0, 1.0)
        val dir = atan2(ankle.y - hip.y, ankle.x - hip.x) - acos(c)
        val knee = hip + Point(thigh * cos(dir), thigh * sin(dir))
        val tr = 45 * PI / 180
        val sh = hip + Point(235 * cos(tr), -235 * sin(tr))
        val ad = (180 - 45 - 90) * PI / 180
        val elbow = sh + Point(150 * cos(ad + 0.17), 150 * sin(ad + 0.17))
        val fd = ad + 0.17 - elbowFlex * PI / 180
        val wrist = elbow + Point(130 * cos(fd), 130 * sin(fd))
        val flex = 180 - Geometry.angle(hip, knee, ankle)
        return flex to mapOf(Joint.HIP to hip, Joint.KNEE to knee, Joint.ANKLE to ankle, Joint.HEEL to heel, Joint.TOE to toe, Joint.SHOULDER to sh, Joint.ELBOW to elbow, Joint.WRIST to wrist)
    }

    fun frame(a: Double, t: Long): PoseFrame {
        val j = solve(a).second
        val out = MutableList(33) { Landmark(0.0, 0.0, 0.1) }
        for ((k, p) in j) {
            val n = Point((rnd.nextDouble() - .5) * noise, (rnd.nextDouble() - .5) * noise)
            val q = (Point(p.x * facing, p.y).rotate(roll) + n) + Point(640.0, 700.0)
            out[k.right] = Landmark(q.x, q.y, 0.95)
            out[k.left] = Landmark(q.x + sideways, q.y, 0.3)
        }
        return PoseFrame(t, out)
    }

    fun video(seconds: Double = 12.0) = (0 until (seconds * fps).toInt()).map { i ->
        val t = i / fps
        frame(-1.0 + 2 * PI * rpm / 60 * t, (t * 1000).toLong())
    }
}

class PoseAnalyzerTest {
    private val year = 2026
    private val rider = rider(175.0, 82.0, 30)
    private val targets = FitEngine.postureTargets(rider, Discipline.ROAD, year)
    private val analyzer = PoseAnalyzer(rider, null, targets, year)

    @Test fun `mide la rodilla con el pedal abajo con menos de 2 grados de error y ruido real`() {
        for (up in listOf(300.0, 310.0, 325.0)) for (facing in listOf(1, -1)) {
            val c = FakeCyclist(up, facing, noise = 6.0)
            val r = analyzer.analyze(c.video())
            assertEquals("sillín $up", c.trueKneeBdc(), r[Metric.KNEE_BDC]!!.value, 2.0)
            assertEquals(facing, r.facing)
            assertFalse(r.leftSide)
            assertTrue(r.quality.problems.toString(), r.quality.reliable)
        }
    }

    @Test fun `calcula cadencia tronco y codo`() {
        val r = analyzer.analyze(FakeCyclist(310.0, rpm = 72.0).video(15.0))
        assertEquals(72.0, r[Metric.CADENCE]!!.value, 1.5)
        assertEquals(45.0, r[Metric.TRUNK]!!.value, 0.5)
        assertEquals(20.0, r[Metric.ELBOW]!!.value, 0.5)
    }

    @Test fun `corrige la inclinacion del movil`() {
        val r = analyzer.analyze(FakeCyclist(310.0, roll = 6.0).video(), rollDeg = 6.0)
        assertEquals(45.0, r[Metric.TRUNK]!!.value, 0.5)
    }

    @Test fun `sillin bajo pide subir y sillin alto pide bajar`() {
        val low = analyzer.analyze(FakeCyclist(255.0).video())
        assertTrue(low[Metric.KNEE_BDC]!!.value > 46)
        assertTrue(low.corrections.any { it.title.startsWith("Sube el sillín 0,5") })
        val high = analyzer.analyze(FakeCyclist(340.0).video())
        assertTrue(high[Metric.KNEE_BDC]!!.value < 30)
        assertTrue(high.corrections.any { it.title.startsWith("Baja el sillín") })
    }

    @Test fun `codos bloqueados dan un consejo de postura`() {
        val r = analyzer.analyze(FakeCyclist(310.0, elbowFlex = 2.0).video())
        assertTrue(r.corrections.toString(), r.corrections.any { it.title == "Suelta los codos" })
    }

    @Test fun `rechaza grabaciones que no son de lado o sin pedaleo`() {
        // Sillín claramente alto, pero mal grabado: no debe proponer moverlo.
        val oblique = analyzer.analyze(FakeCyclist(340.0, sideways = 160.0).video())
        assertFalse(oblique.quality.reliable)
        assertEquals(listOf("Repite la grabación"), oblique.corrections.map { it.title })
        val c = FakeCyclist(310.0)
        val still = analyzer.analyze((0 until 200).map { c.frame(PI / 2, it * 40L) })
        assertFalse(still.quality.reliable)
        assertEquals(null, still[Metric.KNEE_BDC])
        assertFalse(analyzer.analyze(emptyList()).quality.reliable)
    }

    @Test fun `la foto usa el rango estatico`() {
        val c = FakeCyclist(325.0)
        val r = analyzer.analyze(listOf(c.frame(PI / 2, 0)), isStatic = true)
        assertEquals(targets.kneeBdcStatic, r[Metric.KNEE_BDC]!!.range)
        assertEquals(c.trueKneeBdc(), r[Metric.KNEE_BDC]!!.value, 0.1)
        assertTrue(r.quality.reliable)
        // Con el pedal delante la rodilla va doblada aunque el sillín esté bien.
        val forward = analyzer.analyze(listOf(c.frame(0.0, 0)), isStatic = true)
        assertFalse(forward.quality.reliable)
        assertEquals(null, forward.corrections.single().component)
    }

    @Test fun `mover un punto a mano recalcula el informe`() {
        val r = analyzer.analyze(FakeCyclist(310.0).video())
        val k = r.keyFrames.first { it.moment == KeyMoment.BOTTOM }
        val knee = k.joints.getValue(Joint.KNEE)
        val moved = k.copy(joints = k.joints + (Joint.KNEE to knee + Point(25.0, 0.0)))
        val again = analyzer.applyManual(r, moved)
        assertTrue(again[Metric.KNEE_BDC]!!.value > r[Metric.KNEE_BDC]!!.value + 5)
        assertEquals(r[Metric.CADENCE]!!.value, again[Metric.CADENCE]!!.value, 0.0)
        val back = analyzer.applyManual(again, k)
        assertEquals(r[Metric.KNEE_BDC]!!.value, back[Metric.KNEE_BDC]!!.value, 1e-6)
    }
}
