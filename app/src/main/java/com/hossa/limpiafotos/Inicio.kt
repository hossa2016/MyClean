package com.hossa.limpiafotos

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlin.math.max

@Composable
fun Inicio(modelo: Modelo, parcial: Boolean, pedirAcceso: () -> Unit, posiciones: List<LazyListState>) {
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            modelo.seccion,
            transitionSpec = {
                val lado = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 * lado }) togetherWith
                    (fadeOut(tween(120)) + slideOutHorizontally(tween(260)) { -it / 6 * lado })
            },
            label = "sección",
        ) { s ->
            // El contenido pasa por debajo de las barras; los márgenes van dentro de la lista.
            LazyColumn(
                Modifier.fillMaxSize(),
                state = posiciones[s.ordinal],
                contentPadding = WindowInsets.safeDrawing.asPaddingValues().let {
                    PaddingValues(18.dp, it.calculateTopPadding() + 12.dp, 18.dp, it.calculateBottomPadding() + 104.dp)
                },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (s) {
                    Seccion.Limpiar -> limpiar(modelo, parcial, pedirAcceso)
                    Seccion.Crear -> crear(modelo)
                    Seccion.Telefono -> telefono(modelo)
                }
            }
        }
        // La hora y la batería se leen aunque pase una foto clara por detrás.
        Box(
            Modifier.fillMaxWidth().height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp)
                .background(Brush.verticalGradient(0f to Color.Black, .62f to Color.Black.copy(alpha = .88f), 1f to Color.Transparent)),
        )
        BarraSecciones(modelo, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun BarraSecciones(modelo: Modelo, modifier: Modifier) = Box(
    modifier.fillMaxWidth()
        .background(Brush.verticalGradient(0f to Color.Transparent, .4f to Color.Black.copy(alpha = .85f), 1f to Color.Black))
        .navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 10.dp),
) {
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF0D1412)).cristal(CircleShape).padding(6.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((s, icono, nombre) in listOf(
            Triple(Seccion.Limpiar, Iconos.magia, "Limpiar"), Triple(Seccion.Crear, Iconos.lapiz, "Crear"),
            Triple(Seccion.Telefono, Iconos.telefono, "Teléfono"),
        )) {
            val si = modelo.seccion == s
            val fuerza by animateFloatAsState(if (si) 1f else 0f, tween(220), label = "sección")
            val color = if (si) sobreMenta else MaterialTheme.colorScheme.onBackground
            Column(
                Modifier.weight(1f).clip(CircleShape)
                    .drawBehind { drawRect(Brush.linearGradient(brillo()), alpha = fuerza) }
                    .selectable(si, role = Role.Tab) { modelo.seccion = s }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icono, null, Modifier.size(24.dp), tint = color)
                LetraContenida(1.1f) {
                    Text(
                        nombre, color = color, maxLines = 1, style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (si) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.limpiar(modelo: Modelo, parcial: Boolean, pedirAcceso: () -> Unit) {
    fun ir(p: Pantalla): () -> Unit = { modelo.pantalla = p }
    item(key = "titulo") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(58.dp))
            Text("Iris", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }
    item(key = "anillo") {
        val r = modelo.resumen
        val usado = modelo.espacioTotal - modelo.espacioLibre
        val partes = listOf(
            Parte("Fotos", r.pesoFotos, Tonos.fotos),
            Parte("Videos", r.pesoVideos, Tonos.videos),
            Parte("Apps y otros", max(0L, usado - r.pesoFotos - r.pesoVideos), Tonos.apps),
        )
        Column(
            Modifier.fillMaxWidth().cristal(MaterialTheme.shapes.extraLarge).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Anillo(partes, modelo.espacioTotal, Modifier.fillMaxWidth(0.70f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        peso(modelo.espacioLibre), style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                    Apagado("libres de ${peso(modelo.espacioTotal)}")
                }
            }
            Spacer(Modifier.height(18.dp))
            Leyenda(partes)
            Avance(modelo)
        }
    }
    item(key = "guiada") {
        Button(onClick = {
            modelo.empezarGuia()
            modelo.pantalla = Pantalla.Guiada
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Iconos.magia, null, Modifier.size(24.dp))
            Text("Limpieza guiada")
        }
    }
    if (parcial) item(key = "parcial") {
        Column(Modifier.fillMaxWidth().cristal().padding(16.dp)) {
            Text("Solo diste acceso a una parte de tus fotos o videos.")
            TextButton(onClick = pedirAcceso) { Text("Cambiar permiso") }
        }
    }
    item(key = "papelera") {
        val n = modelo.papelera.size + modelo.archivosTirados.size
        if (n > 0) Column(Modifier.fillMaxWidth().cristal()) {
            Fila(
                Iconos.basura, MaterialTheme.colorScheme.error, "Papelera",
                "${peso(modelo.papelera.total() + modelo.archivosTirados.sumOf { it.peso })} por liberar",
                ir(Pantalla.Papelera), ultima = true,
            )
        }
    }
    item(key = "tarjetas") {
        val r = modelo.resumen
        val analizando by remember { derivedStateOf { modelo.avance != null } }
        val sobran = remember(modelo.duplicadas) { modelo.duplicadas.flatMap { it.drop(1) } }
        val porRevisar = remember(modelo.medios, modelo.conservadas, modelo.marcadas) { modelo.porRevisar() }
        // Solo sale lo que tiene algo: una tarjeta vacía estorba.
        val tarjetas = listOfNotNull(
            if (sobran.isEmpty()) null else Quinteto("Copias", cuenta(sobran), sobran.first(), Pantalla.Duplicadas),
            if (modelo.parecidas.isEmpty()) null else Quinteto(
                "Parecidas", if (modelo.parecidas.size == 1) "1 grupo" else "${modelo.parecidas.size} grupos",
                modelo.parecidas.first().first(), Pantalla.Parecidas,
            ),
            if (r.videos.isEmpty()) null else Quinteto("Videos", cuenta(r.videos), r.videos.first(), Pantalla.Videos),
            if (r.capturas.isEmpty()) null else Quinteto("Capturas", cuenta(r.capturas), r.capturas.first(), Pantalla.Capturas),
            if (modelo.borrosas.isEmpty()) null else Quinteto(
                "Borrosas", cuenta(modelo.borrosas), modelo.borrosas.first(), Pantalla.Borrosas,
            ),
            if (porRevisar == 0) null else Quinteto("Deslizar", "$porRevisar por revisar", r.ultima, Pantalla.Deslizar),
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (tarjetas.isNotEmpty()) Subtitulo("Revisar fotos y videos")
            tarjetas.chunked(2).forEach { par ->
                Row(Modifier.fillMaxWidth().height(148.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    par.forEach { Tarjeta(it.titulo, it.texto, it.foto, Modifier.weight(1f).fillMaxHeight(), ir(it.a)) }
                }
            }
            if (analizando && sobran.isEmpty() && modelo.parecidas.isEmpty()) Apagado("Las copias y las parecidas salen aquí al terminar.")
        }
    }
    item(key = "livianos") {
        Grupo("Que pesen menos") {
            Fila(Iconos.comprimir, Tonos.videos, "Comprimir videos", "Una copia liviana, sin borrarlos", ir(Pantalla.Comprimir))
            Fila(Iconos.galeria, Tonos.fotos, "Achicar fotos", "Las de más de 2 MB", ir(Pantalla.FotosLivianas), ultima = true)
        }
    }
    item(key = "mas") {
        Grupo("Archivos y apps") {
            Fila(Iconos.chat, Tonos.fotos, "WhatsApp", "Fotos, videos, audios y stickers", ir(Pantalla.WhatsApp))
            Fila(Iconos.carpeta, Tonos.apps, "Archivos pesados", "Del más pesado al más liviano", ir(Pantalla.Archivos))
            Fila(Iconos.copiar, Tonos.videos, "Documentos repetidos", "PDF y otros bajados varias veces", ir(Pantalla.Repetidos))
            val vacia = modelo.papelera.size + modelo.archivosTirados.size == 0
            Fila(Iconos.apps, Tonos.fotos, "Apps sin usar", "Las que no abres hace 30 días", ir(Pantalla.SinUsar), ultima = !vacia)
            if (vacia) Fila(Iconos.basura, Tonos.videos, "Papelera", "Vacía", ir(Pantalla.Papelera), ultima = true)
        }
    }
}

private class Quinteto(val titulo: String, val texto: String, val foto: Medio?, val a: Pantalla)

/** Aparte, para que cada paso del análisis no redibuje el resto del inicio. */
@Composable
private fun Avance(modelo: Modelo) {
    val avance = modelo.avance ?: return
    Spacer(Modifier.height(18.dp))
    LinearProgressIndicator(progress = { avance }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(6.dp))
    Apagado(
        if (avance < 0.2f) "Buscando copias exactas…"
        else "Comparando fotos… ${(avance * 100).toInt()} %" +
            (modelo.faltaMinutos.let { if (it > 1) " · faltan unos $it min" else "" }),
    )
}

@Composable
private fun Titulo(texto: String) = Text(
    texto, Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
)

private class Loseta(val icono: ImageVector, val tono: Color, val titulo: String, val texto: String, val pantalla: Pantalla)

private fun LazyListScope.crear(modelo: Modelo) {
    fun ir(p: Pantalla): () -> Unit = { modelo.pantalla = p }
    item(key = "titulo") { Titulo("Crear") }
    item(key = "editar") {
        Tarjeta(
            "Editar fotos", "Mejorar con un toque, filtros, recortar, texto y más", modelo.resumen.ultima,
            Modifier.fillMaxWidth().height(220.dp), ir(Pantalla.Editar),
        )
    }
    item(key = "herramientas") {
        val lista = listOf(
            Loseta(Iconos.video, Tonos.videos, "Fotos a video", "Con música", Pantalla.FotosVideo),
            Loseta(Iconos.qr, Tonos.fotos, "Escáner", "QR y documentos", Pantalla.Escaner),
            Loseta(Iconos.rejilla, Tonos.apps, "Collage", "De 2 a 6 fotos", Pantalla.Collage),
            Loseta(Iconos.documento, Tonos.videos, "Fotos a PDF", "Recibos y papeles", Pantalla.Pdf),
            Loseta(Iconos.tijeras, Tonos.fotos, "Recortar video", "O sacar una foto", Pantalla.Cortar),
            Loseta(Iconos.filtros, Tonos.fotos, "Varias fotos", "El mismo estilo", Pantalla.Varias),
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            lista.chunked(2).forEach { par ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                    par.forEach { x ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight().cristal(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = ir(x.pantalla))
                                .padding(16.dp),
                            Arrangement.spacedBy(6.dp),
                        ) {
                            Ficha(x.icono, x.tono)
                            LetraContenida(1.3f) { Text(x.titulo, fontWeight = FontWeight.SemiBold) }
                            LetraContenida(1.3f) { Apagado(x.texto) }
                        }
                    }
                }
            }
        }
    }
    val recuerdos = modelo.resumen.recuerdos
    if (recuerdos.isNotEmpty()) item(key = "recuerdos") {
        val (ano, lista) = recuerdos.first()
        val n = recuerdos.sumOf { it.second.size }
        Tarjeta(
            "Un día como hoy", haceAnos(ano, java.time.LocalDate.now()) + if (n == 1) " · 1 recuerdo" else " · $n recuerdos",
            lista.firstOrNull { !it.esVideo } ?: lista.first(), Modifier.fillMaxWidth().height(180.dp), ir(Pantalla.Recuerdos),
        )
    }
}

private fun LazyListScope.telefono(modelo: Modelo) {
    fun ir(p: Pantalla): () -> Unit = { modelo.pantalla = p }
    item(key = "titulo") { Titulo("Teléfono") }
    item(key = "privada") {
        Column(Modifier.fillMaxWidth().cristal()) {
            Fila(Iconos.candado, Tonos.fotos, "Carpeta privada", "Fotos cifradas, con tu huella", ir(Pantalla.Privada), ultima = true)
        }
    }
    item(key = "liberado") { if (modelo.historialMeses.isNotEmpty()) Liberado(modelo) }
    item(key = "entender") {
        Grupo("Entender el teléfono") {
            Fila(Iconos.mapa, Tonos.apps, "Mapa de espacio", "Qué carpeta ocupa más", ir(Pantalla.Mapa))
            Fila(Iconos.bateria, Tonos.videos, "Batería y datos", "Uso de cada app por día", ir(Pantalla.Bateria), ultima = true)
        }
    }
    item(key = "ajustes") {
        Grupo("Ajustes") {
            Aviso(modelo)
            Raya()
            Fila(
                Iconos.comparar, Tonos.fotos, "Analizar de nuevo",
                if (modelo.avance != null) "Analizando…" else "Vuelve a buscar copias y parecidas",
                { if (modelo.avance == null) modelo.analizar() },
            )
            if (Build.VERSION.SDK_INT >= 31) {
                val c = LocalContext.current
                var sin by remember { mutableStateOf(sinPreguntas(c)) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { sin = sinPreguntas(c) }
                Fila(
                    Iconos.listo, Tonos.videos, "Menos preguntas",
                    if (sin) "Activado: Android ya no pregunta al mandar a la papelera"
                    else "Que Android no pregunte cada vez que limpias",
                    {
                        abrir(
                            c, Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.fromParts("package", c.packageName, null)),
                            "Búscalo en Ajustes como «Administración de contenido multimedia»",
                        )
                    },
                )
            }
            val c = LocalContext.current
            Fila(
                Iconos.bajar, Tonos.apps, "Buscar versión nueva", "Abre la página de descarga en tu navegador",
                {
                    abrir(
                        c, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/hossa2016/MyClean/releases/tag/ultima")),
                        "No hay un navegador para abrirla",
                    )
                },
                ultima = true,
            )
        }
    }
    item(key = "version") {
        val c = LocalContext.current
        val v = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName }
        Apagado("Iris $v · Sin permiso de internet", Modifier.padding(6.dp))
    }
}

@Composable
private fun cuenta(lista: List<Medio>): String = "${lista.size} · ${peso(remember(lista) { lista.total() })}"

@Composable
private fun Tarjeta(titulo: String, texto: String, fondo: Medio?, modifier: Modifier, abrir: () -> Unit) {
    Box(modifier.cristal().clickable(onClick = abrir)) {
        if (fondo != null) {
            Foto(fondo, 384, Modifier.fillMaxSize(), ContentScale.Crop)
        }
        // El velo nace justo encima del texto, así se lee aunque la foto sea blanca.
        val velo = if (fondo == null) Modifier else Modifier.background(
            Brush.verticalGradient(
                0f to Color.Transparent, 0.30f to Color.Black.copy(alpha = 0.60f), 1f to Color.Black.copy(alpha = 0.82f),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().then(velo)
                .padding(start = 14.dp, end = 14.dp, top = if (fondo == null) 14.dp else 40.dp, bottom = 14.dp),
        ) {
            val color = if (fondo != null) Color.White else MaterialTheme.colorScheme.onBackground
            Text(titulo, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(texto, color = color.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
    }
}

@Composable
private fun Subtitulo(texto: String, modifier: Modifier = Modifier) = Text(
    texto, modifier.padding(start = 6.dp, top = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
)

@Composable
private fun Grupo(titulo: String, filas: @Composable () -> Unit) {
    Column {
        Subtitulo(titulo, Modifier.padding(bottom = 8.dp))
        Column(Modifier.fillMaxWidth().cristal()) { filas() }
    }
}

@Composable
private fun Raya() = HorizontalDivider(
    Modifier.padding(horizontal = 18.dp),
    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
)

@Composable
fun Fila(
    icono: ImageVector, tono: Color, titulo: String, texto: String, abrir: () -> Unit, ultima: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = abrir).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Ficha(icono, tono)
        Column(Modifier.weight(1f)) {
            Text(titulo, fontWeight = FontWeight.SemiBold)
            Apagado(texto)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (!ultima) Raya()
}

@Composable
private fun Ficha(icono: ImageVector, tono: Color) = Box(
    Modifier.size(44.dp).background(
        Brush.linearGradient(listOf(tono.copy(alpha = .38f), tono.copy(alpha = .14f))), RoundedCornerShape(14.dp),
    ).border(1.dp, tono.copy(alpha = .45f), RoundedCornerShape(14.dp)),
    contentAlignment = Alignment.Center,
) { Icon(icono, null, Modifier.size(24.dp), tint = lerp(tono, Color.White, .55f)) }

@Composable
private fun Aviso(modelo: Modelo) {
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        if (si) modelo.cambiarRecordatorio(true)
        else modelo.mensaje = "Permite las notificaciones en Ajustes para recibir el aviso"
    }
    fun cambiar(si: Boolean) {
        if (si && Build.VERSION.SDK_INT >= 33) permiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        else modelo.cambiarRecordatorio(si)
    }
    Row(
        Modifier.fillMaxWidth().toggleable(modelo.recordar, role = Role.Switch) { cambiar(it) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Ficha(Iconos.campana, Tonos.videos)
        Column(Modifier.weight(1f)) {
            Text("Recordatorio semanal", fontWeight = FontWeight.SemiBold)
            Apagado("Solo si hay más de 300 MB por limpiar")
        }
        Switch(modelo.recordar, null)
    }
}
