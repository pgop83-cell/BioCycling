package com.biocycling.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

private const val YEAR = 2026

fun rider(height: Double, inseam: Double, age: Int, level: Level = Level.REGULAR, flex: Flexibility = Flexibility.MEDIUM, pains: Set<PainZone> = emptySet()) =
    Rider("r", "Prueba", YEAR - age, height, inseam, level = level, flexibility = flex, pains = pains)

class FitEngineTest {
    private val adult = rider(177.0, 83.0, 32, Level.ADVANCED)

    @Test fun `la altura de sillin de un adulto coincide con la regla de la entrepierna`() {
        val r = FitEngine.saddleHeight(83.0, 172.5, 32, Discipline.ROAD)
        assertEquals(73.3, r.target, 0.5)
        assertTrue(r.min < r.target && r.target < r.max)
    }

    @Test fun `el modelo de manillar reproduce las medidas de Holliday y Swart en adultos`() {
        val fit = FitEngine.compute(adult, Bike("b", crankMm = 172.5), YEAR)
        val g = fit.geometry
        // Alcance: 35,9 % de la estatura (33,8-38,8). Caída: 13 % de la altura del sillín (1,7-21,5).
        val reach = (g.bar.x - g.saddle.x) / 177.0 * 100
        val drop = (g.saddle.y - g.bar.y) / g.saddleHeightCm * 100
        assertTrue("alcance $reach", reach in 33.8..38.8)
        assertTrue("caída $drop", drop in 1.7..21.5)
    }

    @Test fun `un nino va mas erguido que un adulto que compite`() {
        val kid = FitEngine.compute(rider(132.0, 60.0, 9, Level.BEGINNER), Bike("b"), YEAR)
        val adultFit = FitEngine.compute(adult, Bike("b"), YEAR)
        assertTrue(kid.targets.trunk.target > adultFit.targets.trunk.target + 5)
        val kidDrop = kid.geometry.saddle.y - kid.geometry.bar.y
        assertTrue("caída infantil $kidDrop", kidDrop < 4)
    }

    @Test fun `mover el sillin 10 grados equivale a los centimetros medidos en laboratorio`() {
        // Priego Quesada 2016: unos 2,6-2,9 cm por cada 10°, incluida la compensación del tobillo.
        val up = FitEngine.saddleChangeForKnee(rider(178.0, 84.0, 30), 40.0, 30.0)
        assertTrue("$up", up in 1.8..3.0)
        assertTrue(FitEngine.saddleChangeForKnee(adult, 25.0, 35.0) < 0)
    }

    @Test fun `avisa de bielas demasiado largas en ninos`() {
        val fit = FitEngine.compute(rider(135.0, 62.0, 10), Bike("b", crankMm = 165.0), YEAR)
        assertEquals(Status.ADJUST, fit[Component.CRANK]!!.status)
        assertTrue(fit.warnings.any { "bielas" in it })
    }

    @Test fun `una bici ya ajustada no pide cambios`() {
        val base = FitEngine.compute(adult, Bike("b", crankMm = 165.0), YEAR)
        val g = base.geometry
        val setback = 0.103 * g.saddleHeightCm
        val bike = Bike("b", crankMm = 165.0, saddleHeightCm = g.saddleHeightCm, setbackCm = setback, noseToBarCm = g.bar.x + setback, dropCm = g.saddle.y - g.bar.y)
        val fit = FitEngine.compute(adult, bike, YEAR)
        for (c in listOf(Component.CRANK, Component.SADDLE_HEIGHT, Component.SETBACK, Component.REACH, Component.BAR_HEIGHT)) {
            assertEquals(c.name, Status.OK, fit[c]!!.status)
        }
    }

    @Test fun `indica el sentido correcto del cambio`() {
        val low = FitEngine.compute(adult, Bike("b", crankMm = 172.5, saddleHeightCm = 68.0, dropCm = 20.0, noseToBarCm = 70.0), YEAR)
        assertTrue(low[Component.SADDLE_HEIGHT]!!.action.startsWith("Sube"))
        assertTrue(low[Component.BAR_HEIGHT]!!.action.startsWith("Sube"))
        assertTrue(low[Component.REACH]!!.action.startsWith("Acerca"))
        val high = FitEngine.compute(adult, Bike("b", crankMm = 172.5, saddleHeightCm = 78.0), YEAR)
        assertTrue(high[Component.SADDLE_HEIGHT]!!.action.startsWith("Baja"))
    }

    @Test fun `el dolor lumbar y la poca flexibilidad suben el manillar`() {
        val normal = FitEngine.compute(adult, Bike("b"), YEAR).geometry
        val sore = FitEngine.compute(adult.copy(flexibility = Flexibility.LOW, pains = setOf(PainZone.LOWER_BACK)), Bike("b"), YEAR).geometry
        assertTrue(sore.bar.y > normal.bar.y + 2)
    }

    @Test fun `una talla razonable da una potencia razonable`() {
        // Cuadro de carretera de talla 54-56: stack 555 y reach 385.
        val fit = FitEngine.compute(adult, Bike("b", crankMm = 172.5, stackMm = 555.0, reachMm = 385.0), YEAR)
        assertEquals(fit[Component.STEM]!!.target, Status.OK, fit[Component.STEM]!!.status)
    }

    @Test fun `las medidas son coherentes en todas las tallas y edades`() {
        for (h in 95..200 step 5) for (d in Discipline.entries) for (l in Level.entries) {
            val age = when { h < 115 -> 5; h < 145 -> 10; h < 165 -> 14; else -> 30 }
            val r = rider(h.toDouble(), h * 0.465, age, l)
            val fit = FitEngine.compute(r, Bike("b", discipline = d), YEAR)
            val g = fit.geometry
            val all = listOf(g.bar, g.hand, g.hip, g.shoulder, g.elbow, g.knee, g.ankle, g.head)
            assertTrue("$h $d", all.all { it.x.isFinite() && it.y.isFinite() })
            assertTrue("sillín $h", g.saddleHeightCm / h in 0.36..0.44)
            assertTrue("alcance $h $d $l ${(g.bar.x - g.saddle.x) / h}", (g.bar.x - g.saddle.x) / h in 0.24..0.44)
            assertTrue("rodilla delante $h", g.knee.x > g.hip.x)
            assertTrue("caída $h $d ${g.saddle.y - g.bar.y}", abs(g.saddle.y - g.bar.y) < 0.13 * h)
        }
    }

    @Test fun `valida medidas imposibles`() {
        assertTrue(RiderValidator.problems(2015, 140.0, 95.0, null, YEAR).isNotEmpty())
        assertTrue(RiderValidator.problems(2015, 140.0, 65.0, 53.0, YEAR).isEmpty())
    }

    @Test fun `en crecimiento pide medir cada tres meses`() {
        val kid = rider(140.0, 65.0, 11).copy(measuredOnEpochDay = 1000)
        assertTrue(kid.needsRemeasure(1090, YEAR))
        assertTrue(!kid.needsRemeasure(1089, YEAR))
        assertTrue(!adult.copy(measuredOnEpochDay = 1000).needsRemeasure(1090, YEAR))
    }
}
