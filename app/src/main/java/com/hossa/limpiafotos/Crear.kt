package com.hossa.limpiafotos

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private fun ahora() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm"))

fun compartir(c: Context, uri: Uri, tipo: String) {
    val envio = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    envio.clipData = ClipData.newRawUri("", uri)
    abrir(c, Intent.createChooser(envio, null), "No pude compartirlo")
}

// ---------- Elegir varias ----------

/** Lista para marcar varias en orden: el número indica en qué lugar quedará cada una. */
@Composable
fun ElegirVarias(
    titulo: String, ayuda: String, medios: List<Medio>, minimo: Int, maximo: Int, boton: String,
    inicial: List<Medio>, volver: () -> Unit, listo: (List<Medio>) -> Unit,
) {
    val lista = remember(medios) { medios.sortedByDescending { it.momento } }
    var elegidas by remember { mutableStateOf(inicial) }
    Marco(
        titulo,
        volver,
        acciones = { if (elegidas.isNotEmpty()) TextButton(onClick = { elegidas = emptyList() }) { Text("Ninguna") } },
        abajo = {
            if (elegidas.size >= minimo) Surface(color = Color.Transparent) {
                Button(
                    onClick = { listo(elegidas) },
                    modifier = Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp),
                ) { Text("$boton (${elegidas.size})") }
            }
        },
    ) { relleno ->
        if (lista.isEmpty()) Vacio(relleno, "No hay nada para elegir")
        else Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) {
            Apagado(ayuda, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            LazyVerticalGrid(
                GridCells.Adaptive(110.dp),
                contentPadding = relleno.alFondo(6.dp, 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(lista, key = { it.id }) { m ->
                    val lugar = elegidas.indexOfFirst { it.id == m.id }
                    val forma = RoundedCornerShape(14.dp)
                    Box(
                        Modifier.aspectRatio(1f).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                elegidas = if (lugar >= 0) elegidas.filter { it.id != m.id }
                                else if (elegidas.size < maximo) elegidas + m else elegidas
                            }
                            .then(
                                if (lugar >= 0) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, forma) else Modifier,
                            ),
                    ) {
                        Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop)
                        if (lugar >= 0) Box(
                            Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${lugar + 1}", color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Trabajando(texto: String) {
    BackHandler {}
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .75f)).clickable(enabled = false) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(texto, color = Color.White)
        }
    }
}

@Composable
fun Guardado(titulo: String, texto: String, compartir: () -> Unit, seguir: () -> Unit, listo: () -> Unit) {
    AlertDialog(
        onDismissRequest = seguir,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = compartir) { Text("Compartir") } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = seguir) { Text("Seguir editando") }
                TextButton(onClick = listo) { Text("Listo") }
            }
        },
    )
}

// ---------- Collage ----------

private class Pieza(val foto: Bitmap, val ventana: Ventana = Ventana())

private data class Estilo(val espacio: Float = .02f, val redondo: Float = .03f, val fondo: Color = Color.White)

/** La misma cuenta para la pantalla y para el archivo, así salen iguales. */
private fun pintarCollage(
    c: android.graphics.Canvas, w: Float, h: Float, diseno: List<Marco01>, piezas: List<Pieza>, e: Estilo,
) {
    c.drawColor(e.fondo.toArgb())
    val pincel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    diseno.zip(piezas).forEach { (m, p) ->
        val r = Mosaico.casilla(m, w, h, e.espacio * w)
        val cw = r[2] - r[0]
        val ch = r[3] - r[1]
        val iw = p.foto.width.toFloat()
        val ih = p.foto.height.toFloat()
        val v = p.ventana.ajustar(iw, ih, cw, ch)
        val s = maxOf(cw / iw, ch / ih) * v.zoom
        c.save()
        val radio = e.redondo * w
        c.clipPath(Path().apply { addRoundRect(RectF(r[0], r[1], r[2], r[3]), radio, radio, Path.Direction.CW) })
        c.drawBitmap(
            p.foto,
            Matrix().apply {
                postTranslate(-v.cx * iw, -v.cy * ih)
                postScale(s, s)
                postTranslate((r[0] + r[2]) / 2, (r[1] + r[3]) / 2)
            },
            pincel,
        )
        c.restore()
    }
}

private val proporciones = listOf("Cuadrado" to 1f, "Publicación" to .8f, "Estado" to 9f / 16, "Horizontal" to 4f / 3)
private val fondos = listOf(
    Color.White to "blanco", Color.Black to "negro", Color(0xFFF3E3CF) to "crema", Color(0xFFBFE3DA) to "menta",
    Color(0xFFF7C6C5) to "rosado", Color(0xFFC9CFF5) to "lila", Color(0xFF7A3B2E) to "café",
)

