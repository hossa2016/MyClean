package com.hossa.limpiafotos

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Recorre la app en un Android virtual y guarda una captura de cada pantalla. */
@RunWith(AndroidJUnit4::class)
class RecorridoTest {
    private val d = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(c.getExternalFilesDir(null), "capturas").apply { mkdirs() }
    private val fallos = mutableListOf<String>()

    private fun foto(n: String) {
        d.waitForIdle()
        Thread.sleep(900)
        d.takeScreenshot(File(dir, "$n.png"), 0.5f, 90)
    }

    private fun tocar(texto: String, espera: Long = 4000): Boolean {
        repeat(3) {
            try {
                val o = d.wait(Until.findObject(By.textStartsWith(texto)), espera)
                if (o != null) {
                    o.click()
                    Thread.sleep(500)
                    return true
                }
            } catch (e: StaleObjectException) {
                Thread.sleep(500)
            }
        }
        fallos += "no encontré «$texto»"
        return false
    }

    /** Desde el inicio: baja poco a poco hasta ver la opción completa y la toca. */
    private fun ir(texto: String) {
        subir()
        repeat(12) {
            val o = d.findObjects(By.text(texto)).lastOrNull()
            if (o != null && o.visibleBounds.bottom < d.displayHeight * 0.88) {
                o.click()
                Thread.sleep(700)
                return
            }
            d.swipe(d.displayWidth / 2, d.displayHeight * 7 / 10, d.displayWidth / 2, d.displayHeight * 5 / 10, 30)
            Thread.sleep(700)
        }
        fallos += "no llegué a «$texto»"
    }

    private fun paso(n: String, bloque: () -> Unit) = try {
        bloque()
    } catch (e: Throwable) {
        fallos += "$n: $e"
        foto("fallo_$n")
        Unit
    }

    private fun inicio() {
        repeat(8) {
            Thread.sleep(700)
            if (d.hasObject(By.desc("Volver")) || d.hasObject(By.text("Cerrar"))) d.pressBack()
            else if (listOf("Limpia Fotos", "Copias exactas", "Comprimir videos", "Historial").any { d.hasObject(By.text(it)) }) return
        }
        foto("fallo_inicio_${fallos.size}")
        fallos += "no volví al inicio"
    }

    private fun bajar() {
        repeat(3) { d.swipe(d.displayWidth / 2, d.displayHeight * 3 / 4, d.displayWidth / 2, d.displayHeight / 5, 12) }
        Thread.sleep(600)
    }

    private fun subir() {
        repeat(3) { d.swipe(d.displayWidth / 2, d.displayHeight / 4, d.displayWidth / 2, d.displayHeight * 4 / 5, 12) }
        Thread.sleep(600)
    }

    @Test
    fun recorrer() {
        c.startActivity(
            c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        d.wait(Until.hasObject(By.text("Limpia Fotos")), 15000)
        d.wait(Until.gone(By.textContains("Comparando")), 120000)
        Thread.sleep(3000)
        foto("01_inicio")
        bajar()
        foto("02_inicio_abajo")
        subir()

        for ((i, t) in listOf("Copias exactas", "Parecidas", "Videos", "Capturas").withIndex()) paso(t) {
            ir(t)
            foto("1${i}_$t".replace(' ', '_'))
            if (t == "Parecidas") {
                tocar("Comparar")
                Thread.sleep(1500)
                foto("11b_comparar")
                tocar("Me quedo con esta")
                Thread.sleep(800)
                d.findObject(By.text("Cerrar"))?.click()
            }
            inicio()
        }
        for (t in listOf("Borrosas", "Deslizar")) paso(t) {
            ir(t)
            foto("15_$t")
            inicio()
        }
        for ((i, t) in listOf(
            "WhatsApp", "Apps sin usar", "Archivos pesados", "Mapa de espacio", "Batería y datos",
        ).withIndex()) paso(t) {
            ir(t)
            Thread.sleep(3500)
            foto("2${i}_$t".replace(' ', '_'))
            if (t == "Mapa de espacio") {
                tocar("DCIM")
                foto("23b_mapa_dentro")
                d.pressBack()
            }
            inicio()
        }
        paso("comprimir") {
            ir("Comprimir videos")
            foto("30_comprimir")
            tocar("720p")
            Thread.sleep(500)
            tocar("viaje")
            tocar("vertical")
            foto("31_marcados")
            tocar("Comprimir 2")
            Thread.sleep(3000)
            foto("32_comprimiendo")
            d.wait(Until.hasObject(By.textContains("comprimidos")), 240000)
            foto("33_resultado")
            tocar("Originales a la papelera")
            foto("34_permiso")
            permitir()
            inicio()
        }
        paso("papelera") {
            ir("Papelera")
            foto("40_papelera")
            tocar("Todas")
            tocar("Borrar")
            permitir()
            Thread.sleep(700)
            foto("41_celebrando")
            Thread.sleep(2000)
            foto("42_liberado")
            d.click(d.displayWidth / 2, d.displayHeight / 2)
            inicio()
        }
        paso("historial") {
            ir("Historial")
            foto("50_historial")
            inicio()
        }
        paso("recordatorio") {
            ir("Recordatorio semanal")
            foto("51_recordatorio")
            Recordatorio.avisar(c, 1_500_000_000)
            d.openNotification()
            foto("52_aviso")
        }
        File(dir, "fallos.txt").writeText(fallos.joinToString("\n").ifEmpty { "ninguno" })
    }

    private fun permitir() {
        d.wait(Until.findObject(By.res("android:id/button1")), 4000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Allow")), 3000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Move")), 1000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Delete")), 1000)?.click()
        Thread.sleep(2000)
    }
}
