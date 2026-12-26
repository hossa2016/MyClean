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
