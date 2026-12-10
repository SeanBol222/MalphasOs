-- V70: la plantilla de calibración de cada tipo de equipo, y la incertidumbre de cada patrón (2026-12-10).
--
-- Decidido por el usuario el 2026-12-10, con las maquetas del termohigrómetro, la báscula, el monitor y la
-- micropipeta: UNA SOLA SOLUCIÓN PARA TODOS LOS TIPOS DE EQUIPO, sin un módulo por tipo. Cada tipo declara su
-- plantilla; un tipo nuevo es un dato y no código.
--
--   1. LA PLANTILLA ES DEL TIPO, PERO NO DEL AGREGADO DEL TIPO (plantilla_calibracion): una fila por tipo con
--      el método de calibración que imprime la portada. En el dominio es un agregado propio, como los
--      protocolos y los patrones de cada verificación (V60): cambia por motivos distintos y no necesita al
--      tipo para validarse. Por eso el método no es una columna de tipo_equipo.
--   2. PARÁMETRO (parametro_calibracion): cada bloque del informe —«Presión arterial no invasiva», «Masa»—
--      con su nombre, su unidad y su orden. El nombre es único entre los vigentes del tipo, y no la unidad:
--      en un monitor la frecuencia cardiaca por ECG y la del pulso por SpO2 van las dos en lpm.
--      b_resolucion_en_cero dice si la resolución entra dos veces en el presupuesto (la lectura y el cero),
--      como en una báscula: es un dato de la plantilla y no una regla escrita para la masa.
--   3. PRUEBA (prueba_calibracion): una de cada forma por parámetro —exactitud, posiciones, repetibilidad—,
--      con las lecturas por punto que su forma pide, y en la de posiciones la carga, que así es una sola.
--   4. PUNTO (punto_calibracion): un valor nominal O el nombre de una posición, y su error máximo permitido,
--      absoluto y en la unidad del parámetro. Sin único por valor: una prueba de subida y bajada repite
--      valores. Qué punto va en qué forma de prueba cruza filas y lo cuida el agregado.
--   5. PATRONES DE CADA PARÁMETRO (patron_parametro_calibracion), como V60 para la verificación: los únicos
--      que un reporte puede usar en él. Sin borrado lógico.
--   6. INCERTIDUMBRE DEL PATRÓN (incertidumbre_patron): la que declara su certificado vigente, por unidad,
--      con su factor de cobertura. Se reescribe entera y sin borrado lógico: el reporte copiará U y k al
--      usar el patrón. La U se declara en la unidad del parámetro donde se usa: MalphasOS no convierte
--      unidades.
--
-- Lo retirado se queda con b_estado_activo en falso, porque un borrador abierto puede citarlo; los únicos
-- son parciales, entre lo vigente.
--
-- QUÉ NO ENTRA: la resolución numérica del equipo que se calibra y las condiciones ambientales, que se toman
-- en cada reporte. Tampoco toca la verificación del preventivo (verificacion_tipo_equipo).
--
-- QUÉ PASA CON LOS DATOS: las seis tablas nacen vacías y nada existente cambia: sin relleno, y ningún CHECK
-- rechaza una fila que ya esté.

CREATE TABLE plantilla_calibracion
(
    k_id_tipo_equipo     uuid                    NOT NULL,
    t_metodo_calibracion character varying(2000) NOT NULL,

    CONSTRAINT "PK_plantilla_calibracion" PRIMARY KEY (k_id_tipo_equipo),
    CONSTRAINT "FK_plantilla_calibracion_tipo_equipo"
        FOREIGN KEY (k_id_tipo_equipo) REFERENCES tipo_equipo (k_id_tipo_equipo),
    CONSTRAINT "CHK_plantilla_calibracion_metodo" CHECK (btrim(t_metodo_calibracion) <> '')
);

COMMENT ON TABLE plantilla_calibracion IS
    'La plantilla de calibración de un tipo de equipo, con el método que imprime el informe. Que exista es que el tipo se calibra.';

