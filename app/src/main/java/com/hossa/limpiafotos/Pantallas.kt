package com.hossa.limpiafotos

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
import android.widget.Toast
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
    ejecutar: (Pantalla, Accion) -> Unit,
    esconder: (List<Medio>) -> Unit,
) {
    val contexto = LocalContext.current
    var ampliada by remember { mutableStateOf<Medio?>(null) }
    val posiciones = List(Seccion.entries.size) { rememberLazyListState() }

    LaunchedEffect(modelo.mensaje) {
        modelo.mensaje?.let {
            Toast.makeText(contexto, it, Toast.LENGTH_LONG).show()
            modelo.mensaje = null
        }
    }

    // La pantalla no se apaga durante el análisis, porque Android lo pausaría.
    val vista = LocalView.current
    val analizando = modelo.avance != null || modelo.compresor.actual != null ||
        modelo.compresor.cortando || modelo.trabajoCofre != null
    DisposableEffect(analizando) {
        vista.keepScreenOn = analizando
        onDispose { vista.keepScreenOn = false }
    }

    BackHandler(
        enabled = modelo.editando == null && modelo.cortandoVideo == null &&
            (modelo.pantalla != Pantalla.Inicio || modelo.seccion != Seccion.Limpiar),
    ) { if (modelo.pantalla != Pantalla.Inicio) modelo.atras() else modelo.seccion = Seccion.Limpiar }

    val destino = Destino(modelo.pantalla, modelo.editando, modelo.cortandoVideo)
    AnimatedContent(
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
            x.editando != null -> Editor(x.editando, alGuardar = modelo::recargar) { modelo.editando = null }
            x.cortando != null -> CortarVideo(modelo, x.cortando) { modelo.cortandoVideo = null }
            else -> Contenido(x.pantalla, modelo, parcial, pedirAcceso, ejecutar, esconder, posiciones) { ampliada = it }
        }
    }

    ampliada?.let { m ->
        val editar = {
            ampliada = null
            if (m.esVideo) modelo.cortandoVideo = m else modelo.editando = m
        }
        Ampliada(m, if (modelo.pantalla == Pantalla.Papelera) null else editar) { ampliada = null }
    }
    modelo.liberado?.let { b ->
        BackHandler { modelo.liberado = null }
        Celebracion(b) { modelo.liberado = null }
    }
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
    ampliar: (Medio) -> Unit,
) {
    when (p) {
        Pantalla.Inicio -> Inicio(modelo, parcial, pedirAcceso, posiciones)
        Pantalla.Duplicadas -> Grupos(
            modelo, p, "Copias", modelo.duplicadas,
            "Son el mismo archivo repetido. Ya está marcado lo que sobra; la de la estrella se queda.",
            ejecutar,
        ) { ampliar(it) }
        Pantalla.Parecidas -> Grupos(
            modelo, p, "Parecidas", modelo.parecidas,
            "La estrella es la de mejor resolución. Mantén presionada una foto para verla grande.",
            ejecutar,
        ) { ampliar(it) }
        Pantalla.Borrosas -> Cuadricula(
            modelo, p, "Borrosas", modelo.borrosas,
            "De la más borrosa a la menos. Puede equivocarse: mira antes de borrar. ", ejecutar,
        ) { ampliar(it) }
        Pantalla.Capturas -> {
            val lista = remember(modelo.medios) { modelo.medios.filter { it.esCaptura } }
            Cuadricula(modelo, p, "Capturas", lista, "", ejecutar) { ampliar(it) }
        }
        Pantalla.Videos -> {
            val lista = remember(modelo.medios) { modelo.medios.filter { it.esVideo } }
            Cuadricula(modelo, p, "Videos", lista, "", ejecutar) { ampliar(it) }
        }
        Pantalla.Papelera -> {
            var archivos by remember { mutableStateOf(false) }
            val cambiar: @Composable () -> Unit = {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!archivos, { archivos = false }, { Text("Galería · ${modelo.papelera.size}") })
                    FilterChip(archivos, { archivos = true }, { Text("Archivos · ${modelo.archivosTirados.size}") })
                }
            }
            if (archivos) ArchivosTirados(modelo, cambiar)
            else Cuadricula(
                modelo, p, "Papelera", modelo.papelera,
                "Esto sigue ocupando espacio hasta que lo borres. ", ejecutar, cambiar,
            ) { ampliar(it) }
        }
        Pantalla.Guiada -> Guiada(modelo, ejecutar) { ampliar(it) }
        Pantalla.Escaner -> Escaner(modelo)
        Pantalla.Recuerdos -> Recuerdos(modelo) { ampliar(it) }
        Pantalla.Deslizar -> Deslizar(modelo, ejecutar)
        Pantalla.Collage -> Collage(modelo)
        Pantalla.Pdf -> FotosAPdf(modelo)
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
        Pantalla.Bateria -> Bateria { modelo.atras() }
    }
}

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
            BotonBorrar("A la papelera", { ejecutar(p, Accion.Papelera) }, Modifier.weight(1f), !modelo.preparando)
        }
    }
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
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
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
    ampliar: (Medio) -> Unit,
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
                }) { Text(if (todas) "Ninguna" else "Todas") }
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
                        Celda(m, m.id in ids, false, Modifier.aspectRatio(1f), { ampliar(m) }) {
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
    ampliar: (Medio) -> Unit,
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
                                    Modifier.size(132.dp), { ampliar(m) },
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
                onClickLabel = if (marcada) "Desmarcar" else "Marcar para borrar",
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

@Composable
private fun Ampliada(m: Medio, editar: (() -> Unit)?, cerrar: () -> Unit) {
    val contexto = LocalContext.current
    Dialog(cerrar, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            FotoConZoom(m, remember { Zoom() }, Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.nombre, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${m.carpeta.trimEnd('/')} · ${peso(m.peso)}",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (m.esVideo) {
                    IconButton(onClick = {
                        try {
                            contexto.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, "video/*")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            )
                        } catch (e: Exception) {
                            Toast.makeText(contexto, "No pude abrir el video", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Reproducir", tint = Color.White)
                    }
                }
                if (editar != null) TextButton(onClick = editar) { Text(if (m.esVideo) "Recortar" else "Editar", color = Color.White) }
                TextButton(onClick = cerrar) { Text("Cerrar", color = Color.White) }
            }
        }
    }
}

