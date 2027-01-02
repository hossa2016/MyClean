package com.hossa.limpiafotos

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import java.security.MessageDigest
import java.util.concurrent.Executors

data class Medio(
    val id: Long,
    val uri: Uri,
    val nombre: String,
    val peso: Long,
    val momento: Long,
    val modificado: Long,
    val pixeles: Long,
    val carpeta: String,
    val duracion: Long,
    val favorita: Boolean,
    val esVideo: Boolean,
    /** Cuándo la borra Android, si está en la papelera. */
    val vence: Long = 0,
) {
    /** Lleva menos de una semana en la papelera, o no se sabe cuánto. */
    val recienTirada get() = vence == 0L || vence > System.currentTimeMillis() + 23L * 86_400_000

    /** Cambia si el archivo cambió por dentro, aunque conserve su lugar en la galería. */
    val firma: Long = peso * 1_000_003 + modificado

    // Se calcula una sola vez: se consulta miles de veces al dibujar.
    val esCaptura: Boolean = !esVideo && listOf(carpeta, nombre).any {
        it.contains("screenshot", ignoreCase = true) || it.contains("captura", ignoreCase = true)
    }
}

/** La mejor primero: favorita, más resolución, más peso y, a igualdad, la más antigua. */
val mejorPrimero: Comparator<Medio> =
    compareByDescending<Medio> { it.favorita }
        .thenByDescending { it.pixeles }
        .thenByDescending { it.peso }
        .thenBy { it.momento }
        .thenBy { it.id }

enum class Criterio(val texto: String) {
    Pesadas("Tamaño: mayor primero"),
    Livianas("Tamaño: menor primero"),
    Recientes("Fecha: reciente primero"),
    Antiguas("Fecha: antigua primero"),
    Nombre("Nombre: de la A a la Z"),
    Duracion("Duración: larga primero"),
    Borrosas("Más borrosa primero");

    fun ordenar(lista: List<Medio>): List<Medio> = when (this) {
        Pesadas -> lista.sortedByDescending { it.peso }
        Livianas -> lista.sortedBy { it.peso }
        Recientes -> lista.sortedByDescending { it.momento }
        Antiguas -> lista.sortedBy { it.momento }
        Nombre -> lista.sortedBy { it.nombre.lowercase() }
        Duracion -> lista.sortedByDescending { it.duracion }
        Borrosas -> lista
    }

    /** Ordena los grupos entre sí; dentro de cada uno la sugerida sigue de primera. */
    fun ordenarGrupos(grupos: List<List<Medio>>): List<List<Medio>> = when (this) {
        Livianas -> grupos.sortedBy { g -> g.sumOf { it.peso } }
        Recientes -> grupos.sortedByDescending { g -> g.maxOf { it.momento } }
        Antiguas -> grupos.sortedBy { g -> g.minOf { it.momento } }
        else -> grupos.sortedByDescending { g -> g.sumOf { it.peso } }
    }

    companion object {
        val basicos = listOf(Pesadas, Livianas, Recientes, Antiguas)
    }
}

object Biblioteca {
    private val columnas = arrayOf(
        MediaColumns._ID,
        MediaColumns.DISPLAY_NAME,
        MediaColumns.SIZE,
        MediaColumns.DATE_TAKEN,
        MediaColumns.DATE_MODIFIED,
        MediaColumns.WIDTH,
        MediaColumns.HEIGHT,
        MediaColumns.RELATIVE_PATH,
        MediaColumns.DURATION,
        MediaColumns.IS_FAVORITE,
        MediaColumns.DATE_EXPIRES,
    )

    fun leer(resolver: ContentResolver, papelera: Boolean = false): List<Medio> =
        leerTipo(resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, papelera) +
            leerTipo(resolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, papelera)

