package com.hossa.limpiafotos

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Todo se guarda en fracciones de la foto original, así la vista previa y la foto final coinciden.
data class Retoque(val x: Float, val y: Float, val radio: Float, val dx: Float, val dy: Float) : Arreglo

/** [lleno]: el dedo encerró una zona, y cuenta todo lo de adentro. */
data class Trazo(val puntos: List<Offset>, val grosor: Float, val color: Int, val lleno: Boolean = false)

/** Cómo quedó la copia, y qué perdió respecto a la original, si algo. */
class Guardada(val uri: Uri, val ancho: Int, val alto: Int, val pierde: String?)

/** Otra foto para poner detrás; [ruta] es una copia dentro de la app. */
data class FotoFondo(val ruta: String)

/** Un pedazo de la foto con sus propios ajustes. */
data class Zona(val mascara: Mascara, val ajustes: Ajustes = Ajustes())

data class Fondo(
    val modo: ModoFondo = ModoFondo.Igual, val fuerza: Float = .5f, val color: Int = -1,
    val foto: FotoFondo? = null, val mascara: Mascara? = null,
) {
    val activo get() = modo != ModoFondo.Igual && mascara != null
}

data class Letrero(
    val id: Int, val texto: String, val x: Float, val y: Float,
    val tam: Float = .08f, val color: Int = -1, val fondo: Boolean = false,
)

data class Edicion(
    val auto: Ajustes? = null,
    val fuerzaAuto: Float = 1f,
    val filtro: Filtro = Filtro.Original,
    val fuerzaFiltro: Float = .8f,
    val ajustes: Ajustes = Ajustes(),
    val giros: Int = 0,
    val espejo: Boolean = false,
    val grados: Float = 0f,
    val recorte: Marco01 = Marco01(),
    val colores: Colores = Colores(),
    val efectos: Efectos = Efectos(),
    val arreglos: List<Arreglo> = emptyList(),
    val caras: List<Cara> = emptyList(),
    val retrato: Retrato = Retrato(),
    val fondo: Fondo = Fondo(),
    val zonas: List<Zona> = emptyList(),
    val tapados: List<Trazo> = emptyList(),
    val trazos: List<Trazo> = emptyList(),
    val letreros: List<Letrero> = emptyList(),
) {
    val total: Ajustes
        get() = (auto?.let { ajustes.mas(it, fuerzaAuto) } ?: ajustes).mas(filtro.ajustes, fuerzaFiltro)

    val acabado: Efectos get() = efectos.mas(filtro.efectos, fuerzaFiltro)
    val transparente get() = fondo.activo && fondo.modo == ModoFondo.Sin

    /** Solo el encuadre: sirve para comparar con el antes. */
    fun soloEncuadre() = Edicion(giros = giros, espejo = espejo, grados = grados, recorte = recorte)
}

class Encuadre(val matriz: Matrix, val ancho: Float, val alto: Float, val escala: Float)

fun encuadrar(w: Int, h: Int, e: Edicion, recortar: Boolean): Encuadre {
    val girada = e.giros % 2 != 0
    val fw = (if (girada) h else w).toFloat()
    val fh = (if (girada) w else h).toFloat()
    val r = if (recortar) e.recorte else Marco01()
    val k = ampliarAlEnderezar(fw, fh, e.grados)
    val m = Matrix()
    m.postTranslate(-w / 2f, -h / 2f)
    m.postRotate(e.giros * 90f)
    if (e.espejo) m.postScale(-1f, 1f)
    m.postRotate(e.grados)
    m.postScale(k, k)
    m.postTranslate(fw / 2 - r.x0 * fw, fh / 2 - r.y0 * fh)
    return Encuadre(m, r.ancho * fw, r.alto * fh, k)
}

/** Aplica una edición sobre una foto. Recuerda los pasos intermedios para que mover un control sea fluido. */
class Taller(val original: Bitmap, private val recordar: Boolean = true, private val c: Context? = null) {
    /** Resultado de un paso, para no repetirlo mientras no cambie lo que tiene antes. */
    private class Paso {
        var clave: Any? = null
        var foto: Bitmap? = null
    }

