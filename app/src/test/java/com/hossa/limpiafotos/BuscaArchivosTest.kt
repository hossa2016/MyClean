package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BuscaArchivosTest {
    @get:Rule
    val carpeta = TemporaryFolder()

    private fun crear(ruta: String, peso: Int) {
        val f = File(carpeta.root, ruta)
        f.parentFile!!.mkdirs()
        f.writeBytes(ByteArray(peso))
    }

    @Test
    fun ordenaPorPesoYSaltaLoPrivado() {
        crear("Download/manual.PDF", 300)
        crear("Movies/viaje.mp4", 900)
        crear("Android/media/com.whatsapp/nota.opus", 500)
        crear("Android/data/otra/secreto.bin", 9000)
        crear("DCIM/.trashed-123-foto.jpg", 9000)
        crear("chico.txt", 10)
        val r = BuscaArchivos.buscar(listOf(carpeta.root), minimo = 100)
        assertEquals(listOf("viaje.mp4", "nota.opus", "manual.PDF"), r.map { it.nombre })
        assertEquals(listOf(Tipo.Videos, Tipo.Audio, Tipo.Documentos), r.map { it.tipo })
        assertEquals("Download", r.last().carpeta)
    }
}
