package com.hossa.limpiafotos

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun pedirAccesoTotal(c: Context) {
    try {
        c.startActivity(
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", c.packageName, null),
            ),
        )
    } catch (e: Exception) {
        abrir(
            c, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            "Busca «Acceso a todos los archivos» en Ajustes",
        )
    }
}

private fun raices(c: Context): List<File> =
    c.getSystemService(StorageManager::class.java).storageVolumes
        .mapNotNull { it.directory }
        .ifEmpty { listOf(Environment.getExternalStorageDirectory()) }

internal fun verArchivo(c: Context, ruta: String, nombre: String) {
    val base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val id = try {
        @Suppress("DEPRECATION")
        c.contentResolver.query(
            base, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DATA}=?", arrayOf(ruta), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
    } catch (e: Exception) {
        null
    }
    if (id == null) {
        Toast.makeText(c, "Este archivo no se puede abrir desde aquí", Toast.LENGTH_SHORT).show()
        return
    }
    val mime = MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(nombre.substringAfterLast('.', "").lowercase()) ?: "*/*"
    abrir(
        c,
        Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(base, id), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        "No hay una app para abrirlo",
    )
}

enum class Fuente(val titulo: String) { Telefono("Archivos pesados"), WhatsApp("WhatsApp") }

@Composable
internal fun PedirAccesoTotal(relleno: PaddingValues) {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().padding(relleno).padding(20.dp)) {
        Text(
            "Para ver todas las carpetas, Android pide un permiso aparte: " +
                "«Acceso a todos los archivos». Actívalo para Limpia Fotos y vuelve.",
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { pedirAccesoTotal(c) }, modifier = Modifier.fillMaxWidth()) { Text("Dar acceso") }
    }
}

@Composable
fun Archivos(
    fuente: Fuente,
    criterio: Criterio,
    ordenarPor: (Criterio) -> Unit,
    alLiberar: (Long) -> Unit,
    alBorrar: () -> Unit,
    volver: () -> Unit,
) {
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    var acceso by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var vuelta by remember { mutableIntStateOf(0) }
    var todos by remember { mutableStateOf<List<Archivo>?>(null) }
    var tipo by remember { mutableStateOf<String?>(null) }
    var marcados by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmar by remember { mutableStateOf(false) }
    var borrando by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        acceso = Environment.isExternalStorageManager()
        vuelta++
    }
    LaunchedEffect(acceso, vuelta) {
        if (acceso) {
            val r = withContext(Dispatchers.IO) { 
                if (fuente == Fuente.WhatsApp) BuscaArchivos.deWhatsApp(raices(c)) { isActive }
                else BuscaArchivos.buscar(raices(c)) { isActive }
            }
            todos = r
            val rutas = r.mapTo(HashSet()) { it.ruta }
            marcados = marcados.filterTo(HashSet()) { it in rutas }
        }
    }

    val lista = remember(todos, tipo, criterio) {
        val base = todos.orEmpty().filter { tipo == null || it.grupo == tipo }
        when (criterio) {
            Criterio.Livianas -> base.sortedBy { it.peso }
            Criterio.Recientes -> base.sortedByDescending { it.fecha }
            Criterio.Antiguas -> base.sortedBy { it.fecha }
            Criterio.Nombre -> base.sortedBy { it.nombre.lowercase() }
            else -> base.sortedByDescending { it.peso }
        }
    }
    val elegidos = remember(todos, marcados) { todos.orEmpty().filter { it.ruta in marcados } }
    val pesoElegido = Formatter.formatShortFileSize(c, elegidos.sumOf { it.peso })

    Marco(
        fuente.titulo,
        volver,
        acciones = {
            if (marcados.isNotEmpty()) {
                TextButton(onClick = { marcados = emptySet() }) { Text("Ninguno") }
            } else if (tipo != null && lista.isNotEmpty()) {
                TextButton(onClick = { marcados = lista.mapTo(HashSet()) { it.ruta } }) { Text("Todos") }
            }
        },
        abajo = {
            if (elegidos.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Button(
                    onClick = { confirmar = true },
                    enabled = !borrando,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(if (borrando) "Borrando…" else "Borrar ${elegidos.size} · $pesoElegido") }
            }
        },
    ) { relleno ->
        if (!acceso) {
            PedirAccesoTotal(relleno)
        } else {
            Column(Modifier.fillMaxSize().padding(relleno)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(tipo == null, { tipo = null }, { Text("Todos") })
                    val grupos = remember(todos) {
                        todos.orEmpty().groupBy { it.grupo }.mapValues { (_, g) -> g.sumOf { it.peso } }
                            .entries.sortedByDescending { it.value }
                    }
                    grupos.forEach { (g, b) ->
                        FilterChip(tipo == g, { tipo = g }, { Text("$g · ${peso(b)}") })
                    }
                }
                Ordenar(criterio, Criterio.basicos + Criterio.Nombre, ordenarPor)
                Text(
                    if (todos == null) "Buscando archivos…"
                    else "${lista.size} archivos · ${Formatter.formatShortFileSize(c, lista.sumOf { it.peso })}",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(lista, key = { it.ruta }) { a ->
                        FilaArchivo(a, a.ruta in marcados, { verArchivo(c, a.ruta, a.nombre) }) {
                            marcados = if (a.ruta in marcados) marcados - a.ruta else marcados + a.ruta
                        }
                    }
                }
            }
        }
    }

    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("¿Borrar para siempre?") },
        text = {
            Text(
                "${elegidos.size} archivos, $pesoElegido. Aquí no pasan por la papelera: " +
                    "no se pueden recuperar." +
                    if (elegidos.any { it.esCopiaDeWhatsApp }) {
                        "\n\nOjo: marcaste copias de seguridad de WhatsApp. Sin ellas podrías perder " +
                            "chats si cambias de teléfono."
                    } else {
                        ""
                    },
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmar = false
                borrando = true
                val lote = elegidos
                alcance.launch {
                    val borrados = withContext(Dispatchers.IO) {
                        lote.filter { a ->
                            try {
                                File(a.ruta).delete()
                            } catch (e: Exception) {
                                false
                            }
                        }
                    }
                    borrando = false
                    val fallaron = lote.size - borrados.size
                    if (fallaron > 0) Toast.makeText(
                        c, "$fallaron no se pudieron borrar", Toast.LENGTH_LONG,
                    ).show()
                    alLiberar(borrados.sumOf { it.peso })
                    vuelta++
                    alBorrar()
                }
            }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun FilaArchivo(a: Archivo, marcado: Boolean, ver: () -> Unit, alternar: () -> Unit) {
    val c = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alternar).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(marcado, { alternar() })
        if (a.tipo == Tipo.Fotos || a.tipo == Tipo.Videos) {
            val mini by produceState<ImageBitmap?>(null, a.ruta) { value = Miniaturas.deArchivo(a) }
            Box(
                Modifier.padding(end = 10.dp).size(48.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) { mini?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        }
        Column(Modifier.weight(1f)) {
            Text(a.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                a.carpeta.ifEmpty { "Carpeta principal" },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${Formatter.formatShortFileSize(c, a.peso)} · " +
                    DateUtils.formatDateTime(
                        c, a.fecha, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or
                            DateUtils.FORMAT_ABBREV_MONTH,
                    ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        TextButton(onClick = ver) { Text("Abrir") }
    }
}
