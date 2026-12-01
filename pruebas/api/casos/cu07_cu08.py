"""Casos de CU-07 (sesiones de estudio) y CU-08 (material de estudio)."""

from cliente import carpeta_uploads, codigo, dia, docx_con_texto, esperar, llamar, multipart, pdf_con_texto, pdf_de_paginas, sql
from registro import ALTERNATIVO, EXCEPCION, NORMAL, SEGURIDAD, caso


def _atrasar(sesion_id, minutos):
    """Simula que la sesión empezó hace `minutos` minutos (para no esperar de verdad)."""
    sql(f"update sesion_estudio set fecha_inicio = fecha_inicio - interval '{minutos} minutes' where id = {sesion_id}")


# ======================= CU-07 =======================

@caso("CU07-N1", "CU-07", NORMAL, "Sesión en modo estudio: iniciar, finalizar y valorar",
      "Hay una materia cargada.",
      ["Elegir modo estudio y definir un objetivo.", "Iniciar la sesión y estudiar 40 minutos.", "Finalizar.",
       "Valorar la sesión (1 a 5) y marcar si cumplió el objetivo."],
      "La sesión pasa por EN_CURSO y FINALIZADA, registra unos 40 minutos y queda en el historial con su materia, valoración y objetivo cumplido.")
def cu07_estudio(c):
    u, m = c.con_datos("Estudia")
    estado, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"], "objetivo": "Repasar límites"})
    esperar(estado == 201 and s["estado"] == "EN_CURSO" and s["modo"] == "ESTUDIO", f"{estado} {s}")
    _atrasar(s["id"], 40)
    estado, f, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})
    esperar(estado == 200 and f["estado"] == "FINALIZADA" and 39 <= f["duracionMinutos"] <= 41, f"{estado} {f}")
    estado, v, _ = u.api("PUT", f"/sesiones/{s['id']}/valorar", {"valoracion": 4, "objetivoCumplido": True})
    esperar(estado == 200 and v["valoracion"] == 4 and v["objetivoCumplido"] is True, f"{estado} {v}")
    historial = u.api("GET", "/sesiones")[1]
    esperar(len(historial) == 1 and historial[0]["materiaNombre"] == "Analisis" and historial[0]["objetivo"] == "Repasar límites", f"{historial}")


@caso("CU07-N2", "CU-07", NORMAL, "Sesión en modo pomodoro: los descansos no cuentan como estudio",
      "Hay una materia cargada.",
      ["Elegir modo pomodoro (bloques de 25 min con descansos de 5).", "Iniciar y completar 60 minutos.", "Finalizar."],
      "La sesión se registra en modo POMODORO y el tiempo de estudio es menor al total, porque se descuentan los descansos.")
def cu07_pomodoro(c):
    u, m = c.con_datos("Pomodoro")
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "POMODORO", "materiaId": m["id"]})
    _atrasar(s["id"], 60)
    estado, f, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {"pomodoroTrabajoMinutos": 25, "pomodoroDescansoMinutos": 5})
    esperar(estado == 200 and f["modo"] == "POMODORO" and f["estado"] == "FINALIZADA", f"{estado} {f}")
    esperar(0 < f["duracionMinutos"] < 60, f"debería descontar los descansos y fue {f['duracionMinutos']} min de 60")


@caso("CU07-A1", "CU-07", ALTERNATIVO, "Registro manual de estudio externo",
      "Hay una materia cargada.",
      ["Cargar materia, duración y valoración sin usar el cronómetro."],
      "Se guarda una sesión en modo MANUAL, ya finalizada, con la duración y la valoración indicadas.")
def cu07_manual(c):
    u, m = c.con_datos("Manual")
    estado, s, _ = u.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 45, "valoracion": 3, "objetivo": "Guía 2"})
    esperar(estado == 201 and s["modo"] == "MANUAL" and s["estado"] == "FINALIZADA", f"{estado} {s}")
    esperar(s["duracionMinutos"] == 45 and s["valoracion"] == 3, f"{s}")


@caso("CU07-E1", "CU-07", EXCEPCION, "Interrupción antes de finalizar: se registra el tiempo parcial",
      "Hay una sesión en curso.",
      ["Estudiar 20 minutos.", "Interrumpir la sesión."],
      "La sesión queda INTERRUMPIDA con los 20 minutos estudiados.")
def cu07_interrumpida(c):
    u, m = c.con_datos("Interrumpe")
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    _atrasar(s["id"], 20)
    estado, f, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {"interrumpida": True})
    esperar(estado == 200 and f["estado"] == "INTERRUMPIDA" and 19 <= f["duracionMinutos"] <= 21, f"{estado} {f}")


@caso("CU07-N3", "CU-07", NORMAL, "Sesión vinculada al plan: finalizar cumple la actividad, interrumpir no",
      "Hay un plan activo con actividades pendientes.",
      ["Iniciar una sesión desde una actividad del plan y finalizarla.", "Iniciar otra desde otra actividad e interrumpirla."],
      "La actividad finalizada queda CUMPLIDA; la interrumpida sigue PENDIENTE y se puede replanificar (CU-04).")
def cu07_vinculo_plan(c):
    u, _, plan = c.con_plan("VinculoPlan")
    a1, a2 = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[:2]
    estado, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "actividadId": a1["id"]})
    esperar(estado == 201 and s["actividadId"] == a1["id"] and s["materiaId"] == a1["materiaId"], f"{estado} {s}")
    _atrasar(s["id"], 30)
    u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})
    _, s2, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "actividadId": a2["id"]})
    _atrasar(s2["id"], 10)
    u.api("PUT", f"/sesiones/{s2['id']}/finalizar", {"interrumpida": True})
    estados = {a["id"]: a["estado"] for a in u.api("GET", "/planes/activo")[1]["actividades"]}
    esperar(estados[a1["id"]] == "CUMPLIDA", f"la actividad finalizada quedó {estados[a1['id']]}")
    esperar(estados[a2["id"]] == "PENDIENTE", f"la actividad interrumpida quedó {estados[a2['id']]}")


