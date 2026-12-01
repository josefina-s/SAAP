"""Ayudas para ejecutar los casos de prueba contra la API real de SAAP (solo biblioteca estandar)."""

import datetime
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

BASE = os.environ.get("SAAP_API_BASE", "http://localhost:8080/api")
RAIZ = Path(__file__).resolve().parent.parent.parent
PREFIJO_EMAIL = "casos"  # los usuarios temporales son casos...@saap.test


class CasoFallido(AssertionError):
    """Un caso de prueba no dio el resultado esperado."""


def esperar(condicion, mensaje):
    if not condicion:
        raise CasoFallido(mensaje)


def hoy_buenos_aires():
    # SAAP_HOY ("AAAA-MM-DDTHH:MM", hora de Buenos Aires) simula otro "hoy": va junto con un backend levantado
    # con SAAP_RELOJ_FIJO en el mismo momento (ver pruebas/matriz_replanificacion.py).
    simulado = os.environ.get("SAAP_HOY")
    if simulado:
        return datetime.datetime.fromisoformat(simulado).date()
    # Buenos Aires no tiene horario de verano: siempre es UTC-3.
    return (datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(hours=3)).date()


def dia(delta):
    """Fecha de hoy +/- delta dias, como AAAA-MM-DD."""
    return str(hoy_buenos_aires() + datetime.timedelta(days=delta))


def llamar(metodo, ruta, cuerpo=None, token=None, cabeceras=None, crudo=False):
    """Devuelve (estado HTTP, cuerpo, cabeceras). El cuerpo es JSON salvo que se pida crudo."""
    datos = cuerpo
    cab = dict(cabeceras or {})
    if isinstance(cuerpo, (dict, list)):
        datos = json.dumps(cuerpo).encode()
        cab["Content-Type"] = "application/json"
    req = urllib.request.Request(BASE + ruta, data=datos, method=metodo, headers=cab)
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req) as r:
            contenido = r.read()
            return r.status, (contenido if crudo else (json.loads(contenido) if contenido else None)), r.headers
    except urllib.error.HTTPError as e:
        contenido = e.read()
        try:
            return e.code, (contenido if crudo else (json.loads(contenido) if contenido else None)), e.headers
        except ValueError:
            return e.code, contenido, e.headers


def multipart(campos, archivo=None):
    """Cuerpo multipart/form-data. archivo = (campo, nombre, bytes, tipo MIME)."""
    limite = "----saap" + uuid.uuid4().hex
    partes = []
    for nombre, valor in campos.items():
        if valor is not None:
            partes.append(f'--{limite}\r\nContent-Disposition: form-data; name="{nombre}"\r\n\r\n{valor}\r\n'.encode())
    if archivo:
        campo, nombre, contenido, tipo = archivo
        partes.append(f'--{limite}\r\nContent-Disposition: form-data; name="{campo}"; filename="{nombre}"\r\n'
                      f'Content-Type: {tipo}\r\n\r\n'.encode() + contenido + b"\r\n")
    partes.append(f"--{limite}--\r\n".encode())
    return b"".join(partes), {"Content-Type": f"multipart/form-data; boundary={limite}"}


def carpeta_uploads():
    """Carpeta donde el backend guarda los archivos (SAAP_UPLOADS_DIR o uploads/ de la raiz del repo)."""
    return Path(os.environ.get("SAAP_UPLOADS_DIR") or RAIZ / "uploads")


