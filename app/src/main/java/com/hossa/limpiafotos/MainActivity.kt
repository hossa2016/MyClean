package com.hossa.limpiafotos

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) abrirPantalla(intent)
        setContent {
            Tema {
                if (acceso == Acceso.Ninguno) {
                    PantallaPermiso(::pedir)
                } else {
                    Aplicacion(
                        modelo = modelo,
                        parcial = acceso == Acceso.Parcial,
                        pedirAcceso = ::pedir,
                        ejecutar = { p, accion -> modelo.preparar(p, accion, ::lanzar) },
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
        val nombre = intent.getStringExtra("pantalla") ?: return
        Pantalla.entries.firstOrNull { it.name == nombre }?.let { modelo.pantalla = it }
    }

    override fun onResume() {
        super.onResume()
        revisarAcceso()
        if (acceso != Acceso.Ninguno) modelo.recargar()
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

    private fun abrirAjustes() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }
}
