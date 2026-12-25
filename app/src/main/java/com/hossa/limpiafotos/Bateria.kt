package com.hossa.limpiafotos

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

private const val DIAS = 7

/** Cada arreglo tiene un valor por día; el último es hoy. */
private class AppUsada(val paquete: String, val nombre: String, val icono: ImageBitmap?) {
    val pantalla = LongArray(DIAS)
    val fondo = LongArray(DIAS)
    val moviles = LongArray(DIAS)
    val wifi = LongArray(DIAS)
}

private enum class Medida(val texto: String, val minimo: Long, val serie: (AppUsada) -> LongArray) {
    Pantalla("En pantalla", UN_MINUTO, { it.pantalla }),
    Fondo("Segundo plano", UN_MINUTO, { it.fondo }),
    Moviles("Datos móviles", CIEN_KB, { it.moviles }),
    Wifi("Wi-Fi", CIEN_KB, { it.wifi }),
}

private fun LongArray.en(dia: Int?): Long = if (dia == null) sum() else this[dia]

private const val UN_MINUTO = 60_000L
private const val CIEN_KB = 100_000L

internal fun tieneAcceso(c: Context): Boolean {
    val ops = c.getSystemService(AppOpsManager::class.java)
    return ops.unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName,
    ) == AppOpsManager.MODE_ALLOWED
}

private fun medianoche(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/** Bytes por uid (recibidos + enviados). Android los agrupa en tramos de unas dos horas. */
private fun leerRed(c: Context, tipo: Int, desde: Long, hasta: Long): Map<Int, Long> {
    val red = c.getSystemService(NetworkStatsManager::class.java)
    val total = HashMap<Int, Long>()
    try {
        val datos = red.querySummary(tipo, null, desde, hasta) ?: return total
        try {
            val b = NetworkStats.Bucket()
            while (datos.hasNextBucket()) {
                datos.getNextBucket(b)
                total[b.uid] = (total[b.uid] ?: 0L) + b.rxBytes + b.txBytes
            }
        } finally {
            datos.close()
        }
    } catch (e: Exception) {
        // Sin datos de red, los tiempos de uso se siguen mostrando.
    }
    return total
}

private fun leerHoy(uso: UsageStatsManager): Map<String, Tiempos> {
    val ahora = System.currentTimeMillis()
    val desde = medianoche()
    val lista = mutableListOf<EventoUso>()
    val eventos = uso.queryEvents(desde, ahora) ?: return emptyMap()
    val e = UsageEvents.Event()
    while (eventos.hasNextEvent()) {
        eventos.getNextEvent(e)
        lista += EventoUso(e.packageName.orEmpty(), e.className.orEmpty(), e.eventType, e.timeStamp)
    }
    return UsoApps.sumar(lista, desde, ahora)
}

/** Días anteriores: el sistema ya los guarda sumados, un registro por app y día. */
private fun leerAnteriores(uso: UsageStatsManager, inicios: List<Long>): List<Map<String, Tiempos>> {
    val dias = List(DIAS) { HashMap<String, Tiempos>() }
    for (e in uso.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, inicios.first(), inicios.last()).orEmpty()) {
        // El registro puede empezar un poco antes de medianoche; una hora de margen lo ubica bien.
        val dia = inicios.indexOfLast { it <= e.firstTimeStamp + 60 * UN_MINUTO }
        if (dia !in 0 until DIAS - 1) continue
        val previo = dias[dia][e.packageName] ?: Tiempos(0, 0)
        dias[dia][e.packageName] = Tiempos(
            previo.pantalla + e.totalTimeInForeground,
            previo.fondo + e.totalTimeForegroundServiceUsed,
        )
    }
    return dias
}

private fun iniciosDeDia(): List<Long> = (DIAS - 1 downTo 0).map { atras ->
    Calendar.getInstance().apply {
        timeInMillis = medianoche()
        add(Calendar.DAY_OF_YEAR, -atras)
    }.timeInMillis
}

@Suppress("DEPRECATION")
private fun leerApps(c: Context): List<AppUsada> {
    val uso = c.getSystemService(UsageStatsManager::class.java)
    val pm = c.packageManager
    val inicios = iniciosDeDia()
    val tiempos = leerAnteriores(uso, inicios).toMutableList()
    tiempos[DIAS - 1] = leerHoy(uso)

    val apps = HashMap<String, AppUsada?>()
    fun app(p: String): AppUsada? = apps.getOrPut(p) {
        try {
            val info = pm.getApplicationInfo(p, 0)
            if (p == c.packageName) null else AppUsada(p, pm.getApplicationLabel(info).toString(), icono(c, p))
        } catch (e: Exception) {
            null // Ya no está instalada.
        }
    }
    for (d in 0 until DIAS) {
        val hasta = inicios.getOrNull(d + 1) ?: System.currentTimeMillis()
        tiempos[d].forEach { (p, t) ->
            if (t.pantalla > 0 || t.fondo > 0) app(p)?.let {
                it.pantalla[d] = t.pantalla
                it.fondo[d] = t.fondo
            }
        }
        porPaquete(c, leerRed(c, ConnectivityManager.TYPE_MOBILE, inicios[d], hasta), tiempos[d])
            .forEach { (p, b) -> app(p)?.let { it.moviles[d] = b } }
        porPaquete(c, leerRed(c, ConnectivityManager.TYPE_WIFI, inicios[d], hasta), tiempos[d])
            .forEach { (p, b) -> app(p)?.let { it.wifi[d] = b } }
    }
    return apps.values.filterNotNull()
}

