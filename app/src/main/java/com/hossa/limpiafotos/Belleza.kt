package com.hossa.limpiafotos

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Contornos de una cara, como pares x, y en fracciones de la foto. */
class Cara(
    val ovalo: FloatArray, val ojos: List<FloatArray>, val cejas: List<FloatArray>, val labios: FloatArray, val boca: FloatArray,
)

/** Retoque de la cara. Todo de 0 a 1. */
data class Retrato(
    val piel: Float = 0f, val ojeras: Float = 0f, val luz: Float = 0f, val ojos: Float = 0f, val dientes: Float = 0f, val labios: Float = 0f,
)

/** Retoca una cara sin cambiar sus facciones: solo textura, luz y color. */
class Belleza(private val cara: Cara, p: IntArray, w: Int, h: Int, private val zona: Marco01) {
    private val chica = Plano.reducir(p, w, h, LADO)
    private val gw = chica.w
    private val gh = chica.h
    private val escala: Float = largoDe(cara.ovalo) // ancho de la cara en celdas
    private val guiados: List<Guiado>
    private val mPiel: FloatArray
    private val mOjera: FloatArray
    private val mLuz: FloatArray
    private val mOjos: FloatArray
    private val mBoca: FloatArray
    private val mLabios: FloatArray
    private var pielR = 0f
    private var pielG = 0f
    private var pielB = 0f

    private fun aCeldas(c: FloatArray) = FloatArray(c.size) {
        if (it % 2 == 0) (c[it] - zona.x0) / zona.ancho * gw else (c[it] - zona.y0) / zona.alto * gh
    }

    private fun largoDe(c: FloatArray): Float {
        val x = aCeldas(c).filterIndexed { i, _ -> i % 2 == 0 }
        return max(8f, (x.maxOrNull() ?: 0f) - (x.minOrNull() ?: 0f))
    }

    private fun parte(c: FloatArray, suave: Float, crecer: Float = 1f): FloatArray {
        val q = aCeldas(c)
        if (q.size < 6) return FloatArray(gw * gh)
        val cx = q.filterIndexed { i, _ -> i % 2 == 0 }.average().toFloat()
        val cy = q.filterIndexed { i, _ -> i % 2 == 1 }.average().toFloat()
        for (i in q.indices) q[i] = if (i % 2 == 0) cx + (q[i] - cx) * crecer else cy + (q[i] - cy) * crecer
        return desenfocar(rellenar(q, gw, gh), gw, gh, max(1, (escala * suave).toInt()))
    }

    init {
        val cejas = cara.cejas.map { parte(it, .03f, 1.25f) }
        val ojosAnchos = cara.ojos.map { parte(it, .025f, 1.45f) }
        val labios = parte(cara.labios, .012f)
        val labiosAnchos = parte(cara.labios, .025f, 1.12f)
        val boca = parte(cara.boca, .008f)
        val ovalo = parte(cara.ovalo, .035f, .97f)
        val libre = FloatArray(gw * gh) { i ->
            var k = ovalo[i] * (1 - min(1f, labiosAnchos[i] * 1.3f))
            cejas.forEach { k *= 1 - min(1f, it[i] * 1.4f) }
            ojosAnchos.forEach { k *= 1 - min(1f, it[i] * 1.5f) }
            k
        }
        // El tono de la piel es el más común dentro de la cara; lo que se aleja (pelo, gafas, barba) no se toca.
        val y = chica.gris()
        val dentro = libre.indices.filter { libre[it] > .8f }.sortedBy { y[it] }
        if (dentro.isNotEmpty()) {
            val medios = dentro.subList(dentro.size * 35 / 100, max(dentro.size * 35 / 100 + 1, dentro.size * 75 / 100))
            pielR = medios.map { chica.r[it] }.average().toFloat()
            pielG = medios.map { chica.g[it] }.average().toFloat()
            pielB = medios.map { chica.b[it] }.average().toFloat()
        }
        val pielY = pielR * .299f + pielG * .587f + pielB * .114f
        val parecido = FloatArray(gw * gh) { i ->
            val dr = (chica.r[i] - y[i]) - (pielR - pielY)
            val db = (chica.b[i] - y[i]) - (pielB - pielY)
            exp(-(dr * dr + db * db) / .012f) * escalon(pielY * .35f, pielY * .62f, y[i])
        }
        val seguro = promediar(parecido, gw, gh, 1)
        mPiel = FloatArray(gw * gh) { libre[it] * seguro[it] }
        mLuz = parte(cara.ovalo, .12f, .95f)
        mOjos = sumar(cara.ojos.map { parte(it, .012f, 1.05f) })
        mBoca = boca
        mLabios = FloatArray(gw * gh) { max(0f, labios[it] - boca[it] * 1.2f) }
        mOjera = sumar(
            cara.ojos.map { o ->
                val xs = o.filterIndexed { i, _ -> i % 2 == 0 }
                val ys = o.filterIndexed { i, _ -> i % 2 == 1 }
                if (xs.size < 3) return@map FloatArray(gw * gh)
                val ancho = xs.max() - xs.min()
                val cx = (xs.max() + xs.min()) / 2
                // En fracciones, el alto y el ancho de la foto no miden lo mismo.
                val proporcion = (zona.alto / gh) / (zona.ancho / gw)
                val cy = ys.max() + ancho * .24f * proporcion
                val elipse = FloatArray(48) { i ->
                    val t = (i / 2) * 2 * Math.PI / 24
                    if (i % 2 == 0) (cx + Math.cos(t) * ancho * .62).toFloat() else (cy + Math.sin(t) * ancho * .25 * proporcion).toFloat()
                }
                parte(elipse, .035f)
            },
        ).also { m -> for (i in m.indices) m[i] *= min(1f, libre[i] * 1.6f) }
        val r = max(2, (escala * .045f).toInt())
        guiados = listOf(chica.r, chica.g, chica.b).map { Guiado(it, it, gw, gh, r, .0035f) }
    }

