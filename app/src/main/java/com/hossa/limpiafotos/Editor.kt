package com.hossa.limpiafotos

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Pestana(val texto: String) {
    Mejorar("Mejorar"), Filtros("Filtros"), Ajustar("Ajustar"), Recortar("Recortar"),
    Manchas("Quitar manchas"), Tapar("Tapar"), Texto("Texto"), Dibujar("Dibujar"),
}

private class Perilla(
    val nombre: String, val ayuda: String, val desdeCero: Boolean,
    val leer: (Ajustes) -> Float, val poner: (Ajustes, Float) -> Ajustes,
)

private val perillas = listOf(
    Perilla("Luz", "Aclara u oscurece toda la foto", false, { it.luz }, { a, v -> a.copy(luz = v) }),
    Perilla("Contraste", "Separa más lo claro de lo oscuro", false, { it.contraste }, { a, v -> a.copy(contraste = v) }),
    Perilla("Zonas oscuras", "Deja ver lo que quedó en sombra", false, { it.sombras }, { a, v -> a.copy(sombras = v) }),
    Perilla("Zonas claras", "Bájalo si el cielo quedó muy blanco", false, { it.luces }, { a, v -> a.copy(luces = v) }),
    Perilla("Color", "Colores más vivos, o más apagados", false, { it.color }, { a, v -> a.copy(color = v) }),
    Perilla("Calidez", "Izquierda azulado, derecha amarillo", false, { it.calidez }, { a, v -> a.copy(calidez = v) }),
    Perilla("Nitidez", "Marca los detalles. Mucho se ve artificial", true, { it.nitidez }, { a, v -> a.copy(nitidez = v) }),
    Perilla("Bordes oscuros", "Lleva la mirada al centro", true, { it.bordes }, { a, v -> a.copy(bordes = v) }),
    Perilla("Efecto lavado", "Aspecto suave, de foto vieja", true, { it.desvanecer }, { a, v -> a.copy(desvanecer = v) }),
)

private class Forma(val nombre: String, val proporcion: Float?)

private val formas = listOf(
    Forma("Libre", null), Forma("Cuadrada", 1f), Forma("Estado o historia", 9f / 16), Forma("Publicación", 4f / 5),
    Forma("Horizontal", 16f / 9), Forma("Para imprimir", 3f / 2),
)

private val colores = listOf(
    Color.White, Color.Black, Color(0xFFFF4D4D), Color(0xFFFFC93C), Color(0xFF3ECF8E), Color(0xFF3FA9F5), Color(0xFFFF7AC6),
)

private class Historia {
    var actual by mutableStateOf(Edicion())
    private var pasado by mutableStateOf(listOf(Edicion()))
    private var futuro by mutableStateOf(emptyList<Edicion>())
    val puedeDeshacer get() = pasado.size > 1
    val puedeRehacer get() = futuro.isNotEmpty()

    /** Un arrastre completo cuenta como un solo paso. */
    fun fijar() {
        if (actual == pasado.last()) return
        pasado = pasado + actual
        futuro = emptyList()
    }

    fun cambiar(e: Edicion) {
        actual = e
        fijar()
    }

    fun deshacer() {
        if (!puedeDeshacer) return
        futuro = futuro + pasado.last()
        pasado = pasado.dropLast(1)
        actual = pasado.last()
    }

    fun rehacer() {
        val e = futuro.lastOrNull() ?: return
        futuro = futuro.dropLast(1)
        pasado = pasado + e
        actual = e
    }
}

// ---------- Elegir la foto ----------

@Composable
fun ElegirParaEditar(medios: List<Medio>, volver: () -> Unit, elegir: (Medio) -> Unit) {
    val fotos = remember(medios) { medios.filter { !it.esVideo }.sortedByDescending { it.momento } }
    Marco("Elige una foto", volver) { relleno ->
        if (fotos.isEmpty()) Vacio(relleno, "No hay fotos")
        else LazyVerticalGrid(
            GridCells.Adaptive(110.dp),
            Modifier.fillMaxSize().padding(relleno),
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(fotos, key = { it.id }) { m ->
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).clickable { elegir(m) },
                ) { Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop) }
            }
        }
    }
}

