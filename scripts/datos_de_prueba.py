"""
Crea (o recrea) un usuario de prueba con datos realistas para probar SAAP a mano.

Uso, con el backend y Docker levantados:
    python scripts/datos_de_prueba.py

Que crea (todo por la API, salvo el historial viejo del plan, que va directo a la base):
  - un usuario: estudiante.prueba@mail.com / Prueba2026!
  - 5 materias en curso, con unidades (con distinto progreso) y evaluaciones,
    algunas ya rendidas con nota y otras por venir
  - 5 materias del cuatrimestre anterior, finalizadas y aprobadas (todas las unidades al 100 %,
    evaluaciones rendidas con nota y nota final); no entran en el plan
  - disponibilidad semanal y una excepcion
  - un plan de estudio activo (calculado por el motor), creado hace 6 dias, con una replanificacion
    manual en su historial (hace 5 dias) y actividades de los ultimos 3 dias: unas cumplidas (con su
    sesion de estudio vinculada) y otras vencidas sin cumplir. Con eso la replanificacion automatica
    queda lista para dispararse en la demo (ver "Ensayo de la demo" mas abajo)
  - un plan anterior (reemplazado) con actividades de las ultimas semanas, cumplidas
    y no cumplidas, para que el dashboard muestre el cumplimiento
  - unas 30 sesiones de estudio en las ultimas 5 semanas, con valoraciones
  - alertas del agente de seguimiento (un desvio simulado: sesiones del plan vencidas sin marcar)
  - material de estudio: PDFs, 4 apuntes de texto (los que el asistente usa para explicar temas, RAG), una imagen, un video y enlaces, asociados a materias y unidades
  - corpus de conocimiento: 3 de los 4 apuntes de texto se agregan al corpus llamando a la API (POST /api/materiales/{id}/indexar),
    para que el asistente (tambien el simulado, plan B de la demo) explique temas; el cuarto ("complejidad de algoritmos") queda
    FUERA del corpus a proposito, para mostrar en la demo como se agrega. Hace falta Qdrant levantado (o SAAP_VECTORES=memoria)
    y embeddings disponibles (SAAP_RAG_EMBEDDINGS=simulado, u OpenAI con key); si no, el script avisa y sigue sin corpus

Es el juego de datos de la demo (ver docs/09-guion-de-la-demo.md). Todas las fechas son relativas a
hoy, asi que sirve el dia que se corra.

Ensayo de la demo: la replanificacion automatica se dispara UNA vez (maximo una por dia). Cada vez que
se abre Inicio o Plan, o pasa el chequeo programado de las hh:30, el sistema la consume. Para repetirla
hay que volver a correr este script justo antes.

Variables opcionales (para probar contra una base descartable y no contra la de desarrollo):
SAAP_API_BASE (por defecto http://localhost:8080/api), POSTGRES_DB (saap), MONGO_DB (saap) y
SAAP_UPLOADS_DIR (la carpeta uploads/ del repo).

Si el usuario ya existe, se borra con todos sus datos (tambien su material y su historial del
agente en MongoDB, y sus archivos en uploads/) y se vuelve a crear: se puede correr cuantas
veces haga falta. Solo usa la biblioteca estandar de Python.
"""

import datetime
import json
import os
import shutil
import struct
import subprocess
import sys
import urllib.error
import urllib.request
import uuid
import zlib
from pathlib import Path

BASE = os.environ.get("SAAP_API_BASE", "http://localhost:8080/api")
BASE_POSTGRES = os.environ.get("POSTGRES_DB", "saap")
BASE_MONGO = os.environ.get("MONGO_DB", "saap")
EMAIL = "estudiante.prueba@mail.com"
PASSWORD = "Prueba2026!"
NOMBRE = "Estudiante de Prueba"
CARPETA_UPLOADS = Path(os.environ.get("SAAP_UPLOADS_DIR") or Path(__file__).resolve().parent.parent / "uploads")
# Apuntes de texto para que el asistente pueda explicar temas con el material (RAG, docs/12-plan-rag.md).
CARPETA_APUNTES = Path(__file__).resolve().parent.parent / "pruebas" / "rag" / "material"

# Buenos Aires no tiene horario de verano: siempre es UTC-3.
# SAAP_HOY ("AAAA-MM-DDTHH:MM", hora de Buenos Aires) simula otro "ahora" para probar el escenario en
# cualquier día y hora; hay que levantar el backend con SAAP_RELOJ_FIJO en el mismo momento (en UTC).
_hoy_simulado = os.environ.get("SAAP_HOY")
AHORA = (datetime.datetime.fromisoformat(_hoy_simulado) if _hoy_simulado
         else datetime.datetime.utcnow() - datetime.timedelta(hours=3))
