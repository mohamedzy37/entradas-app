"""Notificaciones push a la app Android con Firebase Cloud Messaging (API HTTP v1).

Cuando se publica un evento nuevo, el backend envia un aviso al tema
`eventos`, al que se suscriben las apps que tienen activados los avisos.

Credenciales: la clave JSON de una cuenta de servicio de Firebase, en la
variable de entorno FIREBASE_SERVICE_ACCOUNT_JSON (secreto: nunca en el repo).
Si no esta definida, las notificaciones se desactivan sin errores.

No se usa ningun SDK: se firma un JWT (RS256, con PyJWT) para obtener un token
OAuth2 de Google y se llama a la API REST de FCM con la libreria estandar.
El envio se hace en segundo plano y un fallo nunca afecta a la peticion.
"""

from __future__ import annotations

import json
import logging
import threading
import time
import urllib.parse
import urllib.request
from typing import Any

import jwt

from .config import settings

log = logging.getLogger("entradas.notificaciones")

TEMA_EVENTOS = "eventos"
TOKEN_URI = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
FCM_URL = "https://fcm.googleapis.com/v1/projects/{proyecto}/messages:send"

_cache_lock = threading.Lock()
_cache: dict[str, Any] = {"token": None, "caduca": 0.0}


def credenciales() -> dict[str, Any] | None:
    """Cuenta de servicio, o None si no esta configurada o no es valida."""
    texto = settings.FIREBASE_SERVICE_ACCOUNT_JSON.strip()
    if not texto:
        return None
    try:
        datos = json.loads(texto)
    except ValueError:
        log.error("FIREBASE_SERVICE_ACCOUNT_JSON no es un JSON valido")
        return None
    if not all(datos.get(k) for k in ("project_id", "client_email", "private_key")):
        log.error("FIREBASE_SERVICE_ACCOUNT_JSON no es una cuenta de servicio completa")
        return None
    return datos


def push_activo() -> bool:
    return credenciales() is not None


def _token_acceso(cred: dict[str, Any]) -> str:
    """Token OAuth2 (1 h) obtenido con un JWT firmado por la cuenta de servicio."""
    with _cache_lock:
        if _cache["token"] and _cache["caduca"] > time.time() + 60:
            return _cache["token"]
        ahora = int(time.time())
        # El destino del token es SIEMPRE el de Google (no el que diga el JSON),
        # para no enviar la firma a otro sitio si la configuracion se manipula.
        afirmacion = jwt.encode(
            {
                "iss": cred["client_email"],
                "scope": SCOPE,
                "aud": TOKEN_URI,
                "iat": ahora,
                "exp": ahora + 3600,
            },
            cred["private_key"],
            algorithm="RS256",
        )
        cuerpo = urllib.parse.urlencode(
            {"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": afirmacion}
        ).encode()
        peticion = urllib.request.Request(
            TOKEN_URI, data=cuerpo, headers={"Content-Type": "application/x-www-form-urlencoded"}
        )
        with urllib.request.urlopen(peticion, timeout=10) as respuesta:  # noqa: S310 - URL fija https
            datos = json.load(respuesta)
        _cache["token"] = datos["access_token"]
        _cache["caduca"] = time.time() + int(datos.get("expires_in", 3600))
        return _cache["token"]


def mensaje_tema(tema: str, titulo: str, cuerpo: str, datos: dict[str, str]) -> dict[str, Any]:
    return {
        "message": {
            "topic": tema,
            "notification": {"title": titulo[:100], "body": cuerpo[:200]},
            "data": {k: str(v)[:200] for k, v in datos.items()},
            "android": {"priority": "HIGH", "notification": {"channel_id": TEMA_EVENTOS}},
        }
    }


def enviar_a_tema(tema: str, titulo: str, cuerpo: str, datos: dict[str, str]) -> bool:
    """Envia una notificacion a un tema. Devuelve False si no se pudo (sin excepciones)."""
    cred = credenciales()
    if cred is None:
        return False
    try:
        token = _token_acceso(cred)
        peticion = urllib.request.Request(
            FCM_URL.format(proyecto=urllib.parse.quote(cred["project_id"], safe="")),
            data=json.dumps(mensaje_tema(tema, titulo, cuerpo, datos)).encode(),
            headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
        )
        with urllib.request.urlopen(peticion, timeout=10):  # noqa: S310 - URL fija https
            pass
        log.info("Notificacion enviada al tema %s", tema)
        return True
    except Exception as error:  # noqa: BLE001 - una notificacion nunca debe romper la API
        log.warning("No se pudo enviar la notificacion push: %s", error)
        return False


def avisar_nuevo_evento(titulo: str, slug: str, fecha: str, recinto: str) -> bool:
    return enviar_a_tema(
        TEMA_EVENTOS,
        f"Nuevo evento: {titulo}",
        f"{fecha} · {recinto}",
        {"slug": slug},
    )
