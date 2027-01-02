package com.hossa.limpiafotos

import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.Settings
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import android.os.Build
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlin.math.abs

fun List<Medio>.total() = sumOf { it.peso }

// ---------- Permiso ----------

@Composable
fun PantallaPermiso(pedir: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Iris", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Necesita ver tus fotos y videos para encontrar los repetidos. " +
                "Elige «Permitir todo»: si solo das algunas, solo revisará esas.",
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "La app no tiene permiso de internet, así que nada sale de tu teléfono.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = pedir, modifier = Modifier.fillMaxWidth()) { Text("Dar permiso") }
    }
}

// ---------- Navegación ----------

@Composable
fun Aplicacion(
    modelo: Modelo,
    parcial: Boolean,
    pedirAcceso: () -> Unit,
    pedir: (Pantalla, Accion) -> Unit,
    esconder: (List<Medio>) -> Unit,
) {
    val contexto = LocalContext.current
    var borrando by remember { mutableStateOf<Pantalla?>(null) }
    val ejecutar = { p: Pantalla, a: Accion -> if (a == Accion.Borrar && sinPreguntas(contexto)) borrando = p else pedir(p, a) }
    var ampliada by remember { mutableStateOf<Vista?>(null) }
    var porEsconder by remember { mutableStateOf<List<Medio>?>(null) }
    var vaciando by remember { mutableStateOf(false) }
    var vaciandoViejas by remember { mutableStateOf(false) }
    val pedirEsconder = { l: List<Medio> -> if (l.isNotEmpty()) porEsconder = l }
    LaunchedEffect(modelo.pantalla) { ampliada = null }
    val posiciones = List(Seccion.entries.size) { rememberLazyListState() }

    LaunchedEffect(modelo.mensaje) {
        modelo.mensaje?.let {
            Avisos.mostrar(it)
            modelo.mensaje = null
        }
    }

    // La pantalla no se apaga durante el análisis, porque Android lo pausaría.
    val vista = LocalView.current
    val comparando by remember { derivedStateOf { modelo.avance != null } }
    val analizando = comparando || modelo.compresor.actual != null ||
        modelo.compresor.cortando || modelo.compresor.creando || modelo.compresor.lote != null || modelo.trabajoCofre != null
    DisposableEffect(analizando) {
        vista.keepScreenOn = analizando
        onDispose { vista.keepScreenOn = false }
    }

    BackHandler(
        enabled = modelo.editando == null && modelo.cortandoVideo == null &&
            (modelo.pantalla != Pantalla.Inicio || modelo.seccion != Seccion.Limpiar),
    ) { if (modelo.pantalla != Pantalla.Inicio) modelo.atras() else modelo.seccion = Seccion.Limpiar }

    val destino = Destino(modelo.pantalla, modelo.editando, modelo.cortandoVideo)
    CompositionLocalProvider(LocalEsconder provides pedirEsconder, LocalVaciar provides { viejas: Boolean ->
        vaciandoViejas = viejas
        vaciando = true
    }) { AnimatedContent(
        destino,
        transitionSpec = {
            // Entrar acerca la pantalla nueva; volver al inicio la aleja.
            val entra = targetState.hondo >= initialState.hondo
            (fadeIn(tween(220, 60)) + scaleIn(tween(280), if (entra) .94f else 1.04f)) togetherWith
                (fadeOut(tween(120)) + scaleOut(tween(280), if (entra) 1.04f else .94f))
        },
        label = "pantalla",
    ) { x ->
        when {
            x.editando != null -> AbrirEditor(modelo, x.editando)
            x.cortando != null -> CortarVideo(modelo, x.cortando) { modelo.cortandoVideo = null }
            else -> Contenido(x.pantalla, modelo, parcial, pedirAcceso, ejecutar, { if (puedeVerLugar(contexto)) esconder(it) else pedirEsconder(it) }, posiciones) { m, l ->
                val de = if (modelo.pantalla == Pantalla.Guiada) pantallaDelPaso(modelo.pasoGuia) else modelo.pantalla
                ampliada = vistaDe(m, l, de ?: modelo.pantalla)
            }
        }
    } }
    porEsconder?.let { l -> ConfirmarEsconder(l, { porEsconder = null }) { esconder(l) } }
    modelo.porAbrir?.let { abrir ->
        AlertDialog(
            onDismissRequest = { modelo.porAbrir = null },
            title = { Text("Tienes algo sin guardar") },
            text = { Text("Si sigues, se pierden ${SinGuardar.que ?: "los cambios"}.".replace("pierden el", "pierde el")) },
            confirmButton = {
                TextButton(onClick = {
                    SinGuardar.que = null
                    Ediciones.borrarBorrador(contexto)
                    modelo.porAbrir = null
                    abrir()
                }, colors = textoRojo()) { Text("Perderlo y seguir") }
            },
            dismissButton = { Button(onClick = { modelo.porAbrir = null }) { Text("Quedarme aquí") } },
        )
    }
    if (vaciando) {
        val fotos = modelo.papelera.filter { !vaciandoViejas || !it.recienTirada }
        val hace7 = System.currentTimeMillis() - 7L * 86_400_000
        val archivos = modelo.archivosTirados.filter { !vaciandoViejas || it.fecha < hace7 }
        val n = fotos.size + archivos.size
        val nuevas = fotos.count { it.recienTirada } + archivos.count { it.fecha >= hace7 }
        AlertDialog(
            onDismissRequest = { vaciando = false },
            title = { Text("¿Vaciar la papelera?") },
            text = {
                Text(
                    "Se borran para siempre ${cuantos(n, "elemento", "elementos")}, " +
                        "${peso(fotos.total() + archivos.sumOf { it.peso })}. Esto ya no se puede deshacer." +
                        if (nuevas == 0) "" else "\n\nOjo: ${cuantos(nuevas, "entró", "entraron")} a la papelera esta semana.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vaciando = false
                    if (archivos.isNotEmpty()) modelo.borrarArchivos(archivos)
                    if (fotos.isNotEmpty()) {
                        modelo.marcarTodas(Pantalla.Papelera, fotos)
                        pedir(Pantalla.Papelera, Accion.Borrar)
                    }
                }, colors = textoRojo()) { Text(if (vaciandoViejas) "Borrar" else "Borrar todo") }
            },
            dismissButton = { TextButton(onClick = { vaciando = false }) { Text("Cancelar") } },
        )
    }

    if (modelo.pantalla != Pantalla.Privada && modelo.pantalla != Pantalla.Recibido) modelo.trabajoCofre?.let { Trabajando(it) }
    ampliada?.let { v ->
        Ampliada(v, modelo, v.de, pedirEsconder, { m ->
            ampliada = null
            if (m.esVideo) modelo.cortandoVideo = m else modelo.editando = m
        }) { ampliada = null }
    }
    // Android pregunta antes de borrar, salvo que se le haya pedido que no: entonces pregunta la app.
    borrando?.let { p ->
        val n = modelo.marcadasEn(p).size
        AlertDialog(
            onDismissRequest = { borrando = null },
            title = { Text("¿Borrar para siempre?") },
            text = { Text((if (n == 1) "Es 1 elemento" else "Son $n elementos") + " de la papelera. Esto ya no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    borrando = null
                    pedir(p, Accion.Borrar)
                }, colors = textoRojo()) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { borrando = null }) { Text("Cancelar") } },
        )
    }
    modelo.liberado?.let { b ->
        BackHandler { modelo.liberado = null }
        Celebracion(b) { modelo.liberado = null }
    }
    modelo.borrador?.let { (m, e) ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Quedó una edición sin guardar") },
            text = { Text("Estabas editando ${m.nombre} cuando se cerró Iris. ¿Sigues donde ibas?") },
            confirmButton = {
                Button(onClick = {
                    modelo.borrador = null
                    modelo.reabierta = Modelo.Reabierta(e, true)
                    modelo.editando = m
                }) { Text("Seguir editando") }
            },
            dismissButton = {
                TextButton(onClick = {
                    modelo.borrador = null
                    Ediciones.borrarBorrador(contexto)
                }, colors = textoRojo()) { Text("Descartar") }
            },
        )
    }
    modelo.interrumpido?.let { que -> Interrumpido(que) { modelo.interrumpido = null } }
    Box(Modifier.fillMaxSize()) { CapaAvisos(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)) }
}

