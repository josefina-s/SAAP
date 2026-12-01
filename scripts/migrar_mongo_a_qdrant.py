"""Migra el RAG viejo (vectores en la coleccion `fragmentos` de MongoDB) al corpus de conocimiento en Qdrant.

Se corre UNA sola vez, despues de actualizar a la version con Qdrant. No llama a OpenAI ni a Kimi: copia los
vectores que ya estaban calculados.

Uso:
    python scripts/migrar_mongo_a_qdrant.py --simular          # muestra que haria, sin escribir nada
    python scripts/migrar_mongo_a_qdrant.py                    # migra
    python scripts/migrar_mongo_a_qdrant.py --borrar-viejos    # migra y, si todo salio bien, borra `fragmentos` de Mongo

Que hace:
  1. Lee todos los fragmentos de MongoDB (docker exec saap-mongo mongosh) y los copia a la coleccion de Qdrant
     (la crea si no existe: 512 dimensiones, Cosine, con indices en usuario_id, materia_id y material_id).
     El id de cada punto es el mismo que calcula el backend (UUID del material y el orden), asi que correr el
     script dos veces no duplica nada.
  2. En la coleccion `materiales`, los que estaban LISTO pasan a EN_CORPUS (y los PENDIENTE o NO_SOPORTADO,
     a SIN_INDEXAR). ERROR queda como esta.
  3. Con --borrar-viejos borra la coleccion `fragmentos` de Mongo, solo despues de comprobar que Qdrant tiene
     al menos tantos puntos como fragmentos se copiaron.

Variables opcionales: SAAP_QDRANT_URL (http://localhost:6333), SAAP_QDRANT_COLECCION (saap_corpus), MONGO_DB (saap).
Solo usa la biblioteca estandar de Python.
"""
import argparse
import hashlib
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

# En Windows la consola puede no ser UTF-8: se fuerza para que los acentos se vean bien.
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

QDRANT = os.environ.get("SAAP_QDRANT_URL", "http://localhost:6333").rstrip("/")
COLECCION = os.environ.get("SAAP_QDRANT_COLECCION", "saap_corpus")
BASE_MONGO = os.environ.get("MONGO_DB", "saap")
DIMENSIONES = 512
LOTE = 64

# Estados viejos de un material -> estado nuevo respecto del corpus.
ESTADO_NUEVO = {"LISTO": "EN_CORPUS", "PENDIENTE": "SIN_INDEXAR", "NO_SOPORTADO": "SIN_INDEXAR"}


