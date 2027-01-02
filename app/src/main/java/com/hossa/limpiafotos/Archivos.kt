package com.hossa.limpiafotos

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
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

internal fun raices(c: Context): List<File> =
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
        Avisos.mostrar("Este archivo no se puede abrir desde aquí")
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

enum class Fuente(val titulo: String) { Telefono("Archivos pesados"), WhatsApp("WhatsApp"), Repetidos("Repetidos") }

@Composable
internal fun PedirAccesoTotal(relleno: PaddingValues) {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().padding(relleno).padding(20.dp)) {
        Text(
            "Para ver todas las carpetas, Android pide un permiso aparte: " +
                "«Acceso a todos los archivos». Actívalo para Iris y vuelve.",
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
    tirar: suspend (List<Archivo>) -> Int,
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
        val antes = todos
        if (acceso && antes != null) {
            // Al volver de abrir un archivo basta con ver cuáles siguen ahí.
            todos = withContext(Dispatchers.IO) { antes.filter { File(it.ruta).exists() } }
        } else if (acceso) {
            val r = withContext(Dispatchers.IO) { 
                if (fuente == Fuente.WhatsApp) BuscaArchivos.deWhatsApp(raices(c)) { isActive }
                else if (fuente == Fuente.Repetidos) BuscaArchivos.repetidos(raices(c)) { isActive }
                else BuscaArchivos.buscar(raices(c)) { isActive }
            }
            todos = r
            val rutas = r.mapTo(HashSet()) { it.ruta }
            marcados = marcados.filterTo(HashSet()) { it in rutas }
        }
    }

    var enviados by remember { mutableStateOf(false) }
    var viejos by remember { mutableStateOf(false) }
    val lista = remember(todos, tipo, criterio, enviados, viejos) {
        val hace6 = System.currentTimeMillis() - 182L * 86_400_000
        val base = todos.orEmpty().filter {
            (tipo == null || it.grupo == tipo) && (!enviados || it.enviado) && (!viejos || it.fecha < hace6)
        }
        when (criterio) {
            Criterio.Livianas -> base.sortedBy { it.peso }
            Criterio.Recientes -> base.sortedByDescending { it.fecha }
            Criterio.Antiguas -> base.sortedBy { it.fecha }
            Criterio.Nombre -> base.sortedBy { it.nombre.lowercase() }
            else -> base.sortedByDescending { it.peso }
        }
    }
    val elegidos = remember(todos, marcados) { todos.orEmpty().filter { it.ruta in marcados } }

    fun tirarElegidos() {
        borrando = true
        alcance.launch {
            // Un repetido solo se quita si la otra copia sigue en su lugar en este momento.
            val lote = withContext(Dispatchers.IO) {
                elegidos.filter { a -> a.igualA == null || File(a.igualA).let { it.isFile && it.length() == a.peso } }
            }
            val fallaron = tirar(lote)
            borrando = false
            if (fallaron > 0) Avisos.mostrar("$fallaron no se pudieron mover")
            // Se quitan de la lista los que ya no están, sin recorrer otra vez todo el teléfono.
            todos = withContext(Dispatchers.IO) { todos?.filter { File(it.ruta).exists() } }
            marcados = emptySet()
        }
    }

    Marco(
        fuente.titulo,
        volver,
        acciones = {
            if (marcados.isNotEmpty()) {
                TextButton(onClick = { marcados = emptySet() }) { Text("Ninguno") }
            } else if ((tipo != null || enviados || viejos || fuente == Fuente.Repetidos) && lista.isNotEmpty()) {
                TextButton(onClick = { marcados = lista.mapTo(HashSet()) { it.ruta } }) { Text("Marcar todo") }
            }
        },
        abajo = {
            if (elegidos.isNotEmpty()) BarraElegidas(
                elegidos(elegidos.size, elegidos.sumOf { it.peso }) +
                    // Lo marcado bajo otro filtro también se va: que se sepa.
                    (elegidos.size - lista.count { it.ruta in marcados }).let { if (it == 0) "" else "\n$it no se ${if (it == 1) "ve" else "ven"} con este filtro" },
            ) {
                BotonBorrar(
                    if (borrando) "Moviendo…" else "A la papelera",
                    { if (elegidos.any { it.esCopiaDeWhatsApp }) confirmar = true else tirarElegidos() },
                    Modifier.weight(1f), !borrando,
                )
            }
        },
    ) { relleno ->
        if (!acceso) {
            PedirAccesoTotal(relleno)
        } else {
            val grupos = remember(todos) {
                todos.orEmpty().groupBy { it.grupo }.mapValues { (_, g) -> g.sumOf { it.peso } }.entries.sortedByDescending { it.value }
            }
            // La cabecera se desplaza con la lista: fija, se comía media pantalla.
            LazyColumn(Modifier.fillMaxSize().padding(relleno.soloArriba()), contentPadding = relleno.alFondo()) {
                item(key = "filtros") {
                    if (grupos.size > 1) Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(tipo == null, { tipo = null }, { Text("Todo tipo") })
                        grupos.forEach { (g, b) -> FilterChip(tipo == g, { tipo = g }, { Text("$g · ${peso(b)}") }) }
                    }
                    if (fuente == Fuente.WhatsApp) Row(
                        Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(enviados, { enviados = !enviados }, { Text("Enviados") })
                        FilterChip(viejos, { viejos = !viejos }, { Text("Más de 6 meses") })
                    }
                    if (enviados) Apagado(
                        "Lo que enviaste suele seguir en tu galería, pero no siempre: mira antes de quitar.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    if (fuente == Fuente.Repetidos) Apagado(
                        "Aquí salen solo las copias que sobran. Una igual se queda en su carpeta.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Ordenar(criterio, Criterio.basicos + Criterio.Nombre, ordenarPor)
                    Apagado(
                        if (todos == null) if (fuente == Fuente.Repetidos) "Comparando archivos…" else "Buscando archivos…"
                        else if (lista.isEmpty()) if (fuente == Fuente.Repetidos) "No hay documentos repetidos" else "No hay nada con esos filtros"
                        else "${cuantos(lista.size, "archivo", "archivos")} · ${peso(lista.sumOf { it.peso })}",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                items(lista, key = { it.ruta }) { a ->
                    FilaArchivo(a, a.ruta in marcados, { verArchivo(c, a.ruta, a.nombre) }) {
                        marcados = if (a.ruta in marcados) marcados - a.ruta else marcados + a.ruta
                    }
                }
            }
        }
    }

    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("Son copias de WhatsApp") },
        text = {
            Text(
                "Marcaste copias de seguridad de tus chats. Sin ellas podrías perder conversaciones si cambias de " +
                    "teléfono. Puedes restaurarlas desde la papelera durante 30 días.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmar = false
                tirarElegidos()
            }, colors = textoRojo()) { Text("Mover igual") }
        },
        dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
    )
}