    private val pasos = List(5) { Paso() }
    private val turno = Mutex()
    private var bellezas: Pair<Any, Map<Cara, Belleza>>? = null
    private var claveColor: Any? = null
    private var color: Bitmap? = null
    private var claveFinal: Any? = null
    private var final: Bitmap? = null

    private suspend fun paso(n: Int, clave: Any, antes: Bitmap, hace: Boolean, hacer: suspend (Bitmap) -> Unit): Bitmap {
        if (!hace) return antes
        val p = pasos[n]
        p.foto?.let { if (p.clave == clave) return it }
        // Al guardar se trabaja sobre la misma copia: una foto grande ocupa mucha memoria.
        val b = if (recordar || antes === original) checkNotNull(antes.copy(Bitmap.Config.ARGB_8888, true)) { "No alcanzó la memoria" } else antes
        if (!recordar && antes === original) original.recycle()
        hacer(b)
        p.foto = b
        p.clave = clave
        return b
    }

    /** La foto con manchas y objetos quitados, antes de cualquier otra cosa. */
    suspend fun arreglada(e: Edicion): Bitmap = turno.withLock { arreglar(e) }

    private suspend fun arreglar(e: Edicion) = paso(0, e.arreglos, original, e.arreglos.isNotEmpty()) { b ->
        for (x in e.arreglos) when (x) {
            is Retoque -> curar(b, x)
            is Borrado -> rellenar(b, x)
        }
    }

    suspend fun baseActual(e: Edicion): Bitmap = turno.withLock {
        var b = arreglar(e)
        val embellece = e.caras.isNotEmpty() && e.retrato != Retrato()
        val k1 = listOf(e.arreglos, e.caras, e.retrato)
        b = paso(1, k1, b, embellece) { embellecer(it, e) }
        val k2 = listOf(if (embellece) k1 else e.arreglos, e.fondo)
        b = paso(2, k2, b, e.fondo.activo) { ponerFondo(it, e.fondo) }
        val zonas = e.zonas.filter { it.ajustes != Ajustes() }
        val k3 = listOf(k2, zonas)
        b = paso(3, k3, b, zonas.isNotEmpty()) { x -> zonas.forEach { ajustarZona(x, it) } }
        paso(4, listOf(k3, e.tapados), b, e.tapados.isNotEmpty()) { pixelar(it, e.tapados) }
    }

    suspend fun aplicar(e: Edicion, recortar: Boolean = true): Bitmap {
        val b = baseActual(e)
        val w = b.width
        val h = b.height
        val q = encuadrar(w, h, e, recortar)
        val clave = listOf(
            e.arreglos, e.caras, e.retrato, e.fondo, e.zonas, e.tapados, e.total, e.filtro, e.fuerzaFiltro, e.giros, e.espejo, e.grados,
            if (recortar) e.recorte else null,
        )
        var listo = color
        if (listo == null || clave != claveColor) {
            val encuadrada = Bitmap.createBitmap(
                max(1, q.ancho.roundToInt()), max(1, q.alto.roundToInt()), Bitmap.Config.ARGB_8888,
            )
            Canvas(encuadrada).drawBitmap(b, q.matriz, Paint(Paint.FILTER_BITMAP_FLAG))
            if (!recordar) b.recycle()
            listo = revelar(encuadrada, e.total, e.filtro.tinte, e.fuerzaFiltro)
            if (listo !== encuadrada) encuadrada.recycle()
            if (recordar) {
                color = listo
                claveColor = clave
            }
        }
        if (!e.acabado.nada || !e.colores.nada) {
            val clave2 = listOf(clave, e.acabado, e.colores)
            val previo = final
            if (previo == null || clave2 != claveFinal) {
                val nuevo = acabar(listo, e.acabado, e.colores)
                if (recordar) {
                    final = nuevo
                    claveFinal = clave2
                } else listo.recycle()
                listo = nuevo
            } else listo = previo
        }
        if (e.trazos.isEmpty() && e.letreros.isEmpty()) return listo
        val salida = if (recordar) listo.copy(Bitmap.Config.ARGB_8888, true) else listo
        dibujarEncima(salida, e, q, w, h)
        return salida
    }

