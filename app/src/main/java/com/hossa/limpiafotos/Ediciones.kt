package com.hossa.limpiafotos

import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Una edición con todos sus pasos, para volver a abrirla. La foto original se busca por [original] y se comprueba con [firma]. */
class EdicionGuardada(val original: String, val firma: Long, val nombre: String, val carpeta: String, val momento: Long, val edicion: Edicion)

/**
 * Escribe una edición en un archivo chico. Lo que se pintó va en ocho bits por punto: con eso el borde se ve igual.
 * Si cambia el formato, sube [VERSION] y lo viejo deja de ofrecerse, sin tocar las fotos.
 */
object FormatoEdicion {
    private const val VERSION = 1

    fun escribir(g: EdicionGuardada): ByteArray = ByteArrayOutputStream().also { b ->
        DataOutputStream(GZIPOutputStream(b)).use { s ->
            s.writeInt(VERSION)
            s.writeUTF(g.original)
            s.writeLong(g.firma)
            s.writeUTF(g.nombre)
            s.writeUTF(g.carpeta)
            s.writeLong(g.momento)
            edicion(s, g.edicion)
            s.writeInt(VERSION)
        }
    }.toByteArray()

    /** null si no se entiende o está cortado. */
    fun leer(b: ByteArray): EdicionGuardada? = try {
        DataInputStream(GZIPInputStream(ByteArrayInputStream(b))).use { s ->
            if (s.readInt() != VERSION) null
            else EdicionGuardada(s.readUTF(), s.readLong(), s.readUTF(), s.readUTF(), s.readLong(), edicion(s))
                // Llegar hasta el final hace que GZIP compruebe la suma.
                .takeIf { s.readInt() == VERSION && s.read() == -1 }
        }
    } catch (e: Exception) {
        null
    }

    private fun edicion(s: DataOutputStream, e: Edicion) {
        s.writeBoolean(e.auto != null)
        e.auto?.let { s.reales(it.lista()) }
        s.writeFloat(e.fuerzaAuto)
        s.writeUTF(e.filtro.name)
        s.writeFloat(e.fuerzaFiltro)
        s.reales(e.ajustes.lista())
        s.writeInt(e.giros)
        s.writeBoolean(e.espejo)
        s.writeFloat(e.grados)
        s.marco(e.recorte)
        s.reales((e.colores.tono + e.colores.viveza + e.colores.luz).toFloatArray())
        e.efectos.let { x ->
            s.reales(floatArrayOf(x.claridad, x.neblina, x.ruido, x.resplandor, x.grano, x.fuga, x.prisma, x.enfoque, x.cx, x.cy, x.tamano))
            s.writeBoolean(x.franja)
        }
        s.lista(e.arreglos) { a ->
            when (a) {
                is Retoque -> {
                    writeByte(0)
                    reales(floatArrayOf(a.x, a.y, a.radio, a.dx, a.dy))
                }
                is Borrado -> {
                    writeByte(1)
                    reales(floatArrayOf(a.x0, a.y0, a.x1, a.y1))
                    writeInt(a.w)
                    writeInt(a.h)
                    write(ByteArray(a.hueco.size) { if (a.hueco[it]) 1 else 0 })
                    a.dx.forEach { writeShort(it.toInt()) }
                    a.dy.forEach { writeShort(it.toInt()) }
                }
            }
        }
        s.lista(e.caras) { c ->
            reales(c.ovalo)
            lista(c.ojos) { reales(it) }
            lista(c.cejas) { reales(it) }
            reales(c.labios)
            reales(c.boca)
        }
        e.retrato.let { s.reales(floatArrayOf(it.piel, it.ojeras, it.luz, it.ojos, it.dientes, it.labios)) }
        e.fondo.let { f ->
            s.writeUTF(f.modo.name)
            s.writeFloat(f.fuerza)
            s.writeInt(f.color)
            s.writeUTF(f.foto?.ruta.orEmpty())
            s.mascara(f.mascara)
        }
        s.lista(e.zonas) { z ->
            reales(z.ajustes.lista())
            mascara(z.mascara)
        }
        s.lista(e.tapados) { trazo(it) }
        s.lista(e.trazos) { trazo(it) }
        s.lista(e.letreros) { l ->
            writeInt(l.id)
            writeUTF(l.texto)
            reales(floatArrayOf(l.x, l.y, l.tam))
            writeInt(l.color)
            writeBoolean(l.fondo)
        }
    }

