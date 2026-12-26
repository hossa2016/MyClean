package com.hossa.limpiafotos

import java.io.File
import android.provider.MediaStore
import android.os.Environment
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Avisa una vez por semana, solo si hay bastante para limpiar. */
class Recordatorio(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val bytes = try {
            withContext(Dispatchers.IO) {
                val r = c.contentResolver
                val hace30 = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
                Biblioteca.leer(r, papelera = true).sumOf { it.peso } +
                    Biblioteca.leer(r).filter { it.esCaptura && it.momento < hace30 }.sumOf { it.peso } +
                    copias(c) +
                    if (!Environment.isExternalStorageManager()) 0L
                    // De paso se va lo que ya cumplió 30 días, aunque nadie abra la app.
                    else PapeleraArchivos(raices(c)).vigentes(System.currentTimeMillis()).sumOf { it.peso }
            }
        } catch (e: Exception) {
            return Result.success() // Sin permiso de fotos no hay nada que avisar.
        }
        if (bytes >= MINIMO) avisar(c, bytes)
        return Result.success()
    }

    /** Copias del último análisis que hoy siguen en la galería y sin cambios. */
    private fun copias(c: Context): Long = try {
        val hay = Biblioteca.leer(c.contentResolver).associateBy { it.id }
        val r = AnalisisGuardado.leer(File(c.filesDir, "analisis.txt").readText(), MediaStore.getVersion(c))
        r?.exactas.orEmpty().sumOf { g -> g.mapNotNull { id -> hay[id]?.takeIf { it.firma == r!!.todas[id] } }.drop(1).sumOf { it.peso } }
    } catch (e: Exception) {
        0L
    }

    companion object {
        private const val MINIMO = 300_000_000L
        private const val NOMBRE = "recordatorio"

        fun activar(c: Context, si: Boolean) {
            val w = WorkManager.getInstance(c)
            if (si) {
                w.enqueueUniquePeriodicWork(
                    NOMBRE,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<Recordatorio>(7, TimeUnit.DAYS)
                        .setInitialDelay(7, TimeUnit.DAYS).build(),
                )
            } else {
                w.cancelUniqueWork(NOMBRE)
            }
        }

        fun avisar(c: Context, bytes: Long) {
            val gestor = c.getSystemService(NotificationManager::class.java)
            gestor.createNotificationChannel(
                NotificationChannel(NOMBRE, "Recordatorio semanal", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val abrir = PendingIntent.getActivity(
                c, 20,
                Intent(c, MainActivity::class.java).putExtra("pantalla", Pantalla.Guiada.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            gestor.notify(
                1,
                NotificationCompat.Builder(c, NOMBRE)
                    .setSmallIcon(R.drawable.ic_aviso)
                    .setContentTitle("Puedes liberar ${Formatter.formatShortFileSize(c, bytes)}")
                    .setContentText("Entre copias, capturas viejas y la papelera")
                    .setContentIntent(abrir)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
