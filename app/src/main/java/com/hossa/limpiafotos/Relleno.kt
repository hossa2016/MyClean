package com.hossa.limpiafotos

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** Un cambio sobre la foto misma. El orden importa: cada uno se calculó viendo los anteriores. */
sealed interface Arreglo

/**
 * De dónde sale cada punto del hueco. La rejilla cubre la zona [x0]..[x1] × [y0]..[y1] de la foto (en fracciones)
 * con [w]×[h] celdas; [dx] y [dy] dicen cuántas celdas hay que correrse para encontrar con qué rellenar.
 * Guardar el origen y no los colores deja repetir el borrado en la foto grande sin perder detalle.
 */
class Borrado(
    val x0: Float, val y0: Float, val x1: Float, val y1: Float, val w: Int, val h: Int,
    val hueco: BooleanArray, val dx: ShortArray, val dy: ShortArray,
) : Arreglo

/**
 * Borra un objeto rellenando el hueco con trozos parecidos de la misma foto: primero en chico, para acertar la
 * forma general, y luego cada vez más grande (síntesis por parches con búsqueda aleatoria).
 */
object Relleno {
    private const val R = 3
    /** Lado máximo de la zona en que se busca. */
    const val LADO = 420

    private class Nivel(val w: Int, val h: Int, val r: FloatArray, val g: FloatArray, val b: FloatArray, val hueco: BooleanArray) {
        /** El color que se esperaría en cada punto del hueco, según lo que lo rodea. */
        lateinit var fondo: Array<FloatArray>
        /** Qué tan áspero es cada punto; en el hueco, lo que se esperaría. */
        lateinit var aspero: FloatArray
        /** Qué tan distinto es cada color de los que rodean el hueco. */
        lateinit var extrano: FloatArray
    }

