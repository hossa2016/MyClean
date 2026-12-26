package com.hossa.limpiafotos

import java.io.File

/** Ids en un archivo al que solo se le agrega: «5» entra, «-5» sale. Así cada gesto cuesta lo mismo siempre. */
class Libreta(private val archivo: File) {
    fun leer(): Set<Long> {
        val s = HashSet<Long>()
        var lineas = 0
        try {
            if (archivo.exists()) archivo.forEachLine { l ->
                val n = l.toLongOrNull() ?: return@forEachLine
                lineas++
                if (n < 0) s.remove(-n) else s.add(n)
            }
        } catch (e: Exception) {
            // Lo que se alcanzó a leer sirve igual.
        }
        if (lineas > s.size * 2 + 1000) guardar(s)
        return s
    }

    fun poner(id: Long) = anotar(id)
    fun quitar(id: Long) = anotar(-id)

    private fun anotar(n: Long) {
        try {
            archivo.appendText("$n\n")
        } catch (e: Exception) {
            // Sin espacio: se pierde esta decisión, no la foto.
        }
    }

    /** false si no se pudo; entonces queda la versión anterior. */
    fun guardar(ids: Set<Long>): Boolean = try {
        val t = File(archivo.path + ".tmp")
        t.writeText(ids.joinToString("") { "$it\n" })
        t.renameTo(archivo)
    } catch (e: Exception) {
        false
    }
}

/**
 * Resultado del último análisis. [todas] lleva la firma de cada foto: si otra app la cambió, ya no vale lo
 * que se sabía de ella. [version] cambia si Android renumera la galería, y entonces no sirve.
 */
class AnalisisGuardado(
    val todas: Map<Long, Long>, val exactas: List<List<Long>>, val parecidas: List<List<Long>>, val borrosas: List<Long>,
) {
    fun texto(version: String): String = buildString {
        append("2 ").append(version.replace('\n', ' ')).append('\n')
        append("t ").append(todas.entries.joinToString(",") { "${it.key}:${it.value}" }).append('\n')
        exactas.forEach { append("e ").append(it.joinToString(",")).append('\n') }
        parecidas.forEach { append("p ").append(it.joinToString(",")).append('\n') }
        append("b ").append(borrosas.joinToString(",")).append("\nfin")
    }

    companion object {
        fun leer(texto: String, version: String): AnalisisGuardado? {
            val l = texto.lines()
            if (l.first() != "2 " + version.replace('\n', ' ') || l.last() != "fin") return null
            fun de(c: Char) = l.drop(1).filter { it.startsWith("$c ") }.map { x -> x.drop(2).split(',').mapNotNull { it.toLongOrNull() } }
            val todas = l.filter { it.startsWith("t ") }.flatMap { it.drop(2).split(',') }.mapNotNull { x ->
                val p = x.split(':')
                p[0].toLongOrNull()?.let { id -> p.getOrNull(1)?.toLongOrNull()?.let { id to it } }
            }.toMap()
            return AnalisisGuardado(todas, de('e'), de('p'), de('b').flatten())
        }
    }
}
