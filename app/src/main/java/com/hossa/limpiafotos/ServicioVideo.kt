package com.hossa.limpiafotos

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Mantiene viva la app mientras convierte un video, con una notificación de avance. */
class ServicioVideo : Service() {
    private val alcance = MainScope()
    private var mirando = false

    /** Con la pantalla apagada el procesador se duerme aunque haya un servicio a la vista. */
    private val despierto by lazy {
        getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "Iris:video").apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val k = Compresor.de(application)
        val tipo = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        startForeground(NUMERO, aviso(k), tipo)
        if (!mirando) {
            mirando = true
            despierto.acquire(3 * 60 * 60 * 1000L)
            alcance.launch {
                val gestor = getSystemService(NotificationManager::class.java)
                while (k.trabajando) {
                    gestor.notify(NUMERO, aviso(k))
                    delay(1000)
                }
                if (!aLaVista()) k.cierre?.let { gestor.notify(NUMERO + 1, terminado(it)) }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    /** Android corta los trabajos larguísimos; al avisar hay que soltar enseguida. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Compresor.de(application).cancelar()
        stopSelf()
    }

    override fun onDestroy() {
        alcance.cancel()
        if (despierto.isHeld) despierto.release()
        super.onDestroy()
    }

    private fun aLaVista() = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
        .importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun terminado(texto: String): Notification = NotificationCompat.Builder(this, CANAL)
        .setSmallIcon(R.drawable.ic_aviso).setContentTitle(texto).setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()

    private fun aviso(k: Compresor): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL, "Videos en proceso", NotificationManager.IMPORTANCE_LOW),
        )
        val abrir = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_aviso)
            .setContentTitle(k.lote?.let { "${it.haciendo} fotos: ${k.numero} de ${k.cuantos}" } ?: if (k.creando) "Creando video con tus fotos" else if (k.cortando) "Recortando video" else "Comprimiendo video ${k.numero} de ${k.cuantos}")
            .setProgress(100, (k.avance * 100).toInt(), k.avance == 0f)
            .setOngoing(true).setSilent(true).setContentIntent(abrir).build()
    }

    companion object {
        private const val CANAL = "videos"
        private const val NUMERO = 7

        fun empezar(app: Application) {
            try {
                ContextCompat.startForegroundService(app as Context, Intent(app, ServicioVideo::class.java))
            } catch (e: Exception) {
                // Si Android no lo permite, el video sigue igual mientras la app esté abierta.
            }
        }
    }
}