// ---------- Modo deslizar ----------

@Composable
private fun Deslizar(modelo: Modelo, ejecutar: (Pantalla, Accion) -> Unit) {
    val p = Pantalla.Deslizar
    val todas = remember(modelo.medios, modelo.orden) { modelo.enOrden() }
    val fuera = modelo.marcadasEn(p)
    val cola = remember(todas, modelo.conservadas, fuera) {
        todas.asSequence().filter { it.id !in modelo.conservadas && it.id !in fuera }.take(2).toList()
    }
    val faltan = remember(todas, modelo.conservadas, fuera) { modelo.porRevisar() }
    Marco(
        "$faltan por revisar",
        volver = modelo::atras,
        acciones = {
            BotonIcono(Iconos.deshacer, "Deshacer", { modelo.deshacer() }, enabled = modelo.historial.isNotEmpty())
        },
        abajo = { BarraBorrar(modelo, p, modelo.medios, ejecutar) },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 16.dp)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Orden.entries.forEach { o ->
                    FilterChip(modelo.orden == o, { modelo.orden = o }, { Text(o.texto) })
                }
            }
            val actual = cola.firstOrNull()
            if (actual == null) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Ya revisaste todas")
                    TextButton(onClick = { modelo.repasarTodo() }) { Text("Empezar de nuevo") }
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)) {
                    val ancho = constraints.maxWidth.toFloat()
                    // La siguiente se dibuja debajo para que ya esté cargada.
                    cola.getOrNull(1)?.let { s ->
                        key(s.id) { Tarjeta(s, ancho, activa = false) {} }
                    }
                    key(actual.id) { Tarjeta(actual, ancho, activa = true) { modelo.decidir(actual, it) } }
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
private fun Tarjeta(m: Medio, ancho: Float, activa: Boolean, decidir: (Boolean) -> Unit) {
    val corrida = remember { Animatable(0f) }
    val alcance = rememberCoroutineScope()
    val gesto = if (!activa) Modifier else Modifier.pointerInput(ancho) {
        detectDragGestures(
            onDragEnd = {
                alcance.launch {
                    val x = corrida.value
                    if (abs(x) > ancho * 0.28f) {
                        corrida.animateTo(if (x < 0) -ancho * 1.4f else ancho * 1.4f)
                        decidir(x < 0)
                    } else {
                        corrida.animateTo(0f)
                    }
                }
            },
            onDragCancel = { alcance.launch { corrida.animateTo(0f) } },
        ) { cambio, delta ->
            cambio.consume()
            alcance.launch { corrida.snapTo(corrida.value + delta.x) }
        }
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                translationX = corrida.value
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
