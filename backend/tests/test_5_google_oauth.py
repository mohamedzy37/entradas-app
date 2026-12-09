"""Login con Google: redireccion segura, PKCE y verificacion del ID token."""

from __future__ import annotations

import base64
import hashlib
import subprocess
import sys
from pathlib import Path

import pytest

from app.google_oauth import pkce_challenge, safe_next

SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "test_google_oauth.py"


@pytest.mark.parametrize("ruta", ["/", "/mis-entradas", "/eventos/abc?x=1"])
def test_safe_next_acepta_rutas_propias(ruta):
    assert safe_next(ruta) == ruta


@pytest.mark.parametrize(
    "ruta",
    [None, "", "https://evil.com", "//evil.com", "/\\evil.com", "evil.com", "/a\nb", "/" + "a" * 250],
    ids=["none", "vacio", "absoluta", "protocol-relative", "barra-invertida", "sin-barra", "salto-linea", "larga"],
)
def test_safe_next_bloquea_redirecciones_abiertas(ruta):
    assert safe_next(ruta) == "/"


def test_pkce_s256_vector_rfc7636():
    # Ejemplo del apendice B de la RFC 7636.
    verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    assert pkce_challenge(verifier) == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"


def test_pkce_sin_relleno():
    reto = pkce_challenge("x" * 64)
    esperado = base64.urlsafe_b64encode(hashlib.sha256(b"x" * 64).digest()).rstrip(b"=").decode()
    assert reto == esperado and "=" not in reto


def test_script_de_ataques_al_id_token():
    """Ejecuta scripts/test_google_oauth.py (state, nonce, firma, alg=none...)."""
    resultado = subprocess.run(
        [sys.executable, str(SCRIPT)], capture_output=True, text=True, timeout=120
    )
    print(resultado.stdout)
    assert resultado.returncode == 0, resultado.stdout + resultado.stderr
    assert "FAIL" not in resultado.stdout
