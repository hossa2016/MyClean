package com.hossa.limpiafotos

import kotlin.math.max
import kotlin.math.min

enum class FormatoVideo(val texto: String, val ancho: Int, val alto: Int) {
    Vertical("Vertical 9:16", 1080, 1920), Cuadrado("Cuadrado 1:1", 1080, 1080), Horizontal("Horizontal 16:9", 1920, 1080),
}

/**
 * Lo que se ve en un instante: la foto [a] y, durante un paso, la [b] encima con fuerza [mezcla].
 * [b] vale -1 si no hay paso. Las escalas son respecto a la foto completa dentro del cuadro: nunca pasan de 1.
 */
data class Instante(val a: Int, val b: Int, val mezcla: Float, val escalaA: Float, val escalaB: Float, val titulo: Float)

/**
 * La cuenta de tiempos de un video de fotos. La usan igual la vista previa y el archivo final.
 * El paso de una foto a otra va centrado en el cambio, así que no alarga ni acorta el video.
 */
data class Montaje(
    val cuantas: Int, val porFotoUs: Long, val formato: FormatoVideo = FormatoVideo.Vertical,
    val acercar: Boolean = true, val fundir: Boolean = true,
) {
    val totalUs get() = cuantas * porFotoUs
    private val pasoUs get() = if (fundir) min(800_000L, porFotoUs / 2) else 0L

    fun en(us: Long): Instante {
        val t = us.coerceIn(0, max(0L, totalUs - 1))
        val i = (t / porFotoUs).toInt()
        val dentro = t - i * porFotoUs
        val medio = pasoUs / 2
        var a = i
        var b = -1
        var mezcla = 0f
        if (medio > 0 && dentro >= porFotoUs - medio && i < cuantas - 1) {
            b = i + 1
            mezcla = suave((dentro - (porFotoUs - medio)) / pasoUs.toFloat())
        } else if (medio > 0 && dentro < medio && i > 0) {
            a = i - 1
            b = i
            mezcla = suave((dentro + medio) / pasoUs.toFloat())
        }
        return Instante(a, b, mezcla, escala(a, t), if (b < 0) 1f else escala(b, t), titulo(t))
    }

    /** La foto crece hasta verse completa. Así hay movimiento sin recortarle nunca un borde. */
    private fun escala(i: Int, t: Long): Float {
        if (!acercar) return 1f
        val desde = i * porFotoUs - pasoUs / 2
        val k = (t - desde) / (porFotoUs + pasoUs).toFloat()
        return DESDE + (1 - DESDE) * k.coerceIn(0f, 1f)
    }

    /** El título está desde el primer cuadro y se va antes de que llegue la segunda foto. */
    private fun titulo(t: Long): Float {
        val fin = porFotoUs - pasoUs / 2
        return ((fin - t) / min(500_000L, porFotoUs / 4).toFloat()).coerceIn(0f, 1f)
    }

    private fun suave(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    companion object {
        private const val DESDE = .92f
        const val MINIMO_US = 1_000_000L
        const val MAXIMO_TOTAL_US = 15 * 60_000_000L
        const val BAJADA_US = 2_000_000L

        /** Cuánto dura cada foto para que todas juntas duren lo que queda de la canción. */
        fun repartir(tramoUs: Long, cuantas: Int): Long =
            (min(tramoUs, MAXIMO_TOTAL_US) / cuantas).coerceAtLeast(MINIMO_US)

        /** Volumen de la música en un momento del video: entero, y bajando en los dos últimos segundos. */
        fun volumen(us: Long, totalUs: Long): Float = ((totalUs - us) / BAJADA_US.toFloat()).coerceIn(0f, 1f)

        /** En qué punto de la canción se va; si se acaba antes que el video, vuelve al punto de inicio. */
        fun enCancion(ms: Long, desdeMs: Long, duraMs: Long): Long = desdeMs + ms % max(1L, duraMs - desdeMs)

        /** La foto completa, centrada y sin deformar: izquierda, arriba, derecha y abajo. */
        fun encajar(fw: Int, fh: Int, w: Float, h: Float, escala: Float): FloatArray {
            val k = min(w / fw, h / fh) * escala
            val x = (w - fw * k) / 2
            val y = (h - fh * k) / 2
            return floatArrayOf(x, y, w - x, h - y)
        }

        /** «1:05» */
        fun reloj(ms: Long) = "${ms / 60000}:${(ms / 1000 % 60).toString().padStart(2, '0')}"
    }
}
