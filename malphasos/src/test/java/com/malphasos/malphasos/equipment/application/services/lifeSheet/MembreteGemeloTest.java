package com.malphasos.malphasos.equipment.application.services.lifeSheet;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.company.domain.serviceCompany.CompanyDetails;
import com.malphasos.malphasos.company.domain.serviceCompany.ServiceCompany;
import com.malphasos.malphasos.equipment.application.model.lifeSheet.LifeSheetPrint;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * El membrete que imprime la hoja de vida, caso por caso (QA, 2026-12-18). Desde ese día la pantalla de
 * Empresa lo compone igual con {@code membreteDeLaHojaDeVida}, su gemela en TypeScript, y
 * {@code empresa.spec.ts} fija <b>los mismos casos con las mismas salidas</b>: si una de las dos cambia, la
 * otra prueba deja de coincidir con esta tabla. Los datos pasan por {@link CompanyDetails}, que es por donde
 * pasa todo lo que se guarda, así que los espacios ya llegan recortados, como los manda la pantalla.
 */
class MembreteGemeloTest {

    private static final List<String> DOS_FIJOS = List.of("601 000 0001", "601 000 0002");

    static Stream<Arguments> casos() {
        return Stream.of(
                Arguments.of("todo lleno", "Calle 00 N.º 00-00", "Bogotá", DOS_FIJOS, "300 000 0000",
                        "servicio@ejemplo.test",
                        "Calle 00 N.º 00-00, Bogotá", "601 000 0001 · 601 000 0002 · Móvil 300 000 0000",
                        "servicio@ejemplo.test"),
                Arguments.of("sin móvil", "Calle 00 N.º 00-00", "Bogotá", DOS_FIJOS, null, "servicio@ejemplo.test",
                        "Calle 00 N.º 00-00, Bogotá", "601 000 0001 · 601 000 0002", "servicio@ejemplo.test"),
                Arguments.of("sin fijos", "Calle 00 N.º 00-00", "Bogotá", List.of(), "300 000 0000",
                        "servicio@ejemplo.test",
                        "Calle 00 N.º 00-00, Bogotá", "Móvil 300 000 0000", "servicio@ejemplo.test"),
                Arguments.of("sin ciudad", "Calle 00 N.º 00-00", null, DOS_FIJOS, "300 000 0000", null,
                        "Calle 00 N.º 00-00", "601 000 0001 · 601 000 0002 · Móvil 300 000 0000", ""),
                Arguments.of("sin dirección", null, "Bogotá", DOS_FIJOS, null, null,
                        "Bogotá", "601 000 0001 · 601 000 0002", ""),
                Arguments.of("espacios en blanco", "   ", "Bogotá", List.of("  ", " 601 1 "), "   ", "   ",
                        "Bogotá", "601 1", ""),
                Arguments.of("cinco fijos", "Calle 1", "Bogotá", List.of("1", "2", "3", "4", "5"), "300",
                        "a@b.test",
                        "Calle 1, Bogotá", "1 · 2 · 3 · 4 · 5 · Móvil 300", "a@b.test"),
                Arguments.of("nada", null, null, List.of(), null, null, "", "", ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("casos")
    void comoLoImprime(String caso, String direccion, String ciudad, List<String> telefonos, String movil,
            String correo, String direccionImpresa, String telefonosImpresos, String correoImpreso)
            throws Exception {
        ServiceCompany empresa = ServiceCompany.rehydrate(UUID.randomUUID(),
                new CompanyDetails("  Empresa de Ejemplo S.A.S.  ", "900.000.000-0", direccion, null, telefonos,
                        movil, correo, null, null, null, null, null),
                null);
        Method membrete = LifeSheetPrintComposer.class.getDeclaredMethod("membrete", ServiceCompany.class,
                String.class);
        membrete.setAccessible(true);

        LifeSheetPrint.Empresa impreso = (LifeSheetPrint.Empresa) membrete.invoke(null, empresa, ciudad);

        assertThat(impreso.nombre()).isEqualTo("Empresa de Ejemplo S.A.S.");
        assertThat(impreso.direccion()).isEqualTo(direccionImpresa);
        assertThat(impreso.telefonos()).isEqualTo(telefonosImpresos);
        assertThat(impreso.correo()).isEqualTo(correoImpreso);
        // El NIT no sale en el membrete: ningún campo lo lleva.
        assertThat(impreso.toString()).doesNotContain("900.000.000-0");
    }
}
