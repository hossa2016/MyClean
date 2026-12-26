package com.hossa.limpiafotos

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

// ---------- Compartir sin ubicación ----------

object SinUbicacion {
    private val lugares = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF, ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
    )

    private fun enFoto(e: ExifInterface): Boolean =
        e.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null ||
            e.getAttribute(ExifInterface.TAG_XMP)?.contains("GPSL", true) == true

    private fun enVideo(poner: (MediaMetadataRetriever) -> Unit): Boolean {
        val r = MediaMetadataRetriever()
        return try {
            poner(r)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) != null
        } finally {
            r.release()
        }
    }

    fun tiene(c: Context, m: Medio): Boolean = try {
        val u = conUbicacion(c, m.uri)
        if (m.esVideo) enVideo { it.setDataSource(c, u) }
        else c.contentResolver.openInputStream(u)?.use { enFoto(ExifInterface(it)) } == true
    } catch (e: Exception) {
        false
    }

    /** Hace una copia aparte y no la entrega hasta comprobar que ya no dice dónde se tomó. */
    fun copia(c: Context, m: Medio): File {
        val dir = File(c.cacheDir, "compartir/${UUID.randomUUID()}").apply { mkdirs() }
        var f = File(dir, m.nombre.substringAfterLast('/').ifEmpty { if (m.esVideo) "video.mp4" else "foto.jpg" })
        try {
            checkNotNull(c.contentResolver.openInputStream(m.uri)) { "No pude abrir ${m.nombre}" }
                .use { e -> f.outputStream().use { e.copyTo(it, 1 shl 18) } }
            if (m.esVideo) {
                UbicacionMp4.quitar(f)
                check(!enVideo { it.setDataSource(f.path) }) { "No pude quitarle la ubicación a este video" }
                return f
            }
            if (!enFoto(ExifInterface(f))) return f
            try {
                val e = ExifInterface(f)
                lugares.forEach { e.setAttribute(it, null) }
                if (e.getAttribute(ExifInterface.TAG_XMP)?.contains("GPSL", true) == true) e.setAttribute(ExifInterface.TAG_XMP, null)
                e.saveAttributes()
            } catch (x: Exception) {
                // Algunos formatos no se dejan cambiar; abajo se vuelve a crear.
            }
            if (enFoto(ExifInterface(f))) {
                f.delete()
                f = File(dir, m.nombre.substringBeforeLast('.') + ".jpg")
                val b = Taller.abrir(c, m.uri, 16_000_000)
                f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            }
            check(!enFoto(ExifInterface(f))) { "No pude quitarle la ubicación a esta foto" }
            return f
        } catch (x: Throwable) {
            dir.deleteRecursively()
            throw x
        }
    }
}

fun compartirMedios(c: Context, uris: List<Uri>, medios: List<Medio>) {
    val tipo = if (medios.all { it.esVideo }) "video/*" else if (medios.none { it.esVideo }) "image/*" else "*/*"
    if (uris.size == 1) {
        compartir(c, uris.first(), tipo)
        return
    }
    val envio = Intent(Intent.ACTION_SEND_MULTIPLE).setType(tipo)
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    envio.clipData = ClipData.newRawUri("", uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    abrir(c, Intent.createChooser(envio, null), "No pude compartirlo")
}

/** Comparte; si alguna dice dónde se tomó, primero pregunta. */
@Composable
fun Compartir(modelo: Modelo, medios: List<Medio>, preguntar: Boolean = true, cerrar: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    var conLugar by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(!preguntar) }

    fun propia(m: Medio): Uri =
        if (m.uri.scheme != "file") m.uri else FileProvider.getUriForFile(
            c, "${c.packageName}.compartir",
            File(File(c.cacheDir, "compartir/${UUID.randomUUID()}").apply { mkdirs() }, m.nombre)
                .also { File(m.uri.path!!).copyTo(it) },
        )

    fun limpia() {
        ocupado = true
        alcance.launch {
            try {
                val uris = withContext(Dispatchers.IO) {
                    File(c.cacheDir, "compartir").listFiles().orEmpty()
                        .filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }.forEach { it.deleteRecursively() }
                    medios.map { FileProvider.getUriForFile(c, "${c.packageName}.compartir", SinUbicacion.copia(c, it)) }
                }
                compartirMedios(c, uris, medios)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                modelo.mensaje = e.message ?: "No pude preparar la copia"
            }
            cerrar()
        }
    }
    LaunchedEffect(Unit) {
        if (!preguntar) limpia()
        else if (withContext(Dispatchers.IO) { medios.any { SinUbicacion.tiene(c, it) } }) conLugar = true
        else {
            compartirMedios(c, withContext(Dispatchers.IO) { medios.map { propia(it) } }, medios)
            cerrar()
        }
    }
    if (conLugar && !ocupado) AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Lleva la ubicación") },
        text = { Text("Quien la reciba podría ver dónde se tomó. ¿Se la quito a la copia que vas a enviar?") },
        confirmButton = { TextButton(onClick = { limpia() }) { Text("Quitar y compartir") } },
        dismissButton = {
            TextButton(onClick = {
                alcance.launch {
                    compartirMedios(c, withContext(Dispatchers.IO) { medios.map { propia(it) } }, medios)
                    cerrar()
                }
            }) { Text("Compartir igual") }
        },
    )
}

// ---------- Recibir de otras apps ----------

object Recibidos {
    private fun carpeta(c: Context) = File(c.cacheDir, "recibidas")

