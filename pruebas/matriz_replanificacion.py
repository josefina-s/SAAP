"""
Prueba el escenario de demo (scripts/datos_de_prueba.py) con el reloj del backend congelado en distintos
dias y horas, y verifica que la replanificacion automatica funcione siempre:

  - la 1.a llamada a POST /api/planes/verificar-desvio da replanificado=true, sin sobrecarga
    (queda una fila AUTOMATICA/DESVIO en el historial y ninguna alerta SOBRECARGA_PLAN);
  - la 2.a llamada da replanificado=false.

Usa SIEMPRE una base descartable (saap_matriz_tmp en el PostgreSQL de Docker y saap_matriz_tmp en MongoDB;
se crean y se borran solas) y un backend propio en el puerto 8099 con SAAP_RELOJ_FIJO. No toca la base de
desarrollo ni el backend del 8080.

Uso (con Docker levantado y el jar construido: cd backend && mvn -q package -DskipTests):
    python pruebas/matriz_replanificacion.py                 # los 7 dias a las 17:15 y el martes a distintas horas
    python pruebas/matriz_replanificacion.py --solo-dias     # solo los 7 dias a las 17:15
    python pruebas/matriz_replanificacion.py --scheduler     # el scheduler real, con el cron acelerado (cada 10 s)

    python pruebas/matriz_replanificacion.py --coordinacion  # los dos schedulers (alertas hh:00 y replanificacion hh:30)

    python pruebas/matriz_replanificacion.py --prioridad     # el caso CU03-N4 de la planilla con el reloj fijo

Con --prioridad se corre el caso CU03-N4 (el plan prioriza la evaluacion mas cercana) con el reloj del backend
fijo y la fecha de la prueba simulada (SAAP_HOY), cada dia de la semana a las 00:30 y a las 20:00 y un martes
a las 23:30, para comprobar que el caso no depende del dia ni de la hora en que se corre.

Con --coordinacion se corre UNA vuelta de cada scheduler por vez, en el orden real de una hora (primero el
seguimiento de alertas de hh:00, despues la replanificacion de hh:30) y en el orden inverso, con el mismo
reloj fijo, y se mira que alertas y replanificaciones quedan. Tambien el borde de medianoche (seguimiento a
las 00:00 y replanificacion a las 00:30 del dia de la demo). Al aplicar una replanificacion, los avisos de
sesiones vencidas y bajo cumplimiento del plan quedan leidos; los demas tipos no se tocan. Tambien el reinicio
del backend: al arrancar no corre nada (el scheduler espera su proxima vuelta) y reiniciar no repite lo hecho.

Con --scheduler no se llama a verificar-desvio: el proceso programado de verdad es el que replanifica. Se
comprueba que dispara solo, que lo hace una sola vez en el dia aunque siga corriendo, que un usuario con el
plan roto (sin unidades ni disponibilidad) no frena a los demas, y que corriendo a la vez que el seguimiento
de alertas no se duplican avisos.

Escribe el resultado en pruebas/resultados/matriz-replanificacion.md.
"""

import datetime
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
BD = "saap_matriz_tmp"
PUERTO = 8099
BASE = f"http://localhost:{PUERTO}/api"
JAR = next((RAIZ / "backend" / "target").glob("saap-backend-*.jar"), None)
UPLOADS = RAIZ / "pruebas" / "resultados" / "uploads_matriz_tmp"
# El lunes 16/11/2026 es la semana de la demo (martes 17/11).
LUNES = datetime.datetime(2026, 11, 16)
NOMBRES = ["lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"]


def docker(*args, **kw):
    return subprocess.run(["docker", "exec", *args], capture_output=True, text=True, **kw)


def psql(consulta, bd=BD):
    r = docker("saap-postgres", "psql", "-U", "saap", "-d", bd, "-t", "-A", "-c", consulta)
    if r.returncode != 0:
        raise RuntimeError(r.stderr)
    return r.stdout.strip()


def llamar(metodo, ruta, cuerpo=None, token=None):
    req = urllib.request.Request(BASE + ruta, data=json.dumps(cuerpo).encode() if cuerpo is not None else None, method=metodo)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req) as r:
        texto = r.read().decode()
        return json.loads(texto) if texto else None