@Composable
fun Collage(modelo: Modelo) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val salir = { modelo.pantalla = Pantalla.Inicio }
    var elegidas by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var armando by remember { mutableStateOf(false) }
    if (!armando) {
        val fotos = remember(modelo.medios) { modelo.medios.filter { !it.esVideo } }
        ElegirVarias("Collage", "Elige de 2 a 6 fotos.", fotos, 2, 6, "Armar collage", elegidas, salir) {
            elegidas = it
            armando = true
        }
        return
    }

    var piezas by remember { mutableStateOf<List<Pieza>?>(null) }
    var cual by remember { mutableIntStateOf(0) }
    var forma by remember { mutableIntStateOf(0) }
    var estilo by remember { mutableStateOf(Estilo()) }
    var tomada by remember { mutableStateOf<Int?>(null) }
    var guardando by remember { mutableStateOf(false) }
    var guardado by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(elegidas) {
        val r = withContext(Dispatchers.IO) {
            elegidas.mapNotNull {
                try {
                    Pieza(Taller.abrir(c, it.uri, 2_500_000))
                } catch (e: Exception) {
                    null
                }
            }
        }
        if (r.size < 2) {
            modelo.mensaje = "No pude abrir esas fotos"
            armando = false
        } else {
            piezas = r
        }
    }
    val volver = { armando = false }
    BackHandler(onBack = volver)
    val lista = piezas
    val disenos = Mosaico.disenos(lista?.size ?: 2)
    val diseno = disenos[cual % disenos.size]
    val proporcion = proporciones[forma].second

    fun guardar() {
        val p = lista ?: return
        guardando = true
        alcance.launch {
            try {
                guardado = withContext(Dispatchers.Default) {
                    val w = if (proporcion >= 1) 2400 else 2160
                    val b = Bitmap.createBitmap(w, (w / proporcion).roundToInt(), Bitmap.Config.ARGB_8888)
                    pintarCollage(android.graphics.Canvas(b), b.width.toFloat(), b.height.toFloat(), diseno, p, estilo)
                    Taller.escribir(c, "Collage ${ahora()}", "Pictures/Iris/", System.currentTimeMillis(), b, null)
                }
                modelo.recargar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                modelo.mensaje = if (e is OutOfMemoryError) "No alcanzó la memoria. Cierra otras apps e intenta de nuevo"
                else e.message ?: "No pude guardar el collage"
            }
            guardando = false
        }
    }

    Box {
        Marco(
            "Collage", volver,
            acciones = { Button(onClick = { guardar() }, enabled = lista != null && !guardando) { Text("Guardar") } },
        ) { relleno ->
            if (lista == null) {
                Box(Modifier.fillMaxSize().padding(relleno), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Marco
            }
            Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 14.dp).navigationBarsPadding()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val porAlto = maxWidth / maxHeight > proporcion
                    val disenoAhora by rememberUpdatedState(diseno)
                    val estiloAhora by rememberUpdatedState(estilo)
                    val borde = MaterialTheme.colorScheme.primary
                    Canvas(
                        Modifier.aspectRatio(proporcion, porAlto).pointerInput(Unit) {
                            awaitEachGesture {
                                val primero = awaitFirstDown()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val casillas = disenoAhora.map { Mosaico.casilla(it, w, h, estiloAhora.espacio * w) }
                                val i = casillas.indexOfFirst {
                                    primero.position.x in it[0]..it[2] && primero.position.y in it[1]..it[3]
                                }
                                var andado = 0f
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.none { it.pressed }) break
                                    val pan = ev.calculatePan()
                                    val z = ev.calculateZoom()
                                    andado += pan.getDistance() + kotlin.math.abs(z - 1) * 300
                                    if (i >= 0 && andado > viewConfiguration.touchSlop) {
                                        val r = casillas[i]
                                        piezas = piezas?.mapIndexed { k, p ->
                                            if (k != i) p else Pieza(
                                                p.foto,
                                                p.ventana.mover(
                                                    pan.x, pan.y, z, p.foto.width.toFloat(), p.foto.height.toFloat(),
                                                    r[2] - r[0], r[3] - r[1],
                                                ),
                                            )
                                        }
                                    }
                                    ev.changes.forEach { it.consume() }
                                }
                                if (i >= 0 && andado <= viewConfiguration.touchSlop) {
                                    val otra = tomada
                                    if (otra == null) {
                                        tomada = i
                                    } else {
                                        // Segundo toque: cambian de lugar.
                                        piezas = piezas?.toMutableList()?.also { l ->
                                            val x = l[otra]
                                            l[otra] = Pieza(l[i].foto)
                                            l[i] = Pieza(x.foto)
                                        }
                                        tomada = null
                                    }
                                }
                            }
                        },
                    ) {
                        drawIntoCanvas {
                            it.nativeCanvas.save()
                            it.nativeCanvas.clipRect(0f, 0f, size.width, size.height)
                            pintarCollage(it.nativeCanvas, size.width, size.height, diseno, lista, estilo)
                            it.nativeCanvas.restore()
                        }
                        tomada?.let { diseno.getOrNull(it) }?.let { m ->
                            val r = Mosaico.casilla(m, size.width, size.height, estilo.espacio * size.width)
                            drawRect(
                                borde, Offset(r[0], r[1]), Size(r[2] - r[0], r[3] - r[1]), style = Stroke(4.dp.toPx()),
                            )
                        }
                    }
                }
                Apagado(
                    if (tomada != null) "Ahora toca otra foto para cambiarlas de lugar."
                    else "Mueve cada foto con el dedo, acércala con dos, o tócala para cambiarla de lugar.",
                    Modifier.padding(vertical = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    disenos.forEachIndexed { i, d ->
                        val color = if (cual % disenos.size == i) borde() else MaterialTheme.colorScheme.onSurfaceVariant
                        Canvas(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                            .selectable(cual % disenos.size == i, role = Role.RadioButton) { cual = i }
                            .semantics { contentDescription = "Diseño ${i + 1}" }.padding(4.dp)) {
                            d.forEach { m ->
                                val r = Mosaico.casilla(m, size.width, size.height, 3.dp.toPx())
                                drawRect(color, Offset(r[0], r[1]), Size(r[2] - r[0], r[3] - r[1]))
                            }
                        }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    proporciones.forEachIndexed { i, (n, _) -> FilterChip(forma == i, { forma = i }, { Text(n) }) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    fondos.forEach { (x, nombre) ->
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .selectable(x == estilo.fondo, role = Role.RadioButton) { estilo = estilo.copy(fondo = x) }
                                .semantics { contentDescription = "Fondo $nombre" }
                                .padding(5.dp).background(x, CircleShape).border(
                                if (x == estilo.fondo) 3.dp else 1.dp,
                                if (x == estilo.fondo) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape,
                            ),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Apagado("Espacio")
                        Slider(estilo.espacio, { estilo = estilo.copy(espacio = it) }, valueRange = 0f..(.08f), descripcion = "Espacio entre fotos")
                    }
                    Column(Modifier.weight(1f)) {
                        Apagado("Esquinas")
                        Slider(estilo.redondo, { estilo = estilo.copy(redondo = it) }, valueRange = 0f..(.12f), descripcion = "Esquinas redondas")
                    }
                }
            }
        }
        if (guardando) Trabajando("Guardando el collage…")
    }
    guardado?.let { uri ->
        Guardado(
            "Collage guardado", "Está en tu galería, en Iris.",
            { compartir(c, uri, "image/jpeg") }, { guardado = null }, salir,
        )
    }
}

