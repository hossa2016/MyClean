package com.hossa.limpiafotos

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun desbloquear(c: Context, corte: CancellationSignal, avisar: (String) -> Unit, listo: () -> Unit) {
    if (!c.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
        avisar("Primero ponle huella, PIN o patrón al teléfono en Ajustes")
        return
    }
    BiometricPrompt.Builder(c)
        .setTitle("Carpeta privada")
        .setSubtitle("Confirma que eres tú")
        .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            corte, c.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = listo()

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    ) avisar(errString.toString())
                }
            },
        )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Privada(modelo: Modelo, esconder: (List<Medio>) -> Unit) {
    val c = LocalContext.current
    val salir = modelo::atras
    var agregando by remember { mutableStateOf(false) }
    var marcadas by remember { mutableStateOf<Set<String>>(emptySet()) }
    var viendo by remember { mutableStateOf<Escondida?>(null) }
    var borrar by remember { mutableStateOf(false) }
    var eligiendo by remember { mutableStateOf(false) }

    val corte = remember { mutableStateOf(CancellationSignal()) }

    // Ni capturas de pantalla ni vista previa en la lista de apps recientes.
    DisposableEffect(Unit) {
        val w = (c as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            corte.value.cancel()
            modelo.cerrarCofre()
        }
    }
    var copiando by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viendo = null
        // Si quedara abierto, otra persona podría ponerle su propia contraseña a una copia.
        copiando = false
        modelo.cerrarCofre()
    }

    // Elegir el archivo saca de la app y la carpeta se cierra; por eso se recupera desde aquí,
    // donde la prueba de que es tuya es la contraseña de la copia.
    var copia by remember { mutableStateOf<android.net.Uri?>(null) }
    val elegirCopia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { copia = it }
    copia?.let { u ->
        PedirContrasena("Recuperar copia", "Escribe la contraseña con la que la creaste.", false, { copia = null }) {
            copia = null
            modelo.restaurarCofre(u, it)
        }
    }
    if (copiando) PedirContrasena(
        "Copia de seguridad",
        "Se guarda cifrada en Descargas, y al terminar puedes enviarla a la nube. Si olvidas la contraseña, nadie puede abrirla.",
        true, { copiando = false },
    ) {
        copiando = false
        modelo.copiarCofre(it)
    }

    if (modelo.ofrecerEnvio) AlertDialog(
        onDismissRequest = { modelo.ofrecerEnvio = false },
        title = { Text("Copia lista") },
        text = {
            Text(
                "Por ahora está solo en este teléfono, en Descargas, carpeta Iris. Envíala a la nube o a otro lugar: " +
                    "va cifrada y solo abre con tu contraseña.",
            )
        },
        confirmButton = { Button(onClick = { modelo.enviarCopia(c) }) { Text("Enviar copia") } },
        dismissButton = { TextButton(onClick = { modelo.ofrecerEnvio = false }) { Text("Después") } },
    )

    val lista = modelo.escondidas
    if (lista == null) Box {
        val cerrado = modelo.trabajoCofre
        Marco(
            "Carpeta privada", salir,
            // Fijo abajo: con letra muy grande no puede quedar fuera de la pantalla.
            abajo = {
                Button(
                    onClick = {
                        corte.value = CancellationSignal()
                        desbloquear(c, corte.value, { modelo.mensaje = it }) {
                            // Si mientras tanto se pasó a otra pantalla, la huella ya no abre nada.
                            if (modelo.pantalla == Pantalla.Privada) modelo.abrirCofre()
                        }
                    },
                    enabled = modelo.trabajoCofre == null,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                ) { Text("Abrir") }
            },
        ) { relleno ->
            Column(
                Modifier.fillMaxSize().padding(relleno).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                modelo.falloCofre?.let {
                    Column(Modifier.fillMaxWidth().cristal(RoundedCornerShape(18.dp)).padding(16.dp)) {
                        Text("Tus fotos siguen guardadas", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        Text(it)
                    }
                    Spacer(Modifier.height(18.dp))
                }
                Text("Tus fotos y videos, bajo llave", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text("Se guardan cifradas y desaparecen de la galería. Se abren con tu huella, o con el PIN o patrón del teléfono.")
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth().cristal(RoundedCornerShape(18.dp)).padding(16.dp)) {
                    Text("Importante", color = MaterialTheme.colorScheme.error)
                    Text(
                        "Solo existen aquí. Si desinstalas la app, borras sus datos o cambias de teléfono sin sacarlas " +
                            "ni hacer una copia, se pierden para siempre.",
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { elegirCopia.launch(arrayOf("*/*")) }) { Text("Recuperar desde una copia") }
            }
        }
        cerrado?.let { Trabajando(it) }
    }
    if (lista == null) return

    if (agregando) {
        BackHandler { agregando = false }
        ElegirVarias(
            "Agregar", "Se cifran y salen de la galería. Las copias en la nube o en WhatsApp no se tocan.",
            modelo.medios, 1, 200, "Esconder", emptyList(), { agregando = false },
        ) {
            agregando = false
            esconder(it)
        }
        return
    }

    val elegidas = lista.filter { it.clave in marcadas }
    Box {
        Marco(
            "Carpeta privada",
            salir,
            acciones = {
                if (elegidas.isEmpty()) TextButton(onClick = { agregando = true }) { Text("Agregar") }
                else TextButton(onClick = {
                    marcadas = emptySet()
                    eligiendo = false
                }) { Text("Ninguna") }
            },
            abajo = {
                if (elegidas.isNotEmpty()) BarraElegidas(elegidos(elegidas.size, elegidas.sumOf { it.peso })) {
                    BotonIcono(Iconos.basura, "Borrar", { borrar = true }, lado = 50.dp)
                    Button(
                        onClick = {
                            modelo.sacarDelCofre(elegidas)
                            marcadas = emptySet()
                            eligiendo = false
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Devolver a la galería") }
                }
            },
        ) { relleno ->
            if (lista.isEmpty()) Vacio(
                relleno,
                if (modelo.ilegibles > 0) "Hay ${modelo.ilegibles} que no se pueden leer porque el archivo está dañado. " +
                    "Si tienes una copia de seguridad, recupérala."
                else "Todavía no hay fotos aquí",
            )
            else Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) {
                val sueltas = lista.count { it.clave !in modelo.conCopia }
                if (sueltas > 0) Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().cristal(RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (sueltas == 1) "1 sin copia" else "$sueltas sin copia",
                            color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
                        )
                        Apagado("Si pierdes el teléfono, se pierden.")
                    }
                    TextButton(onClick = { copiando = true }) { Text("Hacer copia") }
                }
                else if (modelo.copiaHecha != null && !modelo.copiaEnviada) Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().cristal(RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("¿Ya guardaste la copia en otro lugar?", fontWeight = FontWeight.SemiBold)
                        Apagado("Mientras esté solo en este teléfono, se pierde con él.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { modelo.enviarCopia(c) }) { Text("Enviar") }
                            TextButton(onClick = { modelo.confirmarCopia() }) { Text("Ya la guardé") }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dias = (System.currentTimeMillis() - modelo.fechaCopia) / 86_400_000
                    Apagado(
                        (if (lista.size == 1) "1 guardada" else "${lista.size} guardadas") +
                            if (sueltas > 0) "" else if (dias < 1) " · copia hecha hoy" else " · copia de hace $dias días",
                        Modifier.weight(1f),
                    )
                    TextButton(onClick = { eligiendo = !eligiendo }) { Text(if (eligiendo) "Ver" else "Elegir") }
                }
                if (modelo.ilegibles > 0) Text(
                    "Hay ${modelo.ilegibles} que no se pueden leer: el archivo está dañado.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error,
                )
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp),
                    contentPadding = relleno.alFondo(6.dp, 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(lista, key = { it.clave }) { e ->
                        val si = e.clave in marcadas
                        val forma = RoundedCornerShape(14.dp)
                        val mini by produceState<ImageBitmap?>(null, e.clave) {
                            value = withContext(Dispatchers.IO) { intentar { modelo.cofre.miniatura(e) }?.asImageBitmap() }
                        }
                        Box(
                            Modifier.aspectRatio(1f).clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)
                                .combinedClickable(
                                    onLongClick = { marcadas = marcadas + e.clave }, onLongClickLabel = "Elegir",
                                    onClickLabel = if (eligiendo || marcadas.isNotEmpty()) "Elegir" else "Ver",
                                ) {
                                    if (marcadas.isEmpty() && !eligiendo) viendo = e
                                    else marcadas = if (si) marcadas - e.clave else marcadas + e.clave
                                }
                                .semantics { selected = si }
                                .then(if (si) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, forma) else Modifier),
                        ) { mini?.let { Image(it, e.nombre, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            if (e.esVideo) Icon(
                                Icons.Filled.PlayArrow, null,
                                Modifier.align(Alignment.Center).size(38.dp).background(Color.Black.copy(alpha = .5f), CircleShape).padding(6.dp),
                                tint = Color.White,
                            )
                            if (si) Icon(
                                Iconos.listo, null,
                                Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape).padding(4.dp),
                                tint = sobreMenta,
                            )
                        }
                    }
                }
            }
        }
        viendo?.let { e ->
            Ver(modelo, e, cerrar = { viendo = null }) {
                marcadas = setOf(e.clave)
                viendo = null
            }
        }
        modelo.trabajoCofre?.let { t ->
            BackHandler {}
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = .8f)).clickable(enabled = false) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(t, color = Color.White)
                }
            }
        }
    }
    if (borrar) AlertDialog(
        onDismissRequest = { borrar = false },
        title = { Text("¿Borrar para siempre?") },
        text = { Text("${elegidas.size} en total. No pasan por la papelera y no hay otra copia en la app.") },
        confirmButton = {
            TextButton(onClick = {
                borrar = false
                modelo.borrarDelCofre(elegidas)
                marcadas = emptySet()
            }, colors = textoRojo()) { Text("Borrar") }
        },
        dismissButton = { TextButton(onClick = { borrar = false }) { Text("Cancelar") } },
    )
}