@caso("CU07-E2", "CU-07", EXCEPCION, "Una sola sesión en curso a la vez",
      "Hay una sesión en curso.",
      ["Intentar iniciar otra sesión.", "Consultar la sesión en curso."],
      "Se rechaza con SESION_EN_CURSO (409); la sesión en curso sigue disponible para retomarla.")
def cu07_una_en_curso(c):
    u, m = c.con_datos("EnCurso")
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    estado, r, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    esperar(estado == 409 and codigo(r) == "SESION_EN_CURSO", f"{estado} {r}")
    estado, actual, _ = u.api("GET", "/sesiones/en-curso")
    esperar(estado == 200 and actual["id"] == s["id"], f"{estado} {actual}")


@caso("CU07-A4", "CU-07", ALTERNATIVO, "Registro manual de una actividad del plan",
      "Hay un plan activo con actividades pendientes.",
      ["Registrar estudio externo indicando una actividad pendiente del plan (sin indicar la materia).",
       "Intentar registrar con una actividad ya cumplida, con una materia que no es la de la actividad o sin materia ni actividad."],
      "La sesión MANUAL toma la materia de la actividad y la actividad queda CUMPLIDA. Los pedidos inválidos se rechazan con 400 y una actividad de otro estudiante responde 404.")
def cu07_manual_actividad(c):
    u, _, plan = c.con_plan("ManualPlan")
    a1, a2 = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[:2]
    estado, s, _ = u.api("POST", "/sesiones/manual", {"actividadId": a1["id"], "duracionMinutos": 45, "valoracion": 4})
    esperar(estado == 201 and s["modo"] == "MANUAL" and s["actividadId"] == a1["id"] and s["materiaId"] == a1["materiaId"], f"{estado} {s}")
    estados = {a["id"]: a["estado"] for a in u.api("GET", "/planes/activo")[1]["actividades"]}
    esperar(estados[a1["id"]] == "CUMPLIDA" and estados[a2["id"]] == "PENDIENTE", f"{estados[a1['id']]} / {estados[a2['id']]}")
    estado, r, _ = u.api("POST", "/sesiones/manual", {"actividadId": a1["id"], "duracionMinutos": 45, "valoracion": 4})
    esperar(estado == 400, f"actividad ya cumplida: {estado} {r}")
    estado, r, _ = u.api("POST", "/sesiones/manual", {"actividadId": a2["id"], "materiaId": a2["materiaId"] + 100000, "duracionMinutos": 45, "valoracion": 4})
    esperar(estado == 400, f"materia que no coincide: {estado} {r}")
    estado, r, _ = u.api("POST", "/sesiones/manual", {"duracionMinutos": 45, "valoracion": 4})
    esperar(estado == 400, f"sin materia ni actividad: {estado} {r}")
    intruso = c.usuario("ManualIntruso")
    estado, _, _ = intruso.api("POST", "/sesiones/manual", {"actividadId": a2["id"], "duracionMinutos": 45, "valoracion": 4})
    esperar(estado == 404, f"actividad ajena: {estado}")


@caso("CU07-E3", "CU-07", EXCEPCION, "Datos inválidos al valorar o registrar",
      "Hay una sesión finalizada.",
      ["Valorar con 9.", "Registrar manualmente una sesión de 0 minutos.", "Finalizar dos veces la misma sesión.", "Iniciar sin materia ni actividad."],
      "Se rechazan con DATOS_INVALIDOS o SOLICITUD_INVALIDA / SESION_NO_MODIFICABLE y la sesión no se altera.")
def cu07_invalidos(c):
    u, m = c.con_datos("InvalidoSes")
    _, s, _ = u.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 30, "valoracion": 4})
    estado, r, _ = u.api("PUT", f"/sesiones/{s['id']}/valorar", {"valoracion": 9})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"valoración 9: {estado}")
    estado, r, _ = u.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 0, "valoracion": 4})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"duración 0: {estado}")
    _, e, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    u.api("PUT", f"/sesiones/{e['id']}/finalizar", {})
    estado, r, _ = u.api("PUT", f"/sesiones/{e['id']}/finalizar", {})
    esperar(estado == 409 and codigo(r) == "SESION_NO_MODIFICABLE", f"finalizar dos veces: {estado} {r}")
    estado, r, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO"})
    esperar(estado == 400 and codigo(r) == "SOLICITUD_INVALIDA", f"sin materia: {estado} {r}")
    estado, r, _ = u.api("POST", "/sesiones/iniciar", {"modo": "VOLANDO", "materiaId": m["id"]})
    esperar(estado == 400, f"modo inválido: {estado}")


@caso("CU07-S1", "CU-07", SEGURIDAD, "Un estudiante no ve ni modifica las sesiones de otro",
      "Un estudiante registró una sesión.",
      ["Otro estudiante intenta valorarla y registrar estudio sobre la materia ajena."],
      "Responde 404 en ambos casos y su historial está vacío.")
def cu07_aislamiento(c):
    a, m = c.con_datos("SesDueno")
    _, s, _ = a.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 30, "valoracion": 4})
    b = c.usuario("SesIntruso")
    estado, _, _ = b.api("PUT", f"/sesiones/{s['id']}/valorar", {"valoracion": 1})
    esperar(estado == 404, f"valorar sesión ajena: {estado}")
    estado, _, _ = b.api("POST", "/sesiones/manual", {"materiaId": m["id"], "duracionMinutos": 30, "valoracion": 4})
    esperar(estado == 404, f"registrar sobre materia ajena: {estado}")
    esperar(b.api("GET", "/sesiones")[1] == [], "el intruso ve sesiones ajenas")


@caso("CU07-A2", "CU-07", ALTERNATIVO, "Pausar y reanudar: el tiempo en pausa no cuenta como estudio",
      "Hay una sesión en curso con 40 minutos transcurridos.",
      ["Pausar la sesión.", "Reanudarla después de 15 minutos de pausa.", "Finalizar."],
      "La sesión pasa a enPausa y vuelve a correr; al finalizar registra 25 minutos (los 15 de pausa no cuentan). Pausar dos veces o reanudar sin pausa se rechaza con SESION_NO_MODIFICABLE (409).")
