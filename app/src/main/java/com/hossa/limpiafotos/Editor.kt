package com.hossa.limpiafotos

import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Cuatro por grupo como mucho: así caben todas sin deslizar. */
private enum class Familia(val texto: String) { Basico("Básico"), Estilo("Estilo"), Retocar("Retocar"), Agregar("Agregar") }

private enum class Pestana(val texto: String, val icono: ImageVector, val familia: Familia) {
    Mejorar("Mejorar", Iconos.magia, Familia.Basico), Recortar("Recortar", Iconos.recortar, Familia.Basico),
    Ajustar("Ajustar", Iconos.ajustar, Familia.Basico), Zona("Zona", Iconos.zona, Familia.Basico),
    Filtros("Filtros", Iconos.filtros, Familia.Estilo), Efectos("Efectos", Iconos.destello, Familia.Estilo),
    Colores("Colores", Iconos.paleta, Familia.Estilo),
    Borrar("Borrar", Iconos.quitar, Familia.Retocar), Manchas("Manchas", Iconos.borrador, Familia.Retocar),
    Retrato("Retrato", Iconos.sonrisa, Familia.Retocar), Fondo("Fondo", Iconos.persona, Familia.Retocar),
    Texto("Texto", Iconos.texto, Familia.Agregar), Dibujar("Dibujar", Iconos.lapiz, Familia.Agregar), Tapar("Tapar", Iconos.tapar, Familia.Agregar),
}

private class Perilla<T>(
    val nombre: String, val icono: ImageVector, val ayuda: String, val desdeCero: Boolean,
    val leer: (T) -> Float, val poner: (T, Float) -> T,
)

private val perillasEfectos = listOf<Perilla<Efectos>>(
    Perilla("Detalle", Iconos.rejilla, "Derecha da fuerza a las texturas, izquierda las suaviza", false, { it.claridad }, { a, v -> a.copy(claridad = v) }),
    Perilla("Enfoque", Iconos.bordes, "Arrastra en la foto para elegir qué queda nítido", true, { it.enfoque }, { a, v -> a.copy(enfoque = v) }),
    Perilla("Quitar neblina", Iconos.nube, "Devuelve el contraste a un paisaje lavado", true, { it.neblina }, { a, v -> a.copy(neblina = v) }),
    Perilla("Quitar ruido", Iconos.olas, "Limpia los puntitos de las fotos de noche", true, { it.ruido }, { a, v -> a.copy(ruido = v) }),
    Perilla("Resplandor", Iconos.luz, "Las luces se derraman, como en un sueño", true, { it.resplandor }, { a, v -> a.copy(resplandor = v) }),
    Perilla("Grano", Iconos.grano, "Textura de película", true, { it.grano }, { a, v -> a.copy(grano = v) }),
    Perilla("Entrada de luz", Iconos.calor, "Luz cálida desde las esquinas, como en cámaras viejas", true, { it.fuga }, { a, v -> a.copy(fuga = v) }),
    Perilla("Prisma", Iconos.prisma, "Separa los colores en los bordes", true, { it.prisma }, { a, v -> a.copy(prisma = v) }),
)

private const val ENFOQUE = 1

private val perillasRetrato = listOf<Perilla<Retrato>>(
    Perilla("Piel suave", Iconos.destello, "Empareja la piel y conserva los poros", true, { it.piel }, { a, v -> a.copy(piel = v) }),
    Perilla("Ojeras", Iconos.ojeras, "Aclara debajo de los ojos", true, { it.ojeras }, { a, v -> a.copy(ojeras = v) }),
    Perilla("Luz en la cara", Iconos.luz, "Ilumina solo la cara", true, { it.luz }, { a, v -> a.copy(luz = v) }),
    Perilla("Ojos", Iconos.ver, "Más brillo y detalle en la mirada", true, { it.ojos }, { a, v -> a.copy(ojos = v) }),
    Perilla("Dientes", Iconos.diente, "Blanquea sin que se vea pintado", true, { it.dientes }, { a, v -> a.copy(dientes = v) }),
    Perilla("Labios", Iconos.labios, "Un poco más de color", true, { it.labios }, { a, v -> a.copy(labios = v) }),
)

private val ruedaColores = listOf(
    "Rojo" to Color(0xFFF0443E), "Naranja" to Color(0xFFF58A2C), "Amarillo" to Color(0xFFF2CF2F), "Verde" to Color(0xFF3DB85A),
    "Celeste" to Color(0xFF35C9CF), "Azul" to Color(0xFF3E6FF0), "Morado" to Color(0xFF8D4DEB), "Rosado" to Color(0xFFEF4FA8),
)

private val perillas = listOf<Perilla<Ajustes>>(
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

private class Historia(inicial: Edicion?) {
    var actual by mutableStateOf(inicial ?: Edicion())
    private var pasado by mutableStateOf(listOfNotNull(Edicion(), inicial))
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
        val (lista, albumes) = porAlbum(fotos)
        if (fotos.isEmpty()) Vacio(relleno, "No hay fotos")
        else Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) { albumes(); LazyVerticalGrid(
            GridCells.Adaptive(110.dp),
            Modifier.fillMaxSize(),
            contentPadding = relleno.alFondo(6.dp, 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(lista, key = { it.id }) { m ->
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).clickable { elegir(m) },
                ) { Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop) }
            }
        } }
    }
}

