package com.hossa.limpiafotos

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Imagen en coma flotante, de 0 a 1, para los cálculos que se hacen en chico. */
class Plano(val w: Int, val h: Int, val r: FloatArray, val g: FloatArray, val b: FloatArray) {
    fun gris() = FloatArray(w * h) { r[it] * .299f + g[it] * .587f + b[it] * .114f }

    companion object {
        fun de(p: IntArray, w: Int, h: Int) = Plano(
            w, h, FloatArray(w * h) { ((p[it] shr 16) and 255) / 255f },
            FloatArray(w * h) { ((p[it] shr 8) and 255) / 255f }, FloatArray(w * h) { (p[it] and 255) / 255f },
        )

        /** Reduce promediando, hasta que el lado mayor sea [lado]. Si ya es más chica, queda igual. */
        fun reducir(p: IntArray, w: Int, h: Int, lado: Int): Plano {
            val k = lado / max(w, h).toFloat()
            if (k >= 1f) return de(p, w, h)
            val nw = max(1, (w * k).toInt())
            val nh = max(1, (h * k).toInt())
            val r = FloatArray(nw * nh)
            val g = FloatArray(nw * nh)
            val b = FloatArray(nw * nh)
            val n = IntArray(nw * nh)
            for (y in 0 until h) {
                val fila = min(nh - 1, (y * nh.toLong() / h).toInt()) * nw
                for (x in 0 until w) {
                    val q = fila + min(nw - 1, (x * nw.toLong() / w).toInt())
                    val c = p[y * w + x]
                    r[q] += ((c shr 16) and 255) / 255f
                    g[q] += ((c shr 8) and 255) / 255f
                    b[q] += (c and 255) / 255f
                    n[q]++
                }
            }
            for (q in n.indices) {
                val m = max(1, n[q])
                r[q] /= m.toFloat()
                g[q] /= m.toFloat()
                b[q] /= m.toFloat()
            }
            return Plano(nw, nh, r, g, b)
        }
    }
}

/** Promedio en un cuadro de lado 2·[radio]+1, a costo fijo por punto. */
fun promediar(m: FloatArray, w: Int, h: Int, radio: Int): FloatArray {
    if (radio < 1) return m.copyOf()
    val a = FloatArray(w * h)
    val s = FloatArray(w * h)
    val n = 2f * radio + 1
    for (y in 0 until h) {
        val f = y * w
        var t = 0f
        for (k in -radio..radio) t += m[f + k.coerceIn(0, w - 1)]
        for (x in 0 until w) {
            a[f + x] = t / n
            t += m[f + min(w - 1, x + radio + 1)] - m[f + max(0, x - radio)]
        }
    }
    val col = FloatArray(w)
    for (k in -radio..radio) {
        val f = k.coerceIn(0, h - 1) * w
        for (x in 0 until w) col[x] += a[f + x]
    }
    for (y in 0 until h) {
        val entra = min(h - 1, y + radio + 1) * w
        val sale = max(0, y - radio) * w
        for (x in 0 until w) {
            s[y * w + x] = col[x] / n
            col[x] += a[entra + x] - a[sale + x]
        }
    }
    return s
}

/** Tres pasadas de promedio se ven como un desenfoque de verdad, sin cuadros. */
fun desenfocar(m: FloatArray, w: Int, h: Int, radio: Int): FloatArray {
    if (radio < 1) return m.copyOf()
    val r = max(1, radio * 3 / 5)
    return promediar(promediar(promediar(m, w, h, r), w, h, r), w, h, r)
}

/**
 * Filtro guiado: cómo escribir [m] como «a·guía + b» en cada zona. Así un mapa calculado en chico
 * sigue los bordes de la foto grande.
 */
class Guiado(guia: FloatArray, m: FloatArray, val w: Int, val h: Int, radio: Int, eps: Float) {
    val a: FloatArray
    val b: FloatArray

    init {
        val mg = promediar(guia, w, h, radio)
        val mm = promediar(m, w, h, radio)
        val gg = promediar(FloatArray(guia.size) { guia[it] * guia[it] }, w, h, radio)
        val gm = promediar(FloatArray(guia.size) { guia[it] * m[it] }, w, h, radio)
        val x = FloatArray(guia.size) { (gm[it] - mg[it] * mm[it]) / (gg[it] - mg[it] * mg[it] + eps) }
        val y = FloatArray(guia.size) { mm[it] - x[it] * mg[it] }
        a = promediar(x, w, h, radio)
        b = promediar(y, w, h, radio)
    }
}

/** Qué parte de la foto es la persona (1) y qué parte es el fondo (0). Cubre la foto entera. */
class Mascara(val w: Int, val h: Int, val a: FloatArray) {
    fun en(u: Float, v: Float) = bilineal(a, w, h, (u * w - .5f).coerceIn(0f, w - 1f), (v * h - .5f).coerceIn(0f, h - 1f))

