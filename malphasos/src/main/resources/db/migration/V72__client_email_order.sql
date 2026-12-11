-- V72: el orden de los correos de un cliente (2026-12-11).
--
-- Decidido por el usuario el 2026-12-11: «en los reportes de servicio y en el informe, máximo pueden aparecer 2
-- correos electrónicos». Son los dos primeros registrados que siguen vigentes, nadie los elige, y un cliente
-- puede seguir teniendo más. La hoja de vida lleva los mismos dos, y un informe cerrado también se recorta al
-- imprimirse otra vez.
--
-- QUÉ DECIDE ESTA MIGRACIÓN: solo cuál es «el primero». correo_cliente no decía en qué orden se registraron sus
-- filas —no tiene fecha ni posición—; desde aquí cada correo lleva su posición entre los de su cliente. La pone
-- el agregado Client al añadirlo —la mayor del cliente más uno, contando los retirados— y no se reutiliza: si se
-- retira el primero, sube el siguiente; si un correo retirado se vuelve a registrar, queda de último.
--
-- Una posición y no una fecha: de las filas que ya están no se sabe cuándo se registraron, y rellenar una fecha
-- sería escribir un dato que nadie conoce. Además varios correos entran en la misma transacción —la carga— y
-- tendrían la misma fecha.
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · El tope de dos no va en el esquema: un cliente puede tener diez correos. Es una regla de lo que se
--     imprime, y vive en el dominio (client), en un solo sitio: DocumentEmails.
--   · Los documentos congelados (reporte_servicio.t_documento) no se reescriben: siguen diciendo todos los
--     correos que el cliente tenía ese día. El recorte se hace al imprimirlos, y por eso tiene vuelta atrás.
--   · telefono_cliente y el correo de la empresa: nadie pidió limitarlos. El formato de carga tampoco cambia:
--     el cargador ya añade los correos en el orden del archivo.

ALTER TABLE correo_cliente ADD COLUMN i_orden integer;

-- RELLENO, ANTES DE EXIGIR NADA: un NOT NULL nuevo se aplica a las filas que ya están.
-- De las filas que ya están no se sabe la fecha de registro, y no se inventa. El orden que se les da es el que
-- el cliente ya ve impreso:
--   1.º la posición de cada correo en el informe cerrado más reciente de ese cliente que congeló al menos un
--       correo, que es el orden en que sus informes los vienen imprimiendo. Uno que congeló la lista vacía no
--       decide nada —no dice ningún orden— y cede al anterior;
--   2.º lo que ese informe no trae —un correo añadido después, o un cliente sin informes—, detrás y por una
--       aproximación del orden de inserción, que es un respaldo y se dice como tal:
--       · xmin, la transacción que escribió la versión vigente de la fila. Para un correo que nunca se retiró
--         es la que lo insertó, porque un correo no se edita. Para uno retirado es la que lo retiró, así que un
--         retirado puede quedar detrás de otros más nuevos: no se imprime, y su número solo sirve para no
--         reutilizarse. Tampoco es monótono si el contador de transacciones dio la vuelta (2^32).
--       · ctid, el sitio físico de la fila, solo para desempatar: los correos que entraron en la misma
--         transacción —la carga— comparten xmin. No vale por sí solo: una fila nueva puede ocupar el hueco que
--         dejó otra, y quedar delante de las que se insertaron antes.
-- Los correos retirados también reciben posición: no se imprimen, pero su número no se reutiliza.
-- Medido en desarrollo el 2026-12-11, cuando el respaldo era solo ctid: 99 correos de 73 clientes, y el orden
-- de los informes congelados, el físico y el del archivo de carga coinciden en los 99; el relleno no movía nada
-- de sitio. Con xmin delante no se ha vuelto a medir.
WITH ultimo AS (
    -- El informe cerrado más reciente de cada cliente que congeló al menos un correo. La orden dice la sede, y
    -- la sede el cliente (V47).
    SELECT DISTINCT ON (s.k_id_cliente)
           s.k_id_cliente,
           r.t_documento #> '{cliente,correos}' AS correos
      FROM reporte_servicio r
      JOIN orden_trabajo o ON o.k_id_orden_trabajo = r.k_id_orden_trabajo
      JOIN sede s ON s.k_id_sede = o.k_id_sede
     -- Con jsonb_typeof: jsonb_array_elements_text y jsonb_array_length fallan con un null de JSON, y un
     -- documento sin esa clave no debe tumbar el arranque. Con CASE y no con AND: SQL no promete en qué orden
     -- evalúa las dos condiciones de un AND, y CASE sí.
     WHERE CASE WHEN jsonb_typeof(r.t_documento #> '{cliente,correos}') = 'array'
                THEN jsonb_array_length(r.t_documento #> '{cliente,correos}') > 0
                ELSE false
           END
     ORDER BY s.k_id_cliente, r.f_finalizado DESC NULLS LAST, r.k_id_reporte_servicio
), impreso AS (
    SELECT u.k_id_cliente, x.correo, min(x.posicion) AS posicion
      FROM ultimo u
     CROSS JOIN LATERAL jsonb_array_elements_text(u.correos) WITH ORDINALITY AS x(correo, posicion)
     GROUP BY u.k_id_cliente, x.correo
), numerado AS (
    SELECT e.k_id_correo_cliente,
           row_number() OVER (PARTITION BY e.k_id_cliente
                              ORDER BY i.posicion NULLS LAST, e.xmin::text::bigint, e.ctid) AS orden
      FROM correo_cliente e
      LEFT JOIN impreso i ON i.k_id_cliente = e.k_id_cliente AND i.correo = e.n_correo_cliente
)
UPDATE correo_cliente e
   SET i_orden = n.orden
  FROM numerado n
 WHERE n.k_id_correo_cliente = e.k_id_correo_cliente;

ALTER TABLE correo_cliente ALTER COLUMN i_orden SET NOT NULL;

-- Después del relleno. La columna ya es NOT NULL, así que el CHECK no puede pasar con NULL.
ALTER TABLE correo_cliente ADD CONSTRAINT "CHK_correo_cliente_orden" CHECK (i_orden >= 1);

-- Único por cliente, y NO parcial sobre b_estado_activo, al revés que los de la plantilla de calibración (V70):
-- la posición de un correo retirado no se reutiliza. Si se reutilizara, volver a registrar un correo podría
-- colarlo delante de otro más antiguo. Solo hay altas —nadie intercambia dos posiciones—, así que el orden en
-- que Hibernate vacía INSERT y UPDATE no choca con este índice.
CREATE UNIQUE INDEX "UQ_correo_cliente_orden" ON correo_cliente (k_id_cliente, i_orden);

COMMENT ON COLUMN correo_cliente.i_orden IS
    'Posición del correo entre los de su cliente, en el orden de registro —los anteriores a V72, en el orden en que los imprimía su último informe—: 1, 2, 3… La pone el agregado al añadirlo (la mayor del cliente más uno, contando los retirados) y no se reutiliza. Los dos primeros vigentes son los que se imprimen en informes y hojas de vida (V72).';