AHORA_UTC = AHORA + datetime.timedelta(hours=3)
HOY = AHORA.date()


def hace(dias):
    """Momento de hace N dias, en UTC, como texto para la base de datos."""
    return (AHORA_UTC - datetime.timedelta(days=dias)).strftime("%Y-%m-%d %H:%M:%S")


def dia(delta):
    """Fecha de hoy +/- delta dias, como texto AAAA-MM-DD."""
    return str(HOY + datetime.timedelta(days=delta))


def llamar(metodo, ruta, cuerpo=None, token=None):
    datos = json.dumps(cuerpo).encode() if cuerpo is not None else None
    req = urllib.request.Request(BASE + ruta, data=datos, method=metodo)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req) as r:
            texto = r.read().decode()
            return json.loads(texto) if texto else None
    except urllib.error.HTTPError as e:
        print(f"ERROR {e.code} en {metodo} {ruta}: {e.read().decode()}")
        sys.exit(1)
    except urllib.error.URLError:
        print("No se pudo conectar con el backend en localhost:8080. Levantalo primero (ver CLAUDE.md).")
        sys.exit(1)


def sql(consulta):
    resultado = subprocess.run(
        ["docker", "exec", "saap-postgres", "psql", "-U", "saap", "-d", BASE_POSTGRES, "-v", "ON_ERROR_STOP=1", "-c", consulta],
        capture_output=True, text=True,
    )
    if resultado.returncode != 0:
        print("ERROR en la base de datos:", resultado.stderr)
        sys.exit(1)


def comando(argumentos):
    resultado = subprocess.run(argumentos, capture_output=True, text=True)
    if resultado.returncode != 0:
        print("ERROR:", resultado.stderr)
        sys.exit(1)
    return resultado.stdout.strip()


def borrar_corpus(usuario_id):
    """Borra de Qdrant los fragmentos del corpus de ese usuario (si Qdrant no esta, no hace nada)."""
    url = os.environ.get("SAAP_QDRANT_URL", "http://localhost:6333").rstrip("/")
    coleccion = os.environ.get("SAAP_QDRANT_COLECCION", "saap_corpus")
    cuerpo = json.dumps({"filter": {"must": [{"key": "usuario_id", "match": {"value": int(usuario_id)}}]}}).encode()
    req = urllib.request.Request(f"{url}/collections/{coleccion}/points/delete?wait=true", data=cuerpo, method="POST",
                                 headers={"Content-Type": "application/json"})
    try:
        urllib.request.urlopen(req, timeout=10).read()
    except (urllib.error.URLError, OSError):
        pass


def borrar_usuario_anterior():
    # El material y el historial del agente viven en MongoDB y los archivos en uploads/:
    # hay que borrarlos antes, mientras todavia se conoce el id del usuario.
    anterior = comando(["docker", "exec", "saap-postgres", "psql", "-U", "saap", "-d", BASE_POSTGRES, "-t", "-A",
                        "-c", f"select id from usuario where email = '{EMAIL}'"])
    if anterior:
        filtro = "{usuario_id: " + anterior + "}"
        comando(["docker", "exec", "saap-mongo", "mongosh", "--quiet", BASE_MONGO, "--eval",
                 f"db.materiales.deleteMany({filtro}); db.conversaciones.deleteMany({filtro})"])
        shutil.rmtree(CARPETA_UPLOADS / anterior, ignore_errors=True)
        borrar_corpus(anterior)
    sql(f"""
    begin;
    create temp table t as select id from usuario where email = '{EMAIL}';
    delete from sesion_estudio where materia_id in (select id from materia where usuario_id in (select id from t));
    delete from alerta where usuario_id in (select id from t);
    delete from plan_estudio where usuario_id in (select id from t);
    delete from bloque_disponibilidad where usuario_id in (select id from t);
    delete from materia where usuario_id in (select id from t);
    delete from usuario where id in (select id from t);
    commit;""")


