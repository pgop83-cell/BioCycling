package com.biocycling.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val YEAR = 2026

class CatalogTest {
    private fun model(name: String) = Catalog.models.first { "${it.brand} ${it.model}" == name }
    private fun best(r: Rider, name: String) = SizeAdvisor.evaluate(r, model(name), YEAR).firstOrNull { it.match == SizeMatch.BEST }?.size?.name

    @Test fun `el catalogo es coherente`() {
        assertTrue(Catalog.models.size >= 60)
        for (m in Catalog.models) {
            val id = "${m.brand} ${m.model}"
            assertTrue(id, m.sizes.isNotEmpty() && m.source.startsWith("https://"))
            assertEquals(id, m.sizes.size, m.sizes.map { it.name }.distinct().size)
            if (m.sizes.any { it.hasGeometry }) assertTrue(id, GeometryCheck.plausible(m.sizes))
            m.sizes.zipWithNext().forEach { (a, b) -> if (a.heightMax != null && b.heightMax != null) assertTrue("$id ${b.name}", b.heightMax > a.heightMax) }
            m.sizes.forEach { s ->
                assertTrue("$id ${s.name}", s.crankMm == null || s.crankMm in 100.0..180.0)
                assertTrue("$id ${s.name}", s.barMm == null || s.barMm in 330.0..800.0)
                assertTrue("$id ${s.name}", s.stemMm == null || s.stemMm in 30.0..130.0)
            }
        }
        assertEquals(Catalog.models.size, Catalog.models.map { it.brand + it.model }.distinct().size)
    }

    @Test fun `busca sin acentos ni orden`() {
        assertEquals("Émonda", Catalog.search("emonda trek").single().model)
        assertTrue(Catalog.search("orbea").size >= 5)
        assertTrue(Catalog.search("zzz").isEmpty())
    }

    @Test fun `elige la talla del fabricante`() {
        assertEquals("53", best(rider(176.0, 82.0, 30), "Orbea Orca"))
        assertEquals("M", best(rider(175.0, 81.0, 30), "Giant TCR Advanced"))
        assertEquals("Única", best(rider(130.0, 59.0, 9), "Orbea Kimu 24"))
        // Sin guía de alturas decide la geometría, y sale una talla del medio.
        val s = best(rider(176.0, 82.0, 30), "Scott Addict")
        assertTrue("$s", s in listOf("52", "54", "56"))
    }

    @Test fun `una bici de adulto nunca sale como talla de un nino`() {
        for (h in 105..145 step 5) for (m in Catalog.models.filter { !it.kids && it.model != "Marlin" }) {
            val b = best(rider(h.toDouble(), h * 0.46, 10), "${m.brand} ${m.model}")
            // Solo las tallas mínimas, desde 144 cm, admiten a alguien así.
            assertTrue("$h ${m.brand} ${m.model} $b", b == null || h == 145)
        }
    }

    @Test fun `una bici de su talla, tal como sale de la tienda, no asusta`() {
        val r = rider(177.0, 83.0, 32)
        for (m in Catalog.models.filter { !it.kids }) {
            val s = SizeAdvisor.evaluate(r, m, YEAR).first { it.match == SizeMatch.BEST }.size
            val fit = FitEngine.compute(r, Bike("b", discipline = m.discipline).withSize(s, ""), YEAR)
            assertTrue("${m.brand} ${m.model}", fit.recommendations.none { it.status == Status.ADJUST })
        }
    }

    @Test fun `un nino en una bici de adulto sale grande y con riesgos`() {
        val kid = rider(140.0, 64.0, 11)
        assertTrue(SizeAdvisor.evaluate(kid, model("Orbea Orca"), YEAR).all { it.match == SizeMatch.BIG })
        val bike = Bike("b").withSize(model("Orbea Orca").sizes.first(), "x")
        val risks = RiskAdvisor.risks(FitEngine.compute(kid, bike, YEAR))
        assertTrue(risks.any { it.component == Component.FRAME && PainZone.NECK in it.zones })
        assertTrue(risks.any { it.component == Component.CRANK && PainZone.KNEE_FRONT in it.zones })
    }

