package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * V77, el PDF del certificado de cada patrón, sus certificados anteriores y las lecturas con IA (2026-12-19): lo que
 * las tres tablas nuevas y la columna de {@code equipo_patron} rechazan, contra un PostgreSQL real. Cada prueba
 * falla contra un esquema sin su regla. Un rechazo aborta la transacción de PostgreSQL, así que cada prueba lleva uno
 * solo, al final; y todo se deshace al terminar.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class ReferenceStandardCertificateSchemaTest {

    private static final String HUELLA = "a".repeat(64);

    private static final String INSERTAR_ARCHIVO = """
            INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas, i_tamano_bytes,
                                             f_subido, k_id_operador)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String INSERTAR_ANTERIOR = """
            INSERT INTO certificado_anterior_patron (k_id_certificado_anterior, k_id_equipo_patron, n_certificado,
                                                     n_empresa_calibradora, f_calibracion, f_vencimiento,
                                                     k_huella_certificado, f_reemplazado)
            VALUES (?, ?, ?, NULL, NULL, ?, ?, ?)
            """;

    private static final String INSERTAR_LECTURA = """
            INSERT INTO lectura_certificado (k_id_lectura, k_id_equipo_patron, k_huella_certificado, n_estado,
                                             n_motivo, t_propuesta, t_confirmado, i_tokens_entrada,
                                             i_tokens_salida, f_lectura, f_confirmado, k_id_operador_confirmo)
            VALUES (?, ?, ?, ?, ?, NULL, CAST(? AS jsonb), ?, ?, ?, ?, ?)
            """;

    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID patron;

    @BeforeEach
    void unPatronConUnArchivo() {
        patron = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO equipo_patron (k_id_equipo_patron, n_nombre, k_serie, n_certificado,"
                        + " f_vencimiento_certificado, b_estado_activo) VALUES (?, 'Termómetro', ?, 'C-1', ?, true)",
                patron, "S-" + System.nanoTime(), LocalDate.of(2027, 1, 31));
        archivo(HUELLA, "certificado.pdf", 3, 1024, null);
    }

    private void archivo(String huella, String nombre, int paginas, int tamano, UUID operador) {
        jdbcTemplate.update(INSERTAR_ARCHIVO, huella, new byte[] {1, 2, 3}, nombre, paginas, tamano, ahora(), operador);
    }

    private void anterior(String numero, String huella) {
        jdbcTemplate.update(INSERTAR_ANTERIOR, UUID.randomUUID(), patron, numero, LocalDate.of(2026, 1, 31), huella,
                ahora());
    }

    private void lectura(String estado, String motivo, String confirmado, Integer entrada, Integer salida,
                         Timestamp fConfirmado, UUID confirmo) {
        jdbcTemplate.update(INSERTAR_LECTURA, UUID.randomUUID(), patron, HUELLA, estado, motivo, confirmado, entrada,
                salida, ahora(), fConfirmado, confirmo);
    }

    private static Timestamp ahora() {
        return Timestamp.from(Instant.now());
    }

    // --- archivo_certificado ---

    @Test
    @DisplayName("un archivo entra con su huella en hexadecimal y sin operador")
    void unArchivoValido() {
        archivo("0123456789abcdef".repeat(4), "otro.pdf", 30, 20971520, null);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM archivo_certificado WHERE k_huella = ?", Integer.class,
                "0123456789abcdef".repeat(4))).isEqualTo(1);
    }

    @Test
    @DisplayName("la huella son 64 cifras hexadecimales en minúsculas")
    void laHuellaEnMayusculas() {
        assertThatThrownBy(() -> archivo("A".repeat(64), "x.pdf", 1, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_huella");
    }

    @Test
    @DisplayName("una huella corta no entra")
    void laHuellaCorta() {
        assertThatThrownBy(() -> archivo("abc", "x.pdf", 1, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_huella");
    }

    @Test
    @DisplayName("el nombre del archivo no queda en blanco")
    void elNombreEnBlanco() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "   ", 1, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_nombre");
    }

    @Test
    @DisplayName("un PDF tiene al menos una página")
    void ceroPaginas() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "x.pdf", 0, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_paginas");
    }

    @Test
    @DisplayName("un PDF tiene como mucho 30 páginas")
    void treintaYUnaPaginas() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "x.pdf", 31, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_paginas");
    }

    @Test
    @DisplayName("un archivo vacío no entra")
    void ceroBytes() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "x.pdf", 1, 0, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_tamano");
    }

    @Test
    @DisplayName("un archivo de más de 20 MB no entra")
    void masDeVeinteMegas() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "x.pdf", 1, 20971521, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_archivo_certificado_tamano");
    }

    @Test
    @DisplayName("el operador que subió el archivo es una persona que existe")
    void elOperadorExiste() {
        assertThatThrownBy(() -> archivo("b".repeat(64), "x.pdf", 1, 1, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_archivo_certificado_operador");
    }

    // --- equipo_patron.k_huella_certificado ---

    @Test
    @DisplayName("un patrón nace sin PDF, y apunta a uno que existe")
    void elPatronApuntaAUnArchivo() {
        assertThat(jdbcTemplate.queryForObject("SELECT k_huella_certificado FROM equipo_patron"
                + " WHERE k_id_equipo_patron = ?", String.class, patron)).isNull();

        jdbcTemplate.update("UPDATE equipo_patron SET k_huella_certificado = ? WHERE k_id_equipo_patron = ?",
                HUELLA, patron);
        assertThat(jdbcTemplate.queryForObject("SELECT k_huella_certificado FROM equipo_patron"
                + " WHERE k_id_equipo_patron = ?", String.class, patron)).isEqualTo(HUELLA);
    }

    @Test
    @DisplayName("un patrón no apunta a un PDF que no existe")
    void elPatronNoApuntaAUnArchivoQueNoExiste() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE equipo_patron SET k_huella_certificado = ? WHERE k_id_equipo_patron = ?",
                "c".repeat(64), patron))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_equipo_patron_archivo_certificado");
    }

    // --- certificado_anterior_patron ---

    @Test
    @DisplayName("un certificado anterior entra con o sin su PDF")
    void unAnteriorValido() {
        anterior("C-0", HUELLA);
        anterior("C-00", null);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM certificado_anterior_patron"
                + " WHERE k_id_equipo_patron = ?", Integer.class, patron)).isEqualTo(2);
    }

    @Test
    @DisplayName("el número de un certificado anterior no queda en blanco")
    void elNumeroEnBlanco() {
        assertThatThrownBy(() -> anterior("  ", null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_certificado_anterior_patron_numero");
    }

    @Test
    @DisplayName("un certificado anterior es de un patrón que existe")
    void elAnteriorEsDeUnPatron() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERTAR_ANTERIOR, UUID.randomUUID(), UUID.randomUUID(), "C-0",
                LocalDate.of(2026, 1, 31), null, ahora()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_certificado_anterior_patron_patron");
    }

    @Test
    @DisplayName("el PDF de un certificado anterior existe")
    void elPdfDelAnteriorExiste() {
        assertThatThrownBy(() -> anterior("C-0", "d".repeat(64)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_certificado_anterior_patron_archivo");
    }

    // --- lectura_certificado ---

    @Test
    @DisplayName("las cuatro formas válidas de una lectura entran")
    void lecturasValidas() {
        lectura("SUBIDA", null, null, null, null, null, null);
        lectura("FALLIDA", "SERVICIO_NO_RESPONDE", null, null, null, null, null);
        lectura("PROPUESTA", null, null, 1200, 300, null, null);
        lectura("CONFIRMADA", null, "{\"certificado\":\"C-2\"}", 0, 0, ahora(), null);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lectura_certificado"
                + " WHERE k_id_equipo_patron = ?", Integer.class, patron)).isEqualTo(4);
    }

    @Test
    @DisplayName("el estado es uno de los cuatro")
    void elEstado() {
        assertThatThrownBy(() -> lectura("LEIDA", null, null, null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_estado");
    }

    @Test
    @DisplayName("el motivo, si va, es uno de los tres")
    void elMotivo() {
        assertThatThrownBy(() -> lectura("FALLIDA", "SIN_SALDO", null, null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_motivo");
    }

    @Test
    @DisplayName("una lectura confirmada lleva lo confirmado")
    void confirmadaSinLoConfirmado() {
        assertThatThrownBy(() -> lectura("CONFIRMADA", null, null, null, null, ahora(), null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_confirmada");
    }

    @Test
    @DisplayName("una lectura confirmada lleva cuándo se confirmó")
    void confirmadaSinFecha() {
        assertThatThrownBy(() -> lectura("CONFIRMADA", null, "{}", null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_confirmada");
    }

    @Test
    @DisplayName("una lectura sin confirmar no lleva lo confirmado")
    void propuestaConLoConfirmado() {
        assertThatThrownBy(() -> lectura("PROPUESTA", null, "{}", null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_confirmada");
    }

    @Test
    @DisplayName("una lectura sin confirmar no lleva fecha de confirmación")
    void propuestaConFecha() {
        assertThatThrownBy(() -> lectura("PROPUESTA", null, null, null, null, ahora(), null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_confirmada");
    }

    @Test
    @DisplayName("una lectura sin confirmar no lleva quién la confirmó")
    void subidaConQuienConfirmo() {
        UUID persona = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO persona (k_identificador, k_cedula, n_primer_nombre, n_primer_apellido,"
                + " t_tipo_persona) VALUES (?, ?, 'Ana', 'Prueba', 'ADMIN')", persona,
                String.format("%010d", Math.floorMod(System.nanoTime(), 10_000_000_000L)));

        assertThatThrownBy(() -> lectura("SUBIDA", null, null, null, null, null, persona))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_confirmada");
    }

    @Test
    @DisplayName("los tokens de entrada y de salida van juntos")
    void tokensSueltos() {
        assertThatThrownBy(() -> lectura("PROPUESTA", null, null, 1200, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_tokens");
    }

    @Test
    @DisplayName("los tokens no son negativos")
    void tokensNegativos() {
        assertThatThrownBy(() -> lectura("PROPUESTA", null, null, 1200, -1, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_tokens");
    }

    @Test
    @DisplayName("una lectura es de un patrón que existe")
    void laLecturaEsDeUnPatron() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERTAR_LECTURA, UUID.randomUUID(), UUID.randomUUID(), HUELLA,
                "SUBIDA", null, null, null, null, ahora(), null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_lectura_certificado_patron");
    }

    @Test
    @DisplayName("una lectura es de un archivo que existe")
    void laLecturaEsDeUnArchivo() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERTAR_LECTURA, UUID.randomUUID(), patron, "e".repeat(64),
                "SUBIDA", null, null, null, null, ahora(), null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_lectura_certificado_archivo");
    }

    @Test
    @DisplayName("quien confirma es una persona que existe")
    void quienConfirmaExiste() {
        assertThatThrownBy(() -> lectura("CONFIRMADA", null, "{}", null, null, ahora(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("FK_lectura_certificado_operador_confirmo");
    }

    @Test
    @DisplayName("una lectura fallida dice por qué")
    void fallidaSinMotivo() {
        assertThatThrownBy(() -> lectura("FALLIDA", null, null, null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_lectura_certificado_fallida");
    }

    @Test
    @DisplayName("las tres foráneas hacia persona tienen su índice, como las de V54")
    void indicesDeLasForaneasAPersona() {
        assertThat(jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND indexname IN"
                        + " ('IX_archivo_certificado_operador', 'IX_lectura_certificado_operador',"
                        + " 'IX_lectura_certificado_operador_confirmo')", String.class))
                .containsExactlyInAnyOrder("IX_archivo_certificado_operador", "IX_lectura_certificado_operador",
                        "IX_lectura_certificado_operador_confirmo");
    }

    @Test
    @DisplayName("las tres foráneas hacia archivo_certificado tienen su índice")
    void indicesDeLasForaneasAlArchivo() {
        assertThat(jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND indexname IN"
                        + " ('IX_equipo_patron_archivo_certificado', 'IX_certificado_anterior_patron_archivo',"
                        + " 'IX_lectura_certificado_archivo')", String.class))
                .containsExactlyInAnyOrder("IX_equipo_patron_archivo_certificado",
                        "IX_certificado_anterior_patron_archivo", "IX_lectura_certificado_archivo");
    }
}
