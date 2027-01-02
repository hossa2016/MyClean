package com.hossa.limpiafotos

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

enum class Lote(val haciendo: String, val listo: String) {
    Editar("Editando", "editadas"), Achicar("Achicando", "livianas"),
}

/** [copias]: cada original con el id de su copia en la galería y lo que pesa. */
class LoteHecho(val tipo: Lote, val pedidas: Int, val copias: List<Triple<Medio, Long, Long>>, val saltadas: Int, val malas: Int) {
    val ahorro get() = copias.sumOf { (m, _, p) -> m.peso - p }
}

enum class CalidadFoto(val texto: String, val puntos: Int, val jpeg: Int) {
    Alta("Casi igual", 12_000_000, 82), Media("Ahorra más", 4_000_000, 80),
}

/** El mismo aspecto para varias fotos; con [mejorar], además cada una recibe la corrección que necesita. */
suspend fun editarUna(c: Context, m: Medio, estilo: EstiloMio, mejorar: Boolean): Pair<Long, Long> {
    val auto = if (!mejorar) null else withContext(Dispatchers.IO) { automatico(Taller.abrir(c, m.uri, 60_000)) }
    val g = Taller.guardar(c, m, estilo.poner(Edicion(auto = auto)))
    return g.uri.lastPathSegment!!.toLong() to 0L
}

fun automatico(b: Bitmap): Ajustes {
    val s = Taller.achicar(b, 160)
    val p = IntArray(s.width * s.height)
    s.getPixels(p, 0, s.width, 0, 0, s.width, s.height)
    return Revelado.automatico(p)
}

/** Copia más liviana, con la misma fecha y lugar. null si no vale la pena: ya pesaba poco o tiene partes transparentes. */
suspend fun achicarUna(c: Context, m: Medio, q: CalidadFoto): Pair<Long, Long>? = withContext(Dispatchers.IO) {
    val b = Taller.abrir(c, m.uri, q.puntos)
    if (Taller.tieneHuecos(b)) return@withContext null
    val uri = Taller.escribir(c, m.nombre.substringBeforeLast('.') + LIVIANA, m.carpeta, m.momento, b, m, false, q.jpeg)
    b.recycle()
    val pesa = c.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
    if (pesa <= 0 || pesa > m.peso * 3 / 4) {
        c.contentResolver.delete(uri, null, null)
        null
    } else uri.lastPathSegment!!.toLong() to pesa
}

const val LIVIANA = "_liviana"