/** Si la foto es una copia hecha aquí, ofrece volver a sus pasos: cambiar solo el texto o quitar un filtro. */
@Composable
private fun AbrirEditor(modelo: Modelo, m: Medio) {
    val c = LocalContext.current
    val reabierta = remember(m.id) { modelo.reabierta.also { modelo.reabierta = null } }
    var decidido by remember(m.id) { mutableStateOf(reabierta != null || !Ediciones.hay(c, m.id)) }
    if (decidido) {
        Editor(m, reabierta, alGuardar = modelo::recargar) { modelo.editando = null }
        return
    }
    val antes by produceState<Pair<Medio, Edicion>?>(null, m.id) {
        val g = withContext(Dispatchers.IO) { Ediciones.leer(c, m.id) }
        val o = g?.let { modelo.originalDe(it) }
        if (g == null || o == null) decidido = true else value = o to g.edicion
    }
    BackHandler { modelo.editando = null }
    Marco("Editar", { modelo.editando = null }) { r -> Box(Modifier.fillMaxSize().padding(r)) { Foto(m, 1080, Modifier.fillMaxSize(), ContentScale.Fit) } }
    antes?.let { (o, e) ->
        AlertDialog(
            onDismissRequest = { modelo.editando = null },
            title = { Text("Esta foto la editaste aquí") },
            text = { Text("Puedes seguir desde la original con todos sus pasos, para cambiar solo lo que quieras.") },
            confirmButton = {
                Button(onClick = {
                    modelo.reabierta = Modelo.Reabierta(e, false)
                    modelo.editando = o
                }) { Text("Seguir con sus pasos") }
            },
            dismissButton = { TextButton(onClick = { decidido = true }) { Text("Empezar de cero") } },
        )
    }
}

