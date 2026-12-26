package com.hossa.limpiafotos

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class Punto(val x: Float, val y: Float)

/** Encuentra una hoja de papel dentro de una foto. */
object Hoja {
    /**
     * [gris] de una versión chica de la foto. Devuelve las esquinas en fracciones, en orden:
     * arriba izquierda, arriba derecha, abajo derecha, abajo izquierda; o null si no se distingue.
     */
    fun buscar(gris: IntArray, w: Int, h: Int): List<Punto>? {
        val suave = suavizar(gris, w, h)
        val corte = otsu(suave)
        val claros = suave.filter { it > corte }
        val oscuros = suave.filter { it <= corte }
        // Sin una diferencia clara entre papel y mesa, mejor que la persona marque las esquinas.
        if (claros.isEmpty() || oscuros.isEmpty() || claros.average() - oscuros.average() < 35) return null
        val visto = BooleanArray(w * h)
        var mejor = IntArray(0)
        val cola = IntArray(w * h)
        for (s in 0 until w * h) {
            if (visto[s] || suave[s] <= corte) continue
            var a = 0
            var b = 0
            cola[b++] = s
            visto[s] = true
            while (a < b) {
                val c = cola[a++]
                val x = c % w
                val y = c / w
                fun probar(k: Int) {
                    if (!visto[k] && suave[k] > corte) {
                        visto[k] = true
                        cola[b++] = k
                    }
                }
                if (x > 0) probar(c - 1)
                if (x < w - 1) probar(c + 1)
                if (y > 0) probar(c - w)
                if (y < h - 1) probar(c + w)
            }
            if (b > mejor.size) mejor = cola.copyOf(b)
        }
        if (mejor.size < w * h * .12) return null
        val borde = envolvente(mejor.map { it % w to it / w })
        if (borde.size < 4) return null
        val puntos = if (borde.size <= 36) borde else List(36) { borde[it * borde.size / 36] }
        var area = 0.0
        var e = IntArray(4)
        val n = puntos.size
        // El cuadrilátero más grande que cabe en el contorno.
        for (i in 0 until n) for (j in i + 1 until n) for (k in j + 1 until n) for (l in k + 1 until n) {
            val s = area(puntos[i], puntos[j], puntos[k], puntos[l])
            if (s > area) {
                area = s
                e = intArrayOf(i, j, k, l)
            }
        }
        if (area < w * h * .12 || area > w * h * .97 || mejor.size / area < .6) return null
        return ordenar(e.map { Punto((puntos[it].first + .5f) / w, (puntos[it].second + .5f) / h) })
    }

    val porDefecto = listOf(Punto(.06f, .06f), Punto(.94f, .06f), Punto(.94f, .94f), Punto(.06f, .94f))

    fun ordenar(p: List<Punto>): List<Punto> {
        val cx = p.sumOf { it.x.toDouble() } / 4
        val cy = p.sumOf { it.y.toDouble() } / 4
        val giro = p.sortedBy { atan2(it.y - cy, it.x - cx) }
        val i = giro.indices.minBy { giro[it].x + giro[it].y }
        return List(4) { giro[(i + it) % 4] }
    }

    /** Tamaño de la hoja ya enderezada, para una foto de [w] por [h]. */
    fun medida(p: List<Punto>, w: Int, h: Int): Pair<Int, Int> {
        fun d(a: Punto, b: Punto) = hypot((a.x - b.x) * w, (a.y - b.y) * h)
        return maxOf(d(p[0], p[1]), d(p[3], p[2])).toInt().coerceAtLeast(50) to
            maxOf(d(p[0], p[3]), d(p[1], p[2])).toInt().coerceAtLeast(50)
    }

    /** Falso si al mover las esquinas la figura quedó cruzada o aplastada. */
    fun sirve(p: List<Punto>): Boolean {
        val giros = (0..3).map { i ->
            val a = p[i]
            val b = p[(i + 1) % 4]
            val c = p[(i + 2) % 4]
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
        }
        return giros.all { it > .002f }
    }

