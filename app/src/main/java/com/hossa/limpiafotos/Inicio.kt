package com.hossa.limpiafotos

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.max

@Composable
fun Inicio(modelo: Modelo, parcial: Boolean, pedirAcceso: () -> Unit, posicion: LazyListState) {
    val medios = modelo.medios
    val capturas = remember(medios) { medios.filter { it.esCaptura }.sortedByDescending { it.momento } }
    val videos = remember(medios) { medios.filter { it.esVideo }.sortedByDescending { it.peso } }
    val porRevisar = remember(medios, modelo.conservadas, modelo.marcadas) { modelo.cola().size }
    val avance = modelo.avance
    val hoy = java.time.LocalDate.now()
    val recuerdos = remember(medios, hoy) { recuerdos(medios, hoy, java.time.ZoneId.systemDefault()) }
    val sobran = remember(modelo.duplicadas) { modelo.duplicadas.flatMap { it.drop(1) } }
    fun ir(p: Pantalla): () -> Unit = { modelo.pantalla = p }

    val pesoVideos = videos.total()
    val pesoFotos = medios.total() - pesoVideos
    val usado = modelo.espacioTotal - modelo.espacioLibre
    val partes = listOf(
        Parte("Fotos", pesoFotos, Tonos.fotos),
        Parte("Videos", pesoVideos, Tonos.videos),
        Parte("Apps y otros", max(0L, usado - pesoFotos - pesoVideos), Tonos.apps),
    )

    LazyColumn(
        Modifier.fillMaxSize().safeDrawingPadding(),
        state = posicion,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(58.dp))
                Text("Iris", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().cristal(MaterialTheme.shapes.extraLarge).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Anillo(partes, modelo.espacioTotal, Modifier.fillMaxWidth(0.74f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            peso(modelo.espacioLibre),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Apagado("libres de ${peso(modelo.espacioTotal)}")
                    }
                }
                Spacer(Modifier.height(18.dp))
                Leyenda(partes)
                if (avance != null) {
                    Spacer(Modifier.height(18.dp))
                    LinearProgressIndicator(progress = { avance }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Apagado(
                        if (avance < 0.2f) "Buscando copias exactas…"
                        else "Comparando fotos… ${(avance * 100).toInt()} %",
                    )
                }
            }
        }
        item {
            Button(onClick = {
                modelo.empezarGuia()
                modelo.pantalla = Pantalla.Guiada
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Iconos.magia, null, Modifier.size(24.dp))
                Text("Limpieza guiada")
            }
        }
        if (parcial) item {
            Column(Modifier.fillMaxWidth().cristal().padding(16.dp)) {
                Text("Solo diste acceso a una parte de tus fotos o videos.")
                TextButton(onClick = pedirAcceso) { Text("Cambiar permiso") }
            }
        }
        item {
            Par(
                { m -> Tarjeta("Copias exactas", cuenta(sobran, "de sobra", avance), sobran.firstOrNull(), m, ir(Pantalla.Duplicadas)) },
                { m ->
                    Tarjeta(
                        "Parecidas",
                        when {
                            modelo.parecidas.isNotEmpty() -> "${modelo.parecidas.size} grupos"
                            avance != null -> "Analizando…"
                            else -> "Nada por aquí"
                        },
                        modelo.parecidas.firstOrNull()?.first(), m, ir(Pantalla.Parecidas),
                    )
                },
            )
        }
        item {
            Par(
                { m -> Tarjeta("Videos", cuenta(videos, "", null), videos.firstOrNull(), m, ir(Pantalla.Videos)) },
                { m -> Tarjeta("Capturas", cuenta(capturas, "", null), capturas.firstOrNull(), m, ir(Pantalla.Capturas)) },
            )
        }
        item {
            Par(
                { m ->
                    Tarjeta(
                        "Borrosas", cuenta(modelo.borrosas, "", avance), modelo.borrosas.firstOrNull(), m,
                        ir(Pantalla.Borrosas),
                    )
                },
                { m ->
                    Tarjeta(
                        "Deslizar", "$porRevisar por revisar",
                        remember(medios) { medios.firstOrNull { !it.esVideo && !it.esCaptura } }, m,
                        ir(Pantalla.Deslizar),
                    )
                },
            )
        }
        item {
            Tarjeta(
                "Editar fotos", "Mejorar con un toque, filtros, recortar, texto y más",
                remember(medios) { medios.filter { !it.esVideo && !it.esCaptura }.maxByOrNull { it.momento } },
                Modifier.fillMaxWidth().height(148.dp), ir(Pantalla.Editar),
            )
        }
        if (recuerdos.isNotEmpty()) item {
            val (ano, lista) = recuerdos.first()
            Tarjeta(
                "Un día como hoy", haceAnos(ano, hoy) + " · ${recuerdos.sumOf { it.second.size }} recuerdos",
                lista.firstOrNull { !it.esVideo } ?: lista.first(), Modifier.fillMaxWidth().height(148.dp), ir(Pantalla.Recuerdos),
            )
        }
        item {
            Grupo("Crear") {
                Fila("Escáner", "Códigos QR de menús y documentos a PDF", ir(Pantalla.Escaner))
                Fila("Collage", "Une de 2 a 6 fotos", ir(Pantalla.Collage))
                Fila("Fotos a PDF", "Recibos y documentos en un archivo", ir(Pantalla.Pdf))
                Fila("Recortar video", "Quita partes o saca una foto", ir(Pantalla.Cortar))
                Fila("Carpeta privada", "Fotos cifradas, con tu huella", ir(Pantalla.Privada), ultima = true)
            }
        }
        item {
            Grupo("Liberar espacio") {
                Fila("Comprimir videos", "Pesan menos sin borrarlos", ir(Pantalla.Comprimir))
                Fila("WhatsApp", "Fotos, videos, audios y stickers", ir(Pantalla.WhatsApp))
                Fila("Apps sin usar", "Las que no abres hace 30 días", ir(Pantalla.SinUsar))
                Fila("Archivos pesados", "Del más pesado al más liviano", ir(Pantalla.Archivos))
                Fila(
                    "Papelera",
                    (modelo.papelera.size + modelo.archivosTirados.size).let { n ->
                        if (n == 0) "Nada por aquí"
                        else "$n · ${peso(modelo.papelera.total() + modelo.archivosTirados.sumOf { it.peso })}"
                    },
                    ir(Pantalla.Papelera), ultima = true,
                )
            }
        }
        item {
            Grupo("Entender el teléfono") {
                Fila("Mapa de espacio", "Qué carpeta ocupa más", ir(Pantalla.Mapa))
                Fila("Batería y datos", "Uso de cada app por día", ir(Pantalla.Bateria))
                Fila("Historial", "Lo que has liberado cada mes", ir(Pantalla.Historial))
                Aviso(modelo)
            }
        }
        item {
            TextButton(onClick = { modelo.analizar() }, enabled = avance == null) { Text("Analizar de nuevo") }
        }
    }
}

