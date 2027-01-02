package com.hossa.limpiafotos

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.os.StatFs
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Pantalla {
    Inicio, Duplicadas, Parecidas, Borrosas, Capturas, Videos, Deslizar, Comprimir,
    Papelera, Editar, Collage, Pdf, FotosVideo, Cortar, Privada, Guiada, Escaner, Recuerdos, Archivos, WhatsApp, Mapa, SinUsar, Bateria, Recibido, Repetidos, Varias, FotosLivianas,
}

/** Las tres partes del inicio. */
enum class Seccion { Limpiar, Crear, Telefono }

enum class Orden(val texto: String) {
    Recientes("Recientes"), Antiguas("Antiguas"), Pesadas("Pesadas"), Azar("Al azar")
}

enum class Accion { Papelera, Restaurar, Borrar, Esconder, Mover }

/** Un permiso pendiente de mostrar: Android pide confirmación por cada tanda. */
class Tanda(val accion: Accion, val medios: List<Medio>)

class Modelo(app: Application) : AndroidViewModel(app) {
    private val resolver = app.contentResolver
    private val ajustes = app.getSharedPreferences("limpia", Context.MODE_PRIVATE)
    private val cache = CacheHuellas(app)
    val compresor = Compresor.de(app)

    /** Una edición que se vuelve a abrir con sus pasos. */
    class Reabierta(val edicion: Edicion, val sinGuardar: Boolean)

    var reabierta: Reabierta? = null

    /** Lo que se estaba editando cuando Android cerró la app. */
    var borrador by mutableStateOf<Pair<Medio, Edicion>?>(null)

    /** La original de esa edición, si sigue igual en la galería. */
    fun originalDe(g: EdicionGuardada): Medio? = medios.firstOrNull { it.uri.toString() == g.original && it.firma == g.firma }

    private var borradorVisto = false

