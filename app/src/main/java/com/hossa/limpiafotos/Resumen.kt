package com.hossa.limpiafotos

/** Lo que muestra el inicio, contado una sola vez cada vez que cambia la galería. */
class Resumen(
    val capturas: List<Medio> = emptyList(),
    val videos: List<Medio> = emptyList(),
    val pesoFotos: Long = 0,
    val pesoVideos: Long = 0,
    /** La foto más reciente que no es captura. */
    val ultima: Medio? = null,
    val recuerdos: List<Pair<Int, List<Medio>>> = emptyList(),
) {
    companion object {
        fun de(medios: List<Medio>): Resumen {
            val (videos, fotos) = medios.partition { it.esVideo }
            return Resumen(
                fotos.filter { it.esCaptura }.sortedByDescending { it.momento },
                videos.sortedByDescending { it.peso },
                fotos.sumOf { it.peso }, videos.sumOf { it.peso },
                fotos.filterNot { it.esCaptura }.maxByOrNull { it.momento },
                recuerdos(medios, java.time.LocalDate.now(), java.time.ZoneId.systemDefault()),
            )
        }
    }
}