    private fun leerTipo(
        resolver: ContentResolver,
        base: Uri,
        esVideo: Boolean,
        papelera: Boolean,
    ): List<Medio> {
        val opciones = Bundle().apply {
            putInt(
                MediaStore.QUERY_ARG_MATCH_TRASHED,
                if (papelera) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE,
            )
        }
        val lista = mutableListOf<Medio>()
        resolver.query(base, columnas, opciones, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val modificado = c.getLong(4)
                val tomada = c.getLong(3)
                lista += Medio(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    nombre = c.getString(1).orEmpty(),
                    peso = c.getLong(2),
                    momento = if (tomada > 0) tomada else FechaNombre.leer(c.getString(1).orEmpty()) ?: (modificado * 1000),
                    modificado = modificado,
                    pixeles = c.getLong(5) * c.getLong(6),
                    carpeta = c.getString(7).orEmpty(),
                    duracion = c.getLong(8),
                    favorita = c.getInt(9) == 1,
                    esVideo = esVideo,
                    vence = if (papelera) c.getLong(10) * 1000 else 0,
                )
            }
        }
        return lista
    }

    /** Resumen SHA-256 del archivo completo; null si no se pudo leer entero. */
    fun resumen(resolver: ContentResolver, m: Medio, seguir: () -> Boolean): String? = try {
        resolver.openInputStream(m.uri)?.use { entrada ->
            val digest = MessageDigest.getInstance("SHA-256")
            val bloque = ByteArray(256 * 1024)
            while (true) {
                if (!seguir()) return null
                val n = entrada.read(bloque)
                if (n < 0) break
                digest.update(bloque, 0, n)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        null
    }

    /** Resumen de los primeros y los últimos 64 KB. */
    fun muestra(resolver: ContentResolver, m: Medio): String? = try {
        resolver.openFileDescriptor(m.uri, "r")?.use { fd ->
            java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                val digest = MessageDigest.getInstance("SHA-256")
                val b = java.nio.ByteBuffer.allocate(65536)
                for (p in listOf(0L, maxOf(0L, ch.size() - 65536))) {
                    b.clear()
                    var lugar = p
                    while (b.hasRemaining()) {
                        val n = ch.read(b, lugar)
                        if (n < 0) break
                        lugar += n
                    }
                    b.flip()
                    digest.update(b)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }
    } catch (e: Exception) {
        null
    }

    fun huella(resolver: ContentResolver, m: Medio): Huella? = try {
        val original = resolver.loadThumbnail(m.uri, Size(384, 384), null)
        val bmp = if (original.config == Bitmap.Config.HARDWARE) {
            original.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            original
        }
        val pixeles = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixeles, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        Parecido.huella(m.id, m.momento, pixeles, bmp.width, bmp.height)
            ?.copy(nitidez = Nitidez.medir(pixeles, bmp.width, bmp.height))
    } catch (e: Exception) {
        null
    }
}

/** Recuerda las huellas entre usos para que solo el primer análisis sea lento. */
class CacheHuellas(contexto: Context) {
    private val archivo = File(contexto.filesDir, "huellas.txt")

    private fun clave(m: Medio) = "${m.id}:${m.modificado}:${m.peso}"

    fun cargar(medios: List<Medio>): MutableMap<Long, Huella> {
        val porClave = medios.associateBy { clave(it) }
        val mapa = HashMap<Long, Huella>()
        if (!archivo.exists()) return mapa
        try {
            archivo.forEachLine { linea ->
                val p = linea.split(' ')
                val m = if (p.size == 7) porClave[p[0]] else null
                if (m != null) {
                    mapa[m.id] = Huella(
                        m.id, m.momento, p[1].toLong(),
                        p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toInt(),
                        p[6].toInt(),
                    )
                }
            }
        } catch (e: Exception) {
            archivo.delete()
            mapa.clear()
        }
        return mapa
    }

    fun guardar(medios: List<Medio>, huellas: Map<Long, Huella>) {
        try {
            val temporal = File(archivo.path + ".tmp")
            temporal.bufferedWriter().use { w ->
                for (m in medios) {
                    val f = huellas[m.id] ?: continue
                    w.write("${clave(m)} ${f.bits} ${f.rojo} ${f.verde} ${f.azul} ${f.contraste} ${f.nitidez}\n")
                }
            }
            temporal.renameTo(archivo)
        } catch (e: Exception) {
            // Sin caché el próximo análisis tarda más, pero funciona igual.
        }
    }
}

/** Resúmenes SHA-256 ya calculados, para no volver a leer los mismos archivos. */
object CacheResumenes {
    private fun archivo(c: Context) = File(c.filesDir, "resumenes.txt")

    fun cargar(c: Context): Map<String, String> = try {
        archivo(c).readLines().mapNotNull { l -> l.split(' ').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    } catch (e: Exception) {
        emptyMap()
    }

    fun guardar(c: Context, datos: Map<String, String>) {
        try {
            val t = File(archivo(c).path + ".tmp")
            t.writeText(datos.entries.joinToString("\n") { "${it.key} ${it.value}" })
            t.renameTo(archivo(c))
        } catch (e: Exception) {
            // Sin esto el próximo análisis solo tarda más.
        }
    }
}

object Miniaturas {
    /** Foto casi completa, para hacer zoom de verdad; los videos usan su miniatura. */
    suspend fun grande(resolver: ContentResolver, m: Medio): ImageBitmap? = withContext(aparte) {
        try {
            if (m.esVideo) {
                miniatura(resolver, m, 1440).asImageBitmap()
            } else {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, m.uri)) { d, info, _ ->
                    val mayor = max(info.size.width, info.size.height)
                    if (mayor > 3000) d.setTargetSampleSize((mayor + 2999) / 3000)
                }.asImageBitmap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Las grandes van por su lado para no hacer esperar a las miniaturas. */
    private val aparte = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
    private val hilos = Executors.newFixedThreadPool(4).asCoroutineDispatcher()

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 5).toInt(),
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 + 1
    }

    /** Lo recibido de otra app todavía no está en la galería, así que su miniatura se hace aquí. */
    fun miniatura(resolver: ContentResolver, m: Medio, lado: Int): Bitmap = when {
        // Android entrega sus miniaturas más chicas de lo pedido: para ver bien se abre la foto misma.
        lado > 600 && !m.esVideo && m.uri.scheme != "file" ->
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, m.uri)) { d, info, _ ->
                val mayor = max(info.size.width, info.size.height)
                if (mayor > lado) d.setTargetSampleSize((mayor / lado).coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        m.uri.scheme != "file" -> resolver.loadThumbnail(m.uri, Size(lado, lado), null)
        m.esVideo -> ThumbnailUtils.createVideoThumbnail(File(m.uri.path!!), Size(lado, lado), null)
        else -> ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(m.uri.path!!))) { d, info, _ ->
            val mayor = max(info.size.width, info.size.height)
            if (mayor > lado) d.setTargetSampleSize((mayor + lado - 1) / lado)
        }
    }

    suspend fun deArchivo(a: Archivo): ImageBitmap? {
        val clave = "${a.ruta}:${a.fecha}"
        cache.get(clave)?.let { return it.asImageBitmap() }
        return withContext(hilos) {
            try {
                val f = File(a.ruta)
                val lado = Size(160, 160)
                val bmp = if (a.tipo == Tipo.Videos) ThumbnailUtils.createVideoThumbnail(f, lado, null)
                else ThumbnailUtils.createImageThumbnail(f, lado, null)
                cache.put(clave, bmp)
                bmp.asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    fun lista(m: Medio, lado: Int): ImageBitmap? =
        cache.get("${m.id}:${m.modificado}:$lado")?.asImageBitmap()

    suspend fun cargar(resolver: ContentResolver, m: Medio, lado: Int): ImageBitmap? =
        withContext(hilos) {
            try {
                val bmp = miniatura(resolver, m, lado)
                cache.put("${m.id}:${m.modificado}:$lado", bmp)
                bmp.asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
}
