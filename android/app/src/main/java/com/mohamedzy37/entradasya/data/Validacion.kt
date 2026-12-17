package com.mohamedzy37.entradasya.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Validacion en el cliente con las mismas reglas que el backend (Pydantic).
 * Solo sirve para avisar antes de enviar: el backend vuelve a validarlo todo.
 * Cada funcion devuelve el mensaje de error o null si el valor es correcto.
 */
object Validacion {

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun email(valor: String): String? = when {
        valor.isBlank() -> "Introduce tu email"
        valor.trim().length > 160 || !EMAIL.matches(valor.trim()) -> "Email no valido"
        else -> null
    }

    fun nombre(valor: String): String? =
        if (valor.trim().length !in 2..120) "El nombre debe tener entre 2 y 120 caracteres" else null

    fun password(valor: String): String? = when {
        valor.length < 8 -> "La contraseña debe tener al menos 8 caracteres"
        valor.length > 100 -> "La contraseña no puede superar 100 caracteres"
        valor.none { it.isLetter() } -> "La contraseña debe incluir al menos una letra"
        valor.none { it.isDigit() } -> "La contraseña debe incluir al menos un numero"
        else -> null
    }

    fun tarjeta(valor: String): String? {
        val digitos = valor.filterNot { it.isWhitespace() }
        return if (digitos.length !in 12..19 || !digitos.all { it.isDigit() }) {
            "Numero de tarjeta no valido (12-19 digitos)"
        } else {
            null
        }
    }

    fun titular(valor: String): String? =
        if (valor.trim().length !in 3..120) "Introduce el titular de la tarjeta" else null

    fun cvv(valor: String): String? =
        if (valor.length !in 3..4 || !valor.all { it.isDigit() }) "CVV no valido (3-4 digitos)" else null

    /** Caducidad en formato MM/AA. Devuelve (mes, año completo) o null si no es valida. */
    fun caducidad(valor: String, anioActual: Int, mesActual: Int): Pair<Int, Int>? {
        val partes = valor.trim().split("/")
        if (partes.size != 2) return null
        val mes = partes[0].trim().toIntOrNull() ?: return null
        val anioCorto = partes[1].trim().toIntOrNull() ?: return null
        val anio = if (anioCorto < 100) 2000 + anioCorto else anioCorto
        if (mes !in 1..12) return null
        if (anio < anioActual || (anio == anioActual && mes < mesActual)) return null
        if (anio > anioActual + 30) return null
        return mes to anio
    }
}

object Formato {
    private val ES: Locale = Locale.forLanguageTag("es-ES")
    private val FECHA: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", ES)

    /** "2026-12-20T19:30:00.000Z" -> "dom 20 dic 2026, 20:30" en la zona del movil. */
    fun fecha(iso: String?, zona: ZoneId = ZoneId.systemDefault()): String {
        if (iso.isNullOrBlank()) return ""
        return try {
            FECHA.format(Instant.parse(iso).atZone(zona))
        } catch (ignorada: Exception) {
            iso
        }
    }

    fun tipoEvento(tipo: String): String = when (tipo) {
        "MUSEUM" -> "Museo"
        "FOOTBALL" -> "Fútbol"
        "CINEMA" -> "Cine"
        "FESTIVAL" -> "Festival"
        "CONCERT" -> "Concierto"
        "THEATER" -> "Teatro"
        else -> "Otro"
    }

    fun estadoPedido(estado: String): String = when (estado) {
        "PENDING" -> "Pendiente de pago"
        "PAID" -> "Pagado"
        "CANCELLED" -> "Cancelado"
        "REFUNDED" -> "Reembolsado"
        "EXPIRED" -> "Caducado"
        else -> estado
    }

    fun estadoEntrada(estado: String): String = when (estado) {
        "VALID" -> "Válida"
        "USED" -> "Usada"
        "CANCELLED" -> "Anulada"
        else -> estado
    }

    val TIPOS = listOf("CONCERT", "FOOTBALL", "FESTIVAL", "THEATER", "CINEMA", "MUSEUM")
}
