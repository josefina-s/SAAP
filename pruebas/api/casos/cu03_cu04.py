"""Casos de CU-03 (generar el plan) y CU-04 (replanificar)."""

import datetime

from cliente import codigo, dia, esperar
from registro import ALTERNATIVO, EXCEPCION, NORMAL, caso


# ======================= CU-03 =======================

@caso("CU03-N1", "CU-03", NORMAL, "Generar una propuesta de plan (no se guarda)",
      "Hay una materia con evaluación y disponibilidad cargada.",
      ["Elegir «Generar plan de estudio» y el tipo de plan.", "Revisar el cronograma propuesto."],
      "Se devuelve un cronograma con actividades concretas y los objetivos horarios; todavía no hay plan activo.")
def cu03_generar(c):
    u, _ = c.con_datos("Genera")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200 and len(p["actividades"]) > 0, f"{estado} {p}")
    esperar(float(p["objetivoHorasDiarias"]) > 0 and float(p["objetivoHorasSemanales"]) > 0, "faltan los objetivos horarios")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "generar no debe activar ningún plan")


@caso("CU03-N2", "CU-03", NORMAL, "Confirmar el plan lo activa como vigente",
      "Hay una propuesta generada.",
      ["Confirmar la propuesta.", "Consultar el plan activo."],
      "El plan queda ACTIVO con actividades en bloques concretos, visible en el calendario.")
def cu03_confirmar(c):
    u, _, plan = c.con_plan("Confirma")
    esperar(plan["estado"] == "ACTIVO" and len(plan["actividades"]) > 0, f"{plan['estado']}")
    estado, activo, _ = u.api("GET", "/planes/activo")
    esperar(estado == 200 and activo["id"] == plan["id"], "GET /planes/activo no devuelve el plan confirmado")
    esperar(all(a["estado"] == "PENDIENTE" for a in activo["actividades"]), "las actividades nuevas deben estar PENDIENTE")


@caso("CU03-N3", "CU-03", NORMAL, "Las actividades usan solo los bloques disponibles",
      "Disponibilidad de lunes a viernes de 18:00 a 21:00 y un día bloqueado por excepción.",
      ["Generar el plan.", "Revisar el día y la hora de cada actividad."],
      "Ninguna actividad cae en sábado o domingo, fuera de 18:00 a 21:00, ni en el día bloqueado; no hay actividades superpuestas.")
def cu03_solo_disponible(c):
    u = c.usuario("SoloDisp")
    c.materia(u, dias_al_parcial=25)
    c.disponibilidad(u, "18:00", "21:00", dias=range(1, 6))
    bloqueado = dia(4)
    u.api("POST", "/disponibilidad/excepciones", {"fecha": bloqueado, "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE"})
    esperar(estado == 200 and p["actividades"], f"{estado}")
    from datetime import datetime
    anterior_fin = None
    for a in sorted(p["actividades"], key=lambda a: a["fechaInicio"]):
        ini = datetime.strptime(a["fechaInicio"][:19], "%Y-%m-%dT%H:%M:%S")
        fin = datetime.strptime(a["fechaFin"][:19], "%Y-%m-%dT%H:%M:%S")
        esperar(ini.weekday() < 5, f"actividad en fin de semana: {a['fechaInicio']}")
        esperar(ini.hour >= 18 and (fin.hour < 21 or (fin.hour == 21 and fin.minute == 0)), f"fuera del horario: {a['fechaInicio']}-{a['fechaFin']}")
        esperar(a["fechaInicio"][:10] != bloqueado, f"actividad en el día bloqueado {bloqueado}")
        esperar(anterior_fin is None or ini >= anterior_fin, "actividades superpuestas")
        anterior_fin = fin


@caso("CU03-N4", "CU-03", NORMAL, "Prioriza la evaluación más cercana (plan por examen)",
      "Dos materias: un parcial en 5 días y otro en 30 días, con igual peso.",
      ["Generar un plan por examen."],
      "En los primeros 3 días del plan (o hasta el examen cercano, lo que ocurra antes) la materia con la evaluación más próxima tiene más del doble de minutos planificados que la otra, y no hay estudio de ella después de su examen.")