@Composable
private fun borde() = MaterialTheme.colorScheme.primary

// ---------- Fotos a PDF ----------

internal fun falloPdf(e: Throwable) =
    if (e is OutOfMemoryError) "No alcanzó la memoria. Cierra otras apps e intenta con menos páginas"
    else e.message ?: "No pude crear el PDF"

internal suspend fun crearPdf(
    c: Context, fotos: List<() -> Bitmap>, nombre: String, documento: Boolean, carta: Boolean, avisar: (Int) -> Unit,
): Pair<Uri, Long> = withContext(Dispatchers.IO) {
    val r = c.contentResolver
    val limpio = nombre.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Fotos ${ahora()}" }
    val valores = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "$limpio.pdf")
        put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Iris/")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = checkNotNull(
        r.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores),
    ) { "No pude crear el PDF" }
    try {
        checkNotNull(r.openOutputStream(uri)) { "No pude crear el PDF" }.buffered(1 shl 16).use { s ->
            val pdf = EscritorPdf(s, carta)
            fotos.forEachIndexed { i, abrirFoto ->
                avisar(i + 1)
                var b = try {
                    abrirFoto()
                } catch (e: Exception) {
                    throw IllegalStateException("No pude abrir la página ${i + 1}")
                }
                if (documento) {
                    val p = IntArray(b.width * b.height)
                    b.getPixels(p, 0, b.width, 0, 0, b.width, b.height)
                    Papel.aclarar(p, b.width, b.height)
                    val claro = Bitmap.createBitmap(p, b.width, b.height, Bitmap.Config.ARGB_8888)
                    b.recycle()
                    b = claro
                }
                val jpeg = ByteArrayOutputStream()
                check(b.compress(Bitmap.CompressFormat.JPEG, if (documento) 75 else 85, jpeg)) { "No pude crear el PDF" }
                pdf.agregar(PaginaPdf(jpeg.toByteArray(), b.width, b.height))
                b.recycle()
            }
            pdf.terminar()
        }
        val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        check(r.update(uri, listo, null, null) == 1) { "No pude guardar el PDF" }
    } catch (e: Throwable) {
        r.delete(uri, null, null)
        throw e
    }
    uri to (r.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L)
}

