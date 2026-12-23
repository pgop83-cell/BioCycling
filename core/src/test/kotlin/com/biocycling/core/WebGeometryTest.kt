package com.biocycling.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebGeometryTest {
    private fun page(vararg rows: String, extra: List<List<List<String>>> = emptyList()) =
        PageContent("https://www.orbea.com/x", "Orca", listOf(rows.map { it.split("|") }) + extra)

    @Test fun `lee la tabla de Orbea con sus nombres`() {
        val g = WebGeometryReader.read(
            page(
                "Talla|47|49|51", "1. Tubo del sillín (C-T)|440|460|480", "2. Tubo superior (efectivo)|510,3|522,7|535,9", "8. Ángulo frontal|71|71.5|72.2",
                "9. Ángulo del sillín|74.5|74|73.7", "12. Largo del cuadro|370|375|380", "13. Altura del cuadro|506|515|533",
                extra = listOf(listOf(listOf("Talla", "47", "49", "51"), listOf("Altura", "155-160", "160-166", "167-172"))),
            ),
        )!!
        assertEquals(listOf("47", "49", "51"), g.sizes.map { it.name })
        assertEquals(506.0, g.sizes[0].stackMm!!, 0.0)
        assertEquals(370.0, g.sizes[0].reachMm!!, 0.0)
        assertEquals(74.5, g.sizes[0].seatAngle!!, 0.0)
        assertEquals(71.0, g.sizes[0].headAngle!!, 0.0)
        assertEquals(166.0, g.sizes[1].heightMax!!, 0.0)
        assertEquals("orbea.com", g.site)
    }

    @Test fun `lee tablas con una talla por fila y en centimetros`() {
        val g = WebGeometryReader.read(page("Size|Seat Tube|Head tube angle|Stack|Reach", "47cm|42.4|72.1|50.7|37.3", "50cm|45.3|72.1|52.1|37.8"))!!
        assertEquals(507.0, g.sizes[0].stackMm!!, 0.01)
        assertEquals(453.0, g.sizes[1].seatTubeMm!!, 0.01)
        assertEquals(72.1, g.sizes[1].headAngle!!, 0.01)
    }

    @Test fun `lee paginas hechas con cajas en vez de tablas`() {
        val g = WebGeometryReader.read(PageContent("https://a.com", "", lines = listOf("Geometry", "Size", "S", "M", "L", "Stack", "541", "558", "577", "Reach", "mm", "375", "380", "384", "Head angle", "71.8°", "72.5°", "72.5°")))!!
        assertEquals(listOf(541.0, 558.0, 577.0), g.sizes.map { it.stackMm })
        assertEquals(384.0, g.sizes[2].reachMm!!, 0.0)
        assertEquals(71.8, g.sizes[0].headAngle!!, 0.0)
    }

    @Test fun `rechaza datos falsos o que no cuadran`() {
        assertNull(WebGeometryReader.read(page("Size|XS|S|M|L", "Stack|609|509|533|705", "Reach|431|391|359|433")))
        assertNull(WebGeometryReader.read(page("Size|XS", "Stack|517", "Reach|376", "Effective top tube|600", "Seat tube angle|74.5")))
        assertNull(WebGeometryReader.read(PageContent("https://a.com", "Nada")))
    }

    @Test fun `prefiere la web de la marca y descarta las que no valen`() {
        val r = LinkRanker.rank(
            listOf(
                PageLink("https://www.youtube.com/watch", "Conor WRC review"), PageLink("https://tienda.com/conor-wrc-pro", "Conor WRC Pro oferta"),
                PageLink("https://conorbikes.com/es/wrc-pro", "Conor WRC Pro geometría"), PageLink("https://geometrygeeks.bike/conor", "Conor WRC Pro"), PageLink("http://conorbikes.com/x", "Conor"),
            ),
            "Conor", "WRC Pro",
        )
        assertEquals(listOf("https://conorbikes.com/es/wrc-pro", "https://tienda.com/conor-wrc-pro"), r.map { it.url })
        assertTrue(LinkRanker.mentions("Conor WRC Pro 2026", "conor", "wrc pro"))
        assertTrue(!LinkRanker.mentions("Orbea Orca", "conor", "wrc pro"))
    }

    @Test fun `entiende lo que devuelve leer_pagina en un navegador de verdad`() {
        // Salida copiada de Chromium con una página que pinta la tabla después de cargar.
        val raw = """{"url":"https://conorbikes.com/wrc","title":"Conor WRC Junior","tables":[[["Talla","XS","S"],["Tubo del sillín","400","430"],["Ángulo de dirección","71°","71,5°"],["Stack","500","520"],["Reach","360 mm","370 mm"],["Altura del ciclista","140-152","152-162"]]],"lines":["Conor WRC Junior","Talla"]}"""
        val g = WebGeometryReader.read(kotlinx.serialization.json.Json.decodeFromString<PageContent>(raw))!!
        assertEquals(listOf("XS", "S"), g.sizes.map { it.name })
        assertEquals(370.0, g.sizes[1].reachMm!!, 0.0)
        assertEquals(152.0, g.sizes[1].heightMin!!, 0.0)
        assertEquals(71.5, g.sizes[1].headAngle!!, 0.0)
        val kid = rider(148.0, 69.0, 12)
        assertEquals("XS", SizeAdvisor.evaluate(kid, BikeModel("Conor", "WRC", Discipline.ROAD, g.url, true, g.sizes), 2026).single { it.match == SizeMatch.BEST }.size.name)
    }
}
