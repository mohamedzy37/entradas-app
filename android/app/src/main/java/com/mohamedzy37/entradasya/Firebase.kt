package com.mohamedzy37.entradasya

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Ajustes del usuario guardados en el movil. */
class Preferencias(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** Consentimiento para Analytics y Crashlytics; null = todavia no se ha preguntado. */
    var consentimiento: Boolean?
        get() = if (prefs.contains(CONSENTIMIENTO)) prefs.getBoolean(CONSENTIMIENTO, false) else null
        set(valor) {
            val editor = prefs.edit()
            if (valor == null) editor.remove(CONSENTIMIENTO) else editor.putBoolean(CONSENTIMIENTO, valor)
            editor.apply()
        }

    /** Avisos de nuevos eventos (notificaciones push del tema "eventos"). */
    var avisos: Boolean
        get() = prefs.getBoolean(AVISOS, true)
        set(valor) {
            prefs.edit().putBoolean(AVISOS, valor).apply()
        }

    private companion object {
        const val CONSENTIMIENTO = "consentimiento"
        const val AVISOS = "avisos"
    }
}

/**
 * Punto unico de acceso a Firebase. Si la app se compila sin
 * google-services.json, todas las funciones no hacen nada.
 *
 * Privacidad: Analytics y Crashlytics empiezan desactivados (manifiesto) y solo
 * se activan con el consentimiento del usuario. Como identificador solo se usa
 * el id interno del usuario, nunca su email ni datos de pago.
 */
object Telemetria {
    const val TEMA = "eventos"

    private lateinit var app: Context

    var activo = false
        private set

    fun iniciar(context: Context, preferencias: Preferencias) {
        app = context.applicationContext
        activo = BuildConfig.FIREBASE && FirebaseApp.getApps(app).isNotEmpty()
        if (!activo) return
        aplicarConsentimiento(preferencias.consentimiento == true)
        aplicarAvisos(preferencias.avisos)
    }

    fun aplicarConsentimiento(permitido: Boolean) {
        if (!activo) return
        FirebaseAnalytics.getInstance(app).setAnalyticsCollectionEnabled(permitido)
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(permitido)
    }

    fun aplicarAvisos(activados: Boolean) {
        if (!activo) return
        val fcm = FirebaseMessaging.getInstance()
        if (activados) fcm.subscribeToTopic(TEMA) else fcm.unsubscribeFromTopic(TEMA)
    }

    fun pantalla(nombre: String) = evento(
        FirebaseAnalytics.Event.SCREEN_VIEW,
        Bundle().apply {
            putString(FirebaseAnalytics.Param.SCREEN_NAME, nombre)
            putString(FirebaseAnalytics.Param.SCREEN_CLASS, "MainActivity")
        },
    )

    fun acceso(registro: Boolean) = evento(
        if (registro) FirebaseAnalytics.Event.SIGN_UP else FirebaseAnalytics.Event.LOGIN,
        Bundle().apply { putString(FirebaseAnalytics.Param.METHOD, "email") },
    )

    fun reserva(centimos: Int) = evento(
        FirebaseAnalytics.Event.BEGIN_CHECKOUT,
        Bundle().apply {
            putDouble(FirebaseAnalytics.Param.VALUE, centimos / 100.0)
            putString(FirebaseAnalytics.Param.CURRENCY, "EUR")
        },
    )

    fun compra(referencia: String, centimos: Int) = evento(
        FirebaseAnalytics.Event.PURCHASE,
        Bundle().apply {
            putString(FirebaseAnalytics.Param.TRANSACTION_ID, referencia)
            putDouble(FirebaseAnalytics.Param.VALUE, centimos / 100.0)
            putString(FirebaseAnalytics.Param.CURRENCY, "EUR")
        },
    )

    fun validacion() = evento("validar_entrada", Bundle())

    fun usuario(id: String?) {
        if (!activo) return
        FirebaseAnalytics.getInstance(app).setUserId(id)
        FirebaseCrashlytics.getInstance().setUserId(id ?: "")
    }

    /** Error no fatal (p. ej. un 5xx de la API) para verlo en Crashlytics. */
    fun error(e: Throwable) {
        if (!activo) return
        FirebaseCrashlytics.getInstance().recordException(e)
    }

    /** Token FCM de este movil (para enviar notificaciones de prueba desde la consola). */
    fun tokenPush(alRecibir: (String?) -> Unit) {
        if (!activo) {
            alRecibir(null)
            return
        }
        FirebaseMessaging.getInstance().token.addOnCompleteListener { tarea ->
            alRecibir(if (tarea.isSuccessful) tarea.result else null)
        }
    }

    private fun evento(nombre: String, datos: Bundle) {
        if (!activo) return
        FirebaseAnalytics.getInstance(app).logEvent(nombre, datos)
    }
}

/** Recibe las notificaciones push de Firebase Cloud Messaging. */
class Mensajeria : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        // Se usan temas, asi que el token no se envia al backend. Al renovarse
        // se vuelve a suscribir al tema si el usuario tiene los avisos activados.
        if (Preferencias(this).avisos) FirebaseMessaging.getInstance().subscribeToTopic(Telemetria.TEMA)
    }

    /** Solo llega aqui con la app abierta; con la app cerrada la muestra Android. */
    override fun onMessageReceived(mensaje: RemoteMessage) {
        val titulo = mensaje.notification?.title ?: mensaje.data["title"] ?: return
        val cuerpo = mensaje.notification?.body ?: mensaje.data["body"].orEmpty()
        Notificaciones.mostrar(this, titulo, cuerpo, mensaje.data[MainActivity.EXTRA_SLUG])
    }
}

object Notificaciones {
    const val CANAL = "eventos"

    fun crearCanal(context: Context) {
        val canal = NotificationChannel(CANAL, "Nuevos eventos", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Avisos cuando se publica un evento nuevo"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    fun permitidas(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun mostrar(context: Context, titulo: String, cuerpo: String, slug: String?) {
        if (!permitidas(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (slug != null) putExtra(MainActivity.EXTRA_SLUG, slug)
        }
        val id = (slug ?: titulo).hashCode()
        val alPulsar = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notificacion = Notification.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setAutoCancel(true)
            .setContentIntent(alPulsar)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notificacion)
    }
}
