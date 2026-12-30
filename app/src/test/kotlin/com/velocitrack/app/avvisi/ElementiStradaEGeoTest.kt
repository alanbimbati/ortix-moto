package com.velocitrack.app.avvisi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class ElementiStradaEGeoTest {
    private fun gzip(testo: String) = ByteArrayOutputStream().also { GZIPOutputStream(it).use { g -> g.write(testo.toByteArray()) } }.toByteArray()

    @Test fun `dal file degli elementi della strada escono solo gli autovelox`() {
        val testo = "45.1\t9.2\tS\n45.11\t9.21\tC\n45.12\t9.22\tT\t90\n45.13\t9.23\tC\t45\nriga strana\n99.0\t9.0\tC\n\n"
        val trovati = ElementiStrada.autovelox(gzip(testo), "prova")
        assertEquals(2, trovati.size)
        assertEquals(45.11, trovati[0].lat, 1e-9); assertEquals(9.21, trovati[0].lon, 1e-9)
        assertTrue(trovati.all { it.tipo == Pericolo.Tipo.AUTOVELOX && it.id.startsWith("prova:") })
        assertEquals(2, trovati.map { it.id }.toSet().size)
    }

    @Test fun `un file che non e gzip da un elenco vuoto`() {
        assertTrue(ElementiStrada.autovelox("45.1\t9.2\tC\n".toByteArray(), "prova").isEmpty())
    }

    @Test fun `distanze e direzioni`() {
        assertEquals(111_195.0, Geo.distanzaM(45.0, 9.0, 46.0, 9.0), 50.0)
        assertEquals(0.0, Geo.rottaGradi(45.0, 9.0, 45.1, 9.0), 0.01)
        assertEquals(90.0, Geo.rottaGradi(45.0, 9.0, 45.0, 9.1), 0.1)
        assertEquals(180.0, Geo.rottaGradi(45.1, 9.0, 45.0, 9.0), 0.01)
        assertEquals(20.0, Geo.scarto(350.0, 10.0), 1e-9)
        assertEquals(180.0, Geo.scarto(0.0, 180.0), 1e-9)
    }

    @Test fun `direzioni e distanze a parole`() {
        assertEquals("nord", Geo.cardinale(350.0)); assertEquals("nord-est", Geo.cardinale(44.0))
        assertEquals("sud", Geo.cardinale(180.0)); assertEquals("ovest", Geo.cardinale(-90.0))
        assertEquals("pochi metri", Geo.distanzaAParole(8.0))
        assertEquals("320 m", Geo.distanzaAParole(318.0))
        assertEquals("1,4 km", Geo.distanzaAParole(1400.0))
        assertEquals("12 km", Geo.distanzaAParole(12_300.0))
    }
}
