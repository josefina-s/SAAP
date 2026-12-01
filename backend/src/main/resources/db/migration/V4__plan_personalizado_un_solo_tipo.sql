-- Plan personalizado, ajuste de la V3: el tipo (POR_EXAMEN o APRENDIZAJE) es uno
-- solo para todo el plan, no uno por materia. Entonces:
--  * plan_estudio.tipo vuelve a ser obligatorio (tambien en un plan PERSONALIZADO);
--  * plan_seleccion ya no guarda el tipo: solo que materias y temas se eligieron.
-- Los planes personalizados que se hubieran guardado con la V3 toman el tipo de
-- su primera materia elegida (o POR_EXAMEN si no tuvieran ninguna).

UPDATE plan_estudio p
   SET tipo = COALESCE((SELECT MIN(s.tipo) FROM plan_seleccion s WHERE s.plan_id = p.id), 'POR_EXAMEN')
 WHERE p.tipo IS NULL;

ALTER TABLE plan_estudio DROP CONSTRAINT ck_plan_tipo_segun_modo;
ALTER TABLE plan_estudio ALTER COLUMN tipo SET NOT NULL;
ALTER TABLE plan_seleccion DROP COLUMN tipo;
