package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MarcasTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun loQueSeDecidioGuardarNoSeVuelveAMarcar() {
        val g = listOf(listOf(1L, 2L, 3L), listOf(4L, 5L))
        assertEquals(setOf(2L, 3L, 5L), Marcas.sobrantes(g, emptySet(), emptySet()))
        assertEquals(setOf(3L), Marcas.sobrantes(g, setOf(5L), setOf(2L)))
    }

    @Test
    fun alCompararMandaLoUltimo() {
        val antes = setOf(2L, 3L, 9L)
        // «Dejar las dos» en todo el grupo: no queda ninguna marcada, y lo de otros grupos no se toca.
        assertEquals(setOf(9L), Marcas.trasComparar(antes, listOf(1L, 2L, 3L), emptySet()))
        assertEquals(setOf(9L, 1L), Marcas.trasComparar(antes, listOf(1L, 2L, 3L), setOf(1L)))
    }

    @Test
    fun elDuenoDelEnlaceSeVe() {
        assertEquals("malo.com", Codigos.dueno("bancolombia.com.co.seguro.malo.com"))
        assertEquals("elcorral.com.co", Codigos.dueno("menu.elcorral.com.co"))
        assertTrue(Codigos.entender("https://bancolombia.com.co.seguro.malo.com/x").aviso!!.contains("malo.com"))
        assertNull(Codigos.entender("https://menu.elcorral.com.co/carta").aviso)
        assertNull(Codigos.entender("https://www.menu-elcorral.com/carta?mesa=4").aviso)
        assertTrue(Codigos.esSecreto("WIFI:S:casa;P:clave;;"))
        assertFalse(Codigos.esSecreto("https://a.com"))
    }

    @Test
    fun unaNotaDanadaNoTumbaLaPapelera() {
        val p = PapeleraArchivos(listOf(dir.root))
        val f = File(dir.root, "a.pdf").apply { writeText("hola") }
        p.mover(f, 1000)
        File(dir.root, PapeleraArchivos.CARPETA).listFiles()!!.first { it.name.endsWith(".nota") }.writeText("?")
        p.caducar(Long.MAX_VALUE / 2)
        val e = p.lista().single()
        assertEquals("hola", p.restaurar(e)!!.readText())
        assertTrue(p.lista().isEmpty())
    }
}

class GuardadosTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun laLibretaRecuerdaYOlvida() {
        val f = File(dir.root, "l")
        Libreta(f).apply { poner(5); poner(6); quitar(5); poner(7) }
        assertEquals(setOf(6L, 7L), Libreta(f).leer())
        repeat(1500) { Libreta(f).apply { poner(9); quitar(9) } }
        assertEquals(setOf(6L, 7L), Libreta(f).leer())
        assertTrue(f.length() < 20)
    }

    @Test
    fun elAnalisisVaYVuelve() {
        val a = AnalisisGuardado(setOf(1, 2, 3, 4), listOf(listOf(1, 2)), listOf(listOf(3, 4)), listOf(4))
        val t = a.texto("v1")
        val b = AnalisisGuardado.leer(t, "v1")!!
        assertEquals(a.todas, b.todas)
        assertEquals(a.exactas, b.exactas)
        assertEquals(a.parecidas, b.parecidas)
        assertEquals(a.borrosas, b.borrosas)
        assertNull(AnalisisGuardado.leer(t, "v2"))
        assertNull(AnalisisGuardado.leer(t.dropLast(6), "v1"))
    }

    @Test
    fun compararRapidoDaLoMismo() {
        val r = kotlin.random.Random(7)
        val base = List(40) { r.nextLong() }
        val l = List(3000) { i ->
            var b = base[r.nextInt(40)]
            repeat(r.nextInt(12)) { b = b xor (1L shl r.nextInt(64)) }
            Huella(i.toLong(), r.nextLong(40L * 3_600_000), b, 100 + r.nextInt(40), 100, 100, 20 + r.nextInt(30))
        }
        val orden = l.filter { it.contraste >= 24 }.sortedBy { it.momento }
        val usada = HashSet<Long>()
        val espera = mutableListOf<List<Long>>()
        for (i in orden.indices) {
            if (orden[i].id in usada) continue
            val g = (i + 1 until orden.size).map { orden[it] }.filter { it.id !in usada && Parecido.seParecen(orden[i], it) }.map { it.id }
            usada += g
            if (g.isNotEmpty()) espera += listOf(orden[i].id) + g
        }
        assertTrue(espera.size > 10)
        assertEquals(espera, Parecido.agrupar(l))
    }
}
