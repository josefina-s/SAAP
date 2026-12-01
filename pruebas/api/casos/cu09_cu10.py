"""Casos de CU-09 (dashboard) y CU-10 (resumen académico del agente), más los casos transversales."""

from cliente import codigo, dia, esperar, hoy_buenos_aires, llamar, sql
from registro import ALTERNATIVO, EXCEPCION, NORMAL, SEGURIDAD, caso


def _con_estudio(c, nombre="Dash"):
    """Estudiante con dos materias y sesiones manuales conocidas: 60 + 30 en una, 45 en la otra."""
    u = c.usuario(nombre)
    a = c.materia(u, "Analisis")
    b = c.materia(u, "Fisica", unidades=("Cinematica", "Dinamica", "Energia"))
    c.disponibilidad(u)
    for materia, minutos, valoracion in ((a, 60, 4), (a, 30, 5), (b, 45, 3)):
        estado, r, _ = u.api("POST", "/sesiones/manual", {"materiaId": materia["id"], "duracionMinutos": minutos, "valoracion": valoracion})
        esperar(estado == 201, f"no se pudo cargar la sesión de prueba: {estado} {r}")
    return u, a, b


# ======================= CU-09 =======================

@caso("CU09-N1", "CU-09", NORMAL, "El dashboard muestra las cifras reales del estudiante",
      "El estudiante tiene 3 sesiones: 60 y 30 minutos en una materia y 45 en otra.",
      ["Entrar al Dashboard."],
      "Las horas totales (135 min), las sesiones (3), la valoración promedio (4) y las horas por materia coinciden con lo registrado.")
def cu09_cifras(c):
    u, a, b = _con_estudio(c)
    estado, d, _ = u.api("GET", "/dashboard")
    esperar(estado == 200, f"{estado}")
    h = d["horas"]
    esperar(h["minutosTotales"] == 135 and h["sesiones"] == 3, f"{h['minutosTotales']} min, {h['sesiones']} sesiones")
    esperar(float(h["valoracionPromedio"]) == 4.0, f"valoración {h['valoracionPromedio']}")
    por_materia = {m["materiaId"]: m["minutos"] for m in h["porMateria"]}
    esperar(por_materia == {a["id"]: 90, b["id"]: 45}, f"{por_materia}")
    esperar(sum(p["minutos"] for p in h["porDia"]) == 135, "la serie por día no suma el total")


@caso("CU09-N2", "CU-09", NORMAL, "Filtrar por materia y por período",
      "El estudiante tiene sesiones de hoy en dos materias.",
      ["Filtrar por una materia.", "Filtrar por un período que no incluye hoy.", "Filtrar por un período que sí lo incluye."],
      "El dashboard se actualiza con cada filtro: una materia muestra solo sus horas y un período sin sesiones muestra cero.")
def cu09_filtros(c):
    u, a, b = _con_estudio(c)
    d = u.api("GET", f"/dashboard?materiaId={a['id']}")[1]
    esperar(d["horas"]["minutosTotales"] == 90 and d["materiaId"] == a["id"], f"{d['horas']['minutosTotales']}")
    d = u.api("GET", f"/dashboard?desde={dia(-20)}&hasta={dia(-10)}")[1]
    esperar(d["horas"]["minutosTotales"] == 0 and d["horas"]["sesiones"] == 0, "un período pasado debería estar vacío")
    d = u.api("GET", f"/dashboard?desde={dia(-2)}&hasta={dia(0)}")[1]
    esperar(d["horas"]["minutosTotales"] == 135, f"{d['horas']['minutosTotales']}")


@caso("CU09-N3", "CU-09", NORMAL, "Cumplimiento del plan, progreso y notas",
      "Plan con 4 actividades vencidas (3 cumplidas, 1 no cumplida), unidades con avance y una evaluación con nota.",
      ["Entrar al Dashboard."],
      "El cumplimiento es 75 %, el progreso por materia es el promedio de sus unidades y las notas incluyen la evaluación calificada.")
def cu09_cumplimiento(c):
    u, m, plan = c.con_plan("DashPlan")
    sql(f"""with a as (select id, row_number() over (order by fecha_inicio) n from actividad_planificada where plan_id = {plan['id']} limit 4)
            update actividad_planificada set fecha_inicio = fecha_inicio - interval '6 days', fecha_fin = fecha_fin - interval '6 days',
                   estado = case when (select n from a where a.id = actividad_planificada.id) = 1 then 'NO_CUMPLIDA' else 'CUMPLIDA' end
            where id in (select id from a)""")
    u.api("PUT", f"/materias/{m['id']}/unidades/{m['unidades'][0]['id']}/progreso", {"progreso": 100})
    u.api("PUT", f"/materias/{m['id']}/unidades/{m['unidades'][1]['id']}/progreso", {"progreso": 50})
    u.api("PUT", f"/materias/{m['id']}/evaluaciones/{m['evaluaciones'][0]['id']}/nota", {"nota": 8})
    # la evaluación está a 20 días: el período tiene que llegar hasta ahí para incluir su nota
    d = u.api("GET", f"/dashboard?desde={dia(-10)}&hasta={dia(25)}")[1]
    cu = d["cumplimiento"]
    esperar(cu["cumplidas"] == 3 and cu["noCumplidas"] == 1 and cu["porcentaje"] == 75, f"{cu}")
    esperar(d["progreso"][0]["progresoPromedio"] == 75, f"progreso {d['progreso']}")
    esperar(d["notas"]["evaluacionesConNota"] == 1 and float(d["notas"]["promedioEvaluaciones"]) == 8.0, f"{d['notas']}")