/** Algunos teléfonos, sobre todo Xiaomi, cierran lo que trabaja en segundo plano: se explica cómo evitarlo. */
@Composable
private fun Interrumpido(que: String, cerrar: () -> Unit) {
    val c = LocalContext.current
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Quedó a medias") },
        text = {
            Text(
                "El teléfono cerró Iris antes de terminar $que. No quedó ningún archivo dañado y tus originales están igual.\n\n" +
                    "Para que no vuelva a pasar, en los ajustes de Iris activa «Inicio automático» y en batería elige «Sin restricciones».",
            )
        },
        confirmButton = {
            Button(onClick = {
                cerrar()
                abrir(
                    c, android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", c.packageName, null),
                    ), "Búscalo en Ajustes, Aplicaciones, Iris",
                )
            }) { Text("Abrir ajustes") }
        },
        dismissButton = { TextButton(onClick = cerrar) { Text("Entendido") } },
    )
}

private data class Destino(val pantalla: Pantalla, val editando: Medio?, val cortando: Medio?) {
    val hondo get() = if (editando != null || cortando != null) 2 else if (pantalla != Pantalla.Inicio) 1 else 0
}

@Composable
private fun Contenido(
    p: Pantalla,
    modelo: Modelo,
    parcial: Boolean,
    pedirAcceso: () -> Unit,
    ejecutar: (Pantalla, Accion) -> Unit,
    esconder: (List<Medio>) -> Unit,
    posiciones: List<LazyListState>,
    ampliar: (Medio, List<Medio>) -> Unit,
) {
    when (p) {
        Pantalla.Inicio -> Inicio(modelo, parcial, pedirAcceso, posiciones)
        Pantalla.Duplicadas -> Grupos(
            modelo, p, "Copias", modelo.duplicadas,
            "Son el mismo archivo repetido. Ya está marcado lo que sobra; la de la estrella se queda.",
            ejecutar,
        ) { x, l -> ampliar(x, l) }
        Pantalla.Parecidas -> Grupos(
            modelo, p, "Parecidas", modelo.parecidas,
            "La estrella es la de mejor resolución. Mantén presionada una foto para verla grande.",
            ejecutar,
        ) { x, l -> ampliar(x, l) }
        Pantalla.Borrosas -> Cuadricula(
            modelo, p, "Borrosas", modelo.borrosas,
            "De la más borrosa a la menos. Puede equivocarse: mira antes de borrar. ", ejecutar,
        ) { x, l -> ampliar(x, l) }
        Pantalla.Capturas -> {
            val lista = remember(modelo.medios) { modelo.medios.filter { it.esCaptura } }
            Cuadricula(modelo, p, "Capturas", lista, "", ejecutar) { x, l -> ampliar(x, l) }
        }
        Pantalla.Videos -> {
            val lista = remember(modelo.medios) { modelo.medios.filter { it.esVideo } }
            Cuadricula(modelo, p, "Videos", lista, "", ejecutar) { x, l -> ampliar(x, l) }
        }
        Pantalla.Papelera -> {
            var archivos by remember { mutableStateOf(modelo.papelera.isEmpty() && modelo.archivosTirados.isNotEmpty()) }
            val vaciar = LocalVaciar.current
            val cambiar: @Composable () -> Unit = {
                if (modelo.marcadasEn(p).isEmpty() && modelo.papelera.size + modelo.archivosTirados.size > 0) BotonBorrar(
                    "Vaciar todo · ${peso(modelo.papelera.total() + modelo.archivosTirados.sumOf { it.peso })}", { vaciar(false) },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), !modelo.preparando,
                )
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!archivos, { archivos = false }, { Text("Galería · ${modelo.papelera.size}") })
                    FilterChip(archivos, { archivos = true }, { Text("Archivos · ${modelo.archivosTirados.size}") })
                }
            }
            if (archivos) ArchivosTirados(modelo, cambiar)
            else Cuadricula(
                modelo, p, "Papelera", modelo.papelera,
                "Esto sigue ocupando espacio hasta que lo borres. ", ejecutar, cambiar,
            ) { x, l -> ampliar(x, l) }
        }
        Pantalla.Guiada -> Guiada(modelo, ejecutar) { x, l -> ampliar(x, l) }
        Pantalla.Escaner -> Escaner(modelo)
        Pantalla.Recuerdos -> Recuerdos(modelo) { x, l -> ampliar(x, l) }
        Pantalla.Deslizar -> Deslizar(modelo, ejecutar)
        Pantalla.Collage -> Collage(modelo)
        Pantalla.Varias -> VariasFotos(modelo)
        Pantalla.FotosLivianas -> AchicarFotos(modelo, ejecutar)
        Pantalla.Pdf -> FotosAPdf(modelo)
        Pantalla.FotosVideo -> FotosAVideo(modelo)
        Pantalla.Cortar -> ElegirVideo(modelo.medios, modelo::atras) { modelo.cortandoVideo = it }
        Pantalla.Privada -> Privada(modelo, esconder)
        Pantalla.Editar -> ElegirParaEditar(modelo.medios, modelo::atras) { modelo.editando = it }
        Pantalla.Comprimir -> Comprimir(modelo, ejecutar)
        Pantalla.Mapa -> Mapa { modelo.atras() }
        Pantalla.SinUsar -> SinUsar { modelo.atras() }
        Pantalla.WhatsApp -> Archivos(
            Fuente.WhatsApp, modelo.criterio(p), { modelo.ordenarPor(p, it) }, modelo::tirar,
        ) { modelo.atras() }
        Pantalla.Archivos -> Archivos(
            Fuente.Telefono,
            modelo.criterio(p), { modelo.ordenarPor(p, it) }, modelo::tirar,
        ) { modelo.atras() }
        Pantalla.Repetidos -> Archivos(
            Fuente.Repetidos, modelo.criterio(p), { modelo.ordenarPor(p, it) }, modelo::tirar,
        ) { modelo.atras() }
        Pantalla.Recibido -> Recibido(modelo, LocalEsconder.current)
        Pantalla.Bateria -> Bateria { modelo.atras() }
    }
}

