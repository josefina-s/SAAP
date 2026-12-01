"""Genera docs/08-planilla-de-casos-de-prueba.md a partir de los casos (pruebas/api/casos) y de los
resultados guardados por pruebas/api/ejecutar.py (pruebas/resultados/api-*.json).

Uso:
    python pruebas/generar_planilla.py

Los casos son la fuente de verdad: para cambiar un paso o un resultado esperado se edita el caso
en pruebas/api/casos/ y se vuelve a generar la planilla.
"""

import json
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RAIZ / "pruebas" / "api"))
sys.stdout.reconfigure(encoding="utf-8")

import casos  # noqa: E402,F401
from registro import CASOS, REQUISITOS  # noqa: E402

CASOS_DE_USO = {
    "CU-01": "Registrar / Iniciar sesión",
    "CU-02": "Cargar materia y disponibilidad horaria",
    "CU-03": "Generar plan de estudio automático",
    "CU-04": "Replanificar automáticamente ante un cambio",
    "CU-05": "Conversar con el agente planificador para construir el plan",
    "CU-06": "Recibir alerta del agente de seguimiento",
    "CU-07": "Registrar y valorar una sesión de estudio",
    "CU-08": "Cargar material de estudio",
    "CU-09": "Consultar dashboard de cumplimiento y métricas",
    "CU-10": "Solicitar resumen académico personalizado al agente",
    "Transversal": "Requisitos transversales",
}
NOMBRE_MODO = {"simulado": "asistente simulado", "sin-ia": "Kimi sin API key", "kimi": "Kimi con API key"}


def cargar_resultados():
    resultados = {}
    for archivo in sorted((RAIZ / "pruebas" / "resultados").glob("api-*.json")):
        datos = json.loads(archivo.read_text(encoding="utf-8"))
        resultados[datos["modo"]] = datos
    return resultados


def veredicto(id_, resultados):
    """(texto de la celda, estado global) según lo que dio el caso en cada modo en que se corrió."""
    ok, mal = [], []
    for modo, datos in resultados.items():
        r = datos["resultados"].get(id_)
        if not r or r["estado"] == "OMITIDO":
            continue
        (ok if r["estado"] == "OK" else mal).append(NOMBRE_MODO.get(modo, modo))
    if mal:
        return "❌ FALLA (" + ", ".join(mal) + ")", "FALLA"
    if ok:
        return "✅ Aprobado<br><sub>" + "; ".join(ok) + "</sub>", "OK"
    return "⚪ No ejecutado", "NO_EJECUTADO"


def celda(lista):
    return "<br>".join(f"{i}. {p}" for i, p in enumerate(lista, start=1)) if len(lista) > 1 else lista[0]