@Composable
private fun cuenta(lista: List<Medio>, extra: String, avance: Float?): String = when {
    lista.isNotEmpty() -> listOf("${lista.size}", extra, "· ${peso(lista.total())}")
        .filter { it.isNotEmpty() }.joinToString(" ")
    avance != null -> "Analizando…"
    else -> "Nada por aquí"
}

@Composable
private fun Par(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(148.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        a(Modifier.weight(1f).fillMaxHeight())
        b(Modifier.weight(1f).fillMaxHeight())
    }
}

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
private fun Grupo(titulo: String, filas: @Composable () -> Unit) {
    Column {
        Text(
            titulo, Modifier.padding(start = 6.dp, top = 8.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        )
        Column(Modifier.fillMaxWidth().cristal()) { filas() }
    }
}

@Composable
private fun Raya() = HorizontalDivider(
    Modifier.padding(horizontal = 18.dp),
    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
)

@Composable
private fun Fila(titulo: String, texto: String, abrir: () -> Unit, ultima: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = abrir).padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        Modifier.fillMaxWidth().clickable { cambiar(!modelo.recordar) }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Recordatorio semanal", fontWeight = FontWeight.SemiBold)
            Apagado("Solo si hay más de 300 MB por limpiar")
        }
        Switch(modelo.recordar, { cambiar(it) })
    }
}
