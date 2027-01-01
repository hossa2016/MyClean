package com.hossa.limpiafotos

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Cambios por color: rojo, naranja, amarillo, verde, celeste, azul, morado y rosado. De -1 a 1. */
data class Colores(
    val tono: List<Float> = CERO, val viveza: List<Float> = CERO, val luz: List<Float> = CERO,
) {
    val nada get() = tono.all { it == 0f } && viveza.all { it == 0f } && luz.all { it == 0f }

    companion object {
        val CERO = List(8) { 0f }

        /** Dónde está cada color en la rueda, en grados. */
        val CENTROS = floatArrayOf(0f, 30f, 58f, 120f, 180f, 225f, 275f, 322f)
    }
}

data class Efectos(
    val claridad: Float = 0f,
    val neblina: Float = 0f,
    val ruido: Float = 0f,
    val resplandor: Float = 0f,
    val grano: Float = 0f,
    val fuga: Float = 0f,
    val prisma: Float = 0f,
    val enfoque: Float = 0f,
    val franja: Boolean = false,
    val cx: Float = .5f,
    val cy: Float = .5f,
    val tamano: Float = .35f,
) {
    val nada get() = claridad == 0f && neblina == 0f && ruido == 0f && resplandor == 0f && grano == 0f && fuga == 0f &&
        prisma == 0f && enfoque == 0f

    fun mas(o: Efectos, k: Float) = copy(
        claridad = (claridad + o.claridad * k).coerceIn(-1f, 1f), resplandor = min(1f, resplandor + o.resplandor * k),
        grano = min(1f, grano + o.grano * k), fuga = min(1f, fuga + o.fuga * k),
    )
}

/** Color por color y efectos. Se prepara con la foto en chico y se aplica por franjas a cualquier tamaño. */
class Acabado(chica: Plano, private val e: Efectos, private val c: Colores) {
    private val w = chica.w
    private val h = chica.h
    private val base: Guiado?
    private val niebla: Guiado?
    private val aire: FloatArray
    private val poco: Array<FloatArray>?
    private val mucho: Array<FloatArray>?
    private val brillo: Array<FloatArray>?

    // Para cada grado de la rueda, cuánto cambian tono, viveza y luz.
    private val dTono = FloatArray(361)
    private val dViveza = FloatArray(361)
    private val dLuz = FloatArray(361)
    private val hayColores = !c.nada

    init {
        val g = chica.gris()
        val lado = max(w, h)
        base = if (e.claridad != 0f) Guiado(g, g, w, h, max(2, lado / 24), .012f) else null
        if (e.neblina > 0) {
            val minimo = FloatArray(w * h) { min(chica.r[it], min(chica.g[it], chica.b[it])) }
            val r = max(1, lado / 60)
            val oscuro = FloatArray(w * h) { i ->
                var m = 1f
                val x = i % w
                val y = i / w
                for (j in max(0, y - r)..min(h - 1, y + r)) for (k in max(0, x - r)..min(w - 1, x + r)) m = min(m, minimo[j * w + k])
                m
            }
            // El color del aire es el de lo más brumoso de la foto.
            val cuales = oscuro.indices.sortedByDescending { oscuro[it] }.take(max(1, w * h / 500))
            aire = listOf(chica.r, chica.g, chica.b).map { p -> max(.55f, cuales.map { p[it] }.average().toFloat()) }.toFloatArray()
            niebla = Guiado(g, FloatArray(w * h) { 1 - .9f * e.neblina * oscuro[it] / aire.max() }, w, h, max(2, lado / 16), .0008f)
        } else {
            aire = FloatArray(3)
            niebla = null
        }
        if (hayColores) for (a in 0..360) {
            for (k in 0..7) {
                val d = Colores.CENTROS[k]
                val sig = if (k == 7) 360f else Colores.CENTROS[k + 1]
                if (a < d || a > sig) continue
                val t = escalon(0f, 1f, (a - d) / (sig - d))
                val n = (k + 1) % 8
                dTono[a] = (c.tono[k] * (1 - t) + c.tono[n] * t) * 32f
                dViveza[a] = c.viveza[k] * (1 - t) + c.viveza[n] * t
                dLuz[a] = c.luz[k] * (1 - t) + c.luz[n] * t
            }
        }
        if (e.enfoque > 0 || e.resplandor > 0) {
            // Lo borroso se saca de la foto ya con sus colores cambiados.
            val p = IntArray(w * h) { (255 shl 24) or (ocho(chica.r[it]) shl 16) or (ocho(chica.g[it]) shl 8) or ocho(chica.b[it]) }
            val s = FloatArray(3)
            val lista = Array(3) { FloatArray(w * h) }
            for (i in p.indices) {
                tono(chica.r[i], chica.g[i], chica.b[i], (i % w).toFloat(), (i / w).toFloat(), s)
                for (k in 0..2) lista[k][i] = s[k].coerceIn(0f, 1f)
            }
            poco = if (e.enfoque > 0) lista.map { desenfocar(it, w, h, max(1, lado / 260)) }.toTypedArray() else null
            mucho = if (e.enfoque > 0) lista.map { desenfocar(it, w, h, max(2, (lado * (.006f + .028f * e.enfoque)).toInt())) }.toTypedArray() else null
            brillo = if (e.resplandor > 0) lista.map { m ->
                desenfocar(FloatArray(m.size) { m[it] * m[it] }, w, h, max(2, lado / 26))
            }.toTypedArray() else null
        } else {
            poco = null
            mucho = null
            brillo = null
        }
    }

