package com.hossa.limpiafotos

import java.io.File
import java.io.RandomAccessFile
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Carpeta o archivo dentro del mapa de espacio. */
class Nodo(val nombre: String, val ruta: String, val peso: Long, val esCarpeta: Boolean, val hijos: List<Nodo>)

class Cuadro(val x: Float, val y: Float, val ancho: Float, val alto: Float)

object Espacio {
    fun arbol(raiz: File, nombre: String, seguir: () -> Boolean = { true }): Nodo {
        val privadas = setOf(
            File(raiz, "Android/data"), File(raiz, "Android/obb"), File(raiz, PapeleraArchivos.CARPETA),
        )
        fun leer(f: File, titulo: String): Nodo {
            if (!f.isDirectory) return Nodo(titulo, f.path, f.length(), false, emptyList())
            if (f in privadas || !seguir()) return Nodo(titulo, f.path, 0, true, emptyList())
            val hijos = f.listFiles().orEmpty().map { leer(it, it.name) }.filter { it.peso > 0 }
            return Nodo(titulo, f.path, hijos.sumOf { it.peso }, true, hijos.sortedByDescending { it.peso })
        }
        return leer(raiz, nombre)
    }

    /** Reparte el rectángulo en cuadros proporcionales al peso, lo más cuadrados posible. */
    fun repartir(pesos: List<Long>, ancho: Float, alto: Float): List<Cuadro> {
        val total = pesos.sumOf { it.toDouble() }
        if (total <= 0 || ancho <= 0 || alto <= 0) return emptyList()
        val areas = pesos.map { it / total * ancho * alto }
        val salida = mutableListOf<Cuadro>()
        var x = 0.0
        var y = 0.0
        var w = ancho.toDouble()
        var h = alto.toDouble()
        var i = 0
        while (i < areas.size) {
            val lado = max(min(w, h), 1e-6)
            fun peor(suma: Double, mayor: Double, menor: Double) =
                max(lado * lado * mayor / (suma * suma), suma * suma / (lado * lado * max(menor, 1e-9)))
            var fin = i + 1
            var suma = areas[i]
            while (fin < areas.size) {
                val nueva = suma + areas[fin]
                if (peor(nueva, areas[i], areas[fin]) > peor(suma, areas[i], areas[fin - 1])) break
                suma = nueva
                fin++
            }
            val grosor = suma / lado
            var corrido = 0.0
            for (k in i until fin) {
                val largo = areas[k] / max(grosor, 1e-9)
                salida += if (w >= h) {
                    Cuadro(x.toFloat(), (y + corrido).toFloat(), grosor.toFloat(), largo.toFloat())
                } else {
                    Cuadro((x + corrido).toFloat(), y.toFloat(), largo.toFloat(), grosor.toFloat())
                }
                corrido += largo
            }
            if (w >= h) {
                x += grosor
                w -= grosor
            } else {
                y += grosor
                h -= grosor
            }
            i = fin
        }
        return salida
    }

    fun categoriaWhatsApp(ruta: String): String = when {
        "/.Statuses/" in ruta -> "Estados"
        "/WhatsApp Voice Notes/" in ruta || "/WhatsApp Business Voice Notes/" in ruta -> "Notas de voz"
        " Video" in ruta.substringBeforeLast('/') -> "Videos"
        " Images/" in ruta -> "Fotos"
        " Audio/" in ruta -> "Audios"
        " Documents/" in ruta -> "Documentos"
        " Stickers/" in ruta -> "Stickers"
        " Animated Gifs/" in ruta -> "GIF"
        else -> "Otros"
    }
}

object Nitidez {
    private const val PARTES = 4