CREATE TABLE parametro_calibracion
(
    k_id_parametro_calibracion uuid                  NOT NULL,
    k_id_tipo_equipo           uuid                  NOT NULL,
    n_nombre                   character varying(80) NOT NULL,
    k_id_unidad_medida         uuid                  NOT NULL,
    i_orden                    integer               NOT NULL,
    b_resolucion_en_cero       boolean               NOT NULL DEFAULT false,
    b_estado_activo            boolean               NOT NULL DEFAULT true,

    CONSTRAINT "PK_parametro_calibracion" PRIMARY KEY (k_id_parametro_calibracion),
    CONSTRAINT "FK_parametro_calibracion_plantilla"
        FOREIGN KEY (k_id_tipo_equipo) REFERENCES plantilla_calibracion (k_id_tipo_equipo),
    CONSTRAINT "FK_parametro_calibracion_unidad_medida"
        FOREIGN KEY (k_id_unidad_medida) REFERENCES unidad_medida (k_id_unidad_medida),
    CONSTRAINT "CHK_parametro_calibracion_nombre" CHECK (btrim(n_nombre) <> ''),
    CONSTRAINT "CHK_parametro_calibracion_orden" CHECK (i_orden >= 1)
);

COMMENT ON TABLE parametro_calibracion IS
    'Un parámetro de la plantilla —un bloque del informe, como la presión no invasiva de un monitor—: su nombre, su unidad y su orden.';

CREATE TABLE prueba_calibracion
(
    k_id_prueba_calibracion    uuid                  NOT NULL,
    k_id_parametro_calibracion uuid                  NOT NULL,
    n_forma                    character varying(13) NOT NULL,
    i_repeticiones             integer               NOT NULL,
    d_carga                    numeric(14, 6),
    b_estado_activo            boolean               NOT NULL DEFAULT true,

    CONSTRAINT "PK_prueba_calibracion" PRIMARY KEY (k_id_prueba_calibracion),
    CONSTRAINT "FK_prueba_calibracion_parametro"
        FOREIGN KEY (k_id_parametro_calibracion) REFERENCES parametro_calibracion (k_id_parametro_calibracion),
    -- Cada forma con sus lecturas por punto y su carga. Con CASE y ELSE false: un CHECK pasa con NULL, y una
    -- forma que no sea de las tres, o con las lecturas nulas, se rechaza.
    CONSTRAINT "CHK_prueba_calibracion_forma" CHECK (
        CASE n_forma
            WHEN 'EXACTITUD' THEN i_repeticiones = 1 AND d_carga IS NULL
            WHEN 'REPETIBILIDAD' THEN i_repeticiones BETWEEN 2 AND 30 AND d_carga IS NULL
            WHEN 'POSICIONES' THEN i_repeticiones = 1 AND d_carga IS NOT NULL AND d_carga > 0
            ELSE false
        END)
);

COMMENT ON TABLE prueba_calibracion IS
    'Una prueba de un parámetro: su forma, cuántas lecturas por punto y, en la de posiciones, la carga.';

CREATE TABLE punto_calibracion
(
    k_id_punto_calibracion  uuid                  NOT NULL,
    k_id_prueba_calibracion uuid                  NOT NULL,
    i_orden                 integer               NOT NULL,
    d_valor                 numeric(14, 6),
    n_posicion              character varying(60),
    d_emp                   numeric(14, 6)        NOT NULL,
    b_emp_interpolado       boolean               NOT NULL DEFAULT false,
    b_estado_activo         boolean               NOT NULL DEFAULT true,

    CONSTRAINT "PK_punto_calibracion" PRIMARY KEY (k_id_punto_calibracion),
    CONSTRAINT "FK_punto_calibracion_prueba"
        FOREIGN KEY (k_id_prueba_calibracion) REFERENCES prueba_calibracion (k_id_prueba_calibracion),
    -- Un punto es un valor nominal o una posición con nombre: nunca los dos, nunca ninguno.
    CONSTRAINT "CHK_punto_calibracion_valor_o_posicion" CHECK (
        CASE
            WHEN n_posicion IS NULL THEN d_valor IS NOT NULL
            ELSE d_valor IS NULL AND btrim(n_posicion) <> ''
        END),
    CONSTRAINT "CHK_punto_calibracion_emp" CHECK (d_emp > 0),
    CONSTRAINT "CHK_punto_calibracion_orden" CHECK (i_orden >= 1)
);

COMMENT ON TABLE punto_calibracion IS
    'Un punto de una prueba: su valor nominal o el nombre de su posición, y su error máximo permitido.';

