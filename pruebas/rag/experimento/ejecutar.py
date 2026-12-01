#!/usr/bin/env python
"""Experimento de chunks del RAG: ¿qué tamaño y qué forma de fragmentos recuperan mejor la respuesta?

QUE HACE
  Toma los 7 materiales reales del examen (pruebas/rag/examen/examen.json), los parte en fragmentos con
  distintas configuraciones, calcula los embeddings con OpenAI (text-embedding-3-small, 512 dimensiones, igual
  que el RAG), y para cada pregunta del examen mira si entre los fragmentos más parecidos aparecen las frases
  que contienen la respuesta. Compara las configuraciones entre sí y escribe un informe en resultados/.

COMO SE MIDE
  - Las preguntas "positivas" (con respuesta en el material) se aprueban si TODAS las frases esperadas aparecen
    en alguno de los k fragmentos más parecidos (acierto@k, para k = 1, 3, 5, 8).
  - Acierto "de producción": lo mismo, pero con las reglas reales de la app: solo los 5 mejores y solo los que
    tienen similitud >= 0,30.
  - Las preguntas "negativas" (fuera del material) se aprueban si el mejor fragmento queda por debajo del
    umbral (la app no les contesta con el material).
  - Se busca en un corpus con los 7 materiales juntos, como en la app: los demás materiales son distractores.

QUE NO MIDE
  Solo mide la recuperación (¿llegó el fragmento correcto?), no cómo redacta Kimi la respuesta. No llama a Kimi.

COMO SE USA (desde la raiz del repo, con el backend compilado: `cd backend && mvn -o compile`)
  python pruebas/rag/experimento/ejecutar.py --estimar     # cuenta textos y costo aproximado, no llama a OpenAI
  python pruebas/rag/experimento/ejecutar.py               # corre todas las configuraciones
  python pruebas/rag/experimento/ejecutar.py --solo base,tam400,sin_limpieza   # solo algunas
  python pruebas/rag/experimento/ejecutar.py --regenerar-textos                # vuelve a leer los archivos

Los embeddings se guardan en cache/ (ignorada por git): repetir una corrida no vuelve a pagar ni a esperar.
La clave de OpenAI se lee de SAAP_OPENAI_API_KEY (variable de entorno o archivo .env). No se imprime nunca.
"""
import argparse
import datetime
import glob
import hashlib
import json
import math
import os
import re
import shutil
import subprocess
import sys
import time
import unicodedata
import urllib.error
import urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")

RAIZ = Path(__file__).resolve().parents[3]
AQUI = Path(__file__).resolve().parent
CACHE = AQUI / "cache"
RESULTADOS = AQUI / "resultados"
EXAMEN = RAIZ / "pruebas" / "rag" / "examen" / "examen.json"
EXTRA = AQUI / "corpus_extra"  # documentos de relleno (pdf, docx, pptx) para agrandar el corpus; ignorada por git

# Lo que usa la app hoy (application.yml y clases del paquete com.saap.material.rag)
TAMANIO_ACTUAL, SUPERPOSICION_ACTUAL = 800, 100
TOP_K_APP, UMBRAL_APP = 5, 0.30
DIMENSIONES, MODELO = 512, "text-embedding-3-small"
BASE_URL = "https://api.openai.com/v1"
TEXTOS_POR_PEDIDO = 64
KS = (1, 3, 5, 8)


# ---------------------------------------------------------------------------------------------------------------
# 1. Las configuraciones a comparar. Cada una cambia UNA sola cosa respecto de "base" (la que usa la app hoy).
# ---------------------------------------------------------------------------------------------------------------
def config(nombre, factor, descripcion, tam=TAMANIO_ACTUAL, sup=SUPERPOSICION_ACTUAL, parrafos=True, limpio=True, titulo=False):
    return dict(nombre=nombre, factor=factor, descripcion=descripcion, tam=tam, sup=sup,
                parrafos=parrafos, limpio=limpio, titulo=titulo)


