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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Todo se guarda en fracciones de la foto original, así la vista previa y la foto final coinciden.
data class Retoque(val x: Float, val y: Float, val radio: Float, val dx: Float, val dy: Float)

data class Trazo(val puntos: List<Offset>, val grosor: Float, val color: Int)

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
    val retoques: List<Retoque> = emptyList(),
    val tapados: List<Trazo> = emptyList(),
    val trazos: List<Trazo> = emptyList(),
    val letreros: List<Letrero> = emptyList(),
) {
    val total: Ajustes
        get() = (auto?.let { ajustes.mas(it, fuerzaAuto) } ?: ajustes).mas(filtro.ajustes, fuerzaFiltro)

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
class Taller(val original: Bitmap, private val recordar: Boolean = true) {
    private var claveBase: Any? = null
    private var claveColor: Any? = null
    private var base: Bitmap = original
    private var color: Bitmap? = null

    fun baseActual(e: Edicion): Bitmap {
        val clave = e.retoques to e.tapados
        if (clave == claveBase) return base
        base = if (e.retoques.isEmpty() && e.tapados.isEmpty()) original else retocar(e)
        claveBase = clave
        return base
    }

    suspend fun aplicar(e: Edicion, recortar: Boolean = true): Bitmap {
        val b = baseActual(e)
        val q = encuadrar(b.width, b.height, e, recortar)
        val clave = listOf(
            claveBase, e.total, e.filtro, e.fuerzaFiltro, e.giros, e.espejo, e.grados,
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
        if (e.trazos.isEmpty() && e.letreros.isEmpty()) return listo
        val salida = if (recordar) listo.copy(Bitmap.Config.ARGB_8888, true) else listo
        dibujarEncima(salida, e, q, b.width, b.height)
        return salida
    }

    private fun retocar(e: Edicion): Bitmap {
        val b = original.copy(Bitmap.Config.ARGB_8888, true)
        val w = b.width.toFloat()
        val h = b.height.toFloat()
        for (r in e.retoques) {
            val radio = max(2, (r.radio * w).roundToInt())
            val dx = (r.dx * w).roundToInt()
            val dy = (r.dy * w).roundToInt()
            val cx = (r.x * w).roundToInt()
            val cy = (r.y * h).roundToInt()
            val m = (radio * 1.5f).toInt() + 2
            val x0 = max(0, min(cx, cx + dx) - m)
            val y0 = max(0, min(cy, cy + dy) - m)
            val aw = min(b.width, max(cx, cx + dx) + m) - x0
            val ah = min(b.height, max(cy, cy + dy) + m) - y0
            if (aw <= 0 || ah <= 0) continue
            val p = IntArray(aw * ah)
            b.getPixels(p, 0, aw, x0, y0, aw, ah)
            Revelado.tapar(p, aw, ah, cx - x0, cy - y0, radio, dx, dy)
            b.setPixels(p, 0, aw, x0, y0, aw, ah)
        }
        if (e.tapados.isNotEmpty()) {
            // Cuadros grandes: con pocos cuadros no se puede reconstruir una cara o un número.
            val lado = max(b.width, b.height) / 36f
            val chica = Bitmap.createScaledBitmap(
                b, max(1, (w / lado).roundToInt()), max(1, (h / lado).roundToInt()), true,
            )
            val sombra = BitmapShader(chica, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            sombra.setLocalMatrix(Matrix().apply { setScale(w / chica.width, h / chica.height) })
            val c = Canvas(b)
            for (t in e.tapados) {
                val pincel = pincel(t.grosor * w).apply {
                    shader = sombra
                    isFilterBitmap = false
                }
                c.drawPath(camino(t.puntos) { Offset(it.x * w, it.y * h) }, pincel)
            }
        }
        return b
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
            val margen = if (a.nitidez > 0) Revelado.radioNitidez(w, h) else 0
            val nucleos = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            // Por franjas, para no necesitar la foto entera en la memoria de la app.
            val filas = (1_000_000 / w).coerceIn(32, 512)
            (0 until h step filas).chunked(nucleos).forEach { tanda ->
                coroutineScope {
                    tanda.map { y ->
                        async(Dispatchers.Default) {
                            val n = min(filas, h - y)
                            val desde = max(0, y - margen)
                            val alto = min(h, y + n + margen) - desde
                            val entrada = IntArray(w * alto)
                            b.getPixels(entrada, 0, w, 0, desde, w, alto)
                            val s = IntArray(w * n)
                            Revelado.franja(entrada, alto, y - desde, s, n, w, y, h, a, tinte, fuerza, curva)
                            Pair(y, s)
                        }
                    }.awaitAll()
                }.forEach { (y, s) -> salida.setPixels(s, 0, w, 0, y, w, s.size / w) }
            }
            return salida
        }

        fun abrir(c: Context, uri: Uri, maxPixeles: Int): Bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                val k = sqrt(maxPixeles.toDouble() / (info.size.width.toDouble() * info.size.height))
                if (k < 1) d.setTargetSize(max(1, (info.size.width * k).toInt()), max(1, (info.size.height * k).toInt()))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }

        /** Guarda una copia junto a la original y devuelve su dirección. */
        suspend fun guardar(c: Context, m: Medio, e: Edicion): Uri = withContext(Dispatchers.Default) {
            val lista = try {
                Taller(abrir(c, m.uri, 16_000_000), recordar = false).aplicar(e)
            } catch (x: OutOfMemoryError) {
                Taller(abrir(c, m.uri, 6_000_000), recordar = false).aplicar(e)
            }
            withContext(Dispatchers.IO) {
                escribir(c, m.nombre.substringBeforeLast('.') + MARCA, m.carpeta, m.momento, lista, m)
            }
        }

        /** [nombre] sin extensión. [de] es la foto de la que se copian fecha y cámara, si la hay. */
        fun escribir(c: Context, nombre: String, lugar: String, momento: Long, b: Bitmap, de: Medio?): Uri {
            val r = c.contentResolver
            val carpeta = lugar.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") }
            val valores = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$nombre.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta ?: "Pictures/Iris/")
                put(MediaStore.MediaColumns.DATE_TAKEN, momento)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = checkNotNull(
                r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores),
            ) { "No pude crear el archivo" }
            try {
                checkNotNull(r.openOutputStream(uri)) { "No pude crear el archivo" }
                    .use { check(b.compress(Bitmap.CompressFormat.JPEG, 95, it)) { "No pude guardar la foto" } }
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
