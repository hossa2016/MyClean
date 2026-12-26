package com.hossa.limpiafotos

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.selection.selectable
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Pestana(val texto: String, val icono: ImageVector) {
    Mejorar("Mejorar", Iconos.magia), Filtros("Filtros", Iconos.filtros), Ajustar("Ajustar", Iconos.ajustar),
    Recortar("Recortar", Iconos.recortar), Manchas("Manchas", Iconos.borrador), Tapar("Tapar", Iconos.tapar),
    Texto("Texto", Iconos.texto), Dibujar("Dibujar", Iconos.lapiz),
}

private class Perilla(
    val nombre: String, val icono: ImageVector, val ayuda: String, val desdeCero: Boolean,
    val leer: (Ajustes) -> Float, val poner: (Ajustes, Float) -> Ajustes,
)

private val perillas = listOf(
    Perilla("Luz", Iconos.luz, "Aclara u oscurece toda la foto", false, { it.luz }, { a, v -> a.copy(luz = v) }),
    Perilla("Contraste", Iconos.contraste, "Separa más lo claro de lo oscuro", false, { it.contraste }, { a, v -> a.copy(contraste = v) }),
    Perilla("Zonas oscuras", Iconos.luna, "Deja ver lo que quedó en sombra", false, { it.sombras }, { a, v -> a.copy(sombras = v) }),
    Perilla("Zonas claras", Iconos.nube, "Bájalo si el cielo quedó muy blanco", false, { it.luces }, { a, v -> a.copy(luces = v) }),
    Perilla("Color", Iconos.gota, "Colores más vivos, o más apagados", false, { it.color }, { a, v -> a.copy(color = v) }),
    Perilla("Calidez", Iconos.calor, "Izquierda azulado, derecha amarillo", false, { it.calidez }, { a, v -> a.copy(calidez = v) }),
    Perilla("Nitidez", Iconos.nitidez, "Marca los detalles. Mucho se ve artificial", true, { it.nitidez }, { a, v -> a.copy(nitidez = v) }),
    Perilla("Bordes oscuros", Iconos.bordes, "Lleva la mirada al centro", true, { it.bordes }, { a, v -> a.copy(bordes = v) }),
    Perilla("Efecto lavado", Iconos.olas, "Aspecto suave, de foto vieja", true, { it.desvanecer }, { a, v -> a.copy(desvanecer = v) }),
)

private class Forma(val nombre: String, val proporcion: Float?)

private val formas = listOf(
    Forma("Libre", null), Forma("Cuadrada", 1f), Forma("Estado o historia", 9f / 16), Forma("Publicación", 4f / 5),
    Forma("Horizontal", 16f / 9), Forma("Para imprimir", 3f / 2),
)

private val colores = listOf(
    Color.White, Color.Black, Color(0xFFFF4D4D), Color(0xFFFFC93C), Color(0xFF3ECF8E), Color(0xFF3FA9F5), Color(0xFFFF7AC6),
)

