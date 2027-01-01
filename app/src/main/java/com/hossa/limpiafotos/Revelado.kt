package com.hossa.limpiafotos

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Valores de -1 a 1; 0 = sin cambio. */
data class Ajustes(
    val luz: Float = 0f,
    val contraste: Float = 0f,
    val sombras: Float = 0f,
    val luces: Float = 0f,
    val color: Float = 0f,
    val calidez: Float = 0f,
    val nitidez: Float = 0f,
    val bordes: Float = 0f,
    val desvanecer: Float = 0f,
) {
    fun lista() =
        floatArrayOf(luz, contraste, sombras, luces, color, calidez, nitidez, bordes, desvanecer)

    fun mas(otro: Ajustes, fuerza: Float): Ajustes {
        val a = lista()
        val b = otro.lista()
        val r = FloatArray(a.size) { (a[it] + b[it] * fuerza).coerceIn(-1f, 1f) }
        return de(r)
    }

    companion object {
        fun de(r: FloatArray) = Ajustes(r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8])
    }
}

/** Tintes en rojo, verde y azul que se suman a las zonas oscuras y a las claras. */
class Tinte(val oscuro: FloatArray, val claro: FloatArray)

enum class Filtro(val texto: String, val ajustes: Ajustes, val tinte: Tinte? = null, val efectos: Efectos = Efectos()) {
    Original("Original", Ajustes()),
    Vivo("Vivo", Ajustes(contraste = .28f, color = .55f, sombras = .12f, nitidez = .2f)),
    Calido("Cálido", Ajustes(luz = .08f, calidez = .45f, color = .15f)),
    Fresco("Fresco", Ajustes(luz = .08f, calidez = -.40f, color = .12f, contraste = .1f)),
    Retrato(
        "Retrato", Ajustes(luz = .16f, contraste = -.10f, sombras = .22f, calidez = .12f, color = -.05f, bordes = .18f),
    ),
    Cine(
        "Cine", Ajustes(contraste = .30f, color = -.08f, bordes = .30f, desvanecer = .15f),
        Tinte(floatArrayOf(-.05f, .01f, .06f), floatArrayOf(.06f, .015f, -.05f)),
    ),
    Atardecer(
        "Atardecer", Ajustes(calidez = .30f, color = .30f, contraste = .12f),
        Tinte(floatArrayOf(.03f, -.02f, .04f), floatArrayOf(.07f, .02f, -.06f)),
    ),
    Antiguo(
        "Antiguo", Ajustes(contraste = -.12f, color = -.35f, calidez = .22f, desvanecer = .65f, bordes = .30f),
        Tinte(floatArrayOf(.02f, .0f, .03f), floatArrayOf(.04f, .03f, -.03f)),
    ),
    Pelicula(
        "Película", Ajustes(contraste = .10f, color = -.06f, desvanecer = .35f, calidez = .10f),
        Tinte(floatArrayOf(-.01f, .02f, .03f), floatArrayOf(.04f, .02f, -.04f)), Efectos(grano = .35f),
    ),
    Instantanea(
        "Instantánea", Ajustes(luz = .14f, contraste = -.08f, color = -.18f, desvanecer = .5f, bordes = .2f),
        Tinte(floatArrayOf(.0f, .03f, .05f), floatArrayOf(.05f, .03f, -.02f)), Efectos(fuga = .25f, grano = .2f),
    ),
    Dorado(
        "Dorado", Ajustes(luz = .06f, calidez = .35f, color = .10f, sombras = .15f),
        Tinte(floatArrayOf(.03f, .01f, -.02f), floatArrayOf(.06f, .035f, -.05f)), Efectos(resplandor = .25f),
    ),
    Ciudad(
        "Ciudad", Ajustes(contraste = .32f, color = .12f, sombras = .10f, nitidez = .2f),
        Tinte(floatArrayOf(-.05f, .02f, .05f), floatArrayOf(.07f, .02f, -.06f)), Efectos(claridad = .30f),
    ),
    Noche(
        "Noche", Ajustes(contraste = .22f, color = .30f, sombras = -.10f),
        Tinte(floatArrayOf(.03f, -.02f, .10f), floatArrayOf(.05f, -.02f, .05f)), Efectos(resplandor = .35f),
    ),
    Bosque(
        "Bosque", Ajustes(contraste = .14f, color = -.05f, calidez = -.06f, desvanecer = .18f),
        Tinte(floatArrayOf(-.03f, .025f, .0f), floatArrayOf(.0f, .03f, -.03f)),
    ),
    Rosado(
        "Rosado", Ajustes(luz = .12f, contraste = -.08f, color = .05f, desvanecer = .2f),
        Tinte(floatArrayOf(.03f, -.01f, .03f), floatArrayOf(.06f, -.005f, .025f)), Efectos(resplandor = .2f),
    ),
    Sueno(
        "Sueño", Ajustes(luz = .14f, contraste = -.18f, color = .08f, calidez = .08f), null,
        Efectos(claridad = -.45f, resplandor = .5f),
    ),
    Comida("Comida", Ajustes(luz = .12f, contraste = .15f, color = .35f, calidez = .14f, nitidez = .3f), null, Efectos(claridad = .2f)),
    Paisaje(
        "Paisaje", Ajustes(contraste = .15f, color = .40f, sombras = .22f, luces = -.25f, nitidez = .3f), null, Efectos(claridad = .35f),
    ),
    Mate("Mate", Ajustes(contraste = .08f, color = -.20f, desvanecer = .55f)),
    Suave("Suave", Ajustes(luz = .18f, contraste = -.25f, color = -.12f, desvanecer = .45f)),
    Grises("Blanco y negro", Ajustes(color = -1f, contraste = .15f)),
    Cafe(
        "Café", Ajustes(color = -1f, contraste = .05f, desvanecer = .25f),
        Tinte(floatArrayOf(.05f, .02f, -.02f), floatArrayOf(.07f, .02f, -.08f)),
    ),
    Plata("Plata", Ajustes(color = -1f, luz = .12f, contraste = -.05f, desvanecer = .3f), null, Efectos(grano = .3f)),
    Drama("Drama", Ajustes(color = -1f, contraste = .70f, bordes = .45f, nitidez = .3f)),
}