    /** Calcula cómo borrar lo que se pintó. null si es demasiado grande para rellenarlo con lo que queda. */
    suspend fun borrar(e: Edicion, pintado: List<Trazo>): Borrado? {
        val b = arreglada(e)
        val w = b.width.toFloat()
        val h = b.height.toFloat()
        val r = pintado.maxOf { it.grosor } * w / 2
        val xs = pintado.flatMap { t -> t.puntos.map { it.x * w } }
        val ys = pintado.flatMap { t -> t.puntos.map { it.y * h } }
        val lado = max(xs.max() - xs.min(), ys.max() - ys.min()) + 2 * r
        // Cuánto de la foto se mira alrededor para encontrar con qué rellenar.
        val m = r + max(lado * .9f, max(w, h) * .12f)
        val x0 = max(0f, xs.min() - m).toInt()
        val y0 = max(0f, ys.min() - m).toInt()
        val zw = min(w, xs.max() + m).toInt() - x0
        val zh = min(h, ys.max() + m).toInt() - y0
        if (zw < 16 || zh < 16) return null
        val trozo = Bitmap.createBitmap(b, x0, y0, zw, zh)
        val chica = achicar(trozo, Relleno.LADO)
        val gw = chica.width
        val gh = chica.height
        val k = gw / zw.toFloat()
        val p = IntArray(gw * gh)
        chica.getPixels(p, 0, gw, 0, 0, gw, gh)
        val marca = FloatArray(gw * gh)
        for (t in pintado) {
            val puntos = FloatArray(t.puntos.size * 2) { i ->
                val o = t.puntos[i / 2]
                if (i % 2 == 0) (o.x * w - x0) / zw else (o.y * h - y0) / zh
            }
            // Un poco más allá de lo pintado: el borde del objeto siempre se escapa.
            val radio = t.grosor * w / 2 * k + 1.5f
            recorrer(puntos, gw, gh, radio) { x, y -> sello(marca, gw, gh, x, y, radio) }
            if (t.lleno) rellenar(FloatArray(puntos.size) { puntos[it] * if (it % 2 == 0) gw else gh }, gw, gh)
                .forEachIndexed { i, v -> marca[i] = max(marca[i], v) }
        }
        val hueco = BooleanArray(gw * gh) { marca[it] > .3f }
        val cuantos = hueco.count { it }
        if (cuantos == 0 || cuantos > gw * gh * .72f) return null
        val (dx, dy) = Relleno.buscar(p, gw, gh, hueco) ?: return null
        return Borrado(x0 / w, y0 / h, (x0 + zw) / w, (y0 + zh) / h, gw, gh, hueco, dx, dy)
    }

    private fun rellenar(b: Bitmap, z: Borrado) {
        val x0 = (z.x0 * b.width).roundToInt().coerceIn(0, b.width - 1)
        val y0 = (z.y0 * b.height).roundToInt().coerceIn(0, b.height - 1)
        val w = (z.x1 * b.width).roundToInt().coerceIn(x0 + 1, b.width) - x0
        val h = (z.y1 * b.height).roundToInt().coerceIn(y0 + 1, b.height) - y0
        val p = IntArray(w * h)
        b.getPixels(p, 0, w, x0, y0, w, h)
        Relleno.aplicar(p, w, h, z)
        b.setPixels(p, 0, w, x0, y0, w, h)
    }

    private fun curar(b: Bitmap, r: Retoque) {
        val w = b.width.toFloat()
        val radio = max(2, (r.radio * w).roundToInt())
        val dx = (r.dx * w).roundToInt()
        val dy = (r.dy * w).roundToInt()
        val cx = (r.x * w).roundToInt()
        val cy = (r.y * b.height).roundToInt()
        val m = (radio * 1.5f).toInt() + 2
        val x0 = max(0, min(cx, cx + dx) - m)
        val y0 = max(0, min(cy, cy + dy) - m)
        val aw = min(b.width, max(cx, cx + dx) + m) - x0
        val ah = min(b.height, max(cy, cy + dy) + m) - y0
        if (aw <= 0 || ah <= 0) return
        val p = IntArray(aw * ah)
        b.getPixels(p, 0, aw, x0, y0, aw, ah)
        Revelado.tapar(p, aw, ah, cx - x0, cy - y0, radio, dx, dy)
        b.setPixels(p, 0, aw, x0, y0, aw, ah)
    }