    private fun edicion(s: DataInputStream): Edicion {
        val auto = if (s.readBoolean()) Ajustes.de(s.reales()) else null
        val fuerzaAuto = s.readFloat()
        val filtro = Filtro.valueOf(s.readUTF())
        val fuerzaFiltro = s.readFloat()
        val ajustes = Ajustes.de(s.reales())
        val giros = s.readInt()
        val espejo = s.readBoolean()
        val grados = s.readFloat()
        val recorte = s.reales().let { Marco01(it[0], it[1], it[2], it[3]) }
        val colores = s.reales().toList().let { Colores(it.subList(0, 8), it.subList(8, 16), it.subList(16, 24)) }
        val efectos = s.reales().let { x ->
            Efectos(x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7], s.readBoolean(), x[8], x[9], x[10])
        }
        val arreglos = s.lista<Arreglo> {
            if (readByte().toInt() == 0) reales().let { Retoque(it[0], it[1], it[2], it[3], it[4]) }
            else {
                val m = reales()
                val w = readInt()
                val h = readInt()
                require(w in 1..4096 && h in 1..4096)
                val hueco = ByteArray(w * h).also { readFully(it) }
                Borrado(
                    m[0], m[1], m[2], m[3], w, h, BooleanArray(w * h) { hueco[it] != 0.toByte() },
                    ShortArray(w * h) { readShort() }, ShortArray(w * h) { readShort() },
                )
            }
        }
        val caras = s.lista { Cara(reales(), lista { reales() }, lista { reales() }, reales(), reales()) }
        val retrato = s.reales().let { Retrato(it[0], it[1], it[2], it[3], it[4], it[5]) }
        val fondo = Fondo(
            ModoFondo.valueOf(s.readUTF()), s.readFloat(), s.readInt(), s.readUTF().takeIf { it.isNotEmpty() }?.let { FotoFondo(it) }, s.mascara(),
        )
        val zonas = s.lista {
            val a = Ajustes.de(reales())
            Zona(checkNotNull(mascara()), a)
        }
        val tapados = s.lista { trazo() }
        val trazos = s.lista { trazo() }
        val letreros = s.lista {
            val id = readInt()
            val t = readUTF()
            val p = reales()
            Letrero(id, t, p[0], p[1], p[2], readInt(), readBoolean())
        }
        return Edicion(
            auto, fuerzaAuto, filtro, fuerzaFiltro, ajustes, giros, espejo, grados, recorte, colores, efectos, arreglos, caras, retrato,
            fondo, zonas, tapados, trazos, letreros,
        )
    }

    private fun DataOutputStream.reales(v: FloatArray) {
        writeInt(v.size)
        v.forEach { writeFloat(it) }
    }

    private fun DataInputStream.reales(): FloatArray {
        val n = readInt()
        require(n in 0..100_000)
        return FloatArray(n) { readFloat() }
    }

    private fun DataOutputStream.marco(m: Marco01) = reales(floatArrayOf(m.x0, m.y0, m.x1, m.y1))

    private fun <T> DataOutputStream.lista(l: List<T>, uno: DataOutputStream.(T) -> Unit) {
        writeInt(l.size)
        l.forEach { uno(it) }
    }

    private fun <T> DataInputStream.lista(uno: DataInputStream.() -> T): List<T> {
        val n = readInt()
        require(n in 0..100_000)
        return List(n) { uno() }
    }

    private fun DataOutputStream.trazo(t: Trazo) {
        writeFloat(t.grosor)
        writeInt(t.color)
        writeBoolean(t.lleno)
        reales(FloatArray(t.puntos.size * 2) { if (it % 2 == 0) t.puntos[it / 2].x else t.puntos[it / 2].y })
    }

    private fun DataInputStream.trazo(): Trazo {
        val g = readFloat()
        val c = readInt()
        val l = readBoolean()
        val p = reales()
        return Trazo(List(p.size / 2) { Offset(p[2 * it], p[2 * it + 1]) }, g, c, l)
    }

    private fun DataOutputStream.mascara(m: Mascara?) {
        writeInt(m?.w ?: 0)
        if (m == null) return
        writeInt(m.h)
        write(ByteArray(m.a.size) { (m.a[it] * 255 + .5f).toInt().coerceIn(0, 255).toByte() })
    }

    private fun DataInputStream.mascara(): Mascara? {
        val w = readInt()
        if (w == 0) return null
        val h = readInt()
        require(w in 1..4096 && h in 1..4096)
        val b = ByteArray(w * h).also { readFully(it) }
        return Mascara(w, h, FloatArray(w * h) { (b[it].toInt() and 255) / 255f })
    }
}

