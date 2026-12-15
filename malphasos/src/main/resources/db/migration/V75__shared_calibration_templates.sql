-- V75: familias de calibración y calibraciones compartidas (2026-12-14).
--
-- Decidido por el usuario el 2026-12-14: una calibración se define UNA vez y se le asocian tipos de equipo, no al
-- revés. Hasta V74 la plantilla de calibración era de un tipo y el tipo era su llave, de modo que «Báscula de piso»
-- y «Báscula de mesa» repetían la misma plantilla. Desde aquí:
--   · La calibración tiene identidad propia, un nombre —único entre las vigentes, sin mirar mayúsculas ni los
--     espacios de los bordes— y una FAMILIA fija en el código: BALANZAS o TERMOMETRIA. La familia se elige al
--     crearla y no cambia, porque decide la estructura con la que nace y el diseño del informe que se imprime.
--   · Los puntos son de la calibración: «Báscula de piso, 40 a 120 kg» y «Gramera, 100 a 5000 g» son dos
--     calibraciones de la misma familia.
--   · Qué tipos se calibran con cada una va en tipo_equipo_calibracion, con el tipo como llave: un tipo está en
--     una calibración como mucho. Un tipo sin fila no se calibra en el sistema (no hay familia «General»).
--   · La calibración tiene borrado lógico (b_estado_activo): retirarla deja sus tipos sin calibrar.
--
-- LO QUE HACE CON LO QUE YA EXISTE:
--   1. El identificador de cada plantilla es el de su tipo: así sus parámetros siguen apuntando al mismo valor y
--      no se reescriben. Su nombre es el del tipo, y queda vigente si tiene algún parámetro vigente; las vigentes
--      quedan con su tipo asociado.
--   2. Su familia se deduce de las magnitudes de sus parámetros VIGENTES: todas de masa, BALANZAS; todas de
--      temperatura o humedad relativa, TERMOMETRIA. Una vigente que no cumple las reglas de su familia NO se
--      adivina: la migración se detiene y dice cuántas son y por qué, como la guarda de V10. Son cuatro casos:
--      mezcla masa con otra magnitud o tiene una fuera de las dos familias; es de masa con más de un parámetro
--      vigente; es de masa y su único parámetro vigente no se llama «Masa» —si solo cambian las mayúsculas o los
--      espacios de los bordes se renombra a «Masa», que es lo mismo—; o es de temperatura o humedad con una prueba
--      de posiciones vigente. Y un quinto: dos vigentes cuyos tipos se llaman igual salvo por las mayúsculas o los
--      espacios de los bordes chocarían en UQ_plantilla_calibracion_nombre sin decir por qué; no se renombra nada.
--      Sin corregirlas, cada una sería una calibración que la pantalla no puede guardar, o la migración no
--      terminaría.
--   2b. Una plantilla RETIRADA —sin ningún parámetro vigente— no se clasifica y no detiene nunca: queda retirada,
--      sin tipo, con familia BALANZAS si alguno de sus parámetros es de masa y TERMOMETRIA en otro caso (también
--      si no tiene ninguno). Nadie la puede cambiar ni duplicar, así que su familia solo dice cómo se lee.
--   3. parametro_calibracion.k_id_tipo_equipo pasa a ser k_id_plantilla_calibracion: mismo valor, otra llave.
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · tipo_equipo: la asociación es de la calibración, no del tipo.
--   · Los reportes (t_contenido y t_documento): un borrador cita parámetros y puntos por su identificador, que
--     no cambia; un informe cerrado dice lo que se imprimió ese día.
--   · Las reglas que el esquema no puede expresar viven en el servicio: que la unidad de cada parámetro sea de
--     una magnitud de la familia, que la prueba de posiciones sea solo de BALANZAS, que una calibración de
--     BALANZAS tenga un solo parámetro llamado «Masa», y que un tipo con borradores de calibración abiertos con
--     datos no entre ni salga de una calibración.

-- 1. La calibración gana identidad, nombre, familia y estado propios.
ALTER TABLE plantilla_calibracion
    ADD COLUMN k_id_plantilla_calibracion uuid,
    ADD COLUMN n_nombre character varying(120),
    ADD COLUMN n_familia character varying(12),
    ADD COLUMN b_estado_activo boolean NOT NULL DEFAULT true;

-- La guarda: solo las plantillas con algún parámetro vigente, por las magnitudes y las pruebas de lo vigente. Lo que
-- no cumple las reglas de su familia no se adivina: la migración se detiene y dice cuántas son y por qué (como V10).
-- Una retirada no se mira (ver 2b).
CREATE TEMPORARY TABLE v75_parametro_vigente ON COMMIT DROP AS
SELECT pc.k_id_tipo_equipo AS plantilla, pc.k_id_parametro_calibracion AS parametro, pc.n_nombre AS nombre,
       m.n_codigo_magnitud AS magnitud
  FROM parametro_calibracion pc
  JOIN unidad_medida u USING (k_id_unidad_medida)
  JOIN magnitud m USING (k_id_magnitud)
 WHERE pc.b_estado_activo;