    private suspend fun embellecer(b: Bitmap, e: Edicion) {
        val guardadas = bellezas?.takeIf { it.first == e.arreglos }?.second
        val nuevas = HashMap<Cara, Belleza>()
        for (c in e.caras) {
            val z = Belleza.zona(c)
            val x0 = (z.x0 * b.width).toInt()
            val y0 = (z.y0 * b.height).toInt()
            val w = (z.x1 * b.width).toInt() - x0
            val h = (z.y1 * b.height).toInt() - y0
            if (w < 24 || h < 24) continue
            val p = IntArray(w * h)
            b.getPixels(p, 0, w, x0, y0, w, h)
            val exacta = Marco01(x0 / b.width.toFloat(), y0 / b.height.toFloat(), (x0 + w) / b.width.toFloat(), (y0 + h) / b.height.toFloat())
            val belleza = guardadas?.get(c) ?: Belleza(c, p, w, h, exacta)
            nuevas[c] = belleza
            coroutineScope {
                (0 until h step 64).map { y -> async(Dispatchers.Default) { belleza.aplicar(p, w, h, y, min(h, y + 64), e.retrato) } }.awaitAll()
            }
            b.setPixels(p, 0, w, x0, y0, w, h)
        }
        if (recordar) bellezas = e.arreglos to nuevas
    }

    private suspend fun ponerFondo(b: Bitmap, f: Fondo) {
        val mascara = f.mascara ?: return
        if (f.modo == ModoFondo.Foto && f.foto == null) return
        val fondos = Fondos(plano(b, 400), mascara, f.modo, f.fuerza, f.color)
        val otra = if (f.modo == ModoFondo.Foto) f.foto?.let { foto ->
            val o = abrir(checkNotNull(c) { "Falta la foto de fondo" }, Uri.parse(foto.ruta), b.width * b.height)
            val s = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
            val k = max(b.width / o.width.toFloat(), b.height / o.height.toFloat())
            val m = Matrix().apply {
                setScale(k, k)
                postTranslate((b.width - o.width * k) / 2, (b.height - o.height * k) / 2)
            }
            Canvas(s).drawBitmap(o, m, Paint(Paint.FILTER_BITMAP_FLAG))
            o.recycle()
            s
        } else null
        if (f.modo == ModoFondo.Sin) b.setHasAlpha(true)
        val w = b.width
        val h = b.height
        porFranjas(b, b, 0) { p, _, _, salida, filas, y ->
            val detras = otra?.let { o -> IntArray(w * filas).also { o.getPixels(it, 0, w, 0, y, w, filas) } }
            fondos.franja(p, filas, w, y, h, detras)
            p.copyInto(salida, 0, 0, w * filas)
        }
        otra?.recycle()
    }

    private suspend fun ajustarZona(b: Bitmap, z: Zona) {
        val w = b.width
        val h = b.height
        val curva = Revelado.curva(z.ajustes)
        porFranjas(b, b, 0) { p, filas, _, s, n, y ->
            Revelado.franja(p, filas, 0, s, n, w, y, h, z.ajustes.copy(nitidez = 0f, bordes = 0f), null, 0f, curva)
            for (f in 0 until n) {
                val v = (y + f + .5f) / h
                for (x in 0 until w) {
                    val i = f * w + x
                    val k = z.mascara.en((x + .5f) / w, v)
                    if (k >= .998f) continue
                    val a = p[i]
                    val d = s[i]
                    var c = a and (0xFF shl 24)
                    for (q in 0..16 step 8) {
                        val o = (a shr q) and 255
                        c = c or ((o + (((d shr q) and 255) - o) * k + .5f).toInt().coerceIn(0, 255) shl q)
                    }
                    s[i] = c
                }
            }
        }
    }

