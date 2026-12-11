-- V73: la aclaración propia del informe de calibración (2026-12-11).
--
-- Decidido por el usuario el 2026-12-11: el informe de calibración lleva una aclaración de la empresa que es
-- suya y no la del informe técnico. t_aclaracion dice cómo se hizo un mantenimiento —«realizado bajo el
-- protocolo de la empresa»— y en un certificado de calibración ese texto es justo el que está mal. La edita un
-- administrador en la pantalla de la empresa, como los demás textos de los documentos.
--
-- NULA Y SIN VALOR POR DEFECTO, A PROPÓSITO:
--   · En esta tabla NULL es «no se imprime» y la cadena en blanco está prohibida, como en todos sus textos
--     (CHK_empresa_textos): un texto de espacios no es un texto. Una instalación que no la escriba entrega el
--     informe de calibración sin aclaración, que es lo honesto.
--   · Un texto por defecto metería en el código las palabras de una empresa, y MalphasOS no lleva los datos de
--     ninguna (decidido el 2026-10-16).
--   · No se copia t_aclaracion en la fila que ya existe: es exactamente el texto que no vale en una calibración.
--
-- QUÉ NO TOCA:
--   · CHK_empresa_textos se queda como está (V44); la regla de la columna nueva va en su propio CHECK, para no
--     reescribir uno que ya funciona.
--   · t_garantia tampoco: el informe de calibración no imprime ni la política de garantía de la empresa ni la
--     garantía de la orden, y eso lo decide su plantilla, no el esquema.
--   · Los documentos congelados (reporte_servicio.t_documento) no se reescriben: dicen lo que se imprimió ese
--     día. Desde aquí el documento que se compone lleva el texto nuevo junto al resto de la empresa, sin cambiar
--     de versión, y el informe técnico no lo imprime.

ALTER TABLE empresa ADD COLUMN t_aclaracion_calibracion varchar(2000) NULL;

-- Con CASE y no con OR, por la trampa de V9: un CHECK se satisface con NULL. La tabla tiene a lo sumo una fila,
-- y la columna nace nula en ella, así que el CHECK no tropieza con nada que ya esté.
ALTER TABLE empresa
    ADD CONSTRAINT "CHK_empresa_aclaracion_calibracion"
        CHECK (CASE
                   WHEN t_aclaracion_calibracion IS NULL THEN true
                   ELSE btrim(t_aclaracion_calibracion) <> ''
               END);

COMMENT ON COLUMN empresa.t_aclaracion_calibracion IS
    'La aclaración que imprime el informe de calibración, propia de ese documento: t_aclaracion es la del informe técnico y no sale en una calibración. Nula: el informe de calibración no lleva aclaración (V73).';
