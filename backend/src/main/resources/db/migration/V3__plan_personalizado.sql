-- Plan personalizado: el estudiante elige que materias y que temas (unidades)
-- incluir, y para cada materia si se prepara POR_EXAMEN o por APRENDIZAJE.
--
--  * plan_estudio.modo: AUTOMATICO (como hasta ahora: todas las materias en
--    curso con un unico tipo) o PERSONALIZADO.
--  * plan_estudio.tipo pasa a ser opcional: en un plan PERSONALIZADO el tipo
--    es por materia y se guarda en plan_seleccion.
--  * plan_seleccion: lo que eligio el estudiante. Se guarda para que, al
--    replanificar (CU-04), el plan siga incluyendo solo eso.
--    unidad_id es NULL solo para una materia que no tiene unidades cargadas.

ALTER TABLE plan_estudio
  ADD COLUMN modo VARCHAR(20) NOT NULL DEFAULT 'AUTOMATICO'
  CHECK (modo IN ('AUTOMATICO','PERSONALIZADO'));

ALTER TABLE plan_estudio ALTER COLUMN tipo DROP NOT NULL;

-- Un plan automatico siempre tiene tipo.
ALTER TABLE plan_estudio
  ADD CONSTRAINT ck_plan_tipo_segun_modo CHECK (modo = 'PERSONALIZADO' OR tipo IS NOT NULL);

CREATE TABLE plan_seleccion (
  id          SERIAL PRIMARY KEY,
  plan_id     INT         NOT NULL REFERENCES plan_estudio(id) ON DELETE CASCADE,
  materia_id  INT         NOT NULL REFERENCES materia(id) ON DELETE CASCADE,
  unidad_id   INT         REFERENCES unidad(id) ON DELETE CASCADE,
  tipo        VARCHAR(20) NOT NULL CHECK (tipo IN ('POR_EXAMEN','APRENDIZAJE'))
);

CREATE INDEX idx_plan_seleccion_plan ON plan_seleccion (plan_id);
