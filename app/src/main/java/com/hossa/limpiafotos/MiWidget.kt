package com.hossa.limpiafotos

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.StatFs
import android.text.format.Formatter
import android.widget.RemoteViews

/** Espacio libre en la pantalla de inicio, con acceso a la limpieza y al escáner. */
class MiWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, gestor: AppWidgetManager, ids: IntArray) {
        ids.forEach { gestor.updateAppWidget(it, vista(c)) }
    }

    companion object {
        fun actualizar(c: Context) {
            val gestor = AppWidgetManager.getInstance(c) ?: return
            val ids = gestor.getAppWidgetIds(ComponentName(c, MiWidget::class.java))
            if (ids.isNotEmpty()) gestor.updateAppWidget(ids, vista(c))
        }

        private fun vista(c: Context): RemoteViews {
            val s = StatFs(c.filesDir.path)
            fun ir(codigo: Int, pantalla: Pantalla) = PendingIntent.getActivity(
                c, codigo,
                Intent(c, MainActivity::class.java).putExtra("pantalla", pantalla.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(c.packageName, R.layout.widget).apply {
                setTextViewText(R.id.libre, "${Formatter.formatShortFileSize(c, s.availableBytes)} libres")
                setProgressBar(R.id.barra, 100, ((s.totalBytes - s.availableBytes) * 100 / s.totalBytes.coerceAtLeast(1)).toInt(), false)
                setOnClickPendingIntent(R.id.fondo, ir(10, Pantalla.Inicio))
                setOnClickPendingIntent(R.id.limpiar, ir(11, Pantalla.Guiada))
                setOnClickPendingIntent(R.id.escanear, ir(12, Pantalla.Escaner))
            }
        }
    }
}
