"""Casos de CU-01 (registro e inicio de sesión) y CU-02 (materias y disponibilidad)."""

import time

from cliente import carpeta_uploads, codigo, dia, esperar, llamar, sql
from registro import ALTERNATIVO, EXCEPCION, NORMAL, SEGURIDAD, caso


def _email():
    return f"casosreg{int(time.time() * 1000)}@saap.test"


# ======================= CU-01 =======================

@caso("CU01-N1", "CU-01", NORMAL, "Registro de un estudiante nuevo",
      "El correo no está registrado.",
      ["Completar nombre, correo y contraseña (8 o más caracteres).", "Confirmar el registro."],
      "Se crea la cuenta y se devuelve un token de sesión con los datos del estudiante.")
def cu01_registro(c):
    email = _email()
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": "Ana Gómez", "email": email, "password": "clave1234"})
    esperar(estado == 201, f"esperaba 201 y fue {estado}: {r}")
    esperar(r["token"] and r["nombre"] == "Ana Gómez" and r["email"] == email, f"respuesta incompleta: {r}")


@caso("CU01-N2", "CU-01", NORMAL, "Inicio de sesión con credenciales correctas",
      "Existe una cuenta registrada.",
      ["Ingresar correo y contraseña.", "Confirmar."],
      "Se genera un token válido: con él se accede a los datos del estudiante.")
def cu01_login(c):
    u = c.usuario("Login")
    estado, r, _ = llamar("POST", "/auth/login", {"email": u.email, "password": "password123"})
    esperar(estado == 200 and r["token"], f"esperaba 200 con token y fue {estado}: {r}")
    estado, materias, _ = llamar("GET", "/materias", None, r["token"])
    esperar(estado == 200 and materias == [], f"el token no permite consultar los datos ({estado})")


@caso("CU01-E1", "CU-01", EXCEPCION, "Correo ya registrado",
      "Existe una cuenta con ese correo.",
      ["Intentar registrarse con un correo ya usado."],
      "Se rechaza con el código EMAIL_YA_REGISTRADO (409) y no se crea otra cuenta.")
def cu01_correo_repetido(c):
    u = c.usuario("Repetido")
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": "Otro", "email": u.email, "password": "clave1234"})
    esperar(estado == 409 and codigo(r) == "EMAIL_YA_REGISTRADO", f"esperaba 409 EMAIL_YA_REGISTRADO y fue {estado}: {r}")


@caso("CU01-E2a", "CU-01", EXCEPCION, "Contraseña incorrecta: mensaje genérico",
      "Existe una cuenta.",
      ["Ingresar el correo correcto con una contraseña equivocada."],
      "Se rechaza con CREDENCIALES_INVALIDAS (401) y un mensaje que no indica qué dato falló.")
def cu01_clave_incorrecta(c):
    u = c.usuario("Clave")
    estado, r, _ = llamar("POST", "/auth/login", {"email": u.email, "password": "otraclave99"})
    esperar(estado == 401 and codigo(r) == "CREDENCIALES_INVALIDAS", f"esperaba 401 y fue {estado}: {r}")
    c._mensaje_clave = r["mensaje"]


@caso("CU01-E2b", "CU-01", EXCEPCION, "Correo inexistente: el mismo mensaje que con contraseña incorrecta",
      "No existe una cuenta con ese correo.",
      ["Ingresar un correo no registrado."],
      "La respuesta es idéntica a la de una contraseña incorrecta: no revela si el correo existe.")
def cu01_correo_inexistente(c):
    u = c.usuario("Existe")
    _, mala, _ = llamar("POST", "/auth/login", {"email": u.email, "password": "otraclave99"})
    estado, r, _ = llamar("POST", "/auth/login", {"email": "no.existe.nunca@saap.test", "password": "otraclave99"})
    esperar(estado == 401 and codigo(r) == "CREDENCIALES_INVALIDAS", f"esperaba 401 y fue {estado}: {r}")
    esperar(r["mensaje"] == mala["mensaje"], "el mensaje difiere: permitiría saber si el correo existe")


@caso("CU01-E3a", "CU-01", EXCEPCION, "Correo con formato inválido",
      "—", ["Intentar registrarse con un correo mal formado (por ejemplo «ana@»)."],
      "Se rechaza con DATOS_INVALIDOS (400) indicando el error específico del correo.")
def cu01_correo_invalido(c):
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": "Ana", "email": "ana@", "password": "clave1234"})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"esperaba 400 y fue {estado}: {r}")
    esperar(any("correo" in d.lower() for d in r["detalles"]), f"no explica el error del correo: {r['detalles']}")


@caso("CU01-E3b", "CU-01", EXCEPCION, "Contraseña débil (menos de 8 caracteres)",
      "—", ["Intentar registrarse con una contraseña de 5 caracteres."],
      "Se rechaza con DATOS_INVALIDOS (400) indicando el mínimo de 8 caracteres.")
