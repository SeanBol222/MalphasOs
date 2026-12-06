-- V68: el numero de la hoja de vida termina en el UID del equipo (2026-12-06, decidido por el usuario).
--
-- «HV-ISI-0001» pasa a ser «HV-ISI-DFBAEC»: el consecutivo por cliente de V20 cambia por el UID, el comienzo
-- del identificador del equipo en mayusculas, su codigo interno desde V64. Sigue siendo unico porque el UID lo
-- es (UQ_equipo_cliente_codigo), y mide 16 caracteres como mucho —la sigla tiene 6—: cabe en la columna de 20.
--
-- A TODOS LOS EQUIPOS, tambien a los que ya existen. La sigla se conserva tal como quedo en el numero de cada
-- uno, y no la de hoy del cliente: V20 decidio que el numero no cambia aunque cambie la sigla, y eso sigue en
-- pie. Solo se cambia el consecutivo por el UID.
--
-- Y TAMBIEN DENTRO DE LOS DOCUMENTOS CONGELADOS, decidido por el usuario: el numero que guarda el informe de cada
-- reporte cerrado (V37, V51) y el de cada equipo del documento de cada orden ejecutada (V49). Un informe viejo,
-- descargado otra vez, sale con el numero nuevo; los PDF guardados se rehacen solos, porque su huella es la del
-- HTML y el HTML cambia.
--
-- El trigger de V20 compone el numero al registrar el equipo, sin contar, y ya no bloquea la fila del cliente.
-- El contador cliente.i_consecutivo_hoja_vida sobra y se quita.

-- Todo numero que exista tiene la forma de V20. Si alguno no la tiene, mejor no tocar nada y decir cual.
DO
$$
DECLARE
    raro text;
BEGIN
    SELECT n_numero_hoja_vida INTO raro
    FROM equipo_cliente
    WHERE n_numero_hoja_vida !~ '^HV-[^-]+-[0-9]+$'
    LIMIT 1;

    IF raro IS NOT NULL THEN
        RAISE EXCEPTION 'V68 no renumera: el numero de hoja de vida % no tiene la forma HV-<sigla>-<consecutivo>', raro;
    END IF;
END;
$$;

UPDATE equipo_cliente
SET n_numero_hoja_vida = regexp_replace(n_numero_hoja_vida, '-[0-9]+$',
                                        '-' || upper(left(k_id_equipo_cliente::text, 6)));

-- El informe congelado de cada reporte cerrado.
UPDATE reporte_servicio r
SET t_documento = jsonb_set(r.t_documento, '{equipo,numeroHojaVida}', to_jsonb(u.n_numero_hoja_vida))
FROM equipo_cliente u
WHERE u.k_id_equipo_cliente = r.k_id_equipo_cliente
  AND r.t_documento -> 'equipo' ? 'numeroHojaVida';

-- El documento congelado de cada orden ejecutada: cada equipo, en el orden en que se congelo.
UPDATE orden_trabajo o
SET t_documento = jsonb_set(o.t_documento, '{equipos}', equipos.nuevos)
FROM (SELECT o2.k_id_orden_trabajo,
             jsonb_agg(CASE
                           WHEN u.k_id_equipo_cliente IS NOT NULL AND e.equipo ? 'numeroHojaVida'
                               THEN jsonb_set(e.equipo, '{numeroHojaVida}', to_jsonb(u.n_numero_hoja_vida))
                           ELSE e.equipo
                       END ORDER BY e.posicion) AS nuevos
      FROM orden_trabajo o2
               CROSS JOIN LATERAL jsonb_array_elements(o2.t_documento -> 'equipos')
          WITH ORDINALITY AS e(equipo, posicion)
               LEFT JOIN equipo_cliente u ON u.k_id_equipo_cliente::text = e.equipo ->> 'id'
      WHERE jsonb_typeof(o2.t_documento -> 'equipos') = 'array'
        AND jsonb_array_length(o2.t_documento -> 'equipos') > 0
      GROUP BY o2.k_id_orden_trabajo) equipos
WHERE equipos.k_id_orden_trabajo = o.k_id_orden_trabajo;

CREATE OR REPLACE FUNCTION asignar_numero_hoja_vida() RETURNS trigger
    LANGUAGE plpgsql
AS
$$
DECLARE
    sigla text;
BEGIN
    IF NEW.n_numero_hoja_vida IS NULL THEN
        SELECT c.n_sigla
        INTO sigla
        FROM area_servicio a
                 JOIN sede s ON s.k_id_sede = a.k_id_sede
                 JOIN cliente c ON c.k_id_cliente = s.k_id_cliente
        WHERE a.k_id_area_servicio = NEW.k_id_area_servicio;

        IF sigla IS NULL THEN
            RAISE EXCEPTION 'El area de servicio % no lleva a ningun cliente', NEW.k_id_area_servicio;
        END IF;

        NEW.n_numero_hoja_vida := 'HV-' || sigla || '-' || upper(left(NEW.k_id_equipo_cliente::text, 6));
    END IF;

    RETURN NEW;
END;
$$;

ALTER TABLE cliente
    DROP CONSTRAINT "CHK_cliente_consecutivo_hoja_vida",
    DROP COLUMN i_consecutivo_hoja_vida;

COMMENT ON COLUMN equipo_cliente.n_numero_hoja_vida IS
    'HV-<sigla>-<UID>. Lo asigna un trigger al insertar y no cambia nunca, ni aunque cambie la sigla (V68).';