    @Test fun `el riesgo va en el mismo sentido que el desajuste`() {
        val r = rider(177.0, 83.0, 32)
        fun of(b: Bike) = RiskAdvisor.risks(FitEngine.compute(r, b, YEAR)).single()
        val low = of(Bike("b", saddleHeightCm = 68.0))
        assertTrue(low.title, "bajo" in low.title && PainZone.KNEE_FRONT in low.zones && PainZone.KNEE_BACK !in low.zones)
        val high = of(Bike("b", saddleHeightCm = 78.0))
        assertTrue(high.title, "alto" in high.title && PainZone.KNEE_BACK in high.zones && PainZone.KNEE_FRONT !in high.zones)
        val far = of(Bike("b", noseToBarCm = 65.0))
        assertTrue(far.title, "lejos" in far.title && PainZone.NECK in far.zones)
        assertTrue(RiskAdvisor.risks(FitEngine.compute(r, Bike("b"), YEAR)).isEmpty())
    }

    @Test fun `la potencia de serie se compara con la calculada`() {
        val r = rider(177.0, 83.0, 32)
        val s = model("Orbea Orca").sizes.first { it.name == "53" }
        val need = SizeAdvisor.stemFit(r, s, Discipline.ROAD, YEAR)!!.lengthMm
        val fit = FitEngine.compute(r, Bike("b").withSize(s, "").withCurrent(Component.STEM, need + 40), YEAR)[Component.STEM]!!
        assertEquals(Status.ADJUST, fit.status)
        assertTrue(fit.delta!! < 0)
    }

    @Test fun `cambiar de talla borra lo medido y conservarla no`() {
        val (a, b) = model("Orbea Orca").sizes
        val bike = Bike("b").withSize(a, "x").withCurrent(Component.SADDLE_HEIGHT, 70.0).withCurrent(Component.CRANK, 160.0)
        assertTrue(Component.CRANK !in bike.stock && Component.STEM in bike.stock)
        assertEquals(70.0, bike.withSize(a, "x").saddleHeightCm!!, 0.0)
        assertEquals(null, bike.withSize(b, "x").saddleHeightCm)
    }

    @Test fun `el plan da un numero exacto para la talla elegida`() {
        val r = rider(177.0, 83.0, 32)
        fun plan(size: String, edit: Bike.() -> Bike = { this }) =
            Bike("b").withSize(model("Orbea Orca").sizes.first { it.name == size }, "").edit().let { b -> Plan.steps(FitEngine.compute(r, b, YEAR), b).associate { it.component to it.text } }
        val own = plan("53")
        assertEquals("Talla 53. Es la suya.", own[Component.FRAME])
        assertTrue(own[Component.STEM]!!, own[Component.STEM]!!.startsWith("Deja la potencia de 100 mm. Debajo, "))
        val big = plan("57")
        assertTrue(big[Component.FRAME]!!, "grande" in big[Component.FRAME]!!)
        assertTrue(big[Component.STEM]!!, big[Component.STEM]!!.startsWith("Primero la talla"))
        val wrong = Bike("b").withSize(model("Orbea Orca").sizes.first { it.name == "57" }, "").copy(brand = "Orbea", model = "Orca")
        assertEquals("53", Plan.bestSize(r, wrong, YEAR))
        val low = plan("53") { withCurrent(Component.SADDLE_HEIGHT, 70.0) }
        assertTrue(low[Component.SADDLE_HEIGHT]!!, low[Component.SADDLE_HEIGHT]!!.matches(Regex("Sube el sillín [\\d,]+ cm: de 70 a [\\d,]+ cm\\.")))
    }

    @Test fun `todos los modelos tienen tallas con algun dato para decidir`() {
        for (m in Catalog.models) assertTrue(m.model, m.sizes.all { it.hasGeometry || it.hasHeights || it.inseamMin != null || it.crankMm != null })
    }

    @Test fun `reconoce modelos escritos a mano`() {
        assertEquals("Orca", Catalog.match("orbea", "Orca M30 talla 53")?.model)
        assertEquals("MX 24 Team Disc", Catalog.match("Orbea", "mx 24 team disc")?.model)
        assertEquals(null, Catalog.match("Conor", "WRC"))
    }
}