private val nombres = colores.zip(listOf("Blanco", "Negro", "Rojo", "Amarillo", "Verde", "Azul", "Rosado")).toMap()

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
            Modifier.fillMaxSize().padding(relleno.soloArriba()),
            contentPadding = relleno.alFondo(6.dp, 6.dp),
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
    var compartiendo by remember { mutableStateOf<Uri?>(null) }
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
    var previa by remember { mutableStateOf<ImageBitmap?>(null) }
    val barrido = remember { Animatable(0f) }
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
    AvisarSiSale("los cambios de la foto", h.actual != ultimaGuardada || guardando)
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

    // Al mejorar, un brillo recorre la foto y va dejando ver el resultado.
    LaunchedEffect(previa) {
        if (previa == null) return@LaunchedEffect
        barrido.snapTo(0f)
        delay(220)
        barrido.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        previa = null
    }

    Box(Modifier.fillMaxSize()) {
        // La propia foto, muy difuminada, ilumina el fondo.
        // Una versión diminuta, calculada una vez: difuminar la foto entera en cada cambio frena los controles.
        val luz = remember(t, vista == null) {
            vista?.asAndroidBitmap()?.let { b ->
                val k = 64f / maxOf(b.width, b.height)
                android.graphics.Bitmap.createScaledBitmap(
                    b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true,
                ).asImageBitmap()
            }
        }
        if (luz != null && Build.VERSION.SDK_INT >= 31) {
            Image(
                luz, null,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1.3f
                    scaleY = 1.3f
                }.blur(70.dp),
                contentScale = ContentScale.Crop, alpha = .50f,
            )
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = .45f)))
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BotonIcono(Iconos.cerrar, "Salir", { intentarSalir() })
                Spacer(Modifier.weight(1f))
                BotonIcono(Iconos.deshacer, "Deshacer", { h.deshacer() }, enabled = h.puedeDeshacer)
                BotonIcono(Iconos.rehacer, "Rehacer", { h.rehacer() }, enabled = h.puedeRehacer)
                LetraContenida(1.3f) {
                    Button(onClick = { guardar() }, enabled = e != ultimaGuardada && !guardando) {
                        Text("Guardar", maxLines = 1, softWrap = false)
                    }
                }
            }
            if (t == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (fallo) Text("No pude abrir esta foto") else CircularProgressIndicator()
                }
                return@Column
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Lienzo(
                    h, t, vista, previa, { barrido.value }, pestana, formas[forma].proporcion, tamano, color, trazoVivo,
                    Modifier.fillMaxSize(),
                    alTrazo = { trazoVivo = it },
                    alElegir = { elegido = it },
                    alAviso = { Toast.makeText(c, it, Toast.LENGTH_SHORT).show() },
                )
                if (e != Edicion() && pestana != Pestana.Recortar) Box(
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).size(50.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = .45f)).cristal(CircleShape)
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                antes = true
                                tryAwaitRelease()
                                antes = false
                            })
                        }.semantics { contentDescription = "Mantén presionado para ver el antes" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Iconos.comparar, null, Modifier.size(25.dp), tint = Color.White) }
                if (antes) Text(
                    "Antes",
                    Modifier.align(Alignment.TopCenter).padding(12.dp).background(Color.Black.copy(alpha = .6f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    color = Color.White, fontWeight = FontWeight.SemiBold,
                )
            }

            // Panel de cristal con la herramienta y, debajo, la barra para cambiarla.
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                    .cristal(RoundedCornerShape(32.dp)).animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            ) {
                AnimatedContent(
                    pestana, label = "panel",
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                ) { p ->
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(start = 16.dp, end = 16.dp, top = 14.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        when (p) {
                            Pestana.Mejorar -> PanelMejorar(h, t) { previa = vista }
                            Pestana.Filtros -> PanelFiltros(h, t)
                            Pestana.Ajustar -> PanelAjustar(h, perilla) { perilla = it }
                            Pestana.Recortar -> PanelRecortar(h, t, forma) { forma = it }
                            Pestana.Manchas -> PanelPincel("Toca un grano o una mancha y desaparece", tamano, { tamano = it }, null, {})
                            Pestana.Tapar -> PanelPincel("Pasa el dedo sobre una cara, placa o dato", tamano, { tamano = it }, null, {})
                            Pestana.Dibujar -> PanelPincel(null, tamano, { tamano = it }, color, { color = it })
                            Pestana.Texto -> PanelTexto(h, elegido, { elegido = it }) { escribiendo = it }
                        }
                    }
                }
                Herramientas(pestana) { pestana = it }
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
        confirmButton = { TextButton(onClick = cerrar, colors = textoRojo()) { Text("Salir") } },
        dismissButton = { TextButton(onClick = { salir = false }) { Text("Seguir editando") } },
    )
    compartiendo?.let { uri ->
        Compartir(
            listOf(recienCreado(uri, m.nombre.substringBeforeLast('.') + Taller.MARCA + ".jpg", false)),
            { Toast.makeText(c, it, Toast.LENGTH_LONG).show() },
        ) { compartiendo = null }
    }
    guardada?.let { uri ->
        AlertDialog(
            onDismissRequest = { guardada = null },
            title = { Text("Foto guardada") },
            text = { Text("Quedó como una copia en tu galería. La original no cambió.") },
            confirmButton = { Button(onClick = cerrar) { Text("Listo") } },
            dismissButton = {
                TextButton(onClick = { guardada = null }) { Text("Seguir editando") }
                TextButton(onClick = { compartiendo = uri }) { Text("Compartir") }
            },
        )
    }
}

// ---------- La foto y los gestos ----------

