-- Pausa de las sesiones de estudio (CU-07).
--   pausa_inicio:     desde cuando esta en pausa (NULL si no lo esta).
--   segundos_pausados: suma de las pausas ya terminadas; no cuentan como tiempo de estudio.
ALTER TABLE sesion_estudio ADD COLUMN pausa_inicio TIMESTAMP;
ALTER TABLE sesion_estudio ADD COLUMN segundos_pausados INT NOT NULL DEFAULT 0;