private fun <T> intentar(bloque: () -> T?): T? = try {
    bloque()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

@Composable
private fun Ver(modelo: Modelo, e: Escondida, cerrar: () -> Unit, marcar: () -> Unit) {
    BackHandler(onBack = cerrar)
    val zoom = remember(e.clave) { Zoom() }
    var fallo by remember(e.clave) { mutableStateOf(false) }
    var foto by remember(e.clave) { mutableStateOf<ImageBitmap?>(null) }
    if (e.esVideo) {
        VerVideo(modelo, e, cerrar, marcar)
        return
    }
    LaunchedEffect(e.clave) {
        foto = withContext(Dispatchers.IO) { intentar { modelo.cofre.grande(e) }?.asImageBitmap() }
        fallo = foto == null
    }
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(e.clave) {
                detectTransformGestures { _, pan, z, _ -> zoom.mover(pan, z, size.width.toFloat(), size.height.toFloat()) }
            },
            contentAlignment = Alignment.Center,
        ) {
            val f = foto
            if (f != null) Image(
                f, e.nombre,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.escala
                    scaleY = zoom.escala
                    translationX = zoom.corrida.x
                    translationY = zoom.corrida.y
                },
                contentScale = ContentScale.Fit,
            ) else if (fallo) Text("No pude abrir esta foto", color = Color.White) else CircularProgressIndicator()
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = marcar) { Text("Marcar", color = Color.White) }
            TextButton(onClick = cerrar, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Cerrar") }
        }
    }
}

