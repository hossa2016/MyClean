package com.hossa.limpiafotos

/** Evento de uso sin depender de Android, para poder probar las cuentas. */
data class EventoUso(val paquete: String, val clase: String, val tipo: Int, val momento: Long)

data class Tiempos(val pantalla: Long, val fondo: Long)

/** Suma tiempo en pantalla y con servicios activos a partir de los eventos del sistema. */
object UsoApps {
    const val ABRE = 1
    const val PAUSA = 2
    const val SERVICIO_INICIA = 19
    const val SERVICIO_PARA = 20
    const val SERVICIO_SIGUE = 21
    const val SERVICIO_CORTE = 22
    const val DETENIDA = 23
    const val APAGADO = 26

    private class Cuenta(private val desde: Long) {
        private val activas = HashSet<String>()
        private var inicio = 0L
        private var vista = false
        var total = 0L
            private set

        fun abrir(clase: String, t: Long) {
            vista = true
            if (activas.isEmpty()) inicio = t
            activas.add(clase)
        }

        fun cerrar(clase: String, t: Long, pudoVenirDeAntes: Boolean) {
            // Se cierra sin haberse abierto: ya estaba activa al empezar el periodo.
            if (!vista && pudoVenirDeAntes) total += t - desde
            vista = true
            if (activas.remove(clase) && activas.isEmpty()) total += t - inicio
        }

        fun cerrarTodo(t: Long) {
            if (activas.isNotEmpty()) total += t - inicio
            activas.clear()
        }
    }

    fun sumar(eventos: List<EventoUso>, desde: Long, hasta: Long): Map<String, Tiempos> {
        val pantalla = HashMap<String, Cuenta>()
        val fondo = HashMap<String, Cuenta>()
        for (e in eventos) {
            fun p() = pantalla.getOrPut(e.paquete) { Cuenta(desde) }
            fun f() = fondo.getOrPut(e.paquete) { Cuenta(desde) }
            when (e.tipo) {
                ABRE -> p().abrir(e.clase, e.momento)
                PAUSA -> p().cerrar(e.clase, e.momento, true)
                DETENIDA -> p().cerrar(e.clase, e.momento, false)
                SERVICIO_INICIA, SERVICIO_SIGUE -> f().abrir(e.clase, e.momento)
                SERVICIO_PARA, SERVICIO_CORTE -> f().cerrar(e.clase, e.momento, true)
                APAGADO -> (pantalla.values + fondo.values).forEach { it.cerrarTodo(e.momento) }
            }
        }
        (pantalla.values + fondo.values).forEach { it.cerrarTodo(hasta) }
        return (pantalla.keys + fondo.keys).associateWith {
            Tiempos(pantalla[it]?.total ?: 0, fondo[it]?.total ?: 0)
        }
    }
}