    /** Filas extra que hacen falta arriba y abajo de cada franja. */
    fun margen(ancho: Int, alto: Int) = if (e.ruido > 0) radioRuido(ancho, alto) * 2 else 0

    private fun radioRuido(ancho: Int, alto: Int) = max(2, max(ancho, alto) / 700)

    /** Neblina, claridad y color por color. ([gx], [gy]) es el lugar en la foto chica. */
    private fun tono(r0: Float, g0: Float, b0: Float, gx: Float, gy: Float, s: FloatArray) {
        var r = r0
        var g = g0
        var b = b0
        if (niebla != null) {
            val y = r * .299f + g * .587f + b * .114f
            val t = (bilineal(niebla.a, w, h, gx, gy) * y + bilineal(niebla.b, w, h, gx, gy)).coerceIn(.28f, 1f)
            r = (r - aire[0]) / t + aire[0]
            g = (g - aire[1]) / t + aire[1]
            b = (b - aire[2]) / t + aire[2]
        }
        if (base != null) {
            val y = (r * .299f + g * .587f + b * .114f).coerceIn(0f, 1f)
            val lisa = bilineal(base.a, w, h, gx, gy) * y + bilineal(base.b, w, h, gx, gy)
            // Más fuerte en los medios tonos; lo muy claro y lo muy oscuro ya no tiene a dónde ir.
            val d = (y - lisa) * e.claridad * (if (e.claridad > 0) 1.5f else .8f) * (4 * y * (1 - y)).coerceIn(.15f, 1f)
            r += d
            g += d
            b += d
        }
        if (hayColores) {
            r = r.coerceIn(0f, 1f)
            g = g.coerceIn(0f, 1f)
            b = b.coerceIn(0f, 1f)
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val d = mx - mn
            if (d > .004f) {
                var a = when (mx) {
                    r -> (g - b) / d
                    g -> 2 + (b - r) / d
                    else -> 4 + (r - g) / d
                } * 60
                if (a < 0) a += 360
                val k = a.toInt().coerceIn(0, 360)
                // En los grises el color no es confiable: se entra de a poco.
                val peso = escalon(.02f, .16f, d)
                val l = (mx + mn) / 2
                val viveza = dViveza[k] * peso
                val sat = d * (if (viveza > 0) 1 + viveza * (1.1f - .6f * d) else 1 + viveza)
                val l2 = (l + dLuz[k] * peso * .95f * l * (1 - l)).coerceIn(0f, 1f)
                val tope = min(sat, 2 * min(l2, 1 - l2))
                val a2 = ((a + dTono[k] * peso) % 360 + 360) % 360 / 60
                val x = tope * (1 - abs(a2 % 2 - 1))
                val m = l2 - tope / 2
                val z = a2.toInt()
                r = m + if (z == 0 || z >= 5) tope else if (z == 1 || z == 4) x else 0f
                g = m + if (z == 1 || z == 2) tope else if (z == 0 || z == 3) x else 0f
                b = m + if (z == 3 || z == 4) tope else if (z == 2 || z >= 5) x else 0f
            }
        }
        s[0] = r
        s[1] = g
        s[2] = b
    }

