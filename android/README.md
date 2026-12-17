# EntradasYa para Android

App **nativa** (Kotlin + Jetpack Compose + Material 3) que usa la misma API
REST que la web. Proyecto de Android Studio.

| Pantalla | Qué hace |
|---|---|
| Eventos | Listado con búsqueda, filtro por tipo y paginación |
| Evento | Detalle, tipos de entrada con cantidades y reserva del pedido |
| Pedido | Pago con tarjeta simulada (válida o rechazada), cancelación y entradas con **código QR** |
| Mis entradas | Pedidos del usuario |
| Validar | Solo MANAGER y ADMIN: busca una entrada por código y la valida en la puerta |
| Cuenta | Inicio de sesión, registro, cerrar sesión y cerrar sesión en todos los dispositivos |

## Seguridad

- **Sesión sin estado en el servidor**, igual que la web: el *access token*
  (JWT, 15 min) vive solo en memoria; el *refresh token* es la cookie
  `HttpOnly` del backend, que OkHttp solo envía a `/api/auth` y por HTTPS.
- El refresh se guarda **cifrado con AES-256-GCM** y una clave no exportable
  del **Android Keystore** (`AlmacenSeguro.kt`).
- Si la API responde 401 se renueva el access una vez y se repite; si el
  refresh ya no vale, se borra la sesión local.
- `network_security_config`: **solo HTTPS** y solo CAs del sistema. La versión
  de depuración permite además HTTP a `10.0.2.2` (backend local en el emulador).
- `allowBackup=false` y reglas de extracción: la sesión no se copia a la nube
  ni a otro móvil.
- Los datos de la tarjeta y la contraseña no se guardan en el estado de la
  actividad (`remember`, no `rememberSaveable`); el CVV se oculta.
- Los identificadores que van en la URL se filtran (`ApiClient.segmento`) para
  que no puedan salirse de su ruta (`../`).
- Validación en el cliente con las mismas reglas que el backend (que vuelve a
  validarlo todo). Release con **R8** (código reducido y ofuscado).
- Permisos: `INTERNET` y `POST_NOTIFICATIONS` (avisos); se elimina `AD_ID`.
- El APK de pruebas se firma con una clave de depuración fija
  (`app/debug.keystore`) para que App Distribution pueda actualizarlo; una
  versión de producción usaría otra clave guardada como secreto.

## Firebase

| Servicio | Uso |
|---|---|
| **Analytics** | Pantallas vistas, inicio de sesión/registro, reserva (`begin_checkout`), compra (`purchase`) y validación de entradas. Sin email ni datos de pago: solo el id interno del usuario. |
| **Crashlytics** | Cierres de la app y errores 5xx de la API como errores no fatales. |
| **Cloud Messaging (push)** | La app se suscribe al tema `eventos`; cuando un gestor publica un evento, **el backend** envía la notificación (`backend/app/notificaciones.py`, API HTTP v1 con una cuenta de servicio). Al pulsarla se abre ese evento. |
| **App Distribution** | El CI sube cada APK de `main` al grupo de testers `testers`. |

Privacidad (RGPD): Analytics y Crashlytics vienen **desactivados** en el
manifiesto y solo se activan si el usuario lo acepta (diálogo la primera vez y
interruptor en *Cuenta*). Se elimina el permiso `AD_ID` y no se recoge el
identificador de publicidad. Las notificaciones piden el permiso de Android 13+.

Secretos (nunca en el repositorio):

| Dónde | Nombre | Contenido |
|---|---|---|
| GitHub → Settings → Secrets → Actions | `GOOGLE_SERVICES_JSON` | Contenido de `google-services.json` |
| GitHub → Settings → Secrets → Actions | `FIREBASE_APP_ID` | ID de la app Android (`1:…:android:…`) |
| GitHub → Settings → Secrets → Actions | `FIREBASE_SERVICE_ACCOUNT` | Clave JSON de la cuenta de servicio (App Distribution) |
| Render → entradas-api → Environment | `FIREBASE_SERVICE_ACCOUNT_JSON` | La misma clave JSON (envío de notificaciones) |

Sin `google-services.json` la app compila igual, con Firebase desactivado.

## Compilar

El CI de GitHub Actions (trabajo **Android**) valida el Gradle Wrapper, ejecuta
las pruebas unitarias y el lint, y genera el APK como artefacto
`entradasya-apk` en cada `push`.

En local (JDK 17 y Android SDK, o abriendo la carpeta en Android Studio):

```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
# APK: app\build\outputs\apk\debug\app-debug.apk
```

Por defecto usa la API de Render. Para el backend local en el emulador:
`.\gradlew.bat assembleDebug -PapiUrl=http://10.0.2.2:3000/api/`

## Pruebas unitarias

- `ApiClientTest` (MockWebServer): login, cookie del refresh solo en
  `/api/auth`, renovación tras 401, sesión caducada, sesión recuperada al
  reabrir la app, errores de la API, pago rechazado (402) y rutas seguras.
- `ValidacionTest`: reglas de email, contraseña, tarjeta, CVV, caducidad y
  formato de fechas.
