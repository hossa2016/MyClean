package com.hossa.limpiafotos

import org.junit.Assert.assertEquals
import org.junit.Test

class UsoAppsTest {
    private fun e(tipo: Int, t: Long, clase: String = "A", paquete: String = "x") =
        EventoUso(paquete, clase, tipo, t)

    @Test
    fun cambiarDePantallaDentroDeLaAppNoCuentaDoble() {
        val r = UsoApps.sumar(
            listOf(e(1, 100), e(2, 200), e(1, 200, "B"), e(23, 210), e(2, 300, "B")), 0, 1000,
        )
        assertEquals(Tiempos(200, 0), r["x"])
    }

    @Test
    fun loQueVeniaAbiertoCuentaDesdeElInicio() {
        assertEquals(Tiempos(50, 0), UsoApps.sumar(listOf(e(2, 150), e(23, 160)), 100, 1000)["x"])
    }

    @Test
    fun loQueSigueAbiertoCuentaHastaAhora() {
        val r = UsoApps.sumar(listOf(e(1, 900), e(19, 400, "S")), 0, 1000)
        assertEquals(Tiempos(100, 600), r["x"])
    }

    @Test
    fun apagarElTelefonoCortaTodo() {
        val r = UsoApps.sumar(listOf(e(1, 100), e(19, 100, "S"), e(26, 300, paquete = "android")), 0, 1000)
        assertEquals(Tiempos(200, 200), r["x"])
    }
}
