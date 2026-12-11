package com.malphasos.malphasos.company.infrastructure.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.CodigoIsoLibre;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.company.domain.serviceCompany.CompanyDetails;
import com.malphasos.malphasos.company.domain.serviceCompany.CompanyLogo;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import com.malphasos.malphasos.shared.domain.image.DocumentImage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * El almacén de la empresa, contra PostgreSQL real (V36). Se vacía antes de cada prueba: el contexto de
 * pruebas siembra la empresa inventada al arrancar, como una instalación nueva.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Sql(statements = {"DELETE FROM telefono_empresa", "DELETE FROM empresa"},
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(statements = {"DELETE FROM telefono_empresa", "DELETE FROM empresa"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ServiceCompanyPersistenceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 7};

    @Autowired private ServiceCompanyPersistenceAdapter almacen;
    @Autowired private JdbcTemplate jdbc;

    private UUID ciudad;

    /**
     * La ciudad de la empresa es una foránea desde V44, y la prueba crea la suya: el catálogo sembrado no
     * sirve, porque otras clases vacían {@code ciudad} al terminar. Una por prueba, y la misma en todas
     * las llamadas de esa prueba, que comparan datos construidos dos veces.
     */
    private UUID ciudad() {
        if (ciudad == null) {
            UUID pais = UUID.randomUUID();
            jdbc.update("INSERT INTO pais (k_id_pais, k_codigo_iso, n_nombre_pais) VALUES (?, ?, ?)",
                    pais, CodigoIsoLibre.en(jdbc), "País " + pais);
            ciudad = UUID.randomUUID();
            jdbc.update("INSERT INTO ciudad (k_id_ciudad, n_nombre_ciudad, k_id_pais) VALUES (?, ?, ?)",
                    ciudad, "Ciudad " + ciudad.toString().substring(0, 8), pais);
        }

        return ciudad;
    }

    private CompanyDetails datos(String nombre) {
        return new CompanyDetails(nombre, "900.000.000-0", "Carrera 1", ciudad(), List.of("601 1", "601 2"),
                "300", "a@b.example", "Garantía", "Aclaración", "Aclaración de la calibración", "FT-1", "FT-2");
    }

    @Test
    @DisplayName("sin fila no hay empresa")
    void vacia() {
        assertThat(almacen.find()).isEmpty();
    }

    @Test
    @DisplayName("ida y vuelta con todos sus campos: los teléfonos en su orden y el logo con su tipo")
    void idaYVuelta() {
        ServiceCompany empresa = ServiceCompany.configure(datos("Ejemplo"));
        empresa.changeLogo(CompanyLogo.of(PNG));
        almacen.save(empresa);

        ServiceCompany leida = almacen.find().orElseThrow();

        assertThat(leida.getId()).isEqualTo(empresa.getId());
        assertThat(leida.getDatos()).isEqualTo(datos("Ejemplo"));
        assertThat(leida.logo()).contains(CompanyLogo.of(PNG));
    }

    @Test
    @DisplayName("corregirla y quitarle el logo actualiza la misma fila")
    void corregir() {
        ServiceCompany empresa = ServiceCompany.configure(datos("Ejemplo"));
        empresa.changeLogo(CompanyLogo.of(PNG));
        almacen.save(empresa);

        ServiceCompany leida = almacen.find().orElseThrow();
        leida.update(datos("Otro nombre"));
        leida.removeLogo();
        almacen.save(leida);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM empresa", Integer.class)).isEqualTo(1);
        assertThat(almacen.find().orElseThrow().getDatos().nombre()).isEqualTo("Otro nombre");
        assertThat(almacen.find().orElseThrow().logo()).isEmpty();
    }

    @Test
    @DisplayName("los teléfonos se reescriben enteros: menos, y en otro orden (V43)")
    void telefonosReescritos() {
        ServiceCompany empresa = ServiceCompany.configure(datos("Ejemplo"));
        almacen.save(empresa);

        ServiceCompany leida = almacen.find().orElseThrow();
        CompanyDetails antes = leida.getDatos();
        leida.update(new CompanyDetails(antes.nombre(), antes.nit(), antes.direccion(), antes.idCiudad(),
                List.of("601 2"), antes.movil(), antes.correo(), antes.garantia(), antes.aclaracion(),
                antes.aclaracionCalibracion(), antes.codigoHojaDeVida(), antes.codigoInforme()));
        almacen.save(leida);

        assertThat(almacen.find().orElseThrow().getDatos().telefonos()).containsExactly("601 2");
        assertThat(jdbc.queryForList("SELECT i_orden FROM telefono_empresa", Integer.class)).containsExactly(0);
    }

    @Test
    @DisplayName("la aclaración del informe de calibración va y vuelve aparte de la del técnico, y se puede vaciar"
            + " (V73)")
    void aclaracionCalibracion() {
        almacen.save(ServiceCompany.configure(datos("Ejemplo")));
        assertThat(jdbc.queryForObject("SELECT t_aclaracion || ' | ' || t_aclaracion_calibracion FROM empresa",
                        String.class))
                .isEqualTo("Aclaración | Aclaración de la calibración");

        ServiceCompany leida = almacen.find().orElseThrow();
        CompanyDetails antes = leida.getDatos();
        leida.update(new CompanyDetails(antes.nombre(), antes.nit(), antes.direccion(), antes.idCiudad(),
                antes.telefonos(), antes.movil(), antes.correo(), antes.garantia(), antes.aclaracion(), null,
                antes.codigoHojaDeVida(), antes.codigoInforme()));
        almacen.save(leida);

        assertThat(almacen.find().orElseThrow().getDatos().aclaracionCalibracion()).isNull();
        assertThat(almacen.find().orElseThrow().getDatos().aclaracion()).isEqualTo("Aclaración");
        assertThat(jdbc.queryForObject("SELECT t_aclaracion_calibracion IS NULL FROM empresa", Boolean.class))
                .isTrue();
    }

    @Test
    @DisplayName("la base impide una aclaración del informe de calibración en blanco, y admite la nula (V73)")
    void aclaracionCalibracionEnBlanco() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO empresa (k_id_empresa, n_nombre, t_aclaracion_calibracion) VALUES (?, 'E', NULL)",
                id);

        // Por debajo del servicio, que ya recorta: es el esquema el que lo impide.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE empresa SET t_aclaracion_calibracion = '   ' WHERE k_id_empresa = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_empresa_aclaracion_calibracion");
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE empresa SET t_aclaracion_calibracion = '' WHERE k_id_empresa = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("CHK_empresa_aclaracion_calibracion");
        jdbc.update("UPDATE empresa SET t_aclaracion_calibracion = 'Texto' WHERE k_id_empresa = ?", id);
        jdbc.update("UPDATE empresa SET t_aclaracion_calibracion = NULL WHERE k_id_empresa = ?", id);
        assertThat(jdbc.queryForObject("SELECT t_aclaracion_calibracion IS NULL FROM empresa WHERE k_id_empresa = ?",
                        Boolean.class, id))
                .isTrue();
    }

    /**
     * El {@code varchar(2000)} cuenta caracteres y no bytes: lo más largo que el dominio deja pasar —2000 letras con
     * tilde, 4000 bytes; o mil emojis, 2000 unidades UTF-16— va y vuelve entero. Y la base corta en 2001 caracteres,
     * aunque con emojis admite más de lo que el dominio deja pasar: es el dominio el que manda.
     */
    @Test
    @DisplayName("la aclaración del informe de calibración más larga va y vuelve con tildes y emojis; la base corta"
            + " en 2001 caracteres (V73)")
    void aclaracionCalibracionAlLimite() {
        for (String texto : List.of("ñ".repeat(2000), "\uD83D\uDD2C".repeat(1000))) {
            jdbc.update("DELETE FROM telefono_empresa");
            jdbc.update("DELETE FROM empresa");
            CompanyDetails d = datos("Ejemplo");
            almacen.save(ServiceCompany.configure(new CompanyDetails(d.nombre(), d.nit(), d.direccion(),
                    d.idCiudad(), d.telefonos(), d.movil(), d.correo(), d.garantia(), d.aclaracion(), texto,
                    d.codigoHojaDeVida(), d.codigoInforme())));

            assertThat(almacen.find().orElseThrow().getDatos().aclaracionCalibracion()).isEqualTo(texto);
        }
        assertThat(jdbc.queryForObject("SELECT octet_length(t_aclaracion_calibracion) FROM empresa", Integer.class))
                .isEqualTo(4000);

        assertThatThrownBy(() -> jdbc.update("UPDATE empresa SET t_aclaracion_calibracion = ?", "ñ".repeat(2001)))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("UPDATE empresa SET t_aclaracion_calibracion = ?", "\uD83D\uDD2C".repeat(2000));
        assertThat(jdbc.queryForObject("SELECT char_length(t_aclaracion_calibracion) FROM empresa", Integer.class))
                .isEqualTo(2000);
    }

    @Test
    @DisplayName("la base impide una ciudad que no está en el catálogo (V44)")
    void ciudadDelCatalogo() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO empresa (k_id_empresa, n_nombre) VALUES (?, 'E')", id);

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE empresa SET k_id_ciudad = ? WHERE k_id_empresa = ?", UUID.randomUUID(), id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("la base impide un teléfono de la empresa en blanco (V43)")
    void telefonoEnBlanco() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO empresa (k_id_empresa, n_nombre) VALUES (?, 'E')", id);

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO telefono_empresa (k_id_empresa, i_orden, n_telefono_empresa) VALUES (?, 0, ' ')",
                        id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("la base impide una segunda empresa, aunque se salte el servicio")
    void unaSola() {
        almacen.save(ServiceCompany.configure(datos("Una")));

        assertThatThrownBy(() -> almacen.save(ServiceCompany.configure(datos("Otra"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("la base impide un logo que no está en el almacén de imágenes (V45)")
    void logoDelAlmacen() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO empresa (k_id_empresa, n_nombre) VALUES (?, 'E')", id);

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE empresa SET k_huella_logo = ? WHERE k_id_empresa = ?", "a".repeat(64), id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("cambiar de logo no borra el anterior, que un informe congelado puede estar apuntando (V45)")
    void elLogoAnteriorSeQueda() {
        byte[] otro = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 8};
        ServiceCompany empresa = ServiceCompany.configure(datos("Ejemplo"));
        empresa.changeLogo(CompanyLogo.of(PNG));
        almacen.save(empresa);

        ServiceCompany leida = almacen.find().orElseThrow();
        leida.changeLogo(CompanyLogo.of(otro));
        almacen.save(leida);

        assertThat(almacen.find().orElseThrow().logo()).contains(CompanyLogo.of(otro));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM imagen_documento WHERE k_huella IN (?, ?)",
                        Integer.class, huella(PNG), huella(otro)))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("el mismo logo se guarda una vez, aunque ya lo tuviera el almacén (V45)")
    void unaVezPorHuella() {
        ServiceCompany empresa = ServiceCompany.configure(datos("Ejemplo"));
        empresa.changeLogo(CompanyLogo.of(PNG));
        almacen.save(empresa);
        ServiceCompany leida = almacen.find().orElseThrow();
        leida.update(datos("Otro nombre"));
        almacen.save(leida);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM imagen_documento WHERE k_huella = ?",
                        Integer.class, huella(PNG)))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT k_huella_logo FROM empresa", String.class)).isEqualTo(huella(PNG));
    }

    private static String huella(byte[] bytes) {
        return new DocumentImage(bytes, "image/png").huella();
    }
}