/** true si Android deja mandar a la papelera y borrar sin su propia pregunta. */
fun sinPreguntas(c: android.content.Context) = Build.VERSION.SDK_INT >= 31 && android.provider.MediaStore.canManageMedia(c)

/** Lo mismo desde cualquier pantalla, sin pasarlo de una en una. */
val LocalEsconder = staticCompositionLocalOf<(List<Medio>) -> Unit> { {} }
/** true: solo lo que lleva más de una semana en la papelera. */
val LocalVaciar = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** Explica qué implica esconder, y que sin el permiso de ubicación se perdería el lugar. */
@Composable
private fun ConfirmarEsconder(l: List<Medio>, cerrar: () -> Unit, esconder: () -> Unit) {
    val c = LocalContext.current
    var ve by remember { mutableStateOf(puedeVerLugar(c)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ve = puedeVerLugar(c) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        ve = si
        // Si Android ya no pregunta, solo queda Ajustes.
        if (!si && (c as? android.app.Activity)?.shouldShowRequestPermissionRationale(LUGAR) == false) abrir(
            c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)),
            "Actívalo en los permisos de Iris",
        )
    }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text(if (l.size == 1) "¿Esconderla?" else "¿Esconder ${l.size}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Se cifra y sale de la galería. Desde ahí solo existe en Iris: si desinstalas la app o pierdes el " +
                        "teléfono sin haber hecho una copia, se pierde.",
                )
                if (!ve) {
                    Text(
                        "Iris no tiene permiso para leer la ubicación. Si sigues así, se guardará sin el lugar donde se tomó y " +
                            "ese dato no se podrá recuperar.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { permiso.launch(LUGAR) }) { Text("Dar permiso") }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                cerrar()
                esconder()
            }) { Text(if (ve) "Esconder" else "Esconder igual") }
        },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } },
    )
}

private const val LUGAR = android.Manifest.permission.ACCESS_MEDIA_LOCATION

@Composable
fun Marco(
    titulo: String,
    volver: () -> Unit,
    acciones: @Composable () -> Unit = {},
    abajo: @Composable () -> Unit = {},
    contenido: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotonIcono(Iconos.volver, "Volver", volver)
                // Con más letra que esto el título se corta contra los botones.
                Box(Modifier.weight(1f)) {
                    LetraContenida(1.3f) {
                        Text(
                            titulo, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        )
                    }
                }
                acciones()
            }
        },
        bottomBar = abajo,
        content = contenido,
    )
}

// ---------- Listas ----------