CREATE TEMPORARY TABLE v75_vigente ON COMMIT DROP AS
SELECT plantilla,
       CASE
           WHEN bool_and(magnitud = 'masa') THEN 'BALANZAS'
           WHEN bool_and(magnitud IN ('temperatura', 'humedad_relativa')) THEN 'TERMOMETRIA'
           ELSE NULL
       END AS familia,
       count(*) AS parametros,
       min(nombre) AS nombre
  FROM v75_parametro_vigente
 GROUP BY plantilla;

DO $$
DECLARE
    mezcladas integer;
    balanzas_con_varios integer;
    balanzas_sin_masa integer;
    termometria_con_posiciones integer;
    nombres_repetidos integer;
BEGIN
    SELECT count(*) INTO mezcladas FROM v75_vigente WHERE familia IS NULL;
    SELECT count(*) INTO balanzas_con_varios FROM v75_vigente WHERE familia = 'BALANZAS' AND parametros > 1;
    SELECT count(*) INTO balanzas_sin_masa
      FROM v75_vigente
     WHERE familia = 'BALANZAS' AND parametros = 1 AND lower(btrim(nombre)) <> 'masa';
    SELECT count(*) INTO termometria_con_posiciones
      FROM v75_vigente v
     WHERE v.familia = 'TERMOMETRIA'
       AND EXISTS (SELECT 1
                     FROM v75_parametro_vigente pv
                     JOIN prueba_calibracion pr ON pr.k_id_parametro_calibracion = pv.parametro
                    WHERE pv.plantilla = v.plantilla AND pr.b_estado_activo AND pr.n_forma = 'POSICIONES');

    -- El nombre de cada vigente será el de su tipo, y el índice parcial de más abajo no admite dos iguales sin mirar
    -- mayúsculas ni espacios de los bordes. Las retiradas no cuentan: el índice no las mira.
    SELECT count(*) INTO nombres_repetidos
      FROM v75_vigente v
      JOIN tipo_equipo t ON t.k_id_tipo_equipo = v.plantilla
     WHERE EXISTS (SELECT 1
                     FROM v75_vigente o
                     JOIN tipo_equipo ot ON ot.k_id_tipo_equipo = o.plantilla
                    WHERE o.plantilla <> v.plantilla
                      AND lower(btrim(ot.n_nombre_tipo_equipo)) = lower(btrim(t.n_nombre_tipo_equipo)));

    IF mezcladas + balanzas_con_varios + balanzas_sin_masa + termometria_con_posiciones + nombres_repetidos > 0 THEN
        RAISE EXCEPTION
            'V75: % plantilla(s) de calibración vigente(s) no cumplen las reglas de su familia, y la migración no adivina cómo arreglarlas: % mezclan masa con otra magnitud o tienen una fuera de balanzas y termometría; % de masa tienen más de un parámetro vigente; % de masa tienen un único parámetro vigente que no se llama «Masa»; % de temperatura o humedad tienen una prueba de posiciones vigente; % plantillas vigentes quedarían con el mismo nombre que otra (los nombres de sus tipos solo difieren en mayúsculas o espacios). Sin cambios, cada una sería una calibración que la pantalla no puede guardar: corríjalas antes de migrar. Una plantilla sin parámetros vigentes migra retirada y no cuenta aquí.',
            mezcladas + balanzas_con_varios + balanzas_sin_masa + termometria_con_posiciones + nombres_repetidos,
            mezcladas, balanzas_con_varios, balanzas_sin_masa, termometria_con_posiciones, nombres_repetidos;
    END IF;
END $$;

-- El único parámetro vigente de una balanza que se llama «masa», « Masa » o «MASA» es «Masa»: se renombra.
UPDATE parametro_calibracion pc
   SET n_nombre = 'Masa'
  FROM v75_vigente v
 WHERE v.familia = 'BALANZAS' AND v.parametros = 1
   AND pc.k_id_tipo_equipo = v.plantilla AND pc.b_estado_activo AND pc.n_nombre <> 'Masa';

-- El identificador de las que ya existen es el de su tipo: así los parámetros siguen apuntando al mismo valor
-- y no hay que reescribirlos. El nombre es el del tipo. Vigente si tiene algún parámetro vigente, con la familia
-- que la guarda le dio. Retirada si no tiene ninguno, con familia BALANZAS si alguno de sus parámetros —todos
-- retirados— es de masa y TERMOMETRIA en otro caso, también si no tiene ninguno (2b).
UPDATE plantilla_calibracion p
   SET k_id_plantilla_calibracion = p.k_id_tipo_equipo,
       n_nombre = t.n_nombre_tipo_equipo,
       n_familia = COALESCE(
           (SELECT v.familia FROM v75_vigente v WHERE v.plantilla = p.k_id_tipo_equipo),
           CASE WHEN EXISTS (SELECT 1 FROM parametro_calibracion pc
                               JOIN unidad_medida u USING (k_id_unidad_medida) JOIN magnitud m USING (k_id_magnitud)
                              WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo AND m.n_codigo_magnitud = 'masa')
                THEN 'BALANZAS' ELSE 'TERMOMETRIA' END),
       b_estado_activo = EXISTS (SELECT 1 FROM v75_vigente v WHERE v.plantilla = p.k_id_tipo_equipo)
  FROM tipo_equipo t
 WHERE t.k_id_tipo_equipo = p.k_id_tipo_equipo;