def cu07_pausa(c):
    u, m = c.con_datos("Pausa")
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    esperar(s["enPausa"] is False, f"{s}")
    estado, r, _ = u.api("PUT", f"/sesiones/{s['id']}/reanudar")
    esperar(estado == 409 and codigo(r) == "SESION_NO_MODIFICABLE", f"reanudar sin pausa: {estado} {r}")
    _atrasar(s["id"], 40)
    estado, p, _ = u.api("PUT", f"/sesiones/{s['id']}/pausar")
    esperar(estado == 200 and p["enPausa"] is True and p["estado"] == "EN_CURSO", f"{estado} {p}")
    estado, r, _ = u.api("PUT", f"/sesiones/{s['id']}/pausar")
    esperar(estado == 409 and codigo(r) == "SESION_NO_MODIFICABLE", f"pausar dos veces: {estado} {r}")
    sql(f"update sesion_estudio set pausa_inicio = pausa_inicio - interval '15 minutes' where id = {s['id']}")
    estado, enpausa, _ = u.api("GET", "/sesiones/en-curso")
    esperar(estado == 200 and enpausa["enPausa"] is True and 39 * 60 <= enpausa["segundosTranscurridos"] + 15 * 60 <= 41 * 60, f"{estado} {enpausa}")
    estado, r, _ = u.api("PUT", f"/sesiones/{s['id']}/reanudar")
    esperar(estado == 200 and r["enPausa"] is False, f"{estado} {r}")
    estado, f, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})
    esperar(estado == 200 and f["estado"] == "FINALIZADA" and 24 <= f["duracionMinutos"] <= 26, f"{estado} {f}")


@caso("CU07-A3", "CU-07", ALTERNATIVO, "Retomar una sesión interrumpida sin querer",
      "Se interrumpió hace unos minutos una sesión de 20 minutos, vinculada a una actividad del plan.",
      ["Retomar la sesión.", "Estudiar 10 minutos más y finalizar."],
      "La sesión vuelve a EN_CURSO sin contar el tiempo que estuvo parada, al finalizar suma lo estudiado antes y después, y la actividad del plan queda CUMPLIDA.")
def cu07_retomar(c):
    u, _, plan = c.con_plan("Retoma")
    actividad = sorted(plan["actividades"], key=lambda a: a["fechaInicio"])[0]
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "actividadId": actividad["id"]})
    _atrasar(s["id"], 20)
    _, f, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {"interrumpida": True})
    esperar(f["estado"] == "INTERRUMPIDA" and f["sePuedeRetomar"] is True, f"{f}")
    # pasaron 30 minutos desde que se interrumpió
    sql(f"update sesion_estudio set fecha_inicio = fecha_inicio - interval '30 minutes', fecha_fin = fecha_fin - interval '30 minutes' where id = {s['id']}")
    estado, r, _ = u.api("PUT", f"/sesiones/{s['id']}/retomar")
    esperar(estado == 200 and r["estado"] == "EN_CURSO" and r["enPausa"] is False, f"{estado} {r}")
    esperar(19 * 60 <= r["segundosTranscurridos"] <= 21 * 60, f"debería conservar los 20 minutos y trae {r['segundosTranscurridos']} s")
    _atrasar(s["id"], 10)
    _, fin, _ = u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})
    esperar(fin["estado"] == "FINALIZADA" and 29 <= fin["duracionMinutos"] <= 31, f"{fin}")
    plan = u.api("GET", "/planes/activo")[1]
    esperar(next(a for a in plan["actividades"] if a["id"] == actividad["id"])["estado"] == "CUMPLIDA", "la actividad debería quedar CUMPLIDA")


@caso("CU07-E4", "CU-07", EXCEPCION, "Límites y seguridad al retomar una sesión",
      "Hay sesiones interrumpidas de dos estudiantes.",
      ["Retomar una sesión que pasó más de una hora interrumpida.", "Retomar una sesión que no está interrumpida.",
       "Retomar mientras hay otra sesión en curso.", "Otro estudiante intenta retomar o pausar la sesión."],
      "Se rechaza con SESION_NO_MODIFICABLE (409) o SESION_EN_CURSO (409); la sesión ajena responde 404.")
def cu07_retomar_limites(c):
    u, m = c.con_datos("RetomaLimites")
    _, vieja, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    u.api("PUT", f"/sesiones/{vieja['id']}/finalizar", {"interrumpida": True})
    sql(f"update sesion_estudio set fecha_inicio = fecha_inicio - interval '3 hours', fecha_fin = fecha_fin - interval '3 hours' where id = {vieja['id']}")
    estado, r, _ = u.api("PUT", f"/sesiones/{vieja['id']}/retomar")
    esperar(estado == 409 and codigo(r) == "SESION_NO_MODIFICABLE", f"más de una hora: {estado} {r}")
    _, fin, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    u.api("PUT", f"/sesiones/{fin['id']}/finalizar", {})
    estado, r, _ = u.api("PUT", f"/sesiones/{fin['id']}/retomar")
    esperar(estado == 409 and codigo(r) == "SESION_NO_MODIFICABLE", f"finalizada: {estado} {r}")
    _, reciente, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    u.api("PUT", f"/sesiones/{reciente['id']}/finalizar", {"interrumpida": True})
    _, otra, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "materiaId": m["id"]})
    estado, r, _ = u.api("PUT", f"/sesiones/{reciente['id']}/retomar")
    esperar(estado == 409 and codigo(r) == "SESION_EN_CURSO", f"otra en curso: {estado} {r}")
    intruso = c.usuario("RetomaIntruso")
    estado, _, _ = intruso.api("PUT", f"/sesiones/{otra['id']}/pausar")
    esperar(estado == 404, f"pausar ajena: {estado}")
    estado, _, _ = intruso.api("PUT", f"/sesiones/{reciente['id']}/retomar")
    esperar(estado == 404, f"retomar ajena: {estado}")


