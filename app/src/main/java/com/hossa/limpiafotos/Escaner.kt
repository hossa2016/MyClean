package com.hossa.limpiafotos

import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import android.os.PersistableBundle
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max

// ---------- Leer códigos ----------

private fun leerCodigo(fuente: LuminanceSource): String? {
    val lector = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }
    // Algunos menús traen el código en claro sobre oscuro.
    for (f in listOf(fuente, fuente.invert())) for (b in listOf(HybridBinarizer(f), GlobalHistogramBinarizer(f))) {
        try {
            return lector.decodeWithState(BinaryBitmap(b)).text
        } catch (e: ReaderException) {
            lector.reset()
        }
    }
    return null
}

private fun leerCodigo(i: ImageProxy): String? {
    val p = i.planes[0]
    val b = p.buffer
    val datos = ByteArray(b.remaining()).also { b.get(it) }
    if (datos.size < p.rowStride * (i.height - 1) + i.width) return null
    // La última fila puede venir sin relleno.
    val parejo = if (datos.size >= p.rowStride * i.height) datos else datos.copyOf(p.rowStride * i.height)
    return leerCodigo(PlanarYUVLuminanceSource(parejo, p.rowStride, i.height, 0, 0, i.width, i.height, false))
}

internal fun leerCodigo(b: Bitmap): String? {
    val p = IntArray(b.width * b.height)
    b.getPixels(p, 0, b.width, 0, 0, b.width, b.height)
    return leerCodigo(RGBLuminanceSource(b.width, b.height, p))
}

private object Leidos {
    private fun ajustes(c: Context) = c.getSharedPreferences("limpia", Context.MODE_PRIVATE)

    fun lista(c: Context): List<String> =
        ajustes(c).getString("codigos", "").orEmpty().split('\u0001').filter { it.isNotEmpty() && !Codigos.esSecreto(it) }

    fun anotar(c: Context, t: String) {
        if (Codigos.esSecreto(t)) return
        val l = (listOf(t) + lista(c).filter { it != t }).take(10)
        ajustes(c).edit().putString("codigos", l.joinToString("\u0001")).apply()
    }

    fun borrar(c: Context) = ajustes(c).edit().remove("codigos").apply()
}

// ---------- Hojas ----------

internal fun buscarHoja(b: Bitmap): List<Punto>? {
    val k = 260f / max(b.width, b.height)
    val chica = Bitmap.createScaledBitmap(b, max(8, (b.width * k).toInt()), max(8, (b.height * k).toInt()), true)
    val p = IntArray(chica.width * chica.height)
    chica.getPixels(p, 0, chica.width, 0, 0, chica.width, chica.height)
    val gris = IntArray(p.size) { ((p[it] shr 16 and 255) * 299 + (p[it] shr 8 and 255) * 587 + (p[it] and 255) * 114) / 1000 }
    return Hoja.buscar(gris, chica.width, chica.height)
}

internal fun enderezar(b: Bitmap, q: List<Punto>): Bitmap {
    val (w, h) = Hoja.medida(q, b.width, b.height)
    val desde = q.flatMap { listOf(it.x * b.width, it.y * b.height) }.toFloatArray()
    val hasta = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
    val m = Matrix().apply { setPolyToPoly(desde, 0, hasta, 0, 4) }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }
}

