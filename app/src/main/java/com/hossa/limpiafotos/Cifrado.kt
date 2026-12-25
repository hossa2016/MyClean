package com.hossa.limpiafotos

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM por bloques. Cada bloque lleva su número y si es el último, así que un archivo
 * cortado, desordenado o alterado da error en vez de mostrar datos malos.
 */
object Cifrado {
    private const val BLOQUE = 256 * 1024
    private const val SELLO = 16
    private val MARCA = byteArrayOf('L'.code.toByte(), 'F'.code.toByte(), 1)

    private fun cifra(modo: Int, llave: SecretKey, base: ByteArray, numero: Int, ultimo: Boolean): Cipher {
        val iv = ByteBuffer.allocate(12).put(base).putInt(numero).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(modo, llave, GCMParameterSpec(SELLO * 8, iv))
            updateAAD(byteArrayOf(if (ultimo) 1 else 0))
        }
    }

    private fun llenar(e: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) {
            val k = e.read(b, n, b.size - n)
            if (k < 0) break
            n += k
        }
        return n
    }

    fun cifrar(entrada: InputStream, salida: OutputStream, llave: SecretKey) {
        val base = ByteArray(8).also { SecureRandom().nextBytes(it) }
        salida.write(MARCA)
        salida.write(base)
        var actual = ByteArray(BLOQUE)
        var otro = ByteArray(BLOQUE)
        var n = llenar(entrada, actual)
        var i = 0
        while (true) {
            val m = if (n == BLOQUE) llenar(entrada, otro) else 0
            val ultimo = m == 0
            salida.write(cifra(Cipher.ENCRYPT_MODE, llave, base, i++, ultimo).doFinal(actual, 0, n))
            if (ultimo) return
            actual = otro.also { otro = actual }
            n = m
        }
    }

    fun descifrar(entrada: InputStream, salida: OutputStream, llave: SecretKey) {
        val cabeza = ByteArray(MARCA.size + 8)
        try {
            DataInputStream(entrada).readFully(cabeza)
        } catch (e: EOFException) {
            throw IOException("Archivo dañado")
        }
        if (!cabeza.copyOf(MARCA.size).contentEquals(MARCA)) throw IOException("Archivo dañado")
        val base = cabeza.copyOfRange(MARCA.size, cabeza.size)
        var actual = ByteArray(BLOQUE + SELLO)
        var otro = ByteArray(BLOQUE + SELLO)
        var n = llenar(entrada, actual)
        var i = 0
        while (true) {
            if (n < SELLO) throw IOException("Archivo dañado")
            val m = if (n == actual.size) llenar(entrada, otro) else 0
            val ultimo = m == 0
            val claro = try {
                cifra(Cipher.DECRYPT_MODE, llave, base, i++, ultimo).doFinal(actual, 0, n)
            } catch (e: Exception) {
                throw IOException("Archivo dañado", e)
            }
            salida.write(claro)
            if (ultimo) return
            actual = otro.also { otro = actual }
            n = m
        }
    }
}