# ---- Materias: (nombre, profesor, dificultad, [(unidad, progreso)], [(tipo, titulo, dias, peso, nota)])
MATERIAS = [
    ("Análisis Matemático II", "Prof. Gómez", 4,
     [("Límites y continuidad", 100), ("Derivadas", 80), ("Integrales", 45), ("Series", 10), ("Ecuaciones diferenciales", 0)],
     [("PARCIAL", "Primer parcial", -12, 8, 7.5), ("PARCIAL", "Segundo parcial", 14, 9, None), ("FINAL", "Final", 40, 10, None)]),
    ("Física I", "Prof. Ledesma", 3,
     [("Cinemática", 100), ("Dinámica", 70), ("Trabajo y energía", 30), ("Rotación", 0)],
     [("PARCIAL", "Parcial 1", -20, 7, 6), ("PARCIAL", "Parcial 2", 9, 8, None), ("FINAL", "Final", 38, 10, None)]),
    ("Programación II", "Prof. Ferrari", 3,
     [("Programación orientada a objetos", 100), ("Estructuras de datos", 90), ("Algoritmos", 60), ("Patrones de diseño", 20)],
     [("TP", "TP 1", -25, 5, 9), ("PARCIAL", "Parcial", -5, 8, 8), ("ENTREGA", "Entrega del TP final", 20, 6, None),
      ("FINAL", "Final", 45, 10, None)]),
    ("Historia Económica", "Prof. Rivas", 2,
     [("Revolución industrial", 100), ("Argentina agroexportadora", 50), ("Siglo XX", 20)],
     [("PARCIAL", "Parcial", 6, 7, None), ("FINAL", "Final", 35, 10, None)]),
    ("Inglés Técnico", "Prof. Miller", 1,
     [("Unit 1", 100), ("Unit 2", 100), ("Unit 3", 60), ("Unit 4", 0)],
     [("ENTREGA", "Quiz de vocabulario", -8, 3, 9.5), ("PARCIAL", "Parcial", 16, 6, None)]),
]

# ---- Materias del cuatrimestre anterior, ya finalizadas y aprobadas
# (nombre, profesor, dificultad, [unidades], [(tipo, titulo, dias atras, peso, nota)], nota final)
MATERIAS_APROBADAS = [
    ("Álgebra y Geometría Analítica", "Prof. Benítez", 3,
     ["Vectores y matrices", "Sistemas de ecuaciones", "Espacios vectoriales"],
     [("PARCIAL", "Primer parcial", -170, 8, 7), ("PARCIAL", "Segundo parcial", -130, 9, 8), ("FINAL", "Final", -100, 10, 8)], 8),
    ("Introducción a la Programación", "Prof. Castro", 2,
     ["Variables y control de flujo", "Funciones", "Listas y diccionarios"],
     [("TP", "TP integrador", -150, 6, 9), ("PARCIAL", "Parcial", -125, 8, 9), ("FINAL", "Final", -95, 10, 9.5)], 9),
    ("Química General", "Prof. Domínguez", 3,
     ["Estructura atómica", "Enlaces", "Estequiometría"],
     [("PARCIAL", "Parcial", -140, 8, 6), ("FINAL", "Final", -90, 10, 7)], 7),
    ("Sociología", "Prof. Escobar", 1,
     ["Los clásicos", "Estructura social"],
     [("ENTREGA", "Trabajo práctico", -145, 5, 8.5), ("FINAL", "Final", -88, 10, 8)], 8),
    ("Matemática Discreta", "Prof. Fuentes", 4,
     ["Lógica", "Conjuntos y relaciones", "Grafos"],
     [("PARCIAL", "Primer parcial", -160, 8, 6.5), ("PARCIAL", "Segundo parcial", -120, 9, 7.5), ("FINAL", "Final", -92, 10, 7)], 7),
]

# Cuanto estudio cada materia, para repartir las sesiones (indices en MATERIAS).
SESIONES_POR_DIA = [
    # (dias atras, materia, minutos, valoracion, objetivo)
    (34, 0, 90, 4, "Repasar límites"), (33, 4, 45, 3, None), (31, 1, 100, 4, None), (30, 2, 120, 5, "Terminar el TP 1"),
    (28, 0, 110, 4, None), (27, 3, 60, 3, None), (26, 1, 90, 3, "Resolver la guía 2"), (24, 2, 130, 5, None),
    (23, 0, 100, 4, "Derivadas: ejercicios"), (22, 4, 40, 4, None), (21, 1, 120, 4, None), (20, 3, 75, 3, None),
    (19, 2, 100, 4, "Repasar para el parcial"), (17, 0, 140, 5, None), (16, 1, 95, 4, None), (15, 2, 120, 5, "Practicar parcial"),
    (14, 3, 60, 3, None), (13, 0, 105, 4, None), (12, 4, 50, 5, None), (10, 1, 110, 4, "Dinámica: problemas"),
    (9, 2, 90, 4, None), (8, 0, 120, 5, "Integrales por partes"), (7, 3, 70, 3, None), (6, 1, 100, 3, None),
    (5, 2, 85, 4, None), (4, 0, 130, 4, "Integrales: ejercicios"), (3, 4, 45, 4, None), (2, 1, 90, 5, "Trabajo y energía"),
    (1, 3, 80, 4, "Repasar Siglo XX"), (0, 0, 60, 4, None),
]


