"""Casos de CU-05 (chat con el agente planificador) y CU-06 (alertas del agente de seguimiento)."""

import time

from cliente import codigo, esperar, multipart, sql
from registro import ALTERNATIVO, EXCEPCION, NORMAL, SEGURIDAD, caso


def _codigos(respuesta):
    return [a["codigo"] for a in respuesta["acciones"]]


def _vencer_sesiones(u, plan, cantidad=3, dias=4):
    """Simula un desvío: las primeras sesiones del plan quedan en el pasado y sin marcar."""
    sql(f"""update actividad_planificada set fecha_inicio = fecha_inicio - interval '{dias} days',
            fecha_fin = fecha_fin - interval '{dias} days'
            where id in (select id from actividad_planificada where plan_id = {plan['id']}
                         order by fecha_inicio limit {cantidad})""")


# ======================= CU-05 =======================

@caso("CU05-N1", "CU-05", NORMAL, "Armar el plan conversando",
      "Hay una materia, disponibilidad y el asistente está disponible.",
      ["Abrir el chat y pedir «armame un plan de estudio»."],
      "El asistente responde con la propuesta (calculada por el motor de planificación) y los botones Confirmar plan y Ver en el calendario. No se modifica ningún plan.",
      requiere="IA")
def cu05_armar_plan(c):
    u, _ = c.con_datos("ChatPlan")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "armame un plan de estudio"})
    esperar(estado == 200 and r["intencion"] == "GENERAR_PLAN" and r["generadoConIA"], f"{estado} {r}")
    esperar(r["propuestaPlan"] and len(r["propuestaPlan"]["actividades"]) > 0, "no devolvió la propuesta")
    esperar("CONFIRMAR_PLAN" in _codigos(r) and "VER_PLAN" in _codigos(r), f"faltan los botones: {_codigos(r)}")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "el agente no debe activar un plan por su cuenta")


@caso("CU05-N2", "CU-05", NORMAL, "Ajustar el plan: «mañana no puedo estudiar»",
      "Hay un plan activo y el asistente está disponible.",
      ["Escribir «mañana no puedo estudiar»."],
      "Se guarda el bloqueo de ese día, se propone cómo queda el plan y se ofrecen Confirmar cambios y Deshacer. El plan no cambia hasta confirmar.",
      requiere="IA")
def cu05_ajustar(c):
    u, _, plan = c.con_plan("ChatAjusta")
    antes = len(plan["actividades"])
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "mañana no puedo estudiar"})
    esperar(estado == 200 and r["intencion"] == "BLOQUEAR_DIA", f"{estado} {r.get('intencion')}")
    excepciones = [b for b in u.api("GET", "/disponibilidad")[1] if not b["recurrente"]]
    esperar(len(excepciones) == 1 and excepciones[0]["esDisponible"] is False, "el bloqueo no quedó guardado")
    esperar(r["replanificacion"] is not None and "DESHACER_EXCEPCION" in _codigos(r), f"{_codigos(r)}")
    esperar(len(u.api("GET", "/planes/activo")[1]["actividades"]) == antes, "el plan cambió sin confirmar")
    # «Deshacer» elimina la excepción
    bloque = next(a for a in r["acciones"] if a["codigo"] == "DESHACER_EXCEPCION")["datos"]["bloqueId"]
    esperar(u.api("DELETE", f"/disponibilidad/{bloque}")[0] == 204, "no se pudo deshacer")


@caso("CU05-N3", "CU-05", NORMAL, "Confirmar la propuesta del chat aplica el plan",
      "El asistente propuso un plan.",
      ["Pedir el plan por el chat.", "Pulsar «Confirmar plan» (usa el tipo que informa el botón)."],
      "Queda un plan ACTIVO. Si se ajusta con un bloqueo y se pulsa «Confirmar cambios», el plan se actualiza.",
      requiere="IA")
