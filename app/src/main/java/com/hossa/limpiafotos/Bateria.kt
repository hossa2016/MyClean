package com.hossa.limpiafotos

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
)

private const val UN_MINUTO = 60_000L

private fun tieneAcceso(c: Context): Boolean {
    val ops = c.getSystemService(AppOpsManager::class.java)
    return ops.unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName,
    ) == AppOpsManager.MODE_ALLOWED
}

private fun leerHoy(uso: UsageStatsManager): Map<String, Tiempos> {
    val ahora = System.currentTimeMillis()
    val desde = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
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
    return (if (semana) leerSemana(uso) else leerHoy(uso))
        .filter { (p, t) -> p != c.packageName && (t.pantalla >= UN_MINUTO || t.fondo >= UN_MINUTO) }
        .mapNotNull { (p, t) ->
            try {
                val info = pm.getApplicationInfo(p, 0)
                AppUsada(p, pm.getApplicationLabel(info).toString(), icono(c, p), t)
            } catch (e: Exception) {
                null // Ya no está instalada.
            }
        }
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

private fun abrir(c: Context, intent: Intent, siFalla: String) {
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
    var porFondo by remember { mutableStateOf(false) }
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

    val valor: (AppUsada) -> Long = { if (porFondo) it.tiempos.fondo else it.tiempos.pantalla }
    val lista = apps?.filter { valor(it) >= UN_MINUTO }?.sortedByDescending(valor)
    val mayor = lista?.firstOrNull()?.let(valor) ?: 1L

    Marco("Apps y batería", volver) { relleno ->
        LazyColumn(
            Modifier.fillMaxSize().padding(relleno),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Text(
                    "Android no deja que esta app vea el porcentaje exacto. Aquí ves cuánto trabajó cada app, " +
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
                ) { Text("Ver porcentaje en Ajustes") }
            }
            if (!acceso) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text("Para ver los tiempos, busca Limpia Fotos en la lista que se abre y actívala.")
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!porFondo, { porFondo = false }, { Text("En pantalla") })
                        FilterChip(porFondo, { porFondo = true }, { Text("Segundo plano") })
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
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { parte }, modifier = Modifier.fillMaxWidth())
        }
    }
}
