package com.hossa.limpiafotos

import java.io.File
import java.io.RandomAccessFile

/** Tapa la ubicación dentro de un MP4 sin mover nada: la caja pasa a llamarse «free» y se llena de ceros. */
object UbicacionMp4 {
    private val adentro = setOf("moov", "udta", "trak", "mdia", "minf", "stbl")
    private val lugar = setOf("\u00a9xyz", "loci")

    /** Devuelve cuántas tapó. */
    fun quitar(archivo: File): Int = RandomAccessFile(archivo, "rw").use { recorrer(it, 0, it.length()) }

    private fun recorrer(f: RandomAccessFile, desde: Long, hasta: Long): Int {
        var p = desde
        var n = 0
        while (p + 8 <= hasta) {
            f.seek(p)
            var largo = f.readInt().toLong() and 0xFFFFFFFFL
            val tipo = ByteArray(4).also { f.readFully(it) }.toString(Charsets.ISO_8859_1)
            var cabeza = 8L
            if (largo == 1L) {
                largo = f.readLong()
                cabeza = 16
            } else if (largo == 0L) {
                largo = hasta - p
            }
            if (largo < cabeza || p + largo > hasta) return n
            if (tipo in lugar) {
                f.seek(p + 4)
                f.write("free".toByteArray())
                f.seek(p + cabeza)
                f.write(ByteArray((largo - cabeza).toInt()))
                n++
            } else if (tipo in adentro) {
                n += recorrer(f, p + cabeza, p + largo)
            }
            p += largo
        }
        return n
    }
}