CREATE TABLE patron_parametro_calibracion
(
    k_id_parametro_calibracion uuid NOT NULL,
    k_id_equipo_patron         uuid NOT NULL,

    CONSTRAINT "PK_patron_parametro_calibracion" PRIMARY KEY (k_id_parametro_calibracion, k_id_equipo_patron),
    CONSTRAINT "FK_patron_parametro_calibracion_parametro"
        FOREIGN KEY (k_id_parametro_calibracion) REFERENCES parametro_calibracion (k_id_parametro_calibracion),
    CONSTRAINT "FK_patron_parametro_calibracion_patron"
        FOREIGN KEY (k_id_equipo_patron) REFERENCES equipo_patron (k_id_equipo_patron)
);

COMMENT ON TABLE patron_parametro_calibracion IS
    'Con qué patrones se calibra cada parámetro de una plantilla: los únicos que un reporte puede usar en él.';

CREATE TABLE incertidumbre_patron
(
    k_id_equipo_patron uuid           NOT NULL,
    k_id_unidad_medida uuid           NOT NULL,
    d_incertidumbre    numeric(14, 6) NOT NULL,
    d_factor_cobertura numeric(4, 2)  NOT NULL DEFAULT 2,

    CONSTRAINT "PK_incertidumbre_patron" PRIMARY KEY (k_id_equipo_patron, k_id_unidad_medida),
    CONSTRAINT "FK_incertidumbre_patron_equipo_patron"
        FOREIGN KEY (k_id_equipo_patron) REFERENCES equipo_patron (k_id_equipo_patron),
    CONSTRAINT "FK_incertidumbre_patron_unidad_medida"
        FOREIGN KEY (k_id_unidad_medida) REFERENCES unidad_medida (k_id_unidad_medida),
    -- El factor de cobertura de un certificado no baja de 1 (lo usual es 2).
    CONSTRAINT "CHK_incertidumbre_patron_valores" CHECK (d_incertidumbre > 0 AND d_factor_cobertura >= 1)
);

COMMENT ON TABLE incertidumbre_patron IS
    'La incertidumbre expandida que el certificado vigente de un equipo patrón declara para una unidad, con su factor de cobertura.';

-- Únicos entre lo vigente: lo retirado se queda, porque un borrador abierto puede citarlo.
CREATE UNIQUE INDEX "UQ_parametro_calibracion_nombre"
    ON parametro_calibracion (k_id_tipo_equipo, lower(btrim(n_nombre))) WHERE b_estado_activo;
CREATE UNIQUE INDEX "UQ_parametro_calibracion_orden"
    ON parametro_calibracion (k_id_tipo_equipo, i_orden) WHERE b_estado_activo;
CREATE UNIQUE INDEX "UQ_prueba_calibracion_forma"
    ON prueba_calibracion (k_id_parametro_calibracion, n_forma) WHERE b_estado_activo;
CREATE UNIQUE INDEX "UQ_punto_calibracion_orden"
    ON punto_calibracion (k_id_prueba_calibracion, i_orden) WHERE b_estado_activo;
CREATE UNIQUE INDEX "UQ_punto_calibracion_posicion"
    ON punto_calibracion (k_id_prueba_calibracion, lower(btrim(n_posicion)))
    WHERE b_estado_activo AND n_posicion IS NOT NULL;

-- Un índice por foránea (V42). Los de las tablas hijas no son parciales: un índice parcial no cubriría las
-- filas retiradas, que también apuntan al padre.
CREATE INDEX "IX_parametro_calibracion_tipo" ON parametro_calibracion (k_id_tipo_equipo);
CREATE INDEX "IX_parametro_calibracion_unidad" ON parametro_calibracion (k_id_unidad_medida);
CREATE INDEX "IX_prueba_calibracion_parametro" ON prueba_calibracion (k_id_parametro_calibracion);
CREATE INDEX "IX_punto_calibracion_prueba" ON punto_calibracion (k_id_prueba_calibracion);
CREATE INDEX "IX_patron_parametro_calibracion_patron" ON patron_parametro_calibracion (k_id_equipo_patron);
CREATE INDEX "IX_incertidumbre_patron_unidad" ON incertidumbre_patron (k_id_unidad_medida);
