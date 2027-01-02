package com.hossa.limpiafotos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.opengl.GLES20
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Una foto lista para el video: ya derecha y del tamaño del cuadro, con su versión borrosa para el fondo. */
class Lamina(val foto: Bitmap, val fondo: Bitmap) {
    companion object {
        fun abrir(c: Context, uri: Uri, w: Int, h: Int): Lamina {
            val cruda = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
                // El decodificador ya gira según la cámara. Nunca se agranda: eso lo hace mejor la tarjeta gráfica.
                val k = min(w / info.size.width.toFloat(), h / info.size.height.toFloat())
                if (k < 1) d.setTargetSize(
                    max(1, (info.size.width * k).roundToInt()), max(1, (info.size.height * k).roundToInt()),
                )
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            val lisa = Taller.sobreBlanco(cruda)
            val foto = if (lisa.config == Bitmap.Config.ARGB_8888) lisa else lisa.copy(Bitmap.Config.ARGB_8888, false)
            return Lamina(foto, borrosa(foto, w, h))
        }

        /** El fondo llena el cuadro. Muy chico basta: al estirarlo queda liso. */
        private fun borrosa(foto: Bitmap, w: Int, h: Int): Bitmap {
            val q = 96f / max(w, h)
            val bw = max(8, (w * q).roundToInt())
            val bh = max(8, (h * q).roundToInt())
            val chica = Taller.achicar(foto, 220)
            val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val k = max(bw / chica.width.toFloat(), bh / chica.height.toFloat())
            Canvas(b).apply {
                drawColor(android.graphics.Color.BLACK)
                drawBitmap(
                    chica,
                    Matrix().apply {
                        setScale(k, k)
                        postTranslate((bw - chica.width * k) / 2, (bh - chica.height * k) / 2)
                    },
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            }
            val p = IntArray(bw * bh)
            b.getPixels(p, 0, bw, 0, 0, bw, bh)
            val m = Plano.de(p, bw, bh)
            val (r, g, a) = listOf(m.r, m.g, m.b).map { desenfocar(it, bw, bh, 7) }
            // Un poco más oscuro, para que la foto resalte.
            for (i in p.indices) {
                p[i] = (255 shl 24) or (ocho(r[i] * .62f) shl 16) or (ocho(g[i] * .62f) shl 8) or ocho(a[i] * .62f)
            }
            b.setPixels(p, 0, bw, 0, 0, bw, bh)
            return b
        }
    }
}

/** El título, abajo y centrado. La misma cuenta para la vista previa y para el archivo. */
fun pintarTitulo(c: Canvas, w: Float, h: Float, texto: String, fuerza: Float) {
    if (texto.isBlank() || fuerza <= 0f) return
    val pintura = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
        textSize = min(w, h) * .085f
        setShadowLayer(textSize * .22f, 0f, textSize * .05f, 0xCC000000.toInt())
    }
    fun armar() = StaticLayout.Builder.obtain(texto, 0, texto.length, pintura, (w * .86f).toInt().coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END).build()
    var caja = armar()
    while (caja.lineCount > 3 && pintura.textSize > min(w, h) * .05f) {
        pintura.textSize *= .9f
        caja = armar()
    }
    c.saveLayerAlpha(RectF(0f, 0f, w, h), (fuerza * 255).roundToInt())
    c.translate(w * .07f, h * .92f - caja.height)
    caja.draw(c)
    c.restore()
}

/** Un cuadro del video en un lienzo común: así se ve la vista previa. */
fun pintarCuadro(c: Canvas, w: Float, h: Float, q: Instante, a: Lamina?, b: Lamina?, titulo: String) {
    val pincel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    fun una(l: Lamina, escala: Float) {
        c.drawBitmap(l.fondo, null, RectF(0f, 0f, w, h), pincel)
        val r = Montaje.encajar(l.foto.width, l.foto.height, w, h, escala)
        c.drawBitmap(l.foto, null, RectF(r[0], r[1], r[2], r[3]), pincel)
    }
    c.drawColor(android.graphics.Color.BLACK)
    if (a != null) una(a, q.escalaA)
    if (b != null && q.mezcla > 0f) {
        c.saveLayerAlpha(RectF(0f, 0f, w, h), (q.mezcla * 255).roundToInt())
        una(b, q.escalaB)
        c.restore()
    }
    pintarTitulo(c, w, h, titulo, q.titulo)
}

/**
 * Dibuja el video entero sobre una imagen vacía, cuadro por cuadro, en la tarjeta gráfica.
 * Nunca tiene más de dos fotos abiertas: la que se ve y la que entra.
 */
@OptIn(UnstableApi::class)
class DibujarFotos(private val app: Context, private val m: Montaje, private val fotos: List<Uri>, private val titulo: String) : GlEffect {
    /** Por dónde va, de 0 a 1. */
    @Volatile var avance = 0f
        private set

    /** Qué salió mal, dicho para la persona. */
    @Volatile var fallo: String? = null
        private set

    /** La mayor cantidad de fotos abiertas a la vez, para comprobar que no se acumulan. */
    @Volatile var abiertas = 0
        private set

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Programa()

    private class Texturas(val foto: Int, val fondo: Int, val fw: Int, val fh: Int)

