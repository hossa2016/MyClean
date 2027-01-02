package com.hossa.limpiafotos

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign
import android.os.Environment
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private enum class Paso(val titulo: String, val ayuda: String) {
    // Primero lo que suele pesar más, y que además no necesita esperar el análisis.
    Videos("Videos grandes", "Marca los que ya no quieras, o hazlos más livianos sin borrarlos."),
    WhatsApp("WhatsApp", "Suele ser lo que más espacio ocupa sin que uno se dé cuenta."),
    Copias("Copias exactas", "Son archivos idénticos. Ya marqué los que sobran; la de la estrella se queda."),
    Capturas("Capturas viejas", "Tienen más de 30 días. Marca las que ya no necesites; ojo con los comprobantes de pago."),
    Borrosas("Fotos borrosas", "Marca solo las que no quieras. Mantén presionada una para verla grande."),
    Papelera("Vaciar la papelera", "Este es el paso que de verdad libera el espacio."),
}

/** De qué lista son las fotos que se ven en ese paso. */
fun pantallaDelPaso(i: Int): Pantalla? = when (Paso.entries.getOrNull(i)) {
    Paso.Copias -> Pantalla.Duplicadas
    Paso.Capturas -> Pantalla.Capturas
    Paso.Borrosas -> Pantalla.Borrosas
    Paso.Videos -> Pantalla.Videos
    else -> null
}