@caso("CU09-E1", "CU-09", EXCEPCION, "Datos insuficientes: no hay gráficos vacíos ni erróneos",
      "Estudiante nuevo, sin sesiones, plan ni notas.",
      ["Entrar al Dashboard."],
      "Las cifras vienen en cero y sin series, y la pantalla muestra un aviso en lugar de gráficos vacíos (el aviso se verifica en el ensayo de navegador).")
def cu09_sin_datos(c):
    u = c.usuario("DashVacio")
    estado, d, _ = u.api("GET", "/dashboard")
    esperar(estado == 200 and d["horas"]["minutosTotales"] == 0 and d["horas"]["sesiones"] == 0, f"{estado}")
    esperar(d["cumplimiento"]["porcentaje"] is None and d["notas"]["evaluacionesConNota"] == 0 and d["progreso"] == [], "debería venir vacío")


@caso("CU09-E2", "CU-09", EXCEPCION, "Período inválido",
      "—", ["Pedir un período donde la fecha de inicio es posterior a la de fin.", "Pedir una fecha mal escrita."],
      "Se rechaza con PERIODO_INVALIDO / DATOS_INVALIDOS (400).")
def cu09_periodo(c):
    u = c.usuario("DashPeriodo")
    estado, r, _ = u.api("GET", f"/dashboard?desde={dia(0)}&hasta={dia(-5)}")
    esperar(estado == 400 and codigo(r) == "PERIODO_INVALIDO", f"{estado} {r}")
    estado, r, _ = u.api("GET", "/dashboard?desde=hoy")
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"{estado} {r}")


@caso("CU09-S1", "CU-09", SEGURIDAD, "El dashboard muestra solo los datos propios",
      "Un estudiante tiene sesiones.",
      ["Otro estudiante consulta su dashboard e intenta filtrar por una materia ajena."],
      "No ve horas ni materias ajenas.")
def cu09_privado(c):
    a, ma, _ = _con_estudio(c, "DashDueno")
    b = c.usuario("DashIntruso")
    d = b.api("GET", "/dashboard")[1]
    esperar(d["horas"]["minutosTotales"] == 0, "B ve las horas de A")
    estado, r, _ = b.api("GET", f"/dashboard?materiaId={ma['id']}")
    esperar(estado == 404 or r["horas"]["minutosTotales"] == 0, f"B accedió a la materia de A ({estado})")


# ======================= CU-10 =======================

@caso("CU10-N1", "CU-10", NORMAL, "Resumen académico con el asistente",
      "El estudiante tiene sesiones registradas y el asistente está disponible.",
      ["Pedir un resumen de su evolución."],
      "Se devuelve un texto en lenguaje natural basado en sus datos (horas, cumplimiento, progreso) junto con las métricas del dashboard.",
      requiere="IA")
def cu10_resumen(c):
    u, _, _ = _con_estudio(c, "Resumen")
    estado, r, _ = u.api("GET", "/agente/resumen")
    esperar(estado == 200 and r["resumen"] and r["generadoConIA"] is True and not r["datosInsuficientes"], f"{estado} {r}")
    esperar(r["dashboard"]["horas"]["minutosTotales"] == 135, "el resumen no trae las métricas")


@caso("CU10-N2", "CU-10", NORMAL, "El resumen queda en el historial y admite un período",
      "El estudiante tiene sesiones y el asistente está disponible.",
      ["Pedir un resumen de un período propio.", "Consultar el historial."],
      "Las métricas que acompañan al resumen son del período pedido y el resumen queda guardado como mensaje de tipo RESUMEN.",
      requiere="IA")
def cu10_periodo(c):
    u, _, _ = _con_estudio(c, "ResumenPer")
    desde, hasta = dia(-6), dia(0)
    r = u.api("GET", f"/agente/resumen?desde={desde}&hasta={hasta}")[1]
    esperar(r["dashboard"]["desde"] == desde and r["dashboard"]["hasta"] == hasta, f"{r['dashboard']['desde']}")
    historial = u.api("GET", "/agente/historial")[1]
    esperar(historial and historial[-1]["tipo"] == "RESUMEN", f"{[m['tipo'] for m in historial]}")


@caso("CU10-E1", "CU-10", EXCEPCION, "Datos insuficientes: el asistente no inventa un resumen",
      "Estudiante nuevo, sin sesiones, plan ni notas.",
      ["Pedir un resumen."],
      "Se informa que falta actividad suficiente (y qué hacer) sin llamar a la IA.")