def cu01_clave_debil(c):
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": "Ana", "email": _email(), "password": "corta"})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"esperaba 400 y fue {estado}: {r}")
    esperar(any("8 caracteres" in d for d in r["detalles"]), f"no explica el mínimo: {r['detalles']}")


@caso("CU01-E3c", "CU-01", EXCEPCION, "Datos obligatorios vacíos",
      "—", ["Intentar registrarse sin nombre."],
      "Se rechaza con DATOS_INVALIDOS (400) y no se crea la cuenta.")
def cu01_nombre_vacio(c):
    estado, r, _ = llamar("POST", "/auth/registro", {"nombre": " ", "email": _email(), "password": "clave1234"})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"esperaba 400 y fue {estado}: {r}")


@caso("CU01-S1", "CU-01", SEGURIDAD, "Los datos exigen sesión iniciada",
      "—", ["Consultar materias, plan, sesiones, alertas y material sin token.",
            "Repetir con un token alterado."],
      "Todas las consultas son rechazadas (401/403) y no devuelven datos.")
def cu01_sin_token(c):
    for ruta in ("/materias", "/planes/activo", "/sesiones", "/alertas", "/materiales", "/dashboard", "/agente/historial"):
        estado, _, _ = llamar("GET", ruta)
        esperar(estado in (401, 403), f"GET {ruta} sin token respondió {estado}")
    estado, _, _ = llamar("GET", "/materias", None, "token.invalido.xyz")
    esperar(estado in (401, 403), f"un token inválido respondió {estado}")


@caso("CU01-S2", "CU-01", SEGURIDAD, "Contraseñas almacenadas con BCrypt",
      "Existe una cuenta.", ["Consultar la contraseña guardada en la base de datos."],
      "Se guarda un hash BCrypt (comienza con «$2»), nunca la contraseña en texto plano.")
def cu01_bcrypt(c):
    u = c.usuario("Hash")
    guardado = sql(f"select password_hash from usuario where id = {u.id}")
    esperar(guardado.startswith("$2") and "password123" not in guardado, f"la contraseña no está protegida: {guardado[:10]}")


# ======================= CU-02 =======================

@caso("CU02-N1", "CU-02", NORMAL, "Alta de una materia con unidades y evaluaciones",
      "Estudiante con sesión iniciada.",
      ["Entrar a Materias y elegir «Agregar materia».", "Ingresar nombre, profesor, unidades y una evaluación.", "Confirmar."],
      "La materia queda guardada en estado CURSANDO con sus unidades (progreso 0) y evaluaciones.")
def cu02_alta_materia(c):
    u = c.usuario("Materia")
    estado, m, _ = u.api("POST", "/materias", {
        "nombre": "Física I", "profesor": "Prof. Ledesma", "dificultad": 4, "periodo": "2026-2C",
        "unidades": [{"nombre": "Cinemática", "orden": 1}, {"nombre": "Dinámica", "orden": 2}],
        "evaluaciones": [{"tipo": "PARCIAL", "titulo": "Parcial 1", "fecha": dia(15), "peso": 8}]})
    esperar(estado == 201 and m["estado"] == "CURSANDO", f"esperaba 201 CURSANDO y fue {estado}: {m}")
    esperar(len(m["unidades"]) == 2 and all(x["progreso"] == 0 for x in m["unidades"]), "las unidades no quedaron con progreso 0")
    esperar(len(m["evaluaciones"]) == 1 and m["evaluaciones"][0]["tipo"] == "PARCIAL", "la evaluación no quedó asociada")
    estado, lista, _ = u.api("GET", "/materias")
    esperar([x["id"] for x in lista] == [m["id"]], "la materia no aparece en el listado")


@caso("CU02-N2", "CU-02", NORMAL, "Disponibilidad semanal recurrente",
      "Estudiante con sesión iniciada.",
      ["Entrar a Disponibilidad horaria.", "Definir bloques recurrentes (día, hora de inicio y fin).", "Confirmar."],
      "Cada bloque se guarda como recurrente y disponible, con su día de la semana.")
def cu02_disponibilidad(c):
    u = c.usuario("Disp")
    for d in (1, 3, 5):
        estado, b, _ = u.api("POST", "/disponibilidad", {"diaSemana": d, "horaInicio": "18:00", "horaFin": "21:00"})
        esperar(estado == 201 and b["recurrente"] and b["esDisponible"] and b["diaSemana"] == d, f"bloque mal guardado: {estado} {b}")
    estado, lista, _ = u.api("GET", "/disponibilidad")
    esperar(len(lista) == 3, f"esperaba 3 bloques y hay {len(lista)}")


@caso("CU02-A1", "CU-02", ALTERNATIVO, "Excepción puntual: bloquear un día",
      "Disponibilidad semanal cargada.",
      ["Cargar una excepción: «este día no puedo» (fecha y bloque, no disponible)."],
      "Se guarda con recurrente = false, la fecha y es_disponible = false.")