// ---------- Editor ----------

@Composable
fun Editor(m: Medio, alGuardar: () -> Unit, cerrar: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val h = remember(m.id) { Historia() }
    val e = h.actual
    var pestana by remember { mutableStateOf(Pestana.Mejorar) }
    var antes by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var guardada by remember { mutableStateOf<Uri?>(null) }
    var ultimaGuardada by remember { mutableStateOf(Edicion()) }
    var vista by remember { mutableStateOf<ImageBitmap?>(null) }
    var fallo by remember { mutableStateOf(false) }

    // Controles de cada herramienta
    var perilla by remember { mutableIntStateOf(0) }
    var forma by remember { mutableIntStateOf(0) }
    var tamano by remember { mutableFloatStateOf(.35f) }
    var color by remember { mutableStateOf(colores[2]) }
    var elegido by remember { mutableStateOf<Int?>(null) }
    var escribiendo by remember { mutableStateOf<Letrero?>(null) }
    var trazoVivo by remember { mutableStateOf<List<Offset>>(emptyList()) }

    val taller by produceState<Taller?>(null, m.id) {
        value = withContext(Dispatchers.IO) {
            try {
                Taller(Taller.abrir(c, m.uri, 1_300_000))
            } catch (x: Exception) {
                fallo = true
                null
            }
        }
    }
    val t = taller
    LaunchedEffect(t) {
        if (t == null) return@LaunchedEffect
        snapshotFlow { Triple(h.actual, pestana == Pestana.Recortar, antes) }.conflate().collect { (ed, entera, a) ->
            vista = withContext(Dispatchers.Default) {
                t.aplicar(if (a) ed.soloEncuadre() else ed, recortar = !entera).asImageBitmap()
            }
        }
    }

    fun intentarSalir() {
        if (h.actual != ultimaGuardada) salir = true else cerrar()
    }
    BackHandler { if (!guardando) intentarSalir() }

    fun guardar() {
        guardando = true
        val ed = h.actual
        alcance.launch {
            try {
                guardada = Taller.guardar(c, m, ed)
                ultimaGuardada = ed
                alGuardar()
            } catch (x: Exception) {
                Toast.makeText(c, x.message ?: "No pude guardar la foto", Toast.LENGTH_LONG).show()
            } catch (x: OutOfMemoryError) {
                Toast.makeText(c, "No alcanzó la memoria. Cierra otras apps e intenta de nuevo", Toast.LENGTH_LONG).show()
            }
            guardando = false
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { intentarSalir() }) { Text("Salir") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { h.deshacer() }, enabled = h.puedeDeshacer) { Text("Deshacer") }
                TextButton(onClick = { h.rehacer() }, enabled = h.puedeRehacer) { Text("Rehacer") }
                Button(onClick = { guardar() }, enabled = e != ultimaGuardada && !guardando) { Text("Guardar") }
            }
            if (t == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (fallo) Text("No pude abrir esta foto") else CircularProgressIndicator()
                }
                return@Column
            }

            Lienzo(
                h, t, vista, pestana, formas[forma].proporcion, tamano, color, trazoVivo, elegido,
                Modifier.weight(1f).fillMaxWidth(),
                alTrazo = { trazoVivo = it },
                alElegir = { elegido = it },
                alAviso = { Toast.makeText(c, it, Toast.LENGTH_SHORT).show() },
            )
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Mantén presionado para ver el antes",
                    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                antes = true
                                tryAwaitRelease()
                                antes = false
                            })
                        }.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Column(
                Modifier.fillMaxWidth().height(158.dp).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                when (pestana) {
                    Pestana.Mejorar -> PanelMejorar(h, t)
                    Pestana.Filtros -> PanelFiltros(h, t)
                    Pestana.Ajustar -> PanelAjustar(h, perilla) { perilla = it }
                    Pestana.Recortar -> PanelRecortar(h, t, forma) { forma = it }
                    Pestana.Manchas -> PanelPincel(
                        "Toca un grano, una mancha o un objeto pequeño y se borra. Acerca con dos dedos.",
                        tamano, { tamano = it }, null, {},
                    )
                    Pestana.Tapar -> PanelPincel(
                        "Pasa el dedo sobre una cara, una placa o un dato que no quieras mostrar.",
                        tamano, { tamano = it }, null, {},
                    )
                    Pestana.Dibujar -> PanelPincel(
                        "Dibuja con el dedo. Con dos dedos acercas.", tamano, { tamano = it }, color, { color = it },
                    )
                    Pestana.Texto -> PanelTexto(h, elegido, { elegido = it }) { escribiendo = it }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pestana.entries.forEach { p -> FilterChip(pestana == p, { pestana = p }, { Text(p.texto) }) }
            }
        }

        if (guardando) Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .7f)).clickable(enabled = false) {},
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Guardando en buena calidad…", color = Color.White)
            }
        }
    }

    escribiendo?.let { l ->
        DialogoTexto(l, { escribiendo = null }) { texto ->
            escribiendo = null
            val otros = h.actual.letreros.filter { it.id != l.id }
            if (texto.isBlank()) {
                h.cambiar(h.actual.copy(letreros = otros))
                elegido = null
            } else {
                h.cambiar(h.actual.copy(letreros = otros + l.copy(texto = texto.trim())))
                elegido = l.id
            }
        }
    }
    if (salir) AlertDialog(
        onDismissRequest = { salir = false },
        title = { Text("¿Salir sin guardar?") },
        text = { Text("Se pierden los cambios. La foto original queda igual.") },
        confirmButton = { TextButton(onClick = cerrar) { Text("Salir", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { salir = false }) { Text("Seguir editando") } },
    )
    guardada?.let { uri ->
        AlertDialog(
            onDismissRequest = { guardada = null },
            title = { Text("Foto guardada") },
            text = { Text("Quedó como una copia en tu galería. La original no cambió.") },
            confirmButton = {
                TextButton(onClick = {
                    val envio = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    envio.clipData = android.content.ClipData.newRawUri("", uri)
                    abrir(c, Intent.createChooser(envio, null), "No pude compartir la foto")
                }) { Text("Compartir") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { guardada = null }) { Text("Seguir editando") }
                    TextButton(onClick = cerrar) { Text("Listo") }
                }
            },
        )
    }
}