object Revelado {
    private fun mezcla(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Cómo cambia la luminosidad; siempre creciente, para que nunca se inviertan los tonos. */
    fun curva(a: Ajustes, n: Int = 1024): FloatArray = FloatArray(n) { i ->
        var y = (i / (n - 1f)).toDouble().pow(2.0.pow(-0.9 * a.luz)).toFloat()
        y = if (a.contraste >= 0) mezcla(y, y * y * (3 - 2 * y), a.contraste * .85f)
        else mezcla(y, .5f + (y - .5f) * .4f, -a.contraste)
        val o = 1 - y
        y += a.sombras * (if (a.sombras > 0) 2.4f else .9f) * y * o * o * o * o
        y += a.luces * (if (a.luces > 0) .9f else 2f) * (1 - y) * y * y * y * y
        y = a.desvanecer * .13f + y * (1 - a.desvanecer * .22f)
        y.coerceIn(0f, 1f)
    }

    fun radioNitidez(ancho: Int, alto: Int) = max(1, max(ancho, alto) / 1400)

    /**
     * Procesa filas de una imagen. [entrada] trae [arriba] filas extra antes de la primera, y puede
     * traer otras después, para que la nitidez no deje costuras entre franjas.
     */
    fun franja(
        entrada: IntArray, filasEntrada: Int, arriba: Int, salida: IntArray, filas: Int,
        ancho: Int, yInicial: Int, altoTotal: Int, a: Ajustes, tinte: Tinte?, fuerzaTinte: Float, curva: FloatArray,
    ) {
        val nitidez = max(0f, a.nitidez)
        val suave = if (nitidez > 0) desenfoque(entrada, ancho, filasEntrada, radioNitidez(ancho, altoTotal)) else null
        val rojo = 1 + .20f * a.calidez
        val azul = 1 - .20f * a.calidez
        val cx = ancho / 2f
        val cy = altoTotal / 2f
        for (f in 0 until filas) {
            val dy = (yInicial + f + .5f - cy) / cy
            for (x in 0 until ancho) {
                val i = (f + arriba) * ancho + x
                val p = entrada[i]
                var r = ((p shr 16) and 0xFF) / 255f * rojo
                var g = ((p shr 8) and 0xFF) / 255f
                var b = (p and 0xFF) / 255f * azul
                if (suave != null) {
                    val d = (gris(p) - suave[i]) / 255f * nitidez * 1.6f
                    r += d
                    g += d
                    b += d
                }
                val y = (r * .299f + g * .587f + b * .114f).coerceIn(0f, 1f)
                val y2 = curva[(y * (curva.size - 1) + .5f).toInt()]
                // El color acompaña a la luz a medias: aclarar no debe quemar los colores.
                val croma = sqrt((y2 / max(y, .02f)).coerceIn(.2f, 4f))
                val sat = max(r, max(g, b)) - min(r, min(g, b))
                val k = croma * if (a.color >= 0) 1 + a.color * (.15f + .95f * max(0f, 1 - sat)) else 1 + a.color
                r = y2 + (r - y) * k
                g = y2 + (g - y) * k
                b = y2 + (b - y) * k
                if (tinte != null) {
                    val o = (1 - y2) * fuerzaTinte
                    val c = y2 * fuerzaTinte
                    r += tinte.oscuro[0] * o + tinte.claro[0] * c
                    g += tinte.oscuro[1] * o + tinte.claro[1] * c
                    b += tinte.oscuro[2] * o + tinte.claro[2] * c
                }
                if (a.bordes != 0f) {
                    val dx = (x + .5f - cx) / cx
                    val d = ((dx * dx + dy * dy) / 2f).coerceIn(0f, 1f)
                    val m = 1 - a.bordes * .8f * d * d * (3 - 2 * d)
                    r *= m
                    g *= m
                    b *= m
                }
                salida[f * ancho + x] = (p and (0xFF shl 24)) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
            }
        }
    }

    private fun byte(v: Float) = (v * 255f + .5f).toInt().coerceIn(0, 255)

    private fun gris(p: Int) =
        ((p shr 16) and 0xFF) * .299f + ((p shr 8) and 0xFF) * .587f + (p and 0xFF) * .114f

    private fun desenfoque(p: IntArray, w: Int, h: Int, r: Int): FloatArray {
        val a = FloatArray(w * h)
        val b = FloatArray(w * h)
        val n = 2f * r + 1
        for (y in 0 until h) {
            var s = 0f
            for (k in -r..r) s += gris(p[y * w + k.coerceIn(0, w - 1)])
            for (x in 0 until w) {
                a[y * w + x] = s / n
                s += gris(p[y * w + min(w - 1, x + r + 1)]) - gris(p[y * w + max(0, x - r)])
            }
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            for (k in -r..r) s += a[(y + k).coerceIn(0, h - 1) * w + x]
            b[y * w + x] = s / n
        }
        return b
    }

    /** Mira la foto y decide sola cuánto corregir, con topes para que no se vea artificial. */
    fun automatico(p: IntArray): Ajustes {
        if (p.isEmpty()) return Ajustes()
        val h = IntArray(256)
        var sr = 0.0
        var sb = 0.0
        var n = 0
        for (c in p) {
            h[gris(c).toInt().coerceIn(0, 255)]++
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            // Los colores intensos (cielo, ropa) no dicen nada del tono de la luz.
            if (max(r, max(g, b)) - min(r, min(g, b)) < 60 && g in 40..230) {
                sr += r
                sb += b
                n++
            }
        }
        fun corte(q: Double): Float {
            var s = 0
            for (i in 0..255) {
                s += h[i]
                if (s >= q * p.size) return i / 255f
            }
            return 1f
        }
        val medio = corte(.5).coerceIn(.04f, .96f)
        val rango = corte(.98) - corte(.02)
        val falta = -ln(ln(.46) / ln(medio.toDouble())) / ln(2.0) / .9
        val quemado = (245..255).sumOf { h[it] } / p.size.toFloat()
        val tono = if (n > p.size / 10) ((sb - sr) / (sb + sr)).toFloat() * 1.6f else 0f
        return Ajustes(
            luz = (falta * .55).toFloat().coerceIn(-.35f, .55f),
            contraste = ((.85f - rango) * .9f).coerceIn(.06f, .40f),
            sombras = if (corte(.2) < .14f) .28f else .08f,
            luces = if (quemado > .03f) -.30f else 0f,
            color = .22f,
            calidez = tono.coerceIn(-.18f, .18f),
            nitidez = .25f,
        )
    }

    // ---------- Quitar manchas ----------

    /**
     * Busca cerca un trozo cuyo contorno se parezca al de la mancha.
     * Devuelve cuánto hay que correrse, o null si no cabe ninguno.
     */
    fun buscarParche(p: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int): Pair<Int, Int>? {
        var mejor: Pair<Int, Int>? = null
        var menor = Double.MAX_VALUE
        val anillo = (0 until 48).flatMap { i ->
            val t = 2 * PI * i / 48
            listOf(1.12, 1.35).map { (cos(t) * r * it).toInt() to (sin(t) * r * it).toInt() }
        }.filter { (x, y) -> cx + x in 0 until w && cy + y in 0 until h }
        if (anillo.isEmpty()) return null
        for (dist in listOf(2.5, 3.0, 3.7, 4.5)) for (i in 0 until 24) {
            val t = 2 * PI * i / 24
            val dx = (cos(t) * r * dist).toInt()
            val dy = (sin(t) * r * dist).toInt()
            val m = (r * 1.4).toInt()
            if (cx + dx - m < 0 || cy + dy - m < 0 || cx + dx + m >= w || cy + dy + m >= h) continue
            var s = 0.0
            for ((x, y) in anillo) {
                val a = p[(cy + y) * w + cx + x]
                val b = p[(cy + dy + y) * w + cx + dx + x]
                for (c in 0..16 step 8) {
                    val d = ((a shr c) and 0xFF) - ((b shr c) and 0xFF)
                    s += d * d
                }
            }
            s *= 1 + dist * .04 // A igualdad, el más cercano.
            if (s < menor) {
                menor = s
                mejor = dx to dy
            }
        }
        return mejor
    }

    /** Tapa la mancha con el parche, igualando el tono y con borde difuminado. */
    fun tapar(p: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int, dx: Int, dy: Int) {
        val dif = DoubleArray(3)
        var n = 0
        for (i in 0 until 64) {
            val t = 2 * PI * i / 64
            val x = cx + (cos(t) * r * 1.2).toInt()
            val y = cy + (sin(t) * r * 1.2).toInt()
            if (x !in 0 until w || y !in 0 until h || x + dx !in 0 until w || y + dy !in 0 until h) continue
            for (c in 0..2) dif[c] += ((p[y * w + x] shr (c * 8)) and 0xFF) - ((p[(y + dy) * w + x + dx] shr (c * 8)) and 0xFF).toDouble()
            n++
        }
        val origen = p.copyOf()
        val fuera = r * 1.1
        for (y in max(0, cy - r - r / 8)..min(h - 1, cy + r + r / 8)) for (x in max(0, cx - r - r / 8)..min(w - 1, cx + r + r / 8)) {
            val d = sqrt(((x - cx) * (x - cx) + (y - cy) * (y - cy)).toDouble())
            if (d > fuera || x + dx !in 0 until w || y + dy !in 0 until h) continue
            val k = ((fuera - d) / (r * .35)).coerceIn(0.0, 1.0)
            val a = origen[y * w + x]
            val b = origen[(y + dy) * w + x + dx]
            var s = a and (0xFF shl 24)
            for (c in 0..2) {
                val va = (a shr (c * 8)) and 0xFF
                val vb = ((b shr (c * 8)) and 0xFF) + if (n > 0) dif[c] / n else 0.0
                s = s or ((va + (vb - va) * k + .5).toInt().coerceIn(0, 255) shl (c * 8))
            }
            p[y * w + x] = s
        }
    }
}

/** Rectángulo de recorte en fracciones de la imagen (0 a 1). */
data class Marco01(val x0: Float = 0f, val y0: Float = 0f, val x1: Float = 1f, val y1: Float = 1f) {
    val ancho get() = x1 - x0
    val alto get() = y1 - y0

