# Arquitectura y API

## Diagrama

```
+----------------------------------------------------------------+
|        EQUIPO LOCAL (desarrollo y defensa de la tesis)         |
|                                                                |
|  +--------------------------------------+                      |
|  |   NAVEGADOR WEB (Chrome / Firefox)   |                      |
|  +--------------------------------------+                      |
|                     |                                          |
|                     | HTTP (localhost:5173 en desarrollo)      |
|                     v                                          |
|  +--------------------------------------+                      |
|  |  FRONTEND - React (SPA)              |                      |
|  |  Pantallas, estado, llamadas REST    |                      |
|  +--------------------------------------+                      |
|                     |                                          |
|                     | API REST / JSON + token JWT              |
|                     v                                          |
|  +----------------------------------------------------------+  |
|  |  BACKEND - Java / Spring Boot (localhost:8080)           |  |
|  |                                                          |  |
|  | +------------------------------------------------------+ |  |
|  | | CAPA API - Controllers REST + Spring Security (JWT)  | |  |
|  | +------------------------------------------------------+ |  |
|  |                            |                             |  |
|  | +------------------------------------------------------+ |  |
|  | | CAPA DE SERVICIOS (logica de negocio)                | |  |
|  | | Usuarios | Academico | Material | Planificacion      | |  |
|  | | Estudio | Metricas | Agente IA                       | |  |
|  | |                                                      | |  |
|  | | +--------------+  +--------------+  +--------------+ | |  |            +------------------+
|  | | | MOTOR DE     |  | SCHEDULER    |  | CLIENTE DE IA|--------- HTTPS -->| API DE KIMI      |
|  | | | PLANIFICACION|  | (seguimiento)|  | (Kimi)       | | |  |            | (Moonshot AI)    |
|  | | +--------------+  +--------------+  +--------------+ | |  |            | servicio externo |
|  | |                                                      | |  |            +------------------+
|  | +------------------------------------------------------+ |  |
|  |                            |                             |  |
|  | +------------------------------------------------------+ |  |
|  | | CAPA DE ACCESO A DATOS                               | |  |
|  | | JPA | Spring Data Mongo | Gestor de archivos         | |  |
|  | +------------------------------------------------------+ |  |
|  |       |                    |                     |       |  |
|  +-------|--------------------|---------------------|-------+  |
|          | JDBC               | Driver Mongo        | Archivos |
|          v                    v                     v          |
| +----------------+    +----------------+    +----------------+ |
| | POSTGRESQL     |    | MONGODB        |    | ARCHIVOS       | |
| | (Docker :5432) |    | (Docker :27017)|    | (carpeta local)| |
| | usuarios, notas|    | materiales,    |    | /uploads/      | |
| | planes, alertas|    | conversaciones |    | materiales     | |
| +----------------+    +----------------+    +----------------+ |
+----------------------------------------------------------------+
```

**Base vectorial (corpus de conocimiento del RAG):** además de las tres cajas de abajo, el backend se conecta por HTTP (API REST, sin librerías nuevas) a **Qdrant** (Docker, `localhost:6333`), donde vive el corpus de conocimiento: los fragmentos de los materiales que el estudiante eligió agregar, con sus vectores. Está detrás de la interfaz `AlmacenVectorial` (`QdrantAlmacenVectorial` y `AlmacenVectorialEnMemoria` para tests y ensayos). Detalle en `12-plan-rag.md`.

## Capas del backend

- **API:** controllers REST, validación de entrada, seguridad (JWT). No contienen lógica de negocio.
- **Servicios:** la lógica de negocio, organizada en los módulos `auth`, `academico`, `material`, `planificacion`, `estudio`, `metricas` y `agente`.
- **Acceso a datos:** repositorios JPA (PostgreSQL), repositorios Spring Data MongoDB y un gestor de archivos para la carpeta de uploads.
- **Componentes especiales:** el **motor de planificación** (cálculo puro, sin IA, testeable de forma aislada), el **scheduler** del agente de seguimiento y el **cliente de IA** (única salida a internet, detrás de la interfaz `AgenteIA`).

## Seguridad

- Contraseñas con BCrypt. Autenticación con JWT en el header `Authorization: Bearer <token>`. El token dura 12 horas. Sin token, o con uno inválido o vencido, la API responde **401** `{codigo: "NO_AUTENTICADO", mensaje, detalles}` (antes era un 403 sin mensaje); el frontend, ante ese 401, cierra la sesión y lleva al login explicando que la sesión venció.
- Todo endpoint salvo `registro` y `login` exige token.
- **Cada consulta se filtra por el usuario autenticado**: un estudiante nunca ve ni modifica datos de otro. Verificar la pertenencia de materias, planes, sesiones, materiales y alertas en cada operación.