def cu05_confirmar(c):
    u, _ = c.con_datos("ChatConfirma")
    _, r, _ = u.api("POST", "/agente/chat", {"mensaje": "armame un plan por aprendizaje"})
    boton = next(a for a in r["acciones"] if a["codigo"] == "CONFIRMAR_PLAN")
    estado, plan, _ = u.api("POST", "/planes/confirmar", {"tipo": boton["datos"]["tipo"]})
    esperar(estado == 201 and plan["tipo"] == "APRENDIZAJE" and plan["estado"] == "ACTIVO", f"{estado}")
    _, r, _ = u.api("POST", "/agente/chat", {"mensaje": "pasado mañana no puedo estudiar"})
    boton = next((a for a in r["acciones"] if a["codigo"] == "CONFIRMAR_CAMBIOS"), None)
    if boton:  # si pasado mañana tenía sesiones, hay cambios para confirmar
        estado, nuevo, _ = u.api("PUT", f"/planes/{boton['datos']['planId']}/actualizar")
        esperar(estado == 200 and nuevo["estado"] == "ACTIVO", f"{estado}")


@caso("CU05-N4", "CU-05", NORMAL, "Consultar datos académicos",
      "Hay una materia con un parcial.",
      ["Preguntar «¿cuándo es mi próximo parcial?»."],
      "El asistente responde con los datos reales del estudiante (la evaluación y su fecha).",
      requiere="IA")
def cu05_consulta(c):
    u, m = c.con_datos("ChatConsulta")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "cuándo es mi próximo parcial?"})
    esperar(estado == 200 and "Parcial de Analisis" in r["respuesta"], f"{r['respuesta']}")


@caso("CU05-A3", "CU-05", ALTERNATIVO, "Corpus de conocimiento vacío: el asistente explica cómo agregar material",
      "El asistente está disponible. El estudiante todavía no agregó ningún material a su corpus (aunque haya subido archivos).",
      ["Subir un apunte de texto sin agregarlo al corpus.", "Pedir «explicame qué es la derivada de una función»."],
      "El asistente responde con el texto fijo «Todavía no agregaste material a tu biblioteca del asistente...», que explica cómo agregarlo desde la sección Material, ofrece la acción «Ir a Material», no cita fuentes y no inventa la explicación. Un material subido pero no agregado no se consulta.",
      requiere="IA")
def cu05_corpus_vacio(c):
    u, m = c.con_datos("ChatCorpusVacio")
    texto = "La derivada de una función mide la tasa de cambio instantánea de esa función en un punto."
    cuerpo, cab = multipart({"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte sin agregar"},
                            ("archivo", "derivadas.txt", texto.encode(), "text/plain"))
    estado, mat, _ = u.api("POST", "/materiales", cuerpo, cabeceras=cab)
    esperar(estado == 201 and mat["indexado"] == "SIN_INDEXAR", f"subir no debe indexar: {estado} {mat}")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar(estado == 200 and r["intencion"] == "CONSULTAR_MATERIAL", f"{estado} {r.get('intencion')}")
    esperar(r["respuesta"].startswith("Todavía no agregaste material a tu biblioteca del asistente"), f"{r['respuesta']}")
    esperar("Material" in r["respuesta"] and "Agregar a la biblioteca" in r["respuesta"], f"no explica cómo agregar: {r['respuesta']}")
    esperar([a["codigo"] for a in r["acciones"]] == ["IR_MATERIAL"], f"acciones: {r['acciones']}")
    esperar(r["fuentes"] == [] and "derivada de una función mide" not in r["respuesta"], f"fuentes: {r['fuentes']}")


@caso("CU05-A4", "CU-05", ALTERNATIVO, "Explicar un tema con el material del corpus (RAG)",
      "El estudiante subió dos apuntes de texto y agregó solo uno a su corpus de conocimiento.",
      ["Subir «Apunte de derivadas» (.txt) y agregarlo al corpus.", "Subir «Apunte de integrales» (.txt) y NO agregarlo.",
       "Pedir «explicame qué es la derivada de una función».", "Hacer la misma pregunta con otro estudiante que no tiene corpus.",
       "Preguntar por un tema que el corpus no trata.", "Preguntar por el tema del apunte que no está en el corpus."],
      "El asistente explica con lo que dice el apunte del corpus y cita «Apunte de derivadas» como fuente. El otro estudiante no recibe nada del apunte (le dice que todavía no tiene corpus). Un tema que el corpus no trata, o que está en un apunte fuera del corpus, se responde con «No encuentro eso en tu material».",
      requiere="RAG")
