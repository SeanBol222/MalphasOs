-- V74: una lectura por punto; los puntos de verificación, en orden y repetibles (2026-12-14).
--
-- Decidido por el usuario el 2026-12-14: «lecturas por punto» se quita. En una verificación por puntos
-- —patron_constante o equipo_constante— se toma UNA lectura en cada punto, y los puntos son una lista
-- ORDENADA que ADMITE VALORES REPETIDOS. El origen: el simulador de un oxímetro de pulso recorre 85, 95, 98 y
-- 98 %SpO2 —y 80, 40, 80 y 140 lpm—, y como una verificación no podía tener dos puntos con el mismo valor
-- (UQ_punto_verificacion_activo, V10), la carga metió el segundo 98 como «segunda lectura del punto 98»
-- (i_cantidad_datos = 2). El orden lo declara el catálogo, no el valor: 80, 40, 80, 140 no se reordena.
--
-- LO QUE HACE:
--   1. punto_verificacion.i_orden, la posición del punto en su verificación, desde 1 y única por
--      verificación. Los puntos que ya existen quedan numerados por valor —el orden en que se recorrían hasta
--      hoy—, los vigentes primero y los retirados detrás.
--   2. Sale UQ_punto_verificacion_activo: un valor puede repetirse entre los puntos vigentes.
--   3. Sale verificacion_tipo_equipo.i_cantidad_datos con su CHK_verificacion_cantidad_datos.
--   4. Los BORRADORES conservan en cada punto su primera lectura, numerada 1. Una verificación que no tenga la
--      forma de siempre —«lecturas» que no es un arreglo, una lectura en un punto sin secuencia numérica— se
--      deja entera como está (ver el paso 4).
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · Los reportes cerrados (t_contenido y t_documento de los FINALIZADO): los que traen dos lecturas en un
--     punto se siguen leyendo e imprimiendo como se firmaron, porque su documento congelado conserva la
--     cantidad (verificaciones[].cantidadDatos). Corregirlos es un arreglo de los datos de una empresa, que no
--     va en el código. Los documentos que se congelen desde aquí la escriben nula.
--   · Las verificaciones por tomas (patron_equipo_variable): no tienen puntos ni cantidad, y siguen igual; el
--     ingeniero añade las tomas que hizo y su secuencia las numera.
--   · La modalidad equipo_constante: sigue existiendo, con sus puntos y una lectura en cada uno.
--
-- QUÉ CUIDA EL ESQUEMA Y QUÉ NO: que cada punto tenga su posición, positiva y sin repetir en su verificación.
-- Que una verificación por puntos tenga al menos uno, que las posiciones vayan 1, 2, 3… sin huecos y que un
-- reporte tome una sola lectura en cada punto lo cuidan el dominio y el servicio, como hasta ahora.

-- 1. La posición. Nace anulable, se rellena y después se cierra: un NOT NULL o un CHECK nuevos se aplican a
-- las filas que ya están. Los retirados van detrás de los vigentes: solo los leen los reportes que se
-- firmaron con ellos.
ALTER TABLE punto_verificacion ADD COLUMN i_orden integer;

UPDATE punto_verificacion p
   SET i_orden = n.orden
  FROM (SELECT k_id_punto_verificacion,
               row_number() OVER (PARTITION BY k_id_verificacion
                                  ORDER BY b_estado_activo DESC, d_valor, k_id_punto_verificacion) AS orden
          FROM punto_verificacion) n
 WHERE n.k_id_punto_verificacion = p.k_id_punto_verificacion;

ALTER TABLE punto_verificacion ALTER COLUMN i_orden SET NOT NULL;

-- Sin CASE: la columna es NOT NULL, así que la trampa de V9 —un CHECK se satisface con NULL— no tiene por
-- dónde entrar.
ALTER TABLE punto_verificacion
    ADD CONSTRAINT "CHK_punto_verificacion_orden" CHECK (i_orden >= 1);

-- 2. Lo que no se repite ya no es el valor sino la posición. El índice es COMPLETO y no parcial: un punto
-- retirado conserva la suya, porque los puntos solo se insertan con su verificación —que es nueva— y después
-- solo se retiran, de modo que no hay retirada e inserción de la misma posición en un mismo flush (la trampa
-- de Hibernate que este proyecto pagó con V9).
DROP INDEX "UQ_punto_verificacion_activo";
CREATE UNIQUE INDEX "UQ_punto_verificacion_orden" ON punto_verificacion (k_id_verificacion, i_orden);

COMMENT ON COLUMN punto_verificacion.i_orden IS
    'La posición del punto en su verificación, desde 1: el orden en que se recorren y se imprimen. Dos puntos pueden tener el mismo valor (V74).';

-- 3. La cantidad de lecturas por punto.
ALTER TABLE verificacion_tipo_equipo DROP CONSTRAINT "CHK_verificacion_cantidad_datos";
ALTER TABLE verificacion_tipo_equipo DROP COLUMN i_cantidad_datos;

