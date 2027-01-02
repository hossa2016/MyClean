package com.hossa.limpiafotos

import androidx.core.content.IntentCompat
import androidx.activity.SystemBarStyle
import android.graphics.Color
import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Acceso { Ninguno, Parcial, Total }

class MainActivity : ComponentActivity() {
    private val modelo: Modelo by viewModels()
    private var acceso by mutableStateOf(Acceso.Ninguno)
    private var yaPedido = false

    private val confirmar =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            modelo.respuesta(it.resultCode == RESULT_OK, ::lanzar)
        }

    private val pedirPermiso =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            revisarAcceso()
            // Si Android ya no muestra la pregunta, solo queda abrir los ajustes.
            if (acceso == Acceso.Ninguno && yaPedido) abrirAjustes()
            yaPedido = true
        }

    private val pedirLugar = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        getSharedPreferences("limpia", MODE_PRIVATE).edit().putBoolean("pidio_ubicacion", true).apply()
    }
    private var pidiendoLugar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) {
            Recibidos.limpiar(this)
            abrirPantalla(intent)
            // Restos de un escaneo o un video que Android cortó a la mitad.
            kotlin.concurrent.thread { SinUbicacion.limpiarViejas(applicationContext) }
            java.io.File(cacheDir, "paginas").deleteRecursively()
            if (!modelo.compresor.trabajando) {
                modelo.interrumpido = modelo.compresor.interrumpido()
                java.io.File(cacheDir, "musica").deleteRecursively()
            }
        }
        setContent {
            Tema {
                if (acceso == Acceso.Ninguno) {
                    PantallaPermiso(::pedir)
                } else {
                    Aplicacion(
                        modelo = modelo,
                        parcial = acceso == Acceso.Parcial,
                        pedirAcceso = ::pedir,
                        pedir = { p, accion -> modelo.preparar(p, accion, ::lanzar) },
                        esconder = { modelo.esconder(it, ::lanzar) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        abrirPantalla(intent)
    }

    /** Permite abrir una sección directamente, sin pasar por el inicio. */
    private fun abrirPantalla(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            // Volver a la app desde las recientes trae el mismo pedido de antes: ya se atendió.
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            val uris = if (intent.action == Intent.ACTION_SEND) {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }
            modelo.conCuidado { modelo.recibir(uris) }
            return
        }
        val nombre = intent.getStringExtra("pantalla") ?: return
        Pantalla.entries.firstOrNull { it.name == nombre }?.let {
            if (it == modelo.pantalla && it != Pantalla.Guiada) return
            modelo.conCuidado {
                modelo.editando = null
                modelo.cortandoVideo = null
                // Desde el aviso o el widget siempre empieza por el principio.
                if (it == Pantalla.Guiada) modelo.empezarGuia()
                modelo.pantalla = it
            }
        }
    }

    override fun onResume() {
        super.onResume()
        revisarAcceso()
        if (acceso != Acceso.Ninguno) {
            modelo.recargar()
            pedirUbicacion()
        }
        MiWidget.actualizar(this)
    }

    private fun lanzar(pendiente: PendingIntent) {
        confirmar.launch(IntentSenderRequest.Builder(pendiente.intentSender).build())
    }

    private fun tiene(permiso: String) =
        checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED

    private fun revisarAcceso() {
        acceso = when {
            Build.VERSION.SDK_INT < 33 ->
                if (tiene(Manifest.permission.READ_EXTERNAL_STORAGE)) Acceso.Total else Acceso.Ninguno
            tiene(Manifest.permission.READ_MEDIA_IMAGES) && tiene(Manifest.permission.READ_MEDIA_VIDEO) ->
                Acceso.Total
            tiene(Manifest.permission.READ_MEDIA_IMAGES) || tiene(Manifest.permission.READ_MEDIA_VIDEO) ->
                Acceso.Parcial
            Build.VERSION.SDK_INT >= 34 &&
                tiene(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Acceso.Parcial
            else -> Acceso.Ninguno
        }
    }

    private fun pedir() {
        pedirPermiso.launch(
            when {
                Build.VERSION.SDK_INT >= 34 -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                )
                Build.VERSION.SDK_INT >= 33 -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                )
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            },
        )
    }

    /** Una sola vez: sin este permiso Android quita la ubicación al editar, comprimir o esconder. */
    private fun pedirUbicacion() {
        val ajustes = getSharedPreferences("limpia", MODE_PRIVATE)
        if (tiene(Manifest.permission.ACCESS_MEDIA_LOCATION) || ajustes.getBoolean("pidio_ubicacion", false)) return
        // Android pausa la app mientras pregunta: sin esto preguntaría dos veces.
        if (pidiendoLugar) return
        pidiendoLugar = true
        pedirLugar.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }

    private fun abrirAjustes() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }
}
