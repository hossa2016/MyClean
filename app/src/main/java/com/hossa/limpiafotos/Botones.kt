package com.hossa.limpiafotos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.indication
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
private val menta = listOf(Color(0xFFA6F5E3), Color(0xFF5BD9C1), Color(0xFF4DB9DD))
val sobreMenta = Color(0xFF00352D)

fun brillo(): List<Color> = menta

/** Coral, siempre y solo para lo que quita algo. */
@Composable
fun rojo(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
)

@Composable
fun textoRojo(): ButtonColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)

/** El mismo botón en toda la app para mandar algo a la papelera o borrarlo. */
@Composable
fun BotonBorrar(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Button(onClick, modifier, enabled, rojo()) {
        Icon(Iconos.basura, null, Modifier.size(22.dp))
        Text(texto, maxLines = 1)
    }

/** Oscurece hacia abajo para que un botón se lea sobre la lista que pasa por detrás. */
fun Modifier.veloAbajo(): Modifier = background(
    Brush.verticalGradient(0f to Color.Transparent, .11f to Color.Black.copy(alpha = .93f), 1f to Color.Black.copy(alpha = .96f)),
)

/** Los márgenes de [this], pero solo el de abajo: para que una lista llegue hasta el borde. */
@Composable
fun PaddingValues.alFondo(lados: Dp = 0.dp, arriba: Dp = 0.dp): PaddingValues =
    PaddingValues(start = lados, end = lados, top = arriba, bottom = calculateBottomPadding() + 12.dp)

fun PaddingValues.soloArriba(): PaddingValues = PaddingValues(top = calculateTopPadding())

/** Barra de abajo con lo elegido: la cantidad va en su propia línea para que nunca se corte. */
@Composable
fun BarraElegidas(cuantas: String, botones: @Composable RowScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().veloAbajo().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(
        cuantas, Modifier.fillMaxWidth(), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), content = botones)
}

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
        if (enabled) colors?.contentColor ?: sobreMenta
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
    val blanco = Color.White
    // La misma cadena de capas en los dos estados: solo cambian los colores.
    val fondo = if (selected) brillo()
    else listOf(blanco.copy(alpha = .15f), blanco.copy(alpha = .05f))
    val borde = if (selected) listOf(blanco.copy(alpha = .75f), blanco.copy(alpha = .20f))
    else listOf(blanco.copy(alpha = .45f), blanco.copy(alpha = .10f))
    Contenido(
        if (selected) sobreMenta else MaterialTheme.colorScheme.onBackground,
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
            .selectable(selected, toque, ripple(), role = Role.Tab, onClick = onClick)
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
    enabled: Boolean = true, lado: Dp = 48.dp,
) {
    val toque = remember { MutableInteractionSource() }
    // Aunque se dibuje más chico, el dedo tiene siempre al menos 48 dp.
    Box(
        modifier.size(max(lado.value, 48f).dp)
            .clickable(toque, null, enabled, descripcion, Role.Button, onClick = onClick)
            .padding(max(0f, (48f - lado.value) / 2).dp)
            .hundir(toque).cristal(CircleShape).indication(toque, ripple()),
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

/** Qué trabajo se perdería si la pantalla cambiara ahora mismo; null = nada. */
object SinGuardar {
    var que by mutableStateOf<String?>(null)
}

/** Mientras [si], salir de aquí por un atajo, el widget o «Compartir» pregunta primero. */
@Composable
fun AvisarSiSale(que: String, si: Boolean) = DisposableEffect(que, si) {
    if (si) SinGuardar.que = que
    onDispose { if (SinGuardar.que == que) SinGuardar.que = null }
}

/** Diálogo de cristal. Mismo nombre que el de Material, para que toda la app use este. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit, modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null, title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null, desplazar: Boolean = true,
) = Dialog(onDismissRequest) {
    val forma = RoundedCornerShape(30.dp)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            modifier.fillMaxWidth().clip(forma).background(Color(0xFF0B1110))
                .background(Brush.radialGradient(listOf(Tonos.fotos.copy(alpha = .28f), Color.Transparent), Offset.Zero, 700f))
                .cristal(forma).padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 18.dp),
        ) {
            if (title != null) CompositionLocalProvider(
                LocalTextStyle provides MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            ) { title() }
            if (text != null) Box(
                Modifier.weight(1f, fill = false).padding(top = 12.dp)
                    .then(if (desplazar) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            ) { CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge) { text() } }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

/** Avisos de toda la app. Van arriba, para no tapar los botones, y duran según lo que haya que leer. */
object Avisos {
    var texto by mutableStateOf<String?>(null)
        private set

    fun mostrar(t: String) {
        texto = null
        texto = t
    }

    fun cerrar() {
        texto = null
    }
}

@Composable
fun CapaAvisos(modifier: Modifier) {
    val t = Avisos.texto
    var ultimo by remember { mutableStateOf("") }
    LaunchedEffect(t) {
        if (t == null) return@LaunchedEffect
        ultimo = t
        kotlinx.coroutines.delay(3000L + t.length * 70L)
        Avisos.cerrar()
    }
    AnimatedVisibility(t != null, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        Text(
            t ?: ultimo,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2121A18)).cristal(RoundedCornerShape(22.dp))
                .clickable(onClickLabel = "Cerrar aviso") { Avisos.cerrar() }
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 18.dp, vertical = 14.dp),
            color = Color.White, fontWeight = FontWeight.Medium,
        )
    }
}

/** Menú con el mismo cristal de los diálogos. */
@Composable
fun Menu(abierto: Boolean, cerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = DropdownMenu(
    abierto, cerrar, shape = RoundedCornerShape(22.dp), containerColor = Color(0xFF16201D),
    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .18f)), content = contenido,
)

/** Para encontrar una foto sin recorrerlas todas: los álbumes que tienen más, primero los de siempre. */
@Composable
fun porAlbum(fotos: List<Medio>, antes: Modifier = Modifier): Pair<List<Medio>, @Composable () -> Unit> {
    var album by rememberSaveable { mutableStateOf<String?>(null) }
    val grupos = remember(fotos) {
        fotos.groupBy {
            when {
                it.esCaptura -> "Capturas"
                it.carpeta.startsWith("DCIM/Camera") -> "Cámara"
                "WhatsApp" in it.carpeta -> "WhatsApp"
                else -> it.carpeta.trimEnd('/').substringAfterLast('/').ifEmpty { "Otras" }
            }
        }
    }
    val lista = album?.let { grupos[it] } ?: fotos
    return lista to {
        if (grupos.size > 1) Row(
            antes.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(album == null, { album = null }, { Text("Todas") })
            grupos.entries.sortedBy { (k, v) -> listOf("Cámara", "WhatsApp", "Capturas").indexOf(k).let { if (it >= 0) it - 1_000_000 else -v.size } }
                .take(12).forEach { (k, v) -> FilterChip(album == k, { album = k }, { Text("$k · ${v.size}") }) }
        }
    }
}

/** Texto con flecha que abre una lista para elegir. */
@Composable
fun Desplegable(texto: String, opciones: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    var abierto by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { abierto = true }) {
            Text(texto, maxLines = 1)
            Icon(Icons.Filled.ArrowDropDown, "Elegir")
        }
        Menu(abierto, { abierto = false }) {
            opciones.forEach { (t, hacer) ->
                DropdownMenuItem({ Text(t) }, {
                    abierto = false
                    hacer()
                })
            }
        }
    }
}

fun cuantos(n: Int, uno: String, varios: String) = if (n == 1) "1 $uno" else "$n $varios"
