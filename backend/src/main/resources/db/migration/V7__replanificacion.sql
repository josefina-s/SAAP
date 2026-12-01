-- Fase B del planificador: historial de replanificaciones, cierre de planes y control de concurrencia.

-- Cada vez que una replanificacion cambia el plan (agrega o quita actividades) queda una fila.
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

CREATE INDEX idx_replanificacion_plan_fecha ON replanificacion (plan_id, fecha);

-- La replanificacion que creo la actividad y la fecha de su ultimo cambio de estado.
ALTER TABLE actividad_planificada
  ADD COLUMN replanificacion_id INT REFERENCES replanificacion(id) ON DELETE SET NULL,
  ADD COLUMN fecha_estado       TIMESTAMP;

-- Las actividades que ya cambiaron de estado arrancan con su fecha de fin (cuando tenian que
-- ocurrir); las PENDIENTE nunca cambiaron de estado y quedan en NULL.
UPDATE actividad_planificada SET fecha_estado = fecha_fin WHERE estado <> 'PENDIENTE';

-- Plan terminado (FINALIZADO), fecha de cierre (tambien para DESCARTADO) y version para el bloqueo optimista.
ALTER TABLE plan_estudio DROP CONSTRAINT plan_estudio_estado_check;
ALTER TABLE plan_estudio ADD CONSTRAINT plan_estudio_estado_check
  CHECK (estado IN ('ACTIVO','REEMPLAZADO','DESCARTADO','FINALIZADO'));
ALTER TABLE plan_estudio
  ADD COLUMN fecha_cierre TIMESTAMP,
  ADD COLUMN version      BIGINT NOT NULL DEFAULT 0;
