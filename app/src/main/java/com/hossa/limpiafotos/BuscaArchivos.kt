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
) {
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
