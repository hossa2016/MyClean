package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ParecidoTest {
    private val w = 180
    private val h = 160

    /** Escena inventada: manchas de color suaves que dependen de la semilla. */
    private fun escena(semilla: Int, dx: Int = 0, brillo: Int = 0, ruido: Int = 0): IntArray {
        val azar = Random(semilla)
        val nodos = Array(3) { IntArray(8 * 8) { azar.nextInt(20, 235) } }
        val grano = Random(semilla * 31 + dx + brillo)
        return IntArray(w * h) { i ->
            val x = ((i % w) + dx).coerceIn(0, w - 1) * 6.99 / w
            val y = (i / w) * 6.99 / h
            val xi = x.toInt()
            val yi = y.toInt()
            val fx = x - xi
            val fy = y - yi
            var color = 0xFF
            for (c in 0..2) {
                val n = nodos[c]
                val v = (n[yi * 8 + xi] * (1 - fx) + n[yi * 8 + xi + 1] * fx) * (1 - fy) +
                    (n[yi * 8 + 8 + xi] * (1 - fx) + n[yi * 8 + 9 + xi] * fx) * fy
                val r = if (ruido > 0) grano.nextInt(-ruido, ruido + 1) else 0
                color = (color shl 8) or (v.toInt() + brillo + r).coerceIn(0, 255)
            }
            color
        }
    }

    private fun huella(id: Long, momento: Long, p: IntArray) = Parecido.huella(id, momento, p, w, h)!!

    @Test
    fun rafagaQuedaEnUnGrupo() {
        val fotos = listOf(
            huella(1, 0, escena(7)),
            huella(2, 1000, escena(7, dx = 3, ruido = 8)),
            huella(3, 2000, escena(7, brillo = 10, ruido = 8)),
            huella(4, 3000, escena(8)),
        )
        assertEquals(listOf(listOf(1L, 2L, 3L)), Parecido.agrupar(fotos))
    }

    @Test
    fun fotosDistintasNoSeJuntan() {
        val fotos = (1..400).map { huella(it.toLong(), it * 1000L, escena(it)) }
        assertEquals(emptyList<List<Long>>(), Parecido.agrupar(fotos))
    }

    @Test
    fun imagenesLisasSeIgnoran() {
        val negro = IntArray(w * h) { 0xFF000000.toInt() }
        val fotos = listOf(huella(1, 0, negro), huella(2, 1, negro))
        assertTrue(Parecido.agrupar(fotos).isEmpty())
    }

    @Test
    fun imagenDiminutaNoFalla() {
        assertNull(Parecido.huella(1, 0, IntArray(16), 4, 4))
    }

    @Test
    fun siempreQuedaUnaCopia() {
        val grupos = listOf(listOf(1L, 2L, 3L), listOf(4L, 5L))
        val r = Parecido.dejarUna(grupos, setOf(1, 2, 3, 5))
        assertFalse(1L in r)
        assertEquals(setOf(2L, 3L, 5L), r)
    }

    /** Como se hacía antes: todas contra todas. */
    private fun todasContraTodas(huellas: List<Huella>): List<List<Long>> {
        val orden = huellas.filter { it.contraste >= 24 }.sortedBy { it.momento }
        val usadas = HashSet<Long>()
        return orden.indices.mapNotNull { i ->
            if (orden[i].id in usadas) return@mapNotNull null
            val g = (i + 1 until orden.size).map { orden[it] }.filter { it.id !in usadas && Parecido.seParecen(orden[i], it) }
            usadas += g.map { it.id }
            if (g.isEmpty()) null else listOf(orden[i].id) + g.map { it.id }
        }
    }

    /** Huellas con familias: copias con pocos bits cambiados, el mismo día u otro. */
    private fun inventadas(cuantas: Int, semilla: Int): List<Huella> {
        val r = Random(semilla)
        val madres = LongArray(cuantas / 6 + 1) { r.nextLong() }
        return List(cuantas) { i ->
            var b = madres[r.nextInt(madres.size)]
            repeat(r.nextInt(0, 13)) { b = b xor (1L shl r.nextInt(64)) }
            Huella(i + 1L, r.nextLong(0, 40L * 3_600_000), b, 100 + r.nextInt(40), 100, 100, r.nextInt(15, 200))
        }
    }

    @Test
    fun elCaminoCortoDaLoMismoQueCompararTodas() {
        for (k in 1..30) {
            val h = inventadas(600, k)
            val g = Parecido.agrupar(h)
            assertTrue(g.size > 20)
            assertEquals("semilla $k", todasContraTodas(h), g)
        }
    }

    @Test
    fun cincuentaMilFotosSeAgrupanRapido() {
        val r = Random(5)
        val h = List(50_000) { Huella(it + 1L, it * 600_000L, r.nextLong(), 100, 100, 100, 100) }
        val t = System.nanoTime()
        Parecido.agrupar(h)
        val ms = (System.nanoTime() - t) / 1_000_000
        println("50.000 fotos en $ms ms")
        assertTrue("tardó $ms ms", ms < 3000)
    }
}