    private fun pixelar(b: Bitmap, tapados: List<Trazo>) {
        val w = b.width.toFloat()
        val h = b.height.toFloat()
        // Cuadros grandes: con pocos cuadros no se puede reconstruir una cara o un número.
        val lado = max(b.width, b.height) / 36f
        val chica = Bitmap.createScaledBitmap(
            b, max(1, (w / lado).roundToInt()), max(1, (h / lado).roundToInt()), true,
        )
        val sombra = BitmapShader(chica, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sombra.setLocalMatrix(Matrix().apply { setScale(w / chica.width, h / chica.height) })
        val c = Canvas(b)
        for (t in tapados) {
            val pincel = pincel(t.grosor * w).apply {
                shader = sombra
                isFilterBitmap = false
            }
            c.drawPath(camino(t.puntos) { Offset(it.x * w, it.y * h) }, pincel)
        }
    }

    private fun pincel(grosor: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = grosor
    }

    private fun camino(puntos: List<Offset>, lugar: (Offset) -> Offset): Path {
        val c = Path()
        puntos.forEachIndexed { i, o ->
            val q = lugar(o)
            if (i == 0) c.moveTo(q.x, q.y) else c.lineTo(q.x, q.y)
        }
        // Un toque sin mover también deja marca.
        if (puntos.size == 1) lugar(puntos[0]).let { c.lineTo(it.x + .1f, it.y) }
        return c
    }

    private fun dibujarEncima(destino: Bitmap, e: Edicion, q: Encuadre, w: Int, h: Int) {
        val c = Canvas(destino)
        fun lugar(x: Float, y: Float): Offset {
            val p = floatArrayOf(x * w, y * h)
            q.matriz.mapPoints(p)
            return Offset(p[0], p[1])
        }
        for (t in e.trazos) {
            c.drawPath(
                camino(t.puntos) { lugar(it.x, it.y) },
                pincel(t.grosor * w * q.escala).apply { color = t.color },
            )
        }
        for (l in e.letreros) {
            val tam = l.tam * destino.width
            val oscuro = (l.color and 0xFF) + ((l.color shr 8) and 0xFF) + ((l.color shr 16) and 0xFF) < 380
            val pintura = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = l.color
                textSize = tam
                typeface = Typeface.DEFAULT_BOLD
                if (!l.fondo) setShadowLayer(tam * .12f, 0f, tam * .04f, if (oscuro) 0x88FFFFFF.toInt() else 0xAA000000.toInt())
            }
            val maximo = (destino.width * .92f).toInt()
            val ancho = l.texto.lines().maxOf { pintura.measureText(it) }.toInt() + 2
            val caja = StaticLayout.Builder
                .obtain(l.texto, 0, l.texto.length, pintura, min(ancho, maximo).coerceAtLeast(1))
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
            val o = lugar(l.x, l.y)
            c.save()
            c.translate(o.x - caja.width / 2f, o.y - caja.height / 2f)
            if (l.fondo) {
                val m = tam * .35f
                c.drawRoundRect(
                    -m, -m * .6f, caja.width + m, caja.height + m * .6f, m, m,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (oscuro) 0xE6FFFFFF.toInt() else 0xB3000000.toInt()
                    },
                )
            }
            caja.draw(c)
            c.restore()
        }
    }

    companion object {
        suspend fun revelar(b: Bitmap, a: Ajustes, tinte: Tinte?, fuerza: Float): Bitmap {
            if (a == Ajustes() && tinte == null) return b
            val w = b.width
            val h = b.height
            val salida = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val curva = Revelado.curva(a)
            porFranjas(b, salida, if (a.nitidez > 0) Revelado.radioNitidez(w, h) else 0) { p, alto, arriba, s, n, y ->
                Revelado.franja(p, alto, arriba, s, n, w, y, h, a, tinte, fuerza, curva)
            }
            return salida
        }

        private suspend fun acabar(b: Bitmap, e: Efectos, c: Colores): Bitmap {
            val w = b.width
            val h = b.height
            val salida = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val a = Acabado(plano(b, 400), e, c)
            porFranjas(b, salida, a.margen(w, h)) { p, alto, arriba, s, n, y -> a.franja(p, alto, arriba, s, n, w, y, h) }
            return salida
        }

        /**
         * Procesa por franjas y en paralelo, para no necesitar la foto entera en la memoria de la app. [hacer] recibe las
         * filas de entrada, cuántas son, cuántas sobran arriba, la salida, cuántas filas escribir y desde cuál.
         */
        private suspend fun porFranjas(
            de: Bitmap, a: Bitmap, margen: Int, hacer: (IntArray, Int, Int, IntArray, Int, Int) -> Unit,
        ) {
            val w = de.width
            val h = de.height
            val nucleos = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            val filas = (1_000_000 / w).coerceIn(32, 512)
            (0 until h step filas).chunked(nucleos).forEach { tanda ->
                coroutineScope {
                    tanda.map { y ->
                        async(Dispatchers.Default) {
                            val n = min(filas, h - y)
                            val desde = max(0, y - margen)
                            val alto = min(h, y + n + margen) - desde
                            val entrada = IntArray(w * alto)
                            de.getPixels(entrada, 0, w, 0, desde, w, alto)
                            val s = IntArray(w * n)
                            hacer(entrada, alto, y - desde, s, n, y)
                            Pair(y, s)
                        }
                    }.awaitAll()
                }.forEach { (y, s) -> a.setPixels(s, 0, w, 0, y, w, s.size / w) }
            }
        }

        /** Reduce a la mitad varias veces: de un solo salto se pierden puntos y aparecen dientes. */
        fun achicar(b: Bitmap, lado: Int): Bitmap {
            var s = b
            while (max(s.width, s.height) > lado * 2) {
                s = Bitmap.createScaledBitmap(s, max(1, s.width / 2), max(1, s.height / 2), true)
            }
            val k = lado / max(s.width, s.height).toFloat()
            return if (k >= 1f) s else Bitmap.createScaledBitmap(s, max(1, (s.width * k).toInt()), max(1, (s.height * k).toInt()), true)
        }

        fun plano(b: Bitmap, lado: Int): Plano {
            val s = achicar(b, lado)
            val p = IntArray(s.width * s.height)
            s.getPixels(p, 0, s.width, 0, 0, s.width, s.height)
            return Plano.de(p, s.width, s.height)
        }

        fun abrir(c: Context, uri: Uri, maxPixeles: Int, medir: (Int, Int) -> Unit = { _, _ -> }): Bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                medir(info.size.width, info.size.height)
                val k = sqrt(maxPixeles.toDouble() / (info.size.width.toDouble() * info.size.height))
                if (k < 1) d.setTargetSize(max(1, (info.size.width * k).toInt()), max(1, (info.size.height * k).toInt()))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }

        /** Guarda una copia junto a la original y devuelve su dirección. */
        suspend fun guardar(c: Context, m: Medio, e: Edicion): Guardada = withContext(Dispatchers.Default) {
            // Con memoria de sobra la foto sale de su tamaño real; si no alcanza, se intenta más chica.
            val libre = android.app.ActivityManager.MemoryInfo().also {
                c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it)
            }.availMem
            val tope = (libre / 2 / 20).coerceIn(16_000_000, 110_000_000).toInt()
            var real = 0L
            var usados = 0L
            var hdr = false
            var hueca = false
            fun hacerBase(maximo: Int): Bitmap = abrir(c, m.uri, maximo) { w, h -> real = w.toLong() * h }.also {
                usados = it.width.toLong() * it.height
                hdr = android.os.Build.VERSION.SDK_INT >= 34 && it.hasGainmap()
                hueca = tieneHuecos(it)
            }
            var lista: Bitmap? = null
            for (n in listOf(tope, 16_000_000, 6_000_000).distinct()) {
                try {
                    lista = Taller(hacerBase(n), recordar = false, c = c).aplicar(e)
                    break
                } catch (x: OutOfMemoryError) {
                    if (n == 6_000_000) throw x
                }
            }
            val b = checkNotNull(lista)
            val uri = withContext(Dispatchers.IO) {
                escribir(c, m.nombre.substringBeforeLast('.') + MARCA, m.carpeta, m.momento, b, m, e.transparente || hueca)
            }
            val mp = { n: Long -> "%.0f MP".format(n / 1_000_000f) }
            val pierde = listOfNotNull(
                if (usados < real * 9 / 10) "La original tiene ${mp(real)} y esta se trabajó a ${mp(usados)}, por la memoria del teléfono." else null,
                if (hdr) "La original es HDR y la copia pierde ese brillo extra." else null,
            )
            try {
                Ediciones.guardar(c, uri, m, e)
            } catch (x: Exception) {
                // La copia ya está a salvo; solo no se podrá reabrir.
            }
            Guardada(uri, b.width, b.height, if (pierde.isEmpty()) null else pierde.joinToString(" ") + " Conviene conservar la original.")
        }

        /** true si de verdad se ve algo transparente; muchas capturas dicen que sí y no lo tienen. */
        fun tieneHuecos(b: Bitmap): Boolean {
            if (!b.hasAlpha()) return false
            val s = Bitmap.createScaledBitmap(b, 64, 64, true)
            val p = IntArray(64 * 64)
            s.getPixels(p, 0, 64, 0, 0, 64, 64)
            return p.any { it ushr 24 < 240 }
        }

        /** Para lo que no admite transparencia: sin esto, lo transparente sale negro. */
        fun sobreBlanco(b: Bitmap): Bitmap {
            if (!tieneHuecos(b)) return b
            val s = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
            Canvas(s).apply {
                drawColor(android.graphics.Color.WHITE)
                drawBitmap(b, 0f, 0f, null)
            }
            b.recycle()
            return s
        }

        /** [nombre] sin extensión. [de] es la foto de la que se copian fecha y cámara, si la hay. */
        fun escribir(c: Context, nombre: String, lugar: String, momento: Long, b: Bitmap, de: Medio?, transparente: Boolean = false, jpeg: Int = 95): Uri {
            // JPG no sabe guardar partes transparentes.
            val r = c.contentResolver
            val carpeta = lugar.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") }
            val valores = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$nombre.${if (transparente) "png" else "jpg"}")
                put(MediaStore.MediaColumns.MIME_TYPE, if (transparente) "image/png" else "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta ?: "Pictures/Iris/")
                put(MediaStore.MediaColumns.DATE_TAKEN, momento)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = checkNotNull(
                r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores),
            ) { "No pude crear el archivo" }
            try {
                checkNotNull(r.openOutputStream(uri)) { "No pude crear el archivo" }
                    .use { check(b.compress(if (transparente) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, jpeg, it)) { "No pude guardar la foto" } }
                copiarDatos(c, de, momento, uri)
                val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                check(r.update(uri, listo, null, null) == 1) { "No pude guardar la foto" }
            } catch (x: Exception) {
                r.delete(uri, null, null)
                throw x
            }
            return uri
        }

        /** Conserva fecha y cámara. Si algo falla la foto igual sirve. */
        private fun copiarDatos(c: Context, de: Medio?, momento: Long, uri: Uri) {
            try {
                val viejo = de?.let { m -> c.contentResolver.openInputStream(conUbicacion(c, m.uri))?.use { ExifInterface(it) } }
                c.contentResolver.openFileDescriptor(uri, "rw")?.use { fd ->
                    val nuevo = ExifInterface(fd.fileDescriptor)
                    listOf(
                        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME,
                        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
                    ).forEach { t -> viejo?.getAttribute(t)?.let { nuevo.setAttribute(t, it) } }
                    if (nuevo.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
                        nuevo.setAttribute(
                            ExifInterface.TAG_DATETIME_ORIGINAL,
                            SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(momento)),
                        )
                    }
                    nuevo.saveAttributes()
                }
            } catch (x: Exception) {
                // La fecha también va en la galería (DATE_TAKEN).
            }
        }

        const val MARCA = "_editada"
    }
}

/** Android borra la ubicación de lo que entrega, salvo que se pida el original con este permiso. */
fun conUbicacion(c: Context, uri: Uri): Uri =
    if (uri.authority == "media" && c.checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    ) MediaStore.setRequireOriginal(uri) else uri