# ======================= CU-08 =======================

PDF = b"%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n"


def _subir(u, campos, archivo=None):
    cuerpo, cab = multipart(campos, archivo)
    return llamar("POST", "/materiales", cuerpo, u.token, cab)


def _material(c, nombre="Material"):
    u = c.usuario(nombre)
    m = c.materia(u, "Programacion II", unidades=("Recursividad", "Arboles"))
    return u, m


@caso("CU08-N1", "CU-08", NORMAL, "Subir un archivo PDF asociado a una materia y una unidad",
      "Hay una materia con unidades.",
      ["Entrar a la materia y elegir «Agregar material».", "Elegir tipo archivo, la unidad, un título y etiquetas.", "Subir el PDF y confirmar."],
      "El archivo se guarda en disco (uploads/{usuario}/{materia}/) y su metadata en MongoDB, asociada a la materia y la unidad.")
def cu08_subir_pdf(c):
    u, m = _material(c)
    estado, r, _ = _subir(u, {"materiaId": m["id"], "unidadId": m["unidades"][0]["id"], "tipo": "ARCHIVO",
                             "titulo": "Apunte de Recursión", "tags": "Recursividad, repaso"},
                          ("archivo", "apunte clase 4.pdf", PDF, "application/pdf"))
    esperar(estado == 201 and r["tipo"] == "ARCHIVO" and r["archivo"]["extension"] == "pdf", f"{estado} {r}")
    esperar(r["materiaId"] == m["id"] and r["unidadId"] == m["unidades"][0]["id"] and r["tags"] == ["recursividad", "repaso"], f"{r}")
    guardados = list((carpeta_uploads() / str(u.id) / str(m["id"])).glob("*.pdf"))
    esperar(len(guardados) == 1 and guardados[0].read_bytes() == PDF, "el archivo no está en disco")


@caso("CU08-N2", "CU-08", NORMAL, "Vincular un video y un enlace",
      "Hay una materia cargada.",
      ["Elegir tipo video e ingresar la URL y la duración.", "Elegir tipo enlace e ingresar la URL."],
      "Se guardan con su URL y su sitio (sin «www.»); el video guarda además su duración.")
def cu08_video_enlace(c):
    u, m = _material(c)
    estado, v, _ = _subir(u, {"materiaId": m["id"], "tipo": "VIDEO", "titulo": "Clase de árboles", "url": "https://www.youtube.com/watch?v=abc", "duracionMin": 45})
    esperar(estado == 201 and v["enlace"]["dominio"] == "youtube.com" and v["enlace"]["duracionMin"] == 45, f"{estado} {v}")
    estado, e, _ = _subir(u, {"materiaId": m["id"], "tipo": "ENLACE", "titulo": "Documentación", "url": "https://docs.oracle.com/en/java/"})
    esperar(estado == 201 and e["enlace"]["dominio"] == "docs.oracle.com" and e["enlace"]["duracionMin"] is None, f"{estado} {e}")


@caso("CU08-N3", "CU-08", NORMAL, "Buscar por título, etiqueta o nombre de archivo (sin tildes ni mayúsculas)",
      "Hay material cargado.",
      ["Buscar «RECURSION».", "Buscar por una etiqueta.", "Filtrar por materia y por unidad.", "Buscar algo que no existe."],
      "La búsqueda encuentra «Recursión» sin importar tildes ni mayúsculas, mira las etiquetas y el nombre del archivo, y los filtros funcionan; sin coincidencias devuelve una lista vacía.")
def cu08_buscar(c):
    u, m = _material(c)
    otra = c.materia(u, "Fisica", unidades=("Cinematica",))
    _subir(u, {"materiaId": m["id"], "unidadId": m["unidades"][0]["id"], "tipo": "ARCHIVO", "titulo": "Apunte de Recursión", "tags": "algoritmos"},
           ("archivo", "clase4.pdf", PDF, "application/pdf"))
    _subir(u, {"materiaId": otra["id"], "tipo": "ENLACE", "titulo": "Cinemática en Wikipedia", "url": "https://es.wikipedia.org/wiki/Cinem%C3%A1tica", "tags": "wiki"})
    busca = lambda q: [x["titulo"] for x in u.api("GET", "/materiales?q=" + q)[1]]  # noqa: E731
    esperar(busca("RECURSION") == ["Apunte de Recursión"], f"{busca('RECURSION')}")
    esperar(busca("cinematica") == ["Cinemática en Wikipedia"], "no encontró «Cinemática» sin tilde")
    esperar(busca("algoritmos") == ["Apunte de Recursión"], "no busca en las etiquetas")
    esperar(busca("clase4") == ["Apunte de Recursión"], "no busca en el nombre del archivo")
    esperar(busca("zzzz") == [], "debería devolver una lista vacía")
    esperar(len(u.api("GET", f"/materiales?materiaId={m['id']}")[1]) == 1, "el filtro por materia falla")
    esperar(len(u.api("GET", f"/materiales?materiaId={m['id']}&unidadId={m['unidades'][1]['id']}")[1]) == 0, "el filtro por unidad falla")


@caso("CU08-N4", "CU-08", NORMAL, "Abrir un PDF en el navegador y descargar un archivo",
      "Hay un PDF y un documento de Word cargados.",
      ["Abrir el PDF.", "Pedir su descarga.", "Abrir el Word."],
      "El PDF se entrega para verse en el navegador (inline) con su contenido intacto; «descargar» lo entrega como descarga; el Word siempre se descarga.")
def cu08_abrir(c):
    u, m = _material(c)
    _, pdf, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "PDF"}, ("archivo", "apunte.pdf", PDF, "application/pdf"))
    _, doc, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Word"}, ("archivo", "informe.docx", b"PK\x03\x04docx", "application/octet-stream"))
    estado, cuerpo, cab = u.api("GET", f"/materiales/{pdf['id']}/archivo", crudo=True)
    esperar(estado == 200 and cuerpo == PDF and cab["Content-Type"] == "application/pdf" and cab["Content-Disposition"].startswith("inline"), f"{estado} {cab}")
    _, _, cab = u.api("GET", f"/materiales/{pdf['id']}/archivo?descargar=true", crudo=True)
    esperar(cab["Content-Disposition"].startswith("attachment"), "descargar=true debe entregarlo como descarga")
    _, _, cab = u.api("GET", f"/materiales/{doc['id']}/archivo", crudo=True)
    esperar(cab["Content-Disposition"].startswith("attachment") and "wordprocessingml" in cab["Content-Type"], f"{cab}")


