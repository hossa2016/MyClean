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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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

private class AppUsada(
    val paquete: String,
    val nombre: String,
    val icono: ImageBitmap?,
    val tiempos: Tiempos,
    val moviles: Long,
    val wifi: Long,
)

private enum class Medida(val texto: String, val minimo: Long, val valor: (AppUsada) -> Long) {
    Pantalla("En pantalla", UN_MINUTO, { it.tiempos.pantalla }),
    Fondo("Segundo plano", UN_MINUTO, { it.tiempos.fondo }),
    Moviles("Datos móviles", CIEN_KB, { it.moviles }),
    Wifi("Wi-Fi", CIEN_KB, { it.wifi }),
}

private const val UN_MINUTO = 60_000L
private const val CIEN_KB = 100_000L

private fun tieneAcceso(c: Context): Boolean {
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
private fun leerRed(c: Context, tipo: Int, desde: Long): Map<Int, Long> {
    val red = c.getSystemService(NetworkStatsManager::class.java)
    val total = HashMap<Int, Long>()
    try {
        val datos = red.querySummary(tipo, null, desde, System.currentTimeMillis()) ?: return total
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

private fun leerSemana(uso: UsageStatsManager): Map<String, Tiempos> {
    val ahora = System.currentTimeMillis()
    return uso.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, ahora - 7 * 24 * 60 * UN_MINUTO, ahora)
        .orEmpty()
        .groupBy { it.packageName }
        .mapValues { (_, dias) ->
            Tiempos(dias.sumOf { it.totalTimeInForeground }, dias.sumOf { it.totalTimeForegroundServiceUsed })
        }
}

private fun leerApps(c: Context, semana: Boolean): List<AppUsada> {
    val uso = c.getSystemService(UsageStatsManager::class.java)
    val pm = c.packageManager
    val tiempos = if (semana) leerSemana(uso) else leerHoy(uso)
    val desde = if (semana) System.currentTimeMillis() - 7 * 24 * 60 * UN_MINUTO else medianoche()
    @Suppress("DEPRECATION")
    val moviles = porPaquete(c, leerRed(c, ConnectivityManager.TYPE_MOBILE, desde), tiempos)
    @Suppress("DEPRECATION")
    val wifi = porPaquete(c, leerRed(c, ConnectivityManager.TYPE_WIFI, desde), tiempos)

    return (tiempos.keys + moviles.keys + wifi.keys).mapNotNull { p ->
        val t = tiempos[p] ?: Tiempos(0, 0)
        val m = moviles[p] ?: 0L
        val w = wifi[p] ?: 0L
        val cuenta = t.pantalla >= UN_MINUTO || t.fondo >= UN_MINUTO || m >= CIEN_KB || w >= CIEN_KB
        if (p == c.packageName || !cuenta) return@mapNotNull null
        try {
            val info = pm.getApplicationInfo(p, 0)
            AppUsada(p, pm.getApplicationLabel(info).toString(), icono(c, p), t, m, w)
        } catch (e: Exception) {
            null // Ya no está instalada.
        }
    }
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

private fun icono(c: Context, paquete: String): ImageBitmap? = try {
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

@Composable
fun Bateria(volver: () -> Unit) {
    val c = LocalContext.current
    var acceso by remember { mutableStateOf(tieneAcceso(c)) }
    var vuelta by remember { mutableIntStateOf(0) }
    var semana by remember { mutableStateOf(false) }
    var medida by remember { mutableStateOf(Medida.Pantalla) }
    var apps by remember { mutableStateOf<List<AppUsada>?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        acceso = tieneAcceso(c)
        vuelta++
    }
    LaunchedEffect(acceso, semana, vuelta) {
        if (acceso) apps = withContext(Dispatchers.IO) {
            try {
                leerApps(c, semana)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    val valor = medida.valor
    val lista = apps?.filter { valor(it) >= medida.minimo }?.sortedByDescending(valor)
    val mayor = lista?.firstOrNull()?.let(valor) ?: 1L

    Marco("Batería y datos", volver) { relleno ->
        LazyColumn(
            Modifier.fillMaxSize().padding(relleno),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Text(
                    "Android no deja que esta app vea el porcentaje exacto de batería. Aquí ves cuánto trabajó cada app, " +
                        "que es una pista de lo que gasta. El porcentaje está en los ajustes del teléfono.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        abrir(
                            c, Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                            "Ábrelo desde Ajustes, en Batería",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Ver batería en Ajustes") }
            }
            if (!acceso) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text("Para ver los tiempos y los datos, busca Limpia Fotos en la lista que se abre y actívala.")
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            abrir(
                                c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                                "Busca «Acceso a datos de uso» en Ajustes",
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Dar acceso de uso") }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!semana, { semana = false }, { Text("Hoy") })
                        FilterChip(semana, { semana = true }, { Text("7 días") })
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Medida.entries.forEach { m ->
                            FilterChip(medida == m, { medida = m }, { Text(m.texto) })
                        }
                    }
                    if (lista != null && medida.minimo == CIEN_KB) {
                        Text(
                            "Total: ${Formatter.formatShortFileSize(c, lista.sumOf(valor))}",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        "Toca una app para limitarla o cerrarla.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (lista == null) item { Text("Leyendo…") }
                if (lista != null && lista.isEmpty()) item { Text("No hay datos para este periodo") }
                items(lista.orEmpty(), key = { it.paquete }) { a ->
                    FilaApp(a, valor(a).toFloat() / mayor) {
                        abrir(
                            c,
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", a.paquete, null),
                            ),
                            "No pude abrir los ajustes de la app",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaApp(a: AppUsada, parte: Float, tocar: () -> Unit) {
    val c = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = tocar).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (a.icono != null) Image(a.icono, contentDescription = null, Modifier.size(40.dp))
        else Spacer(Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(a.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Pantalla ${duracion(a.tiempos.pantalla)} · Segundo plano ${duracion(a.tiempos.fondo)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Datos móviles ${Formatter.formatShortFileSize(c, a.moviles)} · " +
                    "Wi-Fi ${Formatter.formatShortFileSize(c, a.wifi)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { parte }, modifier = Modifier.fillMaxWidth())
        }
    }
}
