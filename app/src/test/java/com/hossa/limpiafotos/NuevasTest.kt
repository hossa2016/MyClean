package com.hossa.limpiafotos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.random.Random

class NuevasTest {
    @get:Rule
    val dir = TemporaryFolder()

    private fun crear(r: String, t: String) = File(dir.root, r).apply { parentFile!!.mkdirs(); writeText(t) }

    @Test
    fun laPapeleraVaYVuelve() {
        val p = PapeleraArchivos(listOf(dir.root))
        val f = crear("Download/mi archivo\u00f1.pdf", "hola")
        assertTrue(p.mover(f, 1000))
        assertFalse(f.exists())
        val e = p.lista().single()
        assertEquals("mi archivo\u00f1.pdf", e.nombre)
        crear("Download/mi archivo\u00f1.pdf", "otro")
        val vuelta = p.restaurar(e)!!
        assertEquals("mi archivo\u00f1 (1).pdf", vuelta.name)
        assertEquals("hola", vuelta.readText())
        assertEquals("otro", f.readText())
        assertTrue(p.lista().isEmpty())
        assertFalse(p.mover(File(dir.root, "no existe"), 0))
        assertFalse(p.mover(File("/etc/hostname"), 0))
    }

    @Test
    fun unRelojAdelantadoNoVaciaLaPapelera() {
        val p = PapeleraArchivos(listOf(dir.root))
        val dia = 86_400_000L
        p.mover(crear("a.zip", "x"), 100 * dia)
        p.caducar(101 * dia)
        // La fecha salta un año: no se cree de una vez.
        p.caducar(466 * dia)
        assertEquals(1, p.lista().size)
        // Vuelve a la hora buena: todo sigue.
        p.caducar(102 * dia)
        assertEquals(1, p.lista().size)
        // Pasan de verdad dos meses sin abrir la app: a los tres días se cree.
        p.caducar(165 * dia)
        assertEquals(1, p.lista().size)
        p.caducar(169 * dia)
        assertEquals(0, p.lista().size)
    }

    @Test
    fun laCopiaPrivadaNoSaleParaBorrar() {
        crear("Download/Iris/Copia privada.lfcopia", "x".repeat(500))
        crear("Download/otro.zip", "x".repeat(500))
        assertEquals(listOf("otro.zip"), BuscaArchivos.buscar(listOf(dir.root), 1).map { it.nombre })
    }

    @Test
    fun laPapeleraCaducaYNoSaleEnLasBusquedas() {
        val p = PapeleraArchivos(listOf(dir.root))
        val dia = 86_400_000L
        p.mover(crear("a.zip", "x".repeat(300)), 0)
        p.mover(crear("b.zip", "x".repeat(200)), 20 * dia)
        assertTrue(BuscaArchivos.buscar(listOf(dir.root), 1).isEmpty())
        assertEquals(0L, Espacio.arbol(dir.root, "x").peso)
        p.caducar(31 * dia)
        assertEquals(listOf("b.zip"), p.lista().map { it.nombre })
        assertTrue(p.borrar(p.lista().single()))
        assertTrue(p.lista().isEmpty())
    }

    @Test
    fun leeCualquierParteDeUnCifrado() {
        val llave = Cifrado.llaveDe("clave de prueba", ByteArray(16), 1000)
        for (n in listOf(1, Cifrado.BLOQUE, Cifrado.BLOQUE * 2 + 500)) {
            val claro = Random(n).nextBytes(n)
            val f = dir.newFile("c$n")
            f.outputStream().use { Cifrado.cifrar(ByteArrayInputStream(claro), it, llave) }
            RandomAccessFile(f, "r").use { r ->
                val l = LectorCifrado(r, llave)
                assertEquals(n.toLong(), l.largo)
                val junto = ByteArrayOutputStream()
                val b = ByteArray(70_000)
                var pos = 0L
                while (true) {
                    val k = l.leer(pos, b, 0, b.size)
                    if (k < 0) break
                    junto.write(b, 0, k)
                    pos += k
                }
                assertArrayEquals(claro, junto.toByteArray())
                assertEquals(1, l.leer(n - 1L, b, 5, 10))
                assertEquals(claro.last(), b[5])
            }
        }
    }

