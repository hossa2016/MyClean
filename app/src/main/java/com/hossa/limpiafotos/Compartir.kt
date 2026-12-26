package com.hossa.limpiafotos

import kotlinx.coroutines.isActive
import java.io.FileInputStream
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

    /** null = no se pudo saber. Nunca se responde «no» solo porque algo falló. */
    fun tiene(c: Context, m: Medio): Boolean? {
        // Sin este permiso Android le esconde la ubicación a Iris, pero quizá no a quien la recibe.
        if (m.uri.authority == "media" && !puedeVerLugar(c)) return null
        return try {
            val u = conUbicacion(c, m.uri)
            if (m.esVideo) enVideo { it.setDataSource(c, u) } ||
                checkNotNull(c.contentResolver.openFileDescriptor(u, "r")).use { fd ->
                    FileInputStream(fd.fileDescriptor).use { UbicacionMp4.buscar(it.channel).algo }
                }
            else checkNotNull(c.contentResolver.openInputStream(u)).use { enFoto(ExifInterface(it)) } ||
                checkNotNull(c.contentResolver.openInputStream(u)).use { VideoPegado.diceLugar(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun limpia(f: File) = !enFoto(ExifInterface(f)) && f.inputStream().use { !VideoPegado.diceLugar(it) }

    /** Hace una copia aparte y no la entrega hasta comprobar que ya no dice dónde se tomó. */
    fun copia(c: Context, m: Medio, seguir: () -> Boolean = { true }): File {
        val dir = File(c.cacheDir, "compartir/${UUID.randomUUID()}").apply { mkdirs() }
        var f = File(dir, m.nombre.substringAfterLast('/').ifEmpty { if (m.esVideo) "video.mp4" else "foto.jpg" })
        try {
            check(dir.usableSpace > m.peso + 200_000_000) { "No hay espacio para preparar la copia" }
            copiar(checkNotNull(c.contentResolver.openInputStream(m.uri)) { "No pude abrir ${m.nombre}" }, f, seguir)
            if (m.esVideo) {
                val h = UbicacionMp4.quitar(f)
                check(h.pistas == 0) { "Este video lleva grabado el recorrido y no puedo quitárselo" }
                check(!enVideo { it.setDataSource(f.path) }) { "No pude quitarle la ubicación a este video" }
                return f
            }
            if (limpia(f)) return f
            try {
                val e = ExifInterface(f)
                lugares.forEach { e.setAttribute(it, null) }
                if (e.getAttribute(ExifInterface.TAG_XMP)?.contains("GPSL", true) == true) e.setAttribute(ExifInterface.TAG_XMP, null)
                e.saveAttributes()
            } catch (x: Exception) {
                // Algunos formatos no se dejan cambiar; abajo se vuelve a crear.
            }
            if (!limpia(f)) {
                // Se rehace la imagen: una foto en movimiento queda quieta, pero sin el lugar.
                f.delete()
                f = File(dir, m.nombre.substringBeforeLast('.') + ".jpg")
                val b = Taller.abrir(c, m.uri, 16_000_000)
                f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            }
            check(limpia(f)) { "No pude quitarle la ubicación a esta foto" }
            return f
        } catch (x: Throwable) {
            dir.deleteRecursively()
            throw x
        }
    }

    /** Lo ya entregado hace más de una hora; antes podría estarlo leyendo la otra app. */
    fun limpiarViejas(c: Context) = File(c.cacheDir, "compartir").listFiles().orEmpty()
        .filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }.forEach { it.deleteRecursively() }
}

fun puedeVerLugar(c: Context) = c.checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION) ==
    android.content.pm.PackageManager.PERMISSION_GRANTED

/** Copia vigilando el espacio y que nadie la haya cancelado; si no termina, no deja restos. */
private fun copiar(entrada: java.io.InputStream, f: File, seguir: () -> Boolean) {
    try {
        entrada.use { e ->
            f.outputStream().use { s ->
                val b = ByteArray(1 shl 18)
                var vueltas = 0
                while (true) {
                    if (!seguir()) throw CancellationException()
                    if (vueltas++ % 64 == 0) check(f.parentFile!!.usableSpace > 100_000_000) { "No hay espacio suficiente" }
                    val n = e.read(b)
                    if (n < 0) break
                    s.write(b, 0, n)
                }
            }
        }
    } catch (x: Throwable) {
        f.delete()
        throw x
    }
}

/** Para compartir algo que Iris acaba de crear. */
fun recienCreado(uri: Uri, nombre: String, esVideo: Boolean) =
    Medio(-1, uri, nombre, 0, 0, 0, 0, "", 0, false, esVideo)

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

/** Comparte; si alguna dice dónde se tomó, o no se puede saber, primero pregunta. */
@Composable
fun Compartir(medios: List<Medio>, avisar: (String) -> Unit, preguntar: Boolean = true, cerrar: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    // null = mirando; true = lleva ubicación; false = no se supo
    var duda by remember { mutableStateOf<Boolean?>(null) }
    var hecho by remember { mutableStateOf(0) }
    var ocupado by remember { mutableStateOf(!preguntar) }

    fun propia(m: Medio): Uri =
        if (m.uri.scheme != "file") m.uri else FileProvider.getUriForFile(
            c, "${c.packageName}.compartir",
            File(File(c.cacheDir, "compartir/${UUID.randomUUID()}").apply { mkdirs() }, m.nombre)
                .also { File(m.uri.path!!).copyTo(it) },
        )

    fun enviar(preparar: (Medio, () -> Boolean) -> Uri) {
        ocupado = true
        alcance.launch {
            try {
                val uris = withContext(Dispatchers.IO) {
                    SinUbicacion.limpiarViejas(c)
                    medios.mapIndexed { i, m ->
                        hecho = i + 1
                        preparar(m) { isActive }
                    }
                }
                compartirMedios(c, uris, medios)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                avisar(e.message ?: "No pude preparar la copia")
            }
            cerrar()
        }
    }
    val limpia = { enviar { m, seguir -> FileProvider.getUriForFile(c, "${c.packageName}.compartir", SinUbicacion.copia(c, m, seguir)) } }
    LaunchedEffect(Unit) {
        if (!preguntar) {
            limpia()
            return@LaunchedEffect
        }
        val r = withContext(Dispatchers.IO) { medios.map { SinUbicacion.tiene(c, it) } }
        if (r.all { it == false }) enviar { m, _ -> propia(m) } else duda = r.any { it == true }
    }
    if (ocupado) AlertDialog(
        onDismissRequest = {},
        title = { Text("Preparando la copia") },
        text = { Text(if (medios.size > 1) "$hecho de ${medios.size}…" else "Un video grande puede tardar un poco.") },
        confirmButton = { TextButton(onClick = cerrar) { Text("Cancelar") } },
    )
    else duda?.let { lleva ->
        AlertDialog(
            onDismissRequest = cerrar,
            title = { Text(if (lleva) "Lleva la ubicación" else "Quizá lleve la ubicación") },
            text = {
                Text(
                    (if (lleva) "Quien la reciba podría ver dónde se tomó." else "No pude comprobar si dice dónde se tomó.") +
                        " ¿Se la quito a la copia que vas a enviar?",
                )
            },
            confirmButton = { Button(onClick = { limpia() }) { Text("Quitar y compartir") } },
            dismissButton = { TextButton(onClick = { enviar { m, _ -> propia(m) } }) { Text("Compartir igual") } },
        )
    }
}

// ---------- Recibir de otras apps ----------

object Recibidos {
    private fun carpeta(c: Context) = File(c.cacheDir, "recibidas")

    fun limpiar(c: Context) = carpeta(c).deleteRecursively()

    /**
     * Si lo compartido ya está en la galería se usa ese mismo; si no, una copia temporal.
     * Solo acepta contenido entregado por otra app, nunca rutas de archivos.
     */
    fun abrir(c: Context, uris: List<Uri>, galeria: List<Medio>, seguir: () -> Boolean = { true }): List<Medio> {
        limpiar(c)
        val r = c.contentResolver
        val usadas = HashSet<Long>()
        // Dos fotos idénticas en carpetas distintas son dos: cada una se reconoce una sola vez.
        fun Medio.libre() = takeIf { usadas.add(it.id) }
        return uris.filter { it.scheme == "content" && it.authority?.startsWith(c.packageName) != true }.take(50).mapIndexedNotNull { i, u ->
            try {
                if (u.authority == "media") u.lastPathSegment?.toLongOrNull()
                    ?.let { id -> galeria.firstOrNull { it.id == id } }?.let { return@mapIndexedNotNull it.libre() }
                var nombre = "recibida ${i + 1}"
                var peso = 0L
                r.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q ->
                    if (q.moveToFirst()) {
                        q.getString(0)?.let { nombre = it.substringAfterLast('/') }
                        peso = q.getLong(1)
                    }
                }
                val esVideo = r.getType(u).orEmpty().startsWith("video/")
                var m = Medio(
                    -1L - i, u, nombre, peso, FechaNombre.leer(nombre) ?: System.currentTimeMillis(), 0, 0,
                    if (esVideo) "Movies/Iris/" else "Pictures/Iris/", 0, false, esVideo,
                )
                // La galería de Xiaomi entrega las suyas con otra dirección: se reconocen por ser idénticas,
                // y se mira antes de copiar para no duplicar un video enorme.
                val parecidas = galeria.filter { it.peso == peso && it.nombre == nombre && it.id !in usadas }
                if (peso > 0 && parecidas.isNotEmpty()) {
                    val x = Biblioteca.muestra(r, m)
                    if (x != null) parecidas.firstOrNull { Biblioteca.muestra(r, it) == x }?.let { return@mapIndexedNotNull it.libre() }
                }
                val dir = carpeta(c).apply { mkdirs() }
                check(dir.usableSpace > peso + 200_000_000) { "No hay espacio" }
                val f = File(dir, "${UUID.randomUUID()}.${if (esVideo) "mp4" else "img"}")
                copiar(checkNotNull(r.openInputStream(u)), f, seguir)
                m = m.copy(
                    uri = Uri.fromFile(f), peso = f.length(), modificado = f.lastModified() / 1000,
                    duracion = if (esVideo) duracion(f) else 0,
                )
                galeria.filter { it.peso == m.peso && it.nombre == nombre && it.id !in usadas }
                    .firstOrNull { g -> Biblioteca.muestra(r, g).let { it != null && it == Biblioteca.muestra(r, m) } }
                    ?.let { g ->
                        f.delete()
                        g.libre()
                    } ?: m
            } catch (e: CancellationException) {
                throw e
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
    if (compartiendo) Compartir(medios, { modelo.mensaje = it }, preguntar = false) { compartiendo = false }
}