# La sesion de hace 8 dias (Analisis, "Integrales por partes") se carga con su unidad (Integrales, indice 2).
SESION_CON_UNIDAD = (8, 2)

# Actividades del plan activo en los ultimos 3 dias cerrados, todas posteriores a la replanificacion de hace
# 5 dias: (dias atras, materia, unidad o None, hora de inicio, minutos, estado). Las cumplidas llevan su
# sesion de estudio vinculada. Planificado: 480 min; sin cumplir: 210 min (44 %), mas del 30 % que pide
# el detector de desvio.
ACTIVIDADES_RECIENTES = [
    (3, 0, 2, "17:00", 120, "CUMPLIDA"), (3, 1, 2, "19:30", 60, "CUMPLIDA"),
    (2, 2, None, "17:00", 90, "CUMPLIDA"), (2, 3, 2, "19:00", 60, "PENDIENTE"),
    (1, 0, 2, "17:00", 90, "PENDIENTE"), (1, 2, 3, "19:00", 60, "PENDIENTE"),
]


def cargar_desvio_reciente(plan, materias):
    """Deja el plan activo como si tuviera 6 dias: una replanificacion manual hace 5 dias y despues
    tres dias con actividades cumplidas y vencidas sin cumplir. Va directo a la base porque la API
    no permite crear actividades en el pasado. No hay ninguna replanificacion automatica de hoy."""
    filas = []
    for atras, indice_materia, indice_unidad, hora, minutos, estado in ACTIVIDADES_RECIENTES:
        # Hora local de Buenos Aires -> UTC (+3 h), que es como se guarda.
        local = datetime.datetime.combine(HOY - datetime.timedelta(days=atras), datetime.time.fromisoformat(hora))
        inicio = local + datetime.timedelta(hours=3)
        fin = inicio + datetime.timedelta(minutes=minutos)
        materia = materias[indice_materia]
        unidad = "null::int" if indice_unidad is None else str(materia["unidades"][indice_unidad]["id"])
        # Una cumplida se cierra cuando termina; una pendiente vencida todavia no cambio de estado.
        fecha_estado = f"'{fin}'::timestamp" if estado == "CUMPLIDA" else "null::timestamp"
        filas.append(f"({materia['id']},{unidad},'{inicio}'::timestamp,'{fin}'::timestamp,'{estado}',{fecha_estado})")
    sql(f"""
    begin;
    update plan_estudio set fecha_creacion = '{hace(6)}', fecha_inicio = '{dia(-6)}'
      where id = {plan['id']};
    with r as (
      insert into replanificacion (plan_id, fecha, origen, motivo, detalle, cant_agregadas, cant_quitadas,
                                   cant_sin_cambios, hay_sobrecarga)
      values ({plan['id']}, '{hace(5)}', 'MANUAL', 'CAMBIO_DISPONIBILIDAD', null, 9, 6, 4, false)
      returning id),
    a as (
      insert into actividad_planificada (plan_id, materia_id, unidad_id, fecha_inicio, fecha_fin, prioridad, estado,
                                         replanificacion_id, fecha_estado)
      select {plan['id']}, v.m, v.u, v.i, v.f, 3, v.e, r.id, v.fe
      from r, (values {','.join(filas)}) as v(m, u, i, f, e, fe)
      returning id, materia_id, unidad_id, fecha_inicio, fecha_fin, estado)
    insert into sesion_estudio (materia_id, actividad_id, unidad_id, modo, estado, fecha_inicio, fecha_fin,
                                duracion_minutos, valoracion)
    select materia_id, id, unidad_id, 'ESTUDIO', 'FINALIZADA', fecha_inicio, fecha_fin,
           (extract(epoch from fecha_fin - fecha_inicio) / 60)::int, 4
    from a where estado = 'CUMPLIDA';
    commit;""")
    cumplidas = [a for a in ACTIVIDADES_RECIENTES if a[5] == "CUMPLIDA"]
    print(f"  plan de hace 6 dias, replanificacion manual de hace 5 y {len(ACTIVIDADES_RECIENTES)} actividades "
          f"recientes ({len(cumplidas)} cumplidas con su sesion, {len(ACTIVIDADES_RECIENTES) - len(cumplidas)} sin cumplir)")


