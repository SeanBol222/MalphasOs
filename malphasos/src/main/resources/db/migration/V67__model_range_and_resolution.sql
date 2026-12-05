-- La ficha técnica del modelo dice su rango y su resolución (2026-12-05, pedido por el usuario).
--
-- La hoja de vida de un equipo los muestra entre sus características técnicas: en qué rango mide y con qué
-- resolución, como «0 a 200 kg» y «0,1 kg». Decidido por el usuario: uno por modelo, en su ficha técnica, junto
-- al voltaje y la potencia, porque lo dice la placa y lo comparten todas las unidades del modelo. Un equipo que
-- mide varias cosas —un monitor— las escribe en el mismo texto.
--
-- Igual que en el equipo patrón (V29): texto libre con su unidad, opcional, y nunca en blanco.
--
-- QUÉ PASA CON LOS DATOS: nada. Las dos columnas nacen vacías en todos los modelos.

ALTER TABLE modelo
    ADD COLUMN t_rango      varchar(120) NULL,
    ADD COLUMN t_resolucion varchar(80)  NULL,
    ADD CONSTRAINT "CHK_modelo_rango" CHECK (t_rango IS NULL OR btrim(t_rango) <> ''),
    ADD CONSTRAINT "CHK_modelo_resolucion" CHECK (t_resolucion IS NULL OR btrim(t_resolucion) <> '');

COMMENT ON COLUMN modelo.t_rango IS 'En qué rango mide, con su unidad: «0 a 200 kg». Opcional.';
COMMENT ON COLUMN modelo.t_resolucion IS 'La menor diferencia que distingue, con su unidad: «0,1 kg». Opcional.';
