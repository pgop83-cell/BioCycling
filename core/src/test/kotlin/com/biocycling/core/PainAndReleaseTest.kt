package com.biocycling.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PainAndReleaseTest {
    @Test fun `hay una guia completa por cada zona`() {
        for (z in PainZone.entries) {
            val g = PainAdvisor.guide(z)
            assertTrue(z.name, g.fixes.isNotEmpty() && g.habits.isNotEmpty() && g.seeDoctor.isNotBlank() && g.sources.isNotEmpty())
        }
    }

    @Test fun `una senal de alarma siempre manda al medico`() {
        for (f in RedFlag.entries) assertTrue(PainAdvisor.triage(setOf(f)) != Triage.CONTINUE)
        assertEquals(Triage.URGENT, PainAdvisor.triage(setOf(RedFlag.LIMP, RedFlag.FEVER)))
        assertEquals(Triage.CONTINUE, PainAdvisor.triage(emptySet()))
    }

    @Test fun `cruza el dolor con el estudio de la bici`() {
        val r = rider(177.0, 83.0, 32)
        val low = FitEngine.compute(r, Bike("b", crankMm = 170.0, saddleHeightCm = 68.0), 2026)
        assertTrue(PainAdvisor.matches(PainAdvisor.guide(PainZone.KNEE_FRONT), low).single().startsWith("Altura del sillín"))
        assertTrue(PainAdvisor.matches(PainAdvisor.guide(PainZone.KNEE_BACK), low).isEmpty())
    }

    @Test fun `compara versiones por numeros`() {
        assertTrue(Releases.isNewer("1.10.0", "1.9.3"))
        assertTrue(Releases.isNewer("v2.0", "1.9.9"))
        assertFalse(Releases.isNewer("1.0.0", "1.0.0"))
        assertFalse(Releases.isNewer("1.0", "1.0.0"))
        assertFalse(Releases.isNewer("basura", "1.0.0"))
    }

    private fun json(tag: String, digest: String?, url: String = "https://github.com/pgop83-cell/BioCycling/releases/download/$tag/BioCycling.apk", extra: String = "") =
        """{"tag_name":"$tag","body":"Novedades","otro":1$extra,"assets":[{"name":"BioCycling.apk","size":5,"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$url"}]}"""

    @Test fun `solo ofrece actualizaciones nuevas y verificables`() {
        val ok = Releases.parse(json("v1.1.0", "sha256:ABCD"))
        assertNotNull(Releases.updateFor(ok, "1.0.0"))
        assertEquals("abcd", ok.apkSha256)
        assertNull(Releases.updateFor(ok, "1.1.0"))
        assertNull(Releases.updateFor(Releases.parse(json("v1.1.0", null)), "1.0.0"))
        assertNull(Releases.updateFor(Releases.parse(json("v1.1.0", "sha256:ab", "https://otro.sitio/x.apk")), "1.0.0"))
        assertNull(Releases.updateFor(Releases.parse(json("v1.1.0", "sha256:ab", extra = ",\"prerelease\":true")), "1.0.0"))
    }
}