    /**
     * Mide bordes en 16 zonas y devuelve la segunda más nítida. Así un retrato con el
     * fondo desenfocado a propósito no cuenta como foto borrosa.
     */
    fun medir(pixeles: IntArray, w: Int, h: Int): Int {
        if (w < 32 || h < 32) return Int.MAX_VALUE
        val gris = IntArray(w * h) {
            val p = pixeles[it]
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        val zonas = DoubleArray(PARTES * PARTES)
        for (zy in 0 until PARTES) for (zx in 0 until PARTES) {
            var n = 0
            var suma = 0.0
            var cuadrados = 0.0
            for (y in max(1, zy * h / PARTES) until min(h - 1, (zy + 1) * h / PARTES)) {
                for (x in max(1, zx * w / PARTES) until min(w - 1, (zx + 1) * w / PARTES)) {
                    val i = y * w + x
                    val v = 4 * gris[i] - gris[i - 1] - gris[i + 1] - gris[i - w] - gris[i + w]
                    n++
                    suma += v
                    cuadrados += v.toDouble() * v
                }
            }
            if (n > 0) zonas[zy * PARTES + zx] = sqrt(cuadrados / n - (suma / n) * (suma / n))
        }
        zonas.sort()
        return (zonas[zonas.size - 2] * 10).toInt()
    }
}

/** Escribe la fecha original dentro de un MP4, para que la galería no lo ponga como nuevo. */
object FechaMp4 {
    private const val DESDE_1904 = 2_082_844_800L

    fun poner(archivo: File, momento: Long): Boolean {
        val segundos = momento / 1000 + DESDE_1904
        RandomAccessFile(archivo, "rw").use { f ->
            val moov = caja(f, 0, f.length(), "moov") ?: return false
            val mvhd = caja(f, moov.first, moov.second, "mvhd") ?: return false
            f.seek(mvhd.first)
            val version = f.read()
            f.seek(mvhd.first + 4)
            if (version == 1) repeat(2) { f.writeLong(segundos) } else repeat(2) { f.writeInt(segundos.toInt()) }
            return true
        }
    }

    /** Devuelve inicio y fin del contenido de la caja pedida. */
    private fun caja(f: RandomAccessFile, desde: Long, hasta: Long, tipo: String): Pair<Long, Long>? {
        var p = desde
        while (p + 8 <= hasta) {
            f.seek(p)
            var largo = f.readInt().toLong() and 0xFFFFFFFFL
            val nombre = ByteArray(4).also { f.readFully(it) }.toString(Charsets.ISO_8859_1)
            var cabeza = 8L
            if (largo == 1L) {
                largo = f.readLong()
                cabeza = 16
            } else if (largo == 0L) {
                largo = hasta - p
            }
            if (largo < cabeza) return null
            if (nombre == tipo) return p + cabeza to p + largo
            p += largo
        }
        return null
    }
}

/**
 * La fecha que traen los nombres como IMG_20230512_181500 o IMG-20230512-WA0001. Android no guarda
 * cuándo se tomaron las fotos copiadas o recibidas por WhatsApp, y sin esto parecerían de hoy.
 */
object FechaNombre {
    private val forma = Regex(
        "(?<![0-9])((?:19|20)[0-9]{2})[-_.]?([0-9]{2})[-_.]?([0-9]{2})(?:[-_ .T]+([0-9]{2})[-_.:]?([0-9]{2})[-_.:]?([0-9]{2}))?(?![0-9]{5})",
    )

    fun leer(nombre: String, zona: ZoneId = ZoneId.systemDefault(), hoy: LocalDate = LocalDate.now(zona)): Long? {
        for (m in forma.findAll(nombre)) {
            val (a, me, d, h, mi, s) = m.destructured
            val fecha = try {
                LocalDate.of(a.toInt(), me.toInt(), d.toInt())
            } catch (e: DateTimeException) {
                continue
            }
            if (fecha.year < 1990 || fecha.isAfter(hoy)) continue
            val hora = try {
                if (h.isEmpty()) LocalTime.NOON else LocalTime.of(h.toInt(), mi.toInt(), s.toInt())
            } catch (e: DateTimeException) {
                LocalTime.NOON
            }
            return fecha.atTime(hora).atZone(zona).toInstant().toEpochMilli()
        }
        return null
    }
}
