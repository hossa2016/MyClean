package com.hossa.limpiafotos

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EdicionesTest {
    private val mascara = Mascara(40, 30, FloatArray(1200) { (it % 40) / 39f })
    private val completa = Edicion(
        auto = Ajustes(luz = .3f), fuerzaAuto = 1.4f, filtro = Filtro.Cine, fuerzaFiltro = .6f, ajustes = Ajustes(contraste = -.2f), giros = 3,
        espejo = true, grados = 4.5f, recorte = Marco01(.1f, .2f, .8f, .9f), colores = Colores(viveza = List(8) { it / 10f }),
        efectos = Efectos(grano = .4f, enfoque = .5f, franja = true, cx = .3f, tamano = .7f),
        arreglos = listOf(Retoque(.1f, .2f, .03f, .04f, .05f), Borrado(.1f, .1f, .5f, .5f, 3, 2, BooleanArray(6) { it % 2 == 0 }, ShortArray(6) { (it - 3).toShort() }, ShortArray(6) { 7 })),
        caras = listOf(Cara(floatArrayOf(1f, 2f), listOf(floatArrayOf(3f), floatArrayOf()), listOf(floatArrayOf(4f)), floatArrayOf(5f), floatArrayOf(6f))),
        retrato = Retrato(.1f, .2f, .3f, .4f, .5f, .6f), fondo = Fondo(ModoFondo.Foto, .7f, 123, FotoFondo("file:///x"), mascara),
        zonas = listOf(Zona(mascara, Ajustes(luz = .5f))), tapados = listOf(Trazo(listOf(Offset(.1f, .2f), Offset(.3f, .4f)), .05f, 0, true)),
        trazos = listOf(Trazo(listOf(Offset(.5f, .6f)), .01f, -65536)), letreros = listOf(Letrero(4, "Feliz año ñandú 🎉", .5f, .6f, .1f, -256, true)),
    )

    @Test
    fun unaEdicionVuelveIgual() {
        val g = FormatoEdicion.leer(FormatoEdicion.escribir(EdicionGuardada("content://x/1", 99, "a.jpg", "DCIM/Camera/", 1234, completa)))!!
        assertEquals(listOf("content://x/1", 99L, "a.jpg", "DCIM/Camera/", 1234L), listOf(g.original, g.firma, g.nombre, g.carpeta, g.momento))
        val e = g.edicion
        // Lo que se puede comparar de una vez; lo demás, por dentro.
        fun simple(x: Edicion) = x.copy(arreglos = emptyList(), caras = emptyList(), fondo = x.fondo.copy(mascara = null), zonas = emptyList())
        assertEquals(simple(completa), simple(e))
        assertEquals(completa.arreglos[0], e.arreglos[0])
        val b = e.arreglos[1] as Borrado
        val o = completa.arreglos[1] as Borrado
        assertArrayEquals(o.hueco, b.hueco)
        assertArrayEquals(o.dx, b.dx)
        assertArrayEquals(o.dy, b.dy)
        assertArrayEquals(completa.caras[0].ojos[0], e.caras[0].ojos[0], 0f)
        assertEquals(completa.zonas[0].ajustes, e.zonas[0].ajustes)
        for (i in mascara.a.indices) assertTrue(abs(mascara.a[i] - e.zonas[0].mascara.a[i]) <= .003f && abs(mascara.a[i] - e.fondo.mascara!!.a[i]) <= .003f)
    }

    @Test
    fun unArchivoCortadoODeOtroNoSeAbre() {
        val b = FormatoEdicion.escribir(EdicionGuardada("x", 1, "a", "b", 1, completa))
        for (n in listOf(0, 1, 20, b.size / 2, b.size - 9)) assertNull("cortado en $n", FormatoEdicion.leer(b.copyOf(n)))
        assertNull(FormatoEdicion.leer(ByteArray(300) { it.toByte() }))
    }

    @Test
    fun lasCarpetasNuevasTienenNombreValido() {
        assertEquals("Pictures/Familia/", Carpetas.nueva("  Familia "))
        assertEquals("Pictures/a b/", Carpetas.nueva("a/b"))
        for (malo in listOf("", "   ", "..", "///")) assertNull(malo, Carpetas.nueva(malo))
        assertTrue(Carpetas.sirve("DCIM/Camera/") && !Carpetas.sirve("Android/media/com.whatsapp/WhatsApp/Media/"))
        assertEquals("Camera", Carpetas.nombre("DCIM/Camera/"))
    }
}