    private suspend fun mirarEdiciones() {
        if (borradorVisto || medios.isEmpty()) return
        borradorVisto = true
        // Las de la papelera se pueden restaurar. Con acceso a unas pocas fotos no se sabe cuáles existen.
        val vivos = (medios + papelera).mapTo(HashSet()) { it.id }
        val verTodo = getApplication<Application>().let { a ->
            (if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE)
                .let { a.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        }
        val g = withContext(Dispatchers.IO) {
            if (verTodo) Ediciones.podar(getApplication(), vivos)
            Ediciones.leerBorrador(getApplication())
        } ?: return
        val m = originalDe(g)
        if (m != null && editando == null) borrador = m to g.edicion else withContext(Dispatchers.IO) { Ediciones.borrarBorrador(getApplication()) }
    }

    /** Un video que no alcanzó a terminar porque Android cerró la app. */
    var interrumpido by mutableStateOf<String?>(null)

    var pantalla by mutableStateOf(Pantalla.Inicio)
    var seccion by mutableStateOf(Seccion.Limpiar)
    var editando by mutableStateOf<Medio?>(null)
    var cortandoVideo by mutableStateOf<Medio?>(null)

    /** Lo que mandó otra app con «Compartir»; null = todavía abriéndolo. */
    var recibidos by mutableStateOf<List<Medio>?>(null)
        private set
    var paraPdf: List<Medio> = emptyList()
    var paraCollage: List<Medio> = emptyList()

    private var abriendo: Job? = null

    fun recibir(uris: List<android.net.Uri>) {
        val anterior = abriendo
        recibidos = null
        editando = null
        cortandoVideo = null
        pantalla = Pantalla.Recibido
        regreso = Pantalla.Inicio
        abriendo = viewModelScope.launch {
            // Uno a la vez: si no, el segundo pedido borraría los archivos del primero.
            anterior?.cancelAndJoin()
            // Siempre al día: la foto que se comparte puede ser de hace un segundo.
            refrescar(siCambio = true)
            val r = withContext(Dispatchers.IO) { Recibidos.abrir(getApplication(), uris, medios) { isActive } }
            if (r.size < uris.size) mensaje = if (r.isEmpty()) "No pude abrir lo que compartiste" else "Abrí ${r.size} de ${uris.size}"
            recibidos = r
        }
    }

    /** Lo que pidió un atajo, el widget u otra app mientras había algo sin guardar. */
    var porAbrir by mutableStateOf<(() -> Unit)?>(null)

    fun conCuidado(abrir: () -> Unit) {
        if (SinGuardar.que != null) porAbrir = abrir else abrir()
    }

    // Carpeta privada: null = cerrada
    val cofre by lazy { Cofre(app) }
    var escondidas by mutableStateOf<List<Escondida>?>(null)
        private set
    var trabajoCofre by mutableStateOf<String?>(null)
        private set
    var cargado by mutableStateOf(false)
        private set
    var medios by mutableStateOf<List<Medio>>(emptyList())
        private set
    /** Lo que muestra el inicio, ya contado y ordenado fuera del hilo de la pantalla. */
    var resumen by mutableStateOf(Resumen())
        private set
    var papelera by mutableStateOf<List<Medio>>(emptyList())
        private set
    var duplicadas by mutableStateOf<List<List<Medio>>>(emptyList())
        private set
    var parecidas by mutableStateOf<List<List<Medio>>>(emptyList())
        private set

    /** De la más borrosa a la menos. */
    var borrosas by mutableStateOf<List<Medio>>(emptyList())
        private set

    /** null = no se está analizando; si no, avance de 0 a 1. */
    var avance by mutableStateOf<Float?>(null)
        private set
    /** Cálculo de lo que falta en un análisis largo; 0 = no vale la pena decirlo. */
    var faltaMinutos by mutableStateOf(0)
        private set
    var analizado by mutableStateOf(false)
        private set

    var marcadas by mutableStateOf<Map<Pantalla, Set<Long>>>(emptyMap())
        private set
    var espacioTotal by mutableStateOf(0L)
        private set
    var espacioLibre by mutableStateOf(0L)
        private set
    var mensaje by mutableStateOf<String?>(null)

    /** Bytes de la última limpieza, para la animación; null = nada que mostrar. */
    var liberado by mutableStateOf<Long?>(null)

    /** Mes («2026-12») a bytes liberados. */
    var historialMeses by mutableStateOf(
        ajustes.getString("meses", "").orEmpty().split(',').mapNotNull { t ->
            val p = t.split('=')
            p.getOrNull(1)?.toLongOrNull()?.let { p[0] to it }
        }.toMap(),
    )
        private set
    var recordar by mutableStateOf(ajustes.getBoolean("recordar", false))
        private set
    private var borradoEnTandas = 0L

    // Modo deslizar
    var orden by mutableStateOf(Orden.Recientes)
    private val semilla = System.nanoTime()
    private val libreta = Libreta(java.io.File(app.filesDir, "conservadas.txt"))
    var conservadas by mutableStateOf(
        libreta.leer() + ajustes.getString("conservadas", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() },
    )
        private set
    var historial by mutableStateOf<List<Long>>(emptyList())
        private set

    private val tandas = ArrayDeque<Tanda>()
    private var enCurso: Tanda? = null
    private var analisis: Job? = null
    private var yaAnalizadas: Map<Long, Long> = emptyMap()
    private val turno = Mutex()

    /** Copias a las que la persona les quitó la marca: ningún análisis se la vuelve a poner. */
    private var guardar: Set<Long> =
        ajustes.getString("guardar", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toSet()

    private fun respetar(ids: Set<Long>) {
        if (ids == guardar) return
        guardar = ids
        ajustes.edit().putString("guardar", ids.joinToString(",")).apply()
    }

    /** Lo marcado en Deslizar que quedó de la vez pasada, hasta que se lee la galería. */
    private var porRecordar: Set<String> = ajustes.getStringSet("deslizar", null).orEmpty().toSet()

    fun marcadasEn(p: Pantalla): Set<Long> = marcadas[p].orEmpty()

    private fun marcar(p: Pantalla, ids: Set<Long>) {
        marcadas = marcadas + (p to ids)
        if (p == Pantalla.Deslizar) recordarDeslizar(ids)
    }

    private var anotando: Job? = null

    /**
     * Android puede cerrar la app a mitad de la revisión: lo ya decidido no se pierde. Con miles de fotos hacerlo en
     * cada gesto daría tirones, así que se junta lo de un momento y se anota fuera de la pantalla.
     */
    private fun recordarDeslizar(ids: Set<Long>) {
        val lista = medios
        anotando?.cancel()
        anotando = viewModelScope.launch {
            kotlinx.coroutines.delay(250)
            withContext(Dispatchers.Default) {
                val claves: Set<String> = if (ids.isEmpty()) emptySet()
                else lista.filter { it.id in ids }.mapTo(HashSet()) { Marcas.recordar(it.id, it.peso, it.modificado) }
                ajustes.edit().putStringSet("deslizar", claves).apply()
            }
        }
    }

    // ---------- Lectura y análisis ----------

    fun recargar() {
        viewModelScope.launch {
            refrescar(siCambio = true)
            mirarEdiciones()
            if (!analizado) recuperarAnalisis()
            val hayNuevas = medios.any { yaAnalizadas[it.id] != it.firma }
            if (avance == null && (!analizado || hayNuevas)) analizar()
        }
    }

    private var firma: String? = null

    /** Cambia con cualquier cambio de la galería. Con acceso parcial no sirve, y entonces es null. */
    private fun firmaGaleria(): String? = try {
        val c = getApplication<Application>()
        val todo = if (android.os.Build.VERSION.SDK_INT >= 33) listOf(
            android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO,
        ) else listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        if (todo.any { c.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }) null
        else MediaStore.getExternalVolumeNames(c).sorted()
            .joinToString { "$it:${MediaStore.getVersion(c, it)}:${MediaStore.getGeneration(c, it)}" } +
            // Los recuerdos cambian con el día, y la papelera de archivos necesita su permiso.
            java.time.LocalDate.now() + android.os.Environment.isExternalStorageManager()
    } catch (e: Exception) {
        null
    }

    /** [siCambio]: no vuelve a leer miles de fotos si la galería está igual que la última vez. */
    private suspend fun refrescar(siCambio: Boolean = false) = turno.withLock {
        try {
            val nueva = withContext(Dispatchers.IO) { firmaGaleria() }
            if (siCambio && cargado && nueva != null && nueva == firma) {
                medirEspacio()
                return@withLock
            }
            val (vivos, borrados) = withContext(Dispatchers.IO) {
                Biblioteca.leer(resolver) to Biblioteca.leer(resolver, papelera = true).sortedByDescending { it.peso }
            }
            firma = nueva
            resumen = withContext(Dispatchers.Default) { Resumen.de(vivos) }
            medios = vivos
            papelera = borrados
        } catch (e: SecurityException) {
            firma = null
            resumen = Resumen()
            medios = emptyList()
            papelera = emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Un tropiezo de la galería: se queda lo último que se leyó.
        }
        if (porRecordar.isNotEmpty() && medios.isNotEmpty()) {
            val antes = porRecordar
            porRecordar = emptySet()
            val ids = medios.filter { Marcas.recordar(it.id, it.peso, it.modificado) in antes }.mapTo(HashSet()) { it.id }
            marcar(Pantalla.Deslizar, marcadasEn(Pantalla.Deslizar) + ids)
        }
        leerTirados()
        medirEspacio()
        podar()
        cargado = true
    }

    // ---------- Resultado guardado: al abrir no hay que comparar todo de nuevo ----------

    private val archivoAnalisis = java.io.File(app.filesDir, "analisis.txt")

    private suspend fun recuperarAnalisis() {
        val vivos = medios
        if (vivos.isEmpty()) return
        val r = withContext(Dispatchers.IO) {
            try {
                AnalisisGuardado.leer(archivoAnalisis.readText(), MediaStore.getVersion(getApplication()))
            } catch (e: Exception) {
                null
            }
        } ?: return
        val porId = vivos.associateBy { it.id }
        fun medios(ids: List<Long>) = ids.mapNotNull { id -> porId[id]?.takeIf { it.firma == r.todas[id] } }
        duplicadas = r.exactas.map(::medios)
        parecidas = r.parecidas.map(::medios).filterNot { descartado(it) }
        borrosas = medios(r.borrosas)
        yaAnalizadas = r.todas
        analizado = true
        marcarSobrantes()
        podar()
    }

    private fun marcarSobrantes() = marcar(
        Pantalla.Duplicadas,
        Marcas.sobrantes(
            duplicadas.map { g -> g.map { it.id } },
            duplicadas.flatten().filter { it.favorita }.mapTo(HashSet()) { it.id }, guardar,
        ),
    )

    private suspend fun guardarAnalisis() {
        val r = AnalisisGuardado(
            yaAnalizadas, duplicadas.map { g -> g.map { it.id } }, parecidas.map { g -> g.map { it.id } }, borrosas.map { it.id },
        )
        withContext(Dispatchers.IO) {
            try {
                val t = java.io.File(archivoAnalisis.path + ".tmp")
                t.writeText(r.texto(MediaStore.getVersion(getApplication())))
                t.renameTo(archivoAnalisis)
            } catch (e: Exception) {
                // Sin esto la próxima vez solo tarda más en abrir.
            }
        }
    }

    private fun medirEspacio() {
        val s = StatFs(getApplication<Application>().filesDir.path)
        espacioTotal = s.totalBytes
        espacioLibre = s.availableBytes
    }

    /** Videos que ya tienen su versión liviana en la galería: original a copia. */
    var pares by mutableStateOf<Map<Long, Long>>(emptyMap())
        private set

    private fun leerPares(vivos: Set<Long>) {
        val porId = medios.filter { it.esVideo }.associateBy { it.id }
        pares = ajustes.getStringSet("pares", null).orEmpty().mapNotNull { t ->
            val p = t.split(':').mapNotNull { it.toLongOrNull() }
            if (p.size == 3 && porId[p[0]]?.firma == p[1] && p[2] in vivos) p[0] to p[2] else null
        }.toMap()
    }

    /** Quita de grupos y marcas todo lo que ya no existe, sin dejar un grupo exacto entero marcado. */
    private fun podar() {
        val vivos = medios.mapTo(HashSet()) { it.id }
        val enPapelera = papelera.mapTo(HashSet()) { it.id }
        // No basta con que exista: si otra app la cambió por dentro, ya no es una copia ni se le parece.
        val ahora = medios.associateBy { it.id }
        fun igual(m: Medio) = ahora[m.id]?.takeIf { it.firma == m.firma }
        duplicadas = duplicadas.map { g -> g.mapNotNull(::igual) }.filter { it.size > 1 }
        borrosas = borrosas.mapNotNull(::igual)
        parecidas = parecidas.map { g -> g.mapNotNull(::igual) }.filter { it.size > 1 }
        val enParecidas = parecidas.flatten().mapTo(HashSet()) { it.id }
        val enBorrosas = borrosas.mapTo(HashSet()) { it.id }
        leerPares(vivos)
        val exactas = duplicadas.flatten().mapTo(HashSet()) { it.id }
        // El aviso semanal no debe contar copias que ya se borraron.
        if (analizado) ajustes.edit().putLong("copias", duplicadas.sumOf { g -> g.drop(1).sumOf { it.peso } }).apply()
        val antesDeslizar = marcadasEn(Pantalla.Deslizar)
        marcadas = marcadas.mapValues { (p, ids) ->
            when (p) {
                Pantalla.Papelera -> ids.filterTo(HashSet()) { it in enPapelera }
                Pantalla.Duplicadas -> Parecido.dejarUna(
                    duplicadas.map { g -> g.map { it.id } },
                    ids.filterTo(HashSet()) { it in exactas },
                )
                // Un original solo se ofrece para borrar mientras su versión liviana siga en la galería.
                Pantalla.Comprimir -> {
                    val conCopia = compresor.resultados.filter { x -> x.nueva in vivos }.mapTo(HashSet()) { it.original.id } + pares.keys
                    ids.filterTo(HashSet()) { it in vivos && it in conCopia }
                }
                Pantalla.FotosLivianas -> {
                    val conCopia = compresor.loteHecho?.copias.orEmpty().filter { it.second in vivos }.mapTo(HashSet()) { it.first.id }
                    ids.filterTo(HashSet()) { it in vivos && it in conCopia }
                }
                // Lo que ya no se ve en su lista tampoco puede seguir marcado a escondidas.
                Pantalla.Parecidas -> ids.filterTo(HashSet()) { it in enParecidas }
                Pantalla.Borrosas -> ids.filterTo(HashSet()) { it in enBorrosas }
                else -> ids.filterTo(HashSet()) { it in vivos }
            }
        }
        historial = historial.filter { it in vivos }
        if (medios.isNotEmpty() && mudanzas.keys.any { it !in vivos }) anotarMudanzas(mudanzas.filterKeys { it in vivos })
        if (medios.isNotEmpty() && antesDeslizar != marcadasEn(Pantalla.Deslizar)) recordarDeslizar(marcadasEn(Pantalla.Deslizar))
    }

    fun analizar() {
        analisis?.cancel()
        val lista = medios
        analisis = viewModelScope.launch {
            avance = 0f
            try {
                val grupos = withContext(Dispatchers.IO) { buscarExactas(lista) { avance = it * 0.2f } }
                duplicadas = grupos
                marcarSobrantes()

                // De cada copia exacta solo se compara una, para no repetir grupos.
                val sobrantes = grupos.flatMap { it.drop(1) }.mapTo(HashSet()) { it.id }
                val fotos = lista.filter { !it.esVideo && !it.esCaptura && it.id !in sobrantes &&
                        // Una copia editada no compite con su original.
                        Taller.MARCA !in it.nombre && LIVIANA !in it.nombre }
                ajustes.edit().putLong("copias", grupos.sumOf { g -> g.drop(1).sumOf { it.peso } }).apply()
                val huellas = withContext(Dispatchers.IO) {
                    calcularHuellas(fotos) { avance = 0.2f + it * 0.75f }
                }
                val ids = withContext(Dispatchers.Default) { Parecido.agrupar(huellas) { isActive } }
                val porId = fotos.associateBy { it.id }
                val malas = huellas.filter { it.nitidez < LIMITE_BORROSA }.mapTo(HashSet()) { it.id }
                parecidas = ids
                    .map { g ->
                        // Una borrosa nunca es la sugerida si hay otra nítida.
                        g.mapNotNull { porId[it] }.sortedWith(mejorPrimero).sortedBy { it.id in malas }
                    }
                    .filterNot { g -> descartado(g) }
                    .sortedByDescending { g -> g.maxOf { it.momento } }
                borrosas = huellas.filter { it.nitidez < LIMITE_BORROSA }
                    .sortedBy { it.nitidez }.mapNotNull { porId[it.id] }
                yaAnalizadas = lista.associate { it.id to it.firma }
                analizado = true
                podar()
                guardarAnalisis()
            } finally {
                // Si se canceló para empezar otro análisis, el avance ya es del nuevo.
                if (analisis == null || analisis === coroutineContext[Job]) {
                    avance = null
                    faltaMinutos = 0
                }
            }
        }
    }

    private suspend fun buscarExactas(lista: List<Medio>, avisar: (Float) -> Unit): List<List<Medio>> =
        coroutineScope {
            // Solo pueden ser copias exactas los archivos que pesan lo mismo.
            val candidatos = lista.filter { it.peso > 0 }.groupBy { it.peso }.values.filter { it.size > 1 }
            val salida = mutableListOf<List<Medio>>()
            // Lo ya leído en análisis anteriores no se vuelve a leer.
            val sabidos = CacheResumenes.cargar(getApplication())
            val nuevos = HashMap<String, String>()
            var leido = 0L
            candidatos.forEachIndexed { i, mismos ->
                ensureActive()
                fun clave(m: Medio) = "${m.id}:${m.modificado}:${m.peso}"
                // Primero solo el principio y el final: casi siempre basta para saber que son distintos.
                val iguales = mismos.groupBy { m ->
                    val k = "m" + clave(m)
                    (sabidos[k] ?: Biblioteca.muestra(resolver, m))?.also { nuevos[k] = it }
                }.filter { (k, g) -> k != null && g.size > 1 }.values
                for (posibles in iguales) posibles.groupBy { m ->
                    val k = clave(m)
                    (sabidos[k] ?: Biblioteca.resumen(resolver, m) { isActive }?.also { leido += m.peso })?.also { nuevos[k] = it }
                }.forEach { (resumen, g) ->
                    if (resumen != null && g.size > 1) salida += g.sortedWith(mejorPrimero)
                }
                if (leido > 500_000_000) {
                    // Si Android cierra la app a la mitad, esto ya no se repite.
                    CacheResumenes.guardar(getApplication(), sabidos + nuevos)
                    leido = 0
                }
                avisar((i + 1f) / candidatos.size)
            }
            CacheResumenes.guardar(getApplication(), nuevos)
            salida.sortedByDescending { g -> g.first().peso * (g.size - 1) }
        }

    private suspend fun calcularHuellas(fotos: List<Medio>, avisar: (Float) -> Unit): List<Huella> =
        coroutineScope {
            val listas = cache.cargar(fotos)
            val faltan = fotos.filter { it.id !in listas }
            // Seis a la vez sin esperarse entre sí: una foto lenta no detiene a las demás.
            val inicio = System.nanoTime()
            val salida = kotlinx.coroutines.channels.Channel<Huella?>(64)
            val siguiente = java.util.concurrent.atomic.AtomicInteger()
            repeat(6) {
                launch {
                    while (true) {
                        val m = faltan.getOrNull(siguiente.getAndIncrement()) ?: break
                        salida.send(Biblioteca.huella(resolver, m))
                    }
                }
            }
            for (n in 1..faltan.size) {
                salida.receive()?.let { listas[it.id] = it }
                if (n % 16 == 0 || n == faltan.size) {
                    avisar(n.toFloat() / faltan.size)
                    val seg = (System.nanoTime() - inicio) / 1_000_000_000L
                    if (n >= 200 && seg > 5) faltaMinutos = ((faltan.size - n) * seg / n / 60).toInt() + 1
                }
                if (n % 2500 == 0) cache.guardar(fotos, listas)
            }
            faltaMinutos = 0
            if (faltan.isNotEmpty()) cache.guardar(fotos, listas)
            listas.values.toList()
        }

    // ---------- Grupos descartados ----------

    private var descartadas: List<Set<Long>> = ajustes.getString("descartadas", "").orEmpty().split(';')
        .map { g -> g.split(',').mapNotNull { it.toLongOrNull() }.toSet() }.filter { it.isNotEmpty() }

    /** Si al grupo le llega una foto nueva, vuelve a salir. */
    private fun descartado(g: List<Medio>) = descartadas.any { d -> g.all { it.id in d } }

    fun noSonParecidas(g: List<Medio>) {
        descartadas = descartadas + setOf(g.mapTo(HashSet()) { it.id })
        ajustes.edit().putString("descartadas", descartadas.joinToString(";") { it.joinToString(",") }).apply()
        marcar(Pantalla.Parecidas, marcadasEn(Pantalla.Parecidas) - g.map { it.id }.toSet())
        parecidas = parecidas.filterNot { descartado(it) }
    }

    // ---------- Papelera de archivos ----------

    private val papeleraArchivos by lazy { PapeleraArchivos(raices(app)) }
    var archivosTirados by mutableStateOf<List<EnPapelera>>(emptyList())
        private set

    private suspend fun leerTirados() {
        archivosTirados = if (!android.os.Environment.isExternalStorageManager()) emptyList()
        else withContext(Dispatchers.IO) {
            papeleraArchivos.vigentes(System.currentTimeMillis())
        }
    }

    /** Devuelve cuántos no se pudieron mover. */
    suspend fun tirar(lista: List<Archivo>): Int {
        val malos = withContext(Dispatchers.IO) {
            lista.count { !papeleraArchivos.mover(java.io.File(it.ruta), System.currentTimeMillis()) }
        }
        refrescar()
        val bien = lista.size - malos
        if (bien > 0) mensaje = "$bien en la papelera. Vacíala para liberar el espacio."
        return malos
    }

    fun restaurarArchivos(lista: List<EnPapelera>) {
        viewModelScope.launch {
            val vueltos = withContext(Dispatchers.IO) { lista.mapNotNull { papeleraArchivos.restaurar(it) } }
            // Para que las fotos y videos vuelvan a salir en la galería.
            android.media.MediaScannerConnection.scanFile(
                getApplication(), vueltos.map { it.path }.toTypedArray(), null, null,
            )
            mensaje = "${vueltos.size} de vuelta en su carpeta"
            refrescar()
        }
    }

    fun borrarArchivos(lista: List<EnPapelera>) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                lista.sumOf { e -> e.peso.let { p -> if (papeleraArchivos.borrar(e)) p else 0L } }
            }
            refrescar()
            anotarLiberado(bytes)
        }
    }

    // ---------- Limpieza guiada ----------

    var pasoGuia by mutableStateOf(0)

    /** Lo liberado desde que empezó este recorrido. */
    var liberadoGuia by mutableStateOf(0L)
        private set

    var vioWhatsApp by mutableStateOf(false)

    fun empezarGuia() {
        vioWhatsApp = false
        liberadoGuia = 0
        pasoGuia = 0
    }


    /** A dónde vuelve la flecha: normalmente al inicio, o a la limpieza guiada si se vino de ahí. */
    private var regreso = Pantalla.Inicio

    fun visitar(p: Pantalla, desde: Pantalla) {
        regreso = desde
        pantalla = p
    }

    fun atras() {
        // Lo que mandó otra app no se queda en el teléfono más de lo necesario.
        if (pantalla == Pantalla.Recibido && !compresor.trabajando) viewModelScope.launch(Dispatchers.IO) {
            Recibidos.limpiar(getApplication())
            SinUbicacion.limpiarViejas(getApplication())
        }
        pantalla = if (pantalla == regreso) Pantalla.Inicio else regreso
        regreso = Pantalla.Inicio
    }

    // ---------- Orden de las listas ----------

    private var criterios by mutableStateOf<Map<Pantalla, Criterio>>(
        Pantalla.entries.mapNotNull { p ->
            val guardado = ajustes.getString("orden_${p.name}", null)
            Criterio.entries.firstOrNull { it.name == guardado }?.let { p to it }
        }.toMap(),
    )

    fun criterio(p: Pantalla): Criterio = criterios[p] ?: when (p) {
        Pantalla.Capturas -> Criterio.Antiguas
        Pantalla.Parecidas -> Criterio.Recientes
        Pantalla.Borrosas -> Criterio.Borrosas
        else -> Criterio.Pesadas
    }

    fun ordenarPor(p: Pantalla, c: Criterio) {
        criterios = criterios + (p to c)
        ajustes.edit().putString("orden_${p.name}", c.name).apply()
    }

    // ---------- Marcas ----------

    fun alternar(p: Pantalla, m: Medio) {
        val ids = marcadasEn(p)
        if (m.id in ids) {
            marcar(p, ids - m.id)
            if (p == Pantalla.Duplicadas) respetar(guardar + m.id)
            return
        }
        val nuevas = ids + m.id
        if (p == Pantalla.Duplicadas) {
            val grupo = duplicadas.firstOrNull { g -> g.any { it.id == m.id } }
            if (grupo != null && grupo.all { it.id in nuevas }) {
                mensaje = "Tiene que quedar al menos una copia"
                return
            }
        }
        marcar(p, nuevas)
        if (p == Pantalla.Duplicadas) respetar(guardar - m.id)
    }

    fun marcarTodas(p: Pantalla, lista: List<Medio>) = marcar(p, lista.mapTo(HashSet()) { it.id })

    /** Vuelve a marcar todas las copias que sobran, incluso las que antes se decidió guardar. */
    fun marcarCopias() {
        respetar(guardar - duplicadas.flatten().map { it.id }.toSet())
        marcarSobrantes()
    }

    fun dejarMarcadas(p: Pantalla, visibles: List<Medio>) {
        val ids = visibles.mapTo(HashSet()) { it.id }
        marcar(p, marcadasEn(p).filterTo(HashSet()) { it in ids })
    }

    fun desmarcarTodas(p: Pantalla) {
        if (p == Pantalla.Duplicadas) respetar(guardar + marcadasEn(p))
        marcar(p, emptySet())
    }

    fun marcarPerdedoras(grupo: List<Medio>, perdedoras: Set<Long>) = marcar(
        Pantalla.Parecidas, Marcas.trasComparar(marcadasEn(Pantalla.Parecidas), grupo.map { it.id }, perdedoras),
    )

    fun marcarMenosLaMejor(grupo: List<Medio>) {
        val ids = marcadasEn(Pantalla.Parecidas) - grupo.first().id
        marcar(Pantalla.Parecidas, ids + grupo.drop(1).map { it.id })
    }

    // ---------- Modo deslizar ----------

    /** Todas las fotos en el orden elegido; lo ya decidido se salta al mostrarla. */
    fun enOrden(): List<Medio> {
        val fotos = medios.filter { !it.esVideo && enGrupo(it) }
        return when (orden) {
            Orden.Recientes -> fotos.sortedByDescending { it.momento }
            Orden.Antiguas -> fotos.sortedBy { it.momento }
            Orden.Pesadas -> fotos.sortedByDescending { it.peso }
            Orden.Azar -> fotos.sortedBy { (it.id * 6364136223846793005L) xor semilla }
        }
    }

    /** Qué fotos se revisan: «todas», «capturas», «whatsapp» o un mes como «2026-11». */
    var grupo by mutableStateOf("todas")
        private set

    fun elegirGrupo(g: String) {
        grupo = g
        historial = emptyList()
    }

    private fun enGrupo(m: Medio) = when (grupo) {
        "todas" -> true
        "capturas" -> m.esCaptura
        "whatsapp" -> m.carpeta.contains("WhatsApp")
        else -> mesDe(m) == grupo
    }

    private fun mesDe(m: Medio) =
        java.time.YearMonth.from(java.time.Instant.ofEpochMilli(m.momento).atZone(java.time.ZoneId.systemDefault())).toString()

    /** Clave y nombre de cada grupo que tiene fotos; los meses, del más reciente al más viejo. */
    fun grupos(): List<Pair<String, String>> {
        val fotos = medios.filter { !it.esVideo }
        val es = java.util.Locale("es")
        val meses = fotos.groupingBy { mesDe(it) }.eachCount().toSortedMap(reverseOrder()).map { (k, n) ->
            val m = java.time.YearMonth.parse(k)
            k to "${m.month.getDisplayName(java.time.format.TextStyle.FULL, es).replaceFirstChar { it.uppercase() }} ${m.year} · $n"
        }
        return listOf("todas" to "Todas") +
            listOfNotNull(
                fotos.count { it.esCaptura }.let { if (it > 0) "capturas" to "Capturas · $it" else null },
                fotos.count { it.carpeta.contains("WhatsApp") }.let { if (it > 0) "whatsapp" to "WhatsApp · $it" else null },
            ) + meses
    }

    fun porRevisar(lista: List<Medio> = medios): Int {
        val fuera = marcadasEn(Pantalla.Deslizar) + mudanzas.keys
        return lista.count { !it.esVideo && it.id !in conservadas && it.id !in fuera }
    }

    /** A qué carpeta se va cada foto. Se mueven todas juntas, para que Android pregunte una sola vez. */
    var mudanzas by mutableStateOf<Map<Long, String>>(
        ajustes.getStringSet("mudanzas", null).orEmpty().mapNotNull { t ->
            t.split('|', limit = 2).let { p -> p[0].toLongOrNull()?.let { id -> p.getOrNull(1)?.let { id to it } } }
        }.toMap(),
    )
        private set

    /** Las últimas carpetas usadas, para tenerlas a un toque. */
    var ultimasCarpetas by mutableStateOf<List<String>>(emptyList())
        private set

    private fun anotarMudanzas(m: Map<Long, String>) {
        mudanzas = m
        ajustes.edit().putStringSet("mudanzas", m.entries.mapTo(HashSet()) { "${it.key}|${it.value}" }).apply()
    }

    fun mudar(m: Medio, carpeta: String) {
        anotarMudanzas(mudanzas + (m.id to carpeta))
        ultimasCarpetas = (listOf(carpeta) + ultimasCarpetas).distinct().take(3)
        historial = historial + m.id
    }

    private suspend fun moverYa(lista: List<Medio>): Int {
        val destinos = mudanzas
        val bien = withContext(Dispatchers.IO) {
            lista.filter { m ->
                val a = destinos[m.id] ?: return@filter false
                try {
                    resolver.update(m.uri, android.content.ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, a) }, null, null) == 1
                } catch (e: Exception) {
                    false
                }
            }
        }
        anotarMudanzas(destinos - lista.map { it.id }.toSet())
        conservadas = conservadas + bien.map { it.id }
        bien.forEach { libreta.poner(it.id) }
        return bien.size
    }

    fun decidir(m: Medio, borrar: Boolean) {
        if (borrar) marcar(Pantalla.Deslizar, marcadasEn(Pantalla.Deslizar) + m.id)
        else {
            conservadas = conservadas + m.id
            libreta.poner(m.id)
        }
        historial = historial + m.id
    }

    fun deshacer() {
        val id = historial.lastOrNull() ?: return
        historial = historial.dropLast(1)
        if (id in mudanzas) {
            anotarMudanzas(mudanzas - id)
            return
        }
        marcar(Pantalla.Deslizar, marcadasEn(Pantalla.Deslizar) - id)
        conservadas = conservadas - id
        libreta.quitar(id)
    }

    fun repasarTodo() {
        historial = emptyList()
        conservadas = if (grupo == "todas") emptySet() else conservadas - enOrden().map { it.id }.toSet()
        libreta.guardar(conservadas)
    }

    // ---------- Papelera ----------

    /**
     * Vuelve a leer la biblioteca antes de pedir la confirmación: si otra app borró
     * mientras tanto la copia que se iba a conservar, podar() desmarca una.
     */
    fun preparar(p: Pantalla, accion: Accion, lanzar: (PendingIntent) -> Unit) {
        if (enCurso != null || preparando) return
        preparando = true
        viewModelScope.launch {
            try {
                val antes = marcadasEn(p).size
                refrescar()
                val ids = if (accion == Accion.Mover) mudanzas.keys else marcadasEn(p)
                val origen = if (p == Pantalla.Papelera) papelera else medios
                val elegidas = origen.filter { it.id in ids }
                if (elegidas.isEmpty()) {
                    mensaje = if (p == Pantalla.Comprimir && antes > 0) "La copia liviana ya no está, así que dejé el original"
                    else "No hay nada marcado"
                    return@launch
                }
                tandas.clear()
                borradoEnTandas = 0
                elegidas.chunked(500).forEach { tandas.add(Tanda(accion, it)) }
                siguiente(lanzar)
            } finally {
                preparando = false
            }
        }
    }

    /** true entre el toque y la pregunta de Android, para que un doble toque no lo pida dos veces. */
    var preparando by mutableStateOf(false)
        private set

    private fun siguiente(lanzar: (PendingIntent) -> Unit) {
        val t = tandas.removeFirstOrNull()
        enCurso = t
        if (t == null) return
        val uris = t.medios.map { it.uri }
        try {
            lanzar(
                when (t.accion) {
                    Accion.Papelera -> MediaStore.createTrashRequest(resolver, uris, true)
                    Accion.Restaurar -> MediaStore.createTrashRequest(resolver, uris, false)
                    Accion.Mover -> MediaStore.createWriteRequest(resolver, uris)
                    Accion.Borrar, Accion.Esconder -> MediaStore.createDeleteRequest(resolver, uris)
                },
            )
        } catch (e: Exception) {
            enCurso = null
            tandas.clear()
            mensaje = "Android no permitió la operación. Intenta con menos a la vez"
        }
    }

    fun respuesta(aceptada: Boolean, lanzar: (PendingIntent) -> Unit) {
        val t = enCurso
        enCurso = null
        if (!aceptada || t == null) {
            tandas.clear()
            celebrarTandas()
            if (t?.accion == Accion.Esconder) {
                mensaje = "Hay copia en la carpeta privada, pero las originales siguen en la galería"
            }
            return
        }
        viewModelScope.launch {
            if (t.accion == Accion.Borrar) borradoEnTandas += t.medios.sumOf { it.peso - ahorroPendiente(it) }
            // Lo que se rescata de la papelera es porque se quiere conservar.
            if (t.accion == Accion.Restaurar) respetar(guardar + t.medios.map { it.id })
            val movidas = if (t.accion == Accion.Mover) moverYa(t.medios) else 0
            refrescar()
            mensaje = when (t.accion) {
                Accion.Mover -> if (movidas == t.medios.size) "$movidas en su carpeta" else "$movidas de ${t.medios.size} en su carpeta. Las demás siguen donde estaban"
                Accion.Papelera -> "${t.medios.size} en la papelera. Vacíala para liberar el espacio."
                Accion.Restaurar -> "${t.medios.size} restauradas"
                Accion.Borrar -> null
                Accion.Esconder -> "${t.medios.size} en la carpeta privada" + otrasCopias.let {
                    if (it == 0) "" else if (it == 1) ". Ojo: queda 1 copia o versión editada en la galería"
                    else ". Ojo: quedan $it copias o versiones editadas en la galería"
                }
            }
            if (t.accion == Accion.Esconder && pantalla == Pantalla.Recibido) atras()
            siguiente(lanzar)
            if (enCurso == null) {
                celebrarTandas()
                if (t.accion == Accion.Restaurar) analizar()
            }
        }
    }

    private fun celebrarTandas() {
        if (borradoEnTandas > 0) anotarLiberado(borradoEnTandas)
        borradoEnTandas = 0
    }

    // ---------- Carpeta privada ----------

    var ilegibles by mutableStateOf(0)
        private set

    /** Por qué no abrió; se queda a la vista, porque un aviso que se va solo puede asustar. */
    var falloCofre by mutableStateOf<String?>(null)
        private set

    /** Cambia cada vez que se cierra: lo que se empezó a abrir antes ya no vale. */
    private var sesionCofre = 0
    private var otrasCopias = 0

    /** Lo que entró en la última copia de seguridad. */
    var conCopia by mutableStateOf<Set<String>>(ajustes.getStringSet("copia_claves", null).orEmpty().toSet())
        private set
    var fechaCopia by mutableStateOf(ajustes.getLong("copia_fecha", 0))
        private set

    /** Dónde quedó la última copia, y si ya se mandó a algún lugar fuera del teléfono. */
    var copiaHecha by mutableStateOf(ajustes.getString("copia_uri", null)?.let(android.net.Uri::parse))
        private set
    var copiaEnviada by mutableStateOf(ajustes.getBoolean("copia_confirmada", false))
        private set
    var ofrecerEnvio by mutableStateOf(false)

    fun enviarCopia(c: Context) {
        ofrecerEnvio = false
        val u = copiaHecha ?: return
        compartir(c, u, "application/octet-stream")
    }

    /** Abrir el menú de enviar no prueba nada: solo la persona sabe si la copia llegó. */
    fun confirmarCopia() {
        copiaEnviada = true
        ajustes.edit().putBoolean("copia_confirmada", true).apply()
    }

    /** Si la copia nunca salió del teléfono y además la borraron, esas fotos vuelven a estar sin copia. */
    private suspend fun revisarCopia() {
        val u = copiaHecha ?: return
        if (copiaEnviada) return
        val sigue = withContext(Dispatchers.IO) {
            try {
                resolver.openFileDescriptor(u, "r")?.use { true } ?: false
            } catch (e: Exception) {
                false
            }
        }
        if (sigue) return
        conCopia = emptySet()
        copiaHecha = null
        ajustes.edit().remove("copia_uri").remove("copia_claves").apply()
    }

    fun abrirCofre() = enCofre("Abriendo…") {
        val sesion = sesionCofre
        falloCofre = null
        revisarCopia()
        try {
            val l = withContext(Dispatchers.IO) { cofre.lista() }
            if (sesion == sesionCofre) {
                escondidas = l
                ilegibles = cofre.ilegibles
            }
        } catch (e: LlavePerdida) {
            falloCofre = e.message
        }
    }

    fun copiarCofre(contrasena: String) = enCofre("Creando la copia…") {
        // Con la carpeta cerrada nadie ha demostrado ser el dueño.
        check(escondidas != null) { "Abre la carpeta otra vez para hacer la copia" }
        val n = withContext(Dispatchers.IO) { cofre.exportar(contrasena) { trabajoCofre = it } }
        withContext(Dispatchers.IO) { conCopia = cofre.lista().mapTo(HashSet()) { it.clave } }
        fechaCopia = System.currentTimeMillis()
        copiaHecha = cofre.ultimaCopia
        copiaEnviada = false
        ajustes.edit().putStringSet("copia_claves", conCopia).putLong("copia_fecha", fechaCopia)
            .putString("copia_uri", copiaHecha.toString()).putBoolean("copia_confirmada", false).apply()
        mensaje = "Copia de $n lista y comprobada"
        ofrecerEnvio = true
    }

    fun restaurarCofre(uri: android.net.Uri, contrasena: String) = enCofre("Leyendo la copia…") {
        try {
            val (nuevas, repetidas) = withContext(Dispatchers.IO) { cofre.importar(uri, contrasena) { trabajoCofre = it } }
            mensaje = "$nuevas recuperadas" + if (repetidas > 0) ", $repetidas ya estaban" else ""
        } finally {
            actualizarCofre()
        }
    }

    fun cerrarCofre() {
        sesionCofre++
        escondidas = null
    }

    private fun enCofre(texto: String, bloque: suspend () -> Unit) {
        if (trabajoCofre != null) return
        trabajoCofre = texto
        viewModelScope.launch {
            try {
                bloque()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                mensaje = e.message ?: "No pude abrir la carpeta privada"
            } finally {
                trabajoCofre = null
            }
        }
    }

    private suspend fun actualizarCofre() {
        val sesion = sesionCofre
        val l = withContext(Dispatchers.IO) { cofre.lista() }
        // Si se bloqueó mientras trabajaba, sigue bloqueada.
        if (escondidas != null && sesion == sesionCofre) {
            escondidas = l
            ilegibles = cofre.ilegibles
        }
    }

    /** Primero cifra y comprueba cada foto; solo entonces pide quitar las originales. */
    fun esconder(lista: List<Medio>, lanzar: (PendingIntent) -> Unit) = enCofre("Cifrando…") {
        val buenas = mutableListOf<Medio>()
        var error: String? = null
        for ((i, m) in lista.withIndex()) {
            trabajoCofre = "Cifrando ${i + 1} de ${lista.size}…"
            try {
                withContext(Dispatchers.IO) { cofre.meter(m) }
                buenas += m
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            }
        }
        actualizarCofre()
        otrasCopias = withContext(Dispatchers.Default) { versionesDe(buenas).size }
        val fallo = if (error == null) "" else "${lista.size - buenas.size} no se pudieron guardar: $error. "
        if (error != null) mensaje = fallo
        val (nuestras, ajenas) = buenas.partition { it.id > 0 }
        if (ajenas.isNotEmpty()) {
            // La copia de paso ya no hace falta: dejarla sería tener la foto sin cifrar.
            withContext(Dispatchers.IO) { ajenas.forEach { m -> if (m.uri.scheme == "file") java.io.File(m.uri.path!!).delete() } }
            mensaje = fallo + "Quedó en la carpeta privada. El original sigue en la app desde donde lo compartiste"
            recibidos = recibidos?.minus(ajenas.toSet())
            if (recibidos?.isEmpty() == true && pantalla == Pantalla.Recibido) atras()
        }
        if (nuestras.isNotEmpty() && enCurso == null) {
            tandas.clear()
            borradoEnTandas = 0
            nuestras.chunked(500).forEach { tandas.add(Tanda(Accion.Esconder, it)) }
            siguiente(lanzar)
        }
    }

    /** Copias exactas y versiones editadas, livianas o recortadas que no se eligieron. */
    private fun versionesDe(lista: List<Medio>): List<Medio> {
        val ids = lista.mapTo(HashSet()) { it.id }
        val iguales = duplicadas.filter { g -> g.any { it.id in ids } }.flatten()
        val marca = Regex("_(editada|liviana|1080p|720p|recortado|foto)( \\(\\d+\\))?$")
        fun base(m: Medio) = m.nombre.substringBeforeLast('.').let { if ('_' in it) it.replace(marca, "") else it }
        val bases = lista.map { it.carpeta to base(it) }.toSet()
        val nombres = bases.mapTo(HashSet()) { it.second }
        // Vale en los dos sentidos: al esconder la editada también queda a la vista la original.
        val versiones = medios.filter { m -> base(m).let { it in nombres && (m.carpeta to it) in bases } }
        return (iguales + versiones).distinctBy { it.id }.filter { it.id !in ids }
    }

    fun sacarDelCofre(lista: List<Escondida>) = enCofre("Devolviendo a la galería…") {
        try {
            withContext(Dispatchers.IO) { lista.forEach { cofre.sacar(it) } }
            mensaje = "${lista.size} de vuelta en la galería"
        } finally {
            actualizarCofre()
            refrescar()
        }
    }

    fun borrarDelCofre(lista: List<Escondida>) = enCofre("Borrando…") {
        withContext(Dispatchers.IO) { lista.forEach { cofre.borrar(it.clave) } }
        actualizarCofre()
        medirEspacio()
    }

    // ---------- Historial, compresión y recordatorio ----------

    fun anotarLiberado(bytes: Long) {
        if (bytes <= 0) return
        liberadoGuia += bytes
        val mes = java.time.YearMonth.now().toString()
        historialMeses = historialMeses + (mes to (historialMeses[mes] ?: 0L) + bytes)
        ajustes.edit()
            .putString("meses", historialMeses.entries.joinToString(",") { "${it.key}=${it.value}" })
            .apply()
        // Al vaciar todo llegan dos cuentas seguidas: se muestran juntas.
        liberado = (liberado ?: 0L) + bytes
    }

    /** Lo que ocupa la versión comprimida se descuenta al borrar el original. */
    private fun ahorroPendiente(m: Medio): Long {
        val clave = "comprimido_${m.id}"
        val nuevo = ajustes.getLong(clave, 0)
        if (nuevo > 0) ajustes.edit().remove(clave).apply()
        return nuevo
    }

    fun comprimir(lista: List<Medio>, calidad: Calidad) = compresor.empezar(lista, calidad)

    init {
        // Antes se guardaban todas juntas en cada gesto; ahora solo se anota la nueva.
        if (ajustes.contains("conservadas") && libreta.guardar(conservadas)) {
            ajustes.edit().remove("conservadas").apply()
        }
        // Al terminar, aunque la app se haya cerrado y vuelto a abrir, deja marcados los originales
        // que ya tienen su versión liviana.
        viewModelScope.launch {
            snapshotFlow { compresor.actual == null && compresor.resultados.isNotEmpty() }.collect { listo ->
                if (listo) {
                    refrescar()
                    marcar(
                        Pantalla.Comprimir,
                        compresor.resultados.filter { it.error == null && !it.hdr }.mapTo(HashSet()) { it.original.id },
                    )
                }
            }
        }
    }

    fun cambiarRecordatorio(si: Boolean) {
        recordar = si
        ajustes.edit().putBoolean("recordar", si).apply()
        Recordatorio.activar(getApplication(), si)
    }

    companion object {
        const val LIMITE_BORROSA = 90
    }
}