/** Papelera de todo lo que no pasa por la de Android: documentos, audios, APK y archivos de WhatsApp. */
@Composable
fun ArchivosTirados(modelo: Modelo, arriba: @Composable () -> Unit) {
    val c = LocalContext.current
    val todos = modelo.archivosTirados
    var marcados by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmar by remember { mutableStateOf(false) }
    val elegidos = todos.filter { it.clave in marcados }
    Marco(
        "Papelera", modelo::atras,
        acciones = {
            if (todos.isNotEmpty()) TextButton(onClick = {
                marcados = if (elegidos.size == todos.size) emptySet() else todos.mapTo(HashSet()) { it.clave }
            }) { Text(if (elegidos.size == todos.size) "Ninguno" else "Marcar todo") }
        },
        abajo = {
            if (elegidos.isNotEmpty()) BarraElegidas(elegidos(elegidos.size, elegidos.sumOf { it.peso })) {
                OutlinedButton(onClick = {
                    modelo.restaurarArchivos(elegidos)
                    marcados = emptySet()
                }) { Text("Restaurar") }
                BotonBorrar("Borrar", { confirmar = true }, Modifier.weight(1f))
            }
        },
    ) { relleno ->
        Column(Modifier.fillMaxSize().padding(relleno.soloArriba())) {
            arriba()
            if (todos.isEmpty()) Vacio(PaddingValues(0.dp), "No hay archivos aquí")
            else {
                Apagado(
                    "Siguen ocupando espacio. Se borran solos a los 30 días de estar aquí.",
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                LazyColumn(contentPadding = relleno.alFondo()) {
                    items(todos, key = { it.clave }) { e ->
                        val a = remember(e.clave) {
                            Archivo(
                                e.archivo.path, e.nombre, "Estaba en ${nombreCarpeta(File(e.original).parentFile?.name.orEmpty())}", e.peso,
                                if (e.fecha == Long.MAX_VALUE) System.currentTimeMillis() else e.fecha, Tipo.de(e.nombre),
                            )
                        }
                        FilaArchivo(a, e.clave in marcados, null) {
                            marcados = if (e.clave in marcados) marcados - e.clave else marcados + e.clave
                        }
                    }
                }
            }
        }
    }
    if (confirmar) BorrarParaSiempre(elegidos.size, elegidos.sumOf { it.peso }, { confirmar = false }) {
        confirmar = false
        modelo.borrarArchivos(elegidos)
        marcados = emptySet()
    }
}

@Composable
fun BorrarParaSiempre(n: Int, bytes: Long, cancelar: () -> Unit, borrar: () -> Unit) = AlertDialog(
    onDismissRequest = cancelar,
    title = { Text("¿Borrar para siempre?") },
    text = { Text("${cuantos(n, "archivo", "archivos")}, ${peso(bytes)}. Esto ya no se puede deshacer.") },
    confirmButton = { TextButton(onClick = borrar, colors = textoRojo()) { Text("Borrar") } },
    dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } },
)

private fun haceCuanto(fecha: Long): String {
    val dias = (System.currentTimeMillis() - fecha) / 86_400_000
    return when {
        dias < 1 -> "hoy"
        dias < 2 -> "ayer"
        dias < 60 -> "hace $dias días"
        dias < 730 -> "hace ${dias / 30} meses"
        else -> "hace ${dias / 365} años"
    }
}

@Composable
private fun FilaArchivo(a: Archivo, marcado: Boolean, ver: (() -> Unit)?, alternar: () -> Unit) {
    val c = LocalContext.current
    Row(
        Modifier.fillMaxWidth().toggleable(marcado, role = Role.Checkbox) { alternar() }.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(marcado, null, Modifier.padding(12.dp))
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
                a.igualA?.let { "Se queda: ${File(it).name}, en ${nombreCarpeta(File(it).parentFile?.name.orEmpty())}" }
                    ?: if (a.carpeta.startsWith("Estaba en")) a.carpeta else lugarLegible(a.carpeta),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (a.igualA != null) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${Formatter.formatShortFileSize(c, a.peso)} · ${haceCuanto(a.fecha)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (ver != null) BotonIcono(Iconos.ver, "Abrir ${a.nombre}", ver, lado = 42.dp)
    }
}
