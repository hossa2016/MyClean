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
        assertEquals("malo.com", Codigos.dueno("banco.malo.com."))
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
        val a = AnalisisGuardado(mapOf(1L to 10L, 2L to 20L, 3L to -30L, 4L to 40L), listOf(listOf(1, 2)), listOf(listOf(3, 4)), listOf(4))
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

    @Test
    fun tapaLaUbicacionDeUnMp4SinMoverNada() {
        fun caja(t: String, c: ByteArray) = java.nio.ByteBuffer.allocate(8 + c.size).putInt(8 + c.size)
            .put(t.toByteArray(Charsets.ISO_8859_1)).put(c).array()
        val lugar = "+04.6097-074.0817/".toByteArray()
        val b = caja("ftyp", ByteArray(8)) + caja("moov", caja("mvhd", ByteArray(20) { 1 }) + caja("udta", caja("\u00a9xyz", lugar))) +
            caja("mdat", ByteArray(50) { 7 })
        val f = File(dir.root, "v.mp4").apply { writeBytes(b) }
        assertEquals(1, f.inputStream().use { UbicacionMp4.buscar(it.channel).lugares })
        assertEquals(1, UbicacionMp4.quitar(f).lugares)
        val d = f.readBytes()
        assertEquals(b.size, d.size)
        assertFalse(String(d, Charsets.ISO_8859_1).contains("04.6097"))
        assertEquals(b.takeLast(58), d.takeLast(58))
        assertEquals(0, UbicacionMp4.quitar(f).lugares)
        // Un archivo cortado o ajeno no lo daña ni lo cuelga.
        f.writeBytes(ByteArray(40) { 0x7F })
        assertEquals(0, UbicacionMp4.quitar(f).lugares)
    }

    @Test
    fun deLosRepetidosSiempreQuedaUno() {
        fun crear(r: String, t: String, fecha: Long) = File(dir.root, r).apply { parentFile!!.mkdirs(); writeText(t); setLastModified(fecha) }
        val x = "a".repeat(3000)
        crear("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/f.pdf", x, 1000)
        val queda = crear("Download/f.pdf", x, 2000)
        crear("Download/f (1).pdf", x, 3000)
        crear("Download/otro.pdf", "b".repeat(3000), 500)
        val r = BuscaArchivos.repetidos(listOf(dir.root))
        assertEquals(setOf("f.pdf", "f (1).pdf"), r.map { it.nombre }.toSet())
        assertTrue(r.none { it.ruta == queda.path })
        assertTrue(r.all { it.igualA == queda.path })
    }

    @Test
    fun entiendeLasClavesDeWifi() {
        val w = Codigos.wifi("WIFI:S:Mi casa;T:WPA;P:a\\;b\\\\c;H:true;;")
        assertEquals("Mi casa", w["S"])
        assertEquals("WPA", w["T"])
        assertEquals("a;b\\c", w["P"])
        assertEquals("true", w["H"])
        val dos = "WIFI:S:Cafe;S:Otra;P:x;;"
        assertEquals("Cafe", Codigos.wifi(dos)["S"])
        assertTrue(Codigos.entender(dos).titulo.contains("Cafe"))
    }

    @Test
    fun tapaLaUbicacionDeUnVideoDeIphone() {
        fun caja(t: String, c: ByteArray) = java.nio.ByteBuffer.allocate(8 + c.size).putInt(8 + c.size)
            .put(t.toByteArray(Charsets.ISO_8859_1)).put(c).array()
        val meta = caja("meta", caja("hdlr", ByteArray(12)) + caja("keys", "mdtacom.apple.quicktime.location.ISO6709".toByteArray()) +
            caja("ilst", "+04.6097-074.0817/".toByteArray()))
        val otra = caja("meta", caja("hdlr", ByteArray(12)) + caja("keys", "mdtacom.android.version".toByteArray()))
        val f = File(dir.root, "i.mov").apply {
            writeBytes(caja("ftyp", ByteArray(8)) + caja("moov", caja("mvhd", ByteArray(20)) + meta + otra) + caja("mdat", ByteArray(30) { 5 }))
        }
        val antes = f.length()
        assertEquals(1, UbicacionMp4.quitar(f).lugares)
        val t = f.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("ISO6709" in t || "04.6097" in t)
        assertTrue("com.android.version" in t)
        assertEquals(antes, f.length())
        // Una pista de recorrido no se puede quitar, pero se avisa.
        val gps = caja("moov", caja("trak", caja("mdia", caja("minf", caja("stbl", caja("stsd", ByteArray(8) + caja("gpmd", ByteArray(8))))))))
        f.writeBytes(gps)
        assertEquals(1, UbicacionMp4.quitar(f).pistas)
    }

    @Test
    fun notaElVideoPegadoAUnaFoto() {
        val foto = ByteArray(300_000) { (it % 251).toByte() }
        fun dice(b: ByteArray) = VideoPegado.diceLugar(b.inputStream())
        val lugar = "\u00a9xyz+04.6/".toByteArray(Charsets.ISO_8859_1)
        assertFalse(dice(foto))
        assertFalse(dice(foto + "ftypmp42".toByteArray() + foto))
        assertFalse(dice(foto + lugar))
        // En cualquier punto, también si cae justo entre dos lecturas.
        for (n in listOf(0, 262_144 - 300_000 % 262_144 - 10, 5000, 224_280)) {
            assertTrue(dice(foto + "ftypmp42".toByteArray() + ByteArray(n) + lugar + foto))
        }
    }
}