COMMENT ON TABLE verificacion_tipo_equipo IS
    'Qué magnitud se verifica en un tipo de equipo, con qué unidad y con qué modalidad. En cada punto se toma una lectura (V74; hasta entonces decía cuántas).';

-- 4. Los borradores: en cada punto queda una sola lectura, la de menor secuencia —y entre dos con la misma,
-- la que va antes en el arreglo—, numerada 1. Las lecturas sin punto (por tomas) no se tocan. Los cerrados no
-- se tocan.
--
-- Lo que no tenga la forma de siempre se deja como está en vez de tumbar el arranque:
--   · una verificación cuyo «lecturas» no es un arreglo;
--   · una verificación con alguna lectura en un punto cuya «secuencia» falta o no es un número —un texto, un
--     booleano—: entera, sin quitar ni renumerar nada, porque sin secuencia no se sabe cuál es la primera, y
--     dejar dos lecturas del mismo punto con la secuencia 1 sería peor que no tocarla. Una secuencia que es
--     número pero no entero (2.0) se compara como numeric y no rompe.
-- Ningún ::numeric se evalúa sin haber comprobado antes, en el mismo CASE, que el valor es un número: un
-- CASE sí garantiza el orden, y PostgreSQL no promete en qué orden evalúa las condiciones de un WHERE, que
-- aquí recorre también los cerrados. Por lo mismo, cada arreglo se lee a través de un CASE que da '[]' si no
-- es un arreglo: jsonb_array_elements falla sobre un escalar.
UPDATE reporte_servicio r
   SET t_contenido = jsonb_set(r.t_contenido, '{verificaciones}', (
         SELECT coalesce(jsonb_agg(
                  CASE WHEN jsonb_typeof(v.verificacion -> 'lecturas') = 'array'
                        AND NOT EXISTS (
                              SELECT 1
                                FROM jsonb_array_elements(CASE WHEN jsonb_typeof(v.verificacion -> 'lecturas') = 'array'
                                                               THEN v.verificacion -> 'lecturas'
                                                               ELSE '[]'::jsonb END) rara
                               WHERE rara ->> 'punto' IS NOT NULL
                                 AND jsonb_typeof(rara -> 'secuencia') IS DISTINCT FROM 'number')
                       THEN jsonb_set(v.verificacion, '{lecturas}', (
                              SELECT coalesce(jsonb_agg(
                                       CASE WHEN l.lectura ->> 'punto' IS NULL THEN l.lectura
                                            ELSE jsonb_set(l.lectura, '{secuencia}', '1') END
                                       ORDER BY l.posicion), '[]'::jsonb)
                                FROM jsonb_array_elements(CASE WHEN jsonb_typeof(v.verificacion -> 'lecturas') = 'array'
                                                               THEN v.verificacion -> 'lecturas'
                                                               ELSE '[]'::jsonb END)
                                     WITH ORDINALITY AS l(lectura, posicion)
                               WHERE l.lectura ->> 'punto' IS NULL
                                  OR NOT EXISTS (
                                       SELECT 1
                                         FROM jsonb_array_elements(CASE WHEN jsonb_typeof(v.verificacion -> 'lecturas') = 'array'
                                                                        THEN v.verificacion -> 'lecturas'
                                                                        ELSE '[]'::jsonb END)
                                              WITH ORDINALITY AS o(otra, posicion)
                                        WHERE o.otra ->> 'punto' = l.lectura ->> 'punto'
                                          AND CASE WHEN jsonb_typeof(o.otra -> 'secuencia') = 'number'
                                                    AND jsonb_typeof(l.lectura -> 'secuencia') = 'number'
                                                   THEN (o.otra ->> 'secuencia')::numeric < (l.lectura ->> 'secuencia')::numeric
                                                        OR ((o.otra ->> 'secuencia')::numeric = (l.lectura ->> 'secuencia')::numeric
                                                            AND o.posicion < l.posicion)
                                                   ELSE false END)))
                       ELSE v.verificacion END
                  ORDER BY v.posicion), '[]'::jsonb)
           FROM jsonb_array_elements(CASE WHEN jsonb_typeof(r.t_contenido -> 'verificaciones') = 'array'
                                          THEN r.t_contenido -> 'verificaciones'
                                          ELSE '[]'::jsonb END)
                WITH ORDINALITY AS v(verificacion, posicion)))
 WHERE r.t_estado_reporte = 'BORRADOR'
   AND jsonb_typeof(r.t_contenido -> 'verificaciones') = 'array'
   AND EXISTS (SELECT 1
                 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(r.t_contenido -> 'verificaciones') = 'array'
                                                THEN r.t_contenido -> 'verificaciones'
                                                ELSE '[]'::jsonb END) v,
                      jsonb_array_elements(CASE WHEN jsonb_typeof(v -> 'lecturas') = 'array'
                                                THEN v -> 'lecturas'
                                                ELSE '[]'::jsonb END) l
                WHERE l ->> 'punto' IS NOT NULL
                  AND CASE WHEN jsonb_typeof(l -> 'secuencia') = 'number'
                           THEN (l ->> 'secuencia')::numeric > 1
                           ELSE false END);
