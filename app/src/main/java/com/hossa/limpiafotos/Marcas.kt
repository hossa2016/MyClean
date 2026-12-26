package com.hossa.limpiafotos

/** Reglas de qué queda marcado para borrar. Sin Android, para poder probarlas. */
object Marcas {
    /** De cada grupo sobra todo menos la primera; lo favorito y lo que ya se decidió guardar no se marca. */
    fun sobrantes(grupos: List<List<Long>>, favoritas: Set<Long>, guardar: Set<Long>): Set<Long> =
        grupos.flatMapTo(HashSet()) { g -> g.drop(1).filter { it !in favoritas && it !in guardar } }

    /** Al comparar un grupo manda lo último que se decidió, aunque antes hubiera otras marcas. */
    fun trasComparar(marcadas: Set<Long>, grupo: Collection<Long>, perdedoras: Set<Long>): Set<Long> =
        marcadas - grupo.toSet() + perdedoras

    /** «id:peso:modificado»: si Android renumera la galería, una marca vieja no cae en otra foto. */
    fun recordar(m: Long, peso: Long, modificado: Long) = "$m:$peso:$modificado"
}
