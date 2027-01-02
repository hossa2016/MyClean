package com.hossa.limpiafotos

import android.media.MediaFormat
import android.content.ContentUris
import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min

enum class Calidad(val texto: String, val lado: Int, val bits: Long) {
    Alta("Casi igual", 1080, 5_000_000),
    Media("Ahorra más", 720, 2_500_000),
}

/** [nueva] es el id de la copia en la galería. [hdr]: el original tenía más brillo y color del que guarda la copia. */
class Comprimido(val original: Medio, val nuevoPeso: Long, val error: String?, val nueva: Long = -1, val hdr: Boolean = false)

@OptIn(UnstableApi::class)
class Compresor private constructor(private val app: Application) {
    private val alcance = MainScope()
    private val resolver = app.contentResolver
    private var tarea: Job? = null

    var actual by mutableStateOf<Medio?>(null)
        private set
    var numero by mutableStateOf(0)
        private set
    var cuantos by mutableStateOf(0)
        private set
    var avance by mutableStateOf(0f)
        private set
    var cortando by mutableStateOf(false)
        private set
    var resultados by mutableStateOf<List<Comprimido>>(emptyList())
        private set

    private val hevc: Boolean by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c ->
            c.isEncoder && c.isHardwareAccelerated && MimeTypes.VIDEO_H265 in c.supportedTypes
        }
    }

    private fun tasa(m: Medio, c: Calidad): Long {
        val origen = if (m.duracion > 0) m.peso * 8000 / m.duracion else Long.MAX_VALUE
        val deseada = if (hevc) c.bits else c.bits * 8 / 5
        return min(deseada, origen * 6 / 10).coerceAtLeast(300_000)
    }

    /** Peso aproximado del resultado; incluye 160 kbps de audio. */
    fun estimar(m: Medio, c: Calidad): Long = min(m.peso, (tasa(m, c) + 160_000) * m.duracion / 8000)

    fun empezar(lista: List<Medio>, c: Calidad) {
        if (tarea?.isActive == true) return
        resultados = emptyList()
        cuantos = lista.size
        actual = lista.firstOrNull() ?: return
        cierre = null
        anotar("la compresión de videos")
        tarea = alcance.launch {
            try {
                lista.forEachIndexed { i, m ->
                    numero = i + 1
                    avance = 0f
                    actual = m
                    val r = try {
                        uno(m, c)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Comprimido(m, 0, e.message ?: "No se pudo comprimir")
                    }
                    if (r.error == null) app.getSharedPreferences("limpia", Application.MODE_PRIVATE).let { a ->
                        val pares = a.getStringSet("pares", null).orEmpty().toList().takeLast(200).toMutableSet()
                        if (!r.hdr) pares += "${m.id}:${m.firma}:${r.nueva}"
                        a.edit().putLong("comprimido_${m.id}", r.nuevoPeso).putStringSet("pares", pares).apply()
                    }
                    resultados = resultados + r
                }
            } finally {
                actual = null
                val bien = resultados.count { it.error == null }
                cierre = if (resultados.size < lista.size) null else if (bien == lista.size) "Listo: ${cuantos(bien, "video comprimido", "videos comprimidos")}"
                else "Terminé: $bien de ${lista.size} videos comprimidos"
                anotar(null)
            }
        }
        ServicioVideo.empezar(app)
    }

    /** Guarda solo el tramo elegido, con la misma nitidez del original. Un video HDR queda en color normal. */
    fun cortar(m: Medio, desde: Long, hasta: Long, alTerminar: (Uri?, String?) -> Unit) {
        if (tarea?.isActive == true) {
            alTerminar(null, "Espera a que termine el otro video")
            return
        }
        cortando = true
        avance = 0f
        cierre = null
        anotar("el recorte de un video")
        tarea = alcance.launch {
            var uri: Uri? = null
            var error: String? = null
            var listo = false
            val salida = temporal()
            try {
                val origen = m.peso * 8000 / m.duracion.coerceAtLeast(1)
                val libre = StatFs(app.cacheDir.path).availableBytes
                check(libre > m.peso * 2 * (hasta - desde) / m.duracion.coerceAtLeast(1) + 200_000_000) {
                    "No hay espacio libre suficiente"
                }
                exportar(m, salida, 0, origen.coerceIn(1_000_000, 80_000_000).toInt(), desde, hasta)
                uri = withContext(Dispatchers.IO) {
                    val (_, _, dur) = datos { it.setDataSource(salida.path) }
                    check(abs(dur - (hasta - desde)) <= 1500) { "El resultado quedó incompleto" }
                    FechaMp4.poner(salida, m.momento)
                    guardar(m, salida, "recortado", { uri = it }) { ensureActive() }
                }
                listo = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "No se pudo recortar"
            } finally {
                // Cancelado cuando ya se estaba guardando: tampoco se deja suelto en la galería.
                if (!listo) uri?.let { resolver.delete(it, null, null) }
                cortando = false
                salida.delete()
                cierre = if (listo) "Listo: tu video quedó recortado" else if (error != null) "No pude recortar el video" else null
                anotar(null)
            }
            alTerminar(if (listo) uri else null, error)
        }
        ServicioVideo.empezar(app)
    }

    // ---------- Varias fotos a la vez ----------

    var lote by mutableStateOf<Lote?>(null)
        private set
    var loteHecho by mutableStateOf<LoteHecho?>(null)

    /** [hacer] devuelve el id de la copia y su peso, o null si no valía la pena. Las que alcanzan a terminar se quedan. */
    fun porLote(tipo: Lote, fotos: List<Medio>, hacer: suspend (Medio) -> Pair<Long, Long>?) {
        if (tarea?.isActive == true) {
            Avisos.mostrar("Espera a que termine lo que se está haciendo")
            return
        }
        lote = tipo
        loteHecho = null
        numero = 1
        cuantos = fotos.size
        avance = 0f
        cierre = null
        anotar("las fotos que estaba preparando")
        tarea = alcance.launch {
            val copias = mutableListOf<Triple<Medio, Long, Long>>()
            var saltadas = 0
            var malas = 0
            try {
                fotos.forEachIndexed { i, m ->
                    numero = i + 1
                    try {
                        val r = withContext(Dispatchers.Default) { hacer(m) }
                        if (r == null) saltadas++ else copias += Triple(m, r.first, r.second)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        malas++
                    } catch (e: OutOfMemoryError) {
                        malas++
                    }
                    avance = (i + 1f) / fotos.size
                }
                cierre = "Listo: ${copias.size} ${tipo.listo}"
            } finally {
                if (copias.isNotEmpty() || saltadas + malas > 0) loteHecho = LoteHecho(tipo, fotos.size, copias, saltadas, malas)
                lote = null
                anotar(null)
            }
        }
        ServicioVideo.empezar(app)
    }

    // ---------- Fotos a video ----------

    var creando by mutableStateOf(false)
        private set

    /** El último video hecho con fotos, hasta que la pantalla lo muestre. */
    var creado by mutableStateOf<Uri?>(null)
    var avisoCreado by mutableStateOf<String?>(null)

    /** Cuántas fotos llegó a tener abiertas a la vez el último video. */
    var fotosAbiertas = 0
        private set

    /** [musica] es una copia dentro de la app; suena desde [desdeMs]. */
    fun crearVideo(m: Montaje, fotos: List<Uri>, titulo: String, musica: File?, desdeMs: Long) {
        if (tarea?.isActive == true) {
            avisoCreado = "Espera a que termine el otro video"
            return
        }
        creando = true
        creado = null
        avisoCreado = null
        avance = 0f
        cierre = null
        anotar("el video con tus fotos")
        tarea = alcance.launch {
            val salida = temporal()
            val base = File(app.cacheDir, "base_video.png")
            var uri: Uri? = null
            var listo = false
            try {
                withContext(Dispatchers.IO) {
                    check(StatFs(app.cacheDir.path).availableBytes > BITS_FOTOS / 8 * (m.totalUs / 1_000_000) * 2 + 200_000_000) {
                        "No hay espacio libre suficiente"
                    }
                    // La imagen vacía sobre la que se dibuja todo.
                    val b = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
                    base.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                val dibujo = DibujarFotos(app, m, fotos, titulo)
                transformar(
                    componer(m, dibujo, base, musica, desdeMs), salida, MimeTypes.VIDEO_H264, BITS_FOTOS,
                    { dibujo.fallo ?: if (musica != null) "No pude crear el video. Prueba con otra canción" else "No pude crear el video" },
                ) { dibujo.avance }
                fotosAbiertas = dibujo.abiertas
                withContext(Dispatchers.IO) {
                    revisar(salida, m, musica != null)
                    val hoy = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm"))
                    uri = guardar(salida, "Video $hoy", "Movies/Iris/", System.currentTimeMillis(), { uri = it }) { ensureActive() }
                }
                creado = uri
                listo = true
            } catch (e: CancellationException) {
                avisoCreado = "Cancelado. No quedó ningún archivo"
                throw e
            } catch (e: Exception) {
                avisoCreado = e.message ?: "No pude crear el video"
            } catch (e: OutOfMemoryError) {
                avisoCreado = "No alcanzó la memoria. Cierra otras apps e intenta de nuevo"
            } finally {
                // Cancelado justo al terminar de copiar: tampoco se deja.
                if (!listo) uri?.let { resolver.delete(it, null, null) }
                creando = false
                salida.delete()
                base.delete()
                cierre = if (listo) "Listo: tu video quedó guardado" else if (avisoCreado?.startsWith("Cancelado") == true) null else "No pude crear el video"
                anotar(null)
            }
        }
        ServicioVideo.empezar(app)
    }

    private fun componer(m: Montaje, dibujo: DibujarFotos, base: File, musica: File?, desdeMs: Long): Composition {
        val imagen = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(base)).setMimeType(MimeTypes.IMAGE_PNG).setImageDurationMs(m.totalUs / 1000).build(),
        ).setDurationUs(m.totalUs).setFrameRate(30).setEffects(Effects(emptyList(), listOf(dibujo))).build()
        val pistas = mutableListOf(EditedMediaItemSequence.withVideoFrom(listOf(imagen)))
        if (musica != null) {
            val tramo = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(desdeMs).build()
            val sonido = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(musica)).setClippingConfiguration(tramo).build())
                // Algunas canciones traen la carátula como si fuera un video.
                .setRemoveVideo(true).setEffects(Effects(listOf(BajarVolumen(m.totalUs)), emptyList())).build()
            // En bucle se repite si hace falta, y siempre termina con las fotos.
            pistas += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItem(sonido).setIsLooping(true).build()
        }
        return Composition.Builder(pistas).build()
    }

    private fun revisar(salida: File, m: Montaje, conMusica: Boolean) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(salida.path)
            fun hay(k: Int) = r.extractMetadata(k) == "yes"
            check(hay(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)) { "El video quedó sin imagen" }
            check(!conMusica || hay(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)) { "El video quedó sin sonido. Prueba con otra canción" }
            val dura = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            check(abs(dura - m.totalUs / 1000) <= 500) { "El video quedó incompleto" }
        } finally {
            r.release()
        }
    }

    fun cancelar() {
        tarea?.cancel()
    }

    fun limpiarResultados() {
        resultados = emptyList()
    }

    val trabajando: Boolean get() = tarea?.isActive == true

    /** Uno por trabajo: si no, el que termina le borraría el archivo al que acaba de empezar. */
    private fun temporal() = File(app.cacheDir, "comprimiendo_${java.util.UUID.randomUUID()}.mp4")

    private val ajustes = app.getSharedPreferences("limpia", Application.MODE_PRIVATE)

    /** Cómo terminó lo último, para avisar si la app no está a la vista. */
    @Volatile var cierre: String? = null
        private set

    /** Deja anotado qué se está haciendo: si Android cierra la app a la mitad, al volver se puede decir. */
    private fun anotar(que: String?) = ajustes.edit().putString("en_proceso", que).apply()

    /** Lo que quedó interrumpido la vez pasada, una sola vez. */
    fun interrumpido(): String? {
        if (trabajando) return null
        val q = ajustes.getString("en_proceso", null) ?: return null
        anotar(null)
        app.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("comprimiendo") }.forEach { it.delete() }
        return q
    }

    private fun datos(poner: (MediaMetadataRetriever) -> Unit): Triple<Int, Int, Long> {
        val r = MediaMetadataRetriever()
        try {
            poner(r)
            fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
            val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            val girado = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
            val dur = n(MediaMetadataRetriever.METADATA_KEY_DURATION)
            return if (girado) Triple(h, w, dur) else Triple(w, h, dur)
        } finally {
            r.release()
        }
    }

    fun esHdr(m: Medio): Boolean {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(app, m.uri)
            val t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toIntOrNull()
            t == MediaFormat.COLOR_TRANSFER_ST2084 || t == MediaFormat.COLOR_TRANSFER_HLG
        } catch (e: Exception) {
            false
        } finally {
            r.release()
        }
    }

    private suspend fun uno(m: Medio, c: Calidad): Comprimido {
        val salida = temporal()
        var copia: Uri? = null
        var listo = false
        try {
            val r = uno(m, c, salida) { copia = it }
            listo = true
            return r
        } finally {
            if (!listo) copia?.let { resolver.delete(it, null, null) }
            salida.delete()
        }
    }

    private fun conSonido(poner: (MediaMetadataRetriever) -> Unit): Boolean {
        val r = MediaMetadataRetriever()
        return try {
            poner(r)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        } finally {
            r.release()
        }
    }

    private suspend fun uno(m: Medio, c: Calidad, salida: File, creada: (Uri) -> Unit): Comprimido {
        val (w, h, dur) = withContext(Dispatchers.IO) {
            datos { it.setDataSource(app, m.uri) }
        }
        check(w > 0 && h > 0 && dur > 0) { "No pude leer el video" }
        val libre = StatFs(app.cacheDir.path).availableBytes
        check(libre > estimar(m, c) * 2 + 200_000_000) { "No hay espacio libre suficiente" }

        // El límite es sobre el lado corto, para que un video vertical no quede diminuto.
        val corto = min(w, h)
        val alto = if (corto > c.lado) (h.toLong() * c.lado / corto).toInt() / 2 * 2 else 0
        exportar(m, salida, alto, tasa(m, c).toInt())

        return withContext(Dispatchers.IO) {
            val peso = salida.length()
            val (nw, nh, nuevaDur) = datos { it.setDataSource(salida.path) }
            check(abs(nuevaDur - dur) <= maxOf(1500L, dur / 50)) { "El resultado quedó incompleto" }
            check(nw > 0 && nh > 0 && (nw > nh) == (w > h)) { "El resultado quedó mal orientado" }
            check(!conSonido { it.setDataSource(app, m.uri) } || conSonido { it.setDataSource(salida.path) }) { "La copia quedó sin sonido" }
            check(peso < m.peso * 9 / 10) { "Ya estaba bien comprimido" }
            FechaMp4.poner(salida, m.momento)
            val uri = guardar(m, salida, "${c.lado}p", creada) { ensureActive() }
            Comprimido(m, peso, null, ContentUris.parseId(uri), esHdr(m))
        }
    }

    private suspend fun exportar(
        m: Medio, salida: File, alto: Int, bits: Int, desde: Long = 0, hasta: Long = 0,
    ) = withContext(Dispatchers.Main) {
        val efectos = if (alto > 0) listOf(Presentation.createForHeight(alto)) else emptyList()
        val fuente = MediaItem.Builder().setUri(conUbicacion(app, m.uri)).apply {
            if (hasta > 0) setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(desde).setEndPositionMs(hasta).build(),
            )
        }.build()
        val item = EditedMediaItem.Builder(fuente)
            .setEffects(Effects(emptyList(), efectos))
            .build()
        // Si no trae sonido no se pide: Media3 le inventaría una pista en silencio.
        val suena = withContext(Dispatchers.IO) { conSonido { it.setDataSource(app, m.uri) } }
        val pista = if (suena) EditedMediaItemSequence.withAudioAndVideoFrom(listOf(item)) else EditedMediaItemSequence.withVideoFrom(listOf(item))
        val composicion = Composition.Builder(pista)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        transformar(composicion, salida, if (hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264, bits, { "Este video no se pudo convertir" }) { t ->
            val p = ProgressHolder()
            if (t.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) p.progress / 100f else null
        }
    }

    private suspend fun transformar(
        composicion: Composition, salida: File, tipo: String, bits: Int, fallo: () -> String, mirar: (Transformer) -> Float?,
    ) = withContext(Dispatchers.Main) {
        var transformador: Transformer? = null
        val inicio = System.nanoTime()
        val vigia = launch {
            while (true) {
                delay(250)
                transformador?.let(mirar)?.let { avance = it }
            }
        }
        try {
            suspendCancellableCoroutine { espera ->
                val t = Transformer.Builder(app)
                    .setVideoMimeType(tipo)
                    .setEncoderFactory(
                        DefaultEncoderFactory.Builder(app)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder().setBitrate(bits).build(),
                            )
                            .build(),
                    )
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            android.util.Log.i("Iris", "video hecho con ${exportResult.videoEncoderName} en ${(System.nanoTime() - inicio) / 1_000_000} ms")
                            if (espera.isActive) espera.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (espera.isActive) {
                                espera.resumeWithException(
                                    IllegalStateException(fallo(), exportException),
                                )
                            }
                        }
                    })
                    .build()
                transformador = t
                t.start(composicion, salida.path)
            }
        } finally {
            vigia.cancel()
            // Tras terminar bien no hace nada; si se canceló, detiene la conversión.
            transformador?.cancel()
        }
    }

    private fun guardar(m: Medio, archivo: File, marca: String, creada: (Uri) -> Unit, seguir: () -> Unit): Uri = guardar(
        archivo, "${m.nombre.substringBeforeLast('.')}_$marca",
        m.carpeta.takeIf { p -> listOf("DCIM/", "Movies/", "Pictures/").any { p.startsWith(it) } } ?: "Movies/Iris/", m.momento, creada, seguir,
    )

    private fun guardar(archivo: File, nombre: String, carpeta: String, momento: Long, creada: (Uri) -> Unit, seguir: () -> Unit): Uri {
        val base = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$nombre.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta)
            put(MediaStore.MediaColumns.DATE_TAKEN, momento)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(base, valores)) { "No pude guardar el resultado" }
        creada(uri)
        try {
            val antes = java.security.MessageDigest.getInstance("SHA-256")
            checkNotNull(resolver.openFileDescriptor(uri, "w")) { "No pude guardar el resultado" }.use { fd ->
                java.io.FileOutputStream(fd.fileDescriptor).let { s -> copiar(archivo.inputStream(), seguir) { b, n ->
                    antes.update(b, 0, n)
                    s.write(b, 0, n)
                } }
                // De la memoria al disco: un apagón justo ahora no debe dejar un video a medias.
                fd.fileDescriptor.sync()
            }
            val despues = java.security.MessageDigest.getInstance("SHA-256")
            copiar(checkNotNull(resolver.openInputStream(uri)) { "No pude guardar el resultado" }, seguir) { b, n -> despues.update(b, 0, n) }
            check(antes.digest().contentEquals(despues.digest())) { "El video no quedó bien guardado. Intenta de nuevo" }
            val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(resolver.update(uri, listo, null, null) == 1) { "No pude guardar el resultado" }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private inline fun copiar(de: java.io.InputStream, seguir: () -> Unit, usar: (ByteArray, Int) -> Unit) = de.use { e ->
        val b = ByteArray(1 shl 18)
        while (true) {
            seguir()
            val n = e.read(b)
            if (n < 0) break
            usar(b, n)
        }
    }

    companion object {
        private const val BITS_FOTOS = 8_000_000

        @Volatile private var unico: Compresor? = null

        /** Uno solo para toda la app: así un video sigue aunque se cierre la pantalla. */
        fun de(app: Application): Compresor = unico ?: synchronized(this) { unico ?: Compresor(app).also { unico = it } }
    }
}