    private fun sumar(m: List<FloatArray>) = FloatArray(gw * gh) { i -> min(1f, m.sumOf { it[i].toDouble() }.toFloat()) }

    /** Cambia [p], la misma zona con la que se creó, a cualquier tamaño. */
    fun aplicar(p: IntArray, w: Int, h: Int, desde: Int, hasta: Int, e: Retrato) {
        for (f in desde until hasta) {
            val gy = ((f + .5f) * gh / h - .5f).coerceIn(0f, gh - 1f)
            for (x in 0 until w) {
                val gx = ((x + .5f) * gw / w - .5f).coerceIn(0f, gw - 1f)
                fun m(mapa: FloatArray) = bilineal(mapa, gw, gh, gx, gy)
                val cerca = m(mLuz)
                if (cerca <= .002f) continue
                val i = f * w + x
                val c = p[i]
                var r = ((c shr 16) and 255) / 255f
                var g = ((c shr 8) and 255) / 255f
                var b = (c and 255) / 255f
                val kPiel = m(mPiel)
                val kOjera = if (e.ojeras > 0) m(mOjera) * e.ojeras else 0f
                if ((kPiel > 0f && e.piel > 0) || kOjera > 0f) {
                    val sr = m(guiados[0].a) * r + m(guiados[0].b)
                    val sg = m(guiados[1].a) * g + m(guiados[1].b)
                    val sb = m(guiados[2].a) * b + m(guiados[2].b)
                    // Nunca se alisa del todo: sin poros, una cara parece de plástico.
                    val k = kPiel * e.piel * .82f
                    r += (sr - r) * k
                    g += (sg - g) * k
                    b += (sb - b) * k
                    if (kOjera > 0f) {
                        val falta = max(0f, (pielR - sr) * .299f + (pielG - sg) * .587f + (pielB - sb) * .114f)
                        val sube = min(falta, .22f) * .8f
                        val y = sr * .299f + sg * .587f + sb * .114f
                        val py = pielR * .299f + pielG * .587f + pielB * .114f
                        r += kOjera * (sube + ((pielR - py) - (sr - y)) * .5f)
                        g += kOjera * (sube + ((pielG - py) - (sg - y)) * .5f)
                        b += kOjera * (sube + ((pielB - py) - (sb - y)) * .5f)
                    }
                }
                if (e.ojos > 0) {
                    val k = m(mOjos) * e.ojos
                    if (k > 0f) {
                        val y = r * .299f + g * .587f + b * .114f
                        val sat = max(r, max(g, b)) - min(r, min(g, b))
                        val blanco = escalon(.38f, .6f, y) * (1 - escalon(.12f, .3f, sat))
                        val y2 = (y + k * ((y - .32f) * .32f + .03f)).coerceIn(0f, 1f)
                        val s = 1 + k * (.35f - blanco)
                        r = y2 + (r - y) * s
                        g = y2 + (g - y) * s
                        b = y2 + (b - y) * s
                    }
                }
                if (e.dientes > 0) {
                    val k0 = m(mBoca)
                    if (k0 > 0f) {
                        val y = r * .299f + g * .587f + b * .114f
                        // Claro y poco rojo: diente. Lo demás es encía, lengua o sombra.
                        val k = k0 * e.dientes * escalon(.28f, .5f, y) * (1 - escalon(.16f, .32f, r - g))
                        val y2 = min(.97f, y + k * .08f)
                        r = y2 + (r - y) * (1 - .6f * k)
                        g = y2 + (g - y) * (1 - .6f * k)
                        b = y2 + (b - y) * (1 - .6f * k)
                    }
                }
                if (e.labios > 0) {
                    val k = m(mLabios) * e.labios
                    if (k > 0f) {
                        val y = r * .299f + g * .587f + b * .114f
                        r = y + (r - y) * (1 + .45f * k) + .035f * k
                        g = y + (g - y) * (1 + .45f * k) - .02f * k
                        b = y + (b - y) * (1 + .3f * k) + .005f * k
                    }
                }
                if (e.luz > 0) {
                    val y = max(.004f, r * .299f + g * .587f + b * .114f)
                    val s = min(1.8f, y.toDouble().pow(-.30 * e.luz * cerca).toFloat())
                    r *= s
                    g *= s
                    b *= s
                }
                p[i] = (c and (0xFF shl 24)) or (ocho(r) shl 16) or (ocho(g) shl 8) or ocho(b)
            }
        }
    }

    companion object {
        private const val LADO = 420

        /** El pedazo de foto que hace falta para retocar esa cara. */
        fun zona(c: Cara): Marco01 {
            val x = c.ovalo.filterIndexed { i, _ -> i % 2 == 0 }
            val y = c.ovalo.filterIndexed { i, _ -> i % 2 == 1 }
            val mx = (x.max() - x.min()) * .3f
            val my = (y.max() - y.min()) * .3f
            return Marco01(max(0f, x.min() - mx), max(0f, y.min() - my), min(1f, x.max() + mx), min(1f, y.max() + my))
        }
    }
}