def cu02_excepcion_bloqueo(c):
    u, _ = c.con_datos("ExcBloq")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones",
                         {"fecha": dia(3), "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    esperar(estado == 201 and not b["recurrente"] and b["fecha"] == dia(3) and b["esDisponible"] is False, f"{estado} {b}")


@caso("CU02-A2", "CU-02", ALTERNATIVO, "Excepción puntual: tiempo extra",
      "Disponibilidad semanal cargada.",
      ["Cargar una excepción: «este sábado tengo 2 horas extra» (fecha y bloque, disponible)."],
      "Se guarda con recurrente = false, la fecha y es_disponible = true.")
def cu02_excepcion_extra(c):
    u = c.usuario("ExcExtra")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones",
                         {"fecha": dia(5), "horaInicio": "10:00", "horaFin": "12:00", "esDisponible": True})
    esperar(estado == 201 and not b["recurrente"] and b["esDisponible"] is True, f"{estado} {b}")


@caso("CU02-A3", "CU-02", ALTERNATIVO, "Cambiar la disponibilidad con un plan activo ofrece replanificar",
      "Hay un plan activo.",
      ["Cargar una excepción que bloquea un día con sesiones planificadas.",
       "Pedir la replanificación (CU-04) por el cambio de disponibilidad."],
      "El sistema propone un nuevo cronograma sin las sesiones de ese día; no cambia el plan hasta confirmar.")
def cu02_cambio_con_plan(c):
    # Ventana de 3 horas por dia: el plan se reparte en varios dias sin importar a que hora se corra el caso.
    u = c.usuario("CambioDisp")
    c.materia(u)
    c.disponibilidad(u, "18:00", "21:00")
    plan = u.api("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"})[1]
    dia_con_sesiones = sorted({a["fechaInicio"][:10] for a in plan["actividades"]})[1]
    u.api("POST", "/disponibilidad/excepciones",
          {"fecha": dia_con_sesiones, "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False})
    estado, r, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})
    esperar(estado == 200 and len(r["eliminadas"]) > 0, f"no propone quitar las sesiones del día bloqueado ({estado}): {r}")
    esperar(all(a["fechaInicio"][:10] != dia_con_sesiones for a in r["actividades"]), "quedaron sesiones en el día bloqueado")
    estado, activo, _ = u.api("GET", "/planes/activo")
    esperar(len(activo["actividades"]) == len(plan["actividades"]), "el plan cambió sin confirmación")


@caso("CU02-E1", "CU-02", EXCEPCION, "Datos de materia incompletos",
      "—", ["Intentar guardar una materia sin nombre.", "Intentar guardar una con dificultad fuera de rango."],
      "Se rechaza con DATOS_INVALIDOS (400) indicando cada campo y no se guarda nada.")
def cu02_materia_incompleta(c):
    u = c.usuario("Incompleta")
    estado, r, _ = u.api("POST", "/materias", {"nombre": "  ", "dificultad": 3, "unidades": [], "evaluaciones": []})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"sin nombre: {estado} {r}")
    estado, r, _ = u.api("POST", "/materias", {"nombre": "Algo", "dificultad": 9, "unidades": [], "evaluaciones": []})
    esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"dificultad 9: {estado} {r}")
    esperar(u.api("GET", "/materias")[1] == [], "se guardó una materia inválida")


@caso("CU02-E2a", "CU-02", EXCEPCION, "Superposición de bloques recurrentes",
      "Hay un bloque de lunes 18:00 a 21:00.",
      ["Cargar otro bloque del lunes de 20:00 a 22:00."],
      "Se rechaza con SUPERPOSICION_BLOQUE (409) y se conserva solo el bloque original.")
def cu02_superposicion(c):
    u = c.usuario("Superpone")
    u.api("POST", "/disponibilidad", {"diaSemana": 1, "horaInicio": "18:00", "horaFin": "21:00"})
    estado, r, _ = u.api("POST", "/disponibilidad", {"diaSemana": 1, "horaInicio": "20:00", "horaFin": "22:00"})
    esperar(estado == 409 and codigo(r) == "SUPERPOSICION_BLOQUE", f"esperaba 409 y fue {estado}: {r}")
    esperar(len(u.api("GET", "/disponibilidad")[1]) == 1, "se guardó el bloque en conflicto")
    # los bloques contiguos (que se tocan en el borde) no son conflicto
    estado, _, _ = u.api("POST", "/disponibilidad", {"diaSemana": 1, "horaInicio": "21:00", "horaFin": "22:00"})
    esperar(estado == 201, f"un bloque contiguo debería aceptarse ({estado})")


@caso("CU02-A4", "CU-02", ALTERNATIVO, "Horario que cruza la medianoche",
      "Estudiante con sesión iniciada.",
      ["Cargar un bloque recurrente de 23:44 a 00:44 el miércoles.", "Cargar uno de 22:00 a 00:00 el martes.", "Cargar una excepción del 31/12 de 23:00 a 01:00.", "Cargar un bloque de 10:00 a 09:00 (23 horas)."],
      "El primero se guarda en dos bloques (miércoles 23:44-23:59 y jueves 00:00-00:44); «hasta 00:00» es el final del día (22:00-23:59, un solo bloque); la excepción queda en dos fechas consecutivas; el último se rechaza con HORA_INVALIDA (400) y el mensaje de las 12 horas, sin guardar nada.")
