package com.hossa.limpiafotos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object Carpetas {
    /** Android solo deja fotos dentro de DCIM y Pictures. */
    fun sirve(ruta: String) = ruta.startsWith("DCIM/") || ruta.startsWith("Pictures/")

    fun nombre(ruta: String) = ruta.trimEnd('/').substringAfterLast('/')

    /** La ruta de una carpeta nueva con ese nombre, o null si no queda nada que sirva como nombre. */
    fun nueva(nombre: String): String? =
        nombre.replace(Regex("[\\\\/:*?\"<>|\\n]"), " ").trim().trim('.').trim().take(40).takeIf { it.isNotEmpty() }?.let { "Pictures/$it/" }
}

/** Elegir a qué carpeta se va una foto: las que ya existen, o una nueva. */
@Composable
fun ElegirCarpeta(medios: List<Medio>, actual: String, cerrar: () -> Unit, elegir: (String) -> Unit) {
    val carpetas = remember(medios) {
        medios.filter { Carpetas.sirve(it.carpeta) }.groupingBy { it.carpeta }.eachCount().filter { it.key != actual }
            .entries.sortedByDescending { it.value }.take(30)
    }
    var nombre by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = cerrar, modifier = Modifier.imePadding(),
        title = { Text("Mover a una carpeta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    nombre, { nombre = it }, Modifier.fillMaxWidth(), placeholder = { Text("Carpeta nueva") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                )
                carpetas.forEach { (ruta, n) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { elegir(ruta) }.padding(vertical = 12.dp, horizontal = 6.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Icon(Iconos.carpeta, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(Carpetas.nombre(ruta), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Apagado("$n")
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { Carpetas.nueva(nombre)?.let(elegir) }, enabled = Carpetas.nueva(nombre) != null) { Text("Usar carpeta nueva") } },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cancelar") } },
    )
}