# ---- Material de estudio: archivos de ejemplo generados al vuelo ----------------------------

def pdf_simple(titulo, lineas):
    """Un PDF de una pagina con un titulo y unas lineas de texto (sin librerias)."""
    def escapar(texto):
        return texto.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    contenido = ["BT /F1 20 Tf 60 780 Td (" + escapar(titulo) + ") Tj ET"]
    y = 740
    for linea in lineas:
        contenido.append("BT /F1 12 Tf 60 " + str(y) + " Td (" + escapar(linea) + ") Tj ET")
        y -= 22
    flujo = "\n".join(contenido).encode("cp1252", errors="replace")
    objetos = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        b"<< /Length " + str(len(flujo)).encode() + b" >>\nstream\n" + flujo + b"\nendstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
    ]
    salida = bytearray(b"%PDF-1.4\n")
    posiciones = []
    for numero, objeto in enumerate(objetos, start=1):
        posiciones.append(len(salida))
        salida += str(numero).encode() + b" 0 obj\n" + objeto + b"\nendobj\n"
    inicio_xref = len(salida)
    salida += b"xref\n0 " + str(len(objetos) + 1).encode() + b"\n0000000000 65535 f \n"
    for posicion in posiciones:
        salida += str(posicion).zfill(10).encode() + b" 00000 n \n"
    salida += (b"trailer\n<< /Size " + str(len(objetos) + 1).encode() + b" /Root 1 0 R >>\nstartxref\n"
               + str(inicio_xref).encode() + b"\n%%EOF\n")
    return bytes(salida)


