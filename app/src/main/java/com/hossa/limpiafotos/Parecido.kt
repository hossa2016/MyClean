package com.hossa.limpiafotos

import kotlin.math.abs

/**
 * Lógica pura (sin Android) para reconocer fotos parecidas.
 * Está aparte para poder probarla sin teléfono.
 */
data class Huella(
    val id: Long,
    val momento: Long,
    val bits: Long,
    val rojo: Int,
    val verde: Int,
    val azul: Int,
    /** Diferencia entre la zona más clara y la más oscura; baja = imagen casi lisa. */
    val contraste: Int,
    /** Ver [Nitidez]: más alto = más nítida. */
    val nitidez: Int = Int.MAX_VALUE,
)

object Parecido {
    const val ANCHO = 9
    const val ALTO = 8

    private const val UNA_HORA = 60L * 60 * 1000
    private const val MAX_BITS_MISMO_RATO = 10
    private const val MAX_BITS_OTRO_DIA = 4
    private const val MAX_COLOR = 28
    private const val MIN_CONTRASTE = 24

    /** Reduce la imagen a 9x8 zonas y guarda si cada zona es más clara que la de su derecha. */
    fun huella(id: Long, momento: Long, pixeles: IntArray, w: Int, h: Int): Huella? {
        if (w < ANCHO || h < ALTO) return null
        val zonas = IntArray(ANCHO * ALTO)
        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        for (zy in 0 until ALTO) {
            val y0 = zy * h / ALTO
            val y1 = (zy + 1) * h / ALTO
            for (zx in 0 until ANCHO) {
                val x0 = zx * w / ANCHO
                val x1 = (zx + 1) * w / ANCHO
                var r = 0L
                var g = 0L
                var b = 0L
                for (y in y0 until y1) for (x in x0 until x1) {
                    val p = pixeles[y * w + x]
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                }
                val n = ((y1 - y0) * (x1 - x0)).toLong()
                zonas[zy * ANCHO + zx] = ((r * 299 + g * 587 + b * 114) / (1000 * n)).toInt()
                totalR += r
                totalG += g
                totalB += b
            }
        }
        var bits = 0L
        for (y in 0 until ALTO) for (x in 0 until ANCHO - 1) {
            bits = bits shl 1
            if (zonas[y * ANCHO + x] > zonas[y * ANCHO + x + 1]) bits = bits or 1L
        }
        val total = w.toLong() * h
        return Huella(
            id, momento, bits,
            (totalR / total).toInt(), (totalG / total).toInt(), (totalB / total).toInt(),
            zonas.max() - zonas.min(),
        )
    }

    fun seParecen(a: Huella, b: Huella): Boolean {
        val mismoRato = abs(a.momento - b.momento) <= UNA_HORA
        val limite = if (mismoRato) MAX_BITS_MISMO_RATO else MAX_BITS_OTRO_DIA
        return java.lang.Long.bitCount(a.bits xor b.bits) <= limite &&
            abs(a.rojo - b.rojo) <= MAX_COLOR &&
            abs(a.verde - b.verde) <= MAX_COLOR &&
            abs(a.azul - b.azul) <= MAX_COLOR
    }

    private const val TRAMOS = 5
    private const val ANCHO_TRAMO = 13

    /** Trece bits de la huella; el último tramo tiene doce. */
    private fun tramo(bits: Long, t: Int) = (bits ushr (t * ANCHO_TRAMO)).toInt() and ((1 shl ANCHO_TRAMO) - 1)

    /**
     * Cada foto se compara con la primera del grupo, no con la última agregada,
     * para que una cadena de cambios pequeños no junte fotos distintas.
     */
    fun agrupar(huellas: List<Huella>, seguir: () -> Boolean = { true }): List<List<Long>> {
        // Las imágenes casi lisas se confunden todas entre sí: se descartan.
        val orden = huellas.filter { it.contraste >= MIN_CONTRASTE }.sortedBy { it.momento }
        val n = orden.size
        // En arreglos sencillos y mirando primero los bits: son millones de comparaciones.
        val bits = LongArray(n) { orden[it].bits }
        val hora = LongArray(n) { orden[it].momento }
        val usada = BooleanArray(n)
        // De otro día solo valen 4 bits distintos de 64: partidos en 5 tramos, al menos uno tiene que ser idéntico.
        // Basta mirar las que comparten un tramo, en vez de todas contra todas.
        val sigue = Array(TRAMOS) { IntArray(n) }
        for (t in 0 until TRAMOS) {
            val ultima = IntArray(1 shl ANCHO_TRAMO) { n }
            for (i in n - 1 downTo 0) {
                val k = tramo(bits[i], t)
                sigue[t][i] = ultima[k]
                ultima[k] = i
            }
        }
        val grupos = mutableListOf<List<Long>>()
        for (i in 0 until n) {
            if (usada[i]) continue
            if (i and 63 == 0 && !seguir()) return grupos
            val x = bits[i]
            val limiteHora = hora[i] + UNA_HORA
            val iguales = mutableListOf<Int>()
            fun mirar(j: Int) {
                if (usada[j] || !seParecen(orden[i], orden[j])) return
                usada[j] = true
                iguales.add(j)
            }
            var j = i + 1
            while (j < n && hora[j] <= limiteHora) {
                if (java.lang.Long.bitCount(x xor bits[j]) <= MAX_BITS_MISMO_RATO) mirar(j)
                j++
            }
            for (t in 0 until TRAMOS) {
                var k = sigue[t][i]
                while (k < n) {
                    if (java.lang.Long.bitCount(x xor bits[k]) <= MAX_BITS_OTRO_DIA) mirar(k)
                    k = sigue[t][k]
                }
            }
            if (iguales.isNotEmpty()) grupos.add(listOf(orden[i].id) + iguales.sorted().map { orden[it].id })
        }
        return grupos
    }

    /**
     * Garantiza que en cada grupo de copias exactas quede al menos una sin marcar.
     * El primer elemento de cada grupo es el que se sugiere conservar.
     */
    fun dejarUna(grupos: List<List<Long>>, marcadas: Set<Long>): Set<Long> {
        val salida = marcadas.toMutableSet()
        for (g in grupos) if (g.isNotEmpty() && g.all { it in salida }) salida.remove(g.first())
        return salida
    }
}
