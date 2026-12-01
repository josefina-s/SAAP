-- =====================================================================
-- SAAP - Esquema relacional (PostgreSQL 16)
-- Fuente: DER aprobado. En el proyecto se aplica con Flyway, como
-- backend/src/main/resources/db/migration/V1__esquema_inicial.sql
-- Los valores fijos (enums) se validan con CHECK, no con tipos ENUM,
-- para que sea simple de mapear con JPA.
-- =====================================================================

CREATE TABLE usuario (
  id              SERIAL PRIMARY KEY,
  nombre          VARCHAR(100) NOT NULL,
  email           VARCHAR(150) NOT NULL UNIQUE,
  password_hash   VARCHAR(255) NOT NULL,
  fecha_registro  TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE TABLE materia (
  id          SERIAL PRIMARY KEY,
  usuario_id  INT          NOT NULL REFERENCES usuario(id),
  nombre      VARCHAR(150) NOT NULL,
  profesor    VARCHAR(150),
  estado      VARCHAR(20)  NOT NULL DEFAULT 'CURSANDO'
              CHECK (estado IN ('PENDIENTE','CURSANDO','APROBADA','DESAPROBADA')),
  periodo     VARCHAR(20),                         -- ej: 2026-2C
  archivada   BOOLEAN      NOT NULL DEFAULT FALSE,
  dificultad  SMALLINT     CHECK (dificultad BETWEEN 1 AND 5),
  nota_final  DECIMAL(4,2)
);

CREATE TABLE unidad (
  id          SERIAL PRIMARY KEY,
  materia_id  INT          NOT NULL REFERENCES materia(id) ON DELETE CASCADE,
  nombre      VARCHAR(150) NOT NULL,
  orden       SMALLINT     NOT NULL,
  progreso    SMALLINT     NOT NULL DEFAULT 0 CHECK (progreso BETWEEN 0 AND 100),
  horas_estimadas DECIMAL(4,1) CHECK (horas_estimadas > 0)   -- agregado en V5: opcional; si es NULL el motor usa las horas base
);

CREATE TABLE evaluacion (
  id          SERIAL PRIMARY KEY,
  materia_id  INT          NOT NULL REFERENCES materia(id) ON DELETE CASCADE,
  tipo        VARCHAR(20)  NOT NULL
              CHECK (tipo IN ('PARCIAL','FINAL','TP','ENTREGA')),
  titulo      VARCHAR(150) NOT NULL,
  fecha       DATE         NOT NULL,
  peso        SMALLINT,                            -- importancia relativa, para priorizar
  nota        DECIMAL(4,2)
);

-- Disponibilidad horaria:
--   recurrente = true  -> usa dia_semana (1 = lunes ... 7 = domingo), fecha NULL
--   recurrente = false -> excepcion puntual: usa fecha, dia_semana NULL
--   es_disponible = true agrega tiempo libre; false bloquea tiempo
CREATE TABLE bloque_disponibilidad (
  id             SERIAL PRIMARY KEY,
  usuario_id     INT      NOT NULL REFERENCES usuario(id),
  recurrente     BOOLEAN  NOT NULL,
  dia_semana     SMALLINT,
  fecha          DATE,
  hora_inicio    TIME     NOT NULL,
  hora_fin       TIME     NOT NULL,
  es_disponible  BOOLEAN  NOT NULL DEFAULT TRUE,
  CHECK (hora_fin > hora_inicio),
  CHECK (
    (recurrente AND dia_semana IS NOT NULL AND dia_semana BETWEEN 1 AND 7 AND fecha IS NULL)
    OR
    (NOT recurrente AND fecha IS NOT NULL AND dia_semana IS NULL)
  )
);

CREATE TABLE plan_estudio (
  id                        SERIAL PRIMARY KEY,
  usuario_id                INT          NOT NULL REFERENCES usuario(id),
  tipo                      VARCHAR(20)  NOT NULL
                            CHECK (tipo IN ('POR_EXAMEN','APRENDIZAJE')),
  estado                    VARCHAR(20)  NOT NULL
                            CHECK (estado IN ('ACTIVO','REEMPLAZADO','DESCARTADO','FINALIZADO')),   -- FINALIZADO agregado en V7
  fecha_creacion            TIMESTAMP    NOT NULL DEFAULT now(),
  fecha_inicio              DATE         NOT NULL,
  fecha_fin                 DATE         NOT NULL,
  objetivo_horas_diarias    DECIMAL(4,2),
  objetivo_horas_semanales  DECIMAL(5,2),
  alcance                   VARCHAR(20)  NOT NULL DEFAULT 'AUTOMATICO'   -- agregado en V3 como "modo", renombrado en V5
                            CHECK (alcance IN ('AUTOMATICO','PERSONALIZADO')),
  tope_horas_diarias        DECIMAL(4,2) CHECK (tope_horas_diarias > 0),     -- agregado en V5: lo que pidio el estudiante,
  tope_horas_semanales      DECIMAL(5,2) CHECK (tope_horas_semanales > 0),   -- guardado para poder replanificar con el mismo limite
  fecha_cierre              TIMESTAMP,                                  -- agregado en V7: cuando pasó a DESCARTADO o FINALIZADO
  version                   BIGINT       NOT NULL DEFAULT 0,            -- agregado en V7: bloqueo optimista (JPA @Version)
  CHECK (fecha_fin >= fecha_inicio)
);

-- A lo sumo un plan ACTIVO por usuario.
CREATE UNIQUE INDEX uq_plan_activo_por_usuario
  ON plan_estudio (usuario_id) WHERE estado = 'ACTIVO';

-- Unidades que incluye un plan y la evaluacion contra la que se planifican (agregado en V5;
-- reemplaza a plan_seleccion). evaluacion_id es NULL en un plan por aprendizaje. Todas las
-- unidades de una misma materia dentro de un plan comparten la misma evaluacion.
CREATE TABLE plan_unidad (
  id             SERIAL PRIMARY KEY,
  plan_id        INT NOT NULL REFERENCES plan_estudio(id) ON DELETE CASCADE,
  unidad_id      INT NOT NULL REFERENCES unidad(id) ON DELETE CASCADE,
  evaluacion_id  INT REFERENCES evaluacion(id) ON DELETE SET NULL,
  UNIQUE (plan_id, unidad_id)
);

CREATE TABLE actividad_planificada (
  id             SERIAL PRIMARY KEY,
  plan_id        INT        NOT NULL REFERENCES plan_estudio(id) ON DELETE CASCADE,
  materia_id     INT        NOT NULL REFERENCES materia(id),
  unidad_id      INT        REFERENCES unidad(id),
  evaluacion_id  INT        REFERENCES evaluacion(id),
  fecha_inicio   TIMESTAMP  NOT NULL,
  fecha_fin      TIMESTAMP  NOT NULL,
  prioridad      SMALLINT,
  estado         VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE'
                 CHECK (estado IN ('PENDIENTE','CUMPLIDA','NO_CUMPLIDA','REPROGRAMADA')),
  tipo           VARCHAR(10) NOT NULL DEFAULT 'ESTUDIO'      -- agregado en V5
                 CHECK (tipo IN ('ESTUDIO','REPASO')),
  motivo         VARCHAR(255),                               -- agregado en V5: por que se puso esta actividad ese dia
  replanificacion_id INT REFERENCES replanificacion(id) ON DELETE SET NULL,   -- agregado en V7: la replanificacion que la creo
  fecha_estado   TIMESTAMP,                                  -- agregado en V7: ultimo cambio de estado (UTC). En V7 las filas que no
                                                             -- eran PENDIENTE se inicializaron con fecha_fin; las PENDIENTE quedaron en NULL
  CHECK (fecha_fin > fecha_inicio)
);

-- Una fila por cada replanificacion que cambio el plan (agregadas o quitadas). Agregada en V7.
CREATE TABLE replanificacion (
  id               SERIAL PRIMARY KEY,
  plan_id          INT          NOT NULL REFERENCES plan_estudio(id) ON DELETE CASCADE,
  fecha            TIMESTAMP    NOT NULL,
  origen           VARCHAR(20)  NOT NULL
                   CHECK (origen IN ('MANUAL','ASISTENTE','AUTOMATICA')),
  motivo           VARCHAR(30)  NOT NULL
                   CHECK (motivo IN ('DESVIO','SESION_NO_CUMPLIDA','CAMBIO_DISPONIBILIDAD','CAMBIO_EVALUACION','SOLICITUD_USUARIO')),
  detalle          TEXT,
  cant_agregadas   INT          NOT NULL,
  cant_quitadas    INT          NOT NULL,
  cant_sin_cambios INT          NOT NULL,
  hay_sobrecarga   BOOLEAN      NOT NULL
);

CREATE TABLE sesion_estudio (
  id                 SERIAL PRIMARY KEY,
  materia_id         INT         NOT NULL REFERENCES materia(id),
  actividad_id       INT         REFERENCES actividad_planificada(id),
  unidad_id          INT         REFERENCES unidad(id) ON DELETE SET NULL,   -- agregado en V6: la unidad estudiada (opcional)
  modo               VARCHAR(20) NOT NULL
                     CHECK (modo IN ('ESTUDIO','POMODORO','MANUAL')),
  estado             VARCHAR(20) NOT NULL
                     CHECK (estado IN ('EN_CURSO','FINALIZADA','INTERRUMPIDA')),
  fecha_inicio       TIMESTAMP   NOT NULL,
  fecha_fin          TIMESTAMP,
  duracion_minutos   INT,
  objetivo           VARCHAR(255),
  objetivo_cumplido  BOOLEAN,
  valoracion         SMALLINT    CHECK (valoracion BETWEEN 1 AND 5),
  pausa_inicio       TIMESTAMP,                       -- agregado en V8: desde cuando esta en pausa (NULL si corre)
  segundos_pausados  INT         NOT NULL DEFAULT 0   -- agregado en V8: suma de las pausas ya terminadas
);

CREATE TABLE alerta (
  id               SERIAL PRIMARY KEY,
  usuario_id       INT        NOT NULL REFERENCES usuario(id),
  plan_id          INT        REFERENCES plan_estudio(id),
  fecha            TIMESTAMP  NOT NULL DEFAULT now(),
  mensaje          TEXT       NOT NULL,
  sugerencia       TEXT,
  generada_con_ia  BOOLEAN    NOT NULL DEFAULT TRUE,   -- false si Kimi fallo y se genero por reglas
  leida            BOOLEAN    NOT NULL DEFAULT FALSE,
  clave            VARCHAR(120)                          -- agregado en la Etapa 5 (migracion V2): identifica el desvio para no repetir la alerta
);

-- Indices para las consultas frecuentes
CREATE INDEX idx_materia_usuario        ON materia (usuario_id, archivada);
CREATE INDEX idx_unidad_materia         ON unidad (materia_id);
CREATE INDEX idx_evaluacion_materia     ON evaluacion (materia_id, fecha);
CREATE INDEX idx_bloque_usuario         ON bloque_disponibilidad (usuario_id, recurrente);
CREATE INDEX idx_plan_usuario           ON plan_estudio (usuario_id, estado);
CREATE INDEX idx_plan_unidad_plan       ON plan_unidad (plan_id);                -- agregado en V5
CREATE INDEX idx_actividad_plan         ON actividad_planificada (plan_id, fecha_inicio);
CREATE INDEX idx_sesion_materia         ON sesion_estudio (materia_id, fecha_inicio);
CREATE INDEX idx_sesion_unidad          ON sesion_estudio (unidad_id);          -- agregado en V6
CREATE INDEX idx_replanificacion_plan_fecha ON replanificacion (plan_id, fecha);   -- agregado en V7
CREATE INDEX idx_alerta_usuario         ON alerta (usuario_id, leida);
CREATE INDEX idx_alerta_clave           ON alerta (usuario_id, clave, fecha);   -- agregado en la Etapa 5 (migracion V2)

-- ---------------------------------------------------------------------------
-- Historia de las migraciones posteriores a V1 (el esquema de arriba ya es el final)
--   V2  alerta.clave y su indice (Etapa 5).
--   V3  plan personalizado: plan_estudio.modo y la tabla plan_seleccion.
--   V4  corrige V3: un solo tipo para todo el plan.
--   V5  planificador v2 (rediseno del motor, CU-03 y CU-04):
--         - plan_estudio.modo se renombra a alcance; se agregan tope_horas_diarias y tope_horas_semanales.
--         - plan_unidad reemplaza a plan_seleccion (los datos se pasan; en planes por examen la
--           evaluacion objetivo es la proxima de la materia).
--         - actividad_planificada.tipo (ESTUDIO o REPASO) y motivo.
--         - unidad.horas_estimadas (opcional).
--   V6  Fase A del planificador: sesion_estudio.unidad_id (opcional, ON DELETE SET NULL) y su indice.
--       Lo ya estudiado de cada unidad se calcula desde las sesiones reales.
-- Las migraciones reales estan en backend/src/main/resources/db/migration/.
-- ---------------------------------------------------------------------------
--   V7  Fase B del planificador: tabla replanificacion (historial) e indice (plan_id, fecha);
--       actividad_planificada.replanificacion_id y fecha_estado (las filas que no eran PENDIENTE
--       arrancan con fecha_estado = fecha_fin; las PENDIENTE, en NULL);
--       plan_estudio.estado admite FINALIZADO; plan_estudio.fecha_cierre y plan_estudio.version.
--   V8  sesion_estudio.pausa_inicio y segundos_pausados: pausar y reanudar el cronometro (CU-07).
