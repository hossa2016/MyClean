package com.hossa.limpiafotos

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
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
                frescos()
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

    private fun ir(p: Pantalla) {
        d.executeShellCommand("am start -n ${c.packageName}/.MainActivity --activity-single-top --es pantalla ${p.name}")
        Thread.sleep(1800)
    }

    private fun paso(n: String, bloque: () -> Unit) = try {
        bloque()
    } catch (e: Throwable) {
        fallos += "$n: $e"
        foto("fallo_$n")
        Unit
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
        d.swipe(d.displayWidth / 2, d.displayHeight * 8 / 10, d.displayWidth / 2, d.displayHeight * 2 / 10, 20)
        foto("02_inicio_medio")
        d.swipe(d.displayWidth / 2, d.displayHeight * 8 / 10, d.displayWidth / 2, d.displayHeight * 1 / 10, 15)
        foto("03_inicio_fondo")
        for (p in listOf(
            Pantalla.Duplicadas, Pantalla.Videos, Pantalla.Capturas, Pantalla.Borrosas, Pantalla.Deslizar,
            Pantalla.WhatsApp, Pantalla.SinUsar, Pantalla.Archivos, Pantalla.Bateria,
        )) paso(p.name) {
            ir(p)
            Thread.sleep(1500)
            foto("10_${p.name}")
        }
        paso("collage") {
            ir(Pantalla.Collage)
            elegirFotos(3)
            tocar("Armar collage")
            Thread.sleep(2500)
            foto("80_collage")
            tocar("Guardar")
            d.wait(Until.hasObject(By.text("Collage guardado")), 20000)
            foto("81_collage_listo")
            tocar("Listo")
        }
        paso("pdf") {
            ir(Pantalla.Pdf)
            elegirFotos(3)
            tocar("Seguir")
            Thread.sleep(1000)
            tocar("Documento")
            foto("82_pdf")
            tocar("Crear PDF")
            d.wait(Until.hasObject(By.text("PDF creado")), 30000)
            foto("83_pdf_listo")
            tocar("Listo")
        }
        paso("cortar") {
            ir(Pantalla.Cortar)
            for (intento in 1..5) try {
                d.wait(Until.findObject(By.desc("viaje.mp4")), 5000).click()
                break
            } catch (e: StaleObjectException) {
                Thread.sleep(1000)
            }
            Thread.sleep(3500)
            val w = d.displayWidth
            val y = d.findObject(By.textStartsWith("De 0:0")).visibleBounds.top - 100
            d.swipe(w * 6 / 100, y, w * 35 / 100, y, 40)
            Thread.sleep(1500)
            foto("84_cortar")
            tocar("Sacar foto")
            Thread.sleep(2500)
            d.executeShellCommand("cp /sdcard/DCIM/Camera/viaje_foto.jpg /sdcard/Android/data/${c.packageName}/files/capturas/sacada.jpg")
            tocar("Guardar recorte")
            d.wait(Until.hasObject(By.text("Video recortado")), 120000)
            foto("85_cortado")
            tocar("Listo")
        }
        paso("editor") {
            ir(Pantalla.Editar)
            foto("70_elegir")
            for (intento in 1..5) {
                try {
                    d.wait(Until.findObjects(By.descStartsWith("foto")), 5000).first().click()
                    break
                } catch (e: StaleObjectException) {
                    Thread.sleep(1000)
                }
            }
            Thread.sleep(2500)
            foto("71_editor")
            tocar("Mejorar foto")
            d.takeScreenshot(File(dir, "71b_barrido.png"), 0.5f, 90)
            d.takeScreenshot(File(dir, "71c_barrido.png"), 0.5f, 90)
            Thread.sleep(1500)
            foto("72_mejorada")
            tocar("Filtros")
            Thread.sleep(1500)
            tocar("Cálido")
            Thread.sleep(1200)
            foto("73_filtro")
            tocar("Ajustar")
            d.findObject(By.desc("Contraste")).click()
            foto("74_ajustar")
            val w = d.displayWidth
            val h = d.displayHeight
            val pestanas = d.findObject(By.text("Ajustar")).visibleBounds.centerY()
            tocar("Recortar")
            tocar("Cuadrada")
            Thread.sleep(800)
            foto("75_recortar")
            d.swipe(w / 2, h * 35 / 100, w * 60 / 100, h * 35 / 100, 30)
            Thread.sleep(800)
            foto("75b_estirado")
            d.swipe(w * 9 / 10, pestanas, w / 5, pestanas, 25)
            Thread.sleep(800)
            tocar("Manchas")
            d.click(w / 2, h * 2 / 5)
            Thread.sleep(1500)
            tocar("Tapar")
            d.swipe(w * 3 / 10, h * 3 / 10, w * 5 / 10, h * 3 / 10, 30)
            Thread.sleep(1500)
            foto("76_tapado")
            d.swipe(w * 9 / 10, pestanas, w / 5, pestanas, 25)
            Thread.sleep(800)
            tocar("Dibujar")
            d.swipe(w * 3 / 10, h / 2, w * 7 / 10, h / 2, 30)
            Thread.sleep(1200)
            foto("77_dibujo")
            tocar("Texto")
            tocar("Agregar texto")
            Thread.sleep(1200)
            d.findObject(By.clazz("android.widget.EditText")).text = "Vacaciones 2026"
            tocar("Listo")
            Thread.sleep(1500)
            d.swipe(w / 2, h * 40 / 100, w / 2, h * 28 / 100, 30)
            Thread.sleep(1000)
            foto("78_texto")
            tocar("Fondo")
            Thread.sleep(800)
            foto("78b_fondo")
            d.findObject(By.desc("Deshacer")).click()
            Thread.sleep(500); d.findObject(By.desc("Rehacer")).click(); Thread.sleep(500)
            tocar("Guardar")
            d.wait(Until.hasObject(By.text("Foto guardada")), 60000)
            foto("79_guardada")
            tocar("Listo")
        }
        paso("parecidas") {
            ir(Pantalla.Parecidas)
            tocar("Dejar la mejor")
            foto("11_marcadas")
            tocar("Comparar")
            Thread.sleep(1500)
            repeat(2) { tocar("Me quedo con esta") }
            d.findObject(By.text("Cerrar"))?.click()
        }
        paso("mapa") {
            ir(Pantalla.Mapa)
            Thread.sleep(3000)
            foto("20_mapa")
            tocar("DCIM")
            foto("21_mapa_dentro")
            d.pressBack()
        }
        paso("comprimir") {
            ir(Pantalla.Comprimir)
            tocar("720p")
            tocar("viaje")
            tocar("vertical")
            foto("30_marcados")
            // Por posición, como un dedo de verdad.
            frescos()
            anotar("botón comprimir en el árbol: ${d.hasObject(By.textStartsWith("Comprimir 2"))}")
            d.click(d.displayWidth / 2, d.displayHeight * 92 / 100)
            Thread.sleep(2500)
            foto("31_comprimiendo")
            d.wait(Until.hasObject(By.textContains("comprimidos")), 240000)
            foto("32_resultado")
            tocar("Originales a la papelera")
            foto("33_permiso")
            permitir()
        }
        paso("papelera") {
            ir(Pantalla.Papelera)
            foto("40_papelera")
            tocar("Todas")
            tocar("Borrar")
            permitir()
            foto("41_liberado")
            d.click(d.displayWidth / 2, d.displayHeight / 2)
            Thread.sleep(800)
        }
        paso("historial") {
            ir(Pantalla.Historial)
            foto("50_historial")
        }
        paso("privada") {
            d.executeShellCommand("locksettings set-pin 1234")
            ir(Pantalla.Privada)
            foto("90_privada")
            tocar("Abrir")
            Thread.sleep(2500)
            pin()
            tocar("Agregar fotos")
            elegirFotos(2)
            tocar("Esconder")
            Thread.sleep(3000)
            permitir()
            anotar("tras esconder: ${d.wait(Until.hasObject(By.textStartsWith("2 fotos")), 8000)}")
            // Al salir de la app se tiene que cerrar sola.
            anotar("antes de salir, cerrada: ${cerrada()}")
            d.pressHome()
            Thread.sleep(1500)
            anotar("fuera de la app, cerrada: ${cerrada()}")
            ir(Pantalla.Privada)
            anotar("al volver, cerrada: ${cerrada()}; botón Abrir a la vista: ${d.hasObject(By.text("Abrir"))}")
            tocar("Abrir")
            Thread.sleep(2500)
            pin()
            d.wait(Until.findObjects(By.descContains(".jpg")), 5000).first().click()
            Thread.sleep(1500)
            tocar("Marcar")
            tocar("Devolver a la galería")
            anotar("tras devolver: ${d.wait(Until.hasObject(By.textStartsWith("1 foto.")), 8000)}")
            d.pressBack()
            Thread.sleep(800)
            d.executeShellCommand("locksettings clear --old 1234")
        }
        paso("final") {
            ir(Pantalla.Inicio)
            foto("60_inicio_final")
        }
        File(dir, "fallos.txt").writeText(fallos.joinToString("\n").ifEmpty { "ninguno" })
    }

    /** Le pregunta a la app misma, sin depender de lo que se lee en pantalla. */
    private fun cerrada(): Boolean? {
        var r: Boolean? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val a = Stage.entries.flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
                .filterIsInstance<MainActivity>().lastOrNull()
            r = a?.let { ViewModelProvider(it)[Modelo::class.java].escondidas == null }
        }
        frescos()
        return r
    }

    /** UiAutomator guarda copias viejas de la pantalla; esto las bota. */
    private fun frescos() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
    }

    private fun anotar(t: String) = File(dir, "privada.txt").appendText(t + "\n")

    private fun pin() {
        d.executeShellCommand("input text 1234")
        Thread.sleep(500)
        d.executeShellCommand("input keyevent 66")
        Thread.sleep(2500)
    }

    private fun elegirFotos(n: Int) {
        for (intento in 1..5) try {
            val fotos = d.wait(Until.findObjects(By.descContains(".jpg")), 6000)
            val nombres = fotos.map { it.contentDescription }.distinct().take(n)
            nombres.forEach { d.findObject(By.desc(it)).click(); Thread.sleep(500) }
            return
        } catch (e: StaleObjectException) {
            Thread.sleep(1000)
        }
    }

    private fun permitir() {
        d.wait(Until.findObject(By.res("android:id/button1")), 4000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Allow")), 3000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Move")), 1000)?.click()
            ?: d.wait(Until.findObject(By.textStartsWith("Delete")), 1000)?.click()
        Thread.sleep(2000)
    }
}
