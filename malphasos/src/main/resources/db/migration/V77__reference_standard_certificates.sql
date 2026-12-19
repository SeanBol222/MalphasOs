-- V77: el PDF del certificado de cada equipo patrón, sus certificados anteriores y las lecturas con IA
-- (2026-12-19).
--
-- Decidido por el usuario el 2026-12-19: en Catálogo › Patrones se sube el PDF del certificado de calibración
-- de un patrón; el PDF se guarda con el patrón y, si el servidor tiene clave, la IA lo lee y PROPONE los datos,
-- que una persona revisa contra el PDF y confirma. Con el arquitecto, el mismo día:
--   · El certificado VIGENTE sigue en equipo_patron, donde lo leen reportes, órdenes y la carga de datos. Gana
--     solo la huella de su PDF (k_huella_certificado), nula si no se ha subido.
--   · Al renovar —confirmar o corregir con un número de certificado distinto— lo que sale se MUEVE a
--     certificado_anterior_patron con su huella: no se duplica en dos sitios vigentes.
--   · El PDF va en la base (bytea, una vez por su huella SHA-256, como imagen_documento de V45) y no en disco:
--     no se puede regenerar como el PDF de un informe, y así entra en el respaldo diario.
--   · Cada subida es una lectura (lectura_certificado): su estado, lo que la IA propuso y lo que se confirmó,
--     como dato jsonb; y el modelo que leyó y los tokens que costó. Con n_modelo se cuenta el tope por hora.
--
-- QUÉ NO TOCA, A PROPÓSITO:
--   · Ninguna fila existente cambia: los patrones nacen sin PDF y sin anteriores (sin relleno).
--   · Los documentos congelados (t_documento, t_contenido): dicen lo que se imprimió ese día.
--   · El formato de carga (contracts/carga): un patrón cargado entra sin PDF.
--   · Las reglas que el esquema no puede expresar viven en el servicio: el archivo es un PDF que se abre, sin
--     cifrar; una lectura se confirma una vez y solo en su patrón; un patrón retirado no recibe archivos.
--   · Un archivo no se borra aunque nadie confirme su lectura: puede estar citado por un anterior.

CREATE TABLE archivo_certificado
(
    k_huella         character varying(64)  NOT NULL,
    b_contenido      bytea                  NOT NULL,
    n_nombre_archivo character varying(200) NOT NULL,
    i_paginas        integer                NOT NULL,
    i_tamano_bytes   integer                NOT NULL,
    f_subido         timestamptz            NOT NULL,
    k_id_operador    uuid                   NULL,

    CONSTRAINT "PK_archivo_certificado" PRIMARY KEY (k_huella),
    -- Con la misma forma que las foráneas hacia persona tras V56: dar cuenta a una ficha cambia su identificador.
    CONSTRAINT "FK_archivo_certificado_operador"
        FOREIGN KEY (k_id_operador) REFERENCES persona (k_identificador) ON UPDATE CASCADE,
    CONSTRAINT "CHK_archivo_certificado_huella" CHECK (k_huella ~ '^[0-9a-f]{64}$'),
    CONSTRAINT "CHK_archivo_certificado_nombre" CHECK (btrim(n_nombre_archivo) <> ''),
    CONSTRAINT "CHK_archivo_certificado_paginas" CHECK (i_paginas BETWEEN 1 AND 30),
    CONSTRAINT "CHK_archivo_certificado_tamano" CHECK (i_tamano_bytes BETWEEN 1 AND 20971520)
);

CREATE INDEX "IX_archivo_certificado_operador" ON archivo_certificado (k_id_operador);

COMMENT ON TABLE archivo_certificado IS
    'El PDF de un certificado de calibración de un equipo patrón, una vez por la huella SHA-256 de sus bytes.';
COMMENT ON COLUMN archivo_certificado.k_huella IS 'SHA-256 de los bytes, en hexadecimal y minúsculas.';
COMMENT ON COLUMN archivo_certificado.n_nombre_archivo IS
    'El nombre con que se subió, saneado: sin rutas ni caracteres de control. Nunca se usa como ruta.';
COMMENT ON COLUMN archivo_certificado.k_id_operador IS
    'Quien tenía la sesión al subirlo; nulo si fue un SuperUsuario sin ficha.';

ALTER TABLE equipo_patron
    ADD COLUMN k_huella_certificado character varying(64) NULL,
    ADD CONSTRAINT "FK_equipo_patron_archivo_certificado"
        FOREIGN KEY (k_huella_certificado) REFERENCES archivo_certificado (k_huella);

-- Las foráneas hacia archivo_certificado, con su índice como las demás: borrar o buscar un archivo no recorre la tabla.
CREATE INDEX "IX_equipo_patron_archivo_certificado" ON equipo_patron (k_huella_certificado);

COMMENT ON COLUMN equipo_patron.k_huella_certificado IS
    'El PDF del certificado vigente; nulo si no se ha subido o si el certificado se escribió a mano.';

CREATE TABLE certificado_anterior_patron
(
    k_id_certificado_anterior uuid                   NOT NULL,
    k_id_equipo_patron        uuid                   NOT NULL,
    n_certificado             character varying(80)  NOT NULL,
    n_empresa_calibradora     character varying(120) NULL,
    f_calibracion             date                   NULL,
    f_vencimiento             date                   NOT NULL,
    k_huella_certificado      character varying(64)  NULL,
    f_reemplazado             timestamptz            NOT NULL,

    CONSTRAINT "PK_certificado_anterior_patron" PRIMARY KEY (k_id_certificado_anterior),
    CONSTRAINT "FK_certificado_anterior_patron_patron"
        FOREIGN KEY (k_id_equipo_patron) REFERENCES equipo_patron (k_id_equipo_patron),
    CONSTRAINT "FK_certificado_anterior_patron_archivo"
        FOREIGN KEY (k_huella_certificado) REFERENCES archivo_certificado (k_huella),
    CONSTRAINT "CHK_certificado_anterior_patron_numero" CHECK (btrim(n_certificado) <> '')
);

