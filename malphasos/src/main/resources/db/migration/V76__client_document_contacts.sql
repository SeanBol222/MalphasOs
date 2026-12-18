-- V76: qué teléfonos y correos de un cliente salen en sus documentos (2026-12-18).
--
-- Decidido por el usuario el 2026-12-17, en la revisión antes de producción: se escogen qué dos teléfonos y qué
-- dos correos de un cliente salen impresos. La elección es del cliente —vale para todos sus equipos y todos sus
-- documentos: la hoja de vida, el informe técnico y el de calibración— y la hace quien puede editar al cliente
-- (client.write). Si nadie escoge, salen los dos primeros registrados que siguen vigentes, que es lo que ya pasaba
-- con los correos desde V72. Se decide por clase: escoger teléfonos no obliga a escoger correos.
--
-- QUÉ AÑADE:
--   · telefono_cliente.i_orden, la posición de cada teléfono entre los de su cliente, como la de los correos (V72):
--     sin ella no se puede decir cuáles son «los dos primeros». La pone el agregado Client al añadirlo —la mayor
--     del cliente más uno, contando los retirados— y no se reutiliza.
--   · b_en_documentos en los dos contactos: si alguien lo escogió. Las dos marcas nacen en falso: nadie ha
--     escogido todavía, y salen los dos primeros.
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · No hay tope de contactos por cliente: se propuso y se retiró el mismo día. En desarrollo 12 de 108 clientes
--     ya pasaban de dos, y la carga real, que valida todo o nada, se habría rechazado.
--   · Que no haya más de dos marcados por cliente no va aquí: un índice no sabe contar hasta dos. Lo cuida el
--     dominio (Client), y lo que se imprime se recorta a dos en un solo sitio (DocumentContacts).
--   · Los documentos congelados (reporte_servicio.t_documento, orden_trabajo.t_documento) no se reescriben ni suben
--     de versión. Un informe cerrado también sigue la regla (decidido por el usuario el 2026-12-17), pero al leerse
--     para pintarlo o imprimirlo: se le ponen los contactos de hoy en lo que se devuelve, y lo demás sigue
--     congelado. Las órdenes no imprimen contactos del cliente.
--   · correo_cliente.i_orden (V72) no cambia. El formato de carga (contracts/carga) tampoco: lo cargado nace sin
--     elegir, y el cargador añade los teléfonos en el orden del archivo.

ALTER TABLE telefono_cliente ADD COLUMN i_orden integer;

-- RELLENO, ANTES DE EXIGIR NADA: un NOT NULL nuevo se aplica a las filas que ya están.
-- No se sabe cuándo se registró cada teléfono y no se inventa. El mismo respaldo que V72 usó para los correos que
-- ningún informe traía: xmin, la transacción que escribió la versión vigente de la fila —para un teléfono que nunca
-- se retiró, la que lo insertó, porque un teléfono no se edita; para uno retirado, la que lo retiró, y por eso puede
-- quedar detrás de otros más nuevos: no se imprime, y su número solo sirve para no reutilizarse—, y ctid, el sitio
-- físico de la fila, solo para desempatar los que entraron en la misma transacción (la carga).
-- Los teléfonos retirados también reciben posición: no se imprimen, pero su número no se reutiliza.
UPDATE telefono_cliente t
   SET i_orden = n.orden
  FROM (SELECT k_id_telefono_cliente,
               row_number() OVER (PARTITION BY k_id_cliente ORDER BY xmin::text::bigint, ctid) AS orden
          FROM telefono_cliente) n
 WHERE n.k_id_telefono_cliente = t.k_id_telefono_cliente;

ALTER TABLE telefono_cliente ALTER COLUMN i_orden SET NOT NULL;

-- Después del relleno. La columna ya es NOT NULL, así que el CHECK no puede pasar con NULL.
ALTER TABLE telefono_cliente ADD CONSTRAINT "CHK_telefono_cliente_orden" CHECK (i_orden >= 1);

-- Único por cliente, y NO parcial sobre b_estado_activo, como el de los correos (V72): la posición de un teléfono
-- retirado no se reutiliza.
CREATE UNIQUE INDEX "UQ_telefono_cliente_orden" ON telefono_cliente (k_id_cliente, i_orden);

ALTER TABLE telefono_cliente ADD COLUMN b_en_documentos boolean NOT NULL DEFAULT false;
ALTER TABLE correo_cliente ADD COLUMN b_en_documentos boolean NOT NULL DEFAULT false;

-- Un contacto retirado no puede quedar escogido: retirarlo le quita la marca (regla del dominio, que esto respalda).
-- Con CASE y no con OR: un CHECK se satisface con NULL, y CASE no deja esa puerta.
ALTER TABLE telefono_cliente ADD CONSTRAINT "CHK_telefono_cliente_en_documentos"
    CHECK (CASE WHEN b_en_documentos THEN b_estado_activo ELSE true END);
ALTER TABLE correo_cliente ADD CONSTRAINT "CHK_correo_cliente_en_documentos"
    CHECK (CASE WHEN b_en_documentos THEN b_estado_activo ELSE true END);

COMMENT ON COLUMN telefono_cliente.i_orden IS
    'Posición del teléfono entre los de su cliente, en el orden de registro: 1, 2, 3… La pone el agregado al añadirlo (la mayor del cliente más uno, contando los retirados) y no se reutiliza. De ella salen «los dos primeros» cuando nadie ha escogido (V76).';
COMMENT ON COLUMN telefono_cliente.b_en_documentos IS
    'Si este teléfono fue escogido para salir en los documentos del cliente. Como mucho dos por cliente, regla del dominio; un retirado no queda escogido (V76).';
COMMENT ON COLUMN correo_cliente.b_en_documentos IS
    'Si este correo fue escogido para salir en los documentos del cliente. Como mucho dos por cliente, regla del dominio; un retirado no queda escogido (V76).';