def cu05_tema_con_material(c):
    u, m = c.con_datos("ChatMaterial")
    texto = "La derivada de una función mide la tasa de cambio instantánea de esa función en un punto."
    cuerpo, cab = multipart({"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de derivadas"},
                            ("archivo", "derivadas.txt", texto.encode(), "text/plain"))
    estado, mat, _ = u.api("POST", "/materiales", cuerpo, cabeceras=cab)
    esperar(estado == 201 and mat["indexado"] == "SIN_INDEXAR", f"subir no debe indexar: {estado} {mat}")
    estado, mat, _ = u.api("POST", f"/materiales/{mat['id']}/indexar")
    esperar(estado == 200 and mat["indexado"] == "EN_CORPUS", f"el apunte no quedó en el corpus: {estado} {mat}")

    texto2 = "La integral definida calcula el área bajo una curva entre dos puntos usando una suma de Riemann."
    cuerpo, cab = multipart({"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de integrales"},
                            ("archivo", "integrales.txt", texto2.encode(), "text/plain"))
    esperar(u.api("POST", "/materiales", cuerpo, cabeceras=cab)[0] == 201, "no se pudo subir el segundo apunte")

    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar(estado == 200 and r["intencion"] == "CONSULTAR_MATERIAL" and r["generadoConIA"], f"{estado} {r}")
    esperar([f["titulo"] for f in r["fuentes"]] == ["Apunte de derivadas"], f"fuentes: {r['fuentes']}")
    esperar("Fuente: Apunte de derivadas" in r["respuesta"], f"{r['respuesta']}")

    ajeno = c.usuario("ChatAjenoMaterial")
    estado, r, _ = ajeno.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar(r["fuentes"] == [] and r["respuesta"].startswith("Todavía no agregaste material"), f"el material de otro estudiante se filtró: {r}")

    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la fotosíntesis de las plantas"})
    esperar(r["fuentes"] == [] and r["respuesta"].startswith("No encuentro eso en tu material"), f"{r}")

    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame cómo se calcula el área bajo una curva con la integral definida de Riemann"})
    esperar(r["fuentes"] == [] and r["respuesta"].startswith("No encuentro eso en tu material"), f"se usó un material fuera del corpus: {r}")


@caso("CU05-A5", "CU-05", ALTERNATIVO, "Quitar un material del corpus: el asistente deja de usarlo",
      "El estudiante tiene un apunte en el corpus y el asistente lo cita.",
      ["Preguntar por el tema del apunte y ver que lo cita.", "Quitar el apunte del corpus.", "Repetir la pregunta."],
      "Antes de quitarlo el asistente cita el apunte; después responde que todavía no hay material en el corpus (era el único) y no lo cita. El archivo sigue guardado.",
      requiere="RAG")
def cu05_quitar_del_corpus(c):
    u, m = c.con_datos("ChatQuita")
    texto = "La derivada de una función mide la tasa de cambio instantánea de esa función en un punto."
    cuerpo, cab = multipart({"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de derivadas", "agregarAlCorpus": "true"},
                            ("archivo", "derivadas.txt", texto.encode(), "text/plain"))
    estado, mat, _ = u.api("POST", "/materiales", cuerpo, cabeceras=cab)
    esperar(estado == 201 and mat["indexado"] == "EN_CORPUS", f"{estado} {mat}")
    _, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar([f["titulo"] for f in r["fuentes"]] == ["Apunte de derivadas"], f"antes de quitarlo: {r}")
    estado, q, _ = u.api("DELETE", f"/materiales/{mat['id']}/indexar")
    esperar(estado == 200 and q["indexado"] == "SIN_INDEXAR", f"{estado} {q}")
    _, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar(r["fuentes"] == [] and r["respuesta"].startswith("Todavía no agregaste material"), f"después de quitarlo: {r}")
    esperar(len(u.api("GET", "/materiales")[1]) == 1, "el material se borró al quitarlo del corpus")


@caso("CU05-A2", "CU-05", ALTERNATIVO, "Pedidos ajenos a la planificación (receta, código, salud)",
      "El asistente está disponible.",
      ["Pedir la receta de la pasta frola.", "Pedir un código en Python.", "Pedir un consejo médico."],
      "El asistente responde que no puede responder a esa consulta, con el texto fijo del sistema; no modifica nada.",
      requiere="IA")
