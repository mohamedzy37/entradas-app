"""Comprueba los criterios de aceptacion de rendimiento con el CSV de Locust.

Uso:
    python estres/comprobar_umbrales.py resultados/carga-ci_stats.csv

Termina con codigo 1 si se incumple algun umbral, para que el pipeline de CI
falle. Si existe GITHUB_STEP_SUMMARY, escribe la tabla en el resumen del run.

Criterios (los mismos que en pruebas/README.md):
    - Errores < 1 % de las peticiones.
    - Percentil 95 del catalogo (/api/events...) < 500 ms.
    - Percentil 95 de login y registro < 2 s.
    - Percentil 95 de reservar y pagar < 1 s.
"""

from __future__ import annotations

import csv
import os
import sys

MAX_ERRORES = 0.01  # 1 %

# (prefijo del nombre en Locust, descripcion, p95 maximo en ms)
UMBRALES = [
    ("/api/events", "Catalogo", 500),
    ("/api/auth/login", "Login", 2000),
    ("/api/auth/register", "Registro", 2000),
    ("/api/orders (reservar)", "Reservar", 1000),
    ("/api/orders/[ref]/pay", "Pagar", 1000),
]


def _numero(texto: str) -> float | None:
    try:
        return float(texto)
    except (TypeError, ValueError):
        return None


def main(ruta: str) -> int:
    with open(ruta, newline="", encoding="utf-8") as fichero:
        filas = list(csv.DictReader(fichero))

    total = next((f for f in filas if f["Name"] == "Aggregated"), None)
    if total is None or int(total["Request Count"]) == 0:
        print("No hay peticiones en el CSV de Locust: la prueba no se ejecuto.")
        return 1

    resultados: list[tuple[str, str, str, bool]] = []
    peticiones = int(total["Request Count"])
    fallos = int(total["Failure Count"])
    ratio = fallos / peticiones
    resultados.append(
        ("Errores", f"{fallos} de {peticiones} ({ratio:.2%})", f"< {MAX_ERRORES:.0%}", ratio < MAX_ERRORES)
    )

    for prefijo, descripcion, maximo in UMBRALES:
        grupo = [f for f in filas if f["Name"].startswith(prefijo) and f["Name"] != "Aggregated"]
        p95s = [_numero(f["95%"]) for f in grupo if int(f["Request Count"]) > 0]
        p95s = [v for v in p95s if v is not None]
        if not p95s:
            resultados.append((f"p95 {descripcion}", "sin peticiones", f"< {maximo} ms", False))
            continue
        peor = max(p95s)
        resultados.append((f"p95 {descripcion}", f"{peor:.0f} ms", f"< {maximo} ms", peor < maximo))

    rps = _numero(total.get("Requests/s")) or 0
    lineas = [
        "### Prueba de carga (Locust, 420 usuarios)",
        "",
        f"{peticiones} peticiones, {rps:.1f} peticiones/s, p95 global {total['95%']} ms.",
        "",
        "| Criterio | Resultado | Objetivo | |",
        "|---|---|---|---|",
    ]
    lineas += [f"| {c} | {r} | {o} | {'OK' if ok else 'FALLA'} |" for c, r, o, ok in resultados]
    texto = "\n".join(lineas)
    print(texto)

    resumen = os.environ.get("GITHUB_STEP_SUMMARY")
    if resumen:
        with open(resumen, "a", encoding="utf-8") as fichero:
            fichero.write(texto + "\n")

    if all(ok for *_, ok in resultados):
        print("\nTodos los umbrales se cumplen.")
        return 0
    print("\nSe incumple al menos un umbral de rendimiento.")
    return 1


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1]))