@Composable
fun Vacio(relleno: PaddingValues, texto: String) {
    Box(Modifier.fillMaxSize().padding(relleno).padding(32.dp), contentAlignment = Alignment.Center) {
        Text(texto, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarraBorrar(modelo: Modelo, p: Pantalla, lista: List<Medio>, ejecutar: (Pantalla, Accion) -> Unit) {
    val ids = modelo.marcadasEn(p)
    val elegidas = lista.filter { it.id in ids }
    if (elegidas.isEmpty()) return
    BarraElegidas(elegidos(elegidas.size, elegidas.total())) {
        if (p == Pantalla.Papelera) {
            OutlinedButton(onClick = { ejecutar(p, Accion.Restaurar) }, enabled = !modelo.preparando) { Text("Restaurar") }
            BotonBorrar("Borrar", { ejecutar(p, Accion.Borrar) }, Modifier.weight(1f), !modelo.preparando)
        } else {
            Mas(modelo, p, elegidas)
            BotonBorrar("A la papelera", { ejecutar(p, Accion.Papelera) }, Modifier.weight(1f), !modelo.preparando)
        }
    }
}

/** Lo demás que se puede hacer con varias a la vez. */
@Composable
private fun Mas(modelo: Modelo, p: Pantalla, elegidas: List<Medio>) {
    var abierto by remember { mutableStateOf(false) }
    var compartiendo by remember { mutableStateOf(false) }
    val esconder = LocalEsconder.current
    val fotos = elegidas.none { it.esVideo }
    Box {
        BotonIcono(Iconos.puntos, "Más opciones", { abierto = true }, lado = 50.dp)
        Menu(abierto, { abierto = false }) {
            @Composable
            fun opcion(icono: ImageVector, texto: String, hacer: () -> Unit) = DropdownMenuItem(
                { Text(texto) },
                {
                    abierto = false
                    hacer()
                },
                leadingIcon = { Icon(icono, null, Modifier.size(24.dp)) },
            )
            opcion(Iconos.enviar, "Compartir") { compartiendo = true }
            opcion(Iconos.candado, "Esconder") { esconder(elegidas) }
            if (fotos && elegidas.size <= 50) opcion(Iconos.documento, "Convertir en PDF") {
                modelo.paraPdf = elegidas
                modelo.visitar(Pantalla.Pdf, p)
            }
            if (fotos && elegidas.size in 2..6) opcion(Iconos.rejilla, "Collage") {
                modelo.paraCollage = elegidas
                modelo.visitar(Pantalla.Collage, p)
            }
            if (elegidas.all { it.esVideo } && modelo.compresor.actual == null) opcion(Iconos.comprimir, "Comprimir") {
                modelo.compresor.limpiarResultados()
                modelo.comprimir(elegidas, Calidad.Alta)
                modelo.desmarcarTodas(p)
                modelo.visitar(Pantalla.Comprimir, p)
            }
        }
    }
    if (compartiendo) Compartir(elegidas, { modelo.mensaje = it }) { compartiendo = false }
}

@Composable
fun elegidos(cuantos: Int, bytes: Long) = (if (cuantos == 1) "1 elegido" else "$cuantos elegidos") + " · ${peso(bytes)}"

@Composable
fun Ordenar(actual: Criterio, opciones: List<Criterio>, elegir: (Criterio) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp)) {
        TextButton(onClick = { abierto = true }) {
            Text(actual.texto)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Cambiar orden")
        }
        Menu(abierto, { abierto = false }) {
            opciones.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.texto) },
                    onClick = {
                        abierto = false
                        elegir(c)
                    },
                    trailingIcon = {
                        if (c == actual) Icon(Icons.Filled.Check, contentDescription = "Elegido")
                    },
                )
            }
        }
    }
}