DROP TABLE v75_vigente;
DROP TABLE v75_parametro_vigente;

-- 2. Qué tipos se calibran con cada una. La llave es el tipo: un tipo está en una calibración como mucho.
CREATE TABLE tipo_equipo_calibracion
(
    k_id_tipo_equipo           uuid NOT NULL,
    k_id_plantilla_calibracion uuid NOT NULL,
    CONSTRAINT "PK_tipo_equipo_calibracion" PRIMARY KEY (k_id_tipo_equipo),
    CONSTRAINT "FK_tipo_equipo_calibracion_tipo"
        FOREIGN KEY (k_id_tipo_equipo) REFERENCES tipo_equipo (k_id_tipo_equipo)
);
COMMENT ON TABLE tipo_equipo_calibracion IS
    'Con qué calibración se calibra cada tipo de equipo: una como mucho. Un tipo sin fila no se calibra (V75).';

INSERT INTO tipo_equipo_calibracion (k_id_tipo_equipo, k_id_plantilla_calibracion)
SELECT k_id_tipo_equipo, k_id_plantilla_calibracion FROM plantilla_calibracion WHERE b_estado_activo;

-- 3. La llave pasa del tipo al identificador propio.
ALTER TABLE parametro_calibracion DROP CONSTRAINT "FK_parametro_calibracion_plantilla";
ALTER TABLE plantilla_calibracion DROP CONSTRAINT "PK_plantilla_calibracion";
ALTER TABLE plantilla_calibracion DROP CONSTRAINT "FK_plantilla_calibracion_tipo_equipo";
ALTER TABLE plantilla_calibracion DROP COLUMN k_id_tipo_equipo;
ALTER TABLE plantilla_calibracion
    ALTER COLUMN k_id_plantilla_calibracion SET NOT NULL,
    ALTER COLUMN n_nombre SET NOT NULL,
    ALTER COLUMN n_familia SET NOT NULL,
    ADD CONSTRAINT "PK_plantilla_calibracion" PRIMARY KEY (k_id_plantilla_calibracion),
    ADD CONSTRAINT "CHK_plantilla_calibracion_nombre" CHECK (btrim(n_nombre) <> ''),
    -- Con CASE y ELSE false, como las demás de este esquema: una familia que no sea de las dos se rechaza.
    ADD CONSTRAINT "CHK_plantilla_calibracion_familia" CHECK (
        CASE n_familia
            WHEN 'BALANZAS' THEN true
            WHEN 'TERMOMETRIA' THEN true
            ELSE false
        END);

-- Dos calibraciones vigentes no se llaman igual; una retirada no ocupa su nombre.
CREATE UNIQUE INDEX "UQ_plantilla_calibracion_nombre"
    ON plantilla_calibracion (lower(btrim(n_nombre))) WHERE b_estado_activo;

ALTER TABLE parametro_calibracion RENAME COLUMN k_id_tipo_equipo TO k_id_plantilla_calibracion;
ALTER INDEX "IX_parametro_calibracion_tipo" RENAME TO "IX_parametro_calibracion_plantilla";
ALTER TABLE parametro_calibracion
    ADD CONSTRAINT "FK_parametro_calibracion_plantilla"
        FOREIGN KEY (k_id_plantilla_calibracion) REFERENCES plantilla_calibracion (k_id_plantilla_calibracion);

ALTER TABLE tipo_equipo_calibracion
    ADD CONSTRAINT "FK_tipo_equipo_calibracion_plantilla"
        FOREIGN KEY (k_id_plantilla_calibracion) REFERENCES plantilla_calibracion (k_id_plantilla_calibracion);
CREATE INDEX "IX_tipo_equipo_calibracion_plantilla" ON tipo_equipo_calibracion (k_id_plantilla_calibracion);

COMMENT ON TABLE plantilla_calibracion IS
    'Una calibración del catálogo: su nombre, su familia, su método y, en sus tablas hijas, parámetros, pruebas y puntos. Los tipos de equipo se le asocian en tipo_equipo_calibracion (V75).';
COMMENT ON COLUMN plantilla_calibracion.n_familia IS
    'La familia de la calibración, fija en el código: decide con qué estructura nace y qué diseño de informe se imprime. BALANZAS o TERMOMETRIA (V75).';