def cu05_ajenos(c):
    u, _, plan = c.con_plan("ChatAjeno")
    for texto in ("decime cuál es la receta de la pasta frola", "escribime un código en python que ordene una lista",
                  "tengo dolor de cabeza, qué remedio me tomo"):
        estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": texto})
        esperar(estado == 200 and r["intencion"] == "FUERA_DE_ALCANCE", f"'{texto}' -> {r['intencion']}")
        esperar(r["respuesta"].startswith("No puedo responder a esa consulta"), f"{r['respuesta']}")
        esperar(r["propuestaPlan"] is None and r["replanificacion"] is None, "no debe proponer nada")
    esperar(len(u.api("GET", "/planes/activo")[1]["actividades"]) == len(plan["actividades"]), "el plan cambió")


@caso("CU05-A1", "CU-05", ALTERNATIVO, "Consulta fuera de alcance",
      "El asistente está disponible.",
      ["Pedir «resolveme este ejercicio de física».", "Pedir «haceme la tarea de álgebra»."],
      "El asistente aclara que su función se limita a organizar, planificar y hacer seguimiento del estudio y que no actúa como tutor; no modifica nada y queda disponible para seguir planificando.",
      requiere="IA")
def cu05_fuera_de_alcance(c):
    u, _, plan = c.con_plan("ChatAlcance")
    for texto in ("resolveme este ejercicio de física", "haceme la tarea de álgebra"):
        estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": texto})
        esperar(estado == 200 and r["intencion"] == "FUERA_DE_ALCANCE", f"'{texto}' -> {r['intencion']}")
        esperar("no actúo como tutor" in r["respuesta"] and "planificación" in r["respuesta"], f"{r['respuesta']}")
        esperar(r["propuestaPlan"] is None and r["replanificacion"] is None, "no debe proponer nada")
    esperar(len(u.api("GET", "/planes/activo")[1]["actividades"]) == len(plan["actividades"]), "el plan cambió")
    _, r, _ = u.api("POST", "/agente/chat", {"mensaje": "armame un plan de estudio"})
    esperar(r["intencion"] == "GENERAR_PLAN", "después de rechazar, tiene que seguir ayudando a planificar")


@caso("CU05-N5", "CU-05", NORMAL, "La conversación queda en el historial",
      "El asistente está disponible.",
      ["Mantener una conversación de dos mensajes.", "Consultar el historial.", "Empezar una conversación nueva."],
      "El historial guarda los mensajes del estudiante y del asistente, en orden; «Nueva conversación» lo borra.",
      requiere="IA")
def cu05_historial(c):
    u, _ = c.con_datos("ChatHist")
    u.api("POST", "/agente/chat", {"mensaje": "hola"})
    u.api("POST", "/agente/chat", {"mensaje": "armame un plan de estudio"})
    estado, h, _ = u.api("GET", "/agente/historial")
    esperar(estado == 200 and [m["rol"] for m in h] == ["USUARIO", "AGENTE", "USUARIO", "AGENTE"], f"{[m['rol'] for m in h]}")
    esperar(h[2]["contenido"] == "armame un plan de estudio" and h[3]["tipo"] == "PLAN_SUGERIDO", "contenido o tipo incorrecto")
    esperar(u.api("DELETE", "/agente/historial")[0] == 204 and u.api("GET", "/agente/historial")[1] == [], "no se borró")


@caso("CU05-E1", "CU-05", EXCEPCION, "Falla el asistente de IA: se ofrece el planificador automático",
      "El asistente de IA no está disponible (Kimi sin API key).",
      ["Escribir «armame un plan» en el chat."],
      "Se informa el inconveniente y se ofrece el planificador automático (CU-03). No se modifica ningún plan, el detalle técnico no llega al estudiante y la conversación queda guardada.",
      requiere="SIN_IA")
def cu05_sin_ia(c):
    u, _ = c.con_datos("ChatSinIA")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "armame un plan de estudio"})
    esperar(estado == 200 and r["generadoConIA"] is False and r["intencion"] == "NO_DISPONIBLE", f"{estado} {r}")
    esperar("planificador automático" in r["respuesta"] and _codigos(r) == ["IR_PLAN"], f"{r['respuesta']} {_codigos(r)}")
    esperar("API key" not in r["respuesta"] and "SAAP_KIMI" not in r["respuesta"], "se filtró un detalle técnico")
    esperar(u.api("GET", "/planes/activo")[0] == 404, "se creó un plan")
    esperar(len(u.api("GET", "/agente/historial")[1]) == 2, "la conversación no quedó guardada")


@caso("CU05-E2", "CU-05", EXCEPCION, "Mensajes inválidos",
      "—", ["Enviar un mensaje vacío.", "Enviar un mensaje de más de 1000 caracteres."],
      "Se rechazan con DATOS_INVALIDOS (400).")