@Composable
private fun Cuadricula(
    modelo: Modelo,
    p: Pantalla,
    titulo: String,
    sinOrden: List<Medio>,
    ayuda: String,
    ejecutar: (Pantalla, Accion) -> Unit,
    arriba: @Composable () -> Unit = {},
    ampliar: (Medio, List<Medio>) -> Unit,
) {
    val criterio = modelo.criterio(p)
    val lista = remember(sinOrden, criterio) {
        if (criterio == Criterio.Borrosas) sinOrden else criterio.ordenar(sinOrden)
    }
    val opciones = Criterio.basicos + Criterio.Nombre +
        when (p) {
            Pantalla.Videos -> listOf(Criterio.Duracion)
            Pantalla.Borrosas -> listOf(Criterio.Borrosas)
            else -> emptyList()
        }
    val ids = modelo.marcadasEn(p)
    Marco(
        titulo,
        volver = modelo::atras,
        acciones = {
            if (lista.isNotEmpty()) {
                val todas = ids.size == lista.size
                TextButton(onClick = {
                    if (todas) modelo.desmarcarTodas(p) else modelo.marcarTodas(p, lista)
                }) { Text(if (todas) "Ninguna" else "Marcar todo") }
            }
        },
        abajo = { BarraBorrar(modelo, p, lista, ejecutar) },
    ) { relleno ->
        if (lista.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(relleno)) {
                arriba()
                Vacio(PaddingValues(0.dp), "No hay nada aquí")
            }
        } else {
            Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) {
                arriba()
                Text(
                    "${ayuda}Toca para marcar, mantén presionado para ver.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Ordenar(criterio, opciones) { modelo.ordenarPor(p, it) }
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp),
                    contentPadding = relleno.alFondo(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(lista, key = { it.id }) { m ->
                        Celda(m, m.id in ids, false, Modifier.aspectRatio(1f), { ampliar(m, lista) }) {
                            modelo.alternar(p, m)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Grupos(
    modelo: Modelo,
    p: Pantalla,
    titulo: String,
    sinOrden: List<List<Medio>>,
    ayuda: String,
    ejecutar: (Pantalla, Accion) -> Unit,
    ampliar: (Medio, List<Medio>) -> Unit,
) {
    val criterio = modelo.criterio(p)
    val grupos = remember(sinOrden, criterio) { criterio.ordenarGrupos(sinOrden) }
    val ids = modelo.marcadasEn(p)
    var comparando by remember { mutableStateOf<List<Medio>?>(null) }
    comparando?.let { g ->
        Comparar(
            g,
            terminar = { perdedoras ->
                modelo.marcarPerdedoras(g, perdedoras)
                comparando = null
            },
            cerrar = { comparando = null },
        )
    }
    Marco(
        titulo,
        volver = modelo::atras,
        acciones = {
            if (ids.isNotEmpty()) TextButton(onClick = { modelo.desmarcarTodas(p) }) { Text("Ninguna") }
            else if (p == Pantalla.Duplicadas && grupos.isNotEmpty()) TextButton(onClick = { modelo.marcarCopias() }) { Text("Marcar todo") }
        },
        abajo = { BarraBorrar(modelo, p, grupos.flatten(), ejecutar) },
    ) { relleno ->
        if (grupos.isEmpty()) {
            Vacio(relleno, if (modelo.avance != null) "Todavía estoy analizando tus fotos" else "No encontré ninguna")
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(relleno.soloArriba()),
                contentPadding = relleno.alFondo(arriba = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item {
                    Text(
                        ayuda,
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Ordenar(criterio, Criterio.basicos) { modelo.ordenarPor(p, it) }
                }
                items(grupos, key = { it.first().id }) { g ->
                    Column {
                        Text(
                            "${g.size} iguales · ${peso(g.total())}".let { if (p == Pantalla.Parecidas) it.replace("iguales", "parecidas") else it },
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            fontWeight = FontWeight.SemiBold,
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(g, key = { it.id }) { m ->
                                Celda(
                                    m, m.id in ids, m.id == g.first().id,
                                    Modifier.size(132.dp), { ampliar(m, g) },
                                ) { modelo.alternar(p, m) }
                            }
                        }
                        if (p == Pantalla.Parecidas) FlowRow(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(onClick = { comparando = g }) { Text("Comparar") }
                            TextButton(onClick = { modelo.marcarMenosLaMejor(g) }) { Text("Dejar la mejor") }
                            TextButton(onClick = { modelo.noSonParecidas(g) }) { Text("Son distintas") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Celda(
    m: Medio,
    marcada: Boolean,
    mejor: Boolean,
    modifier: Modifier,
    ampliar: () -> Unit,
    soloVer: Boolean = false,
    alternar: () -> Unit,
) {
    val forma = RoundedCornerShape(10.dp)
    val rojo = MaterialTheme.colorScheme.error
    Box(
        modifier.clip(forma)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = alternar,
                onLongClick = ampliar,
                onClickLabel = if (soloVer) "Ver grande" else if (marcada) "Desmarcar" else "Marcar para borrar",
                onLongClickLabel = "Ver grande",
            )
            .semantics { selected = marcada }
            .then(if (marcada) Modifier.border(3.dp, rojo, forma) else Modifier),
    ) {
        Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop)
        if (marcada) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            Icon(
                Icons.Filled.Check, contentDescription = "Marcada",
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp)
                    .background(rojo, CircleShape).padding(3.dp),
                tint = MaterialTheme.colorScheme.onError,
            )
        }
        if (mejor) {
            Icon(
                Icons.Filled.Star, contentDescription = "Sugerida para conservar",
                Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(4.dp),
                tint = Color(0xFFFFD76A),
            )
        }
        val pie = if (m.esVideo && m.duracion > 0) {
            "${DateUtils.formatElapsedTime(m.duracion / 1000)} · ${peso(m.peso)}"
        } else {
            peso(m.peso)
        }
        LetraContenida(1f) { Text(
            pie,
            Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
            maxLines = 1,
            style = MaterialTheme.typography.labelSmall,
        ) }
    }
}

@Composable
fun Foto(m: Medio, lado: Int, modifier: Modifier, escala: ContentScale) {
    val resolver = LocalContext.current.contentResolver
    key(m.id, lado) {
        val imagen by produceState(Miniaturas.lista(m, lado)) {
            if (value == null) value = Miniaturas.cargar(resolver, m, lado)
        }
        imagen?.let { Image(it, contentDescription = m.nombre, modifier = modifier, contentScale = escala) }
    }
}

/** Lo que se está viendo en grande y las demás de la misma lista, para pasar de una a otra. */
class Vista(val lista: List<Medio>, val inicio: Int, val de: Pantalla)

private fun vistaDe(m: Medio, lista: List<Medio>, de: Pantalla): Vista =
    lista.indexOfFirst { it.id == m.id }.let { if (it < 0) Vista(listOf(m), 0, de) else Vista(lista, it, de) }

@Composable
private fun Ampliada(v: Vista, modelo: Modelo, p: Pantalla, esconder: (List<Medio>) -> Unit, editar: (Medio) -> Unit, cerrar: () -> Unit) {
    val contexto = LocalContext.current
    val paginas = rememberPagerState(v.inicio) { v.lista.size }
    val zoom = remember(paginas.settledPage) { Zoom() }
    val quieta by remember(zoom) { derivedStateOf { zoom.escala == 1f } }
    val m = v.lista[paginas.currentPage.coerceIn(v.lista.indices)]
    var compartiendo by remember { mutableStateOf<Medio?>(null) }
    Dialog(cerrar, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotonIcono(Iconos.cerrar, "Cerrar", cerrar)
                Column(Modifier.weight(1f)) {
                    LetraContenida(1.3f) {
                        Text(
                            DateUtils.formatDateTime(
                                contexto, m.momento,
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                            ),
                            color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            (if (v.lista.size > 1) "${paginas.currentPage + 1} de ${v.lista.size} · " else "") + peso(m.peso), color = Color.White.copy(alpha = .7f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            HorizontalPager(
                paginas, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 14.dp, key = { v.lista[it].id },
                // Con la foto acercada, arrastrar la mueve en vez de pasar a la siguiente.
                userScrollEnabled = quieta,
            ) { i ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val x = v.lista[i]
                    FotoConZoom(x, if (i == paginas.settledPage) zoom else remember { Zoom() }, Modifier.fillMaxSize(), i == paginas.settledPage)
                    if (x.esVideo) BotonIcono(Iconos.reproducir, "Reproducir", { verVideo(contexto, x.uri) }, lado = 72.dp)
                }
            }
            val marcable = p in setOf(
                Pantalla.Duplicadas, Pantalla.Parecidas, Pantalla.Capturas, Pantalla.Videos, Pantalla.Borrosas, Pantalla.Papelera,
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (marcable) {
                    val si = m.id in modelo.marcadasEn(p)
                    AccionVista(if (si) Iconos.casilla else Iconos.casillaVacia, if (si) "Quitar marca" else "Marcar", si) { modelo.alternar(p, m) }
                }
                if (p != Pantalla.Papelera) {
                    AccionVista(Iconos.enviar, "Compartir") { compartiendo = m }
                    AccionVista(if (m.esVideo) Iconos.tijeras else Iconos.lapiz, if (m.esVideo) "Recortar" else "Editar") { editar(m) }
                    AccionVista(Iconos.candado, "Esconder") {
                        cerrar()
                        esconder(listOf(m))
                    }
                }
            }
        }
        compartiendo?.let { x -> Compartir(listOf(x), { modelo.mensaje = it }) { compartiendo = null } }
    }
}

@Composable
private fun AccionVista(icono: ImageVector, texto: String, activa: Boolean = false, hacer: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = hacer).padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val color = if (activa) MaterialTheme.colorScheme.error else Color.White
    Icon(icono, null, Modifier.size(26.dp), tint = color)
    LetraContenida(1.1f) { Text(texto, color = color, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
}

fun verVideo(c: android.content.Context, uri: android.net.Uri) = abrir(
    c, Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    "No pude abrir el video",
)

// ---------- Modo deslizar ----------

@Composable
private fun Deslizar(modelo: Modelo, ejecutar: (Pantalla, Accion) -> Unit) {
    val p = Pantalla.Deslizar
    val todas = remember(modelo.medios, modelo.orden, modelo.grupo) { modelo.enOrden() }
    val fuera = modelo.marcadasEn(p)
    val mudanzas = modelo.mudanzas
    val cola = remember(todas, modelo.conservadas, fuera, mudanzas) {
        todas.asSequence().filter { it.id !in modelo.conservadas && it.id !in fuera && it.id !in mudanzas }.take(2).toList()
    }
    var mudando by remember { mutableStateOf<Medio?>(null) }
    mudando?.let { m -> ElegirCarpeta(modelo.medios, m.carpeta, { mudando = null }) {
        mudando = null
        modelo.mudar(m, it)
    } }
    val faltan = remember(todas, modelo.conservadas, fuera, mudanzas) { modelo.porRevisar(todas) }
    Marco(
        "$faltan por revisar",
        volver = modelo::atras,
        acciones = {
            BotonIcono(Iconos.deshacer, "Deshacer", { modelo.deshacer() }, enabled = modelo.historial.isNotEmpty())
        },
        abajo = {
            // Una columna vacía cuenta como barra y quita el margen de los gestos.
            if (mudanzas.isEmpty()) BarraBorrar(modelo, p, modelo.medios, ejecutar) else Column {
                Button(
                    onClick = { ejecutar(p, Accion.Mover) }, enabled = !modelo.preparando,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .then(if (fuera.isEmpty()) Modifier.navigationBarsPadding() else Modifier),
                ) { Text("Mover ${cuantos(mudanzas.size, "foto", "fotos")} a su carpeta") }
                BarraBorrar(modelo, p, modelo.medios, ejecutar)
            }
        },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 16.dp)) {
            val grupos = remember(modelo.medios) { modelo.grupos() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Desplegable(
                    grupos.firstOrNull { it.first == modelo.grupo }?.second?.substringBefore(" ·") ?: "Todas",
                    grupos.map { (k, t) -> t to { modelo.elegirGrupo(k) } },
                )
                Desplegable(modelo.orden.texto, Orden.entries.map { o -> o.texto to { modelo.orden = o } })
            }
            val actual = cola.firstOrNull()
            if (actual == null) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (modelo.grupo == "todas") "Ya revisaste todas" else "Ya terminaste este grupo")
                    TextButton(onClick = { modelo.repasarTodo() }) { Text("Empezar de nuevo") }
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                    val ancho = constraints.maxWidth.toFloat()
                    // La siguiente se dibuja debajo para que ya esté cargada.
                    cola.getOrNull(1)?.let { s ->
                        key(s.id) { Tarjeta(s, ancho, activa = false) {} }
                    }
                    key(actual.id) { Tarjeta(actual, ancho, activa = true, subir = { mudando = actual }) { modelo.decidir(actual, it) } }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    TextButton(onClick = { mudando = actual }) { Text("↑ Mover a…") }
                    modelo.ultimasCarpetas.filter { it != actual.carpeta }.forEach { x ->
                        TextButton(onClick = { modelo.mudar(actual, x) }) { Text("A ${Carpetas.nombre(x)}") }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { modelo.decidir(actual, true) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) { Text("← Quitar") }
                    Button(
                        onClick = { modelo.decidir(actual, false) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Conservar →") }
                }
            }
        }
    }
}

@Composable
private fun Tarjeta(m: Medio, ancho: Float, activa: Boolean, subir: () -> Unit = {}, decidir: (Boolean) -> Unit) {
    val corrida = remember { Animatable(0f) }
    val subida = remember { Animatable(0f) }
    val alcance = rememberCoroutineScope()
    val gesto = if (!activa) Modifier else Modifier.pointerInput(ancho) {
        detectDragGestures(
            onDragEnd = {
                alcance.launch {
                    val x = corrida.value
                    val arriba = subida.value
                    launch { subida.animateTo(0f) }
                    if (arriba < -ancho * .30f && -arriba > abs(x)) {
                        corrida.animateTo(0f)
                        subir()
                    } else if (abs(x) > ancho * 0.28f) {
                        corrida.animateTo(if (x < 0) -ancho * 1.4f else ancho * 1.4f)
                        decidir(x < 0)
                    } else {
                        corrida.animateTo(0f)
                    }
                }
            },
            onDragCancel = { alcance.launch { corrida.animateTo(0f) }; alcance.launch { subida.animateTo(0f) } },
        ) { cambio, delta ->
            cambio.consume()
            alcance.launch { corrida.snapTo(corrida.value + delta.x) }
            alcance.launch { subida.snapTo((subida.value + delta.y).coerceAtMost(0f)) }
        }
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                translationX = corrida.value
                translationY = subida.value
                rotationZ = corrida.value / ancho * 10f
            }
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(gesto),
    ) {
        Foto(m, 1080, Modifier.fillMaxSize(), ContentScale.Fit)
        // Solo se redibuja al cambiar de lado, no en cada cuadro del arrastre.
        val lado by remember(ancho) {
            derivedStateOf { corrida.value.let { if (abs(it) <= ancho * 0.08f) 0 else if (it < 0) -1 else 1 } }
        }
        if (lado != 0) {
            val borra = lado < 0
            Text(
                if (borra) "Quitar" else "Conservar",
                Modifier.align(if (borra) Alignment.TopEnd else Alignment.TopStart).padding(18.dp)
                    .background(
                        if (borra) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (borra) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            "${m.carpeta.trimEnd('/').substringAfterLast('/')} · ${peso(m.peso)}",
            Modifier.align(Alignment.BottomStart).padding(14.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