def matar_backend():
    subprocess.run(["powershell", "-NoProfile", "-Command",
                    f"Get-NetTCPConnection -LocalPort {PUERTO} -State Listen -ErrorAction SilentlyContinue | "
                    "ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }"], capture_output=True)
    time.sleep(1)


def levantar_backend(ahora_local, cron_replanificacion="0 0 0 1 1 *", cron_seguimiento="0 0 0 1 1 *", log=None):
    """Backend con el reloj congelado en 'ahora_local' (hora de Buenos Aires)."""
    matar_backend()
    utc = (ahora_local + datetime.timedelta(hours=3)).strftime("%Y-%m-%dT%H:%M:%SZ")
    entorno = dict(os.environ, POSTGRES_DB=BD, MONGO_URI=f"mongodb://localhost:27017/{BD}", SERVER_PORT=str(PUERTO),
                   SAAP_UPLOADS_DIR=str(UPLOADS), SAAP_RELOJ_FIJO=utc, SAAP_JWT_SECRET="clave-descartable-de-la-matriz-0123456789",
                   SAAP_AGENTE_PROVEEDOR="simulado",
                   # los procesos programados no deben correr solos durante la prueba
                   SAAP_REPLANIFICACION_CRON=cron_replanificacion, SAAP_SEGUIMIENTO_CRON=cron_seguimiento)
    proceso = subprocess.Popen(["java", "-jar", str(JAR)], env=entorno, cwd=RAIZ / "backend",
                               stdout=log or subprocess.DEVNULL, stderr=subprocess.STDOUT if log else subprocess.DEVNULL)
    for _ in range(90):
        try:
            llamar("GET", "/health")
            return proceso
        except (urllib.error.URLError, ConnectionError, urllib.error.HTTPError):
            time.sleep(1)
    raise RuntimeError("el backend no levantó")


def correr(ahora_local):
    levantar_backend(ahora_local)
    entorno = dict(os.environ, SAAP_API_BASE=BASE, POSTGRES_DB=BD, MONGO_DB=BD, SAAP_UPLOADS_DIR=str(UPLOADS),
                   SAAP_HOY=ahora_local.strftime("%Y-%m-%dT%H:%M"), PYTHONIOENCODING="utf-8")
    sembrado = subprocess.run([sys.executable, str(RAIZ / "scripts" / "datos_de_prueba.py")], env=entorno,
                              capture_output=True, text=True, encoding="utf-8")
    if sembrado.returncode != 0 or "ERROR" in sembrado.stdout:
        return {"error": (sembrado.stdout + sembrado.stderr)[-300:]}
    token = llamar("POST", "/auth/login", {"email": "estudiante.prueba@mail.com", "password": "Prueba2026!"})["token"]
    primera = llamar("POST", "/planes/verificar-desvio", None, token)
    segunda = llamar("POST", "/planes/verificar-desvio", None, token)
    automaticas = int(psql("select count(*) from replanificacion where origen = 'AUTOMATICA' and motivo = 'DESVIO'"))
    sobrecarga = int(psql("select count(*) from alerta where clave = 'SOBRECARGA_PLAN'"))
    if sobrecarga:
        mensaje = psql("select mensaje from alerta where clave = 'SOBRECARGA_PLAN' limit 1")
        primera = dict(primera, resumen=mensaje[mensaje.find("faltan"):mensaje.find("No lo")])
    return {"primera": primera["replanificado"], "segunda": segunda["replanificado"], "resumen": primera.get("resumen"),
            "automaticas": automaticas, "sobrecarga": sobrecarga,
            "ok": primera["replanificado"] and not segunda["replanificado"] and automaticas == 1 and sobrecarga == 0}


