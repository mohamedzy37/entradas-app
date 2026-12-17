@file:OptIn(ExperimentalMaterial3Api::class)

package com.mohamedzy37.entradasya.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.Buyer
import com.mohamedzy37.entradasya.data.CreateOrderBody
import com.mohamedzy37.entradasya.data.EventDetail
import com.mohamedzy37.entradasya.data.EventSummary
import com.mohamedzy37.entradasya.data.Formato
import com.mohamedzy37.entradasya.data.OrderItemBody
import com.mohamedzy37.entradasya.data.TicketType
import com.mohamedzy37.entradasya.data.User
import kotlinx.coroutines.launch

// --- Listado de eventos ------------------------------------------------------------

@Composable
fun PantallaEventos(api: ApiClient, onEvento: (String) -> Unit) {
    var tipo by rememberSaveable { mutableStateOf<String?>(null) }
    var texto by rememberSaveable { mutableStateOf("") }
    var busqueda by rememberSaveable { mutableStateOf("") }
    var eventos by remember { mutableStateOf<List<EventSummary>>(emptyList()) }
    var pagina by remember { mutableIntStateOf(1) }
    var hayMas by remember { mutableStateOf(false) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var recargas by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(tipo, busqueda, recargas) {
        cargando = true
        error = null
        try {
            val respuesta = api.eventos(1, tipo, busqueda)
            eventos = respuesta.data
            pagina = 1
            hayMas = respuesta.pagination.hasNext
        } catch (e: ApiException) {
            error = e.message
        } finally {
            cargando = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = texto,
            onValueChange = { texto = it.take(80) },
            label = { Text("Buscar eventos") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { busqueda = texto }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = tipo == null, onClick = { tipo = null }, label = { Text("Todos") })
            Formato.TIPOS.forEach { t ->
                FilterChip(selected = tipo == t, onClick = { tipo = t }, label = { Text(Formato.tipoEvento(t)) })
            }
        }

        when {
            cargando && eventos.isEmpty() ->
                Cargando("Cargando eventos…\nLa primera vez el servidor puede tardar hasta un minuto en despertar.")
            error != null && eventos.isEmpty() -> ErrorReintentar(error.orEmpty()) { recargas++ }
            eventos.isEmpty() ->
                Text("No hay eventos con esos filtros.", modifier = Modifier.padding(24.dp))
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(eventos, key = { it.id }) { evento ->
                    TarjetaEvento(evento) { onEvento(evento.slug) }
                }
                if (hayMas) {
                    item {
                        OutlinedButton(
                            enabled = !cargando,
                            onClick = {
                                scope.launch {
                                    cargando = true
                                    try {
                                        val respuesta = api.eventos(pagina + 1, tipo, busqueda)
                                        eventos = eventos + respuesta.data
                                        pagina += 1
                                        hayMas = respuesta.pagination.hasNext
                                    } catch (e: ApiException) {
                                        error = e.message
                                    } finally {
                                        cargando = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Cargar más eventos") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaEvento(evento: EventSummary, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                Formato.tipoEvento(evento.type).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(evento.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(Formato.fecha(evento.startAt), style = MaterialTheme.typography.bodyMedium)
            Text("${evento.venue.name} · ${evento.venue.city}", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    evento.isSoldOut -> "Agotado"
                    evento.minPrice != null -> "Desde ${evento.minPrice}"
                    else -> "Próximamente"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (evento.isSoldOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

// --- Detalle de un evento y reserva de entradas --------------------------------------

@Composable
fun PantallaEvento(
    api: ApiClient,
    slug: String,
    usuario: User?,
    onNecesitaSesion: () -> Unit,
    onSesionCaducada: () -> Unit,
    onPedidoCreado: (String) -> Unit,
) {
    var evento by remember { mutableStateOf<EventDetail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var recargas by remember { mutableIntStateOf(0) }
    val cantidades = remember { mutableStateMapOf<String, Int>() }
    var reservando by remember { mutableStateOf(false) }
    var errorReserva by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(slug, recargas) {
        error = null
        try {
            evento = api.evento(slug)
        } catch (e: ApiException) {
            error = e.message
        }
    }

    val actual = evento
    when {
        error != null && actual == null -> ErrorReintentar(error.orEmpty()) { recargas++ }
        actual == null -> Cargando()
        else -> {
            val total = actual.ticketTypes.sumOf { (cantidades[it.id] ?: 0) * it.priceCents }
            val unidades = cantidades.values.sum()
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                Text(
                    Formato.tipoEvento(actual.type).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(actual.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(Formato.fecha(actual.startAt))
                if (actual.doorsOpenAt != null) Text("Apertura de puertas: ${Formato.fecha(actual.doorsOpenAt)}")
                Text("${actual.venue.name}, ${actual.venue.address}, ${actual.venue.city}")
                if (!actual.description.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(actual.description, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Text(
                    "Entradas",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                if (actual.ticketTypes.isEmpty()) Text("Todavía no hay entradas a la venta.")
                actual.ticketTypes.forEach { tipo ->
                    FilaTipoEntrada(
                        tipo = tipo,
                        cantidad = cantidades[tipo.id] ?: 0,
                        onCambiar = { nueva -> cantidades[tipo.id] = nueva },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("Total: ${euros(total)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                MensajeError(errorReserva)
                Spacer(Modifier.height(8.dp))
                if (usuario == null) {
                    Button(onClick = onNecesitaSesion, modifier = Modifier.fillMaxWidth()) {
                        Text("Inicia sesión para comprar")
                    }
                } else {
                    Button(
                        enabled = unidades > 0 && !reservando,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                reservando = true
                                errorReserva = null
                                try {
                                    val pedido = api.crearPedido(
                                        CreateOrderBody(
                                            buyer = Buyer(usuario.name, usuario.email, usuario.phone),
                                            items = cantidades.filterValues { it > 0 }
                                                .map { (id, n) -> OrderItemBody(id, n) },
                                        ),
                                    )
                                    Telemetria.reserva(total)
                                    onPedidoCreado(pedido.reference)
                                } catch (e: ApiException) {
                                    if (e.status == 401) onSesionCaducada()
                                    errorReserva = e.message
                                } finally {
                                    reservando = false
                                }
                            }
                        },
                    ) {
                        if (reservando) {
                            CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Reservar $unidades entrada(s)")
                        }
                    }
                    Text(
                        "La reserva se guarda 15 minutos mientras pagas.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilaTipoEntrada(tipo: TicketType, cantidad: Int, onCambiar: (Int) -> Unit) {
    val maximo = minOf(tipo.maxPerOrder, tipo.available)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tipo.name, style = MaterialTheme.typography.titleSmall)
            Text(
                if (tipo.soldOut || tipo.available == 0) "Agotado" else "${tipo.price} · quedan ${tipo.available}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        TextButton(enabled = cantidad > 0, onClick = { onCambiar(cantidad - 1) }) { Text("−") }
        Text(cantidad.toString(), style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = cantidad < maximo, onClick = { onCambiar(cantidad + 1) }) { Text("+") }
    }
}