def main():
    resultados = cargar_resultados()
    if not resultados:
        raise SystemExit("No hay resultados: corré primero python pruebas/api/ejecutar.py")

    fechas = sorted(d["fecha"] for d in resultados.values())
    estados = {c["id"]: veredicto(c["id"], resultados)[1] for c in CASOS}
    total, ok = len(CASOS), sum(1 for e in estados.values() if e == "OK")
    fallan = [i for i, e in estados.items() if e == "FALLA"]
    sin_correr = [i for i, e in estados.items() if e == "NO_EJECUTADO"]

    L = []
    L.append("# Planilla de casos de prueba\n")
    L.append("Entregable de la tesis: casos de prueba de los 10 casos de uso aprobados (`02-casos-de-uso.md`), con su ejecución. "
             "**Este archivo se genera** con `python pruebas/generar_planilla.py` a partir de los casos ejecutables "
             "(`pruebas/api/casos/`) y de los resultados de la última ejecución (`pruebas/resultados/`): "
             "no se edita a mano.\n")
    L.append("## Resumen de la ejecución\n")
    L.append(f"- **Última ejecución:** {fechas[-1]}")
    L.append(f"- **Casos:** {total}. **Aprobados:** {ok}. **Fallan:** {len(fallan)}. **Sin ejecutar:** {len(sin_correr)}.")
    for modo, datos in resultados.items():
        rs = datos["resultados"]
        n_ok = sum(1 for r in rs.values() if r["estado"] == "OK")
        n_om = sum(1 for r in rs.values() if r["estado"] == "OMITIDO")
        n_mal = sum(1 for r in rs.values() if r["estado"] in ("FALLA", "ERROR"))
        L.append(f"- **Corrida con {NOMBRE_MODO.get(modo, modo)}** ({datos['fecha']}): {n_ok} aprobados, {n_mal} fallan, {n_om} no aplican a ese modo.")
    if fallan:
        L.append(f"- **Casos que fallan:** {', '.join(fallan)}")
    L.append("")
    L.append("| Caso de uso | Casos | Aprobados |")
    L.append("|---|---|---|")
    for cu, nombre in CASOS_DE_USO.items():
        del_cu = [c for c in CASOS if c["cu"] == cu]
        L.append(f"| {cu}: {nombre} | {len(del_cu)} | {sum(1 for c in del_cu if estados[c['id']] == 'OK')} |")
    L.append("")

    L.append("## Cómo se ejecutaron\n")
    L.append("- **Contra la API real**, con PostgreSQL y MongoDB reales (Docker), el backend levantado y datos temporales que se borran al terminar. "
             "Cada caso arma sus propios datos con usuarios nuevos, así que no dependen del orden ni de los datos de demo.")
    L.append("- **Tres modos del backend**, porque los casos del asistente dependen de la IA: (1) *asistente simulado* "
             "(`SAAP_AGENTE_PROVEEDOR=simulado` y `SAAP_RAG_EMBEDDINGS=simulado`), que prueba los flujos de CU-05, CU-06 y CU-10, "
             "incluida la consulta al material con RAG (embeddings simulados), sin depender de internet; "
             "(2) *Kimi sin API key*, que prueba los fallbacks reales (excepciones E1/E2 de esos casos de uso); y "
             "(3) *scheduler cada 10 segundos*, para el caso del proceso programado. "
             "Cada caso indica qué modo requiere; los demás corren en todos.")
    L.append("- **Esta planilla no llama a las APIs reales de Kimi ni de OpenAI** (son ejecuciones repetibles y sin costo). "
             "La validación con las APIs reales, y su resultado, está aparte: `scripts/validar_rag.py` y `docs/12-plan-rag.md`, sección 8.5 "
             "(31 pedidos ajenos rechazados, 3 controles y 14 preguntas del material respondidas con su fuente).")
    L.append("- Además de esta planilla se ejecutan las **pruebas de interfaz con un navegador real** (`pruebas/navegador/`) y el **ensayo completo de la demo** "
             "(`docs/09-guion-de-la-demo.md`), que recorren los mismos casos de uso desde la pantalla.")
    L.append("- Los tests unitarios y de integración del backend (`mvn verify`) cubren además la lógica interna (motor de planificación, reglas de seguimiento, cliente de IA).")
    L.append("")
    L.append("**Tipos de caso:** *Flujo normal* y *Flujo alternativo* según `02-casos-de-uso.md`; *Excepción* (E1, E2...) y *Seguridad* (aislamiento entre estudiantes).\n")

    for cu, nombre in CASOS_DE_USO.items():
        del_cu = [c for c in CASOS if c["cu"] == cu]
        if not del_cu:
            continue
        L.append(f"## {cu}: {nombre}\n")
        L.append("| ID | Tipo | Caso y precondición | Pasos | Resultado esperado | Resultado obtenido |")
        L.append("|---|---|---|---|---|---|")
        for c in del_cu:
            req = f"<br><sub>Requiere: {REQUISITOS[c['requiere']]}</sub>" if c["requiere"] else ""
            L.append(f"| **{c['id']}** | {c['tipo']} | **{c['titulo']}**<br><sub>Precondición: {c['precondicion']}</sub>{req} "
                     f"| {celda(c['pasos'])} | {c['esperado']} | {veredicto(c['id'], resultados)[0]} |")
        L.append("")

    L.append("## Casos con detalle en la interfaz\n")
    L.append("Algunas excepciones se ven en la pantalla y no en la API; las cubren las pruebas de navegador (`pruebas/navegador/`), que pasan sin errores de consola:\n")
    L.append("- CU-02 E1 y E2: campos resaltados y avisos de superposición (`plan.mjs`, `interfaz.mjs`).")
    L.append("- CU-03 E1 y E2: aviso de sobrecarga y redirección a cargar datos (`plan.mjs`).")
    L.append("- CU-04: comparación del plan anterior y el nuevo, confirmar y rechazar (`plan.mjs`).")
    L.append("- CU-05: chat, botones de confirmar y deshacer, aviso de IA no conectada, rechazo de consultas de contenido (`agente.mjs`).")
    L.append("- CU-07: cronómetro, pomodoro con 4 tomates y avisos, valoración con estrellas, interrupción, pausar y reanudar, y retomar una interrupción (`estudio.mjs`, `pomodoro.mjs`, `pausa.mjs`).")
    L.append("- CU-08: formulario, abrir PDF e imágenes, descargar, borrar con confirmación (`material.mjs`).")
    L.append("- CU-09 E1: aviso de datos insuficientes en lugar de un gráfico vacío (`dashboard.mjs`).")
    L.append("- CU-06 y CU-10: campana con alertas sin leer y tarjeta de resumen (`agente.mjs`, ensayo de la demo).")
    L.append("")
    destino = RAIZ / "docs" / "08-planilla-de-casos-de-prueba.md"
    destino.write_text("\n".join(L) + "\n", encoding="utf-8")
    print(f"Planilla generada: {destino.relative_to(RAIZ)} ({total} casos, {ok} aprobados, {len(fallan)} fallan, {len(sin_correr)} sin ejecutar)")


if __name__ == "__main__":
    main()