## Endpoints (contrato inicial, ajustable)

Todos bajo `/api`, JSON salvo la carga de archivos (multipart).

| Módulo | Método y ruta | CU |
|---|---|---|
| Auth | `POST /auth/registro`, `POST /auth/login` | CU-01 |
| Académico | `POST/GET /materias`, `GET/PUT/DELETE /materias/{id}` (incluye unidades y evaluaciones) | CU-02 |
| Académico | `PUT /materias/{id}/archivar`, `PUT /materias/{id}/nota-final` | CU-02 |
| Académico | `POST /materias/{id}/unidades` (agrega una unidad al final), `DELETE /materias/{id}/unidades/{unidadId}` (la elimina junto con su material y las sesiones pendientes del plan) | CU-02 |
| Académico | `PUT /materias/{id}/unidades/{unidadId}/progreso`, `PUT /materias/{id}/evaluaciones/{evaluacionId}/nota` | CU-02 (alimentan al plan y al dashboard) |
| Académico | `PUT /materias/{id}/evaluaciones/{evaluacionId}/fecha` (cambia la fecha), `DELETE /materias/{id}/evaluaciones/{evaluacionId}` (la elimina junto con las sesiones pendientes del plan que la preparaban) | CU-02 (después hay que replanificar, CU-04) |
| Disponibilidad | `POST/GET /disponibilidad`, `POST /disponibilidad/excepciones`, `DELETE /disponibilidad/{id}` (un horario que cruza la medianoche, p. ej. 23:44 a 00:44, se guarda como dos bloques, uno en cada día; la respuesta trae el del día pedido; «hasta 00:00» es el final del día; si cruzaría la medianoche y dura más de 12 horas se rechaza con `HORA_INVALIDA`) | CU-02 |
| Planificación | `POST /planes/generar`, `POST /planes/confirmar`, `GET /planes/activo` (ver el cuerpo del pedido más abajo) | CU-03 |
| Planificación | `POST /planes/eventos`, `PUT /planes/{id}/actualizar?motivo=` (opcional: DESVIO, SESION_NO_CUMPLIDA, CAMBIO_DISPONIBILIDAD, CAMBIO_EVALUACION o SOLICITUD_USUARIO; devuelve el plan tal como quedó aplicado), `GET /planes/{id}/replanificaciones` (historial del plan, la más reciente primero), `DELETE /planes/{id}` (borrado lógico del plan activo: pasa a DESCARTADO, responde 204), `POST /planes/verificar-desvio` (barrido de vencidas y replanificación automática solo para el usuario autenticado; responde `{replanificado, resumen}`; el frontend lo llama al abrir Inicio y Plan) | CU-04 |
| Planificación | `GET /planes/{id}/progreso` (pantalla «Progreso del plan»; plan propio en cualquier estado, 404 «No se encontró ese plan de estudio» si no es del usuario. Devuelve `{planId, estadoPlan, progreso, replanificaciones, viabilidad, explicacion}`: `explicacion` es `{motivo, consejo}` en palabras simples, armado con reglas fijas (`ExplicadorProgreso`, sin IA; `consejo` es null si el plan no está vigente); `progreso` trae el estado general (`AL_DIA`, `ALGO_ATRASADO`, `ATRASADO` o `SIN_VENCIDAS`, con minutos planificados y realizados, y `estudioFueraDelPlanMinutos`), contadores por estado, avance por materia, serie semanal y las últimas actividades CUMPLIDA/NO_CUMPLIDA; `viabilidad` solo si el plan está ACTIVO. Solo lectura) | Fase C |
| Agente | `PUT /agente/planes/{id}/actualizar` | CU-04 (aplica lo que propuso el chat; origen ASISTENTE en el historial) |
| Agente | `POST /agente/chat`, `GET /agente/historial`, `DELETE /agente/historial` | CU-05 |
| Agente | `GET /agente/resumen?desde=&hasta=` | CU-10 |
| Agente | `GET /agente/estado` (proveedor, si está conectado y el último error) | CU-05, CU-06, CU-10 |
| Alertas | `GET /alertas`, `PUT /alertas/{id}/leida`, `POST /alertas/evaluar` (revisión bajo demanda; el scheduler lo hace solo cada hora) | CU-06 |
| Estudio | `POST /sesiones/iniciar`, `PUT /sesiones/{id}/finalizar`, `PUT /sesiones/{id}/pausar` y `/reanudar` (el tiempo en pausa no cuenta como estudio; 409 `SESION_NO_MODIFICABLE` si ya está en pausa, no lo está o la sesión está cerrada), `PUT /sesiones/{id}/retomar` (deshace una interrupción de hace menos de una hora; 409 si no está interrumpida, pasó más de una hora o ya hay otra sesión en curso), `PUT /sesiones/{id}/valorar`, `POST /sesiones/manual` (materia o `actividadId` del plan, opcional), `GET /sesiones` | CU-07 |
| Material | `POST /materiales` (multipart; **solo guarda**: el material queda `SIN_INDEXAR`; el campo opcional `agregarAlCorpus=true` lo agrega al corpus a continuación, y si eso falla el material se guarda igual), `GET /materiales?materiaId=&unidadId=&q=`, `GET /materiales/{id}/archivo[?descargar=true]`, `DELETE /materiales/{id}` (también borra sus fragmentos del corpus) |
| Corpus | `POST /materiales/{id}/indexar` (agrega el archivo al corpus; idempotente: reemplaza los fragmentos, no los duplica; sirve también para reintentar tras un `ERROR`; 409 `MATERIAL_NO_INDEXABLE` en videos, enlaces y archivos sin texto; 409 `INDEXADO_EN_CURSO` si ya se está indexando), `DELETE /materiales/{id}/indexar` (lo quita del corpus; el archivo y el material se conservan), `GET /corpus` (resumen `{materiales, fragmentos}` del estudiante). Todo filtrado por usuario: un material ajeno responde 404. Si Qdrant no responde, 503 `CORPUS_NO_DISPONIBLE` | CU-08 (RAG, ver `12-plan-rag.md`) |
| Métricas | `GET /dashboard?desde=&hasta=&materiaId=` | CU-09 |

