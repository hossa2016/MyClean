package com.hossa.limpiafotos

import kotlin.math.max

/** Qué parte de la foto se ve en su casilla: centro en fracciones y acercamiento. */
data class Ventana(val cx: Float = .5f, val cy: Float = .5f, val zoom: Float = 1f) {
    /** Escala de la foto y centro corregido para que nunca queden huecos. */
    fun ajustar(iw: Float, ih: Float, cw: Float, ch: Float): Ventana {
        val z = zoom.coerceIn(1f, 6f)
        val s = max(cw / iw, ch / ih) * z
        val mx = (cw / s / 2 / iw).coerceAtMost(.5f)
        val my = (ch / s / 2 / ih).coerceAtMost(.5f)
        return Ventana(cx.coerceIn(mx, 1 - mx), cy.coerceIn(my, 1 - my), z)
    }

    fun mover(dx: Float, dy: Float, acercar: Float, iw: Float, ih: Float, cw: Float, ch: Float): Ventana {
        val s = max(cw / iw, ch / ih) * zoom
        return Ventana(cx - dx / s / iw, cy - dy / s / ih, zoom * acercar).ajustar(iw, ih, cw, ch)
    }
}

object Mosaico {
    private fun filas(vararg porFila: Int): List<Marco01> = porFila.flatMapIndexed { j, n ->
        (0 until n).map { i ->
            Marco01(i / n.toFloat(), j / porFila.size.toFloat(), (i + 1f) / n, (j + 1f) / porFila.size)
        }
    }

    private fun voltear(l: List<Marco01>) = l.map { Marco01(it.y0, it.x0, it.y1, it.x1) }

    /** Una grande arriba y las demás abajo. */
    private fun grande(n: Int): List<Marco01> =
        listOf(Marco01(0f, 0f, 1f, .62f)) + (0 until n - 1).map { Marco01(it / (n - 1f), .62f, (it + 1f) / (n - 1), 1f) }

    private val rincon = listOf(
        Marco01(0f, 0f, 2 / 3f, 2 / 3f), Marco01(2 / 3f, 0f, 1f, 1 / 3f), Marco01(2 / 3f, 1 / 3f, 1f, 2 / 3f),
        Marco01(0f, 2 / 3f, 1 / 3f, 1f), Marco01(1 / 3f, 2 / 3f, 2 / 3f, 1f), Marco01(2 / 3f, 2 / 3f, 1f, 1f),
    )

    fun disenos(n: Int): List<List<Marco01>> = when (n) {
        2 -> listOf(filas(1, 1), filas(2))
        3 -> listOf(grande(3), voltear(grande(3)), filas(1, 1, 1), filas(3))
        4 -> listOf(filas(2, 2), grande(4), voltear(grande(4)), filas(1, 2, 1))
        5 -> listOf(filas(2, 3), filas(3, 2), voltear(filas(2, 3)), grande(5))
        6 -> listOf(filas(2, 2, 2), filas(3, 3), rincon, filas(1, 2, 3))
        else -> emptyList()
    }

    /** Casilla en puntos: el mismo espacio entre fotos y en los bordes. */
    fun casilla(m: Marco01, w: Float, h: Float, espacio: Float): FloatArray {
        val aw = w - espacio
        val ah = h - espacio
        return floatArrayOf(
            espacio + m.x0 * aw, espacio + m.y0 * ah, m.x1 * aw, m.y1 * ah,
        )
    }
}