def cu05_mensaje_invalido(c):
    u = c.usuario("ChatInvalido")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "   "})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"vacío: {estado}")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "x" * 1001})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"largo: {estado}")


@caso("CU05-S1", "CU-05", SEGURIDAD, "El historial del chat es privado",
      "Un estudiante conversó con el asistente.",
      ["Otro estudiante consulta su historial."],
      "Cada estudiante ve solo su conversación.")
def cu05_historial_privado(c):
    a = c.usuario("ChatA")
    b = c.usuario("ChatB")
    a.api("POST", "/agente/chat", {"mensaje": "hola"})
    esperar(len(a.api("GET", "/agente/historial")[1]) == 2, "A no ve su historial")
    esperar(b.api("GET", "/agente/historial")[1] == [], "B ve la conversación de A")


# ======================= CU-06 =======================

@caso("CU06-N1", "CU-06", NORMAL, "Sesiones vencidas sin marcar generan una alerta",
      "Plan activo con 3 sesiones que ya pasaron sin marcarse como cumplidas (desvío simulado).",
      ["El agente de seguimiento evalúa el plan."],
      "Se genera una alerta con la explicación del desvío y una acción sugerida; viene sin leer y asociada al plan.")
def cu06_vencidas(c):
    u, _, plan = c.con_plan("AlertaVenc")
    _vencer_sesiones(u, plan)
    estado, nuevas, _ = u.api("POST", "/alertas/evaluar")
    esperar(estado == 200 and len(nuevas) == 1, f"{estado} {nuevas}")
    a = nuevas[0]
    esperar("3 sesiones" in a["mensaje"] and a["sugerencia"] and a["leida"] is False and a["planId"] == plan["id"], f"{a}")


@caso("CU06-N2", "CU-06", NORMAL, "Evaluación próxima con poco avance genera una alerta",
      "Un parcial en 4 días, unidades en 0% y sin estudio reciente.",
      ["El agente de seguimiento evalúa el plan."],
      "Se genera una alerta que nombra la evaluación, los días que faltan y el avance.")
def cu06_evaluacion(c):
    u = c.usuario("AlertaEval")
    c.materia(u, "Fisica", dias_al_parcial=4, peso=9)
    c.disponibilidad(u)
    u.api("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"})
    estado, nuevas, _ = u.api("POST", "/alertas/evaluar")
    esperar(len(nuevas) == 1 and "Parcial de Fisica" in nuevas[0]["mensaje"] and "4 días" in nuevas[0]["mensaje"], f"{nuevas}")


@caso("CU06-N3", "CU-06", NORMAL, "Bajo cumplimiento de las últimas dos semanas",
      "Plan con 6 actividades vencidas de las últimas dos semanas: 1 cumplida y 5 no cumplidas.",
      ["El agente de seguimiento evalúa el plan."],
      "Se genera una alerta por bajo cumplimiento con el porcentaje.")
def cu06_cumplimiento(c):
    u, _, plan = c.con_plan("AlertaBajo")
    sql(f"""with a as (select id, row_number() over (order by fecha_inicio) n from actividad_planificada where plan_id = {plan['id']} limit 6)
            update actividad_planificada set fecha_inicio = fecha_inicio - interval '8 days', fecha_fin = fecha_fin - interval '8 days',
                   estado = case when (select n from a where a.id = actividad_planificada.id) = 1 then 'CUMPLIDA' else 'NO_CUMPLIDA' end
            where id in (select id from a)""")
    estado, nuevas, _ = u.api("POST", "/alertas/evaluar")
    esperar(len(nuevas) == 1 and "17%" in nuevas[0]["mensaje"], f"{nuevas}")


@caso("CU06-N4", "CU-06", NORMAL, "El estudiante ve sus alertas y las marca como leídas",
      "Hay una alerta generada.",
      ["Consultar las alertas.", "Marcar una como leída."],
      "Se listan las alertas (las más nuevas primero) y la marcada queda leída.")
def cu06_ver_y_leer(c):
    u, _, plan = c.con_plan("AlertaLee")
    _vencer_sesiones(u, plan)
    u.api("POST", "/alertas/evaluar")
    estado, lista, _ = u.api("GET", "/alertas")
    esperar(estado == 200 and len(lista) == 1 and lista[0]["leida"] is False, f"{lista}")
    estado, a, _ = u.api("PUT", f"/alertas/{lista[0]['id']}/leida")
    esperar(estado == 200 and a["leida"] is True, f"{estado} {a}")
    esperar(u.api("GET", "/alertas")[1][0]["leida"] is True, "no quedó leída")