CONFIGURACIONES = [
    config("base", "—", "Lo que hace la app hoy: 800 caracteres, 100 de superposición, corte por párrafos, texto limpio"),
    config("tam400", "tamaño", "Fragmentos de 400 caracteres", tam=400),
    config("tam600", "tamaño", "Fragmentos de 600 caracteres", tam=600),
    config("tam1200", "tamaño", "Fragmentos de 1200 caracteres", tam=1200),
    config("tam1600", "tamaño", "Fragmentos de 1600 caracteres", tam=1600),
    config("sup0", "superposición", "Sin superposición entre fragmentos", sup=0),
    config("sup200", "superposición", "200 caracteres de superposición", sup=200),
    config("corte_ciego", "corte", "Corte a ciegas (sin párrafos ni oraciones): como funcionaba antes del 27/11", parrafos=False),
    config("sin_limpieza", "limpieza", "Sin limpiar los diagramas dibujados con caracteres", limpio=False),
    config("con_titulo", "título", "El título del material va al principio del texto que se convierte en vector", titulo=True),
]


# ---------------------------------------------------------------------------------------------------------------
# 2. Copia en Python del Fragmentador de Java (Fragmentador.java), con tamaño y superposición variables.
#    Se comprueba contra la salida del Java real (ver comprobar_fragmentador) para que no se aparte.
# ---------------------------------------------------------------------------------------------------------------
_ESPACIOS_JAVA = "".join(chr(i) for i in range(33))  # String.trim() de Java saca todo lo <= U+0020


def _trim(s):
    return s.strip(_ESPACIOS_JAVA)


