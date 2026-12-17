@file:OptIn(ExperimentalMaterial3Api::class)

package com.mohamedzy37.entradasya.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.Formato
import com.mohamedzy37.entradasya.data.Order
import com.mohamedzy37.entradasya.data.PayBody
import com.mohamedzy37.entradasya.data.Ticket
import com.mohamedzy37.entradasya.data.Validacion
import kotlinx.coroutines.launch
import java.time.YearMonth

// --- Mis pedidos ---------------------------------------------------------------------

@Composable
fun PantallaPedidos(api: ApiClient, onPedido: (String) -> Unit, onSesionCaducada: () -> Unit) {
    var pedidos by remember { mutableStateOf<List<Order>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var recargas by remember { mutableIntStateOf(0) }

    LaunchedEffect(recargas) {
        error = null
        try {
            pedidos = api.misPedidos()
        } catch (e: ApiException) {
            if (e.status == 401) onSesionCaducada()
            error = e.message
        }
    }

    val lista = pedidos
    when {
        error != null && lista == null -> ErrorReintentar(error.orEmpty()) { recargas++ }
        lista == null -> Cargando("Cargando tus pedidos…")
        lista.isEmpty() -> Text("Todavía no has comprado entradas.", modifier = Modifier.padding(24.dp))
        else -> LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(lista, key = { it.id }) { pedido ->
                Card(onClick = { onPedido(pedido.reference) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(pedido.items.firstOrNull()?.eventTitle ?: "Pedido", style = MaterialTheme.typography.titleMedium)
                        Text(pedido.reference, fontFamily = FontFamily.Monospace)
                        Text("${Formato.estadoPedido(pedido.status)} · ${pedido.total}")
                        Text(
                            "${pedido.tickets.size} entrada(s) · ${Formato.fecha(pedido.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

// --- Detalle de un pedido: pago y entradas con QR --------------------------------------

@Composable
fun PantallaPedido(
    api: ApiClient,
    referencia: String,
    titularPorDefecto: String,
    onSesionCaducada: () -> Unit,
) {
    var pedido by remember { mutableStateOf<Order?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var recargas by remember { mutableIntStateOf(0) }
    var trabajando by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(referencia, recargas) {
        error = null
        try {
            pedido = api.pedido(referencia)
        } catch (e: ApiException) {
            if (e.status == 401) onSesionCaducada()
            error = e.message
        }
    }

    val actual = pedido
    when {
        error != null && actual == null -> ErrorReintentar(error.orEmpty()) { recargas++ }
        actual == null -> Cargando()
        else -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        ) {
            Text("Pedido", style = MaterialTheme.typography.labelMedium)
            Text(actual.reference, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace)
            Text(
                Formato.estadoPedido(actual.status),
                style = MaterialTheme.typography.titleMedium,
                color = if (actual.status == "PAID") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(12.dp))
            actual.items.forEach { item ->
                Text("${item.quantity} × ${item.ticketTypeName} · ${item.eventTitle}")
                Text("${item.unitPrice} c/u · ${item.subtotal}", style = MaterialTheme.typography.bodySmall)
            }
            Text("Total: ${actual.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
            MensajeError(error)

            if (actual.status == "PENDING") {
                if (actual.expiresAt != null) {
                    Text("Reserva válida hasta: ${Formato.fecha(actual.expiresAt)}", style = MaterialTheme.typography.bodySmall)
                }
                actual.payments.lastOrNull { it.status == "REJECTED" }?.let { rechazado ->
                    Text(
                        "Pago rechazado: ${rechazado.failureReason ?: "tarjeta denegada"}",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                FormularioPago(
                    titularPorDefecto = titularPorDefecto,
                    trabajando = trabajando,
                    onPagar = { body ->
                        scope.launch {
                            trabajando = true
                            error = null
                            aviso = null
                            try {
                                val r = api.pagar(actual.reference, body)
                                pedido = r.data.order
                                if (r.approved) Telemetria.compra(r.data.order.reference, r.data.order.totalCents)
                                aviso = if (r.approved) "¡Pago completado! Ya tienes tus entradas." else null
                                if (!r.approved) error = "El banco ha rechazado la tarjeta. Prueba con otra."
                            } catch (e: ApiException) {
                                if (e.status == 401) onSesionCaducada()
                                error = e.message
                            } finally {
                                trabajando = false
                            }
                        }
                    },
                )
                TextButton(
                    enabled = !trabajando,
                    onClick = {
                        scope.launch {
                            trabajando = true
                            try {
                                pedido = api.cancelarPedido(actual.reference)
                                aviso = "Pedido cancelado."
                            } catch (e: ApiException) {
                                error = e.message
                            } finally {
                                trabajando = false
                            }
                        }
                    },
                ) { Text("Cancelar pedido") }
            }

            if (actual.tickets.isNotEmpty()) {
                Text(
                    "Tus entradas",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                actual.tickets.forEach { TarjetaEntrada(it) }
            }
        }
    }
}

@Composable
private fun TarjetaEntrada(entrada: Ticket) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(entrada.eventTitle, style = MaterialTheme.typography.titleMedium)
            Text("${entrada.ticketTypeName} · ${Formato.fecha(entrada.eventStartAt)}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (entrada.status == "VALID") CodigoQr(entrada.code, Modifier.size(200.dp))
            Text(entrada.code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
            Text(Formato.estadoEntrada(entrada.status), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Datos de la tarjeta. Se guardan con `remember` (no `rememberSaveable`) para
 * que el numero y el CVV no acaben en el estado guardado de la actividad.
 */
@Composable
private fun FormularioPago(titularPorDefecto: String, trabajando: Boolean, onPagar: (PayBody) -> Unit) {
    var numero by remember { mutableStateOf("") }
    var titular by remember { mutableStateOf(titularPorDefecto) }
    var caducidad by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    var errorLocal by remember { mutableStateOf<String?>(null) }

    fun rellenar(tarjeta: String) {
        numero = tarjeta
        if (titular.isBlank()) titular = "Titular de prueba"
        caducidad = "12/%02d".format((YearMonth.now().year + 2) % 100)
        cvv = "123"
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Pago con tarjeta (simulado)", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            OutlinedButton(onClick = { rellenar("4242 4242 4242 4242") }) { Text("Tarjeta válida") }
            OutlinedButton(onClick = { rellenar("4000 0000 0000 0002") }) { Text("Tarjeta rechazada") }
        }
        OutlinedTextField(
            value = numero,
            onValueChange = { v -> numero = v.filter { it.isDigit() || it == ' ' }.take(23) },
            label = { Text("Número de tarjeta") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = titular,
            onValueChange = { titular = it.take(120) },
            label = { Text("Titular") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = caducidad,
                onValueChange = { v -> caducidad = v.filter { it.isDigit() || it == '/' }.take(5) },
                label = { Text("Caducidad MM/AA") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = cvv,
                onValueChange = { v -> cvv = v.filter { it.isDigit() }.take(4) },
                label = { Text("CVV") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.weight(1f),
            )
        }
        MensajeError(errorLocal)
        Button(
            enabled = !trabajando,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            onClick = {
                val hoy = YearMonth.now()
                val fecha = Validacion.caducidad(caducidad, hoy.year, hoy.monthValue)
                errorLocal = Validacion.tarjeta(numero)
                    ?: Validacion.titular(titular)
                    ?: (if (fecha == null) "Caducidad no válida (MM/AA)" else null)
                    ?: Validacion.cvv(cvv)
                if (errorLocal == null && fecha != null) {
                    onPagar(
                        PayBody(
                            cardNumber = numero.filterNot { it.isWhitespace() },
                            cardHolder = titular.trim(),
                            expiryMonth = fecha.first,
                            expiryYear = fecha.second,
                            cvv = cvv,
                        ),
                    )
                }
            },
        ) { Text(if (trabajando) "Procesando…" else "Pagar") }
    }
}