    private fun foto(p: List<Punto>, w: Int, h: Int, papel: Int, mesa: Int): IntArray {
        val azar = Random(4)
        return IntArray(w * h) { i ->
            val x = (i % w + .5f) / w
            val y = (i / w + .5f) / h
            val dentro = (0..3).all { k ->
                val a = p[k]
                val b = p[(k + 1) % 4]
                (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x) >= 0
            }
            val letra = dentro && (i / w) % 9 < 2 && (i % w) % 5 < 3
            (if (letra) papel / 3 else if (dentro) papel - (x * 30).toInt() else mesa) + azar.nextInt(-12, 12)
        }.map { it.coerceIn(0, 255) }.toIntArray()
    }

    @Test
    fun encuentraLaHojaTorcida() {
        val real = listOf(Punto(.22f, .12f), Punto(.85f, .20f), Punto(.78f, .90f), Punto(.10f, .80f))
        val r = Hoja.buscar(foto(real, 240, 320, 220, 90), 240, 320)
        assertNotNull(r)
        r!!.zip(real).forEach { (a, b) ->
            assertTrue("${a.x},${a.y} vs ${b.x},${b.y}", abs(a.x - b.x) < .04 && abs(a.y - b.y) < .04)
        }
        assertTrue(Hoja.sirve(r))
        assertFalse(Hoja.sirve(listOf(real[0], real[2], real[1], real[3])))
    }

    @Test
    fun siNoHayHojaNoInventa() {
        val azar = Random(2)
        assertNull(Hoja.buscar(IntArray(200 * 200) { azar.nextInt(100, 130) }, 200, 200))
    }

    @Test
    fun entiendeLosCodigos() {
        val menu = Codigos.entender("https://www.menu-elcorral.com/carta?mesa=4")
        assertEquals(TipoCodigo.Enlace, menu.tipo)
        assertEquals("menu-elcorral.com", menu.titulo)
        assertNull(menu.aviso)
        assertEquals("https://mirestaurante.com.co/menu", Codigos.entender("mirestaurante.com.co/menu").texto)
        assertEquals("malo.com", Codigos.entender("https://bancolombia.com@malo.com/x").titulo)
        assertNotNull(Codigos.entender("https://bancolombia.com@malo.com/x").aviso)
        assertEquals("malo.com", Codigos.entender("https://malo.com\\@bancolombia.com").titulo)
        assertNotNull(Codigos.entender("http://10.0.0.1/menu").aviso)
        assertNotNull(Codigos.entender("https://bit.ly/abc").aviso)
        assertEquals("Red Wi-Fi: Casa;1", Codigos.entender("WIFI:T:WPA;S:Casa\\;1;P:123;;").titulo)
        assertEquals(TipoCodigo.Texto, Codigos.entender("javascript:alert(1)").tipo)
        assertEquals(TipoCodigo.Texto, Codigos.entender("Mesa 4").tipo)
    }

    @Test
    fun leeLaFechaDelNombre() {
        val z = java.time.ZoneId.of("America/Bogota")
        val hoy = java.time.LocalDate.of(2026, 12, 25)
        fun f(n: String) = FechaNombre.leer(n, z, hoy)?.let { java.time.Instant.ofEpochMilli(it).atZone(z).toLocalDateTime().toString() }
        assertEquals("2023-05-12T18:15:30", f("IMG_20230512_181530.jpg"))
        assertEquals("2023-05-12T18:15:30", f("IMG_20230512_181530123_HDR.jpg"))
        assertEquals("2022-01-31T12:00", f("IMG-20220131-WA0007.jpg"))
        assertEquals("2024-02-29T09:08:07", f("Screenshot_2024-02-29-09-08-07-123_com.app.jpg"))
        assertNull(f("20231399_foto.jpg"))
        assertNull(f("IMG_20291231_101010.jpg"))
        assertNull(f("foto 573001234567.jpg"))
        assertNull(f("1703512345678.jpg"))
        assertNull(f("DSC01234.jpg"))
    }
}