private fun girada(i: ImageProxy): Bitmap {
    val b = i.toBitmap()
    if (i.imageInfo.rotationDegrees == 0) return b
    val m = Matrix().apply { postRotate(i.imageInfo.rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
}

private class Pagina(val archivo: File, val mini: Bitmap)

// ---------- Pantalla ----------

@Composable
fun Escaner(modelo: Modelo) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val haptica = LocalHapticFeedback.current
    var documento by remember { mutableStateOf(false) }
    var codigo by remember { mutableStateOf<Codigo?>(null) }
    var recientes by remember { mutableStateOf(false) }
    var tomada by remember { mutableStateOf<Bitmap?>(null) }
    var paginas by remember { mutableStateOf<List<Pagina>>(emptyList()) }
    var terminando by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var salir by remember { mutableStateOf(false) }
    var permiso by remember { mutableStateOf(c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permiso = it
        if (!it) modelo.mensaje = "Sin la cámara puedes usar una foto de tu galería"
    }
    LaunchedEffect(Unit) { if (!permiso) pedir.launch(Manifest.permission.CAMERA) }

    fun encontrado(t: String) {
        if (codigo != null || t.isBlank()) return
        haptica.performHapticFeedback(HapticFeedbackType.LongPress)
        Leidos.anotar(c, t)
        codigo = Codigos.entender(t)
    }
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) alcance.launch {
            ocupado = "Leyendo la foto…"
            try {
                val b = withContext(Dispatchers.IO) { Taller.abrir(c, uri, if (documento) 12_000_000 else 3_000_000) }
                if (documento) tomada = b
                else withContext(Dispatchers.Default) { leerCodigo(b) }?.let { encontrado(it) }
                    ?: run { modelo.mensaje = "No encontré un código en esa foto" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                modelo.mensaje = "No pude abrir esa foto"
            }
            ocupado = null
        }
    }

    // Las páginas viven en la caché solo mientras se arma el PDF.
    DisposableEffect(Unit) { onDispose { File(c.cacheDir, "paginas").deleteRecursively() } }
    val volver = { if (paginas.isNotEmpty()) salir = true else modelo.atras() }
    BackHandler { if (terminando) terminando = false else if (tomada != null) tomada = null else volver() }

    val t = tomada
    if (t != null) {
        Esquinas(t, { tomada = null }) { q ->
            alcance.launch {
                ocupado = "Enderezando…"
                try {
                    val nueva = withContext(Dispatchers.Default) {
                        val recta = enderezar(t, q)
                        val dir = File(c.cacheDir, "paginas").apply { mkdirs() }
                        val f = File(dir, "${UUID.randomUUID()}.jpg")
                        f.outputStream().use { recta.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        val k = 300f / max(recta.width, recta.height)
                        Pagina(f, Bitmap.createScaledBitmap(recta, max(1, (recta.width * k).toInt()), max(1, (recta.height * k).toInt()), true))
                    }
                    paginas = paginas + nueva
                    tomada = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    modelo.mensaje = "No pude enderezar la hoja"
                }
                ocupado = null
            }
        }
        ocupado?.let { Trabajando(it) }
        return
    }
    if (terminando) {
        Armar(modelo, paginas, { terminando = false }, { paginas = it }) {
            paginas = emptyList()
            modelo.atras()
        }
        return
    }

    val control = remember {
        LifecycleCameraController(c).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            @Suppress("DEPRECATION")
            imageAnalysisTargetSize = CameraController.OutputSize(android.util.Size(1280, 960))
        }
    }
    val dueno = LocalLifecycleOwner.current
    val buscando by rememberUpdatedState(!documento && codigo == null && ocupado == null)
    var luz by remember { mutableStateOf(false) }
    DisposableEffect(permiso) {
        val hilo = Executors.newSingleThreadExecutor()
        val ultimo = longArrayOf(0)
        if (permiso) try {
            control.setImageAnalysisAnalyzer(hilo, ImageAnalysis.Analyzer { i ->
                i.use {
                    // Cinco veces por segundo bastan y no calientan el teléfono.
                    val ya = System.nanoTime()
                    if (buscando && ya - ultimo[0] > 200_000_000) {
                        ultimo[0] = ya
                        leerCodigo(it)?.let { x -> c.mainExecutor.execute { encontrado(x) } }
                    }
                }
            })
            control.bindToLifecycle(dueno)
        } catch (e: Exception) {
            modelo.mensaje = "No pude abrir la cámara"
        }
        onDispose {
            control.unbind()
            hilo.shutdown()
        }
    }

    fun tomar() {
        ocupado = "Tomando la foto…"
        try {
            control.takePicture(
                c.mainExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        alcance.launch {
                            try {
                                tomada = withContext(Dispatchers.Default) { image.use { girada(it) } }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                modelo.mensaje = "No alcanzó la memoria para esa foto. Cierra otras apps e intenta de nuevo"
                            }
                            ocupado = null
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        ocupado = null
                        modelo.mensaje = "No pude tomar la foto"
                    }
                },
            )
        } catch (e: IllegalStateException) {
            ocupado = null
            modelo.mensaje = "La cámara no está lista"
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (permiso) AndroidView(
            factory = { x ->
                PreviewView(x).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    controller = control
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        Mira(documento)
        Marco(
            "Escáner", volver,
            acciones = {
                BotonIcono(Iconos.linterna, "Linterna", {
                    luz = !luz
                    control.enableTorch(luz)
                }, enabled = permiso)
            },
            abajo = {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val x = codigo
                    if (x != null) TarjetaCodigo(x, modelo) { codigo = null }
                    else {
                        Text(
                            if (documento) "Pon la hoja sobre algo más oscuro" else "Apunta al código QR del menú",
                            Modifier.background(Color.Black.copy(alpha = .55f), CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
                            color = Color.White,
                        )
                        Row(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BotonIcono(Iconos.galeria, "Usar una foto", {
                                elegir.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }, lado = 54.dp)
                            if (documento) {
                                Box(
                                    Modifier.size(78.dp).border(4.dp, Color.White, CircleShape).padding(8.dp)
                                        .background(Brush.linearGradient(brillo()), CircleShape).clip(CircleShape)
                                        .clickable(enabled = permiso && ocupado == null) { tomar() }
                                        .semantics { contentDescription = "Tomar foto" },
                                )
                                Paginas(paginas) { terminando = true }
                            } else BotonIcono(Iconos.reloj, "Últimos códigos", { recientes = true }, lado = 54.dp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!documento, { documento = false }, { Text("Código QR") })
                            FilterChip(documento, { documento = true }, { Text("Documento") })
                        }
                    }
                }
            },
        ) { }
        ocupado?.let { Trabajando(it) }
    }

    if (recientes) {
        var lista by remember { mutableStateOf(Leidos.lista(c)) }
        AlertDialog(
            onDismissRequest = { recientes = false },
            title = { Text("Últimos códigos") },
            text = {
                if (lista.isEmpty()) Text("Todavía no has leído ninguno")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(lista) { _, l ->
                        val x = Codigos.entender(l)
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                codigo = x
                                recientes = false
                            }.padding(8.dp),
                        ) {
                            Text(x.titulo, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(l, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { recientes = false }) { Text("Cerrar") } },
            dismissButton = {
                if (lista.isNotEmpty()) TextButton(onClick = {
                    Leidos.borrar(c)
                    lista = emptyList()
                }) { Text("Borrar lista") }
            },
        )
    }
    if (salir) AlertDialog(
        onDismissRequest = { salir = false },
        title = { Text("¿Salir sin crear el PDF?") },
        text = { Text("Se pierden las ${paginas.size} páginas que escaneaste.") },
        confirmButton = {
            TextButton(onClick = { modelo.atras() }, colors = textoRojo()) { Text("Salir") }
        },
        dismissButton = { TextButton(onClick = { salir = false }) { Text("Seguir aquí") } },
    )
}

/** Marco de la cámara: cuadrado para códigos, vertical para hojas. */
@Composable
private fun Mira(documento: Boolean) {
    val tonos = brillo()
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val w = size.width * if (documento) .84f else .66f
        val h = if (documento) w * 1.3f else w
        val x = (size.width - w) / 2
        val y = (size.height - h) * if (documento) .36f else .40f
        val l = w * .14f
        val g = Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val b = Brush.linearGradient(tonos, Offset(x, y), Offset(x + w, y + h))
        for ((px, sx) in listOf(x to 1f, x + w to -1f)) for ((py, sy) in listOf(y to 1f, y + h to -1f)) {
            val r = l * .4f
            drawPath(
                Path().apply {
                    moveTo(px, py + sy * l)
                    lineTo(px, py + sy * r)
                    quadraticTo(px, py, px + sx * r, py)
                    lineTo(px + sx * l, py)
                },
                b, style = g,
            )
        }
    }
}

@Composable
private fun Paginas(paginas: List<Pagina>, terminar: () -> Unit) {
    if (paginas.isEmpty()) {
        Spacer(Modifier.size(54.dp))
        return
    }
    Button(onClick = terminar) { Text("Listo · ${paginas.size}", maxLines = 1) }
}

/** Primero muestra a dónde lleva; abrir es siempre decisión de la persona. */
@Composable
private fun TarjetaCodigo(x: Codigo, modelo: Modelo, otro: () -> Unit) {
    val c = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.Black.copy(alpha = .72f))
            .cristal(RoundedCornerShape(28.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (x.tipo == TipoCodigo.Enlace) Text("Lleva a", color = Color.White.copy(alpha = .7f))
        // La dirección va completa y con su dueño resaltado: cortarla podría esconder justo lo que importa.
        if (x.tipo == TipoCodigo.Enlace) {
            val dueno = Codigos.dueno(x.titulo)
            LetraContenida(1.3f) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White.copy(alpha = .6f))) { append(x.titulo.removeSuffix(dueno)) }
                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(dueno) }
                    },
                    Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        } else Text(
            x.titulo, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (x.tipo != TipoCodigo.Wifi) Text(
            x.texto, color = Color.White.copy(alpha = .7f), maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        x.aviso?.let { Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
        when (x.tipo) {
            TipoCodigo.Enlace -> {
                val ir = {
                    abrir(
                        c, Intent(Intent.ACTION_VIEW, Uri.parse(x.texto)).addCategory(Intent.CATEGORY_BROWSABLE),
                        "No hay un navegador para abrirlo",
                    )
                }
                // Con una advertencia encima, abrir no debe ser lo que más llama la atención.
                if (x.aviso == null) Button(onClick = ir, modifier = Modifier.fillMaxWidth()) { Text("Abrir enlace") }
                else OutlinedButton(onClick = ir, modifier = Modifier.fillMaxWidth()) { Text("Abrir de todos modos") }
            }
            TipoCodigo.Wifi -> Button(
                onClick = { abrir(c, Intent(android.provider.Settings.ACTION_WIFI_SETTINGS), "Abre Wi-Fi en Ajustes") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abrir Wi-Fi") }
            TipoCodigo.Texto -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                val clave = if (x.tipo == TipoCodigo.Wifi) Regex("(?:^|;)P:((?:\\\\.|[^;])*)").find(x.texto.drop(5))
                    ?.groupValues?.get(1)?.replace(Regex("\\\\(.)"), "$1") else null
                c.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Código", clave ?: x.texto).apply {
                        // Android la oculta en la vista previa del portapapeles.
                        if (Codigos.esSecreto(x.texto)) description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                    })
                modelo.mensaje = if (clave != null) "Clave copiada" else "Copiado"
            }) { Text(if (x.tipo == TipoCodigo.Wifi) "Copiar clave" else "Copiar") }
            TextButton(onClick = otro) { Text("Leer otro") }
        }
    }
}

