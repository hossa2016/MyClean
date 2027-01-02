package com.hossa.limpiafotos

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.max

class Escondida(
    val clave: String, val nombre: String, val carpeta: String, val momento: Long, val tipo: String, val peso: Long,
) {
    val esVideo get() = tipo.startsWith("video/")
}

/** La llave no respondió. Las fotos siguen ahí: no es lo mismo que una carpeta vacía. */
class LlavePerdida(cuantas: Int, causa: Throwable) : IllegalStateException(
    "No pude leer la llave de la carpeta privada. ${if (cuantas == 1) "Tu archivo sigue" else "Tus $cuantas archivos siguen"} " +
        "aquí: no desinstales la app ni borres sus datos. Reinicia el teléfono e intenta de nuevo.",
    causa,
)

/**
 * Fotos cifradas en el espacio interno de la app. La llave de las fotos se guarda envuelta con otra
 * que vive en el chip de seguridad del teléfono y no se puede copiar; por eso al desinstalar se pierden.
 */
class Cofre(private val c: Context) {
    private val ajustes = c.getSharedPreferences("limpia", Context.MODE_PRIVATE)
    /** Vacío, salvo que la llave se haya perdido y se empezara una carpeta nueva al lado. */
    private var marca = ajustes.getString("cofre", "").orEmpty()
    private var dir = File(c.filesDir, "privada$marca").apply { mkdirs() }
    private val archivoLlave get() = File(dir, "llave")
    private val alias get() = ALIAS + marca
    private var guardada: SecretKey? = null