@caso("CU08-E1", "CU-08", EXCEPCION, "Archivo mayor al máximo permitido",
      "El máximo es de 25 MB.",
      ["Subir un archivo de 26 MB.", "Subir uno de exactamente 25 MB."],
      "El de 26 MB se rechaza con ARCHIVO_DEMASIADO_GRANDE (413) informando el límite y no queda nada en disco; el de 25 MB se acepta.")
def cu08_grande(c):
    u, m = _material(c)
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "x"}, ("archivo", "enorme.pdf", b"0" * (26 * 1024 * 1024), "application/pdf"))
    esperar(estado == 413 and codigo(r) == "ARCHIVO_DEMASIADO_GRANDE" and "25 MB" in r["mensaje"], f"{estado} {r}")
    esperar(not list((carpeta_uploads() / str(u.id)).glob("*/*")) if (carpeta_uploads() / str(u.id)).exists() else True, "quedó un archivo en disco")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "x"}, ("archivo", "justo.pdf", b"0" * (25 * 1024 * 1024), "application/pdf"))
    esperar(estado == 201, f"25 MB exactos deberían aceptarse ({estado})")


@caso("CU08-E2", "CU-08", EXCEPCION, "URL inválida",
      "—", ["Vincular un enlace con una dirección sin http (www.sitio.com), con ftp://, con javascript: o vacía."],
      "Se rechaza con URL_INVALIDA (400) y el motivo, antes de guardar.")
def cu08_url(c):
    u, m = _material(c)
    for url in ("www.sin-esquema.com", "ftp://servidor.com/a", "javascript:alert(1)", "https://", ""):
        estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ENLACE", "titulo": "x", "url": url})
        esperar(estado == 400 and codigo(r) == "URL_INVALIDA", f"'{url}' -> {estado} {r}")
    esperar(u.api("GET", "/materiales")[1] == [], "se guardó un enlace inválido")


@caso("CU08-E3", "CU-08", EXCEPCION, "Tipo de archivo no permitido",
      "—", ["Subir un .exe, un .svg (podría ejecutar código) y un archivo sin extensión.", "Intentar subir sin adjuntar el archivo."],
      "Se rechazan con ARCHIVO_NO_PERMITIDO / MATERIAL_INVALIDO (400) listando los tipos admitidos; no queda nada guardado.")
def cu08_tipo(c):
    u, m = _material(c)
    for nombre in ("programa.exe", "dibujo.svg", "sinextension"):
        estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "x"}, ("archivo", nombre, b"datos", "application/octet-stream"))
        esperar(estado == 400 and codigo(r) == "ARCHIVO_NO_PERMITIDO" and "pdf" in r["mensaje"], f"{nombre} -> {estado} {r}")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "x"})
    esperar(estado == 400 and codigo(r) == "MATERIAL_INVALIDO", f"sin archivo: {estado}")
    esperar(u.api("GET", "/materiales")[1] == [], "se guardó algo")


@caso("CU08-N5", "CU-08", NORMAL, "Borrar un material elimina también su archivo",
      "Hay un PDF cargado.",
      ["Eliminar el material."],
      "Desaparece de la lista y su archivo se borra del disco; ya no se puede abrir (404).")
def cu08_borrar(c):
    u, m = _material(c)
    _, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Borrable"}, ("archivo", "a.pdf", PDF, "application/pdf"))
    esperar(u.api("DELETE", f"/materiales/{r['id']}")[0] == 204, "no se pudo borrar")
    esperar(not list((carpeta_uploads() / str(u.id) / str(m["id"])).glob("*.pdf")), "el archivo sigue en el disco")
    esperar(u.api("GET", f"/materiales/{r['id']}/archivo")[0] == 404 and u.api("GET", "/materiales")[1] == [], "sigue disponible")


@caso("CU08-N6", "CU-08", NORMAL, "Al borrar una materia se borra su material",
      "Dos materias con material cada una.",
      ["Eliminar una de las materias."],
      "Se borra el material (y los archivos) de esa materia y se conserva el de la otra.")
def cu08_borrar_materia(c):
    u, m = _material(c)
    otra = c.materia(u, "Fisica")
    _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "De la borrada"}, ("archivo", "a.pdf", PDF, "application/pdf"))
    _subir(u, {"materiaId": otra["id"], "tipo": "ENLACE", "titulo": "De la otra", "url": "https://ejemplo.com"})
    esperar(u.api("DELETE", f"/materias/{m['id']}")[0] == 204, "no se pudo borrar la materia")
    restante = u.api("GET", "/materiales")[1]
    esperar([x["titulo"] for x in restante] == ["De la otra"], f"{[x['titulo'] for x in restante]}")
    esperar(not list((carpeta_uploads() / str(u.id) / str(m["id"])).glob("*")) if (carpeta_uploads() / str(u.id) / str(m["id"])).exists() else True, "quedaron archivos")


@caso("CU08-S1", "CU-08", SEGURIDAD, "El material es privado",
      "Un estudiante tiene un PDF cargado.",
      ["Otro estudiante intenta verlo, abrirlo, borrarlo y cargar material en la materia ajena."],
      "Responde 404 (MATERIAL_NO_ENCONTRADO / MATERIA_NO_ENCONTRADA) y no ve nada del otro estudiante.")
