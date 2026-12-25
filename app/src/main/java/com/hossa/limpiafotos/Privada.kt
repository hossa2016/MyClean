package com.hossa.limpiafotos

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun desbloquear(c: Context, avisar: (String) -> Unit, listo: () -> Unit) {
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
            CancellationSignal(), c.mainExecutor,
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

@Composable
fun Privada(modelo: Modelo, esconder: (List<Medio>) -> Unit) {
    val c = LocalContext.current
    val salir = { modelo.pantalla = Pantalla.Inicio }
    var agregando by remember { mutableStateOf(false) }
    var marcadas by remember { mutableStateOf<Set<String>>(emptySet()) }
    var viendo by remember { mutableStateOf<Escondida?>(null) }
    var borrar by remember { mutableStateOf(false) }

    // Ni capturas de pantalla ni vista previa en la lista de apps recientes.
    DisposableEffect(Unit) {
        val w = (c as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            modelo.cerrarCofre()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viendo = null
        modelo.cerrarCofre()
    }

    val lista = modelo.escondidas
    if (lista == null) {
        Marco("Carpeta privada", salir) { relleno ->
            Column(
                Modifier.fillMaxSize().padding(relleno).padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Tus fotos, bajo llave", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text("Se guardan cifradas y desaparecen de la galería. Se abren con tu huella, o con el PIN o patrón del teléfono.")
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth().cristal(RoundedCornerShape(18.dp)).padding(16.dp)) {
                    Text("Importante", color = MaterialTheme.colorScheme.error)
                    Text(
                        "Estas fotos solo existen aquí. Si desinstalas la app, borras sus datos o cambias de " +
                            "teléfono sin sacarlas antes, se pierden para siempre.",
                    )
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { desbloquear(c, { modelo.mensaje = it }) { modelo.abrirCofre() } },
                    enabled = modelo.trabajoCofre == null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Abrir") }
            }
        }
        return
    }

    if (agregando) {
        BackHandler { agregando = false }
        val fotos = remember(modelo.medios) { modelo.medios.filter { !it.esVideo } }
        ElegirVarias(
            "Agregar fotos", "Android te pedirá permiso para quitarlas de la galería. Las copias en la nube o en WhatsApp no se tocan.",
            fotos, 1, 200, "Esconder", emptyList(), { agregando = false },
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
                if (elegidas.isEmpty()) TextButton(onClick = { agregando = true }) { Text("Agregar fotos") }
                else TextButton(onClick = { marcadas = emptySet() }) { Text("Ninguna") }
            },
            abajo = {
                if (elegidas.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(onClick = { borrar = true }) { Text("Borrar") }
                        Button(
                            onClick = {
                                modelo.sacarDelCofre(elegidas)
                                marcadas = emptySet()
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Devolver a la galería (${elegidas.size})") }
                    }
                }
            },
        ) { relleno ->
            if (lista.isEmpty()) Vacio(relleno, "Todavía no hay fotos aquí")
            else Column(Modifier.fillMaxSize().padding(relleno)) {
                Apagado(
                    "${lista.size} " + (if (lista.size == 1) "foto" else "fotos") + ". Toca una para verla.",
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp),
                    contentPadding = PaddingValues(6.dp),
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
                                .clickable { if (marcadas.isEmpty()) viendo = e else marcadas = if (si) marcadas - e.clave else marcadas + e.clave }
                                .then(if (si) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, forma) else Modifier),
                        ) { mini?.let { Image(it, e.nombre, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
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
        text = { Text("${elegidas.size} fotos. No pasan por la papelera y no hay otra copia en la app.") },
        confirmButton = {
            TextButton(onClick = {
                borrar = false
                modelo.borrarDelCofre(elegidas)
                marcadas = emptySet()
            }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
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
