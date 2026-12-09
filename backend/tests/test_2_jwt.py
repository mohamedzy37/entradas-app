"""Access y refresh tokens JWT (sesion stateless)."""

from __future__ import annotations

import base64
import json
import time

import jwt
import pytest

from app import security
from app.config import settings
from app.errors import ApiError


def _firmar(payload: dict, secreto: str, alg: str = "HS256") -> str:
    return jwt.encode(payload, secreto, algorithm=alg)


def _base(**extra) -> dict:
    ahora = int(time.time())
    datos = {
        "sub": "usr_prueba",
        "type": "access",
        "ver": 0,
        "iss": settings.JWT_ISSUER,
        "aud": settings.JWT_AUDIENCE,
        "iat": ahora,
        "exp": ahora + 600,
    }
    datos.update(extra)
    return datos


# --- Access token ---------------------------------------------------------------


def test_access_token_valido(usuario):
    token, vida = security.create_access_token(usuario)
    assert vida == settings.ACCESS_TOKEN_TTL_MINUTES * 60
    datos = security.decode_access_token(token)
    assert datos["sub"] == usuario.id
    assert datos["role"] == "CLIENT"
    assert datos["type"] == "access"
    assert datos["ver"] == 0


def test_access_token_caduca_en_15_minutos(usuario):
    token, _ = security.create_access_token(usuario)
    datos = jwt.decode(token, options={"verify_signature": False})
    assert datos["exp"] - datos["iat"] == 15 * 60


def test_access_token_caducado():
    token = _firmar(_base(iat=int(time.time()) - 3600, exp=int(time.time()) - 10), settings.JWT_SECRET)
    with pytest.raises(ApiError) as error:
        security.decode_access_token(token)
    assert error.value.status_code == 401


def test_access_token_con_firma_falsa():
    token = _firmar(_base(), "otro-secreto-cualquiera-de-al-menos-32-caracteres")
    with pytest.raises(ApiError):
        security.decode_access_token(token)


def test_access_token_manipulado(usuario):
    # Se cambia el rol a ADMIN en el cuerpo y se conserva la firma original.
    token, _ = security.create_access_token(usuario)
    cabecera, _cuerpo, firma = token.split(".")
    datos = jwt.decode(token, options={"verify_signature": False})
    datos["role"] = "ADMIN"
    cuerpo = base64.urlsafe_b64encode(json.dumps(datos).encode()).rstrip(b"=").decode()
    with pytest.raises(ApiError):
        security.decode_access_token(f"{cabecera}.{cuerpo}.{firma}")


def test_access_token_alg_none_rechazado():
    token = jwt.encode(_base(), key=None, algorithm="none")
    with pytest.raises(ApiError):
        security.decode_access_token(token)


@pytest.mark.parametrize("campo", ["exp", "sub", "type", "ver", "iat"])
def test_access_token_sin_campo_obligatorio(campo):
    datos = _base()
    datos.pop(campo)
    with pytest.raises(ApiError):
        security.decode_access_token(_firmar(datos, settings.JWT_SECRET))


def test_access_token_con_audiencia_ajena():
    with pytest.raises(ApiError):
        security.decode_access_token(_firmar(_base(aud="otra-web"), settings.JWT_SECRET))


def test_access_token_con_emisor_ajeno():
    with pytest.raises(ApiError):
        security.decode_access_token(_firmar(_base(iss="otro-emisor"), settings.JWT_SECRET))


# --- Refresh token --------------------------------------------------------------


def test_refresh_token_valido(usuario):
    token, vida = security.create_refresh_token(usuario)
    assert vida == settings.refresh_ttl_seconds
    datos = security.decode_refresh_token(token)
    assert datos["type"] == "refresh"
    assert datos["sub"] == usuario.id


def test_refresh_conserva_auth_time_al_rotar(usuario):
    # La rotacion no alarga la sesion: la caducidad cuenta desde el login original.
    hace_un_dia = int(time.time()) - 86400
    token, vida = security.create_refresh_token(usuario, auth_time=hace_un_dia)
    datos = security.decode_refresh_token(token)
    assert datos["auth_time"] == hace_un_dia
    assert datos["exp"] == hace_un_dia + settings.refresh_ttl_seconds
    assert vida <= settings.refresh_ttl_seconds - 86400 + 2


def test_refresh_con_sesion_maxima_superada(usuario):
    muy_antiguo = int(time.time()) - settings.refresh_ttl_seconds - 60
    token, vida = security.create_refresh_token(usuario, auth_time=muy_antiguo)
    assert vida == 0
    with pytest.raises(ApiError):
        security.decode_refresh_token(token)


def test_access_no_sirve_como_refresh(usuario):
    token, _ = security.create_access_token(usuario)
    with pytest.raises(ApiError):
        security.decode_refresh_token(token)


def test_refresh_no_sirve_como_access(usuario):
    token, _ = security.create_refresh_token(usuario)
    with pytest.raises(ApiError):
        security.decode_access_token(token)


def test_refresh_firmado_con_secreto_de_access_rechazado(usuario):
    # Aunque tenga type=refresh, debe estar firmado con JWT_REFRESH_SECRET.
    datos = _base(type="refresh", auth_time=int(time.time()))
    with pytest.raises(ApiError):
        security.decode_refresh_token(_firmar(datos, settings.JWT_SECRET))


def test_cada_token_tiene_jti_distinto(usuario):
    a, _ = security.create_access_token(usuario)
    b, _ = security.create_access_token(usuario)
    ja = jwt.decode(a, options={"verify_signature": False})["jti"]
    jb = jwt.decode(b, options={"verify_signature": False})["jti"]
    assert ja != jb


def test_token_version_viaja_en_el_token(usuario):
    usuario.token_version = 7
    token, _ = security.create_access_token(usuario)
    assert security.decode_access_token(token)["ver"] == 7
