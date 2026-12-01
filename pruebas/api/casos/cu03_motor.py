"""Casos del motor de planificación (CU-03 y CU-04, rediseño «Planificador v2»).

Comprueban desde la API las reglas del algoritmo: reparto por ritmo, repaso final, tipo por aprendizaje
(2 o 3 veces por semana, repasos espaciados), evaluación objetivo, topes de horas, informe de viabilidad,
avisos y replanificación con lo guardado. Los detalles numéricos finos están en los tests JUnit
(MotorPlanificacionTest); acá se verifica que la API los cumpla de punta a punta.
"""

import datetime

from cliente import dia, esperar
from registro import ALTERNATIVO, EXCEPCION, NORMAL, caso


def _fecha(texto):
    return datetime.datetime.strptime(texto[:19], "%Y-%m-%dT%H:%M:%S")


def _minutos(a):
    return int((_fecha(a["fechaFin"]) - _fecha(a["fechaInicio"])).total_seconds() // 60)


def _por_dia(actividades):
    total = {}
    for a in actividades:
        d = a["fechaInicio"][:10]
        total[d] = total.get(d, 0) + _minutos(a)
    return total


def _por_semana(actividades):
    """Minutos por semana (lunes) de una lista de actividades."""
    total = {}
    for a in actividades:
        f = _fecha(a["fechaInicio"]).date()
        lunes = str(f - datetime.timedelta(days=f.weekday()))
        total[lunes] = total.get(lunes, 0) + _minutos(a)
    return total


def _materia_con_evaluaciones(u, nombre, evaluaciones, unidades=("U1", "U2"), dificultad=3):
    """Crea una materia con varias evaluaciones: [(titulo, dias, peso)]."""
    estado, m, _ = u.api("POST", "/materias", {
        "nombre": nombre, "dificultad": dificultad, "periodo": "2026-2C",
        "unidades": [{"nombre": n, "orden": i + 1} for i, n in enumerate(unidades)],
        "evaluaciones": [{"tipo": "PARCIAL", "titulo": t, "fecha": dia(d), "peso": p} for t, d, p in evaluaciones],
    })
    esperar(estado == 201, f"no se pudo crear la materia ({estado}: {m})")
    return m


@caso("CU03-N9", "CU-03", NORMAL, "Plan por examen: reparto entre materias, máximo 3 por día y repaso al final",
      "Cuatro materias con parcial en 12 a 20 días y disponibilidad de 4 horas por día.",
      ["Generar un plan por examen.", "Revisar cuántas materias se estudian cada día y qué se hace en los últimos días antes del examen."],
      "Ningún día tiene más de 3 materias, nada se planifica después del examen y el repaso de cada materia ocurre solo en sus 2 últimos días de estudio.")
def cu03_reparto_por_examen(c):
    u = c.usuario("RepartoEx")
    materias = [c.materia(u, f"Mat{i}", dias_al_parcial=12 + 3 * i, unidades=("A", "B", "C")) for i in range(4)]
    c.disponibilidad(u, "16:00", "20:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200 and p["actividades"], f"{estado}")
    materias_por_dia = {}
    for a in p["actividades"]:
        materias_por_dia.setdefault(a["fechaInicio"][:10], set()).add(a["materiaId"])
    esperar(max(len(v) for v in materias_por_dia.values()) <= 3, "hay días con más de 3 materias")
    for i, m in enumerate(materias):
        propias = [a for a in p["actividades"] if a["materiaId"] == m["id"]]
        examen = dia(12 + 3 * i)
        esperar(all(a["fechaFin"][:10] < examen for a in propias), f"{m['nombre']}: hay estudio el día del examen o después")
        ultimos = sorted({a["fechaInicio"][:10] for a in propias})[-2:]
        repasos = [a for a in propias if a["tipo"] == "REPASO"]
        esperar(repasos, f"{m['nombre']}: no hay repaso final")
        esperar(all(a["fechaInicio"][:10] in ultimos for a in repasos), f"{m['nombre']}: hay repaso antes de los 2 últimos días")
        esperar(any(a["tipo"] == "ESTUDIO" for a in propias), f"{m['nombre']}: no hay sesiones de estudio")
    esperar(all(a["motivo"] for a in p["actividades"]), "toda actividad debería explicar su motivo")


@caso("CU03-N10", "CU-03", NORMAL, "Plan por examen: el repaso es alrededor del 20 % del trabajo",
      "Una materia con tres unidades, un parcial en 20 días y mucha disponibilidad.",
      ["Generar un plan por examen.", "Sumar los minutos de repaso y de estudio."],
      "El repaso representa entre el 15 % y el 25 % del total planificado (el 20 % de las horas pendientes).")
def cu03_repaso_veinte(c):
    u = c.usuario("RepasoPct")
    c.materia(u, "Unica", dias_al_parcial=20, unidades=("A", "B", "C"))
    c.disponibilidad(u, "15:00", "21:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200, f"{estado}")
    repaso = sum(_minutos(a) for a in p["actividades"] if a["tipo"] == "REPASO")
    total = sum(_minutos(a) for a in p["actividades"])
    esperar(total > 0 and 0.15 <= repaso / total <= 0.25, f"repaso {repaso} de {total} min ({repaso / total:.0%})")


@caso("CU03-N11", "CU-03", NORMAL, "Evaluación objetivo: la materia se prepara para la evaluación elegida",
      "Una materia con un parcial en 10 días y un final en 40 días.",
      ["Pedir un plan personalizado por examen sin elegir evaluación.", "Pedirlo de nuevo eligiendo el final."],
      "Sin elegir, el plan prepara el parcial (la próxima); eligiendo el final, todas las sesiones son para el final y llegan hasta antes de su fecha.")
def cu03_evaluacion_objetivo(c):
    u = c.usuario("EvalObj")
    m = _materia_con_evaluaciones(u, "Doble", [("Parcial", 10, 8), ("Final", 40, 10)], unidades=("A", "B", "C"))
    c.disponibilidad(u, "16:00", "21:00")
    final = next(e for e in m["evaluaciones"] if e["titulo"] == "Final")
    base = {"alcance": "PERSONALIZADO", "tipo": "POR_EXAMEN"}
    estado, p1, _ = u.api("POST", "/planes/generar", {**base, "materias": [{"materiaId": m["id"]}]})
    esperar(estado == 200 and p1["actividades"], f"{estado} {p1}")
    esperar({a["evaluacionTitulo"] for a in p1["actividades"]} == {"Parcial"}, "sin elegir debería prepararse la próxima evaluación")
    esperar(p1["informe"][0]["evaluacionTitulo"] == "Parcial", "el informe debe ser del parcial")
    estado, p2, _ = u.api("POST", "/planes/generar", {**base, "materias": [{"materiaId": m["id"], "evaluacionId": final["id"]}]})
    esperar(estado == 200 and p2["actividades"], f"{estado} {p2}")
    esperar({a["evaluacionTitulo"] for a in p2["actividades"]} == {"Final"}, "todas las sesiones deberían ser para el final")
    esperar(all(a["fechaFin"][:10] < dia(40) for a in p2["actividades"]), "hay sesiones después del final")
    esperar(max(a["fechaInicio"][:10] for a in p2["actividades"]) > dia(10), "el plan debería extenderse más allá del parcial")


@caso("CU03-N12", "CU-03", NORMAL, "Topes de horas por día y por semana",
      "Una materia con mucho trabajo y disponibilidad de 6 horas por día.",
      ["Generar un plan por aprendizaje con un tope de 1 hora por día y 4 por semana.", "Confirmarlo y consultar el plan activo."],
      "Ningún día supera 1 hora ni ninguna semana 4 horas; el plan guardado conserva los topes.")
def cu03_topes(c):
    u = c.usuario("Topes")
    c.materia(u, "Pesada", dias_al_parcial=40, dificultad=4, unidades=("A", "B", "C", "D"))
    c.disponibilidad(u, "15:00", "21:00")
    pedido = {"tipo": "APRENDIZAJE", "objetivoHorasDiarias": 1, "objetivoHorasSemanales": 4}
    estado, p, _ = u.api("POST", "/planes/generar", pedido)
    esperar(estado == 200 and p["actividades"], f"{estado} {p}")
    esperar(max(_por_dia(p["actividades"]).values()) <= 60, f"un día supera 1 hora: {_por_dia(p['actividades'])}")
    esperar(max(_por_semana(p["actividades"]).values()) <= 240, f"una semana supera 4 horas: {_por_semana(p['actividades'])}")
    estado, plan, _ = u.api("POST", "/planes/confirmar", pedido)
    esperar(estado == 201 and float(plan["topeHorasDiarias"]) == 1.0 and float(plan["topeHorasSemanales"]) == 4.0, f"{estado} {plan}")


@caso("CU03-N13", "CU-03", NORMAL, "Plan por aprendizaje: 2 o 3 sesiones por semana en días distintos",
      "Dos materias con varias unidades y disponibilidad todos los días.",
      ["Generar un plan por aprendizaje de 4 semanas.", "Contar, en las semanas completas, los días de estudio de cada materia."],
      "Cada materia se estudia 2 o 3 veces por semana, siempre en días distintos, y nunca hay más de 3 materias por día.")
def cu03_aprendizaje_frecuencia(c):
    u = c.usuario("Frecuencia")
    c.materia(u, "Alfa", dias_al_parcial=60, unidades=("A", "B", "C", "D", "E"))
    c.materia(u, "Beta", dias_al_parcial=60, unidades=("A", "B", "C", "D", "E"))
    c.disponibilidad(u, "16:00", "21:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE", "fechaFin": dia(34)})
    esperar(estado == 200 and p["actividades"], f"{estado} {p}")
    esperar(all(a["evaluacionId"] is None for a in p["actividades"]), "en aprendizaje las sesiones no se atan a una evaluación")
    inicio = datetime.date.fromisoformat(p["fechaInicio"])
    primer_lunes = inicio + datetime.timedelta(days=(7 - inicio.weekday()) % 7)
    controladas = 0
    for semana in range(0, 3):  # tres semanas completas, lunes a domingo
        lunes = primer_lunes + datetime.timedelta(days=7 * semana)
        dias_semana = {str(lunes + datetime.timedelta(days=i)) for i in range(7)}
        for materia in {a["materiaId"] for a in p["actividades"]}:
            estudio = [a for a in p["actividades"] if a["materiaId"] == materia and a["tipo"] == "ESTUDIO" and a["fechaInicio"][:10] in dias_semana]
            dias_distintos = {a["fechaInicio"][:10] for a in estudio}
            esperar(2 <= len(dias_distintos) <= 3, f"semana del {lunes}: {len(dias_distintos)} días de estudio")
            controladas += 1
    esperar(controladas >= 4, "no se controló ninguna semana completa")
    por_dia = {}
    for a in p["actividades"]:
        por_dia.setdefault(a["fechaInicio"][:10], set()).add(a["materiaId"])
    esperar(max(len(v) for v in por_dia.values()) <= 3, "hay días con más de 3 materias")


@caso("CU03-N14", "CU-03", NORMAL, "Plan por aprendizaje: repasos espaciados, metas semanales y fecha de fin",
      "Una materia fácil con tres unidades (15 horas), sin evaluaciones próximas, y disponibilidad todos los días.",
      ["Generar un plan por aprendizaje con fecha de fin a 3 semanas.", "Revisar los repasos, las metas semanales y la fecha de fin."],
      "Hay repasos cortos (20 a 30 minutos) de las unidades ya estudiadas, la propuesta trae metas semanales con horas y temas, y nada pasa de la fecha de fin pedida.")
def cu03_aprendizaje_repasos(c):
    u = c.usuario("Repasos")
    c.materia(u, "Estable", dificultad=1, dias_al_parcial=90, unidades=("A", "B", "C"))
    c.disponibilidad(u, "16:00", "21:00")
    fin = dia(21)
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE", "fechaFin": fin})
    esperar(estado == 200 and p["actividades"], f"{estado} {p}")
    esperar(p["fechaFin"] == fin, f"fechaFin de la propuesta: {p['fechaFin']}")
    esperar(all(a["fechaFin"][:10] <= fin for a in p["actividades"]), "hay sesiones después de la fecha de fin")
    repasos = [a for a in p["actividades"] if a["tipo"] == "REPASO"]
    esperar(repasos, "no hay repasos programados")
    esperar(all(20 <= _minutos(a) <= 30 for a in repasos), f"duración de repasos: {[_minutos(a) for a in repasos]}")
    primera = {}
    for a in sorted(p["actividades"], key=lambda a: a["fechaInicio"]):
        if a["tipo"] == "ESTUDIO":
            primera.setdefault(a["unidadId"], a["fechaInicio"])
    esperar(all(a["fechaInicio"] > primera[a["unidadId"]] for a in repasos), "hay un repaso antes de haber estudiado la unidad")
    esperar(len(p["metasSemanales"]) >= 3, f"metas semanales: {p['metasSemanales']}")
    esperar(all(float(m["horas"]) > 0 and m["unidades"] for m in p["metasSemanales"]), "una meta semanal sin horas o sin temas")
    informe = p["informe"][0]
    esperar(informe["evaluacionId"] is None and informe["estado"] in ("OK", "AJUSTADO"), f"informe: {informe}")


@caso("CU03-N15", "CU-03", NORMAL, "Informe de viabilidad: horas necesarias, disponibles y faltantes",
      "Una materia con parcial en 20 días y buena disponibilidad, y otra con parcial en 2 días y una sola hora libre.",
      ["Generar el plan por examen y revisar el informe de cada evaluación."],
      "La materia holgada figura con estado OK y sin faltante; la apretada figura en SOBRECARGA con horas faltantes mayores que cero.")
def cu03_informe(c):
    u = c.usuario("Informe")
    c.materia(u, "Holgada", dias_al_parcial=20, unidades=("A", "B"))
    apretada = c.materia(u, "Apretada", dificultad=5, dias_al_parcial=2, peso=10, unidades=("A", "B", "C", "D"))
    c.disponibilidad(u, "17:00", "21:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200 and len(p["informe"]) == 2, f"{estado} {p.get('informe')}")
    por_materia = {i["materiaNombre"]: i for i in p["informe"]}
    h, a = por_materia["Holgada"], por_materia["Apretada"]
    esperar(h["estado"] == "OK" and float(h["horasFaltantes"]) == 0, f"Holgada: {h}")
    esperar(float(h["horasNecesarias"]) > 0 and float(h["horasDisponibles"]) > float(h["horasNecesarias"]), f"Holgada: {h}")
    esperar(a["estado"] == "SOBRECARGA" and float(a["horasFaltantes"]) > 0, f"Apretada: {a}")
    esperar(any(s["evaluacionTitulo"] == "Parcial de Apretada" for s in p["sobrecargas"]), "la sobrecarga no nombra la evaluación")


@caso("CU03-N17", "CU-03", ALTERNATIVO, "Plan por aprendizaje: el ritmo semanal máximo no alcanza para la fecha de fin aunque sobre el tiempo libre",
      "Una materia difícil con tres unidades (más de 25 horas) y disponibilidad de 5 horas todos los días.",
      ["Generar un plan por aprendizaje con fecha de fin a 2 semanas.", "Revisar el informe y los avisos."],
      "El informe figura en SOBRECARGA con horas faltantes, aunque las horas disponibles superan a las necesarias, y un aviso explica que el límite es el ritmo máximo del plan (3 sesiones de 2 horas por semana en cada materia) y sugiere una fecha de fin más lejana.")
def cu03_ritmo_semanal(c):
    u = c.usuario("Ritmo")
    c.materia(u, "Pesada", dificultad=5, dias_al_parcial=90, unidades=("A", "B", "C"))
    c.disponibilidad(u, "16:00", "21:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE", "fechaFin": dia(13)})
    esperar(estado == 200 and p["actividades"], f"{estado} {p}")
    informe = p["informe"][0]
    esperar(informe["estado"] == "SOBRECARGA" and informe["horasFaltantes"] > 0, f"informe: {informe}")
    esperar(informe["horasDisponibles"] > informe["horasNecesarias"], f"el tiempo libre debería alcanzar: {informe}")
    esperar(any("ritmo máximo" in a and "3 sesiones de 2 h" in a for a in p["avisos"]), f"avisos: {p['avisos']}")


@caso("CU03-N16", "CU-03", ALTERNATIVO, "Materia sin evaluación futura o sin unidades: queda afuera y se avisa",
      "Una materia con parcial, una sin ninguna evaluación y una sin unidades.",
      ["Generar un plan por examen.", "Generar uno por aprendizaje."],
      "Por examen solo entra la materia con parcial y los avisos nombran las otras dos; por aprendizaje entra también la que no tiene evaluación.")
def cu03_avisos(c):
    u = c.usuario("Avisos")
    con = c.materia(u, "ConParcial", dias_al_parcial=15)
    sin_eval = _materia_con_evaluaciones(u, "SinEvaluacion", [], unidades=("A", "B"))
    c.materia(u, "SinUnidades", unidades=())
    c.disponibilidad(u, "16:00", "21:00")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200, f"{estado} {p}")
    esperar({a["materiaId"] for a in p["actividades"]} == {con["id"]}, "por examen solo debería entrar la materia con parcial")
    avisos = " ".join(p["avisos"])
    esperar("SinEvaluacion" in avisos and "SinUnidades" in avisos, f"avisos: {p['avisos']}")
    estado, q, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE"})
    esperar(estado == 200 and sin_eval["id"] in {a["materiaId"] for a in q["actividades"]}, "por aprendizaje debería entrar la materia sin evaluación")
    esperar("SinUnidades" in " ".join(q["avisos"]), f"avisos de aprendizaje: {q['avisos']}")


@caso("CU04-N4", "CU-04", NORMAL, "Replanificar conserva la evaluación objetivo, el período y los topes",
      "Plan personalizado por examen para el final de una materia con tope diario de 2 horas.",
      ["Confirmar el plan.", "Bloquear un día y recalcular.", "Confirmar los cambios."],
      "La replanificación sigue preparando el final, respeta el tope diario y el plan actualizado conserva lo elegido.")
def cu04_conserva_pedido(c):
    from cliente import sql
    u = c.usuario("ConservaPedido")
    m = _materia_con_evaluaciones(u, "Doble", [("Parcial", 10, 8), ("Final", 35, 10)], unidades=("A", "B", "C"))
    c.disponibilidad(u, "16:00", "21:00")
    final = next(e for e in m["evaluaciones"] if e["titulo"] == "Final")
    pedido = {"alcance": "PERSONALIZADO", "tipo": "POR_EXAMEN", "objetivoHorasDiarias": 2, "materias": [{"materiaId": m["id"], "evaluacionId": final["id"]}]}
    estado, plan, _ = u.api("POST", "/planes/confirmar", pedido)
    esperar(estado == 201, f"{estado} {plan}")
    esperar(sql(f"select evaluacion_id from plan_unidad where plan_id = {plan['id']} limit 1") == str(final["id"]), "no se guardó la evaluación objetivo")
    u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(3), "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200 and r["actividades"], f"{estado} {r}")
    esperar({a["evaluacionTitulo"] for a in r["actividades"]} == {"Final"}, "la replanificación cambió la evaluación objetivo")
    esperar(max(_por_dia(r["actividades"]).values()) <= 120, "la replanificación ignoró el tope diario")
    esperar(not any(a["fechaInicio"][:10] == dia(3) for a in r["actividades"]), "hay sesiones en el día bloqueado")
    estado, actualizado, _ = u.api("PUT", f"/planes/{plan['id']}/actualizar")
    esperar(estado == 200 and float(actualizado["topeHorasDiarias"]) == 2.0, f"{estado} {actualizado}")


@caso("CU03-E4", "CU-03", EXCEPCION, "Fechas, topes y evaluación inválidos",
      "Un estudiante con una materia con parcial futuro y un parcial ya rendido, y otro estudiante con su propia materia.",
      ["Pedir un plan con fecha de inicio pasada, fin anterior al inicio, topes fuera de rango, "
       "una evaluación de otra materia, una evaluación ya rendida y una materia sin unidades en un plan personalizado."],
      "Todo se rechaza con 400 y un mensaje claro; no se crea ningún plan.")
def cu03_validaciones_nuevas(c):
    u = c.usuario("Valida")
    m = _materia_con_evaluaciones(u, "Base", [("Pasado", -5, 5), ("Futuro", 15, 8)])
    otra = _materia_con_evaluaciones(u, "Otra", [("Parcial otra", 12, 5)])
    sin_unidades = c.materia(u, "Vacia", unidades=())
    c.disponibilidad(u, "16:00", "21:00")
    pasado = next(e for e in m["evaluaciones"] if e["titulo"] == "Pasado")
    ajena = otra["evaluaciones"][0]
    pers = {"alcance": "PERSONALIZADO", "tipo": "POR_EXAMEN"}
    pedidos = {
        "inicio en el pasado": {"tipo": "POR_EXAMEN", "fechaInicio": dia(-3)},
        "fin anterior al inicio": {"tipo": "APRENDIZAJE", "fechaInicio": dia(5), "fechaFin": dia(2)},
        "tope diario bajo": {"tipo": "POR_EXAMEN", "objetivoHorasDiarias": 0.1},
        "tope diario alto": {"tipo": "POR_EXAMEN", "objetivoHorasDiarias": 30},
        "tope semanal alto": {"tipo": "POR_EXAMEN", "objetivoHorasSemanales": 200},
        "evaluación de otra materia": {**pers, "materias": [{"materiaId": m["id"], "evaluacionId": ajena["id"]}]},
        "evaluación ya rendida": {**pers, "materias": [{"materiaId": m["id"], "evaluacionId": pasado["id"]}]},
        "materia sin unidades": {**pers, "materias": [{"materiaId": sin_unidades["id"]}]},
    }
    for descripcion, pedido in pedidos.items():
        estado, r, _ = u.api("POST", "/planes/confirmar", pedido)
        esperar(estado == 400 and r.get("mensaje"), f"{descripcion}: {estado} {r}")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "un pedido inválido no debe crear ningún plan")
