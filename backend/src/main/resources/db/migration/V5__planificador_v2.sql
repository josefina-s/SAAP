-- Planificador v2 (rediseno del motor de planificacion, CU-03 y CU-04).
--
--  * plan_estudio.modo pasa a llamarse alcance (AUTOMATICO o PERSONALIZADO), y se
--    guardan los topes de horas pedidos (tope_horas_diarias / tope_horas_semanales)
--    para que al replanificar el plan no los pierda.
--  * plan_unidad reemplaza a plan_seleccion: que unidades incluye el plan y contra
--    que evaluacion se planifican (NULL en un plan por aprendizaje). Todas las
--    unidades de una misma materia dentro de un plan comparten la misma evaluacion
--    (una evaluacion objetivo por materia): eso lo controla PlanService.
--  * actividad_planificada.tipo (ESTUDIO o REPASO) y .motivo (por que se puso esa
--    actividad ese dia, en una frase).
--  * unidad.horas_estimadas: opcional; si es NULL el motor usa las horas base.

ALTER TABLE plan_estudio RENAME COLUMN modo TO alcance;
ALTER TABLE plan_estudio ADD COLUMN tope_horas_diarias DECIMAL(4,2) CHECK (tope_horas_diarias > 0);
ALTER TABLE plan_estudio ADD COLUMN tope_horas_semanales DECIMAL(5,2) CHECK (tope_horas_semanales > 0);

CREATE TABLE plan_unidad (
  id             SERIAL PRIMARY KEY,
  plan_id        INT NOT NULL REFERENCES plan_estudio(id) ON DELETE CASCADE,
  unidad_id      INT NOT NULL REFERENCES unidad(id) ON DELETE CASCADE,
  evaluacion_id  INT REFERENCES evaluacion(id) ON DELETE SET NULL,
  UNIQUE (plan_id, unidad_id)
);

CREATE INDEX idx_plan_unidad_plan ON plan_unidad (plan_id);

-- Los planes personalizados guardados con plan_seleccion pasan a plan_unidad. En un
-- plan por examen la evaluacion objetivo es la proxima evaluacion sin nota de la materia.
INSERT INTO plan_unidad (plan_id, unidad_id, evaluacion_id)
SELECT s.plan_id, s.unidad_id,
       CASE WHEN p.tipo = 'POR_EXAMEN' THEN
         (SELECT e.id FROM evaluacion e
           WHERE e.materia_id = s.materia_id AND e.nota IS NULL AND e.fecha > p.fecha_inicio
           ORDER BY e.fecha LIMIT 1)
       END
  FROM plan_seleccion s
  JOIN plan_estudio p ON p.id = s.plan_id
 WHERE s.unidad_id IS NOT NULL;

DROP TABLE plan_seleccion;

ALTER TABLE actividad_planificada
  ADD COLUMN tipo VARCHAR(10) NOT NULL DEFAULT 'ESTUDIO' CHECK (tipo IN ('ESTUDIO','REPASO'));
ALTER TABLE actividad_planificada ADD COLUMN motivo VARCHAR(255);

ALTER TABLE unidad ADD COLUMN horas_estimadas DECIMAL(4,1) CHECK (horas_estimadas > 0);
