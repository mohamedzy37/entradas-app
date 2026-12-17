package com.mohamedzy37.entradasya

import com.mohamedzy37.entradasya.data.Formato
import com.mohamedzy37.entradasya.data.Validacion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class ValidacionTest {

    @Test
    fun emailValidoEInvalido() {
        assertNull(Validacion.email("ana@ejemplo.com"))
        assertNotNull(Validacion.email(""))
        assertNotNull(Validacion.email("sin-arroba"))
        assertNotNull(Validacion.email("a@b"))
        assertNotNull(Validacion.email("a".repeat(160) + "@x.com"))
    }

    @Test
    fun passwordConLasReglasDelBackend() {
        assertNull(Validacion.password("clave1234"))
        assertNotNull(Validacion.password("corta1"))
        assertNotNull(Validacion.password("sinnumeros"))
        assertNotNull(Validacion.password("12345678"))
        assertNotNull(Validacion.password("a1".repeat(51)))
    }

    @Test
    fun nombreEntre2y120() {
        assertNull(Validacion.nombre("Ana"))
        assertNotNull(Validacion.nombre("A"))
        assertNotNull(Validacion.nombre("x".repeat(121)))
    }

    @Test
    fun tarjetaTitularYCvv() {
        assertNull(Validacion.tarjeta("4242 4242 4242 4242"))
        assertNotNull(Validacion.tarjeta("1234"))
        assertNotNull(Validacion.tarjeta("4242-4242-4242-4242"))
        assertNull(Validacion.titular("Ana Garcia"))
        assertNotNull(Validacion.titular("A"))
        assertNull(Validacion.cvv("123"))
        assertNotNull(Validacion.cvv("12"))
        assertNotNull(Validacion.cvv("abc"))
    }

    @Test
    fun caducidadMmAa() {
        assertEquals(12 to 2028, Validacion.caducidad("12/28", 2026, 12))
        assertEquals(12 to 2026, Validacion.caducidad("12/26", 2026, 12))
        assertNull(Validacion.caducidad("11/26", 2026, 12)) // ya caducada
        assertNull(Validacion.caducidad("13/28", 2026, 12)) // mes 13
        assertNull(Validacion.caducidad("1228", 2026, 12)) // sin barra
        assertNull(Validacion.caducidad("12/70", 2026, 12)) // mas de 30 años
    }

    @Test
    fun fechaEnEspanolYEnLaZonaDelMovil() {
        val texto = Formato.fecha("2026-12-20T19:30:00.000Z", ZoneId.of("Europe/Madrid"))
        assertEquals(true, texto.contains("20"))
        assertEquals(true, texto.contains("20:30")) // UTC+1 en invierno
        assertEquals("", Formato.fecha(null))
        assertEquals("no-es-fecha", Formato.fecha("no-es-fecha"))
    }

    @Test
    fun textosDeEstados() {
        assertEquals("Concierto", Formato.tipoEvento("CONCERT"))
        assertEquals("Pagado", Formato.estadoPedido("PAID"))
        assertEquals("Usada", Formato.estadoEntrada("USED"))
    }
}