    private fun delChip(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        check(!archivoLlave.exists()) { "El teléfono ya no tiene la llave de estas fotos" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build(),
            )
            generateKey()
        }
    }

    @Synchronized
    private fun llave(): SecretKey {
        guardada?.let { return it }
        val chip = delChip()
        if (!archivoLlave.exists()) {
            // Nunca se crea una llave nueva si ya hay fotos cifradas con otra.
            check(dir.listFiles().orEmpty().none { it.name.endsWith(".foto") }) { "Falta la llave de estas fotos" }
            val nueva = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val cifra = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, chip) }
            escribir(archivoLlave) { it.write(cifra.iv + cifra.doFinal(nueva)) }
        }
        val b = archivoLlave.readBytes()
        val cifra = Cipher.getInstance("AES/GCM/NoPadding")
        cifra.init(Cipher.DECRYPT_MODE, chip, GCMParameterSpec(128, b, 0, 12))
        return SecretKeySpec(cifra.doFinal(b, 12, b.size - 12), "AES").also { guardada = it }
    }

    /** Escribe aparte y solo pone el nombre final cuando ya está en el disco. */
    private fun escribir(f: File, poner: (OutputStream) -> Unit) {
        val t = File(f.path + ".tmp")
        FileOutputStream(t).use {
            poner(it)
            it.flush()
            it.fd.sync()
        }
        check(t.renameTo(f)) { "No pude guardar en la carpeta privada" }
    }

    private fun archivo(clave: String, parte: String) = File(dir, "$clave.$parte")

    private fun cifrar(b: ByteArray, f: File) = escribir(f) { Cifrado.cifrar(ByteArrayInputStream(b), it, llave()) }

    private fun leer(f: File): ByteArray =
        ByteArrayOutputStream().also { s -> f.inputStream().buffered().use { Cifrado.descifrar(it, s, llave()) } }.toByteArray()

    /** Cuántas no se pudieron leer en la última lista: nunca se callan. */
    var ilegibles = 0
        private set

    fun lista(): List<Escondida> = synchronized(candado) {
        ilegibles = 0
        val nombres = dir.list().orEmpty().toSet()
        val completas = nombres.filter { it.endsWith(".datos") }.mapTo(HashSet()) { it.removeSuffix(".datos") }
        if (completas.isNotEmpty()) try {
            llave()
        } catch (e: Exception) {
            throw LlavePerdida(completas.size, e)
        }
        // Restos de un guardado que se interrumpió. Los datos se escriben de últimos y se borran de
        // primeros: sin ellos, o la original nunca salió de la galería o ya se había pedido borrarla.
        nombres.filter {
            it.endsWith(".tmp") || ((it.endsWith(".foto") || it.endsWith(".mini")) && it.substringBeforeLast('.') !in completas)
        }.forEach { File(dir, it).delete() }
        dir.listFiles().orEmpty().filter { it.name.endsWith(".datos") }.mapNotNull { f ->
            val clave = f.name.removeSuffix(".datos")
            try {
                val j = JSONObject(String(leer(f)))
                Escondida(
                    clave, j.getString("nombre"), j.getString("carpeta"), j.getLong("momento"), j.getString("tipo"),
                    archivo(clave, "foto").length(),
                )
            } catch (e: Exception) {
                ilegibles++
                null
            }
        }.sortedByDescending { it.momento }
    }

    /** Cifra, vuelve a leer lo cifrado y compara. Solo si es idéntico cuenta como guardada. */
    fun meter(m: Medio) = synchronized(candado) {
        val clave = UUID.randomUUID().toString()
        val foto = archivo(clave, "foto")
        try {
            val antes = MessageDigest.getInstance("SHA-256")
            checkNotNull(c.contentResolver.openInputStream(conUbicacion(c, m.uri))) { "No pude abrir ${m.nombre}" }.use { e ->
                escribir(foto) { Cifrado.cifrar(DigestInputStream(e, antes), it, llave()) }
            }
            val despues = MessageDigest.getInstance("SHA-256")
            foto.inputStream().buffered().use { Cifrado.descifrar(it, DigestOutputStream(Nada, despues), llave()) }
            check(antes.digest().contentEquals(despues.digest())) { "La copia de ${m.nombre} no quedó igual" }

            val mini = ByteArrayOutputStream()
            val chica = if (m.esVideo) Miniaturas.miniatura(c.contentResolver, m, 400)
            else Taller.abrir(c, m.uri, 120_000)
            chica.compress(Bitmap.CompressFormat.JPEG, 80, mini)
            cifrar(mini.toByteArray(), archivo(clave, "mini"))
            val datos = JSONObject().put("nombre", m.nombre).put("carpeta", m.carpeta).put("momento", m.momento)
                .put("tipo", c.contentResolver.getType(m.uri) ?: if (m.esVideo) "video/mp4" else "image/jpeg")
            // Los datos van de últimos: su presencia significa que todo lo demás está completo.
            cifrar(datos.toString().toByteArray(), archivo(clave, "datos"))
            // Los nombres nuevos también tienen que llegar al disco antes de borrar la original.
            try {
                val d = android.system.Os.open(dir.path, android.system.OsConstants.O_RDONLY, 0)
                android.system.Os.fsync(d)
                android.system.Os.close(d)
            } catch (x: android.system.ErrnoException) {
                // Algunos sistemas no lo permiten en carpetas; el contenido ya está a salvo.
            }
        } catch (e: Throwable) {
            borrar(clave)
            throw e
        }
    }

    fun miniatura(e: Escondida): Bitmap? = abrirImagen(leer(archivo(e.clave, "mini")), 400)

    fun grande(e: Escondida): Bitmap? = abrirImagen(leer(archivo(e.clave, "foto")), 3000)

    private fun abrirImagen(b: ByteArray, lado: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(b))) { d, info, _ ->
            val mayor = max(info.size.width, info.size.height)
            if (mayor > lado) d.setTargetSampleSize((mayor + lado - 1) / lado)
        }
    } catch (x: Exception) {
        null
    }

    /** Escribe y espera a que esté de verdad en el disco, no solo en la memoria. */
    private fun volcar(uri: Uri, error: String, poner: (OutputStream) -> Unit) =
        checkNotNull(c.contentResolver.openFileDescriptor(uri, "w")) { error }.use { fd ->
            val s = FileOutputStream(fd.fileDescriptor).buffered(1 shl 16)
            poner(s)
            s.flush()
            fd.fileDescriptor.sync()
        }

    /** Devuelve la foto a la galería tal como era y luego la quita de aquí. */
    fun sacar(e: Escondida) = synchronized(candado) {
        val r = c.contentResolver
        val carpeta = e.carpeta.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") }
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, e.nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, e.tipo)
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta ?: "Pictures/Iris/")
            put(MediaStore.MediaColumns.DATE_TAKEN, e.momento)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            r.insert(
                if (e.esVideo) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                valores,
            ),
        ) { "No pude devolver la foto" }
        try {
            // Si el archivo estuviera dañado, descifrar da error y la foto se queda aquí.
            val antes = MessageDigest.getInstance("SHA-256")
            volcar(uri, "No pude devolver la foto") { s ->
                archivo(e.clave, "foto").inputStream().buffered()
                    .use { Cifrado.descifrar(it, DigestOutputStream(s, antes), llave()) }
            }
            val despues = MessageDigest.getInstance("SHA-256")
            checkNotNull(r.openInputStream(conUbicacion(c, uri))).use { vaciar(DigestInputStream(it, despues)) }
            check(antes.digest().contentEquals(despues.digest())) { "No pude devolver la foto" }
            val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(r.update(uri, listo, null, null) == 1) { "No pude devolver la foto" }
        } catch (x: Throwable) {
            r.delete(uri, null, null)
            throw x
        }
        borrar(e.clave)
    }

    /** Para ver un video sin dejar una copia descifrada en el teléfono. */
    fun lector(e: Escondida) = LectorCifrado(RandomAccessFile(archivo(e.clave, "foto"), "r"), llave())

    /**
     * Crea en Descargas un archivo cifrado con la contraseña y lo vuelve a leer entero para
     * comprobarlo. Sirve en otro teléfono: no depende del chip de este.
     */
    fun exportar(contrasena: String, avisar: (String) -> Unit): Int {
        val todas = lista()
        check(todas.isNotEmpty()) { "No hay nada que copiar" }
        check(ilegibles == 0) { "Hay $ilegibles que no se pueden leer. Devuelve las demás a la galería primero" }
        val r = c.contentResolver
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Copia privada ${java.time.LocalDate.now()}.lfcopia")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Iris/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            r.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores),
        ) { "No pude crear la copia" }
        try {
            val antes = MessageDigest.getInstance("SHA-256")
            volcar(uri, "No pude crear la copia") { s ->
                val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
                s.write(MARCA_COPIA)
                s.write(sal)
                val cifrada = SalidaCifrada(s, Cifrado.llaveDe(contrasena, sal, VUELTAS))
                val d = DataOutputStream(DigestOutputStream(cifrada, antes))
                d.writeInt(todas.size)
                todas.forEachIndexed { i, e ->
                    avisar("Copiando ${i + 1} de ${todas.size}…")
                    d.write(paquete(leer(archivo(e.clave, "datos"))))
                    d.write(paquete(leer(archivo(e.clave, "mini"))))
                    lector(e).let {
                        d.writeLong(it.largo)
                        it.cerrar()
                    }
                    archivo(e.clave, "foto").inputStream().buffered().use { Cifrado.descifrar(it, d, llave()) }
                }
                d.flush()
                cifrada.terminar()
            }
            avisar("Comprobando la copia…")
            val despues = MessageDigest.getInstance("SHA-256")
            abrirCopia(uri, contrasena) { vaciar(DigestInputStream(it, despues)) }
            check(antes.digest().contentEquals(despues.digest())) { "La copia no quedó bien. Intenta de nuevo" }
            val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(r.update(uri, listo, null, null) == 1) { "No pude guardar la copia" }
        } catch (x: Throwable) {
            r.delete(uri, null, null)
            throw x
        }
        ultimaCopia = uri
        return todas.size
    }

    var ultimaCopia: Uri? = null
        private set

    private fun paquete(b: ByteArray) = java.nio.ByteBuffer.allocate(4 + b.size).putInt(b.size).put(b).array()

    private fun <T> abrirCopia(uri: Uri, contrasena: String, usar: (InputStream) -> T): T =
        checkNotNull(c.contentResolver.openInputStream(uri)) { "No pude abrir ese archivo" }.buffered(1 shl 16).use { e ->
            val marca = ByteArray(MARCA_COPIA.size)
            val sal = ByteArray(16)
            check(Cifrado.llenar(e, marca) == marca.size && marca.contentEquals(MARCA_COPIA) && Cifrado.llenar(e, sal) == 16) {
                "Ese archivo no es una copia de la carpeta privada"
            }
            usar(EntradaCifrada(e, Cifrado.llaveDe(contrasena, sal, VUELTAS)))
        }

    /** Devuelve cuántas entraron y cuántas ya estaban. */
    fun importar(uri: Uri, contrasena: String, avisar: (String) -> Unit): Pair<Int, Int> = synchronized(candado) {
        val pesa = c.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
        check(dir.usableSpace > pesa + 100_000_000) {
            "No hay espacio para recuperarla: pesa ${android.text.format.Formatter.formatShortFileSize(c, pesa)}. " +
                "La copia está bien; libera espacio e intenta de nuevo"
        }
        // Antes de tocar nada: que sea una copia de verdad y que la contraseña la abra.
        abrirCopia(uri, contrasena) { claro ->
            try {
                DataInputStream(claro).readInt()
            } catch (x: java.io.IOException) {
                throw IllegalStateException("La contraseña no es correcta, o el archivo está dañado")
            }
        }
        val ya = try {
            lista()
        } catch (x: LlavePerdida) {
            empezarAlLado()
            emptyList()
        }
        val sabidas = ya.mapTo(HashSet()) { "${it.nombre}|${it.momento}|${it.peso}" }
        var nuevas = 0
        var repetidas = 0
        abrirCopia(uri, contrasena) { claro ->
            val d = DataInputStream(claro)
            val total = try {
                d.readInt()
            } catch (x: java.io.IOException) {
                throw IllegalStateException("La contraseña no es correcta, o el archivo está dañado")
            }
            try {
                repeat(total) { i ->
                    avisar("Recuperando ${i + 1} de $total…")
                    val datos = ByteArray(d.readInt()).also { d.readFully(it) }
                    val mini = ByteArray(d.readInt()).also { d.readFully(it) }
                    val largo = d.readLong()
                    val clave = UUID.randomUUID().toString()
                    try {
                        val foto = archivo(clave, "foto")
                        escribir(foto) { Cifrado.cifrar(Tramo(d, largo), it, llave()) }
                        check(largoDe(foto) == largo) { "La copia está incompleta" }
                        val j = JSONObject(String(datos))
                        if (sabidas.add("${j.getString("nombre")}|${j.getLong("momento")}|${foto.length()}")) {
                            cifrar(mini, archivo(clave, "mini"))
                            cifrar(datos, archivo(clave, "datos"))
                            nuevas++
                        } else {
                            borrar(clave)
                            repetidas++
                        }
                    } catch (x: Throwable) {
                        borrar(clave)
                        throw x
                    }
                }
            } catch (x: java.io.IOException) {
                // Quedarse sin espacio no significa que la copia esté mal: decirlo podría hacer que la borren.
                throw IllegalStateException(
                    if (dir.usableSpace < 50_000_000) "Se llenó el teléfono y alcancé a recuperar $nuevas. La copia está bien: " +
                        "libera espacio e intenta de nuevo"
                    else "La copia está dañada o no se pudo leer completa. Alcancé a recuperar $nuevas. " +
                        "Si está en la nube, descárgala primero e intenta de nuevo",
                )
            }
        }
        nuevas to repetidas
    }

    /** Sin la llave, la carpeta de antes no se puede usar, pero tampoco se borra: se deja intacta y se abre otra. */
    private fun empezarAlLado() {
        marca = "_${System.currentTimeMillis()}"
        guardada = null
        dir = File(c.filesDir, "privada$marca").apply { mkdirs() }
        check(ajustes.edit().putString("cofre", marca).commit()) { "No pude preparar la carpeta privada" }
    }

    private fun largoDe(f: File) = RandomAccessFile(f, "r").use { LectorCifrado(it, llave()).largo }

    /** Solo los próximos [falta] bytes, sin cerrar la entrada de abajo. */
    private class Tramo(private val e: InputStream, private var falta: Long) : InputStream() {
        override fun read(): Int = if (falta <= 0) -1 else e.read().also { if (it >= 0) falta-- }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (falta <= 0) return -1
            return e.read(b, off, minOf(len.toLong(), falta).toInt()).also { if (it > 0) falta -= it }
        }
    }

    fun borrar(clave: String) {
        listOf("datos", "mini", "foto").forEach { archivo(clave, it).delete() }
    }

    private fun vaciar(e: InputStream) {
        val b = ByteArray(1 shl 16)
        while (e.read(b) >= 0) Unit
    }

    private object Nada : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    companion object {
        /** Uno solo para toda la app: abrir la carpeta no debe barrer lo que otra tarea está escribiendo. */
        private val candado = Any()
        private const val ALIAS = "limpia_privada"
        private const val VUELTAS = 600_000
        private val MARCA_COPIA = "LFCOPIA1".toByteArray()
    }
}
