# Recorrido del código de SAAP

Guía para leer y revisar **todo** el sistema, de punta a punta, antes de la defensa. Está escrita para que puedas explicar cada parte con tus palabras: qué hace, por qué se hizo así y dónde está en el código.

**Cómo usarla.** Leé en orden la primera parte (visión general y conceptos que se repiten en todo el sistema) y después elegí el módulo que quieras revisar. Cada módulo termina con *«Preguntas que te pueden hacer»*. Las rutas de archivos son relativas a la raíz del repo; no pongo números de línea porque cambian: buscá el nombre de la clase o función.

**Tamaño del proyecto (para dimensionar la lectura):** backend ≈ 8.200 líneas de Java en 8 módulos; frontend ≈ 8.200 líneas entre JavaScript y CSS; 289 tests automáticos; 100 casos de prueba de aceptación.

## Índice

1. [Visión general](#1-visión-general)
2. [Orden de lectura sugerido](#2-orden-de-lectura-sugerido)
3. [Conceptos que se repiten en todo el sistema](#3-conceptos-que-se-repiten-en-todo-el-sistema)
4. [Las bases de datos](#4-las-bases-de-datos)
5. [Backend, módulo por módulo](#5-backend-módulo-por-módulo)
6. [Frontend](#6-frontend)
7. [Cómo se conectan frontend y backend](#7-cómo-se-conectan-frontend-y-backend)
8. [Tests y pruebas](#8-tests-y-pruebas)
9. [Decisiones de diseño y sus porqués](#9-decisiones-de-diseño-y-sus-porqués)
10. [Limitaciones que conviene conocer](#10-limitaciones-que-conviene-conocer)
11. [Preguntas generales de defensa](#11-preguntas-generales-de-defensa)

---

## 1. Visión general

SAAP es una aplicación web donde un estudiante carga sus materias y su tiempo libre, el sistema le **calcula un plan de estudio** y un **agente de IA** lo ayuda a ajustarlo y le avisa si se desvía.

```
 Navegador (React, localhost:5173)
        │  fetch("/api/...")  +  Authorization: Bearer <token>
        ▼
 Vite (en desarrollo) redirige /api  →  Backend Spring Boot (localhost:8080)
                                              │
        ┌────────────────────┬────────────────┼───────────────────────┐
        ▼                    ▼                ▼                       ▼
  PostgreSQL 16         MongoDB 7        Carpeta uploads/        API de Kimi (internet)
  usuarios, materias,   material de      archivos subidos        (opcional: el sistema
  plan, sesiones,       estudio e        (PDF, imágenes...)      funciona sin ella)
  alertas               historial del
                        chat
```

**Las dos ideas que organizan todo el sistema:**

1. **El plan lo calcula un motor propio, no la IA.** El motor es código común y corriente (clase `MotorPlanificacion`): mismos datos, mismo plan. La IA solo *interpreta* lo que el estudiante escribe y *redacta* textos. Esto hace que el sistema sea predecible, probable con tests y que siga funcionando si la IA falla.
2. **Cada dato pertenece a un usuario y toda consulta se filtra por él.** El id del usuario sale del token de sesión, nunca de lo que mande el navegador.

**Stack:** Java 21 + Spring Boot 3.3 (Web, Security, Data JPA, Data MongoDB, Validation, Flyway); React 19 con Vite, React Router, Radix UI (componentes sin estilo), lucide-react (íconos), sonner (avisos) y CSS propio; PostgreSQL y MongoDB en Docker.

**Los 10 casos de uso y dónde viven:**

| Caso de uso | Backend | Frontend |
|---|---|---|
| CU-01 Registro e inicio de sesión | `auth` | `LoginPage`, `RegistroPage`, `AuthContext` |
| CU-02 Materias y disponibilidad | `academico`, `planificacion` (disponibilidad) | `MateriasPage`, `MateriaDetallePage`, `DisponibilidadPage` |
| CU-03 Generar plan | `planificacion` (motor + `PlanService`) | `PlanPage` | Plan vigente en el calendario y sus cifras; **asistente de 4 pasos** (`AsistentePlan`: tipo → alcance, con `SelectorMateriasPlan` para materias, temas y evaluación objetivo → parámetros de fechas y horas → vista previa con `InformeViabilidad`, avisos, metas semanales, calendario y Confirmar). El pedido lo arma `utils/pedidoPlan.js` y se confirma exactamente el que se usó para la propuesta (`pedidoPropuesta`). «No la cumplí» y «Recalcular plan» → comparación → confirmar o rechazar. Acepta una propuesta o replanificación que llegan desde el chat o una alerta (`location.state`) | `/planes/generar`, `/confirmar`, `/activo`, `/eventos`, `/{id}/actualizar` |
| CU-04 Replanificar | `planificacion` (`PlanService`) | `PlanPage` |
| CU-05 Chat con el agente | `agente` | `AgentePage` |
| CU-06 Alertas de seguimiento | `agente` (`SeguimientoService`) | `AlertasPage`, `CampanaAlertas` |
| CU-07 Sesiones de estudio | `estudio` | `EstudioPage`, `CronometroSesion` |
| CU-08 Material de estudio | `material` | `PanelMaterial`, `MaterialPage` |
| CU-09 Dashboard | `metricas` | `DashboardPage` |
| CU-10 Resumen académico | `agente` (`ResumenService`) | `ResumenAgente` (en el Dashboard) |

## 2. Orden de lectura sugerido

Para entender el sistema de lo simple a lo complejo (unas 6 a 8 horas en total, repartibles en varios días):

1. **Esta guía, secciones 1 a 4** (una hora): arquitectura, conceptos, bases de datos.
2. **Autenticación** (`auth`, 20 min): es el módulo más corto y muestra el patrón de capas completo.
3. **Materias** (`academico`, 40 min): el CRUD típico; ahí se ve cómo se filtra por usuario.
4. **Motor de planificación** (`planificacion/motor`, 1 h 30): es el corazón y lo que más te van a preguntar. Leelo con la sección 5.4 al lado.
5. **`PlanService`** (45 min): cómo se arma la entrada del motor y cómo se guardan y replanifican los planes.
6. **Estudio** (`estudio`, 30 min): sesiones y pomodoro.
7. **Métricas** (`metricas`, 30 min): el dashboard.
8. **Agente** (`agente`, 1 h 30): la interfaz `AgenteIA`, el chat, el seguimiento y el resumen.
9. **Material** (`material`, 30 min).
10. **Frontend** (sección 6): empezá por `main.jsx`, `App.jsx`, `api/cliente.js` y `AuthContext`; después una página por vez.

Un buen ejercicio: **seguir una acción de punta a punta** (sección 7.1) con el código abierto en las dos mitades.

---

## 3. Conceptos que se repiten en todo el sistema

### 3.1 Capas del backend

Cada módulo está en `backend/src/main/java/com/saap/<modulo>/` con estas carpetas:

| Carpeta | Qué contiene | Regla |
|---|---|---|
| `controller` | Clases `@RestController`: reciben la petición HTTP y devuelven la respuesta | **Sin lógica de negocio**: validan la entrada, llaman al servicio y listo |
| `service` | La lógica de negocio | Acá están las reglas del sistema |
| `repository` | Interfaces de Spring Data (`JpaRepository` o `MongoRepository`) | Consultas a la base; Spring escribe la implementación |
| `model` | Entidades (clases que representan filas o documentos) | Anotadas con JPA (`@Entity`) o Mongo (`@Document`) |
| `dto` | *Data Transfer Objects*: los objetos que viajan por la API | Son `record` (inmutables); separan lo que ve el cliente de lo que se guarda |
| `excepcion` | Excepciones propias del módulo | Cada una se traduce a un código de error en `ManejadorGlobalExcepciones` |

**¿Por qué DTOs y no devolver las entidades directamente?** Para no exponer campos internos (por ejemplo, `password_hash`), para no atar la API al esquema de la base y para evitar problemas con relaciones perezosas de JPA.

### 3.2 Seguridad: JWT y aislamiento por usuario

- `common/config/SecurityConfig.java`: solo `/api/health` y `/api/auth/**` son públicos; **todo lo demás exige token**. La sesión es *stateless* (el servidor no guarda sesiones). CSRF está desactivado porque no se usan cookies: el token viaja en un header.
- `auth/service/JwtService.java`: genera el token con el id del usuario en el campo `subject`, firmado con HMAC (clave en `SAAP_JWT_SECRET`) y con vencimiento a las 12 horas (`saap.jwt.expiracion-minutos: 720`).
- `auth/filter/JwtAuthFilter.java`: en cada petición lee `Authorization: Bearer <token>`, lo valida y deja el **id del usuario** como "principal" de Spring Security. Si no hay token o es inválido, no autentica y el endpoint protegido responde 401/403.
- En los controllers: `@AuthenticationPrincipal Integer usuarioId` entrega ese id. **Nunca se recibe el id de usuario desde el cliente.**
- **Aislamiento:** todos los servicios buscan con el id del usuario (`findByIdAndUsuarioId(...)`). Si algo no es del usuario, responde *«no encontrado»* (404) y no «prohibido»: así no se revela que el dato existe. Hay pruebas de esto en todos los módulos (casos `...-S1` de la planilla).
- Contraseñas: `BCryptPasswordEncoder` (hash con sal; no se puede revertir).

### 3.3 Fechas y zona horaria

Regla del proyecto: **se guarda en UTC y se muestra en `America/Argentina/Buenos_Aires`**.

- `SaapApplication` fija la zona por defecto de la JVM en UTC (bloque `static`) para no depender de la computadora donde corra.
- `common/util/ZonaHoraria.java`: tres funciones, en un solo lugar: `ahoraLocal(reloj)`, `aUtc(local)` y `aLocal(utc)`.
- El **motor de planificación trabaja en hora local** (el estudiante piensa «a las 18:00»); `PlanService` convierte con `aUtc` al guardar y `aLocal` al leer.
- En el frontend, las fechas llegan como texto sin zona (`"2026-10-27T18:00:00"`) ya en hora local; `utils/fechas.js` las corta como texto en vez de convertirlas con `Date`, para evitar errores de zona.
- **`Clock` inyectado:** `common/config/RelojConfig.java` expone un `Clock` (reloj del sistema en UTC). Los servicios lo usan en vez de `LocalDateTime.now()`; así los tests usan un reloj fijo (por ejemplo «lunes 26/10 09:00») y los resultados son repetibles.

### 3.4 Errores con formato uniforme

`common/excepcion/ManejadorGlobalExcepciones.java` (`@RestControllerAdvice`) traduce cada excepción del sistema a un JSON `{codigo, mensaje, detalles}` con el estado HTTP que corresponde (400 datos inválidos, 404 no encontrado, 409 conflicto, 413 archivo grande...). Los códigos son estables (`MATERIA_NO_ENCONTRADA`, `SUPERPOSICION_BLOQUE`, `INFORMACION_INSUFICIENTE`...). El frontend los muestra con el componente `MensajeError` y a veces decide según el código (por ejemplo, `PLAN_NO_ENCONTRADO` significa «todavía no hay plan», no un error).

Los mensajes de error del backend no llevan tildes (convención del proyecto); los textos del agente para el usuario sí.

### 3.5 Validación

Siempre en el backend con Bean Validation (`@NotBlank`, `@Size`, `@Min`... en los DTOs de entrada, activados con `@Valid` en el controller). El frontend también valida (por ejemplo `minLength` en la contraseña) pero **no es la fuente de verdad**.

### 3.6 Transacciones

Los servicios de datos son `@Transactional`: o se guarda todo o nada. Hay excepciones deliberadas y comentadas: `AgenteService`, `ResumenService` y `SeguimientoService` **no** son transaccionales, porque llaman a la IA (que puede tardar segundos) y no deben tener una conexión a la base abierta mientras esperan.

### 3.7 Esquema de la base: solo con Flyway

`ddl-auto: validate` en `application.yml`: Hibernate **no crea ni modifica tablas**, solo comprueba que coincidan. El esquema lo crean las migraciones de `backend/src/main/resources/db/migration/` (`V1__esquema_inicial.sql`, `V2__alerta_clave.sql`). Para cambiar la base se agrega una migración nueva; nunca se edita una ya aplicada.

### 3.8 Configuración

`backend/src/main/resources/application.yml`, con valores por defecto que funcionan en desarrollo y variables de entorno para lo que cambia (`POSTGRES_*`, `MONGO_URI`, `SAAP_JWT_SECRET`, `SAAP_UPLOADS_DIR`, `SAAP_MATERIAL_MAX_MB`, `SAAP_KIMI_*`, `SAAP_AGENTE_PROVEEDOR`, `SAAP_SEGUIMIENTO_*`). Si existe un archivo `.env` en la raíz (ignorado por git), se lee al arrancar. **Los secretos nunca van en el repo.**

---

## 4. Las bases de datos

### 4.1 PostgreSQL (datos relacionales)

Esquema completo en `docs/03-schema-postgres.sql`. Relaciones principales:

```
usuario ─┬─< materia ─┬─< unidad            (progreso 0-100)
         │            └─< evaluacion        (tipo, fecha, peso, nota)
         ├─< bloque_disponibilidad          (recurrente: día de la semana | excepción: fecha)
         ├─< plan_estudio ─< actividad_planificada >─ materia / unidad / evaluacion
         ├─< alerta >─ plan_estudio
         └   (sesion_estudio cuelga de materia, y opcionalmente de actividad_planificada)
```

Cosas para destacar:

- **Reglas en la base con `CHECK`:** `estado` de materia/plan/actividad/sesión, `progreso` entre 0 y 100, `valoracion` entre 1 y 5, `hora_fin > hora_inicio`, y que un bloque sea *o* recurrente (con `dia_semana`) *o* excepción (con `fecha`).
- **Un solo plan activo por usuario:** un *índice único parcial* (`uq_plan_activo_por_usuario ... WHERE estado = 'ACTIVO'`). La base lo garantiza aunque el código fallara. Por eso `PlanService.confirmar` hace `saveAndFlush` del plan anterior (pasándolo a `REEMPLAZADO`) antes de guardar el nuevo.
- **`ON DELETE CASCADE`** en unidades, evaluaciones y actividades: borrar una materia borra lo que cuelga de ella.
- `sesion_estudio` **no tiene `usuario_id`**: el dueño se deduce por la materia. Por eso `SesionService` siempre verifica que la materia de la sesión sea del usuario.
- `alerta.clave` (migración V2): identifica el desvío que originó la alerta, para no repetirla.
- Dificultad y peso son opcionales; el motor usa valores por defecto (3 y 0,5).

### 4.2 MongoDB (documentos de forma variable)

Descripción en `docs/04-modelo-mongodb.md`. Dos colecciones:

- **`materiales`** (clase `material/model/Material`): un documento por material (archivo, video o enlace). Los atributos varían según el tipo: por eso Mongo. Guarda `usuario_id`, `materia_id` y `unidad_id` como *referencias lógicas* (Mongo no valida que existan: lo hace el servicio).
- **`conversaciones`** (clase `agente/model/ConversacionAgente`): una conversación por usuario con sus mensajes embebidos (máximo 200; a la IA se le pasan los últimos 10).

**¿Por qué dos bases?** PostgreSQL para lo que tiene relaciones y reglas estrictas; MongoDB para lo que tiene forma variable y se lee siempre completo. Aprobado por el director. **Consecuencia a recordar:** Mongo no borra en cascada ni valida referencias; por eso `MateriaService.eliminar` llama a `MaterialService.eliminarDeMateria`.

### 4.3 Archivos

Los binarios van a la carpeta `uploads/` de la raíz (`SAAP_UPLOADS_DIR`, por defecto `../uploads`), como `uploads/{usuario}/{materia}/{uuid}.{extensión}`. En Mongo queda solo la metadata y la ruta.

---

## 5. Backend, módulo por módulo

### 5.1 `common`: lo compartido

| Archivo | Qué hace |
|---|---|
| `config/SecurityConfig` | Reglas de acceso (ver 3.2) |
| `config/RelojConfig` | El bean `Clock` |
| `config/ProgramacionConfig` | Activa `@Scheduled` (`@EnableScheduling`) |
| `controller/HealthController` | `GET /api/health`: dice si Postgres y Mongo responden (criterio de la Etapa 0) |
| `dto/ErrorResponse` | El formato `{codigo, mensaje, detalles}` |
| `excepcion/ManejadorGlobalExcepciones` | Traduce excepciones a respuestas HTTP (incluye el cuerpo JSON ilegible, que responde 400 `DATOS_INVALIDOS`) |
| `util/ZonaHoraria` | Conversiones de zona horaria |

### 5.2 `auth` (CU-01)

Flujo: `AuthController` → `AuthService` → `UsuarioRepository` / `JwtService`.

- **Registro** (`POST /api/auth/registro`): `RegistroRequest` valida nombre, correo con formato y contraseña de 8 o más caracteres. `AuthService.registrar` verifica que el correo no exista (si existe: `EmailYaRegistradoException` → 409), guarda el usuario con la contraseña **hasheada** y devuelve un token.
- **Login** (`POST /api/auth/login`): busca por correo y compara con `passwordEncoder.matches`. **Tanto «correo inexistente» como «contraseña incorrecta» lanzan la misma excepción con el mismo mensaje** (`CredencialesInvalidasException`): así no se revela qué correos están registrados.
- La respuesta (`AuthResponse`) trae el token, el id, el nombre y el correo. El frontend los guarda.

**Preguntas que te pueden hacer:** ¿por qué JWT y no sesiones? (stateless, simple para una API consumida por una SPA); ¿dónde se guarda el token? (en `localStorage` del navegador; ver limitaciones); ¿qué pasa si el token vence? (el backend lo rechaza y habría que iniciar sesión de nuevo); ¿por qué BCrypt? (hash lento con sal, resistente a fuerza bruta).

### 5.3 `academico` (CU-02, parte de materias)

- **Entidades:** `Materia` (con listas de `Unidad` y `Evaluacion`, `cascade = ALL` y `orphanRemoval`: se guardan y borran junto con la materia), `Unidad` (nombre, orden, progreso), `Evaluacion` (tipo `PARCIAL/FINAL/TP/ENTREGA`, título, fecha, peso, nota), enums `EstadoMateria` y `TipoEvaluacion`.
- **`MateriaService`:**
  - `crear` arma la materia con sus unidades y evaluaciones en una sola operación.
  - `listar` (con o sin archivadas), `obtener`, `actualizar` (solo datos generales: **no toca unidades ni evaluaciones**, para no perder el progreso ya cargado), `archivar`, `eliminar` (también borra su material de Mongo).
  - `registrarNotaFinal`: cierra la materia (`APROBADA` o `DESAPROBADA`).
  - `actualizarFechaEvaluacion`: cambia la fecha de una evaluación. **No toca el plan** (se armó con la fecha anterior): después se replanifica con el evento `CAMBIO_EVALUACION` de CU-04; el frontend ofrece el botón «Recalcular plan» en el aviso.
  - `eliminarEvaluacion`: elimina la evaluación; las sesiones **pendientes** del plan para prepararla se quitan y las ya registradas se conservan en el historial sin la evaluación (igual criterio que con las unidades).
  - `agregarUnidad`: agrega una unidad a una materia que ya existe; queda al final (orden = la mayor + 1) y con avance 0.
  - `eliminarUnidad`: elimina la unidad y lo que dependía de ella. Las sesiones **pendientes** del plan para esa unidad se quitan (`ActividadPlanificadaRepository.eliminarPendientesDeUnidad`); las ya registradas (cumplidas, no cumplidas, reprogramadas) se conservan en el historial **sin la unidad** (`quitarUnidad`, la columna `unidad_id` admite null); se borra el material asociado de Mongo y sus archivos (`MaterialService.eliminarDeUnidad`, lo último, porque Mongo no participa de la transacción); y las unidades que quedan se renumeran sin huecos.
  - `actualizarProgresoUnidad` (0 a 100) y `registrarNotaEvaluacion` (0 a 10): estos datos **alimentan al plan y al dashboard**.
  - Todo pasa por `buscarDeUsuario`: busca por id **y** por usuario.
- `MateriaController`: endpoints REST bajo `/api/materias`.

**Qué mirar:** `Materia.java` (relaciones JPA) y `MateriaService.buscarDeUsuario` (el patrón de aislamiento que se repite en todo el sistema).

### 5.4 `planificacion` (CU-02 disponibilidad, CU-03 y CU-04): el corazón

Tiene tres partes: **disponibilidad**, **motor** y **servicio del plan**.

#### a) Disponibilidad (`DisponibilidadService`, `BloqueDisponibilidad`)

Un `BloqueDisponibilidad` es de dos tipos:

- **Recurrente:** `dia_semana` (1 = lunes ... 7 = domingo), hora de inicio y fin. Es la «semana tipo».
- **Excepción puntual:** una `fecha` concreta.
- Ambos tienen `es_disponible`: `true` *agrega* tiempo libre, `false` lo *bloquea* («este martes no puedo»).

Validaciones: la hora de fin debe ser posterior a la de inicio (`HoraInvalidaException`) y no puede haber superposición con otro bloque del mismo día o fecha (`SuperposicionBloqueException`). Dos bloques que solo se tocan en el borde (18-21 y 21-22) **no** se consideran superpuestos (`BloqueDisponibilidad.seSuperponeCon`).

#### b) El motor (`planificacion/motor/`): clase pura

**No usa Spring ni la base de datos.** Recibe un `EntradaMotor` (objetos simples) y devuelve un `ResultadoMotor`. Por eso se prueba con tests unitarios sencillos (`MotorPlanificacionTest`).

| Clase | Rol |
|---|---|
| `EntradaMotor` | Ahora, tipo de plan, período, topes de horas, materias (con unidades, progreso y horas estimadas, y evaluaciones pendientes) y bloques de disponibilidad |
| `ConfiguracionMotor` | Todos los parámetros ajustables (6 h base por unidad, factor de dificultad 0,8 a 1,4, repaso del 20 %, 3 materias por día, sesiones de 30 a 120 min, umbral «ajustado» 85 %, etc.). Se lee de `application.yml` (`saap.planificador`) |
| `MotorPlanificacion` | Fachada: calcula cuándo empieza el plan y despacha al planificador del tipo pedido |
| `PlanificadorPorExamen` | El algoritmo del plan por examen: objetivos, pozos de estudio y repaso, reparto día por día por ritmo |
| `PlanificadorAprendizaje` | El algoritmo del plan por aprendizaje: metas semanales, 2 o 3 sesiones por semana y repasos espaciados |
| `Calendario`, `Pozo` | Ayudas: huecos libres por día, largo de cada sesión, minutos pendientes de una unidad |
| `ProyectorDisponibilidad` | Convierte la semana tipo + excepciones en **huecos libres con fecha y hora reales** |
| `ComparadorPlanes` | Compara el plan anterior con el nuevo (para CU-04) |
| `ResultadoMotor` | Sesiones (con tipo ESTUDIO o REPASO y motivo), sobrecargas, informe de viabilidad, avisos y metas semanales |
| `Intervalo` | Un tramo de tiempo (inicio, fin) con `minutos()` y `seSuperpone()` |

**`ProyectorDisponibilidad.intervalosLibres`**: para cada día entre ahora y la última evaluación calcula `libre = (bloques que agregan) − (bloques que bloquean)`. Los recurrentes aplican a todos los días de ese día de la semana; las excepciones, solo a su fecha. Usa dos operaciones: `unir` (junta tramos que se superponen o se tocan) y `restar` (quita las partes bloqueadas). Descarta lo que ya pasó.

**El algoritmo** (el diseño completo está en `06-plan-de-etapas.md`; los escenarios probados, en `11-escenarios-del-motor.md`):

1. **Minutos pendientes de una unidad** = `horas base (o las estimadas) × 60 × factor de dificultad × (1 − progreso/100) − minutos ya cumplidos`, hacia arriba a múltiplos de 30. *Ejemplo:* dificultad 3 y progreso 0 → 6 × 60 × 1,1 = **420 min** (7 h).
2. **`PlanificadorPorExamen`:** cada materia se prepara para una evaluación (la elegida o la próxima). El 20 % de lo pendiente es repaso (solo en los 2 últimos días antes del examen) y el resto, estudio. Después se reparte **día por día**: la capacidad del día es el mínimo entre el tiempo libre y los topes; se eligen hasta 3 materias, las de mayor *ritmo* (pendiente ÷ días con tiempo que quedan), y se les da su ritmo, o una parte proporcional si no alcanza. Eso evita que una materia se estudie entera antes que las otras.
3. **`PlanificadorAprendizaje`:** recorre el período **semana por semana**. La meta de cada materia es lo pendiente repartido en las semanas que quedan; se cumple en 2 o 3 sesiones en días distintos y poco cargados, y al terminar una unidad se agendan repasos cortos a ~3 y ~10 días.
4. **Informe:** por evaluación (o materia) se comparan las horas necesarias contra las disponibles hasta su fecha, y se marca `OK`, `AJUSTADO` (más del 85 % de lo disponible) o `SOBRECARGA`. Es la excepción E1 de CU-03.
5. **Prioridad (1 a 5)** de cada sesión = `0,5 × urgencia + 0,5 × importancia` (cercanía del examen; peso, dificultad y avance restante).

**Propiedades importantes:** es **determinista** (mismos datos, mismo plan), nunca usa horarios fuera de los huecos libres, nunca superpone sesiones, nunca planifica estudio después del examen y no supera los topes de horas. Todo esto está verificado en los tests del motor y en la planilla de pruebas.

`ComparadorPlanes.comparar` decide qué sesiones son «la misma»: coinciden la tarea (materia, unidad, evaluación) y el horario; **la prioridad no cuenta**, porque cambia sola con el paso del tiempo. Devuelve `agregadas`, `eliminadas` y cuántas `sinCambios`.

#### c) `PlanService` (conecta motor y base de datos)

Su comentario inicial explica el patrón: **proponer sin guardar, confirmar recalculando**.

- `generar` (CU-03): arma la entrada, llama al motor y devuelve la propuesta **sin guardar nada**.
- `confirmar`: vuelve a calcular **en el servidor** (no acepta un cronograma enviado por el cliente: así nadie puede guardar un plan inválido), pasa el plan anterior a `REEMPLAZADO` y guarda el nuevo con sus actividades en estado `PENDIENTE`. También calcula los objetivos de horas por día y por semana.
- **Pedido (`PlanRequest`):** trae el `tipo` (obligatorio, uno para todo el plan), el `alcance` (`AUTOMATICO` por defecto o `PERSONALIZADO`), la `fechaInicio`, la `fechaFin` (solo plan por aprendizaje), los topes `objetivoHorasDiarias` y `objetivoHorasSemanales` y, en un plan personalizado, la lista `materias` con `{materiaId, unidadIds, evaluacionId}`. `interpretarPedido` valida todo (fechas, topes, materias del estudiante y en curso con unidades, temas de esa materia, evaluación de esa materia y futura, sin repetidas) y lo convierte en un `Pedido` interno. Al confirmar, el plan guarda sus topes y, si es personalizado, una fila `PlanUnidad` por tema elegido con su evaluación objetivo (tabla `plan_unidad`, migración `V5`). **`recalcular` reconstruye el pedido con `Pedido.de(plan)`** (mismo tipo, mismas unidades y evaluación, mismo período y mismos topes), así que replanificar nunca agrega materias o temas que el estudiante no eligió. Un plan automático no guarda unidades: al replanificar se vuelven a mirar todas las materias en curso.
- **Respuestas:** además de las actividades (cada una con `tipo` y `motivo`), la propuesta trae el `informe` de viabilidad, los `avisos` y las `metasSemanales`; `PlanResponse` trae los topes y las metas según las actividades vigentes.
- `calcular` (privado): arma la `EntradaMotor` desde las entidades. Solo cuentan **materias en curso y no archivadas**, y evaluaciones **sin nota** (las ya rendidas no se planifican). Valida la información mínima (CU-03 E2: sin materias o sin disponibilidad → `InformacionInsuficienteException`). Si ya hay un plan, descuenta de cada unidad los minutos de las actividades **CUMPLIDAS**.
- **Replanificación (CU-04):**
  - `proponerReplanificacion(evento)`: si el evento es `SESION_NO_CUMPLIDA`, esa actividad queda marcada `NO_CUMPLIDA` **ya mismo** (el desvío se registra aunque el estudiante rechace después). Recalcula desde ahora y compara contra lo que está pendiente y vigente. Devuelve agregadas, eliminadas y sin cambios, más las sobrecargas. **No cambia el plan.**
  - `actualizar`: aplica el cambio. Lo pendiente que ya pasó queda `NO_CUMPLIDA` (nada vencido queda pendiente); las sesiones futuras que ya no están pasan a `REPROGRAMADA`; las nuevas se agregan como `PENDIENTE`.
- Conversiones: `aActividad` (sesión del motor, hora local → entidad en UTC) y `aSesion` (al revés).

- **Progreso del plan (`progreso/`):** `ProgresoService` junta los datos (solo lectura, todo filtrado por el usuario) y `CalculadorProgreso` hace las cuentas (lo planificado frente a lo realizado hasta hoy). **`ExplicadorProgreso`** (2026-11-08) convierte ese resultado y el informe de viabilidad en dos textos fijos que la pantalla muestra debajo de la etiqueta «Al día / Algo atrasado / Atrasado»: el **motivo** (cuánto estudió frente a lo pedido, qué materia le falta más y cuántas sesiones no cumplió) y un **consejo** que sale de la primera regla que se cumple: (1) sobrecarga, ampliar la disponibilidad; (2) materia atrasada con evaluación a 7 días o menos, priorizarla y decir si todavía llega; (3) tiempo justo, no faltar a ninguna sesión; (4) tiempo de sobra, cumplir las próximas sesiones o registrar lo estudiado por fuera. Sin viabilidad (plan que ya no está vigente) no hay consejo. Es una clase pura (sin Spring ni base) y **sin IA a propósito**: carga al instante, no depende de Kimi, es repetible y cada frase se explica con su regla (decisión en `docs/07`). En el frontend lo muestra `ProgresoPage.jsx` (tarjeta «Estado general», con el componente `Aviso` para «Qué podés hacer»).

**Estados de una actividad:** `PENDIENTE` → `CUMPLIDA` (al finalizar la sesión de estudio vinculada), `NO_CUMPLIDA` (marcada o vencida), `REPROGRAMADA` (reemplazada por una replanificación).

**Preguntas que te pueden hacer:** ¿por qué el motor no usa IA? (determinismo, pruebas, costo, el plan no puede «alucinar»); ¿por qué la explicación del estado del plan tampoco usa IA? (es una pantalla de consulta: tiene que cargar rápido y funcionar sin Kimi, y cada consejo sale de una regla que se puede explicar); ¿qué pasa si la disponibilidad no alcanza? (se informa la sobrecarga antes de confirmar); ¿por qué `confirmar` recalcula? (confiar solo en el servidor); ¿qué diferencia hay entre los dos tipos de plan?; ¿cómo se priorizan las evaluaciones? (fecha, luego puntaje); ¿cómo se evita planificar después del examen? (el límite de cada tarea es el inicio del día de la evaluación); ¿qué pasa con las sesiones ya cumplidas al replanificar? (se descuentan de lo que falta).

### 5.5 `estudio` (CU-07)

- **`SesionEstudio`:** materia, actividad (opcional), modo (`ESTUDIO`, `POMODORO`, `MANUAL`), estado (`EN_CURSO`, `FINALIZADA`, `INTERRUMPIDA`), inicio, fin, duración, objetivo, objetivo cumplido, valoración, y para la pausa `pausa_inicio` (desde cuándo está en pausa) y `segundos_pausados` (suma de las pausas ya terminadas).
- **El cronómetro corre en el servidor:** al iniciar se guarda la hora de inicio; al finalizar la duración se calcula con el reloj. Por eso una sesión sigue en curso aunque se recargue la página (`GET /api/sesiones/en-curso` permite retomarla).
- **`SesionService`:**
  - `iniciar`: solo una sesión en curso a la vez (`SesionEnCursoException`, 409). Si viene de una actividad del plan, verifica que sea del usuario, que el plan esté activo y que la actividad esté pendiente, y toma la materia de ella.
  - `finalizar`: calcula la duración. Si se finaliza (no se interrumpe) una sesión de una actividad del plan, esa actividad pasa a `CUMPLIDA`; si se interrumpe, sigue pendiente y el estudiante puede replanificar. Interrumpir guarda el tiempo parcial (E1).
  - `pausar` / `reanudar`: detienen y siguen el cronómetro. El tiempo de estudio es siempre «lo transcurrido menos las pausas» (`SesionEstudio.segundosActivos`); por eso `finalizar` primero cierra la pausa en curso (si la hay) y después calcula la duración, y en pomodoro el tope de 115 minutos se mide sobre el tiempo activo.
  - `retomar`: deshace una interrupción. Solo si la sesión está `INTERRUMPIDA`, pasó menos de una hora (`MINUTOS_PARA_RETOMAR`) y no hay otra sesión en curso. La vuelve a `EN_CURSO` y el tiempo que estuvo cerrada se suma a las pausas, así no cuenta como estudio; descarta la valoración (se vuelve a pedir al terminar).
  - `valorar`: valoración de 1 a 5; «cumplió el objetivo» solo se guarda si la sesión tenía objetivo.
  - `registrarManual` (flujo alternativo A): sesión ya cerrada y valorada; rechaza estudio que termina en el futuro. Acepta una actividad del plan (opcional, con las mismas validaciones que `iniciar`: del usuario, pendiente, plan activo, materia coincidente): toma su materia y su unidad y la deja `CUMPLIDA`.
- **`CalculoPomodoro`:** 4 bloques de concentración con descansos (25 + 5 por defecto), **sin descanso después del cuarto**: 25+5, 25+5, 25+5, 25 = 115 minutos. Los **descansos no cuentan como estudio**, y una sesión pomodoro nunca supera el total (si te olvidás de finalizarla, no se te suma tiempo de más). `minutosDeDescanso` calcula cuánto del tiempo transcurrido fue descanso. *Ejemplo:* a los 60 minutos hay 2 ciclos completos = 10 minutos de descanso, 50 de estudio.
- La configuración del pomodoro (25/5) **no se guarda en la base**: el frontend la recuerda en el navegador junto con el id de la sesión.

**Preguntas:** ¿por qué el cronómetro en el servidor y no en el navegador? (sobrevive a recargas y no se puede manipular desde el cliente); ¿cómo se vincula una sesión con el plan?; ¿qué cuenta como «cumplida»? (que el estudiante finalizó la sesión de esa actividad).

### 5.6 `metricas` (CU-09)

`DashboardService.obtener(usuario, desde, hasta, materiaId)` **calcula todo cada vez que se pide**, con consultas sobre sesiones, plan, unidades y evaluaciones; **no se guarda nada**. Por defecto, los últimos 30 días; el período máximo es de 366 días y el inicio no puede ser posterior al fin (`PeriodoInvalidoException` si no se cumple). Devuelve (`DashboardResponse`):

- **Horas:** minutos totales, sesiones, días con estudio, valoración promedio, minutos por materia y series por día, semana y mes (con ceros en los días sin estudio).
- **Progreso** por materia (promedio del avance de sus unidades) y por unidad.
- **Cumplimiento del plan:** actividades cumplidas, no cumplidas, pendientes y reprogramadas; porcentaje = cumplidas / (cumplidas + no cumplidas) **sobre lo ya vencido**; minutos planificados contra estudiados por semana.
- **Notas:** promedio de evaluaciones, evolución, promedio por materia, aprobadas y desaprobadas.
- Excepción E1 (datos insuficientes): si no hay datos, vienen ceros y listas vacías, y **el frontend** muestra un aviso en vez de un gráfico vacío.

### 5.7 `agente` (CU-05, CU-06, CU-10)

Es el módulo más grande. Las reglas de oro, que están en `CLAUDE.md` y en los comentarios del código:

1. **Todo acceso a la IA pasa por la interfaz `AgenteIA`** (`agente/ia/AgenteIA.java`). Los tests nunca llaman a la API real.
2. **La IA no ejecuta nada:** devuelve una *intención* de una lista cerrada y el backend ejecuta con sus servicios y validaciones.
3. **Alcance:** planifica, prioriza, hace seguimiento y consulta los datos académicos. **No** explica contenido por su cuenta ni hace tareas completas. Desde el 07/11 explica un tema (o resuelve un ejercicio puntual) **solo con el material que subió el estudiante**, citando la fuente (RAG, `docs/12-plan-rag.md`).
4. **Si la IA falla, todo degrada con un fallback** previsto en los casos de uso.

#### a) La interfaz y sus implementaciones (`agente/ia/`)

| Clase | Rol |
|---|---|
| `AgenteIA` | La interfaz: `interpretar`, `redactarAlerta`, `redactarResumen`, `responderConMaterial` (RAG), `estado` |
| `KimiAgenteIA` | Implementación real: llama a la API de Kimi (Moonshot AI). Usa `RestClient` con timeouts, `POST {base-url}/chat/completions` con `Authorization: Bearer <key>` y pide la respuesta en modo JSON. **No envía `temperature`.** Cualquier falla (sin key, sin conexión, tiempo agotado, error HTTP, JSON inválido) se convierte en `AgenteNoDisponibleException` y se guarda en `ultimoError` |
| `AgenteIASimulado` | Implementación sin IA: reglas con palabras clave (entiende «armame un plan», «el martes no puedo», «de 10 a 14»...). Sirve para ensayar y como plan B de la demo |
| `ConfiguracionKimi` | Lee `saap.kimi.*` (key, URL base, modelo; por defecto `https://api.moonshot.ai/v1` y `kimi-k3`) |
| `PromptsAgente` | Las instrucciones que se le dan a la IA (alcance, formato JSON, cómo elegir la intención) |
| `Intencion`, `Interpretacion` | Las 9 intenciones y lo que devuelve `interpretar` |
| `FragmentoMaterial`, `RespuestaMaterial` | RAG: lo que se le da a la IA (título y texto de cada fragmento encontrado) y lo que devuelve (`respondida`, la `respuesta` y las `fuentes` que usó) |
| `PlanificacionConKimi` | **Todo comentado.** La alternativa «Kimi calcula el plan», escrita por si querés probarla, con la validación que haría falta (sesiones dentro de los huecos, sin superposición, antes de la evaluación) |

Cuál se usa lo decide `saap.agente.proveedor` (`kimi` por defecto, o `simulado`), con `@ConditionalOnProperty`.

**Intenciones:** `GENERAR_PLAN`, `REPLANIFICAR`, `BLOQUEAR_DIA`, `AGREGAR_TIEMPO`, `CONSULTAR`, `CONSULTAR_MATERIAL`, `RESUMEN`, `FUERA_DE_ALCANCE`, `CONVERSAR`. Una intención desconocida se trata como `CONVERSAR`: nunca se ejecuta nada por error.

#### b) Chat (CU-05): `AgenteService`

`conversar(usuarioId, mensaje)`:

1. Busca (o crea) la conversación del usuario en Mongo.
2. Le pide a la IA `interpretar(contexto, historial, mensaje)`. El **contexto** (`ContextoAcademicoService`) es un JSON compacto con materias, unidades, evaluaciones, plan, disponibilidad, estudio de los últimos 7 días y alertas sin leer. **Es lo único que la IA sabe del estudiante.**
3. `ejecutar` hace un `switch` sobre la intención:
   - `GENERAR_PLAN` → `PlanService.generar` (el **motor**) → propuesta + botones *Confirmar plan* y *Ver en el calendario*. **No guarda el plan.**
   - `REPLANIFICAR` → `PlanService.proponerReplanificacion` → comparación + *Confirmar cambios*. Si no hay plan activo, arma uno nuevo.
   - `BLOQUEAR_DIA` / `AGREGAR_TIEMPO` → valida la fecha (no pasada, hora de fin posterior a la de inicio), **guarda la excepción de disponibilidad** con las mismas validaciones de CU-02, propone cómo queda el plan y ofrece *Deshacer*. (Esto sí se guarda: es una instrucción explícita y fácil de revertir; se informa exactamente lo que se hizo.)
   - `RESUMEN` → `ResumenService`.
   - `FUERA_DE_ALCANCE` → **texto fijo del backend** (`MENSAJE_FUERA_DE_ALCANCE`, «No puedo responder a esa consulta...»): no depende de lo que conteste la IA. Cubre las tareas, trabajos y exámenes completos y todo lo ajeno a la planificación (recetas, código, salud...).
   - `CONSULTAR_MATERIAL` (**RAG**) → `consultarMaterial`: (0) si el estudiante todavía no tiene nada en el corpus (`RecuperadorFragmentos.corpusVacio`), responde el **texto fijo** `MENSAJE_CORPUS_VACIO` (cómo agregar material desde la sección Material) con la acción `IR_MATERIAL`, sin buscar ni llamar a la IA; (1) `RecuperadorFragmentos.buscar(usuarioId, null, mensaje)` trae los fragmentos más parecidos **del corpus de ese usuario** (en Qdrant); (2) si no hay ninguno, **texto fijo** `MENSAJE_SIN_RESULTADOS_MATERIAL` («No encuentro eso en tu material») y **no se llama a la IA**; (3) si hay, `AgenteIA.responderConMaterial(pregunta, fragmentos)` redacta usando solo esos fragmentos o dice que no alcanzan (`respondida = false` → mismo texto fijo); (4) **el sistema** agrega las fuentes (`Fuente: Apunte de derivadas`) y las devuelve en `RespuestaChat.fuentes`. Si fallan los embeddings o Qdrant: `MENSAJE_MATERIAL_NO_DISPONIBLE`, con `generadoConIA = false`.
   - `CONSULTAR` / `CONVERSAR` → el texto de la IA.
4. Si la IA falla (`AgenteNoDisponibleException`): mensaje de aviso y botón *Usar el planificador automático* (E1 de CU-05).
5. Guarda los dos mensajes (usuario y agente) en la conversación.

**El agente nunca confirma un plan por su cuenta:** los botones del frontend llaman a la API de siempre (`/planes/confirmar`, `/planes/{id}/actualizar`, `DELETE /disponibilidad/{id}`).

Endpoints (`AgenteController`): `POST /api/agente/chat`, `GET`/`DELETE /api/agente/historial`, `GET /api/agente/resumen`, `GET /api/agente/estado`.

#### c) Seguimiento y alertas (CU-06)

- **`SeguimientoScheduler`**: un `@Scheduled` (por defecto cada hora; `SAAP_SEGUIMIENTO_CRON`; se apaga con `SAAP_SEGUIMIENTO_HABILITADO=false`) que evalúa a todos los usuarios con plan activo. Si falla con uno, sigue con los demás. Al final reintenta redactar las alertas básicas pendientes.
- **`SeguimientoService`**: los desvíos los detectan **reglas, no la IA** (predecibles y testeables):

| Regla | Se dispara si... | Espera antes de repetir |
|---|---|---|
| `SESIONES_VENCIDAS` | hay 2 o más actividades `PENDIENTE` cuyo horario ya pasó | 24 h |
| `BAJO_CUMPLIMIENTO` | en los últimos 14 días hubo 4 o más actividades vencidas y se cumplió menos del 50 % (solo si no hay sesiones vencidas) | 7 días |
| `EVALUACION_PROXIMA` | una evaluación sin nota está a 1–7 días, con progreso menor a 60 % (o sin unidades) y menos de 120 min estudiados en la última semana | 24 h |

- La **IA solo redacta** la explicación y la acción sugerida. Si falla, la alerta sale igual con el texto de la regla (`generada_con_ia = false`) y más tarde se reintenta la redacción (solo las de las últimas 24 h y sin leer).
- **No se repite la misma alerta:** cada desvío tiene una `clave` (por ejemplo `SESIONES_VENCIDAS:7:3`, o `EVALUACION_PROXIMA:101`) y se guarda; antes de crear una nueva, se consulta si ya se avisó dentro del tiempo de espera.
- `AlertaController`: `GET /api/alertas`, `PUT /api/alertas/{id}/leida`, `POST /api/alertas/evaluar` (revisión bajo demanda; el scheduler hace lo mismo solo).
- Al **confirmar una replanificación**, las sesiones vencidas pasan a `NO_CUMPLIDA` y dejan de disparar la alerta.

#### d) Resumen (CU-10): `ResumenService`

Usa `DashboardService` para juntar las cifras. **E1:** sin sesiones, sin actividades del plan y sin notas → «datos insuficientes» y **no llama a la IA**. **E2:** si la IA falla, devuelve un mensaje y el dashboard completo. Solo le pasa a la IA las cifras (sin ids ni datos personales).

**Preguntas que te pueden hacer:** ¿qué hace la IA y qué hace el backend? (sección «Las reglas de oro»); ¿cómo evitás que la IA haga algo indebido? (intención de lista cerrada, el backend ejecuta con validaciones, texto fijo para lo fuera de alcance, instrucciones en el *prompt*); ¿qué pasa si Kimi se cae? (fallbacks en los tres casos de uso, probado); ¿qué datos salen hacia Kimi? (el contexto académico compacto: materias, fechas, avance, horas y el nombre de la persona; nunca correo ni contraseña); ¿probaron Kimi de verdad? (honestamente: no con una key real todavía; la integración está probada contra un servidor local que imita su formato); ¿por qué no RAG? (lo descartó el director para acotar el alcance).

### 5.8 `material` (CU-08)

- **Modelo (Mongo):** `Material` con `ArchivoMaterial` (nombre original, extensión, tipo MIME, tamaño, ruta) o `EnlaceMaterial` (URL, dominio, duración), según el tipo (`ARCHIVO`, `VIDEO`, `ENLACE`).
- **`AlmacenArchivos`:** guarda en disco con un **nombre generado por el sistema** (UUID; nunca el del navegador), así que no se puede escribir fuera de la carpeta. Al leer, verifica que la ruta no se salga de `uploads/` (`ubicar`).
- **`ExtensionesPermitidas`:** PDF, Word, PowerPoint, Excel e imágenes (`png`, `jpg`, `jpeg`, `gif`, `webp`). **El tipo se decide por la extensión, no por lo que declare el navegador.** SVG y HTML se rechazan a propósito (podrían ejecutar código si se abren en el navegador).
- **`MaterialService`:**
  - `crear`: valida que la materia sea del usuario, que la unidad sea de esa materia, el tipo, las etiquetas (hasta 10, de hasta 30 caracteres, en minúsculas y sin repetidas), el tamaño (`SAAP_MATERIAL_MAX_MB`, 25 por defecto: E1), la extensión y, para enlaces, la URL (solo `http`/`https` con un sitio: E2). Si falla el guardado de la metadata, **borra el archivo para no dejarlo huérfano**. Tiene `@Transactional(readOnly = true)` porque lee las unidades de la materia (carga diferida de JPA).
  - `listar`: filtra por materia, unidad y texto. **La búsqueda ignora tildes y mayúsculas** (normaliza con `Normalizer`) y mira título, etiquetas y nombre del archivo. Se hace en memoria sobre el material del usuario (son pocos documentos); por eso no se usa el índice de texto de Mongo, que busca palabras completas.
  - `abrirArchivo` / `eliminar` / `eliminarDeMateria`.
- **`MaterialController`:** `POST /api/materiales` (*multipart*: todos los campos son opcionales para el framework, la validación y sus mensajes están en el servicio), `GET /api/materiales?materiaId=&unidadId=&q=`, `GET /api/materiales/{id}/archivo[?descargar=true]` y `DELETE`. PDF e imágenes se entregan *inline* (se ven en el navegador); el resto, como descarga.

**Preguntas:** ¿cómo evitás que alguien suba un archivo peligroso? (lista blanca de extensiones, nombre generado, SVG/HTML rechazados, tamaño máximo); ¿por qué el archivo no va en Mongo? (los binarios grandes van al disco; en Mongo la metadata); ¿qué pasa si se borra una materia? (se borra su material y sus archivos).

---

### 5.9 `material.rag` (RAG: corpus de conocimiento en Qdrant)

Paquete `com.saap.material.rag`. Está explicado en detalle, con el flujo completo, en `docs/12-plan-rag.md` (secciones 7 y, sobre todo, **9**: desde el 2026-11-20 los vectores viven en **Qdrant** y el estudiante arma un **corpus de conocimiento** a pedido). Esto es lo que existe hoy:

- **`Fragmentador`:** parte el texto en fragmentos de hasta 800 caracteres, con 100 caracteres de superposición con el fragmento anterior. Corta en este orden de preferencia: (1) en una **línea en blanco** (límite de párrafo), juntando párrafos mientras entren en 800; (2) si un solo párrafo se pasa de 800, al **final de una oración** (`.`, `?` o `!` seguido de espacio) que esté en la segunda mitad del máximo; (3) si no hay, en el último espacio. Para que (1) funcione, los extractores entregan una línea en blanco entre párrafos (ver `ExtractorTextoDocumentos` y `docs/12-plan-rag.md`, sección 11). Lógica pura (métodos estáticos), sin Spring.
- **`SimilitudCoseno`:** mide cuánto se parecen dos vectores (1 = igual significado, 0 = nada en común). Tres sumas, sin librerías.
- **`ProveedorEmbeddings`** (interfaz): convierte textos en vectores. Dos implementaciones, elegidas con `saap.rag.embeddings`:
  - `OpenAiEmbeddings`: la real; llama a `POST /embeddings` de OpenAI (`text-embedding-3-small`, 512 dimensiones). Manda hasta 64 textos por pedido, reordena la respuesta por `index` y convierte cualquier falla en `EmbeddingsNoDisponibleException`.
  - `EmbeddingsSimulado`: cuenta palabras y las reparte en 512 posiciones; sin red ni key. Para tests y ensayos.
- **`Fragmento`:** clase plana (texto + vector + de qué material salió + usuario, materia, unidad y modelo). Ya no es un documento de Mongo: es lo que se guarda como *punto* en Qdrant (el vector es el vector del punto y el resto, su *payload*). Se borró `FragmentoRepository`.
- **`AlmacenVectorial`** (interfaz): el corpus. `guardar`, `buscar(usuarioId, materiaId, vector, modelo, límite, umbral)`, `borrarDeMaterial`, `contarDeMaterial`, `contarDeUsuario` y `disponible`. Toda operación lleva el `usuarioId`. Dos implementaciones, elegidas con `saap.vectores` (`SAAP_VECTORES`):
  - `QdrantAlmacenVectorial` (por defecto): habla con Qdrant por su API REST con el cliente HTTP de Spring (sin librerías nuevas). Al arrancar (`ApplicationReadyEvent`) crea la colección `saap_corpus` (512 dimensiones, coseno) y los índices de payload si no existen, sin cortar el arranque si Qdrant no está. El id de cada punto es un UUID determinístico del material y el orden (reindexar reemplaza, no duplica). Cualquier falla se traduce a `CorpusNoDisponibleException`.
  - `AlmacenVectorialEnMemoria`: lo mismo en un mapa en memoria, para tests y ensayos sin Docker (arranca vacío, no persiste).
- **`ConfiguracionQdrant`:** parámetros (`saap.qdrant.*`: url, colección, dimensiones, timeouts).
- **`RecuperadorFragmentos`:** `buscar(usuarioId, materiaId, pregunta)`: vectoriza la pregunta y le pide al `AlmacenVectorial` los 5 fragmentos más parecidos del usuario que superen el umbral (0,30, como `score_threshold` de Qdrant). Ignora los fragmentos de otro modelo de embeddings. `corpusVacio(usuarioId)` dice si el estudiante todavía no agregó nada.
- **`ExtractorTexto`** (interfaz): saca el texto de un archivo. `ExtractorTextoLocal` lee `.txt` y `.md` (UTF-8, o ISO-8859-1 si no es UTF-8 válido). `ExtractorTextoDocumentos` hace PDF, Word y PowerPoint **en la propia máquina, sin llamar a ninguna API**, con un método por formato: `leerPdf` (Apache PDFBox), `leerDocx` (Apache POI: recorre los párrafos y las tablas en orden, una fila por línea con las celdas separadas por « | »), `leerPptx` (texto de cada diapositiva, con tablas y grupos de formas, bajo un título «Diapositiva N»), y `leerDoc` y `leerPpt` para los formatos viejos de Office (`poi-scratchpad`). Cuidados: tope de 500 páginas por PDF y de 2.000.000 de caracteres de texto (si se pasa, se rechaza con un mensaje claro en lugar de cortar en silencio); los límites de `ZipSecureFile` de POI contra zips que se descomprimen enormes; y cualquier archivo roto, vacío o con extensión engañosa lanza `ExtraccionTextoException` (el material queda en `ERROR` y el backend sigue). Los problemas que la estudiante puede resolver (PDF con contraseña, demasiado largo) usan `ArchivoNoProcesableException` y se le muestran tal cual; el resto muestra el mensaje genérico «Ocurrió un error al intentar cargar tu material, intenta más tarde» y el detalle queda en el log. Un PDF escaneado no tiene texto: queda `ERROR` con el aviso del PDF escaneado (no se hace OCR). Planillas e imágenes no se indexan. Además calcula un **aviso de páginas sin texto**: en un PDF un `PDFTextStripper` propio (`LectorConConteo`) anota cuánto texto salió de cada página, y en un PowerPoint se mide cada diapositiva; si hay al menos 5 y la mitad o más tiene menos de 40 caracteres, `extraerConAviso` devuelve un `TextoExtraido` con el aviso, que `IndexadorMaterial` guarda en `indexadoMotivo` (el material igual queda en la biblioteca). Ver `docs/12-plan-rag.md`, sección 14.
- **`LimpiadorDeTexto`:** saca los diagramas dibujados con caracteres del texto de PDF, Word y PowerPoint: descarta las líneas de pura decoración (`+-----+`), deja el texto de las cajas sin sus bordes y pasa `──>` a `→`. Lógica pura, con reglas conservadoras (ver `docs/12-plan-rag.md`, sección 12). Lo usa `ExtractorTextoDocumentos`.
- **`IndexadorMaterial`:** une todo, **a pedido del estudiante**: `agregarAlCorpus(usuarioId, materialId)` (extractor → `Fragmentador` → embeddings → `AlmacenVectorial`) y `quitarDelCorpus`. El estado queda en el material (`EstadoIndexado`: `SIN_INDEXAR`, `INDEXANDO`, `EN_CORPUS`, `ERROR`). Verifica que Qdrant responda **antes** de gastar la extracción y los embeddings. Un conjunto de materiales «en proceso» evita que se indexe dos veces el mismo a la vez (409 `INDEXADO_EN_CURSO`). Si falla la extracción o los embeddings, queda `ERROR` con el motivo y se borran los fragmentos viejos (un material con error no está en el corpus); si Qdrant cae, se restaura el estado anterior y se lanza `CorpusNoDisponibleException` (503). Agregar de nuevo reemplaza los fragmentos. Videos, enlaces y archivos sin texto dan `MaterialNoIndexableException` (409).
- **Borrado en cascada:** `MaterialService.borrar` (usado al borrar un material, una unidad o una materia) también borra los fragmentos del corpus (`almacenVectorial.borrarDeMaterial`), para que el agente no cite material que ya no existe.
- **`CorpusService` / `CorpusController`:** `GET /api/corpus` devuelve `{materiales, fragmentos}` del usuario (cuenta los materiales `EN_CORPUS` en Mongo y los fragmentos en Qdrant).
- **Endpoints en `MaterialController`:** `POST /api/materiales/{id}/indexar` (agregar), `DELETE /api/materiales/{id}/indexar` (quitar) y, al crear un material, el parámetro opcional `agregarAlCorpus`.
- **`ConfiguracionOpenAi` / `ConfiguracionRag`:** parámetros (`application.yml`, `saap.openai.*` y `saap.rag.*`).

**Preguntas:** ¿por qué se fragmenta el texto? (un vector por apunte entero sería un promedio que no se parece a ninguna pregunta); ¿qué es un embedding? (una lista de 512 números que representa el significado de un texto: textos parecidos dan vectores parecidos); ¿por qué no usan una base vectorial? (por el volumen, comparar en memoria tarda milisegundos y evita sumar tecnología); ¿qué pasa si ningún fragmento es parecido? (la lista queda vacía y el agente no inventa).

---

## 6. Frontend

Está en `frontend/src/`. Es una aplicación de una sola página (SPA) con React.

### 6.1 Arranque y estructura

```
src/
├── main.jsx            punto de entrada: carga estilos, aplica el tema, monta <App/> con Router y AuthProvider
├── App.jsx             define las rutas y el contenedor general (cabecera, contenido, avisos)
├── api/                funciones que llaman al backend (una por módulo)
├── context/            AuthContext: la sesión
├── pages/              una pantalla por archivo
├── components/         piezas reutilizables (formularios, calendario, cronómetro, gráficos...)
│   ├── ui/             el sistema de diseño: Boton, Tarjeta, Campo, Dialogo, Aviso...
│   └── graficos/       gráficos del dashboard hechos a mano
├── utils/              funciones auxiliares (fechas, colores, tema, formatos)
└── styles/             CSS propio: tokens, base, layout, ui, paginas
```

- **`main.jsx`:** importa las fuentes y los 5 archivos CSS, llama a `aplicarTemaInicial()` **antes** de mostrar nada (para que no haya parpadeo entre tema claro y oscuro) y renderiza `BrowserRouter > AuthProvider > App`.
- **`App.jsx`:** `<Routes>` con las rutas:

| Ruta | Pantalla | ¿Requiere sesión? |
|---|---|---|
| `/` | `InicioPage` (portada si no hay sesión; panel si la hay) | no |
| `/login`, `/registro` | `LoginPage`, `RegistroPage` | no |
| `/materias`, `/materias/:id` | `MateriasPage`, `MateriaDetallePage` | sí |
| `/material` | `MaterialPage` | sí |
| `/disponibilidad` | `DisponibilidadPage` | sí |
| `/plan` | `PlanPage` | sí |
| `/estudio` | `EstudioPage` | sí |
| `/dashboard` | `DashboardPage` | sí |
| `/agente` | `AgentePage` | sí |
| `/alertas` | `AlertasPage` | sí |

  «Requiere sesión» = envuelta en `RutaProtegida`, que redirige a `/login` si no hay sesión. También monta el `Toaster` (avisos emergentes) con los colores del tema.

### 6.2 La capa de API (`src/api/`)

- **`cliente.js`** es la pieza central: `apiFetch(ruta, opciones)` agrega el header `Authorization: Bearer <token>` (el token se lee de `localStorage`), pone `Content-Type: application/json` (salvo que el cuerpo sea un `FormData`, porque en ese caso lo fija el navegador), y **traduce los errores del backend** a un `ErrorApi(codigo, mensaje, detalles)`. Si la respuesta es 204 devuelve `null`. `apiBlob` baja un archivo con el token (lo usa el visor de material, porque un enlace común no puede mandar el header).
- Un archivo por módulo, con una función por endpoint: `auth.js`, `materias.js`, `disponibilidad.js`, `planes.js`, `sesiones.js`, `dashboard.js`, `agente.js`, `alertas.js`, `materiales.js`. Son muy cortos a propósito.
- En desarrollo, `vite.config.js` redirige `/api` a `localhost:8080`, por eso el frontend llama a rutas relativas (`/api/...`) y no hay problemas de CORS.

### 6.3 Sesión: `AuthContext`

Guarda el usuario (`id`, `nombre`, `email`) y el token. `login` y `registrarse` llaman a la API y guardan; `logout` borra todo. `estaAutenticado` exige que haya usuario **y** token. Se lee al arrancar de `localStorage`, así que la sesión sobrevive a recargar la página. Cualquier componente lo usa con `useAuth()`.

### 6.4 Pantallas (`src/pages/`)

| Pantalla | Qué hace | Endpoints que usa |
|---|---|---|
| `InicioPage` | Portada sin sesión (presentación y estado del servidor). Con sesión: panel con saludo, cifras, «tu próxima sesión», próximas evaluaciones y accesos rápidos | `/health` (portada), `/materias`, `/planes/activo` |
| `LoginPage`, `RegistroPage` | Formularios (dentro de `AuthLayout`); muestran errores del backend | `/auth/login`, `/auth/registro` |
| `MateriasPage` | Tarjetas de materias con progreso y próxima evaluación; alta en un diálogo (`FormularioMateria`) | `/materias` |
| `MateriaDetallePage` | Unidades con su avance editable, **agregar unidad**, **eliminar unidad** (desde la edición, con un aviso que informa cuántos materiales se borran con ella), evaluaciones con cuenta regresiva en colores, carga de nota, **cambio de fecha** y **eliminación** (con avisos), **material de la materia**, archivar, cerrar con nota final, eliminar con confirmación | `/materias/{id}...`, `/materiales` |
| `DisponibilidadPage` | Pestañas «Semana tipo» (bloques por día) y «Excepciones puntuales» | `/disponibilidad...` |
| `PlanPage` | Plan vigente en el calendario y sus cifras; generar propuesta (elegir el tipo de plan y el modo **Automático** o **Personalizado**; en este último `SelectorMateriasPlan` permite tildar materias y temas) y confirmarla o descartarla (se confirma exactamente el pedido que se usó para la propuesta, guardado en `pedidoPropuesta`); «No la cumplí» y «Recalcular plan» → comparación → confirmar o rechazar. Acepta una propuesta o replanificación que llegan desde el chat o una alerta (`location.state`) | `/planes/generar`, `/confirmar`, `/activo`, `/eventos`, `/{id}/actualizar` |
| `EstudioPage` | Según el estado muestra: formulario para iniciar, cronómetro de la sesión en curso o valoración de la que se acaba de cerrar; debajo, el historial. Registro manual en un diálogo | `/sesiones...` |
| `DashboardPage` | Cifras principales, horas (día/semana/mes, gráfico o tabla), por materia, progreso, cumplimiento, notas; filtros por período y materia; tarjeta de resumen | `/dashboard` |
| `AgentePage` | Chat: burbujas, sugerencias, indicador de escritura, tarjetas con botones de acción, aviso de modo simulado o de IA no conectada, «Nueva conversación». **RAG:** si la respuesta trae `fuentes`, las muestra como etiquetas azules con ícono de libro debajo de la burbuja | `/agente/chat`, `/historial`, `/estado`; y los de las acciones |
| `AlertasPage` | Lista de alertas, marcar leída, «Replanificar» (lleva al Plan con `recalcular`) y «Revisar ahora» | `/alertas...` |
| `MaterialPage` | Todo el material con búsqueda global y filtro por materia | `/materiales`, `/materias` |

**Patrón común de una pantalla:** un `useEffect` carga los datos al entrar; hay estados `cargando`, `error` y los datos; mientras carga se muestra un `Esqueleto`; los errores van a `MensajeError`; las acciones llaman a una función de `api/`, avisan con `toast` y recargan.

### 6.5 Componentes con lógica propia

- **`CalendarioPlan`**: muestra el plan **de a una semana**, con flechas. Abre en la semana de hoy (o la más cercana dentro del plan). Cada actividad usa el color de su materia; las pendientes tienen «Estudiar» y «No la cumplí». Resalta las actividades nuevas de una replanificación.
- **`CronometroSesion`** (pomodoro): el servidor informa cuántos segundos van transcurridos y el componente cuenta desde ahí con un `setInterval` de 1 segundo (los segundos ya no incluyen las pausas; con la sesión en pausa el reloj no avanza, y cada vez que el servidor devuelve la sesión actualizada, al pausar o reanudar, se vuelve a medir desde ese valor). Los botones son **Pausar/Reanudar**, **Finalizar** e **Interrumpir**; al interrumpir se ofrece **Retomar la sesión** (también en el historial, mientras `sePuedeRetomar`). `utils/estudio.js` (`fasePomodoro`) calcula en qué fase se está: concentración, descanso o completo, y cuántos **tomates** se ganaron (uno por bloque cumplido, 4 en total). Al cambiar de fase suena un aviso (`sonarAviso`) y se muestra una notificación del navegador. Dibuja un **anillo SVG** de progreso. Esta lógica es el espejo, en el navegador, de `CalculoPomodoro` del backend.
- **`FormularioInicioSesion`**, **`FormularioValoracion`** (estrellas), **`FormularioManual`**, **`HistorialSesiones`**.
- **`PanelMaterial`**, **`FormularioMaterial`**, **`ListaMaterial`**: material con búsqueda (con una espera de 300 ms después de escribir para no pedir a cada tecla), formulario según el tipo, visor de PDF e imágenes en un diálogo (el archivo se baja con `apiBlob` y se muestra con una URL temporal) y descarga. **Corpus de conocimiento:** `PanelMaterial` muestra el resumen «Tu corpus de conocimiento: N materiales · M fragmentos» (`GET /api/corpus`) y el filtro «Solo en el corpus»; `FormularioMaterial` tiene la casilla «Agregar al corpus de conocimiento» (desmarcada por defecto, solo para archivos); `ListaMaterial` muestra para cada archivo su estado (`etiquetaIndexado` en `utils/material.js`: «En el corpus», «No está en el corpus», «Indexando…», «Error al indexar») y el botón que corresponde: **Agregar al corpus** / **Reintentar** (`agregarAlCorpus` en `api/materiales.js`) o **Quitar del corpus** (con diálogo de confirmación). El indexado es sincrónico y puede tardar varios segundos: el botón muestra un indicador de carga y un `useRef(Set)` con los ids en proceso impide dispararlo dos veces. Videos, enlaces y archivos sin texto tienen el botón deshabilitado con la explicación (`indexable` e `indexableMotivo` del backend). `AgentePage` entiende la acción `IR_MATERIAL` («Ir a Material»). `InicioPage` muestra también el estado de Qdrant.
- **`CampanaAlertas`**: la campana de la cabecera con el número de alertas sin leer; se actualiza al cambiar de pantalla, cada minuto y cuando otra pantalla dispara el evento `saap:alertas`.
- **`ResumenAgente`**: tarjeta del dashboard; el resumen se genera **con un botón** (cada resumen es una llamada a la IA).
- **`BarraNavegacion`**: cabecera con la marca, las secciones, la campana, el botón de tema y el menú de la cuenta (con «Cerrar sesión»). En el celular las secciones pasan a una barra fija abajo (5 secciones y un menú «Más»); en pantallas medianas, las secciones no abiertas muestran solo el ícono.
- **`graficos/`**: gráficos **hechos a mano**, sin librería: `GraficoColumnas` (HTML y CSS), `GraficoLinea` (SVG), `BarrasHorizontales`, `BarraApilada`, y `TarjetaGrafico` (con el botón para ver los mismos datos como **tabla**, la vista accesible). Son accesibles: tooltips con mouse y teclado, y descripciones para lectores de pantalla.

### 6.6 El sistema de diseño

- **`styles/tokens.css`**: **todas** las variables (colores, radios, sombras, tipografía, los 8 colores de materia y el rojo tomate del pomodoro), con tema claro y oscuro (`data-theme="dark"`). Para cambiar el aspecto de toda la app alcanza con editar este archivo.
- `base.css` (reinicio y formularios), `layout.css` (cabecera, navegación, grillas), `ui.css` (componentes reutilizables) y `paginas.css` (lo propio de cada pantalla).
- **`components/ui/`**: `Boton`, `Tarjeta`, `Campo`, `Etiqueta`, `Aviso`, `EstadoVacio`, `Esqueleto`, `Estrellas`, `InsigniaMateria`, `EncabezadoPagina` y los basados en **Radix UI** (componentes accesibles *sin estilo*: el aspecto lo pone el CSS propio): `Dialogo`, `Segmentado`, `Casilla`, `Interruptor`, `Progreso`, `Pista`. Radix aporta el comportamiento difícil (foco, teclado, lectores de pantalla); el aspecto es todo CSS legible en un solo lugar.
- **Tema:** `utils/tema.js` aplica el atributo `data-theme` y recuerda la elección; si no hay ninguna usa la del sistema operativo.
- **Color por materia:** `utils/colores.js` devuelve siempre la misma clase para una materia (según su id, entre 8 colores).
- **Responsive:** la grilla se apila, la navegación pasa abajo, el calendario muestra los días en lista; sin scroll horizontal.

### 6.7 Utilidades (`src/utils/`)

`fechas.js` (formatos de fechas sin conversión de zona), `estudio.js` (reloj, fases del pomodoro, formatos de horas), `colores.js`, `tema.js`, `actividades.js` (`claveActividad`: identifica «la misma» actividad entre dos planes, igual que `ComparadorPlanes`), `graficos.js` (escalas «redondas» y formatos) y `material.js` (íconos y formatos del material).

**Preguntas que te pueden hacer:** ¿cómo sabe el frontend si hay sesión? (token y usuario en `localStorage`; `RutaProtegida`); ¿cómo se manejan los errores del backend? (`ErrorApi` y `MensajeError`); ¿por qué gráficos hechos a mano? (sin dependencias, controlados y accesibles, y se pueden explicar línea por línea); ¿qué hace Radix y qué hacés vos? (comportamiento vs. aspecto); ¿por qué no hay Redux? (el estado de cada pantalla es local y lo único global es la sesión, que se resuelve con un contexto).

---

## 7. Cómo se conectan frontend y backend

### 7.1 Una acción de punta a punta: «Confirmar plan»

1. En `PlanPage`, el botón «Confirmar plan» ejecuta `manejarConfirmar`.
2. Eso llama a `confirmarPlan(propuesta.tipo)` de `api/planes.js`.
3. `apiFetch` hace `POST /api/planes/confirmar` con `{tipo}` y el header `Authorization: Bearer <token>`.
4. Vite redirige `/api` al backend (`localhost:8080`).
5. `JwtAuthFilter` valida el token y deja el id del usuario como principal.
6. `PlanController.confirmar` recibe `@AuthenticationPrincipal Integer usuarioId` y el `PlanRequest` validado.
7. `PlanService.confirmar`: arma la `EntradaMotor` (`calcular`), llama a `MotorPlanificacion.planificar`, pasa el plan anterior a `REEMPLAZADO`, guarda el nuevo plan con sus actividades (en UTC) y devuelve un `PlanResponse`.
8. La respuesta vuelve; `PlanPage` hace `setPlan(...)`, limpia la propuesta y muestra un `toast`.
9. Si algo falla (por ejemplo, falta información), el backend responde `{codigo: "INFORMACION_INSUFICIENTE", ...}`, `apiFetch` lanza un `ErrorApi` y `PlanPage` lo muestra con `MensajeError` y un enlace a cargar los datos.

### 7.2 Tabla de endpoints

| Módulo | Endpoints |
|---|---|
| Auth | `POST /api/auth/registro`, `POST /api/auth/login` |
| Salud | `GET /api/health` |
| Materias | `POST/GET /api/materias`, `GET/PUT/DELETE /api/materias/{id}`, `PUT .../archivar`, `PUT .../nota-final`, `POST .../unidades`, `DELETE .../unidades/{id}`, `PUT .../unidades/{id}/progreso`, `PUT .../evaluaciones/{id}/nota`, `PUT .../evaluaciones/{id}/fecha`, `DELETE .../evaluaciones/{id}` |
| Disponibilidad | `POST/GET /api/disponibilidad`, `POST /api/disponibilidad/excepciones`, `DELETE /api/disponibilidad/{id}` |
| Plan | `POST /api/planes/generar`, `POST /api/planes/confirmar`, `GET /api/planes/activo`, `POST /api/planes/eventos`, `PUT /api/planes/{id}/actualizar` |
| Sesiones | `POST /api/sesiones/iniciar`, `PUT .../{id}/finalizar`, `PUT .../{id}/pausar`, `PUT .../{id}/reanudar`, `PUT .../{id}/retomar`, `PUT .../{id}/valorar`, `POST .../manual`, `GET /api/sesiones`, `GET .../en-curso` |
| Dashboard | `GET /api/dashboard?desde=&hasta=&materiaId=` |
| Agente | `POST /api/agente/chat`, `GET/DELETE /api/agente/historial`, `GET /api/agente/resumen`, `GET /api/agente/estado` |
| Alertas | `GET /api/alertas`, `PUT /api/alertas/{id}/leida`, `POST /api/alertas/evaluar` |
| Material | `POST /api/materiales` (multipart; solo guarda, con `agregarAlCorpus` opcional), `GET /api/materiales`, `GET /api/materiales/{id}/archivo`, `DELETE /api/materiales/{id}` |
| Corpus | `POST /api/materiales/{id}/indexar` (agregar al corpus), `DELETE /api/materiales/{id}/indexar` (quitar), `GET /api/corpus` (resumen) |

(Detalle y ejemplos: `docs/05-arquitectura-y-api.md`.)

### 7.3 Cómo se conectan entre sí los módulos del backend

- `agente` usa `planificacion` (`PlanService`, `DisponibilidadService`) y `metricas` (`DashboardService`): el chat **reutiliza** los servicios del sistema, no los duplica.
- `academico` usa `material` (al borrar una materia).
- `estudio` usa `planificacion` (para marcar actividades cumplidas).
- `metricas` y `agente` leen datos de `estudio`, `planificacion` y `academico` solo para consultar.

---

## 8. Tests y pruebas

**Backend (`cd backend && mvn verify`): 333 tests** en `backend/src/test/java/`. Son pruebas con *Mockito* (repositorios simulados) más una prueba de arranque con las bases reales (`SaapApplicationTests`). Lo que cubre cada grupo:

| Grupo | Tests | Qué verifica |
|---|---|---|
| `planificacion/motor` | 45 | Los dos planificadores y el comparador: reparto por ritmo, repaso, aprendizaje, topes, informe de viabilidad, determinismo |
| `planificacion/service` | 47 | `PlanService` y `DisponibilidadService` |
| `estudio/service` | 43 | Sesiones y el cálculo del pomodoro |
| `metricas/service` | 18 | El dashboard |
| `academico/service`, `auth/service` | 29 | Materias y autenticación |
| `agente/ia` | 41 | El cliente de Kimi (contra un servidor HTTP local, **nunca la API real**) y el asistente simulado |
| `agente/service` | 64 | Chat, seguimiento, resumen y alertas, con un agente falso (`FakeAgenteIA`) |
| `material/service` | 41 | Material y almacenamiento (con una carpeta temporal real) |

**Casos de aceptación (`pruebas/`): 110 casos** contra la API real, uno por flujo o excepción de los 10 casos de uso, más seguridad. La planilla está en `docs/08-planilla-de-casos-de-prueba.md` (se genera sola). Detalle de cómo correrlos: `pruebas/README.md`.

**Pruebas de interfaz (`pruebas/navegador/`):** 12 suites con un Chrome real (Playwright) y el **ensayo completo de la demo** (`ensayo_demo.mjs`, que incluye los pasos del RAG: explicar con el material citando la fuente, rechazar «haceme el TP» y avisar cuando el tema no está en el material). En el motor, `PlanificadorAprendizaje.avisarSiElRitmoNoAlcanza` agrega un aviso cuando la fecha de fin no alcanza por el tope de 3 sesiones de 2 h por semana y materia aunque sobre tiempo libre (casos `CU03-N17`; ver `docs/algoritmo-planificador.md`).

**Qué mirar para aprender a leer un test:** `MotorPlanificacionTest` (entradas simples, resultados verificables) y `FakeAgenteIA` (cómo se simula la IA sin llamar a nadie).

---

## 9. Decisiones de diseño y sus porqués

| Decisión | Por qué | Alternativa descartada |
|---|---|---|
| El plan lo calcula un motor propio | Determinista, probable con tests, sin costo ni dependencia de internet | Que lo calcule Kimi (hay código comentado en `PlanificacionConKimi`) |
| La IA solo interpreta y redacta | Seguridad y previsibilidad: no puede hacer nada fuera de una lista cerrada | Darle acceso directo a modificar datos |
| `confirmar` recalcula en el servidor | No confiar en un cronograma enviado por el cliente | Guardar lo que manda el navegador |
| Propuestas sin guardar + confirmación | El estudiante decide; no se pierde el plan vigente por un cálculo | Guardar directo |
| Las alertas las detectan reglas | Predecibles y testeables; la IA solo redacta | Que la IA decida cuándo alertar |
| Fallbacks en los 3 usos de IA | El sistema sirve aunque Kimi falle | Mostrar un error |
| Cronómetro en el servidor | Sobrevive a recargas, no se manipula | Cronómetro solo en el navegador |
| Dos bases de datos | Cada una para lo que mejor hace | Todo en PostgreSQL |
| Solo Flyway modifica el esquema | Cambios versionados y repetibles | `ddl-auto=update` |
| UTC en la base, hora local en pantalla | Datos consistentes sin importar dónde corra | Guardar hora local |
| DTOs como `record` | Inmutables, claros, separan API de entidades | Exponer entidades |
| Búsqueda de material en memoria | Sin tildes ni mayúsculas, simple | Índice de texto de Mongo (busca palabras completas) |
| Gráficos hechos a mano | Sin dependencias, accesibles, explicables | Una librería de gráficos |
| CSS propio + Radix | Aspecto bajo tu control; Radix aporta accesibilidad | Una librería con estilo (Material UI) |
| Proveedor de IA configurable (`simulado`) | Ensayos y plan B de la demo sin internet | Depender siempre de Kimi |

---

## 10. Limitaciones que conviene conocer

Decilas vos antes de que te las pregunten.

- **La integración con Kimi no se probó con una API key real.** Está construida según la documentación oficial y probada contra un servidor local; falta la prueba de punta a punta con la IA de verdad (pausada).
- **El token JWT está en `localStorage`**: es práctico, pero si hubiera un fallo de seguridad que permita ejecutar scripts en la página (XSS), podría leerse. Una alternativa más robusta son las cookies `HttpOnly`.
- **No hay refresco de token**: a las 12 horas hay que iniciar sesión de nuevo.
- **Un solo rol (estudiante)**, sin perfil docente ni administración (fuera de alcance por el Acta).
- **El tipo de archivo se valida por la extensión**, no por el contenido.
- **Sin visor para Word, PowerPoint o Excel**: se descargan (versión mínima de CU-08).
- **La búsqueda de material filtra en memoria**: bien para cientos de materiales, no para miles.
- **Los archivos subidos no tienen copia de seguridad**: viven en `uploads/`.
- **El scheduler corre dentro del backend**: si hubiera varias instancias, cada una evaluaría los mismos usuarios (la clave de alerta evita duplicados, pero no es una solución para escalar).
- **El historial del chat solo conserva el texto**: los botones de una propuesta no se guardan y desaparecen al recargar.
- **Pensado para uso local** (sin nube, por restricción del proyecto).

---

## 11. Preguntas generales de defensa

- **¿Cuál es el aporte principal?** Un sistema que *genera y adapta* el plan de estudio automáticamente (motor de planificación con replanificación) y lo acompaña con un agente de IA acotado a planificación y seguimiento, que degrada con elegancia si la IA falla.
- **¿Qué es lo más difícil del proyecto?** El motor de planificación (asignar sesiones respetando disponibilidad, plazos y prioridades) y la replanificación sin perder lo ya cumplido; y limitar a la IA a una lista cerrada de acciones.
- **¿Cómo garantizás que un estudiante no vea datos de otro?** El id del usuario sale del token, todas las consultas se filtran por él, y hay un caso de prueba de aislamiento por módulo.
- **¿Cómo sabés que funciona?** 333 tests unitarios y de integración, 110 casos de aceptación ejecutados contra la API real en tres modos del asistente, pruebas de interfaz con navegador real y un ensayo completo de la demo.
- **¿Qué mejorarías?** Probar Kimi real y ajustar los *prompts*; mover el token a cookies `HttpOnly`; visor para más tipos de archivo; copias de seguridad de los archivos; notificaciones; versión móvil nativa (hoy es responsive).
- **¿Qué pasa si hay un error inesperado en el backend?** Se registra y el usuario ve un mensaje; los casos conocidos devuelven códigos estables y el frontend los muestra sin romper la pantalla.

---

### Anexo: dónde buscar cada cosa

| Quiero entender... | Archivo |
|---|---|
| Cómo se valida el token | `backend/.../auth/filter/JwtAuthFilter.java`, `auth/service/JwtService.java` |
| El algoritmo del plan | `backend/.../planificacion/motor/PlanificadorPorExamen.java` y `PlanificadorAprendizaje.java` (fachada: `MotorPlanificacion.java`) |
| Cómo se calculan los huecos libres | `.../motor/ProyectorDisponibilidad.java` |
| Cómo se replanifica | `.../planificacion/service/PlanService.java` (`proponerReplanificacion`, `actualizar`) |
| El pomodoro (backend) | `.../estudio/service/CalculoPomodoro.java` |
| El pomodoro (frontend) | `frontend/src/utils/estudio.js`, `components/CronometroSesion.jsx` |
| Cómo responde con el material (RAG) | `.../agente/service/AgenteService.java` (`consultarMaterial`), `material/rag/RecuperadorFragmentos.java`, `agente/ia/PromptsAgente.java` (`sistemaMaterial`) |
| Qué puede hacer la IA | `.../agente/ia/PromptsAgente.java`, `agente/service/AgenteService.java` (`ejecutar`) |
| Las reglas de alertas | `.../agente/service/SeguimientoService.java` |
| Cómo se manejan los errores | `.../common/excepcion/ManejadorGlobalExcepciones.java`, `frontend/src/api/cliente.js` |
| El esquema de la base | `docs/03-schema-postgres.sql`, `backend/src/main/resources/db/migration/` |
| Subida y descarga de archivos | `.../material/service/AlmacenArchivos.java`, `MaterialService.java` |
| El dashboard | `.../metricas/service/DashboardService.java`, `frontend/src/pages/DashboardPage.jsx` |
| El diseño visual | `frontend/src/styles/tokens.css`, `components/ui/` |
| La configuración | `backend/src/main/resources/application.yml`, `.env.example` |
