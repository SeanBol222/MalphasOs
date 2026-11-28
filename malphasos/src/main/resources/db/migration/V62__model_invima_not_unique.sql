-- El registro INVIMA deja de ser único entre los modelos (2026-11-28).
--
-- V5 lo hizo único con la idea de que un registro identifica a un modelo. No es así: el INVIMA concede un
-- registro sanitario a un producto, y ese registro lista los modelos o referencias que cubre. Las tres piezas de
-- mano NSK Pana-Max de la migración comparten uno, y con la restricción la carga rechazaba la segunda. Decidido
-- por el usuario al poner los registros de los modelos migrados.
--
-- El dato sigue siendo opcional y de 50 caracteres. Se busca por él poco, y nunca para decidir nada: no hace
-- falta índice.
--
-- QUÉ PASA CON LOS DATOS: nada. Se quita una restricción y ninguna fila cambia.

ALTER TABLE modelo DROP CONSTRAINT "UQ_modelo_invima";

COMMENT ON COLUMN modelo.n_invima IS
    'Registro sanitario INVIMA. Opcional, y no es único: un registro cubre varios modelos de un mismo producto.';
