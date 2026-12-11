package com.malphasos.malphasos.company.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.company.application.ports.input.ServiceCompanyServicePort;
import com.malphasos.malphasos.company.application.services.serviceCompany.commands.SeedServiceCompanyCommand;
import com.malphasos.malphasos.company.domain.serviceCompany.CompanyDetails;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import com.malphasos.malphasos.location.application.ports.input.CityServicePort;
import com.malphasos.malphasos.location.domain.city.City;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** La siembra del primer arranque (2026-10-17). */
@ExtendWith(MockitoExtension.class)
class ServiceCompanySeederTest {

    @Mock private ServiceCompanyServicePort servicio;
    @Mock private CityServicePort ciudades;

    @TempDir Path directorio;

    private ServiceCompanySeeder sembrador(String nombre, String logo) {
        return sembrador(nombre, logo, null);
    }

    private ServiceCompanySeeder sembrador(String nombre, String logo, String ciudad) {
        ServiceCompanyProperties archivo = new ServiceCompanyProperties();
        archivo.setDirectorio(directorio.toString());
        archivo.setNombre(nombre);
        archivo.setCiudad(ciudad);
        archivo.setGarantia("Garantía del archivo");
        archivo.setAclaracion("Aclaración del informe técnico");
        archivo.setAclaracionCalibracion("Aclaración del informe de calibración");
        archivo.setLogo(logo);

        return new ServiceCompanySeeder(archivo, servicio, ciudades);
    }

    private static City ciudad(String nombre) {
        return City.rehydrate(UUID.randomUUID(), nombre, UUID.randomUUID(), true);
    }

    private SeedServiceCompanyCommand sembrada() {
        ArgumentCaptor<SeedServiceCompanyCommand> comando = ArgumentCaptor.forClass(SeedServiceCompanyCommand.class);
        verify(servicio).seed(comando.capture());

        return comando.getValue();
    }

    @Test
    @DisplayName("con la empresa ya en la base no mira el archivo, ni siquiera un logo que ya no existe")
    void conEmpresa() {
        when(servicio.find()).thenReturn(Optional.of(ServiceCompany.rehydrate(UUID.randomUUID(),
                new CompanyDetails("Ya", null, null, null, List.of(), null, null, null, null, null, null, null),
                null)));

        sembrador("Del archivo", "no-existe.png").run(null);

        verify(servicio, never()).seed(any());
    }

    @Test
    @DisplayName("sin empresa y sin archivo arranca igual: se llenará desde la pantalla")
    void sinArchivo() {
        when(servicio.find()).thenReturn(Optional.empty());

        sembrador(null, null).run(null);

        verify(servicio, never()).seed(any());
    }

    @Test
    @DisplayName("sin empresa y con archivo, la siembra con sus datos y su logo")
    void siembra() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        Files.write(directorio.resolve("logo.png"), png);
        when(servicio.find()).thenReturn(Optional.empty());

        sembrador("Del archivo", "logo.png").run(null);

        ArgumentCaptor<SeedServiceCompanyCommand> comando = ArgumentCaptor.forClass(SeedServiceCompanyCommand.class);
        verify(servicio).seed(comando.capture());
        assertThat(comando.getValue().datos().nombre()).isEqualTo("Del archivo");
        assertThat(comando.getValue().datos().garantia()).isEqualTo("Garantía del archivo");
        assertThat(comando.getValue().datos().aclaracion()).isEqualTo("Aclaración del informe técnico");
        assertThat(comando.getValue().datos().aclaracionCalibracion())
                .isEqualTo("Aclaración del informe de calibración");
        assertThat(comando.getValue().logo()).isEqualTo(png);
    }

    @Test
    @DisplayName("la ciudad del archivo se busca en el catálogo sin tildes, mayúsculas ni espacios (V44)")
    void ciudadDelCatalogo() {
        City bogota = ciudad("Bogotá");
        when(servicio.find()).thenReturn(Optional.empty());
        when(ciudades.findAll()).thenReturn(List.of(ciudad("Lima"), bogota));

        sembrador("Del archivo", null, "  BOGOTA ").run(null);

        assertThat(sembrada().datos().idCiudad()).isEqualTo(bogota.getId());
    }

    @Test
    @DisplayName("una ciudad que no está, o que está dos veces, siembra la empresa sin ciudad en vez de no arrancar")
    void ciudadQueNoCasa() {
        when(servicio.find()).thenReturn(Optional.empty());
        when(ciudades.findAll()).thenReturn(List.of(ciudad("San José"), ciudad("San Jose")));

        sembrador("Del archivo", null, "San José").run(null);

        assertThat(sembrada().datos().idCiudad()).isNull();
    }

    @Test
    @DisplayName("sin empresa y con un logo configurado que no existe, el arranque falla diciéndolo")
    void logoQueNoExiste() {
        when(servicio.find()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sembrador("Del archivo", "no-existe.png").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-existe.png");
    }
}
