package com.hossa.limpiafotos

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.provider.MediaStore
import android.content.ContentUris
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.text.format.Formatter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

// ---------- Zoom y comparar ----------

class Zoom {
    var escala by mutableFloatStateOf(1f)
    var corrida by mutableStateOf(Offset.Zero)

    fun mover(pan: Offset, zoom: Float, ancho: Float, alto: Float) {
        escala = (escala * zoom).coerceIn(1f, 8f)
        val mx = ancho * (escala - 1) / 2
        val my = alto * (escala - 1) / 2
        corrida = Offset((corrida.x + pan.x).coerceIn(-mx, mx), (corrida.y + pan.y).coerceIn(-my, my))
    }
}

@Composable
fun FotoConZoom(m: Medio, zoom: Zoom, modifier: Modifier, nitida: Boolean = true) {
    val resolver = LocalContext.current.contentResolver
    Box(
        modifier.clipToBounds().pointerInput(zoom) {
            // Con un dedo y sin acercar, el gesto queda libre para pasar a la siguiente foto.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } > 1 || zoom.escala > 1f) {
                        zoom.mover(e.calculatePan(), e.calculateZoom(), size.width.toFloat(), size.height.toFloat())
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }.pointerInput(zoom) {
            detectTapGestures(onDoubleTap = {
                if (zoom.escala > 1f) {
                    zoom.escala = 1f
                    zoom.corrida = Offset.Zero
                } else zoom.escala = 3f
            })
        },
    ) {
        val capa = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.escala
            scaleY = zoom.escala
            translationX = zoom.corrida.x
            translationY = zoom.corrida.y
        }
        key(m.id) {
            val grande by produceState<ImageBitmap?>(null, nitida) { if (nitida && value == null) value = Miniaturas.grande(resolver, m) }
            val g = grande
            // Mientras llega la foto completa se ve la miniatura.
            if (g != null) Image(g, m.nombre, capa, contentScale = ContentScale.Fit)
            else Foto(m, 512, capa, ContentScale.Fit)
        }
    }
}

/** Eliminatoria: la que eliges se compara con la siguiente del grupo. */
@Composable
fun Comparar(grupo: List<Medio>, terminar: (perdedoras: Set<Long>) -> Unit, cerrar: () -> Unit) {
    var campeona by remember { mutableStateOf(grupo.first()) }
    var turno by remember { mutableIntStateOf(1) }
    var perdedoras by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val zoom = remember(turno) { Zoom() }
    val rival = grupo.getOrNull(turno) ?: return

    fun seguir(gana: Medio, pierde: Medio?) {
        val p = if (pierde != null) perdedoras + pierde.id else perdedoras
        perdedoras = p
        campeona = gana
        if (turno + 1 >= grupo.size) terminar(p) else turno++
    }

    Dialog(cerrar, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Comparar $turno de ${grupo.size - 1}", Modifier.weight(1f), color = Color.White)
                TextButton(onClick = cerrar) { Text("Cerrar", color = Color.White) }
            }
            listOf(campeona to rival, rival to campeona).forEach { (esta, otra) ->
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp)) {
                    FotoConZoom(esta, zoom, Modifier.fillMaxSize())
                    Row(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            peso(esta.peso) + when {
                                esta.pixeles > otra.pixeles * 11 / 10 -> "\nMás detalle"
                                esta.pixeles * 11 / 10 < otra.pixeles -> "\nMenos detalle"
                                else -> ""
                            },
                            Modifier.weight(1f), color = Color.White,
                        )
                        Button(onClick = { seguir(esta, otra) }) { Text("Me quedo con esta") }
                    }
                }
            }
            OutlinedButton(
                onClick = { seguir(campeona, null) },
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            ) { Text("Dejar las dos", color = Color.White) }
        }
    }
}

// ---------- Mapa de espacio ----------

private val coloresMapa = listOf(
    Color(0xFF1F8F7C), Color(0xFFC2603C), Color(0xFF5B68CC), Color(0xFF9A5AA8),
    Color(0xFF3A82B5), Color(0xFF8C7A2E), Color(0xFF4F8A45), Color(0xFFB04A68),
)

/** «Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Sent» se lee mejor como «WhatsApp Documents › Enviados». */
fun lugarLegible(ruta: String): String {
    val p = ruta.split('/').filter { it.isNotEmpty() }
    val corte = p.lastIndexOf("Media").let { i -> if (i > 0 && p.any { it.startsWith("com.whatsapp") }) i + 1 else 0 }
    val visto = p.drop(corte)
    if (visto.isEmpty()) return if (corte > 0) "WhatsApp" else "Carpeta principal"
    return visto.joinToString(" › ") { if (it == "Sent") "Enviados" else if (it == "Private") "Privados" else nombreCarpeta(it) }
}

