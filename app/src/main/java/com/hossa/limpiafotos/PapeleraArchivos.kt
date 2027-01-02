package com.hossa.limpiafotos

import java.io.File
import java.util.UUID

class EnPapelera(val clave: String, val original: String, val fecha: Long, val archivo: File) {
    val nombre get() = original.substringAfterLast('/')
    // Se mide una vez: preguntarle al disco en cada dibujo frena la pantalla si hay miles.
    val peso = archivo.length()
}

/**
 * Papelera para cualquier archivo, no solo fotos y videos. Mover dentro de la misma memoria es
 * instantáneo y no gasta espacio. Cada archivo lleva al lado una nota con su lugar de origen.
 */
class PapeleraArchivos(private val raices: List<File>) {
    private fun carpeta(raiz: File) = File(raiz, CARPETA)

    /** Devuelve false si no se pudo mover; en ese caso el archivo sigue donde estaba. */
    fun mover(f: File, ahora: Long): Boolean {
        val raiz = raices.filter { f.path.startsWith(it.path + "/") }.maxByOrNull { it.path.length } ?: return false
        val dir = carpeta(raiz)
        if (!f.isFile || (!dir.isDirectory && !dir.mkdirs())) return false
        val clave = UUID.randomUUID().toString()
        val nota = File(dir, "$clave.nota")
        val destino = File(dir, "$clave.dato")
        return try {
            File(dir, ".nomedia").createNewFile()
            // La nota va primero: nunca queda un archivo movido sin saber de dónde salió.
            nota.writeText("$ahora\n${f.path}")
            f.renameTo(destino).also { if (!it) nota.delete() }
        } catch (e: Exception) {
            if (!destino.exists()) nota.delete()
            false
        }
    }

    fun lista(): List<EnPapelera> = raices.flatMap { r ->
        carpeta(r).listFiles().orEmpty().filter { it.name.endsWith(".dato") }.map { dato ->
            val clave = dato.name.removeSuffix(".dato")
            val partes = try {
                File(dato.parentFile, "$clave.nota").readText().split("\n", limit = 2)
            } catch (e: Exception) {
                emptyList()
            }
            val fecha = partes.firstOrNull()?.toLongOrNull()
            if (fecha != null && partes.size == 2) EnPapelera(clave, partes[1], fecha, dato)
            // Sin nota no se sabe de dónde vino: se muestra igual y nunca se borra solo.
            else EnPapelera(clave, "${r.path}/Download/Iris/archivo recuperado ${clave.take(8)}", Long.MAX_VALUE, dato)
        }
    }.sortedByDescending { it.peso }

    /** Lo devuelve a su lugar; si ahí ya hay otro con ese nombre, le agrega un número. */
    fun restaurar(e: EnPapelera): File? {
        val donde = File(e.original)
        donde.parentFile?.mkdirs()
        var destino = donde
        var i = 1
        while (destino.exists()) {
            val punto = donde.name.lastIndexOf('.').takeIf { it > 0 } ?: donde.name.length
            destino = File(donde.parentFile, "${donde.name.take(punto)} (${i++})${donde.name.drop(punto)}")
        }
        if (!e.archivo.renameTo(destino)) return null
        nota(e).delete()
        return destino
    }

    fun borrar(e: EnPapelera): Boolean = e.archivo.delete().also { if (it) nota(e).delete() }

    /** Quita lo que lleva más de 30 días, igual que la papelera de Android. */
    fun vigentes(ahora: Long): List<EnPapelera> {
        if (relojRaro(ahora)) return lista()
        val (viejos, siguen) = lista().partition { ahora - it.fecha > 30L * 86_400_000 }
        viejos.forEach { borrar(it) }
        return siguen
    }

    /**
     * Si la fecha salta más de un mes de golpe, puede que el teléfono tenga mal la hora. Solo se cree cuando se
     * mantiene tres días; mientras tanto no se borra nada.
     */
    private fun relojRaro(ahora: Long): Boolean {
        val raiz = raices.firstOrNull()?.let { carpeta(it) }?.takeIf { it.isDirectory } ?: return false
        val f = File(raiz, ".reloj")
        return try {
            val (ultimo, salto) = f.takeIf { it.exists() }?.readText()?.split(',')?.map { it.toLong() } ?: listOf(ahora, 0L)
            val dia = 86_400_000L
            val nuevo = if (ahora - ultimo > 35 * dia || ahora < ultimo - dia) ahora else salto
            f.writeText("$ahora,${if (nuevo > 0 && ahora - nuevo > 3 * dia) 0 else nuevo}")
            nuevo > 0 && ahora - nuevo in -dia..3 * dia
        } catch (e: Exception) {
            f.delete()
            false
        }
    }

    fun caducar(ahora: Long) {
        vigentes(ahora)
    }

    private fun nota(e: EnPapelera) = File(e.archivo.parentFile, "${e.clave}.nota")

    companion object {
        const val CARPETA = ".LimpiaFotos"
    }
}
