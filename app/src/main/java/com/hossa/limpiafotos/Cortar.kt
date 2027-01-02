package com.hossa.limpiafotos

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlin.math.max
import kotlin.math.min
import kotlin.math.abs

@Composable
fun ElegirVideo(medios: List<Medio>, volver: () -> Unit, elegir: (Medio) -> Unit) {
    val lista = remember(medios) {
        medios.filter { it.esVideo && it.duracion > 1000 }.sortedByDescending { it.momento }
    }
    Marco("Elige un video", volver) { relleno ->
        if (lista.isEmpty()) Vacio(relleno, "No hay videos")
        else LazyVerticalGrid(
            GridCells.Adaptive(110.dp), Modifier.fillMaxSize().padding(relleno.soloArriba()),
            contentPadding = relleno.alFondo(6.dp, 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(lista, key = { it.id }) { m ->
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).clickable { elegir(m) },
                ) {
                    Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop)
                    Text(
                        tiempo(m.duracion),
                        Modifier.align(Alignment.BottomStart).padding(6.dp)
                            .background(Color.Black.copy(alpha = .6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Color.White, style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

/** 75 300 ms = «1:15.3» */
private fun tiempo(ms: Long) = String.format(Locale.US, "%d:%02d.%d", ms / 60000, ms / 1000 % 60, ms / 100 % 10)

@Composable
fun CortarVideo(modelo: Modelo, m: Medio, cerrar: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val k = modelo.compresor
    val dur = m.duracion.toFloat()
    var rango by remember { mutableStateOf(0f..dur) }
    var punto by remember { mutableStateOf(0L) }
    var andando by remember { mutableStateOf(false) }
    var reproductor by remember { mutableStateOf<MediaPlayer?>(null) }
    var vista by remember { mutableStateOf<VideoView?>(null) }
    var sacando by remember { mutableStateOf(false) }
    var hecho by remember { mutableStateOf<Uri?>(null) }
    var compartiendo by remember { mutableStateOf<Uri?>(null) }
    val hdr by produceState(false, m.id) { value = withContext(Dispatchers.IO) { k.esHdr(m) } }
    AvisarSiSale("el recorte del video", !k.cortando && hecho == null && (rango.start > 0f || rango.endInclusive < dur))

    fun ir(ms: Long) {
        punto = ms
        try {
            reproductor?.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
        } catch (e: IllegalStateException) {
            // Todavía cargando: el siguiente movimiento lo corrige.
        }
    }

    fun parar() {
        vista?.pause()
        andando = false
    }
    // Salir no cancela: el recorte sigue y avisa al terminar.
    val aqui = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { aqui[0] = false } }
    var cancelando by remember { mutableStateOf(false) }
    if (cancelando) Cancelar({ cancelando = false }) { k.cancelar() }
    BackHandler { cerrar() }
    DisposableEffect(Unit) { onDispose { vista?.stopPlayback() } }
    LaunchedEffect(andando) {
        while (andando) {
            val p = vista?.currentPosition?.toLong() ?: 0L
            punto = p
            if (p >= rango.endInclusive - 40) {
                parar()
                ir(rango.start.toLong())
            }
            delay(40)
        }
    }
    val tira by produceState<List<ImageBitmap>>(emptyList(), m.id) {
        withContext(Dispatchers.IO) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(c, m.uri)
                for (i in 0 until 8) {
                    ensureActive()
                    r.getScaledFrameAtTime(
                        (dur * 1000 * (i + .5f) / 8).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160,
                    )?.let { value = value + it.asImageBitmap() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sin la tira igual se puede recortar.
            } finally {
                r.release()
            }
        }
    }

    Marco("Recortar video", cerrar) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = { x ->
                        VideoView(x).also { v ->
                            v.setVideoURI(m.uri)
                            v.setOnPreparedListener {
                                reproductor = it
                                it.seekTo(1, MediaPlayer.SEEK_CLOSEST)
                            }
                            v.setOnCompletionListener { andando = false }
                            v.setOnErrorListener { _, _, _ ->
                                modelo.mensaje = "Este video no se puede reproducir aquí, pero sí recortar"
                                true
                            }
                            vista = v
                        }
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Tira(tira, rango, dur, punto, !k.cortando) { n, quien ->
                if (andando) parar()
                ir((if (quien == 0) n.start else n.endInclusive).toLong())
                rango = n
            }
            Spacer(Modifier.height(10.dp))
            LetraContenida(1.2f) { Row(Modifier.fillMaxWidth()) {
                Text("De ${tiempo(rango.start.toLong())} a ${tiempo(rango.endInclusive.toLong())}", Modifier.weight(1f))
                Text("Queda ${tiempo((rango.endInclusive - rango.start).toLong())}", fontWeight = FontWeight.SemiBold)
            } }
            Spacer(Modifier.height(8.dp))
            if (k.cortando) {
                LinearProgressIndicator(progress = { k.avance }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Apagado("Recortando ${(k.avance * 100).toInt()} % · puedes usar otras apps", Modifier.weight(1f))
                    TextButton(onClick = { cancelando = true }) { Text("Cancelar") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (andando) parar() else {
                                val p = punto
                                if (p < rango.start.toLong() || p > rango.endInclusive.toLong() - 200) ir(rango.start.toLong())
                                vista?.start()
                                andando = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (andando) "Pausar" else "Ver") }
                    OutlinedButton(
                        onClick = {
                            parar()
                            sacando = true
                            val ms = punto
                            alcance.launch {
                                modelo.mensaje = try {
                                    sacarFoto(c, m, ms)
                                    modelo.recargar()
                                    "Foto guardada en tu galería"
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    "No pude sacar la foto de este momento"
                                }
                                sacando = false
                            }
                        },
                        enabled = !sacando,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (sacando) "Guardando…" else "Sacar foto") }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        parar()
                        k.cortar(m, rango.start.toLong(), rango.endInclusive.toLong()) { uri, error ->
                            if (uri != null && aqui[0]) hecho = uri else modelo.mensaje = if (uri != null) "Tu video recortado ya está en la galería" else error
                            modelo.recargar()
                        }
                    },
                    enabled = rango.start > 0 || rango.endInclusive < dur,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Guardar recorte") }
            }
            Apagado("Se guarda una copia. El original queda igual.", Modifier.padding(vertical = 8.dp))
        }
    }
    compartiendo?.let { uri ->
        Compartir(
            listOf(recienCreado(uri, m.nombre.substringBeforeLast('.') + "_recortado.mp4", true)), { modelo.mensaje = it },
        ) { compartiendo = null }
    }
    hecho?.let { uri ->
        AlertDialog(
            onDismissRequest = { hecho = null },
            title = { Text("Video recortado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (m.id > 0) "La copia está junto al original en tu galería." else "La copia está en tu galería.")
                    if (hdr) Text("El original es HDR: tiene más brillo y color que la copia. Conviene conservarlo.")
                    else if (m.id > 0) TextButton(onClick = {
                        modelo.dejarMarcadas(Pantalla.Videos, emptyList())
                        modelo.alternar(Pantalla.Videos, m)
                        modelo.pantalla = Pantalla.Videos
                        cerrar()
                    }, colors = textoRojo()) { Text("Quitar el original") }
                }
            },
            confirmButton = { Button(onClick = cerrar) { Text("Listo") } },
            dismissButton = {
                TextButton(onClick = { hecho = null }) { Text("Seguir editando") }
                TextButton(onClick = { compartiendo = uri }) { Text("Compartir") }
            },
        )
    }
}

/** Tira de cuadros del video con dos asas para elegir el tramo y una línea en el punto actual. */
@Composable
private fun Tira(
    cuadros: List<ImageBitmap>, rango: ClosedFloatingPointRange<Float>, dur: Float, punto: Long, activa: Boolean,
    cambiar: (ClosedFloatingPointRange<Float>, Int) -> Unit,
) {
    val tonos = brillo()
    val ahora by rememberUpdatedState(rango)
    val avisar by rememberUpdatedState(cambiar)
    Box(
        Modifier.fillMaxWidth().height(64.dp)
            // Que arrastrar desde el borde no cuente como el gesto de volver.
            .systemGestureExclusion()
            .semantics {
                contentDescription = "Tramo del video"
                // Las asas no se pueden arrastrar con TalkBack.
                fun paso(t: String, a: Float, b: Float, quien: Int) = CustomAccessibilityAction(t) {
                    val i = (ahora.start + a).coerceIn(0f, ahora.endInclusive - min(500f, dur))
                    avisar(i..(ahora.endInclusive + b).coerceIn(i + min(500f, dur), dur), quien)
                    true
                }
                customActions = listOf(
                    paso("Empezar un segundo después", 1000f, 0f, 0), paso("Empezar un segundo antes", -1000f, 0f, 0),
                    paso("Terminar un segundo antes", 0f, -1000f, 1), paso("Terminar un segundo después", 0f, 1000f, 1),
                )
            }
            .pointerInput(activa, dur) {
                if (!activa) return@pointerInput
                val asa = 18.dp.toPx()
                val util = size.width - 2 * asa
                var cual = 0
                var x = 0f
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        val a = asa + ahora.start / dur * util
                        val b = asa + ahora.endInclusive / dur * util
                        cual = if (abs(o.x - a) <= abs(o.x - b)) 0 else 1
                        x = if (cual == 0) a else b
                    },
                ) { c, d ->
                    c.consume()
                    x += d
                    val v = ((x - asa) / util).coerceIn(0f, 1f) * dur
                    val minimo = min(500f, dur)
                    avisar(
                        if (cual == 0) min(v, ahora.endInclusive - minimo).coerceAtLeast(0f)..ahora.endInclusive
                        else ahora.start..max(v, ahora.start + minimo).coerceAtMost(dur),
                        cual,
                    )
                }
            },
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp).clip(RoundedCornerShape(6.dp))) {
            cuadros.forEach { Image(it, null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val asa = 18.dp.toPx()
            val util = size.width - 2 * asa
            val a = asa + rango.start / dur * util
            val b = asa + rango.endInclusive / dur * util
            val velo = Color.Black.copy(alpha = .62f)
            drawRect(velo, Offset(asa, 0f), Size(max(0f, a - asa), size.height))
            drawRect(velo, Offset(b, 0f), Size(max(0f, size.width - asa - b), size.height))
            val g = 3.dp.toPx()
            val pincel = Brush.linearGradient(tonos)
            drawRect(pincel, Offset(a, 0f), Size(b - a, g))
            drawRect(pincel, Offset(a, size.height - g), Size(b - a, g))
            for (x in listOf(a - asa, b)) {
                drawRoundRect(pincel, Offset(x, 0f), Size(asa, size.height), CornerRadius(7.dp.toPx()))
                drawLine(
                    Color(0xFF00352D), Offset(x + asa / 2, size.height * .36f), Offset(x + asa / 2, size.height * .64f),
                    2.5.dp.toPx(), StrokeCap.Round,
                )
            }
            val p = (asa + punto / dur * util).coerceIn(a, b)
            drawLine(Color.White, Offset(p, 0f), Offset(p, size.height), 2.5.dp.toPx())
        }
    }
}

private suspend fun sacarFoto(c: android.content.Context, m: Medio, ms: Long) = withContext(Dispatchers.IO) {
    val r = MediaMetadataRetriever()
    val b = try {
        r.setDataSource(c, m.uri)
        checkNotNull(r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST))
    } finally {
        r.release()
    }
    Taller.escribir(c, "${m.nombre.substringBeforeLast('.')}_foto", m.carpeta, m.momento + ms, b, null)
}