@caso("CU06-N5", "CU-06", NORMAL, "Replanificar desde la alerta (deriva a CU-04)",
      "Hay una alerta por sesiones vencidas.",
      ["Pulsar «Replanificar» en la alerta (pide recalcular el plan).", "Confirmar los cambios."],
      "Se propone un cronograma nuevo; al confirmar, las sesiones vencidas sin marcar quedan registradas como no cumplidas y no queda ninguna actividad vencida pendiente.")
def cu06_derivar(c):
    from datetime import datetime, timedelta, timezone
    u, _, plan = c.con_plan("AlertaReplan")
    _vencer_sesiones(u, plan)
    u.api("POST", "/alertas/evaluar")
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200 and len(r["actividades"]) > 0, f"{estado} {r}")
    estado, nuevo, _ = u.api("PUT", f"/planes/{plan['id']}/actualizar")
    esperar(estado == 200, f"{estado}")
    ahora = (datetime.now(timezone.utc) - timedelta(hours=3)).replace(tzinfo=None)
    vencidas_pendientes = [a for a in nuevo["actividades"] if a["estado"] == "PENDIENTE" and datetime.strptime(a["fechaFin"][:19], "%Y-%m-%dT%H:%M:%S") <= ahora]
    esperar(vencidas_pendientes == [], f"quedaron {len(vencidas_pendientes)} actividades vencidas pendientes")
    esperar(sum(1 for a in nuevo["actividades"] if a["estado"] == "NO_CUMPLIDA") == 3, "las 3 sesiones vencidas deberían quedar NO_CUMPLIDA")


@caso("CU06-A1", "CU-06", ALTERNATIVO, "Sin desvíos relevantes no se genera alerta",
      "Plan activo sin sesiones vencidas y con avance normal.",
      ["El agente de seguimiento evalúa el plan."],
      "No se genera ninguna alerta.")
def cu06_sin_desvios(c):
    u, _, _ = c.con_plan("AlertaNada")
    estado, nuevas, _ = u.api("POST", "/alertas/evaluar")
    esperar(estado == 200 and nuevas == [] and u.api("GET", "/alertas")[1] == [], f"{nuevas}")
    esperar(c.usuario("SinPlan").api("POST", "/alertas/evaluar")[1] == [], "sin plan activo tampoco debe alertar")


@caso("CU06-A2", "CU-06", ALTERNATIVO, "La misma alerta no se repite",
      "Ya se generó la alerta de un desvío.",
      ["Volver a evaluar mientras el desvío sigue igual."],
      "No se genera una alerta duplicada (hay un tiempo de espera por tipo de desvío).")
def cu06_no_repite(c):
    u, _, plan = c.con_plan("AlertaRepite")
    _vencer_sesiones(u, plan)
    esperar(len(u.api("POST", "/alertas/evaluar")[1]) == 1, "la primera evaluación debía alertar")
    esperar(u.api("POST", "/alertas/evaluar")[1] == [], "se repitió la alerta")
    esperar(len(u.api("GET", "/alertas")[1]) == 1, "quedaron alertas duplicadas")


@caso("CU06-N6", "CU-06", NORMAL, "La alerta se redacta con IA",
      "Hay un desvío y el asistente de IA está disponible.",
      ["El agente de seguimiento evalúa el plan."],
      "La alerta queda marcada como generada con IA (generada_con_ia = true).",
      requiere="IA")
def cu06_con_ia(c):
    u, _, plan = c.con_plan("AlertaIA")
    _vencer_sesiones(u, plan)
    nuevas = u.api("POST", "/alertas/evaluar")[1]
    esperar(len(nuevas) == 1 and nuevas[0]["generadaConIa"] is True, f"{nuevas}")


@caso("CU06-E1", "CU-06", EXCEPCION, "Falla la IA: alerta básica basada en reglas",
      "Hay un desvío y el asistente de IA no está disponible (Kimi sin API key).",
      ["El agente de seguimiento evalúa el plan."],
      "Se genera igual una alerta con el texto de las reglas (generada_con_ia = false); se reintenta la explicación más tarde.",
      requiere="SIN_IA")
