package com.hossa.limpiafotos

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una canción ya copiada dentro de la app: así sigue disponible aunque se cierre la pantalla. */
class Cancion(val archivo: File, val nombre: String, val duraMs: Long)

/** Lo que se ha escogido para el video. Vive fuera de la pantalla de armar, para no perderlo al ir a cambiar las fotos. */
private class Receta {
    var formato by mutableStateOf(FormatoVideo.Vertical)
    var segundos by mutableFloatStateOf(3f)
    var comoCancion by mutableStateOf(false)
    var acercar by mutableStateOf(true)
    var fundir by mutableStateOf(true)
    var titulo by mutableStateOf("")
    var cancion by mutableStateOf<Cancion?>(null)
    var desde by mutableLongStateOf(0L)
}

private const val MINIMO_CANCION = 1000L

private suspend fun traerCancion(c: Context, uri: Uri, dir: File): Cancion = withContext(Dispatchers.IO) {
    val r = c.contentResolver
    val nombre = try {
        r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        null
    } ?: "Audio"
    dir.mkdirs()
    val f = File(dir, UUID.randomUUID().toString())
    try {
        checkNotNull(r.openInputStream(uri)).use { e ->
            f.outputStream().use { s ->
                val b = ByteArray(1 shl 18)
                while (true) {
                    ensureActive()
                    val n = e.read(b)
                    if (n < 0) break
                    s.write(b, 0, n)
                }
            }
        }
        val m = MediaMetadataRetriever()
        val dura = try {
            m.setDataSource(f.path)
            check(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
            m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            m.release()
        }
        check(dura >= MINIMO_CANCION)
        Cancion(f, nombre.substringBeforeLast('.'), dura)
    } catch (e: Exception) {
        f.delete()
        throw e
    }
}

@Composable
fun FotosAVideo(modelo: Modelo) {
    val k = modelo.compresor
    var elegidas by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var eligiendo by remember { mutableStateOf(true) }
    val receta = remember { Receta() }
    val c = LocalContext.current
    val dir = remember { File(c.cacheDir, "musica") }
    // Si el video se sigue creando, la canción hace falta: se borra la próxima vez que abra la app.
    DisposableEffect(Unit) { onDispose { if (!k.creando) dir.deleteRecursively() } }
    AvisarSiSale("el video que estás armando", elegidas.isNotEmpty() && k.creado == null && !k.creando)
    LaunchedEffect(k.avisoCreado) {
        k.avisoCreado?.let { modelo.mensaje = it }
        k.avisoCreado = null
    }
    LaunchedEffect(k.creado) { if (k.creado != null) modelo.recargar() }
    when {
        // Se volvió a entrar mientras se crea, o ya terminó: lo primero es mostrar eso.
        elegidas.isEmpty() && k.creando -> Marco("Fotos a video", modelo::atras) { relleno ->
            Column(Modifier.fillMaxSize().padding(relleno).padding(24.dp), Arrangement.Center) { Creando(k) }
        }
        eligiendo -> {
            val fotos = remember(modelo.medios) { modelo.medios.filter { !it.esVideo } }
            ElegirVarias(
                "Fotos a video", "Tócalas en el orden del video. De 2 a 50.", fotos, 2, 50, "Seguir", elegidas,
                { if (elegidas.size >= 2) eligiendo = false else modelo.atras() },
            ) {
                elegidas = it
                eligiendo = false
            }
            // El botón de atrás del teléfono hace lo mismo que la flecha.
            BackHandler(elegidas.size >= 2) { eligiendo = false }
        }
        else -> ArmarVideo(modelo, receta, dir, elegidas, { elegidas = it }) { eligiendo = true }
    }
    k.creado?.let { VideoListo(modelo, it) { k.creado = null } }
}

@Composable
private fun VideoListo(modelo: Modelo, uri: Uri, cerrar: () -> Unit) {
    var compartiendo by remember { mutableStateOf(false) }
    if (compartiendo) {
        Compartir(listOf(recienCreado(uri, "Video.mp4", true)), { modelo.mensaje = it }) { compartiendo = false }
        return
    }
    Guardado(
        "Video guardado", "Está en tu galería, en el álbum Iris. Las fotos originales no cambiaron.",
        { compartiendo = true }, cerrar,
    ) {
        cerrar()
        modelo.atras()
    }
}

@Composable
private fun Creando(k: Compresor) {
    var cancelando by remember { mutableStateOf(false) }
    if (cancelando) Cancelar({ cancelando = false }) { k.cancelar() }
    LinearProgressIndicator(progress = { k.avance }, modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Apagado("Creando ${(k.avance * 100).toInt()} % · puedes usar otras apps", Modifier.weight(1f))
        TextButton(onClick = { cancelando = true }) { Text("Cancelar") }
    }
}

/** Cancelar bota lo que va hecho: se pregunta una vez. */
@Composable
fun Cancelar(cerrar: () -> Unit, cancelar: () -> Unit) = AlertDialog(
    onDismissRequest = cerrar,
    title = { Text("¿Cancelar el video?") },
    text = { Text("Se pierde lo que va hecho. Si solo quieres usar otra app, sal tranquilo: el video sigue.") },
    confirmButton = {
        TextButton(onClick = {
            cerrar()
            cancelar()
        }, colors = textoRojo()) { Text("Cancelar video") }
    },
    dismissButton = { Button(onClick = cerrar) { Text("Seguir creando") } },
)

@Composable
private fun Parte(titulo: String, contenido: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().cristal(RoundedCornerShape(26.dp)).padding(16.dp), Arrangement.spacedBy(10.dp),
) {
    Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    contenido()
}

@Composable
private fun Opcion(titulo: String, texto: String, si: Boolean, cambiar: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(si, role = Role.Switch, onValueChange = cambiar).padding(vertical = 4.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(titulo, fontWeight = FontWeight.SemiBold)
        Apagado(texto)
    }
    Switch(si, null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArmarVideo(
    modelo: Modelo, receta: Receta, dir: File, fotos: List<Medio>, ordenar: (List<Medio>) -> Unit, cambiarFotos: () -> Unit,
) {
    val c = LocalContext.current
    val k = modelo.compresor
    val alcance = rememberCoroutineScope()
    var formato by receta::formato
    var segundos by receta::segundos
    var comoCancion by receta::comoCancion
    var acercar by receta::acercar
    var fundir by receta::fundir
    var titulo by receta::titulo
    var cancion by receta::cancion
    var desde by receta::desde
    var trayendo by remember { mutableStateOf(false) }
    var cual by remember { mutableIntStateOf(0) }
    // Cambia en cada cuadro: solo lo lee la vista previa, para no rehacer toda la pantalla.
    val reloj = remember { mutableLongStateOf(0L) }
    var andando by remember { mutableStateOf(false) }
    var sonido by remember { mutableStateOf<MediaPlayer?>(null) }

    val tramo = cancion?.let { it.duraMs - desde } ?: 0L
    val reparte = comoCancion && cancion != null
    val porFoto = if (reparte) Montaje.repartir(tramo * 1000, fotos.size) else (segundos * 1_000_000).toLong()
    val m = Montaje(fotos.size, porFoto, formato, acercar, fundir)

    // Salir no cancela: el video sigue y avisa al terminar.
    val volver = { if (k.creando) modelo.atras() else cambiarFotos() }
    BackHandler(onBack = volver)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { andando = false }
    // Cualquier cambio en los tiempos o en la canción detiene la vista previa.
    LaunchedEffect(m, desde, cancion, k.creando) { andando = false }

    val pedirAvisos = avisosDeVideo()
    val elegirAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        trayendo = true
        alcance.launch {
            try {
                val nueva = traerCancion(c, uri, dir)
                cancion?.archivo?.delete()
                cancion = nueva
                desde = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                modelo.mensaje = "No pude usar ese audio. Prueba con otro"
            } finally {
                trayendo = false
            }
        }
    }
    DisposableEffect(cancion) {
        val p = cancion?.let { x ->
            try {
                MediaPlayer().apply {
                    setDataSource(x.archivo.path)
                    setOnPreparedListener { sonido = it }
                    setOnErrorListener { _, _, _ ->
                        modelo.mensaje = "Esta canción no se puede oír aquí"
                        true
                    }
                    prepareAsync()
                }
            } catch (e: Exception) {
                modelo.mensaje = "Esta canción no se puede oír aquí"
                null
            }
        }
        onDispose {
            sonido = null
            p?.release()
        }
    }

    LaunchedEffect(andando) {
        val p = sonido
        if (!andando) {
            try {
                if (p?.isPlaying == true) p.pause()
            } catch (e: IllegalStateException) {
                // Ya se soltó.
            }
            return@LaunchedEffect
        }
        val inicio = reloj.longValue.let { if (it >= m.totalUs - 50_000) 0L else it }
        val dura = cancion?.duraMs ?: 0L
        fun sonar(ms: Long) = try {
            p?.seekTo(Montaje.enCancion(ms, desde, dura), MediaPlayer.SEEK_CLOSEST)
            p?.start()
        } catch (e: IllegalStateException) {
            // Sin sonido la vista sigue sirviendo.
        }
        if (p != null) sonar(inicio / 1000)
        var vuelta = if (tramo > 0) inicio / 1000 / tramo else 0
        var cero = 0L
        while (andando) {
            val t = withFrameNanos { n ->
                if (cero == 0L) cero = n
                inicio + (n - cero) / 1000
            }
            if (t >= m.totalUs) {
                reloj.longValue = 0
                andando = false
                break
            }
            reloj.longValue = t
            if (p != null) try {
                val v = Montaje.volumen(t, m.totalUs)
                p.setVolume(v, v)
                val esta = t / 1000 / tramo
                if (esta != vuelta) {
                    vuelta = esta
                    sonar(t / 1000)
                }
            } catch (e: IllegalStateException) {
                // Igual: la vista sigue.
            }
        }
    }

    fun mover(a: Int, b: Int) {
        if (b !in fotos.indices) return
        ordenar(fotos.toMutableList().also { it.add(b, it.removeAt(a)) })
        cual = b
    }

    Marco(
        "Fotos a video", volver,
        abajo = {
            Column(Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp)) {
                if (k.creando) Creando(k)
                else Button(
                    onClick = {
                        andando = false
                        pedirAvisos()
                        k.crearVideo(m, fotos.map { it.uri }, titulo.trim(), cancion?.archivo, desde)
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = fotos.size >= 2 && !trayendo,
                ) { Text("Crear video · ${Montaje.reloj(m.totalUs / 1000)}") }
            }
        },
    ) { relleno ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(relleno.soloArriba()).imePadding()) {
            val altoVista = maxHeight * .40f
            Column(Modifier.fillMaxSize()) {
                Vista(modelo, m, fotos, titulo.trim(), reloj, andando, !k.creando, altoVista) { andando = it }
                // Mientras se crea no se cambia nada: el video sale como estaba al tocar el botón.
                if (!k.creando) Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                    Arrangement.spacedBy(12.dp),
                ) {
                    OrdenFotos(fotos, cual.coerceIn(0, fotos.lastIndex), {
                        cual = it
                        andando = false
                        // Justo después del paso, para verla sola.
                        reloj.longValue = it * m.porFotoUs + m.porFotoUs / 2
                    }, ::mover, { i ->
                        ordenar(fotos.filterIndexed { j, _ -> j != i })
                        cual = max(0, i - 1)
                    }, cambiarFotos)
                    Parte("Música") {
                        val x = cancion
                        when {
                            trayendo -> Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(26.dp))
                                Text("Trayendo el audio…")
                            }
                            x == null -> OutlinedButton(onClick = { elegirAudio.launch(arrayOf("audio/*", "application/ogg")) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Iconos.musica, null, Modifier.size(22.dp))
                                Text("Elegir canción o audio")
                            }
                            else -> {
                                Text("${x.nombre} · ${Montaje.reloj(x.duraMs)}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (x.duraMs > 2 * MINIMO_CANCION) {
                                    Apagado("Empieza en ${Montaje.reloj(desde)}")
                                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                        val tope = x.duraMs - MINIMO_CANCION
                                        TextButton(onClick = { desde = max(0L, desde - 1000) }) { Text("−1 s", maxLines = 1) }
                                        Slider(
                                            desde.toFloat(), { desde = it.toLong().coerceIn(0, tope) }, Modifier.weight(1f),
                                            valueRange = 0f..tope.toFloat(), descripcion = "Desde dónde empieza la canción",
                                        )
                                        TextButton(onClick = { desde = (desde + 1000).coerceAtMost(tope) }) { Text("+1 s", maxLines = 1) }
                                    }
                                }
                                if (tramo * 1000 < m.totalUs - 50_000) Apagado("Es más corta que el video: se repite hasta el final.")
                                Row(Modifier, Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { elegirAudio.launch(arrayOf("audio/*", "application/ogg")) }) { Text("Cambiar") }
                                    TextButton(onClick = {
                                        cancion = null
                                        desde = 0
                                        x.archivo.delete()
                                    }, colors = textoRojo()) { Text("Sin música") }
                                }
                            }
                        }
                    }
                    Parte("Ritmo") {
                        if (cancion != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!reparte, { comoCancion = false }, { Text("Segundos por foto") })
                            FilterChip(reparte, { comoCancion = true }, { Text("Como la canción") })
                        }
                        val s = porFoto / 1_000_000f
                        Text("${texto(s)} por foto")
                        if (!reparte) Slider(
                            segundos, { segundos = (it * 2).roundToInt() / 2f }, valueRange = 1f..10f, descripcion = "Segundos por foto",
                        ) else if (tramo * 1000 / fotos.size < Montaje.MINIMO_US) Apagado(
                            "La canción es muy corta para ${fotos.size} fotos: cada una dura 1 segundo y la canción se repite.",
                        ) else if (tramo * 1000 > Montaje.MAXIMO_TOTAL_US) Apagado("El video llega hasta 15 minutos.")
                    }
                    Parte("Formato") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormatoVideo.entries.forEach { f -> FilterChip(formato == f, { formato = f }, { Text(f.texto) }) }
                        }
                    }
                    Parte("Movimiento") {
                        Opcion("Acercamiento lento", "La foto crece sin cortarse", acercar) { acercar = it }
                        Opcion("Paso suave", "Una foto se funde con la otra", fundir) { fundir = it }
                    }
                    Parte("Título") {
                        OutlinedTextField(
                            titulo, { titulo = it.take(80) }, Modifier.fillMaxWidth(),
                            placeholder = { Text("Opcional, sobre la primera foto") }, maxLines = 2, shape = RoundedCornerShape(18.dp),
                        )
                    }
                    Spacer(Modifier.height(relleno.calculateBottomPadding() + 16.dp))
                }
            }
        }
    }
}