def cu08_privado(c):
    a, m = _material(c, "MatDueno")
    _, r, _ = _subir(a, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Privado"}, ("archivo", "a.pdf", PDF, "application/pdf"))
    b = c.usuario("MatIntruso")
    esperar(b.api("GET", "/materiales")[1] == [], "B ve el material de A")
    esperar(b.api("GET", f"/materiales/{r['id']}/archivo")[0] == 404, "B abrió el archivo de A")
    esperar(b.api("DELETE", f"/materiales/{r['id']}")[0] == 404, "B borró el material de A")
    estado, _, _ = _subir(b, {"materiaId": m["id"], "tipo": "ENLACE", "titulo": "x", "url": "https://e.com"})
    esperar(estado == 404, f"cargar en la materia de A respondió {estado}")
    esperar(len(a.api("GET", "/materiales")[1]) == 1, "el material de A fue alterado")


# ---- Indexado del material para el asistente (RAG, docs/12-plan-rag.md) ----------------------------

APUNTE_TEXTO = (
    "La recursión es una técnica en la que una función se llama a sí misma para resolver un problema más chico. "
    "Toda función recursiva necesita un caso base que detenga las llamadas y un paso recursivo que se acerque al caso base."
).encode("utf-8")


@caso("CU08-N7", "CU-08", NORMAL, "Agregar un archivo de texto al corpus de conocimiento (subir no lo indexa solo)",
      "Hay una materia con unidades y el corpus de conocimiento está disponible.",
      ["Subir un apunte de texto (.txt).", "Agregarlo al corpus.", "Agregarlo otra vez.", "Consultar el resumen del corpus."],
      "Al subirlo el apunte queda SIN_INDEXAR, sin fragmentos y el corpus vacío; al agregarlo queda EN_CORPUS con fragmentos; agregarlo otra vez reemplaza los fragmentos sin duplicarlos; GET /api/corpus informa 1 material y sus fragmentos.",
      requiere="RAG")
def cu08_agregar_al_corpus(c):
    u, m = _material(c, "MatIndexa")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de recursión"},
                          ("archivo", "recursion.txt", APUNTE_TEXTO, "text/plain"))
    esperar(estado == 201 and r["indexado"] == "SIN_INDEXAR" and r["cantidadFragmentos"] is None and r["indexable"], f"subir no debe indexar: {estado} {r}")
    esperar(u.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, "el corpus debería estar vacío tras subir")
    estado, a, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and a["indexado"] == "EN_CORPUS" and a["cantidadFragmentos"] >= 1, f"{estado} {a}")
    estado, otra_vez, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and otra_vez["indexado"] == "EN_CORPUS" and otra_vez["cantidadFragmentos"] == a["cantidadFragmentos"],
            f"agregar otra vez duplicó o rompió el corpus: {estado} {otra_vez}")
    resumen = u.api("GET", "/corpus")[1]
    esperar(resumen == {"materiales": 1, "fragmentos": a["cantidadFragmentos"]}, f"resumen del corpus: {resumen}")


@caso("CU08-N8", "CU-08", NORMAL, "Quitar un material del corpus conserva el archivo",
      "Hay un archivo de texto en el corpus de conocimiento.",
      ["Quitar el archivo del corpus.", "Consultar el resumen del corpus y la lista de material.", "Descargar el archivo.", "Quitarlo otra vez."],
      "El archivo queda SIN_INDEXAR sin fragmentos, el corpus vuelve a estar vacío, el material y su archivo se conservan, y quitarlo de nuevo no da error.",
      requiere="RAG")
def cu08_quitar_del_corpus(c):
    u, m = _material(c, "MatQuita")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de recursión"},
                          ("archivo", "recursion.txt", APUNTE_TEXTO, "text/plain"))
    esperar(u.api("POST", f"/materiales/{r['id']}/indexar")[1]["indexado"] == "EN_CORPUS", "no se pudo agregar")
    estado, q, _ = u.api("DELETE", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and q["indexado"] == "SIN_INDEXAR" and q["cantidadFragmentos"] is None, f"{estado} {q}")
    esperar(u.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, "el corpus debería quedar vacío")
    esperar(len(u.api("GET", "/materiales")[1]) == 1, "el material no se conservó")
    estado, contenido, _ = u.api("GET", f"/materiales/{r['id']}/archivo", crudo=True)
    esperar(estado == 200 and contenido == APUNTE_TEXTO, "el archivo no se conservó")
    esperar(u.api("DELETE", f"/materiales/{r['id']}/indexar")[0] == 200, "quitarlo de nuevo debería ser inofensivo")


@caso("CU08-A2", "CU-08", ALTERNATIVO, "Agregar al corpus al subir (casilla opcional) sin que un fallo impida la subida",
      "Hay una materia con unidades y el corpus de conocimiento está disponible.",
      ["Subir un .txt marcando «Agregar al corpus de conocimiento».", "Subir una planilla Excel marcando la misma casilla."],
      "El .txt queda EN_CORPUS; la planilla se guarda igual (201) y queda SIN_INDEXAR, sin error.",
      requiere="RAG")