/** Si varias apps comparten uid, el consumo se anota a una sola para no contarlo dos veces. */
private fun porPaquete(c: Context, red: Map<Int, Long>, tiempos: Map<String, Tiempos>): Map<String, Long> {
    val salida = HashMap<String, Long>()
    for ((uid, bytes) in red) {
        val paquetes = c.packageManager.getPackagesForUid(uid)?.toList().orEmpty()
        val p = if ("android" in paquetes) "android" else paquetes.maxByOrNull { tiempos[it]?.pantalla ?: 0L }
        if (p != null) salida[p] = (salida[p] ?: 0L) + bytes
    }
    return salida
}

internal fun icono(c: Context, paquete: String): ImageBitmap? = try {
    c.packageManager.getApplicationIcon(paquete).toBitmap(96, 96).asImageBitmap()
} catch (e: Exception) {
    null
}

private fun duracion(ms: Long): String {
    val min = ms / UN_MINUTO
    return when {
        min < 1 -> "menos de 1 min"
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }
}

internal fun abrir(c: Context, intent: Intent, siFalla: String) {
    try {
        c.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(c, siFalla, Toast.LENGTH_LONG).show()
    }
}

private fun corta(ms: Long): String {
    val min = ms / UN_MINUTO
    return if (min < 60) "${min}m" else "${min / 60}h${if (min % 60 > 0) " ${min % 60}" else ""}"
}

@Composable
internal fun PedirAccesoUso(relleno: PaddingValues) {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().padding(relleno).padding(20.dp)) {
        Text("Android pide un permiso aparte para esto. Busca Limpia Fotos en la lista que se abre y actívala.")
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                abrir(c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), "Busca «Acceso a datos de uso» en Ajustes")
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Dar acceso de uso") }
    }
}

@Composable
fun Bateria(volver: () -> Unit) {
    val c = LocalContext.current
    var acceso by remember { mutableStateOf(tieneAcceso(c)) }
    var vuelta by remember { mutableIntStateOf(0) }
    var dia by remember { mutableStateOf<Int?>(null) }
    var medida by remember { mutableStateOf(Medida.Pantalla) }
    var apps by remember { mutableStateOf<List<AppUsada>?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        acceso = tieneAcceso(c)
        vuelta++
    }
    LaunchedEffect(acceso, vuelta) {
        if (acceso) apps = withContext(Dispatchers.IO) {
            try {
                leerApps(c)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    val esRed = medida == Medida.Moviles || medida == Medida.Wifi
    val texto: (Long) -> String = { if (esRed) Formatter.formatShortFileSize(c, it) else duracion(it) }
    val lista = remember(apps, dia, medida) {
        apps?.filter { medida.serie(it).en(dia) >= medida.minimo }?.sortedByDescending { medida.serie(it).en(dia) }
    }
    val porDia = remember(apps, medida) {
        LongArray(DIAS) { d -> apps.orEmpty().sumOf { medida.serie(it)[d] } }
    }
    val nombres = remember(apps) {
        iniciosDeDia().mapIndexed { i, t ->
            if (i == DIAS - 1) "Hoy" else DateUtils.formatDateTime(
                c, t, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY,
            ).trimEnd('.')
        }
    }
    val mayor = lista?.firstOrNull()?.let { medida.serie(it).en(dia) } ?: 1L

    Marco("Batería y datos", volver) { relleno ->
        if (!acceso) {
            PedirAccesoUso(relleno)
            return@Marco
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(relleno),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Medida.entries.forEach { m -> FilterChip(medida == m, { medida = m }, { Text(m.texto) }) }
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.fillMaxWidth().cristal().padding(16.dp)) {
                    Apagado(dia?.let { nombres[it] } ?: "Últimos 7 días")
                    Text(
                        texto(porDia.en(dia)),
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(12.dp))
                    Barras(
                        porDia.mapIndexed { i, v ->
                            Barra(nombres[i], v, if (v == 0L) "" else if (esRed) texto(v).replace(" ", "") else corta(v))
                        },
                        dia, 170.dp, if (esRed) Tonos.apps else Tonos.fotos,
                    ) { dia = if (dia == it) null else it }
                }
                Spacer(Modifier.height(6.dp))
                Apagado(
                    "Toca un día para ver solo ese, o una app para limitarla. Android no deja ver aquí el " +
                        "porcentaje exacto de batería; ese está en Ajustes.",
                )
                TextButton(
                    onClick = { abrir(c, Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "Ábrelo desde Ajustes, en Batería") },
                    contentPadding = PaddingValues(0.dp),
                ) { Text("Ver batería en Ajustes") }
            }
            if (lista == null) item { Text("Leyendo…") }
            if (lista != null && lista.isEmpty()) item { Text("No hay datos para este periodo") }
            items(lista.orEmpty(), key = { it.paquete }) { a ->
                val v = medida.serie(a).en(dia)
                FilaApp(a, texto(v), v.toFloat() / mayor) {
                    abrir(
                        c,
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.paquete, null),
                        ),
                        "No pude abrir los ajustes de la app",
                    )
                }
            }
        }
    }
}

@Composable
private fun FilaApp(a: AppUsada, valor: String, parte: Float, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = tocar).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (a.icono != null) Image(a.icono, contentDescription = null, Modifier.size(40.dp))
        else Spacer(Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    a.nombre, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(valor)
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { parte }, modifier = Modifier.fillMaxWidth())
        }
    }
}
