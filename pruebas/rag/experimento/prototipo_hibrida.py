"""Prototipo (NO forma parte del proyecto): busqueda hibrida = vectores + BM25, fusionados con RRF.
Usa la cache de embeddings del experimento de chunks: no llama a OpenAI."""
import sys, json, math, re, collections
import pathlib
sys.path.insert(0, str(pathlib.Path(__file__).parent))
sys.stdout.reconfigure(encoding="utf-8")
import ejecutar as E

STOP = set("""de la que el en y a los del se las por un para con no una su al lo como mas pero sus le ya o este si porque esta entre
cuando muy sin sobre tambien me hasta hay donde quien desde todo nos durante todos uno les ni contra otros ese eso ante ellos e
esto mi antes algunos que unos yo otro otras otra el tanto esa estos mucho quienes nada muchos cual poco ella estar estas algunas
algo nosotros es son ser fue ha han puede pueden cuales cual cuales que qué como cómo cuál se""".split())


def tokens(texto, prefijo):
    palabras = [p for p in E.normalizar_texto(texto).split() if p not in STOP and len(p) > 1]
    return [p[:prefijo] for p in palabras] if prefijo else palabras


class BM25:
    def __init__(self, docs, k1=1.5, b=0.75):
        self.docs, self.k1, self.b = docs, k1, b
        self.tf = [collections.Counter(d) for d in docs]
        self.largo = [len(d) for d in docs]
        self.prom = sum(self.largo) / len(docs)
        df = collections.Counter(t for d in docs for t in set(d))
        n = len(docs)
        self.idf = {t: math.log(1 + (n - c + 0.5) / (c + 0.5)) for t, c in df.items()}

    def puntaje(self, consulta):
        res = []
        for i, tf in enumerate(self.tf):
            s = 0.0
            for t in set(consulta):
                if t in tf:
                    s += self.idf[t] * tf[t] * (self.k1 + 1) / (tf[t] + self.k1 * (1 - self.b + self.b * self.largo[i] / self.prom))
            res.append(s)
        return res


def rrf(rankings, k=60, pesos=None):
    pesos = pesos or [1] * len(rankings)
    s = collections.defaultdict(float)
    for r, w in zip(rankings, pesos):
        for pos, i in enumerate(r):
            s[i] += w / (k + pos + 1)
    return sorted(s, key=lambda i: -s[i])


examen = json.loads(E.EXAMEN.read_text(encoding="utf-8"))
textos = json.loads((E.CACHE / "textos.json").read_text(encoding="utf-8"))
textos = {**textos, **json.loads((E.CACHE / "textos_extra.json").read_text(encoding="utf-8"))}
emb = E.Embeddings()
cfg = next(c for c in E.CONFIGURACIONES if c["nombre"] == (sys.argv[1] if len(sys.argv) > 1 else "base"))
indice = E.armar_indice(cfg, textos, examen)
vecs = emb.vectores([a for _, _, a in indice])
normas = [E.normalizar_texto(f) for _, f, _ in indice]
qvec = {p["id"]: v for p, v in zip(examen["preguntas"], emb.vectores([p["pregunta"] for p in examen["preguntas"]]))}


def rango(p, ranking):
    pos = []
    for fr in p["frases_esperadas"]:
        pos.append(E.posicion_de_frase(fr, ranking, normas))
    return None if None in pos else max(pos)


def correr(nombre, prefijo, modo, peso_bm25=1.0):
    bm = BM25([tokens(f, prefijo) for _, f, _ in indice])
    out = {}
    for p in examen["preguntas"]:
        if p["debe_rechazarse"]:
            continue
        denso = sorted(range(len(indice)), key=lambda i: -E.coseno(qvec[p["id"]], vecs[i]))
        sc = bm.puntaje(tokens(p["pregunta"], prefijo))
        lexico = sorted(range(len(indice)), key=lambda i: -sc[i])
        if modo == "denso":
            r = denso
        elif modo == "bm25":
            r = lexico
        else:
            r = rrf([denso, lexico], pesos=[1, peso_bm25])
        out[p["id"]] = rango(p, r)
    return out


def ac(res, k):
    return sum(1 for v in res.values() if v and v <= k)


variantes = [("solo vectores (actual)", 0, "denso"), ("solo palabras (BM25, exacto)", 0, "bm25"), ("solo palabras (BM25, raiz 6)", 6, "bm25"),
             ("HIBRIDA exacta (RRF)", 0, "rrf"), ("HIBRIDA raiz 6 (RRF)", 6, "rrf"), ("HIBRIDA raiz 5 (RRF)", 5, "rrf")]
base = correr(*variantes[0])
print("config del indice:", cfg["nombre"], "| fragmentos:", len(indice), "| preguntas validas:", len(base))
print("%-32s %5s %5s %5s %5s | cambios vs actual (aprobar@5)" % ("variante", "@1", "@3", "@5", "@8"))
for nombre, pref, modo in variantes:
    r = correr(nombre, pref, modo)
    mej = [q for q in r if (r[q] and r[q] <= 5) and not (base[q] and base[q] <= 5)]
    emp = [q for q in r if not (r[q] and r[q] <= 5) and (base[q] and base[q] <= 5)]
    print("%-32s %5d %5d %5d %5d | mejoran %s empeoran %s" % (nombre, ac(r, 1), ac(r, 3), ac(r, 5), ac(r, 8), ",".join(mej) or "-", ",".join(emp) or "-"))
print("\nPosicion donde aparece la respuesta (P08, P21) y las que fallan en la actual:")
for q in ("P08", "P21"):
    print(" ", q, {n: correr(n, pr, m).get(q) for n, pr, m in variantes})

print("\n--- P16: pregunta y frases ---")
for p in examen["preguntas"]:
    if p["id"] in ("P16", "P21"):
        print(p["id"], p["tipo"], "|", p["pregunta"], "|", p["frases_esperadas"])
print("\n--- sensibilidad al peso de BM25 en la fusion (RRF, raiz 6) ---")
for w in (0.3, 0.5, 1.0, 2.0):
    r = correr("x", 6, "rrf", w)
    mej = [q for q in r if (r[q] and r[q] <= 5) and not (base[q] and base[q] <= 5)]
    emp = [q for q in r if not (r[q] and r[q] <= 5) and (base[q] and base[q] <= 5)]
    print("peso BM25 %.1f: @1 %d @3 %d @5 %d @8 %d | mejoran %s empeoran %s | P16=%s P21=%s" % (w, ac(r, 1), ac(r, 3), ac(r, 5), ac(r, 8), mej or "-", emp or "-", r["P16"], r["P21"]))
print("dense: P16 =", base["P16"], "P21 =", base["P21"])
