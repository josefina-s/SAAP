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
  progreso    SMALLINT     NOT NULL DEFAULT 0 CHECK (progreso BETWEEN 0 AND 100)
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
                            CHECK (estado IN ('ACTIVO','REEMPLAZADO','DESCARTADO')),
  fecha_creacion            TIMESTAMP    NOT NULL DEFAULT now(),
  fecha_inicio              DATE         NOT NULL,
  fecha_fin                 DATE         NOT NULL,
  objetivo_horas_diarias    DECIMAL(4,2),
  objetivo_horas_semanales  DECIMAL(5,2),
  CHECK (fecha_fin >= fecha_inicio)
);

-- A lo sumo un plan ACTIVO por usuario.
CREATE UNIQUE INDEX uq_plan_activo_por_usuario
  ON plan_estudio (usuario_id) WHERE estado = 'ACTIVO';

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
  CHECK (fecha_fin > fecha_inicio)
);

CREATE TABLE sesion_estudio (
  id                 SERIAL PRIMARY KEY,
  materia_id         INT         NOT NULL REFERENCES materia(id),
  actividad_id       INT         REFERENCES actividad_planificada(id),
  modo               VARCHAR(20) NOT NULL
                     CHECK (modo IN ('ESTUDIO','POMODORO','MANUAL')),
  estado             VARCHAR(20) NOT NULL
                     CHECK (estado IN ('EN_CURSO','FINALIZADA','INTERRUMPIDA')),
  fecha_inicio       TIMESTAMP   NOT NULL,
  fecha_fin          TIMESTAMP,
  duracion_minutos   INT,
  objetivo           VARCHAR(255),
  objetivo_cumplido  BOOLEAN,
  valoracion         SMALLINT    CHECK (valoracion BETWEEN 1 AND 5)
);

CREATE TABLE alerta (
  id               SERIAL PRIMARY KEY,
  usuario_id       INT        NOT NULL REFERENCES usuario(id),
  plan_id          INT        REFERENCES plan_estudio(id),
  fecha            TIMESTAMP  NOT NULL DEFAULT now(),
  mensaje          TEXT       NOT NULL,
  sugerencia       TEXT,
  generada_con_ia  BOOLEAN    NOT NULL DEFAULT TRUE,   -- false si Kimi fallo y se genero por reglas
  leida            BOOLEAN    NOT NULL DEFAULT FALSE
);

-- Indices para las consultas frecuentes
CREATE INDEX idx_materia_usuario        ON materia (usuario_id, archivada);
CREATE INDEX idx_unidad_materia         ON unidad (materia_id);
CREATE INDEX idx_evaluacion_materia     ON evaluacion (materia_id, fecha);
CREATE INDEX idx_bloque_usuario         ON bloque_disponibilidad (usuario_id, recurrente);
CREATE INDEX idx_plan_usuario           ON plan_estudio (usuario_id, estado);
CREATE INDEX idx_actividad_plan         ON actividad_planificada (plan_id, fecha_inicio);
CREATE INDEX idx_sesion_materia         ON sesion_estudio (materia_id, fecha_inicio);
CREATE INDEX idx_alerta_usuario         ON alerta (usuario_id, leida);