def cu02_cruza_medianoche(c):
    u = c.usuario("Medianoche")
    estado, b, _ = u.api("POST", "/disponibilidad", {"diaSemana": 3, "horaInicio": "23:44", "horaFin": "00:44"})
    esperar(estado == 201 and b["diaSemana"] == 3, f"{estado} {b}")
    estado, b, _ = u.api("POST", "/disponibilidad", {"diaSemana": 2, "horaInicio": "22:00", "horaFin": "00:00"})
    esperar(estado == 201 and b["horaFin"][:5] == "23:59", f"{estado} {b}")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones", {"fecha": "2030-12-31", "horaInicio": "23:00", "horaFin": "01:00", "esDisponible": False})
    esperar(estado == 201 and b["fecha"] == "2030-12-31", f"{estado} {b}")
    estado, r, _ = u.api("POST", "/disponibilidad", {"diaSemana": 5, "horaInicio": "10:00", "horaFin": "09:00"})
    esperar(estado == 400 and codigo(r) == "HORA_INVALIDA" and "12 horas" in str(r), f"{estado} {r}")
    _, lista, _ = u.api("GET", "/disponibilidad")
    tramos = sorted((b["diaSemana"] or 0, b["fecha"] or "", b["horaInicio"][:5] + "-" + b["horaFin"][:5]) for b in lista)
    esperado = [(0, "2030-12-31", "23:00-23:59"), (0, "2031-01-01", "00:00-01:00"),
                (2, "", "22:00-23:59"), (3, "", "23:44-23:59"), (4, "", "00:00-00:44")]
    esperar(tramos == esperado, f"{tramos}")


@caso("CU02-A5", "CU-02", ALTERNATIVO, "Tiempo extra que el plan no puede usar: se avisa",
      "Estudiante con sesión iniciada.",
      ["Cargar tiempo extra para mañana.", "Cargar tiempo extra para ayer.", "Bloquear tiempo para ayer."],
      "Para mañana se guarda sin aviso. Para ayer se guarda y la respuesta trae un aviso («ya pasó») porque el plan no lo puede usar; un bloqueo no trae aviso. (El aviso para un tiempo extra dentro de las próximas 2 horas se prueba con reloj fijo en los tests y en el navegador.)")
def cu02_aviso_tiempo_extra(c):
    u = c.usuario("AvisoExtra")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(1), "horaInicio": "10:00", "horaFin": "12:00", "esDisponible": True})
    esperar(estado == 201 and b["aviso"] is None, f"{estado} {b}")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(-1), "horaInicio": "10:00", "horaFin": "12:00", "esDisponible": True})
    esperar(estado == 201 and b["aviso"] and "ya pasó" in b["aviso"], f"{estado} {b}")
    estado, b, _ = u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(-1), "horaInicio": "14:00", "horaFin": "16:00", "esDisponible": False})
    esperar(estado == 201 and b["aviso"] is None, f"{estado} {b}")


@caso("CU02-E2b", "CU-02", EXCEPCION, "Superposición de excepciones y hora de fin inválida",
      "Hay una excepción cargada para una fecha.",
      ["Cargar otra excepción que se superpone en la misma fecha.", "Cargar un bloque de 20:00 a 18:00 (cruzaría la medianoche y duraría 22 horas)."],
      "Se rechazan con SUPERPOSICION_BLOQUE (409) y HORA_INVALIDA (400).")
def cu02_excepcion_conflicto(c):
    u = c.usuario("ExcConf")
    u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(4), "horaInicio": "10:00", "horaFin": "14:00", "esDisponible": True})
    estado, r, _ = u.api("POST", "/disponibilidad/excepciones", {"fecha": dia(4), "horaInicio": "13:00", "horaFin": "15:00", "esDisponible": True})
    esperar(estado == 409 and codigo(r) == "SUPERPOSICION_BLOQUE", f"{estado} {r}")
    estado, r, _ = u.api("POST", "/disponibilidad", {"diaSemana": 2, "horaInicio": "20:00", "horaFin": "18:00"})
    esperar(estado == 400 and codigo(r) == "HORA_INVALIDA", f"{estado} {r}")


@caso("CU02-N3", "CU-02", NORMAL, "Editar, archivar y eliminar una materia",
      "Hay una materia cargada.",
      ["Editar el nombre y el profesor.", "Archivarla.", "Eliminarla."],
      "Los cambios se guardan; la archivada sale del listado por defecto; la eliminada desaparece.")
