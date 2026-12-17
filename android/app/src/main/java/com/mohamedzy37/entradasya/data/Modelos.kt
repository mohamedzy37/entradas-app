package com.mohamedzy37.entradasya.data

import kotlinx.serialization.Serializable

/*
 * Modelos de la API de EntradasYa (mismo formato JSON que usa el frontend web).
 * Los campos opcionales tienen valor por defecto para tolerar respuestas en las
 * que no aparecen.
 */

@Serializable
data class Venue(
    val id: String,
    val name: String,
    val address: String = "",
    val city: String = "",
    val country: String = "",
)

@Serializable
data class Category(
    val id: String,
    val name: String,
    val slug: String,
)

@Serializable
data class TicketType(
    val id: String,
    val name: String,
    val description: String? = null,
    val priceCents: Int,
    val price: String,
    val currency: String = "EUR",
    val available: Int = 0,
    val soldOut: Boolean = false,
    val maxPerOrder: Int = 10,
)

@Serializable
data class EventSummary(
    val id: String,
    val title: String,
    val slug: String,
    val description: String? = null,
    val type: String,
    val status: String,
    val imageUrl: String? = null,
    val startAt: String,
    val minPrice: String? = null,
    val category: Category? = null,
    val venue: Venue,
    val isSoldOut: Boolean = false,
)

@Serializable
data class EventDetail(
    val id: String,
    val title: String,
    val slug: String,
    val description: String? = null,
    val type: String,
    val status: String,
    val startAt: String,
    val doorsOpenAt: String? = null,
    val minPrice: String? = null,
    val venue: Venue,
    val isSoldOut: Boolean = false,
    val ticketTypes: List<TicketType> = emptyList(),
)

@Serializable
data class Pagination(
    val page: Int,
    val totalPages: Int,
    val total: Int = 0,
    val hasNext: Boolean = false,
)

@Serializable
data class ListResponse<T>(val data: List<T>, val pagination: Pagination)

@Serializable
data class DataResponse<T>(val data: T)

@Serializable
data class User(
    val id: String,
    val email: String,
    val name: String,
    val phone: String? = null,
    val role: String,
)

@Serializable
data class UserWrapper(val user: User)

@Serializable
data class AuthSession(
    val user: User,
    val accessToken: String,
    val expiresIn: Int = 900,
    val refreshExpiresIn: Int = 0,
)

@Serializable
data class Buyer(val name: String, val email: String, val phone: String? = null)

@Serializable
data class OrderItem(
    val id: String,
    val ticketTypeName: String,
    val eventTitle: String,
    val eventStartAt: String,
    val quantity: Int,
    val unitPrice: String,
    val subtotal: String,
)

@Serializable
data class Ticket(
    val id: String,
    val code: String,
    val status: String,
    val holderName: String? = null,
    val usedAt: String? = null,
    val eventTitle: String,
    val eventStartAt: String,
    val ticketTypeName: String,
)

@Serializable
data class Payment(
    val id: String,
    val status: String,
    val amount: String,
    val cardLast4: String? = null,
    val failureReason: String? = null,
)

@Serializable
data class Order(
    val id: String,
    val reference: String,
    val status: String,
    val buyer: Buyer,
    val total: String,
    val totalCents: Int = 0,
    val expiresAt: String? = null,
    val paidAt: String? = null,
    val createdAt: String,
    val items: List<OrderItem> = emptyList(),
    val tickets: List<Ticket> = emptyList(),
    val payments: List<Payment> = emptyList(),
)

@Serializable
data class PaymentResult(val order: Order, val payment: Payment)

@Serializable
data class PayResponse(val approved: Boolean, val data: PaymentResult)

@Serializable
data class TicketEvent(val id: String, val title: String, val startAt: String, val venue: Venue)

@Serializable
data class TicketTypeRef(val id: String, val name: String, val price: String)

@Serializable
data class TicketLookup(
    val id: String,
    val code: String,
    val status: String,
    val holderName: String? = null,
    val usedAt: String? = null,
    val event: TicketEvent,
    val ticketType: TicketTypeRef,
    val orderReference: String,
)

// --- Cuerpos de las peticiones ---

@Serializable
data class LoginBody(val email: String, val password: String)

@Serializable
data class RegisterBody(val name: String, val email: String, val password: String, val phone: String? = null)

@Serializable
data class OrderItemBody(val ticketTypeId: String, val quantity: Int)

@Serializable
data class CreateOrderBody(val buyer: Buyer, val items: List<OrderItemBody>)

@Serializable
data class PayBody(
    val cardNumber: String,
    val cardHolder: String,
    val expiryMonth: Int,
    val expiryYear: Int,
    val cvv: String,
)

@Serializable
data class ApiErrorBody(val error: ApiErrorDetail? = null)

@Serializable
data class ApiErrorDetail(val code: String = "ERROR", val message: String = "Error")

/** Error de la API (status = 0 si no hubo respuesta del servidor). */
class ApiException(val status: Int, val code: String, override val message: String) : Exception(message)

object Roles {
    const val ADMIN = "ADMIN"
    const val MANAGER = "MANAGER"
    const val CLIENT = "CLIENT"

    fun puedeValidar(role: String?) = role == ADMIN || role == MANAGER
}
