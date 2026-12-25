package com.hossa.limpiafotos

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

// Estos controles tienen el mismo nombre que los de Material a propósito: así toda la app usa estos.

/** Degradado de la marca: menta que se va a azul agua. */
@Composable
fun brillo(): List<Color> =
    if (isSystemInDarkTheme()) listOf(Color(0xFFA6F5E3), Color(0xFF5BD9C1), Color(0xFF4DB9DD))
    else listOf(Color(0xFF1FA38F), Color(0xFF0B7565), Color(0xFF0A5F80))

@Composable
private fun Modifier.hundir(toque: MutableInteractionSource): Modifier {
    val hundido by toque.collectIsPressedAsState()
    val escala by animateFloatAsState(
        if (hundido) .94f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "hundir",
    )
    return graphicsLayer {
        scaleX = escala
        scaleY = escala
    }
}

@Composable
private fun Contenido(color: Color, grande: Boolean, contenido: @Composable RowScope.() -> Unit, modifier: Modifier) {
    CompositionLocalProvider(
        LocalContentColor provides color,
        LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(
            fontSize = if (grande) 16.sp else 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        ),
    ) {
        // Más allá de este tamaño el texto ya no cabe en un botón y se parte.
        LetraContenida(1.3f) { Row(
            modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically, content = contenido,
        ) }
    }
}