CREATE INDEX "IX_certificado_anterior_patron_patron"
    ON certificado_anterior_patron (k_id_equipo_patron, f_reemplazado DESC);
CREATE INDEX "IX_certificado_anterior_patron_archivo" ON certificado_anterior_patron (k_huella_certificado);

COMMENT ON TABLE certificado_anterior_patron IS
    'Los certificados que un equipo patrón tuvo antes del vigente, movidos aquí al renovarlo, con su PDF si lo tenían.';

CREATE TABLE lectura_certificado
(
    k_id_lectura           uuid                  NOT NULL,
    k_id_equipo_patron     uuid                  NOT NULL,
    k_huella_certificado   character varying(64) NOT NULL,
    n_estado               character varying(12) NOT NULL,
    n_motivo               character varying(24) NULL,
    n_modelo               character varying(80) NULL,
    t_propuesta            jsonb                 NULL,
    t_confirmado           jsonb                 NULL,
    i_tokens_entrada       integer               NULL,
    i_tokens_salida        integer               NULL,
    f_lectura              timestamptz           NOT NULL,
    k_id_operador          uuid                  NULL,
    f_confirmado           timestamptz           NULL,
    k_id_operador_confirmo uuid                  NULL,

    CONSTRAINT "PK_lectura_certificado" PRIMARY KEY (k_id_lectura),
    CONSTRAINT "FK_lectura_certificado_patron"
        FOREIGN KEY (k_id_equipo_patron) REFERENCES equipo_patron (k_id_equipo_patron),
    CONSTRAINT "FK_lectura_certificado_archivo"
        FOREIGN KEY (k_huella_certificado) REFERENCES archivo_certificado (k_huella),
    CONSTRAINT "FK_lectura_certificado_operador"
        FOREIGN KEY (k_id_operador) REFERENCES persona (k_identificador) ON UPDATE CASCADE,
    CONSTRAINT "FK_lectura_certificado_operador_confirmo"
        FOREIGN KEY (k_id_operador_confirmo) REFERENCES persona (k_identificador) ON UPDATE CASCADE,
    CONSTRAINT "CHK_lectura_certificado_estado"
        CHECK (n_estado IN ('SUBIDA', 'PROPUESTA', 'FALLIDA', 'CONFIRMADA')),
    -- Con CASE: un CHECK se satisface con NULL, y el motivo es opcional.
    CONSTRAINT "CHK_lectura_certificado_motivo" CHECK (CASE WHEN n_motivo IS NULL THEN true
        ELSE n_motivo IN ('NO_ES_CERTIFICADO', 'SERVICIO_NO_RESPONDE', 'RESPUESTA_INVALIDA') END),
    -- Una lectura fallida dice por qué: es lo que la pantalla le muestra a la persona.
    CONSTRAINT "CHK_lectura_certificado_fallida" CHECK (CASE WHEN n_estado = 'FALLIDA' THEN n_motivo IS NOT NULL
        ELSE true END),
    -- Confirmada, con lo confirmado y cuándo; sin confirmar, sin nada de eso.
    CONSTRAINT "CHK_lectura_certificado_confirmada" CHECK (CASE WHEN n_estado = 'CONFIRMADA'
        THEN t_confirmado IS NOT NULL AND f_confirmado IS NOT NULL
        ELSE t_confirmado IS NULL AND f_confirmado IS NULL AND k_id_operador_confirmo IS NULL END),
    -- Los dos contadores de tokens van juntos, y no son negativos.
    CONSTRAINT "CHK_lectura_certificado_tokens" CHECK (CASE
        WHEN i_tokens_entrada IS NULL AND i_tokens_salida IS NULL THEN true
        WHEN i_tokens_entrada IS NOT NULL AND i_tokens_salida IS NOT NULL
            THEN i_tokens_entrada >= 0 AND i_tokens_salida >= 0
        ELSE false END)
);

CREATE INDEX "IX_lectura_certificado_patron" ON lectura_certificado (k_id_equipo_patron, f_lectura DESC);
CREATE INDEX "IX_lectura_certificado_fecha" ON lectura_certificado (f_lectura);
CREATE INDEX "IX_lectura_certificado_archivo" ON lectura_certificado (k_huella_certificado);
-- Las foráneas hacia persona, como en V54: dar cuenta a una ficha cambia su identificador en cascada (V56), y
-- sin índice cada cambio recorrería la tabla entera.
CREATE INDEX "IX_lectura_certificado_operador" ON lectura_certificado (k_id_operador);
CREATE INDEX "IX_lectura_certificado_operador_confirmo" ON lectura_certificado (k_id_operador_confirmo);

COMMENT ON TABLE lectura_certificado IS
    'Cada subida del PDF de un certificado: lo que la IA propuso, si lo leyó, y lo que una persona confirmó.';
COMMENT ON COLUMN lectura_certificado.n_estado IS 'SUBIDA, PROPUESTA, FALLIDA o CONFIRMADA.';
COMMENT ON COLUMN lectura_certificado.n_modelo IS
    'El modelo de IA que leyó; nulo si no se leyó. Las que lo tienen cuentan para el tope por hora.';
COMMENT ON COLUMN lectura_certificado.t_propuesta IS 'Lo que el API devolvió como propuesta: dato, nunca instrucción.';
