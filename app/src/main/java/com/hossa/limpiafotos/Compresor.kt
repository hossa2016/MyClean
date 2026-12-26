package com.hossa.limpiafotos

import android.media.MediaFormat
import android.content.ContentUris
import android.app.Application
import android.content.ContentValues
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
                temporal().delete()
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
        tarea = alcance.launch {
            var uri: Uri? = null
            var error: String? = null
            try {
                val salida = temporal()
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
                    guardar(m, salida, "recortado")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "No se pudo recortar"
            } finally {
                cortando = false
                temporal().delete()
            }
            alTerminar(uri, error)
        }
        ServicioVideo.empezar(app)
    }

    fun cancelar() {
        tarea?.cancel()
    }

    fun limpiarResultados() {
        resultados = emptyList()
    }

    val trabajando: Boolean get() = tarea?.isActive == true

    private fun temporal() = File(app.cacheDir, "comprimiendo.mp4")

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
        val (w, h, dur) = withContext(Dispatchers.IO) {
            salida.delete()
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
            check(peso < m.peso * 9 / 10) { "Ya estaba bien comprimido" }
            FechaMp4.poner(salida, m.momento)
            val uri = guardar(m, salida, "${c.lado}p")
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
        val composicion = Composition.Builder(EditedMediaItemSequence(item))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        var transformador: Transformer? = null
        val vigia = launch {
            val p = ProgressHolder()
            while (true) {
                delay(250)
                if (transformador?.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) avance = p.progress / 100f
            }
        }
        try {
            suspendCancellableCoroutine { espera ->
                val t = Transformer.Builder(app)
                    .setVideoMimeType(if (hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
                    .setEncoderFactory(
                        DefaultEncoderFactory.Builder(app)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder().setBitrate(bits).build(),
                            )
                            .build(),
                    )
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (espera.isActive) espera.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (espera.isActive) {
                                espera.resumeWithException(
                                    IllegalStateException("Este video no se pudo convertir", exportException),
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

    private fun guardar(m: Medio, archivo: File, marca: String): Uri {
        val base = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val carpeta = m.carpeta.takeIf { p -> listOf("DCIM/", "Movies/", "Pictures/").any { p.startsWith(it) } }
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${m.nombre.substringBeforeLast('.')}_$marca.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta ?: "Movies/Iris/")
            put(MediaStore.MediaColumns.DATE_TAKEN, m.momento)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(base, valores)) { "No pude guardar el resultado" }
        try {
            checkNotNull(resolver.openOutputStream(uri)) { "No pude guardar el resultado" }
                .use { s -> archivo.inputStream().use { it.copyTo(s, 1 shl 18) } }
            val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(resolver.update(uri, listo, null, null) == 1) { "No pude guardar el resultado" }
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    companion object {
        @Volatile private var unico: Compresor? = null

        /** Uno solo para toda la app: así un video sigue aunque se cierre la pantalla. */
        fun de(app: Application): Compresor = unico ?: synchronized(this) { unico ?: Compresor(app).also { unico = it } }
    }
}
