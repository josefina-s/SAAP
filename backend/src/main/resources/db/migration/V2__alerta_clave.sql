-- CU-06 (agente de seguimiento): clave del desvio que origino cada alerta,
-- por ejemplo SESIONES_VENCIDAS:7:3. Sirve para no repetir la misma alerta
-- mas de una vez en un periodo corto. Es el unico agregado al esquema de
-- docs/03-schema-postgres.sql; queda documentado alli.
ALTER TABLE alerta ADD COLUMN clave VARCHAR(120);

CREATE INDEX idx_alerta_clave ON alerta (usuario_id, clave, fecha);
