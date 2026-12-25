package com.hossa.limpiafotos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

class CrearTest {
    private val llave = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    private fun cifrar(b: ByteArray) =
        ByteArrayOutputStream().also { Cifrado.cifrar(ByteArrayInputStream(b), it, llave) }.toByteArray()

    private fun abrir(b: ByteArray, k: SecretKeySpec = llave) =
        ByteArrayOutputStream().also { Cifrado.descifrar(ByteArrayInputStream(b), it, k) }.toByteArray()

    private fun falla(bloque: () -> Unit) = try {
        bloque()
        false
    } catch (e: IOException) {
        true
    }

    @Test
    fun cifraYRecuperaCualquierTamano() {
        val b = 256 * 1024
        for (n in listOf(0, 1, 1000, b - 1, b, b + 1, 2 * b, 2 * b + 77)) {
            val claro = Random(n).nextBytes(n)
            val oculto = cifrar(claro)
            assertArrayEquals("tamaño $n", claro, abrir(oculto))
            if (n >= 1000) assertFalse(String(oculto, Charsets.ISO_8859_1).contains(String(claro, 100, 40, Charsets.ISO_8859_1)))
        }
    }

    @Test
    fun detectaCortesCambiosYOtraLlave() {
        val b = 256 * 1024
        val oculto = cifrar(Random(5).nextBytes(3 * b))
        assertTrue(falla { abrir(oculto.copyOf(oculto.size - 1)) })
        // Cortado justo entre bloques: solo se nota porque el último lleva marca.
        assertTrue(falla { abrir(oculto.copyOf(11 + 2 * (b + 16))) })
        assertTrue(falla { abrir(oculto.copyOf().also { it[b] = (it[b] + 1).toByte() }) })
        assertTrue(falla { abrir(oculto, SecretKeySpec(ByteArray(32), "AES")) })
        assertTrue(falla { abrir(ByteArray(5)) })
    }

    @Test
    fun elPdfTieneBienSuTabla() {
        val s = ByteArrayOutputStream()
        EscritorPdf(s, true).apply {
            agregar(PaginaPdf(Random(1).nextBytes(500), 40, 30))
            agregar(PaginaPdf(Random(2).nextBytes(700), 30, 40))
            terminar()
        }
        val t = String(s.toByteArray(), Charsets.ISO_8859_1)
        val inicio = t.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(t.startsWith("xref\n0 9\n", inicio))
        val filas = t.substring(inicio).lines().drop(3).take(8)
        filas.forEachIndexed { i, f -> assertTrue(f, t.startsWith("${i + 1} 0 obj", f.take(10).toInt())) }
        assertTrue("/Count 2" in t && "[0 0 792.00 612.00]" in t && "[0 0 612.00 792.00]" in t)
    }

    @Test
    fun elPapelConSombraQuedaBlancoYLaLetraNegra() {
        val w = 360
        val h = 480
        fun letra(x: Int, y: Int) = y % 24 in 8..11 && x % 9 < 5
        val p = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val luz = 220 - 120 * x / w
            val v = if (letra(x, y)) luz / 4 else luz
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        Papel.aclarar(p, w, h)
        for (y in 0 until h step 5) for (x in 0 until w step 3) {
            val v = p[y * w + x] and 255
            if (letra(x, y)) assertTrue("letra $x,$y=$v", v < 60) else assertTrue("papel $x,$y=$v", v > 230)
        }
    }

    @Test
    fun losDisenosCubrenTodoSinPisarse() {
        for (n in 2..6) for (d in Mosaico.disenos(n)) {
            assertEquals(n, d.size)
            assertEquals(1f, d.sumOf { (it.ancho * it.alto).toDouble() }.toFloat(), .001f)
            for (a in d) for (b in d) if (a !== b) {
                val cruza = minOf(a.x1, b.x1) - maxOf(a.x0, b.x0) > .001f && minOf(a.y1, b.y1) - maxOf(a.y0, b.y0) > .001f
                assertFalse(cruza)
            }
        }
        val c = Mosaico.casilla(Marco01(), 100f, 200f, 10f)
        assertArrayEquals(floatArrayOf(10f, 10f, 90f, 190f), c, .01f)
    }

    @Test
    fun laVentanaNoDejaHuecos() {
        val v = Ventana().mover(5000f, -5000f, 2f, 400f, 300f, 100f, 100f)
        val s = maxOf(100f / 400, 100f / 300) * v.zoom
        assertTrue(v.cx * 400 * s >= 50 - .01 && (1 - v.cx) * 400 * s >= 50 - .01)
        assertTrue(v.cy * 300 * s >= 50 - .01 && (1 - v.cy) * 300 * s >= 50 - .01)
    }
}