    fun limpiar(c: Context) = carpeta(c).deleteRecursively()

    /**
     * Si lo compartido ya está en la galería se usa ese mismo; si no, una copia temporal.
     * Solo acepta contenido entregado por otra app, nunca rutas de archivos.
     */
    fun abrir(c: Context, uris: List<Uri>, galeria: List<Medio>): List<Medio> {
        limpiar(c)
        val r = c.contentResolver
        return uris.filter { it.scheme == "content" && it.authority?.startsWith(c.packageName) != true }.take(50).mapIndexedNotNull { i, u ->
            try {
                if (u.authority == "media") u.lastPathSegment?.toLongOrNull()
                    ?.let { id -> galeria.firstOrNull { it.id == id } }?.let { return@mapIndexedNotNull it }
                var nombre = "recibida ${i + 1}"
                var peso = 0L
                r.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q ->
                    if (q.moveToFirst()) {
                        q.getString(0)?.let { nombre = it.substringAfterLast('/') }
                        peso = q.getLong(1)
                    }
                }
                val tipo = r.getType(u).orEmpty()
                val esVideo = tipo.startsWith("video/")
                val dir = carpeta(c).apply { mkdirs() }
                check(dir.usableSpace > peso * 2 + 100_000_000) { "No hay espacio" }
                val f = File(dir, "${UUID.randomUUID()}.${if (esVideo) "mp4" else "img"}")
                checkNotNull(r.openInputStream(u)).use { e -> f.outputStream().use { e.copyTo(it, 1 shl 18) } }
                val m = Medio(
                    -1L - i, Uri.fromFile(f), nombre, f.length(), FechaNombre.leer(nombre) ?: System.currentTimeMillis(),
                    f.lastModified() / 1000, 0, if (esVideo) "Movies/Iris/" else "Pictures/Iris/",
                    if (esVideo) duracion(f) else 0, false, esVideo,
                )
                // La galería de Xiaomi entrega las suyas con otra dirección: se reconocen por ser idénticas.
                galeria.firstOrNull { g ->
                    g.peso == m.peso && g.nombre == m.nombre && Biblioteca.muestra(r, g).let { it != null && it == Biblioteca.muestra(r, m) }
                }?.also { f.delete() } ?: m
            } catch (e: Exception) {
                null
            }
        }
    }

    private fun duracion(f: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } finally {
            r.release()
        }
    }
}

@Composable
fun Recibido(modelo: Modelo, esconder: (List<Medio>) -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val medios = modelo.recibidos
    var codigo by remember(medios) { mutableStateOf<Codigo?>(null) }
    var compartiendo by remember { mutableStateOf(false) }
    if (medios == null) {
        Marco("Compartido", modelo::atras) { Vacio(it, "Abriendo…") }
        return
    }
    val fotos = medios.none { it.esVideo }
    Marco("¿Qué quieres hacer?", modelo::atras) { relleno ->
        if (medios.isEmpty()) {
            Vacio(relleno, "No pude abrir lo que compartiste")
            return@Marco
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(relleno.soloArriba()), contentPadding = relleno.alFondo(16.dp, 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(medios, key = { it.id }) {
                        Foto(it, 384, Modifier.size(150.dp).clip(RoundedCornerShape(20.dp)), ContentScale.Crop)
                    }
                }
            }
            codigo?.let { x -> item { TarjetaCodigo(x, modelo, "Cerrar") { codigo = null } } }
            item {
                Column(Modifier.fillMaxWidth().cristal()) {
                    val uno = medios.singleOrNull()
                    if (uno != null && fotos) {
                        Fila(Iconos.lapiz, Tonos.fotos, "Editar", "Mejorar, filtros, texto y más", { modelo.editando = uno })
                        Fila(Iconos.qr, Tonos.apps, "Leer código QR", "Muestra a dónde lleva antes de abrirlo", {
                            alcance.launch {
                                val t = try {
                                    withContext(Dispatchers.Default) { leerCodigo(Taller.abrir(c, uno.uri, 3_000_000)) }
                                } catch (e: Exception) {
                                    null
                                }
                                if (t == null) modelo.mensaje = "No encontré un código en esa foto" else codigo = Codigos.entender(t)
                            }
                        })
                    }
                    if (uno != null && !fotos) Fila(
                        Iconos.tijeras, Tonos.fotos, "Recortar video", "Quita partes o saca una foto", { modelo.cortandoVideo = uno },
                    )
                    if (fotos) Fila(Iconos.documento, Tonos.videos, "Convertir en PDF", "Una página por foto", {
                        modelo.paraPdf = medios
                        modelo.visitar(Pantalla.Pdf, Pantalla.Recibido)
                    })
                    if (fotos && medios.size in 2..6) Fila(Iconos.rejilla, Tonos.apps, "Collage", "Une las ${medios.size} fotos", {
                        modelo.paraCollage = medios
                        modelo.visitar(Pantalla.Collage, Pantalla.Recibido)
                    })
                    Fila(Iconos.candado, Tonos.fotos, "Esconder", "A la carpeta privada, cifrado", { esconder(medios) })
                    Fila(
                        Iconos.enviar, Tonos.videos, "Compartir sin ubicación", "No dice dónde se tomó",
                        { compartiendo = true }, ultima = true,
                    )
                }
            }
        }
    }
    modelo.trabajoCofre?.let { Trabajando(it) }
    if (compartiendo) Compartir(modelo, medios, preguntar = false) { compartiendo = false }
}