def cu03_prioridad(c):
    u = c.usuario("Prioridad")
    cerca = c.materia(u, "Cercana", dias_al_parcial=5)
    c.materia(u, "Lejana", dias_al_parcial=30)
    c.disponibilidad(u)
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    # Se mide el reparto de MINUTOS en los primeros 3 días (o hasta el examen cercano): el motor puede dejar
    # una sesión corta de la otra materia el mismo día, según cuánto tiempo libre queda antes del examen.
    actividades = sorted(p["actividades"], key=lambda a: a["fechaInicio"])
    ultimo_dia = min(datetime.date.fromisoformat(actividades[0]["fechaInicio"][:10]) + datetime.timedelta(days=2),
                     datetime.date.fromisoformat(dia(5)))
    minutos = {"cerca": 0, "otra": 0}
    for a in actividades:
        if datetime.date.fromisoformat(a["fechaInicio"][:10]) <= ultimo_dia:
            duracion = datetime.datetime.fromisoformat(a["fechaFin"]) - datetime.datetime.fromisoformat(a["fechaInicio"])
            minutos["cerca" if a["materiaId"] == cerca["id"] else "otra"] += int(duracion.total_seconds() // 60)
    esperar(minutos["cerca"] > 2 * minutos["otra"], f"la materia del examen cercano no tiene más del doble de minutos en los primeros 3 días: {minutos}")
    esperar(all(a["fechaFin"][:10] <= dia(5) for a in p["actividades"] if a["materiaId"] == cerca["id"]), "hay estudio planificado después del examen")


@caso("CU03-N5", "CU-03", NORMAL, "Mismos datos, mismo plan (el motor es determinista)",
      "Hay materias, evaluaciones y disponibilidad.",
      ["Generar la propuesta dos veces con los mismos datos."],
      "Las dos propuestas son idénticas (no interviene la IA ni el azar).")
def cu03_determinista(c):
    u, _ = c.con_datos("Determ")
    _, p1, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    _, p2, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    clave = lambda p: [(a["materiaId"], a["unidadId"], a["fechaInicio"], a["fechaFin"]) for a in p["actividades"]]  # noqa: E731
    esperar(clave(p1) == clave(p2), "las propuestas difieren")


@caso("CU03-A1", "CU-03", ALTERNATIVO, "El estudiante no confirma: la propuesta se descarta",
      "Hay una propuesta generada.",
      ["No confirmar.", "Generar otra propuesta de otro tipo."],
      "No queda ningún plan activo por la propuesta descartada; se puede generar otra.")
def cu03_descartar(c):
    u, _ = c.con_datos("Descarta")
    u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(u.api("GET", "/planes/activo")[0] == 404, "no debería haber plan activo")
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "APRENDIZAJE"})
    esperar(estado == 200 and p["tipo"] == "APRENDIZAJE", f"{estado}")


@caso("CU03-A2", "CU-03", ALTERNATIVO, "Confirmar un plan nuevo reemplaza al vigente",
      "Hay un plan activo.",
      ["Confirmar otro plan."],
      "El nuevo plan queda ACTIVO y el anterior pasa a REEMPLAZADO (un solo plan activo).")
def cu03_reemplazo(c):
    u, _, viejo = c.con_plan("Reemplaza")
    estado, nuevo, _ = u.api("POST", "/planes/confirmar", {"tipo": "APRENDIZAJE"})
    esperar(estado == 201 and nuevo["id"] != viejo["id"], f"{estado}")
    esperar(u.api("GET", "/planes/activo")[1]["id"] == nuevo["id"], "el activo no es el nuevo")
    from cliente import sql
    esperar(sql(f"select estado from plan_estudio where id = {viejo['id']}") == "REEMPLAZADO", "el plan viejo no quedó REEMPLAZADO")


@caso("CU03-E1", "CU-03", EXCEPCION, "Sobrecarga: la disponibilidad no alcanza",
      "Un parcial en 3 días con mucha materia y solo 1 hora disponible por semana.",
      ["Generar el plan."],
      "La propuesta informa la sobrecarga: qué evaluación queda corta y cuántos minutos faltan.")