@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val toque = remember { MutableInteractionSource() }
    val tonos = colors?.containerColor?.let { listOf(lerp(it, Color.White, .28f), it, lerp(it, Color(0xFFE0457B), .30f)) } ?: brillo()
    val fondo = if (enabled) Modifier
        .shadow(14.dp, CircleShape, spotColor = tonos[1], ambientColor = tonos[1])
        .background(Brush.linearGradient(tonos), CircleShape)
        // Reflejo en la mitad de arriba, como una gota.
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = .38f), .5f to Color.Transparent), CircleShape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .75f), Color.White.copy(alpha = .10f))), CircleShape)
    else Modifier.cristal(CircleShape)
    Contenido(
        if (enabled) colors?.contentColor ?: if (isSystemInDarkTheme()) Color(0xFF00352D) else Color.White
        else MaterialTheme.colorScheme.onBackground.copy(alpha = .40f),
        true, content,
        modifier.hundir(toque).then(fondo).clip(CircleShape)
            .clickable(toque, ripple(), enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp).padding(horizontal = 22.dp, vertical = 12.dp),
    )
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val toque = remember { MutableInteractionSource() }
    Contenido(
        (colors?.contentColor ?: MaterialTheme.colorScheme.onBackground).copy(alpha = if (enabled) 1f else .40f),
        true, content,
        modifier.hundir(toque).cristal(CircleShape)
            .clickable(toque, ripple(), enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val toque = remember { MutableInteractionSource() }
    val oscuro = isSystemInDarkTheme()
    val blanco = Color.White
    // La misma cadena de capas en los dos estados: solo cambian los colores.
    val fondo = if (selected) brillo()
    else if (oscuro) listOf(blanco.copy(alpha = .15f), blanco.copy(alpha = .05f))
    else listOf(blanco.copy(alpha = .80f), blanco.copy(alpha = .50f))
    val borde = if (selected) listOf(blanco.copy(alpha = .75f), blanco.copy(alpha = .20f))
    else if (oscuro) listOf(blanco.copy(alpha = .45f), blanco.copy(alpha = .10f))
    else listOf(blanco, Color(0x33809A92))
    Contenido(
        if (selected) if (oscuro) Color(0xFF00352D) else blanco else MaterialTheme.colorScheme.onBackground,
        false, { label() },
        modifier.padding(vertical = 4.dp).hundir(toque).clip(CircleShape)
            .drawBehind {
                drawRect(Brush.linearGradient(fondo))
                val g = 1.dp.toPx()
                drawRoundRect(
                    Brush.verticalGradient(borde), Offset(g / 2, g / 2), Size(size.width - g, size.height - g),
                    CornerRadius(size.height / 2), style = Stroke(g),
                )
            }
            .clickable(toque, ripple(), role = Role.Tab, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Acción secundaria: texto sobre un velo de color, para que se note que se toca. */
@Composable
fun TextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors? = null, content: @Composable RowScope.() -> Unit,
) {
    val toque = remember { MutableInteractionSource() }
    val color = colors?.contentColor ?: MaterialTheme.colorScheme.primary
    Contenido(
        color.copy(alpha = if (enabled) 1f else .35f), false, content,
        modifier.padding(vertical = 4.dp).hundir(toque).clip(CircleShape)
            .drawBehind { if (enabled) drawRect(color.copy(alpha = .13f)) }
            .clickable(toque, ripple(), enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Botón redondo de cristal con icono. */
@Composable
fun BotonIcono(
    icono: ImageVector, descripcion: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, lado: Dp = 46.dp,
) {
    val toque = remember { MutableInteractionSource() }
    Box(
        modifier.size(lado).hundir(toque).cristal(CircleShape)
            .clickable(toque, ripple(), enabled, descripcion, Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icono, descripcion, Modifier.size(lado * .5f),
            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else .30f),
        )
    }
}

/**
 * Control deslizante. Si el rango pasa por cero, el color crece desde el centro y hay un
 * toque de vibración al volver a él.
 */
@Composable
fun Slider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, onValueChangeFinished: (() -> Unit)? = null,
    descripcion: String = "Ajuste",
) {
    val haptica = LocalHapticFeedback.current
    val cambiar by rememberUpdatedState(onValueChange)
    val terminar by rememberUpdatedState(onValueChangeFinished)
    val actual by rememberUpdatedState(value)
    var tomado by remember { mutableStateOf(false) }
    val radio by animateFloatAsState(if (tomado) 15f else 11f, spring(Spring.DampingRatioMediumBouncy), label = "perilla")
    val tonos = brillo()
    val pista = MaterialTheme.colorScheme.onBackground.copy(alpha = .16f)
    val largo = valueRange.endInclusive - valueRange.start
    val cero = if (valueRange.start < 0 && valueRange.endInclusive > 0) -valueRange.start / largo else 0f

    fun desde(x: Float, ancho: Int, margen: Float): Float =
        valueRange.start + ((x - margen) / (ancho - 2 * margen)).coerceIn(0f, 1f) * largo

    Box(
        modifier.fillMaxWidth().heightIn(min = 40.dp)
            .semantics {
                contentDescription = descripcion
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                setProgress {
                    cambiar(it.coerceIn(valueRange))
                    terminar?.invoke()
                    true
                }
            }
            .pointerInput(valueRange) {
                detectTapGestures { p ->
                    cambiar(desde(p.x, size.width, 12.dp.toPx()))
                    terminar?.invoke()
                }
            }
            .pointerInput(valueRange) {
                val margen = 12.dp.toPx()
                var x = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        tomado = true
                        // Se arrastra desde donde está la perilla, sin que salte al dedo.
                        x = margen + (actual - valueRange.start) / largo * (size.width - 2 * margen)
                    },
                    onDragEnd = {
                        tomado = false
                        terminar?.invoke()
                    },
                    onDragCancel = {
                        tomado = false
                        terminar?.invoke()
                    },
                ) { c, d ->
                    c.consume()
                    x += d
                    val antes = actual
                    val v = desde(x, size.width, margen)
                    if (cero > 0 && ((antes < 0 && v >= 0) || (antes > 0 && v <= 0))) {
                        haptica.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    cambiar(v)
                }
            }
            .drawBehind {
                val m = 12.dp.toPx()
                val g = 6.dp.toPx()
                val y = size.height / 2
                val w = size.width - 2 * m
                val px = m + w * ((value - valueRange.start) / largo).coerceIn(0f, 1f)
                val ox = m + w * cero
                val esquina = CornerRadius(g / 2)
                drawRoundRect(pista, Offset(m, y - g / 2), Size(w, g), esquina)
                drawRoundRect(
                    Brush.linearGradient(tonos, Offset(m, y), Offset(m + w, y)),
                    Offset(min(ox, px), y - g / 2), Size(max(px, ox) - min(px, ox), g), esquina,
                )
                if (cero > 0) drawCircle(pista.copy(alpha = .6f), g * .8f, Offset(ox, y))
                val r = radio.dp.toPx()
                drawCircle(
                    Brush.radialGradient(listOf(tonos[1].copy(alpha = .55f), Color.Transparent), Offset(px, y), r * 2),
                    r * 2, Offset(px, y),
                )
                drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFFD5E8E3)), y - r, y + r), r, Offset(px, y))
                drawCircle(tonos[1], r * .34f, Offset(px, y))
            },
    )
}

/** Color que cambia suave al elegir. */
@Composable
fun tinteElegido(si: Boolean): Color {
    val c by animateColorAsState(
        if (si) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tinte",
    )
    return c
}

/**
 * Para etiquetas cortas bajo un icono: respeta la letra grande del teléfono hasta un tope,
 * porque más allá no caben y se cortan.
 */
@Composable
fun LetraContenida(tope: Float = 1.2f, contenido: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, min(d.fontScale, tope)), contenido)
}
