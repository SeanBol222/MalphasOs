-- Lo que otra empresa le hizo a un equipo admite dos cosas más (2026-12-05, pedido por el usuario).
--
-- Una verificación metrológica como tipo de servicio propio: la hace un laboratorio externo, y no es una
-- calibración ni un mantenimiento. Y, cuando el tipo es «Otro», qué fue: una inspección, una actualización de
-- software, un traslado. Hasta hoy «Otro» no decía nada más.
--
-- t_tipo_servicio crece de 11 a 24 caracteres: VERIFICACION_METROLOGICA tiene 24.
--
-- n_otro_tipo solo se admite en las de tipo OTRO. Que las nuevas de ese tipo lo traigan lo exige el dominio
-- y no el esquema: las que ya se anotaron como «Otro» no lo tienen, y siguen valiendo.
--
-- QUÉ PASA CON LOS DATOS: nada. Ninguna fila cambia; la columna nace nula.

ALTER TABLE intervencion_externa
    ALTER COLUMN t_tipo_servicio TYPE varchar(24);

ALTER TABLE intervencion_externa
    DROP CONSTRAINT "CHK_intervencion_externa_tipo";

ALTER TABLE intervencion_externa
    ADD CONSTRAINT "CHK_intervencion_externa_tipo"
        CHECK (t_tipo_servicio IN ('PREVENTIVO', 'CORRECTIVO', 'CALIBRACION', 'VERIFICACION_METROLOGICA', 'OTRO'));

ALTER TABLE intervencion_externa
    ADD COLUMN n_otro_tipo varchar(80);

ALTER TABLE intervencion_externa
    ADD CONSTRAINT "CHK_intervencion_externa_otro_tipo"
        CHECK (n_otro_tipo IS NULL OR (t_tipo_servicio = 'OTRO' AND length(btrim(n_otro_tipo)) > 0));

COMMENT ON COLUMN intervencion_externa.n_otro_tipo IS
    'Qué fue, cuando el tipo es OTRO: una inspección, una actualización de software, un traslado.';