private fun texto(s: Float): String {
    val t = "%.1f".format(java.util.Locale.US, s).removeSuffix(".0").replace('.', ',')
    return if (t == "1") "1 segundo" else "$t segundos"
}

/** Las fotos en fila: se arrastran con el dedo sostenido, y la elegida también se mueve o se quita con los botones. */
@Composable
private fun OrdenFotos(
    fotos: List<Medio>, cual: Int, elegir: (Int) -> Unit, mover: (Int, Int) -> Unit, quitar: (Int) -> Unit, agregar: () -> Unit,
) = Parte("Fotos (${fotos.size})") {
    val fila = rememberLazyListState()
    val toque = LocalHapticFeedback.current
    val alMover by rememberUpdatedState(mover)
    // Mientras se arrastra cambia solo esta lista; el video se entera al soltar.
    var lista by remember(fotos) { mutableStateOf(fotos) }
    var lleva by remember(fotos) { mutableStateOf<Long?>(null) }
    var dedo by remember { mutableFloatStateOf(0f) }
    var agarre by remember { mutableFloatStateOf(0f) }
    val elegida = fotos.getOrNull(cual)?.id

    fun acomodar() {
        val vistas = fila.layoutInfo.visibleItemsInfo
        val yo = vistas.firstOrNull { it.key == lleva } ?: return
        // Si la fila todavía no se dibuja con el último cambio, se espera al siguiente aviso.
        if (lista.getOrNull(yo.index)?.id != lleva) return
        val centro = (dedo - agarre + yo.size / 2f).toInt()
        val otra = vistas.firstOrNull { it.key != lleva && centro in it.offset..it.offset + it.size } ?: return
        // Sin esto la fila se corre para seguir a la primera foto.
        if (yo.index == fila.firstVisibleItemIndex || otra.index == fila.firstVisibleItemIndex) {
            fila.requestScrollToItem(fila.firstVisibleItemIndex, fila.firstVisibleItemScrollOffset)
        }
        lista = lista.toMutableList().also { it.add(otra.index, it.removeAt(yo.index)) }
        toque.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(cual) { fila.animateScrollToItem(max(0, cual - 1)) }
    // Cerca de un borde la fila avanza sola.
    val borde = with(LocalDensity.current) { 44.dp.toPx() }
    LaunchedEffect(lleva) {
        while (lleva != null) {
            withFrameNanos { }
            val ancho = fila.layoutInfo.viewportSize.width
            val v = if (dedo < borde) dedo - borde else if (dedo > ancho - borde) dedo - (ancho - borde) else 0f
            if (v != 0f && fila.scrollBy(v.coerceIn(-borde, borde) * .25f) != 0f) acomodar()
        }
    }
    LazyRow(
        Modifier.fillMaxWidth().pointerInput(fotos) {
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    fila.layoutInfo.visibleItemsInfo.firstOrNull { o.x.toInt() in it.offset..it.offset + it.size }?.let {
                        dedo = o.x
                        agarre = o.x - it.offset
                        lleva = it.key as Long
                        toque.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                },
                onDrag = { cambio, d ->
                    cambio.consume()
                    dedo += d.x
                    acomodar()
                },
                onDragEnd = {
                    val a = fotos.indexOfFirst { it.id == lleva }
                    val b = lista.indexOfFirst { it.id == lleva }
                    lleva = null
                    if (a >= 0 && b >= 0 && a != b) alMover(a, b)
                },
                onDragCancel = {
                    lleva = null
                    lista = fotos
                },
            )
        },
        state = fila, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(lista, key = { _, x -> x.id }) { i, x ->
            val forma = RoundedCornerShape(14.dp)
            val enMano = x.id == lleva
            Box(
                (if (enMano) Modifier.zIndex(1f).graphicsLayer {
                    val puesto = fila.layoutInfo.visibleItemsInfo.firstOrNull { it.key == x.id }?.offset ?: 0
                    translationX = dedo - agarre - puesto
                    scaleX = 1.08f
                    scaleY = 1.08f
                } else Modifier.animateItem())
                    .size(76.dp).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                    .selectable(x.id == elegida, role = Role.Tab) { elegir(i) }
                    .then(if (x.id == elegida || enMano) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, forma) else Modifier),
            ) {
                Foto(x, 256, Modifier.fillMaxSize(), ContentScale.Crop)
                Box(
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).background(Color.Black.copy(alpha = .6f), CircleShape),
                    Alignment.Center,
                ) {
                    LetraContenida(1f) { Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
    Apagado("Mantén presionada una foto y arrástrala para cambiarla de lugar.")
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        BotonIcono(Iconos.volver, "Mover antes la foto ${cual + 1}", { mover(cual, cual - 1) }, enabled = cual > 0)
        BotonIcono(Iconos.adelante, "Mover después la foto ${cual + 1}", { mover(cual, cual + 1) }, enabled = cual < fotos.lastIndex)
        BotonIcono(Iconos.basura, "Quitar del video la foto ${cual + 1}", { quitar(cual) }, enabled = fotos.size > 2)
        Box(Modifier.weight(1f), Alignment.CenterEnd) {
            TextButton(onClick = agregar) { LetraContenida { Text("Cambiar fotos", maxLines = 1) } }
        }
    }
}

/** Las fotos andando, con su control de tiempo. Aparte, porque se redibuja en cada cuadro. */
@Composable
private fun Vista(
    modelo: Modelo, m: Montaje, fotos: List<Medio>, titulo: String, reloj: androidx.compose.runtime.MutableLongState,
    andando: Boolean, activa: Boolean, altoVista: androidx.compose.ui.unit.Dp, andar: (Boolean) -> Unit,
) {
    val c = LocalContext.current
    val momento = reloj.longValue.coerceIn(0, m.totalUs - 1)
    // ---- Vista previa: solo las fotos que se ven ahora y la que sigue ----
    val laminas = remember { mutableStateMapOf<Pair<Uri, FormatoVideo>, Lamina>() }
    val q = m.en(momento)
    val actual = (momento / m.porFotoUs).toInt()
    val hacenFalta = listOf(q.a, q.b, actual, actual + 1).filter { it in fotos.indices }.distinct().map { fotos[it].uri to m.formato }
    LaunchedEffect(hacenFalta) {
        laminas.keys.toList().filter { it !in hacenFalta }.forEach { laminas.remove(it) }
        for (x in hacenFalta) if (x !in laminas) {
            try {
                laminas[x] = withContext(Dispatchers.IO) { Lamina.abrir(c, x.first, m.formato.ancho * 2 / 3, m.formato.alto * 2 / 3) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                modelo.mensaje = "No pude abrir una de las fotos"
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(altoVista).padding(horizontal = 16.dp), Alignment.Center) {
        val p = m.formato.ancho / m.formato.alto.toFloat()
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.aspectRatio(p, maxWidth / maxHeight > p).clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = activa) { andar(!andando) }
                    .semantics { contentDescription = "Vista previa del video" },
            ) {
                drawIntoCanvas {
                    it.nativeCanvas.save()
                    it.nativeCanvas.clipRect(0f, 0f, size.width, size.height)
                    pintarCuadro(
                        it.nativeCanvas, size.width, size.height, q, laminas[fotos[q.a].uri to m.formato],
                        if (q.b >= 0) laminas[fotos[q.b].uri to m.formato] else null, titulo,
                    )
                    it.nativeCanvas.restore()
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        BotonIcono(
            if (andando) Iconos.pausa else Iconos.reproducir, if (andando) "Pausar" else "Ver con sonido",
            { andar(!andando) }, enabled = activa,
        )
        Slider(
            momento / m.totalUs.toFloat(),
            {
                andar(false)
                reloj.longValue = (it * m.totalUs).toLong()
            },
            Modifier.weight(1f), descripcion = "Momento del video",
        )
        LetraContenida { Text("${Montaje.reloj(momento / 1000)} / ${Montaje.reloj(m.totalUs / 1000)}", maxLines = 1) }
    }
}

/** Pide permiso para avisar cuando un video termina. Una sola vez, y el video se hace igual si dicen que no. */
@Composable
fun avisosDeVideo(): () -> Unit {
    val c = LocalContext.current
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        val a = c.getSharedPreferences("limpia", 0)
        val p = android.Manifest.permission.POST_NOTIFICATIONS
        if (android.os.Build.VERSION.SDK_INT >= 33 && !a.getBoolean("pidio_avisos", false) &&
            c.checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            a.edit().putBoolean("pidio_avisos", true).apply()
            pedir.launch(p)
        }
    }
}
