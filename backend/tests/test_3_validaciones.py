"""Validacion de entradas (Pydantic) y utilidades."""

from __future__ import annotations

from datetime import datetime, timezone

import pytest
from pydantic import ValidationError

from app.schemas import CreateOrderInput, LoginInput, PayOrderInput, RegisterInput
from app.utils import format_money, iso, pagination_meta

AHORA = datetime.now(timezone.utc).year


def test_registro_valido_normaliza_email():
    datos = RegisterInput(name="  Ana  ", email="  Ana@Ejemplo.COM ", password="clave1234")
    assert datos.email == "ana@ejemplo.com"
    assert datos.name == "Ana"


@pytest.mark.parametrize(
    "password",
    ["corta1", "sinnumeros", "12345678", "a1" * 51],
    ids=["menos-de-8", "sin-numero", "sin-letra", "mas-de-100"],
)
def test_registro_rechaza_contrasenas_debiles(password):
    with pytest.raises(ValidationError):
        RegisterInput(name="Ana", email="ana@ejemplo.com", password=password)


@pytest.mark.parametrize("email", ["no-es-email", "a@", "@b.com", ""])
def test_registro_rechaza_emails_invalidos(email):
    with pytest.raises(ValidationError):
        RegisterInput(name="Ana", email=email, password="clave1234")


def test_login_normaliza_email():
    assert LoginInput(email=" X@Y.COM", password="p").email == "x@y.com"


def test_pedido_sin_entradas_rechazado():
    with pytest.raises(ValidationError):
        CreateOrderInput(buyer={"name": "Ana", "email": "ana@ejemplo.com"}, items=[])


@pytest.mark.parametrize("cantidad", [0, -1, 51])
def test_pedido_con_cantidad_fuera_de_rango(cantidad):
    with pytest.raises(ValidationError):
        CreateOrderInput(
            buyer={"name": "Ana", "email": "ana@ejemplo.com"},
            items=[{"ticketTypeId": "tt_1", "quantity": cantidad}],
        )


def _pago(**cambios):
    datos = {
        "cardNumber": "4242 4242 4242 4242",
        "cardHolder": "Ana Garcia",
        "expiryMonth": 12,
        "expiryYear": AHORA + 1,
        "cvv": "123",
    }
    datos.update(cambios)
    return PayOrderInput(**datos)


def test_pago_valido_quita_espacios_de_la_tarjeta():
    assert _pago().card_number == "4242424242424242"


@pytest.mark.parametrize(
    "cambio",
    [
        {"cardNumber": "1234"},
        {"cardNumber": "4242-4242-4242-4242"},
        {"cvv": "12"},
        {"cvv": "abc"},
        {"expiryMonth": 13},
        {"expiryYear": AHORA - 1},
        {"cardHolder": "A"},
    ],
    ids=["tarjeta-corta", "tarjeta-con-guiones", "cvv-corto", "cvv-letras", "mes-13", "anio-pasado", "titular-corto"],
)
def test_pago_invalido(cambio):
    with pytest.raises(ValidationError):
        _pago(**cambio)


def test_formato_de_dinero_en_euros():
    assert format_money(123456, "EUR") == "1.234,56 €"
    assert format_money(3000, "usd") == "30,00 USD"


def test_fechas_en_iso_utc():
    assert iso(datetime(2026, 1, 2, 3, 4, 5, tzinfo=timezone.utc)) == "2026-01-02T03:04:05.000Z"
    assert iso(None) is None


def test_paginacion():
    meta = pagination_meta(total=45, page=2, limit=20)
    assert meta["totalPages"] == 3
    assert meta["hasNext"] is True and meta["hasPrev"] is True
    assert pagination_meta(0, 1, 20)["totalPages"] == 0