def sql(consulta):
    """Ejecuta SQL en el Postgres de Docker y devuelve la salida (sin formato)."""
    r = subprocess.run(["docker", "exec", "saap-postgres", "psql", "-U", "saap", "-d", os.environ.get("POSTGRES_DB", "saap"), "-t", "-A",
                        "-v", "ON_ERROR_STOP=1", "-c", consulta], capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError("Error de SQL: " + r.stderr)
    return r.stdout.strip()


class Usuario:
    def __init__(self, nombre, email, token, id_):
        self.nombre, self.email, self.token, self.id = nombre, email, token, id_

    def api(self, metodo, ruta, cuerpo=None, **extra):
        return llamar(metodo, ruta, cuerpo, self.token, **extra)


class Contexto:
    """Lo que reciben los casos: crear usuarios temporales, datos base y llamadas a la API."""

    def __init__(self):
        self.usuarios = []

    def usuario(self, nombre="Casos"):
        email = f"{PREFIJO_EMAIL}{nombre.lower()}{int(time.time() * 1000)}@saap.test"
        estado, r, _ = llamar("POST", "/auth/registro", {"nombre": nombre, "email": email, "password": "password123"})
        esperar(estado == 201, f"no se pudo registrar un usuario de prueba (estado {estado}: {r})")
        usuario = Usuario(nombre, email, r["token"], r["usuarioId"])
        self.usuarios.append(usuario)
        return usuario

    def materia(self, u, nombre="Analisis", dificultad=3, dias_al_parcial=20, peso=8, unidades=("Limites", "Derivadas")):
        estado, m, _ = u.api("POST", "/materias", {
            "nombre": nombre, "dificultad": dificultad, "periodo": "2026-2C",
            "unidades": [{"nombre": n, "orden": i + 1} for i, n in enumerate(unidades)],
            "evaluaciones": [{"tipo": "PARCIAL", "titulo": f"Parcial de {nombre}", "fecha": dia(dias_al_parcial), "peso": peso}],
        })
        esperar(estado == 201, f"no se pudo crear la materia de prueba ({estado}: {m})")
        return m

    def disponibilidad(self, u, desde="09:00", hasta="21:00", dias=range(1, 8)):
        for d in dias:
            estado, r, _ = u.api("POST", "/disponibilidad", {"diaSemana": d, "horaInicio": desde, "horaFin": hasta})
            esperar(estado == 201, f"no se pudo cargar la disponibilidad ({estado}: {r})")

    def con_datos(self, nombre="Casos"):
        """Usuario con una materia y disponibilidad todos los dias (lo minimo para planificar)."""
        u = self.usuario(nombre)
        m = self.materia(u)
        self.disponibilidad(u)
        return u, m

    def con_plan(self, nombre="Casos", tipo="POR_EXAMEN"):
        u, m = self.con_datos(nombre)
        estado, plan, _ = u.api("POST", "/planes/confirmar", {"tipo": tipo})
        esperar(estado == 201, f"no se pudo confirmar el plan de prueba ({estado}: {plan})")
        return u, m, plan

    def limpiar(self, todos=False):
        """Borra los usuarios temporales con todos sus datos (Postgres, MongoDB y archivos).

        Por defecto solo los de los casos de la API (casos...@saap.test). Con todos=True, cualquier usuario
        @saap.test (los que dejan las pruebas de navegador). Nunca toca otros dominios."""
        patron = "%@saap.test" if todos else f"{PREFIJO_EMAIL}%@saap.test"
        ids = sql(f"select string_agg(id::text, ',') from usuario where email like '{patron}'")
        if not ids:
            return 0
        sql(f"""begin; create temp table t as select id from usuario where id in ({ids});
        delete from alerta where usuario_id in (select id from t);
        delete from sesion_estudio where materia_id in (select id from materia where usuario_id in (select id from t));
        delete from plan_estudio where usuario_id in (select id from t);
        delete from bloque_disponibilidad where usuario_id in (select id from t);
        delete from materia where usuario_id in (select id from t);
        delete from usuario where id in (select id from t); commit;""")
        filtro = "{usuario_id: {$in: [" + ids + "]}}"
        subprocess.run(["docker", "exec", "saap-mongo", "mongosh", "--quiet", os.environ.get("MONGO_DB", "saap"), "--eval",
                        f"db.materiales.deleteMany({filtro}); db.conversaciones.deleteMany({filtro})"], capture_output=True)
        for id_ in ids.split(","):
            shutil.rmtree(carpeta_uploads() / id_, ignore_errors=True)
        _limpiar_corpus(ids.split(","))
        return len(ids.split(","))


def _limpiar_corpus(ids):
    """Borra de Qdrant los fragmentos de esos usuarios (el corpus de conocimiento). Si Qdrant no esta (por ejemplo
    con SAAP_VECTORES=memoria) no hace nada."""
    url = os.environ.get("SAAP_QDRANT_URL", "http://localhost:6333").rstrip("/")
    coleccion = os.environ.get("SAAP_QDRANT_COLECCION", "saap_corpus")
    cuerpo = json.dumps({"filter": {"must": [{"key": "usuario_id", "match": {"any": [int(i) for i in ids]}}]}}).encode()
    req = urllib.request.Request(f"{url}/collections/{coleccion}/points/delete?wait=true", data=cuerpo, method="POST",
                                 headers={"Content-Type": "application/json"})
    try:
        urllib.request.urlopen(req, timeout=10).read()
    except (urllib.error.URLError, OSError):
        pass


def codigo(cuerpo):
    """El codigo de error del cuerpo {codigo, mensaje, detalles}, o None."""
    return cuerpo.get("codigo") if isinstance(cuerpo, dict) else None


def salida(texto=""):
    sys.stdout.write(texto + "\n")


# ---- Archivos de prueba reales (PDF y Word) generados sin librerias, para probar la extraccion local ----

def pdf_con_texto(lineas):
    """Un PDF valido de una pagina con las lineas de texto dadas (sin acentos: usa la fuente Helvetica)."""
    def escapar(texto):
        return texto.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    contenido = []
    y = 780
    for linea in lineas:
        contenido.append("BT /F1 12 Tf 50 " + str(y) + " Td (" + escapar(linea) + ") Tj ET")
        y -= 22
    flujo = "\n".join(contenido).encode("latin-1", errors="replace")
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


def pdf_de_paginas(paginas):
    """Un PDF valido con una pagina por elemento de `paginas`; cada elemento es la lista de lineas de esa pagina
    (una lista vacia es una pagina sin texto, como una pagina que es una imagen). Sin acentos: usa Helvetica."""
    def escapar(texto):
        return texto.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    n = len(paginas)
    # objetos: 1 catalogo, 2 arbol de paginas, luego (pagina, contenido) por cada pagina y al final la fuente
    ids_paginas = [3 + 2 * i for i in range(n)]
    id_fuente = 3 + 2 * n
    objetos = [b"<< /Type /Catalog /Pages 2 0 R >>",
               ("<< /Type /Pages /Kids [" + " ".join(str(i) + " 0 R" for i in ids_paginas) + "] /Count " + str(n) + " >>").encode()]
    for i, lineas in enumerate(paginas):
        contenido = []
        y = 780
        for linea in lineas:
            contenido.append("BT /F1 12 Tf 50 " + str(y) + " Td (" + escapar(linea) + ") Tj ET")
            y -= 22
        flujo = "\n".join(contenido).encode("latin-1", errors="replace")
        objetos.append(("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents " + str(ids_paginas[i] + 1)
                        + " 0 R /Resources << /Font << /F1 " + str(id_fuente) + " 0 R >> >> >>").encode())
        objetos.append(b"<< /Length " + str(len(flujo)).encode() + b" >>\nstream\n" + flujo + b"\nendstream")
    objetos.append(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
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


def docx_con_texto(parrafos, tabla=None):
    """Un .docx valido (un zip con el XML minimo) con los parrafos dados y, si se pasa, una tabla (lista de filas)."""
    import io
    import zipfile
    from xml.sax.saxutils import escape

    cuerpo = "".join("<w:p><w:r><w:t>" + escape(p) + "</w:t></w:r></w:p>" for p in parrafos)
    if tabla:
        filas = "".join(
            "<w:tr>" + "".join("<w:tc><w:p><w:r><w:t>" + escape(celda) + "</w:t></w:r></w:p></w:tc>" for celda in fila) + "</w:tr>"
            for fila in tabla)
        cuerpo += "<w:tbl>" + filas + "</w:tbl>"
    documento = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                 '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>'
                 + cuerpo + "</w:body></w:document>")
    tipos = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
             '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
             '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
             '<Default Extension="xml" ContentType="application/xml"/>'
             '<Override PartName="/word/document.xml" '
             'ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>')
    relaciones = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                  '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                  '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
                  'Target="word/document.xml"/></Relationships>')
    salida = io.BytesIO()
    with zipfile.ZipFile(salida, "w", zipfile.ZIP_DEFLATED) as zip_:
        zip_.writestr("[Content_Types].xml", tipos)
        zip_.writestr("_rels/.rels", relaciones)
        zip_.writestr("word/document.xml", documento)
    return salida.getvalue()