/** Dónde se guardan las ediciones: una por copia, y un borrador de la que está abierta. */
object Ediciones {
    private fun dir(c: Context) = File(c.filesDir, "ediciones").apply { mkdirs() }
    private fun de(c: Context, copia: Long) = File(dir(c), "$copia.edicion")
    private fun borrador(c: Context) = File(dir(c), "borrador")

    private fun poner(f: File, g: EdicionGuardada) {
        val t = File(f.path + ".tmp")
        t.writeBytes(FormatoEdicion.escribir(g))
        t.renameTo(f)
    }

    private fun sacar(f: File) = try {
        if (f.exists()) FormatoEdicion.leer(f.readBytes()) else null
    } catch (e: Exception) {
        null
    }

    private fun armar(m: Medio, e: Edicion) = EdicionGuardada(m.uri.toString(), m.firma, m.nombre, m.carpeta, m.momento, e)

    fun guardar(c: Context, copia: Uri, m: Medio, e: Edicion) {
        // Solo sirve si la original está en la galería: lo que llega de otra app desaparece.
        if (m.id > 0) copia.lastPathSegment?.toLongOrNull()?.let { poner(de(c, it), armar(m, e)) }
    }

    fun leer(c: Context, copia: Long) = sacar(de(c, copia))

    fun hay(c: Context, copia: Long) = de(c, copia).exists()

    fun anotarBorrador(c: Context, m: Medio, e: Edicion) {
        if (m.id > 0) poner(borrador(c), armar(m, e))
    }

    fun leerBorrador(c: Context) = sacar(borrador(c))

    fun borrarBorrador(c: Context) {
        borrador(c).delete()
    }

    /** La foto de fondo se copia: el permiso que da el selector se acaba al cerrar la app. */
    fun traerFondo(c: Context, uri: Uri): String {
        val d = File(c.filesDir, "fondos").apply { mkdirs() }
        d.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(30).forEach { it.delete() }
        val f = File(d, java.util.UUID.randomUUID().toString())
        try {
            checkNotNull(c.contentResolver.openInputStream(uri)).use { e -> f.outputStream().use { e.copyTo(it) } }
        } catch (e: Exception) {
            f.delete()
            throw e
        }
        return Uri.fromFile(f).toString()
    }

    /** Olvida las ediciones de copias que ya no existen. */
    fun podar(c: Context, vivos: Set<Long>) {
        dir(c).listFiles().orEmpty().filter { it.name.endsWith(".edicion") }
            .filter { f -> f.name.removeSuffix(".edicion").toLongOrNull().let { it == null || it !in vivos } }.forEach { it.delete() }
    }
}
