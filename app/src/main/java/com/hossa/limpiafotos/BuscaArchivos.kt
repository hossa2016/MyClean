package com.hossa.limpiafotos

import java.io.File

enum class Tipo(val texto: String, vararg val extensiones: String) {
    Videos("Videos", "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts"),
    Fotos("Fotos", "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "dng"),
    Audio("Audio", "mp3", "m4a", "wav", "flac", "ogg", "opus", "aac", "amr"),
    Documentos(
        "Documentos", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub",
    ),
    Apk("Instaladores", "apk", "xapk", "apks", "apkm"),
    Comprimidos("Comprimidos", "zip", "rar", "7z", "tar", "gz", "iso"),
    Otros("Otros");

    companion object {
        fun de(nombre: String): Tipo {
            val ext = nombre.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensiones } ?: Otros
        }
    }
}

data class Archivo(
    val ruta: String,
    val nombre: String,
    val carpeta: String,
    val peso: Long,
    val fecha: Long,
    val tipo: Tipo,
    /** Etiqueta para filtrar: el tipo, o la sección de WhatsApp. */
    val grupo: String = tipo.texto,
    /** Ruta de otro archivo idéntico que se queda. */
    val igualA: String? = null,
) {
    val enviado: Boolean get() = "/Sent/" in ruta

    val esCopiaDeWhatsApp: Boolean
        get() = nombre.contains(".crypt", ignoreCase = true) || nombre.startsWith("msgstore")
}

object BuscaArchivos {
    const val MINIMO = 100_000L

    /** Carpetas de medios de WhatsApp y WhatsApp Business, en su lugar actual y en el antiguo. */
    fun deWhatsApp(raices: List<File>, seguir: () -> Boolean = { true }): List<Archivo> {
        val carpetas = raices.flatMap { r ->
            listOf(
                "Android/media/com.whatsapp/WhatsApp/Media",
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media",
                "WhatsApp/Media",
                "WhatsApp Business/Media",
            ).map { File(r, it) }
        }.filter { it.isDirectory }
        return buscar(carpetas, 1, seguir).map { it.copy(grupo = Espacio.categoriaWhatsApp(it.ruta)) }
    }

    private val sirven = setOf(Tipo.Documentos, Tipo.Audio, Tipo.Apk, Tipo.Comprimidos)

    /**
     * Documentos, audios e instaladores que son el mismo archivo, byte por byte. Devuelve solo los que
     * sobran; de cada grupo se queda el que no es de WhatsApp y, entre esos, el más antiguo.
     */
    fun repetidos(raices: List<File>, seguir: () -> Boolean = { true }): List<Archivo> {
        val salida = mutableListOf<Archivo>()
        val porPeso = buscar(raices, 1000, seguir).filter { it.tipo in sirven && !it.esCopiaDeWhatsApp && "Voice Notes" !in it.ruta }
            .groupBy { it.peso }.values.filter { it.size > 1 }
        for (g in porPeso) {
            if (!seguir()) return emptyList()
            // Primero el principio y el final: casi siempre basta para saber que son distintos.
            val posibles = g.groupBy { muestra(File(it.ruta)) }.filter { (k, x) -> k != null && x.size > 1 }.values
            for (p in posibles) p.groupBy { resumen(File(it.ruta), seguir) }.forEach { (r, iguales) ->
                if (r == null || iguales.size < 2) return@forEach
                val orden = iguales.sortedWith(compareBy({ "/com.whatsapp" in it.ruta || "/WhatsApp" in it.ruta },
                    // «factura.pdf» antes que «factura (1).pdf».
                    { Regex(" ?\\(\\d+\\)\\.").containsMatchIn(it.nombre) }, { it.fecha }, { it.ruta }))
                salida += orden.drop(1).map { it.copy(igualA = orden.first().ruta) }
            }
        }
        return salida.sortedByDescending { it.peso }
    }

    private fun muestra(f: File): String? = try {
        java.io.RandomAccessFile(f, "r").use { r ->
            val b = ByteArray(minOf(65536L, r.length()).toInt())
            r.readFully(b)
            val fin = ByteArray(b.size)
            r.seek(r.length() - fin.size)
            r.readFully(fin)
            "${b.contentHashCode()}:${fin.contentHashCode()}"
        }
    } catch (e: Exception) {
        null
    }

    private fun resumen(f: File, seguir: () -> Boolean): String? = try {
        val d = java.security.MessageDigest.getInstance("SHA-256")
        val b = ByteArray(1 shl 18)
        f.inputStream().use { e ->
            while (true) {
                if (!seguir()) return null
                val n = e.read(b)
                if (n < 0) break
                d.update(b, 0, n)
            }
        }
        d.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        null
    }

    /** Recorre las carpetas; Android nunca deja entrar a los datos privados de otras apps. */
    fun buscar(raices: List<File>, minimo: Long = MINIMO, seguir: () -> Boolean = { true }): List<Archivo> {
        val salida = mutableListOf<Archivo>()
        for (raiz in raices) {
            val privadas = setOf(
                File(raiz, "Android/data"), File(raiz, "Android/obb"), File(raiz, PapeleraArchivos.CARPETA),
            )
            for (f in raiz.walkTopDown().onEnter { it !in privadas }) {
                if (!seguir()) return salida
                // Lo que ya está en la papelera del sistema o a medio descargar no se toca.
                if (f.name.startsWith(".trashed-") || f.name.startsWith(".pending-")) continue
                if (!f.isFile) continue
                // La copia de la carpeta privada no es un archivo que sobre: puede ser lo único que la salve.
                if (f.name.endsWith(".lfcopia")) continue
                val peso = f.length()
                if (peso < minimo) continue
                salida += Archivo(
                    f.path, f.name, f.parentFile?.relativeTo(raiz)?.path.orEmpty(),
                    peso, f.lastModified(), Tipo.de(f.name),
                )
            }
        }
        return salida.sortedByDescending { it.peso }
    }
}