/** Lleva de la mano por lo que conviene limpiar, saltándose lo que no tiene nada. */
@Composable
fun Guiada(modelo: Modelo, ejecutar: (Pantalla, Accion) -> Unit, ampliar: (Medio, List<Medio>) -> Unit) {
    val c = LocalContext.current
    val hace30 = remember { System.currentTimeMillis() - 30L * 86_400_000 }
    val capturas = remember(modelo.medios) {
        modelo.medios.filter { it.esCaptura && it.momento < hace30 }.sortedBy { it.momento }
    }
    val videos = remember(modelo.medios) { modelo.resumen.videos.filter { it.peso > 50_000_000 } }
    val enWhatsApp = modelo.pasoGuia == Paso.WhatsApp.ordinal
    // Medirlo recorre muchas carpetas: solo cuando de verdad toca.
    val whatsapp by produceState<Long?>(null, enWhatsApp) {
        if (enWhatsApp) value = if (!Environment.isExternalStorageManager()) -1L
        else withContext(Dispatchers.IO) { BuscaArchivos.deWhatsApp(raices(c)) { isActive }.sumOf { it.peso } }
    }
    val tirado = modelo.papelera.total() + modelo.archivosTirados.sumOf { it.peso }

    val comparando = modelo.avance != null

    fun hay(p: Paso) = when (p) {
        Paso.Copias -> comparando || modelo.duplicadas.isNotEmpty()
        Paso.Capturas -> capturas.isNotEmpty()
        Paso.Borrosas -> comparando || modelo.borrosas.isNotEmpty()
        Paso.Videos -> videos.isNotEmpty()
        Paso.WhatsApp -> whatsapp != 0L
        Paso.Papelera -> tirado > 0
    }

    if (!modelo.cargado) {
        Marco("Limpieza", modelo::atras) { r -> Vacio(r, "Abriendo tu galería…") }
        return
    }
    val paso = Paso.entries.getOrNull(modelo.pasoGuia)
    // El último paso con algo ya limpio no se salta, para que se vea que quedó listo.
    var visto by remember { mutableStateOf<Paso?>(null) }
    if (paso != null && !hay(paso) && visto != paso) {
        // Mientras se va de la pantalla ya no debe avanzar.
        LaunchedEffect(paso) { if (modelo.pantalla == Pantalla.Guiada) modelo.pasoGuia += 1 }
        return
    }
    LaunchedEffect(paso) {
        visto = paso
        // Que no quede marcado algo que aquí no se ve.
        if (paso == Paso.Videos && modelo.pantalla == Pantalla.Guiada) modelo.dejarMarcadas(Pantalla.Videos, videos)
    }
    val seguir = {
        // Las marqué yo para este paso: si se salta, no quedan esperando en Capturas.
        if (paso == Paso.Capturas) modelo.desmarcarTodas(Pantalla.Capturas)
        modelo.pasoGuia += 1
    }
    val salir = {
        if (paso == Paso.Capturas) modelo.desmarcarTodas(Pantalla.Capturas)
        modelo.empezarGuia()
        modelo.atras()
    }
    // El gesto de volver tiene que dejar todo igual que la flecha.
    BackHandler(onBack = salir)
    val esperando = (paso == Paso.Copias && modelo.duplicadas.isEmpty() || paso == Paso.Borrosas && modelo.borrosas.isEmpty()) && comparando
    val terminado = paso != null && (!hay(paso) || paso == Paso.WhatsApp && modelo.vioWhatsApp)

    val marcarTodo = paso == Paso.Capturas && capturas.isNotEmpty() && modelo.marcadasEn(Pantalla.Capturas).isEmpty()
    Marco(
        // Con dos botones arriba el título no cabe, y el paso ya trae el suyo.
        if (marcarTodo) "" else "Limpieza", salir,
        acciones = {
            if (marcarTodo) {
                TextButton(onClick = { modelo.marcarTodas(Pantalla.Capturas, capturas) }) { Text("Marcar todo") }
            }
            if (paso != null && !terminado) TextButton(onClick = seguir) { Text("Saltar") }
        },
        abajo = {
            Column(
                Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val p = pantallaDelPaso(modelo.pasoGuia)
                if (p != null) {
                    val ids = modelo.marcadasEn(p)
                    val elegidas = modelo.medios.filter { it.id in ids }
                    if (elegidas.isNotEmpty()) {
                        Text(
                            elegidos(elegidas.size, elegidas.total()), Modifier.fillMaxWidth(),
                            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        )
                        if (paso == Paso.Videos && modelo.compresor.actual == null) OutlinedButton(onClick = {
                            modelo.comprimir(elegidas, Calidad.Alta)
                            modelo.desmarcarTodas(p)
                            modelo.visitar(Pantalla.Comprimir, Pantalla.Guiada)
                        }, modifier = Modifier.fillMaxWidth()) { Text("Hacerlos más livianos") }
                        BotonBorrar(
                            "A la papelera", { ejecutar(p, Accion.Papelera) }, Modifier.fillMaxWidth(), !modelo.preparando,
                        )
                    }
                }
                if (terminado) Button(onClick = seguir, modifier = Modifier.fillMaxWidth()) { Text("Seguir") }
                if (paso == null) Button(onClick = salir, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
            }
        },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno.soloArriba()).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Paso.entries.forEach { x ->
                    val hecho = x.ordinal <= modelo.pasoGuia
                    Box(
                        Modifier.weight(1f).height(5.dp).background(
                            if (hecho) Brush.linearGradient(brillo())
                            else Brush.linearGradient(List(2) { MaterialTheme.colorScheme.onBackground.copy(alpha = .14f) }),
                            CircleShape,
                        ),
                    )
                }
            }
            if (paso == null) {
                Column(
                    Modifier.fillMaxSize().padding(bottom = relleno.calculateBottomPadding()),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(96.dp).background(Brush.linearGradient(brillo()), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Iconos.listo, null, Modifier.size(54.dp), tint = MaterialTheme.colorScheme.background) }
                    Spacer(Modifier.height(20.dp))
                    Text("Todo revisado", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    if (modelo.liberadoGuia > 0) Text(
                        "Liberaste ${peso(modelo.liberadoGuia)}", style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                    )
                    Apagado("Tienes ${peso(modelo.espacioLibre)} libres")
                    if (tirado > 0) {
                        Spacer(Modifier.height(18.dp))
                        Text("Quedan ${peso(tirado)} en la papelera, que siguen ocupando espacio.", textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        LocalVaciar.current.let { vaciar -> BotonBorrar("Vaciar ahora", { vaciar(false) }, enabled = !modelo.preparando) }
                    }
                }
                return@Column
            }
            Text(paso.titulo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Apagado(
                if (esperando) "Todavía estoy comparando tus fotos: ${((modelo.avance ?: 0f) * 100).toInt()} %. Puedes esperar o saltar este paso."
                else if (hay(paso)) paso.ayuda else "Listo, aquí ya no queda nada.",
            )
            Spacer(Modifier.height(10.dp))
            when (paso) {
                Paso.Copias -> {
                    val mejores = remember(modelo.duplicadas) { modelo.duplicadas.mapTo(HashSet()) { it.first().id } }
                    Rejilla(modelo.duplicadas.flatten(), modelo, Pantalla.Duplicadas, mejores, ampliar, relleno)
                }
                Paso.Capturas -> Rejilla(capturas, modelo, Pantalla.Capturas, emptySet(), ampliar, relleno)
                Paso.Borrosas -> Rejilla(modelo.borrosas, modelo, Pantalla.Borrosas, emptySet(), ampliar, relleno)
                Paso.Videos -> Rejilla(videos, modelo, Pantalla.Videos, emptySet(), ampliar, relleno)
                Paso.WhatsApp -> {
                    val w = whatsapp
                    Column(Modifier.fillMaxWidth().cristal().padding(20.dp)) {
                        Text(
                            if (w == null) "Midiendo…" else if (w < 0) "Falta un permiso" else peso(w),
                            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                        )
                        Apagado(
                            if (w != null && w < 0) "Ábrelo para dar acceso a los archivos."
                            else "Ordenado por peso, para que empieces por lo más grande.",
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                modelo.vioWhatsApp = true
                                modelo.visitar(Pantalla.WhatsApp, Pantalla.Guiada)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Revisar WhatsApp") }
                    }
                }
                Paso.Papelera -> Vaciar(modelo)
            }
        }
    }
}

@Composable
private fun Rejilla(lista: List<Medio>, modelo: Modelo, p: Pantalla, mejores: Set<Long>, ampliar: (Medio, List<Medio>) -> Unit, relleno: PaddingValues) {
    val ids = modelo.marcadasEn(p)
    LazyVerticalGrid(
        GridCells.Adaptive(110.dp),
        contentPadding = relleno.alFondo(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(lista, key = { it.id }) { m ->
            Celda(m, m.id in ids, m.id in mejores, Modifier.aspectRatio(1f), { ampliar(m, lista) }) { modelo.alternar(p, m) }
        }
    }
}

@Composable
private fun Vaciar(modelo: Modelo) {
    val galeria = modelo.papelera
    val archivos = modelo.archivosTirados
    if (galeria.isEmpty() && archivos.isEmpty()) return
    Column(Modifier.fillMaxWidth().cristal().padding(20.dp)) {
        Text(
            peso(galeria.total() + archivos.sumOf { it.peso }), style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
        )
        Apagado(
            listOfNotNull(
                if (galeria.isEmpty()) null else cuantos(galeria.size, "foto o video", "fotos y videos"),
                if (archivos.isEmpty()) null else cuantos(archivos.size, "archivo", "archivos"),
            ).joinToString(" · "),
        )
        Spacer(Modifier.height(16.dp))
        // Por defecto se ofrece solo lo que ya tuvo tiempo de extrañarse.
        val vaciar = LocalVaciar.current
        val hace7 = System.currentTimeMillis() - 7L * 86_400_000
        val viejo = galeria.filter { !it.recienTirada }.total() + archivos.filter { it.fecha < hace7 }.sumOf { it.peso }
        if (viejo > 0) BotonBorrar("Vaciar lo de hace más de 7 días", { vaciar(true) }, Modifier.fillMaxWidth(), !modelo.preparando)
        else Apagado("Todo entró esta semana. Puedes dejarlo: Android lo borra solo a los 30 días.")
        TextButton(onClick = { vaciar(false) }, enabled = !modelo.preparando, colors = textoRojo()) { Text("Vaciar todo") }
        TextButton(onClick = { modelo.visitar(Pantalla.Papelera, Pantalla.Guiada) }) { Text("Ver qué hay antes") }
    }
}

// ---------- Un día como hoy ----------

/** Fotos y videos de este mismo día en años anteriores, del más reciente al más viejo. */
fun recuerdos(medios: List<Medio>, hoy: LocalDate, zona: ZoneId): List<Pair<Int, List<Medio>>> =
    medios.asSequence().filter { !it.esCaptura }
        .map { it to Instant.ofEpochMilli(it.momento).atZone(zona).toLocalDate() }
        .filter { (_, f) -> f.year < hoy.year && f.monthValue == hoy.monthValue && f.dayOfMonth == hoy.dayOfMonth }
        .groupBy({ it.second.year }, { it.first })
        .map { (a, l) -> a to l.sortedBy { it.momento } }.sortedByDescending { it.first }

fun haceAnos(ano: Int, hoy: LocalDate) = (hoy.year - ano).let { if (it == 1) "Hace 1 año" else "Hace $it años" }

@Composable
fun Recuerdos(modelo: Modelo, ampliar: (Medio, List<Medio>) -> Unit) {
    val hoy = remember { LocalDate.now() }
    val grupos = remember(modelo.medios) { recuerdos(modelo.medios, hoy, ZoneId.systemDefault()) }
    Marco("Un día como hoy", modelo::atras) { relleno ->
        if (grupos.isEmpty()) Vacio(relleno, "No hay fotos de este día en años anteriores")
        else LazyColumn(
            Modifier.fillMaxSize().padding(relleno.soloArriba()), contentPadding = relleno.alFondo(arriba = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(grupos, key = { it.first }) { (ano, lista) ->
                Column {
                    Text(
                        haceAnos(ano, hoy), Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    )
                    Apagado("$ano · ${if (lista.size == 1) "1 recuerdo" else "${lista.size} recuerdos"}", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(lista, key = { it.id }) { m ->
                            Celda(m, false, false, Modifier.size(220.dp), { ampliar(m, lista) }, soloVer = true) { ampliar(m, lista) }
                        }
                    }
                }
            }
        }
    }
}