@Composable
private fun Lienzo(
    h: Historia, t: Taller, vista: ImageBitmap?, previa: ImageBitmap?, barrido: () -> Float, pestana: Pestana,
    proporcion: Float?, tamano: Float, color: Color, vivo: List<Offset>, modifier: Modifier,
    alTrazo: (List<Offset>) -> Unit, alElegir: (Int?) -> Unit, alAviso: (String) -> Unit,
) {
    val alcance = rememberCoroutineScope()
    val zoom = remember { Zoom() }
    var caja by remember { mutableStateOf(IntSize.Zero) }
    val d = LocalDensity.current
    val radio = with(d) { (6 + tamano * 34).dp.toPx() }
    val margen = with(d) { 14.dp.toPx() }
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
        modifier.clipToBounds().then(if (recortando) Modifier.systemGestureExclusion() else Modifier)
            .onSizeChanged { caja = it }.pointerInput(pestana, t) {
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
        val capa = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.escala
            scaleY = zoom.escala
            translationX = zoom.corrida.x
            translationY = zoom.corrida.y
        }.padding(14.dp).drawWithContent {
            if (recortando) {
                drawContent()
            } else {
                val l = lugar(encuadre()).translate(Offset(-margen, -margen))
                clipPath(Path().apply { addRoundRect(RoundRect(l, CornerRadius(20.dp.toPx()))) }) {
                    this@drawWithContent.drawContent()
                }
            }
        }
        val brillo = MaterialTheme.colorScheme.primary
        if (previa != null) Image(previa, null, capa, contentScale = ContentScale.Fit)
        if (vista != null) Image(
            vista, "Foto en edición",
            if (previa == null) capa else capa.drawWithContent {
                val l = lugar(encuadre())
                val x = l.left - margen + l.width * barrido()
                clipRect(right = x) { this@drawWithContent.drawContent() }
                val y = l.top - margen
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, brillo.copy(alpha = .55f)), x - 60.dp.toPx(), x),
                    Offset(max(l.left - margen, x - 60.dp.toPx()), y), Size(min(60.dp.toPx(), x - l.left + margen), l.height),
                )
                drawRect(Color.White, Offset(x - 1.dp.toPx(), y), Size(2.dp.toPx(), l.height))
            },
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
private fun Herramientas(actual: Pestana, elegir: (Pestana) -> Unit) {
    val lista = rememberLazyListState()
    // La herramienta elegida se acomoda para que se vean sus vecinas.
    LaunchedEffect(actual) { lista.animateScrollToItem(max(0, actual.ordinal - 2)) }
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), lista,
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        items(Pestana.entries, key = { it.name }) { p ->
            Circulo(p.icono, p.texto, p == actual, Modifier.width(76.dp)) { elegir(p) }
        }
    }
}

/** Icono en un círculo con su nombre; el elegido se llena de color y crece un poco. */
@Composable
private fun Circulo(icono: ImageVector, texto: String, elegido: Boolean, modifier: Modifier, tocar: () -> Unit) {
    val crece by animateFloatAsState(if (elegido) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "circulo")
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).selectable(elegido, role = Role.Tab, onClick = tocar).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = crece
                scaleY = crece
            }.size(46.dp).then(
                if (elegido) Modifier.shadow(12.dp, CircleShape, spotColor = brillo()[1], ambientColor = brillo()[1])
                    .background(Brush.linearGradient(brillo()), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = .6f), CircleShape)
                else Modifier.background(MaterialTheme.colorScheme.onBackground.copy(alpha = .08f), CircleShape),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icono, null, Modifier.size(23.dp),
                tint = if (elegido) sobreMenta
                else MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(5.dp))
        LetraContenida {
            Text(
                texto, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, color = tinteElegido(elegido),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (elegido) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ColumnScope.PanelMejorar(h: Historia, t: Taller, alMejorar: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val e = h.actual
    if (e.auto == null) {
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
                    alMejorar()
                    h.cambiar(h.actual.copy(auto = a, fuerzaAuto = 1f))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Iconos.magia, null, Modifier.size(24.dp))
            Text("Mejorar foto")
        }
        Spacer(Modifier.height(10.dp))
        Apagado("Luz, color y nitidez con un toque", Modifier.align(Alignment.CenterHorizontally))
    } else {
        Deslizador("Cuánto mejorar", e.fuerzaAuto, 0f..2f, { h.fijar() }) { h.actual = h.actual.copy(fuerzaAuto = it) }
        TextButton(onClick = { h.cambiar(h.actual.copy(auto = null)) }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Quitar la mejora")
        }
    }
}