def cu02_editar_archivar_eliminar(c):
    u = c.usuario("EditMat")
    m = c.materia(u)
    estado, e, _ = u.api("PUT", f"/materias/{m['id']}", {"nombre": "Análisis II", "profesor": "Prof. Gómez", "dificultad": 4,
                                                      "periodo": "2026-2C", "unidades": [], "evaluaciones": []})
    esperar(estado == 200 and e["nombre"] == "Análisis II" and e["profesor"] == "Prof. Gómez", f"{estado} {e}")
    esperar(len(e["unidades"]) == 2, "editar los datos generales no debe perder las unidades")
    estado, a, _ = u.api("PUT", f"/materias/{m['id']}/archivar")
    esperar(estado == 200 and a["archivada"], f"{estado} {a}")
    esperar(u.api("GET", "/materias")[1] == [], "la archivada sigue en el listado por defecto")
    esperar(len(u.api("GET", "/materias?incluirArchivadas=true")[1]) == 1, "no aparece al incluir archivadas")
    estado, _, _ = u.api("DELETE", f"/materias/{m['id']}")
    esperar(estado == 204 and u.api("GET", f"/materias/{m['id']}")[0] == 404, "no se eliminó")


@caso("CU02-N4", "CU-02", NORMAL, "Registrar avance de unidades, notas y cierre de la materia",
      "Hay una materia con unidades y una evaluación.",
      ["Actualizar el progreso de una unidad.", "Cargar la nota de una evaluación.", "Cerrar la materia con la nota final."],
      "Los datos se guardan (alimentan al plan y al dashboard); la materia cerrada queda APROBADA.")
def cu02_progreso_notas(c):
    u = c.usuario("Progreso")
    m = c.materia(u)
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/unidades/{m['unidades'][0]['id']}/progreso", {"progreso": 70})
    esperar(estado == 200 and r["unidades"][0]["progreso"] == 70, f"{estado} {r}")
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/unidades/{m['unidades'][0]['id']}/progreso", {"progreso": 150})
    esperar(estado == 400, f"un progreso de 150% debería rechazarse ({estado})")
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/evaluaciones/{m['evaluaciones'][0]['id']}/nota", {"nota": 8.5})
    esperar(estado == 200 and float(r["evaluaciones"][0]["nota"]) == 8.5, f"{estado} {r}")
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/nota-final", {"notaFinal": 8, "estado": "APROBADA"})
    esperar(estado == 200 and r["estado"] == "APROBADA", f"{estado} {r}")


@caso("CU02-S1", "CU-02", SEGURIDAD, "Un estudiante no ve ni modifica las materias de otro",
      "Dos estudiantes; el primero tiene una materia y un bloque de disponibilidad.",
      ["El segundo intenta leer, editar, archivar y borrar la materia del primero.", "El segundo intenta borrar su bloque."],
      "Todas las operaciones responden 404 (el dato «no existe» para el otro estudiante).")
def cu02_aislamiento(c):
    a = c.usuario("Dueno")
    b = c.usuario("Intruso")
    m = c.materia(a)
    estado, bloque, _ = a.api("POST", "/disponibilidad", {"diaSemana": 1, "horaInicio": "18:00", "horaFin": "21:00"})
    for metodo, ruta, cuerpo in [
        ("GET", f"/materias/{m['id']}", None),
        ("PUT", f"/materias/{m['id']}", {"nombre": "Robada", "dificultad": 1, "unidades": [], "evaluaciones": []}),
        ("PUT", f"/materias/{m['id']}/archivar", None),
        ("DELETE", f"/materias/{m['id']}", None),
        ("DELETE", f"/disponibilidad/{bloque['id']}", None),
    ]:
        estado, r, _ = b.api(metodo, ruta, cuerpo)
        esperar(estado == 404, f"{metodo} {ruta} respondió {estado} en vez de 404")
    esperar(b.api("GET", "/materias")[1] == [] and b.api("GET", "/disponibilidad")[1] == [], "el intruso ve datos ajenos")
    esperar(a.api("GET", f"/materias/{m['id']}")[1]["nombre"] == "Analisis", "la materia del dueño fue alterada")


# ---- Unidades: agregar y eliminar (pantalla de la materia) -----------------------------

PDF_MINIMO = b"%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n"


def _subir_material(u, materia_id, unidad_id, titulo):
    from cliente import multipart
    cuerpo, cab = multipart({"materiaId": materia_id, "unidadId": unidad_id, "tipo": "ARCHIVO", "titulo": titulo},
                            ("archivo", titulo + ".pdf", PDF_MINIMO, "application/pdf"))
    estado, r, _ = llamar("POST", "/materiales", cuerpo, u.token, cab)
    esperar(estado == 201, f"no se pudo subir el material de prueba ({estado}: {r})")
    return r


@caso("CU02-N5", "CU-02", NORMAL, "Agregar una unidad a una materia ya cargada",
      "Hay una materia con dos unidades.",
      ["Entrar al detalle de la materia y elegir «Agregar unidad».", "Escribir el nombre y confirmar."],
      "La unidad queda al final de la lista (orden 3), con avance 0 %, y se puede actualizar su progreso como las demás.")