**Cuerpo de `POST /planes/generar` y `POST /planes/confirmar` (CU-03):**

- `tipo` (`POR_EXAMEN` o `APRENDIZAJE`) es obligatorio y rige para todo el plan.
- `alcance`: `AUTOMATICO` (por defecto; entran todas las materias en curso con unidades pendientes) o `PERSONALIZADO` (solo lo que se elige en `materias`).
- Plan personalizado: `"materias": [{"materiaId": 3, "unidadIds": [11, 12], "evaluacionId": 40}, ...]`. Si se omite `unidadIds` entran todos los temas de la materia (una lista vacía es un error). `evaluacionId` es la evaluación para la que se prepara la materia (solo plan por examen); si se omite es la próxima evaluación futura. Se valida que materia, temas y evaluación sean del estudiante, que la evaluación sea de esa materia y futura, y que la materia tenga unidades cargadas.
- `fechaInicio` (por defecto hoy; no puede ser anterior a hoy), `fechaFin` (solo plan por aprendizaje; si falta se planifican 28 días; no puede ser anterior al inicio), `objetivoHorasDiarias` (0,5 a 24) y `objetivoHorasSemanales` (0,5 a 168): topes de estudio opcionales. Se guardan con el plan y se respetan al replanificar.
- Ejemplos: `{"tipo": "POR_EXAMEN"}`; `{"tipo": "APRENDIZAJE", "fechaInicio": "2026-11-02", "fechaFin": "2026-12-06", "objetivoHorasDiarias": 2}`.
- La respuesta (`PropuestaPlanResponse` y `PlanResponse`) trae `alcance` y `seleccion` (qué materias y temas incluye; vacía en un plan automático). La propuesta trae además: `informe` (por evaluación, o por materia en un plan por aprendizaje: `horasNecesarias`, `horasDisponibles`, `horasFaltantes` y `estado` = `OK` / `AJUSTADO` si hay que usar más del 85 % del tiempo disponible / `SOBRECARGA`), `avisos` (lo que quedó afuera, por ejemplo una materia sin evaluación futura o sin unidades) y `metasSemanales` (plan por aprendizaje: horas y temas de cada semana). Cada actividad trae `tipo` (`ESTUDIO` o `REPASO`), `motivo` y `replanificacionId` (la replanificación en la que nació; `null` en las propuestas y en las actividades del plan original; el frontend la usa para la marca «Nueva»). `PlanResponse` incluye también los topes (`topeHorasDiarias`, `topeHorasSemanales`) y las `metasSemanales` según las actividades vigentes. `ReplanificacionResponse` incluye `informe` y `avisos`.

## Configuración (variables de entorno)

