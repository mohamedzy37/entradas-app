"""Notificaciones push (FCM HTTP v1) sin red: se simula la respuesta de Google."""

from __future__ import annotations

import io
import json
import urllib.parse

import jwt
import pytest
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa

from app import notificaciones as n
from app.config import settings


@pytest.fixture
def clave():
    return rsa.generate_private_key(public_exponent=65537, key_size=2048)


@pytest.fixture
def cuenta(monkeypatch, clave):
    pem = clave.private_bytes(
        serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption(),
    ).decode()
    datos = {
        "type": "service_account",
        "project_id": "entradasya-pruebas",
        "client_email": "ci@entradasya-pruebas.iam.gserviceaccount.com",
        "private_key": pem,
        # Aunque el JSON diga otra cosa, el token se pide SIEMPRE a Google.
        "token_uri": "https://atacante.example/token",
    }
    monkeypatch.setattr(settings, "FIREBASE_SERVICE_ACCOUNT_JSON", json.dumps(datos))
    n._cache.update({"token": None, "caduca": 0.0})
    return datos


class _Respuesta(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False


def test_sin_credenciales_no_se_envia_nada(monkeypatch):
    monkeypatch.setattr(settings, "FIREBASE_SERVICE_ACCOUNT_JSON", "")
    llamadas = []
    monkeypatch.setattr(n.urllib.request, "urlopen", lambda *a, **k: llamadas.append(a))
    assert n.push_activo() is False
    assert n.avisar_nuevo_evento("Concierto", "concierto", "20/12/2026 21:00", "Wizink") is False
    assert llamadas == []


def test_json_invalido_desactiva_las_notificaciones(monkeypatch):
    monkeypatch.setattr(settings, "FIREBASE_SERVICE_ACCOUNT_JSON", "{no es json")
    assert n.credenciales() is None
    monkeypatch.setattr(settings, "FIREBASE_SERVICE_ACCOUNT_JSON", '{"project_id": "x"}')
    assert n.credenciales() is None


def test_envia_al_tema_con_token_oauth_firmado(monkeypatch, cuenta, clave):
    peticiones = []

    def falso_urlopen(peticion, timeout=None):
        peticiones.append(peticion)
        if peticion.full_url == n.TOKEN_URI:
            return _Respuesta(json.dumps({"access_token": "ya29.token", "expires_in": 3600}).encode())
        return _Respuesta(b'{"name": "projects/entradasya-pruebas/messages/1"}')

    monkeypatch.setattr(n.urllib.request, "urlopen", falso_urlopen)

    assert n.avisar_nuevo_evento("Concierto de Navidad", "concierto-de-navidad", "20/12/2026 21:00", "WiZink") is True

    token_req, fcm_req = peticiones
    # 1) El JWT va a Google (no al token_uri del JSON) y esta firmado con la clave.
    assert token_req.full_url == "https://oauth2.googleapis.com/token"
    form = urllib.parse.parse_qs(token_req.data.decode())
    afirmacion = jwt.decode(
        form["assertion"][0],
        clave.public_key(),
        algorithms=["RS256"],
        audience="https://oauth2.googleapis.com/token",
    )
    assert afirmacion["iss"] == cuenta["client_email"]
    assert afirmacion["scope"] == n.SCOPE
    # 2) Mensaje al tema "eventos" con el slug para abrir el evento en la app.
    assert fcm_req.full_url == "https://fcm.googleapis.com/v1/projects/entradasya-pruebas/messages:send"
    assert fcm_req.get_header("Authorization") == "Bearer ya29.token"
    mensaje = json.loads(fcm_req.data)["message"]
    assert mensaje["topic"] == "eventos"
    assert mensaje["notification"]["title"] == "Nuevo evento: Concierto de Navidad"
    assert mensaje["data"] == {"slug": "concierto-de-navidad"}


def test_el_token_se_reutiliza_mientras_no_caduca(monkeypatch, cuenta):
    urls = []

    def falso_urlopen(peticion, timeout=None):
        urls.append(peticion.full_url)
        if peticion.full_url == n.TOKEN_URI:
            return _Respuesta(b'{"access_token": "t", "expires_in": 3600}')
        return _Respuesta(b"{}")

    monkeypatch.setattr(n.urllib.request, "urlopen", falso_urlopen)
    n.avisar_nuevo_evento("A", "a", "", "")
    n.avisar_nuevo_evento("B", "b", "", "")
    assert urls.count(n.TOKEN_URI) == 1


def test_un_fallo_de_red_no_lanza_excepcion(monkeypatch, cuenta):
    def roto(*args, **kwargs):
        raise OSError("sin red")

    monkeypatch.setattr(n.urllib.request, "urlopen", roto)
    assert n.avisar_nuevo_evento("A", "a", "", "") is False