def png_degradado(ancho=480, alto=270):
    """Una imagen PNG con un degradado (sin librerias), para mostrar el visor de imagenes."""
    def trozo(tipo, datos):
        cuerpo = tipo + datos
        return struct.pack(">I", len(datos)) + cuerpo + struct.pack(">I", zlib.crc32(cuerpo) & 0xFFFFFFFF)

    filas = bytearray()
    for y in range(alto):
        filas.append(0)  # sin filtro
        for x in range(ancho):
            filas += bytes((60 + x * 120 // ancho, 90 + y * 120 // alto, 220 - x * 80 // ancho))
    return (b"\x89PNG\r\n\x1a\n" + trozo(b"IHDR", struct.pack(">IIBBBBB", ancho, alto, 8, 2, 0, 0, 0))
            + trozo(b"IDAT", zlib.compress(bytes(filas), 9)) + trozo(b"IEND", b""))


def subir_material(token, campos, archivo=None):
    """POST /api/materiales (multipart). archivo = (nombre, bytes, tipo MIME)."""
    limite = "----saap" + uuid.uuid4().hex
    partes = []
    for nombre, valor in campos.items():
        partes.append(f'--{limite}\r\nContent-Disposition: form-data; name="{nombre}"\r\n\r\n{valor}\r\n'.encode())
    if archivo:
        nombre, contenido, tipo = archivo
        partes.append((f'--{limite}\r\nContent-Disposition: form-data; name="archivo"; filename="{nombre}"\r\n'
                       f'Content-Type: {tipo}\r\n\r\n').encode() + contenido + b"\r\n")
    partes.append(f"--{limite}--\r\n".encode())
    req = urllib.request.Request(BASE + "/materiales", data=b"".join(partes), method="POST")
    req.add_header("Content-Type", f"multipart/form-data; boundary={limite}")
    req.add_header("Authorization", "Bearer " + token)
    try:
        return json.loads(urllib.request.urlopen(req).read())
    except urllib.error.HTTPError as e:
        print(f"ERROR {e.code} subiendo material: {e.read().decode()}")
        sys.exit(1)


def agregar_al_corpus(token, material):
    """POST /api/materiales/{id}/indexar: agrega el material al corpus de conocimiento. Devuelve True si quedo EN_CORPUS.
    Un fallo (sin Qdrant, sin key de embeddings...) no corta el script: se avisa y el material queda guardado."""
    req = urllib.request.Request(BASE + f"/materiales/{material['id']}/indexar", data=b"", method="POST")
    req.add_header("Authorization", "Bearer " + token)
    try:
        r = json.loads(urllib.request.urlopen(req, timeout=120).read())
    except urllib.error.HTTPError as e:
        print(f"  AVISO: no se pudo agregar «{material['titulo']}» al corpus ({e.code}): {e.read().decode()[:200]}")
        return False
    if r["indexado"] != "EN_CORPUS":
        print(f"  AVISO: «{material['titulo']}» no quedo en el corpus: {r.get('indexadoMotivo')}")
        return False
    return True


def cargar_material(token, materias):
    """Material de ejemplo: (indice de materia, indice de unidad o None, tipo, titulo, tags, archivo/url)."""
    analisis, fisica, programacion, historia = materias[0], materias[1], materias[2], materias[3]
    ejemplos = [
        (analisis, 2, "ARCHIVO", "Resumen de integrales por partes", "integrales, resumen",
         ("integrales_por_partes.pdf", pdf_simple("Integrales por partes", [
             "Formula: la integral de u dv es igual a u v menos la integral de v du.",
             "Elegir u con la regla LIATE (Logaritmicas, Inversas, Algebraicas, Trigonometricas, Exponenciales).",
             "Ejemplo: la integral de x e^x dx = x e^x - e^x + C."]), "application/pdf")),
        (analisis, 3, "VIDEO", "Clase: series numéricas", "series, clase",
         {"url": "https://www.youtube.com/@3blue1brown", "duracionMin": 38}),
        (analisis, None, "ENLACE", "Calculo integral - Khan Academy", "integrales, practica",
         {"url": "https://es.khanacademy.org/math/integral-calculus"}),
        (fisica, 2, "ARCHIVO", "Guía de problemas: trabajo y energía", "guia, problemas",
         ("guia_trabajo_energia.pdf", pdf_simple("Guia 5: trabajo y energia", [
             "1) Un bloque de 2 kg se desliza 3 m por una rampa sin friccion. Calcular el trabajo del peso.",
             "2) Un resorte de k = 200 N/m se comprime 10 cm. Calcular la energia elastica almacenada.",
             "3) Un auto de 1000 kg pasa de 10 a 20 m/s. Calcular el trabajo neto."]), "application/pdf")),
        (fisica, 1, "ARCHIVO", "Diagrama de cuerpo libre", "dinamica, diagrama",
         ("diagrama_cuerpo_libre.png", png_degradado(), "image/png")),
        (programacion, 3, "ARCHIVO", "Apunte: patrones de diseño", "patrones, apunte",
         ("patrones_de_diseno.pdf", pdf_simple("Patrones de diseno", [
             "Creacionales: Singleton, Factory Method, Builder.",
             "Estructurales: Adapter, Decorator, Facade.",
             "De comportamiento: Observer, Strategy, Command."]), "application/pdf")),
        (programacion, None, "ENLACE", "Documentacion oficial de Java", "java, documentacion",
         {"url": "https://docs.oracle.com/en/java/"}),
        (historia, 2, "ARCHIVO", "Cronología del siglo XX", "cronologia, repaso",
         ("cronologia_siglo_xx.pdf", pdf_simple("Cronologia del siglo XX", [
             "1930: golpe de Estado y comienzo de la Decada Infame.",
             "1946: Peron asume la presidencia.",
             "1976: ultimo golpe de Estado.", "1983: regreso de la democracia."]), "application/pdf")),
    ]
    # Apuntes de texto (RAG): el titulo y las etiquetas no usan la palabra "integrales" para que la
    # busqueda de la demo siga encontrando solo 2 materiales.
    # El ultimo apunte (complejidad de algoritmos) NO se agrega al corpus: sirve para mostrar en la demo
    # como se agrega («Agregar al corpus» en Material) y para probar que un material fuera del corpus no se consulta.
    apuntes = [
        (analisis, 2, "Apunte teórico: método de integración por partes", "integracion_por_partes.txt", True),
        (fisica, 2, "Apunte teórico: trabajo y energía cinética", "trabajo_y_energia.txt", True),
        (programacion, 3, "Apunte teórico: patrones Observer y Strategy", "patrones_observer_strategy.txt", True),
        (programacion, 2, "Apunte teórico: complejidad de algoritmos", "complejidad_algoritmica.txt", False),
    ]
    al_corpus = set()
    for materia, indice_unidad, titulo, nombre, va_al_corpus in apuntes:
        ejemplos.append((materia, indice_unidad, "ARCHIVO", titulo, "teoría, apunte",
                         (nombre, (CARPETA_APUNTES / nombre).read_bytes(), "text/plain")))
        if va_al_corpus:
            al_corpus.add(titulo)
    en_corpus = 0
    for materia, indice_unidad, tipo, titulo, tags, contenido in ejemplos:
        campos = {"materiaId": materia["id"], "tipo": tipo, "titulo": titulo, "tags": tags}
        if indice_unidad is not None:
            campos["unidadId"] = materia["unidades"][indice_unidad]["id"]
        if tipo == "ARCHIVO":
            creado = subir_material(token, campos, contenido)
            # Subir no indexa solo: los apuntes elegidos se agregan al corpus con una llamada aparte.
            if titulo in al_corpus and agregar_al_corpus(token, creado):
                en_corpus += 1
        else:
            campos.update(contenido)
            subir_material(token, campos)
    print(f"  {len(ejemplos)} materiales de estudio (PDFs, 4 apuntes de texto para el asistente, una imagen, un video y enlaces)")
    print(f"  {en_corpus} de {len(al_corpus)} apuntes agregados al corpus de conocimiento (el de complejidad de algoritmos queda afuera a proposito)")


def precargar_alertas(token):
    """Le pide al agente de seguimiento que evalue el desvio simulado (actividades vencidas sin cumplir),
    lo mismo que hace solo cada hora. No genera avisos de replanificacion: eso lo hace la demo."""
    nuevas = llamar("POST", "/alertas/evaluar", None, token)
    print(f"  {len(nuevas)} alertas del agente de seguimiento")


def main():
    sys.stdout.reconfigure(encoding="utf-8")  # que la consola de Windows muestre bien los acentos
    print(f"Preparando el usuario {EMAIL} ...")
    borrar_usuario_anterior()

    sesion = llamar("POST", "/auth/registro", {"nombre": NOMBRE, "email": EMAIL, "password": PASSWORD})
    token, usuario_id = sesion["token"], sesion["usuarioId"]

    # ---- Materias, unidades, progreso y notas
    materias = []
    for nombre, profesor, dificultad, unidades, evaluaciones in MATERIAS:
        creada = llamar("POST", "/materias", {
            "nombre": nombre, "profesor": profesor, "dificultad": dificultad, "periodo": "2026-2C",
            "unidades": [{"nombre": u, "orden": i + 1} for i, (u, _) in enumerate(unidades)],
            "evaluaciones": [{"tipo": t, "titulo": titulo, "fecha": dia(d), "peso": peso} for t, titulo, d, peso, _ in evaluaciones],
        }, token)
        for unidad, (_, progreso) in zip(creada["unidades"], unidades):
            if progreso > 0:
                llamar("PUT", f"/materias/{creada['id']}/unidades/{unidad['id']}/progreso", {"progreso": progreso}, token)
        for evaluacion, (_, _, _, _, nota) in zip(creada["evaluaciones"], evaluaciones):
            if nota is not None:
                llamar("PUT", f"/materias/{creada['id']}/evaluaciones/{evaluacion['id']}/nota", {"nota": nota}, token)
        materias.append(creada)
    print(f"  {len(materias)} materias con sus unidades y evaluaciones")

    # ---- Materias del cuatrimestre anterior: finalizadas y aprobadas
    for nombre, profesor, dificultad, unidades, evaluaciones, nota_final in MATERIAS_APROBADAS:
        creada = llamar("POST", "/materias", {
            "nombre": nombre, "profesor": profesor, "dificultad": dificultad, "periodo": "2026-1C",
            "unidades": [{"nombre": u, "orden": i + 1} for i, u in enumerate(unidades)],
            "evaluaciones": [{"tipo": t, "titulo": titulo, "fecha": dia(d), "peso": peso} for t, titulo, d, peso, _ in evaluaciones],
        }, token)
        for unidad in creada["unidades"]:
            llamar("PUT", f"/materias/{creada['id']}/unidades/{unidad['id']}/progreso", {"progreso": 100}, token)
        for evaluacion, (_, _, _, _, nota) in zip(creada["evaluaciones"], evaluaciones):
            llamar("PUT", f"/materias/{creada['id']}/evaluaciones/{evaluacion['id']}/nota", {"nota": nota}, token)
        llamar("PUT", f"/materias/{creada['id']}/nota-final", {"notaFinal": nota_final, "estado": "APROBADA"}, token)
    print(f"  {len(MATERIAS_APROBADAS)} materias del cuatrimestre anterior, finalizadas y aprobadas")

    # ---- Disponibilidad
    for dia_semana in range(1, 6):
        llamar("POST", "/disponibilidad", {"diaSemana": dia_semana, "horaInicio": "16:00", "horaFin": "22:00"}, token)
    llamar("POST", "/disponibilidad", {"diaSemana": 6, "horaInicio": "09:00", "horaFin": "18:00"}, token)
    llamar("POST", "/disponibilidad", {"diaSemana": 7, "horaInicio": "10:00", "horaFin": "16:00"}, token)
    llamar("POST", "/disponibilidad", {"diaSemana": 7, "horaInicio": "16:00", "horaFin": "18:00", "esDisponible": False}, token)
    llamar("POST", "/disponibilidad/excepciones",
           {"fecha": dia(4), "horaInicio": "00:00", "horaFin": "23:59", "esDisponible": False}, token)
    print("  disponibilidad semanal y una excepcion")

    # ---- Plan activo (lo calcula el motor)
    plan = llamar("POST", "/planes/confirmar", {"tipo": "POR_EXAMEN"}, token)
    print(f"  plan activo con {len(plan['actividades'])} actividades")

    cargar_desvio_reciente(plan, materias)

    # ---- Plan anterior (reemplazado) con actividades de las ultimas semanas
    filas = []
    for atras in range(27, 0, -1):
        fecha = HOY - datetime.timedelta(days=atras)
        if fecha.weekday() >= 5:  # solo de lunes a viernes
            continue
        n = len(filas)
        estado = "CUMPLIDA"
        if n % 7 == 3:
            estado = "NO_CUMPLIDA"
        elif n % 11 == 5:
            estado = "REPROGRAMADA"
        materia_id = materias[n % len(materias)]["id"]
        # 18:00 a 20:00 de Buenos Aires son las 21:00 a 23:00 UTC
        filas.append(f"({materia_id},'{fecha} 21:00','{fecha} 23:00',3,'{estado}')")
    sql(f"""
    with p as (
      insert into plan_estudio (usuario_id, tipo, estado, fecha_creacion, fecha_inicio, fecha_fin,
                                objetivo_horas_diarias, objetivo_horas_semanales)
      values ({usuario_id}, 'POR_EXAMEN', 'REEMPLAZADO', '{hace(28)}',
              '{dia(-27)}', '{dia(-1)}', 1.5, 10.5)
      returning id)
    insert into actividad_planificada (plan_id, materia_id, fecha_inicio, fecha_fin, prioridad, estado)
    select p.id, v.m, v.i::timestamp, v.f::timestamp, v.pr, v.e
    from p, (values {','.join(filas)}) as v(m, i, f, pr, e);""")
    print(f"  plan anterior con {len(filas)} actividades en las ultimas semanas")

    # ---- Sesiones de estudio (registro manual, en la hora local de Buenos Aires)
    for atras, indice_materia, minutos, valoracion, objetivo in SESIONES_POR_DIA:
        inicio = datetime.datetime.combine(HOY - datetime.timedelta(days=atras), datetime.time(18, 0))
        if atras == 0:
            inicio = AHORA - datetime.timedelta(minutes=minutos + 5)  # la de hoy, ya terminada
        cuerpo = {
            "materiaId": materias[indice_materia]["id"], "duracionMinutos": minutos, "valoracion": valoracion,
            "fechaInicio": inicio.strftime("%Y-%m-%dT%H:%M:%S"),
        }
        if (atras, indice_materia) == (SESION_CON_UNIDAD[0], 0):
            cuerpo["unidadId"] = materias[0]["unidades"][SESION_CON_UNIDAD[1]]["id"]
        if objetivo:
            cuerpo["objetivo"] = objetivo
            cuerpo["objetivoCumplido"] = valoracion >= 4
        llamar("POST", "/sesiones/manual", cuerpo, token)
    print(f"  {len(SESIONES_POR_DIA)} sesiones de estudio")

    # ---- Material de estudio y alertas
    cargar_material(token, materias)
    precargar_alertas(token)

    print()
    print("La replanificación automática queda lista para dispararse (una sola vez): abrí Inicio o Plan.")
    print("Listo. Ingresá en http://localhost:5173 con:")
    print(f"  Correo:     {EMAIL}")
    print(f"  Contraseña: {PASSWORD}")
    print(f"  Nombre:     {NOMBRE}")


if __name__ == "__main__":
    main()