def usuario_roto():
    """Un usuario con plan ACTIVO y dos actividades vencidas (el detector dispara) pero sin unidades ni
    disponibilidad: recalcular su plan falla. Se crea ANTES que el de la demo para que el scheduler lo
    recorra primero."""
    sesion = llamar("POST", "/auth/registro", {"nombre": "Plan Roto", "email": "plan.roto@saap.test", "password": "clave1234"})
    token, usuario_id = sesion["token"], sesion["usuarioId"]
    materia = llamar("POST", "/materias", {"nombre": "Sin unidades", "dificultad": 3}, token)
    ayer = (LUNES + datetime.timedelta(days=1, hours=17, minutes=15) - datetime.timedelta(days=1))
    psql(f"""begin;
    with p as (insert into plan_estudio (usuario_id, tipo, estado, fecha_creacion, fecha_inicio, fecha_fin, objetivo_horas_diarias, objetivo_horas_semanales)
               values ({usuario_id}, 'POR_EXAMEN', 'ACTIVO', '{ayer - datetime.timedelta(days=6)}', '{(ayer - datetime.timedelta(days=6)).date()}', '{(ayer + datetime.timedelta(days=9)).date()}', 1.5, 10.5)
               returning id)
    insert into actividad_planificada (plan_id, materia_id, fecha_inicio, fecha_fin, prioridad, estado)
    select p.id, {materia['id']}, v.i::timestamp, v.f::timestamp, 3, 'PENDIENTE'
    from p, (values ('{(ayer + datetime.timedelta(hours=1)).strftime('%Y-%m-%d %H:%M')}', '{(ayer + datetime.timedelta(hours=3)).strftime('%Y-%m-%d %H:%M')}'),
                    ('{(ayer + datetime.timedelta(hours=4)).strftime('%Y-%m-%d %H:%M')}', '{(ayer + datetime.timedelta(hours=6)).strftime('%Y-%m-%d %H:%M')}')) as v(i, f);
    commit;""")


def probar_scheduler():
    """El scheduler real, con el reloj en el martes 17/11 a las 17:15 y el cron cada 10 segundos."""
    ahora = LUNES + datetime.timedelta(days=1, hours=17, minutes=15)
    UPLOADS.mkdir(parents=True, exist_ok=True)
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"CREATE DATABASE {BD}")
    registro = RAIZ / "pruebas" / "resultados" / "scheduler-replanificacion.log"
    comprobaciones = []

    def verificar(descripcion, condicion, detalle=""):
        comprobaciones.append((descripcion, bool(condicion)))
        print(f"  [{'OK  ' if condicion else 'FALLA'}] {descripcion} {detalle}")

    try:
        # 1. el backend arranca con los cron apagados para poder preparar los datos sin que corran solos
        levantar_backend(ahora)
        usuario_roto()
        entorno = dict(os.environ, SAAP_API_BASE=BASE, POSTGRES_DB=BD, MONGO_DB=BD, SAAP_UPLOADS_DIR=str(UPLOADS),
                       SAAP_HOY=ahora.strftime("%Y-%m-%dT%H:%M"), PYTHONIOENCODING="utf-8")
        sembrado = subprocess.run([sys.executable, str(RAIZ / "scripts" / "datos_de_prueba.py")], env=entorno,
                                  capture_output=True, text=True, encoding="utf-8")
        verificar("se cargaron los datos de demo", sembrado.returncode == 0)
        verificar("antes de arrancar el scheduler no hay replanificaciones automaticas",
                  psql("select count(*) from replanificacion where origen = 'AUTOMATICA'") == "0")

        # 2. se reinicia con los dos procesos programados corriendo cada 10 s (desfasados 5 s entre si)
        with open(registro, "w", encoding="utf-8") as log:
            levantar_backend(ahora, cron_replanificacion="5/10 * * * * *", cron_seguimiento="0/10 * * * * *", log=log)
            time.sleep(45)  # varias vueltas de cada proceso, sin llamar a ningun endpoint de verificacion
            matar_backend()
        texto = registro.read_text(encoding="utf-8", errors="replace")
        vueltas = texto.count("Replanificacion automatica:")
        verificar("el scheduler de replanificacion corrio varias veces solo", vueltas >= 3, f"({vueltas} vueltas)")
        verificar("replanifico exactamente una vez al usuario de la demo (maximo una por dia)",
                  psql("select count(*) from replanificacion where origen = 'AUTOMATICA' and motivo = 'DESVIO'") == "1")
        verificar("dejo la alerta de la replanificacion automatica, una sola",
                  psql("select count(*) from alerta where clave = 'REPLANIFICACION_AUTOMATICA'") == "1")
        verificar("sin alerta de sobrecarga", psql("select count(*) from alerta where clave = 'SOBRECARGA_PLAN'") == "0")
        verificar("el usuario con el plan roto fallo (o no cambio) sin frenar a los demas: se registro el aviso",
                  "No se pudo verificar el desvio del plan del usuario" in texto or
                  psql("select count(*) from replanificacion r join plan_estudio p on p.id = r.plan_id join usuario u on u.id = p.usuario_id where u.email = 'plan.roto@saap.test'") == "0")
        verificar("el plan roto sigue sin replanificaciones", psql(
            "select count(*) from replanificacion r join plan_estudio p on p.id = r.plan_id join usuario u on u.id = p.usuario_id where u.email = 'plan.roto@saap.test'") == "0")
        duplicadas = psql("select count(*) from (select clave from alerta group by usuario_id, clave having count(*) > 1) d")
        verificar("con los dos procesos corriendo a la vez no hay alertas duplicadas", duplicadas == "0", f"({duplicadas} claves repetidas)")
        verificar("el plan quedo con actividades nuevas marcadas con la replanificacion",
                  int(psql("select count(*) from actividad_planificada a join replanificacion r on r.id = a.replanificacion_id where r.origen = 'AUTOMATICA'")) > 0)
    finally:
        matar_backend()
        docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
        docker("saap-mongo", "mongosh", "--quiet", BD, "--eval", "db.dropDatabase()")
    print(f"\nRegistro del backend: {registro}")
    sys.exit(0 if all(ok for _, ok in comprobaciones) else 1)