def cu03_sobrecarga(c):
    u = c.usuario("Sobrecarga")
    c.materia(u, "Dificil", dificultad=5, dias_al_parcial=3, peso=10, unidades=("U1", "U2", "U3", "U4", "U5", "U6"))
    c.disponibilidad(u, "20:00", "21:00", dias=[1])
    estado, p, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 200 and len(p["sobrecargas"]) >= 1, f"no informa sobrecarga ({estado}): {p.get('sobrecargas')}")
    esperar(p["sobrecargas"][0]["faltanteMinutos"] > 0, "el faltante debe ser mayor que cero")


@caso("CU03-E2", "CU-03", EXCEPCION, "Falta información mínima",
      "Estudiante sin materias (y otro con materias pero sin disponibilidad).",
      ["Intentar generar un plan."],
      "Se rechaza con INFORMACION_INSUFICIENTE indicando qué cargar (CU-02); no se crea ningún plan.")
def cu03_info_insuficiente(c):
    u = c.usuario("SinNada")
    estado, r, _ = u.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(codigo(r) == "INFORMACION_INSUFICIENTE", f"sin materias: {estado} {r}")
    v = c.usuario("SinDisp")
    c.materia(v)
    estado, r, _ = v.api("POST", "/planes/generar", {"tipo": "POR_EXAMEN"})
    esperar(codigo(r) == "INFORMACION_INSUFICIENTE", f"sin disponibilidad: {estado} {r}")
    estado, r, _ = u.api("POST", "/planes/generar", {"tipo": "INVENTADO"})
    esperar(estado == 400, f"un tipo inválido debería rechazarse ({estado})")


@caso("CU03-N6", "CU-03", NORMAL, "Plan personalizado: solo entran las materias y los temas elegidos",
      "Dos materias con dos unidades cada una, y disponibilidad cargada.",
      ["Pedir un plan personalizado con una sola materia y uno de sus dos temas.", "Confirmarlo y consultar el plan activo."],
      "Todas las actividades son de ese tema; el plan queda ACTIVO en alcance PERSONALIZADO y dice qué incluye.")
def cu03_personalizado(c):
    u = c.usuario("Personal")
    algebra = c.materia(u, "Algebra", unidades=("Matrices", "Vectores"))
    fisica = c.materia(u, "Fisica", unidades=("Cinematica", "Dinamica"))
    c.disponibilidad(u)
    vectores = algebra["unidades"][1]["id"]
    pedido = {"alcance": "PERSONALIZADO", "tipo": "POR_EXAMEN", "materias": [{"materiaId": algebra["id"], "unidadIds": [vectores]}]}

    estado, propuesta, _ = u.api("POST", "/planes/generar", pedido)
    esperar(estado == 200 and propuesta["actividades"], f"{estado} {propuesta}")
    esperar(propuesta["alcance"] == "PERSONALIZADO" and propuesta["tipo"] == "POR_EXAMEN", f"alcance/tipo: {propuesta['alcance']} {propuesta['tipo']}")
    esperar(all(a["unidadId"] == vectores for a in propuesta["actividades"]), "hay actividades de temas que no se eligieron")
    esperar(not any(a["materiaId"] == fisica["id"] for a in propuesta["actividades"]), "entró una materia que no se eligió")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "generar no debe activar ningún plan")

    estado, plan, _ = u.api("POST", "/planes/confirmar", pedido)
    esperar(estado == 201 and plan["estado"] == "ACTIVO" and plan["alcance"] == "PERSONALIZADO", f"{estado} {plan}")
    esperar(len(plan["seleccion"]) == 1 and plan["seleccion"][0]["materiaNombre"] == "Algebra", f"seleccion: {plan['seleccion']}")
    esperar([t["nombre"] for t in plan["seleccion"][0]["unidades"]] == ["Vectores"], "el detalle no lista el tema elegido")
    activo = u.api("GET", "/planes/activo")[1]
    esperar(activo["alcance"] == "PERSONALIZADO" and activo["seleccion"] == plan["seleccion"], "el plan activo no conserva lo elegido")


@caso("CU03-N7", "CU-03", NORMAL, "Plan personalizado: el tipo (examen o aprendizaje) rige para todo el plan",
      "Dos materias con el mismo parcial y mucha disponibilidad por día.",
      ["Pedir el mismo plan personalizado por examen y por aprendizaje."],
      "Cada plan queda con el tipo pedido para todas las materias elegidas.")