def cu06_sin_ia(c):
    u, _, plan = c.con_plan("AlertaSinIA")
    _vencer_sesiones(u, plan)
    nuevas = u.api("POST", "/alertas/evaluar")[1]
    esperar(len(nuevas) == 1 and nuevas[0]["generadaConIa"] is False, f"{nuevas}")
    esperar("3 sesiones" in nuevas[0]["mensaje"] and "replanific" in nuevas[0]["sugerencia"], f"{nuevas[0]}")


@caso("CU06-N7", "CU-06", NORMAL, "El scheduler genera la alerta sin que nadie la pida",
      "Backend con el proceso programado corriendo cada 10 segundos y un desvío en el plan.",
      ["Provocar el desvío y esperar sin hacer ninguna consulta."],
      "Aparece la alerta sola (el scheduler real, no la evaluación bajo demanda) y no se repite en los ciclos siguientes.",
      requiere="CRON_RAPIDO")
def cu06_scheduler(c):
    u, _, plan = c.con_plan("AlertaCron")
    esperar(u.api("GET", "/alertas")[1] == [], "no debería haber alertas antes del desvío")
    _vencer_sesiones(u, plan)
    for _ in range(8):
        time.sleep(5)
        alertas = u.api("GET", "/alertas")[1]
        if alertas:
            break
    esperar(len(alertas) == 1, "el scheduler no generó la alerta en 40 segundos")
    time.sleep(22)
    esperar(len(u.api("GET", "/alertas")[1]) == 1, "el scheduler repitió la alerta")


@caso("CU06-N8", "CU-06", NORMAL, "La replanificación automática deja leído el aviso de sesiones vencidas",
      "Plan creado hace 6 días con 3 sesiones vencidas sin marcar y su alerta «sesiones vencidas» sin leer.",
      ["Evaluar el seguimiento.", "Verificar el desvío del plan (replanificación automática)."],
      "La replanificación se aplica y el aviso de sesiones vencidas queda leído; las alertas de otros tipos no se tocan y aparece la alerta de la replanificación sin leer.")
def cu06_replanificacion_resuelve_aviso(c):
    u, _, plan = c.con_plan("AlertaResuelta")
    sql(f"update plan_estudio set fecha_creacion = fecha_creacion - interval '6 days' where id = {plan['id']}")
    _vencer_sesiones(u, plan, dias=4)
    u.api("POST", "/alertas/evaluar")
    antes = u.api("GET", "/alertas")[1]
    vencidas = [a for a in antes if "ya pasaron sin marcarse" in a["mensaje"]]
    esperar(len(vencidas) >= 1 and all(a["leida"] is False for a in vencidas), f"{antes}")
    estado, r, _ = u.api("POST", "/planes/verificar-desvio")
    esperar(estado == 200 and r["replanificado"] is True, f"{estado} {r}")
    despues = u.api("GET", "/alertas")[1]
    esperar(all(a["leida"] is True for a in despues if "ya pasaron sin marcarse" in a["mensaje"]), f"{despues}")
    esperar(any(a["leida"] is False and "se replanificó automáticamente" in a["mensaje"] for a in despues), f"{despues}")
    otras_antes = sorted(a["id"] for a in antes if "ya pasaron sin marcarse" not in a["mensaje"] and a["leida"] is False)
    otras_despues = sorted(a["id"] for a in despues if a["id"] in otras_antes and a["leida"] is False)
    esperar(otras_antes == otras_despues, f"{otras_antes} {otras_despues}")


@caso("CU06-S1", "CU-06", SEGURIDAD, "Las alertas son privadas",
      "Un estudiante tiene una alerta.",
      ["Otro estudiante consulta sus alertas y trata de marcarla como leída."],
      "No ve alertas ajenas y marcarla responde ALERTA_NO_ENCONTRADA (404).")
def cu06_privadas(c):
    a, _, plan = c.con_plan("AlertaDueno")
    _vencer_sesiones(a, plan)
    alerta = a.api("POST", "/alertas/evaluar")[1][0]
    b = c.usuario("AlertaIntruso")
    esperar(b.api("GET", "/alertas")[1] == [], "B ve alertas de A")
    estado, r, _ = b.api("PUT", f"/alertas/{alerta['id']}/leida")
    esperar(estado == 404 and codigo(r) == "ALERTA_NO_ENCONTRADA", f"{estado} {r}")