    val vacia get() = a.none { it > .5f }

    /**
     * Pinta con el dedo: [puntos] son pares x, y en fracciones y [radio] va en fracciones del ancho.
     * El borde del pincel se acomoda solo al contorno que tenga cerca.
     */
    fun pintar(puntos: FloatArray, radio: Float, agregar: Boolean, guia: Plano): Mascara {
        val r = max(1.5f, radio * w)
        val t = FloatArray(w * h)
        recorrer(puntos, w, h, r) { x, y -> sello(t, w, h, x, y, r) }
        val fino = Guiado(guia.gris(), t, w, h, max(2, (r / 3).toInt()), 2e-4f)
        val g = guia.gris()
        return Mascara(
            w, h,
            FloatArray(w * h) { i ->
                // Solo cambia donde pasó el dedo, pero dentro respeta el contorno.
                val k = if (t[i] <= 0f) 0f else min(t[i], escalon(.25f, .7f, fino.a[i] * g[i] + fino.b[i]))
                if (agregar) max(a[i], k) else min(a[i], 1 - k)
            },
        )
    }

    fun alReves() = Mascara(w, h, FloatArray(a.size) { 1 - a[it] })

    companion object {
        const val LADO = 768

        /** Lleva una máscara burda a los contornos reales de la foto. */
        fun ajustar(burda: FloatArray, bw: Int, bh: Int, guia: Plano): Mascara {
            val w = guia.w
            val h = guia.h
            val m = FloatArray(w * h) { i ->
                bilineal(
                    burda, bw, bh, ((i % w + .5f) * bw / w - .5f).coerceIn(0f, bw - 1f),
                    ((i / w + .5f) * bh / h - .5f).coerceIn(0f, bh - 1f),
                )
            }
            val g = guia.gris()
            val f = Guiado(g, m, w, h, max(2, max(w, h) / 90), 1e-4f)
            return Mascara(w, h, FloatArray(w * h) { escalon(.22f, .9f, f.a[it] * g[it] + f.b[it]) })
        }
    }
}