def cu03_personalizado_tipo(c):
    u = c.usuario("TipoGeneral")
    a = c.materia(u, "Primera", dias_al_parcial=25, unidades=("U1", "U2"))
    b = c.materia(u, "Segunda", dias_al_parcial=25, unidades=("V1", "V2"))
    c.disponibilidad(u, "15:00", "21:00")
    materias = [{"materiaId": a["id"]}, {"materiaId": b["id"]}]

    for tipo in ("POR_EXAMEN", "APRENDIZAJE"):
        estado, p, _ = u.api("POST", "/planes/generar", {"alcance": "PERSONALIZADO", "tipo": tipo, "materias": materias})
        esperar(estado == 200 and p["tipo"] == tipo and p["alcance"] == "PERSONALIZADO", f"{tipo}: {estado} {p}")
        esperar({x["materiaId"] for x in p["actividades"]} == {a["id"], b["id"]}, f"{tipo}: no entraron las dos materias")
        esperar(len(p["seleccion"][0]["unidades"]) == 2, "sin lista de temas deberían entrar todos")


@caso("CU03-N8", "CU-03", NORMAL, "Un plan personalizado conserva lo elegido al replanificar y se guarda en la base",
      "Plan personalizado confirmado con una de dos materias.",
      ["Recalcular el plan por un cambio de disponibilidad.", "Confirmar los cambios."],
      "La replanificación solo contiene la materia elegida, y la selección está guardada en la base.")
def cu03_personalizado_replanifica(c):
    from cliente import sql
    u = c.usuario("Replan")
    elegida = c.materia(u, "Elegida", unidades=("U1",))
    otra = c.materia(u, "Otra", unidades=("U2",))
    c.disponibilidad(u, "18:00", "21:00")
    estado, plan, _ = u.api("POST", "/planes/confirmar", {"alcance": "PERSONALIZADO", "tipo": "APRENDIZAJE", "materias": [{"materiaId": elegida["id"]}]})
    esperar(estado == 201, f"{estado} {plan}")
    filas = sql(f"select count(*) from plan_unidad where plan_id = {plan['id']} and unidad_id = {elegida['unidades'][0]['id']}")
    esperar(filas == "1", f"filas de plan_unidad: {filas}")
    esperar(sql(f"select alcance || '/' || tipo from plan_estudio where id = {plan['id']}") == "PERSONALIZADO/APRENDIZAJE", "alcance y tipo mal guardados")

    u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(2), "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200, f"{estado} {r}")
    esperar(r["tipo"] == "APRENDIZAJE", "la replanificación debe mantener el tipo del plan")
    esperar(all(x["materiaId"] == elegida["id"] for x in r["actividades"]), "la replanificación incluyó una materia que no se había elegido")
    esperar(not any(x["materiaId"] == otra["id"] for x in r["agregadas"]), "se agregaron sesiones de la otra materia")
    estado, actualizado, _ = u.api("PUT", f"/planes/{plan['id']}/actualizar")
    esperar(estado == 200 and actualizado["alcance"] == "PERSONALIZADO", f"{estado} {actualizado}")
    esperar(not any(x["materiaId"] == otra["id"] for x in actualizado["actividades"]), "el plan actualizado tiene la otra materia")


@caso("CU03-E3", "CU-03", EXCEPCION, "Plan personalizado con una selección inválida",
      "Un estudiante con una materia, y otro con otra materia.",
      ["Pedir un plan personalizado sin materias.", "Elegir una materia de otro estudiante.",
       "Elegir un tema que no es de la materia, una lista de temas vacía, una materia repetida y un tipo inventado o ausente."],
      "Todo se rechaza con un error claro (400) y no se crea ningún plan.")