@Composable
private fun PanelFiltros(h: Historia, t: Taller) {
    val e = h.actual
    val muestras by produceState<Map<Filtro, ImageBitmap>>(emptyMap(), e.auto, e.ajustes, e.giros, e.espejo) {
        value = withContext(Dispatchers.Default) {
            val b = t.original
            val k = 240f / max(b.width, b.height)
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
    val forma = RoundedCornerShape(20.dp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(Filtro.entries, key = { it.name }) { f ->
            val si = e.filtro == f
            Box(
                Modifier.size(78.dp, 96.dp).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                    .selectable(si, role = Role.Tab) { h.cambiar(h.actual.copy(filtro = f)) }
                    .then(
                        if (si) Modifier.border(2.5.dp, Brush.linearGradient(brillo()), forma)
                        else Modifier.border(1.dp, Color.White.copy(alpha = .18f), forma),
                    ),
            ) {
                muestras[f]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                LetraContenida(1.1f) {
                    Text(
                        f.texto,
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .8f))))
                            .padding(start = 5.dp, end = 5.dp, top = 14.dp, bottom = 7.dp),
                        color = Color.White, maxLines = 2, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (si) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
    if (e.filtro != Filtro.Original) Deslizador("Fuerza", e.fuerzaFiltro, 0f..1f, { h.fijar() }) {
        h.actual = h.actual.copy(fuerzaFiltro = it)
    }
}

@Composable
private fun PanelAjustar(h: Historia, cual: Int, elegir: (Int) -> Unit) {
    val e = h.actual
    val p = perillas[cual]
    val tonos = brillo()
    val pista = MaterialTheme.colorScheme.onBackground.copy(alpha = .14f)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(perillas) { i, x ->
            val v = x.leer(e.ajustes)
            val si = i == cual
            // Cada control es un reloj: el arco muestra cuánto se movió y hacia qué lado.
            Box(
                Modifier.size(58.dp).clip(CircleShape).selectable(si, role = Role.Tab) { elegir(i) }
                    .semantics { contentDescription = x.nombre }
                    .drawBehind {
                        val g = 3.5.dp.toPx()
                        val m = Offset(g, g)
                        val lado = Size(size.width - 2 * g, size.height - 2 * g)
                        if (si) drawCircle(tonos[1].copy(alpha = .22f))
                        drawArc(pista, 0f, 360f, false, m, lado, style = Stroke(g))
                        if (v != 0f) drawArc(
                            Brush.linearGradient(tonos), -90f, 360f * v, false, m, lado,
                            style = Stroke(g, cap = StrokeCap.Round),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (si && v != 0f) LetraContenida(1.1f) {
                    Text("${(v * 100).roundToInt()}", color = tinteElegido(true), fontWeight = FontWeight.Bold)
                } else Icon(x.icono, null, Modifier.size(25.dp), tint = tinteElegido(si))
            }
        }
    }
    Deslizador(p.nombre, p.leer(e.ajustes), (if (p.desdeCero) 0f else -1f)..1f, { h.fijar() }) { v ->
        // Cerca del centro se pega al cero, para poder volver sin afinar el pulso.
        h.actual = h.actual.copy(ajustes = p.poner(h.actual.ajustes, if (abs(v) < .04f) 0f else v))
    }
    Apagado(p.ayuda)
}

@Composable
private fun PanelRecortar(h: Historia, t: Taller, cual: Int, elegir: (Int) -> Unit) {
    val e = h.actual
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Circulo(Iconos.girar, "Girar", false, Modifier.width(72.dp)) {
                // Con la foto en espejo, girar a la derecha en pantalla es girar al revés por dentro.
                val g = (h.actual.giros + if (h.actual.espejo) 3 else 1) % 4
                h.cambiar(h.actual.copy(giros = g, recorte = Marco01()))
                elegir(0)
            }
        }
        item {
            Circulo(Iconos.espejo, "Espejo", e.espejo, Modifier.width(72.dp)) {
                val r = h.actual.recorte
                h.cambiar(
                    h.actual.copy(
                        espejo = !h.actual.espejo, grados = -h.actual.grados,
                        recorte = Marco01(1 - r.x1, r.y0, 1 - r.x0, r.y1),
                    ),
                )
            }
        }
        itemsIndexed(formas) { i, f ->
            val si = cual == i
            val color = tinteElegido(si)
            Column(
                Modifier.width(80.dp).clip(RoundedCornerShape(20.dp)).selectable(si, role = Role.Tab) {
                    elegir(i)
                    val q = encuadrar(t.original.width, t.original.height, h.actual, false)
                    h.cambiar(
                        h.actual.copy(recorte = f.proporcion?.let { Marco01.centrado(it / (q.ancho / q.alto)) } ?: Marco01()),
                    )
                }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // El dibujo tiene la forma real del recorte.
                Canvas(Modifier.size(46.dp)) {
                    val p = f.proporcion ?: 1.15f
                    val lado = 32.dp.toPx()
                    val z = if (p >= 1) Size(lado, lado / p) else Size(lado * p, lado)
                    val o = Offset((size.width - z.width) / 2, (size.height - z.height) / 2)
                    val radio = CornerRadius(5.dp.toPx())
                    if (si) drawRoundRect(color.copy(alpha = .25f), o, z, radio)
                    drawRoundRect(
                        color, o, z, radio,
                        style = Stroke(
                            1.8.dp.toPx(),
                            pathEffect = if (f.proporcion == null) PathEffect.dashPathEffect(floatArrayOf(12f, 9f)) else null,
                        ),
                    )
                }
                Spacer(Modifier.height(5.dp))
                LetraContenida(1.1f) {
                    Text(
                        f.nombre, maxLines = 1, softWrap = false, color = color, style = MaterialTheme.typography.labelMedium,
                        overflow = TextOverflow.Ellipsis, fontWeight = if (si) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
    Deslizador("Enderezar", e.grados, -20f..20f, { h.fijar() }) { v ->
        h.actual = h.actual.copy(grados = if (abs(v) < .4f) 0f else v)
    }
}

@Composable
private fun PanelPincel(ayuda: String?, tamano: Float, cambiar: (Float) -> Unit, color: Color?, elegir: (Color) -> Unit) {
    if (ayuda != null) Apagado(ayuda)
    if (color != null) Paleta(color, elegir)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Slider(tamano, cambiar, Modifier.weight(1f), descripcion = "Tamaño")
        // Muestra del tamaño real del pincel.
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size((6 + tamano * 34).dp).background(color ?: MaterialTheme.colorScheme.primary, CircleShape)
                    .border(1.dp, Color.White.copy(alpha = .6f), CircleShape),
            )
        }
    }
}

@Composable
private fun ColumnScope.PanelTexto(h: Historia, elegido: Int?, elegir: (Int?) -> Unit, escribir: (Letrero) -> Unit) {
    val e = h.actual
    val l = e.letreros.firstOrNull { it.id == elegido }
    fun poner(n: Letrero, fijar: Boolean) {
        h.actual = h.actual.copy(letreros = h.actual.letreros.map { if (it.id == n.id) n else it })
        if (fijar) h.fijar()
    }
    val agregar = {
        val r = e.recorte
        escribir(Letrero((e.letreros.maxOfOrNull { it.id } ?: 0) + 1, "", (r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2))
    }
    if (l == null) {
        Button(onClick = agregar, modifier = Modifier.fillMaxWidth()) {
            Icon(Iconos.mas, null, Modifier.size(22.dp))
            Text("Agregar texto")
        }
        Spacer(Modifier.height(10.dp))
        Apagado(
            if (e.letreros.isEmpty()) "También puedes poner emojis" else "Toca un texto para cambiarlo o moverlo",
            Modifier.align(Alignment.CenterHorizontally),
        )
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Circulo(Iconos.mas, "Otro", false, Modifier.weight(1f)) { agregar() }
            Circulo(Iconos.lapiz, "Cambiar", false, Modifier.weight(1f)) { escribir(l) }
            Circulo(Iconos.fondo, "Fondo", l.fondo, Modifier.weight(1f)) { poner(l.copy(fondo = !l.fondo), true) }
            Circulo(Iconos.basura, "Quitar", false, Modifier.weight(1f)) {
                h.cambiar(h.actual.copy(letreros = h.actual.letreros.filter { it.id != l.id }))
                elegir(null)
            }
        }
        Paleta(Color(l.color)) { poner(l.copy(color = it.toArgb()), true) }
        Slider(
            l.tam, { poner(l.copy(tam = it), false) }, valueRange = .03f..(.25f), onValueChangeFinished = { h.fijar() },
            descripcion = "Tamaño",
        )
    }
}

@Composable
private fun Paleta(actual: Color, elegir: (Color) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        colores.forEach { x ->
            val si = x == actual
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .selectable(si, role = Role.RadioButton) { elegir(x) }.semantics { contentDescription = nombres[x] ?: "Color" }
                    .then(if (si) Modifier.border(2.dp, Brush.linearGradient(brillo()), CircleShape) else Modifier)
                    .padding(if (si) 5.dp else 3.dp).background(x, CircleShape)
                    .border(1.dp, Color.White.copy(alpha = .45f), CircleShape),
            )
        }
    }
}

@Composable
private fun Deslizador(
    nombre: String, valor: Float, rango: ClosedFloatingPointRange<Float>, alSoltar: () -> Unit, cambiar: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(nombre, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(
                if (rango.endInclusive > 2) "%.1f°".format(valor)
                else "${(valor / rango.endInclusive * 100).roundToInt()}",
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
            )
        }
        Slider(valor.coerceIn(rango), cambiar, valueRange = rango, onValueChangeFinished = alSoltar, descripcion = nombre)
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
