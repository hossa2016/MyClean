package com.hossa.limpiafotos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlin.math.roundToInt

/** Busca caras y personas dentro del teléfono. Los dos buscadores esperan la foto derecha, por eso van los [giros]. */
object Caras {
    private fun derecha(b: Bitmap, giros: Int): Pair<Bitmap, Matrix> {
        val q = encuadrar(b.width, b.height, Edicion(giros = giros), false)
        if (giros == 0) return b to q.matriz
        val s = Bitmap.createBitmap(q.ancho.roundToInt(), q.alto.roundToInt(), Bitmap.Config.ARGB_8888)
        Canvas(s).drawBitmap(b, q.matriz, Paint(Paint.FILTER_BITMAP_FLAG))
        return s to q.matriz
    }

    fun buscar(b: Bitmap, giros: Int): List<Cara> {
        val (foto, m) = derecha(b, giros)
        val vuelta = Matrix().also { m.invert(it) }
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL).build(),
        )
        try {
            return Tasks.await(detector.process(InputImage.fromBitmap(foto, 0))).mapNotNull { aCara(it, vuelta, b.width, b.height) }
        } finally {
            detector.close()
        }
    }

    private fun aCara(f: Face, vuelta: Matrix, w: Int, h: Int): Cara? {
        fun puntos(t: Int) = f.getContour(t)?.points.orEmpty()
        fun fracciones(p: List<android.graphics.PointF>): FloatArray {
            val v = FloatArray(p.size * 2) { if (it % 2 == 0) p[it / 2].x else p[it / 2].y }
            vuelta.mapPoints(v)
            return FloatArray(v.size) { if (it % 2 == 0) v[it] / w else v[it] / h }
        }
        val ovalo = puntos(FaceContour.FACE)
        if (ovalo.size < 8) return null
        fun cerrar(arriba: Int, abajo: Int) = fracciones(puntos(arriba) + puntos(abajo).sortedByDescending { it.x })
        return Cara(
            fracciones(ovalo),
            listOf(FaceContour.LEFT_EYE, FaceContour.RIGHT_EYE).map { fracciones(puntos(it)) },
            listOf(
                cerrar(FaceContour.LEFT_EYEBROW_TOP, FaceContour.LEFT_EYEBROW_BOTTOM),
                cerrar(FaceContour.RIGHT_EYEBROW_TOP, FaceContour.RIGHT_EYEBROW_BOTTOM),
            ),
            cerrarLabios(f, FaceContour.UPPER_LIP_TOP, FaceContour.LOWER_LIP_BOTTOM, ::fracciones),
            cerrarLabios(f, FaceContour.UPPER_LIP_BOTTOM, FaceContour.LOWER_LIP_TOP, ::fracciones),
        )
    }

    /** Un contorno de ida por arriba y de vuelta por abajo, sin importar en qué orden vengan los puntos. */
    private fun cerrarLabios(f: Face, arriba: Int, abajo: Int, aFracciones: (List<android.graphics.PointF>) -> FloatArray): FloatArray {
        val a = f.getContour(arriba)?.points.orEmpty().sortedBy { it.x }
        val b = f.getContour(abajo)?.points.orEmpty().sortedByDescending { it.x }
        return aFracciones(a + b)
    }

    fun persona(b: Bitmap, giros: Int): Mascara {
        val guia = Taller.plano(b, Mascara.LADO)
        val (foto, m) = derecha(b, giros)
        val cliente = Segmentation.getClient(
            SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).enableRawSizeMask().build(),
        )
        try {
            val r = Tasks.await(cliente.process(InputImage.fromBitmap(foto, 0)))
            val rw = r.width
            val rh = r.height
            val datos = r.buffer.apply { rewind() }.asFloatBuffer()
            val cruda = FloatArray(rw * rh) { datos.get(it) }
            if (giros == 0) return Mascara.ajustar(cruda, rw, rh, guia)
            // De vuelta a como está guardada la foto.
            val lado = 256
            val v = FloatArray(2)
            val girada = FloatArray(lado * lado) { i ->
                v[0] = (i % lado + .5f) / lado * b.width
                v[1] = (i / lado + .5f) / lado * b.height
                m.mapPoints(v)
                bilineal(
                    cruda, rw, rh, (v[0] / foto.width * rw - .5f).coerceIn(0f, rw - 1f), (v[1] / foto.height * rh - .5f).coerceIn(0f, rh - 1f),
                )
            }
            return Mascara.ajustar(girada, lado, lado, guia)
        } finally {
            cliente.close()
        }
    }
}