@Composable
fun FotosAPdf(modelo: Modelo) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val salir = { modelo.pantalla = Pantalla.Inicio }
    var paginas by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var armando by remember { mutableStateOf(false) }
    if (!armando) {
        val fotos = remember(modelo.medios) { modelo.medios.filter { !it.esVideo } }
        ElegirVarias(
            "Fotos a PDF", "Tócalas en el orden de las páginas. Máximo 50.", fotos, 1, 50, "Seguir", paginas, salir,
        ) {
            paginas = it
            armando = true
        }
        return
    }
    var nombre by remember { mutableStateOf("Fotos ${ahora()}") }
    var documento by remember { mutableStateOf(false) }
    var carta by remember { mutableStateOf(true) }
    var haciendo by remember { mutableIntStateOf(0) }
    var hecho by remember { mutableStateOf<Pair<Uri, Long>?>(null) }
    val volver = { armando = false }
    BackHandler(onBack = volver)

    fun mover(i: Int, a: Int) {
        if (a !in paginas.indices) return
        paginas = paginas.toMutableList().also { it.add(a, it.removeAt(i)) }
    }

    Box {
        Marco(
            "Fotos a PDF", volver,
            abajo = {
                Surface(color = Color.Transparent) {
                    Button(
                        onClick = {
                            haciendo = 1
                            alcance.launch {
                                try {
                                    hecho = crearPdf(
                                        c, paginas.map { m -> { Taller.abrir(c, m.uri, 4_000_000) } }, nombre, documento, carta,
                                    ) { haciendo = it }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    modelo.mensaje = falloPdf(e)
                                }
                                haciendo = 0
                            }
                        },
                        enabled = haciendo == 0 && paginas.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    ) { Text("Crear PDF · ${paginas.size} " + if (paginas.size == 1) "página" else "páginas") }
                }
            },
        ) { relleno ->
            LazyColumn(
                Modifier.fillMaxSize().padding(relleno),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    OutlinedTextField(
                        nombre, { nombre = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!documento, { documento = false }, { Text("Fotos a color") })
                        FilterChip(documento, { documento = true }, { Text("Documento") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(carta, { carta = true }, { Text("Hoja carta") })
                        FilterChip(!carta, { carta = false }, { Text("Sin márgenes") })
                    }
                    Apagado(
                        if (documento) "Quita sombras y deja el papel blanco y la letra negra, como un escáner. Usa fotos rectas y de cerca."
                        else "Las fotos quedan como están. Para recibos o papeles, elige Documento.",
                    )
                }
                itemsIndexed(paginas, key = { _, m -> m.id }) { i, m ->
                    Row(
                        Modifier.fillMaxWidth().cristal(RoundedCornerShape(16.dp)).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Foto(m, 256, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)), ContentScale.Crop)
                        Text("Página ${i + 1}", Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                        BotonIcono(Iconos.subir, "Subir", { mover(i, i - 1) }, enabled = i > 0, lado = 40.dp)
                        Spacer(Modifier.size(8.dp))
                        BotonIcono(Iconos.bajar, "Bajar", { mover(i, i + 1) }, enabled = i < paginas.lastIndex, lado = 40.dp)
                    }
                }
            }
        }
        if (haciendo > 0) Trabajando("Página $haciendo de ${paginas.size}…")
    }
    hecho?.let { (uri, tam) ->
        Guardado(
            "PDF creado", "Pesa ${peso(tam)}. Está en Descargas, en la carpeta Iris.",
            { compartir(c, uri, "application/pdf") }, { hecho = null }, salir,
        )
    }
}
