@file:OptIn(ExperimentalMaterial3Api::class)

package com.mohamedzy37.entradasya.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mohamedzy37.entradasya.Notificaciones
import com.mohamedzy37.entradasya.Preferencias
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.Roles

private data class Pestana(val ruta: String, val texto: String, val icono: ImageVector)

private fun titulo(ruta: String?): String = when {
    ruta == null || ruta == "eventos" -> "EntradasYa"
    ruta.startsWith("evento/") -> "Evento"
    ruta == "pedidos" -> "Mis entradas"
    ruta.startsWith("pedido/") -> "Pedido"
    ruta == "validar" -> "Validar entradas"
    ruta == "acceder" -> "Iniciar sesión"
    ruta == "cuenta" -> "Mi cuenta"
    else -> "EntradasYa"
}

@Composable
fun App(api: ApiClient, preferencias: Preferencias, slugInicial: String?) {
    val sesion: SesionViewModel = viewModel { SesionViewModel(api) }
    val nav = rememberNavController()
    val entrada by nav.currentBackStackEntryAsState()
    val ruta = entrada?.destination?.route
    val usuario = sesion.usuario
    val contexto = LocalContext.current

    // Permiso de notificaciones (Android 13+): se pide solo si hay Firebase.
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido) Telemetria.aplicarAvisos(preferencias.avisos)
    }
    val pedirPermisoNotificaciones = {
        if (Telemetria.activo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !Notificaciones.permitidas(contexto)
        ) {
            pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Consentimiento (RGPD) para Analytics y Crashlytics, la primera vez.
    var preguntar by remember { mutableStateOf(Telemetria.activo && preferencias.consentimiento == null) }
    if (preguntar) {
        val decidir = { permitido: Boolean ->
            preferencias.consentimiento = permitido
            Telemetria.aplicarConsentimiento(permitido)
            preguntar = false
            pedirPermisoNotificaciones()
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Ayúdanos a mejorar la app") },
            text = {
                Text(
                    "¿Permites enviar estadísticas de uso y los informes de errores a Firebase? " +
                        "No se envían tu email ni tus datos de pago. Puedes cambiarlo cuando quieras en Cuenta.",
                )
            },
            confirmButton = { TextButton(onClick = { decidir(true) }) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = { decidir(false) }) { Text("No, gracias") } },
        )
    }

    // Analytics: pantalla vista (sin parametros personales).
    LaunchedEffect(ruta) {
        ruta?.let { Telemetria.pantalla(it.substringBefore("/")) }
    }
    // Notificacion de "nuevo evento" pulsada: abre ese evento.
    LaunchedEffect(slugInicial) {
        val slug = slugInicial?.let { ApiClient.segmento(it) }
        if (!slug.isNullOrBlank()) nav.navigate("evento/$slug")
    }

    val pestanas = buildList {
        add(Pestana("eventos", "Eventos", Icons.Filled.Home))
        add(Pestana("pedidos", "Mis entradas", Icons.Filled.ShoppingCart))
        if (Roles.puedeValidar(usuario?.role)) add(Pestana("validar", "Validar", Icons.Filled.CheckCircle))
        add(Pestana("cuenta", "Cuenta", Icons.Filled.AccountCircle))
    }
    val esPestana = pestanas.any { it.ruta == ruta }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titulo(ruta)) },
                navigationIcon = {
                    if (!esPestana && ruta != null) {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Azul,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                pestanas.forEach { p ->
                    NavigationBarItem(
                        selected = ruta == p.ruta,
                        onClick = { irAPestana(nav, p.ruta) },
                        icon = { Icon(p.icono, contentDescription = null) },
                        label = { Text(p.texto) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "eventos",
            modifier = Modifier.padding(padding),
        ) {
            composable("eventos") {
                PantallaEventos(api, onEvento = { slug -> nav.navigate("evento/$slug") })
            }
            composable(
                "evento/{slug}",
                arguments = listOf(navArgument("slug") { type = NavType.StringType }),
            ) { e ->
                PantallaEvento(
                    api = api,
                    slug = e.arguments?.getString("slug").orEmpty(),
                    usuario = usuario,
                    onNecesitaSesion = { nav.navigate("acceder") },
                    onSesionCaducada = { sesion.sesionCaducada() },
                    onPedidoCreado = { ref ->
                        nav.navigate("pedido/$ref") { popUpTo("eventos") }
                    },
                )
            }
            composable("pedidos") {
                if (usuario == null) {
                    RequiereSesion(sesion.restaurando) { nav.navigate("acceder") }
                } else {
                    PantallaPedidos(api, onPedido = { ref -> nav.navigate("pedido/$ref") }, onSesionCaducada = { sesion.sesionCaducada() })
                }
            }
            composable(
                "pedido/{ref}",
                arguments = listOf(navArgument("ref") { type = NavType.StringType }),
            ) { e ->
                PantallaPedido(
                    api = api,
                    referencia = e.arguments?.getString("ref").orEmpty(),
                    titularPorDefecto = usuario?.name.orEmpty(),
                    onSesionCaducada = { sesion.sesionCaducada() },
                )
            }
            composable("validar") {
                PantallaValidar(api, onSesionCaducada = { sesion.sesionCaducada() })
            }
            composable("acceder") {
                PantallaAcceso(api, onSesion = { s ->
                    sesion.entrar(s)
                    nav.popBackStack()
                })
            }
            composable("cuenta") {
                PantallaCuenta(
                    api = api,
                    usuario = usuario,
                    restaurando = sesion.restaurando,
                    onSesion = { s -> sesion.entrar(s) },
                    onSalir = { enTodos -> sesion.salir(enTodos) },
                    ajustes = { AjustesPrivacidad(preferencias, onActivarAvisos = pedirPermisoNotificaciones) },
                )
            }
        }
    }
}

private fun irAPestana(nav: NavHostController, ruta: String) {
    nav.navigate(ruta) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun RequiereSesion(restaurando: Boolean, onIniciar: () -> Unit) {
    if (restaurando) {
        Cargando("Recuperando tu sesión…")
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Inicia sesión para ver tus pedidos y tus entradas.", textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onIniciar) { Text("Iniciar sesión") }
    }
}