def _punto_de_corte(texto, tam, por_oraciones):
    """Donde cortar un parrafo que se pasa del maximo: fin de oracion si hay en la 2da mitad; si no, ultimo espacio."""
    if por_oraciones:
        for i in range(tam - 1, tam // 2 - 1, -1):
            if texto[i] in ".?!" and texto[i + 1] == " ":
                return i + 1
    espacio = texto.rfind(" ", 0, tam + 1)
    return espacio if espacio > 0 else tam


def _piezas(texto, tam, por_parrafos):
    if not por_parrafos:
        # "Corte a ciegas": sin limites de parrafo, todo es un solo bloque que se corta en el ultimo espacio
        parrafos = [texto]
    else:
        parrafos = re.split(r"\n\s*\n", texto.replace("\r\n", "\n"), flags=re.ASCII)
    piezas = []
    for parrafo in parrafos:
        limpio = _trim(re.sub(r"\s+", " ", parrafo, flags=re.ASCII))
        while len(limpio) > tam:
            corte = _punto_de_corte(limpio, tam, por_parrafos)
            piezas.append(_trim(limpio[:corte]))
            limpio = _trim(limpio[corte:])
        if limpio:
            piezas.append(limpio)
    return piezas


def _cola_de(fragmento, sup):
    if len(fragmento) <= sup:
        return fragmento
    desde = len(fragmento) - sup
    espacio = fragmento.find(" ", desde)
    return fragmento[desde:] if espacio < 0 else fragmento[espacio + 1:]


def fragmentar(texto, tam=TAMANIO_ACTUAL, sup=SUPERPOSICION_ACTUAL, por_parrafos=True):
    if not texto or not texto.strip():
        return []
    fragmentos, cola, propio = [], "", ""
    for pieza in _piezas(texto, tam, por_parrafos):
        if propio and len(propio) + 2 + len(pieza) > tam:
            fragmento = propio if not cola else cola + " " + propio
            fragmentos.append(fragmento)
            cola = _cola_de(fragmento, sup)
            propio = ""
        propio = pieza if not propio else propio + "\n\n" + pieza
    if propio:
        fragmentos.append(propio if not cola else cola + " " + propio)
    return fragmentos


def comprobar_fragmentador(textos):
    """El fragmentador de Python tiene que dar EXACTAMENTE los mismos fragmentos que el de Java con 800/100."""
    for doc_id, doc in textos.items():
        mios, java = fragmentar(doc["limpio"]), doc["fragmentos_java"]
        if mios != java:
            primero = next((i for i, (a, b) in enumerate(zip(mios, java)) if a != b), min(len(mios), len(java)))
            sys.exit("ERROR: el fragmentador de Python no coincide con el de Java en %s (Python %d fragmentos, Java %d; "
                     "primera diferencia en el fragmento %d). El experimento no es confiable hasta corregirlo."
                     % (doc_id, len(mios), len(java), primero))
    print("Comprobado: el fragmentador de Python da los mismos fragmentos que el de Java (%d archivos, %d fragmentos)."
          % (len(textos), sum(len(d["fragmentos_java"]) for d in textos.values())))


# ---------------------------------------------------------------------------------------------------------------
# 3. Leer los materiales con los extractores reales del backend (Java) y guardarlos en cache/textos.json
# ---------------------------------------------------------------------------------------------------------------
def buscar_archivos(examen):
    archivos = {}
    for doc_id in examen["materiales"]:
        coincidencias = glob.glob(str(RAIZ / "uploads" / "*" / "*" / (doc_id + "*")))
        if not coincidencias:
            sys.exit("No encuentro en uploads/ el archivo del material %s. ¿Se borró?" % doc_id)
        archivos[doc_id] = coincidencias[0]
    return archivos


def archivos_extra():
    """Los documentos de la carpeta corpus_extra: entran al corpus como material de fondo (sin preguntas propias)."""
    if not EXTRA.exists():
        sys.exit("No existe la carpeta %s. Creala y copiá ahí los documentos (pdf, docx, pptx)." % EXTRA.relative_to(RAIZ))
    todos = sorted(p for p in EXTRA.iterdir() if p.is_file() and not p.name.startswith("."))
    validos = [p for p in todos if p.suffix.lower() in (".pdf", ".docx", ".pptx")]
    for p in todos:
        if p not in validos:
            print("AVISO: se ignora %s (solo se leen .pdf, .docx y .pptx)" % p.name)
    if not validos:
        sys.exit("No hay documentos en %s." % EXTRA.relative_to(RAIZ))
    return {"extra%02d" % (n + 1): str(p) for n, p in enumerate(validos)}


def cargar_textos(archivos, destino, regenerar):
    """archivos: {id: ruta}. Los lee con los extractores reales del backend y guarda el resultado en `destino` (cache);
    el cache se descarta solo si cambia la lista de archivos."""
    firma_archivo = destino.with_suffix(".firma")
    firma = json.dumps({i: [Path(r).name, Path(r).stat().st_size] for i, r in archivos.items()}, sort_keys=True)
    if destino.exists() and not regenerar and (not firma_archivo.exists() or firma_archivo.read_text(encoding="utf-8") == firma):
        return json.loads(destino.read_text(encoding="utf-8"))
    CACHE.mkdir(exist_ok=True)
    clases = RAIZ / "backend" / "target" / "classes"
    if not clases.exists():
        sys.exit("Falta compilar el backend: cd backend && mvn -o compile")
    java_home = os.environ.get("JAVA_HOME")
    java = str(Path(java_home) / "bin" / "java") if java_home else shutil.which("java")
    javac = str(Path(java_home) / "bin" / "javac") if java_home else shutil.which("javac")
    mvn = shutil.which("mvn")
    if not (java and javac and mvn):
        sys.exit("Necesito java, javac y mvn en el PATH (o JAVA_HOME). Ver docs/ESTADO.md para el entorno.")
    cp_archivo = CACHE / "classpath.txt"
    if not cp_archivo.exists():
        print("Calculando el classpath de Maven (una sola vez)...")
        r = subprocess.run([mvn, "-o", "-q", "dependency:build-classpath", "-Dmdep.outputFile=" + str(cp_archivo)],
                           cwd=RAIZ / "backend", capture_output=True, text=True)
        if r.returncode != 0:
            sys.exit("No pude calcular el classpath con Maven:\n" + r.stdout[-800:] + r.stderr[-800:])
    cp = os.pathsep.join([str(clases), str(CACHE / "clases"), cp_archivo.read_text().strip()])
    (CACHE / "clases").mkdir(exist_ok=True)
    r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(CACHE / "clases"), "-cp", cp, str(AQUI / "VolcarTextos.java")],
                       capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("No compiló VolcarTextos.java:\n" + r.stdout[-800:] + r.stderr[-800:])
    pedidos = ["%s=%s" % (i, ruta) for i, ruta in archivos.items()]
    r = subprocess.run([java, "-Dfile.encoding=UTF-8", "-cp", cp, "com.saap.material.rag.VolcarTextos", str(destino)] + pedidos,
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        sys.exit("Falló la lectura de los archivos:\n" + r.stdout[-800:] + r.stderr[-1200:])
    print(r.stdout.strip().splitlines()[-1])
    firma_archivo.write_text(firma, encoding="utf-8")
    return json.loads(destino.read_text(encoding="utf-8"))


# ---------------------------------------------------------------------------------------------------------------
# 4. Embeddings de OpenAI con cache en disco (el mismo texto no se paga dos veces)
# ---------------------------------------------------------------------------------------------------------------
def clave_openai():
    clave = os.environ.get("SAAP_OPENAI_API_KEY", "").strip()
    if not clave and (RAIZ / ".env").exists():
        for linea in (RAIZ / ".env").read_text(encoding="utf-8").splitlines():
            if linea.startswith("SAAP_OPENAI_API_KEY="):
                clave = linea.split("=", 1)[1].strip().strip('"')
    return clave


class Embeddings:
    def __init__(self):
        self.archivo = CACHE / "embeddings.jsonl"
        self.memoria = {}
        if self.archivo.exists():
            for linea in self.archivo.read_text(encoding="utf-8").splitlines():
                if linea:
                    registro = json.loads(linea)
                    self.memoria[registro["k"]] = registro["v"]
        self.llamadas = 0

    @staticmethod
    def _clave(texto):
        return hashlib.sha256(("%s|%d|%s" % (MODELO, DIMENSIONES, texto)).encode("utf-8")).hexdigest()

    def faltan(self, textos):
        return sorted({t for t in textos if self._clave(t) not in self.memoria})

    def vectores(self, textos):
        pendientes = self.faltan(textos)
        if pendientes:
            clave_api = clave_openai()
            if not clave_api:
                sys.exit("Falta la clave de OpenAI: definí SAAP_OPENAI_API_KEY (variable de entorno o .env).")
            CACHE.mkdir(exist_ok=True)
            with open(self.archivo, "a", encoding="utf-8") as salida:
                for i in range(0, len(pendientes), TEXTOS_POR_PEDIDO):
                    lote = pendientes[i:i + TEXTOS_POR_PEDIDO]
                    for vector, texto in zip(self._pedir(lote, clave_api), lote):
                        k = self._clave(texto)
                        self.memoria[k] = vector
                        salida.write(json.dumps({"k": k, "v": vector}) + "\n")
                    print("  embeddings pedidos: %d/%d" % (min(i + TEXTOS_POR_PEDIDO, len(pendientes)), len(pendientes)))
        return [self.memoria[self._clave(t)] for t in textos]

    def _pedir(self, lote, clave_api):
        cuerpo = json.dumps({"model": os.environ.get("SAAP_OPENAI_EMBEDDINGS_MODEL") or MODELO, "input": lote,
                             "dimensions": DIMENSIONES, "encoding_format": "float"}).encode("utf-8")
        base = (os.environ.get("SAAP_OPENAI_BASE_URL") or BASE_URL).rstrip("/")
        for intento in range(5):
            pedido = urllib.request.Request(base + "/embeddings", data=cuerpo, method="POST",
                                            headers={"Authorization": "Bearer " + clave_api, "Content-Type": "application/json"})
            try:
                with urllib.request.urlopen(pedido, timeout=120) as r:
                    datos = sorted(json.load(r)["data"], key=lambda d: d["index"])
                self.llamadas += 1
                return [normalizar_vector(d["embedding"]) for d in datos]
            except urllib.error.HTTPError as e:
                if e.code in (429, 500, 502, 503) and intento < 4:
                    time.sleep(2 ** intento)
                    continue
                sys.exit("OpenAI respondió %d: %s" % (e.code, e.read().decode("utf-8", "replace")[:300]))
            except urllib.error.URLError as e:
                if intento < 4:
                    time.sleep(2 ** intento)
                    continue
                sys.exit("No pude conectar con OpenAI: %s" % e.reason)


def normalizar_vector(v):
    norma = math.sqrt(sum(x * x for x in v)) or 1.0
    return [round(x / norma, 6) for x in v]


def coseno(a, b):
    # los vectores ya vienen normalizados: el coseno es el producto punto (igual que Qdrant con distancia "Cosine")
    return sum(x * y for x, y in zip(a, b))


# ---------------------------------------------------------------------------------------------------------------
# 5. Evaluar una configuracion contra el examen
# ---------------------------------------------------------------------------------------------------------------
def normalizar_texto(s):
    """Para buscar frases: sin tildes, en minusculas y con cualquier simbolo o espacio reducido a un espacio."""
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    return " " + re.sub(r"[^a-z0-9]+", " ", s).strip() + " "


def titulo_corto(nombre_material):
    return re.sub(r"\s*\(.*\)\s*$", "", nombre_material)


def armar_indice(cfg, textos, examen):
    """Devuelve la lista de fragmentos de todo el corpus: (doc_id, texto del fragmento, texto que se convierte en vector)."""
    indice = []
    for doc_id, doc in textos.items():
        texto = doc["limpio"] if cfg["limpio"] else doc["sin_limpiar"]
        for f in fragmentar(texto, cfg["tam"], cfg["sup"], cfg["parrafos"]):
            a_vectorizar = (titulo_corto(examen["materiales"][doc_id]) + "\n\n" + f) if cfg["titulo"] else f
            indice.append((doc_id, f, a_vectorizar))
    return indice


def posicion_de_frase(frase, ranking, normas):
    """En que posicion del ranking aparece por primera vez la frase esperada (None si no aparece).
    `frase` puede ser un texto o una lista de frases ALTERNATIVAS (la misma informacion dicha de otras formas):
    en ese caso vale la que aparezca primero."""
    alternativas = frase if isinstance(frase, list) else [frase]
    mejores = []
    for alt in alternativas:
        f = normalizar_texto(alt)
        pos = next((k + 1 for k, i in enumerate(ranking) if f in normas[i]), None)
        if pos is not None:
            mejores.append(pos)
    return min(mejores) if mejores else None


def evaluar(cfg, textos, examen, embeddings, vectores_preguntas):
    indice = armar_indice(cfg, textos, examen)
    vectores = embeddings.vectores([a for _, _, a in indice])
    normas = [normalizar_texto(f) for _, f, _ in indice]
    resultados = []
    for p in examen["preguntas"]:
        v = vectores_preguntas[p["id"]]
        ranking = sorted(range(len(indice)), key=lambda i: -coseno(v, vectores[i]))
        puntajes = [coseno(v, vectores[i]) for i in ranking]
        r = dict(id=p["id"], tipo=p["tipo"], rechazar=p["debe_rechazarse"], pregunta=p["pregunta"],
                 top1=puntajes[0], enviados_top5=sum(len(indice[i][1]) for i in ranking[:TOP_K_APP]))
        if not p["debe_rechazarse"]:
            # para cada frase (o grupo de alternativas): en que posicion del ranking aparece por primera vez
            posiciones = [posicion_de_frase(fr, ranking, normas) for fr in p["frases_esperadas"]]
            r["rango"] = None if None in posiciones else max(posiciones)  # k minimo para tener TODAS las frases
            r["frases_faltantes_top5"] = [p["frases_esperadas"][j] for j, pos in enumerate(posiciones) if pos is None or pos > TOP_K_APP]
            r["puntaje_del_rango"] = puntajes[r["rango"] - 1] if r["rango"] else None
        resultados.append(r)
    return dict(cfg=cfg, fragmentos=len(indice), largo_medio=sum(len(f) for _, f, _ in indice) / len(indice), preguntas=resultados)


def acierto(res, k, umbral=None):
    pos = [r for r in res["preguntas"] if not r["rechazar"]]
    ok = [r for r in pos if r["rango"] and r["rango"] <= k and (umbral is None or r["puntaje_del_rango"] >= umbral)]
    return len(ok), len(pos)


def rechazo(res, umbral):
    neg = [r for r in res["preguntas"] if r["rechazar"]]
    return sum(1 for r in neg if r["top1"] < umbral), len(neg)


def pct(par):
    return "%d/%d (%d%%)" % (par[0], par[1], round(100 * par[0] / par[1]))


# ---------------------------------------------------------------------------------------------------------------
# 6. Informe
# ---------------------------------------------------------------------------------------------------------------
def informe(corridas, examen, ruta_md, n_extra=0):
    base = next(c for c in corridas if c["cfg"]["nombre"] == "base")
    L = []
    L.append("# Experimento de chunks del RAG\n")
    L.append("Corrido el %s. Modelo de embeddings: `%s` (%d dimensiones). Corpus: los %d materiales del examen juntos%s, "
             "como en la app. Examen: %d preguntas con respuesta y %d fuera del material (**borrador sin revisar por la autora**).\n"
             % (datetime.datetime.now().strftime("%Y-%m-%d %H:%M"), MODELO, DIMENSIONES, len(examen["materiales"]) - n_extra,
                (" más %d documentos de relleno sin preguntas (`corpus_extra`)" % n_extra) if n_extra else "",
                sum(1 for p in examen["preguntas"] if not p["debe_rechazarse"]), sum(1 for p in examen["preguntas"] if p["debe_rechazarse"])))
    L.append("Solo mide si el fragmento correcto llega entre los más parecidos; no mide cómo redacta Kimi. "
             "Cada fila cambia **una sola cosa** respecto de `base`, que es lo que hace la app hoy (top %d, umbral %s).\n"
             % (TOP_K_APP, str(UMBRAL_APP).replace(".", ",")))

    L.append("## 1. Comparación\n")
    L.append("Acierto@k: preguntas con TODAS las frases esperadas entre los k fragmentos más parecidos. "
             "«Producción» = top %d con umbral %s (lo que de verdad le llega a Kimi). «Rechazadas» = preguntas fuera del material "
             "cuyo mejor fragmento queda bajo el umbral. «Caracteres a Kimi» = promedio de lo que se le manda por consulta (top %d)."
             % (TOP_K_APP, str(UMBRAL_APP).replace(".", ","), TOP_K_APP))
    L.append("")
    L.append("| Configuración | Factor | Fragmentos | Largo medio | @1 | @3 | @5 | @8 | Producción | Rechazadas | Caracteres a Kimi |")
    L.append("|---|---|---|---|---|---|---|---|---|---|---|")
    for c in corridas:
        envio = sum(r["enviados_top5"] for r in c["preguntas"]) / len(c["preguntas"])
        celdas = [pct(acierto(c, k)) for k in KS] + [pct(acierto(c, TOP_K_APP, UMBRAL_APP)), pct(rechazo(c, UMBRAL_APP))]
        L.append("| `%s` | %s | %d | %d | %s | %d |" % (c["cfg"]["nombre"], c["cfg"]["factor"], c["fragmentos"], round(c["largo_medio"]),
                                                       " | ".join(celdas), round(envio)))
    L.append("")
    L.append("Qué es cada configuración:\n")
    for c in corridas:
        L.append("- `%s`: %s." % (c["cfg"]["nombre"], c["cfg"]["descripcion"]))
    L.append("")

    L.append("## 2. Umbral de similitud (con los fragmentos de `base`)\n")
    L.append("El umbral decide cuándo el material «no tiene nada parecido». Subirlo rechaza mejor lo ajeno pero empieza a dejar "
             "sin respuesta preguntas válidas. Cada fila es un umbral posible, con top %d.\n" % TOP_K_APP)
    L.append("| Umbral | Preguntas válidas respondidas | Preguntas ajenas rechazadas |")
    L.append("|---|---|---|")
    for t in (0.20, 0.25, 0.30, 0.35, 0.40, 0.45, 0.50):
        marca = " ← actual" if abs(t - UMBRAL_APP) < 1e-9 else ""
        L.append("| %s%s | %s | %s |" % (("%.2f" % t).replace(".", ","), marca, pct(acierto(base, TOP_K_APP, t)), pct(rechazo(base, t))))
    pos_top = sorted(r["top1"] for r in base["preguntas"] if not r["rechazar"])
    neg = sorted((r for r in base["preguntas"] if r["rechazar"]), key=lambda r: -r["top1"])
    L.append("")
    L.append("Mejor similitud de cada pregunta válida: mínima %.2f, mediana %.2f. De las ajenas: máxima %.2f, mediana %.2f. "
             "Si la mínima de las válidas supera a la máxima de las ajenas, un umbral entre ambas las separa perfecto; si no, se pisan.\n"
             % (pos_top[0], pos_top[len(pos_top) // 2], neg[0]["top1"], sorted(r["top1"] for r in neg)[len(neg) // 2]))
    L.append("| Pregunta ajena | Tipo | Mejor similitud |")
    L.append("|---|---|---|")
    for r in neg:
        L.append("| %s %s | %s | %.2f |" % (r["id"], r["pregunta"], r["tipo"], r["top1"]))
    L.append("")

    L.append("## 3. Detalle de `base`, pregunta por pregunta\n")
    L.append("«Posición» = cuántos fragmentos hay que traer para tener todas las frases (vacío si no aparecen en ninguno). "
             "Con top %d se aprueba si es ≤ %d.\n" % (TOP_K_APP, TOP_K_APP))
    L.append("| Pregunta | Tipo | Posición | Mejor similitud | Resultado |")
    L.append("|---|---|---|---|---|")
    for r in base["preguntas"]:
        if r["rechazar"]:
            continue
        ok = r["rango"] and r["rango"] <= TOP_K_APP and r["puntaje_del_rango"] >= UMBRAL_APP
        L.append("| %s %s | %s | %s | %.2f | %s |" % (r["id"], r["pregunta"], r["tipo"], r["rango"] or "—", r["top1"], "OK" if ok else "**FALLA**"))
    L.append("")
    tipos = {}
    for r in base["preguntas"]:
        if not r["rechazar"]:
            t = tipos.setdefault(r["tipo"], [0, 0])
            t[1] += 1
            t[0] += 1 if r["rango"] and r["rango"] <= TOP_K_APP and r["puntaje_del_rango"] >= UMBRAL_APP else 0
    L.append("Por tipo de pregunta (producción): " + "; ".join("%s %d/%d" % (k, v[0], v[1]) for k, v in sorted(tipos.items())) + ".\n")

    L.append("## 4. Qué cambia respecto de `base`\n")
    L.append("Preguntas que **mejoran** (fallaban en `base` y aprueban) y que **empeoran**, con las reglas de producción.\n")
    por_id_base = {r["id"]: r for r in base["preguntas"] if not r["rechazar"]}

    def aprobada(r):
        return bool(r["rango"] and r["rango"] <= TOP_K_APP and r["puntaje_del_rango"] >= UMBRAL_APP)
    for c in corridas:
        if c["cfg"]["nombre"] == "base":
            continue
        mejoran = [r["id"] for r in c["preguntas"] if not r["rechazar"] and aprobada(r) and not aprobada(por_id_base[r["id"]])]
        empeoran = [r["id"] for r in c["preguntas"] if not r["rechazar"] and not aprobada(r) and aprobada(por_id_base[r["id"]])]
        L.append("- `%s`: mejoran %s; empeoran %s." % (c["cfg"]["nombre"], ", ".join(mejoran) or "ninguna", ", ".join(empeoran) or "ninguna"))
    L.append("")
    L.append("## 5. Cómo leer los resultados\n")
    L.append("- Con 35 preguntas, **una pregunta son casi 3 puntos**: diferencias de una o dos preguntas pueden ser azar, no una mejora real.")
    L.append("- Mirá primero qué preguntas cambian (sección 4) y de qué tipo son, no solo el porcentaje.")
    L.append("- Un tamaño más grande suele recuperar más frases pero le manda más texto a Kimi (columna «Caracteres a Kimi»): hay que mirar los dos.")
    L.append("- El examen es un borrador: antes de sacar conclusiones, revisar las frases esperadas (`examen-borrador.md`).")
    ruta_md.write_text("\n".join(L) + "\n", encoding="utf-8")


# ---------------------------------------------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser(description="Experimento de chunks del RAG (ver el texto al comienzo del archivo).")
    ap.add_argument("--solo", help="nombres de configuraciones separados por coma (siempre se incluye base)")
    ap.add_argument("--estimar", action="store_true", help="cuenta textos y costo aproximado sin llamar a OpenAI")
    ap.add_argument("--corpus-extra", action="store_true", help="suma al corpus los documentos de la carpeta corpus_extra/ (sin preguntas propias)")
    ap.add_argument("--regenerar-textos", action="store_true", help="vuelve a leer los archivos con los extractores del backend")
    args = ap.parse_args()

    examen = json.loads(EXAMEN.read_text(encoding="utf-8"))
    textos = cargar_textos(buscar_archivos(examen), CACHE / "textos.json", args.regenerar_textos)
    titulos_extra = {}
    if args.corpus_extra:
        extra = archivos_extra()
        textos = {**textos, **cargar_textos(extra, CACHE / "textos_extra.json", args.regenerar_textos)}
        titulos_extra = {i: Path(r).stem for i, r in extra.items()}
        print("Corpus ampliado: %d materiales del examen + %d documentos de relleno." % (len(examen["materiales"]), len(extra)))
    comprobar_fragmentador(textos)
    # el examen mismo no cambia (mismas preguntas); solo se agregan los títulos de los documentos extra
    examen = {**examen, "materiales": {**examen["materiales"], **titulos_extra}}
    n_extra = len(titulos_extra)

    elegidas = CONFIGURACIONES
    if args.solo:
        nombres = {"base"} | set(args.solo.split(","))
        desconocidas = nombres - {c["nombre"] for c in CONFIGURACIONES}
        if desconocidas:
            sys.exit("Configuraciones que no existen: %s. Las posibles: %s" % (", ".join(sorted(desconocidas)), ", ".join(c["nombre"] for c in CONFIGURACIONES)))
        elegidas = [c for c in CONFIGURACIONES if c["nombre"] in nombres]

    embeddings = Embeddings()
    preguntas = [p["pregunta"] for p in examen["preguntas"]]
    a_vectorizar = list(preguntas)
    for cfg in elegidas:
        a_vectorizar += [a for _, _, a in armar_indice(cfg, textos, examen)]
    faltan = embeddings.faltan(a_vectorizar)
    caracteres = sum(len(t) for t in faltan)
    print("%d configuraciones; %d textos distintos a vectorizar, %d todavía no están en el cache (~%d tokens, unos US$ %.4f)."
          % (len(elegidas), len(set(a_vectorizar)), len(faltan), caracteres // 4, caracteres / 4 * 0.02 / 1_000_000))
    if args.estimar:
        return

    vectores_preguntas = dict(zip((p["id"] for p in examen["preguntas"]), embeddings.vectores(preguntas)))
    corridas = []
    for cfg in elegidas:
        print("Evaluando %-13s %s" % (cfg["nombre"], cfg["descripcion"]))
        corridas.append(evaluar(cfg, textos, examen, embeddings, vectores_preguntas))
        c = corridas[-1]
        print("   %d fragmentos | acierto@5 %s | producción %s | rechazadas %s" % (
            c["fragmentos"], pct(acierto(c, 5)), pct(acierto(c, TOP_K_APP, UMBRAL_APP)), pct(rechazo(c, UMBRAL_APP))))

    RESULTADOS.mkdir(exist_ok=True)
    sello = datetime.datetime.now().strftime("%Y-%m-%d_%H%M")
    sufijo = "_corpus-extra" if n_extra else ""
    ruta_md = RESULTADOS / ("experimento-chunks%s_%s.md" % (sufijo, sello))
    informe(corridas, examen, ruta_md, n_extra)
    (RESULTADOS / ("experimento-chunks%s_%s.json" % (sufijo, sello))).write_text(
        json.dumps(corridas, ensure_ascii=False, indent=1), encoding="utf-8")
    print("\nInforme: %s" % ruta_md.relative_to(RAIZ))


if __name__ == "__main__":
    main()