def cu02_agregar_unidad(c):
    u = c.usuario("AgregaUni")
    m = c.materia(u)
    estado, r, _ = u.api("POST", f"/materias/{m['id']}/unidades", {"nombre": "  Integrales  "})
    esperar(estado == 201 and len(r["unidades"]) == 3, f"{estado} {r}")
    nueva = r["unidades"][2]
    esperar(nueva["nombre"] == "Integrales" and nueva["orden"] == 3 and nueva["progreso"] == 0 and nueva["id"], f"{nueva}")
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/unidades/{nueva['id']}/progreso", {"progreso": 40})
    esperar(estado == 200 and r["unidades"][2]["progreso"] == 40, "la unidad nueva no admite progreso")
    # una materia sin unidades: la primera queda con orden 1
    v = c.usuario("AgregaUni2")
    _, vacia, _ = v.api("POST", "/materias", {"nombre": "Vacia", "dificultad": 2, "unidades": [], "evaluaciones": []})
    r = v.api("POST", f"/materias/{vacia['id']}/unidades", {"nombre": "Primera"})[1]
    esperar(r["unidades"][0]["orden"] == 1, f"{r['unidades']}")


@caso("CU02-N6", "CU-02", NORMAL, "Eliminar una unidad elimina su material y las sesiones pendientes del plan",
      "Materia con 3 unidades, un plan activo y material asociado a la unidad 2 (y otro a la unidad 1).",
      ["Editar la unidad 2 y elegir «Eliminar unidad».", "Confirmar el aviso (que informa que se elimina también su material)."],
      "La unidad desaparece y las demás se renumeran (1, 2); se borra el material de esa unidad y su archivo del disco, pero no el de las otras; "
      "las sesiones pendientes del plan para esa unidad se quitan y las ya registradas se conservan sin la unidad.")
def cu02_eliminar_unidad(c):
    u = c.usuario("EliminaUni")
    m = c.materia(u, unidades=("Limites", "Derivadas", "Integrales"))
    c.disponibilidad(u)
    estado, plan, _ = u.api("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 201, f"{estado}")
    u1, u2, u3 = [x["id"] for x in m["unidades"]]
    de_u2 = [a for a in plan["actividades"] if a["unidadId"] == u2]
    esperar(len(de_u2) >= 2, "el plan debería tener sesiones de la unidad 2")
    # una sesion de la unidad 2 queda CUMPLIDA (historial) y el resto pendiente
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "actividadId": de_u2[0]["id"]})
    sql(f"update sesion_estudio set fecha_inicio = fecha_inicio - interval '30 minutes' where id = {s['id']}")
    u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})
    mat1 = _subir_material(u, m["id"], u1, "De la unidad 1")
    mat2 = _subir_material(u, m["id"], u2, "De la unidad 2")
    esperar(len(list((carpeta_uploads() / str(u.id) / str(m["id"])).glob("*.pdf"))) == 2, "no están los 2 archivos")

    estado, r, _ = u.api("DELETE", f"/materias/{m['id']}/unidades/{u2}")
    esperar(estado == 200, f"{estado} {r}")
    esperar([x["nombre"] for x in r["unidades"]] == ["Limites", "Integrales"], f"{[x['nombre'] for x in r['unidades']]}")
    esperar([x["orden"] for x in r["unidades"]] == [1, 2], "las unidades no se renumeraron")
    # material
    titulos = [x["titulo"] for x in u.api("GET", f"/materiales?materiaId={m['id']}")[1]]
    esperar(titulos == ["De la unidad 1"], f"el material de la unidad borrada sigue: {titulos}")
    esperar(len(list((carpeta_uploads() / str(u.id) / str(m["id"])).glob("*.pdf"))) == 1, "el archivo de la unidad borrada sigue en el disco")
    # plan
    activo = u.api("GET", "/planes/activo")[1]
    esperar(not [a for a in activo["actividades"] if a["unidadId"] == u2], "quedaron actividades de la unidad borrada")
    esperar(not [a for a in activo["actividades"] if a["unidadId"] is None and a["estado"] == "PENDIENTE"], "una pendiente quedó sin unidad")
    historica = next(a for a in activo["actividades"] if a["id"] == de_u2[0]["id"])
    esperar(historica["estado"] == "CUMPLIDA" and historica["unidadId"] is None, f"la sesión ya cumplida debía conservarse sin unidad: {historica}")
    # el plan sigue siendo usable
    esperar(u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_DISPONIBILIDAD"})[0] == 200, "no se puede replanificar después de borrar la unidad")


@caso("CU02-E3", "CU-02", EXCEPCION, "Unidades con datos inválidos o inexistentes",
      "Hay una materia con unidades.",
      ["Agregar una unidad sin nombre o con un nombre de más de 150 caracteres.", "Eliminar una unidad que no existe."],
      "Se rechazan con DATOS_INVALIDOS (400) y UNIDAD_NO_ENCONTRADA (404); no se modifica nada.")
def cu02_unidad_invalida(c):
    u = c.usuario("UniInvalida")
    m = c.materia(u)
    for nombre in ("   ", "x" * 151):
        estado, r, _ = u.api("POST", f"/materias/{m['id']}/unidades", {"nombre": nombre})
        esperar(estado == 400 and codigo(r) == "DATOS_INVALIDOS", f"nombre inválido: {estado} {r}")
    estado, r, _ = u.api("DELETE", f"/materias/{m['id']}/unidades/999999")
    esperar(estado == 404 and codigo(r) == "UNIDAD_NO_ENCONTRADA", f"{estado} {r}")
    esperar(len(u.api("GET", f"/materias/{m['id']}")[1]["unidades"]) == 2, "se modificó la materia")


@caso("CU02-S2", "CU-02", SEGURIDAD, "Un estudiante no agrega ni elimina unidades de la materia de otro",
      "Un estudiante tiene una materia con material en una unidad.",
      ["Otro estudiante intenta agregarle una unidad y eliminar una de sus unidades."],
      "Responde 404 en ambos casos y la materia y su material quedan intactos.")
def cu02_unidades_ajenas(c):
    a = c.usuario("UniDueno")
    m = c.materia(a)
    _subir_material(a, m["id"], m["unidades"][0]["id"], "Privado")
    b = c.usuario("UniIntruso")
    estado, _, _ = b.api("POST", f"/materias/{m['id']}/unidades", {"nombre": "Intrusa"})
    esperar(estado == 404, f"agregar en materia ajena respondió {estado}")
    estado, _, _ = b.api("DELETE", f"/materias/{m['id']}/unidades/{m['unidades'][0]['id']}")
    esperar(estado == 404, f"eliminar unidad ajena respondió {estado}")
    esperar(len(a.api("GET", f"/materias/{m['id']}")[1]["unidades"]) == 2 and len(a.api("GET", "/materiales")[1]) == 1, "se alteraron los datos del dueño")


# ---- Evaluaciones: cambiar la fecha y eliminar (pantalla de la materia) -------------------

def _materia_con_dos_evaluaciones(c, nombre):
    """Materia con 2 unidades y dos evaluaciones (un parcial cerca y un final lejos) y un plan activo."""
    u = c.usuario(nombre)
    estado, m, _ = u.api("POST", "/materias", {
        "nombre": "Fisica", "dificultad": 3, "periodo": "2026-2C",
        "unidades": [{"nombre": "Cinematica", "orden": 1}, {"nombre": "Dinamica", "orden": 2}],
        "evaluaciones": [{"tipo": "PARCIAL", "titulo": "Parcial", "fecha": dia(10), "peso": 8},
                         {"tipo": "FINAL", "titulo": "Final", "fecha": dia(40), "peso": 10}]})
    esperar(estado == 201, f"{estado} {m}")
    # ventana de 3 horas por dia: el plan se reparte en varios dias sin importar a que hora se corra el caso
    c.disponibilidad(u, "18:00", "21:00")
    estado, plan, _ = u.api("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"})
    esperar(estado == 201, f"{estado} {plan}")
    return u, m, plan