def mongo(codigo_js):
    """Ejecuta JavaScript en el mongosh del contenedor y devuelve lo que imprime."""
    r = subprocess.run(["docker", "exec", "saap-mongo", "mongosh", "--quiet", BASE_MONGO, "--eval", codigo_js],
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        raise SystemExit("Error al consultar MongoDB (¿está levantado el contenedor saap-mongo?): " + r.stderr.strip())
    return r.stdout.strip()


def qdrant(metodo, ruta, cuerpo=None, tolerar_404=False):
    datos = json.dumps(cuerpo).encode("utf-8") if cuerpo is not None else None
    req = urllib.request.Request(f"{QDRANT}/collections/{COLECCION}{ruta}", data=datos, method=metodo,
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read())
    except urllib.error.HTTPError as e:
        if e.code == 404 and tolerar_404:
            return None
        raise SystemExit(f"Qdrant respondió {e.code} en {metodo} {ruta}: {e.read().decode()[:300]}")
    except urllib.error.URLError as e:
        raise SystemExit(f"No se pudo conectar con Qdrant en {QDRANT} (¿docker compose up -d?): {e.reason}")


def id_del_punto(material_id, orden):
    """El mismo UUID que arma el backend: UUID.nameUUIDFromBytes((materialId + ":" + orden).getBytes(UTF_8)).
    Java usa un UUID version 3 (MD5) sin espacio de nombres."""
    h = bytearray(hashlib.md5(f"{material_id}:{orden}".encode("utf-8")).digest())
    h[6] = (h[6] & 0x0F) | 0x30
    h[8] = (h[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(h)))


def asegurar_coleccion():
    if qdrant("GET", "", tolerar_404=True) is not None:
        return
    qdrant("PUT", "", {"vectors": {"size": DIMENSIONES, "distance": "Cosine"}})
    for campo, tipo in (("usuario_id", "integer"), ("materia_id", "integer"), ("material_id", "keyword")):
        qdrant("PUT", "/index?wait=true", {"field_name": campo, "field_schema": tipo})
    print(f"  Se creó la colección '{COLECCION}' en Qdrant ({DIMENSIONES} dimensiones, Cosine).")


def puntos_en_qdrant():
    r = qdrant("POST", "/points/count", {"exact": True}, tolerar_404=True)
    return r["result"]["count"] if r else 0


def main():
    parser = argparse.ArgumentParser(description="Migra los fragmentos de MongoDB a Qdrant.")
    parser.add_argument("--simular", action="store_true", help="muestra qué haría, sin escribir nada")
    parser.add_argument("--borrar-viejos", action="store_true", help="borra la colección `fragmentos` de Mongo al terminar bien")
    args = parser.parse_args()
    if args.simular and args.borrar_viejos:
        raise SystemExit("--simular y --borrar-viejos no se pueden combinar: --simular nunca escribe ni borra.")

    print(("SIMULACIÓN (no se escribe nada). " if args.simular else "") + f"Migración de MongoDB '{BASE_MONGO}' a Qdrant {QDRANT} (colección '{COLECCION}')")

    total = int(mongo("db.fragmentos.countDocuments({})") or 0)
    print(f"\nFragmentos en MongoDB: {total}")
    resumen = json.loads(mongo(
        "JSON.stringify(db.fragmentos.aggregate([{$group: {_id: {u: '$usuario_id', m: '$modelo'}, n: {$sum: 1}, "
        "materiales: {$addToSet: '$material_id'}}}, {$sort: {'_id.u': 1}}]).toArray())") or "[]")
    for g in resumen:
        print(f"  usuario {g['_id']['u']}: {g['n']} fragmentos de {len(g['materiales'])} materiales (modelo {g['_id']['m']})")

    estados = json.loads(mongo(
        "JSON.stringify(db.materiales.aggregate([{$group: {_id: '$indexado', n: {$sum: 1}}}]).toArray())") or "[]")
    print("\nMateriales por estado en MongoDB:")
    for e in estados:
        actual = e["_id"]
        nuevo = ESTADO_NUEVO.get(actual)
        accion = f"pasan a {nuevo}" if nuevo else "se dejan como están"
        print(f"  {actual or '(sin estado: enlaces y videos)'}: {e['n']} -> {accion}")

    if not args.simular:
        asegurar_coleccion()
    antes = puntos_en_qdrant()
    print(f"\nPuntos que ya hay en Qdrant: {antes}")

    # ---- Copia de los fragmentos, de a lotes -------------------------------------------------
    copiados = 0
    for desde in range(0, total, LOTE):
        lote = json.loads(mongo(
            f"JSON.stringify(db.fragmentos.find().sort({{_id: 1}}).skip({desde}).limit({LOTE}).toArray().map(f => "
            "({usuario_id: f.usuario_id, materia_id: f.materia_id, unidad_id: f.unidad_id ?? null, material_id: f.material_id, "
            "titulo: f.titulo, orden: f.orden, texto: f.texto, modelo: f.modelo, vector: f.vector})))"))
        puntos = []
        for f in lote:
            if not f.get("vector") or len(f["vector"]) != DIMENSIONES:
                print(f"  AVISO: se omite un fragmento de «{f.get('titulo')}» (orden {f.get('orden')}): el vector no tiene {DIMENSIONES} dimensiones.")
                continue
            puntos.append({"id": id_del_punto(f["material_id"], f["orden"]), "vector": f.pop("vector"), "payload": f})
        if puntos and not args.simular:
            qdrant("PUT", "/points?wait=true", {"points": puntos})
        copiados += len(puntos)
    print(f"Fragmentos {'que se copiarían' if args.simular else 'copiados'} a Qdrant: {copiados}")

    # ---- Estados de los materiales ----------------------------------------------------------
    for viejo, nuevo in ESTADO_NUEVO.items():
        cantidad = int(mongo(f"db.materiales.countDocuments({{indexado: '{viejo}'}})") or 0)
        if cantidad == 0:
            continue
        if args.simular:
            print(f"Materiales {viejo} -> {nuevo}: {cantidad} (no se modifican en la simulación)")
        else:
            mongo(f"db.materiales.updateMany({{indexado: '{viejo}'}}, {{$set: {{indexado: '{nuevo}'}}}})")
            print(f"Materiales {viejo} -> {nuevo}: {cantidad} actualizados")

    # ---- Comprobación y borrado de la colección vieja ---------------------------------------
    if args.simular:
        print("\nSimulación terminada: no se escribió nada en Qdrant ni en MongoDB.")
        if args.borrar_viejos:
            print("(--borrar-viejos no se ejecuta en una simulación.)")
        return
    despues = puntos_en_qdrant()
    print(f"\nPuntos en Qdrant ahora: {despues} (había {antes})")
    if despues < copiados:
        raise SystemExit("ERROR: Qdrant tiene menos puntos de los que se copiaron. No se borra nada de MongoDB.")
    if args.borrar_viejos:
        mongo("db.fragmentos.drop()")
        print("Se borró la colección `fragmentos` de MongoDB.")
    else:
        print("La colección `fragmentos` de MongoDB se conserva (el backend ya no la usa). "
              "Cuando verifiques el corpus, borrala con: python scripts/migrar_mongo_a_qdrant.py --borrar-viejos")


if __name__ == "__main__":
    main()
