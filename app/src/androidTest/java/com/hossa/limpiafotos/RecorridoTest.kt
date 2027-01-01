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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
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
        d.wait(Until.hasObject(By.text("Iris")), 15000)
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
        paso("codigos") {
            val texto = "https://www.menu-elcorral.com/carta?mesa=4"
            val m = MultiFormatWriter().encode(texto, BarcodeFormat.QR_CODE, 420, 420)
            for ((nombre, claro, oscuro) in listOf(Triple("normal", Color.WHITE, Color.BLACK), Triple("al revés", Color.BLACK, Color.WHITE))) {
                // Torcido y con fondo, como en una mesa.
                val b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
                b.eraseColor(claro)
                val qr = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888)
                for (y in 0 until 420) for (x in 0 until 420) qr.setPixel(x, y, if (m[x, y]) oscuro else claro)
                Canvas(b).apply { rotate(17f, 450f, 450f); drawBitmap(qr, 240f, 240f, null) }
                exigir("QR $nombre", leerCodigo(b) == texto)
            }
            val hoja = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
            hoja.eraseColor(Color.rgb(70, 55, 45))
            Canvas(hoja).drawPath(
                Path().apply { moveTo(180f, 150f); lineTo(760f, 210f); lineTo(700f, 1050f); lineTo(120f, 960f); close() },
                Paint().apply { color = Color.rgb(235, 232, 225) },
            )
            val q = buscarHoja(hoja)
            val recta = q?.let { enderezar(hoja, it) }
            anotar("hoja: ${q?.map { "%.2f,%.2f".format(it.x, it.y) }} -> ${recta?.width}x${recta?.height}, centro claro ${recta != null && Color.red(recta.getPixel(recta.width / 2, recta.height / 2)) > 200}")
            c.getSharedPreferences("limpia", 0).edit().putString("codigos", "https://bancolombia.com@malo.com/x\u0001$texto").commit()
            ir(Pantalla.Escaner)
            Thread.sleep(4000)
            foto("60_escaner")
            d.wait(Until.findObject(By.desc("Últimos códigos")), 6000).click()
            Thread.sleep(800)
            tocar("menu-elcorral")
            foto("61_menu")
            tocar("Leer otro")
            Thread.sleep(1000)
            frescos()
            d.wait(Until.findObject(By.desc("Últimos códigos")), 6000).click()
            Thread.sleep(800)
            tocar("malo.com")
            foto("62_falso")
            tocar("Leer otro")
            Thread.sleep(1000)
            frescos()
            tocar("Documento")
            frescos()
            d.wait(Until.findObject(By.desc("Tomar foto")), 6000).click()
            d.wait(Until.hasObject(By.text("Usar página")), 20000)
            Thread.sleep(1500)
            foto("63_esquinas")
            tocar("Usar página")
            Thread.sleep(3000)
            frescos()
            tocar("Listo ·")
            Thread.sleep(1000)
            foto("64_documento")
            tocar("Crear PDF")
            exigir("escaneo a PDF", d.wait(Until.hasObject(By.text("PDF creado")), 30000))
            tocar("Listo")
        }
        paso("copia privada") {
            val r = c.contentResolver
            val cofre = Cofre(c)
            val todos = Biblioteca.leer(r)
            val dos = listOf(todos.first { it.nombre == "gps.jpg" }, todos.first { it.nombre == "viaje.mp4" })
            dos.forEach { cofre.meter(it) }
            anotar("copiadas: ${cofre.exportar("mi clave larga") { }}")
            cofre.lista().forEach { cofre.borrar(it.clave) }
            val uri = r.query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf("_id"), "_display_name like '%.lfcopia'", null, null,
            )!!.use { it.moveToFirst(); android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, it.getLong(0)) }
            exigir("contraseña mala rechazada", try { cofre.importar(uri, "otra") { }; false } catch (e: IllegalStateException) { true })
            exigir("recuperadas 2 y luego ninguna", cofre.importar(uri, "mi clave larga") { } == Pair(2, 0) && cofre.importar(uri, "mi clave larga") { } == Pair(0, 2))
            val v = cofre.lista().first { it.esVideo }
            val l = cofre.lector(v)
            val mr = android.media.MediaMetadataRetriever()
            mr.setDataSource(object : android.media.MediaDataSource() {
                override fun readAt(p: Long, b: ByteArray, o: Int, n: Int) = if (n == 0) 0 else l.leer(p, b, o, n)
                override fun getSize() = l.largo
                override fun close() = Unit
            })
            anotar("video privado se lee: ${mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)} ms, ubicación ${mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_LOCATION)}")
            val fuera = File(c.getExternalFilesDir(null), "x").apply { mkdirs() }
            cofre.lista().forEach { e -> r.delete(dos.first { it.nombre == e.nombre }.uri, null, null); cofre.sacar(e) }
            fuera.delete()
            anotar("quedan en la carpeta: ${cofre.lista().size}")
            val gps = Biblioteca.leer(r).first { it.nombre.startsWith("gps") }
            val lugar = FloatArray(2)
            r.openInputStream(conUbicacion(c, gps.uri))!!.use { android.media.ExifInterface(it).getLatLong(lugar) }
            exigir("ubicación tras esconder y devolver ${lugar.toList()}", kotlin.math.abs(lugar[0] - 4.6097f) < .001f)
        }
        paso("archivos") {
            val f = File("/sdcard/Download/viejo.zip")
            ir(Pantalla.Archivos)
            Thread.sleep(2500)
            tocar("viejo.zip")
            tocar("A la papelera")
            Thread.sleep(1500)
            exigir("zip fuera de su carpeta", !f.exists())
            ir(Pantalla.Papelera)
            tocar("Archivos ·")
            foto("65_papelera_archivos")
            tocar("Marcar todo")
            tocar("Restaurar")
            Thread.sleep(1500)
            exigir("zip de vuelta", f.length() == 12_000_000L)
        }
        paso("desmarcar") {
            ir(Pantalla.Duplicadas)
            val antes = marcadas(Pantalla.Duplicadas)
            tocar("Ninguna")
            Thread.sleep(500)
            enModelo { it.analizar() }
            Thread.sleep(6000)
            exigir("copias marcadas ${antes?.size}; tras quitar la marca y analizar otra vez, ninguna", marcadas(Pantalla.Duplicadas)?.isEmpty())
            val primera = enModelo { m -> m.duplicadas.first()[1].also { m.alternar(Pantalla.Duplicadas, it) } }
            exigir("vuelve a marcarse a mano", primera!!.id in marcadas(Pantalla.Duplicadas)!!)
frescos()
            tocar("Ninguna")
            tocar("Todas")
            exigir("«Todas» marca las que sobran", marcadas(Pantalla.Duplicadas)?.size == antes?.size)
            // Otra app cambia por dentro una de las copias: deja de ser copia y no se puede ir.
            val b = enModelo { m -> m.duplicadas.last()[1] }!!
            val f = File("/sdcard/${b.carpeta}${b.nombre}")
            f.appendBytes(ByteArray(500) { 1 })
            f.setLastModified(System.currentTimeMillis())
            android.media.MediaScannerConnection.scanFile(c, arrayOf(f.path), null, null)
            Thread.sleep(3000)
            enModelo { it.recargar() }
            Thread.sleep(7000)
            exigir("la copia que cambió ya no está marcada", b.id !in marcadas(Pantalla.Duplicadas)!!)
            exigir("y salió de su grupo", enModelo { m -> m.duplicadas.flatten().none { it.id == b.id } })
        }
        paso("guiada") {
            ir(Pantalla.Guiada)
            Thread.sleep(2500)
            foto("69_guia_whatsapp")
            tocar("Saltar")
            Thread.sleep(800)
            foto("66_guia_copias")
            tocar("A la papelera")
            permitir()
            foto("67_guia_hecho")
            tocar("Seguir")
            Thread.sleep(800)
            foto("68_guia_capturas")
            exigir("la guía marca las capturas viejas", marcadas(Pantalla.Capturas)?.isNotEmpty())
            d.pressBack()
            Thread.sleep(800)
            exigir("volver con el gesto quita esas marcas", marcadas(Pantalla.Capturas)?.isEmpty())
            exigir("y la guía queda en el principio", enModelo { it.pasoGuia } == 0)
            ir(Pantalla.Guiada)
            for (i in 1..8) {
                Thread.sleep(1200)
                frescos()
                if (d.hasObject(By.text("Vaciar la papelera"))) foto("69b_guia_papelera")
                if (d.hasObject(By.text("Todo revisado"))) break
                (d.findObject(By.text("Saltar")) ?: d.findObject(By.text("Seguir")))?.click()
            }
            foto("69c_guia_fin")
            ir(Pantalla.Recuerdos)
            foto("69d_recuerdos")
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
            Thread.sleep(3000)
            tocar("Documento")
            frescos()
            d.findObject(By.desc("Bajar página 1"))?.click()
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
            Thread.sleep(2000)
            ir(Pantalla.Capturas)
            exigir("avisa que hay cambios sin guardar", d.wait(Until.hasObject(By.text("Tienes algo sin guardar")), 5000))
            foto("98_sin_guardar")
            tocar("Quedarme aquí")
            exigir("y el editor sigue abierto", enModelo { it.editando != null })
            d.takeScreenshot(File(dir, "71b_barrido.png"), 0.5f, 90)
            d.takeScreenshot(File(dir, "71c_barrido.png"), 0.5f, 90)
            Thread.sleep(1500)
            foto("72_mejorada")
            herramienta("Filtros")
            Thread.sleep(1500)
            tocar("Cálido")
            Thread.sleep(1200)
            foto("73_filtro")
            herramienta("Ajustar")
            d.findObject(By.desc("Contraste")).click()
            foto("74_ajustar")
            val w = d.displayWidth
            val h = d.displayHeight
            herramienta("Recortar")
            tocar("Cuadrada")
            Thread.sleep(800)
            foto("75_recortar")
            d.swipe(w / 2, h * 35 / 100, w * 60 / 100, h * 35 / 100, 30)
            Thread.sleep(800)
            foto("75b_estirado")
            herramienta("Manchas")
            d.click(w / 2, h * 2 / 5)
            Thread.sleep(1500)
            herramienta("Tapar")
            Thread.sleep(600)
            d.swipe(w * 3 / 10, h * 3 / 10, w * 5 / 10, h * 3 / 10, 30)
            Thread.sleep(1500)
            foto("76_tapado")
            herramienta("Dibujar")
            d.swipe(w * 3 / 10, h / 2, w * 7 / 10, h / 2, 30)
            Thread.sleep(1200)
            foto("77_dibujo")
            herramienta("Texto")
            tocar("Agregar texto")
            Thread.sleep(1200)
            d.findObject(By.clazz("android.widget.EditText")).text = "Vacaciones 2026"
            tocar("Listo")
            Thread.sleep(1500)
            d.swipe(w / 2, h * 40 / 100, w / 2, h * 28 / 100, 30)
            Thread.sleep(1000)
            foto("78_texto")
            tocar("Caja")
            Thread.sleep(800)
            foto("78b_fondo")
            d.findObject(By.desc("Deshacer")).click()
            Thread.sleep(500); d.findObject(By.desc("Rehacer")).click(); Thread.sleep(500)
            tocar("Guardar")
            d.wait(Until.hasObject(By.text("Foto guardada")), 60000)
            foto("79_guardada")
            tocar("Listo")
        }
        paso("motor nuevo") {
            val b = android.graphics.BitmapFactory.decodeStream(
                InstrumentationRegistry.getInstrumentation().context.assets.open("retrato.jpg"),
            )
            fun guardar(n: String, x: Bitmap) = File(dir, "$n.png").outputStream().use { x.compress(Bitmap.CompressFormat.PNG, 90, it) }
            val derechas = Caras.buscar(b, 0)
            exigir("encuentra una cara", derechas.size == 1)
            // La misma foto acostada y corregida con un giro debe dar los mismos contornos.
            val acostada = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(-90f) }, true)
            val g = Caras.buscar(acostada, 1)
            val a0 = derechas.firstOrNull()?.ovalo
            exigir(
                "y también en una foto acostada",
                g.size == 1 && a0 != null && kotlin.math.abs(g[0].ovalo[1] - (1 - a0[0])) < .03f && kotlin.math.abs(g[0].ovalo[0] - a0[1]) < .03f,
            )
            val m = Caras.persona(b, 0)
            exigir("separa a la persona", m.en(.43f, .22f) > .9f && m.en(.95f, .05f) < .1f && m.en(.55f, .06f) < .2f)
            kotlinx.coroutines.runBlocking {
                val e = Edicion(caras = derechas, retrato = Retrato(.7f, .7f, .3f, .6f, .7f, .4f))
                val t0 = System.nanoTime()
                guardar("M1_retrato", Taller(b).aplicar(e))
                for (modo in ModoFondo.entries.drop(1)) guardar(
                    "M2_${modo.name}",
                    Taller(b).aplicar(
                        e.copy(fondo = Fondo(modo, .6f, 0xFF3ECF8E.toInt(), FotoFondo { Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) } }, m)),
                    ),
                )
                // La misma edición en la vista previa y en la copia grande.
                val marca = listOf(Trazo((0..20).map { androidx.compose.ui.geometry.Offset(.80f, .03f + it * .025f) }, .24f, 0))
                val chico = Taller(Bitmap.createScaledBitmap(b, 1100, 1100, true))
                val z = chico.borrar(Edicion(), marca)
                exigir("sabe borrar un objeto", z != null)
                val todo = e.copy(
                    arreglos = listOfNotNull(z), fondo = Fondo(ModoFondo.Desenfocar, .5f, mascara = m), filtro = Filtro.Dorado,
                    efectos = Efectos(claridad = .3f, grano = .2f, enfoque = .5f, neblina = .2f, ruido = .3f, prisma = .2f, fuga = .3f),
                    colores = Colores(viveza = listOf(0f, .5f, 0f, 0f, 0f, 0f, 0f, 0f)),
                )
                guardar("M3_borrado", chico.aplicar(Edicion(arreglos = listOfNotNull(z))))
                val previa = chico.aplicar(todo)
                val final = Taller(Bitmap.createScaledBitmap(b, 2600, 2600, true), recordar = false).aplicar(todo)
                guardar("M4_todo", previa)
                val f = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(final, 110, 110, true), 110, 110, true)
                val p = Bitmap.createScaledBitmap(previa, 110, 110, true)
                var dif = 0L
                for (y in 0 until 110) for (x in 0 until 110) dif += kotlin.math.abs(Color.green(f.getPixel(x, y)) - Color.green(p.getPixel(x, y)))
                anotar("motor nuevo: ${(System.nanoTime() - t0) / 1_000_000} ms; la copia difiere de la vista ${"%.1f".format(dif / 12100.0)} de 255")
                exigir("la copia se ve como la vista previa", dif / 12100.0 < 9)
            }
        }
        paso("editor nuevo") {
            val b = android.graphics.BitmapFactory.decodeStream(
                InstrumentationRegistry.getInstrumentation().context.assets.open("retrato.jpg"),
            )
            val uri = Taller.escribir(c, "retrato_prueba", "DCIM/Camera/", System.currentTimeMillis(), b, null)
            ir(Pantalla.Inicio)
            enModelo { it.editando = recienCreado(uri, "retrato_prueba.jpg", false) }
            d.wait(Until.hasObject(By.text("Mejorar foto")), 10000)
            val w = d.displayWidth
            val h = d.displayHeight
            herramienta("Borrar")
            Thread.sleep(600)
            foto("E1_borrar")
            d.swipe(w * 80 / 100, h * 26 / 100, w * 80 / 100, h * 40 / 100, 30)
            d.swipe(w * 76 / 100, h * 40 / 100, w * 76 / 100, h * 28 / 100, 30)
            foto("E2_pintado")
            tocar("Quitar de la foto")
            d.wait(Until.gone(By.text("Borrando…")), 60000)
            foto("E3_borrado")
            herramienta("Retrato")
            d.wait(Until.hasObject(By.desc("Piel suave")), 30000)
            Thread.sleep(600)
            subir("Piel suave")
            boton("Dientes")
            subir("Dientes")
            foto("E4_retrato")
            herramienta("Fondo")
            tocar("Desenfocar")
            d.wait(Until.gone(By.textStartsWith("Buscando a la")), 60000)
            Thread.sleep(1500)
            foto("E5_fondo")
            tocar("Conservar")
            d.swipe(w * 80 / 100, h * 48 / 100, w * 86 / 100, h * 54 / 100, 30)
            Thread.sleep(1500)
            foto("E6_contorno")
            tocar("Conservar")
            herramienta("Efectos")
            boton("Enfoque")
            subir("Enfoque")
            d.swipe(w / 2, h * 45 / 100, w * 45 / 100, h * 30 / 100, 30)
            foto("E7_enfoque")
            herramienta("Colores")
            boton("Naranja")
            subir("Naranja")
            foto("E8_colores")
            herramienta("Filtros")
            tocar("Guardar como estilo")
            Thread.sleep(1500)
            foto("E9_estilo")
            exigir("guarda el estilo", EstiloMio.guardados(c).size == 1)
            tocar("Eliminar")
            exigir("y lo elimina", EstiloMio.guardados(c).isEmpty())
            herramienta("Fondo")
            val lista = run { frescos(); d.wait(Until.findObject(By.text("Grises")), 5000).visibleBounds }
            d.swipe(w * 9 / 10, lista.centerY(), w / 6, lista.centerY(), 25)
            tocar("Quitar")
            Thread.sleep(1500)
            foto("E10_sin_fondo")
            tocar("Guardar")
            d.wait(Until.hasObject(By.text("Foto guardada")), 60000)
            foto("E11_guardada")
            tocar("Listo")
            exigir("sin fondo queda en PNG", d.executeShellCommand("ls /sdcard/Pictures/Iris/").contains("retrato_prueba_editada.png"))
            d.executeShellCommand("cp /sdcard/Pictures/Iris/retrato_prueba_editada.png ${dir.path}/E12_archivo.png")
        }
        enModelo {
            // Si algo falló a medias, lo que sigue no debe encontrarse con el editor abierto.
            SinGuardar.que = null
            it.editando = null
        }
        paso("parecidas") {
            ir(Pantalla.Parecidas)
            tocar("Dejar la mejor")
            foto("11_marcadas")
            anotar("marcadas en Parecidas: ${marcadas(Pantalla.Parecidas)}")
            tocar("Comparar")
            Thread.sleep(1500)
            repeat(6) {
                frescos()
                d.findObject(By.text("Dejar las dos"))?.click()
                Thread.sleep(700)
            }
            exigir("tras «Dejar las dos» no queda ninguna marcada", marcadas(Pantalla.Parecidas)?.isEmpty())
        }
        paso("mapa") {
            ir(Pantalla.Mapa)
            Thread.sleep(3000)
            foto("20_mapa")
            tocar("Cámara y fotos")
            foto("21_mapa_dentro")
            d.pressBack()
        }
        paso("comprimir") {
            ir(Pantalla.Comprimir)
            tocar("Ahorra más")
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
            Biblioteca.leer(c.contentResolver).filter { it.nombre.endsWith("720p.mp4") }.forEach { v ->
                val m = android.media.MediaMetadataRetriever().apply { setDataSource(c, conUbicacion(c, v.uri)) }
                anotar("ubicación en ${v.nombre}: ${m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_LOCATION)}")
            }
            tocar("Quitar los")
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
        paso("ver grande") {
            ir(Pantalla.Capturas)
            frescos()
            d.wait(Until.findObjects(By.descContains(".png")), 5000).first().longClick()
            Thread.sleep(1500)
            foto("91_vista")
            val w = d.displayWidth
            d.swipe(w * 8 / 10, d.displayHeight / 2, w * 2 / 10, d.displayHeight / 2, 15)
            Thread.sleep(1200)
            enModelo { it.desmarcarTodas(Pantalla.Capturas) }
            tocar("Marcar")
            foto("92_vista_siguiente")
            anotar("marcada desde la vista grande: ${marcadas(Pantalla.Capturas)}")
            d.pressBack()
        }
        paso("varias") {
            ir(Pantalla.Capturas)
            enModelo { m -> m.marcarTodas(Pantalla.Capturas, m.medios.filter { it.esCaptura }.take(3)) }
            frescos()
            d.wait(Until.findObject(By.desc("Más opciones")), 5000).click()
            Thread.sleep(700)
            foto("100_mas")
            tocar("Convertir en PDF")
            exigir("varias a PDF", d.wait(Until.hasObject(By.text("Tu documento")), 15000))
            Thread.sleep(1200)
            foto("101_varias_pdf")
            d.pressBack()
            Thread.sleep(800)
            ir(Pantalla.Deslizar)
            val todas = enModelo { it.porRevisar() }!!
            enModelo { it.elegirGrupo("capturas") }
            Thread.sleep(1200)
            foto("102_grupo")
            exigir("el grupo reduce lo que hay por revisar", enModelo { m -> m.porRevisar(m.enOrden()) }!! in 1 until todas)
            anotar("grupos: ${enModelo { it.grupos().map { g -> g.second } }}")
            enModelo { it.elegirGrupo("todas") }
            ir(Pantalla.Capturas)
            frescos()
            d.wait(Until.findObjects(By.descContains(".png")), 5000).first().longClick()
            Thread.sleep(1200)
            tocar("Esconder")
            foto("103_esconder")
            exigir("explica antes de esconder", d.hasObject(By.text("¿Esconderla?")))
            tocar("Cancelar")
            d.pressBack()
        }
        paso("repetidos") {
            ir(Pantalla.Repetidos)
            Thread.sleep(3000)
            foto("93_repetidos")
            val quedan = { File("/sdcard/Download").walk().filter { it.isFile && it.name.startsWith("factura") }.map { it.name }.sorted().toList() }
            anotar("facturas antes: ${quedan()}")
            tocar("Marcar todo")
            tocar("A la papelera")
            Thread.sleep(2000)
            anotar("facturas después: ${quedan()}")
            exigir("queda la del nombre original", quedan() == listOf("factura.pdf"))
            ir(Pantalla.WhatsApp)
            Thread.sleep(2000)
            tocar("Enviados")
            foto("94_enviados")
        }
        paso("ubicación") {
            val r = c.contentResolver
            for (m in Biblioteca.leer(r).filter { it.nombre.startsWith("gps") || it.nombre.startsWith("viaje") }) {
                val antes = SinUbicacion.tiene(c, m)
                val f = SinUbicacion.copia(c, m)
                val copia = m.copy(uri = android.net.Uri.fromFile(f))
                exigir("sin ubicación ${m.nombre}: antes $antes, pesa ${f.length()} de ${m.peso}", SinUbicacion.tiene(c, copia) == false)
            }
            // Foto en movimiento: por fuera limpia, pero con un video pegado que dice el lugar.
            val g = Biblioteca.leer(r).first { it.nombre.startsWith("gps") }
            val v = Biblioteca.leer(r).first { it.nombre.startsWith("viaje") && SinUbicacion.tiene(c, it) == true }
            val pegada = File(c.cacheDir, "pegada.jpg")
            pegada.outputStream().use { s ->
                SinUbicacion.copia(c, g).inputStream().use { it.copyTo(s) }
                r.openInputStream(conUbicacion(c, v.uri))!!.use { it.copyTo(s) }
            }
            val mp = recienCreado(android.net.Uri.fromFile(pegada), "movimiento.jpg", false)
            exigir("nota la ubicación del video pegado", SinUbicacion.tiene(c, mp) == true)
            val lista = SinUbicacion.copia(c, mp)
            exigir("y la quita", SinUbicacion.tiene(c, mp.copy(uri = android.net.Uri.fromFile(lista))) == false)
            pegada.delete()
        }
        paso("recibir") {
            val m = Biblioteca.leer(c.contentResolver).first { it.nombre.startsWith("foto") }
            val dir = File(c.cacheDir, "compartir/prueba").apply { mkdirs() }
            val f = File(dir, "de otra app.jpg")
            c.contentResolver.openInputStream(m.uri)!!.use { e -> f.outputStream().use { e.copyTo(it) } }
            // Lo propio de la app no se acepta como si viniera de otra.
            val propia = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.compartir", f)
            exigir("rechaza rutas y archivos propios", Recibidos.abrir(c, listOf(propia, android.net.Uri.fromFile(f)), emptyList()).isEmpty())
            exigir("reconoce la de la galería una sola vez", Recibidos.abrir(c, listOf(m.uri, m.uri), listOf(m)).map { it.id } == listOf(m.id))
            exigir("abre una que no conoce", Recibidos.abrir(c, listOf(m.uri), emptyList()).single().let { it.id < 0 && it.peso == f.length() })
            d.executeShellCommand("am start -a android.intent.action.SEND -t image/jpeg -n ${c.packageName}/.MainActivity --eu android.intent.extra.STREAM ${m.uri} --grant-read-uri-permission")
            Thread.sleep(3500)
            foto("95_recibido")
            tocar("Convertir en PDF")
            Thread.sleep(3000)
            foto("96_recibido_pdf")
            tocar("Crear PDF")
            exigir("PDF de lo compartido", d.wait(Until.hasObject(By.text("PDF creado")), 30000))
            tocar("Listo")
            Thread.sleep(800)
            anotar("vuelve a lo compartido: ${enModelo { it.pantalla }}")
        }
        paso("secciones") {
            ir(Pantalla.Inicio)
            tocar("Crear")
            foto("50_crear")
            tocar("Teléfono")
            foto("51_telefono")
            d.swipe(d.displayWidth / 2, d.displayHeight * 7 / 10, d.displayWidth / 2, d.displayHeight * 2 / 10, 20)
            foto("52_telefono_fondo")
            tocar("Limpiar")
            exigir("no está comparando otra vez", enModelo { it.avance == null })
        }
        paso("sin preguntas") {
            d.executeShellCommand("appops set ${c.packageName} MANAGE_MEDIA allow")
            ir(Pantalla.Capturas)
            val antes = Biblioteca.leer(c.contentResolver).count { it.esCaptura }
            enModelo { it.marcarTodas(Pantalla.Capturas, it.medios.filter { m -> m.esCaptura }.take(2)) }
            tocar("A la papelera")
            Thread.sleep(3000)
            anotar("capturas: $antes; sin que Android pregunte: ${Biblioteca.leer(c.contentResolver).count { it.esCaptura }}")
            ir(Pantalla.Papelera)
            tocar("Todas")
            tocar("Borrar")
            Thread.sleep(800)
            foto("97_pregunta_propia")
            anotar("pregunta la app antes de borrar: ${d.hasObject(By.text("¿Borrar para siempre?"))}")
            if (!d.hasObject(By.text("¿Borrar para siempre?"))) fallos += "borró para siempre sin preguntar"
            tocar("Cancelar")
            exigir("al cancelar siguen en la papelera", Biblioteca.leer(c.contentResolver, papelera = true).size == 2)
            enModelo { it.desmarcarTodas(Pantalla.Papelera) }
            Thread.sleep(700)
            foto("99_papelera_vaciar")
            tocar("Vaciar todo")
            tocar("Borrar todo")
            Thread.sleep(4000)
            foto("99b_vaciada")
            exigir("la papelera quedó vacía, fotos y archivos", enModelo { it.papelera.isEmpty() && it.archivosTirados.isEmpty() })
            d.click(d.displayWidth / 2, d.displayHeight / 2)
            Thread.sleep(800)
            d.executeShellCommand("appops set ${c.packageName} MANAGE_MEDIA default")
        }
        paso("privada") {
            d.executeShellCommand("locksettings set-pin 1234")
            ir(Pantalla.Privada)
            foto("90_privada")
            tocar("Abrir")
            Thread.sleep(2500)
            pin()
            tocar("Agregar")
            elegirFotos(2)
            tocar("Esconder")
            Thread.sleep(3000)
            permitir()
            exigir("tras esconder", d.wait(Until.hasObject(By.textStartsWith("2 guardadas")), 8000))
            foto("90b_privada_abierta")
            // Al salir de la app se tiene que cerrar sola.
            anotar("antes de salir, cerrada: ${cerrada()}")
            d.pressHome()
            val inicio = System.currentTimeMillis()
            while (cerrada() != true && System.currentTimeMillis() - inicio < 15000) Thread.sleep(200)
            anotar("fuera de la app, cerrada: ${cerrada()} a los ${System.currentTimeMillis() - inicio} ms")
            if (cerrada() != true) fallos += "la carpeta privada siguió abierta fuera de la app"
            ir(Pantalla.Privada)
            // Salir mientras todavía está abriendo tampoco puede dejarla abierta.
            enModelo { it.abrirCofre(); it.cerrarCofre() }
            Thread.sleep(2500)
            exigir("cerrada a mitad de abrir", cerrada())
            exigir("al volver, cerrada", cerrada())
            anotar("botón Abrir a la vista: ${d.hasObject(By.text("Abrir"))}")
            tocar("Abrir")
            Thread.sleep(2500)
            pin()
            d.wait(Until.findObjects(By.descContains(".jpg")), 5000).first().click()
            Thread.sleep(1500)
            tocar("Marcar")
            tocar("Devolver a la galería")
            exigir("tras devolver", d.wait(Until.hasObject(By.textStartsWith("1 guardada")), 8000))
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

    /** Corre la barra de herramientas hasta que aparezca la que se busca. */
    private fun herramienta(n: String) {
        for (k in 0..7) {
            frescos()
            val o = d.findObjects(By.text(n)).maxByOrNull { it.visibleBounds.centerY() }
            val y = d.displayHeight * 92 / 100
            if (o != null && o.visibleBounds.centerY() > d.displayHeight * 8 / 10) {
                o.click()
                Thread.sleep(900)
                return
            }
            val de = if (k < 4) 8 else 2
            d.swipe(d.displayWidth * de / 10, y, d.displayWidth * (10 - de) / 10, y, 25)
            Thread.sleep(700)
        }
        fallos += "no encontré la herramienta «$n»"
    }

    private fun boton(n: String) {
        frescos()
        d.wait(Until.findObject(By.desc(n)), 5000)?.click() ?: run { fallos += "no encontré el botón «$n»" }
        Thread.sleep(500)
    }

    /** Lleva un control a tres cuartos. */
    private fun subir(n: String) {
        Thread.sleep(400)
        frescos()
        val o = d.findObjects(By.desc(n)).maxByOrNull { it.visibleBounds.width() } ?: return
        val r = o.visibleBounds
        d.swipe(r.centerX(), r.centerY(), r.left + r.width() * 78 / 100, r.centerY(), 20)
        Thread.sleep(900)
    }

    /** Le pregunta a la app misma, sin depender de lo que se lee en pantalla. */
    private fun <T> enModelo(bloque: (Modelo) -> T): T? {
        var r: T? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val a = Stage.entries.flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
                .filterIsInstance<MainActivity>().lastOrNull()
            r = a?.let { bloque(ViewModelProvider(it)[Modelo::class.java]) }
        }
        frescos()
        return r
    }

    private fun cerrada() = enModelo { it.escondidas == null }

    private fun marcadas(p: Pantalla) = enModelo { it.marcadasEn(p) }

    /** UiAutomator guarda copias viejas de la pantalla; esto las bota. */
    private fun frescos() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
    }

    /** Se anota siempre, y además hace fallar la prueba si no se cumple. */
    private fun exigir(que: String, ok: Boolean?) {
        anotar("$que: $ok")
        if (ok != true) fallos += que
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
