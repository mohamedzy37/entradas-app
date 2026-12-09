"""Configuracion comun de las pruebas unitarias del backend.

Son pruebas sin base de datos ni red: importan los modulos de `app` y comprueban
su logica de seguridad y validacion. Las variables de entorno se fijan ANTES de
importar `app`, porque la configuracion se lee al importar.
"""

from __future__ import annotations

import os
import sys
from pathlib import Path

os.environ.setdefault("ENVIRONMENT", "test")
os.environ.setdefault("JWT_SECRET", "a" * 64)
os.environ.setdefault("JWT_REFRESH_SECRET", "b" * 64)
os.environ.setdefault(
    "DATABASE_URL", "postgresql+psycopg2://pruebas:pruebas@127.0.0.1:5432/pruebas"
)

BACKEND = Path(__file__).resolve().parents[1]
if str(BACKEND) not in sys.path:
    sys.path.insert(0, str(BACKEND))

import pytest  # noqa: E402

from app.models import User, UserRole  # noqa: E402


@pytest.fixture
def usuario() -> User:
    """Usuario en memoria (no se guarda en ninguna base de datos)."""
    return User(
        id="usr_prueba",
        email="cliente@ejemplo.com",
        name="Cliente Prueba",
        password_hash="x",
        role=UserRole.CLIENT,
        is_active=True,
        token_version=0,
    )