    fun mover(dx: Float, dy: Float): Marco01 {
        val mx = dx.coerceIn(-x0, 1 - x1)
        val my = dy.coerceIn(-y0, 1 - y1)
        return Marco01(x0 + mx, y0 + my, x1 + mx, y1 + my)
    }

    /**
     * Estira una esquina (0 y 1 arriba, 2 y 3 abajo; pares a la izquierda).
     * [proporcion] = ancho/alto en fracciones, o null si es libre.
     */
    fun estirar(esquina: Int, px: Float, py: Float, proporcion: Float?): Marco01 {
        val izquierda = esquina % 2 == 0
        val arriba = esquina < 2
        val fx = if (izquierda) x1 else x0
        val fy = if (arriba) y1 else y0
        val hayX = if (izquierda) fx else 1 - fx
        val hayY = if (arriba) fy else 1 - fy
        var w = (if (izquierda) fx - px else px - fx).coerceIn(min(MINIMO, hayX), hayX)
        var h = (if (arriba) fy - py else py - fy).coerceIn(min(MINIMO, hayY), hayY)
        if (proporcion != null) {
            w = min(max(w, h * proporcion), min(hayX, hayY * proporcion))
            h = w / proporcion
        }
        return Marco01(
            if (izquierda) fx - w else fx, if (arriba) fy - h else fy,
            if (izquierda) fx else fx + w, if (arriba) fy else fy + h,
        )
    }

    companion object {
        private const val MINIMO = .1f

        /** El recorte más grande con esa proporción, centrado. */
        fun centrado(proporcion: Float): Marco01 {
            val w = min(1f, proporcion)
            val h = min(1f, 1 / proporcion)
            return Marco01((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
        }
    }
}

/** Cuánto hay que ampliar para que, al enderezar, no queden esquinas vacías. */
fun ampliarAlEnderezar(ancho: Float, alto: Float, grados: Float): Float {
    val t = abs(grados) * PI / 180
    val mayor = max(ancho, alto) / min(ancho, alto)
    return (cos(t) + sin(t) * mayor).toFloat()
}
