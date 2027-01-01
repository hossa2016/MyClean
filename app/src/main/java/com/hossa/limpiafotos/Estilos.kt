package com.hossa.limpiafotos

import android.content.Context

/** Un aspecto guardado para repetirlo en otras fotos: filtro, ajustes, colores y efectos. */
data class EstiloMio(
    val nombre: String, val filtro: Filtro, val fuerza: Float, val ajustes: Ajustes, val colores: Colores, val efectos: Efectos,
) {
    fun poner(e: Edicion) = e.copy(filtro = filtro, fuerzaFiltro = fuerza, ajustes = ajustes, colores = colores, efectos = efectos)

    fun esIgual(e: Edicion) = poner(e) == e

    fun texto(): String {
        val x = efectos
        val n = listOf(fuerza) + ajustes.lista().toList() + colores.tono + colores.viveza + colores.luz + listOf(
            x.claridad, x.neblina, x.ruido, x.resplandor, x.grano, x.fuga, x.prisma, x.enfoque, if (x.franja) 1f else 0f, x.cx, x.cy, x.tamano,
        )
        return "$nombre|${filtro.name}|${n.joinToString(",")}"
    }

    companion object {
        fun de(nombre: String, e: Edicion) = EstiloMio(nombre, e.filtro, e.fuerzaFiltro, e.ajustes, e.colores, e.efectos)

        /** null si no se entiende: es mejor perder un estilo que no poder abrir el editor. */
        fun leer(t: String): EstiloMio? {
            val p = t.split('|')
            if (p.size != 3) return null
            val f = Filtro.entries.firstOrNull { it.name == p[1] } ?: return null
            val n = p[2].split(',').mapNotNull { it.toFloatOrNull() }
            if (n.size != 46 || n.any { !it.isFinite() }) return null
            val x = n.subList(34, 46)
            return EstiloMio(
                p[0], f, n[0], Ajustes.de(n.subList(1, 10).toFloatArray()), Colores(n.subList(10, 18), n.subList(18, 26), n.subList(26, 34)),
                Efectos(x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7], x[8] > .5f, x[9], x[10], x[11]),
            )
        }

        private const val CLAVE = "estilos"

        fun guardados(c: Context): List<EstiloMio> =
            c.getSharedPreferences("limpia", 0).getString(CLAVE, null).orEmpty().lines().mapNotNull { leer(it) }

        fun guardar(c: Context, l: List<EstiloMio>) =
            c.getSharedPreferences("limpia", 0).edit().putString(CLAVE, l.joinToString("\n") { it.texto() }).apply()
    }
}