def cu10_insuficiente(c):
    u = c.usuario("ResumenVacio")
    estado, r, _ = u.api("GET", "/agente/resumen")
    esperar(estado == 200 and r["datosInsuficientes"] is True and r["resumen"] is None, f"{estado} {r}")
    esperar("actividad suficiente" in r["mensaje"], f"{r['mensaje']}")


@caso("CU10-E2", "CU-10", EXCEPCION, "Falla la IA: se ofrece el dashboard",
      "El estudiante tiene sesiones y el asistente de IA no está disponible (Kimi sin API key).",
      ["Pedir un resumen."],
      "Se informa que no se pudo generar el resumen y se ofrecen las métricas del dashboard (CU-09).",
      requiere="SIN_IA")
def cu10_sin_ia(c):
    u, _, _ = _con_estudio(c, "ResumenSinIA")
    estado, r, _ = u.api("GET", "/agente/resumen")
    esperar(estado == 200 and r["resumen"] is None and r["generadoConIA"] is False and not r["datosInsuficientes"], f"{estado} {r}")
    esperar("No pude generar el resumen" in r["mensaje"] and r["dashboard"]["horas"]["minutosTotales"] == 135, f"{r}")


# ======================= Transversales =======================

@caso("TRANS-1", "Transversal", NORMAL, "Formato uniforme de errores",
      "—", ["Provocar errores de distinto tipo (validación, no encontrado, conflicto, sin sesión)."],
      "Los errores de la API tienen la forma {codigo, mensaje, detalles}, con códigos estables.")
def trans_errores(c):
    u = c.usuario("Errores")
    for estado_esperado, (metodo, ruta, cuerpo) in [
        (400, ("POST", "/materias", {"nombre": "", "dificultad": 3})),
        (404, ("GET", "/materias/999999", None)),
        (404, ("PUT", "/alertas/999999/leida", None)),
        (404, ("GET", "/materiales/inexistente/archivo", None)),
    ]:
        estado, r, _ = u.api(metodo, ruta, cuerpo)
        esperar(estado == estado_esperado, f"{metodo} {ruta} respondió {estado}")
        esperar(isinstance(r, dict) and {"codigo", "mensaje", "detalles"} <= set(r), f"formato incorrecto en {ruta}: {r}")


@caso("TRANS-2", "Transversal", NORMAL, "Fechas en UTC en la base y en hora de Buenos Aires en la interfaz",
      "Una sesión manual registrada con una hora local conocida.",
      ["Registrar una sesión a las 15:00 (Buenos Aires).", "Compararla en la API y en la base de datos."],
      "La API devuelve 15:00 y la base de datos guarda 18:00 (UTC).")
def trans_zona(c):
    u, m = c.con_datos("Zona")
    ayer = dia(-1)
    _, s, _ = u.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 30, "valoracion": 4, "fechaInicio": f"{ayer}T15:00:00"})
    esperar(s["fechaInicio"].startswith(f"{ayer}T15:00"), f"la API devolvió {s['fechaInicio']}")
    guardada = sql(f"select to_char(fecha_inicio, 'YYYY-MM-DD HH24:MI') from sesion_estudio where id = {s['id']}")
    esperar(guardada == f"{ayer} 18:00", f"la base guardó {guardada}")


@caso("TRANS-3", "Transversal", NORMAL, "Las pruebas con el asistente nunca dependen de la API real de Kimi",
      "—", ["Consultar el estado del asistente."],
      "El estado informa el proveedor, si está disponible y el último error, para diagnosticar sin exponer detalles al estudiante.")
def trans_estado(c):
    u = c.usuario("Estado")
    estado, e, _ = u.api("GET", "/agente/estado")
    esperar(estado == 200 and e["proveedor"] in ("kimi", "simulado") and isinstance(e["disponible"], bool), f"{e}")


@caso("TRANS-4", "Transversal", EXCEPCION, "Un cuerpo JSON ilegible se informa con un error claro",
      "—", ["Enviar un cuerpo que no es JSON.", "Enviar una fecha mal escrita y un texto donde va un número."],
      "Se responde DATOS_INVALIDOS (400) con el formato {codigo, mensaje, detalles}, no un 403 vacío.")
def trans_json_ilegible(c):
    u = c.usuario("JsonMalo")
    m = c.materia(u)
    casos = [
        ("POST", "/materias", b"esto no es json"),
        ("POST", "/disponibilidad/excepciones", b'{"fecha": "manana", "horaInicio": "10:00", "horaFin": "12:00"}'),
        ("PUT", f"/materias/{m['id']}/unidades/{m['unidades'][0]['id']}/progreso", b'{"progreso": "mucho"}'),
        ("POST", "/sesiones/manual", b'{"materiaId": "uno", "duracionMinutos": 30, "valoracion": 4}'),
    ]
    for metodo, ruta, cuerpo in casos:
        estado, r, _ = llamar(metodo, ruta, cuerpo, u.token, {"Content-Type": "application/json"})
        esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS" and {"codigo", "mensaje", "detalles"} <= set(r), f"{metodo} {ruta} -> {estado} {r}")
