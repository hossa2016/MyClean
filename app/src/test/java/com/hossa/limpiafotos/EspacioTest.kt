package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.random.Random

class EspacioTest {
    @get:Rule
    val carpeta = TemporaryFolder()

    @Test
    fun losCuadrosLlenanTodoYRespetanElPeso() {
        val pesos = listOf(600L, 600, 400, 300, 200, 200, 100)
        val r = Espacio.repartir(pesos, 600f, 400f)
        assertEquals(pesos.size, r.size)
        r.forEachIndexed { i, c ->
            assertEquals(pesos[i] / 2400.0 * 240000, c.ancho.toDouble() * c.alto, 1.0)
            assertTrue(c.x >= -0.01f && c.y >= -0.01f && c.x + c.ancho <= 600.1f && c.y + c.alto <= 400.1f)
        }
        assertTrue(Espacio.repartir(emptyList(), 10f, 10f).isEmpty())
    }

    @Test
    fun elArbolSumaYSaltaLoPrivado() {
        fun crear(r: String, n: Int) = File(carpeta.root, r).apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(n))
        crear("DCIM/Camera/a.jpg", 50)
        crear("DCIM/b.jpg", 20)
        crear("Android/data/x/y", 999)
        val n = Espacio.arbol(carpeta.root, "Teléfono")
        assertEquals(70L, n.peso)
        assertEquals(listOf("Camera", "b.jpg"), n.hijos.single().hijos.map { it.nombre })
    }

    @Test
    fun separaWhatsApp() {
        val b = "/s/Android/media/com.whatsapp/WhatsApp/Media/"
        assertEquals("Fotos", Espacio.categoriaWhatsApp(b + "WhatsApp Images/Sent/a.jpg"))
        assertEquals("Videos", Espacio.categoriaWhatsApp(b + "WhatsApp Video/a.mp4"))
        assertEquals("Notas de voz", Espacio.categoriaWhatsApp(b + "WhatsApp Voice Notes/202601/a.opus"))
        assertEquals("Estados", Espacio.categoriaWhatsApp(b + ".Statuses/a.mp4"))
        assertEquals("Documentos", Espacio.categoriaWhatsApp(b + "WhatsApp Documents/Mi Video final.pdf"))
    }

    @Test
    fun laBorrosaMideMenosQueLaNitida() {
        val azar = Random(1)
        val w = 200
        val nitida = IntArray(w * w) { i -> if (((i % w) / 7 + (i / w) / 9 + azar.nextInt(2)) % 2 == 0) 0xFFFFFF else 0 }
        val lisa = IntArray(w * w) { i -> val v = (i % w) * 255 / w; (v shl 16) or (v shl 8) or v }
        assertTrue(Nitidez.medir(nitida, w, w) > 10 * (Nitidez.medir(lisa, w, w) + 1))
    }

    @Test
    fun escribeLaFechaEnElMp4() {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).apply {
            writeInt(12); writeBytes("free"); writeInt(7)
            writeInt(8 + 8 + 20); writeBytes("moov")
            writeInt(28); writeBytes("mvhd"); writeInt(0); writeInt(1); writeInt(2); writeInt(1000); writeInt(5)
        }
        val f = File(carpeta.root, "v.mp4").apply { writeBytes(b.toByteArray()) }
        assertTrue(FechaMp4.poner(f, 1_700_000_000_000L))
        DataInputStream(f.inputStream()).use {
            it.skipBytes(12 + 8 + 8 + 4)
            val s = it.readInt().toLong() and 0xFFFFFFFFL
            assertEquals(1_700_000_000L + 2_082_844_800L, s)
            assertEquals(s, it.readInt().toLong() and 0xFFFFFFFFL)
            assertEquals(1000, it.readInt())
        }
    }
}