fun escalon(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Llama a [en] a lo largo del trazo, lo bastante seguido para que no queden huecos. */
inline fun recorrer(p: FloatArray, w: Int, h: Int, r: Float, en: (Float, Float) -> Unit) {
    for (i in 0 until p.size / 2) {
        val x = p[2 * i] * w
        val y = p[2 * i + 1] * h
        if (i == 0) {
            en(x, y)
            continue
        }
        val ax = p[2 * i - 2] * w
        val ay = p[2 * i - 1] * h
        val n = max(1, ceil(sqrt((x - ax) * (x - ax) + (y - ay) * (y - ay)) / max(1f, r * .3f)).toInt())
        for (k in 1..n) en(ax + (x - ax) * k / n, ay + (y - ay) * k / n)
    }
}

/** Un toque redondo, duro por dentro y suave en el último punto. */
fun sello(m: FloatArray, w: Int, h: Int, cx: Float, cy: Float, r: Float) {
    for (y in max(0, (cy - r - 1).toInt())..min(h - 1, (cy + r + 1).toInt())) {
        for (x in max(0, (cx - r - 1).toInt())..min(w - 1, (cx + r + 1).toInt())) {
            val d = sqrt((x + .5f - cx) * (x + .5f - cx) + (y + .5f - cy) * (y + .5f - cy))
            m[y * w + x] = max(m[y * w + x], (r + .5f - d).coerceIn(0f, 1f))
        }
    }
}

/** Rellena un contorno cerrado ([p] = pares x, y en puntos de la rejilla). */
fun rellenar(p: FloatArray, w: Int, h: Int): FloatArray {
    val m = FloatArray(w * h)
    val n = p.size / 2
    if (n < 3) return m
    val cortes = FloatArray(n)
    for (y in 0 until h) {
        for (s in 0 until 4) {
            val cy = y + (s + .5f) / 4
            var k = 0
            for (i in 0 until n) {
                val j = (i + 1) % n
                val y0 = p[2 * i + 1]
                val y1 = p[2 * j + 1]
                if ((y0 <= cy) == (y1 <= cy)) continue
                cortes[k++] = p[2 * i] + (cy - y0) / (y1 - y0) * (p[2 * j] - p[2 * i])
            }
            cortes.sort(0, k)
            for (c in 0 until k - 1 step 2) {
                val a = cortes[c].coerceIn(0f, w.toFloat())
                val b = cortes[c + 1].coerceIn(0f, w.toFloat())
                for (x in a.toInt()..min(w - 1, b.toInt())) {
                    m[y * w + x] += (min(b, x + 1f) - max(a, x.toFloat())).coerceIn(0f, 1f) / 4
                }
            }
        }
    }
    return m
}

// ---------- Fondo ----------

enum class ModoFondo(val texto: String) {
    Igual("Sin cambio"), Desenfocar("Desenfocar"), Gris("Grises"), Color("Color"), Foto("Otra foto"), Sin("Quitar"),
}

/** El fondo ya calculado en chico; [franja] lo combina con la foto a cualquier tamaño. */
class Fondos(chica: Plano, private val mascara: Mascara, private val modo: ModoFondo, private val fuerza: Float, private val color: Int) {
    private val w = chica.w
    private val h = chica.h
    private val detras: Array<FloatArray>
    private val delante: Array<FloatArray>

    init {
        val a = FloatArray(w * h) { mascara.en((it % w + .5f) / w, (it / w + .5f) / h) }
        // El desenfoque no usa los colores de la persona: si no, queda un halo a su alrededor.
        fun sin(peso: FloatArray, radio: Int): Array<FloatArray> {
            val s = desenfocar(peso, w, h, radio)
            val ancho = desenfocar(peso, w, h, radio * 4)
            return arrayOf(chica.r, chica.g, chica.b).map { c ->
                val m = desenfocar(FloatArray(c.size) { c[it] * peso[it] }, w, h, radio)
                val n = desenfocar(FloatArray(c.size) { c[it] * peso[it] }, w, h, radio * 4)
                FloatArray(c.size) { i ->
                    val k = escalon(.01f, .12f, s[i])
                    val cerca = m[i] / max(1e-4f, s[i])
                    val lejos = if (ancho[i] > 1e-4f) n[i] / ancho[i] else c[i]
                    lejos + (cerca - lejos) * k
                }
            }.toTypedArray()
        }
        val lado = max(w, h)
        detras = if (modo == ModoFondo.Desenfocar) sin(FloatArray(a.size) { (1 - a[it]) * (1 - a[it]) }, max(1, (lado * (.004f + .03f * fuerza)).toInt()))
        else emptyArray()
        delante = if (modo.ordinal >= ModoFondo.Color.ordinal) sin(FloatArray(a.size) { a[it] * a[it] * a[it] }, max(1, lado / 90)) else emptyArray()
    }

    /** Cambia [p], que son las filas desde [yInicial] de una foto de [ancho]×[alto]. [foto] son esas mismas filas del otro fondo. */
    fun franja(p: IntArray, filas: Int, ancho: Int, yInicial: Int, alto: Int, foto: IntArray?) {
        for (f in 0 until filas) {
            val v = (yInicial + f + .5f) / alto
            val gy = (v * h - .5f).coerceIn(0f, h - 1f)
            for (x in 0 until ancho) {
                val u = (x + .5f) / ancho
                val a = mascara.en(u, v)
                val i = f * ancho + x
                val c = p[i]
                if (a >= .998f) continue
                val gx = (u * w - .5f).coerceIn(0f, w - 1f)
                var r = ((c shr 16) and 255) / 255f
                var g = ((c shr 8) and 255) / 255f
                var b = (c and 255) / 255f
                if (delante.isNotEmpty()) {
                    // En el pelo y los bordes hay color del fondo viejo mezclado; se cambia por el de la persona.
                    val k = (1 - a) * .85f
                    r += (bilineal(delante[0], w, h, gx, gy) - r) * k
                    g += (bilineal(delante[1], w, h, gx, gy) - g) * k
                    b += (bilineal(delante[2], w, h, gx, gy) - b) * k
                }
                if (modo == ModoFondo.Sin) {
                    p[i] = ((a * 255 + .5f).toInt() shl 24) or (ocho(r) shl 16) or (ocho(g) shl 8) or ocho(b)
                    continue
                }
                val fr: Float
                val fg: Float
                val fb: Float
                when (modo) {
                    ModoFondo.Desenfocar -> {
                        fr = bilineal(detras[0], w, h, gx, gy)
                        fg = bilineal(detras[1], w, h, gx, gy)
                        fb = bilineal(detras[2], w, h, gx, gy)
                    }
                    ModoFondo.Gris -> {
                        val y = r * .299f + g * .587f + b * .114f
                        fr = r + (y - r) * fuerza
                        fg = g + (y - g) * fuerza
                        fb = b + (y - b) * fuerza
                    }
                    else -> {
                        val o = foto?.get(i) ?: color
                        fr = ((o shr 16) and 255) / 255f
                        fg = ((o shr 8) and 255) / 255f
                        fb = (o and 255) / 255f
                    }
                }
                p[i] = (c and (0xFF shl 24)) or (ocho(fr + (r - fr) * a) shl 16) or (ocho(fg + (g - fg) * a) shl 8) or ocho(fb + (b - fb) * a)
            }
        }
    }
}

fun ocho(v: Float) = (v * 255f + .5f).toInt().coerceIn(0, 255)
