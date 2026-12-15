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
--   2. Su familia se deduce de las magnitudes de sus parámetros, vigentes o no: todas de masa, BALANZAS; todas de
--      temperatura o humedad relativa, TERMOMETRIA. Lo que no cabe en ninguna —una plantilla sin parámetros, una
--      que mezcla masa con otra magnitud, o una con alguna magnitud fuera de las dos familias— NO se adivina: la
--      migración se detiene y dice cuántas son, como la guarda de V10.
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

-- La familia de lo que ya existe se deduce de las magnitudes de sus parámetros, vigentes o no: todas de masa,
-- BALANZAS; todas de temperatura o humedad relativa, TERMOMETRIA. Lo que no cabe en ninguna no se adivina:
-- la migración se detiene y dice cuántas son (como V10).
DO $$
DECLARE sin_familia integer;
BEGIN
    SELECT count(*) INTO sin_familia
      FROM plantilla_calibracion p
     WHERE NOT EXISTS (SELECT 1 FROM parametro_calibracion pc WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo)
        OR (EXISTS (SELECT 1 FROM parametro_calibracion pc
                      JOIN unidad_medida u USING (k_id_unidad_medida) JOIN magnitud m USING (k_id_magnitud)
                     WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo AND m.n_codigo_magnitud <> 'masa')
            AND EXISTS (SELECT 1 FROM parametro_calibracion pc
                          JOIN unidad_medida u USING (k_id_unidad_medida) JOIN magnitud m USING (k_id_magnitud)
                         WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo
                           AND m.n_codigo_magnitud NOT IN ('temperatura', 'humedad_relativa')));
    IF sin_familia > 0 THEN
        RAISE EXCEPTION 'V75: % plantillas de calibración no caben en ninguna familia (balanzas o termometría). Retírelas o corríjalas antes de migrar.', sin_familia;
    END IF;
END $$;

-- El identificador de las que ya existen es el de su tipo: así los parámetros siguen apuntando al mismo valor
-- y no hay que reescribirlos. El nombre es el del tipo. Vigente si tiene algún parámetro vigente.
UPDATE plantilla_calibracion p
   SET k_id_plantilla_calibracion = p.k_id_tipo_equipo,
       n_nombre = t.n_nombre_tipo_equipo,
       n_familia = CASE WHEN EXISTS (SELECT 1 FROM parametro_calibracion pc
                                       JOIN unidad_medida u USING (k_id_unidad_medida) JOIN magnitud m USING (k_id_magnitud)
                                      WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo AND m.n_codigo_magnitud = 'masa')
                        THEN 'BALANZAS' ELSE 'TERMOMETRIA' END,
       b_estado_activo = EXISTS (SELECT 1 FROM parametro_calibracion pc
                                  WHERE pc.k_id_tipo_equipo = p.k_id_tipo_equipo AND pc.b_estado_activo)
  FROM tipo_equipo t
 WHERE t.k_id_tipo_equipo = p.k_id_tipo_equipo;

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