@caso("CU02-N7", "CU-02", NORMAL, "Cambiar la fecha de una evaluación",
      "Materia con un parcial y un final, y un plan activo armado con la fecha del parcial.",
      ["Editar la fecha del parcial a una más cercana.", "Pedir recalcular el plan (el aviso lo ofrece)."],
      "La fecha se guarda (y solo la de esa evaluación); el plan no cambia solo, pero al recalcular se adapta a la nueva fecha e informa si ya no alcanza el tiempo.")
def cu02_cambiar_fecha_evaluacion(c):
    u, m, plan = _materia_con_dos_evaluaciones(c, "FechaEval")
    parcial, final = m["evaluaciones"]
    nueva = dia(2)
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/evaluaciones/{parcial['id']}/fecha", {"fecha": nueva})
    esperar(estado == 200, f"{estado} {r}")
    fechas = {e["titulo"]: e["fecha"] for e in r["evaluaciones"]}
    esperar(fechas == {"Parcial": nueva, "Final": dia(40)}, f"{fechas}")
    activo = u.api("GET", "/planes/activo")[1]
    esperar(len(activo["actividades"]) == len(plan["actividades"]), "el plan cambió solo al editar la fecha")
    estado, rep, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_EVALUACION"})
    esperar(estado == 200 and len(rep["sobrecargas"]) >= 1, f"con el parcial en 2 días ya no alcanza el tiempo: {estado} {rep.get('sobrecargas')}")
    esperar(all(a["fechaInicio"][:10] < nueva for a in rep["actividades"] if a["evaluacionId"] == parcial["id"]), "hay estudio planificado después del nuevo parcial")


@caso("CU02-N8", "CU-02", NORMAL, "Eliminar una evaluación quita del plan las sesiones pendientes para prepararla",
      "Materia con un parcial y un final, un plan activo y una sesión ya cumplida para el parcial.",
      ["Eliminar el parcial y confirmar el aviso."],
      "La evaluación desaparece (el final se conserva); las sesiones pendientes del plan para el parcial se quitan y la ya cumplida queda en el historial sin evaluación; al recalcular el plan pasa a prepararse el final.")