/** Android nombra sus carpetas en inglés; el archivo no cambia, solo cómo se muestra. */
fun nombreCarpeta(n: String) = when (n) {
    "DCIM" -> "Cámara y fotos"
    "Camera" -> "Cámara"
    "Download" -> "Descargas"
    "Pictures" -> "Imágenes"
    "Movies" -> "Películas"
    "Music" -> "Música"
    "Documents" -> "Documentos"
    "Recordings" -> "Grabaciones"
    "Screenshots" -> "Capturas"
    "Android" -> "Datos de apps"
    else -> n
}

@Composable
fun Mapa(volver: () -> Unit) {
    val c = LocalContext.current
    var acceso by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var camino by remember { mutableStateOf<List<Nodo>>(emptyList()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { acceso = Environment.isExternalStorageManager() }
    LaunchedEffect(acceso) {
        if (acceso) camino = listOf(
            withContext(Dispatchers.IO) {
                Espacio.arbol(Environment.getExternalStorageDirectory(), "Tus archivos") { isActive }
            },
        )
    }
    BackHandler(enabled = camino.size > 1) { camino = camino.dropLast(1) }

    val actual = camino.lastOrNull()
    Marco(
        actual?.let { nombreCarpeta(it.nombre) } ?: "Mapa de espacio",
        volver = { if (camino.size > 1) camino = camino.dropLast(1) else volver() },
    ) { relleno ->
        if (!acceso) {
            PedirAccesoTotal(relleno)
        } else if (actual == null) {
            Vacio(relleno, "Midiendo carpetas…")
        } else Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 14.dp).navigationBarsPadding()) {
            Text(peso(actual.peso), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Apagado("Toca un bloque para entrar. Lo privado de cada app no aparece aquí.")
            Spacer(Modifier.height(10.dp))
            val hijos = remember(actual) {
                // Lo muy pequeño se junta para que ningún bloque quede ilegible.
                val grandes = actual.hijos.take(11).filter { it.peso * 80 >= actual.peso }
                val resto = actual.peso - grandes.sumOf { it.peso }
                if (resto > 0) grandes + Nodo("Lo demás", "", resto, false, emptyList()) else grandes
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val d = LocalDensity.current
                val cuadros = remember(hijos, constraints) {
                    val orden = hijos.sortedByDescending { it.peso }
                    orden zip Espacio.repartir(
                        orden.map { it.peso }, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
                    )
                }
                cuadros.forEachIndexed { i, (n, q) ->
                    with(d) {
                        Column(
                            Modifier.offset(q.x.toDp(), q.y.toDp()).size(q.ancho.toDp(), q.alto.toDp())
                                .padding(3.dp).clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (n.ruta.isEmpty()) Color(0xFF55605C) else coloresMapa[i % coloresMapa.size],
                                )
                                .semantics { contentDescription = "${nombreCarpeta(n.nombre)}, ${Formatter.formatShortFileSize(c, n.peso)}" }
                                .clickable(enabled = n.ruta.isNotEmpty()) {
                                    if (n.esCarpeta) camino = camino + n
                                    else verArchivo(c, n.ruta, n.nombre)
                                }
                                .padding(10.dp),
                        ) {
                            if (q.ancho.toDp() > 56.dp && q.alto.toDp() > 34.dp) LetraContenida(1.1f) {
                                Text(
                                    nombreCarpeta(n.nombre), color = Color.White, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (q.alto.toDp() > 64.dp && q.ancho.toDp() > 84.dp) {
                                    Text(peso(n.peso), maxLines = 1, color = Color.White, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------- Apps sin usar ----------

private class AppInstalada(
    val paquete: String,
    val nombre: String,
    val icono: ImageBitmap?,
    val peso: Long,
    val ultimaVez: Long,
)

private const val UN_DIA = 86_400_000L

private fun leerSinUsar(c: Context): List<AppInstalada> {
    val ahora = System.currentTimeMillis()
    val pm = c.packageManager
    val uso = c.getSystemService(UsageStatsManager::class.java)
        .queryAndAggregateUsageStats(ahora - 730 * UN_DIA, ahora)
    val almacen = c.getSystemService(StorageStatsManager::class.java)
    return pm.getInstalledApplications(0)
        .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != c.packageName }
        .mapNotNull { info ->
            try {
                val instalada = pm.getPackageInfo(info.packageName, 0).firstInstallTime
                val ultima = uso[info.packageName]?.lastTimeUsed?.takeIf { it > instalada } ?: 0L
                if (ahora - maxOf(ultima, instalada) < 30 * UN_DIA) return@mapNotNull null
                val s = almacen.queryStatsForPackage(
                    StorageManager.UUID_DEFAULT, info.packageName, Process.myUserHandle(),
                )
                AppInstalada(
                    info.packageName, pm.getApplicationLabel(info).toString(), icono(c, info.packageName),
                    s.appBytes + s.dataBytes, ultima,
                )
            } catch (e: Exception) {
                null
            }
        }
        .sortedByDescending { it.peso }
}

@Composable
fun SinUsar(volver: () -> Unit) {
    val c = LocalContext.current
    var acceso by remember { mutableStateOf(tieneAcceso(c)) }
    var vuelta by remember { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf<List<AppInstalada>?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        acceso = tieneAcceso(c)
        vuelta++
    }
    LaunchedEffect(acceso, vuelta) {
        if (acceso) apps = withContext(Dispatchers.IO) { leerSinUsar(c) }
    }
    val lista = apps
    Marco("Apps sin usar", volver) { relleno ->
        when {
            !acceso -> PedirAccesoUso(relleno)
            lista == null -> Vacio(relleno, "Revisando tus apps…")
            lista.isEmpty() -> Vacio(relleno, "Has usado todas tus apps en los últimos 30 días")
            else -> LazyColumn(Modifier.fillMaxSize().padding(relleno.soloArriba()), contentPadding = relleno.alFondo(16.dp, 16.dp)) {
                item {
                    Text(
                        "${lista.size} apps · ${peso(lista.sumOf { it.peso })}",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    )
                    Apagado(
                        "Las del sistema no salen. Una app que trabaja sin abrirse, como un teclado o un " +
                            "widget, puede aparecer aquí aunque la uses.",
                    )
                    Spacer(Modifier.height(8.dp))
                }
                items(lista, key = { it.paquete }) { a ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (a.icono != null) Image(a.icono, null, Modifier.size(42.dp)) else Spacer(Modifier.size(42.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val dias = (System.currentTimeMillis() - a.ultimaVez) / UN_DIA
                            Apagado("${peso(a.peso)} · " + if (a.ultimaVez > 0) "hace $dias días" else "sin registro de uso")
                        }
                        TextButton(onClick = {
                            abrir(
                                c, Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.paquete, null)),
                                "Desinstálala desde Ajustes",
                            )
                        }, colors = textoRojo()) { Text("Desinstalar") }
                    }
                }
            }
        }
    }
}

// ---------- Comprimir ----------

@Composable
fun Comprimir(modelo: Modelo, ejecutar: (Pantalla, Accion) -> Unit) {
    val k = modelo.compresor
    var calidad by remember { mutableStateOf(Calidad.Alta) }
    var elegidos by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val hechos = k.resultados
    val actual = k.actual
    // Solo se ofrecen los que de verdad ahorrarían.
    val c = LocalContext.current
    val lista = remember(modelo.medios, calidad, modelo.pares) {
        modelo.medios.filter { it.id !in modelo.pares && it.esVideo && it.duracion > 0 && !it.nombre.contains(Regex("_(1080|720)p\\.mp4$")) }
            .filter { it.peso - k.estimar(it, calidad) > 5_000_000 }
            .sortedByDescending { it.peso - k.estimar(it, calidad) }
    }
    val marcados = lista.filter { it.id in elegidos }
    val volver = modelo::atras
    val pedirAvisos = avisosDeVideo()
    var cancelando by remember { mutableStateOf(false) }
    if (cancelando) Cancelar({ cancelando = false }) { k.cancelar() }

    Marco(
        "Comprimir videos",
        volver,
        abajo = {
            if (actual == null && hechos.isEmpty() && marcados.isNotEmpty()) {
                Surface(color = Color.Transparent) {
                    Button(
                        onClick = {
                            elegidos = emptySet()
                            pedirAvisos()
                            modelo.comprimir(marcados, calidad)
                        },
                        modifier = Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(16.dp),
                    ) {
                        Text("Comprimir ${marcados.size} · ahorra ~${peso(marcados.sumOf { it.peso - k.estimar(it, calidad) })}")
                    }
                }
            }
        },
    ) { relleno ->
        when {
            actual != null -> Column(
                Modifier.fillMaxSize().padding(relleno).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Foto(actual, 384, Modifier.size(200.dp).clip(RoundedCornerShape(24.dp)), ContentScale.Crop)
                Spacer(Modifier.height(20.dp))
                Text("Video ${k.numero} de ${k.cuantos}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Apagado("${(k.avance * 100).toInt()} % · puedes usar otras apps mientras tanto")
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(progress = { k.avance }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                TextButton(onClick = { cancelando = true }) { Text("Cancelar") }
            }
            hechos.isNotEmpty() -> Resultados(modelo, hechos, relleno, ejecutar)
            else -> LazyColumn(Modifier.fillMaxSize().padding(relleno.soloArriba()), contentPadding = relleno.alFondo(16.dp, 16.dp)) {
                item {
                    Apagado(
                        "Crea una copia más liviana y conserva la fecha. El original no se toca hasta que tú lo " +
                            "mandes a la papelera. Baja algo la calidad y la copia puede perder la ubicación.",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Calidad.entries.forEach { q -> FilterChip(calidad == q, { calidad = q }, { Text(q.texto) }) }
                    }
                    val listos = modelo.medios.filter { it.id in modelo.pares }
                    if (listos.isNotEmpty()) Column(
                        Modifier.padding(vertical = 10.dp).fillMaxWidth().cristal().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            cuantos(listos.size, "video ya tiene", "videos ya tienen") + " copia liviana", fontWeight = FontWeight.SemiBold,
                        )
                        Apagado("Los originales todavía ocupan ${peso(listos.total())}.")
                        listos.firstOrNull()?.let { v ->
                            if (listos.size == 1) TextButton(onClick = {
                                verVideo(c, ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, modelo.pares.getValue(v.id)))
                            }) { Text("Ver copia") }
                        }
                        BotonBorrar(if (listos.size == 1) "Quitar el original" else "Quitar los originales", {
                            modelo.marcarTodas(Pantalla.Comprimir, listos)
                            ejecutar(Pantalla.Comprimir, Accion.Papelera)
                        }, Modifier.fillMaxWidth(), !modelo.preparando)
                    }
                    if (lista.isEmpty()) Text("No hay más videos que valga la pena comprimir")
                }
                items(lista, key = { it.id }) { m ->
                    val si = m.id in elegidos
                    val tocar = { elegidos = if (si) elegidos - m.id else elegidos + m.id }
                    Row(
                        Modifier.fillMaxWidth().toggleable(si, role = Role.Checkbox) { tocar() }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(si, null, Modifier.padding(12.dp))
                        Foto(m, 256, Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)), ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(m.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Apagado("${peso(m.peso)} → ~${peso(k.estimar(m, calidad))}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Resultados(
    modelo: Modelo,
    hechos: List<Comprimido>,
    relleno: PaddingValues,
    ejecutar: (Pantalla, Accion) -> Unit,
) {
    val buenos = hechos.filter { it.error == null }
    val pendientes = modelo.marcadasEn(Pantalla.Comprimir)
    val c = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize().padding(relleno.soloArriba()),
        contentPadding = relleno.alFondo(16.dp, 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "${buenos.size} de ${hechos.size} comprimidos",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            )
            if (pendientes.isNotEmpty()) {
                Apagado("Mira las copias antes de quitar los originales. El espacio se libera al vaciar la papelera.")
                Spacer(Modifier.height(10.dp))
                BotonBorrar(
                    if (pendientes.size == 1) "Quitar el original" else "Quitar los ${pendientes.size} originales",
                    { ejecutar(Pantalla.Comprimir, Accion.Papelera) }, Modifier.fillMaxWidth(), !modelo.preparando,
                )
            }
            TextButton(onClick = {
                modelo.compresor.limpiarResultados()
                modelo.desmarcarTodas(Pantalla.Comprimir)
            }) { Text(if (pendientes.isEmpty()) "Listo" else "Dejar los dos por ahora") }
        }
        items(hechos, key = { it.original.id }) { r ->
            Column(Modifier.fillMaxWidth().cristal(RoundedCornerShape(16.dp)).padding(14.dp)) {
                Text(r.original.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Apagado(r.error ?: "${peso(r.original.peso)} → ${peso(r.nuevoPeso)}")
                if (r.nueva > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        verVideo(c, ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, r.nueva))
                    }) { Text("Ver copia") }
                    TextButton(onClick = { verVideo(c, r.original.uri) }) { Text("Ver original") }
                }
                if (r.hdr) Apagado(
                    "El original es HDR: tiene más brillo y color que la copia, así que lo conservo. " +
                        "Si quieres quitarlo, hazlo desde Videos.",
                )
            }
        }
    }
}

// ---------- Lo liberado ----------

@Composable
fun Liberado(modelo: Modelo) {
    val meses = remember(modelo.historialMeses) { (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) } }
    Column(Modifier.fillMaxWidth().cristal().padding(18.dp)) {
        Apagado("Has liberado con Iris")
        Text(peso(modelo.historialMeses.values.sum()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Barras(
            meses.map { m ->
                val v = modelo.historialMeses[m.toString()] ?: 0L
                Barra(m.month.getDisplayName(TextStyle.SHORT, Locale("es")).trimEnd('.'), v, if (v > 0) peso(v) else "")
            },
            null, 130.dp, MaterialTheme.colorScheme.primary, null,
        )
    }
}