/** El video se descifra a medida que se ve: nunca queda una copia abierta en el teléfono. */
@Composable
private fun VerVideo(modelo: Modelo, e: Escondida, cerrar: () -> Unit, marcar: () -> Unit) {
    var fallo by remember { mutableStateOf(false) }
    var forma by remember { mutableStateOf(16f / 9) }
    var andando by remember { mutableStateOf(false) }
    var listo by remember { mutableStateOf(false) }
    var punto by remember { mutableStateOf(0f) }
    val r = remember { MediaPlayer() }
    val lector = remember { intentar { modelo.cofre.lector(e) } }
    DisposableEffect(Unit) {
        onDispose {
            r.release()
            lector?.cerrar()
        }
    }
    LaunchedEffect(andando) {
        while (andando) {
            if (r.isPlaying) punto = r.currentPosition.toFloat() / r.duration.coerceAtLeast(1)
            delay(100)
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (fallo || lector == null) Text("No pude abrir este video", color = Color.White)
            else AndroidView(
                factory = { x ->
                    SurfaceView(x).apply {
                        // El video va en su propia capa: también hay que pedirle que no salga en capturas.
                        setSecure(true)
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(h: SurfaceHolder) {
                                try {
                                    r.setDisplay(h)
                                    r.setDataSource(object : MediaDataSource() {
                                        override fun readAt(pos: Long, b: ByteArray, off: Int, n: Int) =
                                            if (n == 0) 0 else lector.leer(pos, b, off, n)

                                        override fun getSize() = lector.largo
                                        override fun close() = Unit
                                    })
                                    r.setOnPreparedListener {
                                        if (it.videoWidth > 0) forma = it.videoWidth.toFloat() / it.videoHeight
                                        listo = true
                                        it.start()
                                        andando = true
                                    }
                                    r.setOnCompletionListener { andando = false }
                                    r.setOnErrorListener { _, _, _ ->
                                        fallo = true
                                        true
                                    }
                                    r.prepareAsync()
                                } catch (x: Exception) {
                                    fallo = true
                                }
                            }

                            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, a: Int) = Unit
                            override fun surfaceDestroyed(h: SurfaceHolder) = Unit
                        })
                    }
                },
                modifier = Modifier.aspectRatio(forma),
            )
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            Slider(punto, {
                punto = it
                if (listo && !fallo) r.seekTo((it * r.duration).toLong(), MediaPlayer.SEEK_CLOSEST)
            }, descripcion = "Posición")
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = marcar) { Text("Marcar", color = Color.White) }
                TextButton(onClick = {
                    if (andando) r.pause() else r.start()
                    andando = !andando
                }, enabled = listo && !fallo) { Text(if (andando) "Pausar" else "Ver", color = Color.White) }
                TextButton(onClick = cerrar) { Text("Cerrar", color = Color.White) }
            }
        }
    }
}