def sembrar(ahora):
    entorno = dict(os.environ, SAAP_API_BASE=BASE, POSTGRES_DB=BD, MONGO_DB=BD, SAAP_UPLOADS_DIR=str(UPLOADS),
                   SAAP_HOY=ahora.strftime("%Y-%m-%dT%H:%M"), PYTHONIOENCODING="utf-8")
    r = subprocess.run([sys.executable, str(RAIZ / "scripts" / "datos_de_prueba.py")], env=entorno,
                       capture_output=True, text=True, encoding="utf-8")
    # El script ya genera 2 alertas por su cuenta: se borran para ver solo lo que hacen los schedulers
    psql("delete from alerta")
    return r.returncode == 0


def una_vuelta(ahora, cual, registro):
    """Levanta el backend con UN solo scheduler a cron rapido, espera a que complete una vuelta y lo baja."""
    marca = "Seguimiento evaluado:" if cual == "seguimiento" else "Replanificacion automatica:"
    cron_s = "*/4 * * * * *" if cual == "seguimiento" else "0 0 0 1 1 *"
    cron_r = "*/4 * * * * *" if cual == "replanificacion" else "0 0 0 1 1 *"
    with open(registro, "w", encoding="utf-8") as log:
        levantar_backend(ahora, cron_replanificacion=cron_r, cron_seguimiento=cron_s, log=log)
        for _ in range(30):
            time.sleep(1)
            if marca in registro.read_text(encoding="utf-8", errors="replace"):
                break
        time.sleep(1)
        matar_backend()
    return registro.read_text(encoding="utf-8", errors="replace").count(marca)


def alertas_por_tipo():
    filas = psql("select split_part(clave, ':', 1) || '=' || count(*) from alerta group by split_part(clave, ':', 1) order by 1")
    return dict(f.split("=") for f in filas.splitlines() if f)


def sin_leer(clave):
    """Cuantas alertas sin leer hay de ese tipo (la clave hasta los dos puntos)."""
    return int(psql(f"select count(*) from alerta where split_part(clave, ':', 1) = '{clave}' and not leida"))


def total_alertas():
    return int(psql("select count(*) from alerta"))


def total_sin_leer():
    return int(psql("select count(*) from alerta where not leida"))


def automaticas():
    return int(psql("select count(*) from replanificacion where origen = 'AUTOMATICA' and motivo = 'DESVIO'"))


def recrear_base():
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"CREATE DATABASE {BD}")
    docker("saap-mongo", "mongosh", "--quiet", BD, "--eval", "db.dropDatabase()")