    /** [entrada] trae [arriba] filas de más antes de la primera, y puede traer otras después. */
    fun franja(entrada: IntArray, filasEntrada: Int, arriba: Int, salida: IntArray, filas: Int, ancho: Int, yInicial: Int, alto: Int) {
        val limpia = if (e.ruido > 0) limpiar(entrada, ancho, filasEntrada, alto) else null
        val lado = max(ancho, alto).toFloat()
        val corre = (e.prisma * lado * .009f).roundToInt()
        val s = FloatArray(3)
        val celda = max(1f, lado / 1500f)
        for (f in 0 until filas) {
            val v = (yInicial + f + .5f) / alto
            val gy = (v * h - .5f).coerceIn(0f, h - 1f)
            val fila = (f + arriba) * ancho
            for (x in 0 until ancho) {
                val u = (x + .5f) / ancho
                val gx = (u * w - .5f).coerceIn(0f, w - 1f)
                val i = fila + x
                // El prisma separa los colores más hacia los lados, como un lente viejo.
                val q = if (corre == 0) 0 else (corre * (.35f + 1.3f * abs(u - .5f))).roundToInt()
                val ir = fila + min(ancho - 1, x + q)
                val ib = fila + max(0, x - q)
                var r = if (limpia != null) limpia[0][ir] else ((entrada[ir] shr 16) and 255) / 255f
                var g = if (limpia != null) limpia[1][i] else ((entrada[i] shr 8) and 255) / 255f
                var b = if (limpia != null) limpia[2][ib] else (entrada[ib] and 255) / 255f
                tono(r, g, b, gx, gy, s)
                r = s[0]
                g = s[1]
                b = s[2]
                if (mucho != null && poco != null) {
                    val dy = (v - e.cy) * alto / lado
                    val dx = if (e.franja) 0f else (u - e.cx) * ancho / lado
                    val d = sqrt(dx * dx + dy * dy)
                    val radio = .05f + e.tamano * .5f * (if (e.franja) .6f else 1f)
                    val k = escalon(radio, radio * 1.9f + .05f, d)
                    if (k > 0f) {
                        val k1 = min(1f, k * 3)
                        val k2 = escalon(.2f, 1f, k)
                        fun canal(c0: Float, n: Int): Float {
                            val a = c0 + (bilineal(poco[n], w, h, gx, gy) - c0) * k1
                            return a + (bilineal(mucho[n], w, h, gx, gy) - a) * k2
                        }
                        r = canal(r, 0)
                        g = canal(g, 1)
                        b = canal(b, 2)
                    }
                }
                if (brillo != null) {
                    val k = e.resplandor * .75f
                    r = 1 - (1 - r.coerceIn(0f, 1f)) * (1 - bilineal(brillo[0], w, h, gx, gy) * k)
                    g = 1 - (1 - g.coerceIn(0f, 1f)) * (1 - bilineal(brillo[1], w, h, gx, gy) * k)
                    b = 1 - (1 - b.coerceIn(0f, 1f)) * (1 - bilineal(brillo[2], w, h, gx, gy) * k)
                }
                if (e.fuga > 0) {
                    // Luz naranja que entra por la esquina, y una rosada al otro lado.
                    val a = escalon(1.05f, 0f, sqrt((1 - u) * (1 - u) * 1.5f + v * v * .8f)) * e.fuga
                    val o = escalon(.75f, 0f, sqrt(u * u * 1.8f + (1 - v) * (1 - v) * .7f)) * e.fuga * .6f
                    r = 1 - (1 - r.coerceIn(0f, 1f)) * (1 - a * .85f) * (1 - o * .65f)
                    g = 1 - (1 - g.coerceIn(0f, 1f)) * (1 - a * .42f) * (1 - o * .12f)
                    b = 1 - (1 - b.coerceIn(0f, 1f)) * (1 - a * .12f) * (1 - o * .38f)
                }
                if (e.grano > 0) {
                    // El grano mide lo mismo respecto a la foto en la vista previa y en la copia final.
                    val n = ruido(x / celda, (yInicial + f) / celda)
                    val y = (r * .299f + g * .587f + b * .114f).coerceIn(0f, 1f)
                    val d = n * e.grano * (.05f + .13f * (4 * y * (1 - y)))
                    r += d
                    g += d
                    b += d
                }
                salida[f * ancho + x] = (entrada[i] and (0xFF shl 24)) or (ocho(r) shl 16) or (ocho(g) shl 8) or ocho(b)
            }
        }
    }

    private fun azar(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0xFFFF) / 65535f
    }

    /** Ruido entre -1 y 1, igual para el mismo punto siempre. */
    private fun ruido(x: Float, y: Float): Float {
        val a = x.toInt()
        val b = y.toInt()
        val u = x - a
        val v = y - b
        val p = azar(a, b) + (azar(a + 1, b) - azar(a, b)) * u
        val q = azar(a, b + 1) + (azar(a + 1, b + 1) - azar(a, b + 1)) * u
        return (p + (q - p) * v) * 2 - 1
    }

    /** Quita el ruido sin borrar los contornos; el ruido de color, que se nota más, sale con más fuerza. */
    private fun limpiar(p: IntArray, ancho: Int, filas: Int, alto: Int): Array<FloatArray> {
        val t = Plano.de(p, ancho, filas)
        val r = radioRuido(ancho, alto)
        val y = t.gris()
        val luz = Guiado(y, y, ancho, filas, r, (.0006f + .006f * e.ruido * e.ruido))
        val y2 = FloatArray(y.size) { y[it] + (luz.a[it] * y[it] + luz.b[it] - y[it]) * min(1f, e.ruido * 1.2f) }
        return arrayOf(t.r, t.g, t.b).map { c ->
            val dif = FloatArray(c.size) { c[it] - y[it] }
            val g = Guiado(y, dif, ancho, filas, r, .002f)
            FloatArray(c.size) { y2[it] + dif[it] + (g.a[it] * y[it] + g.b[it] - dif[it]) * min(1f, e.ruido * 1.6f) }
        }.toTypedArray()
    }
}
