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
}