// ---------- Editor ----------

@Composable
fun Editor(m: Medio, reabierta: Modelo.Reabierta?, alGuardar: () -> Unit, salirDelTodo: () -> Unit) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val h = remember(m.id) { Historia(reabierta?.edicion) }
    val cerrar = {
        Ediciones.borrarBorrador(c)
        salirDelTodo()
    }
    val e = h.actual
    var pestana by remember { mutableStateOf(Pestana.Mejorar) }
    var antes by remember { mutableStateOf(false) }
    var salir by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var guardada by remember { mutableStateOf<Guardada?>(null) }
    var compartiendo by remember { mutableStateOf<Uri?>(null) }
    var ultimaGuardada by remember { mutableStateOf(reabierta?.takeIf { !it.sinGuardar }?.edicion ?: Edicion()) }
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
    var pintado by remember { mutableStateOf<List<Trazo>>(emptyList()) }
    var efecto by remember { mutableIntStateOf(0) }
    var rasgo by remember { mutableIntStateOf(0) }
    var tinta by remember { mutableIntStateOf(0) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    // Las caras no cambian con los demás controles: se buscan una vez por cada cambio en la foto misma.
    var caras by remember { mutableStateOf<Pair<Any, List<Cara>>?>(null) }
    /** true: el dedo agrega a la persona; false: la quita; null: el dedo no pinta. */
    var conserva by remember { mutableStateOf<Boolean?>(null) }

    val taller by produceState<Taller?>(null, m.id) {
        value = withContext(Dispatchers.IO) {
            try {
                Taller(Taller.abrir(c, m.uri, 1_300_000), c = c.applicationContext)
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
                try {
                    t.aplicar(if (a) ed.soloEncuadre() else ed, recortar = !entera).asImageBitmap()
                } catch (x: kotlinx.coroutines.CancellationException) {
                    throw x
                } catch (x: Throwable) {
                    null
                }
            } ?: vista.also {
                // Un cambio que no se puede dibujar se deshace: cerrar la app perdería toda la edición.
                Avisos.mostrar("No pude aplicar ese cambio, así que lo deshice")
                if (h.actual == ed && h.puedeDeshacer) h.deshacer()
            }
        }
    }

    // Si Android cierra la app, al volver se ofrece seguir donde iba.
    LaunchedEffect(e, ultimaGuardada) {
        if (e == ultimaGuardada) return@LaunchedEffect
        delay(1200)
        withContext(Dispatchers.IO) {
            try {
                Ediciones.anotarBorrador(c, m, e)
            } catch (x: Exception) {
                // Sin espacio: solo se pierde el borrador.
            }
        }
    }

    fun intentarSalir() {
        if (h.actual != ultimaGuardada) salir = true else cerrar()
    }
    AvisarSiSale("los cambios de la foto", h.actual != ultimaGuardada || guardando)
    BackHandler { if (!guardando && ocupado == null) intentarSalir() }

    fun guardar() {
        guardando = true
        val ed = h.actual
        alcance.launch {
            try {
                guardada = Taller.guardar(c, m, ed)
                ultimaGuardada = ed
                withContext(Dispatchers.IO) { Ediciones.borrarBorrador(c) }
                alGuardar()
            } catch (x: Exception) {
                Avisos.mostrar(x.message ?: "No pude guardar la foto")
            } catch (x: OutOfMemoryError) {
                Avisos.mostrar("No alcanzó la memoria. Cierra otras apps e intenta de nuevo")
            }
            guardando = false
        }
    }

    /** Un trabajo que tarda, con aviso en pantalla y sin que un error cierre la app. */
    fun trabajar(aviso: String, hacer: suspend () -> Unit) {
        if (ocupado != null) return
        ocupado = aviso
        alcance.launch {
            try {
                hacer()
            } catch (x: kotlinx.coroutines.CancellationException) {
                throw x
            } catch (x: Exception) {
                Avisos.mostrar("No pude hacerlo en esta foto")
            } catch (x: OutOfMemoryError) {
                Avisos.mostrar("No alcanzó la memoria. Cierra otras apps e intenta de nuevo")
            } finally {
                ocupado = null
            }
        }
    }

    fun borrarPintado() {
        val t0 = t ?: return
        val que = pintado
        if (que.isEmpty()) return
        trabajar("Borrando…") {
            val b = withContext(Dispatchers.Default) { t0.borrar(h.actual, que) }
            if (b == null) Avisos.mostrar("Es muy grande para rellenarlo. Bórralo por partes")
            else {
                h.cambiar(h.actual.copy(arreglos = h.actual.arreglos + b))
                pintado = emptyList()
            }
        }
    }

    fun elegirFondo(f: Fondo, comprobar: Boolean = false) {
        val t0 = t ?: return
        if (!comprobar && f.mascara != null || f.modo == ModoFondo.Igual) {
            h.cambiar(h.actual.copy(fondo = f))
            return
        }
        trabajar(if (f.mascara == null) "Buscando a la persona…" else "Abriendo la foto…") {
            // Una descarga cortada se descubre aquí, y no al dibujar.
            if (comprobar) withContext(Dispatchers.IO) { f.foto?.let { Taller.abrir(c, Uri.parse(it.ruta), 60_000).recycle() } }
            if (f.mascara != null) {
                h.cambiar(h.actual.copy(fondo = f))
                return@trabajar
            }
            val m = withContext(Dispatchers.Default) { Caras.persona(t0.arreglada(h.actual), h.actual.giros) }
            if (m.vacia) {
                conserva = true
                Avisos.mostrar("No encontré una persona. Pinta con el dedo lo que quieres conservar")
            }
            h.cambiar(h.actual.copy(fondo = f.copy(mascara = m)))
        }
    }
    val otraFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) alcance.launch {
            val ruta = withContext(Dispatchers.IO) {
                try {
                    Ediciones.traerFondo(c, uri)
                } catch (x: Exception) {
                    null
                }
            }
            if (ruta == null) Avisos.mostrar("No pude abrir esa foto")
            else elegirFondo(h.actual.fondo.copy(modo = ModoFondo.Foto, foto = FotoFondo(ruta)), comprobar = true)
        }
    }

    var zona by remember { mutableIntStateOf(0) }
    LaunchedEffect(pestana) { conserva = if (pestana == Pestana.Zona) true else null }
    LaunchedEffect(pestana, t, e.arreglos, e.giros) {
        val clave = listOf(h.actual.arreglos, h.actual.giros)
        if (pestana != Pestana.Retrato || t == null || caras?.first == clave) return@LaunchedEffect
        val lista = withContext(Dispatchers.Default) {
            try {
                Caras.buscar(t.arreglada(h.actual), h.actual.giros)
            } catch (x: Exception) {
                emptyList()
            }
        }
        caras = clave to lista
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
                // Mientras hay pintura sin aplicar, deshacer quita el último trazo.
                val conPintura = pestana == Pestana.Borrar && pintado.isNotEmpty()
                BotonIcono(
                    Iconos.deshacer, if (conPintura) "Deshacer el último trazo" else "Deshacer",
                    { if (conPintura) pintado = pintado.dropLast(1) else h.deshacer() }, enabled = conPintura || h.puedeDeshacer,
                )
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
                    h, t, vista, previa, { barrido.value }, pestana, formas[forma].proporcion, tamano, color, trazoVivo, pintado,
                    conserva, zona, { zona = it }, pestana == Pestana.Efectos && efecto == ENFOQUE && e.efectos.enfoque > 0,
                    Modifier.fillMaxSize(),
                    alTrazo = { trazoVivo = it },
                    alPintar = { pintado = pintado + it },
                    alElegir = { elegido = it },
                    alAviso = { Avisos.mostrar(it) },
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
                        }.semantics {
                            contentDescription = if (antes) "Viendo el antes" else "Mantén presionado para ver el antes"
                            role = Role.Button
                            // Con TalkBack no se puede mantener presionado: un toque cambia y otro vuelve.
                            onClick("Ver el antes o el después") {
                                antes = !antes
                                true
                            }
                        },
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
                            Pestana.Ajustar -> PanelPerillas(
                                perillas, e.ajustes, perilla, { perilla = it }, { h.fijar() },
                            ) { h.actual = h.actual.copy(ajustes = it) }
                            Pestana.Borrar -> PanelBorrar(
                                tamano, { tamano = it }, pintado.isNotEmpty(), { pintado = emptyList() }, { borrarPintado() },
                            )
                            Pestana.Retrato -> PanelRetrato(
                                h, caras?.takeIf { it.first == listOf(e.arreglos, e.giros) }?.second, rasgo,
                            ) { rasgo = it }
                            Pestana.Fondo -> PanelFondo(
                                h, conserva, { conserva = it }, tamano, { tamano = it }, { elegirFondo(it) },
                            ) { otraFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            Pestana.Efectos -> {
                                PanelPerillas(perillasEfectos, e.efectos, efecto, { efecto = it }, { h.fijar() }) {
                                    h.actual = h.actual.copy(efectos = it)
                                }
                                if (efecto == ENFOQUE && e.efectos.enfoque > 0) FormaEnfoque(h)
                            }
                            Pestana.Colores -> PanelColores(h, tinta) { tinta = it }
                            Pestana.Zona -> PanelZona(h, zona, { zona = it }, conserva, { conserva = it }, tamano, { tamano = it }) { fondo ->
                                trabajar("Buscando a la persona…") {
                                    val x = withContext(Dispatchers.Default) { Caras.persona(t.arreglada(h.actual), h.actual.giros) }
                                    if (x.vacia) Avisos.mostrar("No encontré una persona. Píntala con el dedo")
                                    else {
                                        h.cambiar(h.actual.copy(zonas = h.actual.zonas + Zona(if (fondo) x.alReves() else x, Ajustes(luz = .2f))))
                                        zona = h.actual.zonas.lastIndex
                                    }
                                }
                            }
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

        val espera = if (guardando) "Guardando en buena calidad…" else ocupado
        if (espera != null) Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .7f)).clickable(enabled = false) {},
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(espera, color = Color.White)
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
            listOf(recienCreado(uri, m.nombre.substringBeforeLast('.') + Taller.MARCA + if (c.contentResolver.getType(uri) == "image/png") ".png" else ".jpg", false)),
            { Avisos.mostrar(it) },
        ) { compartiendo = null }
    }
    guardada?.let { g ->
        val uri = g.uri
        AlertDialog(
            onDismissRequest = { guardada = null },
            title = { Text("Foto guardada") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quedó como una copia en tu galería, de ${g.ancho} × ${g.alto}. La original no cambió.")
                    g.pierde?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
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
    proporcion: Float?, tamano: Float, color: Color, vivo: List<Offset>, pintado: List<Trazo>, conserva: Boolean?,
    zona: Int, alZona: (Int) -> Unit,
    mueveEnfoque: Boolean, modifier: Modifier, alTrazo: (List<Offset>) -> Unit, alPintar: (Trazo) -> Unit, alElegir: (Int?) -> Unit, alAviso: (String) -> Unit,
) {
    val alcance = rememberCoroutineScope()
    val zoom = remember { Zoom() }
    val fila = remember { Mutex() }
    val zonaViva by rememberUpdatedState(zona)
    var caja by remember { mutableStateOf(IntSize.Zero) }
    val d = LocalDensity.current
    val radio = with(d) { (6 + tamano * 34).dp.toPx() }
    val margen = with(d) { 14.dp.toPx() }
    val cerca = with(d) { 40.dp.toPx() }
    val recortando = pestana == Pestana.Recortar
    val traza = pestana == Pestana.Tapar || pestana == Pestana.Dibujar || pestana == Pestana.Borrar || ((pestana == Pestana.Fondo || pestana == Pestana.Zona) && conserva != null)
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

    /** De la foto guardada a la pantalla, con giro, recorte y zoom. */
    fun aPantalla(): Matrix {
        val q = encuadre()
        val l = lugar(q)
        return Matrix(q.matriz).apply {
            postScale(l.width / q.ancho, l.height / q.alto)
            postTranslate(l.left, l.top)
            postScale(zoom.escala, zoom.escala, caja.width / 2f, caja.height / 2f)
            postTranslate(zoom.corrida.x, zoom.corrida.y)
        }
    }

    fun pintarPersona(puntos: List<Offset>) {
        val enZona = pestana == Pestana.Zona
        if (!enZona && h.actual.fondo.mascara == null) return
        val agrega = conserva ?: return
        val fr = FloatArray(puntos.size * 2) { aFoto(puntos[it / 2]).let { o -> if (it % 2 == 0) o.x else o.y } }
        val r = largo(radio)
        alcance.launch {
            // En fila: cada trazo parte de como quedó el anterior, por rápido que se pinte.
            fila.withLock {
                val cual = zonaViva
                val ultima = if (enZona) h.actual.zonas.getOrNull(cual)?.mascara else h.actual.fondo.mascara ?: return@withLock
                if (ultima == null && !agrega) return@withLock
                val nueva = withContext(Dispatchers.Default) {
                    val guia = Taller.plano(t.arreglada(h.actual), ultima?.let { max(it.w, it.h) } ?: Mascara.LADO)
                    (ultima ?: Mascara(guia.w, guia.h, FloatArray(guia.w * guia.h))).pintar(fr, r, agrega, guia)
                }
                if (enZona) {
                    val l = h.actual.zonas
                    // Una zona recién pintada empieza un poco más clara, para que se note dónde quedó.
                    h.cambiar(h.actual.copy(zonas = if (ultima == null) l + Zona(nueva, Ajustes(luz = .2f)) else l.mapIndexed { i, z -> if (i == cual) z.copy(mascara = nueva) else z }))
                    if (ultima == null) alZona(l.size)
                    return@withLock
                }
                if (h.actual.fondo.mascara === ultima) h.cambiar(h.actual.copy(fondo = h.actual.fondo.copy(mascara = nueva)))
            }
        }
    }

    fun quitar(p: Offset) {
        val f = aFoto(p)
        if (f.x !in 0f..1f || f.y !in 0f..1f) return
        val r = largo(radio)
        val ed = h.actual
        alcance.launch {
            val nuevo = withContext(Dispatchers.Default) {
                val base = t.arreglada(ed)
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
            else h.cambiar(h.actual.copy(arreglos = h.actual.arreglos + nuevo))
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
            Pestana.Borrar -> if (puntos.isNotEmpty()) {
                // Si la línea vuelve a donde empezó, se entiende que encerró el objeto.
                val xs = puntos.map { it.x }
                val ys = puntos.map { it.y }
                val lado = max(xs.max() - xs.min(), ys.max() - ys.min())
                val cerrado = puntos.size > 8 && lado > radio * 3 && (puntos.first() - puntos.last()).getDistance() < max(radio * 2, lado * .2f)
                alPintar(Trazo(puntos.map { aFoto(it) }, largo(radio * 2), 0, cerrado))
            }
            Pestana.Fondo, Pestana.Zona -> if (traza && puntos.isNotEmpty()) pintarPersona(puntos)
            else -> h.fijar()
        }
    }
    val fijaProporcion by rememberUpdatedState(proporcion)

    Box(
        modifier.clipToBounds().then(if (recortando) Modifier.systemGestureExclusion() else Modifier)
            .onSizeChanged { caja = it }.pointerInput(pestana, t, traza, mueveEnfoque) {
            awaitEachGesture {
                val primero = awaitFirstDown()
                val inicio = primero.position
                var varios = false
                val puntos = mutableListOf(inicio)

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
                                mueveEnfoque -> {
                                    val z = (p - Offset(caja.width / 2f, caja.height / 2f) - zoom.corrida) / zoom.escala +
                                        Offset(caja.width / 2f, caja.height / 2f)
                                    h.actual = h.actual.copy(
                                        efectos = h.actual.efectos.copy(
                                            cx = ((z.x - l0.left) / l0.width).coerceIn(0f, 1f), cy = ((z.y - l0.top) / l0.height).coerceIn(0f, 1f),
                                        ),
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
                    // Cuadritos: así se entiende que ahí no hay nada.
                    if (h.actual.transparente) {
                        val g = 12.dp.toPx()
                        drawRect(Color(0xFFE8E8E8), l.topLeft, l.size)
                        for (j in 0..(l.height / g).toInt()) for (i in 0..(l.width / g).toInt()) if ((i + j) % 2 == 0) {
                            drawRect(Color(0xFFBDBDBD), Offset(l.left + i * g, l.top + j * g), Size(g, g))
                        }
                    }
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
            if (mueveEnfoque) {
                val x = h.actual.efectos
                val l = lugar(encuadre())
                val centro = Offset(size.width / 2, size.height / 2)
                val o = (Offset(l.left + x.cx * l.width, l.top + x.cy * l.height) - centro) * zoom.escala + centro + zoom.corrida
                val r = (.05f + x.tamano * .5f * (if (x.franja) .6f else 1f)) * max(l.width, l.height) * zoom.escala
                val raya = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f)))
                if (x.franja) for (s in listOf(-1, 1)) drawLine(
                    Color.White.copy(alpha = .8f), Offset(0f, o.y + s * r), Offset(size.width, o.y + s * r), 1.5.dp.toPx(),
                    pathEffect = raya.pathEffect,
                ) else drawCircle(Color.White.copy(alpha = .8f), r, o, style = raya)
                drawCircle(Color.White, 5.dp.toPx(), o)
            }
            if (vivo.isNotEmpty() && pestana != Pestana.Borrar) {
                val camino = Path().apply {
                    moveTo(vivo[0].x, vivo[0].y)
                    vivo.drop(1).forEach { lineTo(it.x, it.y) }
                    if (vivo.size == 1) lineTo(vivo[0].x + .1f, vivo[0].y)
                }
                val tapa = pestana != Pestana.Dibujar
                drawPath(
                    camino, if (tapa) Color.White.copy(alpha = .55f) else color,
                    style = Stroke(if (tapa) radio * 2 else radio, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        // Lo que se va a borrar, en una sola capa para que los trazos cruzados no se oscurezcan.
        if (caja != IntSize.Zero && pestana == Pestana.Borrar) Canvas(Modifier.fillMaxSize().graphicsLayer(alpha = .55f)) {
            val coral = Color(0xFFFF5A5F)
            val m = aPantalla()
            val q = encuadre()
            val escala = q.escala * lugar(q).width / q.ancho * zoom.escala
            fun pintar(puntos: List<Offset>, grosor: Float, lleno: Boolean) {
                val camino = Path().apply {
                    moveTo(puntos[0].x, puntos[0].y)
                    puntos.drop(1).forEach { lineTo(it.x, it.y) }
                    if (puntos.size == 1) lineTo(puntos[0].x + .1f, puntos[0].y)
                }
                drawPath(camino, coral, style = Stroke(grosor, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (lleno) drawPath(camino, coral)
            }
            for (x in pintado) {
                val v = FloatArray(x.puntos.size * 2) { if (it % 2 == 0) x.puntos[it / 2].x * b.width else x.puntos[it / 2].y * b.height }
                m.mapPoints(v)
                pintar(x.puntos.indices.map { Offset(v[2 * it], v[2 * it + 1]) }, x.grosor * b.width * escala, x.lleno)
            }
            if (vivo.isNotEmpty()) pintar(vivo, radio * 2, false)
        }
        // Mientras se corrige el contorno, lo que es fondo se ve rojo.
        // En una zona, lo pintado se muestra un momento y se quita, para dejar ver el cambio.
        val enZona = pestana == Pestana.Zona
        val mascara = if (enZona) h.actual.zonas.getOrNull(zona)?.mascara else h.actual.fondo.mascara
        var asomar by remember { mutableStateOf(false) }
        LaunchedEffect(mascara, vivo.isEmpty(), enZona) {
            asomar = enZona
            if (enZona && vivo.isEmpty()) {
                delay(900)
                asomar = false
            }
        }
        if (caja != IntSize.Zero && (pestana == Pestana.Fondo && conserva != null || asomar) && mascara != null) {
            val velo = remember(mascara, enZona) {
                if (enZona) Bitmap.createBitmap(
                    IntArray(mascara.w * mascara.h) { (mascara.a[it] * 130).toInt().shl(24) or 0x3ECF8E }, mascara.w, mascara.h, Bitmap.Config.ARGB_8888,
                ) else
                Bitmap.createBitmap(
                    IntArray(mascara.w * mascara.h) { ((1 - mascara.a[it]) * 120).toInt().shl(24) or 0xFF5A5F }, mascara.w, mascara.h,
                    Bitmap.Config.ARGB_8888,
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                val l = lugar(encuadre())
                val centro = Offset(size.width / 2, size.height / 2)
                val arriba = (l.topLeft - centro) * zoom.escala + centro + zoom.corrida
                val abajo = (l.bottomRight - centro) * zoom.escala + centro + zoom.corrida
                clipRect(arriba.x, arriba.y, abajo.x, abajo.y) {
                    val m = Matrix().apply {
                        setScale(b.width / mascara.w.toFloat(), b.height / mascara.h.toFloat())
                        postConcat(aPantalla())
                    }
                    drawContext.canvas.nativeCanvas.drawBitmap(velo, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                }
            }
        }
    }
}

// ---------- Paneles ----------

@Composable
private fun Herramientas(actual: Pestana, elegir: (Pestana) -> Unit) {
    // Al volver a un grupo se abre la herramienta que se estaba usando ahí.
    val ultimas = remember { mutableMapOf<Familia, Pestana>() }
    SideEffect { ultimas[actual.familia] = actual }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 8.dp, end = 8.dp).selectableGroup()) {
        val suyas = Pestana.entries.filter { it.familia == actual.familia }
        suyas.forEach { p -> Circulo(p.icono, p.texto, p == actual, Modifier.weight(1f)) { elegir(p) } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp).selectableGroup()) {
        Familia.entries.forEach { f ->
            val suya = f == actual.familia
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .selectable(suya, role = Role.Tab) { if (!suya) elegir(ultimas[f] ?: Pestana.entries.first { it.familia == f }) }
                    .heightIn(min = 48.dp),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                LetraContenida {
                    Text(
                        f.texto, maxLines = 1, softWrap = false, color = tinteElegido(suya), style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (suya) FontWeight.Bold else FontWeight.Medium,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(22.dp, 3.dp).background(if (suya) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape))
            }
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
    val c = LocalContext.current
    var estilos by remember { mutableStateOf(EstiloMio.guardados(c)) }
    fun guardarEstilos(l: List<EstiloMio>) {
        estilos = l
        EstiloMio.guardar(c, l)
    }
    val miniaturas by produceState<Map<EstiloMio, ImageBitmap>>(emptyMap(), estilos, e.auto, e.giros, e.espejo) {
        value = withContext(Dispatchers.Default) {
            val chico = Taller(Taller.achicar(t.original, 240))
            estilos.associateWith { s ->
                chico.aplicar(s.poner(Edicion(auto = e.auto, fuerzaAuto = e.fuerzaAuto, giros = e.giros, espejo = e.espejo))).asImageBitmap()
            }
        }
    }
    val muestras by produceState<Map<Filtro, ImageBitmap>>(emptyMap(), e.auto, e.ajustes, e.giros, e.espejo) {
        value = withContext(Dispatchers.Default) {
            val chico = Taller(Taller.achicar(t.original, 240))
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
    var nombrando by remember { mutableStateOf<EstiloMio?>(null) }
    val puesto = estilos.firstOrNull { it.esIgual(e) }

    @Composable
    fun Muestra(nombre: String, si: Boolean, imagen: ImageBitmap?, tocar: () -> Unit) {
            Box(
                Modifier.size(78.dp, 96.dp).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                    .selectable(si, role = Role.Tab, onClick = tocar)
                    .then(
                        if (si) Modifier.border(2.5.dp, Brush.linearGradient(brillo()), forma)
                        else Modifier.border(1.dp, Color.White.copy(alpha = .18f), forma),
                    ),
            ) {
                imagen?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                LetraContenida(1.1f) {
                    Text(
                        nombre,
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
    val fila = rememberLazyListState()
    // El estilo recién guardado queda de primero: la lista vuelve al comienzo para mostrarlo.
    LaunchedEffect(estilos) { if (puesto != null) fila.animateScrollToItem(0) }
    LazyRow(state = fila, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(estilos, key = { "mio " + it.nombre }) { s ->
            Muestra(s.nombre, s == puesto, miniaturas[s]) { h.cambiar(s.poner(h.actual)) }
        }
        items(Filtro.entries, key = { it.name }) { f ->
            Muestra(f.texto, puesto == null && e.filtro == f, muestras[f]) { h.cambiar(h.actual.copy(filtro = f)) }
        }
    }
    val conAspecto = e.filtro != Filtro.Original || e.ajustes != Ajustes() || !e.colores.nada || !e.efectos.nada
    if (puesto != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { nombrando = puesto }) { Text("Cambiar nombre") }
        var seguro by remember(puesto) { mutableStateOf(false) }
        TextButton(onClick = { if (seguro) guardarEstilos(estilos - puesto) else seguro = true }, colors = textoRojo()) {
            Text(if (seguro) "Sí, eliminar" else "Eliminar")
        }
    } else if (conAspecto) TextButton(onClick = {
        val n = (estilos.mapNotNull { it.nombre.removePrefix("Mío ").toIntOrNull() }.maxOrNull() ?: 0) + 1
        val nuevo = EstiloMio.de("Mío $n", h.actual)
        guardarEstilos(listOf(nuevo) + estilos)
        nombrando = nuevo
    }) { Text("Guardar como estilo mío") }
    nombrando?.let { x ->
        var nombre by remember(x) { mutableStateOf(x.nombre) }
        AlertDialog(
            onDismissRequest = { nombrando = null }, modifier = Modifier.imePadding(),
            title = { Text("Nombre del estilo") },
            text = { OutlinedTextField(nombre, { nombre = it.replace("|", "").replace("\n", "").take(24) }, singleLine = true, shape = RoundedCornerShape(18.dp)) },
            confirmButton = {
                Button(onClick = {
                    val n = nombre.trim()
                    nombrando = null
                    if (n.isNotEmpty() && estilos.none { it != x && it.nombre == n }) guardarEstilos(estilos.map { if (it == x) it.copy(nombre = n) else it })
                    else if (n.isNotEmpty()) Avisos.mostrar("Ya tienes un estilo con ese nombre")
                }) { Text("Listo") }
            },
        )
    }
    if (e.filtro != Filtro.Original) Deslizador("Fuerza", e.fuerzaFiltro, 0f..1f, { h.fijar() }) {
        h.actual = h.actual.copy(fuerzaFiltro = it)
    }
}

@Composable
private fun PanelZona(
    h: Historia, cual: Int, elegir: (Int) -> Unit, conserva: Boolean?, cambiarPincel: (Boolean?) -> Unit,
    tamano: Float, cambiar: (Float) -> Unit, automatica: (Boolean) -> Unit,
) {
    val zonas = h.actual.zonas
    var perilla by remember { mutableIntStateOf(0) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(zonas) { i, _ -> FilterChip(i == cual, { elegir(i) }, { LetraContenida { Text("Zona ${i + 1}", maxLines = 1) } }) }
        if (zonas.isNotEmpty()) item { FilterChip(cual >= zonas.size, {
            elegir(zonas.size)
            cambiarPincel(true)
        }, { LetraContenida { Text("Nueva", maxLines = 1) } }) }
        item { TextButton(onClick = { automatica(false) }) { LetraContenida { Text("La persona", maxLines = 1) } } }
        item { TextButton(onClick = { automatica(true) }) { LetraContenida { Text("El fondo", maxLines = 1) } } }
        if (cual in zonas.indices) item {
            BotonIcono(Iconos.basura, "Quitar la zona ${cual + 1}", {
                h.cambiar(h.actual.copy(zonas = zonas.filterIndexed { i, _ -> i != cual }))
                elegir(max(0, cual - 1))
            })
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        for ((nombre, agrega) in listOf("Pintar" to true, "Borrar" to false)) FilterChip(
            conserva == agrega, { cambiarPincel(if (conserva == agrega) null else agrega) }, { LetraContenida { Text(nombre, maxLines = 1) } },
        )
        Slider(tamano, cambiar, Modifier.weight(1f), descripcion = "Tamaño del pincel")
    }
    val z = zonas.getOrNull(cual)
    if (z == null) Apagado("Pinta con el dedo la parte que quieres cambiar: el cielo, una cara, un rincón oscuro")
    else PanelPerillas(perillas.take(6), z.ajustes, perilla, { perilla = it }, { h.fijar() }, ayuda = false) { a ->
        h.actual = h.actual.copy(zonas = h.actual.zonas.mapIndexed { i, x -> if (i == cual) x.copy(ajustes = a) else x })
    }
}

@Composable
private fun <T> PanelPerillas(
    lista: List<Perilla<T>>, actual: T, cual: Int, elegir: (Int) -> Unit, alSoltar: () -> Unit, ayuda: Boolean = true, poner: (T) -> Unit,
) {
    val p = lista[cual]
    // El control puede llegar después de un cambio que aún no se ha dibujado: se parte siempre de lo último.
    val ultimo by rememberUpdatedState(actual)
    val tonos = brillo()
    val pista = MaterialTheme.colorScheme.onBackground.copy(alpha = .14f)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(lista) { i, x ->
            val v = x.leer(actual)
            val si = i == cual
            // Cada control es un reloj: el arco muestra cuánto se movió y hacia qué lado.
            Column(
                Modifier.width(78.dp).clip(RoundedCornerShape(18.dp)).selectable(si, role = Role.Tab) { elegir(i) }
                    .semantics { contentDescription = x.nombre },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Box(
                Modifier.size(54.dp)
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
                } else Icon(x.icono, null, Modifier.size(24.dp), tint = tinteElegido(si))
            }
            LetraContenida(1.05f) {
                Text(
                    x.nombre, Modifier.padding(top = 4.dp), maxLines = 2, textAlign = TextAlign.Center, color = tinteElegido(si),
                    style = MaterialTheme.typography.labelSmall, overflow = TextOverflow.Ellipsis,
                )
            }
            }
        }
    }
    Deslizador(p.nombre, p.leer(actual), (if (p.desdeCero) 0f else -1f)..1f, alSoltar) { v ->
        // Cerca del centro se pega al cero, para poder volver sin afinar el pulso.
        poner(p.poner(ultimo, if (abs(v) < .04f) 0f else v))
    }
    if (ayuda) Apagado(p.ayuda)
}

@Composable
private fun FormaEnfoque(h: Historia) {
    val x = h.actual.efectos
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        for ((nombre, franja) in listOf("Círculo" to false, "Franja" to true)) FilterChip(
            x.franja == franja, { h.cambiar(h.actual.copy(efectos = h.actual.efectos.copy(franja = franja))) },
            { LetraContenida { Text(nombre, maxLines = 1) } },
        )
        Slider(
            x.tamano, { h.actual = h.actual.copy(efectos = h.actual.efectos.copy(tamano = it)) }, Modifier.weight(1f),
            onValueChangeFinished = { h.fijar() }, descripcion = "Tamaño del enfoque",
        )
    }
}

@Composable
private fun ColumnScope.PanelBorrar(
    tamano: Float, cambiar: (Float) -> Unit, hay: Boolean, limpiar: () -> Unit, borrar: () -> Unit,
) {
    if (!hay) Apagado("Pinta encima de lo que sobra, o enciérralo en un círculo. Con dos dedos acercas la foto")
    PanelPincel(null, tamano, cambiar, null, {})
    if (hay) Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        TextButton(onClick = limpiar) { Text("Borrar trazos", maxLines = 1) }
        Button(onClick = borrar, modifier = Modifier.weight(1f)) {
            Icon(Iconos.quitar, null, Modifier.size(22.dp))
            Text("Quitar de la foto", maxLines = 1)
        }
    }
}

@Composable
private fun ColumnScope.PanelRetrato(h: Historia, caras: List<Cara>?, cual: Int, elegir: (Int) -> Unit) {
    when {
        caras == null -> Row(
            Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(Modifier.size(26.dp))
            Text("Buscando caras…")
        }
        caras.isEmpty() -> Apagado("No encontré una cara en esta foto. Funciona mejor de frente y con buena luz")
        else -> PanelPerillas(perillasRetrato, h.actual.retrato, cual, elegir, { h.fijar() }) {
            h.actual = h.actual.copy(retrato = it, caras = caras)
        }
    }
}

@Composable
private fun PanelFondo(
    h: Historia, conserva: Boolean?, cambiarPincel: (Boolean?) -> Unit, tamano: Float, cambiar: (Float) -> Unit,
    elegir: (Fondo) -> Unit, otraFoto: () -> Unit,
) {
    val f = h.actual.fondo
    val iconos = listOf(Iconos.cerrar, Iconos.bordes, Iconos.contraste, Iconos.paleta, Iconos.galeria, Iconos.quitar)
    LazyRow {
        items(ModoFondo.entries, key = { it.name }) { m ->
            Circulo(iconos[m.ordinal], m.texto, f.modo == m, Modifier.width(88.dp)) {
                if (m == ModoFondo.Foto) otraFoto()
                // El blanco y negro a medias no se entiende: empieza completo.
                else elegir(f.copy(modo = m, fuerza = if (m == ModoFondo.Gris) 1f else .5f))
                if (m == ModoFondo.Igual) cambiarPincel(null)
            }
        }
    }
    if (!f.activo) {
        Apagado("Separa a la persona y cambia lo de atrás")
        return
    }
    when (f.modo) {
        ModoFondo.Desenfocar, ModoFondo.Gris -> if (conserva == null) Deslizador("Fuerza", f.fuerza, 0f..1f, { h.fijar() }) {
            h.actual = h.actual.copy(fondo = h.actual.fondo.copy(fuerza = it))
        }
        ModoFondo.Color -> if (conserva == null) Paleta(Color(f.color)) { elegir(f.copy(color = it.toArgb())) }
        else -> Unit
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        for ((nombre, agrega) in listOf("Conservar" to true, "Es fondo" to false)) FilterChip(
            conserva == agrega, { cambiarPincel(if (conserva == agrega) null else agrega) },
            { LetraContenida { Text(nombre, maxLines = 1) } },
        )
        if (conserva == null) LetraContenida { Apagado("Corrige el contorno") }
        else Slider(tamano, cambiar, Modifier.weight(1f), descripcion = "Tamaño")
    }
}

@Composable
private fun PanelColores(h: Historia, cual: Int, elegir: (Int) -> Unit) {
    val e = h.actual.colores
    var que by remember { mutableIntStateOf(1) }
    val listas = listOf(e.tono, e.viveza, e.luz)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        ruedaColores.forEachIndexed { i, (nombre, x) ->
            val si = i == cual
            Box(
                Modifier.weight(1f).height(48.dp).selectable(si, role = Role.RadioButton) { elegir(i) }
                    .semantics { contentDescription = nombre },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(if (si) 38.dp else 30.dp).then(if (si) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
                        .padding(if (si) 4.dp else 0.dp).background(x, CircleShape),
                )
                // Un punto debajo de los que ya se cambiaron.
                if (listas.any { it[i] != 0f }) Box(
                    Modifier.align(Alignment.BottomCenter).size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Tono", "Viveza", "Luz").forEachIndexed { i, x ->
            FilterChip(que == i, { que = i }, { LetraContenida { Text(x, maxLines = 1) } })
        }
    }
    Deslizador(ruedaColores[cual].first, listas[que][cual], -1f..1f, { h.fijar() }) { v ->
        val a = h.actual.colores
        fun nueva(l: List<Float>) = l.mapIndexed { i, o -> if (i == cual) (if (abs(v) < .04f) 0f else v) else o }
        h.actual = h.actual.copy(
            colores = when (que) {
                0 -> a.copy(tono = nueva(a.tono))
                1 -> a.copy(viveza = nueva(a.viveza))
                else -> a.copy(luz = nueva(a.luz))
            },
        )
    }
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
            Circulo(Iconos.fondo, "Caja", l.fondo, Modifier.weight(1f)) { poner(l.copy(fondo = !l.fondo), true) }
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
        text = { OutlinedTextField(texto, { texto = it }, shape = RoundedCornerShape(18.dp), placeholder = { Text("Escribe aquí") }, maxLines = 4) },
        confirmButton = { TextButton(onClick = { listo(texto) }) { Text("Listo") } },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } },
    )
}