    private fun area(vararg p: Pair<Int, Int>): Double {
        var s = 0.0
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            s += a.first.toDouble() * b.second - b.first.toDouble() * a.second
        }
        return abs(s) / 2
    }

    private fun suavizar(g: IntArray, w: Int, h: Int) = IntArray(w * h) { i ->
        var s = 0
        var n = 0
        for (y in maxOf(0, i / w - 2)..minOf(h - 1, i / w + 2)) for (x in maxOf(0, i % w - 2)..minOf(w - 1, i % w + 2)) {
            s += g[y * w + x]
            n++
        }
        s / n
    }

    /** El corte que mejor separa claros de oscuros. */
    private fun otsu(g: IntArray): Int {
        val c = IntArray(256)
        g.forEach { c[it.coerceIn(0, 255)]++ }
        val total = c.indices.sumOf { it.toLong() * c[it] }
        var n = 0L
        var s = 0L
        var mejor = 0.0
        var corte = 127
        for (v in 0..254) {
            n += c[v]
            s += v.toLong() * c[v]
            val m = g.size - n
            if (n == 0L || m == 0L) continue
            val d = s.toDouble() / n - (total - s).toDouble() / m
            val valor = n.toDouble() * m * d * d
            if (valor > mejor) {
                mejor = valor
                corte = v
            }
        }
        return corte
    }

    private fun envolvente(p: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val o = p.sortedWith(compareBy({ it.first }, { it.second }))
        fun lado(l: List<Pair<Int, Int>>): MutableList<Pair<Int, Int>> {
            val r = mutableListOf<Pair<Int, Int>>()
            for (q in l) {
                while (r.size > 1) {
                    val a = r[r.size - 2]
                    val b = r.last()
                    val z = (b.first - a.first).toLong() * (q.second - a.second) - (b.second - a.second).toLong() * (q.first - a.first)
                    if (z > 0) break
                    r.removeAt(r.size - 1)
                }
                r += q
            }
            r.removeAt(r.size - 1)
            return r
        }
        return lado(o) + lado(o.reversed())
    }
}

enum class TipoCodigo { Enlace, Wifi, Texto }

class Codigo(val texto: String, val tipo: TipoCodigo, val titulo: String, val aviso: String?)

object Codigos {
    /** Claves de Wi-Fi y códigos de verificación en dos pasos: no se guardan en ninguna lista. */
    fun esSecreto(t: String) = t.trim().let { it.startsWith("WIFI:", true) || it.startsWith("otpauth", true) }

    /** Los campos de «WIFI:S:casa;T:WPA;P:clave;;», sin las barras que protegen los signos. */
    fun wifi(t: String): Map<String, String> =
        LinkedHashMap<String, String>().also { r ->
            // Si un campo se repite vale el primero: es el que se muestra en pantalla.
            Regex("([A-Z]):((?:\\\\.|[^;\\\\])*);").findAll(t.trim().drop(5)).forEach { x ->
                if (x.groupValues[1] !in r) r[x.groupValues[1]] = x.groupValues[2].replace(Regex("\\\\(.)"), "$1")
            }
        }

    /** La parte de la dirección que dice de quién es: «malo.com» en «bancolombia.com.co.malo.com». */
    fun dueno(sitio: String): String {
        val p = sitio.trimEnd('.').split('.')
        val doble = p.size > 2 && p.last().length == 2 && p[p.size - 2] in setOf("com", "co", "gov", "gob", "edu", "org", "net", "ac", "mil")
        return p.takeLast(if (doble) 3 else 2).joinToString(".")
    }

    fun entender(texto: String): Codigo {
        val t = texto.trim()
        if (t.startsWith("WIFI:", true)) {
            val red = wifi(t)["S"]
            return Codigo(t, TipoCodigo.Wifi, "Red Wi-Fi: ${red ?: "sin nombre"}", null)
        }
        // Muchos menús impresos traen la dirección sin https.
        val u = when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> t
            Regex("^[\\w-]+(\\.[\\w-]+)*\\.[a-zA-Z]{2,}(/\\S*)?$").matches(t) -> "https://$t"
            else -> return Codigo(t, TipoCodigo.Texto, "Texto", null)
        }
        if (u.any { it.isWhitespace() }) return Codigo(t, TipoCodigo.Texto, "Texto", null)
        val autoridad = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').replace('\\', '/').substringBefore('/')
        val sitio = autoridad.substringAfterLast('@').substringBefore(':').lowercase()
        if (sitio.isEmpty()) return Codigo(t, TipoCodigo.Texto, "Texto", null)
        val aviso = when {
            '@' in autoridad -> "El enlace intenta parecer de otro sitio. Mejor no lo abras."
            Regex("[0-9.]+").matches(sitio) -> "El enlace no tiene nombre de sitio, solo números. Desconfía."
            "xn--" in sitio || sitio.any { it.code > 127 } -> "El nombre usa letras que imitan a otras. Revísalo bien."
            sitio in cortos -> "Es un enlace acortado: no se sabe a dónde lleva hasta abrirlo."
            sitio.removePrefix("www.").split('.').size > 4 || sitio.removeSuffix(dueno(sitio)).contains(".com.") ->
                "Es una dirección muy larga, que puede imitar a otra. En realidad es de ${dueno(sitio)}."
            u.startsWith("http://", true) -> "La conexión no va cifrada. No escribas datos personales ahí."
            else -> null
        }
        return Codigo(u, TipoCodigo.Enlace, sitio.removePrefix("www."), aviso)
    }

    private val cortos = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "ow.ly", "rebrand.ly", "acortar.link", "n9.cl")
}
