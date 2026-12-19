-- V78: el factor de cada unidad a la unidad base de su magnitud (2026-12-19).
--
-- Decidido por el usuario el 2026-12-19, con el arquitecto: el sistema convierte la incertidumbre que propone al leer
-- un certificado a la unidad en que el patrón se usa —un certificado de masas declara la U en mg y el patrón se usa en
-- verificaciones que miden en g o en kg—. Para eso cada unidad dice cuántas unidades base de su magnitud vale.
--   · Solo se siembra donde el factor es inequívoco. Todos son exactos menos el de psi, que va con doce decimales
--     (6894.757293168): el exacto no termina. Sin factor, la unidad no se convierte.
--   · La conversión se hace al proponer y al cambiar la unidad en la revisión, nunca al calcular: lo guardado es lo que
--     una persona vio y confirmó.
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · Ninguna incertidumbre guardada ni ningún documento congelado: el factor no cambia lo que ya se dijo.
--   · temperatura: °F no es un factor exacto de °C y K es otra escala, con origen distinto.
--   · frecuencia: latidos y respiraciones por minuto no se convierten entre sí.
--   · concentracion: %, ppm y mg/L no son equivalentes sin más.
--   · Las magnitudes de una sola unidad: no hay a qué convertir.
--   · El formato de carga (contracts/carga): no lleva factores.

ALTER TABLE unidad_medida ADD COLUMN d_factor_conversion numeric(24, 12) NULL;

ALTER TABLE unidad_medida ADD CONSTRAINT "CHK_unidad_medida_factor_conversion"
    CHECK (CASE WHEN d_factor_conversion IS NULL THEN true ELSE d_factor_conversion > 0 END);

COMMENT ON COLUMN unidad_medida.d_factor_conversion IS
    'Cuántas unidades base de su magnitud vale una de esta. Nulo: no se convierte (V78).';

-- Entre paréntesis, la unidad base de cada magnitud.
UPDATE unidad_medida AS u
   SET d_factor_conversion = datos.factor
  FROM magnitud AS m,
       (VALUES ('masa', 'mg', 0.001),                      -- (g)
               ('masa', 'g', 1),
               ('masa', 'kg', 1000),
               ('volumen', 'µL', 0.001),                   -- (mL)
               ('volumen', 'mL', 1),
               ('volumen', 'L', 1000),
               ('longitud', 'mm', 1),                      -- (mm)
               ('longitud', 'cm', 10),
               ('longitud', 'm', 1000),
               ('tiempo', 's', 1),                         -- (s)
               ('tiempo', 'min', 60),
               ('tiempo', 'h', 3600),
               ('corriente_electrica', 'µA', 0.001),       -- (mA)
               ('corriente_electrica', 'mA', 1),
               ('corriente_electrica', 'A', 1000),
               ('tension_electrica', 'mV', 1),             -- (mV)
               ('tension_electrica', 'V', 1000),
               ('resistencia_electrica', 'Ω', 1),          -- (Ω)
               ('resistencia_electrica', 'kΩ', 1000),
               ('potencia', 'W', 1),                       -- (W)
               ('potencia', 'kW', 1000),
               ('flujo', 'mL/h', 1),                       -- (mL/h)
               ('flujo', 'mL/min', 60),
               ('flujo', 'L/min', 60000),
               ('presion', 'kPa', 1000),                   -- (Pa)
               ('presion', 'bar', 100000),
               ('presion', 'mmHg', 133.322387415),
               ('presion', 'psi', 6894.757293168),
               ('presion', 'cmH2O', 98.0665),
               ('humedad_relativa', '%', 1),               -- (%HR)
               ('humedad_relativa', '%HR', 1)) AS datos(magnitud, simbolo, factor)
 WHERE u.k_id_magnitud = m.k_id_magnitud
   AND m.n_codigo_magnitud = datos.magnitud
   AND u.n_simbolo_unidad = datos.simbolo;