@Composable
private fun PedirContrasena(titulo: String, ayuda: String, nueva: Boolean, cancelar: () -> Unit, listo: (String) -> Unit) {
    var una by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf("") }
    val oculta = remember { PasswordVisualTransformation() }
    val teclado = KeyboardOptions(keyboardType = KeyboardType.Password)
    val falta = when {
        !nueva -> if (una.isEmpty()) "" else null
        una.length < 12 -> "Mínimo 12 caracteres. Sirven cuatro palabras al azar."
        una.all { it.isDigit() } -> "Solo números es fácil de adivinar. Agrega palabras."
        una.toSet().size < 5 -> "Es muy repetitiva. Usa palabras distintas."
        una != otra -> "Las dos deben ser iguales"
        else -> null
    }
    AlertDialog(
        onDismissRequest = cancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(ayuda)
                OutlinedTextField(
                    una, { una = it }, label = { Text("Contraseña") }, singleLine = true,
                    visualTransformation = oculta, keyboardOptions = teclado,
                )
                if (nueva) OutlinedTextField(
                    otra, { otra = it }, label = { Text("Repítela") }, singleLine = true,
                    visualTransformation = oculta, keyboardOptions = teclado,
                )
                if (una.isNotEmpty() && !falta.isNullOrEmpty()) Apagado(falta)
            }
        },
        confirmButton = { TextButton(onClick = { listo(una) }, enabled = falta == null) { Text("Listo") } },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } },
    )
}