def cu08_agregar_al_subir(c):
    u, m = _material(c, "MatCasilla")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de recursión", "agregarAlCorpus": "true"},
                          ("archivo", "recursion.txt", APUNTE_TEXTO, "text/plain"))
    esperar(estado == 201 and r["indexado"] == "EN_CORPUS" and r["cantidadFragmentos"] >= 1, f"{estado} {r}")
    estado, x, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Planilla", "agregarAlCorpus": "true"},
                          ("archivo", "notas.xlsx", b"PK\x03\x04 contenido de prueba",
                           "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
    esperar(estado == 201 and x["indexado"] == "SIN_INDEXAR", f"{estado} {x}")
    esperar(u.api("GET", "/corpus")[1]["materiales"] == 1, "solo el .txt debería estar en el corpus")


@caso("CU08-A1", "CU-08", ALTERNATIVO, "Un archivo sin texto (Excel) o un video no se pueden agregar al corpus",
      "Hay una materia con unidades.",
      ["Subir una planilla Excel (.xlsx) y un video.", "Intentar agregar cada uno al corpus."],
      "Ambos se guardan normalmente; el sistema informa que no se pueden agregar (campo indexable en falso con el motivo) y agregarlos responde 409 MATERIAL_NO_INDEXABLE con un mensaje claro.")
def cu08_no_indexable(c):
    u, m = _material(c, "MatExcel")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Planilla de notas"},
                          ("archivo", "notas.xlsx", b"PK\x03\x04 contenido de prueba",
                           "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
    esperar(estado == 201 and r["indexado"] == "SIN_INDEXAR" and r["indexable"] is False and ".xlsx" in r["indexableMotivo"], f"{estado} {r}")
    estado, v, _ = _subir(u, {"materiaId": m["id"], "tipo": "VIDEO", "titulo": "Clase", "url": "https://www.youtube.com/watch?v=abc", "duracionMin": 30})
    esperar(estado == 201 and v["indexado"] is None and v["indexable"] is False and v["indexableMotivo"], f"un video no es indexable: {v}")
    for material in (r, v):
        estado, e, _ = u.api("POST", f"/materiales/{material['id']}/indexar")
        esperar(estado == 409 and codigo(e) == "MATERIAL_NO_INDEXABLE" and e["mensaje"], f"{estado} {e}")
    esperar(len(u.api("GET", "/materiales")[1]) == 2, "los materiales no quedaron guardados")


@caso("CU08-N9", "CU-08", NORMAL, "Borrar un material, una unidad o una materia también lo quita del corpus",
      "Hay tres archivos de texto en el corpus: uno de una unidad, otro de la materia y otro de otra materia.",
      ["Borrar el material de la materia.", "Borrar la unidad que tiene otro material.", "Borrar la otra materia."],
      "Después de cada borrado el resumen del corpus se reduce en los fragmentos de ese material; al terminar el corpus queda vacío.",
      requiere="RAG")
def cu08_borrado_en_cascada(c):
    u, m = _material(c, "MatCascada")
    otra = c.materia(u, "Fisica", unidades=())
    ids = []
    for nombre, materia, unidad in (("A", m, None), ("B", m, m["unidades"][1]["id"]), ("C", otra, None)):
        campos = {"materiaId": materia["id"], "tipo": "ARCHIVO", "titulo": f"Apunte {nombre}"}
        if unidad:
            campos["unidadId"] = unidad
        estado, r, _ = _subir(u, campos, ("archivo", f"{nombre}.txt", APUNTE_TEXTO, "text/plain"))
        esperar(estado == 201 and u.api("POST", f"/materiales/{r['id']}/indexar")[1]["indexado"] == "EN_CORPUS", f"{estado} {r}")
        ids.append(r["id"])
    esperar(u.api("GET", "/corpus")[1]["materiales"] == 3, "los tres deberían estar en el corpus")
    esperar(u.api("DELETE", f"/materiales/{ids[0]}")[0] == 204, "no se pudo borrar el material")
    esperar(u.api("GET", "/corpus")[1]["materiales"] == 2, f"borrar el material no lo quitó del corpus: {u.api('GET', '/corpus')[1]}")
    estado, _, _ = u.api("DELETE", f"/materias/{m['id']}/unidades/{m['unidades'][1]['id']}")
    esperar(estado == 200 and u.api("GET", "/corpus")[1]["materiales"] == 1, f"borrar la unidad: {estado} {u.api('GET', '/corpus')[1]}")
    estado, _, _ = u.api("DELETE", f"/materias/{otra['id']}")
    esperar(estado == 204 and u.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, f"borrar la materia: {estado} {u.api('GET', '/corpus')[1]}")


@caso("CU08-S2", "CU-08", SEGURIDAD, "El corpus de conocimiento es privado",
      "Un estudiante tiene un archivo en su corpus.",
      ["Otro estudiante consulta el resumen del corpus.", "Otro estudiante intenta agregar y quitar el material ajeno del corpus.", "Pregunta por el tema en el chat."],
      "El otro estudiante ve su propio corpus vacío, recibe 404 al agregar o quitar el material ajeno, y el asistente no le muestra nada del material de A; el corpus de A no cambia.",
      requiere="RAG")
def cu08_corpus_privado(c):
    a, m = _material(c, "CorpusA")
    estado, r, _ = _subir(a, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de recursión", "agregarAlCorpus": "true"},
                          ("archivo", "recursion.txt", APUNTE_TEXTO, "text/plain"))
    esperar(estado == 201 and r["indexado"] == "EN_CORPUS", f"{estado} {r}")
    antes = a.api("GET", "/corpus")[1]
    b = c.usuario("CorpusB")
    esperar(b.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, "B ve el corpus de A")
    esperar(b.api("POST", f"/materiales/{r['id']}/indexar")[0] == 404, "B pudo agregar el material de A")
    esperar(b.api("DELETE", f"/materiales/{r['id']}/indexar")[0] == 404, "B pudo quitar el material de A")
    esperar(a.api("GET", "/corpus")[1] == antes, "el corpus de A cambió")
    esperar(a.api("GET", f"/materiales")[1][0]["indexado"] == "EN_CORPUS", "el estado del material de A cambió")


@caso("CU08-E4", "CU-08", EXCEPCION, "Falla el agregado a la biblioteca (archivo roto): el material queda con estado «error» y se puede reintentar",
      "Hay una materia con unidades y la biblioteca del asistente está disponible.",
      ["Subir un «PDF» que en realidad está roto (la extracción del texto se hace en el backend).", "Agregarlo a la biblioteca.", "Reintentar."],
      "El archivo se guarda igual y queda SIN_INDEXAR; al agregarlo queda ERROR con el mensaje amable «Ocurrió un error al intentar cargar tu material, intenta más tarde» (sin detalles técnicos) y fuera de la biblioteca; reintentar responde bien y sigue en ERROR.",
      requiere="RAG")
def cu08_indexado_con_error(c):
    u, m = _material(c, "MatError")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Guía en PDF"},
                          ("archivo", "guia.pdf", PDF, "application/pdf"))
    esperar(estado == 201 and r["indexado"] == "SIN_INDEXAR", f"{estado} {r}")
    esperar(len(u.api("GET", "/materiales")[1]) == 1, "el material no quedó guardado")
    estado, e, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and e["indexado"] == "ERROR" and e["indexadoMotivo"] == "Ocurrió un error al intentar cargar tu material, intenta más tarde",
            f"{estado} {e}")
    esperar(u.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, "un material con error no debe estar en la biblioteca")
    estado, otra_vez, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and otra_vez["indexado"] == "ERROR", f"{estado} {otra_vez}")


