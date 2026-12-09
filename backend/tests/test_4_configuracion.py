"""Configuracion segura: secretos y validaciones de arranque."""

from __future__ import annotations

import pytest
from pydantic import ValidationError

from app.config import Settings, get_settings


def test_secreto_jwt_corto_rechazado():
    with pytest.raises(ValidationError):
        Settings(JWT_SECRET="corto")


def test_entorno_desconocido_rechazado():
    with pytest.raises(ValidationError):
        Settings(ENVIRONMENT="staging")


@pytest.mark.parametrize("prefijo", ["postgres://", "postgresql://"])
def test_database_url_fuerza_psycopg2(prefijo):
    s = Settings(DATABASE_URL=f"{prefijo}u:p@host:5432/db")
    assert s.DATABASE_URL == "postgresql+psycopg2://u:p@host:5432/db"


def test_produccion_desactiva_docs_y_activa_cookie_secure():
    s = Settings(ENVIRONMENT="production")
    assert s.docs_enabled is False
    assert s.cookie_secure is True


def test_desarrollo_no_exige_cookie_secure():
    s = Settings(ENVIRONMENT="development")
    assert s.cookie_secure is False


def _arrancar(monkeypatch, **variables):
    for nombre, valor in variables.items():
        monkeypatch.setenv(nombre, valor)
    return get_settings.__wrapped__()


def test_produccion_no_arranca_con_secretos_de_desarrollo(monkeypatch):
    with pytest.raises(RuntimeError):
        _arrancar(
            monkeypatch,
            ENVIRONMENT="production",
            JWT_SECRET="dev-secret-cambiar-en-produccion-0123456789abcdef",
        )


def test_produccion_no_arranca_con_secretos_iguales(monkeypatch):
    with pytest.raises(RuntimeError):
        _arrancar(monkeypatch, ENVIRONMENT="production", JWT_SECRET="c" * 64, JWT_REFRESH_SECRET="c" * 64)


def test_produccion_arranca_con_secretos_buenos(monkeypatch):
    s = _arrancar(monkeypatch, ENVIRONMENT="production", JWT_SECRET="d" * 64, JWT_REFRESH_SECRET="e" * 64)
    assert s.is_production
