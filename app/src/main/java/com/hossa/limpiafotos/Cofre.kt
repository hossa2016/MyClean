package com.hossa.limpiafotos

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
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

class Escondida(val clave: String, val nombre: String, val carpeta: String, val momento: Long, val tipo: String, val peso: Long)

/**
 * Fotos cifradas en el espacio interno de la app. La llave de las fotos se guarda envuelta con otra
 * que vive en el chip de seguridad del teléfono y no se puede copiar; por eso al desinstalar se pierden.
 */
class Cofre(private val c: Context) {
    private val dir = File(c.filesDir, "privada").apply { mkdirs() }
    private val archivoLlave = File(dir, "llave")
    private var guardada: SecretKey? = null

    private fun delChip(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(!archivoLlave.exists()) { "El teléfono ya no tiene la llave de estas fotos" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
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

    fun lista(): List<Escondida> {
        // Restos de un guardado que se interrumpió: sin sus datos, la original nunca se borró.
        dir.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }.forEach { it.delete() }
        return dir.listFiles().orEmpty().filter { it.name.endsWith(".datos") }.mapNotNull { f ->
            val clave = f.name.removeSuffix(".datos")
            try {
                val j = JSONObject(String(leer(f)))
                Escondida(
                    clave, j.getString("nombre"), j.getString("carpeta"), j.getLong("momento"), j.getString("tipo"),
                    archivo(clave, "foto").length(),
                )
            } catch (e: Exception) {
                null
            }
        }.sortedByDescending { it.momento }
    }

    /** Cifra, vuelve a leer lo cifrado y compara. Solo si es idéntico cuenta como guardada. */
    fun meter(m: Medio) {
        val clave = UUID.randomUUID().toString()
        val foto = archivo(clave, "foto")
        try {
            val antes = MessageDigest.getInstance("SHA-256")
            checkNotNull(c.contentResolver.openInputStream(m.uri)) { "No pude abrir ${m.nombre}" }.use { e ->
                escribir(foto) { Cifrado.cifrar(DigestInputStream(e, antes), it, llave()) }
            }
            val despues = MessageDigest.getInstance("SHA-256")
            foto.inputStream().buffered().use { Cifrado.descifrar(it, DigestOutputStream(Nada, despues), llave()) }
            check(antes.digest().contentEquals(despues.digest())) { "La copia de ${m.nombre} no quedó igual" }

            val mini = ByteArrayOutputStream()
            Taller.abrir(c, m.uri, 120_000).compress(Bitmap.CompressFormat.JPEG, 80, mini)
            cifrar(mini.toByteArray(), archivo(clave, "mini"))
            val datos = JSONObject().put("nombre", m.nombre).put("carpeta", m.carpeta).put("momento", m.momento)
                .put("tipo", c.contentResolver.getType(m.uri) ?: "image/jpeg")
            // Los datos van de últimos: su presencia significa que todo lo demás está completo.
            cifrar(datos.toString().toByteArray(), archivo(clave, "datos"))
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

    /** Devuelve la foto a la galería tal como era y luego la quita de aquí. */
    fun sacar(e: Escondida) {
        val r = c.contentResolver
        val carpeta = e.carpeta.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") }
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, e.nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, e.tipo)
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta ?: "Pictures/Limpia Fotos/")
            put(MediaStore.MediaColumns.DATE_TAKEN, e.momento)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), valores),
        ) { "No pude devolver la foto" }
        try {
            // Si el archivo estuviera dañado, descifrar da error y la foto se queda aquí.
            val antes = MessageDigest.getInstance("SHA-256")
            checkNotNull(r.openOutputStream(uri)) { "No pude devolver la foto" }.use { s ->
                archivo(e.clave, "foto").inputStream().buffered()
                    .use { Cifrado.descifrar(it, DigestOutputStream(s, antes), llave()) }
            }
            val despues = MessageDigest.getInstance("SHA-256")
            checkNotNull(r.openInputStream(uri)).use { vaciar(DigestInputStream(it, despues)) }
            check(antes.digest().contentEquals(despues.digest())) { "No pude devolver la foto" }
            val listo = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(r.update(uri, listo, null, null) == 1) { "No pude devolver la foto" }
        } catch (x: Throwable) {
            r.delete(uri, null, null)
            throw x
        }
        borrar(e.clave)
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
        private const val ALIAS = "limpia_privada"
    }
}
