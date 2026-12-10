-- V69: un correctivo no tiene periodicidad (2026-12-09, decidido por el usuario).
--
-- Un correctivo es lo que se dano y se arregla en el momento: no se repite cada tantos meses. La periodicidad
-- deja de ser obligatoria para el y pasa a estar prohibida; el preventivo y la calibracion la siguen exigiendo,
-- porque se repiten.
--
-- A LOS CORRECTIVOS QUE YA EXISTEN TAMBIEN, decidido por el usuario: se les quita la que traian, casi todas de la
-- carga del sistema anterior, que la ponia a todo. Los DOCUMENTOS CONGELADOS no se tocan —el de cada orden
-- ejecutada (V49) y el informe de cada reporte cerrado (V37, V51)—: dicen lo que se imprimio y se entrego ese dia.

ALTER TABLE orden_trabajo ALTER COLUMN n_periodicidad DROP NOT NULL;

UPDATE orden_trabajo
SET n_periodicidad = NULL
WHERE t_tipo_servicio = 'CORRECTIVO';

-- Con CASE y no con OR: un CHECK se satisface con NULL, y «n_periodicidad IN (...)» con la periodicidad nula da
-- NULL, no falso. El IS NOT NULL de la segunda rama es lo que exige la periodicidad al preventivo y a la calibracion.
ALTER TABLE orden_trabajo DROP CONSTRAINT "CHK_orden_trabajo_periodicidad";
ALTER TABLE orden_trabajo
    ADD CONSTRAINT "CHK_orden_trabajo_periodicidad" CHECK (
        CASE
            WHEN t_tipo_servicio = 'CORRECTIVO' THEN n_periodicidad IS NULL
            ELSE n_periodicidad IS NOT NULL
                AND n_periodicidad IN ('MENSUAL', 'TRIMESTRAL', 'SEMESTRAL', 'ANUAL')
        END
    );
