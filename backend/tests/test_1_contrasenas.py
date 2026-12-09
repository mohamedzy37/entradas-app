"""Hash de contrasenas con Argon2id."""

from app import security


def test_hash_no_guarda_la_contrasena_en_claro():
    h = security.hash_password("Secreto123")
    assert "Secreto123" not in h
    assert h.startswith("$argon2id$")


def test_dos_hashes_de_la_misma_contrasena_son_distintos():
    # Sal aleatoria: el mismo texto no produce el mismo hash.
    assert security.hash_password("Secreto123") != security.hash_password("Secreto123")


def test_verifica_la_contrasena_correcta():
    h = security.hash_password("Secreto123")
    assert security.verify_password(h, "Secreto123") is True


def test_rechaza_la_contrasena_incorrecta():
    h = security.hash_password("Secreto123")
    assert security.verify_password(h, "secreto123") is False


def test_un_hash_corrupto_no_lanza_excepcion():
    assert security.verify_password("no-es-un-hash", "Secreto123") is False
    assert security.password_needs_rehash("no-es-un-hash") is True


def test_hash_actual_no_necesita_rehash():
    assert security.password_needs_rehash(security.hash_password("Secreto123")) is False


def test_dummy_verify_no_falla():
    # Se usa cuando el email no existe, para igualar tiempos (anti-enumeracion).
    security.dummy_verify("loquesea")
