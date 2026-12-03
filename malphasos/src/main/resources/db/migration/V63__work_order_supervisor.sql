-- Cada orden tiene un solo supervisor del cliente (2026-12-03, decidido por el usuario).
--
-- Hasta aquí la orden no guardaba supervisor: la ficha de la orden, la pantalla del reporte y el informe
-- sacaban la lista entera de supervisor_cliente, y con un cliente de varios supervisores salían todos. Desde
-- ahora la orden guarda el suyo, que es el único que la aprueba y el que imprime el informe.
--
-- La foránea va a persona y no a supervisor_cliente: la llave de esa tabla es (persona, cliente) y la orden no
-- guarda el cliente desde V47, solo la sede. Que sea un supervisor activo del cliente de la sede lo comprueba el
-- servicio, como las demás reglas que cruzan módulos. Y como en aprobacion_orden: si después lo relevan, la orden
-- sigue diciendo quién respondía por ella.
--
-- Anulable: un cliente sin supervisores no tiene a quién poner, y las órdenes de un cliente con varios esperan a
-- que alguien escoja.
--
-- QUÉ PASA CON LOS DATOS: se rellenan las órdenes que ya hay, en este orden.
--   1. La que tiene una aprobación activa toma al supervisor que la aprobó.
--   2. Si no, la de un cliente con un solo supervisor vigente —activo y de tipo SUPERVISOR— toma ese.
--   3. Las de clientes con varios quedan vacías hasta que alguien escoja desde la ficha de la orden.
-- Los documentos congelados —la orden ejecutada (V49) y el reporte cerrado (V51)— no se tocan: dicen lo que se
-- imprimió.

ALTER TABLE orden_trabajo ADD COLUMN k_id_supervisor uuid NULL;

-- En cascada al actualizar, como todas las que apuntan a persona desde V56: dar acceso a una ficha sin cuenta le
-- cambia el identificador por el de Keycloak, y la orden tiene que seguirla.
ALTER TABLE orden_trabajo
    ADD CONSTRAINT "FK_orden_trabajo_supervisor"
        FOREIGN KEY (k_id_supervisor) REFERENCES persona (k_identificador) ON UPDATE CASCADE;

-- Un índice por foránea, como exige V42.
CREATE INDEX "IX_orden_trabajo_supervisor" ON orden_trabajo (k_id_supervisor);

COMMENT ON COLUMN orden_trabajo.k_id_supervisor IS
    'El supervisor del cliente que responde por la orden y la aprueba. Tiene que supervisar al cliente de la '
    'sede: lo comprueba el servicio. Nulo si el cliente no tiene supervisores o aún no se ha escogido.';

UPDATE orden_trabajo o
   SET k_id_supervisor = a.k_id_supervisor
  FROM aprobacion_orden a
 WHERE a.k_id_orden_trabajo = o.k_id_orden_trabajo
   AND a.b_estado_activo;

UPDATE orden_trabajo o
   SET k_id_supervisor = unico.k_identificador
  FROM sede s
  JOIN (SELECT sc.k_id_cliente, (array_agg(sc.k_identificador))[1] AS k_identificador
          FROM supervisor_cliente sc
          JOIN persona p ON p.k_identificador = sc.k_identificador
         WHERE sc.b_estado_activo
           AND p.b_estado_activo
           AND p.t_tipo_persona = 'SUPERVISOR'
         GROUP BY sc.k_id_cliente
        HAVING count(*) = 1) unico ON unico.k_id_cliente = s.k_id_cliente
 WHERE s.k_id_sede = o.k_id_sede
   AND o.k_id_supervisor IS NULL;