/** Muestra la foto con cuatro esquinas que se pueden mover. */
@Composable
private fun Esquinas(b: Bitmap, repetir: () -> Unit, usar: (List<Punto>) -> Unit) {
    var q by remember(b) { mutableStateOf<List<Punto>?>(null) }
    var hallada by remember(b) { mutableStateOf(true) }
    LaunchedEffect(b) {
        val r = withContext(Dispatchers.Default) { buscarHoja(b) }
        hallada = r != null
        q = r ?: Hoja.porDefecto
    }
    val tonos = brillo()
    val puntos = q
    Marco(
        "Ajusta las esquinas", repetir,
        abajo = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = repetir) { Text("Repetir") }
                Button(
                    onClick = { puntos?.let(usar) }, enabled = puntos != null && Hoja.sirve(puntos),
                    modifier = Modifier.weight(1f),
                ) { Text("Usar página") }
            }
        },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno).padding(horizontal = 20.dp)) {
            Apagado(
                if (hallada) "Encontré la hoja. Mueve una esquina si quedó mal."
                else "No distinguí la hoja. Lleva cada esquina a su lugar.",
                Modifier.padding(bottom = 14.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.aspectRatio(b.width.toFloat() / b.height).systemGestureExclusion()) {
                    Image(b.asImageBitmap(), "Página", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (puntos != null) androidx.compose.foundation.Canvas(
                        Modifier.fillMaxSize().pointerInput(b) {
                            var cual = -1
                            detectDragGestures(
                                onDragStart = { o ->
                                    cual = q!!.indices.minBy { i ->
                                        (Offset(q!![i].x * size.width, q!![i].y * size.height) - o).getDistance()
                                    }
                                },
                            ) { cambio, d ->
                                cambio.consume()
                                q = q!!.mapIndexed { i, p ->
                                    if (i != cual) p else Punto(
                                        (p.x + d.x / size.width).coerceIn(0f, 1f), (p.y + d.y / size.height).coerceIn(0f, 1f),
                                    )
                                }
                            }
                        },
                    ) {
                        val o = puntos.map { Offset(it.x * size.width, it.y * size.height) }
                        val camino = Path().apply {
                            moveTo(o[0].x, o[0].y)
                            o.drop(1).forEach { lineTo(it.x, it.y) }
                            close()
                        }
                        drawPath(camino, tonos[1].copy(alpha = .20f))
                        drawPath(camino, Brush.linearGradient(tonos), style = Stroke(3.dp.toPx()))
                        o.forEach {
                            drawCircle(Color.White, 12.dp.toPx(), it)
                            drawCircle(tonos[1], 7.dp.toPx(), it)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Armar(
    modelo: Modelo, paginas: List<Pagina>, volver: () -> Unit, cambiar: (List<Pagina>) -> Unit, listo: () -> Unit,
) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    var nombre by remember {
        mutableStateOf("Escaneo ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm"))}")
    }
    var limpio by remember { mutableStateOf(true) }
    var haciendo by remember { mutableStateOf(0) }
    var hecho by remember { mutableStateOf<Pair<Uri, Long>?>(null) }
    Box {
        Marco(
            "Tu documento", volver,
            abajo = {
                Button(
                    onClick = {
                        haciendo = 1
                        alcance.launch {
                            try {
                                hecho = crearPdf(
                                    c, paginas.map { p -> { Taller.abrir(c, Uri.fromFile(p.archivo), 4_000_000) } },
                                    nombre, limpio, true,
                                ) { haciendo = it }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                modelo.mensaje = falloPdf(e)
                            }
                            haciendo = 0
                        }
                    },
                    enabled = paginas.isNotEmpty() && haciendo == 0,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                ) { Text("Crear PDF") }
            },
        ) { relleno ->
            LazyColumn(
                Modifier.fillMaxSize().padding(relleno), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    OutlinedTextField(nombre, { nombre = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(limpio, { limpio = true }, { Text("Blanco y negro") })
                        FilterChip(!limpio, { limpio = false }, { Text("A color") })
                    }
                }
                itemsIndexed(paginas, key = { _, p -> p.archivo.name }) { i, p ->
                    Row(
                        Modifier.fillMaxWidth().cristal(RoundedCornerShape(16.dp)).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            p.mini.asImageBitmap(), null,
                            Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop,
                        )
                        Text("Página ${i + 1}", Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                        BotonIcono(Iconos.basura, "Quitar página", { cambiar(paginas - p) }, lado = 40.dp)
                    }
                }
                item { TextButton(onClick = volver) { Text("Agregar otra página") } }
            }
        }
        if (haciendo > 0) Trabajando("Página $haciendo de ${paginas.size}…")
    }
    hecho?.let { (uri, tam) ->
        Guardado(
            "PDF creado", "Pesa ${peso(tam)}. Está en Descargas, en la carpeta Iris.",
            { compartir(c, uri, "application/pdf") }, { hecho = null }, listo,
        )
    }
}
