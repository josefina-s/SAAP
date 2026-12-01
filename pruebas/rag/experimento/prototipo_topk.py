import sys, json
import pathlib
sys.path.insert(0, str(pathlib.Path(__file__).parent))
sys.stdout.reconfigure(encoding="utf-8")
import ejecutar as E

examen = json.loads(E.EXAMEN.read_text(encoding="utf-8"))
textos = json.loads((E.CACHE / "textos.json").read_text(encoding="utf-8"))
textos = {**textos, **json.loads((E.CACHE / "textos_extra.json").read_text(encoding="utf-8"))}
emb = E.Embeddings()
cfg = next(c for c in E.CONFIGURACIONES if c["nombre"] == "base")
indice = E.armar_indice(cfg, textos, examen)
vecs = emb.vectores([a for _, _, a in indice])
normas = [E.normalizar_texto(f) for _, f, _ in indice]
qv = {p["id"]: v for p, v in zip(examen["preguntas"], emb.vectores([p["pregunta"] for p in examen["preguntas"]]))}

valid = [p for p in examen["preguntas"] if not p["debe_rechazarse"]]
neg = [p for p in examen["preguntas"] if p["debe_rechazarse"]]
rank, chars, top1neg = {}, {}, {}
orden_de = {}
for p in examen["preguntas"]:
    o = sorted(range(len(indice)), key=lambda i: -E.coseno(qv[p["id"]], vecs[i]))
    orden_de[p["id"]] = o
for p in valid:
    o = orden_de[p["id"]]
    pos = [E.posicion_de_frase(f, o, normas) for f in p["frases_esperadas"]]
    rank[p["id"]] = None if None in pos else max(pos)

print("%-4s %-10s %-24s %-22s %-14s" % ("top", "aciertos", "texto a Kimi (car.)", "ajenas con algo >=0,30", "fragmentos >=0,30"))
for k in (3, 5, 6, 8, 10, 12):
    ac = sum(1 for p in valid if rank[p["id"]] and rank[p["id"]] <= k)
    envio = []
    nfrag = []
    for p in examen["preguntas"]:
        o = [i for i in orden_de[p["id"]][:k] if E.coseno(qv[p["id"]], vecs[i]) >= 0.30]
        envio.append(sum(len(indice[i][1]) for i in o))
        nfrag.append(len(o))
    # preguntas ajenas a las que el sistema le mandaria fragmentos a Kimi (el umbral no las frena)
    ajenas = sum(1 for p in neg if any(E.coseno(qv[p["id"]], vecs[i]) >= 0.30 for i in orden_de[p["id"]][:1]))
    print("%-4d %-10s %-24d %-22s %-14.1f" % (k, "%d/35" % ac, round(sum(envio) / len(envio)), "%d/9" % ajenas, sum(nfrag) / len(nfrag)))

print("\nPreguntas que SOLO se aprueban con mas fragmentos (posicion donde aparece la respuesta):")
for p in valid:
    r = rank[p["id"]]
    if r is None or r > 5:
        print("  %s %-28s posicion %s | %s" % (p["id"], p["tipo"], r, p["pregunta"]))
print("\nPreguntas que ya estaban en top 3 / top 5 de justo:", [(p["id"], rank[p["id"]]) for p in valid if rank[p["id"]] in (4, 5)])