def probar_coordinacion():
    """El seguimiento (hh:00) y la replanificacion (hh:30) en los dos ordenes posibles."""
    ahora = LUNES + datetime.timedelta(days=1, hours=17, minutes=15)  # martes 17/11 17:15
    UPLOADS.mkdir(parents=True, exist_ok=True)
    registro = RAIZ / "pruebas" / "resultados" / "scheduler-coordinacion.log"
    comprobaciones = []

    def verificar(descripcion, condicion, detalle=""):
        comprobaciones.append((descripcion, bool(condicion)))
        print(f"  [{'OK  ' if condicion else 'FALLA'}] {descripcion} {detalle}")

    try:
        print("== A. Orden de una hora: seguimiento (hh:00) y despues replanificacion (hh:30)")
        recrear_base()
        levantar_backend(ahora)
        verificar("se cargaron los datos de demo", sembrar(ahora))
        matar_backend()
        una_vuelta(ahora, "seguimiento", registro)
        previas = alertas_por_tipo()
        print(f"      alertas tras el seguimiento de hh:00: {previas}")
        verificar("a hh:00 el seguimiento avisa de las sesiones vencidas", previas.get("SESIONES_VENCIDAS") == "1")
        verificar("a hh:00 todavia no hay replanificacion", automaticas() == 0)
        una_vuelta(ahora, "replanificacion", registro)
        tras_replan = alertas_por_tipo()
        print(f"      alertas tras la replanificacion de hh:30: {tras_replan}")
        verificar("a hh:30 se replanifica una vez", automaticas() == 1)
        verificar("a hh:30 queda una sola alerta de replanificacion", tras_replan.get("REPLANIFICACION_AUTOMATICA") == "1")
        verificar("el aviso de sesiones vencidas de hh:00 queda leido (ya se reorganizo)", sin_leer("SESIONES_VENCIDAS") == 0)
        verificar("la alerta de evaluacion proxima NO se toca", sin_leer("EVALUACION_PROXIMA") == 1)
        verificar("en la campana quedan 2 sin leer (evaluacion proxima y replanificacion)", total_sin_leer() == 2, f"({total_sin_leer()})")
        sobran = psql("select count(*) from actividad_planificada a join plan_estudio p on p.id = a.plan_id "
                      "where p.estado = 'ACTIVO' and a.estado = 'PENDIENTE' and a.fecha_fin < '" + (ahora + datetime.timedelta(hours=3)).strftime("%Y-%m-%d %H:%M") + "'")
        verificar("despues de replanificar no queda ninguna sesion pendiente vencida", sobran == "0", f"({sobran})")
        una_vuelta(ahora, "seguimiento", registro)
        siguiente = alertas_por_tipo()
        verificar("a la hora siguiente el seguimiento no repite ni agrega avisos del mismo desvio", siguiente == tras_replan, f"{siguiente}")
        una_vuelta(ahora, "replanificacion", registro)
        verificar("y la replanificacion no vuelve a actuar el mismo dia", automaticas() == 1)

        print("== B. Orden inverso: replanificacion y despues seguimiento")
        recrear_base()
        levantar_backend(ahora)
        verificar("se cargaron los datos de demo", sembrar(ahora))
        matar_backend()
        una_vuelta(ahora, "replanificacion", registro)
        verificar("la replanificacion actua primero", automaticas() == 1)
        una_vuelta(ahora, "seguimiento", registro)
        invertido = alertas_por_tipo()
        print(f"      alertas: {invertido}")
        verificar("el seguimiento NO emite «sesiones vencidas» sobre lo que ya se reorganizo",
                  "SESIONES_VENCIDAS" not in invertido and "BAJO_CUMPLIMIENTO" not in invertido)
        verificar("queda una sola alerta de replanificacion", invertido.get("REPLANIFICACION_AUTOMATICA") == "1")

        print("== C. Los dos en el mismo instante (mismo proceso, cron identico)")
        recrear_base()
        levantar_backend(ahora)
        verificar("se cargaron los datos de demo", sembrar(ahora))
        matar_backend()
        with open(registro, "w", encoding="utf-8") as log:
            levantar_backend(ahora, cron_replanificacion="*/5 * * * * *", cron_seguimiento="*/5 * * * * *", log=log)
            time.sleep(30)
            matar_backend()
        texto = registro.read_text(encoding="utf-8", errors="replace")
        junto = alertas_por_tipo()
        print(f"      alertas: {junto}")
        verificar("hubo varias vueltas de cada uno", texto.count("Seguimiento evaluado:") >= 3 and texto.count("Replanificacion automatica:") >= 3)
        verificar("una sola replanificacion automatica", automaticas() == 1)
        verificar("ninguna alerta repetida", psql("select count(*) from (select clave from alerta group by usuario_id, clave having count(*) > 1) d") == "0")
        verificar("sin errores ni conflictos en el registro", "ERROR" not in texto and "OptimisticLocking" not in texto)

        print("== D. Borde de medianoche: seguimiento a las 00:00 y replanificacion a las 00:30 del martes 17/11")
        medianoche = LUNES + datetime.timedelta(days=1)  # martes 17/11 00:00
        recrear_base()
        levantar_backend(medianoche)
        verificar("se cargaron los datos de demo a las 00:00", sembrar(medianoche))
        matar_backend()
        una_vuelta(medianoche, "seguimiento", registro)
        d0 = alertas_por_tipo()
        print(f"      alertas tras el seguimiento de las 00:00: {d0}")
        verificar("a las 00:00 el seguimiento avisa de las sesiones vencidas", d0.get("SESIONES_VENCIDAS") == "1")
        una_vuelta(medianoche + datetime.timedelta(minutes=30), "replanificacion", registro)
        d1 = alertas_por_tipo()
        print(f"      alertas tras la replanificacion de las 00:30: {d1}")
        verificar("a las 00:30 se replanifica una vez, sin sobrecarga", automaticas() == 1 and "SOBRECARGA_PLAN" not in d1)
        verificar("queda una sola alerta de replanificacion", d1.get("REPLANIFICACION_AUTOMATICA") == "1")
        verificar("el aviso de las 00:00 queda leido", sin_leer("SESIONES_VENCIDAS") == 0)
        una_vuelta(medianoche + datetime.timedelta(hours=1), "seguimiento", registro)
        verificar("a la 01:00 el seguimiento no agrega nada", alertas_por_tipo() == d1, f"{alertas_por_tipo()}")
        una_vuelta(medianoche + datetime.timedelta(hours=1, minutes=30), "replanificacion", registro)
        verificar("a la 01:30 la replanificacion no vuelve a actuar", automaticas() == 1)

        print("== E. Reinicio del backend: no corre nada al arrancar y un reinicio no repite lo ya hecho")
        martes = LUNES + datetime.timedelta(days=1, hours=17, minutes=15)
        recrear_base()
        levantar_backend(martes)
        verificar("se cargaron los datos de demo", sembrar(martes))
        matar_backend()
        with open(registro, "w", encoding="utf-8") as log:
            levantar_backend(martes, log=log)  # los dos cron quedan lejos: solo cuenta lo que pasa al arrancar
            time.sleep(20)
            matar_backend()
        texto = registro.read_text(encoding="utf-8", errors="replace")
        verificar("al arrancar el log dice cuando va a correr cada scheduler",
                  "Replanificacion automatica programada" in texto and "Seguimiento de alertas programado" in texto)
        verificar("al arrancar no corre ninguna vuelta", "Replanificacion automatica:" not in texto and "Seguimiento evaluado:" not in texto)
        verificar("tras arrancar no hay replanificacion ni alertas nuevas", automaticas() == 0 and total_alertas() == 0)
        una_vuelta(martes, "replanificacion", registro)
        antes = (automaticas(), total_alertas())
        verificar("la primera vuelta despues del arranque replanifica una vez", antes[0] == 1)
        una_vuelta(martes + datetime.timedelta(hours=1), "replanificacion", registro)
        una_vuelta(martes + datetime.timedelta(hours=1), "seguimiento", registro)
        verificar("un reinicio mas y otra vuelta no repiten lo hecho (mismo dia)", automaticas() == 1, f"({automaticas()})")
        verificar("tampoco repiten la alerta de la replanificacion ni de nada",
                  sin_leer("REPLANIFICACION_AUTOMATICA") == 1 and
                  psql("select count(*) from (select clave from alerta group by usuario_id, clave having count(*) > 1) d") == "0")
    finally:
        matar_backend()
        docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
        docker("saap-mongo", "mongosh", "--quiet", BD, "--eval", "db.dropDatabase()")
    print(f"\nRegistro del backend: {registro}")
    sys.exit(0 if all(ok for _, ok in comprobaciones) else 1)