    private fun mitad(n: Nivel): Nivel {
        val w = (n.w + 1) / 2
        val h = (n.h + 1) / 2
        val r = FloatArray(w * h)
        val g = FloatArray(w * h)
        val b = FloatArray(w * h)
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var k = 0
            var total = 0
            var sr = 0f
            var sg = 0f
            var sb = 0f
            for (j in 0..1) for (i in 0..1) {
                val px = 2 * x + i
                val py = 2 * y + j
                if (px >= n.w || py >= n.h) continue
                total++
                val q = py * n.w + px
                if (n.hueco[q]) continue
                sr += n.r[q]
                sg += n.g[q]
                sb += n.b[q]
                k++
            }
            val p = y * w + x
            m[p] = k < total
            if (k > 0) {
                r[p] = sr / k
                g[p] = sg / k
                b[p] = sb / k
            }
        }
        return Nivel(w, h, r, g, b, m)
    }

    /**
     * [px] es la zona de búsqueda y [hueco] lo que hay que quitar. Devuelve los corrimientos en x y en y,
     * o null si no queda de dónde copiar.
     */
    fun buscar(px: IntArray, w: Int, h: Int, hueco: BooleanArray, semilla: Int = 7): Pair<ShortArray, ShortArray>? {
        val niveles = mutableListOf(
            Nivel(
                w, h, FloatArray(w * h) { ((px[it] shr 16) and 255).toFloat() },
                FloatArray(w * h) { ((px[it] shr 8) and 255).toFloat() }, FloatArray(w * h) { (px[it] and 255).toFloat() }, hueco,
            ),
        )
        while (min(niveles.last().w, niveles.last().h) >= 60 && grosor(niveles.last()) > 3) {
            val n = mitad(niveles.last())
            if (fuentes(n).size < 40) break
            niveles += n
        }
        if (fuentes(niveles.first()).size < 40) return null
        val azar = Random(semilla)
        var ox = IntArray(0)
        var oy = IntArray(0)
        for (k in niveles.indices.reversed()) {
            val n = niveles[k]
            n.fondo = arrayOf(n.r, n.g, n.b).map { difundir(it, n.hueco, n.w, n.h) }.toTypedArray()
            n.aspero = aspereza(n)
            n.extrano = extraneza(n)
            val valida = BooleanArray(n.w * n.h)
            val lista = fuentes(n)
            lista.forEach { valida[it] = true }
            if (k == niveles.lastIndex) {
                for (p in n.hueco.indices) if (n.hueco[p]) {
                    n.r[p] = n.fondo[0][p]
                    n.g[p] = n.fondo[1][p]
                    n.b[p] = n.fondo[2][p]
                }
                ox = IntArray(n.w * n.h)
                oy = IntArray(n.w * n.h)
                for (p in ox.indices) {
                    val q = lista[azar.nextInt(lista.size)]
                    ox[p] = q % n.w
                    oy[p] = q / n.w
                }
            } else {
                val a = niveles[k + 1]
                val nx = IntArray(n.w * n.h)
                val ny = IntArray(n.w * n.h)
                for (y in 0 until n.h) for (x in 0 until n.w) {
                    val q = min(y / 2, a.h - 1) * a.w + min(x / 2, a.w - 1)
                    var sx = ox[q] * 2 + x % 2
                    var sy = oy[q] * 2 + y % 2
                    // Si ahí no cabe un trozo entero, sirve el lugar más cercano; uno cualquiera mancharía el resultado.
                    val s = cercana(n, valida, sx, sy) ?: lista[azar.nextInt(lista.size)]
                    sx = s % n.w
                    sy = s / n.w
                    nx[y * n.w + x] = sx
                    ny[y * n.w + x] = sy
                }
                ox = nx
                oy = ny
                votar(n, ox, oy, null)
            }
            val zona = alrededor(n)
            val vueltas = when {
                k == niveles.lastIndex -> 14
                n.w * n.h < 30_000 -> 7
                n.w * n.h < 90_000 -> 4
                else -> 2
            }
            val costo = FloatArray(n.w * n.h)
            repeat(vueltas) { v ->
                emparejar(n, zona, valida, ox, oy, costo, if (v == 0) 4 else 2, azar)
                votar(n, ox, oy, costo)
            }
        }
        return Pair(ShortArray(w * h) { (ox[it] - it % w).toShort() }, ShortArray(w * h) { (oy[it] - it / w).toShort() })
    }

    private fun cercana(n: Nivel, valida: BooleanArray, x: Int, y: Int): Int? {
        for (r in 0..8) for (j in -r..r) for (i in -r..r) {
            if (max(abs(i), abs(j)) != r || x + i !in 0 until n.w || y + j !in 0 until n.h) continue
            val q = (y + j) * n.w + x + i
            if (valida[q]) return q
        }
        return null
    }

    /** Cuántas capas hay que pelar para llegar al centro del hueco. */
    private fun grosor(n: Nivel): Int {
        var m = n.hueco.copyOf()
        var c = 0
        while (c < 400 && m.any { it }) {
            val s = BooleanArray(m.size)
            for (y in 0 until n.h) for (x in 0 until n.w) {
                val p = y * n.w + x
                s[p] = m[p] && (x == 0 || m[p - 1]) && (x == n.w - 1 || m[p + 1]) &&
                    (y == 0 || m[p - n.w]) && (y == n.h - 1 || m[p + n.w])
            }
            m = s
            c++
        }
        return c
    }

    /** Centros de trozos completos, sin tocar el hueco. */
    private fun fuentes(n: Nivel): IntArray {
        val s = IntArray((n.w + 1) * (n.h + 1))
        for (y in 0 until n.h) for (x in 0 until n.w) {
            s[(y + 1) * (n.w + 1) + x + 1] = (if (n.hueco[y * n.w + x]) 1 else 0) +
                s[y * (n.w + 1) + x + 1] + s[(y + 1) * (n.w + 1) + x] - s[y * (n.w + 1) + x]
        }
        val r = ArrayList<Int>()
        for (y in R until n.h - R) for (x in R until n.w - R) {
            val a = s[(y + R + 1) * (n.w + 1) + x + R + 1] - s[(y - R) * (n.w + 1) + x + R + 1] -
                s[(y + R + 1) * (n.w + 1) + x - R] + s[(y - R) * (n.w + 1) + x - R]
            if (a == 0) r += y * n.w + x
        }
        return r.toIntArray()
    }

    /** Todo trozo que toca el hueco, en orden de lectura. */
    private fun alrededor(n: Nivel): IntArray {
        val m = BooleanArray(n.w * n.h)
        for (y in 0 until n.h) for (x in 0 until n.w) if (n.hueco[y * n.w + x]) {
            for (j in max(0, y - R)..min(n.h - 1, y + R)) for (i in max(0, x - R)..min(n.w - 1, x + R)) m[j * n.w + i] = true
        }
        return m.indices.filter { m[it] }.toIntArray()
    }

    private fun distancia(n: Nivel, x: Int, y: Int, sx: Int, sy: Int, tope: Float): Float {
        var s = 0f
        for (j in -R..R) {
            val ty = y + j
            if (ty !in 0 until n.h) continue
            val a = ty * n.w
            val b = (sy + j) * n.w
            for (i in max(-R, -x)..min(R, n.w - 1 - x)) {
                val p = a + x + i
                val q = b + sx + i
                val dr = n.r[p] - n.r[q]
                val dg = n.g[p] - n.g[q]
                val db = n.b[p] - n.b[q]
                val d = dr * dr + dg * dg + db * db
                // Lo que sí se ve en la foto pesa más que lo inventado.
                s += if (n.hueco[p]) d else d * 2.5f
            }
            if (s >= tope) return s
        }
        return s
    }

    private fun emparejar(
        n: Nivel, zona: IntArray, valida: BooleanArray, ox: IntArray, oy: IntArray, costo: FloatArray, pasadas: Int, azar: Random,
    ) {
        val (fr, fg, fb) = n.fondo
        // En una textura (pelo, pasto) los colores se alejan más de lo esperado, y está bien.
        val holgura = 200f + 4f * textura(n, zona)
        val lejos = max(4f, sqrt(n.hueco.count { it } / 3.14f))
        // Lo que no se parece al fondo de alrededor (una cara, otro objeto) cuesta más, para no duplicarlo.
        fun ajeno(p: Int, q: Int): Float {
            if (!n.hueco[p]) return 0f
            val dr = n.r[q] - fr[p]
            val dg = n.g[q] - fg[p]
            val db = n.b[q] - fb[p]
            val lx = (q % n.w - p % n.w) / lejos
            val ly = (q / n.w - p / n.w) / lejos
            // Sin esto gana siempre lo liso o lo borroso, que se parece un poco a todo.
            val t = n.aspero[q] - n.aspero[p]
            return 4f * max(0f, dr * dr + dg * dg + db * db - holgura) + 30f * n.extrano[q] + 60f * t * t + 900f * (lx * lx + ly * ly)
        }
        for (p in zona) costo[p] = distancia(n, p % n.w, p / n.w, ox[p], oy[p], Float.MAX_VALUE) + ajeno(p, oy[p] * n.w + ox[p])
        repeat(pasadas) { k ->
            val paso = if (k % 2 == 0) -1 else 1
            for (t in zona.indices) {
                val p = zona[if (paso < 0) t else zona.size - 1 - t]
                val x = p % n.w
                val y = p / n.w
                fun probar(sx: Int, sy: Int) {
                    if (sx !in 0 until n.w || sy !in 0 until n.h || !valida[sy * n.w + sx]) return
                    if (sx == ox[p] && sy == oy[p]) return
                    val extra = ajeno(p, sy * n.w + sx)
                    if (extra >= costo[p]) return
                    val c = distancia(n, x, y, sx, sy, costo[p] - extra) + extra
                    if (c < costo[p]) {
                        costo[p] = c
                        ox[p] = sx
                        oy[p] = sy
                    }
                }
                if (x + paso in 0 until n.w) probar(ox[p + paso] - paso, oy[p + paso])
                if (y + paso in 0 until n.h) probar(ox[p + paso * n.w], oy[p + paso * n.w] - paso)
                var r = max(n.w, n.h)
                while (r >= 1) {
                    probar(ox[p] + azar.nextInt(-r, r + 1), oy[p] + azar.nextInt(-r, r + 1))
                    r /= 2
                }
            }
        }
    }

    private fun extraneza(n: Nivel): FloatArray {
        val borde = ArrayList<Int>()
        for (y in 0 until n.h) for (x in 0 until n.w) {
            val p = y * n.w + x
            if (n.hueco[p]) continue
            var cerca = false
            for (j in max(-2, -y)..min(2, n.h - 1 - y)) for (i in max(-2, -x)..min(2, n.w - 1 - x)) {
                if (n.hueco[p + j * n.w + i]) cerca = true
            }
            if (cerca) borde += p
        }
        if (borde.isEmpty()) return FloatArray(n.w * n.h)
        val muestra = IntArray(min(borde.size, 96)) { borde[it * borde.size / min(borde.size, 96)] }
        val sola = FloatArray(n.w * n.h) { q ->
            var m = Float.MAX_VALUE
            for (p in muestra) {
                val r = n.r[p] - n.r[q]
                val g = n.g[p] - n.g[q]
                val b = n.b[p] - n.b[q]
                m = min(m, r * r + g * g + b * b)
            }
            min(6000f, max(0f, m - 120f))
        }
        // Cuenta el trozo entero: si no, por la orilla se cuelan pedazos de otra cosa.
        return promediar(sola, n.w, n.h, R)
    }

    private fun aspereza(n: Nivel): FloatArray {
        val d = FloatArray(n.w * n.h)
        val falta = BooleanArray(d.size)
        for (y in 0 until n.h) for (x in 0 until n.w) {
            val p = y * n.w + x
            val a = if (x + 1 < n.w) p + 1 else p - 1
            val b = if (y + 1 < n.h) p + n.w else p - n.w
            falta[p] = n.hueco[p] || n.hueco[a] || n.hueco[b]
            if (!falta[p]) for (q in intArrayOf(a, b)) {
                val i = n.r[p] - n.r[q]
                val j = n.g[p] - n.g[q]
                val k = n.b[p] - n.b[q]
                d[p] += i * i + j * j + k * k
            }
        }
        val s = FloatArray(d.size)
        for (y in 0 until n.h) for (x in 0 until n.w) {
            var t = 0f
            var c = 0
            for (j in max(-2, -y)..min(2, n.h - 1 - y)) for (i in max(-2, -x)..min(2, n.w - 1 - x)) {
                val q = (y + j) * n.w + x + i
                if (falta[q]) continue
                // Con tope, para que un solo borde fuerte no pase por textura.
                t += min(d[q], 2500f)
                c++
            }
            if (c > 0) s[y * n.w + x] = sqrt(t / c)
        }
        return difundir(s, n.hueco, n.w, n.h)
    }

    /** Cuánto varía la foto de un punto al de al lado, justo afuera del hueco. */
    private fun textura(n: Nivel, zona: IntArray): Float {
        val d = ArrayList<Float>()
        for (p in zona) {
            val x = p % n.w
            val y = p / n.w
            if (x + 2 >= n.w || y + 2 >= n.h || n.hueco[p] || n.hueco[p + 2] || n.hueco[p + 2 * n.w]) continue
            for (q in intArrayOf(p + 2, p + 2 * n.w)) {
                val r = n.r[p] - n.r[q]
                val g = n.g[p] - n.g[q]
                val b = n.b[p] - n.b[q]
                d += r * r + g * g + b * b
            }
        }
        // La mediana, para que el borde de un objeto no cuente como textura.
        return if (d.isEmpty()) 0f else d.sorted()[d.size / 2]
    }

    /** Cada punto del hueco queda con el promedio de lo que proponen los trozos que lo cubren. */
    private fun votar(n: Nivel, ox: IntArray, oy: IntArray, costo: FloatArray?) {
        val nr = n.r.copyOf()
        val ng = n.g.copyOf()
        val nb = n.b.copyOf()
        for (y in 0 until n.h) for (x in 0 until n.w) {
            val p = y * n.w + x
            if (!n.hueco[p]) continue
            var menor = Float.MAX_VALUE
            if (costo != null) for (j in max(-R, -y)..min(R, n.h - 1 - y)) for (i in max(-R, -x)..min(R, n.w - 1 - x)) {
                menor = min(menor, costo[p + j * n.w + i])
            }
            var s = 0f
            var sr = 0f
            var sg = 0f
            var sb = 0f
            for (j in max(-R, -y)..min(R, n.h - 1 - y)) for (i in max(-R, -x)..min(R, n.w - 1 - x)) {
                val q = p + j * n.w + i
                val fx = ox[q] - i
                val fy = oy[q] - j
                if (fx !in 0 until n.w || fy !in 0 until n.h) continue
                val f = fy * n.w + fx
                if (n.hueco[f]) continue
                val k = if (costo == null) 1f else exp(-(costo[q] - menor) / (menor * .6f + 900f)) + 1e-4f
                sr += n.r[f] * k
                sg += n.g[f] * k
                sb += n.b[f] * k
                s += k
            }
            if (s > 0) {
                nr[p] = sr / s
                ng[p] = sg / s
                nb[p] = sb / s
            }
        }
        nr.copyInto(n.r)
        ng.copyInto(n.g)
        nb.copyInto(n.b)
    }

    /**
     * Rellena [p], que es la misma zona de la foto a cualquier tamaño ([w]×[h]). El borde del hueco se funde para que
     * no quede costura.
     */
    fun aplicar(p: IntArray, w: Int, h: Int, z: Borrado) {
        val kx = w / z.w.toFloat()
        val ky = h / z.h.toFloat()
        val borde = suavizar(z.hueco, z.w, z.h)
        val origen = p.copyOf()
        val tono = tonos(p, w, h, z)
        for (y in 0 until h) {
            val gy = ((y + .5f) / ky - .5f).coerceIn(0f, z.h - 1f)
            val cy = gy.roundToInt()
            for (x in 0 until w) {
                val gx = ((x + .5f) / kx - .5f).coerceIn(0f, z.w - 1f)
                val a = bilineal(borde, z.w, z.h, gx, gy)
                if (a <= .004f) continue
                val cx = gx.roundToInt()
                var s = 0f
                var r = 0f
                var g = 0f
                var b = 0f
                for (j in -2..2) for (i in -2..2) {
                    val qx = cx + i
                    val qy = cy + j
                    if (qx !in 0 until z.w || qy !in 0 until z.h) continue
                    val q = qy * z.w + qx
                    val fx = (x + z.dx[q] * kx).roundToInt()
                    val fy = (y + z.dy[q] * ky).roundToInt()
                    if (fx !in 0 until w || fy !in 0 until h) continue
                    // El trozo elegido no toca el hueco, pero al correrse un poco sí podría.
                    if (z.hueco[min(z.h - 1, (fy / ky).toInt()) * z.w + min(z.w - 1, (fx / kx).toInt())]) continue
                    val d = (qx - gx) * (qx - gx) + (qy - gy) * (qy - gy)
                    val k = exp(-d * .9f)
                    val c = origen[fy * w + fx]
                    r += ((c shr 16) and 255) * k
                    g += ((c shr 8) and 255) * k
                    b += (c and 255) * k
                    s += k
                }
                if (s <= 0f) continue
                val c = origen[y * w + x]
                fun canal(nuevo: Float, d: Int): Int {
                    val v = ((c shr d) and 255).toFloat()
                    return (v + (nuevo / s + bilineal(tono[d / 8], z.w, z.h, gx, gy) - v) * a + .5f).toInt().coerceIn(0, 255) shl d
                }
                p[y * w + x] = (c and (0xFF shl 24)) or canal(r, 16) or canal(g, 8) or canal(b, 0)
            }
        }
    }

    /**
     * Cuánto hay que aclarar u oscurecer el relleno (por canal: azul, verde, rojo) para que empate con el borde.
     * La diferencia se mide justo afuera del hueco y se reparte hacia adentro.
     */
    private fun tonos(p: IntArray, w: Int, h: Int, z: Borrado): Array<FloatArray> {
        val kx = w / z.w.toFloat()
        val ky = h / z.h.toFloat()
        // Un promedio de varios puntos por celda, para que el grano no cuente como diferencia de tono.
        fun color(cx: Int, cy: Int, d: Int): Float {
            var s = 0f
            for (j in 0..2) for (i in 0..2) {
                val x = min(w - 1, ((cx + (i + .5f) / 3) * kx).toInt())
                val y = min(h - 1, ((cy + (j + .5f) / 3) * ky).toInt())
                s += (p[y * w + x] shr d) and 255
            }
            return s / 9
        }
        val borde = suavizar(z.hueco, z.w, z.h)
        val falta = BooleanArray(z.w * z.h) { z.hueco[it] || borde[it] <= 0f }
        return Array(3) { k ->
            val dif = FloatArray(z.w * z.h)
            for (q in dif.indices) if (!falta[q]) {
                val x = q % z.w
                val y = q / z.w
                val fx = x + z.dx[q]
                val fy = y + z.dy[q]
                if (fx in 0 until z.w && fy in 0 until z.h) dif[q] = (color(x, y, k * 8) - color(fx, fy, k * 8)).coerceIn(-22f, 22f)
            }
            difundir(dif, falta, z.w, z.h)
        }
    }

    /** Completa los puntos que faltan con una transición suave entre los conocidos (de grueso a fino). */
    private fun difundir(v: FloatArray, falta: BooleanArray, w: Int, h: Int): FloatArray {
        if (w < 2 || h < 2 || falta.none { it }) return v.copyOf()
        val w2 = (w + 1) / 2
        val h2 = (h + 1) / 2
        val s = FloatArray(w2 * h2)
        val k = IntArray(w2 * h2)
        for (y in 0 until h) for (x in 0 until w) if (!falta[y * w + x]) {
            val q = y / 2 * w2 + x / 2
            s[q] += v[y * w + x]
            k[q]++
        }
        for (q in s.indices) if (k[q] > 0) s[q] /= k[q].toFloat()
        val gruesa = difundir(s, BooleanArray(s.size) { k[it] == 0 }, w2, h2)
        val r = FloatArray(w * h) { p ->
            if (!falta[p]) v[p]
            else bilineal(gruesa, w2, h2, ((p % w) / 2f - .25f).coerceAtLeast(0f), ((p / w) / 2f - .25f).coerceAtLeast(0f))
        }
        repeat(if (w * h < 20_000) 60 else 10) {
            for (y in 0 until h) for (x in 0 until w) {
                val p = y * w + x
                if (falta[p]) r[p] = (r[if (x > 0) p - 1 else p] + r[if (x < w - 1) p + 1 else p] +
                    r[if (y > 0) p - w else p] + r[if (y < h - 1) p + w else p]) / 4
            }
        }
        return r
    }

    /** 1 en todo el hueco, y de ahí baja a 0 en dos celdas hacia afuera. */
    private fun suavizar(m: BooleanArray, w: Int, h: Int): FloatArray {
        val s = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (m[y * w + x]) {
                s[y * w + x] = 1f
                continue
            }
            var v = 0f
            for (j in max(-2, -y)..min(2, h - 1 - y)) for (i in max(-2, -x)..min(2, w - 1 - x)) {
                if (m[(y + j) * w + x + i]) v = max(v, 1f - max(abs(i), abs(j)) / 3f)
            }
            s[y * w + x] = v
        }
        return s
    }
}

/** Valor de una rejilla entre sus puntos. */
fun bilineal(m: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
    val x0 = x.toInt().coerceIn(0, w - 1)
    val y0 = y.toInt().coerceIn(0, h - 1)
    val x1 = min(w - 1, x0 + 1)
    val y1 = min(h - 1, y0 + 1)
    val u = x - x0
    val v = y - y0
    val a = m[y0 * w + x0] + (m[y0 * w + x1] - m[y0 * w + x0]) * u
    val b = m[y1 * w + x0] + (m[y1 * w + x1] - m[y1 * w + x0]) * u
    return a + (b - a) * v
}
