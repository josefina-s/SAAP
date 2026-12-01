"""Ejecuta los casos de prueba de SAAP contra la API real y guarda los resultados.

Uso (con Docker y el backend levantados; ver pruebas/README.md):
    python pruebas/api/ejecutar.py                 # corre todos los casos que aplican al modo del backend
    python pruebas/api/ejecutar.py --cu CU-07      # solo un caso de uso
    python pruebas/api/ejecutar.py --id CU03-N1    # solo un caso
    python pruebas/api/ejecutar.py --cron-rapido   # incluye el caso del scheduler (backend con cron de 10 s)

El resultado queda en pruebas/resultados/api-<modo>.json (una corrida parcial se mezcla con la anterior), donde el modo es "simulado" (asistente
de reglas), "kimi" (con key) o "sin-ia" (Kimi sin key). La planilla se arma con
python pruebas/generar_planilla.py.
"""

import argparse
import json
import sys
import time
import traceback
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.stdout.reconfigure(encoding="utf-8")

import casos  # noqa: E402,F401  (al importarlo se registran los casos)
from cliente import RAIZ, CasoFallido, Contexto, llamar, multipart  # noqa: E402
from registro import CASOS  # noqa: E402


def modo_del_backend():
    estado, e, _ = llamar("GET", "/agente/estado", None, _token_cualquiera())
    if estado != 200:
        raise SystemExit("No se pudo consultar /api/agente/estado: ¿está levantado el backend?")
    if e["proveedor"] == "simulado":
        return "simulado", True
    return ("kimi", True) if e["disponible"] else ("sin-ia", False)


def hay_rag():
    """El RAG funciona si un .txt se puede agregar al corpus (EN_CORPUS): embeddings simulados u OpenAI con key,
    y la base vectorial (Qdrant, o SAAP_VECTORES=memoria) disponible."""
    ctx = Contexto()
    u = ctx.usuario("ModoRag")
    m = ctx.materia(u)
    cuerpo, cab = multipart({"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Prueba"}, ("archivo", "prueba.txt", b"La derivada mide el cambio.", "text/plain"))
    estado, r, _ = u.api("POST", "/materiales", cuerpo, cabeceras=cab)
    if estado != 201:
        return False
    estado, r, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    return estado == 200 and r["indexado"] == "EN_CORPUS"


def _token_cualquiera():
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": "Modo", "email": f"casosmodo{int(time.time() * 1000)}@saap.test",
                                                    "password": "password123"})
    if estado != 201:
        raise SystemExit(f"No se pudo conectar con el backend (estado {estado}). ¿Está levantado en localhost:8080?")
    return r["token"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cu")
    parser.add_argument("--id")
    parser.add_argument("--cron-rapido", action="store_true")
    args = parser.parse_args()

    modo, hay_ia = modo_del_backend()
    rag = hay_ia and hay_rag()
    print(f"Modo del backend: {modo} (IA disponible: {'sí' if hay_ia else 'no'}; búsqueda en el material: {'sí' if rag else 'no'})\n")

    ctx = Contexto()
    resultados = {}
    try:
        for c in CASOS:
            if args.cu and c["cu"] != args.cu:
                continue
            if args.id and c["id"] != args.id:
                continue
            requiere = c["requiere"]
            omitir = ((requiere == "IA" and not hay_ia) or (requiere == "SIN_IA" and hay_ia) or (requiere == "RAG" and not rag)
                      or (requiere == "CRON_RAPIDO" and not args.cron_rapido))
            if omitir:
                resultados[c["id"]] = {"estado": "OMITIDO", "detalle": "No aplica a este modo del backend"}
                print(f"  [OMITIDO] {c['id']:<10} {c['titulo']}")
                continue
            inicio = time.time()
            try:
                c["funcion"](ctx)
                resultados[c["id"]] = {"estado": "OK", "detalle": ""}
                marca = "OK    "
            except CasoFallido as ex:
                resultados[c["id"]] = {"estado": "FALLA", "detalle": str(ex)}
                marca = "FALLA "
            except Exception as ex:  # un error inesperado del propio caso
                resultados[c["id"]] = {"estado": "ERROR", "detalle": f"{type(ex).__name__}: {ex}"}
                marca = "ERROR "
                traceback.print_exc()
            resultados[c["id"]]["segundos"] = round(time.time() - inicio, 2)
            detalle = f" -> {resultados[c['id']]['detalle']}" if resultados[c["id"]]["detalle"] else ""
            print(f"  [{marca}] {c['id']:<10} {c['titulo']}{detalle}")
    finally:
        borrados = ctx.limpiar()
        print(f"\nSe limpiaron {borrados} usuarios temporales (Postgres, MongoDB y archivos).")

    conteo = {}
    for r in resultados.values():
        conteo[r["estado"]] = conteo.get(r["estado"], 0) + 1
    print("Resumen:", ", ".join(f"{k}: {v}" for k, v in sorted(conteo.items())))

    # Se guarda siempre; una corrida parcial (--cu, --id) se mezcla con los resultados anteriores
    # del mismo modo, para poder correr aparte, por ejemplo, el caso del scheduler.
    salida = RAIZ / "pruebas" / "resultados" / f"api-{modo}.json"
    anteriores = json.loads(salida.read_text(encoding="utf-8"))["resultados"] if salida.exists() else {}
    if not (args.cu or args.id):
        anteriores = {}
    anteriores.update({k: dict(v, fecha=datetime.now().strftime("%Y-%m-%d %H:%M")) for k, v in resultados.items()})
    salida.write_text(json.dumps({"modo": modo, "fecha": datetime.now().strftime("%Y-%m-%d %H:%M"),
                                  "resultados": anteriores}, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Resultados guardados en {salida.relative_to(RAIZ)}")
    sys.exit(1 if any(r["estado"] in ("FALLA", "ERROR") for r in resultados.values()) else 0)


if __name__ == "__main__":
    main()
