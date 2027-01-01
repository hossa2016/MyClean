package com.hossa.limpiafotos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class EditorNuevoTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun canal(c: Int, d: Int) = (c shr d) and 255

    /** Rayas inclinadas: si el relleno no continúa el dibujo, se nota. */
    private fun rayas(x: Int, y: Int) = if ((x + y) % 16 < 8) rgb(200, 180, 90) else rgb(60, 90, 150)

    private fun dif(a: Int, b: Int) = (0..16 step 8).maxOf { abs(canal(a, it) - canal(b, it)) }

    @Test
    fun borraUnObjetoYContinuaElDibujo() {
        val w = 160
        val hueco = BooleanArray(w * w) { (it % w - 80) * (it % w - 80) + (it / w - 75) * (it / w - 75) < 400 }
        val p = IntArray(w * w) { if (hueco[it]) rgb(255, 0, 0) else rayas(it % w, it / w) }
        val (dx, dy) = Relleno.buscar(p, w, w, hueco)!!
        val z = Borrado(0f, 0f, 1f, 1f, w, w, hueco, dx, dy)
        val s = p.copyOf()
        Relleno.aplicar(s, w, w, z)
        val dentro = hueco.indices.filter { hueco[it] }
        assertTrue("queda rojo", dentro.none { canal(s[it], 16) > 230 && canal(s[it], 8) < 60 })
        val bien = dentro.count { dif(s[it], rayas(it % w, it / w)) < 40 }
        assertTrue("solo $bien de ${dentro.size}", bien > dentro.size * .8)
        for (i in p.indices) if (dif(s[i], p[i]) > 30) {
            assertTrue("cambió lejos", (i % w - 80) * (i % w - 80) + (i / w - 75) * (i / w - 75) < 24 * 24)
        }
    }

    @Test
    fun elMismoBorradoSirveEnLaFotoGrande() {
        val w = 120
        val hueco = BooleanArray(w * w) { it % w in 50..70 && it / w in 40..70 }
        val chica = IntArray(w * w) { if (hueco[it]) rgb(0, 0, 0) else rgb(90 + it % w, 120, 200 - it / w) }
        val (dx, dy) = Relleno.buscar(chica, w, w, hueco)!!
        val g = w * 3
        val grande = IntArray(g * g) { val x = it % g / 3; val y = it / g / 3; if (hueco[y * w + x]) rgb(0, 0, 0) else rgb(90 + x, 120, 200 - y) }
        Relleno.aplicar(grande, g, g, Borrado(0f, 0f, 1f, 1f, w, w, hueco, dx, dy))
        for (y in 40..70) for (x in 50..70) assertTrue(dif(grande[(y * 3 + 1) * g + x * 3 + 1], rgb(90 + x, 120, 200 - y)) < 24)
    }

    @Test
    fun siNoQuedaDeDondeCopiarNoInventa() =
        assertNull(Relleno.buscar(IntArray(40 * 40), 40, 40, BooleanArray(1600) { it % 40 > 3 }))

    @Test
    fun acabadoPorFranjasDaIgualQueEntero() {
        val w = 90
        val h = 120
        val azar = Random(5)
        val p = IntArray(w * h) { rgb(azar.nextInt(256), azar.nextInt(256), azar.nextInt(256)) }
        val a = Acabado(
            Plano.de(p, w, h), Efectos(.5f, .4f, .6f, .3f, .4f, .3f, .5f, .6f),
            Colores(listOf(.5f, 0f, 0f, -.5f, 0f, 0f, 0f, 1f), List(8) { -.3f }, List(8) { .4f }),
        )
        val entera = IntArray(p.size)
        a.franja(p, h, 0, entera, h, w, 0, h)
        val m = a.margen(w, h)
        val partes = IntArray(p.size)
        for (y in 0 until h step 25) {
            val n = minOf(25, h - y)
            val de = maxOf(0, y - m)
            val hasta = minOf(h, y + n + m)
            val s = IntArray(n * w)
            a.franja(p.copyOfRange(de * w, hasta * w), hasta - de, y - de, s, n, w, y, h)
            s.copyInto(partes, y * w)
        }
        for (i in entera.indices) assertTrue("en $i", dif(entera[i], partes[i]) <= 2)
    }

    @Test
    fun cambiarUnColorNoTocaLosDemasNiLosGrises() {
        val p = intArrayOf(rgb(200, 30, 30), rgb(30, 60, 200), rgb(128, 128, 128), rgb(20, 20, 20))
        val s = IntArray(4)
        Acabado(Plano.de(p, 4, 1), Efectos(), Colores(viveza = listOf(-1f) + List(7) { 0f })).franja(p, 1, 0, s, 1, 4, 0, 1)
        assertTrue("el rojo queda gris", abs(canal(s[0], 16) - canal(s[0], 0)) < 6)
        for (i in 1..3) assertTrue("$i cambió", dif(s[i], p[i]) <= 1)
    }

    @Test
    fun elPincelAgregaYQuitaSoloDondePasa() {
        val plana = Plano.de(IntArray(100 * 100) { rgb(120, 120, 120) }, 100, 100)
        val m = Mascara(100, 100, FloatArray(10_000)).pintar(floatArrayOf(.2f, .5f, .8f, .5f), .1f, true, plana)
        assertTrue(m.en(.5f, .5f) > .9f && m.en(.5f, .9f) == 0f)
        val n = m.pintar(floatArrayOf(.5f, .5f), .1f, false, plana)
        assertTrue(n.en(.5f, .5f) < .1f && n.en(.25f, .5f) > .9f)
    }

    @Test
    fun quitarElFondoDejaTransparenteSoloElFondo() {
        val p = IntArray(64 * 64) { rgb(200, 100, 50) }
        val m = Mascara(64, 64, FloatArray(64 * 64) { if (it % 64 < 32) 1f else 0f })
        Fondos(Plano.de(p, 64, 64), m, ModoFondo.Sin, 1f, 0).franja(p, 64, 64, 0, 64, null)
        assertEquals(255, p[10 * 64 + 5] ushr 24)
        assertEquals(0, p[10 * 64 + 60] ushr 24)
    }

    @Test
    fun losEstilosSeGuardanYSeLeenIgual() {
        val e = Edicion(
            filtro = Filtro.Noche, fuerzaFiltro = .6f, ajustes = Ajustes(luz = .2f, bordes = .5f),
            colores = Colores(tono = List(8) { it / 10f }), efectos = Efectos(grano = .3f, franja = true, cx = .2f),
        )
        val s = EstiloMio.de("Mío 1", e)
        assertEquals(s, EstiloMio.leer(s.texto()))
        assertTrue(EstiloMio.leer(s.texto())!!.esIgual(e))
        for (malo in listOf("", "a|b", "Mío|NoExiste|1", "Mío|Vivo|1,2,x", s.texto().replace("0.6", "NaN"))) assertNull(EstiloMio.leer(malo))
    }

    @Test
    fun sinRetoqueLaCaraNoCambia() {
        val azar = Random(2)
        val w = 80
        val p = IntArray(w * w) { rgb(180 + azar.nextInt(20), 130 + azar.nextInt(20), 110) }
        fun elipse(cx: Float, cy: Float, r: Float) = FloatArray(40) { i ->
            val t = (i / 2) * Math.PI / 10
            if (i % 2 == 0) (cx + r * Math.cos(t)).toFloat() else (cy + r * Math.sin(t)).toFloat()
        }
        val vacio = FloatArray(0)
        val c = Cara(elipse(.5f, .5f, .35f), listOf(elipse(.4f, .4f, .05f), vacio), listOf(vacio, vacio), elipse(.5f, .7f, .08f), vacio)
        val b = Belleza(c, p, w, w, Marco01())
        val s = p.copyOf()
        b.aplicar(s, w, w, 0, w, Retrato())
        assertArrayEquals(p, s)
        b.aplicar(s, w, w, 0, w, Retrato(piel = 1f))
        fun varia(x: IntArray) = (35..45).flatMap { y -> (50..60).map { canal(x[y * w + it], 16) } }.let { l -> l.max() - l.min() }
        assertTrue("alisa", varia(s) < varia(p))
        assertEquals("no sale de la cara", p[0], s[0])
    }
}
