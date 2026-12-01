-- Fase A del planificador: lo cumplido de cada unidad se calcula desde las sesiones reales.
--
--  * sesion_estudio.unidad_id: la unidad que se estudio en la sesion (opcional). Una sesion
--    iniciada desde una actividad planificada toma la unidad de la actividad; una sesion libre
--    o manual la puede indicar. Sin unidad, la sesion no ajusta el plan.
--    Si se borra la unidad, la sesion se conserva sin unidad.

ALTER TABLE sesion_estudio ADD COLUMN unidad_id INT REFERENCES unidad(id) ON DELETE SET NULL;

CREATE INDEX idx_sesion_unidad ON sesion_estudio (unidad_id);
