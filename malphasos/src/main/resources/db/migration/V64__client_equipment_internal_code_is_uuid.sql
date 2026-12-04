-- V64: el código interno de un equipo es su identificador corto (2026-12-03).
--
-- Decidido por el usuario. Hasta aquí n_codigo_interno (V16) era un texto libre que el cliente le ponía a
-- su máquina, distinto de la placa de inventario (n_no_inventario). Desde ahora el código interno de un
-- equipo son los seis primeros caracteres de su identificador, en mayúsculas —2F2DE2—, como el número de
-- reportes (V28) y órdenes (V34): no se guarda, se calcula.
--
-- Lo que había no se pierde: pasa a la placa, también decidido por el usuario. Sin placa, el código la
-- ocupa; si son iguales, queda uno; si son distintos, se unen con « · »: «AF 07515 · LAB1». En la base de
-- desarrollo eran 2031 equipos con código: 1341 sin placa, 12 iguales y 678 distintos, y el más largo
-- unido queda en 45 caracteres, dentro de los 50 de la placa.
--
-- Los informes cerrados guardan en su documento congelado el código de entonces. No se reescriben: el
-- PDF imprime el código corto en todos, para que un equipo se llame igual en todos sus informes.

UPDATE equipo_cliente
   SET n_no_inventario = CASE
           WHEN n_no_inventario IS NULL OR btrim(n_no_inventario) = '' THEN btrim(n_codigo_interno)
           WHEN btrim(n_no_inventario) = btrim(n_codigo_interno) THEN n_no_inventario
           ELSE n_no_inventario || ' · ' || btrim(n_codigo_interno)
       END
 WHERE n_codigo_interno IS NOT NULL
   AND btrim(n_codigo_interno) <> '';

-- Único, como el número del reporte: no es parcial, para que un equipo retirado no ceda su código a otro.
-- Quien registra un equipo elige otro identificador si el prefijo está tomado.
CREATE UNIQUE INDEX "UQ_equipo_cliente_codigo"
    ON equipo_cliente ((left(k_id_equipo_cliente::text, 6)));

COMMENT ON INDEX "UQ_equipo_cliente_codigo" IS
    'El código interno de un equipo: los seis primeros caracteres de su identificador. No es parcial: un equipo retirado no cede el suyo.';

ALTER TABLE equipo_cliente DROP COLUMN n_codigo_interno;