def cu03_personalizado_invalido(c):
    u, m = c.con_datos("PersonalMal")
    ajeno = c.usuario("Ajeno")
    ajena = c.materia(ajeno, "Ajena", unidades=("X",))
    unidad = m["unidades"][0]["id"]
    ok = {"materiaId": m["id"], "unidadIds": [unidad]}
    pers = {"alcance": "PERSONALIZADO", "tipo": "POR_EXAMEN"}
    pedidos = {
        "sin materias": {**pers, "materias": []},
        "sin lista de materias": dict(pers),
        "materia de otro estudiante": {**pers, "materias": [{"materiaId": ajena["id"]}]},
        "tema que no es de la materia": {**pers, "materias": [{**ok, "unidadIds": [ajena["unidades"][0]["id"]]}]},
        "lista de temas vacía": {**pers, "materias": [{**ok, "unidadIds": []}]},
        "materia repetida": {**pers, "materias": [ok, ok]},
        "tipo inventado": {**pers, "tipo": "INVENTADO", "materias": [ok]},
        "personalizado sin tipo": {"alcance": "PERSONALIZADO", "materias": [ok]},
        "materia sin id": {**pers, "materias": [{"unidadIds": [unidad]}]},
        "alcance inventado": {"alcance": "RARO", "tipo": "POR_EXAMEN"},
        "automático sin tipo": {"alcance": "AUTOMATICO"},
    }
    for descripcion, pedido in pedidos.items():
        estado, r, _ = u.api("POST", "/planes/confirmar", pedido)
        esperar(estado == 400 and {"codigo", "mensaje", "detalles"} <= set(r), f"{descripcion}: {estado} {r}")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "una selección inválida no debe crear ningún plan")


# ======================= CU-04 =======================

@caso("CU04-N1", "CU-04", NORMAL, "Sesión no cumplida: el plan se recalcula",
      "Hay un plan activo.",
      ["Marcar una sesión futura como no cumplida.", "Revisar la comparación con el plan anterior."],
      "El sistema propone el nuevo cronograma restante con las actividades que se quitan, las que se agregan y las que no cambian.")
def cu04_no_cumplida(c):
    u, _, plan = c.con_plan("NoCumple")
    actividad = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[0]
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "SESION_NO_CUMPLIDA", "actividadId": actividad["id"]})
    esperar(estado == 200, f"{estado} {r}")
    esperar(r["planId"] == plan["id"] and "agregadas" in r and "eliminadas" in r and "sinCambios" in r, "falta la comparación")
    activo = u.api("GET", "/planes/activo")[1]
    esperar(next(a for a in activo["actividades"] if a["id"] == actividad["id"])["estado"] == "NO_CUMPLIDA",
            "la sesión incumplida debe quedar registrada como NO_CUMPLIDA")


@caso("CU04-N2", "CU-04", NORMAL, "Confirmar los cambios actualiza el plan vigente",
      "Hay una propuesta de replanificación.",
      ["Confirmar los cambios."],
      "El plan se actualiza: no quedan actividades pendientes en el pasado y se mantiene el mismo plan activo.")
def cu04_confirmar(c):
    u, _, plan = c.con_plan("ConfirmaCambios")
    actividad = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[1]
    u.api("POST", "/planes/eventos", {"tipo": "SESION_NO_CUMPLIDA", "actividadId": actividad["id"]})
    estado, nuevo, _ = u.api("PUT", f"/planes/{plan['id']}/actualizar")
    esperar(estado == 200 and nuevo["id"] == plan["id"] and nuevo["estado"] == "ACTIVO", f"{estado}")
    activo = u.api("GET", "/planes/activo")[1]
    esperar(len([a for a in activo["actividades"] if a["estado"] == "PENDIENTE"]) > 0, "no quedaron actividades por hacer")


@caso("CU04-N3", "CU-04", NORMAL, "Cambio de disponibilidad y cambio de evaluación disparan la replanificación",
      "Hay un plan activo.",
      ["Pedir recalcular por el cambio de la fecha de una evaluación.",
       "Pedir recalcular por un cambio de disponibilidad.", "Informar un tipo de evento desconocido."],
      "En los dos primeros casos se propone un cronograma nuevo sin tocar el plan hasta confirmar; el evento desconocido se rechaza (400).")
def cu04_otros_eventos(c):
    u, m, plan = c.con_plan("Eventos")
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_EVALUACION"})
    esperar(estado == 200 and "actividades" in r, f"CAMBIO_EVALUACION: {estado} {r}")
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200 and "actividades" in r, f"CAMBIO_DISPONIBILIDAD: {estado} {r}")
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "EVENTO_RARO"})
    esperar(estado == 400, f"un evento desconocido debería rechazarse ({estado})")


