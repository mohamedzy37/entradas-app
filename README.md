# EntradasYa: aplicación web distribuida de venta de entradas

[![Pruebas](https://github.com/mohamedzy37/entradas-app/actions/workflows/tests.yml/badge.svg)](https://github.com/mohamedzy37/entradas-app/actions/workflows/tests.yml)

Práctica de **Puesta en Producción Segura**. Venta de entradas para museos,
fútbol, cine y festivales, con backend y frontend separados.

```
entradas-app/
├── .github/workflows/   integración continua (GitHub Actions): ejecuta las pruebas
├── backend/             API REST con FastAPI + PostgreSQL (SQLAlchemy 2) + Dockerfile
│   └── tests/           pruebas unitarias del backend (pytest)
├── android/             app móvil nativa (Kotlin + Jetpack Compose) que usa la misma API
├── frontend/            SPA con React 19 + TypeScript + Vite + Dockerfile (Nginx)
│   └── nginx/           proxy inverso HTTPS, cabeceras de seguridad, TLS
├── docs/                página pública y política de privacidad (GitHub Pages)
├── pruebas/             pruebas funcionales (API), E2E (Selenium) y de estrés (Locust)
├── scripts/             utilidades (generar secretos)
├── docker-compose.yml   despliegue completo con Docker
└── render.yaml          despliegue en Render (Blueprint)
```

## Requisitos del enunciado

| Requisito | Implementación |
| --- | --- |
| Backend y frontend separados | `backend/` (FastAPI, Python) y `frontend/` (React) son aplicaciones independientes que se comunican por HTTP. |
| Backend en framework Python | FastAPI 0.115+ con Pydantic v2 y SQLAlchemy 2. |
| Registro de usuarios | `POST /api/auth/register`. Contraseñas con Argon2id. Todo registro nuevo recibe el rol `CLIENT`. |
| La sesión no se almacena en el backend | Autenticación **100 % stateless**: no hay tabla de sesiones ni de tokens. |
| Mínimo 3 roles | `ADMIN`, `MANAGER` (gestor) y `CLIENT`, comprobados en cada endpoint (`require_roles`). |
| API REST con JWT | Access token JWT (15 min) en `Authorization: Bearer`. |
| Refresco del JWT | Refresh token JWT (7 días, secreto distinto) en cookie `HttpOnly; Secure; SameSite=Strict; Path=/api/auth`, con rotación en cada uso y caducidad absoluta. |
| Login con Google | OpenID Connect (Authorization Code + PKCE, `state` y `nonce`) gestionado por el backend. Tras verificar el ID token de Google se emite la misma sesión JWT stateless. Ver [Login con Google](#login-con-google). |

Los detalles de diseño y seguridad están en [`backend/README.md`](backend/README.md).

## Roles

| Rol | Puede |
| --- | --- |
| `CLIENT` | Ver el catálogo, comprar entradas y consultar sus pedidos. |
| `MANAGER` | Lo anterior, además de gestionar eventos, recintos y tipos de entrada, ver pedidos y estadísticas y validar entradas en la puerta. |
| `ADMIN` | Todo lo anterior, además de gestionar usuarios (cambiar roles y activar o desactivar cuentas). |

## Despliegue con Docker (producción)

Requisitos: Docker Desktop.

```powershell
# 1. Generar el .env con secretos aleatorios (no se sube al repo)
powershell -ExecutionPolicy Bypass -File scripts\generar-env.ps1

# 2. Construir y arrancar
docker compose up -d --build

# 3. Comprobar el estado (los tres servicios deben estar "healthy" o "running")
docker compose ps
```

Abre **https://localhost**. El certificado es autofirmado, así que el navegador
mostrará un aviso: acéptalo para continuar. En un servidor real se monta un
certificado de una CA (por ejemplo, Let's Encrypt) en el volumen `tls-certs`.

### Arquitectura

```
Navegador ──HTTPS:443──▶ Nginx (frontend) ──┬── /            SPA (ficheros estáticos)
     └──HTTP:80 → 301 HTTPS                 └── /api/, /health ──▶ API FastAPI :3000 ──▶ PostgreSQL :5432
                         red "web"                               red "web" + "db"        red "db" (interna)
```

### Medidas de seguridad del despliegue

| Capa | Medida |
| --- | --- |
| Red | Solo Nginx publica puertos (80 y 443). La API y PostgreSQL no son accesibles desde fuera; la BD está en una red `internal` sin salida a Internet. |
| Transporte | HTTPS obligatorio (HTTP redirige con 301), TLS 1.2/1.3 con cifrados AEAD, HSTS y `http2`. |
| Secretos | En `.env` (excluido de git y de las imágenes por `.dockerignore`), generados con un RNG criptográfico. El compose no arranca si faltan. La API se niega a arrancar en producción con secretos débiles o iguales. |
| Contenedores | Ningún proceso corre como root (API como `app`, Nginx como `101`). `cap_drop: ALL`, `no-new-privileges` y sistema de ficheros de solo lectura en la API. Código de la API propiedad de root (no modificable por el proceso). |
| Imágenes | Base `slim`/`alpine`. Build multi-etapa: la imagen del frontend solo contiene los estáticos compilados, sin código fuente ni `node_modules`. |
| HTTP | CSP estricta (sin scripts inline ni `eval`), `X-Frame-Options`, `nosniff`, `Referrer-Policy`, `Permissions-Policy`, COOP, `server_tokens off` y API sin cabecera `Server`. |
| Fuerza bruta | Rate limit en Nginx (`/api/auth/`: 10 peticiones/min por IP, ráfaga 10) y en la API (20/min). Nginx pasa la IP real en `X-Forwarded-For` sobrescribiéndola, para que el cliente no pueda falsearla. |
| Superficie | `/docs` y `/openapi.json` desactivados en producción. Nginx nunca sirve ficheros ocultos (`.git`, `.env`). |
| Datos | PostgreSQL en un volumen persistente (`db-data`). `SEED_DEMO_DATA=false` evita crear los usuarios de demostración en un despliegue real. |

### Comandos útiles

```powershell
docker compose logs -f backend        # logs de la API
docker compose down                   # parar (conserva los datos)
docker compose down -v                # parar y BORRAR datos y certificado
```

## Despliegue en Render

La aplicación está publicada en **<https://entradas-mohamedzy37.onrender.com>**.

El fichero [`render.yaml`](render.yaml) es un *Blueprint* que crea los tres
componentes con un solo clic:

| Componente | Tipo en Render | Plan |
| --- | --- | --- |
| `entradas-mohamedzy37` | Static Site (React compilado con Vite) | Gratis |
| `entradas-api-mohamedzy37` | Web Service con el mismo `backend/Dockerfile` | Gratis |
| `entradas-db` | PostgreSQL gestionado, sin acceso desde Internet (`ipAllowList: []`) | Gratis (30 días) |

```
Navegador ──HTTPS──▶ entradas-mohamedzy37.onrender.com (Static Site)
                       ├── /        SPA
                       └── /api/* ──rewrite──▶ entradas-api-mohamedzy37.onrender.com ──▶ entradas-db
```

El frontend reenvía `/api/*` a la API con una regla *rewrite*, de modo que el
navegador solo ve un origen. Es imprescindible para la cookie del refresh
(`SameSite=Strict`): `onrender.com` está en la *Public Suffix List* y dos
subdominios distintos serían sitios distintos.

### Pasos

1. En <https://dashboard.render.com> inicia sesión con GitHub.
2. **New → Blueprint**, elige el repositorio `entradas-app` y la rama `main`.
3. Render muestra los tres recursos y pide `GOOGLE_CLIENT_ID` y
   `GOOGLE_CLIENT_SECRET` (los mismos del `.env`). Pulsa **Deploy Blueprint**.
4. En Google Cloud → Clientes → `entradas-web`, añade la URI de redirección
   `https://entradas-mohamedzy37.onrender.com/api/auth/google/callback`.
5. Los secretos JWT los genera Render; la base de datos se inicializa con los
   datos de demostración al arrancar la API.

### Limitaciones del plan gratuito

- La API se **duerme tras 15 minutos** sin tráfico; la primera petición tarda
  alrededor de un minuto en despertarla.
- La base de datos gratuita **caduca a los 30 días** (con 14 días de gracia para
  pasar a un plan de pago); después se borra.
- Si Render asigna otra URL porque el nombre ya existe, hay que actualizar en
  `render.yaml` `CORS_ORIGINS`, `GOOGLE_REDIRECT_URI` y la regla *rewrite*.

## Login con Google

Es opcional: si no hay credenciales, el botón "Continuar con Google" no aparece.

### 1. Crear las credenciales en Google Cloud

1. Entra en <https://console.cloud.google.com/> y crea un proyecto (por ejemplo, `entradas-app`).
2. Ve a **APIs y servicios → Pantalla de consentimiento de OAuth** (o **Google Auth Platform**):
   - Nombre de la aplicación: `EntradasYa`; correo de asistencia: el tuyo.
   - Público: **Externo**. Mientras esté en modo **Prueba**, añade en "Usuarios de prueba" las cuentas de Google que vayan a entrar (la tuya y la del profesor).
   - Permisos: basta con `openid`, `email` y `profile`, que no son sensibles.
3. Ve a **Credenciales → Crear credenciales → ID de cliente de OAuth**:
   - Tipo de aplicación: **Aplicación web**.
   - **URI de redireccionamiento autorizados** (deben coincidir exactamente):
     - `https://localhost/api/auth/google/callback` (Docker)
     - `http://localhost:5173/api/auth/google/callback` (desarrollo con Vite)
   - No hacen falta "Orígenes de JavaScript autorizados": el navegador no llama a Google desde JavaScript.
4. Copia el **ID de cliente** y el **secreto del cliente**.

### 2. Configurarlas

En el `.env` de la raíz (Docker):

```env
GOOGLE_CLIENT_ID=1234567890-xxxxxxxx.apps.googleusercontent.com
GOOGLE_CLIENT_SECRET=GOCSPX-xxxxxxxxxxxxxxxx
```

y vuelve a crear el backend: `docker compose up -d backend`. La URI de
redirección se deriva de `PUBLIC_ORIGIN`. En desarrollo, pon las mismas dos
variables en `backend/.env` junto con `GOOGLE_REDIRECT_URI`.

### Cómo funciona y por qué es seguro

```
Navegador          Nginx/API                               Google
   │ clic "Continuar con Google"                              │
   ├─▶ GET /api/auth/google/login ──┐                         │
   │   cookie firmada {state, nonce, code_verifier} (10 min)  │
   │◀─ 302 ─────────────────────────┘                         │
   ├─▶ accounts.google.com ?code_challenge&state&nonce ──────▶│ el usuario inicia sesión
   │◀─ 302 /api/auth/google/callback?code&state ◀─────────────┤
   ├─▶ GET /callback: comprueba state ─▶ POST /token (code + verifier + secret)
   │                                   ◀─ id_token (JWT RS256)
   │   verifica firma (JWKS), iss, aud, exp, nonce, email_verified
   │   busca o crea el usuario (rol CLIENT)
   │◀─ 303 /acceder/google + cookie HttpOnly del refresh
   ├─▶ POST /api/auth/refresh ─▶ access token (en memoria)
```

| Amenaza | Defensa |
| --- | --- |
| CSRF en el login (forzar a la víctima a entrar con la cuenta del atacante) | `state` aleatorio, comprobado contra la cookie firmada con comparación en tiempo constante. |
| Robo del `code` en la redirección | **PKCE S256**: sin el `code_verifier`, que nunca sale del backend ni de la cookie HttpOnly, el `code` no sirve. Además, el canje exige el client secret. |
| Reutilización de un ID token | `nonce` ligado a la cookie del intento. |
| ID token falso o de otra aplicación | Firma RS256 verificada con las claves públicas de Google (JWKS), `aud` igual a nuestro client id, `iss` de Google y `exp`. Se rechazan `alg=none` y la confusión de algoritmos. |
| Correo no verificado | Se exige `email_verified = true`. |
| Redirección abierta con `?next=` | Solo se aceptan rutas relativas internas (`/...`, nunca `//` ni `https://`). |
| Script de terceros en la web | No se carga ningún JavaScript de Google: la CSP sigue siendo `script-src 'self'`. |
| Sesión en el servidor | Ninguna: el `state` viaja en una cookie firmada y la sesión final es el mismo JWT stateless. |

Si una cuenta con contraseña tiene el mismo correo verificado, se vincula a
Google (columna `google_sub`). Las cuentas creadas solo con Google no tienen
contraseña y no se puede entrar en ellas con el formulario.

Pruebas sin conexión (simulan a Google con claves RSA locales):

```powershell
cd backend
.venv\Scripts\python.exe scripts\test_google_oauth.py
```

## Puesta en marcha (desarrollo)

Requisitos: Python 3.12+, Node.js 20+ y PostgreSQL en `localhost:5432`.

```powershell
# Backend
cd backend
python -m venv .venv
.venv\Scripts\python.exe -m pip install -r requirements.txt
copy .env.example .env          # y edita los valores
.venv\Scripts\python.exe scripts\init_db.py
.venv\Scripts\python.exe -m uvicorn app.main:app --port 3000 --reload

# Frontend (en otra terminal)
cd frontend
npm install
npm run dev                      # http://localhost:5173
```

Usuarios de demostración (creados por `init_db.py`):

| Rol | Email | Contraseña |
| --- | --- | --- |
| CLIENT | `ana.garcia@ejemplo.com` | `demo1234` |
| MANAGER | `gestor@entradas.com` | `Gestor1234` |
| ADMIN | `admin@entradas.com` | `Admin1234` |

> Son credenciales de demostración para el entorno local. En producción se
> deben cambiar o eliminar.

## App móvil (Android)

App **nativa en Kotlin** con Jetpack Compose en [`android/`](android/README.md):
catálogo, compra con pago simulado, entradas con código QR, validación en la
puerta (MANAGER/ADMIN) y la misma sesión segura que la web (access en memoria,
refresh en cookie `HttpOnly` cifrada con el Android Keystore). Usa **Firebase**
como plataforma de respaldo: Analytics y Crashlytics (con consentimiento),
notificaciones push de eventos nuevos enviadas por el backend y App
Distribution. El CI compila el APK en cada `push` y lo reparte a los testers.

## Pruebas

Pruebas funcionales (pytest) y de carga y estrés (Locust, 420 usuarios
simultáneos): ver [`pruebas/README.md`](pruebas/README.md).

### Pruebas unitarias del backend

Sin base de datos ni red: hash de contraseñas (Argon2id), access y refresh
tokens JWT (caducidad, firma falsa, token manipulado, `alg=none`, uno usado
en lugar del otro), validación de entradas, configuración segura de producción
y login con Google (redirección abierta, PKCE y ataques al ID token).

```powershell
cd backend
.venv\Scripts\python.exe -m pip install -r requirements-dev.txt
.venv\Scripts\python.exe -m pytest -v
```

### Integración continua (GitHub Actions)

El workflow [`.github/workflows/tests.yml`](.github/workflows/tests.yml) se
ejecuta en cada `push` y *pull request* a `main` (y a mano desde la pestaña
**Actions** con *Run workflow*). Tiene cinco trabajos:

| Trabajo | Qué hace |
|---|---|
| **Backend (pytest)** | Instala `backend/requirements-dev.txt` y ejecuta `backend/tests`. |
| **Frontend (TypeScript + build)** | `npm ci` y `npm run build` (comprobación de tipos y compilación). |
| **Android (pruebas, lint y APK)** | Valida el Gradle Wrapper, ejecuta las pruebas unitarias (JUnit + MockWebServer) y el lint, y genera el APK como artefacto. |
| **Dependencias (SCA, SBOM e imágenes)** | `pip-audit` y `npm audit` **bloqueantes**, SBOM en CycloneDX con Syft y escaneo de las imágenes Docker con Grype (falla con vulnerabilidades críticas que tengan arreglo). |
| **Funcionales, E2E y carga** | Solo si los tres anteriores pasan. Genera un `.env` con secretos aleatorios, levanta la aplicación completa con `docker compose` (PostgreSQL + API + Nginx con HTTPS), ejecuta `pruebas/funcionales`, `pruebas/e2e` con Chrome sin ventana y una prueba de carga con Locust (420 usuarios, 3 min). `pruebas/estres/comprobar_umbrales.py` hace fallar el pipeline si no se cumplen los criterios de rendimiento. Al final borra contenedores, volúmenes y `.env`. |

Los informes HTML y JUnit de pytest, las capturas de Selenium, el informe de
Locust, las auditorías y los SBOM se descargan como artefactos desde la página
del run, y la tabla de umbrales de rendimiento aparece en su resumen. Si falla
algún paso se muestran los logs de los contenedores. El workflow solo tiene
permiso de lectura sobre el repositorio y no usa ningún secreto de GitHub.

### Análisis de dependencias

- **Dependabot** ([`.github/dependabot.yml`](.github/dependabot.yml)) revisa
  cada lunes las dependencias de Python (`backend`, `pruebas`), npm
  (`frontend`), las imágenes base de Docker y las acciones de GitHub, y abre
  un *pull request* por actualización. El pipeline se ejecuta en cada PR.
- **Versiones fijadas**: `frontend/package-lock.json` y rangos acotados en
  `backend/requirements*.txt` y `pruebas/requirements.txt`.
- **Auditoría en CI** (bloqueante): `pip-audit` y `npm audit --omit=dev --audit-level=high`.
- **SBOM** (CycloneDX) de las dos imágenes y del código del backend y el
  frontend, guardado como artefacto `analisis-dependencias` en cada ejecución.
- **Escaneo de imágenes** con Grype: falla con vulnerabilidades críticas que
  tengan versión corregida; el resto queda en el informe.

Resultado del primer análisis (16/12/2026):

| Dependencia | Hallazgo | Decisión |
|---|---|---|
| `react-router` / `react-router-dom` 7.18.4 (frontend) | 2 vulnerabilidades altas: GHSA-2rq8-3rm6-2w8f (DoS en renderizado SSR) y GHSA-qhgm-jj2j-75wj (*prototype pollution*) | **Corregido**: actualizado a 7.18.7 (`npm audit fix`). |
| `dnspython` 2.8.0 (backend, dependencia indirecta de `email-validator`) | CVE-2026-114605 y CVE-2026-128089, corregidas en 2.9.0 / 2.9.2 | **Riesgo aceptado temporalmente**: la versión corregida aún no está publicada en PyPI y la API valida los emails con `check_deliverability=False`, por lo que nunca hace consultas DNS ni ejecuta el código afectado. Se excluyen solo esos dos identificadores en `pip-audit`; Dependabot propondrá la actualización en cuanto salga. |
| Imagen del frontend (`nginx-unprivileged:stable-alpine`) | Grype: vulnerabilidades en `libxml2`, `libxslt` y `libexpat` (alguna crítica), con arreglo aún no publicado en Alpine 3.24 | **Corregido**: esas librerías solo las usan módulos opcionales de Nginx que no se cargan (XSLT, image-filter, njs, GeoIP). Se cambia a la variante `stable-alpine-slim`, que no los incluye (menos superficie de ataque), y se añade `apk upgrade` para los parches ya publicados. |
| Nginx 1.30.6 de la imagen del frontend | Grype: 5 vulnerabilidades **críticas** en el propio Nginx (CVE-2026-123007, -123633, -123634, -121810, -113425), corregidas en 1.30.7 | **Corregido**: el proyecto movió sus imágenes de `nginxinc/nginx-unprivileged` (congelada en 1.30.6) a `nginx/nginx-unprivileged`. Se cambia el `FROM` al registro oficial actual (Nginx estable 1.30.9). La imagen del backend: 0 críticas. |
| Dependencias de `pruebas/` | Sin vulnerabilidades conocidas | — |

### Prueba de humo

Con la API en marcha:

```powershell
cd backend
.venv\Scripts\python.exe scripts\smoke_test.py
```
