package com.hossa.limpiafotos

import android.text.format.Formatter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

private val Claro = lightColorScheme(
    primary = Color(0xFF0B6B5D),
    onPrimary = Color.White,
    background = Color(0xFFEFF3F1),
    onBackground = Color(0xFF101614),
    surface = Color(0xFFF7FAF8),
    onSurface = Color(0xFF101614),
    surfaceVariant = Color(0xFFDFE7E3),
    onSurfaceVariant = Color(0xFF46524D),
    surfaceContainer = Color(0xFFF7FAF8),
    surfaceContainerHigh = Color(0xFFF7FAF8),
    secondaryContainer = Color(0xFFBFE8DE),
    onSecondaryContainer = Color(0xFF00201A),
    error = Color(0xFFB8452A),
    onError = Color.White,
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFF6FE0C8),
    onPrimary = Color(0xFF00382F),
    background = Color.Black,
    onBackground = Color(0xFFF1F5F3),
    surface = Color.Black,
    onSurface = Color(0xFFF1F5F3),
    surfaceVariant = Color(0xFF1A2220),
    onSurfaceVariant = Color(0xFFAEBBB6),
    surfaceContainer = Color(0xFF151B19),
    surfaceContainerHigh = Color(0xFF151B19),
    secondaryContainer = Color(0xFF1F5A4F),
    onSecondaryContainer = Color(0xFFD5FFF4),
    error = Color(0xFFFF9C7F),
    onError = Color(0xFF55170A),
)

object Tonos {
    val fotos = Color(0xFF4FD1B8)
    val videos = Color(0xFFFF8F66)
    val apps = Color(0xFF8E9BFF)
}

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (oscuro) Oscuro else Claro) {
        val fondo = MaterialTheme.colorScheme.background
        val fuerza = if (oscuro) 0.30f else 0.38f
        // Luces quietas detrás del cristal: animarlas gastaría batería sin parar.
        Box(
            Modifier.fillMaxSize().background(fondo).drawBehind {
                fun luz(color: Color, x: Float, y: Float, radio: Float) {
                    val centro = Offset(size.width * x, size.height * y)
                    val r = size.width * radio
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = fuerza), Color.Transparent), centro, r),
                        r, centro,
                    )
                }
                luz(Tonos.fotos, 0.05f, 0.10f, 0.85f)
                luz(Tonos.apps, 1.05f, 0.42f, 0.80f)
                luz(Tonos.videos, 0.10f, 0.92f, 0.75f)
            },
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, contenido)
        }
    }
}

/** Cristal: relleno translúcido, borde que brilla arriba y un reflejo suave. */
@Composable
fun Modifier.cristal(forma: Shape = RoundedCornerShape(24.dp)): Modifier {
    val oscuro = isSystemInDarkTheme()
    val relleno = if (oscuro) {
        listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.05f))
    } else {
        listOf(Color.White.copy(alpha = 0.80f), Color.White.copy(alpha = 0.50f))
    }
    val borde = if (oscuro) {
        listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.22f))
    } else {
        listOf(Color.White, Color.White.copy(alpha = 0.35f), Color(0x33809A92))
    }
    return this.clip(forma)
        .background(Brush.linearGradient(relleno))
        .border(1.dp, Brush.linearGradient(borde), forma)
}

@Composable
fun peso(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
fun Apagado(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto, modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

class Parte(val nombre: String, val bytes: Long, val color: Color)

@Composable
fun Anillo(partes: List<Parte>, total: Long, modifier: Modifier, centro: @Composable () -> Unit) {
    val crece = remember { Animatable(0f) }
    LaunchedEffect(total > 0) {
        if (total > 0) crece.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
    }
    val pista = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f)
    Box(
        modifier.aspectRatio(1f).drawBehind {
            val grosor = size.minDimension * 0.085f
            val lado = size.minDimension - grosor
            val esquina = Offset((size.width - lado) / 2, (size.height - lado) / 2)
            drawArc(pista, 0f, 360f, false, esquina, Size(lado, lado), style = Stroke(grosor))
            if (total <= 0) return@drawBehind
            var inicio = -90f
            // Las puntas redondas sobresalen medio grosor por lado: se descuenta en grados.
            val punta = Math.toDegrees(grosor / lado.toDouble()).toFloat()
            for (p in partes) {
                val giro = 360f * p.bytes / total * crece.value
                if (giro > punta + 1f) {
                    drawArc(
                        p.color, inicio + punta / 2 + 0.5f, giro - punta - 1f, false, esquina, Size(lado, lado),
                        style = Stroke(grosor, cap = StrokeCap.Round),
                    )
                } else if (giro > 0.3f) {
                    drawArc(p.color, inicio, giro, false, esquina, Size(lado, lado), style = Stroke(grosor))
                }
                inicio += giro
            }
        },
        contentAlignment = Alignment.Center,
    ) { centro() }
}

@Composable
fun Leyenda(partes: List<Parte>) {
    LetraContenida(1.2f) { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        partes.forEach { p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(p.color, CircleShape))
                    Apagado(p.nombre, Modifier.padding(start = 6.dp))
                }
                Text(peso(p.bytes), fontWeight = FontWeight.SemiBold)
            }
        }
    } }
}

class Barra(val etiqueta: String, val valor: Long, val texto: String)

/** Barras tocables; [elegida] = null significa que cuentan todas. */
@Composable
fun Barras(barras: List<Barra>, elegida: Int?, alto: Dp, color: Color, elegir: ((Int) -> Unit)?) {
    val mayor = max(1L, barras.maxOfOrNull { it.valor } ?: 1L)
    // Con letra más grande el número se corta y pierde la unidad.
    LetraContenida(1f) { Row(Modifier.fillMaxWidth().height(alto), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        barras.forEachIndexed { i, b ->
            val parte by animateFloatAsState(b.valor.toFloat() / mayor, tween(500), label = "barra")
            val viva = elegida == null || elegida == i
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                    .then(if (elegir != null) Modifier.clickable { elegir(i) } else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    b.texto, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                    color = if (viva) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight(parte.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(color.copy(alpha = if (viva) 1f else 0.35f)),
                    )
                }
                Text(b.etiqueta, maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
        }
    } }
}

/** Contador que sube al terminar una limpieza, con toques de vibración. */
@Composable
fun Celebracion(bytes: Long, cerrar: () -> Unit) {
    val haptica = LocalHapticFeedback.current
    val sube = remember(bytes) { Animatable(0f) }
    var listo by remember(bytes) { mutableStateOf(false) }
    LaunchedEffect(bytes) {
        var escalon = 0
        sube.animateTo(1f, tween(1500, easing = FastOutSlowInEasing)) {
            val e = (value * 12).toInt()
            if (e != escalon) {
                escalon = e
                haptica.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        haptica.performHapticFeedback(HapticFeedbackType.LongPress)
        listo = true
    }
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f))
            .clickable(onClick = cerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(270.dp).drawBehind {
                    val g = 14.dp.toPx()
                    val lado = size.minDimension - g
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.35f * sube.value), Color.Transparent)),
                        size.minDimension * 0.75f,
                    )
                    drawArc(
                        color, -90f, 360f * sube.value, false, Offset(g / 2, g / 2), Size(lado, lado),
                        style = Stroke(g, cap = StrokeCap.Round),
                    )
                },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Liberaste", style = MaterialTheme.typography.titleMedium)
                    Text(
                        peso((bytes * sube.value.toDouble()).toLong()),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Apagado(if (listo) "Toca para seguir" else " ")
        }
    }
}