def probar_prioridad():
    """El caso CU03-N4 de la planilla de pruebas de la API, con el reloj fijo."""
    escenarios = []
    for d in range(7):
        for h, mi in [(0, 30), (20, 0)]:
            escenarios.append(LUNES + datetime.timedelta(days=d, hours=h, minutes=mi))
    escenarios.append(LUNES + datetime.timedelta(days=1, hours=23, minutes=30))
    UPLOADS.mkdir(parents=True, exist_ok=True)
    recrear_base()
    filas = []
    try:
        for ahora in escenarios:
            levantar_backend(ahora)
            entorno = dict(os.environ, SAAP_API_BASE=BASE, POSTGRES_DB=BD, MONGO_DB=BD, SAAP_UPLOADS_DIR=str(UPLOADS),
                           SAAP_HOY=ahora.strftime("%Y-%m-%dT%H:%M"), PYTHONIOENCODING="utf-8")
            r = subprocess.run([sys.executable, str(RAIZ / "pruebas" / "api" / "ejecutar.py"), "--id", "CU03-N4"], env=entorno,
                               capture_output=True, text=True, encoding="utf-8")
            ok = r.returncode == 0
            nombre = f"{NOMBRES[ahora.weekday()]} {ahora:%d/%m %H:%M}"
            print(f"  [{'OK  ' if ok else 'FALLA'}] {nombre}")
            if not ok:
                print(r.stdout[-300:])
            filas.append((nombre, "✅ OK" if ok else "❌ FALLA"))
    finally:
        matar_backend()
        docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
        docker("saap-mongo", "mongosh", "--quiet", BD, "--eval", "db.dropDatabase()")
    salida = ["| Día y hora simulados (Buenos Aires) | CU03-N4 |", "|---|---|"] + [f"| {n} | {r} |" for n, r in filas]
    destino = RAIZ / "pruebas" / "resultados" / "matriz-prioridad.md"
    destino.write_text("\n".join(salida) + "\n", encoding="utf-8")
    print(f"\nResultado en {destino}")
    sys.exit(0 if all(r.startswith("✅") for _, r in filas) else 1)