| Variable | Uso |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Base relacional (también para `docker-compose.yml`) |
| `MONGO_URI` | Conexión a MongoDB |
| `SAAP_JWT_SECRET` | Firma de los tokens |
| `SAAP_UPLOADS_DIR` | Carpeta de archivos subidos (por defecto `../uploads`: el backend se ejecuta desde `backend/`, así que es la carpeta `uploads/` de la raíz del repo) |
| `SAAP_MATERIAL_MAX_MB` | Tamaño máximo de un archivo de material, en MB (por defecto 25) |
| `SAAP_KIMI_API_KEY` | API key de Kimi (nunca en el repo) |
| `SAAP_KIMI_BASE_URL`, `SAAP_KIMI_MODEL` | Endpoint y modelo (por defecto `https://api.moonshot.ai/v1` y `kimi-k3`: `kimi-k2.6` ya no se ofrece a cuentas nuevas desde el 1/11/2026, según la documentación de Moonshot; China: `https://api.moonshot.cn/v1`) |
| `SAAP_OPENAI_API_KEY` | API key de OpenAI para los embeddings del RAG (nunca en el repo) |
| `SAAP_RAG_EMBEDDINGS` | `openai` (por defecto, `text-embedding-3-small`) o `simulado` (sin red ni API key; solo para tests y ensayos) |
| `SAAP_VECTORES` | `qdrant` (por defecto: el corpus vive en Qdrant) o `memoria` (el corpus vive en la memoria del proceso: arranca vacío y se pierde al apagar; solo para tests y ensayos sin Docker) |
| `SAAP_QDRANT_URL`, `SAAP_QDRANT_COLECCION` | Dirección de Qdrant y nombre de la colección (por defecto `http://localhost:6333` y `saap_corpus`; 512 dimensiones, distancia coseno; el backend la crea sola al arrancar si no existe, con índices de payload en `usuario_id`, `materia_id` y `material_id`) |
| `SAAP_OPENAI_BASE_URL`, `SAAP_OPENAI_EMBEDDINGS_MODEL` | Endpoint y modelo de embeddings (por defecto `https://api.openai.com/v1` y `text-embedding-3-small`) |
| `SAAP_AGENTE_PROVEEDOR` | `kimi` (por defecto) o `simulado` (asistente de reglas, sin IA) |
| `SAAP_SEGUIMIENTO_HABILITADO`, `SAAP_SEGUIMIENTO_CRON` | Scheduler de alertas de CU-06 (por defecto activo, cada hora en punto) |
| `SAAP_RELOJ_FIJO` | Solo para pruebas: un instante ISO en UTC (por ejemplo `2026-11-17T20:15:00Z`, el martes 17:15 en Buenos Aires) congela el reloj de todo el dominio. Vacía (lo normal) usa el reloj real. Ver `pruebas/matriz_replanificacion.py` |
| `SAAP_REPLANIFICACION_CRON` | Cuándo corre el scheduler de la replanificación automática (por defecto a las hh:30, para que el barrido llegue después del seguimiento de las hh:00) |
| `saap.replanificacion-automatica.*` (`application.yml`) | `habilitada` (interruptor general: apagada no corre el scheduler ni el chequeo al abrir la app, ni marca `NO_CUMPLIDA` las vencidas, ni finaliza planes), `ventana-dias` (3), `umbral-incumplimiento` (0,30), `minimo-actividades` (2), `minimo-minutos` (60) y `max-por-dia` (1) |
| `saap.progreso.*` (`application.yml`) | `umbral-al-dia` (0,90), `umbral-algo-atrasado` (0,70) y `actividades-recientes` (10): umbrales del estado general y largo de la lista de actividad reciente en «Progreso del plan» |

El repo incluye `.env.example` con los nombres y sin valores reales.

## Infraestructura

- Docker Compose levanta **solo** PostgreSQL 16, MongoDB 7 y **Qdrant** (base vectorial del corpus de conocimiento, puerto 6333), con volúmenes para persistir datos.
- `GET /api/health` informa el estado de las tres bases: `{"estado": "OK", "postgres": true, "mongo": true, "qdrant": true}`. Un servicio que no responde figura en `false`. Si Qdrant cae, el resto de la aplicación sigue funcionando: el chat usa sus respuestas de respaldo y las operaciones del corpus responden 503 con un mensaje claro. El Inicio de la aplicación muestra también el estado de Qdrant.
- El backend y el frontend corren como procesos locales. Para la demo se puede servir el build de React desde el propio Spring Boot (todo en `localhost:8080`) si simplifica.
- Única dependencia de internet: la llamada a Kimi. Tener un plan B para la demo (capturas o video corto) por si falla la conexión.