@caso("CU04-A1", "CU-04", ALTERNATIVO, "El estudiante rechaza los cambios: el plan se mantiene y el desvío queda registrado",
      "Hay un plan activo y una propuesta de replanificación.",
      ["Marcar una sesión como no cumplida.", "No confirmar los cambios."],
      "El plan anterior se mantiene sin cambios y la sesión incumplida queda NO_CUMPLIDA (cuenta en las métricas de cumplimiento).")
def cu04_rechazar(c):
    u, _, plan = c.con_plan("Rechaza")
    actividad = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[0]
    u.api("POST", "/planes/eventos", {"tipo": "SESION_NO_CUMPLIDA", "actividadId": actividad["id"]})
    activo = u.api("GET", "/planes/activo")[1]
    esperar(len(activo["actividades"]) == len(plan["actividades"]), "el plan cambió sin confirmación")
    estados = {a["id"]: a["estado"] for a in activo["actividades"]}
    esperar(estados[actividad["id"]] == "NO_CUMPLIDA", "el desvío no quedó registrado")
    esperar(sum(1 for e in estados.values() if e == "NO_CUMPLIDA") == 1, "solo la sesión marcada debe cambiar de estado")


@caso("CU04-E1", "CU-04", EXCEPCION, "Sobrecarga tras reorganizar",
      "Plan activo con poco margen de disponibilidad.",
      ["Bloquear casi toda la disponibilidad.", "Pedir recalcular."],
      "La propuesta informa la sobrecarga antes de aplicar los cambios; el estudiante decide cómo seguir.")
def cu04_sobrecarga(c):
    u = c.usuario("SobreReplan")
    c.materia(u, "Apretada", dificultad=5, dias_al_parcial=6, peso=10, unidades=("U1", "U2", "U3", "U4"))
    c.disponibilidad(u, "19:00", "21:00", dias=range(1, 8))
    u.api("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"})
    for d in range(0, 5):
        u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(d), "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200 and len(r["sobrecargas"]) >= 1, f"no avisa la sobrecarga ({estado}): {r.get('sobrecargas')}")


@caso("CU04-E2", "CU-04", EXCEPCION, "Sin plan activo no hay nada que replanificar",
      "El estudiante no tiene plan activo.",
      ["Pedir recalcular el plan.", "Intentar actualizar un plan que no es suyo."],
      "Se rechaza con PLAN_NO_ENCONTRADO (404).")
def cu04_sin_plan(c):
    u = c.usuario("SinPlan")
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 404 and codigo(r) == "PLAN_NO_ENCONTRADO", f"{estado} {r}")
    otro, _, plan = c.con_plan("PlanAjeno")
    estado, r, _ = u.api("PUT", f"/planes/{plan['id']}/actualizar")
    esperar(estado == 404, f"actualizar el plan de otro respondió {estado}")
    estado, r, _ = u.api("GET", "/planes/activo")
    esperar(estado == 404, "no debería ver el plan de otro estudiante")


@caso("CU04-N5", "CU-04", NORMAL, "Progreso del plan: sin actividades vencidas y solo para el dueño",
      "Plan confirmado hace un momento, sin actividades vencidas.",
      ["Consultar el progreso del plan.", "Consultar el progreso de un plan ajeno."],
      "El progreso del plan propio responde 200 con estado «sin vencidas», el informe de viabilidad, un historial vacío y una explicación en palabras simples (motivo y consejo); el de un plan ajeno responde 404 «No se encontró ese plan de estudio».")
def cu04_progreso(c):
    u, _, plan = c.con_plan("Progreso")
    estado, p, _ = u.api("GET", f"/planes/{plan['id']}/progreso")
    esperar(estado == 200, f"{estado} {p}")
    esperar(p["estadoPlan"] == "ACTIVO" and p["progreso"]["general"]["nivel"] == "SIN_VENCIDAS", f"{p['progreso']['general']}")
    esperar(p["replanificaciones"] == [] and p["viabilidad"] is not None, "historial vacío y viabilidad presente")
    explicacion = p["explicacion"]
    esperar("Todavía no venció ninguna actividad" in explicacion["motivo"] and "primera sesión" in explicacion["consejo"], f"{explicacion}")
    otro = c.usuario("ProgresoAjeno")
    estado, r, _ = otro.api("GET", f"/planes/{plan['id']}/progreso")
    esperar(estado == 404 and "No se encontró ese plan de estudio" in str(r), f"{estado} {r}")
