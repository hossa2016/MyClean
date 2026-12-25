package com.hossa.limpiafotos

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * AES-GCM por bloques. Cada bloque lleva su número y si es el último, así que un archivo
 * cortado, desordenado o alterado da error en vez de mostrar datos malos.
 */
object Cifrado {
    const val BLOQUE = 256 * 1024
    const val SELLO = 16
    internal val MARCA = byteArrayOf('L'.code.toByte(), 'F'.code.toByte(), 1)
    internal val CABEZA = MARCA.size + 8

    internal fun cifra(modo: Int, llave: SecretKey, base: ByteArray, numero: Int, ultimo: Boolean): Cipher {
        val iv = ByteBuffer.allocate(12).put(base).putInt(numero).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(modo, llave, GCMParameterSpec(SELLO * 8, iv))
            updateAAD(byteArrayOf(if (ultimo) 1 else 0))
        }
    }

    internal fun llenar(e: InputStream, b: ByteArray, largo: Int = b.size): Int {
        var n = 0
        while (n < largo) {
            val k = e.read(b, n, largo - n)
            if (k < 0) break
            n += k
        }
        return n
    }

    internal fun leerCabeza(b: ByteArray, n: Int): ByteArray {
        if (n < CABEZA || !b.copyOf(MARCA.size).contentEquals(MARCA)) throw IOException("Archivo dañado")
        return b.copyOfRange(MARCA.size, CABEZA)
    }

    fun cifrar(entrada: InputStream, salida: OutputStream, llave: SecretKey) {
        val s = SalidaCifrada(salida, llave)
        entrada.copyTo(s, 1 shl 16)
        s.terminar()
    }

    fun descifrar(entrada: InputStream, salida: OutputStream, llave: SecretKey) {
        EntradaCifrada(entrada, llave).copyTo(salida, 1 shl 16)
    }

    /** Lento a propósito: así probar contraseñas una por una no es práctico. */
    fun llaveDe(contrasena: String, sal: ByteArray, vueltas: Int): SecretKey {
        val e = PBEKeySpec(contrasena.toCharArray(), sal, vueltas, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(e).encoded, "AES")
    }
}

/** No cierra la salida de abajo. Sin [terminar] el resultado queda inválido, a propósito. */
class SalidaCifrada(private val salida: OutputStream, private val llave: SecretKey) : OutputStream() {
    private val base = ByteArray(8).also { SecureRandom().nextBytes(it) }
    private val b = ByteArray(Cifrado.BLOQUE)
    private var n = 0
    private var i = 0

    init {
        salida.write(Cifrado.MARCA)
        salida.write(base)
    }

    override fun write(v: Int) = write(byteArrayOf(v.toByte()), 0, 1)

    override fun write(d: ByteArray, off: Int, len: Int) {
        var o = off
        var falta = len
        while (falta > 0) {
            // Un bloque lleno solo se suelta cuando llega más: el último debe ir marcado.
            if (n == b.size) soltar(false)
            val k = min(falta, b.size - n)
            d.copyInto(b, n, o, o + k)
            n += k
            o += k
            falta -= k
        }
    }

    private fun soltar(ultimo: Boolean) {
        salida.write(Cifrado.cifra(Cipher.ENCRYPT_MODE, llave, base, i++, ultimo).doFinal(b, 0, n))
        n = 0
    }

    fun terminar() = soltar(true)
}

class EntradaCifrada(private val entrada: InputStream, private val llave: SecretKey) : InputStream() {
    private val base: ByteArray
    private var actual = ByteArray(Cifrado.BLOQUE + Cifrado.SELLO)
    private var otro = ByteArray(Cifrado.BLOQUE + Cifrado.SELLO)
    private var n: Int
    private var i = 0
    private var claro = ByteArray(0)
    private var p = 0
    private var fin = false

    init {
        val c = ByteArray(Cifrado.CABEZA)
        base = Cifrado.leerCabeza(c, Cifrado.llenar(entrada, c))
        n = Cifrado.llenar(entrada, actual)
    }

    private fun siguiente() {
        if (n < Cifrado.SELLO) throw IOException("Archivo dañado")
        val m = if (n == actual.size) Cifrado.llenar(entrada, otro) else 0
        claro = try {
            Cifrado.cifra(Cipher.DECRYPT_MODE, llave, base, i++, m == 0).doFinal(actual, 0, n)
        } catch (e: Exception) {
            throw IOException("Archivo dañado", e)
        }
        p = 0
        fin = m == 0
        actual = otro.also { otro = actual }
        n = m
    }

    override fun read(): Int {
        val b = ByteArray(1)
        return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF
    }

    override fun read(d: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (p == claro.size) {
            if (fin) return -1
            siguiente()
        }
        val k = min(len, claro.size - p)
        claro.copyInto(d, off, p, p + k)
        p += k
        return k
    }
}

/** Lee cualquier parte de un archivo cifrado sin descifrarlo entero: así se ven videos sin dejar copia. */
class LectorCifrado(private val f: RandomAccessFile, private val llave: SecretKey) {
    private val base: ByteArray
    private val bloques: Int
    val largo: Long
    private var numero = -1
    private var claro = ByteArray(0)

    init {
        val c = ByteArray(Cifrado.CABEZA)
        if (f.length() < Cifrado.CABEZA + Cifrado.SELLO) throw IOException("Archivo dañado")
        f.seek(0)
        f.readFully(c)
        base = Cifrado.leerCabeza(c, c.size)
        val util = f.length() - Cifrado.CABEZA
        val entero = (Cifrado.BLOQUE + Cifrado.SELLO).toLong()
        bloques = ((util + entero - 1) / entero).toInt()
        largo = util - bloques.toLong() * Cifrado.SELLO
    }

    fun cerrar() = f.close()

    @Synchronized
    fun leer(pos: Long, d: ByteArray, off: Int, len: Int): Int {
        if (pos >= largo) return -1
        val k = (pos / Cifrado.BLOQUE).toInt()
        if (k != numero) {
            val entero = Cifrado.BLOQUE + Cifrado.SELLO
            val desde = Cifrado.CABEZA + k.toLong() * entero
            val b = ByteArray(min(entero.toLong(), f.length() - desde).toInt())
            f.seek(desde)
            f.readFully(b)
            claro = try {
                Cifrado.cifra(Cipher.DECRYPT_MODE, llave, base, k, k == bloques - 1).doFinal(b)
            } catch (e: Exception) {
                throw IOException("Archivo dañado", e)
            }
            numero = k
        }
        val o = (pos % Cifrado.BLOQUE).toInt()
        val n = min(len, claro.size - o)
        claro.copyInto(d, off, o, o + n)
        return n
    }
}