@caso("CU08-N10", "CU-08", NORMAL, "Agregar a la biblioteca un PDF y un Word (con tabla) y que el asistente los encuentre",
      "Hay una materia con unidades; la extracción del texto de PDF y Word se hace en el backend (sin Kimi) y el asistente está disponible.",
      ["Subir un PDF con un apunte de derivadas y un .docx con un apunte de estadística que incluye una tabla.", "Agregar los dos a la biblioteca.",
       "Preguntar al asistente por la derivada.", "Pedir «explicame qué cobertura tiene una sigma en la distribución normal» (dato que está en la tabla del Word)."],
      "Los dos quedan EN_CORPUS con fragmentos; el asistente explica la derivada citando el PDF y responde lo de la tabla citando el Word.",
      requiere="RAG")
def cu08_pdf_y_word_en_la_biblioteca(c):
    u, m = _material(c, "MatDocumentos")
    pdf = pdf_con_texto(["La derivada mide la tasa de cambio instantanea de una funcion en un punto.",
                         "Se calcula con el limite del cociente incremental."])
    docx = docx_con_texto(["Apunte de estadistica sobre la distribucion normal"],
                          [["Desviacion", "Cobertura"], ["una sigma", "68 por ciento de los datos"]])
    estado, p, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de derivadas"}, ("archivo", "derivadas.pdf", pdf, "application/pdf"))
    esperar(estado == 201 and p["indexado"] == "SIN_INDEXAR", f"{estado} {p}")
    estado, w, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Apunte de estadística"},
                          ("archivo", "estadistica.docx", docx, "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
    esperar(estado == 201 and w["indexado"] == "SIN_INDEXAR", f"{estado} {w}")
    for material in (p, w):
        estado, a, _ = u.api("POST", f"/materiales/{material['id']}/indexar")
        esperar(estado == 200 and a["indexado"] == "EN_CORPUS" and a["cantidadFragmentos"] >= 1, f"{estado} {a}")
    esperar(u.api("GET", "/corpus")[1]["materiales"] == 2, "la biblioteca debería tener los dos materiales")

    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué es la derivada de una función"})
    esperar(estado == 200 and r["intencion"] == "CONSULTAR_MATERIAL" and r["fuentes"], f"{estado} {r}")
    esperar(r["fuentes"][0]["titulo"] == "Apunte de derivadas", f"fuentes: {r['fuentes']}")
    estado, r, _ = u.api("POST", "/agente/chat", {"mensaje": "explicame qué cobertura tiene una sigma en la distribución normal"})
    esperar(estado == 200 and r["fuentes"] and r["fuentes"][0]["titulo"] == "Apunte de estadística", f"fuentes: {r}")


@caso("CU08-E5", "CU-08", EXCEPCION, "Agregar a la biblioteca un PDF sin texto (escaneado): aviso claro y queda fuera",
      "Hay una materia con unidades y la biblioteca del asistente está disponible.",
      ["Subir un PDF válido que no tiene texto (solo páginas en blanco, como uno escaneado).", "Agregarlo a la biblioteca."],
      "El material queda ERROR con el aviso de que no se encontró texto y que si es un PDF escaneado no se puede leer; la biblioteca sigue vacía.",
      requiere="RAG")
def cu08_pdf_sin_texto(c):
    u, m = _material(c, "MatEscaneado")
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Escaneado"},
                          ("archivo", "escaneado.pdf", pdf_con_texto([]), "application/pdf"))
    esperar(estado == 201, f"{estado} {r}")
    estado, e, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and e["indexado"] == "ERROR" and "PDF escaneado" in e["indexadoMotivo"], f"{estado} {e}")
    esperar(u.api("GET", "/corpus")[1] == {"materiales": 0, "fragmentos": 0}, "un PDF sin texto no debe estar en la biblioteca")


@caso("CU08-A6", "CU-08", ALTERNATIVO, "Agregar a la biblioteca un PDF que es casi todo imágenes: queda agregado pero con aviso",
      "Hay una materia con unidades y la biblioteca del asistente está disponible.",
      ["Subir un PDF de 10 páginas en el que solo la primera tiene texto (las otras 9 están sin texto, como páginas que son imágenes).",
       "Agregarlo a la biblioteca.", "Listar los materiales."],
      "El material queda EN_CORPUS con el texto de la página que sí lo tenía y con un aviso que dice cuántas páginas se pudieron leer (1 de 10) y que no hay OCR; el aviso se mantiene al listar.",
      requiere="RAG")
def cu08_pdf_de_imagenes_con_aviso(c):
    u, m = _material(c, "MatImagenes")
    paginas = [["La derivada mide la tasa de cambio instantanea de una funcion en un punto."]] + [[] for _ in range(9)]
    estado, r, _ = _subir(u, {"materiaId": m["id"], "tipo": "ARCHIVO", "titulo": "Clase en imagenes"},
                          ("archivo", "clase.pdf", pdf_de_paginas(paginas), "application/pdf"))
    esperar(estado == 201, f"{estado} {r}")
    estado, a, _ = u.api("POST", f"/materiales/{r['id']}/indexar")
    esperar(estado == 200 and a["indexado"] == "EN_CORPUS" and a["cantidadFragmentos"] >= 1, f"{estado} {a}")
    esperar("1 de 10 páginas" in (a["indexadoMotivo"] or "") and "OCR" in a["indexadoMotivo"], f"aviso: {a['indexadoMotivo']}")
    listado = u.api("GET", "/materiales")[1]
    esperar(any(x["id"] == r["id"] and "1 de 10 páginas" in (x["indexadoMotivo"] or "") for x in listado), "el aviso debería verse al listar")

