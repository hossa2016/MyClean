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

    fun guardar(ids: Set<Long>) {
        try {
            val t = File(archivo.path + ".tmp")
            t.writeText(ids.joinToString("") { "$it\n" })
            t.renameTo(archivo)
        } catch (e: Exception) {
            // Queda la versión anterior.
        }
    }
}

/** Resultado del último análisis. [version] cambia si Android renumera la galería, y entonces no sirve. */
class AnalisisGuardado(
    val todas: Set<Long>, val exactas: List<List<Long>>, val parecidas: List<List<Long>>, val borrosas: List<Long>,
) {
    fun texto(version: String): String = buildString {
        append("1 ").append(version.replace('\n', ' ')).append('\n')
        append("t ").append(todas.joinToString(",")).append('\n')
        exactas.forEach { append("e ").append(it.joinToString(",")).append('\n') }
        parecidas.forEach { append("p ").append(it.joinToString(",")).append('\n') }
        append("b ").append(borrosas.joinToString(",")).append("\nfin")
    }

    companion object {
        fun leer(texto: String, version: String): AnalisisGuardado? {
            val l = texto.lines()
            if (l.first() != "1 " + version.replace('\n', ' ') || l.last() != "fin") return null
            fun de(c: Char) = l.drop(1).filter { it.startsWith("$c ") }.map { x -> x.drop(2).split(',').mapNotNull { it.toLongOrNull() } }
            return AnalisisGuardado(de('t').flatten().toSet(), de('e'), de('p'), de('b').flatten())
        }
    }
}
