package com.hossa.limpiafotos

import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class PaginaPdf(val jpeg: ByteArray, val ancho: Int, val alto: Int)

/**
 * Escribe un PDF con una foto JPEG por página. Las fotos van tal cual, sin volver a
 * comprimirlas: el PdfDocument de Android las guardaría sin pérdida y pesarían muchísimo.
 */
class EscritorPdf(private val salida: OutputStream, private val carta: Boolean) {
    private var escrito = 0L
    private val lugares = sortedMapOf<Int, Long>()
    private val paginas = mutableListOf<Int>()
    private var siguiente = 3

    init {
        texto("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n")
    }

    private fun texto(s: String) = bytes(s.toByteArray(Charsets.ISO_8859_1))

    private fun bytes(b: ByteArray) {
        salida.write(b)
        escrito += b.size
    }

    private fun objeto(n: Int, cuerpo: () -> Unit) {
        lugares[n] = escrito
        texto("$n 0 obj\n")
        cuerpo()
        texto("\nendobj\n")
    }

    private fun n(v: Float) = String.format(Locale.US, "%.2f", v)

    fun agregar(p: PaginaPdf) {
        val echada = p.ancho > p.alto
        val pw: Float
        val ph: Float
        val margen: Float
        if (carta) {
            pw = if (echada) 792f else 612f
            ph = if (echada) 612f else 792f
            margen = 24f
        } else {
            pw = 612f
            ph = 612f * p.alto / p.ancho
            margen = 0f
        }
        val k = min((pw - 2 * margen) / p.ancho, (ph - 2 * margen) / p.alto)
        val w = p.ancho * k
        val h = p.alto * k
        val dibujo = "q ${n(w)} 0 0 ${n(h)} ${n((pw - w) / 2)} ${n((ph - h) / 2)} cm /F Do Q"
        val foto = siguiente++
        val orden = siguiente++
        val pagina = siguiente++
        objeto(foto) {
            texto(
                "<< /Type /XObject /Subtype /Image /Width ${p.ancho} /Height ${p.alto} /ColorSpace /DeviceRGB " +
                    "/BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n",
            )
            bytes(p.jpeg)
            texto("\nendstream")
        }
        objeto(orden) { texto("<< /Length ${dibujo.length} >>\nstream\n$dibujo\nendstream") }
        objeto(pagina) {
            texto(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(pw)} ${n(ph)}] " +
                    "/Resources << /XObject << /F $foto 0 R >> >> /Contents $orden 0 R >>",
            )
        }
        paginas += pagina
    }

    fun terminar() {
        objeto(1) { texto("<< /Type /Catalog /Pages 2 0 R >>") }
        objeto(2) {
            texto("<< /Type /Pages /Count ${paginas.size} /Kids [${paginas.joinToString(" ") { "$it 0 R" }}] >>")
        }
        val tabla = escrito
        texto("xref\n0 $siguiente\n0000000000 65535 f \n")
        lugares.values.forEach { texto(String.format(Locale.US, "%010d 00000 n \n", it)) }
        texto("trailer\n<< /Size $siguiente /Root 1 0 R >>\nstartxref\n$tabla\n%%EOF\n")
        salida.flush()
    }
}

object Papel {
    /**
     * Deja un documento fotografiado como escaneado: calcula qué tan claro es el papel en
     * cada zona y lo lleva a blanco, así desaparecen las sombras de la mano o del teléfono.
     */
    fun aclarar(p: IntArray, w: Int, h: Int) {
        val gx = 18
        val gy = max(2, gx * h / w)
        val gris = IntArray(p.size) {
            val c = p[it]
            (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        }
        val papel = FloatArray(gx * gy)
        for (j in 0 until gy) for (i in 0 until gx) {
            val cuenta = IntArray(256)
            var total = 0
            for (y in j * h / gy until (j + 1) * h / gy step 2) for (x in i * w / gx until (i + 1) * w / gx step 2) {
                cuenta[gris[y * w + x]]++
                total++
            }
            var suma = 0
            var v = 255
            while (v > 0 && suma + cuenta[v] < max(1, total / 7)) suma += cuenta[v--]
            papel[j * gx + i] = max(50f, v.toFloat())
        }
        // Una zona toda oscura (un sello, una foto) toma el papel de sus vecinas.
        val liso = FloatArray(papel.size) { k ->
            val i = k % gx
            val j = k / gx
            var mayor = 0f
            for (b in max(0, j - 1)..min(gy - 1, j + 1)) for (a in max(0, i - 1)..min(gx - 1, i + 1)) {
                mayor = max(mayor, papel[b * gx + a])
            }
            (papel[k] + mayor) / 2
        }
        for (y in 0 until h) {
            val fy = ((y + .5f) * gy / h - .5f).coerceIn(0f, gy - 1f)
            val j = min(gy - 2, fy.toInt())
            val ty = fy - j
            for (x in 0 until w) {
                val fx = ((x + .5f) * gx / w - .5f).coerceIn(0f, gx - 1f)
                val i = min(gx - 2, fx.toInt())
                val tx = fx - i
                val a = liso[j * gx + i] * (1 - tx) + liso[j * gx + i + 1] * tx
                val b = liso[(j + 1) * gx + i] * (1 - tx) + liso[(j + 1) * gx + i + 1] * tx
                val k = gris[y * w + x] / (a * (1 - ty) + b * ty)
                val v = (((k - .30f) / .58f).coerceIn(0f, 1f) * 255).toInt()
                p[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
    }
}
