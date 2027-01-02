package com.hossa.limpiafotos

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Iconos de línea propios, todos con el mismo grosor y puntas redondas. */
object Iconos {
    private fun linea(nombre: String, trazo: String) =
        ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).addPath(
            addPathNodes(trazo), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

    val cerrar = linea("cerrar", "M6,6L18,18M18,6L6,18")
    val volver = linea("volver", "M14.5,5L7.5,12L14.5,19")
    val adelante = linea("adelante", "M9.5,5L16.5,12L9.5,19")
    val pausa = linea("pausa", "M9,6V18M15,6V18")
    val musica = linea("musica", "M9,17.5V5.5L19,3.5V15.5M6.5,15A2.5,2.5 0 1 0 6.5,20A2.5,2.5 0 1 0 6.5,15ZM16.5,13A2.5,2.5 0 1 0 16.5,18A2.5,2.5 0 1 0 16.5,13Z")
    val deshacer = linea("deshacer", "M9,14L4,9L9,4M4,9H14A5.5,5.5 0 0 1 14,20H11")
    val rehacer = linea("rehacer", "M15,14L20,9L15,4M20,9H10A5.5,5.5 0 0 0 10,20H13")
    val comparar = linea(
        "comparar", "M12,3V21M9,6H5A1,1 0 0 0 4,7V17A1,1 0 0 0 5,18H9M15,6H19A1,1 0 0 1 20,7V17A1,1 0 0 1 19,18H15",
    )
    val magia = linea(
        "magia", "M11,4L12.9,9.1L18,11L12.9,12.9L11,18L9.1,12.9L4,11L9.1,9.1ZM18.5,15.5V20.5M16,18H21M19,3.5V6.5M17.5,5H20.5",
    )
    val filtros = linea(
        "filtros",
        "M12,3.5A5,5 0 1 0 12,13.5A5,5 0 1 0 12,3.5ZM8,10.5A5,5 0 1 0 8,20.5A5,5 0 1 0 8,10.5Z" +
            "M16,10.5A5,5 0 1 0 16,20.5A5,5 0 1 0 16,10.5Z",
    )
    val ajustar = linea(
        "ajustar",
        "M4,7H12M16.5,7H20M14.2,4.7A2.3,2.3 0 1 0 14.2,9.3A2.3,2.3 0 1 0 14.2,4.7Z" +
            "M4,17H7.5M12,17H20M9.8,14.7A2.3,2.3 0 1 0 9.8,19.3A2.3,2.3 0 1 0 9.8,14.7Z",
    )
    val recortar = linea("recortar", "M7,2.5V17H21.5M2.5,7H17V21.5")
    val borrador = linea(
        "borrador", "M8.5,19.5L4,15A1.5,1.5 0 0 1 4,12.9L12.9,4A1.5,1.5 0 0 1 15,4L20,9A1.5,1.5 0 0 1 20,11.1L11.6,19.5ZM8.5,8.5L15.5,15.5M8.5,19.5H20.5",
    )
    val tapar = linea(
        "tapar",
        "M3.5,3.5L20.5,20.5M10.6,5.6A9.5,9.5 0 0 1 12,5.5C16.8,5.5 20.1,9 21.5,12A15,15 0 0 1 18.8,15.6" +
            "M6.6,7C4.6,8.3 3.3,10.2 2.5,12C3.9,15 7.2,18.5 12,18.5A9.6,9.6 0 0 0 16.6,17.2M9.9,9.9A3,3 0 0 0 14.1,14.1",
    )
    val texto = linea("texto", "M5,7.5V5H19V7.5M12,5V19M9,19H15")
    val lapiz = linea("lapiz", "M4,20L5,16L16.5,4.5A2.1,2.1 0 0 1 19.5,7.5L8,19ZM14.5,6.5L17.5,9.5")
    val luz = linea(
        "luz",
        "M12,8A4,4 0 1 0 12,16A4,4 0 1 0 12,8ZM12,2.5V4.5M12,19.5V21.5M2.5,12H4.5M19.5,12H21.5" +
            "M5.3,5.3L6.7,6.7M17.3,17.3L18.7,18.7M18.7,5.3L17.3,6.7M6.7,17.3L5.3,18.7",
    )
    val contraste = linea(
        "contraste", "M12,3.5A8.5,8.5 0 1 0 12,20.5A8.5,8.5 0 1 0 12,3.5ZM12,3.5V20.5M12,7.5H19M12,12H20.5M12,16.5H19",
    )
    val luna = linea("luna", "M20,14.5A8.5,8.5 0 1 1 9.5,4A7,7 0 0 0 20,14.5Z")
    val nube = linea("nube", "M7,18.5A4.2,4.2 0 0 1 7,10A5.2,5.2 0 0 1 16.8,8.8A4.9,4.9 0 0 1 17,18.5Z")
    val gota = linea("gota", "M12,3C16,7.5 18,10.5 18,13.5A6,6 0 0 1 6,13.5C6,10.5 8,7.5 12,3Z")
    val calor = linea("calor", "M14,14.3V5A2,2 0 0 0 10,5V14.3A4,4 0 1 0 14,14.3ZM12,9V17")
    val nitidez = linea("nitidez", "M12,4L21,19.5H3ZM12,4V19.5M12,9.5L15.5,19.5")
    val bordes = linea(
        "bordes",
        "M6,4H18A2,2 0 0 1 20,6V18A2,2 0 0 1 18,20H6A2,2 0 0 1 4,18V6A2,2 0 0 1 6,4ZM12,8A4,4 0 1 0 12,16A4,4 0 1 0 12,8Z",
    )
    val olas = linea(
        "olas", "M3,7.5C6,4.5 9,10.5 12,7.5C15,4.5 18,10.5 21,7.5M3,12.5C6,9.5 9,15.5 12,12.5C15,9.5 18,15.5 21,12.5M3,17.5C6,14.5 9,20.5 12,17.5C15,14.5 18,20.5 21,17.5",
    )
    val girar = linea("girar", "M19.8,13A8,8 0 1 1 17.6,6.3M20,3V7.5H15.5")
    val espejo = linea("espejo", "M12,3V21M9,7V17H3.5ZM15,7V17H20.5Z")
    val subir = linea("subir", "M12,19V5M6,11L12,5L18,11")
    val bajar = linea("bajar", "M12,5V19M6,13L12,19L18,13")
    val camara = linea("camara", "M4,8H7.5L9,5.5H15L16.5,8H20A1.2,1.2 0 0 1 21.2,9.2V17.8A1.2,1.2 0 0 1 20,19H4A1.2,1.2 0 0 1 2.8,17.8V9.2A1.2,1.2 0 0 1 4,8ZM12,9.8A3.6,3.6 0 1 0 12,17A3.6,3.6 0 1 0 12,9.8Z")
    val linterna = linea("linterna", "M13,2.5L5,13.5H11L10,21.5L19,10H13Z")
    val galeria = linea("galeria", "M5,4H19A1.5,1.5 0 0 1 20.5,5.5V18.5A1.5,1.5 0 0 1 19,20H5A1.5,1.5 0 0 1 3.5,18.5V5.5A1.5,1.5 0 0 1 5,4ZM3.5,16.5L8.5,11.5L14,17L16.5,14.5L20.5,18M15.5,7.5A1.4,1.4 0 1 0 15.5,10.3A1.4,1.4 0 1 0 15.5,7.5Z")
    val reloj = linea("reloj", "M12,3.5A8.5,8.5 0 1 0 12,20.5A8.5,8.5 0 1 0 12,3.5ZM12,7.5V12L15,14")
    val copiar = linea("copiar", "M9,8.5H18.5A1,1 0 0 1 19.5,9.5V19.5A1,1 0 0 1 18.5,20.5H9A1,1 0 0 1 8,19.5V9.5A1,1 0 0 1 9,8.5ZM8,15.5H5.5A1,1 0 0 1 4.5,14.5V4.5A1,1 0 0 1 5.5,3.5H15A1,1 0 0 1 16,4.5V8.5")
    val listo = linea("listo", "M5,12.5L10,17.5L19.5,7")
    val ver = linea("ver", "M2.5,12C5,7.5 8.3,5.5 12,5.5C15.7,5.5 19,7.5 21.5,12C19,16.5 15.7,18.5 12,18.5C8.3,18.5 5,16.5 2.5,12ZM12,9A3,3 0 1 0 12,15A3,3 0 1 0 12,9Z")
    val qr = linea("qr", "M4,4H9.5V9.5H4ZM14.5,4H20V9.5H14.5ZM4,14.5H9.5V20H4ZM14.5,14.5H17V17H14.5ZM20,14.5V17M17.5,20H20M14.5,20V19.5")
    val rejilla = linea("rejilla", "M4,4H11V13H4ZM14,4H20V9H14ZM14,12H20V20H14ZM4,16H11V20H4Z")
    val documento = linea("documento", "M6,3.5H14L18.5,8V20.5H6ZM14,3.5V8H18.5M9,12.5H15.5M9,16H15.5")
    val tijeras = linea("tijeras", "M7,4.5A2.5,2.5 0 1 0 7,9.5A2.5,2.5 0 1 0 7,4.5ZM7,14.5A2.5,2.5 0 1 0 7,19.5A2.5,2.5 0 1 0 7,14.5ZM9,8.5L20,17M9,15.5L20,7")
    val candado = linea("candado", "M6,10.5H18V20H6ZM8.5,10.5V7.5A3.5,3.5 0 0 1 15.5,7.5V10.5M12,14V16.5")
    val video = linea("video", "M3.5,6.5H15V17.5H3.5ZM15,10.5L20.5,7.5V16.5L15,13.5Z")
    val comprimir = linea("comprimir", "M12,3V9M9,6.5L12,9.5L15,6.5M12,21V15M9,17.5L12,14.5L15,17.5M4,12H20")
    val chat = linea("chat", "M12,4A8,8 0 0 1 12,20A8.5,8.5 0 0 1 8,19L4,20L5,16.2A8,8 0 0 1 12,4ZM8.5,11H15.5M8.5,14H13")
    val apps = linea("apps", "M4.5,4.5H10V10H4.5ZM14,4.5H19.5V10H14ZM4.5,14H10V19.5H4.5ZM14,14H19.5V19.5H14Z")
    val carpeta = linea("carpeta", "M3.5,6H9.5L11.5,8.5H20.5V19H3.5Z")
    val mapa = linea("mapa", "M4,4H20V20H4ZM12,4V20M12,11H20M4,14.5H12")
    val bateria = linea("bateria", "M3,7.5H18.5V16.5H3ZM21,10.5V13.5M11.5,9L9,12.3H12.5L10.5,15")
    val campana = linea("campana", "M6,16.5V11A6,6 0 0 1 18,11V16.5L19.5,18H4.5ZM10,20.5H14")
    val telefono = linea("telefono", "M7,3H17V21H7ZM10.5,18H13.5")
    val deslizar = linea("deslizar", "M8,5H16V19H8ZM5,9L2.5,12L5,15M19,9L21.5,12L19,15")
    val estrella = linea("estrella", "M12,4L14.4,9.2L20,9.8L15.8,13.6L17,19.2L12,16.3L7,19.2L8.2,13.6L4,9.8L9.6,9.2Z")
    val enviar = linea("enviar", "M12,15V4M8,7.5L12,3.5L16,7.5M6,11H4.5V20H19.5V11H18")
    val casilla = linea("casilla", "M4.5,4.5H19.5V19.5H4.5ZM8,12L11,15L16.5,9")
    val reproducir = linea("reproducir", "M8.5,5.5V18.5L19,12Z")
    val casillaVacia = linea("casillaVacia", "M4.5,4.5H19.5V19.5H4.5Z")
    val puntos = linea("puntos", "M6,12H6.01M12,12H12.01M18,12H18.01")
    val mas = linea("mas", "M12,5V19M5,12H19")
    val basura = linea("basura", "M4.5,7H19.5M9.5,7V4.5H14.5V7M6.5,7L7.3,19.5H16.7L17.5,7M10.5,10.5V16M13.5,10.5V16")
    val ojeras = linea("ojeras", "M3,10C5.5,6.5 8.5,5 12,5C15.5,5 18.5,6.5 21,10C18.5,13.5 15.5,15 12,15C8.5,15 5.5,13.5 3,10ZM12,8.2A1.8,1.8 0 1 0 12,11.8A1.8,1.8 0 1 0 12,8.2ZM6.5,18C9.5,20 14.5,20 17.5,18")
    val zona = linea("zona", "M12,4C16.5,4 20,7 20,11C20,15.5 16,20 11,20C6.5,20 4,17 4,13.5C4,8.5 7.5,4 12,4ZM12,8.5A3.3,3.3 0 1 0 12,15.1A3.3,3.3 0 1 0 12,8.5Z")
    val destello = linea("destello", "M12,3C12.6,8.5 15.5,11.4 21,12C15.5,12.6 12.6,15.5 12,21C11.4,15.5 8.5,12.6 3,12C8.5,11.4 11.4,8.5 12,3Z")
    val paleta = linea("paleta", "M12,3.5A8.5,8.5 0 0 0 12,20.5C13.6,20.5 14,19.3 13.4,18.2C12.7,16.8 13.6,15.5 15.2,15.5H17.5A3,3 0 0 0 20.5,12.5C20.5,7.5 16.7,3.5 12,3.5ZM8,11H8.01M10.5,7.8H10.51M15,8.5H15.01")
    val persona = linea("persona", "M12,4A4,4 0 1 0 12,12A4,4 0 1 0 12,4ZM4.5,20.5C5,16.8 8,14.8 12,14.8C16,14.8 19,16.8 19.5,20.5")
    val sonrisa = linea("sonrisa", "M12,3.5A8.5,8.5 0 1 0 12,20.5A8.5,8.5 0 1 0 12,3.5ZM8.5,14C9.3,15.6 10.5,16.4 12,16.4C13.5,16.4 14.7,15.6 15.5,14M9,9.5H9.01M15,9.5H15.01")
    val quitar = linea("quitar", "M9,9L15,15M15,9L9,15M12,3.5A8.5,8.5 0 0 1 15.5,4.3M18.7,6.8A8.5,8.5 0 0 1 20.4,11M20,15A8.5,8.5 0 0 1 17,19M13,20.5A8.5,8.5 0 0 1 8,19.5M5,16.8A8.5,8.5 0 0 1 3.5,12.5M4.2,8.5A8.5,8.5 0 0 1 8,4.5")
    val grano = linea("grano", "M6,6H6.01M12,5H12.01M18,7H18.01M8.5,10.5H8.51M14.5,11H14.51M19,13H19.01M5,14.5H5.01M11,15.5H11.01M16,17.5H16.01M7.5,19H7.51M12.5,20H12.51")
    val prisma = linea("prisma", "M12,4.5L19.5,18H4.5ZM2,14L8,11.8M15.5,11L22,8.5M16.5,13.5L22,13.5")
    val diente = linea("diente", "M7,4C9,4 10.5,5 12,5C13.5,5 15,4 17,4C19.5,4 20.5,6.5 20,9.5C19.3,13.5 18,20 16,20C14,20 14.5,14.5 12,14.5C9.5,14.5 10,20 8,20C6,20 4.7,13.5 4,9.5C3.5,6.5 4.5,4 7,4Z")
    val labios = linea("labios", "M2.5,12C6,8.5 8.5,7 10,7C11,7 11.5,7.8 12,7.8C12.5,7.8 13,7 14,7C15.5,7 18,8.5 21.5,12C18.5,16 15.5,17.5 12,17.5C8.5,17.5 5.5,16 2.5,12ZM2.5,12H21.5")
    val fondo = linea("fondo", "M5.5,6H18.5A2,2 0 0 1 20.5,8V16A2,2 0 0 1 18.5,18H5.5A2,2 0 0 1 3.5,16V8A2,2 0 0 1 5.5,6ZM9,15L12,9L15,15M10,13H14")
}
