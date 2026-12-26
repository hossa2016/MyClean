package com.hossa.limpiafotos

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Busca y tapa la ubicación dentro de un video sin mover nada: la caja pasa a llamarse «free» y se llena de ceros. */
object UbicacionMp4 {
    private val adentro = setOf("moov", "udta", "trak", "mdia", "minf", "stbl")
    private val lugar = setOf("\u00a9xyz", "loci")

    /** Pistas que graban el recorrido segundo a segundo (GoPro, DJI y algunas cámaras 360). */
    private val recorrido = setOf("gpmd", "djmd", "dbgi", "camm")
    private const val MAYOR = 8_000_000L

    class Hallado(var lugares: Int = 0, var pistas: Int = 0) {
        val algo get() = lugares + pistas > 0
    }

    fun buscar(ch: FileChannel): Hallado = Hallado().also { recorrer(ch, 0, ch.size(), it, false) }

    /** Tapa lo que se puede y dice qué encontró; las pistas de recorrido no las puede quitar. */
    fun quitar(archivo: File): Hallado =
        RandomAccessFile(archivo, "rw").use { f -> Hallado().also { recorrer(f.channel, 0, f.length(), it, true) } }

    private fun leer(ch: FileChannel, desde: Long, n: Int): ByteBuffer? {
        val b = ByteBuffer.allocate(n)
        while (b.hasRemaining()) if (ch.read(b, desde + b.position()) < 0) return null
        b.flip()
        return b
    }

    private fun tapar(ch: FileChannel, p: Long, cabeza: Long, largo: Long) {
        ch.write(ByteBuffer.wrap("free".toByteArray()), p + 4)
        var q = p + cabeza
        while (q < p + largo) q += ch.write(ByteBuffer.wrap(ByteArray(minOf(65536L, p + largo - q).toInt())), q)
    }

    private fun recorrer(ch: FileChannel, desde: Long, hasta: Long, h: Hallado, tapar: Boolean) {
        var p = desde
        while (p + 8 <= hasta) {
            val c = leer(ch, p, 8) ?: return
            var largo = c.int.toLong() and 0xFFFFFFFFL
            val tipo = ByteArray(4).also { c.get(it) }.toString(Charsets.ISO_8859_1)
            var cabeza = 8L
            if (largo == 1L) {
                largo = leer(ch, p + 8, 8)?.long ?: return
                cabeza = 16
            } else if (largo == 0L) {
                largo = hasta - p
            }
            if (largo < cabeza || p + largo > hasta) return
            val dice = when {
                tipo in lugar -> true
                // Así la guardan los iPhone; y «uuid» puede llevar datos XMP.
                (tipo == "meta" || tipo == "uuid") && largo <= MAYOR ->
                    leer(ch, p + cabeza, (largo - cabeza).toInt())?.array()?.toString(Charsets.ISO_8859_1)
                        ?.let { "location" in it || "GPS" in it || "\u00a9xyz" in it } ?: false
                else -> false
            }
            if (dice) {
                h.lugares++
                if (tapar) tapar(ch, p, cabeza, largo)
            } else if (tipo in adentro) {
                recorrer(ch, p + cabeza, p + largo, h, tapar)
            } else if (tipo == "stsd" && largo >= cabeza + 16) {
                val t = leer(ch, p + cabeza + 12, 4)?.array()?.toString(Charsets.ISO_8859_1)
                if (t in recorrido) h.pistas++
            }
            p += largo
        }
    }
}

/** Las fotos en movimiento llevan un video escondido después de la foto, y ese video puede decir el lugar. */
object VideoPegado {
    private val video = listOf("ftypmp4", "ftypiso", "ftypqt", "ftypMSNV").map { it.toByteArray(Charsets.ISO_8859_1) }
    private val lugar = listOf("\u00a9xyz", "location.ISO6709").map { it.toByteArray(Charsets.ISO_8859_1) }

    /** true si hay un video pegado que además dice dónde se tomó. */
    fun diceLugar(e: InputStream): Boolean {
        val b = ByteArray(1 shl 18)
        var guardados = 0
        var hayVideo = false
        while (true) {
            val n = e.read(b, guardados, b.size - guardados)
            if (n < 0) return false
            val total = guardados + n
            if (!hayVideo) hayVideo = video.any { esta(b, total, it) }
            if (hayVideo && lugar.any { esta(b, total, it) }) return true
            // Un resto del final, por si la palabra quedó partida entre dos lecturas.
            guardados = minOf(24, total)
            System.arraycopy(b, total - guardados, b, 0, guardados)
        }
    }

    private fun esta(b: ByteArray, n: Int, q: ByteArray): Boolean {
        for (i in 0..n - q.size) if (b[i] == q[0] && q.indices.all { b[i + it] == q[it] }) return true
        return false
    }
}