def main():
    if "--prioridad" in sys.argv:
        return probar_prioridad()
    if "--coordinacion" in sys.argv:
        return probar_coordinacion()
    if "--scheduler" in sys.argv:
        return probar_scheduler()
    if JAR is None:
        sys.exit("Falta el jar: cd backend && mvn -q package -DskipTests")
    escenarios = [(LUNES + datetime.timedelta(days=i, hours=17, minutes=15)) for i in range(7)]
    if "--solo-dias" not in sys.argv:
        martes = LUNES + datetime.timedelta(days=1)
        escenarios += [martes + datetime.timedelta(hours=h, minutes=m)
                       for h, m in [(0, 5), (8, 0), (12, 0), (15, 0), (19, 0), (20, 30), (22, 0), (23, 45)]]
    UPLOADS.mkdir(parents=True, exist_ok=True)
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
    docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"CREATE DATABASE {BD}")
    filas = []
    try:
        for ahora in escenarios:
            try:
                r = correr(ahora)
            except Exception as ex:  # noqa: BLE001
                r = {"error": str(ex)[:200]}
            nombre = f"{NOMBRES[ahora.weekday()]} {ahora:%d/%m %H:%M}"
            if "error" in r:
                print(f"  [ERROR] {nombre}: {r['error']}")
                filas.append((nombre, "—", "—", "—", "ERROR: " + r["error"].replace("|", "/").replace("\n", " ")))
                continue
            print(f"  [{'OK  ' if r['ok'] else 'FALLA'}] {nombre}: 1.a={r['primera']} 2.a={r['segunda']} sobrecarga={r['sobrecarga']} {r['resumen'] or ''}")
            filas.append((nombre, "sí" if r["primera"] else "no", "no" if not r["segunda"] else "SÍ",
                          "sí" if r["sobrecarga"] else "no", "✅ OK" if r["ok"] else "❌ FALLA"))
    finally:
        matar_backend()
        docker("saap-postgres", "psql", "-U", "saap", "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {BD}")
        docker("saap-mongo", "mongosh", "--quiet", BD, "--eval", "db.dropDatabase()")

    salida = ["| Día y hora simulados (Buenos Aires) | 1.ª llamada: replanificado | 2.ª llamada: replanificado | Sobrecarga | Resultado |",
              "|---|---|---|---|---|"]
    salida += [f"| {n} | {a} | {b} | {c} | {d} |" for n, a, b, c, d in filas]
    destino = RAIZ / "pruebas" / "resultados" / "matriz-replanificacion.md"
    destino.write_text("\n".join(salida) + "\n", encoding="utf-8")
    print(f"\nResultado en {destino}")
    sys.exit(0 if all(f[4].startswith("✅") for f in filas) else 1)


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