@Composable
private fun Avance(k: Compresor, salir: () -> Unit) {
    var cancelando by remember { mutableStateOf(false) }
    if (cancelando) AlertDialog(
        onDismissRequest = { cancelando = false },
        title = { Text("¿Parar aquí?") },
        text = { Text("Las que ya están listas se quedan. Si solo quieres usar otra app, sal tranquilo: esto sigue.") },
        confirmButton = {
            TextButton(onClick = {
                cancelando = false
                k.cancelar()
            }, colors = textoRojo()) { Text("Parar") }
        },
        dismissButton = { Button(onClick = { cancelando = false }) { Text("Seguir") } },
    )
    Marco(if (k.lote == Lote.Achicar) "Achicar fotos" else "Varias fotos", salir) { r ->
        Column(Modifier.fillMaxSize().padding(r).padding(24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text("${k.lote?.haciendo ?: "Terminando"} ${k.numero} de ${k.cuantos}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { k.avance }, modifier = Modifier.fillMaxWidth())
            Apagado("Puedes usar otras apps mientras tanto")
            TextButton(onClick = { cancelando = true }) { Text("Parar") }
        }
    }
}

@Composable
fun VariasFotos(modelo: Modelo) {
    val k = modelo.compresor
    val c = LocalContext.current
    var elegidas by remember { mutableStateOf<List<Medio>>(emptyList()) }
    var eligiendo by remember { mutableStateOf(true) }
    val hecho = k.loteHecho?.takeIf { it.tipo == Lote.Editar }
    LaunchedEffect(hecho) { if (hecho != null) modelo.recargar() }
    if (k.lote != null) {
        Avance(k, modelo::atras)
        return
    }
    if (hecho != null) {
        Terminado(
            modelo, "${hecho.copias.size} ${if (hecho.copias.size == 1) "editada" else "editadas"}",
            "Son copias nuevas, junto a las originales." + if (hecho.malas > 0) " ${cuantos(hecho.malas, "no se pudo", "no se pudieron")}." else "", null,
        )
        return
    }
    if (eligiendo) {
        val fotos = remember(modelo.medios) { modelo.medios.filter { !it.esVideo } }
        ElegirVarias(
            "Varias fotos", "Elige las que quieres editar igual.", fotos, 2, 50, "Seguir", elegidas,
            { if (elegidas.isNotEmpty()) eligiendo = false else modelo.atras() },
        ) {
            elegidas = it
            eligiendo = false
        }
        BackHandler(elegidas.isNotEmpty()) { eligiendo = false }
        return
    }
    BackHandler { eligiendo = true }
    val mios = remember { EstiloMio.guardados(c) }
    val todos = remember(mios) { mios + Filtro.entries.map { EstiloMio(it.texto, it, .8f, Ajustes(), Colores(), Efectos()) } }
    var estilo by remember { mutableStateOf(todos.first { it.filtro == Filtro.Original && it !in mios }) }
    var mejorar by remember { mutableStateOf(true) }
    var fuerza by remember { mutableFloatStateOf(.8f) }
    val puesto = if (estilo in mios) estilo else estilo.copy(fuerza = fuerza)
    // Para decidir basta ver unas pocas, pero las de verdad.
    val chicas by produceState<List<Pair<Taller, Ajustes>>>(emptyList(), elegidas) {
        value = withContext(Dispatchers.IO) {
            elegidas.take(6).mapNotNull {
                try {
                    Taller.abrir(c, it.uri, 130_000).let { b -> Taller(b) to automatico(b) }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val vistas by produceState<List<ImageBitmap>>(emptyList(), chicas, puesto, mejorar) {
        value = withContext(Dispatchers.Default) {
            chicas.map { (t, a) -> t.aplicar(puesto.poner(Edicion(auto = if (mejorar) a else null))).asImageBitmap() }
        }
    }
    val muestras by produceState<Map<EstiloMio, ImageBitmap>>(emptyMap(), chicas) {
        val (t, _) = chicas.firstOrNull() ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val chico = Taller(Taller.achicar(t.original, 220))
            todos.associateWith { chico.aplicar(it.poner(Edicion())).asImageBitmap() }
        }
    }
    val pedirAvisos = avisosDeVideo()
    val cambia = mejorar || puesto.poner(Edicion()) != Edicion(fuerzaFiltro = puesto.fuerza)
    Marco(
        "Varias fotos", { eligiendo = true },
        abajo = {
            Button(
                onClick = {
                    pedirAvisos()
                    k.porLote(Lote.Editar, elegidas) { editarUna(c.applicationContext, it, puesto, mejorar) }
                },
                enabled = cambia,
                modifier = Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp),
            ) { Text("Aplicar a ${elegidas.size} fotos") }
        },
    ) { relleno ->
        Column(
            Modifier.fillMaxSize().padding(relleno.soloArriba()).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            vistas.chunked(3).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fila.forEach {
                        Image(it, null, Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                    }
                    repeat(3 - fila.size) { Box(Modifier.weight(1f)) }
                }
            }
            if (elegidas.size > 6) Apagado("Estas son las primeras 6 de ${elegidas.size}.")
            Row(
                Modifier.fillMaxWidth().cristal(RoundedCornerShape(22.dp)).toggleable(mejorar, role = Role.Switch) { mejorar = it }.padding(16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mejorar cada una", fontWeight = FontWeight.SemiBold)
                    Apagado("Corrige la luz y el color según cada foto")
                }
                Switch(mejorar, null)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(todos, key = { (if (it in mios) "mio " else "") + it.nombre }) { x ->
                    val si = x == estilo
                    val forma = RoundedCornerShape(18.dp)
                    Column(
                        Modifier.size(84.dp, 122.dp).clip(forma).selectable(si, role = Role.Tab) { estilo = x }, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(84.dp).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(if (si) 3.dp else 1.dp, if (si) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = .2f), forma),
                        ) { muestras[x]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                        LetraContenida(1.05f) {
                            Text(
                                x.nombre, Modifier.padding(top = 4.dp), color = tinteElegido(si), maxLines = 2, textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (estilo !in mios && estilo.filtro != Filtro.Original) {
                Text("Fuerza", fontWeight = FontWeight.SemiBold)
                Slider(fuerza, { fuerza = it }, descripcion = "Fuerza del filtro")
            }
            Apagado("Se guardan copias nuevas. Las originales no cambian.")
            Box(Modifier.padding(bottom = relleno.calculateBottomPadding() + 16.dp))
        }
    }
}

@Composable
private fun Terminado(modelo: Modelo, titulo: String, texto: String, accion: (@Composable () -> Unit)?) {
    val cerrar = {
        modelo.compresor.loteHecho = null
        modelo.atras()
    }
    BackHandler(onBack = cerrar)
    Marco("Listo", cerrar) { r ->
        Column(Modifier.fillMaxSize().padding(r).padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(titulo, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(texto, textAlign = TextAlign.Center)
            accion?.invoke()
            Button(onClick = cerrar, modifier = Modifier.fillMaxWidth()) { Text("Listo") }
        }
    }
}

/** Fotos que pesan mucho, con una copia más liviana; el original se queda hasta que la persona lo quite. */
@Composable
fun AchicarFotos(modelo: Modelo, ejecutar: (Pantalla, Accion) -> Unit) {
    val k = modelo.compresor
    val c = LocalContext.current
    val hecho = k.loteHecho?.takeIf { it.tipo == Lote.Achicar }
    LaunchedEffect(hecho) { if (hecho != null) modelo.recargar() }
    if (k.lote != null) {
        Avance(k, modelo::atras)
        return
    }
    if (hecho != null) {
        // Solo cuenta un original mientras siga en la galería junto a su copia.
        val vivos = remember(modelo.medios) { modelo.medios.mapTo(HashSet()) { it.id } }
        val quedan = hecho.copias.filter { (m, copia, _) -> m.id in vivos && copia in vivos }
        Terminado(
            modelo,
            if (hecho.copias.isEmpty()) "Ninguna valía la pena" else "${peso(hecho.ahorro)} menos",
            when {
                hecho.copias.isEmpty() -> "Ya estaban bien comprimidas, así que no dejé copias."
                quedan.isEmpty() -> "Las copias livianas quedaron en tu galería."
                else -> "${cuantos(hecho.copias.size, "copia lista", "copias listas")}. El espacio se libera cuando quites los originales."
            } + (if (hecho.saltadas > 0 && hecho.copias.isNotEmpty()) " ${hecho.saltadas} no valían la pena." else "") +
                if (hecho.malas > 0) " ${cuantos(hecho.malas, "no se pudo", "no se pudieron")}." else "",
            if (quedan.isEmpty()) null else {
                {
                    Apagado("Revisa primero que las copias se vean bien en tu galería.")
                    BotonBorrar("Originales a la papelera (${quedan.size})", {
                        modelo.marcarTodas(Pantalla.FotosLivianas, quedan.map { it.first })
                        ejecutar(Pantalla.FotosLivianas, Accion.Papelera)
                    }, Modifier.fillMaxWidth(), !modelo.preparando)
                }
            },
        )
        return
    }
    var calidad by remember { mutableStateOf(CalidadFoto.Alta) }
    var elegidas by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val lista = remember(modelo.medios) {
        modelo.medios.filter { !it.esVideo && it.peso > 2_000_000 && LIVIANA !in it.nombre && !it.esCaptura }.sortedByDescending { it.peso }
    }
    val (vistas, albumes) = porAlbum(lista)
    val marcadas = lista.filter { it.id in elegidas }
    val pedirAvisos = avisosDeVideo()
    Marco(
        "Achicar fotos", modelo::atras,
        acciones = {
            if (vistas.isNotEmpty()) TextButton(onClick = { elegidas = if (elegidas.isEmpty()) vistas.take(200).mapTo(HashSet()) { it.id } else emptySet() }) {
                Text(if (elegidas.isEmpty()) "Marcar todo" else "Ninguna")
            }
        },
        abajo = {
            if (marcadas.isNotEmpty()) BarraElegidas(elegidos(marcadas.size, marcadas.total())) {
                Button(onClick = {
                    pedirAvisos()
                    elegidas = emptySet()
                    k.porLote(Lote.Achicar, marcadas) { achicarUna(c.applicationContext, it, calidad) }
                }, modifier = Modifier.weight(1f)) { Text("Hacer copias livianas") }
            }
        },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) {
            Apagado(
                "Crea una copia que pesa menos, con la misma fecha y lugar. Pierde el brillo HDR y el movimiento, si los tenía. El original se queda hasta que tú lo quites.",
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                CalidadFoto.entries.forEach { q -> FilterChip(calidad == q, { calidad = q }, { Text(q.texto) }) }
            }
            albumes()
            if (vistas.isEmpty()) Vacio(androidx.compose.foundation.layout.PaddingValues(0.dp), "No hay fotos de más de 2 MB")
            else LazyVerticalGrid(
                GridCells.Adaptive(110.dp), contentPadding = relleno.alFondo(6.dp, 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(vistas, key = { it.id }) { m ->
                    val si = m.id in elegidas
                    val forma = RoundedCornerShape(14.dp)
                    Box(
                        Modifier.aspectRatio(1f).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                            .toggleable(si, role = Role.Checkbox) { elegidas = if (si) elegidas - m.id else elegidas + m.id }
                            .then(if (si) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, forma) else Modifier),
                    ) {
                        Foto(m, 256, Modifier.fillMaxSize(), ContentScale.Crop)
                        LetraContenida(1.1f) {
                            Text(
                                peso(m.peso), Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color.Black.copy(alpha = .6f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
