package com.hossa.limpiafotos

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File

/** Lo que abre Ajustes → Iris → Almacenamiento, en vez de borrar todo sin explicar qué se pierde. */
class CuidarDatos : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val privadas = filesDir.listFiles().orEmpty().filter { it.name.startsWith("privada") }
            .sumOf { d -> d.list().orEmpty().count { it.endsWith(".datos") } }
        setContent {
            Tema {
                var seguro by remember { mutableStateOf(false) }
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp),
                ) {
                    Text("Datos de Iris", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (privadas > 0) "Tienes ${cuantos(privadas, "foto o video", "fotos y videos")} en la carpeta privada. Solo existen " +
                            "aquí: si borras los datos, se pierden para siempre, salvo que tengas una copia fuera del teléfono."
                        else "Si borras los datos se pierden tus estilos, ajustes y lo que ya revisaste. Las fotos de tu galería no se tocan.",
                    )
                    Button(onClick = {
                        startActivity(Intent(this@CuidarDatos, MainActivity::class.java).putExtra("pantalla", Pantalla.Privada.name))
                        finish()
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (privadas > 0) "Abrir la carpeta privada" else "Abrir Iris") }
                    OutlinedButton(onClick = {
                        cacheDir.listFiles().orEmpty().filter { it.name != "musica" && !it.name.startsWith("comprimiendo") }.forEach(File::deleteRecursively)
                        finish()
                    }, modifier = Modifier.fillMaxWidth()) { Text("Borrar solo lo temporal") }
                    TextButton(onClick = { seguro = true }, colors = textoRojo()) { Text("Borrar todos los datos") }
                }
                if (seguro) AlertDialog(
                    onDismissRequest = { seguro = false },
                    title = { Text("¿Borrar todo?") },
                    text = { Text(if (privadas > 0) "Vas a perder $privadas de la carpeta privada. No se puede deshacer." else "No se puede deshacer.") },
                    confirmButton = {
                        TextButton(onClick = { getSystemService(ActivityManager::class.java).clearApplicationUserData() }, colors = textoRojo()) {
                            Text("Borrar todo")
                        }
                    },
                    dismissButton = { Button(onClick = { seguro = false }) { Text("Cancelar") } },
                )
            }
        }
    }
}
