package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MontajeTest {
    @Test
    fun laDuracionEsSiempreFotosPorSegundos() {
        for (n in listOf(2, 7, 50)) for (s in listOf(1L, 3L, 10L)) for (f in listOf(true, false)) {
            val m = Montaje(n, s * 1_000_000, fundir = f)
            assertEquals(n * s * 1_000_000, m.totalUs)
            // Empieza en la primera, termina en la última, y cada una aparece en orden.
            assertEquals(0, m.en(0).a)
            assertEquals(n - 1, m.en(m.totalUs - 1).let { if (it.b >= 0) it.b else it.a })
            assertEquals((0 until n).toList(), (0 until n).map { m.en(it * m.porFotoUs + m.porFotoUs / 2).a })
        }
    }

    @Test
    fun elFundidoEsContinuoYNoUnCorte() {
        val m = Montaje(4, 2_000_000)
        /** Cuánto se ve de la foto [i] en ese instante. */
        fun peso(i: Int, t: Long) = m.en(t).let { q -> if (q.b == i) q.mezcla else if (q.a == i) 1 - (if (q.b >= 0) q.mezcla else 0f) else 0f }
        for (i in 0 until 4) for (t in 0 until m.totalUs step 33_333) {
            assertTrue("salto en $t", abs(peso(i, t + 33_333) - peso(i, t)) < .12f || t + 33_333 >= m.totalUs)
        }
        assertEquals(.5f, peso(1, 2_000_000), .02f)
        // Sin fundido sí es un corte.
        val seco = m.copy(fundir = false)
        assertEquals(0, seco.en(1_999_999).a)
        assertEquals(1, seco.en(2_000_000).a)
        for (t in 0 until seco.totalUs step 10_000) assertEquals(-1, seco.en(t).b)
    }

    @Test
    fun elAcercamientoCreceSinSaltosYNuncaRecorta() {
        val m = Montaje(3, 3_000_000)
        fun escala(i: Int, t: Long) = m.en(t).let { if (it.a == i) it.escalaA else if (it.b == i) it.escalaB else null }
        for (i in 0..2) {
            var antes: Float? = null
            for (t in 0 until m.totalUs step 20_000) {
                val e = escala(i, t) ?: continue
                assertTrue(e <= 1f)
                antes?.let { assertTrue("foto $i en $t", e >= it && e - it < .01f) }
                antes = e
            }
        }
        for (t in 0 until m.totalUs step 50_000) assertEquals(1f, m.copy(acercar = false).en(t).escalaA, 0f)
    }

    @Test
    fun repartirDuraLoMismoQueLaCancion() {
        for ((tramo, n) in listOf(214_337L to 23, 30_000L to 2, 61_001L to 50)) {
            val m = Montaje(n, Montaje.repartir(tramo * 1000, n))
            assertTrue("$tramo entre $n", abs(m.totalUs - tramo * 1000) < 1000)
        }
        // Una canción muy corta no deja fotos de un parpadeo, y una muy larga tiene tope.
        assertEquals(50_000_000L, Montaje(50, Montaje.repartir(10_000_000, 50)).totalUs)
        assertTrue(Montaje(2, Montaje.repartir(3_600_000_000, 2)).totalUs <= Montaje.MAXIMO_TOTAL_US)
    }

    @Test
    fun laMusicaBajaEnLosDosUltimosSegundosYSeRepite() {
        val total = 20_000_000L
        assertEquals(1f, Montaje.volumen(0, total), 0f)
        assertEquals(1f, Montaje.volumen(18_000_000, total), 0f)
        assertEquals(.5f, Montaje.volumen(19_000_000, total), .001f)
        assertEquals(0f, Montaje.volumen(total, total), 0f)
        // Canción de 10 s que empieza en el 4: dura 6 y vuelve al 4, no al principio.
        assertEquals(4000, Montaje.enCancion(0, 4000, 10_000))
        assertEquals(9999, Montaje.enCancion(5999, 4000, 10_000))
        assertEquals(4000, Montaje.enCancion(6000, 4000, 10_000))
        assertEquals(4500, Montaje.enCancion(12_500, 4000, 10_000))
    }

    @Test
    fun todaFotoCabeEnteraYSinDeformar() {
        for (f in FormatoVideo.entries) for ((fw, fh) in listOf(3000 to 4000, 4000 to 3000, 1080 to 1920, 500 to 500, 9000 to 900)) {
            val r = Montaje.encajar(fw, fh, f.ancho.toFloat(), f.alto.toFloat(), 1f)
            assertTrue(r[0] >= -.01f && r[1] >= -.01f && r[2] <= f.ancho + .01f && r[3] <= f.alto + .01f)
            assertEquals(fw / fh.toFloat(), (r[2] - r[0]) / (r[3] - r[1]), .02f)
            assertTrue("llena un lado", abs(r[2] - r[0] - f.ancho) < .1f || abs(r[3] - r[1] - f.alto) < .1f)
        }
    }

    @Test
    fun conUnTituloSoloSobreLaPrimera() {
        val m = Montaje(3, 3_000_000)
        assertEquals(1f, m.en(0).titulo, 0f)
        for (t in 2_600_000 until m.totalUs step 100_000) assertEquals(0f, m.en(t).titulo, 0f)
    }
}