    private inner class Programa : BaseGlShaderProgram(false, 1) {
        private val w = m.formato.ancho
        private val h = m.formato.alto
        private val gl = GlProgram(VERTICES, COLORES)
        private val listas = HashMap<Int, Texturas>()
        private var letras = 0

        init {
            gl.setBufferAttribute("aPos", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int) = Size(w, h)

        private fun traer(i: Int): Texturas = listas.getOrPut(i) {
            val l = try {
                Lamina.abrir(app, fotos[i], w, h)
            } catch (e: Exception) {
                fallo = "No pude abrir la foto ${i + 1}. Quítala e intenta de nuevo"
                throw VideoFrameProcessingException(e)
            } catch (e: OutOfMemoryError) {
                fallo = "No alcanzó la memoria. Cierra otras apps e intenta de nuevo"
                throw VideoFrameProcessingException(fallo!!)
            }
            Texturas(GlUtil.createTexture(l.foto), GlUtil.createTexture(l.fondo), l.foto.width, l.foto.height).also {
                l.foto.recycle()
                l.fondo.recycle()
            }
        }

        private fun soltar(t: Texturas) {
            GlUtil.deleteTexture(t.foto)
            GlUtil.deleteTexture(t.fondo)
        }

        private fun lugar(t: Texturas, escala: Float): FloatArray {
            val r = Montaje.encajar(t.fw, t.fh, w.toFloat(), h.toFloat(), escala)
            return floatArrayOf(r[0] / w, r[1] / h, r[2] / w, r[3] / h)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                val q = m.en(presentationTimeUs)
                val viejas = listas.keys.filter { it != q.a && it != q.b }
                viejas.forEach { soltar(listas.remove(it)!!) }
                val a = traer(q.a)
                val b = if (q.b >= 0) traer(q.b) else a
                abiertas = max(abiertas, listas.size)
                if (letras == 0) {
                    val t = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    pintarTitulo(Canvas(t), w.toFloat(), h.toFloat(), titulo, 1f)
                    letras = GlUtil.createTexture(t)
                    t.recycle()
                }
                gl.use()
                gl.setSamplerTexIdUniform("uFotoA", a.foto, 0)
                gl.setSamplerTexIdUniform("uFondoA", a.fondo, 1)
                gl.setSamplerTexIdUniform("uFotoB", b.foto, 2)
                gl.setSamplerTexIdUniform("uFondoB", b.fondo, 3)
                gl.setSamplerTexIdUniform("uTitulo", letras, 4)
                gl.setFloatsUniform("uLugarA", lugar(a, q.escalaA))
                gl.setFloatsUniform("uLugarB", lugar(b, q.escalaB))
                gl.setFloatsUniform("uTam", floatArrayOf(w.toFloat(), h.toFloat()))
                gl.setFloatUniform("uMezcla", if (q.b >= 0) q.mezcla else 0f)
                gl.setFloatUniform("uLetras", if (titulo.isBlank()) 0f else q.titulo)
                gl.bindAttributesAndUniforms()
                GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
                avance = (presentationTimeUs / m.totalUs.toFloat()).coerceIn(0f, 1f)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                listas.values.forEach { soltar(it) }
                listas.clear()
                if (letras != 0) GlUtil.deleteTexture(letras)
                gl.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    private companion object {
        const val VERTICES = """
            attribute vec4 aPos;
            varying vec2 vP;
            void main() {
              gl_Position = aPos;
              // Arriba a la izquierda es (0,0), como en las fotos.
              vP = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5);
            }"""

        const val COLORES = """
            precision highp float;
            varying vec2 vP;
            uniform sampler2D uFotoA;
            uniform sampler2D uFondoA;
            uniform sampler2D uFotoB;
            uniform sampler2D uFondoB;
            uniform sampler2D uTitulo;
            uniform vec4 uLugarA;
            uniform vec4 uLugarB;
            uniform vec2 uTam;
            uniform float uMezcla;
            uniform float uLetras;
            vec3 una(sampler2D foto, sampler2D fondo, vec4 r) {
              vec2 d = min(vP - r.xy, r.zw - vP) * uTam;
              // Medio punto de transición: el borde se mueve liso, sin saltar de punto en punto.
              float dentro = clamp(min(d.x, d.y) + 0.5, 0.0, 1.0);
              vec2 q = clamp((vP - r.xy) / (r.zw - r.xy), 0.0, 1.0);
              return mix(texture2D(fondo, vP).rgb, texture2D(foto, q).rgb, dentro);
            }
            void main() {
              vec3 c = una(uFotoA, uFondoA, uLugarA);
              if (uMezcla > 0.0) c = mix(c, una(uFotoB, uFondoB, uLugarB), uMezcla);
              vec4 t = texture2D(uTitulo, vP) * uLetras;
              gl_FragColor = vec4(c * (1.0 - t.a) + t.rgb, 1.0);
            }"""
    }
}

/** Baja la música al final. Cuenta desde el principio del video aunque la canción se repita. */
@OptIn(UnstableApi::class)
class BajarVolumen(private val totalUs: Long) : BaseAudioProcessor() {
    private var cuadros = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val canales = inputAudioFormat.channelCount
        val n = inputBuffer.remaining() / (2 * canales)
        val salida = replaceOutputBuffer(n * 2 * canales)
        for (i in 0 until n) {
            val v = Montaje.volumen(cuadros * 1_000_000 / inputAudioFormat.sampleRate, totalUs)
            repeat(canales) { salida.putShort((inputBuffer.short * v).toInt().toShort()) }
            cuadros++
        }
        // Una muestra suelta al final no completa un cuadro.
        inputBuffer.position(inputBuffer.limit())
        salida.flip()
    }
}