// ---------- La foto y los gestos ----------

@Composable
private fun Lienzo(
    h: Historia, t: Taller, vista: ImageBitmap?, pestana: Pestana, proporcion: Float?, tamano: Float, color: Color,
    vivo: List<Offset>, elegido: Int?, modifier: Modifier,
    alTrazo: (List<Offset>) -> Unit, alElegir: (Int?) -> Unit, alAviso: (String) -> Unit,
) {
    val alcance = rememberCoroutineScope()
    val zoom = remember { Zoom() }
    var caja by remember { mutableStateOf(IntSize.Zero) }
    val d = LocalDensity.current
    val radio = with(d) { (6 + tamano * 34).dp.toPx() }
    val margen = with(d) { 18.dp.toPx() }
    val cerca = with(d) { 40.dp.toPx() }
    val recortando = pestana == Pestana.Recortar
    LaunchedEffect(recortando) {
        if (recortando) {
            zoom.escala = 1f
            zoom.corrida = Offset.Zero
        }
    }

    val b = t.original
    fun encuadre() = encuadrar(b.width, b.height, h.actual, !recortando)

    /** Dónde queda la foto dentro de la caja, sin zoom. */
    fun lugar(q: Encuadre): Rect {
        val s = min((caja.width - 2 * margen) / q.ancho, (caja.height - 2 * margen) / q.alto)
        val w = q.ancho * s
        val a = q.alto * s
        return Rect(Offset((caja.width - w) / 2, (caja.height - a) / 2), Size(w, a))
    }

    /** De un punto de la pantalla a fracciones de la foto original. */
    fun aFoto(p: Offset): Offset {
        val q = encuadre()
        val l = lugar(q)
        val centro = Offset(caja.width / 2f, caja.height / 2f)
        val z = (p - centro - zoom.corrida) / zoom.escala + centro
        val v = floatArrayOf((z.x - l.left) * q.ancho / l.width, (z.y - l.top) * q.alto / l.height)
        Matrix().also { q.matriz.invert(it) }.mapPoints(v)
        return Offset(v[0] / b.width, v[1] / b.height)
    }

    /** Un largo en pantalla, como fracción del ancho original. */
    fun largo(px: Float): Float {
        val q = encuadre()
        return px * q.ancho / lugar(q).width / zoom.escala / q.escala / b.width
    }

    fun quitar(p: Offset) {
        val f = aFoto(p)
        if (f.x !in 0f..1f || f.y !in 0f..1f) return
        val r = largo(radio)
        val ed = h.actual
        alcance.launch {
            val nuevo = withContext(Dispatchers.Default) {
                val base = t.baseActual(ed)
                val rp = max(3, (r * base.width).roundToInt())
                val cx = (f.x * base.width).roundToInt()
                val cy = (f.y * base.height).roundToInt()
                val m = rp * 7
                val x0 = max(0, cx - m)
                val y0 = max(0, cy - m)
                val w = min(base.width, cx + m) - x0
                val a = min(base.height, cy + m) - y0
                if (w <= 0 || a <= 0) return@withContext null
                val px = IntArray(w * a)
                base.getPixels(px, 0, w, x0, y0, w, a)
                Revelado.buscarParche(px, w, a, cx - x0, cy - y0, rp)?.let { (dx, dy) ->
                    Retoque(f.x, f.y, r, dx.toFloat() / base.width, dy.toFloat() / base.width)
                }
            }
            if (nuevo == null) alAviso("Prueba con un tamaño más pequeño")
            else h.cambiar(h.actual.copy(retoques = h.actual.retoques + nuevo))
        }
    }

    // Los gestos leen siempre lo último sin reiniciarse a mitad de un arrastre.
    val alSoltar by rememberUpdatedState<(List<Offset>) -> Unit> { puntos ->
        when (pestana) {
            Pestana.Manchas -> puntos.lastOrNull()?.let { quitar(it) }
            Pestana.Tapar -> if (puntos.isNotEmpty()) h.cambiar(
                h.actual.copy(tapados = h.actual.tapados + Trazo(puntos.map { aFoto(it) }, largo(radio * 2), 0)),
            )
            Pestana.Dibujar -> if (puntos.isNotEmpty()) h.cambiar(
                h.actual.copy(
                    trazos = h.actual.trazos + Trazo(puntos.map { aFoto(it) }, largo(radio), color.toArgb()),
                ),
            )
            else -> h.fijar()
        }
    }
    val fijaProporcion by rememberUpdatedState(proporcion)

    Box(
        modifier.clipToBounds().onSizeChanged { caja = it }.pointerInput(pestana, t) {
            awaitEachGesture {
                val primero = awaitFirstDown()
                val inicio = primero.position
                var varios = false
                val puntos = mutableListOf(inicio)
                val traza = pestana == Pestana.Tapar || pestana == Pestana.Dibujar

                // Qué se agarró: una esquina del recorte, el recorte entero o un texto.
                val q0 = encuadre()
                val l0 = lugar(q0)
                val r0 = h.actual.recorte
                val esquina = if (!recortando) -1 else (0..3).minByOrNull { k ->
                    val x = l0.left + l0.width * (if (k % 2 == 0) r0.x0 else r0.x1)
                    val y = l0.top + l0.height * (if (k < 2) r0.y0 else r0.y1)
                    (Offset(x, y) - inicio).getDistance()
                }!!.takeIf { k ->
                    val x = l0.left + l0.width * (if (k % 2 == 0) r0.x0 else r0.x1)
                    val y = l0.top + l0.height * (if (k < 2) r0.y0 else r0.y1)
                    (Offset(x, y) - inicio).getDistance() < cerca * 1.3f
                } ?: -1
                val toque = aFoto(inicio)
                val letrero = if (pestana != Pestana.Texto) null else h.actual.letreros.minByOrNull {
                    (Offset(it.x - toque.x, (it.y - toque.y) * b.height / b.width)).getDistance()
                }
                if (letrero != null) alElegir(letrero.id)
                if (traza) alTrazo(puntos.toList())

                while (true) {
                    val ev = awaitPointerEvent()
                    val abajo = ev.changes.filter { it.pressed }
                    if (abajo.isEmpty()) break
                    if (abajo.size > 1 && !recortando) {
                        varios = true
                        alTrazo(emptyList())
                        zoom.mover(ev.calculatePan(), ev.calculateZoom(), size.width.toFloat(), size.height.toFloat())
                    } else if (!varios) {
                        val p = abajo.first().position
                        if (abajo.first().positionChanged()) {
                            puntos += p
                            when {
                                traza -> alTrazo(puntos.toList())
                                recortando && esquina >= 0 -> h.actual = h.actual.copy(
                                    recorte = r0.estirar(
                                        esquina, (p.x - l0.left) / l0.width, (p.y - l0.top) / l0.height,
                                        fijaProporcion?.let { it / (q0.ancho / q0.alto) },
                                    ),
                                )
                                recortando -> h.actual = h.actual.copy(
                                    recorte = r0.mover((p.x - inicio.x) / l0.width, (p.y - inicio.y) / l0.height),
                                )
                                letrero != null -> {
                                    val f = aFoto(p) - toque
                                    h.actual = h.actual.copy(
                                        letreros = h.actual.letreros.map {
                                            if (it.id != letrero.id) it
                                            else letrero.copy(
                                                x = (letrero.x + f.x).coerceIn(0f, 1f), y = (letrero.y + f.y).coerceIn(0f, 1f),
                                            )
                                        },
                                    )
                                }
                                // Sin herramienta que use el dedo, un dedo mueve la foto ampliada.
                                pestana != Pestana.Manchas -> zoom.mover(
                                    ev.calculatePan(), 1f, size.width.toFloat(), size.height.toFloat(),
                                )
                            }
                        }
                    }
                    ev.changes.forEach { it.consume() }
                }
                alTrazo(emptyList())
                if (varios) h.fijar() else alSoltar(puntos)
            }
        },
    ) {
        if (vista != null) Image(
            vista, "Foto en edición",
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.escala
                scaleY = zoom.escala
                translationX = zoom.corrida.x
                translationY = zoom.corrida.y
            }.padding(18.dp),
            contentScale = ContentScale.Fit,
        )
        if (caja != IntSize.Zero) Canvas(Modifier.fillMaxSize()) {
            if (recortando) {
                val l = lugar(encuadre())
                val r = h.actual.recorte
                val z = Rect(
                    l.left + r.x0 * l.width, l.top + r.y0 * l.height, l.left + r.x1 * l.width, l.top + r.y1 * l.height,
                )
                val velo = Color.Black.copy(alpha = .6f)
                drawRect(velo, l.topLeft, Size(l.width, z.top - l.top))
                drawRect(velo, Offset(l.left, z.bottom), Size(l.width, l.bottom - z.bottom))
                drawRect(velo, Offset(l.left, z.top), Size(z.left - l.left, z.height))
                drawRect(velo, Offset(z.right, z.top), Size(l.right - z.right, z.height))
                for (k in 1..2) {
                    val x = z.left + z.width * k / 3
                    val y = z.top + z.height * k / 3
                    drawLine(Color.White.copy(alpha = .4f), Offset(x, z.top), Offset(x, z.bottom))
                    drawLine(Color.White.copy(alpha = .4f), Offset(z.left, y), Offset(z.right, y))
                }
                drawRect(Color.White, z.topLeft, z.size, style = Stroke(1.5.dp.toPx()))
                for (o in listOf(z.topLeft, z.topRight, z.bottomLeft, z.bottomRight)) {
                    drawCircle(Color.White, 9.dp.toPx(), o)
                }
            }
            if (vivo.isNotEmpty()) {
                val camino = Path().apply {
                    moveTo(vivo[0].x, vivo[0].y)
                    vivo.drop(1).forEach { lineTo(it.x, it.y) }
                    if (vivo.size == 1) lineTo(vivo[0].x + .1f, vivo[0].y)
                }
                val tapa = pestana == Pestana.Tapar
                drawPath(
                    camino, if (tapa) Color.White.copy(alpha = .55f) else color,
                    style = Stroke(if (tapa) radio * 2 else radio, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

// ---------- Paneles ----------

@Composable
private fun PanelMejorar(h: Historia, t: Taller) {
    val alcance = rememberCoroutineScope()
    val e = h.actual
    if (e.auto == null) {
        Apagado("La app mira la foto y corrige sola la luz, el color y la nitidez.")
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                alcance.launch {
                    val a = withContext(Dispatchers.Default) {
                        val chica = Bitmap.createScaledBitmap(
                            t.baseActual(h.actual), 160, max(1, 160 * t.original.height / t.original.width), true,
                        )
                        val p = IntArray(chica.width * chica.height)
                        chica.getPixels(p, 0, chica.width, 0, 0, chica.width, chica.height)
                        Revelado.automatico(p)
                    }
                    h.cambiar(h.actual.copy(auto = a, fuerzaAuto = 1f))
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text("Mejorar foto", style = MaterialTheme.typography.titleMedium) }
    } else {
        Deslizador("Cuánto mejorar", e.fuerzaAuto, 0f..1.5f, "Si se ve exagerada, bájalo", { h.fijar() }) {
            h.actual = h.actual.copy(fuerzaAuto = it)
        }
        TextButton(onClick = { h.cambiar(h.actual.copy(auto = null)) }) { Text("Quitar la mejora") }
    }
}

@Composable
private fun PanelFiltros(h: Historia, t: Taller) {
    val e = h.actual
    val muestras by produceState<Map<Filtro, ImageBitmap>>(emptyMap(), e.auto, e.ajustes, e.giros, e.espejo) {
        value = withContext(Dispatchers.Default) {
            val b = t.original
            val k = 180f / max(b.width, b.height)
            val chico = Taller(
                Bitmap.createScaledBitmap(b, max(1, (b.width * k).toInt()), max(1, (b.height * k).toInt()), true),
            )
            Filtro.entries.associateWith { f ->
                chico.aplicar(
                    Edicion(
                        auto = e.auto, fuerzaAuto = e.fuerzaAuto, ajustes = e.ajustes, giros = e.giros,
                        espejo = e.espejo, filtro = f,
                    ),
                ).asImageBitmap()
            }
        }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(Filtro.entries, key = { it.name }) { f ->
            val si = e.filtro == f
            Column(
                Modifier.width(74.dp).clickable { h.cambiar(h.actual.copy(filtro = f)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(70.dp).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            if (si) 3.dp else 0.dp,
                            if (si) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp),
                        ),
                ) { muestras[f]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                Text(
                    f.texto, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (si) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
    if (e.filtro != Filtro.Original) Deslizador("Fuerza", e.fuerzaFiltro, 0f..1f, null, { h.fijar() }) {
        h.actual = h.actual.copy(fuerzaFiltro = it)
    }
}

@Composable
private fun PanelAjustar(h: Historia, cual: Int, elegir: (Int) -> Unit) {
    val e = h.actual
    val p = perillas[cual]
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        perillas.forEachIndexed { i, x ->
            // El punto recuerda cuáles ya se movieron.
            FilterChip(cual == i, { elegir(i) }, { Text(x.nombre + if (x.leer(e.ajustes) != 0f) " •" else "") })
        }
    }
    Deslizador(p.nombre, p.leer(e.ajustes), (if (p.desdeCero) 0f else -1f)..1f, p.ayuda, { h.fijar() }) { v ->
        // Cerca del centro se pega al cero, para poder volver sin afinar el pulso.
        h.actual = h.actual.copy(ajustes = p.poner(h.actual.ajustes, if (abs(v) < .04f) 0f else v))
    }
}

@Composable
private fun PanelRecortar(h: Historia, t: Taller, cual: Int, elegir: (Int) -> Unit) {
    val e = h.actual
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(false, {
            // Con la foto en espejo, girar a la derecha en pantalla es girar al revés por dentro.
            val g = (h.actual.giros + if (h.actual.espejo) 3 else 1) % 4
            h.cambiar(h.actual.copy(giros = g, recorte = Marco01()))
            elegir(0)
        }, { Text("Girar") })
        FilterChip(e.espejo, {
            val r = h.actual.recorte
            h.cambiar(
                h.actual.copy(
                    espejo = !h.actual.espejo, grados = -h.actual.grados, recorte = Marco01(1 - r.x1, r.y0, 1 - r.x0, r.y1),
                ),
            )
        }, { Text("Espejo") })
        formas.forEachIndexed { i, f ->
            FilterChip(cual == i, {
                elegir(i)
                val q = encuadrar(t.original.width, t.original.height, h.actual, false)
                h.cambiar(
                    h.actual.copy(recorte = f.proporcion?.let { Marco01.centrado(it / (q.ancho / q.alto)) } ?: Marco01()),
                )
            }, { Text(f.nombre) })
        }
    }
    Deslizador("Enderezar", e.grados, -20f..20f, "Para cuando el horizonte quedó torcido", { h.fijar() }) { v ->
        h.actual = h.actual.copy(grados = if (abs(v) < .4f) 0f else v)
    }
}

@Composable
private fun PanelPincel(ayuda: String, tamano: Float, cambiar: (Float) -> Unit, color: Color?, elegir: (Color) -> Unit) {
    Apagado(ayuda)
    if (color != null) Paleta(color, elegir)
    Deslizador("Tamaño", tamano, 0f..1f, null, {}, cambiar)
}

@Composable
private fun PanelTexto(h: Historia, elegido: Int?, elegir: (Int?) -> Unit, escribir: (Letrero) -> Unit) {
    val e = h.actual
    val l = e.letreros.firstOrNull { it.id == elegido }
    fun poner(n: Letrero, fijar: Boolean) {
        h.actual = h.actual.copy(letreros = h.actual.letreros.map { if (it.id == n.id) n else it })
        if (fijar) h.fijar()
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(false, {
            val r = e.recorte
            escribir(Letrero((e.letreros.maxOfOrNull { it.id } ?: 0) + 1, "", (r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2))
        }, { Text("Agregar texto") })
        if (l != null) {
            FilterChip(false, { escribir(l) }, { Text("Cambiar") })
            FilterChip(l.fondo, { poner(l.copy(fondo = !l.fondo), true) }, { Text("Con fondo") })
            FilterChip(false, {
                h.cambiar(h.actual.copy(letreros = h.actual.letreros.filter { it.id != l.id }))
                elegir(null)
            }, { Text("Quitar") })
        }
    }
    if (l == null) {
        Apagado(if (e.letreros.isEmpty()) "También puedes poner emojis." else "Toca un texto para cambiarlo o moverlo.")
    } else {
        Paleta(Color(l.color)) { poner(l.copy(color = it.toArgb()), true) }
        Deslizador("Tamaño", l.tam, .03f..(.25f), null, { h.fijar() }) { poner(l.copy(tam = it), false) }
    }
}

@Composable
private fun Paleta(actual: Color, elegir: (Color) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        colores.forEach { x ->
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(x)
                    .border(
                        if (x == actual) 3.dp else 1.dp,
                        if (x == actual) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape,
                    ).clickable { elegir(x) },
            )
        }
    }
}

@Composable
private fun Deslizador(
    nombre: String, valor: Float, rango: ClosedFloatingPointRange<Float>, ayuda: String?, alSoltar: () -> Unit,
    cambiar: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(nombre, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(
                if (rango.endInclusive > 2) "%.1f°".format(valor)
                else "${((valor - if (rango.start > 0) rango.start else 0f) / (rango.endInclusive - max(0f, rango.start)) * 100).roundToInt()}",
            )
        }
        Slider(valor.coerceIn(rango), cambiar, Modifier.height(36.dp), valueRange = rango, onValueChangeFinished = alSoltar)
        if (ayuda != null) Apagado(ayuda)
    }
}

@Composable
private fun DialogoTexto(l: Letrero, cerrar: () -> Unit, listo: (String) -> Unit) {
    var texto by remember { mutableStateOf(l.texto) }
    AlertDialog(
        onDismissRequest = cerrar,
        modifier = Modifier.imePadding(),
        title = { Text("Texto") },
        text = { OutlinedTextField(texto, { texto = it }, placeholder = { Text("Escribe aquí") }, maxLines = 4) },
        confirmButton = { TextButton(onClick = { listo(texto) }) { Text("Listo") } },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } },
    )
}