def cu02_eliminar_evaluacion(c):
    u, m, plan = _materia_con_dos_evaluaciones(c, "BorraEval")
    parcial, final = m["evaluaciones"]
    de_parcial = [a for a in plan["actividades"] if a["evaluacionId"] == parcial["id"]]
    esperar(len(de_parcial) >= 2, "el plan debería preparar el parcial")
    _, s, _ = u.api("POST", "/sesiones/iniciar", {"modo": "ESTUDIO", "actividadId": de_parcial[0]["id"]})
    sql(f"update sesion_estudio set fecha_inicio = fecha_inicio - interval '30 minutes' where id = {s['id']}")
    u.api("PUT", f"/sesiones/{s['id']}/finalizar", {})

    estado, r, _ = u.api("DELETE", f"/materias/{m['id']}/evaluaciones/{parcial['id']}")
    esperar(estado == 200 and [e["titulo"] for e in r["evaluaciones"]] == ["Final"], f"{estado} {r}")
    activo = u.api("GET", "/planes/activo")[1]
    esperar(not [a for a in activo["actividades"] if a["evaluacionId"] == parcial["id"]], "quedaron actividades del parcial borrado")
    esperar(not [a for a in activo["actividades"] if a["evaluacionId"] is None and a["estado"] == "PENDIENTE"], "una pendiente quedó sin evaluación")
    historica = next(a for a in activo["actividades"] if a["id"] == de_parcial[0]["id"])
    esperar(historica["estado"] == "CUMPLIDA" and historica["evaluacionId"] is None, f"la cumplida debía conservarse sin evaluación: {historica}")
    estado, rep, _ = u.api("POST", "/planes/eventos", {"tipo": "CAMBIO_EVALUACION"})
    esperar(estado == 200 and rep["agregadas"] and all(a["evaluacionId"] == final["id"] for a in rep["agregadas"]), f"al recalcular debería prepararse el final: {estado}")


@caso("CU02-E4", "CU-02", EXCEPCION, "Evaluaciones: fecha inválida o evaluación inexistente",
      "Materia con evaluaciones.",
      ["Cambiar la fecha sin indicar una fecha o con una mal escrita.", "Cambiar la fecha o eliminar una evaluación que no existe."],
      "Se rechaza con DATOS_INVALIDOS (400) o EVALUACION_NO_ENCONTRADA (404) y no se modifica nada.")
def cu02_evaluacion_invalida(c):
    u, m, _ = _materia_con_dos_evaluaciones(c, "EvalInvalida")
    ev = m["evaluaciones"][0]
    for cuerpo in ({}, {"fecha": None}, {"fecha": "mañana"}):
        estado, r, _ = u.api("PUT", f"/materias/{m['id']}/evaluaciones/{ev['id']}/fecha", cuerpo)
        esperar(estado == 400, f"{cuerpo} -> {estado} {r}")
    estado, r, _ = u.api("PUT", f"/materias/{m['id']}/evaluaciones/999999/fecha", {"fecha": dia(5)})
    esperar(estado == 404 and codigo(r) == "EVALUACION_NO_ENCONTRADA", f"{estado} {r}")
    estado, r, _ = u.api("DELETE", f"/materias/{m['id']}/evaluaciones/999999")
    esperar(estado == 404 and codigo(r) == "EVALUACION_NO_ENCONTRADA", f"{estado} {r}")
    esperar(u.api("GET", f"/materias/{m['id']}")[1]["evaluaciones"][0]["fecha"] == ev["fecha"], "se modificó la fecha")


@caso("CU02-S3", "CU-02", SEGURIDAD, "Un estudiante no cambia ni elimina las evaluaciones de otro",
      "Un estudiante tiene una materia con evaluaciones.",
      ["Otro estudiante intenta cambiar la fecha y eliminar una de sus evaluaciones."],
      "Responde 404 en ambos casos y las evaluaciones quedan intactas.")
def cu02_evaluaciones_ajenas(c):
    a, m, _ = _materia_con_dos_evaluaciones(c, "EvalDueno")
    b = c.usuario("EvalIntruso")
    ev = m["evaluaciones"][0]
    estado, _, _ = b.api("PUT", f"/materias/{m['id']}/evaluaciones/{ev['id']}/fecha", {"fecha": dia(1)})
    esperar(estado == 404, f"cambiar fecha ajena respondió {estado}")
    estado, _, _ = b.api("DELETE", f"/materias/{m['id']}/evaluaciones/{ev['id']}")
    esperar(estado == 404, f"eliminar evaluación ajena respondió {estado}")
    esperar([e["fecha"] for e in a.api("GET", f"/materias/{m['id']}")[1]["evaluaciones"]] == [dia(10), dia(40)], "se alteraron las evaluaciones del dueño")
