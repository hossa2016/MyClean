package com.hossa.limpiafotos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class ReveladoTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun revelar(p: IntArray, w: Int, h: Int, a: Ajustes, t: Tinte? = null): IntArray =
        IntArray(p.size).also { Revelado.franja(p, h, 0, it, h, w, 0, h, a, t, 1f, Revelado.curva(a)) }

    @Test
    fun sinAjustesNoCambiaNada() {
        val azar = Random(3)
        val p = IntArray(64 * 64) { azar.nextInt() or (0xFF shl 24) }
        val r = revelar(p, 64, 64, Ajustes())
        for (i in p.indices) for (c in 0..16 step 8) {
            assertTrue(abs(((p[i] shr c) and 255) - ((r[i] shr c) and 255)) <= 1)
        }
    }

    @Test
    fun laCurvaNuncaInvierteTonos() {
        val v = listOf(-1f, -.5f, 0f, .5f, 1f)
        for (l in v) for (c in v) for (s in v) for (h in v) {
            val k = Revelado.curva(Ajustes(luz = l, contraste = c, sombras = s, luces = h), 256)
            for (i in 1 until k.size) assertTrue("$l $c $s $h en $i", k[i] >= k[i - 1] - 1e-4f)
        }
    }

    @Test
    fun porFranjasDaIgualQueEntera() {
        val w = 50
        val h = 60
        val azar = Random(9)
        val p = IntArray(w * h) { azar.nextInt() or (0xFF shl 24) }
        val a = Ajustes(luz = .3f, nitidez = .8f, bordes = .5f, color = .4f)
        val entera = revelar(p, w, h, a)
        val partes = IntArray(p.size)
        var y = 0
        while (y < h) {
            val filas = minOf(17, h - y)
            val desde = maxOf(0, y - 2)
            val hasta = minOf(h, y + filas + 2)
            val s = IntArray(filas * w)
            Revelado.franja(
                p.copyOfRange(desde * w, hasta * w), hasta - desde, y - desde, s, filas, w, y, h, a, null, 0f,
                Revelado.curva(a),
            )
            s.copyInto(partes, y * w)
            y += filas
        }
        assertArrayEquals(entera, partes)
    }

    @Test
    fun blancoYNegroQuitaElColor() {
        val r = revelar(intArrayOf(rgb(200, 40, 90)), 1, 1, Filtro.Grises.ajustes)[0]
        assertEquals((r shr 16) and 255, r and 255)
    }

    @Test
    fun automaticoAclaraLoOscuroYQuitaElAmarillo() {
        val azar = Random(1)
        val oscura = IntArray(4000) { val v = azar.nextInt(10, 90); rgb(v, v, v) }
        val a = Revelado.automatico(oscura)
        assertTrue(a.luz > .2f && a.sombras > 0f && a.contraste > .1f)
        val amarilla = IntArray(4000) { val v = azar.nextInt(80, 170); rgb(v + 25, v + 10, v - 15) }
        assertTrue(Revelado.automatico(amarilla).calidez < 0f)
        val clara = IntArray(4000) { val v = azar.nextInt(170, 255); rgb(v, v, v) }
        assertTrue(Revelado.automatico(clara).luz < 0f)
    }

    @Test
    fun quitaUnaManchaSobreUnDegradado() {
        val w = 200
        fun fondo(x: Int, y: Int) = rgb(80 + x / 3, 100 + y / 3, 150)
        val p = IntArray(w * w) { i ->
            val x = i % w
            val y = i / w
            if ((x - 100) * (x - 100) + (y - 90) * (y - 90) < 64) rgb(20, 10, 10) else fondo(x, y)
        }
        val (dx, dy) = Revelado.buscarParche(p, w, w, 100, 90, 12)!!
        Revelado.tapar(p, w, w, 100, 90, 12, dx, dy)
        for (y in 75..105) for (x in 85..115) for (c in 0..16 step 8) {
            val d = abs(((p[y * w + x] shr c) and 255) - ((fondo(x, y) shr c) and 255))
            assertTrue("$x,$y difiere $d", d <= 8)
        }
    }

    @Test
    fun elRecorteRespetaLimitesYProporcion() {
        val m = Marco01().estirar(3, .5f, .9f, .8f)
        assertEquals(.8f, m.ancho / m.alto, .001f)
        assertTrue(m.x1 <= 1f && m.y1 <= 1f)
        assertEquals(Marco01(.5f, .5f, 1f, 1f), Marco01(0f, 0f, .5f, .5f).mover(2f, 2f))
        val c = Marco01.centrado(.5f)
        assertEquals(.25f, c.x0, .001f)
        assertEquals(1f, c.alto, .001f)
    }
}
