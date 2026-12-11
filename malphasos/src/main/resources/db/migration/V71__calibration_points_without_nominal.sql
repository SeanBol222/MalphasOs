-- V71: un punto de calibración puede no tener valor nominal —un «punto libre»— (2026-12-10).
--
-- Decidido por el usuario el 2026-12-10: en una calibración por comparación —termohigrómetro, termómetro de
-- nevera, infrarrojo— nadie puede fijar una temperatura exacta. El ingeniero pone el equipo junto al patrón y
-- lee los dos con la condición del momento: el error es la lectura del equipo menos la del patrón, y el
-- nominal no entra en ningún cálculo. Un nominal solo tiene sentido cuando el patrón GENERA un valor conocido:
-- el simulador, las pesas, el volumen de la pipeta.
--
-- V70 exigía a cada punto un valor nominal o una posición. Desde aquí un punto de exactitud o de repetibilidad
-- puede no tener ninguno de los dos, y conserva su error máximo permitido. Un punto de posiciones sigue
-- llevando su nombre, y nunca un punto lleva valor y posición a la vez.
--
-- LA LECTURA DEL PATRÓN NO ES DEL CATÁLOGO Y NO PIDE COLUMNA: la toma el ingeniero en cada servicio y va en el
-- contenido del reporte (t_contenido.calibracion.parametros[].puntos[].lecturaPatron), una por punto libre.
--
-- QUÉ PASA CON LOS DATOS: nada. La restricción nueva admite todo lo que admitía la de V70 —solo afloja—, así
-- que ninguna fila existente puede incumplirla: sin relleno. Los documentos congelados no se tocan, y el
-- formato de carga (contracts/carga) no cambia.

ALTER TABLE punto_calibracion DROP CONSTRAINT "CHK_punto_calibracion_valor_o_posicion";

-- Cambia de nombre: «valor_o_posicion» diría que uno de los dos es obligatorio, y ya no.
-- Con CASE y no con OR: un CHECK pasa con NULL. Sin posición el punto vale tenga o no valor nominal (sin valor
-- es un punto libre); con posición nunca lleva valor, y el nombre no va en blanco.
ALTER TABLE punto_calibracion ADD CONSTRAINT "CHK_punto_calibracion_posicion_sin_valor" CHECK (
    CASE
        WHEN n_posicion IS NULL THEN true
        ELSE d_valor IS NULL AND btrim(n_posicion) <> ''
    END);

-- Sin índice nuevo: dos puntos libres de una prueba se distinguen por su orden —X1, X2…—, y
-- UQ_punto_calibracion_orden (V70) ya lo hace único entre los vigentes. Que un punto con posición esté en una
-- prueba de posiciones, y un punto libre solo en exactitud o repetibilidad, cruza filas: lo cuida el agregado,
-- no el esquema.

COMMENT ON TABLE punto_calibracion IS
    'Un punto de una prueba y su error máximo permitido. Lleva un valor nominal, el nombre de una posición o ninguno de los dos: un punto libre, que se toma con la condición del momento contra la lectura del patrón.';
COMMENT ON COLUMN punto_calibracion.d_valor IS
    'El valor nominal que el patrón reproduce (simulador, pesas, volumen). Nulo en una posición y en un punto libre.';
COMMENT ON COLUMN punto_calibracion.n_posicion IS
    'El nombre de la posición, solo en una prueba de posiciones. Con posición no hay valor nominal.';
